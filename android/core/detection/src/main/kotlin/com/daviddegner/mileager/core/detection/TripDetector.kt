package com.daviddegner.mileager.core.detection

import com.daviddegner.mileager.core.model.Coordinate
import com.daviddegner.mileager.core.model.GeoMath
import com.daviddegner.mileager.core.model.TripReviewPolicy
import java.util.UUID

/**
 * A deterministic, replayable drive detector: Idle -> Candidate -> Recording -> Idle.
 *
 * This is a deliberately smaller port of the iOS `DriveCaptureReducer`. It keeps the
 * same thresholds and the same core decisions (sample filtering, impossible-jump
 * rejection, candidate confirmation, stop and pedestrian-exit deadlines, parked-start
 * anchoring) but leaves out iOS-only signals such as Shortcuts automations and
 * Live Activities. All state lives in [state], which is serializable so a foreground
 * service can checkpoint it and resume after process death.
 */
class TripDetector(
    val config: DetectorConfig = DetectorConfig(),
    initialState: DetectorState = DetectorState(),
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
) {
    var state: DetectorState = initialState
        private set

    private enum class SampleKind { VEHICLE, STATIONARY, PEDESTRIAN, UNKNOWN }

    fun handle(event: DetectorEvent): List<DetectorOutput> = when (event) {
        is DetectorEvent.Location -> ingest(event.sample, event.receivedAtMillis)
        is DetectorEvent.Motion -> handleMotion(event.hint, event.atMillis)
        is DetectorEvent.VehicleConnection -> handleVehicleConnection(event.connected, event.atMillis)
        is DetectorEvent.Tick -> handleTick(event.nowMillis)
        is DetectorEvent.EndDrive -> endDrive(event.atMillis)
        DetectorEvent.Discard -> discard()
    }

    // region Location ingestion

    private fun ingest(sample: LocationSample, receivedAtMillis: Long): List<DetectorOutput> {
        rejectionReason(sample, receivedAtMillis)?.let { return listOf(DetectorOutput.Ignored(it)) }
        if (isImpossibleJump(sample)) {
            if (state.phase == DetectorPhase.RECORDING) addAttention(IMPOSSIBLE_JUMP_REASON)
            return listOf(DetectorOutput.Ignored(IMPOSSIBLE_JUMP_REASON))
        }
        val kind = classify(sample)
        state = state.copy(lastAcceptedSample = sample, pendingImpossibleSample = null)
        return when (state.phase) {
            DetectorPhase.IDLE -> ingestIdle(sample, kind)
            DetectorPhase.CANDIDATE -> ingestCandidate(sample, kind)
            DetectorPhase.RECORDING -> ingestRecording(sample, kind)
        }
    }

    private fun rejectionReason(sample: LocationSample, receivedAtMillis: Long): String? {
        val accuracy = sample.horizontalAccuracyMeters
        return when {
            !sample.latitude.isFinite() || !sample.longitude.isFinite() -> "Invalid coordinate"
            accuracy < 0 || accuracy > config.maxHorizontalAccuracyMeters -> "Low accuracy"
            receivedAtMillis - sample.timestampMillis > config.maxLocationAgeSeconds * 1000 -> "Stale location"
            state.lastAcceptedSample?.let { sample.timestampMillis <= it.timestampMillis } == true -> "Out of order"
            else -> null
        }
    }

    /**
     * A fix implying travel faster than [DetectorConfig.maxSegmentSpeedMetersPerSecond] is a
     * teleport only when it moved farther than the two fixes' combined accuracy. A second
     * fix consistent with the outlier means the device really relocated, so it is accepted.
     */
    private fun isImpossibleJump(sample: LocationSample): Boolean {
        val previous = state.lastAcceptedSample ?: return false
        if (!jumps(previous, sample)) {
            return false
        }
        val pending = state.pendingImpossibleSample
        if (pending != null && !jumps(pending, sample)) {
            state = state.copy(lastAcceptedSample = pending, pendingImpossibleSample = null)
            return false
        }
        state = state.copy(pendingImpossibleSample = sample)
        return true
    }

    private fun jumps(from: LocationSample, to: LocationSample): Boolean {
        val elapsed = (to.timestampMillis - from.timestampMillis) / 1000.0
        if (elapsed <= 0) return false
        val displacement = GeoMath.distanceMeters(from.coordinate, to.coordinate)
        val accuracyFloor = from.horizontalAccuracyMeters.coerceAtLeast(0.0) + to.horizontalAccuracyMeters.coerceAtLeast(0.0)
        return displacement / elapsed > config.maxSegmentSpeedMetersPerSecond && displacement > accuracyFloor
    }

    private fun effectiveSpeed(sample: LocationSample): Double? {
        sample.speedMetersPerSecond?.takeIf { it >= 0 }?.let { return it }
        val previous = state.lastAcceptedSample ?: return null
        val elapsed = (sample.timestampMillis - previous.timestampMillis) / 1000.0
        // Consumer GPS cannot resolve speed over less than a second of baseline.
        if (elapsed < 1.0) return null
        return GeoMath.distanceMeters(previous.coordinate, sample.coordinate) / elapsed
    }

    private fun classify(sample: LocationSample): SampleKind {
        val speed = effectiveSpeed(sample)
        return when (sample.motionHint) {
            MotionHint.AUTOMOTIVE -> SampleKind.VEHICLE
            MotionHint.WALKING, MotionHint.RUNNING, MotionHint.CYCLING ->
                if (speed != null && speed > config.pedestrianMaximumSpeedMetersPerSecond) SampleKind.UNKNOWN else SampleKind.PEDESTRIAN
            MotionHint.STATIONARY ->
                if (speed != null && speed >= config.minimumStartSpeedMetersPerSecond) SampleKind.UNKNOWN else SampleKind.STATIONARY
            MotionHint.UNKNOWN -> when {
                speed == null -> SampleKind.UNKNOWN
                speed >= startSpeedThreshold() -> SampleKind.VEHICLE
                speed <= config.stationarySpeedMetersPerSecond -> SampleKind.STATIONARY
                else -> SampleKind.UNKNOWN
            }
        }
    }

    private fun hasVehicleAssist(atMillis: Long): Boolean {
        if (state.vehicleConnected) return true
        val signalAt = state.vehicleSignalAtMillis ?: return false
        return atMillis - signalAt <= config.unconfirmedCandidateTimeoutSeconds * 1000
    }

    private fun startSpeedThreshold(): Double =
        if (state.vehicleConnected || state.vehicleSignalAtMillis != null) {
            config.assistedStartSpeedMetersPerSecond
        } else {
            config.minimumStartSpeedMetersPerSecond
        }

    // endregion

    // region Idle and candidate

    private fun ingestIdle(sample: LocationSample, kind: SampleKind): List<DetectorOutput> {
        if (kind != SampleKind.VEHICLE) {
            rememberParkedAnchor(sample, kind)
            return listOf(DetectorOutput.Ignored(NO_DRIVING_SIGNAL))
        }
        state = state.copy(
            phase = DetectorPhase.CANDIDATE,
            tripId = idFactory(),
            candidateStartedAtMillis = sample.timestampMillis,
            firstMovementAtMillis = sample.timestampMillis,
            lastVehicleEvidenceAtMillis = sample.timestampMillis,
            samples = listOf(sample),
            attentionReasons = emptyList(),
        )
        return listOf(DetectorOutput.CandidateStarted(sample.timestampMillis)) + maybeConfirmCandidate(sample.timestampMillis)
    }

    private fun rememberParkedAnchor(sample: LocationSample, kind: SampleKind) {
        if (kind == SampleKind.STATIONARY && sample.horizontalAccuracyMeters <= config.parkedAnchorMaxAccuracyMeters) {
            state = state.copy(parkedAnchor = sample)
        }
    }

    private fun ingestCandidate(sample: LocationSample, kind: SampleKind): List<DetectorOutput> {
        expireCandidateIfNeeded(sample.timestampMillis)?.let { rejection ->
            return rejection + ingestIdle(sample, kind)
        }
        state = state.copy(
            samples = state.samples + sample,
            lastVehicleEvidenceAtMillis = if (kind == SampleKind.VEHICLE) sample.timestampMillis else state.lastVehicleEvidenceAtMillis,
        )
        return maybeConfirmCandidate(sample.timestampMillis)
    }

    private fun maybeConfirmCandidate(nowMillis: Long): List<DetectorOutput> {
        val first = state.firstMovementAtMillis ?: return emptyList()
        val lastEvidence = state.lastVehicleEvidenceAtMillis ?: return emptyList()
        val requiredSeconds = if (hasVehicleAssist(nowMillis)) config.assistedStartDurationSeconds else config.minimumStartDurationSeconds
        val samples = state.samples
        val displacement = GeoMath.distanceMeters(samples.first().coordinate, samples.last().coordinate)
        val longEnough = (lastEvidence - first) >= requiredSeconds * 1000
        val farEnough = displacement >= config.minimumCandidateDisplacementMeters || hasVehicleAssist(nowMillis)
        return if (longEnough && farEnough) beginRecording() else emptyList()
    }

    private fun expireCandidateIfNeeded(nowMillis: Long): List<DetectorOutput>? {
        if (state.phase != DetectorPhase.CANDIDATE) return null
        val startedAt = state.candidateStartedAtMillis ?: return null
        val lastEvidence = state.lastVehicleEvidenceAtMillis ?: startedAt
        val expired = nowMillis - startedAt > config.unconfirmedCandidateTimeoutSeconds * 1000 ||
            nowMillis - lastEvidence > config.candidateEvidenceGapSeconds * 1000
        if (!expired) return null
        resetToIdle()
        return listOf(DetectorOutput.CandidateRejected(CANDIDATE_EXPIRED))
    }

    private fun beginRecording(): List<DetectorOutput> {
        val startAt = state.candidateStartedAtMillis ?: state.samples.first().timestampMillis
        val anchor = state.parkedAnchor?.takeIf { isUsableParkedAnchor(it, state.samples.first()) }
        val samples = if (anchor != null) listOf(anchor.copy(timestampMillis = startAt - 1)) + state.samples else state.samples
        state = state.copy(
            phase = DetectorPhase.RECORDING,
            samples = samples,
            lastMovingAtMillis = state.lastVehicleEvidenceAtMillis,
            stopDueAtMillis = null,
            parkingSample = null,
            parkedAnchor = null,
            usedParkedAnchor = anchor != null,
            attentionReasons = if (anchor != null) listOf(TripReviewPolicy.INFERRED_START_ATTENTION_REASON) else emptyList(),
        )
        return listOf(DetectorOutput.TripStarted(startAt), updated())
    }

    private fun isUsableParkedAnchor(anchor: LocationSample, firstMoving: LocationSample): Boolean {
        val age = firstMoving.timestampMillis - anchor.timestampMillis
        return age in 0..(config.parkedAnchorMaxAgeSeconds * 1000) &&
            GeoMath.distanceMeters(anchor.coordinate, firstMoving.coordinate) <= config.parkedAnchorRadiusMeters
    }

    // endregion

    // region Recording

    private fun ingestRecording(sample: LocationSample, kind: SampleKind): List<DetectorOutput> {
        val lastMovingAt = state.lastMovingAtMillis ?: sample.timestampMillis

        // A deadline that passed before this fix arrived ends the drive first.
        state.stopDueAtMillis?.let { due ->
            if (sample.timestampMillis >= due) {
                if (kind == SampleKind.STATIONARY && state.parkingSample == null) {
                    state = state.copy(parkingSample = sample)
                }
                return completeRecording(due) + ingestIdle(sample, kind)
            }
        }
        // A long silent gap followed by driving is a new drive, not a continuation.
        val lastFixAt = state.samples.lastOrNull()?.timestampMillis ?: lastMovingAt
        if (kind == SampleKind.VEHICLE && sample.timestampMillis - lastFixAt > config.minimumSilentStopGapSeconds * 1000) {
            return completeRecording(lastMovingAt + config.stopTimeoutSeconds * 1000) + ingestIdle(sample, kind)
        }

        return when (kind) {
            SampleKind.VEHICLE -> {
                state = state.copy(
                    samples = state.samples + sample,
                    lastMovingAtMillis = sample.timestampMillis,
                    parkingSample = null,
                )
                val outputs = mutableListOf<DetectorOutput>()
                if (state.stopDueAtMillis != null) {
                    state = state.copy(stopDueAtMillis = null)
                    outputs += DetectorOutput.StopDeadlineChanged(null)
                }
                outputs + updated()
            }
            SampleKind.STATIONARY, SampleKind.PEDESTRIAN -> {
                if (kind == SampleKind.STATIONARY && state.parkingSample == null) {
                    state = state.copy(parkingSample = sample)
                }
                val timeout = if (kind == SampleKind.PEDESTRIAN) config.pedestrianExitTimeoutSeconds else config.stopTimeoutSeconds
                scheduleStop(lastMovingAt + timeout * 1000, sample.timestampMillis)
            }
            SampleKind.UNKNOWN -> {
                state = state.copy(samples = state.samples + sample)
                listOf(updated())
            }
        }
    }

    /** Moves the stop deadline earlier (never later) and completes if it already passed. */
    private fun scheduleStop(dueMillis: Long, nowMillis: Long): List<DetectorOutput> {
        val current = state.stopDueAtMillis
        val due = if (current == null) dueMillis else minOf(current, dueMillis)
        if (nowMillis >= due) return completeRecording(due)
        if (due == current) return emptyList()
        state = state.copy(stopDueAtMillis = due)
        return listOf(DetectorOutput.StopDeadlineChanged(due))
    }

    private fun handleMotion(hint: MotionHint, atMillis: Long): List<DetectorOutput> {
        if (hint == MotionHint.AUTOMOTIVE) {
            state = state.copy(vehicleSignalAtMillis = atMillis)
            return emptyList()
        }
        state = state.copy(vehicleSignalAtMillis = null)
        if (state.phase != DetectorPhase.RECORDING) return emptyList()
        val lastMovingAt = state.lastMovingAtMillis ?: atMillis
        return when (hint) {
            MotionHint.WALKING, MotionHint.RUNNING, MotionHint.CYCLING ->
                scheduleStop(lastMovingAt + config.pedestrianExitTimeoutSeconds * 1000, atMillis)
            MotionHint.STATIONARY -> scheduleStop(lastMovingAt + config.stopTimeoutSeconds * 1000, atMillis)
            else -> emptyList()
        }
    }

    private fun handleVehicleConnection(connected: Boolean, atMillis: Long): List<DetectorOutput> {
        state = state.copy(vehicleConnected = connected)
        if (connected || state.phase != DetectorPhase.RECORDING) return emptyList()
        // Disconnecting from the car is hard parking evidence: end shortly after.
        return scheduleStop(atMillis + config.hardParkingGraceSeconds * 1000, atMillis)
    }

    private fun handleTick(nowMillis: Long): List<DetectorOutput> = when (state.phase) {
        DetectorPhase.IDLE -> emptyList()
        DetectorPhase.CANDIDATE -> expireCandidateIfNeeded(nowMillis) ?: emptyList()
        DetectorPhase.RECORDING -> {
            val due = state.stopDueAtMillis
            val lastMovingAt = state.lastMovingAtMillis
            when {
                due != null && nowMillis >= due -> completeRecording(due)
                // No fixes at all for the silent-stop gap: the phone went quiet while parked.
                due == null && lastMovingAt != null && nowMillis - lastMovingAt >= config.minimumSilentStopGapSeconds * 1000 ->
                    completeRecording(lastMovingAt + config.stopTimeoutSeconds * 1000)
                else -> emptyList()
            }
        }
    }

    private fun endDrive(atMillis: Long): List<DetectorOutput> = when (state.phase) {
        DetectorPhase.RECORDING -> completeRecording(atMillis)
        DetectorPhase.CANDIDATE -> discard()
        DetectorPhase.IDLE -> emptyList()
    }

    private fun discard(): List<DetectorOutput> {
        if (state.phase == DetectorPhase.IDLE) return emptyList()
        resetToIdle()
        return listOf(DetectorOutput.TripDiscarded(DISCARDED_BY_USER))
    }

    private fun completeRecording(requestedEndMillis: Long): List<DetectorOutput> {
        val startAt = state.candidateStartedAtMillis ?: state.samples.firstOrNull()?.timestampMillis ?: requestedEndMillis
        val endAt = maxOf(requestedEndMillis, startAt)
        val route = buildList {
            addAll(state.samples.filter { it.timestampMillis <= endAt })
            // The first stationary fix after the last movement is where the car parked,
            // even when it arrived after the stop deadline.
            state.parkingSample?.let { add(it.copy(timestampMillis = minOf(it.timestampMillis, endAt))) }
        }.sortedBy { it.timestampMillis }
        val distance = routeDistanceMeters(route)
        val id = state.tripId ?: idFactory()
        val reasons = state.attentionReasons
        resetToIdle()
        if (route.size < 2 || distance <= 0) {
            return listOf(DetectorOutput.TripDiscarded(EMPTY_TRIP))
        }
        val simplified = GeoMath.simplify(route.map { it.coordinate }, config.routeSimplificationToleranceMeters)
        return listOf(
            DetectorOutput.TripCompleted(
                TripDraft(
                    id = id,
                    startAtMillis = startAt,
                    endAtMillis = endAt,
                    route = simplified,
                    distanceMeters = distance,
                    sampleCount = route.size,
                    attentionReasons = reasons,
                ),
            ),
        )
    }

    /** Sums accepted segments, skipping any that imply an impossible speed. */
    fun routeDistanceMeters(samples: List<LocationSample>): Double =
        samples.filter { it.horizontalAccuracyMeters <= config.maxHorizontalAccuracyMeters }
            .zipWithNext()
            .sumOf { (a, b) ->
                val meters = GeoMath.distanceMeters(a.coordinate, b.coordinate)
                val seconds = (b.timestampMillis - a.timestampMillis) / 1000.0
                if (seconds > 0 && meters / seconds > config.maxSegmentSpeedMetersPerSecond) 0.0 else meters
            }

    private fun resetToIdle() {
        state = DetectorState(
            lastAcceptedSample = state.lastAcceptedSample,
            parkedAnchor = state.parkingSample ?: state.parkedAnchor.takeIf { state.phase == DetectorPhase.CANDIDATE },
            vehicleConnected = state.vehicleConnected,
            vehicleSignalAtMillis = state.vehicleSignalAtMillis,
        )
    }

    private fun addAttention(reason: String) {
        if (reason !in state.attentionReasons) state = state.copy(attentionReasons = state.attentionReasons + reason)
    }

    private fun updated(): DetectorOutput =
        DetectorOutput.TripUpdated(state.samples.size, routeDistanceMeters(state.samples))

    /** The route recorded so far, for a live in-progress display. */
    fun currentRoute(): List<Coordinate> = state.samples.map { it.coordinate }

    companion object {
        const val IMPOSSIBLE_JUMP_REASON = "Impossible GPS jump"
        const val NO_DRIVING_SIGNAL = "No driving signal"
        const val CANDIDATE_EXPIRED = "Candidate expired without confirmation"
        const val EMPTY_TRIP = "Recording had too little movement to keep"
        const val DISCARDED_BY_USER = "Discarded by user"
    }
}
