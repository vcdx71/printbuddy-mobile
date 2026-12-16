package tech.printbuddy.mobile

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import tech.printbuddy.mobile.wear.PrintbuddyWearApp
import tech.printbuddy.mobile.wear.ui.PrintbuddyWearRoot

class MainActivity : ComponentActivity() {
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before super.onCreate so the branded 48 dp icon on black stays
        // visible until the first Compose frame (Play WO-V15).
        installSplashScreen()
        super.onCreate(savedInstanceState)

        val controller = (application as PrintbuddyWearApp).controller
        setContent {
            PrintbuddyWearRoot(
                controller = controller,
                onRequestNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        !WearOngoingService.notificationsAllowed(this)
                    ) {
                        requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onExit = { finish() },
            )
        }
    }
}
