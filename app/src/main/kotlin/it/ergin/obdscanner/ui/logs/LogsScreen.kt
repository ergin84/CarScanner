package it.ergin.obdscanner.ui.logs

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import it.ergin.obdscanner.R
import it.ergin.obdscanner.logging.LogFileInfo
import it.ergin.obdscanner.logging.LogFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject

data class LogsUiState(
    val files: List<LogFileInfo> = emptyList(),
    val isLoading: Boolean = true,
)

@HiltViewModel
class LogsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(LogsUiState())
    val state: StateFlow<LogsUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { LogFiles.list(context) }
            _state.value = LogsUiState(files = files, isLoading = false)
        }
    }

    fun delete(name: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { LogFiles.delete(context, name) }
            refresh()
        }
    }
}

@Composable
fun LogsScreen(
    onOpenLog: (String) -> Unit,
    viewModel: LogsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingDelete by remember { mutableStateOf<String?>(null) }

    pendingDelete?.let { name ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.log_elimina_titolo)) },
            text = { Text(name) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(name)
                    pendingDelete = null
                }) { Text(stringResource(R.string.elimina), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text(stringResource(R.string.annulla)) }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.sessioni_log),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = viewModel::refresh) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.aggiorna))
            }
        }
        Text(
            text = stringResource(R.string.log_spiegazione),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))

        when {
            state.isLoading -> CircularProgressIndicator()
            state.files.isEmpty() -> Text(
                text = stringResource(R.string.nessun_log),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> LazyColumn {
                items(state.files, key = { it.name }) { file ->
                    LogFileRow(
                        file = file,
                        onOpen = { onOpenLog(file.name) },
                        onShare = {
                            LogFiles.shareIntent(context, file.name)?.let(context::startActivity)
                        },
                        onDelete = { pendingDelete = file.name },
                    )
                }
            }
        }
    }
}

@Composable
private fun LogFileRow(
    file: LogFileInfo,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val date = remember(file.modifiedMs) {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY).format(Date(file.modifiedMs))
    }
    val kind = if (file.isRawTraffic) "Traffico OBD grezzo" else "Valori"
    ListItem(
        headlineContent = { Text(date) },
        supportingContent = {
            Text("$kind · ${Formatter.formatShortFileSize(context, file.sizeBytes)}\n${file.name}")
        },
        trailingContent = {
            Row {
                IconButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.condividi))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.elimina))
                }
            }
        },
        modifier = Modifier.clickable(onClick = onOpen),
    )
    HorizontalDivider()
}
