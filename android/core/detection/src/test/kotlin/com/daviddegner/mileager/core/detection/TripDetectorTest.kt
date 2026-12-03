package com.daviddegner.mileager.core.detection

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripDetectorTest {
    private val t0 = millis("2026-06-01T09:00:00Z")
    private val metersPerDegreeLat = 111_195.0

    /** A fix [seconds] after t0, [northMeters] north of the origin. */
    private fun fix(
        seconds: Long,
        northMeters: Double,
        speed: Double? = null,
        hint: MotionHint = MotionHint.UNKNOWN,
        accuracy: Double = 8.0,
    ) = LocationSample(t0 + seconds * 1000, 42.0 + northMeters / metersPerDegreeLat, -71.0, accuracy, speed, hint)

    private fun drive(seconds: LongRange, step: Long = 10, speed: Double = 12.0, startMeters: Double = 0.0) =
        seconds.step(step).map { fix(it, startMeters + (it - seconds.first) * speed, speed) }

    @Test fun walkingNeverStartsADrive() {
        val detector = TripDetector()
        val walk = (0L..600L step 10).map { fix(it, it * 1.4, 1.4, MotionHint.WALKING) }
        walk.forEach { detector.handle(DetectorEvent.Location(it)) }
        assertEquals(DetectorPhase.IDLE, detector.state.phase)
    }

    @Test fun drivingConfirmsAfterMinimumDurationAndDisplacement() {
        val detector = TripDetector()
        val outputs = drive(0L..30L).flatMap { detector.handle(DetectorEvent.Location(it)) }
        assertTrue(outputs.first() is DetectorOutput.CandidateStarted)
        val started = outputs.filterIsInstance<DetectorOutput.TripStarted>().single()
        assertEquals(t0, started.atMillis)
        assertEquals(DetectorPhase.RECORDING, detector.state.phase)
    }

    @Test fun briefSpeedBlipExpiresAsCandidate() {
        val detector = TripDetector()
        detector.handle(DetectorEvent.Location(fix(0, 0.0, 3.0)))
        assertEquals(DetectorPhase.CANDIDATE, detector.state.phase)
        val outputs = detector.handle(DetectorEvent.Tick(t0 + 200_000))
        assertTrue(outputs.single() is DetectorOutput.CandidateRejected)
        assertEquals(DetectorPhase.IDLE, detector.state.phase)
    }

    @Test fun vehicleConnectionShortensConfirmation() {
        val detector = TripDetector()
        detector.handle(DetectorEvent.VehicleConnection(connected = true, atMillis = t0))
        listOf(fix(0, 0.0, 1.6), fix(10, 16.0, 1.6)).forEach { detector.handle(DetectorEvent.Location(it)) }
        assertEquals(DetectorPhase.RECORDING, detector.state.phase)
    }

    @Test fun trafficLightDoesNotSplitTheDrive() {
        val detector = TripDetector()
        val first = drive(0L..120L)
        val stopped = (130L..220L step 10).map { fix(it, 1_440.0, 0.0, MotionHint.STATIONARY) }
        val second = drive(230L..400L, startMeters = 1_440.0)
        val trips = detector.replay(first + stopped + second)
        assertTrue(trips.isEmpty())
        assertEquals(DetectorPhase.RECORDING, detector.state.phase)
        assertNull(detector.state.stopDueAtMillis)
    }

    @Test fun parkingCompletesOnTickWhenNoMoreFixesArrive() {
        val detector = TripDetector()
        detector.replay(drive(0L..300L) + fix(310, 3_600.0, 0.0, MotionHint.STATIONARY))
        assertEquals(t0 + 480_000, detector.state.stopDueAtMillis)
        assertTrue(detector.handle(DetectorEvent.Tick(t0 + 400_000)).isEmpty())
        val draft = detector.handle(DetectorEvent.Tick(t0 + 480_000))
            .filterIsInstance<DetectorOutput.TripCompleted>().single().draft
        assertEquals(t0, draft.startAtMillis)
        assertEquals(t0 + 480_000, draft.endAtMillis)
        assertEquals(3_600.0, draft.distanceMeters, 5.0)
        assertEquals(DetectorPhase.IDLE, detector.state.phase)
    }

    @Test fun silentPhoneCompletesAfterStopTimeout() {
        val detector = TripDetector()
        detector.replay(drive(0L..300L))
        assertTrue(detector.handle(DetectorEvent.Tick(t0 + 300_000 + 300_000)).isEmpty())
        val draft = detector.handle(DetectorEvent.Tick(t0 + 300_000 + 600_000))
            .filterIsInstance<DetectorOutput.TripCompleted>().single().draft
        assertEquals(t0 + 300_000 + 180_000, draft.endAtMillis)
    }

    @Test fun vehicleDisconnectEndsDriveAfterGrace() {
        val detector = TripDetector()
        detector.replay(drive(0L..300L))
        detector.handle(DetectorEvent.VehicleConnection(connected = false, atMillis = t0 + 305_000))
        val draft = detector.handle(DetectorEvent.Tick(t0 + 325_000))
            .filterIsInstance<DetectorOutput.TripCompleted>().single().draft
        assertEquals(t0 + 325_000, draft.endAtMillis)
    }

    @Test fun impossibleJumpIsIgnoredAndFlagged() {
        val detector = TripDetector()
        detector.replay(drive(0L..100L))
        val teleport = fix(110, 50_000.0, 12.0)
        val outputs = detector.handle(DetectorEvent.Location(teleport))
        assertEquals(DetectorOutput.Ignored(TripDetector.IMPOSSIBLE_JUMP_REASON), outputs.single())
        detector.handle(DetectorEvent.Location(fix(120, 1_440.0, 12.0)))
        val draft = detector.handle(DetectorEvent.EndDrive(t0 + 130_000))
            .filterIsInstance<DetectorOutput.TripCompleted>().single().draft
        assertTrue(TripDetector.IMPOSSIBLE_JUMP_REASON in draft.attentionReasons)
        assertTrue(draft.distanceMeters < 2_000)
    }

    @Test fun lowAccuracyAndStaleFixesAreRejected() {
        val detector = TripDetector()
        assertEquals(DetectorOutput.Ignored("Low accuracy"), detector.handle(DetectorEvent.Location(fix(0, 0.0, 12.0, accuracy = 100.0))).single())
        assertEquals(
            DetectorOutput.Ignored("Stale location"),
            detector.handle(DetectorEvent.Location(fix(0, 0.0, 12.0), receivedAtMillis = t0 + 91_000)).single(),
        )
    }

    @Test fun parkedAnchorBackdatesStartLocation() {
        val detector = TripDetector()
        detector.handle(DetectorEvent.Location(fix(0, 0.0, 0.0, MotionHint.STATIONARY)))
        val trips = detector.replay(drive(600L..900L, startMeters = 100.0) + fix(910, 3_700.0, 0.0, MotionHint.STATIONARY), t0 + 2_000_000)
        val draft = trips.single()
        assertEquals(42.0, draft.route.first().latitude, 1e-9)
        assertEquals(t0 + 600_000, draft.startAtMillis)
        assertEquals(listOf("Start inferred from parked location"), draft.attentionReasons)
    }

    @Test fun drivingAfterLongSilenceStartsANewDrive() {
        val detector = TripDetector()
        val trips = detector.replay(drive(0L..300L) + drive(1_000L..1_300L, startMeters = 10_000.0))
        assertEquals(t0 + 480_000, trips.single().endAtMillis)
        assertEquals(DetectorPhase.RECORDING, detector.state.phase)
        assertEquals(t0 + 1_000_000, detector.state.candidateStartedAtMillis)
    }

    @Test fun manualEndAndDiscard() {
        val detector = TripDetector()
        detector.replay(drive(0L..60L))
        assertTrue(detector.handle(DetectorEvent.Discard).single() is DetectorOutput.TripDiscarded)
        assertEquals(DetectorPhase.IDLE, detector.state.phase)
        assertTrue(detector.handle(DetectorEvent.EndDrive(t0)).isEmpty())
    }

    @Test fun stateSurvivesSerializationMidDrive() {
        val detector = TripDetector(idFactory = { "fixed" })
        detector.replay(drive(0L..200L))
        val json = Json.encodeToString(DetectorState.serializer(), detector.state)
        val restored = TripDetector(initialState = Json.decodeFromString(DetectorState.serializer(), json))
        assertEquals(detector.state, restored.state)
        val draft = restored.handle(DetectorEvent.EndDrive(t0 + 210_000))
            .filterIsInstance<DetectorOutput.TripCompleted>().single().draft
        assertEquals("fixed", draft.id)
    }
}
