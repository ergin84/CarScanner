package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmError
import it.ergin.obdscanner.elm.ElmResponseParser
import it.ergin.obdscanner.elm.ParsedResponse
import it.ergin.obdscanner.obd.pid.ManufacturerPidJson
import it.ergin.obdscanner.obd.pid.ManufacturerPids
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleDtcScannerTest {

    private fun parsed(raw: String): Result<ParsedResponse> = ElmResponseParser.parse("$raw\r\r>")

    @Test
    fun `UDS 19 02 records are decoded with failure type and status`() {
        // 59 02 FF | 01 23 0F 2F | 41 00 13 08 (11 byte: First Frame + Consecutive Frame)
        val result = ModuleDtcScanner.interpret(parsed("7E8100B5902FF01230F\r7E8212F4100130800"))
        val dtcs = (result as ModuleScanResult.Dtcs).dtcs
        assertEquals(listOf("P0123-0F", "C0100-13"), dtcs.map { it.fullCode })
        assertTrue(dtcs[0].testFailed && dtcs[0].pending && dtcs[0].confirmed)
        assertEquals("attivo, confermato, pendente", dtcs[0].statusLabel)
        assertFalse(dtcs[1].testFailed)
        assertEquals("confermato", dtcs[1].statusLabel)
    }

    @Test
    fun `no codes, negative response and silence`() {
        assertEquals(ModuleScanResult.Dtcs(emptyList()), ModuleDtcScanner.interpret(parsed("768035902FF")))
        assertEquals(
            ModuleScanResult.Negative(0x11, "serviceNotSupported"),
            ModuleDtcScanner.interpret(parsed("7E8037F1911")),
        )
        assertEquals(ModuleScanResult.NoResponse, ModuleDtcScanner.interpret(Result.failure(ElmError.NoData)))
    }

    @Test
    fun `scanner only ever sends the read-only request`() = runTest {
        val sent = mutableListOf<Pair<String, String>>()
        val scanner = ModuleDtcScanner { cmd, _, header ->
            sent += cmd to header
            Result.failure(ElmError.NoData)
        }
        val reports = scanner.scan(ModuleDtcScanner.FORD_CANDIDATES.take(3))
        assertEquals(3, reports.size)
        assertTrue(sent.all { it.first == "1902FF" })
        assertEquals(listOf("7E0", "7E1", "760"), sent.map { it.second })
    }

    @Test
    fun `user PIDs override asset placeholders by id`() {
        fun pid(id: String, did: String, verified: Boolean = false) = ManufacturerPidJson(
            id = id, name = id, mode = "22", did = did, header = "7E0", formula = "A", unit = "", verified = verified,
        )
        val merged = ManufacturerPids.merge(
            assets = listOf(pid("soot", "XXXX"), pid("oil", "XXXX")),
            user = listOf(pid("oil", "1234", verified = true), pid("new", "ABCD")),
        )
        assertEquals(listOf("soot", "oil", "new"), merged.map { it.id })
        assertEquals("1234", merged[1].did)
        assertTrue(merged[0].isPlaceholder)
        assertFalse(merged[1].isPlaceholder)
    }
}
