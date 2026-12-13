package it.ergin.obdscanner.logging

import it.ergin.obdscanner.obd.Reading
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File

object LogReplay {

    data class SessionMeta(
        val file: File,
        val vehicle: String,
        val protocol: String,
        val appVersion: String,
        val startMs: Long,
    )

    fun parseMetadata(file: File): SessionMeta? {
        val firstLine = file.useLines { it.firstOrNull() } ?: return null
        if (!firstLine.startsWith("#")) return null
        val vehicle = Regex("vehicle=([^,]+)").find(firstLine)?.groupValues?.get(1)?.trim() ?: "unknown"
        val protocol = Regex("protocol=([^,]+)").find(firstLine)?.groupValues?.get(1)?.trim() ?: "unknown"
        val version = Regex("app_version=([^,\\s]+)").find(firstLine)?.groupValues?.get(1)?.trim() ?: "unknown"
        val startMs = file.name
            .removePrefix("obd_")
            .removeSuffix(".csv")
            .let {
                runCatching {
                    java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).parse(it)?.time
                }.getOrNull()
            } ?: file.lastModified()
        return SessionMeta(file, vehicle, protocol, version, startMs)
    }

    fun replay(file: File): Flow<Reading> = flow {
        file.bufferedReader().useLines { lines ->
            for (line in lines) {
                if (line.startsWith("#") || line.startsWith("timestamp")) continue
                val parts = line.split(",")
                if (parts.size < 5) continue
                val ts = parts[0].toLongOrNull() ?: continue
                val pidId = parts[2].trim()
                val value = parts[3].toDoubleOrNull() ?: continue
                val unit = parts[4].trim()
                val rawHex = parts.getOrElse(5) { "" }.trim()
                emit(Reading(pidId = pidId, value = value, unit = unit, rawHex = rawHex, timestampMs = ts))
            }
        }
    }
}
