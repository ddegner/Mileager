package com.daviddegner.mileager.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.detection.MotionHint
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import dagger.hilt.android.AndroidEntryPoint
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Receives activity-recognition transitions. Entering a vehicle starts the tracking
 * service (an allowed background foreground-service start); leaving one is forwarded
 * to a running service as parking evidence.
 */
@AndroidEntryPoint
class ActivityTransitionReceiver : BroadcastReceiver() {
    @Inject lateinit var preferences: PreferencesRepository
    @Inject lateinit var statusHolder: DriveStatusHolder

    override fun onReceive(context: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        val events = ActivityTransitionResult.extractResult(intent)?.transitionEvents.orEmpty()
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                val prefs = preferences.preferences.first()
                if (!prefs.automaticTrackingEnabled || prefs.isTrackingPaused(Instant.now())) return@launch
                for (event in events) {
                    val hint = event.activityType.toMotionHint() ?: continue
                    val entered = event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER
                    when {
                        hint == MotionHint.AUTOMOTIVE && entered ->
                            TrackingService.start(context, TrackingService.ACTION_VEHICLE_ENTERED)
                        statusHolder.status.value == DriveStatus.Waiting -> Unit
                        hint == MotionHint.AUTOMOTIVE ->
                            TrackingService.start(context, TrackingService.ACTION_MOTION, MotionHint.STATIONARY)
                        entered -> TrackingService.start(context, TrackingService.ACTION_MOTION, hint)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

internal fun Int.toMotionHint(): MotionHint? = when (this) {
    DetectedActivity.IN_VEHICLE -> MotionHint.AUTOMOTIVE
    DetectedActivity.WALKING, DetectedActivity.ON_FOOT -> MotionHint.WALKING
    DetectedActivity.RUNNING -> MotionHint.RUNNING
    DetectedActivity.ON_BICYCLE -> MotionHint.CYCLING
    DetectedActivity.STILL -> MotionHint.STATIONARY
    else -> null
}
