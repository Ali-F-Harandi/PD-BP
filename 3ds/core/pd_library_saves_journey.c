// JOURNEY on the open save: pd_library_saves_journey.h.
#include "pd_library_saves_journey.h"

#include <stdio.h>

#include "pd_library_saves_ds.h"
#include "pd_save.h"
#include "pd_snapshot.h"

bool lib_journey_read(struct pd_save* gba, struct pd_journey* out) {
    if (!gba) return lib_dsed_journey(out);
    pd_journey_gba(out, gba);
    return true;
}

static const char* done(struct pd_save* gba, struct pd_journey* j, const char* why) {
    if (why) return why;
    if (!gba) lib_dsed_touched();
    lib_journey_read(gba, j);
    return NULL;
}
const char* lib_journey_bring_back(struct pd_save* gba, struct pd_journey* j, int once) { return done(gba, j, pd_journey_bring_back(j, once)); }
const char* lib_journey_put_back(struct pd_save* gba, struct pd_journey* j, int item) { return done(gba, j, pd_journey_put_back(j, item)); }

const char* lib_journey_species(const struct pd_save* gba, const struct pd_game* names, int species, char* buf, size_t len) {
    if (gba) return pd_species_name(names, species, buf, len);
    snprintf(buf, len, "%s", lib_dsed_species_text(species));
    return buf;
}

const char* lib_journey_once(const struct pd_save* gba, const struct pd_game* names, const struct pd_journey* j, int once, char* buf, size_t len) {
    const struct pd_journey_once* o = &j->t->once[once];
    lib_journey_species(gba, names, j->nationalIds ? o->national : o->gen3, buf, len);
    if (j->nationalIds || !o->other) return buf;
    char first[32], second[32];
    snprintf(first, sizeof first, "%s", buf);
    snprintf(buf, len, "%s / %s", first, lib_journey_species(gba, names, o->other, second, sizeof second));
    return buf;
}

const char* lib_journey_item(const struct pd_save* gba, const struct pd_game* names, int item, char* buf, size_t len) {
    if (!gba) return lib_dsed_item_name(item, buf, len);
    const char* n = pd_item_name(names, item);
    snprintf(buf, len, "%s", n && *n ? n : "?");
    return buf;
}
