// The PS Vita's FREE FLIGHT for the retail games whose shared config has no flight words yet (vita/host/pd_flight_ports.h).
#include "pd_flight_ports.h"

#include <stddef.h>
#include <string.h>

#include "pd_flight_ports_gen.h"

// pd_config's flight fields, flightObjectEvents through flightClassicFly, in one run (3ds/core/pd_game.h).
#define FLIGHT_FIRST offsetof(struct pd_config, flightObjectEvents)
#define FLIGHT_END (offsetof(struct pd_config, flightClassicFly) + sizeof(((struct pd_config*) 0)->flightClassicFly))

const struct pd_config* pd_flight_port_config(const struct pd_game* game, const struct pd_config* cfg) {
    static struct pd_config laid;
    if (!game || !cfg || cfg->flightObjectEvents || !game->retail) return cfg;
    for (size_t i = 0; i < sizeof PD_VITA_FLIGHT_PORTS / sizeof PD_VITA_FLIGHT_PORTS[0]; i++) {
        const struct pd_vita_flight_port* p = &PD_VITA_FLIGHT_PORTS[i];
        if (strncmp(game->code, p->code, 4) || game->revision != p->revision) continue;
        laid = *cfg;
        memcpy((char*) &laid + FLIGHT_FIRST, (const char*) p->flight + FLIGHT_FIRST, FLIGHT_END - FLIGHT_FIRST);
        return &laid;
    }
    return cfg;
}
