package tech.printbuddy.mobile.wear.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.wear.data.WatchThemeConfig
import tech.printbuddy.mobile.wear.data.WearQueueOp
import tech.printbuddy.mobile.wear.state.WearFleetController
import tech.printbuddy.mobile.wear.state.drawableFleet

@Serializable
sealed interface WearRoute : NavKey {
    @Serializable data object Setup : WearRoute
    @Serializable data object Home : WearRoute
    @Serializable data class PrinterControl(val printerId: Int) : WearRoute
    @Serializable data class Camera(val printerId: Int, val printerName: String) : WearRoute
    @Serializable data object Queue : WearRoute
    @Serializable data class QueueJob(val itemId: Int) : WearRoute
    @Serializable data object QueueHistory : WearRoute
    @Serializable data class QueuePrinterPicker(val itemId: Int, val slicedFor: String? = null) : WearRoute
    @Serializable data class QueueMapping(val itemId: Int, val printerId: Int, val forStart: Boolean) : WearRoute
    @Serializable data class SlotPicker(val slotId: Int) : WearRoute
    @Serializable data object Settings : WearRoute
}

@Composable
fun PrintbuddyWearRoot(
    controller: WearFleetController,
    onRequestNotificationPermission: () -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val appState by controller.state.collectAsStateWithLifecycle()
    val queueFlow = remember { QueueFlowState() }
    var confirmRequest by remember { mutableStateOf<WearConfirmRequest?>(null) }
    var feedback by remember { mutableStateOf<WearFeedback?>(null) }
    var busyOverlay by remember { mutableStateOf(false) }

    val hasProfile = appState.profile != null
    val backStack = rememberNavBackStack(if (hasProfile) WearRoute.Home else WearRoute.Setup)

    LaunchedEffect(hasProfile, appState.profile?.baseUrl) {
        queueFlow.reset()
        val desiredRoot = if (hasProfile) WearRoute.Home else WearRoute.Setup
        if (backStack.firstOrNull() != desiredRoot) {
            backStack.clear()
            backStack.add(desiredRoot)
        }
    }

    fun pop() {
        if (backStack.size > 1) {
            backStack.removeAt(backStack.lastIndex)
        } else {
            onExit()
        }
    }

    fun startJobWithMapping(itemId: Int, printerId: Int, mapping: List<Int>) {
        val fleet = controller.state.value.fleet.drawableFleet
        val target = fleet?.byId(printerId)
        val gateEnabled = target?.printer?.requirePlateClear
            ?: (if (fleet?.stale == false) fleet.plateGate else null)
            ?: (queueFlow.queue?.plateGate == true)
        val clearFirst = target?.status?.awaitingPlateClear == true &&
            target.status.isJobActive != true &&
            gateEnabled
        val runStart = {
            busyOverlay = true
            scope.launch {
                runCatching {
                    if (clearFirst) controller.clearPlate(printerId)
                    val args = buildMap<String, Any?> {
                        put("itemId", itemId)
                        put("printerId", printerId)
                        if (mapping.isNotEmpty()) put("mapping", mapping)
                    }
                    controller.queueCall(WearQueueOp.START, args)
                    queueFlow.refresh(controller)
                }.onSuccess {
                    // Return to Queue screen (drop Mapping / Picker / Job).
                    while (backStack.size > 1 && backStack.last() != WearRoute.Queue) {
                        backStack.removeAt(backStack.lastIndex)
                    }
                    feedback = WearFeedback(context.getString(R.string.queue_print_started), isError = false)
                }.onFailure {
                    feedback = WearFeedback(formatQueueError(context, it), isError = true)
                }
                busyOverlay = false
            }
        }
        if (clearFirst) {
            confirmRequest = WearConfirmRequest(
                icon = Icons.Rounded.CleaningServices,
                title = context.getString(R.string.plate_clear_title),
                body = context.getString(R.string.plate_clear_body),
                destructive = false,
                onConfirm = { runStart() },
            )
        } else {
            runStart()
        }
    }

    PrintbuddyWearTheme(config = appState.theme) {
        AppScaffold {
            NavDisplay(
                backStack = backStack,
                onBack = ::pop,
                sceneStrategies = listOf(rememberSwipeDismissableSceneStrategy()),
                entryProvider = entryProvider {
                    entry<WearRoute.Setup> {
                        SetupScreen(
                            controller = controller,
                            appState = appState,
                            onFeedback = { feedback = it },
                        )
                    }
                    entry<WearRoute.Home> {
                        HomeScreen(
                            controller = controller,
                            appState = appState,
                            onRequestNotificationPermission = onRequestNotificationPermission,
                            onOpenPrinter = { id -> backStack.add(WearRoute.PrinterControl(id)) },
                            onOpenCamera = { id, name -> backStack.add(WearRoute.Camera(id, name)) },
                            onOpenQueue = { backStack.add(WearRoute.Queue) },
                            onOpenSettings = { backStack.add(WearRoute.Settings) },
                            onConfirm = { confirmRequest = it },
                            onFeedback = { feedback = it },
                        )
                    }
                    entry<WearRoute.PrinterControl> { key ->
                        PrinterControlScreen(
                            printerId = key.printerId,
                            showSettings = false,
                            controller = controller,
                            appState = appState,
                            onOpenCamera = { id, name -> backStack.add(WearRoute.Camera(id, name)) },
                            onOpenQueue = { backStack.add(WearRoute.Queue) },
                            onOpenSettings = { backStack.add(WearRoute.Settings) },
                            onConfirm = { confirmRequest = it },
                            onFeedback = { feedback = it },
                        )
                    }
                    entry<WearRoute.Camera> { key ->
                        CameraScreen(
                            printerId = key.printerId,
                            printerName = key.printerName,
                            controller = controller,
                            appState = appState,
                            onFeedback = { feedback = it },
                        )
                    }
                    entry<WearRoute.Queue> {
                        QueueScreen(
                            controller = controller,
                            flow = queueFlow,
                            onOpenJob = { id -> backStack.add(WearRoute.QueueJob(id)) },
                            onOpenHistory = { backStack.add(WearRoute.QueueHistory) },
                            onConfirm = { confirmRequest = it },
                            onFeedback = { feedback = it },
                        )
                    }
                    entry<WearRoute.QueueJob> { key ->
                        QueueJobScreen(
                            itemId = key.itemId,
                            controller = controller,
                            appState = appState,
                            flow = queueFlow,
                            onPickPrinter = { id, slicedFor ->
                                backStack.add(WearRoute.QueuePrinterPicker(id, slicedFor))
                            },
                            onOpenMapping = { id, pid, forStart ->
                                backStack.add(WearRoute.QueueMapping(id, pid, forStart))
                            },
                            onPop = ::pop,
                            onConfirm = { confirmRequest = it },
                            onFeedback = { feedback = it },
                        )
                    }
                    entry<WearRoute.QueueHistory> {
                        QueueHistoryScreen(
                            controller = controller,
                            onConfirm = { confirmRequest = it },
                            onFeedback = { feedback = it },
                        )
                    }
                    entry<WearRoute.QueuePrinterPicker> { key ->
                        QueuePrinterPickerScreen(
                            slicedFor = key.slicedFor,
                            controller = controller,
                            appState = appState,
                            onPicked = { printerId ->
                                val claims = key.itemId in (queueFlow.queue?.claims ?: emptySet())
                                pop()
                                if (claims) {
                                    startJobWithMapping(key.itemId, printerId, emptyList())
                                } else {
                                    backStack.add(WearRoute.QueueMapping(key.itemId, printerId, forStart = true))
                                }
                            },
                        )
                    }
                    entry<WearRoute.QueueMapping> { key ->
                        QueueMappingScreen(
                            itemId = key.itemId,
                            printerId = key.printerId,
                            forStart = key.forStart,
                            controller = controller,
                            appState = appState,
                            flow = queueFlow,
                            onPickSlot = { slotId -> backStack.add(WearRoute.SlotPicker(slotId)) },
                            onConfirmMapping = { mapping ->
                                if (key.forStart) {
                                    startJobWithMapping(key.itemId, key.printerId, mapping)
                                } else if (mapping.isNotEmpty()) {
                                    busyOverlay = true
                                    scope.launch {
                                        runCatching {
                                            controller.queueCall(
                                                WearQueueOp.SAVE_MAPPING,
                                                mapOf("itemId" to key.itemId, "mapping" to mapping),
                                            )
                                            queueFlow.refresh(controller)
                                        }.onSuccess {
                                            pop()
                                            feedback = WearFeedback(context.getString(R.string.mapping_saved), isError = false)
                                        }.onFailure {
                                            feedback = WearFeedback(formatQueueError(context, it), isError = true)
                                        }
                                        busyOverlay = false
                                    }
                                } else {
                                    pop()
                                }
                            },
                            onFeedback = { feedback = it },
                        )
                    }
                    entry<WearRoute.SlotPicker> { key ->
                        SlotPickerScreen(
                            slotId = key.slotId,
                            flow = queueFlow,
                            onPicked = ::pop,
                        )
                    }
                    entry<WearRoute.Settings> {
                        SettingsScreen(
                            controller = controller,
                            appState = appState,
                            onPop = ::pop,
                            onConfirm = { confirmRequest = it },
                        )
                    }
                },
            )
            WearBusyOverlay(visible = busyOverlay)
            WearConfirmDialog(
                request = confirmRequest,
                onDismiss = { confirmRequest = null },
            )
            WearFeedbackHost(
                feedback = feedback,
                onDismiss = { feedback = null },
            )
        }
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun EmptyStatePreview() {
    PrintbuddyWearTheme(config = WatchThemeConfig()) {
        AppScaffold {
            WearCenterMessage(text = "No printers", actionLabel = "Retry", onAction = {})
        }
    }
}
