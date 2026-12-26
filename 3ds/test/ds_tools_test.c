// pd_ds_save.c's PAL PARK / POKé TRANSFER records and the DS companion's live PC moves, against the app's PalPark.kt,
// PokeTransfer.kt and the PC's rules, on a save image built here (no ROM, no fixture). make test-ds-tools.
#include "../core/pd_ds_save.h"
#include "../core/pd_experience.h"
#include "../core/pd_save.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int failures;
#define CHECK(cond, what) do { if (!(cond)) { printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, what); failures++; } } while (0)

static uint16_t u16(const uint8_t* b) { return (uint16_t) (b[0] | b[1] << 8); }
static uint32_t u32(const uint8_t* b) { return (uint32_t) b[0] | (uint32_t) b[1] << 8 | (uint32_t) b[2] << 16 | (uint32_t) b[3] << 24; }
static void put16(uint8_t* b, unsigned v) { b[0] = (uint8_t) v; b[1] = (uint8_t) (v >> 8); }
static void put32(uint8_t* b, uint32_t v) { for (int i = 0; i < 4; i++) b[i] = (uint8_t) (v >> (i * 8)); }

static void crypt(uint8_t* buf, int len, uint32_t seed) {
    uint32_t s = seed;
    for (int i = 0; i < len; i += 2) {
        s = s * 0x41C64E6D + 0x6073;
        put16(buf + i, (unsigned) (u16(buf + i) ^ (s >> 16)));
    }
}

static const uint8_t ORDER[24][4] = {
    {0, 1, 2, 3}, {0, 1, 3, 2}, {0, 2, 1, 3}, {0, 2, 3, 1}, {0, 3, 1, 2}, {0, 3, 2, 1},
    {1, 0, 2, 3}, {1, 0, 3, 2}, {1, 2, 0, 3}, {1, 2, 3, 0}, {1, 3, 0, 2}, {1, 3, 2, 0},
    {2, 0, 1, 3}, {2, 0, 3, 1}, {2, 1, 0, 3}, {2, 1, 3, 0}, {2, 3, 0, 1}, {2, 3, 1, 0},
    {3, 0, 1, 2}, {3, 0, 2, 1}, {3, 1, 0, 2}, {3, 1, 2, 0}, {3, 2, 0, 1}, {3, 2, 1, 0},
};

// A Gen 4 record written back from its logical blocks (Gen4BoxMon.build).
static void encode4(uint32_t pid, const uint8_t logical[128], uint8_t out[136]) {
    uint16_t sum = 0;
    for (int i = 0; i < 64; i++) sum = (uint16_t) (sum + u16(logical + i * 2));
    const uint8_t* order = ORDER[((pid >> 13) & 0x1F) % 24];
    memset(out, 0, 136);
    put32(out, pid);
    put16(out + 6, sum);
    for (int slot = 0; slot < 4; slot++) memcpy(out + 8 + slot * 32, logical + order[slot] * 32, 32);
    crypt(out + 8, 128, sum);
}

// A Gen 3 Pokémon as Gen3BoxMon reads one: the header and the logical data.
static struct pd_box_mon gba_mon(int species, uint32_t pid, int item, const char* nick) {
    struct pd_box_mon m;
    memset(&m, 0, sizeof m);
    m.checksumOk = true;
    put32(m.header, pid);
    put32(m.header + 4, 0x0001E240); // TID 57920, SID 1
    memset(m.header + 8, 0xFF, 10);
    for (int i = 0; nick[i] && i < 10; i++) m.header[8 + i] = (uint8_t) (0xBB + nick[i] - 'A'); // A..Z
    m.header[0x12] = 2; // English
    m.header[0x13] = 2; // has species
    memset(m.header + 20, 0xFF, 7);
    m.header[20] = 0xBB + 'R' - 'A'; m.header[21] = 0xBB + 'E' - 'A'; m.header[22] = 0xBB + 'D' - 'A';
    m.header[0x1B] = 5; // markings
    put16(m.data, (unsigned) species);
    put16(m.data + 2, (unsigned) item);
    put32(m.data + 4, 1000); // EXP: level 10 on the medium fast curve
    m.data[8] = 1;           // one PP Up on the first move
    m.data[9] = 200;         // friendship (Pal Park sets 70)
    put16(m.data + 12, 84);  // THUNDERSHOCK, 30 PP
    for (int i = 0; i < 6; i++) m.data[24 + i] = (uint8_t) (4 * (i + 1)); // EVs
    for (int i = 0; i < 6; i++) m.data[30 + i] = (uint8_t) (i + 10);      // contest stats
    m.data[36] = 0x12; // Pokérus
    m.data[37] = 16;   // met location
    // origins: met level 5, game 3 (Emerald), ball 4 (Poké Ball), OT female
    put16(m.data + 38, 5 | 3 << 7 | 4 << 11 | 1u << 15);
    uint32_t ivs = 0;
    for (int i = 0; i < 6; i++) ivs |= (uint32_t) (i + 20) << (i * 5);
    put32(m.data + 40, ivs | 1u << 31); // the second ability
    put32(m.data + 44, 1u << 31 | 2);   // fateful encounter, Cool rank 2
    return m;
}

static void hgss(struct pd_ds_save* s, uint8_t* image, enum pd_ds_kind kind) {
    memset(image, 0, 0x80000);
    CHECK(!pd_ds_live_attach(s, kind, image), "attach");
    s->general[s->l.trainer + 0x1E] = 2; // an English game
}

static void decode(const uint8_t rec[136], struct pd_ds_mon* m) { pd_ds_read_record(rec, false, NULL, m); }

static void pal_park(void) {
    static uint8_t image[0x80000];
    struct pd_ds_save s;
    hgss(&s, image, PD_DS_HGSS);
    struct pd_box_mon gba = gba_mon(25, 0x12345678, 0, "PIKACHU");
    uint8_t rec[136];
    CHECK(!pd_ds_palpark_record_for(&s, &gba, 3, rec), "a Pal Park record");
    struct pd_ds_mon m;
    decode(rec, &m);
    const uint8_t* a = m.logical;
    const uint8_t* b = m.logical + 32;
    const uint8_t* c = m.logical + 64;
    const uint8_t* d = m.logical + 96;
    CHECK(m.checksumOk && m.species == 25, "species");
    CHECK(u16(rec + 4) == 0, "no flags");
    CHECK(m.otId == 0x0001E240, "OT ID");
    CHECK(m.exp == 1000 && m.level == 10, "EXP");
    CHECK(m.friendship == 70, "friendship back to 70");
    CHECK(a[0x0D] == pd_save_ability(25, 1), "its ability");
    CHECK(a[0x0E] == 5 && m.language == 2, "markings, language");
    for (int i = 0; i < 6; i++) CHECK(m.evs[i] == 4 * (i + 1) && m.contest[i] == i + 10, "EVs and contest stats");
    CHECK(m.moves[0] == 84 && m.pp[0] == 36 && b[0x0C] == 1, "a move at full PP with its PP Up (30 + a fifth)");
    for (int i = 0; i < 6; i++) CHECK(m.ivs[i] == i + 20, "IVs");
    CHECK(!(u32(b + 0x10) >> 31), "its own name: no nickname flag");
    CHECK((u32(b + 0x14) & 0xF) == 0x3, "Cool rank 2: the first two Cool ribbons");
    CHECK((b[0x18] & 1) == 1, "fateful encounter");
    CHECK(u16(b + 0x1E) == 55, "MetLocation_PtHGSS");
    CHECK(c[0x17] == 3, "hometown: the GBA game it was met in (origins at Misc + 2)");
    CHECK(!strcmp(m.nickname, "PIKACHU"), m.nickname);
    CHECK(!strcmp(m.otName, "RED"), m.otName);
    CHECK(u16(d + 0x18) == 55, "MetLocation_DP");
    CHECK(m.pokerus == 0x12, "Pokérus from Misc + 0");
    CHECK(m.ball == 4 && d[0x1E] == 4, "the ball, and HG / SS's copy of it");
    CHECK(m.metLevel == 10 && (d[0x1C] >> 7) == 1, "met at its level, the OT's gender");

    // A nickname, and Platinum / Diamond's own bytes.
    struct pd_box_mon nick = gba_mon(25, 0x12345678, 0, "SPARKY");
    hgss(&s, image, PD_DS_PLATINUM);
    CHECK(!pd_ds_palpark_record_for(&s, &nick, 3, rec), "a Platinum record");
    decode(rec, &m);
    CHECK(u32(m.logical + 32 + 0x10) >> 31, "a nickname sets the flag");
    CHECK(!strcmp(m.nickname, "SPARKY"), m.nickname);
    CHECK(m.logical[96 + 0x1E] == 0 && u16(m.logical + 32 + 0x1E) == 55, "Platinum: no second ball byte");
    hgss(&s, image, PD_DS_DP);
    CHECK(!pd_ds_palpark_record_for(&s, &nick, 3, rec), "a Diamond record");
    decode(rec, &m);
    CHECK(u16(m.logical + 32 + 0x1E) == 0 && u16(m.logical + 96 + 0x18) == 55, "Diamond / Pearl: block D's location only");

    // Unown's letter from its personality, Deoxys' form from the GBA cart.
    hgss(&s, image, PD_DS_HGSS);
    const uint32_t pid = 0x01020304;
    struct pd_box_mon unown = gba_mon(201, pid, 0, "UNOWN");
    CHECK(!pd_ds_palpark_record_for(&s, &unown, 3, rec), "an Unown record");
    decode(rec, &m);
    const int letter = (int) ((((pid & 0x3000000) >> 18) | ((pid & 0x30000) >> 12) | ((pid & 0x300) >> 6) | (pid & 0x3)) % 28);
    CHECK(m.form == letter, "Unown's letter");
    struct pd_box_mon deoxys = gba_mon(410, 0x10, 0, "DEOXYS");
    CHECK(!pd_ds_palpark_record_for(&s, &deoxys, pd_ds_palpark_version("BPRE"), rec), "a Deoxys record");
    decode(rec, &m);
    CHECK(m.species == 386 && m.form == 1, "FireRed's Deoxys: Attack Forme");

    // POKé TRANSFER: the ability stays, friendship 70, the item back to the bag, Gen 5's nature byte and names.
    hgss(&s, image, PD_DS_HGSS);
    struct pd_box_mon held = gba_mon(25, 0x12345678, 13, "PIKACHU");
    CHECK(!pd_ds_palpark_record_for(&s, &held, 3, rec), "a record to transfer");
    struct pd_ds_mon before;
    decode(rec, &before);
    uint8_t five[136];
    CHECK(!pd_ds_transfer_record(rec, five), "a transfer record");
    struct pd_ds_mon after;
    decode(five, &after);
    CHECK(after.checksumOk && after.species == 25, "transferred species");
    CHECK(u16(five + 4) == 0, "no flags");
    CHECK(after.ability == before.ability && after.ability != 0, "the ability kept (friendship is the byte before it)");
    CHECK(after.friendship == 70 && after.heldItem == 0, "friendship 70, no item");
    CHECK(after.logical[32 + 0x19] == 0x12345678u % 25, "Gen 5's nature byte");
    CHECK(after.pp[0] == 36, "PP with its PP Up");
    CHECK(u16(after.logical + 96 + 0x18) == 30001 && after.ball == 4, "met at Poké Transfer, its ball");
    const uint16_t pikachu[] = {'P', 'I', 'K', 'A', 'C', 'H', 'U', 0xFFFF};
    for (int i = 0; i < 8; i++) CHECK(u16(after.logical + 64 + i * 2) == pikachu[i], "a Gen 5 nickname");
    CHECK(u16(after.logical + 96) == 'R' && u16(after.logical + 96 + 6) == 0xFFFF, "a Gen 5 OT name");
}

// A party record in [image]'s party at [slot] with [hp] left.
static void put_party(struct pd_ds_save* s, int slot, const uint8_t rec[136], int hp) {
    uint8_t* p = s->general + s->l.partyMons + slot * 236;
    memset(p, 0, 236);
    memcpy(p, rec, 136);
    uint8_t tail[100] = {0};
    tail[4] = 10;
    put16(tail + 6, (unsigned) hp);
    put16(tail + 8, 30);
    crypt(tail, 100, u32(rec));
    memcpy(p + 136, tail, 100);
}

static void live_moves(void) {
    static uint8_t image[0x80000];
    struct pd_ds_save s;
    hgss(&s, image, PD_DS_HGSS);
    uint8_t first[136], second[136], mail[136];
    struct pd_box_mon a = gba_mon(25, 0x12345678, 0, "PIKACHU");
    struct pd_box_mon b = gba_mon(25, 0x2468ACE0, 0, "SPARKY");
    CHECK(!pd_ds_palpark_record_for(&s, &a, 3, first) && !pd_ds_palpark_record_for(&s, &b, 3, second), "records");
    // One holding a DS Mail (Grass Mail, 137).
    struct pd_box_mon m = gba_mon(25, 0x13579BDF, 0, "MAILY");
    CHECK(!pd_ds_palpark_record_for(&s, &m, 3, mail), "a record");
    struct pd_ds_mon check;
    decode(mail, &check);
    put16(check.logical + 2, 137);
    encode4(check.pid, check.logical, mail);
    decode(mail, &check);
    CHECK(check.checksumOk && check.heldItem == 137, "holding Mail");

    uint8_t* count = s.general + s.l.party + 4;
    uint8_t* flags = s.pc + s.l.modifiedFlags;
    put_party(&s, 0, first, 20);
    put_party(&s, 1, second, 0);
    put32(count, 2);
    CHECK(pd_ds_live_deposit(&s, 0, 0) != NULL, "the last one that can fight stays");
    CHECK(u32(count) == 2 && pd_ds_slot_empty(&s, 0, 0), "nothing moved");
    put_party(&s, 1, mail, 15);
    CHECK(pd_ds_live_deposit(&s, 1, 0) != NULL, "a Pokémon holding Mail stays");
    CHECK(pd_ds_live_deposit(&s, 0, 2) == NULL, "a deposit");
    CHECK(u32(count) == 1 && !pd_ds_slot_empty(&s, 2, 0), "into box 3");
    CHECK(u32(flags) == 1u << 2, "HG / SS: box 3 flagged changed, so the game's next save writes it");

    // A withdraw needs the species' data: refused without, the game's own level and stats with it.
    CHECK(pd_ds_live_withdraw(&s, 2, 0, NULL) != NULL && u32(count) == 1, "no stats, no withdraw");
    const struct pd_ds_species_data pikachu = {{35, 55, 30, 90, 50, 40}, 0};
    CHECK(pd_ds_live_withdraw(&s, 2, 0, &pikachu) == NULL, "a withdraw");
    CHECK(u32(count) == 2 && pd_ds_slot_empty(&s, 2, 0), "into the party");
    struct pd_ds_mon got;
    CHECK(pd_ds_party_mon(&s, 1, &got) && got.species == 25, "the withdrawn one");
    uint8_t tail[100];
    const uint8_t* p = s.general + s.l.partyMons + 236;
    memcpy(tail, p + 136, 100);
    crypt(tail, 100, u32(p));
    const int level = 10, nature = (int) (0x12345678u % 25);
    int want[6];
    want[0] = (2 * 35 + got.ivs[0] + got.evs[0] / 4) * level / 100 + level + 10;
    const uint8_t base[6] = {35, 55, 30, 90, 50, 40};
    for (int i = 1; i < 6; i++) {
        int v = (2 * base[i] + got.ivs[i] + got.evs[i] / 4) * level / 100 + 5;
        if (nature / 5 != nature % 5 && i - 1 == nature / 5) v = v * 110 / 100;
        if (nature / 5 != nature % 5 && i - 1 == nature % 5) v = v * 90 / 100;
        want[i] = v;
    }
    CHECK(tail[4] == level && u32(tail) == 0, "its level, no status");
    CHECK(u16(tail + 6) == want[0] && u16(tail + 8) == want[0], "full HP");
    for (int i = 1; i < 6; i++) CHECK(u16(tail + 10 + (i - 1) * 2) == want[i], "Attack .. Sp. Def at their places");

    // A drag between boxes flags both.
    put32(flags, 0);
    CHECK(!pd_ds_put_record(&s, 5, 3, second), "a box record");
    put32(flags, 0);
    CHECK(!pd_ds_live_move(&s, 5, 3, 7, 0), "a drag");
    CHECK(u32(flags) == (1u << 5 | 1u << 7), "both boxes flagged");
}

static bool bit_at(const uint8_t* g, int off, int n) { return (g[off + (n >> 3)] >> (n & 7)) & 1; }

// What a received Pokémon marks in the Pokédex (Gen4Save / Gen5SaveEditor.registerCaught), and the National Pokédex byte.
static void pokedex(void) {
    static uint8_t image[0x80000];
    struct pd_ds_save s;
    uint8_t rec[136];
    struct pd_ds_mon m;

    // HeartGold: the National Pokédex is the Pokédex's own byte, not the general block's.
    hgss(&s, image, PD_DS_HGSS);
    const int dex = s.l.dex;
    image[0x337] = 1;
    CHECK(!pd_ds_national_dex(&s), "the general block's 0x337 isn't the National Pokédex");
    image[dex + 0x337] = 1;
    CHECK(pd_ds_national_dex(&s), "the Pokédex's National byte");

    struct pd_box_mon pika = gba_mon(25, 0x12345678, 0, "PIKACHU");
    CHECK(!pd_ds_palpark_record_for(&s, &pika, 3, rec), "a Pal Park record");
    decode(rec, &m);
    pd_ds_register_caught(&s, rec);
    CHECK(bit_at(image, dex + 0x04, 24) && bit_at(image, dex + 0x44, 24), "caught and seen");
    CHECK(bit_at(image, dex + 0x84, 24) == (m.gender == 1) && bit_at(image, dex + 0xC4, 24) == (m.gender == 1), "its gender, both slots");
    CHECK(image[dex + 0x144 + 25] == 1 << 1, "English: the language byte's second bit");
    CHECK(image[dex + 0x335] == 0, "the game's own language: not international");
    CHECK(s.dirty, "the save changed");

    // Unown's letter in the seen and caught lists (0xFF = empty), Deoxys' form in the nibbles (15 = none yet).
    hgss(&s, image, PD_DS_HGSS);
    memset(image + dex + 0x10C, 0xFF, 28);
    memset(image + dex + 0x128, 0xFF, 28);
    image[dex + 0x04 + 60 + 3] = 0xFF;
    image[dex + 0x44 + 60 + 3] = 0xFF;
    struct pd_box_mon unown = gba_mon(201, 0x03020100, 0, "UNOWN");
    CHECK(!pd_ds_palpark_record_for(&s, &unown, 3, rec), "an Unown record");
    decode(rec, &m);
    pd_ds_register_caught(&s, rec);
    CHECK(image[dex + 0x10C] == m.form && image[dex + 0x10D] == 0xFF, "Unown seen: its letter first");
    CHECK(image[dex + 0x128] == m.form, "Unown caught: its letter first");
    pd_ds_register_caught(&s, rec);
    CHECK(image[dex + 0x10D] == 0xFF, "a letter is listed once");
    struct pd_box_mon deoxys = gba_mon(410, 0x10, 0, "DEOXYS");
    CHECK(!pd_ds_palpark_record_for(&s, &deoxys, pd_ds_palpark_version("BPRE"), rec), "a Deoxys record");
    pd_ds_register_caught(&s, rec);
    CHECK(image[dex + 0x04 + 60 + 3] == 0xF1 && image[dex + 0x44 + 60 + 3] == 0xFF, "Deoxys' Attack Forme in the first nibble");

    // Platinum has no international byte; Diamond / Pearl keep languages for 14 species (PIKACHU second).
    hgss(&s, image, PD_DS_PLATINUM);
    CHECK(!pd_ds_palpark_record_for(&s, &pika, 3, rec), "a Platinum record");
    pd_ds_register_caught(&s, rec);
    CHECK(bit_at(image, s.l.dex + 0x04, 24) && image[s.l.dex + 0x128 + 25] == 1 << 1, "Platinum: caught, its language");
    hgss(&s, image, PD_DS_DP);
    CHECK(!pd_ds_palpark_record_for(&s, &pika, 3, rec), "a Diamond record");
    pd_ds_register_caught(&s, rec);
    CHECK(bit_at(image, s.l.dex + 0x44, 24) && image[s.l.dex + 0x129 + 1] == 1 << 1, "Diamond: seen, PIKACHU's language byte");
    CHECK(image[s.l.dex + 0x129 + 25] == 0, "not a byte per species");

    // Black: caught, seen and displayed in its gender's area, its language bit (7 a species), the National Pokédex bit.
    static uint8_t five[0x26000];
    struct pd_ds_save b;
    memset(five, 0, sizeof five);
    CHECK(!pd_ds_live_attach(&b, PD_DS_BW, five), "attach Black");
    CHECK(!pd_ds_national_dex(&b), "no National Pokédex yet");
    five[b.l.dex + 4] = 1;
    CHECK(pd_ds_national_dex(&b), "Gen 5's National bit");
    hgss(&s, image, PD_DS_HGSS);
    CHECK(!pd_ds_palpark_record_for(&s, &pika, 3, rec), "a record to transfer");
    uint8_t moved[136];
    CHECK(!pd_ds_transfer_record(rec, moved), "a transfer record");
    decode(moved, &m);
    pd_ds_register_caught(&b, moved);
    const int bd = b.l.dex, region = (pd_ds_shiny(&m) ? 2 : 0) | (m.gender == 1 ? 1 : 0);
    CHECK(bit_at(five, bd + 0x08, 24), "Black: caught");
    CHECK(bit_at(five, bd + 0x5C + region * 0x54, 24) && bit_at(five, bd + 0x1AC + region * 0x54, 24), "seen and displayed");
    CHECK(bit_at(five, bd + 0x320, 24 * 7 + 1), "English's language bit");
    // A second one in the other gender area isn't displayed over the first.
    struct pd_ds_save b2;
    memset(five, 0, sizeof five);
    CHECK(!pd_ds_live_attach(&b2, PD_DS_B2W2, five), "attach Black 2");
    pd_ds_register_caught(&b2, moved);
    CHECK(bit_at(five, b2.l.dex + 0x08, 24) && bit_at(five, b2.l.dex + 0x328, 24 * 7 + 1), "Black 2: caught, its language");
}

// Gen 4's own data without a cart: TURTWIG (medium slow) levels from its EXP, a Gen 4 move gets its full PP on transfer.
static void gen4_data(void) {
    uint8_t logical[128], rec[136], five[136];
    memset(logical, 0, sizeof logical);
    const uint32_t pid = 0x01020304;
    put16(logical, 387);           // TURTWIG
    put32(logical + 4, 0x0001E240);
    put32(logical + 8, 560);       // medium slow: level 10 (medium fast would read 8)
    logical[0x0F] = 2;             // English
    put16(logical + 32, 400);      // NIGHT SLASH, 15 PP
    logical[32 + 8] = 1;
    for (int i = 0; i < 11; i++) put16(logical + 64 + i * 2, 0xFFFF);
    for (int i = 0; i < 8; i++) put16(logical + 96 + i * 2, 0xFFFF);
    encode4(pid, logical, rec);
    struct pd_ds_mon m;
    decode(rec, &m);
    CHECK(m.checksumOk && m.species == 387 && m.level == 10, "TURTWIG's level from Gen 4's growth rate");
    CHECK(!pd_ds_transfer_record(rec, five), "a transfer record");
    decode(five, &m);
    CHECK(m.pp[0] == 15, "a Gen 4 move at full PP");
    CHECK(m.metLevel == 10, "met at its own level");
}

// SAVE EDITOR's own moves (the desktop's DS editor): a party reorder, a deposit into a chosen place, a release, money.
static void editor_moves(void) {
    static uint8_t image[0x80000];
    struct pd_ds_save s;
    hgss(&s, image, PD_DS_HGSS);
    uint8_t first[136], second[136], third[136];
    struct pd_box_mon a = gba_mon(25, 0x12345678, 0, "PIKACHU"), b = gba_mon(25, 0x2468ACE0, 0, "SPARKY"),
                      c = gba_mon(25, 0x11223344, 0, "BOLT");
    CHECK(!pd_ds_palpark_record_for(&s, &a, 3, first) && !pd_ds_palpark_record_for(&s, &b, 3, second) &&
              !pd_ds_palpark_record_for(&s, &c, 3, third), "records");
    uint8_t* count = s.general + s.l.party + 4;
    uint8_t* flags = s.pc + s.l.modifiedFlags;
    put_party(&s, 0, first, 20);
    put_party(&s, 1, second, 15);
    put_party(&s, 2, third, 0);
    put32(count, 3);
    struct pd_ds_mon m;
    CHECK(pd_ds_party_swap(&s, 0, 2) == NULL, "a reorder");
    CHECK(pd_ds_party_mon(&s, 0, &m) && m.pid == 0x11223344 && pd_ds_party_mon(&s, 2, &m) && m.pid == 0x12345678, "swapped");
    // Into box 4's sixth place, not its first free one.
    put32(flags, 0);
    CHECK(pd_ds_deposit_at(&s, 1, 3, 5) == NULL, "a deposit into a chosen place");
    CHECK(u32(count) == 2 && pd_ds_slot_empty(&s, 3, 0) && pd_ds_box_mon(&s, 3, 5, &m) && m.pid == 0x2468ACE0, "at that place");
    CHECK(u32(flags) == 1u << 3, "its box flagged");
    CHECK(pd_ds_deposit_at(&s, 0, 3, 5) != NULL, "not onto another Pokémon");
    // A release: the party moves up; the last one that can fight stays (the fainted lead can't).
    CHECK(pd_ds_party_release(&s, 1) != NULL && u32(count) == 2, "the last one that can fight stays");
    CHECK(pd_ds_party_release(&s, 0) == NULL && u32(count) == 1, "a fainted one goes");
    CHECK(pd_ds_party_mon(&s, 0, &m) && m.pid == 0x12345678, "the party moved up");
    CHECK(pd_ds_box_release(&s, 3, 5) == NULL && pd_ds_slot_empty(&s, 3, 5), "a box one goes");
    CHECK(pd_ds_box_release(&s, 3, 5) != NULL, "nothing there");
    // Money: PlayerProfile + 0x14, up to 999,999.
    CHECK(pd_ds_set_money(&s, 1000000) != NULL, "past 999,999");
    CHECK(pd_ds_set_money(&s, 123456) == NULL && pd_ds_money(&s) == 123456 && u32(s.general + s.l.trainer + 0x14) == 123456, "money");
    char name[24];
    pd_ds_box_name(&s, 4, name, sizeof name);
    CHECK(!strcmp(name, "BOX 5"), "a box without a name");

    // The bag: HG / SS's struct Bag at 0x644 (items 165, key items 50, TMs / HMs 101, mail 12, medicine 40, ...).
    int kinds[8];
    CHECK(pd_ds_bag_pockets(&s, kinds) == 8 && kinds[0] == PD_DSB_ITEMS && kinds[1] == PD_DSB_MEDICINE && kinds[7] == PD_DSB_KEY,
          "the bag screen's order");
    uint8_t* items = s.general + 0x644;
    uint8_t* medicine = s.general + 0x644 + (165 + 50 + 101 + 12) * 4;
    uint8_t* key = s.general + 0x644 + 165 * 4;
    put16(medicine, 17); put16(medicine + 2, 5);   // Potion x5
    put16(medicine + 4, 23); put16(medicine + 6, 1); // Full Restore x1
    put16(items, 50); put16(items + 2, 3);
    put16(key, 445); put16(key + 2, 1);
    int it[8], n[8];
    CHECK(pd_ds_bag_stacks(&s, PD_DSB_MEDICINE, it, n, 8) == 2 && it[0] == 17 && n[0] == 5, "medicine's stacks");
    CHECK(pd_ds_bag_most(&s, PD_DSB_MEDICINE, 17) == 999 && pd_ds_bag_most(&s, PD_DSB_TMHM, 328) == 99 &&
              pd_ds_bag_most(&s, PD_DSB_TMHM, 420) == 0 && pd_ds_bag_most(&s, PD_DSB_KEY, 445) == 0, "how many a stack holds");
    CHECK(pd_ds_bag_set(&s, PD_DSB_MEDICINE, 0, 1000) != NULL, "past 999");
    CHECK(pd_ds_bag_set(&s, PD_DSB_KEY, 0, 0) != NULL && u16(key + 2) == 1, "a key item stays");
    CHECK(pd_ds_bag_set(&s, PD_DSB_MEDICINE, 0, 42) == NULL && u16(medicine + 2) == 42, "a count");
    CHECK(pd_ds_bag_set(&s, PD_DSB_MEDICINE, 0, 0) == NULL && u16(medicine) == 23 && u16(medicine + 4) == 0, "out, the next moves up");
    CHECK(u16(items) == 50 && u16(items + 2) == 3, "the other pockets untouched");

    // ADD AN ITEM: a new stack in the first free slot; Gen 4's TMs kept in item order.
    uint8_t* tms = s.general + 0x644 + (165 + 50) * 4;
    put16(tms, 330); put16(tms + 2, 2);
    CHECK(pd_ds_bag_add(&s, PD_DSB_MEDICINE, 17, 3) == NULL && u16(medicine + 4) == 17 && u16(medicine + 6) == 3, "added");
    CHECK(pd_ds_bag_add(&s, PD_DSB_MEDICINE, 17, 1) != NULL, "in the bag already");
    CHECK(pd_ds_bag_add(&s, PD_DSB_MEDICINE, 18, 0) != NULL && pd_ds_bag_add(&s, PD_DSB_MEDICINE, 18, 1000) != NULL, "how many");
    CHECK(pd_ds_bag_add(&s, PD_DSB_KEY, 450, 1) != NULL && pd_ds_bag_add(&s, PD_DSB_TMHM, 421, 1) != NULL, "no key items or HMs");
    CHECK(pd_ds_bag_add(&s, PD_DSB_TMHM, 328, 5) == NULL && u16(tms) == 328 && u16(tms + 4) == 330 && u16(tms + 6) == 2, "TMs in order");
    CHECK(pd_ds_bag_add_most(&s, PD_DSB_TMHM, 328) == 99 && pd_ds_bag_slots(&s, PD_DSB_MEDICINE) == 40, "a stack's most, a pocket's room");

    // A box's name: the games' charset, 1 to 8 characters, 0xFFFF after it.
    CHECK(pd_ds_rename_box(&s, 2, "DAISY") == NULL, "a box name");
    pd_ds_box_name(&s, 2, name, sizeof name);
    CHECK(!strcmp(name, "DAISY") && u16(s.pc + s.l.boxNames + 0x28 * 2 + 10) == 0xFFFF, "read back");
    CHECK(pd_ds_rename_box(&s, 2, "NINE CHARS") != NULL && pd_ds_rename_box(&s, 2, "   ") != NULL, "too long, blank");
    // A sort: by Pokédex number, the gaps closed.
    uint8_t r1[136], r2[136], r3[136];
    struct pd_box_mon m1 = gba_mon(150, 0x1111, 0, "MEWTWO"), m2 = gba_mon(1, 0x2222, 0, "BULBA"), m3 = gba_mon(25, 0x3333, 0, "ZAP");
    CHECK(!pd_ds_palpark_record_for(&s, &m1, 3, r1) && !pd_ds_palpark_record_for(&s, &m2, 3, r2) &&
              !pd_ds_palpark_record_for(&s, &m3, 3, r3), "sort records");
    pd_ds_put_record(&s, 6, 2, r1);
    pd_ds_put_record(&s, 6, 7, r2);
    pd_ds_put_record(&s, 6, 20, r3);
    pd_ds_sort_box(&s, 6, 0);
    struct pd_ds_mon sm;
    CHECK(pd_ds_box_mon(&s, 6, 0, &sm) && sm.species == 1 && pd_ds_box_mon(&s, 6, 1, &sm) && sm.species == 25 &&
              pd_ds_box_mon(&s, 6, 2, &sm) && sm.species == 150 && pd_ds_slot_empty(&s, 6, 3) && pd_ds_slot_empty(&s, 6, 20),
          "sorted by number");
    pd_ds_sort_box(&s, 6, 2);
    CHECK(pd_ds_box_mon(&s, 6, 0, &sm) && sm.pid == 0x2222 && pd_ds_box_mon(&s, 6, 2, &sm) && sm.pid == 0x3333, "sorted by name");

    // REGISTER: every Pokémon in the party and the PC caught in the Pokédex.
    int seen, caught, total;
    memset(s.general + s.l.dex + 0x04, 0, 0x80);
    pd_ds_dex_counts(&s, &seen, &caught, &total);
    CHECK(seen == 0 && caught == 0 && total == 493, "an empty Pokédex");
    CHECK(pd_ds_register_owned(&s) == pd_ds_party_count(&s) + 3, "the party and the box's three registered");
    pd_ds_dex_counts(&s, &seen, &caught, &total);
    CHECK(caught >= 3 && seen == caught, "counted");
    CHECK((s.general[s.l.dex + 0x04] & 1) && (s.general[s.l.dex + 0x04 + 149 / 8] >> (149 % 8) & 1), "BULBASAUR's and MEWTWO's bits");

    // ALL SEEN / ALL CAUGHT: the regional list only until the National Pokédex; a female-only species seen as female.
    static uint8_t ratio[650], regional[650];
    for (int sp = 1; sp < 650; sp++) ratio[sp] = 127;
    ratio[29] = 254;                    // NIDORAN♀
    regional[29] = regional[172] = 1;   // and PICHU
    memset(s.general + s.l.dex + 0x04, 0, 0x100);
    s.general[s.l.dex + 0x337] = 0;     // no National Pokédex
    pd_ds_mark_all_dex(&s, false, ratio, regional);
    pd_ds_dex_counts(&s, &seen, &caught, &total);
    CHECK(seen == 2 && caught == 0, "the regional two seen, none caught");
    CHECK((s.general[s.l.dex + 0x84 + 28 / 8] >> (28 % 8) & 1) && (s.general[s.l.dex + 0xC4 + 28 / 8] >> (28 % 8) & 1), "seen as female");
    s.general[s.l.dex + 0x337] = 1;
    pd_ds_mark_all_dex(&s, true, ratio, regional);
    pd_ds_dex_counts(&s, &seen, &caught, &total);
    CHECK(seen == 493 && caught == 493, "with the National Pokédex: all 493");

    // A Pokémon's page: the record rewritten (checksum, block order), a party one's level and stats again.
    struct pd_ds_species_data sd = { { 50, 60, 70, 80, 90, 100 }, 0 };
    struct pd_ds_mon pm;
    int sixes[6] = { 31, 31, 31, 31, 31, 31 }, evsIn[6] = { 252, 0, 0, 252, 6, 0 }, tooMany[6] = { 255, 255, 1, 0, 0, 0 };
    CHECK(pd_ds_set_ivs(&s, -1, 0, sixes, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.checksumOk && pm.ivs[5] == 31, "IVs");
    CHECK(pd_ds_set_evs(&s, -1, 0, evsIn, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.evs[3] == 252, "EVs");
    CHECK(pd_ds_set_evs(&s, -1, 0, tooMany, &sd) != NULL, "past 510");
    CHECK(pd_ds_set_level(&s, -1, 0, 50, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.level == 50 && pm.exp == pd_experience_tables[0][50],
          "level 50");
    CHECK(pd_ds_set_friendship(&s, -1, 0, 200, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.friendship == 200 && pm.level == 50, "friendship");
    CHECK(pd_ds_set_friendship(&s, -1, 0, 200, NULL) != NULL, "a party one needs its stats");
    CHECK(pd_ds_set_friendship(&s, 6, 0, 70, NULL) == NULL && pd_ds_box_mon(&s, 6, 0, &pm) && pm.friendship == 70 && pm.checksumOk, "a box one doesn't");
    // NATURE: Gen 4's personality anew, the gender, shininess and ability slot kept, the party fields re-encrypted.
    struct pd_ds_mon before;
    pd_ds_party_mon(&s, 0, &before);
    int otherNature = (before.nature + 7) % 25;
    CHECK(pd_ds_set_nature(&s, -1, 0, otherNature, 127, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.checksumOk &&
              pm.nature == otherNature && pm.pid != before.pid && (pm.pid & 1) == (before.pid & 1) &&
              ((pm.pid & 0xFF) < 127) == ((before.pid & 0xFF) < 127) && pm.level == 50 && pm.ivs[5] == 31 && pm.species == before.species,
          "a new nature");
    // GIVE / TAKE: one out of the bag, what it held back in.
    pd_ds_set_held_item(&s, -1, 0, 0, 0, PD_DSB_ITEMS, &sd); // nothing held to start
    int gi[8], gn[8], gk;
    CHECK(pd_ds_set_held_item(&s, -1, 0, 17, PD_DSB_MEDICINE, 0, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.heldItem == 17, "given");
    gk = pd_ds_bag_stacks(&s, PD_DSB_MEDICINE, gi, gn, 8);
    CHECK(gk == 2 && gi[1] == 17 && gn[1] == 2, "one out of the bag");
    CHECK(pd_ds_set_held_item(&s, -1, 0, 23, PD_DSB_MEDICINE, PD_DSB_MEDICINE, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.heldItem == 23,
          "swapped");
    gk = pd_ds_bag_stacks(&s, PD_DSB_MEDICINE, gi, gn, 8);
    CHECK(gk == 1 && gi[0] == 17 && gn[0] == 3, "the last one's stack gone, the old one back");
    CHECK(pd_ds_set_held_item(&s, -1, 0, 50, PD_DSB_ITEMS, PD_DSB_MEDICINE, &sd) == NULL, "an item from ITEMS");
    CHECK(pd_ds_set_held_item(&s, -1, 0, 999, PD_DSB_ITEMS, PD_DSB_ITEMS, &sd) != NULL && pd_ds_party_mon(&s, 0, &pm) && pm.heldItem == 50,
          "one the bag hasn't: nothing changes");
    CHECK(pd_ds_set_held_item(&s, -1, 0, 0, 0, PD_DSB_ITEMS, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.heldItem == 0, "taken");
    CHECK(pd_ds_set_held_item(&s, -1, 0, 420, PD_DSB_TMHM, 0, &sd) != NULL, "an HM isn't held");
    // NICKNAME: its own trainer's only, the nicknamed bit by the species' own name.
    pd_ds_party_mon(&s, 0, &pm);
    CHECK(!pd_ds_is_own(&s, &pm) && pd_ds_set_nickname(&s, -1, 0, "Daisy", "MEGANIUM", &sd) != NULL, "not its trainer's");
    memcpy(s.general + s.l.trainer, pm.logical + 96, 16); // the save's trainer made its OT
    for (int i = 0; i < 4; i++) s.general[s.l.trainer + 0x10 + i] = (uint8_t) (pm.otId >> (8 * i));
    CHECK(pd_ds_is_own(&s, &pm), "its trainer's now");
    CHECK(pd_ds_set_nickname(&s, -1, 0, "Daisy", "MEGANIUM", &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.checksumOk &&
              !strcmp(pm.nickname, "Daisy") && (u32(pm.logical + 32 + 0x10) >> 31) == 1 && pm.level == 50,
          "renamed");
    CHECK(pd_ds_set_nickname(&s, -1, 0, "MEGANIUM", "MEGANIUM", &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) &&
              (u32(pm.logical + 32 + 0x10) >> 31) == 0 && !strcmp(pm.nickname, "MEGANIUM"),
          "its own name clears the bit");
    CHECK(pd_ds_set_nickname(&s, -1, 0, "ABCDEFGHIJK", "MEGANIUM", &sd) != NULL, "too long");
    CHECK(pd_ds_set_nickname(&s, -1, 0, "  ", "MEGANIUM", &sd) != NULL, "blank");
    // MOVES: a kept move keeps its PP and PP Ups, a new one gets the move's PP; one it can't learn is refused.
    pd_ds_party_mon(&s, 0, &pm);
    int keepMove = pm.moves[0], keepPp = pm.pp[0], keepUps = pm.ppBonuses & 3;
    const uint16_t learn[2] = { 89, 15 };
    const int newMoves[2] = { 89, keepMove }, newPp[2] = { 10, 35 };
    CHECK(pd_ds_set_moves(&s, -1, 0, newMoves, 2, learn, 2, newPp, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.checksumOk &&
              pm.moves[0] == 89 && pm.pp[0] == 10 && pm.moves[1] == keepMove && pm.pp[1] == keepPp &&
              ((pm.ppBonuses >> 2) & 3) == keepUps && !pm.moves[2] && !pm.moves[3] && pm.level == 50,
          "moves set");
    const int badMoves[1] = { 57 }, badPp[1] = { 15 };
    CHECK(pd_ds_set_moves(&s, -1, 0, badMoves, 1, learn, 2, badPp, &sd) != NULL, "one it can't learn");
    const int twice[2] = { 89, 89 };
    CHECK(pd_ds_set_moves(&s, -1, 0, twice, 2, learn, 2, newPp, &sd) != NULL, "none twice");
    // GENDER / SHINY / ABILITY: a new personality keeping the nature and the rest.
    pd_ds_party_mon(&s, 0, &pm);
    int nat0 = pm.nature;
    const int abil[2] = { 65, 0 }; // one ability
    CHECK(pd_ds_reroll(&s, -1, 0, -1, 1, -1, -1, 127, abil, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && pm.checksumOk &&
              pd_save_is_shiny(pm.pid, pm.otId) && pm.nature == nat0 && pm.level == 50,
          "made shiny");
    int g0 = (pm.pid & 0xFF) < 127;
    CHECK(pd_ds_reroll(&s, -1, 0, -1, -1, !g0, -1, 127, abil, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) &&
              ((pm.pid & 0xFF) < 127) == !g0 && pm.gender == !g0 && pd_save_is_shiny(pm.pid, pm.otId) && pm.nature == nat0,
          "the other gender, still shiny");
    CHECK(pd_ds_reroll(&s, -1, 0, -1, -1, 1, -1, 0, abil, &sd) != NULL, "a male-only species stays male");
    const int two[2] = { pm.ability, pm.ability + 1 };
    CHECK(pd_ds_reroll(&s, -1, 0, -1, -1, -1, 1, 127, two, &sd) == NULL && pd_ds_party_mon(&s, 0, &pm) && (pm.pid & 1) == 1 &&
              pm.ability == two[1] && pm.nature == nat0,
          "the second ability");
}

// A party Pokémon's current / most HP (its party fields, encrypted with its personality).
static int party_hp(const struct pd_ds_save* s, int slot, bool most) {
    const uint8_t* p = s->general + s->l.partyMons + slot * 236;
    uint8_t tail[100];
    memcpy(tail, p + 136, 100);
    crypt(tail, 100, u32(p));
    return u16(tail + (most ? 8 : 6));
}

// TRADE between two HeartGold saves: a swap of party leads, a send from a box into the other party's end, a trade
// evolution (its item spent, renamed, registered), and what's refused.
static void trades(void) {
    static uint8_t ia[0x80000], ib[0x80000];
    struct pd_ds_save a, b;
    hgss(&a, ia, PD_DS_HGSS);
    hgss(&b, ib, PD_DS_HGSS);
    uint8_t p1[136], p2[136], p3[136], q1[136];
    struct pd_box_mon g1 = gba_mon(25, 0x12345678, 0, "PIKACHU"), g2 = gba_mon(25, 0x2468ACE0, 0, "SPARKY"),
                      g3 = gba_mon(64, 0x11111111, 0, "KADABRA"), g4 = gba_mon(25, 0x13579BDF, 0, "ZAP");
    CHECK(!pd_ds_palpark_record_for(&a, &g1, 3, p1) && !pd_ds_palpark_record_for(&a, &g2, 3, p2) && !pd_ds_palpark_record_for(&a, &g3, 3, p3) &&
              !pd_ds_palpark_record_for(&b, &g4, 3, q1),
          "records");
    put_party(&a, 0, p1, 30);
    put_party(&a, 1, p2, 30);
    put32(a.general + a.l.party + 4, 2);
    put_party(&b, 0, q1, 25);
    put32(b.general + b.l.party + 4, 1);
    CHECK(pd_ds_trade(&a, -1, 0, &b, -1, 0, NULL, NULL) != NULL, "B's last Pokémon stays");
    CHECK(!pd_ds_put_record(&a, 0, 0, p3), "a KADABRA in A's box");
    struct pd_ds_arrival evo = { 65, false, 0, 63, "ALAKAZAM", { { 55, 50, 45, 120, 135, 95 }, 3 }, true };
    CHECK(pd_ds_trade(&a, 0, 0, &b, -1, 1, NULL, &evo) == NULL, "a box Pokémon to the other party's end");
    struct pd_ds_mon m;
    CHECK(pd_ds_party_count(&b) == 2 && pd_ds_party_mon(&b, 1, &m) && m.checksumOk && m.species == 65 && !strcmp(m.nickname, "ALAKAZAM") &&
              party_hp(&b, 1, false) > 0 && party_hp(&b, 1, false) == party_hp(&b, 1, true),
          "it evolved, renamed, at full HP");
    CHECK(pd_ds_slot_empty(&a, 0, 0), "its box slot emptied");
    bool seen, caught;
    pd_ds_dex_has(&b, 64, &seen, &caught);
    CHECK(seen && caught, "registered as it came");
    pd_ds_dex_has(&b, 65, &seen, &caught);
    CHECK(seen && caught, "and as it evolved");
    // A swap of party leads: their party fields go with them.
    struct pd_ds_mon a0, b0;
    pd_ds_party_mon(&a, 0, &a0);
    pd_ds_party_mon(&b, 0, &b0);
    CHECK(pd_ds_trade(&a, -1, 0, &b, -1, 0, NULL, NULL) == NULL, "a swap");
    CHECK(pd_ds_party_mon(&a, 0, &m) && m.pid == b0.pid && party_hp(&a, 0, false) == 25 && pd_ds_party_mon(&b, 0, &m) && m.pid == a0.pid &&
              party_hp(&b, 0, false) == 30,
          "swapped with their HP");
    // Refused, nothing changed: mail into the PC, both places empty.
    CHECK(pd_ds_trade(&a, 0, 1, &b, 0, 1, NULL, NULL) != NULL, "nothing to trade");
    uint8_t before[0x80000];
    memcpy(before, ib, sizeof before);
    struct pd_ds_mon mail;
    pd_ds_party_mon(&b, 1, &mail);
    put16(mail.logical + 2, 137);
    uint8_t mailRec[136];
    encode4(mail.pid, mail.logical, mailRec);
    memcpy(b.general + b.l.partyMons + 236, mailRec, 136);
    memcpy(before, ib, sizeof before);
    CHECK(pd_ds_trade(&a, 0, 2, &b, -1, 1, NULL, NULL) != NULL && !memcmp(before, ib, sizeof before), "mail stays out of the PC");
}

// Platinum's and Diamond / Pearl's save file (pokeplatinum's savedata.c, pokediamond's save.c): two copies of two blocks, each
// picked on its own by the global count and then its own, and written into the copies not loaded with every count one up.
static uint16_t crc(const uint8_t* b, int len) {
    uint16_t c = 0xFFFF;
    for (int i = 0; i < len; i++) {
        c ^= (uint16_t) (b[i] << 8);
        for (int k = 0; k < 8; k++) c = (uint16_t) (c & 0x8000 ? c << 1 ^ 0x1021 : c << 1);
    }
    return c;
}
static void footer(uint8_t* block, int size, uint32_t global, uint32_t count, int id) {
    uint8_t* f = block + size - 20;
    put32(f, global), put32(f + 4, count), put32(f + 8, (uint32_t) size), put32(f + 12, 0x20060623);
    f[16] = (uint8_t) id, f[17] = 0;
    put16(f + 18, crc(block, size - 20));
}
static void sinnoh_file(int general, int pc, enum pd_ds_kind kind) {
    static uint8_t image[0x80000], was[0x80000];
    struct pd_ds_save s;
    memset(image, 0xFF, sizeof image);
    memset(image, 0, (size_t) (general + pc));
    memset(image + 0x40000, 0, (size_t) (general + pc));
    // The first copies are save 7 (block counts 3 and 2); the second general is save 8's, the PC's second an older one.
    footer(image, general, 7, 3, 0);
    footer(image + general, pc, 8, 2, 1);
    image[0x40000 + 0x500] = 0x5A;
    footer(image + 0x40000, general, 8, 4, 0);
    footer(image + 0x40000 + general, pc, 6, 9, 1); // more saves of this block, but of an older save
    memcpy(was, image, sizeof was);
    const char* why = pd_ds_open(&s, image, sizeof image);
    CHECK(!why, why ? why : "opens");
    if (why) return;
    CHECK(s.l.kind == kind && s.half == 1 && s.pcHalf == 0 && s.counter == 8 && s.general[0x500] == 0x5A, "the copies the game loads");
    uint8_t* out = NULL;
    size_t len = 0;
    CHECK(!pd_ds_build(&s, &out, &len) && len == sizeof image, "builds");
    CHECK(!memcmp(out + 0x40000, was + 0x40000, (size_t) general) && !memcmp(out + general, was + general, (size_t) pc), "what was loaded stays");
    CHECK(u32(out + general - 20) == 9 && u32(out + general - 16) == 5, "the general block: save 9, its fifth");
    CHECK(u32(out + 0x40000 + general + pc - 20) == 9 && u32(out + 0x40000 + general + pc - 16) == 3, "the PC block: save 9, its third");
    struct pd_ds_save again;
    CHECK(!pd_ds_open(&again, out, len) && again.half == 0 && again.pcHalf == 1 && again.counter == 9, "the game loads what was written");
    pd_ds_close(&again);
    free(out);
    pd_ds_close(&s);
    // Its two newest blocks of two different saves: the game calls that damaged.
    footer(image, general, 9, 5, 0);
    CHECK(pd_ds_open(&s, image, sizeof image) != NULL, "blocks of two saves are refused");
    // 0 comes after 0xFFFFFFFF.
    footer(image, general, 0, 5, 0), footer(image + general, pc, 0, 5, 1);
    footer(image + 0x40000, general, 0xFFFFFFFF, 4, 0), footer(image + 0x40000 + general, pc, 0xFFFFFFFF, 4, 1);
    CHECK(!pd_ds_open(&s, image, sizeof image) && s.half == 0 && s.pcHalf == 0, "the count wraps");
    pd_ds_close(&s);
}

int main(void) {
    sinnoh_file(0xCF2C, 0x121E4, PD_DS_PLATINUM);
    sinnoh_file(0xC100, 0x121E0, PD_DS_DP);
    trades();
    pal_park();
    live_moves();
    editor_moves();
    pokedex();
    gen4_data();
    if (failures) {
        printf("%d failure(s)\n", failures);
        return 1;
    }
    printf("ds tools: ok\n");
    return 0;
}
