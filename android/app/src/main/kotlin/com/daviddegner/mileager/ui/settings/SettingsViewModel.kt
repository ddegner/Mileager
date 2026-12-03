package com.daviddegner.mileager.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.data.repository.UserPreferences
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.MileageRate
import com.daviddegner.mileager.tracking.TrackingReadiness
import com.daviddegner.mileager.tracking.TrackingScheduler
import com.daviddegner.mileager.ui.components.parseDecimal
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Currency
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val readiness: TrackingReadiness = TrackingReadiness(false, false, false, false),
    val now: Instant = Instant.EPOCH,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferences: PreferencesRepository,
    private val scheduler: TrackingScheduler,
    private val clock: Clock,
) : ViewModel() {
    private val readiness = MutableStateFlow(scheduler.readiness())

    val uiState: StateFlow<SettingsUiState> = combine(preferences.preferences, readiness) { prefs, ready ->
        SettingsUiState(prefs, ready, clock.instant())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(readiness = readiness.value))

    /** Re-check permissions, e.g. when returning from system settings. */
    fun refreshReadiness() {
        readiness.value = scheduler.readiness()
    }

    fun setAutomaticTracking(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutomaticTracking(enabled) }
    }

    fun pauseFor(duration: Duration) {
        viewModelScope.launch { preferences.pauseTracking(clock.instant().plus(duration)) }
    }

    fun resume() {
        viewModelScope.launch { preferences.pauseTracking(null) }
    }

    fun setDistanceUnit(unit: DistanceUnit) {
        viewModelScope.launch { preferences.setDistanceUnit(unit) }
    }

    /** Returns false when [code] is not an ISO 4217 currency. */
    fun setCurrency(code: String): Boolean {
        val normalized = code.trim().uppercase()
        if (runCatching { Currency.getInstance(normalized) }.isFailure) return false
        viewModelScope.launch { preferences.setCurrencyCode(normalized) }
        return true
    }

    /** Blank text returns to the IRS default; returns false for an invalid amount. */
    fun setCustomRate(text: String, unit: DistanceUnit): Boolean {
        if (text.isBlank()) {
            viewModelScope.launch { preferences.setCustomRate(null) }
            return true
        }
        val amount = parseDecimal(text)?.takeIf { it >= 0 } ?: return false
        viewModelScope.launch { preferences.setCustomRate(MileageRate(amount, unit)) }
        return true
    }
}
