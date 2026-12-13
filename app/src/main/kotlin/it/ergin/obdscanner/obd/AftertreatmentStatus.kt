package it.ergin.obdscanner.obd

data class AftertreatmentStatus(
    val regenActive: Boolean,
    val averageDistanceBetweenRegens: Int?,
    val averageTimeBetweenRegens: Int?,
)
