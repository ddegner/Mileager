package com.daviddegner.mileager.core.detection

import com.daviddegner.mileager.core.model.Coordinate
import kotlinx.serialization.Serializable

/** Activity reported by the platform's activity recognition. Mirrors `MotionHint` on iOS. */
@Serializable
enum class MotionHint { STATIONARY, WALKING, RUNNING, CYCLING, AUTOMOTIVE, UNKNOWN }

/** One location fix. Times are epoch milliseconds so the detector stays platform free. */
@Serializable
data class LocationSample(
    val timestampMillis: Long,
    val latitude: Double,
    val longitude: Double,
    val horizontalAccuracyMeters: Double,
    val speedMetersPerSecond: Double? = null,
    val motionHint: MotionHint = MotionHint.UNKNOWN,
) {
    val coordinate: Coordinate get() = Coordinate(latitude, longitude)
}

/**
 * Tunables, defaulting to the iOS `DriveCaptureConfiguration.automatic` and
 * `DriveStartPolicy.balanced` values so both platforms detect drives alike.
 */
@Serializable
data class DetectorConfig(
    val minimumStartSpeedMetersPerSecond: Double = 2.0,
    val minimumStartDurationSeconds: Long = 25,
    val assistedStartSpeedMetersPerSecond: Double = 1.5,
    val assistedStartDurationSeconds: Long = 10,
    val minimumCandidateDisplacementMeters: Double = 75.0,
    val unconfirmedCandidateTimeoutSeconds: Long = 300,
    val candidateEvidenceGapSeconds: Long = 120,
    val stationarySpeedMetersPerSecond: Double = 1.2,
    /** Pedestrian-hinted fixes faster than this are treated as ambiguous, not as walking away. */
    val pedestrianMaximumSpeedMetersPerSecond: Double = 3.0,
    val stopTimeoutSeconds: Long = 180,
    /** Silence (no fixes at all) this long while recording means the drive already ended. */
    val minimumSilentStopGapSeconds: Long = 10 * 60,
    val pedestrianExitTimeoutSeconds: Long = 90,
    val hardParkingGraceSeconds: Long = 20,
    val maxHorizontalAccuracyMeters: Double = 65.0,
    val maxLocationAgeSeconds: Long = 90,
    val maxSegmentSpeedMetersPerSecond: Double = 60.0,
    val parkedAnchorRadiusMeters: Double = 250.0,
    val parkedAnchorMaxAccuracyMeters: Double = 30.0,
    val parkedAnchorMaxAgeSeconds: Long = 12 * 60 * 60,
    val routeSimplificationToleranceMeters: Double = 8.0,
)

@Serializable
enum class DetectorPhase { IDLE, CANDIDATE, RECORDING }

/** Everything the detector needs to resume after process death. */
@Serializable
data class DetectorState(
    val phase: DetectorPhase = DetectorPhase.IDLE,
    val tripId: String? = null,
    val candidateStartedAtMillis: Long? = null,
    val firstMovementAtMillis: Long? = null,
    val lastVehicleEvidenceAtMillis: Long? = null,
    val samples: List<LocationSample> = emptyList(),
    val lastMovingAtMillis: Long? = null,
    val stopDueAtMillis: Long? = null,
    val parkingSample: LocationSample? = null,
    val lastAcceptedSample: LocationSample? = null,
    val pendingImpossibleSample: LocationSample? = null,
    val parkedAnchor: LocationSample? = null,
    val usedParkedAnchor: Boolean = false,
    val vehicleSignalAtMillis: Long? = null,
    val vehicleConnected: Boolean = false,
    val attentionReasons: List<String> = emptyList(),
)

sealed interface DetectorEvent {
    /** [receivedAtMillis] is when the app received the fix; used to reject stale deliveries. */
    data class Location(val sample: LocationSample, val receivedAtMillis: Long = sample.timestampMillis) : DetectorEvent

    /** Activity recognition transition, e.g. entering or leaving a vehicle. */
    data class Motion(val hint: MotionHint, val atMillis: Long) : DetectorEvent

    /** A trusted vehicle (Bluetooth/car audio) connected or disconnected. */
    data class VehicleConnection(val connected: Boolean, val atMillis: Long) : DetectorEvent

    /** Periodic clock tick so deadlines fire even when no fixes arrive. */
    data class Tick(val nowMillis: Long) : DetectorEvent

    /** The user ended the current drive by hand. */
    data class EndDrive(val atMillis: Long) : DetectorEvent

    /** The user discarded the current drive or candidate. */
    data object Discard : DetectorEvent
}

/** A finished drive ready to persist. */
data class TripDraft(
    val id: String,
    val startAtMillis: Long,
    val endAtMillis: Long,
    val route: List<Coordinate>,
    val distanceMeters: Double,
    val sampleCount: Int,
    val attentionReasons: List<String>,
)

sealed interface DetectorOutput {
    data class Ignored(val reason: String) : DetectorOutput
    data class CandidateStarted(val atMillis: Long) : DetectorOutput
    data class CandidateRejected(val reason: String) : DetectorOutput
    data class TripStarted(val atMillis: Long) : DetectorOutput
    data class TripUpdated(val sampleCount: Int, val distanceMeters: Double) : DetectorOutput
    data class StopDeadlineChanged(val atMillis: Long?) : DetectorOutput
    data class TripCompleted(val draft: TripDraft) : DetectorOutput
    data class TripDiscarded(val reason: String) : DetectorOutput
}
