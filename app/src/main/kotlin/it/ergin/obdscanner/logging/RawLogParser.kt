package it.ergin.obdscanner.logging

/** Una riga del log grezzo scritto da [RawTrafficLogger]. */
data class RawLogEntry(
    val timestampMs: Long,
    val elapsedMs: Long,
    val command: String,
    val latencyMs: Long?,
    val status: String,
    val response: String,
) {
    val isEvent: Boolean get() = command == EVENT_COMMAND
    val isError: Boolean get() = !isEvent && status != STATUS_OK

    companion object {
        const val EVENT_COMMAND = "#EVENT"
        const val STATUS_OK = "OK"
    }
}

data class RawLogContent(
    /** Prima riga `# ...` con i metadati della sessione. */
    val header: String?,
    val entries: List<RawLogEntry>,
    val malformedLines: Int,
    /** true se il file superava [RawLogParser.MAX_ENTRIES] righe e non è stato letto tutto. */
    val truncated: Boolean,
)

/** Statistiche per comando: servono a capire quali segnali rispondono e quali cambiano. */
data class CommandSummary(
    val command: String,
    val count: Int,
    val okCount: Int,
    val errorCount: Int,
    val avgLatencyMs: Long?,
    /** Numero di risposte OK diverse tra loro: > 1 = il valore cambia nel tempo. */
    val distinctResponses: Int,
    val lastResponse: String,
    val lastStatus: String,
) {
    val changes: Boolean get() = distinctResponses > 1
}

object RawLogParser {

    const val MAX_ENTRIES = 300_000
    private const val COLUMN_HEADER = "timestamp_ms,"

    fun parse(lines: Sequence<String>): RawLogContent {
        var header: String? = null
        var malformed = 0
        var truncated = false
        val entries = ArrayList<RawLogEntry>()
        for (line in lines) {
            when {
                line.isBlank() -> Unit
                line.startsWith("#") && header == null && entries.isEmpty() -> header = line.removePrefix("#").trim()
                line.startsWith(COLUMN_HEADER) -> Unit
                else -> {
                    if (entries.size >= MAX_ENTRIES) {
                        truncated = true
                        break
                    }
                    parseLine(line)?.let(entries::add) ?: malformed++
                }
            }
        }
        return RawLogContent(header, entries, malformed, truncated)
    }

    /** `ts,elapsed,"cmd",latency,"status","response"` con campi tra virgolette (`""` = `"`). */
    fun parseLine(line: String): RawLogEntry? {
        val fields = splitCsv(line)
        if (fields.size != 6) return null
        return RawLogEntry(
            timestampMs = fields[0].toLongOrNull() ?: return null,
            elapsedMs = fields[1].toLongOrNull() ?: return null,
            command = fields[2],
            latencyMs = fields[3].toLongOrNull(),
            status = fields[4],
            response = fields[5],
        )
    }

    internal fun splitCsv(line: String): List<String> {
        val fields = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    current.append('"')
                    i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    fields.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        fields.add(current.toString())
        return fields
    }

    fun summarize(entries: List<RawLogEntry>): List<CommandSummary> =
        entries.filter { !it.isEvent }
            .groupBy { it.command }
            .map { (command, list) ->
                val ok = list.filter { !it.isError }
                val latencies = list.mapNotNull { it.latencyMs }
                CommandSummary(
                    command = command,
                    count = list.size,
                    okCount = ok.size,
                    errorCount = list.size - ok.size,
                    avgLatencyMs = if (latencies.isEmpty()) null else latencies.sum() / latencies.size,
                    distinctResponses = ok.map { it.response }.toSet().size,
                    lastResponse = list.last().response,
                    lastStatus = list.last().status,
                )
            }
            .sortedBy { it.command }
}
