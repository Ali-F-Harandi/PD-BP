// pd_ds_save.c's PAL PARK / POKé TRANSFER records and the DS companion's live PC moves, against the app's PalPark.kt,
// PokeTransfer.kt and the PC's rules, on a save image built here (no ROM, no fixture). make test-ds-tools.
#include "../core/pd_ds_save.h"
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

int main(void) {
    pal_park();
    live_moves();
    pokedex();
    gen4_data();
    if (failures) {
        printf("%d failure(s)\n", failures);
        return 1;
    }
    printf("ds tools: ok\n");
    return 0;
}
