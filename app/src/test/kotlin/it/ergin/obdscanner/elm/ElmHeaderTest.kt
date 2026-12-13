package it.ergin.obdscanner.elm

import it.ergin.obdscanner.transport.FakeTransport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ElmHeaderTest {

    @Test
    fun `header is switched only when it changes and restored for OBD requests`() = runTest {
        val sent = mutableListOf<String>()
        val transport = FakeTransport(
            responses = mapOf(
                "22F40D" to "7E804620D4000\r\r>",
                "010C" to "7E804410C0C84\r\r>",
            ),
            latencyMs = 0,
        )
        val session = ElmSession(transport) { cmd, _, _, _ -> sent += cmd }

        session.sendCommand("22F40D", header = "7E0")
        session.sendCommand("22F40D", header = "7E0")
        session.sendCommand("010C")

        assertEquals(
            listOf("ATSH 7E0", "ATCRA 7E8", "22F40D", "22F40D", "ATSH 7DF", "ATAR", "010C"),
            sent,
        )
    }

    @Test
    fun `physical response header is request plus 8`() {
        assertEquals("7E8", ElmSession.responseHeaderFor("7E0"))
        assertEquals("768", ElmSession.responseHeaderFor("760"))
        assertEquals("72F", ElmSession.responseHeaderFor("727"))
        assertNull(ElmSession.responseHeaderFor("7FF"))
        assertNull(ElmSession.responseHeaderFor("18DB33F1"))
    }

    @Test
    fun `negative response code is extracted`() {
        val parsed = ElmResponseParser.parse("7E8037F2231\r\r>").getOrThrow()
        assertEquals(0x31, parsed.negativeResponseCode("22"))
        assertNull(parsed.negativeResponseCode("19"))
        assertNull(parsed.payloadFor("22", "F40D"))
    }
}
