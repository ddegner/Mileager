package com.daviddegner.mileager.tracking

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Looper
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import com.daviddegner.mileager.core.detection.DetectorEvent
import com.daviddegner.mileager.core.detection.DetectorOutput
import com.daviddegner.mileager.core.detection.DetectorPhase
import com.daviddegner.mileager.core.detection.LocationSample
import com.daviddegner.mileager.core.detection.MotionHint
import com.daviddegner.mileager.core.model.DistanceFormatting
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.work.AddressLookupWorker
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that records drives. It starts when activity recognition reports
 * entering a vehicle (or the user starts a drive), feeds GPS fixes into [DriveSession],
 * and stops itself once the detector has been idle for [IDLE_SHUTDOWN_MILLIS].
 */
@AndroidEntryPoint
class TrackingService : LifecycleService() {
    @Inject lateinit var session: DriveSession
    @Inject lateinit var statusHolder: DriveStatusHolder
    @Inject lateinit var preferences: PreferencesRepository

    private lateinit var locationClient: FusedLocationProviderClient
    private var distanceUnit = DistanceUnit.MILES
    private var idleSinceMillis = System.currentTimeMillis()
    private var started = false

    private val locationCallback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val received = System.currentTimeMillis()
            lifecycleScope.launch {
                result.locations.forEach { location -> dispatch(DetectorEvent.Location(location.toSample(), received)) }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        locationClient = LocationServices.getFusedLocationProviderClient(this)
        session.onTripSaved = { trip ->
            AddressLookupWorker.enqueue(this)
            notifyTripSaved(DistanceFormatting.display(trip.distanceMeters, distanceUnit))
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (!hasLocationPermission()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            promoteToForeground(DriveStatus.Detecting)
            lifecycleScope.launch { startTracking() }
        }
        lifecycleScope.launch {
            when (intent?.action) {
                ACTION_VEHICLE_ENTERED -> dispatch(DetectorEvent.Motion(MotionHint.AUTOMOTIVE, System.currentTimeMillis()))
                ACTION_MOTION -> {
                    val hint = intent.getStringExtra(EXTRA_MOTION)?.let { runCatching { MotionHint.valueOf(it) }.getOrNull() }
                    if (hint != null) dispatch(DetectorEvent.Motion(hint, System.currentTimeMillis()))
                }
                ACTION_END_DRIVE -> dispatch(DetectorEvent.EndDrive(System.currentTimeMillis()))
                ACTION_DISCARD -> dispatch(DetectorEvent.Discard)
            }
        }
        // If the system kills the service mid-drive, restart it; the checkpoint restores the drive.
        return START_STICKY
    }

    private suspend fun startTracking() {
        distanceUnit = preferences.preferences.first().distanceUnit
        session.restore()
        requestLocationUpdates()
        // Deadlines must fire even when the phone stops producing fixes.
        while (lifecycleScope.isActive) {
            delay(TICK_MILLIS)
            dispatch(DetectorEvent.Tick(System.currentTimeMillis()))
        }
    }

    @SuppressLint("MissingPermission") // Checked in onStartCommand.
    private fun requestLocationUpdates() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 4_000L)
            .setMinUpdateIntervalMillis(2_000L)
            .setMinUpdateDistanceMeters(5f)
            .setWaitForAccurateLocation(false)
            .build()
        locationClient.requestLocationUpdates(request, locationCallback, Looper.getMainLooper())
    }

    private suspend fun dispatch(event: DetectorEvent) {
        val outputs = session.handle(event)
        val status = statusHolder.status.value
        notificationManager().notify(TrackingNotifications.TRACKING_NOTIFICATION_ID, TrackingNotifications.tracking(this, status, distanceUnit))
        val now = System.currentTimeMillis()
        if (session.phase != DetectorPhase.IDLE || outputs.any { it is DetectorOutput.CandidateStarted }) {
            idleSinceMillis = now
        } else if (now - idleSinceMillis >= IDLE_SHUTDOWN_MILLIS) {
            stopTracking()
        }
    }

    private fun notifyTripSaved(distanceText: String) {
        if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            notificationManager().notify(System.currentTimeMillis().toInt(), TrackingNotifications.tripSaved(this, distanceText))
        }
    }

    private fun promoteToForeground(status: DriveStatus) {
        ServiceCompat.startForeground(
            this,
            TrackingNotifications.TRACKING_NOTIFICATION_ID,
            TrackingNotifications.tracking(this, status, distanceUnit),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
        )
    }

    private fun stopTracking() {
        locationClient.removeLocationUpdates(locationCallback)
        session.stopped()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        locationClient.removeLocationUpdates(locationCallback)
        session.stopped()
        super.onDestroy()
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun notificationManager() = getSystemService(NotificationManager::class.java)

    companion object {
        private const val TICK_MILLIS = 15_000L
        private const val IDLE_SHUTDOWN_MILLIS = 5 * 60_000L
        const val ACTION_VEHICLE_ENTERED = "com.daviddegner.mileager.action.VEHICLE_ENTERED"
        const val ACTION_MOTION = "com.daviddegner.mileager.action.MOTION"
        const val ACTION_END_DRIVE = "com.daviddegner.mileager.action.END_DRIVE"
        const val ACTION_DISCARD = "com.daviddegner.mileager.action.DISCARD"
        const val EXTRA_MOTION = "motion"

        fun start(context: Context, action: String, motion: MotionHint? = null) {
            val intent = Intent(context, TrackingService::class.java).setAction(action)
            motion?.let { intent.putExtra(EXTRA_MOTION, it.name) }
            ContextCompat.startForegroundService(context, intent)
        }

        fun endDriveIntent(context: Context): PendingIntent = PendingIntent.getService(
            context,
            2,
            Intent(context, TrackingService::class.java).setAction(ACTION_END_DRIVE),
            PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

internal fun Location.toSample(): LocationSample = LocationSample(
    timestampMillis = time,
    latitude = latitude,
    longitude = longitude,
    horizontalAccuracyMeters = if (hasAccuracy()) accuracy.toDouble() else Double.MAX_VALUE,
    speedMetersPerSecond = if (hasSpeed()) speed.toDouble() else null,
)
