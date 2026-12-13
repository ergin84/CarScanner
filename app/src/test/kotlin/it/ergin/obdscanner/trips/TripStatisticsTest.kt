package it.ergin.obdscanner.trips

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TripStatisticsTest {

    private val zone = ZoneId.of("Europe/Rome")

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private fun trip(start: Long, minutes: Int, km: Double, liters: Double?, idleMin: Int = 0) = TripEntity(
        sessionId = null, vin = null,
        startMs = start, endMs = start + minutes * 60_000L,
        distanceKm = km, fuelLiters = liters,
        drivingMs = (minutes - idleMin) * 60_000L, idleMs = idleMin * 60_000L,
        maxSpeedKmh = 0.0,
    )

    @Test
    fun `period start is midnight of first day`() {
        val now = ms(2026, 12, 10, 15, 30)
        assertEquals(ms(2026, 12, 10, 0), TripStatistics.periodStartMs(StatsPeriod.DAY, now, zone))
        assertEquals(ms(2026, 12, 4, 0), TripStatistics.periodStartMs(StatsPeriod.WEEK, now, zone))
        assertEquals(ms(2026, 11, 11, 0), TripStatistics.periodStartMs(StatsPeriod.MONTH, now, zone))
    }

    @Test
    fun `summary sums trips and computes consumption and cost`() {
        val trips = listOf(
            trip(ms(2026, 12, 9, 8), 30, 20.0, 1.2, idleMin = 5),
            trip(ms(2026, 12, 10, 18), 30, 30.0, 1.8),
        )
        val s = TripStatistics.summarize(trips)
        assertEquals(50.0, s.distanceKm, 1e-9)
        assertEquals(3.0, s.fuelLiters ?: 0.0, 1e-9)
        assertEquals(6.0, s.consumptionL100 ?: 0.0, 1e-9)
        assertEquals(50.0, s.avgSpeedKmh ?: 0.0, 1e-9) // 50 km in 1 h
        assertEquals(5.25, s.cost(1.75) ?: 0.0, 1e-9)
        assertEquals(5 * 60_000L, s.idleMs)
        assertNull(s.cost(null))
    }

    @Test
    fun `fuel unknown when no trip has fuel data`() {
        val s = TripStatistics.summarize(listOf(trip(ms(2026, 12, 10, 8), 10, 5.0, null)))
        assertNull(s.fuelLiters)
        assertNull(s.consumptionL100)
        assertNull(s.cost(1.8))
    }

    @Test
    fun `consumption not computed on very short distance`() {
        val s = TripStatistics.summarize(listOf(trip(ms(2026, 12, 10, 8), 5, 0.2, 0.05)))
        assertNull(s.consumptionL100)
    }

    @Test
    fun `weekly buckets are one per day, trips assigned by start`() {
        val now = ms(2026, 12, 10, 20)
        val trips = listOf(
            trip(ms(2026, 12, 10, 8), 30, 20.0, 1.2),
            trip(ms(2026, 12, 10, 18), 30, 10.0, 0.8),
            trip(ms(2026, 12, 4, 9), 30, 5.0, null),
        )
        val b = TripStatistics.buckets(trips, StatsPeriod.WEEK, now, zone)
        assertEquals(7, b.size)
        assertEquals("4/12", b.first().label)
        assertEquals("10/12", b.last().label)
        assertEquals(5.0, b.first().distanceKm, 1e-9)
        assertNull(b.first().fuelLiters)
        assertEquals(30.0, b.last().distanceKm, 1e-9)
        assertEquals(2.0 / 30.0 * 100, b.last().consumptionL100 ?: 0.0, 1e-9)
    }

    @Test
    fun `daily period uses eight 3-hour buckets`() {
        val now = ms(2026, 12, 10, 20)
        val b = TripStatistics.buckets(listOf(trip(ms(2026, 12, 10, 7), 20, 12.0, 1.0)), StatsPeriod.DAY, now, zone)
        assertEquals(8, b.size)
        assertEquals("06", b[2].label)
        assertEquals(12.0, b[2].distanceKm, 1e-9)
    }
}
