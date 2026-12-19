// FREE FLIGHT for the retail games the app flies but whose shared config (3ds/core/pd_configs_gen.h) has no flight
// words yet: English FireRed rev 0 - the most common FireRed - and Ruby / Sapphire rev 0. Their words come from
// gamedata's own records (vita/tools/gen_flight_ports.py -> pd_flight_ports_gen.h); the Vita lays them over the game's
// config here, on its own side, so 3ds/ and gamedata/ stay as they are. Once gamedata gives those configs their flight,
// this finds nothing to add (the config's own words win) and can be removed.
#ifndef PD_FLIGHT_PORTS_H
#define PD_FLIGHT_PORTS_H

#include "../../3ds/core/pd_game.h"

// [cfg] with the flight words filled in when [game] is one of those retail games and [cfg] has none; else [cfg] itself.
// The result lives until the next call (one game runs at a time). flight_supported still checks the game's code.
const struct pd_config* pd_flight_port_config(const struct pd_game* game, const struct pd_config* cfg);

#endif
