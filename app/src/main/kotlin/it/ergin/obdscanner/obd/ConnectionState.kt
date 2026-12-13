package it.ergin.obdscanner.obd

sealed class ConnectionState {
    object Disconnected : ConnectionState()
    object Connecting : ConnectionState()
    object Initializing : ConnectionState()
    data class Connected(val protocol: String) : ConnectionState()
    data class Error(val reason: String) : ConnectionState()
}
