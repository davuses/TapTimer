package com.example.clocktimerwidget

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.clocktimerwidget.service.TimerRingingService
import com.example.clocktimerwidget.timer.TimerFormatter
import com.example.clocktimerwidget.timer.TimerPrefsStore
import com.example.clocktimerwidget.timer.TimerWidgetConfig
import com.example.clocktimerwidget.ui.CircularTimerWidgetPreview
import com.example.clocktimerwidget.ui.PermissionsHelper
import com.example.clocktimerwidget.ui.PermissionsStatusCard
import com.example.clocktimerwidget.ui.TimerConfigActivity
import com.example.clocktimerwidget.ui.theme.ClockTimerWidgetTheme
import com.example.clocktimerwidget.widget.TimerWidgetProvider

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        TimerRingingService.ensureNotificationChannel(this)

        setContent {
            ClockTimerWidgetTheme {
                HomeScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasNotifPermission by remember {
        mutableStateOf(PermissionsHelper.hasNotificationPermission(context))
    }
    var canExactAlarm by remember {
        mutableStateOf(PermissionsHelper.canScheduleExactAlarms(context))
    }
    var activeWidgets by remember {
        mutableStateOf(loadActiveWidgets(context))
    }
    var promptedNotifOnce by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPermission = granted || PermissionsHelper.hasNotificationPermission(context)
    }

    // Prompt POST_NOTIFICATIONS cleanly on first launch if needed
    LaunchedEffect(Unit) {
        if (!promptedNotifOnce &&
            PermissionsHelper.needsNotificationRuntimePermission() &&
            !hasNotifPermission
        ) {
            promptedNotifOnce = true
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Refresh permission statuses and active widget list on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotifPermission = PermissionsHelper.hasNotificationPermission(context)
                canExactAlarm = PermissionsHelper.canScheduleExactAlarms(context)
                activeWidgets = loadActiveWidgets(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val appWidgetManager = remember(context) { AppWidgetManager.getInstance(context) }
    val canPinWidget = remember(appWidgetManager) { appWidgetManager.isRequestPinAppWidgetSupported }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Hero preview of the Material You circular timer widget
            CircularTimerWidgetPreview(
                durationMs = 120_000L,
                label = ""
            )

            // Permissions checklist
            if (hasNotifPermission && canExactAlarm) {
                AssistChip(
                    onClick = {},
                    label = { Text("Notifications & Exact Alarms Ready") }
                )
            } else {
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
                            context.startActivity(
                                PermissionsHelper.createExactAlarmSettingsIntent(context)
                            )
                        }
                    }
                )
            }

            // Add widget card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Add to Home Screen",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Place multiple independent countdown widgets on your home screen (e.g., 0:10, 1:30, 2:00). Tap the center digits of any widget anytime to change its preset.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (canPinWidget) {
                        Button(
                            onClick = {
                                val intent = Intent(context, TimerConfigActivity::class.java).apply {
                                    putExtra(TimerConfigActivity.EXTRA_PIN_NEW_WIDGET, true)
                                }
                                context.startActivity(intent)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Pin Timer Widget")
                        }
                    }
                }
            }

            // Active widgets list
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Active Home Screen Widgets (${activeWidgets.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (activeWidgets.isEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = "No timer widgets placed yet. Tap \"Pin Timer Widget\" above or add one from your home screen widget picker.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                } else {
                    activeWidgets.forEach { config ->
                        ActiveWidgetRow(
                            config = config,
                            onClick = {
                                val intent = Intent(context, TimerConfigActivity::class.java).apply {
                                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, config.appWidgetId)
                                }
                                context.startActivity(intent)
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ActiveWidgetRow(
    config: TimerWidgetConfig,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = config.label.ifBlank { "Timer #${config.appWidgetId}" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "State: ${config.state.name.lowercase().replaceFirstChar { it.uppercase() }} • Tap to edit",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = TimerFormatter.formatDuration(config.presetDurationMs),
                style = TextStyle(
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

private fun loadActiveWidgets(context: android.content.Context): List<TimerWidgetConfig> {
    val manager = AppWidgetManager.getInstance(context)
    val ids = manager.getAppWidgetIds(ComponentName(context, TimerWidgetProvider::class.java))
    return ids.sorted().map { TimerPrefsStore.getTimer(context, it) }
}
