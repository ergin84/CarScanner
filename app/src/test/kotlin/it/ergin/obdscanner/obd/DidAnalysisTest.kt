package it.ergin.obdscanner.obd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DidAnalysisTest {

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test
    fun `every proposed formula evaluates to the shown value`() {
        // Le formule proposte vengono salvate nel JSON: devono dare lo stesso valore con FormulaEvaluator.
        val random = Random(42)
        repeat(50) {
            val payload = ByteArray(random.nextInt(1, 9)) { random.nextInt(256).toByte() }
            DidAnalysis.interpretations(payload).forEach { interpretation ->
                val evaluated = FormulaEvaluator.evaluate(interpretation.formula, payload)
                assertNotNull(interpretation.formula, evaluated)
                assertEquals(interpretation.formula, interpretation.value, evaluated ?: Double.NaN, 1e-6)
            }
        }
    }

    @Test
    fun `finds a value like Car Scanner shows it`() {
        // 0x0CE4 = 3300 → 33,00 (es. fuliggine %) con /100
        val matches = DidAnalysis.matches(bytes(0x0C, 0xE4), 33.0, relativeTolerance = 0.001)
        assertTrue(matches.any { it.formula == "((A*256)+B)/100" })
        // 8613 km in un payload più lungo, a partire dal byte B
        // (anche 00 21 A5 a 24 bit vale 8613: l'utente sceglie, qui basta che la proposta ci sia)
        val km = DidAnalysis.matches(bytes(0x00, 0x21, 0xA5, 0x7F), 8613.0, relativeTolerance = 0.0)
        assertTrue(km.any { it.formula == "((B*256)+C)" })
    }

    @Test
    fun `negative temperatures and signed values`() {
        val m = DidAnalysis.matches(bytes(0xFF, 0x9C), -1.0, relativeTolerance = 0.0)
        assertTrue(m.any { it.formula == "signed16(A,B)/100" })
        assertTrue(DidAnalysis.matches(bytes(0x14), -20.0, relativeTolerance = 0.0).any { it.formula == "A-40" })
    }

    @Test
    fun `changed bytes`() {
        assertEquals(emptySet<Int>(), DidAnalysis.changedBytes(null, bytes(1, 2)))
        assertEquals(setOf(1), DidAnalysis.changedBytes(bytes(1, 2, 3), bytes(1, 9, 3)))
        assertEquals(setOf(0, 1, 2), DidAnalysis.changedBytes(bytes(1, 2), bytes(1, 2, 3)))
    }

    @Test
    fun `range parsing and NRC names`() {
        assertEquals(0xF400..0xF4FF, DidAnalysis.parseRange("f400", "F4FF"))
        assertNull(DidAnalysis.parseRange("F4FF", "F400"))
        assertNull(DidAnalysis.parseRange("XYZ", "F400"))
        assertEquals("requestOutOfRange", DidAnalysis.nrcName(0x31))
        assertEquals("NRC 0x99", DidAnalysis.nrcName(0x99))
    }
}
