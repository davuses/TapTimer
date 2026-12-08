package com.example.clocktimerwidget.timer

import java.util.Locale

enum class TimerStatus {
    IDLE,
    RUNNING,
    PAUSED,
    RINGING
}

data class TimerWidgetConfig(
    val appWidgetId: Int,
    val presetDurationMs: Long = DEFAULT_PRESET_MS,
    val remainingMs: Long = presetDurationMs,
    val endWallClockMs: Long = 0L,
    val state: TimerStatus = TimerStatus.IDLE,
    val label: String = "",
    val vibrateEnabled: Boolean = true,
    val soundEnabled: Boolean = true
) {
    companion object {
        const val DEFAULT_PRESET_MS: Long = 2 * 60 * 1000L // 2:00
        const val MIN_DURATION_MS: Long = 1_000L
        const val MAX_DURATION_MS: Long = (99 * 60 + 59) * 1000L // 99:59
    }

    fun effectiveRemainingMs(nowWallClockMs: Long = System.currentTimeMillis()): Long {
        return when (state) {
            TimerStatus.RUNNING -> (endWallClockMs - nowWallClockMs).coerceAtLeast(0L)
            TimerStatus.PAUSED -> remainingMs.coerceAtLeast(0L)
            TimerStatus.IDLE -> presetDurationMs.coerceAtLeast(MIN_DURATION_MS)
            TimerStatus.RINGING -> 0L
        }
    }
}

object TimerFormatter {
    fun formatDuration(durationMs: Long): String {
        val totalSeconds = if (durationMs <= 0L) 0L else (durationMs + 999L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatPresetShort(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
