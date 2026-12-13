package it.ergin.obdscanner.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "obd_prefs")

class AppPreferences(private val context: Context) {

    private val store = context.dataStore

    companion object {
        val LAST_DEVICE_ADDRESS = stringPreferencesKey("last_device_address")
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val AUTO_LOG = booleanPreferencesKey("auto_log")
        val THEME = stringPreferencesKey("theme")  // "system", "light", "dark"
        val POLLING_FREQ_FAST_MS = intPreferencesKey("polling_fast_ms")
        val POLLING_FREQ_MEDIUM_CYCLES = intPreferencesKey("polling_medium_cycles")
        val POLLING_FREQ_SLOW_CYCLES = intPreferencesKey("polling_slow_cycles")
        val MULTI_PID_ENABLED = booleanPreferencesKey("multi_pid_enabled")
        val DPF_TEMP_THRESHOLD = floatPreferencesKey("dpf_temp_threshold")
        val SOOT_ALERT_THRESHOLD = floatPreferencesKey("soot_alert_threshold")
        val OIL_LIFE_ALERT_PCT = intPreferencesKey("oil_life_alert_pct")
        val DEFAULT_MODE22_HEADER = stringPreferencesKey("default_mode22_header")
        val FUEL_PRICE_PER_LITER = floatPreferencesKey("fuel_price_per_liter")
    }

    val lastDeviceAddress: Flow<String?> = store.data.map { it[LAST_DEVICE_ADDRESS] }
    val autoConnect: Flow<Boolean> = store.data.map { it[AUTO_CONNECT] ?: false }
    val autoLog: Flow<Boolean> = store.data.map { it[AUTO_LOG] ?: false }
    val theme: Flow<String> = store.data.map { it[THEME] ?: "system" }
    val multiPidEnabled: Flow<Boolean> = store.data.map { it[MULTI_PID_ENABLED] ?: false }
    val dpfTempThreshold: Flow<Float> = store.data.map { it[DPF_TEMP_THRESHOLD] ?: 450f }
    val sootAlertThreshold: Flow<Float> = store.data.map { it[SOOT_ALERT_THRESHOLD] ?: 80f }
    val oilLifeAlertPct: Flow<Int> = store.data.map { it[OIL_LIFE_ALERT_PCT] ?: 20 }
    /** €/L impostato dall'utente per il calcolo della spesa; null = non impostato. */
    val fuelPricePerLiter: Flow<Float?> = store.data.map { it[FUEL_PRICE_PER_LITER] }

    suspend fun setLastDeviceAddress(address: String) {
        store.edit { it[LAST_DEVICE_ADDRESS] = address }
    }

    suspend fun setAutoConnect(enabled: Boolean) {
        store.edit { it[AUTO_CONNECT] = enabled }
    }

    suspend fun setAutoLog(enabled: Boolean) {
        store.edit { it[AUTO_LOG] = enabled }
    }

    suspend fun setTheme(theme: String) {
        store.edit { it[THEME] = theme }
    }

    suspend fun setMultiPidEnabled(enabled: Boolean) {
        store.edit { it[MULTI_PID_ENABLED] = enabled }
    }

    suspend fun setDpfTempThreshold(threshold: Float) {
        store.edit { it[DPF_TEMP_THRESHOLD] = threshold }
    }

    suspend fun setSootAlertThreshold(threshold: Float) {
        store.edit { it[SOOT_ALERT_THRESHOLD] = threshold }
    }

    suspend fun setOilLifeAlertPct(pct: Int) {
        store.edit { it[OIL_LIFE_ALERT_PCT] = pct }
    }

    suspend fun setFuelPricePerLiter(price: Float?) {
        store.edit { if (price == null) it.remove(FUEL_PRICE_PER_LITER) else it[FUEL_PRICE_PER_LITER] = price }
    }
}
