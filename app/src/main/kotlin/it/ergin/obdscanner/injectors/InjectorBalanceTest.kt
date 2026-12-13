package it.ergin.obdscanner.injectors

import it.ergin.obdscanner.dpf.RegenPhase
import kotlin.math.sqrt

/** Statistiche descrittive di una serie di campioni. */
data class SampleStats(
    val count: Int,
    val mean: Double,
    val stdDev: Double,
    val min: Double,
    val max: Double,
) {
    companion object {
        /** Null se non ci sono campioni. Deviazione standard campionaria (n−1). */
        fun of(samples: List<Double>): SampleStats? {
            if (samples.isEmpty()) return null
            val mean = samples.average()
            val sd = if (samples.size < 2) 0.0 else
                sqrt(samples.sumOf { (it - mean) * (it - mean) } / (samples.size - 1))
            return SampleStats(samples.size, mean, sd, samples.min(), samples.max())
        }
    }
}

data class CylinderStats(
    val cylinder: Int,
    val stats: SampleStats,
    /** Media del cilindro meno la media degli ALTRI cilindri. */
    val deviationFromOthers: Double,
)

data class TestResult(
    val durationMs: Long,
    val rpm: SampleStats?,
    /** Vuota se la centralina non espone (ancora) i dati per cilindro. */
    val cylinderStats: List<CylinderStats>,
) {
    /** Il cilindro che si discosta di più dagli altri, se ci sono dati per cilindro. */
    val mostDeviating: CylinderStats?
        get() = cylinderStats.maxByOrNull { kotlin.math.abs(it.deviationFromOthers) }
}

/** Precondizioni del test guidato (CLAUDE.md §10-ter). Null = dato non disponibile. */
data class Preconditions(
    val engineRunning: Boolean?,
    val engineWarm: Boolean?,
    val vehicleStopped: Boolean?,
    val noRegenActive: Boolean,
) {
    val allMet: Boolean
        get() = engineRunning == true && engineWarm == true && vehicleStopped == true && noRegenActive

    companion object {
        const val MIN_COOLANT_C = 80.0

        fun evaluate(rpm: Double?, coolantC: Double?, speedKmh: Double?, regenPhase: RegenPhase) = Preconditions(
            engineRunning = rpm?.let { it > 0 },
            engineWarm = coolantC?.let { it >= MIN_COOLANT_C },
            vehicleStopped = speedKmh?.let { it == 0.0 },
            noRegenActive = regenPhase != RegenPhase.ACTIVE && regenPhase != RegenPhase.SUSPECTED,
        )
    }
}

/**
 * Raccoglie i campioni del test al minimo: giri + correzioni per cilindro (se presenti).
 * Nessun I/O e nessun timer: il ViewModel decide quando iniziare e finire.
 */
class InjectorBalanceRecorder {

    private val cylinderSamples = mutableMapOf<Int, MutableList<Double>>()
    private val rpmSamples = mutableListOf<Double>()
    private var startMs = 0L

    fun start(nowMs: Long) {
        cylinderSamples.clear()
        rpmSamples.clear()
        startMs = nowMs
    }

    fun addRpm(value: Double) {
        rpmSamples.add(value)
    }

    fun addCylinder(cylinder: Int, value: Double) {
        if (cylinder !in 1..4) return
        cylinderSamples.getOrPut(cylinder) { mutableListOf() }.add(value)
    }

    fun finish(nowMs: Long): TestResult {
        val means = cylinderSamples.mapNotNull { (cyl, s) -> SampleStats.of(s)?.let { cyl to it } }.toMap()
        val stats = means.toSortedMap().map { (cyl, st) ->
            val others = means.filterKeys { it != cyl }.values.map { it.mean }
            CylinderStats(
                cylinder = cyl,
                stats = st,
                deviationFromOthers = if (others.isEmpty()) 0.0 else st.mean - others.average(),
            )
        }
        return TestResult(
            durationMs = nowMs - startMs,
            rpm = SampleStats.of(rpmSamples),
            cylinderStats = stats,
        )
    }
}

/** Valutazione qualitativa della stabilità del minimo. */
enum class IdleStability { STABLE, SLIGHT, UNSTABLE }

object IdleStabilityRules {
    // TODO(verify): soglie indicative scelte dall'app, non da specifiche Ford. Da tarare
    //  dopo aver visto i valori reali del T7CE a motore caldo (giri al minimo ~800).
    const val STABLE_MAX_SD_RPM = 10.0
    const val SLIGHT_MAX_SD_RPM = 25.0

    /** Servono almeno 10 campioni per non giudicare su un singolo picco. */
    fun classify(stats: SampleStats?): IdleStability? = when {
        stats == null || stats.count < 10 -> null
        stats.stdDev <= STABLE_MAX_SD_RPM -> IdleStability.STABLE
        stats.stdDev <= SLIGHT_MAX_SD_RPM -> IdleStability.SLIGHT
        else -> IdleStability.UNSTABLE
    }
}

/** Livello di attenzione per una correzione iniettore (CLAUDE.md §10-ter, soglie indicative). */
enum class CorrectionLevel { NORMAL, ATTENTION, ANOMALOUS }

object CorrectionRules {
    // Default di CLAUDE.md §10-ter (mg/corsa), "da adattare dopo aver visto i valori reali".
    const val ATTENTION_ABS = 3.0
    const val ANOMALOUS_ABS = 5.0

    fun level(value: Double): CorrectionLevel = when {
        kotlin.math.abs(value) > ANOMALOUS_ABS -> CorrectionLevel.ANOMALOUS
        kotlin.math.abs(value) > ATTENTION_ABS -> CorrectionLevel.ATTENTION
        else -> CorrectionLevel.NORMAL
    }
}
