package it.ergin.obdscanner

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Salva lo stack trace dell'ultimo crash in un file privato, così si può leggere
 * dall'app al riavvio anche senza adb (es. in auto). Non intercetta gli ANR.
 */
object CrashLog {

    private const val FILE_NAME = "last_crash.txt"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                File(appContext.filesDir, FILE_NAME).writeText(
                    "$time  thread=${thread.name}  v${BuildConfig.VERSION_NAME}\n${error.stackTraceToString()}"
                )
            }
            // Lascia al sistema il comportamento standard (chiusura dell'app).
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? =
        File(context.filesDir, FILE_NAME).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
    }
}
