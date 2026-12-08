package com.example.clocktimerwidget.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.example.clocktimerwidget.service.TimerRingingService
import com.example.clocktimerwidget.timer.TimerController
import com.example.clocktimerwidget.timer.TimerPrefsStore
import com.example.clocktimerwidget.timer.TimerStatus
import com.example.clocktimerwidget.timer.TimerWidgetConfig

class TimerWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        when (intent.action) {
            ACTION_TOGGLE_PLAY_PAUSE -> TimerController.togglePlayPause(context, appWidgetId)
            ACTION_RESET -> TimerController.reset(context, appWidgetId)
            ACTION_WIDGET_PINNED -> {
                val presetMs = intent.getLongExtra(
                    EXTRA_PRESET_MS,
                    TimerWidgetConfig.DEFAULT_PRESET_MS
                )
                val label = intent.getStringExtra(EXTRA_LABEL) ?: ""
                val soundEnabled = intent.getBooleanExtra(EXTRA_SOUND_ENABLED, true)
                val vibrateEnabled = intent.getBooleanExtra(EXTRA_VIBRATE_ENABLED, true)
                TimerPrefsStore.clearPendingPinConfig(context)
                TimerController.saveConfiguration(
                    context,
                    TimerWidgetConfig(
                        appWidgetId = appWidgetId,
                        presetDurationMs = presetMs,
                        remainingMs = presetMs,
                        endWallClockMs = 0L,
                        state = TimerStatus.IDLE,
                        label = label,
                        soundEnabled = soundEnabled,
                        vibrateEnabled = vibrateEnabled
                    )
                )
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            if (!TimerPrefsStore.hasTimer(context, appWidgetId)) {
                val pending = TimerPrefsStore.consumePendingPinConfig(context, appWidgetId)
                if (pending != null) {
                    TimerController.saveConfiguration(context, pending)
                    continue
                }
            }
            if (TimerController.reconcileIfExpired(context, appWidgetId)) {
                continue
            }
            TimerWidgetRenderer.updateWidget(context, appWidgetId, appWidgetManager)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        TimerWidgetRenderer.updateWidgetIfSizeBucketChanged(
            context = context,
            appWidgetId = appWidgetId,
            newOptions = newOptions,
            appWidgetManager = appWidgetManager
        )
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        for (appWidgetId in appWidgetIds) {
            TimerWidgetRenderer.clearCachedBucket(appWidgetId)
            TimerController.deleteWidget(context, appWidgetId)
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        TimerRingingService.stopAll(context)
    }

    companion object {
        const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.clocktimerwidget.action.TOGGLE_PLAY_PAUSE"
        const val ACTION_RESET = "com.example.clocktimerwidget.action.RESET"
        const val ACTION_WIDGET_PINNED = "com.example.clocktimerwidget.action.WIDGET_PINNED"

        const val EXTRA_PRESET_MS = "extra_preset_ms"
        const val EXTRA_LABEL = "extra_label"
        const val EXTRA_SOUND_ENABLED = "extra_sound_enabled"
        const val EXTRA_VIBRATE_ENABLED = "extra_vibrate_enabled"
    }
}
