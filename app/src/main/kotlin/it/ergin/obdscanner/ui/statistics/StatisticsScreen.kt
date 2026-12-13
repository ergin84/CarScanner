package it.ergin.obdscanner.ui.statistics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.EuroSymbol
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.trips.StatsPeriod
import it.ergin.obdscanner.trips.TripEntity
import it.ergin.obdscanner.trips.consumptionL100
import it.ergin.obdscanner.ui.components.BarDotChart
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatisticsScreen(viewModel: StatisticsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var showPriceDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.shareEvents.collect { context.startActivity(it) }
    }

    when (val s = state) {
        StatisticsUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is StatisticsUiState.Content -> StatisticsContent(
            state = s,
            onPeriod = viewModel::setPeriod,
            onExport = { viewModel.exportCsv() },
            onDelete = { showDeleteConfirm = true },
            onPrice = { showPriceDialog = true },
        )
    }

    val content = state as? StatisticsUiState.Content
    if (showPriceDialog) {
        FuelPriceDialog(
            current = content?.pricePerLiter?.toFloat(),
            onDismiss = { showPriceDialog = false },
            onConfirm = {
                viewModel.setPrice(it)
                showPriceDialog = false
            },
        )
    }
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.stat_elimina_titolo)) },
            text = { Text(stringResource(R.string.stat_elimina_testo, periodLabel(content?.period ?: StatsPeriod.WEEK))) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteTripsInPeriod()
                    showDeleteConfirm = false
                }) { Text(stringResource(R.string.elimina)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(R.string.annulla)) }
            },
        )
    }
}

@Composable
private fun StatisticsContent(
    state: StatisticsUiState.Content,
    onPeriod: (StatsPeriod) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onPrice: () -> Unit,
) {
    val summary = state.summary
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onExport, enabled = state.trips.isNotEmpty()) {
                    Icon(Icons.Filled.IosShare, contentDescription = stringResource(R.string.stat_esporta))
                }
                IconButton(onClick = onDelete, enabled = state.trips.isNotEmpty()) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = stringResource(R.string.elimina))
                }
                IconButton(onClick = onPrice) {
                    Icon(Icons.Filled.EuroSymbol, contentDescription = stringResource(R.string.stat_prezzo_carburante))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatsPeriod.entries.forEach { p ->
                    FilterChip(
                        selected = state.period == p,
                        onClick = { onPeriod(p) },
                        label = { Text(periodLabel(p)) },
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(stringResource(R.string.stat_distanza), "%.1f".format(summary.distanceKm), "km", Modifier.weight(1f))
                StatCard(
                    stringResource(R.string.stat_velocita_media),
                    summary.avgSpeedKmh?.let { "%.0f".format(it) } ?: "–",
                    "km/h",
                    Modifier.weight(1f),
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(
                    stringResource(R.string.stat_carburante),
                    summary.fuelLiters?.let { "%.2f".format(it) } ?: "n.d.",
                    "L",
                    Modifier.weight(1f),
                )
                StatCard(
                    stringResource(R.string.stat_consumo),
                    summary.consumptionL100?.let { "%.1f".format(it) } ?: "–",
                    "L/100 km",
                    Modifier.weight(1f),
                )
            }
        }
        item {
            val cost = summary.cost(state.pricePerLiter)
            StatCard(
                title = stringResource(R.string.stat_costi),
                value = cost?.let { "%.2f".format(it) } ?: "–",
                unit = "€",
                modifier = Modifier.fillMaxWidth().clickable(onClick = onPrice),
                footnote = state.pricePerLiter?.let { stringResource(R.string.stat_prezzo_attuale, "%.3f".format(it)) }
                    ?: stringResource(R.string.stat_imposta_prezzo),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatCard(stringResource(R.string.stat_tempo_totale), formatDuration(summary.totalMs), null, Modifier.weight(1f))
                StatCard(stringResource(R.string.stat_tempo_guida), formatDuration(summary.drivingMs), null, Modifier.weight(1f))
                StatCard(stringResource(R.string.stat_tempo_minimo), formatDuration(summary.idleMs), null, Modifier.weight(1f))
            }
        }

        if (state.fuelNotSupported) {
            item {
                Text(
                    stringResource(R.string.stat_consumo_non_supportato),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        item { ChartCard(state) }

        item {
            Text(
                stringResource(R.string.stat_viaggi, summary.tripCount),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (state.trips.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.stat_nessun_viaggio),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(state.trips, key = { it.id }) { trip -> TripCard(trip, state.pricePerLiter) }

        item {
            Text(
                stringResource(R.string.stat_nota_stima),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun periodLabel(p: StatsPeriod): String = when (p) {
    StatsPeriod.DAY -> stringResource(R.string.stat_oggi)
    StatsPeriod.WEEK -> stringResource(R.string.stat_7_giorni)
    StatsPeriod.MONTH -> stringResource(R.string.stat_30_giorni)
}

@Composable
private fun StatCard(
    title: String,
    value: String,
    unit: String?,
    modifier: Modifier = Modifier,
    footnote: String? = null,
) {
    Card(modifier = modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
                if (unit != null) {
                    Spacer(Modifier.width(4.dp))
                    Text(unit, style = MaterialTheme.typography.bodySmall, modifier = Modifier.alignByBaseline())
                }
            }
            if (footnote != null) {
                Text(footnote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ChartCard(state: StatisticsUiState.Content) {
    val barColor = MaterialTheme.colorScheme.primary
    val dotColor = MaterialTheme.colorScheme.tertiary
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.stat_grafico_titolo), style = MaterialTheme.typography.titleSmall)
            BarDotChart(
                labels = state.buckets.map { it.label },
                bars = state.buckets.map { it.distanceKm },
                dots = state.buckets.map { it.consumptionL100 },
                barColor = barColor,
                dotColor = dotColor,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendItem(barColor, "km", RoundedCornerShape(2.dp))
                LegendItem(dotColor, "L/100 km", CircleShape)
            }
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String, shape: androidx.compose.ui.graphics.Shape) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(color = color, shape = shape, modifier = Modifier.size(10.dp).clip(shape)) {}
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TripCard(trip: TripEntity, pricePerLiter: Double?) {
    val day = remember(trip.startMs) { SimpleDateFormat("EEE d MMM", Locale.ITALY).format(Date(trip.startMs)) }
    val time = remember(trip.startMs, trip.endMs) {
        val f = SimpleDateFormat("HH:mm", Locale.ITALY)
        "${f.format(Date(trip.startMs))} – ${f.format(Date(trip.endMs))}"
    }
    val totalH = (trip.endMs - trip.startMs) / 3_600_000.0
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(day.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold)
                Text(time, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TripValue("%.1f".format(trip.distanceKm), "km")
                TripValue(if (totalH > 0) "%.0f".format(trip.distanceKm / totalH) else "–", "km/h")
                TripValue(trip.fuelLiters?.let { "%.2f".format(it) } ?: "n.d.", "L")
                TripValue(trip.consumptionL100()?.let { "%.1f".format(it) } ?: "–", "L/100")
                TripValue(
                    if (pricePerLiter != null && trip.fuelLiters != null) "%.2f".format(trip.fuelLiters * pricePerLiter) else "–",
                    "€",
                )
            }
        }
    }
}

@Composable
private fun TripValue(value: String, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Dialog per il prezzo al litro; accetta sia "1,789" che "1.789". Vuoto = rimuovi. */
@Composable
fun FuelPriceDialog(current: Float?, onDismiss: () -> Unit, onConfirm: (Float?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(current?.let { "%.3f".format(it) } ?: "") }
    val parsed = text.trim().replace(',', '.').toFloatOrNull()
    val valid = text.isBlank() || (parsed != null && parsed > 0f && parsed < 10f)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stat_prezzo_carburante)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.stat_prezzo_spiegazione), style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    isError = !valid,
                    suffix = { Text("€/L") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(if (text.isBlank()) null else parsed) }) {
                Text(stringResource(R.string.salva))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) } },
    )
}

internal fun formatDuration(ms: Long): String {
    val totalMin = ms / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h > 0 -> "${h}h ${m}m"
        totalMin > 0 -> "${m} min"
        else -> "${ms / 1000} s"
    }
}
