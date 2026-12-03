package com.daviddegner.mileager.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daviddegner.mileager.core.model.TripClassification
import com.daviddegner.mileager.testing.trip
import com.daviddegner.mileager.tracking.DriveStatus
import com.daviddegner.mileager.ui.theme.MileagerTheme
import com.daviddegner.mileager.ui.trips.MonthSection
import com.daviddegner.mileager.ui.trips.TripFilter
import com.daviddegner.mileager.ui.trips.TripsContent
import com.daviddegner.mileager.ui.trips.TripsUiState
import java.time.Instant
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Renders the stateless trips list under Robolectric: no device or emulator needed. */
@RunWith(AndroidJUnit4::class)
class TripsContentTest {
    @get:Rule val compose = createComposeRule()

    private val unreviewed = trip("t1", "2026-09-10T14:00:00Z", startAddress = "Studio", endAddress = "Gallery")
    private val business = trip("t2", "2026-09-11T14:00:00Z", TripClassification.BUSINESS)

    private fun render(state: TripsUiState, onClassify: (String, TripClassification) -> Unit = { _, _ -> }, onOpen: (String) -> Unit = {}) =
        compose.setContent {
            MileagerTheme(dynamicColor = false) {
                TripsContent(state, {}, onOpen, onClassify, {}, {}, {}, {})
            }
        }

    @Test fun showsTripsWithQuickClassification() {
        val classified = mutableListOf<Pair<String, TripClassification>>()
        var opened: String? = null
        render(
            TripsUiState(
                loading = false,
                filter = TripFilter.ALL,
                sections = listOf(MonthSection(YearMonth.of(2026, 9), listOf(business, unreviewed), business.distanceMeters)),
                needsReviewCount = 1,
            ),
            onClassify = { id, c -> classified += id to c },
            onOpen = { opened = it },
        )
        compose.onNodeWithText("Needs Review (1)").assertIsDisplayed()
        compose.onNodeWithText("Studio to Gallery").assertIsDisplayed()
        compose.onNodeWithText("Needs a business purpose").assertIsDisplayed()
        compose.onNodeWithTag("trips_list").performScrollToNode(hasText("Personal"))
        compose.onNodeWithText("Personal").performClick()
        assertEquals(listOf("t1" to TripClassification.PERSONAL), classified)
        compose.onNodeWithTag("trips_list").performScrollToNode(hasTestTag("trip_t2"))
        compose.onNodeWithTag("trip_t2").performClick()
        assertEquals("t2", opened)
    }

    @Test fun recordingStatusOffersEndDrive() {
        render(
            TripsUiState(
                loading = false,
                driveStatus = DriveStatus.Recording(Instant.parse("2026-09-10T14:00:00Z"), 1_609.344),
                automaticTrackingEnabled = true,
            ),
        )
        compose.onNodeWithText("Recording a drive · 1.0 mi").assertIsDisplayed()
        compose.onNodeWithText("End drive").assertIsDisplayed()
        compose.onNodeWithText("You're all caught up. New drives appear here for review.").assertIsDisplayed()
    }
}
