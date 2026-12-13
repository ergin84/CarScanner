package it.ergin.obdscanner.oil

enum class DilutionRisk { LOW, MEDIUM, HIGH }

data class DilutionRiskResult(val risk: DilutionRisk, val explanation: String)

object DilutionRiskEstimator {

    fun estimate(
        interruptedRegenCount: Int,
        shortTripCount: Int,
        frequentRegens: Boolean,
    ): DilutionRiskResult {
        val score = interruptedRegenCount * 2 + shortTripCount + (if (frequentRegens) 2 else 0)

        return when {
            score >= 6 -> DilutionRiskResult(
                risk = DilutionRisk.HIGH,
                explanation = "Rischio alto di diluizione del gasolio nell'olio: molte rigenerazioni interrotte e/o numerosi tragitti brevi a motore freddo. " +
                    "Verifica il livello con l'astina: se il livello sale nel tempo, è presente gasolio nell'olio. " +
                    "Considera un cambio olio anticipato."
            )
            score >= 3 -> DilutionRiskResult(
                risk = DilutionRisk.MEDIUM,
                explanation = "Rischio moderato di diluizione. Alcune rigenerazioni non completate o tragitti brevi a motore freddo. " +
                    "Monitora il livello olio con l'astina."
            )
            else -> DilutionRiskResult(
                risk = DilutionRisk.LOW,
                explanation = "Rischio basso di diluizione. Uso prevalentemente su percorsi medi o lunghi con rigenerazioni completate."
            )
        }
    }
}
