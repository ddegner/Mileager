package com.daviddegner.mileager.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.tracking.TrackingReadiness
import com.daviddegner.mileager.tracking.TrackingScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The next permission to ask for. Android requires background location as a separate, later step. */
enum class OnboardingStep { LOCATION, BACKGROUND_LOCATION, ACTIVITY_RECOGNITION, NOTIFICATIONS, DONE }

fun TrackingReadiness.nextStep(): OnboardingStep = when {
    !fineLocation -> OnboardingStep.LOCATION
    !backgroundLocation -> OnboardingStep.BACKGROUND_LOCATION
    !activityRecognition -> OnboardingStep.ACTIVITY_RECOGNITION
    !notifications -> OnboardingStep.NOTIFICATIONS
    else -> OnboardingStep.DONE
}

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val preferences: PreferencesRepository,
    private val scheduler: TrackingScheduler,
) : ViewModel() {
    private val _readiness = MutableStateFlow(scheduler.readiness())
    val readiness: StateFlow<TrackingReadiness> = _readiness.asStateFlow()

    fun refresh() {
        _readiness.value = scheduler.readiness()
    }

    /** Finishes onboarding; automatic tracking turns on only if it can actually work. */
    fun finish(onDone: () -> Unit) {
        viewModelScope.launch {
            val ready = scheduler.readiness()
            preferences.setAutomaticTracking(ready.canTrackAutomatically)
            preferences.setOnboardingComplete()
            onDone()
        }
    }
}
