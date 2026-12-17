package tech.printbuddy.mobile.phone.ui.settings

import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.NotificationEventField
import tech.printbuddy.mobile.phone.data.model.NotificationLogEntry
import tech.printbuddy.mobile.phone.data.model.NotificationProvider
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.UserNotificationPreferences
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.asStringOrNull
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toJsonIntArray
import tech.printbuddy.mobile.phone.data.model.toJsonObject
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import tech.printbuddy.mobile.phone.ui.printers.CompactTag
import tech.printbuddy.mobile.phone.ui.printers.StatusGreen
import tech.printbuddy.mobile.phone.ui.printers.hasPermission
import tech.printbuddy.mobile.phone.ui.setup.BannerCard
import tech.printbuddy.mobile.phone.ui.setup.formatApiError

private const val TAB_SETTINGS = 0
private const val TAB_LOGS = 1
private const val SECRET_PLACEHOLDER = "********"
private const val REDACTED_PLACEHOLDER = "[REDACTED]"
private const val DEFAULT_QUIET_START = "22:00"
private const val DEFAULT_QUIET_END = "07:00"
private const val DEFAULT_DIGEST_TIME = "08:00"
private const val LOGS_PAGE_LIMIT = 100
private const val CLEAR_LOGS_DAYS = 30
private const val KEEP_EXISTING_HINT = "Leave blank to keep existing"

private val DEFAULT_ENABLED_EVENTS = setOf(
    "on_print_complete",
    "on_print_failed",
    "on_print_stopped",
    "on_plate_not_empty",
    "on_print_confirm_request",
    "on_ams_drying_suspended",
    "on_queue_job_waiting",
    "on_queue_job_skipped",
    "on_queue_job_failed",
)

private enum class ConfigFieldKind {
    TEXT,
    URI,
    EMAIL,
    PHONE,
    NUMBER,
    SIGNED_NUMBER,
    MULTILINE_JSON,
    SELECT,
}

private data class ProviderConfigFieldSpec(
    val key: String,
    val label: String,
    val kind: ConfigFieldKind = ConfigFieldKind.TEXT,
    val required: Boolean = false,
    val isSecret: Boolean = isSecretConfigKey(key),
    val placeholder: String = "",
    val helperText: String? = null,
    val options: List<Pair<String, String>> = emptyList(),
    val showIf: (Map<String, String>) -> Boolean = { true },
)

private data class NotifyRecipientDraft(
    val id: String,
    val name: String,
    val deviceId: String,
    val initialDeviceId: String,
    val tokenInput: String,
    val hasStoredToken: Boolean,
    val storedTokenRaw: Any?,
    val enabled: Boolean,
    val liveActivitiesEnabled: Boolean,
) {
    override fun toString(): String =
        "NotifyRecipientDraft(id=$id, name=$name, enabled=$enabled, hasStoredToken=$hasStoredToken)"
}

private sealed interface EditorTarget {
    data object Create : EditorTarget
    data class Edit(val provider: NotificationProvider) : EditorTarget
}

/**
 * Server-side notification preferences, configured delivery providers,
 * registered Expo push app devices (`printbuddy_app`), and delivery logs.
 *
 * Secret configuration fields remain write-only when editing: they start blank
 * and never overwrite stored server secrets with blank strings or masked
 * placeholders. Printbuddy Mobile itself does not register an Expo push token.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerNotificationsScreen(
    session: Session,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    onOpenAppSettings: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val authMode = session.profile.authMode
    val isApiKey = authMode == AuthMode.API_KEY
    val canReadProviders = hasPermission(currentUser, authMode, Permissions.NOTIFICATIONS_READ)
    val canCreateProviders = hasPermission(currentUser, authMode, Permissions.NOTIFICATIONS_CREATE)
    val canUpdateProviders = hasPermission(currentUser, authMode, Permissions.NOTIFICATIONS_UPDATE)
    val canDeleteProviders = hasPermission(currentUser, authMode, Permissions.NOTIFICATIONS_DELETE)
    val canReadUserPrefs = authMode != AuthMode.NONE &&
        !isApiKey &&
        hasPermission(currentUser, authMode, Permissions.NOTIFICATIONS_USER_EMAIL)
    val canEditUserPrefs = !isApiKey && canReadUserPrefs
    val canReadPrinters = hasPermission(currentUser, authMode, Permissions.PRINTERS_READ)

    val sessionKey = Triple(session.profile.baseUrl, authMode, currentUser?.id)
    var selectedTab by remember(sessionKey) { mutableIntStateOf(TAB_SETTINGS) }
    val effectiveTab = if (canReadProviders) selectedTab else TAB_SETTINGS

    // Settings tab state
    var settingsRefreshNonce by remember(sessionKey) { mutableIntStateOf(0) }
    var hasLoadedSettings by remember(sessionKey) { mutableStateOf(false) }
    var isLoadingSettings by remember(sessionKey) { mutableStateOf(true) }
    var isRefreshingSettings by remember(sessionKey) { mutableStateOf(false) }
    var settingsLoadError by remember(sessionKey) { mutableStateOf<String?>(null) }

    var userPrefs by remember(sessionKey) { mutableStateOf<UserNotificationPreferences?>(null) }
    var savingUserPrefKey by remember(sessionKey) { mutableStateOf<String?>(null) }

    var providers by remember(sessionKey) { mutableStateOf<List<NotificationProvider>>(emptyList()) }
    var providersForbidden by remember(sessionKey) { mutableStateOf(false) }
    var providersUnavailable by remember(sessionKey) { mutableStateOf(false) }
    var printers by remember(sessionKey) { mutableStateOf<List<Printer>>(emptyList()) }
    var printersLoaded by remember(sessionKey) { mutableStateOf(false) }

    var busyProviderIds by remember(sessionKey) { mutableStateOf<Set<Int>>(emptySet()) }
    var testingProviderIds by remember(sessionKey) { mutableStateOf<Set<Int>>(emptySet()) }
    var isTestingAll by remember(sessionKey) { mutableStateOf(false) }

    var editorTarget by remember(sessionKey) { mutableStateOf<EditorTarget?>(null) }
    var pendingDeleteProvider by remember(sessionKey) { mutableStateOf<NotificationProvider?>(null) }

    // Logs tab state
    var logsRefreshNonce by remember(sessionKey) { mutableIntStateOf(0) }
    var hasLoadedLogs by remember(sessionKey) { mutableStateOf(false) }
    var lastLoadedLogsNonce by remember(sessionKey) { mutableIntStateOf(-1) }
    var isLoadingLogs by remember(sessionKey) { mutableStateOf(false) }
    var isRefreshingLogs by remember(sessionKey) { mutableStateOf(false) }
    var logsLoadError by remember(sessionKey) { mutableStateOf<String?>(null) }
    var logsForbidden by remember(sessionKey) { mutableStateOf(false) }
    var logsUnavailable by remember(sessionKey) { mutableStateOf(false) }
    var logs by remember(sessionKey) { mutableStateOf<List<NotificationLogEntry>>(emptyList()) }
    var showClearLogsDialog by remember(sessionKey) { mutableStateOf(false) }
    var isClearingLogs by remember(sessionKey) { mutableStateOf(false) }

    fun invalidateLogsIfLoaded() {
        if (hasLoadedLogs) {
            if (effectiveTab == TAB_LOGS) {
                logsRefreshNonce++
            } else {
                hasLoadedLogs = false
            }
        }
    }

    LaunchedEffect(
        session.profile.baseUrl,
        authMode,
        currentUser?.id,
        canReadProviders,
        canReadUserPrefs,
        canReadPrinters,
        settingsRefreshNonce,
    ) {
        if (!hasLoadedSettings) {
            isLoadingSettings = true
        } else {
            isRefreshingSettings = true
        }
        settingsLoadError = null

        var fatalError: Throwable? = null
        var providersSucceeded = false
        try {
            coroutineScope {
                val prefsDeferred = async {
                    if (!canReadUserPrefs) {
                        null to null
                    } else {
                        try {
                            session.integrations.getUserNotificationPreferences() to null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            null to e
                        }
                    }
                }
                val providersDeferred = async {
                    if (!canReadProviders) {
                        null to null
                    } else {
                        try {
                            session.integrations.listNotificationProviders() to null
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            null to e
                        }
                    }
                }
                val printersDeferred = async {
                    if (!canReadProviders || !canReadPrinters) {
                        null
                    } else {
                        try {
                            session.printers.list()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    }
                }

                val (loadedPrefs, prefsErr) = prefsDeferred.await()
                if (prefsErr == null) {
                    userPrefs = loadedPrefs
                } else if (prefsErr is ApiException &&
                    (prefsErr.isForbidden || prefsErr.isRouteAbsent || prefsErr.statusCode == 501)
                ) {
                    userPrefs = null
                } else {
                    if (!hasLoadedSettings) userPrefs = null
                    fatalError = prefsErr
                }

                val (loadedProviders, providersErr) = providersDeferred.await()
                providersSucceeded = providersErr == null && canReadProviders
                if (providersSucceeded) {
                    providers = loadedProviders.orEmpty()
                    providersForbidden = false
                    providersUnavailable = false
                } else if (providersErr is ApiException && providersErr.isForbidden) {
                    providersForbidden = true
                    providersUnavailable = false
                    providers = emptyList()
                } else if (providersErr is ApiException &&
                    (providersErr.isRouteAbsent || providersErr.statusCode == 501)
                ) {
                    providersUnavailable = true
                    providersForbidden = false
                    providers = emptyList()
                } else if (providersErr != null) {
                    if (!hasLoadedSettings) providers = emptyList()
                    fatalError = providersErr
                }

                val loadedPrinters = printersDeferred.await()
                if (loadedPrinters != null) {
                    printers = loadedPrinters
                    printersLoaded = true
                }
            }
        } finally {
            isLoadingSettings = false
            isRefreshingSettings = false
        }

        val err = fatalError
        val nothingLoaded = userPrefs == null &&
            !providersSucceeded &&
            !providersForbidden &&
            !providersUnavailable &&
            !hasLoadedSettings
        if (err != null && nothingLoaded) {
            settingsLoadError = formatApiError(err)
        } else if (err != null) {
            hasLoadedSettings = true
            snackbarHostState.showSnackbar(formatApiError(err))
        } else {
            hasLoadedSettings = true
        }
    }

    LaunchedEffect(
        session.profile.baseUrl,
        authMode,
        canReadProviders,
        effectiveTab,
        logsRefreshNonce,
    ) {
        if (effectiveTab != TAB_LOGS || !canReadProviders) return@LaunchedEffect
        if (hasLoadedLogs && lastLoadedLogsNonce == logsRefreshNonce) return@LaunchedEffect
        if (!hasLoadedLogs) {
            isLoadingLogs = true
        } else {
            isRefreshingLogs = true
        }
        logsLoadError = null
        try {
            logs = session.integrations.listNotificationLogs(limit = LOGS_PAGE_LIMIT)
            logsForbidden = false
            logsUnavailable = false
            hasLoadedLogs = true
            lastLoadedLogsNonce = logsRefreshNonce
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            when {
                e.isForbidden -> {
                    logsForbidden = true
                    logsUnavailable = false
                    logs = emptyList()
                }
                e.isRouteAbsent || e.statusCode == 501 -> {
                    logsUnavailable = true
                    logsForbidden = false
                    logs = emptyList()
                }
                else -> {
                    if (!hasLoadedLogs) {
                        logsLoadError = formatApiError(e)
                    } else {
                        isRefreshingLogs = false
                        snackbarHostState.showSnackbar(formatApiError(e))
                    }
                }
            }
        } catch (e: Throwable) {
            if (!hasLoadedLogs) {
                logsLoadError = formatApiError(e)
            } else {
                isRefreshingLogs = false
                snackbarHostState.showSnackbar(formatApiError(e))
            }
        } finally {
            isLoadingLogs = false
            isRefreshingLogs = false
        }
    }

    fun updateUserPref(
        key: String,
        transform: (UserNotificationPreferences) -> UserNotificationPreferences,
    ) {
        val previous = userPrefs ?: return
        if (!canEditUserPrefs || savingUserPrefKey != null) return
        val next = transform(previous)
        if (next == previous) return
        userPrefs = next
        savingUserPrefKey = key
        scope.launch {
            var errorText: String? = null
            try {
                userPrefs = session.integrations.updateUserNotificationPreferences(next)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                userPrefs = previous
                errorText = formatApiError(e)
            } finally {
                savingUserPrefKey = null
            }
            errorText?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    fun toggleProviderEnabled(provider: NotificationProvider, checked: Boolean) {
        if (!canUpdateProviders || provider.id in busyProviderIds) return
        busyProviderIds = busyProviderIds + provider.id
        providers = providers.map { if (it.id == provider.id) it.copy(enabled = checked) else it }
        scope.launch {
            var errorText: String? = null
            try {
                val updated = session.integrations.updateNotificationProvider(
                    providerId = provider.id,
                    patch = JSONObject().put("enabled", checked),
                )
                providers = providers.map { if (it.id == updated.id) updated else it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                providers = providers.map {
                    if (it.id == provider.id) it.copy(enabled = provider.enabled) else it
                }
                errorText = formatApiError(e)
            } finally {
                busyProviderIds = busyProviderIds - provider.id
            }
            errorText?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    fun testProvider(provider: NotificationProvider) {
        if (!canUpdateProviders || provider.id in busyProviderIds || isTestingAll) return
        busyProviderIds = busyProviderIds + provider.id
        testingProviderIds = testingProviderIds + provider.id
        scope.launch {
            var message: String? = null
            try {
                val result = session.integrations.testNotificationProvider(provider.id)
                message = result.message.ifBlank {
                    if (result.success) "Test sent to ${provider.name}." else "Test failed."
                }
                settingsRefreshNonce++
                invalidateLogsIfLoaded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = formatApiError(e)
            } finally {
                busyProviderIds = busyProviderIds - provider.id
                testingProviderIds = testingProviderIds - provider.id
            }
            message?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    fun testAll() {
        if (!canUpdateProviders || isTestingAll || busyProviderIds.isNotEmpty()) return
        isTestingAll = true
        scope.launch {
            var message: String? = null
            try {
                val results = session.integrations.testAllNotifications()
                message = when {
                    results.isEmpty() -> "No enabled providers to test."
                    else -> {
                        val succeeded = results.count { it.success }
                        val failed = results.size - succeeded
                        when {
                            failed == 0 -> {
                                val noun = if (succeeded == 1) "provider" else "providers"
                                "Test sent to $succeeded $noun."
                            }
                            succeeded == 0 -> {
                                val detail = if (failed == 1) ": ${results.first().message}" else ""
                                "All $failed test(s) failed$detail"
                            }
                            else -> "Test finished: $succeeded succeeded, $failed failed."
                        }
                    }
                }
                settingsRefreshNonce++
                invalidateLogsIfLoaded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = formatApiError(e)
            } finally {
                isTestingAll = false
            }
            message?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    fun deleteProvider(provider: NotificationProvider) {
        if (!canDeleteProviders || provider.id in busyProviderIds) return
        busyProviderIds = busyProviderIds + provider.id
        scope.launch {
            var message: String? = null
            try {
                session.integrations.deleteNotificationProvider(provider.id)
                providers = providers.filterNot { it.id == provider.id }
                val verb = if (provider.isAppDevice) "Unregistered" else "Deleted"
                message = "$verb ${provider.name}."
                invalidateLogsIfLoaded()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = formatApiError(e)
            } finally {
                busyProviderIds = busyProviderIds - provider.id
            }
            message?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    fun clearLogs(olderThanDays: Int = CLEAR_LOGS_DAYS) {
        if (!canDeleteProviders || isClearingLogs) return
        val days = olderThanDays.coerceAtLeast(1)
        isClearingLogs = true
        scope.launch {
            var message: String? = null
            try {
                session.integrations.clearNotificationLogs(days)
                message = "Cleared logs older than $days ${if (days == 1) "day" else "days"}."
                logsRefreshNonce++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = formatApiError(e)
            } finally {
                isClearingLogs = false
            }
            message?.let { snackbarHostState.showSnackbar(it) }
        }
    }

    val showAddFab = effectiveTab == TAB_SETTINGS &&
        canReadProviders &&
        canCreateProviders &&
        !isLoadingSettings &&
        settingsLoadError == null &&
        !providersForbidden &&
        !providersUnavailable

    val isRefreshingActive = if (effectiveTab == TAB_LOGS) {
        isLoadingLogs || isRefreshingLogs
    } else {
        isLoadingSettings || isRefreshingSettings
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Server notifications",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_close),
                        )
                    }
                },
                actions = {
                    IconButton(
                        enabled = !isRefreshingActive,
                        onClick = {
                            if (effectiveTab == TAB_LOGS) {
                                logsRefreshNonce++
                            } else {
                                settingsRefreshNonce++
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (showAddFab) {
                FloatingActionButton(
                    onClick = { editorTarget = EditorTarget.Create },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Add provider",
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (canReadProviders) {
                PrimaryTabRow(selectedTabIndex = effectiveTab) {
                    Tab(
                        selected = effectiveTab == TAB_SETTINGS,
                        onClick = { selectedTab = TAB_SETTINGS },
                        text = { Text(text = "Settings", maxLines = 1) },
                    )
                    Tab(
                        selected = effectiveTab == TAB_LOGS,
                        onClick = { selectedTab = TAB_LOGS },
                        text = { Text(text = "Logs", maxLines = 1) },
                    )
                }
            }

            if (effectiveTab == TAB_SETTINGS) {
                SettingsTabContent(
                    isApiKey = isApiKey,
                    currentUser = currentUser,
                    isLoading = isLoadingSettings,
                    isRefreshing = isRefreshingSettings,
                    loadError = settingsLoadError,
                    userPrefs = userPrefs,
                    canEditUserPrefs = canEditUserPrefs,
                    savingUserPrefKey = savingUserPrefKey,
                    canReadProviders = canReadProviders,
                    canCreateProviders = canCreateProviders,
                    canUpdateProviders = canUpdateProviders,
                    canDeleteProviders = canDeleteProviders,
                    providersForbidden = providersForbidden,
                    providersUnavailable = providersUnavailable,
                    providers = providers,
                    printers = printers,
                    busyProviderIds = busyProviderIds,
                    testingProviderIds = testingProviderIds,
                    isTestingAll = isTestingAll,
                    onRefresh = { settingsRefreshNonce++ },
                    onUpdateUserPref = ::updateUserPref,
                    onTestAll = ::testAll,
                    onAddProvider = { editorTarget = EditorTarget.Create },
                    onToggleProvider = ::toggleProviderEnabled,
                    onTestProvider = ::testProvider,
                    onEditProvider = { editorTarget = EditorTarget.Edit(it) },
                    onRequestDeleteProvider = { pendingDeleteProvider = it },
                    onOpenAppSettings = onOpenAppSettings,
                    modifier = Modifier.weight(1f),
                )
            } else {
                LogsTabContent(
                    isLoading = isLoadingLogs,
                    isRefreshing = isRefreshingLogs,
                    loadError = logsLoadError,
                    forbidden = logsForbidden,
                    unavailable = logsUnavailable,
                    logs = logs,
                    canDeleteLogs = canDeleteProviders,
                    isClearing = isClearingLogs,
                    onRefresh = { logsRefreshNonce++ },
                    onRequestClear = { showClearLogsDialog = true },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    val activeEditor = editorTarget
    if (activeEditor != null) {
        NotificationProviderEditorDialog(
            session = session,
            existing = (activeEditor as? EditorTarget.Edit)?.provider,
            initialPrinters = printers,
            printersAlreadyLoaded = printersLoaded,
            canReadPrinters = canReadPrinters,
            onPrintersLoaded = { loaded ->
                printers = loaded
                printersLoaded = true
            },
            onDismiss = { editorTarget = null },
            onSaved = { saved, isEdit ->
                providers = if (isEdit) {
                    providers.map { if (it.id == saved.id) saved else it }
                } else {
                    listOf(saved) + providers.filterNot { it.id == saved.id }
                }
                editorTarget = null
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (isEdit) "Updated ${saved.name}." else "Added ${saved.name}.",
                    )
                }
            },
        )
    }

    val deleteTarget = pendingDeleteProvider
    if (deleteTarget != null) {
        val isApp = deleteTarget.isAppDevice
        ConfirmDialog(
            title = if (isApp) "Unregister ${deleteTarget.name}?" else "Delete ${deleteTarget.name}?",
            body = if (isApp) {
                "Remove this registered app device from the server so it stops receiving push notifications."
            } else {
                "Delete this ${NotificationProvider.displayType(deleteTarget.providerType)} notification provider from the server?"
            },
            confirmLabel = if (isApp) "Unregister" else "Delete",
            destructive = true,
            onConfirm = {
                pendingDeleteProvider = null
                deleteProvider(deleteTarget)
            },
            onDismiss = { pendingDeleteProvider = null },
        )
    }

    if (showClearLogsDialog) {
        ClearLogsConfirmDialog(
            enabled = !isClearingLogs,
            onClearOlderThan30Days = {
                showClearLogsDialog = false
                clearLogs(CLEAR_LOGS_DAYS)
            },
            onDismiss = { showClearLogsDialog = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsTabContent(
    isApiKey: Boolean,
    currentUser: CurrentUser?,
    isLoading: Boolean,
    isRefreshing: Boolean,
    loadError: String?,
    userPrefs: UserNotificationPreferences?,
    canEditUserPrefs: Boolean,
    savingUserPrefKey: String?,
    canReadProviders: Boolean,
    canCreateProviders: Boolean,
    canUpdateProviders: Boolean,
    canDeleteProviders: Boolean,
    providersForbidden: Boolean,
    providersUnavailable: Boolean,
    providers: List<NotificationProvider>,
    printers: List<Printer>,
    busyProviderIds: Set<Int>,
    testingProviderIds: Set<Int>,
    isTestingAll: Boolean,
    onRefresh: () -> Unit,
    onUpdateUserPref: (String, (UserNotificationPreferences) -> UserNotificationPreferences) -> Unit,
    onTestAll: () -> Unit,
    onAddProvider: () -> Unit,
    onToggleProvider: (NotificationProvider, Boolean) -> Unit,
    onTestProvider: (NotificationProvider) -> Unit,
    onEditProvider: (NotificationProvider) -> Unit,
    onRequestDeleteProvider: (NotificationProvider) -> Unit,
    onOpenAppSettings: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val providersAccessible = canReadProviders && !providersForbidden && !providersUnavailable
    val printersById = remember(printers) { printers.associateBy { it.id } }

    when {
        isLoading -> LoadingState(
            message = stringResource(R.string.loading),
            modifier = modifier,
        )
        loadError != null -> ErrorState(
            message = loadError,
            onRetry = onRefresh,
            modifier = modifier,
        )
        !providersAccessible && userPrefs == null -> {
            EmptyState(
                icon = Icons.Rounded.NotificationsOff,
                title = "Server notifications unavailable",
                subtitle = if (providersUnavailable) {
                    "This Printbuddy server does not support server notification routes. Update your server to manage notification providers here."
                } else {
                    "Server notification routes require the notifications:read permission (or a newer Printbuddy server)."
                },
                actionLabel = if (onOpenAppSettings != null) "App alerts" else null,
                onAction = onOpenAppSettings,
                modifier = modifier,
            )
        }
        else -> {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                modifier = modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (isApiKey && providersAccessible) {
                        BannerCard(
                            icon = Icons.Rounded.Info,
                            title = "Read-only session",
                            body = "Sign in with password or SSO to add, edit, test, or delete server notification providers.",
                            isError = false,
                        )
                    }

                    if (userPrefs != null) {
                        UserPreferencesSection(
                            prefs = userPrefs,
                            userEmail = currentUser?.email,
                            hasUserContext = currentUser != null,
                            canEdit = canEditUserPrefs,
                            savingKey = savingUserPrefKey,
                            onUpdate = onUpdateUserPref,
                        )
                    }

                    if (providersAccessible) {
                        val regularProviders = remember(providers) {
                            providers.filterNot { it.isAppDevice }
                        }
                        val appDeviceProviders = remember(providers) {
                            providers.filter { it.isAppDevice }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(
                                title = "Server providers",
                                trailing = if (canUpdateProviders && providers.isNotEmpty()) {
                                    {
                                        TextButton(
                                            enabled = !isTestingAll && busyProviderIds.isEmpty(),
                                            onClick = onTestAll,
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        ) {
                                            if (isTestingAll) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(text = "Testing…", maxLines = 1)
                                            } else {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(text = "Test all", maxLines = 1)
                                            }
                                        }
                                    }
                                } else {
                                    null
                                },
                            )

                            if (regularProviders.isEmpty()) {
                                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "No server notification providers configured yet.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (canCreateProviders) {
                                            FilledTonalButton(onClick = onAddProvider) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                                )
                                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                                Text(text = "Add provider")
                                            }
                                        }
                                    }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    regularProviders.forEach { provider ->
                                        NotificationProviderCard(
                                            provider = provider,
                                            printersById = printersById,
                                            canUpdate = canUpdateProviders,
                                            canDelete = canDeleteProviders,
                                            isBusy = provider.id in busyProviderIds || isTestingAll,
                                            isTesting = provider.id in testingProviderIds,
                                            onToggleEnabled = { onToggleProvider(provider, it) },
                                            onTest = { onTestProvider(provider) },
                                            onEdit = { onEditProvider(provider) },
                                            onDelete = { onRequestDeleteProvider(provider) },
                                        )
                                    }
                                }
                            }
                        }

                        if (appDeviceProviders.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                SectionHeader(title = "Registered app devices")
                                AppRelayInfoCard(onOpenAppSettings = onOpenAppSettings)
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    appDeviceProviders.forEach { provider ->
                                        NotificationProviderCard(
                                            provider = provider,
                                            printersById = printersById,
                                            canUpdate = canUpdateProviders,
                                            canDelete = canDeleteProviders,
                                            isBusy = provider.id in busyProviderIds || isTestingAll,
                                            isTesting = provider.id in testingProviderIds,
                                            onToggleEnabled = { onToggleProvider(provider, it) },
                                            onTest = { onTestProvider(provider) },
                                            onEdit = { onEditProvider(provider) },
                                            onDelete = { onRequestDeleteProvider(provider) },
                                        )
                                    }
                                }
                            }
                        }
                    } else if (providersForbidden || providersUnavailable) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(title = "Server providers")
                            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = if (providersUnavailable) {
                                        "Server notification provider management is not available on this Printbuddy version."
                                    } else {
                                        "Your account does not have notifications:read permission to view server providers."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(if (canCreateProviders && providersAccessible) 76.dp else 12.dp))
                }
            }
        }
    }
}

@Composable
private fun UserPreferencesSection(
    prefs: UserNotificationPreferences,
    userEmail: String?,
    hasUserContext: Boolean,
    canEdit: Boolean,
    savingKey: String?,
    onUpdate: (String, (UserNotificationPreferences) -> UserNotificationPreferences) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title = "My notification preferences")
        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val subtitle = when {
                    !userEmail.isNullOrBlank() -> "Personal email alerts sent to $userEmail."
                    hasUserContext -> "Add an email address to your account to save personal email alerts."
                    else -> "Personal email alerts for your print jobs."
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PreferenceSwitchRow(
                    title = "Print started",
                    checked = prefs.notifyPrintStart,
                    enabled = canEdit && savingKey == null,
                    saving = savingKey == "notify_print_start",
                    onCheckedChange = { checked ->
                        onUpdate("notify_print_start") { it.copy(notifyPrintStart = checked) }
                    },
                )
                PreferenceSwitchRow(
                    title = "Print completed",
                    checked = prefs.notifyPrintComplete,
                    enabled = canEdit && savingKey == null,
                    saving = savingKey == "notify_print_complete",
                    onCheckedChange = { checked ->
                        onUpdate("notify_print_complete") { it.copy(notifyPrintComplete = checked) }
                    },
                )
                PreferenceSwitchRow(
                    title = "Print failed",
                    checked = prefs.notifyPrintFailed,
                    enabled = canEdit && savingKey == null,
                    saving = savingKey == "notify_print_failed",
                    onCheckedChange = { checked ->
                        onUpdate("notify_print_failed") { it.copy(notifyPrintFailed = checked) }
                    },
                )
                PreferenceSwitchRow(
                    title = "Print stopped",
                    checked = prefs.notifyPrintStopped,
                    enabled = canEdit && savingKey == null,
                    saving = savingKey == "notify_print_stopped",
                    onCheckedChange = { checked ->
                        onUpdate("notify_print_stopped") { it.copy(notifyPrintStopped = checked) }
                    },
                )
            }
        }
    }
}

@Composable
private fun PreferenceSwitchRow(
    title: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    saving: Boolean = false,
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
                color = if (enabled || saving) {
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
        if (saving) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
        } else {
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
            )
        }
    }
}

@Composable
private fun AppRelayInfoCard(
    onOpenAppSettings: (() -> Unit)?,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(20.dp),
                )
                Text(
                    text = "These entries were registered via Printbuddy's Expo push relay (printbuddy_app / exp.host). This app delivers alerts directly via its local background monitor with no cloud relay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            if (onOpenAppSettings != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = onOpenAppSettings,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "App alerts")
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationProviderCard(
    provider: NotificationProvider,
    printersById: Map<Int, Printer>,
    canUpdate: Boolean,
    canDelete: Boolean,
    isBusy: Boolean,
    isTesting: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onTest: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val eventCount = provider.enabledEventCount()
    val scopedIds = provider.effectivePrinterIds()
    val scopeLabel = when {
        scopedIds.isEmpty() -> "All printers"
        else -> {
            val names = scopedIds.mapNotNull { printersById[it]?.name }
            when {
                names.isEmpty() -> if (scopedIds.size == 1) "1 printer" else "${scopedIds.size} printers"
                names.size <= 2 && names.size == scopedIds.size -> names.joinToString(", ")
                else -> "${names.take(2).joinToString(", ")} +${scopedIds.size - names.take(2).size}"
            }
        }
    }
    val summary = "${if (eventCount == 1) "1 event enabled" else "$eventCount events enabled"} · $scopeLabel"

    val lastError = provider.lastError
    val lastSuccessMs = DateTimeUtils.parseUtcEpochMillis(provider.lastSuccess)
    val lastErrorAtMs = DateTimeUtils.parseUtcEpochMillis(provider.lastErrorAt)
    val hasActiveError = !lastError.isNullOrBlank() && (
        lastSuccessMs == null ||
            (lastErrorAtMs != null && lastErrorAtMs >= lastSuccessMs)
        )

    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = provider.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CompactTag(
                            label = NotificationProvider.displayType(provider.providerType),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        if (provider.isAppDevice) {
                            val platform = provider.config["platform"].asNonBlankString()
                                ?.lowercase(Locale.US)
                            val platformLabel = when (platform) {
                                "ios" -> "iOS"
                                "android" -> "Android"
                                else -> platform?.replaceFirstChar { it.titlecase(Locale.US) }
                            }
                            if (platformLabel != null) {
                                CompactTag(label = platformLabel)
                            }
                        }
                        if (provider.quietHoursEnabled) {
                            val start = provider.quietHoursStart ?: DEFAULT_QUIET_START
                            val end = provider.quietHoursEnd ?: DEFAULT_QUIET_END
                            CompactTag(label = "Quiet $start–$end")
                        }
                        if (provider.dailyDigestEnabled) {
                            val digestTime = provider.dailyDigestTime ?: DEFAULT_DIGEST_TIME
                            CompactTag(label = "Digest $digestTime")
                        }
                    }
                }
                Switch(
                    checked = provider.enabled,
                    enabled = canUpdate && !isBusy,
                    onCheckedChange = onToggleEnabled,
                )
            }

            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            if (hasActiveError && !lastError.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp),
                    )
                    val errText = buildString {
                        append(lastError)
                        if (lastErrorAtMs != null) {
                            append(" · ")
                            append(formatRelativeTimestamp(lastErrorAtMs))
                        }
                    }
                    Text(
                        text = errText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else if (lastSuccessMs != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        tint = StatusGreen,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Last sent ${formatRelativeTimestamp(lastSuccessMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (canUpdate || canDelete) {
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (canUpdate) {
                        TextButton(
                            enabled = !isBusy,
                            onClick = onTest,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            if (isTesting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Test", maxLines = 1)
                        }
                        TextButton(
                            enabled = !isBusy,
                            onClick = onEdit,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Edit", maxLines = 1)
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (canDelete) {
                        TextButton(
                            enabled = !isBusy,
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (provider.isAppDevice) "Unregister" else "Delete",
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LogsTabContent(
    isLoading: Boolean,
    isRefreshing: Boolean,
    loadError: String?,
    forbidden: Boolean,
    unavailable: Boolean,
    logs: List<NotificationLogEntry>,
    canDeleteLogs: Boolean,
    isClearing: Boolean,
    onRefresh: () -> Unit,
    onRequestClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        isLoading -> LoadingState(
            message = stringResource(R.string.loading),
            modifier = modifier,
        )
        loadError != null -> ErrorState(
            message = loadError,
            onRetry = onRefresh,
            modifier = modifier,
        )
        forbidden || unavailable -> EmptyState(
            icon = Icons.Rounded.History,
            title = "Notification logs unavailable",
            subtitle = if (unavailable) {
                "This Printbuddy server does not expose notification logs."
            } else {
                "Your account does not have permission to view notification logs."
            },
            modifier = modifier,
        )
        else -> {
            Column(modifier = modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val countLabel = when (logs.size) {
                        0 -> "No recent deliveries"
                        1 -> "1 recent delivery"
                        else -> "${logs.size} recent deliveries"
                    }
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (canDeleteLogs) {
                        TextButton(
                            enabled = !isClearing && !isRefreshing,
                            onClick = onRequestClear,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.error,
                            ),
                        ) {
                            if (isClearing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Clear logs", maxLines = 1)
                        }
                    }
                }

                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize(),
                ) {
                    if (logs.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center,
                        ) {
                            EmptyState(
                                icon = Icons.Rounded.History,
                                title = "No notification logs",
                                subtitle = "Recent server notification deliveries will appear here.",
                                modifier = Modifier.padding(top = 48.dp, bottom = 48.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .navigationBarsPadding(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 4.dp,
                                bottom = 20.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(logs, key = { it.id }) { entry ->
                                NotificationLogCard(entry = entry)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationLogCard(entry: NotificationLogEntry) {
    var expanded by remember(entry.id) { mutableStateOf(false) }
    val timestampMs = DateTimeUtils.parseUtcEpochMillis(entry.createdAt)
    val eventLabel = formatEventTypeLabel(entry.eventType)
    val providerLabel = buildString {
        append(entry.providerName ?: "Provider #${entry.providerId}")
        entry.providerType?.let {
            append(" · ")
            append(NotificationProvider.displayType(it))
        }
    }

    OutlinedCard(
        onClick = { expanded = !expanded },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = entry.title.ifBlank { eventLabel.ifBlank { "Notification" } },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (expanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    label = if (entry.success) "Sent" else "Failed",
                    color = if (entry.success) StatusGreen else MaterialTheme.colorScheme.error,
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CompactTag(
                    label = providerLabel,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                if (eventLabel.isNotBlank()) {
                    CompactTag(label = eventLabel)
                }
                entry.printerName?.let { printerName ->
                    CompactTag(label = printerName)
                }
            }

            if (entry.message.isNotBlank()) {
                Text(
                    text = entry.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val errorMessage = entry.errorMessage
            if (!entry.success && !errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (timestampMs != null) {
                Text(
                    text = formatRelativeTimestamp(timestampMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ClearLogsConfirmDialog(
    enabled: Boolean,
    onClearOlderThan30Days: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmDialog(
        title = "Clear old notification logs?",
        body = "Delete server notification delivery logs older than $CLEAR_LOGS_DAYS days? Newer logs will be kept.",
        confirmLabel = "Clear older than $CLEAR_LOGS_DAYS days",
        destructive = true,
        confirmEnabled = enabled,
        dismissEnabled = enabled,
        onConfirm = onClearOlderThan30Days,
        onDismiss = onDismiss,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotificationProviderEditorDialog(
    session: Session,
    existing: NotificationProvider?,
    initialPrinters: List<Printer>,
    printersAlreadyLoaded: Boolean,
    canReadPrinters: Boolean,
    onPrintersLoaded: (List<Printer>) -> Unit,
    onDismiss: () -> Unit,
    onSaved: (NotificationProvider, isEdit: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val isEditing = existing != null
    val isAppDevice = existing?.isAppDevice == true
    val editorKey = existing?.id ?: -1

    var name by remember(editorKey) { mutableStateOf(existing?.name.orEmpty()) }
    var providerType by remember(editorKey) {
        mutableStateOf(
            existing?.providerType ?: NotificationProvider.PROVIDER_TYPES.first().first,
        )
    }
    var typeMenuExpanded by remember(editorKey) { mutableStateOf(false) }
    var enabled by remember(editorKey) { mutableStateOf(existing?.enabled ?: true) }
    var attachPhoto by remember(editorKey) { mutableStateOf(existing?.attachPhoto ?: true) }

    val hasStoredSecrets = remember(editorKey) {
        val raw = existing?.config.orEmpty()
        raw.entries
            .filter { (k, v) -> isSecretConfigKey(k) && v.asStringOrNull() != null }
            .map { it.key }
            .toSet()
    }
    val initialTextValues = remember(editorKey, providerType) {
        if (existing == null || isAppDevice) {
            emptyMap()
        } else {
            val out = LinkedHashMap<String, String>()
            for (spec in configFieldsFor(providerType)) {
                out[spec.key] = if (spec.isSecret) {
                    ""
                } else {
                    formatConfigValueForInput(existing.config[spec.key])
                }
            }
            out
        }
    }
    var textValues by remember(editorKey) { mutableStateOf(initialTextValues) }
    var revealedSecrets by remember(editorKey) { mutableStateOf<Set<String>>(emptySet()) }

    val initialNotifyRecipients = remember(editorKey) {
        if (existing != null && existing.providerType.equals("notify", ignoreCase = true)) {
            parseNotifyRecipients(existing.config)
        } else {
            listOf(newNotifyRecipientDraft())
        }
    }
    var notifyRecipients by remember(editorKey) { mutableStateOf(initialNotifyRecipients) }

    val initialScopedPrinterIds = remember(editorKey) {
        existing?.effectivePrinterIds()?.toSet().orEmpty()
    }
    var scopeAllPrinters by remember(editorKey) { mutableStateOf(initialScopedPrinterIds.isEmpty()) }
    var selectedPrinterIds by remember(editorKey) { mutableStateOf(initialScopedPrinterIds) }
    var availablePrinters by remember(editorKey) { mutableStateOf(initialPrinters) }
    var isLoadingPrinters by remember(editorKey) { mutableStateOf(false) }

    LaunchedEffect(editorKey, printersAlreadyLoaded, canReadPrinters) {
        if (initialPrinters.isNotEmpty()) {
            availablePrinters = initialPrinters
        } else if (!printersAlreadyLoaded && canReadPrinters) {
            isLoadingPrinters = true
            try {
                val loaded = session.printers.list()
                availablePrinters = loaded
                onPrintersLoaded(loaded)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Keep empty list; manual "All printers" remains selectable.
            } finally {
                isLoadingPrinters = false
            }
        }
    }

    val initialEventFlags = remember(editorKey) {
        val out = LinkedHashMap<String, Boolean>()
        for (field in NotificationProvider.EVENT_FIELDS) {
            out[field.key] = if (existing != null) {
                existing.eventFlags[field.key] == true
            } else {
                field.key in DEFAULT_ENABLED_EVENTS
            }
        }
        out
    }
    var eventFlags by remember(editorKey) { mutableStateOf<Map<String, Boolean>>(initialEventFlags) }
    var expandedGroups by remember(editorKey) { mutableStateOf(setOf("Prints")) }

    var quietHoursEnabled by remember(editorKey) {
        mutableStateOf(existing?.quietHoursEnabled == true)
    }
    var quietHoursStart by remember(editorKey) {
        mutableStateOf(existing?.quietHoursStart ?: DEFAULT_QUIET_START)
    }
    var quietHoursEnd by remember(editorKey) {
        mutableStateOf(existing?.quietHoursEnd ?: DEFAULT_QUIET_END)
    }

    var dailyDigestEnabled by remember(editorKey) {
        mutableStateOf(existing?.dailyDigestEnabled == true)
    }
    var dailyDigestTime by remember(editorKey) {
        mutableStateOf(existing?.dailyDigestTime ?: DEFAULT_DIGEST_TIME)
    }

    var isSaving by remember(editorKey) { mutableStateOf(false) }
    var errorMessage by remember(editorKey) { mutableStateOf<String?>(null) }

    val groupedEvents = remember { NotificationProvider.EVENT_FIELDS.groupBy { it.group } }
    val allConfigFields = remember(providerType) { configFieldsFor(providerType) }
    val visibleConfigFields = allConfigFields.filter { it.showIf(textValues) }

    fun showError(message: String) {
        errorMessage = message
        scope.launch { scrollState.animateScrollTo(0) }
    }

    fun submit() {
        if (isSaving) return
        val trimmedName = name.trim()
        if (trimmedName.isEmpty()) {
            showError("Enter a name for this notification provider.")
            return
        }
        if (trimmedName.length > 100) {
            showError("Name must be 100 characters or fewer.")
            return
        }
        if (!scopeAllPrinters && selectedPrinterIds.isEmpty()) {
            showError("Select at least one printer or choose All printers.")
            return
        }

        val normalizedQuietStart = if (quietHoursEnabled) {
            val parsed = parseHourMinute(quietHoursStart)
            if (parsed == null) {
                showError("Quiet hours start must be in HH:MM format (e.g. 22:00).")
                return
            }
            formatHourMinute(parsed.first, parsed.second)
        } else {
            null
        }
        val normalizedQuietEnd = if (quietHoursEnabled) {
            val parsed = parseHourMinute(quietHoursEnd)
            if (parsed == null) {
                showError("Quiet hours end must be in HH:MM format (e.g. 07:00).")
                return
            }
            formatHourMinute(parsed.first, parsed.second)
        } else {
            null
        }
        val normalizedDigestTime = if (dailyDigestEnabled) {
            val parsed = parseHourMinute(dailyDigestTime)
            if (parsed == null) {
                showError("Daily digest time must be in HH:MM format (e.g. 08:00).")
                return
            }
            formatHourMinute(parsed.first, parsed.second)
        } else {
            null
        }

        val configPayload: JSONObject? = if (isAppDevice) {
            null
        } else {
            val normalizedType = providerType.lowercase(Locale.US)
            for (spec in visibleConfigFields) {
                val rawVal = textValues[spec.key].orEmpty()
                val trimmed = rawVal.trim()
                val hasStored = isEditing && spec.key in hasStoredSecrets
                if (spec.isSecret && trimmed == SECRET_PLACEHOLDER) {
                    showError(
                        if (hasStored) {
                            "Enter a new ${spec.label} instead of the masked placeholder, or leave blank to keep existing."
                        } else {
                            "Enter a valid ${spec.label}."
                        },
                    )
                    return
                }
                if (spec.required && trimmed.isEmpty() && !(spec.isSecret && hasStored)) {
                    showError("${spec.label} is required.")
                    return
                }
                if (trimmed.isNotEmpty()) {
                    when {
                        normalizedType == "telegram" && spec.key == "message_thread_id" &&
                            !trimmed.all { it.isDigit() } -> {
                            showError("Topic / thread ID must be a whole number.")
                            return
                        }
                        normalizedType == "email" && spec.key == "smtp_port" -> {
                            val port = trimmed.toIntOrNull()
                            if (port == null || port !in 1..65535) {
                                showError("SMTP port must be between 1 and 65535.")
                                return
                            }
                        }
                        normalizedType == "pushover" && spec.key == "priority" -> {
                            val priority = trimmed.toIntOrNull()
                            if (priority == null || priority !in -2..2) {
                                showError("Pushover priority must be between -2 and 2.")
                                return
                            }
                        }
                        normalizedType == "pushover" && (spec.key == "retry" || spec.key == "expire") -> {
                            val pushoverError = validatePushoverEmergencyField(spec.key, trimmed)
                            if (pushoverError != null) {
                                showError(pushoverError)
                                return
                            }
                        }
                        normalizedType == "homeassistant" && spec.key == "data" -> {
                            if (!trimmed.startsWith("{") || !trimmed.endsWith("}") ||
                                parseJsonObjectOrNull(trimmed) == null
                            ) {
                                showError("Service data must be a valid JSON object.")
                                return
                            }
                        }
                    }
                }
            }

            val recipientsChanged = normalizedType == "notify" &&
                (!isEditing || notifyRecipients != initialNotifyRecipients)
            if (recipientsChanged) {
                if (notifyRecipients.isEmpty()) {
                    showError("Add at least one Notify recipient.")
                    return
                }
                for ((idx, recipient) in notifyRecipients.withIndex()) {
                    val label = recipient.name.trim().ifEmpty { "Recipient ${idx + 1}" }
                    val devId = recipient.deviceId.trim()
                    val token = recipient.tokenInput.trim()
                    if (devId.isEmpty()) {
                        showError("$label requires a Device ID.")
                        return
                    }
                    if (token == SECRET_PLACEHOLDER ||
                        token.equals(REDACTED_PLACEHOLDER, ignoreCase = true)
                    ) {
                        showError("Enter a new Device Token for $label instead of the masked placeholder.")
                        return
                    }
                    val canReuseToken = isEditing &&
                        recipient.hasStoredToken &&
                        devId == recipient.initialDeviceId.trim()
                    if (token.isEmpty() && !canReuseToken) {
                        showError("$label requires a Device Token.")
                        return
                    }
                }
            }

            if (existing == null) {
                val created = LinkedHashMap<String, Any?>()
                for (spec in visibleConfigFields) {
                    val trimmed = textValues[spec.key]?.trim().orEmpty()
                    if (trimmed.isNotEmpty()) {
                        created[spec.key] = trimmed
                    }
                }
                if (normalizedType == "notify") {
                    created["recipients"] = serializeNotifyRecipients(notifyRecipients)
                }
                created.toJsonObject()
            } else {
                val hiddenPushoverKeys = if (normalizedType == "pushover" &&
                    textValues["priority"]?.trim()?.toIntOrNull() != 2
                ) {
                    setOf("retry", "expire")
                } else {
                    emptySet()
                }
                val scalarChanged = allConfigFields.any { spec ->
                    if (spec.key in hiddenPushoverKeys) return@any false
                    val current = textValues[spec.key].orEmpty()
                    if (spec.isSecret) {
                        val trimmed = current.trim()
                        trimmed.isNotEmpty() && trimmed != SECRET_PLACEHOLDER
                    } else {
                        current != initialTextValues[spec.key].orEmpty()
                    }
                }
                if (!scalarChanged && !recipientsChanged) {
                    null
                } else {
                    // Merge into existing config so untouched server-side keys
                    // and masked secret placeholders required by the server's
                    // merge_config are never overwritten with blanks.
                    val merged = LinkedHashMap<String, Any?>(existing.config)
                    for (spec in allConfigFields) {
                        if (spec.key in hiddenPushoverKeys) continue
                        val current = textValues[spec.key].orEmpty()
                        val initial = initialTextValues[spec.key].orEmpty()
                        if (spec.isSecret) {
                            val trimmed = current.trim()
                            if (trimmed.isNotEmpty() && trimmed != SECRET_PLACEHOLDER) {
                                merged[spec.key] = trimmed
                            }
                        } else if (current != initial) {
                            val trimmed = current.trim()
                            if (trimmed.isEmpty()) {
                                merged.remove(spec.key)
                            } else {
                                merged[spec.key] = trimmed
                            }
                        }
                    }
                    if (recipientsChanged) {
                        // Printbuddy's secret_fields.merge_config preserves the stored
                        // legacy top-level device_token when an entry has id="legacy"
                        // and device_token=SECRET_PLACEHOLDER ("********").
                        merged.remove("device_id")
                        merged.remove("device_token")
                        merged["recipients"] = serializeNotifyRecipients(notifyRecipients)
                    }
                    merged.toJsonObject()
                }
            }
        }

        val finalPrinterIds = if (scopeAllPrinters) {
            emptyList()
        } else {
            selectedPrinterIds.sorted()
        }

        val body = JSONObject().apply {
            put("name", trimmedName)
            put("enabled", enabled)
            if (!isEditing) {
                put("provider_type", providerType)
            }
            if (!isAppDevice) {
                put("attach_photo", attachPhoto)
            }
            if (configPayload != null) {
                put("config", configPayload)
            }
            put("quiet_hours_enabled", quietHoursEnabled)
            put("quiet_hours_start", normalizedQuietStart ?: JSONObject.NULL)
            put("quiet_hours_end", normalizedQuietEnd ?: JSONObject.NULL)
            put("daily_digest_enabled", dailyDigestEnabled)
            put("daily_digest_time", normalizedDigestTime ?: JSONObject.NULL)
            put("printer_id", JSONObject.NULL)
            put("printer_ids", finalPrinterIds.toJsonIntArray())

            for (field in NotificationProvider.EVENT_FIELDS) {
                val value = eventFlags[field.key] == true
                if (!isEditing || value != (initialEventFlags[field.key] == true)) {
                    put(field.key, value)
                }
            }
        }

        errorMessage = null
        isSaving = true
        scope.launch {
            try {
                val saved = if (existing != null) {
                    session.integrations.updateNotificationProvider(existing.id, body)
                } else {
                    session.integrations.createNotificationProvider(body)
                }
                onSaved(saved, isEditing)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                showError(formatApiError(e))
            } finally {
                isSaving = false
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isSaving,
            dismissOnClickOutside = false,
        ),
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when {
                                isAppDevice -> "Edit app device"
                                isEditing -> "Edit provider"
                                else -> "Add provider"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(enabled = !isSaving, onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close),
                            )
                        }
                    },
                    actions = {
                        TextButton(enabled = !isSaving, onClick = ::submit) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(text = stringResource(R.string.action_save))
                        }
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val err = errorMessage
                if (err != null) {
                    BannerCard(
                        icon = Icons.Rounded.ErrorOutline,
                        title = "Could not save provider",
                        body = err,
                        isError = true,
                    )
                }

                // General
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "General")
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(text = "Name") },
                        placeholder = { Text(text = "My alerts") },
                        singleLine = true,
                        enabled = !isSaving,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    ExposedDropdownMenuBox(
                        expanded = typeMenuExpanded && !isEditing,
                        onExpandedChange = { if (!isEditing && !isSaving) typeMenuExpanded = it },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = NotificationProvider.displayType(providerType),
                            onValueChange = {},
                            readOnly = true,
                            enabled = !isEditing && !isSaving,
                            label = { Text(text = "Provider type") },
                            trailingIcon = {
                                if (!isEditing) {
                                    ExposedDropdownMenuDefaults.TrailingIcon(
                                        expanded = typeMenuExpanded,
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(
                                    type = ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                                    enabled = !isEditing && !isSaving,
                                ),
                        )
                        ExposedDropdownMenu(
                            expanded = typeMenuExpanded && !isEditing,
                            onDismissRequest = { typeMenuExpanded = false },
                        ) {
                            NotificationProvider.PROVIDER_TYPES.forEach { (typeKey, label) ->
                                DropdownMenuItem(
                                    text = { Text(text = label) },
                                    onClick = {
                                        if (providerType != typeKey) {
                                            providerType = typeKey
                                            textValues = emptyMap()
                                            revealedSecrets = emptySet()
                                            notifyRecipients = listOf(newNotifyRecipientDraft())
                                            errorMessage = null
                                        }
                                        typeMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }

                    PreferenceSwitchRow(
                        title = "Enabled",
                        checked = enabled,
                        enabled = !isSaving,
                        onCheckedChange = { enabled = it },
                    )
                    if (!isAppDevice) {
                        PreferenceSwitchRow(
                            title = "Attach camera photo",
                            subtitle = "Include a snapshot when supported by the provider",
                            checked = attachPhoto,
                            enabled = !isSaving,
                            onCheckedChange = { attachPhoto = it },
                        )
                    }
                }

                // Provider-specific configuration (hidden for printbuddy_app)
                if (!isAppDevice) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        SectionHeader(title = "Configuration")
                        if (providerType.equals("homeassistant", ignoreCase = true)) {
                            Text(
                                text = "Uses the Home Assistant URL and token configured on your Printbuddy server. Leave service blank to send persistent notifications.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (providerType.equals("notify", ignoreCase = true)) {
                            NotifyRecipientsEditor(
                                recipients = notifyRecipients,
                                isEditing = isEditing,
                                enabled = !isSaving,
                                revealedSecrets = revealedSecrets,
                                onToggleReveal = { key ->
                                    revealedSecrets = if (key in revealedSecrets) {
                                        revealedSecrets - key
                                    } else {
                                        revealedSecrets + key
                                    }
                                },
                                onChange = { notifyRecipients = it },
                            )
                        }
                        val isPushoverEmergency = providerType.equals("pushover", ignoreCase = true) &&
                            textValues["priority"]?.trim()?.toIntOrNull() == 2
                        visibleConfigFields.forEach { spec ->
                            val fieldError = if (isPushoverEmergency) {
                                validatePushoverEmergencyField(spec.key, textValues[spec.key].orEmpty())
                            } else {
                                null
                            }
                            ProviderConfigFieldInput(
                                spec = spec,
                                value = textValues[spec.key].orEmpty(),
                                isEditing = isEditing,
                                hasStoredSecret = isEditing && spec.key in hasStoredSecrets,
                                isRevealed = spec.key in revealedSecrets,
                                enabled = !isSaving,
                                errorText = fieldError,
                                onValueChange = { next ->
                                    textValues = textValues + (spec.key to next)
                                },
                                onToggleReveal = {
                                    revealedSecrets = if (spec.key in revealedSecrets) {
                                        revealedSecrets - spec.key
                                    } else {
                                        revealedSecrets + spec.key
                                    }
                                },
                            )
                        }
                    }
                }

                // Printer scope
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(title = "Printers")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = scopeAllPrinters,
                            enabled = !isSaving,
                            onClick = { scopeAllPrinters = true },
                            label = { Text(text = "All printers") },
                            leadingIcon = if (scopeAllPrinters) {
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
                        FilterChip(
                            selected = !scopeAllPrinters,
                            enabled = !isSaving,
                            onClick = { scopeAllPrinters = false },
                            label = { Text(text = "Selected printers") },
                            leadingIcon = if (!scopeAllPrinters) {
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
                    if (!scopeAllPrinters) {
                        val knownIds = availablePrinters.map { it.id }.toSet()
                        val unknownSelectedIds = selectedPrinterIds.filterNot { it in knownIds }.sorted()
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                when {
                                    isLoadingPrinters -> Row(
                                        modifier = Modifier.padding(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Text(
                                            text = "Loading printers…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    availablePrinters.isEmpty() && unknownSelectedIds.isEmpty() -> Text(
                                        text = "No printers available.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(8.dp),
                                    )
                                    else -> {
                                        availablePrinters.forEach { printer ->
                                            val checked = printer.id in selectedPrinterIds
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(enabled = !isSaving) {
                                                        selectedPrinterIds = if (checked) {
                                                            selectedPrinterIds - printer.id
                                                        } else {
                                                            selectedPrinterIds + printer.id
                                                        }
                                                    }
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    enabled = !isSaving,
                                                    onCheckedChange = { isChecked ->
                                                        selectedPrinterIds = if (isChecked) {
                                                            selectedPrinterIds + printer.id
                                                        } else {
                                                            selectedPrinterIds - printer.id
                                                        }
                                                    },
                                                )
                                                Text(
                                                    text = printer.name,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        unknownSelectedIds.forEach { id ->
                                            val checked = id in selectedPrinterIds
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable(enabled = !isSaving) {
                                                        selectedPrinterIds = selectedPrinterIds - id
                                                    }
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    enabled = !isSaving,
                                                    onCheckedChange = { isChecked ->
                                                        selectedPrinterIds = if (isChecked) {
                                                            selectedPrinterIds + id
                                                        } else {
                                                            selectedPrinterIds - id
                                                        }
                                                    },
                                                )
                                                Text(
                                                    text = "Printer #$id",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Event triggers
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val totalEnabled = eventFlags.values.count { it }
                    SectionHeader(
                        title = "Events ($totalEnabled/${NotificationProvider.EVENT_FIELDS.size})",
                    )
                    groupedEvents.forEach { (groupName, fields) ->
                        val isExpanded = groupName in expandedGroups
                        val groupEnabled = fields.count { eventFlags[it.key] == true }
                        EventGroupCard(
                            groupName = groupName,
                            fields = fields,
                            eventFlags = eventFlags,
                            enabledCount = groupEnabled,
                            expanded = isExpanded,
                            controlsEnabled = !isSaving,
                            onToggleExpand = {
                                expandedGroups = if (isExpanded) {
                                    expandedGroups - groupName
                                } else {
                                    expandedGroups + groupName
                                }
                            },
                            onSetAll = { target ->
                                val updated = LinkedHashMap(eventFlags)
                                fields.forEach { updated[it.key] = target }
                                eventFlags = updated
                            },
                            onToggleField = { key, checked ->
                                eventFlags = eventFlags + (key to checked)
                            },
                        )
                    }
                }

                // Quiet hours & daily digest
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = "Schedule")
                    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PreferenceSwitchRow(
                                title = "Quiet hours",
                                subtitle = "Pause notifications during a daily window (server time)",
                                checked = quietHoursEnabled,
                                enabled = !isSaving,
                                onCheckedChange = { quietHoursEnabled = it },
                            )
                            if (quietHoursEnabled) {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    TimeInputField(
                                        label = "Start",
                                        value = quietHoursStart,
                                        placeholder = DEFAULT_QUIET_START,
                                        enabled = !isSaving,
                                        context = context,
                                        is24Hour = is24Hour,
                                        onValueChange = { quietHoursStart = it },
                                        modifier = Modifier.weight(1f),
                                    )
                                    TimeInputField(
                                        label = "End",
                                        value = quietHoursEnd,
                                        placeholder = DEFAULT_QUIET_END,
                                        enabled = !isSaving,
                                        context = context,
                                        is24Hour = is24Hour,
                                        onValueChange = { quietHoursEnd = it },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }

                            HorizontalDivider()

                            PreferenceSwitchRow(
                                title = "Daily digest",
                                subtitle = "Batch notifications into one daily summary",
                                checked = dailyDigestEnabled,
                                enabled = !isSaving,
                                onCheckedChange = { dailyDigestEnabled = it },
                            )
                            if (dailyDigestEnabled) {
                                TimeInputField(
                                    label = "Digest time",
                                    value = dailyDigestTime,
                                    placeholder = DEFAULT_DIGEST_TIME,
                                    enabled = !isSaving,
                                    context = context,
                                    is24Hour = is24Hour,
                                    onValueChange = { dailyDigestTime = it },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun EventGroupCard(
    groupName: String,
    fields: List<NotificationEventField>,
    eventFlags: Map<String, Boolean>,
    enabledCount: Int,
    expanded: Boolean,
    controlsEnabled: Boolean,
    onToggleExpand: () -> Unit,
    onSetAll: (Boolean) -> Unit,
    onToggleField: (String, Boolean) -> Unit,
) {
    val allEnabled = enabledCount == fields.size
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = groupName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                CompactTag(label = "$enabledCount/${fields.size}")
                TextButton(
                    enabled = controlsEnabled,
                    onClick = { onSetAll(!allEnabled) },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (allEnabled) "None" else "All",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse $groupName" else "Expand $groupName",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    HorizontalDivider(modifier = Modifier.padding(bottom = 4.dp))
                    fields.forEach { field ->
                        PreferenceSwitchRow(
                            title = field.label,
                            checked = eventFlags[field.key] == true,
                            enabled = controlsEnabled,
                            onCheckedChange = { onToggleField(field.key, it) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProviderConfigFieldInput(
    spec: ProviderConfigFieldSpec,
    value: String,
    isEditing: Boolean,
    hasStoredSecret: Boolean,
    isRevealed: Boolean,
    enabled: Boolean,
    errorText: String? = null,
    onValueChange: (String) -> Unit,
    onToggleReveal: () -> Unit,
) {
    val labelText = if (spec.required && !(spec.isSecret && hasStoredSecret)) {
        "${spec.label} *"
    } else {
        spec.label
    }

    if (spec.kind == ConfigFieldKind.SELECT) {
        var expanded by remember(spec.key) { mutableStateOf(false) }
        val selectedOption = (
            if (value.isNotEmpty()) {
                spec.options.firstOrNull { it.first.equals(value, ignoreCase = true) }
            } else {
                spec.options.firstOrNull { it.first.isEmpty() }
            }
            ) ?: spec.options.firstOrNull()
        ExposedDropdownMenuBox(
            expanded = expanded && enabled,
            onExpandedChange = { if (enabled) expanded = it },
            modifier = Modifier.fillMaxWidth(),
        ) {
            OutlinedTextField(
                value = selectedOption?.second ?: value,
                onValueChange = {},
                readOnly = true,
                enabled = enabled,
                label = { Text(text = labelText) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(
                        type = ExposedDropdownMenuAnchorType.PrimaryNotEditable,
                        enabled = enabled,
                    ),
            )
            ExposedDropdownMenu(
                expanded = expanded && enabled,
                onDismissRequest = { expanded = false },
            ) {
                spec.options.forEach { (optValue, optLabel) ->
                    DropdownMenuItem(
                        text = { Text(text = optLabel) },
                        onClick = {
                            onValueChange(optValue)
                            expanded = false
                        },
                    )
                }
            }
        }
        return
    }

    val placeholderText = if (spec.isSecret && isEditing && hasStoredSecret) {
        KEEP_EXISTING_HINT
    } else {
        spec.placeholder
    }
    val supporting = when {
        !errorText.isNullOrBlank() -> errorText
        spec.isSecret && isEditing && hasStoredSecret && value.isEmpty() -> KEEP_EXISTING_HINT
        else -> spec.helperText
    }
    val isMultiline = spec.kind == ConfigFieldKind.MULTILINE_JSON
    val keyboardType = when {
        spec.isSecret -> KeyboardType.Password
        spec.kind == ConfigFieldKind.URI -> KeyboardType.Uri
        spec.kind == ConfigFieldKind.EMAIL -> KeyboardType.Email
        spec.kind == ConfigFieldKind.PHONE -> KeyboardType.Phone
        spec.kind == ConfigFieldKind.NUMBER -> KeyboardType.Number
        spec.kind == ConfigFieldKind.SIGNED_NUMBER -> KeyboardType.Ascii
        else -> KeyboardType.Text
    }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = labelText) },
        placeholder = if (placeholderText.isNotEmpty()) {
            { Text(text = placeholderText) }
        } else {
            null
        },
        isError = !errorText.isNullOrBlank(),
        supportingText = if (!supporting.isNullOrBlank()) {
            { Text(text = supporting) }
        } else {
            null
        },
        singleLine = !isMultiline,
        minLines = if (isMultiline) 3 else 1,
        maxLines = if (isMultiline) 6 else 1,
        enabled = enabled,
        textStyle = if (isMultiline) {
            MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)
        } else {
            MaterialTheme.typography.bodyMedium
        },
        visualTransformation = if (spec.isSecret && !isRevealed) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        trailingIcon = if (spec.isSecret) {
            {
                IconButton(onClick = onToggleReveal) {
                    Icon(
                        imageVector = if (isRevealed) {
                            Icons.Rounded.VisibilityOff
                        } else {
                            Icons.Rounded.Visibility
                        },
                        contentDescription = if (isRevealed) {
                            "Hide ${spec.label}"
                        } else {
                            "Show ${spec.label}"
                        },
                    )
                }
            }
        } else {
            null
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = if (isMultiline) ImeAction.Default else ImeAction.Next,
            autoCorrectEnabled = false,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun NotifyRecipientsEditor(
    recipients: List<NotifyRecipientDraft>,
    isEditing: Boolean,
    enabled: Boolean,
    revealedSecrets: Set<String>,
    onToggleReveal: (String) -> Unit,
    onChange: (List<NotifyRecipientDraft>) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Notify recipients",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
        )
        recipients.forEachIndexed { index, recipient ->
            val revealKey = "notify_token_${recipient.id}"
            val isRevealed = revealKey in revealedSecrets
            val keepExisting = isEditing &&
                recipient.hasStoredToken &&
                recipient.deviceId.trim() == recipient.initialDeviceId.trim()

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Device ${index + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (recipients.size > 1) {
                            TextButton(
                                enabled = enabled,
                                onClick = { onChange(recipients.filterNot { it.id == recipient.id }) },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error,
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(text = "Remove")
                            }
                        }
                    }
                    OutlinedTextField(
                        value = recipient.name,
                        onValueChange = { next ->
                            onChange(recipients.map { if (it.id == recipient.id) it.copy(name = next) else it })
                        },
                        label = { Text(text = "Label (optional)") },
                        placeholder = { Text(text = "Device ${index + 1}") },
                        singleLine = true,
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = recipient.deviceId,
                        onValueChange = { next ->
                            onChange(recipients.map { if (it.id == recipient.id) it.copy(deviceId = next) else it })
                        },
                        label = { Text(text = "Device ID *") },
                        singleLine = true,
                        enabled = enabled,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = recipient.tokenInput,
                        onValueChange = { next ->
                            onChange(recipients.map { if (it.id == recipient.id) it.copy(tokenInput = next) else it })
                        },
                        label = { Text(text = if (keepExisting) "Device token" else "Device token *") },
                        placeholder = {
                            Text(text = if (keepExisting) KEEP_EXISTING_HINT else "Enter device token")
                        },
                        supportingText = if (keepExisting && recipient.tokenInput.isEmpty()) {
                            { Text(text = KEEP_EXISTING_HINT) }
                        } else {
                            null
                        },
                        singleLine = true,
                        enabled = enabled,
                        visualTransformation = if (isRevealed) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(onClick = { onToggleReveal(revealKey) }) {
                                Icon(
                                    imageVector = if (isRevealed) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (isRevealed) {
                                        "Hide device token"
                                    } else {
                                        "Show device token"
                                    },
                                )
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrectEnabled = false,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PreferenceSwitchRow(
                        title = "Recipient enabled",
                        checked = recipient.enabled,
                        enabled = enabled,
                        onCheckedChange = { next ->
                            onChange(recipients.map { if (it.id == recipient.id) it.copy(enabled = next) else it })
                        },
                    )
                }
            }
        }
        OutlinedButton(
            enabled = enabled,
            onClick = { onChange(recipients + newNotifyRecipientDraft()) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
            Text(text = "Add recipient")
        }
    }
}

@Composable
private fun TimeInputField(
    label: String,
    value: String,
    placeholder: String,
    enabled: Boolean,
    context: Context,
    is24Hour: Boolean,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(5)) },
        label = { Text(text = label) },
        placeholder = { Text(text = placeholder) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Ascii,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Next,
        ),
        trailingIcon = {
            IconButton(
                enabled = enabled,
                onClick = {
                    val (hour, minute) = parseHourMinute(value)
                        ?: parseHourMinute(placeholder)
                        ?: (0 to 0)
                    TimePickerDialog(
                        context,
                        { _, pickedHour, pickedMinute ->
                            onValueChange(formatHourMinute(pickedHour, pickedMinute))
                        },
                        hour,
                        minute,
                        is24Hour,
                    ).show()
                },
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = "Pick $label time",
                )
            }
        },
        modifier = modifier,
    )
}

private fun NotificationProvider.effectivePrinterIds(): List<Int> =
    if (printerIds.isNotEmpty()) printerIds else listOfNotNull(printerId)

private fun isSecretConfigKey(key: String): Boolean {
    val lower = key.lowercase(Locale.US)
    if (lower == "auth_enabled") return false
    return lower == "apikey" ||
        lower == "api_key" ||
        lower == "password" ||
        lower == "webhook_url" ||
        lower == "user_key" ||
        lower == "device_key" ||
        lower == "access_token" ||
        lower == "bot_token" ||
        lower == "auth_token" ||
        lower == "app_token" ||
        lower == "device_token" ||
        lower == "auth_header" ||
        lower == "push_token" ||
        lower.contains("token") ||
        lower.contains("secret") ||
        lower.contains("password") ||
        lower.contains("auth")
}

private fun configFieldsFor(providerType: String): List<ProviderConfigFieldSpec> =
    when (providerType.lowercase(Locale.US)) {
        "ntfy" -> listOf(
            ProviderConfigFieldSpec(
                key = "server",
                label = "Server URL",
                kind = ConfigFieldKind.URI,
                placeholder = "https://ntfy.sh",
            ),
            ProviderConfigFieldSpec(
                key = "topic",
                label = "Topic",
                required = true,
                placeholder = "my-printbuddy",
            ),
            ProviderConfigFieldSpec(
                key = "auth_token",
                label = "Auth token",
                isSecret = true,
                placeholder = "Optional authentication token",
            ),
        )
        "pushover" -> listOf(
            ProviderConfigFieldSpec(
                key = "user_key",
                label = "User key",
                required = true,
                isSecret = true,
                placeholder = "Pushover user key",
            ),
            ProviderConfigFieldSpec(
                key = "app_token",
                label = "App token",
                required = true,
                isSecret = true,
                placeholder = "Pushover application token",
            ),
            ProviderConfigFieldSpec(
                key = "priority",
                label = "Priority",
                kind = ConfigFieldKind.SIGNED_NUMBER,
                placeholder = "0 (-2 to 2)",
            ),
            ProviderConfigFieldSpec(
                key = "retry",
                label = "Retry interval (seconds)",
                kind = ConfigFieldKind.NUMBER,
                placeholder = "60",
                helperText = "Optional; defaults to 60 s (min 30 s).",
                showIf = { it["priority"]?.trim()?.toIntOrNull() == 2 },
            ),
            ProviderConfigFieldSpec(
                key = "expire",
                label = "Expire after (seconds)",
                kind = ConfigFieldKind.NUMBER,
                placeholder = "3600",
                helperText = "Optional; defaults to 3600 s (1–10800 s).",
                showIf = { it["priority"]?.trim()?.toIntOrNull() == 2 },
            ),
        )
        "discord" -> listOf(
            ProviderConfigFieldSpec(
                key = "webhook_url",
                label = "Webhook URL",
                kind = ConfigFieldKind.URI,
                required = true,
                isSecret = true,
                placeholder = "https://discord.com/api/webhooks/...",
            ),
        )
        "telegram" -> listOf(
            ProviderConfigFieldSpec(
                key = "bot_token",
                label = "Bot token",
                required = true,
                isSecret = true,
                placeholder = "Token from @BotFather",
            ),
            ProviderConfigFieldSpec(
                key = "chat_id",
                label = "Chat ID",
                required = true,
                placeholder = "Chat or group ID",
            ),
            ProviderConfigFieldSpec(
                key = "message_thread_id",
                label = "Topic / thread ID",
                kind = ConfigFieldKind.NUMBER,
                placeholder = "Optional forum topic ID",
            ),
        )
        "homeassistant" -> listOf(
            ProviderConfigFieldSpec(
                key = "service",
                label = "Home Assistant service",
                placeholder = "notify.mobile_app_myphone",
            ),
            ProviderConfigFieldSpec(
                key = "data",
                label = "Service data (JSON)",
                kind = ConfigFieldKind.MULTILINE_JSON,
                placeholder = "{\"priority\": \"high\"}",
                helperText = "Optional JSON object forwarded to the notify service.",
            ),
        )
        "gotify" -> listOf(
            ProviderConfigFieldSpec(
                key = "server",
                label = "Server URL",
                kind = ConfigFieldKind.URI,
                required = true,
                placeholder = "https://gotify.example.com",
            ),
            ProviderConfigFieldSpec(
                key = "app_token",
                label = "App token",
                required = true,
                isSecret = true,
                placeholder = "Gotify application token",
            ),
        )
        "bark" -> listOf(
            ProviderConfigFieldSpec(
                key = "device_key",
                label = "Device key",
                required = true,
                isSecret = true,
                placeholder = "Bark device key",
            ),
            ProviderConfigFieldSpec(
                key = "server",
                label = "Server URL",
                kind = ConfigFieldKind.URI,
                placeholder = "https://api.day.app",
            ),
            ProviderConfigFieldSpec(
                key = "group",
                label = "Group",
                placeholder = "Printbuddy",
            ),
            ProviderConfigFieldSpec(
                key = "sound",
                label = "Sound",
                placeholder = "minuet",
            ),
            ProviderConfigFieldSpec(
                key = "level",
                label = "Interruption level",
                kind = ConfigFieldKind.SELECT,
                options = listOf(
                    "" to "Default",
                    "active" to "Active",
                    "timeSensitive" to "Time sensitive",
                    "critical" to "Critical",
                    "passive" to "Passive",
                ),
            ),
        )
        "webhook" -> listOf(
            ProviderConfigFieldSpec(
                key = "webhook_url",
                label = "Webhook URL",
                kind = ConfigFieldKind.URI,
                required = true,
                isSecret = true,
                placeholder = "https://example.com/webhook",
            ),
            ProviderConfigFieldSpec(
                key = "payload_format",
                label = "Payload format",
                kind = ConfigFieldKind.SELECT,
                options = listOf(
                    "generic" to "Generic JSON",
                    "slack" to "Slack / Mattermost",
                ),
            ),
            ProviderConfigFieldSpec(
                key = "auth_header",
                label = "Authorization header",
                isSecret = true,
                placeholder = "Bearer token (optional)",
            ),
            ProviderConfigFieldSpec(
                key = "field_title",
                label = "Title field name",
                placeholder = "title",
                showIf = { it["payload_format"] != "slack" },
            ),
            ProviderConfigFieldSpec(
                key = "field_message",
                label = "Message field name",
                placeholder = "message",
                showIf = { it["payload_format"] != "slack" },
            ),
        )
        "email" -> listOf(
            ProviderConfigFieldSpec(
                key = "smtp_server",
                label = "SMTP server",
                required = true,
                placeholder = "smtp.gmail.com",
            ),
            ProviderConfigFieldSpec(
                key = "smtp_port",
                label = "SMTP port",
                kind = ConfigFieldKind.NUMBER,
                placeholder = "587",
            ),
            ProviderConfigFieldSpec(
                key = "security",
                label = "Security",
                kind = ConfigFieldKind.SELECT,
                options = listOf(
                    "starttls" to "STARTTLS (Port 587)",
                    "ssl" to "SSL/TLS (Port 465)",
                    "none" to "None (Port 25)",
                ),
            ),
            ProviderConfigFieldSpec(
                key = "auth_enabled",
                label = "Authentication",
                kind = ConfigFieldKind.SELECT,
                isSecret = false,
                options = listOf(
                    "true" to "Enabled",
                    "false" to "Disabled",
                ),
            ),
            ProviderConfigFieldSpec(
                key = "username",
                label = "Username",
                kind = ConfigFieldKind.EMAIL,
                placeholder = "you@example.com",
            ),
            ProviderConfigFieldSpec(
                key = "password",
                label = "Password",
                isSecret = true,
                placeholder = "App or SMTP password",
            ),
            ProviderConfigFieldSpec(
                key = "from_email",
                label = "From email",
                kind = ConfigFieldKind.EMAIL,
                required = true,
                placeholder = "you@example.com",
            ),
            ProviderConfigFieldSpec(
                key = "to_email",
                label = "To email",
                kind = ConfigFieldKind.EMAIL,
                required = true,
                placeholder = "recipient@example.com",
            ),
        )
        "notify" -> listOf(
            ProviderConfigFieldSpec(
                key = "base_url",
                label = "Gateway URL",
                kind = ConfigFieldKind.URI,
                placeholder = "https://push.getnotifyapp.com",
            ),
            ProviderConfigFieldSpec(
                key = "live_activities_enabled",
                label = "Live Activities",
                kind = ConfigFieldKind.SELECT,
                options = listOf(
                    "false" to "Disabled",
                    "true" to "Enabled",
                ),
            ),
        )
        "callmebot" -> listOf(
            ProviderConfigFieldSpec(
                key = "phone",
                label = "Phone number",
                kind = ConfigFieldKind.PHONE,
                required = true,
                placeholder = "+1234567890",
            ),
            ProviderConfigFieldSpec(
                key = "apikey",
                label = "API key",
                required = true,
                isSecret = true,
                placeholder = "CallMeBot API key",
            ),
        )
        else -> emptyList()
    }

private fun formatConfigValueForInput(value: Any?): String = when (value) {
    null -> ""
    is Map<*, *> -> value.asStringMap()?.toJsonObject()?.toString(2).orEmpty()
    else -> value.toString()
}

private fun newNotifyRecipientDraft(): NotifyRecipientDraft = NotifyRecipientDraft(
    id = "recipient-${UUID.randomUUID()}",
    name = "",
    deviceId = "",
    initialDeviceId = "",
    tokenInput = "",
    hasStoredToken = false,
    storedTokenRaw = null,
    enabled = true,
    liveActivitiesEnabled = false,
)

private fun parseNotifyRecipients(config: Map<String, Any?>): List<NotifyRecipientDraft> {
    val rawRecipients = config["recipients"]
    if (rawRecipients is List<*>) {
        val rawList = rawRecipients.mapNotNull { it.asStringMap() }
        if (rawList.isEmpty()) return listOf(newNotifyRecipientDraft())
        return rawList.map { entry ->
            val deviceId = entry["device_id"].asStringOrNull().orEmpty()
            val reusableToken = entry["device_token"].asStringOrNull()
                ?.takeIf { !it.equals(REDACTED_PLACEHOLDER, ignoreCase = true) }
            NotifyRecipientDraft(
                id = entry["id"].asNonBlankString() ?: "recipient-${UUID.randomUUID()}",
                name = entry["name"].asStringOrNull().orEmpty(),
                deviceId = deviceId,
                initialDeviceId = deviceId,
                tokenInput = "",
                hasStoredToken = reusableToken != null,
                storedTokenRaw = reusableToken,
                enabled = entry["enabled"].asBoolOrNull() != false,
                liveActivitiesEnabled = entry["live_activities_enabled"].asBoolOrNull() == true,
            )
        }
    }
    val legacyId = config["device_id"].asStringOrNull()
    val legacyToken = config["device_token"].asStringOrNull()
    if (legacyId != null || legacyToken != null) {
        val reusableToken = legacyToken
            ?.takeIf { !it.equals(REDACTED_PLACEHOLDER, ignoreCase = true) }
        return listOf(
            NotifyRecipientDraft(
                id = "legacy",
                name = "",
                deviceId = legacyId.orEmpty(),
                initialDeviceId = legacyId.orEmpty(),
                tokenInput = "",
                hasStoredToken = reusableToken != null,
                storedTokenRaw = reusableToken,
                enabled = true,
                liveActivitiesEnabled = config["live_activities_enabled"].asBoolOrNull() == true,
            ),
        )
    }
    return listOf(newNotifyRecipientDraft())
}

private fun serializeNotifyRecipients(
    recipients: List<NotifyRecipientDraft>,
): List<Map<String, Any?>> = recipients.map { recipient ->
    val entered = recipient.tokenInput.trim()
    val resolvedToken = if (
        entered.isNotEmpty() &&
        entered != SECRET_PLACEHOLDER &&
        !entered.equals(REDACTED_PLACEHOLDER, ignoreCase = true)
    ) {
        entered
    } else {
        recipient.storedTokenRaw
    }
    linkedMapOf<String, Any?>(
        "id" to recipient.id,
        "name" to recipient.name.trim(),
        "device_id" to recipient.deviceId.trim(),
        "device_token" to resolvedToken,
        "enabled" to recipient.enabled,
        "live_activities_enabled" to recipient.liveActivitiesEnabled,
    )
}

private fun validatePushoverEmergencyField(key: String, raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val seconds = trimmed.toIntOrNull()
    return when (key) {
        "retry" -> if (seconds == null || seconds < 30) {
            "Retry interval must be at least 30 seconds."
        } else {
            null
        }
        "expire" -> if (seconds == null || seconds !in 1..10800) {
            "Expire after must be between 1 and 10800 seconds."
        } else {
            null
        }
        else -> null
    }
}

private fun parseHourMinute(raw: String): Pair<Int, Int>? {
    val parts = raw.trim().split(":")
    if (parts.size != 2) return null
    val hour = parts[0].toIntOrNull() ?: return null
    val minute = parts[1].toIntOrNull() ?: return null
    if (hour !in 0..23 || minute !in 0..59) return null
    return hour to minute
}

private fun formatHourMinute(hour: Int, minute: Int): String =
    String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

private fun formatRelativeTimestamp(epochMs: Long): String {
    val now = System.currentTimeMillis()
    if (abs(now - epochMs) < DateUtils.MINUTE_IN_MILLIS) {
        return "just now"
    }
    return DateUtils.getRelativeTimeSpanString(
        epochMs,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}

private fun formatEventTypeLabel(raw: String): String {
    val clean = raw.trim()
    if (clean.isEmpty()) return ""
    if (clean.equals("test", ignoreCase = true)) return "Test"
    NotificationProvider.EVENT_FIELDS.firstOrNull {
        it.key.equals(clean, ignoreCase = true) ||
            it.key.equals("on_$clean", ignoreCase = true)
    }?.let { return it.label }
    return clean
        .removePrefix("on_")
        .replace('_', ' ')
        .replaceFirstChar { it.titlecase(Locale.getDefault()) }
}
