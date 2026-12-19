// Gen 4 / Gen 5 save reader (core/pd_save_ds.c). Set PD_DS_SAVE to a real save to read it; PD_DS_GAME is its game code (IPKE).
#include "../core/pd_save_ds.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int fails;

#define CHECK(c, ...) \
    do { \
        if (!(c)) { \
            printf("FAIL line %d: ", __LINE__); \
            printf(__VA_ARGS__); \
            printf("\n"); \
            fails++; \
        } \
    } while (0)

static void put16(uint8_t* b, size_t o, uint32_t v) { b[o] = (uint8_t) v; b[o + 1] = (uint8_t) (v >> 8); }

static void unit_checks(void) {
    CHECK(pd_ds_crc16((const uint8_t*) "123456789", 9) == 0x29B1, "crc16 vector");
    CHECK(pd_ds_crc16((const uint8_t*) "", 0) == 0xFFFF, "crc16 empty");

    CHECK(!strcmp(pd_ds_block_order(0), "ABCD"), "order 0");
    CHECK(!strcmp(pd_ds_block_order(23u << 13), "DCBA"), "order 23");
    CHECK(!strcmp(pd_ds_block_order(24u << 13), "ABCD"), "order wraps at 24");
    for (uint32_t i = 0; i < 24; i++) {
        const char* o = pd_ds_block_order(i << 13);
        int seen = 0;
        for (int k = 0; k < 4; k++) seen |= 1 << (o[k] - 'A');
        CHECK(seen == 15, "order %u is a permutation", i);
    }

    CHECK(pd_ds_game_from_code("IPKE") == PD_DS_HEARTGOLD, "IPKE");
    CHECK(pd_ds_game_from_code("IPGE") == PD_DS_SOULSILVER, "IPGE");
    CHECK(pd_ds_game_from_code("CPUE") == PD_DS_PLATINUM, "CPUE");
    CHECK(pd_ds_game_from_code("IRBO") == PD_DS_BLACK, "IRBO");
    CHECK(pd_ds_game_from_code("IRAD") == PD_DS_WHITE, "IRAD");
    CHECK(pd_ds_game_from_code("IREJ") == PD_DS_BLACK2, "IREJ");
    CHECK(pd_ds_game_from_code("IRDF") == PD_DS_WHITE2, "IRDF");
    CHECK(pd_ds_game_gen5(PD_DS_WHITE2) && !pd_ds_game_gen5(PD_DS_PEARL) && !pd_ds_game_gen5(PD_DS_NONE), "gen5 helper");
    CHECK(pd_ds_game_from_code("AGBE") == PD_DS_NONE, "foreign code");
    CHECK(pd_ds_code_readable("IPKE") && pd_ds_code_readable("IRBO") && pd_ds_code_readable("CPUD"), "Western carts read");
    CHECK(!pd_ds_code_readable("IPKJ") && !pd_ds_code_readable("IPGK") && !pd_ds_code_readable("IREJ") && !pd_ds_code_readable("IRBK"),
          "Japanese / Korean carts not read");

    uint8_t src[40], enc[40], dec[40];
    for (int i = 0; i < 40; i++) src[i] = (uint8_t) (i * 7 + 1);
    pd_ds_crypt(src, 40, 0x1234, enc);
    CHECK(memcmp(src, enc, 40), "crypt changes the bytes");
    pd_ds_crypt(enc, 40, 0x1234, dec);
    CHECK(!memcmp(src, dec, 40), "crypt round trip");

    uint8_t logical[128] = { 0 }, rec[0x88] = { 0 }, stored[128];
    uint32_t pid = 0x5C1DA000u;
    put16(logical, 0, 25);
    put16(logical, 2, 17);
    put16(logical, 4, 12345);
    put16(logical, 6, 54321);
    put16(logical, 32, 85);
    put16(logical, 34, 98);
    logical[32 + 8] = 15;
    logical[32 + 9] = 30;
    logical[32 + 0x13] = 0x40;
    put16(logical, 64, 0x12C);
    put16(logical, 66, 0x12D);
    put16(logical, 68, 0xFFFF);
    uint32_t sum = 0;
    for (int i = 0; i < 64; i++) sum += (uint32_t) (logical[i * 2] | (logical[i * 2 + 1] << 8));
    sum &= 0xFFFF;
    const char* order = pd_ds_block_order(pid);
    CHECK(strcmp(order, "ABCD"), "test record uses a shuffled order");
    for (int s = 0; s < 4; s++) memcpy(stored + s * 32, logical + (order[s] - 'A') * 32, 32);
    put16(rec, 0, pid & 0xFFFF);
    put16(rec, 2, pid >> 16);
    put16(rec, 6, sum);
    pd_ds_crypt(stored, 128, sum, rec + 8);
    struct pd_ds_mon m;
    pd_ds_decode_mon(rec, &m);
    CHECK(m.checksumOk && !m.empty, "built record decodes");
    CHECK(m.species == 25 && m.heldItem == 17 && m.otId == 12345 && m.otSecret == 54321, "block A fields");
    CHECK(m.moves[0] == 85 && m.moves[1] == 98 && m.pp[0] == 15 && m.pp[1] == 30, "block B fields");
    CHECK(m.egg, "egg bit");
    CHECK(!strcmp(m.nickname, "BC"), "nickname '%s'", m.nickname);
    rec[20] ^= 1;
    pd_ds_decode_mon(rec, &m);
    CHECK(!m.checksumOk, "a flipped bit fails the checksum");
    memset(rec, 0, sizeof rec);
    pd_ds_decode_mon(rec, &m);
    CHECK(m.empty, "zero record is empty");

    uint8_t* junk = calloc(1, PD_DS_SAVE_SIZE);
    struct pd_ds_save* s = calloc(1, sizeof *s);
    CHECK(!pd_ds_save_read(junk, PD_DS_SAVE_SIZE, PD_DS_HEARTGOLD, s), "blank file refused");
    CHECK(!pd_ds_save_read(junk, PD_DS_SAVE_SIZE, PD_DS_PLATINUM, s), "blank file refused as Platinum");
    CHECK(!pd_ds_save_read(junk, 100, PD_DS_HEARTGOLD, s), "short file refused");
    CHECK(!pd_ds_save_read(junk, PD_DS_SAVE_SIZE, PD_DS_NONE, s), "no game refused");
    free(junk);
    free(s);
}

static void put32(uint8_t* b, size_t o, uint32_t v) {
    put16(b, o, v & 0xFFFF);
    put16(b, o + 2, v >> 16);
}

static void hgss_footer(uint8_t* f, size_t off, uint32_t size, int slot) {
    size_t o = off + size - 16;
    put32(f, o, 7);
    put32(f, o + 4, size);
    put32(f, o + 8, 0x20060623u);
    put16(f, o + 12, slot);
    put16(f, o + 14, pd_ds_crc16(f + off, size - 16));
}

static void play_time_check(void) {
    uint8_t* f = calloc(1, PD_DS_SAVE_SIZE);
    struct pd_ds_save* s = calloc(1, sizeof *s);
    put16(f, 0x64 + 0x22, 1234);
    f[0x64 + 0x24] = 56;
    f[0x64 + 0x25] = 7;
    put32(f, 0x1234, 76); // Location.mapId: Goldenrod City's header
    hgss_footer(f, 0, 0xF628, 0);
    hgss_footer(f, 0xF700, 0x12310, 1);
    CHECK(pd_ds_save_read(f, PD_DS_SAVE_SIZE, PD_DS_HEARTGOLD, s), "synthetic HG save reads");
    CHECK(s->playHours == 1234 && s->playMinutes == 56 && s->playSeconds == 7, "play time %d:%d:%d", s->playHours, s->playMinutes,
          s->playSeconds);
    CHECK(s->savedMap == 76, "HG saved map %d", s->savedMap);
    free(f);
    free(s);
}


static void put_name5(uint8_t* b, size_t o, const char* s, int chars) {
    int i = 0;
    for (; s[i]; i++) put16(b, o + (size_t) i * 2, (uint8_t) s[i]);
    if (i < chars) put16(b, o + (size_t) i * 2, 0xFFFF);
}

static uint16_t buildItem;

static void build_rec(uint8_t* rec, uint32_t pid, uint16_t species, const char* nick, uint32_t exp) {
    uint8_t logical[128] = { 0 }, stored[128];
    put16(logical, 0, species);
    put16(logical, 2, buildItem);
    put32(logical, 8, exp);
    put16(logical, 32, 85);
    logical[32 + 8] = 15;
    put_name5(logical, 64, nick, 11);
    uint32_t sum = 0;
    for (int i = 0; i < 64; i++) sum += (uint32_t) (logical[i * 2] | (logical[i * 2 + 1] << 8));
    sum &= 0xFFFF;
    const char* order = pd_ds_block_order(pid);
    for (int s = 0; s < 4; s++) memcpy(stored + s * 32, logical + (order[s] - 'A') * 32, 32);
    put32(rec, 0, pid);
    put16(rec, 6, sum);
    pd_ds_crypt(stored, 128, sum, rec + 8);
}

static void party5(uint8_t* f, int slot, uint32_t pid, uint16_t species, const char* nick, int level, int hp, int maxHp) {
    size_t off = 0x18E00 + 8 + (size_t) slot * 220;
    build_rec(f + off, pid, species, nick, 1000);
    uint8_t ext[220 - 0x88] = { 0 };
    ext[4] = (uint8_t) level;
    put16(ext, 6, hp);
    put16(ext, 8, maxHp);
    pd_ds_crypt(ext, sizeof ext, pid, f + off + 0x88);
}

// One Gen 5 copy at base: the blocks' CRCs inline and in the table, then the checksum block's footer.
static void seal5(uint8_t* f, uint32_t size, uint32_t checksums, uint32_t csLen, uint32_t trainerLen, uint32_t money,
                  uint32_t moneyLen, uint32_t counter) {
    uint32_t off[28 + 1], len[28 + 1];
    int idx[28 + 1], n = 0;
    off[n] = 0, len[n] = 0x3E0, idx[n++] = 0;
    for (int b = 0; b < 24; b++) off[n] = 0x400 + b * 0x1000, len[n] = 0xFF0, idx[n++] = b + 1;
    off[n] = 0x18E00, len[n] = 0x534, idx[n++] = 26;
    off[n] = 0x19400, len[n] = trainerLen, idx[n++] = 27;
    off[n] = money, len[n] = moneyLen, idx[n++] = 52;
    for (int i = 0; i < n; i++) {
        uint16_t c = pd_ds_crc16(f + off[i], len[i]);
        put16(f, off[i] + len[i] + 2, c);
        put16(f, checksums + 2 * idx[i], c);
    }
    put32(f, checksums + csLen, counter);
    put32(f, checksums + csLen + 4, csLen);
    put32(f, checksums + csLen + 8, 0x31053527u);
    put16(f, checksums + csLen + 0x0E, pd_ds_crc16(f + checksums, csLen));
    (void) size;
}

static uint8_t* make_gen5(bool b2w2, uint32_t counter0, uint32_t counter1, bool preview) {
    uint32_t size = b2w2 ? 0x26000 : 0x24000, cs = b2w2 ? 0x25F00 : 0x23F00, csLen = b2w2 ? 0x94 : 0x8C;
    uint32_t dex = b2w2 ? 0x21400 : 0x21600, tl = b2w2 ? 0xB0 : 0x68, money = b2w2 ? 0x21100 : 0x21200, ml = b2w2 ? 0xF0 : 0xEC;
    uint8_t* f = calloc(1, PD_DS_SAVE_SIZE);
    f[0] = 3;
    put_name5(f, 4 + 0x28 * 2, "Stash", 10);
    put_name5(f, 4 + 0x28 * 23, "Last", 10);
    put_name5(f, 0x19400 + 4, "Hilbert", 8);
    put16(f, 0x19400 + 0x14, 4321);
    put16(f, 0x19400 + 0x16, 8765);
    f[0x19400 + 0x21] = 1;
    put16(f, 0x19400 + 0x24, 123);
    put16(f, 0x19500 + 4, 389); // Location's zone
    f[0x19400 + 0x26] = 45;
    put32(f, money, 54321);
    f[money + 4] = 0x1F;
    put32(f, dex, 0xBEEFCAFEu);
    put32(f, 0x18E00 + 4, 2);
    party5(f, 0, 0x5C1DA000u, 495, "Snivy", 12, 30, 35);
    party5(f, 1, 0x00012345u, 649, "G\xE9nesect", 99, 200, 300);
    build_rec(f + 0x400 + 2 * 0x1000 + 5 * 0x88, 0x0ABCDEF1u, 150, "Mewtwo", 1250000);
    build_rec(f + 0x400 + 23 * 0x1000 + 29 * 0x88, 0x11111111u, 1, "Bulb", 64);
    if (preview) {
        static const struct { int box, slot; uint16_t species; const char* nick; uint32_t exp; } extra[] = {
            { 0, 0, 498, "Tepig", 1000 }, { 0, 1, 501, "Oshawott", 8000 }, { 0, 2, 494, "Victini", 125000 },
            { 0, 3, 570, "Zorua", 64000 }, { 0, 4, 643, "Reshiram", 1059860 }, { 2, 6, 25, "Pika", 100000 },
        };
        buildItem = 17;
        for (size_t i = 0; i < sizeof extra / sizeof extra[0]; i++)
            build_rec(f + 0x400 + extra[i].box * 0x1000 + extra[i].slot * 0x88, 0x20000u + (uint32_t) i, extra[i].species, extra[i].nick,
                      extra[i].exp);
        buildItem = 0;
        f[0] = 0;
        party5(f, 2, 0x00033333u, 501, "Oshawott", 30, 70, 70);
        put32(f, 0x18E00 + 4, 3);
    }
    memcpy(f + size, f, size);
    seal5(f, size, cs, csLen, tl, money, ml, counter0);
    seal5(f + size, size, cs, csLen, tl, money, ml, counter1);
    return f;
}

static void check5(const struct pd_ds_save* s, enum pd_ds_game g, bool b2w2) {
    CHECK(s->game == g && s->generalOk && s->pcOk, "gen5 header");
    CHECK(!strcmp(s->trainer, "Hilbert") && s->trainerId == 4321 && s->secretId == 8765 && s->gender == 1, "gen5 trainer %s", s->trainer);
    CHECK(s->money == 54321 && s->badgeBits[0] == 0x1F && s->badgeCount == 5, "gen5 money %u badges %d", s->money, s->badgeCount);
    CHECK(s->playHours == 123 && s->playMinutes == 45 && s->playSeconds == 0, "gen5 play time");
    CHECK(s->savedMap == 389, "gen5 saved map %d", s->savedMap);
    CHECK(s->partyCount == 2, "gen5 party count %d", s->partyCount);
    CHECK(s->party[0].species == 495 && s->party[0].level == 12 && s->party[0].hp == 30 && s->party[0].maxHp == 35 &&
              !strcmp(s->party[0].nickname, "Snivy") && s->party[0].checksumOk && s->party[0].moves[0] == 85,
          "gen5 party 0");
    CHECK(s->party[1].species == 649 && s->party[1].level == 99 && s->party[1].hp == 200 && s->party[1].maxHp == 300 &&
              !strcmp(s->party[1].nickname, "G\xC3\xA9nesect"),
          "gen5 party 1 '%s'", s->party[1].nickname);
    CHECK(s->boxCount == 24 && s->currentBox == 3, "gen5 boxes %d current %d", s->boxCount, s->currentBox);
    CHECK(!strcmp(s->boxes[2].name, "Stash") && !strcmp(s->boxes[23].name, "Last") && !s->boxes[0].name[0], "gen5 box names");
    const struct pd_ds_mon* m = &s->boxes[2].mons[5];
    CHECK(!m->empty && m->checksumOk && m->species == 150 && m->exp == 1250000 && !strcmp(m->nickname, "Mewtwo"), "gen5 box mon");
    CHECK(s->boxes[23].mons[29].species == 1 && !strcmp(s->boxes[23].mons[29].nickname, "Bulb"), "gen5 last slot");
    int used = 0;
    for (int b = 0; b < 24; b++)
        for (int k = 0; k < PD_DS_BOX_SLOTS; k++) used += !s->boxes[b].mons[k].empty;
    CHECK(used == 2, "gen5 box mons %d", used);
    (void) b2w2;
}

static void gen5_checks(void) {
    struct pd_ds_save* s = calloc(1, sizeof *s);
    for (int v = 0; v < 2; v++) {
        bool b2 = v == 1;
        uint32_t size = b2 ? 0x26000 : 0x24000;
        enum pd_ds_game g = b2 ? PD_DS_BLACK2 : PD_DS_BLACK;
        uint8_t* f = make_gen5(b2, 7, 7, false);
        CHECK(pd_ds_save_read(f, PD_DS_SAVE_SIZE, g, s), "gen5 reads (%d)", v);
        check5(s, g, b2);
        CHECK(s->half == 0 && s->counter == 0, "valid copy 0 is read");
        CHECK(pd_ds_save_read(f, PD_DS_SAVE_SIZE, b2 ? PD_DS_WHITE2 : PD_DS_WHITE, s), "gen5 reads as the sibling game");
        free(f);

        f = make_gen5(b2, 7, 9, false);
        f[0x400 + 10] ^= 1;
        CHECK(pd_ds_save_read(f, PD_DS_SAVE_SIZE, g, s) && s->half == 1, "bad block CRC in copy 0 falls back to copy 1");
        check5(s, g, b2);
        f[size + 0x400 + 0x1000 * 5] ^= 1;
        CHECK(!pd_ds_save_read(f, PD_DS_SAVE_SIZE, g, s), "both copies bad is refused");
        free(f);

        f = make_gen5(b2, 7, 9, false);
        f[(b2 ? 0x25F00 : 0x23F00) + 2] ^= 1;
        CHECK(pd_ds_save_read(f, PD_DS_SAVE_SIZE, g, s) && s->half == 1, "bad table in copy 0 falls back");
        free(f);

        f = make_gen5(b2, 7, 7, false);
        f[0x18E00 + 4] = 9;
        CHECK(pd_ds_save_read(f, PD_DS_SAVE_SIZE, g, s) && s->half == 1, "tampered party in copy 0 falls back");
        f[size + 0x18E00 + 4] = 9;
        CHECK(!pd_ds_save_read(f, PD_DS_SAVE_SIZE, g, s), "tampered party in both copies refused");
        free(f);

        f = make_gen5(b2, 7, 7, false);
        put32(f, b2 ? 0x21400 : 0x21600, 0);
        put32(f, size + (b2 ? 0x21400 : 0x21600), 0);
        CHECK(!pd_ds_save_read(f, PD_DS_SAVE_SIZE, g, s), "missing Pokedex magic refused");
        free(f);
    }
    uint8_t* f = make_gen5(false, 7, 7, false);
    CHECK(!pd_ds_save_read(f, PD_DS_SAVE_SIZE, PD_DS_HEARTGOLD, s), "gen5 file refused as HeartGold");
    CHECK(!pd_ds_save_read(f, PD_DS_SAVE_SIZE, PD_DS_BLACK2, s), "Black file refused as Black 2");
    CHECK(!pd_ds_save_read(f, 1000, PD_DS_BLACK, s), "short gen5 file refused");
    free(f);
    uint8_t* z = calloc(1, PD_DS_SAVE_SIZE);
    CHECK(!pd_ds_save_read(z, PD_DS_SAVE_SIZE, PD_DS_BLACK, s), "blank refused as Black");
    CHECK(!pd_ds_save_read(z, PD_DS_SAVE_SIZE, PD_DS_WHITE2, s), "blank refused as White 2");
    free(z);
    free(s);
}

static void real_save(const char* path, const char* code) {
    FILE* f = fopen(path, "rb");
    if (!f) {
        printf("skipped (no PD_DS_SAVE)\n");
        return;
    }
    uint8_t* buf = malloc(PD_DS_SAVE_SIZE + 0x1000);
    size_t n = fread(buf, 1, PD_DS_SAVE_SIZE + 0x1000, f);
    fclose(f);
    struct pd_ds_save* s = calloc(1, sizeof *s);
    enum pd_ds_game g = pd_ds_game_from_code(code);
    if (!pd_ds_save_read(buf, n, g, s)) {
        printf("FAIL: %s does not read as %s\n", path, code);
        fails++;
        return;
    }
    printf("%s: half %d counter %u\n", code, s->half, s->counter);
    printf("trainer %s  id %u/%u  gender %d  money %u  badges %d (%02X %02X)\n", s->trainer, s->trainerId, s->secretId,
           s->gender, s->money, s->badgeCount, s->badgeBits[0], s->badgeBits[1]);
    CHECK(s->generalOk && s->pcOk, "blocks valid");
    printf("play time %d:%02d:%02d\n", s->playHours, s->playMinutes, s->playSeconds);
    CHECK(s->playHours >= 0 && s->playHours < 1000 && s->playMinutes >= 0 && s->playMinutes < 60 && s->playSeconds >= 0 && s->playSeconds < 60,
          "play time plausible");
    const char* want = getenv("PD_DS_PLAYTIME");
    int wh, wm, ws;
    if (want && sscanf(want, "%d:%d:%d", &wh, &wm, &ws) == 3)
        CHECK(s->playHours == wh && s->playMinutes == wm && s->playSeconds == ws, "play time is %s", want);
    CHECK(s->partyCount >= 1 && s->partyCount <= 6, "party count %d", s->partyCount);
    for (int i = 0; i < s->partyCount; i++) {
        const struct pd_ds_mon* m = &s->party[i];
        printf("party %d: #%u %s Lv%u HP %u/%u item %u moves %u/%u/%u/%u pp %u/%u/%u/%u pid %08X ot %u%s%s ok=%d\n", i,
               m->species, m->nickname, m->level, m->hp, m->maxHp, m->heldItem, m->moves[0], m->moves[1], m->moves[2],
               m->moves[3], m->pp[0], m->pp[1], m->pp[2], m->pp[3], m->personality, m->otId, m->egg ? " EGG" : "",
               m->shiny ? " SHINY" : "", m->checksumOk);
        CHECK(m->checksumOk, "party %d checksum", i);
        CHECK(m->species >= 1 && m->species <= (pd_ds_game_gen5(g) ? 649 : 493), "party %d species %u", i, m->species);
        CHECK(m->level >= 1 && m->level <= 100, "party %d level %u", i, m->level);
        CHECK(m->hp <= m->maxHp, "party %d hp", i);
    }
    int used = 0;
    for (int b = 0; b < s->boxCount; b++) {
        int in_box = 0;
        for (int k = 0; k < PD_DS_BOX_SLOTS; k++) in_box += !s->boxes[b].mons[k].empty;
        if (!in_box) continue;
        printf("box %d \"%s\"%s:\n", b + 1, s->boxes[b].name, b == s->currentBox ? " (current)" : "");
        for (int k = 0; k < PD_DS_BOX_SLOTS; k++) {
            const struct pd_ds_mon* m = &s->boxes[b].mons[k];
            if (m->empty) continue;
            used++;
            printf("  %2d: #%u %s item %u exp %u%s%s ok=%d\n", k + 1, m->species, m->nickname, m->heldItem, m->exp,
                   m->egg ? " EGG" : "", m->shiny ? " SHINY" : "", m->checksumOk);
            CHECK(m->checksumOk, "box %d slot %d checksum", b + 1, k + 1);
        }
    }
    printf("%d box Pokemon\n", used);

    static const char* POCKETS[PD_DS_POCKETS] = { "ITEMS", "MEDICINE", "BALLS", "TM/HM", "BERRIES", "MAIL", "BATTLE", "KEY" };
    int items = 0;
    for (int p = 0; p < PD_DS_POCKETS; p++) {
        const struct pd_ds_bag_pocket* bp = &s->bag[p];
        CHECK(bp->count >= 0 && bp->count <= PD_DS_POCKET_SLOTS, "pocket %d count %d", p, bp->count);
        if (!bp->count) continue;
        printf("%s (%d):", POCKETS[p], bp->count);
        for (int i = 0; i < bp->count; i++) {
            printf(" %u x%u", bp->items[i].id, bp->items[i].count);
            CHECK(bp->items[i].id >= 1 && bp->items[i].id < 700, "%s item %d id %u", POCKETS[p], i, bp->items[i].id);
            CHECK(bp->items[i].count >= 1 && bp->items[i].count <= 999, "%s item %d count %u", POCKETS[p], i, bp->items[i].count);
        }
        printf("\n");
        items += bp->count;
    }
    CHECK(items > 0, "the bag has something");
    const int last = pd_ds_game_gen5(g) ? 649 : 493;
    printf("pokedex: seen %d caught %d%s\n", s->dexSeen, s->dexCaught, s->nationalDex ? " (national)" : "");
    // The saved map: a header (Gen 4: under ~600) or a zone (Gen 5: under ~700) in every game's table (pd_ds_art_tables.h).
    printf("saved on map %d\n", s->savedMap);
    CHECK(s->savedMap >= 0 && s->savedMap < 700, "saved map %d", s->savedMap);
    CHECK(s->dexCaught >= 1 && s->dexCaught <= s->dexSeen && s->dexSeen <= last, "dex counts %d / %d", s->dexCaught, s->dexSeen);
    for (int i = 0; i < s->partyCount; i++)
        if (!s->party[i].egg)
            CHECK(pd_ds_dex_caught(s, s->party[i].species) && pd_ds_dex_seen(s, s->party[i].species), "party %d (#%u) is caught in the Pokedex", i, s->party[i].species);
    CHECK(s->dexLast == last && !pd_ds_dex_caught(s, 0) && !pd_ds_dex_caught(s, last + 1) && !pd_ds_dex_seen(s, last + 1), "dex bounds");
    int seenBits = 0, caughtBits = 0;
    for (int sp = 1; sp <= last; sp++) {
        seenBits += pd_ds_dex_seen(s, sp);
        caughtBits += pd_ds_dex_caught(s, sp);
        if (pd_ds_dex_caught(s, sp)) CHECK(pd_ds_dex_seen(s, sp), "#%d caught but not seen", sp);
    }
    CHECK(seenBits == s->dexSeen && caughtBits == s->dexCaught, "dex bits match the counts");
    free(buf);
    free(s);
}

int main(void) {
    unit_checks();
    play_time_check();
    gen5_checks();
    const char* write5 = getenv("PD_DS_WRITE_GEN5");
    if (write5 && *write5) {
        uint8_t* f = make_gen5(false, 7, 7, true);
        FILE* o = fopen(write5, "wb");
        if (o) fwrite(f, 1, PD_DS_SAVE_SIZE, o), fclose(o);
        free(f);
    }
    const char* path = getenv("PD_DS_SAVE");
    const char* code = getenv("PD_DS_GAME");
    if (path && *path) real_save(path, code && *code ? code : "IPKE");
    else printf("skipped (no PD_DS_SAVE)\n");
    if (fails) {
        printf("%d failure(s)\n", fails);
        return 1;
    }
    printf("ds_save_test: ok\n");
    return 0;
}
