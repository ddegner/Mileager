package com.daviddegner.mileager.ui.navigation

import kotlinx.serialization.Serializable

@Serializable data object OnboardingRoute
@Serializable data object TripsRoute
@Serializable data object ReportsRoute
@Serializable data object SettingsRoute
@Serializable data object ManualTripRoute
@Serializable data class TripDetailRoute(val tripId: String)
