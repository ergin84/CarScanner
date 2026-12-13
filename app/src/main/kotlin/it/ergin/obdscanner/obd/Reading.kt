package it.ergin.obdscanner.obd

data class Reading(
    val pidId: String,
    val value: Double,
    val unit: String,
    val rawHex: String,
    val timestampMs: Long = System.currentTimeMillis(),
)
