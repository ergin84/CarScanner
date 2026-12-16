package it.ergin.obdscanner.obd.pid

import android.content.Context
import it.ergin.obdscanner.obd.FormulaEvaluator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class ManufacturerPidJson(
    val id: String,
    val name: String,
    val mode: String,
    val did: String,
    val header: String,
    val formula: String,
    val unit: String,
    val min: Double = 0.0,
    val max: Double = 100.0,
    val verified: Boolean = false,
    /**
     * Il DID risponde sull'auto reale (visto nei log) ma il significato o la scala non sono
     * confermati: viene interrogato e mostrato con l'etichetta "da verificare".
     */
    val observed: Boolean = false,
    val category: String = "manufacturer",
    @SerialName("cylinder") val cylinder: Int? = null,
    val note: String? = null,
) {
    /** Un placeholder ha il DID ancora da scoprire ("XXXX"). */
    val isPlaceholder: Boolean get() = did.any { it !in '0'..'9' && it.uppercaseChar() !in 'A'..'F' }

    /** Da interrogare nel polling: DID reale e confermato o almeno osservato sull'auto. */
    val isPollable: Boolean get() = !isPlaceholder && (verified || observed)
}

@Serializable
data class ManufacturerPidFile(
    val vehicle: String,
    val note: String? = null,
    val pids: List<ManufacturerPidJson>,
)

/**
 * PID del costruttore (modo 22) da `assets/pids/` + file utente `filesDir/pids/user.json`
 * (scritto dal DID Explorer). Le voci utente sostituiscono quelle degli asset con lo stesso id.
 */
object ManufacturerPids {

    private const val USER_DIR = "pids"
    private const val USER_FILE = "user.json"

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = false
    }

    private val _revision = MutableStateFlow(0)
    /** Incrementato a ogni modifica del file utente: il servizio ricarica i PID attivi. */
    val revision: StateFlow<Int> = _revision.asStateFlow()

    private fun userFile(context: Context): File = File(File(context.filesDir, USER_DIR), USER_FILE)

    fun loadAssets(context: Context): List<ManufacturerPidJson> {
        val assetManager = context.assets
        val files = runCatching { assetManager.list("pids") }.getOrNull() ?: return emptyList()
        return files.filter { it.endsWith(".json") }.flatMap { file ->
            runCatching {
                val content = assetManager.open("pids/$file").bufferedReader().use { it.readText() }
                json.decodeFromString<ManufacturerPidFile>(content).pids
            }.getOrDefault(emptyList())
        }
    }

    fun loadUser(context: Context): List<ManufacturerPidJson> {
        val file = userFile(context)
        if (!file.exists()) return emptyList()
        return runCatching { json.decodeFromString<ManufacturerPidFile>(file.readText()).pids }
            .getOrDefault(emptyList())
    }

    /** Tutte le voci (asset + utente), verificate e non, per mostrare cosa manca. */
    fun loadJson(context: Context): List<ManufacturerPidJson> = merge(loadAssets(context), loadUser(context))

    /** Le voci utente vincono su quelle degli asset con lo stesso id; l'ordine degli asset resta. */
    fun merge(assets: List<ManufacturerPidJson>, user: List<ManufacturerPidJson>): List<ManufacturerPidJson> {
        val userById = user.associateBy { it.id }
        val assetIds = assets.map { it.id }.toSet()
        return assets.map { userById[it.id] ?: it } + user.filter { it.id !in assetIds }
    }

    /** Aggiunge o sostituisce (per id) una voce nel file utente. Da chiamare fuori dal main thread. */
    fun saveUserPid(context: Context, entry: ManufacturerPidJson) {
        val updated = loadUser(context).filter { it.id != entry.id } + entry
        writeUser(context, updated)
    }

    fun deleteUserPid(context: Context, id: String) {
        writeUser(context, loadUser(context).filter { it.id != id })
    }

    private fun writeUser(context: Context, pids: List<ManufacturerPidJson>) {
        val file = userFile(context)
        file.parentFile?.mkdirs()
        val content = json.encodeToString(
            ManufacturerPidFile.serializer(),
            ManufacturerPidFile(vehicle = "DID salvati dall'utente (DID Explorer)", pids = pids),
        )
        // Scrittura atomica: un crash a metà non lascia un JSON troncato.
        val tmp = File(file.parentFile, "$USER_FILE.tmp")
        tmp.writeText(content)
        if (!tmp.renameTo(file)) {
            file.writeText(content)
            tmp.delete()
        }
        _revision.value++
    }

    fun toDefinition(p: ManufacturerPidJson): PidDefinition {
        val formula = p.formula
        return PidDefinition(
            id = p.id,
            mode = p.mode,
            pid = p.did.uppercase(),
            header = p.header.uppercase(),
            name = if (p.verified) p.name else "${p.name} (da verificare)",
            unit = p.unit,
            minValue = p.min,
            maxValue = p.max,
            // I PID per-cilindro servono in tempo reale per il confronto iniettori.
            priority = if (p.category == "injectors") PidPriority.FAST else PidPriority.SLOW,
            category = p.category,
            cylinder = p.cylinder,
            verified = p.verified,
            decoder = { bytes -> FormulaEvaluator.evaluate(formula, bytes) },
        )
    }

    /** Solo i PID con DID reale e `verified` o `observed` diventano definizioni interrogate. */
    fun load(context: Context): List<PidDefinition> =
        loadJson(context).filter { it.isPollable }.map(::toDefinition)
}
