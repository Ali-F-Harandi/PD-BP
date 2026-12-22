/* FF MUSIC STEADY's parts every GBA core needs (pd_ffmusic.h): the live song's key and the clip files. No emulator here:
 * the armGBA core builds this too. GPL-3.0 (see NOTICE). */
#include "pd_ffmusic.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

/* FfMusicKey.kt: SOUND_INFO_PTR -> SoundInfo; its musicPlayerHead chains every MusicPlayerInfo through musicPlayerNext,
 * newest first, and m4aSoundInit opens the BGM player first, so it's the tail. Its songHeader (a ROM pointer) is the key,
 * while its status's low 16 bits say tracks are playing. */
#define SOUND_INFO_PTR 0x03007FF0u
#define MUSIC_PLAYER_HEAD 0x24u
#define STATUS 0x04u
#define NEXT 0x3Cu
#define MAX_PLAYERS 12

static int in_ram(uint32_t a) { return (a >= 0x02000000u && a < 0x02040000u) || (a >= 0x03000000u && a < 0x03008000u); }

static int rd32(pd_ffm_read_fn read, void* ctx, uint32_t addr, uint32_t* v) {
    uint8_t b[4];
    if (!read(ctx, addr, b, 4)) return 0;
    *v = (uint32_t) b[0] | (uint32_t) b[1] << 8 | (uint32_t) b[2] << 16 | (uint32_t) b[3] << 24;
    return 1;
}

/* The BGM player's MusicPlayerInfo, or 0. */
uint32_t pd_ffm_bgm_player(pd_ffm_read_fn read, void* ctx) {
    uint32_t info, p, bgm = 0;
    if (!rd32(read, ctx, SOUND_INFO_PTR, &info) || !in_ram(info)) return 0;
    if (!rd32(read, ctx, info + MUSIC_PLAYER_HEAD, &p)) return 0;
    for (int n = 0; p; ) {
        if (!in_ram(p) || ++n > MAX_PLAYERS) return 0;
        bgm = p;
        if (!rd32(read, ctx, p + NEXT, &p)) return 0;
    }
    return bgm;
}

uint32_t pd_ffm_live_key(pd_ffm_read_fn read, void* ctx) {
    uint32_t bgm = pd_ffm_bgm_player(read, ctx), status, header;
    if (!bgm || !rd32(read, ctx, bgm + STATUS, &status) || !(status & 0xFFFF)) return 0;
    if (!rd32(read, ctx, bgm, &header) || header < 0x08000000u || header >= 0x0A000000u) return 0;
    return header - 0x08000000u;
}

void pd_ffm_clip_path(const char* dir, uint32_t header, char* out, size_t n) {
    // A Game Boy song's (GBM_KEY's 0x0F......) has a name of its own since 1.7.2: those recorded before crackle.
    snprintf(out, n, "%s/%s_%07x.pdfm", dir, header >> 24 == 0x0F ? "gbsong2" : "song", (unsigned) header);
}

int pd_ffm_clip_load(const char* dir, uint32_t header, struct pd_ffm_clip* out) {
    char path[1024];
    pd_ffm_clip_path(dir, header, path, sizeof path);
    memset(out, 0, sizeof *out);
    FILE* f = fopen(path, "rb");
    if (!f) return 0;
    uint8_t head[16];
    int ok = fread(head, 1, 16, f) == 16 && !memcmp(head, "PDFM", 4);
    uint32_t rate = 0, intro = 0, loop = 0;
    if (ok) {
        memcpy(&rate, head + 4, 4);
        memcpy(&intro, head + 8, 4);
        memcpy(&loop, head + 12, 4);
        ok = rate >= 8000 && rate <= 192000 && loop > 0 && intro + loop <= rate * 200u;
    }
    int16_t* pcm = ok ? malloc((size_t) (intro + loop) * 4) : NULL;
    ok = pcm && fread(pcm, 4, intro + loop, f) == intro + loop;
    fclose(f);
    if (!ok) {
        free(pcm);
        return 0;
    }
    out->pcm = pcm;
    out->introFrames = intro;
    out->loopFrames = loop;
    out->rate = (int) rate;
    return 1;
}

void pd_ffm_clip_free(struct pd_ffm_clip* c) {
    free(c->pcm);
    memset(c, 0, sizeof *c);
}
