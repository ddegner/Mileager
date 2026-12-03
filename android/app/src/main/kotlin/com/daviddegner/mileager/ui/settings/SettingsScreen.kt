package com.daviddegner.mileager.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daviddegner.mileager.R
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.IrsBusinessRate
import com.daviddegner.mileager.ui.components.UiFormat
import java.time.Duration
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onReviewPermissions: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshReadiness()
        onPauseOrDispose {}
    }
    val prefs = state.preferences

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_settings)) }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
            SectionTitle(stringResource(R.string.settings_tracking))
            ListItem(
                supportingContent = { Text(stringResource(R.string.settings_automatic_summary)) },
                trailingContent = {
                    Switch(
                        checked = prefs.automaticTrackingEnabled && state.readiness.canTrackAutomatically,
                        onCheckedChange = { enabled ->
                            if (enabled && !state.readiness.canTrackAutomatically) onReviewPermissions()
                            else viewModel.setAutomaticTracking(enabled)
                        },
                    )
                },
            ) { Text(stringResource(R.string.settings_automatic)) }
            if (!state.readiness.canTrackAutomatically) {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    Text(stringResource(R.string.settings_permissions_missing), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onReviewPermissions) { Text(stringResource(R.string.settings_open_permissions)) }
                }
            }
            if (prefs.automaticTrackingEnabled) {
                val pausedUntil = prefs.trackingPausedUntil?.takeIf { prefs.isTrackingPaused(state.now) }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pausedUntil != null) {
                        Column {
                            Text(stringResource(R.string.settings_paused_until, UiFormat.dateTime(pausedUntil)))
                            OutlinedButton(onClick = viewModel::resume) { Text(stringResource(R.string.settings_resume)) }
                        }
                    } else {
                        OutlinedButton(onClick = { viewModel.pauseFor(Duration.ofHours(1)) }) { Text(stringResource(R.string.settings_pause_hour)) }
                        OutlinedButton(onClick = { viewModel.pauseFor(Duration.ofHours(24)) }) { Text(stringResource(R.string.settings_pause_day)) }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionTitle(stringResource(R.string.settings_units))
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.settings_distance_unit), style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    DistanceUnit.entries.forEachIndexed { index, unit ->
                        SegmentedButton(
                            selected = prefs.distanceUnit == unit,
                            onClick = { viewModel.setDistanceUnit(unit) },
                            shape = SegmentedButtonDefaults.itemShape(index, DistanceUnit.entries.size),
                            label = { Text(stringResource(if (unit == DistanceUnit.MILES) R.string.unit_miles else R.string.unit_kilometers)) },
                        )
                    }
                }
                var currency by rememberSaveable(prefs.currencyCode) { mutableStateOf(prefs.currencyCode) }
                var currencyError by rememberSaveable { mutableStateOf(false) }
                OutlinedTextField(
                    value = currency,
                    onValueChange = {
                        currency = it.take(3)
                        currencyError = currency.length == 3 && !viewModel.setCurrency(currency)
                    },
                    label = { Text(stringResource(R.string.settings_currency)) },
                    isError = currencyError,
                    supportingText = { if (currencyError) Text(stringResource(R.string.settings_currency_invalid)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val rateUnit = prefs.distanceUnit
                val existing = prefs.customRate?.convertedTo(rateUnit)?.amountPerUnit
                var rate by rememberSaveable(existing, rateUnit) {
                    mutableStateOf(existing?.let { String.format(Locale.getDefault(), "%.3f", it) }.orEmpty())
                }
                var rateError by rememberSaveable { mutableStateOf(false) }
                OutlinedTextField(
                    value = rate,
                    onValueChange = {
                        rate = it
                        rateError = !viewModel.setCustomRate(it, rateUnit)
                    },
                    label = { Text(stringResource(R.string.settings_rate, rateUnit.symbol)) },
                    isError = rateError,
                    supportingText = {
                        when {
                            rateError -> Text(stringResource(R.string.settings_rate_invalid))
                            prefs.customRate == null && prefs.currencyCode == "USD" ->
                                Text(stringResource(R.string.settings_rate_irs, UiFormat.money(IrsBusinessRate.BUNDLED_CURRENT.amountPerMile, "USD")))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            SectionTitle(stringResource(R.string.settings_privacy))
            Text(
                stringResource(R.string.settings_privacy_text),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}
