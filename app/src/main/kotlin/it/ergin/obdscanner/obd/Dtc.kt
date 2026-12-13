package it.ergin.obdscanner.obd

enum class DtcType { STORED, PENDING, PERMANENT }

data class Dtc(
    val code: String,
    val type: DtcType,
    val description: String? = null,
)
