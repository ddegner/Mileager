package com.daviddegner.mileager.core.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import com.daviddegner.mileager.core.data.db.MileagerDatabase
import com.daviddegner.mileager.core.data.repository.OfflineTripRepository
import com.daviddegner.mileager.core.detection.TripDraft
import com.daviddegner.mileager.core.model.CaptureSource
import com.daviddegner.mileager.core.model.Coordinate
import com.daviddegner.mileager.core.model.ManualTripInput
import com.daviddegner.mileager.core.model.ReviewStatus
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.core.model.TripEdit
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OfflineTripRepositoryTest {
    private lateinit var db: MileagerDatabase
    private lateinit var repository: OfflineTripRepository
    private val now = Instant.parse("2026-09-20T12:00:00Z")

    private val draft = TripDraft(
        id = "drive-1",
        startAtMillis = Instant.parse("2026-09-15T14:00:00Z").toEpochMilli(),
        endAtMillis = Instant.parse("2026-09-15T14:20:00Z").toEpochMilli(),
        route = listOf(Coordinate(42.0, -71.0), Coordinate(42.01, -71.0), Coordinate(42.02, -71.01)),
        distanceMeters = 2_500.0,
        sampleCount = 40,
        attentionReasons = listOf("Start inferred from parked location"),
    )

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), MileagerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = OfflineTripRepository(db.tripDao(), Clock.fixed(now, ZoneOffset.UTC))
    }

    @After fun tearDown() = db.close()

    @Test fun detectedTripRoundTripsThroughRoom() = runTest {
        repository.saveDetectedTrip(draft)
        val trip = repository.observeTrip("drive-1").let { flow ->
            var value: com.daviddegner.mileager.core.model.Trip? = null
            flow.test { value = awaitItem(); cancelAndIgnoreRemainingEvents() }
            value!!
        }
        assertEquals(CaptureSource.AUTOMATIC, trip.captureSource)
        assertEquals(Coordinate(42.0, -71.0), trip.startCoordinate)
        assertEquals(Coordinate(42.02, -71.01), trip.endCoordinate)
        assertEquals(draft.route, trip.routeCoordinates())
        assertEquals(ReviewStatus.NEEDS_REVIEW, trip.reviewStatus)
        assertEquals(listOf("Start inferred from parked location"), trip.attentionReasons)
        assertEquals(now, trip.createdAt)
    }

    @Test fun editingNormalizesReviewStatus() = runTest {
        repository.saveDetectedTrip(draft)
        val edited = repository.updateTrip("drive-1", TripEdit(classification = TripClassification.BUSINESS, businessPurpose = "Shoot"))!!
        assertEquals(ReviewStatus.READY_TO_EXPORT, edited.reviewStatus)
        assertNull(repository.updateTrip("missing", TripEdit(notes = "x")))
    }

    @Test fun bulkClassifyAndObserveAllNewestFirst() = runTest {
        repository.saveDetectedTrip(draft)
        repository.saveDetectedTrip(draft.copy(id = "drive-2", startAtMillis = draft.startAtMillis + 86_400_000, endAtMillis = draft.endAtMillis + 86_400_000))
        repository.classify(listOf("drive-1", "drive-2"), TripClassification.PERSONAL)
        repository.observeTrips().test {
            val trips = awaitItem()
            assertEquals(listOf("drive-2", "drive-1"), trips.map { it.id })
            assertTrue(trips.all { it.classification == TripClassification.PERSONAL && it.reviewStatus == ReviewStatus.READY_TO_EXPORT })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun manualTripsAreValidatedAndRangeQueried() = runTest {
        val start = Instant.parse("2026-09-01T10:00:00Z")
        val manual = repository.addManualTrip(
            ManualTripInput(start, start.plusSeconds(900), " Studio ", "Client", 8_000.0, TripClassification.BUSINESS, "Delivery", null),
        )
        assertEquals("Studio", manual.startAddress)
        assertEquals(CaptureSource.MANUAL, manual.captureSource)
        assertEquals(listOf(manual.id), repository.tripsStartingBetween(start, start.plusSeconds(1)).map { it.id })
        assertTrue(repository.tripsStartingBetween(start.plusSeconds(1), start.plusSeconds(2)).isEmpty())
        val error = runCatching {
            repository.addManualTrip(ManualTripInput(start, start, null, null, 0.0, null, null, null))
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test fun geocodedAddressesNeverOverwriteUserText() = runTest {
        repository.saveDetectedTrip(draft)
        assertEquals(listOf("drive-1"), repository.tripsMissingAddresses().map { it.id })
        repository.updateTrip("drive-1", TripEdit(startAddress = "Home"))
        repository.fillAddresses("drive-1", "1 Geocoded St", "2 Geocoded St")
        val trip = repository.tripsStartingBetween(Instant.EPOCH, now).single()
        assertEquals("Home", trip.startAddress)
        assertEquals("2 Geocoded St", trip.endAddress)
        assertTrue(repository.tripsMissingAddresses().isEmpty())
    }

    @Test fun deleteRemovesTrip() = runTest {
        repository.saveDetectedTrip(draft)
        repository.deleteTrip("drive-1")
        assertTrue(repository.tripsStartingBetween(Instant.EPOCH, now).isEmpty())
    }
}
