package com.daviddegner.mileager.work

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.daviddegner.mileager.core.data.repository.TripRepository
import com.daviddegner.mileager.core.model.Coordinate
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Fills in start and end addresses for detected trips using the platform geocoder.
 * Only endpoint coordinates are sent, and only when the device is online.
 */
@HiltWorker
class AddressLookupWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val trips: TripRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!Geocoder.isPresent()) return Result.success()
        val geocoder = Geocoder(applicationContext, Locale.getDefault())
        var failed = false
        for (trip in trips.tripsMissingAddresses()) {
            val start = trip.startCoordinate?.takeIf { trip.startAddress == null }?.let { lookup(geocoder, it) }
            val end = trip.endCoordinate?.takeIf { trip.endAddress == null }?.let { lookup(geocoder, it) }
            if ((trip.startCoordinate != null && trip.startAddress == null && start == null) ||
                (trip.endCoordinate != null && trip.endAddress == null && end == null)
            ) {
                failed = true
            }
            trips.fillAddresses(trip.id, start, end)
        }
        return if (failed && runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.success()
    }

    private suspend fun lookup(geocoder: Geocoder, coordinate: Coordinate): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { continuation ->
                geocoder.getFromLocation(
                    coordinate.latitude,
                    coordinate.longitude,
                    1,
                    object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) =
                            continuation.resume(addresses.firstOrNull()?.toDisplayString())

                        override fun onError(errorMessage: String?) = continuation.resume(null)
                    },
                )
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocation(coordinate.latitude, coordinate.longitude, 1)?.firstOrNull()?.toDisplayString() }
                    .getOrNull()
            }
        }

    companion object {
        private const val UNIQUE_NAME = "address-lookup"
        private const val MAX_ATTEMPTS = 5

        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<AddressLookupWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}

/** "123 Main St, Boston, MA" style: street line, locality, admin area. */
internal fun Address.toDisplayString(): String? {
    val street = listOfNotNull(subThoroughfare, thoroughfare).joinToString(" ").ifBlank { featureName }
    val parts = listOfNotNull(street?.takeIf { it.isNotBlank() }, locality, adminArea).distinct()
    return parts.joinToString(", ").ifBlank { getAddressLine(0) }
}
