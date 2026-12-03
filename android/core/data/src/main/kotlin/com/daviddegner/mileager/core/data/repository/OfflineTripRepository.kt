package com.daviddegner.mileager.core.data.repository

import com.daviddegner.mileager.core.data.db.TripDao
import com.daviddegner.mileager.core.data.db.toEntity
import com.daviddegner.mileager.core.data.db.toTrip
import com.daviddegner.mileager.core.detection.TripDraft
import com.daviddegner.mileager.core.model.CaptureSource
import com.daviddegner.mileager.core.model.ManualTripInput
import com.daviddegner.mileager.core.model.PolylineCodec
import com.daviddegner.mileager.core.model.Trip
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.core.model.TripEdit
import com.daviddegner.mileager.core.model.TripReviewPolicy
import java.time.Clock
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class OfflineTripRepository @Inject constructor(
    private val dao: TripDao,
    private val clock: Clock,
) : TripRepository {

    override fun observeTrips(): Flow<List<Trip>> = dao.observeAll().map { rows -> rows.map { it.toTrip() } }

    override fun observeTrip(id: String): Flow<Trip?> = dao.observe(id).map { it?.toTrip() }

    override suspend fun tripsStartingBetween(from: Instant, toExclusive: Instant): List<Trip> =
        dao.inRange(from.toEpochMilli(), toExclusive.toEpochMilli()).map { it.toTrip() }

    override suspend fun saveDetectedTrip(draft: TripDraft): Trip {
        val now = clock.instant()
        val trip = Trip(
            id = draft.id,
            createdAt = now,
            updatedAt = now,
            captureSource = CaptureSource.AUTOMATIC,
            startAt = Instant.ofEpochMilli(draft.startAtMillis),
            endAt = Instant.ofEpochMilli(draft.endAtMillis),
            startCoordinate = draft.route.firstOrNull(),
            endCoordinate = draft.route.lastOrNull(),
            distanceMeters = draft.distanceMeters,
            routePolyline = draft.route.takeIf { it.size >= 2 }?.let(PolylineCodec::encode),
            attentionReasons = draft.attentionReasons,
        ).withNormalizedStatus()
        dao.upsert(trip.toEntity())
        return trip
    }

    override suspend fun addManualTrip(input: ManualTripInput): Trip {
        input.validationError()?.let { throw IllegalArgumentException(it) }
        val now = clock.instant()
        val trip = Trip(
            id = UUID.randomUUID().toString(),
            createdAt = now,
            updatedAt = now,
            captureSource = CaptureSource.MANUAL,
            startAt = input.startAt,
            endAt = input.endAt,
            startAddress = input.startAddress?.trim()?.ifEmpty { null },
            endAddress = input.endAddress?.trim()?.ifEmpty { null },
            distanceMeters = input.distanceMeters,
            classification = input.classification,
            businessPurpose = TripReviewPolicy.normalizedBusinessPurpose(input.businessPurpose),
            notes = input.notes?.trim()?.ifEmpty { null },
        ).withNormalizedStatus()
        dao.upsert(trip.toEntity())
        return trip
    }

    override suspend fun updateTrip(id: String, edit: TripEdit): Trip? {
        val current = dao.get(id)?.toTrip() ?: return null
        val updated = edit.applyTo(current, clock.instant())
        dao.upsert(updated.toEntity())
        return updated
    }

    override suspend fun classify(ids: Collection<String>, classification: TripClassification) {
        val now = clock.instant()
        val updated = ids.mapNotNull { id -> dao.get(id)?.toTrip() }
            .map { TripEdit(classification = classification).applyTo(it, now).toEntity() }
        dao.upsertAll(updated)
    }

    override suspend fun deleteTrip(id: String) = dao.delete(id)

    override suspend fun tripsMissingAddresses(): List<Trip> = dao.missingAddresses().map { it.toTrip() }

    override suspend fun fillAddresses(id: String, startAddress: String?, endAddress: String?) {
        val current = dao.get(id)?.toTrip() ?: return
        // Never overwrite an address the user typed.
        val updated = current.copy(
            startAddress = current.startAddress ?: startAddress,
            endAddress = current.endAddress ?: endAddress,
        )
        if (updated != current) dao.upsert(updated.toEntity())
    }
}
