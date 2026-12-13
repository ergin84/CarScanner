package it.ergin.obdscanner.ui.dashboard

import it.ergin.obdscanner.dpf.RegenPhase
import it.ergin.obdscanner.dpf.RegenState
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.service.VehicleStatus

enum class LightKind { ENGINE, DPF, COOLANT, BATTERY, DTC_PENDING }

enum class LightLevel {
    /** Spenta. */
    OFF,
    /** Blu: informativa (es. motore freddo). */
    INFO,
    /** Ambra. */
    WARNING,
    /** Rossa. */
    CRITICAL,
}

data class WarningLight(
    val kind: LightKind,
    val level: LightLevel,
    val label: String,
    /** Lampeggiante, come la spia DPF durante la rigenerazione. */
    val blinking: Boolean = false,
)

/**
 * Spie del cruscotto. Solo la MIL arriva dalla centralina (01 01); le altre sono
 * soglie indicative calcolate dall'app sui valori live.
 */
object WarningLights {

    const val COOLANT_COLD_C = 60.0
    const val COOLANT_HOT_C = 110.0
    const val BATTERY_LOW_RUNNING_V = 12.8
    const val BATTERY_HIGH_V = 15.2
    const val BATTERY_LOW_ENGINE_OFF_V = 11.8
    const val ENGINE_RUNNING_RPM = 500.0

    fun compute(
        readings: Map<String, Reading>,
        regen: RegenState,
        vehicle: VehicleStatus,
    ): List<WarningLight> {
        val rpm = readings["01_0C"]?.value
        val coolant = readings["01_05"]?.value
        val voltage = readings["01_42"]?.value

        val engine = when {
            vehicle.milOn == true -> WarningLight(LightKind.ENGINE, LightLevel.WARNING, "Motore")
            else -> WarningLight(LightKind.ENGINE, LightLevel.OFF, "Motore")
        }

        val dpf = when (regen.phase) {
            RegenPhase.ACTIVE -> WarningLight(LightKind.DPF, LightLevel.WARNING, "DPF", blinking = true)
            RegenPhase.SUSPECTED -> WarningLight(LightKind.DPF, LightLevel.INFO, "DPF")
            RegenPhase.INTERRUPTED -> WarningLight(LightKind.DPF, LightLevel.WARNING, "DPF")
            else -> WarningLight(LightKind.DPF, LightLevel.OFF, "DPF")
        }

        val coolantLight = when {
            coolant == null -> WarningLight(LightKind.COOLANT, LightLevel.OFF, "Liquido")
            coolant >= COOLANT_HOT_C -> WarningLight(LightKind.COOLANT, LightLevel.CRITICAL, "Liquido")
            coolant < COOLANT_COLD_C -> WarningLight(LightKind.COOLANT, LightLevel.INFO, "Freddo")
            else -> WarningLight(LightKind.COOLANT, LightLevel.OFF, "Liquido")
        }

        val engineRunning = rpm != null && rpm > ENGINE_RUNNING_RPM
        val battery = when {
            voltage == null -> LightLevel.OFF
            engineRunning && (voltage < BATTERY_LOW_RUNNING_V || voltage > BATTERY_HIGH_V) -> LightLevel.CRITICAL
            !engineRunning && voltage < BATTERY_LOW_ENGINE_OFF_V -> LightLevel.WARNING
            else -> LightLevel.OFF
        }.let { WarningLight(LightKind.BATTERY, it, "Batteria") }

        val pending = if (vehicle.pending.isNotEmpty()) LightLevel.INFO else LightLevel.OFF
        val dtcPending = WarningLight(LightKind.DTC_PENDING, pending, "Pendenti")

        return listOf(engine, dpf, coolantLight, battery, dtcPending)
    }
}
