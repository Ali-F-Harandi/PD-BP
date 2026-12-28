/* SAVE GAME (game_save.h): GameSave.kt, GameSaveAction.kt and the two GbBoxMoves.saveGame in C - keep them in step. GPL-3.0. */
#include "game_save.h"
#include "field_items.h"

#include "../shared/src/commonMain/cpp/pk_call.h"
#include "../shared/src/commonMain/cpp/pk_rom_touch.h"
#include <mgba/core/core.h>
#include <string.h>
#ifndef PD_ARMGBA /* the libretro GBA core has no Game Boy side */
#include "gb_field.h"
#include "../shared/src/commonMain/cpp/pk_gb_field.h"
#include <mgba/internal/gb/gb.h>
#endif

#define GBA_ROM 0x08000000u
#define VAR_RESULT 0x800D
#define SAVE_AFTER_PC_MIN 20
#define SAVE_AFTER_PC_MAX 40
/* GameSaveAction.kt's: A for 5 frames of every 8 (shorter presses are missed while the games print their text). */
#define PRESS_EVERY 8
#define PRESS_HELD 5
#define FIRST_PRESS 8
#define START_WAIT 30
#define LIMIT 1800

static uint32_t le32(const uint8_t *p) { return (uint32_t)p[0] | (uint32_t)p[1] << 8 | (uint32_t)p[2] << 16 | (uint32_t)p[3] << 24; }
static uint16_t le16(const uint8_t *p) { return (uint16_t)(p[0] | p[1] << 8); }
static const uint8_t *rom_at(const struct pd_game *g, uint32_t off, size_t n) {
  if (!g->rom || off > g->romSize || n > g->romSize - off)
    return NULL;
  pk_rom_touch(g->rom + off, n);
  return g->rom + off;
}

/* ---- GBA ---- */
static bool bl(const uint8_t *b, int i) { return (le16(b + 2 * i) & 0xF800) == 0xF000 && (le16(b + 2 * i + 2) & 0xF800) == 0xF800; }

/* SaveGame / Field_AskSaveTheGame: the save dialog set up, then CreateTask(Task_SaveDialog, 0x50) and nothing after it
 * (GameSave.kt's saveSpecial). FireRed's sets up its help text first; the newer compilers' fold the setting up in. */
static bool save_special(const uint8_t *b) {
  int i = 3;
  if (le16(b) != 0xB500 || !bl(b, 1))
    return false;
  if (le16(b + 2 * i) == 0x200C) {
    if (!bl(b, i + 1) || !bl(b, i + 3))
      return false;
    i += 5;
  }
  bool priority = false;
  for (; i < 14 && !bl(b, i); i++) {
    const uint16_t op = le16(b + 2 * i), kind = op & 0xF800;
    if (op == 0x2150)
      priority = true;
    else if (kind != 0x4800 && kind != 0x2000 && kind != 0x6000 && kind != 0x7000)
      return false; /* nothing but ldr =, movs, str and strb on the way */
  }
  return priority && i < 14 && le16(b + 2 * i + 4) == 0xBC01 && le16(b + 2 * i + 6) == 0x4700;
}

/* The byte `ldr rN, =flag; ldrb r0, [rN, #i]; bx lr` reads. */
static uint32_t lock_flag(const struct pd_game *g) {
  const uint32_t fn = g->cfg->fieldLocked & ~1u;
  const uint8_t *b = fn >= GBA_ROM ? rom_at(g, fn - GBA_ROM, 6) : NULL;
  if (!b || (le16(b) & 0xF800) != 0x4800 || (le16(b + 2) & 0xF800) != 0x7800 || (le16(b + 2) & 7) || le16(b + 4) != 0x4770 ||
      (le16(b) >> 8 & 7) != (le16(b + 2) >> 3 & 7))
    return 0;
  const uint8_t *pool = rom_at(g, ((fn + 4) & ~3u) + 4u * b[0] - GBA_ROM, 4);
  const uint32_t flag = pool ? le32(pool) + (le16(b + 2) >> 6 & 31) : 0;
  return (flag >= 0x02000000u && flag < 0x02040000u) || (flag >= 0x03000000u && flag < 0x03008000u) ? flag : 0;
}

/* A build the companion knows for sure: not a guess, not the player's pick. A Japanese cart's save isn't read. */
static bool known_gba(const struct pd_game *g) { return g->language != 'J' && !g->guessed && !g->picked && !g->kitMap; }

static void setup_gba(struct game_save *s, const struct pd_game *g) {
  if (!known_gba(g) || !pc_supported(g->cfg, g->rom, g->romSize))
    return;
  s->fireRed = g->kind == PD_GAME_FIRERED;
  s->lockFlag = lock_flag(g);
  /* SaveGame is 33 past the PC's in gSpecials in the original games and most hacks; a few moved it a little. */
  int found = 0;
  for (int n = g->cfg->pcSpecial + SAVE_AFTER_PC_MIN; n <= g->cfg->pcSpecial + SAVE_AFTER_PC_MAX; n++) {
    const uint8_t *entry = rom_at(g, g->cfg->pcSpecials + 4u * (uint32_t)n - GBA_ROM, 4);
    const uint32_t fn = entry ? le32(entry) : 0;
    const uint8_t *code = (fn & 1) && fn > GBA_ROM ? rom_at(g, (fn & ~1u) - GBA_ROM, 40) : NULL;
    if (code && save_special(code)) {
      s->special = n;
      found++;
    }
  }
  s->ok = s->lockFlag && found == 1;
}

/* Whether no_save_map's maps are the running game's: the originals, and the hacks that keep their world. */
static bool original_maps(const struct pd_game *g) {
  switch (g->guide) {
  case PD_GUIDE_FIRERED: case PD_GUIDE_LEAFGREEN: case PD_GUIDE_ROCKET_EDITION: case PD_GUIDE_LETS_GO: return true;
  case PD_GUIDE_GLAZED: case PD_GUIDE_SOULGOLD: case PD_GUIDE_HEART_AND_SOUL: case PD_GUIDE_LAZARUS: case PD_GUIDE_MARIOMON:
  case PD_GUIDE_DREAMSTONE: return false;
  /* Light Platinum and the other Ruby / Sapphire hacks have worlds of their own. */
  default: return g->kind == PD_GAME_EMERALD && (memcmp(g->code, "AX", 2) || g->guide == PD_GUIDE_RUBY || g->guide == PD_GUIDE_SAPPHIRE);
  }
}

/* FLAG_SYS_SAFARI_MODE, by its distance from FLAG_SYS_POKEDEX_GET (a hack with more flags moves both). */
static bool in_safari_zone(struct mCore *core, const struct pd_config *cfg, uint32_t block1, bool fireRed) {
  if (!cfg->pokedexFlag)
    return false;
  const uint32_t flag = (uint32_t)(cfg->pokedexFlag + (fireRed ? -0x29 : 0x2B));
  return core->busRead8(core, block1 + cfg->cardFlagsOff + flag / 8) >> (flag % 8) & 1;
}

/* Where the games' START menu has no SAVE (GameSave.kt's gen3NoSaveMap). */
static bool no_save_map(bool fireRed, int group, int num) {
  if (fireRed)
    return (group == 0 && num <= 4) || (group == 1 && num >= 63 && num <= 71);
  if (group == 25)
    return (num >= 24 && num <= 27) || (num >= 44 && num <= 60);
  return group == 26 && (num <= 3 || (num >= 11 && num <= 13) || num == 15 || num == 26 || num == 27 || (num >= 35 && num <= 39));
}

#define SECTOR 0x1000
#define SECTORS 14
/* A section's checksum: its words summed, the halves added. How many are summed differs by section and by hack, so any
 * length that gives the stored one will do. */
static bool section_whole(const uint8_t *p) {
  const uint16_t want = le16(p + 0xFF6);
  uint32_t sum = 0;
  for (int o = 0; o < 0xFF4; o += 4) {
    sum += le32(p + o);
    if ((uint16_t)((sum >> 16) + sum) == want)
      return true;
  }
  return false;
}
/* A section's number. Platinum Emerald sets the top bit. */
static int section_id(const uint8_t *p) { return le16(p + 0xFF4) & 0x7FFF; }

/* The player's number at the start of a SaveBlock2: 0xA in, a few bytes later where the game packs its save (Monomyth). */
static bool holds_trainer(const uint8_t *p, const uint8_t id[4]) {
  for (int o = 0xA; o <= 0x14; o += 2)
    if (!memcmp(p + o, id, 4))
      return true;
  return false;
}

/* Whether the save the game would load is the player's of [id] (playerTrainerId, 4 bytes): the newest whole one's SaveBlock2
 * (section 0). A save is the sections of one signature and one count, in whatever order: the hacks' have 14 to 28 of them
 * and signatures of their own (Unbound, GS Chronicles, SoulGold 1.2.1). Two of one count (Journey's own second copy): either.
 * [slots]: only the originals' two slots of 14, each on its own. Sets [found] when one of the saves has every checksum right. */
static bool newest_is(const uint8_t *sram, int sectors, const uint8_t id[4], bool slots, bool *found) {
  const uint8_t *newest = NULL;
  bool newestWhole = false, theirs = false;
  for (int i = 0; i < sectors; i++) {
    const uint8_t *p = sram + i * SECTOR;
    const uint32_t signature = le32(p + 0xFF8), count = le32(p + 0xFFC);
    if (!signature || signature == 0xFFFFFFFFu || section_id(p) || !section_whole(p))
      continue;
    uint32_t there = 0, whole = 0;
    for (int k = 0; k < sectors; k++) {
      const uint8_t *q = sram + k * SECTOR;
      if (slots && k / SECTORS != i / SECTORS)
        continue;
      if (le32(q + 0xFF8) != signature || le32(q + 0xFFC) != count || section_id(q) >= SECTORS)
        continue;
      there |= 1u << section_id(q);
      if (section_whole(q))
        whole |= 1u << section_id(q);
    }
    if (there != (1u << SECTORS) - 1)
      continue;
    const bool all = whole == there;
    /* One whose checksums all hold first, then the games' own rule, the counter's wrap included: 0 is newer than FFFFFFFF. */
    const int32_t newer = newest ? (int32_t)(count - le32(newest + 0xFFC)) : 1;
    if (!newest || (all && !newestWhole) || (all == newestWhole && newer > 0)) {
      newest = p;
      newestWhole = all;
      theirs = holds_trainer(p, id);
    } else if (all == newestWhole && !newer)
      theirs |= holds_trainer(p, id);
  }
  *found = newestWhole;
  return theirs;
}
/* The two slots first: what's past them can be an older game's leftovers that fit a slot's own (a Ruby cart's did). */
static bool same_trainer(const uint8_t *sram, size_t len, const uint8_t id[4]) {
  const int sectors = sram ? (int)(len / SECTOR < 32 ? len / SECTOR : 32) : 0;
  bool found = false;
  const bool theirs = newest_is(sram, sectors < 2 * SECTORS ? sectors : 2 * SECTORS, id, true, &found);
  return found ? theirs : newest_is(sram, sectors, id, false, &found);
}

static uint32_t block(struct mCore *core, const struct pd_config *cfg, uint32_t ptr) {
  const uint32_t at = cfg->staticSaveBlocks ? ptr : core->busRead32(core, ptr);
  return at >= 0x02000000u && at < 0x02040000u ? at : 0;
}

static enum game_save_result start_gba(struct game_save *s, struct mCore *core, const struct pd_game *g, const uint8_t *sram,
                                       size_t len) {
  const struct pd_config *cfg = g->cfg;
  if (core->busRead8(core, s->lockFlag))
    return GAME_SAVE_NOT_NOW;
  const uint32_t one = block(core, cfg, cfg->saveBlock1Ptr), two = block(core, cfg, cfg->saveBlock2Ptr);
  if (!one || !two)
    return GAME_SAVE_FAILED;
  if (original_maps(g) && no_save_map(s->fireRed, core->busRead8(core, one + 4), core->busRead8(core, one + 5)))
    return GAME_SAVE_NOT_HERE;
  if (in_safari_zone(core, cfg, one, s->fireRed))
    return GAME_SAVE_NOT_HERE;
  uint8_t id[4];
  for (uint32_t i = 0; i < 4; i++)
    id[i] = (uint8_t)core->busRead8(core, two + 0xA + i);
  /* Ruby / Sapphire's "there is a different game file" starts on YES: never let the A presses reach it. */
  if (!same_trainer(sram, len, id))
    return GAME_SAVE_OTHER;
  /* lockall; special SaveGame; waitstate; releaseall; end */
  const uint8_t script[7] = {0x69, 0x25, (uint8_t)s->special, (uint8_t)(s->special >> 8), 0x27, 0x6B, 0x02};
  for (uint32_t i = 0; i < 7; i++)
    core->busWrite8(core, cfg->pcScript + i, script[i]);
  for (uint32_t i = 0; i < 7; i++)
    if (core->busRead8(core, cfg->pcScript + i) != script[i])
      return GAME_SAVE_FAILED;
  const uint32_t args[4] = {cfg->pcScript, 0, 0, 0};
  if (!pk_call(core, cfg->pcSetupScript, args, NULL))
    return GAME_SAVE_FAILED;
  s->active = true;
  s->seen = false;
  s->frame = 0;
  return GAME_SAVE_RUNNING;
}

enum game_save_result game_save_frame(struct game_save *s, struct mCore *core, const struct pd_game *g, bool *pressA) {
  *pressA = false;
  if (!s->active)
    return GAME_SAVE_FAILED;
  if (core->busRead8(core, s->lockFlag)) {
    s->seen = true;
    if (s->frame >= LIMIT) {
      s->active = false;
      return GAME_SAVE_FAILED;
    }
    *pressA = s->frame >= FIRST_PRESS && s->frame % PRESS_EVERY < PRESS_HELD;
    s->frame++;
    return GAME_SAVE_RUNNING;
  }
  /* The script starts on the next pass of the game's own loop. */
  if (!s->seen) {
    if (s->frame++ < START_WAIT)
      return GAME_SAVE_RUNNING;
    s->active = false;
    return GAME_SAVE_FAILED;
  }
  /* The field is free again, and not one press more: what the game answered, once its code can be called. */
  if (!pk_call_safe(core)) {
    if (s->frame++ < LIMIT + START_WAIT)
      return GAME_SAVE_RUNNING;
    s->active = false;
    return GAME_SAVE_FAILED;
  }
  s->active = false;
  const uint32_t args[4] = {VAR_RESULT, 0, 0, 0};
  uint32_t r = 0;
  return pk_call(core, g->cfg->fieldVarGet, args, &r) && (r & 0xFFFF) ? GAME_SAVE_SHOWN : GAME_SAVE_FAILED;
}

/* ---- Game Boy ---- */
#ifndef PD_ARMGBA
struct gb_sig { uint32_t off; uint8_t len, bytes[14]; };
#define AT(bank, addr) ((uint32_t)(bank) * 0x4000 + ((addr) - 0x4000))
#define W1(addr) (0x10000u | (addr))

/* Gen 2 (Gen2BoxCalls and GbField.CrystalEngine's own "free"): the English and the European carts. */
struct gb_save_calls {
  uint32_t at;          /* HandleMap, BANK << 16 | address: the overworld loop */
  uint16_t saveGame;    /* SaveGameData, bank 5 */
  uint32_t playerId, script, event, battle, queue, status2, link;
  struct gb_sig sig[2]; /* HandleMap, SaveGameData */
};
#define CRYSTAL .at = 0x256773, .playerId = W1(0xD47B), .script = W1(0xD438), .event = W1(0xD433), .battle = W1(0xD22D), \
  .queue = W1(0xD45C), .status2 = W1(0xD84D), .link = 0xC2DC
#define GOLD .at = 0x2566B8, .playerId = W1(0xD1A1), .script = W1(0xD15F), .event = W1(0xD15A), .battle = W1(0xD116), \
  .queue = W1(0xD183), .status2 = W1(0xD572), .link = W1(0xD042)
/* The two hacks on Crystal's engine keep its overworld loop and routines, their RAM 0xB further on. */
#define CRYSTAL_HACK .playerId = W1(0xD486), .script = W1(0xD443), .event = W1(0xD43E), .battle = W1(0xD238), \
  .queue = W1(0xD467), .link = 0xC2DC
static const struct gb_save_calls GEN2[] = {
    {CRYSTAL, .saveGame = 0x4B85, .sig = {{AT(0x25, 0x6773), 9, {0xCD, 0xB0, 0x67, 0xCD, 0xC1, 0x67, 0x3E, 0x25, 0x21}},
                                          {AT(5, 0x4B85), 4, {0xCD, 0x10, 0x4C, 0xC9}}}},
    {GOLD, .saveGame = 0x4C23, .sig = {{AT(0x25, 0x66B8), 9, {0xCD, 0xF5, 0x66, 0xCD, 0x06, 0x67, 0x3E, 0x25, 0x21}},
                                       {AT(5, 0x4C23), 4, {0xCD, 0xCC, 0x4C, 0xC9}}}},
    {GOLD, .saveGame = 0x4C20, .sig = {{AT(0x25, 0x66B8), 9, {0xCD, 0xF5, 0x66, 0xCD, 0x06, 0x67, 0x3E, 0x25, 0x21}},
                                       {AT(5, 0x4C20), 4, {0xCD, 0xC9, 0x4C, 0xC9}}}},
    /* Crystal Legacy v1.3.1: the second of the two saves in the bank, the one that marks the game as saved */
    {CRYSTAL_HACK, .at = 0x256773, .status2 = W1(0xD858), .saveGame = 0x4A7A,
     .sig = {{AT(0x25, 0x6773), 12, {0xCD, 0xB0, 0x67, 0xCD, 0xC1, 0x67, 0x3E, 0x25, 0x21, 0x67, 0x7E, 0xCF}},
             {AT(5, 0x4A7A), 11, {0x3E, 0x01, 0xEA, 0xCD, 0xCF, 0x3E, 0x05, 0x21, 0x56, 0x40, 0xCF}}}},
    /* Ambrosia v3.2.0 to v3.2.2 */
    {CRYSTAL_HACK, .at = 0x254F61, .status2 = W1(0xD83F), .saveGame = 0x4BB1,
     .sig = {{AT(0x25, 0x4F61), 9, {0xCD, 0xA5, 0x4F, 0xCD, 0xBF, 0x4F, 0xCD, 0x0E, 0x67}},
             {AT(5, 0x4BB1), 14, {0x3E, 0x01, 0xEA, 0xCD, 0xCF, 0x3E, 0x05, 0x21, 0x50, 0x40, 0xCF, 0xCD, 0x7A, 0x4D}}}},
};

/* SaveGameData in bank 0x1C, the only code of its shape there (Gen1BoxCalls.saveGameData): 0 = not there exactly once. */
static uint16_t gen1_save_data(const struct pd_game *g) {
  const uint8_t *b = rom_at(g, 0x1C * 0x4000, 0x4000);
  uint16_t found = 0;
  for (int o = 0; b && o <= 0x4000 - 14; o++)
    if (b[o] == 0x3E && b[o + 1] == 2 && b[o + 2] == 0xEA && b[o + 5] == 0xCD && b[o + 8] == 0xCD && b[o + 11] == 0xC3) {
      if (found)
        return 0;
      found = (uint16_t)(0x4000 + o);
    }
  return found;
}

static void setup_gb(struct game_save *s, const struct pd_game *g) {
  if (g->language == 'J' || g->guessed || g->picked || g->kitMap)
    return;
  for (size_t i = 0; i < sizeof GEN2 / sizeof *GEN2 && !s->gb2; i++) {
    bool same = true;
    for (int k = 0; k < 2 && same; k++) {
      const uint8_t *p = rom_at(g, GEN2[i].sig[k].off, GEN2[i].sig[k].len);
      same = p && !memcmp(p, GEN2[i].sig[k].bytes, GEN2[i].sig[k].len);
    }
    if (same)
      s->gb2 = &GEN2[i];
  }
  const struct gb_field *f = gb_field_save_find(g->rom, g->romSize);
  if (s->gb2 || !gb_field_gen1(f)) {
    s->ok = s->gb2 != NULL;
    return;
  }
  s->gb1 = f;
  /* Bankswitch's closing `ret`: a call that does nothing. */
  const uint16_t bank = gb_field_gen1(f)->bankswitch;
  const uint8_t *home = rom_at(g, bank, 0x20);
  const uint8_t *ret = home ? memchr(home, 0xC9, 0x20) : NULL;
  s->gb1Ret = ret ? (uint16_t)(bank + (ret - home)) : 0;
  s->gb1Save = gen1_save_data(g);
  s->ok = s->gb1Ret && s->gb1Save;
}

static bool wram(struct mCore *core, uint32_t a, uint8_t *out, size_t n) {
  struct GB *gb = core->board;
  const uint32_t bank = a >> 16, addr = a & 0xFFFF;
  if (!gb->memory.wram || (bank && (bank > 7 || addr < 0xD000 || addr + n > 0xE000)))
    return false;
  if (bank)
    memcpy(out, gb->memory.wram + bank * 0x1000 + addr - 0xD000, n);
  else
    for (size_t i = 0; i < n; i++)
      out[i] = (uint8_t)core->busRead8(core, a + (uint32_t)i);
  return true;
}
static int u8(struct mCore *core, uint32_t a) {
  uint8_t v = 0xFF; /* unreadable is never "free" */
  wram(core, a, &v, 1);
  return v;
}
/* Whether the two bytes at [ram] are what the cart's save memory has in bank 1 at [saved] (A000-BFFF). */
static bool same_player(struct mCore *core, uint32_t ram, uint16_t saved) {
  struct GB *gb = core->board;
  uint8_t id[2];
  return gb->memory.sram && gb->sramSize >= 0x4000 && wram(core, ram, id, 2) &&
         !memcmp(id, gb->memory.sram + 0x2000 + (saved - 0xA000), 2);
}
/* Lets the call before finish: the loop coming by again means it has returned. */
static bool settle(struct mCore *core, uint32_t at, uint16_t ret, int tries) {
  while (tries-- > 0)
    if (pk_gb_call_at(core, at, ret, 0, 0, 0, 2))
      return true;
  return false;
}

static enum game_save_result start_gb2(const struct gb_save_calls *c, struct mCore *core) {
  struct GB *gb = core->board;
  if (u8(core, c->battle))
    return GAME_SAVE_IN_BATTLE;
  /* wMapStatus, right before wMapEventStatus: 2 only while the loop runs the map. The contest's START menu has no SAVE. */
  if (u8(core, c->event - 1) != 2 || u8(core, c->script) || u8(core, c->event) || u8(core, c->queue) ||
      (u8(core, c->status2) & 4) || u8(core, c->link))
    return GAME_SAVE_NOT_NOW;
#define MINE() (gb->memory.sram && gb->sramSize >= 0x4000 && gb->memory.sram[0x2008] == 99 && same_player(core, c->playerId, 0xA009))
  if (!MINE())
    return GAME_SAVE_OTHER;
  if (!pk_gb_call_at(core, c->at, 0x0008, 5, 0, c->saveGame, 2)) /* FarCall_hl */
    return GAME_SAVE_NOT_NOW;
  return settle(core, c->at, 0x0015, 40) && MINE() ? GAME_SAVE_SAVED : GAME_SAVE_FAILED;
#undef MINE
}

static enum game_save_result start_gb1(const struct game_save *s, struct mCore *core, bool busy) {
  const struct gb_field *f = s->gb1;
  const struct gb_field_gen1 *a = gb_field_gen1(f);
  if (u8(core, a->inBattle))
    return GAME_SAVE_IN_BATTLE;
  if (busy || !gb_field_free(core, f))
    return GAME_SAVE_NOT_NOW;
  /* The link rooms: the save would put the player back in one, alone. */
  if (u8(core, a->curMap) == 0xEF || u8(core, a->curMap) == 0xF0)
    return GAME_SAVE_NOT_HERE;
  /* Its copy in the save: A605, with whatever the game put before it (Yellow Legacy's bigger bag). */
  const uint32_t id = a->playerId;
  const uint16_t saved = (uint16_t)(0xA605 + (id - a->partyCount - 0x1F6));
  if (!same_player(core, id, saved))
    return GAME_SAVE_OTHER;
  if (!pk_gb_call_at(core, a->loop, a->bankswitch, 0, 0x1C, s->gb1Save, 2))
    return GAME_SAVE_NOT_NOW;
  return settle(core, a->loop, s->gb1Ret, 160) && same_player(core, id, saved) ? GAME_SAVE_SAVED : GAME_SAVE_FAILED;
}

#endif

/* ---- both ---- */
void game_save_setup(struct game_save *s, const struct pd_game *g) {
  memset(s, 0, sizeof *s);
  if (!g->rom || !g->cfg || g->blocked)
    return;
  if (g->kind != PD_GAME_GB)
    setup_gba(s, g);
#ifndef PD_ARMGBA
  else
    setup_gb(s, g);
#endif
}

enum game_save_result game_save_start(struct game_save *s, struct mCore *core, const struct pd_game *g,
                                      const uint8_t *sram, size_t sramLen, bool busy, bool battle) {
  if (!s->ok)
    return GAME_SAVE_FAILED;
  if (battle)
    return GAME_SAVE_IN_BATTLE;
  if (s->active || busy)
    return GAME_SAVE_NOT_NOW;
#ifndef PD_ARMGBA
  if (g->kind == PD_GAME_GB)
    return s->gb2 ? start_gb2(s->gb2, core) : start_gb1(s, core, busy);
#endif
  return start_gba(s, core, g, sram, sramLen);
}

void game_save_cancel(struct game_save *s) { s->active = false; }

const char *game_save_reason(enum game_save_result r) {
  switch (r) {
  case GAME_SAVE_RUNNING:
  case GAME_SAVE_SHOWN: return NULL;
  case GAME_SAVE_SAVED: return "The game is saved.";
  case GAME_SAVE_NOT_NOW: return "Not now: close the game's menus and battles first.";
  case GAME_SAVE_IN_BATTLE: return "You can't do that during a battle.";
  case GAME_SAVE_NOT_HERE: return "You can't save the game here.";
  case GAME_SAVE_OTHER: return "Save in the game first, then try again.";
  case GAME_SAVE_NO_BACKUP: return "Your save couldn't be backed up. Nothing was changed.";
  default: return "The game wasn't saved.";
  }
}
