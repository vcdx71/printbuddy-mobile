package tech.printbuddy.mobile.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.wear.data.WearFleet
import tech.printbuddy.mobile.wear.data.classifyPrinter
import tech.printbuddy.mobile.wear.state.FleetLoadState
import tech.printbuddy.mobile.wear.state.WearAppState
import tech.printbuddy.mobile.wear.state.WearFleetController
import tech.printbuddy.mobile.wear.state.drawableFleet

@Composable
fun HomeScreen(
    controller: WearFleetController,
    appState: WearAppState,
    onRequestNotificationPermission: () -> Unit,
    onOpenPrinter: (Int) -> Unit,
    onOpenCamera: (Int, String) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSettings: () -> Unit,
    onConfirm: (WearConfirmRequest) -> Unit,
    onFeedback: (WearFeedback) -> Unit,
) {
    val running = appState.fleet.drawableFleet?.printers?.any { it.status?.isPrinting == true } == true
    LaunchedEffect(running, appState.notificationPermissionAsked) {
        if (running && !appState.notificationPermissionAsked) {
            controller.markNotificationPermissionAsked()
            onRequestNotificationPermission()
        }
    }

    when (val fleetState = appState.fleet) {
        FleetLoadState.Loading -> WearCenterLoading()
        is FleetLoadState.Error -> WearCenterMessage(
            text = stringResource(R.string.wear_connection_failed),
            actionLabel = stringResource(R.string.retry),
            onAction = { controller.retryFleet() },
        )
        is FleetLoadState.Data -> {
            val fleet = fleetState.fleet
            when {
                fleet.printers.isEmpty() -> WearCenterMessage(
                    text = stringResource(R.string.wear_no_printers),
                    actionLabel = stringResource(R.string.retry),
                    onAction = { controller.retryFleet() },
                )
                fleet.printers.size == 1 -> PrinterControlScreen(
                    printerId = fleet.printers.first().printer.id,
                    showSettings = true,
                    controller = controller,
                    appState = appState,
                    onOpenCamera = onOpenCamera,
                    onOpenQueue = onOpenQueue,
                    onOpenSettings = onOpenSettings,
                    onConfirm = onConfirm,
                    onFeedback = onFeedback,
                )
                else -> PrinterListScreen(
                    fleet = fleet,
                    controller = controller,
                    onOpenPrinter = onOpenPrinter,
                    onOpenQueue = onOpenQueue,
                    onOpenSettings = onOpenSettings,
                )
            }
        }
    }
}

@Composable
fun PrinterListScreen(
    fleet: WearFleet,
    controller: WearFleetController,
    onOpenPrinter: (Int) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val scheme = MaterialTheme.colorScheme

    WearListScreen(
        state = listState,
        dimmed = fleet.stale,
        edgeButton = {
            EdgeButton(
                onClick = { controller.refreshNow() },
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
            WearSectionHeader(title = stringResource(R.string.printers_title), spec = spec)
        }
        if (fleet.stale) {
            item {
                Text(
                    text = stringResource(R.string.wear_waiting_for_state),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .transformedHeight(this, spec),
                )
            }
        }
        items(fleet.printers, key = { it.printer.id }) { item ->
            val status = item.status
            val state = classifyPrinter(status, controller.hmsCatalog::describe)
            val stateColor = state.colorIn(scheme)
            val baseLabel = stringResource(state.labelRes())
            val secondary = if (status?.isJobActive == true) {
                val pctOrStage = status.preparingStage ?: "${status.progressPercent}%"
                val eta = formatDurationMinutes(context, status.remainingTime)
                listOfNotNull(
                    pctOrStage,
                    eta.takeIf { it.isNotEmpty() },
                ).joinToString(" · ")
            } else {
                baseLabel
            }
            FilledTonalButton(
                onClick = { onOpenPrinter(item.printer.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, spec)
                    .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(spec),
                icon = {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(stateColor),
                    )
                },
                label = {
                    Text(
                        text = item.printer.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                secondaryLabel = {
                    Text(
                        text = secondary,
                        color = stateColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
        item { Spacer(modifier = Modifier.height(6.dp)) }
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
