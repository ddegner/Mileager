package com.daviddegner.mileager.core.model

import java.time.Duration
import java.time.Instant

/**
 * A recorded or manually entered drive. The Android counterpart of `TripSummary`
 * in AppCoreModels, without merged-leg support (single-leg trips only).
 */
data class Trip(
    val id: String,
    val createdAt: Instant,
    val updatedAt: Instant,
    val captureSource: CaptureSource,
    val startAt: Instant,
    val endAt: Instant,
    val startCoordinate: Coordinate? = null,
    val endCoordinate: Coordinate? = null,
    val startAddress: String? = null,
    val endAddress: String? = null,
    val distanceMeters: Double,
    val routePolyline: String? = null,
    val classification: TripClassification? = null,
    val reviewStatus: ReviewStatus = ReviewStatus.NEEDS_REVIEW,
    val businessPurpose: String? = null,
    val notes: String? = null,
    val tollsAmount: Double = 0.0,
    val parkingAmount: Double = 0.0,
    val manualDistanceOverrideMeters: Double? = null,
    val attentionReasons: List<String> = emptyList(),
) {
    val durationSeconds: Double get() = Duration.between(startAt, endAt).toMillis().coerceAtLeast(0) / 1000.0

    /** The distance that enters reports: the user's correction when present. */
    val reportableDistanceMeters: Double get() = manualDistanceOverrideMeters ?: distanceMeters

    val needsAttention: Boolean get() = TripReviewPolicy.actionableAttentionReasons(attentionReasons).isNotEmpty()

    val isUnresolved: Boolean get() = TripReviewPolicy.isUnresolved(classification, businessPurpose)

    val isExportableBusiness: Boolean get() = TripReviewPolicy.isExportableBusiness(classification, businessPurpose)

    fun routeCoordinates(): List<Coordinate> =
        routePolyline?.let(PolylineCodec::decode)?.takeIf { it.isNotEmpty() }
            ?: listOfNotNull(startCoordinate, endCoordinate)

    /** Returns a copy whose review status is re-derived after an edit. */
    fun withNormalizedStatus(requestedStatus: ReviewStatus? = null): Trip = copy(
        reviewStatus = TripReviewPolicy.normalizedStatus(
            classification = classification,
            businessPurpose = businessPurpose,
            hasActionableAttention = needsAttention,
            requestedStatus = requestedStatus,
        ),
    )
}

/** Fields the user can change from the trip editor. Null means "leave unchanged". */
data class TripEdit(
    val classification: TripClassification? = null,
    val clearClassification: Boolean = false,
    val businessPurpose: String? = null,
    val notes: String? = null,
    val tollsAmount: Double? = null,
    val parkingAmount: Double? = null,
    val manualDistanceOverrideMeters: Double? = null,
    val clearManualDistanceOverride: Boolean = false,
    val startAddress: String? = null,
    val endAddress: String? = null,
) {
    fun applyTo(trip: Trip, now: Instant): Trip = trip.copy(
        classification = when {
            clearClassification -> null
            classification != null -> classification
            else -> trip.classification
        },
        businessPurpose = replaceText(businessPurpose, trip.businessPurpose),
        notes = replaceText(notes, trip.notes),
        tollsAmount = tollsAmount?.coerceAtLeast(0.0) ?: trip.tollsAmount,
        parkingAmount = parkingAmount?.coerceAtLeast(0.0) ?: trip.parkingAmount,
        manualDistanceOverrideMeters = when {
            clearManualDistanceOverride -> null
            manualDistanceOverrideMeters != null -> manualDistanceOverrideMeters.coerceAtLeast(0.0)
            else -> trip.manualDistanceOverrideMeters
        },
        startAddress = replaceText(startAddress, trip.startAddress),
        endAddress = replaceText(endAddress, trip.endAddress),
        updatedAt = now,
    ).withNormalizedStatus()

    /** A supplied value replaces the current one; blank text clears it. */
    private fun replaceText(supplied: String?, current: String?): String? =
        if (supplied == null) current else supplied.trim().ifEmpty { null }
}

/** Input for a missed trip the user adds by hand. */
data class ManualTripInput(
    val startAt: Instant,
    val endAt: Instant,
    val startAddress: String?,
    val endAddress: String?,
    val distanceMeters: Double,
    val classification: TripClassification?,
    val businessPurpose: String?,
    val notes: String?,
) {
    fun validationError(): String? = when {
        endAt.isBefore(startAt) -> "The trip must end after it starts."
        !distanceMeters.isFinite() || distanceMeters <= 0 -> "Enter a distance greater than zero."
        else -> null
    }
}
