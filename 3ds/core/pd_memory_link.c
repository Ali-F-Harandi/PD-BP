#include "pd_memory_link.h"

#include <string.h>

#define MAGIC 0xA10F49AEu
#define BODY 0x0C
#define BODY_LEN 0x214
// The Key System's 0x38 bytes come first in the body (they only come along here, never changed), the link after them.
#define KEYS_LEN 0x38
#define LINK (BODY + KEYS_LEN)
#define FLAGS (LINK + 0x48)
#define WORKS (LINK + 0x4A)
#define PROPS (LINK + 0x50)
#define TEAM (LINK + 0x74)
#define ALL_PROPS 100
#define MUSICAL 0x1F700 // the Musical's block, in the same place in both pairs of games
#define MAIN_KEYS 0x25828 // the Key System in Black 2 / White 2's main data
#define TRAINER 0x19400
#define EVENTS 0x20100
#define FAME 0x23B00

// The flag each memory waits for; -1: the props linked.
static const int8_t MEMORIES[PD_LINK_MEMORIES] = { 8, 13, 0, 15, 12, 0, -1, 0 };

static int u16(const uint8_t* b, int o) { return b[o] | b[o + 1] << 8; }
static uint32_t u32(const uint8_t* b, int o) { return (uint32_t) u16(b, o) | (uint32_t) u16(b, o + 2) << 16; }
static void put16(uint8_t* b, int o, int v) { b[o] = (uint8_t) v, b[o + 1] = (uint8_t) (v >> 8); }
static void put32(uint8_t* b, int o, uint32_t v) { put16(b, o, (int) (v & 0xFFFF)), put16(b, o + 2, (int) (v >> 16)); }

static void trainer_name(struct pd_link_trainer* t) { pd_ds_text(t->record + 4, 8, true, t->name, sizeof t->name); }

static void look(struct pd_memory_link* m) {
    for (int k = 0; k < PD_LINK_KINDS; k++) {
        const uint8_t* r = m->block + LINK + k * PD_LINK_RECORD;
        m->linked[k] = r[0x16] == 1;
        memcpy(m->trainer[k].record, r, PD_LINK_RECORD);
        trainer_name(&m->trainer[k]);
    }
    for (int i = 0; i < PD_LINK_MEMORIES; i++)
        m->open[i] = MEMORIES[i] < 0 ? m->linked[PD_LINK_PROPS] : u16(m->block, FLAGS) >> MEMORIES[i] & 1;
}

bool pd_memory_link_read(struct pd_memory_link* out, const struct pd_ds_save* s) {
    memset(out, 0, sizeof *out);
    if (s->l.kind != PD_DS_B2W2 || !s->general) return false;
    if (u32(s->link, 0) != MAGIC) memcpy(out->block + BODY, s->general + MAIN_KEYS, KEYS_LEN);
    else if (u16(s->link, 0x0A) != BODY_LEN || u16(s->link, 8) != pd_ds_crc(s->link + BODY, BODY_LEN)) return false;
    else memcpy(out->block, s->link, PD_DS_LINK_LEN);
    look(out);
    return true;
}

static bool flag(const uint8_t* d, int i) { return d[EVENTS + 0x27C + i / 8] >> i % 8 & 1; }

const char* pd_memory_link_source(struct pd_link_source* out, const struct pd_ds_save* from) {
    memset(out, 0, sizeof *out);
    if (from->l.kind != PD_DS_BW || !from->general) return "Memory Link reads Black and White saves";
    const uint8_t* d = from->general;
    const int blocks[5][3] = { // offset, length, index in the checksum table
        { TRAINER, 0x68, 27 }, { MUSICAL, 0x2A4, 42 }, { EVENTS, 0x3EC, 45 }, { from->l.money, 0xEC, 52 }, { FAME, 0x16C, 66 },
    };
    bool sound = d[TRAINER + 0x1F] == 20 || d[TRAINER + 0x1F] == 21; // White, Black
    for (int i = 0; i < 5; i++) {
        const int crc = pd_ds_crc(d + blocks[i][0], blocks[i][1]);
        sound = sound && crc == u16(d, blocks[i][0] + blocks[i][1] + 2) && crc == u16(d, from->l.checksums + blocks[i][2] * 2);
    }
    if (!sound) return "That save is damaged, so it can't be linked";
    uint8_t* r = out->trainer.record;
    memcpy(r, d + TRAINER + 0x14, 4);
    memcpy(r + 4, d + TRAINER + 4, 0x10);
    r[0x14] = d[TRAINER + 0x21];
    r[0x15] = d[TRAINER + 0x1F];
    r[0x16] = 1;
    trainer_name(&out->trainer);
    // The ending and two of the story's; then five Pokémon still to be met (their flag clear); then the badges.
    static const int STORY[3] = { 2400, 2401, 2427 };
    for (int i = 0; i < 3; i++) out->flags |= flag(d, STORY[i]) << i;
    for (int i = 0; i < 5; i++) out->flags |= !flag(d, 681 + i) << (3 + i);
    out->flags |= d[from->l.money + 4] << 8;
    static const int WORK[3] = { 0x30, 0x8E, 0xBC };
    for (int i = 0; i < 3; i++) out->works[i] = u16(d, EVENTS + WORK[i] * 2);
    memcpy(out->props, d + MUSICAL + 0x258, sizeof out->props);
    out->musicalA = u16(d, MUSICAL + 0x256);
    out->musical = u16(d, MUSICAL + 0x252); // 0 until the player has been in a musical
    memcpy(out->team, d + FAME, sizeof out->team);
    return NULL;
}

void pd_memory_link_plan(struct pd_link_plan* p, const struct pd_memory_link* now, const struct pd_link_source* from, const struct pd_ds_save* target) {
    memset(p, 0, sizeof *p);
    p->trainer = from->trainer;
    uint8_t* out = p->block;
    memcpy(out, now->block, PD_DS_LINK_LEN);
    const int flags = u16(out, FLAGS);
    if ((from->flags | flags) != flags) { // only ever added
        put16(out, FLAGS, from->flags | flags);
        p->kinds[PD_LINK_STORY] = true;
    }
    for (int i = 0; i < 3; i++) {
        const int v = from->works[i], old = u16(out, WORKS + i * 2);
        if (v == old || (i == 1 && !v)) continue; // the second only when it's set (the game skips an empty one)
        put16(out, WORKS + i * 2, v);
        if (!old) p->kinds[PD_LINK_STORY] = true;
    }
    // The props go to the prop case when the player gets it: no use once they have it.
    if (from->musical && !target->general[MUSICAL + 0x2A0]) {
        const uint8_t* own = target->general + MUSICAL + 0x258;
        int have = 0;
        for (int i = 0; i < 0x20 * 8; i++) have += own[i / 8] >> i % 8 & 1;
        const bool differ = memcmp(from->props, own, 0x20) || have >= ALL_PROPS;
        if (differ && !(now->linked[PD_LINK_PROPS] && !memcmp(out + PROPS, from->props, 0x20))) {
            memcpy(out + PROPS, from->props, 0x20);
            put16(out, PROPS + 0x20, from->musicalA);
            put16(out, PROPS + 0x22, from->musical);
            p->kinds[PD_LINK_PROPS] = true;
        }
    }
    if (from->flags & 1 && memcmp(from->team, out + TEAM, sizeof from->team)) {
        memcpy(out + TEAM, from->team, sizeof from->team);
        p->kinds[PD_LINK_TEAM] = true;
    }
    if (!memcmp(out, now->block, PD_DS_LINK_LEN) && !p->kinds[0] && !p->kinds[1] && !p->kinds[2]) {
        p->nothingNew = true;
        return;
    }
    for (int k = 0; k < PD_LINK_KINDS; k++) {
        if (!p->kinds[k]) continue;
        if (!p->replaces && now->linked[k] && memcmp(now->trainer[k].record, from->trainer.record, 0x16)) p->replaces = true, p->before = now->trainer[k];
        memcpy(out + LINK + k * PD_LINK_RECORD, from->trainer.record, PD_LINK_RECORD);
    }
    put32(out, 0, MAGIC);
    put32(out, 4, u32(out, 4) + 1);
    put16(out, 0x0A, BODY_LEN);
    put16(out, 8, pd_ds_crc(out + BODY, BODY_LEN));
    static struct pd_memory_link after;
    memcpy(after.block, out, PD_DS_LINK_LEN);
    look(&after);
    for (int i = 0; i < PD_LINK_MEMORIES; i++) p->opens += after.open[i] && !now->open[i];
}

void pd_memory_link_apply(struct pd_ds_save* target, const struct pd_link_plan* plan) {
    if (plan->nothingNew) return;
    memcpy(target->link, plan->block, PD_DS_LINK_LEN);
    target->dirty = true;
}
