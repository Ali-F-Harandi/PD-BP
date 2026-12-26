#!/usr/bin/env python3
"""DSperate's ARM64 recompiler for PokeDaisy's Switch build: python3 dsperate_switch.py DSPERATE/src OUT [--test]

Writes OUT/core/..., checked copies of the few files that need a change (the submodule stays untouched): each edit must
match once, so a DSperate update that moves the code stops the build here. OUT goes before DSperate's src in the
include path, so every file sees the edited headers.

What the Switch needs different (docs/notes/port-switch-vita.md):
 - Code memory. DSperate keeps its code and its lookup tables in one block that can be read, written and run. A homebrew
   program gets the same memory at two addresses instead: one to run and read it at, one to write it at. Every address in
   the recompiler stays the first one, and each write goes through code_rw() (its distance to the second one).
 - x18. DSperate keeps the block's address in it; the console's system doesn't promise a program that register, so the
   two stubs that read it load the address themselves.
 - Fast memory's fault handler goes (its views need Linux; without them DSperate walks its page table).
 - The clock. A program there may read the counter cntpct_el0 (libnx's armGetSystemTick) and not cntvct_el0, which
   DSperate reads: a player's console stopped the program at the first one.
 - The threads that draw go on the cores the emulation isn't on (code_memory.cpp).

--test: for switch/dsperate/test, which runs the code this makes on a PC (a64_run.cpp) in place of calling it.
"""
import sys
from pathlib import Path

src, out = Path(sys.argv[1]), Path(sys.argv[2])
test = "--test" in sys.argv[3:]


def fix(rel, edits):
    text = (src / rel).read_text(encoding="utf-8")
    for old, new in edits:
        if text.count(old) != 1:
            sys.exit(f"dsperate_switch.py: {rel}: expected one {old[:70]!r} (found {text.count(old)}): "
                     "check the edit against this DSperate")
        text = text.replace(old, new)
    dest = out / rel
    dest.parent.mkdir(parents=True, exist_ok=True)
    if not dest.exists() or dest.read_text(encoding="utf-8") != text:
        dest.write_text(text, encoding="utf-8", newline="\n")


def between(rel, start, end):
    """The text from start up to end, for an edit that takes a whole part out."""
    text = (src / rel).read_text(encoding="utf-8")
    if text.count(start) != 1 or end not in text[text.index(start):]:
        sys.exit(f"dsperate_switch.py: {rel}: no single {start[:70]!r} .. {end[:70]!r}: check it against this DSperate")
    a = text.index(start)
    return text[a:text.index(end, a)]


JIT = "core/cpu/jit/"

# ---- every write of code through its second address ----
fix(JIT + "a64/emit.h", [
    ("#include <cstring>\n\nnamespace ds::jit {\n", '''#include <cstring>
#include "code_memory.h"

namespace ds::jit {
using pd_switch::code_rw;
'''),
    ("Emitter(u8* base, size_t cap) : base_(base), cap_(cap), pos_(0) {}",
     "Emitter(u8* base, size_t cap) : base_(base), rw_(code_rw(base)), cap_(cap), pos_(0) {}"),
    ("std::memcpy(base_ + pos_, &w, 4);", "std::memcpy(rw_ + pos_, &w, 4);"),
    ("static void patch(u8* at, u32 w) { std::memcpy(at, &w, 4); }",
     "static void patch(u8* at, u32 w) { std::memcpy(code_rw(at), &w, 4); }"),
    ("    std::memcpy(at, &w, 4);\n", "    std::memcpy(code_rw(at), &w, 4);\n"),
    ("    std::memcpy(base_ + at, &w, 4);\n", "    std::memcpy(rw_ + at, &w, 4);\n"),
    ("  u8* base_;\n", "  u8* base_;\n  u8* rw_;   // where base_ is written\n"),
])
fix(JIT + "a64/translate.cpp", [
    ("std::memcpy(hot_.cur(), cold_buf_, cold_.size());", "std::memcpy(code_rw(hot_.cur()), cold_buf_, cold_.size());"),
])

# ---- x18 left alone ----
fix(JIT + "a64/stubs.cpp", [
    ("  e.ldr_x(R_ARENA, 17, OFF_JC_ARENA);\n", ""),
    ("    e.ldr_x_reg(3, R_ARENA, 2, true, true);\n",
     "    e.mov_imm64(5, reinterpret_cast<u64>(rt.arena));\n    e.ldr_x_reg(3, 5, 2, true, true);\n"),
    ("    e.add_reg(3, R_ARENA, 3, LSL, 0, true);\n", "    e.add_reg(3, 5, 3, LSL, 0, true);\n"),
])
# Nothing else may name it: a use DSperate adds later fails to compile here.
fix(JIT + "a64/convention.h", [
    ("R_TIM = 15, R_ARENA = 18, R_CTX = 29", "R_TIM = 15, R_CTX = 29"),
])

RUNTIME = JIT + "runtime.cpp"
faults = between(RUNTIME, "// ---- fastmem faults ----\n", "bool attach(NDS& nds, bool arm9, bool arm7) {")
fix(RUNTIME, [
    ("#include <sys/mman.h>\n#include <csignal>\n#include <ucontext.h>\n", '#include "code_memory.h"\n'),
    # Half of DSperate's 64 MB: a program started as an applet has little memory.
    ("(64u << 20) : (32u << 20)", "(32u << 20) : (32u << 20)"),
    ("Runtime g_rt;\n", "Runtime g_rt;\nusing pd_switch::code_rw;\n"),
    ("    std::memcpy(b->entry, b->entry_words, backend::ENTRY_PATCH);\n",
     "    std::memcpy(code_rw(b->entry), b->entry_words, backend::ENTRY_PATCH);\n"),
    (faults, ""),
    ('''    void* p = mmap(nullptr, ARENA_BYTES, PROT_READ | PROT_WRITE | PROT_EXEC, MAP_PRIVATE | MAP_ANONYMOUS, -1, 0);
    if (p == MAP_FAILED) { std::fprintf(stderr, "jit: cannot map code arena\\n"); return false; }
    r.arena = static_cast<u8*>(p);
''', '''    r.arena = pd_switch::code_open(ARENA_BYTES);
    if (!r.arena) return false;   // the core runs without the recompiler
'''),
    ("r.cpus[c].lut = reinterpret_cast<u64*>(r.arena + c * LUT_STRIDE);",
     "r.cpus[c].lut = reinterpret_cast<u64*>(code_rw(r.arena + c * LUT_STRIDE));"),
    (between(RUNTIME, "      if (!r.fm_guard) {\n", "      if (r.fm_guard) {\n"), ""),
    ("      if (jc.fastmem) install_fault_handler();\n", ""),
    # The code memory goes back with the game: the next program loads into this same process.
    ('''    (c == 0 ? nds.run_arm9 : nds.run_arm7) = &interp::run;
    jc.ctx = nullptr;
  }
''', '''    (c == 0 ? nds.run_arm9 : nds.run_arm7) = &interp::run;
    jc.ctx = nullptr;
  }
  if (!g_rt.arena || g_rt.cpus[0].ctx || g_rt.cpus[1].ctx) return;
  reset_arena();
  for (JitCpu& jc : g_rt.cpus) jc.lut = nullptr;
  g_rt.arena = nullptr;
  g_rt.pos = g_rt.cap = g_rt.stubs_end = 0;
  pd_switch::code_close();
'''),
] + ([
    ('#include "core/nds.h"\n', '#include "core/nds.h"\n#include "test/a64_run.h"\n'),
    ("r.enter(&cpu, lookup(cpu));",
     "const void* native = lookup(cpu); a64_run(reinterpret_cast<const void*>(r.enter), &cpu, native);"),
    ("g_rt.run_loop(scheduler);", "a64_run(reinterpret_cast<const void*>(g_rt.run_loop), scheduler, nullptr);"),
] if test else []))

# ---- the clock ----
fix("core/profile.h", [('asm volatile("mrs %0, cntvct_el0"', 'asm volatile("mrs %0, cntpct_el0"')])
# A PC can't show this one, so a use of it that DSperate adds later stops the build here.
for f in sorted((src / "core").rglob("*")):
    rel = f.relative_to(src).as_posix()
    if f.suffix in (".h", ".cpp", ".S", ".inc") and rel != "core/profile.h" \
            and "cntvct_el0" in f.read_text(encoding="utf-8", errors="replace"):
        sys.exit(f"dsperate_switch.py: {rel}: reads cntvct_el0, which the console doesn't allow")

# ---- the drawing threads' cores ----
place = between("core/host_cores.cpp", "void place_current_thread(ThreadRole role, u32 index) {\n",
                "void place_foreign_threads() {")
fix("core/host_cores.cpp", [
    ('#include "core/host_cores.h"\n', '#include "core/host_cores.h"\n#include "code_memory.h"\n'),
    (place, '''void place_current_thread(ThreadRole role, u32 index) {
  pd_switch::place_thread(role == ThreadRole::Band ? static_cast<int>(index) : role == ThreadRole::EngineA ? 0 : 1);
}

'''),
    # The cores a program has: 0, 1 and 2 (the system keeps the last).
    ("  const u32 hc = std::thread::hardware_concurrency();\n  return hc ? hc : 4u;\n", "  return 3u;\n"),
])

if test:
    # The console's timing model, which DSperate has for its ARM64 recompiler alone.
    fix("core/cpu/timing_mode.h", [("#if DSPERATE_JIT && !defined(__aarch64__)", "#if 0")])
if test and sys.platform in ("win32", "cygwin", "msys"):
    # A Windows PC's C library has aligned memory under other names, and its assembler has other section names.
    fix("core/mem/page_table.h", [
        ("if (owned) std::free(p);", "if (owned) _aligned_free(p);"),
        ("std::aligned_alloc(PAGE_SIZE, n)", "_aligned_malloc(n, PAGE_SIZE)"),
    ])
    for rel, section in (("core/io/dsi_font.cpp", "dsi_font"), ("core/cheat/analog_db.cpp", "analog_db")):
        fix(rel, [
            (f'.section .rodata.dsperate_{section},\\"a\\",%progbits\\n', f'.section .rdata$dsperate_{section},\\"dr\\"\\n'),
            ('"\\t.previous\\n"', '"\\t.text\\n"'),
        ])
