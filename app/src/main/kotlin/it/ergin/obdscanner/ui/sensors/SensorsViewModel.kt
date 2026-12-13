package it.ergin.obdscanner.ui.sensors

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.obd.pid.PidDefinition
import it.ergin.obdscanner.polling.LiveDataRepository
import it.ergin.obdscanner.service.ElmGateway
import kotlinx.coroutines.flow.*
import javax.inject.Inject

data class SensorItem(
    val pid: PidDefinition,
    val reading: Reading?,
)

data class SensorsUiState(
    /** False se non c'è una sessione: la lista dei PID supportati non è nota. */
    val connected: Boolean = false,
    val categories: List<String> = emptyList(),
    val sensors: List<SensorItem> = emptyList(),
)

/**
 * Mostra solo i PID che l'auto supporta (CLAUDE.md §6.1): la lista arriva dal servizio
 * tramite [ElmGateway.activePids] dopo la discovery.
 */
@HiltViewModel
class SensorsViewModel @Inject constructor(
    liveDataRepository: LiveDataRepository,
    gateway: ElmGateway,
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()

    val state: StateFlow<SensorsUiState> = combine(
        gateway.activePids,
        liveDataRepository.readings,
        _searchQuery,
        _selectedCategory,
    ) { pids, readings, query, category ->
        SensorsUiState(
            connected = pids.isNotEmpty(),
            categories = pids.map { it.category }.distinct().sorted(),
            sensors = pids
                .filter { pid ->
                    (category == null || pid.category == category) &&
                        (query.isEmpty() || pid.name.contains(query, ignoreCase = true) ||
                            pid.id.contains(query, ignoreCase = true))
                }
                .map { pid -> SensorItem(pid = pid, reading = readings[pid.id]) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SensorsUiState())

    fun setSearchQuery(query: String) { _searchQuery.value = query }
    fun setCategory(category: String?) { _selectedCategory.value = category }
}
