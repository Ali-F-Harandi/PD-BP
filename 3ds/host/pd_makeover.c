#include "pd_makeover.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"
#include "../../shared/src/commonMain/cpp/pk_wide.h"
#include "../core/pd_map.h"
#include "../core/pd_ride.h"
#include "../core/pd_romart.h"
#include "../core/pd_text_look.h"

#define ROM_BASE 0x08000000u
#define REFRESH_FRAMES 600 // GamePlayerLook.fieldFrame: the player's sprite tried for ten seconds
#define SETTLE_FRAMES 30 // half a second between two settles after loads

// A block over the bytes it was built from (their CRC), none over another block: the originals kept.
static bool block(struct pd_makeover* m, uint32_t off, const uint8_t* data, int len, uint32_t crc) {
    if (m->blockCount >= PD_MAKEOVER_BLOCKS || len < 1 || (size_t) off + (size_t) len > m->romSize) return false;
    const uint32_t addr = ROM_BASE + off;
    for (int i = 0; i < m->blockCount; i++)
        if (addr < m->blocks[i].addr + (uint32_t) m->blocks[i].len && m->blocks[i].addr < addr + (uint32_t) len) return false;
    pk_rom_touch(m->rom + off, (size_t) len);
    if (pd_crc32(m->rom + off, (size_t) len) != crc) return false;
    uint8_t* orig = malloc((size_t) len);
    if (!orig) return false;
    memcpy(orig, m->rom + off, (size_t) len);
    if (!m->io.romWrite(m->io.ctx, addr, data, len)) {
        free(orig);
        return false;
    }
    m->blocks[m->blockCount].addr = addr;
    m->blocks[m->blockCount].len = len;
    m->blocks[m->blockCount++].orig = orig;
    return true;
}

// The blocks from [from] on taken out, the file's bytes back.
static void unblock(struct pd_makeover* m, int from) {
    for (int i = m->blockCount - 1; i >= from; i--) {
        m->io.romWrite(m->io.ctx, m->blocks[i].addr, m->blocks[i].orig, m->blocks[i].len);
        free(m->blocks[i].orig);
    }
    if (from < m->blockCount) m->blockCount = from;
}

static void settle(struct pd_makeover* m) {
    for (int i = 0; i < m->palCount; i++) m->io.repalette(m->io.ctx, &m->pals[i].from[0][0], m->pals[i].n, m->pals[i].to);
    m->refreshFrames = m->hasPlayerPal ? REFRESH_FRAMES : 0;
}

// This game's own heroes and box, kept for the others the first time it's played here: a pass over the ROM
// each. What a ROM turned out not to have (Japanese Emerald's box) is remembered, or every start would look again.
#define GONE_TEXT 1u
#define GONE_HEROES 2u
static void keep_own(struct pd_makeover* m) {
    unsigned own = 0;
    for (int female = 0; m->engine != PD_LOOK_NONE && female < 2; female++) {
        const int c = pd_look_self(m->engine, female);
        if (c >= 0) own |= 1u << c;
    }
    bool text = m->textHost && !pd_text_look_kept(m->dir, m->textHost);
    bool heroes = (pd_look_kept(m->dir) & own) != own;
    if (!text && !heroes) return;
    uint32_t key = pd_look_sigs_key(), was = 0;
    for (int i = 0; i < PD_TEXT_STYLES * PD_TEXT_PARTS; i++) key = (key ^ pd_text_look_sigs[i / PD_TEXT_PARTS][i % PD_TEXT_PARTS].crc) * 16777619u;
    key &= ~(GONE_TEXT | GONE_HEROES);
    if (!pd_romart_fact_get(m->game, "looks", &was) || (was & ~(GONE_TEXT | GONE_HEROES)) != key) was = key;
    uint32_t now = was;
    if (text && !(was & GONE_TEXT) && pd_text_look_keep(m->rom, m->romSize, m->dir) == 0) now |= GONE_TEXT;
    unsigned whole = 0;
    if (heroes && !(was & GONE_HEROES) && pd_look_keep_rom(m->rom, m->romSize, m->dir, &whole) >= 0 && (whole & own) != own) now |= GONE_HEROES;
    if (now != was) pd_romart_fact_set(m->game, "looks", now);
}

void pd_makeover_start(struct pd_makeover* m, struct mCore* core, const struct pd_game* g, const char* dir, const struct pd_makeover_io* io,
                       struct pd_host_info* host) {
    pd_makeover_end(m);
    host->playerLooks = 0;
    host->lookMonCount = 0;
    host->rivalLookSupported = false;
    host->textLookName = NULL;
    m->core = core;
    m->game = g;
    m->io = *io;
    m->rom = g->rom;
    m->romSize = g->romSize;
    m->textSent = m->lookSent = m->rivalSent = -1;
    m->gender = -2;
    m->firstLoad = true;
    m->on = dir && dir[0] && g->kind != PD_GAME_GB && g->rom && !g->blocked && !pk_rom_on_demand() && pd_ride_supported(g) &&
            io->romWrite && io->repalette;
    if (!m->on) return;
    snprintf(m->dir, sizeof m->dir, "%s", dir);
    m->engine = pd_look_engine(g->code);
    m->textHost = pd_text_look_host(g);
    keep_own(m);
    m->kept = m->engine != PD_LOOK_NONE ? pd_look_kept(m->dir) : 0;
    host->rivalLookSupported = m->engine == PD_LOOK_EMERALD || m->engine == PD_LOOK_RUBY;
    const int other = m->textHost == PD_TEXT_FIRERED ? PD_TEXT_EMERALD : PD_TEXT_FIRERED;
    host->textLookName = m->textHost && pd_text_look_kept(m->dir, other) ? (other == PD_TEXT_FIRERED ? "FIRERED" : "EMERALD") : NULL;
}

void pd_makeover_end(struct pd_makeover* m) {
    if (m->blockCount && m->io.romWrite) unblock(m, 0);
    pd_look_scan_free(m->scan);
    if (m->worn) pd_map_head_worn(NULL, NULL);
    memset(m, 0, sizeof *m);
}

void pd_makeover_jumped(struct pd_makeover* m) {
    if (m->on) m->settlePending = true;
}

static void text_tick(struct pd_makeover* m, const struct pd_settings* st, const struct pd_host_info* host) {
    const int want = m->textHost && host->textLookName && st->textLook ? 1 : 0;
    if (want == m->textSent) return;
    unblock(m, m->lookBlocks);
    if (want) {
        struct pd_ride_block b[24];
        const int other = m->textHost == PD_TEXT_FIRERED ? PD_TEXT_EMERALD : PD_TEXT_FIRERED;
        const int n = pd_text_look_build(m->game, m->textHost, other, m->dir, b, 24);
        bool all = true;
        for (int i = 0; i < n; i++) {
            all = all && block(m, b[i].off, b[i].data, b[i].len, b[i].crc);
            free(b[i].data);
        }
        if (!all) unblock(m, m->lookBlocks); // the ROM didn't match: left as it is
    }
    m->textSent = want;
}

void pd_makeover_tick(struct pd_makeover* m, const struct pd_settings* st, const struct pd_snapshot* snap, bool field, unsigned frame,
                      struct pd_host_info* host) {
    if (!m->on) return;
    // The hero by the save's gender (the sheets are theirs); nothing until it's read.
    const int gender = snap->valid && (snap->gender == 0 || snap->gender == 1) ? snap->gender : -1;
    const int me = gender >= 0 && m->engine != PD_LOOK_NONE ? pd_look_self(m->engine, gender == 1) : -1;
    host->playerLooks = me >= 0 ? m->kept & ~(1u << me) : 0;
    const int look = me >= 0 && st->playerLook > 0 && st->playerLook <= PD_LOOK_CHARS && (host->playerLooks >> (st->playerLook - 1) & 1)
                         ? st->playerLook - 1 : -1;
    const int rival = look >= 0 && host->rivalLookSupported && st->rivalLook ? 1 : 0;
    if (gender != m->gender || look != m->lookSent || rival != m->rivalSent) {
        // PLAYER LOOK's blocks come first: TEXT LOOK's go out and back in after them.
        unblock(m, 0);
        m->lookBlocks = 0;
        m->textSent = -1;
        // Their own look needs nothing, unless a look was worn: then its palettes go back.
        const bool build = me >= 0 && (look >= 0 || m->worn);
        if (build && !m->scan) m->scan = pd_look_scan_rom(m->rom, m->romSize);
        struct pd_look_patch patch;
        if (build && m->scan && pd_look_build(m->scan, me, look, rival, 0, m->dir, &patch)) {
            bool all = true;
            for (int i = 0; i < patch.n && all; i++)
                all = block(m, patch.blocks[i].off, patch.blocks[i].data, patch.blocks[i].len, patch.blocks[i].crc);
            if (!all) unblock(m, 0);
            m->lookBlocks = m->blockCount;
            m->palCount = all ? patch.npals : 0;
            memcpy(m->pals, patch.pals, sizeof m->pals);
            m->hasPlayerPal = all && patch.hasPlayerPal;
            memcpy(m->playerPal, patch.playerPal, 32);
            pd_look_patch_free(&patch);
            settle(m);
            if (look >= 0 && all) m->worn = true;
            // The companion's MAP and the HUD's minimap show the worn hero's head, as the game's own map does.
            uint8_t head[128], headPal[32];
            const bool worn = look >= 0 && all && pd_look_head(m->dir, look, head, headPal);
            pd_map_head_worn(worn ? head : NULL, worn ? headPal : NULL);
        }
        m->gender = gender;
        m->lookSent = look;
        m->rivalSent = rival;
    }
    text_tick(m, st, host);
    // A state loaded: its palettes put right, at most twice a second; the first one of the session too, should it have
    // been made in a look (the resume).
    if (m->settlePending && me >= 0 && frame - m->settleAt >= SETTLE_FRAMES) {
        m->settlePending = false;
        m->settleAt = frame;
        if (m->palCount) settle(m);
        else if (m->firstLoad && host->playerLooks) m->worn = true, m->lookSent = -2; // the game's own palettes rebuilt next
        m->firstLoad = false;
    }
    // The player's sprite set up again from its record, its palette slot in the look's colours, once the field shows it.
    if (m->refreshFrames > 0 && field) {
        if (pk_look_refresh(m->core, m->playerPal)) m->refreshFrames = 0;
        else m->refreshFrames--;
    }
}
