package tech.printbuddy.mobile.phone.ui.printers

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.ui.common.CameraHttpException
import tech.printbuddy.mobile.phone.ui.common.PhoneCameraViewer

@Composable
fun PrinterCameraScreen(
    session: Session,
    printerId: Int,
    printerName: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = remember(printerId, printerName) {
        printerName.trim().ifEmpty { "Printer #$printerId" }
    }

    PhoneCameraViewer(
        title = title,
        streamCamera = { onFrame ->
            try {
                session.api.streamCamera(printerId) { frame -> onFrame(frame) }
            } catch (e: ApiException) {
                throw e.toCameraException()
            }
        },
        fetchSnapshot = {
            try {
                session.api.fetchCameraSnapshot(printerId)
            } catch (e: ApiException) {
                throw e.toCameraException()
            }
        },
        onClose = onBack,
        onAuthRefresh = {
            session.api.invalidateCameraToken()
            session.api.cameraStreamToken(forceRefresh = true)
        },
        modifier = modifier,
    )
}

private fun ApiException.toCameraException(): Exception = when {
    isUnauthorized -> CameraHttpException(401, detail)
    isForbidden -> CameraHttpException(403, detail)
    statusCode != null -> CameraHttpException(statusCode, detail)
    else -> this
}
