package com.daviddegner.mileager.core.data.repository

import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.MileageRate
import com.daviddegner.mileager.core.model.MileageRateSchedule
import java.time.Instant

data class UserPreferences(
    val distanceUnit: DistanceUnit = DistanceUnit.systemDefault(),
    val currencyCode: String = "USD",
    /** A user rate replaces the IRS schedule for every date when set. */
    val customRate: MileageRate? = null,
    val automaticTrackingEnabled: Boolean = false,
    val trackingPausedUntil: Instant? = null,
    val onboardingComplete: Boolean = false,
) {
    val rateSchedule: MileageRateSchedule
        get() = when {
            customRate != null -> MileageRateSchedule.custom(customRate)
            currencyCode == "USD" -> MileageRateSchedule.irsDefault()
            // A non-US setup has no meaningful default reimbursement amount.
            else -> MileageRateSchedule.custom(MileageRate(0.0, distanceUnit))
        }

    val requiresCustomRate: Boolean get() = customRate == null && currencyCode != "USD"

    fun isTrackingPaused(now: Instant): Boolean = trackingPausedUntil?.isAfter(now) == true
}
