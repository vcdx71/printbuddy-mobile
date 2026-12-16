package tech.printbuddy.mobile.wear.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shop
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.wear.data.AuthMode
import tech.printbuddy.mobile.wear.data.WatchConfig
import tech.printbuddy.mobile.wear.state.WearAppState
import tech.printbuddy.mobile.wear.state.WearFleetController

@Composable
fun SetupScreen(
    controller: WearFleetController,
    appState: WearAppState,
    onFeedback: (WearFeedback) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    var busy by remember { mutableStateOf(false) }
    var phoneEmpty by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val offer = appState.pendingOffer
    LaunchedEffect(Unit) {
        controller.refreshPhoneAppInstalled()
    }
    LaunchedEffect(offer != null) {
        errorText = null
        listState.scrollToItem(0)
    }

    WearListScreen(state = listState) { spec ->
        item {
            WearSectionHeader(title = stringResource(R.string.app_name), spec = spec)
        }
        if (offer != null) {
            item {
                Text(
                    text = stringResource(R.string.wear_from_phone),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .transformedHeight(this, spec),
                )
            }
            item {
                Text(
                    text = offer.profile.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .transformedHeight(this, spec),
                )
            }
            item {
                val authLabel = when (offer.profile.authMode) {
                    AuthMode.API_KEY -> stringResource(R.string.wear_auth_key)
                    AuthMode.JWT -> stringResource(R.string.wear_auth_login)
                    AuthMode.NONE -> stringResource(R.string.wear_auth_none)
                }
                Text(
                    text = authLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                )
            }
            errorText?.let { err ->
                item {
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                            .transformedHeight(this, spec),
                    )
                }
            }
            item {
                if (busy) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                } else {
                    Button(
                        onClick = {
                            if (busy) return@Button
                            busy = true
                            errorText = null
                            scope.launch {
                                runCatching { controller.adoptConfig(offer) }
                                    .onFailure { errorText = formatActionError(context, it) }
                                busy = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.wear_from_phone_use),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
            item {
                OutlinedButton(
                    onClick = { controller.dismissOffer() },
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    label = {
                        Text(
                            text = stringResource(R.string.wear_from_phone_later),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        } else {
            item {
                Text(
                    text = stringResource(R.string.wear_setup_phone_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .transformedHeight(this, spec),
                )
            }
            item {
                Text(
                    text = stringResource(R.string.wear_setup_phone_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .transformedHeight(this, spec),
                )
            }
            if (phoneEmpty || errorText != null) {
                item {
                    Text(
                        text = errorText ?: stringResource(R.string.wear_setup_phone_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .transformedHeight(this, spec),
                    )
                }
            }
            item {
                if (busy) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { CircularProgressIndicator() }
                } else {
                    Button(
                        onClick = {
                            if (busy) return@Button
                            busy = true
                            phoneEmpty = false
                            errorText = null
                            scope.launch {
                                runCatching { controller.checkPhoneForConfig() }
                                    .onSuccess { found: WatchConfig? -> phoneEmpty = found == null }
                                    .onFailure { errorText = formatActionError(context, it) }
                                busy = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.PhoneAndroid,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.wear_setup_phone_check),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
            if (appState.phoneHasApp == false) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                }
                item {
                    Text(
                        text = stringResource(R.string.wear_phone_app_missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .transformedHeight(this, spec),
                    )
                }
                item {
                    FilledTonalButton(
                        onClick = {
                            if (busy) return@FilledTonalButton
                            busy = true
                            scope.launch {
                                val opened = controller.openPhoneStore()
                                busy = false
                                onFeedback(
                                    WearFeedback(
                                        message = context.getString(
                                            if (opened) R.string.wear_phone_app_opened
                                            else R.string.wear_phone_app_open_failed,
                                        ),
                                        isError = !opened,
                                    ),
                                )
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Shop,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.wear_phone_app_install),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                    )
                }
            }
            item {
                OutlinedButton(
                    onClick = {
                        errorText = null
                        controller.startDemo()
                    },
                    enabled = !busy,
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
                            text = stringResource(R.string.wear_setup_demo),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}
