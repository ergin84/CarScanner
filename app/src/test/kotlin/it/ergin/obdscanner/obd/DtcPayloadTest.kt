package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmResponseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Risposte modo 03 su CAN: 43 + numero DTC + coppie di byte. */
class DtcPayloadTest {

    private fun codesFrom(raw: String, mode: String = "03"): List<String> {
        val parsed = ElmResponseParser.parse(raw).getOrThrow()
        val payload = parsed.payloadFor(mode, "") ?: return emptyList()
        return DtcService.parseDtcPayload(payload)
    }

    @Test
    fun `no DTC stored`() {
        assertTrue(codesFrom("7E80243 00\r\r>".replace(" ", "")).isEmpty())
    }

    @Test
    fun `single DTC with ATS0 single frame`() {
        // 7E8 04 43 01 24 2F → P242F
        assertEquals(listOf("P242F"), codesFrom("7E80443012 42F\r\r>".replace(" ", "")))
    }

    @Test
    fun `two DTC with spaces`() {
        // 7E8 06 43 02 24 63 04 01 → P2463 P0401
        assertEquals(listOf("P2463", "P0401"), codesFrom("7E8 06 43 02 24 63 04 01\r\r>"))
    }

    @Test
    fun `multi-frame with three DTC and padding`() {
        // 10 08 43 03 24 63 04 01 | 21 C1 00 00 00 00 00 00
        val raw = "7E8 10 08 43 03 24 63 04\r7E8 21 01 C1 00 00 00 00 00\r\r>"
        assertEquals(listOf("P2463", "P0401", "U0100"), codesFrom(raw))
    }

    @Test
    fun `pending mode 07 uses 47 response`() {
        assertEquals(listOf("P0087"), codesFrom("7E8 04 47 01 00 87\r\r>", mode = "07"))
    }

    @Test
    fun `manufacturer specific codes detected`() {
        assertTrue(DtcDescriptions.isManufacturerSpecific("P1234"))
        assertTrue(!DtcDescriptions.isManufacturerSpecific("P0401"))
        assertEquals(
            DtcDescriptions.MANUFACTURER_UNKNOWN,
            DtcDescriptions(emptyMap()).describe("P1234"),
        )
    }
}
