package com.example.clocktimerwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.view.View
import android.view.View.MeasureSpec
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.clocktimerwidget.service.TimerAlarmReceiver
import com.example.clocktimerwidget.timer.TimerController
import com.example.clocktimerwidget.timer.TimerPrefsStore
import com.example.clocktimerwidget.timer.TimerStatus
import com.example.clocktimerwidget.timer.TimerWidgetConfig
import com.example.clocktimerwidget.widget.TimerWidgetProvider
import com.example.clocktimerwidget.widget.TimerWidgetRenderer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LabeledWidgetVerificationTest {

    private lateinit var context: Context
    private val testWidgetId = 99901

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        TimerController.deleteWidget(context, testWidgetId)
    }

    @After
    fun tearDown() {
        TimerController.deleteWidget(context, testWidgetId)
    }

    @Test
    fun labeledWidget_pinCallbackBroadcastAndFullAlarmCycleWork() {
        val provider = TimerWidgetProvider()
        val alarmReceiver = TimerAlarmReceiver()

        // 1. Simulate ACTION_WIDGET_PINNED broadcast with label "boiling water" and 30s preset
        val pinIntent = Intent(context, TimerWidgetProvider::class.java).apply {
            action = TimerWidgetProvider.ACTION_WIDGET_PINNED
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, testWidgetId)
            putExtra(TimerWidgetProvider.EXTRA_PRESET_MS, 30_000L)
            putExtra(TimerWidgetProvider.EXTRA_LABEL, "boiling water")
            putExtra(TimerWidgetProvider.EXTRA_SOUND_ENABLED, false)
            putExtra(TimerWidgetProvider.EXTRA_VIBRATE_ENABLED, false)
        }
        provider.onReceive(context, pinIntent)

        val saved = TimerPrefsStore.getTimer(context, testWidgetId)
        assertEquals("boiling water", saved.label)
        assertEquals(30_000L, saved.presetDurationMs)
        assertEquals(TimerStatus.IDLE, saved.state)

        // 2. Verify preview RemoteViews inflation & layout measurement with label
        val previewRv = TimerWidgetRenderer.buildPreviewRemoteViews(context, saved)
        val parent = FrameLayout(context)
        val inflated = previewRv.apply(context, parent)
        val labelView = inflated.findViewById<TextView>(R.id.timer_label)
        val staticView = inflated.findViewById<TextView>(R.id.timer_static_text)
        val chronoView = inflated.findViewById<Chronometer>(R.id.timer_chronometer)
        assertEquals(View.VISIBLE, labelView.visibility)
        assertEquals("boiling water", labelView.text.toString())
        assertEquals(View.VISIBLE, staticView.visibility)
        assertEquals("00:30", staticView.text.toString())
        assertEquals(View.GONE, chronoView.visibility)

        inflated.measure(
            MeasureSpec.makeMeasureSpec(500, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(500, MeasureSpec.EXACTLY)
        )
        inflated.layout(0, 0, 500, 500)
        assertTrue(labelView.height > 0 && labelView.width > 0)
        assertTrue(staticView.height > 0 && staticView.width > 0)

        // 3. Simulate Play button click broadcast -> RUNNING
        val toggleIntent = Intent(context, TimerWidgetProvider::class.java).apply {
            action = TimerWidgetProvider.ACTION_TOGGLE_PLAY_PAUSE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, testWidgetId)
        }
        provider.onReceive(context, toggleIntent)
        val running = TimerPrefsStore.getTimer(context, testWidgetId)
        assertEquals(TimerStatus.RUNNING, running.state)
        assertEquals("boiling water", running.label)
        assertTrue(running.endWallClockMs > System.currentTimeMillis())

        // 4. Simulate Pause click broadcast -> PAUSED
        Thread.sleep(250)
        provider.onReceive(context, toggleIntent)
        val paused = TimerPrefsStore.getTimer(context, testWidgetId)
        assertEquals(TimerStatus.PAUSED, paused.state)
        assertEquals("boiling water", paused.label)
        assertTrue(paused.remainingMs in 1_000L..30_000L)

        // 5. Simulate Alarm Expiry -> RINGING (starts TimerRingingService with labeled title)
        val expireIntent = Intent(context, TimerAlarmReceiver::class.java).apply {
            action = TimerAlarmReceiver.ACTION_TIMER_EXPIRED
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, testWidgetId)
        }
        alarmReceiver.onReceive(context, expireIntent)
        val ringing = TimerPrefsStore.getTimer(context, testWidgetId)
        assertEquals(TimerStatus.RINGING, ringing.state)
        assertEquals(0L, ringing.remainingMs)
        assertEquals("boiling water", ringing.label)

        // 6. Simulate +1 min action -> RUNNING (60s)
        val addOneIntent = Intent(context, TimerAlarmReceiver::class.java).apply {
            action = TimerAlarmReceiver.ACTION_ADD_ONE_MINUTE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, testWidgetId)
        }
        alarmReceiver.onReceive(context, addOneIntent)
        val snoozed = TimerPrefsStore.getTimer(context, testWidgetId)
        assertEquals(TimerStatus.RUNNING, snoozed.state)
        assertEquals(60_000L, snoozed.remainingMs)
        assertEquals("boiling water", snoozed.label)

        // 7. Simulate Reset click broadcast -> IDLE (back to 30s preset, label preserved)
        val resetIntent = Intent(context, TimerWidgetProvider::class.java).apply {
            action = TimerWidgetProvider.ACTION_RESET
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, testWidgetId)
        }
        provider.onReceive(context, resetIntent)
        val reset = TimerPrefsStore.getTimer(context, testWidgetId)
        assertEquals(TimerStatus.IDLE, reset.state)
        assertEquals(30_000L, reset.remainingMs)
        assertEquals("boiling water", reset.label)
    }

    @Test
    fun widgetResponsiveTiers_andColorOnlyPausedState_reapplyCleanly() {
        val expectedPrimary = context.getColor(R.color.widget_text_primary)
        val expectedPaused = context.getColor(R.color.widget_text_paused)

        for (bucket in TimerWidgetRenderer.WidgetSizeBucket.entries) {
            val baseConfig = TimerWidgetConfig(
                appWidgetId = testWidgetId,
                presetDurationMs = 120_000L,
                remainingMs = 120_000L,
                endWallClockMs = 0L,
                state = TimerStatus.IDLE,
                label = "goo goo dolls"
            )

            val parent = FrameLayout(context)
            val idleRv = TimerWidgetRenderer.buildRemoteViewsForBucket(context, baseConfig, bucket)
            assertEquals(TimerWidgetRenderer.CANONICAL_LAYOUT_RES, idleRv.layoutId)
            val view = idleRv.apply(context, parent)

            val labelView = view.findViewById<TextView>(R.id.timer_label)
            val chronoView = view.findViewById<Chronometer>(R.id.timer_chronometer)
            val staticView = view.findViewById<TextView>(R.id.timer_static_text)
            val statusView = view.findViewById<TextView>(R.id.timer_status_text)

            // IDLE checks
            assertEquals(View.VISIBLE, labelView.visibility)
            assertEquals(View.GONE, chronoView.visibility)
            assertEquals(View.VISIBLE, staticView.visibility)
            assertEquals(View.GONE, statusView.visibility)
            assertEquals(expectedPrimary, staticView.currentTextColor)

            // Reapply -> RUNNING (simulates tapping Play inside a widget stack or resized widget)
            val runningConfig = baseConfig.copy(
                state = TimerStatus.RUNNING,
                endWallClockMs = System.currentTimeMillis() + 120_000L
            )
            val runningRv = TimerWidgetRenderer.buildRemoteViewsForBucket(context, runningConfig, bucket)
            assertEquals(TimerWidgetRenderer.CANONICAL_LAYOUT_RES, runningRv.layoutId)
            runningRv.reapply(context, view)
            assertEquals(View.VISIBLE, chronoView.visibility)
            assertTrue(chronoView.isCountDown)
            assertEquals(View.GONE, staticView.visibility)
            assertEquals(View.GONE, statusView.visibility)

            // Reapply -> PAUSED (color-based visual cue, NO "PAUSED" text)
            val pausedConfig = baseConfig.copy(
                state = TimerStatus.PAUSED,
                remainingMs = 95_000L,
                endWallClockMs = 0L
            )
            val pausedRv = TimerWidgetRenderer.buildRemoteViewsForBucket(context, pausedConfig, bucket)
            assertEquals(TimerWidgetRenderer.CANONICAL_LAYOUT_RES, pausedRv.layoutId)
            pausedRv.reapply(context, view)
            assertEquals(View.GONE, chronoView.visibility)
            assertEquals(View.VISIBLE, staticView.visibility)
            assertEquals(View.GONE, statusView.visibility)
            assertEquals("01:35", staticView.text.toString())
            assertEquals(expectedPaused, staticView.currentTextColor)

            // Reapply -> IDLE (restores primary text color cleanly)
            idleRv.reapply(context, view)
            assertEquals(View.VISIBLE, staticView.visibility)
            assertEquals(View.GONE, statusView.visibility)
            assertEquals(expectedPrimary, staticView.currentTextColor)
        }
    }

    @Test
    fun responsiveRemoteViews_scalesMonotonically_withStableLayoutId() {
        // Verify size bucket selection fills 2x2 cells cleanly and scales larger cells
        assertEquals(
            TimerWidgetRenderer.WidgetSizeBucket.MINI,
            TimerWidgetRenderer.resolveSizeBucket(SizeF(108f, 108f))
        )
        assertEquals(
            TimerWidgetRenderer.WidgetSizeBucket.COMPACT,
            TimerWidgetRenderer.resolveSizeBucket(SizeF(124f, 139f))
        )
        assertEquals(
            TimerWidgetRenderer.WidgetSizeBucket.MEDIUM,
            TimerWidgetRenderer.resolveSizeBucket(SizeF(155f, 165f))
        )
        assertEquals(
            TimerWidgetRenderer.WidgetSizeBucket.MEDIUM,
            TimerWidgetRenderer.resolveSizeBucket(SizeF(320f, 150f))
        )
        assertEquals(
            TimerWidgetRenderer.WidgetSizeBucket.LARGE,
            TimerWidgetRenderer.resolveSizeBucket(SizeF(188f, 180f))
        )
        assertEquals(
            TimerWidgetRenderer.WidgetSizeBucket.XLARGE,
            TimerWidgetRenderer.resolveSizeBucket(SizeF(220f, 230f))
        )
        assertEquals(
            TimerWidgetRenderer.WidgetSizeBucket.XXLARGE,
            TimerWidgetRenderer.resolveSizeBucket(SizeF(280f, 290f))
        )

        val config = TimerWidgetConfig(
            appWidgetId = testWidgetId,
            presetDurationMs = 120_000L,
            remainingMs = 120_000L,
            endWallClockMs = 0L,
            state = TimerStatus.IDLE,
            label = "boo boo boo"
        )

        // Verify responsive RemoteViews(Map<SizeF, RemoteViews>) inflates & reapplies cleanly
        val responsiveParent = FrameLayout(context)
        val responsiveIdle = TimerWidgetRenderer.buildResponsiveRemoteViews(context, config)
        val responsiveView = responsiveIdle.apply(context, responsiveParent)
        val responsiveRunning = TimerWidgetRenderer.buildResponsiveRemoteViews(
            context,
            config.copy(
                state = TimerStatus.RUNNING,
                endWallClockMs = System.currentTimeMillis() + 120_000L
            )
        )
        responsiveRunning.reapply(context, responsiveView)
        assertEquals(
            View.VISIBLE,
            responsiveView.findViewById<Chronometer>(R.id.timer_chronometer).visibility
        )

        // Verify single inflated view scales monotonically across all tiers using the same layoutId
        val parent = FrameLayout(context)
        val initialRv = TimerWidgetRenderer.buildRemoteViewsForBucket(
            context,
            config,
            TimerWidgetRenderer.WidgetSizeBucket.COMPACT
        )
        val hostView = initialRv.apply(context, parent)

        var previousStageWidth = 0
        var previousCircleWidth = 0
        var previousPlayWidth = 0
        var previousTextSizePx = 0f

        for (bucket in TimerWidgetRenderer.WidgetSizeBucket.entries) {
            val tierRv = TimerWidgetRenderer.buildRemoteViewsForBucket(context, config, bucket)
            assertEquals(initialRv.layoutId, tierRv.layoutId)
            tierRv.reapply(context, hostView)

            hostView.measure(
                MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY)
            )
            hostView.layout(0, 0, 1600, 1600)

            val stage = hostView.findViewById<View>(R.id.widget_stage)
            val circle = hostView.findViewById<View>(R.id.widget_circle_container)
            val play = hostView.findViewById<View>(R.id.btn_play_pause)
            val staticText = hostView.findViewById<TextView>(R.id.timer_static_text)

            assertTrue(
                "Stage width should increase for $bucket (${stage.width} > $previousStageWidth)",
                stage.width > previousStageWidth
            )
            assertTrue(
                "Circle width should increase for $bucket (${circle.width} > $previousCircleWidth)",
                circle.width > previousCircleWidth
            )
            assertTrue(
                "Play button width should increase for $bucket (${play.width} > $previousPlayWidth)",
                play.width > previousPlayWidth
            )
            assertTrue(
                "Text size should increase for $bucket (${staticText.textSize} > $previousTextSizePx)",
                staticText.textSize > previousTextSizePx
            )

            previousStageWidth = stage.width
            previousCircleWidth = circle.width
            previousPlayWidth = play.width
            previousTextSizePx = staticText.textSize
        }
    }

    @Test
    fun expiredRunningTimer_neverDisplaysNegativeCountdown() {
        val expiredConfig = TimerWidgetConfig(
            appWidgetId = testWidgetId,
            presetDurationMs = 30_000L,
            remainingMs = 30_000L,
            endWallClockMs = System.currentTimeMillis() - 10_000L,
            state = TimerStatus.RUNNING,
            label = "boo boo boo",
            soundEnabled = false,
            vibrateEnabled = false
        )
        TimerPrefsStore.saveTimer(context, expiredConfig)

        val rv = TimerWidgetRenderer.buildRemoteViewsForBucket(
            context,
            expiredConfig,
            TimerWidgetRenderer.WidgetSizeBucket.COMPACT
        )
        val view = rv.apply(context, FrameLayout(context))
        val chronoView = view.findViewById<Chronometer>(R.id.timer_chronometer)
        val staticView = view.findViewById<TextView>(R.id.timer_static_text)

        assertEquals(View.GONE, chronoView.visibility)
        assertEquals(View.VISIBLE, staticView.visibility)
        assertEquals("00:00", staticView.text.toString())
        assertTrue(!staticView.text.toString().startsWith("-"))

        // Reconciling an expired RUNNING timer transitions it cleanly to RINGING
        assertTrue(TimerController.reconcileIfExpired(context, testWidgetId))
        assertEquals(TimerStatus.RINGING, TimerPrefsStore.getTimer(context, testWidgetId).state)
    }

    @Test
    fun labelPresence_neverShiftsDigits_andNeverOverlapsButtonsOrClips_acrossAllTiers() {
        val unlabeled = TimerWidgetConfig(
            appWidgetId = testWidgetId,
            presetDurationMs = 120_000L,
            remainingMs = 120_000L,
            endWallClockMs = 0L,
            state = TimerStatus.IDLE,
            label = ""
        )
        val longLabeled = unlabeled.copy(label = "Morning Espresso")
        val longLabeledRinging = longLabeled.copy(
            remainingMs = 0L,
            state = TimerStatus.RINGING
        )

        for (bucket in TimerWidgetRenderer.WidgetSizeBucket.entries) {
            val parent = FrameLayout(context)
            val view = TimerWidgetRenderer
                .buildRemoteViewsForBucket(context, unlabeled, bucket)
                .apply(context, parent)

            fun measureAndLayout() {
                view.measure(
                    MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY)
                )
                view.layout(0, 0, 1600, 1600)
            }

            measureAndLayout()
            val circle = view.findViewById<View>(R.id.widget_circle_container)
            val labelView = view.findViewById<TextView>(R.id.timer_label)
            val staticView = view.findViewById<TextView>(R.id.timer_static_text)
            val statusView = view.findViewById<TextView>(R.id.timer_status_text)
            val playBtn = view.findViewById<View>(R.id.btn_play_pause)

            val unlabeledTop = staticView.top
            val unlabeledBottom = staticView.bottom

            // Reapply with max-length label: center digits must stay at the exact same position
            TimerWidgetRenderer
                .buildRemoteViewsForBucket(context, longLabeled, bucket)
                .reapply(context, view)
            measureAndLayout()

            assertEquals("Digit top shifted when label added in $bucket", unlabeledTop, staticView.top)
            assertEquals("Digit bottom shifted when label added in $bucket", unlabeledBottom, staticView.bottom)
            assertEquals(View.VISIBLE, labelView.visibility)
            assertTrue(
                "Label should stay strictly above digits in $bucket (${labelView.bottom} <= ${staticView.top})",
                labelView.bottom <= staticView.top
            )
            assertTrue(
                "Label should fit inside circle bounds in $bucket",
                labelView.top >= 0 && labelView.left >= 0 && labelView.right <= circle.width
            )

            // Digits in circle coordinates converted to stage coordinates must stay above Play button
            val digitsBottomInStage = circle.top + staticView.bottom
            assertTrue(
                "Digits should stay above Play button in $bucket ($digitsBottomInStage <= ${playBtn.top})",
                digitsBottomInStage <= playBtn.top
            )

            // Reapply in RINGING state with long label + TIME'S UP: digits still stay centered & no overlap
            TimerWidgetRenderer
                .buildRemoteViewsForBucket(context, longLabeledRinging, bucket)
                .reapply(context, view)
            measureAndLayout()

            assertEquals("Digit top shifted in RINGING state in $bucket", unlabeledTop, staticView.top)
            assertEquals(View.VISIBLE, statusView.visibility)
            assertTrue(
                "Status text should stay below digits in $bucket (${statusView.top} >= ${staticView.bottom})",
                statusView.top >= staticView.bottom
            )
            assertTrue(
                "Status text should fit inside circle in $bucket (${statusView.bottom} <= ${circle.height})",
                statusView.bottom <= circle.height
            )
        }
    }
}
