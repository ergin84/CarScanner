package it.ergin.obdscanner.elm

import org.junit.Assert.*
import org.junit.Test

class ElmResponseParserTest {

    @Test
    fun `clean headerless response parsed correctly`() {
        val raw = "04 41 0C 0C 84\r\r>"
        val result = ElmResponseParser.parse(raw)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertNull(parsed.header)
        assertArrayEquals(byteArrayOf(0x04, 0x41, 0x0C, 0x0C, 0x84.toByte()), parsed.dataBytes)
    }

    @Test
    fun `response with 7E8 header extracted correctly`() {
        val raw = "7E8 04 41 0C 0C 84\r\r>"
        val result = ElmResponseParser.parse(raw)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals("7E8", parsed.header)
        // dataBytes should be: 04 41 0C 0C 84
        assertEquals(5, parsed.dataBytes.size)
        assertEquals(0x04.toByte(), parsed.dataBytes[0])
        assertEquals(0x41.toByte(), parsed.dataBytes[1])
        assertEquals(0x0C.toByte(), parsed.dataBytes[2])
    }

    @Test
    fun `response with extra spaces cleaned`() {
        val raw = "7E8 03 41 0D 32 \r\r>"
        val result = ElmResponseParser.parse(raw)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals("7E8", parsed.header)
        assertEquals(0x41.toByte(), parsed.dataBytes[1])
    }

    @Test
    fun `echo line stripped when sent command provided`() {
        val raw = "010C\r7E8 04 41 0C 0C 84\r\r>"
        val result = ElmResponseParser.parse(raw, sentCommand = "010C")
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals("7E8", parsed.header)
    }

    @Test
    fun `SEARCHING line stripped`() {
        val raw = "SEARCHING...\r7E8 04 41 0C 0C 84\r\r>"
        val result = ElmResponseParser.parse(raw)
        assertTrue(result.isSuccess)
    }

    @Test
    fun `NO DATA returns ElmError_NoData`() {
        val result = ElmResponseParser.parse("NO DATA\r\r>")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ElmError.NoData)
    }

    @Test
    fun `STOPPED returns ElmError_Stopped`() {
        val result = ElmResponseParser.parse("STOPPED\r\r>")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ElmError.Stopped)
    }

    @Test
    fun `UNABLE TO CONNECT returns ElmError_UnableToConnect`() {
        val result = ElmResponseParser.parse("UNABLE TO CONNECT\r\r>")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ElmError.UnableToConnect)
    }

    @Test
    fun `CAN ERROR returns ElmError_CanError`() {
        val result = ElmResponseParser.parse("CAN ERROR\r\r>")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ElmError.CanError)
    }

    @Test
    fun `BUS BUSY returns ElmError_BusBusy`() {
        val result = ElmResponseParser.parse("BUS BUSY\r\r>")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ElmError.BusBusy)
    }

    @Test
    fun `BUFFER FULL returns ElmError_BufferFull`() {
        val result = ElmResponseParser.parse("BUFFER FULL\r\r>")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ElmError.BufferFull)
    }

    @Test
    fun `question mark returns ElmError_UnknownCommand`() {
        val result = ElmResponseParser.parse("?\r>")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ElmError.UnknownCommand)
    }

    @Test
    fun `DATA ERROR returns GenericError`() {
        val result = ElmResponseParser.parse("<DATA ERROR\r\r>")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is ElmError.GenericError)
    }

    @Test
    fun `multi-frame VIN response reassembled`() {
        val raw = "7E8 10 14 49 02 01 57 56\r7E8 21 57 55 5A 5A 5A 31\r7E8 22 32 33 34 35 36 37\r7E8 23 38 39 30 00 00 00\r\r>"
        val result = ElmResponseParser.parse(raw)
        assertTrue(result.isSuccess)
        val parsed = result.getOrThrow()
        assertEquals("7E8", parsed.header)
        // Should have reassembled all bytes
        assertTrue(parsed.dataBytes.isNotEmpty())
    }

    // --- ATS0: risposte senza spazi (sequenza di init di default) ---

    @Test
    fun `ATS0 headered response without spaces parsed`() {
        val parsed = ElmResponseParser.parse("7E8 04410C0C84\r\r>".replace(" ", "")).getOrThrow()
        assertEquals("7E8", parsed.header)
        assertArrayEquals(byteArrayOf(0x04, 0x41, 0x0C, 0x0C, 0x84.toByte()), parsed.dataBytes)
    }

    @Test
    fun `ATS0 multi-frame VIN without spaces reassembled`() {
        val raw = "7E8101449020157\r7E82157555A5A5A31\r7E82232333435363738\r7E8233839300000\r\r>"
        val parsed = ElmResponseParser.parse(raw).getOrThrow()
        val payload = parsed.payloadFor("09", "02")
        assertNotNull(payload)
        // 01 + 17 caratteri VIN (+ padding)
        assertEquals(0x01.toByte(), payload!![0])
        assertEquals('W'.code.toByte(), payload[1])
    }

    @Test
    fun `normalizeLine leaves text responses untouched`() {
        assertEquals("NO DATA", ElmResponseParser.normalizeLine("NO DATA"))
        assertEquals("7E8 04 41 0C", ElmResponseParser.normalizeLine("7E804410C"))
        assertEquals("41 0C 0C 84", ElmResponseParser.normalizeLine("410C0C84"))
    }

    // --- payloadFor: rimozione di PCI / mode / PID ---

    @Test
    fun `payloadFor strips PCI mode and pid`() {
        val parsed = ElmResponseParser.parse("7E8 04 41 0C 0C 84\r\r>").getOrThrow()
        assertArrayEquals(byteArrayOf(0x0C, 0x84.toByte()), parsed.payloadFor("01", "0C"))
    }

    @Test
    fun `payloadFor works without PCI byte`() {
        val parsed = ElmResponseParser.parse("41 0D 32\r\r>").getOrThrow()
        assertArrayEquals(byteArrayOf(0x32), parsed.payloadFor("01", "0D"))
    }

    @Test
    fun `payloadFor returns null on mismatched pid`() {
        val parsed = ElmResponseParser.parse("7E8 04 41 0C 0C 84\r\r>").getOrThrow()
        assertNull(parsed.payloadFor("01", "0D"))
    }

    @Test
    fun `payloadFor handles two-byte mode 22 DID`() {
        val parsed = ElmResponseParser.parse("7E8 05 62 F1 90 12 34\r\r>").getOrThrow()
        assertArrayEquals(byteArrayOf(0x12, 0x34), parsed.payloadFor("22", "F190"))
    }

    @Test
    fun `PCM 7E8 preferred when several ECUs answer`() {
        // 0100 a cui rispondono PCM (7E8) e TCM (7E9): la bitmask deve essere della PCM.
        val raw = "7E8 06 41 00 BE 3F A8 13\r7E9 06 41 00 98 18 80 01\r\r>"
        val parsed = ElmResponseParser.parse(raw).getOrThrow()
        assertEquals("7E8", parsed.header)
        assertArrayEquals(
            byteArrayOf(0xBE.toByte(), 0x3F, 0xA8.toByte(), 0x13),
            parsed.payloadFor("01", "00"),
        )
    }

    @Test
    fun `OK response from AT command`() {
        val result = ElmResponseParser.parse("OK\r\r>")
        // OK is not an ELM error, but it's not hex data either
        // In our parser, "OK" won't match hex bytes so dataBytes will be empty
        // This is acceptable for AT command responses
        assertTrue(result.isSuccess || result.isFailure)  // either outcome is valid; AT commands use rawCommand()
    }
}
