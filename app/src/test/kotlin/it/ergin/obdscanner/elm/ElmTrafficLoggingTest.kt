package it.ergin.obdscanner.elm

import it.ergin.obdscanner.logging.RawTrafficLogger
import it.ergin.obdscanner.transport.FakeTransport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElmTrafficLoggingTest {

    private data class Exchange(val command: String, val response: String?, val status: String)

    @Test
    fun `every command including init reaches the listener with raw response`() = runTest {
        val seen = mutableListOf<Exchange>()
        val transport = FakeTransport(
            responses = mapOf(
                "ATZ" to "\r\rELM327 v2.1\r\r>",
                "ATDPN" to "A6\r\r>",
                "ATRV" to "14.6V\r\r>",
                "0100" to "7E8064100BE3FA813\r\r>",
                "010C" to "7E804410C0C84\r\r>",
            ),
            latencyMs = 0,
        )
        val session = ElmSession(transport) { cmd, resp, _, status -> seen += Exchange(cmd, resp, status) }

        session.initialize().getOrThrow()
        session.sendCommand("010C")
        session.sendCommand("0105") // FakeTransport → NO DATA

        val commands = seen.map { it.command }
        assertEquals(
            listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH1", "ATAT1", "ATSP0", "0100", "ATDPN", "ATRV", "010C", "0105"),
            commands,
        )
        assertEquals("ELM327 v2.1", seen.first { it.command == "ATZ" }.response)
        // La risposta è registrata così come arriva (senza spazi, senza prompt)
        assertEquals(Exchange("010C", "7E804410C0C84", "OK"), seen.first { it.command == "010C" })
        assertEquals("NO DATA", seen.first { it.command == "0105" }.status)
    }

    @Test
    fun `sendCommand is sent only once on success`() = runTest {
        var count = 0
        val transport = FakeTransport(responses = mapOf("010D" to "7E803410D32\r\r>"), latencyMs = 0)
        val session = ElmSession(transport) { cmd, _, _, _ -> if (cmd == "010D") count++ }
        session.sendCommand("010D")
        assertEquals(1, count)
    }

    @Test
    fun `csv escaping keeps multi-line responses on one line`() {
        val value = RawTrafficLogger.csv("7E8101449020157\r7E82157555A5A5A31\r\r")
        assertEquals("\"7E8101449020157 | 7E82157555A5A5A31\"", value)
        assertTrue(!value.contains('\r') && !value.contains('\n'))
        assertEquals("\"a \"\"b\"\"\"", RawTrafficLogger.csv("a \"b\""))
    }
}
