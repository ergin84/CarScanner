package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmSession

class PidDiscovery(private val session: ElmSession) {

    /**
     * Queries the ECU for supported PIDs in mode 01.
     * Sends 0100, 0120, 0140, 0160, 0180, 01A0, 01C0.
     * Stops when the continuation bit (LSB of 4th data byte) is 0.
     * Returns a set of supported PID hex strings (e.g. "0C", "0D").
     */
    suspend fun discoverMode01(): Set<String> {
        val supported = mutableSetOf<String>()
        val queryPids = listOf(0x00, 0x20, 0x40, 0x60, 0x80, 0xA0, 0xC0)

        for (queryPid in queryPids) {
            val pidHex = "%02X".format(queryPid)
            val result = session.sendCommand("01$pidHex", timeoutMs = 2000)
            val response = result.getOrNull() ?: break

            // Risposta: [PCI] 41 XX BB BB BB BB → payload = 4 byte di bitmask
            val bytes = response.payloadFor("01", pidHex) ?: break
            if (bytes.size < 4) break

            val bitmask = (0 until 4).map { bytes[it].toInt().and(0xFF) }

            for (byteIdx in 0 until 4) {
                for (bit in 7 downTo 0) {
                    if (bitmask[byteIdx] and (1 shl bit) != 0) {
                        val pid = queryPid + (byteIdx * 8) + (8 - bit)
                        if (pid % 32 != 0) {  // skip the support PIDs themselves
                            supported.add("%02X".format(pid))
                        }
                    }
                }
            }

            // LSB of last bitmask byte: if 0, no further support PIDs exist
            val hasContinuation = bitmask[3] and 0x01 != 0
            if (!hasContinuation) break
        }

        return supported
    }
}
