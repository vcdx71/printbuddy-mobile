package tech.printbuddy.mobile

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.printbuddy.mobile.phone.PrintbuddyPhoneApp
import tech.printbuddy.mobile.phone.bg.NotificationHelper
import tech.printbuddy.mobile.phone.data.store.ThemeMode
import tech.printbuddy.mobile.phone.ui.shell.AppRoot

class MainActivity : ComponentActivity() {
    private var pendingPrinterId by mutableStateOf<Int?>(null)
    private var pendingSharedImport by mutableStateOf<SharedImportPayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            pendingPrinterId = extractPrinterId(intent)
            pendingSharedImport = SharedImportRelay.consume(this, intent)
        }

        val container = PrintbuddyPhoneApp.from(this).container

        setContent {
            val settings by container.settings.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }

            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        AndroidColor.TRANSPARENT,
                        AndroidColor.TRANSPARENT,
                    ) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(
                        DEFAULT_LIGHT_SCRIM,
                        DEFAULT_DARK_SCRIM,
                    ) { darkTheme },
                )
                onDispose {}
            }

            AppRoot(
                container = container,
                pendingPrinterId = pendingPrinterId,
                onConsumePendingPrinter = { pendingPrinterId = null },
                pendingSharedImport = pendingSharedImport,
                onConsumePendingSharedImport = { pendingSharedImport = null },
                onExit = ::finish,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractPrinterId(intent)?.let { pendingPrinterId = it }
        SharedImportRelay.consume(this, intent)?.let { pendingSharedImport = it }
    }

    private fun extractPrinterId(intent: Intent?): Int? {
        if (intent == null || !intent.hasExtra(NotificationHelper.EXTRA_PRINTER_ID)) return null
        val id = intent.getIntExtra(NotificationHelper.EXTRA_PRINTER_ID, -1)
        return id.takeIf { it > 0 }
    }

    companion object {
        private val DEFAULT_LIGHT_SCRIM = AndroidColor.argb(0xe6, 0xFF, 0xFF, 0xFF)
        private val DEFAULT_DARK_SCRIM = AndroidColor.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
