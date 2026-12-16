package it.ergin.obdscanner.ui.dpf

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import it.ergin.obdscanner.dpf.DpfMonitor
import it.ergin.obdscanner.dpf.DpfSampleDao
import it.ergin.obdscanner.dpf.DpfSampleEntity
import it.ergin.obdscanner.dpf.RegenDao
import it.ergin.obdscanner.dpf.RegenDetector
import it.ergin.obdscanner.dpf.RegenEventEntity
import it.ergin.obdscanner.dpf.RegenState
import it.ergin.obdscanner.obd.ConnectionState
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.polling.LiveDataRepository
import it.ergin.obdscanner.service.ConnectionRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Finestra dei grafici storici. */
enum class HistoryRange(val ms: Long, val label: String, val axisLabel: String) {
    DAY(24 * 3_600_000L, "24 h", "-24 h"),
    WEEK(7 * 24 * 3_600_000L, "7 giorni", "-7 g"),
    MONTH(30 * 24 * 3_600_000L, "30 giorni", "-30 g"),
}

@HiltViewModel
class DpfViewModel @Inject constructor(
    regenDetector: RegenDetector,
    liveDataRepository: LiveDataRepository,
    connectionRepository: ConnectionRepository,
    dpfMonitor: DpfMonitor,
    private val sampleDao: DpfSampleDao,
    regenDao: RegenDao,
) : ViewModel() {

    val regenState: StateFlow<RegenState> = regenDetector.state

    val connected: StateFlow<Boolean> = connectionRepository.state
        .map { it is ConnectionState.Connected }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    /** Ultima lettura per id (standard modo 01 e DID Ford). */
    val readings: StateFlow<Map<String, Reading>> = liveDataRepository.readings

    /** Serie degli ultimi 15 minuti, alimentate dal servizio anche a schermo chiuso. */
    val liveSeries: StateFlow<Map<String, List<Pair<Long, Double>>>> = dpfMonitor.liveSeries

    private val _range = MutableStateFlow(HistoryRange.WEEK)
    val range: StateFlow<HistoryRange> = _range.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val history: StateFlow<List<DpfSampleEntity>> = _range
        .flatMapLatest { r -> sampleDao.samplesSince(System.currentTimeMillis() - r.ms) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val regenHistory: Flow<List<RegenEventEntity>> = regenDao.getAll()

    fun setRange(range: HistoryRange) {
        _range.value = range
    }
}
