package com.daviddegner.mileager.tracking

import com.daviddegner.mileager.core.detection.DetectorEvent
import com.daviddegner.mileager.core.detection.DetectorPhase
import com.daviddegner.mileager.core.detection.DetectorState
import com.daviddegner.mileager.core.detection.LocationSample
import com.daviddegner.mileager.core.model.Trip
import com.daviddegner.mileager.testing.FakeCheckpointStore
import com.daviddegner.mileager.testing.FakeTripRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveSessionTest {
    private val t0 = 1_780_000_000_000L
    private fun fix(seconds: Long, north: Double, speed: Double) =
        LocationSample(t0 + seconds * 1000, 42.0 + north / 111_195.0, -71.0, 8.0, speed)

    @Test fun drivePersistsCheckpointsAndPublishesStatus() = runTest {
        val checkpoints = FakeCheckpointStore()
        val trips = FakeTripRepository()
        val status = DriveStatusHolder()
        val saved = mutableListOf<Trip>()
        val session = DriveSession(checkpoints, trips, status).apply { onTripSaved = { saved += it } }
        session.restore()
        assertEquals(DriveStatus.Detecting, status.status.value)

        (0L..300L step 10).forEach { session.handle(DetectorEvent.Location(fix(it, it * 12.0, 12.0))) }
        val recording = status.status.value as DriveStatus.Recording
        assertEquals(3_600.0, recording.distanceMeters, 5.0)
        assertEquals(DetectorPhase.RECORDING, checkpoints.saved?.phase)

        session.handle(DetectorEvent.EndDrive(t0 + 310_000))
        assertEquals(1, saved.size)
        assertEquals(saved.single(), trips.trips.value.values.single())
        assertEquals(DetectorPhase.IDLE, checkpoints.saved?.phase)
        assertTrue(checkpoints.saved?.samples.orEmpty().isEmpty())
        assertEquals(DriveStatus.Detecting, status.status.value)
        session.stopped()
        assertEquals(DriveStatus.Waiting, status.status.value)
    }

    @Test fun restoreResumesADriveAfterProcessDeath() = runTest {
        val checkpoints = FakeCheckpointStore()
        val first = DriveSession(checkpoints, FakeTripRepository(), DriveStatusHolder())
        first.restore()
        (0L..120L step 10).forEach { first.handle(DetectorEvent.Location(fix(it, it * 12.0, 12.0))) }
        val checkpoint: DetectorState = checkpoints.saved!!

        val trips = FakeTripRepository()
        val status = DriveStatusHolder()
        val second = DriveSession(checkpoints, trips, status)
        second.restore()
        assertEquals(DetectorPhase.RECORDING, second.phase)
        assertTrue(status.status.value is DriveStatus.Recording)
        second.handle(DetectorEvent.EndDrive(t0 + 130_000))
        assertEquals(checkpoint.tripId, trips.trips.value.keys.single())
    }
}
