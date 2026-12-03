package com.daviddegner.mileager.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.daviddegner.mileager.core.data.repository.PreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Activity-transition subscriptions do not survive a reboot or app update; restore them. */
@AndroidEntryPoint
class BootReceiver : BroadcastReceiver() {
    @Inject lateinit var preferences: PreferencesRepository
    @Inject lateinit var controller: TrackingController

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                controller.sync(preferences.preferences.first().automaticTrackingEnabled)
            } finally {
                pending.finish()
            }
        }
    }
}
