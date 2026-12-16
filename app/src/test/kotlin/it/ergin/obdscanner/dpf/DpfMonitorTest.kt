package it.ergin.obdscanner.dpf

import it.ergin.obdscanner.obd.Reading
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

private class FakeRegenDao : RegenDao {
    val events: MutableList<RegenEventEntity> = Collections.synchronizedList(mutableListOf())
    override suspend fun insert(event: RegenEventEntity): Long { events += event; return events.size.toLong() }
    override fun getAll(): Flow<List<RegenEventEntity>> = flowOf(events.toList())
    override suspend fun getLast(): RegenEventEntity? = events.maxByOrNull { it.startMs }
    override suspend fun delete(event: RegenEventEntity) { events -= event }
}

private class FakeSampleDao(private val lastDistance: Double? = null) : DpfSampleDao {
    val samples: MutableList<DpfSampleEntity> = Collections.synchronizedList(mutableListOf())
    override suspend fun insert(sample: DpfSampleEntity): Long { samples += sample; return samples.size.toLong() }
    override fun samplesSince(fromMs: Long): Flow<List<DpfSampleEntity>> = flowOf(samples.toList())
    override suspend fun lastWithDistance(): DpfSampleEntity? = lastDistance?.let {
        DpfSampleEntity(
            timestampMs = 0, distSinceRegenKm = it, timeSinceRegenMin = null, distSinceDenoxKm = null,
            distSinceDesoxKm = null, sootOpenRaw = null, sootClosedRaw = null, egtMaxC = null,
            deltaPKpa = null, regenActive = false,
        )
    }
    override suspend fun deleteOlderThan(beforeMs: Long) = Unit
}

/** Le scritture su Room girano in background: attende fino a 2 s. */
private fun waitUntil(condition: () -> Boolean) = runBlocking {
    repeat(200) { if (condition()) return@runBlocking; delay(10) }
}

class DpfMonitorTest {

    private fun reading(id: String, value: Double, t: Long) = Reading(id, value, "", "", t)

    @Test
    fun `appendWindowed drops points older than the window`() {
        var pts = emptyList<Pair<Long, Double>>()
        for (t in 0L..20L step 5) pts = appendWindowed(pts, t, t.toDouble(), windowMs = 10)
        assertEquals(listOf(10L, 15L, 20L), pts.map { it.first })
    }

    @Test
    fun `counter reset needs a real drop to near zero`() {
        assertTrue(isRegenCounterReset(212.7, 0.3))
        assertFalse(isRegenCounterReset(null, 0.3))        // primo valore
        assertFalse(isRegenCounterReset(2.0, 0.1))         // calo troppo piccolo
        assertFalse(isRegenCounterReset(212.7, 150.0))     // non torna vicino a zero
        assertFalse(isRegenCounterReset(212.7, 212.8))     // normale crescita
    }

    @Test
    fun `live series keep only DPF readings`() = runBlocking {
        val monitor = DpfMonitor(FakeSampleDao(), FakeRegenDao(), RegenDetector())
        monitor.onReading(reading(DpfPids.EGT_1, 250.0, 1_000))
        monitor.onReading(reading("01_0C", 800.0, 1_100))
        assertEquals(listOf(1_000L to 250.0), monitor.liveSeries.value[DpfPids.EGT_1])
        assertFalse(monitor.liveSeries.value.containsKey("01_0C"))
    }

    @Test
    fun `distance counter reset against stored value records a regeneration`() {
        val regenDao = FakeRegenDao()
        val monitor = DpfMonitor(FakeSampleDao(lastDistance = 212.7), regenDao, RegenDetector())
        runBlocking { monitor.onReading(reading(DpfPids.DIST_SINCE_REGEN, 0.4, 5_000_000)) }
        waitUntil { regenDao.events.isNotEmpty() }
        assertEquals(1, regenDao.events.size)
        assertEquals(OUTCOME_COUNTER_RESET, regenDao.events.single().outcome)
    }

    @Test
    fun `steady distance counter records nothing and samples once a minute`() {
        val regenDao = FakeRegenDao()
        val sampleDao = FakeSampleDao(lastDistance = 210.0)
        val monitor = DpfMonitor(sampleDao, regenDao, RegenDetector())
        runBlocking {
            for (i in 0 until 5) {
                monitor.onReading(reading(DpfPids.DIST_SINCE_REGEN, 212.0 + i * 0.1, 1_000_000L + i * 30_000L))
            }
        }
        waitUntil { sampleDao.samples.size >= 3 }
        assertTrue(regenDao.events.isEmpty())
        // t = 0, 60 s, 120 s
        assertEquals(3, sampleDao.samples.size)
        assertEquals(212.0, sampleDao.samples.first().distSinceRegenKm ?: 0.0, 1e-9)
    }

    @Test
    fun `session end during an active regeneration saves it as interrupted`() {
        val regenDao = FakeRegenDao()
        val detector = RegenDetector()
        val monitor = DpfMonitor(FakeSampleDao(), regenDao, detector)
        runBlocking {
            detector.onReading(reading("01_8B", 1.0, 1_000))
            monitor.onReading(reading(DpfPids.EGT_1, 600.0, 1_000))
            monitor.onSessionEnd()
        }
        waitUntil { regenDao.events.isNotEmpty() }
        assertEquals(RegenOutcome.INTERRUPTED.name, regenDao.events.single().outcome)
    }

    @Test
    fun `substrate temperature replaces EGT as regeneration source`() {
        val detector = RegenDetector()
        detector.onReading(reading(DpfPids.SUBSTRATE_TEMP, 300.0, 0))
        // EGT alta ignorata: la fonte è il substrato
        detector.onReading(reading("01_78", 600.0, 0))
        assertEquals(RegenPhase.NORMAL, detector.state.value.phase)
        detector.onReading(reading(DpfPids.SUBSTRATE_TEMP, 600.0, 0))
        assertEquals(RegenPhase.SUSPECTED, detector.state.value.phase)
    }

    @Test
    fun `acknowledge returns a finished regeneration to NORMAL`() {
        val detector = RegenDetector()
        detector.onReading(reading("01_8B", 1.0, 0))
        detector.acknowledge() // ancora ACTIVE: nessun effetto
        assertEquals(RegenPhase.ACTIVE, detector.state.value.phase)
        detector.onReading(reading("01_8B", 0.0, 0))
        assertEquals(RegenPhase.COMPLETED, detector.state.value.phase)
        detector.acknowledge()
        assertEquals(RegenPhase.NORMAL, detector.state.value.phase)
    }
}
