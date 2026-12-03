package com.daviddegner.mileager.core.detection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FixtureReplayTest {
    private var nextId = 0
    private fun detector() = TripDetector(idFactory = { "trip-${nextId++}" })

    @Test fun shortErrandIsOneDriveEndingAtTheStopDeadline() {
        val trips = detector().replay(Fixtures.load("short_errand.json"))
        assertEquals(1, trips.size)
        val trip = trips.single()
        assertEquals(millis("2026-05-23T12:00:00Z"), trip.startAtMillis)
        // Last movement 12:08 + 180 s stop timeout.
        assertEquals(millis("2026-05-23T12:11:00Z"), trip.endAtMillis)
        assertEquals(40.7484, trip.route.last().latitude, 1e-9)
        assertTrue("distance ${trip.distanceMeters}", trip.distanceMeters in 4_500.0..6_500.0)
    }

    @Test fun walkingExitAfterLongGapEndsAtPedestrianDeadline() {
        val trips = detector().replay(Fixtures.load("long_gap_walking_exit.json"))
        val trip = trips.single()
        assertEquals(millis("2026-05-31T18:00:00Z"), trip.startAtMillis)
        // Last movement 18:00:50 + 90 s pedestrian-exit timeout.
        assertEquals(millis("2026-05-31T18:02:20Z"), trip.endAtMillis)
        assertEquals(2, trip.sampleCount)
        assertEquals(1_001.7, trip.distanceMeters, 5.0)
    }

    @Test fun farmersMarketRoundTripIsTwoDrives() {
        val trips = detector().replay(Fixtures.load("farmers_market_roundtrip.json"))
        assertEquals(2, trips.size)
        val (outbound, inbound) = trips
        assertEquals(millis("2026-05-31T17:23:00Z"), outbound.startAtMillis)
        assertEquals(millis("2026-05-31T17:41:00Z"), outbound.endAtMillis)
        assertEquals(millis("2026-05-31T19:13:00Z"), inbound.startAtMillis)
        assertEquals(millis("2026-05-31T19:21:00Z"), inbound.endAtMillis)
        // The ambiguous fast "walking" fix mid-drive does not split the outbound leg.
        assertTrue("outbound ${outbound.distanceMeters}", outbound.distanceMeters in 3_400.0..3_600.0)
        assertTrue("inbound ${inbound.distanceMeters}", inbound.distanceMeters in 3_400.0..3_600.0)
    }
}
