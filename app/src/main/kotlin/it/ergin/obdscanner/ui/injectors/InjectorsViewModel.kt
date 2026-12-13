package it.ergin.obdscanner.ui.injectors

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import it.ergin.obdscanner.dpf.RegenDetector
import it.ergin.obdscanner.injectors.IdleStability
import it.ergin.obdscanner.injectors.IdleStabilityRules
import it.ergin.obdscanner.injectors.InjectorBalanceRecorder
import it.ergin.obdscanner.injectors.InjectorRepository
import it.ergin.obdscanner.injectors.InjectorTestDao
import it.ergin.obdscanner.injectors.InjectorTestEntity
import it.ergin.obdscanner.injectors.Preconditions
import it.ergin.obdscanner.injectors.SampleStats
import it.ergin.obdscanner.injectors.TestResult
import it.ergin.obdscanner.obd.ConnectionState
import it.ergin.obdscanner.obd.Reading
import it.ergin.obdscanner.obd.pid.ManufacturerPids
import it.ergin.obdscanner.polling.LiveDataRepository
import it.ergin.obdscanner.service.ConnectionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private const val PID_RPM = "01_0C"
private const val PID_SPEED = "01_0D"
private const val PID_COOLANT = "01_05"

/** Finestra dei grafici live. */
const val INJECTOR_WINDOW_MS = 120_000L
const val IDLE_WINDOW_MS = 60_000L
const val TEST_DURATION_MS = 60_000L

/** Un PID costruttore verificato che fornisce il dato di un cilindro. */
data class CylinderChannel(val cylinder: Int, val pidId: String, val name: String, val unit: String)

sealed interface TestPhase {
    data object Idle : TestPhase
    data class Recording(val elapsedMs: Long) : TestPhase
    data class Done(val result: TestResult, val saved: Boolean) : TestPhase
    data class Aborted(val reason: String) : TestPhase
}

data class InjectorsUiState(
    val loading: Boolean = true,
    val connected: Boolean = false,
    /** PID per-cilindro verificati: se vuoto la vista per cilindro è "NotSupported". */
    val channels: List<CylinderChannel> = emptyList(),
    /** Voci per-cilindro presenti nel JSON ma ancora `verified: false`. */
    val placeholderCount: Int = 0,
    val cylinderValues: Map<Int, Double> = emptyMap(),
    val cylinderHistory: Map<Int, List<Pair<Long, Double>>> = emptyMap(),
    val rpm: Double? = null,
    val rpmHistory: List<Pair<Long, Double>> = emptyList(),
    val idleStats: SampleStats? = null,
    val idleStability: IdleStability? = null,
    val vehicleStopped: Boolean? = null,
    val preconditions: Preconditions = Preconditions(null, null, null, true),
    val test: TestPhase = TestPhase.Idle,
    val history: List<InjectorTestEntity> = emptyList(),
    val nowMs: Long = System.currentTimeMillis(),
) {
    val unit: String get() = channels.firstOrNull()?.unit ?: "mg/corsa"
}

@HiltViewModel
class InjectorsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val liveData: LiveDataRepository,
    private val regenDetector: RegenDetector,
    private val connection: ConnectionRepository,
    injectorTestDao: InjectorTestDao,
) : ViewModel() {

    private val repository = InjectorRepository(injectorTestDao)
    private val _state = MutableStateFlow(InjectorsUiState())
    val state: StateFlow<InjectorsUiState> = _state

    private val lastSeen = mutableMapOf<String, Long>()
    private val cylinderBuffers = mutableMapOf<Int, ArrayDeque<Pair<Long, Double>>>()
    private val rpmBuffer = ArrayDeque<Pair<Long, Double>>()
    /** Giri campionati solo a veicolo fermo, azzerati appena l'auto si muove. */
    private val idleRpmBuffer = ArrayDeque<Pair<Long, Double>>()
    private var lastSpeed: Double? = null

    private val recorder = InjectorBalanceRecorder()
    private var testJob: Job? = null

    init {
        viewModelScope.launch {
            val all = withContext(Dispatchers.IO) { ManufacturerPids.loadJson(context) }
            val perCylinder = all.filter { it.category == "injectors" && it.cylinder in 1..4 }
            val channels = perCylinder.filter { it.verified }
                .mapNotNull { p -> p.cylinder?.let { CylinderChannel(it, p.id, p.name, p.unit) } }
                .distinctBy { it.cylinder }
                .sortedBy { it.cylinder }
            _state.update {
                it.copy(
                    loading = false,
                    channels = channels,
                    placeholderCount = perCylinder.count { p -> !p.verified },
                )
            }
        }
        viewModelScope.launch {
            connection.state.collect { s ->
                _state.update { it.copy(connected = s is ConnectionState.Connected) }
            }
        }
        viewModelScope.launch {
            repository.history.collect { h -> _state.update { it.copy(history = h) } }
        }
        viewModelScope.launch {
            liveData.readings.collect { ingest(it) }
        }
    }

    private fun ingest(readings: Map<String, Reading>) {
        val channels = _state.value.channels
        val cylinderOf = channels.associate { it.pidId to it.cylinder }
        val recording = _state.value.test is TestPhase.Recording

        for ((pidId, r) in readings) {
            if (lastSeen[pidId] == r.timestampMs) continue
            lastSeen[pidId] = r.timestampMs
            when {
                pidId == PID_SPEED -> {
                    lastSpeed = r.value
                    if (r.value > 0) idleRpmBuffer.clear()
                }
                pidId == PID_RPM -> {
                    rpmBuffer.addLast(r.timestampMs to r.value)
                    if (lastSpeed == 0.0 && r.value > 0) idleRpmBuffer.addLast(r.timestampMs to r.value)
                    if (recording) recorder.addRpm(r.value)
                }
                pidId in cylinderOf -> {
                    val cyl = cylinderOf.getValue(pidId)
                    cylinderBuffers.getOrPut(cyl) { ArrayDeque() }.addLast(r.timestampMs to r.value)
                    if (recording) recorder.addCylinder(cyl, r.value)
                }
            }
        }

        val now = System.currentTimeMillis()
        trim(rpmBuffer, now - INJECTOR_WINDOW_MS)
        trim(idleRpmBuffer, now - IDLE_WINDOW_MS)
        cylinderBuffers.values.forEach { trim(it, now - INJECTOR_WINDOW_MS) }

        // Se la connessione cade i dati spariscono: niente statistiche su valori vecchi.
        if (readings.isEmpty()) {
            rpmBuffer.clear()
            idleRpmBuffer.clear()
            cylinderBuffers.clear()
            lastSpeed = null
        }

        val idleStats = SampleStats.of(idleRpmBuffer.map { it.second })
        _state.update {
            it.copy(
                cylinderValues = readings.entries
                    .mapNotNull { (id, r) -> cylinderOf[id]?.let { cyl -> cyl to r.value } }
                    .toMap(),
                cylinderHistory = cylinderBuffers.mapValues { (_, b) -> b.toList() },
                rpm = readings[PID_RPM]?.value,
                rpmHistory = rpmBuffer.toList(),
                idleStats = idleStats,
                idleStability = IdleStabilityRules.classify(idleStats),
                vehicleStopped = lastSpeed?.let { s -> s == 0.0 },
                preconditions = Preconditions.evaluate(
                    rpm = readings[PID_RPM]?.value,
                    coolantC = readings[PID_COOLANT]?.value,
                    speedKmh = readings[PID_SPEED]?.value,
                    regenPhase = regenDetector.state.value.phase,
                ),
                nowMs = now,
            )
        }
    }

    private fun trim(buffer: ArrayDeque<Pair<Long, Double>>, fromMs: Long) {
        while (buffer.isNotEmpty() && buffer.first().first < fromMs) buffer.removeFirst()
    }

    fun startTest() {
        if (!_state.value.preconditions.allMet || testJob?.isActive == true) return
        val start = System.currentTimeMillis()
        recorder.start(start)
        _state.update { it.copy(test = TestPhase.Recording(0)) }
        testJob = viewModelScope.launch {
            while (isActive) {
                delay(500)
                val now = System.currentTimeMillis()
                val pre = _state.value.preconditions
                val abortReason = when {
                    !_state.value.connected -> "Connessione persa"
                    pre.engineRunning == false -> "Motore spento"
                    pre.vehicleStopped == false -> "Il veicolo si è mosso"
                    !pre.noRegenActive -> "È partita una rigenerazione DPF"
                    else -> null
                }
                if (abortReason != null) {
                    _state.update { it.copy(test = TestPhase.Aborted(abortReason)) }
                    return@launch
                }
                val elapsed = now - start
                if (elapsed >= TEST_DURATION_MS) {
                    val result = recorder.finish(now)
                    val saved = repository.save(result)
                    _state.update { it.copy(test = TestPhase.Done(result, saved)) }
                    return@launch
                }
                _state.update { it.copy(test = TestPhase.Recording(elapsed)) }
            }
        }
    }

    fun resetTest() {
        testJob?.cancel()
        testJob = null
        _state.update { it.copy(test = TestPhase.Idle) }
    }
}
