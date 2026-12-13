package it.ergin.obdscanner.ui.tools

import it.ergin.obdscanner.ui.tools.CommandPolicy.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandPolicyTest {

    private fun blocked(cmd: String) = CommandPolicy.evaluate(cmd) is Decision.Blocked

    @Test
    fun `read-only requests pass, normalized`() {
        assertEquals(Decision.Request("010C"), CommandPolicy.evaluate(" 01 0c "))
        assertEquals(Decision.Request("22F40D"), CommandPolicy.evaluate("22f40d"))
        assertEquals(Decision.Request("1902FF"), CommandPolicy.evaluate("1902FF"))
        assertEquals(Decision.Request("0902"), CommandPolicy.evaluate("0902"))
        assertEquals(Decision.Request("03"), CommandPolicy.evaluate("03"))
    }

    @Test
    fun `write, routine, session and reset services are blocked`() {
        listOf(
            "04", "14FFFFFF", "2EF190AA", "2F123403", "3101FF00", "3B90", "1002", "1003", "2701",
            "1101", "2803", "8502", "3400", "3600", "3700", "3D", "08", "23",
        ).forEach { assertTrue("$it dovrebbe essere bloccato", blocked(it)) }
    }

    @Test
    fun `only informative AT commands pass`() {
        assertEquals(Decision.At("ATRV"), CommandPolicy.evaluate("at rv"))
        assertEquals(Decision.At("ATI"), CommandPolicy.evaluate("ATI"))
        listOf("ATZ", "ATWS", "ATSP0", "ATSH7E0", "ATPP0CSV", "ATD").forEach {
            assertTrue("$it dovrebbe essere bloccato", blocked(it))
        }
    }

    @Test
    fun `malformed input and non-read UDS 19 subfunctions are blocked`() {
        assertTrue(blocked("010"))
        assertTrue(blocked("01XZ"))
        assertTrue(blocked(""))
        assertTrue(blocked("1955"))
    }

    @Test
    fun `header validation`() {
        assertEquals("7E0", CommandPolicy.normalizeHeader(" 7e0 "))
        assertNull(CommandPolicy.normalizeHeader("800"))
        assertNull(CommandPolicy.normalizeHeader("7E"))
        assertNull(CommandPolicy.normalizeHeader("XYZ"))
    }
}
