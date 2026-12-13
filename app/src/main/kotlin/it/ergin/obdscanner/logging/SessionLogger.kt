package it.ergin.obdscanner.logging

import android.content.Context
import it.ergin.obdscanner.obd.Reading
import kotlinx.coroutines.*
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.*

class SessionLogger(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private var writer: BufferedWriter? = null
    private var sessionStart: Long = 0
    var currentFile: File? = null
        private set

    private val flushJob = scope.launch(Dispatchers.IO) {
        while (isActive) {
            delay(2000)
            runCatching { writer?.flush() }
        }
    }

    fun startSession(vin: String?, protocol: String?, appVersion: String) {
        sessionStart = System.currentTimeMillis()
        val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(sessionStart))
        val logsDir = context.getExternalFilesDir("logs") ?: context.filesDir
        logsDir.mkdirs()
        val file = File(logsDir, "obd_$dateStr.csv")
        currentFile = file

        scope.launch(Dispatchers.IO) {
            val w = BufferedWriter(FileWriter(file))
            w.write("# vehicle=${vin ?: "unknown"}, protocol=${protocol ?: "unknown"}, app_version=$appVersion\n")
            w.write("timestamp_ms,elapsed_ms,pid_id,value,unit,raw_hex\n")
            writer = w
        }
    }

    fun logReading(reading: Reading) {
        scope.launch(Dispatchers.IO) {
            val elapsed = reading.timestampMs - sessionStart
            val line = "${reading.timestampMs},$elapsed,${reading.pidId},${reading.value},${reading.unit},${reading.rawHex}\n"
            runCatching { writer?.write(line) }
        }
    }

    fun logEvent(eventName: String, detail: String = "") {
        val now = System.currentTimeMillis()
        val elapsed = now - sessionStart
        scope.launch(Dispatchers.IO) {
            runCatching { writer?.write("$now,$elapsed,EVENT,$eventName,$detail,\n") }
        }
    }

    fun endSession() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                writer?.flush()
                writer?.close()
            }
            writer = null
            currentFile = null
        }
    }

    fun cancel() {
        flushJob.cancel()
        endSession()
    }
}
