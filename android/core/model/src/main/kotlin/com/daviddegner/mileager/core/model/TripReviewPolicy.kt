package com.daviddegner.mileager.core.model

/**
 * What a drive still needs from the user, and whether its mileage may be exported.
 * A direct port of `TripReviewPolicy` in AppCoreModels: engine attention flags gate
 * neither predicate, so a classified drive is reviewed and a Business drive with a
 * purpose is exportable, whatever the engine noticed while recording it.
 */
object TripReviewPolicy {
    /** Stamped when the detector backdates a trip start to the parked location. */
    const val INFERRED_START_ATTENTION_REASON = "Start inferred from parked location"

    private val nonActionableAttentionReasons = setOf(INFERRED_START_ATTENTION_REASON)

    fun actionableAttentionReasons(reasons: List<String>): List<String> =
        reasons.filterNot { it in nonActionableAttentionReasons }

    fun normalizedBusinessPurpose(purpose: String?): String? = purpose?.trim()?.ifEmpty { null }

    fun isMissingBusinessPurpose(classification: TripClassification?, businessPurpose: String?): Boolean =
        classification == TripClassification.BUSINESS && normalizedBusinessPurpose(businessPurpose) == null

    fun normalizedStatus(
        classification: TripClassification?,
        businessPurpose: String?,
        hasActionableAttention: Boolean,
        requestedStatus: ReviewStatus? = null,
    ): ReviewStatus = when {
        classification == TripClassification.NOT_A_DRIVE -> ReviewStatus.READY_TO_EXPORT
        hasActionableAttention || requestedStatus == ReviewStatus.NEEDS_ATTENTION -> ReviewStatus.NEEDS_ATTENTION
        classification == null || isMissingBusinessPurpose(classification, businessPurpose) -> ReviewStatus.NEEDS_REVIEW
        else -> ReviewStatus.READY_TO_EXPORT
    }

    /** Whether the drive belongs in Needs Review: work only the user can do. */
    fun isUnresolved(classification: TripClassification?, businessPurpose: String?): Boolean =
        classification == null || isMissingBusinessPurpose(classification, businessPurpose)

    /** Whether the drive's mileage enters a report. */
    fun isExportableBusiness(classification: TripClassification?, businessPurpose: String?): Boolean =
        classification == TripClassification.BUSINESS && normalizedBusinessPurpose(businessPurpose) != null
}
