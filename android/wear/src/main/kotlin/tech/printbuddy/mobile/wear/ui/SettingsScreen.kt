package tech.printbuddy.mobile.wear.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.BuildConfig
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.wear.state.WearAppState
import tech.printbuddy.mobile.wear.state.WearFleetController

@Composable
fun SettingsScreen(
    controller: WearFleetController,
    appState: WearAppState,
    onPop: () -> Unit,
    onConfirm: (WearConfirmRequest) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    var busy by remember { mutableStateOf(false) }

    val profile = appState.profile
    val offered = appState.pendingOffer

    LaunchedEffect(profile?.baseUrl) {
        controller.loadServerVersion()
    }

    WearListScreen(state = listState) { spec ->
        item { WearSectionHeader(title = stringResource(R.string.wear_settings_title), spec = spec) }
        if (profile != null) {
            item {
                Text(
                    text = stringResource(R.string.wear_current_server),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                )
            }
            item {
                Text(
                    text = profile.displayName,
                    style = MaterialTheme.typography.bodyMedium,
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
        }
        if (busy) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
            }
        } else {
            if (offered != null && !offered.isSameServerAs(profile)) {
                item {
                    Text(
                        text = stringResource(R.string.wear_from_phone_waiting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp).transformedHeight(this, spec),
                    )
                }
                item {
                    Button(
                        onClick = {
                            busy = true
                            scope.launch {
                                runCatching { controller.adoptConfig(offered) }
                                    .onSuccess { onPop() }
                                busy = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                        transformation = SurfaceTransformation(spec),
                        icon = { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(ButtonDefaults.IconSize)) },
                        label = { Text(stringResource(R.string.wear_from_phone_use), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
            item {
                FilledTonalButton(
                    onClick = {
                        onConfirm(
                            WearConfirmRequest(
                                icon = Icons.Rounded.SwapHoriz,
                                title = context.getString(R.string.change_server_question),
                                body = profile?.displayName,
                                destructive = true,
                                onConfirm = {
                                    busy = true
                                    scope.launch {
                                        controller.clearServer()
                                        busy = false
                                        onPop()
                                    }
                                },
                            ),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
                    transformation = SurfaceTransformation(spec),
                    icon = { Icon(Icons.Rounded.SwapHoriz, null, modifier = Modifier.size(ButtonDefaults.IconSize)) },
                    label = { Text(stringResource(R.string.change_server), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            item {
                Text(
                    text = stringResource(R.string.change_server_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .transformedHeight(this, spec),
                )
            }
        }
        item { Spacer(modifier = Modifier.height(6.dp)) }
        item {
            val serverText = when {
                !appState.serverVersionLoaded -> stringResource(R.string.server_version_label, "…")
                appState.serverVersion != null -> stringResource(R.string.server_version_label, appState.serverVersion)
                else -> stringResource(R.string.server_version_unknown)
            }
            Text(
                text = "${stringResource(R.string.app_version_label, BuildConfig.VERSION_NAME)}\n$serverText",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .transformedHeight(this, spec),
            )
        }
    }
}
