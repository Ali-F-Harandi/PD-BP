// The save a game says it loaded, brought in step with the cartridge after a state load. A state load keeps the
// cartridge's save as it is now, but the game's RAM goes back to naming the save of the state's day. SoulGold looks that
// one up before every save, and with it gone from the chip refuses to save at all ("Please exchange the backup memory").
#pragma once
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

struct pd_config;

// [was]: the save memory the state itself holds, [now]: the one kept, both [len] bytes. Writes only the configs'
// saveCounter / loadedSave in [iwram] (the console's 32 KB). False = nothing written: the game has no such addresses,
// the state is of the save on the chip already, it was made in the middle of an in-game save, or [now] holds no save it knows.
bool pd_save_note_refresh(const struct pd_config* cfg, uint8_t* iwram, const uint8_t* was, const uint8_t* now, size_t len);
