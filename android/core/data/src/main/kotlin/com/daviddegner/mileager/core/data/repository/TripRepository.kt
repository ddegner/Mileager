package com.daviddegner.mileager.core.data.repository

import com.daviddegner.mileager.core.detection.TripDraft
import com.daviddegner.mileager.core.model.ManualTripInput
import com.daviddegner.mileager.core.model.Trip
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.core.model.TripEdit
import java.time.Instant
import kotlinx.coroutines.flow.Flow

/** The single source of truth for trips. Everything stays on the device. */
interface TripRepository {
    fun observeTrips(): Flow<List<Trip>>
    fun observeTrip(id: String): Flow<Trip?>
    suspend fun tripsStartingBetween(from: Instant, toExclusive: Instant): List<Trip>
    suspend fun saveDetectedTrip(draft: TripDraft): Trip
    suspend fun addManualTrip(input: ManualTripInput): Trip
    suspend fun updateTrip(id: String, edit: TripEdit): Trip?
    suspend fun classify(ids: Collection<String>, classification: TripClassification)
    suspend fun deleteTrip(id: String)
    suspend fun tripsMissingAddresses(): List<Trip>
    suspend fun fillAddresses(id: String, startAddress: String?, endAddress: String?)
}
