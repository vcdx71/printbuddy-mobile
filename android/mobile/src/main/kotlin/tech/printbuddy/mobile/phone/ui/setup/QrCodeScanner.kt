package tech.printbuddy.mobile.phone.ui.setup

import android.content.Context
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Outcome of launching Google Play Services' QR code scanner. */
sealed interface QrScanOutcome {
    data class Scanned(val rawValue: String) : QrScanOutcome {
        override fun toString(): String = "QrScanOutcome.Scanned(len=${rawValue.length})"
    }

    data object Cancelled : QrScanOutcome

    data class Unavailable(val message: String) : QrScanOutcome
}

/**
 * Launches Google Play Services' managed QR code scanner (`FORMAT_QR_CODE`
 * only). Requires no `CAMERA` permission and bundles no ML models in the APK.
 */
object QrCodeScanner {
    suspend fun scanQrCode(context: Context): QrScanOutcome {
        return try {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAutoZoom()
                .build()
            val scanner = GmsBarcodeScanning.getClient(context, options)
            val barcode = scanner.startScan().await()
            val raw = barcode.rawValue?.trim()
            if (raw.isNullOrEmpty()) {
                QrScanOutcome.Unavailable("The scanned QR code did not contain readable text.")
            } else {
                QrScanOutcome.Scanned(raw)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: MlKitException) {
            when (e.errorCode) {
                MlKitException.CODE_SCANNER_CANCELLED -> QrScanOutcome.Cancelled
                MlKitException.CODE_SCANNER_UNAVAILABLE,
                MlKitException.CODE_SCANNER_APP_NAME_UNAVAILABLE,
                -> QrScanOutcome.Unavailable(
                    "QR scanner requires Google Play Services. You can also scan the pairing QR with your Camera app or enter the server address manually.",
                )
                MlKitException.CODE_SCANNER_PIPELINE_INITIALIZATION_ERROR,
                MlKitException.CODE_SCANNER_TASK_IN_PROGRESS,
                -> QrScanOutcome.Unavailable(
                    "QR scanner is still initializing. Try again in a moment, or scan with your Camera app.",
                )
                else -> QrScanOutcome.Unavailable(
                    "Could not scan QR code. You can also scan with your Camera app or enter the server address manually.",
                )
            }
        } catch (_: Throwable) {
            QrScanOutcome.Unavailable(
                "QR scanner is not available on this device. Scan the QR with your Camera app or enter the server address manually.",
            )
        }
    }
}
