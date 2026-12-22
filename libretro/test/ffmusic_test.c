/* FF MUSIC STEADY's recorder on a real ROM, headless: ffmusic_test ROM DIR SONG_ID... records each song (its id in the
 * ROM's song table) into DIR and prints how it went. A Game Boy game: FFM_GB=<the file's SHA-1>, each SONG_ID being
 * bank << 8 | id (Crystal's engine: the id alone). */
#include <stdio.h>
#include <stdlib.h>
#include <time.h>
#include <unistd.h>

#include <mgba/core/log.h>

#include "pd_ffmusic.h"

static void quiet(struct mLogger* l, int category, enum mLogLevel level, const char* format, va_list args) {
    (void) l, (void) category, (void) level, (void) format, (void) args;
}
static struct mLogger quietLogger = { .log = quiet };

int main(int argc, char** argv) {
    if (argc < 4) {
        fprintf(stderr, "usage: ffmusic_test ROM DIR SONG_ID...\n");
        return 2;
    }
    mLogSetDefaultLogger(&quietLogger);
    FILE* f = fopen(argv[1], "rb");
    if (!f) return 1;
    fseek(f, 0, SEEK_END);
    long size = ftell(f);
    fseek(f, 0, SEEK_SET);
    unsigned char* rom = malloc((size_t) size);
    if (!rom || fread(rom, 1, (size_t) size, f) != (size_t) size) return 1;
    fclose(f);
    const char* sha = getenv("FFM_GB");
    const struct pd_ffm_gb* gb = sha ? pd_ffm_gb_tables(sha) : NULL;
    struct pd_ffm* m = gb ? pd_ffm_open_gb(rom, (size_t) size, 32768, argv[2], gb) : pd_ffm_open(rom, (size_t) size, 32768, argv[2]);
    if (!m) {
        printf("no song table found\n");
        return 1;
    }
    int bad = 0;
    for (int i = 3; i < argc; i++) {
        int id = atoi(argv[i]);
        uint32_t h = gb ? 0x0F000000u | (uint32_t) strtoul(argv[i], NULL, 0) : pd_ffm_header_of(m, id);
        if (!h) {
            printf("song %d: not in the table\n", id);
            bad++;
            continue;
        }
        pd_ffm_request(m, h);
        int st = 0;
        time_t start = time(NULL);
        while ((st = pd_ffm_state(m, h)) == 0 && time(NULL) - start < 300) usleep(100000);
        struct pd_ffm_clip c;
        if (st == 1 && pd_ffm_clip_load(argv[2], h, &c)) {
            printf("song %d (song_%07x): intro %.2f s, loop %.2f s, in %ld s\n", id, (unsigned) h,
                   (double) c.introFrames / c.rate, (double) c.loopFrames / c.rate, (long) (time(NULL) - start));
            pd_ffm_clip_free(&c);
        } else {
            printf("song %d (song_%07x): %s\n", id, (unsigned) h, st < 0 ? "no clip (never)" : "timed out");
            bad++;
        }
    }
    pd_ffm_close(m);
    free(rom);
    return bad ? 1 : 0;
}
