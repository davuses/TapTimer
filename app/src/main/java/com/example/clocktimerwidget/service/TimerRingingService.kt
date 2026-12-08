package com.example.clocktimerwidget.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.clocktimerwidget.MainActivity
import com.example.clocktimerwidget.R
import com.example.clocktimerwidget.timer.TimerFormatter
import com.example.clocktimerwidget.timer.TimerPrefsStore
import com.example.clocktimerwidget.timer.TimerWidgetConfig

class TimerRingingService : Service() {

    private val ringingWidgetIds = LinkedHashSet<Int>()
    private var mediaPlayer: MediaPlayer? = null
    private var isVibrating = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isServiceRunning = true
        ensureNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        when (action) {
            ACTION_START_RINGING -> {
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    ringingWidgetIds.add(appWidgetId)
                }
                val activeId = ringingWidgetIds.lastOrNull() ?: appWidgetId
                val notification = buildRingingNotification(this, activeId, ringingWidgetIds.size)
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
                updateAlarmFeedback()
            }

            ACTION_STOP_RINGING -> {
                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    ringingWidgetIds.remove(appWidgetId)
                } else {
                    ringingWidgetIds.clear()
                }
                if (ringingWidgetIds.isEmpty()) {
                    stopRingingAndSelf()
                } else {
                    val activeId = ringingWidgetIds.last()
                    val notification = buildRingingNotification(this, activeId, ringingWidgetIds.size)
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                    updateAlarmFeedback()
                }
            }

            else -> {
                if (ringingWidgetIds.isEmpty()) {
                    stopRingingAndSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun updateAlarmFeedback() {
        val configs = ringingWidgetIds.map { TimerPrefsStore.getTimer(this, it) }
        val shouldPlaySound = configs.any { it.soundEnabled }
        val shouldVibrate = configs.any { it.vibrateEnabled }

        if (shouldPlaySound) {
            startAlarmSound()
        } else {
            stopAlarmSound()
        }

        if (shouldVibrate) {
            startVibration()
        } else {
            stopVibration()
        }
    }

    private fun startAlarmSound() {
        if (mediaPlayer?.isPlaying == true) return
        stopAlarmSound()

        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return

        try {
            val player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@TimerRingingService, alarmUri)
                isLooping = true
                prepare()
                start()
            }
            mediaPlayer = player
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start alarm MediaPlayer", e)
            stopAlarmSound()
        }
    }

    private fun stopAlarmSound() {
        mediaPlayer?.let { player ->
            runCatching {
                if (player.isPlaying) {
                    player.stop()
                }
            }
            runCatching { player.release() }
        }
        mediaPlayer = null
    }

    private fun startVibration() {
        if (isVibrating) return
        val vibratorManager = getSystemService(VibratorManager::class.java) ?: return
        val vibrator = vibratorManager.defaultVibrator
        if (!vibrator.hasVibrator()) return

        val pattern = longArrayOf(0L, 500L, 500L)
        val effect = VibrationEffect.createWaveform(pattern, 0)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, audioAttrs)
            }
            isVibrating = true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start vibration", e)
        }
    }

    private fun stopVibration() {
        if (!isVibrating) return
        runCatching {
            val vibratorManager = getSystemService(VibratorManager::class.java)
            vibratorManager?.defaultVibrator?.cancel()
        }
        isVibrating = false
    }

    private fun stopRingingAndSelf() {
        stopAlarmSound()
        stopVibration()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        isServiceRunning = false
        stopAlarmSound()
        stopVibration()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TimerRingingService"
        const val CHANNEL_ID = "timer_alarm_channel"
        const val NOTIFICATION_ID = 4101
        private const val ACTION_START_RINGING = "com.example.clocktimerwidget.service.START_RINGING"
        private const val ACTION_STOP_RINGING = "com.example.clocktimerwidget.service.STOP_RINGING"

        @Volatile
        private var isServiceRunning = false

        fun startForWidget(context: Context, appWidgetId: Int) {
            val appContext = context.applicationContext
            ensureNotificationChannel(appContext)
            val intent = Intent(appContext, TimerRingingService::class.java).apply {
                action = ACTION_START_RINGING
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (e: Exception) {
                Log.e(TAG, "Unable to start foreground service; falling back to notification", e)
                postFallbackNotification(appContext, appWidgetId)
            }
        }

        fun stopForWidget(context: Context, appWidgetId: Int) {
            val appContext = context.applicationContext
            val notificationManager = appContext.getSystemService(NotificationManager::class.java)
            if (!isServiceRunning) {
                notificationManager?.cancel(NOTIFICATION_ID)
                return
            }
            val intent = Intent(appContext, TimerRingingService::class.java).apply {
                action = ACTION_STOP_RINGING
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            runCatching {
                appContext.startService(intent)
            }.onFailure {
                Log.w(TAG, "Could not deliver STOP_RINGING, stopping service directly", it)
                appContext.stopService(Intent(appContext, TimerRingingService::class.java))
                notificationManager?.cancel(NOTIFICATION_ID)
            }
        }

        fun stopAll(context: Context) {
            val appContext = context.applicationContext
            appContext.stopService(Intent(appContext, TimerRingingService::class.java))
            appContext.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        }

        fun ensureNotificationChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return

            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
            }
            manager.createNotificationChannel(channel)
        }

        private fun buildRingingNotification(
            context: Context,
            appWidgetId: Int,
            ringingCount: Int
        ): Notification {
            val config: TimerWidgetConfig? = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                TimerPrefsStore.getTimer(context, appWidgetId)
            } else {
                null
            }
            val title = when {
                config != null && config.label.isNotBlank() ->
                    context.getString(R.string.notification_title_labeled, config.label)
                else -> context.getString(R.string.notification_title_default)
            }
            val presetFormatted = config?.let { TimerFormatter.formatPresetShort(it.presetDurationMs) } ?: "0:00"
            val body = if (ringingCount > 1) {
                context.getString(R.string.notification_body_multiple, presetFormatted, ringingCount)
            } else {
                context.getString(R.string.notification_body_single, presetFormatted)
            }

            val dismissIntent = Intent(context, TimerAlarmReceiver::class.java).apply {
                action = TimerAlarmReceiver.ACTION_DISMISS
                data = Uri.parse("clocktimer://dismiss/$appWidgetId")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            val dismissPendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 1,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val addMinuteIntent = Intent(context, TimerAlarmReceiver::class.java).apply {
                action = TimerAlarmReceiver.ACTION_ADD_ONE_MINUTE
                data = Uri.parse("clocktimer://add1m/$appWidgetId")
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }
            val addMinutePendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId * 10 + 2,
                addMinuteIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_timer_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setContentIntent(openAppPendingIntent)
                .addAction(0, context.getString(R.string.action_dismiss), dismissPendingIntent)
                .addAction(0, context.getString(R.string.action_add_one_min), addMinutePendingIntent)
                .build()
        }

        private fun postFallbackNotification(context: Context, appWidgetId: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.notify(NOTIFICATION_ID, buildRingingNotification(context, appWidgetId, 1))
        }
    }
}
