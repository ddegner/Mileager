package com.daviddegner.mileager.core.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.data.repository.UserPreferences
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.MileageRate
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** In-memory DataStore: same contract, no file system, so tests are fast and portable. */
private class FakePreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val mutex = Mutex()
    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        mutex.withLock { transform(state.value).also { state.value = it } }
}

class PreferencesRepositoryTest {
    private fun repository() = PreferencesRepository(FakePreferencesDataStore())

    @Test fun defaultsFollowIrsInUsd() = runTest {
        val prefs = repository().preferences.first()
        assertNull(prefs.customRate)
        assertFalse(prefs.requiresCustomRate)
        assertEquals(0.76, prefs.rateSchedule.rateOn(Instant.parse("2026-09-01T12:00:00Z"), ZoneOffset.UTC).amountPerUnit, 0.0)
    }

    @Test fun settingsPersist() = runTest {
        val repo = repository()
        repo.setDistanceUnit(DistanceUnit.KILOMETERS)
        repo.setCurrencyCode("eur")
        repo.setCustomRate(MileageRate(0.30, DistanceUnit.KILOMETERS))
        repo.setAutomaticTracking(true)
        val until = Instant.parse("2026-09-01T18:00:00Z")
        repo.pauseTracking(until)
        repo.setOnboardingComplete()
        val prefs = repo.preferences.first()
        assertEquals(DistanceUnit.KILOMETERS, prefs.distanceUnit)
        assertEquals("EUR", prefs.currencyCode)
        assertEquals(MileageRate(0.30, DistanceUnit.KILOMETERS), prefs.customRate)
        assertTrue(prefs.automaticTrackingEnabled)
        assertTrue(prefs.isTrackingPaused(until.minusSeconds(1)))
        assertFalse(prefs.isTrackingPaused(until))
        assertTrue(prefs.onboardingComplete)
        repo.setCustomRate(null)
        assertTrue(repo.preferences.first().requiresCustomRate)
    }

    @Test fun nonUsdWithoutRateRequiresCustomRate() {
        val prefs = UserPreferences(currencyCode = "CAD")
        assertTrue(prefs.requiresCustomRate)
        assertEquals(0.0, prefs.rateSchedule.baseRate.amountPerUnit, 0.0)
    }
}
