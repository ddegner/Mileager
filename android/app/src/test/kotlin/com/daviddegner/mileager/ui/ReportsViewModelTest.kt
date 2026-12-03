package com.daviddegner.mileager.ui

import app.cash.turbine.test
import com.daviddegner.mileager.core.model.ReportPeriod
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.testing.FakeTripRepository
import com.daviddegner.mileager.testing.MainDispatcherRule
import com.daviddegner.mileager.testing.fakePreferences
import com.daviddegner.mileager.testing.testClock
import com.daviddegner.mileager.testing.trip
import com.daviddegner.mileager.ui.reports.ExportFormat
import com.daviddegner.mileager.ui.reports.ReportsEvent
import com.daviddegner.mileager.ui.reports.ReportsViewModel
import java.time.YearMonth
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReportsViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    private val repository = FakeTripRepository(
        listOf(
            trip("b1", "2026-09-10T14:00:00Z", TripClassification.BUSINESS, "Shoot"),
            trip("p1", "2026-09-11T14:00:00Z", TripClassification.PERSONAL),
            trip("u1", "2026-09-12T14:00:00Z"),
            trip("old", "2026-05-01T14:00:00Z", TripClassification.BUSINESS, "Scout"),
        ),
    )
    private val vm = ReportsViewModel(repository, fakePreferences(), testClock)

    @Test fun defaultsToCurrentMonthWithIrsTotals() = runTest {
        vm.uiState.test {
            var state = awaitItem()
            while (state.loading) state = awaitItem()
            assertEquals(ReportPeriod.Month(YearMonth.of(2026, 9)), state.selected)
            val summary = state.summary!!
            assertEquals(1, summary.businessTripCount)
            assertEquals(7.60, summary.mileageAmount, 1e-9) // 10 mi x $0.76
            assertEquals(1, state.unresolvedInPeriod)
            assertTrue(ReportPeriod.Year(2026) in state.periods)
            assertTrue(ReportPeriod.Month(YearMonth.of(2026, 5)) in state.periods)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun exportsCanonicalAndQuickBooksFiles() = runTest {
        vm.uiState.first { !it.loading }
        vm.eventFlow.test {
            vm.export(ExportFormat.CANONICAL_CSV)
            val canonical = awaitItem() as ReportsEvent.Share
            assertEquals("Mileage-2026-09", canonical.file.baseFilename)
            assertEquals(4, canonical.file.csv.lines().size) // header + business, personal, unreviewed
            vm.export(ExportFormat.QUICKBOOKS_CSV)
            val quickBooks = awaitItem() as ReportsEvent.Share
            assertEquals("Mileage-2026-09-QuickBooks", quickBooks.file.baseFilename)
            assertEquals(2, quickBooks.file.csv.lines().size)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun emptyPeriodReportsNothingToExport() = runTest {
        vm.uiState.first { !it.loading }
        vm.select(ReportPeriod.Month(YearMonth.of(2026, 1)))
        vm.uiState.first { it.selected == ReportPeriod.Month(YearMonth.of(2026, 1)) }
        vm.eventFlow.test {
            vm.export(ExportFormat.QUICKBOOKS_CSV)
            assertEquals(ReportsEvent.NothingToExport, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
