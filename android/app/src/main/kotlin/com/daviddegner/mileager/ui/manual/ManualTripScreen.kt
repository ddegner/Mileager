package com.daviddegner.mileager.ui.manual

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import com.daviddegner.mileager.ui.components.BackButton
import com.daviddegner.mileager.ui.components.ClassificationSelector
import com.daviddegner.mileager.ui.components.UiFormat
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset

private enum class Picker { DATE, START, END }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualTripScreen(onBack: () -> Unit, onSaved: (String) -> Unit, viewModel: ManualTripViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var picker by rememberSaveable { mutableStateOf<Picker?>(null) }
    LaunchedEffect(state.savedTripId) { state.savedTripId?.let(onSaved) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.manual_trip_title)) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(onClick = { picker = Picker.DATE }, modifier = Modifier.fillMaxWidth()) {
                Text("${stringResource(R.string.field_date)}: ${UiFormat.date(state.date)}")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { picker = Picker.START }, modifier = Modifier.weight(1f)) {
                    Text("${stringResource(R.string.field_start_time)}: ${UiFormat.time(state.startTime)}")
                }
                OutlinedButton(onClick = { picker = Picker.END }, modifier = Modifier.weight(1f)) {
                    Text("${stringResource(R.string.field_end_time)}: ${UiFormat.time(state.endTime)}")
                }
            }
            OutlinedTextField(
                value = state.startAddress,
                onValueChange = { v -> viewModel.update { it.copy(startAddress = v) } },
                label = { Text(stringResource(R.string.field_start_address)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.endAddress,
                onValueChange = { v -> viewModel.update { it.copy(endAddress = v) } },
                label = { Text(stringResource(R.string.field_end_address)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.distance,
                onValueChange = { v -> viewModel.update { it.copy(distance = v) } },
                label = { Text(stringResource(R.string.field_distance, state.distanceUnit.symbol)) },
                isError = state.error == ManualTripError.INVALID_DISTANCE,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            Text(stringResource(R.string.field_classification), style = MaterialTheme.typography.labelLarge)
            ClassificationSelector(state.classification, { c -> viewModel.update { it.copy(classification = c) } })
            OutlinedTextField(
                value = state.businessPurpose,
                onValueChange = { v -> viewModel.update { it.copy(businessPurpose = v) } },
                label = { Text(stringResource(R.string.field_business_purpose)) },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.notes,
                onValueChange = { v -> viewModel.update { it.copy(notes = v) } },
                label = { Text(stringResource(R.string.field_notes)) },
                modifier = Modifier.fillMaxWidth(),
            )
            state.error?.let {
                Text(
                    stringResource(if (it == ManualTripError.INVALID_DISTANCE) R.string.error_distance else R.string.error_end_before_start),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Button(onClick = viewModel::save, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.save)) }
        }
    }

    when (picker) {
        Picker.DATE -> {
            val dateState = rememberDatePickerState(
                initialSelectedDateMillis = state.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(onClick = {
                        dateState.selectedDateMillis?.let { millis ->
                            viewModel.update { it.copy(date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()) }
                        }
                        picker = null
                    }) { Text(stringResource(R.string.ok)) }
                },
                dismissButton = { TextButton(onClick = { picker = null }) { Text(stringResource(R.string.cancel)) } },
            ) { DatePicker(dateState) }
        }
        Picker.START, Picker.END -> {
            val initial = if (picker == Picker.START) state.startTime else state.endTime
            val timeState = rememberTimePickerState(initial.hour, initial.minute)
            AlertDialog(
                onDismissRequest = { picker = null },
                confirmButton = {
                    TextButton(onClick = {
                        val time = LocalTime.of(timeState.hour, timeState.minute)
                        viewModel.update { if (picker == Picker.START) it.copy(startTime = time) else it.copy(endTime = time) }
                        picker = null
                    }) { Text(stringResource(R.string.ok)) }
                },
                dismissButton = { TextButton(onClick = { picker = null }) { Text(stringResource(R.string.cancel)) } },
                text = { TimePicker(timeState) },
            )
        }
        null -> Unit
    }
}
