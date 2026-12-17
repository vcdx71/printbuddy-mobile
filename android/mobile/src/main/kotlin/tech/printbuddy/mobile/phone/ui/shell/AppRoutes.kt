package tech.printbuddy.mobile.phone.ui.shell

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Navigation 3 route keys for the signed-in Printbuddy phone shell. */
@Serializable
sealed interface PhoneRoute : NavKey {
    @Serializable data object Printers : PhoneRoute
    @Serializable data object Queue : PhoneRoute
    @Serializable data object Archive : PhoneRoute
    @Serializable data object Inventory : PhoneRoute
    @Serializable data object Files : PhoneRoute

    @Serializable data class PrinterDetail(val printerId: Int) : PhoneRoute
    @Serializable data class PrinterCamera(val printerId: Int, val printerName: String) : PhoneRoute
    @Serializable data class PrinterFiles(val printerId: Int, val printerName: String) : PhoneRoute
    @Serializable data class QueueMapping(val itemId: Int) : PhoneRoute
    @Serializable data class ArchiveDetail(val archiveId: Int) : PhoneRoute
    @Serializable data object OfdBrowser : PhoneRoute
    @Serializable data object LibraryTrash : PhoneRoute
    @Serializable data object GyroidVault : PhoneRoute
    @Serializable data object WebImport : PhoneRoute
    @Serializable data object Projects : PhoneRoute
    @Serializable data class ProjectDetail(val projectId: Int) : PhoneRoute
    @Serializable data object Maintenance : PhoneRoute
    @Serializable data object Stats : PhoneRoute
    @Serializable data object AppSettings : PhoneRoute
    @Serializable data object AppNotifications : PhoneRoute
    @Serializable data object ServerSettings : PhoneRoute
    @Serializable data object ServerNotifications : PhoneRoute
    @Serializable data object About : PhoneRoute
}

internal fun PhoneRoute.isTopLevel(): Boolean = when (this) {
    PhoneRoute.Printers,
    PhoneRoute.Queue,
    PhoneRoute.Archive,
    PhoneRoute.Inventory,
    PhoneRoute.Files,
    -> true
    else -> false
}
