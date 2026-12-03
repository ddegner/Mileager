package com.daviddegner.mileager.ui.reports

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.data.repository.TripRepository
import com.daviddegner.mileager.core.model.ReportExport
import com.daviddegner.mileager.core.model.ReportFormatting
import com.daviddegner.mileager.core.model.ReportPeriod
import com.daviddegner.mileager.core.model.ReportSummary
import com.daviddegner.mileager.core.model.DistanceUnit
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.YearMonth
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class ExportFormat { CANONICAL_CSV, QUICKBOOKS_CSV }

/** A file the screen should write and hand to the share sheet. */
data class ExportFile(val baseFilename: String, val csv: String)

sealed interface ReportsEvent {
    data class Share(val file: ExportFile) : ReportsEvent
    data object NothingToExport : ReportsEvent
}

data class ReportsUiState(
    val loading: Boolean = true,
    val periods: List<ReportPeriod> = emptyList(),
    val selected: ReportPeriod? = null,
    val summary: ReportSummary? = null,
    val unresolvedInPeriod: Int = 0,
    val distanceUnit: DistanceUnit = DistanceUnit.MILES,
    val currencyCode: String = "USD",
    val requiresCustomRate: Boolean = false,
)

@HiltViewModel
class ReportsViewModel @Inject constructor(
    private val trips: TripRepository,
    private val preferences: PreferencesRepository,
    private val clock: Clock,
) : ViewModel() {
    private val selection = MutableStateFlow<ReportPeriod?>(null)
    private val events = Channel<ReportsEvent>(Channel.BUFFERED)
    // Fair lock: exports finish, and their share sheets open, in the order they were requested.
    private val exportLock = Mutex()
    val eventFlow = events.receiveAsFlow()

    val uiState: StateFlow<ReportsUiState> = combine(trips.observeTrips(), preferences.preferences, selection) { all, prefs, selected ->
        val zone = clock.zone
        val months = all.map { YearMonth.from(it.startAt.atZone(zone)) }.toSortedSet(reverseOrder())
        val current = YearMonth.from(clock.instant().atZone(zone))
        val monthPeriods = (months + current).toSortedSet(reverseOrder()).map { ReportPeriod.Month(it) }
        val yearPeriods = monthPeriods.map { it.month.year }.distinct().map { ReportPeriod.Year(it) }
        val period = selected ?: ReportPeriod.Month(current)
        val inPeriod = ReportExport.tripsInPeriod(all, period, zone)
        val formatting = ReportFormatting(prefs.distanceUnit, prefs.currencyCode, zone)
        ReportsUiState(
            loading = false,
            periods = monthPeriods + yearPeriods,
            selected = period,
            summary = ReportExport.summary(inPeriod, prefs.rateSchedule, formatting),
            unresolvedInPeriod = inPeriod.count { it.isUnresolved },
            distanceUnit = prefs.distanceUnit,
            currencyCode = prefs.currencyCode,
            requiresCustomRate = prefs.requiresCustomRate,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ReportsUiState())

    fun select(period: ReportPeriod) {
        selection.value = period
    }

    fun export(format: ExportFormat) {
        val period = uiState.value.selected ?: return
        viewModelScope.launch { exportLock.withLock { export(format, period) } }
    }

    private suspend fun export(format: ExportFormat, period: ReportPeriod) {
        val prefs = preferences.preferences.first()
        val zone = clock.zone
        // Fresh from the database at export time, like iOS: never a cached report.
        val inPeriod = ReportExport.tripsInPeriod(
            trips.tripsStartingBetween(period.start(zone), period.endExclusive(zone)),
            period,
            zone,
        )
        val event = when (format) {
            ExportFormat.CANONICAL_CSV ->
                if (inPeriod.isEmpty()) ReportsEvent.NothingToExport
                else ReportsEvent.Share(
                    ExportFile(
                        period.baseFilename,
                        ReportExport.canonicalCsv(inPeriod, prefs.rateSchedule, ReportFormatting(prefs.distanceUnit, prefs.currencyCode, zone)),
                    ),
                )
            ExportFormat.QUICKBOOKS_CSV ->
                ReportExport.quickBooksCsv(inPeriod, zone)
                    ?.let { ReportsEvent.Share(ExportFile("${period.baseFilename}-QuickBooks", it)) }
                    ?: ReportsEvent.NothingToExport
        }
        events.send(event)
    }
}
