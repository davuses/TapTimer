package com.example.clocktimerwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.example.clocktimerwidget.R
import com.example.clocktimerwidget.timer.TimerFormatter
import com.example.clocktimerwidget.timer.TimerPrefsStore
import com.example.clocktimerwidget.timer.TimerStatus
import com.example.clocktimerwidget.timer.TimerWidgetConfig
import com.example.clocktimerwidget.ui.TimerConfigActivity
import java.util.concurrent.ConcurrentHashMap

object TimerWidgetRenderer {

    private const val TAG = "TimerWidgetRenderer"
    private const val ONE_HOUR_MS = 60 * 60 * 1000L
    // Chronometer truncates (mBase - now) / 1000 toward zero. Adding 900ms keeps
    // the initial running display aligned with TimerFormatter's ceiling rounding
    // and provides a ~1.9s buffer so minor alarm dispatch latency never flashes -00:01.
    private const val CHRONOMETER_CEILING_BUFFER_MS = 900L

    internal enum class WidgetSizeBucket(
        val layoutRes: Int,
        val playBgRes: Int,
        val playPausedBgRes: Int,
        val standardTextSp: Float,
        val longTextSp: Float
    ) {
        COMPACT(
            layoutRes = R.layout.widget_timer_compact,
            playBgRes = R.drawable.bg_widget_play_squircle_compact,
            playPausedBgRes = R.drawable.bg_widget_play_squircle_paused_compact,
            standardTextSp = 19f,
            longTextSp = 15f
        ),
        MEDIUM(
            layoutRes = R.layout.widget_timer,
            playBgRes = R.drawable.bg_widget_play_squircle,
            playPausedBgRes = R.drawable.bg_widget_play_squircle_paused,
            standardTextSp = 23f,
            longTextSp = 18f
        )
    }

    private val lastRenderedBucket = ConcurrentHashMap<Int, WidgetSizeBucket>()

    fun updateWidget(
        context: Context,
        appWidgetId: Int,
        appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(context),
        optionsOverride: Bundle? = null
    ) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val config = TimerPrefsStore.getTimer(context, appWidgetId)
        val options = optionsOverride ?: appWidgetManager.getAppWidgetOptions(appWidgetId)
        val bucket = resolveSizeBucket(options)
        lastRenderedBucket[appWidgetId] = bucket

        val views = buildRemoteViewsForBucket(
            context = context,
            config = config,
            bucket = bucket,
            attachClicks = true
        )
        appWidgetManager.updateAppWidget(appWidgetId, views)
        Log.i(
            TAG,
            "Updated widget=$appWidgetId state=${config.state} bucket=$bucket label='${config.label}'"
        )
    }

    fun updateWidgetIfSizeBucketChanged(
        context: Context,
        appWidgetId: Int,
        newOptions: Bundle,
        appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(context)
    ) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val newBucket = resolveSizeBucket(newOptions)
        if (lastRenderedBucket[appWidgetId] == newBucket) {
            return
        }
        updateWidget(context, appWidgetId, appWidgetManager, optionsOverride = newOptions)
    }

    fun clearCachedBucket(appWidgetId: Int) {
        lastRenderedBucket.remove(appWidgetId)
    }

    fun buildPreviewRemoteViews(
        context: Context,
        config: TimerWidgetConfig
    ): RemoteViews {
        val idlePreview = config.copy(
            remainingMs = config.presetDurationMs,
            endWallClockMs = 0L,
            state = TimerStatus.IDLE
        )
        return buildRemoteViewsForBucket(
            context = context,
            config = idlePreview,
            bucket = WidgetSizeBucket.MEDIUM,
            attachClicks = false
        )
    }

    internal fun buildRemoteViewsForOptions(
        context: Context,
        config: TimerWidgetConfig,
        options: Bundle?,
        attachClicks: Boolean = true
    ): RemoteViews {
        val bucket = resolveSizeBucket(options)
        return buildRemoteViewsForBucket(context, config, bucket, attachClicks)
    }

    /**
     * Always use a single canonical runtime layout ([WidgetSizeBucket.COMPACT]) so the
     * RemoteViews layoutId never changes after inflation.
     *
     * On OxygenOS / ColorOS launchers, dragging a widget into a 2x2 StackGroupView fires
     * bogus oversized APPWIDGET_UPDATE_OPTIONS (e.g. 324x552, 324x180, 188x552) even though
     * the stack cell remains 124x139dp, AND CustomLauncherAppWidgetHostView silently drops
     * RemoteViews updates whenever the layoutId differs from the inflated view's layoutId.
     * Keeping one fixed layoutId guarantees every update uses the 1ms reapplyAsync fast path
     * and never clips buttons inside compact 2x2 stack cells.
     */
    internal fun resolveSizeBucket(@Suppress("UNUSED_PARAMETER") options: Bundle?): WidgetSizeBucket {
        return WidgetSizeBucket.COMPACT
    }

    private fun buildRemoteViewsForBucket(
        context: Context,
        config: TimerWidgetConfig,
        bucket: WidgetSizeBucket,
        attachClicks: Boolean
    ): RemoteViews {
        val views = RemoteViews(context.packageName, bucket.layoutRes)

        if (config.label.isNotBlank()) {
            views.setTextViewText(R.id.timer_label, config.label)
            views.setViewVisibility(R.id.timer_label, View.VISIBLE)
        } else {
            views.setViewVisibility(R.id.timer_label, View.GONE)
        }

        val nowWallClock = System.currentTimeMillis()
        val rawRemainingMs = if (config.state == TimerStatus.RUNNING) {
            config.endWallClockMs - nowWallClock
        } else {
            config.effectiveRemainingMs(nowWallClock)
        }
        val displayMs = rawRemainingMs.coerceAtLeast(0L)
        val textSizeSp = if (displayMs >= ONE_HOUR_MS) bucket.longTextSp else bucket.standardTextSp
        views.setTextViewTextSize(R.id.timer_chronometer, TypedValue.COMPLEX_UNIT_SP, textSizeSp)
        views.setTextViewTextSize(R.id.timer_static_text, TypedValue.COMPLEX_UNIT_SP, textSizeSp)

        when (config.state) {
            TimerStatus.RUNNING -> {
                views.setInt(
                    R.id.widget_circle_container,
                    "setBackgroundResource",
                    R.drawable.bg_widget_circle
                )
                views.setInt(
                    R.id.btn_play_pause,
                    "setBackgroundResource",
                    bucket.playBgRes
                )
                views.setColorStateList(
                    R.id.timer_static_text,
                    "setTextColor",
                    R.color.widget_text_primary
                )

                if (rawRemainingMs <= 0L) {
                    // Never start a countdown Chronometer at or past 00:00, which would tick negative.
                    views.setChronometerCountDown(R.id.timer_chronometer, true)
                    views.setChronometer(
                        R.id.timer_chronometer,
                        SystemClock.elapsedRealtime(),
                        null,
                        false
                    )
                    views.setViewVisibility(R.id.timer_chronometer, View.GONE)
                    views.setTextViewText(R.id.timer_static_text, TimerFormatter.formatDuration(0L))
                    views.setViewVisibility(R.id.timer_static_text, View.VISIBLE)
                    views.setViewVisibility(R.id.timer_status_text, View.GONE)
                    views.setImageViewResource(R.id.btn_play_pause, R.drawable.ic_widget_stop)
                    views.setContentDescription(
                        R.id.btn_play_pause,
                        context.getString(R.string.cd_stop_alarm)
                    )
                } else {
                    val baseElapsedRealtime =
                        SystemClock.elapsedRealtime() + rawRemainingMs + CHRONOMETER_CEILING_BUFFER_MS
                    // Make Chronometer VISIBLE before starting so updateRunning() sees isShown() == true
                    // even inside OEM widget stack containers.
                    views.setViewVisibility(R.id.timer_static_text, View.GONE)
                    views.setViewVisibility(R.id.timer_status_text, View.GONE)
                    views.setViewVisibility(R.id.timer_chronometer, View.VISIBLE)
                    views.setChronometerCountDown(R.id.timer_chronometer, true)
                    views.setChronometer(R.id.timer_chronometer, baseElapsedRealtime, null, true)

                    views.setImageViewResource(R.id.btn_play_pause, R.drawable.ic_widget_pause)
                    views.setContentDescription(
                        R.id.btn_play_pause,
                        context.getString(R.string.cd_pause)
                    )
                }
            }

            TimerStatus.PAUSED -> {
                views.setInt(
                    R.id.widget_circle_container,
                    "setBackgroundResource",
                    R.drawable.bg_widget_circle_paused
                )
                views.setInt(
                    R.id.btn_play_pause,
                    "setBackgroundResource",
                    bucket.playPausedBgRes
                )
                views.setChronometerCountDown(R.id.timer_chronometer, true)
                views.setChronometer(
                    R.id.timer_chronometer,
                    SystemClock.elapsedRealtime() + displayMs,
                    null,
                    false
                )
                views.setViewVisibility(R.id.timer_chronometer, View.GONE)
                views.setTextViewText(
                    R.id.timer_static_text,
                    TimerFormatter.formatDuration(displayMs)
                )
                views.setColorStateList(
                    R.id.timer_static_text,
                    "setTextColor",
                    R.color.widget_text_paused
                )
                views.setViewVisibility(R.id.timer_static_text, View.VISIBLE)
                views.setViewVisibility(R.id.timer_status_text, View.GONE)

                views.setImageViewResource(R.id.btn_play_pause, R.drawable.ic_widget_play)
                views.setContentDescription(
                    R.id.btn_play_pause,
                    context.getString(R.string.cd_resume)
                )
            }

            TimerStatus.IDLE -> {
                views.setInt(
                    R.id.widget_circle_container,
                    "setBackgroundResource",
                    R.drawable.bg_widget_circle
                )
                views.setInt(
                    R.id.btn_play_pause,
                    "setBackgroundResource",
                    bucket.playBgRes
                )
                views.setChronometerCountDown(R.id.timer_chronometer, true)
                views.setChronometer(
                    R.id.timer_chronometer,
                    SystemClock.elapsedRealtime() + config.presetDurationMs,
                    null,
                    false
                )
                views.setViewVisibility(R.id.timer_chronometer, View.GONE)
                views.setTextViewText(
                    R.id.timer_static_text,
                    TimerFormatter.formatDuration(config.presetDurationMs)
                )
                views.setColorStateList(
                    R.id.timer_static_text,
                    "setTextColor",
                    R.color.widget_text_primary
                )
                views.setViewVisibility(R.id.timer_static_text, View.VISIBLE)
                views.setViewVisibility(R.id.timer_status_text, View.GONE)

                views.setImageViewResource(R.id.btn_play_pause, R.drawable.ic_widget_play)
                views.setContentDescription(
                    R.id.btn_play_pause,
                    context.getString(R.string.cd_start)
                )
            }

            TimerStatus.RINGING -> {
                views.setInt(
                    R.id.widget_circle_container,
                    "setBackgroundResource",
                    R.drawable.bg_widget_circle_ringing
                )
                views.setInt(
                    R.id.btn_play_pause,
                    "setBackgroundResource",
                    bucket.playBgRes
                )
                views.setChronometerCountDown(R.id.timer_chronometer, true)
                views.setChronometer(
                    R.id.timer_chronometer,
                    SystemClock.elapsedRealtime(),
                    null,
                    false
                )
                views.setViewVisibility(R.id.timer_chronometer, View.GONE)
                views.setTextViewText(R.id.timer_static_text, TimerFormatter.formatDuration(0L))
                views.setColorStateList(
                    R.id.timer_static_text,
                    "setTextColor",
                    R.color.widget_text_primary
                )
                views.setViewVisibility(R.id.timer_static_text, View.VISIBLE)
                views.setTextViewText(R.id.timer_status_text, context.getString(R.string.status_ringing))
                views.setViewVisibility(R.id.timer_status_text, View.VISIBLE)

                views.setImageViewResource(R.id.btn_play_pause, R.drawable.ic_widget_stop)
                views.setContentDescription(
                    R.id.btn_play_pause,
                    context.getString(R.string.cd_stop_alarm)
                )
            }
        }

        if (attachClicks && config.appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            views.setOnClickPendingIntent(
                R.id.widget_circle_container,
                createConfigPendingIntent(context, config.appWidgetId)
            )
            views.setOnClickPendingIntent(
                R.id.btn_play_pause,
                createWidgetActionPendingIntent(
                    context,
                    config.appWidgetId,
                    TimerWidgetProvider.ACTION_TOGGLE_PLAY_PAUSE,
                    requestOffset = 1
                )
            )
            views.setOnClickPendingIntent(
                R.id.btn_reset,
                createWidgetActionPendingIntent(
                    context,
                    config.appWidgetId,
                    TimerWidgetProvider.ACTION_RESET,
                    requestOffset = 2
                )
            )
        }

        return views
    }

    private fun createWidgetActionPendingIntent(
        context: Context,
        appWidgetId: Int,
        action: String,
        requestOffset: Int
    ): PendingIntent {
        val intent = Intent(context, TimerWidgetProvider::class.java).apply {
            this.action = action
            data = Uri.parse("clocktimer://widget/$appWidgetId/$action")
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        return PendingIntent.getBroadcast(
            context,
            appWidgetId * 10 + requestOffset,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createConfigPendingIntent(
        context: Context,
        appWidgetId: Int
    ): PendingIntent {
        val intent = Intent(context, TimerConfigActivity::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
            data = Uri.parse("clocktimer://config/$appWidgetId")
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            appWidgetId * 10 + 3,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
