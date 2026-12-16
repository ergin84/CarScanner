package it.ergin.obdscanner.ui.dpf

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.dpf.DPF_LIVE_WINDOW_MS
import it.ergin.obdscanner.dpf.DpfPids
import it.ergin.obdscanner.dpf.DpfSampleEntity
import it.ergin.obdscanner.dpf.OUTCOME_COUNTER_RESET
import it.ergin.obdscanner.dpf.RegenEventEntity
import it.ergin.obdscanner.dpf.RegenOutcome
import it.ergin.obdscanner.dpf.RegenPhase
import it.ergin.obdscanner.dpf.RegenState
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.ui.components.LineSeries
import it.ergin.obdscanner.ui.components.MultiLineChart
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

private val SERIES_COLORS = listOf(Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFF1E88E5))
private const val NOW_TICK_MS = 5_000L

/** Una tessera numerica: [unverified] = valore da DID Ford non confermato (asterisco). */
private data class Metric(val label: String, val value: String, val unverified: Boolean = false)

@Composable
fun DpfScreen(viewModel: DpfViewModel = hiltViewModel()) {
    val regenState by viewModel.regenState.collectAsState()
    val connected by viewModel.connected.collectAsState()
    val readings by viewModel.readings.collectAsState()
    val live by viewModel.liveSeries.collectAsState()
    val range by viewModel.range.collectAsState()
    val history by viewModel.history.collectAsState()
    val regenEvents by viewModel.regenHistory.collectAsState(emptyList())

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(NOW_TICK_MS)
            value = System.currentTimeMillis()
        }
    }
    val markers = regenEvents.map { it.startMs }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { RegenStateBanner(regenState) }

        if (!connected) {
            item {
                Text(
                    stringResource(R.string.dpf_non_connesso),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        item { SectionTitle(stringResource(R.string.dpf_sez_ultima_regen)) }
        item {
            MetricGrid(
                listOf(
                    Metric(stringResource(R.string.dpf_km_da_regen), readings.fmt(DpfPids.DIST_SINCE_REGEN, "%.1f km"), true),
                    Metric(stringResource(R.string.dpf_tempo_da_regen), readings[DpfPids.TIME_SINCE_REGEN]?.value?.let(::formatMinutes) ?: "–", true),
                    Metric(stringResource(R.string.dpf_km_da_denox), readings.fmt(DpfPids.DIST_SINCE_DENOX, "%.1f km"), true),
                    Metric(stringResource(R.string.dpf_tempo_da_denox), readings[DpfPids.TIME_SINCE_DENOX]?.value?.let(::formatMinutes) ?: "–", true),
                    Metric(stringResource(R.string.dpf_km_da_desox), readings.fmt(DpfPids.DIST_SINCE_DESOX, "%.1f km"), true),
                    Metric(stringResource(R.string.dpf_tempo_medio_regen), readings[DpfPids.AVG_TIME_BETWEEN_REGEN]?.value?.let(::formatMinutes) ?: "–", true),
                    Metric(stringResource(R.string.dpf_regen_fallite), readings.fmt(DpfPids.FAILED_REGENS, "%.0f"), true),
                    Metric(stringResource(R.string.dpf_codice_stato_regen), readings[DpfPids.REGEN_STATUS]?.let { "0x%02X".format(it.value.toInt()) } ?: "–", true),
                )
            )
        }

        item { SectionTitle(stringResource(R.string.dpf_sez_fuliggine_temp)) }
        item {
            MetricGrid(
                listOf(
                    Metric(stringResource(R.string.dpf_soot_open), readings.fmt(DpfPids.SOOT_OPEN, "%.2f g/L"), true),
                    Metric(stringResource(R.string.dpf_soot_closed), readings.fmt(DpfPids.SOOT_CLOSED, "%.2f g/L"), true),
                    Metric(stringResource(R.string.pressione_dpf), readings.fmt(DpfPids.DELTA_P, "%.2f kPa")),
                    Metric(stringResource(R.string.dpf_temp_substrato), readings.fmt(DpfPids.SUBSTRATE_TEMP, "%.0f °C"), true),
                    Metric(stringResource(R.string.dpf_temp_gas_stimata), readings.fmt(DpfPids.EXHAUST_TEMP_INFERRED, "%.0f °C"), true),
                    Metric(stringResource(R.string.dpf_egt_n, 1), readings.fmt(DpfPids.EGT_1, "%.0f °C")),
                    Metric(stringResource(R.string.dpf_egt_n, 2), readings.fmt(DpfPids.EGT_2, "%.0f °C")),
                    Metric(stringResource(R.string.dpf_egt_n, 3), readings.fmt(DpfPids.EGT_3, "%.0f °C")),
                )
            )
        }
        item {
            Text(
                stringResource(R.string.dpf_nota_verifica),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // --- Grafici live (ultimi 15 minuti) ---
        item { SectionTitle(stringResource(R.string.dpf_sez_live)) }
        item {
            val liveNow = maxOf(now, live.values.maxOfOrNull { s -> s.lastOrNull()?.first ?: 0L } ?: 0L)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChartCard(stringResource(R.string.dpf_grafico_temp_dpf)) {
                    MultiLineChart(
                        series = listOf(
                            LineSeries("substrato", SERIES_COLORS[0], live[DpfPids.SUBSTRATE_TEMP].orEmpty()),
                            LineSeries("gas", SERIES_COLORS[1], live[DpfPids.EXHAUST_TEMP_INFERRED].orEmpty()),
                        ),
                        windowMs = DPF_LIVE_WINDOW_MS, nowMs = liveNow, unit = "°C", startLabel = "-15 min",
                    )
                    Legend(listOf("substrato" to SERIES_COLORS[0], "gas di scarico" to SERIES_COLORS[1]))
                }
                ChartCard(stringResource(R.string.dpf_grafico_egt)) {
                    MultiLineChart(
                        series = DpfPids.EGT.mapIndexed { i, id ->
                            LineSeries("EGT ${i + 1}", SERIES_COLORS[i], live[id].orEmpty())
                        },
                        windowMs = DPF_LIVE_WINDOW_MS, nowMs = liveNow, unit = "°C", startLabel = "-15 min",
                    )
                    Legend(DpfPids.EGT.indices.map { "EGT ${it + 1}" to SERIES_COLORS[it] })
                }
                ChartCard(stringResource(R.string.dpf_grafico_dp)) {
                    MultiLineChart(
                        series = listOf(LineSeries("Δp", SERIES_COLORS[2], live[DpfPids.DELTA_P].orEmpty())),
                        windowMs = DPF_LIVE_WINDOW_MS, nowMs = liveNow, unit = "kPa", startLabel = "-15 min",
                    )
                }
                ChartCard(stringResource(R.string.dpf_grafico_soot)) {
                    MultiLineChart(
                        series = listOf(
                            LineSeries("open", SERIES_COLORS[0], live[DpfPids.SOOT_OPEN].orEmpty()),
                            LineSeries("closed", SERIES_COLORS[2], live[DpfPids.SOOT_CLOSED].orEmpty()),
                        ),
                        windowMs = DPF_LIVE_WINDOW_MS, nowMs = liveNow, unit = "g/L", startLabel = "-15 min",
                    )
                    Legend(listOf("open loop" to SERIES_COLORS[0], "closed loop" to SERIES_COLORS[2]))
                }
            }
        }

        // --- Storico (campioni in Room) ---
        item { SectionTitle(stringResource(R.string.dpf_sez_storico)) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryRange.entries.forEach { r ->
                    FilterChip(selected = r == range, onClick = { viewModel.setRange(r) }, label = { Text(r.label) })
                }
            }
        }
        if (history.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.dpf_storico_vuoto),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(R.string.dpf_nota_marcatori),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HistoryChart(stringResource(R.string.dpf_km_da_regen), "km", history, range, now, markers) { it.distSinceRegenKm }
                    HistoryChart(stringResource(R.string.dpf_tempo_da_regen), "h", history, range, now, markers) {
                        it.timeSinceRegenMin?.div(60.0)
                    }
                    HistoryChart(stringResource(R.string.dpf_grafico_temp_substrato_max), "°C", history, range, now, markers) {
                        it.substrateTempMaxC
                    }
                    HistoryChart(stringResource(R.string.dpf_grafico_soot), "g/L", history, range, now, markers,
                        second = { it.sootClosedRaw }) { it.sootOpenRaw }
                    HistoryChart(stringResource(R.string.dpf_grafico_egt_max), "°C", history, range, now, markers) { it.egtMaxC }
                    HistoryChart(stringResource(R.string.dpf_km_da_denox), "km", history, range, now, markers) { it.distSinceDenoxKm }
                }
            }
        }

        item { SectionTitle(stringResource(R.string.storico_rigenerazioni)) }
        if (regenEvents.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.dpf_nessuna_regen_registrata),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(regenEvents, key = { it.id }) { event -> RegenHistoryRow(event) }
        }
    }
}

private fun Map<String, Reading>.fmt(id: String, pattern: String): String =
    this[id]?.let { pattern.format(it.value) } ?: "–"

/** 200 → "3 h 20 min". */
internal fun formatMinutes(minutes: Double): String {
    val m = minutes.toLong()
    return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min"
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun MetricGrid(metrics: List<Metric>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        metrics.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { MetricCard(it, Modifier.weight(1f)) }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun MetricCard(metric: Metric, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(metric.value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                metric.label + if (metric.unverified) " *" else "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ChartCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            content()
        }
    }
}

@Composable
private fun Legend(entries: List<Pair<String, Color>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        entries.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(color))
                Spacer(Modifier.width(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun HistoryChart(
    title: String,
    unit: String,
    samples: List<DpfSampleEntity>,
    range: HistoryRange,
    now: Long,
    markers: List<Long>,
    second: ((DpfSampleEntity) -> Double?)? = null,
    select: (DpfSampleEntity) -> Double?,
) {
    val first = samples.mapNotNull { s -> select(s)?.let { s.timestampMs to it } }
    val other = second?.let { sel -> samples.mapNotNull { s -> sel(s)?.let { s.timestampMs to it } } }.orEmpty()
    if (first.isEmpty() && other.isEmpty()) return
    ChartCard(title) {
        MultiLineChart(
            series = listOfNotNull(
                LineSeries(title, SERIES_COLORS[0], first),
                other.takeIf { it.isNotEmpty() }?.let { LineSeries("closed", SERIES_COLORS[2], it) },
            ),
            windowMs = range.ms,
            nowMs = now,
            unit = unit,
            markersMs = markers,
            startLabel = range.axisLabel,
            height = 150.dp,
        )
        if (other.isNotEmpty()) Legend(listOf("open loop" to SERIES_COLORS[0], "closed loop" to SERIES_COLORS[2]))
    }
}

@Composable
private fun RegenStateBanner(state: RegenState) {
    val (label, bgColor) = when (state.phase) {
        RegenPhase.NORMAL -> stringResource(R.string.regen_normale) to Color(0xFF388E3C)
        RegenPhase.SUSPECTED -> stringResource(R.string.regen_sospettata) to Color(0xFFF57C00)
        RegenPhase.ACTIVE -> stringResource(R.string.regen_attiva) to Color(0xFFD32F2F)
        RegenPhase.COMPLETED -> stringResource(R.string.regen_completata) to Color(0xFF1976D2)
        RegenPhase.INTERRUPTED -> stringResource(R.string.regen_interrotta) to Color(0xFF616161)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = label, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
            if (state.durationMs > 0) {
                Text(text = formatDuration(state.durationMs), color = Color.White.copy(alpha = 0.85f))
            }
            state.maxTempC?.let {
                Text("max %.0f °C".format(it), color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val s = ms / 1000
    return if (s >= 60) "${s / 60} min ${s % 60} s" else "$s s"
}

@Composable
private fun RegenHistoryRow(event: RegenEventEntity) {
    val date = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date(event.startMs))
    val outcome = when (event.outcome) {
        RegenOutcome.COMPLETED.name -> stringResource(R.string.regen_esito_completata)
        RegenOutcome.INTERRUPTED.name -> stringResource(R.string.regen_esito_interrotta)
        OUTCOME_COUNTER_RESET -> stringResource(R.string.regen_esito_contatore)
        else -> event.outcome
    }
    val details = buildList {
        if (event.durationMs > 0) add("${stringResource(R.string.durata)}: ${formatDuration(event.durationMs)}")
        event.kmDriven?.let { add("%.1f km".format(it)) }
    }.joinToString("  ·  ")

    ListItem(
        headlineContent = { Text(date) },
        supportingContent = {
            Text(if (details.isEmpty()) outcome else "$outcome  ·  $details")
        },
        trailingContent = { event.maxTempC?.let { Text("%.0f °C".format(it)) } },
    )
    HorizontalDivider()
}
