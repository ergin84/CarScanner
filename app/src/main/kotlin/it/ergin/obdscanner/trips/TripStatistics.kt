package it.ergin.obdscanner.trips

import java.time.Instant
import java.time.ZoneId

/** Periodo mostrato nella pagina Statistiche (giorni di calendario, oggi incluso). */
enum class StatsPeriod(val days: Int) { DAY(1), WEEK(7), MONTH(30) }

data class StatsSummary(
    val tripCount: Int,
    val distanceKm: Double,
    /** Null se nessun viaggio del periodo ha il dato di consumo. */
    val fuelLiters: Double?,
    val totalMs: Long,
    val drivingMs: Long,
    val idleMs: Long,
) {
    /** km/h sul tempo totale a motore acceso, come un computer di bordo. */
    val avgSpeedKmh: Double?
        get() = if (totalMs > 0) distanceKm / (totalMs / 3_600_000.0) else null

    /** L/100 km; richiede almeno 0,5 km per non dare numeri assurdi su tragitti minimi. */
    val consumptionL100: Double?
        get() = consumptionL100(fuelLiters, distanceKm)

    fun cost(pricePerLiter: Double?): Double? =
        if (pricePerLiter == null || fuelLiters == null) null else fuelLiters * pricePerLiter
}

/** Una barra del grafico: un giorno (o un'ora per il periodo di 1 giorno). */
data class StatsBucket(
    val startMs: Long,
    val label: String,
    val distanceKm: Double,
    val fuelLiters: Double?,
) {
    val consumptionL100: Double? get() = consumptionL100(fuelLiters, distanceKm)
}

internal fun consumptionL100(fuelLiters: Double?, distanceKm: Double): Double? =
    if (fuelLiters == null || distanceKm < 0.5) null else fuelLiters / distanceKm * 100.0

fun TripEntity.consumptionL100(): Double? = consumptionL100(fuelLiters, distanceKm)

object TripStatistics {

    /** Inizio del periodo: mezzanotte di (oggi − giorni + 1) nel fuso locale. */
    fun periodStartMs(period: StatsPeriod, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
            .minusDays(period.days - 1L)
            .atStartOfDay(zone).toInstant().toEpochMilli()

    fun summarize(trips: List<TripEntity>): StatsSummary {
        val withFuel = trips.filter { it.fuelLiters != null }
        return StatsSummary(
            tripCount = trips.size,
            distanceKm = trips.sumOf { it.distanceKm },
            fuelLiters = if (withFuel.isEmpty()) null else withFuel.sumOf { it.fuelLiters ?: 0.0 },
            totalMs = trips.sumOf { (it.endMs - it.startMs).coerceAtLeast(0) },
            drivingMs = trips.sumOf { it.drivingMs },
            idleMs = trips.sumOf { it.idleMs },
        )
    }

    /**
     * Raggruppa i viaggi per giorno (7/30 giorni) o per fascia di 3 ore (1 giorno).
     * Un viaggio è attribuito al bucket in cui è iniziato.
     */
    fun buckets(
        trips: List<TripEntity>,
        period: StatsPeriod,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<StatsBucket> {
        val start = periodStartMs(period, nowMs, zone)
        val startDate = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        val bounds: List<Pair<Long, String>> = if (period == StatsPeriod.DAY) {
            (0 until 8).map { i ->
                val h = i * 3
                startDate.atStartOfDay(zone).plusHours(h.toLong()).toInstant().toEpochMilli() to "%02d".format(h)
            }
        } else {
            (0 until period.days).map { i ->
                val d = startDate.plusDays(i.toLong())
                d.atStartOfDay(zone).toInstant().toEpochMilli() to "${d.dayOfMonth}/${d.monthValue}"
            }
        }
        return bounds.mapIndexed { i, (from, label) ->
            val to = bounds.getOrNull(i + 1)?.first ?: Long.MAX_VALUE
            val inBucket = trips.filter { it.startMs in from until to }
            val withFuel = inBucket.filter { it.fuelLiters != null }
            StatsBucket(
                startMs = from,
                label = label,
                distanceKm = inBucket.sumOf { it.distanceKm },
                fuelLiters = if (withFuel.isEmpty()) null else withFuel.sumOf { it.fuelLiters ?: 0.0 },
            )
        }
    }
}
