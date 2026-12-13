package it.ergin.obdscanner.obd

data class MonitorResult(val supported: Boolean, val complete: Boolean)

data class ReadinessStatus(
    val milOn: Boolean,
    val dtcCount: Int,
    val monitors: Map<String, MonitorResult>,
)
