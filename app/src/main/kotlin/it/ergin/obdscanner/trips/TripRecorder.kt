package it.ergin.obdscanner.trips

import it.ergin.obdscanner.obd.Reading
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Collega [TripTracker] a Room: inserisce il viaggio all'avvio del motore, lo aggiorna
 * ogni 30 s e lo chiude (o lo elimina se troppo breve) allo spegnimento.
 * Il Mutex evita che un checkpoint e la chiusura si sovrappongano durante un insert.
 */
class TripRecorder(
    private val dao: TripDao,
    private val sessionId: Long?,
    private val vin: String?,
    private val onEvent: (name: String, detail: String) -> Unit = { _, _ -> },
) {
    private val tracker = TripTracker()
    private val mutex = Mutex()
    private var currentId: Long? = null

    suspend fun onReading(reading: Reading) = mutex.withLock {
        handle(tracker.onReading(reading.pidId, reading.value, reading.timestampMs))
    }

    suspend fun onTick(nowMs: Long) = mutex.withLock { handle(tracker.onTick(nowMs)) }

    suspend fun finish(nowMs: Long) = mutex.withLock { handle(tracker.finish(nowMs)) }

    private suspend fun handle(event: TripTracker.Event?) {
        when (event) {
            null -> Unit
            is TripTracker.Event.Started -> {
                currentId = dao.insert(TripEntity.from(event.totals, sessionId, vin))
                onEvent("TRIP_START", "")
            }
            is TripTracker.Event.Checkpoint -> {
                val id = currentId ?: return
                dao.update(TripEntity.from(event.totals, sessionId, vin, id))
            }
            is TripTracker.Event.Ended -> {
                val id = currentId ?: return
                currentId = null
                if (event.keep) {
                    dao.update(TripEntity.from(event.totals, sessionId, vin, id))
                } else {
                    dao.deleteById(id)
                }
                val t = event.totals
                onEvent(
                    "TRIP_END",
                    "km=%.2f L=%s durata_s=%d salvato=%s".format(
                        t.distanceKm, t.fuelLiters?.let { "%.3f".format(it) } ?: "n.d.", t.totalMs / 1000, event.keep,
                    ),
                )
            }
        }
    }
}
