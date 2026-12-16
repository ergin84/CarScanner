package it.ergin.obdscanner.dpf

import it.ergin.obdscanner.obd.Reading
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

private const val TEMP_THRESHOLD_DEFAULT = 450.0
private const val TEMP_ACTIVE_DURATION_MS = 30_000L
private const val TEMP_COOLDOWN_MS = 60_000L

@Singleton
class RegenDetector @Inject constructor() {

    private val _state = MutableStateFlow(RegenState())
    val state: StateFlow<RegenState> get() = _state

    var tempThresholdC: Double = TEMP_THRESHOLD_DEFAULT

    private var tempAboveThresholdSinceMs: Long? = null
    private var tempBelowThresholdSinceMs: Long? = null

    /**
     * Quando arriva la temperatura del substrato DPF (DID Ford 0612, osservato) diventa l'unica
     * fonte di temperatura: mescolarla con l'EGT 01 78 farebbe ripartire i contatori a ogni lettura.
     * TODO(verify): soglia adatta al substrato durante una rigenerazione reale.
     */
    private var hasSubstrateTemp = false

    /** Call with each new reading; detector updates state machine accordingly. */
    fun onReading(reading: Reading) {
        val now = System.currentTimeMillis()
        val current = _state.value

        when (reading.pidId) {
            "01_8B" -> {
                val regenActive = reading.value > 0.5
                when {
                    regenActive && current.phase != RegenPhase.ACTIVE -> {
                        transition(RegenPhase.ACTIVE, now, current)
                    }
                    !regenActive && current.phase == RegenPhase.ACTIVE -> {
                        transition(RegenPhase.COMPLETED, now, current)
                    }
                }
            }

            "01_7C", "01_78", DpfPids.SUBSTRATE_TEMP -> {
                if (reading.pidId == DpfPids.SUBSTRATE_TEMP) {
                    hasSubstrateTemp = true
                } else if (hasSubstrateTemp) {
                    return
                }
                val temp = reading.value
                when (current.phase) {
                    RegenPhase.NORMAL, RegenPhase.SUSPECTED -> {
                        if (temp >= tempThresholdC) {
                            if (tempAboveThresholdSinceMs == null) {
                                tempAboveThresholdSinceMs = now
                                if (current.phase == RegenPhase.NORMAL) {
                                    transition(RegenPhase.SUSPECTED, now, current)
                                }
                            } else if (now - (tempAboveThresholdSinceMs ?: now) >= TEMP_ACTIVE_DURATION_MS) {
                                transition(RegenPhase.ACTIVE, now, current)
                            }
                        } else {
                            tempAboveThresholdSinceMs = null
                        }
                    }
                    RegenPhase.ACTIVE -> {
                        // Update max temp
                        val maxTemp = maxOf(current.maxTempC ?: 0.0, temp)
                        _state.value = current.copy(
                            durationMs = now - (current.startTimeMs ?: now),
                            maxTempC = maxTemp
                        )

                        if (temp < tempThresholdC) {
                            if (tempBelowThresholdSinceMs == null) {
                                tempBelowThresholdSinceMs = now
                            } else if (now - (tempBelowThresholdSinceMs ?: now) >= TEMP_COOLDOWN_MS) {
                                transition(RegenPhase.COMPLETED, now, current)
                            }
                        } else {
                            tempBelowThresholdSinceMs = null
                        }
                    }
                    else -> {}
                }
            }
        }
    }

    fun onEngineOff() {
        val current = _state.value
        if (current.phase == RegenPhase.ACTIVE) {
            val now = System.currentTimeMillis()
            _state.value = current.copy(
                phase = RegenPhase.INTERRUPTED,
                durationMs = now - (current.startTimeMs ?: now)
            )
        }
    }

    /**
     * COMPLETED/INTERRUPTED → NORMAL (§10), dopo che l'evento è stato salvato nello storico:
     * senza questo passaggio la rigenerazione successiva non verrebbe più rilevata.
     */
    fun acknowledge() {
        val phase = _state.value.phase
        if (phase == RegenPhase.COMPLETED || phase == RegenPhase.INTERRUPTED) {
            // Non è un reset di sessione: la fonte di temperatura scelta resta valida.
            _state.value = RegenState()
            tempAboveThresholdSinceMs = null
            tempBelowThresholdSinceMs = null
        }
    }

    fun reset() {
        _state.value = RegenState()
        tempAboveThresholdSinceMs = null
        tempBelowThresholdSinceMs = null
        hasSubstrateTemp = false
    }

    private fun transition(newPhase: RegenPhase, now: Long, current: RegenState) {
        tempBelowThresholdSinceMs = null
        _state.value = when (newPhase) {
            RegenPhase.ACTIVE -> current.copy(
                phase = RegenPhase.ACTIVE,
                startTimeMs = current.startTimeMs ?: now,
                durationMs = 0
            )
            RegenPhase.SUSPECTED -> current.copy(phase = RegenPhase.SUSPECTED)
            RegenPhase.COMPLETED -> current.copy(
                phase = RegenPhase.COMPLETED,
                durationMs = now - (current.startTimeMs ?: now)
            )
            RegenPhase.INTERRUPTED -> current.copy(
                phase = RegenPhase.INTERRUPTED,
                durationMs = now - (current.startTimeMs ?: now)
            )
            RegenPhase.NORMAL -> RegenState()
        }
    }
}
