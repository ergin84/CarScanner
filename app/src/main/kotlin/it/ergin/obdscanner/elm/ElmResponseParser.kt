package it.ergin.obdscanner.elm

data class ParsedResponse(
    val header: String?,
    val dataBytes: ByteArray,
    val rawLine: String,
) {
    /**
     * Byte di dati dopo la risposta positiva al servizio richiesto: cerca la sequenza
     * (mode + 0x40, byte del PID/DID) e restituisce ciò che segue.
     * Funziona con e senza byte PCI (`7E8 04 41 0C 0C 84` → `[0C, 84]`).
     * @return null se la risposta non corrisponde alla richiesta.
     */
    fun payloadFor(mode: String, pid: String): ByteArray? {
        val modeByte = mode.toIntOrNull(16) ?: return null
        if (pid.length % 2 != 0) return null
        val pidBytes = pid.chunked(2).map { it.toIntOrNull(16) ?: return null }
        val prefix = listOf(modeByte + 0x40) + pidBytes
        val data = dataBytes.map { it.toInt() and 0xFF }
        for (i in 0..data.size - prefix.size) {
            if (data.subList(i, i + prefix.size) == prefix) {
                return dataBytes.copyOfRange(i + prefix.size, dataBytes.size)
            }
        }
        return null
    }

    /**
     * Codice NRC di una risposta negativa `7F <servizio> <NRC>` (es. `7F 22 31` =
     * requestOutOfRange), null se la risposta non è negativa per quel servizio.
     */
    fun negativeResponseCode(mode: String): Int? {
        val modeByte = mode.toIntOrNull(16) ?: return null
        val data = dataBytes.map { it.toInt() and 0xFF }
        for (i in 0 until data.size - 2) {
            if (data[i] == 0x7F && data[i + 1] == modeByte) return data[i + 2]
        }
        return null
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParsedResponse) return false
        return header == other.header && dataBytes.contentEquals(other.dataBytes) && rawLine == other.rawLine
    }

    override fun hashCode(): Int {
        var result = header?.hashCode() ?: 0
        result = 31 * result + dataBytes.contentHashCode()
        result = 31 * result + rawLine.hashCode()
        return result
    }
}

object ElmResponseParser {

    private val HEX_BYTE = Regex("[0-9A-Fa-f]{2}")
    private val HEX_ONLY = Regex("[0-9A-Fa-f]+")

    /** Header della PCM: se rispondono più centraline (es. 7E8 + 7E9) si preferisce questa. */
    private const val PREFERRED_HEADER = "7E8"

    /**
     * Riporta una riga esadecimale alla forma con spazi, così il resto del parser funziona
     * sia con `ATS1` sia con `ATS0`: `7E8064100BE3FA813` → `7E8 06 41 00 BE 3F A8 13`.
     * Lunghezza dispari = header CAN 11 bit (3 cifre) in testa.
     * TODO(verify): header CAN 29 bit (8 cifre, lunghezza pari) senza spazi non è distinguibile.
     */
    internal fun normalizeLine(line: String): String {
        val compact = line.replace(" ", "")
        if (compact.isEmpty() || !compact.matches(HEX_ONLY)) return line
        return if (compact.length % 2 == 1 && compact.length >= 3) {
            (listOf(compact.substring(0, 3)) + compact.substring(3).chunked(2)).joinToString(" ")
        } else {
            compact.chunked(2).joinToString(" ")
        }
    }

    /**
     * Parse the raw string received from the ELM327.
     * Returns Result.failure(ElmError) if the response is an error,
     * otherwise Result.success(ParsedResponse).
     *
     * Handles:
     * - Echo removal (line matching the sent command)
     * - \r and space stripping
     * - SEARCHING... / BUS INIT... lines
     * - 7E8 / 7EF header extraction when ATH1 is active
     * - ISO-TP multi-frame reassembly (1x first frame, 2x consecutive frames)
     */
    fun parse(raw: String, sentCommand: String? = null): Result<ParsedResponse> {
        val cleaned = raw
            .replace("\r", "\n")
            .replace(">", "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { it != "SEARCHING..." && it != "BUS INIT..." }
            .filter { sentCommand == null || it.replace(" ", "").uppercase() != sentCommand.replace(" ", "").uppercase().trim() }
            .map { normalizeLine(it) }

        if (cleaned.isEmpty()) {
            return Result.failure(ElmError.NoData)
        }

        val singleLine = cleaned.joinToString(" ")
        ElmError.parse(singleLine)?.let { return Result.failure(it) }

        // Try multi-frame reassembly if we see 1x and 2x prefixes
        val multiFrameResult = tryReassembleMultiFrame(cleaned)
        if (multiFrameResult != null) {
            return Result.success(multiFrameResult)
        }

        // Single-frame or headerless response
        val line = cleaned.firstOrNull { it.uppercase().startsWith("$PREFERRED_HEADER ") } ?: cleaned.last()
        return parseSingleOrHeadered(line, singleLine)
    }

    private fun tryReassembleMultiFrame(lines: List<String>): ParsedResponse? {
        // Each line may be: "7E8 1N LL DD DD..." or just "1N LL DD..."
        // First frame starts with 1x, consecutive with 2x
        val withHeaders = lines.any { l ->
            val parts = l.split(" ")
            parts.size >= 2 && parts[0].matches(Regex("[0-9A-Fa-f]{3}")) && parts[1].startsWith("1")
        }
        val withoutHeaders = lines.any { l ->
            val parts = l.split(" ")
            parts[0].startsWith("1")
        }

        if (!withHeaders && !withoutHeaders) return null

        val header: String?
        val frameLines: List<String>

        if (withHeaders) {
            header = lines.firstOrNull { l ->
                val p = l.split(" ")
                p.size >= 2 && p[0].matches(Regex("[0-9A-Fa-f]{3}")) && p[1].startsWith("1")
            }?.split(" ")?.get(0)
            frameLines = lines.map { l ->
                val p = l.split(" ")
                if (p[0].matches(Regex("[0-9A-Fa-f]{3}"))) p.drop(1).joinToString(" ") else l
            }
        } else {
            header = null
            frameLines = lines
        }

        val firstFrame = frameLines.firstOrNull { it.startsWith("1") } ?: return null
        val firstTokens = firstFrame.split(" ").filter { it.isNotEmpty() }
        if (firstTokens.isEmpty()) return null

        val lengthNibble = firstTokens[0].substring(1)
        val totalLength = try {
            if (firstTokens.size > 1) {
                // "1N LL" where NN is 12-bit total length
                val nibble = firstTokens[0][1].digitToInt(16)
                val lo = firstTokens[1].toInt(16)
                (nibble shl 8) or lo
            } else 0
        } catch (_: Exception) { 0 }

        // Collect data bytes: first frame drops first 2 tokens (1N LL), consecutive frames drop token 2x
        val allBytes = mutableListOf<Byte>()
        for (frame in frameLines) {
            val tokens = frame.split(" ").filter { it.isNotEmpty() }
            if (tokens.isEmpty()) continue
            val prefix = tokens[0]
            val dataTokens = when {
                prefix.startsWith("1") -> tokens.drop(2)
                prefix.startsWith("2") -> tokens.drop(1)
                else -> tokens
            }
            for (tok in dataTokens) {
                if (tok.matches(Regex("[0-9A-Fa-f]{2}"))) {
                    allBytes.add(tok.toInt(16).toByte())
                }
            }
        }

        if (allBytes.isEmpty()) return null

        return ParsedResponse(
            header = header,
            dataBytes = allBytes.toByteArray(),
            rawLine = frameLines.joinToString(" ")
        )
    }

    private fun parseSingleOrHeadered(line: String, rawLine: String): Result<ParsedResponse> {
        val tokens = line.split(" ").filter { it.matches(HEX_BYTE) }

        if (tokens.isEmpty()) {
            return Result.failure(ElmError.GenericError(rawLine))
        }

        // Check for 3-nibble header (e.g. "7E8")
        val firstToken = line.split(" ").firstOrNull()?.uppercase() ?: ""
        return if (firstToken.matches(Regex("[0-9A-Fa-f]{3}"))) {
            val header = firstToken
            val dataBytes = tokens.drop(0).joinToString("").let { hex ->
                // tokens already hex-filtered; re-collect after header token
                val afterHeader = line.split(" ").drop(1).filter { it.matches(HEX_BYTE) }
                afterHeader.map { it.toInt(16).toByte() }.toByteArray()
            }
            Result.success(ParsedResponse(header = header, dataBytes = dataBytes, rawLine = rawLine))
        } else {
            val dataBytes = tokens.map { it.toInt(16).toByte() }.toByteArray()
            Result.success(ParsedResponse(header = null, dataBytes = dataBytes, rawLine = rawLine))
        }
    }
}
