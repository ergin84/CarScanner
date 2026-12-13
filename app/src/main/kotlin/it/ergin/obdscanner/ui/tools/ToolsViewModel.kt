package it.ergin.obdscanner.ui.tools

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import it.ergin.obdscanner.elm.ElmError
import it.ergin.obdscanner.obd.DidAnalysis
import it.ergin.obdscanner.obd.DidInterpretation
import it.ergin.obdscanner.obd.FormulaEvaluator
import it.ergin.obdscanner.obd.pid.ManufacturerPidJson
import it.ergin.obdscanner.obd.pid.ManufacturerPids
import it.ergin.obdscanner.service.EcuIdentity
import it.ergin.obdscanner.service.ElmGateway
import it.ergin.obdscanner.service.NotConnectedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class TerminalEntry(val command: String, val response: String, val isError: Boolean = false)

/** Un DID che ha risposto positivamente (`62 DID ...`). */
data class DidResult(
    val did: String,
    val header: String,
    val payload: ByteArray,
    /** Byte cambiati rispetto alla lettura precedente (evidenziati nella UI). */
    val changedBytes: Set<Int> = emptySet(),
    /** Byte cambiati almeno una volta durante il monitoraggio. */
    val everChanged: Set<Int> = emptySet(),
    val reads: Int = 1,
) {
    val payloadHex: String get() = payload.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    override fun equals(other: Any?): Boolean =
        other is DidResult && other.did == did && other.header == header &&
            other.payload.contentEquals(payload) && other.changedBytes == changedBytes &&
            other.everChanged == everChanged && other.reads == reads

    override fun hashCode(): Int = (did.hashCode() * 31 + header.hashCode()) * 31 + payload.contentHashCode()
}

/** Intervalli di DID preimpostati: solo intervalli, nessun DID \"inventato\". */
data class DidRangePreset(val label: String, val start: String, val end: String)

val DID_PRESETS = listOf(
    DidRangePreset("F180–F19F identificazione (ISO 14229)", "F180", "F19F"),
    DidRangePreset("F400–F4FF PID OBD via UDS", "F400", "F4FF"),
    DidRangePreset("0000–00FF", "0000", "00FF"),
    DidRangePreset("0100–01FF", "0100", "01FF"),
    DidRangePreset("0300–03FF", "0300", "03FF"),
    DidRangePreset("0400–04FF", "0400", "04FF"),
    DidRangePreset("DD00–DDFF", "DD00", "DDFF"),
)

/** Bozza del dialog "Salva DID" nel file PID utente. */
data class SaveDidDraft(
    val did: String,
    val header: String,
    val id: String,
    val name: String,
    val formula: String,
    val unit: String,
    val category: String,
    val cylinder: String = "",
    val verified: Boolean = false,
    val preview: String? = null,
    val error: String? = null,
)

data class ToolsUiState(
    val connected: Boolean = false,
    // Terminale
    val terminalHistory: List<TerminalEntry> = emptyList(),
    val currentCommand: String = "",
    val terminalHeader: String = "7DF",
    // DID Explorer
    val didHeader: String = "7E0",
    val didStart: String = "F400",
    val didEnd: String = "F4FF",
    val didDelayMs: String = "30",
    val pausePolling: Boolean = true,
    val isScanning: Boolean = false,
    val isWatching: Boolean = false,
    val scanCurrent: String? = null,
    val scanDone: Int = 0,
    val scanTotal: Int = 0,
    val noResponseCount: Int = 0,
    val negativeCounts: Map<String, Int> = emptyMap(),
    val didResults: List<DidResult> = emptyList(),
    val didError: String? = null,
    val targetValue: String = "",
    val onlyChanging: Boolean = false,
    val saveDraft: SaveDidDraft? = null,
    val placeholders: List<ManufacturerPidJson> = emptyList(),
    val savedMessage: String? = null,
    // Info / diagnostica
    val identity: EcuIdentity? = null,
    val requestsPerSecond: Double? = null,
)

@HiltViewModel
class ToolsViewModel @Inject constructor(
    private val gateway: ElmGateway,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(ToolsUiState())
    val state: StateFlow<ToolsUiState> = _state.asStateFlow()

    val pollingPaused: StateFlow<Boolean> = gateway.pollingPaused
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private var scanJob: Job? = null
    private var watchJob: Job? = null
    /** True se la pausa del polling l'ha chiesta questo ViewModel (va tolta alla fine). */
    private var pausedByMe = false

    init {
        viewModelScope.launch {
            gateway.connected.collect { connected ->
                _state.update { it.copy(connected = connected) }
                if (!connected) {
                    scanJob?.cancel()
                    watchJob?.cancel()
                    pausedByMe = false
                    _state.update { it.copy(isScanning = false, isWatching = false) }
                }
            }
        }
        viewModelScope.launch {
            gateway.ecuIdentity.collect { id -> _state.update { it.copy(identity = id) } }
        }
        viewModelScope.launch {
            while (isActive) {
                _state.update { it.copy(requestsPerSecond = if (gateway.connected.value) gateway.requestsPerSecond else null) }
                delay(1000)
            }
        }
        viewModelScope.launch {
            val all = withContext(Dispatchers.IO) { ManufacturerPids.loadJson(context) }
            _state.update { it.copy(placeholders = all) }
        }
    }

    // --- Terminale ---

    fun setCommand(cmd: String) { _state.update { it.copy(currentCommand = cmd) } }
    fun setTerminalHeader(h: String) { _state.update { it.copy(terminalHeader = h.uppercase().take(3)) } }

    fun sendCommand() {
        val input = _state.value.currentCommand
        if (input.isBlank()) return
        val decision = CommandPolicy.evaluate(input)
        val shown = input.trim().uppercase()
        if (decision is CommandPolicy.Decision.Blocked) {
            appendTerminal(TerminalEntry(shown, "BLOCCATO: ${decision.reason}", isError = true))
            return
        }
        val header = CommandPolicy.normalizeHeader(_state.value.terminalHeader)
        if (header == null) {
            appendTerminal(TerminalEntry(shown, "Header non valido: servono 3 cifre esadecimali (es. 7DF, 7E0).", isError = true))
            return
        }
        viewModelScope.launch {
            val entry = when (decision) {
                is CommandPolicy.Decision.At -> gateway.sendAt(decision.command).fold(
                    onSuccess = { TerminalEntry(decision.command, it) },
                    onFailure = { TerminalEntry(decision.command, describeError(it), isError = true) },
                )
                is CommandPolicy.Decision.Request -> gateway.send(decision.hex, 3000, header).fold(
                    onSuccess = { TerminalEntry("[$header] ${decision.hex}", it.rawLine) },
                    onFailure = { TerminalEntry("[$header] ${decision.hex}", describeError(it), isError = true) },
                )
                is CommandPolicy.Decision.Blocked -> return@launch
            }
            appendTerminal(entry)
        }
    }

    private fun appendTerminal(entry: TerminalEntry) {
        _state.update {
            it.copy(terminalHistory = (it.terminalHistory + entry).takeLast(200), currentCommand = "")
        }
    }

    // --- DID Explorer: parametri ---

    fun setDidHeader(h: String) { _state.update { it.copy(didHeader = h.uppercase().take(3)) } }
    fun setDidStart(s: String) { _state.update { it.copy(didStart = s.uppercase().take(4)) } }
    fun setDidEnd(e: String) { _state.update { it.copy(didEnd = e.uppercase().take(4)) } }
    fun setDidDelay(d: String) { _state.update { it.copy(didDelayMs = d.filter(Char::isDigit).take(4)) } }
    fun setPausePolling(p: Boolean) { _state.update { it.copy(pausePolling = p) } }
    fun applyPreset(p: DidRangePreset) { _state.update { it.copy(didStart = p.start, didEnd = p.end) } }
    fun setTargetValue(v: String) { _state.update { it.copy(targetValue = v) } }
    fun setOnlyChanging(v: Boolean) { _state.update { it.copy(onlyChanging = v) } }
    fun clearResults() {
        _state.update { it.copy(didResults = emptyList(), negativeCounts = emptyMap(), noResponseCount = 0) }
    }

    /** Valore cercato in formato italiano o inglese ("2,98" o "2.98"). */
    fun parsedTarget(): Double? = _state.value.targetValue.trim().replace(',', '.').toDoubleOrNull()

    fun matchesFor(result: DidResult): List<DidInterpretation> {
        val target = parsedTarget() ?: return emptyList()
        return DidAnalysis.matches(result.payload, target).take(4)
    }

    // --- DID Explorer: scansione ---

    fun startDidScan() {
        val s = _state.value
        val header = CommandPolicy.normalizeHeader(s.didHeader)
        val range = DidAnalysis.parseRange(s.didStart, s.didEnd)
        when {
            header == null -> return setDidError("Header non valido (es. 7E0).")
            range == null -> return setDidError("Intervallo non valido: inizio e fine a 4 cifre esadecimali, inizio ≤ fine.")
            !gateway.connected.value -> return setDidError(NOT_CONNECTED)
        }
        stopWatch()
        val delayMs = s.didDelayMs.toLongOrNull()?.coerceIn(0, 2000) ?: 30
        _state.update {
            it.copy(
                isScanning = true, didError = null, scanDone = 0,
                scanTotal = range.last - range.first + 1, scanCurrent = null,
            )
        }
        if (s.pausePolling) pausePolling()

        scanJob = viewModelScope.launch {
            try {
                for (did in range) {
                    if (!isActive) break
                    val didHex = "%04X".format(did)
                    _state.update { it.copy(scanCurrent = didHex) }
                    val result = gateway.send("22$didHex", 1000, header)
                    val parsed = result.getOrNull()
                    val payload = parsed?.payloadFor("22", didHex)
                    when {
                        payload != null -> upsertResult(didHex, header, payload)
                        parsed != null -> {
                            val nrc = parsed.negativeResponseCode("22")
                            val key = nrc?.let { "%02X %s".format(it, DidAnalysis.nrcName(it)) } ?: "altro"
                            _state.update { st ->
                                st.copy(negativeCounts = st.negativeCounts + (key to (st.negativeCounts[key] ?: 0) + 1))
                            }
                        }
                        result.exceptionOrNull() is NotConnectedException -> {
                            setDidError(NOT_CONNECTED)
                            break
                        }
                        else -> _state.update { it.copy(noResponseCount = it.noResponseCount + 1) }
                    }
                    _state.update { it.copy(scanDone = it.scanDone + 1) }
                    if (delayMs > 0) delay(delayMs)
                }
            } finally {
                _state.update { it.copy(isScanning = false, scanCurrent = null) }
                resumePollingIfMine(otherToolRunning = watchJob?.isActive == true)
            }
        }
    }

    fun stopDidScan() {
        scanJob?.cancel()
    }

    /**
     * Rilegge in ciclo i DID trovati per vedere quali byte cambiano (es. a motore acceso/spento,
     * durante una rigenerazione o mentre il valore in Car Scanner sale).
     */
    fun startWatch() {
        val targets = _state.value.didResults.map { it.did to it.header }
        if (targets.isEmpty() || !gateway.connected.value) return
        val delayMs = _state.value.didDelayMs.toLongOrNull()?.coerceIn(0, 2000) ?: 30
        _state.update { it.copy(isWatching = true) }
        if (_state.value.pausePolling) pausePolling()
        watchJob = viewModelScope.launch {
            try {
                while (isActive) {
                    for ((did, header) in targets) {
                        if (!isActive) break
                        val parsed = gateway.send("22$did", 1000, header).getOrNull() ?: continue
                        parsed.payloadFor("22", did)?.let { upsertResult(did, header, it) }
                        if (delayMs > 0) delay(delayMs)
                    }
                    delay(200)
                }
            } finally {
                _state.update { it.copy(isWatching = false) }
                resumePollingIfMine(otherToolRunning = scanJob?.isActive == true)
            }
        }
    }

    fun stopWatch() {
        watchJob?.cancel()
    }

    private fun upsertResult(did: String, header: String, payload: ByteArray) {
        _state.update { st ->
            val index = st.didResults.indexOfFirst { it.did == did && it.header == header }
            val list = st.didResults.toMutableList()
            if (index >= 0) {
                val old = list[index]
                val changed = DidAnalysis.changedBytes(old.payload, payload)
                list[index] = old.copy(
                    payload = payload,
                    changedBytes = changed,
                    everChanged = old.everChanged + changed,
                    reads = old.reads + 1,
                )
            } else {
                list += DidResult(did, header, payload)
            }
            st.copy(didResults = list)
        }
    }

    private fun pausePolling() {
        if (!gateway.pollingPaused.value) {
            gateway.setPollingPaused(true)
            pausedByMe = true
        }
    }

    /** Chiamato dal `finally` di scansione/monitoraggio (il job chiamante è ancora "attivo"). */
    private fun resumePollingIfMine(otherToolRunning: Boolean) {
        if (pausedByMe && !otherToolRunning) {
            gateway.setPollingPaused(false)
            pausedByMe = false
        }
    }

    private fun setDidError(msg: String) { _state.update { it.copy(didError = msg) } }

    // --- Salvataggio nel file PID utente ---

    fun openSaveDialog(result: DidResult) {
        val best = matchesFor(result).firstOrNull()
        _state.update {
            it.copy(
                saveDraft = SaveDidDraft(
                    did = result.did,
                    header = result.header,
                    id = "user_${result.header}_${result.did}".lowercase(),
                    name = "DID ${result.did}",
                    formula = best?.formula ?: "A",
                    unit = "",
                    category = "manufacturer",
                ).withPreview(result.payload),
                savedMessage = null,
            )
        }
    }

    /** Usa un placeholder esistente (es. ford_dpf_soot_pct): stesso id, nome, unità, categoria. */
    fun applyPlaceholder(p: ManufacturerPidJson) {
        updateDraft { it.copy(id = p.id, name = p.name, unit = p.unit, category = p.category, cylinder = p.cylinder?.toString().orEmpty()) }
    }

    fun updateDraft(transform: (SaveDidDraft) -> SaveDidDraft) {
        _state.update { st ->
            val draft = st.saveDraft ?: return@update st
            val payload = st.didResults.firstOrNull { it.did == draft.did && it.header == draft.header }?.payload
            st.copy(saveDraft = transform(draft).withPreview(payload))
        }
    }

    fun dismissSaveDialog() { _state.update { it.copy(saveDraft = null) } }

    fun confirmSave() {
        val draft = _state.value.saveDraft ?: return
        if (draft.id.isBlank() || draft.name.isBlank()) {
            updateDraft { it.copy(error = "Id e nome sono obbligatori.") }
            return
        }
        if (draft.preview == null) {
            updateDraft { it.copy(error = "Formula non valida.") }
            return
        }
        val cylinder = draft.cylinder.toIntOrNull()?.takeIf { it in 1..4 }
        val existing = _state.value.placeholders.firstOrNull { it.id == draft.id }
        val entry = ManufacturerPidJson(
            id = draft.id.trim(),
            name = draft.name.trim(),
            mode = "22",
            did = draft.did,
            header = draft.header,
            formula = draft.formula.trim(),
            unit = draft.unit.trim(),
            min = existing?.min ?: 0.0,
            max = existing?.max ?: 100.0,
            verified = draft.verified,
            category = draft.category.trim().ifEmpty { "manufacturer" },
            cylinder = cylinder,
            note = "Salvato dal DID Explorer il ${java.time.LocalDate.now()}",
        )
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { ManufacturerPids.saveUserPid(context, entry) }.isSuccess
            }
            if (ok) {
                val all = withContext(Dispatchers.IO) { ManufacturerPids.loadJson(context) }
                _state.update {
                    it.copy(
                        saveDraft = null,
                        placeholders = all,
                        savedMessage = if (entry.verified) {
                            "Salvato ${entry.id}: verrà letto durante il polling."
                        } else {
                            "Salvato ${entry.id} come non verificato: non viene letto finché non lo segni come verificato."
                        },
                    )
                }
            } else {
                updateDraft { it.copy(error = "Salvataggio non riuscito.") }
            }
        }
    }

    fun dismissSavedMessage() { _state.update { it.copy(savedMessage = null) } }

    private fun SaveDidDraft.withPreview(payload: ByteArray?): SaveDidDraft {
        val value = payload?.let {
            runCatching { it.ofFormula(formula) }.getOrNull()
        }
        return copy(preview = value?.let { "%.3f".format(it).trimEnd('0').trimEnd(',', '.') }, error = null)
    }

    private fun ByteArray.ofFormula(formula: String): Double? =
        FormulaEvaluator.evaluate(formula, this)?.takeIf { v -> v.isFinite() }

    private fun describeError(e: Throwable): String = when (e) {
        is NotConnectedException -> NOT_CONNECTED
        is ElmError.NoData -> "NO DATA"
        is ElmError.Timeout -> "Nessuna risposta (timeout)"
        is ElmError.UnknownCommand -> "? (comando non riconosciuto dall'adattatore)"
        is ElmError -> e.javaClass.simpleName
        else -> e.message ?: e.javaClass.simpleName
    }

    override fun onCleared() {
        scanJob?.cancel()
        watchJob?.cancel()
        if (pausedByMe) gateway.setPollingPaused(false)
        super.onCleared()
    }

    private companion object {
        const val NOT_CONNECTED = "Non connesso: collegati all'auto dalla pagina Connessione."
    }
}
