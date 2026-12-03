package com.daviddegner.mileager.tracking

import com.daviddegner.mileager.core.data.repository.DriveCheckpointStore
import com.daviddegner.mileager.core.data.repository.TripRepository
import com.daviddegner.mileager.core.detection.DetectorEvent
import com.daviddegner.mileager.core.detection.DetectorOutput
import com.daviddegner.mileager.core.detection.DetectorPhase
import com.daviddegner.mileager.core.detection.TripDetector
import com.daviddegner.mileager.core.model.Trip
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Glue between platform events and the pure [TripDetector]: serializes events,
 * checkpoints detector state after each one, persists finished drives, and
 * publishes [DriveStatus]. Free of Android framework types so it is unit tested
 * on the JVM; [TrackingService] is a thin shell around it.
 */
class DriveSession @Inject constructor(
    private val checkpoints: DriveCheckpointStore,
    private val trips: TripRepository,
    private val statusHolder: DriveStatusHolder,
) {
    private val mutex = Mutex()
    private var detector = TripDetector()

    /** Called after a drive is saved, e.g. to schedule address lookup. */
    var onTripSaved: (Trip) -> Unit = {}

    val phase: DetectorPhase get() = detector.state.phase

    suspend fun restore() = mutex.withLock {
        checkpoints.load()?.let { detector = TripDetector(initialState = it) }
        publishStatus()
    }

    suspend fun handle(event: DetectorEvent): List<DetectorOutput> = mutex.withLock {
        val outputs = detector.handle(event)
        for (output in outputs) {
            if (output is DetectorOutput.TripCompleted) {
                onTripSaved(trips.saveDetectedTrip(output.draft))
            }
        }
        checkpoints.save(detector.state)
        publishStatus()
        outputs
    }

    /** Marks the session as stopped so the UI shows the waiting state. */
    fun stopped() = statusHolder.update(DriveStatus.Waiting)

    private fun publishStatus() {
        val state = detector.state
        statusHolder.update(
            when (state.phase) {
                DetectorPhase.IDLE, DetectorPhase.CANDIDATE -> DriveStatus.Detecting
                DetectorPhase.RECORDING -> DriveStatus.Recording(
                    startedAt = Instant.ofEpochMilli(state.candidateStartedAtMillis ?: state.samples.first().timestampMillis),
                    distanceMeters = detector.routeDistanceMeters(state.samples),
                )
            },
        )
    }
}
