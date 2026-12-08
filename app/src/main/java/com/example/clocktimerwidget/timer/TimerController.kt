package com.example.clocktimerwidget.timer

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.example.clocktimerwidget.service.TimerRingingService
import com.example.clocktimerwidget.widget.TimerWidgetProvider
import com.example.clocktimerwidget.widget.TimerWidgetRenderer

object TimerController {
    private const val TAG = "TimerController"
    private const val ONE_MINUTE_MS = 60_000L

    fun togglePlayPause(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val current = TimerPrefsStore.getTimer(context, appWidgetId)
        when (current.state) {
            TimerStatus.IDLE, TimerStatus.PAUSED -> startOrResume(context, appWidgetId)
            TimerStatus.RUNNING -> pause(context, appWidgetId)
            TimerStatus.RINGING -> dismissRinging(context, appWidgetId)
        }
    }

    fun startOrResume(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val current = TimerPrefsStore.getTimer(context, appWidgetId)
        val durationToRun = when (current.state) {
            TimerStatus.PAUSED -> current.remainingMs.takeIf { it > 0L } ?: current.presetDurationMs
            else -> current.presetDurationMs
        }.coerceAtLeast(TimerWidgetConfig.MIN_DURATION_MS)

        val endWallClockMs = System.currentTimeMillis() + durationToRun
        val updated = current.copy(
            remainingMs = durationToRun,
            endWallClockMs = endWallClockMs,
            state = TimerStatus.RUNNING
        )
        TimerPrefsStore.saveTimer(context, updated)
        TimerAlarmScheduler.scheduleAlarm(context, appWidgetId, endWallClockMs)
        TimerWidgetRenderer.updateWidget(context, appWidgetId)
        Log.i(TAG, "Started widget $appWidgetId for ${durationToRun}ms (label='${updated.label}')")
    }

    fun pause(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val current = TimerPrefsStore.getTimer(context, appWidgetId)
        if (current.state != TimerStatus.RUNNING) return

        TimerAlarmScheduler.cancelAlarm(context, appWidgetId)
        val remaining = (current.endWallClockMs - System.currentTimeMillis()).coerceAtLeast(0L)
        if (remaining <= 0L) {
            onAlarmExpired(context, appWidgetId)
            return
        }

        val updated = current.copy(
            remainingMs = remaining,
            endWallClockMs = 0L,
            state = TimerStatus.PAUSED
        )
        TimerPrefsStore.saveTimer(context, updated)
        TimerWidgetRenderer.updateWidget(context, appWidgetId)
        Log.d(TAG, "Paused widget $appWidgetId with ${remaining}ms left")
    }

    fun reset(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val current = TimerPrefsStore.getTimer(context, appWidgetId)
        TimerAlarmScheduler.cancelAlarm(context, appWidgetId)
        if (current.state == TimerStatus.RINGING) {
            TimerRingingService.stopForWidget(context, appWidgetId)
        }

        val updated = current.copy(
            remainingMs = current.presetDurationMs,
            endWallClockMs = 0L,
            state = TimerStatus.IDLE
        )
        TimerPrefsStore.saveTimer(context, updated)
        TimerWidgetRenderer.updateWidget(context, appWidgetId)
        Log.d(TAG, "Reset widget $appWidgetId to ${current.presetDurationMs}ms")
    }

    fun onAlarmExpired(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        if (!TimerPrefsStore.hasTimer(context, appWidgetId)) {
            Log.d(TAG, "Ignoring expired alarm for deleted widget $appWidgetId")
            return
        }
        val current = TimerPrefsStore.getTimer(context, appWidgetId)
        val updated = current.copy(
            remainingMs = 0L,
            endWallClockMs = 0L,
            state = TimerStatus.RINGING
        )
        TimerPrefsStore.saveTimer(context, updated)
        TimerWidgetRenderer.updateWidget(context, appWidgetId)
        TimerRingingService.startForWidget(context, appWidgetId)
        Log.d(TAG, "Timer expired for widget $appWidgetId -> RINGING")
    }

    fun reconcileIfExpired(context: Context, appWidgetId: Int): Boolean {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false
        if (!TimerPrefsStore.hasTimer(context, appWidgetId)) return false
        val current = TimerPrefsStore.getTimer(context, appWidgetId)
        if (current.state == TimerStatus.RUNNING &&
            current.endWallClockMs <= System.currentTimeMillis()
        ) {
            onAlarmExpired(context, appWidgetId)
            return true
        }
        return false
    }

    fun dismissRinging(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        TimerAlarmScheduler.cancelAlarm(context, appWidgetId)
        TimerRingingService.stopForWidget(context, appWidgetId)

        if (TimerPrefsStore.hasTimer(context, appWidgetId)) {
            val current = TimerPrefsStore.getTimer(context, appWidgetId)
            val updated = current.copy(
                remainingMs = current.presetDurationMs,
                endWallClockMs = 0L,
                state = TimerStatus.IDLE
            )
            TimerPrefsStore.saveTimer(context, updated)
            TimerWidgetRenderer.updateWidget(context, appWidgetId)
        }
        Log.d(TAG, "Dismissed ringing for widget $appWidgetId")
    }

    fun addOneMinute(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        TimerRingingService.stopForWidget(context, appWidgetId)

        val current = TimerPrefsStore.getTimer(context, appWidgetId)
        val endWallClockMs = System.currentTimeMillis() + ONE_MINUTE_MS
        val updated = current.copy(
            remainingMs = ONE_MINUTE_MS,
            endWallClockMs = endWallClockMs,
            state = TimerStatus.RUNNING
        )
        TimerPrefsStore.saveTimer(context, updated)
        TimerAlarmScheduler.scheduleAlarm(context, appWidgetId, endWallClockMs)
        TimerWidgetRenderer.updateWidget(context, appWidgetId)
        Log.d(TAG, "Added +1 min to widget $appWidgetId")
    }

    fun saveConfiguration(context: Context, config: TimerWidgetConfig) {
        val appWidgetId = config.appWidgetId
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        TimerAlarmScheduler.cancelAlarm(context, appWidgetId)
        TimerRingingService.stopForWidget(context, appWidgetId)

        val sanitizedPreset = config.presetDurationMs.coerceIn(
            TimerWidgetConfig.MIN_DURATION_MS,
            TimerWidgetConfig.MAX_DURATION_MS
        )
        val saved = config.copy(
            presetDurationMs = sanitizedPreset,
            remainingMs = sanitizedPreset,
            endWallClockMs = 0L,
            state = TimerStatus.IDLE,
            label = config.label.trim()
        )
        TimerPrefsStore.saveTimer(context, saved)
        TimerWidgetRenderer.updateWidget(context, appWidgetId)
        Log.d(TAG, "Saved config for widget $appWidgetId: preset=${sanitizedPreset}ms, label='${saved.label}'")
    }

    fun deleteWidget(context: Context, appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        TimerAlarmScheduler.cancelAlarm(context, appWidgetId)
        TimerRingingService.stopForWidget(context, appWidgetId)
        TimerPrefsStore.deleteTimer(context, appWidgetId)
        Log.d(TAG, "Deleted widget $appWidgetId state and alarm")
    }

    fun restoreTimersAfterBoot(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context)
        val activeIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, TimerWidgetProvider::class.java)
        ).toSet()
        val storedIds = TimerPrefsStore.getAllWidgetIds(context)
        val allIds = (activeIds + storedIds).distinct()

        val now = System.currentTimeMillis()
        for (appWidgetId in allIds) {
            if (activeIds.isNotEmpty() && appWidgetId !in activeIds) {
                deleteWidget(context, appWidgetId)
                continue
            }
            val config = TimerPrefsStore.getTimer(context, appWidgetId)
            when (config.state) {
                TimerStatus.RUNNING -> {
                    val remaining = config.endWallClockMs - now
                    if (remaining > 1_000L) {
                        val updated = config.copy(remainingMs = remaining)
                        TimerPrefsStore.saveTimer(context, updated)
                        TimerAlarmScheduler.scheduleAlarm(context, appWidgetId, config.endWallClockMs)
                        TimerWidgetRenderer.updateWidget(context, appWidgetId)
                    } else {
                        onAlarmExpired(context, appWidgetId)
                    }
                }
                TimerStatus.RINGING -> {
                    // Reset stale ringing state cleanly on fresh reboot
                    reset(context, appWidgetId)
                }
                TimerStatus.IDLE, TimerStatus.PAUSED -> {
                    TimerWidgetRenderer.updateWidget(context, appWidgetId)
                }
            }
        }
        Log.d(TAG, "Restored ${allIds.size} timer widget(s) after boot")
    }
}
