package it.ergin.obdscanner.ui.statistics

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import it.ergin.obdscanner.data.AppPreferences
import it.ergin.obdscanner.trips.StatsBucket
import it.ergin.obdscanner.trips.StatsPeriod
import it.ergin.obdscanner.trips.StatsSummary
import it.ergin.obdscanner.trips.TripDao
import it.ergin.obdscanner.trips.TripEntity
import it.ergin.obdscanner.trips.TripStatistics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

sealed interface StatisticsUiState {
    data object Loading : StatisticsUiState

    data class Content(
        val period: StatsPeriod,
        val summary: StatsSummary,
        val buckets: List<StatsBucket>,
        val trips: List<TripEntity>,
        val pricePerLiter: Double?,
    ) : StatisticsUiState {
        /** Vero se nessun viaggio ha il consumo: la centralina non espone 01 5E. */
        val fuelNotSupported: Boolean get() = trips.isNotEmpty() && summary.fuelLiters == null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatisticsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val tripDao: TripDao,
    private val prefs: AppPreferences,
) : ViewModel() {

    private val period = MutableStateFlow(StatsPeriod.WEEK)

    private val _shareEvents = MutableSharedFlow<Intent>(extraBufferCapacity = 1)
    val shareEvents: SharedFlow<Intent> = _shareEvents

    private val trips = period.flatMapLatest { p ->
        tripDao.observeSince(TripStatistics.periodStartMs(p, System.currentTimeMillis()))
            .map { p to it }
    }

    val state: StateFlow<StatisticsUiState> = combine(trips, prefs.fuelPricePerLiter) { (p, list), price ->
        StatisticsUiState.Content(
            period = p,
            summary = TripStatistics.summarize(list),
            buckets = TripStatistics.buckets(list, p, System.currentTimeMillis()),
            trips = list,
            pricePerLiter = price?.toDouble(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatisticsUiState.Loading)

    fun setPeriod(p: StatsPeriod) {
        period.value = p
    }

    fun setPrice(price: Float?) = viewModelScope.launch { prefs.setFuelPricePerLiter(price) }

    fun deleteTripsInPeriod() = viewModelScope.launch {
        tripDao.deleteSince(TripStatistics.periodStartMs(period.value, System.currentTimeMillis()))
    }

    /** CSV dei viaggi del periodo, condiviso con lo share sheet (FileProvider, cartella exports/). */
    fun exportCsv() = viewModelScope.launch {
        val content = state.value as? StatisticsUiState.Content ?: return@launch
        val intent = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.getExternalFilesDir(null), "exports").apply { mkdirs() }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val file = File(dir, "viaggi_$stamp.csv")
                file.writeText(tripsCsv(content.trips, content.pricePerLiter))
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/csv")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .putExtra(Intent.EXTRA_SUBJECT, file.name)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                Intent.createChooser(send, "Esporta viaggi")
            }.getOrNull()
        }
        if (intent != null) _shareEvents.tryEmit(intent)
    }
}

/** Separatore `;` e virgola decimale: si apre direttamente in Excel/LibreOffice in italiano. */
internal fun tripsCsv(trips: List<TripEntity>, pricePerLiter: Double?): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ITALY)
    fun d(v: Double?, digits: Int) = v?.let { String.format(Locale.ITALY, "%.${digits}f", it) } ?: ""
    val sb = StringBuilder("inizio;fine;km;litri;l_100km;km_h_media;guida_min;minimo_min;vel_max;costo_eur\n")
    for (t in trips.sortedBy { it.startMs }) {
        val totalH = (t.endMs - t.startMs) / 3_600_000.0
        val l100 = if (t.fuelLiters != null && t.distanceKm >= 0.5) t.fuelLiters / t.distanceKm * 100 else null
        sb.append(fmt.format(Date(t.startMs))).append(';')
            .append(fmt.format(Date(t.endMs))).append(';')
            .append(d(t.distanceKm, 2)).append(';')
            .append(d(t.fuelLiters, 3)).append(';')
            .append(d(l100, 1)).append(';')
            .append(d(if (totalH > 0) t.distanceKm / totalH else null, 1)).append(';')
            .append(d(t.drivingMs / 60_000.0, 1)).append(';')
            .append(d(t.idleMs / 60_000.0, 1)).append(';')
            .append(d(t.maxSpeedKmh, 0)).append(';')
            .append(d(if (pricePerLiter != null && t.fuelLiters != null) t.fuelLiters * pricePerLiter else null, 2))
            .append('\n')
    }
    return sb.toString()
}
