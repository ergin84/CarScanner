package it.ergin.obdscanner.ui.connect

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import it.ergin.obdscanner.R
import it.ergin.obdscanner.obd.ConnectionState

/** Permessi runtime necessari: Bluetooth (API 31+) e notifiche (API 33+). */
private fun requiredPermissions(): Array<String> = buildList {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        add(Manifest.permission.BLUETOOTH_CONNECT)
        add(Manifest.permission.BLUETOOTH_SCAN)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}.toTypedArray()

private fun Context.missingPermissions(): Array<String> =
    requiredPermissions()
        .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        .toTypedArray()

private fun Context.hasBluetoothConnect(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED

@Composable
fun ConnectScreen(viewModel: ConnectViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var connectAfterGrant by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.loadPairedDevices()
        if (connectAfterGrant && context.hasBluetoothConnect()) viewModel.connect()
        connectAfterGrant = false
    }

    LaunchedEffect(Unit) {
        val missing = context.missingPermissions()
        if (missing.isNotEmpty()) permissionLauncher.launch(missing)
    }

    val bluetoothPermissionMissing = !context.hasBluetoothConnect()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = stringResource(R.string.nav_connessione),
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(16.dp))

        state.lastCrash?.let { crash ->
            LastCrashCard(crash = crash, onDismiss = viewModel::dismissCrash)
            Spacer(Modifier.height(16.dp))
        }

        ConnectionStatusCard(state.connectionState)

        Spacer(Modifier.height(16.dp))

        if (state.connectionState is ConnectionState.Connected) {
            ConnectedInfoCard(state)
        }

        Spacer(Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.dispositivi_abbinati),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))

        if (bluetoothPermissionMissing) {
            Text(
                text = stringResource(R.string.permesso_bluetooth_mancante),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
        }

        if (state.pairedDevices.isEmpty()) {
            Text(
                text = stringResource(R.string.nessun_dispositivo),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(state.pairedDevices) { device ->
                    DeviceItem(
                        device = device,
                        isSelected = state.selectedDevice?.address == device.address,
                        onClick = { viewModel.selectDevice(device) },
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    // Senza BLUETOOTH_CONNECT il foreground service crasherebbe (Android 14+).
                    if (context.hasBluetoothConnect()) {
                        viewModel.connect()
                    } else {
                        connectAfterGrant = true
                        permissionLauncher.launch(requiredPermissions())
                    }
                },
                enabled = state.selectedDevice != null &&
                    (state.connectionState is ConnectionState.Disconnected ||
                        state.connectionState is ConnectionState.Error),
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.connetti))
            }
            OutlinedButton(
                onClick = { viewModel.disconnect() },
                // Abilitato anche in Error: durante i tentativi di riconnessione si deve poter fermare.
                enabled = state.connectionState !is ConnectionState.Disconnected,
                modifier = Modifier.weight(1f),
            ) {
                Text(stringResource(R.string.disconnetti))
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.avvia_log_auto))
            Switch(
                checked = state.autoLog,
                onCheckedChange = { viewModel.setAutoLog(it) }
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.connessione_auto))
            Switch(
                checked = state.autoConnect,
                onCheckedChange = { viewModel.setAutoConnect(it) }
            )
        }
    }
}

@Composable
private fun LastCrashCard(crash: String, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.crash_titolo),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
                text = crash,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .heightIn(max = 160.dp)
                    .verticalScroll(rememberScrollState()),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { clipboard.setText(AnnotatedString(crash)) }) {
                    Text(stringResource(R.string.copia))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.chiudi))
                }
            }
        }
    }
}

@Composable
private fun ConnectionStatusCard(state: ConnectionState) {
    val (label, color) = when (state) {
        is ConnectionState.Disconnected -> stringResource(R.string.disconnesso) to MaterialTheme.colorScheme.onSurfaceVariant
        is ConnectionState.Connecting -> stringResource(R.string.connessione_in_corso) to MaterialTheme.colorScheme.secondary
        is ConnectionState.Initializing -> stringResource(R.string.inizializzazione) to MaterialTheme.colorScheme.secondary
        is ConnectionState.Connected -> stringResource(R.string.connesso) to MaterialTheme.colorScheme.primary
        is ConnectionState.Error -> stringResource(R.string.errore_connessione, state.reason) to MaterialTheme.colorScheme.error
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (state is ConnectionState.Connected) Icons.Filled.BluetoothConnected else Icons.Filled.Bluetooth,
                contentDescription = null,
                tint = color,
            )
            Text(text = label, color = color, style = MaterialTheme.typography.bodyLarge)
            if (state is ConnectionState.Connecting || state is ConnectionState.Initializing) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
    }
}

@Composable
private fun ConnectedInfoCard(state: ConnectUiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            state.protocol?.let { Text(stringResource(R.string.protocollo, it)) }
            state.batteryVoltage?.let { Text(stringResource(R.string.tensione_batteria, it)) }
            state.vin?.let { Text(stringResource(R.string.vin, it)) }
        }
    }
}

@Composable
private fun DeviceItem(device: BluetoothDevice, isSelected: Boolean, onClick: () -> Unit) {
    val name = runCatching { device.name }.getOrDefault(device.address) ?: device.address
    ListItem(
        headlineContent = { Text(name) },
        supportingContent = { Text(device.address) },
        leadingContent = { Icon(Icons.Filled.Bluetooth, contentDescription = null) },
        trailingContent = {
            if (isSelected) RadioButton(selected = true, onClick = null)
            else RadioButton(selected = false, onClick = onClick)
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
    HorizontalDivider()
}
