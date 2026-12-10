package com.example.clocktimerwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.util.SizeF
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
import kotlin.math.roundToInt

object TimerWidgetRenderer {

    private const val TAG = "TimerWidgetRenderer"
    private const val ONE_HOUR_MS = 60 * 60 * 1000L
    internal val CANONICAL_LAYOUT_RES = R.layout.widget_timer_compact

    // Chronometer truncates (mBase - now) / 1000 toward zero. Adding 900ms keeps
    // the initial running display aligned with TimerFormatter's ceiling rounding
    // and provides a ~1.9s buffer so minor alarm dispatch latency never flashes -00:01.
    private const val CHRONOMETER_CEILING_BUFFER_MS = 900L

    /**
     * Responsive size tiers mapped via Android 12+ [RemoteViews(Map<SizeF, RemoteViews>)].
     *
     * Every tier uses the exact same [CANONICAL_LAYOUT_RES] (`layoutId`) and scales its views
     * dynamically via API 31 layout/padding/text setters. This gives two key guarantees:
     * 1. The launcher picks the tier matching the widget's actual rendered bounds at layout time
     *    (avoiding bogus oversized APPWIDGET_UPDATE_OPTIONS in OxygenOS / ColorOS widget stacks,
     *    where 2x2 stack cells stay ~124x139dp and remain safely in [COMPACT]).
     * 2. Because `layoutId` never changes after inflation, every state transition and resize uses
     *    the fast `reapplyAsync` path and is never dropped by CustomLauncherAppWidgetHostView.
     */
    internal enum class WidgetSizeBucket(
        val minSizeDp: SizeF,
        val rootPaddingDp: Int,
        val stageDp: Float,
        val circleDp: Float,
        val circlePaddingHorizDp: Int,
        val playDp: Float,
        val playMarginDp: Float,
        val playPaddingDp: Int,
        val playBgRes: Int,
        val playPausedBgRes: Int,
        val resetDp: Float,
        val resetMarginDp: Float,
        val resetPaddingDp: Int,
        val standardTextDp: Float,
        val longTextDp: Float,
        val labelTextDp: Float,
        val labelTopMarginDp: Float,
        val labelMaxWidthDp: Float,
        val statusTextDp: Float,
        val statusBottomMarginDp: Float
    ) {
        MINI(
            minSizeDp = SizeF(96f, 96f),
            rootPaddingDp = 0,
            stageDp = 104f,
            circleDp = 90f,
            circlePaddingHorizDp = 6,
            playDp = 38f,
            playMarginDp = 1f,
            playPaddingDp = 9,
            playBgRes = R.drawable.bg_widget_play_squircle_compact,
            playPausedBgRes = R.drawable.bg_widget_play_squircle_paused_compact,
            resetDp = 30f,
            resetMarginDp = 5f,
            resetPaddingDp = 7,
            standardTextDp = 22f,
            longTextDp = 17f,
            labelTextDp = 9.5f,
            labelTopMarginDp = 17f,
            labelMaxWidthDp = 46f,
            statusTextDp = 8f,
            statusBottomMarginDp = 18f
        ),
        COMPACT(
            minSizeDp = SizeF(120f, 120f),
            rootPaddingDp = 0,
            stageDp = 122f,
            circleDp = 106f,
            circlePaddingHorizDp = 7,
            playDp = 44f,
            playMarginDp = 1f,
            playPaddingDp = 10,
            playBgRes = R.drawable.bg_widget_play_squircle,
            playPausedBgRes = R.drawable.bg_widget_play_squircle_paused,
            resetDp = 36f,
            resetMarginDp = 5f,
            resetPaddingDp = 8,
            standardTextDp = 27f,
            longTextDp = 21f,
            labelTextDp = 11f,
            labelTopMarginDp = 20f,
            labelMaxWidthDp = 54f,
            statusTextDp = 9f,
            statusBottomMarginDp = 20f
        ),
        MEDIUM(
            minSizeDp = SizeF(146f, 146f),
            rootPaddingDp = 0,
            stageDp = 144f,
            circleDp = 124f,
            circlePaddingHorizDp = 9,
            playDp = 52f,
            playMarginDp = 2f,
            playPaddingDp = 12,
            playBgRes = R.drawable.bg_widget_play_squircle_large,
            playPausedBgRes = R.drawable.bg_widget_play_squircle_paused_large,
            resetDp = 42f,
            resetMarginDp = 7f,
            resetPaddingDp = 9,
            standardTextDp = 31f,
            longTextDp = 24f,
            labelTextDp = 12.5f,
            labelTopMarginDp = 24f,
            labelMaxWidthDp = 64f,
            statusTextDp = 10f,
            statusBottomMarginDp = 24f
        ),
        LARGE(
            minSizeDp = SizeF(174f, 174f),
            rootPaddingDp = 0,
            stageDp = 172f,
            circleDp = 148f,
            circlePaddingHorizDp = 11,
            playDp = 62f,
            playMarginDp = 2f,
            playPaddingDp = 14,
            playBgRes = R.drawable.bg_widget_play_squircle_large,
            playPausedBgRes = R.drawable.bg_widget_play_squircle_paused_large,
            resetDp = 50f,
            resetMarginDp = 8f,
            resetPaddingDp = 11,
            standardTextDp = 38f,
            longTextDp = 29f,
            labelTextDp = 15f,
            labelTopMarginDp = 28f,
            labelMaxWidthDp = 76f,
            statusTextDp = 12f,
            statusBottomMarginDp = 28f
        ),
        XLARGE(
            minSizeDp = SizeF(216f, 216f),
            rootPaddingDp = 0,
            stageDp = 212f,
            circleDp = 182f,
            circlePaddingHorizDp = 14,
            playDp = 76f,
            playMarginDp = 3f,
            playPaddingDp = 18,
            playBgRes = R.drawable.bg_widget_play_squircle_xlarge,
            playPausedBgRes = R.drawable.bg_widget_play_squircle_paused_xlarge,
            resetDp = 62f,
            resetMarginDp = 10f,
            resetPaddingDp = 14,
            standardTextDp = 47f,
            longTextDp = 36f,
            labelTextDp = 18f,
            labelTopMarginDp = 35f,
            labelMaxWidthDp = 94f,
            statusTextDp = 14f,
            statusBottomMarginDp = 35f
        ),
        XXLARGE(
            minSizeDp = SizeF(268f, 268f),
            rootPaddingDp = 0,
            stageDp = 264f,
            circleDp = 228f,
            circlePaddingHorizDp = 18,
            playDp = 94f,
            playMarginDp = 4f,
            playPaddingDp = 22,
            playBgRes = R.drawable.bg_widget_play_squircle_xlarge,
            playPausedBgRes = R.drawable.bg_widget_play_squircle_paused_xlarge,
            resetDp = 76f,
            resetMarginDp = 13f,
            resetPaddingDp = 18,
            standardTextDp = 56f,
            longTextDp = 44f,
            labelTextDp = 22f,
            labelTopMarginDp = 44f,
            labelMaxWidthDp = 118f,
            statusTextDp = 17f,
            statusBottomMarginDp = 44f
        )
    }

    private val renderedWidgetIds = ConcurrentHashMap.newKeySet<Int>()

    fun updateWidget(
        context: Context,
        appWidgetId: Int,
        appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(context)
    ) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val config = TimerPrefsStore.getTimer(context, appWidgetId)
        val views = buildResponsiveRemoteViews(
            context = context,
            config = config,
            attachClicks = true
        )
        renderedWidgetIds.add(appWidgetId)
        appWidgetManager.updateAppWidget(appWidgetId, views)
        Log.i(
            TAG,
            "Updated responsive widget=$appWidgetId state=${config.state} tiers=${WidgetSizeBucket.entries.size} label='${config.label}'"
        )
    }

    fun ensureWidgetRendered(
        context: Context,
        appWidgetId: Int,
        appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(context)
    ) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        if (renderedWidgetIds.contains(appWidgetId)) {
            return
        }
        updateWidget(context, appWidgetId, appWidgetManager)
    }

    fun clearCachedWidget(appWidgetId: Int) {
        renderedWidgetIds.remove(appWidgetId)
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

    internal fun buildResponsiveRemoteViews(
        context: Context,
        config: TimerWidgetConfig,
        attachClicks: Boolean = true
    ): RemoteViews {
        val viewMapping = LinkedHashMap<SizeF, RemoteViews>(WidgetSizeBucket.entries.size)
        for (bucket in WidgetSizeBucket.entries) {
            viewMapping[bucket.minSizeDp] = buildRemoteViewsForBucket(
                context = context,
                config = config,
                bucket = bucket,
                attachClicks = attachClicks
            )
        }
        return RemoteViews(viewMapping)
    }

    internal fun resolveSizeBucket(actualSizeDp: SizeF?): WidgetSizeBucket {
        if (actualSizeDp == null) return WidgetSizeBucket.MINI
        return WidgetSizeBucket.entries
            .lastOrNull {
                actualSizeDp.width >= it.minSizeDp.width &&
                    actualSizeDp.height >= it.minSizeDp.height
            }
            ?: WidgetSizeBucket.MINI
    }

    internal fun buildRemoteViewsForBucket(
        context: Context,
        config: TimerWidgetConfig,
        bucket: WidgetSizeBucket,
        attachClicks: Boolean = true
    ): RemoteViews {
        val views = RemoteViews(context.packageName, CANONICAL_LAYOUT_RES)
        applyBucketSizing(context, views, bucket)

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
        val textSizeDp = if (displayMs >= ONE_HOUR_MS) bucket.longTextDp else bucket.standardTextDp
        // Size dial typography in DP so system font-size zoom never overflows the fixed-DP circle.
        views.setTextViewTextSize(R.id.timer_chronometer, TypedValue.COMPLEX_UNIT_DIP, textSizeDp)
        views.setTextViewTextSize(R.id.timer_static_text, TypedValue.COMPLEX_UNIT_DIP, textSizeDp)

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

    private fun applyBucketSizing(
        context: Context,
        views: RemoteViews,
        bucket: WidgetSizeBucket
    ) {
        val density = context.resources.displayMetrics.density
        fun dpToPx(dp: Int): Int = (dp * density).roundToInt()

        val rootPadPx = dpToPx(bucket.rootPaddingDp)
        views.setViewPadding(R.id.widget_root, rootPadPx, rootPadPx, rootPadPx, rootPadPx)

        views.setViewLayoutWidth(R.id.widget_stage, bucket.stageDp, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.widget_stage, bucket.stageDp, TypedValue.COMPLEX_UNIT_DIP)

        views.setViewLayoutWidth(
            R.id.widget_circle_container,
            bucket.circleDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        views.setViewLayoutHeight(
            R.id.widget_circle_container,
            bucket.circleDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        val circlePadPx = dpToPx(bucket.circlePaddingHorizDp)
        views.setViewPadding(R.id.widget_circle_container, circlePadPx, 0, circlePadPx, 0)

        views.setViewLayoutWidth(
            R.id.timer_label,
            bucket.labelMaxWidthDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        views.setViewLayoutMargin(
            R.id.timer_label,
            RemoteViews.MARGIN_TOP,
            bucket.labelTopMarginDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        views.setTextViewTextSize(
            R.id.timer_label,
            TypedValue.COMPLEX_UNIT_DIP,
            bucket.labelTextDp
        )

        views.setViewLayoutWidth(
            R.id.timer_status_text,
            bucket.labelMaxWidthDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        views.setViewLayoutMargin(
            R.id.timer_status_text,
            RemoteViews.MARGIN_BOTTOM,
            bucket.statusBottomMarginDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        views.setTextViewTextSize(
            R.id.timer_status_text,
            TypedValue.COMPLEX_UNIT_DIP,
            bucket.statusTextDp
        )

        views.setViewLayoutWidth(R.id.btn_play_pause, bucket.playDp, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.btn_play_pause, bucket.playDp, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutMargin(
            R.id.btn_play_pause,
            RemoteViews.MARGIN_START,
            bucket.playMarginDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        views.setViewLayoutMargin(
            R.id.btn_play_pause,
            RemoteViews.MARGIN_BOTTOM,
            bucket.playMarginDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        val playPadPx = dpToPx(bucket.playPaddingDp)
        views.setViewPadding(R.id.btn_play_pause, playPadPx, playPadPx, playPadPx, playPadPx)

        views.setViewLayoutWidth(R.id.btn_reset, bucket.resetDp, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutHeight(R.id.btn_reset, bucket.resetDp, TypedValue.COMPLEX_UNIT_DIP)
        views.setViewLayoutMargin(
            R.id.btn_reset,
            RemoteViews.MARGIN_TOP,
            bucket.resetMarginDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        views.setViewLayoutMargin(
            R.id.btn_reset,
            RemoteViews.MARGIN_END,
            bucket.resetMarginDp,
            TypedValue.COMPLEX_UNIT_DIP
        )
        val resetPadPx = dpToPx(bucket.resetPaddingDp)
        views.setViewPadding(R.id.btn_reset, resetPadPx, resetPadPx, resetPadPx, resetPadPx)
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
