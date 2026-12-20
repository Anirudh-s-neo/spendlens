package com.spendlens.app.data.repo

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "spendlens_settings")

data class Settings(
    val onboarded: Boolean = false,
    val lookbackMonths: Int = 2,
    val lastImportAt: Long = 0,
    val liveCaptureEnabled: Boolean = true,
    val budgetAlertsEnabled: Boolean = true,
    /**
     * On by default. It stays completely inert until a key is entered, and only
     * ever sends a merchant name - never an amount, account number or message.
     */
    val aiEnabled: Boolean = true,
    val jevApiKey: String = "",
    val aiMinConfidence: Double = 0.60,
)

class SettingsStore(private val context: Context) {

    private object Keys {
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val LOOKBACK = intPreferencesKey("lookback_months")
        val LAST_IMPORT = longPreferencesKey("last_import_at")
        val LIVE = booleanPreferencesKey("live_capture")
        val ALERTS = booleanPreferencesKey("budget_alerts")
        val AI_ENABLED = booleanPreferencesKey("ai_enabled")
        val JEV_KEY = stringPreferencesKey("jev_api_key")
        val AI_CONF = doublePreferencesKey("ai_min_confidence")
    }

    val settings: Flow<Settings> = context.dataStore.data.map { p ->
        Settings(
            onboarded = p[Keys.ONBOARDED] ?: false,
            lookbackMonths = p[Keys.LOOKBACK] ?: 2,
            lastImportAt = p[Keys.LAST_IMPORT] ?: 0L,
            liveCaptureEnabled = p[Keys.LIVE] ?: true,
            budgetAlertsEnabled = p[Keys.ALERTS] ?: true,
            aiEnabled = p[Keys.AI_ENABLED] ?: true,
            jevApiKey = p[Keys.JEV_KEY] ?: "",
            aiMinConfidence = p[Keys.AI_CONF] ?: 0.60,
        )
    }

    suspend fun setOnboarded(value: Boolean) =
        context.dataStore.edit { it[Keys.ONBOARDED] = value }.let { }

    suspend fun setLookbackMonths(value: Int) =
        context.dataStore.edit { it[Keys.LOOKBACK] = value }.let { }

    suspend fun setLastImportAt(value: Long) =
        context.dataStore.edit { it[Keys.LAST_IMPORT] = value }.let { }

    suspend fun setLiveCapture(value: Boolean) =
        context.dataStore.edit { it[Keys.LIVE] = value }.let { }

    suspend fun setBudgetAlerts(value: Boolean) =
        context.dataStore.edit { it[Keys.ALERTS] = value }.let { }

    suspend fun setAiEnabled(value: Boolean) =
        context.dataStore.edit { it[Keys.AI_ENABLED] = value }.let { }

    suspend fun setJevApiKey(value: String) =
        context.dataStore.edit { it[Keys.JEV_KEY] = value.trim() }.let { }

    suspend fun setAiMinConfidence(value: Double) =
        context.dataStore.edit { it[Keys.AI_CONF] = value }.let { }
}
