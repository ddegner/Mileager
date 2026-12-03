package com.daviddegner.mileager.tracking

import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the tracker is doing right now, for the UI and the notification. */
sealed interface DriveStatus {
    /** The tracking service is not running; the app waits for a driving transition. */
    data object Waiting : DriveStatus

    /** The service is running and evaluating whether movement is a drive. */
    data object Detecting : DriveStatus

    data class Recording(val startedAt: Instant, val distanceMeters: Double) : DriveStatus
}

/** In-process holder for [DriveStatus]. The tracking service is its only writer. */
@Singleton
class DriveStatusHolder @Inject constructor() {
    private val _status = MutableStateFlow<DriveStatus>(DriveStatus.Waiting)
    val status: StateFlow<DriveStatus> = _status.asStateFlow()

    fun update(status: DriveStatus) {
        _status.value = status
    }
}
