#!/usr/bin/env python3
# /// script
# requires-python = ">=3.11"
# dependencies = ["google-api-python-client>=2.100", "google-auth>=2.20"]
# ///
"""Google Play Internal Testing uploader and AAB inspector for Printbuddy Mobile.

Commands:
  inspect AAB...
      Verify packageName, versionName, versionCode, and target Play track
      from the protobuf AndroidManifest.xml inside each .aab (stdlib only).
  tracks
      List all Google Play tracks and active releases for the app.
  internal [--status auto|completed|draft] [--dry-run] AAB...
      Upload phone (`internal`) and Wear OS (`wear:internal`) .aab bundles in
      one atomic Play Developer API edit. Skips versionCodes already on their
      track, and in `--status auto` falls back to `draft` automatically while
      the Play Console app is still in Draft state.

Auth:
  Reads `tool/play.toml` (overridable via `--config`). The service account
  JSON path comes from `PLAY_SA_KEY` env var if set, otherwise `key` in
  `tool/play.toml`.
"""

from __future__ import annotations

import argparse
import os
import socket
import sys
import tomllib
import zipfile
from pathlib import Path

SCOPE = "https://www.googleapis.com/auth/androidpublisher"
MANIFEST = "base/manifest/AndroidManifest.xml"
RETRIES = 6

# Android framework resource IDs & aapt2 Resources.proto field numbers.
RES_VERSION_CODE = 0x0101021B
RES_VERSION_NAME = 0x0101021C
NODE_ELEMENT = 1
ELEMENT_ATTRIBUTE = 4
ATTR_NAME = 2
ATTR_VALUE = 3
ATTR_RESOURCE_ID = 5


def _varint(buf: bytes, i: int) -> tuple[int, int]:
    result = shift = 0
    while True:
        byte = buf[i]
        i += 1
        result |= (byte & 0x7F) << shift
        if not (byte & 0x80):
            return result, i
        shift += 7


def _fields(buf: bytes):
    i = 0
    while i < len(buf):
        key, i = _varint(buf, i)
        number, wire = key >> 3, key & 7
        if wire == 0:
            val, i = _varint(buf, i)
            yield number, val
        elif wire == 2:
            length, i = _varint(buf, i)
            yield number, buf[i : i + length]
            i += length
        elif wire == 5:
            i += 4
        elif wire == 1:
            i += 8
        else:
            raise ValueError(f"{MANIFEST}: unsupported protobuf wire type {wire}")


def read_bundle_manifest(path: str) -> tuple[str | None, str | None, int | None]:
    """Return (package_name, version_name, version_code) from an .aab manifest."""
    with zipfile.ZipFile(path) as bundle:
        raw = bundle.read(MANIFEST)
    root = next(payload for number, payload in _fields(raw) if number == NODE_ELEMENT)
    pkg: str | None = None
    ver_name: str | None = None
    ver_code: int | None = None
    for number, payload in _fields(root):
        if number != ELEMENT_ATTRIBUTE:
            continue
        attr = dict(_fields(payload))
        res_id = attr.get(ATTR_RESOURCE_ID)
        val = attr.get(ATTR_VALUE)
        name = attr.get(ATTR_NAME)
        if res_id == RES_VERSION_CODE and isinstance(val, (bytes, bytearray)):
            ver_code = int(val.decode("utf-8"))
        elif res_id == RES_VERSION_NAME and isinstance(val, (bytes, bytearray)):
            ver_name = val.decode("utf-8")
        elif name == b"package" and not res_id and isinstance(val, (bytes, bytearray)):
            pkg = val.decode("utf-8")
    return pkg, ver_name, ver_code


def load_config(path: str) -> tuple[str, Path | None, list[tuple[int, str]], dict]:
    with open(path, "rb") as f:
        cfg = tomllib.load(f)
    package = cfg["package"]
    key_raw = os.environ.get("PLAY_SA_KEY") or cfg.get("key")
    key_path = Path(key_raw).expanduser() if key_raw else None
    bands = sorted(
        ((int(b["from"]), str(b["track"])) for b in cfg.get("bands", [])),
        reverse=True,
    )
    return package, key_path, bands, cfg


def track_for(code: int, bands: list[tuple[int, str]]) -> str:
    for lowest, track in bands:
        if code >= lowest:
            return track
    sys.exit(f"error: versionCode {code} is below every configured band")


def resolve_bundles(
    paths: list[str],
    expected_package: str,
    bands: list[tuple[int, str]],
) -> list[tuple[str, str, int, str]]:
    """Validate all bundles as a coherent pair: (path, versionName, versionCode, track)."""
    bundles: list[tuple[str, str, int, str]] = []
    for path in paths:
        try:
            pkg, name, code = read_bundle_manifest(path)
        except (OSError, zipfile.BadZipFile, KeyError, ValueError, StopIteration) as err:
            sys.exit(f"error: {path}: cannot read {MANIFEST} ({err})")
        if pkg != expected_package:
            sys.exit(
                f"error: {path}: package is {pkg!r}, expected {expected_package!r}"
            )
        if name is None or code is None:
            sys.exit(f"error: {path}: manifest missing versionName or versionCode")
        track = track_for(code, bands)
        bundles.append((path, name, code, track))

    if len({name for _, name, _, _ in bundles}) != 1:
        lines = "\n".join(
            f"  {p}  versionName={n}  versionCode={c}" for p, n, c, _ in bundles
        )
        sys.exit(f"error: bundles carry different versionNames:\n{lines}")
    if len({track for *_, track in bundles}) != len(bundles):
        sys.exit("error: two bundles map to the same Play track")
    return bundles


def _open_play_edits(key_path: Path | None):
    if key_path is None or not key_path.is_file():
        sys.exit(
            f"error: no Google Play service-account JSON at {key_path} "
            "(set PLAY_SA_KEY or configure `key` in tool/play.toml)."
        )
    # Import Google API libraries lazily so `inspect` works with pure stdlib.
    from google.oauth2 import service_account
    from googleapiclient.discovery import build

    socket.setdefaulttimeout(300)
    creds = service_account.Credentials.from_service_account_file(
        str(key_path), scopes=[SCOPE]
    )
    return build("androidpublisher", "v3", credentials=creds, cache_discovery=False).edits()


def _http_error_detail(err) -> str:
    content = getattr(err, "content", b"")
    if isinstance(content, (bytes, bytearray)):
        text = content.decode("utf-8", errors="replace")
    else:
        text = str(content)
    return f"{getattr(err, 'reason', '')} {text}".strip()


def list_tracks(edits, package: str, edit_id: str) -> None:
    tracks = (
        edits.tracks()
        .list(packageName=package, editId=edit_id)
        .execute(num_retries=RETRIES)
    )
    for track in tracks.get("tracks", []):
        for release in track.get("releases") or [{}]:
            codes = ",".join(str(c) for c in release.get("versionCodes", [])) or "-"
            print(
                f"{track['track']:<22} {release.get('status', '-'):<12}"
                f" {release.get('name', '-'):<24} {codes}"
            )


def release_internal(
    edits,
    package: str,
    edit_id: str,
    bundles: list[tuple[str, str, int, str]],
    status_mode: str,
    dry_run: bool,
    release_notes: str | None = None,
    notes_lang: str = "en-US",
) -> tuple[bool, str]:
    from googleapiclient.errors import HttpError
    from googleapiclient.http import MediaFileUpload

    on_track = {
        track["track"]: {
            int(code)
            for release in track.get("releases", [])
            for code in release.get("versionCodes", [])
        }
        for track in edits.tracks()
        .list(packageName=package, editId=edit_id)
        .execute(num_retries=RETRIES)
        .get("tracks", [])
    }
    uploaded = {
        int(bundle["versionCode"])
        for bundle in edits.bundles()
        .list(packageName=package, editId=edit_id)
        .execute(num_retries=RETRIES)
        .get("bundles", [])
    }

    changed = False
    applied_status = "draft" if status_mode == "draft" else "completed"

    for path, name, code, track in bundles:
        release_name = f"{code} ({name})"
        if code in on_track.get(track, set()):
            print(f"{track}: {release_name} already on track, skipping")
            continue
        if dry_run:
            action = "assign" if code in uploaded else "upload"
            print(f"{track}: would {action} {release_name} from {path}")
            continue
        if code not in uploaded:
            print(f"{track}: uploading {path} ({release_name})")
            edits.bundles().upload(
                packageName=package,
                editId=edit_id,
                media_body=MediaFileUpload(
                    path, mimetype="application/octet-stream", resumable=True
                ),
            ).execute(num_retries=RETRIES)

        def _update_track(rel_status: str) -> None:
            release_body: dict[str, object] = {
                "name": release_name,
                "versionCodes": [str(code)],
                "status": rel_status,
            }
            if release_notes:
                release_body["releaseNotes"] = [
                    {"language": notes_lang, "text": release_notes}
                ]
            edits.tracks().update(
                packageName=package,
                editId=edit_id,
                track=track,
                body={
                    "track": track,
                    "releases": [release_body],
                },
            ).execute(num_retries=RETRIES)

        try:
            _update_track(applied_status)
        except HttpError as err:
            detail = _http_error_detail(err).lower()
            if (
                status_mode == "auto"
                and applied_status == "completed"
                and err.status_code == 400
                and "draft" in detail
            ):
                print(
                    f"{track}: Play Console app is still in Draft state — "
                    "retrying track update with status='draft'"
                )
                applied_status = "draft"
                _update_track("draft")
            else:
                raise

        print(f"{track}: {release_name} staged (status={applied_status})")
        changed = True

    return changed, applied_status


def commit_edit(edits, package: str, edit_id: str) -> bool:
    from googleapiclient.errors import HttpError

    try:
        edits.commit(
            packageName=package, editId=edit_id, changesNotSentForReview=True
        ).execute(num_retries=RETRIES)
        return False
    except HttpError as err:
        detail = _http_error_detail(err).lower()
        if err.status_code != 400 or "must not be set" not in detail:
            raise
        edits.commit(packageName=package, editId=edit_id).execute(num_retries=RETRIES)
        return True


def _collect_asset_plan(cfg: dict) -> tuple[str, list[tuple[str, list[Path], bool]]]:
    """Return (language, [(imageType, [Path...], replace_all), ...])."""
    graphics = cfg.get("graphics", {})
    shots = cfg.get("screenshots", {})
    language = str(graphics.get("language") or shots.get("language") or "en-US")

    plan: list[tuple[str, list[Path], bool]] = []
    single_map = [
        ("icon", graphics.get("icon")),
        ("featureGraphic", graphics.get("feature_graphic")),
    ]
    for image_type, rel in single_map:
        if not rel:
            continue
        p = Path(rel)
        if not p.is_file():
            sys.exit(f"error: missing {image_type} asset: {p}")
        plan.append((image_type, [p], False))

    shot_map = [
        ("phoneScreenshots", shots.get("phone", [])),
        ("sevenInchScreenshots", shots.get("tablet7", [])),
        ("tenInchScreenshots", shots.get("tablet10", [])),
        ("wearScreenshots", shots.get("wear", [])),
    ]
    for image_type, rels in shot_map:
        if not rels:
            continue
        paths = [Path(r) for r in rels]
        for p in paths:
            if not p.is_file():
                sys.exit(f"error: missing {image_type} asset: {p}")
        plan.append((image_type, paths, True))
    return language, plan


def upload_assets(edits, package: str, edit_id: str, cfg: dict, apply_changes: bool) -> bool:
    from googleapiclient.http import MediaFileUpload

    language, plan = _collect_asset_plan(cfg)
    if not plan:
        sys.exit("error: no [graphics] or [screenshots] configured in play.toml")

    images = edits.images()
    for image_type, paths, _ in plan:
        held = (
            images.list(
                packageName=package,
                editId=edit_id,
                language=language,
                imageType=image_type,
            )
            .execute(num_retries=RETRIES)
            .get("images", [])
        )
        print(f"{language} {image_type:<22}: {len(held)} remote -> {len(paths)} local")

    if not apply_changes:
        return False

    for image_type, paths, replace_all in plan:
        if replace_all:
            images.deleteall(
                packageName=package,
                editId=edit_id,
                language=language,
                imageType=image_type,
            ).execute(num_retries=RETRIES)
        for p in paths:
            images.upload(
                packageName=package,
                editId=edit_id,
                language=language,
                imageType=image_type,
                media_body=MediaFileUpload(str(p), mimetype="image/png"),
            ).execute(num_retries=RETRIES)
            print(f"  uploaded {image_type}: {p}")
    return True


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(
        description="Google Play Internal Testing uploader for Printbuddy Mobile."
    )
    parser.add_argument(
        "--config",
        default="tool/play.toml",
        help="Path to play.toml configuration (default: tool/play.toml)",
    )
    sub = parser.add_subparsers(dest="command", required=True)

    p_inspect = sub.add_parser(
        "inspect", help="Inspect and verify .aab manifest package/version/track"
    )
    p_inspect.add_argument("bundles", nargs="+", metavar="AAB")

    sub.add_parser("tracks", help="List Play tracks and active releases")

    p_assets = sub.add_parser(
        "assets", help="Inspect or upload store listing image assets (icon, feature graphic, screenshots)"
    )
    p_assets.add_argument(
        "--apply",
        action="store_true",
        help="Upload all configured image assets and commit the edit",
    )

    p_internal = sub.add_parser(
        "internal", help="Upload bundles to internal & wear:internal tracks"
    )
    p_internal.add_argument(
        "--status",
        choices=("auto", "completed", "draft"),
        default="auto",
        help="Release status (auto tries completed and falls back to draft on draft apps)",
    )
    p_internal.add_argument(
        "--dry-run",
        action="store_true",
        help="Inspect remote tracks and print planned actions without modifying Play",
    )
    p_internal.add_argument(
        "--notes-file",
        default=None,
        help="Path to plain-text Play Store release notes (max 500 characters)",
    )
    p_internal.add_argument(
        "--notes-lang",
        default="en-US",
        help="BCP-47 language tag for --notes-file (default: en-US)",
    )
    p_internal.add_argument("bundles", nargs="+", metavar="AAB")

    args = parser.parse_args(argv)
    package, key_path, bands, cfg = load_config(args.config)

    release_notes: str | None = None
    notes_lang = "en-US"
    if args.command == "internal" and args.notes_file:
        release_notes = Path(args.notes_file).read_text(encoding="utf-8").strip()
        notes_lang = args.notes_lang
        if len(release_notes) > 500:
            sys.exit(
                f"error: {args.notes_file} is {len(release_notes)} characters "
                "(Google Play limit is 500)"
            )

    if args.command == "inspect":
        bundles = resolve_bundles(args.bundles, package, bands)
        for path, name, code, track in bundles:
            print(f"{track:<15} {package}  versionName={name}  versionCode={code}  ({path})")
        return 0

    bundles = (
        resolve_bundles(args.bundles, package, bands)
        if args.command == "internal"
        else []
    )
    if args.command == "assets":
        _collect_asset_plan(cfg)

    edits = _open_play_edits(key_path)
    from googleapiclient.errors import HttpError

    try:
        edit_id = (
            edits.insert(packageName=package, body={})
            .execute(num_retries=RETRIES)["id"]
        )
        committed = False
        try:
            if args.command == "tracks":
                list_tracks(edits, package, edit_id)
            elif args.command == "assets":
                if upload_assets(edits, package, edit_id, cfg, args.apply):
                    sent = commit_edit(edits, package, edit_id)
                    committed = True
                    print(
                        "Committed store image assets to Google Play."
                        if sent
                        else "Committed store image assets to Google Play (held in Console)."
                    )
            elif args.command == "internal":
                changed, applied_status = release_internal(
                    edits,
                    package,
                    edit_id,
                    bundles,
                    args.status,
                    args.dry_run,
                    release_notes=release_notes,
                    notes_lang=notes_lang,
                )
                if changed:
                    commit_edit(edits, package, edit_id)
                    committed = True
                    if applied_status == "draft":
                        print(
                            "Committed draft release to Google Play Internal Testing "
                            "(open Play Console to roll out while app is in Draft state)."
                        )
                    else:
                        print("Released to Google Play Internal Testing.")
                elif not args.dry_run:
                    print("Nothing new to upload — all bundles are already on track.")
        finally:
            if not committed:
                try:
                    edits.delete(packageName=package, editId=edit_id).execute(
                        num_retries=RETRIES
                    )
                except HttpError:
                    pass
    except HttpError as err:
        sys.exit(f"Play API {err.status_code}: {_http_error_detail(err)}")

    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
