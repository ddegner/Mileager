package com.daviddegner.mileager.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * A reimbursement rate quoted per the distance unit it was entered in.
 * Converting units keeps the payout invariant. Mirrors `MileageRate` on iOS.
 */
data class MileageRate(val amountPerUnit: Double, val unit: DistanceUnit) {
    val amountPerMeter: Double get() = amountPerUnit / unit.metersPerUnit

    fun convertedTo(newUnit: DistanceUnit): MileageRate =
        if (newUnit == unit) this else MileageRate(amountPerMeter * newUnit.metersPerUnit, newUnit)

    companion object {
        val DEFAULT = MileageRate(0.76, DistanceUnit.MILES)
    }
}

/** A rate that applies to drives starting on or after [effectiveFrom] (a logical, zone-free date). */
data class MileageRateRule(val effectiveFrom: LocalDate, val rate: MileageRate, val source: String? = null)

/**
 * Rates over time. A drive uses the latest rule whose effective date is on or before
 * the drive's start date in the report time zone, else [baseRate].
 */
data class MileageRateSchedule(val baseRate: MileageRate, val rules: List<MileageRateRule> = emptyList()) {
    private val sortedRules = rules.sortedBy { it.effectiveFrom }

    fun rateOn(instant: Instant, zone: ZoneId): MileageRate {
        val day = instant.atZone(zone).toLocalDate()
        return sortedRules.lastOrNull { !it.effectiveFrom.isAfter(day) }?.rate ?: baseRate
    }

    fun mileageValue(meters: Double, instant: Instant, zone: ZoneId): Double = meters * rateOn(instant, zone).amountPerMeter

    companion object {
        /** The fresh-install US default: follow the bundled IRS business rate. */
        fun irsDefault(): MileageRateSchedule {
            val period = IrsBusinessRate.BUNDLED_CURRENT
            return MileageRateSchedule(
                baseRate = period.rate,
                rules = listOf(MileageRateRule(period.effectiveFrom, period.rate, period.sourceUrl)),
            )
        }

        /** A single custom rate for every date. */
        fun custom(rate: MileageRate): MileageRateSchedule = MileageRateSchedule(baseRate = rate)
    }
}

/** A source-backed IRS business rate in USD per mile. Mirrors `IRSBusinessRatePeriod`. */
data class IrsBusinessRate(
    val effectiveFrom: LocalDate,
    val effectiveThrough: LocalDate,
    val amountPerMile: Double,
    val sourceUrl: String,
) {
    val rate: MileageRate get() = MileageRate(amountPerMile, DistanceUnit.MILES)

    companion object {
        /** Same quote the iOS app bundles (verified October 4, 2026). */
        val BUNDLED_CURRENT = IrsBusinessRate(
            effectiveFrom = LocalDate.of(2026, 7, 1),
            effectiveThrough = LocalDate.of(2026, 12, 31),
            amountPerMile = 0.76,
            sourceUrl = "https://www.irs.gov/tax-professionals/standard-mileage-rates",
        )
    }
}
