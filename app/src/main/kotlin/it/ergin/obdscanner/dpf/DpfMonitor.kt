package it.ergin.obdscanner.dpf

import it.ergin.obdscanner.obd.Reading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Id delle letture usate dalla pagina DPF (standard modo 01 + DID Ford osservati). */
object DpfPids {
    const val DIST_SINCE_REGEN = "ford_dpf_dist_last_regen"
    const val TIME_SINCE_REGEN = "ford_dpf_time_last_regen"
    const val DIST_SINCE_DENOX = "ford_lnt_dist_last_denox"
    const val TIME_SINCE_DENOX = "ford_lnt_time_last_denox"
    const val DIST_SINCE_DESOX = "ford_lnt_dist_last_desox"
    const val SOOT_OPEN = "ford_dpf_soot_mass_g"
    const val SOOT_CLOSED = "ford_dpf_soot_mass_closed_g"
    const val FAILED_REGENS = "ford_dpf_failed_regens"
    const val REGEN_STATUS = "ford_dpf_regen_status"
    const val AVG_TIME_BETWEEN_REGEN = "ford_dpf_avg_time_between_regen"
    /** Temperatura del substrato DPF stimata dalla PCM: l'auto non espone 01 7C. */
    const val SUBSTRATE_TEMP = "ford_dpf_substrate_temp"
    const val EXHAUST_TEMP_INFERRED = "ford_dpf_exhaust_temp_inferred"
    const val EGT_1 = "01_78"
    const val EGT_2 = "01_78_s2"
    const val EGT_3 = "01_78_s3"
    const val DELTA_P = "01_7A"

    val EGT = listOf(EGT_1, EGT_2, EGT_3)

    /** Serie tenute in memoria per i grafici live. */
    val LIVE = setOf(EGT_1, EGT_2, EGT_3, DELTA_P, SOOT_OPEN, SOOT_CLOSED, SUBSTRATE_TEMP, EXHAUST_TEMP_INFERRED)
}

/** Aggiunge un punto e scarta quelli più vecchi della finestra. Funzione pura. */
internal fun appendWindowed(
    points: List<Pair<Long, Double>>,
    timestampMs: Long,
    value: Double,
    windowMs: Long,
): List<Pair<Long, Double>> {
    val from = timestampMs - windowMs
    return (points + (timestampMs to value)).dropWhile { it.first < from }
}

/**
 * Il contatore "distanza dall'ultima rigenerazione" è tornato vicino a zero:
 * c'è stata una rigenerazione (anche ad app scollegata). Funzione pura.
 * TODO(verify): non è ancora noto se il contatore si azzera all'inizio o alla fine della rigenerazione.
 */
internal fun isRegenCounterReset(previousKm: Double?, currentKm: Double): Boolean =
    previousKm != null &&
        previousKm - currentKm >= RESET_MIN_DROP_KM &&
        currentKm < RESET_MAX_AFTER_KM

private const val RESET_MIN_DROP_KM = 3.0
private const val RESET_MAX_AFTER_KM = 5.0

const val DPF_LIVE_WINDOW_MS = 15 * 60_000L
private const val SAMPLE_INTERVAL_MS = 60_000L
/** Valori più vecchi di così non entrano nel campione (es. DID sospeso per NO DATA). */
private const val VALUE_MAX_AGE_MS = 3 * 60_000L
/** Dopo COMPLETED/INTERRUPTED il banner resta visibile per questo tempo, poi torna NORMAL. */
private const val OUTCOME_VISIBLE_MS = 2 * 60_000L
/** Un azzeramento del contatore vicino a un evento già salvato è la stessa rigenerazione. */
private const val SAME_EVENT_WINDOW_MS = 30 * 60_000L
private const val RETENTION_MS = 180L * 24 * 3_600_000L

/** Esito registrato quando la rigenerazione si deduce solo dall'azzeramento del contatore Ford. */
const val OUTCOME_COUNTER_RESET = "COUNTER_RESET"

/**
 * Raccoglie i dati DPF dal polling (chiamato dal foreground service):
 * - serie live degli ultimi 15 minuti per i grafici;
 * - un campione al minuto in Room per lo storico (km/tempo dall'ultima rigenerazione, fuliggine, EGT);
 * - salva nello storico le rigenerazioni rilevate da [RegenDetector] e quelle dedotte
 *   dall'azzeramento del contatore distanza.
 * Le scritture su Room girano su Dispatchers.IO senza bloccare il polling.
 */
@Singleton
class DpfMonitor @Inject constructor(
    private val sampleDao: DpfSampleDao,
    private val regenDao: RegenDao,
    private val regenDetector: RegenDetector,
) {
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val regenRepository = RegenRepository(regenDao)

    private val _liveSeries = MutableStateFlow<Map<String, List<Pair<Long, Double>>>>(emptyMap())
    val liveSeries: StateFlow<Map<String, List<Pair<Long, Double>>>> = _liveSeries.asStateFlow()

    private val latest = mutableMapOf<String, Reading>()
    private var egtMaxSinceSample: Double? = null
    private var substrateMaxSinceSample: Double? = null
    private var lastSampleMs = 0L
    private var lastDistKm: Double? = null
    private var lastDistLoaded = false

    private var lastPhase = RegenPhase.NORMAL
    private var outcomeSinceMs: Long? = null
    private var sootAtStart: Double? = null
    private var desoxKmAtStart: Double? = null
    private var lastEventEndMs = 0L

    suspend fun onReading(reading: Reading) = mutex.withLock {
        val now = reading.timestampMs
        latest[reading.pidId] = reading

        if (reading.pidId in DpfPids.LIVE) {
            val current = _liveSeries.value
            _liveSeries.value = current + (
                reading.pidId to appendWindowed(
                    current[reading.pidId].orEmpty(), now, reading.value, DPF_LIVE_WINDOW_MS,
                )
            )
        }
        if (reading.pidId in DpfPids.EGT) {
            egtMaxSinceSample = maxOf(egtMaxSinceSample ?: reading.value, reading.value)
        }
        if (reading.pidId == DpfPids.SUBSTRATE_TEMP) {
            substrateMaxSinceSample = maxOf(substrateMaxSinceSample ?: reading.value, reading.value)
        }
        if (reading.pidId == DpfPids.DIST_SINCE_REGEN) onDistance(reading.value, now)

        trackRegenPhase(now)

        if (now - lastSampleMs >= SAMPLE_INTERVAL_MS && hasDpfData(now)) {
            lastSampleMs = now
            val sample = buildSample(now)
            egtMaxSinceSample = null
            substrateMaxSinceSample = null
            ioScope.launch { runCatching { sampleDao.insert(sample) } }
        }
    }

    /** Fine sessione (disconnessione o perdita del socket): una rigenerazione attiva è interrotta. */
    suspend fun onSessionEnd() = mutex.withLock {
        val now = System.currentTimeMillis()
        regenDetector.onEngineOff()
        trackRegenPhase(now)
        latest.clear()
        egtMaxSinceSample = null
        substrateMaxSinceSample = null
        lastSampleMs = 0L
        lastDistLoaded = false
        ioScope.launch { runCatching { sampleDao.deleteOlderThan(now - RETENTION_MS) } }
    }

    private suspend fun onDistance(km: Double, now: Long) {
        if (!lastDistLoaded) {
            lastDistLoaded = true
            // Confronto con l'ultimo valore salvato: rileva anche le rigenerazioni ad app scollegata.
            lastDistKm = lastDistKm ?: withContext(Dispatchers.IO) {
                runCatching { sampleDao.lastWithDistance()?.distSinceRegenKm }.getOrNull()
            }
        }
        if (isRegenCounterReset(lastDistKm, km) && now - lastEventEndMs > SAME_EVENT_WINDOW_MS) {
            lastEventEndMs = now
            val event = RegenEventEntity(
                startMs = now,
                endMs = now,
                durationMs = 0,
                kmDriven = null,
                maxTempC = null,
                sootStart = null,
                sootEnd = value(DpfPids.SOOT_OPEN, now),
                outcome = OUTCOME_COUNTER_RESET,
            )
            ioScope.launch {
                runCatching {
                    // Il detector potrebbe aver già salvato la stessa rigenerazione.
                    val last = regenDao.getLast()
                    if (last == null || now - last.endMs > SAME_EVENT_WINDOW_MS) regenDao.insert(event)
                }
            }
        }
        lastDistKm = km
    }

    private fun trackRegenPhase(now: Long) {
        val state = regenDetector.state.value
        val phase = state.phase
        if (phase != lastPhase) {
            when (phase) {
                RegenPhase.ACTIVE -> {
                    sootAtStart = value(DpfPids.SOOT_OPEN, now)
                    desoxKmAtStart = value(DpfPids.DIST_SINCE_DESOX, now)
                }
                RegenPhase.COMPLETED, RegenPhase.INTERRUPTED -> {
                    outcomeSinceMs = now
                    lastEventEndMs = now
                    val km = value(DpfPids.DIST_SINCE_DESOX, now)?.let { end ->
                        desoxKmAtStart?.let { start -> (end - start).takeIf { it >= 0 } }
                    }
                    val sootEnd = value(DpfPids.SOOT_OPEN, now)
                    val sootStart = sootAtStart
                    ioScope.launch {
                        runCatching { regenRepository.save(state, now, km, sootStart, sootEnd) }
                    }
                }
                else -> Unit
            }
            lastPhase = phase
        }
        val since = outcomeSinceMs
        if (since != null && now - since >= OUTCOME_VISIBLE_MS) {
            outcomeSinceMs = null
            regenDetector.acknowledge()
            lastPhase = regenDetector.state.value.phase
        }
    }

    private fun value(id: String, now: Long): Double? =
        latest[id]?.takeIf { now - it.timestampMs <= VALUE_MAX_AGE_MS }?.value

    private fun hasDpfData(now: Long): Boolean =
        listOf(DpfPids.DIST_SINCE_REGEN, DpfPids.SOOT_OPEN, DpfPids.DELTA_P, DpfPids.EGT_1, DpfPids.SUBSTRATE_TEMP)
            .any { value(it, now) != null }

    private fun buildSample(now: Long) = DpfSampleEntity(
        timestampMs = now,
        distSinceRegenKm = value(DpfPids.DIST_SINCE_REGEN, now),
        timeSinceRegenMin = value(DpfPids.TIME_SINCE_REGEN, now),
        distSinceDenoxKm = value(DpfPids.DIST_SINCE_DENOX, now),
        distSinceDesoxKm = value(DpfPids.DIST_SINCE_DESOX, now),
        sootOpenRaw = value(DpfPids.SOOT_OPEN, now),
        sootClosedRaw = value(DpfPids.SOOT_CLOSED, now),
        egtMaxC = egtMaxSinceSample,
        substrateTempMaxC = substrateMaxSinceSample,
        deltaPKpa = value(DpfPids.DELTA_P, now),
        regenActive = regenDetector.state.value.phase == RegenPhase.ACTIVE,
    )
}
