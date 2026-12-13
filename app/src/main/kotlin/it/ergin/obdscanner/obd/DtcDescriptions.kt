package it.ergin.obdscanner.obd

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Descrizioni italiane dei DTC generici (assets/dtc/generic_it.json). */
class DtcDescriptions(private val table: Map<String, String>) {

    fun describe(code: String): String =
        table[code.uppercase()] ?: if (isManufacturerSpecific(code)) {
            MANUFACTURER_UNKNOWN
        } else {
            GENERIC_UNKNOWN
        }

    companion object {
        const val MANUFACTURER_UNKNOWN = "Descrizione specifica del costruttore non disponibile"
        const val GENERIC_UNKNOWN = "Descrizione non disponibile"

        /**
         * Secondo carattere: 0/2 = generico SAE, 1/3 = costruttore
         * (eccezione: P3400-P3999 sono generici, trattati qui come costruttore per prudenza).
         */
        fun isManufacturerSpecific(code: String): Boolean =
            code.length == 5 && (code[1] == '1' || code[1] == '3')

        fun load(context: Context): DtcDescriptions = runCatching {
            val text = context.assets.open("dtc/generic_it.json").bufferedReader().use { it.readText() }
            val obj = Json.parseToJsonElement(text) as JsonObject
            DtcDescriptions(obj.mapValues { it.value.jsonPrimitive.content })
        }.getOrDefault(DtcDescriptions(emptyMap()))
    }
}
