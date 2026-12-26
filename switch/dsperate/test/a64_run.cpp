/* Runs the ARM64 code DSperate's recompiler makes on a PC of another kind, one instruction at a time, for
 * recompiler_test.cpp. Written from the instruction set's encodings, not from DSperate's emitter: only the forms the
 * recompiler uses are here, and any other stops the test. Code outside the code memory is the PC's own (a helper
 * DSperate calls): it is called, and every register a call may lose is then filled with rubbish, x18 always, as the
 * console may. Slow, and exact. */
#include "a64_run.h"
#include "../code_memory.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>

typedef uint32_t u32;
typedef int32_t s32;
typedef uint64_t u64;
typedef int64_t s64;

struct Two { const void *a, *b; };
extern "C" Two ds_slice_next(void *scheduler); // two results, in x0 and x1

namespace {

constexpr u64 RUBBISH = 0xBAD0BAD0BAD0BAD0ull;
constexpr u64 RETURN = 0xFFFFFFFFFFFFFFF0ull; // the link register the code was entered with

struct Cpu {
  u64 x[32] = {}; // x[31] is the stack pointer; the zero register is handled where an instruction names it
  u32 nzcv = 0;   // bits 31..28
  u64 pc = 0;
};

[[noreturn]] void stop(const Cpu &c, u32 w, const char *why) {
  fprintf(stderr, "a64_run: %s: %08x at code+%llx\n", why, w,
          (unsigned long long)(c.pc - reinterpret_cast<u64>(pd_switch::code.base)));
  abort();
}

inline u64 mask(bool sf, u64 v) { return sf ? v : static_cast<u32>(v); }
inline s64 sext(u64 v, int bits) { return static_cast<s64>(v << (64 - bits)) >> (64 - bits); }

bool holds(u32 nzcv, u32 cond) {
  const bool n = nzcv >> 31 & 1, z = nzcv >> 30 & 1, c = nzcv >> 29 & 1, v = nzcv >> 28 & 1;
  bool r = true;
  switch (cond >> 1) {
    case 0: r = z; break;
    case 1: r = c; break;
    case 2: r = n; break;
    case 3: r = v; break;
    case 4: r = c && !z; break;
    case 5: r = n == v; break;
    case 6: r = n == v && !z; break;
    case 7: return true;
  }
  return cond & 1 ? !r : r;
}

u64 add(bool sf, u64 a, u64 b, bool carry, u32 *flags) {
  a = mask(sf, a);
  b = mask(sf, b);
  const u64 r = mask(sf, a + b + carry);
  if (flags) {
    const int top = sf ? 63 : 31;
    const bool c = sf ? (r < a || (carry && r == a)) : (a + b + carry) >> 32 != 0;
    const bool v = ((a ^ r) & (b ^ r)) >> top & 1;
    *flags = static_cast<u32>(r >> top & 1) << 31 | static_cast<u32>(r == 0) << 30 | static_cast<u32>(c) << 29 |
             static_cast<u32>(v) << 28;
  }
  return r;
}

u64 shifted(bool sf, u64 v, u32 kind, u32 n) {
  v = mask(sf, v);
  const u32 bits = sf ? 64 : 32;
  if (!n) return v;
  switch (kind) {
    case 0: return mask(sf, v << n);
    case 1: return v >> n;
    case 2: return mask(sf, static_cast<u64>(sext(v, bits) >> n));
    default: return mask(sf, v >> n | v << (bits - n));
  }
}

/* A logical immediate, and a bitfield move's two masks. */
void bit_masks(const Cpu &c, u32 w, bool sf, u32 n, u32 imms, u32 immr, u64 *wmask, u64 *tmask) {
  int len = -1;
  for (int i = 6; i >= 0 && len < 0; i--)
    if ((n << 6 | (~imms & 63)) >> i & 1) len = i;
  if (len < 1) stop(c, w, "a reserved bit mask");
  const u32 esize = 1u << len, levels = esize - 1, s = imms & levels, r = immr & levels, d = (s - r) & levels;
  const auto ones = [](u32 k) { return k >= 64 ? ~0ull : (1ull << k) - 1; };
  u64 we = ones(s + 1), te = ones(d + 1);
  if (r) we = (we >> r | we << (esize - r)) & ones(esize);
  for (u32 at = esize; at < 64; at *= 2) {
    we |= we << at;
    te |= te << at;
  }
  *wmask = mask(sf, we);
  *tmask = mask(sf, te);
}

/* Reads of the code memory go through its reading side and writes anywhere to the address asked for, so a write the
 * recompiler makes to its reading side faults here as it would on the console. */
template <class T> u64 load(u64 at) {
  T v;
  memcpy(&v, reinterpret_cast<const void *>(at), sizeof v);
  return static_cast<u64>(v);
}
void store(u64 at, u64 v, int size) { memcpy(reinterpret_cast<void *>(at), &v, static_cast<size_t>(size)); }

void call(Cpu &c, u64 fn) {
  if (fn == reinterpret_cast<u64>(&ds_slice_next)) {
    const Two r = ds_slice_next(reinterpret_cast<void *>(c.x[0]));
    c.x[0] = reinterpret_cast<u64>(r.a);
    c.x[1] = reinterpret_cast<u64>(r.b);
  } else {
    c.x[0] = reinterpret_cast<u64 (*)(u64, u64, u64, u64)>(fn)(c.x[0], c.x[1], c.x[2], c.x[3]);
    c.x[1] = RUBBISH;
  }
  for (int i = 2; i <= 18; i++) c.x[i] = RUBBISH;
  c.nzcv ^= 0xF0000000u;
}

void go(Cpu &c) {
  using pd_switch::code;
  const u64 lo = reinterpret_cast<u64>(code.base), size = code.size;
  u64 *const x = c.x;
  const auto zr = [&](u32 r) { return r == 31 ? 0 : x[r]; };
  const auto put = [&](u32 r, bool sf, u64 v) { if (r != 31) x[r] = mask(sf, v); };
  for (;;) {
    if (c.pc - lo >= size) {
      if (c.pc == RETURN) return;
      const u64 back = x[30]; // a branch out of the code memory is a call that returns to x30
      call(c, c.pc);
      c.pc = back;
      continue;
    }
    const u32 w = static_cast<u32>(load<u32>(c.pc));
    const bool sf = w >> 31;
    const u32 rd = w & 31, rn = w >> 5 & 31, rm = w >> 16 & 31;
    u64 next = c.pc + 4;
    if ((w & 0x7C000000) == 0x14000000) { // b, bl
      if (sf) x[30] = next;
      next = c.pc + static_cast<u64>(sext(w & 0x3FFFFFF, 26) * 4);
    } else if ((w & 0xFF000010) == 0x54000000) { // b.cond
      if (holds(c.nzcv, w & 15)) next = c.pc + static_cast<u64>(sext(w >> 5 & 0x7FFFF, 19) * 4);
    } else if ((w & 0x7E000000) == 0x34000000) { // cbz, cbnz
      if ((mask(sf, zr(rd)) != 0) == (w >> 24 & 1)) next = c.pc + static_cast<u64>(sext(w >> 5 & 0x7FFFF, 19) * 4);
    } else if ((w & 0x7E000000) == 0x36000000) { // tbz, tbnz
      const u32 bit = (w >> 31) << 5 | (w >> 19 & 31);
      if ((zr(rd) >> bit & 1) == (w >> 24 & 1)) next = c.pc + static_cast<u64>(sext(w >> 5 & 0x3FFF, 14) * 4);
    } else if ((w & 0xFF9FFC1F) == 0xD61F0000) { // br, blr, ret
      const u64 to = zr(rn);
      if ((w >> 21 & 3) == 3) stop(c, w, "unknown branch");
      if ((w >> 21 & 3) == 1) x[30] = next;
      next = to;
    } else if ((w & 0xFFFFFFE0) == 0xD53B4200) { // mrs nzcv
      put(rd, true, c.nzcv);
    } else if ((w & 0xFFFFFFE0) == 0xD51B4200) { // msr nzcv
      c.nzcv = static_cast<u32>(zr(rd)) & 0xF0000000u;
    } else if (w == 0xD503201F) { // nop
    } else if ((w & 0x1F800000) == 0x12800000) { // movn, movz, movk
      const u32 op = w >> 29 & 3, sh = (w >> 21 & 3) * 16;
      const u64 imm = static_cast<u64>(w >> 5 & 0xFFFF) << sh;
      if (op == 1 || (!sf && sh > 16)) stop(c, w, "unknown move");
      put(rd, sf, op == 0 ? ~imm : op == 2 ? imm : (zr(rd) & ~(0xFFFFull << sh)) | imm);
    } else if ((w & 0x1F800000) == 0x11000000) { // add, sub: immediate (31 is the stack pointer, but for flags' rd)
      const u64 imm = static_cast<u64>(w >> 10 & 0xFFF) << (w >> 22 & 1 ? 12 : 0);
      const bool sub = w >> 30 & 1, s = w >> 29 & 1;
      const u64 r = add(sf, x[rn], sub ? ~imm : imm, sub, s ? &c.nzcv : nullptr);
      if (s) put(rd, sf, r);
      else x[rd] = r;
    } else if ((w & 0x1F200000) == 0x0B000000) { // add, sub: shifted register
      const u64 b = shifted(sf, zr(rm), w >> 22 & 3, w >> 10 & 63);
      const bool sub = w >> 30 & 1;
      if ((w >> 22 & 3) == 3 || (!sf && (w >> 15 & 1))) stop(c, w, "unknown shift");
      put(rd, sf, add(sf, zr(rn), sub ? ~b : b, sub, w >> 29 & 1 ? &c.nzcv : nullptr));
    } else if ((w & 0xFFE0E000) == 0x8B204000) { // add x, x, w uxtw
      x[rd] = x[rn] + (static_cast<u64>(static_cast<u32>(zr(rm))) << (w >> 10 & 7));
    } else if ((w & 0x1FE0FC00) == 0x1A000000) { // adc, sbc
      const u64 b = zr(rm);
      put(rd, sf, add(sf, zr(rn), w >> 30 & 1 ? ~b : b, c.nzcv >> 29 & 1, w >> 29 & 1 ? &c.nzcv : nullptr));
    } else if ((w & 0x1F800000) == 0x12000000 || (w & 0x1F000000) == 0x0A000000) { // logical: immediate, register
      const bool imm = w >> 28 & 1;
      u64 b, unused;
      if (imm) bit_masks(c, w, sf, w >> 22 & 1, w >> 10 & 63, w >> 16 & 63, &b, &unused);
      else {
        b = shifted(sf, zr(rm), w >> 22 & 3, w >> 10 & 63);
        if (w >> 21 & 1) b = ~b;
      }
      const u32 op = w >> 29 & 3;
      const u64 a = zr(rn), r = mask(sf, op == 1 ? a | b : op == 2 ? a ^ b : a & b);
      if (op == 3) c.nzcv = static_cast<u32>(r >> (sf ? 63 : 31) & 1) << 31 | static_cast<u32>(r == 0) << 30;
      if (imm && op != 3) x[rd] = r;
      else put(rd, sf, r);
    } else if ((w & 0x1F800000) == 0x13000000) { // sbfm, bfm, ubfm
      const u32 op = w >> 29 & 3, r = w >> 16 & 63, s = w >> 10 & 63;
      u64 wm, tm;
      bit_masks(c, w, sf, w >> 22 & 1, s, r, &wm, &tm);
      const u64 from = mask(sf, zr(rn)), bot = shifted(sf, from, 3, r) & wm;
      if (op == 0) put(rd, sf, ((from >> s & 1 ? ~0ull : 0) & ~tm) | (bot & tm));
      else if (op == 1) put(rd, sf, (zr(rd) & ~tm) | (((zr(rd) & ~wm) | bot) & tm));
      else if (op == 2) put(rd, sf, bot & tm);
      else stop(c, w, "unknown bitfield move");
    } else if ((w & 0xFFE08000) == 0x13800000) { // extr
      const u32 n = w >> 10 & 63;
      const u64 v = static_cast<u64>(static_cast<u32>(zr(rn))) << 32 | static_cast<u32>(zr(rm));
      put(rd, false, v >> n);
    } else if ((w & 0x7FE0F000) == 0x1AC02000) { // lslv, lsrv, asrv, rorv
      put(rd, sf, shifted(sf, zr(rn), w >> 10 & 3, static_cast<u32>(zr(rm)) & (sf ? 63 : 31)));
    } else if ((w & 0xFFFFFC00) == 0x5AC01000) { // clz
      const u32 v = static_cast<u32>(zr(rn));
      put(rd, false, v ? static_cast<u32>(__builtin_clz(v)) : 32);
    } else if ((w & 0xFFFFFC00) == 0x5AC00800) { // rev
      put(rd, false, __builtin_bswap32(static_cast<u32>(zr(rn))));
    } else if ((w & 0x7FE00000) == 0x1B000000) { // madd, msub
      const u64 p = zr(rn) * zr(rm), a = zr(w >> 10 & 31);
      put(rd, sf, w >> 15 & 1 ? a - p : a + p);
    } else if ((w & 0xFF608000) == 0x9B200000) { // smaddl, umaddl
      const u64 p = w >> 23 & 1 ? static_cast<u64>(static_cast<u32>(zr(rn))) * static_cast<u32>(zr(rm))
                                : static_cast<u64>(static_cast<s64>(static_cast<s32>(zr(rn))) * static_cast<s32>(zr(rm)));
      put(rd, true, zr(w >> 10 & 31) + p);
    } else if ((w & 0x3FE00800) == 0x1A800000) { // csel, csinc, csinv, csneg
      u64 b = zr(rm);
      if (w >> 30 & 1) b = ~b;
      if (w >> 10 & 1) b++;
      put(rd, sf, holds(c.nzcv, w >> 12 & 15) ? zr(rn) : b);
    } else if ((w & 0x3FE00410) == 0x3A400000) { // ccmn, ccmp
      const u64 b = w >> 11 & 1 ? rm : zr(rm);
      const bool sub = w >> 30 & 1;
      if (holds(c.nzcv, w >> 12 & 15)) add(sf, zr(rn), sub ? ~b : b, sub, &c.nzcv);
      else c.nzcv = (w & 15) << 28;
    } else if ((w & 0x3B000000) == 0x39000000 || (w & 0x3B000000) == 0x38000000) { // one register to or from memory
      const u32 sz = w >> 30, opc = w >> 22 & 3;
      u64 at = x[rn];
      if (w >> 24 & 1) at += static_cast<u64>(w >> 10 & 0xFFF) << sz;
      else if (w >> 21 & 1) {
        const u32 ext = w >> 13 & 7;
        if ((w >> 10 & 3) != 2 || (ext != 2 && ext != 3)) stop(c, w, "unknown register offset");
        at += (ext == 2 ? static_cast<u32>(zr(rm)) : zr(rm)) << (w >> 12 & 1 ? sz : 0);
      } else {
        const u64 off = static_cast<u64>(sext(w >> 12 & 0x1FF, 9));
        const u32 mode = w >> 10 & 3;
        if (mode == 2) stop(c, w, "unknown load or store");
        if (mode != 1) at += off;
        if (mode) x[rn] = mode == 1 ? at + off : at;
      }
      if (opc == 0) store(at, zr(rd), 1 << sz);
      else if (opc == 1) put(rd, true, sz == 0 ? load<uint8_t>(at) : sz == 1 ? load<uint16_t>(at) : sz == 2 ? load<u32>(at) : load<u64>(at));
      else if (opc == 3 && sz < 2) put(rd, false, sz ? load<int16_t>(at) : load<int8_t>(at));
      else stop(c, w, "unknown load or store");
    } else if ((w & 0x7E000000) == 0x28000000) { // a pair (32 or 64 bits)
      const u32 mode = w >> 23 & 3, rt2 = w >> 10 & 31;
      const int bytes = sf ? 8 : 4;
      const u64 off = static_cast<u64>(sext(w >> 15 & 0x7F, 7) * bytes);
      if (!mode) stop(c, w, "unknown pair");
      const u64 at = mode == 1 ? x[rn] : x[rn] + off;
      const u64 after = x[rn] + off;
      if (w >> 22 & 1) {
        const u64 a = sf ? load<u64>(at) : load<u32>(at), b = sf ? load<u64>(at + 8) : load<u32>(at + 4);
        put(rd, true, a);
        put(rt2, true, b);
      } else {
        store(at, zr(rd), bytes);
        store(at + static_cast<u64>(bytes), zr(rt2), bytes);
      }
      if (mode != 2) x[rn] = after;
    } else {
      stop(c, w, "unknown instruction");
    }
    c.pc = next;
  }
}

} // namespace

void a64_run(const void *entry, const void *x0, const void *x1) {
  static thread_local uint8_t *stack;
  static thread_local u64 sp;
  if (!stack) {
    stack = static_cast<uint8_t *>(calloc(1, 1 << 20));
    sp = (reinterpret_cast<u64>(stack) + (1 << 20)) & ~15ull;
  }
  Cpu c;
  for (int i = 0; i < 31; i++) c.x[i] = RUBBISH + static_cast<u64>(i);
  const u64 was = sp;
  c.x[0] = reinterpret_cast<u64>(x0);
  c.x[1] = reinterpret_cast<u64>(x1);
  c.x[30] = RETURN;
  c.x[31] = sp;
  c.pc = reinterpret_cast<u64>(entry);
  // A helper may enter the code again: that run takes the stack from below this one's.
  sp -= 0x4000;
  go(c);
  sp = was;
  // What a function must hand back as it found it.
  bool kept = c.x[31] == was;
  for (int i = 19; i < 30; i++) kept = kept && c.x[i] == RUBBISH + static_cast<u64>(i);
  if (!kept) stop(c, 0, "a register a function must keep wasn't kept");
}
