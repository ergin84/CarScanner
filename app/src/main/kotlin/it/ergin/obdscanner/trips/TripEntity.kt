package it.ergin.obdscanner.trips

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/** Un viaggio (motore acceso → spento). Valori stimati dall'app integrando i PID. */
@Entity(tableName = "trips")
data class TripEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long?,
    val vin: String?,
    val startMs: Long,
    val endMs: Long,
    val distanceKm: Double,
    val fuelLiters: Double?,
    val drivingMs: Long,
    val idleMs: Long,
    val maxSpeedKmh: Double,
) {
    companion object {
        fun from(totals: TripTotals, sessionId: Long?, vin: String?, id: Long = 0) = TripEntity(
            id = id,
            sessionId = sessionId,
            vin = vin,
            startMs = totals.startMs,
            endMs = totals.endMs,
            distanceKm = totals.distanceKm,
            fuelLiters = totals.fuelLiters,
            drivingMs = totals.drivingMs,
            idleMs = totals.idleMs,
            maxSpeedKmh = totals.maxSpeedKmh,
        )
    }
}

@Dao
interface TripDao {
    @Insert
    suspend fun insert(trip: TripEntity): Long

    @Update
    suspend fun update(trip: TripEntity)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM trips WHERE startMs >= :fromMs")
    suspend fun deleteSince(fromMs: Long)

    @Query("SELECT * FROM trips WHERE startMs >= :fromMs ORDER BY startMs DESC")
    fun observeSince(fromMs: Long): Flow<List<TripEntity>>
}
