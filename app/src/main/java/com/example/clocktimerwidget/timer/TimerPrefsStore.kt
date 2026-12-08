package com.example.clocktimerwidget.timer

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

object TimerPrefsStore {
    private const val PREFS_NAME = "clock_timer_widget_prefs"
    private const val KEY_WIDGET_IDS = "widget_ids"

    private const val KEY_PENDING_PIN_TIMESTAMP = "pending_pin_timestamp"
    private const val KEY_PENDING_PIN_PRESET_MS = "pending_pin_preset_ms"
    private const val KEY_PENDING_PIN_LABEL = "pending_pin_label"
    private const val KEY_PENDING_PIN_VIBRATE = "pending_pin_vibrate"
    private const val KEY_PENDING_PIN_SOUND = "pending_pin_sound"
    private const val PENDING_PIN_TTL_MS = 90_000L

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun key(appWidgetId: Int, suffix: String): String = "widget_${appWidgetId}_$suffix"

    fun hasTimer(context: Context, appWidgetId: Int): Boolean {
        val sp = prefs(context)
        return sp.contains(key(appWidgetId, "preset_duration_ms"))
    }

    fun getTimer(context: Context, appWidgetId: Int): TimerWidgetConfig {
        val sp = prefs(context)
        val preset = sp.getLong(
            key(appWidgetId, "preset_duration_ms"),
            TimerWidgetConfig.DEFAULT_PRESET_MS
        ).coerceIn(TimerWidgetConfig.MIN_DURATION_MS, TimerWidgetConfig.MAX_DURATION_MS)
        val remaining = sp.getLong(key(appWidgetId, "remaining_ms"), preset)
        val endWallClock = sp.getLong(key(appWidgetId, "end_wall_clock_ms"), 0L)
        val stateName = sp.getString(key(appWidgetId, "state"), TimerStatus.IDLE.name)
        val state = runCatching { TimerStatus.valueOf(stateName ?: TimerStatus.IDLE.name) }
            .getOrDefault(TimerStatus.IDLE)
        val label = sp.getString(key(appWidgetId, "label"), "") ?: ""
        val vibrate = sp.getBoolean(key(appWidgetId, "vibrate_enabled"), true)
        val sound = sp.getBoolean(key(appWidgetId, "sound_enabled"), true)

        return TimerWidgetConfig(
            appWidgetId = appWidgetId,
            presetDurationMs = preset,
            remainingMs = remaining,
            endWallClockMs = endWallClock,
            state = state,
            label = label,
            vibrateEnabled = vibrate,
            soundEnabled = sound
        )
    }

    fun saveTimer(context: Context, config: TimerWidgetConfig) {
        val sp = prefs(context)
        val ids = sp.getStringSet(KEY_WIDGET_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        ids.add(config.appWidgetId.toString())

        sp.edit {
            putStringSet(KEY_WIDGET_IDS, ids)
            putLong(key(config.appWidgetId, "preset_duration_ms"), config.presetDurationMs)
            putLong(key(config.appWidgetId, "remaining_ms"), config.remainingMs)
            putLong(key(config.appWidgetId, "end_wall_clock_ms"), config.endWallClockMs)
            putString(key(config.appWidgetId, "state"), config.state.name)
            putString(key(config.appWidgetId, "label"), config.label)
            putBoolean(key(config.appWidgetId, "vibrate_enabled"), config.vibrateEnabled)
            putBoolean(key(config.appWidgetId, "sound_enabled"), config.soundEnabled)
        }
    }

    fun deleteTimer(context: Context, appWidgetId: Int) {
        val sp = prefs(context)
        val ids = sp.getStringSet(KEY_WIDGET_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        ids.remove(appWidgetId.toString())

        sp.edit {
            putStringSet(KEY_WIDGET_IDS, ids)
            remove(key(appWidgetId, "preset_duration_ms"))
            remove(key(appWidgetId, "remaining_ms"))
            remove(key(appWidgetId, "end_wall_clock_ms"))
            remove(key(appWidgetId, "state"))
            remove(key(appWidgetId, "label"))
            remove(key(appWidgetId, "vibrate_enabled"))
            remove(key(appWidgetId, "sound_enabled"))
        }
    }

    fun savePendingPinConfig(context: Context, config: TimerWidgetConfig) {
        prefs(context).edit {
            putLong(KEY_PENDING_PIN_TIMESTAMP, System.currentTimeMillis())
            putLong(KEY_PENDING_PIN_PRESET_MS, config.presetDurationMs)
            putString(KEY_PENDING_PIN_LABEL, config.label.trim())
            putBoolean(KEY_PENDING_PIN_VIBRATE, config.vibrateEnabled)
            putBoolean(KEY_PENDING_PIN_SOUND, config.soundEnabled)
        }
    }

    fun consumePendingPinConfig(context: Context, appWidgetId: Int): TimerWidgetConfig? {
        val sp = prefs(context)
        val savedAt = sp.getLong(KEY_PENDING_PIN_TIMESTAMP, 0L)
        if (savedAt <= 0L) return null
        val ageMs = System.currentTimeMillis() - savedAt
        if (ageMs < 0L || ageMs > PENDING_PIN_TTL_MS) {
            clearPendingPinConfig(context)
            return null
        }

        val preset = sp.getLong(KEY_PENDING_PIN_PRESET_MS, TimerWidgetConfig.DEFAULT_PRESET_MS)
            .coerceIn(TimerWidgetConfig.MIN_DURATION_MS, TimerWidgetConfig.MAX_DURATION_MS)
        val label = sp.getString(KEY_PENDING_PIN_LABEL, "") ?: ""
        val vibrate = sp.getBoolean(KEY_PENDING_PIN_VIBRATE, true)
        val sound = sp.getBoolean(KEY_PENDING_PIN_SOUND, true)
        clearPendingPinConfig(context)

        return TimerWidgetConfig(
            appWidgetId = appWidgetId,
            presetDurationMs = preset,
            remainingMs = preset,
            endWallClockMs = 0L,
            state = TimerStatus.IDLE,
            label = label,
            vibrateEnabled = vibrate,
            soundEnabled = sound
        )
    }

    fun clearPendingPinConfig(context: Context) {
        prefs(context).edit {
            remove(KEY_PENDING_PIN_TIMESTAMP)
            remove(KEY_PENDING_PIN_PRESET_MS)
            remove(KEY_PENDING_PIN_LABEL)
            remove(KEY_PENDING_PIN_VIBRATE)
            remove(KEY_PENDING_PIN_SOUND)
        }
    }

    fun getAllWidgetIds(context: Context): List<Int> {
        val sp = prefs(context)
        return sp.getStringSet(KEY_WIDGET_IDS, emptySet())
            ?.mapNotNull { it.toIntOrNull() }
            ?.sorted()
            ?: emptyList()
    }

    fun getAllTimers(context: Context): List<TimerWidgetConfig> {
        return getAllWidgetIds(context).map { getTimer(context, it) }
    }
}
