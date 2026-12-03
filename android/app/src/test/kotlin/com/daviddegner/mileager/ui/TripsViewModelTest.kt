package com.daviddegner.mileager.ui

import app.cash.turbine.test
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.testing.FakeTripRepository
import com.daviddegner.mileager.testing.MainDispatcherRule
import com.daviddegner.mileager.testing.fakePreferences
import com.daviddegner.mileager.testing.testClock
import com.daviddegner.mileager.testing.trip
import com.daviddegner.mileager.tracking.DriveStatus
import com.daviddegner.mileager.tracking.DriveStatusHolder
import com.daviddegner.mileager.ui.trips.TripFilter
import com.daviddegner.mileager.ui.trips.TripsViewModel
import java.time.YearMonth
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class TripsViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    private val repository = FakeTripRepository(
        listOf(
            trip("sep-a", "2026-09-10T14:00:00Z"),
            trip("sep-b", "2026-09-12T14:00:00Z", TripClassification.BUSINESS, "Shoot"),
            trip("aug-a", "2026-08-01T03:30:00Z", TripClassification.BUSINESS), // July 31 in New York, no purpose
        ),
    )
    private val status = DriveStatusHolder()
    private val viewModel = TripsViewModel(repository, fakePreferences(), status, testClock)

    @Test fun needsReviewGroupsUnresolvedTripsByLocalMonth() = runTest {
        viewModel.uiState.test {
            var state = awaitItem()
            while (state.loading) state = awaitItem()
            assertEquals(TripFilter.NEEDS_REVIEW, state.filter)
            assertEquals(2, state.needsReviewCount)
            assertEquals(listOf(YearMonth.of(2026, 9), YearMonth.of(2026, 7)), state.sections.map { it.month })
            assertEquals(listOf("sep-a"), state.sections.first().trips.map { it.id })

            viewModel.setFilter(TripFilter.ALL)
            state = awaitItem()
            assertEquals(listOf("sep-b", "sep-a"), state.sections.first().trips.map { it.id })
            assertEquals(16_093.44, state.sections.first().businessMeters, 0.01)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test fun classifyingResolvesATripAndStatusFlowsThrough() = runTest {
        viewModel.uiState.test {
            var state = awaitItem()
            while (state.loading) state = awaitItem()
            viewModel.classify("sep-a", TripClassification.PERSONAL)
            state = awaitItem()
            assertEquals(1, state.needsReviewCount)
            status.update(DriveStatus.Detecting)
            assertEquals(DriveStatus.Detecting, awaitItem().driveStatus)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
