package it.ergin.obdscanner.obd.pid

data class PidDefinition(
    val id: String,
    val mode: String,
    val pid: String,
    val header: String? = null,
    val name: String,
    val unit: String,
    val minValue: Double = 0.0,
    val maxValue: Double = 100.0,
    val priority: PidPriority = PidPriority.MEDIUM,
    val category: String = "general",
    /** Cilindro 1..4 per i PID per-cilindro (categoria "injectors"); null altrimenti. */
    val cylinder: Int? = null,
    /** Per i PID enumerati (es. 01 51 tipo carburante): valore intero → testo. */
    val valueLabels: Map<Int, String>? = null,
    /** Cifre decimali con cui mostrare il valore. */
    val decimals: Int = 1,
    /** false per i DID costruttore osservati ma con significato/scala non confermati. */
    val verified: Boolean = true,
    val decoder: ((ByteArray) -> Double?)? = null,
) {
    /**
     * Chiave della richiesta OBD: più definizioni con la stessa chiave (es. i 3 sensori
     * EGT di 01 78) si leggono con UNA sola richiesta e si decodificano dallo stesso payload.
     */
    val requestKey: String get() = "${header.orEmpty()}|$mode$pid"

    /** Valore formattato per la UI: etichetta per gli enumerati, altrimenti numero + unità. */
    fun format(value: Double): String {
        valueLabels?.get(value.toInt())?.let { return it }
        val number = "%.${decimals}f".format(value)
        return if (unit.isBlank()) number else "$number $unit"
    }
}
