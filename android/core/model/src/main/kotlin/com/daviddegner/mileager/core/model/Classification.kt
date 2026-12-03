package com.daviddegner.mileager.core.model

/** How the user classified a trip. Mirrors `TripClassification` in AppCoreModels. */
enum class TripClassification(val storageValue: String, val csvLabel: String) {
    BUSINESS("business", "Business"),
    PERSONAL("personal", "Personal"),
    NOT_A_DRIVE("notADrive", "Not a Drive");

    /** Whether trips with this classification count toward mileage totals and exports. */
    val countsAsDrive: Boolean get() = this != NOT_A_DRIVE

    companion object {
        fun fromStorage(value: String?): TripClassification? =
            entries.firstOrNull { it.storageValue == value }
    }
}

/** What a trip still needs from the user. Mirrors `ReviewStatus` in AppCoreModels. */
enum class ReviewStatus(val storageValue: String) {
    NEEDS_REVIEW("needsReview"),
    NEEDS_ATTENTION("needsAttention"),
    READY_TO_EXPORT("readyToExport");

    companion object {
        fun fromStorage(value: String?): ReviewStatus =
            entries.firstOrNull { it.storageValue == value } ?: NEEDS_REVIEW
    }
}

/** How a trip entered the log. Raw values match the iOS `captureSource` strings. */
enum class CaptureSource(val storageValue: String, val csvLabel: String) {
    AUTOMATIC("automatic", "Automatic"),
    MANUAL("manual", "Manual");

    companion object {
        fun fromStorage(value: String?): CaptureSource =
            entries.firstOrNull { it.storageValue == value } ?: AUTOMATIC
    }
}
