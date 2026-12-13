package it.ergin.obdscanner.polling

import it.ergin.obdscanner.elm.ElmError
import it.ergin.obdscanner.elm.ElmSession
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.obd.pid.PidDefinition
import it.ergin.obdscanner.obd.pid.PidPriority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val NO_DATA_SUSPEND_THRESHOLD = 5

/** Pausa quando non c'è nulla da interrogare: evita un ciclo a vuoto che blocca la CPU. */
private const val IDLE_CYCLE_DELAY_MS = 250L

/**
 * Più definizioni possono condividere la stessa richiesta (es. 01 78 → 4 sensori EGT,
 * 01 7A → Δp/ingresso/uscita): vengono raggruppate per [PidDefinition.requestKey]
 * così ogni richiesta parte una sola volta per ciclo e la risposta alimenta tutte le
 * definizioni del gruppo.
 */
internal data class RequestGroup(
    val key: String,
    val mode: String,
    val pid: String,
    val header: String?,
    val priority: PidPriority,
    val definitions: List<PidDefinition>,
)

internal fun groupByRequest(pids: List<PidDefinition>): List<RequestGroup> =
    pids.groupBy { it.requestKey }.map { (key, defs) ->
        val first = defs.first()
        RequestGroup(
            key = key,
            mode = first.mode,
            pid = first.pid,
            header = first.header,
            // La priorità più alta del gruppo decide la frequenza della richiesta.
            priority = defs.minOf { it.priority },
            definitions = defs,
        )
    }

class PollingScheduler(
    private val session: ElmSession,
    private val scope: CoroutineScope,
) {
    private val _readings = MutableSharedFlow<Reading>(extraBufferCapacity = 64)
    val readings: SharedFlow<Reading> get() = _readings

    private val noDataCount = mutableMapOf<String, Int>()
    private val suspended = mutableSetOf<String>()

    private var pollingJob: Job? = null
    @Volatile private var groups: List<RequestGroup> = emptyList()

    /** In pausa (es. DID Explorer) il ciclo non invia richieste e lascia libero l'adattatore. */
    private val _paused = MutableStateFlow(false)
    val paused: StateFlow<Boolean> get() = _paused

    var requestsPerSecond: Double = 0.0
        private set

    /** Chiamabile anche a polling avviato (es. nuovo DID salvato): i contatori si azzerano nel ciclo. */
    @Volatile private var resetCounters = false

    fun setActivePids(pids: List<PidDefinition>) {
        groups = groupByRequest(pids)
        resetCounters = true
    }

    fun setPaused(value: Boolean) {
        _paused.value = value
    }

    fun start() {
        pollingJob?.cancel()
        // Mai sul main thread: il ciclo gira finché la sessione è attiva.
        pollingJob = scope.launch(Dispatchers.Default) {
            var cycle = 0
            var requestCount = 0
            var windowStart = System.currentTimeMillis()

            while (isActive) {
                if (resetCounters) {
                    // Solo il ciclo tocca queste mappe: nessun accesso concorrente.
                    resetCounters = false
                    suspended.clear()
                    noDataCount.clear()
                }
                if (_paused.value) {
                    delay(IDLE_CYCLE_DELAY_MS)
                    continue
                }
                val due = groups.filter { group ->
                    if (group.key in suspended) return@filter false
                    when (group.priority) {
                        PidPriority.FAST -> true
                        PidPriority.MEDIUM -> cycle % 3 == 0
                        PidPriority.SLOW -> cycle % 15 == 0
                    }
                }

                if (due.isEmpty()) {
                    // Nessun PID supportato/attivo (o tutti sospesi per NO DATA).
                    delay(IDLE_CYCLE_DELAY_MS)
                }

                for (group in due) {
                    if (!isActive || _paused.value) break
                    val result = session.sendCommand(
                        "${group.mode}${group.pid}",
                        timeoutMs = 1000,
                        header = group.header,
                    )
                    requestCount++

                    val now = System.currentTimeMillis()
                    if (now - windowStart >= 1000) {
                        requestsPerSecond = requestCount * 1000.0 / (now - windowStart)
                        requestCount = 0
                        windowStart = now
                    }

                    when {
                        result.isSuccess -> {
                            noDataCount[group.key] = 0
                            val parsed = result.getOrThrow()
                            // null = risposta non pertinente (es. residuo di un comando precedente)
                            val payload = parsed.payloadFor(group.mode, group.pid) ?: continue
                            val timestamp = System.currentTimeMillis()
                            for (pid in group.definitions) {
                                val value = pid.decoder?.invoke(payload)
                                if (value != null && value.isFinite()) {
                                    _readings.emit(
                                        Reading(
                                            pidId = pid.id,
                                            value = value,
                                            unit = pid.unit,
                                            rawHex = parsed.rawLine,
                                            timestampMs = timestamp,
                                        )
                                    )
                                }
                            }
                        }
                        result.exceptionOrNull() is ElmError.NoData -> {
                            val count = (noDataCount[group.key] ?: 0) + 1
                            noDataCount[group.key] = count
                            if (count >= NO_DATA_SUSPEND_THRESHOLD) {
                                suspended.add(group.key)
                            }
                        }
                        else -> { /* errore transitorio, si prosegue */ }
                    }
                }

                cycle++
            }
        }
    }

    fun stop() {
        pollingJob?.cancel()
        pollingJob = null
    }
}
