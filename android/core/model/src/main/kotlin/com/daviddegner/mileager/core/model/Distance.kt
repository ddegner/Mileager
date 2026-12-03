package com.daviddegner.mileager.core.model

import java.util.Locale

/** Storage is always meters; units only govern presentation and entry. */
object DistanceConversion {
    const val METERS_PER_MILE = 1_609.344
    const val METERS_PER_KILOMETER = 1_000.0

    fun milesFromMeters(meters: Double): Double = meters / METERS_PER_MILE
    fun metersFromMiles(miles: Double): Double = miles * METERS_PER_MILE
    fun value(meters: Double, unit: DistanceUnit): Double = meters / unit.metersPerUnit
    fun meters(value: Double, unit: DistanceUnit): Double = value * unit.metersPerUnit
}

enum class DistanceUnit(val storageValue: String, val symbol: String, val metersPerUnit: Double) {
    MILES("miles", "mi", DistanceConversion.METERS_PER_MILE),
    KILOMETERS("kilometers", "km", DistanceConversion.METERS_PER_KILOMETER);

    companion object {
        fun fromStorage(value: String?): DistanceUnit? = entries.firstOrNull { it.storageValue == value }

        /** The unit the locale implies. The US, UK, Liberia, and Myanmar sign roads in miles. */
        fun systemDefault(locale: Locale = Locale.getDefault()): DistanceUnit =
            when (locale.country.uppercase(Locale.ROOT)) {
                "US", "GB", "LR", "MM" -> MILES
                else -> KILOMETERS
            }
    }
}

object DistanceFormatting {
    /** Two decimals with a POSIX decimal point, matching the iOS CSV exports. */
    fun csvValue(meters: Double, unit: DistanceUnit): String =
        String.format(Locale.ROOT, "%.2f", DistanceConversion.value(meters, unit))

    /** Short, locale-aware display such as "12.3 mi". */
    fun display(meters: Double, unit: DistanceUnit, locale: Locale = Locale.getDefault()): String {
        val value = DistanceConversion.value(meters, unit)
        val digits = if (value < 100) 1 else 0
        return String.format(locale, "%.${digits}f %s", value, unit.symbol)
    }
}
