package it.ergin.obdscanner.logging

import android.content.Context
import it.ergin.obdscanner.elm.ElmTrafficListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val FLUSH_INTERVAL_MS = 1500L

/**
 * Log grezzo di tutto il traffico con l'ELM327: una riga per ogni comando inviato
 * con la risposta esattamente come arrivata. Serve a identificare i dati che l'auto espone.
 *
 * File: `<external files>/logs/obd_raw_YYYYMMDD_HHmmss.csv`
 * ```
 * timestamp_ms,elapsed_ms,command,latency_ms,status,response
 * 1733823600123,950,010C,64,OK,"7E804410C0C84"
 * ```
 * Le righe `#EVENT` riportano eventi (protocollo, VIN, PID supportati, disconnessioni).
 *
 * Scrittura su un'unica coroutine IO alimentata da un Channel: chi registra non attende
 * mai il disco e le righe non si mescolano. Flush ogni ~1,5 s e alla chiusura.
 */
class RawTrafficLogger private constructor(
    val file: File,
    header: String,
) : ElmTrafficListener {

    private val startMs = System.currentTimeMillis()
    private val lines = Channel<String>(Channel.UNLIMITED)
    // Scope proprio: il log deve sopravvivere alla cancellazione della sessione
    // finché close() non ha scritto le ultime righe.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val writerJob = scope.launch {
        runCatching {
            BufferedWriter(FileWriter(file)).use { w ->
                w.write(header)
                var lastFlush = System.currentTimeMillis()
                while (true) {
                    val received = withTimeoutOrNull(FLUSH_INTERVAL_MS) { lines.receiveCatching() }
                    if (received == null) {
                        w.flush() // nessuna riga nuova: svuota il buffer
                        lastFlush = System.currentTimeMillis()
                        continue
                    }
                    if (received.isClosed) break
                    w.write(received.getOrThrow())
                    if (System.currentTimeMillis() - lastFlush >= FLUSH_INTERVAL_MS) {
                        w.flush()
                        lastFlush = System.currentTimeMillis()
                    }
                }
                w.flush()
            }
        }
    }

    override fun onExchange(command: String, response: String?, latencyMs: Long, status: String) {
        enqueue(command, latencyMs.toString(), status, response.orEmpty())
    }

    /** Evento libero nel log, es. `logEvent("VIN", "WF0F...")`. */
    fun logEvent(name: String, detail: String = "") {
        enqueue("#EVENT", "", name, detail)
    }

    private fun enqueue(command: String, latency: String, status: String, response: String) {
        val now = System.currentTimeMillis()
        lines.trySend(
            "$now,${now - startMs},${csv(command)},$latency,${csv(status)},${csv(response)}\n"
        )
    }

    /** Chiude il file dopo aver scritto tutte le righe in coda. */
    suspend fun close() {
        lines.close()
        writerJob.join()
    }

    companion object {
        const val FILE_PREFIX = "obd_raw_"

        fun create(context: Context, deviceLabel: String, appVersion: String): RawTrafficLogger {
            val now = Date()
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(now)
            val dir = (context.getExternalFilesDir("logs") ?: File(context.filesDir, "logs"))
                .apply { mkdirs() }
            val file = File(dir, "$FILE_PREFIX$stamp.csv")
            val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(now)
            val header = "# type=raw_traffic, device=${deviceLabel.replace(',', ' ')}, " +
                "started=$iso, app_version=$appVersion\n" +
                "timestamp_ms,elapsed_ms,command,latency_ms,status,response\n"
            return RawTrafficLogger(file, header)
        }

        /** Le risposte multi-riga hanno `\r`: diventano ` | ` per restare su una riga CSV. */
        internal fun csv(value: String): String {
            val oneLine = value
                .replace("\r\n", "\r")
                .split('\r', '\n')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" | ")
            return "\"" + oneLine.replace("\"", "\"\"") + "\""
        }
    }
}
