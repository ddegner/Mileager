package com.daviddegner.mileager.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.data.repository.TripRepository
import com.daviddegner.mileager.core.model.DistanceConversion
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.Trip
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.core.model.TripEdit
import com.daviddegner.mileager.ui.components.parseDecimal
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Text fields hold exactly what the user typed until they save. */
data class TripForm(
    val businessPurpose: String = "",
    val notes: String = "",
    val tolls: String = "",
    val parking: String = "",
    val distanceOverride: String = "",
    val startAddress: String = "",
    val endAddress: String = "",
) {
    companion object
}

enum class FormError { INVALID_TOLLS, INVALID_PARKING, INVALID_DISTANCE, TRIP_MISSING }

data class TripDetailUiState(
    val loading: Boolean = true,
    val trip: Trip? = null,
    val form: TripForm = TripForm(),
    val distanceUnit: DistanceUnit = DistanceUnit.MILES,
    val currencyCode: String = "USD",
    val error: FormError? = null,
    val saved: Boolean = false,
    val deleted: Boolean = false,
) {
    val hasChanges: Boolean get() = trip != null && form != TripForm.from(trip, distanceUnit)
}

internal fun TripForm.Companion.from(trip: Trip, unit: DistanceUnit) = TripForm(
    businessPurpose = trip.businessPurpose.orEmpty(),
    notes = trip.notes.orEmpty(),
    tolls = trip.tollsAmount.takeIf { it > 0 }?.let { String.format(Locale.getDefault(), "%.2f", it) }.orEmpty(),
    parking = trip.parkingAmount.takeIf { it > 0 }?.let { String.format(Locale.getDefault(), "%.2f", it) }.orEmpty(),
    distanceOverride = trip.manualDistanceOverrideMeters
        ?.let { String.format(Locale.getDefault(), "%.2f", DistanceConversion.value(it, unit)) }.orEmpty(),
    startAddress = trip.startAddress.orEmpty(),
    endAddress = trip.endAddress.orEmpty(),
)

@HiltViewModel
class TripDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val trips: TripRepository,
    private val preferences: PreferencesRepository,
) : ViewModel() {
    private val tripId: String = checkNotNull(savedStateHandle["tripId"]) { "tripId argument missing" }

    private val _uiState = MutableStateFlow(TripDetailUiState())
    val uiState: StateFlow<TripDetailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val prefs = preferences.preferences.first()
            _uiState.update { it.copy(distanceUnit = prefs.distanceUnit, currencyCode = prefs.currencyCode) }
            trips.observeTrip(tripId).collect { trip ->
                _uiState.update { state ->
                    val firstLoad = state.trip == null
                    state.copy(
                        loading = false,
                        trip = trip,
                        // Keep unsaved typing when the row changes underneath (e.g. geocoding).
                        form = if (firstLoad && trip != null) TripForm.from(trip, state.distanceUnit) else state.form,
                    )
                }
            }
        }
    }

    fun updateForm(transform: (TripForm) -> TripForm) = _uiState.update { it.copy(form = transform(it.form), saved = false, error = null) }

    fun setClassification(classification: TripClassification) {
        viewModelScope.launch { trips.updateTrip(tripId, TripEdit(classification = classification)) }
    }

    fun save() {
        val state = _uiState.value
        val form = state.form
        val tolls = parseMoney(form.tolls) ?: return fail(FormError.INVALID_TOLLS)
        val parking = parseMoney(form.parking) ?: return fail(FormError.INVALID_PARKING)
        val override = if (form.distanceOverride.isBlank()) {
            null
        } else {
            parseDecimal(form.distanceOverride)?.takeIf { it > 0 } ?: return fail(FormError.INVALID_DISTANCE)
        }
        val edit = TripEdit(
            businessPurpose = form.businessPurpose,
            notes = form.notes,
            tollsAmount = tolls,
            parkingAmount = parking,
            manualDistanceOverrideMeters = override?.let { DistanceConversion.meters(it, state.distanceUnit) },
            clearManualDistanceOverride = override == null,
            startAddress = form.startAddress,
            endAddress = form.endAddress,
        )
        viewModelScope.launch {
            val updated = trips.updateTrip(tripId, edit)
            _uiState.update {
                if (updated == null) it.copy(error = FormError.TRIP_MISSING)
                else it.copy(form = TripForm.from(updated, it.distanceUnit), saved = true)
            }
        }
    }

    fun delete() {
        viewModelScope.launch {
            trips.deleteTrip(tripId)
            _uiState.update { it.copy(deleted = true) }
        }
    }

    private fun parseMoney(text: String): Double? = if (text.isBlank()) 0.0 else parseDecimal(text)?.takeIf { it >= 0 }

    private fun fail(error: FormError) = _uiState.update { it.copy(error = error) }
}
