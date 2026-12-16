package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmResponseParser
import it.ergin.obdscanner.logging.RawLogParser
import it.ergin.obdscanner.obd.pid.ManufacturerPidFile
import it.ergin.obdscanner.obd.pid.ManufacturerPidJson
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * DID Ford letti da Car Scanner, estratti dal log Bluetooth (btsnoop) del 2026-12-16:
 * le formule di `ford_t7ce.json` applicate alle risposte reali danno i valori attesi.
 * Significati e scale sono ancora `TODO(verify)` (tutte le voci restano verified:false).
 */
class FordDidCaptureTest {

    private val pids: Map<String, ManufacturerPidJson> by lazy {
        val text = File("src/main/assets/pids/ford_t7ce.json").readText()
        Json { ignoreUnknownKeys = true }.decodeFromString<ManufacturerPidFile>(text).pids.associateBy { it.id }
    }

    /** Valore della voce JSON [id] calcolato sulla risposta [raw] (righe separate da `\r`). */
    private fun value(id: String, raw: String): Double {
        val pid = requireNotNull(pids[id]) { "voce $id mancante" }
        val payload = requireNotNull(
            ElmResponseParser.parse(raw).getOrThrow().payloadFor(pid.mode, pid.did)
        ) { "risposta non valida per ${pid.did}" }
        return requireNotNull(FormulaEvaluator.evaluate(pid.formula, payload))
    }

    private fun capture(name: String): List<String> =
        requireNotNull(javaClass.classLoader?.getResource("elm/$name")) { "$name mancante" }
            .readText().lineSequence().toList()

    @Test
    fun `0614 distances since regen, DeNOx, DeSOx in 0,1 km`() {
        val raw = "7E81009620614088400\r7E821B6669200000000\r\r>"
        assertEquals(218.0, value("ford_dpf_dist_last_regen", raw), 1e-9)
        assertEquals(18.2, value("ford_lnt_dist_last_denox", raw), 1e-9)
        // 2015,6 km il 2026-12-10 + ~605 km (stesso delta di 0542)
        assertEquals(2625.8, value("ford_lnt_dist_last_desox", raw), 1e-9)
    }

    @Test
    fun `0616 minutes since regen and DeNOx`() {
        val raw = "7E8100962061600C800\r7E8210E176D00000000\r\r>"
        assertEquals(200.0, value("ford_dpf_time_last_regen", raw), 1e-9)
        assertEquals(14.0, value("ford_lnt_time_last_denox", raw), 1e-9)
        assertEquals(5997.0, value("ford_0616_ef", raw), 1e-9)
    }

    @Test
    fun `oil km since change and oil life`() {
        // 8613 km il 2026-12-10, +605 km
        assertEquals(9218.0, value("ford_oil_km_since_change", "7E8056205422402\r\r>"), 1e-9)
        assertEquals(4.0, value("ford_oil_life_pct", "7E80462054B04\r\r>"), 1e-9)
    }

    @Test
    fun `0610 soot open and closed loop in g per litre`() {
        // 4 valori come in Car Scanner: open, closed, max (= closed), min (= open).
        // TODO(verify): scala /1000 dedotta da 1,7 g/L a 51,8 km (screenshot 12-10).
        val raw = "7E8100B6206100B1018\r7E821C418C40B100000\r\r>"
        assertEquals(2.832, value("ford_dpf_soot_mass_g", raw), 1e-9)
        assertEquals(6.340, value("ford_dpf_soot_mass_closed_g", raw), 1e-9)
    }

    @Test
    fun `values matched with Car Scanner screenshots`() {
        // 053F: 7733 / 65,536 = 118,0 giorni (111,99 il 12-10, sei giorni prima)
        assertEquals(118.0, value("ford_oil_days_since_change", "7E80562053F1E35\r\r>"), 0.01)
        // 0612 temperatura substrato DPF in °C (117 °C nello screenshot, qui 115 a motore appena avviato)
        assertEquals(115.0, value("ford_dpf_substrate_temp", "7E8056206120073\r\r>"), 1e-9)
        // 0617 A-B tempo medio tra rigenerazioni
        assertEquals(275.0, value("ford_dpf_avg_time_between_regen", "7E81009620617011300\r7E8210B11F400000000\r\r>"), 1e-9)
        // 050F minimo grezzo 4 = 1,57 % come nello screenshot
        assertEquals(1.57, value("ford_turbo_regulator_pos", "7E80462050F04\r\r>"), 0.005)
        // 0370 /4 kPa: 403/4 = 100,75 kPa nello screenshot; risposta reale del 12-16 a motore appena avviato
        assertEquals(102.0, value("ford_map_hires", "7E8056203700198\r\r>"), 1e-9)
    }

    @Test
    fun `observed DPF DIDs are polled, placeholders and raw candidates are not`() {
        val pollable = pids.values.filter { it.isPollable }.map { it.id }.toSet()
        assertTrue("ford_dpf_dist_last_regen" in pollable)
        assertTrue("ford_dpf_time_last_regen" in pollable)
        assertTrue("ford_dpf_soot_mass_closed_g" in pollable)
        assertFalse("ford_pcm_odometer" in pollable)  // placeholder XXXX
        assertFalse("ford_0616_ef" in pollable)       // candidato grezzo
        assertFalse("ford_map_hires" in pollable)     // non serve alla pagina DPF
        // Una richiesta per DID: le 3 voci di 0614 condividono la stessa richiesta.
        val requests = pids.values.filter { it.isPollable }.map { it.header + it.did }.toSet()
        assertEquals(
            setOf("7E00614", "7E00616", "7E00610", "7E00611", "7E00612", "7E00613", "7E0060F", "7E00617", "7E00542", "7E0054B"),
            requests,
        )
    }

    @Test
    fun `every DID in the JSON got a positive answer in the capture, none is verified yet`() {
        val entries = listOf("carscanner_btsnoop_20261216_a.csv", "carscanner_btsnoop_20261216_b.csv")
            .flatMap { RawLogParser.parse(capture(it).asSequence()).entries }
        assertTrue(entries.size > 17_000)
        val answered = entries.filter { !it.isError }
            .mapNotNull { e ->
                ElmResponseParser.parse(e.response.replace(" | ", "\r") + "\r\r>").getOrNull()
                    ?.let { parsed -> e.command to parsed }
            }
        for (pid in pids.values.filter { !it.isPlaceholder }) {
            assertFalse("${pid.id} non deve essere verified", pid.verified)
            assertTrue(
                "${pid.did} senza risposta 62 nel log",
                answered.any { (cmd, parsed) ->
                    cmd.startsWith("22${pid.did}") && parsed.payloadFor("22", pid.did) != null
                },
            )
        }
    }
}
