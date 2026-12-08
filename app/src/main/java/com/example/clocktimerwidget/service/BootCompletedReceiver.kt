package com.example.clocktimerwidget.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.clocktimerwidget.timer.TimerController

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Log.d(TAG, "Restoring active timers on ${intent.action}")
                TimerController.restoreTimersAfterBoot(context)
            }
        }
    }

    companion object {
        private const val TAG = "BootCompletedReceiver"
    }
}
