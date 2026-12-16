package tech.printbuddy.mobile

import android.app.Activity
import android.view.MotionEvent
import io.flutter.embedding.engine.FlutterEngine

// No-op twin: only the watch flavor handles Wear OS rotary crown input.
// See the same file in `src/wear`.
fun FlutterEngine.serveWearRotary() = Unit

fun FlutterEngine.releaseWearRotary() = Unit

fun dispatchWearRotary(activity: Activity, event: MotionEvent): Boolean = false
