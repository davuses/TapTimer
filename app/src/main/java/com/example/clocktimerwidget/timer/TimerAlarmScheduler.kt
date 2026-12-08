package com.example.clocktimerwidget.timer

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.example.clocktimerwidget.service.TimerAlarmReceiver
import com.example.clocktimerwidget.ui.TimerConfigActivity

object TimerAlarmScheduler {
    private const val TAG = "TimerAlarmScheduler"

    fun scheduleAlarm(context: Context, appWidgetId: Int, triggerWallClockMs: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val operationIntent = createAlarmPendingIntent(context, appWidgetId)
        val showIntent = createShowPendingIntent(context, appWidgetId)

        if (alarmManager.canScheduleExactAlarms()) {
            try {
                val alarmClockInfo = AlarmManager.AlarmClockInfo(triggerWallClockMs, showIntent)
                alarmManager.setAlarmClock(alarmClockInfo, operationIntent)
                Log.d(TAG, "Scheduled exact alarmClock for widget $appWidgetId at $triggerWallClockMs")
                return
            } catch (se: SecurityException) {
                Log.w(TAG, "SecurityException scheduling setAlarmClock for widget $appWidgetId", se)
            }
        } else {
            Log.w(TAG, "SCHEDULE_EXACT_ALARM not granted; falling back to inexact alarm for widget $appWidgetId")
        }

        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerWallClockMs,
            operationIntent
        )
    }

    fun cancelAlarm(context: Context, appWidgetId: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val operationIntent = createAlarmPendingIntent(context, appWidgetId)
        alarmManager.cancel(operationIntent)
        operationIntent.cancel()
        Log.d(TAG, "Cancelled alarm for widget $appWidgetId")
    }

    private fun createAlarmPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, TimerAlarmReceiver::class.java).apply {
            action = TimerAlarmReceiver.ACTION_TIMER_EXPIRED
            data = Uri.parse("clocktimer://alarm/$appWidgetId")
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context,
            appWidgetId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createShowPendingIntent(context: Context, appWidgetId: Int): PendingIntent {
        val intent = Intent(context, TimerConfigActivity::class.java).apply {
            data = Uri.parse("clocktimer://config/$appWidgetId")
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            appWidgetId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
