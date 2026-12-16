import 'dart:async';

import 'package:flutter/foundation.dart' show visibleForTesting;
import 'package:flutter/services.dart';

/// Broadcast stream of Wear OS rotating crown / bezel scroll deltas in logical
/// dp (positive = scroll down, negative = scroll up).
///
/// Backed by a single shared platform [EventChannel] subscription so pushing a
/// nested route or dialog onto the navigator (which mounts a second
/// [WearScrollView]) never cancels or replaces the native sink for the screen
/// underneath.
Stream<double> get wearRotaryEvents =>
    wearRotaryEventsOverride ?? _sharedStream;

/// Test hook allowing widget tests to inject synthetic crown scroll deltas.
@visibleForTesting
Stream<double>? wearRotaryEventsOverride;

const _channel = EventChannel('tech.printbuddy.mobile/wear_rotary');

StreamSubscription<Object?>? _nativeSub;
final StreamController<double> _controller = StreamController<double>.broadcast(
  onListen: _attach,
  onCancel: _detach,
);

Stream<double> get _sharedStream => _controller.stream;

void _attach() {
  if (_nativeSub != null) return;
  try {
    _nativeSub = _channel.receiveBroadcastStream().listen(
      (event) {
        if (event is num && event.isFinite) {
          _controller.add(event.toDouble());
        }
      },
      // Non-Wear hosts and unit tests without a platform handler raise
      // MissingPluginException; ignore quietly so scrolling degrades cleanly.
      onError: (_, _) {},
      cancelOnError: false,
    );
  } on MissingPluginException {
    _nativeSub = null;
  }
}

void _detach() {
  final sub = _nativeSub;
  _nativeSub = null;
  if (sub != null) {
    unawaited(sub.cancel().catchError((Object _) {}));
  }
}
