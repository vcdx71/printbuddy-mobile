package tech.printbuddy.mobile.phone.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.GyroidVaultConfig
import tech.printbuddy.mobile.phone.data.model.GyroidVaultConfigUpdate
import tech.printbuddy.mobile.phone.data.model.GyroidVaultTestResult
import tech.printbuddy.mobile.phone.data.model.ServerSettings
import tech.printbuddy.mobile.phone.data.model.SmartPlug
import tech.printbuddy.mobile.phone.data.model.SmartPlugStatus
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import tech.printbuddy.mobile.phone.ui.setup.BannerCard
import tech.printbuddy.mobile.phone.ui.setup.formatApiError

private data class BooleanSettingSpec(
    val key: String,
    val title: String,
    val subtitle: String? = null,
)

private val SERVER_BOOLEAN_SETTINGS = listOf(
    BooleanSettingSpec(
        key = "require_plate_clear",
        title = "Require plate clear",
        subtitle = "Pause queue dispatch until you confirm the build plate is clear",
    ),
    BooleanSettingSpec(
        key = "prefer_lowest_filament",
        title = "Prefer lowest filament",
        subtitle = "Pick spools with the least remaining filament first",
    ),
    BooleanSettingSpec(
        key = "queue_shortest_first",
        title = "Shortest prints first",
        subtitle = "Prioritize shorter jobs in the print queue",
    ),
    BooleanSettingSpec(
        key = "queue_reread_unidentified_spools",
        title = "Re-read unidentified spools",
        subtitle = "Retry RFID reading before starting queued prints",
    ),
    BooleanSettingSpec(
        key = "preheat_enabled",
        title = "Preheat before printing",
    ),
    BooleanSettingSpec(
        key = "queue_keep_bed_warm",
        title = "Keep bed warm between prints",
    ),
    BooleanSettingSpec(
        key = "default_confirm_outcome",
        title = "Confirm print outcome by default",
    ),
    BooleanSettingSpec(
        key = "confirm_outcome_external_prints",
        title = "Confirm external print outcomes",
    ),
    BooleanSettingSpec(
        key = "confirm_default_good_on_plate_clear",
        title = "Mark print good on plate clear",
    ),
    BooleanSettingSpec(
        key = "spoolman_enabled",
        title = "Spoolman integration",
    ),
    BooleanSettingSpec(
        key = "open_filament_database_enabled",
        title = "Open Filament Database",
    ),
    BooleanSettingSpec(
        key = "queue_drying_enabled",
        title = "Queue drying",
    ),
    BooleanSettingSpec(
        key = "ambient_drying_enabled",
        title = "Ambient drying",
    ),
    BooleanSettingSpec(
        key = "print_drying_enabled",
        title = "Drying while printing",
    ),
)

private data class PendingPlugToggle(
    val plug: SmartPlug,
    val targetOn: Boolean?,
)

/**
 * Server-side configuration screen: common boolean settings (saved via
 * `PUT /api/v1/settings/`), smart plugs with confirmed power switching, and
 * write-only GyroidVault connection settings. Gracefully gates writes when
 * signed in with an API key or lacking `settings:update`.
 */
@Composable
fun ServerSettingsScreen(
    session: Session,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    onOpenServerNotifications: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val isApiKey = session.profile.authMode == AuthMode.API_KEY
    val canEditSettings = !isApiKey && (
        session.profile.authMode == AuthMode.NONE ||
            currentUser?.can(Permissions.SETTINGS_UPDATE, session.profile.authMode) == true
        )

    var refreshNonce by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var serverSettings by remember { mutableStateOf<ServerSettings?>(null) }
    var settingsForbidden by remember { mutableStateOf(false) }
    var savingKey by remember { mutableStateOf<String?>(null) }

    var smartPlugs by remember { mutableStateOf<List<SmartPlug>>(emptyList()) }
    var plugStatuses by remember { mutableStateOf<Map<Int, SmartPlugStatus?>>(emptyMap()) }
    var plugsForbidden by remember { mutableStateOf(false) }
    var togglingPlugId by remember { mutableStateOf<Int?>(null) }
    var pendingPlugToggle by remember { mutableStateOf<PendingPlugToggle?>(null) }

    var gvConfig by remember { mutableStateOf<GyroidVaultConfig?>(null) }
    var gvForbidden by remember { mutableStateOf(false) }
    var gvUnavailable by remember { mutableStateOf(false) }
    var gvEnabled by remember { mutableStateOf(false) }
    var gvUrl by remember { mutableStateOf("") }
    // Write-only: always starts empty and is never populated from server responses.
    var gvApiKey by remember { mutableStateOf("") }
    var showGvApiKey by remember { mutableStateOf(false) }
    var gvClearKey by remember { mutableStateOf(false) }
    var gvReportPrints by remember { mutableStateOf(false) }
    var gvSaving by remember { mutableStateOf(false) }
    var gvTesting by remember { mutableStateOf(false) }
    var gvTestResult by remember { mutableStateOf<GyroidVaultTestResult?>(null) }

    fun applyGyroidVaultConfig(config: GyroidVaultConfig) {
        gvConfig = config
        gvEnabled = config.enabled
        gvUrl = config.url
        gvReportPrints = config.reportPrints
        gvApiKey = ""
        gvClearKey = false
    }

    LaunchedEffect(session.profile.baseUrl, session.profile.authMode, refreshNonce) {
        isLoading = true
        loadError = null
        settingsForbidden = false
        plugsForbidden = false
        gvForbidden = false
        gvUnavailable = false

        var fatalError: String? = null
        coroutineScope {
            val settingsDeferred = async {
                try {
                    session.extras.getSettings() to null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    null to e
                } catch (e: Throwable) {
                    null to e
                }
            }
            val plugsDeferred = async {
                try {
                    val plugs = session.extras.listSmartPlugs()
                    val statuses = plugs.map { plug ->
                        async { plug.id to session.extras.getSmartPlugStatus(plug.id) }
                    }.awaitAll().toMap()
                    (plugs to statuses) to null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    null to e
                } catch (e: Throwable) {
                    null to e
                }
            }
            val gvDeferred = async {
                if (isApiKey) {
                    null to null
                } else {
                    try {
                        session.gyroidVault.getConfig() to null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        null to e
                    } catch (e: Throwable) {
                        null to e
                    }
                }
            }

            val (loadedSettings, settingsErr) = settingsDeferred.await()
            if (loadedSettings != null) {
                serverSettings = loadedSettings
            } else if (settingsErr != null) {
                if (settingsErr is ApiException && settingsErr.isForbidden) {
                    settingsForbidden = true
                } else {
                    fatalError = formatApiError(settingsErr)
                }
            }

            val (loadedPlugs, plugsErr) = plugsDeferred.await()
            if (loadedPlugs != null) {
                smartPlugs = loadedPlugs.first
                plugStatuses = loadedPlugs.second
            } else if (plugsErr is ApiException && plugsErr.isForbidden) {
                plugsForbidden = true
            }

            val (loadedGv, gvErr) = gvDeferred.await()
            if (loadedGv != null) {
                applyGyroidVaultConfig(loadedGv)
            } else if (gvErr is ApiException) {
                when {
                    gvErr.isForbidden -> gvForbidden = true
                    gvErr.isRouteAbsent -> gvUnavailable = true
                }
            }
        }

        loadError = if (serverSettings == null && smartPlugs.isEmpty() && gvConfig == null &&
            !settingsForbidden && !plugsForbidden && !gvForbidden
        ) {
            fatalError
        } else {
            null
        }
        isLoading = false
    }

    fun toggleBooleanSetting(key: String, newValue: Boolean) {
        val current = serverSettings ?: return
        if (!canEditSettings || savingKey != null) return
        savingKey = key
        scope.launch {
            try {
                val updated = session.extras.updateSettings(
                    changes = mapOf(key to newValue),
                    knownKeys = current.raw.keys,
                )
                serverSettings = updated
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                snackbarHostState.showSnackbar(formatApiError(e))
            } finally {
                savingKey = null
            }
        }
    }

    fun executePlugToggle(request: PendingPlugToggle) {
        if (togglingPlugId != null) return
        togglingPlugId = request.plug.id
        scope.launch {
            try {
                val target = request.targetOn
                if (target != null) {
                    session.extras.setSmartPlugPower(request.plug.id, target)
                } else {
                    session.extras.toggleSmartPlug(request.plug.id)
                }
                val refreshed = session.extras.getSmartPlugStatus(request.plug.id)
                plugStatuses = plugStatuses + (request.plug.id to refreshed)
                snackbarHostState.showSnackbar(
                    "Updated ${request.plug.name ?: "plug #${request.plug.id}"}.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                snackbarHostState.showSnackbar(formatApiError(e))
            } finally {
                togglingPlugId = null
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = "Server settings") },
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
                        onClick = { refreshNonce++ },
                        enabled = !isLoading,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        val currentError = loadError
        when {
            isLoading -> LoadingState(
                message = stringResource(R.string.loading),
                modifier = Modifier.padding(innerPadding),
            )
            currentError != null -> ErrorState(
                message = currentError,
                onRetry = { refreshNonce++ },
                modifier = Modifier.padding(innerPadding),
            )
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .navigationBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (isApiKey) {
                        BannerCard(
                            icon = Icons.Rounded.Info,
                            title = "Read-only session",
                            body = "Sign in with password or SSO to edit server settings.",
                            isError = false,
                        )
                    } else if (currentUser != null && !canEditSettings) {
                        BannerCard(
                            icon = Icons.Rounded.Info,
                            title = "Read-only access",
                            body = "Your account does not have permission to edit server settings.",
                            isError = false,
                        )
                    }

                    if (onOpenServerNotifications != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SectionHeader(title = "Notifications")
                            OutlinedCard(
                                onClick = onOpenServerNotifications,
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
                                        imageVector = Icons.Rounded.NotificationsActive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Server notifications",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            text = "Email preferences, providers, and delivery logs",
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

                    // Server settings
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(title = "General & queue")
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                val loaded = serverSettings
                                when {
                                    settingsForbidden -> {
                                        Text(
                                            text = "This session cannot read server settings.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    loaded == null -> {
                                        Text(
                                            text = "Server settings could not be loaded.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    else -> {
                                        val currency = loaded.currency
                                        if (currency != null) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(
                                                    text = "Currency",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                                Text(
                                                    text = currency,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            HorizontalDivider()
                                        }
                                        val supported = SERVER_BOOLEAN_SETTINGS.filter {
                                            loaded.hasKey(it.key)
                                        }
                                        if (supported.isEmpty()) {
                                            Text(
                                                text = "No editable settings reported by this server.",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        } else {
                                            supported.forEach { spec ->
                                                val checked = loaded.bool(spec.key)
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = spec.title,
                                                            style = MaterialTheme.typography.bodyMedium,
                                                        )
                                                        if (!spec.subtitle.isNullOrBlank()) {
                                                            Text(
                                                                text = spec.subtitle,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                        }
                                                    }
                                                    if (savingKey == spec.key) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(20.dp),
                                                            strokeWidth = 2.dp,
                                                        )
                                                    } else {
                                                        Switch(
                                                            checked = checked,
                                                            enabled = canEditSettings && savingKey == null,
                                                            onCheckedChange = { next ->
                                                                toggleBooleanSetting(spec.key, next)
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Smart plugs
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(title = "Smart plugs")
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                when {
                                    plugsForbidden -> {
                                        Text(
                                            text = "This session cannot view smart plugs.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    smartPlugs.isEmpty() -> {
                                        Text(
                                            text = "No smart plugs configured on this server.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    else -> {
                                        smartPlugs.forEachIndexed { index, plug ->
                                            if (index > 0) HorizontalDivider()
                                            SmartPlugRow(
                                                plug = plug,
                                                status = plugStatuses[plug.id],
                                                isBusy = togglingPlugId == plug.id,
                                                onRequestToggle = { targetOn ->
                                                    pendingPlugToggle = PendingPlugToggle(plug, targetOn)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // GyroidVault
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader(title = "GyroidVault")
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val loadedGv = gvConfig
                                when {
                                    isApiKey -> {
                                        Text(
                                            text = "Sign in with password or SSO to view or edit GyroidVault settings.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    gvForbidden -> {
                                        Text(
                                            text = "Your account does not have permission to view GyroidVault settings.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    gvUnavailable -> {
                                        Text(
                                            text = "GyroidVault integration is not available on this server.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    loadedGv == null -> {
                                        Text(
                                            text = "GyroidVault settings could not be loaded.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    else -> {
                                        val inputsEnabled = canEditSettings && !gvSaving && !gvTesting
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "Enable GyroidVault",
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Switch(
                                                checked = gvEnabled,
                                                enabled = inputsEnabled,
                                                onCheckedChange = { gvEnabled = it },
                                            )
                                        }
                                        OutlinedTextField(
                                            value = gvUrl,
                                            onValueChange = { gvUrl = it },
                                            label = { Text(text = "GyroidVault URL") },
                                            placeholder = { Text(text = "https://gyroidvault.example.com") },
                                            singleLine = true,
                                            enabled = inputsEnabled,
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Uri,
                                                imeAction = ImeAction.Next,
                                                autoCorrectEnabled = false,
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        OutlinedTextField(
                                            value = gvApiKey,
                                            onValueChange = { gvApiKey = it },
                                            label = { Text(text = "API key") },
                                            placeholder = {
                                                Text(
                                                    text = if (loadedGv.hasApiKey) {
                                                        "Leave blank to keep"
                                                    } else {
                                                        "Enter API key"
                                                    },
                                                )
                                            },
                                            supportingText = if (loadedGv.hasApiKey && !gvClearKey) {
                                                { Text(text = "An API key is currently saved on the server.") }
                                            } else {
                                                null
                                            },
                                            singleLine = true,
                                            enabled = inputsEnabled && !gvClearKey,
                                            visualTransformation = if (showGvApiKey) {
                                                VisualTransformation.None
                                            } else {
                                                PasswordVisualTransformation()
                                            },
                                            trailingIcon = {
                                                IconButton(onClick = { showGvApiKey = !showGvApiKey }) {
                                                    Icon(
                                                        imageVector = if (showGvApiKey) {
                                                            Icons.Rounded.VisibilityOff
                                                        } else {
                                                            Icons.Rounded.Visibility
                                                        },
                                                        contentDescription = if (showGvApiKey) {
                                                            "Hide API key"
                                                        } else {
                                                            "Show API key"
                                                        },
                                                    )
                                                }
                                            },
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Password,
                                                imeAction = ImeAction.Done,
                                                autoCorrectEnabled = false,
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        if (loadedGv.hasApiKey) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Checkbox(
                                                    checked = gvClearKey,
                                                    enabled = inputsEnabled,
                                                    onCheckedChange = { checked ->
                                                        gvClearKey = checked
                                                        if (checked) gvApiKey = ""
                                                    },
                                                )
                                                Text(
                                                    text = "Clear saved API key",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Report prints",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                                Text(
                                                    text = "Send completed print records back to GyroidVault",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Switch(
                                                checked = gvReportPrints,
                                                enabled = inputsEnabled,
                                                onCheckedChange = { gvReportPrints = it },
                                            )
                                        }

                                        val testResult = gvTestResult
                                        if (testResult != null) {
                                            val summary = if (testResult.ok) {
                                                buildString {
                                                    append("Connected")
                                                    testResult.version?.let { append(" · v$it") }
                                                    testResult.username?.let { append(" · $it") }
                                                    testResult.role?.let { append(" ($it)") }
                                                    testResult.warning?.let { append("\n$it") }
                                                }
                                            } else {
                                                testResult.error ?: "Connection test failed."
                                            }
                                            BannerCard(
                                                icon = if (testResult.ok) {
                                                    Icons.Rounded.CheckCircle
                                                } else {
                                                    Icons.Rounded.WarningAmber
                                                },
                                                title = if (testResult.ok) {
                                                    "Connection succeeded"
                                                } else {
                                                    "Connection failed"
                                                },
                                                body = summary,
                                                isError = !testResult.ok,
                                            )
                                        }

                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(
                                                enabled = inputsEnabled,
                                                onClick = {
                                                    gvTesting = true
                                                    gvTestResult = null
                                                    scope.launch {
                                                        try {
                                                            gvTestResult =
                                                                session.gyroidVault.testConnection(
                                                                    url = gvUrl.trim()
                                                                        .takeIf { it.isNotEmpty() },
                                                                    apiKey = if (gvClearKey) {
                                                                        null
                                                                    } else {
                                                                        gvApiKey.trim()
                                                                            .takeIf { it.isNotEmpty() }
                                                                    },
                                                                    reportPrints = gvReportPrints,
                                                                )
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (e: Throwable) {
                                                            snackbarHostState.showSnackbar(
                                                                formatApiError(e),
                                                            )
                                                        } finally {
                                                            gvTesting = false
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                if (gvTesting) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp,
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                }
                                                Text(text = "Test connection", maxLines = 1)
                                            }
                                            Button(
                                                enabled = inputsEnabled,
                                                onClick = {
                                                    gvSaving = true
                                                    scope.launch {
                                                        try {
                                                            val saved =
                                                                session.gyroidVault.updateConfig(
                                                                    GyroidVaultConfigUpdate(
                                                                        enabled = gvEnabled,
                                                                        reportPrints = gvReportPrints,
                                                                        url = gvUrl.trim(),
                                                                        apiKey = if (gvClearKey) {
                                                                            null
                                                                        } else {
                                                                            gvApiKey.trim()
                                                                                .takeIf { it.isNotEmpty() }
                                                                        },
                                                                        clearApiKey = gvClearKey,
                                                                    ),
                                                                )
                                                            applyGyroidVaultConfig(saved)
                                                            gvTestResult = null
                                                            snackbarHostState.showSnackbar(
                                                                "GyroidVault settings saved.",
                                                            )
                                                        } catch (e: CancellationException) {
                                                            throw e
                                                        } catch (e: Throwable) {
                                                            snackbarHostState.showSnackbar(
                                                                formatApiError(e),
                                                            )
                                                        } finally {
                                                            gvSaving = false
                                                        }
                                                    }
                                                },
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                if (gvSaving) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                }
                                                Text(text = stringResource(R.string.action_save))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    val confirmToggle = pendingPlugToggle
    if (confirmToggle != null) {
        val plugName = confirmToggle.plug.name ?: "Plug #${confirmToggle.plug.id}"
        val actionLabel = when (confirmToggle.targetOn) {
            true -> "Turn on"
            false -> "Turn off"
            null -> "Toggle"
        }
        val turningOff = confirmToggle.targetOn == false
        ConfirmDialog(
            title = "$actionLabel $plugName?",
            body = if (turningOff) {
                "Turning off this smart plug may interrupt an active print or cool-down."
            } else {
                "Send a $actionLabel command to $plugName?"
            },
            confirmLabel = actionLabel,
            destructive = turningOff,
            onConfirm = {
                pendingPlugToggle = null
                executePlugToggle(confirmToggle)
            },
            onDismiss = { pendingPlugToggle = null },
        )
    }
}

@Composable
private fun SmartPlugRow(
    plug: SmartPlug,
    status: SmartPlugStatus?,
    isBusy: Boolean,
    onRequestToggle: (targetOn: Boolean?) -> Unit,
) {
    val isOn = status?.isOn ?: plug.lastIsOn
    val reachable = status?.reachable ?: true
    val powerW = status?.effectivePowerW
    val name = plug.name ?: "Plug #${plug.id}"

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                plug.plugType?.let { add(it) }
                if (powerW != null) add(String.format(Locale.US, "%.1f W", powerW))
                if (!plug.enabled) add("disabled")
                if (!reachable) add("unreachable")
            }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val (stateLabel, stateColor) = when {
                !reachable -> "Offline" to MaterialTheme.colorScheme.error
                isOn == true -> "On" to MaterialTheme.colorScheme.primary
                isOn == false -> "Off" to MaterialTheme.colorScheme.outline
                else -> "Unknown" to MaterialTheme.colorScheme.outline
            }
            StatusChip(label = stateLabel, color = stateColor)
        }

        if (plug.canBeSwitched && plug.enabled) {
            FilledTonalButton(
                enabled = !isBusy,
                onClick = { onRequestToggle(isOn?.not()) },
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.PowerSettingsNew,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (isOn) {
                            true -> "Off"
                            false -> "On"
                            null -> "Toggle"
                        },
                    )
                }
            }
        } else {
            Text(
                text = when {
                    !plug.enabled -> "Disabled"
                    plug.isHaScript -> "Script"
                    else -> "Monitor"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
