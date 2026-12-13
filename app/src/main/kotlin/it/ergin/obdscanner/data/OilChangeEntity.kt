package it.ergin.obdscanner.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "oil_changes")
data class OilChangeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dateMs: Long,
    val kmAtChange: Double,
    val oilSpec: String?,
    val workshop: String?,
    val notes: String?,
)

@Dao
interface OilChangeDao {
    @Insert
    suspend fun insert(entity: OilChangeEntity): Long

    @Update
    suspend fun update(entity: OilChangeEntity)

    @Query("SELECT * FROM oil_changes ORDER BY dateMs DESC")
    fun getAll(): Flow<List<OilChangeEntity>>

    @Query("SELECT * FROM oil_changes ORDER BY dateMs DESC LIMIT 1")
    suspend fun getLast(): OilChangeEntity?

    @Delete
    suspend fun delete(entity: OilChangeEntity)
}
