package it.ergin.obdscanner.ui.tools

/**
 * Filtro dei comandi del terminale ELM. L'app è in sola lettura (CLAUDE.md §1, §14):
 * si usa una **lista di ammessi**, non di bloccati, così un servizio sconosciuto non passa mai.
 */
object CommandPolicy {

    sealed interface Decision {
        /** Comando AT informativo, inviato così com'è. */
        data class At(val command: String) : Decision
        /** Richiesta OBD/UDS di sola lettura (esadecimale senza spazi). */
        data class Request(val hex: String) : Decision
        data class Blocked(val reason: String) : Decision
    }

    /**
     * Comandi AT che leggono soltanto: niente ATZ/ATWS (reset, perderebbe la configurazione
     * della sessione), ATSP (protocollo), ATSH (si usa il campo header), ATPP (memoria adattatore).
     */
    private val READ_ONLY_AT = setOf("ATI", "AT@1", "ATRV", "ATDP", "ATDPN", "ATIGN", "ATCS")

    /**
     * Servizi ammessi: modi OBD di lettura (01 dati, 02 freeze frame, 03/07/0A DTC,
     * 06 risultati test, 09 info veicolo), UDS 19 (lettura DTC), 21/22 (lettura dati).
     * Esclusi tra gli altri: 04 (solo dalla pagina DTC, con conferma), 08, 10, 11, 14, 23,
     * 27, 28, 2C, 2E, 2F, 31, 34-37, 3B, 3D, 85.
     */
    private val READ_ONLY_SERVICES = setOf("01", "02", "03", "06", "07", "09", "0A", "19", "21", "22")

    fun evaluate(input: String): Decision {
        val cmd = input.trim().uppercase().replace(" ", "")
        if (cmd.isEmpty()) return Decision.Blocked("Comando vuoto")
        if (cmd.startsWith("AT")) {
            return if (cmd in READ_ONLY_AT) {
                Decision.At(cmd)
            } else {
                Decision.Blocked("Comando AT non ammesso. Consentiti: ${READ_ONLY_AT.sorted().joinToString(", ")}")
            }
        }
        if (cmd.length % 2 != 0 || cmd.any { it !in '0'..'9' && it !in 'A'..'F' }) {
            return Decision.Blocked("Formato non valido: servono byte esadecimali (es. 010C, 22F40D)")
        }
        val service = cmd.take(2)
        if (service == "04") {
            return Decision.Blocked("La cancellazione DTC (04) si fa solo dalla pagina Errori, con conferma.")
        }
        if (service !in READ_ONLY_SERVICES) {
            return Decision.Blocked("Servizio $service bloccato: l'app è in sola lettura.")
        }
        // UDS 19: solo le sottofunzioni di lettura (01 conteggio, 02 per stato, 04 snapshot,
        // 06 dati estesi, 0A supportati). Le altre non servono e non si rischia.
        if (service == "19" && cmd.length >= 4 && cmd.substring(2, 4) !in setOf("01", "02", "04", "06", "0A")) {
            return Decision.Blocked("Sottofunzione 19 ${cmd.substring(2, 4)} non ammessa.")
        }
        return Decision.Request(cmd)
    }

    /** Header CAN a 11 bit (3 cifre esadecimali, 000-7FF) o null se non valido. */
    fun normalizeHeader(input: String): String? {
        val h = input.trim().uppercase()
        if (h.length != 3) return null
        val v = h.toIntOrNull(16) ?: return null
        return if (v in 0..0x7FF) h else null
    }
}
