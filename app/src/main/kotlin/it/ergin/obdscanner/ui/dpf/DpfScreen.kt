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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.dpf.RegenEventEntity
import it.ergin.obdscanner.dpf.RegenPhase
import it.ergin.obdscanner.dpf.RegenState
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun DpfScreen(viewModel: DpfViewModel = hiltViewModel()) {
    val regenState by viewModel.regenState.collectAsState()
    val dpfTempInlet by viewModel.dpfTempInlet.collectAsState()
    val dpfTempOutlet by viewModel.dpfTempOutlet.collectAsState()
    val dpfDeltaP by viewModel.dpfDeltaP.collectAsState()
    val history by viewModel.regenHistory.collectAsState(emptyList())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { RegenStateBanner(regenState) }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricCard(
                    label = stringResource(R.string.temp_dpf_ingresso),
                    value = dpfTempInlet?.let { "%.0f °C".format(it.value) } ?: "–",
                    modifier = Modifier.weight(1f),
                )
                MetricCard(
                    label = stringResource(R.string.temp_dpf_uscita),
                    value = dpfTempOutlet?.let { "%.0f °C".format(it.value) } ?: "–",
                    modifier = Modifier.weight(1f),
                )
                MetricCard(
                    label = stringResource(R.string.pressione_dpf),
                    value = dpfDeltaP?.let { "%.2f kPa".format(it.value) } ?: "–",
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Text(
                text = stringResource(R.string.storico_rigenerazioni),
                style = MaterialTheme.typography.titleMedium,
            )
        }

        if (history.isEmpty()) {
            item {
                Text(
                    text = "Nessuna rigenerazione registrata",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(history) { event -> RegenHistoryRow(event) }
        }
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
            Text(
                text = label,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            if (state.durationMs > 0) {
                val secs = state.durationMs / 1000
                Text(
                    text = if (secs >= 60) "${secs / 60} min ${secs % 60} s" else "$secs s",
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(text = value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RegenHistoryRow(event: RegenEventEntity) {
    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY)
    val date = sdf.format(Date(event.startMs))
    val durationStr = event.durationMs.let { ms ->
        val s = ms / 1000
        if (s >= 60) "${s / 60} min ${s % 60} s" else "$s s"
    }

    ListItem(
        headlineContent = { Text(date) },
        supportingContent = {
            Text("${stringResource(R.string.durata)}: $durationStr  ${stringResource(R.string.esito)}: ${event.outcome}")
        },
        trailingContent = {
            event.maxTempC?.let { Text("%.0f °C".format(it)) }
        }
    )
    HorizontalDivider()
}
