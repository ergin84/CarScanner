package it.ergin.obdscanner.ui.tools

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.obd.pid.ManufacturerPidJson

@Composable
fun ToolsScreen(viewModel: ToolsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val pollingPaused by viewModel.pollingPaused.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        stringResource(R.string.terminale_elm),
        stringResource(R.string.did_explorer),
        stringResource(R.string.info_veicolo),
        stringResource(R.string.diagnostica_adattatore),
    )

    state.saveDraft?.let { draft ->
        SaveDidDialog(
            draft = draft,
            placeholders = state.placeholders,
            onUpdate = viewModel::updateDraft,
            onPlaceholder = viewModel::applyPlaceholder,
            onDismiss = viewModel::dismissSaveDialog,
            onConfirm = viewModel::confirmSave,
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selectedTab) {
            tabs.forEachIndexed { index, title ->
                Tab(selected = selectedTab == index, onClick = { selectedTab = index }, text = { Text(title) })
            }
        }
        if (!state.connected) {
            Text(
                text = stringResource(R.string.tools_non_connesso),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        } else if (pollingPaused) {
            Text(
                text = stringResource(R.string.tools_polling_in_pausa),
                color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        when (selectedTab) {
            0 -> ElmTerminalTab(state = state, viewModel = viewModel)
            1 -> DidExplorerTab(state = state, viewModel = viewModel)
            2 -> VehicleInfoTab(state = state)
            3 -> AdapterDiagnosticsTab(state = state)
        }
    }
}

@Composable
fun ElmTerminalTab(state: ToolsUiState, viewModel: ToolsViewModel) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.terminalHistory.size) {
        if (state.terminalHistory.isNotEmpty()) {
            listState.animateScrollToItem(state.terminalHistory.size - 1)
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Text(
            text = stringResource(R.string.terminale_aiuto),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(state = listState, modifier = Modifier.weight(1f)) {
            items(state.terminalHistory) { entry ->
                Text(
                    text = "> ${entry.command}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = entry.response,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (entry.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.terminalHeader,
                onValueChange = viewModel::setTerminalHeader,
                label = { Text(stringResource(R.string.header_target)) },
                modifier = Modifier.width(90.dp),
                singleLine = true,
            )
            OutlinedTextField(
                value = state.currentCommand,
                onValueChange = viewModel::setCommand,
                modifier = Modifier.weight(1f),
                placeholder = { Text(stringResource(R.string.comando_elm)) },
                singleLine = true,
            )
            // Sempre premibile: da non connessi la risposta spiega cosa fare.
            Button(onClick = viewModel::sendCommand) {
                Text(stringResource(R.string.invia))
            }
        }
    }
}

@Composable
fun DidExplorerTab(state: ToolsUiState, viewModel: ToolsViewModel) {
    val target = viewModel.parsedTarget()
    val shown = state.didResults
        .filter { !state.onlyChanging || it.everChanged.isNotEmpty() }
        .let { list ->
            // Con un valore cercato, i DID che lo contengono vanno in cima.
            if (target == null) list else list.sortedByDescending { viewModel.matchesFor(it).isNotEmpty() }
        }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        item {
            if (!state.connected) {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Text(
                        text = stringResource(R.string.did_non_connesso),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            Text(
                text = stringResource(R.string.did_aiuto),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = state.didHeader, onValueChange = viewModel::setDidHeader,
                    label = { Text(stringResource(R.string.header_target)) },
                    modifier = Modifier.weight(1f), singleLine = true,
                )
                OutlinedTextField(
                    value = state.didStart, onValueChange = viewModel::setDidStart,
                    label = { Text(stringResource(R.string.did_inizio)) },
                    modifier = Modifier.weight(1f), singleLine = true,
                )
                OutlinedTextField(
                    value = state.didEnd, onValueChange = viewModel::setDidEnd,
                    label = { Text(stringResource(R.string.did_fine)) },
                    modifier = Modifier.weight(1f), singleLine = true,
                )
                OutlinedTextField(
                    value = state.didDelayMs, onValueChange = viewModel::setDidDelay,
                    label = { Text(stringResource(R.string.did_pausa_ms)) },
                    modifier = Modifier.weight(1f), singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(vertical = 4.dp),
            ) {
                items(DID_PRESETS) { preset ->
                    AssistChip(onClick = { viewModel.applyPreset(preset) }, label = { Text(preset.label) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.pausePolling, onCheckedChange = viewModel::setPausePolling)
                Text(stringResource(R.string.did_pausa_polling), style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { if (state.isScanning) viewModel.stopDidScan() else viewModel.startDidScan() },
                    // Premibile anche da non connessi: startDidScan mostra il motivo sotto i pulsanti.
                    enabled = !state.isWatching,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (state.isScanning) stringResource(R.string.stop_scansione) else stringResource(R.string.avvia_scansione))
                }
                OutlinedButton(
                    onClick = { if (state.isWatching) viewModel.stopWatch() else viewModel.startWatch() },
                    enabled = state.connected && !state.isScanning && state.didResults.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (state.isWatching) stringResource(R.string.did_stop_monitora) else stringResource(R.string.did_monitora))
                }
            }
            state.didError?.let {
                Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 4.dp))
            }
            state.savedMessage?.let {
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(it, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = viewModel::dismissSavedMessage) { Text(stringResource(R.string.ok)) }
                    }
                }
            }
            if (state.isScanning || state.scanDone > 0) {
                val progress = if (state.scanTotal > 0) state.scanDone.toFloat() / state.scanTotal else 0f
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                Text(
                    text = stringResource(
                        R.string.did_progresso,
                        state.scanDone, state.scanTotal, state.didResults.size, state.noResponseCount,
                    ) + (state.scanCurrent?.let { "  ·  22 $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (state.negativeCounts.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.did_negative) + " " +
                            state.negativeCounts.entries.joinToString("; ") { "${it.key}: ${it.value}" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            OutlinedTextField(
                value = state.targetValue,
                onValueChange = viewModel::setTargetValue,
                label = { Text(stringResource(R.string.did_valore_cercato)) },
                supportingText = { Text(stringResource(R.string.did_valore_cercato_aiuto)) },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.onlyChanging, onCheckedChange = viewModel::setOnlyChanging)
                Text(stringResource(R.string.did_solo_variabili), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = viewModel::clearResults, enabled = !state.isScanning && !state.isWatching) {
                    Text(stringResource(R.string.did_svuota))
                }
            }
            HorizontalDivider()
        }
        if (shown.isEmpty() && !state.isScanning) {
            item {
                Text(
                    text = stringResource(R.string.did_nessun_risultato),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
        }
        items(shown, key = { "${it.header}_${it.did}" }) { result ->
            DidResultRow(result = result, matches = viewModel.matchesFor(result).map { "${it.formula} = ${"%.2f".format(it.value)}" }) {
                viewModel.openSaveDialog(result)
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun DidResultRow(result: DidResult, matches: List<String>, onSave: () -> Unit) {
    val highlight = MaterialTheme.colorScheme.error
    val changedOnce = MaterialTheme.colorScheme.tertiary
    val bytesText = buildAnnotatedString {
        result.payload.forEachIndexed { i, b ->
            if (i > 0) append(' ')
            val label = 'A' + i
            val hex = "%02X".format(b.toInt() and 0xFF)
            when {
                i in result.changedBytes -> withStyle(SpanStyle(color = highlight, fontWeight = FontWeight.Bold)) { append(hex) }
                i in result.everChanged -> withStyle(SpanStyle(color = changedOnce)) { append(hex) }
                else -> append(hex)
            }
            if (i < 8) withStyle(SpanStyle(color = Color.Gray)) { append("·$label") }
        }
    }
    ListItem(
        headlineContent = {
            Text("22 ${result.did}  [${result.header}]", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        },
        supportingContent = {
            Column {
                Text(bytesText, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                if (result.reads > 1) {
                    Text(
                        stringResource(R.string.did_letture, result.reads, result.everChanged.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                matches.forEach { m ->
                    Text("≈ $m", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        trailingContent = {
            TextButton(onClick = onSave) { Text(stringResource(R.string.salva)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SaveDidDialog(
    draft: SaveDidDraft,
    placeholders: List<ManufacturerPidJson>,
    onUpdate: ((SaveDidDraft) -> SaveDidDraft) -> Unit,
    onPlaceholder: (ManufacturerPidJson) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.did_salva_titolo, draft.did, draft.header)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ExposedDropdownMenuBox(expanded = menuOpen, onExpandedChange = { menuOpen = it }) {
                    OutlinedTextField(
                        value = draft.id,
                        onValueChange = { v -> onUpdate { it.copy(id = v) } },
                        label = { Text(stringResource(R.string.did_salva_id)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuOpen) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryEditable).fillMaxWidth(),
                        singleLine = true,
                    )
                    ExposedDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        placeholders.forEach { p ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "${p.name}${if (p.isPlaceholder) "" else "  (DID ${p.did})"}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                },
                                onClick = {
                                    onPlaceholder(p)
                                    menuOpen = false
                                },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = draft.name, onValueChange = { v -> onUpdate { it.copy(name = v) } },
                    label = { Text(stringResource(R.string.did_salva_nome)) }, singleLine = true,
                )
                OutlinedTextField(
                    value = draft.formula, onValueChange = { v -> onUpdate { it.copy(formula = v) } },
                    label = { Text(stringResource(R.string.did_salva_formula)) }, singleLine = true,
                    supportingText = {
                        Text(draft.preview?.let { stringResource(R.string.did_salva_anteprima, it) } ?: stringResource(R.string.did_salva_formula_errata))
                    },
                    isError = draft.preview == null,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = draft.unit, onValueChange = { v -> onUpdate { it.copy(unit = v) } },
                        label = { Text(stringResource(R.string.did_salva_unita)) }, singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = draft.cylinder, onValueChange = { v -> onUpdate { it.copy(cylinder = v.filter(Char::isDigit).take(1)) } },
                        label = { Text(stringResource(R.string.did_salva_cilindro)) }, singleLine = true,
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                OutlinedTextField(
                    value = draft.category, onValueChange = { v -> onUpdate { it.copy(category = v) } },
                    label = { Text(stringResource(R.string.did_salva_categoria)) }, singleLine = true,
                    supportingText = { Text("dpf, oil, lnt, injectors, engine, general…") },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = draft.verified, onCheckedChange = { v -> onUpdate { it.copy(verified = v) } })
                    Text(stringResource(R.string.did_salva_verificato), style = MaterialTheme.typography.bodySmall)
                }
                draft.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.salva)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.annulla)) } },
    )
}

@Composable
fun VehicleInfoTab(state: ToolsUiState) {
    val id = state.identity
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (id == null) {
            Text(stringResource(R.string.tools_non_connesso), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        InfoRow("VIN (09 02)", id.vin ?: "–")
        InfoRow("Calibration ID (09 04)", id.calibrationId ?: "–")
        InfoRow("CVN (09 06)", id.cvn ?: "–")
        InfoRow("ECU (09 0A)", id.ecuName ?: "–")
        InfoRow(stringResource(R.string.protocollo), id.protocol)
        Text(
            stringResource(R.string.pid_supportati_n, id.supportedPids.size),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            id.supportedPids.joinToString(" "),
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun AdapterDiagnosticsTab(state: ToolsUiState) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        InfoRow(stringResource(R.string.richieste_al_secondo), state.requestsPerSecond?.let { "%.1f".format(it) } ?: "–")
        InfoRow(
            stringResource(R.string.latenza_media),
            state.requestsPerSecond?.takeIf { it > 0 }?.let { "%.0f ms".format(1000 / it) } ?: "–",
        )
        Text(
            stringResource(R.string.diagnostica_aiuto),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
    }
}
