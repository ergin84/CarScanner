package it.ergin.obdscanner.obd

import kotlin.math.abs
import kotlin.math.max

/**
 * Una possibile lettura dei byte di un DID: [formula] è nella sintassi di [FormulaEvaluator]
 * (lettere A..H = byte di dati dopo `62 DID`), quindi si può salvare così com'è nel JSON.
 */
data class DidInterpretation(val formula: String, val value: Double, val description: String)

/**
 * Strumenti puri del DID Explorer: non inventano DID né formule, propongono solo le
 * letture più comuni dei byte ricevuti perché l'utente le confronti con un valore noto
 * (es. quello mostrato da Car Scanner o dal quadro strumenti).
 */
object DidAnalysis {

    /** Massimo numero di byte considerati (FormulaEvaluator conosce le variabili A..H). */
    private const val MAX_BYTES = 8

    private fun letter(i: Int): Char = 'A' + i

    private fun ByteArray.u(i: Int): Int = this[i].toInt() and 0xFF

    /** Tutte le interpretazioni comuni a partire da ogni byte del payload. */
    fun interpretations(payload: ByteArray): List<DidInterpretation> {
        val n = minOf(payload.size, MAX_BYTES)
        val out = mutableListOf<DidInterpretation>()
        for (i in 0 until n) {
            val x = letter(i)
            val a = payload.u(i).toDouble()
            out += DidInterpretation("$x", a, "byte $x")
            out += DidInterpretation("$x-40", a - 40, "byte $x − 40 (temperatura)")
            out += DidInterpretation("$x*100/255", a * 100 / 255, "byte $x in % (×100/255)")
            out += DidInterpretation("$x/2", a / 2, "byte $x / 2")

            if (i + 1 < n) {
                val y = letter(i + 1)
                val w = (payload.u(i) * 256 + payload.u(i + 1)).toDouble()
                val s = if (w >= 32768) w - 65536 else w
                val word = "(($x*256)+$y)"
                val signed = "signed16($x,$y)"
                out += DidInterpretation(word, w, "$x$y senza segno")
                out += DidInterpretation("$word/10", w / 10, "$x$y / 10")
                out += DidInterpretation("$word/100", w / 100, "$x$y / 100")
                out += DidInterpretation("$word/1000", w / 1000, "$x$y / 1000")
                out += DidInterpretation("$word/10-40", w / 10 - 40, "$x$y / 10 − 40 (temperatura)")
                out += DidInterpretation("$word/60", w / 60, "$x$y / 60 (min → h o s → min)")
                out += DidInterpretation(signed, s, "$x$y con segno")
                out += DidInterpretation("$signed/10", s / 10, "$x$y con segno / 10")
                out += DidInterpretation("$signed/100", s / 100, "$x$y con segno / 100")
                out += DidInterpretation("$signed/1000", s / 1000, "$x$y con segno / 1000")
            }
            if (i + 2 < n) {
                val y = letter(i + 1)
                val z = letter(i + 2)
                val t = (payload.u(i) * 65536 + payload.u(i + 1) * 256 + payload.u(i + 2)).toDouble()
                val f = "(($x*65536)+($y*256)+$z)"
                out += DidInterpretation(f, t, "$x$y$z (24 bit)")
                out += DidInterpretation("$f/10", t / 10, "$x$y$z / 10")
                out += DidInterpretation("$f/100", t / 100, "$x$y$z / 100")
            }
            if (i + 3 < n) {
                val y = letter(i + 1)
                val z = letter(i + 2)
                val k = letter(i + 3)
                val d = payload.u(i) * 16777216.0 + payload.u(i + 1) * 65536.0 +
                    payload.u(i + 2) * 256.0 + payload.u(i + 3)
                val f = "(($x*16777216)+($y*65536)+($z*256)+$k)"
                out += DidInterpretation(f, d, "$x$y$z$k (32 bit)")
                out += DidInterpretation("$f/10", d / 10, "$x$y$z$k / 10")
                out += DidInterpretation("$f/3600", d / 3600, "$x$y$z$k s → ore")
                out += DidInterpretation("$f/86400", d / 86400, "$x$y$z$k s → giorni")
            }
        }
        return out
    }

    /**
     * Interpretazioni vicine a [target]: tolleranza relativa [relativeTolerance] (minimo
     * [absoluteTolerance]). Ordinate per errore crescente.
     */
    fun matches(
        payload: ByteArray,
        target: Double,
        relativeTolerance: Double = 0.03,
        absoluteTolerance: Double = 0.05,
    ): List<DidInterpretation> {
        val tolerance = max(abs(target) * relativeTolerance, absoluteTolerance)
        return interpretations(payload)
            .filter { abs(it.value - target) <= tolerance }
            .sortedBy { abs(it.value - target) }
    }

    /** Indici dei byte diversi tra due letture dello stesso DID (lunghezze diverse: tutti). */
    fun changedBytes(previous: ByteArray?, current: ByteArray): Set<Int> {
        if (previous == null) return emptySet()
        if (previous.size != current.size) return current.indices.toSet()
        return current.indices.filter { previous[it] != current[it] }.toSet()
    }

    /** Nome leggibile dei codici NRC UDS più comuni (ISO 14229). */
    fun nrcName(code: Int): String = when (code) {
        0x10 -> "generalReject"
        0x11 -> "serviceNotSupported"
        0x12 -> "subFunctionNotSupported"
        0x13 -> "incorrectMessageLength"
        0x14 -> "responseTooLong"
        0x21 -> "busyRepeatRequest"
        0x22 -> "conditionsNotCorrect"
        0x24 -> "requestSequenceError"
        0x31 -> "requestOutOfRange"
        0x33 -> "securityAccessDenied"
        0x78 -> "responsePending"
        0x7E -> "subFunctionNotSupportedInActiveSession"
        0x7F -> "serviceNotSupportedInActiveSession"
        else -> "NRC 0x%02X".format(code)
    }

    /** Parsing di un intervallo esadecimale a 16 bit ("F400", "F4FF"). */
    fun parseRange(start: String, end: String): IntRange? {
        val s = start.trim().toIntOrNull(16) ?: return null
        val e = end.trim().toIntOrNull(16) ?: return null
        if (s !in 0..0xFFFF || e !in 0..0xFFFF || e < s) return null
        return s..e
    }
}
