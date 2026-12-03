package com.daviddegner.mileager.testing

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.daviddegner.mileager.core.data.repository.DriveCheckpointStore
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.data.repository.TripRepository
import com.daviddegner.mileager.core.detection.DetectorState
import com.daviddegner.mileager.core.detection.TripDraft
import com.daviddegner.mileager.core.model.CaptureSource
import com.daviddegner.mileager.core.model.ManualTripInput
import com.daviddegner.mileager.core.model.PolylineCodec
import com.daviddegner.mileager.core.model.Trip
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.core.model.TripEdit
import com.daviddegner.mileager.core.model.TripReviewPolicy
import com.daviddegner.mileager.tracking.TrackingReadiness
import com.daviddegner.mileager.tracking.TrackingScheduler
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

val TEST_ZONE: ZoneId = ZoneId.of("America/New_York")
val NOW: Instant = Instant.parse("2026-09-20T16:00:00Z")
val testClock: Clock = Clock.fixed(NOW, TEST_ZONE)

/** Routes viewModelScope to a test dispatcher. */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

class FakePreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val mutex = Mutex()
    override val data: Flow<Preferences> = state
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        mutex.withLock { transform(state.value).also { state.value = it } }
}

fun fakePreferences() = PreferencesRepository(FakePreferencesDataStore())

/** In-memory [TripRepository] with the same review-status rules as the Room one. */
class FakeTripRepository(initial: List<Trip> = emptyList()) : TripRepository {
    val trips = MutableStateFlow(initial.associateBy { it.id })
    private var nextId = 0

    override fun observeTrips(): Flow<List<Trip>> = trips.map { it.values.sortedByDescending { trip -> trip.startAt } }
    override fun observeTrip(id: String): Flow<Trip?> = trips.map { it[id] }
    override suspend fun tripsStartingBetween(from: Instant, toExclusive: Instant) =
        trips.value.values.filter { !it.startAt.isBefore(from) && it.startAt.isBefore(toExclusive) }.sortedBy { it.startAt }

    override suspend fun saveDetectedTrip(draft: TripDraft): Trip = Trip(
        id = draft.id,
        createdAt = NOW,
        updatedAt = NOW,
        captureSource = CaptureSource.AUTOMATIC,
        startAt = Instant.ofEpochMilli(draft.startAtMillis),
        endAt = Instant.ofEpochMilli(draft.endAtMillis),
        startCoordinate = draft.route.firstOrNull(),
        endCoordinate = draft.route.lastOrNull(),
        distanceMeters = draft.distanceMeters,
        routePolyline = PolylineCodec.encode(draft.route),
        attentionReasons = draft.attentionReasons,
    ).withNormalizedStatus().also { put(it) }

    override suspend fun addManualTrip(input: ManualTripInput): Trip {
        input.validationError()?.let { throw IllegalArgumentException(it) }
        return Trip(
            id = "manual-${nextId++}",
            createdAt = NOW,
            updatedAt = NOW,
            captureSource = CaptureSource.MANUAL,
            startAt = input.startAt,
            endAt = input.endAt,
            startAddress = input.startAddress?.trim()?.ifEmpty { null },
            endAddress = input.endAddress?.trim()?.ifEmpty { null },
            distanceMeters = input.distanceMeters,
            classification = input.classification,
            businessPurpose = TripReviewPolicy.normalizedBusinessPurpose(input.businessPurpose),
            notes = input.notes?.trim()?.ifEmpty { null },
        ).withNormalizedStatus().also { put(it) }
    }

    override suspend fun updateTrip(id: String, edit: TripEdit): Trip? =
        trips.value[id]?.let { edit.applyTo(it, NOW) }?.also { put(it) }

    override suspend fun classify(ids: Collection<String>, classification: TripClassification) {
        ids.forEach { updateTrip(it, TripEdit(classification = classification)) }
    }

    override suspend fun deleteTrip(id: String) {
        trips.value = trips.value - id
    }

    override suspend fun tripsMissingAddresses() = trips.value.values.filter { it.startAddress == null || it.endAddress == null }

    override suspend fun fillAddresses(id: String, startAddress: String?, endAddress: String?) {
        trips.value[id]?.let { put(it.copy(startAddress = it.startAddress ?: startAddress, endAddress = it.endAddress ?: endAddress)) }
    }

    private fun put(trip: Trip) {
        trips.value = trips.value + (trip.id to trip)
    }
}

class FakeCheckpointStore : DriveCheckpointStore {
    var saved: DetectorState? = null
    override suspend fun load(): DetectorState? = saved
    override suspend fun save(state: DetectorState) {
        saved = state
    }
    override suspend fun clear() {
        saved = null
    }
}

class FakeTrackingScheduler(var readiness: TrackingReadiness = TrackingReadiness(true, true, true, true)) : TrackingScheduler {
    val syncCalls = mutableListOf<Boolean>()
    override fun readiness() = readiness
    override suspend fun sync(enabled: Boolean) {
        syncCalls += enabled
    }
}

fun trip(
    id: String,
    start: String,
    classification: TripClassification? = null,
    purpose: String? = null,
    meters: Double = 16_093.44,
    startAddress: String? = "Studio",
    endAddress: String? = "Client",
) = Trip(
    id = id,
    createdAt = Instant.parse(start),
    updatedAt = Instant.parse(start),
    captureSource = CaptureSource.AUTOMATIC,
    startAt = Instant.parse(start),
    endAt = Instant.parse(start).plusSeconds(1_200),
    startAddress = startAddress,
    endAddress = endAddress,
    distanceMeters = meters,
    classification = classification,
    businessPurpose = purpose,
).withNormalizedStatus()
