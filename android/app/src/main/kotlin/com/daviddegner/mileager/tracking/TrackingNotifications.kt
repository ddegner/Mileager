package com.daviddegner.mileager.tracking

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.daviddegner.mileager.MainActivity
import com.daviddegner.mileager.R
import com.daviddegner.mileager.core.model.DistanceFormatting
import com.daviddegner.mileager.core.model.DistanceUnit

object TrackingNotifications {
    const val TRACKING_CHANNEL = "tracking"
    const val TRIPS_CHANNEL = "trips"
    const val TRACKING_NOTIFICATION_ID = 1

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    TRACKING_CHANNEL,
                    context.getString(R.string.channel_tracking),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply { description = context.getString(R.string.channel_tracking_description) },
                NotificationChannel(
                    TRIPS_CHANNEL,
                    context.getString(R.string.channel_trips),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = context.getString(R.string.channel_trips_description) },
            ),
        )
    }

    fun tracking(context: Context, status: DriveStatus, unit: DistanceUnit): Notification {
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, TRACKING_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        return when (status) {
            is DriveStatus.Recording -> builder
                .setContentTitle(context.getString(R.string.notification_recording_title))
                .setContentText(DistanceFormatting.display(status.distanceMeters, unit))
                .setUsesChronometer(true)
                .setWhen(status.startedAt.toEpochMilli())
                .addAction(0, context.getString(R.string.action_end_drive), TrackingService.endDriveIntent(context))
                .build()
            else -> builder
                .setContentTitle(context.getString(R.string.notification_detecting_title))
                .setContentText(context.getString(R.string.notification_detecting_text))
                .build()
        }
    }

    fun tripSaved(context: Context, distanceText: String): Notification =
        NotificationCompat.Builder(context, TRIPS_CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.notification_trip_saved_title))
            .setContentText(context.getString(R.string.notification_trip_saved_text, distanceText))
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    1,
                    Intent(context, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
}
