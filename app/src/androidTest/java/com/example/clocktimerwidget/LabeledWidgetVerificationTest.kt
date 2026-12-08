package com.example.clocktimerwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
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
    fun widgetStackSizes_andColorOnlyPausedState_reapplyCleanly() {
        val sizeCases = listOf(
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 124)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 139)
            },
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 160)
            },
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 324)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 552)
            }
        )

        val expectedPrimary = context.getColor(R.color.widget_text_primary)
        val expectedPaused = context.getColor(R.color.widget_text_paused)

        for (options in sizeCases) {
            val baseConfig = TimerWidgetConfig(
                appWidgetId = testWidgetId,
                presetDurationMs = 120_000L,
                remainingMs = 120_000L,
                endWallClockMs = 0L,
                state = TimerStatus.IDLE,
                label = "goo goo dolls"
            )

            val parent = FrameLayout(context)
            val idleRv = TimerWidgetRenderer.buildRemoteViewsForOptions(context, baseConfig, options)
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

            // Reapply -> RUNNING (simulates tapping Play inside a widget stack)
            val runningConfig = baseConfig.copy(
                state = TimerStatus.RUNNING,
                endWallClockMs = System.currentTimeMillis() + 120_000L
            )
            val runningRv = TimerWidgetRenderer.buildRemoteViewsForOptions(context, runningConfig, options)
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
            val pausedRv = TimerWidgetRenderer.buildRemoteViewsForOptions(context, pausedConfig, options)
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
    fun bogusStackOptions_keepStableLayoutId_andReapplyCleanly() {
        val compactOptions = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 124)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 139)
        }
        val bogusStackOptionsList = listOf(
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 324)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 552)
            },
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 324)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
            },
            Bundle().apply {
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 188)
                putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 552)
            }
        )

        val idleConfig = TimerWidgetConfig(
            appWidgetId = testWidgetId,
            presetDurationMs = 120_000L,
            remainingMs = 120_000L,
            endWallClockMs = 0L,
            state = TimerStatus.IDLE,
            label = "boo boo boo"
        )

        val parent = FrameLayout(context)
        val initialRv = TimerWidgetRenderer.buildRemoteViewsForOptions(context, idleConfig, compactOptions)
        val hostView = initialRv.apply(context, parent)

        for (bogusOptions in bogusStackOptionsList) {
            val runningConfig = idleConfig.copy(
                state = TimerStatus.RUNNING,
                endWallClockMs = System.currentTimeMillis() + 120_000L
            )
            val runningRv = TimerWidgetRenderer.buildRemoteViewsForOptions(context, runningConfig, bogusOptions)
            assertEquals(initialRv.layoutId, runningRv.layoutId)
            runningRv.reapply(context, hostView)

            val chronoView = hostView.findViewById<Chronometer>(R.id.timer_chronometer)
            val staticView = hostView.findViewById<TextView>(R.id.timer_static_text)
            assertEquals(View.VISIBLE, chronoView.visibility)
            assertEquals(View.GONE, staticView.visibility)

            val resetRv = TimerWidgetRenderer.buildRemoteViewsForOptions(context, idleConfig, bogusOptions)
            assertEquals(initialRv.layoutId, resetRv.layoutId)
            resetRv.reapply(context, hostView)
            assertEquals(View.GONE, chronoView.visibility)
            assertEquals(View.VISIBLE, staticView.visibility)
            assertEquals("02:00", staticView.text.toString())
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

        val rv = TimerWidgetRenderer.buildRemoteViewsForOptions(context, expiredConfig, null)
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
}
