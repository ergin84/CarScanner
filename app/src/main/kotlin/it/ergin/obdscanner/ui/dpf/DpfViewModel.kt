package it.ergin.obdscanner.ui.dpf

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import it.ergin.obdscanner.dpf.RegenDetector
import it.ergin.obdscanner.dpf.RegenEventEntity
import it.ergin.obdscanner.dpf.RegenRepository
import it.ergin.obdscanner.dpf.RegenState
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.polling.LiveDataRepository
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@HiltViewModel
class DpfViewModel @Inject constructor(
    private val regenDetector: RegenDetector,
    private val liveDataRepository: LiveDataRepository,
) : ViewModel() {

    var regenRepository: RegenRepository? = null

    val regenState: StateFlow<RegenState> = regenDetector.state

    val dpfTempInlet: StateFlow<Reading?> = liveDataRepository.readings
        .map { it["01_7C"] }
        .stateIn(kotlinx.coroutines.GlobalScope, SharingStarted.WhileSubscribed(5000), null)

    val dpfTempOutlet: StateFlow<Reading?> = liveDataRepository.readings
        .map { it["01_7C_out"] }
        .stateIn(kotlinx.coroutines.GlobalScope, SharingStarted.WhileSubscribed(5000), null)

    val dpfDeltaP: StateFlow<Reading?> = liveDataRepository.readings
        .map { it["01_7A"] }
        .stateIn(kotlinx.coroutines.GlobalScope, SharingStarted.WhileSubscribed(5000), null)

    val regenHistory: Flow<List<RegenEventEntity>>
        get() = regenRepository?.history ?: flowOf(emptyList())
}
