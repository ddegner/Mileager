package com.daviddegner.mileager.ui.trips

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.data.repository.TripRepository
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.Trip
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.tracking.DriveStatus
import com.daviddegner.mileager.tracking.DriveStatusHolder
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TripFilter { NEEDS_REVIEW, ALL }

/** A month of trips, newest first, like the iOS monthly mailboxes. */
data class MonthSection(val month: YearMonth, val trips: List<Trip>, val businessMeters: Double)

data class TripsUiState(
    val loading: Boolean = true,
    val filter: TripFilter = TripFilter.NEEDS_REVIEW,
    val sections: List<MonthSection> = emptyList(),
    val needsReviewCount: Int = 0,
    val distanceUnit: DistanceUnit = DistanceUnit.MILES,
    val driveStatus: DriveStatus = DriveStatus.Waiting,
    val automaticTrackingEnabled: Boolean = false,
    val trackingPaused: Boolean = false,
)

@HiltViewModel
class TripsViewModel @Inject constructor(
    private val trips: TripRepository,
    preferences: PreferencesRepository,
    statusHolder: DriveStatusHolder,
    private val clock: Clock,
) : ViewModel() {
    private val filter = MutableStateFlow(TripFilter.NEEDS_REVIEW)

    val uiState: StateFlow<TripsUiState> = combine(
        trips.observeTrips(),
        filter,
        preferences.preferences,
        statusHolder.status,
    ) { all, filter, prefs, status ->
        val unresolved = all.filter { it.isUnresolved }
        val visible = if (filter == TripFilter.NEEDS_REVIEW) unresolved else all
        TripsUiState(
            loading = false,
            filter = filter,
            sections = groupByMonth(visible),
            needsReviewCount = unresolved.size,
            distanceUnit = prefs.distanceUnit,
            driveStatus = status,
            automaticTrackingEnabled = prefs.automaticTrackingEnabled,
            trackingPaused = prefs.isTrackingPaused(clock.instant()),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TripsUiState())

    fun setFilter(value: TripFilter) {
        filter.value = value
    }

    fun classify(tripId: String, classification: TripClassification) {
        viewModelScope.launch { trips.classify(listOf(tripId), classification) }
    }

    private fun groupByMonth(list: List<Trip>): List<MonthSection> =
        list.groupBy { YearMonth.from(it.startAt.atZone(clock.zone)) }
            .toSortedMap(reverseOrder())
            .map { (month, trips) ->
                MonthSection(
                    month = month,
                    trips = trips.sortedByDescending { it.startAt },
                    businessMeters = trips.filter { it.classification == TripClassification.BUSINESS }
                        .sumOf { it.reportableDistanceMeters },
                )
            }
}
