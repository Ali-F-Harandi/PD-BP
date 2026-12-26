#!/usr/bin/env python3
"""The whole quick suite, once at a merge (`make test-quick`; docs/notes/setup-testing.md).

1. Compiles the tests, with `make gen-check` (~50 s, it only reads) beside it. Either one failing stops here.
2. Leaves out the slow classes (SLOW, two thirds of the testing time, nearly all of it reading whole ROMs) whose code is
   the same as when they last passed on this machine. "Their code" is the compiled classes the test uses and the ones
   those use, all of the save code for the save tests, and which ROMs there are. `--all` (`make test-quick SLOW=1`) runs
   every one; the full runs before a release never leave any out.
3. Runs the rest with a JVM shared between classes, then any class that failed again in a JVM of its own: one that only
   passes alone was tripped by what another class left behind, and is named so it gets fixed.
"""
import glob
import hashlib
import json
import os
import pathlib
import re
import subprocess
import sys
import time

ROOT = pathlib.Path(__file__).resolve().parent.parent
DATA = "com.pokedaisy.app.companion.data."
SAVE = DATA + "save."
SLOW = {
    "shared": [DATA + n for n in ("DsRandomizerTest", "CatchIndexTest", "HmFreeTest", "PokemonCenterTest",
                                  "RomRandomizerTest", "ReusableTmsTest", "AlwaysCatchTest")]
    + [SAVE + n for n in ("EditorRomSweepTest", "HackSaveTest", "SetTextRealTest", "Gen3WebSheetTest", "GbSaveRealTest")],
    "app": [DATA + "DsPortsTest", "com.pokedaisy.app.n3ds.N3dsBattleTapsTest",
            "com.pokedaisy.app.companion.coop.RelayCoopTransportTest"],
}
MODULES = ("app", "shared", "shared-ui")
ROMS = pathlib.Path(os.environ.get("POKEDAISY_ROM_DIR") or "~/Downloads/Game ROMs & Emulation").expanduser()
REF = re.compile(rb"com/pokedaisy/[A-Za-z0-9_/$]+")


def compiled():
    """Every compiled class of the three modules and their tests: name -> file."""
    found = {}
    for module in MODULES:
        for variant in ("debug", "debugUnitTest"):
            root = ROOT / module / "build/tmp/kotlin-classes" / variant
            for f in root.rglob("*.class"):
                found[f.relative_to(root).as_posix()[:-6]] = f
    return found


def rom_list():
    rows = []
    for folder in ("gba", "gbc", "nds"):
        for f in sorted((ROMS / folder).rglob("*")) if (ROMS / folder).is_dir() else []:
            if f.is_file():
                rows.append(f"{f.relative_to(ROMS)} {f.stat().st_size}")
    return "\n".join(rows).encode()


def fingerprint(test, classes, roms, cache):
    name = test.replace(".", "/")
    seen = {c for c in classes if c == name or c.startswith(name + "$")}
    if not seen:
        return None

    def body(c):
        if c not in cache:
            cache[c] = classes[c].read_bytes()
        return cache[c]

    edge = seen
    for _ in range(2):
        edge = {r.decode() for c in edge for r in REF.findall(body(c))} & classes.keys() - seen
        # A class's inner ones (its companion, its lambdas) are the same source file.
        edge |= {c for c in classes if "$" in c and c.split("$")[0] in edge} - seen
        seen = seen | edge
    if test.startswith(SAVE):
        seen |= {c for c in classes if c.startswith(SAVE.replace(".", "/"))}
    h = hashlib.sha256(roms)
    for c in sorted(seen):
        h.update(c.encode())
        h.update(hashlib.sha256(body(c)).digest())
    return h.hexdigest()


def gradle(*args):
    # The licences page needs every submodule and no test reads it (a worktree often has none), as in CI.
    if not (ROOT / "third_party/melonds/LICENSE").is_file():
        args += ("-x", ":app:licensesAsset")
    return subprocess.run(["./gradlew", *args, "-Pquick"], cwd=ROOT).returncode


def results(module, since):
    for f in glob.glob(str(ROOT / module / "build/test-results/testDebugUnitTest/TEST-*.xml")):
        if os.path.getmtime(f) < since:
            continue
        head = re.search(r"<testsuite [^>]*>", pathlib.Path(f).read_text(errors="ignore"))
        at = dict(re.findall(r'(\w+)="([^"]*)"', head[0])) if head else {}
        yield at.get("name", ""), *(int(at.get(k, 0)) for k in ("tests", "skipped", "failures", "errors"))


def main():
    started = time.time()
    record = pathlib.Path(subprocess.check_output(
        ["git", "rev-parse", "--path-format=absolute", "--git-common-dir"], cwd=ROOT, text=True).strip()) / "pokedaisy-slow-tests.json"
    try:
        passed = json.loads(record.read_text())
    except (OSError, ValueError):
        passed = {}

    checks = subprocess.Popen(["make", "--no-print-directory", "gen-check"], cwd=ROOT, text=True,
                              stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    code = gradle(":shared:compileDebugUnitTestKotlinAndroid", ":shared-ui:compileDebugUnitTestKotlinAndroid",
                  ":app:compileDebugUnitTestKotlin")
    said = checks.communicate()[0]
    if checks.returncode:
        print(said + "\nQuick suite: gen-check FAILED (above), no test was run")
    if code or checks.returncode:
        return code or 1
    built = time.time()
    classes, roms, cache = compiled(), rom_list(), {}
    now = {t: fingerprint(t, classes, roms, cache) for ts in SLOW.values() for t in ts}
    missing = [t for t, h in now.items() if h is None]
    if missing:
        print("quick_suite.py's SLOW names a class that isn't there:", ", ".join(missing))
        return 1
    skip = [] if "--all" in sys.argv else [t for t, h in now.items() if h in passed.get(t, [])]

    # --rerun: some tests read the other modules' sources, which Gradle doesn't know, and would reuse an old pass.
    tasks = [a for m in MODULES for a in (f":{m}:testDebugUnitTest", "--rerun")]
    code = gradle(*tasks, "--continue", "-PskipTests=" + ",".join(skip))
    ran, total, skipped, failed = {}, 0, 0, {m: [] for m in MODULES}
    for m in MODULES:
        for name, n, off, bad, err in results(m, built):
            ran[name] = n - off
            total, skipped = total + n, skipped + off
            if bad + err:
                failed[m].append(name)
    leaky = []
    if code:
        if not any(failed.values()):
            return code   # not a test: the build itself
        for m, names in failed.items():
            if names and gradle(f":{m}:testDebugUnitTest", "--rerun", "-PoneJvmPerClass", *(a for n in names for a in ("--tests", n))) == 0:
                leaky += names
    broken = [n for names in failed.values() for n in names if n not in leaky]

    # Passed with something really run (a machine without the ROMs skips them all): remember this code as good.
    for t, h in now.items():
        if ran.get(t, 0) > 0 and t not in broken:
            passed[t] = ([h] + [x for x in passed.get(t, []) if x != h])[:20]
    tmp = record.with_suffix(f".{os.getpid()}.tmp")
    tmp.write_text(json.dumps(passed, indent=1))
    tmp.replace(record)

    print(f"\nQuick suite: {total} tests, {skipped} skipped, {len(broken)} classes failed, {time.time() - started:.0f} s "
          f"({built - started:.0f} s compiling and gen-check)")
    if skip:
        print("  Slow classes left out, their code is as it last passed: " + ", ".join(t.split(".")[-1] for t in skip))
    if leaky:
        print("  PASSED ONLY ALONE, reset what they lean on in a @Before: " + ", ".join(leaky))
    if broken:
        print("  FAILED: " + ", ".join(broken))
    return 1 if broken else 0


if __name__ == "__main__":
    sys.exit(main())
