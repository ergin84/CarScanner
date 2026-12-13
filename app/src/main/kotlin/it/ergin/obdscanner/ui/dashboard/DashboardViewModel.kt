package it.ergin.obdscanner.ui.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import it.ergin.obdscanner.dpf.RegenDetector
import it.ergin.obdscanner.dpf.RegenState
import it.ergin.obdscanner.obd.ConnectionState
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.polling.LiveDataRepository
import it.ergin.obdscanner.service.ConnectionRepository
import it.ergin.obdscanner.service.VehicleStatus
import it.ergin.obdscanner.service.VehicleStatusRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class DashboardUiState(
    val connection: ConnectionState = ConnectionState.Disconnected,
    val readings: Map<String, Reading> = emptyMap(),
    val regen: RegenState = RegenState(),
    val vehicle: VehicleStatus = VehicleStatus(),
    val lights: List<WarningLight> = emptyList(),
) {
    fun value(pidId: String): Double? = readings[pidId]?.value
}

@HiltViewModel
class DashboardViewModel @Inject constructor(
    liveDataRepository: LiveDataRepository,
    regenDetector: RegenDetector,
    vehicleStatusRepository: VehicleStatusRepository,
    connectionRepository: ConnectionRepository,
) : ViewModel() {

    val state: StateFlow<DashboardUiState> = combine(
        connectionRepository.state,
        liveDataRepository.readings,
        regenDetector.state,
        vehicleStatusRepository.status,
    ) { connection, readings, regen, vehicle ->
        DashboardUiState(
            connection = connection,
            readings = readings,
            regen = regen,
            vehicle = vehicle,
            lights = WarningLights.compute(readings, regen, vehicle),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DashboardUiState())
}
