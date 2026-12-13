package it.ergin.obdscanner.ui.injectors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.injectors.CorrectionLevel
import it.ergin.obdscanner.injectors.CorrectionRules
import it.ergin.obdscanner.injectors.IdleStability
import it.ergin.obdscanner.injectors.InjectorTestEntity
import it.ergin.obdscanner.injectors.TestResult
import it.ergin.obdscanner.ui.components.LineSeries
import it.ergin.obdscanner.ui.components.MultiLineChart
import it.ergin.obdscanner.ui.components.niceCeil
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Un colore fisso per cilindro, uguale in barre, linee e tabelle. */
private val cylinderColors = listOf(
    Color(0xFF42A5F5), // 1 blu
    Color(0xFFFFA726), // 2 arancio
    Color(0xFF66BB6A), // 3 verde
    Color(0xFFAB47BC), // 4 viola
)

private fun cylinderColor(cyl: Int) = cylinderColors[(cyl - 1).coerceIn(0, 3)]

private val AmberWarning = Color(0xFFFFB300)

@Composable
fun InjectorsScreen(viewModel: InjectorsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()

    if (state.loading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.inj_titolo), style = MaterialTheme.typography.titleMedium)
            if (!state.connected) {
                Text(
                    stringResource(R.string.inj_non_connesso),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        item { CylindersCard(state) }
        item { IdleStabilityCard(state) }
        item {
            GuidedTestCard(
                state = state,
                onStart = viewModel::startTest,
                onReset = viewModel::resetTest,
            )
        }
        if (state.history.isNotEmpty()) {
            item { Text(stringResource(R.string.inj_storico), style = MaterialTheme.typography.titleMedium) }
            items(state.history, key = { it.id }) { HistoryRow(it) }
        }
    }
}

// --- Vista parallela dei 4 cilindri --------------------------------------------------------

@Composable
private fun CylindersCard(state: InjectorsUiState) {
    val available = state.channels.isNotEmpty()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.inj_correzioni_titolo), style = MaterialTheme.typography.titleMedium)

            // Scala comune ai 4 cilindri, simmetrica su 0, almeno ±soglia "anomala".
            val maxAbs = maxOf(
                CorrectionRules.ANOMALOUS_ABS + 1,
                niceCeil(state.cylinderHistory.values.flatten().maxOfOrNull { abs(it.second) } ?: 0.0),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                (1..4).forEach { cyl ->
                    CylinderBar(
                        cylinder = cyl,
                        value = state.cylinderValues[cyl],
                        hasChannel = state.channels.any { it.cylinder == cyl },
                        maxAbs = maxAbs,
                        unit = state.unit,
                    )
                }
            }

            if (available) {
                MultiLineChart(
                    series = state.channels.map { ch ->
                        LineSeries(
                            label = "Cil. ${ch.cylinder}",
                            color = cylinderColor(ch.cylinder),
                            points = state.cylinderHistory[ch.cylinder].orEmpty(),
                        )
                    },
                    windowMs = INJECTOR_WINDOW_MS,
                    nowMs = state.nowMs,
                    centerOnZero = true,
                    unit = state.unit,
                )
                Text(
                    stringResource(
                        R.string.inj_legenda_soglie,
                        "%.0f".format(CorrectionRules.ATTENTION_ABS),
                        "%.0f".format(CorrectionRules.ANOMALOUS_ABS),
                        state.unit,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                // NotSupported: la centralina probabilmente ha il dato, ma i DID Ford non sono verificati.
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(R.string.inj_non_supportato_titolo),
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            stringResource(R.string.inj_non_supportato_testo, state.placeholderCount),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }
    }
}

/** Barra verticale centrata sullo zero: sopra = la centralina aggiunge gasolio, sotto = toglie. */
@Composable
private fun CylinderBar(cylinder: Int, value: Double?, hasChannel: Boolean, maxAbs: Double, unit: String) {
    val color = cylinderColor(cylinder)
    val level = value?.let { CorrectionRules.level(it) }
    val valueColor = when (level) {
        CorrectionLevel.ANOMALOUS -> MaterialTheme.colorScheme.error
        CorrectionLevel.ATTENTION -> AmberWarning
        else -> MaterialTheme.colorScheme.onSurface
    }
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val zeroColor = MaterialTheme.colorScheme.outline
    val thresholdColor = AmberWarning.copy(alpha = 0.5f)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
        Text(stringResource(R.string.inj_cil_breve, cylinder), fontWeight = FontWeight.Bold, color = color)
        Canvas(Modifier.width(36.dp).height(140.dp).padding(vertical = 4.dp)) {
            val mid = size.height / 2
            drawRect(trackColor, size = size)
            // Linee delle soglie indicative di attenzione (±3).
            val ty = (CorrectionRules.ATTENTION_ABS / maxAbs * mid).toFloat()
            drawLine(thresholdColor, Offset(0f, mid - ty), Offset(size.width, mid - ty), strokeWidth = 2f)
            drawLine(thresholdColor, Offset(0f, mid + ty), Offset(size.width, mid + ty), strokeWidth = 2f)
            if (value != null) {
                val bh = (value.coerceIn(-maxAbs, maxAbs) / maxAbs * mid).toFloat()
                val top = if (bh >= 0) mid - bh else mid
                drawRect(color, topLeft = Offset(size.width * 0.15f, top), size = Size(size.width * 0.7f, abs(bh)))
            }
            drawLine(zeroColor, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 3f)
        }
        Text(
            text = when {
                value != null -> "%+.2f".format(value)
                hasChannel -> "…"
                else -> "—"
            },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
        )
        Text(unit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --- Stabilità del minimo (indicatore indiretto) ------------------------------------------

@Composable
private fun IdleStabilityCard(state: InjectorsUiState) {
    val rpmColor = MaterialTheme.colorScheme.primary
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.inj_minimo_titolo),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                AssistChip(onClick = {}, label = { Text(stringResource(R.string.inj_indiretto)) })
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    state.rpm?.let { "%.0f".format(it) } ?: "–",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.alignByBaseline(),
                )
                Spacer(Modifier.width(6.dp))
                Text("giri/min", modifier = Modifier.alignByBaseline())
                Spacer(Modifier.weight(1f))
                StabilityBadge(state.idleStability, Modifier.alignByBaseline())
            }
            MultiLineChart(
                series = listOf(LineSeries("giri", rpmColor, state.rpmHistory)),
                windowMs = INJECTOR_WINDOW_MS,
                nowMs = state.nowMs,
                height = 140.dp,
                unit = "rpm",
            )
            val stats = state.idleStats
            when {
                state.vehicleStopped == false -> Text(
                    stringResource(R.string.inj_minimo_solo_fermo),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                stats != null -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatValue(stringResource(R.string.inj_media), "%.0f".format(stats.mean))
                    StatValue(stringResource(R.string.inj_dev_std), "%.1f".format(stats.stdDev))
                    StatValue(stringResource(R.string.inj_min), "%.0f".format(stats.min))
                    StatValue(stringResource(R.string.inj_max), "%.0f".format(stats.max))
                    StatValue(stringResource(R.string.inj_campioni), stats.count.toString())
                }
            }
            Text(
                stringResource(R.string.inj_minimo_spiegazione),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StabilityBadge(stability: IdleStability?, modifier: Modifier = Modifier) {
    val (text, color) = when (stability) {
        IdleStability.STABLE -> stringResource(R.string.inj_stabile) to Color(0xFF43A047)
        IdleStability.SLIGHT -> stringResource(R.string.inj_lieve) to AmberWarning
        IdleStability.UNSTABLE -> stringResource(R.string.inj_oscilla) to MaterialTheme.colorScheme.error
        null -> stringResource(R.string.inj_dati_insufficienti) to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(text, color = color, fontWeight = FontWeight.Bold, modifier = modifier)
}

@Composable
private fun StatValue(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --- Test guidato --------------------------------------------------------------------------

@Composable
private fun GuidedTestCard(state: InjectorsUiState, onStart: () -> Unit, onReset: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.inj_test_titolo), style = MaterialTheme.typography.titleMedium)
            when (val test = state.test) {
                TestPhase.Idle -> {
                    val pre = state.preconditions
                    PreconditionRow(stringResource(R.string.inj_pre_motore_acceso), pre.engineRunning)
                    PreconditionRow(stringResource(R.string.motore_caldo), pre.engineWarm)
                    PreconditionRow(stringResource(R.string.veicolo_fermo), pre.vehicleStopped)
                    PreconditionRow(stringResource(R.string.nessuna_regen), pre.noRegenActive)
                    Text(
                        stringResource(R.string.inj_pre_clima),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onStart,
                        enabled = state.connected && pre.allMet,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.avvia_test)) }
                }
                is TestPhase.Recording -> {
                    val remaining = ((TEST_DURATION_MS - test.elapsedMs) / 1000).coerceAtLeast(0)
                    LinearProgressIndicator(
                        progress = { (test.elapsedMs.toFloat() / TEST_DURATION_MS).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(stringResource(R.string.inj_test_in_corso, remaining))
                    OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.annulla))
                    }
                }
                is TestPhase.Aborted -> {
                    Text(
                        stringResource(R.string.inj_test_interrotto, test.reason),
                        color = MaterialTheme.colorScheme.error,
                    )
                    OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.inj_nuovo_test))
                    }
                }
                is TestPhase.Done -> {
                    TestResultContent(test.result, test.saved, state.unit)
                    OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.inj_nuovo_test))
                    }
                }
            }
        }
    }
}

@Composable
private fun PreconditionRow(label: String, met: Boolean?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = when (met) {
                true -> Icons.Filled.CheckCircle
                false -> Icons.Filled.Cancel
                null -> Icons.Filled.HelpOutline
            },
            contentDescription = null,
            tint = when (met) {
                true -> Color(0xFF43A047)
                false -> MaterialTheme.colorScheme.error
                null -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Text(label)
    }
}

@Composable
private fun TestResultContent(result: TestResult, saved: Boolean, unit: String) {
    result.rpm?.let { rpm ->
        Text(
            stringResource(
                R.string.inj_risultato_giri,
                "%.0f".format(rpm.mean),
                "%.1f".format(rpm.stdDev),
                "%.0f".format(rpm.min),
                "%.0f".format(rpm.max),
            ),
        )
    }
    if (result.cylinderStats.isEmpty()) {
        Text(
            stringResource(R.string.inj_risultato_senza_cilindri),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    val worst = result.mostDeviating
    Row(Modifier.fillMaxWidth()) {
        listOf("", "media", "dev.std", "min", "max", "Δ altri").forEach {
            Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.End)
        }
    }
    result.cylinderStats.forEach { c ->
        val highlight = c == worst && CorrectionRules.level(c.deviationFromOthers) != CorrectionLevel.NORMAL
        Row(Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.inj_cil_breve, c.cylinder),
                Modifier.weight(1f),
                color = cylinderColor(c.cylinder),
                fontWeight = FontWeight.Bold,
            )
            listOf(c.stats.mean, c.stats.stdDev, c.stats.min, c.stats.max, c.deviationFromOthers).forEach { v ->
                Text(
                    "%.2f".format(v),
                    Modifier.weight(1f),
                    textAlign = TextAlign.End,
                    color = if (highlight) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    if (worst != null) {
        Text(
            stringResource(R.string.inj_risultato_peggiore, worst.cylinder, "%+.2f".format(worst.deviationFromOthers), unit),
            style = MaterialTheme.typography.bodySmall,
        )
    }
    Text(
        stringResource(if (saved) R.string.inj_salvato else R.string.inj_non_salvato),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun HistoryRow(test: InjectorTestEntity) {
    val date = SimpleDateFormat("d MMM yyyy HH:mm", Locale.ITALY).format(Date(test.timestampMs))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("$date · ${"%.0f".format(test.avgRpm)} giri/min", fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                listOf(test.cyl1Mean, test.cyl2Mean, test.cyl3Mean, test.cyl4Mean).forEachIndexed { i, v ->
                    Text(
                        "${i + 1}: %+.2f".format(v),
                        color = cylinderColor(i + 1),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
