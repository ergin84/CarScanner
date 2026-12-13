package it.ergin.obdscanner.trips

/** PID usati per il calcolo dei viaggi. */
internal const val PID_RPM = "01_0C"
internal const val PID_SPEED = "01_0D"
internal const val PID_FUEL_RATE = "01_5E"

/** Sotto questa velocità il veicolo è considerato fermo (tempo al minimo). */
private const val MOVING_SPEED_KMH = 1.0

/**
 * Totali di un viaggio, ottenuti integrando nel tempo velocità (01 0D) e consumo
 * istantaneo (01 5E, L/h). Sono stime dell'app, non contatori della centralina.
 */
data class TripTotals(
    val startMs: Long,
    val endMs: Long,
    val distanceKm: Double = 0.0,
    /** Litri stimati; null se la centralina non ha mai fornito il consumo istantaneo. */
    val fuelLiters: Double? = null,
    val drivingMs: Long = 0,
    val idleMs: Long = 0,
    val maxSpeedKmh: Double = 0.0,
) {
    val totalMs: Long get() = (endMs - startMs).coerceAtLeast(0)
}

/**
 * Integra i campioni con mantenimento dell'ultimo valore (zero-order hold): tra due
 * letture si assume che velocità e consumo restino quelli dell'ultimo campione.
 * Se un valore è più vecchio di [maxGapMs] l'intervallo non viene contato (dato ignoto),
 * così una pausa del polling non gonfia i km.
 */
class TripAccumulator(
    startMs: Long,
    private val maxGapMs: Long = 10_000,
) {
    private var totals = TripTotals(startMs = startMs, endMs = startMs)
    private var lastTickMs = startMs

    private var speed: Double? = null
    private var speedMs = 0L
    private var fuelRate: Double? = null
    private var fuelRateMs = 0L

    val current: TripTotals get() = totals

    fun onReading(pidId: String, value: Double, timestampMs: Long) {
        if (pidId != PID_SPEED && pidId != PID_FUEL_RATE && pidId != PID_RPM) return
        advanceTo(timestampMs)
        when (pidId) {
            PID_SPEED -> {
                speed = value
                speedMs = timestampMs
                if (value > totals.maxSpeedKmh) totals = totals.copy(maxSpeedKmh = value)
            }
            PID_FUEL_RATE -> {
                fuelRate = value
                fuelRateMs = timestampMs
            }
        }
    }

    /** Porta avanti l'integrazione fino a [nowMs] (usato anche alla chiusura del viaggio). */
    fun advanceTo(nowMs: Long) {
        val dt = nowMs - lastTickMs
        if (dt <= 0) return
        val from = lastTickMs
        lastTickMs = nowMs
        var t = totals.copy(endMs = maxOf(totals.endMs, nowMs))

        val s = speed
        if (s != null && from - speedMs <= maxGapMs && dt <= maxGapMs) {
            t = t.copy(distanceKm = t.distanceKm + s * dt / 3_600_000.0)
            t = if (s >= MOVING_SPEED_KMH) t.copy(drivingMs = t.drivingMs + dt)
            else t.copy(idleMs = t.idleMs + dt)
        }
        val f = fuelRate
        if (f != null && from - fuelRateMs <= maxGapMs && dt <= maxGapMs) {
            t = t.copy(fuelLiters = (t.fuelLiters ?: 0.0) + f * dt / 3_600_000.0)
        }
        totals = t
    }
}

/**
 * Divide una sessione OBD in viaggi: un viaggio inizia quando i giri diventano > 0
 * e finisce con motore spento (giri = 0 per [engineOffMs]), con il silenzio della
 * centralina per [silenceMs] (quadro spento) o con la fine della sessione.
 *
 * Non fa I/O: restituisce eventi che il servizio salva in Room.
 */
class TripTracker(
    private val minTripMs: Long = 60_000,
    private val engineOffMs: Long = 5_000,
    private val silenceMs: Long = 15_000,
    private val checkpointMs: Long = 30_000,
) {
    sealed interface Event {
        val totals: TripTotals

        data class Started(override val totals: TripTotals) : Event
        /** Salvataggio intermedio: se l'app viene chiusa dal sistema il viaggio non va perso. */
        data class Checkpoint(override val totals: TripTotals) : Event
        /** [keep] = false per i viaggi troppo brevi (es. solo accensione del quadro). */
        data class Ended(override val totals: TripTotals, val keep: Boolean) : Event
    }

    private var trip: TripAccumulator? = null
    private var lastRpmMs = 0L
    private var rpmZeroSinceMs: Long? = null
    private var lastCheckpointMs = 0L

    val isActive: Boolean get() = trip != null

    fun onReading(pidId: String, value: Double, timestampMs: Long): Event? {
        val active = trip
        if (pidId == PID_RPM) {
            lastRpmMs = timestampMs
            if (value > 0) {
                rpmZeroSinceMs = null
                if (active == null) {
                    val acc = TripAccumulator(timestampMs)
                    trip = acc
                    lastCheckpointMs = timestampMs
                    acc.onReading(pidId, value, timestampMs)
                    return Event.Started(acc.current)
                }
            } else if (active != null) {
                val since = rpmZeroSinceMs ?: timestampMs.also { rpmZeroSinceMs = it }
                if (timestampMs - since >= engineOffMs) return end(since)
            }
        }
        if (active == null) return null
        active.onReading(pidId, value, timestampMs)
        return checkpointIfDue(timestampMs)
    }

    /** Da chiamare periodicamente: chiude il viaggio se la centralina non risponde più. */
    fun onTick(nowMs: Long): Event? {
        if (trip == null) return null
        if (nowMs - lastRpmMs >= silenceMs) return end(lastRpmMs)
        return null
    }

    /** Fine sessione (disconnessione o perdita del socket). */
    fun finish(nowMs: Long): Event? = if (trip == null) null else end(minOf(nowMs, lastRpmMs.coerceAtLeast(0)))

    private fun checkpointIfDue(nowMs: Long): Event? {
        val acc = trip ?: return null
        if (nowMs - lastCheckpointMs < checkpointMs) return null
        lastCheckpointMs = nowMs
        return Event.Checkpoint(acc.current)
    }

    private fun end(endMs: Long): Event? {
        val acc = trip ?: return null
        trip = null
        rpmZeroSinceMs = null
        acc.advanceTo(endMs)
        val totals = acc.current.let { if (it.endMs < endMs) it.copy(endMs = endMs) else it }
        return Event.Ended(totals, keep = totals.totalMs >= minTripMs)
    }
}
