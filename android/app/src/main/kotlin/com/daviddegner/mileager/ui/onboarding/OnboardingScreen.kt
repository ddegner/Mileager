package com.daviddegner.mileager.ui.onboarding

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.daviddegner.mileager.R

/**
 * Asks for each permission in context, one at a time, in the order Android requires:
 * foreground location before background location. Every step can be skipped; the app
 * still works for manual trips.
 */
@Composable
fun OnboardingScreen(onFinished: () -> Unit, viewModel: OnboardingViewModel = hiltViewModel()) {
    val readiness by viewModel.readiness.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    val requestPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.refresh()
    }
    val step = readiness.nextStep()

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.onboarding_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.onboarding_body), style = MaterialTheme.typography.bodyLarge)

        val (title, why) = when (step) {
            OnboardingStep.LOCATION -> R.string.onboarding_location to R.string.onboarding_location_why
            OnboardingStep.BACKGROUND_LOCATION -> R.string.onboarding_background to R.string.onboarding_background_why
            OnboardingStep.ACTIVITY_RECOGNITION -> R.string.onboarding_activity to R.string.onboarding_activity_why
            OnboardingStep.NOTIFICATIONS -> R.string.onboarding_notifications to R.string.onboarding_notifications_why
            OnboardingStep.DONE -> null to null
        }
        if (title != null && why != null) {
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(why), style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = {
                    when (step) {
                        OnboardingStep.LOCATION -> requestPermissions.launch(
                            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                        )
                        OnboardingStep.BACKGROUND_LOCATION ->
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                // Android 11+ only grants "all the time" from the app's settings page.
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                                )
                            } else {
                                requestPermissions.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION))
                            }
                        OnboardingStep.ACTIVITY_RECOGNITION -> requestPermissions.launch(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION))
                        OnboardingStep.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            requestPermissions.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        }
                        OnboardingStep.DONE -> Unit
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.onboarding_continue)) }
            TextButton(onClick = { viewModel.finish(onFinished) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.onboarding_skip))
            }
            Text(stringResource(R.string.onboarding_manual_only), style = MaterialTheme.typography.bodySmall)
        } else {
            Button(onClick = { viewModel.finish(onFinished) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.onboarding_done))
            }
        }
    }
}
