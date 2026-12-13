package it.ergin.obdscanner.trips

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripTrackerTest {

    private val t0 = 1_000_000L

    @Test
    fun `36 km h for 100 s gives 1 km and 1 L at 36 L h`() {
        val acc = TripAccumulator(t0)
        // Campioni ogni 500 ms per 100 s a 36 km/h, consumo 36 L/h.
        var t = t0
        while (t <= t0 + 100_000) {
            acc.onReading(PID_SPEED, 36.0, t)
            acc.onReading(PID_FUEL_RATE, 36.0, t)
            t += 500
        }
        val totals = acc.current
        assertEquals(1.0, totals.distanceKm, 1e-6)
        assertEquals(1.0, totals.fuelLiters ?: -1.0, 1e-6)
        assertEquals(100_000L, totals.drivingMs)
        assertEquals(0L, totals.idleMs)
        assertEquals(36.0, totals.maxSpeedKmh, 0.0)
    }

    @Test
    fun `speed zero counts as idle time, not distance`() {
        val acc = TripAccumulator(t0)
        for (i in 0..20) acc.onReading(PID_SPEED, 0.0, t0 + i * 1000L)
        assertEquals(0.0, acc.current.distanceKm, 0.0)
        assertEquals(20_000L, acc.current.idleMs)
        assertEquals(0L, acc.current.drivingMs)
    }

    @Test
    fun `gap longer than maxGap is not integrated`() {
        val acc = TripAccumulator(t0, maxGapMs = 10_000)
        acc.onReading(PID_SPEED, 100.0, t0)
        // 60 s di silenzio (es. polling fermo): non devono diventare 1,67 km fantasma.
        acc.onReading(PID_SPEED, 100.0, t0 + 60_000)
        assertEquals(0.0, acc.current.distanceKm, 0.0)
    }

    @Test
    fun `fuel stays null when fuel rate never arrives`() {
        val acc = TripAccumulator(t0)
        for (i in 0..10) acc.onReading(PID_SPEED, 50.0, t0 + i * 1000L)
        assertNull(acc.current.fuelLiters)
        assertTrue(acc.current.distanceKm > 0)
    }

    @Test
    fun `trip starts with rpm above zero and ends after 5 s of rpm zero`() {
        val tracker = TripTracker(minTripMs = 60_000, engineOffMs = 5_000)
        assertNull(tracker.onReading(PID_RPM, 0.0, t0)) // quadro acceso, motore spento
        val started = tracker.onReading(PID_RPM, 800.0, t0 + 1000)
        assertTrue(started is TripTracker.Event.Started)

        var t = t0 + 1000
        while (t < t0 + 121_000) {
            tracker.onReading(PID_RPM, 1500.0, t)
            tracker.onReading(PID_SPEED, 60.0, t)
            t += 1000
        }
        // Motore spento: arrivano giri 0 e velocità 0.
        // Può arrivare un checkpoint, ma il viaggio non deve chiudersi prima di 5 s.
        assertFalse(tracker.onReading(PID_RPM, 0.0, t) is TripTracker.Event.Ended)
        tracker.onReading(PID_SPEED, 0.0, t)
        assertFalse(tracker.onReading(PID_RPM, 0.0, t + 3000) is TripTracker.Event.Ended)
        tracker.onReading(PID_SPEED, 0.0, t + 3000)
        val ended = tracker.onReading(PID_RPM, 0.0, t + 5000)
        assertTrue(ended is TripTracker.Event.Ended)
        ended as TripTracker.Event.Ended
        assertTrue(ended.keep)
        assertEquals(2.0, ended.totals.distanceKm, 0.01) // 120 s a 60 km/h
        assertFalse(tracker.isActive)
    }

    @Test
    fun `short trip is discarded`() {
        val tracker = TripTracker(minTripMs = 60_000)
        tracker.onReading(PID_RPM, 800.0, t0)
        tracker.onReading(PID_RPM, 800.0, t0 + 10_000)
        val ended = tracker.finish(t0 + 10_000)
        assertTrue(ended is TripTracker.Event.Ended)
        assertFalse((ended as TripTracker.Event.Ended).keep)
    }

    @Test
    fun `silence from ECU closes the trip`() {
        val tracker = TripTracker(silenceMs = 15_000)
        tracker.onReading(PID_RPM, 800.0, t0)
        assertNull(tracker.onTick(t0 + 10_000))
        assertNotNull(tracker.onTick(t0 + 15_000))
        assertFalse(tracker.isActive)
    }

    @Test
    fun `checkpoint emitted every 30 s`() {
        val tracker = TripTracker(checkpointMs = 30_000)
        tracker.onReading(PID_RPM, 800.0, t0)
        val events = (1..65).mapNotNull { tracker.onReading(PID_RPM, 800.0, t0 + it * 1000L) }
        assertEquals(2, events.count { it is TripTracker.Event.Checkpoint })
    }

    @Test
    fun `finish without trip returns null`() {
        assertNull(TripTracker().finish(t0))
    }
}
