// The Game Boy's CPU for a weak device: mGBA's SM83Run with the stretches between hardware events run whole.
//
// mGBA 0.10.5 steps the CPU a machine cycle at a time through two calls by pointer (the bus access, then what the
// instruction does next), each cycle checked against the next event four times. On an Old 3DS (268 MHz, no L2 cache)
// that alone was more than a refresh of a Game Boy Color game. Almost every instruction falls between two events, where
// nobody can see in which cycle of it something happened: those are run here in one go. What's left to mGBA's own step
// (SM83Tick), unchanged: an instruction an event lands in, interrupts, EI / DI / HALT / STOP, a sprite DMA, code outside
// the cartridge, and I/O in the middle of an instruction. An I/O access in an instruction's last cycle is done here with
// the clock where mGBA has it, and the rest of that cycle checks the events as mGBA does.
//
// The result is mGBA's, exactly: 3ds/test/gb_core_test.c runs both side by side and compares the registers, the clock,
// every memory and the picture after each frame (`make -C 3ds test-gb-core`).
//
// core.c's SM83Run is compiled as pd_sm83_run (the CMakeLists), so runFrame and runLoop come here; step() stays mGBA's.
#include <stdbool.h>
#include <stdint.h>

#include <mgba/internal/gb/gb.h>
#include <mgba/internal/gb/io.h>
#include <mgba/internal/gb/memory.h>
#include <mgba/internal/sm83/sm83.h>

#define LIKELY_(x) __builtin_expect(!!(x), 1)
#define UNLIKELY_(x) __builtin_expect(!!(x), 0)

// The rest of the machine cycle whose bus access was just made, as _SM83TickInternal has it, the instruction having
// nothing left to do. True = an event was handled in it.
static bool finish_cycle(struct SM83Core* cpu) {
    const int t = cpu->tMultiplier;
    bool events = false;
    if (cpu->cycles + t * 2 >= cpu->nextEvent) {
        if (cpu->cycles >= cpu->nextEvent) cpu->irqh.processEvents(cpu);
        cpu->cycles += t;
        ++cpu->executionState;
        if (cpu->cycles >= cpu->nextEvent) cpu->irqh.processEvents(cpu);
        cpu->cycles += t;
        ++cpu->executionState;
        if (cpu->cycles >= cpu->nextEvent) cpu->irqh.processEvents(cpu);
        events = true;
    } else {
        cpu->cycles += t * 2;
    }
    cpu->executionState = SM83_CORE_FETCH;
    cpu->cycles += t;
    return events;
}

// Where each 4 KB of the bus can be read / written straight from memory (a pointer the address is added to), NULL
// where mGBA's own GBLoad8 / GBStore8 must do it. Good until an event, a bank switch or an I/O write.
struct pages {
    const uint8_t* rd[16];
    uint8_t* wr[16];
};

static void map_pages(struct pages* p, struct GB* gb) {
    struct GBMemory* m = &gb->memory;
    const bool plain = m->mbcType != GB_MBC6 && m->mbcType != GB_UNL_NT_NEW;
    const uint8_t* bank0 = !m->mbcReadBank0 && m->romSize >= 0x8000 ? m->romBase : NULL;
    const uint8_t* bank1 = !m->mbcReadBank1 && plain && m->romSize >= 0x8000 ? m->romBank - 0x4000 : NULL;
    const uint8_t* vram = gb->video.mode != 3 ? gb->video.vramBank - 0x8000 : NULL;
    const uint8_t* sram = !m->rtcAccess && !m->mbcRead && m->sramAccess && m->sram ? m->sramBank - 0xA000 : NULL;
    uint8_t* wram = m->wram - 0xC000;
    uint8_t* wramBank = m->wramBank - 0xD000;
    p->rd[0] = p->rd[1] = p->rd[2] = p->rd[3] = bank0;
    p->rd[4] = p->rd[5] = p->rd[6] = p->rd[7] = bank1;
    p->rd[8] = p->rd[9] = vram;
    p->rd[10] = p->rd[11] = sram;
    p->rd[12] = m->mbcReadHigh ? NULL : wram;
    p->rd[13] = m->mbcReadHigh ? NULL : wramBank;
    p->wr[12] = m->mbcWriteHigh ? NULL : wram;
    p->wr[13] = m->mbcWriteHigh ? NULL : wramBank;
}

// The interrupt that's due, where nothing else happens in its five cycles and the stack is plain memory: the return
// address pushed, the interrupt's flag taken back, on to its vector. False = mGBA's to do.
static bool take_irq(struct SM83Core* cpu) {
    struct GB* gb = (struct GB*) cpu->master;
    struct GBMemory* mem = &gb->memory;
    const int cycles = 20 * cpu->tMultiplier;
    if (cpu->cycles + cycles - cpu->tMultiplier >= cpu->nextEvent || mem->dmaRemaining) return false;
    const uint16_t lo = (uint16_t) (cpu->sp - 2);
    uint8_t* stack;
    if (lo >= 0xFF80 && lo < 0xFFFE) stack = mem->hram + (lo - 0xFF80);
    else if (mem->mbcWriteHigh) return false;
    else if (lo >= 0xD000 && lo < 0xDFFF) stack = mem->wramBank + (lo - 0xD000);
    else if (lo >= 0xC000 && lo < 0xCFFF) stack = mem->wram + (lo - 0xC000);
    else return false;
    mem->ime = false;
    cpu->irqPending = false;
    cpu->halted = false;
    stack[1] = (uint8_t) (cpu->pc >> 8);
    stack[0] = (uint8_t) cpu->pc;
    cpu->sp = lo;
    cpu->pc = cpu->irqh.irqVector(cpu);
    cpu->memory.setActiveRegion(cpu, cpu->pc);
    cpu->cycles += cycles;
    return true;
}

// Runs whole instructions until one has to go to mGBA's step: that one is left to fetch. True = an event was handled
// (an I/O access's cycle ran into it).
static bool run_whole(struct SM83Core* cpu) {
    struct GB* gb = (struct GB*) cpu->master;
    struct GBMemory* mem = &gb->memory;
    uint8_t* const hram = mem->hram - 0x80; // [0x80..0xFE]
    const int shift = cpu->tMultiplier == 2 ? 3 : 2; // clocks of a machine cycle, as a shift
    struct pages pages;
    pages.rd[14] = pages.rd[15] = NULL;
    for (int i = 0; i < 16; i++) pages.wr[i] = NULL;

    uint32_t a, bc, de, hl, sp, pc;
    uint32_t zr, cy, hx, sub;   // Z = !(zr & 0xFF), C = cy (0 / 1), H = hx bit 4, N = sub (0 / 1)
    const uint8_t* code;        // code[pc]
    uint32_t start, end;        // where code is good
    int left;                   // whole machine cycles before an event could be seen
    int left0;
    uint32_t op, v, addr;

#define B (bc >> 8)
#define C (bc & 0xFF)
#define D (de >> 8)
#define E (de & 0xFF)
#define H (hl >> 8)
#define L (hl & 0xFF)
#define SET_B(x) (bc = (bc & 0xFF) | ((uint32_t) (x) << 8))
#define SET_C(x) (bc = (bc & 0xFF00) | (uint32_t) (x))
#define SET_D(x) (de = (de & 0xFF) | ((uint32_t) (x) << 8))
#define SET_E(x) (de = (de & 0xFF00) | (uint32_t) (x))
#define SET_H(x) (hl = (hl & 0xFF) | ((uint32_t) (x) << 8))
#define SET_L(x) (hl = (hl & 0xFF00) | (uint32_t) (x))
#define FLAGS() ((uint32_t) (!(zr & 0xFF)) << 7 | sub << 6 | (hx & 0x10) << 1 | cy << 4)
#define IMM8 code[pc + 1]
#define IMM16 (code[pc + 1] | (uint32_t) code[pc + 2] << 8)

// The machine as mGBA keeps it, with `used` machine cycles of the instruction at `pc` still to add.
#define SYNC() do { \
        cpu->a = (uint8_t) a; cpu->f.packed = (uint8_t) FLAGS(); \
        cpu->bc = (uint16_t) bc; cpu->de = (uint16_t) de; cpu->hl = (uint16_t) hl; \
        cpu->sp = (uint16_t) sp; cpu->pc = (uint16_t) pc; \
        cpu->cycles += (left0 - left) << shift; left0 = left; \
    } while (0)

enter:
    if (cpu->irqPending && !take_irq(cpu)) return false;
    if (mem->dmaRemaining) return false;
    pc = cpu->pc;
    // Only the cartridge's plain code: setActiveRegion's own answer for this address, blocked bus and odd mappers left out.
    if (pc >= 0x8000 || cpu->memory.activeMask != 0x3FFF || mem->romSize < 0x8000) return false;
    if (pc < 0x4000) {
        if (mem->mbcReadBank0 || cpu->memory.activeRegion != mem->romBase) return false;
        start = 0, end = 0x4000;
        code = mem->romBase;
    } else {
        if (mem->mbcReadBank1 || cpu->memory.activeRegion != mem->romBank) return false;
        start = 0x4000, end = 0x8000;
        code = mem->romBank - 0x4000;
    }
    // An instruction of n cycles from here sees no event while cycles + 4nt - t < nextEvent (the last check in its last
    // cycle is at 3t): the whole cycles that leaves.
    left = (cpu->nextEvent + cpu->tMultiplier - cpu->cycles - 1) >> shift;
    if (left <= 0) return false;
    // No instruction is longer in bytes than in cycles: the code can't run past its bank before `left` is out.
    if (left > (int) (end - pc)) left = (int) (end - pc);
    left0 = left;
    map_pages(&pages, gb);
    a = cpu->a;
    bc = cpu->bc;
    de = cpu->de;
    hl = cpu->hl;
    sp = cpu->sp;
    {
        uint32_t f = cpu->f.packed;
        zr = !(f & 0x80);
        sub = (f >> 6) & 1;
        hx = (f >> 1) & 0x10;
        cy = (f >> 4) & 1;
    }

#define OP(x) [0x##x] = &&op_##x
#define ROW(h) OP(h##0), OP(h##1), OP(h##2), OP(h##3), OP(h##4), OP(h##5), OP(h##6), OP(h##7), \
               OP(h##8), OP(h##9), OP(h##A), OP(h##B), OP(h##C), OP(h##D), OP(h##E), OP(h##F)
    static const void* const ops[256] = {
        ROW(0), ROW(1), ROW(2), ROW(3), ROW(4), ROW(5), ROW(6), ROW(7),
        ROW(8), ROW(9), ROW(A), ROW(B), ROW(C), ROW(D), ROW(E), ROW(F),
    };

#define NEXT() do { op = code[pc]; goto *ops[op]; } while (0)
// The instruction's cycles, or out to mGBA's step with it still to fetch.
#define TAKE(n) do { if (UNLIKELY_((left -= (n)) < 0)) { left += (n); goto out; } } while (0)
// After a jump: still in this bank, and not so near its end that `left` could run past it.
#define JUMPED() do { \
        if (UNLIKELY_(pc - start >= end - start || (uint32_t) left > end - pc)) goto moved; \
        NEXT(); \
    } while (0)

// A read in an instruction's last cycle (n cycles, len bytes): straight from memory, else through mGBA with the clock at that cycle.
#define READ_LAST(dst, at, n, len) do { \
        const uint8_t* page_ = pages.rd[(at) >> 12]; \
        if (LIKELY_(page_ != NULL)) { (dst) = page_[(at)]; } \
        else if ((at) >= 0xFF80 && (at) != 0xFFFF) { (dst) = hram[(at) & 0xFF]; } \
        else { \
            uint32_t at_ = (at); \
            pc += (len); SYNC(); \
            cpu->cycles -= (1 << shift) - cpu->tMultiplier; /* the last cycle's first quarter */ \
            cpu->executionState = SM83_CORE_IDLE_0; \
            (dst) = cpu->memory.load8(cpu, (uint16_t) at_); \
            slow = true; \
        } \
    } while (0)
// What comes after such a read once its value is where it goes: on, or the rest of that cycle as mGBA has it.
#define READ_DONE(len) do { \
        if (UNLIKELY_(slow)) goto after_io; \
        pc += (len); NEXT(); \
    } while (0)
#define WRITE_LAST(at, val, len) do { \
        uint32_t at_ = (at); \
        uint8_t* page_ = pages.wr[at_ >> 12]; \
        if (LIKELY_(page_ != NULL)) { page_[at_] = (uint8_t) (val); pc += (len); NEXT(); } \
        if (at_ >= 0xFF80 && at_ != 0xFFFF) { hram[at_ & 0xFF] = (uint8_t) (val); pc += (len); NEXT(); } \
        v = (val); addr = at_; pc += (len); \
        if (addr < 0xA000 && addr >= 0x8000) goto write_vram; \
        goto write_io; \
    } while (0)
// Memory an instruction reads or writes before its last cycle: only where it's plain, else the instruction is mGBA's.
#define PLAIN_RD(ptr, at, n) do { \
        uint32_t at_ = (at); \
        const uint8_t* page_ = pages.rd[at_ >> 12]; \
        if (LIKELY_(page_ != NULL)) (ptr) = page_ + at_; \
        else if (at_ >= 0xFF80 && at_ != 0xFFFF) (ptr) = hram + (at_ & 0xFF); \
        else { left += (n); goto out; } \
    } while (0)
#define PLAIN_WR(ptr, at, n) do { \
        uint32_t at_ = (at); \
        uint8_t* page_ = pages.wr[at_ >> 12]; \
        if (LIKELY_(page_ != NULL)) (ptr) = page_ + at_; \
        else if (at_ >= 0xFF80 && at_ != 0xFFFF) (ptr) = hram + (at_ & 0xFF); \
        else { left += (n); goto out; } \
    } while (0)

    bool slow = false;
    NEXT();

#define ALU_ADD(x) do { uint32_t y_ = (x), r_ = a + y_; hx = a ^ y_ ^ r_; cy = r_ >> 8; zr = a = r_ & 0xFF; sub = 0; } while (0)
#define ALU_ADC(x) do { uint32_t y_ = (x), r_ = a + y_ + cy; hx = a ^ y_ ^ r_; cy = r_ >> 8; zr = a = r_ & 0xFF; sub = 0; } while (0)
#define ALU_SUB(x) do { uint32_t y_ = (x), r_ = a - y_; hx = a ^ y_ ^ r_; cy = r_ >> 31; zr = a = r_ & 0xFF; sub = 1; } while (0)
#define ALU_SBC(x) do { uint32_t y_ = (x), r_ = a - y_ - cy; hx = a ^ y_ ^ r_; cy = r_ >> 31; zr = a = r_ & 0xFF; sub = 1; } while (0)
#define ALU_AND(x) do { zr = a = a & (x); hx = 0x10; cy = 0; sub = 0; } while (0)
#define ALU_XOR(x) do { zr = a = a ^ (x); hx = 0; cy = 0; sub = 0; } while (0)
#define ALU_OR(x) do { zr = a = a | (x); hx = 0; cy = 0; sub = 0; } while (0)
#define ALU_CP(x) do { uint32_t y_ = (x), r_ = a - y_; hx = a ^ y_ ^ r_; cy = r_ >> 31; zr = r_ & 0xFF; sub = 1; } while (0)

#define ALU_ROW(o0, o1, o2, o3, o4, o5, o6, o7, imm, DO) \
    op_##o0: TAKE(1); DO(B); pc += 1; NEXT(); \
    op_##o1: TAKE(1); DO(C); pc += 1; NEXT(); \
    op_##o2: TAKE(1); DO(D); pc += 1; NEXT(); \
    op_##o3: TAKE(1); DO(E); pc += 1; NEXT(); \
    op_##o4: TAKE(1); DO(H); pc += 1; NEXT(); \
    op_##o5: TAKE(1); DO(L); pc += 1; NEXT(); \
    op_##o6: TAKE(2); READ_LAST(v, hl, 2, 1); DO(v); READ_DONE(1); \
    op_##o7: TAKE(1); v = a; DO(v); pc += 1; NEXT(); \
    op_##imm: TAKE(2); v = IMM8; DO(v); pc += 2; NEXT();

    ALU_ROW(80, 81, 82, 83, 84, 85, 86, 87, C6, ALU_ADD)
    ALU_ROW(88, 89, 8A, 8B, 8C, 8D, 8E, 8F, CE, ALU_ADC)
    ALU_ROW(90, 91, 92, 93, 94, 95, 96, 97, D6, ALU_SUB)
    ALU_ROW(98, 99, 9A, 9B, 9C, 9D, 9E, 9F, DE, ALU_SBC)
    ALU_ROW(A0, A1, A2, A3, A4, A5, A6, A7, E6, ALU_AND)
    ALU_ROW(A8, A9, AA, AB, AC, AD, AE, AF, EE, ALU_XOR)
    ALU_ROW(B0, B1, B2, B3, B4, B5, B6, B7, F6, ALU_OR)
    ALU_ROW(B8, B9, BA, BB, BC, BD, BE, BF, FE, ALU_CP)

#define SET_A(x) (a = (x))
#define LD_ROW(o0, o1, o2, o3, o4, o5, o6, o7, imm, SET) \
    op_##o0: TAKE(1); v = B; SET(v); pc += 1; NEXT(); \
    op_##o1: TAKE(1); v = C; SET(v); pc += 1; NEXT(); \
    op_##o2: TAKE(1); v = D; SET(v); pc += 1; NEXT(); \
    op_##o3: TAKE(1); v = E; SET(v); pc += 1; NEXT(); \
    op_##o4: TAKE(1); v = H; SET(v); pc += 1; NEXT(); \
    op_##o5: TAKE(1); v = L; SET(v); pc += 1; NEXT(); \
    op_##o6: TAKE(2); READ_LAST(v, hl, 2, 1); SET(v); READ_DONE(1); \
    op_##o7: TAKE(1); SET(a); pc += 1; NEXT(); \
    op_##imm: TAKE(2); v = IMM8; SET(v); pc += 2; NEXT();

    LD_ROW(40, 41, 42, 43, 44, 45, 46, 47, 06, SET_B)
    LD_ROW(48, 49, 4A, 4B, 4C, 4D, 4E, 4F, 0E, SET_C)
    LD_ROW(50, 51, 52, 53, 54, 55, 56, 57, 16, SET_D)
    LD_ROW(58, 59, 5A, 5B, 5C, 5D, 5E, 5F, 1E, SET_E)
    LD_ROW(60, 61, 62, 63, 64, 65, 66, 67, 26, SET_H)
    LD_ROW(68, 69, 6A, 6B, 6C, 6D, 6E, 6F, 2E, SET_L)
    LD_ROW(78, 79, 7A, 7B, 7C, 7D, 7E, 7F, 3E, SET_A)

op_70: TAKE(2); WRITE_LAST(hl, B, 1);
op_71: TAKE(2); WRITE_LAST(hl, C, 1);
op_72: TAKE(2); WRITE_LAST(hl, D, 1);
op_73: TAKE(2); WRITE_LAST(hl, E, 1);
op_74: TAKE(2); WRITE_LAST(hl, H, 1);
op_75: TAKE(2); WRITE_LAST(hl, L, 1);
op_77: TAKE(2); WRITE_LAST(hl, a, 1);
op_36: TAKE(3); WRITE_LAST(hl, IMM8, 2);
op_02: TAKE(2); WRITE_LAST(bc, a, 1);
op_12: TAKE(2); WRITE_LAST(de, a, 1);
op_22: TAKE(2); addr = hl; hl = (hl + 1) & 0xFFFF; WRITE_LAST(addr, a, 1);
op_32: TAKE(2); addr = hl; hl = (hl - 1) & 0xFFFF; WRITE_LAST(addr, a, 1);
op_EA: TAKE(4); WRITE_LAST(IMM16, a, 3);
op_E0: TAKE(3); WRITE_LAST(0xFF00 | IMM8, a, 2);
op_E2: TAKE(2); WRITE_LAST(0xFF00 | C, a, 1);

op_0A: TAKE(2); READ_LAST(v, bc, 2, 1); a = v; READ_DONE(1);
op_1A: TAKE(2); READ_LAST(v, de, 2, 1); a = v; READ_DONE(1);
op_2A: TAKE(2); addr = hl; hl = (hl + 1) & 0xFFFF; READ_LAST(v, addr, 2, 1); a = v; READ_DONE(1);
op_3A: TAKE(2); addr = hl; hl = (hl - 1) & 0xFFFF; READ_LAST(v, addr, 2, 1); a = v; READ_DONE(1);
op_FA: TAKE(4); addr = IMM16; READ_LAST(v, addr, 4, 3); a = v; READ_DONE(3);
op_F0: TAKE(3); addr = 0xFF00 | IMM8; READ_LAST(v, addr, 3, 2); a = v; READ_DONE(2);
op_F2: TAKE(2); addr = 0xFF00 | C; READ_LAST(v, addr, 2, 1); a = v; READ_DONE(1);

op_00: TAKE(1); pc += 1; NEXT();
op_01: TAKE(3); bc = IMM16; pc += 3; NEXT();
op_11: TAKE(3); de = IMM16; pc += 3; NEXT();
op_21: TAKE(3); hl = IMM16; pc += 3; NEXT();
op_31: TAKE(3); sp = IMM16; pc += 3; NEXT();
op_03: TAKE(2); bc = (bc + 1) & 0xFFFF; pc += 1; NEXT();
op_13: TAKE(2); de = (de + 1) & 0xFFFF; pc += 1; NEXT();
op_23: TAKE(2); hl = (hl + 1) & 0xFFFF; pc += 1; NEXT();
op_33: TAKE(2); sp = (sp + 1) & 0xFFFF; pc += 1; NEXT();
op_0B: TAKE(2); bc = (bc - 1) & 0xFFFF; pc += 1; NEXT();
op_1B: TAKE(2); de = (de - 1) & 0xFFFF; pc += 1; NEXT();
op_2B: TAKE(2); hl = (hl - 1) & 0xFFFF; pc += 1; NEXT();
op_3B: TAKE(2); sp = (sp - 1) & 0xFFFF; pc += 1; NEXT();
op_F9: TAKE(2); sp = hl; pc += 1; NEXT();

// H of a 16-bit ADD is bit 12's carry in.
#define ADD_HL(x) do { uint32_t y_ = (x), r_ = hl + y_; hx = (hl ^ y_ ^ r_) >> 8; cy = r_ >> 16; hl = r_ & 0xFFFF; sub = 0; } while (0)
op_09: TAKE(2); ADD_HL(bc); pc += 1; NEXT();
op_19: TAKE(2); ADD_HL(de); pc += 1; NEXT();
op_29: TAKE(2); v = hl; ADD_HL(v); pc += 1; NEXT();
op_39: TAKE(2); ADD_HL(sp); pc += 1; NEXT();
op_E8:
op_F8: {
        TAKE(op == 0xE8 ? 4 : 3);
        uint32_t d = (uint32_t) (int8_t) IMM8, r = sp + d;
        hx = (sp & 0xF) + (d & 0xF);
        cy = ((sp & 0xFF) + (d & 0xFF)) >> 8;
        zr = 1;
        sub = 0;
        if (op == 0xE8) sp = r & 0xFFFF;
        else hl = r & 0xFFFF;
        pc += 2;
        NEXT();
    }

#define INC8(x, SET) do { v = ((x) + 1) & 0xFF; hx = (v & 0xF) ? 0 : 0x10; zr = v; sub = 0; SET(v); } while (0)
#define DEC8(x, SET) do { v = (x); hx = (v & 0xF) ? 0 : 0x10; v = (v - 1) & 0xFF; zr = v; sub = 1; SET(v); } while (0)
op_04: TAKE(1); INC8(B, SET_B); pc += 1; NEXT();
op_0C: TAKE(1); INC8(C, SET_C); pc += 1; NEXT();
op_14: TAKE(1); INC8(D, SET_D); pc += 1; NEXT();
op_1C: TAKE(1); INC8(E, SET_E); pc += 1; NEXT();
op_24: TAKE(1); INC8(H, SET_H); pc += 1; NEXT();
op_2C: TAKE(1); INC8(L, SET_L); pc += 1; NEXT();
op_3C: TAKE(1); INC8(a, SET_A); pc += 1; NEXT();
op_05: TAKE(1); DEC8(B, SET_B); pc += 1; NEXT();
op_0D: TAKE(1); DEC8(C, SET_C); pc += 1; NEXT();
op_15: TAKE(1); DEC8(D, SET_D); pc += 1; NEXT();
op_1D: TAKE(1); DEC8(E, SET_E); pc += 1; NEXT();
op_25: TAKE(1); DEC8(H, SET_H); pc += 1; NEXT();
op_2D: TAKE(1); DEC8(L, SET_L); pc += 1; NEXT();
op_3D: TAKE(1); DEC8(a, SET_A); pc += 1; NEXT();
op_34: {
        TAKE(3);
        uint8_t* p;
        PLAIN_WR(p, hl, 3);
#define SET_P(x) (*p = (uint8_t) (x))
        INC8(*p, SET_P);
        pc += 1;
        NEXT();
    }
op_35: {
        TAKE(3);
        uint8_t* p;
        PLAIN_WR(p, hl, 3);
        DEC8(*p, SET_P);
        pc += 1;
        NEXT();
    }

op_07: TAKE(1); cy = a >> 7; a = ((a << 1) | cy) & 0xFF; zr = 1; hx = 0; sub = 0; pc += 1; NEXT();
op_0F: TAKE(1); cy = a & 1; a = (a >> 1) | cy << 7; zr = 1; hx = 0; sub = 0; pc += 1; NEXT();
op_17: TAKE(1); v = a << 1 | cy; cy = v >> 8; a = v & 0xFF; zr = 1; hx = 0; sub = 0; pc += 1; NEXT();
op_1F: TAKE(1); v = a >> 1 | cy << 7; cy = a & 1; a = v; zr = 1; hx = 0; sub = 0; pc += 1; NEXT();
op_2F: TAKE(1); a ^= 0xFF; hx = 0x10; sub = 1; pc += 1; NEXT();
op_37: TAKE(1); cy = 1; hx = 0; sub = 0; pc += 1; NEXT();
op_3F: TAKE(1); cy ^= 1; hx = 0; sub = 0; pc += 1; NEXT();
op_27:
    TAKE(1);
    v = a;
    if (sub) {
        if (hx & 0x10) v += 0xFA;
        if (cy) v += 0xA0;
    } else {
        if ((v & 0xF) > 9 || (hx & 0x10)) v += 6;
        if ((v & 0x1F0) > 0x90 || cy) {
            v += 0x60;
            cy = 1;
        } else {
            cy = 0;
        }
    }
    zr = a = v & 0xFF;
    hx = 0;
    pc += 1;
    NEXT();

// A jump not taken gives back the cycle(s) it didn't use.
#define JR(cond) do { TAKE(3); if (cond) { pc = (pc + 2 + (uint32_t) (int8_t) IMM8) & 0xFFFF; JUMPED(); } left += 1; pc += 2; NEXT(); } while (0)
#define JP(cond) do { TAKE(4); if (cond) { pc = IMM16; JUMPED(); } left += 1; pc += 3; NEXT(); } while (0)
op_18: JR(1);
op_20: JR(zr & 0xFF);
op_28: JR(!(zr & 0xFF));
op_30: JR(!cy);
op_38: JR(cy);
op_C3: JP(1);
op_C2: JP(zr & 0xFF);
op_CA: JP(!(zr & 0xFF));
op_D2: JP(!cy);
op_DA: JP(cy);
op_E9: TAKE(1); pc = hl; JUMPED();

// The stack's two bytes, high first as they're pushed; both plain memory or the instruction is mGBA's.
#define PUSH(x, n) do { \
        uint8_t *hi_, *lo_; \
        uint32_t x_ = (x); \
        PLAIN_WR(hi_, (sp - 1) & 0xFFFF, n); \
        PLAIN_WR(lo_, (sp - 2) & 0xFFFF, n); \
        *hi_ = (uint8_t) (x_ >> 8); \
        *lo_ = (uint8_t) x_; \
        sp = (sp - 2) & 0xFFFF; \
    } while (0)
#define POP(dst, n) do { \
        const uint8_t *lo_, *hi_; \
        PLAIN_RD(lo_, sp, n); \
        PLAIN_RD(hi_, (sp + 1) & 0xFFFF, n); \
        (dst) = *lo_ | (uint32_t) *hi_ << 8; \
        sp = (sp + 2) & 0xFFFF; \
    } while (0)
#define CALL(cond) do { TAKE(6); if (cond) { PUSH(pc + 3, 6); pc = IMM16; JUMPED(); } left += 3; pc += 3; NEXT(); } while (0)
#define RETIF(cond) do { TAKE(5); if (cond) { POP(v, 5); pc = v; JUMPED(); } left += 3; pc += 1; NEXT(); } while (0)
#define RST(to) do { TAKE(4); PUSH(pc + 1, 4); pc = (to); JUMPED(); } while (0)
op_CD: CALL(1);
op_C4: CALL(zr & 0xFF);
op_CC: CALL(!(zr & 0xFF));
op_D4: CALL(!cy);
op_DC: CALL(cy);
op_C9: TAKE(4); POP(v, 4); pc = v; JUMPED();
op_C0: RETIF(zr & 0xFF);
op_C8: RETIF(!(zr & 0xFF));
op_D0: RETIF(!cy);
op_D8: RETIF(cy);
op_C7: RST(0x00);
op_CF: RST(0x08);
op_D7: RST(0x10);
op_DF: RST(0x18);
op_E7: RST(0x20);
op_EF: RST(0x28);
op_F7: RST(0x30);
op_FF: RST(0x38);
op_C5: TAKE(4); PUSH(bc, 4); pc += 1; NEXT();
op_D5: TAKE(4); PUSH(de, 4); pc += 1; NEXT();
op_E5: TAKE(4); PUSH(hl, 4); pc += 1; NEXT();
op_F5: TAKE(4); PUSH(a << 8 | FLAGS(), 4); pc += 1; NEXT();
op_C1: TAKE(3); POP(bc, 3); pc += 1; NEXT();
op_D1: TAKE(3); POP(de, 3); pc += 1; NEXT();
op_E1: TAKE(3); POP(hl, 3); pc += 1; NEXT();
op_F1:
    TAKE(3);
    POP(v, 3);
    a = v >> 8;
    zr = !(v & 0x80);
    sub = (v >> 6) & 1;
    hx = (v >> 1) & 0x10;
    cy = (v >> 4) & 1;
    pc += 1;
    NEXT();

op_CB: {
        op = IMM8;
        uint32_t mask = 1u << ((op >> 3) & 7);
        uint8_t* p = NULL;
        switch (op & 7) {
        case 0: TAKE(2); v = B; break;
        case 1: TAKE(2); v = C; break;
        case 2: TAKE(2); v = D; break;
        case 3: TAKE(2); v = E; break;
        case 4: TAKE(2); v = H; break;
        case 5: TAKE(2); v = L; break;
        case 7: TAKE(2); v = a; break;
        default:
            if ((op >> 6) == 1) {
                TAKE(3);
                READ_LAST(v, hl, 3, 2);
                zr = v & mask;
                hx = 0x10;
                sub = 0;
                READ_DONE(2);
            }
            TAKE(4);
            PLAIN_WR(p, hl, 4);
            v = *p;
            break;
        }
        switch (op >> 6) {
        case 1:
            zr = v & mask;
            hx = 0x10;
            sub = 0;
            pc += 2;
            NEXT();
        case 2:
            v &= ~mask;
            break;
        case 3:
            v |= mask;
            break;
        default:
            switch (op >> 3) {
            case 0: cy = v >> 7; v = ((v << 1) | cy) & 0xFF; break;                 // RLC
            case 1: cy = v & 1; v = (v >> 1) | cy << 7; break;                      // RRC
            case 2: { uint32_t w = v << 1 | cy; cy = w >> 8; v = w & 0xFF; break; } // RL
            case 3: { uint32_t w = v >> 1 | cy << 7; cy = v & 1; v = w; break; }    // RR
            case 4: cy = v >> 7; v = (v << 1) & 0xFF; break;                        // SLA
            case 5: cy = v & 1; v = (v >> 1) | (v & 0x80); break;                   // SRA
            case 6: v = ((v << 4) | (v >> 4)) & 0xFF; cy = 0; break;                // SWAP
            default: cy = v & 1; v >>= 1; break;                                    // SRL
            }
            zr = v;
            hx = 0;
            sub = 0;
            break;
        }
        switch (op & 7) {
        case 0: SET_B(v); break;
        case 1: SET_C(v); break;
        case 2: SET_D(v); break;
        case 3: SET_E(v); break;
        case 4: SET_H(v); break;
        case 5: SET_L(v); break;
        case 7: a = v; break;
        default: *p = (uint8_t) v; break;
        }
        pc += 2;
        NEXT();
    }

// No cycle left over here means no EI is waiting to take effect either (that's an event of its own, a cycle ahead).
op_F3: TAKE(1); mem->ime = false; pc += 1; NEXT();
// Interrupts are on again a cycle into RETI (GBSetInterrupts' event); one that waits is taken after it.
op_D9:
    TAKE(4);
    POP(v, 4);
    pc = v;
    mem->ime = true;
    if (mem->ie & mem->io[GB_REG_IF] & 0x1F) {
        cpu->irqPending = true;
        goto moved;
    }
    JUMPED();

// mGBA's own: LD (nn),SP, STOP, HALT, EI and the codes the CPU doesn't have.
op_08: op_10: op_76: op_FB:
op_D3: op_DB: op_DD: op_E3: op_E4: op_EB: op_EC: op_ED: op_F4: op_FC: op_FD:
out:
    SYNC();
    return false;

// As GBStore8 has it: the renderer told first, nothing written while the screen's hardware is reading it.
write_vram:
    if (gb->video.mode != 3) {
        gb->video.renderer->writeVRAM(gb->video.renderer, (addr & 0x1FFF) | gb->video.vramCurrentBank << 13);
        gb->video.vramBank[addr & 0x1FFF] = (uint8_t) v;
    }
    NEXT();

// A write mGBA's GBStore8 does, in the instruction's last cycle: the cartridge's bank registers, I/O, VRAM, SRAM.
write_io:
    SYNC();
    cpu->cycles -= (1 << shift) - cpu->tMultiplier;
    cpu->executionState = SM83_CORE_IDLE_0;
    cpu->memory.store8(cpu, (uint16_t) addr, (int8_t) v);
    if (finish_cycle(cpu)) return true;
    goto enter;

// The read's value is in its register, the clock still in its cycle (READ_LAST).
after_io:
    cpu->a = (uint8_t) a;
    cpu->f.packed = (uint8_t) FLAGS();
    cpu->bc = (uint16_t) bc;
    cpu->de = (uint16_t) de;
    cpu->hl = (uint16_t) hl;
    if (finish_cycle(cpu)) return true;
    goto enter;

// A jump out of this bank (or next to its end): mGBA's region for the new place, as every one of its jumps asks for.
moved:
    SYNC();
    cpu->memory.setActiveRegion(cpu, (uint16_t) pc);
    goto enter;
}

void pd_sm83_run(struct SM83Core* cpu) {
    const struct mTiming* timing = &((struct GB*) cpu->master)->timing;
    bool running = true;
    while (running || cpu->executionState != SM83_CORE_FETCH) {
        if (cpu->cycles >= cpu->nextEvent) {
            cpu->irqh.processEvents(cpu);
            running = false;
            continue;
        }
        if (cpu->executionState == SM83_CORE_FETCH) {
            if (run_whole(cpu)) {
                running = false;
                continue;
            }
            // SM83Run hands back to runFrame between instructions once an event has been handled; so does this.
            if (!running) return;
            if (cpu->cycles >= cpu->nextEvent) continue;
        }
        uint32_t before = timing->masterCycles; // moves when SM83Tick's cycle handles an event
        SM83Tick(cpu);
        if (timing->masterCycles != before) running = false;
    }
}
