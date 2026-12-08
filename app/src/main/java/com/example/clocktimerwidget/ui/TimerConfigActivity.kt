package com.example.clocktimerwidget.ui

import android.Manifest
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.clocktimerwidget.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.clocktimerwidget.timer.TimerController
import com.example.clocktimerwidget.timer.TimerFormatter
import com.example.clocktimerwidget.timer.TimerPrefsStore
import com.example.clocktimerwidget.timer.TimerWidgetConfig
import com.example.clocktimerwidget.ui.theme.ClockTimerWidgetTheme
import com.example.clocktimerwidget.widget.TimerWidgetProvider
import com.example.clocktimerwidget.widget.TimerWidgetRenderer
import java.util.Locale

class TimerConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var isPinNewMode: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Ensure widget placement is cancelled if user backs out without saving
        setResult(RESULT_CANCELED)

        isPinNewMode = intent?.getBooleanExtra(EXTRA_PIN_NEW_WIDGET, false) == true
        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (!isPinNewMode && appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val initialConfig = if (isPinNewMode) {
            TimerWidgetConfig(appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID)
        } else {
            TimerPrefsStore.getTimer(this, appWidgetId)
        }

        setContent {
            ClockTimerWidgetTheme {
                TimerConfigScreen(
                    initialConfig = initialConfig,
                    isPinNewMode = isPinNewMode,
                    onCancel = { finish() },
                    onSave = { updatedConfig ->
                        if (isPinNewMode) {
                            pinConfiguredWidget(updatedConfig)
                        } else {
                            TimerController.saveConfiguration(this, updatedConfig)
                            val resultIntent = Intent().apply {
                                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                            }
                            setResult(RESULT_OK, resultIntent)
                            finish()
                        }
                    }
                )
            }
        }
    }

    private fun pinConfiguredWidget(draftConfig: TimerWidgetConfig) {
        val appWidgetManager = AppWidgetManager.getInstance(this)
        if (!appWidgetManager.isRequestPinAppWidgetSupported) {
            Toast.makeText(
                this,
                "Long-press your home screen -> Widgets -> ${getString(R.string.app_name)}",
                Toast.LENGTH_LONG
            ).show()
            finish()
            return
        }

        // Persist as OEM fallback in case launcher triggers onUpdate before successCallback
        TimerPrefsStore.savePendingPinConfig(this, draftConfig)

        val provider = ComponentName(this, TimerWidgetProvider::class.java)
        val previewViews = TimerWidgetRenderer.buildPreviewRemoteViews(this, draftConfig)
        val extras = Bundle().apply {
            putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, previewViews)
        }

        val callbackIntent = Intent(this, TimerWidgetProvider::class.java).apply {
            action = TimerWidgetProvider.ACTION_WIDGET_PINNED
            putExtra(TimerWidgetProvider.EXTRA_PRESET_MS, draftConfig.presetDurationMs)
            putExtra(TimerWidgetProvider.EXTRA_LABEL, draftConfig.label.trim())
            putExtra(TimerWidgetProvider.EXTRA_SOUND_ENABLED, draftConfig.soundEnabled)
            putExtra(TimerWidgetProvider.EXTRA_VIBRATE_ENABLED, draftConfig.vibrateEnabled)
        }
        // Explicit intent with FLAG_MUTABLE so AppWidgetManager can fill in EXTRA_APPWIDGET_ID
        val successCallback = PendingIntent.getBroadcast(
            this,
            (System.currentTimeMillis() and 0x7FFFFFFF).toInt(),
            callbackIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        val requested = appWidgetManager.requestPinAppWidget(provider, extras, successCallback)
        if (!requested) {
            TimerPrefsStore.clearPendingPinConfig(this)
            Toast.makeText(
                this,
                "Long-press your home screen -> Widgets -> ${getString(R.string.app_name)}",
                Toast.LENGTH_LONG
            ).show()
        }
        finish()
    }

    companion object {
        const val EXTRA_PIN_NEW_WIDGET = "com.example.clocktimerwidget.extra.PIN_NEW_WIDGET"
    }
}

private val QUICK_PRESETS_MS = listOf(
    10_000L,       // 0:10 (fast testing)
    30_000L,       // 0:30
    90_000L,       // 1:30
    120_000L,      // 2:00
    300_000L,      // 5:00
    600_000L       // 10:00
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TimerConfigScreen(
    initialConfig: TimerWidgetConfig,
    isPinNewMode: Boolean,
    onCancel: () -> Unit,
    onSave: (TimerWidgetConfig) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val initialTotalSeconds = (initialConfig.presetDurationMs / 1000L).toInt().coerceIn(1, 5999)
    var minutes by remember { mutableIntStateOf(initialTotalSeconds / 60) }
    var seconds by remember { mutableIntStateOf(initialTotalSeconds % 60) }
    var label by remember { mutableStateOf(initialConfig.label) }
    var soundEnabled by remember { mutableStateOf(initialConfig.soundEnabled) }
    var vibrateEnabled by remember { mutableStateOf(initialConfig.vibrateEnabled) }

    var hasNotifPermission by remember {
        mutableStateOf(PermissionsHelper.hasNotificationPermission(context))
    }
    var canExactAlarm by remember {
        mutableStateOf(PermissionsHelper.canScheduleExactAlarms(context))
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted || PermissionsHelper.hasNotificationPermission(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPermission = PermissionsHelper.hasNotificationPermission(context)
                canExactAlarm = PermissionsHelper.canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val totalDurationMs = ((minutes * 60L) + seconds) * 1000L
    val isDurationValid = totalDurationMs >= TimerWidgetConfig.MIN_DURATION_MS

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (isPinNewMode) "New Timer Widget" else "Configure Timer Widget")
                },
                actions = {
                    TextButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            CircularTimerWidgetPreview(
                durationMs = totalDurationMs.coerceAtLeast(1_000L),
                label = label
            )

            PermissionsStatusCard(
                hasNotificationPermission = hasNotifPermission,
                canScheduleExactAlarms = canExactAlarm,
                onRequestNotificationPermission = {
                    if (PermissionsHelper.needsNotificationRuntimePermission()) {
                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onRequestExactAlarmPermission = {
                    runCatching {
                        context.startActivity(PermissionsHelper.createExactAlarmSettingsIntent(context))
                    }
                }
            )

            // Quick Presets
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Quick Presets",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    QUICK_PRESETS_MS.forEach { presetMs ->
                        val selected = totalDurationMs == presetMs
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val secTotal = (presetMs / 1000L).toInt()
                                minutes = secTotal / 60
                                seconds = secTotal % 60
                            },
                            label = {
                                Text(
                                    text = TimerFormatter.formatPresetShort(presetMs),
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        )
                    }
                }
            }

            // Custom MM:SS Picker
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Custom Duration (MM:SS)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DurationUnitPicker(
                            label = "Minutes",
                            value = minutes,
                            maxValue = 99,
                            onValueChange = { minutes = it }
                        )
                        Text(
                            text = ":",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                        DurationUnitPicker(
                            label = "Seconds",
                            value = seconds,
                            maxValue = 59,
                            onValueChange = { seconds = it }
                        )
                    }

                    if (!isDurationValid) {
                        Text(
                            text = "Set at least 00:01 to save this timer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Label Input
            OutlinedTextField(
                value = label,
                onValueChange = { if (it.length <= 16) label = it },
                label = { Text("Optional Label (e.g., Coffee, Rest)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            )

            // Sound & Vibrate Toggles
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Alarm Sound", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Loop default alarm tone when time is up",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = soundEnabled, onCheckedChange = { soundEnabled = it })
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Vibrate", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Vibrate while the timer alarm is ringing",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = vibrateEnabled, onCheckedChange = { vibrateEnabled = it })
                    }
                }
            }

            Button(
                onClick = {
                    if (isDurationValid) {
                        onSave(
                            initialConfig.copy(
                                presetDurationMs = totalDurationMs,
                                remainingMs = totalDurationMs,
                                label = label.trim(),
                                soundEnabled = soundEnabled,
                                vibrateEnabled = vibrateEnabled
                            )
                        )
                    }
                },
                enabled = isDurationValid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                val actionLabel = if (isPinNewMode) "Save & Pin Widget" else "Save Timer"
                Text(
                    text = "$actionLabel (${TimerFormatter.formatDuration(totalDurationMs)})",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFeatureSettings = "tnum"
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DurationUnitPicker(
    label: String,
    value: Int,
    maxValue: Int,
    onValueChange: (Int) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledTonalButton(
            onClick = { onValueChange(if (value >= maxValue) 0 else value + 1) },
            modifier = Modifier.width(84.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("+", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedTextField(
            value = String.format(Locale.US, "%02d", value),
            onValueChange = { raw ->
                val digits = raw.filter { it.isDigit() }.takeLast(2)
                val parsed = digits.toIntOrNull() ?: 0
                onValueChange(parsed.coerceIn(0, maxValue))
            },
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                fontFeatureSettings = "tnum"
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.width(84.dp),
            shape = RoundedCornerShape(12.dp)
        )
        FilledTonalButton(
            onClick = { onValueChange(if (value <= 0) maxValue else value - 1) },
            modifier = Modifier.width(84.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("−", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}
