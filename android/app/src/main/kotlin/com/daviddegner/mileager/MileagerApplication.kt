package com.daviddegner.mileager

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.tracking.TrackingNotifications
import com.daviddegner.mileager.tracking.TrackingScheduler
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class MileagerApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var preferences: PreferencesRepository
    @Inject lateinit var trackingScheduler: TrackingScheduler

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        TrackingNotifications.createChannels(this)
        // One place keeps the activity-recognition subscription in step with the setting.
        applicationScope.launch {
            preferences.preferences.map { it.automaticTrackingEnabled }.distinctUntilChanged()
                .collect { enabled -> trackingScheduler.sync(enabled) }
        }
    }
}
