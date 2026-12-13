package it.ergin.obdscanner.service

import it.ergin.obdscanner.elm.ElmSession
import it.ergin.obdscanner.elm.ParsedResponse
import it.ergin.obdscanner.obd.pid.PidDefinition
import it.ergin.obdscanner.polling.PollingScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Nessuna sessione ELM attiva: l'utente deve connettersi dalla schermata Connessione. */
class NotConnectedException : IllegalStateException("Non connesso all'adattatore")

/**
 * Punto d'accesso condiviso alla sessione ELM aperta da [ObdForegroundService], per gli
 * strumenti (terminale, DID Explorer, scansione moduli). La sessione serializza già i
 * comandi con il suo Mutex, quindi strumenti e polling non si sovrappongono mai sul filo.
 *
 * Il filtro dei comandi ammessi (solo lettura) è responsabilità del chiamante: vedi
 * [it.ergin.obdscanner.ui.tools.CommandPolicy].
 */
@Singleton
class ElmGateway @Inject constructor() {

    @Volatile private var session: ElmSession? = null
    @Volatile private var scheduler: PollingScheduler? = null

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _pollingPaused = MutableStateFlow(false)
    val pollingPaused: StateFlow<Boolean> = _pollingPaused.asStateFlow()

    /** PID effettivamente interrogati nella sessione (solo quelli supportati dall'auto). */
    private val _activePids = MutableStateFlow<List<PidDefinition>>(emptyList())
    val activePids: StateFlow<List<PidDefinition>> = _activePids.asStateFlow()

    /** Identificativi della centralina letti all'avvio (modo 09). */
    private val _ecuIdentity = MutableStateFlow<EcuIdentity?>(null)
    val ecuIdentity: StateFlow<EcuIdentity?> = _ecuIdentity.asStateFlow()

    val requestsPerSecond: Double get() = scheduler?.requestsPerSecond ?: 0.0

    fun attach(session: ElmSession, scheduler: PollingScheduler, identity: EcuIdentity) {
        this.session = session
        this.scheduler = scheduler
        _ecuIdentity.value = identity
        scheduler.setPaused(_pollingPaused.value)
        _connected.value = true
    }

    fun setActivePids(pids: List<PidDefinition>) {
        _activePids.value = pids
    }

    fun detach() {
        session = null
        scheduler = null
        _connected.value = false
        _pollingPaused.value = false
        _activePids.value = emptyList()
        _ecuIdentity.value = null
    }

    /** Sospende il polling (es. scansione DID) per avere l'adattatore tutto per sé. */
    fun setPollingPaused(paused: Boolean) {
        _pollingPaused.value = paused
        scheduler?.setPaused(paused)
    }

    suspend fun send(cmd: String, timeoutMs: Long = 1000, header: String? = null): Result<ParsedResponse> {
        val s = session ?: return Result.failure(NotConnectedException())
        return withContext(Dispatchers.IO) {
            try {
                s.sendCommand(cmd, timeoutMs, header)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    /** Comando AT con risposta testuale (solo i comandi ammessi dal terminale). */
    suspend fun sendAt(cmd: String): Result<String> {
        val s = session ?: return Result.failure(NotConnectedException())
        return withContext(Dispatchers.IO) {
            try {
                s.sendAt(cmd)?.let { Result.success(it) } ?: Result.failure(IllegalStateException("Nessuna risposta"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}

data class EcuIdentity(
    val vin: String?,
    val calibrationId: String?,
    val cvn: String?,
    val ecuName: String?,
    val protocol: String,
    val supportedPids: List<String>,
)
