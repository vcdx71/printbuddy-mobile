import 'package:bambuddy_mobile/core/models/announcement.dart';
import 'package:bambuddy_mobile/features/about/about_screen.dart';
import 'package:bambuddy_mobile/features/announcements/announcements_providers.dart';
import 'package:bambuddy_mobile/features/announcements/announcements_screen.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:package_info_plus/package_info_plus.dart';

import '../helpers.dart';
import 'a11y_harness.dart';

/// Rendered contrast and touch targets for About, the announcements inbox and
/// the bug report (`lib/features/bug_report` is only the wiring; the screens are
/// `app_report_ui`'s, drawn here in this app's theme and consent lines).
/// About: the screen and the licence page behind its last row. Announcements:
/// the demo inbox, an opened item with its link, the folded-away "earlier" part,
/// all three levels, the empty inbox and a failed load. Bug report: the three
/// kinds, the recording view and the review of a finished log. Not covered: the
/// recording bar (`RecordingBannerScaffold` wraps the whole app, so it is
/// measured on top of no screen of this slice), the card offering a log salvaged
/// from a crash and the relay's send states (queued, sending, failed), which
/// need a session left on disk and a scripted sender this app does not own.
void main() {
  setUpAll(
    () => PackageInfo.setMockInitialValues(
      appName: 'bambuddy',
      packageName: 'tech.printbuddy.mobile',
      version: '0.17.0',
      buildNumber: '2029000',
      buildSignature: '',
    ),
  );

  _about();
  _announcements();
}

void _about() {
  a11ySurface(
    'about',
    home: () => const AboutScreen(),
    shows: find.text(pl.aboutLicenseHeader.toUpperCase()),
  );

  a11ySurface(
    'about, licence page',
    home: () => const AboutScreen(),
    arrange: (tester) async {
      await tester.tap(byLogId('about.licenses'));
      await settle(tester);
    },
    shows: find.text(pl.bgServiceTitle),
  );
}

void _announcements() {
  a11ySurface(
    'announcements',
    home: () => const AnnouncementsScreen(),
    shows: find.byType(AnnouncementTile),
  );

  a11ySurface(
    'announcements, item opened',
    home: () => const AnnouncementsScreen(),
    arrange: (tester) async {
      await tester.tap(byLogId('announcements.item').first);
      await settle(tester);
    },
    shows: find.text(pl.announcementsReadMore),
  );

  a11ySurface(
    'announcements, earlier opened',
    home: () => const AnnouncementsScreen(),
    arrange: (tester) async {
      await tester.tap(byLogId('announcements.earlier'));
      await settle(tester);
    },
    shows: find.text(pl.announcementLevelInfo),
  );

  // Critical is the one level the demo inbox never carries.
  a11ySurface(
    'announcements, every level',
    demo: false,
    overrides: [
      noServerProfileOverride,
      announcementsProvider.overrideWith(
        () => _Inbox(
          AnnouncementFeed(
            visible: true,
            items: [
              for (final level in AnnouncementLevel.values)
                _announcement(level.name, level),
            ],
          ),
        ),
      ),
    ],
    home: () => const AnnouncementsScreen(),
    shows: find.text(pl.announcementLevelCritical),
  );

  a11ySurface(
    'announcements, empty inbox',
    demo: false,
    overrides: [
      noServerProfileOverride,
      announcementsProvider.overrideWith(
        () => _Inbox(const AnnouncementFeed(visible: true)),
      ),
    ],
    home: () => const AnnouncementsScreen(),
    shows: find.text(pl.announcementsEmpty),
  );

  a11ySurface(
    'announcements, load failed',
    demo: false,
    overrides: [
      noServerProfileOverride,
      announcementsProvider.overrideWith(() => _Inbox(null)),
    ],
    home: () => const AnnouncementsScreen(),
    shows: find.text(pl.retry),
  );
}

Announcement _announcement(String id, AnnouncementLevel level) => Announcement(
  id: id,
  level: level,
  texts: {
    'en': AnnouncementText(title: 'A $id message', body: 'What it says.'),
  },
  publishedAt: DateTime(2026, 10, 1),
);

/// The inbox standing still on [_feed], or failing when it is null.
class _Inbox extends AnnouncementsNotifier {
  _Inbox(this._feed);

  final AnnouncementFeed? _feed;

  @override
  Future<AnnouncementFeed> build() async =>
      _feed ?? (throw StateError('inbox unavailable'));
}
