package it.ergin.obdscanner.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import it.ergin.obdscanner.data.*
import it.ergin.obdscanner.dpf.DpfSampleDao
import it.ergin.obdscanner.dpf.RegenDao
import it.ergin.obdscanner.injectors.InjectorTestDao
import it.ergin.obdscanner.trips.TripDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(context, AppDatabase::class.java, "obd_scanner.db")
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .fallbackToDestructiveMigration()
            .build()
    }

    @Provides
    fun provideSessionDao(db: AppDatabase): SessionDao = db.sessionDao()

    @Provides
    fun provideRegenDao(db: AppDatabase): RegenDao = db.regenDao()

    @Provides
    fun provideDtcHistoryDao(db: AppDatabase): DtcHistoryDao = db.dtcHistoryDao()

    @Provides
    fun provideInjectorTestDao(db: AppDatabase): InjectorTestDao = db.injectorTestDao()

    @Provides
    fun provideOilChangeDao(db: AppDatabase): OilChangeDao = db.oilChangeDao()

    @Provides
    fun provideTripDao(db: AppDatabase): TripDao = db.tripDao()

    @Provides
    fun provideDpfSampleDao(db: AppDatabase): DpfSampleDao = db.dpfSampleDao()

    @Provides
    @Singleton
    fun provideAppPreferences(@ApplicationContext context: Context): AppPreferences {
        return AppPreferences(context)
    }
}
