package com.daviddegner.mileager.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.daviddegner.mileager.core.data.db.MileagerDatabase
import com.daviddegner.mileager.core.data.db.TripDao
import com.daviddegner.mileager.core.data.repository.ActiveDriveStore
import com.daviddegner.mileager.core.data.repository.DriveCheckpointStore
import com.daviddegner.mileager.core.data.repository.OfflineTripRepository
import com.daviddegner.mileager.core.data.repository.TripRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataProvidesModule {
    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): MileagerDatabase =
        Room.databaseBuilder(context, MileagerDatabase::class.java, MileagerDatabase.NAME).build()

    @Provides
    fun tripDao(database: MileagerDatabase): TripDao = database.tripDao()

    @Provides
    @Singleton
    fun preferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("user_preferences") }

    @Provides
    fun clock(): Clock = Clock.systemDefaultZone()
}

@Module
@InstallIn(SingletonComponent::class)
interface DataBindsModule {
    @Binds
    fun tripRepository(impl: OfflineTripRepository): TripRepository

    @Binds
    fun driveCheckpointStore(impl: ActiveDriveStore): DriveCheckpointStore
}
