#include "pd_gb_patches.h"

#include <stdlib.h>
#include <string.h>

// The shapes, as GbGamePatches.kt has them ("??" = any byte). Each one's places are counted in one pass over the cart.
enum {
    S_TEXT, S_TM1, S_TM1_INLINE, S_TM2, S_BEEP1, S_BEEP2, S_POISON1, S_POISON2, S_EXP1, S_EXP2,
    S_RUN_RED, S_RUN_RED_SPEEDUP, S_RUN_YELLOW, S_RUN_GS, S_RUN_GS_DPAD, S_CATCH1, S_CATCH2, S_ROD_GOOD1,
    S_ROD_SUPER_RED, S_ROD_SUPER_YELLOW, S_FISH2, S_HM1_MENU, S_HM1_TABLE, S_HM1_BADGES, S_HM2, S_HM2_MENU, S_COUNT
};
static const char* const SIGS[S_COUNT] = {
    [S_TEXT] = "fa????cb??c0fa????cb??c8",
    [S_TM1] = "fa????cd????d8c3????17??????50",
    [S_TM1_INLINE] = "fa????cd????d8c3????00",
    [S_TM2] = "fa????cd????d80e??21????3e??cfcd????18",
    [S_BEEP1] = "21????cb7e3600c8afea????c921????cbfec9",
    [S_BEEP2] = "21????cbbe18??21????cbfec9",
    [S_POISON1] = "fa????e603c2????ea????21????",
    [S_POISON2] = "fa????a728??af0e??21????",
    [S_EXP1] = "fa????47af0e081600afcb388a570d20f8fe02d8",
    [S_EXP2] = "fa????470e061600afcb388a570d20f8fe02d8",
    [S_RUN_RED] = "fa????3d200afa????cb??2003cd????",
    [S_RUN_RED_SPEEDUP] = "fa????a7c0fa????fe1c2005f0??e670c0c3????",
    [S_RUN_YELLOW] = "fa????3dc0fa????cb??c0fa????a7c0fa????fe1c2005f0??e670c0cd????c9",
    [S_RUN_GS] = "fa????fe01c8fe02c9",
    [S_RUN_GS_DPAD] = "f0??ea????21????cb??c84fe6f0c079f680ea????c9",
    [S_CATCH1] = "cd????4721????7efe01ca????fe0428",
    [S_CATCH2] = "fa????fe??ca????fa????fe01ca????fa????4f21",
    [S_ROD_GOOD1] = "cd????cb3f38??e603fe0230",
    [S_ROD_SUPER_RED] = "1e00cd????cb3fd8e603b830",
    [S_ROD_SUPER_YELLOW] = "3e01ea????cd????e60120??afea????",
    [S_FISH2] = "cd????be30??2358160019192a666f",
    [S_HM1_MENU] = "af21????222222222236??cd????fa????",
    [S_HM1_TABLE] = "1321????2afeff28??b828",
    [S_HM1_BADGES] = "2a666ffa????e9",
    [S_HM2] = "1e00afea????4b060021????097ea728??feff28??fe??28??01300021????7bcd????06042aba28??0520f91c18??7bea????afc937c9",
    [S_HM2_MENU] = "fa????fefd28??fa????a720??3e02cd????545d0e04c5d51aa728??e5cd????e130??cd????d113c10d20??3e0fcd????3e10cd????",
};
#define SIG_MAX 64
#define HITS_MAX 8

struct sig { int len; int16_t b[SIG_MAX]; };
struct found { int count; int at[HITS_MAX]; };

static int nib(char c) { return c >= 'a' ? c - 'a' + 10 : c - '0'; }

static void parse(const char* hex, struct sig* s) {
    s->len = 0;
    for (; hex[0] && hex[1] && s->len < SIG_MAX; hex += 2)
        s->b[s->len++] = hex[0] == '?' ? -1 : (int16_t) (nib(hex[0]) << 4 | nib(hex[1]));
}

struct scan {
    const uint8_t* rom;
    size_t size;
    struct sig sig[S_COUNT];
    struct found hit[S_COUNT];
    uint8_t first[256][S_COUNT], firstN[256]; // the shapes starting with each byte
};

static bool sig_at(const struct scan* t, const struct sig* s, size_t i) {
    if (i + (size_t) s->len > t->size) return false;
    for (int k = 0; k < s->len; k++)
        if (s->b[k] >= 0 && t->rom[i + (size_t) k] != s->b[k]) return false;
    return true;
}

// Every shape's places (the first HITS_MAX of them, and how many), in one pass: a byte only goes on to the shapes that
// start with it.
static void scan_all(struct scan* t) {
    for (int k = 0; k < S_COUNT; k++) {
        parse(SIGS[k], &t->sig[k]);
        int b = t->sig[k].b[0]; // every shape starts with a known byte
        t->first[b][t->firstN[b]++] = (uint8_t) k;
    }
    for (size_t i = 0; i < t->size; i++) {
        int b = t->rom[i];
        for (int j = 0; j < t->firstN[b]; j++) {
            int k = t->first[b][j];
            if (!sig_at(t, &t->sig[k], i)) continue;
            struct found* f = &t->hit[k];
            if (f->count < HITS_MAX) f->at[f->count] = (int) i;
            f->count++;
        }
    }
}

static int one(const struct scan* t, int k) { return t->hit[k].count == 1 ? t->hit[k].at[0] : -1; }

static int u8(const struct scan* t, int i) { return t->rom[i]; }
static int u16(const struct scan* t, int i) { return t->rom[i] | t->rom[i + 1] << 8; }
// A cart offset's CPU address while its bank is mapped (bank 0 at 0000-3FFF, the others at 4000-7FFF), and back.
static int cpu(int off) { return off < 0x4000 ? off : 0x4000 + off % 0x4000; }
static int off_in(int bank, int addr) { return addr < 0x4000 ? addr : bank * 0x4000 + addr - 0x4000; }

// One write: [value] over [len] bytes at [off], the cart's [expectLen] bytes from [expectOff] expected first.
static bool add(struct pd_gb_patch* p, const struct scan* t, int expectOff, int expectLen, int off, const uint8_t* value, int len) {
    if (p->count >= PD_GB_WRITES_MAX || expectLen > 24 || len > 4 || expectOff + expectLen > (int) t->size) return false;
    struct pd_gb_write* w = &p->w[p->count++];
    w->expectOff = (uint32_t) expectOff;
    w->off = (uint32_t) off;
    w->expectLen = (uint8_t) expectLen;
    w->len = (uint8_t) len;
    memcpy(w->expect, t->rom + expectOff, (size_t) expectLen);
    memcpy(w->value, value, (size_t) len);
    return true;
}

// [n] bytes at [off] in pieces of 4, each expecting its own bytes.
static bool pieces(struct pd_gb_patch* p, const struct scan* t, int off, const uint8_t* v, int n) {
    for (int i = 0; i < n; i += 4) {
        int k = n - i < 4 ? n - i : 4;
        if (!add(p, t, off + i, k, off + i, v + i, k)) return false;
    }
    return true;
}

// The padding run at the end of [bank] (one byte, 00 or FF): its length.
static int pad_run(const struct scan* t, int bank) {
    int end = (bank + 1) * 0x4000;
    if (end > (int) t->size) return 0;
    uint8_t fill = t->rom[end - 1];
    int start = end;
    while (start > bank * 0x4000 && t->rom[start - 1] == fill) start--;
    return end - start;
}

static void text_find(const struct scan* t, struct pd_gb_patches* o) {
    int at = one(t, S_TEXT);
    static const uint8_t RET = 0xC9;
    if (at >= 0) add(&o->text, t, at, t->sig[S_TEXT].len, at, &RET, 1);
}

static void tms_find(const struct scan* t, struct pd_gb_patches* o) {
    static const uint8_t RET = 0xC9, NOP3[3] = { 0, 0, 0 };
    int at;
    if ((at = one(t, S_TM1)) >= 0) add(&o->tms, t, at, t->sig[S_TM1].len, at + 6, &RET, 1);
    else if ((at = one(t, S_TM1_INLINE)) >= 0) add(&o->tms, t, at, t->sig[S_TM1_INLINE].len, at + 6, &RET, 1);
    else if ((at = one(t, S_TM2)) >= 0) add(&o->tms, t, at, t->sig[S_TM2].len, at + 15, NOP3, 3);
}

static void beep_find(const struct scan* t, struct pd_gb_patches* o) {
    int at = one(t, S_BEEP1);
    at = at >= 0 ? at + 16 : one(t, S_BEEP2) >= 0 ? one(t, S_BEEP2) + 10 : -1;
    static const uint8_t NOP2[2] = { 0, 0 };
    if (at >= 0) add(&o->beep, t, at, 3, at, NOP2, 2);
}

// FIELD POISON off: Gen 1's `jp nz, .skipPoisonEffectAndSound` made a `jp`, Gen 2's DoPoisonStep's `jr z, .no_faint` a `jr`.
static void poison_find(const struct scan* t, struct pd_gb_patches* o) {
    int at, k, op;
    if ((at = one(t, S_POISON1)) >= 0) k = S_POISON1, op = 0xC3;
    else if ((at = one(t, S_POISON2)) >= 0) k = S_POISON2, op = 0x18;
    else return;
    int p = at + (k == S_POISON1 ? 5 : 4);
    const uint8_t v = (uint8_t) op;
    add(&o->poison, t, p, at + t->sig[k].len - p, p, &v, 1);
}

// EXP SHARE: the participants byte's load and the `cp 2; ret c` that skips the division for one Pokémon (FULL: a `ret`).
static void exp_find(const struct scan* t, struct pd_gb_patches* o) {
    int at = one(t, S_EXP1), k = S_EXP1;
    if (at < 0) at = one(t, S_EXP2), k = S_EXP2;
    if (at < 0) return;
    int flags = u16(t, at + 1);
    if (flags < 0xC000 || flags > 0xDFFF) return;
    int cp = at + t->sig[k].len - 3;
    static const uint8_t RET[2] = { 0xC9, 0 };
    if (!add(&o->exp, t, cp, 2, cp, RET, 2)) return;
    o->expFlags = flags >= 0xD000 ? 0x10000u | (uint32_t) flags : (uint32_t) flags;
}

// RUNNING SHOES: the hook and its trampoline at the end of the hook's bank, in a run of the cart's padding longer than it.
static int run_place(const struct scan* t, int bank, int size) {
    int end = (bank + 1) * 0x4000;
    if (end > (int) t->size) return -1;
    if (u8(t, end - 1) != 0 && u8(t, end - 1) != 0xFF) return -1;
    return pad_run(t, bank) > size ? end - size : -1;
}

static void run_patch(struct pd_gb_patches* o, const struct scan* t, int hook, int hookSize, const uint8_t* tr, int n, int at) {
    struct pd_gb_patch p = { 0 };
    uint8_t h[8] = { 0xC3, (uint8_t) cpu(at), (uint8_t) (cpu(at) >> 8), 0, 0, 0, 0, 0 };
    if (pieces(&p, t, at, tr, n) && pieces(&p, t, hook, h, hookSize)) o->run = p;
}

static void run_find(const struct scan* t, struct pd_gb_patches* o) {
    int hook;
    if ((hook = one(t, S_RUN_RED)) >= 0) {
        int sp = one(t, S_RUN_RED_SPEEDUP), at;
        if (hook >= 0x4000 || sp < 0 || (at = run_place(t, 0, 21)) < 0) return;
        int ledge = cpu(hook + 6), normal = cpu(hook + 16);
        // ld a, [wWalkBikeSurfState]; dec a; jr z, .bike; inc a; jr nz, .normal; ldh a, [hJoyHeld]; and B; jr z, .normal;
        // .bike: jp the ledge check; .normal: jp .normalPlayerSpriteAdvancement
        const uint8_t tr[21] = { 0xFA, (uint8_t) u8(t, hook + 1), (uint8_t) u8(t, hook + 2), 0x3D, 0x28, 9, 0x3C, 0x20, 9, 0xF0,
                                 (uint8_t) u8(t, sp + 13), 0xE6, 0x02, 0x28, 3, 0xC3, (uint8_t) ledge, (uint8_t) (ledge >> 8),
                                 0xC3, (uint8_t) normal, (uint8_t) (normal >> 8) };
        run_patch(o, t, hook, 6, tr, 21, at);
    } else if ((hook = one(t, S_RUN_YELLOW)) >= 0) {
        int at;
        if (hook >= 0x4000 || (at = run_place(t, 0, 16)) < 0) return;
        int ledge = cpu(hook + 5);
        // ld a, [wWalkBikeSurfState]; dec a; jr z, .bike; inc a; ret nz; ldh a, [hJoyHeld]; and B; ret z; .bike: jp the ledge check
        const uint8_t tr[16] = { 0xFA, (uint8_t) u8(t, hook + 1), (uint8_t) u8(t, hook + 2), 0x3D, 0x28, 7, 0x3C, 0xC0, 0xF0,
                                 (uint8_t) u8(t, hook + 24), 0xE6, 0x02, 0xC8, 0xC3, (uint8_t) ledge, (uint8_t) (ledge >> 8) };
        run_patch(o, t, hook, 5, tr, 16, at);
    } else if ((hook = one(t, S_RUN_GS)) >= 0) {
        int bank = hook / 0x4000, joy = -1, n = 0;
        const struct found* f = &t->hit[S_RUN_GS_DPAD];
        for (int i = 0; i < f->count && i < HITS_MAX; i++)
            if (f->at[i] / 0x4000 == bank) joy = u8(t, f->at[i] + 1), n++;
        if (n != 1 || f->count > HITS_MAX) return;
        // Gen 2 carts keep 64 bytes or more of padding there; a hack with less is left alone (Prism: 27).
        int at = run_place(t, bank, 18);
        if (at < 0 || pad_run(t, bank) < 64) return;
        // ld a, [wPlayerState]; cp BIKE; ret z; cp SKATE; ret z; and a; ret nz; ldh a, [hJoyDown]; and B; xor B; ret
        const uint8_t tr[18] = { 0xFA, (uint8_t) u8(t, hook + 1), (uint8_t) u8(t, hook + 2), 0xFE, 0x01, 0xC8, 0xFE, 0x02, 0xC8,
                                 0xA7, 0xC0, 0xF0, (uint8_t) joy, 0xE6, 0x02, 0xEE, 0x02, 0xC9 };
        run_patch(o, t, hook, 3, tr, 18, at);
    }
}

// ALWAYS CATCH: the Master Ball's `jp z` made a `jp`.
static void catch_find(const struct scan* t, struct pd_gb_patches* o) {
    int at = one(t, S_CATCH1);
    if (at >= 0) at += 10;
    else if ((at = one(t, S_CATCH2)) >= 0) {
        // Both jumps go to .catch_without_fail.
        if (u8(t, at + 6) != u8(t, at + 14) || u8(t, at + 7) != u8(t, at + 15)) return;
        at += 13;
    } else
        return;
    static const uint8_t JP = 0xC3;
    add(&o->catchAll, t, at, 3, at, &JP, 1);
}

// EASY FISHING: Gen 1 the Good Rod's coin toss and the Super Rod's, Gen 2 Fish's bite chance. All of a cart's rolls or none.
static void fish_find(const struct scan* t, struct pd_gb_patches* o) {
    static const uint8_t NOP2[2] = { 0, 0 }, ONE[3] = { 0x3E, 0x01, 0x00 };
    int at;
    if ((at = one(t, S_FISH2)) >= 0) {
        add(&o->fish, t, at + 4, 2, at + 4, NOP2, 2);
        return;
    }
    int good = one(t, S_ROD_GOOD1);
    if (good < 0) return;
    struct pd_gb_patch p = { 0 };
    if (!add(&p, t, good + 5, 2, good + 5, NOP2, 2)) return;
    if ((at = one(t, S_ROD_SUPER_RED)) >= 0) {
        if (!add(&p, t, at + 7, 1, at + 7, NOP2, 1)) return;
    } else if ((at = one(t, S_ROD_SUPER_YELLOW)) >= 0) {
        // Yellow: its `call Random` made `ld a, 1; nop`, so `and 1` leaves 1 (a bite) for RodResponse.
        if (!add(&p, t, at + 5, 3, at + 5, ONE, 3)) return;
    } else {
        return;
    }
    o->fish = p;
}

// --- NO HMS NEEDED, the other languages' carts (GbGamePatches' hmGen1 / hmGen2 / hmMenu2) ---

static void put(uint8_t* b, int* n, int v) { b[(*n)++] = (uint8_t) v; }
static void put16(uint8_t* b, int* n, int v) { put(b, n, v & 0xFF); put(b, n, v >> 8 & 0xFF); }

// Where a [size]-byte trampoline goes in [bank]'s padding: 32 bytes clear of its end, in a run of at least size + 48.
static int hm_place(const struct scan* t, int bank, int size) {
    int end = (bank + 1) * 0x4000;
    if (end > (int) t->size || pad_run(t, bank) < size + 48) return -1;
    return end - 32 - size;
}

static bool hm_patch(struct pd_gb_patch* p, const struct scan* t, int at, const uint8_t* tr, int n, int hook, const uint8_t* h, int hn) {
    return pieces(p, t, at, tr, n) && pieces(p, t, hook, h, hn);
}

// Gen 1: DisplayFieldMoveMonMenu calls a trampoline that calls GetMonFieldMoves, then adds each HM whose badge is in.
static bool hm_gen1(const struct scan* t, struct pd_gb_patch* p) {
    static const int HMS[5][2] = { { 0x0F, 0x02 }, { 0x13, 0x04 }, { 0x39, 0x10 }, { 0x46, 0x08 }, { 0x94, 0x01 } };
    int menu = one(t, S_HM1_MENU);
    if (menu < 0) return false;
    int moves = u16(t, menu + 2), num = u16(t, menu + 15);
    if (num != moves + 4 || moves < 0xC000 || moves > 0xDFFF) return false;
    int getMoves = u16(t, menu + 12), bank = menu / 0x4000;
    int b = one(t, S_HM1_BADGES);
    if (b < 0) return false;
    int badges = u16(t, b + 4);
    if (badges < 0xC000 || badges > 0xDFFF) return false;
    int hit = one(t, S_HM1_TABLE);
    if (hit < 0 || !(hit / 0x4000 == bank || hit < 0x4000)) return false;
    int table = off_in(hit / 0x4000, u16(t, hit + 2));
    // FieldMoveDisplayData: move id, name index, leftmost column, to the $ff (a move listed twice: its last entry).
    int entries[5][3];
    for (int h = 0; h < 5; h++) {
        bool got = false;
        for (int i = table, k = 0; i + 2 < (int) t->size && u8(t, i) != 0xFF && k < 64; i += 3, k++)
            if (u8(t, i) == HMS[h][0]) {
                entries[h][0] = HMS[h][1];
                entries[h][1] = u8(t, i + 1);
                entries[h][2] = u8(t, i + 2);
                got = true;
            }
        if (!got) return false;
    }
    const int size = 54 + 5 * 3 + 1;
    int at = hm_place(t, bank, size);
    if (at < 0) return false;
    uint8_t tr[96];
    int n = 0;
    put(tr, &n, 0xCD); put16(tr, &n, getMoves);                                       // call GetMonFieldMoves
    put(tr, &n, 0xFA); put16(tr, &n, badges); put(tr, &n, 0x4F);                     // ld a, [wObtainedBadges]; ld c, a
    put(tr, &n, 0x21); put16(tr, &n, cpu(at + 54));                                  // ld hl, the HMs below
    put(tr, &n, 0xFA); put16(tr, &n, num); put(tr, &n, 0xFE); put(tr, &n, 0x04); put(tr, &n, 0xD0); // .next: 4 listed: ret
    put(tr, &n, 0x2A); put(tr, &n, 0xA7); put(tr, &n, 0xC8); put(tr, &n, 0xA1);       // ld a, [hli]; and a; ret z; and c
    put(tr, &n, 0x2A); put(tr, &n, 0x46); put(tr, &n, 0x23); put(tr, &n, 0x28); put(tr, &n, (10 - 25) & 0xFF);
    put(tr, &n, 0xE5); put(tr, &n, 0x57); put(tr, &n, 0x21); put16(tr, &n, moves);    // push hl; ld d, a; ld hl, wFieldMoves
    static const uint8_t DUP[] = { 0x2A, 0xA7, 0x28, 5, 0xBA, 0x28, 14, 0x18, (uint8_t) ((30 - 39) & 0xFF) };
    for (size_t i = 0; i < sizeof DUP; i++) put(tr, &n, DUP[i]);
    put(tr, &n, 0x2B); put(tr, &n, 0x72); put(tr, &n, 0x21); put16(tr, &n, num);      // .free: dec hl; ld [hl], d; ld hl, num
    static const uint8_t COL[] = { 0x34, 0x23, 0x7E, 0xB8, 0x38, 1, 0x70 };
    for (size_t i = 0; i < sizeof COL; i++) put(tr, &n, COL[i]);
    put(tr, &n, 0xE1); put(tr, &n, 0x18); put(tr, &n, (10 - 54) & 0xFF);             // .skip: pop hl; jr .next
    if (n != 54) return false;
    for (int h = 0; h < 5; h++) for (int k = 0; k < 3; k++) put(tr, &n, entries[h][k]);
    put(tr, &n, 0);
    uint8_t hook[3] = { 0xCD, (uint8_t) cpu(at), (uint8_t) (cpu(at) >> 8) };
    return n == size && hm_patch(p, t, at, tr, n, menu + 11, hook, 3);
}

// wJohtoBadges: the first engine-flags run of eight `dwb` entries on one address, bits 1 to 128, then wKantoBadges'.
static int johto_badges(const struct scan* t) {
    for (int i = 0; i + 48 < (int) t->size; i++) {
        int a = u16(t, i);
        if (a < 0xC000 || a > 0xDFFF) continue;
        bool ok = true;
        for (int k = 0; k < 8 && ok; k++) ok = u16(t, i + 3 * k) == a && u8(t, i + 3 * k + 2) == 1 << k;
        for (int k = 0; k < 8 && ok; k++) ok = u16(t, i + 24 + 3 * k) == a + 1 && u8(t, i + 24 + 3 * k + 2) == 1 << k;
        if (ok) return a;
    }
    return -1;
}

// Gen 2's party menu: FLY and FLASH added once their badges are in.
static bool hm_menu2(const struct scan* t, struct pd_gb_patch* p, int notInBank) {
    static const char* const ADD = "e5d5f5fa????5f3cea????160021????19f177d1";
    int m = one(t, S_HM2_MENU);
    if (m < 0) return false;
    int bank = m / 0x4000;
    if (bank == notInBank) return false;
    int add = u16(t, m + 36);
    if (u16(t, m + 47) != add || add < 0x4000 || add > 0x7FFF) return false;
    int addAt = off_in(bank, add);
    struct sig s;
    parse(ADD, &s);
    if (!sig_at(t, &s, (size_t) addAt)) return false;
    int count = u16(t, addAt + 4), items = u16(t, addAt + 14);
    if (u16(t, addAt + 9) != count || items != count + 1) return false;
    int link = u16(t, m + 8), badges = johto_badges(t);
    if (badges < 0) return false;
    const int size = 55;
    int at = hm_place(t, bank, size);
    if (at < 0) return false;
    int addFn = cpu(at + 31);
    uint8_t tr[64];
    int n = 0;
    put(tr, &n, 0xFA); put16(tr, &n, link); put(tr, &n, 0xA7); put(tr, &n, 0x20); put(tr, &n, 0x14);
    put(tr, &n, 0xFA); put16(tr, &n, badges); put(tr, &n, 0xCB); put(tr, &n, 0x6F); put(tr, &n, 0x3E); put(tr, &n, 0x02);
    put(tr, &n, 0xC4); put16(tr, &n, addFn);
    put(tr, &n, 0xFA); put16(tr, &n, badges); put(tr, &n, 0xCB); put(tr, &n, 0x47); put(tr, &n, 0x3E); put(tr, &n, 0x06);
    put(tr, &n, 0xC4); put16(tr, &n, addFn);
    put(tr, &n, 0x3E); put(tr, &n, 0x0F); put(tr, &n, 0xC3); put16(tr, &n, add);
    if (n != 31) return false;
    put(tr, &n, 0x5F); put(tr, &n, 0xFA); put16(tr, &n, count); put(tr, &n, 0xFE); put(tr, &n, 0x03); put(tr, &n, 0xD0);
    put(tr, &n, 0x47);
    put(tr, &n, 0x21); put16(tr, &n, items); put(tr, &n, 0xA7); put(tr, &n, 0x28); put(tr, &n, 0x06);
    static const uint8_t SEEN[] = { 0x2A, 0xBB, 0xC8, 0x05, 0x20, 0xFA };
    for (size_t i = 0; i < sizeof SEEN; i++) put(tr, &n, SEEN[i]);
    put(tr, &n, 0x7B); put(tr, &n, 0xC3); put16(tr, &n, add);
    uint8_t hook[5] = { 0xCD, (uint8_t) cpu(at), (uint8_t) (cpu(at) >> 8), 0, 0 };
    return n == size && hm_patch(p, t, at, tr, n, m + 44, hook, 5);
}

// Gen 2: CheckPartyMove answers the first Pokémon that isn't an egg when nobody knows an HM.
static bool hm_gen2(const struct scan* t, struct pd_gb_patch* p) {
    static const int HMS[7] = { 0x0F, 0x13, 0x39, 0x46, 0x7F, 0x94, 0xFA };
    int f = one(t, S_HM2);
    if (f < 0) return false;
    const int size = 8 + 7 * 4 + 2 + 25 + 2;
    int at = hm_place(t, f / 0x4000, size);
    if (at < 0) return false;
    uint8_t tr[96];
    int n = 0;
    put(tr, &n, 0x1E); put(tr, &n, 0x00); put(tr, &n, 0xAF); put(tr, &n, 0xCD); put16(tr, &n, cpu(f + 3));
    put(tr, &n, 0xD0); put(tr, &n, 0x7A);
    const int hm = n + 7 * 4 + 2;
    for (int i = 0; i < 7; i++) {
        put(tr, &n, 0xFE); put(tr, &n, HMS[i]); put(tr, &n, 0x28); put(tr, &n, hm - (n + 1));
    }
    put(tr, &n, 0x37); put(tr, &n, 0xC9);
    if (n != hm) return false;
    const int loop = hm + 2, fail = loop + 23;
    put(tr, &n, 0x1E); put(tr, &n, 0x00);
    put(tr, &n, 0x4B); put(tr, &n, 0x06); put(tr, &n, 0x00); put(tr, &n, 0x21); put(tr, &n, u8(t, f + 10)); put(tr, &n, u8(t, f + 11));
    put(tr, &n, 0x09); put(tr, &n, 0x7E); put(tr, &n, 0xA7);
    put(tr, &n, 0x28); put(tr, &n, fail - (n + 1));
    put(tr, &n, 0xFE); put(tr, &n, 0xFF); put(tr, &n, 0x28); put(tr, &n, fail - (n + 1));
    put(tr, &n, 0xFE); put(tr, &n, u8(t, f + 22)); put(tr, &n, 0xC2); put16(tr, &n, cpu(f + 47));
    put(tr, &n, 0x1C); put(tr, &n, 0x18); put(tr, &n, (loop - (n + 1)) & 0xFF);
    if (n != fail) return false;
    put(tr, &n, 0x37); put(tr, &n, 0xC9);
    if (n != size) return false;
    uint8_t hook[3] = { 0xC3, (uint8_t) cpu(at), (uint8_t) (cpu(at) >> 8) };
    if (!hm_patch(p, t, at, tr, n, f, hook, 3)) return false;
    // Both trampolines take their bank's same last bytes: the menu's only where it's another bank (it always is so far).
    struct pd_gb_patch menu = { 0 };
    if (hm_menu2(t, &menu, f / 0x4000) && p->count + menu.count <= PD_GB_WRITES_MAX) {
        memcpy(&p->w[p->count], menu.w, sizeof menu.w[0] * (size_t) menu.count);
        p->count += menu.count;
    }
    return true;
}

// The English carts: the generated edits, each expecting its bytes (zeros where the table has none).
static bool hm_english(const struct scan* t, const char* sha1, struct pd_gb_patch* p) {
    for (int c = 0; c < pd_hm_gb_cart_count; c++) {
        const struct pd_hm_gb_cart* cart = &pd_hm_gb_carts[c];
        bool mine = false;
        for (int i = 0; cart->sha1s[i] && !mine; i++) mine = !strcmp(cart->sha1s[i], sha1);
        if (!mine) continue;
        for (int e = 0; e < cart->count; e++) {
            const struct pd_hm_gb_edit* ed = &cart->edits[e];
            if ((size_t) ed->off + (size_t) ed->len > t->size) return false;
            for (int i = 0; i < ed->len; i++)
                if (t->rom[ed->off + (uint32_t) i] != (ed->expect ? ed->expect[i] : 0)) return false;
            if (!pieces(p, t, (int) ed->off, ed->value, ed->len)) return false;
        }
        return true;
    }
    return false;
}

static void hm_find(const struct scan* t, const char* sha1, struct pd_gb_patches* o) {
    struct pd_gb_patch p = { 0 };
    if (!sha1 || !sha1[0]) return;
    if (hm_english(t, sha1, &p)) {
        o->hm = p;
        return;
    }
    // Only on the carts it was tried in (GbGamePatches.HM_CARTS).
    bool tried = false;
    for (int i = 0; pd_hm_gb_other_carts[i] && !tried; i++) tried = !strcmp(pd_hm_gb_other_carts[i], sha1);
    if (!tried) return;
    memset(&p, 0, sizeof p);
    if (hm_gen1(t, &p)) o->hm = p;
    else if ((memset(&p, 0, sizeof p), hm_gen2(t, &p))) o->hm = p;
}

bool pd_gb_patches_find(const uint8_t* rom, size_t size, const char* sha1, struct pd_gb_patches* out) {
    memset(out, 0, sizeof *out);
    if (!rom || size < 0x8000 || size > 0x800000) return false;
    if (rom[0x104] != 0xCE || rom[0x105] != 0xED) return false; // the header's logo
    struct scan* t = calloc(1, sizeof *t);
    if (!t) return false;
    t->rom = rom;
    t->size = size;
    scan_all(t);
    text_find(t, out);
    tms_find(t, out);
    beep_find(t, out);
    poison_find(t, out);
    exp_find(t, out);
    run_find(t, out);
    catch_find(t, out);
    fish_find(t, out);
    hm_find(t, sha1, out);
    free(t);
    return true;
}
