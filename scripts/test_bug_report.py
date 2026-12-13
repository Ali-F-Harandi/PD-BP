#!/usr/bin/env python3
"""Tests for bug_report.py: which zip entries are refused, and the summary of a report zip built here.

    python3 scripts/test_bug_report.py [-v]
"""
import contextlib
import io
import os
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest import mock

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import bug_report as B  # noqa: E402

REPORT_TXT = "PokeDaisy 1.7.0 (1700) on AYN Thor, Android 13\nGame: Pokemon Platinum (melonDS)\nWhat: picture\n"
OLD_LOG = "\n".join([
    "10:00:00.000 I [app] library open",
    "10:00:01.000 W [emu] !! picture stuck: 300 frames ran, 0 shown",
    "10:00:02.000 I [emu] frames ran=60 drawn=60 published=60 uploaded=0 shown=0",
])
NEW_LOG = "\n".join(
    [f"12:00:{i:02d}.000 I [emu] frames ran=120 drawn=60 published=60 uploaded=60 shown=60 n={i}" for i in range(40)]
    + [f"12:01:{i:02d}.000 I [emu] fps=59.8 refresh=120 paced=1 n={i}" for i in range(15)]
    + ["12:02:00.000 E [gl] !! frozen emu thread: 3 s", "12:02:01.000 I [emu] \x1b[31mred\x1b[0m done"]
)


def build_zip(path, entries):
    """A zip of (name, text or bytes, date_time) entries."""
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as zf:
        for name, data, when in entries:
            info = zipfile.ZipInfo(name, date_time=when)
            zf.writestr(info, data)


class SafeMemberTest(unittest.TestCase):
    def test_refused(self):
        for bad in ["/etc/passwd", "../x.log", "logs/../../x", "a/../b", "C:/x", "c:x", "logs\\x.log", "", ".", "./", "x\x00y"]:
            self.assertIsNone(B.safe_member(bad), bad)

    def test_kept(self):
        self.assertEqual(B.safe_member("report.txt").as_posix(), "report.txt")
        self.assertEqual(B.safe_member("./logs/a.log").as_posix(), "logs/a.log")
        self.assertEqual(B.safe_member("screenshots/top.png").as_posix(), "screenshots/top.png")
        self.assertEqual(B.safe_member("logs/..hidden.log").as_posix(), "logs/..hidden.log")

    def test_unpack_refuses_the_whole_zip(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            z = tmp / "evil.zip"
            build_zip(z, [("report.txt", "hi", (2026, 11, 29, 10, 0, 0)), ("../escape.txt", "x", (2026, 11, 29, 10, 0, 0))])
            with self.assertRaises(B.ReportError):
                B.unpack(z, tmp / "out")
            self.assertFalse((tmp / "escape.txt").exists())
            self.assertFalse((tmp / "out" / "report.txt").exists(), "nothing written when one entry is refused")

    def test_unpack_refuses_links(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            z = tmp / "link.zip"
            with zipfile.ZipFile(z, "w") as zf:
                info = zipfile.ZipInfo("logs/a.log")
                info.external_attr = (0o120777 << 16)
                zf.writestr(info, "/etc/passwd")
            with self.assertRaises(B.ReportError):
                B.unpack(z, tmp / "out")

    def test_not_a_zip(self):
        with tempfile.TemporaryDirectory() as tmp:
            p = Path(tmp) / "x.zip"
            p.write_bytes(b"not a zip")
            with self.assertRaises(B.ReportError):
                B.unpack(p, Path(tmp) / "out")


class SummaryTest(unittest.TestCase):
    def test_summary(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            z = tmp / "PD-7KQ3MX.zip"
            build_zip(z, [
                ("report.txt", REPORT_TXT, (2026, 11, 29, 12, 5, 0)),
                ("report.json", '{"v": 1, "kind": "picture"}', (2026, 11, 29, 12, 5, 0)),
                ("logs/session-b.log", OLD_LOG, (2026, 11, 29, 10, 0, 2)),
                ("logs/session-a.log", NEW_LOG, (2026, 11, 29, 12, 2, 1)),
                ("screenshots/top.png", b"\x89PNG\r\n\x1a\n" + bytes(100), (2026, 11, 29, 12, 5, 0)),
            ])
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                code = B.main(["--file", str(z), "--out", str(tmp / "reports")])
            self.assertEqual(code, 0)
            text = out.getvalue()
            dest = tmp / "reports" / "PD-7KQ3MX"
            self.assertTrue((dest / "logs" / "session-a.log").is_file())
            self.assertTrue((dest / "screenshots" / "top.png").is_file())
            self.assertTrue(text.startswith("== report.txt\n" + REPORT_TXT))
            # Watchdog lines from every log, each with its file.
            self.assertIn("logs/session-b.log: 10:00:01.000 W [emu] !! picture stuck", text)
            self.assertIn("logs/session-a.log: 12:02:00.000 E [gl] !! frozen emu thread", text)
            # The newest log (by its time in the zip, not its name): its last 30 frame lines and last 10 fps= lines.
            frames = text.split("frame-path lines\n")[1].split("\n\n")[0].splitlines()
            self.assertIn("== logs/session-a.log: last 30 frame-path lines", text)
            self.assertEqual(len(frames), 30)
            self.assertTrue(frames[0].endswith("n=10") and frames[-1].endswith("n=39"))
            fps = text.split("fps= lines\n")[1].split("\n\n")[0].splitlines()
            self.assertEqual(len(fps), 10)
            self.assertTrue(fps[0].endswith("n=5") and fps[-1].endswith("n=14"))
            self.assertNotIn("uploaded=0", text.split("frame-path lines")[1], "the older log's lines aren't in it")
            # The file list, and no terminal escapes from the player's text.
            self.assertRegex(text, r"\n\s+108  screenshots/top.png\n")
            self.assertIn("report.json", text)
            self.assertNotIn("\x1b", text)

    def test_missing_parts(self):
        with tempfile.TemporaryDirectory() as tmp:
            tmp = Path(tmp)
            z = tmp / "bare.zip"
            build_zip(z, [("notes.txt", "x", (2026, 11, 29, 12, 0, 0))])
            entries = B.unpack(z, tmp / "out")
            text = B.summary(tmp / "out", entries)
            self.assertIn("(no report.txt)", text)
            self.assertIn("== watchdog lines ( !! )\n(none)", text)


class ArgsTest(unittest.TestCase):
    def test_bad_code(self):
        err = io.StringIO()
        with contextlib.redirect_stderr(err):
            self.assertEqual(B.main(["PD-7KQ3MO"]), 1)
        self.assertIn("PD-7KQ3MX", err.getvalue())

    def test_no_bucket(self):
        with tempfile.TemporaryDirectory() as tmp, mock.patch.dict(os.environ, {"POKEDAISY_BUG_BUCKET": ""}), \
                mock.patch.object(B, "CONFIG", Path(tmp) / "missing.env"):
            with self.assertRaises(B.ReportError) as e:
                B.bucket()
            self.assertIn("POKEDAISY_BUG_BUCKET", str(e.exception))

    def test_bucket_from_config(self):
        with tempfile.TemporaryDirectory() as tmp, mock.patch.dict(os.environ, {"POKEDAISY_BUG_BUCKET": ""}):
            env = Path(tmp) / "bug-reports.env"
            env.write_text("# the project's bucket\nBUCKET='gs://example-bucket.appspot.com/'\n")
            with mock.patch.object(B, "CONFIG", env):
                self.assertEqual(B.bucket(), "example-bucket.appspot.com")
        with mock.patch.dict(os.environ, {"POKEDAISY_BUG_BUCKET": "other-bucket"}):
            self.assertEqual(B.bucket(), "other-bucket")


if __name__ == "__main__":
    unittest.main()
