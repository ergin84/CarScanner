package it.ergin.obdscanner.oil

import it.ergin.obdscanner.obd.Reading
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject
import javax.inject.Singleton

data class OilStatus(
    val lifePercent: Double? = null,
    val kmSinceChange: Double? = null,
    val daysSinceChange: Int? = null,
    val sootMg: Double? = null,
    val pressureKpa: Double? = null,
    val tempC: Double? = null,
)

@Singleton
class OilStatusRepository @Inject constructor() {

    private val _status = MutableStateFlow(OilStatus())
    val status: StateFlow<OilStatus> get() = _status

    fun onReading(reading: Reading) {
        val current = _status.value
        _status.value = when (reading.pidId) {
            "ford_oil_life_pct" -> current.copy(lifePercent = reading.value)
            "ford_oil_km_since_change" -> current.copy(kmSinceChange = reading.value)
            "ford_oil_days_since_change" -> current.copy(daysSinceChange = reading.value.toInt())
            "ford_soot_in_oil" -> current.copy(sootMg = reading.value)
            "ford_oil_pressure_raw" -> current.copy(pressureKpa = reading.value)
            "01_5C" -> current.copy(tempC = reading.value)
            else -> current
        }
    }
}
