package it.ergin.obdscanner.injectors

import it.ergin.obdscanner.dpf.RegenPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InjectorBalanceTest {

    @Test
    fun `sample stats use n-1 standard deviation`() {
        val s = SampleStats.of(listOf(2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0))
        requireNotNull(s)
        assertEquals(5.0, s.mean, 1e-9)
        assertEquals(2.138, s.stdDev, 1e-3)
        assertEquals(2.0, s.min, 0.0)
        assertEquals(9.0, s.max, 0.0)
        assertNull(SampleStats.of(emptyList()))
    }

    @Test
    fun `recorder finds the cylinder that deviates from the others`() {
        val r = InjectorBalanceRecorder()
        r.start(0)
        repeat(20) {
            r.addRpm(800.0)
            r.addCylinder(1, 0.5)
            r.addCylinder(2, -0.5)
            r.addCylinder(3, 4.5)
            r.addCylinder(4, 0.0)
        }
        r.addCylinder(5, 99.0) // ignorato: il motore ha 4 cilindri
        val result = r.finish(60_000)
        assertEquals(60_000L, result.durationMs)
        assertEquals(4, result.cylinderStats.size)
        val worst = requireNotNull(result.mostDeviating)
        assertEquals(3, worst.cylinder)
        assertEquals(4.5, worst.deviationFromOthers, 1e-9) // 4.5 − media(0.5, −0.5, 0)
        assertEquals(800.0, result.rpm?.mean ?: 0.0, 0.0)
    }

    @Test
    fun `recorder without cylinder data gives only rpm stats`() {
        val r = InjectorBalanceRecorder()
        r.start(0)
        repeat(5) { r.addRpm(790.0 + it) }
        val result = r.finish(1000)
        assertTrue(result.cylinderStats.isEmpty())
        assertNull(result.mostDeviating)
        assertEquals(792.0, result.rpm?.mean ?: 0.0, 1e-9)
    }

    @Test
    fun `idle stability needs at least 10 samples`() {
        assertNull(IdleStabilityRules.classify(SampleStats.of(List(5) { 800.0 })))
        assertEquals(IdleStability.STABLE, IdleStabilityRules.classify(SampleStats.of(List(20) { 800.0 })))
        val oscillating = List(20) { if (it % 2 == 0) 760.0 else 840.0 }
        assertEquals(IdleStability.UNSTABLE, IdleStabilityRules.classify(SampleStats.of(oscillating)))
    }

    @Test
    fun `correction levels follow CLAUDE md defaults`() {
        assertEquals(CorrectionLevel.NORMAL, CorrectionRules.level(2.9))
        assertEquals(CorrectionLevel.ATTENTION, CorrectionRules.level(-3.5))
        assertEquals(CorrectionLevel.ANOMALOUS, CorrectionRules.level(5.1))
    }

    @Test
    fun `preconditions require warm engine, stopped car and no regen`() {
        assertTrue(Preconditions.evaluate(800.0, 85.0, 0.0, RegenPhase.NORMAL).allMet)
        assertFalse(Preconditions.evaluate(800.0, 70.0, 0.0, RegenPhase.NORMAL).allMet)
        assertFalse(Preconditions.evaluate(800.0, 85.0, 10.0, RegenPhase.NORMAL).allMet)
        assertFalse(Preconditions.evaluate(800.0, 85.0, 0.0, RegenPhase.ACTIVE).allMet)
        val unknown = Preconditions.evaluate(null, null, null, RegenPhase.NORMAL)
        assertNull(unknown.engineRunning)
        assertFalse(unknown.allMet)
    }
}
