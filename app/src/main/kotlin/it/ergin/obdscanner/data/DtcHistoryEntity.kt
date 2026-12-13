package it.ergin.obdscanner.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "dtc_history")
data class DtcHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val timestampMs: Long,
    val code: String,
    val type: String,
    val description: String?,
)

@Dao
interface DtcHistoryDao {
    @Insert
    suspend fun insert(entity: DtcHistoryEntity): Long

    @Query("SELECT * FROM dtc_history ORDER BY timestampMs DESC")
    fun getAll(): Flow<List<DtcHistoryEntity>>

    @Query("SELECT * FROM dtc_history WHERE sessionId = :sessionId")
    suspend fun getForSession(sessionId: Long): List<DtcHistoryEntity>

    @Delete
    suspend fun delete(entity: DtcHistoryEntity)
}
