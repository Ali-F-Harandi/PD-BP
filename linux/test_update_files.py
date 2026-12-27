#!/usr/bin/env python3
"""Makes the zips test_update_files.c unpacks, then runs it: python3 test_update_files.py <linux-update-files-test>
[a cross build's CMAKE_CROSSCOMPILING_EMULATOR...]."""
import os
import subprocess
import sys
import tempfile
import zipfile


def entry(name, mode=0o644):
    i = zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0))
    i.create_system, i.external_attr, i.compress_type = 3, (0o100000 | mode) << 16, zipfile.ZIP_DEFLATED
    return i


def main():
    with tempfile.TemporaryDirectory() as tmp:
        zips = []

        def make(name, *files):
            zips.append(os.path.join(tmp, name))
            with zipfile.ZipFile(zips[-1], "w") as z:
                for i, data in files:
                    z.writestr(i, data)

        make("good.zip", (entry("pkg/prog", 0o755), "p2"), (entry("pkg/empty"), ""), (entry("pkg/deep/er/file"), "deep"),
             (entry("__MACOSX/pkg/._prog"), "x"))
        for bad in ("../evil", "pkg/../../evil", "/evil", "pkg\\..\\evil", "c:evil", "./evil", "pkg//evil"):
            make(f"name{len(zips)}.zip", (entry(bad), "x"))
        link = entry("pkg/link")
        link.external_attr = 0o120777 << 16
        make("link.zip", (link, "/etc"))
        make("cut.zip", (entry("pkg/prog", 0o755), os.urandom(5000)))
        with open(zips[-1], "r+b") as f:  # a packed byte changed: the checksum is off
            f.seek(200)
            b = f.read(1)
            f.seek(200)
            f.write(bytes([b[0] ^ 1]))
        zips.append(os.path.join(tmp, "page.zip"))
        with open(zips[-1], "w") as f:
            f.write("<!doctype html>")
        subprocess.run([*sys.argv[2:], sys.argv[1], os.path.join(tmp, "work"), *zips], check=True, timeout=60)


if __name__ == "__main__":
    main()
