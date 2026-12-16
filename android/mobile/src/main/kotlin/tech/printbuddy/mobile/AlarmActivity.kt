package tech.printbuddy.mobile

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.lang.ref.WeakReference
import tech.printbuddy.mobile.phone.ui.theme.PrintbuddyPhoneTheme

/**
 * Full-screen alarm activity displayed over the lock screen.
 *
 * Intentionally isolated from [MainActivity] (`singleInstance`, `excludeFromRecents`,
 * empty `taskAffinity` distinct from [MainActivity]'s default affinity) and deliberately
 * does not dismiss the keyguard or expose any navigation into the main app. Pressing Back
 * closes the view while leaving the alarm ringing until dismissed or timed out.
 */
class AlarmActivity : ComponentActivity() {
    private var intentStopLabel by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        wakeOverLockScreen()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        intentStopLabel = intent?.getStringExtra(PrintAlarm.EXTRA_STOP)
        PrintAlarm.screen = WeakReference(this)

        setContent {
            // Always dark: alarms commonly fire at night on a waking lock screen.
            PrintbuddyPhoneTheme(darkTheme = true) {
                val alarms by PrintAlarm.activeAlarms.collectAsStateWithLifecycle()
                val stopLabel = alarms.firstOrNull()?.stopLabel?.takeIf { it.isNotBlank() }
                    ?: intentStopLabel?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.alarm_stop)
                AlarmScreen(
                    alarms = alarms,
                    stopLabel = stopLabel,
                    onDismiss = { PrintAlarm.stopAll(this@AlarmActivity) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intentStopLabel = intent.getStringExtra(PrintAlarm.EXTRA_STOP)
        // A later alarm can reach this activity after the display turned back off.
        wakeOverLockScreen()
    }

    override fun onResume() {
        super.onResume()
        PrintAlarm.stopExpired(this)
        if (!PrintAlarm.isRinging()) finish()
    }

    override fun onDestroy() {
        if (PrintAlarm.screen?.get() === this) PrintAlarm.screen = null
        super.onDestroy()
    }

    private fun wakeOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Composable
private fun AlarmScreen(
    alarms: List<PrintAlarm.ActiveAlarm>,
    stopLabel: String,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        if (alarms.isEmpty()) return@Surface
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Alarm,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp),
            )
            alarms.forEachIndexed { index, alarm ->
                if (index > 0) {
                    Spacer(modifier = Modifier.height(20.dp))
                    HorizontalDivider(
                        modifier = Modifier.fillMaxWidth(0.5f),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
                AlarmEntry(alarm = alarm)
            }
            Spacer(modifier = Modifier.height(40.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp),
            ) {
                Text(
                    text = stopLabel,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun AlarmEntry(alarm: PrintAlarm.ActiveAlarm) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (alarm.printer.isNotBlank()) {
            Text(
                text = alarm.printer,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
        }
        Text(
            text = alarm.title,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        if (alarm.body.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = alarm.body,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
