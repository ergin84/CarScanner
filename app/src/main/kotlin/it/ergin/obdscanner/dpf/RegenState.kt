package it.ergin.obdscanner.dpf

enum class RegenOutcome { COMPLETED, INTERRUPTED }

enum class RegenPhase { NORMAL, SUSPECTED, ACTIVE, COMPLETED, INTERRUPTED }

data class RegenState(
    val phase: RegenPhase = RegenPhase.NORMAL,
    val startTimeMs: Long? = null,
    val durationMs: Long = 0,
    val maxTempC: Double? = null,
)
