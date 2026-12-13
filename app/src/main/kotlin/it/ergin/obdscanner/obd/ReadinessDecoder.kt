package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmSession

class ReadinessDecoder(private val session: ElmSession) {

    suspend fun readSinceCleared(): ReadinessStatus? {
        val result = session.sendCommand("0101", timeoutMs = 2000).getOrNull() ?: return null
        return result.payloadFor("01", "01")?.let(::parse0101)
    }

    suspend fun readThisDrive(): ReadinessStatus? {
        val result = session.sendCommand("0141", timeoutMs = 2000).getOrNull() ?: return null
        return result.payloadFor("01", "41")?.let(::parse0101)
    }

    /** @param bytes payload A B C D (già senza PCI / 41 01). */
    private fun parse0101(bytes: ByteArray): ReadinessStatus? {
        val start = 0
        if (bytes.size < start + 4) return null
        // TODO(verify): con bit B3 = 1 (accensione per compressione, diesel) i bit di C/D
        // hanno un altro significato (NMHC, NOx/SCR, boost, EGT, PM filter, EGR/VVT): milestone 5.

        val a = bytes[start].toInt().and(0xFF)
        val b = bytes[start + 1].toInt().and(0xFF)
        val c = bytes[start + 2].toInt().and(0xFF)
        val d = bytes[start + 3].toInt().and(0xFF)

        val milOn = a and 0x80 != 0
        val dtcCount = a and 0x7F

        val monitors = mutableMapOf<String, MonitorResult>()

        // Byte B: continuous monitors (always supported)
        fun addContinuous(name: String, readyBit: Int, suppBit: Int = -1) {
            val complete = b and (1 shl readyBit) == 0
            monitors[name] = MonitorResult(supported = true, complete = complete)
        }
        addContinuous("Misfires", 0)
        addContinuous("Carburante", 1)
        addContinuous("Componenti", 2)

        // Bytes C/D: non-continuous monitors
        fun addNonContinuous(name: String, bit: Int) {
            val supported = c and (1 shl bit) != 0
            val complete = d and (1 shl bit) == 0
            monitors[name] = MonitorResult(supported = supported, complete = complete)
        }
        addNonContinuous("Catalyst", 0)
        addNonContinuous("HeatedCatalyst", 1)
        addNonContinuous("EvapSystem", 2)
        addNonContinuous("SecAirSys", 3)
        addNonContinuous("ACRefrigerant", 4)
        addNonContinuous("OxygenSensor", 5)
        addNonContinuous("OxygenSensorHeater", 6)
        addNonContinuous("EGR", 7)

        return ReadinessStatus(milOn = milOn, dtcCount = dtcCount, monitors = monitors)
    }
}
