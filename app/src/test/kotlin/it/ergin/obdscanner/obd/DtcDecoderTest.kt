package it.ergin.obdscanner.obd

import it.ergin.obdscanner.obd.DtcService.Companion.decodeDtcBytes
import org.junit.Assert.assertEquals
import org.junit.Test

class DtcDecoderTest {

    @Test
    fun `P0263 decoded correctly`() {
        // 0x0263: bits 15-14 = 00 → P, digit1=0, digit2=2, digit3=6, digit4=3
        assertEquals("P0263", decodeDtcBytes(0x02, 0x63))
    }

    @Test
    fun `P0001 decoded correctly`() {
        assertEquals("P0001", decodeDtcBytes(0x00, 0x01))
    }

    @Test
    fun `P0300 misfire decoded`() {
        assertEquals("P0300", decodeDtcBytes(0x03, 0x00))
    }

    @Test
    fun `C1234 chassis code`() {
        // bits 15-14 = 01 → C
        assertEquals("C1234", decodeDtcBytes(0x52, 0x34))
    }

    @Test
    fun `B1000 body code`() {
        // bits 15-14 = 10 → B
        assertEquals("B1000", decodeDtcBytes(0x90.toByte().toInt(), 0x00))
    }

    @Test
    fun `U0100 network code`() {
        // 0xC100: bits 15-14 = 11 → U, bits 13-12 = 00 → 0, poi 1, 0, 0
        assertEquals("U0100", decodeDtcBytes(0xC1, 0x00))
        // 0xC000 invece è U0000
        assertEquals("U0000", decodeDtcBytes(0xC0, 0x00))
    }

    @Test
    fun `P2002 DPF code`() {
        // 0x2002: 0x20 = 0010 0000 → bits 15-14=00=P, digit1=2, digit2=0, digit3=0, digit4=2
        assertEquals("P2002", decodeDtcBytes(0x20, 0x02))
    }

    @Test
    fun `P242A DPF temperature code`() {
        // 0x242A: bits 15-14=00=P, digit1=2, digit2=4, digit3=2, digit4=A
        assertEquals("P242A", decodeDtcBytes(0x24, 0x2A))
    }

    @Test
    fun `all zero bytes returns P0000`() {
        assertEquals("P0000", decodeDtcBytes(0x00, 0x00))
    }

    @Test
    fun `manufacturer specific P1234`() {
        // 0x1234: bits 15-14=00=P, digit1=1 (manufacturer), digit2=2, digit3=3, digit4=4
        assertEquals("P1234", decodeDtcBytes(0x12, 0x34))
    }
}
