package it.ergin.obdscanner.service

import it.ergin.obdscanner.obd.ConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Dati letti all'avvio della sessione, mostrati nella schermata Connessione. */
data class ConnectionInfo(
    val protocol: String,
    val batteryVoltage: String?,
    val vin: String?,
)

/**
 * Stato della connessione condiviso tra [ObdForegroundService] (che lo scrive)
 * e la UI (che lo osserva). Evita il binding diretto Activity ↔ Service.
 */
@Singleton
class ConnectionRepository @Inject constructor() {

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _info = MutableStateFlow<ConnectionInfo?>(null)
    val info: StateFlow<ConnectionInfo?> = _info.asStateFlow()

    fun setState(state: ConnectionState) {
        _state.value = state
    }

    fun setInfo(info: ConnectionInfo?) {
        _info.value = info
    }
}
