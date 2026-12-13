package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmResponseParser
import it.ergin.obdscanner.obd.pid.Decoders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Risposte reali del Ford Mondeo Mk5 2.0 TDCi T7CE (ATS0 ATH1, protocollo A6),
 * dal log obd_raw_20261210_113529.csv: parser ELM + decoder, end to end.
 */
class RealResponsesTest {

    private fun payload(raw: String, pid: String): ByteArray =
        requireNotNull(ElmResponseParser.parse(raw).getOrThrow().payloadFor("01", pid))

    @Test
    fun `EGT 78 multi-frame, sensors 1-3`() {
        val p = payload("7E8100B417807086609\r7E8216F094700000000\r\r>", "78")
        val t = Decoders.decodeEgt78(p)
        assertEquals(175.0, t[0] ?: 0.0, 1e-9)
        assertEquals(201.5, t[1] ?: 0.0, 1e-9)
        assertEquals(197.5, t[2] ?: 0.0, 1e-9)
        assertNull(t[3])
    }

    @Test
    fun `DPF 7A multi-frame, negative delta at idle`() {
        val p = payload("7E81009417A03FFC400\r7E82100000000000000\r\r>", "7A")
        val d = Decoders.decodeDpf7A(p)
        assertEquals(-0.60, d?.deltaKpa ?: 0.0, 1e-9)
        assertEquals(0.0, d?.inletKpa ?: -1.0, 1e-9)
        assertNull(d?.outletKpa)
    }

    @Test
    fun `fuel rate 5E`() {
        // 0x0032 / 20 = 2,5 L/h
        assertEquals(2.5, Decoders.decodeFuelRate(payload("7E804415E0032\r\r>", "5E")) ?: 0.0, 1e-9)
    }
}
