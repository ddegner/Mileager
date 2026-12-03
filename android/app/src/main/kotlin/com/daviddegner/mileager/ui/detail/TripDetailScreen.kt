package com.daviddegner.mileager.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daviddegner.mileager.R
import com.daviddegner.mileager.core.model.DistanceFormatting
import com.daviddegner.mileager.core.model.TripReviewPolicy
import com.daviddegner.mileager.ui.components.BackButton
import com.daviddegner.mileager.ui.components.ClassificationSelector
import com.daviddegner.mileager.ui.components.RouteSketch
import com.daviddegner.mileager.ui.components.UiFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripDetailScreen(onBack: () -> Unit, viewModel: TripDetailViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.trip_details)) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (state.trip != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.delete_trip))
                        }
                    }
                },
            )
        },
    ) { padding ->
        val trip = state.trip
        if (trip == null) {
            if (!state.loading) Text(stringResource(R.string.trip_not_found), Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        val form = state.form
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val route = trip.routeCoordinates()
            if (route.size >= 2) {
                Card(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                    RouteSketch(route, stringResource(R.string.route_map_description), Modifier.fillMaxSize())
                }
            }
            Text(UiFormat.dateTime(trip.startAt), style = MaterialTheme.typography.titleMedium)
            Text(
                "${DistanceFormatting.display(trip.reportableDistanceMeters, state.distanceUnit)} · " +
                    stringResource(R.string.duration_minutes, (trip.durationSeconds / 60).toInt()),
                style = MaterialTheme.typography.bodyLarge,
            )
            ClassificationSelector(trip.classification, viewModel::setClassification)
            val attention = TripReviewPolicy.actionableAttentionReasons(trip.attentionReasons)
            if (attention.isNotEmpty()) {
                Card {
                    Column(Modifier.padding(12.dp)) {
                        Text(stringResource(R.string.attention_title), style = MaterialTheme.typography.titleSmall)
                        attention.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    }
                }
            }
            OutlinedTextField(
                value = form.businessPurpose,
                onValueChange = { v -> viewModel.updateForm { it.copy(businessPurpose = v) } },
                label = { Text(stringResource(R.string.field_business_purpose)) },
                isError = TripReviewPolicy.isMissingBusinessPurpose(trip.classification, form.businessPurpose),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.startAddress,
                onValueChange = { v -> viewModel.updateForm { it.copy(startAddress = v) } },
                label = { Text(stringResource(R.string.field_start_address)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.endAddress,
                onValueChange = { v -> viewModel.updateForm { it.copy(endAddress = v) } },
                label = { Text(stringResource(R.string.field_end_address)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.distanceOverride,
                onValueChange = { v -> viewModel.updateForm { it.copy(distanceOverride = v) } },
                label = { Text(stringResource(R.string.field_distance_override, state.distanceUnit.symbol)) },
                supportingText = {
                    Text(stringResource(R.string.field_distance_override_hint, DistanceFormatting.display(trip.distanceMeters, state.distanceUnit)))
                },
                isError = state.error == FormError.INVALID_DISTANCE,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = form.tolls,
                    onValueChange = { v -> viewModel.updateForm { it.copy(tolls = v) } },
                    label = { Text(stringResource(R.string.field_tolls)) },
                    isError = state.error == FormError.INVALID_TOLLS,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = form.parking,
                    onValueChange = { v -> viewModel.updateForm { it.copy(parking = v) } },
                    label = { Text(stringResource(R.string.field_parking)) },
                    isError = state.error == FormError.INVALID_PARKING,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = form.notes,
                onValueChange = { v -> viewModel.updateForm { it.copy(notes = v) } },
                label = { Text(stringResource(R.string.field_notes)) },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            state.error?.let { Text(it.message(), color = MaterialTheme.colorScheme.error) }
            Button(onClick = viewModel::save, enabled = state.hasChanges, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (state.saved && !state.hasChanges) R.string.saved else R.string.save))
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.delete_trip_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.delete() }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun FormError.message(): String = stringResource(
    when (this) {
        FormError.INVALID_TOLLS -> R.string.error_tolls
        FormError.INVALID_PARKING -> R.string.error_parking
        FormError.INVALID_DISTANCE -> R.string.error_distance
        FormError.TRIP_MISSING -> R.string.trip_not_found
    },
)
