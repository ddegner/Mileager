package com.daviddegner.mileager.core.model

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import kotlin.math.pow

/** A reporting window: one calendar month or one calendar year in the report time zone. */
sealed interface ReportPeriod {
    fun start(zone: ZoneId): Instant
    fun endExclusive(zone: ZoneId): Instant
    val baseFilename: String

    data class Month(val month: YearMonth) : ReportPeriod {
        override fun start(zone: ZoneId): Instant = month.atDay(1).atStartOfDay(zone).toInstant()
        override fun endExclusive(zone: ZoneId): Instant = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant()
        override val baseFilename: String get() = String.format(Locale.ROOT, "Mileage-%04d-%02d", month.year, month.monthValue)
    }

    data class Year(val year: Int) : ReportPeriod {
        override fun start(zone: ZoneId): Instant = java.time.LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant()
        override fun endExclusive(zone: ZoneId): Instant = java.time.LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant()
        override val baseFilename: String get() = String.format(Locale.ROOT, "Mileage-%04d", year)
    }

    fun contains(instant: Instant, zone: ZoneId): Boolean = !instant.isBefore(start(zone)) && instant.isBefore(endExclusive(zone))
}

data class ReportFormatting(
    val distanceUnit: DistanceUnit = DistanceUnit.MILES,
    val currencyCode: String = "USD",
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    val currencyFractionDigits: Int
        get() = runCatching { java.util.Currency.getInstance(currencyCode).defaultFractionDigits }
            .getOrDefault(2).coerceAtLeast(0)

    /** `(value * scale).rounded() / scale`, the same half-away-from-zero rounding iOS uses. */
    fun roundCurrency(value: Double): Double {
        val scale = 10.0.pow(currencyFractionDigits)
        val scaled = value * scale
        val rounded = if (scaled >= 0) floor(scaled + 0.5) else -floor(-scaled + 0.5)
        return rounded / scale
    }

    fun currencyCsv(value: Double): String =
        String.format(Locale.ROOT, "%.${currencyFractionDigits}f", roundCurrency(value))
}

data class ReportSummary(
    val tripCount: Int,
    val businessTripCount: Int,
    val businessMeters: Double,
    val personalMeters: Double,
    val mileageAmount: Double,
    val tollsAndParking: Double,
) {
    val totalAmount: Double get() = mileageAmount + tollsAndParking
}

/**
 * CSV exports with the exact columns, escaping, and number formats of the iOS
 * `ReportGenerator`, so a log can move between platforms and spreadsheets unchanged.
 */
object ReportExport {
    val canonicalHeader = listOf(
        "Trip ID", "Report Month", "Start Date", "Start Time", "End Date", "End Time", "Time Zone",
        "Duration Minutes", "Origin", "Destination", "Reported Distance", "Distance Unit",
        "Original Recorded Distance", "Distance Adjusted", "Classification", "Vehicle", "Entry Method",
        "Business Purpose", "Notes", "Mileage Rate", "Currency", "Mileage Amount", "Tolls", "Parking",
        "Total Amount", "Leg Count", "Stop Count", "Leg Details",
    )

    val quickBooksHeader = listOf(
        "Date", "Type", "Trip Purpose", "Vehicle", "Start Address", "End Address",
        "Distance", "Deduction", "Logging Method",
    )

    /** Trips that count toward a report: real drives starting inside the period, oldest first. */
    fun tripsInPeriod(trips: List<Trip>, period: ReportPeriod, zone: ZoneId): List<Trip> =
        trips.filter { it.classification?.countsAsDrive != false && period.contains(it.startAt, zone) }
            .sortedWith(compareBy<Trip> { it.startAt }.thenBy { it.id })

    fun summary(trips: List<Trip>, schedule: MileageRateSchedule, formatting: ReportFormatting): ReportSummary {
        val business = trips.filter { it.isExportableBusiness }
        return ReportSummary(
            tripCount = trips.size,
            businessTripCount = business.size,
            businessMeters = business.sumOf { it.reportableDistanceMeters },
            personalMeters = trips.filter { it.classification == TripClassification.PERSONAL }.sumOf { it.reportableDistanceMeters },
            mileageAmount = business.sumOf {
                formatting.roundCurrency(schedule.mileageValue(it.reportableDistanceMeters, it.startAt, formatting.zone))
            },
            tollsAndParking = business.sumOf { it.tollsAmount + it.parkingAmount },
        )
    }

    fun canonicalCsv(trips: List<Trip>, schedule: MileageRateSchedule, formatting: ReportFormatting): String {
        val zone = formatting.zone
        val unit = formatting.distanceUnit
        val rows = listOf(canonicalHeader) + trips.map { trip ->
            val rate = schedule.rateOn(trip.startAt, zone)
            val mileageAmount = formatting.roundCurrency(trip.reportableDistanceMeters * rate.amountPerMeter)
            val start = trip.startAt.atZone(zone)
            val end = trip.endAt.atZone(zone)
            listOf(
                trip.id.lowercase(Locale.ROOT),
                MONTH.format(start),
                DATE.format(start),
                TIME.format(start),
                DATE.format(end),
                TIME.format(end),
                zone.id,
                twoPlaces(trip.durationSeconds / 60),
                endpointText(trip.startAddress, trip.startCoordinate),
                endpointText(trip.endAddress, trip.endCoordinate),
                DistanceFormatting.csvValue(trip.reportableDistanceMeters, unit),
                unit.symbol,
                DistanceFormatting.csvValue(trip.distanceMeters, unit),
                if (trip.manualDistanceOverrideMeters == null) "No" else "Yes",
                trip.classification?.csvLabel ?: "Unreviewed",
                "",
                trip.captureSource.csvLabel,
                trip.businessPurpose ?: "",
                trip.notes ?: "",
                String.format(Locale.ROOT, "%.3f", rate.convertedTo(unit).amountPerUnit),
                formatting.currencyCode,
                formatting.currencyCsv(mileageAmount),
                formatting.currencyCsv(trip.tollsAmount),
                formatting.currencyCsv(trip.parkingAmount),
                formatting.currencyCsv(mileageAmount + trip.tollsAmount + trip.parkingAmount),
                "1",
                "0",
                "",
            )
        }
        return joinCsv(rows)
    }

    /**
     * QuickBooks Online mileage import (see docs/quickbooks-mileage-export.md).
     * English headers, US dates, and miles regardless of locale; business trips only.
     */
    fun quickBooksCsv(trips: List<Trip>, zone: ZoneId): String? {
        val eligible = trips.filter { it.isExportableBusiness }
        if (eligible.isEmpty()) return null
        val rows = listOf(quickBooksHeader) + eligible.map { trip ->
            listOf(
                US_DATE.format(trip.startAt.atZone(zone)),
                "Business",
                trip.businessPurpose ?: "",
                "",
                endpointText(trip.startAddress, trip.startCoordinate),
                endpointText(trip.endAddress, trip.endCoordinate),
                DistanceFormatting.csvValue(trip.reportableDistanceMeters, DistanceUnit.MILES),
                "0",
                "Manual",
            )
        }
        return joinCsv(rows)
    }

    fun endpointText(address: String?, coordinate: Coordinate?): String =
        address?.trim()?.ifEmpty { null } ?: coordinate?.label() ?: ""

    /** RFC 4180 quoting plus spreadsheet-formula protection, as on iOS. */
    fun escape(value: String): String {
        val firstNonSpace = value.firstOrNull { it != ' ' }
        val protected = if (firstNonSpace != null && firstNonSpace in FORMULA_PREFIXES) "'$value" else value
        val needsQuoting = protected.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        val escaped = protected.replace("\"", "\"\"")
        return if (needsQuoting) "\"$escaped\"" else escaped
    }

    private fun joinCsv(rows: List<List<String>>): String =
        rows.joinToString("\n") { row -> row.joinToString(",") { escape(it) } }

    private fun twoPlaces(value: Double): String = String.format(Locale.ROOT, "%.2f", value)

    private val FORMULA_PREFIXES = setOf('=', '+', '-', '@', '\t', '\r')
    private val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT)
    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)
    private val US_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.ROOT)
}
