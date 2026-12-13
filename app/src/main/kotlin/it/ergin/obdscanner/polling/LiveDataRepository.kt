package it.ergin.obdscanner.polling

import it.ergin.obdscanner.obd.Reading
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LiveDataRepository @Inject constructor() {

    private val _readings = MutableStateFlow<Map<String, Reading>>(emptyMap())
    val readings: StateFlow<Map<String, Reading>> get() = _readings

    var throughput: Double = 0.0
        private set

    fun attach(scheduler: PollingScheduler, scope: CoroutineScope) {
        scope.launch {
            scheduler.readings.collect { reading ->
                _readings.value = _readings.value + (reading.pidId to reading)
                throughput = scheduler.requestsPerSecond
            }
        }
    }

    fun clear() {
        _readings.value = emptyMap()
    }
}
