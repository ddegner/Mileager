package com.daviddegner.mileager.ui.trips

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daviddegner.mileager.R
import com.daviddegner.mileager.core.model.DistanceFormatting
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.Trip
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.core.model.TripReviewPolicy
import com.daviddegner.mileager.tracking.DriveStatus
import com.daviddegner.mileager.ui.components.UiFormat
import com.daviddegner.mileager.ui.components.label

@Composable
fun TripsScreen(
    onOpenTrip: (String) -> Unit,
    onAddTrip: () -> Unit,
    onOpenSettings: () -> Unit,
    onStartDrive: () -> Unit,
    onEndDrive: () -> Unit,
    viewModel: TripsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TripsContent(
        state = state,
        onFilter = viewModel::setFilter,
        onOpenTrip = onOpenTrip,
        onClassify = viewModel::classify,
        onAddTrip = onAddTrip,
        onOpenSettings = onOpenSettings,
        onStartDrive = onStartDrive,
        onEndDrive = onEndDrive,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripsContent(
    state: TripsUiState,
    onFilter: (TripFilter) -> Unit,
    onOpenTrip: (String) -> Unit,
    onClassify: (String, TripClassification) -> Unit,
    onAddTrip: () -> Unit,
    onOpenSettings: () -> Unit,
    onStartDrive: () -> Unit,
    onEndDrive: () -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_trips)) }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddTrip,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.add_trip)) },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("trips_list"),
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 96.dp),
        ) {
            item(key = "status") {
                TrackingStatusCard(state, onOpenSettings, onStartDrive, onEndDrive)
            }
            item(key = "filters") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.filter == TripFilter.NEEDS_REVIEW,
                        onClick = { onFilter(TripFilter.NEEDS_REVIEW) },
                        label = { Text(stringResource(R.string.filter_needs_review, state.needsReviewCount)) },
                    )
                    FilterChip(
                        selected = state.filter == TripFilter.ALL,
                        onClick = { onFilter(TripFilter.ALL) },
                        label = { Text(stringResource(R.string.filter_all)) },
                    )
                }
            }
            when {
                state.loading -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                state.sections.isEmpty() -> item(key = "empty") {
                    Text(
                        text = stringResource(if (state.filter == TripFilter.NEEDS_REVIEW) R.string.trips_empty_review else R.string.trips_empty_all),
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                else -> state.sections.forEach { section ->
                    item(key = "month-${section.month}") {
                        MonthHeader(section, state.distanceUnit)
                    }
                    items(section.trips, key = { it.id }) { trip ->
                        TripRow(trip, state.distanceUnit, onOpen = { onOpenTrip(trip.id) }, onClassify = { onClassify(trip.id, it) })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackingStatusCard(state: TripsUiState, onOpenSettings: () -> Unit, onStartDrive: () -> Unit, onEndDrive: () -> Unit) {
    val status = state.driveStatus
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (status is DriveStatus.Recording) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.DirectionsCar, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Text(
                text = when {
                    status is DriveStatus.Recording ->
                        stringResource(R.string.status_recording, DistanceFormatting.display(status.distanceMeters, state.distanceUnit))
                    status is DriveStatus.Detecting -> stringResource(R.string.status_detecting)
                    state.trackingPaused -> stringResource(R.string.status_paused)
                    state.automaticTrackingEnabled -> stringResource(R.string.status_waiting)
                    else -> stringResource(R.string.status_off)
                },
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            when {
                status is DriveStatus.Recording -> TextButton(onClick = onEndDrive) { Text(stringResource(R.string.action_end_drive)) }
                status is DriveStatus.Waiting && !state.automaticTrackingEnabled ->
                    TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.action_turn_on)) }
                status is DriveStatus.Waiting -> TextButton(onClick = onStartDrive) { Text(stringResource(R.string.action_start_drive)) }
            }
        }
    }
}

@Composable
private fun MonthHeader(section: MonthSection, unit: DistanceUnit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(UiFormat.month(section.month), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(
            stringResource(R.string.month_business_total, DistanceFormatting.display(section.businessMeters, unit)),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TripRow(trip: Trip, unit: DistanceUnit, onOpen: () -> Unit, onClassify: (TripClassification) -> Unit) {
    val unknown = stringResource(R.string.unknown_place)
    ListItem(
        modifier = Modifier.clickable(onClick = onOpen).testTag("trip_${trip.id}"),
        overlineContent = { Text(UiFormat.dateTime(trip.startAt)) },
        supportingContent = {
            Column {
                Text("${DistanceFormatting.display(trip.reportableDistanceMeters, unit)} · ${trip.classification.label()}")
                if (TripReviewPolicy.isMissingBusinessPurpose(trip.classification, trip.businessPurpose)) {
                    Text(stringResource(R.string.needs_purpose), color = MaterialTheme.colorScheme.error)
                }
                if (trip.classification == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(onClick = { onClassify(TripClassification.BUSINESS) }, label = { Text(stringResource(R.string.swipe_business)) })
                        AssistChip(onClick = { onClassify(TripClassification.PERSONAL) }, label = { Text(stringResource(R.string.swipe_personal)) })
                    }
                }
            }
        },
        trailingContent = if (trip.needsAttention) {
            { Icon(Icons.Filled.Warning, contentDescription = stringResource(R.string.attention_title), tint = MaterialTheme.colorScheme.error) }
        } else {
            null
        },
    ) {
        Text(stringResource(R.string.trip_route, trip.startAddress ?: unknown, trip.endAddress ?: unknown), maxLines = 2)
    }
}
