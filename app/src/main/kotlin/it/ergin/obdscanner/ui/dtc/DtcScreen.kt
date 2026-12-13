package it.ergin.obdscanner.ui.dtc

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.obd.Dtc
import it.ergin.obdscanner.obd.ModuleScanReport
import it.ergin.obdscanner.obd.ModuleScanResult
import it.ergin.obdscanner.obd.MonitorResult

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DtcScreen(viewModel: DtcViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val moduleScan by viewModel.moduleScan.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.dtc_memorizzati),
        stringResource(R.string.dtc_pendenti),
        stringResource(R.string.dtc_permanenti),
        stringResource(R.string.dtc_moduli),
    )

    LaunchedEffect(Unit) { viewModel.refresh() }

    if (state.showClearConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.hideClearConfirm() },
            title = { Text(stringResource(R.string.cancella_dtc_conferma_titolo)) },
            text = { Text(stringResource(R.string.cancella_dtc_conferma_testo)) },
            confirmButton = {
                TextButton(onClick = { viewModel.clearDtcs() }) {
                    Text(stringResource(R.string.conferma), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.hideClearConfirm() }) {
                    Text(stringResource(R.string.annulla))
                }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 0.dp) {
            tabs.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTab == index,
                    onClick = { selectedTab = index },
                    text = { Text(title) },
                )
            }
        }

        if (selectedTab == 3) {
            ModuleDtcTab(scan = moduleScan, onScan = viewModel::scanModules)
            return@Column
        }

        if (state.isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        val dtcs = when (selectedTab) {
            0 -> state.stored
            1 -> state.pending
            else -> state.permanent
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            state.error?.let { error ->
                item {
                    Text(
                        text = error,
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (dtcs.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.nessun_dtc),
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(dtcs) { dtc -> DtcCard(dtc) }

            state.readiness?.let { readiness ->
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.monitor_prontezza),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Text(
                        text = if (readiness.milOn) stringResource(R.string.mil_accesa) else stringResource(R.string.mil_spenta),
                        modifier = Modifier.padding(horizontal = 16.dp),
                        fontWeight = FontWeight.Bold,
                        color = if (readiness.milOn) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
                items(readiness.monitors.entries.toList()) { (name, monitor) ->
                    MonitorRow(name = name, monitor = monitor)
                }
            }
        }

        Button(
            onClick = { viewModel.showClearConfirm() },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
            Text(stringResource(R.string.cancella_dtc))
        }
    }
}

@Composable
private fun DtcCard(dtc: Dtc) {
    Card(modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(text = dtc.code, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            dtc.description?.let { Text(text = it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun MonitorRow(name: String, monitor: MonitorResult) {
    if (!monitor.supported) return
    ListItem(
        headlineContent = { Text(name) },
        trailingContent = {
            Text(
                text = if (monitor.complete) stringResource(R.string.completato) else stringResource(R.string.non_completato),
                color = if (monitor.complete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
    )
}

/** DTC delle altre centraline (UDS 19 02): solo lettura, nessun pulsante di cancellazione. */
@Composable
private fun ModuleDtcTab(scan: ModuleScanUiState, onScan: () -> Unit) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                text = stringResource(R.string.dtc_moduli_aiuto),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
            Button(
                onClick = onScan,
                enabled = !scan.isScanning,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(
                    if (scan.isScanning) stringResource(R.string.dtc_moduli_in_corso)
                    else stringResource(R.string.dtc_moduli_scansiona)
                )
            }
            if (scan.isScanning) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(16.dp))
            }
        }
        items(scan.reports, key = { it.module.header }) { report -> ModuleReportCard(report) }
    }
}

@Composable
private fun ModuleReportCard(report: ModuleScanReport) {
    val result = report.result
    val dimmed = result is ModuleScanResult.NoResponse
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "${report.module.name} (${report.module.header})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
            when (result) {
                is ModuleScanResult.NoResponse -> Text(
                    stringResource(R.string.dtc_moduli_nessuna_risposta),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is ModuleScanResult.Negative -> Text(
                    stringResource(R.string.dtc_moduli_negativa, "%02X %s".format(result.nrc, result.name)),
                    style = MaterialTheme.typography.bodySmall,
                )
                is ModuleScanResult.Failed -> Text(
                    stringResource(R.string.dtc_moduli_errore, result.reason),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                is ModuleScanResult.Dtcs -> if (result.dtcs.isEmpty()) {
                    Text(
                        stringResource(R.string.dtc_moduli_nessun_dtc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    result.dtcs.forEach { dtc ->
                        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(
                                text = dtc.fullCode,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                                color = if (dtc.testFailed || dtc.confirmed) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(dtc.statusLabel, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
