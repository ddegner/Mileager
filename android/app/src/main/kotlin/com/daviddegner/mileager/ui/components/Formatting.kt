package com.daviddegner.mileager.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.daviddegner.mileager.R
import com.daviddegner.mileager.core.model.ReportPeriod
import com.daviddegner.mileager.core.model.TripClassification
import java.text.NumberFormat
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import java.util.Locale

object UiFormat {
    private val monthFormatter = DateTimeFormatter.ofPattern("LLLL yyyy")
    private val dateTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    private val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    private val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

    fun month(month: YearMonth): String = monthFormatter.withLocale(Locale.getDefault()).format(month)
    fun dateTime(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): String = dateTime.format(instant.atZone(zone))
    fun date(value: java.time.temporal.TemporalAccessor): String = date.format(value)
    fun time(value: java.time.temporal.TemporalAccessor): String = time.format(value)

    fun money(amount: Double, currencyCode: String): String {
        val format = NumberFormat.getCurrencyInstance()
        runCatching { format.currency = Currency.getInstance(currencyCode) }
        return format.format(amount)
    }
}

@Composable
fun TripClassification?.label(): String = when (this) {
    TripClassification.BUSINESS -> stringResource(R.string.classification_business)
    TripClassification.PERSONAL -> stringResource(R.string.classification_personal)
    TripClassification.NOT_A_DRIVE -> stringResource(R.string.classification_not_a_drive)
    null -> stringResource(R.string.classification_unreviewed)
}

@Composable
fun ReportPeriod.label(): String = when (this) {
    is ReportPeriod.Month -> UiFormat.month(month)
    is ReportPeriod.Year -> stringResource(R.string.year_label, year)
}
