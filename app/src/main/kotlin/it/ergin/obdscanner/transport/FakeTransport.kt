package it.ergin.obdscanner.transport

import kotlinx.coroutines.delay

/**
 * Scriptable fake transport for use in tests and the emulator.
 * Responses map is keyed by normalized (uppercase, trimmed) command string.
 */
class FakeTransport(
    private val responses: Map<String, String> = dieselProfile(),
    private val latencyMs: Long = 50,
) : ObdTransport {

    private var connected = false
    private var pendingResponse: String = ""

    override val isConnected: Boolean get() = connected

    override suspend fun connect() {
        delay(latencyMs)
        connected = true
    }

    override suspend fun write(cmd: String) {
        val key = cmd.trim().uppercase()
        pendingResponse = responses[key] ?: when {
            key.startsWith("AT") -> "OK\r\r>"
            else -> "NO DATA\r\r>"
        }
    }

    override suspend fun readUntilPrompt(timeoutMs: Long): String {
        delay(latencyMs)
        val r = pendingResponse
        pendingResponse = ""
        return if (r.endsWith(">")) r else "$r\r>"
    }

    override suspend fun close() {
        connected = false
    }

    companion object {
        fun dieselProfile(): Map<String, String> = mapOf(
            "ATZ" to "ELM327 v2.1\r\r>",
            "ATE0" to "OK\r\r>",
            "ATL0" to "OK\r\r>",
            "ATS0" to "OK\r\r>",
            "ATH1" to "OK\r\r>",
            "ATAT1" to "OK\r\r>",
            "ATSP0" to "OK\r\r>",
            "ATDPN" to "6\r\r>",
            "ATRV" to "12.4V\r\r>",
            // PID support bitmasks — simulates a typical diesel ECU
            "0100" to "7E8 06 41 00 BE 3E B8 11\r\r>",
            "0120" to "7E8 06 41 20 80 01 A0 01\r\r>",
            "0140" to "7E8 06 41 40 46 C0 00 00\r\r>",
            "0160" to "7E8 06 41 60 C4 00 00 01\r\r>",
            "0180" to "7E8 06 41 80 00 00 00 00\r\r>",
            "01A0" to "7E8 06 41 A0 F8 00 00 00\r\r>",
            "01C0" to "NO DATA\r\r>",
            // Live data
            "010C" to "7E8 04 41 0C 0C 84\r\r>",  // 801 rpm
            "010D" to "7E8 03 41 0D 32\r\r>",      // 50 km/h
            "0104" to "7E8 03 41 04 7F\r\r>",      // ~50% load
            "0105" to "7E8 03 41 05 69\r\r>",      // 65 °C coolant
            "010F" to "7E8 03 41 0F 46\r\r>",      // 30 °C IAT
            "0110" to "7E8 04 41 10 02 EE\r\r>",   // 7.5 g/s MAF
            "010B" to "7E8 03 41 0B 65\r\r>",      // 101 kPa MAP
            "0123" to "7E8 04 41 23 0A F0\r\r>",   // ~28000 kPa rail
            "012C" to "7E8 03 41 2C 32\r\r>",      // ~20% EGR commanded
            "012F" to "7E8 03 41 2F 80\r\r>",      // ~50% fuel
            "0133" to "7E8 03 41 33 65\r\r>",      // 101 kPa baro
            "0142" to "7E8 04 41 42 30 94\r\r>",   // 12.436 V
            "0146" to "7E8 03 41 46 32\r\r>",      // 10 °C ambient
            "015C" to "7E8 03 41 5C 72\r\r>",      // 74 °C oil temp
            "015E" to "7E8 04 41 5E 00 FA\r\r>",   // 1.25 L/h fuel rate
            "0162" to "7E8 03 41 62 7D\r\r>",      // 0% effective torque
            "0163" to "7E8 04 41 63 01 68\r\r>",   // 360 Nm reference
            // VIN (mode 09 PID 02) — multi-frame
            "0902" to "7E8 10 14 49 02 01 57 56\r7E8 21 57 55 5A 5A 5A 31\r7E8 22 32 33 34 35 36 37\r7E8 23 38 39 30 00 00 00\r\r>",
            // DTC modes
            "03" to "7E8 02 43 00\r\r>",
            "07" to "7E8 02 47 00\r\r>",
            "0A" to "7E8 02 4A 00\r\r>",
            "0101" to "7E8 06 41 01 00 00 00 00\r\r>",
            "0141" to "7E8 06 41 41 00 00 00 00\r\r>",
            // DPF regen active simulation (8B)
            "018B" to "7E8 06 41 8B 01 00 05 DC\r\r>",
            // DPF temperature (7C)
            "017C" to "7E8 09 41 7C 03 0C 2E 0C 60 00\r\r>",
            // DPF pressure delta (7A)
            "017A" to "7E8 07 41 7A 03 00 10 00 00\r\r>",
            // EGT (78)
            "0178" to "7E8 09 41 78 01 0C 2E 00 00 00\r\r>",
        )
    }
}
