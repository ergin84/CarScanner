package it.ergin.obdscanner.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import it.ergin.obdscanner.dpf.RegenDao
import it.ergin.obdscanner.dpf.RegenEventEntity
import it.ergin.obdscanner.injectors.InjectorTestDao
import it.ergin.obdscanner.injectors.InjectorTestEntity
import it.ergin.obdscanner.trips.TripDao
import it.ergin.obdscanner.trips.TripEntity

@Database(
    entities = [
        SessionEntity::class,
        RegenEventEntity::class,
        DtcHistoryEntity::class,
        InjectorTestEntity::class,
        OilChangeEntity::class,
        TripEntity::class,
    ],
    // v2: tabella trips (statistiche), vedi MIGRATION_1_2.
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun regenDao(): RegenDao
    abstract fun dtcHistoryDao(): DtcHistoryDao
    abstract fun injectorTestDao(): InjectorTestDao
    abstract fun oilChangeDao(): OilChangeDao
    abstract fun tripDao(): TripDao
}

/** v1 → v2: aggiunge la tabella dei viaggi senza perdere sessioni e storico. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `trips` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER, `vin` TEXT, " +
                "`startMs` INTEGER NOT NULL, `endMs` INTEGER NOT NULL, `distanceKm` REAL NOT NULL, " +
                "`fuelLiters` REAL, `drivingMs` INTEGER NOT NULL, `idleMs` INTEGER NOT NULL, " +
                "`maxSpeedKmh` REAL NOT NULL)"
        )
    }
}
