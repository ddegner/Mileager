package com.daviddegner.mileager.tracking

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Seam over [TrackingController] so view models can be tested without Play services. */
interface TrackingScheduler {
    fun readiness(): TrackingReadiness
    suspend fun sync(enabled: Boolean)
}

@Module
@InstallIn(SingletonComponent::class)
interface TrackingModule {
    @Binds
    fun trackingScheduler(impl: TrackingController): TrackingScheduler
}
