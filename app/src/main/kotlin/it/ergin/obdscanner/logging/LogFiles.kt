package it.ergin.obdscanner.logging

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

data class LogFileInfo(
    val name: String,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val isRawTraffic: Boolean,
)

/** Accesso ai file di log in `<external files>/logs` (stessa cartella del FileProvider). */
object LogFiles {

    fun directory(context: Context): File =
        (context.getExternalFilesDir("logs") ?: File(context.filesDir, "logs")).apply { mkdirs() }

    fun list(context: Context): List<LogFileInfo> =
        directory(context).listFiles { f -> f.isFile && f.name.endsWith(".csv") }
            .orEmpty()
            .sortedByDescending { it.lastModified() }
            .map {
                LogFileInfo(
                    name = it.name,
                    sizeBytes = it.length(),
                    modifiedMs = it.lastModified(),
                    isRawTraffic = it.name.startsWith(RawTrafficLogger.FILE_PREFIX),
                )
            }

    /**
     * Risolve un nome file dentro la cartella log. Rifiuta percorsi che escono dalla cartella
     * (il nome arriva da un argomento di navigazione).
     */
    fun resolve(context: Context, name: String): File? {
        val dir = directory(context).canonicalFile
        val file = File(dir, name).canonicalFile
        return file.takeIf { it.parentFile == dir && it.isFile }
    }

    fun delete(context: Context, name: String): Boolean = resolve(context, name)?.delete() == true

    /** Share sheet di sistema (Drive, Telegram, email...) tramite FileProvider. */
    fun shareIntent(context: Context, name: String): Intent? {
        val file = resolve(context, name) ?: return null
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("text/csv")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, "Condividi log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
