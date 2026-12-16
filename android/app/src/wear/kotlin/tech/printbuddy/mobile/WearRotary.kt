package tech.printbuddy.mobile

import android.app.Activity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.core.view.ViewConfigurationCompat
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.EventChannel

private const val WEAR_ROTARY_CHANNEL = "tech.printbuddy.mobile/wear_rotary"

// Default scroll distance per unit rotary tick when ViewConfiguration reports
// none (matches Android Wear's standard 64 dp vertical scroll factor).
private const val FALLBACK_SCROLL_DP = 64f

// Boost raw ViewConfiguration vertical scroll factor so high-resolution watch
// crowns (e.g. Pixel Watch) traverse roughly one list row per natural roll
// without requiring repetitive tiny twists.
private const val ROTARY_SCROLL_MULTIPLIER = 2.2f

@Volatile
private var rotarySink: EventChannel.EventSink? = null

/**
 * Streams Wear OS rotating crown / bezel scroll deltas (in logical dp,
 * positive = scroll down) to Flutter's [WearScrollView].
 *
 * Intercepted in [MainActivity.dispatchGenericMotionEvent] before `FlutterView`
 * can swallow or discard `SOURCE_ROTARY_ENCODER` motion events.
 */
fun FlutterEngine.serveWearRotary() {
    EventChannel(dartExecutor.binaryMessenger, WEAR_ROTARY_CHANNEL).setStreamHandler(
        object : EventChannel.StreamHandler {
            override fun onListen(arguments: Any?, events: EventChannel.EventSink) {
                rotarySink = events
            }

            override fun onCancel(arguments: Any?) {
                rotarySink = null
            }
        },
    )
}

/**
 * Releases the channel handler and sink when an activity detaches from the
 * long-lived watch engine (`docs/wear-os.md`).
 */
fun FlutterEngine.releaseWearRotary() {
    rotarySink = null
    EventChannel(dartExecutor.binaryMessenger, WEAR_ROTARY_CHANNEL).setStreamHandler(null)
}

/**
 * Forwards `SOURCE_ROTARY_ENCODER` `ACTION_SCROLL` events to the active Dart
 * listener. Returns `true` when consumed so `FlutterView` does not double-handle
 * the same event.
 */
fun dispatchWearRotary(activity: Activity, event: MotionEvent): Boolean {
    if (event.action != MotionEvent.ACTION_SCROLL ||
        !event.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)
    ) {
        return false
    }
    val sink = rotarySink ?: return false
    var axis = event.getAxisValue(MotionEvent.AXIS_SCROLL)
    for (i in 0 until event.historySize) {
        axis += event.getHistoricalAxisValue(MotionEvent.AXIS_SCROLL, i)
    }
    if (axis == 0f) return false
    val density = activity.resources.displayMetrics.density.coerceAtLeast(1f)
    val factor = ViewConfigurationCompat.getScaledVerticalScrollFactor(
        ViewConfiguration.get(activity),
        activity,
    )
    val scale = if (factor > 0f) factor else FALLBACK_SCROLL_DP * density
    // Android's AXIS_SCROLL is positive for scroll-up and negative for
    // scroll-down; negate to match Flutter ScrollController's positive-down
    // pixel offset and convert physical px to logical dp.
    val logicalDelta = (-axis * scale * ROTARY_SCROLL_MULTIPLIER / density).toDouble()
    sink.success(logicalDelta)
    return true
}
