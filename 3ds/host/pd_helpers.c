#include "pd_helpers.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#include "../../linux/field_items.h"
#include "../../linux/hud.h"
#include "../../linux/tm_teach.h"
#include "../../shared/src/commonMain/cpp/pk_call.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"
#include "../../shared/src/commonMain/cpp/pk_wide.h"
#include "../core/pd_gb.h"
#include "../core/pd_dex.h"
#include "../core/pd_guide.h"
#include "../core/pd_tr.h"
#include "pd_helper_scan.h"
#include "pd_writer.h"

#define ROM_BASE 0x08000000u
#define NOTICE 150
#define SHINY_NOTICE 300
#define UNCAUGHT_NOTICE 360 // GameUncaughtAlert.NOTICE_MILLIS
// How often the kept files go out while they change: an SD card shouldn't be written every second.
#define WRITE_EVERY 600

static int64_t wall_ms(void) { return (int64_t) time(NULL) * 1000; }
static void show(struct pd_helpers* h, const char* text) { h->io.show(h->io.ctx, text, NOTICE); }

static uint32_t call(struct pd_helpers* h, uint32_t fn, uint32_t a0, uint32_t a1, uint32_t a2, uint32_t a3, bool* ok) {
    const uint32_t args[4] = { a0, a1, a2, a3 };
    uint32_t r0 = 0;
    if (!pk_call(h->core, fn, args, &r0)) *ok = false;
    return r0;
}

// --- This game's own files: small texts, written by the writer's thread ---

static bool file_path(const struct pd_helpers* h, const char* name, char* path, size_t len) {
    return h->io.path && h->io.path(h->io.ctx, name, path, len);
}

static char* file_read(const struct pd_helpers* h, const char* name) {
    char path[512];
    if (!file_path(h, name, path, sizeof path)) return NULL;
    if (pd_writer_has(path)) pd_writer_drain();
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    const long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    char* text = n >= 0 && n < (1 << 18) ? malloc((size_t) n + 1) : NULL;
    if (text) text[fread(text, 1, (size_t) n, f)] = 0;
    fclose(f);
    return text;
}

// [text] is the writer's from here.
static void file_write(const struct pd_helpers* h, const char* name, char* text, size_t len) {
    char path[512];
    if (text && file_path(h, name, path, sizeof path)) pd_writer_write(path, (uint8_t*) text, len, NULL);
    else free(text);
}

static int number_read(const struct pd_helpers* h, const char* name) {
    char* text = file_read(h, name);
    int n = 0;
    if (text && (sscanf(text, "%d", &n) != 1 || n < 0)) n = 0;
    free(text);
    return n;
}

static void number_write(const struct pd_helpers* h, const char* name, int value) {
    char* text = malloc(16);
    if (text) file_write(h, name, text, (size_t) snprintf(text, 16, "%d\n", value));
}

// --- The patches of the game's code ---

// [on]: each write's value over its expected bytes, else the bytes put back; nothing where the ROM holds neither (another
// patch's). Returns whether they're in now.
static bool patch(struct pd_helpers* h, const struct pd_rom_write* w, int n, bool on, bool was) {
    if (n <= 0 || on == was) return was;
    for (int i = 0; i < n; i++) {
        const uint8_t* now = h->rom + (w[i].addr - ROM_BASE);
        pk_rom_touch(now, (size_t) w[i].len);
        if (memcmp(now, w[i].expect, (size_t) w[i].len) && memcmp(now, w[i].value, (size_t) w[i].len)) return was;
    }
    for (int i = 0; i < n; i++) h->io.romWrite(h->io.ctx, w[i].addr, on ? w[i].value : w[i].expect, w[i].len);
    return on;
}

static void patches_sync(struct pd_helpers* h) {
    const struct pd_settings* st = h->settings;
    h->beepIn = patch(h, h->beep, h->beepCount, !st->lowHpBeep, h->beepIn);
    h->poisonIn = patch(h, h->poison, h->poisonCount, !st->fieldPoison, h->poisonIn);
    h->fishIn = patch(h, h->fish, h->fishCount, st->easyFishing, h->fishIn);
    h->hmIn = patch(h, h->hm, h->hmCount, st->noHms, h->hmIn);
    if (h->expOk) h->expIn = patch(h, h->exp.writes, h->exp.count, st->expShare, h->expIn);
    // Never in a NUZLOCKE run, whichever was turned on first (GameOptions.wanted).
    h->ballIn = patch(h, h->ball, h->ballCount, st->alwaysCatch && !h->host->nuzlockeOn, h->ballIn);
}

// LEVEL CAP: getexp's two checks rewritten for [cap], 0 = the game's own back.
static void cap_write(struct pd_helpers* h, int cap) {
    for (int i = 0; i < 2; i++) {
        const uint8_t* at = h->rom + (h->cap.sites[i] - ROM_BASE);
        uint8_t was[4], want[4];
        memcpy(was, h->cap.expect[i], 4);
        memcpy(want, h->cap.expect[i], 4);
        if (h->capNow) pd_qol_level_cap_bytes(&h->cap, i, h->capNow, was);
        if (cap) pd_qol_level_cap_bytes(&h->cap, i, cap, want);
        pk_rom_touch(at, 4);
        if (memcmp(at, was, 4) && memcmp(at, h->cap.expect[i], 4)) continue; // another patch's bytes
        h->io.romWrite(h->io.ctx, h->cap.sites[i], want, 4);
    }
    h->capNow = cap;
}

// The next unbeaten boss's top level, worked out every two seconds (the app's level-cap thread).
static void cap_tick(struct pd_helpers* h, const struct pd_helper_now* now) {
    if (!h->host->levelCapSupported || (now->frame - h->capAt < 120 && h->settings->levelCap == (h->capNow > 0))) return;
    h->capAt = now->frame;
    int cap = h->capNow;
    if (!h->settings->levelCap) cap = 0;
    else if (h->snap->valid) cap = pd_level_cap(h->game, h->snap, NULL);
    if (h->host->levelCapLevel != cap) {
        h->host->levelCapLevel = cap;
        h->redraw = true;
    }
    if (cap != h->capNow) cap_write(h, cap);
}

// EXP SHARE: every party Pokémon that isn't an egg or fainted counts as having fought (gSentPokesToOpponent), so getexp
// pays them all. Every frame: the battle's first turn resets it after the intro.
static void exp_tick(struct pd_helpers* h) {
    const struct pd_snapshot* s = h->snap;
    if (!h->settings->expShare || !h->expOk || !s->valid || !s->inBattle) return;
    uint8_t mask = 0, now[2];
    for (int i = 0; i < s->partyCount && i < PD_PARTY_SIZE; i++)
        if (!s->party[i].egg && s->party[i].species > 0 && s->party[i].hp > 0) mask |= (uint8_t) (1u << i);
    if (!mask || !h->io.read(h->io.ctx, h->exp.sent, now, 2) || !pd_qol_exp_mark(&h->exp, now, mask)) return;
    now[0] = now[1] = mask;
    h->io.write(h->io.ctx, h->exp.sent, now, 2);
}

// --- SHINY ODDS ---

static void shiny_tick(struct pd_helpers* h, const struct pd_helper_now* now) {
    const int i = h->settings->shinyOdds > 0 && h->settings->shinyOdds < PD_SHINY_ODDS_CHOICES ? h->settings->shinyOdds : 0;
    if (!h->shinyOk || !i) {
        free(h->shinyRoller);
        h->shinyRoller = NULL;
        return;
    }
    if (!h->shinyRoller) {
        h->shinyRoller = malloc(sizeof *h->shinyRoller);
        if (!h->shinyRoller) return;
        pd_shiny_roller_reset(h->shinyRoller, (uint64_t) time(NULL) * 0x9E3779B97F4A7C15ull ^ now->frame);
    }
    // The field screen (a gift's script runs there, text box and all): not a menu screen, a battle or a fade.
    const bool field = now->scene == PK_WIDE_SCENE_FIELD || now->scene == PK_WIDE_SCENE_TEXT || now->scene == PK_WIDE_SCENE_OVERLAY;
    pd_shiny_tick(h->shinyRoller, &h->shinyTarget, pd_shiny_odds[i], field, h->io.read, h->io.write, h->io.ctx);
}

// --- SHINY ALERT and SHINY HUNT ---

static void alert_tick(struct pd_helpers* h) {
    const struct pd_snapshot* s = h->snap;
    if (h->settings->shinyAlert != h->shinyAlertWas) {
        h->shinyAlertWas = h->settings->shinyAlert;
        if (h->shinyAlertWas) number_write(h, "shiny", h->shinyHunt = 0); // counted from when it's turned on
    }
    const int before = h->host->shinyHuntCount;
    if (!h->settings->shinyAlert || !h->host->shinyAlertSupported || !s->valid || !s->inBattle || s->isTrainer) {
        h->shinyCounted = h->shinyAlerted = false;
    } else {
        const struct pd_battle_mon *a = &s->battlers[PD_POS_OPPONENT_LEFT], *b = &s->battlers[3];
        if ((a->species || b->species) && !h->shinyCounted) {
            h->shinyCounted = true;
            number_write(h, "shiny", ++h->shinyHunt);
        }
        const struct pd_battle_mon* hit = a->species && a->shiny ? a : b->species && b->shiny ? b : NULL;
        if (hit && !h->shinyAlerted) {
            h->shinyAlerted = true;
            pd_hunt_shiny_shown(true, wall_ms());
            const int after = h->shinyHunt;
            number_write(h, "shiny", h->shinyHunt = 0);
            if (!pd_hunt_active()) { // a hunt going says it itself
                char name[64], msg[160];
                const char* shown = pd_species_name(h->game, hit->species, name, sizeof name);
                snprintf(msg, sizeof msg, "SHINY %s! After %d wild battles", shown, after);
                h->io.show(h->io.ctx, msg, SHINY_NOTICE);
                h->io.ffOff(h->io.ctx);
            }
        }
    }
    h->host->shinyHuntCount = h->shinyHunt;
    if (before != h->shinyHunt) h->redraw = true;
}

// --- UNCAUGHT ALERT (GameUncaughtAlert.kt): a wild foe the Pokédex hasn't caught, said once a battle ---

static int uncaught_dex(void* ctx, int species) {
    const struct pd_helpers* h = ctx;
    const int dex = pd_dex_national(h->game, species);
    return dex > 0 ? dex : 0;
}
static int uncaught_caught(void* ctx, int dex) {
    const struct pd_helpers* h = ctx;
    return h->snap->dexOk ? (pd_dex_caught(h->snap, dex) ? 1 : 0) : -1;
}

static void uncaught_tick(struct pd_helpers* h) {
    const struct pd_snapshot* s = h->snap;
    if (!h->settings->uncaughtAlert || !h->host->uncaughtAlertSupported || !s->valid) {
        memset(&h->uncaught, 0, sizeof h->uncaught);
        return;
    }
    // A foe the game's tables can't name, or at no real level, is a battle read wrong (NUZLOCKE's rule).
    struct pd_uncaught_foe foes[2];
    int n = 0;
    const int at[2] = { PD_POS_OPPONENT_LEFT, 3 };
    char name[40];
    for (int i = 0; s->inBattle && i < 2; i++) {
        const struct pd_battle_mon* b = &s->battlers[at[i]];
        const char* shown = b->species ? pd_species_name(h->game, b->species, name, sizeof name) : NULL;
        if (!shown || !shown[0] || b->level < 1 || b->level > 100) continue;
        foes[n++] = (struct pd_uncaught_foe){ b->species, b->level, b->maxHp, 0 }; // no personality in the battle read
    }
    const bool menuUp = s->battleState == PD_BATTLE_ACTION || s->battleState == PD_BATTLE_MOVE ||
                        s->battleState == PD_BATTLE_BAG_OPEN || s->battleState == PD_BATTLE_PARTY_OPEN;
    const int found = pd_uncaught_sample(&h->uncaught, s->inBattle, s->inBattle ? (s->isTrainer ? 1 : 0) : -1, foes, n, menuUp,
                                         uncaught_caught, uncaught_dex, h);
    if (found >= 0) {
        char msg[96];
        pd_trf(msg, sizeof msg, "Not caught yet: {0}!", pd_species_name(h->game, foes[found].species, name, sizeof name), NULL, NULL,
               NULL);
        h->io.show(h->io.ctx, msg, UNCAUGHT_NOTICE);
    }
}

static void hunts_write(struct pd_helpers* h) {
    if (!h->host->huntSupported || !pd_hunts.dirty) return;
    pd_hunts.dirty = false;
    char* text = malloc(32768);
    if (text) file_write(h, "hunts", text, pd_hunt_text(text, 32768));
}

static void hunt_tick(struct pd_helpers* h, const struct pd_helper_now* now) {
    if (!h->host->huntSupported || !h->snap->valid || now->frame - h->huntAt < 60) return;
    h->huntAt = now->frame;
    const struct pd_hunt* active = pd_hunt_active();
    const int count = active ? active->count : -1;
    const struct pd_hunt_found f = pd_hunt_sample(h->game, h->snap, h->host->shinyAlertSupported, wall_ms());
    active = pd_hunt_active();
    if ((active ? active->count : -1) != count) h->redraw = true;
    if (!f.any) return;
    h->redraw = true;
    char name[64], msg[160];
    pd_species_name(h->game, f.species, name, sizeof name);
    if (f.repeat) snprintf(msg, sizeof msg, "Same %s as last time: wait a moment longer", name);
    else if (f.phase) snprintf(msg, sizeof msg, "SHINY %s! A phase after %d", name, f.count);
    else snprintf(msg, sizeof msg, "SHINY %s! Found after %d", name, f.count);
    h->io.show(h->io.ctx, msg, f.repeat ? 180 : SHINY_NOTICE);
    if (!f.repeat) h->io.ffOff(h->io.ctx);
}

void pd_helpers_hud(const struct pd_helpers* h, struct hud_state* hud) {
    const struct pd_hunt* a = h->host && h->host->huntSupported && !(h->settings->hudHidden >> PD_HUD_HUNT & 1) ? pd_hunt_active() : NULL;
    hud->hunting = a != NULL;
    hud->huntCount = a ? a->count : 0;
    hud->huntTarget = a ? a->target : 0;
    const int odds = a ? pd_hunt_odds_of(a) : 0;
    hud->huntChance = a && odds > 0 ? (int) (pd_hunt_chance_by(a->count, odds) * 100) : -1;
}

bool pd_helpers_load_held(const struct pd_helpers* h) {
    return h->host && h->host->huntSupported && !h->undoOwnLoad && pd_hunt_load_held(wall_ms());
}

// --- SPOILERS ---

static void spoil_write(struct pd_helpers* h) {
    if (!h->host->spoilersSupported || !pd_spoil.dirty) return;
    pd_spoil.dirty = false;
    char* text = malloc(65536);
    if (text) file_write(h, "spoilers", text, pd_spoil_text(text, 65536));
}

static void spoil_tick(struct pd_helpers* h, const struct pd_helper_now* now) {
    if (!h->host->spoilersSupported || !h->snap->valid || now->frame - h->spoilAt < 30) return;
    h->spoilAt = now->frame;
    if (pd_spoil_sample(h->snap, h->boxes)) h->redraw = true;
}

// --- WILD PIN (the app's WildPin / WildPins): a HERE row's PIN makes the next wild encounter that way on this map the
// pinned species. The map's slots for that way are written over in the ROM the game runs, every slot the species between its
// own lowest and highest level there; the companion keeps reading the game's own (game->shadow). One encounter: out once a
// wild battle has started, on another map, on UNPIN, with WILD PIN off or a NUZLOCKE run on. ---

static void pin_clear(struct pd_helpers* h) {
    if (h->pinAddr) {
        const uint8_t* at = h->rom + (h->pinAddr - ROM_BASE);
        pk_rom_touch(at, (size_t) h->pinLen);
        if (!memcmp(at, h->pinData, (size_t) h->pinLen)) h->io.romWrite(h->io.ctx, h->pinAddr, h->pinOrig, h->pinLen);
        h->pinAddr = 0;
        h->redraw = true;
    }
    h->game->shadow = NULL;
    h->ui->pinnedSpecies = 0;
}

static void pin_set(struct pd_helpers* h, int species, int method) {
    const struct pd_snapshot* s = h->snap;
    pin_clear(h);
    if (!species || !h->host->wildPinSupported || !h->settings->wildPin || h->host->nuzlockeOn || !s->valid || s->inBattle || !s->posOk) return;
    const int slots = pd_wild_pin_slots(method);
    const uint32_t addr = pd_wild_pin_addr(h->game, s->mapGroup, s->mapNum, method);
    const uint8_t* orig = addr && slots * 4 <= PD_PIN_BYTES ? pd_rom_at(h->game, addr, (size_t) slots * 4) : NULL;
    if (!orig) return;
    int lo = 0, hi = 0;
    for (int i = 0; i < slots; i++) {
        const uint8_t* m = orig + i * 4;
        if ((m[2] | m[3] << 8) != species || m[0] < 1 || m[0] > 100 || m[1] < m[0] || m[1] > 100) continue; // HERE's rule for a real slot
        if (!lo || m[0] < lo) lo = m[0];
        if (m[1] > hi) hi = m[1];
    }
    if (!lo) return; // not one of this way's here
    h->pinLen = slots * 4;
    memcpy(h->pinOrig, orig, (size_t) h->pinLen);
    for (int i = 0; i < slots; i++) {
        const uint8_t slot[4] = { (uint8_t) lo, (uint8_t) hi, (uint8_t) species, (uint8_t) (species >> 8) };
        memcpy(h->pinData + i * 4, slot, 4);
    }
    if (!h->io.romWrite(h->io.ctx, addr, h->pinData, h->pinLen)) return;
    h->pinAddr = addr;
    h->pinGroup = s->mapGroup;
    h->pinNum = s->mapNum;
    h->game->shadow = h->pinOrig;
    h->game->shadowAddr = addr;
    h->game->shadowLen = (size_t) h->pinLen;
    h->ui->pinnedSpecies = species;
    h->ui->pinnedMethod = method;
    h->redraw = true;
}

static void pin_tick(struct pd_helpers* h) {
    const struct pd_snapshot* s = h->snap;
    const bool on = h->host->wildPinSupported && h->settings->wildPin, battle = s->valid && s->inBattle;
    h->ui->wildPinOffered = on;
    h->ui->wildPinBlocked = h->host->nuzlockeOn ? "OFF IN A NUZLOCKE RUN" : battle ? "NOT IN A BATTLE" : NULL;
    if (h->pinAddr && (!on || h->host->nuzlockeOn || (battle && !h->pinWasBattle && !s->isTrainer) ||
                       (s->valid && s->posOk && !battle && (s->mapGroup != h->pinGroup || s->mapNum != h->pinNum))))
        pin_clear(h);
    h->pinWasBattle = battle;
}

// --- AUTO REFILL (RepelRefill.kt): one more Repel on top of the last 20 steps ---

static void refill_tick(struct pd_helpers* h, const struct pd_helper_now* now) {
    const struct pd_config* cfg = h->game->cfg;
    if (!h->settings->autoRefill || !h->itemsOk || !h->snap->valid || h->snap->inBattle || now->menuOpen || now->flying ||
        (now->fieldFlags & (PK_FIELD_LOCKED | PK_FIELD_BATTLE)) || !pk_call_safe(h->core))
        return;
    const int steps = repel_steps(h->core, cfg);
    if (steps <= 0) {
        h->refillSteps = h->refillKind = 0;
        return;
    }
    // The first count after none was working says which kind was used (kindOf).
    if (!h->refillSteps) h->refillKind = repel_kind_for_steps(cfg, h->rom, h->romSize, steps);
    h->refillSteps = steps;
    if (steps > 20) return;
    int item = h->refillKind, added = 0;
    enum item_result r = item ? repel_refill(h->core, cfg, h->rom, h->romSize, item, false, false, &added) : ITEM_NONE_LEFT;
    for (int i = 0; i < 4 && r != ITEM_USED && r != ITEM_FAILED; i++) {
        const int next = cfg->repelItems[i];
        if (!next || next == h->refillKind) continue;
        r = repel_refill(h->core, cfg, h->rom, h->romSize, next, false, false, &added);
        if (r == ITEM_USED) item = next;
    }
    if (r != ITEM_USED || !item) return;
    h->refillKind = item;
    h->refillSteps = steps + added;
    char msg[64];
    snprintf(msg, sizeof msg, "AUTO REFILL: +%d steps", added);
    show(h, msg);
}

// --- QUICK HATCH ---

static uint32_t hatch_call(void* ctx, uint32_t fn, uint32_t a0, uint32_t a1, uint32_t a2, bool* ok) {
    return call(ctx, fn, a0, a1, a2, 0, ok);
}
static bool hatch_read(void* ctx, uint32_t addr, void* out, size_t len) {
    const struct pd_helpers* h = ctx;
    return h->io.read(h->io.ctx, addr, out, len);
}
static bool hatch_write(void* ctx, uint32_t addr, const void* data, size_t len) {
    const struct pd_helpers* h = ctx;
    return h->io.write(h->io.ctx, addr, data, len);
}

static void hatch_job(struct pd_helpers* h, const struct pd_helper_now* now) {
    if (!h->hatchAsk) return;
    h->hatchAsk = false;
    const int slot = h->ui->summarySlot;
    if (!h->hatch.counter || !h->settings->quickHatch || slot < 0 || slot >= h->snap->partyCount) return;
    if (h->snap->inBattle || now->flying || !(now->fieldFlags & PK_FIELD_KNOWN) || (now->fieldFlags & (PK_FIELD_BATTLE | PK_FIELD_LOCKED)) ||
        (now->scene >= 0 && now->scene != PK_WIDE_SCENE_FIELD) || !pk_call_safe(h->core)) {
        show(h, "Not now: close the game's menus first");
        return;
    }
    bool done = false;
    show(h, pd_quick_hatch(h->game, &h->hatch, slot, h->snap->party[slot].personality, hatch_call, hatch_read, hatch_write, h, &done));
    if (done) h->ui->summarySlot = -1;
    h->redraw = true;
}

// --- POKéMON CENTER (PokemonCenter.kt, the summary's CENTER): HEAL THE PARTY, then the game's Move Tutor, Move Deleter and Name
// Rater on the summary's Pokémon, each the game's own special from the free field (pd_center.c). RELEARN's screen opens in two
// steps like the TM screen's: the fade to black, then TM_FADE_FRAMES later the screen. ---

static void center_job(struct pd_helpers* h, const struct pd_helper_now* now) {
    const struct pd_config* cfg = h->game->cfg;
    char why[96];
    if (h->centerStage == 1) {
        if (++h->centerWait < TM_FADE_FRAMES || !pk_call_safe(h->core)) return;
        h->centerStage = 0;
        bool left = tm_main_callback(h->core, cfg) != h->centerCallback;
        if (!pd_center_relearn_finish(h->core, cfg, &h->center, h->centerSlot, h->centerPersonality, left) && !left)
            show(h, pd_center_reason(PD_CENTER_FAILED, "", why, sizeof why));
        return;
    }
    if (!h->centerAsk) return;
    if (!pk_call_safe(h->core)) {
        if (++h->centerTries > 120) {
            h->centerAsk = 0;
            show(h, pd_center_reason(PD_CENTER_FAILED, "", why, sizeof why));
        }
        return;
    }
    const int ask = h->centerAsk, slot = h->centerSlot;
    h->centerAsk = 0;
    const bool battle = h->snap->inBattle || (now->fieldFlags & PK_FIELD_BATTLE);
    const bool busy = now->flying || now->menuOpen || (now->fieldFlags & PK_FIELD_LOCKED) ||
                      (now->scene >= 0 && now->scene != PK_WIDE_SCENE_FIELD);
    if (ask == PD_ACTION_CENTER_HEAL) {
        enum item_result r = heal_party(h->core, cfg, h->rom, h->romSize, busy, battle);
        if (r == ITEM_USED) {
            show(h, "Your POKéMON are fully healed.");
            h->redraw = true;
        } else {
            show(h, item_reason(r));
        }
        return;
    }
    if (slot < 0 || slot >= h->snap->partyCount) return;
    const struct pd_mon* m = &h->snap->party[slot];
    enum pd_center_result r = PD_CENTER_FAILED;
    bool oneStep = false;
    if (ask == PD_ACTION_CENTER_NICKNAME) {
        r = pd_center_nickname(h->core, cfg, &h->center, h->rom, h->romSize, slot, h->centerPersonality, busy, battle);
    } else if (ask == PD_ACTION_CENTER_FORGET) {
        const int i = h->centerMove & 3;
        r = pd_center_forget(h->core, cfg, &h->center, h->rom, h->romSize, slot, h->centerPersonality, i, m->moves[i],
                             h->settings->noHms && h->hmIn, busy, battle);
    } else if (ask == PD_ACTION_CENTER_RELEARN) {
        r = pd_center_relearn_start(h->core, cfg, &h->center, h->rom, h->romSize, slot, h->centerPersonality, busy, battle,
                                    &oneStep);
        if (r == PD_CENTER_OK && !oneStep) {
            h->centerStage = 1;
            h->centerWait = 0;
            h->centerCallback = tm_main_callback(h->core, cfg);
        }
    }
    if (r == PD_CENTER_OK) {
        h->ui->summarySlot = -1; // the game's own screen takes over (FORGET: its tune plays on the field)
        h->redraw = true;
    } else {
        show(h, pd_center_reason(r, m->nickname, why, sizeof why));
    }
}

// --- LAST BALL (GameLastBall / BattleInputController.throwBall): the BATTLE page's ball button throws the ball thrown last
// (else the bag's first) without the bag. BAG is picked as a tap on it would; the player's controller is then caught at
// OpenBagAndChooseItem before the bag opens: the ball out of the bag (RemoveBagItem), into gSpecialVar_ItemId, the controller
// on CompleteWhenChoseItem and the fade turned round. Whatever can't be done, the bag just opens. ---

static int ball_pick(struct pd_helpers* h, int* count) {
    const struct pd_snapshot* s = h->snap;
    *count = 0;
    if (!h->throwOk || !h->settings->lastBall || !s->valid || !s->inBattle || s->isTrainer || s->isDouble || !s->bagOk) return 0;
    if (s->partyCount >= PD_PARTY_SIZE) { // the catch goes to the PC: only with a box that has room
        if (h->ballBoxRoom < 0) {
            struct pd_boxes* pc = h->boxes ? malloc(sizeof *pc) : NULL;
            h->ballBoxRoom = 0;
            if (pc) pd_boxes_read(pc, h->game, h->io.read, h->io.ctx, 0);
            for (int b = 0; pc && pc->ok && b < pc->boxCount && !h->ballBoxRoom; b++) h->ballBoxRoom = pc->count[b] < PD_BOX_SLOTS;
            free(pc);
        }
        if (!h->ballBoxRoom) return 0;
    }
    const struct pd_pocket_items* balls = &s->bag[PD_POCKET_BALLS];
    int pick = -1;
    for (int i = 0; i < balls->count && i < PD_POCKET_SLOTS; i++) {
        if (!balls->items[i].quantity) continue;
        if (pick < 0 || balls->items[i].id == h->ballLast) pick = i;
    }
    if (pick < 0) return 0;
    *count = balls->items[pick].quantity;
    return balls->items[pick].id;
}

static void ball_sample(struct pd_helpers* h) {
    const struct pd_snapshot* s = h->snap;
    if (!h->throwOk) return;
    if (!s->valid || !s->inBattle) h->ballBoxRoom = -1; // read again in the next battle
    const int was = h->ui->lastBallItem, wasCount = h->ui->lastBallCount;
    if (s->valid && s->bagOk) {
        const struct pd_pocket_items* balls = &s->bag[PD_POCKET_BALLS];
        for (int i = 0; s->inBattle && i < h->ballPrevCount; i++) { // a ball whose count dropped was thrown
            int now = 0;
            for (int j = 0; j < balls->count && j < PD_POCKET_SLOTS; j++)
                if (balls->items[j].id == h->ballPrev[i].id) now = balls->items[j].quantity;
            if (now >= h->ballPrev[i].quantity) continue;
            if (h->ballPrev[i].id != h->ballLast) number_write(h, "lastball", h->ballLast = h->ballPrev[i].id);
            break;
        }
        h->ballPrevCount = balls->count < PD_POCKET_SLOTS ? balls->count : PD_POCKET_SLOTS;
        memcpy(h->ballPrev, balls->items, sizeof h->ballPrev[0] * (size_t) h->ballPrevCount);
    }
    h->ui->lastBallItem = ball_pick(h, &h->ui->lastBallCount);
    if (was != h->ui->lastBallItem || wasCount != h->ui->lastBallCount) h->redraw = true;
}

static void ball_throw(struct pd_helpers* h) {
    int count;
    const int item = ball_pick(h, &count);
    if (!item || pd_binput_busy(h->input)) return;
    pd_binput_action(h->input, PD_ACT_BAG);
    h->throwItem = item;
    h->throwFrames = 0;
}

static void throw_job(struct pd_helpers* h) {
    if (h->throwFrames < 0) return;
    if (++h->throwFrames > 180) { // the bag opens, as BAG would
        h->throwFrames = -1;
        return;
    }
    const struct pd_qol_ball* f = &h->ballFns;
    uint8_t raw[16];
    if (!h->io.read(h->io.ctx, f->controllerFuncs, raw, sizeof raw)) return;
    int battler = -1;
    for (int i = 0; i < 4 && battler < 0; i++) {
        const uint32_t w = (uint32_t) raw[4 * i] | (uint32_t) raw[4 * i + 1] << 8 | (uint32_t) raw[4 * i + 2] << 16 | (uint32_t) raw[4 * i + 3] << 24;
        if (w == (f->openBag | 1u)) battler = i;
    }
    if (battler < 0 || !pk_call_safe(h->core)) return; // not there yet, or mid-interrupt: the next frame
    h->throwFrames = -1;
    bool ok = true;
    if (call(h, h->game->cfg->fieldRemoveBag, (uint32_t) h->throwItem, 1, 0, 0, &ok) != 1 || !ok) return; // no: the bag opens
    uint8_t fade = 0;
    const uint32_t active = f->paletteFade + (uint32_t) f->paletteActiveOff, cwci = f->completeWhenChose | 1u;
    h->io.read(h->io.ctx, active, &fade, 1);
    const uint8_t id[2] = { (uint8_t) h->throwItem, (uint8_t) (h->throwItem >> 8) };
    const uint8_t fn[4] = { (uint8_t) cwci, (uint8_t) (cwci >> 8), (uint8_t) (cwci >> 16), (uint8_t) (cwci >> 24) };
    const uint8_t still = fade & (uint8_t) ~f->paletteActiveMask;
    if (h->io.write(h->io.ctx, f->itemIdVar, id, 2) && h->io.write(h->io.ctx, f->controllerFuncs + 4u * (uint32_t) battler, fn, 4) &&
        h->io.write(h->io.ctx, active, &still, 1))
        call(h, f->beginNormalPaletteFade, 0xFFFFFFFFu, 0, 0, 0, &ok); // from 0 to 0: the palettes as they were
}

// --- UNDO TURN (GameBattleUndo): each turn of a single battle starts with a state, the newest three kept, and the BATTLE
// page's UNDO loads one back. A turn starts when the action menu opens after the battle ran (its menus left for UNDO_SETTLE
// frames); a RUN a trainer's battle refuses is the same turn. The desktop core's rules, its ring in files. ---

#define UNDO_SETTLE 90

static bool battle_menu(int st) {
    return st == PD_BATTLE_ACTION || st == PD_BATTLE_MOVE || st == PD_BATTLE_TARGET || st == PD_BATTLE_PARTY_OPEN || st == PD_BATTLE_BAG_OPEN;
}

static void undo_update(struct pd_helpers* h) {
    const int turns = h->undoAtNewest ? h->undoDepth - 1 : h->undoDepth;
    if (h->ui->undoTurns != turns) h->redraw = true;
    h->ui->undoTurns = turns;
}

static void undo_clear(struct pd_helpers* h) {
    h->undoHead = h->undoCursor = -1;
    h->undoDepth = 0;
    h->undoAtNewest = h->undoPending = h->undoLoading = h->undoOwnLoad = h->undoRefusedRun = h->undoAsk = false;
    h->undoBusy = UNDO_SETTLE; // the battle's first menu is a new turn
    undo_update(h);
}

static void undo_tick(struct pd_helpers* h) {
    const struct pd_snapshot* s = h->snap;
    const int st = s->valid && s->inBattle ? (int) h->input->state : PD_BATTLE_NONE;
    if (!h->settings->undoTurn || !h->host->undoTurnSupported || h->host->nuzlockeOn || s->isDouble || st == PD_BATTLE_NONE) {
        if (h->undoDepth || h->undoPending || h->ui->undoTurns) undo_clear(h);
        h->undoLast = st;
        return;
    }
    if (st == PD_BATTLE_ACTION && h->game->cfg->actionCursor) {
        uint8_t cell = 0xFF;
        if (h->io.read(h->io.ctx, h->game->cfg->actionCursor, &cell, 1) && cell < 4) h->undoCursor = cell;
    }
    if (st == PD_BATTLE_ACTION && h->undoLoading) {
        h->undoLoading = false; // the loaded turn's menu: that state is the newest already
        h->undoAtNewest = true;
    } else if (st == PD_BATTLE_ACTION && !battle_menu(h->undoLast)) {
        if (h->undoBusy >= UNDO_SETTLE && !h->undoRefusedRun) h->undoPending = true;
        h->undoRefusedRun = false;
    } else if (!battle_menu(st)) {
        if (battle_menu(h->undoLast)) {
            h->undoBusy = 0;
            if (h->undoLast == PD_BATTLE_ACTION && s->isTrainer && h->undoCursor == 3) h->undoRefusedRun = true;
        }
        if (++h->undoBusy == UNDO_SETTLE && !h->undoRefusedRun) h->undoAtNewest = false; // the turn is being played
    } else {
        h->undoRefusedRun = false;
    }
    h->undoLast = st;
    undo_update(h);
}

static const char* turn_name(int slot) {
    static const char* const NAMES[PD_UNDO_RING] = { "turn0", "turn1", "turn2" };
    return NAMES[slot];
}

static void undo_job(struct pd_helpers* h) {
    if (h->undoPending) {
        h->undoPending = false;
        const int slot = (h->undoHead + 1) % PD_UNDO_RING;
        if (h->io.saveState(h->io.ctx, turn_name(slot))) {
            h->undoHead = slot;
            if (h->undoDepth < PD_UNDO_RING) h->undoDepth++;
            h->undoAtNewest = true;
        }
        undo_update(h);
    }
    if (!h->undoAsk) return;
    h->undoAsk = false;
    if (h->ui->undoTurns <= 0 || h->undoHead < 0) return;
    // The newest turn's start, or the one before while the game already sits at the newest's menu.
    const int head = h->undoHead, depth = h->undoDepth;
    const bool newest = h->undoAtNewest;
    if (newest) {
        h->undoHead = (h->undoHead + PD_UNDO_RING - 1) % PD_UNDO_RING;
        h->undoDepth--;
    }
    h->undoAtNewest = h->undoLoading = h->undoOwnLoad = true;
    const bool ok = h->io.loadState(h->io.ctx, turn_name(h->undoHead));
    h->undoOwnLoad = false;
    if (!ok) { // the ring as it was: the game is still where it was
        h->undoHead = head;
        h->undoDepth = depth;
        h->undoAtNewest = newest;
        h->undoLoading = false;
    }
    undo_update(h);
}

// --- BOSS RETRY (GameBattleRetry): a trainer battle's start kept as a state; a battle that ends with the whole party
// fainted asks on the companion, and RETRY loads that start back. ---

static void boss_clear(struct pd_helpers* h) { h->bossTried = h->bossArmed = h->bossLost = h->bossPending = false; }

static void boss_sample(struct pd_helpers* h) {
    const struct pd_snapshot* s = h->snap;
    if (!h->settings->bossRetry || !h->host->bossRetrySupported) {
        boss_clear(h);
        h->bossAsking = false;
        return;
    }
    if (!s->valid) return;
    if (!s->inBattle) {
        if (h->bossArmed && h->bossLost) {
            h->bossAsking = true;
            h->ui->overlay = PD_OVERLAY_CONFIRM_RETRY;
            h->redraw = true;
        }
        boss_clear(h);
        return;
    }
    if (s->partyCount > 0) {
        bool down = true;
        for (int i = 0; i < s->partyCount; i++) down &= s->party[i].egg || s->party[i].hp <= 0;
        if (down) h->bossLost = true;
    }
    if (h->bossTried || !s->isTrainer) return;
    h->bossTried = h->bossPending = true;
    h->bossAsking = false; // a new battle's start replaces the one asked about
}

static void boss_job(struct pd_helpers* h) {
    if (h->bossPending) {
        h->bossPending = false;
        h->bossArmed = h->io.saveState(h->io.ctx, "boss");
    }
    if (!h->retryAsk) return;
    h->retryAsk = false;
    if (!h->bossAsking) return;
    h->bossAsking = false;
    h->bossOwnLoad = true;
    const bool ok = h->io.loadState(h->io.ctx, "boss");
    h->bossOwnLoad = false;
    if (!ok) show(h, "State load failed");
}

// --- GAME CLOCK (GameClock): the game starts at MORNING 7:00, DAY 13:00 or NIGHT 23:00 today and runs on from there ---

static void clock_apply(struct pd_helpers* h) {
    if (!h->host->gameClockSupported) return;
    int64_t offset = 0;
    if (h->settings->gameClock > 0 && h->settings->gameClock < 4) {
        static const int HOURS[] = { 0, 7, 13, 23 };
        const time_t now = time(NULL);
        const struct tm* t = localtime(&now);
        if (t) {
            struct tm target = *t;
            target.tm_hour = HOURS[h->settings->gameClock];
            target.tm_isdst = -1;
            offset = (int64_t) (mktime(&target) - now);
        }
    }
    h->io.clock(h->io.ctx, offset);
}

// --- The session's calls ---

void pd_helpers_end(struct pd_helpers* h) {
    if (h->host) {
        spoil_write(h);
        hunts_write(h);
    }
    if (h->gbIn && h->io.gbUnpatch) h->io.gbUnpatch(h->io.ctx); // the cart's own bytes back before its core goes
    pd_makeover_end(&h->makeover);
    free(h->gb);
    free(h->shinyRoller);
    free(h->missions);
    memset(h, 0, sizeof *h);
}

// --- A Game Boy game's patches (pd_gb_patches.h): taken out all at once and the wanted ones put back in, as the app does ---

enum { GB_TEXT, GB_TMS, GB_BEEP, GB_POISON, GB_EXP, GB_RUN, GB_CATCH, GB_FISH, GB_HM, GB_PATCHES };

static const struct pd_gb_patch* gb_patch(const struct pd_gb_patches* p, int i) {
    const struct pd_gb_patch* all[GB_PATCHES] = { &p->text, &p->tms, &p->beep, &p->poison, &p->exp, &p->run, &p->catchAll,
                                                   &p->fish, &p->hm };
    return all[i];
}

static unsigned gb_wanted(const struct pd_helpers* h) {
    const struct pd_settings* st = h->settings;
    unsigned w = 0;
    if (st->instantText) w |= 1u << GB_TEXT;
    if (st->reusableTms) w |= 1u << GB_TMS;
    if (!st->lowHpBeep) w |= 1u << GB_BEEP;
    if (!st->fieldPoison) w |= 1u << GB_POISON;
    if (st->expShare) w |= 1u << GB_EXP;
    if (st->runningShoes) w |= 1u << GB_RUN;
    if (st->alwaysCatch && !h->host->nuzlockeOn) w |= 1u << GB_CATCH; // never in a NUZLOCKE run
    if (st->easyFishing) w |= 1u << GB_FISH;
    if (st->noHms) w |= 1u << GB_HM;
    return w & h->gbHave;
}

static void gb_sync(struct pd_helpers* h) {
    if (!h->gb || !h->io.gbPatch || !h->io.gbUnpatch) return;
    unsigned want = gb_wanted(h);
    if (want == h->gbIn) return;
    if (h->gbIn) h->io.gbUnpatch(h->io.ctx);
    h->gbIn = 0;
    for (int i = 0; i < GB_PATCHES; i++) {
        if (!(want & 1u << i)) continue;
        const struct pd_gb_patch* p = gb_patch(h->gb, i);
        bool all = true;
        for (int k = 0; k < p->count && all; k++) all = h->io.gbPatch(h->io.ctx, &p->w[k]);
        if (all) {
            h->gbIn |= 1u << i;
            continue;
        }
        // The cart's bytes weren't what the patch expects (another's there): this one is left out from now on.
        h->gbHave &= ~(1u << i);
        h->io.gbUnpatch(h->io.ctx);
        h->gbIn = 0;
        gb_sync(h);
        return;
    }
}

// EXP SHARE on the Game Boy: the participants byte marks every party Pokémon that can fight, each frame of a battle.
static void gb_exp_tick(struct pd_helpers* h) {
    const struct pd_snapshot* s = h->snap;
    if (!(h->gbIn & 1u << GB_EXP) || !h->gb->expFlags || !s->valid || !s->inBattle) return;
    uint8_t mask = 0, now;
    for (int i = 0; i < s->partyCount && i < PD_PARTY_SIZE; i++)
        if (!s->party[i].egg && s->party[i].species > 0 && s->party[i].hp > 0) mask |= (uint8_t) (1u << i);
    if (mask && h->io.read(h->io.ctx, h->gb->expFlags, &now, 1) && now != mask) h->io.write(h->io.ctx, h->gb->expFlags, &mask, 1);
}

static void gb_start(struct pd_helpers* h) {
    struct pd_game* g = h->game;
    struct pd_host_info* host = h->host;
    h->gbGame = g->kind == PD_GAME_GB && g->cfg && g->cfg->gb && !g->blocked;
    if (h->gbGame) {
        const struct pd_gb_config* gc = g->cfg->gb;
        host->hasHelperRows = true;
        // SHINY ALERT where the battle read knows shinies (Gen 2 by its DVs), UNCAUGHT ALERT where the Pokédex is read.
        host->shinyAlertSupported = gc->gen == 2 && !gc->polished;
        host->uncaughtAlertSupported = gc->dexCaught != 0;
        host->bossRetrySupported = h->io.saveState != NULL;
    }
    if (g->blocked || !h->rom || !h->io.gbPatch || g->kind != PD_GAME_GB) return;
    h->gb = malloc(sizeof *h->gb);
    if (!h->gb) return;
    if (!pd_gb_patches_find(h->rom, h->romSize, g->sha1, h->gb)) {
        free(h->gb);
        h->gb = NULL;
        return;
    }
    for (int i = 0; i < GB_PATCHES; i++)
        if (gb_patch(h->gb, i)->count) h->gbHave |= 1u << i;
    if (!h->gb->expFlags) h->gbHave &= ~(1u << GB_EXP);
    host->textSupported = (h->gbHave >> GB_TEXT) & 1;
    host->tmsSupported = (h->gbHave >> GB_TMS) & 1;
    host->lowHpBeepSupported = (h->gbHave >> GB_BEEP) & 1;
    host->fieldPoisonSupported = (h->gbHave >> GB_POISON) & 1;
    host->expShareSupported = (h->gbHave >> GB_EXP) & 1;
    host->runningShoesSupported = (h->gbHave >> GB_RUN) & 1;
    host->alwaysCatchSupported = (h->gbHave >> GB_CATCH) & 1;
    host->easyFishingSupported = (h->gbHave >> GB_FISH) & 1;
    host->noHmsSupported = (h->gbHave >> GB_HM) & 1;
}

static void find_patches(struct pd_helpers* h) {
    uint32_t at[PD_HELPER_SITES];
    pd_helper_sites(h->game, at);
    h->beepCount = pd_low_hp_beep_at(h->rom, h->romSize, at[PD_SITE_BEEP], h->beep);
    h->poisonCount = pd_field_poison_at(h->rom, h->romSize, at[PD_SITE_POISON], h->poison);
    h->ballCount = pd_always_catch_at(h->rom, h->romSize, at[PD_SITE_CATCH], h->ball);
    h->fishCount = pd_easy_fishing_at(h->rom, h->romSize, at[PD_SITE_BITE], at[PD_SITE_DOTS], h->fish);
    h->hmCount = pd_qol_no_hms_at(h->rom, h->romSize, at[PD_SITE_HM_CHECK], at[PD_SITE_HM_SURF], h->hm, PD_HM_WRITES_MAX);
    if (!h->hmCount) h->hmCount = pd_qol_no_hms_newer_at(h->rom, h->romSize, &at[PD_SITE_HM_NEWER], h->hm, PD_HM_WRITES_MAX);
    h->expOk = pd_qol_exp_from(h->rom, h->romSize, at[PD_SITE_GETEXP], at[PD_SITE_EXP_ARRAY], &h->exp);
    h->expByGame = at[PD_SITE_EXP_ARRAY] == PD_EXP_BY_GAME;
    h->capOk = pd_qol_level_cap_find(h->rom, h->romSize, h->exp.getexp, &h->cap);
    if (!h->capOk) h->capOk = pd_qol_challenge_cap_at(h->rom, h->romSize, &at[PD_SITE_CAP_TEST], &h->cap);
    const struct pd_config* cfg = h->game->cfg;
    h->centerOk = pd_center_find(cfg, h->rom, h->romSize, at, &h->center);
    h->throwOk = h->itemsOk && cfg->fieldRemoveBag &&
                 pd_qol_ball_find(h->rom, h->romSize, cfg->completeWhenChoseItem, cfg->battlerControllerFuncs, &h->ballFns);
}

// --- CHEATS' BUILT IN (the app's BuiltInCheats, a GBA game's way): no code to find, the game's own memory as the companion
// maps it, each this game's own (the "builtin" file) and only while CHEATS is ON. INFINITE HP: gBattleMons[0] / [2]'s HP
// back to full each frame while above 0 (a hit bigger than its whole HP still knocks it out); INFINITE PP: a move's PP back
// to what it had as the Pokémon came out; both in its party record too (pd_party_refill); MAX MONEY: SaveBlock1's money held at the most the game allows, stored as the
// game stores it (XOR the save's key), which its save keeps once the game saves. ---

static void builtin_start(struct pd_helpers* h) {
    const struct pd_config* cfg = h->game->cfg;
    uint8_t can = 0;
    if (h->on && cfg->battleMons) can |= PD_CHEAT_HP | PD_CHEAT_PP;
    if (h->on && !cfg->moneyUnknown && cfg->saveBlock1Ptr && cfg->saveBlock2Ptr) can |= PD_CHEAT_MONEY;
    h->host->builtInCheats = can;
    h->builtIn = can ? (uint8_t) number_read(h, "builtin") & can : 0;
    h->host->builtInOn = h->builtIn;
    h->builtInKept[0] = h->builtInKept[1] = false;
}

static void builtin_flip(struct pd_helpers* h, int bit) {
    if (!(h->host->builtInCheats & bit)) return;
    h->builtIn ^= (uint8_t) bit;
    h->host->builtInOn = h->builtIn;
    number_write(h, "builtin", h->builtIn);
    h->redraw = true;
}

static bool block(const struct pd_helpers* h, uint32_t at, uint32_t* out) {
    const struct pd_config* cfg = h->game->cfg;
    if (cfg->staticSaveBlocks) *out = at;
    else if (!h->io.read(h->io.ctx, at, out, 4)) return false;
    return *out >= 0x02000000u && *out < 0x04000000u;
}

static void builtin_tick(struct pd_helpers* h) {
    if (!h->builtIn || !h->settings->cheats) return;
    const struct pd_config* cfg = h->game->cfg;
    const struct pd_snapshot* s = h->snap;
    if (!s->valid || !s->inBattle) h->builtInKept[0] = h->builtInKept[1] = false, h->builtInFrames = 0;
    if ((h->builtIn & (PD_CHEAT_HP | PD_CHEAT_PP)) && s->valid && s->inBattle) {
        const struct pd_battle_layout* l = cfg->battleLayout ? cfg->battleLayout : &pd_battle_layout_vanilla;
        uint8_t mon[256];
        const bool party = h->builtInFrames++ % PD_PARTY_REFILL_EVERY == 0;
        for (int k = 0; k < 2 && l->size <= (int) sizeof mon; k++) {
            const uint32_t base = cfg->battleMons + (uint32_t) (k * 2) * (uint32_t) l->size;
            if (!h->io.read(h->io.ctx, base, mon, (size_t) l->size)) continue;
            if (!((mon[l->species] | mon[l->species + 1] << 8) & l->speciesMask)) continue;
            if (h->builtIn & PD_CHEAT_HP) {
                unsigned hp = mon[l->hp] | mon[l->hp + 1] << 8, max = mon[l->maxHp] | mon[l->maxHp + 1] << 8;
                if (hp > 0 && hp < max) h->io.write(h->io.ctx, base + (uint32_t) l->hp, mon + l->maxHp, 2);
            }
            // A Pokémon switched in is another one: its PP as it came out is what's kept.
            uint8_t who[PD_BATTLER_WHO];
            pd_battler_who(l, mon, who);
            if (!h->builtInKept[k] || memcmp(who, h->builtInWho[k], sizeof who)) {
                memcpy(h->builtInWho[k], who, sizeof who);
                memcpy(h->builtInPp[k], mon + l->pp, 4);
                h->builtInKept[k] = true;
            }
            for (int m = 0; m < 4; m++) // PP that went up (an Ether)
                if (mon[l->pp + m] > h->builtInPp[k][m]) h->builtInPp[k][m] = mon[l->pp + m];
            if (party) {
                // Its record in the party, which is what's left of it after the battle. Not a battler at 0 HP: the game is
                // about to put that in its record.
                uint32_t at;
                struct pd_party_patch fix[3];
                const bool hp = (h->builtIn & PD_CHEAT_HP) && (mon[l->hp] | mon[l->hp + 1] << 8) > 0;
                const int n = pd_party_refill(cfg, mon, k * 2, h->builtIn & PD_CHEAT_PP ? h->builtInPp[k] : NULL, hp, h->io.read,
                                              h->io.ctx, &at, fix);
                for (int i = 0; i < n; i++) h->io.write(h->io.ctx, at + (uint32_t) fix[i].off, fix[i].bytes, (size_t) fix[i].size);
            }
            if (!(h->builtIn & PD_CHEAT_PP)) continue;
            uint8_t fixed[4];
            bool low = false;
            for (int m = 0; m < 4; m++) {
                fixed[m] = mon[l->pp + m] > h->builtInPp[k][m] ? mon[l->pp + m] : h->builtInPp[k][m];
                low |= fixed[m] != mon[l->pp + m];
            }
            if (low) h->io.write(h->io.ctx, base + (uint32_t) l->pp, fixed, 4);
        }
    }
    uint32_t sb1, sb2, key = 0, money;
    if ((h->builtIn & PD_CHEAT_MONEY) && block(h, cfg->saveBlock1Ptr, &sb1) && block(h, cfg->saveBlock2Ptr, &sb2) &&
        (cfg->encryptionKeyOff < 0 || h->io.read(h->io.ctx, sb2 + (uint32_t) cfg->encryptionKeyOff, &key, 4)) &&
        h->io.read(h->io.ctx, sb1 + cfg->moneyOff, &money, 4)) {
        uint32_t want = (cfg->maxMoney ? cfg->maxMoney : 999999u) ^ key;
        if (money != want) h->io.write(h->io.ctx, sb1 + cfg->moneyOff, &want, 4);
    }
}

void pd_helpers_start(struct pd_helpers* h, struct mCore* core, struct pd_game* g, struct pd_ui* ui, struct pd_binput* in,
                      struct pd_host_info* host, struct pd_settings* settings, const struct pd_snapshot* snap,
                      const struct pd_boxes* boxes, bool itemsOk, bool healOk, const struct pd_helper_io* io) {
    pd_helpers_end(h);
    h->core = core;
    h->game = g;
    h->ui = ui;
    h->input = in;
    h->host = host;
    h->settings = settings;
    h->snap = snap;
    h->boxes = boxes;
    h->io = *io;
    h->rom = g->rom;
    h->romSize = g->romSize;
    h->itemsOk = itemsOk;
    h->gba = g->kind != PD_GAME_GB && g->rom != NULL && !(g->cfg && g->cfg->gb);
    h->on = h->gba && g->cfg && !g->blocked;
    h->throwFrames = h->ballPrevCount = h->ballBoxRoom = -1;
    const bool plain = g->blocked != NULL, files = h->io.path != NULL;

    if (h->on) find_patches(h);
    host->hasHelperRows = h->on;
    host->lowHpBeepSupported = h->beepCount > 0;
    host->fieldPoisonSupported = h->poisonCount > 0;
    host->alwaysCatchSupported = h->ballCount > 0;
    host->easyFishingSupported = h->fishCount > 0;
    host->noHmsSupported = h->hmCount > 0;
    host->expShareSupported = h->expOk;
    host->expShareByGame = h->on && h->expByGame;
    const struct pd_guide* guide = h->capOk ? pd_guide_for(g) : NULL; // a NEXT BOSS list for the cap to follow
    host->levelCapSupported = guide && guide->bossCount > 0;
    host->levelCapLevel = 0;
    host->repelRefillSupported = h->on && itemsOk;
    host->lastBallSupported = h->throwOk;
    host->healPartySupported = h->on && healOk;
    host->centerForgetSupported = h->centerOk && h->center.forget >= 0;
    host->centerNicknameSupported = h->centerOk && h->center.nickname >= 0;
    host->centerRelearnSupported = h->centerOk && (h->center.relearn >= 0 || h->center.relearnSpecial >= 0);
    h->shinyOk = h->on && pd_shiny_target(g, &h->shinyTarget);
    host->shinyOddsSupported = h->shinyOk;
    host->shinyAlertSupported = h->on && pd_shiny_supported(g);
    // UNCAUGHT ALERT: the Pokédex's caught flags and the battle's kind read.
    host->uncaughtAlertSupported = h->on && g->cfg->dexBlock && g->cfg->dexBytes && g->cfg->battleTypeFlags;
    host->quickHatchSupported = h->on && pd_quick_hatch_find(g, &h->hatch);
    host->wildPinSupported = h->on && pd_wild_pin_game(g);
    host->battleCoachSupported = h->on && pd_move_effect_name(g, 1) != NULL;
    host->undoTurnSupported = host->bossRetrySupported = h->on && h->io.saveState;
    host->runningShoesSupported = false;
    builtin_start(h);
    gb_start(h);
    const struct pd_makeover_io mio = { .ctx = h->io.ctx, .romWrite = h->io.romWrite, .repalette = h->io.repalette };
    pd_makeover_start(&h->makeover, core, g, h->io.lookDir, &mio, host);

    h->shinyHunt = host->shinyHuntCount = host->shinyAlertSupported ? number_read(h, "shiny") : 0;
    h->shinyAlertWas = settings->shinyAlert;
    h->ballLast = h->throwOk ? number_read(h, "lastball") : 0;

    // GAME CLOCK: the GBA's, and Gold / Silver / Crystal's; kept per game.
    host->gameClockSupported = !plain && (h->gba || (g->cfg && g->cfg->gb && g->cfg->gb->gen == 2)) && h->io.clock;
    settings->gameClock = host->gameClockSupported ? number_read(h, "clock") : 0;
    if (settings->gameClock > 3) settings->gameClock = 0;
    h->clockSaved = settings->gameClock;
    clock_apply(h);

    pd_spoil_reset();
    host->spoilersSupported = files && g->cfg && !plain;
    char* text = host->spoilersSupported ? file_read(h, "spoilers") : NULL;
    if (text) pd_spoil_parse(text);
    free(text);

    pd_hunts_reset();
    host->huntSupported = files && g->cfg && !plain && !(g->cfg->gb && g->cfg->gb->gen == 1); // Gen 1 has no shinies
    host->huntCanRestart = true;
    text = host->huntSupported ? file_read(h, "hunts") : NULL;
    if (text) pd_hunt_parse(text);
    free(text);

    h->missionsOk = !plain && pd_missions_supported(g);
    h->missions = h->missionsOk ? calloc(1, sizeof *h->missions) : NULL;
    ui->missions = h->missions;

    undo_clear(h);
    h->undoLast = PD_BATTLE_NONE;
    ui->lastBallItem = ui->lastBallCount = 0;
    pin_clear(h);
    if (h->on) patches_sync(h);
    gb_sync(h);
    h->redraw = false;
}

void pd_helpers_settings(struct pd_helpers* h) {
    if (!h->host) return;
    if (h->on) patches_sync(h);
    gb_sync(h);
    if (h->settings->gameClock != h->clockSaved) {
        h->clockSaved = h->settings->gameClock;
        number_write(h, "clock", h->clockSaved);
        clock_apply(h);
    }
}

void pd_helpers_frame(struct pd_helpers* h, const struct pd_helper_now* now) {
    if (h->gb) gb_exp_tick(h);
    if (!h->on) return;
    exp_tick(h);
    builtin_tick(h);
    shiny_tick(h, now);
    undo_tick(h);
}

void pd_helpers_sample(struct pd_helpers* h, const struct pd_helper_now* now) {
    if (!h->host || h->game->blocked) return;
    spoil_tick(h, now);
    hunt_tick(h, now);
    const struct pd_snapshot* s = h->snap;
    const bool field = s->valid && !s->inBattle && now->scene == PK_WIDE_SCENE_FIELD && !(now->fieldFlags & PK_FIELD_BATTLE);
    pd_makeover_tick(&h->makeover, h->settings, s, field, now->frame, h->host);
    if (h->gbGame) {
        alert_tick(h);
        uncaught_tick(h);
        boss_sample(h);
        return;
    }
    if (!h->on) return;
    alert_tick(h);
    uncaught_tick(h);
    pin_tick(h);
    ball_sample(h);
    boss_sample(h);
}

void pd_helpers_jobs(struct pd_helpers* h, const struct pd_helper_now* now) {
    if (!h->host || h->game->blocked) return;
    if (h->missionsOk && h->missions && h->ui->tab == PD_TAB_MISSIONS && (now->frame % 30 == 0 || !h->missions->valid)) {
        struct pd_mission_log* before = malloc(sizeof *before);
        if (before) *before = *h->missions;
        pd_missions_read(h->missions, h->game, h->io.read, h->io.ctx);
        if (!before || memcmp(before, h->missions, sizeof *before)) h->redraw = true;
        free(before);
    }
    if (now->frame - h->writeAt >= WRITE_EVERY) {
        h->writeAt = now->frame;
        spoil_write(h);
        hunts_write(h);
    }
    gb_sync(h); // a NUZLOCKE run started or ended
    if (h->gbGame) boss_job(h);
    if (!h->on) return;
    patches_sync(h);
    cap_tick(h, now);
    if (now->frame % 30 == 0) refill_tick(h, now);
    hatch_job(h, now);
    center_job(h, now);
    throw_job(h);
    undo_job(h);
    boss_job(h);
}

bool pd_helpers_action(struct pd_helpers* h, enum pd_action action) {
    switch (action) {
    case PD_ACTION_QUICK_HATCH: h->hatchAsk = true; return true;
    case PD_ACTION_CENTER_HEAL: case PD_ACTION_CENTER_RELEARN: case PD_ACTION_CENTER_NICKNAME: case PD_ACTION_CENTER_FORGET:
        if (h->centerStage) return true;
        h->centerAsk = (int) action;
        h->centerTries = 0;
        h->centerSlot = h->ui->summarySlot;
        h->centerMove = h->ui->centerMove;
        h->centerPersonality = h->centerSlot >= 0 && h->centerSlot < h->snap->partyCount ? h->snap->party[h->centerSlot].personality : 0;
        return true;
    case PD_ACTION_WILD_PIN:
        if (!h->ui->wildPinBlocked) pin_set(h, h->ui->pinAskSpecies, h->ui->pinAskMethod);
        return true;
    case PD_ACTION_LAST_BALL: ball_throw(h); return true;
    case PD_ACTION_UNDO_TURN: h->undoAsk = true; return true;
    case PD_ACTION_BOSS_RETRY: h->retryAsk = true; return true;
    case PD_ACTION_BUILTIN_CHEAT: builtin_flip(h, h->ui->actionSlot); return true;
    default: return false;
    }
}

void pd_helpers_jumped(struct pd_helpers* h) {
    if (!h->host) return;
    if (h->shinyRoller) pd_shiny_roller_forget(h->shinyRoller);
    h->hatchAsk = false;
    h->centerAsk = h->centerStage = 0;
    h->throwFrames = -1;
    h->ballPrevCount = h->ballBoxRoom = -1;
    h->refillKind = h->refillSteps = 0;
    h->shinyCounted = h->shinyAlerted = false;
    memset(&h->uncaught, 0, sizeof h->uncaught); // what the game's memory holds from before isn't known
    pd_makeover_jumped(&h->makeover);
    if (h->undoOwnLoad) return; // its own load stays inside the battle
    undo_clear(h);
    boss_clear(h);
    if (!h->bossOwnLoad) h->bossAsking = false;
    if (h->host->huntSupported) pd_hunt_state_loaded(); // a RESETS hunt's next try
}
