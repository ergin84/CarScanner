package it.ergin.obdscanner.ui.oil

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.data.OilChangeDao
import it.ergin.obdscanner.data.OilChangeEntity
import it.ergin.obdscanner.oil.DilutionRisk
import it.ergin.obdscanner.oil.DilutionRiskEstimator
import it.ergin.obdscanner.oil.OilStatus
import it.ergin.obdscanner.oil.OilStatusRepository
import kotlinx.coroutines.flow.*
import javax.inject.Inject

@HiltViewModel
class OilViewModel @Inject constructor(
    private val oilStatusRepository: OilStatusRepository,
    private val oilChangeDao: OilChangeDao,
) : ViewModel() {
    val oilStatus: StateFlow<OilStatus> = oilStatusRepository.status

    val dilutionRisk = combine(
        oilStatusRepository.status,
        oilChangeDao.getAll(),
    ) { _, _ ->
        DilutionRiskEstimator.estimate(
            interruptedRegenCount = 0,
            shortTripCount = 0,
            frequentRegens = false,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DilutionRiskEstimator.estimate(0, 0, false))

    val oilChanges: StateFlow<List<OilChangeEntity>> = oilChangeDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

@Composable
fun OilScreen(viewModel: OilViewModel = hiltViewModel()) {
    val oilStatus by viewModel.oilStatus.collectAsState()
    val dilutionRisk by viewModel.dilutionRisk.collectAsState()
    val oilChanges by viewModel.oilChanges.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(stringResource(R.string.vita_olio), style = MaterialTheme.typography.headlineSmall)
        }
        item {
            OilLifeCard(oilStatus)
        }
        item {
            DilutionRiskCard(dilutionRisk.risk, dilutionRisk.explanation)
        }
        item {
            Text(stringResource(R.string.registro_cambi_olio), style = MaterialTheme.typography.titleMedium)
        }
        if (oilChanges.isEmpty()) {
            item { Text("Nessun cambio registrato", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(oilChanges) { change ->
                ListItem(
                    headlineContent = { Text("%.0f km".format(change.kmAtChange)) },
                    supportingContent = { Text(change.oilSpec ?: "–") },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun OilLifeCard(status: OilStatus) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.lifePercent != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("%.0f".format(status.lifePercent), fontSize = 36.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.alignByBaseline(),
                        color = when {
                            status.lifePercent > 20 -> MaterialTheme.colorScheme.primary
                            status.lifePercent > 10 -> Color(0xFFF57C00)
                            else -> MaterialTheme.colorScheme.error
                        }
                    )
                    Text("%", style = MaterialTheme.typography.titleLarge, modifier = Modifier.alignByBaseline())
                    Text(stringResource(R.string.vita_olio), style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.alignByBaseline())
                }
                LinearProgressIndicator(
                    progress = { (status.lifePercent / 100f).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            status.kmSinceChange?.let { Text(stringResource(R.string.km_da_cambio) + ": %.0f km".format(it)) }
            status.sootMg?.let { Text(stringResource(R.string.fuliggine_olio) + ": %.1f mg".format(it)) }
            status.tempC?.let { Text("T. olio: %.1f °C".format(it)) }
        }
    }
}

@Composable
private fun DilutionRiskCard(risk: DilutionRisk, explanation: String) {
    val color = when (risk) {
        DilutionRisk.LOW -> MaterialTheme.colorScheme.primary
        DilutionRisk.MEDIUM -> Color(0xFFF57C00)
        DilutionRisk.HIGH -> MaterialTheme.colorScheme.error
    }
    val label = when (risk) {
        DilutionRisk.LOW -> stringResource(R.string.rischio_basso)
        DilutionRisk.MEDIUM -> stringResource(R.string.rischio_medio)
        DilutionRisk.HIGH -> stringResource(R.string.rischio_alto)
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.rischio_diluizione), style = MaterialTheme.typography.titleSmall)
                Badge(containerColor = color) { Text(label, color = Color.White) }
            }
            Spacer(Modifier.height(4.dp))
            Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
