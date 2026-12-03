package com.daviddegner.mileager.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripReviewPolicyTest {
    @Test fun notADriveIsAlwaysReady() {
        assertEquals(
            ReviewStatus.READY_TO_EXPORT,
            TripReviewPolicy.normalizedStatus(TripClassification.NOT_A_DRIVE, null, hasActionableAttention = true),
        )
    }

    @Test fun businessWithoutPurposeNeedsReview() {
        assertEquals(ReviewStatus.NEEDS_REVIEW, TripReviewPolicy.normalizedStatus(TripClassification.BUSINESS, "  ", false))
        assertTrue(TripReviewPolicy.isUnresolved(TripClassification.BUSINESS, null))
        assertFalse(TripReviewPolicy.isExportableBusiness(TripClassification.BUSINESS, ""))
    }

    @Test fun businessWithPurposeIsExportable() {
        assertEquals(ReviewStatus.READY_TO_EXPORT, TripReviewPolicy.normalizedStatus(TripClassification.BUSINESS, "Client", false))
        assertTrue(TripReviewPolicy.isExportableBusiness(TripClassification.BUSINESS, " Client "))
    }

    @Test fun unclassifiedNeedsReviewAndPersonalIsReady() {
        assertEquals(ReviewStatus.NEEDS_REVIEW, TripReviewPolicy.normalizedStatus(null, null, false))
        assertEquals(ReviewStatus.READY_TO_EXPORT, TripReviewPolicy.normalizedStatus(TripClassification.PERSONAL, null, false))
    }

    @Test fun actionableAttentionWinsOverClassification() {
        assertEquals(ReviewStatus.NEEDS_ATTENTION, TripReviewPolicy.normalizedStatus(TripClassification.PERSONAL, null, true))
    }

    @Test fun inferredStartIsNotActionable() {
        assertEquals(
            listOf("Other"),
            TripReviewPolicy.actionableAttentionReasons(listOf(TripReviewPolicy.INFERRED_START_ATTENTION_REASON, "Other")),
        )
    }
}
