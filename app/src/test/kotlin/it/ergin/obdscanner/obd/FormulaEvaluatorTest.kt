package it.ergin.obdscanner.obd

import org.junit.Assert.*
import org.junit.Test

class FormulaEvaluatorTest {

    private fun eval(formula: String, vararg bytes: Int): Double? {
        val byteArray = ByteArray(bytes.size) { bytes[it].toByte() }
        return FormulaEvaluator.evaluate(formula, byteArray)
    }

    @Test
    fun `simple addition`() {
        assertEquals(5.0, eval("A+B", 2, 3)!!, 0.001)
    }

    @Test
    fun `simple multiplication`() {
        assertEquals(6.0, eval("A*B", 2, 3)!!, 0.001)
    }

    @Test
    fun `division`() {
        assertEquals(2.5, eval("A/B", 5, 2)!!, 0.001)
    }

    @Test
    fun `subtraction`() {
        assertEquals(1.0, eval("A-B", 3, 2)!!, 0.001)
    }

    @Test
    fun `parentheses`() {
        assertEquals(10.0, eval("(A+B)*C", 2, 3, 2)!!, 0.001)
    }

    @Test
    fun `RPM formula`() {
        // (256*A+B)/4; A=0x0C, B=0x84 → (3072+132)/4 = 801
        assertEquals(801.0, eval("((A*256)+B)/4", 0x0C, 0x84)!!, 0.001)
    }

    @Test
    fun `coolant temp formula`() {
        // A-40; A=0x69=105 → 65 °C
        assertEquals(65.0, eval("A-40", 0x69)!!, 0.001)
    }

    @Test
    fun `percentage formula`() {
        // A*100/255; A=0x80=128 → ~50.2%
        assertEquals(50.196, eval("A*100/255", 0x80)!!, 0.01)
    }

    @Test
    fun `signed16 positive`() {
        // signed16(0x00, 0x64) = 100
        assertEquals(100.0, eval("signed16(A,B)", 0x00, 0x64)!!, 0.001)
    }

    @Test
    fun `signed16 negative`() {
        // signed16(0xFF, 0x9C) = -100
        assertEquals(-100.0, eval("signed16(A,B)", 0xFF, 0x9C)!!, 0.001)
    }

    @Test
    fun `bit function`() {
        // bit(A, 0); A=0x01 → bit 0 = 1
        assertEquals(1.0, eval("bit(A,0)", 0x01)!!, 0.001)
        // bit(A, 1); A=0x01 → bit 1 = 0
        assertEquals(0.0, eval("bit(A,1)", 0x01)!!, 0.001)
        // bit(A, 0); A=0x00 → 0
        assertEquals(0.0, eval("bit(A,0)", 0x00)!!, 0.001)
    }

    @Test
    fun `variables A through H`() {
        assertEquals(1.0, eval("A", 1)!!, 0.001)
        assertEquals(2.0, eval("B", 0, 2)!!, 0.001)
        assertEquals(3.0, eval("C", 0, 0, 3)!!, 0.001)
        assertEquals(7.0, eval("H", 0, 0, 0, 0, 0, 0, 0, 7)!!, 0.001)
    }

    @Test
    fun `missing byte returns 0`() {
        // A is 5, B is missing → returns 0
        assertEquals(5.0, eval("A+B", 5)!!, 0.001)
    }

    @Test
    fun `literal constant`() {
        assertEquals(100.0, eval("100", 0)!!, 0.001)
    }

    @Test
    fun `decimal literal`() {
        assertEquals(0.1, eval("A*0.1", 1)!!, 0.001)
    }

    @Test
    fun `ford soot formula`() {
        // ((A*256)+B)/100; A=0x07, B=0xD0 → (1792+208)/100 = 20.0%
        assertEquals(20.0, eval("((A*256)+B)/100", 0x07, 0xD0)!!, 0.001)
    }

    @Test
    fun `returns null on division by zero`() {
        assertNull(eval("A/B", 1, 0))
    }

    @Test
    fun `signed16 divided formula`() {
        // signed16(A,B)/100; A=0x01, B=0x90 → 400/100 = 4.0
        assertEquals(4.0, eval("signed16(A,B)/100", 0x01, 0x90)!!, 0.001)
    }
}
