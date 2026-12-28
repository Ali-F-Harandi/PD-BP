// The DS carts' egg and tutor moves (pd_ds_moves.c through pd_ds_cart_egg_moves / pd_ds_cart_learnable) against the app's own
// answers for the same carts (DsMovesTest with DS_MOVES_OUT=<folder>: a cart's path, its family, then "species eggs moves" a
// line, "-" for none). A cart these tools don't open is left out and named. A hack's save isn't opened by the save editor here, which
// goes by the original games' TMs: of those only the egg moves are compared, where they're read. The carts are only ever read.
//
//   pd_ds_moves_test <file> ...
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_ds_cart.h"

static size_t read_file(void* ctx, uint32_t off, void* buf, size_t len) {
    return fseek(ctx, (long) off, SEEK_SET) ? 0 : fread(buf, 1, len, ctx);
}

static int by_value(const void* a, const void* b) { return *(const uint16_t*) a - *(const uint16_t*) b; }

static void text(uint16_t* l, int n, char* out, size_t size) {
    size_t o = 0;
    if (n <= 0) snprintf(out, size, n ? "?" : "-");
    qsort(l, n > 0 ? (size_t) n : 0, sizeof *l, by_value);
    for (int i = 0; i < n && o < size; i++) o += (size_t) snprintf(out + o, size - o, "%s%d", i ? "," : "", l[i]);
}

int main(int argc, char** argv) {
    int carts = 0, rows = 0, fails = 0, skipped = 0;
    for (int i = 1; i < argc; i++) {
        static char line[16384], eggs[8192], moves[8192], own[8192];
        FILE* want = fopen(argv[i], "r");
        if (!want || !fgets(line, sizeof line, want)) return printf("can't read %s\n", argv[i]), 1;
        line[strcspn(line, "\n")] = 0;
        char family[64] = "";
        if (fscanf(want, "%63s", family) != 1) return printf("no family in %s\n", argv[i]), 1;
        const bool hack = strcmp(family, "retail") != 0;
        FILE* rom = fopen(line, "rb");
        char code[5] = "";
        if (!rom || read_file(rom, 0x0C, code, 4) != 4) return printf("can't read %s\n", line), 1;
        struct pd_ds_cart* c = pd_ds_cart_open(read_file, rom, code);
        if (!c) {
            printf("not opened (%s): %s\n", code, strrchr(line, '/') + 1);
            skipped++;
        }
        int species, badEggs = 0, badMoves = 0;
        while (c && fscanf(want, "%d %8191s %8191s", &species, eggs, moves) == 3) {
            static uint16_t l[1024];
            rows++;
            text(l, pd_ds_cart_egg_moves(c, species, l, 1024), own, sizeof own);
            if (strcmp(own, eggs) && !(hack && *own == '?') && ++badEggs <= 1) printf("FAIL %s, eggs of %d:\n  %s\n  %s\n", strrchr(line, '/') + 1, species, eggs, own);
            text(l, pd_ds_cart_learnable(c, species, 50, l, 1024), own, sizeof own);
            if (!hack && strcmp(own, moves) && ++badMoves <= 1) printf("FAIL %s, moves of %d:\n  %.300s\n  %.300s\n", strrchr(line, '/') + 1, species, moves, own);
        }
        carts += c != NULL;
        fails += badEggs + badMoves;
        if (badEggs || badMoves) printf("%s: %d egg lists and %d move lists differ\n", strrchr(line, '/') + 1, badEggs, badMoves);
        pd_ds_cart_close(c);
        fclose(rom);
        fclose(want);
    }
    printf("%d carts, %d species, %d failures, %d carts not opened\n", carts, rows, fails, skipped);
    return fails != 0;
}
