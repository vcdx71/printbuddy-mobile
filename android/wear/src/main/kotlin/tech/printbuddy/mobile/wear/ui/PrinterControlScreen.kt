package tech.printbuddy.mobile.wear.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.Power
import androidx.compose.material.icons.rounded.PowerOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.wear.data.HmsActions
import tech.printbuddy.mobile.wear.data.HmsError
import tech.printbuddy.mobile.wear.data.PrinterStatus
import tech.printbuddy.mobile.wear.data.PrinterWithStatus
import tech.printbuddy.mobile.wear.data.WearFleet
import tech.printbuddy.mobile.wear.data.WearPlug
import tech.printbuddy.mobile.wear.data.classifyPrinter
import tech.printbuddy.mobile.wear.data.displayableHmsErrors
import tech.printbuddy.mobile.wear.data.hmsLabel
import tech.printbuddy.mobile.wear.data.serverDetailOf
import tech.printbuddy.mobile.wear.state.FleetLoadState
import tech.printbuddy.mobile.wear.state.WearAppState
import tech.printbuddy.mobile.wear.state.WearFleetController
import tech.printbuddy.mobile.wear.state.drawableFleet
import kotlin.math.roundToInt

@Composable
fun PrinterControlScreen(
    printerId: Int,
    showSettings: Boolean,
    controller: WearFleetController,
    appState: WearAppState,
    onOpenCamera: (Int, String) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSettings: () -> Unit,
    onConfirm: (WearConfirmRequest) -> Unit,
    onFeedback: (WearFeedback) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    var busy by remember { mutableStateOf(false) }

    // Poll the smart plug separately after each fleet update.
    LaunchedEffect(printerId, appState.fleet) {
        if (appState.fleet is FleetLoadState.Data) {
            controller.refreshPlug(printerId)
        }
    }

    if (appState.fleet is FleetLoadState.Error) {
        WearCenterMessage(
            text = stringResource(R.string.wear_connection_failed),
            actionLabel = stringResource(R.string.retry),
            onAction = { controller.retryFleet() },
        )
        return
    }
    val fleet = appState.fleet.drawableFleet
    if (fleet == null) {
        WearCenterLoading()
        return
    }
    val item = fleet.byId(printerId)
    if (item == null) {
        WearCenterMessage(text = stringResource(R.string.wear_printer_unavailable))
        return
    }

    val status = item.status
    val stale = fleet.stale
    val state = classifyPrinter(status, controller.hmsCatalog::describe)
    val faults = displayableHmsErrors(status, controller.hmsCatalog::describe)
    val faultActions = faults
        .filter { it.fullCode != null }
        .flatMap { HmsActions.renderable(it.actions) }
        .toSet()
    val jobActive = status?.isJobActive == true
    val commandsEnabled = !busy && !stale
    val plug: WearPlug? = appState.plugs[printerId]

    fun runCommand(
        okMessage: String? = null,
        customError: ((Throwable) -> String?)? = null,
        block: suspend () -> String?,
    ) {
        if (busy || controller.state.value.fleet.drawableFleet?.stale == true) return
        busy = true
        scope.launch {
            runCatching { block() }
                .onSuccess { msg ->
                    val text = msg ?: okMessage
                    if (!text.isNullOrBlank()) onFeedback(WearFeedback(text, isError = false))
                }
                .onFailure { err ->
                    val text = customError?.invoke(err) ?: formatActionError(context, err)
                    onFeedback(WearFeedback(text, isError = true))
                }
            busy = false
        }
    }

    val showClearPlate = status?.awaitingPlateClear == true &&
        !jobActive &&
        (item.printer.requirePlateClear ?: if (stale) (fleet.plateGate == true) else (fleet.plateGate == true)) &&
        (status.connected || appState.offlinePlateClearSupported)

    Box(modifier = Modifier.fillMaxSize()) {
        WearListScreen(
            state = listState,
            dimmed = stale,
            edgeButton = {
                EdgeButton(
                    onClick = { controller.refreshNow() },
                    enabled = !busy,
                    buttonSize = EdgeButtonSize.Small,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.wear_refresh),
                    )
                }
            },
        ) { spec ->
            item {
                WearSectionHeader(title = item.printer.name, spec = spec)
            }
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .transformedHeight(this, spec),
                    contentAlignment = Alignment.Center,
                ) {
                    WearStatusPill(state = state)
                }
            }
            if (stale) {
                item {
                    Text(
                        text = stringResource(R.string.wear_waiting_for_state),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .transformedHeight(this, spec),
                    )
                }
            }
            if (jobActive) {
                item {
                    PrintProgressBlock(
                        status = status,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .transformedHeight(this, spec),
                    )
                }
            }
            items(faults, key = { "${it.fullCode ?: it.displayCode}_${it.jobId}" }) { fault ->
                FaultCard(
                    fault = fault,
                    description = hmsLabel(fault, controller.hmsCatalog.describe(fault)),
                    enabled = commandsEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    onAction = { actionKey ->
                        val fullCode = fault.fullCode ?: return@FaultCard
                        if (actionKey == HmsActions.STOP_ACTION) {
                            onConfirm(
                                WearConfirmRequest(
                                    icon = Icons.Rounded.Stop,
                                    title = context.getString(R.string.hms_stop_confirm_title),
                                    body = item.printer.name,
                                    destructive = true,
                                    onConfirm = {
                                        runCommand {
                                            controller.executeHmsAction(printerId, fullCode, actionKey, fault.jobId)
                                            null
                                        }
                                    },
                                ),
                            )
                        } else {
                            runCommand {
                                controller.executeHmsAction(printerId, fullCode, actionKey, fault.jobId)
                                null
                            }
                        }
                    },
                )
            }
            if (faults.isNotEmpty()) {
                item {
                    FilledTonalButton(
                        onClick = {
                            runCommand {
                                val remaining = controller.clearHmsErrors(printerId)
                                when {
                                    remaining == null || remaining == 0 ->
                                        context.getString(R.string.hms_dismissed)
                                    else ->
                                        context.getString(R.string.wear_hms_still_reported, remaining)
                                }
                            }
                        },
                        enabled = commandsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.DoneAll,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.hms_dismiss_all),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            var offeredAnyAction = false
            if (jobActive && !status.isPaused) {
                offeredAnyAction = true
                item {
                    Button(
                        onClick = {
                            runCommand {
                                controller.pause(printerId)
                                null
                            }
                        },
                        enabled = commandsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.ctrl_pause),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            } else if (jobActive && faultActions.intersect(HmsActions.resume).isEmpty()) {
                offeredAnyAction = true
                item {
                    Button(
                        onClick = {
                            runCommand {
                                controller.resume(printerId)
                                null
                            }
                        },
                        enabled = commandsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.ctrl_resume),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            if (showClearPlate) {
                offeredAnyAction = true
                item {
                    Button(
                        onClick = {
                            runCommand(
                                okMessage = context.getString(R.string.wear_plate_cleared),
                                customError = { err ->
                                    val said = serverDetailOf(err)?.lowercase()
                                    if (said != null && "not connected" in said) {
                                        controller.observeOfflinePlateClearRefusal()
                                        context.getString(R.string.wear_plate_needs_online)
                                    } else null
                                },
                            ) {
                                controller.clearPlate(printerId)
                                null
                            }
                        },
                        enabled = commandsEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.CleaningServices,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.wear_clear_plate),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            if (!jobActive) {
                offeredAnyAction = true
                val pending = fleet.queuePending
                if (pending == null || pending > 0) {
                    item {
                        Button(
                            onClick = {
                                runCommand(okMessage = context.getString(R.string.wear_started)) {
                                    controller.startNext(printerId)
                                    null
                                }
                            },
                            enabled = commandsEnabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(spec),
                            icon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.queue_start_next),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                } else {
                    item {
                        FilledTonalButton(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec)
                                .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                            transformation = SurfaceTransformation(spec),
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.PlaylistRemove,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.queue_empty),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            if (jobActive && HmsActions.STOP_ACTION !in faultActions) {
                offeredAnyAction = true
                item {
                    Button(
                        onClick = {
                            onConfirm(
                                WearConfirmRequest(
                                    icon = Icons.Rounded.Stop,
                                    title = context.getString(R.string.ctrl_stop_confirm_title),
                                    body = item.printer.name,
                                    destructive = true,
                                    onConfirm = {
                                        runCommand {
                                            controller.stop(printerId)
                                            null
                                        }
                                    },
                                ),
                            )
                        },
                        enabled = commandsEnabled,
                        colors = destructiveButtonColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.ctrl_stop),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            val showCamera = item.printer.hasCamera(status?.connected) &&
                (status?.connected == true || item.printer.hasExternalCamera)
            if (showCamera) {
                item {
                    FilledTonalButton(
                        onClick = { onOpenCamera(printerId, item.printer.name) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.camera_title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            if (!offeredAnyAction && !showCamera) {
                item {
                    FilledTonalButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.wear_no_actions),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            if (plug != null) {
                item {
                    val config = plug.reading.plug
                    val plugStatus = plug.reading.status
                    val isOn = plug.isOn
                    val reachable = plugStatus?.reachable ?: true
                    val lockReason = when {
                        jobActive -> stringResource(R.string.widget_status_printing)
                        config.isMonitorOnly -> stringResource(R.string.smart_plug_monitor_only)
                        !reachable -> stringResource(R.string.smart_plug_unreachable)
                        appState.plugForbidden -> stringResource(R.string.ctrl_forbidden)
                        else -> null
                    }
                    val watts = plugStatus?.effectivePowerW
                    val reading = when {
                        !isOn -> stringResource(R.string.smart_plug_off)
                        watts == null -> stringResource(R.string.smart_plug_on)
                        else -> "${stringResource(R.string.smart_plug_on)} · ${stringResource(R.string.power_watts, watts.roundToInt())}"
                    }
                    val canSwitch = lockReason == null && commandsEnabled
                    OutlinedButton(
                        onClick = {
                            val targetOn = !isOn
                            val title = context.getString(
                                if (targetOn) R.string.smart_plug_on_confirm_title
                                else R.string.smart_plug_off_confirm_title,
                            )
                            val body = context.getString(
                                if (targetOn) R.string.smart_plug_on_confirm_body
                                else R.string.smart_plug_off_confirm_body,
                            )
                            onConfirm(
                                WearConfirmRequest(
                                    icon = if (targetOn) Icons.Rounded.Power else Icons.Rounded.PowerOff,
                                    title = title,
                                    body = "${item.printer.name} · $body",
                                    destructive = !targetOn,
                                    onConfirm = {
                                        val liveActive = controller.state.value.fleet.drawableFleet
                                            ?.byId(printerId)?.status?.isJobActive == true
                                        if (liveActive) {
                                            onFeedback(
                                                WearFeedback(
                                                    context.getString(R.string.smart_plug_cant_power_off),
                                                    isError = true,
                                                ),
                                            )
                                            return@WearConfirmRequest
                                        }
                                        if (controller.state.value.plugs[printerId]?.reading?.plug?.id != config.id) {
                                            return@WearConfirmRequest
                                        }
                                        runCommand {
                                            controller.switchPlug(printerId, config.id, targetOn)
                                            null
                                        }
                                    },
                                ),
                            )
                        },
                        enabled = canSwitch,
                        border = if (isOn && canSwitch) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        } else {
                            ButtonDefaults.outlinedButtonBorder(enabled = canSwitch)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = if (isOn) Icons.Rounded.Power else Icons.Rounded.PowerOff,
                                contentDescription = null,
                                tint = if (isOn && canSwitch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.controller_power),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = lockReason ?: reading,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(4.dp)) }
            item {
                val queueTitle = stringResource(R.string.nav_queue)
                val queueLabel = fleet.queuePending?.let { "$queueTitle · $it" } ?: queueTitle
                OutlinedButton(
                    onClick = onOpenQueue,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.FormatListNumbered,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = {
                        Text(text = queueLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                )
            }
            if (showSettings) {
                item {
                    OutlinedButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.wear_settings_title),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
        }
        WearBusyOverlay(visible = busy)
    }
}

@Composable
internal fun PrintProgressBlock(
    status: PrinterStatus,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val pct = status.progressPercent
    val stage = status.preparingStage
    val eta = formatDurationMinutes(context, status.remainingTime)
    val layers = if (status.reportsLayers) "L ${status.layerNum}/${status.totalLayers}" else ""
    val summary = listOfNotNull(
        stage ?: "$pct%",
        eta.takeIf { it.isNotEmpty() },
        layers.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!status.currentPrint.isNullOrBlank()) {
            Text(
                text = status.currentPrint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (stage == null) {
            val fraction = (pct / 100f).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    },
            )
        } else {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
            )
        }
        Text(
            text = summary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FaultCard(
    fault: HmsError,
    description: String?,
    enabled: Boolean,
    modifier: Modifier,
    transformation: SurfaceTransformation,
    onAction: (String) -> Unit,
) {
    var expanded by remember(fault) { mutableStateOf(false) }
    val actions = if (fault.fullCode != null) HmsActions.renderable(fault.actions) else emptyList()
    Card(
        onClick = { if (!description.isNullOrBlank()) expanded = !expanded },
        modifier = modifier,
        transformation = transformation,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = WearStatusColors.faultInk,
                modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = fault.displayCode,
                style = MaterialTheme.typography.labelMedium,
                color = WearStatusColors.faultInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = if (expanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        for (action in actions) {
            Spacer(modifier = Modifier.height(6.dp))
            val labelRes = HmsActions.labelResOrNull(action)
            val label = if (labelRes != null) stringResource(labelRes) else action
            val isStop = action == HmsActions.STOP_ACTION
            Button(
                onClick = { onAction(action) },
                enabled = enabled,
                colors = if (isStop) destructiveButtonColors() else ButtonDefaults.buttonColors(),
                modifier = Modifier.fillMaxWidth(),
                label = {
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}
