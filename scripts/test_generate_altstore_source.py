#!/usr/bin/env python3
import hashlib
import os
import plistlib
import tempfile
import unittest
from datetime import datetime, timezone
from pathlib import Path
from unittest import mock
from zipfile import ZipFile

from generate_altstore_source import build_source


def make_test_ipa(path: Path, version: str, build: str) -> bytes:
    info = {
        "CFBundleDisplayName": "PokeDaisy",
        "CFBundleIdentifier": "com.pokedaisy.app",
        "CFBundleExecutable": "PokeDaisy",
        "CFBundleShortVersionString": version,
        "CFBundleVersion": build,
        "MinimumOSVersion": "16.0",
        "NSLocalNetworkUsageDescription": "Find nearby co-op partners.",
    }
    with ZipFile(path, "w") as archive:
        archive.writestr("Payload/PokeDaisy.app/Info.plist", plistlib.dumps(info))
        archive.writestr("Payload/PokeDaisy.app/PokeDaisy", b"\xcf\xfa\xed\xfe")
    return path.read_bytes()


class GenerateAltStoreSourceTest(unittest.TestCase):
    def test_stable_release_uses_pokedaisy_urls_without_github_env(self):
        with tempfile.TemporaryDirectory() as tmp:
            ipa = Path(tmp) / "PokeDaisy.ipa"
            raw = make_test_ipa(ipa, "1.7.0", "42")
            with mock.patch.dict(os.environ, {"CI_COMMIT_SHA": "abcdef1234567890"}, clear=True):
                source = build_source(
                    ipa,
                    "v1.7.0",
                    now=datetime(2026, 11, 29, 20, 0, 0, tzinfo=timezone.utc),
                )

        self.assertEqual(source["sourceURL"], "https://pokedaisy.com/downloads/latest/source.json")
        self.assertEqual(source["iconURL"], "https://pokedaisy.com/app-icon.png")
        self.assertEqual(source["news"], [])
        self.assertEqual(source["tintColor"], "#3d6fe0")
        app = source["apps"][0]
        self.assertEqual(app["bundleIdentifier"], "com.pokedaisy.app")
        self.assertEqual(app["iconURL"], "https://pokedaisy.com/app-icon.png")
        self.assertEqual(app["screenshotURLs"], [])
        self.assertEqual(app["version"], "1.7.0")
        self.assertEqual(app["versionDate"], "2026-11-29T20:00:00Z")
        self.assertEqual(app["downloadURL"], "https://pokedaisy.com/dl/v1.7.0/PokeDaisy.ipa")
        self.assertEqual(app["size"], len(raw))
        self.assertEqual(
            app["appPermissions"]["privacy"],
            {"NSLocalNetworkUsageDescription": "Find nearby co-op partners."},
        )
        ver = app["versions"][0]
        self.assertEqual(ver["version"], "1.7.0")
        self.assertEqual(ver["buildVersion"], "42")
        self.assertEqual(ver["minOSVersion"], "16.0")
        self.assertEqual(ver["date"], "2026-11-29T20:00:00Z")
        self.assertEqual(ver["downloadURL"], "https://pokedaisy.com/dl/v1.7.0/PokeDaisy.ipa")
        self.assertEqual(ver["size"], len(raw))
        self.assertEqual(ver["sha256"], hashlib.sha256(raw).hexdigest())
        self.assertIn("abcdef123456", ver["localizedDescription"])

    def test_the_beta_source_has_its_own_fixed_address_and_the_same_app(self):
        with tempfile.TemporaryDirectory() as tmp:
            ipa = Path(tmp) / "PokeDaisy.ipa"
            make_test_ipa(ipa, "1.7.0-beta.2", "43")
            with mock.patch.dict(os.environ, {"CI_COMMIT_SHA": "1234567890abcdef"}, clear=True):
                source = build_source(ipa, "v1.7.0-beta.2", beta=True)

        self.assertEqual(source["sourceURL"], "https://pokedaisy.com/downloads/beta/source.json")
        self.assertEqual(source["identifier"], "com.pokedaisy.altstore.beta")
        self.assertEqual(source["apps"][0]["bundleIdentifier"], "com.pokedaisy.app")
        self.assertEqual(
            source["apps"][0]["versions"][0]["downloadURL"],
            "https://pokedaisy.com/dl/v1.7.0-beta.2/PokeDaisy.ipa",
        )

if __name__ == "__main__":
    unittest.main()
