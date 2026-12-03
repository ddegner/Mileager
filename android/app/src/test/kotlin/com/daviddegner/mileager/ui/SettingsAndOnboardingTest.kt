package com.daviddegner.mileager.ui

import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.MileageRate
import com.daviddegner.mileager.testing.FakeTrackingScheduler
import com.daviddegner.mileager.testing.MainDispatcherRule
import com.daviddegner.mileager.testing.NOW
import com.daviddegner.mileager.testing.fakePreferences
import com.daviddegner.mileager.testing.testClock
import com.daviddegner.mileager.tracking.TrackingReadiness
import com.daviddegner.mileager.ui.components.parseDecimal
import com.daviddegner.mileager.ui.onboarding.OnboardingStep
import com.daviddegner.mileager.ui.onboarding.OnboardingViewModel
import com.daviddegner.mileager.ui.onboarding.nextStep
import com.daviddegner.mileager.ui.settings.SettingsViewModel
import java.time.Duration
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsAndOnboardingTest {
    @get:Rule val mainDispatcher = MainDispatcherRule()

    @Test fun settingsValidateAndPersist() = runTest {
        val prefs = fakePreferences()
        val vm = SettingsViewModel(prefs, FakeTrackingScheduler(), testClock)
        assertFalse(vm.setCurrency("XX"))
        assertTrue(vm.setCurrency("eur"))
        assertFalse(vm.setCustomRate("-1", DistanceUnit.KILOMETERS))
        assertTrue(vm.setCustomRate("0.42", DistanceUnit.KILOMETERS))
        vm.pauseFor(Duration.ofHours(1))
        val saved = prefs.preferences.first()
        assertEquals("EUR", saved.currencyCode)
        assertEquals(MileageRate(0.42, DistanceUnit.KILOMETERS), saved.customRate)
        assertEquals(NOW.plusSeconds(3_600), saved.trackingPausedUntil)
        vm.resume()
        assertNull(prefs.preferences.first().trackingPausedUntil)
        assertTrue(vm.setCustomRate(" ", DistanceUnit.MILES))
        assertNull(prefs.preferences.first().customRate)
    }

    @Test fun onboardingAsksForegroundLocationBeforeBackground() {
        assertEquals(OnboardingStep.LOCATION, TrackingReadiness(false, false, false, false).nextStep())
        assertEquals(OnboardingStep.BACKGROUND_LOCATION, TrackingReadiness(true, false, true, true).nextStep())
        assertEquals(OnboardingStep.ACTIVITY_RECOGNITION, TrackingReadiness(true, true, false, false).nextStep())
        assertEquals(OnboardingStep.NOTIFICATIONS, TrackingReadiness(true, true, true, false).nextStep())
        assertEquals(OnboardingStep.DONE, TrackingReadiness(true, true, true, true).nextStep())
    }

    @Test fun finishingOnboardingEnablesTrackingOnlyWhenPermitted() = runTest {
        val prefs = fakePreferences()
        var done = false
        OnboardingViewModel(prefs, FakeTrackingScheduler(TrackingReadiness(true, false, true, true))).finish { done = true }
        assertTrue(done)
        val saved = prefs.preferences.first()
        assertTrue(saved.onboardingComplete)
        assertFalse(saved.automaticTrackingEnabled)
        OnboardingViewModel(prefs, FakeTrackingScheduler()).finish {}
        assertTrue(prefs.preferences.first().automaticTrackingEnabled)
    }

    @Test fun decimalsParseInBothNotations() {
        assertEquals(12.5, parseDecimal("12.5", Locale.GERMANY)!!, 0.0)
        assertEquals(12.5, parseDecimal("12,5", Locale.GERMANY)!!, 0.0)
        assertEquals(1234.5, parseDecimal("1,234.5", Locale.US)!!, 0.0)
        assertNull(parseDecimal("12abc", Locale.US))
        assertNull(parseDecimal("", Locale.US))
    }
}
