package com.daviddegner.mileager.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.daviddegner.mileager.core.model.DistanceUnit
import com.daviddegner.mileager.core.model.MileageRate
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class PreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data.map { it.toUserPreferences() }

    suspend fun setDistanceUnit(unit: DistanceUnit) {
        dataStore.edit { it[DISTANCE_UNIT] = unit.storageValue }
    }

    suspend fun setCurrencyCode(code: String) {
        dataStore.edit { it[CURRENCY] = code.uppercase() }
    }

    suspend fun setCustomRate(rate: MileageRate?) {
        dataStore.edit {
            if (rate == null) {
                it.remove(RATE_AMOUNT)
                it.remove(RATE_UNIT)
            } else {
                it[RATE_AMOUNT] = rate.amountPerUnit
                it[RATE_UNIT] = rate.unit.storageValue
            }
        }
    }

    suspend fun setAutomaticTracking(enabled: Boolean) {
        dataStore.edit { it[AUTO_TRACKING] = enabled }
    }

    suspend fun pauseTracking(until: Instant?) {
        dataStore.edit {
            if (until == null) it.remove(PAUSED_UNTIL) else it[PAUSED_UNTIL] = until.toEpochMilli()
        }
    }

    suspend fun setOnboardingComplete() {
        dataStore.edit { it[ONBOARDED] = true }
    }

    private fun Preferences.toUserPreferences(): UserPreferences {
        val defaults = UserPreferences()
        val rateAmount = this[RATE_AMOUNT]
        val rateUnit = DistanceUnit.fromStorage(this[RATE_UNIT])
        return UserPreferences(
            distanceUnit = DistanceUnit.fromStorage(this[DISTANCE_UNIT]) ?: defaults.distanceUnit,
            currencyCode = this[CURRENCY] ?: defaults.currencyCode,
            customRate = if (rateAmount != null && rateUnit != null) MileageRate(rateAmount, rateUnit) else null,
            automaticTrackingEnabled = this[AUTO_TRACKING] ?: false,
            trackingPausedUntil = this[PAUSED_UNTIL]?.let(Instant::ofEpochMilli),
            onboardingComplete = this[ONBOARDED] ?: false,
        )
    }

    private companion object {
        val DISTANCE_UNIT = stringPreferencesKey("distance_unit")
        val CURRENCY = stringPreferencesKey("currency_code")
        val RATE_AMOUNT = doublePreferencesKey("custom_rate_amount")
        val RATE_UNIT = stringPreferencesKey("custom_rate_unit")
        val AUTO_TRACKING = booleanPreferencesKey("automatic_tracking")
        val PAUSED_UNTIL = longPreferencesKey("tracking_paused_until")
        val ONBOARDED = booleanPreferencesKey("onboarding_complete")
    }
}
