package tech.printbuddy.mobile.wear.ui

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonColors
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.ConfirmationDialog
import androidx.wear.compose.material3.ConfirmationDialogDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.wear.data.EmptyQueueException
import tech.printbuddy.mobile.wear.data.QueueItem
import tech.printbuddy.mobile.wear.data.WearHttpException
import tech.printbuddy.mobile.wear.data.WearRelayRemoteError
import tech.printbuddy.mobile.wear.data.WearRelayTimeout
import tech.printbuddy.mobile.wear.data.WearRelayUnreachable
import tech.printbuddy.mobile.wear.data.WearState
import androidx.compose.foundation.border

@Composable
fun WearListScreen(
    modifier: Modifier = Modifier,
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    dimmed: Boolean = false,
    edgeButton: (@Composable () -> Unit)? = null,
    content: TransformingLazyColumnScope.(TransformationSpec) -> Unit,
) {
    val transformationSpec = rememberTransformationSpec()
    val scrollIndicator: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
        if (!LocalScrollCaptureInProgress.current) {
            ScrollIndicator(
                state = state,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
    val listBody: @Composable androidx.compose.foundation.layout.BoxScope.(androidx.compose.foundation.layout.PaddingValues) -> Unit = { contentPadding ->
        TransformingLazyColumn(
            state = state,
            contentPadding = contentPadding,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (dimmed) 0.55f else 1f),
        ) {
            content(transformationSpec)
        }
    }
    if (edgeButton != null) {
        ScreenScaffold(
            modifier = modifier.fillMaxSize(),
            scrollState = state,
            scrollIndicator = scrollIndicator,
            edgeButton = {
                Box(
                    modifier = Modifier.scrollable(
                        state = state,
                        orientation = Orientation.Vertical,
                        reverseDirection = true,
                        overscrollEffect = rememberOverscrollEffect(),
                    ),
                ) {
                    edgeButton()
                }
            },
            content = listBody,
        )
    } else {
        ScreenScaffold(
            modifier = modifier.fillMaxSize(),
            scrollState = state,
            scrollIndicator = scrollIndicator,
            content = listBody,
        )
    }
}

@Composable
fun TransformingLazyColumnItemScope.WearSectionHeader(
    title: String,
    spec: TransformationSpec,
) {
    ListHeader(
        modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, spec)
            .minimumVerticalContentPadding(
                ListHeaderDefaults.minimumTopListContentPadding,
                ListHeaderDefaults.minimumBottomListContentPadding,
            ),
        transformation = SurfaceTransformation(spec),
    ) {
        Text(
            text = title,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun WearCenterLoading() {
    ScreenScaffold {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }
}

@Composable
fun WearCenterMessage(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val state = rememberTransformingLazyColumnState()
    WearListScreen(
        state = state,
        edgeButton = if (actionLabel != null && onAction != null) {
            {
                EdgeButton(
                    onClick = onAction,
                    buttonSize = EdgeButtonSize.Small,
                ) {
                    Text(actionLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        } else null,
    ) { spec ->
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 20.dp)
                    .transformedHeight(this, spec),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun WearStatusPill(state: WearState, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val accent = state.colorIn(scheme)
    val label = stringResource(state.labelRes())
    Box(
        modifier = modifier
            .background(accent.copy(alpha = 0.16f), RoundedCornerShape(50))
            .border(BorderStroke(1.dp, accent.copy(alpha = 0.55f)), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun destructiveButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = WearStatusColors.destructiveContainer,
    contentColor = WearStatusColors.onDestructiveContainer,
    secondaryContentColor = WearStatusColors.onDestructiveContainer.copy(alpha = 0.85f),
    iconColor = WearStatusColors.onDestructiveContainer,
)

@Composable
fun WearBusyOverlay(visible: Boolean) {
    if (!visible) return
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f)),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

data class WearConfirmRequest(
    val icon: ImageVector,
    val title: String,
    val body: String? = null,
    val destructive: Boolean = true,
    val onConfirm: () -> Unit,
)

@Composable
fun WearConfirmDialog(
    request: WearConfirmRequest?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        visible = request != null,
        onDismissRequest = onDismiss,
        icon = {
            if (request != null) {
                Icon(
                    imageVector = request.icon,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp),
                    tint = if (request.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                )
            }
        },
        title = {
            Text(
                text = request?.title.orEmpty(),
                textAlign = TextAlign.Center,
            )
        },
        text = request?.body?.let { body ->
            {
                Text(
                    text = body,
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(
                onClick = {
                    val action = request?.onConfirm
                    onDismiss()
                    action?.invoke()
                },
                colors = if (request?.destructive == true) {
                    IconButtonDefaults.filledIconButtonColors(
                        containerColor = WearStatusColors.destructiveContainer,
                        contentColor = WearStatusColors.onDestructiveContainer,
                    )
                } else {
                    IconButtonDefaults.filledIconButtonColors()
                },
            )
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onClick = onDismiss)
        },
    )
}

data class WearFeedback(val message: String, val isError: Boolean)

@Composable
fun WearFeedbackHost(
    feedback: WearFeedback?,
    onDismiss: () -> Unit,
) {
    ConfirmationDialog(
        visible = feedback != null && !feedback.isError,
        onDismissRequest = onDismiss,
        colors = ConfirmationDialogDefaults.successColors(),
        text = {
            Text(
                text = feedback?.message.orEmpty(),
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Icon(
            imageVector = Icons.Rounded.CheckCircle,
            contentDescription = null,
            modifier = Modifier.size(ConfirmationDialogDefaults.SmallIconSize),
        )
    }
    ConfirmationDialog(
        visible = feedback != null && feedback.isError,
        onDismissRequest = onDismiss,
        colors = ConfirmationDialogDefaults.failureColors(),
        text = {
            Text(
                text = feedback?.message.orEmpty(),
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        },
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(ConfirmationDialogDefaults.SmallIconSize),
        )
    }
}

fun WearState.labelRes(): Int = when (this) {
    WearState.OFFLINE -> R.string.widget_status_offline
    WearState.PRINTING -> R.string.widget_status_printing
    WearState.PAUSED -> R.string.widget_status_paused
    WearState.FINISHED -> R.string.widget_status_finished
    WearState.ERROR -> R.string.widget_status_error
    WearState.IDLE -> R.string.widget_status_idle
}

fun formatDurationMinutes(context: Context, totalMinutes: Int?): String {
    if (totalMinutes == null || totalMinutes <= 0) return ""
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return when {
        hours > 0 && mins > 0 -> context.getString(R.string.duration_hours_minutes, hours, mins)
        hours > 0 -> context.getString(R.string.duration_hours, hours)
        else -> context.getString(R.string.duration_minutes, mins)
    }
}

fun formatQueueJobLine(context: Context, item: QueueItem): String {
    val target = item.printerName
        ?: item.targetModel?.let { "Any $it" }
        ?: context.getString(R.string.wear_any_printer)
    val duration = item.printTimeSeconds?.let { formatDurationMinutes(context, it / 60) }
    return if (!duration.isNullOrEmpty()) "$target · $duration" else target
}

fun formatActionError(context: Context, error: Throwable): String {
    if (error is EmptyQueueException) return context.getString(R.string.wear_nothing_queued_here)
    if (error is WearRelayUnreachable) return context.getString(R.string.wear_phone_unreachable)
    if (error is WearRelayTimeout) return context.getString(R.string.wear_phone_no_response)
    if (error is WearRelayRemoteError) {
        if (error.code == "forbidden") {
            return error.reason?.let { context.getString(R.string.err_forbidden_detail, it) }
                ?: context.getString(R.string.err_forbidden)
        }
        return error.reason?.take(96) ?: context.getString(R.string.ctrl_failed)
    }
    if (error is WearHttpException) {
        if (error.statusCode == 403) {
            return error.detail?.let { context.getString(R.string.err_forbidden_detail, it) }
                ?: context.getString(R.string.err_forbidden)
        }
        return error.detail?.take(96) ?: context.getString(R.string.ctrl_failed)
    }
    val raw = error.message?.trim().orEmpty()
    return if (raw.isEmpty()) context.getString(R.string.ctrl_failed) else raw.take(96)
}

fun formatQueueError(context: Context, error: Throwable): String {
    val detail = when (error) {
        is WearRelayRemoteError -> error.reason
        is WearHttpException -> error.detail
        else -> null
    }?.lowercase()
    if (detail != null) {
        val statusPhrases = listOf(
            "cannot cancel item with status",
            "can only stop items that are printing",
            "cannot delete item that is currently printing",
            "can only update pending items",
            "can only start pending items",
        )
        if (statusPhrases.any { it in detail }) {
            return context.getString(R.string.queue_removal_status_changed)
        }
        if ("cost center is required when billing is enabled" in detail) {
            return context.getString(R.string.queue_billing_use_web)
        }
        if ("estimated cost is required for cost center prints" in detail) {
            return context.getString(R.string.queue_billing_estimate_required)
        }
        if ("cost center is inactive" in detail) {
            return context.getString(R.string.queue_billing_cost_center_inactive)
        }
        if ("cannot print with this" in detail && "cost center" in detail) {
            return context.getString(R.string.queue_billing_cost_center_no_access)
        }
        if ("exceeds available cost center budget" in detail) {
            return context.getString(R.string.queue_billing_budget_exceeded)
        }
        if ("waits for review" in detail) {
            return context.getString(R.string.queue_awaiting_review_refused)
        }
    }
    return formatActionError(context, error)
}
