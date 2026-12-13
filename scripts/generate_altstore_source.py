#!/usr/bin/env python3
"""Generate the AltStore Classic / SideStore source (source.json) for a release's PokeDaisy.ipa.

    python3 scripts/generate_altstore_source.py <PokeDaisy.ipa> <tag> > source.json

The source is staged beside PokeDaisy.ipa and uploaded to R2 by publish.sh. Stable releases point
sourceURL at https://pokedaisy.com/downloads/latest/source.json (which redirects to the newest
stable release, never a beta); pre-releases point sourceURL at their own /dl/<tag>/source.json.
"""

import argparse
from datetime import datetime, timezone
import hashlib
import json
import os
from pathlib import Path
import plistlib
import subprocess
import sys
from zipfile import ZipFile

DEFAULT_SITE_ORIGIN = "https://pokedaisy.com"


def resolve_commit(explicit: str | None = None) -> str:
    if explicit:
        return explicit.strip()
    for var in ("CI_COMMIT_SHA", "GITHUB_SHA"):
        val = os.environ.get(var, "").strip()
        if val:
            return val
    try:
        return subprocess.check_output(
            ["git", "rev-parse", "HEAD"], text=True, stderr=subprocess.DEVNULL
        ).strip()
    except (OSError, subprocess.CalledProcessError):
        return ""


def build_source(
    ipa: Path,
    tag: str,
    *,
    site_origin: str = DEFAULT_SITE_ORIGIN,
    source_url: str | None = None,
    commit: str | None = None,
    now: datetime | None = None,
) -> dict:
    origin = site_origin.rstrip("/")
    resolved_commit = resolve_commit(commit)
    prerelease = "-" in tag
    resolved_source_url = source_url or (
        f"{origin}/dl/{tag}/source.json"
        if prerelease
        else f"{origin}/downloads/latest/source.json"
    )
    icon_url = f"{origin}/app-icon.png"

    with ZipFile(ipa) as archive:
        info = plistlib.loads(archive.read("Payload/PokeDaisy.app/Info.plist"))
        archive.getinfo(f'Payload/PokeDaisy.app/{info["CFBundleExecutable"]}')
        privacy = {
            key: value for key, value in info.items() if key.endswith("UsageDescription")
        }

    checksum = hashlib.sha256()
    with ipa.open("rb") as contents:
        for chunk in iter(lambda: contents.read(1024 * 1024), b""):
            checksum.update(chunk)

    timestamp = (now or datetime.now(timezone.utc)).strftime("%Y-%m-%dT%H:%M:%SZ")
    version_desc = (
        f"Release {tag} (commit {resolved_commit[:12]})."
        if resolved_commit
        else f"Release {tag}."
    )
    download_url = f"{origin}/dl/{tag}/{ipa.name}"
    size = ipa.stat().st_size
    version_entry = {
        "version": info["CFBundleShortVersionString"],
        "buildVersion": info["CFBundleVersion"],
        "minOSVersion": info["MinimumOSVersion"],
        "date": timestamp,
        "localizedDescription": version_desc,
        "downloadURL": download_url,
        "size": size,
        "sha256": checksum.hexdigest(),
    }

    return {
        "name": "PokeDaisy Builds",
        "identifier": "com.pokedaisy.altstore",
        "subtitle": "PokeDaisy for iPhone and iPad.",
        "description": "Official PokeDaisy builds for iPhone and iPad.",
        "sourceURL": resolved_source_url,
        "iconURL": icon_url,
        "tintColor": "#3d6fe0",
        "apps": [{
            "name": info["CFBundleDisplayName"],
            "bundleIdentifier": info["CFBundleIdentifier"],
            "developerName": "PokeDaisy contributors",
            "subtitle": "Game Boy, GBA and DS emulator with a live companion.",
            "localizedDescription": (
                "PokeDaisy for iPhone and iPad, from the latest release."
            ),
            "iconURL": icon_url,
            "tintColor": "#3d6fe0",
            "category": "games",
            "screenshotURLs": [],
            # Top-level v1 fields alongside versions[] for SideStore and older AltStore parsers.
            "version": version_entry["version"],
            "versionDate": timestamp,
            "versionDescription": version_desc,
            "downloadURL": download_url,
            "size": size,
            "appPermissions": {"entitlements": [], "privacy": privacy},
            "versions": [version_entry],
        }],
        # Required top-level key in AltStore Classic and SideStore's Source decoder.
        "news": [],
    }


def main(argv: list[str] | None = None):
    parser = argparse.ArgumentParser(description="Generate AltStore source.json for PokeDaisy.ipa")
    parser.add_argument("ipa", type=Path, help="Path to PokeDaisy.ipa")
    parser.add_argument("tag", help="Release tag (e.g. v1.7.0 or v1.7.0-beta.2)")
    parser.add_argument(
        "--site-origin",
        default=os.environ.get("POKEDAISY_SITE_ORIGIN", DEFAULT_SITE_ORIGIN),
        help=f"Website origin (default: {DEFAULT_SITE_ORIGIN})",
    )
    parser.add_argument("--source-url", default=None, help="Override sourceURL in output JSON")
    parser.add_argument("--commit", default=None, help="Override commit SHA in version description")
    args = parser.parse_args(argv)

    source = build_source(
        args.ipa,
        args.tag,
        site_origin=args.site_origin,
        source_url=args.source_url,
        commit=args.commit,
    )
    json.dump(source, sys.stdout, indent=2)
    print()


if __name__ == "__main__":
    main()
