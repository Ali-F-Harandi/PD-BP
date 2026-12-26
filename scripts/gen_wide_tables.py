#!/usr/bin/env python3
"""WIDE (pk_wide.c) for every retail release the user owns, and the ROM hacks in HACKS: maps the English references' addresses
into each ROM and writes shared/src/commonMain/cpp/pk_wide_games.h, a table keyed by the ROM's CRC32.

    scripts/gen_wide_tables.py <roms dir> [<more roms dirs>...]

Every retail .gba under the dirs (by SHA-1: the app's GameTitleCatalog / RetailPortsGen list - hacks share the
codes but aren't taken) whose game code is FireRed / LeafGreen (BPR / BPG), Emerald (BPE) or Ruby / Sapphire (AXV / AXP) gets
the English reference's addresses (FireRed rev 1, Emerald, Ruby rev 1: checked frame by frame headless) mapped
through the literal pools of the code that loads them (port_retail.py's map_literal: the word at the
same place in the other ROM's code). A ROM with an address no pool maps is left out and reported.
build/wide/wide.json keeps every address with its votes, for scripts/verify_wide.py, which boots
each ROM headlessly and checks the rebuild against the real frames.
"""
import hashlib
import json
import struct
import os
import re
import sys
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..")
sys.path.insert(0, HERE)
from port_retail import Rom, map_literal, map_code  # noqa: E402

OUT_H = os.path.join(ROOT, "shared", "src", "commonMain", "cpp", "pk_wide_games.h")
OUT_JSON = os.path.join(ROOT, "build", "wide", "wide.json")

# pk_wide.h's PK_WIDE_* address slots, in order.
SLOTS = ["VMAP", "MAP_HEADER", "MAP_GROUPS", "SAVE_BLOCK1_PTR", "CAMERA_OFFSET", "OBJECT_EVENTS", "SPRITES",
         "COORD_OFFSET", "COORD_OFFSET_Y", "SPRITE_ORDER", "GMAIN", "CONTROLS_LOCKED", "OBJ_GFX_INFO", "OBJ_PALETTES", "OBJ_FACING",
         "SPRITE_PAL_TAGS", "ELEVATION_PRIO", "MAP_GROUPS_XOR", "NORMAL_BG3", "METATILE_SIZE", "METATILE_MASK", "PRIMARY_OVERRIDE", "PAN_OFF",
         "OBJ_GFX_TABLES", "OBJ_GFX_TABLE_MAX", "OBJ_GFX_VAR_FROM", "OBJ_GFX_FF_VAR", "SB1_OFFSETS", "SB1_POS", "LAYOUT_VERSIONED",
         "OBJ_GFX_COUNT", "TEMPLATE_KIND_AT", "SB1_FLAGS_AT", "TRANSITION_PTR", "QUEST_LOG", "EXPANDED_FLAGS"]

# The references: what was mapped onto retail from the decomp ELFs and checked headless (pk_wide.c's
# history), plus ScriptContext_SetupScript for the checks' scripted warps and battles.
REFERENCES = {
    "FR": dict(code="BPRE", rev=1, script=0x08069AF8, a=dict(
        VMAP=0x03005040, MAP_HEADER=0x02036DFC, MAP_GROUPS=0x08352718, SAVE_BLOCK1_PTR=0x03005008,
        CAMERA_OFFSET=0x03000E90, OBJECT_EVENTS=0x02036E38, SPRITES=0x0202063C, COORD_OFFSET=0x02021BC8,
        COORD_OFFSET_Y=0x02021BCA, SPRITE_ORDER=0x02021800, GMAIN=0x030030F0,
        CONTROLS_LOCKED=0x03000F9C,   # sScriptContext2Enabled, from ScriptContext2_IsEnabled's literal
        # The far-off objects' tables (the decomp ELF's statics, mapped from its patched build through the pools).
        OBJ_GFX_INFO=0x0839FE20, OBJ_PALETTES=0x083A51C8, OBJ_FACING=0x0839FDCD, SPRITE_PAL_TAGS=0x03000DE8,
        ELEVATION_PRIO=0x083A70EC,
        # battle_transition.c's sTransitionData (the decomp ELF's static, checked in retail rev 1 headless: set from
        # BattleTransition_StartOnField to the transition's end): the battle is coming before anything shows.
        TRANSITION_PTR=0x02039A2C,
        # quest_log.c's gQuestLogState: 2 / 3 while "Previously on your quest" replays the field after Continue (the
        # camera stays at 1x through it: its scripted text boxes zoomed in and out).
        QUEST_LOG=0x0203ADFA)),
    "EM": dict(code="BPEE", rev=0, script=0x08098EF8, a=dict(
        VMAP=0x03005DC0, MAP_HEADER=0x02037318, MAP_GROUPS=0x08486578, SAVE_BLOCK1_PTR=0x03005D8C,
        CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x02037350, SPRITES=0x02020630, COORD_OFFSET=0x02021BBC,
        COORD_OFFSET_Y=0x02021BBE, SPRITE_ORDER=0x020217F4, GMAIN=0x030022C0,
        # sLockFieldControls and the far-off objects' tables: the decomp ELF's (a patched build: its ROM data mapped onto
        # retail through the literal pools - the code and RAM are retail's).
        CONTROLS_LOCKED=0x03000F2C, OBJ_GFX_INFO=0x08505620, OBJ_PALETTES=0x0850BBC8, OBJ_FACING=0x085055CD,
        SPRITE_PAL_TAGS=0x03000CF0, ELEVATION_PRIO=0x0850E634)),
    # pret/pokeruby's ruby_rev1 build is byte for byte retail Ruby rev 1: its ELF's symbols, as they are.
    # SaveBlock1 is static there (no pointer), gSpriteCoordOffsetY isn't next to X.
    "RS": dict(code="AXVE", rev=1, script=0x080655D8, a=dict(
        VMAP=0x03004870, MAP_HEADER=0x0202E828, MAP_GROUPS=0x083085A0, SAVE_BLOCK1_PTR=0x02025734,
        CAMERA_OFFSET=0x03000590, OBJECT_EVENTS=0x030048A0, SPRITES=0x02020004, COORD_OFFSET=0x030024D0,
        COORD_OFFSET_Y=0x030027E0, SPRITE_ORDER=0x03002410, GMAIN=0x03001770,
        # The ELF's sElevationToPriority has no name in pokeruby: InitObjectPriorityByZCoord's literal.
        CONTROLS_LOCKED=0x030006A4, OBJ_GFX_INFO=0x0836DC70, OBJ_PALETTES=0x08373794, OBJ_FACING=0x0836DC21,
        SPRITE_PAL_TAGS=0x03000300, ELEVATION_PRIO=0x08376078)),
}
# Addresses a ROM may go without (0 = unknown: pk_wide.c then does without what they give).
OPTIONAL = {"CONTROLS_LOCKED", "OBJ_GFX_INFO", "OBJ_PALETTES", "OBJ_FACING", "SPRITE_PAL_TAGS", "ELEVATION_PRIO",
            "TRANSITION_PTR", "QUEST_LOG"}

# The slots that aren't addresses, as retail has them.
CONSTANTS = dict(MAP_GROUPS_XOR=0, NORMAL_BG3=0x3014, METATILE_SIZE=16, METATILE_MASK=0x3FF, PRIMARY_OVERRIDE=0, PAN_OFF=8,
                 OBJ_GFX_TABLES=0, OBJ_GFX_TABLE_MAX=0, OBJ_GFX_VAR_FROM=240, OBJ_GFX_FF_VAR=0, SB1_OFFSETS=0, SB1_POS=0, LAYOUT_VERSIONED=0,
                 OBJ_GFX_COUNT=0, TEMPLATE_KIND_AT=0, SB1_FLAGS_AT=0, EXPANDED_FLAGS=0)
# CFRU's flags 0x900-0x18FF (its GetFlagPointer, hooked over FireRed's: the same in Unbound, Radical Red, Amethyst and
# Sword and Shield). The map objects they hide were drawn past the edges from SaveBlock1's bytes after the flags.
CFRU_FLAGS = dict(EXPANDED_FLAGS=0x0203B174)
# CFRU's graphics lookup (its GetEventObjectGraphicsInfo, in place of FireRed's): Unbound looks in tables 1-2 (a table of
# tables at 0x08A69530), takes table 0's 240+ as they are and table 0xFF's from vars 0x4080+; Radical Red in every
# table (0x091468CC), table 0's 240+ from FireRed's vars, table 0xFF's from vars past SaveBlock1's (not drawn).
CFRU_UNBOUND = dict(OBJ_GFX_INFO=0x088110E0, OBJ_GFX_TABLES=0x08A69530, OBJ_GFX_TABLE_MAX=2, OBJ_GFX_VAR_FROM=256,
                    OBJ_GFX_FF_VAR=0x4080, **CFRU_FLAGS)

# ROM hacks, by SHA-1. One with `pending` (why) is mapped and checked, but its row is under PK_WIDE_PENDING (only
# verify_wide.py's build defines it): its middle isn't exact yet, so the app doesn't offer WIDE for it. A CFRU hack keeps FireRed rev 0's RAM and most of its code, so its addresses are mapped
# through the literal pools like a retail port's (`mapped`), then `a` overrides what the hack moved; a hack on
# its own build (pokeemerald-expansion, gcc) gives every address in `a`. `save` is its scripts/host_roms.conf name.
# The far-off objects in the expansion builds (no symbols): the graphics table is where a live object's id leads to
# the record its sprite's images come from, its 16 var ids the first 16 non-records past 240, the palettes the
# {data, tag} run holding tag 0x1103, sSpritePaletteTags the RAM u16[16] whose slots hold the live sprites' tags,
# the controls lock the byte UnlockPlayerFieldControls / ArePlayerFieldControlsLocked share; the save's templates
# where the map header's first one is copied (flags 0x600 on), vars from the app's GuideTables.
SG_OBJECTS = dict(SPRITE_PAL_TAGS=0x030020DC, CONTROLS_LOCKED=0x03001F74, OBJ_GFX_VAR_FROM=0x14A,
                  SB1_OFFSETS=0x1298 | 0x1B42 << 16)
# Monomyth (every build): find_wide_objects.py on its fixtures, all live objects agreeing. Its GetObjectEventGraphicsInfo (v1.1
# 0x080824E4) takes ids to 0x24F from the table and 0x251 to 0x260 from the vars; the template's kind at +1, its id a u16 at +2;
# flags +0x18C4 and vars +0x19FC as the app's GuideTables have them. Its sheets are packed (pk_wide_packed.inc).
MM_OBJECTS = dict(OBJ_GFX_VAR_FROM=0x251, OBJ_GFX_COUNT=0x250, TEMPLATE_KIND_AT=1, SB1_OFFSETS=0x1144 | 0x19FC << 16, SB1_FLAGS_AT=0x18C4)
# CFRU-style graphics lookups that only fill table 0 (the template's byte 3 still says 0xFF for a var's id).
def cfru(info, tables, ff_var=0):
    return dict(OBJ_GFX_INFO=info, OBJ_GFX_TABLES=tables, OBJ_GFX_TABLE_MAX=0xFE, OBJ_GFX_FF_VAR=ff_var)


HACKS = [
    dict(name="Unbound v2.1.1.1", sha1="b4776b82a4c7915d0fadeaa27e013523f99dfd94", family="FR", mapped=True,
         save="unbound", a=dict(MAP_GROUPS=0x08B70498, MAP_GROUPS_XOR=0x00B749DE, NORMAL_BG3=0, **CFRU_UNBOUND)),
    dict(name="Unbound v2.1.1.1 FR", sha1="0ce2a880aa097f1dce4e1db8ee513d0e82d15859", family="FR", mapped=True,
         save="unbound_fr", a=dict(MAP_GROUPS=0x08B70498, MAP_GROUPS_XOR=0x00B749DE, NORMAL_BG3=0, **CFRU_UNBOUND)),
    dict(name="Unbound v2.1.1.1 IT", sha1="8114e0f81eb3581f699c74a5891c7b75a130269d", family="FR", mapped=True,
         save="unbound_it", a=dict(MAP_GROUPS=0x08B70498, MAP_GROUPS_XOR=0x00B749DE, NORMAL_BG3=0, **CFRU_UNBOUND)),
    dict(name="Unbound v2.1.1.1 ES", sha1="e7573638cd25aa455b933090775de42338a0dcd7", family="FR", mapped=True,
         save="unbound_es", a=dict(MAP_GROUPS=0x08B70498, MAP_GROUPS_XOR=0x00B749DE, NORMAL_BG3=0, **CFRU_UNBOUND)),
    dict(name="Unbound v2.1.1.1 DE v2.1.3", sha1="945c6532be1a1bc066b09f37055d8e112c2d685d", family="FR", mapped=True,
         save="unbound_de", a=dict(MAP_GROUPS=0x08B70498, MAP_GROUPS_XOR=0x00B749DE, NORMAL_BG3=0, **CFRU_UNBOUND)),
    dict(name="Unbound v2.1.1.1 DE v2.0.0", sha1="8f47e43555917e33823d3f69efb1b765f9db0896", family="FR", mapped=True,
         save="unbound_de_v200", a=dict(MAP_GROUPS=0x08B70498, MAP_GROUPS_XOR=0x00B749DE, NORMAL_BG3=0, **CFRU_UNBOUND)),
    # The Spanish one's other v1.25 build (Legends Z-A's Mega Evolutions): its species / items tables moved, its maps and overworld
    # graphics tables where the others keep them.
    dict(name="Unbound v2.1.1.1 ES ZA", sha1="4f9d1c691828f62c227f9678eed92fe9d2c82905", family="FR", mapped=True,
         save="unbound_es_za", a=dict(MAP_GROUPS=0x08B70498, MAP_GROUPS_XOR=0x00B749DE, NORMAL_BG3=0, **CFRU_UNBOUND)),
    # English with the unofficial ZA Megas patch v1.2: the same added forms and Mega Stones as the Spanish ZA build, the
    # same tables moved; its maps and overworld graphics where English keeps them.
    dict(name="Unbound v2.1.1.1 ZA Megas v1.2", sha1="5a4354488753896608125d4dbdaa33451b1fbeb7", family="FR", mapped=True,
         save="unbound_za", a=dict(MAP_GROUPS=0x08B70498, MAP_GROUPS_XOR=0x00B749DE, NORMAL_BG3=0, **CFRU_UNBOUND)),
    dict(name="Radical Red v4.1", sha1="964f951a0fdaf209e4ea1344883ef0d557bb3a80", family="FR", mapped=True,
         save="radical_red", a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x08EB1000, OBJ_GFX_TABLES=0x091468CC,
                                    OBJ_GFX_TABLE_MAX=0xFE, **CFRU_FLAGS)),
    # Binary FireRed hacks: FireRed rev 0's RAM and code, mapped through the literal pools; gMapGroups is the app's
    # GuideTables value (one pool vote), the graphics lookup as each hack's GetObjectEventGraphicsInfo has it.
    dict(name="Odyssey v4.1.1", sha1="8745ddbdbfadf6abaf66de4e9055923b62eb4668", family="FR", mapped=True,
         save="odyssey", a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x09226280)),
    dict(name="Gaia v3.2", sha1="d5b1e77975fcda831e0e9a7b527906bf3f40ecd0", family="FR", mapped=True,
         save="gaia", a=dict(MAP_GROUPS=0x083528DC, OBJ_GFX_INFO=0x089D6CD0)),
    dict(name="Amethyst v1.3.0", sha1="00e70c0384a5f1698588034201fd5b849d3542e2", family="FR", mapped=True,
         save="amethyst", a=dict(MAP_GROUPS=0x083526A8, **cfru(0x0839FDB0, 0x089B03D8), **CFRU_FLAGS)),
    dict(name="Amethyst v1.4.1", sha1="91291aade04b4b111cd03ae7b6e2ff460e1edd8a", family="FR", mapped=True,
         save="amethyst_v141", a=dict(MAP_GROUPS=0x083526A8, **cfru(0x0839FDB0, 0x089F2598), **CFRU_FLAGS)),
    dict(name="Amethyst v1.4.3", sha1="b43db8fec159324f8eef63d779a19d618d30d3c1", family="FR", mapped=True,
         save="amethyst_v143", a=dict(MAP_GROUPS=0x083526A8, **cfru(0x0839FDB0, 0x089F430C), **CFRU_FLAGS)),
    dict(name="Orange Islands", sha1="8bac897de515f88e6ce92d0712ce2c018a394b37", family="FR", mapped=True,
         pending="the top tile row differs once the walk turns north (half the walk frames)",
         save="orange_islands", a=dict(MAP_GROUPS=0x083526A8, **cfru(0x08801C80, 0x081A2000, 0x4080))),
    # Beta 5.7: the same RAM and tables as the build above (every address shared, checked headless on the same save).
    dict(name="Orange Islands Beta 5.7", sha1="d2e3800e69e44c9649c3d9a15dc1cd12c1d90501", family="FR", mapped=True,
         pending="as Orange Islands",
         save="orange_islands", a=dict(MAP_GROUPS=0x083526A8, **cfru(0x08801C80, 0x081A2000, 0x4080))),
    dict(name="Celia's Stupid Romhack v1.1.4", sha1="3cbd5a2e72ce60cfae1e0c28d83e01f855c51537", family="FR",
         mapped=True, save="celia", a=dict(MAP_GROUPS=0x089DCD7C,
         # FireRed's ScriptContext2_Enable / _Disable / _IsEnabled, moved with the rest (0x080765C8): the field reads'.
         CONTROLS_LOCKED=0x03000FA4)),
    *[dict(name=f"Sword and Shield Ultimate Plus{v}", sha1=sha, family="FR", mapped=True, save=save,
           a=dict(MAP_GROUPS=0x087B1010, **cfru(0x08EB1000, 0x094BBFCC), **CFRU_FLAGS))
      for v, sha, save in [("", "afe4c8e0f9c7186860fcea5f25d8318f5d7929b9", "sword_shield_up"),
                           (" (casual)", "daa2f89934d2c0447d5271dabeba86bfba04e1fd", "sword_shield_up_casual"),
                           (" (performance)", "4858cc3d7b335bb5eed553861d7a4a17bad9ce2c", "sword_shield_up_performance"),
                           (" (casual, performance)", "932323d1fa3732d8673d1319fa86ed4df41087b9",
                            "sword_shield_up_casual_performance")]],
    # GS Chronicles: CFRU's graphics lookup (FireRed's GetObjectEventGraphicsInfo hooked to 0x09C84B31, whose pool
    # names table 0 and the table of tables) and its flags; gMapGroups is FireRed's, rewritten in place.
    # Its primary tilesets hold 512 metatiles, not FireRed's 640 (each tileset's metatiles run 0x2000 bytes to its
    # attributes). It boots through its own splash (boot_file) and uses 0x0203FF00, so the check's battle script goes
    # elsewhere.
    dict(name="GS Chronicles v2.7.6", sha1="25f8840ecb58e584edf18ffde35f845e94f3f17c", family="FR", mapped=True,
         save="gs_chronicles", boot_file="gs_chronicles.txt", script_ram=0x0203F400,
         a=dict(MAP_GROUPS=0x083526A8, PRIMARY_OVERRIDE=512, **cfru(0x081C68F4, 0x09D0C80C), **CFRU_FLAGS)),
    # Azoth Beta 33 (English): CFRU on FireRed rev 0, its own new game's save; gMapGroups repointed (FireRed's groups kept,
    # its own appended: found through the current map's header). Far-off people not drawn (its graphics lookup not mapped).
    dict(name="Azoth Beta 33", sha1="bc9abacb849d622ef7d7692c55bcc2b08140a0ad", family="FR", mapped=True,
         save="azoth", boot_file="azoth.txt",
         a=dict(MAP_GROUPS=0x08B3B100, OBJ_GFX_INFO=0, OBJ_PALETTES=0, OBJ_FACING=0, ELEVATION_PRIO=0, **CFRU_FLAGS)),
    # Azoth Beta 32 (English): Beta 33's code and gMapGroups at the same place (its last group's pointer moved), booted
    # with Beta 33's save.
    dict(name="Azoth Beta 32", sha1="52aeda81ffe21d0e130d706d5ac5381d8d922425", family="FR", mapped=True,
         save="azoth_beta_32", boot_file="azoth.txt",
         a=dict(MAP_GROUPS=0x08B3B100, OBJ_GFX_INFO=0, OBJ_PALETTES=0, OBJ_FACING=0, ELEVATION_PRIO=0, **CFRU_FLAGS)),
    # Super Dark Worship v2.0.3 (English): CFRU on FireRed rev 0 edited in place, its own new game's save; gMapGroups at
    # rev 0's address (rewritten in place: the AREA map scan's). Far-off people not drawn (its graphics lookup not mapped).
    dict(name="Super Dark Worship v2.0.3", sha1="dcbeb6ca23a566b8ebff7979acfbe49fc2182355", family="FR", mapped=True,
         save="super_dark_worship", boot_file="super_dark_worship.txt",
         a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0, OBJ_PALETTES=0, OBJ_FACING=0, ELEVATION_PRIO=0, **CFRU_FLAGS)),
    # Rhythm v1.4.0 / v1.6.0: CFRU on FireRed rev 0, its own new game's save (v1.6.0 boots v1.4.0's); gMapGroups at rev 0's
    # address with its own groups appended. Oops All Eevees v1.3.2: CFRU on rev 0 edited in place, gMapGroups rev 0's. Far-off
    # people not drawn (their graphics lookups not mapped).
    dict(name="Rhythm v1.4.0", sha1="b0d6b91356ee4d4c8f8c70020fe0352c391a12e2", family="FR", mapped=True,
         save="rhythm", boot_file="rhythm.txt",
         a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0, OBJ_PALETTES=0, OBJ_FACING=0, ELEVATION_PRIO=0, **CFRU_FLAGS)),
    dict(name="Rhythm v1.6.0", sha1="6df2b5dcf6bcea936c643929146b336246c4a210", family="FR", mapped=True,
         save="rhythm_v1_6_0", boot_file="rhythm_v1_6_0.txt",
         a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0, OBJ_PALETTES=0, OBJ_FACING=0, ELEVATION_PRIO=0, **CFRU_FLAGS)),
    # Rhythm v1.7.1: v1.6.0's code and RAM (its hooks moved, its tables at v1.6.0's addresses), v1.4.0's save as v1.6.0 does.
    dict(name="Rhythm v1.7.1", sha1="34d5478fd6d91e3081b7d46bfbbb7b68f47a10a0", family="FR", mapped=True,
         save="rhythm_v1_7_1", boot_file="rhythm_v1_7_1.txt",
         a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0, OBJ_PALETTES=0, OBJ_FACING=0, ELEVATION_PRIO=0, **CFRU_FLAGS)),
    dict(name="Oops All Eevees v1.3.2", sha1="4234507f92101a322aa5c0518a6aa1f1fe807832", family="FR", mapped=True,
         save="oops_all_eevees", boot_file="oops_all_eevees.txt",
         a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0, OBJ_PALETTES=0, OBJ_FACING=0, ELEVATION_PRIO=0, **CFRU_FLAGS)),
    # FireRed & LeafGreen+ v1.5.1: an agbcc pokefirered fork (rev 0's code, moved), its own new game's save: mapped through
    # rev 0's literal pools like a retail port; sSpriteOrder (no pool word) by find_wide_addrs.py.
    dict(name="FireRed & LeafGreen+ v1.5.1", sha1="c34a4401f2fe86c515fc6d9a6d231224a98f55d5", family="FR", mapped=True,
         save="frlg_plus", boot_file="frlg_plus.txt", script=0x0806D0C4, script_ram=0x0203F400,
         a=dict(SPRITE_ORDER=0x02021780)),
    # FireRed Reignited v2.19.5: pokefireredlegacy (agbcc), its tag built byte for byte, so every address is the build's ELF
    # symbol. FireRed's map with the expansion's objects (u16 graphicsId, spriteId +0x23, the template's kind at +1) and a
    # longer SaveBlock1 (templates 0xA18, flags after them, vars 0x1138). Its overworld sprites are compressed in the ROM
    # (OW_GFX_COMPRESS): far-off people not drawn.
    dict(name="FireRed Reignited v2.19.5", sha1="b7d14d9f01a3a6ba502a9927c61dd0ccca1e469b", family="FR_EX",
         save="firered_reignited", boot_file="firered_reignited.txt", script=0x0806EC6C, script_ram=0x0203FF80, a=dict(
             VMAP=0x03005060, MAP_HEADER=0x02036F38, MAP_GROUPS=0x0838B86C, SAVE_BLOCK1_PTR=0x0300502C,
             CAMERA_OFFSET=0x03000E90, OBJECT_EVENTS=0x02036F74, SPRITES=0x0202063C, COORD_OFFSET=0x02021BC8,
             COORD_OFFSET_Y=0x02021BCA, SPRITE_ORDER=0x02021800, GMAIN=0x03003110, CONTROLS_LOCKED=0x03000F9C,
             SPRITE_PAL_TAGS=0x03000DE8, TRANSITION_PTR=0x02039B68, QUEST_LOG=0x0203AF3E, TEMPLATE_KIND_AT=1,
             SB1_OFFSETS=0xA18 | 0x1138 << 16)),
    dict(name="Ultra Violet v1.22", sha1="3b6c51d8fb6b513bdd01b7bda3ed8965bc985d58", family="FR", mapped=True,
         save="ultra_violet", a=dict(MAP_GROUPS=0x0872AF04, OBJ_GFX_INFO=0x08741100)),
    # FireRed Rocket Edition and Ash Gray: FireRed rev 0 edited in place, booted with retail FireRed's save (their own
    # quest log recap needs firered_hack.txt's B presses). Both moved the object palettes (mapped from the pools).
    dict(name="FireRed Rocket Edition", sha1="033d05374ae34eb84fae62c693ca8f3da23dd1bd", family="FR", mapped=True,
         save="rocket_edition", boot_file="firered_hack.txt", a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x0839FDB0)),
    # Pokémon Clover v1.3.3: FireRed rev 0 edited in place under an Emerald header (BPEE): FireRed's family by hand. Its
    # gMapGroups sits at rev 0's address (reshaped); the object graphics table moved (0x083BD450, its pool word).
    dict(name="Clover v1.3.3", sha1="7eca3ef1580e21b96027b721ecd3ba1aa36a6ea2", family="FR", mapped=True,
         save="clover", boot_file="firered_hack.txt", a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x083BD450)),
    # Pokémon Elysium v2.5.0, its two parts: FireRed rev 0 edited in place; gMapGroups at rev 0's address, the object
    # graphics table moved (its pool word). Part A boots its own new game's save (it deletes retail FireRed's), Part B
    # retail FireRed's.
    dict(name="Elysium v2.5.0 Part A", sha1="d2440fd6bae5a12dfc3cecc129b9bbff22d74b2e", family="FR", mapped=True,
         save="elysium_a", boot_file="elysium_a.txt", a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x0826E6A4)),
    dict(name="Elysium v2.5.0 Part B", sha1="71bf40178a1f5c69dc1c22099623434ba1e74318", family="FR", mapped=True,
         save="elysium_b", boot_file="firered_hack.txt", a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0)),
    # Pokémon Phoenix Red v2.0: FireRed rev 0 edited in place, every table the rows read at rev 0's address (its pool
    # words); booted with a retail FireRed save.
    dict(name="Phoenix Red v2.0", sha1="32deb6855a9893d10a0bf8136c113de738b4c83a", family="FR", mapped=True,
         save="phoenix_red", boot_file="firered_hack.txt", a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x0839FDB0)),
    # (Part B's graphics table sits at an odd address, 0x082723DE, which the far-off people's word reads can't take: none.)
    *[dict(name=f"Ash Gray {v}", sha1=sha, family="FR", mapped=True, save=save, boot_file="firered_hack.txt",
           a=dict(MAP_GROUPS=0x0873E2F4, OBJ_GFX_INFO=0x0839FDB0))
      for v, sha, save in [("v4.5.3", "1ee1557db1e4c2e0e94c6306efcc40506bc40cc9", "ash_gray"),
                           ("Fork Bug Fix v1.0", "92ed82145c013069472153391c7aab1cfbf37b75", "ash_gray_fork")]],
    # Pokémon Ghost Grey (32 MB): FireRed rev 0 edited in place with rev 0's map groups and object tables, booted with
    # its own 1.0.3 save (its boot script: the splash, CONTINUE, the quest log recap's B presses).
    *[dict(name=f"Ghost Grey {v}", sha1=sha, family="FR", mapped=True, save=save, boot_file="ghost_grey.txt",
           a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x0839FDB0))
      for v, sha, save in [("v1.0.1", "20dfaea1d5317cf95fe0b493208edce7d50b865f", "ghost_grey_v101"),
                           ("v1.0.2", "74337272566a74625d6dedefe47d2d153eb48ec1", "ghost_grey_v102"),
                           ("v1.0.4", "0dafc0116b74406a2df491e26ccb40dd362fb0b7", "ghost_grey")]],
    # Pokémon Crystal Advance Redux (22-11-25): FireRed rev 0 edited in place, rev 0's map groups, its object graphics table
    # repointed (the pool of rev 0's 0x0839FDB0); booted with its own new game's save.
    dict(name="Crystal Advance Redux (22-11-25)", sha1="9e8256086f1e41ac137ccd895444e93ee3fc4132", family="FR", mapped=True,
         save="crystal_advance_redux", a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x0853F200)),
    # Pokémon Let's Go Pikachu / Eevee (32 MB, each with a Translation Only build): FireRed rev 0 edited in place with rev
    # 0's map groups, its object graphics table repointed (0x0880B9D0, the pool of rev 0's 0x0839FDB0); booted with its own
    # new game's save (lets_go.txt: its long intro, CONTINUE).
    *[dict(name=f"Let's Go {v}", sha1=sha, family="FR", mapped=True, save=save, boot_file="lets_go.txt",
           a=dict(MAP_GROUPS=0x083526A8, OBJ_GFX_INFO=0x0880B9D0))
      for v, sha, save in [("Pikachu", "62bb900925118796fb963b7df92d02cb548c404e", "lets_go_pikachu"),
                           ("Pikachu (Translation Only)", "11f6ee3890a0aaeb95903471ec73413c846e86fc",
                            "lets_go_pikachu_translation"),
                           ("Eevee", "4a41d539cbf6108cfe3344db5ba997fc5660d77d", "lets_go_eevee"),
                           ("Eevee (Translation Only)", "5b6146adec1a30f88c565e8f555ab7a578825598",
                            "lets_go_eevee_translation")]],
    # Binary Emerald hacks: Emerald's code, mapped the same way.
    dict(name="Glazed 9.2.0", sha1="e10105d8544469c6a11ca2cf510289981df3c3b0", family="EM", mapped=True,
         save="glazed", a=dict(MAP_GROUPS=0x08486578)),
    # Emerald Kaizo: retail Emerald edited in place (95% byte for byte); no save of its own - retail's boots in it.
    dict(name="Emerald Kaizo v2.0", sha1="a7c4e34fafb53f2d5283eb6d43dad285c0dd40a8", family="EM", mapped=True,
         save="emerald_kaizo", a=dict(MAP_GROUPS=0x08486578)),
    # Pokémon RiverTeal (2026-12-07): retail Emerald edited in place, retail's map groups (its object palettes repointed:
    # the pools map it); no save of its own - a retail Emerald save boots in it.
    dict(name="RiverTeal (2026-12-07)", sha1="2a15013b8f8729a903f3b467d6fbee5657a53870", family="EM", mapped=True,
         save="riverteal", boot_file="riverteal.txt", a=dict(MAP_GROUPS=0x08486578)),
    # Emerald Legacy v1.1.4: pokeemerald rebuilt from its own source (agbcc, = the release byte for byte): every address
    # is its ELF's symbol. Emerald's map and sprites with ghoulslash's overworld expansion - ObjectEvent.spriteId at
    # +0x23, a u16 graphicsId at +2 of a template (its kind at +1, as Rogue's), 300 graphics records then the
    # VAR_OBJ_GFX_ID_* ids from 301 - so the EX family; SaveBlock1 grew (templates 0xDD8, vars 0x1510: offsetof).
    dict(name="Emerald Legacy v1.1.4", sha1="cbd71af65ee3dcd53280a6a12014bfb11e8f626a", family="EX",
         save="emerald_legacy", script=0x0809A294, a=dict(
             VMAP=0x03005FA0, MAP_HEADER=0x020374A4, MAP_GROUPS=0x084AF90C, SAVE_BLOCK1_PTR=0x03005F6C,
             CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x020374DC, SPRITES=0x02020630, COORD_OFFSET=0x02021BBC,
             COORD_OFFSET_Y=0x02021BBE, SPRITE_ORDER=0x020217F4, GMAIN=0x030024A0, CONTROLS_LOCKED=0x03000F2C,
             OBJ_GFX_INFO=0x085353B0, OBJ_PALETTES=0x0853C4B4, OBJ_FACING=0x0853535D, ELEVATION_PRIO=0x0853F004,
             SPRITE_PAL_TAGS=0x03000CF0, OBJ_GFX_VAR_FROM=301, OBJ_GFX_COUNT=300, TEMPLATE_KIND_AT=1,
             SB1_OFFSETS=0xDD8 | 0x1510 << 16)),
    # Pisces v1.5.4: an agbcc build of an older pokeemerald-expansion (Super Mariomon's shape), its own new game's save; RAM
    # by find_wide_addrs.py (gMain and the save pointers moved from retail's), triple-layer metatiles (24 bytes, as
    # Lazarus), gMapGroups its one code reference. Far-off
    # people not drawn (its SaveBlock1 grew: the templates at 0x16FC, its flags / vars not proven).
    dict(name="Pisces v1.5.4", sha1="31ba55bedc00addf7104debf0e47ca29a6483fd7", family="EM", mapped=True, save="pisces",
         boot_file="pisces.txt", script=0x080E6378, script_ram=0x0203F400,
         a=dict(VMAP=0x030048E0, MAP_HEADER=0x02038798, MAP_GROUPS=0x0879B400, SAVE_BLOCK1_PTR=0x030048AC,
                CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x020387D0, SPRITES=0x02020630, COORD_OFFSET=0x02021B3C,
                COORD_OFFSET_Y=0x02021B3E, SPRITE_ORDER=0x02021774, GMAIN=0x03002920, METATILE_SIZE=24,
                OBJ_GFX_INFO=0, OBJ_PALETTES=0, OBJ_FACING=0, ELEVATION_PRIO=0)),
    # R.O.W.E.: Emerald's code (mapped), its own maps - 12-bit metatile ids (elevation in the top 4 bits) and a 2048-
    # metatile primary tileset; gSprites moved: 0x02020538, from the symbol table the ROM carries (0x08FB0670) -
    # find_wide_addrs.py's 0x0201F5D0 was 58 entries early, which left every sprite past the sixth undrawn (the player,
    # an NPC). Its battles run from 0x0203F300 (ScriptContext1_SetupScript 0x080D94E5, the rowe_battle fixture's).
    dict(name="R.O.W.E. v2.1.9.1", sha1="81bd0f4bfa1c04ab2c6faab1bddd10e8a390ea77", family="EM", mapped=True,
         save="rowe", script=0x080D94E4, script_ram=0x0203F300,
         a=dict(METATILE_MASK=0xFFF, PRIMARY_OVERRIDE=2048, SPRITES=0x02020538)),
    # Quetzal: its own SaveBlock1 (pos 0x470 in, the app's NativeConfig), no far-off objects (its own templates).
    dict(name="Quetzal", sha1="d0658315da1e8827f66f15c3d3a000fe747e163e", family="EM", mapped=True, save="quetzal",
         pending="most map frames differ (its own engine: not mapped beyond the RAM yet)",
         a=dict(MAP_GROUPS=0x089286BC, SAVE_BLOCK1_PTR=0x030055BC, SB1_POS=0x470, MAP_HEADER=0x02038CB0,
                OBJ_GFX_INFO=0)),
    dict(name="Quetzal (Spanish)", sha1="fe346b5b0eb022e3a103f81e7dcefba6f1dc542f", family="EM", mapped=True,
         pending="as Quetzal",
         save="quetzal_es", a=dict(MAP_GROUPS=0x08934070, SAVE_BLOCK1_PTR=0x030055BC, SB1_POS=0x470,
                                   MAP_HEADER=0x02038CB0, OBJ_GFX_INFO=0)),
    # Super Mariomon: Emerald's code, its RAM 0x80 lower from the sprites on (sSpriteOrder: find_wide_addrs.py).
    *[dict(name=f"Super Mariomon v{v}", sha1=sha, family="EM", mapped=True, save=f"mariomon_v{v.replace('.', '_')}",
           a=dict(SPRITE_ORDER=0x02021774, MAP_GROUPS=groups))
      for v, sha, groups in [("1.5.2", "06e79d12afa578db97c23c1f7ba771fe2f8fe905", 0x086986B0),
                             ("1.5.1", "831fe0f97301f17b24a9cd4a64ef0520835c4dde", 0x0869821C),
                             ("1.4.2", "c2ee8cc6b0a80bde0f4fb0d4a2e1fb984bccec77", 0x0868438C),
                             ("1.3", "043512c2497871c018df606fb90ffbd4c81430f4", 0x08680194),
                             ("1.2.2", "08d1c275c0ba4d559b33427292702d61ad49fb5c", 0x086801D4),
                             ("1.2.1", "43dd208b23eade69aa3384301e934ecafbf6c2b3", 0x086801F4)]],
    # More expansion builds (scripts/find_wide_addrs.py, find_wide_objects.py; ScriptContext_SetupScript from the
    # battle fixtures or the signature push {r4-r6, lr}; ldr r4, =ctx; movs r6, r0; movs r0, r4; movs r5, #0).
    dict(name="Seaglass v3.0", sha1="b9f4d332d30fc88c379f9e037f9eae3b2755ead4", family="EX", save="emerald_seaglass",
         boot=["press B", "wait 30"] * 3, script=0x081EF598, a=dict(
             VMAP=0x03002464, MAP_HEADER=0x0200B04C, MAP_GROUPS=0x08B45148, SAVE_BLOCK1_PTR=0x030051B8,
             CAMERA_OFFSET=0x030023F4, OBJECT_EVENTS=0x0200564C, SPRITES=0x02039810, COORD_OFFSET=0x0203AD1C,
             COORD_OFFSET_Y=0x0203AD1E, SPRITE_ORDER=0x0203A954, GMAIN=0x030014B4, CONTROLS_LOCKED=0x03005644,
             OBJ_GFX_INFO=0x085CE6BC, OBJ_PALETTES=0x085D4234, OBJ_FACING=0x085CE668, ELEVATION_PRIO=0x085D7618,
             SPRITE_PAL_TAGS=0x03006644, OBJ_GFX_VAR_FROM=0x103, SB1_OFFSETS=0xDC0 | 0x14EC << 16)),
    dict(name="Emerald Imperium v1.3.1", sha1="1d20091c4d936f5eb122db8780554dd0829ffb63", family="EX", save="imperium",
         boot=["press B", "wait 30"] * 3, script=0x08200930, a=dict(
             VMAP=0x030050AC, MAP_HEADER=0x0200A68C, MAP_GROUPS=0x08FC2F74, SAVE_BLOCK1_PTR=0x03006218,
             CAMERA_OFFSET=0x03000988, OBJECT_EVENTS=0x0200A6C4, SPRITES=0x0203D2A8, COORD_OFFSET=0x0203E7B4,
             COORD_OFFSET_Y=0x0203E7B6, SPRITE_ORDER=0x0203E3EC, GMAIN=0x03004218, CONTROLS_LOCKED=0x03000E84,
             OBJ_GFX_INFO=0x0860AB14, OBJ_PALETTES=0x086108F0, OBJ_FACING=0x0860AAC0, ELEVATION_PRIO=0x08613DD0,
             SPRITE_PAL_TAGS=0x03001204, OBJ_GFX_VAR_FROM=0x106, SB1_OFFSETS=0x13C4 | 0x1AF0 << 16)),
    # Rogue: gMapGroups from its save (the current map's header -> its group's array -> the table).
    dict(name="Emerald Rogue v2.2.1-EX", sha1="7600af1fe08444c850c3c1227fd7dfd81336ae8e", family="EX",
         save="emerald_rogue", boot=["press B", "wait 30"] * 3, script=0x081FC240, a=dict(
             VMAP=0x03002410, MAP_HEADER=0x020264B4, MAP_GROUPS=0x0928BF04, SAVE_BLOCK1_PTR=0x03003614,
             CAMERA_OFFSET=0x030023A0, OBJECT_EVENTS=0x02020A48, SPRITES=0x0203C690, COORD_OFFSET=0x0203DB9C,
             COORD_OFFSET_Y=0x0203DB9E, SPRITE_ORDER=0x0203D7D4, GMAIN=0x030014B4, CONTROLS_LOCKED=0x03003C1C,
             # Its templates: graphicsId a u16 at +2 (kind at +1); records to 0x268, vars not drawn (where its vars
             # sit isn't known: 0xFFFF = none); no palette tag list found, so ROM palettes untinted.
             OBJ_GFX_INFO=0x08ACD2C8, OBJ_PALETTES=0x08AFE298, OBJ_FACING=0x08ACA598, ELEVATION_PRIO=0x08B018C0,
             OBJ_GFX_VAR_FROM=0xFFFF, OBJ_GFX_COUNT=0x269, TEMPLATE_KIND_AT=1, SB1_OFFSETS=0xED0)),
    # Rogue's Vanilla build: the RAM by find_wide_addrs.py (gSprites 0x0201C000 by hand: its scan finds none, three
    # in-use entries whose OAM isn't shown; sSpriteOrder 0x1144 past it as on EX), the objects by find_wide_objects.py
    # but gObjectEventGraphicsInfoPointers (0x08899DE0, 600 entries: vanilla's 239, VAR_OBJ_GFX_ID_* at 240-255, then
    # Rogue's own from 256 - the player's outfit), gMapGroups from its save's map header. ObjectEvent and its templates
    # are EX's shape (spriteId +0x23, graphicsId a u16 at +2 of a template); SaveBlock1's templates 0xED0, its vars
    # 0x15FC (the templates' 0x600 + 300 flag bytes, FLAGS_COUNT 0x960 in its constants/flags.h).
    dict(name="Emerald Rogue v2.2.1-Vanilla", sha1="95a91a0863ed43dd17d6f4a99f70d592725dd6cc", family="EX",
         save="emerald_rogue_vanilla", boot_file="emerald_rogue_vanilla.txt", script=0x081CA208, a=dict(
             VMAP=0x030023F8, MAP_HEADER=0x020297B0, MAP_GROUPS=0x08B59614, SAVE_BLOCK1_PTR=0x030035FC,
             CAMERA_OFFSET=0x03002388, OBJECT_EVENTS=0x02023D44, SPRITES=0x0201C000, COORD_OFFSET=0x0201D50C,
             COORD_OFFSET_Y=0x0201D50E, SPRITE_ORDER=0x0201D144, GMAIN=0x030014B4, CONTROLS_LOCKED=0x03003B9C,
             OBJ_GFX_INFO=0x08899DE0, OBJ_PALETTES=0x088B08B4, OBJ_FACING=0x08894E84, ELEVATION_PRIO=0x088B357C,
             OBJ_GFX_COUNT=600, TEMPLATE_KIND_AT=1, SB1_OFFSETS=0xED0 | 0x15FC << 16)),
    # Heart and Soul: SaveBlock1's pos 4 bytes in; FireRed's 640 primary metatiles on its own layouts (MapLayout +0x18 =
    # 2), Emerald's 512 on the Emerald ones it kept (0); the RHH splash boot (default.txt's A presses talk to the follower).
    dict(name="Heart and Soul v2.0.6", sha1="79ee6df0869c1773c8c6a5f764afc1f8d833d8bb", family="EX",
         save="heart_and_soul", boot_file="rhh_splash.txt", script=0x08208094, a=dict(
             VMAP=0x0300306C, MAP_HEADER=0x02001D0C, MAP_GROUPS=0x092DF5A4, SAVE_BLOCK1_PTR=0x030041D8, SB1_POS=4,
             CAMERA_OFFSET=0x03000BDC, OBJECT_EVENTS=0x020017F4, SPRITES=0x0203A764, COORD_OFFSET=0x0203A2DE,
             COORD_OFFSET_Y=0x0203A2E0, SPRITE_ORDER=0x0203A29C, GMAIN=0x03005BD8, PAN_OFF=12,
             CONTROLS_LOCKED=0x03001FDD, PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=1,
             OBJ_GFX_INFO=0x0850C6F4, OBJ_PALETTES=0x085036B0, OBJ_FACING=0x084FFF58, ELEVATION_PRIO=0x08500360,
             OBJ_GFX_VAR_FROM=0xFFFF, OBJ_GFX_COUNT=0x224, SB1_OFFSETS=0x138C | 0x1ABC << 16)),
    # Heart and Soul Legends M9.16: Heart and Soul rebuilt on expansion 1.15.2, its save and layouts (SaveBlock1's pos 4 bytes
    # in, FireRed's 640 primaries on its own layouts), every RAM address moved (scripts/find_wide_addrs.py --pos 4 on the
    # Discord save, find_wide_objects.py); gMapGroups from the current map's header (its 50 code references); the controls lock
    # the byte its START menu's inlined LockPlayerFieldControls sets. Its var-picked graphics aren't drawn far off.
    dict(name="Heart and Soul Legends M9.16", sha1="18624b59e398eb1406d236150bfac2c685e84c45", family="EX",
         save="heart_and_soul_legends", boot_file="rhh_splash.txt", script=0x082B44FC, a=dict(
             VMAP=0x03003F24, MAP_HEADER=0x0201FBD0, MAP_GROUPS=0x0927D97C, SAVE_BLOCK1_PTR=0x030035C8, SB1_POS=4,
             CAMERA_OFFSET=0x03000E8C, OBJECT_EVENTS=0x020009A8, SPRITES=0x0201D9F4, COORD_OFFSET=0x0201FB76,
             COORD_OFFSET_Y=0x0201FB78, SPRITE_ORDER=0x0203B9B0, GMAIN=0x03003650,
             CONTROLS_LOCKED=0x03000A7B, PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=1,
             OBJ_GFX_INFO=0x08B30510, OBJ_PALETTES=0x08A42C38, OBJ_FACING=0x08A5C89C, ELEVATION_PRIO=0x08A5C964,
             OBJ_GFX_VAR_FROM=0xFFFF, OBJ_GFX_COUNT=243, SB1_OFFSETS=0x138C | 0x1ABC << 16)),
    # M9.17f: M9.16's layout with its globals moved (the same finders; its tables found by M9.16's contents).
    dict(name="Heart and Soul Legends M9.17f", sha1="60eeefa2f55c689b5004b95ee8959279ee78f183", family="EX",
         save="heart_and_soul_legends_m9_17f", boot_file="rhh_splash.txt", script=0x082B54F0, a=dict(
             VMAP=0x03003F70, MAP_HEADER=0x0201FBD0, MAP_GROUPS=0x093BBE44, SAVE_BLOCK1_PTR=0x03003610, SB1_POS=4,
             CAMERA_OFFSET=0x03000EC8, OBJECT_EVENTS=0x020009A8, SPRITES=0x0201D9F4, COORD_OFFSET=0x0201FB76,
             COORD_OFFSET_Y=0x0201FB78, SPRITE_ORDER=0x0203C1AC, GMAIN=0x03003698,
             CONTROLS_LOCKED=0x03000AB3, PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=1,
             OBJ_GFX_INFO=0x08BDC5C0, OBJ_PALETTES=0x08AEFAF4, OBJ_FACING=0x08B06E68, ELEVATION_PRIO=0x08B0716C,
             OBJ_GFX_VAR_FROM=0xFFFF, OBJ_GFX_COUNT=243, SB1_OFFSETS=0x138C | 0x1ABC << 16)),
    # Generation 3 Evolved: pokeemerald-expansion 1.16.3's FireRed build (EX80: 80 sprites; LAYOUT_VERSIONED 2: its FireRed
    # layouts, MapLayout +0x18 = 1, have FireRed's tilesets - u32 attributes, 640 tiles and metatiles, 7 palettes - and their
    # border's size at +0x19 / +0x1A; its Emerald ones, 0 there, Emerald's). find_wide_addrs.py --sprites 80 on its own save;
    # gMapGroups from the current map's header (19 code references); the controls lock the byte its START menu sets.
    # Far-off people aren't drawn (one live object in its bedroom: the graphics table not proven).
    dict(name="Generation 3 Evolved v1.0.22", sha1="558de0902cc92f67d10f0524724a46a37afbe003", family="EX80",
         save="gen3_evolved", boot_file="gen3_evolved.txt", script=0x0820B154, script_ram=0x0203F000, a=dict(
             VMAP=0x0300261C, MAP_HEADER=0x02001B88, MAP_GROUPS=0x090C57A8, SAVE_BLOCK1_PTR=0x030052E0,
             CAMERA_OFFSET=0x030013A8, OBJECT_EVENTS=0x02001628, SPRITES=0x02037168, COORD_OFFSET=0x02036C22,
             COORD_OFFSET_Y=0x02036C24, SPRITE_ORDER=0x02036BD0, GMAIN=0x030067DC, CONTROLS_LOCKED=0x0300178C,
             PAN_OFF=12, PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=2)),
    # 1.0.17 and 1.0.26: 1.0.22's RAM but gSprites and what follows it, their own gMapGroups (the same finders).
    *[dict(name=f"Generation 3 Evolved v{v}", sha1=sha, family="EX80", save=save, boot_file="gen3_evolved.txt",
           script=script, script_ram=0x0203F000, a=dict(
               VMAP=0x0300261C, MAP_HEADER=0x02001B88, MAP_GROUPS=groups, SAVE_BLOCK1_PTR=0x030052E0,
               CAMERA_OFFSET=0x030013A8, OBJECT_EVENTS=0x02001628, SPRITES=spr, COORD_OFFSET=coord,
               COORD_OFFSET_Y=coord + 2, SPRITE_ORDER=order, GMAIN=0x030067DC, CONTROLS_LOCKED=0x0300178C,
               PAN_OFF=12, PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=2))
      for v, sha, save, script, groups, spr, coord, order in [
          ("1.0.17", "35dd71e1831e39ca6ac5ec1f76a49eaab9812095", "gen3_evolved_v1_0_17", 0x0820AEA4, 0x090C52B0, 0x02037100,
           0x02036BBA, 0x02036B68),
          ("1.0.26", "26d9feea3e8dde937a6f43ebb24758e515be8a61", "gen3_evolved_v1_0_26", 0x0820B554, 0x090C5E10, 0x02037154,
           0x02036C0E, 0x02036BBC)]],
    # 1.1.6: rebuilt, every RAM global moved (the same finders on its own new-game save; the controls lock the byte the
    # START menu sets, just before the script contexts).
    dict(name="Generation 3 Evolved v1.1.6", sha1="118206eed741488cc99833be235dd5fdc51a9b3d", family="EX80",
         save="gen3_evolved_v1_1_6", boot_file="gen3_evolved.txt", script=0x08216D68, script_ram=0x0203F000, a=dict(
             VMAP=0x03002660, MAP_HEADER=0x02001BC4, MAP_GROUPS=0x0908014C, SAVE_BLOCK1_PTR=0x03005324,
             CAMERA_OFFSET=0x03001308, OBJECT_EVENTS=0x02001660, SPRITES=0x020385B4, COORD_OFFSET=0x0203806E,
             COORD_OFFSET_Y=0x02038070, SPRITE_ORDER=0x0203801C, GMAIN=0x03006820, CONTROLS_LOCKED=0x03001744,
             PAN_OFF=12, PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=2)),
    # Journey 1.0.3 / 1.0.4: pokeemerald-expansion 1.17.2's FireRed build on 64 sprites (EX). Its layouts' kind byte (+0x18)
    # is the engine's isFrlg grown to three values (LAYOUT_VERSIONED 3): 1 = FireRed's tilesets (u32 attributes) and a sized
    # border, as Generation 3 Evolved's Kanto; 2 (Route 1 and most of its own maps) = the engine's u16 attributes and 2x2
    # border with FireRed's 640-metatile primary tilesets; 0 = Emerald's (one map). find_wide_addrs.py on its own save
    # (`journey`, which loads in 1.0.4), gMapGroups through the current map's header (groups 0-33 empty, Kanto from 34);
    # gSpriteCoordOffsetX the one of two matching copies the code loads; the controls lock the byte its
    # ScriptContext_SetupScript and START menu set. Far-off people aren't drawn (its object tables not mapped).
    # Pending, so only the field reads use it: battles come out exact (verify_wide.py), but no map frame does. Journey
    # draws a metatile through code of its own (0x09F7C4E8 in 1.0.3, called by DrawMetatileAt): a per-map table swaps
    # tile entries for tiles it loads past the tilesets (0x3B0+, the autumn trees' colours by place), some of them animated
    # and picked by the cell's coordinates, so the margins can't be rebuilt from the metatiles alone; and the field's
    # sprites (player, follower, people) are left out of the rebuild.
    dict(name="Journey v1.0.3", sha1="ad473f849b952efe224a8b968e523b49a8afad65", family="EX", save="journey",
         pending="its own metatile drawing (tiles swapped by place) and the field's sprites: every map frame differs",
         boot_file="journey.txt", script=0x08251320, script_ram=0x0203F000, a=dict(
             VMAP=0x03003DD0, MAP_HEADER=0x02000070, MAP_GROUPS=0x092C8E30, SAVE_BLOCK1_PTR=0x03002780,
             CAMERA_OFFSET=0x030010A4, OBJECT_EVENTS=0x02003278, SPRITES=0x02004420, COORD_OFFSET=0x02023594,
             COORD_OFFSET_Y=0x02023596, SPRITE_ORDER=0x0203BA8C, GMAIN=0x03002A90, CONTROLS_LOCKED=0x03000C1B,
             PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=3)),
    # 1.0.4: 1.0.3 rebuilt, every global moved (the same finders on 1.0.3's save); its camera pans sit 4 bytes before
    # sFieldCameraOffset (PAN_OFF -4).
    dict(name="Journey v1.0.4", sha1="9367bb24f02149fa6107fc3dab5b78763a001ffd", family="EX", save="journey_v1_0_4",
         pending="as Journey v1.0.3",
         boot_file="journey.txt", script=0x0822711C, script_ram=0x0203F000, a=dict(
             VMAP=0x03002818, MAP_HEADER=0x02005298, MAP_GROUPS=0x0933C994, SAVE_BLOCK1_PTR=0x030054DC,
             CAMERA_OFFSET=0x03000E5C, OBJECT_EVENTS=0x0200495C, SPRITES=0x02039FF0, COORD_OFFSET=0x02039B6C,
             COORD_OFFSET_Y=0x02039B6E, SPRITE_ORDER=0x02039B2C, GMAIN=0x03006A18, CONTROLS_LOCKED=0x03002008,
             PAN_OFF=-4, PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=3)),
    # 1.1.7: 1.1.6's layout, IWRAM's save pointers, gMain and the map's buffer 8 higher, gSprites and what follows it 0xC
    # (the same finders on 1.0.22's save, which loads in it), gMapGroups 0x328 on; the controls lock the byte the field-lock
    # trio writes.
    dict(name="Generation 3 Evolved v1.1.7", sha1="3ea196b323a062dc61d9ae6880110299b20596c0", family="EX80",
         save="gen3_evolved_v1_1_7", boot_file="gen3_evolved.txt", script=0x082170D0, script_ram=0x0203F000, a=dict(
             VMAP=0x03002668, MAP_HEADER=0x02001BC4, MAP_GROUPS=0x09080474, SAVE_BLOCK1_PTR=0x0300532C,
             CAMERA_OFFSET=0x03001308, OBJECT_EVENTS=0x02001660, SPRITES=0x020385C0, COORD_OFFSET=0x0203807A,
             COORD_OFFSET_Y=0x0203807C, SPRITE_ORDER=0x02038028, GMAIN=0x03006828, CONTROLS_LOCKED=0x03001748,
             PAN_OFF=12, PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=2)),
    # Modern Emerald v3.6: resetes12's pokeemerald built with gcc, expansion's object events (spriteId +0x23, u16 template
    # graphics ids); its RAM is its tag's build's (gMapHeader, gSaveBlock1Ptr, gSprites, gObjectEvents from the .map, the
    # statics by find_wide_addrs.py), gMapGroups through the current map's header, the objects by find_wide_objects.py
    # (SaveBlock1's templates / flags / vars 0xF4 past Emerald's: its Items pocket holds 90).
    dict(name="Modern Emerald v3.6", sha1="ab3bc012598d73dce965450df79893aeff97c834", family="EX", save="modern_emerald",
         boot_file="modern_emerald.txt", script=0x081D940C, script_ram=0x0203FD00, a=dict(
             VMAP=0x030024F4, MAP_HEADER=0x0200C22C, MAP_GROUPS=0x08CDEC28, SAVE_BLOCK1_PTR=0x030036F0,
             CAMERA_OFFSET=0x03002484, OBJECT_EVENTS=0x0200682C, SPRITES=0x0203D86C, COORD_OFFSET=0x0203EDF8,
             COORD_OFFSET_Y=0x0203EDFA, SPRITE_ORDER=0x0203EA30, GMAIN=0x03001574, CONTROLS_LOCKED=0x03003B78,
             OBJ_GFX_INFO=0x08801B00, OBJ_PALETTES=0x088133E8, OBJ_FACING=0x08801AAC, ELEVATION_PRIO=0x0881647C,
             SPRITE_PAL_TAGS=0x03004B8C, SB1_OFFSETS=0xD64 | 0x1490 << 16)),
    # Platinum Emerald v0.52.1: expansion 1.17.1 (find_wide_addrs.py on its own new game; gSpriteCoordOffsetY sits before X
    # there), Generation 3 Evolved's two kinds of map (LAYOUT_VERSIONED 2: its Kanto layouts FireRed's) on 64 sprites, gMapGroups through the current map's header, the controls lock its ScriptContext_SetupScript's. Far-off people
    # not drawn (not mapped yet).
    dict(name="Platinum Emerald v0.52.1", sha1="d3361269f980993e7765e1e52b6f7be7009b3e9c", family="EX",
         save="platinum_emerald", boot_file="platinum_emerald.txt", script=0x081DD4D0, script_ram=0x0203F400, a=dict(
             VMAP=0x030025D0, MAP_HEADER=0x0200244C, MAP_GROUPS=0x0991273C, SAVE_BLOCK1_PTR=0x030052A0,
             CAMERA_OFFSET=0x0300151C, OBJECT_EVENTS=0x02001F1C, SPRITES=0x0203CDEC, COORD_OFFSET=0x0203C916,
             COORD_OFFSET_Y=0x0203C914, SPRITE_ORDER=0x0203CDA8, GMAIN=0x03006798, CONTROLS_LOCKED=0x030018FC,
             PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=2)),
    # Super Emerald v1.8: expansion 1.18.0 on Emerald's maps and save layout (find_wide_addrs.py on its save, two steps up and
    # left of where it stands on Route 114; PAN_OFF 12), gMapGroups through the current map's header (Route 114, 0.29), the
    # objects by find_wide_objects.py (5 of 6 live objects agree; SaveBlock1's templates Emerald's 0xC70, vars 0x14B8 from its
    # GF ROM header), the controls lock the byte UnlockPlayerFieldControls / ArePlayerFieldControlsLocked share. Its
    # metatiles are triple-layer (24 bytes, all three BGs each): a 16-byte read drew the wrong ones.
    dict(name="Super Emerald v1.8", sha1="9c0715a0958de697bcb12a052bc6adb244fccf39", family="EX", save="super_emerald",
         boot_file="super_emerald.txt", script=0x0821084C, script_ram=0x0203F400, a=dict(
             VMAP=0x03002498, MAP_HEADER=0x02001BB0, MAP_GROUPS=0x09541624, SAVE_BLOCK1_PTR=0x0300515C,
             CAMERA_OFFSET=0x03001268, OBJECT_EVENTS=0x0200169C, SPRITES=0x02038670, COORD_OFFSET=0x020380EC,
             COORD_OFFSET_Y=0x020380EE, SPRITE_ORDER=0x020380AC, GMAIN=0x03006658, CONTROLS_LOCKED=0x03001658,
             PAN_OFF=12, METATILE_SIZE=24, OBJ_GFX_INFO=0x085F9C54, OBJ_PALETTES=0x085EC8FC, OBJ_FACING=0x085E9854, ELEVATION_PRIO=0x085E9A2C,
             SPRITE_PAL_TAGS=0x030017C0, OBJ_GFX_VAR_FROM=0xF0, SB1_OFFSETS=0xC70 | 0x14B8 << 16)),
    # Platinum Emerald v0.54.8: v0.52.1 rebuilt (still expansion 1.17.1), each of v0.52.1's addresses paired with this build's by
    # their literal-pool sites (the instructions round each, pool offsets and calls blanked): IWRAM +0x98, the sprites and
    # camera globals +0x1B0, the rest of EWRAM +0x10; gMapGroups 0x09916A58 (14 of 16 sites). v0.52.1's save boots in it.
    dict(name="Platinum Emerald v0.54.8", sha1="5cb695eecae1c7edcacb9d299edd9fe542e00db9", family="EX",
         save="platinum_emerald_v0_54_8", boot_file="platinum_emerald_v0_54_8.txt", script=0x081E0F38, script_ram=0x0203F400, a=dict(
             VMAP=0x03002668, MAP_HEADER=0x0200245C, MAP_GROUPS=0x09916A58, SAVE_BLOCK1_PTR=0x03005338,
             CAMERA_OFFSET=0x030015B4, OBJECT_EVENTS=0x02001F2C, SPRITES=0x0203CF9C, COORD_OFFSET=0x0203CAC6,
             COORD_OFFSET_Y=0x0203CAC4, SPRITE_ORDER=0x0203CF58, GMAIN=0x03006830, CONTROLS_LOCKED=0x03001994,
             PRIMARY_OVERRIDE=640, LAYOUT_VERSIONED=2)),
    # Wishes of Tomorrow 1.2.6: expansion 1.15.3 (find_wide_addrs.py on its own new game, two steps up and left of its
    # bedroom door; PAN_OFF 12 like Generation 3 Evolved), gMapGroups through the current map's header, the controls lock
    # the byte its ScriptContext_SetupScript sets (find_wide_objects.py's lock pair agrees). Far-off people not drawn
    # (its graphics table matched only 2 of 3 live objects).
    dict(name="Wishes of Tomorrow v1.2.6", sha1="60182b934d2e8eb3eef226a9bbc25e5df6becd4f", family="EX", save="wishes", boot_file="wishes.txt",
         script=0x081FDCC9, script_ram=0x0203FC00, a=dict(
             VMAP=0x03002568, MAP_HEADER=0x02001AE8, MAP_GROUPS=0x08F90738, SAVE_BLOCK1_PTR=0x0300522C,
             CAMERA_OFFSET=0x030012DC, OBJECT_EVENTS=0x020015D4, SPRITES=0x02035880, COORD_OFFSET=0x020353FA,
             COORD_OFFSET_Y=0x020353FC, SPRITE_ORDER=0x020353B8, GMAIN=0x03006728, CONTROLS_LOCKED=0x03001710,
             PAN_OFF=12)),
    # Petalburg Dynasty v1.9.1: expansion 1.16.4, Wishes of Tomorrow's recipe (find_wide_addrs.py on its own new game, two
    # steps down from the gym's door; PAN_OFF 12), gMapGroups through the current map's header (19 code references), the
    # controls lock the byte its ScriptContext_SetupScript (0x08216DB4) sets (find_wide_objects.py's lock pair agrees).
    # Far-off people not drawn (its graphics table matched 7 of 8 live objects).
    dict(name="Petalburg Dynasty v1.9.1", sha1="0d2e71cb8302567d4bade87ffe4e75b67daedbbd", family="EX",
         save="petalburg_dynasty_v1_9_1", boot_file="petalburg_dynasty.txt", script=0x08216DB5, script_ram=0x0203F000, a=dict(
             VMAP=0x030027A0, MAP_HEADER=0x02001BA8, MAP_GROUPS=0x08F094E0, SAVE_BLOCK1_PTR=0x03005464,
             CAMERA_OFFSET=0x030012DC, OBJECT_EVENTS=0x02001694, SPRITES=0x0203A5EC, COORD_OFFSET=0x0203A166,
             COORD_OFFSET_Y=0x0203A168, SPRITE_ORDER=0x0203A124, GMAIN=0x03006960, CONTROLS_LOCKED=0x03001964,
             PAN_OFF=12)),
    # Light and Shadow v2.0.4: expansion 1.15.2, Wishes of Tomorrow's recipe (find_wide_addrs.py on its own new game from the
    # house and from Route 101, the same answer; PAN_OFF 12), gMapGroups through the current map's header, the controls lock
    # the byte its ScriptContext_SetupScript (0x081F3E08) sets. The far-off people's tables from find_wide_objects.py (5 of 5
    # live objects agree on the graphics table, its lock pair agrees).
    dict(name="Light and Shadow v2.0.4", sha1="369aca7dca71596f8e6e9098c3c6e4faed86f329", family="EX",
         save="light_and_shadow", boot_file="light_and_shadow_route.txt", script=0x081F3E09, script_ram=0x0203FC00, a=dict(
             VMAP=0x0300250C, MAP_HEADER=0x02001AD4, MAP_GROUPS=0x08FED4DC, SAVE_BLOCK1_PTR=0x030051D0,
             CAMERA_OFFSET=0x030012DC, OBJECT_EVENTS=0x020015C0, SPRITES=0x0203580C, COORD_OFFSET=0x02035386,
             COORD_OFFSET_Y=0x02035388, SPRITE_ORDER=0x02035344, GMAIN=0x030066CC, CONTROLS_LOCKED=0x030016C8,
             PAN_OFF=12, OBJ_GFX_INFO=0x08468894, OBJ_PALETTES=0x084623A4, OBJ_FACING=0x0845ED94,
             ELEVATION_PRIO=0x0845F174, SPRITE_PAL_TAGS=0x03001830, OBJ_GFX_VAR_FROM=0xF0,
             SB1_OFFSETS=0xC70 | 0x13DA << 16)),
    # Fire of Sky v1.0.3: expansion 1.13.4 built with link-time optimization (its EWRAM in an order of its own), the same recipe
    # (TOWN SQUARE and MOUNTAIN PATH, the same answer; PAN_OFF 8), gMapGroups by walking its maps, the controls lock the byte
    # its ScriptContext_SetupScript (0x0820A27C) sets. Triple-layer metatiles. 8 of 9 live objects agree on the graphics table.
    dict(name="Fire of Sky v1.0.3", sha1="b9a94b4d07b149ec3227ce763d15e83445241bd6", family="EX",
         save="fire_of_sky", boot_file="fire_of_sky_route.txt", script=0x0820A27D, script_ram=0x0203FC00, a=dict(
             VMAP=0x03003684, MAP_HEADER=0x02003F9C, MAP_GROUPS=0x08E4D280, SAVE_BLOCK1_PTR=0x03002D18,
             CAMERA_OFFSET=0x030005D0, OBJECT_EVENTS=0x020226EC, SPRITES=0x02002C38, COORD_OFFSET=0x02003F38,
             COORD_OFFSET_Y=0x02003F3A, SPRITE_ORDER=0x020392F4, GMAIN=0x03002DA4, CONTROLS_LOCKED=0x030001A3,
             PAN_OFF=8, OBJ_GFX_INFO=0x08B3A458, OBJ_PALETTES=0x08B3AEC0, OBJ_FACING=0x08ABFC14,
             ELEVATION_PRIO=0x08ABFFD8, SPRITE_PAL_TAGS=0x03000388, OBJ_GFX_VAR_FROM=0xF9,
             SB1_OFFSETS=0xC70 | 0x139C << 16, METATILE_SIZE=24)),
    # Wild Indigo v1.0.2: expansion 1.16.0, matched function by function with a build of that tag, then read on its TWILIGHT
    # PLATEAU (PAN_OFF 12). Its object events are 0x28 bytes (pk_wide.c's WILD_INDIGO_CRC). No far-off people: most of its
    # characters are overworld Pokemon, whose graphics ids (0x4000 on) aren't in the graphics table.
    dict(name="Wild Indigo v1.0.2", sha1="f6229466c9a3276b0781351b2e456bd2f3fcc71c", family="EX",
         save="wild_indigo", boot_file="wild_indigo_route.txt", script=0x081E78B1, script_ram=0x0203FC00, a=dict(
             VMAP=0x03002508, MAP_HEADER=0x02001DAC, MAP_GROUPS=0x08EB4AC8, SAVE_BLOCK1_PTR=0x030051CC,
             CAMERA_OFFSET=0x030012E4, OBJECT_EVENTS=0x02001858, SPRITES=0x0203558C, COORD_OFFSET=0x02035106,
             COORD_OFFSET_Y=0x02035108, SPRITE_ORDER=0x020350C4, GMAIN=0x030066C8, CONTROLS_LOCKED=0x030016CC,
             PAN_OFF=12, SB1_OFFSETS=0xCB0 | 0x13DC << 16)),
    # Wishes of Tomorrow 1.3.2 / 1.3.0: 1.2.6 rebuilt, the two sharing their RAM (find_wide_addrs.py on 1.2.6's save in each,
    # a step up first: MUNEN VILLAGE's fence is under the player). The camera offset didn't move, most IWRAM +0x10 and the
    # sprites +0x290; the controls lock is again the byte its ScriptContext_SetupScript sets (its literal 0x03001718 + 4),
    # gMapGroups each build's own (13 / 18 pool words, like 1.2.6's). Far-off people not drawn, like 1.2.6.
    dict(name="Wishes of Tomorrow v1.3.2", sha1="4a0eb6afb076aad32deadf8531da8dc8d2929cbf", family="EX", save="wishes_v1_3_2",
         boot_file="wishes_v1_3_2.txt", script=0x082021B5, script_ram=0x0203FC00, a=dict(
             VMAP=0x03002578, MAP_HEADER=0x02001AF8, MAP_GROUPS=0x09087350, SAVE_BLOCK1_PTR=0x0300523C,
             CAMERA_OFFSET=0x030012DC, OBJECT_EVENTS=0x020015E4, SPRITES=0x02035B10, COORD_OFFSET=0x0203568A,
             COORD_OFFSET_Y=0x0203568C, SPRITE_ORDER=0x02035648, GMAIN=0x03006738, CONTROLS_LOCKED=0x0300171C,
             PAN_OFF=12)),
    dict(name="Wishes of Tomorrow v1.3.0", sha1="0fb19d1d9ed68b550a4c1f562eaf0977d1007dbc", family="EX", save="wishes_v1_3_0",
         boot_file="wishes_v1_3_0.txt", script=0x08201EA9, script_ram=0x0203FC00, a=dict(
             VMAP=0x03002578, MAP_HEADER=0x02001AF8, MAP_GROUPS=0x09086ADC, SAVE_BLOCK1_PTR=0x0300523C,
             CAMERA_OFFSET=0x030012DC, OBJECT_EVENTS=0x020015E4, SPRITES=0x02035B10, COORD_OFFSET=0x0203568A,
             COORD_OFFSET_Y=0x0203568C, SPRITE_ORDER=0x02035648, GMAIN=0x03006738, CONTROLS_LOCKED=0x0300171C,
             PAN_OFF=12)),
    # Team Rocket Edition: Dragonsden Version 1.5: an older pokeemerald-expansion built with agbcc (Emerald's RAM where it
    # kept it; expansion's object events), find_wide_addrs.py on the Discord save. gMapGroups is its one code reference's
    # (0x080BA0A8): its group lists sit at addresses 2 past a word, which the shape search skips. The controls lock is
    # sScriptContext2Enabled, ScriptContext2_Enable's literal (the lock pair's registers differ from expansion's). Its
    # metatiles are triple-layer over FireRed's 640-metatile primaries. Far-off people not drawn (no sprite palette tag
    # list found).
    dict(name="Team Rocket Edition: Dragonsden Version 1.5", sha1="40780347d0b4df6bf491eaf12603e5422caee677", family="EX",
         save="team_rocket", boot_file="team_rocket.txt", script=0x080CEDC5, script_ram=0x0203F800, a=dict(
             VMAP=0x03005280, MAP_HEADER=0x020382D8, MAP_GROUPS=0x08A335D8, SAVE_BLOCK1_PTR=0x0300524C,
             CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x02038314, SPRITES=0x02020630, COORD_OFFSET=0x02021BBC,
             COORD_OFFSET_Y=0x02021BBE, SPRITE_ORDER=0x020217F4, GMAIN=0x030032E0, CONTROLS_LOCKED=0x03000F2C,
             METATILE_SIZE=24, PRIMARY_OVERRIDE=640)),
    # Team Rocket Edition 2026 v3.1 (Spanish): expansion 1.14.4 (find_wide_addrs.py on its own save; its camera pans 4
    # bytes before the camera offset, PAN_OFF -4), gMapGroups through the current map's header, the controls lock the
    # byte its ScriptContext_SetupScript sets; Dragonsden's triple-layer metatiles over 640 primaries. Far-off people not
    # drawn (one live object).
    dict(name="Team Rocket Edition 2026 v3.1", sha1="32d9e438ab791a0477fffe9f1cca750cab5a4a80", family="EX",
         save="team_rocket_v3_1",
         boot_file="team_rocket_v3_1.txt", script=0x081A4174, script_ram=0x02030100, a=dict(
             VMAP=0x03002F90, MAP_HEADER=0x020011A0, MAP_GROUPS=0x093F99A4, SAVE_BLOCK1_PTR=0x030040F0,
             CAMERA_OFFSET=0x03000BD8, OBJECT_EVENTS=0x02000C90, SPRITES=0x0203C8E4, COORD_OFFSET=0x0203C45E,
             COORD_OFFSET_Y=0x0203C460, SPRITE_ORDER=0x0203C41C, GMAIN=0x03005CCC, CONTROLS_LOCKED=0x03001FCC,
             PAN_OFF=-4, METATILE_SIZE=24, PRIMARY_OVERRIDE=640)),
    # Ceruleum v1.1.1: expansion 1.13.2, Wishes of Tomorrow's recipe (find_wide_addrs.py on its own new game, camera pans
    # at +12, gMapGroups through the current map's header, the controls lock the byte its ScriptContext_SetupScript sets).
    # Far-off people not drawn yet.
    dict(name="Ceruleum v1.1.1", sha1="2b0b608666cc2d553ce08d88fa76dce1fa577e51", family="EX", save="ceruleum", boot_file="ceruleum.txt",
         script=0x081E2869, script_ram=0x0203F000, a=dict(
             VMAP=0x03002544, MAP_HEADER=0x02006808, MAP_GROUPS=0x08FA4FC4, SAVE_BLOCK1_PTR=0x03005220,
             CAMERA_OFFSET=0x030012D4, OBJECT_EVENTS=0x0200B864, SPRITES=0x0203B0D0, COORD_OFFSET=0x0203AC4A,
             COORD_OFFSET_Y=0x0203AC4C, SPRITE_ORDER=0x0203AC08, GMAIN=0x0300671C, CONTROLS_LOCKED=0x030016E8,
             PAN_OFF=12)),
    # Ceruleum's other v1.1.1 build: the same RAM, its data 0x30 lower, its code past 0x081E0000 0x1C lower.
    dict(name="Ceruleum v1.1.1 (other build)", sha1="1e27af00f8969375428a4393faccc87eebb93dca", family="EX",
         save="ceruleum", boot_file="ceruleum.txt", script=0x081E284D, script_ram=0x0203F000, a=dict(
             VMAP=0x03002544, MAP_HEADER=0x02006808, MAP_GROUPS=0x08FA4F94, SAVE_BLOCK1_PTR=0x03005220,
             CAMERA_OFFSET=0x030012D4, OBJECT_EVENTS=0x0200B864, SPRITES=0x0203B0D0, COORD_OFFSET=0x0203AC4A,
             COORD_OFFSET_Y=0x0203AC4C, SPRITE_ORDER=0x0203AC08, GMAIN=0x0300671C, CONTROLS_LOCKED=0x030016E8,
             PAN_OFF=12)),
    # RecordKeepers v1.2.1: a newer expansion (no RHHEXP block), Wishes of Tomorrow's recipe on its own new game; its camera
    # pans 4 bytes before the camera offset (PAN_OFF -4, like Team Rocket Edition 2026); triple-layer metatiles. Far-off
    # people not drawn yet.
    dict(name="RecordKeepers v1.2.1", sha1="8df1c9720842c668448d5ad880e9c48bb29d7200", family="EX", save="recordkeepers",
         boot_file="recordkeepers.txt", script=0x081D7BC5, script_ram=0x0203F000, a=dict(
             VMAP=0x0300241C, MAP_HEADER=0x020017C0, MAP_GROUPS=0x09316A58, SAVE_BLOCK1_PTR=0x030050F8,
             CAMERA_OFFSET=0x030011E4, OBJECT_EVENTS=0x02006820, SPRITES=0x0202D6E0, COORD_OFFSET=0x0202D25A,
             COORD_OFFSET_Y=0x0202D25C, SPRITE_ORDER=0x0202D218, GMAIN=0x030065F4, CONTROLS_LOCKED=0x030015C4,
             PAN_OFF=-4, METATILE_SIZE=24)),
    # Dreamstone Mysteries: expansion 1.11.2 (find_wide_addrs.py on its own new game: its player always runs, so a step is
    # two tiles; turned right first), its camera pans 4 bytes before the camera offset (PAN_OFF -4), gMapGroups through
    # the current map's header, the controls lock the byte its ScriptContext_SetupScript sets (find_wide_objects.py's lock
    # pair agrees). Mapped a second time from the ROM and the fixtures, which agreed address for address and added: the
    # far-off people (find_wide_objects.py: 10 of 13 live objects agree; SaveBlock1 templates 0xE8C, vars 0x15B8,
    # gamedata's hacks/dreamstone.toml) and sTransitionData 0x02000928 (a transition's init clears 0x3C bytes there and
    # puts GetCameraOffsetWithPan's x / y at +0x14 / +0x16, struct TransitionData; NULL on every fixture).
    dict(name="Dreamstone Mysteries", sha1="20e91aecb3243eea7cd610659846f37062f5d709", family="EX", save="dreamstone",
         boot_file="dreamstone.txt", script=0x081EAD35, script_ram=0x0203F000, a=dict(
             VMAP=0x03003D60, MAP_HEADER=0x02001D4C, MAP_GROUPS=0x09186E6C, SAVE_BLOCK1_PTR=0x030069E8,
             CAMERA_OFFSET=0x030011D4, OBJECT_EVENTS=0x0200183C, SPRITES=0x02035CAC, COORD_OFFSET=0x02035826,
             COORD_OFFSET_Y=0x02035828, SPRITE_ORDER=0x020357E4, GMAIN=0x0300373C, CONTROLS_LOCKED=0x030015C0,
             PAN_OFF=-4, OBJ_GFX_INFO=0x085D7D88, OBJ_PALETTES=0x085D20C0, OBJ_FACING=0x085CEC54, ELEVATION_PRIO=0x085CF06C,
             SPRITE_PAL_TAGS=0x03001728, OBJ_GFX_VAR_FROM=0x114, SB1_OFFSETS=0xE8C | 0x15B8 << 16,
             TRANSITION_PTR=0x02000928)),
    # Emerald Ex v1.0.5: expansion 1.8.2, whose RAM is a plain build of that tag's to the byte (find_wide_addrs.py on its own
    # new game agreed with the build's symbols for every one, sSpritePaletteTags and the controls lock from the build too);
    # its ObjectEvent is still Emerald's (spriteId +4, u8 graphics ids: find_wide_objects.py --vanilla, 2 of 2 live objects)
    # and its SaveBlock1 Emerald's where WIDE reads it, so the EM family, with the 1.8.2 graphics ids past 248 from vars.
    dict(name="Emerald Ex v1.0.5", sha1="aa5e1310d0f0cb192549f61b5b5b43afbd99971f", family="EM", save="emerald_ex",
         boot_file="emerald_ex.txt", script=0x081DAEF4, script_ram=0x0203F000, a=dict(
             VMAP=0x03002464, MAP_HEADER=0x0200B044, MAP_GROUPS=0x08DC71E4, SAVE_BLOCK1_PTR=0x030051B8,
             CAMERA_OFFSET=0x030023F4, OBJECT_EVENTS=0x02005644, SPRITES=0x02039CC8, COORD_OFFSET=0x0203B1D4,
             COORD_OFFSET_Y=0x0203B1D6, SPRITE_ORDER=0x0203AE0C, GMAIN=0x030014B4, CONTROLS_LOCKED=0x0300563C,
             OBJ_GFX_INFO=0x0859276C, OBJ_PALETTES=0x085971DC, OBJ_FACING=0x08592718, ELEVATION_PRIO=0x0859A17C,
             SPRITE_PAL_TAGS=0x0300663C, OBJ_GFX_VAR_FROM=0xF9)),
    dict(name="Too Many Types 2 v1.5.2", sha1="3fa8e61ec1727cc51540c54677623f736a446e1b", family="EX", save="tmt2",
         boot=["press B", "wait 30"] * 3, script=0x081DC368, a=dict(
             VMAP=0x030046A8, MAP_HEADER=0x02001BBC, MAP_GROUPS=0x09047730, SAVE_BLOCK1_PTR=0x030057D8,
             CAMERA_OFFSET=0x03000A8C, OBJECT_EVENTS=0x020016AC, SPRITES=0x0203661C, COORD_OFFSET=0x02036196,
             COORD_OFFSET_Y=0x02036198, SPRITE_ORDER=0x02036154, GMAIN=0x03004084, CONTROLS_LOCKED=0x03000E6C,
             OBJ_GFX_INFO=0x0858E658, OBJ_PALETTES=0x08588ACC, OBJ_FACING=0x085855A4, ELEVATION_PRIO=0x085859CC,
             OBJ_GFX_VAR_FROM=0xFFFF, OBJ_GFX_COUNT=0x10D, SB1_OFFSETS=0xEA8 | 0x15D4 << 16)),
    # Recharged Yellow: a gcc pokefirered - FireRed's map, triple-layer metatiles, expansion's objects.
    *[dict(name=f"Recharged Yellow v{v}", sha1=sha, family="FR_EX", save=save, boot=["press B", "wait 30"] * 3,
           script=script, a=dict(VMAP=vmap, MAP_HEADER=hdr, MAP_GROUPS=groups, SAVE_BLOCK1_PTR=sb1,
                                 CAMERA_OFFSET=0x03000928, OBJECT_EVENTS=oe, SPRITES=spr, COORD_OFFSET=coord,
                                 COORD_OFFSET_Y=coord + 2, SPRITE_ORDER=order, GMAIN=0x03003B64, METATILE_SIZE=24,
                                 # Its GetObjectEventGraphicsInfo: ids to 0x158 from the table, 0x15A.. from vars
                                 # (it subtracts 0x15A), 0x200.. Pokémon; SaveBlock1 reordered (flags 0xEFB, vars
                                 # 0x1028: the app's GuideTables; the templates after them). The controls lock is
                                 # the byte its three one-line Lock / Unlock / ArePlayerFieldControlsLocked write and
                                 # read, in every build (a byte found by a RAM diff once stood in: a bit field that
                                 # stayed set after the save prompt and missed the START menu, GitLab #11 / #12).
                                 CONTROLS_LOCKED=0x03000E18, SPRITE_PAL_TAGS=0x03001194, OBJ_GFX_VAR_FROM=0x15A, OBJ_GFX_COUNT=0x159,
                                 SB1_OFFSETS=0x1398 | 0x1028 << 16, SB1_FLAGS_AT=0xEFB, **objs))
      for v, sha, save, script, vmap, hdr, groups, sb1, oe, spr, coord, order, objs in [
          ("1.8.0", "be5033598e91d0e80fa93e551406f02a7876d7c2", "recharged_yellow_v180", 0x081A3540, 0x03004990,
           0x0200B6CC, 0x08A356F0, 0x03005AB4, 0x02005CCC, 0x0203BBF0, 0x0203D0FC, 0x0203CD34,
           dict(OBJ_GFX_INFO=0x08779694, OBJ_PALETTES=0x0878AC50, ELEVATION_PRIO=0x0878DDEC, OBJ_FACING=0x087791BC)),
          ("1.9.0", "ac30d1ed80e75104a3fb92f71e2b9a51c26e80c8", "recharged_yellow_v190", 0x081A4550, 0x03004990,
           0x0200B6D4, 0x08A35758, 0x03005AB4, 0x02005CD4, 0x0203BBF8, 0x0203D104, 0x0203CD3C,
           dict(OBJ_GFX_INFO=0x08776A6C, OBJ_PALETTES=0x08788028, ELEVATION_PRIO=0x0878B1C4, OBJ_FACING=0x08776594)),
          ("1.9.4", "7d9fae6cf31c07bc7fa5cf7afe137ad5385cefb1", "recharged_yellow_v194", 0x081A56DC, 0x03004990,
           0x0200B6D4, 0x08B16238, 0x03005AB4, 0x02005CD4, 0x0203BC04, 0x0203D110, 0x0203CD48,
           dict(OBJ_GFX_INFO=0x088569E8, OBJ_PALETTES=0x08867FA4, ELEVATION_PRIO=0x0886B140, OBJ_FACING=0x08856510)),
          ("1.9.7", "ed60654d7525ba005bfc8f799bf0ecba2ef08a2e", "recharged_yellow", 0x081A5898, 0x030049AC,
           0x0200B6D4, 0x08B3F134, 0x03005AD0, 0x02005CD4, 0x0203BC04, 0x0203D110, 0x0203CD48,
           dict(OBJ_GFX_INFO=0x0887EE9C, OBJ_PALETTES=0x08890458, ELEVATION_PRIO=0x088935F4, OBJ_FACING=0x0887E9C4))]],
    # Monomyth v1.0: its own closed pokeemerald build (game code MONE), its own family (MM: Emerald's map and objects, its
    # struct Main and camera). find_wide_addrs.py's walk (--pos 4: SaveBlock1's pos is 4 bytes in) gave the map, sprites
    # and objects; sFieldCameraOffset 0x0203824C is four s16 (pixel x / y, tile x / y), its pans 0xC on (0 and 32 on the
    # field); sLockFieldControls 0x0203BF67 is what its ArePlayerFieldControlsLocked (0x080907E4) reads, 1 under a scripted
    # lockall and 0 after releaseall. gMain's callback1 0x02020618, inBattle 0x17 before it. gPlayerAvatar isn't after
    # gObjectEvents (BIKE / SURF read N/A).
    dict(name="Monomyth v1.0", sha1="ae1c4be9be8d706bb989602bc05731203d42860d", family="MM", save="monomyth",
         boot_file="monomyth.txt", script=0x08090871,
         a=dict(VMAP=0x0203823C, MAP_HEADER=0x02038210, MAP_GROUPS=0x0886EED8, SAVE_BLOCK1_PTR=0x03001240, SB1_POS=4,
                CAMERA_OFFSET=0x0203824C, PAN_OFF=0xC, OBJECT_EVENTS=0x02038280, SPRITES=0x020214D0, COORD_OFFSET=0x02022DA8,
                COORD_OFFSET_Y=0x02022DAA, SPRITE_ORDER=0x02022A54, GMAIN=0x02020618, CONTROLS_LOCKED=0x0203BF67,
                METATILE_SIZE=24, SPRITE_PAL_TAGS=0x020214AC, OBJ_GFX_INFO=0x0893BF90, OBJ_PALETTES=0x0893C8D0,
                ELEVATION_PRIO=0x089418E8, OBJ_FACING=0x08929DCB, **MM_OBJECTS)),
    # v1.1: v1.0's RAM, its map groups moved (and its ScriptContext_SetupScript).
    dict(name="Monomyth v1.1", sha1="eb660caffbc26e1f09f86714d03af4c3eccd9e4d", family="MM", save="monomyth_v1_1",
         boot_file="monomyth.txt", script=0x08090A61,
         a=dict(VMAP=0x0203823C, MAP_HEADER=0x02038210, MAP_GROUPS=0x0886F3A8, SAVE_BLOCK1_PTR=0x03001240, SB1_POS=4,
                CAMERA_OFFSET=0x0203824C, PAN_OFF=0xC, OBJECT_EVENTS=0x02038280, SPRITES=0x020214D0, COORD_OFFSET=0x02022DA8,
                COORD_OFFSET_Y=0x02022DAA, SPRITE_ORDER=0x02022A54, GMAIN=0x02020618, CONTROLS_LOCKED=0x0203BF67,
                METATILE_SIZE=24, SPRITE_PAL_TAGS=0x020214AC, OBJ_GFX_INFO=0x0893C460, OBJ_PALETTES=0x0893CDA0,
                ELEVATION_PRIO=0x08941DB8, OBJ_FACING=0x0892A29B, **MM_OBJECTS)),
    # v1.2: gMapHeader and everything after it 4 bytes later (VMAP, the camera, gObjectEvents, the field lock), its map
    # groups and ScriptContext_SetupScript moved.
    dict(name="Monomyth v1.2", sha1="742e62ffa5a8d607171fdb8477eb1f417dc36086", family="MM", save="monomyth_v1_2",
         boot_file="monomyth.txt", script=0x08090C81,
         a=dict(VMAP=0x02038240, MAP_HEADER=0x02038214, MAP_GROUPS=0x0886EF64, SAVE_BLOCK1_PTR=0x03001240, SB1_POS=4,
                CAMERA_OFFSET=0x02038250, PAN_OFF=0xC, OBJECT_EVENTS=0x02038284, SPRITES=0x020214D0, COORD_OFFSET=0x02022DA8,
                COORD_OFFSET_Y=0x02022DAA, SPRITE_ORDER=0x02022A54, GMAIN=0x02020618, CONTROLS_LOCKED=0x0203BF6B,
                METATILE_SIZE=24, SPRITE_PAL_TAGS=0x020214AC, OBJ_GFX_INFO=0x0893C01C, OBJ_PALETTES=0x0893C95C,
                ELEVATION_PRIO=0x08941974, OBJ_FACING=0x08929E57, **MM_OBJECTS)),
    # Epsilon Emerald: a gcc pokeemerald (Emerald's maps and 16-byte metatiles, but FireRed's u32 metatile attributes: EX32)
    # with expansion's objects (u16 graphicsId +4, spriteId +0x23). find_wide_addrs.py's dumps on retail Emerald's save (ROUTE 114, a step left first: right is a ledge);
    # the controls lock is the byte its Lock / ArePlayerFieldControlsLocked share (0x088C657C / 0x088C6594). No far-off
    # objects: its graphics records are 0x20 bytes (images +0x18), not the 0x24 pk_wide.c reads.
    dict(name="Epsilon Emerald v1.0.0", sha1="8decf0571ba3f17d31c76168346e240a14e248ce", family="EX32", save="epsilon_emerald",
         boot_file="epsilon_emerald.txt", script=0x088C6621,
         a=dict(VMAP=0x03004580, MAP_HEADER=0x02037F68, MAP_GROUPS=0x08E299DC, SAVE_BLOCK1_PTR=0x0300454C,
                CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x02038020, SPRITES=0x020206B0, COORD_OFFSET=0x02021BBC,
                COORD_OFFSET_Y=0x02021BBE, SPRITE_ORDER=0x020217F4, GMAIN=0x03002BE0, CONTROLS_LOCKED=0x03000F2C)),
    # v1.0.3: v1.0.0's RAM, its ROM moved (gMapGroups +0x808: found through the live gMapHeader's record; its
    # ScriptContext_SetupScript +0x48).
    dict(name="Epsilon Emerald v1.0.3", sha1="fec5d3190cf396fa21d4bed815f088289501a78d", family="EX32", save="epsilon_emerald_v1_0_3",
         boot_file="epsilon_emerald.txt", script=0x088C6669,
         a=dict(VMAP=0x03004580, MAP_HEADER=0x02037F68, MAP_GROUPS=0x08E2A1E4, SAVE_BLOCK1_PTR=0x0300454C,
                CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x02038020, SPRITES=0x020206B0, COORD_OFFSET=0x02021BBC,
                COORD_OFFSET_Y=0x02021BBE, SPRITE_ORDER=0x020217F4, GMAIN=0x03002BE0, CONTROLS_LOCKED=0x03000F2C)),
    # v1.0.4: v1.0.3's RAM (each of these words paired with v1.0.3's by the code before it), its ROM moved (gMapGroups +0x1DE0:
    # found through the live gMapHeader's record; ScriptContext_SetupScript +0x57C).
    dict(name="Epsilon Emerald v1.0.4", sha1="879133929202eb7adf6bd130e0dcf233c89c85f9", family="EX32", save="epsilon_emerald_v1_0_4",
         boot_file="epsilon_emerald.txt", script=0x088C6BE5,
         a=dict(VMAP=0x03004580, MAP_HEADER=0x02037F68, MAP_GROUPS=0x08E2BFC4, SAVE_BLOCK1_PTR=0x0300454C,
                CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x02038020, SPRITES=0x020206B0, COORD_OFFSET=0x02021BBC,
                COORD_OFFSET_Y=0x02021BBE, SPRITE_ORDER=0x020217F4, GMAIN=0x03002BE0, CONTROLS_LOCKED=0x03000F2C)),
    # v1.0.5: v1.0.4's RAM (every RAM pool word's count agrees), its ROM moved (gMapGroups +0x1564, found by its bytes with the
    # pointers masked; ScriptContext_SetupScript +0x48).
    dict(name="Epsilon Emerald v1.0.5", sha1="1ee631faecf8aad1c7c12fe12cdb96d6e308a21b", family="EX32", save="epsilon_emerald_v1_0_5",
         boot_file="epsilon_emerald.txt", script=0x088C6C2D,
         a=dict(VMAP=0x03004580, MAP_HEADER=0x02037F68, MAP_GROUPS=0x08E2D528, SAVE_BLOCK1_PTR=0x0300454C,
                CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x02038020, SPRITES=0x020206B0, COORD_OFFSET=0x02021BBC,
                COORD_OFFSET_Y=0x02021BBE, SPRITE_ORDER=0x020217F4, GMAIN=0x03002BE0, CONTROLS_LOCKED=0x03000F2C)),
    # v1.0.6: v1.0.5's RAM (every RAM pool word's count agrees), its ROM moved (gMapGroups +0xF0, found by its maps' headers;
    # ScriptContext_SetupScript -0xC).
    dict(name="Epsilon Emerald v1.0.6", sha1="5efff35296f6510b56400861514a03d5887e8fa7", family="EX32", save="epsilon_emerald_v1_0_6",
         boot_file="epsilon_emerald.txt", script=0x088C6C21,
         a=dict(VMAP=0x03004580, MAP_HEADER=0x02037F68, MAP_GROUPS=0x08E2D618, SAVE_BLOCK1_PTR=0x0300454C,
                CAMERA_OFFSET=0x03000E20, OBJECT_EVENTS=0x02038020, SPRITES=0x020206B0, COORD_OFFSET=0x02021BBC,
                COORD_OFFSET_Y=0x02021BBE, SPRITE_ORDER=0x020217F4, GMAIN=0x03002BE0, CONTROLS_LOCKED=0x03000F2C)),
    # pokeemerald-expansion builds: scripts/find_wide_addrs.py's dumps (gMapHeader, gSaveBlock1Ptr and gMapGroups from
    # the app's NativeConfig / GuideTables), ScriptContext_SetupScript from their battle fixtures' READMEs.
    dict(name="Lazarus v2.0", sha1="7dcdc7e280bc4631487e13dd37e6e0cea04adea6", family="EX", save="lazarus_srm",
         boot=["press B", "wait 30"] * 3, script=0x0820B2B0, a=dict(
             VMAP=0x03002468, MAP_HEADER=0x0200B06C, MAP_GROUPS=0x08FAF098, SAVE_BLOCK1_PTR=0x03003664,
             CAMERA_OFFSET=0x030023F8, OBJECT_EVENTS=0x0200566C, SPRITES=0x0203B5CC, COORD_OFFSET=0x0203CAD8,
             COORD_OFFSET_Y=0x0203CADA, SPRITE_ORDER=0x0203C710, GMAIN=0x030014B8, METATILE_SIZE=24,
             OBJ_GFX_INFO=0x087AC934, OBJ_PALETTES=0x087B6704, OBJ_FACING=0x087AC8E0, ELEVATION_PRIO=0x087B9C3C,
             SPRITE_PAL_TAGS=0x03004B38, CONTROLS_LOCKED=0x03003B38, OBJ_GFX_VAR_FROM=0x1ED,
             SB1_OFFSETS=0xCE8 | 0x1414 << 16)),
    dict(name="SoulGold v1.1.4", sha1="ea5d369cc8a31cbf1cfacb7c9470ea670f08957b", family="EX", save="soulgold",
         boot=["press B", "wait 30"] * 3, script=0x0823647C, a=dict(
             VMAP=0x03002F58, MAP_HEADER=0x02003828, MAP_GROUPS=0x09587364, SAVE_BLOCK1_PTR=0x030040C4,
             CAMERA_OFFSET=0x03000CB8, OBJECT_EVENTS=0x02003314, SPRITES=0x0203BF38, COORD_OFFSET=0x0203BAB2,
             COORD_OFFSET_Y=0x0203BAB4, SPRITE_ORDER=0x0203BA70, GMAIN=0x030055C0, PAN_OFF=-4, METATILE_SIZE=24,
             METATILE_MASK=0x7FF, PRIMARY_OVERRIDE=1024, OBJ_GFX_INFO=0x084FDF3C, OBJ_PALETTES=0x084F6B48,
             OBJ_FACING=0x084F34C8, ELEVATION_PRIO=0x084F3918, **SG_OBJECTS)),
    # v1.2's two builds: the same RAM, 8 bytes on from v1.1.4's sprite globals; their own ROM data.
    dict(name="SoulGold v1.2", sha1="805d880ee229fb6dc3ce03d7b03baf48f0d759d0", family="EX", save="soulgold_v12",
         boot=["press B", "wait 30"] * 3, script=0x08236D5C, a=dict(
             VMAP=0x03002F58, MAP_HEADER=0x02003828, MAP_GROUPS=0x09592634, SAVE_BLOCK1_PTR=0x030040C4,
             CAMERA_OFFSET=0x03000CB8, OBJECT_EVENTS=0x02003314, SPRITES=0x0203BF40, COORD_OFFSET=0x0203BABA,
             COORD_OFFSET_Y=0x0203BABC, SPRITE_ORDER=0x0203BA78, GMAIN=0x030055C0, PAN_OFF=-4, METATILE_SIZE=24,
             METATILE_MASK=0x7FF, PRIMARY_OVERRIDE=1024, OBJ_GFX_INFO=0x084FF56C, OBJ_PALETTES=0x084F7E0C,
             OBJ_FACING=0x084F476C, ELEVATION_PRIO=0x084F4BDC, **SG_OBJECTS)),
    dict(name="SoulGold v1.2 (second build)", sha1="5d6a036260fdbde96f85b5c1b92d0256d3aebafb", family="EX",
         save="soulgold_v12b", boot=["press B", "wait 30"] * 3, script=0x08236CC4, a=dict(
             VMAP=0x03002F58, MAP_HEADER=0x02003828, MAP_GROUPS=0x09592590, SAVE_BLOCK1_PTR=0x030040C4,
             CAMERA_OFFSET=0x03000CB8, OBJECT_EVENTS=0x02003314, SPRITES=0x0203BF40, COORD_OFFSET=0x0203BABA,
             COORD_OFFSET_Y=0x0203BABC, SPRITE_ORDER=0x0203BA78, GMAIN=0x030055C0, PAN_OFF=-4, METATILE_SIZE=24,
             METATILE_MASK=0x7FF, PRIMARY_OVERRIDE=1024, OBJ_GFX_INFO=0x084FF4D4, OBJ_PALETTES=0x084F7D74,
             OBJ_FACING=0x084F46D4, ELEVATION_PRIO=0x084F4B44, **SG_OBJECTS)),
    # The third v1.2 build (from main): v1.2's RAM again (find_wide_addrs.py), its own ROM data.
    dict(name="SoulGold v1.2 (third build)", sha1="2be7c99aa473308debe1d03ff2015bab7d9addb5", family="EX",
         save="soulgold_v12c", boot=["press B", "wait 30"] * 3, script=0x08236DBC, a=dict(
             VMAP=0x03002F58, MAP_HEADER=0x02003828, MAP_GROUPS=0x095C04C0, SAVE_BLOCK1_PTR=0x030040C4,
             CAMERA_OFFSET=0x03000CB8, OBJECT_EVENTS=0x02003314, SPRITES=0x0203BF40, COORD_OFFSET=0x0203BABA,
             COORD_OFFSET_Y=0x0203BABC, SPRITE_ORDER=0x0203BA78, GMAIN=0x030055C0, PAN_OFF=-4, METATILE_SIZE=24,
             METATILE_MASK=0x7FF, PRIMARY_OVERRIDE=1024, OBJ_GFX_INFO=0x084FF660, OBJ_PALETTES=0x084F7F00,
             OBJ_FACING=0x084F4860, ELEVATION_PRIO=0x084F4CD0, **SG_OBJECTS)),
    # v1.2.1's two builds (2 bytes of item data apart): IWRAM as before, EWRAM moved (gMapHeader / gObjectEvents +8,
    # the sprite globals -0xD8: their dumps against the third v1.2 build's), its own ROM data.
    *[dict(name=f"SoulGold v1.2.1{n}", sha1=sha, family="EX", save=save, boot=["press B", "wait 30"] * 3, script=0x0823BC04,
           a=dict(VMAP=0x03002F58, MAP_HEADER=0x02003830, MAP_GROUPS=0x095CC3A8, SAVE_BLOCK1_PTR=0x030040C4,
                  CAMERA_OFFSET=0x03000CB8, OBJECT_EVENTS=0x0200331C, SPRITES=0x0203BE68, COORD_OFFSET=0x0203B9E2,
                  COORD_OFFSET_Y=0x0203B9E4, SPRITE_ORDER=0x0203B9A0, GMAIN=0x030055C0, PAN_OFF=-4, METATILE_SIZE=24,
                  METATILE_MASK=0x7FF, PRIMARY_OVERRIDE=1024, OBJ_GFX_INFO=0x085070EC, OBJ_PALETTES=0x084FF98C,
                  OBJ_FACING=0x084FC2EC, ELEVATION_PRIO=0x084FC75C, **SG_OBJECTS))
      for n, sha, save in [("", "32988f918ca09923466ae3bc5bbfe5f2a771c728", "soulgold_v121"),
                           (" (second build)", "dacb6e40e7f572ddefd2dfa10e99c0da6835b062", "soulgold_v121b")]],
    # Elite Redux: its own gcc pokeemerald (not expansion) with expansion-like objects (a u16 graphicsId at +4,
    # spriteId +0x23; templates' graphicsId a u16 at +2, byte 1 padding - no clones) and R.O.W.E.'s maps (12-bit metatile
    # ids, 2048 primary metatiles). Its GetObjectEventGraphicsInfo (inlined): ids 271.. from VAR_OBJ_GFX_ID_* (vars at
    # SaveBlock1 + 0x1C78), 270 the table's end; templates at 0x1378, flags 0x600 on. No sSpritePaletteTags list (its
    # NPCs' palette tags are nowhere in RAM). The builds share the IWRAM; 2.65.4.1b's EWRAM sits 8 on from the objects.
    *[dict(name=f"Elite Redux {v}", sha1=sha, family="EX", save=save, boot_file="elite_redux.txt", script=script, a=dict(
          VMAP=0x03002210, MAP_HEADER=hdr, MAP_GROUPS=groups, SAVE_BLOCK1_PTR=0x0300340C, CAMERA_OFFSET=0x030021A0,
          OBJECT_EVENTS=oe, SPRITES=spr, COORD_OFFSET=coord, COORD_OFFSET_Y=coord + 2, SPRITE_ORDER=order,
          GMAIN=0x03003420, CONTROLS_LOCKED=0x03004518, METATILE_MASK=0xFFF, PRIMARY_OVERRIDE=2048,
          OBJ_GFX_VAR_FROM=271, OBJ_GFX_COUNT=270, TEMPLATE_KIND_AT=1, SB1_OFFSETS=0x1378 | 0x1C78 << 16, **objs))
      for v, sha, save, script, hdr, groups, oe, spr, coord, order, objs in [
          ("2.65.3b", "5b38a681b6924ef3e0bb9f6cfbf22426c4c4e523", "elite_redux_v2653", 0x081F6154, 0x020277B8, 0x0917995C,
           0x02021DBC, 0x0203D218, 0x0203E7A4, 0x0203E3DC,
           dict(OBJ_GFX_INFO=0x08A69538, OBJ_PALETTES=0x08A6E13C, OBJ_FACING=0x08A66E14, ELEVATION_PRIO=0x08A70EE8)),
          ("2.65.4.1b", "2f3e17e55c6afe23da97ec0f96a067eeb142ad15", "elite_redux", 0x081F3984, 0x020277C0, 0x091F54A0,
           0x02021DC4, 0x0203D220, 0x0203E7AC, 0x0203E3E4,
           dict(OBJ_GFX_INFO=0x08A76A00, OBJ_PALETTES=0x08A7B604, OBJ_FACING=0x08A742DC, ELEVATION_PRIO=0x08A7E3B0)),
          # 2.65.5.2b: the sprites and the camera's EWRAM 0x18 later, the map's and object events' 0x14, its ROM tables
          # found from 2.65.4.1b's by the code's words pointing at them and their contents.
          ("2.65.5.2b", "2528d43021b28e71a11736cfbf2ae683100ffbc9", "elite_redux_v2655", 0x081F3D30, 0x020277D4, 0x0920BB94,
           0x02021DD8, 0x0203D238, 0x0203E7C4, 0x0203E3FC,
           dict(OBJ_GFX_INFO=0x08A83128, OBJ_PALETTES=0x08A87D2C, OBJ_FACING=0x08A80A04, ELEVATION_PRIO=0x08A8AAD8))]],
]
FAMILY = {"BPR": "FR", "BPG": "FR", "BPE": "EM", "AXV": "RS", "AXP": "RS"}
# Hacks under a game code of their own (only taken by SHA-1, as every hack).
HACK_CODES = {"PUV", "MON"}
SHARED_KOTLIN = os.path.join(ROOT, "shared/src/commonMain/kotlin/com/pokedaisy/app")
SHARED_DATA = os.path.join(SHARED_KOTLIN, "companion/data")


def retail_sha1s():
    """The retail releases the app knows by SHA-1: GameTitleCatalog's RETAIL map (its HACKS come after it) and
    the generated other-language ports (RETAIL_PORT_TITLES). Hacks share the game codes, but WIDE is
    checked on retail only."""
    hand = open(os.path.join(SHARED_KOTLIN, "GameTitleCatalog.kt")).read()
    hand = hand[hand.index("private val RETAIL"):hand.index("private val HACKS")]
    ports = open(os.path.join(SHARED_DATA, "RetailPortsGen.kt")).read()
    ports = ports[ports.index("RETAIL_PORT_TITLES"):]
    look = open(os.path.join(SHARED_DATA, "RetailLookTitles.kt")).read()
    return set(re.findall(r'"([0-9a-f]{40})" to', hand + ports + look))


def roms(dirs):
    for d in dirs:
        for root, _, files in os.walk(d):
            for f in sorted(files):
                if f.lower().endswith(".gba"):
                    yield os.path.join(root, f)


def map_shapes(rom, groups):
    """The width x height of the first maps of the first groups, read through gMapGroups - the same
    in every language and revision, so a mapped MAP_GROUPS that gives the reference's shapes is right
    (it only ever gets one literal-pool vote, and the pixel checks never reach the connected maps)."""
    out = []
    try:
        for g in range(6):
            arr = rom.u32(groups + 4 * g)
            for n in range(8):
                hdr = rom.u32(arr + 4 * n)
                lay = rom.u32(hdr)
                out.append((rom.u32(lay), rom.u32(lay + 4)))
    except (struct.error, IndexError):
        return None
    return out


def ghost_tables(rom, a):
    """The far-off objects' ROM tables as the reference has them: the elevation -> priority bytes, the first
    graphics infos (a 16x32 sheet with images), palettes ({data, tag}); a mapped one with a single vote is
    only trusted once its contents check out. A (simplified) fingerprint, None if it can't be read."""
    try:
        elev = rom.d[a["ELEVATION_PRIO"] - 0x08000000:][:16] if a.get("ELEVATION_PRIO") else None
        infos = []
        for i in range(4) if a.get("OBJ_GFX_INFO") else ():
            info = rom.u32(a["OBJ_GFX_INFO"] + 4 * i)
            infos.append((struct.unpack_from("<hh", rom.d, info - 0x08000000 + 8), rom.u32(info + 0x1C) >> 24))
        pals = [rom.u32(a["OBJ_PALETTES"] + 8 * i) >> 24 for i in range(4)] if a.get("OBJ_PALETTES") else None
        facing = rom.d[a["OBJ_FACING"] - 0x08000000:][:8] if a.get("OBJ_FACING") else None
        return elev, infos, pals, facing
    except (struct.error, IndexError):
        return None


def main():
    dirs = [os.path.expanduser(d) for d in sys.argv[1:]]
    if not dirs:
        sys.exit(__doc__)
    retail = retail_sha1s()
    hacks = {h["sha1"]: h for h in HACKS}
    found, hacked = {}, {}
    for path in roms(dirs):
        with open(path, "rb") as f:
            head = f.read(0xC0)
        code = head[0xAC:0xB0].decode("ascii", "replace")
        if code[:3] not in FAMILY and code[:3] not in HACK_CODES:
            continue
        data = open(path, "rb").read()
        sha1 = hashlib.sha1(data).hexdigest()
        if sha1 in retail:
            found.setdefault(zlib.crc32(data), path)   # the same dump in two dirs once
        elif sha1 in hacks:
            hacked.setdefault(zlib.crc32(data), (path, hacks[sha1]))
    refs = {}
    for fam, r in REFERENCES.items():
        ref = next((p for p in found.values() if open(p, "rb").read(0xC0)[0xAC:0xB0].decode() == r["code"]
                    and open(p, "rb").read(0xC0)[0xBC] == r["rev"]), None)
        if not ref:
            sys.exit(f"the {fam} reference ({r['code']} rev {r['rev']}) isn't in the dirs")
        refs[fam] = Rom(ref)
    out, report = [], []
    jobs = [(crc, path, None) for crc, path in sorted(found.items(), key=lambda kv: kv[1])]
    jobs += [(crc, path, hack) for crc, (path, hack) in sorted(hacked.items(), key=lambda kv: kv[1][0])]
    for crc, path, hack in jobs:
        dst = Rom(path)
        fam = hack["family"] if hack else FAMILY[dst.code[:3]]
        src, ref = refs.get(fam), REFERENCES.get(fam)
        if fam == "RS" and dst.lang == "J":
            fam = "RS_JA"   # mapped from English Ruby, but its own engine variant (pk_wide.c's FAMILIES)
        addrs, votes, missing = {}, {}, []
        for slot in SLOTS:
            if hack and slot in hack["a"]:
                val, n = hack["a"][slot], "hack"
            elif slot in CONSTANTS:
                val, n = CONSTANTS[slot], "-"
            elif hack and not hack.get("mapped"):
                val, n = None, 0
            elif slot not in ref["a"]:
                val, n = 0, "-"   # an optional one the reference hasn't got
            elif dst.d == src.d:
                val, n = ref["a"][slot], "ref"
            else:
                val, n = map_literal(src, dst, ref["a"][slot])
            if val is None and slot in OPTIONAL:
                val, n = 0, 0
            if val is None:
                missing.append(slot)
            addrs[slot], votes[slot] = val, n
        if not hack and addrs["MAP_GROUPS"] is not None and map_shapes(dst, addrs["MAP_GROUPS"]) != map_shapes(src, ref["a"]["MAP_GROUPS"]):
            missing.append("MAP_GROUPS (its maps don't match the reference's)")
        if not hack and ghost_tables(dst, addrs) != ghost_tables(src, ref["a"]):
            # Not the reference's tables: no far-off objects for it (WIDE itself doesn't need them).
            print(f"{os.path.basename(path)}: far-off objects' tables don't match the reference's, left off")
            for k in ("OBJ_GFX_INFO", "OBJ_PALETTES", "OBJ_FACING", "ELEVATION_PRIO"):
                addrs[k], votes[k] = 0, 0
        if hack and "script" in hack:
            script = hack["script"]
        else:
            script = ref["script"] if dst.d == src.d else map_code(src, dst, ref["script"] | 1)
        entry = dict(file=os.path.basename(path), path=path, crc=f"{crc:08x}", code=dst.code, rev=dst.rev, family=fam,
                     addrs={k: (f"{v:#010x}" if v is not None else None) for k, v in addrs.items()}, votes=votes,
                     script=f"{script:#010x}" if script else None, missing=missing, save=hack["save"] if hack else None,
                     boot=hack.get("boot", []) if hack else [], boot_file=hack.get("boot_file") if hack else None,
                     script_ram=hack.get("script_ram") if hack else None,
                     name=hack["name"] if hack else None)
        report.append(entry)
        if hack and hack.get("pending"):
            print(f"pending {entry['name']}: {hack['pending']}")
            entry["pending"] = hack["pending"]
        if missing:
            print(f"left out {entry['file']}: no {', '.join(missing)}")
            continue
        out.append(entry)
        print(f"{dst.code} rev {dst.rev} {crc:08x} {entry['file']}: " +
              " ".join(f"{k}={votes[k]}" for k in SLOTS))
    os.makedirs(os.path.dirname(OUT_JSON), exist_ok=True)
    json.dump(report, open(OUT_JSON, "w"), indent=1)
    lines = [
        "// Generated by scripts/gen_wide_tables.py from the user's own ROMs - don't edit by hand.",
        "// WIDE's addresses per release (retail and the hacks it knows), by ROM CRC32 (pk_wide.c looks them up).",
        "#pragma once",
        "",
        "static const struct PkWideRom {",
        "    uint32_t crc;",
        "    int family;   // PK_WIDE_FAMILY_*",
        "    int32_t a[PK_WIDE_ADDRS];",
        "} PK_WIDE_ROMS[] = {",
    ]
    def row(e):
        vals = ", ".join(e["addrs"][s] for s in SLOTS)
        return f"    {{ 0x{e['crc']}, PK_WIDE_FAMILY_{e['family']}, {{ {vals} }} }},   // {e['name'] or f"{e['code']} rev {e['rev']}"}: {e['file']}"
    lines += [row(e) for e in out if not e.get("pending")]
    lines += ["};", ""]
    # Pending hacks: checked by verify_wide.py (its build defines PK_WIDE_PENDING, which lets WIDE draw them); the app
    # reads their field with them (SCENE SPEEDS' TEXT, AUTO-RUN, RUN INDOORS, WILD ENCOUNTERS: pk_field_configure).
    lines += [
        "// Hacks WIDE doesn't draw yet (`pending` in gen_wide_tables.py): only the field reads use them, unless",
        "// PK_WIDE_PENDING (verify_wide.py's build) lets WIDE draw them too.",
        "static const struct PkWideRom PK_FIELD_ONLY_ROMS[] = {",
    ]
    lines += [row(e) for e in out if e.get("pending")] or ["    { 0, 0, { 0 } },"]
    lines += ["};", ""]
    open(OUT_H, "w").write("\n".join(lines))
    pending = sum(1 for e in out if e.get("pending"))
    print(f"{len(out) - pending} ROMs -> {os.path.relpath(OUT_H, ROOT)} (+{pending} pending, for the checks); "
          f"{len(report) - len(out)} left out")


if __name__ == "__main__":
    main()
