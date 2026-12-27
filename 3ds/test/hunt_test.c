// RESETS hunts in pd_hunt.c, by the app's HuntLogTest: the gift is the try, never the party the save loads.
// make -C 3ds test-hunt
#include "../core/pd_hunt.h"
#include <stdio.h>

static int failed;
#define CHECK(ok, ...) do { if (!(ok)) { failed++; printf("FAILED line %d: ", __LINE__); printf(__VA_ARGS__); printf("\n"); } } while (0)

static struct pd_hunt_step party(struct pd_hunt_counter* c, const struct pd_hunt_mon* mons, int n) {
    return pd_hunt_counter_sample(c, PD_HUNT_RESETS, false, false, NULL, 0, mons, n);
}

static void gift(int saved) { // a shiny already in the party, and none read on the title screen
    struct pd_hunt_counter c = {0};
    struct pd_hunt_mon mons[3] = { { .species = 25, .key = 1, .shiny = true }, { .species = 16, .key = 2 } };
    pd_hunt_counter_restart(&c);
    party(&c, mons, saved);
    for (int i = 0; i < 3; i++) {
        pd_hunt_counter_reset(&c);
        party(&c, NULL, 0);
        const struct pd_hunt_step load = party(&c, mons, saved);
        CHECK(!load.add && !load.repeat && !load.shiny.species, "a party of %d taken as the try", saved);
        mons[saved] = (struct pd_hunt_mon) { .species = 133, .key = 900u + (uint32_t) i, .shiny = i == 2 };
        const struct pd_hunt_step got = party(&c, mons, saved + 1);
        CHECK(got.add == 1, "party of %d, try %d: %d", saved, i, got.add);
        CHECK(got.shiny.species == (i == 2 ? 133 : 0), "party of %d, try %d: shiny %d", saved, i, got.shiny.species);
    }
}

static void starter(void) {
    struct pd_hunt_counter c = {0};
    struct pd_hunt_mon mon = { .species = 258, .key = 700 };
    pd_hunt_counter_restart(&c);
    party(&c, &mon, 1);
    for (int i = 0; i < 4; i++) {
        mon.key = 800u + (uint32_t) (i > 2 ? 2 : i); // the last one: the same as the try before
        pd_hunt_counter_reset(&c);
        party(&c, NULL, 0);
        const struct pd_hunt_step got = party(&c, &mon, 1);
        CHECK(got.add == (i < 3) && got.repeat == (i == 3), "starter %d: %d", i, got.add);
    }
}

int main(void) {
    gift(1);
    gift(2);
    starter();
    printf(failed ? "hunt: %d failed\n" : "hunt: ok\n", failed);
    return failed != 0;
}
