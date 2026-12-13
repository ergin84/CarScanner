package it.ergin.obdscanner.logging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RawLogParserTest {

    private val sample = """
        # type=raw_traffic, device=OBDII 66:1E:36:4F:3D:FB, started=2026-12-10T10:44:00+0100, app_version=1.0.0
        timestamp_ms,elapsed_ms,command,latency_ms,status,response
        1000,0,"ATZ",812,"OK","ELM327 v2.1"
        1900,900,"010C",64,"OK","7E804410C0C84"
        2000,1000,"010C",60,"OK","7E804410C0D10"
        2100,1100,"0105",58,"OK","7E803410569"
        2200,1200,"0105",57,"OK","7E803410569"
        2300,1300,"019D",1000,"TIMEOUT",""
        2400,1400,"#EVENT",,"SUPPORTED_PIDS_01","01 04 05 0C 0D"
        2500,1500,"0902",120,"OK","7E8101449020157 | 7E82157555A5A5A31"
    """.trimIndent()

    @Test
    fun `parses header entries and events`() {
        val content = RawLogParser.parse(sample.lineSequence())
        assertTrue(content.header!!.startsWith("type=raw_traffic"))
        assertEquals(8, content.entries.size)
        assertEquals(0, content.malformedLines)
        assertFalse(content.truncated)
        val event = content.entries.first { it.isEvent }
        assertEquals("SUPPORTED_PIDS_01", event.status)
        assertEquals(null, event.latencyMs)
        assertTrue(content.entries.first { it.command == "019D" }.isError)
    }

    @Test
    fun `summary detects changing and constant signals`() {
        val summary = RawLogParser.summarize(RawLogParser.parse(sample.lineSequence()).entries)
            .associateBy { it.command }
        val rpm = summary["010C"]
        assertNotNull(rpm)
        assertTrue(rpm!!.changes)
        assertEquals(62L, rpm.avgLatencyMs)
        assertFalse(summary["0105"]!!.changes)
        assertEquals(1, summary["019D"]!!.errorCount)
        assertFalse("events are not commands", summary.containsKey("#EVENT"))
    }

    @Test
    fun `csv round trip with quotes and pipes`() {
        val line = "1,2,${RawTrafficLogger.csv("AT\"X")},3,\"OK\",${RawTrafficLogger.csv("A\rB")}"
        val entry = RawLogParser.parseLine(line)!!
        assertEquals("AT\"X", entry.command)
        assertEquals("A | B", entry.response)
    }

    @Test
    fun `malformed lines counted not fatal`() {
        val content = RawLogParser.parse(sequenceOf("garbage", "1,2,\"010C\",5,\"OK\",\"41\""))
        assertEquals(1, content.entries.size)
        assertEquals(1, content.malformedLines)
    }
}
