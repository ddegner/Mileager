package com.daviddegner.mileager.ui

import com.daviddegner.mileager.core.model.CaptureSource
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.testing.FakeTripRepository
import com.daviddegner.mileager.testing.MainDispatcherRule
import com.daviddegner.mileager.testing.fakePreferences
import com.daviddegner.mileager.testing.testClock
import com.daviddegner.mileager.ui.manual.ManualTripError
import com.daviddegner.mileager.ui.manual.ManualTripViewModel
import java.time.Instant
import java.time.LocalTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ManualTripViewModelTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    @Test fun savesInLocalTimeAndConfiguredUnit() = runTest {
        val prefs = fakePreferences().apply { setDistanceUnit(DistanceUnit.KILOMETERS) }
        val repository = FakeTripRepository()
        val vm = ManualTripViewModel(repository, prefs, testClock)
        // Defaults: today, the last 30 minutes (clock is 12:00 in New York).
        assertEquals(LocalTime.of(11, 30), vm.uiState.value.startTime)
        vm.update { it.copy(distance = "12,5".replace(',', '.'), startAddress = "Studio", businessPurpose = "Delivery") }
        vm.save()
        val saved = repository.trips.value.values.single()
        assertEquals(saved.id, vm.uiState.value.savedTripId)
        assertEquals(12_500.0, saved.distanceMeters, 1e-9)
        assertEquals(Instant.parse("2026-09-20T15:30:00Z"), saved.startAt)
        assertEquals(CaptureSource.MANUAL, saved.captureSource)
    }

    @Test fun validatesDistanceAndTimes() = runTest {
        val repository = FakeTripRepository()
        val vm = ManualTripViewModel(repository, fakePreferences(), testClock)
        vm.save()
        assertEquals(ManualTripError.INVALID_DISTANCE, vm.uiState.value.error)
        vm.update { it.copy(distance = "5", startTime = LocalTime.of(12, 0), endTime = LocalTime.of(11, 0)) }
        vm.save()
        assertEquals(ManualTripError.END_BEFORE_START, vm.uiState.value.error)
        assertEquals(0, repository.trips.value.size)
    }
}
