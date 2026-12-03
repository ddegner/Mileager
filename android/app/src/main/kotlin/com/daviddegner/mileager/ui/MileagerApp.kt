package com.daviddegner.mileager.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.daviddegner.mileager.R
import com.daviddegner.mileager.core.detection.MotionHint
import com.daviddegner.mileager.tracking.TrackingService
import com.daviddegner.mileager.ui.detail.TripDetailScreen
import com.daviddegner.mileager.ui.manual.ManualTripScreen
import com.daviddegner.mileager.ui.navigation.ManualTripRoute
import com.daviddegner.mileager.ui.navigation.OnboardingRoute
import com.daviddegner.mileager.ui.navigation.ReportsRoute
import com.daviddegner.mileager.ui.navigation.SettingsRoute
import com.daviddegner.mileager.ui.navigation.TripDetailRoute
import com.daviddegner.mileager.ui.navigation.TripsRoute
import com.daviddegner.mileager.ui.onboarding.OnboardingScreen
import com.daviddegner.mileager.ui.reports.ReportsScreen
import com.daviddegner.mileager.ui.settings.SettingsScreen
import com.daviddegner.mileager.ui.trips.TripsScreen
import kotlin.reflect.KClass

private data class TopLevel(val route: Any, val routeClass: KClass<*>, val label: Int, val icon: ImageVector)

private val topLevels = listOf(
    TopLevel(TripsRoute, TripsRoute::class, R.string.nav_trips, Icons.AutoMirrored.Filled.List),
    TopLevel(ReportsRoute, ReportsRoute::class, R.string.nav_reports, Icons.Filled.Assessment),
    TopLevel(SettingsRoute, SettingsRoute::class, R.string.nav_settings, Icons.Filled.Settings),
)

/** App shell: bottom bar on phones, navigation rail on tablets and foldables. */
@Composable
fun MileagerApp(appViewModel: AppViewModel = hiltViewModel()) {
    val startState by appViewModel.onboardingComplete.collectAsStateWithLifecycle()
    val onboardingComplete = startState ?: return // Wait for preferences before choosing a start screen.
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val destination = backStack?.destination
    val context = LocalContext.current
    val showNavigation = topLevels.any { top -> destination?.hasRoute(top.routeClass) == true }

    fun navigateTopLevel(route: Any) = navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }

    val adaptiveType = NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(currentWindowAdaptiveInfoV2())
    NavigationSuiteScaffold(
        // Onboarding, trip detail, and manual entry are full-screen tasks without the bar.
        layoutType = if (showNavigation) adaptiveType else NavigationSuiteType.None,
        navigationSuiteItems = {
            if (showNavigation) {
                topLevels.forEach { top ->
                    item(
                        selected = destination?.hasRoute(top.routeClass) == true,
                        onClick = { navigateTopLevel(top.route) },
                        icon = { Icon(top.icon, contentDescription = null) },
                        label = { Text(stringResource(top.label)) },
                    )
                }
            }
        },
    ) {
        NavHost(navController, startDestination = if (onboardingComplete) TripsRoute else OnboardingRoute) {
            composable<OnboardingRoute> {
                OnboardingScreen(onFinished = {
                    navController.navigate(TripsRoute) { popUpTo<OnboardingRoute> { inclusive = true } }
                })
            }
            composable<TripsRoute> {
                TripsScreen(
                    onOpenTrip = { navController.navigate(TripDetailRoute(it)) },
                    onAddTrip = { navController.navigate(ManualTripRoute) },
                    onOpenSettings = { navigateTopLevel(SettingsRoute) },
                    onStartDrive = { TrackingService.start(context, TrackingService.ACTION_MOTION, MotionHint.AUTOMOTIVE) },
                    onEndDrive = { TrackingService.start(context, TrackingService.ACTION_END_DRIVE) },
                )
            }
            composable<ReportsRoute> { ReportsScreen() }
            composable<SettingsRoute> { SettingsScreen(onReviewPermissions = { navController.navigate(OnboardingRoute) }) }
            composable<TripDetailRoute> { TripDetailScreen(onBack = navController::navigateUp) }
            composable<ManualTripRoute> {
                ManualTripScreen(
                    onBack = navController::navigateUp,
                    onSaved = { id ->
                        navController.navigate(TripDetailRoute(id)) { popUpTo<ManualTripRoute> { inclusive = true } }
                    },
                )
            }
        }
    }
}
