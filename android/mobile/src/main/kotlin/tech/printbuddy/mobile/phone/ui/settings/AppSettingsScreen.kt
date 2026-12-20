package tech.printbuddy.mobile.phone.ui.settings

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.PrintAlarm
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.PrintbuddyContainer
import tech.printbuddy.mobile.phone.bg.NotificationHelper
import tech.printbuddy.mobile.phone.data.net.PairingParseResult
import tech.printbuddy.mobile.phone.data.net.PairingPayload
import tech.printbuddy.mobile.phone.data.net.PairingPayloadParser
import tech.printbuddy.mobile.phone.data.store.NotificationPrefs
import tech.printbuddy.mobile.phone.data.store.ThemeMode
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.setup.PairingConfirmDialog
import tech.printbuddy.mobile.phone.ui.setup.QrCodeScanner
import tech.printbuddy.mobile.phone.ui.setup.QrScanOutcome
import tech.printbuddy.mobile.phone.ui.theme.AccentPreset

private val LOW_FILAMENT_STEPS = listOf(5, 10, 15, 20)
private val BED_COOLED_STEPS = listOf(30, 35, 40, 45)

/**
 * Local phone settings: appearance (theme mode, Material You dynamic color,
 * Wear-synced accent preset), Wear OS sync, background monitoring, a link to
 * local notifications, and server sign-out. When [notificationsOnly] is true,
 * shows only the local notification and print alarm controls.
 */
@Composable
fun AppSettingsScreen(
    container: PrintbuddyContainer,
    onBack: () -> Unit,
    onOpenNotifications: (() -> Unit)? = null,
    onRoutePairingToSetup: ((PairingPayload) -> Unit)? = null,
    notificationsOnly: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val settings by container.settings.collectAsStateWithLifecycle()
    val profile by container.profile.collectAsStateWithLifecycle()
    val prefs = settings.notifications
    val is24Hour = DateFormat.is24HourFormat(context)

    var hasNotifPermission by remember { mutableStateOf(container.notificationHelper.hasPermission()) }
    var canFullScreen by remember { mutableStateOf(PrintAlarm.canUseFullScreenIntent(context)) }
    var isSyncingWatch by remember { mutableStateOf(false) }
    var isScanningQr by remember { mutableStateOf(false) }
    var pendingQrPairing by remember { mutableStateOf<PairingPayload?>(null) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var humidityDraft by remember(prefs.humidityThreshold) {
        mutableFloatStateOf(prefs.humidityThreshold.toFloat().coerceIn(30f, 80f))
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasNotifPermission = container.notificationHelper.hasPermission()
        canFullScreen = PrintAlarm.canUseFullScreenIntent(context)
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        val granted = container.notificationHelper.hasPermission()
        hasNotifPermission = granted
        if (!granted) {
            scope.launch {
                val res = snackbarHostState.showSnackbar(
                    message = "Notifications are still blocked.",
                    actionLabel = "Open settings",
                    withDismissAction = true,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    openNotificationSettings(context)
                }
            }
        }
    }

    fun requestOrOpenNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings(context)
        }
    }

    fun updateNotifications(transform: (NotificationPrefs) -> NotificationPrefs) {
        container.updateSettings { current ->
            current.copy(notifications = transform(current.notifications))
        }
    }

    fun toggleBackgroundMonitoring(enabled: Boolean) {
        container.updateSettings { it.copy(bgMonitoringEnabled = enabled) }
        if (enabled && !hasNotifPermission &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = if (notificationsOnly) "Notifications" else "App settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_close),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!notificationsOnly) {
            // Appearance
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "Appearance")
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ThemeMode.SYSTEM to "System",
                                ThemeMode.LIGHT to "Light",
                                ThemeMode.DARK to "Dark",
                            ).forEach { (mode, label) ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = {
                                        container.updateSettings { it.copy(themeMode = mode) }
                                    },
                                    label = { Text(text = label) },
                                    leadingIcon = if (settings.themeMode == mode) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            HorizontalDivider()
                            SwitchRow(
                                title = "Dynamic color",
                                subtitle = "Use Material You wallpaper colors",
                                checked = settings.dynamicColor,
                                onCheckedChange = { enabled ->
                                    container.updateSettings { it.copy(dynamicColor = enabled) }
                                },
                            )
                        }

                        HorizontalDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Accent color",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = if (settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    "Also syncs to a paired Wear OS watch while dynamic color is active."
                                } else {
                                    "Syncs automatically to a paired Wear OS watch."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                AccentPreset.entries.forEach { preset ->
                                    AccentSwatchItem(
                                        preset = preset,
                                        selected = settings.accentPreset == preset,
                                        onClick = {
                                            container.updateSettings {
                                                it.copy(accentPreset = preset)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Wear OS
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "Wear OS")
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Watch,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Watch configuration",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "Push server address, credentials, and accent color to your watch.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        FilledTonalButton(
                            enabled = !isSyncingWatch,
                            onClick = {
                                isSyncingWatch = true
                                scope.launch {
                                    val ok = try {
                                        container.watchConfigSync.syncNow()
                                    } catch (e: CancellationException) {
                                        throw e
                                    } finally {
                                        isSyncingWatch = false
                                    }
                                    snackbarHostState.showSnackbar(
                                        if (ok) {
                                            "Synced configuration to Wear OS."
                                        } else {
                                            "Could not sync. Make sure a watch is paired and reachable."
                                        },
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            if (isSyncingWatch) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = "Syncing…")
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text(text = "Sync watch now")
                            }
                        }
                        HorizontalDivider()
                        SwitchRow(
                            title = "Follow watch face colors",
                            subtitle = "Use Wear OS dynamic colors when supported",
                            checked = settings.watchThemeFollowsWatchFace,
                            onCheckedChange = { enabled ->
                                container.updateSettings {
                                    it.copy(watchThemeFollowsWatchFace = enabled)
                                }
                            },
                        )
                    }
                }
            }

            BackgroundMonitoringSection(
                enabled = settings.bgMonitoringEnabled,
                onToggle = ::toggleBackgroundMonitoring,
                onOpenBatterySettings = { openBatteryOptimizationSettings(context) },
            )

            if (onOpenNotifications != null) {
                val notifSummary = when {
                    !hasNotifPermission -> "Permission off · Tap to configure"
                    !prefs.enabled -> "Off"
                    prefs.anyAlarmEnabled -> "On · Print alarm on"
                    else -> "On · Print alerts and channels"
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(title = "Notifications")
                    OutlinedCard(
                        onClick = onOpenNotifications,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (hasNotifPermission) {
                                    Icons.Rounded.Notifications
                                } else {
                                    Icons.Rounded.NotificationsOff
                                },
                                contentDescription = null,
                                tint = if (hasNotifPermission) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "App notifications",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = notifSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            }

            if (notificationsOnly) {
            // Notifications
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "Notifications")
                if (!hasNotifPermission) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = "Notification permission is off. Alerts cannot be shown.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = ::requestOrOpenNotificationPermission) {
                                Text(text = "Allow")
                            }
                        }
                    }
                }

                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SwitchRow(
                            title = "Enable notifications",
                            subtitle = "Show alerts from the connected Printbuddy server",
                            checked = prefs.enabled,
                            onCheckedChange = { enabled ->
                                updateNotifications { it.copy(enabled = enabled) }
                                if (enabled && !hasNotifPermission &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                ) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                        )

                        if (prefs.enabled) {
                            HorizontalDivider()
                            GroupLabel("Print events")
                            SwitchRow(
                                title = "Print finished",
                                checked = prefs.onFinished,
                                onCheckedChange = { v -> updateNotifications { it.copy(onFinished = v) } },
                            )
                            SwitchRow(
                                title = "Print failed",
                                checked = prefs.onFailed,
                                onCheckedChange = { v -> updateNotifications { it.copy(onFailed = v) } },
                            )
                            SwitchRow(
                                title = "Paused or upcoming pause",
                                checked = prefs.onPaused,
                                onCheckedChange = { v -> updateNotifications { it.copy(onPaused = v) } },
                            )
                            SwitchRow(
                                title = "Plate not empty",
                                checked = prefs.onPlateNotEmpty,
                                onCheckedChange = { v -> updateNotifications { it.copy(onPlateNotEmpty = v) } },
                            )
                            SwitchRow(
                                title = "Print started",
                                checked = prefs.onStarted,
                                onCheckedChange = { v -> updateNotifications { it.copy(onStarted = v) } },
                            )
                            SwitchRow(
                                title = "First layer complete",
                                checked = prefs.onFirstLayer,
                                onCheckedChange = { v -> updateNotifications { it.copy(onFirstLayer = v) } },
                            )
                            SwitchRow(
                                title = "Progress milestones",
                                checked = prefs.onMilestones,
                                onCheckedChange = { v -> updateNotifications { it.copy(onMilestones = v) } },
                            )
                            SwitchRow(
                                title = "Attach finish photo",
                                subtitle = "Include camera photo on finished and failed alerts",
                                checked = prefs.finishPhoto,
                                onCheckedChange = { v -> updateNotifications { it.copy(finishPhoto = v) } },
                            )

                            HorizontalDivider()
                            GroupLabel("Printer & AMS")
                            SwitchRow(
                                title = "Printer errors (HMS)",
                                checked = prefs.onHms,
                                onCheckedChange = { v -> updateNotifications { it.copy(onHms = v) } },
                            )
                            SwitchRow(
                                title = "Printer offline",
                                checked = prefs.onOffline,
                                onCheckedChange = { v -> updateNotifications { it.copy(onOffline = v) } },
                            )
                            SwitchRow(
                                title = "High AMS humidity",
                                subtitle = "Alert at or above ${humidityDraft.roundToInt()}%",
                                checked = prefs.onHumidity,
                                onCheckedChange = { v -> updateNotifications { it.copy(onHumidity = v) } },
                            )
                            if (prefs.onHumidity) {
                                Slider(
                                    value = humidityDraft,
                                    onValueChange = { humidityDraft = it },
                                    onValueChangeFinished = {
                                        val committed = humidityDraft.roundToInt().coerceIn(30, 80)
                                        updateNotifications { it.copy(humidityThreshold = committed) }
                                    },
                                    valueRange = 30f..80f,
                                )
                            }
                            SwitchRow(
                                title = "Drying finished",
                                checked = prefs.onDryingEnd,
                                onCheckedChange = { v -> updateNotifications { it.copy(onDryingEnd = v) } },
                            )
                            SwitchRow(
                                title = "Low filament",
                                subtitle = "Alert below ${prefs.lowFilamentThreshold}%",
                                checked = prefs.onLowFilament,
                                onCheckedChange = { v -> updateNotifications { it.copy(onLowFilament = v) } },
                            )
                            if (prefs.onLowFilament) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    LOW_FILAMENT_STEPS.forEach { pct ->
                                        FilterChip(
                                            selected = prefs.lowFilamentThreshold == pct,
                                            onClick = {
                                                updateNotifications {
                                                    it.copy(lowFilamentThreshold = pct)
                                                }
                                            },
                                            label = { Text(text = "$pct%") },
                                        )
                                    }
                                }
                            }
                            SwitchRow(
                                title = "Bed cooled",
                                subtitle = "Alert at or below ${prefs.bedCooledTemp}°C",
                                checked = prefs.onBedCooled,
                                onCheckedChange = { v -> updateNotifications { it.copy(onBedCooled = v) } },
                            )
                            if (prefs.onBedCooled) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    BED_COOLED_STEPS.forEach { temp ->
                                        FilterChip(
                                            selected = prefs.bedCooledTemp == temp,
                                            onClick = {
                                                updateNotifications { it.copy(bedCooledTemp = temp) }
                                            },
                                            label = { Text(text = "$temp°C") },
                                        )
                                    }
                                }
                            }

                            HorizontalDivider()
                            GroupLabel("Other alerts")
                            SwitchRow(
                                title = "Maintenance due",
                                checked = prefs.onMaintenanceDue,
                                onCheckedChange = { v -> updateNotifications { it.copy(onMaintenanceDue = v) } },
                            )
                            SwitchRow(
                                title = "Print outcome requests",
                                checked = prefs.onOutcomeRequest,
                                onCheckedChange = { v -> updateNotifications { it.copy(onOutcomeRequest = v) } },
                            )
                            SwitchRow(
                                title = "Cloudflare Access expired",
                                checked = prefs.onEdgeSessionEnded,
                                onCheckedChange = { v -> updateNotifications { it.copy(onEdgeSessionEnded = v) } },
                            )
                        }

                        HorizontalDivider()
                        ActionRow(
                            icon = Icons.Rounded.Notifications,
                            title = "Notification channels",
                            subtitle = "Adjust Android sound, vibration, and importance",
                            onClick = { openNotificationSettings(context) },
                        )
                        ActionRow(
                            icon = Icons.Rounded.NotificationsActive,
                            title = "Send test notification",
                            subtitle = "Verify Android permission and the Print alerts channel",
                            onClick = {
                                val helper = container.notificationHelper
                                hasNotifPermission = helper.hasPermission()
                                when {
                                    !hasNotifPermission -> {
                                        // On API 33+, notifPermissionLauncher shows the "Open settings"
                                        // snackbar if permission remains denied or is permanently suppressed.
                                        requestOrOpenNotificationPermission()
                                    }
                                    helper.isChannelBlocked(NotificationHelper.CHANNEL_PRINT_ALERTS) -> {
                                        openNotificationSettings(context)
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                "Print alerts channel is blocked in Android settings.",
                                            )
                                        }
                                    }
                                    helper.postTestAlert() -> {
                                        scope.launch { snackbarHostState.showSnackbar("Test notification sent.") }
                                    }
                                    else -> {
                                        scope.launch { snackbarHostState.showSnackbar("Could not post test notification.") }
                                    }
                                }
                            },
                        )
                    }
                }
            }

            // Print alarm
            if (prefs.enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(title = "Print alarm")
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Rings loudly at alarm volume and can appear over the lock screen.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            SwitchRow(
                                title = "Print finished",
                                checked = prefs.alarmOnFinished,
                                onCheckedChange = { v -> updateNotifications { it.copy(alarmOnFinished = v) } },
                            )
                            SwitchRow(
                                title = "Print failed or blocked",
                                checked = prefs.alarmOnFailed,
                                onCheckedChange = { v -> updateNotifications { it.copy(alarmOnFailed = v) } },
                            )
                            SwitchRow(
                                title = "Drying finished",
                                checked = prefs.alarmOnDryingEnd,
                                onCheckedChange = { v -> updateNotifications { it.copy(alarmOnDryingEnd = v) } },
                            )

                            if (prefs.anyAlarmEnabled) {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                                    !canFullScreen
                                ) {
                                    HorizontalDivider()
                                    ActionRow(
                                        icon = Icons.Rounded.NotificationsActive,
                                        title = "Allow full-screen alarms",
                                        subtitle = "Required to wake over the lock screen on Android 14+",
                                        onClick = { PrintAlarm.openFullScreenIntentSettings(context) },
                                    )
                                }

                                HorizontalDivider()
                                Text(
                                    text = "Ring duration",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    NotificationPrefs.ALARM_RING_MINUTE_STEPS.forEach { minutes ->
                                        FilterChip(
                                            selected = prefs.alarmRingMinutes == minutes,
                                            onClick = {
                                                updateNotifications {
                                                    it.copy(alarmRingMinutes = minutes)
                                                }
                                            },
                                            label = { Text(text = "${minutes}m") },
                                        )
                                    }
                                }

                                HorizontalDivider()
                                SwitchRow(
                                    title = "Active alarm window",
                                    subtitle = if (prefs.alarmWindowEnabled) {
                                        val start = formatMinutesOfDay(prefs.alarmWindowStartMinutes, is24Hour)
                                        val end = formatMinutesOfDay(prefs.alarmWindowEndMinutes, is24Hour)
                                        "Only ring between $start and $end"
                                    } else {
                                        "Ring at any time of day"
                                    },
                                    checked = prefs.alarmWindowEnabled,
                                    onCheckedChange = { v ->
                                        updateNotifications { it.copy(alarmWindowEnabled = v) }
                                    },
                                )
                                if (prefs.alarmWindowEnabled) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                showTimePicker(
                                                    context = context,
                                                    minutes = prefs.alarmWindowStartMinutes,
                                                    is24Hour = is24Hour,
                                                ) { picked ->
                                                    updateNotifications {
                                                        it.copy(alarmWindowStartMinutes = picked)
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Schedule,
                                                contentDescription = null,
                                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "From ${
                                                    formatMinutesOfDay(
                                                        prefs.alarmWindowStartMinutes,
                                                        is24Hour,
                                                    )
                                                }",
                                                maxLines = 1,
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                showTimePicker(
                                                    context = context,
                                                    minutes = prefs.alarmWindowEndMinutes,
                                                    is24Hour = is24Hour,
                                                ) { picked ->
                                                    updateNotifications {
                                                        it.copy(alarmWindowEndMinutes = picked)
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Schedule,
                                                contentDescription = null,
                                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "To ${
                                                    formatMinutesOfDay(
                                                        prefs.alarmWindowEndMinutes,
                                                        is24Hour,
                                                    )
                                                }",
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }

                                HorizontalDivider()
                                ActionRow(
                                    icon = Icons.Rounded.NotificationsActive,
                                    title = "Alarm sound & vibration",
                                    subtitle = "Open Android print alarm channel settings",
                                    onClick = {
                                        openNotificationSettings(context, PrintAlarm.PLAYER_CHANNEL_ID)
                                    },
                                )
                            }
                        }
                    }
                }
            }
            } else {
            // Server
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(title = "Server")
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val currentProfile = profile
                        if (currentProfile != null) {
                            Text(
                                text = currentProfile.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = currentProfile.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                if (isScanningQr) return@FilledTonalButton
                                isScanningQr = true
                                scope.launch {
                                    try {
                                        when (val scan = QrCodeScanner.scanQrCode(context)) {
                                            is QrScanOutcome.Scanned -> {
                                                when (
                                                    val parsed = PairingPayloadParser.parse(
                                                        raw = scan.rawValue,
                                                        allowBareServerUrl = false,
                                                    )
                                                ) {
                                                    is PairingParseResult.Valid -> {
                                                        pendingQrPairing = parsed.payload
                                                    }
                                                    is PairingParseResult.Invalid -> {
                                                        snackbarHostState.showSnackbar(parsed.message)
                                                    }
                                                }
                                            }
                                            QrScanOutcome.Cancelled -> Unit
                                            is QrScanOutcome.Unavailable -> {
                                                snackbarHostState.showSnackbar(scan.message)
                                            }
                                        }
                                    } finally {
                                        isScanningQr = false
                                    }
                                }
                            },
                            enabled = !isScanningQr,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QrCodeScanner,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                            Text(text = if (isScanningQr) "Opening scanner…" else "Scan pairing QR code")
                        }
                        OutlinedButton(
                            onClick = { showSignOutConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                            Text(text = "Change server / Sign out")
                        }
                    }
                }
            }

            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    val qrPairing = pendingQrPairing
    if (qrPairing != null) {
        key(qrPairing) {
            PairingConfirmDialog(
                container = container,
                payload = qrPairing,
                currentProfile = profile,
                onPaired = {
                    if (pendingQrPairing == qrPairing) {
                        pendingQrPairing = null
                    }
                    scope.launch { snackbarHostState.showSnackbar("Paired with ${qrPairing.hostDisplay}.") }
                },
                onNeedsTlsOrEdge = onRoutePairingToSetup?.let { routeToSetup ->
                    { failedPayload, _ ->
                        if (pendingQrPairing == qrPairing) {
                            pendingQrPairing = null
                        }
                        routeToSetup(failedPayload)
                    }
                },
                onDismiss = {
                    if (pendingQrPairing == qrPairing) {
                        pendingQrPairing = null
                    }
                },
            )
        }
    }

    if (showSignOutConfirm) {
        ConfirmDialog(
            title = "Sign out?",
            body = "Remove saved credentials and disconnect from this server?",
            confirmLabel = "Sign out",
            destructive = true,
            onConfirm = {
                showSignOutConfirm = false
                container.signOut()
            },
            onDismiss = { showSignOutConfirm = false },
        )
    }
}

@Composable
private fun BackgroundMonitoringSection(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title = "Background monitoring")
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                SwitchRow(
                    title = "Monitor in background",
                    subtitle = "Runs a connected-device foreground service for live alerts and widgets without wakelocks.",
                    checked = enabled,
                    onCheckedChange = onToggle,
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
                ActionRow(
                    icon = Icons.Rounded.BatteryAlert,
                    title = "Battery optimization settings",
                    subtitle = "Prevent Android from restricting background monitoring",
                    onClick = onOpenBatterySettings,
                )
            }
        }
    }
}

@Composable
private fun AccentSwatchItem(
    preset: AccentPreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val label = when (preset) {
        AccentPreset.CYAN -> "Cyan"
        AccentPreset.GREEN -> "Green"
        AccentPreset.BLUE -> "Blue"
        AccentPreset.PURPLE -> "Purple"
        AccentPreset.ORANGE -> "Orange"
        AccentPreset.RED -> "Red"
        AccentPreset.MONOCHROME -> "Mono"
    }
    val checkTint = if (preset.seedColor.luminance() > 0.45f) Color.Black else Color.White
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(preset.seedColor)
                .border(
                    width = if (selected) 3.dp else 1.dp,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    },
                    shape = CircleShape,
                )
                .semantics {
                    contentDescription = "$label accent"
                    this.selected = selected
                }
                .clickable(role = Role.RadioButton, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                },
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun formatMinutesOfDay(minutes: Int, is24Hour: Boolean): String {
    val clamped = minutes.coerceIn(0, 24 * 60 - 1)
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, clamped / 60)
        set(Calendar.MINUTE, clamped % 60)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val pattern = if (is24Hour) "HH:mm" else "h:mm a"
    return SimpleDateFormat(pattern, Locale.getDefault()).format(cal.time)
}

private fun showTimePicker(
    context: Context,
    minutes: Int,
    is24Hour: Boolean,
    onPicked: (Int) -> Unit,
) {
    val clamped = minutes.coerceIn(0, 24 * 60 - 1)
    TimePickerDialog(
        context,
        { _, hourOfDay, minute -> onPicked(hourOfDay * 60 + minute) },
        clamped / 60,
        clamped % 60,
        is24Hour,
    ).show()
}

private fun openBatteryOptimizationSettings(context: Context) {
    val primary = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    if (tryStartActivity(context, primary)) return
    openAppDetailsSettings(context)
}

private fun openNotificationSettings(context: Context, channelId: String? = null) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !channelId.isNullOrBlank()) {
        val channelIntent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        }
        if (tryStartActivity(context, channelIntent)) return
    }
    val appNotifIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    } else {
        Intent("android.settings.APP_NOTIFICATION_SETTINGS").apply {
            putExtra("app_package", context.packageName)
            putExtra("app_uid", context.applicationInfo.uid)
        }
    }
    if (tryStartActivity(context, appNotifIntent)) return
    openAppDetailsSettings(context)
}

private fun openAppDetailsSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.fromParts("package", context.packageName, null))
    tryStartActivity(context, intent)
}

private fun tryStartActivity(context: Context, intent: Intent): Boolean = try {
    if (context !is Activity) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
    true
} catch (_: Exception) {
    false
}
