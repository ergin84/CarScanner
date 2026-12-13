package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmSession

class DtcService(private val session: ElmSession) {

    suspend fun readStored(): List<Dtc> = readDtcs("03", DtcType.STORED)
    suspend fun readPending(): List<Dtc> = readDtcs("07", DtcType.PENDING)
    suspend fun readPermanent(): List<Dtc> = readDtcs("0A", DtcType.PERMANENT)

    /** Modo 04: unica scrittura ammessa, da chiamare solo dopo conferma esplicita dell'utente. */
    suspend fun clearAll(): Result<Unit> {
        return session.sendCommand("04", timeoutMs = 5000).map { }
    }

    suspend fun readFreezeFrame(dtcCode: String): Map<String, Double> {
        // TODO(milestone 5): modo 02, interrogare i PID del freeze frame 00 uno per uno.
        return emptyMap()
    }

    private suspend fun readDtcs(modeCmd: String, type: DtcType): List<Dtc> {
        val result = session.sendCommand(modeCmd, timeoutMs = 3000).getOrNull() ?: return emptyList()
        // Risposta positiva al modo 03/07/0A = 43/47/4A; il "PID" è vuoto.
        val payload = result.payloadFor(modeCmd, "") ?: return emptyList()
        return parseDtcPayload(payload).map { Dtc(code = it, type = type) }
    }

    companion object {
        /**
         * Payload dopo il byte 4X. Su CAN (ISO 15765-4) il primo byte è il numero di DTC,
         * seguito da coppie di 2 byte. Le coppie 00 00 sono riempimento.
         */
        fun parseDtcPayload(payload: ByteArray): List<String> {
            if (payload.isEmpty()) return emptyList()
            val count = payload[0].toInt() and 0xFF
            val codes = mutableListOf<String>()
            var idx = 1
            while (idx + 1 < payload.size && codes.size < count) {
                val hi = payload[idx].toInt() and 0xFF
                val lo = payload[idx + 1].toInt() and 0xFF
                idx += 2
                if (hi == 0 && lo == 0) continue
                codes.add(decodeDtcBytes(hi, lo))
            }
            return codes
        }

        fun decodeDtcBytes(hi: Int, lo: Int): String {
            val prefix = when ((hi shr 6) and 0x03) {
                0 -> 'P'
                1 -> 'C'
                2 -> 'B'
                3 -> 'U'
                else -> 'P'
            }
            val digit1 = (hi shr 4) and 0x03
            val digit2 = hi and 0x0F
            val digit3 = (lo shr 4) and 0x0F
            val digit4 = lo and 0x0F
            return "%c%d%X%X%X".format(prefix, digit1, digit2, digit3, digit4)
        }
    }
}
