package tech.printbuddy.mobile.wear.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.itemsIndexed
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.wear.data.FilamentMapping
import tech.printbuddy.mobile.wear.data.FilamentMatch
import tech.printbuddy.mobile.wear.data.LoadedFilament
import tech.printbuddy.mobile.wear.data.QueueItem
import tech.printbuddy.mobile.wear.data.QueueItemStatusKind
import tech.printbuddy.mobile.wear.data.QueueRemoval
import tech.printbuddy.mobile.wear.data.WearHistory
import tech.printbuddy.mobile.wear.data.WearMappingData
import tech.printbuddy.mobile.wear.data.WearQueue
import tech.printbuddy.mobile.wear.data.WearQueueOp
import tech.printbuddy.mobile.wear.data.asIntOrNull
import tech.printbuddy.mobile.wear.data.classifyPrinter
import tech.printbuddy.mobile.wear.data.queueRemovalFor
import tech.printbuddy.mobile.wear.state.WearAppState
import tech.printbuddy.mobile.wear.state.WearFleetController
import tech.printbuddy.mobile.wear.state.drawableFleet
import kotlin.math.roundToInt

/**
 * Shared state for the queue navigation flow (avoids serializing large maps or
 * callbacks into Navigation 3 route keys).
 */
@Stable
class QueueFlowState {
    var queue by mutableStateOf<WearQueue?>(null)
    var loading by mutableStateOf(false)
    var error by mutableStateOf<Throwable?>(null)

    // Mapping screen scratch state while a slot picker is pushed above it.
    val manualPicks = mutableStateMapOf<Int, Int>()
    var mappingKey by mutableStateOf<Pair<Int, Int>?>(null)
    var mappingData by mutableStateOf<WearMappingData?>(null)
    var loadedForPicker by mutableStateOf<List<LoadedFilament>>(emptyList())
    var pickerWantedHex by mutableStateOf("")
    var pickerCurrentTrayId by mutableStateOf<Int?>(null)

    suspend fun refresh(controller: WearFleetController, silentOnError: Boolean = true) {
        if (queue == null) loading = true
        runCatching { WearQueue.fromMap(controller.queueCall(WearQueueOp.LIST)) }
            .onSuccess {
                queue = it
                error = null
                loading = false
            }
            .onFailure {
                if (!silentOnError || queue == null) error = it
                loading = false
            }
    }

    fun reset() {
        queue = null
        loading = false
        error = null
        manualPicks.clear()
        mappingKey = null
        mappingData = null
        loadedForPicker = emptyList()
    }
}

@Composable
fun QueueScreen(
    controller: WearFleetController,
    flow: QueueFlowState,
    onOpenJob: (Int) -> Unit,
    onOpenHistory: () -> Unit,
    onConfirm: (WearConfirmRequest) -> Unit,
    onFeedback: (WearFeedback) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            if (!busy) flow.refresh(controller)
            delay(10_000L)
        }
    }

    val queue = flow.queue
    if (queue == null) {
        val err = flow.error
        if (err != null) {
            WearCenterMessage(
                text = formatQueueError(context, err),
                actionLabel = stringResource(R.string.retry),
                onAction = { scope.launch { flow.refresh(controller, silentOnError = false) } },
            )
        } else {
            WearCenterLoading()
        }
        return
    }

    val waiting = queue.waiting
    val printing = queue.printing

    fun confirmResume(body: String, op: WearQueueOp, args: Map<String, Any?>) {
        onConfirm(
            WearConfirmRequest(
                icon = Icons.Rounded.PlayArrow,
                title = context.getString(R.string.queue_resume_confirm_title),
                body = body,
                destructive = false,
                onConfirm = {
                    if (busy) return@WearConfirmRequest
                    busy = true
                    scope.launch {
                        runCatching {
                            val res = controller.queueCall(op, args)
                            val restored = res["restored"].asIntOrNull() ?: 0
                            flow.refresh(controller)
                            restored
                        }.onSuccess { restored ->
                            val msg = if (restored == 0) {
                                context.getString(R.string.queue_resumed_zero)
                            } else {
                                context.resources.getQuantityString(R.plurals.queue_resumed, restored, restored)
                            }
                            onFeedback(WearFeedback(msg, isError = false))
                        }.onFailure {
                            onFeedback(WearFeedback(formatQueueError(context, it), isError = true))
                        }
                        busy = false
                    }
                },
            ),
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WearListScreen(
            state = listState,
            edgeButton = {
                EdgeButton(
                    onClick = { scope.launch { flow.refresh(controller) } },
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
                WearSectionHeader(
                    title = "${stringResource(R.string.nav_queue)} · ${waiting.size}",
                    spec = spec,
                )
            }
            items(queue.blocked, key = { "bp_${it.printerId}" }) { b ->
                val bannerText = pluralStringResource(R.plurals.queue_resume_banner, b.skipped, b.name, b.skipped)
                val bodyText = pluralStringResource(R.plurals.queue_resume_confirm_body, b.skipped, b.skipped, b.name)
                BlockedBannerCard(
                    message = bannerText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    onClick = { confirmResume(bodyText, WearQueueOp.RESUME_PRINTER, mapOf("printerId" to b.printerId)) },
                )
            }
            items(queue.blockedModels, key = { "bm_${it.model}" }) { m ->
                val bannerText = pluralStringResource(R.plurals.queue_resume_model_banner, m.waiting, m.model, m.waiting)
                val bodyText = stringResource(R.string.queue_resume_model_confirm_body, m.model)
                BlockedBannerCard(
                    message = bannerText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    onClick = { confirmResume(bodyText, WearQueueOp.RESUME_MODEL, mapOf("model" to m.model)) },
                )
            }
            items(printing, key = { "p_${it.id}" }) { job ->
                OutlinedButton(
                    onClick = { onOpenJob(job.id) },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(job.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = {
                        Text(
                            text = stringResource(R.string.queue_status_printing),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
            itemsIndexed(waiting, key = { _, job -> "w_${job.id}" }) { index, job ->
                FilledTonalButton(
                    onClick = { onOpenJob(job.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    icon = {
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    label = { Text(job.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = {
                        Text(
                            text = formatQueueJobLine(context, job),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
            if (queue.items.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.queue_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .transformedHeight(this, spec),
                    )
                }
            }
            item { Spacer(modifier = Modifier.height(6.dp)) }
            item {
                OutlinedButton(
                    onClick = onOpenHistory,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.queue_history),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
        WearBusyOverlay(visible = busy)
    }
}

@Composable
private fun BlockedBannerCard(
    message: String,
    modifier: Modifier,
    transformation: SurfaceTransformation,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = modifier,
        transformation = transformation,
        colors = CardDefaults.cardColors(
            containerColor = WearStatusColors.paused.copy(alpha = 0.16f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.queue_resume_button),
            style = MaterialTheme.typography.labelMedium,
            color = WearStatusColors.paused,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun QueueJobScreen(
    itemId: Int,
    controller: WearFleetController,
    appState: WearAppState,
    flow: QueueFlowState,
    onPickPrinter: (itemId: Int, slicedFor: String?) -> Unit,
    onOpenMapping: (itemId: Int, printerId: Int, forStart: Boolean) -> Unit,
    onPop: () -> Unit,
    onConfirm: (WearConfirmRequest) -> Unit,
    onFeedback: (WearFeedback) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    var busy by remember { mutableStateOf(false) }

    val queue = flow.queue
    val item = queue?.byId(itemId)
    if (queue == null || item == null) {
        WearCenterMessage(text = stringResource(R.string.queue_removal_status_changed))
        return
    }
    val fleet = appState.fleet.drawableFleet
    val printerId = item.printerId
    val printerBusy = printerId != null && fleet?.byId(printerId)?.status?.isPrinting == true
    val removal = queueRemovalFor(item.statusKind, printerBusy)
    val waiting = queue.waiting
    val waitingIndex = waiting.indexOfFirst { it.id == item.id }

    val statusText = when (item.statusKind) {
        QueueItemStatusKind.PRINTING -> stringResource(R.string.queue_status_printing)
        QueueItemStatusKind.PAUSED -> stringResource(R.string.queue_status_paused)
        QueueItemStatusKind.SCHEDULED -> stringResource(R.string.queue_status_scheduled)
        else -> stringResource(R.string.queue_status_pending)
    }
    val subtitle = listOfNotNull(
        statusText,
        if (item.manualStart) stringResource(R.string.wear_staged) else null,
        formatQueueJobLine(context, item),
    ).joinToString(" · ")

    fun send(popOnSuccess: Boolean = false, block: suspend () -> String?) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { block() }
                .onSuccess { msg ->
                    flow.refresh(controller)
                    busy = false
                    if (popOnSuccess) onPop()
                    if (!msg.isNullOrBlank()) onFeedback(WearFeedback(msg, isError = false))
                }
                .onFailure {
                    busy = false
                    onFeedback(WearFeedback(formatQueueError(context, it), isError = true))
                }
        }
    }

    fun moveWaiting(delta: Int) {
        if (waitingIndex < 0) return
        val target = waitingIndex + delta
        if (target !in waiting.indices) return
        val reorderedWaiting = waiting.toMutableList().apply {
            val moved = removeAt(waitingIndex)
            add(target, moved)
        }
        val allIds = queue.printing.map { it.id } + reorderedWaiting.map { it.id }
        send {
            controller.queueCall(WearQueueOp.REORDER, mapOf("ids" to allIds))
            null
        }
    }

    fun startDirectly(targetPrinterId: Int?, mapping: List<Int>?) {
        val target = targetPrinterId?.let { fleet?.byId(it) }
        val gateEnabled = target?.printer?.requirePlateClear
            ?: (if (fleet?.stale == false) fleet.plateGate else null)
            ?: queue.plateGate
        val clearFirst = target?.status?.awaitingPlateClear == true &&
            target.status.isJobActive != true &&
            gateEnabled
        val execute = {
            send(popOnSuccess = true) {
                if (clearFirst) {
                    controller.clearPlate(targetPrinterId)
                }
                val args = buildMap<String, Any?> {
                    put("itemId", item.id)
                    if (targetPrinterId != null) put("printerId", targetPrinterId)
                    if (!mapping.isNullOrEmpty()) put("mapping", mapping)
                }
                controller.queueCall(WearQueueOp.START, args)
                context.getString(R.string.queue_print_started)
            }
        }
        if (clearFirst) {
            onConfirm(
                WearConfirmRequest(
                    icon = Icons.Rounded.CleaningServices,
                    title = context.getString(R.string.plate_clear_title),
                    body = context.getString(R.string.plate_clear_body),
                    destructive = false,
                    onConfirm = execute,
                ),
            )
        } else {
            execute()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        WearListScreen(state = listState) { spec ->
            item { WearSectionHeader(title = item.displayName, spec = spec) }
            item {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .transformedHeight(this, spec),
                )
            }
            if (item.isWaiting && item.id in queue.startable) {
                item {
                    Button(
                        onClick = {
                            when {
                                item.isCrossModel -> startDirectly(null, null)
                                printerId == null -> onPickPrinter(item.id, item.slicedForModel)
                                item.id in queue.claims -> startDirectly(printerId, null)
                                else -> onOpenMapping(item.id, printerId, true)
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        },
                        label = { Text(stringResource(R.string.queue_start), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            if (item.isWaiting && item.hasSource && printerId != null && item.id !in queue.claims) {
                item {
                    FilledTonalButton(
                        onClick = { onOpenMapping(item.id, printerId, false) },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(Icons.Rounded.Layers, null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        },
                        label = { Text(stringResource(R.string.queue_filament_mapping), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            if (waitingIndex > 0) {
                item {
                    FilledTonalButton(
                        onClick = { moveWaiting(-1) },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(Icons.Rounded.ArrowUpward, null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        },
                        label = { Text(stringResource(R.string.wear_move_up), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            if (waitingIndex in 0 until waiting.lastIndex) {
                item {
                    FilledTonalButton(
                        onClick = { moveWaiting(1) },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(Icons.Rounded.ArrowDownward, null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        },
                        label = { Text(stringResource(R.string.wear_move_down), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            if (queue.mayDuplicate && item.canDuplicate) {
                item {
                    FilledTonalButton(
                        onClick = {
                            send {
                                val res = controller.queueCall(WearQueueOp.DUPLICATE, mapOf("itemId" to item.id))
                                val added = res["created"].asIntOrNull() ?: 0
                                val skipped = res["skipped"].asIntOrNull() ?: 0
                                when {
                                    added == 0 -> throw IllegalStateException(context.getString(R.string.queue_duplicate_none))
                                    skipped > 0 -> context.getString(R.string.queue_duplicate_skipped, added, skipped)
                                    else -> context.resources.getQuantityString(R.plurals.queue_duplicate_added, added, added)
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        },
                        label = { Text(stringResource(R.string.queue_duplicate), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            item {
                val (labelRes, icon) = when (removal) {
                    QueueRemoval.CANCEL -> R.string.queue_cancel to Icons.Rounded.Stop
                    QueueRemoval.STOP_PRINT -> R.string.queue_stop to Icons.Rounded.Stop
                    QueueRemoval.STOP_ABANDONED, QueueRemoval.DELETE -> R.string.queue_remove to Icons.Rounded.DeleteOutline
                }
                val runRemove = {
                    val op = when (removal) {
                        QueueRemoval.CANCEL -> WearQueueOp.CANCEL
                        QueueRemoval.STOP_PRINT, QueueRemoval.STOP_ABANDONED -> WearQueueOp.STOP
                        QueueRemoval.DELETE -> WearQueueOp.DELETE
                    }
                    send(popOnSuccess = true) {
                        controller.queueCall(op, mapOf("itemId" to item.id))
                        when (removal) {
                            QueueRemoval.STOP_PRINT -> context.getString(R.string.queue_stopped)
                            QueueRemoval.STOP_ABANDONED, QueueRemoval.DELETE -> context.getString(R.string.queue_removed)
                            QueueRemoval.CANCEL -> null
                        }
                    }
                }
                Button(
                    onClick = {
                        if (removal == QueueRemoval.CANCEL) {
                            runRemove()
                        } else {
                            val stopping = removal == QueueRemoval.STOP_PRINT
                            onConfirm(
                                WearConfirmRequest(
                                    icon = icon,
                                    title = context.getString(if (stopping) R.string.queue_stop_title else R.string.queue_remove_stopped_title),
                                    body = context.getString(if (stopping) R.string.queue_stop_body else R.string.queue_remove_stopped_body),
                                    destructive = true,
                                    onConfirm = runRemove,
                                ),
                            )
                        }
                    },
                    enabled = !busy,
                    colors = destructiveButtonColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(icon, null, modifier = Modifier.size(ButtonDefaults.IconSize)) },
                    label = { Text(stringResource(labelRes), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        WearBusyOverlay(visible = busy)
    }
}

@Composable
fun QueueHistoryScreen(
    controller: WearFleetController,
    onConfirm: (WearConfirmRequest) -> Unit,
    onFeedback: (WearFeedback) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    var limit by remember { mutableIntStateOf(20) }
    var history by remember { mutableStateOf<WearHistory?>(null) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var busy by remember { mutableStateOf(false) }

    suspend fun load(reqLimit: Int) {
        runCatching { WearHistory.fromMap(controller.queueCall(WearQueueOp.HISTORY, mapOf("limit" to reqLimit))) }
            .onSuccess {
                history = it
                error = null
            }
            .onFailure {
                if (history == null) error = it
                else onFeedback(WearFeedback(formatQueueError(context, it), isError = true))
            }
    }

    LaunchedEffect(limit) { load(limit) }

    val data = history
    if (data == null) {
        val err = error
        if (err != null) {
            WearCenterMessage(
                text = formatQueueError(context, err),
                actionLabel = stringResource(R.string.retry),
                onAction = { scope.launch { load(limit) } },
            )
        } else {
            WearCenterLoading()
        }
        return
    }

    val scheme = MaterialTheme.colorScheme
    Box(modifier = Modifier.fillMaxSize()) {
        WearListScreen(
            state = listState,
            edgeButton = {
                EdgeButton(
                    onClick = { scope.launch { load(limit) } },
                    enabled = !busy,
                    buttonSize = EdgeButtonSize.Small,
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = stringResource(R.string.wear_refresh))
                }
            },
        ) { spec ->
            item { WearSectionHeader(title = stringResource(R.string.queue_history), spec = spec) }
            if (data.items.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.queue_history_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .transformedHeight(this, spec),
                    )
                }
            }
            items(data.items, key = { it.id }) { item ->
                val (statusLabel, color) = when (item.statusKind) {
                    QueueItemStatusKind.COMPLETED -> stringResource(R.string.print_log_status_completed) to scheme.primary
                    QueueItemStatusKind.FAILED -> stringResource(R.string.print_log_status_failed) to WearStatusColors.faultInk
                    QueueItemStatusKind.SKIPPED -> stringResource(R.string.print_log_status_skipped) to WearStatusColors.paused
                    QueueItemStatusKind.CANCELLED -> stringResource(R.string.print_log_status_cancelled) to scheme.onSurfaceVariant
                    else -> item.status to scheme.onSurfaceVariant
                }
                val removable = item.id in data.removable
                val secondary = listOfNotNull(statusLabel, item.printerName).joinToString(" · ")
                FilledTonalButton(
                    onClick = {
                        if (!removable || busy) return@FilledTonalButton
                        onConfirm(
                            WearConfirmRequest(
                                icon = Icons.Rounded.DeleteOutline,
                                title = context.getString(R.string.queue_history_remove_title),
                                body = context.getString(R.string.queue_history_remove_message, item.displayName),
                                destructive = true,
                                onConfirm = {
                                    busy = true
                                    scope.launch {
                                        runCatching {
                                            val res = controller.queueCall(WearQueueOp.DELETE, mapOf("itemId" to item.id))
                                            load(limit)
                                            if (res["deleted"] == false) context.getString(R.string.queue_history_kept_for_order)
                                            else context.getString(R.string.queue_history_removed)
                                        }.onSuccess { onFeedback(WearFeedback(it, isError = false)) }
                                            .onFailure { onFeedback(WearFeedback(formatQueueError(context, it), isError = true)) }
                                        busy = false
                                    }
                                },
                            ),
                        )
                    },
                    enabled = removable && !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = { Text(secondary, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            if (data.items.size < data.total) {
                item {
                    OutlinedButton(
                        onClick = { limit += 20 },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(stringResource(R.string.queue_history_show_more), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            if (data.mayClear && data.items.isNotEmpty()) {
                item { Spacer(modifier = Modifier.height(6.dp)) }
                item {
                    Button(
                        onClick = {
                            val total = data.total
                            onConfirm(
                                WearConfirmRequest(
                                    icon = Icons.Rounded.DeleteOutline,
                                    title = context.getString(R.string.queue_history_clear_title),
                                    body = context.resources.getQuantityString(R.plurals.queue_history_clear_message, total, total),
                                    destructive = true,
                                    onConfirm = {
                                        busy = true
                                        scope.launch {
                                            runCatching {
                                                val res = controller.queueCall(WearQueueOp.CLEAR_HISTORY)
                                                val cleared = res["cleared"].asIntOrNull() ?: 0
                                                val kept = res["kept"].asIntOrNull() ?: 0
                                                load(limit)
                                                val msg = context.resources.getQuantityString(R.plurals.queue_history_cleared, cleared, cleared)
                                                if (kept > 0) "$msg ${context.getString(R.string.queue_history_kept_for_orders, kept)}" else msg
                                            }.onSuccess { onFeedback(WearFeedback(it, isError = false)) }
                                                .onFailure { onFeedback(WearFeedback(formatQueueError(context, it), isError = true)) }
                                            busy = false
                                        }
                                    },
                                ),
                            )
                        },
                        enabled = !busy,
                        colors = destructiveButtonColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(stringResource(R.string.queue_history_clear), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        }
        WearBusyOverlay(visible = busy)
    }
}

@Composable
fun QueuePrinterPickerScreen(
    slicedFor: String?,
    controller: WearFleetController,
    appState: WearAppState,
    onPicked: (Int) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val scheme = MaterialTheme.colorScheme
    val fleet = appState.fleet.drawableFleet
    val free = fleet?.printers?.filter {
        it.status?.isPrinting != true && it.status?.isPaused != true
    }.orEmpty()

    WearListScreen(state = listState) { spec ->
        item { WearSectionHeader(title = stringResource(R.string.pick_printer_title), spec = spec) }
        if (fleet == null || fleet.stale) {
            item {
                Text(
                    text = stringResource(R.string.wear_waiting_for_state),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                )
            }
        } else if (free.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.queue_no_free_printers),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                )
            }
        } else {
            items(free, key = { it.printer.id }) { p ->
                val ok = FilamentMapping.isGcodeCompatible(slicedFor, p.printer.model)
                val state = classifyPrinter(p.status, controller.hmsCatalog::describe)
                FilledTonalButton(
                    onClick = { onPicked(p.printer.id) },
                    enabled = ok,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    label = { Text(p.printer.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    secondaryLabel = {
                        Text(
                            text = if (ok) stringResource(state.labelRes()) else stringResource(R.string.wear_printer_other_model),
                            color = if (ok) state.colorIn(scheme) else scheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}

@Composable
fun QueueMappingScreen(
    itemId: Int,
    printerId: Int,
    forStart: Boolean,
    controller: WearFleetController,
    appState: WearAppState,
    flow: QueueFlowState,
    onPickSlot: (slotId: Int) -> Unit,
    onConfirmMapping: (List<Int>) -> Unit,
    onFeedback: (WearFeedback) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    var error by remember { mutableStateOf<Throwable?>(null) }
    var rereading by remember { mutableStateOf(false) }
    var fromSlicer by remember(itemId, printerId) { mutableStateOf(emptyList<Int>()) }

    suspend fun loadMapping(reseed: Boolean) {
        runCatching {
            WearMappingData.fromMap(
                controller.queueCall(WearQueueOp.MAPPING, mapOf("itemId" to itemId, "printerId" to printerId)),
            )
        }.onSuccess { data ->
            flow.mappingKey = itemId to printerId
            flow.mappingData = data
            if (reseed) {
                flow.manualPicks.clear()
                flow.manualPicks.putAll(FilamentMapping.manualPicksFrom(data.item?.amsMapping))
                fromSlicer = emptyList()
            }
            error = null
        }.onFailure {
            if (flow.mappingData == null) error = it
            else onFeedback(WearFeedback(formatQueueError(context, it), isError = true))
        }
    }

    LaunchedEffect(itemId, printerId) {
        val sameKey = flow.mappingKey == (itemId to printerId) && flow.mappingData != null
        if (!sameKey) {
            flow.mappingData = null
            loadMapping(reseed = true)
        }
    }

    val data = flow.mappingData
    if (data == null || flow.mappingKey != (itemId to printerId)) {
        val err = error
        if (err != null) {
            WearCenterMessage(
                text = formatQueueError(context, err),
                actionLabel = stringResource(R.string.retry),
                onAction = { scope.launch { loadMapping(reseed = true) } },
            )
        } else {
            WearCenterLoading()
        }
        return
    }

    val loaded = remember(data) { FilamentMapping.buildLoadedFilaments(data.status) }
    val comparisons = FilamentMapping.compare(
        requirements = data.requirements,
        loaded = loaded,
        manual = flow.manualPicks,
        inventoryGrams = data.inventoryGrams,
        preferLowest = data.preferLowest,
    )
    val result = if (loaded.isEmpty()) emptyList() else FilamentMapping.buildAmsMapping(comparisons).orEmpty()
    val scheme = MaterialTheme.colorScheme
    val (summary, summaryColor) = when {
        comparisons.any { it.status == FilamentMatch.MISMATCH } ->
            stringResource(R.string.mapping_status_type_not_found) to WearStatusColors.faultInk
        comparisons.any { it.status == FilamentMatch.TYPE_ONLY } ->
            stringResource(R.string.mapping_status_color_mismatch) to WearStatusColors.paused
        else -> stringResource(R.string.mapping_status_ready) to scheme.primary
    }
    val printerName = appState.fleet.drawableFleet?.byId(printerId)?.printer?.name.orEmpty()
    val confirmLabel = stringResource(if (forStart) R.string.queue_start else R.string.fm_save)

    WearListScreen(
        state = listState,
        edgeButton = {
            EdgeButton(
                onClick = { onConfirmMapping(result) },
                buttonSize = EdgeButtonSize.Small,
            ) {
                Text(confirmLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    ) { spec ->
        item { WearSectionHeader(title = stringResource(R.string.queue_filament_mapping), spec = spec) }
        if (comparisons.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.mapping_no_slots),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                )
            }
        } else {
            item {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelMedium,
                    color = summaryColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp)
                        .transformedHeight(this, spec),
                )
            }
            if (loaded.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.mapping_no_ams, printerName),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).transformedHeight(this, spec),
                    )
                }
            }
            items(comparisons, key = { it.requirement.slotId }) { c ->
                val req = c.requirement
                val pick = c.loaded
                val name = req.trayInfoIdx?.let { data.filamentNames[it] } ?: req.type.orEmpty()
                val grams = req.usedGrams?.let { stringResource(R.string.inventory_usage_weight, it.roundToInt().toString()) }
                val title = listOfNotNull(name.takeIf { it.isNotEmpty() }, grams).joinToString(" · ")
                val needsColor = FilamentMapping.colorName(data, req.color, req.type)
                val usesLabel = if (pick == null) {
                    stringResource(R.string.mapping_pick_tray)
                } else {
                    "${FilamentMapping.slotLabel(pick)} · ${FilamentMapping.colorName(data, pick.color, pick.type)}"
                }
                val warningColor = when (c.status) {
                    FilamentMatch.MISMATCH -> WearStatusColors.faultInk
                    FilamentMatch.TYPE_ONLY -> WearStatusColors.paused
                    FilamentMatch.MATCH -> null
                }
                val changeable = loaded.isNotEmpty() && req.slotId > 0
                Card(
                    onClick = {
                        if (!changeable) return@Card
                        flow.loadedForPicker = loaded
                        flow.pickerWantedHex = FilamentMapping.normalizeHex(req.color)
                        flow.pickerCurrentTrayId = pick?.globalTrayId
                        onPickSlot(req.slotId)
                    },
                    enabled = changeable,
                    border = warningColor?.let { BorderStroke(1.dp, it.copy(alpha = 0.7f)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                ) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(modifier = Modifier.height(2.dp))
                    ColorSwatchLine(
                        hex = req.color,
                        text = "${stringResource(R.string.mapping_needs_short)} $needsColor",
                    )
                    ColorSwatchLine(
                        hex = pick?.color,
                        text = usesLabel,
                    )
                    if (c.isManual) {
                        Text(stringResource(R.string.mapping_manual), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                    when (c.status) {
                        FilamentMatch.MISMATCH -> Text(
                            stringResource(R.string.mapping_type_not_loaded),
                            style = MaterialTheme.typography.bodySmall,
                            color = WearStatusColors.faultInk,
                        )
                        FilamentMatch.TYPE_ONLY -> Text(
                            stringResource(
                                R.string.mapping_same_type_other_color,
                                needsColor,
                                FilamentMapping.colorName(data, pick?.color, pick?.type),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = WearStatusColors.paused,
                        )
                        FilamentMatch.MATCH -> Unit
                    }
                }
            }
            val slicer = data.slicerMapping
            if (!slicer.isNullOrEmpty()) {
                item {
                    OutlinedButton(
                        onClick = {
                            if (fromSlicer.isNotEmpty()) {
                                fromSlicer.forEach { flow.manualPicks.remove(it) }
                                fromSlicer = emptyList()
                            } else {
                                val applied = ArrayList<Int>()
                                slicer.forEachIndexed { i, global ->
                                    if (global >= 0) {
                                        flow.manualPicks[i + 1] = global
                                        applied.add(i + 1)
                                    }
                                }
                                fromSlicer = applied
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                if (fromSlicer.isEmpty()) Icons.Rounded.AutoFixHigh else Icons.Rounded.Check,
                                null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = { Text(stringResource(R.string.mapping_use_slicer), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            item {
                OutlinedButton(
                    onClick = {
                        if (rereading) return@OutlinedButton
                        rereading = true
                        scope.launch {
                            runCatching { controller.queueCall(WearQueueOp.REREAD_AMS, mapOf("printerId" to printerId)) }
                            delay(500L)
                            loadMapping(reseed = false)
                            rereading = false
                        }
                    },
                    enabled = !rereading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(ButtonDefaults.IconSize)) },
                    label = { Text(stringResource(R.string.mapping_re_read), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
    }
}

@Composable
private fun ColorSwatchLine(hex: String?, text: String) {
    val argb = FilamentMapping.colorArgbOrNull(hex)
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (argb != null) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(argb)),
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SlotPickerScreen(
    slotId: Int,
    flow: QueueFlowState,
    onPicked: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val scheme = MaterialTheme.colorScheme
    val data = flow.mappingData
    val loaded = flow.loadedForPicker
    val wanted = flow.pickerWantedHex
    val current = flow.pickerCurrentTrayId

    WearListScreen(state = listState) { spec ->
        item { WearSectionHeader(title = stringResource(R.string.mapping_pick_tray), spec = spec) }
        item {
            OutlinedButton(
                onClick = {
                    flow.manualPicks.remove(slotId)
                    onPicked()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, spec)
                    .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(spec),
                label = { Text(stringResource(R.string.mapping_auto), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
        items(loaded, key = { it.globalTrayId }) { f ->
            val argb = FilamentMapping.colorArgbOrNull(f.color)
            val colorText = if (data != null) FilamentMapping.colorName(data, f.color, f.type) else f.color
            val grams = data?.inventoryGrams?.get(f.globalTrayId)
                ?.let { stringResource(R.string.inventory_remaining, it.roundToInt().toString()) }
            val exact = wanted.isNotEmpty() && FilamentMapping.colorsEqual(f.color, wanted)
            val secondary = listOfNotNull(
                colorText,
                grams,
                if (exact) stringResource(R.string.mapping_exact_color) else null,
            ).joinToString(" · ")
            val isSelected = f.globalTrayId == current
            OutlinedButton(
                onClick = {
                    flow.manualPicks[slotId] = f.globalTrayId
                    onPicked()
                },
                enabled = !f.blocked,
                border = if (isSelected) BorderStroke(1.dp, scheme.primary) else ButtonDefaults.outlinedButtonBorder(enabled = !f.blocked),
                modifier = Modifier
                    .fillMaxWidth()
                    .transformedHeight(this, spec)
                    .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                transformation = SurfaceTransformation(spec),
                icon = if (argb != null) {
                    {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(Color(argb)),
                        )
                    }
                } else null,
                label = {
                    Text(
                        "${FilamentMapping.slotLabel(f)} · ${f.traySubBrands.ifEmpty { f.type }}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                secondaryLabel = {
                    Text(
                        secondary,
                        color = if (exact) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}
