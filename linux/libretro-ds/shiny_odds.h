#pragma once
// SHINY ODDS on the DS (ShinyOdds.DsRoller in the app, keep in sync): a wild foe made shiny in the frames between the
// battle's setup being handed to it and the battle copying the parties - the battle's data / work still NULL - so the
// battle copies the shiny record. Gen 4 reaches it through sFieldSystem -> the process manager -> the child application
// whose template is gBattleApplicationTemplate -> its BattleSetup; Gen 5 through the GameSystem -> its proc system -> the
// running proc of the battle's overlay -> BATTLE_SETUP_PARAM.
#include <cstddef>
#include <cstdint>
#include <random>

struct DsShinyTarget {
  bool gen5;
  uint32_t systemPtr;          // sFieldSystem (Gen 4) / the GameSystem pointer (Gen 5)
  uint32_t battleTemplate;     // Gen 4: gBattleApplicationTemplate
  uint32_t offProcessManager;  // Gen 4: FieldSystem.processManager
  uint32_t battleOverlay;      // Gen 5: the battle's overlay id
};

// One frame's look at [ram] (the DS main RAM, 0x02000000 on): each new wild foe in its window is made shiny with the
// chance that brings every foe to 1 in [odds] (the game's own is 8 in 65536), keeping its nature, gender, ability, UNOWN's
// letter and WURMPLE's branch (Gen 5: bits 16 and 31 too). [seen] (two slots, start at ~0) remembers the foes looked at.
// Returns how many it made shiny.
int ds_shiny_roll(uint8_t* ram, size_t size, const DsShinyTarget& target, int odds, uint64_t seen[2], std::mt19937& random);

// A Gen 4 / 5 record's (encrypted, whole) shiny value: below 8 is shiny. -1 while it can't be read (decrypted in place,
// a bad checksum).
int ds_shiny_value(const uint8_t* record);
