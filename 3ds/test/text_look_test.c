// TEXT LOOK (pd_text_look.c) on the retail carts, the app's PlayerLookTest.textLooks: each game's box, palette, font and
// widths found (the font four times in FireRed), kept, and built into the other game: the box, its palette and every
// copy of the font go in, each block's CRC the file's, Emerald's frame code in the ROM's last 2 KB. [OUT] (optional)
// gets each patch as mgba_dump's romblocks text, to set beside the app's build/player-look files.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "../core/pd_game.h"
#include "../core/pd_text_look.h"

static int bad, checked;

static uint8_t* read_rom(const char* dir, const char* name, size_t* n) {
    char p[2048];
    snprintf(p, sizeof p, "%s/%s", dir, name);
    FILE* f = fopen(p, "rb");
    if (!f) {
        printf("skip %s (no ROM)\n", name);
        return NULL;
    }
    uint8_t* rom = malloc(32 << 20);
    *n = rom ? fread(rom, 1, 32 << 20, f) : 0;
    fclose(f);
    return rom;
}

int main(int argc, char** argv) {
    const char* dir = argc > 1 ? argv[1] : ".";
    const char* outDir = argc > 2 ? argv[2] : NULL;
    char look[] = "/tmp/pd_text_look_XXXXXX";
    if (!mkdtemp(look)) return 2;
    static const struct { const char* file; const char* key; int style; } CARTS[] = {
        { "Pokemon - FireRed Version (USA, Europe) (Rev 1).gba", "firered", PD_TEXT_FIRERED },
        { "Pokemon - LeafGreen Version (USA, Europe) (Rev 1).gba", "leafgreen", PD_TEXT_FIRERED },
        { "Pokemon - Emerald Version (USA, Europe).gba", "emerald", PD_TEXT_EMERALD },
    };
    enum { N = sizeof CARTS / sizeof *CARTS };
    uint8_t* roms[N] = { NULL };
    size_t sizes[N] = { 0 };
    for (int c = 0; c < N; c++) {
        roms[c] = read_rom(dir, CARTS[c].file, &sizes[c]);
        if (!roms[c]) continue;
        for (int part = 0; part < PD_TEXT_PARTS; part++) {
            long at[8];
            const int n = pd_romart_find_every(roms[c], sizes[c], &pd_text_look_sigs[CARTS[c].style - 1][part], at, 8);
            const int want = !strcmp(CARTS[c].key, "firered") && part == 2 ? 4 : -1;
            if (n < 1 || (want > 0 && n != want)) {
                printf("FAIL %s: part %d found %d times\n", CARTS[c].key, part, n);
                bad++;
            }
        }
        pd_text_look_keep(roms[c], sizes[c], look);
    }
    for (int s = 1; s <= PD_TEXT_STYLES; s++)
        if (!pd_text_look_kept(look, s)) {
            int have = 0;
            for (int c = 0; c < N; c++) have |= roms[c] && CARTS[c].style == s;
            if (have) {
                printf("FAIL style %d not kept\n", s);
                bad++;
            }
        }
    for (int c = 0; c < N; c++) {
        if (!roms[c]) continue;
        const int host = CARTS[c].style, other = host == PD_TEXT_FIRERED ? PD_TEXT_EMERALD : PD_TEXT_FIRERED;
        if (!pd_text_look_kept(look, other)) continue;
        struct pd_game g;
        memset(&g, 0, sizeof g);
        pd_game_detect(&g, roms[c], sizes[c]);
        g.rom = roms[c];
        g.romSize = sizes[c];
        g.loadId = 400 + (unsigned) c;
        if (pd_text_look_host(&g) != host) {
            printf("FAIL %s: host style %d\n", CARTS[c].key, pd_text_look_host(&g));
            bad++;
        }
        struct pd_ride_block b[64];
        const int n = pd_text_look_build(&g, host, other, look, b, 64);
        checked++;
        const int fonts = host == PD_TEXT_FIRERED ? 4 : 1;
        long written = 0;
        bool tail = false;
        for (int i = 0; i < n; i++) {
            written += b[i].len;
            tail |= b[i].off >= sizes[c] - 0x800;
            if (pd_crc32(roms[c] + b[i].off, (size_t) b[i].len) != b[i].crc) {
                printf("FAIL %s: block at %X isn't the file's CRC\n", CARTS[c].key, b[i].off);
                bad++;
            }
        }
        if (written < fonts * (32768 + 512) + 32) {
            printf("FAIL %s: %d blocks, %ld bytes\n", CARTS[c].key, n, written);
            bad++;
        }
        if (host == PD_TEXT_EMERALD && !tail) {
            printf("FAIL %s: no frame code\n", CARTS[c].key);
            bad++;
        }
        if (outDir) {
            char p[2048];
            snprintf(p, sizeof p, "%s/%s-text-%s.txt", outDir, CARTS[c].key, other == PD_TEXT_FIRERED ? "firered" : "emerald");
            FILE* f = fopen(p, "w");
            for (int i = 0; f && i < n; i++) {
                fprintf(f, "block %08X %08X ", 0x08000000u + b[i].off, b[i].crc);
                for (int k = 0; k < b[i].len; k++) fprintf(f, "%02X", b[i].data[k]);
                fputc('\n', f);
            }
            if (f) fclose(f);
        }
        for (int i = 0; i < n; i++) free(b[i].data);
    }
    for (int c = 0; c < N; c++) free(roms[c]);
    char rm[256];
    snprintf(rm, sizeof rm, "rm -rf '%s'", look);
    if (system(rm)) { /* a temp folder left behind */ }
    if (bad) {
        printf("%d failures\n", bad);
        return 1;
    }
    printf("PASS TEXT LOOK: %d game(s) dressed (the box, its palette, the fonts, Emerald's frame code)\n", checked);
    return 0;
}
