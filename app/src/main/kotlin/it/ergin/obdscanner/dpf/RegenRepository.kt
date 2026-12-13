package it.ergin.obdscanner.dpf

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "regen_events")
data class RegenEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMs: Long,
    val endMs: Long,
    val durationMs: Long,
    val kmDriven: Double?,
    val maxTempC: Double?,
    val sootStart: Double?,
    val sootEnd: Double?,
    val outcome: String,  // COMPLETED or INTERRUPTED
)

@Dao
interface RegenDao {
    @Insert
    suspend fun insert(event: RegenEventEntity): Long

    @Query("SELECT * FROM regen_events ORDER BY startMs DESC")
    fun getAll(): Flow<List<RegenEventEntity>>

    @Query("SELECT * FROM regen_events ORDER BY startMs DESC LIMIT 1")
    suspend fun getLast(): RegenEventEntity?

    @Delete
    suspend fun delete(event: RegenEventEntity)
}

class RegenRepository(private val dao: RegenDao) {
    val history: Flow<List<RegenEventEntity>> = dao.getAll()

    suspend fun save(
        state: RegenState,
        endMs: Long,
        kmDriven: Double? = null,
        sootStart: Double? = null,
        sootEnd: Double? = null,
    ) {
        val outcome = when (state.phase) {
            RegenPhase.COMPLETED -> RegenOutcome.COMPLETED
            else -> RegenOutcome.INTERRUPTED
        }
        dao.insert(
            RegenEventEntity(
                startMs = state.startTimeMs ?: endMs - state.durationMs,
                endMs = endMs,
                durationMs = state.durationMs,
                kmDriven = kmDriven,
                maxTempC = state.maxTempC,
                sootStart = sootStart,
                sootEnd = sootEnd,
                outcome = outcome.name,
            )
        )
    }
}
