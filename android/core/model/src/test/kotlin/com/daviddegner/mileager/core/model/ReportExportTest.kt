package com.daviddegner.mileager.core.model

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportExportTest {
    private val zone = ZoneId.of("America/New_York")
    private val formatting = ReportFormatting(DistanceUnit.MILES, "USD", zone)

    @Test fun canonicalCsvMatchesIosColumnsAndFormats() {
        val trip = testTrip(tolls = 2.5, parking = 4.0, notes = "Gate code, =1234")
        val csv = ReportExport.canonicalCsv(listOf(trip), MileageRateSchedule.custom(MileageRate(0.70, DistanceUnit.MILES)), formatting)
        val lines = csv.split("\n")
        assertEquals(ReportExport.canonicalHeader.joinToString(","), lines[0])
        assertEquals(
            "11111111-2222-3333-4444-555555555555,2026-09,2026-09-15,10:00:00,2026-09-15,10:30:00,America/New_York," +
                "30.00,\"1 Main St, Boston, MA\",\"2 Elm St, Cambridge, MA\",10.00,mi,10.00,No,Business,,Automatic," +
                "Client shoot,\"Gate code, =1234\",0.700,USD,7.00,2.50,4.00,13.50,1,0,",
            lines[1],
        )
    }

    @Test fun ratesAreConvertedToTheReportUnit() {
        val trip = testTrip(meters = 10_000.0, startAddress = null, endAddress = null)
        val km = formatting.copy(distanceUnit = DistanceUnit.KILOMETERS)
        val row = ReportExport.canonicalCsv(listOf(trip), MileageRateSchedule.custom(MileageRate(0.76, DistanceUnit.MILES)), km)
            .split("\n")[1].split(",")
        assertEquals("10.00", row[10])
        assertEquals("km", row[11])
        assertEquals("0.472", row[19])
    }

    @Test fun escapingProtectsFormulasAndQuotes() {
        assertEquals("'=SUM(A1)", ReportExport.escape("=SUM(A1)"))
        assertEquals("' -1", ReportExport.escape(" -1"))
        assertEquals("\"say \"\"hi\"\"\"", ReportExport.escape("say \"hi\""))
        assertEquals("\"a\nb\"", ReportExport.escape("a\nb"))
        assertEquals("plain", ReportExport.escape("plain"))
    }

    @Test fun quickBooksIncludesOnlyExportableBusinessTrips() {
        val trips = listOf(
            testTrip(id = "a", override = DistanceConversion.metersFromMiles(12.345)),
            testTrip(id = "b", classification = TripClassification.PERSONAL),
            testTrip(id = "c", purpose = null),
        )
        val csv = ReportExport.quickBooksCsv(trips, zone)!!
        assertEquals(
            "Date,Type,Trip Purpose,Vehicle,Start Address,End Address,Distance,Deduction,Logging Method\n" +
                "09/15/2026,Business,Client shoot,,\"1 Main St, Boston, MA\",\"2 Elm St, Cambridge, MA\",12.35,0,Manual",
            csv,
        )
    }

    @Test fun quickBooksWithNoEligibleTripsReturnsNull() {
        assertNull(ReportExport.quickBooksCsv(listOf(testTrip(classification = TripClassification.PERSONAL)), zone))
    }

    @Test fun coordinateFallbackUsedWhenAddressMissing() {
        assertEquals("42.36010, -71.05890", ReportExport.endpointText(" ", Coordinate(42.3601, -71.0589)))
        assertEquals("", ReportExport.endpointText(null, null))
    }

    @Test fun csvIsLocaleIndependent() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            val row = ReportExport.canonicalCsv(listOf(testTrip()), MileageRateSchedule.irsDefault(), formatting).split("\n")[1]
            assertEquals(true, row.contains(",10.00,mi,"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test fun periodUsesReportTimeZoneAndExcludesNotADrive() {
        val lateNight = testTrip(id = "late", start = "2026-10-01T03:00:00Z", end = "2026-10-01T03:20:00Z") // Sept 30 in New York
        val notDrive = testTrip(id = "nd", classification = TripClassification.NOT_A_DRIVE)
        val september = ReportPeriod.Month(YearMonth.of(2026, 9))
        assertEquals(listOf("late"), ReportExport.tripsInPeriod(listOf(lateNight, notDrive), september, zone).map { it.id })
        assertEquals("Mileage-2026-09", september.baseFilename)
        assertEquals("Mileage-2026", ReportPeriod.Year(2026).baseFilename)
    }

    @Test fun summaryTotalsBusinessMileageAndFees() {
        val trips = listOf(
            testTrip(id = "a", tolls = 1.0, parking = 2.0),
            testTrip(id = "b", classification = TripClassification.PERSONAL, tolls = 100.0),
        )
        val summary = ReportExport.summary(trips, MileageRateSchedule.custom(MileageRate(0.5, DistanceUnit.MILES)), formatting)
        assertEquals(1, summary.businessTripCount)
        assertEquals(5.0, summary.mileageAmount, 1e-9)
        assertEquals(3.0, summary.tollsAndParking, 1e-9)
        assertEquals(8.0, summary.totalAmount, 1e-9)
    }

    @Test fun currencyRoundingIsHalfAwayFromZero() {
        assertEquals(0.13, formatting.roundCurrency(0.125), 1e-12)
        assertEquals(-0.13, formatting.roundCurrency(-0.125), 1e-12)
        assertEquals("1000", ReportFormatting(currencyCode = "JPY").currencyCsv(999.5))
    }

    @Test fun scheduleUsesLatestRuleOnOrBeforeLocalStartDate() {
        val schedule = MileageRateSchedule(
            baseRate = MileageRate(0.70, DistanceUnit.MILES),
            rules = listOf(MileageRateRule(LocalDate.of(2026, 7, 1), MileageRate(0.76, DistanceUnit.MILES))),
        )
        // 02:00 UTC on July 1 is still June 30 in New York.
        assertEquals(0.70, schedule.rateOn(Instant.parse("2026-07-01T02:00:00Z"), zone).amountPerUnit, 0.0)
        assertEquals(0.76, schedule.rateOn(Instant.parse("2026-07-01T05:00:00Z"), zone).amountPerUnit, 0.0)
    }
}
