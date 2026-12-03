package com.daviddegner.mileager.ui.manual

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.data.repository.TripRepository
import com.daviddegner.mileager.core.model.DistanceConversion
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.ManualTripInput
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.ui.components.parseDecimal
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ManualTripError { INVALID_DISTANCE, END_BEFORE_START }

data class ManualTripUiState(
    val date: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val startAddress: String = "",
    val endAddress: String = "",
    val distance: String = "",
    val classification: TripClassification? = TripClassification.BUSINESS,
    val businessPurpose: String = "",
    val notes: String = "",
    val distanceUnit: DistanceUnit = DistanceUnit.MILES,
    val error: ManualTripError? = null,
    val savedTripId: String? = null,
)

@HiltViewModel
class ManualTripViewModel @Inject constructor(
    private val trips: TripRepository,
    preferences: PreferencesRepository,
    private val clock: Clock,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        clock.instant().atZone(clock.zone).let { now ->
            val end = now.toLocalTime().truncatedTo(ChronoUnit.MINUTES)
            ManualTripUiState(date = now.toLocalDate(), startTime = end.minusMinutes(30), endTime = end)
        },
    )
    val uiState: StateFlow<ManualTripUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val unit = preferences.preferences.first().distanceUnit
            _uiState.update { it.copy(distanceUnit = unit) }
        }
    }

    fun update(transform: (ManualTripUiState) -> ManualTripUiState) =
        _uiState.update { transform(it).copy(error = null) }

    fun save() {
        val state = _uiState.value
        val distance = parseDecimal(state.distance)?.takeIf { it > 0 }
            ?: return _uiState.update { it.copy(error = ManualTripError.INVALID_DISTANCE) }
        val start = state.date.atTime(state.startTime).atZone(clock.zone).toInstant()
        val end = state.date.atTime(state.endTime).atZone(clock.zone).toInstant()
        if (end.isBefore(start)) return _uiState.update { it.copy(error = ManualTripError.END_BEFORE_START) }
        val input = ManualTripInput(
            startAt = start,
            endAt = end,
            startAddress = state.startAddress,
            endAddress = state.endAddress,
            distanceMeters = DistanceConversion.meters(distance, state.distanceUnit),
            classification = state.classification,
            businessPurpose = state.businessPurpose,
            notes = state.notes,
        )
        viewModelScope.launch {
            val trip = trips.addManualTrip(input)
            _uiState.update { it.copy(savedTripId = trip.id) }
        }
    }
}
