package it.ergin.obdscanner.service

import it.ergin.obdscanner.obd.Dtc
import it.ergin.obdscanner.obd.ReadinessStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Stato diagnostico letto dalla centralina: spia MIL, codici di errore, monitor. */
data class VehicleStatus(
    /** null = non ancora letto (01 01). */
    val milOn: Boolean? = null,
    /** Numero di DTC dichiarato dalla centralina in 01 01. */
    val reportedDtcCount: Int? = null,
    val stored: List<Dtc> = emptyList(),
    val pending: List<Dtc> = emptyList(),
    val permanent: List<Dtc> = emptyList(),
    val readiness: ReadinessStatus? = null,
    val lastCheckMs: Long? = null,
    val isRefreshing: Boolean = false,
    val error: String? = null,
) {
    val activeDtcs: List<Dtc> get() = stored + pending.filter { p -> stored.none { it.code == p.code } }
}

sealed interface DtcCommand {
    data object Refresh : DtcCommand
    /** Modo 04: inviato solo dopo la conferma esplicita nella pagina Errori. */
    data object ClearAll : DtcCommand
}

@Singleton
class VehicleStatusRepository @Inject constructor() {

    private val _status = MutableStateFlow(VehicleStatus())
    val status: StateFlow<VehicleStatus> = _status.asStateFlow()

    private val _commands = MutableSharedFlow<DtcCommand>(extraBufferCapacity = 4)
    /** Raccolti dal servizio mentre la sessione è attiva. */
    val commands: SharedFlow<DtcCommand> = _commands.asSharedFlow()

    fun requestRefresh(): Boolean = _commands.tryEmit(DtcCommand.Refresh)

    fun requestClearAll(): Boolean = _commands.tryEmit(DtcCommand.ClearAll)

    fun update(transform: (VehicleStatus) -> VehicleStatus) = _status.update(transform)

    fun reset() {
        _status.value = VehicleStatus()
    }
}
