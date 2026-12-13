package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmResponseParser
import it.ergin.obdscanner.obd.pid.PidPriority
import it.ergin.obdscanner.obd.pid.StandardPids
import it.ergin.obdscanner.polling.groupByRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PID J1979 aggiunti dopo la guida del 2026-12-10: risposte reali del Mondeo T7CE
 * (log obd_raw_20261210_113529.csv) → parser ELM → decoder della definizione.
 */
class ExtendedPidsTest {

    private fun value(id: String, raw: String): Double? {
        val def = requireNotNull(StandardPids.byId[id]) { "PID $id non definito" }
        val payload = requireNotNull(ElmResponseParser.parse("$raw\r\r>").getOrThrow().payloadFor(def.mode, def.pid))
        return requireNotNull(def.decoder).invoke(payload)
    }

    private fun assertValue(expected: Double, id: String, raw: String, delta: Double = 1e-6) {
        assertEquals(id, expected, value(id, raw) ?: Double.NaN, delta)
    }

    @Test
    fun `single byte and word PIDs`() {
        assertValue(2.0, "01_13", "7E803411303")
        assertValue(100.0, "01_3C", "7E804413C0578")
        assertValue(100.0, "01_3E", "7E804413E0578")
        assertValue(100.0, "01_45", "7E8034145FF")
        assertValue(100.0, "01_4C", "7E803414CFF")
        assertValue(0.0, "01_4D", "7E804414D0000")
        assertValue(-4.90625, "01_5D", "7E804415D668C")
        assertValue(9.0, "01_8E", "7E803418E86")
    }

    @Test
    fun `enum PIDs show their Italian label`() {
        val standard = requireNotNull(StandardPids.byId["01_1C"])
        assertEquals("EOBD (Europa)", standard.format(value("01_1C", "7E803411C06") ?: -1.0))
        val fuel = requireNotNull(StandardPids.byId["01_51"])
        assertEquals("Diesel", fuel.format(value("01_51", "7E803415104") ?: -1.0))
        // Valore senza etichetta: numero
        assertEquals("99", fuel.format(99.0).substringBefore(','))
    }

    @Test
    fun `O2 sensor 24 lambda and voltage`() {
        assertValue(65535 * 2.0 / 65536, "01_24_lambda", "7E8064124FFFF0000")
        assertValue(0.0, "01_24_volt", "7E8064124FFFF0000")
    }

    @Test
    fun `torque 64 matches Car Scanner`() {
        val raw = "7E8074164B6E0C0D6E0"
        assertValue(57.0, "01_64_idle", raw)
        assertValue(99.0, "01_64_p1", raw)
        assertValue(67.0, "01_64_p2", raw)
        assertValue(89.0, "01_64_p3", raw)
        assertValue(99.0, "01_64_p4", raw)
    }

    @Test
    fun `MAF 66, coolant 67, intake 68, charge air 77, MAP 87`() {
        assertValue(7.40625, "01_66", "7E80741660100ED0000")
        assertValue(56.0, "01_67", "7E8054167016000")
        assertValue(33.0, "01_68", "7E81009416801490000\r7E82100000000000000")
        assertValue(19.0, "01_77", "7E8074177013B000000")
        assertValue(101.09375, "01_87", "7E8074187010CA30000")
    }

    @Test
    fun `EGR 69 while driving`() {
        val raw = "7E810094169075F5E7F\r7E82100000000000000"
        assertValue(95 * 100.0 / 255, "01_69_cmd", raw)
        assertValue(94 * 100.0 / 255, "01_69_act", raw)
        assertValue(-0.78125, "01_69_err", raw)
    }

    @Test
    fun `intake flow 6A`() {
        assertValue(100.0, "01_6A_cmd", "7E807416A03FFFF0000")
        assertValue(100.0, "01_6A_pos", "7E807416A03FFFF0000")
    }

    @Test
    fun `rail pressure 6D commanded vs actual`() {
        val raw = "7E8100D416D070A980A\r7E8211E580000000000"
        assertValue(27.12, "01_6D_cmd", raw)
        assertValue(25.90, "01_6D_act", raw)
        assertValue(48.0, "01_6D_temp", raw)
    }

    @Test
    fun `boost 70 and VGT 71`() {
        val boost = "7E8100C4170070DB90C\r7E821A3000000000100"
        assertValue(109.78125, "01_70_cmd", boost)
        assertValue(101.09375, "01_70_act", boost)
        val vgt = "7E8100841711FF5F502\r7E82100010000000000"
        assertValue(245 * 100.0 / 255, "01_71_cmd", vgt)
        assertValue(245 * 100.0 / 255, "01_71_act", vgt)
    }

    @Test
    fun `engine run time 7F three frames`() {
        val raw = "7E8100F417F0300EF67\r7E8214C002BF3800000\r7E82200000000000000"
        assertValue(15_689_548 / 3600.0, "01_7F_total", raw)
        assertValue(2_880_384 / 3600.0, "01_7F_idle", raw)
    }

    @Test
    fun `EGT 78 other sensors and DPF 7A pressures`() {
        val egt = "7E8100B417807086609\r7E8216F094700000000"
        assertValue(201.5, "01_78_s2", egt)
        assertValue(197.5, "01_78_s3", egt)
        assertNull(value("01_78_s4", egt))
        val dpf = "7E81009417A03FFC400\r7E82100000000000000"
        assertValue(0.0, "01_7A_in", dpf)
        assertNull(value("01_7A_out", dpf))
    }

    @Test
    fun `definitions sharing a PID are polled with one request`() {
        val groups = groupByRequest(StandardPids.ALL)
        val g64 = groups.single { it.pid == "64" }
        assertEquals(5, g64.definitions.size)
        assertTrue(groups.size < StandardPids.ALL.size)
        // Una sola richiesta per chiave
        assertEquals(groups.size, groups.map { it.key }.toSet().size)
        // La frequenza è quella della definizione più veloce del gruppo
        val g78 = groups.single { it.pid == "78" }
        assertEquals(PidPriority.MEDIUM, g78.priority)
    }

    @Test
    fun `ids are unique`() {
        val ids = StandardPids.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
