package com.daviddegner.mileager.ui

import androidx.lifecycle.SavedStateHandle
import com.daviddegner.mileager.core.model.ReviewStatus
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.testing.FakeTripRepository
import com.daviddegner.mileager.testing.MainDispatcherRule
import com.daviddegner.mileager.testing.fakePreferences
import com.daviddegner.mileager.testing.trip
import com.daviddegner.mileager.ui.detail.FormError
import com.daviddegner.mileager.ui.detail.TripDetailViewModel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class TripDetailViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    private val repository = FakeTripRepository(listOf(trip("t1", "2026-09-10T14:00:00Z", TripClassification.BUSINESS)))

    private suspend fun viewModel() = fakePreferences().also { it.setDistanceUnit(com.daviddegner.mileager.core.model.DistanceUnit.MILES) }
        .let { TripDetailViewModel(SavedStateHandle(mapOf("tripId" to "t1")), repository, it) }

    @Test fun savingPurposeAndFeesMakesTripReady() = runTest {
        val vm = viewModel()
        assertFalse(vm.uiState.value.hasChanges)
        vm.updateForm { it.copy(businessPurpose = "Wedding shoot", tolls = "3.50", parking = "", distanceOverride = "12") }
        assertTrue(vm.uiState.value.hasChanges)
        vm.save()
        val trip = repository.trips.value.getValue("t1")
        assertEquals("Wedding shoot", trip.businessPurpose)
        assertEquals(3.5, trip.tollsAmount, 0.0)
        assertEquals(12 * 1_609.344, trip.manualDistanceOverrideMeters!!, 1e-6)
        assertEquals(ReviewStatus.READY_TO_EXPORT, trip.reviewStatus)
        assertTrue(vm.uiState.value.saved)
        assertFalse(vm.uiState.value.hasChanges)
    }

    @Test fun invalidNumbersAreRejectedWithoutSaving() = runTest {
        val vm = viewModel()
        vm.updateForm { it.copy(tolls = "abc") }
        vm.save()
        assertEquals(FormError.INVALID_TOLLS, vm.uiState.value.error)
        vm.updateForm { it.copy(tolls = "", distanceOverride = "0") }
        vm.save()
        assertEquals(FormError.INVALID_DISTANCE, vm.uiState.value.error)
        assertNull(repository.trips.value.getValue("t1").manualDistanceOverrideMeters)
    }

    @Test fun classifyAndDelete() = runTest {
        val vm = viewModel()
        vm.setClassification(TripClassification.NOT_A_DRIVE)
        assertEquals(TripClassification.NOT_A_DRIVE, vm.uiState.value.trip?.classification)
        vm.delete()
        assertTrue(vm.uiState.value.deleted)
        assertTrue(repository.trips.value.isEmpty())
    }
}
