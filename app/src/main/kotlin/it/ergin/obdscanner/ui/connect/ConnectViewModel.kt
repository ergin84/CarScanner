package it.ergin.obdscanner.ui.connect

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import it.ergin.obdscanner.CrashLog
import it.ergin.obdscanner.data.AppPreferences
import it.ergin.obdscanner.obd.ConnectionState
import it.ergin.obdscanner.service.ConnectionRepository
import it.ergin.obdscanner.service.ObdForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConnectUiState(
    val pairedDevices: List<BluetoothDevice> = emptyList(),
    val selectedDevice: BluetoothDevice? = null,
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val protocol: String? = null,
    val batteryVoltage: String? = null,
    val vin: String? = null,
    val autoConnect: Boolean = false,
    val autoLog: Boolean = false,
    /** Stack trace dell'ultimo crash, se presente. */
    val lastCrash: String? = null,
)

@HiltViewModel
class ConnectViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bluetoothAdapter: BluetoothAdapter?,
    private val connectionRepository: ConnectionRepository,
    private val appPreferences: AppPreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(ConnectUiState())
    val state: StateFlow<ConnectUiState> = _state.asStateFlow()

    init {
        loadPairedDevices()
        viewModelScope.launch(Dispatchers.IO) {
            val crash = CrashLog.read(context)
            _state.update { it.copy(lastCrash = crash) }
        }
        viewModelScope.launch {
            connectionRepository.state.collect { cs ->
                _state.update { it.copy(connectionState = cs) }
            }
        }
        viewModelScope.launch {
            connectionRepository.info.collect { info ->
                _state.update {
                    it.copy(protocol = info?.protocol, batteryVoltage = info?.batteryVoltage, vin = info?.vin)
                }
            }
        }
        viewModelScope.launch {
            appPreferences.autoConnect.collect { ac ->
                _state.update { it.copy(autoConnect = ac) }
            }
        }
        viewModelScope.launch {
            appPreferences.autoLog.collect { al ->
                _state.update { it.copy(autoLog = al) }
            }
        }
    }

    /** Da richiamare anche dopo la concessione del permesso BLUETOOTH_CONNECT. */
    fun loadPairedDevices() {
        val devices = runCatching {
            bluetoothAdapter?.bondedDevices?.toList() ?: emptyList()
        }.getOrDefault(emptyList())
        _state.update { it.copy(pairedDevices = devices) }

        // Preseleziona l'ultimo adattatore usato.
        viewModelScope.launch {
            if (_state.value.selectedDevice != null) return@launch
            val last = appPreferences.lastDeviceAddress.first() ?: return@launch
            devices.firstOrNull { it.address == last }?.let(::selectDevice)
        }
    }

    fun selectDevice(device: BluetoothDevice) {
        _state.update { it.copy(selectedDevice = device) }
    }

    fun connect() {
        val device = _state.value.selectedDevice ?: return
        runCatching {
            ContextCompat.startForegroundService(
                context,
                ObdForegroundService.connectIntent(context, device.address),
            )
        }.onFailure { e ->
            connectionRepository.setState(
                ConnectionState.Error("Impossibile avviare il servizio: ${e.message ?: e.javaClass.simpleName}")
            )
        }
    }

    fun disconnect() {
        if (connectionRepository.state.value is ConnectionState.Disconnected) return
        runCatching { context.startService(ObdForegroundService.disconnectIntent(context)) }
            .onFailure { connectionRepository.setState(ConnectionState.Disconnected) }
    }

    fun dismissCrash() {
        _state.update { it.copy(lastCrash = null) }
        viewModelScope.launch(Dispatchers.IO) { CrashLog.clear(context) }
    }

    fun setAutoConnect(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoConnect(enabled) }
    }

    fun setAutoLog(enabled: Boolean) {
        viewModelScope.launch { appPreferences.setAutoLog(enabled) }
    }
}
