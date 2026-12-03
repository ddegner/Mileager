package com.daviddegner.mileager.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await

/** What automatic tracking still needs before it can work. */
data class TrackingReadiness(
    val fineLocation: Boolean,
    val backgroundLocation: Boolean,
    val activityRecognition: Boolean,
    val notifications: Boolean,
) {
    val canTrackAutomatically: Boolean get() = fineLocation && backgroundLocation && activityRecognition
}

/** Subscribes to or unsubscribes from activity-recognition driving transitions. */
@Singleton
class TrackingController @Inject constructor(@ApplicationContext private val context: Context) : TrackingScheduler {

    override fun readiness(): TrackingReadiness = TrackingReadiness(
        fineLocation = granted(Manifest.permission.ACCESS_FINE_LOCATION),
        backgroundLocation = granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION),
        activityRecognition = granted(Manifest.permission.ACTIVITY_RECOGNITION),
        notifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || granted(Manifest.permission.POST_NOTIFICATIONS),
    )

    /** Registers when [enabled] and permitted; otherwise unregisters. Safe to call repeatedly. */
    @SuppressLint("MissingPermission") // Guarded by readiness().
    override suspend fun sync(enabled: Boolean) {
        val client = ActivityRecognition.getClient(context)
        runCatching {
            if (enabled && readiness().canTrackAutomatically) {
                client.requestActivityTransitionUpdates(transitionRequest(), pendingIntent()).await()
            } else if (readiness().activityRecognition) {
                client.removeActivityTransitionUpdates(pendingIntent()).await()
            }
        }
    }

    private fun transitionRequest(): ActivityTransitionRequest {
        val activities = listOf(
            DetectedActivity.IN_VEHICLE,
            DetectedActivity.WALKING,
            DetectedActivity.ON_BICYCLE,
            DetectedActivity.STILL,
        )
        val transitions = activities.flatMap { activity ->
            listOf(ActivityTransition.ACTIVITY_TRANSITION_ENTER, ActivityTransition.ACTIVITY_TRANSITION_EXIT).map { type ->
                ActivityTransition.Builder().setActivityType(activity).setActivityTransition(type).build()
            }
        }
        return ActivityTransitionRequest(transitions)
    }

    // Activity recognition fills the intent's extras, so the PendingIntent must be mutable.
    private fun pendingIntent(): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, ActivityTransitionReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
