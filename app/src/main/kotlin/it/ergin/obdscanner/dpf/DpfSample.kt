package it.ergin.obdscanner.dpf

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Campione periodico (circa 1 al minuto a motore acceso) dei dati DPF per i grafici storici.
 * I valori Ford arrivano da DID osservati ma non verificati: possono essere null.
 */
@Entity(tableName = "dpf_samples")
data class DpfSampleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val distSinceRegenKm: Double?,
    val timeSinceRegenMin: Double?,
    val distSinceDenoxKm: Double?,
    val distSinceDesoxKm: Double?,
    /** Valore della voce JSON della fuliggine (g/L con la scala /1000 ipotizzata, TODO(verify)). */
    val sootOpenRaw: Double?,
    val sootClosedRaw: Double?,
    /** Massimo EGT (sensori 1-3) dall'ultimo campione. */
    val egtMaxC: Double?,
    val deltaPKpa: Double?,
    val regenActive: Boolean,
    /** Massima temperatura substrato DPF stimata (DID Ford 0612) dall'ultimo campione. Aggiunta in v4. */
    val substrateTempMaxC: Double? = null,
)

@Dao
interface DpfSampleDao {
    @Insert
    suspend fun insert(sample: DpfSampleEntity): Long

    @Query("SELECT * FROM dpf_samples WHERE timestampMs >= :fromMs ORDER BY timestampMs")
    fun samplesSince(fromMs: Long): Flow<List<DpfSampleEntity>>

    @Query("SELECT * FROM dpf_samples WHERE distSinceRegenKm IS NOT NULL ORDER BY timestampMs DESC LIMIT 1")
    suspend fun lastWithDistance(): DpfSampleEntity?

    @Query("DELETE FROM dpf_samples WHERE timestampMs < :beforeMs")
    suspend fun deleteOlderThan(beforeMs: Long)
}
