package it.ergin.obdscanner.injectors

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "injector_tests")
data class InjectorTestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val durationMs: Long,
    val avgRpm: Double,
    val samplesPerCylinder: Int,
    val cyl1Mean: Double,
    val cyl2Mean: Double,
    val cyl3Mean: Double,
    val cyl4Mean: Double,
    val cyl1StdDev: Double,
    val cyl2StdDev: Double,
    val cyl3StdDev: Double,
    val cyl4StdDev: Double,
    val kmAtTest: Double?,
)

@Dao
interface InjectorTestDao {
    @Insert
    suspend fun insert(test: InjectorTestEntity): Long

    @Query("SELECT * FROM injector_tests ORDER BY timestampMs DESC")
    fun getAll(): Flow<List<InjectorTestEntity>>

    @Query("SELECT * FROM injector_tests ORDER BY timestampMs DESC LIMIT 1")
    suspend fun getLast(): InjectorTestEntity?

    @Delete
    suspend fun delete(test: InjectorTestEntity)
}

class InjectorRepository(private val dao: InjectorTestDao) {
    val history: Flow<List<InjectorTestEntity>> = dao.getAll()

    /**
     * Salva solo i test con i dati di tutti e 4 i cilindri: lo storico serve a
     * confrontare i cilindri nel tempo, un test solo-giri non è confrontabile.
     * @return false se il test non è stato salvato.
     */
    suspend fun save(result: TestResult, kmAtTest: Double? = null): Boolean {
        val byCyl = result.cylinderStats.associateBy { it.cylinder }
        val c1 = byCyl[1]?.stats ?: return false
        val c2 = byCyl[2]?.stats ?: return false
        val c3 = byCyl[3]?.stats ?: return false
        val c4 = byCyl[4]?.stats ?: return false
        dao.insert(
            InjectorTestEntity(
                timestampMs = System.currentTimeMillis(),
                durationMs = result.durationMs,
                avgRpm = result.rpm?.mean ?: 0.0,
                samplesPerCylinder = listOf(c1, c2, c3, c4).minOf { it.count },
                cyl1Mean = c1.mean,
                cyl2Mean = c2.mean,
                cyl3Mean = c3.mean,
                cyl4Mean = c4.mean,
                cyl1StdDev = c1.stdDev,
                cyl2StdDev = c2.stdDev,
                cyl3StdDev = c3.stdDev,
                cyl4StdDev = c4.stdDev,
                kmAtTest = kmAtTest,
            )
        )
        return true
    }
}
