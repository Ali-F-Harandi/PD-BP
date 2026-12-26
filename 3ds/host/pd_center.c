#include "pd_center.h"

#include <stdio.h>
#include <string.h>

#include <mgba/core/core.h>

#include "../../linux/field_items.h"
#include "../../linux/tm_teach.h"
#include "../../shared/src/commonMain/cpp/pk_call.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"
#include "../core/pd_tr.h"

#define GBA_ROM 0x08000000u
#define SCRIPT 0x0203FFD8u // PokemonCenter.SCRIPT: EWRAM no build symbol reaches
#define MON_PERSONALITY 0
#define MON_MOVE1 13
#define MON_IS_EGG 45
#define MOVE_SURF 57

static const uint8_t* rom_at(const uint8_t* rom, size_t len, uint32_t addr, size_t n) {
    if (addr < GBA_ROM || addr - GBA_ROM > len || len - (addr - GBA_ROM) < n) return NULL;
    pk_rom_touch(rom + (addr - GBA_ROM), n);
    return rom + (addr - GBA_ROM);
}

static uint32_t word_at(const uint8_t* rom, size_t len, uint32_t addr) {
    const uint8_t* p = rom_at(rom, len, addr, 4);
    return p ? (uint32_t) p[0] | p[1] << 8 | p[2] << 16 | (uint32_t) p[3] << 24 : 0;
}

// The word an `ldr rN, [pc, #imm]` at bus address [at] loads (0 if it isn't one).
static uint32_t literal(const uint8_t* rom, size_t len, uint32_t at) {
    const uint8_t* p = rom_at(rom, len, at, 2);
    if (!p || (p[1] & 0xF8) != 0x48) return 0;
    return word_at(rom, len, ((at + 4) & ~3u) + (uint32_t) p[0] * 4);
}

static bool thumb_rom(uint32_t w) { return (w & 1) && w >= 0x08000001u && w <= 0x09FFFFFFu; }

// Whether the function at Thumb pointer [fn] is signature [which]: the one place the pass found, else (more than one
// place) its own bytes.
static bool is_sig(const uint8_t* rom, size_t len, const uint32_t sites[PD_HELPER_SITES], int which, uint32_t fn) {
    uint32_t site = sites[PD_SITE_CTR_FORGET + which];
    if (!site || !thumb_rom(fn)) return false;
    uint32_t at = fn & ~1u;
    if (site != 1) return at == site;
    if (!rom_at(rom, len, at, 0x48)) return false;
    return pd_center_sig_at(which, rom, len, at - GBA_ROM);
}

bool pd_center_find(const struct pd_config* cfg, const uint8_t* rom, size_t len, const uint32_t sites[PD_HELPER_SITES],
                    struct pd_center* out) {
    memset(out, 0, sizeof *out);
    out->forget = out->nickname = out->relearn = out->relearnSpecial = -1;
    if (!cfg || !rom || !cfg->pcSpecials || !pc_supported(cfg, rom, len)) return false;
    // gSpecials: a run of Thumb pointers, HealPlayerParty first (heal_supported checked it).
    enum { MAX = 0x300 };
    const uint8_t* table = rom_at(rom, len, cfg->pcSpecials, 4);
    if (!table) return false;
    size_t room = (len - (cfg->pcSpecials - GBA_ROM)) / 4;
    int n = 0;
    while (n < MAX && (size_t) n < room && thumb_rom(word_at(rom, len, cfg->pcSpecials + 4u * (uint32_t) n))) n++;
    if (n < 200) return false;
    int forget = -1, nickname = -1, otId = -1, relearn = -1, count = 0;
    for (int i = 0; i < n; i++) {
        uint32_t fn = word_at(rom, len, cfg->pcSpecials + 4u * (uint32_t) i);
        if (is_sig(rom, len, sites, 0, fn)) { forget = forget < 0 ? i : -2; count++; }
        if (is_sig(rom, len, sites, 1, fn)) nickname = nickname == -1 ? i : -2;
        if (is_sig(rom, len, sites, 2, fn)) otId = otId == -1 ? i : -2;
        if (is_sig(rom, len, sites, 3, fn)) relearn = relearn == -1 ? i : -2;
    }
    if (forget < 0) return false;
    uint32_t f = word_at(rom, len, cfg->pcSpecials + 4u * (uint32_t) forget) & ~1u;
    uint32_t var8004 = literal(rom, len, f + 0x06), var8005 = literal(rom, len, f + 0x14);
    if (!var8004 || var8005 != var8004 + 2) return false;
    out->forget = forget;
    out->var8004 = var8004;
    if (nickname >= 0) {
        uint32_t nf = word_at(rom, len, cfg->pcSpecials + 4u * (uint32_t) nickname) & ~1u;
        if (literal(rom, len, nf + 0x0C) == var8004) out->nickname = nickname;
    }
    out->varResult = var8004 + 0x10;
    if (otId >= 0) {
        uint32_t of = word_at(rom, len, cfg->pcSpecials + 4u * (uint32_t) otId) & ~1u;
        if (literal(rom, len, of + 0x08) == var8004) {
            out->otIdNotPlayers = of | 1;
            uint32_t r = literal(rom, len, of + 0x20);
            if (r) out->varResult = r;
        }
    }
    const uint8_t* code = rom_at(rom, len, 0x080000AC, 3);
    const bool kanto = code && (!memcmp(code, "BPR", 3) || !memcmp(code, "BPG", 3) || !memcmp(code, "PUV", 3));
    const bool rubySapphire = code && (!memcmp(code, "AXV", 3) || !memcmp(code, "AXP", 3));
    out->forgetSong = kanto ? 270 : 378;
    // TeachMoveRelearnerMove three after MoveDeleterForgetMove, and its task (the screen's init and the field's way back).
    int r = forget + 3 < n && is_sig(rom, len, sites, 3, word_at(rom, len, cfg->pcSpecials + 4u * (uint32_t) (forget + 3)))
                ? forget + 3 : -1;
    if (r >= 0) {
        uint32_t rf = word_at(rom, len, cfg->pcSpecials + 4u * (uint32_t) r) & ~1u;
        uint32_t task = literal(rom, len, rf + 0x08);
        if (is_sig(rom, len, sites, 4, task)) {
            uint32_t tf = task & ~1u;
            uint32_t init = literal(rom, len, tf + 0x12), cb = literal(rom, len, tf + 0x18), cont = literal(rom, len, tf + 0x1A);
            if (thumb_rom(init) && thumb_rom(cont) && cb >= 0x03000000u && cb <= 0x03007FFFu) {
                out->relearnInit = init;
                out->relearnCallback = cb;
                out->relearnContinue = cont;
            } else r = -1;
        } else r = -1;
    }
    if (rubySapphire) {
        // No TM screen table for the two steps: the Fallarbor tutor's special, run by a script.
        out->relearnSpecial = r >= 0 ? r : relearn;
    } else if (r >= 0) {
        // The FireRed engine's recap leaves its palette where the relearner's words look for the field's: no screen without
        // the field's loaded first.
        uint32_t wf = sites[PD_SITE_CTR_WINDOW_FRAME];
        if (kanto && (wf == 0 || wf == 1)) r = -1;
        else if (kanto) out->windowFrame = wf | 1;
        if (r >= 0 && tm_supported(cfg, rom, len)) out->relearn = r;
    }
    (void) count;
    return true;
}

static bool call(struct mCore* core, uint32_t fn, uint32_t a0, uint32_t a1, uint32_t* r0) {
    const uint32_t args[4] = { a0, a1, 0, 0 };
    uint32_t got = 0;
    if (!pk_call(core, fn, args, &got)) return false;
    if (r0) *r0 = got;
    return true;
}

static enum pd_center_result gate(struct mCore* core, const struct pd_config* cfg, const uint8_t* rom, size_t len, bool busy,
                                  bool battle) {
    if (!pc_supported(cfg, rom, len) || !pk_call_safe(core)) return PD_CENTER_FAILED;
    if (battle) return PD_CENTER_IN_BATTLE;
    if (busy || field_locked(core, cfg)) return PD_CENTER_NOT_NOW;
    return PD_CENTER_OK;
}

static bool mon_data(struct mCore* core, const struct pd_config* cfg, uint32_t mon, int field, uint32_t* out) {
    return call(core, cfg->partyFns->getMonData, mon, (uint32_t) field, out);
}

// Party slot [slot]'s address if it still holds [personality] and isn't an egg.
static enum pd_center_result center_mon(struct mCore* core, const struct pd_config* cfg, int slot, uint32_t personality,
                                        uint32_t* mon) {
    const struct pd_party_fns* p = cfg->partyFns;
    if (!p) return PD_CENTER_FAILED;
    int count = core->busRead8(core, p->partyCount);
    if (count > 6) count = 6;
    if (slot < 0 || slot >= count) return PD_CENTER_PARTY_CHANGED;
    *mon = p->party + (uint32_t) slot * 100u;
    uint32_t v = 0;
    if (!mon_data(core, cfg, *mon, MON_PERSONALITY, &v)) return PD_CENTER_FAILED;
    if (v != personality) return PD_CENTER_PARTY_CHANGED;
    if (!mon_data(core, cfg, *mon, MON_IS_EGG + p->monFieldShift, &v)) return PD_CENTER_FAILED;
    return v ? PD_CENTER_EGG : PD_CENTER_OK;
}

// [script] (ending `releaseall; end`) written to SCRIPT, read back, and run on the field now.
static enum pd_center_result run_script(struct mCore* core, const struct pd_config* cfg, const uint8_t* script, int n) {
    for (int i = 0; i < n; i++) core->busWrite8(core, SCRIPT + (uint32_t) i, script[i]);
    for (int i = 0; i < n; i++)
        if (core->busRead8(core, SCRIPT + (uint32_t) i) != script[i]) return PD_CENTER_FAILED;
    return call(core, cfg->pcSetupScript, SCRIPT, 0, NULL) ? PD_CENTER_OK : PD_CENTER_FAILED;
}

enum pd_center_result pd_center_nickname(struct mCore* core, const struct pd_config* cfg, const struct pd_center* c,
                                         const uint8_t* rom, size_t len, int slot, uint32_t personality, bool busy, bool battle) {
    if (c->nickname < 0) return PD_CENTER_FAILED;
    enum pd_center_result r = gate(core, cfg, rom, len, busy, battle);
    uint32_t mon;
    if (r == PD_CENTER_OK) r = center_mon(core, cfg, slot, personality, &mon);
    if (r != PD_CENTER_OK) return r;
    if (c->otIdNotPlayers) {
        core->busWrite16(core, c->var8004, (uint16_t) slot);
        if (!call(core, c->otIdNotPlayers, 0, 0, NULL)) return PD_CENTER_FAILED;
        if (core->busRead8(core, c->varResult)) return PD_CENTER_TRADED;
    }
    // lockall; setvar 0x8004, slot; fadescreen FADE_TO_BLACK; special ChangePokemonNickname; waitstate; releaseall; end
    const uint8_t s[] = { 0x69, 0x16, 0x04, 0x80, (uint8_t) slot, 0, 0x97, 0x01, 0x25, (uint8_t) c->nickname,
                          (uint8_t) (c->nickname >> 8), 0x27, 0x6B, 0x02 };
    return run_script(core, cfg, s, (int) sizeof s);
}

enum pd_center_result pd_center_forget(struct mCore* core, const struct pd_config* cfg, const struct pd_center* c,
                                       const uint8_t* rom, size_t len, int slot, uint32_t personality, int moveIndex, int move,
                                       bool hmFree, bool busy, bool battle) {
    if (c->forget < 0) return PD_CENTER_FAILED;
    enum pd_center_result r = gate(core, cfg, rom, len, busy, battle);
    uint32_t mon;
    if (r == PD_CENTER_OK) r = center_mon(core, cfg, slot, personality, &mon);
    if (r != PD_CENTER_OK) return r;
    const struct pd_party_fns* p = cfg->partyFns;
    const int move1 = MON_MOVE1 + p->monFieldShift;
    uint32_t moves[4];
    int known = 0;
    for (int i = 0; i < 4; i++) {
        if (!mon_data(core, cfg, mon, move1 + i, &moves[i])) return PD_CENTER_FAILED;
        if (moves[i]) known++;
    }
    if (moveIndex < 0 || moveIndex > 3 || move == 0 || moves[moveIndex] != (uint32_t) move) return PD_CENTER_PARTY_CHANGED;
    if (known <= 1) return PD_CENTER_LAST_MOVE;
    if (move == MOVE_SURF && !hmFree) {
        int count = core->busRead8(core, p->partyCount);
        if (count > 6) count = 6;
        bool other = false;
        for (int s = 0; s < count && !other; s++) {
            if (s == slot) continue;
            uint32_t m = p->party + (uint32_t) s * 100u, egg = 1, mv = 0;
            if (!mon_data(core, cfg, m, MON_IS_EGG + p->monFieldShift, &egg) || egg) continue;
            for (int i = 0; i < 4 && !other; i++) other = mon_data(core, cfg, m, move1 + i, &mv) && mv == MOVE_SURF;
        }
        if (!other) return PD_CENTER_LAST_SURFER;
    }
    // lockall; setvar 0x8004, slot; setvar 0x8005, move; special MoveDeleterForgetMove; playfanfare MUS_MOVE_DELETED;
    // waitfanfare; releaseall; end
    const uint8_t s[] = { 0x69, 0x16, 0x04, 0x80, (uint8_t) slot, 0, 0x16, 0x05, 0x80, (uint8_t) moveIndex, 0,
                          0x25, (uint8_t) c->forget, (uint8_t) (c->forget >> 8), 0x31, (uint8_t) c->forgetSong,
                          (uint8_t) (c->forgetSong >> 8), 0x32, 0x6B, 0x02 };
    return run_script(core, cfg, s, (int) sizeof s);
}

enum pd_center_result pd_center_relearn_start(struct mCore* core, const struct pd_config* cfg, const struct pd_center* c,
                                              const uint8_t* rom, size_t len, int slot, uint32_t personality, bool busy,
                                              bool battle, bool* oneStep) {
    *oneStep = false;
    if (c->relearn < 0 && c->relearnSpecial < 0) return PD_CENTER_FAILED;
    enum pd_center_result r = gate(core, cfg, rom, len, busy, battle);
    uint32_t mon;
    if (r == PD_CENTER_OK) r = center_mon(core, cfg, slot, personality, &mon);
    if (r != PD_CENTER_OK) return r;
    if (c->relearnSpecial >= 0) {
        // lockall; setvar 0x8004, slot; special DisplayMoveTutorMenu; waitstate; releaseall; end
        *oneStep = true;
        const uint8_t s[] = { 0x69, 0x16, 0x04, 0x80, (uint8_t) slot, 0, 0x25, (uint8_t) c->relearnSpecial,
                              (uint8_t) (c->relearnSpecial >> 8), 0x27, 0x6B, 0x02 };
        return run_script(core, cfg, s, (int) sizeof s);
    }
    if (!call(core, cfg->tmLock, 0, 0, NULL) || !call(core, cfg->tmFade, 1, 0, NULL)) return PD_CENTER_FAILED;
    return PD_CENTER_OK;
}

bool pd_center_relearn_finish(struct mCore* core, const struct pd_config* cfg, const struct pd_center* c, int slot,
                              uint32_t personality, bool leftField) {
    if (leftField || c->relearn < 0) return false;
    uint32_t mon;
    bool ok = pk_call_safe(core) && center_mon(core, cfg, slot, personality, &mon) == PD_CENTER_OK;
    if (ok) {
        core->busWrite16(core, c->var8004, (uint16_t) slot);
        // The field's way back: FieldCB_ContinueScriptHandleMusic fades in and runs this, which hands the controls back.
        const uint8_t s[] = { 0x6B, 0x02 };
        ok = run_script(core, cfg, s, 2) == PD_CENTER_OK;
    }
    if (ok && c->windowFrame) ok = call(core, c->windowFrame, 0, 0, NULL);
    if (ok) ok = call(core, cfg->tmCleanup, 0, 0, NULL);
    if (ok) {
        core->busWrite32(core, c->relearnCallback, c->relearnContinue);
        ok = call(core, cfg->tmSetMainCallback2, c->relearnInit, 0, NULL);
    }
    if (!ok) {
        call(core, cfg->tmFade, 0, 0, NULL);
        call(core, cfg->tmUnlock, 0, 0, NULL);
    }
    return ok;
}

const char* pd_center_reason(enum pd_center_result r, const char* mon, char* out, size_t n) {
    switch (r) {
    case PD_CENTER_OK: return NULL;
    case PD_CENTER_NOT_NOW: snprintf(out, n, "%s", pd_tr("Not now: close the game's menus and battles first.")); break;
    case PD_CENTER_IN_BATTLE: snprintf(out, n, "%s", pd_tr("You can't do that during a battle.")); break;
    case PD_CENTER_EGG: snprintf(out, n, "%s", pd_tr("Not for an EGG.")); break;
    case PD_CENTER_TRADED: pd_trf(out, n, "Only the trainer who caught {0} can rename it.", mon, NULL, NULL, NULL); break;
    case PD_CENTER_LAST_MOVE: pd_trf(out, n, "{0} knows only one move.", mon, NULL, NULL, NULL); break;
    case PD_CENTER_LAST_SURFER: pd_trf(out, n, "{0} is the only one in your party that knows SURF.", mon, NULL, NULL, NULL); break;
    case PD_CENTER_PARTY_CHANGED: snprintf(out, n, "%s", pd_tr("The party has changed. Try again.")); break;
    default: snprintf(out, n, "%s", pd_tr("It can't be used here.")); break;
    }
    return out;
}
