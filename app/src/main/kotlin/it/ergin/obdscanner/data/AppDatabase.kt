package it.ergin.obdscanner.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import it.ergin.obdscanner.dpf.DpfSampleDao
import it.ergin.obdscanner.dpf.DpfSampleEntity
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
        DpfSampleEntity::class,
    ],
    // v2: trips (MIGRATION_1_2). v3: dpf_samples (MIGRATION_2_3). v4: temperatura substrato DPF (MIGRATION_3_4).
    version = 4,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun regenDao(): RegenDao
    abstract fun dtcHistoryDao(): DtcHistoryDao
    abstract fun injectorTestDao(): InjectorTestDao
    abstract fun oilChangeDao(): OilChangeDao
    abstract fun tripDao(): TripDao
    abstract fun dpfSampleDao(): DpfSampleDao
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

/** v2 → v3: campioni DPF per i grafici storici. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `dpf_samples` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `timestampMs` INTEGER NOT NULL, " +
                "`distSinceRegenKm` REAL, `timeSinceRegenMin` REAL, `distSinceDenoxKm` REAL, " +
                "`distSinceDesoxKm` REAL, `sootOpenRaw` REAL, `sootClosedRaw` REAL, `egtMaxC` REAL, " +
                "`deltaPKpa` REAL, `regenActive` INTEGER NOT NULL)"
        )
    }
}

/** v3 → v4: massima temperatura substrato DPF nei campioni storici. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `dpf_samples` ADD COLUMN `substrateTempMaxC` REAL")
    }
}
