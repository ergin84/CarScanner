package it.ergin.obdscanner.elm

import it.ergin.obdscanner.transport.ObdTransport
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

data class InitResult(
    val protocol: String,
    val batteryVoltage: String,
)

/**
 * Riceve ogni scambio comando/risposta con l'ELM327 (init, PID, AT...).
 * Chiamato sul thread della sessione: l'implementazione non deve bloccare.
 */
fun interface ElmTrafficListener {
    /**
     * @param response risposta grezza così come arrivata (senza il prompt `>`), null se timeout
     * @param status "OK", testo dell'errore ELM (es. "NO DATA") o "TIMEOUT"
     */
    fun onExchange(command: String, response: String?, latencyMs: Long, status: String)
}

class ElmSession(
    private val transport: ObdTransport,
    private val trafficListener: ElmTrafficListener? = null,
) {

    private val mutex = Mutex()
    var protocol: String? = null
        private set
    var batteryVoltage: String? = null
        private set

    /** Header CAN attualmente impostato sull'adattatore (ATSH). */
    private var currentHeader: String = FUNCTIONAL_HEADER
    /** I cloni più vecchi rispondono `?` ad ATCRA: in quel caso non lo si invia più. */
    private var receiveFilterSupported = true

    /**
     * Run the ELM327 init sequence. Call once after transport.connect().
     * Logs but continues if any AT command returns "?".
     */
    suspend fun initialize(): Result<InitResult> {
        return runCatching {
            val resetAnswered = initCommand("ATZ", timeoutMs = 5000)
            val echoAnswered = initCommand("ATE0")
            if (!resetAnswered && !echoAnswered) {
                throw IOException("L'adattatore non risponde (nessun prompt '>' da ATZ/ATE0)")
            }
            initCommand("ATL0")
            initCommand("ATS0")
            initCommand("ATH1")
            initCommand("ATAT1")
            initCommand("ATSP0")
            currentHeader = FUNCTIONAL_HEADER
            initCommand("0100", timeoutMs = 3000)
            val dpn = rawCommand("ATDPN", timeoutMs = 2000)
            protocol = cleanAtResponse(dpn)
            val rv = rawCommand("ATRV", timeoutMs = 2000)
            batteryVoltage = cleanAtResponse(rv)
            InitResult(
                protocol = protocol ?: "unknown",
                batteryVoltage = batteryVoltage ?: "unknown"
            )
        }
    }

    /**
     * Send a single command and parse the response.
     * Retries up to 2 times on STOPPED or BUS_BUSY.
     */
    suspend fun sendCommand(
        cmd: String,
        timeoutMs: Long = 1000,
        header: String? = null,
    ): Result<ParsedResponse> {
        return mutex.withLock {
            selectHeader(header ?: FUNCTIONAL_HEADER)
            var lastResult: Result<ParsedResponse> = Result.failure(ElmError.Timeout)
            for (attempt in 0 until 3) {
                val raw = exchange(cmd, timeoutMs) { raw ->
                    ElmResponseParser.parse(raw, sentCommand = cmd)
                        .exceptionOrNull()?.message ?: STATUS_OK
                }
                if (raw == null) {
                    lastResult = Result.failure(ElmError.Timeout)
                    break
                }
                lastResult = ElmResponseParser.parse(raw, sentCommand = cmd)
                val err = lastResult.exceptionOrNull()
                // Si ritenta solo su STOPPED / BUS BUSY; ogni altro esito è definitivo.
                if (err !is ElmError.Stopped && err !is ElmError.BusBusy) break
                delay(100L * (attempt + 1))
            }
            lastResult
        }
    }

    /**
     * Comando AT grezzo (terminale): la risposta testuale dell'adattatore, senza parsing OBD.
     * Il chiamante deve filtrare i comandi ammessi (vedi ToolsViewModel).
     */
    suspend fun sendAt(cmd: String, timeoutMs: Long = 3000): String? = mutex.withLock {
        exchange(cmd, timeoutMs, ::atStatus)?.let(::cleanAtResponse)
    }

    /**
     * Imposta l'header di destinazione solo se cambia. Con header fisico (es. 7E0, 760)
     * si filtra anche la ricezione sulla risposta (header + 8), così rispondono solo quella
     * centralina e il riassemblaggio multi-frame non mescola frame di ECU diverse.
     */
    private suspend fun selectHeader(target: String) {
        val header = target.uppercase()
        if (header == currentHeader) return
        exchange("ATSH $header", 2000, ::atStatus)
        if (header == FUNCTIONAL_HEADER) {
            if (receiveFilterSupported) exchange("ATAR", 2000, ::atStatus)
        } else if (receiveFilterSupported) {
            responseHeaderFor(header)?.let { rx ->
                val answer = exchange("ATCRA $rx", 2000, ::atStatus)
                if (answer != null && cleanAtResponse(answer) == "?") receiveFilterSupported = false
            }
        }
        currentHeader = header
    }

    /**
     * Comando di init: se fallisce (timeout o `?`) si prosegue comunque.
     * @return true se l'adattatore ha risposto con il prompt.
     */
    private suspend fun initCommand(cmd: String, timeoutMs: Long = 2000): Boolean =
        exchange(cmd, timeoutMs, ::atStatus) != null

    private suspend fun rawCommand(cmd: String, timeoutMs: Long = 2000): String =
        exchange(cmd, timeoutMs, ::atStatus) ?: ""

    /**
     * Unico punto di I/O: invia, attende il prompt, misura la latenza e notifica il listener.
     * @return risposta grezza o null in caso di timeout/errore di lettura.
     */
    private suspend fun exchange(
        cmd: String,
        timeoutMs: Long,
        statusOf: (String) -> String,
    ): String? {
        val start = System.currentTimeMillis()
        transport.write(cmd)
        val raw = try {
            transport.readUntilPrompt(timeoutMs)
        } catch (e: IOException) {
            trafficListener?.onExchange(cmd, null, System.currentTimeMillis() - start, STATUS_TIMEOUT)
            return null
        }
        trafficListener?.onExchange(
            cmd,
            raw.replace(">", "").trim(),
            System.currentTimeMillis() - start,
            statusOf(raw),
        )
        return raw
    }

    private fun atStatus(raw: String): String =
        if (cleanAtResponse(raw) == "?") "?" else STATUS_OK

    private fun cleanAtResponse(raw: String): String =
        raw.replace(">", "").trim()

    companion object {
        /** Richiesta funzionale OBD (tutte le centraline emissioni rispondono). */
        const val FUNCTIONAL_HEADER = "7DF"
        private const val STATUS_OK = "OK"
        private const val STATUS_TIMEOUT = "TIMEOUT"

        /** CAN 11 bit, indirizzamento fisico: la risposta arriva su richiesta + 8 (7E0 → 7E8). */
        fun responseHeaderFor(requestHeader: String): String? {
            val id = requestHeader.toIntOrNull(16) ?: return null
            if (requestHeader.length != 3 || id > 0x7F7) return null
            return "%03X".format(id + 8)
        }
    }
}
