package it.ergin.obdscanner.ui.dtc

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import it.ergin.obdscanner.obd.ConnectionState
import it.ergin.obdscanner.obd.Dtc
import it.ergin.obdscanner.obd.ModuleDtcScanner
import it.ergin.obdscanner.obd.ModuleScanReport
import it.ergin.obdscanner.obd.ReadinessStatus
import it.ergin.obdscanner.service.ConnectionRepository
import it.ergin.obdscanner.service.ElmGateway
import it.ergin.obdscanner.service.VehicleStatusRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DtcUiState(
    val stored: List<Dtc> = emptyList(),
    val pending: List<Dtc> = emptyList(),
    val permanent: List<Dtc> = emptyList(),
    val readiness: ReadinessStatus? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val showClearConfirm: Boolean = false,
)

/** Stato della scansione DTC delle altre centraline (UDS 19 02, sola lettura). */
data class ModuleScanUiState(
    val isScanning: Boolean = false,
    val reports: List<ModuleScanReport> = emptyList(),
    val lastScanMs: Long? = null,
)

/**
 * I DTC li legge il servizio (all'avvio sessione e ogni minuto): qui si osserva
 * [VehicleStatusRepository] e si inoltrano i comandi.
 */
@HiltViewModel
class DtcViewModel @Inject constructor(
    private val vehicleStatusRepository: VehicleStatusRepository,
    private val connectionRepository: ConnectionRepository,
    private val gateway: ElmGateway,
) : ViewModel() {

    private val _moduleScan = MutableStateFlow(ModuleScanUiState())
    val moduleScan: StateFlow<ModuleScanUiState> = _moduleScan.asStateFlow()
    private var moduleJob: Job? = null

    /**
     * Interroga le centraline candidate con `19 02 FF` (solo lettura). Il polling resta attivo:
     * la sessione ELM serializza i comandi, la scansione dura qualche secondo.
     */
    fun scanModules() {
        if (moduleJob?.isActive == true || !gateway.connected.value) return
        _moduleScan.value = ModuleScanUiState(isScanning = true)
        moduleJob = viewModelScope.launch {
            val scanner = ModuleDtcScanner { cmd, timeout, header -> gateway.send(cmd, timeout, header) }
            try {
                scanner.scan { report ->
                    _moduleScan.update { it.copy(reports = it.reports + report) }
                }
            } finally {
                _moduleScan.update { it.copy(isScanning = false, lastScanMs = System.currentTimeMillis()) }
            }
        }
    }

    private val showClearConfirm = MutableStateFlow(false)

    val state: StateFlow<DtcUiState> = combine(
        vehicleStatusRepository.status,
        connectionRepository.state,
        showClearConfirm,
    ) { status, connection, confirm ->
        val notConnected = connection !is ConnectionState.Connected
        DtcUiState(
            stored = status.stored,
            pending = status.pending,
            permanent = status.permanent,
            readiness = status.readiness,
            isLoading = status.isRefreshing && status.lastCheckMs == null,
            error = status.error ?: if (notConnected && status.lastCheckMs == null) NOT_CONNECTED else null,
            showClearConfirm = confirm,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DtcUiState())

    fun refresh() {
        if (connectionRepository.state.value is ConnectionState.Connected) {
            vehicleStatusRepository.requestRefresh()
        }
    }

    fun showClearConfirm() {
        showClearConfirm.value = true
    }

    fun hideClearConfirm() {
        showClearConfirm.value = false
    }

    /** Invia il modo 04 tramite il servizio: chiamato solo dal pulsante di conferma del dialog. */
    fun clearDtcs() {
        hideClearConfirm()
        if (connectionRepository.state.value is ConnectionState.Connected) {
            vehicleStatusRepository.requestClearAll()
        }
    }

    private companion object {
        const val NOT_CONNECTED = "Non connesso: collegati all'auto dalla pagina Connessione."
    }
}
