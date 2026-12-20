#!/usr/bin/env python3
"""Verify native Kotlin/Compose `:wear` and `:mobile` APKs and Play screenshots.

Guards packaging invariants that unit tests cannot observe:
1. Neither APK ships a Flutter runtime (`assets/flutter_assets/`, `libflutter.so`,
   or `libapp.so`).
2. Both APKs include the HMS error catalog (`assets/hms/print_errors_en.json`).
3. `:wear` declares `MainActivity`, `WearOngoingService`,
   `android.hardware.type.watch`, and `com.google.android.wearable.standalone=false`,
   and omits phone-only / legacy startup components.
4. `:mobile` declares its core activity, alarm, foreground service, Wear relay,
   and widget components, omits disallowed permissions, and retains the
   `printbuddy_phone_app` Wear capability string after R8 resource shrinking.
5. Store screenshots (optional `--screenshots`) meet Play dimensions and the
   Wear OS 1:1 aspect ratio requirement (WO-G5).

Usage:
    python3 tool/check_wear_apk.py build/wear/outputs/apk/release/wear-release.apk \\
        --mobile build/mobile/outputs/apk/release/mobile-release.apk \\
        --screenshots docs/store-assets/screenshots
"""

from __future__ import annotations

import argparse
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

FLUTTER_ASSETS_PREFIX = "assets/flutter_assets/"
FLUTTER_LIBS = ("/libflutter.so", "/libapp.so")
PNG_SIG = b"\x89PNG\r\n\x1a\n"

REQUIRED_ASSETS = [
    "assets/hms/print_errors_en.json",
]

WEAR_FORBIDDEN_COMPONENTS = [
    "com.google.mlkit.common.internal.MlKitInitProvider",
    "com.google.mlkit.common.internal.MlKitComponentDiscoveryService",
    "net.nfet.flutter.printing.PrintFileProvider",
    "dev.fluttercommunity.plus.share.ShareFileProvider",
    "io.flutter.plugins.imagepicker.ImagePickerFileProvider",
    "androidx.glance.appwidget.GlanceRemoteViewsService",
    "androidx.glance.appwidget.action.ActionCallbackBroadcastReceiver",
    "androidx.camera.core.impl.MetadataHolderService",
    "androidx.core.widget.RemoteViewsCompatService",
    "com.google.android.play.core.common.PlayCoreDialogWrapperActivity",
    "com.pravera.flutter_foreground_task.service.ForegroundService",
    "com.pravera.flutter_foreground_task.service.RebootReceiver",
    "tech.printbuddy.mobile.PrintbuddyWidgetProvider",
    "tech.printbuddy.mobile.PrintbuddyMultiWidgetProvider",
    "tech.printbuddy.mobile.phone.bg.PrintMonitorService",
    "tech.printbuddy.mobile.phone.wear.PhoneWearRelayListenerService",
    "tech.printbuddy.mobile.wear.WearRelayListenerService",
    "tech.printbuddy.mobile.AlarmActivity",
    "tech.printbuddy.mobile.AlarmStopReceiver",
    "tech.printbuddy.mobile.PackageReplacedReceiver",
    "tech.printbuddy.mobile.ShareImportActivity",
]

WEAR_REQUIRED_COMPONENTS = [
    "tech.printbuddy.mobile.MainActivity",
    "tech.printbuddy.mobile.WearOngoingService",
]

MOBILE_REQUIRED_COMPONENTS = [
    "tech.printbuddy.mobile.MainActivity",
    "tech.printbuddy.mobile.ShareImportActivity",
    "tech.printbuddy.mobile.AlarmActivity",
    "tech.printbuddy.mobile.AlarmStopReceiver",
    "tech.printbuddy.mobile.PackageReplacedReceiver",
    "tech.printbuddy.mobile.PrintbuddyWidgetProvider",
    "tech.printbuddy.mobile.PrintbuddyMultiWidgetProvider",
    "tech.printbuddy.mobile.phone.bg.PrintMonitorService",
    "tech.printbuddy.mobile.phone.wear.PhoneWearRelayListenerService",
]

MOBILE_FORBIDDEN_PERMISSIONS = [
    "WAKE_LOCK",
    "RECEIVE_BOOT_COMPLETED",
    "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
    "VIBRATE",
    "CAMERA",
    "CHANGE_WIFI_MULTICAST_STATE",
]

WEAR_FORBIDDEN_PERMISSIONS = [
    "CAMERA",
    "NFC",
]

WEAR_CAPABILITY = "printbuddy_phone_app"

MOBILE_REQUIRED_DEX_INIT_CLASSES = [
    "Lcom/google/mlkit/common/internal/CommonComponentRegistrar;",
    "Lcom/google/mlkit/vision/common/internal/VisionCommonRegistrar;",
]


class Failure(Exception):
    """One assertion that did not hold, worded for the console."""


def entries(apk: Path) -> list[str]:
    with zipfile.ZipFile(apk) as z:
        return z.namelist()


def aapt2() -> str:
    direct = shutil.which("aapt2")
    if direct:
        return direct
    candidates: list[Path] = []
    for env_var in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        val = os.environ.get(env_var)
        if val:
            candidates.append(Path(val))
    candidates.extend([
        Path.home() / "Library" / "Android" / "sdk",
        Path.home() / "Android" / "Sdk",
    ])
    for root in candidates:
        build_tools = root / "build-tools"
        if not build_tools.is_dir():
            continue
        for version in sorted(build_tools.iterdir(), reverse=True):
            candidate = version / "aapt2"
            if candidate.is_file():
                return str(candidate)
    raise Failure(
        "aapt2 not found — set ANDROID_HOME, or put it on PATH, so manifest "
        "and resource checks can run"
    )


def run_aapt2(*args: str) -> str:
    out = subprocess.run([aapt2(), *args], capture_output=True, text=True)
    if out.returncode != 0:
        raise Failure(f"aapt2 {' '.join(args)} failed:\n{out.stderr.strip()}")
    return out.stdout


def dexdump() -> str:
    direct = shutil.which("dexdump")
    if direct:
        return direct
    aapt = Path(aapt2())
    sibling = aapt.parent / "dexdump"
    if sibling.is_file():
        return str(sibling)
    raise Failure("dexdump not found alongside aapt2")


def assert_dex_no_arg_constructors(apk: Path, descriptors: list[str]) -> None:
    """Verify reflective ML Kit ComponentRegistrars retained <init>()V under R8."""
    remaining = set(descriptors)
    with tempfile.TemporaryDirectory() as tmpdir:
        with zipfile.ZipFile(apk) as z:
            dex_names = [n for n in z.namelist() if re.fullmatch(r"classes\d*\.dex", n)]
            for name in dex_names:
                if not remaining:
                    break
                raw_dex = z.read(name)
                candidates = [d for d in remaining if d.encode("ascii") in raw_dex]
                if not candidates:
                    continue
                dex_path = Path(tmpdir) / name
                dex_path.write_bytes(raw_dex)
                out = subprocess.run(
                    [dexdump(), str(dex_path)],
                    capture_output=True,
                    text=True,
                    encoding="utf-8",
                    errors="replace",
                )
                if out.returncode != 0:
                    raise Failure(f"dexdump failed on {name}:\n{out.stderr.strip()}")
                text = out.stdout
                for desc in candidates:
                    marker = f"Class descriptor  : '{desc}'"
                    idx = text.find(marker)
                    if idx < 0:
                        continue
                    next_class = text.find("Class descriptor  : '", idx + len(marker))
                    section = text[idx:] if next_class < 0 else text[idx:next_class]
                    if re.search(r"name\s*:\s*'<init>'\s*\n\s*type\s*:\s*'\(\)V'", section):
                        remaining.remove(desc)
        if remaining:
            raise Failure(
                "mobile DEX lost reflective <init>()V constructor under R8 (check proguard-rules.pro):\n  "
                + "\n  ".join(sorted(remaining))
            )


def dump_manifest(apk: Path) -> str:
    return run_aapt2("dump", "xmltree", "--file", "AndroidManifest.xml", str(apk))


def assert_no_flutter(label: str, names: list[str]) -> None:
    flutter_assets = [n for n in names if n.startswith(FLUTTER_ASSETS_PREFIX)]
    if flutter_assets:
        raise Failure(
            f"{label} APK unexpectedly contains {len(flutter_assets)} "
            f"files under {FLUTTER_ASSETS_PREFIX}"
        )
    flutter_libs = sorted(n for n in names if n.endswith(FLUTTER_LIBS))
    if flutter_libs:
        raise Failure(
            f"{label} APK unexpectedly contains Flutter runtime libraries:\n  "
            + "\n  ".join(flutter_libs)
        )


def assert_required_assets(label: str, names: list[str]) -> None:
    name_set = set(names)
    missing = [a for a in REQUIRED_ASSETS if a not in name_set]
    if missing:
        raise Failure(f"{label} APK is missing required assets: {missing}")


def check_wear(apk: Path) -> list[str]:
    names = entries(apk)
    assert_no_flutter("wear", names)
    assert_required_assets("wear", names)

    manifest = dump_manifest(apk)
    present = [c for c in WEAR_FORBIDDEN_COMPONENTS if f'"{c}"' in manifest]
    if present:
        raise Failure(
            "forbidden components declared in wear manifest "
            "(check android/wear/src/main/AndroidManifest.xml):\n  "
            + "\n  ".join(present)
        )
    absent = [c for c in WEAR_REQUIRED_COMPONENTS if f'"{c}"' not in manifest]
    if absent:
        raise Failure(f"wear manifest is missing required components: {absent}")
    if '"android.hardware.type.watch"' not in manifest:
        raise Failure("wear manifest is missing android.hardware.type.watch feature")
    if not re.search(
        r'"com\.google\.android\.wearable\.standalone"[^\n]*\n\s*A:\s*'
        r"http://schemas\.android\.com/apk/res/android:value\(0x[0-9a-f]+\)=false",
        manifest,
    ):
        raise Failure(
            "wear manifest must declare com.google.android.wearable.standalone=false"
        )
    if '"android.intent.action.SEND"' in manifest:
        raise Failure("wear manifest must not declare ACTION_SEND share target (phone only)")
    bad_wear_perms = [
        p for p in WEAR_FORBIDDEN_PERMISSIONS if f'"android.permission.{p}"' in manifest
    ]
    if bad_wear_perms:
        raise Failure(
            "wear manifest declares disallowed phone-only permissions:\n  "
            + "\n  ".join(bad_wear_perms)
        )

    size_mib = apk.stat().st_size / (1024 * 1024)
    return [
        f"wear: native APK ({size_mib:.2f} MiB), no Flutter runtime, HMS catalog present",
        f"wear manifest: {len(WEAR_FORBIDDEN_COMPONENTS)} forbidden components absent, "
        "watch feature & standalone=false present",
    ]


def check_mobile(apk: Path) -> list[str]:
    names = entries(apk)
    assert_no_flutter("mobile", names)
    assert_required_assets("mobile", names)

    manifest = dump_manifest(apk)
    absent = [c for c in MOBILE_REQUIRED_COMPONENTS if f'"{c}"' not in manifest]
    if absent:
        raise Failure(f"mobile manifest is missing required components: {absent}")

    bad_perms = [
        p
        for p in MOBILE_FORBIDDEN_PERMISSIONS
        if f'"android.permission.{p}"' in manifest
    ]
    if bad_perms:
        raise Failure(
            "mobile manifest declares disallowed permissions:\n  "
            + "\n  ".join(bad_perms)
        )

    resources = run_aapt2("dump", "resources", str(apk))
    if f'"{WEAR_CAPABILITY}"' not in resources:
        raise Failure(
            f"mobile APK lost Wear capability {WEAR_CAPABILITY!r} "
            "(check android/mobile/src/main/res/raw/keep.xml)"
        )

    assert_dex_no_arg_constructors(apk, MOBILE_REQUIRED_DEX_INIT_CLASSES)

    size_mib = apk.stat().st_size / (1024 * 1024)
    return [
        f"mobile: native APK ({size_mib:.2f} MiB), no Flutter runtime, HMS catalog present",
        f"mobile manifest: {len(MOBILE_REQUIRED_COMPONENTS)} required components present, "
        f"{len(MOBILE_FORBIDDEN_PERMISSIONS)} disallowed permissions absent, "
        f"capability {WEAR_CAPABILITY!r} preserved",
    ]


def png_size(path: Path) -> tuple[int, int]:
    data = path.read_bytes()
    if len(data) < 24 or data[:8] != PNG_SIG:
        raise Failure(f"not a valid PNG: {path}")
    return struct.unpack(">II", data[16:24])


def check_screenshots(root: Path) -> list[str]:
    if not root.is_dir():
        raise Failure(f"screenshots directory not found: {root}")
    all_pngs = sorted(root.rglob("*.png"))
    if not all_pngs:
        raise Failure(f"no PNG screenshots found under {root}")
    wear_dir = root / "wear"
    wear_pngs = sorted(wear_dir.rglob("*.png")) if wear_dir.is_dir() else []
    if not wear_pngs:
        raise Failure(f"no Wear OS screenshots found under {wear_dir}")

    for path in wear_pngs:
        w, h = png_size(path)
        if w != h:
            raise Failure(f"Wear OS screenshot must be 1:1 (WO-G5): {path} is {w}x{h}")

    for path in all_pngs:
        w, h = png_size(path)
        short, long = (w, h) if w < h else (h, w)
        if short < 320 or long > 3840 or long > 2 * short:
            raise Failure(
                f"screenshot violates Play dimensions (320-3840 px, ratio <= 2:1): "
                f"{path} is {w}x{h}"
            )

    return [
        f"screenshots: {len(all_pngs)} PNGs valid ({len(wear_pngs)} square Wear OS)"
    ]


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("wear_apk", type=Path, help="path to the :wear APK")
    parser.add_argument("--mobile", type=Path, help="path to the :mobile APK")
    parser.add_argument(
        "--screenshots",
        type=Path,
        help="path to docs/store-assets/screenshots to verify Play rules",
    )
    args = parser.parse_args()

    for apk in (args.wear_apk, args.mobile):
        if apk is not None and not apk.is_file():
            print(f"no such APK: {apk}", file=sys.stderr)
            return 2

    try:
        notes = check_wear(args.wear_apk)
        if args.mobile is not None:
            notes += check_mobile(args.mobile)
        if args.screenshots is not None:
            notes += check_screenshots(args.screenshots)
    except Failure as failure:
        print(f"FAIL  {failure}", file=sys.stderr)
        return 1

    for note in notes:
        print(f"ok    {note}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
