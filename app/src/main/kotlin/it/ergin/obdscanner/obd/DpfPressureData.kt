package it.ergin.obdscanner.obd

data class DpfPressureData(
    /** Null se la centralina dichiara il valore non supportato. */
    val deltaKpa: Double?,
    val inletKpa: Double?,
    val outletKpa: Double?,
)
