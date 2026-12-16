#!/usr/bin/env python3
"""CalVer (`YYYY.M.N`) version parser and Android versionCode calculator.

Format: `YYYY.M.N` (e.g. `2026.12.1`), where:
- `YYYY`: 4-digit year (>= 2026, <= 2099)
- `M`:    month (1..12, unpadded or zero-padded)
- `N`:    release sequence within the month (1..99)

Android `versionCode` mapping:
- Phone (`mobile`): `((YYYY * 100 + M) * 100 + N) * 10` (e.g. `2026.12.1` -> `202612010`)
- Watch (`wear`):   `mobile + 1_000_000_000`           (e.g. `2026.12.1` -> `1202612010`)
- Prerelease slots: `mobile - 10 + dev_n` (`dev_n` in 1..9)

Every code stays strictly monotonic across years/months, sits well above the
legacy `0.18.1+2036020` code, and keeps the watch code well under Android's
32-bit signed `versionCode` limit (`2_147_483_647`).
"""

from __future__ import annotations

import argparse
import datetime
import re
import subprocess
import sys

CALVER_RE = re.compile(r"^(20[2-9][0-9])\.(0?[1-9]|1[0-2])\.(0?[1-9]|[1-9][0-9])$")
WEAR_OFFSET = 1_000_000_000


def parse_calver(raw: str) -> tuple[int, int, int]:
    cleaned = raw.strip().removeprefix("v")
    m = CALVER_RE.match(cleaned)
    if not m:
        raise ValueError(
            f"Version must follow YYYY.M.N (e.g. 2026.12.1), got {raw!r}"
        )
    return int(m.group(1)), int(m.group(2)), int(m.group(3))


def normalize(raw: str) -> str:
    y, m, n = parse_calver(raw)
    return f"{y}.{m}.{n}"


def version_code(raw: str) -> int:
    y, m, n = parse_calver(raw)
    return ((y * 100 + m) * 100 + n) * 10


def next_version(year: int | None = None, month: int | None = None) -> str:
    now = datetime.datetime.now(datetime.timezone.utc)
    y = year if year is not None else now.year
    m = month if month is not None else now.month
    proc = subprocess.run(
        ["git", "tag", "--list", f"v{y}.*"],
        check=True,
        capture_output=True,
        text=True,
    )
    highest = 0
    for line in proc.stdout.splitlines():
        line = line.strip()
        if not line:
            continue
        try:
            ty, tm, tn = parse_calver(line)
        except ValueError:
            continue
        if ty == y and tm == m and tn > highest:
            highest = tn
    if highest >= 99:
        raise ValueError(f"Month {y}.{m} already reached sequence 99")
    return f"{y}.{m}.{highest + 1}"


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="CalVer helper for Printbuddy Mobile")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_code = sub.add_parser("code", help="Print mobile Android versionCode")
    p_code.add_argument("version")

    p_wear = sub.add_parser("wear-code", help="Print wear Android versionCode")
    p_wear.add_argument("version")

    p_norm = sub.add_parser("normalize", help="Validate and normalize YYYY.M.N")
    p_norm.add_argument("version")

    p_next = sub.add_parser("next", help="Compute next YYYY.M.N from git tags")
    p_next.add_argument("--year", type=int, default=None)
    p_next.add_argument("--month", type=int, default=None)

    args = parser.parse_args(argv)
    try:
        if args.cmd == "code":
            print(version_code(args.version))
        elif args.cmd == "wear-code":
            print(version_code(args.version) + WEAR_OFFSET)
        elif args.cmd == "normalize":
            print(normalize(args.version))
        elif args.cmd == "next":
            print(next_version(args.year, args.month))
    except ValueError as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
