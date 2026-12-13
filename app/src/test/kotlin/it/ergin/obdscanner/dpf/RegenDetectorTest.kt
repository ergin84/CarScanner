package it.ergin.obdscanner.dpf

import it.ergin.obdscanner.obd.Reading
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RegenDetectorTest {

    private lateinit var detector: RegenDetector

    @Before
    fun setup() {
        detector = RegenDetector()
    }

    @Test
    fun `initial state is NORMAL`() {
        assertEquals(RegenPhase.NORMAL, detector.state.value.phase)
    }

    @Test
    fun `8B flag set transitions NORMAL to ACTIVE`() {
        feed8B(1.0)
        assertEquals(RegenPhase.ACTIVE, detector.state.value.phase)
    }

    @Test
    fun `8B flag cleared from ACTIVE transitions to COMPLETED`() {
        feed8B(1.0)
        feed8B(0.0)
        assertEquals(RegenPhase.COMPLETED, detector.state.value.phase)
    }

    @Test
    fun `engine off during ACTIVE transitions to INTERRUPTED`() {
        feed8B(1.0)
        detector.onEngineOff()
        assertEquals(RegenPhase.INTERRUPTED, detector.state.value.phase)
    }

    @Test
    fun `temperature spike below threshold does not trigger SUSPECTED`() {
        feedTemp(300.0)  // below 450 °C default
        assertEquals(RegenPhase.NORMAL, detector.state.value.phase)
    }

    @Test
    fun `temperature above threshold transitions to SUSPECTED immediately`() {
        feedTemp(500.0)  // above 450 °C
        assertEquals(RegenPhase.SUSPECTED, detector.state.value.phase)
    }

    @Test
    fun `reset returns to NORMAL`() {
        feed8B(1.0)
        detector.reset()
        assertEquals(RegenPhase.NORMAL, detector.state.value.phase)
    }

    @Test
    fun `max temp updated during ACTIVE`() {
        feed8B(1.0)
        feedTemp(600.0)
        feedTemp(700.0)
        feedTemp(500.0)
        assertEquals(700.0, detector.state.value.maxTempC!!, 0.001)
    }

    @Test
    fun `8B active then inactive full cycle`() {
        assertEquals(RegenPhase.NORMAL, detector.state.value.phase)
        feed8B(1.0)
        assertEquals(RegenPhase.ACTIVE, detector.state.value.phase)
        feed8B(1.0)
        assertEquals(RegenPhase.ACTIVE, detector.state.value.phase)
        feed8B(0.0)
        assertEquals(RegenPhase.COMPLETED, detector.state.value.phase)
    }

    @Test
    fun `custom temperature threshold respected`() {
        detector.tempThresholdC = 350.0
        feedTemp(400.0)  // above 350
        assertEquals(RegenPhase.SUSPECTED, detector.state.value.phase)
    }

    private fun feed8B(value: Double) {
        detector.onReading(Reading(pidId = "01_8B", value = value, unit = "", rawHex = ""))
    }

    private fun feedTemp(celsius: Double) {
        detector.onReading(Reading(pidId = "01_7C", value = celsius, unit = "°C", rawHex = ""))
    }
}
