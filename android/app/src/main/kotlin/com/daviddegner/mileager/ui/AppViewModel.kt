package com.daviddegner.mileager.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class AppViewModel @Inject constructor(preferences: PreferencesRepository) : ViewModel() {
    /** Null until preferences load, so the app never flashes the wrong start screen. */
    val onboardingComplete: StateFlow<Boolean?> = preferences.preferences
        .map { it.onboardingComplete }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
