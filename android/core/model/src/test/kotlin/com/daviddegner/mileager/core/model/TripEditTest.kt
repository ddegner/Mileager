package com.daviddegner.mileager.core.model

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TripEditTest {
    private val now = Instant.parse("2026-09-16T00:00:00Z")

    @Test fun classifyingBusinessWithPurposeMakesTripReady() {
        val trip = testTrip(classification = null, purpose = null)
        assertEquals(ReviewStatus.NEEDS_REVIEW, trip.reviewStatus)
        val edited = TripEdit(classification = TripClassification.BUSINESS, businessPurpose = " Shoot ").applyTo(trip, now)
        assertEquals("Shoot", edited.businessPurpose)
        assertEquals(ReviewStatus.READY_TO_EXPORT, edited.reviewStatus)
        assertEquals(now, edited.updatedAt)
    }

    @Test fun blankTextClearsAndOmittedTextKeeps() {
        val trip = testTrip(notes = "keep me")
        val edited = TripEdit(businessPurpose = "   ").applyTo(trip, now)
        assertNull(edited.businessPurpose)
        assertEquals("keep me", edited.notes)
        assertEquals(ReviewStatus.NEEDS_REVIEW, edited.reviewStatus)
    }

    @Test fun distanceOverrideCanBeSetAndCleared() {
        val trip = testTrip()
        val set = TripEdit(manualDistanceOverrideMeters = 500.0).applyTo(trip, now)
        assertEquals(500.0, set.reportableDistanceMeters, 0.0)
        val cleared = TripEdit(clearManualDistanceOverride = true).applyTo(set, now)
        assertEquals(trip.distanceMeters, cleared.reportableDistanceMeters, 0.0)
    }

    @Test fun manualInputValidation() {
        val start = Instant.parse("2026-09-15T10:00:00Z")
        val valid = ManualTripInput(start, start.plusSeconds(600), "A", "B", 1000.0, null, null, null)
        assertNull(valid.validationError())
        assertEquals("Enter a distance greater than zero.", valid.copy(distanceMeters = 0.0).validationError())
        assertEquals("The trip must end after it starts.", valid.copy(endAt = start.minusSeconds(1)).validationError())
    }
}
