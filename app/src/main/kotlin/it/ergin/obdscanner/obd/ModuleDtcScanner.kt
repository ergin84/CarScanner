package it.ergin.obdscanner.obd

import it.ergin.obdscanner.elm.ElmError
import it.ergin.obdscanner.elm.ParsedResponse
import kotlinx.coroutines.CancellationException

/** Centralina indirizzabile sul CAN diagnostico (11 bit, risposta = header + 8). */
data class EcuModule(val name: String, val header: String)

/**
 * DTC UDS a 3 byte (ISO 14229 servizio 19 02): codice SAE (2 byte) + failure type byte + stato.
 * Bit di stato: 0x01 test fallito ora, 0x04 pendente, 0x08 confermato, 0x80 spia richiesta.
 */
data class ModuleDtc(val code: String, val failureType: Int, val status: Int) {
    val fullCode: String get() = "%s-%02X".format(code, failureType)
    val testFailed: Boolean get() = status and 0x01 != 0
    val pending: Boolean get() = status and 0x04 != 0
    val confirmed: Boolean get() = status and 0x08 != 0
    val warningLamp: Boolean get() = status and 0x80 != 0

    /** Etichetta in italiano dello stato, dalla più grave. */
    val statusLabel: String
        get() = buildList {
            if (testFailed) add("attivo")
            if (confirmed) add("confermato")
            if (pending) add("pendente")
            if (warningLamp) add("spia accesa")
            if (isEmpty()) add("storico")
        }.joinToString(", ")
}

sealed interface ModuleScanResult {
    /** Nessuna centralina a quell'indirizzo (o non raggiungibile da OBD, es. MS-CAN). */
    data object NoResponse : ModuleScanResult
    data class Negative(val nrc: Int, val name: String) : ModuleScanResult
    data class Dtcs(val dtcs: List<ModuleDtc>) : ModuleScanResult
    data class Failed(val reason: String) : ModuleScanResult
}

data class ModuleScanReport(val module: EcuModule, val result: ModuleScanResult)

/**
 * Lettura **in sola lettura** dei DTC delle altre centraline Ford con UDS `19 02 FF`.
 * Non esiste (volutamente) una funzione di cancellazione: il servizio 14 non viene mai inviato.
 */
class ModuleDtcScanner(
    private val send: suspend (cmd: String, timeoutMs: Long, header: String) -> Result<ParsedResponse>,
) {

    suspend fun scan(
        modules: List<EcuModule> = FORD_CANDIDATES,
        onReport: (ModuleScanReport) -> Unit = {},
    ): List<ModuleScanReport> = modules.map { module ->
        val result = try {
            interpret(send(READ_DTC_BY_STATUS, TIMEOUT_MS, module.header))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ModuleScanResult.Failed(e.message ?: e.javaClass.simpleName)
        }
        ModuleScanReport(module, result).also(onReport)
    }

    companion object {
        const val READ_DTC_BY_STATUS = "1902FF"
        private const val TIMEOUT_MS = 1500L

        /**
         * Indirizzi Ford HS-CAN più comuni. TODO(verify): elenco da confermare sul Mondeo Mk5;
         * i moduli su MS-CAN (pin 3/11) non sono raggiungibili da un ELM327 standard e
         * risulteranno "nessuna risposta".
         */
        val FORD_CANDIDATES = listOf(
            EcuModule("PCM – motore", "7E0"),
            EcuModule("TCM – cambio", "7E1"),
            EcuModule("ABS – freni", "760"),
            EcuModule("RCM – airbag", "737"),
            EcuModule("PSCM – servosterzo", "730"),
            EcuModule("IPC – quadro strumenti", "720"),
            EcuModule("BCM – carrozzeria", "726"),
            EcuModule("GWM – gateway", "716"),
            EcuModule("APIM – SYNC", "7D0"),
            EcuModule("IPMA – telecamera", "706"),
            EcuModule("PAM – sensori parcheggio", "736"),
            EcuModule("HVAC – clima", "733"),
            EcuModule("DDM – porta guidatore", "740"),
            EcuModule("PDM – porta passeggero", "741"),
            EcuModule("SCCM – piantone sterzo", "724"),
            EcuModule("ACM – audio", "727"),
        )

        fun interpret(result: Result<ParsedResponse>): ModuleScanResult {
            val error = result.exceptionOrNull()
            if (error != null) {
                return when (error) {
                    is ElmError.NoData, is ElmError.Timeout, is ElmError.CanError -> ModuleScanResult.NoResponse
                    else -> ModuleScanResult.Failed(error.message ?: error.javaClass.simpleName)
                }
            }
            val parsed = result.getOrNull() ?: return ModuleScanResult.NoResponse
            parsed.payloadFor("19", "02")?.let { return ModuleScanResult.Dtcs(parse1902(it)) }
            parsed.negativeResponseCode("19")?.let { return ModuleScanResult.Negative(it, DidAnalysis.nrcName(it)) }
            return ModuleScanResult.Failed("Risposta non riconosciuta: ${parsed.rawLine}")
        }

        /**
         * [payload] = byte dopo `59 02`: maschera di disponibilità, poi record da 4 byte
         * (DTC alto, DTC medio, failure type, stato). I record a zero (riempimento) si scartano.
         */
        fun parse1902(payload: ByteArray): List<ModuleDtc> {
            if (payload.isEmpty()) return emptyList()
            val bytes = payload.map { it.toInt() and 0xFF }
            return (1 until bytes.size step 4)
                .filter { it + 3 < bytes.size }
                .mapNotNull { i ->
                    val hi = bytes[i]
                    val mid = bytes[i + 1]
                    val ftb = bytes[i + 2]
                    val status = bytes[i + 3]
                    if (hi == 0 && mid == 0 && ftb == 0) return@mapNotNull null
                    ModuleDtc(DtcService.decodeDtcBytes(hi, mid), ftb, status)
                }
        }
    }
}
