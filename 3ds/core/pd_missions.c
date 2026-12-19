// MISSIONS: the app's Missions.kt (MissionLogs), RomMissionText.kt and ThumbEval.kt in C. Keep them in step.
#include "pd_missions.h"

#include <stdio.h>
#include <string.h>

#include "pd_dex.h"
#include "pd_tables.h"

#define QUEST_RECORD 28
#define SUB_RECORD 24
#define LOW_FLAG_BYTES 0x120
#define LOW_VAR_COUNT 0x100
#define GAME_STAT_COUNT 64
#define CAUGHT_BYTES 125
#define NAME_BYTES 8
#define SUB_BIT_BYTES 32
#define MAX_TEXT 320
#define ITEM_POOL 1024
#define STAGE_POOL 512

static uint16_t u16(const uint8_t* p) { return (uint16_t) (p[0] | p[1] << 8); }
static uint32_t u32(const uint8_t* p) { return (uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16 | (uint32_t) p[3] << 24; }
static bool in_rom(uint32_t p) { return p >= 0x08000000u && p < 0x0A000000u; }
static bool in_ram(uint32_t p) { return p >= 0x02000000u && p < 0x04000000u; }

bool pd_missions_supported(const struct pd_game* g) {
    return g && g->cfg && g->cfg->missionTable != 0 && g->cfg->missionMax > 0;
}

// ---- The ROM's records, once per ROM ----

static struct {
    unsigned romId;
    int count, itemCount, stageCount;
    struct pd_mission_record records[PD_MISSIONS_MAX];
    struct pd_mission_item items[ITEM_POOL];
    uint32_t stages[STAGE_POOL];
} rom;

static bool rom_bytes(const struct pd_game* g, uint32_t addr, void* out, size_t len) {
    return in_rom(addr) && pd_rom_read(g, addr, out, len);
}

static void read_unbound(const struct pd_game* g, const struct pd_config* c) {
    uint8_t p4[4], b[16], e[16];
    for (int i = 0; i < c->missionMax && i < PD_MISSIONS_MAX; i++) {
        if (!rom_bytes(g, c->missionTable + (uint32_t) i * 4, p4, 4)) break;
        uint32_t p = u32(p4);
        if (!in_rom(p) || !rom_bytes(g, p, b, 16)) break;
        struct pd_mission_record* r = &rom.records[rom.count];
        memset(r, 0, sizeof *r);
        r->index = i;
        r->name = u32(b);
        r->variable = u16(b + 4);
        r->activeAt = b[6], r->rewardAt = b[7], r->doneAt = b[8];
        r->person = b[9], r->mapsec = b[10], r->kind = b[11];
        r->data = u32(b + 12);
        r->unlockFlag = r->doneFlag = -1;
        r->itemFirst = rom.itemCount;
        r->stageFirst = rom.stageCount;
        if (r->kind == PD_MISSION_KIND_CHECKLIST && in_rom(r->data)) {
            for (uint32_t at = r->data + 4; r->itemCount < PD_MISSION_ITEMS_MAX && rom.itemCount < ITEM_POOL; at += 16) {
                if (!rom_bytes(g, at, e, 16) || !in_rom(u32(e + 4))) break;
                struct pd_mission_item* it = &rom.items[rom.itemCount++];
                *it = (struct pd_mission_item){ .name = u32(e), .text = u32(e + 4), .key = u16(e + 8), .icon = u16(e + 10),
                                                .mapsec = u16(e + 12), .iconIsSpecies = e[14] != 0, .keyIsSpecies = e[15] != 0 };
                r->itemCount++;
            }
        } else if (r->kind == PD_MISSION_KIND_STAGES && in_rom(r->data)) {
            int n = r->doneAt + 1 < PD_MISSION_ITEMS_MAX ? r->doneAt + 1 : PD_MISSION_ITEMS_MAX;
            for (int k = 0; k < n && rom.stageCount < STAGE_POOL; k++) {
                if (!rom_bytes(g, r->data + (uint32_t) k * 4, p4, 4) || !in_rom(u32(p4))) break;
                rom.stages[rom.stageCount++] = u32(p4);
                r->stageCount++;
            }
        }
        rom.count++;
    }
}

// The quest menu's records: name, text, text once done, place, sprite (u16), its kind (u8), sub-quests, their count.
static void read_quest_menu(const struct pd_game* g, const struct pd_config* c) {
    uint8_t q[QUEST_RECORD], e[SUB_RECORD];
    for (int i = 0; i < c->missionMax && i < PD_MISSIONS_MAX; i++) {
        if (!rom_bytes(g, c->missionTable + (uint32_t) i * QUEST_RECORD, q, QUEST_RECORD) || !in_rom(u32(q))) break;
        struct pd_mission_record* r = &rom.records[rom.count++];
        memset(r, 0, sizeof *r);
        r->index = i;
        r->name = u32(q);
        r->variable = -1;
        r->kind = PD_MISSION_KIND_TEXT;
        r->data = u32(q + 4);
        r->doneText = u32(q + 8);
        r->place = u32(q + 12);
        r->person = u16(q + 16);
        r->unlockFlag = r->doneFlag = -1;
        r->itemFirst = rom.itemCount;
        const uint32_t subs = u32(q + 20);
        const int subCount = q[24];
        if (subCount > 0 && in_rom(subs)) {
            for (int k = 0; k < subCount && k < PD_MISSION_ITEMS_MAX && rom.itemCount < ITEM_POOL; k++) {
                if (!rom_bytes(g, subs + (uint32_t) k * SUB_RECORD, e, SUB_RECORD)) break;
                rom.items[rom.itemCount++] = (struct pd_mission_item){ .key = (int) u32(e), .name = u32(e + 4), .text = u32(e + 8),
                                                                       .place = u32(e + 12), .icon = u16(e + 16) };
                r->itemCount++;
            }
        }
    }
}

// Each list's records: a name, a text, an unlock flag and a done flag where the config says; a record without a name
// ends a list. Indexes run on across the lists.
static void read_flag_quests(const struct pd_game* g, const struct pd_config* c) {
    const int stride = c->missionStride > 0 ? c->missionStride : 16;
    uint32_t tables[3] = { c->missionTable, c->missionMoreTables[0], c->missionMoreTables[1] };
    int counts[3] = { c->missionMax, c->missionMoreCounts[0], c->missionMoreCounts[1] };
    uint8_t b[64];
    if (stride > (int) sizeof b) return;
    for (int cat = 0; cat < 3; cat++) {
        if (!tables[cat]) continue;
        for (int i = 0; i < counts[cat] && rom.count < PD_MISSIONS_MAX; i++) {
            if (!rom_bytes(g, tables[cat] + (uint32_t) (i * stride), b, (size_t) stride)) break;
            const uint32_t name = u32(b + c->missionNameOff);
            if (!in_rom(name)) break;
            struct pd_mission_record* r = &rom.records[rom.count];
            memset(r, 0, sizeof *r);
            r->index = rom.count++;
            r->name = name;
            r->variable = -1;
            r->kind = PD_MISSION_KIND_TEXT;
            r->data = u32(b + c->missionTextOff);
            r->unlockFlag = u16(b + c->missionUnlockOff);
            r->doneFlag = u16(b + c->missionDoneOff);
            r->category = cat;
            r->itemFirst = rom.itemCount;
        }
    }
}

static void load_rom(const struct pd_game* g) {
    const unsigned id = pd_rom_id(g);
    if (rom.romId == id && id) return;
    rom.romId = id;
    rom.count = rom.itemCount = rom.stageCount = 0;
    if (!pd_missions_supported(g)) return;
    const struct pd_config* c = g->cfg;
    if (c->missionLayout == PD_MISSION_LAYOUT_QUEST_MENU) read_quest_menu(g, c);
    else if (c->missionLayout == PD_MISSION_LAYOUT_FLAG_QUESTS) read_flag_quests(g, c);
    else read_unbound(g, c);
}

int pd_mission_records(const struct pd_game* g, const struct pd_mission_record** out) {
    load_rom(g);
    *out = rom.records;
    return pd_missions_supported(g) ? rom.count : 0;
}

int pd_mission_items(const struct pd_game* g, int index, const struct pd_mission_item** out) {
    load_rom(g);
    *out = NULL;
    for (int i = 0; i < rom.count; i++) {
        if (rom.records[i].index != index) continue;
        *out = &rom.items[rom.records[i].itemFirst];
        return rom.records[i].itemCount;
    }
    return 0;
}

// ---- The save in RAM (MissionSave) ----

static struct {
    uint8_t lowFlags[LOW_FLAG_BYTES], lowVars[LOW_VAR_COUNT * 2], flags[0x400], vars[0x800], stats[GAME_STAT_COUNT * 4];
    uint8_t caught[CAUGHT_BYTES], questBits[(PD_MISSIONS_MAX * 5 + 7) / 8], subBits[SUB_BIT_BYTES];
    int lowFlagCount, lowVarCount, flagCount, varCount, statCount, caughtCount, questCount, subCount;
    uint32_t key;
} sv;

static bool bit(const uint8_t* b, int size, int i) { return i >= 0 && i / 8 < size && (b[i / 8] >> (i % 8) & 1); }

static bool save_flag(const struct pd_config* c, int n) {
    const int i = n - c->missionFlagsFirst;
    if (i >= 0 && i < c->missionFlagsCount) return bit(sv.flags, sv.flagCount, i);
    return n >= 1 && n < sv.lowFlagCount * 8 && bit(sv.lowFlags, sv.lowFlagCount, n);
}

static int save_var(const struct pd_config* c, int id) {
    const int i = id - c->missionVarsFirst;
    if (i >= 0 && i < c->missionVarsCount) return i * 2 + 2 <= sv.varCount ? u16(sv.vars + i * 2) : 0;
    const int j = id - 0x4000;
    return j >= 0 && j < sv.lowVarCount / 2 ? u16(sv.lowVars + j * 2) : 0;
}

static int64_t save_stat(int id) {
    return id >= 0 && id * 4 + 4 <= sv.statCount ? (int64_t) (u32(sv.stats + id * 4) ^ sv.key) : 0;
}

static bool grab(pd_read_fn read, void* ctx, uint32_t addr, uint8_t* out, int size, int max, int* got) {
    if (size > max) size = max;
    *got = 0;
    if (size <= 0) return true;
    if (!read(ctx, addr, out, (size_t) size)) return false;
    *got = size;
    return true;
}

static bool read_ptr(const struct pd_config* c, pd_read_fn read, void* ctx, uint32_t at, uint32_t* out) {
    uint8_t b[4];
    if (c->staticSaveBlocks) *out = at;
    else if (!read(ctx, at, b, 4)) return false;
    else *out = u32(b);
    return in_ram(*out);
}

static void decode_name(const uint8_t* b, char* out, size_t len);

static bool read_save(const struct pd_game* g, pd_read_fn read, void* ctx, struct pd_mission_log* log) {
    const struct pd_config* c = g->cfg;
    uint32_t sb1, sb2;
    if (!read_ptr(c, read, ctx, c->saveBlock1Ptr, &sb1) || !read_ptr(c, read, ctx, c->saveBlock2Ptr, &sb2)) return false;
    memset(&sv, 0, sizeof sv);
    uint8_t name[NAME_BYTES], b4[4];
    if (c->encryptionKeyOff >= 0) {
        if (!read(ctx, sb2 + (uint32_t) c->encryptionKeyOff, b4, 4)) return false;
        sv.key = u32(b4);
    }
    if (read(ctx, sb2, name, NAME_BYTES)) decode_name(name, log->player, sizeof log->player);
    bool ok = true;
    if (c->missionLayout == PD_MISSION_LAYOUT_QUEST_MENU) {
        ok = grab(read, ctx, sb2 + c->missionQuestBitsOff, sv.questBits, (c->missionMax * 5 + 7) / 8, (int) sizeof sv.questBits, &sv.questCount) &&
             grab(read, ctx, sb2 + c->missionSubBitsOff, sv.subBits, SUB_BIT_BYTES, SUB_BIT_BYTES, &sv.subCount);
        return ok;
    }
    ok = grab(read, ctx, sb1 + c->missionLowFlagsOff, sv.lowFlags, LOW_FLAG_BYTES, LOW_FLAG_BYTES, &sv.lowFlagCount) &&
         grab(read, ctx, c->missionFlagsAddr, sv.flags, (c->missionFlagsCount + 7) / 8, (int) sizeof sv.flags, &sv.flagCount);
    if (!ok || c->missionLayout == PD_MISSION_LAYOUT_FLAG_QUESTS) return ok;
    ok = grab(read, ctx, sb1 + c->missionLowVarsOff, sv.lowVars, LOW_VAR_COUNT * 2, (int) sizeof sv.lowVars, &sv.lowVarCount) &&
         grab(read, ctx, c->missionVarsAddr, sv.vars, c->missionVarsCount * 2, (int) sizeof sv.vars, &sv.varCount) &&
         grab(read, ctx, sb1 + c->missionGameStatsOff, sv.stats, GAME_STAT_COUNT * 4, GAME_STAT_COUNT * 4, &sv.statCount) &&
         grab(read, ctx, sb1 + c->missionCaughtOff, sv.caught, CAUGHT_BYTES, CAUGHT_BYTES, &sv.caughtCount);
    if (ok && read(ctx, sb1 + c->missionRivalNameOff, name, NAME_BYTES)) decode_name(name, log->rival, sizeof log->rival);
    return ok;
}

// ---- The log ----

static bool state_at(const struct pd_mission_record* r, int value, enum pd_mission_state* out) {
    if (value < r->activeAt) return false;
    if (value >= r->doneAt) *out = PD_MISSION_DONE;
    else if (r->rewardAt != 0 && value >= r->rewardAt) *out = PD_MISSION_REWARD;
    else *out = PD_MISSION_ACTIVE;
    return true;
}

static void mission_of(const struct pd_game* g, const struct pd_mission_record* r, int value, enum pd_mission_state st,
                       struct pd_mission* m) {
    const struct pd_config* c = g->cfg;
    memset(m, 0, sizeof *m);
    m->index = r->index;
    m->state = st;
    m->value = value;
    m->number = m->remaining = -1;
    uint8_t b[12];
    switch (r->kind) {
    case PD_MISSION_KIND_STAGES:
        if (r->stageCount) m->text = rom.stages[r->stageFirst + (value < r->stageCount ? value : r->stageCount - 1)];
        break;
    case PD_MISSION_KIND_STAT:
        if (rom_bytes(g, r->data, b, 12)) {
            const int64_t goal = u32(b + 4), left = goal - save_stat((int) u32(b));
            m->text = u32(b + 8);
            m->number = goal;
            m->remaining = left > 0 ? left : 0;
        }
        break;
    case PD_MISSION_KIND_COUNT:
        if (rom_bytes(g, r->data, b, 12)) {
            const int64_t left = (int64_t) u32(b + 4) - save_var(c, u16(b));
            m->text = u32(b + 8);
            m->number = left > 0 ? left : 0;
        }
        break;
    case PD_MISSION_KIND_CHECKLIST: {
        int left = 0;
        for (int i = 0; i < r->itemCount; i++) {
            const struct pd_mission_item* it = &rom.items[r->itemFirst + i];
            const bool done = it->keyIsSpecies ? bit(sv.caught, sv.caughtCount, pd_dex_national(g, it->key) - 1) : save_flag(c, it->key);
            if (done) m->itemsDone |= 1ull << i;
            else left++;
        }
        m->itemCount = r->itemCount;
        m->remaining = left;
        if (rom_bytes(g, r->data, b, 4)) m->text = u32(b);
        break;
    }
    case PD_MISSION_KIND_STORY: break;
    default: m->text = r->data; break;
    }
}

static int32_t hook_var(void* ctx, const int32_t a[4]) { return save_var(((const struct pd_game*) ctx)->cfg, a[0] & 0xFFFF); }
static int32_t hook_flag(void* ctx, const int32_t a[4]) { return save_flag(((const struct pd_game*) ctx)->cfg, a[0] & 0xFFFF); }

// The start menu's story line: the game's own GetStory(u8 *mapsec, u16 *person, const u8 **text), its flags and vars from
// the save.
static void story_line(const struct pd_game* g, pd_read_fn read, void* ctx, struct pd_mission_log* log) {
    const struct pd_config* c = g->cfg;
    if (!c->missionStoryFn) return;
    const struct pd_thumb_hook hooks[2] = { { c->missionVarGet, hook_var }, { c->missionFlagGet, hook_flag } };
    const int32_t args[3] = { (int32_t) PD_THUMB_SCRATCH, (int32_t) (PD_THUMB_SCRATCH + 4), (int32_t) (PD_THUMB_SCRATCH + 8) };
    int32_t r0;
    uint32_t text, mapsec;
    if (!pd_thumb_call(g, read, ctx, hooks, 2, (void*) g, c->missionStoryFn, args, 3, &r0)) return;
    if (!pd_thumb_read(PD_THUMB_SCRATCH + 8, 4, &text) || !in_rom(text)) return;
    log->hasLine = true;
    log->lineText = text;
    log->lineMapsec = pd_thumb_read(PD_THUMB_SCRATCH, 1, &mapsec) ? (int) mapsec : -1;
}

void pd_missions_read(struct pd_mission_log* log, const struct pd_game* g, pd_read_fn read, void* ctx) {
    memset(log, 0, sizeof *log);
    log->lineMapsec = -1;
    if (!pd_missions_supported(g)) return;
    load_rom(g);
    if (!rom.count || !read_save(g, read, ctx, log)) return;
    const struct pd_config* c = g->cfg;
    for (int i = 0; i < rom.count && log->count < PD_MISSIONS_MAX; i++) {
        const struct pd_mission_record* r = &rom.records[i];
        enum pd_mission_state st;
        struct pd_mission* m = &log->missions[log->count];
        if (c->missionLayout == PD_MISSION_LAYOUT_FLAG_QUESTS) {
            // The game's QUESTS: open ones on its first page, done ones on SELECT's.
            if (save_flag(c, r->doneFlag)) st = PD_MISSION_DONE;
            else if (save_flag(c, r->unlockFlag)) st = PD_MISSION_ACTIVE;
            else continue;
            memset(m, 0, sizeof *m);
            *m = (struct pd_mission){ .index = r->index, .state = st, .text = r->data, .number = -1, .remaining = -1, .category = r->category };
        } else if (c->missionLayout == PD_MISSION_LAYOUT_QUEST_MENU) {
            const int q = r->index;
            if (!bit(sv.questBits, sv.questCount, q * 5)) continue; // the game's ALL: every unlocked quest
            st = bit(sv.questBits, sv.questCount, q * 5 + 3) ? PD_MISSION_DONE
                 : bit(sv.questBits, sv.questCount, q * 5 + 2) ? PD_MISSION_REWARD
                 : bit(sv.questBits, sv.questCount, q * 5 + 1) ? PD_MISSION_ACTIVE
                                                              : PD_MISSION_INACTIVE;
            *m = (struct pd_mission){ .index = q, .state = st, .number = -1, .remaining = -1, .itemCount = r->itemCount };
            for (int k = 0; k < r->itemCount; k++)
                if (bit(sv.subBits, sv.subCount, rom.items[r->itemFirst + k].key)) m->itemsDone |= 1ull << k;
            m->text = st == PD_MISSION_DONE && in_rom(r->doneText) ? r->doneText : r->data;
        } else {
            const int value = save_var(c, r->variable);
            if (!state_at(r, value, &st)) continue;
            if (r->kind == PD_MISSION_KIND_STORY) {
                mission_of(g, r, value, st, &log->story);
                log->hasStory = true;
                continue;
            }
            mission_of(g, r, value, st, m);
        }
        log->doneCount += m->state == PD_MISSION_DONE;
        log->count++;
    }
    if (log->hasStory) story_line(g, read, ctx, log);
    log->valid = true;
}

// ---- Text (RomMissionText, Gen3Text.decode) ----

#define UNKNOWN_MARK '\x01'

// Gen3Text's Western table: the letters, digits and signs the games' texts use; NULL = none (UNKNOWN).
static const char* western(uint8_t c, char lang) {
    static const char* const LETTERS = "ÀÁÂÇÈÉÊËÌ ÎÏÒÓÔŒÙÚÛÑßàá çèéêëì îïòóôœùúûñ";
    static char one[2];
    if (c >= 0xBB && c <= 0xD4) { one[0] = (char) ('A' + c - 0xBB); one[1] = 0; return one; }
    if (c >= 0xD5 && c <= 0xEE) { one[0] = (char) ('a' + c - 0xD5); one[1] = 0; return one; }
    if (c >= 0xA1 && c <= 0xAA) { one[0] = (char) ('0' + c - 0xA1); one[1] = 0; return one; }
    if (c >= 0x01 && c <= 0x2A - 0x1 && c != 0x1B) {
        // charmap.txt's Western letters from 0x01, UTF-8: walk to the (c - 1)th character.
        const char* p = LETTERS;
        static char buf[4];
        for (int i = 0; *p; i++) {
            int l = ((unsigned char) *p < 0x80) ? 1 : ((unsigned char) *p < 0xE0) ? 2 : 3;
            if (i == c - 1) {
                if (*p == ' ') return NULL;
                memcpy(buf, p, (size_t) l);
                buf[l] = 0;
                return buf;
            }
            p += l;
        }
        return NULL;
    }
    switch (c) {
    case 0x00: return " ";
    case 0x1B: return "é";
    case 0x2A: return lang == 'E' ? "°" : "º";
    case 0x2B: return "ª";
    case 0x2C: return "er";
    case 0x2D: return "&";
    case 0x2E: return "+";
    case 0x34: return "Lv";
    case 0x35: return "=";
    case 0x36: return ";";
    case 0x51: return "¿";
    case 0x52: return "¡";
    case 0x53: return "PK";
    case 0x54: return "MN";
    case 0x55: return "PO";
    case 0x56: return "Ké";
    case 0x57: return "BL";
    case 0x58: return "OC";
    case 0x59: return "K";
    case 0x5A: return "Í";
    case 0x5B: return "%";
    case 0x5C: return "(";
    case 0x5D: return ")";
    case 0x68: return "â";
    case 0x6F: return "í";
    case 0x77: return "";
    case 0x79: return "↑";
    case 0x7A: return "↓";
    case 0x7B: return "←";
    case 0x7C: return "→";
    case 0x84: return "e";
    case 0x85: return "<";
    case 0x86: return ">";
    case 0xA0: return "re";
    case 0xAB: return "!";
    case 0xAC: return "?";
    case 0xAD: return ".";
    case 0xAE: return "-";
    case 0xAF: return "·";
    case 0xB0: return "...";
    case 0xB1: case 0xB2: return "\"";
    case 0xB3: case 0xB4: return "'";
    case 0xB5: return "♂";
    case 0xB6: return "♀";
    case 0xB7: return "¥";
    case 0xB8: return ",";
    case 0xB9: return "×";
    case 0xBA: return "/";
    case 0xF0: return ":";
    case 0xF1: return "Ä";
    case 0xF2: return "Ö";
    case 0xF3: return "Ü";
    case 0xF4: return "ä";
    case 0xF5: return "ö";
    case 0xF6: return "ü";
    default: return NULL;
    }
}

static const uint8_t FC_ARGS[] = { 0, 1, 1, 1, 3, 1, 1, 0, 1, 0, 0, 2, 1, 1, 1, 0, 2, 1, 1, 1, 1, 0, 0, 0, 0 };

static void put(char* out, size_t len, size_t* n, const char* s) {
    size_t l = strlen(s);
    if (*n + l + 1 > len) l = len - 1 - *n;
    memcpy(out + *n, s, l);
    *n += l;
    out[*n] = 0;
}

// Gen3Text.decode: line breaks as spaces, control codes dropped, {FD} placeholders from buffers (NULL = dropped); an
// unknown byte leaves UNKNOWN_MARK. Not trimmed.
static void decode(const uint8_t* b, size_t max, char lang, const char* const buffers[8], char* out, size_t len) {
    size_t n = 0;
    out[0] = 0;
    for (size_t i = 0; i < max; i++) {
        const uint8_t c = b[i];
        if (c == 0xFF) break;
        if (c == 0xFC && i + 1 < max) {
            i += 1 + (b[i + 1] < sizeof FC_ARGS ? FC_ARGS[b[i + 1]] : 0);
            continue;
        }
        if (c == 0xFD) {
            if (i + 1 < max && b[i + 1] < 8 && buffers && buffers[b[i + 1]]) put(out, len, &n, buffers[b[i + 1]]);
            i++;
            continue;
        }
        if (c == 0xFE || c == 0xFA || c == 0xFB) {
            put(out, len, &n, " ");
            continue;
        }
        const char* s = western(c, lang);
        if (s) put(out, len, &n, s);
        else put(out, len, &n, (const char[]){ UNKNOWN_MARK, 0 });
    }
}

static void decode_name(const uint8_t* b, char* out, size_t len) {
    decode(b, NAME_BYTES, 'E', NULL, out, len);
    // RomItemText.clean's rule for a name: drop the unknowns, trim.
    char* w = out;
    for (const char* r = out; *r; r++)
        if (*r != UNKNOWN_MARK) *w++ = *r;
    *w = 0;
    while (w > out && w[-1] == ' ') *--w = 0;
    size_t lead = strspn(out, " ");
    if (lead) memmove(out, out + lead, strlen(out + lead) + 1);
}

static void text_with(const struct pd_game* g, uint32_t ptr, const char* const buffers[8], char* out, size_t len) {
    out[0] = 0;
    if (!in_rom(ptr) || len < 2) return;
    uint8_t raw[MAX_TEXT];
    size_t got = MAX_TEXT;
    while (got > 0 && !pd_rom_read(g, ptr, raw, got)) got = got > 64 ? 64 : 0;
    if (!got) return;
    char tmp[1024];
    decode(raw, got, g->language ? g->language : 'E', buffers, tmp, sizeof tmp);
    // Code, not text: an unknown byte among the first 24 characters, or fewer than two letters.
    int letters = 0, chars = 0;
    for (const unsigned char* p = (const unsigned char*) tmp; *p; p++) {
        if ((*p & 0xC0) == 0x80) continue;
        if (chars++ < 24 && *p == UNKNOWN_MARK) return;
        if ((*p >= 'A' && *p <= 'Z') || (*p >= 'a' && *p <= 'z') || *p >= 0xC0) letters++;
    }
    if (letters < 2) return;
    // RomItemText.clean: the unknowns dropped, runs of spaces made one, trimmed.
    size_t n = 0;
    bool space = true;
    for (const char* p = tmp; *p && n + 1 < len; p++) {
        if (*p == UNKNOWN_MARK) continue;
        if (*p == ' ') {
            if (space) continue;
            space = true;
        } else {
            space = false;
        }
        out[n++] = *p;
    }
    while (n && out[n - 1] == ' ') n--;
    out[n] = 0;
}

void pd_mission_text(const struct pd_game* g, uint32_t ptr, const struct pd_mission_log* log, const char* extra, char* out,
                     size_t len) {
    const char* buffers[8] = { 0 };
    if (log) {
        buffers[1] = log->player[0] ? log->player : NULL;
        buffers[6] = log->rival[0] ? log->rival : NULL;
    }
    buffers[2] = buffers[3] = extra;
    text_with(g, ptr, buffers, out, len);
}

void pd_mission_description(const struct pd_game* g, const struct pd_mission_log* log, const struct pd_mission* m, char* out,
                            size_t len) {
    char number[24];
    snprintf(number, sizeof number, "%lld", (long long) m->number);
    const char* buffers[8] = { 0 };
    buffers[1] = log->player[0] ? log->player : NULL;
    buffers[6] = log->rival[0] ? log->rival : NULL;
    if (m->number >= 0) buffers[2] = number;
    text_with(g, m->text, buffers, out, len);
}

void pd_mission_remaining(const struct pd_game* g, const struct pd_mission* m, char* out, size_t len) {
    out[0] = 0;
    if (m->remaining < 0) return;
    char label[96];
    text_with(g, g->cfg->missionRemainingText, NULL, label, sizeof label);
    if (label[0]) snprintf(out, len, "%s %lld", label, (long long) m->remaining);
}

void pd_mission_reward(const struct pd_game* g, const struct pd_mission_log* log, const char* place, char* out, size_t len) {
    pd_mission_text(g, g->cfg->missionRewardText, log, place, out, len);
}

void pd_mission_place(const struct pd_game* g, const struct pd_mission_record* r, char* out, size_t len) {
    out[0] = 0;
    if (r->place) text_with(g, r->place, NULL, out, len);
    if (out[0] || r->place || r->mapsec <= 0) return;
    const char* name = pd_mapsec_name(g, r->mapsec);
    if (name && *name && strcmp(name, "Indoors") && strncmp(name, "Unknown area", 12)) snprintf(out, len, "%s", name);
}

void pd_mission_item_name(const struct pd_game* g, const struct pd_mission_item* it, char* out, size_t len) {
    out[0] = 0;
    if (it->name) text_with(g, it->name, NULL, out, len);
    else if (it->iconIsSpecies || it->keyIsSpecies) {
        char buf[32];
        snprintf(out, len, "%s", pd_species_name(g, it->iconIsSpecies ? it->icon : it->key, buf, sizeof buf));
    }
}

// ---- ThumbEval ----

#define SP 13
#define LR 14
#define PC 15
#define STACK_TOP (PD_THUMB_SCRATCH + 0x10000u)
#define RETURN_ADDR (PD_THUMB_SCRATCH + 0xFFFF0u)
#define SCRATCH_SIZE (0x10000u + 0x100u)
#define MAX_STEPS 50000
#define OVERLAY_MAX 1024

static struct {
    const struct pd_game* g;
    pd_read_fn read;
    void* ctx;
    uint32_t r[16];
    bool n, z, c, v, bad;
    uint8_t scratch[SCRATCH_SIZE];
    struct { uint32_t addr; uint8_t b; } overlay[OVERLAY_MAX];
    int overlayCount;
} th;

static uint8_t t8(uint32_t a) {
    if (a >= PD_THUMB_SCRATCH && a < PD_THUMB_SCRATCH + SCRATCH_SIZE) return th.scratch[a - PD_THUMB_SCRATCH];
    for (int i = th.overlayCount - 1; i >= 0; i--)
        if (th.overlay[i].addr == a) return th.overlay[i].b;
    uint8_t b = 0;
    if (a >= 0x08000000u && a < 0x0A000000u) {
        const uint8_t* p = th.g ? pd_rom_at(th.g, a, 1) : NULL;
        if (p) return *p;
    } else if ((a >= 0x02000000u && a < 0x02040000u) || (a >= 0x03000000u && a < 0x03008000u)) {
        if (th.read && th.read(th.ctx, a, &b, 1)) return b;
    }
    th.bad = true;
    return 0;
}
static uint32_t t16(uint32_t a) { return t8(a) | (uint32_t) t8(a + 1) << 8; }
static uint32_t t32(uint32_t a) { return t16(a) | t16(a + 2) << 16; }
static void w8(uint32_t a, uint32_t x) {
    if (a >= PD_THUMB_SCRATCH && a < PD_THUMB_SCRATCH + SCRATCH_SIZE) {
        th.scratch[a - PD_THUMB_SCRATCH] = (uint8_t) x;
        return;
    }
    for (int i = 0; i < th.overlayCount; i++)
        if (th.overlay[i].addr == a) {
            th.overlay[i].b = (uint8_t) x;
            return;
        }
    if (th.overlayCount >= OVERLAY_MAX) {
        th.bad = true;
        return;
    }
    th.overlay[th.overlayCount].addr = a;
    th.overlay[th.overlayCount++].b = (uint8_t) x;
}
static void w16(uint32_t a, uint32_t x) { w8(a, x); w8(a + 1, x >> 8); }
static void w32(uint32_t a, uint32_t x) { w16(a, x); w16(a + 2, x >> 16); }

static void nz(uint32_t x) { th.n = (int32_t) x < 0; th.z = x == 0; }
static uint32_t add(uint32_t a, uint32_t b, uint32_t carry) {
    const uint64_t res = (uint64_t) a + b + carry;
    const uint32_t x = (uint32_t) res;
    th.c = res > 0xFFFFFFFFull;
    th.v = (int32_t) ((a ^ x) & (b ^ x)) < 0;
    nz(x);
    return x;
}
static uint32_t sub(uint32_t a, uint32_t b, uint32_t carry) { return add(a, ~b, carry); }
static uint32_t asr(uint32_t a, unsigned s) {
    if (s >= 32) return (int32_t) a < 0 ? 0xFFFFFFFFu : 0;
    return (int32_t) a < 0 ? ~(~a >> s) : a >> s;
}

static bool cond(int cc) {
    switch (cc) {
    case 0: return th.z;
    case 1: return !th.z;
    case 2: return th.c;
    case 3: return !th.c;
    case 4: return th.n;
    case 5: return !th.n;
    case 6: return th.v;
    case 7: return !th.v;
    case 8: return th.c && !th.z;
    case 9: return !th.c || th.z;
    case 10: return th.n == th.v;
    case 11: return th.n != th.v;
    case 12: return !th.z && th.n == th.v;
    case 13: return th.z || th.n != th.v;
    default: return true;
    }
}

static bool exec(void) {
    uint32_t* r = th.r;
    const uint32_t pc = r[PC];
    const uint32_t op = t16(pc);
    if (th.bad) return false;
    r[PC] = pc + 2;
    const uint32_t pcv = pc + 4;
    if (op >> 11 == 0x03) { // add / sub, register or 3-bit immediate
        const int rd = op & 7, rs = op >> 3 & 7, x = op >> 6 & 7;
        const uint32_t b = op & 0x400 ? (uint32_t) x : r[x];
        r[rd] = op & 0x200 ? sub(r[rs], b, 1) : add(r[rs], b, 0);
    } else if (op >> 13 == 0) { // lsl / lsr / asr #imm
        const int rd = op & 7, rs = op >> 3 & 7;
        const unsigned sh = op >> 6 & 31;
        const uint32_t a = r[rs];
        uint32_t res;
        switch (op >> 11 & 3) {
        case 0:
            if (sh) th.c = a >> (32 - sh) & 1;
            res = a << sh;
            break;
        case 1: {
            const unsigned s = sh ? sh : 32;
            th.c = a >> (s - 1) & 1;
            res = s == 32 ? 0 : a >> s;
            break;
        }
        default: {
            const unsigned s = sh ? sh : 32;
            th.c = asr(a, s - 1) & 1;
            res = asr(a, s);
            break;
        }
        }
        r[rd] = res;
        nz(res);
    } else if (op >> 13 == 1) { // mov / cmp / add / sub #imm8
        const int rd = op >> 8 & 7;
        const uint32_t imm = op & 0xFF;
        switch (op >> 11 & 3) {
        case 0: r[rd] = imm; nz(imm); break;
        case 1: sub(r[rd], imm, 1); break;
        case 2: r[rd] = add(r[rd], imm, 0); break;
        default: r[rd] = sub(r[rd], imm, 1); break;
        }
    } else if (op >> 10 == 0x10) { // ALU
        const int rd = op & 7, rs = op >> 3 & 7;
        const uint32_t a = r[rd], b = r[rs];
        const unsigned s = b & 0xFF;
        switch (op >> 6 & 15) {
        case 0: r[rd] = a & b; nz(r[rd]); break;
        case 1: r[rd] = a ^ b; nz(r[rd]); break;
        case 2:
            r[rd] = s >= 32 ? 0 : a << s;
            if (s >= 1 && s <= 32) th.c = ((uint64_t) a << s >> 32) & 1;
            nz(r[rd]);
            break;
        case 3:
            r[rd] = s >= 32 ? 0 : a >> s;
            if (s >= 1 && s <= 32) th.c = a >> (s - 1) & 1;
            nz(r[rd]);
            break;
        case 4:
            r[rd] = asr(a, s);
            if (s > 0) th.c = asr(a, (s < 32 ? s : 32) - 1) & 1;
            nz(r[rd]);
            break;
        case 5: r[rd] = add(a, b, th.c); break;
        case 6: r[rd] = sub(a, b, th.c); break;
        case 7: {
            const unsigned q = b & 31;
            r[rd] = q ? a >> q | a << (32 - q) : a;
            nz(r[rd]);
            break;
        }
        case 8: nz(a & b); break;
        case 9: r[rd] = sub(0, b, 1); break;
        case 10: sub(a, b, 1); break;
        case 11: add(a, b, 0); break;
        case 12: r[rd] = a | b; nz(r[rd]); break;
        case 13: r[rd] = a * b; nz(r[rd]); break;
        case 14: r[rd] = a & ~b; nz(r[rd]); break;
        default: r[rd] = ~b; nz(r[rd]); break;
        }
    } else if (op >> 10 == 0x11) { // hi register add / cmp / mov, bx
        const int rd = (op & 7) | (op >> 4 & 8), rs = op >> 3 & 15;
        const uint32_t b = rs == PC ? pcv : r[rs];
        switch (op >> 8 & 3) {
        case 0: r[rd] = (rd == PC ? pcv : r[rd]) + b; if (rd == PC) r[PC] &= ~1u; break;
        case 1: sub(rd == PC ? pcv : r[rd], b, 1); break;
        case 2: r[rd] = b; if (rd == PC) r[PC] &= ~1u; break;
        default:
            if (!(b & 1)) return false; // to ARM code
            r[PC] = b & ~1u;
            break;
        }
    } else if (op >> 11 == 0x09) {
        r[op >> 8 & 7] = t32(((pc + 4) & ~3u) + (op & 0xFF) * 4);
    } else if (op >> 12 == 0x5) { // load / store, register offset
        const int rd = op & 7;
        const uint32_t a = r[op >> 3 & 7] + r[op >> 6 & 7];
        switch (op >> 9 & 7) {
        case 0: w32(a, r[rd]); break;
        case 1: w16(a, r[rd]); break;
        case 2: w8(a, r[rd]); break;
        case 3: r[rd] = (uint32_t) (int32_t) (int8_t) t8(a); break;
        case 4: r[rd] = t32(a); break;
        case 5: r[rd] = t16(a); break;
        case 6: r[rd] = t8(a); break;
        default: r[rd] = (uint32_t) (int32_t) (int16_t) t16(a); break;
        }
    } else if (op >> 13 == 0x3) { // ldr / str (b) #imm
        const int rd = op & 7;
        const uint32_t off = op >> 6 & 31;
        const bool byte = op & 0x1000, load = op & 0x800;
        const uint32_t a = r[op >> 3 & 7] + (byte ? off : off * 4);
        if (load) r[rd] = byte ? t8(a) : t32(a);
        else if (byte) w8(a, r[rd]);
        else w32(a, r[rd]);
    } else if (op >> 12 == 0x8) { // ldrh / strh #imm
        const int rd = op & 7;
        const uint32_t a = r[op >> 3 & 7] + (op >> 6 & 31) * 2;
        if (op & 0x800) r[rd] = t16(a);
        else w16(a, r[rd]);
    } else if (op >> 12 == 0x9) { // sp-relative
        const int rd = op >> 8 & 7;
        const uint32_t a = r[SP] + (op & 0xFF) * 4;
        if (op & 0x800) r[rd] = t32(a);
        else w32(a, r[rd]);
    } else if (op >> 12 == 0xA) { // add rd, pc / sp, #imm
        const int rd = op >> 8 & 7;
        const uint32_t imm = (op & 0xFF) * 4;
        r[rd] = op & 0x800 ? r[SP] + imm : ((pc + 4) & ~3u) + imm;
    } else if (op >> 8 == 0xB0) {
        const uint32_t imm = (op & 0x7F) * 4;
        r[SP] += op & 0x80 ? -imm : imm;
    } else if (op >> 9 == 0x5A) { // push
        const uint32_t list = op & 0xFF;
        const bool lr = op & 0x100;
        uint32_t sp = r[SP] - 4 * (uint32_t) (__builtin_popcount(list) + lr);
        r[SP] = sp;
        for (int i = 0; i < 8; i++)
            if (list >> i & 1) {
                w32(sp, r[i]);
                sp += 4;
            }
        if (lr) w32(sp, r[LR]);
    } else if (op >> 9 == 0x5E) { // pop
        const uint32_t list = op & 0xFF;
        uint32_t sp = r[SP];
        for (int i = 0; i < 8; i++)
            if (list >> i & 1) {
                r[i] = t32(sp);
                sp += 4;
            }
        if (op & 0x100) {
            const uint32_t t = t32(sp);
            sp += 4;
            if (!(t & 1)) return false;
            r[PC] = t & ~1u;
        }
        r[SP] = sp;
    } else if (op >> 12 == 0xC) { // ldmia / stmia
        const int rb = op >> 8 & 7;
        const uint32_t list = op & 0xFF;
        uint32_t a = r[rb];
        for (int i = 0; i < 8; i++)
            if (list >> i & 1) {
                if (op & 0x800) r[i] = t32(a);
                else w32(a, r[i]);
                a += 4;
            }
        if (!(op & 0x800) || !(list >> rb & 1)) r[rb] = a;
    } else if (op >> 12 == 0xD) { // conditional branch (0xF = swi)
        const int cc = op >> 8 & 15;
        if (cc >= 14) return false;
        if (cond(cc)) r[PC] = pcv + (uint32_t) ((int32_t) (int8_t) (op & 0xFF) * 2);
    } else if (op >> 11 == 0x1C) {
        r[PC] = pcv + (uint32_t) (((int32_t) (op << 21)) >> 20);
    } else if (op >> 11 == 0x1E) { // bl, first half
        const uint32_t lo = t16(pc + 2);
        if (lo >> 11 != 0x1F) return false;
        const uint32_t off = (uint32_t) (((int32_t) ((op & 0x7FF) << 21)) >> 9) | (lo & 0x7FF) << 1;
        r[LR] = (pc + 4) | 1;
        r[PC] = pcv + off;
    } else {
        return false;
    }
    return !th.bad;
}

bool pd_thumb_call(const struct pd_game* g, pd_read_fn read, void* ctx, const struct pd_thumb_hook* hooks, int hookCount,
                   void* hookCtx, uint32_t fn, const int32_t* args, int argc, int32_t* result) {
    th.g = g;
    th.read = read;
    th.ctx = ctx;
    th.bad = false;
    th.overlayCount = 0;
    th.n = th.z = th.c = th.v = false;
    memset(th.scratch, 0, sizeof th.scratch);
    memset(th.r, 0, sizeof th.r);
    for (int i = 0; i < argc && i < 4; i++) th.r[i] = (uint32_t) args[i];
    th.r[SP] = STACK_TOP;
    th.r[LR] = RETURN_ADDR | 1;
    th.r[PC] = fn & ~1u;
    for (int step = 0; step < MAX_STEPS; step++) {
        const uint32_t pc = th.r[PC];
        if (pc == RETURN_ADDR) {
            if (result) *result = (int32_t) th.r[0];
            return true;
        }
        bool hooked = false;
        for (int h = 0; h < hookCount; h++) {
            if ((hooks[h].addr & ~1u) != pc || !hooks[h].addr) continue;
            const int32_t a[4] = { (int32_t) th.r[0], (int32_t) th.r[1], (int32_t) th.r[2], (int32_t) th.r[3] };
            th.r[0] = (uint32_t) hooks[h].fn(hookCtx, a);
            th.r[PC] = th.r[LR] & ~1u;
            hooked = true;
            break;
        }
        if (!hooked && !exec()) return false;
    }
    return false;
}

bool pd_thumb_read(uint32_t addr, int size, uint32_t* out) {
    th.bad = false;
    *out = size == 1 ? t8(addr) : size == 2 ? t16(addr) : t32(addr);
    return !th.bad;
}
