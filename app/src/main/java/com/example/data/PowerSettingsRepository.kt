package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private val Context.powerSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "qin_power_settings"
)

data class PowerSettings(
    val longPressMs: Long = DEFAULT_LONG_PRESS_MS,
    val doubleTapWindowMs: Long = DEFAULT_DOUBLE_TAP_WINDOW_MS,
    val hapticFeedbackEnabled: Boolean = true,
    val doubleTapPowerMenuFallback: Boolean = true,
    val customKeyCode: Int = NO_CUSTOM_KEY,
    val customScanCode: Int = NO_CUSTOM_KEY,
    val customKeyLabel: String = "",
    val lastActionSummary: String = "",
    val lastActionTimestampMs: Long = 0L,
) {
    val hasCustomKey: Boolean
        get() = customKeyCode != NO_CUSTOM_KEY || customScanCode != NO_CUSTOM_KEY

    companion object {
        const val DEFAULT_LONG_PRESS_MS = 550L
        const val MIN_LONG_PRESS_MS = 300L
        const val MAX_LONG_PRESS_MS = 1200L

        const val DEFAULT_DOUBLE_TAP_WINDOW_MS = 320L
        const val MIN_DOUBLE_TAP_WINDOW_MS = 200L
        const val MAX_DOUBLE_TAP_WINDOW_MS = 600L

        const val NO_CUSTOM_KEY = -1
    }
}

class PowerSettingsRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val dataStore = appContext.powerSettingsDataStore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _settings = MutableStateFlow(PowerSettings())
    val settings: StateFlow<PowerSettings> = _settings.asStateFlow()

    val currentSettings: PowerSettings
        get() = _settings.value

    init {
        scope.launch {
            dataStore.data.collect { prefs ->
                _settings.value = PowerSettings(
                    longPressMs = (prefs[KEY_LONG_PRESS_MS] ?: PowerSettings.DEFAULT_LONG_PRESS_MS)
                        .coerceIn(PowerSettings.MIN_LONG_PRESS_MS, PowerSettings.MAX_LONG_PRESS_MS),
                    doubleTapWindowMs = (
                        prefs[KEY_DOUBLE_TAP_WINDOW_MS]
                            ?: PowerSettings.DEFAULT_DOUBLE_TAP_WINDOW_MS
                        ).coerceIn(
                        PowerSettings.MIN_DOUBLE_TAP_WINDOW_MS,
                        PowerSettings.MAX_DOUBLE_TAP_WINDOW_MS,
                    ),
                    hapticFeedbackEnabled = prefs[KEY_HAPTIC_ENABLED] ?: true,
                    doubleTapPowerMenuFallback = prefs[KEY_DOUBLE_TAP_FALLBACK] ?: true,
                    customKeyCode = prefs[KEY_CUSTOM_KEY_CODE] ?: PowerSettings.NO_CUSTOM_KEY,
                    customScanCode = prefs[KEY_CUSTOM_SCAN_CODE] ?: PowerSettings.NO_CUSTOM_KEY,
                    customKeyLabel = prefs[KEY_CUSTOM_KEY_LABEL] ?: "",
                    lastActionSummary = prefs[KEY_LAST_ACTION_SUMMARY] ?: "",
                    lastActionTimestampMs = prefs[KEY_LAST_ACTION_TIME] ?: 0L,
                )
            }
        }
    }

    fun setLongPressMs(durationMs: Long) {
        val clamped = durationMs.coerceIn(
            PowerSettings.MIN_LONG_PRESS_MS,
            PowerSettings.MAX_LONG_PRESS_MS,
        )
        _settings.value = _settings.value.copy(longPressMs = clamped)
        scope.launch {
            dataStore.edit { it[KEY_LONG_PRESS_MS] = clamped }
        }
    }

    fun setDoubleTapWindowMs(durationMs: Long) {
        val clamped = durationMs.coerceIn(
            PowerSettings.MIN_DOUBLE_TAP_WINDOW_MS,
            PowerSettings.MAX_DOUBLE_TAP_WINDOW_MS,
        )
        _settings.value = _settings.value.copy(doubleTapWindowMs = clamped)
        scope.launch {
            dataStore.edit { it[KEY_DOUBLE_TAP_WINDOW_MS] = clamped }
        }
    }

    fun setHapticFeedbackEnabled(enabled: Boolean) {
        _settings.value = _settings.value.copy(hapticFeedbackEnabled = enabled)
        scope.launch {
            dataStore.edit { it[KEY_HAPTIC_ENABLED] = enabled }
        }
    }

    fun setDoubleTapPowerMenuFallback(enabled: Boolean) {
        _settings.value = _settings.value.copy(doubleTapPowerMenuFallback = enabled)
        scope.launch {
            dataStore.edit { it[KEY_DOUBLE_TAP_FALLBACK] = enabled }
        }
    }

    fun setCustomKey(keyCode: Int, scanCode: Int, label: String) {
        _settings.value = _settings.value.copy(
            customKeyCode = keyCode,
            customScanCode = scanCode,
            customKeyLabel = label,
        )
        scope.launch {
            dataStore.edit {
                it[KEY_CUSTOM_KEY_CODE] = keyCode
                it[KEY_CUSTOM_SCAN_CODE] = scanCode
                it[KEY_CUSTOM_KEY_LABEL] = label
            }
        }
    }

    fun clearCustomKey() {
        _settings.value = _settings.value.copy(
            customKeyCode = PowerSettings.NO_CUSTOM_KEY,
            customScanCode = PowerSettings.NO_CUSTOM_KEY,
            customKeyLabel = "",
        )
        scope.launch {
            dataStore.edit {
                it.remove(KEY_CUSTOM_KEY_CODE)
                it.remove(KEY_CUSTOM_SCAN_CODE)
                it.remove(KEY_CUSTOM_KEY_LABEL)
            }
        }
    }

    fun recordAction(summary: String) {
        val now = System.currentTimeMillis()
        _settings.value = _settings.value.copy(
            lastActionSummary = summary,
            lastActionTimestampMs = now,
        )
        scope.launch {
            dataStore.edit {
                it[KEY_LAST_ACTION_SUMMARY] = summary
                it[KEY_LAST_ACTION_TIME] = now
            }
        }
    }

    companion object {
        private val KEY_LONG_PRESS_MS = longPreferencesKey("long_press_ms")
        private val KEY_DOUBLE_TAP_WINDOW_MS = longPreferencesKey("double_tap_window_ms")
        private val KEY_HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        private val KEY_DOUBLE_TAP_FALLBACK = booleanPreferencesKey("double_tap_fallback")
        private val KEY_CUSTOM_KEY_CODE = intPreferencesKey("custom_key_code")
        private val KEY_CUSTOM_SCAN_CODE = intPreferencesKey("custom_scan_code")
        private val KEY_CUSTOM_KEY_LABEL = stringPreferencesKey("custom_key_label")
        private val KEY_LAST_ACTION_SUMMARY = stringPreferencesKey("last_action_summary")
        private val KEY_LAST_ACTION_TIME = longPreferencesKey("last_action_time")

        @Volatile
        private var instance: PowerSettingsRepository? = null

        fun getInstance(context: Context): PowerSettingsRepository {
            return instance ?: synchronized(this) {
                instance ?: PowerSettingsRepository(context).also { instance = it }
            }
        }
    }
}
