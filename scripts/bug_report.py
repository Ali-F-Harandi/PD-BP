#!/usr/bin/env python3
"""Fetch and read a player's bug report (docs/plans/bug-reports.md, website/README.md's "Bug reports").

    python3 scripts/bug_report.py PD-7KQ3MX            download gs://<bucket>/bug-reports/PD-7KQ3MX.zip
    python3 scripts/bug_report.py PD-7KQ3MX --out DIR  unpack under DIR instead of ~/bug-reports
    python3 scripts/bug_report.py --file report.zip    a zip a player shared themselves (SHARE LOG)

The zip is unpacked into <out>/<CODE>/ (a shared zip into <out>/<its name>/), then a summary is printed:
report.txt, every watchdog line (" !! ") across the logs, the newest log's last 30 frame-path lines and last 10
pacing (fps=) lines, and the files with their sizes.

The download uses your own `gcloud storage cp` login (`gcloud auth login`, an account that can read the
project's bucket); nothing is stored here. The bucket comes from $POKEDAISY_BUG_BUCKET, else from
~/.config/pokedaisy/bug-reports.env's BUCKET=... line (the project's default bucket, as the Firebase console's
Storage page names it). Python 3 standard library only.

A report is the player's data: never trusted. Entries with absolute paths or `..` are refused, links aren't
unpacked, the unpacked size is capped, and text is printed with control characters taken out.
"""
from __future__ import annotations

import argparse
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path, PurePosixPath

CODE = re.compile(r"^PD-[2-9A-HJ-NP-Z]{6}$")
CONFIG = Path("~/.config/pokedaisy/bug-reports.env").expanduser()
DEFAULT_OUT = Path("~/bug-reports").expanduser()
MAX_ZIP = 8 * 1024 * 1024          # the server takes 2 MiB; a shared zip may be bigger, not this big
MAX_UNPACKED = 256 * 1024 * 1024   # every entry together, unpacked
MAX_ENTRIES = 2000
FRAME_LINES = 30
FPS_LINES = 10
_CONTROL = re.compile(r"[\x00-\x08\x0b-\x1f\x7f-\x9f​-‏‪-‮⁦-⁩]")


class ReportError(Exception):
    pass


def safe_text(s: str) -> str:
    """A line made safe for the terminal: escape sequences and other control characters out (tabs kept)."""
    return _CONTROL.sub("", s)


def safe_member(name: str) -> PurePosixPath | None:
    """The relative path a zip entry may be unpacked to, or None for one that would land outside the folder."""
    if not name or "\x00" in name or "\\" in name:
        return None
    if name.startswith("/") or re.match(r"^[A-Za-z]:", name):
        return None
    path = PurePosixPath(name)   # drops "." and empty parts
    if ".." in path.parts:
        return None
    return path if path.parts else None


def _is_link(info: zipfile.ZipInfo) -> bool:
    return (info.external_attr >> 16) & 0o170000 == 0o120000


def unpack(zip_path: Path, dest: Path) -> list[tuple[zipfile.ZipInfo, PurePosixPath]]:
    """Unpacks [zip_path] into [dest] after checking every entry; nothing is written if one is refused."""
    if zip_path.stat().st_size > MAX_ZIP:
        raise ReportError(f"{zip_path} is over {MAX_ZIP // (1024 * 1024)} MB: not a bug report")
    try:
        zf = zipfile.ZipFile(zip_path)
    except zipfile.BadZipFile as e:
        raise ReportError(f"{zip_path} is not a zip ({e})") from e
    with zf:
        infos = zf.infolist()
        if len(infos) > MAX_ENTRIES:
            raise ReportError(f"{len(infos)} entries: not a bug report")
        total = 0
        plan = []
        for info in infos:
            rel = safe_member(info.filename)
            if rel is None:
                raise ReportError(f"refused entry {safe_text(info.filename)!r}: it would land outside the folder")
            if _is_link(info):
                raise ReportError(f"refused entry {safe_text(info.filename)!r}: a link")
            total += info.file_size
            if total > MAX_UNPACKED:
                raise ReportError(f"over {MAX_UNPACKED // (1024 * 1024)} MB unpacked: not a bug report")
            plan.append((info, rel))
        dest.mkdir(parents=True, exist_ok=True)
        root = dest.resolve()
        for info, rel in plan:
            target = (dest / Path(*rel.parts)).resolve()
            if root != target and root not in target.parents:
                raise ReportError(f"refused entry {safe_text(info.filename)!r}")
            if info.is_dir():
                target.mkdir(parents=True, exist_ok=True)
                continue
            target.parent.mkdir(parents=True, exist_ok=True)
            with zf.open(info) as src, open(target, "wb") as out:
                # Copied in pieces and counted, whatever the header claimed.
                written = 0
                while chunk := src.read(1 << 16):
                    written += len(chunk)
                    if written > info.file_size + 1024:
                        raise ReportError(f"entry {safe_text(info.filename)!r} is bigger than it says")
                    out.write(chunk)
        return plan


def _lines(path: Path) -> list[str]:
    try:
        return path.read_text(encoding="utf-8", errors="replace").splitlines()
    except OSError:
        return []


def _is_frames(line: str) -> bool:
    return line.startswith("frames ") or "] frames " in line


def summary(dest: Path, entries: list[tuple[zipfile.ZipInfo, PurePosixPath]]) -> str:
    """The report's summary as text (see the module's doc), from [unpack]'s entries."""
    out: list[str] = []
    names = {rel.as_posix(): info for info, rel in entries if not info.is_dir()}

    def section(title: str, lines: list[str]) -> None:
        if out:
            out.append("")
        out.append(f"== {title}")
        out.extend(lines or ["(none)"])

    report = dest / "report.txt"
    section("report.txt", [safe_text(line) for line in _lines(report)] if report.is_file() else ["(no report.txt)"])

    logs = sorted((n for n in names if n.startswith("logs/") and n.endswith(".log")))
    section("watchdog lines ( !! )",
            [f"{name}: {safe_text(line)}" for name in logs for line in _lines(dest / name) if " !! " in line])
    if logs:
        newest = max(logs, key=lambda n: (names[n].date_time, n))
        lines = _lines(dest / newest)
        section(f"{newest}: last {FRAME_LINES} frame-path lines",
                [safe_text(line) for line in lines if _is_frames(line)][-FRAME_LINES:])
        section(f"{newest}: last {FPS_LINES} fps= lines", [safe_text(line) for line in lines if "fps=" in line][-FPS_LINES:])
    section("files", [f"{names[name].file_size:>10,}  {safe_text(name)}" for name in sorted(names)])
    out.append("")
    out.append(f"Unpacked in {dest}")
    return "\n".join(out)


def bucket() -> str:
    """The bucket's name, from the environment or the config file."""
    name = os.environ.get("POKEDAISY_BUG_BUCKET", "").strip()
    if not name and CONFIG.is_file():
        for line in CONFIG.read_text(encoding="utf-8").splitlines():
            m = re.match(r"^\s*BUCKET\s*=\s*(.*?)\s*$", line)
            if m:
                name = m.group(1).strip().strip("'\"")
    name = name.removeprefix("gs://").rstrip("/")
    if not name:
        raise ReportError(
            "no bucket set. Export POKEDAISY_BUG_BUCKET=<bucket>, or put BUCKET=<bucket> in "
            f"{CONFIG} (the project's default Storage bucket, as the Firebase console names it)"
        )
    if not re.match(r"^[a-z0-9][a-z0-9._-]{1,220}[a-z0-9]$", name):
        raise ReportError(f"{name!r} doesn't look like a bucket name")
    return name


def download(code: str, into: Path) -> Path:
    """gs://<bucket>/bug-reports/<code>.zip into [into], with the developer's own gcloud login."""
    gcloud = shutil.which("gcloud")
    if not gcloud:
        raise ReportError("gcloud isn't installed (https://cloud.google.com/sdk/docs/install), or use --file")
    target = into / f"{code}.zip"
    url = f"gs://{bucket()}/bug-reports/{code}.zip"
    run = subprocess.run([gcloud, "storage", "cp", url, str(target)], capture_output=True, text=True)
    if run.returncode != 0 or not target.is_file():
        raise ReportError(f"couldn't download {url}:\n{run.stderr.strip() or run.stdout.strip()}")
    return target


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="Fetch and summarise a PokeDaisy bug report.")
    ap.add_argument("code", nargs="?", help="the report's code, PD-XXXXXX")
    ap.add_argument("--file", type=Path, help="summarise a zip a player shared instead of downloading one")
    ap.add_argument("--out", type=Path, default=DEFAULT_OUT, help=f"where to unpack (default {DEFAULT_OUT})")
    args = ap.parse_args(argv)
    try:
        if args.file:
            if args.code:
                raise ReportError("give a code or --file, not both")
            folder = re.sub(r"[^A-Za-z0-9._-]+", "_", args.file.stem) or "report"
            dest = args.out.expanduser() / folder
            infos = unpack(args.file, dest)
        else:
            code = (args.code or "").strip().upper()
            if not CODE.match(code):
                raise ReportError("a code looks like PD-7KQ3MX (or use --file report.zip)")
            dest = args.out.expanduser() / code
            with tempfile.TemporaryDirectory() as tmp:
                infos = unpack(download(code, Path(tmp)), dest)
        print(summary(dest, infos))
        return 0
    except ReportError as e:
        print(f"bug_report: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
