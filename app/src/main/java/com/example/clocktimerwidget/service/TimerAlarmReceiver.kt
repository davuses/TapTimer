package com.example.clocktimerwidget.service

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.clocktimerwidget.timer.TimerController

class TimerAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appWidgetId = intent.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        )
        Log.d(TAG, "Received action=${intent.action} for widgetId=$appWidgetId")
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        when (intent.action) {
            ACTION_TIMER_EXPIRED -> TimerController.onAlarmExpired(context, appWidgetId)
            ACTION_DISMISS -> TimerController.dismissRinging(context, appWidgetId)
            ACTION_ADD_ONE_MINUTE -> TimerController.addOneMinute(context, appWidgetId)
        }
    }

    companion object {
        private const val TAG = "TimerAlarmReceiver"
        const val ACTION_TIMER_EXPIRED = "com.example.clocktimerwidget.action.TIMER_EXPIRED"
        const val ACTION_DISMISS = "com.example.clocktimerwidget.action.DISMISS_TIMER"
        const val ACTION_ADD_ONE_MINUTE = "com.example.clocktimerwidget.action.ADD_ONE_MINUTE"
    }
}
