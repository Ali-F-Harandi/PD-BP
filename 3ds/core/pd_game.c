#include "pd_game.h"
#include "pd_style.h"

#include <stddef.h>
#include <stdio.h>
#include <string.h>

#include "pd_gb.h"
#include "pd_games.h"
#include "pd_randomized.h"
#include "pd_sha1.h"
#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"

// The configs come from gamedata/ (gamedata/targets/3ds.toml picks the fields
// this port reads), generated with the app's: `make gamedata`.
const struct pd_party_layout pd_party_layout_vanilla = {
    .size = 100, .status = 0x50, .level = 0x54, .hp = 0x56, .maxHp = 0x58, .flags = 0x13, .eggMask = 0x04,
    .plainBox = 0x20, .plainSpeciesMask = 0xFFFF, .plainItemMask = 0xFFFF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = true, .natureModifier = true, .nicknameOff = 0x08, .nicknameLen = 10,
};
// Odyssey's and Crystal Advance Redux's: a changed nature in the sheen byte (SHEEN_NATURE_PARTY_MON).
const struct pd_party_layout pd_party_layout_sheen_nature = {
    .size = 100, .status = 0x50, .level = 0x54, .hp = 0x56, .maxHp = 0x58, .flags = 0x13, .eggMask = 0x04,
    .plainBox = 0x20, .plainSpeciesMask = 0xFFFF, .plainItemMask = 0xFFFF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = true, .natureModifier = true, .natureInSheen = true, .nicknameOff = 0x08, .nicknameLen = 10,
};
// struct BattlePokemon layouts (Gen3Mon.kt): retail's / CFRU's, pokeemerald-expansion's and the hacks' variants of it.
const struct pd_battle_layout pd_battle_layout_vanilla = {
    .size = 88, .species = 0, .moves = 12, .type1 = 33, .type2 = 34, .pp = 36, .hp = 40, .level = 42,
    .maxHp = 44, .status = 76, .speciesMask = 0xFFFF, .personality = 0x48, .otId = 0x54,
    .ability = 0x20, .item = 0x2E, .stats = 0x02, .stages = 0x18, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_expansion = {
    .size = 96, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0xFFFF, .personality = 0x4C, .otId = 0x58,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_tmt2 = {
    .size = 96, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 38, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0xFFFF, .personality = 0x4C, .otId = 0x58,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_team_rocket = {
    .size = 92, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0xFFFF, .personality = 0x4C, .otId = 0x58,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
// Team Rocket Edition 2026's / Ceruleum's (TEAM_ROCKET_V3_BATTLE_MON), Gen 3 Evolved's and RecordKeepers' (Gen3Mon.kt): the
// expansion's fields, their own struct sizes and otId.
const struct pd_battle_layout pd_battle_layout_team_rocket_v3 = {
    .size = 104, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0xFFFF, .personality = 0x4C, .otId = 0x60,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_gen3_evolved = {
    .size = 140, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0xFFFF, .personality = 0x4C, .otId = 0x84,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_recordkeepers = {
    .size = 108, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0xFFFF, .personality = 0x4C, .otId = 0x58,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
// Celia's Stupid Romhack's (CELIA_BATTLE_MON): a byte of its own before the stat stages, the ability a byte after them.
const struct pd_battle_layout pd_battle_layout_celia = {
    .size = 96, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0xFFFF, .personality = 0x4C, .otId = 0x58,
    .ability = 0x21, .item = 0x30, .stats = 0x02, .stages = 0x19, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_wishes = {
    .size = 136, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0xFFFF, .personality = 0x4C, .otId = 0x80,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_rowe = {
    .size = 96, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 80, .speciesMask = 0x7FF, .personality = 0x4C, .otId = 0x58,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_soulgold = {
    .size = 152, .species = 0, .moves = 12, .type1 = 34, .type2 = 35, .pp = 37, .hp = 42, .level = 44,
    .maxHp = 46, .status = 84, .speciesMask = 0xFFFF, .personality = 0x50, .otId = 0x88,
    .ability = 0x20, .abilityU16 = true, .item = 0x30, .stats = 0x02, .stages = 0x18, .facts = true,
};
const struct pd_battle_layout pd_battle_layout_elite_redux = {
    .size = 104, .species = 20, .moves = 32, .type1 = 68, .type2 = 69, .pp = 71, .hp = 54, .level = 75,
    .maxHp = 56, .status = 8, .speciesMask = 0xFFFF,
    .ability = 0x28, .abilityU16 = true, .item = 0x3A, .stats = 0x16, .stages = 0x3C, .facts = true,
};
// Monomyth: vanilla's struct, its substructs XORed with a key of its own and its natures its own (MONOMYTH_PARTY_MON).
const struct pd_party_layout pd_party_layout_monomyth = {
    .size = 100, .status = 0x50, .level = 0x54, .hp = 0x56, .maxHp = 0x58, .flags = 0x13, .eggMask = 0x04,
    .plainBox = 0x20, .plainSpeciesMask = 0xFFFF, .plainItemMask = 0xFFFF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = true, .monomythKey = true, .nicknameOff = 0x08, .nicknameLen = 10,
};
// Monomyth's rearranged 0x58-byte BattlePokemon (MONOMYTH_BATTLE_MON).
const struct pd_battle_layout pd_battle_layout_monomyth = {
    .size = 0x58, .species = 0x0C, .moves = 0x18, .type1 = 0x0F, .type2 = 0x10, .pp = 0x00, .hp = 0x2C, .level = 0x12,
    .maxHp = 0x2E, .status = 0x30, .speciesMask = 0xFFFF, .personality = 0x40, .otId = 0x38,
    .ability = 0x0E, .item = 0x20, .stats = 0x22, .stages = 0x04, .facts = true,
};
// Pokemon Quetzal: a 0x68-byte plaintext struct (expansion's, bit-packed HP and status), egg flag in the IV word.
const struct pd_party_layout pd_party_layout_quetzal = {
    .size = 0x68, .status = 0x24, .level = 0x58, .hp = 0x23, .maxHp = 0x5A, .flags = 0x13, .eggMask = 0x04,
    .plainBox = 0x28, .plainSpeciesMask = 0xFFFF, .plainItemMask = 0xFFFF, .plainExp = true, .hpBits = 10,
    .statusShift = 2, .statusMask = 0xFFF, .eggInIvWord = true, .hasStats = true, .natureModifier = true,
    .nicknameOff = 0x08, .nicknameLen = 10,
};
// SoulGold: 96 bytes, a 12-letter nickname; no stats (the offsets here don't add up) and its species / item are narrower.
const struct pd_party_layout pd_party_layout_soulgold = {
    .size = 96, .status = 0x4C, .level = 0x50, .hp = 0x52, .maxHp = 0x54, .flags = 0x15, .eggMask = 0x04,
    .plainBox = 0x20, .plainSpeciesMask = 0x07FF, .plainItemMask = 0x03FF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = false, .natureModifier = true, .nicknameOff = 0x08, .nicknameLen = 12,
    .shinyBelow = 256, .shinyModifier = 0x1F,
};
// SoulGold v1.2.1: v1.2's struct with its attacks bit-packed (Gen3Mon.kt SOULGOLD_V1_2_1_PARTY_MON).
const struct pd_party_layout pd_party_layout_soulgold_v121 = {
    .size = 96, .status = 0x4C, .level = 0x50, .hp = 0x52, .maxHp = 0x54, .flags = 0x15, .eggMask = 0x04,
    .plainBox = 0x20, .plainSpeciesMask = 0x07FF, .plainItemMask = 0x03FF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = false, .natureModifier = true, .nicknameOff = 0x08, .nicknameLen = 12,
    .shinyBelow = 256, .shinyModifier = 0x1F, .packedAttacks = true,
};
// Team Rocket Edition (Dragonsden): retail's struct, the flags in the language byte, no Mints.
const struct pd_party_layout pd_party_layout_team_rocket = {
    .size = 100, .status = 0x50, .level = 0x54, .hp = 0x56, .maxHp = 0x58, .flags = 0x12, .eggMask = 0x20,
    .plainBox = 0x20, .plainSpeciesMask = 0xFFFF, .plainItemMask = 0xFFFF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = true, .natureModifier = false, .nicknameOff = 0x08, .nicknameLen = 10,
};
// Elite Redux 2.65: 0x4C bytes, plaintext and bit-packed in its own order (Gen3Mon.kt decodeEliteReduxMon).
const struct pd_party_layout pd_party_layout_elite_redux = {
    .size = 0x4C, .status = 0x38, .level = 0x3C, .hp = 0x3E, .maxHp = 0x40, .flags = 0x15, .eggMask = 0x80,
    .plainBox = 0x20, .plainSpeciesMask = 0xFFFF, .plainItemMask = 0xFFFF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = true, .nicknameOff = 0x26, .nicknameLen = 12, .eliteRedux = true,
    .shinyBelow = 1, .shinyBits = 0x17, .shinyBitsMask = 0x0C,
};
// Emerald Rogue: vanilla's struct grown to 104 bytes (a RoguePartyMon tail).
const struct pd_party_layout pd_party_layout_rogue = {
    .size = 104, .status = 0x50, .level = 0x54, .hp = 0x56, .maxHp = 0x58, .flags = 0x13, .eggMask = 0x04,
    .plainBox = 0x20, .plainSpeciesMask = 0xFFFF, .plainItemMask = 0xFFFF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = true, .natureModifier = true, .nicknameOff = 0x08, .nicknameLen = 10,
};
// R.O.W.E. 2.x: 0x4C bytes, plaintext and bit-packed (Gen3Mon.kt decodeRoweMon).
const struct pd_party_layout pd_party_layout_rowe = {
    .size = 0x4C, .status = 0x38, .level = 0x3C, .hp = 0x3E, .maxHp = 0x40, .flags = 0x27, .eggMask = 0x80,
    .plainBox = 0x20, .plainSpeciesMask = 0xFFFF, .plainItemMask = 0xFFFF, .hpBits = 16, .statusMask = 0xFFFFFFFFu,
    .hasStats = true, .nicknameOff = 0x08, .nicknameLen = 12, .rowe = true,
    .shinyBelow = 1, .shinyBits = 0x29, .shinyBitsMask = 0x80,
};
#include "pd_configs_gen.h"
#include "pd_kit_fields_gen.h"
#include "pd_blocked.h"

bool pd_shiny_supported(const struct pd_game* g) {
    if (!g || !g->cfg) return false;
    const struct pd_party_layout* l = g->cfg->partyLayout;
    return g->shinyBelow > 0 || (l && (l->shinyBelow > 0 || l->shinyBitsMask));
}

const uint8_t* pd_rom_at(const struct pd_game* g, uint32_t addr, size_t len) {
    if (!g->rom || addr < 0x08000000) return NULL;
    size_t off = addr - 0x08000000;
    if (off > g->romSize || len > g->romSize - off) return NULL;
    if (g->shadow && addr >= g->shadowAddr && addr - g->shadowAddr < g->shadowLen) {
        if (len > g->shadowLen - (addr - g->shadowAddr)) return NULL; // a read across its end: none reads one
        return g->shadow + (addr - g->shadowAddr);
    }
    pk_rom_touch(g->rom + off, len);
    return g->rom + off;
}

unsigned pd_rom_id(const struct pd_game* g) {
    return g->rom ? g->loadId : 0;
}

bool pd_rom_read(const struct pd_game* g, uint32_t addr, void* out, size_t len) {
    const uint8_t* p = pd_rom_at(g, addr, len);
    if (!p) return false;
    memcpy(out, p, len);
    return true;
}


// Other-language retail carts (the app's RETAIL_PORTS): by game code and revision.
struct port_rom {
    const char* code;
    int rev;
    const struct pd_config* cfg;
    enum pd_game_kind kind;
    const char* title;
};
// The guide a port reads (its English text over the port's own tables): the base game's, by the code's third letter.
static enum pd_guide_id port_guide(const char* code) {
    if (code[3] == 'J') return PD_GUIDE_NONE; // Japanese tables are laid out apart: no guide yet
    switch (code[2]) {
    case 'R': return PD_GUIDE_FIRERED;
    case 'G': return PD_GUIDE_LEAFGREEN;
    case 'E': return PD_GUIDE_EMERALD;
    case 'V': return PD_GUIDE_RUBY;
    case 'P': return PD_GUIDE_SAPPHIRE;
    }
    return PD_GUIDE_NONE;
}
static const struct port_rom PORT_ROMS[] = {
    {"AXPD", 0, &PD_CONFIG_PORT_AXPD0, PD_GAME_EMERALD, "Pokémon Saphir-Edition (unverified)"},
    {"AXPD", 1, &PD_CONFIG_PORT_AXPD1, PD_GAME_EMERALD, "Pokémon Saphir-Edition (unverified)"},
    {"AXPF", 0, &PD_CONFIG_PORT_AXPF0, PD_GAME_EMERALD, "Pokémon Version Saphir (unverified)"},
    {"AXPF", 1, &PD_CONFIG_PORT_AXPF1, PD_GAME_EMERALD, "Pokémon Version Saphir (unverified)"},
    {"AXPI", 0, &PD_CONFIG_PORT_AXPI0, PD_GAME_EMERALD, "Pokémon Versione Zaffiro (unverified)"},
    {"AXPI", 1, &PD_CONFIG_PORT_AXPI1, PD_GAME_EMERALD, "Pokémon Versione Zaffiro (unverified)"},
    {"AXPS", 0, &PD_CONFIG_PORT_AXPS0, PD_GAME_EMERALD, "Pokémon Edición Zafiro (unverified)"},
    {"AXPS", 1, &PD_CONFIG_PORT_AXPS1, PD_GAME_EMERALD, "Pokémon Edición Zafiro (unverified)"},
    {"AXVD", 0, &PD_CONFIG_PORT_AXVD0, PD_GAME_EMERALD, "Pokémon Rubin-Edition (unverified)"},
    {"AXVD", 1, &PD_CONFIG_PORT_AXVD1, PD_GAME_EMERALD, "Pokémon Rubin-Edition (unverified)"},
    {"AXVF", 0, &PD_CONFIG_PORT_AXVF0, PD_GAME_EMERALD, "Pokémon Version Rubis (unverified)"},
    {"AXVF", 1, &PD_CONFIG_PORT_AXVF1, PD_GAME_EMERALD, "Pokémon Version Rubis (unverified)"},
    {"AXVI", 0, &PD_CONFIG_PORT_AXVI0, PD_GAME_EMERALD, "Pokémon Versione Rubino (unverified)"},
    {"AXVI", 1, &PD_CONFIG_PORT_AXVI1, PD_GAME_EMERALD, "Pokémon Versione Rubino (unverified)"},
    {"AXVS", 0, &PD_CONFIG_PORT_AXVS0, PD_GAME_EMERALD, "Pokémon Edición Rubí (unverified)"},
    {"AXVS", 1, &PD_CONFIG_PORT_AXVS1, PD_GAME_EMERALD, "Pokémon Edición Rubí (unverified)"},
    {"BPGD", 0, &PD_CONFIG_PORT_BPGD0, PD_GAME_FIRERED, "Pokémon Blattgrüne Edition (unverified)"},
    {"BPGF", 0, &PD_CONFIG_PORT_BPGF0, PD_GAME_FIRERED, "Pokémon Version Vert Feuille (unverified)"},
    {"BPGI", 0, &PD_CONFIG_PORT_BPGI0, PD_GAME_FIRERED, "Pokémon Versione Verde Foglia (unverified)"},
    {"BPGS", 0, &PD_CONFIG_PORT_BPGS0, PD_GAME_FIRERED, "Pokémon Edición Verde Hoja (unverified)"},
    {"BPRD", 0, &PD_CONFIG_PORT_BPRD0, PD_GAME_FIRERED, "Pokémon Feuerrote Edition (unverified)"},
    {"BPRF", 0, &PD_CONFIG_PORT_BPRF0, PD_GAME_FIRERED, "Pokémon Version Rouge Feu (unverified)"},
    {"BPRI", 0, &PD_CONFIG_PORT_BPRI0, PD_GAME_FIRERED, "Pokémon Versione Rosso Fuoco (unverified)"},
    {"BPRS", 0, &PD_CONFIG_PORT_BPRS0, PD_GAME_FIRERED, "Pokémon Edición Rojo Fuego (unverified)"},
    // The languages' Emerald (the app's NATIVE_EMERALD_ES / _DE / _FR / _IT / _JA) and the Japanese carts (RETAIL_PORTS).
    {"BPES", 0, &PD_CONFIG_EMERALD_ES, PD_GAME_EMERALD, "Pokémon Edición Esmeralda"},
    {"BPED", 0, &PD_CONFIG_EMERALD_DE, PD_GAME_EMERALD, "Pokémon Smaragd-Edition"},
    {"BPEF", 0, &PD_CONFIG_EMERALD_FR, PD_GAME_EMERALD, "Pokémon Version Émeraude"},
    {"BPEI", 0, &PD_CONFIG_EMERALD_IT, PD_GAME_EMERALD, "Pokémon Versione Smeraldo"},
    {"BPEJ", 0, &PD_CONFIG_EMERALD_JA, PD_GAME_EMERALD, "Pokémon Emerald (Japan)"},
    {"BPRJ", 0, &PD_CONFIG_PORT_BPRJ0, PD_GAME_FIRERED, "Pokémon FireRed (Japan)"},
    {"BPRJ", 1, &PD_CONFIG_PORT_BPRJ1, PD_GAME_FIRERED, "Pokémon FireRed (Japan)"},
    {"BPGJ", 0, &PD_CONFIG_PORT_BPGJ0, PD_GAME_FIRERED, "Pokémon LeafGreen (Japan)"},
    {"BPGJ", 1, &PD_CONFIG_PORT_BPGJ1, PD_GAME_FIRERED, "Pokémon LeafGreen (Japan)"},
    {"AXVJ", 0, &PD_CONFIG_PORT_AXVJ0, PD_GAME_EMERALD, "Pokémon Ruby (Japan)"},
    {"AXVJ", 1, &PD_CONFIG_PORT_AXVJ1, PD_GAME_EMERALD, "Pokémon Ruby (Japan)"},
    {"AXPJ", 0, &PD_CONFIG_PORT_AXPJ0, PD_GAME_EMERALD, "Pokémon Sapphire (Japan)"},
    {"AXPJ", 1, &PD_CONFIG_PORT_AXPJ1, PD_GAME_EMERALD, "Pokémon Sapphire (Japan)"},
    {NULL, 0, NULL, PD_GAME_NONE, NULL},
};

void pd_game_detect(struct pd_game* g, const uint8_t* header, size_t romSize) {
    static unsigned loads;
    memset(g, 0, sizeof(*g));
    g->loadId = ++loads ? loads : ++loads;
    pk_rom_touch(header, 0xC0); // the library hands the ROM itself over
    memcpy(g->code, header + 0xAC, 4);
    g->code[4] = 0;
    g->language = (char) header[0xAF];
    g->revision = header[0xBC];

    if (!strcmp(g->code, "BPRE") || !strcmp(g->code, "BPGE")) {
        g->kind = PD_GAME_FIRERED;
        g->title = g->code[2] == 'R' ? "Pokémon FireRed" : "Pokémon LeafGreen";
        bool rev1 = g->revision == 1;
        g->guide = g->code[2] == 'R' ? PD_GUIDE_FIRERED : PD_GUIDE_LEAFGREEN;
        if (g->code[2] == 'R') g->cfg = rev1 ? &PD_CONFIG_FIRERED_REV1 : &PD_CONFIG_FIRERED_REV0;
        else g->cfg = rev1 ? &PD_CONFIG_LEAFGREEN_REV1 : &PD_CONFIG_LEAFGREEN_REV0;
    } else if (!strcmp(g->code, "AXVE") || !strcmp(g->code, "AXPE")) {
        // Ruby / Sapphire (USA), read like Emerald (Poller.otherRetailConfig): rev 0 has its own addresses.
        bool ruby = g->code[2] == 'V';
        g->kind = PD_GAME_EMERALD;
        g->title = ruby ? "Pokémon Ruby" : "Pokémon Sapphire";
        g->guide = ruby ? PD_GUIDE_RUBY : PD_GUIDE_SAPPHIRE;
        if (g->revision == 0) g->cfg = ruby ? &PD_CONFIG_RUBY_REV0 : &PD_CONFIG_SAPPHIRE_REV0;
        else g->cfg = ruby ? &PD_CONFIG_RUBY : &PD_CONFIG_SAPPHIRE;
        if (g->revision > 2) {
            g->cfg = NULL;
            g->unsupported = "This revision isn't supported yet";
        } else if (romSize > 0x1000000) {
            g->cfg = NULL;
            g->title = ruby ? "Ruby ROM hack" : "Sapphire ROM hack";
            g->unsupported = "Not a version the companion knows";
            g->pickable = true;
        }
        return;
    } else if (!strcmp(g->code, "BPEE")) {
        g->kind = PD_GAME_EMERALD;
        g->title = "Pokémon Emerald";
        g->guide = PD_GUIDE_EMERALD;
        g->cfg = &PD_CONFIG_EMERALD;
    } else {
        for (const struct port_rom* r = PORT_ROMS; r->code; r++) {
            if (strcmp(r->code, g->code) || r->rev != g->revision) continue;
            g->kind = r->kind;
            g->title = r->title;
            g->guide = port_guide(r->code);
            g->cfg = romSize > 0x1000000 ? NULL : r->cfg;
            if (!g->cfg) g->unsupported = "Not a version the companion knows";
            g->pickable = !g->cfg;
            return;
        }
        g->title = "Unknown game";
        g->unsupported = "Not a game the companion knows yet";
        g->pickable = !strncmp(g->code, "PUV", 3); // Ultra Violet's own code, FireRed underneath
        return;
    }
    if (g->revision > 1) {
        g->cfg = NULL;
        g->unsupported = "This revision isn't supported yet";
    } else if (romSize > 0x1000000) {
        // A >16 MB FireRed / Emerald is a ROM hack: identify() gives back the ones KNOWN_ROMS has by SHA-1 (as the
        // app's Poller.detect). The words are the other unknown builds' (this runs on the 3DS and the Linux cores alike).
        g->cfg = NULL;
        g->title = g->kind == PD_GAME_FIRERED ? "FireRed ROM hack" : "Emerald ROM hack";
        g->unsupported = "Not a version the companion knows";
        g->pickable = true;
    }
}


// Game Boy games: a config with the Gen 3 fields empty, the reader's addresses (pd_gb.c) and the game's own names.
extern const struct pd_text pd_text_gb_yellow, pd_text_gb_yellow_de, pd_text_gb_yellow_fr, pd_text_gb_yellow_it,
    pd_text_gb_yellow_es, pd_text_gb_yellow_legacy, pd_text_gb_brown, pd_text_gb_brown_v601, pd_text_gb_shin_red, pd_text_gb_pure_rgb, pd_text_gb_crystal, pd_text_gb_gold_silver, pd_text_gb_crystal_de, pd_text_gb_gold_silver_de,
    pd_text_gb_crystal_clear, pd_text_gb_prism, pd_text_gb_ambrosia, pd_text_gb_polished, pd_text_gb_polished_faithful,
    pd_text_gb_polished_v330, pd_text_gb_polished_v330_faithful;
#define PD_GB_BAG { PD_POCKET_ITEMS, PD_POCKET_BALLS, PD_POCKET_TMHM, PD_POCKET_BERRIES, PD_POCKET_KEY }
#define PD_GB_CONFIG(NAME, GB, TEXT) \
    static const struct pd_config PD_GB_CONFIG_##NAME = { .text = &pd_text_##TEXT, .gb = &GB, .bagOrder = PD_GB_BAG, .bagCount = 5 };
PD_GB_CONFIG(RED, pd_gb_red, gb_yellow)
PD_GB_CONFIG(BLUE, pd_gb_blue, gb_yellow)
PD_GB_CONFIG(YELLOW, pd_gb_yellow, gb_yellow)
PD_GB_CONFIG(YELLOW_DE, pd_gb_yellow_de, gb_yellow_de)
PD_GB_CONFIG(YELLOW_FR, pd_gb_yellow_fr, gb_yellow_fr)
PD_GB_CONFIG(YELLOW_IT, pd_gb_yellow_it, gb_yellow_it)
PD_GB_CONFIG(YELLOW_ES, pd_gb_yellow_es, gb_yellow_es)
PD_GB_CONFIG(YELLOW_LEGACY, pd_gb_yellow_legacy, gb_yellow_legacy)
PD_GB_CONFIG(BROWN, pd_gb_brown, gb_brown)
PD_GB_CONFIG(BROWN_V601, pd_gb_brown, gb_brown_v601)
PD_GB_CONFIG(PURE_RED, pd_gb_pure_red, gb_pure_rgb)
PD_GB_CONFIG(PURE_BLUE, pd_gb_pure_red, gb_pure_rgb)
PD_GB_CONFIG(PURE_GREEN, pd_gb_pure_red, gb_pure_rgb)
// Red's and Yellow's RAM and names; their pictures, pages and art are their own (the game table's entries).
PD_GB_CONFIG(RED_GEN2_GRAPHICS, pd_gb_red, gb_yellow)
PD_GB_CONFIG(YELLOW_GEN2_GRAPHICS, pd_gb_yellow, gb_yellow)
PD_GB_CONFIG(SHIN_RED, pd_gb_shin, gb_shin_red)
PD_GB_CONFIG(SHIN_BLUE, pd_gb_shin, gb_shin_red)
PD_GB_CONFIG(CRYSTAL, pd_gb_crystal, gb_crystal)
PD_GB_CONFIG(GOLD, pd_gb_gold, gb_gold_silver)
PD_GB_CONFIG(SILVER, pd_gb_gold, gb_gold_silver)
PD_GB_CONFIG(CRYSTAL_DE, pd_gb_crystal_de, gb_crystal_de)
PD_GB_CONFIG(GOLD_DE, pd_gb_gold_de, gb_gold_silver_de)
PD_GB_CONFIG(SILVER_DE, pd_gb_gold_de, gb_gold_silver_de)
PD_GB_CONFIG(CRYSTAL_CLEAR, pd_gb_crystal_clear, gb_crystal_clear)
PD_GB_CONFIG(PRISM, pd_gb_prism, gb_prism)
PD_GB_CONFIG(YUME_BLUE, pd_gb_yume_blue, gb_yellow)
PD_GB_CONFIG(CRYSTAL_LEGACY, pd_gb_crystal_legacy, gb_crystal)
PD_GB_CONFIG(AMBROSIA, pd_gb_ambrosia, gb_ambrosia)
PD_GB_CONFIG(AMBROSIA_1_9, pd_gb_ambrosia_1_9, gb_crystal)
PD_GB_CONFIG(POLISHED, pd_gb_polished, gb_polished)
PD_GB_CONFIG(POLISHED_FAITHFUL, pd_gb_polished, gb_polished_faithful)
PD_GB_CONFIG(POLISHED_V330, pd_gb_polished_v330, gb_polished_v330)
PD_GB_CONFIG(POLISHED_V330_FAITHFUL, pd_gb_polished_v330, gb_polished_v330_faithful)

#define PD_NOT_A_GAME "Not a game the companion can read"
#define PD_NO_LAYOUT "Recognised, but its memory layout isn't mapped yet"
// Recognised, but nothing to read: games that aren't party games, and hacks whose memory layout isn't mapped.
struct unsupported_rom {
    const char* sha1;
    const char* title;
    const char* why;
};
static const struct unsupported_rom UNSUPPORTED_ROMS[] = {
    {"9402014d14969432142abfde728c6f1a10ee4dac", "Pokémon Pinball", PD_NOT_A_GAME},
    {"e40d6a7f78b449e5a55baaaea7e227ab19d510e4", "Pokémon Puzzle Challenge", PD_NOT_A_GAME},
    {"bd9227a3f7e4b600990d904e5e5b33021ede77f9", "Pokémon TCG Neo", PD_NOT_A_GAME},
    {"34ca3f54ea2dbec907a4d9af92befe2771f7649c", "Pokémon Trading Card Game 2", PD_NOT_A_GAME},
    {"0f8670a583255cff3e5b7ca71b5d7454d928fc48", "Pokémon Trading Card Game", PD_NOT_A_GAME},
    {"67949d03fd3dbfcec7903857560128ae6438110b", "Pokémon Scorched Silver", PD_NO_LAYOUT},
    {"b8b7881eaa9856b5ada99078ad1053d31cb79827", "Pokémon Pinball: Ruby & Sapphire", PD_NOT_A_GAME},
    {"afee3b060dd5fd4a68afb1b003456aef3a2af073", "Pokémon Mystery Dungeon: Red Rescue Team", PD_NOT_A_GAME},
    {"e596e713051ca40621e028ee839fdcbe8cc8b77d", "Pokémon POKeDUEL", PD_NOT_A_GAME},
    {NULL, NULL, NULL},
};

struct gb_rom {
    const char* sha1;
    const struct pd_config* cfg;
    const char* title;
};
static const struct gb_rom GB_ROMS[] = {
    {"65f409e0677cdb0cfefeb2f981136cc84ba45a1c", &PD_GB_CONFIG_YUME_BLUE, "Pokémon Yume Blue (unverified)"},
    {"74a6727e4406c35bc2d4f81347a5c5fdb8970663", &PD_GB_CONFIG_CRYSTAL_LEGACY, "Pokémon Crystal Legacy (unverified)"},
    {"0d96cd8447788dd72392e4983df2115bf40e9315", &PD_GB_CONFIG_AMBROSIA_1_9, "Pokémon Ambrosia (unverified)"},
    {"44a9b6063f2a18197d4aea662da3eab0612f3981", &PD_GB_CONFIG_AMBROSIA, "Pokémon Ambrosia"}, // v3.2.1
    {"d4bec2e218b5f215e8be0cc026a730bc6dca56ba", &PD_GB_CONFIG_AMBROSIA, "Pokémon Ambrosia"}, // v3.2.0
    {"2b66e7fab2d180f823ffc378bc854b1c51830fee", &PD_GB_CONFIG_AMBROSIA, "Pokémon Ambrosia"}, // v3.2.2
    {"e53be24cc2ec5baa65c560c753f0c85750d9962d", &PD_GB_CONFIG_AMBROSIA, "Pokémon Ambrosia"}, // v3.2.2, the replaced release
    {"ea9bcae617fdf159b045185467ae58b2e4a48b9a", &PD_GB_CONFIG_RED, "Pokémon Red"},
    {"d7037c83e1ae5b39bde3c30787637ba1d4c48ce2", &PD_GB_CONFIG_BLUE, "Pokémon Blue"},
    {"cc7d03262ebfaf2f06772c1a480c7d9d5f4a38e1", &PD_GB_CONFIG_YELLOW, "Pokémon Yellow"},
    {"42f3714eec6eca25200d42461ff08d57c98f6d1d", &PD_GB_CONFIG_YELLOW_DE, "Pokémon Gelbe Edition"},
    {"0aceec0ef7aa2ca5aa831554598d91f61a925591", &PD_GB_CONFIG_YELLOW_FR, "Pokémon Version Jaune"},
    {"05bb8e99f24d498613930949730afa8024e77d08", &PD_GB_CONFIG_YELLOW_IT, "Pokémon Versione Gialla"},
    {"1dc242039218fba50928d1afb66b70565b6b9daf", &PD_GB_CONFIG_YELLOW_ES, "Pokémon Edición Amarilla"},
    {"2ac87de42afc70ef6016805acb3b206644417f97", &PD_GB_CONFIG_YELLOW_LEGACY, "Pokémon Yellow Legacy"},
    {"24eeda80ee78fa214a6f4a85164a2492d2b017ad", &PD_GB_CONFIG_BROWN, "Pokémon Brown"},
    {"2d6d1f1a6010f578d67045802611a288ebd8748b", &PD_GB_CONFIG_BROWN_V601, "Pokémon Brown"},
    {"ad1adc824456f593f5bdb4cbfeb0ec12b24abb6d", &PD_GB_CONFIG_RED_GEN2_GRAPHICS, "Pokémon Red (Gen II Graphics)"},
    {"8e3d5a2b508ad832b86ae1dea72dd6d646b634c0", &PD_GB_CONFIG_YELLOW_GEN2_GRAPHICS, "Pokémon Yellow (Gen II Graphics)"},
    {"0785d2831939eda071648440b98581d2b7690567", &PD_GB_CONFIG_SHIN_RED, "Shin Pokémon Red"},
    {"b3f063e50d6f6c5daaa71c7ed759d9236f02740a", &PD_GB_CONFIG_SHIN_BLUE, "Shin Pokémon Blue"},
    {"fe4c63a67c8b28770916cc7b1788f9eeb04ccf02", &PD_GB_CONFIG_PURE_GREEN, "Pokémon PureGreen"},
    {"2e94d09c1e16a57eb079404c030f26fdeeac949d", &PD_GB_CONFIG_PURE_RED, "Pokémon PureRed"},
    {"d419fe244fa17196f7df46ddab47c840e7573652", &PD_GB_CONFIG_PURE_BLUE, "Pokémon PureBlue"},
    {"f4cd194bdee0d04ca4eac29e09b8e4e9d818c133", &PD_GB_CONFIG_CRYSTAL, "Pokémon Crystal"},
    {"f2f52230b536214ef7c9924f483392993e226cfb", &PD_GB_CONFIG_CRYSTAL, "Pokémon Crystal"},
    {"a0fc810f1d4e124434f7be2c989ab5b5892ddf36", &PD_GB_CONFIG_CRYSTAL, "Pokémon Crystal"},
    {"d8b8a3600a465308c9953dfa04f0081c05bdcb94", &PD_GB_CONFIG_GOLD, "Pokémon Gold"},
    {"49b163f7e57702bc939d642a18f591de55d92dae", &PD_GB_CONFIG_SILVER, "Pokémon Silver"},
    {"accb584293ba056152f1fd908439b019017ff2fe", &PD_GB_CONFIG_CRYSTAL_DE, "Pokémon Kristall-Edition"},
    {"9254195d461ea942eaaa08cc4b83de3cf82aea0d", &PD_GB_CONFIG_GOLD_DE, "Pokémon Goldene Edition"},
    {"8ecc58d621faaedf2a934bd2583d527220df7bb9", &PD_GB_CONFIG_SILVER_DE, "Pokémon Silberne Edition"},
    {"a1c4da6b0057c98fe4ebea45d6812a484fc69abd", &PD_GB_CONFIG_CRYSTAL_CLEAR, "Pokémon Crystal Clear"},
    {"6fc677bf7a9db103cb9ee11ac08d26782e69ae41", &PD_GB_CONFIG_CRYSTAL_CLEAR, "Pokémon Crystal Clear"},
    {"84d5c4924c3f1f3fc690669148b7e392948fb23d", &PD_GB_CONFIG_CRYSTAL_CLEAR, "Pokémon Crystal Clear"},
    {"534876e4e4d0d79a82fef3bbe5bea11c40451727", &PD_GB_CONFIG_CRYSTAL_CLEAR, "Pokémon Crystal Clear"},
    {"752076692ae3387cf426ce5f51a98c6b60e8df6a", &PD_GB_CONFIG_PRISM, "Pokémon Prism"},
    {"fd653cd1cef00c167c58b61b90bf8944ce02dfa1", &PD_GB_CONFIG_POLISHED_V330, "Pokémon Polished Crystal"}, // 3.3.0
    {"5784cacac6374bd09fbcc66ac62d6f4d39d00f15", &PD_GB_CONFIG_POLISHED_V330, "Pokémon Polished Crystal"},
    {"0c79305c4c9f2ac7c1f7cd7ecdeaad0c58402d15", &PD_GB_CONFIG_POLISHED_V330_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"d40c0ff58d2a3327cc0253fcd6c7f36365cfd9c7", &PD_GB_CONFIG_POLISHED_V330_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"6930b48af5844d373e3c9130f26d6dd1084cf4ed", &PD_GB_CONFIG_POLISHED, "Pokémon Polished Crystal"},
    {"beb8b38280af59e9ef84be12684a6ecf09021c9b", &PD_GB_CONFIG_POLISHED, "Pokémon Polished Crystal"},
    {"79ebf9984eac8081f488d15a35a6c5d11b4f84e2", &PD_GB_CONFIG_POLISHED, "Pokémon Polished Crystal"},
    {"e55859484c5cda70e05daed59b14662e0a0f8eac", &PD_GB_CONFIG_POLISHED, "Pokémon Polished Crystal"},
    {"457d61dfc28a17388b87792595433ba20bd1c1ed", &PD_GB_CONFIG_POLISHED, "Pokémon Polished Crystal"},
    {"bea9804dc88a4ee370af62ff3139fdf1380277bf", &PD_GB_CONFIG_POLISHED, "Pokémon Polished Crystal"},
    {"9c13585eb34efdcd881c2e68f029b820bddf349d", &PD_GB_CONFIG_POLISHED, "Pokémon Polished Crystal"},
    {"11d461629363402fc15b5005ef51b8f44e726140", &PD_GB_CONFIG_POLISHED, "Pokémon Polished Crystal"},
    {"3ff091a8e94a0c031372b6f0275e12620fe3d766", &PD_GB_CONFIG_POLISHED_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"e63b1e52a9f71c3948e3e7e515e9939d728fc679", &PD_GB_CONFIG_POLISHED_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"666f8edfb9efd8c301adbc14d38ccfaae33a047d", &PD_GB_CONFIG_POLISHED_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"b012f6d55c34c972778f5566e1cc910962dd7ab5", &PD_GB_CONFIG_POLISHED_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"b5393eb27fec51970cc9186f36c34e94494bfd39", &PD_GB_CONFIG_POLISHED_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"772858dd5a3e66dea4454d5f83b48c83d732ca69", &PD_GB_CONFIG_POLISHED_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"c4bd263e58325c6c04c34462c1b4a37fba085e9c", &PD_GB_CONFIG_POLISHED_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    {"c0a2c70d73ce68830a891ddd292300c90766acdd", &PD_GB_CONFIG_POLISHED_FAITHFUL, "Pokémon Polished Crystal (Faithful)"},
    // v2.7.8: v2.7.6's RAM and tables; what moved in the ROM is in the game table's entries and linux/gb_field.c.
    {"740114ff0a7c967816cee0b204cfca3e5365733c", &PD_GB_CONFIG_PURE_RED, "Pokémon PureRed"},
    {"2bda54862e47baa913ec270e7e73ac6e4143c0e8", &PD_GB_CONFIG_PURE_BLUE, "Pokémon PureBlue"},
    {"fbc9abe39106929eeb6986307ce7f4ebcf01053d", &PD_GB_CONFIG_PURE_GREEN, "Pokémon PureGreen"},
    // Guessed: builds the app does not list, on the neighbour whose RAM they most plausibly share.
    {"60d445d5a38364cc77e8fd1c043157e50e7df209", &PD_GB_CONFIG_PURE_RED, "Pokémon PureRed 2.7.7 (unverified)"},
    {"b96ee563112c2b17ce1828e48446e1d71d61e8b5", &PD_GB_CONFIG_PURE_BLUE, "Pokémon PureBlue 2.7.7 (unverified)"},
    // Green is Red's sibling (26k bytes differ from PureRed, 42k from PureBlue); no save of it has been read.
    {"258ec7fef3d966cfb2a7e16c15fe1a329cf392ce", &PD_GB_CONFIG_PURE_RED, "Pokémon PureGreen 2.7.7 (unverified)"},
    {NULL, NULL, NULL},
};

// The game's own font (Gen1Art / Gen2Art's font = bank to address, as a ROM offset), for the carts the app builds it for.
// Their party icons (Gen1Art / Gen2Art's YELLOW, RED_BLUE, CRYSTAL, GOLD_SILVER tables, as ROM offsets).
#define GB_OFF(bank, addr) ((uint32_t) ((bank) * 0x4000 + ((addr) - 0x4000)))
static const struct pd_gb_icons GB_ICONS_YELLOW = { .gen = 1, .pointers = GB_OFF(0x1C, 0x584D), .data = GB_OFF(0x1C, 0x59BA),
    .pointerCount = 30, .colors = { 0xFFFFFF, 0xFFFF00, 0x181818 } };
static const struct pd_gb_icons GB_ICONS_RED_BLUE = { .gen = 1, .pointers = GB_OFF(0x1C, 0x57C0), .data = GB_OFF(0x1C, 0x590D),
    .pointerCount = 28, .colors = { 0xFFEFFF, 0xF7B58C, 0x181010 } };
static const struct pd_gb_icons GB_ICONS_CRYSTAL = { .gen = 2, .pointers = GB_OFF(0x23, 0x6BBF), .data = GB_OFF(0x23, 0x6AC4),
    .bank = 0x23, .menuPal = GB_OFF(0x02, 0x7681), .eggIcon = 0x1C };
static const struct pd_gb_icons GB_ICONS_GOLD_SILVER = { .gen = 2, .pointers = GB_OFF(0x23, 0x6A70), .data = GB_OFF(0x23, 0x6975),
    .bank = 0x23, .menuPal = GB_OFF(0x02, 0x7AC6), .eggIcon = 0x1C };
// German Gold / Silver (Gen2Art.GOLD_DE / SILVER_DE): the icon tables a few bytes later, each version its own.
static const struct pd_gb_icons GB_ICONS_GOLD_DE = { .gen = 2, .pointers = GB_OFF(0x23, 0x6A72), .data = GB_OFF(0x23, 0x6977),
    .bank = 0x23, .menuPal = GB_OFF(0x02, 0x7AC6), .eggIcon = 0x1C };
static const struct pd_gb_icons GB_ICONS_SILVER_DE = { .gen = 2, .pointers = GB_OFF(0x23, 0x6A58), .data = GB_OFF(0x23, 0x695D),
    .bank = 0x23, .menuPal = GB_OFF(0x02, 0x7AC6), .eggIcon = 0x1C };

// Gen 1's DEX pages (Gen1Dex.kt's GEN1_DEX_YELLOW / GEN1_DEX_RED, as ROM offsets).
static const struct pd_gb_dex1 GB_DEX_YELLOW = { .baseStats = GB_OFF(0x0E, 0x43DE), .dexEntryPointers = GB_OFF(0x10, 0x450B),
    .monsterPalettes = GB_OFF(0x1C, 0x6921), .cgbPalettes = GB_OFF(0x1C, 0x6AF9), .dexBank = 0x10, .picsBank = 0x09,
    .picsBankBreaks = { 0x1F, 0x4A, 0x74, 0x99 }, .fossilKabutops = 0xB6, .fossilKabutopsBank = 0x0B };
static const struct pd_gb_dex1 GB_DEX_RED = { .baseStats = GB_OFF(0x0E, 0x43DE), .dexEntryPointers = GB_OFF(0x10, 0x447E),
    .monsterPalettes = GB_OFF(0x1C, 0x65C8), .cgbPalettes = GB_OFF(0x1C, 0x6660), .dexBank = 0x10, .picsBank = 0x09,
    .picsBankBreaks = { 0x1F, 0x4A, 0x74, 0x99 }, .fossilKabutops = 0xB6, .fossilKabutopsBank = 0x0B,
    .mewBaseStats = GB_OFF(0x01, 0x425B), .mewPicsBank = 0x01 };

static const struct pd_gb_icons* gb_icons_of(const struct pd_config* cfg) {
    return cfg == &PD_GB_CONFIG_YELLOW ? &GB_ICONS_YELLOW : cfg == &PD_GB_CONFIG_RED || cfg == &PD_GB_CONFIG_BLUE ? &GB_ICONS_RED_BLUE :
           cfg == &PD_GB_CONFIG_CRYSTAL || cfg == &PD_GB_CONFIG_CRYSTAL_DE ? &GB_ICONS_CRYSTAL :
           cfg == &PD_GB_CONFIG_GOLD || cfg == &PD_GB_CONFIG_SILVER ? &GB_ICONS_GOLD_SILVER :
           cfg == &PD_GB_CONFIG_GOLD_DE ? &GB_ICONS_GOLD_DE : cfg == &PD_GB_CONFIG_SILVER_DE ? &GB_ICONS_SILVER_DE : NULL;
}

bool pd_game_gb_named(struct pd_game* g, const char* sha1) {
    memset(g, 0, sizeof *g);
    for (const struct gb_rom* r = GB_ROMS; r->sha1; r++) {
        if (strcmp(r->sha1, sha1)) continue;
        g->kind = PD_GAME_GB;
        g->cfg = r->cfg;
        g->title = r->title;
        g->language = r->cfg->gb->language ? r->cfg->gb->language : 'E';
        g->entry = pd_game_entry_for(sha1);
        snprintf(g->sha1, sizeof g->sha1, "%s", sha1);
        return true;
    }
    return false;
}

bool pd_game_gb_icon(const struct pd_game* g, int species, uint32_t* out) {
    const struct pd_gb_icons* was = pd_gb_icons_now();
    pd_gb_icons_use(gb_icons_of(g->cfg));
    bool ok = pd_gb_icon(g, species, out);
    pd_gb_icons_use(was);
    return ok;
}

static void gb_font(const struct pd_game* g, const struct pd_config* cfg) {
    pd_gb_dex_use(cfg == &PD_GB_CONFIG_YELLOW ? &GB_DEX_YELLOW : cfg == &PD_GB_CONFIG_RED || cfg == &PD_GB_CONFIG_BLUE ? &GB_DEX_RED : NULL);
    pd_gb_icons_use(gb_icons_of(cfg));
    uint32_t off = 0;
    enum pd_gb_charset cs = PD_GB_CHARS_GEN1;
    if (cfg == &PD_GB_CONFIG_YELLOW) off = 0x04 * 0x4000 + (0x4600 - 0x4000);
    else if (cfg == &PD_GB_CONFIG_RED || cfg == &PD_GB_CONFIG_BLUE) off = 0x04 * 0x4000 + (0x5A80 - 0x4000);
    else if (cfg == &PD_GB_CONFIG_PURE_RED || cfg == &PD_GB_CONFIG_PURE_BLUE || cfg == &PD_GB_CONFIG_PURE_GREEN) { off = 0x04 * 0x4000 + (0x5F00 - 0x4000); cs = PD_GB_CHARS_PURE; }
    else if (cfg == &PD_GB_CONFIG_CRYSTAL || cfg == &PD_GB_CONFIG_CRYSTAL_DE || cfg == &PD_GB_CONFIG_CRYSTAL_CLEAR) { off = 0x3E * 0x4000 + (0x4200 - 0x4000); cs = PD_GB_CHARS_GEN2; }
    else if (cfg == &PD_GB_CONFIG_GOLD || cfg == &PD_GB_CONFIG_SILVER || cfg == &PD_GB_CONFIG_GOLD_DE ||
             cfg == &PD_GB_CONFIG_SILVER_DE) { off = 0x3E * 0x4000 + (0x42F2 - 0x4000); cs = PD_GB_CHARS_GEN2; }
    else if (cfg == &PD_GB_CONFIG_PRISM) { off = 0x3D * 0x4000 + (0x720D - 0x4000); cs = PD_GB_CHARS_GEN2; }
    else if (cfg->gb->polished) {
        cs = PD_GB_CHARS_POLISHED;
        for (const struct pd_gb_font_at* p = pd_gb_polished_fonts; p->sha1; p++)
            if (!strcmp(p->sha1, g->sha1)) off = p->off;
    }
    // The companion keeps the GBA font in a Game Boy game too (the user's call: the cart's 8x8 letters read poorly at the
    // companion's size); the font's address stays mapped for when a page wants the game's own letters.
    (void) off;
    (void) cs;
    pd_gb_font_use(NULL, 0, PD_GB_CHARS_GEN1);
}

// The retail carts (USA / Europe) detect's configs are for: GameTitles.RETAIL.
static const char* const RETAIL_SHA1S[] = {
    "41cb23d8dccc8ebd7c649cd8fbb58eeace6e2fdc", // FireRed rev 0
    "dd5945db9b930750cb39d00c84da8571feebf417", // FireRed rev 1
    "574fa542ffebb14be69902d1d36f1ec0a4afd71e", // LeafGreen rev 0
    "7862c67bdecbe21d1d69ce082ce34327e1c6ed5e", // LeafGreen rev 1
    "f3ae088181bf583e55daf962a92bb46f4f1d07b7", // Emerald
};

// A collection's dump of a retail cart (the app's RETAIL_DUMPS, RetailDumpsGen.kt): bytes [0, end) with the
// ranges zeroed hash to sha1 - the end's padding trimmed, the save code patched, the wait states changed.
struct retail_dump {
    const char* code;
    int rev;
    uint32_t end;
    uint32_t ranges[6][2]; // [from, to)
    const char* sha1;
};
static const struct retail_dump RETAIL_DUMPS[] = {
    {"BPRE", 0, 0xEB0B1E,
     {{0xC4, 0xCA}, {0x460, 0x464}, {0x1DE824, 0x1DF128}, {0x415BFF, 0x415C8F}, {0x6FBEB8, 0x6FC03C}, {0x71A23C, 0xD00000}},
     "7c5ed3b3ce796ef2ef05878b31836b090dc7b7b5"},
    {"BPRE", 1, 0xEB0B1E,
     {{0xC4, 0xCA}, {0x470, 0x474}, {0x1DE894, 0x1DF198}, {0x415C6F, 0x415CFF}, {0x6FBF18, 0x6FC09C}, {0x71A29C, 0xD00000}},
     "4b1c9554caf64c58055e7e7202fa5bf99f86bea1"},
    {"BPEE", 0, 0xE3CF51,
     {{0xC4, 0xCA}, {0x470, 0x474}, {0x2E1860, 0x2E2A2C}, {0x5E83B6, 0x5E84D3}, {0x9A3064, 0x9A3234}},
     "09d7e7cbb3cfbf842c7663c63d3c8fb8eb6423f8"},
};

// The hacks (and other versions) the companion reads, by SHA-1: Poller.detect's *_SHA1 cases, one per config the
// 3DS / Linux target generates (gamedata/targets/3ds.toml).
struct known_rom {
    const char* sha1;
    const struct pd_config* cfg;
    enum pd_game_kind kind;
    const char* title;
    enum pd_guide_id guide;
};
static const struct known_rom KNOWN_ROMS[] = {
    // Guessed from the retail layout: the ROM's code reads the same addresses as often as retail's does (unverified on a save,
    // except Altered Emerald). Scorched Silver, below, reads none of them.
    {"b1d5feccdf9f1b2b025c5ff6062ce97134b1d0e7", &PD_CONFIG_EMERALD, PD_GAME_EMERALD, "Pokémon Altered Emerald (unverified)",
     PD_GUIDE_NONE},
    {"6650b2f7f2b7aa0c880061e0e362bbdb9ab999c6", &PD_CONFIG_EMERALD, PD_GAME_EMERALD, "Pokémon Delta Emerald (unverified)",
     PD_GUIDE_NONE},
    {"186449f6208675af4d8cfe4ace5afbf5186cea6d", &PD_CONFIG_SAPPHIRE, PD_GAME_EMERALD, "Pokémon Royal Sapphire (unverified)",
     PD_GUIDE_NONE},
    {"cbd71af65ee3dcd53280a6a12014bfb11e8f626a", &PD_CONFIG_EMERALD_LEGACY, PD_GAME_EMERALD, "Pokémon Emerald Legacy",
     PD_GUIDE_EMERALD_LEGACY},
    {"a7c4e34fafb53f2d5283eb6d43dad285c0dd40a8", &PD_CONFIG_EMERALD_KAIZO, PD_GAME_EMERALD, "Pokémon Emerald Kaizo",
     PD_GUIDE_EMERALD_KAIZO},
    {"e10105d8544469c6a11ca2cf510289981df3c3b0", &PD_CONFIG_GLAZED, PD_GAME_EMERALD, "Pokémon Glazed",
     PD_GUIDE_GLAZED},
    {"3cbd5a2e72ce60cfae1e0c28d83e01f855c51537", &PD_CONFIG_CELIA, PD_GAME_FIRERED, "Pokémon Celia's Stupid Romhack",
     PD_GUIDE_CELIA},
    {"8bac897de515f88e6ce92d0712ce2c018a394b37", &PD_CONFIG_ORANGE_ISLANDS, PD_GAME_FIRERED, "Pokémon Orange Islands",
     PD_GUIDE_ORANGE_ISLANDS},
    {"d2e3800e69e44c9649c3d9a15dc1cd12c1d90501", &PD_CONFIG_ORANGE_ISLANDS, PD_GAME_FIRERED, "Pokémon Orange Islands",
     PD_GUIDE_ORANGE_ISLANDS},
    {"7eca3ef1580e21b96027b721ecd3ba1aa36a6ea2", &PD_CONFIG_CLOVER, PD_GAME_FIRERED, "Pokémon Clover", PD_GUIDE_NONE},
    {"d2440fd6bae5a12dfc3cecc129b9bbff22d74b2e", &PD_CONFIG_ELYSIUM_A, PD_GAME_FIRERED, "Pokémon Elysium (Part A)", PD_GUIDE_NONE},
    {"71bf40178a1f5c69dc1c22099623434ba1e74318", &PD_CONFIG_ELYSIUM_B, PD_GAME_FIRERED, "Pokémon Elysium (Part B)", PD_GUIDE_NONE},
    {"3b6c51d8fb6b513bdd01b7bda3ed8965bc985d58", &PD_CONFIG_ULTRA_VIOLET, PD_GAME_FIRERED, "Pokémon Ultra Violet",
     PD_GUIDE_ULTRA_VIOLET},
    {"033d05374ae34eb84fae62c693ca8f3da23dd1bd", &PD_CONFIG_ROCKET_EDITION, PD_GAME_FIRERED, "Pokémon FireRed Rocket Edition",
     PD_GUIDE_ROCKET_EDITION},
    {"1ee1557db1e4c2e0e94c6306efcc40506bc40cc9", &PD_CONFIG_ASH_GRAY, PD_GAME_FIRERED, "Pokémon Ash Gray",
     PD_GUIDE_ASH_GRAY},
    {"92ed82145c013069472153391c7aab1cfbf37b75", &PD_CONFIG_ASH_GRAY, PD_GAME_FIRERED, "Pokémon Ash Gray Fork Bug Fix",
     PD_GUIDE_ASH_GRAY},
    {"d5b1e77975fcda831e0e9a7b527906bf3f40ecd0", &PD_CONFIG_GAIA, PD_GAME_FIRERED, "Pokémon Gaia",
     PD_GUIDE_GAIA},
    {"8745ddbdbfadf6abaf66de4e9055923b62eb4668", &PD_CONFIG_ODYSSEY, PD_GAME_FIRERED, "Pokémon Odyssey",
     PD_GUIDE_ODYSSEY},
    {"00e70c0384a5f1698588034201fd5b849d3542e2", &PD_CONFIG_AMETHYST, PD_GAME_FIRERED, "Pokémon Amethyst",
     PD_GUIDE_AMETHYST},
    {"91291aade04b4b111cd03ae7b6e2ff460e1edd8a", &PD_CONFIG_AMETHYST_V1_4_1, PD_GAME_FIRERED, "Pokémon Amethyst",
     PD_GUIDE_AMETHYST_V141},
    {"b43db8fec159324f8eef63d779a19d618d30d3c1", &PD_CONFIG_AMETHYST_V1_4_3, PD_GAME_FIRERED, "Pokémon Amethyst",
     PD_GUIDE_AMETHYST_V143},
    {"25f8840ecb58e584edf18ffde35f845e94f3f17c", &PD_CONFIG_GS_CHRONICLES, PD_GAME_FIRERED, "Pokémon GS Chronicles",
     PD_GUIDE_GS_CHRONICLES},
    {"dcbeb6ca23a566b8ebff7979acfbe49fc2182355", &PD_CONFIG_SUPER_DARK_WORSHIP, PD_GAME_FIRERED, "Pokémon Super Dark Worship",
     PD_GUIDE_NONE},
    {"bc9abacb849d622ef7d7692c55bcc2b08140a0ad", &PD_CONFIG_AZOTH, PD_GAME_FIRERED, "Pokémon Azoth", PD_GUIDE_NONE},
    {"52aeda81ffe21d0e130d706d5ac5381d8d922425", &PD_CONFIG_AZOTH, PD_GAME_FIRERED, "Pokémon Azoth", PD_GUIDE_NONE}, // Beta 32
    {"b0d6b91356ee4d4c8f8c70020fe0352c391a12e2", &PD_CONFIG_RHYTHM, PD_GAME_FIRERED, "Pokémon Rhythm", PD_GUIDE_NONE},
    {"6df2b5dcf6bcea936c643929146b336246c4a210", &PD_CONFIG_RHYTHM_V1_6_0, PD_GAME_FIRERED, "Pokémon Rhythm", PD_GUIDE_NONE},
    {"34d5478fd6d91e3081b7d46bfbbb7b68f47a10a0", &PD_CONFIG_RHYTHM_V1_7_1, PD_GAME_FIRERED, "Pokémon Rhythm", PD_GUIDE_NONE},
    {"9e8256086f1e41ac137ccd895444e93ee3fc4132", &PD_CONFIG_CRYSTAL_ADVANCE_REDUX, PD_GAME_FIRERED,
     "Pokémon Crystal Advance Redux", PD_GUIDE_NONE},
    {"c34a4401f2fe86c515fc6d9a6d231224a98f55d5", &PD_CONFIG_FRLG_PLUS, PD_GAME_FIRERED, "Pokémon FireRed & LeafGreen+",
     PD_GUIDE_NONE},
    {"7f557088fa4645da181e08e51a9dc4b7559cb16f", &PD_CONFIG_AZUL_AGUA, PD_GAME_FIRERED, "Pokémon Azul Agua", PD_GUIDE_NONE},
    {"ab3bc012598d73dce965450df79893aeff97c834", &PD_CONFIG_MODERN_EMERALD, PD_GAME_EMERALD, "Pokémon Modern Emerald",
     PD_GUIDE_NONE},
    {"8decf0571ba3f17d31c76168346e240a14e248ce", &PD_CONFIG_EPSILON_EMERALD, PD_GAME_EMERALD, "Pokémon Epsilon Emerald",
     PD_GUIDE_NONE},
    {"fec5d3190cf396fa21d4bed815f088289501a78d", &PD_CONFIG_EPSILON_EMERALD_V1_0_3, PD_GAME_EMERALD, "Pokémon Epsilon Emerald",
     PD_GUIDE_NONE},
    {"879133929202eb7adf6bd130e0dcf233c89c85f9", &PD_CONFIG_EPSILON_EMERALD_V1_0_4, PD_GAME_EMERALD, "Pokémon Epsilon Emerald",
     PD_GUIDE_NONE},
    {"1ee631faecf8aad1c7c12fe12cdb96d6e308a21b", &PD_CONFIG_EPSILON_EMERALD_V1_0_5, PD_GAME_EMERALD, "Pokémon Epsilon Emerald",
     PD_GUIDE_NONE},
    {"5efff35296f6510b56400861514a03d5887e8fa7", &PD_CONFIG_EPSILON_EMERALD_V1_0_6, PD_GAME_EMERALD, "Pokémon Epsilon Emerald",
     PD_GUIDE_NONE},
    // Light Platinum+ is Ruby rev 0 edited in place: without these its header reads it as Ruby, with Ruby's names and places.
    {"06efa7979977e0020f38787b62077d1e4e2a7cfc", &PD_CONFIG_LIGHT_PLATINUM, PD_GAME_EMERALD, "Pokémon Light Platinum",
     PD_GUIDE_NONE},
    {"a4dc4641d54b41bda3a89b6180a3d2cb86b3f24e", &PD_CONFIG_LIGHT_PLATINUM_B, PD_GAME_EMERALD, "Pokémon Light Platinum",
     PD_GUIDE_NONE},
    {"ff84d28fd4facb4f137d5ab96864bbd6e238cbe2", &PD_CONFIG_LIGHT_PLATINUM_ORIGINAL, PD_GAME_EMERALD, "Pokémon Light Platinum",
     PD_GUIDE_NONE},
    {"20dfaea1d5317cf95fe0b493208edce7d50b865f", &PD_CONFIG_GHOST_GREY, PD_GAME_FIRERED, "Pokémon Ghost Grey",
     PD_GUIDE_GHOST_GREY},
    {"74337272566a74625d6dedefe47d2d153eb48ec1", &PD_CONFIG_GHOST_GREY, PD_GAME_FIRERED, "Pokémon Ghost Grey",
     PD_GUIDE_GHOST_GREY},
    {"0dafc0116b74406a2df491e26ccb40dd362fb0b7", &PD_CONFIG_GHOST_GREY, PD_GAME_FIRERED, "Pokémon Ghost Grey",
     PD_GUIDE_GHOST_GREY},
    {"afe4c8e0f9c7186860fcea5f25d8318f5d7929b9", &PD_CONFIG_SWORD_SHIELD, PD_GAME_FIRERED, "Pokémon Sword and Shield Ultimate Plus",
     PD_GUIDE_SWORD_SHIELD},
    {"daa2f89934d2c0447d5271dabeba86bfba04e1fd", &PD_CONFIG_SWORD_SHIELD, PD_GAME_FIRERED, "Pokémon Sword and Shield Ultimate Plus",
     PD_GUIDE_SWORD_SHIELD},
    {"4858cc3d7b335bb5eed553861d7a4a17bad9ce2c", &PD_CONFIG_SWORD_SHIELD, PD_GAME_FIRERED, "Pokémon Sword and Shield Ultimate Plus",
     PD_GUIDE_SWORD_SHIELD},
    {"932323d1fa3732d8673d1319fa86ed4df41087b9", &PD_CONFIG_SWORD_SHIELD, PD_GAME_FIRERED, "Pokémon Sword and Shield Ultimate Plus",
     PD_GUIDE_SWORD_SHIELD},
    {"964f951a0fdaf209e4ea1344883ef0d557bb3a80", &PD_CONFIG_RADICAL_RED, PD_GAME_FIRERED, "Pokémon Radical Red",
     PD_GUIDE_RADICAL_RED},
    {"b4776b82a4c7915d0fadeaa27e013523f99dfd94", &PD_CONFIG_UNBOUND, PD_GAME_FIRERED, "Pokémon Unbound",
     PD_GUIDE_UNBOUND},
    {"0ce2a880aa097f1dce4e1db8ee513d0e82d15859", &PD_CONFIG_UNBOUND_FR, PD_GAME_FIRERED, "Pokémon Unbound",
     PD_GUIDE_UNBOUND},
    {"8114e0f81eb3581f699c74a5891c7b75a130269d", &PD_CONFIG_UNBOUND_IT, PD_GAME_FIRERED, "Pokémon Unbound",
     PD_GUIDE_UNBOUND},
    {"e7573638cd25aa455b933090775de42338a0dcd7", &PD_CONFIG_UNBOUND_ES, PD_GAME_FIRERED, "Pokémon Unbound",
     PD_GUIDE_UNBOUND},
    {"945c6532be1a1bc066b09f37055d8e112c2d685d", &PD_CONFIG_UNBOUND_DE, PD_GAME_FIRERED, "Pokémon Unbound",
     PD_GUIDE_UNBOUND},
    {"8f47e43555917e33823d3f69efb1b765f9db0896", &PD_CONFIG_UNBOUND_DE, PD_GAME_FIRERED, "Pokémon Unbound",
     PD_GUIDE_UNBOUND},
    {"4f9d1c691828f62c227f9678eed92fe9d2c82905", &PD_CONFIG_UNBOUND_ES_ZA, PD_GAME_FIRERED, "Pokémon Unbound",
     PD_GUIDE_UNBOUND},
    {"5a4354488753896608125d4dbdaa33451b1fbeb7", &PD_CONFIG_UNBOUND_ZA, PD_GAME_FIRERED, "Pokémon Unbound",
     PD_GUIDE_UNBOUND},
    {"1d20091c4d936f5eb122db8780554dd0829ffb63", &PD_CONFIG_IMPERIUM, PD_GAME_EMERALD, "Pokémon Emerald Imperium",
     PD_GUIDE_IMPERIUM},
    {"3fa8e61ec1727cc51540c54677623f736a446e1b", &PD_CONFIG_TMT2, PD_GAME_EMERALD, "Pokémon Too Many Types 2",
     PD_GUIDE_TMT2},
    {"8a6940ae3fb9a27577ab24833d7c928eb4d8db87", &PD_CONFIG_TMT2, PD_GAME_EMERALD, "Pokémon Too Many Types 2 (unverified)",
     PD_GUIDE_TMT2},
    {"be5033598e91d0e80fa93e551406f02a7876d7c2", &PD_CONFIG_RECHARGED_YELLOW_V1_8_0, PD_GAME_FIRERED, "Pokémon Recharged Yellow",
     PD_GUIDE_RECHARGED_YELLOW_V180},
    {"ac30d1ed80e75104a3fb92f71e2b9a51c26e80c8", &PD_CONFIG_RECHARGED_YELLOW_V1_9_0, PD_GAME_FIRERED, "Pokémon Recharged Yellow",
     PD_GUIDE_RECHARGED_YELLOW_V190},
    {"7d9fae6cf31c07bc7fa5cf7afe137ad5385cefb1", &PD_CONFIG_RECHARGED_YELLOW_V1_9_4, PD_GAME_FIRERED, "Pokémon Recharged Yellow",
     PD_GUIDE_RECHARGED_YELLOW_V194},
    {"ed60654d7525ba005bfc8f799bf0ecba2ef08a2e", &PD_CONFIG_RECHARGED_YELLOW_V1_9_7, PD_GAME_FIRERED, "Pokémon Recharged Yellow",
     PD_GUIDE_RECHARGED_YELLOW},
    {"b9f4d332d30fc88c379f9e037f9eae3b2755ead4", &PD_CONFIG_SEAGLASS, PD_GAME_EMERALD, "Pokémon Emerald Seaglass",
     PD_GUIDE_SEAGLASS},
    {"7dcdc7e280bc4631487e13dd37e6e0cea04adea6", &PD_CONFIG_LAZARUS, PD_GAME_EMERALD, "Pokémon Lazarus",
     PD_GUIDE_LAZARUS},
    {"60182b934d2e8eb3eef226a9bbc25e5df6becd4f", &PD_CONFIG_WISHES, PD_GAME_EMERALD, "Pokémon Wishes of Tomorrow",
     PD_GUIDE_WISHES},
    {"06e79d12afa578db97c23c1f7ba771fe2f8fe905", &PD_CONFIG_MARIOMON_V1_5_2, PD_GAME_EMERALD, "Super Mariomon",
     PD_GUIDE_MARIOMON},
    {"831fe0f97301f17b24a9cd4a64ef0520835c4dde", &PD_CONFIG_MARIOMON_V1_5_1, PD_GAME_EMERALD, "Super Mariomon",
     PD_GUIDE_MARIOMON},
    {"c2ee8cc6b0a80bde0f4fb0d4a2e1fb984bccec77", &PD_CONFIG_MARIOMON_V1_4_2, PD_GAME_EMERALD, "Super Mariomon",
     PD_GUIDE_MARIOMON},
    {"043512c2497871c018df606fb90ffbd4c81430f4", &PD_CONFIG_MARIOMON_V1_3, PD_GAME_EMERALD, "Super Mariomon",
     PD_GUIDE_MARIOMON},
    {"08d1c275c0ba4d559b33427292702d61ad49fb5c", &PD_CONFIG_MARIOMON_V1_2_2, PD_GAME_EMERALD, "Super Mariomon",
     PD_GUIDE_MARIOMON},
    {"43dd208b23eade69aa3384301e934ecafbf6c2b3", &PD_CONFIG_MARIOMON_V1_2_1, PD_GAME_EMERALD, "Super Mariomon",
     PD_GUIDE_MARIOMON},
    {"81bd0f4bfa1c04ab2c6faab1bddd10e8a390ea77", &PD_CONFIG_ROWE, PD_GAME_EMERALD, "Pokémon R.O.W.E.",
     PD_GUIDE_NONE},
    {"40780347d0b4df6bf491eaf12603e5422caee677", &PD_CONFIG_TEAM_ROCKET, PD_GAME_EMERALD, "Pokémon Team Rocket Edition",
     PD_GUIDE_TEAM_ROCKET},
    {"0d8bdaeeca0856175037a75679c1a2b73ad2b68a", &PD_CONFIG_TEAM_ROCKET_V3, PD_GAME_EMERALD,
     "Pokémon Team Rocket Edition 2026", PD_GUIDE_TEAM_ROCKET},
    {"32d9e438ab791a0477fffe9f1cca750cab5a4a80", &PD_CONFIG_TEAM_ROCKET_V3_1, PD_GAME_EMERALD,
     "Pokémon Team Rocket Edition 2026", PD_GUIDE_TEAM_ROCKET},
    {"20e91aecb3243eea7cd610659846f37062f5d709", &PD_CONFIG_DREAMSTONE, PD_GAME_EMERALD, "Pokémon Dreamstone Mysteries",
     PD_GUIDE_DREAMSTONE},
    {"ea5d369cc8a31cbf1cfacb7c9470ea670f08957b", &PD_CONFIG_SOULGOLD, PD_GAME_EMERALD, "Pokémon SoulGold",
     PD_GUIDE_SOULGOLD},
    {"805d880ee229fb6dc3ce03d7b03baf48f0d759d0", &PD_CONFIG_SOULGOLD_V1_2, PD_GAME_EMERALD, "Pokémon SoulGold",
     PD_GUIDE_SOULGOLD},
    {"5d6a036260fdbde96f85b5c1b92d0256d3aebafb", &PD_CONFIG_SOULGOLD_V1_2B, PD_GAME_EMERALD, "Pokémon SoulGold",
     PD_GUIDE_SOULGOLD},
    {"2be7c99aa473308debe1d03ff2015bab7d9addb5", &PD_CONFIG_SOULGOLD_V1_2C, PD_GAME_EMERALD, "Pokémon SoulGold",
     PD_GUIDE_SOULGOLD},
    {"32988f918ca09923466ae3bc5bbfe5f2a771c728", &PD_CONFIG_SOULGOLD_V1_2_1, PD_GAME_EMERALD, "Pokémon SoulGold",
     PD_GUIDE_SOULGOLD},
    {"dacb6e40e7f572ddefd2dfa10e99c0da6835b062", &PD_CONFIG_SOULGOLD_V1_2_1, PD_GAME_EMERALD, "Pokémon SoulGold",
     PD_GUIDE_SOULGOLD},
    {"62bb900925118796fb963b7df92d02cb548c404e", &PD_CONFIG_LETS_GO_PIKACHU, PD_GAME_FIRERED, "Pokémon Let's Go Pikachu",
     PD_GUIDE_LETS_GO},
    {"11f6ee3890a0aaeb95903471ec73413c846e86fc", &PD_CONFIG_LETS_GO_PIKACHU, PD_GAME_FIRERED,
     "Pokémon Let's Go Pikachu (Translation Only)", PD_GUIDE_LETS_GO},
    {"4a41d539cbf6108cfe3344db5ba997fc5660d77d", &PD_CONFIG_LETS_GO_EEVEE, PD_GAME_FIRERED, "Pokémon Let's Go Eevee",
     PD_GUIDE_LETS_GO},
    {"5b6146adec1a30f88c565e8f555ab7a578825598", &PD_CONFIG_LETS_GO_EEVEE, PD_GAME_FIRERED,
     "Pokémon Let's Go Eevee (Translation Only)", PD_GUIDE_LETS_GO},
    {"ae1c4be9be8d706bb989602bc05731203d42860d", &PD_CONFIG_MONOMYTH, PD_GAME_EMERALD, "Pokémon Monomyth",
     PD_GUIDE_MONOMYTH},
    {"eb660caffbc26e1f09f86714d03af4c3eccd9e4d", &PD_CONFIG_MONOMYTH_V1_1, PD_GAME_EMERALD, "Pokémon Monomyth",
     PD_GUIDE_MONOMYTH},
    {"742e62ffa5a8d607171fdb8477eb1f417dc36086", &PD_CONFIG_MONOMYTH_V1_2, PD_GAME_EMERALD, "Pokémon Monomyth",
     PD_GUIDE_MONOMYTH_V1_2},
    {"07f9c0735b2e26778f4844daad29743fdd64dc45", &PD_CONFIG_GEN3_EVOLVED_V1_0_0, PD_GAME_EMERALD, "Pokémon Generation 3 Evolved",
     PD_GUIDE_NONE},
    {"35dd71e1831e39ca6ac5ec1f76a49eaab9812095", &PD_CONFIG_GEN3_EVOLVED_V1_0_17, PD_GAME_EMERALD, "Pokémon Generation 3 Evolved",
     PD_GUIDE_NONE},
    {"558de0902cc92f67d10f0524724a46a37afbe003", &PD_CONFIG_GEN3_EVOLVED, PD_GAME_EMERALD, "Pokémon Generation 3 Evolved",
     PD_GUIDE_NONE},
    {"26d9feea3e8dde937a6f43ebb24758e515be8a61", &PD_CONFIG_GEN3_EVOLVED_V1_0_26, PD_GAME_EMERALD, "Pokémon Generation 3 Evolved",
     PD_GUIDE_NONE},
    {"18624b59e398eb1406d236150bfac2c685e84c45", &PD_CONFIG_HNS_LEGENDS, PD_GAME_EMERALD, "Pokémon Heart and Soul Legends",
     PD_GUIDE_NONE},
    {"6dae8b08bc7b50f294a6e5823bf7d01f636e3354", &PD_CONFIG_HNS_LEGENDS_M8_1B, PD_GAME_EMERALD, "Pokémon Heart and Soul Legends",
     PD_GUIDE_NONE},
    {"60eeefa2f55c689b5004b95ee8959279ee78f183", &PD_CONFIG_HNS_LEGENDS_M9_17F, PD_GAME_EMERALD, "Pokémon Heart and Soul Legends",
     PD_GUIDE_NONE},
    {"31ba55bedc00addf7104debf0e47ca29a6483fd7", &PD_CONFIG_PISCES, PD_GAME_EMERALD, "Pokémon Pisces", PD_GUIDE_NONE},
    {"d3361269f980993e7765e1e52b6f7be7009b3e9c", &PD_CONFIG_PLATINUM_EMERALD, PD_GAME_EMERALD, "Pokémon Platinum Emerald",
     PD_GUIDE_NONE},
    {"5cb695eecae1c7edcacb9d299edd9fe542e00db9", &PD_CONFIG_PLATINUM_EMERALD_V0_54_8, PD_GAME_EMERALD, "Pokémon Platinum Emerald",
     PD_GUIDE_NONE},
    {"2b0b608666cc2d553ce08d88fa76dce1fa577e51", &PD_CONFIG_CERULEUM, PD_GAME_EMERALD, "Pokémon Ceruleum", PD_GUIDE_NONE},
    {"1e27af00f8969375428a4393faccc87eebb93dca", &PD_CONFIG_CERULEUM_ALT, PD_GAME_EMERALD, "Pokémon Ceruleum", PD_GUIDE_NONE},
    {"8df1c9720842c668448d5ad880e9c48bb29d7200", &PD_CONFIG_RECORDKEEPERS, PD_GAME_EMERALD, "Pokémon RecordKeepers", PD_GUIDE_NONE},
    {"4234507f92101a322aa5c0518a6aa1f1fe807832", &PD_CONFIG_OOPS_ALL_EEVEES, PD_GAME_FIRERED, "Pokémon Oops All Eevees!",
     PD_GUIDE_NONE},
    {"79ee6df0869c1773c8c6a5f764afc1f8d833d8bb", &PD_CONFIG_HEART_AND_SOUL, PD_GAME_EMERALD, "Pokémon Heart and Soul",
     PD_GUIDE_HEART_AND_SOUL},
    {"d0658315da1e8827f66f15c3d3a000fe747e163e", &PD_CONFIG_QUETZAL_V9_0, PD_GAME_EMERALD, "Pokémon Quetzal",
     PD_GUIDE_QUETZAL},
    {"fe346b5b0eb022e3a103f81e7dcefba6f1dc542f", &PD_CONFIG_QUETZAL_V9_0_ES, PD_GAME_EMERALD, "Pokémon Quetzal",
     PD_GUIDE_QUETZAL},
    {"c108cec750a35775084c0806cc704d8abd1994e7", &PD_CONFIG_QUETZAL_V9_1, PD_GAME_EMERALD, "Pokémon Quetzal",
     PD_GUIDE_QUETZAL},
    {"ff008b70b6f2b330da9ffa8a405fc951a9e54147", &PD_CONFIG_QUETZAL_V9_1_ES, PD_GAME_EMERALD, "Pokémon Quetzal",
     PD_GUIDE_QUETZAL},
    {"6806c7146aff457a4be85ef2030e9ddcdb17b665", &PD_CONFIG_QUETZAL_V0_8_4, PD_GAME_EMERALD, "Pokémon Quetzal",
     PD_GUIDE_QUETZAL_V084},
    {"b6542c7dbb40cf6ea96714a7a0e30cb468102861", &PD_CONFIG_QUETZAL_V0_8_4_ES, PD_GAME_EMERALD, "Pokémon Quetzal",
     PD_GUIDE_QUETZAL_V084},
    {"f1035f615c13c46394a18fa99181c24c3cd15e12", &PD_CONFIG_MOEMON_QUETZAL_V0_8_4, PD_GAME_EMERALD, "Moemon Quetzal",
     PD_GUIDE_QUETZAL_V084},
    {"ae5d88bb823a8f9d0d07e8784da2376ff7c1ae43", &PD_CONFIG_MOEMON_QUETZAL_V0_8_4_ES, PD_GAME_EMERALD, "Moemon Quetzal",
     PD_GUIDE_QUETZAL_V084},
    {"67f44fb4cdbb16c0d1a495ac219f2979b1e3005f", &PD_CONFIG_RECHARGED_EMERALD_V2_2_5, PD_GAME_EMERALD, "Pokémon Recharged Emerald",
     PD_GUIDE_RECHARGED_EMERALD},
    {"56c9777215f5be627f7c3099e68985aefc10f2b7", &PD_CONFIG_RECHARGED_EMERALD_V2_2_8, PD_GAME_EMERALD, "Pokémon Recharged Emerald",
     PD_GUIDE_RECHARGED_EMERALD},
    {"08b9c7903ae4c4e26d80ef945a90c004ae1e0ebb", &PD_CONFIG_RECHARGED_EMERALD_REBALANCED_V2_2_8, PD_GAME_EMERALD, "Pokémon Recharged Emerald Rebalanced",
     PD_GUIDE_RECHARGED_EMERALD},
    {"7600af1fe08444c850c3c1227fd7dfd81336ae8e", &PD_CONFIG_EMERALD_ROGUE, PD_GAME_EMERALD, "Pokémon Emerald Rogue EX",
     PD_GUIDE_NONE},
    {"2f3e17e55c6afe23da97ec0f96a067eeb142ad15", &PD_CONFIG_ELITE_REDUX_V2_65_4_1B, PD_GAME_EMERALD,
     "Pokémon Elite Redux", PD_GUIDE_ELITE_REDUX},
    {"5b38a681b6924ef3e0bb9f6cfbf22426c4c4e523", &PD_CONFIG_ELITE_REDUX_V2_65_3B, PD_GAME_EMERALD,
     "Pokémon Elite Redux", PD_GUIDE_ELITE_REDUX},
    {"2528d43021b28e71a11736cfbf2ae683100ffbc9", &PD_CONFIG_ELITE_REDUX_V2_65_5_2B, PD_GAME_EMERALD,
     "Pokémon Elite Redux", PD_GUIDE_ELITE_REDUX},
    // Guessed: builds the app doesn't list, matched to the neighbour whose addresses they most plausibly share.
    {"411e9023cefae108e6cc28be493e3fd91e9aba6e", &PD_CONFIG_AMETHYST_V1_4_1, PD_GAME_FIRERED,
     "Pokémon Amethyst 1.4.3 (unverified)", PD_GUIDE_AMETHYST_V141},
    {"5b93702f0e464df37b01500d4716d59f05c0425e", &PD_CONFIG_QUETZAL_V9_1, PD_GAME_EMERALD,
     "Moemon Quetzal 0.9.1 (unverified)", PD_GUIDE_QUETZAL},
    {NULL, NULL, PD_GAME_NONE, NULL, PD_GUIDE_NONE},
};

static bool retail_dump(const struct pd_game* g) {
    for (size_t i = 0; i < sizeof RETAIL_DUMPS / sizeof *RETAIL_DUMPS; i++) {
        const struct retail_dump* d = &RETAIL_DUMPS[i];
        if (strcmp(d->code, g->code) || d->rev != g->revision || g->romSize < d->end || g->romSize > 0x1000000) continue;
        static uint8_t chunk[1 << 16];
        struct pd_sha1 s;
        char hex[41];
        pd_sha1_init(&s);
        for (uint32_t off = 0; off < d->end; off += sizeof chunk) {
            uint32_t len = d->end - off < sizeof chunk ? d->end - off : sizeof chunk;
            pk_rom_touch(g->rom + off, len);
            memcpy(chunk, g->rom + off, len);
            for (int r = 0; r < 6 && d->ranges[r][1]; r++) {
                uint32_t a = d->ranges[r][0] > off ? d->ranges[r][0] : off;
                uint32_t z = d->ranges[r][1] < off + len ? d->ranges[r][1] : off + len;
                if (a < z) memset(chunk + (a - off), 0, z - a);
            }
            pd_sha1_update(&s, chunk, len);
        }
        pd_sha1_hex(&s, hex);
        if (!strcmp(hex, d->sha1)) return true;
    }
    return false;
}

static void identify(struct pd_game* g) {
    pd_gb_font_use(NULL, 0, PD_GB_CHARS_GEN1);
    pd_gb_icons_use(NULL);
    pd_gb_dex_use(NULL);
    if (!g->rom) return;
    // A Game Boy cart (the Nintendo logo at 0x104, and no GBA header's 0x96 at 0xB2): which one waits for its hash.
    // The logo is past the 0xC0 header pd_game_detect gets, so it is tested here, with the whole ROM.
    pk_rom_touch(g->rom, g->romSize < 0x150 ? g->romSize : 0x150);
    if (g->romSize >= 0x150 && g->rom[0xB2] != 0x96 && g->rom[0x104] == 0xCE && g->rom[0x105] == 0xED &&
        g->rom[0x106] == 0x66) {
        g->kind = PD_GAME_GB;
        g->cfg = NULL;
        g->title = "Game Boy ROM";
        g->unsupported = "Not a Game Boy game the companion knows";
    }
    // A host that already knows the file's hash (the 3DS library's cache, by size and time) passes it in: hashing a
    // 32 MB ROM took a 3DS about a second of every start.
    bool known = strlen(g->sha1) == 40;
    for (int i = 0; known && i < 40; i++) known = (g->sha1[i] >= '0' && g->sha1[i] <= '9') || (g->sha1[i] >= 'a' && g->sha1[i] <= 'f');
    if (!known) {
        struct pd_sha1 s;
        pd_sha1_init(&s);
        for (size_t off = 0, n; off < g->romSize; off += n) {
            n = g->romSize - off < PK_ROM_PIECE ? g->romSize - off : PK_ROM_PIECE;
            pk_rom_touch(g->rom + off, n);
            pd_sha1_update(&s, g->rom + off, n);
        }
        pd_sha1_hex(&s, g->sha1);
    }
    g->shinyBelow = 0;
    g->shinyPlaintext = g->shinyNational = g->shinyRetail = false;
    g->retail = false;
    g->guessed = false;
    for (const struct pd_shiny_rom* r = pd_shiny_roms; r->sha1; r++)
        if (!strcmp(r->sha1, g->sha1)) {
            g->shinyBelow = r->below;
            g->shinyPlaintext = r->plaintext;
            g->shinyNational = r->national;
            g->shinyRetail = r->retail;
        }

    for (const struct unsupported_rom* u = UNSUPPORTED_ROMS; u->sha1; u++) {
        if (strcmp(u->sha1, g->sha1)) continue;
        g->cfg = NULL;
        g->guide = PD_GUIDE_NONE;
        g->title = u->title;
        g->unsupported = u->why;
        g->pickable = false; // a game PokeDaisy turns away (blocked, or known not to read) gets no picker
        return;
    }
    if (g->kind == PD_GAME_GB) {
        for (const struct gb_rom* r = GB_ROMS; r->sha1; r++) {
            if (strcmp(r->sha1, g->sha1)) continue;
            g->cfg = r->cfg;
            g->title = r->title;
            g->guide = r->cfg == &PD_GB_CONFIG_RED || r->cfg == &PD_GB_CONFIG_RED_GEN2_GRAPHICS ? PD_GUIDE_GB_RED :
                       r->cfg == &PD_GB_CONFIG_BLUE ? PD_GUIDE_GB_BLUE :
                       r->cfg == &PD_GB_CONFIG_YELLOW_GEN2_GRAPHICS || r->cfg == &PD_GB_CONFIG_YELLOW || r->cfg == &PD_GB_CONFIG_YELLOW_DE || r->cfg == &PD_GB_CONFIG_YELLOW_FR ||
                       r->cfg == &PD_GB_CONFIG_YELLOW_IT || r->cfg == &PD_GB_CONFIG_YELLOW_ES ? PD_GUIDE_GB_YELLOW : r->cfg == &PD_GB_CONFIG_CRYSTAL || r->cfg == &PD_GB_CONFIG_CRYSTAL_DE ? PD_GUIDE_GB_CRYSTAL :
                       r->cfg->gb->world ? (r->cfg->gb == &pd_gb_polished ? PD_GUIDE_GB_POLISHED : PD_GUIDE_GB_POLISHED_V330) :
                       r->cfg == &PD_GB_CONFIG_YELLOW_LEGACY ? PD_GUIDE_GB_YELLOW_LEGACY :
                       r->cfg == &PD_GB_CONFIG_CRYSTAL_LEGACY ? PD_GUIDE_GB_CRYSTAL_LEGACY :
                       r->cfg == &PD_GB_CONFIG_GOLD ? PD_GUIDE_GB_GOLD : r->cfg == &PD_GB_CONFIG_SILVER ? PD_GUIDE_GB_SILVER : PD_GUIDE_NONE;
            g->language = r->cfg->gb->language ? r->cfg->gb->language : 'E';
            g->hackMaps = true;
            g->unsupported = NULL;
            gb_font(g, r->cfg);
            return;
        }
        return;
    }
    for (const struct known_rom* k = KNOWN_ROMS; k->sha1; k++) {
        if (strcmp(k->sha1, g->sha1)) continue;
        g->cfg = k->cfg;
        g->kind = k->kind;
        g->title = k->title;
        g->guide = k->guide;
        g->hackMaps = false; // its names: pd_text.mapsecs / mapsecsRom, else its engine's retail ones (the app's activeMapSecData)
        g->unsupported = NULL;
        g->guessed = strstr(k->title, "(unverified)") != NULL;
        g->pickable = false;
        return;
    }
    if (!g->kind || !g->cfg) return; // detect's verdict (a revision past 1, a big hack) stands
    // LeafGreen, Ruby and Sapphire are read by code and revision alone, like the app (OTHER_RETAIL_CODES):
    // only FireRed and Emerald, which most hacks build on, need a retail hash.
    if (strcmp(g->code, "BPRE") && strcmp(g->code, "BPEE")) return;
    // English FireRed / Emerald: retail's shiny check once the hash (or a collection's dump of it) checks out (Poller.kt).
    for (size_t i = 0; i < sizeof RETAIL_SHA1S / sizeof *RETAIL_SHA1S; i++)
        if (!strcmp(RETAIL_SHA1S[i], g->sha1)) { g->shinyBelow = 8; g->retail = true; return; }
    if (retail_dump(g)) { g->shinyBelow = 8; g->retail = true; return; }
    // Retail as Universal Pokemon Randomizer ZX left it (the app's RandomizedRetail): retail's config and guide, what the
    // randomizer changed read from the ROM.
    g->randomized = pd_randomized_match(g);
    if (g->randomized) {
        g->shinyBelow = 8;
        g->retail = true;
        g->title = g->kind == PD_GAME_FIRERED ? "Pokémon FireRed (Randomized)" : "Pokémon Emerald (Randomized)";
        return;
    }
    g->cfg = NULL;
    g->guide = PD_GUIDE_NONE;
    g->title = g->kind == PD_GAME_FIRERED ? "FireRed ROM hack" : "Emerald ROM hack";
    g->unsupported = "Not a version the companion knows";
    g->pickable = true;
}

const struct pd_game_entry* pd_game_entry_for(const char* sha1);

// A second build the export never saw (its ROM wasn't in the folder it ran over) that reads like one it did: that one's
// look, region map and sections, but none of its field-item addresses (the builds' data sits apart). SoulGold v1.2.1's
// second build had no entry, so its MAP stayed empty and the library called it a hack (two 1.7.0 reports, 3DS and Linux).
static const struct pd_game_entry* twin_entry(const char* sha1) {
    static const struct { const char *sha1, *twin; } TWINS[] = {
        {"dacb6e40e7f572ddefd2dfa10e99c0da6835b062", "32988f918ca09923466ae3bc5bbfe5f2a771c728"}, // SoulGold v1.2.1, both builds
    };
    static struct pd_game_entry copy;
    for (size_t i = 0; i < sizeof TWINS / sizeof TWINS[0]; i++) {
        if (strcmp(TWINS[i].sha1, sha1)) continue;
        const struct pd_game_entry* e = pd_game_entry_for(TWINS[i].twin);
        if (!e) return NULL;
        copy = *e;
        copy.sha1 = TWINS[i].sha1;
        copy.fieldCfg = NULL;
        copy.boxSwap = NULL;
        return &copy;
    }
    return NULL;
}

// The app's extras for a ROM (its look, its PC's moves), by SHA-1: pd_games_gen.c's entries are sorted by it.
const struct pd_game_entry* pd_game_entry_for(const char* sha1) {
    int lo = 0, hi = pd_game_entry_count - 1;
    while (lo <= hi) {
        int mid = (lo + hi) / 2;
        int c = strcmp(pd_game_entries[mid].sha1, sha1);
        if (!c) return &pd_game_entries[mid];
        if (c < 0) lo = mid + 1;
        else hi = mid - 1;
    }
    return twin_entry(sha1);
}

// The config with the entry's field items laid over the parts gamedata's leaves empty: FLY (from flyFlagGet to the
// field items), the field items and PC (from fieldVarGet to the end), a bag of its own, USE / GIVE / TAKE.
static struct pd_config merged;

static void overlay(struct pd_game* g, const struct pd_config* add) {
    merged = *g->cfg;
    if (!merged.flyFlagGet && add->flyFlagGet)
        memcpy(&merged.flyFlagGet, &add->flyFlagGet, offsetof(struct pd_config, fieldVarGet) - offsetof(struct pd_config, flyFlagGet));
    if (!merged.fieldVarGet && add->fieldVarGet)
        memcpy(&merged.fieldVarGet, &add->fieldVarGet, sizeof(struct pd_config) - offsetof(struct pd_config, fieldVarGet));
    if (!merged.bag3Off && !merged.itemFlagsOff && (add->bag3Off || add->itemFlagsOff)) {
        merged.bag3Off = add->bag3Off;
        merged.bag3TailOff = add->bag3TailOff;
        merged.bag3SplitAt = add->bag3SplitAt;
        merged.bag3KeyBit = add->bag3KeyBit;
        merged.itemFlagsOff = add->itemFlagsOff;
        merged.itemFlagsCount = add->itemFlagsCount;
        merged.itemPockets = add->itemPockets;
        merged.itemPocketCount = add->itemPocketCount;
    }
    if (!merged.partyFns) merged.partyFns = add->partyFns;
    g->cfg = &merged;
}

// BEST EFFORT's configs, the app's BestEffort.candidates by the same ids and order (keep the two in step; Ghost Grey is
// left out, a blocked game, and a config the 3DS / desktop companion doesn't have yet isn't listed).
static const struct pd_candidate CANDIDATES[] = {
    {"FIRERED_REV1", "FIRERED", "BPR BPG", "Pokémon FireRed", &PD_CONFIG_FIRERED_REV1, PD_GUIDE_FIRERED},
    {"FIRERED_REV0", "FIRERED", "BPR BPG", "Pokémon FireRed (rev 0)", &PD_CONFIG_FIRERED_REV0, PD_GUIDE_FIRERED},
    {"LEAFGREEN_REV1", "FIRERED", "BPR BPG", "Pokémon LeafGreen", &PD_CONFIG_LEAFGREEN_REV1, PD_GUIDE_LEAFGREEN},
    {"LEAFGREEN_REV0", "FIRERED", "BPR BPG", "Pokémon LeafGreen (rev 0)", &PD_CONFIG_LEAFGREEN_REV0, PD_GUIDE_LEAFGREEN},
    {"UNBOUND", "UNBOUND", "BPR BPG", "Pokémon Unbound", &PD_CONFIG_UNBOUND, PD_GUIDE_NONE},
    {"UNBOUND_FR", "UNBOUND", "BPR BPG", "Pokémon Unbound (FR)", &PD_CONFIG_UNBOUND_FR, PD_GUIDE_NONE},
    {"UNBOUND_IT", "UNBOUND", "BPR BPG", "Pokémon Unbound (IT)", &PD_CONFIG_UNBOUND_IT, PD_GUIDE_NONE},
    {"UNBOUND_ES", "UNBOUND", "BPR BPG", "Pokémon Unbound (ES)", &PD_CONFIG_UNBOUND_ES, PD_GUIDE_NONE},
    {"UNBOUND_DE", "UNBOUND", "BPR BPG", "Pokémon Unbound (DE)", &PD_CONFIG_UNBOUND_DE, PD_GUIDE_NONE},
    {"UNBOUND_ES_ZA", "UNBOUND", "BPR BPG", "Pokémon Unbound (ES, ZA Megas)", &PD_CONFIG_UNBOUND_ES_ZA, PD_GUIDE_NONE},
    {"UNBOUND_ZA", "UNBOUND", "BPR BPG", "Pokémon Unbound (ZA Megas)", &PD_CONFIG_UNBOUND_ZA, PD_GUIDE_NONE},
    {"GAIA_V3_2", "GAIA", "BPR BPG", "Pokémon Gaia", &PD_CONFIG_GAIA, PD_GUIDE_NONE},
    {"RADICAL_RED_V4_1", "RADICAL_RED", "BPR BPG", "Pokémon Radical Red", &PD_CONFIG_RADICAL_RED, PD_GUIDE_NONE},
    {"ODYSSEY", "ODYSSEY", "BPR BPG", "Pokémon Odyssey", &PD_CONFIG_ODYSSEY, PD_GUIDE_NONE},
    {"AMETHYST", "AMETHYST", "BPR BPG", "Pokémon Amethyst v1.3", &PD_CONFIG_AMETHYST, PD_GUIDE_NONE},
    {"AMETHYST_V1_4_1", "AMETHYST", "BPR BPG", "Pokémon Amethyst v1.4.1", &PD_CONFIG_AMETHYST_V1_4_1, PD_GUIDE_NONE},
    {"AMETHYST_V1_4_3", "AMETHYST", "BPR BPG", "Pokémon Amethyst v1.4.3", &PD_CONFIG_AMETHYST_V1_4_3, PD_GUIDE_NONE},
    {"CELIA", "CELIA", "BPR BPG", "Celia's Stupid Romhack", &PD_CONFIG_CELIA, PD_GUIDE_NONE},
    {"ORANGE_ISLANDS", "ORANGE_ISLANDS", "BPR BPG", "Pokémon Orange Islands", &PD_CONFIG_ORANGE_ISLANDS, PD_GUIDE_NONE},
    {"ULTRA_VIOLET", "FIRERED", "PUV", "Pokémon Ultra Violet", &PD_CONFIG_ULTRA_VIOLET, PD_GUIDE_NONE},
    {"ELYSIUM_A", "FIRERED", "BPR BPG", "Pokémon Elysium (Part A)", &PD_CONFIG_ELYSIUM_A, PD_GUIDE_NONE},
    {"ELYSIUM_B", "FIRERED", "BPR BPG", "Pokémon Elysium (Part B)", &PD_CONFIG_ELYSIUM_B, PD_GUIDE_NONE},
    {"ROCKET_EDITION", "FIRERED", "BPR BPG", "Pokémon FireRed Rocket Edition", &PD_CONFIG_ROCKET_EDITION, PD_GUIDE_NONE},
    {"ASH_GRAY", "FIRERED", "BPR BPG", "Pokémon Ash Gray", &PD_CONFIG_ASH_GRAY, PD_GUIDE_NONE},
    {"SWORD_SHIELD", "SWORD_SHIELD", "BPR BPG", "Sword and Shield Ultimate Plus", &PD_CONFIG_SWORD_SHIELD, PD_GUIDE_NONE},
    {"GS_CHRONICLES", "GS_CHRONICLES", "BPR BPG", "Pokémon GS Chronicles", &PD_CONFIG_GS_CHRONICLES, PD_GUIDE_NONE},
    {"CRYSTAL_ADVANCE_REDUX", "FIRERED", "BPR BPG", "Pokémon Crystal Advance Redux", &PD_CONFIG_CRYSTAL_ADVANCE_REDUX, PD_GUIDE_NONE},
    {"RHYTHM", "RHYTHM", "BPR BPG", "Pokémon Rhythm v1.4.0", &PD_CONFIG_RHYTHM, PD_GUIDE_NONE},
    {"SUPER_DARK_WORSHIP", "SUPER_DARK_WORSHIP", "BPR BPG", "Pokémon Super Dark Worship", &PD_CONFIG_SUPER_DARK_WORSHIP, PD_GUIDE_NONE},
    {"AZOTH", "AZOTH", "BPR BPG", "Pokémon Azoth", &PD_CONFIG_AZOTH, PD_GUIDE_NONE},
    {"RHYTHM_V1_6_0", "RHYTHM", "BPR BPG", "Pokémon Rhythm v1.6.0", &PD_CONFIG_RHYTHM_V1_6_0, PD_GUIDE_NONE},
    {"RECHARGED_YELLOW_V1_8_0", "RECHARGED_YELLOW", "BPR BPG", "Pokémon Recharged Yellow v1.8", &PD_CONFIG_RECHARGED_YELLOW_V1_8_0, PD_GUIDE_NONE},
    {"RECHARGED_YELLOW_V1_9_0", "RECHARGED_YELLOW", "BPR BPG", "Pokémon Recharged Yellow v1.9.0", &PD_CONFIG_RECHARGED_YELLOW_V1_9_0, PD_GUIDE_NONE},
    {"RECHARGED_YELLOW_V1_9_4", "RECHARGED_YELLOW", "BPR BPG", "Pokémon Recharged Yellow v1.9.4", &PD_CONFIG_RECHARGED_YELLOW_V1_9_4, PD_GUIDE_NONE},
    {"RECHARGED_YELLOW_V1_9_7", "RECHARGED_YELLOW", "BPR BPG", "Pokémon Recharged Yellow v1.9.7", &PD_CONFIG_RECHARGED_YELLOW_V1_9_7, PD_GUIDE_NONE},
    {"GEN3_EVOLVED", "GEN3_EVOLVED", "BPR BPG", "Pokémon Generation 3 Evolved v1.0.22", &PD_CONFIG_GEN3_EVOLVED, PD_GUIDE_NONE},
    {"GEN3_EVOLVED_V1_0_17", "GEN3_EVOLVED", "BPR BPG", "Pokémon Generation 3 Evolved v1.0.17", &PD_CONFIG_GEN3_EVOLVED_V1_0_17, PD_GUIDE_NONE},
    {"GEN3_EVOLVED_V1_0_26", "GEN3_EVOLVED", "BPR BPG", "Pokémon Generation 3 Evolved v1.0.26", &PD_CONFIG_GEN3_EVOLVED_V1_0_26, PD_GUIDE_NONE},
    {"GEN3_EVOLVED_V1_0_0", "GEN3_EVOLVED", "BPR BPG", "Pokémon Generation 3 Evolved v1.0.0", &PD_CONFIG_GEN3_EVOLVED_V1_0_0, PD_GUIDE_NONE},
    {"EMERALD", "EMERALD", "BPE", "Pokémon Emerald", &PD_CONFIG_EMERALD, PD_GUIDE_EMERALD},
    {"CLOVER", "FIRERED", "BPE", "Pokémon Clover", &PD_CONFIG_CLOVER, PD_GUIDE_NONE},
    {"EMERALD_ES", "EMERALD", "BPE", "Pokémon Esmeralda", &PD_CONFIG_EMERALD_ES, PD_GUIDE_NONE},
    {"EMERALD_DE", "EMERALD", "BPE", "Pokémon Smaragd", &PD_CONFIG_EMERALD_DE, PD_GUIDE_NONE},
    {"EMERALD_FR", "EMERALD", "BPE", "Pokémon Émeraude", &PD_CONFIG_EMERALD_FR, PD_GUIDE_NONE},
    {"EMERALD_IT", "EMERALD", "BPE", "Pokémon Smeraldo", &PD_CONFIG_EMERALD_IT, PD_GUIDE_NONE},
    {"EMERALD_JA", "EMERALD", "BPE", "Pocket Monsters Emerald", &PD_CONFIG_EMERALD_JA, PD_GUIDE_NONE},
    {"EPSILON_EMERALD_V1_0_3", "EMERALD", "BPE", "Pokémon Epsilon Emerald v1.0.3", &PD_CONFIG_EPSILON_EMERALD_V1_0_3, PD_GUIDE_NONE},
    {"EPSILON_EMERALD_V1_0_5", "EMERALD", "BPE", "Pokémon Epsilon Emerald v1.0.5", &PD_CONFIG_EPSILON_EMERALD_V1_0_5, PD_GUIDE_NONE},
    {"HEART_AND_SOUL", "HEART_AND_SOUL", "BPE", "Pokémon Heart and Soul", &PD_CONFIG_HEART_AND_SOUL, PD_GUIDE_NONE},
    {"LAZARUS", "LAZARUS", "BPE", "Pokémon Lazarus", &PD_CONFIG_LAZARUS, PD_GUIDE_NONE},
    {"SOULGOLD", "SOULGOLD", "BPE", "Pokémon SoulGold v1.1", &PD_CONFIG_SOULGOLD, PD_GUIDE_NONE},
    {"SOULGOLD_V1_2", "SOULGOLD", "BPE", "Pokémon SoulGold v1.2", &PD_CONFIG_SOULGOLD_V1_2, PD_GUIDE_NONE},
    {"SOULGOLD_V1_2B", "SOULGOLD", "BPE", "Pokémon SoulGold v1.2", &PD_CONFIG_SOULGOLD_V1_2B, PD_GUIDE_NONE},
    {"SOULGOLD_V1_2C", "SOULGOLD", "BPE", "Pokémon SoulGold v1.2", &PD_CONFIG_SOULGOLD_V1_2C, PD_GUIDE_NONE},
    {"SOULGOLD_V1_2_1", "SOULGOLD", "BPE", "Pokémon SoulGold v1.2.1", &PD_CONFIG_SOULGOLD_V1_2_1, PD_GUIDE_NONE},
    {"ROWE", "ROWE", "BPE", "Pokémon R.O.W.E.", &PD_CONFIG_ROWE, PD_GUIDE_NONE},
    {"EMERALD_ROGUE", "EMERALD_ROGUE", "BPE", "Emerald Rogue", &PD_CONFIG_EMERALD_ROGUE, PD_GUIDE_NONE},
    {"EMERALD_SEAGLASS", "EMERALD_SEAGLASS", "BPE", "Emerald Seaglass", &PD_CONFIG_SEAGLASS, PD_GUIDE_NONE},
    {"TMT2", "TMT2", "BPE", "Too Many Types 2", &PD_CONFIG_TMT2, PD_GUIDE_NONE},
    {"GLAZED", "GLAZED", "BPE", "Pokémon Glazed", &PD_CONFIG_GLAZED, PD_GUIDE_NONE},
    {"IMPERIUM", "IMPERIUM", "BPE", "Emerald Imperium", &PD_CONFIG_IMPERIUM, PD_GUIDE_NONE},
    {"QUETZAL", "QUETZAL", "BPE", "Pokémon Quetzal", &PD_CONFIG_QUETZAL_V9_0, PD_GUIDE_NONE},
    {"QUETZAL_ES", "QUETZAL", "BPE", "Pokémon Quetzal (ES)", &PD_CONFIG_QUETZAL_V9_0_ES, PD_GUIDE_NONE},
    {"ELITE_REDUX_V2_65_4_1B", "ELITE_REDUX", "BPE", "Pokémon Elite Redux 2.65.4.1b", &PD_CONFIG_ELITE_REDUX_V2_65_4_1B, PD_GUIDE_NONE},
    {"ELITE_REDUX_V2_65_3B", "ELITE_REDUX", "BPE", "Pokémon Elite Redux 2.65.3b", &PD_CONFIG_ELITE_REDUX_V2_65_3B, PD_GUIDE_NONE},
    {"ELITE_REDUX_V2_65_5_2B", "ELITE_REDUX", "BPE", "Pokémon Elite Redux 2.65.5.2b", &PD_CONFIG_ELITE_REDUX_V2_65_5_2B, PD_GUIDE_NONE},
    {"TEAM_ROCKET", "TEAM_ROCKET", "BPE", "Pokémon Team Rocket Edition: Dragonsden", &PD_CONFIG_TEAM_ROCKET, PD_GUIDE_NONE},
    {"TEAM_ROCKET_V3", "TEAM_ROCKET", "BPE", "Pokémon Team Rocket Edition 2026 v3.0.9", &PD_CONFIG_TEAM_ROCKET_V3, PD_GUIDE_NONE},
    {"TEAM_ROCKET_V3_1", "TEAM_ROCKET", "BPE", "Pokémon Team Rocket Edition 2026 v3.1", &PD_CONFIG_TEAM_ROCKET_V3_1, PD_GUIDE_NONE},
    {"WISHES", "WISHES", "BPE", "Pokémon Wishes of Tomorrow", &PD_CONFIG_WISHES, PD_GUIDE_NONE},
    {"DREAMSTONE", "DREAMSTONE", "BPE", "Pokémon Dreamstone Mysteries", &PD_CONFIG_DREAMSTONE, PD_GUIDE_NONE},
    {"MARIOMON_V1_5_2", "MARIOMON", "BPE", "Super Mariomon v1.5.2", &PD_CONFIG_MARIOMON_V1_5_2, PD_GUIDE_NONE},
    {"MARIOMON_V1_5_1", "MARIOMON", "BPE", "Super Mariomon v1.5.1", &PD_CONFIG_MARIOMON_V1_5_1, PD_GUIDE_NONE},
    {"MARIOMON_V1_4_2", "MARIOMON", "BPE", "Super Mariomon v1.4.2", &PD_CONFIG_MARIOMON_V1_4_2, PD_GUIDE_NONE},
    {"MARIOMON_V1_3", "MARIOMON", "BPE", "Super Mariomon v1.3", &PD_CONFIG_MARIOMON_V1_3, PD_GUIDE_NONE},
    {"MARIOMON_V1_2_2", "MARIOMON", "BPE", "Super Mariomon v1.2.2", &PD_CONFIG_MARIOMON_V1_2_2, PD_GUIDE_NONE},
    {"MARIOMON_V1_2_1", "MARIOMON", "BPE", "Super Mariomon v1.2.1", &PD_CONFIG_MARIOMON_V1_2_1, PD_GUIDE_NONE},
    {"HNS_LEGENDS", "HNS_LEGENDS", "BPE", "Pokémon Heart and Soul Legends M9", &PD_CONFIG_HNS_LEGENDS, PD_GUIDE_NONE},
    {"HNS_LEGENDS_M8_1B", "HNS_LEGENDS", "BPE", "Pokémon Heart and Soul Legends M8", &PD_CONFIG_HNS_LEGENDS_M8_1B, PD_GUIDE_NONE},
    {"HNS_LEGENDS_M9_17F", "HNS_LEGENDS", "BPE", "Pokémon Heart and Soul Legends M9.17f", &PD_CONFIG_HNS_LEGENDS_M9_17F, PD_GUIDE_NONE},
    {"PISCES", "PISCES", "BPE", "Pokémon Pisces", &PD_CONFIG_PISCES, PD_GUIDE_NONE},
    {"PLATINUM_EMERALD", "PLATINUM_EMERALD", "BPE", "Pokémon Platinum Emerald", &PD_CONFIG_PLATINUM_EMERALD, PD_GUIDE_NONE},
    {"PLATINUM_EMERALD_V0_54_8", "PLATINUM_EMERALD", "BPE", "Pokémon Platinum Emerald v0.54.8", &PD_CONFIG_PLATINUM_EMERALD_V0_54_8, PD_GUIDE_NONE},
    {"CERULEUM", "CERULEUM", "BPE", "Pokémon Ceruleum", &PD_CONFIG_CERULEUM, PD_GUIDE_NONE},
    {"CERULEUM_ALT", "CERULEUM", "BPE", "Pokémon Ceruleum", &PD_CONFIG_CERULEUM_ALT, PD_GUIDE_NONE},
    {"RECORDKEEPERS", "RECORDKEEPERS", "BPE", "Pokémon RecordKeepers", &PD_CONFIG_RECORDKEEPERS, PD_GUIDE_NONE},
    {"RUBY", "EMERALD", "AXV AXP", "Pokémon Ruby", &PD_CONFIG_RUBY, PD_GUIDE_RUBY},
    {"SAPPHIRE", "EMERALD", "AXV AXP", "Pokémon Sapphire", &PD_CONFIG_SAPPHIRE, PD_GUIDE_SAPPHIRE},
    {"LIGHT_PLATINUM", "EMERALD", "AXV AXP", "Pokémon Light Platinum", &PD_CONFIG_LIGHT_PLATINUM, PD_GUIDE_NONE},
    {"LIGHT_PLATINUM_B", "EMERALD", "AXV AXP", "Pokémon Light Platinum (2026-07-25)", &PD_CONFIG_LIGHT_PLATINUM_B, PD_GUIDE_NONE},
    {"LIGHT_PLATINUM_ORIGINAL", "EMERALD", "AXV AXP", "Pokémon Light Platinum (Original)", &PD_CONFIG_LIGHT_PLATINUM_ORIGINAL, PD_GUIDE_NONE},
};
#define CANDIDATE_COUNT ((int) (sizeof CANDIDATES / sizeof CANDIDATES[0]))

static bool candidate_for(const struct pd_candidate* k, const char* code) {
    for (const char* f = k->families; *f; f += f[3] ? 4 : 3)
        if (!strncmp(f, code, 3)) return true;
    return false;
}

int pd_game_candidates(const struct pd_game* g, const struct pd_candidate** out, int max) {
    if (!g->pickable) return 0;
    int n = 0;
    for (int i = 0; i < CANDIDATE_COUNT && n < max; i++)
        if (candidate_for(&CANDIDATES[i], g->code)) out[n++] = &CANDIDATES[i];
    return n;
}

const struct pd_candidate* pd_candidate_by_id(const char* id) {
    for (int i = 0; id && i < CANDIDATE_COUNT; i++)
        if (!strcmp(CANDIDATES[i].id, id)) return &CANDIDATES[i];
    return NULL;
}

// The look of [cfg]'s known build (party slots, bag, region map), but not its field items or PC moves: another build's code
// and data sit elsewhere (twin_entry's rule).
static void look_of(struct pd_game* g, const struct pd_config* cfg) {
    static struct pd_game_entry entry;
    g->entry = NULL;
    for (const struct known_rom* r = KNOWN_ROMS; r->sha1; r++) {
        if (r->cfg != cfg) continue;
        if (g->guide == PD_GUIDE_NONE) g->guide = r->guide;
        const struct pd_game_entry* e = pd_game_entry_for(r->sha1);
        if (e) {
            entry = *e;
            entry.sha1 = g->sha1;
            entry.fieldCfg = NULL;
            entry.boxSwap = NULL;
            g->entry = &entry;
            if (entry.language) g->language = entry.language;
        }
        break;
    }
}

void pd_game_use(struct pd_game* g, const struct pd_candidate* k) {
    pd_game_use_moved(g, k, NULL);
}

void pd_game_use_moved(struct pd_game* g, const struct pd_candidate* k, const struct pd_config* moved) {
    if (!g->pickable || !k || !candidate_for(k, g->code)) return;
    g->cfg = moved ? moved : k->cfg;
    g->kind = candidate_for(k, "BPR") || candidate_for(k, "PUV") ? PD_GAME_FIRERED : PD_GAME_EMERALD;
    g->title = k->title;
    g->guide = k->guide;
    g->unsupported = NULL;
    g->guessed = true; // read with a neighbour's tables: the ROM-side parts check themselves (icons, GUIDE's probe)
    g->hackMaps = false;
    g->picked = k;
    look_of(g, k->cfg);
    pd_look_apply(g, NULL);
}

void pd_game_use_kit(struct pd_game* g, struct pd_kit* k) {
    // A bag of its base game's own kind (Elite Redux's owned bits, Quetzal's BAG3), which the app has in the base's config.
    for (const struct known_rom* r = KNOWN_ROMS; k->base && r->sha1; r++) {
        if (r->cfg != k->base) continue;
        const struct pd_game_entry* e = pd_game_entry_for(r->sha1);
        const struct pd_config* from = e ? e->fieldCfg : NULL;
        if (from) {
            k->cfg.itemFlagsOff = from->itemFlagsOff;
            k->cfg.itemFlagsCount = from->itemFlagsCount;
            k->cfg.itemPockets = from->itemPockets;
            k->cfg.itemPocketCount = from->itemPocketCount;
            k->cfg.bag3Off = from->bag3Off;
            k->cfg.bag3TailOff = from->bag3TailOff;
            k->cfg.bag3SplitAt = from->bag3SplitAt;
            k->cfg.bag3KeyBit = from->bag3KeyBit;
        }
        break;
    }
    g->cfg = &k->cfg;
    g->kind = k->firered ? PD_GAME_FIRERED : PD_GAME_EMERALD;
    g->title = k->title;
    g->unsupported = NULL;
    g->pickable = false;
    g->picked = NULL;
    g->guessed = true; // the ROM-side parts check themselves
    g->hackMaps = false;
    g->randomized = NULL;
    g->retail = false;
    g->kitMap = k->hasMap ? &k->map : NULL;
    // Its base game's pages (HERE, NEXT BOSS over the kit's tables), but not over a GUIDE its maker wrote, which only the app reads.
    g->guide = PD_GUIDE_NONE;
    if (!strcmp(k->baseKey, "emerald")) g->guide = PD_GUIDE_EMERALD;
    else if (!strncmp(k->baseKey, "firered_", 8)) g->guide = PD_GUIDE_FIRERED;
    else if (!strncmp(k->baseKey, "leafgreen_", 10)) g->guide = PD_GUIDE_LEAFGREEN;
    look_of(g, k->base);
    if (k->ownGuide) g->guide = PD_GUIDE_NONE;
    if (k->shinyBelow >= 0) g->shinyBelow = k->shinyBelow;
    if (k->plainMons >= 0) g->shinyPlaintext = k->plainMons;
    if (k->nationalSpecies >= 0) g->shinyNational = k->nationalSpecies;
    pd_look_apply(g, NULL);
}
void pd_game_identify(struct pd_game* g) {
    g->entry = NULL;
    g->blocked = NULL;
    identify(g);
    if (!g->rom || !g->sha1[0]) {
        pd_look_apply(g, NULL);
        return;
    }
    g->blocked = pd_blocked_sha1(g->sha1);
    if (g->blocked) { // its maker asked: the game alone, whatever knows it (the app's Poller.block)
        g->cfg = NULL;
        g->guide = PD_GUIDE_NONE;
        g->title = g->blocked->title;
        g->unsupported = g->blocked->reason;
        g->pickable = g->guessed = g->retail = false;
        g->shinyBelow = 0;
        g->shinyPlaintext = g->shinyNational = g->shinyRetail = false;
        g->randomized = NULL;
        pd_look_apply(g, NULL);
        return;
    }
    g->entry = pd_game_entry_for(g->sha1);
    if (g->entry && g->entry->language) g->language = g->entry->language;
    if (g->entry && g->entry->fieldCfg && g->cfg && !g->cfg->gb) overlay(g, g->entry->fieldCfg);
    pd_look_apply(g, NULL); // the game's windows until the host applies its settings
}
