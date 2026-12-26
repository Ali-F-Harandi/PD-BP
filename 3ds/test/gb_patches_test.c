// GAMEPLAY's Game Boy patches (pd_gb_patches.c) over the carts in the ROM folder's gbc/: the places the app's
// GbGamePatchesTest, GbRunningShoesTest and HmFreeGbTest pin, and every listed cart's NO HMS NEEDED. Carts that aren't on
// this machine are skipped. make -C 3ds test-gb-patches [ROMS=<folder holding gbc/>]
#include "../core/pd_gb_patches.h"
#include "../core/pd_sha1.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static const char* dir;
static int fails, carts;

static uint8_t* load(const char* name, size_t* size) {
    char path[1024];
    snprintf(path, sizeof path, "%s/gbc/%s", dir, name);
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fseek(f, 0, SEEK_SET);
    uint8_t* b = malloc((size_t) n);
    if (!b || fread(b, 1, (size_t) n, f) != (size_t) n) {
        fclose(f);
        free(b);
        return NULL;
    }
    fclose(f);
    *size = (size_t) n;
    return b;
}

static bool find(const char* name, struct pd_gb_patches* p) {
    size_t n = 0;
    uint8_t* rom = load(name, &n);
    if (!rom) {
        printf("  skip %s\n", name);
        return false;
    }
    struct pd_sha1 s;
    char hex[41];
    pd_sha1_init(&s);
    pd_sha1_update(&s, rom, n);
    pd_sha1_hex(&s, hex);
    bool ok = pd_gb_patches_find(rom, n, hex, p);
    free(rom);
    carts++;
    if (!ok) printf("FAIL %s: not read as a Game Boy cart\n", name), fails++;
    return ok;
}

#define CHECK(name, cond)                                                       \
    do {                                                                        \
        if (!(cond)) printf("FAIL %s: %s\n", name, #cond), fails++;           \
    } while (0)

static uint32_t first(const struct pd_gb_patch* p) { return p->count ? p->w[0].off : 0; }

// The trampoline's first piece and the hook (the first write whose bytes were the game's `ld a, [nn]`).
static void run_at(const struct pd_gb_patches* p, uint32_t* tramp, uint32_t* hook) {
    *tramp = *hook = 0;
    for (int i = 0; i < p->run.count; i++)
        if (p->run.w[i].expect[0] == 0xFA && !*hook) *hook = p->run.w[i].off;
    if (p->run.count) *tramp = p->run.w[0].off;
}

int main(int argc, char** argv) {
    dir = argc > 1 ? argv[1] : NULL;
    if (!dir) {
        fprintf(stderr, "usage: gb_patches_test <folder holding gbc/>\n");
        return 2;
    }
    struct pd_gb_patches p;
    uint32_t tramp, hook;

    const char* yellow = "Pokemon - Yellow Version - Special Pikachu Edition (USA, Europe) (CGB+SGB Enhanced).gb";
    if (find(yellow, &p)) {
        CHECK("yellow text", first(&p.text) == 0x38C8 && p.text.w[0].value[0] == 0xC9);
        CHECK("yellow tms", p.tms.count == 1 && p.tms.w[0].off == 0xE47F && p.tms.w[0].value[0] == 0xC9);
        CHECK("yellow beep", first(&p.beep) == 0x3CEAE);
        CHECK("yellow poison", first(&p.poison) == 0xC407);
        CHECK("yellow exp", p.expFlags == 0x1D057 && first(&p.exp) == 0x5547B + 17);
        run_at(&p, &tramp, &hook);
        CHECK("yellow run", tramp == 0x3FF0 && hook == 0x049D);
        CHECK("yellow catch", first(&p.catchAll) == 0xD44D);
        CHECK("yellow fish", p.fish.count == 2 && p.fish.w[0].off == 0xE111 && p.fish.w[1].off == 0xE14E &&
                             !memcmp(p.fish.w[1].value, "\x3e\x01\x00", 3));
        CHECK("yellow hm", p.hm.count > 0);
    }
    const char* red = "Pokemon - Red Version (USA, Europe) (SGB Enhanced).gb";
    if (find(red, &p)) {
        run_at(&p, &tramp, &hook);
        CHECK("red run", tramp == 0x3FEB && hook == 0x05CC);
        static const uint8_t want[21] = { 0xFA, 0x00, 0xD7, 0x3D, 0x28, 9, 0x3C, 0x20, 9, 0xF0, 0xB4, 0xE6, 0x02, 0x28, 3,
                                          0xC3, 0xD2, 0x05, 0xC3, 0xDC, 0x05 };
        uint8_t got[21];
        int n = 0;
        for (int i = 0; i < p.run.count; i++)
            if (p.run.w[i].off >= 0x3FEB)
                for (int k = 0; k < p.run.w[i].len && n < 21; k++) got[n++] = p.run.w[i].value[k];
        CHECK("red trampoline", n == 21 && !memcmp(got, want, 21));
        CHECK("red catch", first(&p.catchAll) == 0xD704 && p.catchAll.w[0].expect[0] == 0xCA);
        CHECK("red fish", p.fish.count == 2 && p.fish.w[0].off == 0xE264 && p.fish.w[1].off == 0xE908 && p.fish.w[1].len == 1);
        CHECK("red hm", p.hm.count > 0);
    }
    if (find("Pokemon - Blue Version (USA, Europe) (SGB Enhanced).gb", &p)) {
        run_at(&p, &tramp, &hook);
        CHECK("blue run", tramp == 0x3FEB && hook == 0x05CC);
        CHECK("blue catch", first(&p.catchAll) == 0xD704);
    }
    if (find("Pokemon - Crystal Version (USA, Europe) (Rev 1).gbc", &p)) {
        CHECK("crystal text", first(&p.text) == 0x313D);
        CHECK("crystal tms", p.tms.count == 1 && p.tms.w[0].off == 0x2C8B1 && p.tms.w[0].len == 3);
        CHECK("crystal beep", first(&p.beep) == 0x3DFBC);
        CHECK("crystal exp", p.expFlags == 0xC664 && first(&p.exp) == 0x3F0D4 + 16);
        run_at(&p, &tramp, &hook);
        CHECK("crystal run", tramp == 0x83FEE && hook == 0x803CA);
        CHECK("crystal fish", p.fish.count == 1 && p.fish.w[0].off == 0x9241E);
        CHECK("crystal hm", p.hm.count > 0);
    }
    const char* crystals[] = { "Pokemon - Crystal Version (USA).gbc", "Pokemon - Crystal Version (Australia).gbc" };
    for (int i = 0; i < 2; i++)
        if (find(crystals[i], &p)) {
            run_at(&p, &tramp, &hook);
            CHECK(crystals[i], tramp == 0x83FEE && hook == 0x803CA && p.hm.count > 0);
        }
    const char* gs[] = { "Pokemon - Gold Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc",
                         "Pokemon - Silver Version (USA, Europe) (SGB Enhanced) (GB Compatible).gbc" };
    for (int i = 0; i < 2; i++)
        if (find(gs[i], &p)) {
            if (!i) CHECK("gold text", first(&p.text) == 0x31E2 && first(&p.beep) == 0x3DE1D);
            run_at(&p, &tramp, &hook);
            CHECK(gs[i], tramp == 0x13FEE && hook == 0x103CA);
            CHECK(gs[i], first(&p.catchAll) == (i ? 0xE96A : 0xE96C));
            CHECK(gs[i], p.fish.count == 1 && p.fish.w[0].off == 0x92996 && p.hm.count > 0);
        }
    // No room or other code: no RUNNING SHOES. The other languages' Yellow: NO HMS NEEDED from their code.
    const char* noRun[] = { "Pokemon - Edicion Amarilla - Edicion Especial Pikachu (Spain) (GBC,SGB Enhanced).gb",
                            "Pokemon - Gelbe Edition - Special Pikachu Edition (Germany) (GBC,SGB Enhanced).gb",
                            "Pokemon - Version Jaune - Edition Speciale Pikachu (France) (GBC,SGB Enhanced).gb",
                            "Pokemon - Versione Gialla - Speciale Edizione Pikachu (Italy) (GBC,SGB Enhanced).gb" };
    for (int i = 0; i < 4; i++)
        if (find(noRun[i], &p)) {
            if (i < 3) CHECK(noRun[i], p.run.count == 0);
            CHECK(noRun[i], p.hm.count > 0);
        }
    const char* hacks[] = { "Pokemon Brown (v6.1.2).gb", "Pokemon Crystal Clear (v2.6.0).gbc", "Pokemon Polished Crystal (v3.2.3).gbc" };
    for (int i = 0; i < 3; i++)
        if (find(hacks[i], &p)) CHECK(hacks[i], p.run.count == 0 && p.hm.count == 0);
    printf("%d carts read, %d failures\n", carts, fails);
    return fails ? 1 : 0;
}
