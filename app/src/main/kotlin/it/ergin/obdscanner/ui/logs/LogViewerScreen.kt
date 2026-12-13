package it.ergin.obdscanner.ui.logs

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import it.ergin.obdscanner.R
import it.ergin.obdscanner.logging.CommandSummary
import it.ergin.obdscanner.logging.LogFiles
import it.ergin.obdscanner.logging.RawLogContent
import it.ergin.obdscanner.logging.RawLogEntry
import it.ergin.obdscanner.logging.RawLogParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

const val LOG_FILE_ARG = "fileName"

enum class LogFilter { ALL, ERRORS, EVENTS }

data class LogViewerUiState(
    val fileName: String = "",
    val isLoading: Boolean = true,
    val error: String? = null,
    val header: String? = null,
    val totalEntries: Int = 0,
    val truncated: Boolean = false,
    val malformedLines: Int = 0,
    val query: String = "",
    val filter: LogFilter = LogFilter.ALL,
    val rows: List<RawLogEntry> = emptyList(),
    val summary: List<CommandSummary> = emptyList(),
)

@HiltViewModel
class LogViewerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val fileName: String = savedStateHandle.get<String>(LOG_FILE_ARG).orEmpty()

    private val content = MutableStateFlow<Result<RawLogContent>?>(null)
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(LogFilter.ALL)

    private val summary: StateFlow<List<CommandSummary>> = content
        .map { result -> result?.getOrNull()?.let { RawLogParser.summarize(it.entries) }.orEmpty() }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val state: StateFlow<LogViewerUiState> = combine(content, query, filter, summary) { result, q, f, sum ->
        val loaded = result?.getOrNull()
        LogViewerUiState(
            fileName = fileName,
            isLoading = result == null,
            error = result?.exceptionOrNull()?.let { it.message ?: "Impossibile leggere il file" },
            header = loaded?.header,
            totalEntries = loaded?.entries?.size ?: 0,
            truncated = loaded?.truncated ?: false,
            malformedLines = loaded?.malformedLines ?: 0,
            query = q,
            filter = f,
            rows = loaded?.entries?.let { applyFilter(it, q, f) }.orEmpty(),
            summary = if (q.isBlank()) sum else sum.filter { it.command.contains(q.trim(), ignoreCase = true) },
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), LogViewerUiState(fileName = fileName))

    init {
        viewModelScope.launch {
            content.value = withContext(Dispatchers.IO) {
                runCatching {
                    val file = LogFiles.resolve(context, fileName) ?: error("File non trovato: $fileName")
                    file.bufferedReader().useLines { RawLogParser.parse(it) }
                }
            }
        }
    }

    fun setQuery(value: String) {
        query.value = value
    }

    fun setFilter(value: LogFilter) {
        filter.value = value
    }

    private fun applyFilter(entries: List<RawLogEntry>, q: String, f: LogFilter): List<RawLogEntry> {
        val needle = q.trim()
        return entries.filter { e ->
            val passFilter = when (f) {
                LogFilter.ALL -> true
                LogFilter.ERRORS -> e.isError
                LogFilter.EVENTS -> e.isEvent
            }
            passFilter && (needle.isEmpty() ||
                e.command.contains(needle, ignoreCase = true) ||
                e.status.contains(needle, ignoreCase = true) ||
                e.response.contains(needle, ignoreCase = true))
        }
    }
}

@Composable
fun LogViewerScreen(
    onBack: () -> Unit,
    viewModel: LogViewerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.indietro))
            }
            Text(
                state.fileName,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            IconButton(onClick = { LogFiles.shareIntent(context, state.fileName)?.let(context::startActivity) }) {
                Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.condividi))
            }
        }

        when {
            state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            state.error != null -> Text(
                state.error.orEmpty(),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp),
            )
            else -> {
                state.header?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                val notes = buildList {
                    add("${state.totalEntries} righe")
                    if (state.truncated) add("file troncato a ${RawLogParser.MAX_ENTRIES} righe")
                    if (state.malformedLines > 0) add("${state.malformedLines} righe illeggibili")
                }
                Text(
                    notes.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )

                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::setQuery,
                    label = { Text(stringResource(R.string.log_cerca)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setQuery("") }) {
                                Icon(Icons.Filled.Clear, contentDescription = null)
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                )

                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.log_tab_righe)) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.log_tab_riepilogo)) })
                }

                if (tab == 0) {
                    FilterChips(state.filter, viewModel::setFilter)
                    EntryList(state.rows)
                } else {
                    SummaryList(state.summary) { command ->
                        viewModel.setQuery(command)
                        viewModel.setFilter(LogFilter.ALL)
                        tab = 0
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChips(selected: LogFilter, onSelect: (LogFilter) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        listOf(
            LogFilter.ALL to R.string.log_filtro_tutto,
            LogFilter.ERRORS to R.string.log_filtro_errori,
            LogFilter.EVENTS to R.string.log_filtro_eventi,
        ).forEach { (filter, label) ->
            FilterChip(
                selected = selected == filter,
                onClick = { onSelect(filter) },
                label = { Text(stringResource(label)) },
            )
        }
    }
}

@Composable
private fun EntryList(rows: List<RawLogEntry>) {
    if (rows.isEmpty()) {
        Text(
            stringResource(R.string.log_nessuna_riga),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(rows) { entry -> EntryRow(entry) }
    }
}

@Composable
private fun EntryRow(entry: RawLogEntry) {
    val statusColor = when {
        entry.isEvent -> MaterialTheme.colorScheme.tertiary
        entry.isError -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.primary
    }
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(formatElapsed(entry.elapsedMs), fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(entry.command, fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(entry.status, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = statusColor)
            entry.latencyMs?.let {
                Text("${it} ms", fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (entry.response.isNotEmpty()) {
            Text(entry.response, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}

@Composable
private fun SummaryList(summary: List<CommandSummary>, onSelect: (String) -> Unit) {
    if (summary.isEmpty()) {
        Text(
            stringResource(R.string.log_nessuna_riga),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(16.dp),
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                stringResource(R.string.log_riepilogo_spiegazione),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        items(summary, key = { it.command }) { s ->
            ListItem(
                headlineContent = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(s.command, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                        if (s.changes) Badge(containerColor = Color(0xFF2E7D32)) { Text("CAMBIA") }
                        if (s.okCount == 0) Badge { Text(s.lastStatus) }
                    }
                },
                supportingContent = {
                    Column {
                        Text(
                            "${s.count} richieste · ${s.okCount} OK · ${s.errorCount} errori" +
                                (s.avgLatencyMs?.let { " · ~$it ms" } ?: "") +
                                " · ${s.distinctResponses} risposte diverse",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (s.lastResponse.isNotEmpty()) {
                            Text(
                                s.lastResponse,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                modifier = Modifier.clickable { onSelect(s.command) },
            )
            HorizontalDivider()
        }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    val millis = ms % 1000
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d.%03d".format(m, s, millis)
}
