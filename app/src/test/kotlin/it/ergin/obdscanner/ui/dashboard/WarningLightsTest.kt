package it.ergin.obdscanner.ui.dashboard

import it.ergin.obdscanner.dpf.RegenPhase
import it.ergin.obdscanner.dpf.RegenState
import it.ergin.obdscanner.obd.Dtc
import it.ergin.obdscanner.obd.DtcType
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.service.VehicleStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WarningLightsTest {

    private fun readings(vararg pairs: Pair<String, Double>) =
        pairs.associate { (id, v) -> id to Reading(id, v, "", "") }

    private fun List<WarningLight>.of(kind: LightKind) = first { it.kind == kind }

    @Test
    fun `all lights off at warm idle with no codes`() {
        val lights = WarningLights.compute(
            readings("01_0C" to 798.0, "01_05" to 85.0, "01_42" to 14.4),
            RegenState(), VehicleStatus(milOn = false),
        )
        assertTrue(lights.all { it.level == LightLevel.OFF })
    }

    @Test
    fun `MIL from ECU lights engine amber`() {
        val lights = WarningLights.compute(emptyMap(), RegenState(), VehicleStatus(milOn = true))
        assertEquals(LightLevel.WARNING, lights.of(LightKind.ENGINE).level)
    }

    @Test
    fun `active regeneration blinks DPF light`() {
        val light = WarningLights.compute(emptyMap(), RegenState(phase = RegenPhase.ACTIVE), VehicleStatus())
            .of(LightKind.DPF)
        assertEquals(LightLevel.WARNING, light.level)
        assertTrue(light.blinking)
    }

    @Test
    fun `cold engine shows blue coolant and overheating red`() {
        assertEquals(
            LightLevel.INFO,
            WarningLights.compute(readings("01_05" to 40.0), RegenState(), VehicleStatus()).of(LightKind.COOLANT).level,
        )
        assertEquals(
            LightLevel.CRITICAL,
            WarningLights.compute(readings("01_05" to 112.0), RegenState(), VehicleStatus()).of(LightKind.COOLANT).level,
        )
    }

    @Test
    fun `battery not charging with engine running is critical`() {
        val light = WarningLights.compute(
            readings("01_0C" to 800.0, "01_42" to 12.3), RegenState(), VehicleStatus(),
        ).of(LightKind.BATTERY)
        assertEquals(LightLevel.CRITICAL, light.level)
    }

    @Test
    fun `12_3 V with engine off is normal`() {
        val light = WarningLights.compute(
            readings("01_0C" to 0.0, "01_42" to 12.3), RegenState(), VehicleStatus(),
        ).of(LightKind.BATTERY)
        assertEquals(LightLevel.OFF, light.level)
    }

    @Test
    fun `pending codes light info`() {
        val vehicle = VehicleStatus(pending = listOf(Dtc("P0401", DtcType.PENDING)))
        assertEquals(
            LightLevel.INFO,
            WarningLights.compute(emptyMap(), RegenState(), vehicle).of(LightKind.DTC_PENDING).level,
        )
    }
}
