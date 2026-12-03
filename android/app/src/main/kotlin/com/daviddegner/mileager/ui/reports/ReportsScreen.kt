package com.daviddegner.mileager.ui.reports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daviddegner.mileager.R
import com.daviddegner.mileager.core.model.DistanceFormatting
import com.daviddegner.mileager.export.ReportFileExporter
import com.daviddegner.mileager.ui.components.UiFormat
import com.daviddegner.mileager.ui.components.label

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(viewModel: ReportsViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val exporter = remember(context) { ReportFileExporter(context.applicationContext) }
    val snackbar = remember { SnackbarHostState() }
    val nothingToExport = stringResource(R.string.export_nothing)
    val shareTitle = stringResource(R.string.export_share_title)

    LaunchedEffect(viewModel) {
        viewModel.eventFlow.collect { event ->
            when (event) {
                is ReportsEvent.Share -> {
                    val uri = exporter.writeCsv(event.file.baseFilename, event.file.csv)
                    context.startActivity(exporter.shareIntent(uri, shareTitle))
                }
                ReportsEvent.NothingToExport -> snackbar.showSnackbar(nothingToExport)
            }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_reports)) }) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("${stringResource(R.string.report_period)}: ${state.selected?.label().orEmpty()}", modifier = Modifier.weight(1f))
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    state.periods.forEach { period ->
                        DropdownMenuItem(text = { Text(period.label()) }, onClick = { viewModel.select(period); expanded = false })
                    }
                }
            }
            state.summary?.let { summary ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryRow(stringResource(R.string.report_business_miles), DistanceFormatting.display(summary.businessMeters, state.distanceUnit))
                        SummaryRow(stringResource(R.string.report_business_trips), summary.businessTripCount.toString())
                        if (!state.requiresCustomRate) {
                            SummaryRow(stringResource(R.string.report_mileage_amount), UiFormat.money(summary.mileageAmount, state.currencyCode))
                            SummaryRow(stringResource(R.string.report_fees), UiFormat.money(summary.tollsAndParking, state.currencyCode))
                            SummaryRow(stringResource(R.string.report_total), UiFormat.money(summary.totalAmount, state.currencyCode), emphasized = true)
                        }
                    }
                }
            }
            if (state.requiresCustomRate) {
                Text(stringResource(R.string.report_custom_rate_needed), color = MaterialTheme.colorScheme.error)
            }
            if (state.unresolvedInPeriod > 0) {
                Text(pluralStringResource(R.plurals.report_unresolved, state.unresolvedInPeriod, state.unresolvedInPeriod), style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = { viewModel.export(ExportFormat.CANONICAL_CSV) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.export_csv))
            }
            OutlinedButton(onClick = { viewModel.export(ExportFormat.QUICKBOOKS_CSV) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.export_quickbooks))
            }
            Text(
                stringResource(R.string.report_disclaimer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, emphasized: Boolean = false) {
    val style = if (emphasized) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = style, modifier = Modifier.weight(1f))
        Text(value, style = style)
    }
}
