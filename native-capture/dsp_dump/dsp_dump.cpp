// dsp_dump: nds_dump's twin for the app's second DS core, DSperate (app/src/main/cpp/nds/pk_nds_dsp.cpp, driven through
// its pk_ndsd_* calls exactly as the app's pk_nds_core.cpp hands them on). The same script commands as nds_dump where
// both make sense, so one script runs on both cores and the outputs compare. See README.md.

#include "pk_nds_cores.h"
#include "pk_nds_field.h"
#include "pk_nds_dsp_smooth.h"
#include "pk_nds_dsp_wide.h"
#include "pk_nds_call_memory.h"

#include <zlib.h>

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <ctime>
#include <string>
#include <vector>

typedef uint8_t u8;
typedef uint32_t u32;

static unsigned long long frameCount = 0;
static u32 heldKeys = 0;
static bool touching = false;
static int touchX = 0, touchY = 0;
static std::vector<int16_t> audioOut(16384);
static long long audioFrames = 0;

// steady G FILE: EmulatorEngine's STEADY for a DS game, as nds_dump's: the song read every game frame, a copy begun once
// its player has settled and begun again when the song or its player changes, a copy frame every G game frames (a
// refresh) - its audio written to FILE by `steady off`, with the copy's CPU time a frame. G 0: the game's own audio.
static int steadyPer = -1, steadyGroup = 0, steadyBgm = -1, steadyWait = -1;
static bool steadyOn = false;
static std::string steadyFile;
static std::vector<int16_t> steadyPcm;
static double steadyCpu = 0;
static int steadyReads = 0;
static double cpuMs();

static bool writeWav(const char* path, const std::vector<int16_t>& pcm, int rate)
{
    FILE* f = fopen(path, "wb");
    if (!f) return false;
    uint32_t data = (uint32_t) (pcm.size() * 2), riff = 36 + data, fmtLen = 16, byteRate = (uint32_t) rate * 4, r = (uint32_t) rate;
    uint16_t pcmTag = 1, ch = 2, align = 4, bits = 16;
    fwrite("RIFF", 1, 4, f); fwrite(&riff, 4, 1, f); fwrite("WAVEfmt ", 1, 8, f);
    fwrite(&fmtLen, 4, 1, f); fwrite(&pcmTag, 2, 1, f); fwrite(&ch, 2, 1, f); fwrite(&r, 4, 1, f);
    fwrite(&byteRate, 4, 1, f); fwrite(&align, 2, 1, f); fwrite(&bits, 2, 1, f);
    fwrite("data", 1, 4, f); fwrite(&data, 4, 1, f); fwrite(pcm.data(), 2, pcm.size(), f);
    fclose(f);
    return true;
}

static void steadyFrame(int gameFrames)
{
    static int16_t buf[4096];
    if (steadyPer == 0) {
        steadyPcm.insert(steadyPcm.end(), audioOut.begin(), audioOut.begin() + gameFrames * 2);
        return;
    }
    int bgm = pk_ndsd_bgm(), state = pk_ndsd_bgm_state();
    static int copyState = -1, stateSeen = -1, stateFrames = 0;
    if (state != stateSeen) { stateSeen = state; stateFrames = 0; } else stateFrames++;
    bool settled = state >= 0 && stateFrames >= 4;
    if (bgm >= 0) {
        if (!steadyOn && steadyWait < 0) steadyWait = 4;
        else if (steadyOn && bgm != steadyBgm) {
            if (bgm == 0) pk_ndsd_music_fade_out(30); else steadyWait = 0;
            printf("steady %llu: song %d -> %d\n", frameCount, steadyBgm, bgm);
        } else if (steadyOn && steadyWait < 0 && settled && state != copyState) {
            printf("steady %llu: song %d's player %08X -> %08X\n", frameCount, bgm, copyState, state);
            if ((state & 0xFFFF) == 0) pk_ndsd_music_fade_out(30); else steadyWait = 4;
            copyState = state;
        }
        steadyBgm = bgm;
        if (steadyWait >= 0 && ++steadyWait > 4 && (settled || steadyWait > 300)) {
            steadyWait = -1;
            copyState = state;
            double c0 = cpuMs();
            steadyOn = pk_ndsd_music_start();
            printf("steady %llu: copy %s, song %d (player %08X), %.1f ms\n", frameCount, steadyOn ? "playing" : "FAILED", bgm,
                state, cpuMs() - c0);
        }
    } else if (steadyOn) {   // a streamed song, or none mapped: the hosts play the game's own sound
        pk_ndsd_music_stop();
        steadyOn = false;
        steadyWait = steadyBgm = -1;
        printf("steady %llu: no copy for this song\n", frameCount);
    }
    if (--steadyGroup > 0) return;
    steadyGroup = steadyPer;
    int got = 800;
    if (steadyOn) {
        double c0 = cpuMs();
        got = pk_ndsd_music_read(buf, 2048);
        steadyCpu += cpuMs() - c0;
        steadyReads++;
    } else memset(buf, 0, sizeof(buf));
    steadyPcm.insert(steadyPcm.end(), buf, buf + got * 2);
}

static bool writeFile(const std::string& path, const void* data, size_t len)
{
    FILE* f = fopen(path.c_str(), "wb");
    if (!f) { fprintf(stderr, "can't write %s\n", path.c_str()); return false; }
    fwrite(data, 1, len, f);
    fclose(f);
    return true;
}

static void put32(std::vector<u8>& v, u32 x)
{
    v.push_back(x >> 24); v.push_back(x >> 16); v.push_back(x >> 8); v.push_back(x);
}

static void chunk(std::vector<u8>& png, const char* type, const std::vector<u8>& data)
{
    put32(png, (u32) data.size());
    size_t start = png.size();
    png.insert(png.end(), type, type + 4);
    png.insert(png.end(), data.begin(), data.end());
    put32(png, (u32) crc32(0, png.data() + start, (uInt) (png.size() - start)));
}

// RGBA words (as the app's screens are) as an RGB PNG.
static bool writePng(const std::string& path, const u32* rgba, int w, int h)
{
    std::vector<u8> raw;
    for (int y = 0; y < h; y++) {
        raw.push_back(0);
        for (int x = 0; x < w; x++) {
            u32 p = rgba[y * w + x];
            raw.push_back(p); raw.push_back(p >> 8); raw.push_back(p >> 16);
        }
    }
    uLongf zlen = compressBound((uLong) raw.size());
    std::vector<u8> z(zlen);
    compress2(z.data(), &zlen, raw.data(), (uLong) raw.size(), 6);
    z.resize(zlen);
    std::vector<u8> png = {0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};
    std::vector<u8> ihdr;
    put32(ihdr, w); put32(ihdr, h);
    ihdr.insert(ihdr.end(), {8, 2, 0, 0, 0});
    chunk(png, "IHDR", ihdr);
    chunk(png, "IDAT", z);
    chunk(png, "IEND", {});
    return writeFile(path, png.data(), png.size());
}

static bool shot(const std::string& path)
{
    std::vector<u32> px(256 * 384);
    memcpy(px.data(), pk_ndsd_top(), 256 * 192 * 4);
    memcpy(px.data() + 256 * 192, pk_ndsd_bottom(), 256 * 192 * 4);
    return writePng(path, px.data(), 256, 384);
}

static u32 parseKeys(const char* s)
{
    static const char* names[] = {"A", "B", "SELECT", "START", "RIGHT", "LEFT", "UP", "DOWN", "R", "L", "X", "Y"};
    u32 bits = 0;
    std::string list(s);
    size_t pos = 0;
    while (pos <= list.size()) {
        size_t comma = list.find(',', pos);
        std::string key = list.substr(pos, comma == std::string::npos ? std::string::npos : comma - pos);
        bool found = key == "NONE" || key.empty();
        for (int i = 0; i < 12; i++)
            if (key == names[i]) { bits |= 1u << i; found = true; }
        if (!found) fprintf(stderr, "unknown key %s\n", key.c_str());
        if (comma == std::string::npos) break;
        pos = comma + 1;
    }
    return bits;
}

// The HMs the bag holds (the app's pk_nds_set_hm_owned, in pk_nds_call_melonds.cpp there): hmowned MASK.
static uint32_t hmOwned = 0xFFFFFFFFu;
extern "C" uint32_t pk_nds_hm_owned(void) { return hmOwned; }

// scriptgo's view of the console: the glue's own reads and code writes (main RAM, our part of the ITCM). Only this tool runs
// a script of its own; the glue looks after the job each frame, as it does the app's (pk_ndsd_action).
extern "C" void pk_ndsd_tool_itcm_write(uint32_t addr, const uint8_t* src, uint32_t len);
static PkNdsCallMemory toolMemory()
{
    return {
        nullptr,
        [](void*, u32 a) { u32 v = 0; pk_ndsd_read(a, (u8*) &v, 4); return v; },
        [](void*, u32 a, u32 v) { pk_ndsd_code_write(a, (const u8*) &v, 4); },
        [](void*, u32 a, void* dst, u32 len) { pk_ndsd_read(a, (u8*) dst, (int) len); },
        [](void*, u32 a, const void* src, u32 len) { pk_ndsd_tool_itcm_write(a, (const u8*) src, len); },
    };
}
static const PkNdsFieldGame* toolGame = nullptr;

static bool pinWatch = false;   // wildpin: the field read every frame, as the app runs it, and the pin's state changes
static int pinState = 0;

static void runFrames(int n, u32 keys)
{
    for (int i = 0; i < n; i++) {
        pk_ndsd_set_keys(keys);
        pk_ndsd_touch(touching, touchX, touchY);
        pk_ndsd_run_frame();
        if (pinWatch) {
            pk_ndsd_field_bits();
            const int now = pk_ndsd_wild_pin_state();
            if (now != pinState) printf("wildpin: state %d (frame %llu)\n", now, frameCount);
            pinState = now;
        }
        int got = pk_ndsd_read_audio(audioOut.data(), (int) audioOut.size() / 2);
        audioFrames += got;
        frameCount++;
        if (steadyPer >= 0) steadyFrame(got);
    }
}

static u32 num(const char* s) { return (u32) strtoul(s, nullptr, 0); }

static double cpuMs()
{
    timespec t;
    clock_gettime(CLOCK_PROCESS_CPUTIME_ID, &t);
    return t.tv_sec * 1e3 + t.tv_nsec / 1e6;
}

int main(int argc, char** argv)
{
    if (argc < 3) {
        fprintf(stderr, "usage: dsp_dump ROM.nds SAVE.sav < script\n");
        return 2;
    }
    if (!pk_ndsd_init(argv[1], argv[2], 48000)) {
        fprintf(stderr, "DSperate didn't start\n");
        return 1;
    }
    char code[5] = {};
    pk_ndsd_rom_code(code);
    fprintf(stderr, "booted %s (%s rev %d)\n", argv[1], code, pk_ndsd_rom_revision());

    {
        std::vector<u8> head(0x40000);
        pk_ndsd_read(0x08000000, head.data(), (int) head.size());
        toolGame = pk_nds_field_game_rom(head.data(), (u32) head.size());
    }

    char line[512];
    while (fgets(line, sizeof(line), stdin)) {
        if (char* hash = strchr(line, '#')) *hash = 0;
        char cmd[64] = {0}, a[256] = {0}, b[64] = {0}, c[64] = {0};
        if (sscanf(line, "%63s %255s %63s %63s", cmd, a, b, c) < 1) continue;
        if (!strcmp(cmd, "wait")) runFrames((int) num(a), heldKeys);
        else if (!strcmp(cmd, "keys")) heldKeys = parseKeys(a);
        else if (!strcmp(cmd, "press")) { runFrames(1, parseKeys(a)); runFrames(1, heldKeys); }
        else if (!strcmp(cmd, "hold")) { runFrames((int) num(b), parseKeys(a)); runFrames(1, heldKeys); }
        else if (!strcmp(cmd, "touch")) {
            touching = true; touchX = (int) num(a); touchY = (int) num(b);
            runFrames(c[0] ? (int) num(c) : 2, heldKeys);
            touching = false;
            runFrames(1, heldKeys);
        } else if (!strcmp(cmd, "shot")) shot(a);
        else if (!strcmp(cmd, "dump")) {
            std::vector<u8> ram(4 << 20);
            pk_ndsd_read(0x02000000, ram.data(), (int) ram.size());
            writeFile(std::string(a) + "/mainram.bin", ram.data(), ram.size());
            if (const u8* dtcm = pk_ndsd_dtcm()) writeFile(std::string(a) + "/dtcm.bin", dtcm, 0x4000);
        } else if (!strcmp(cmd, "savestate")) printf("savestate %s: %d\n", a, pk_ndsd_save_state(a));
        else if (!strcmp(cmd, "loadstate")) printf("loadstate %s: %d\n", a, pk_ndsd_load_state(a));
        else if (!strcmp(cmd, "matches")) printf("matches %s: %d\n", a, pk_ndsd_state_matches_save(a));
        else if (!strcmp(cmd, "clock")) pk_ndsd_set_clock_offset(strtoll(a, nullptr, 0));
        else if (!strcmp(cmd, "battlezoom")) pk_ndsd_set_battle_zoom(strtol(a, nullptr, 0));
        else if (!strcmp(cmd, "smooth")) pk_ndsd_set_smooth(strtol(a, nullptr, 0) != 0);
        else if (!strcmp(cmd, "smoothcounts")) {
            int c[PK_SMOOTH_COUNT];
            pk_nds_dsp_smooth_counts(c);
            printf("smooth scenes=%d shown=%d nolock=%d capture=%d stream=%d share=%d far=%d still=%d empty=%d full=%d "
                "paired=%d unpaired=%d\n", c[0], c[1], c[2], c[3], c[4], c[5], c[6], c[7], c[8], c[9], c[10], c[11]);
        }
        else if (!strcmp(cmd, "cpuboost")) pk_ndsd_set_cpu_boost(strtol(a, nullptr, 0) != 0);
        else if (!strcmp(cmd, "flush")) printf("flush: %d\n", pk_ndsd_flush_save());
        else if (!strcmp(cmd, "finishsave")) printf("finishsave: %d frames\n", pk_ndsd_finish_save((int) num(a)));
        else if (!strcmp(cmd, "wildpin")) {
            // wildpin FILE / off: WILD PIN as the app hands it over (nds_dump's format), held by DSperate's field read
            std::vector<long long> t;
            if (strcmp(a, "off")) if (FILE* f = fopen(a, "r")) { long long v; while (fscanf(f, "%lli", &v) == 1) t.push_back(v); fclose(f); }
            std::vector<uint32_t> rest;
            for (size_t i = 5; i < t.size(); i++) rest.push_back((uint32_t) t[i]);
            if (t.size() < 6) pk_ndsd_set_wild_pin(-1, 0, 0, nullptr, 0, 0, 0);
            else if ((int32_t) t[1] == -1) pk_ndsd_set_wild_pin_writes((int) t[0], rest.data(), (int) rest.size() / 3);
            else pk_ndsd_set_wild_pin((int) t[0], (int) t[1], (int) rest.size(), rest.data(), (int) t[2], (int) t[3], (int) t[4]);
            pinWatch = true;
            printf("wildpin: %s\n", t.size() < 6 ? "off" : "set");
        } else if (!strcmp(cmd, "fieldinfo")) printf("fieldinfo frame %llu: bits 0x%X scene %d fade %04X\n", frameCount,
            pk_ndsd_field_bits(), pk_ndsd_wide_scene(), pk_ndsd_fade());
        else if (!strcmp(cmd, "fieldtouch")) {
            // fieldtouch: HeartGold / SoulSilver's field touch task (FieldSystem +0xD8): its mode, phase and the script
            // touch task's state (pk_nds_field.cpp's fieldScriptMenu), with the field bits
            static std::vector<u8> head(0x40000);
            pk_ndsd_read(0x08000000, head.data(), (int) head.size());
            const PkNdsFieldGame* g = pk_nds_field_game_rom(head.data(), (uint32_t) head.size());
            auto r32 = [](u32 a) { u32 v = 0; pk_ndsd_read(a, (u8*) &v, 4); return v; };
            u32 fs = g ? r32(g->fieldSystemPtr) : 0, task = fs ? r32(fs + 0xD8) : 0, data = task ? r32(task + 0x10) : 0;
            u32 hdr = data ? r32(data) : 0, sub = data ? r32(data + 4) : 0, subData = sub >> 24 == 2 ? r32(sub + 0x10) : 0;
            printf("fieldtouch %llu: mode %u phase %u next %u state %d bits 0x%X\n", frameCount, hdr & 0xFF, (hdr >> 8) & 0xFF,
                (hdr >> 16) & 0xFF, subData >> 24 == 2 ? (int) r32(subData) : -1, pk_ndsd_field_bits());
        } else if (!strcmp(cmd, "trace")) {
            int n = (int) num(a), last = -1;
            for (int i = 0; i < n; i++) {
                runFrames(1, heldKeys);
                int bits = pk_ndsd_field_bits();
                if (bits != last) printf("trace %llu: bits %04X fade %04X\n", frameCount, bits, pk_ndsd_fade());
                last = bits;
            }
        } else if (!strcmp(cmd, "peek32")) {
            u32 v = 0;
            pk_ndsd_read(num(a), (u8*) &v, 4);
            printf("peek32 %08X: %08X\n", num(a), v);
            fflush(stdout);
        } else if (!strcmp(cmd, "echo")) {
            printf("%s", line + 5);
            fflush(stdout);
        } else if (!strcmp(cmd, "ards")) {
            // ards W W ...: one Action Replay DS cheat as pk_nds_set_cheats takes it; ards alone takes it out
            std::vector<u32> words;
            char* p = line + strlen("ards");
            while (*p) {
                char* end;
                unsigned long w = strtoul(p, &end, 16);
                if (end == p) break;
                words.push_back((u32) w);
                p = end;
            }
            int32_t len = (int32_t) words.size();
            printf("ards: %d loaded\n", pk_ndsd_set_cheats(words.data(), (int) words.size(), &len, words.empty() ? 0 : 1));
        } else if (!strcmp(cmd, "steady")) {
            if (!strcmp(a, "off")) {
                if (steadyPer >= 0) writeWav(steadyFile.c_str(), steadyPcm, 48000);
                printf("steady: %.1f s into %s, the copy %.3f ms CPU a frame over %d frames\n", steadyPcm.size() / 2 / 48000.0,
                    steadyFile.c_str(), steadyReads ? steadyCpu / steadyReads : 0.0, steadyReads);
                pk_ndsd_music_stop();
                steadyPer = -1;
                steadyOn = false;
            } else {
                steadyPer = (int) num(a);
                steadyGroup = steadyPer;
                steadyFile = b;
                steadyPcm.clear();
                steadyOn = false;
                steadyWait = steadyBgm = -1;
                steadyCpu = 0;
                steadyReads = 0;
            }
        } else if (!strcmp(cmd, "poke8") || !strcmp(cmd, "poke16") || !strcmp(cmd, "poke32")) {
            // poke8 / poke16 / poke32 ADDR V: main RAM, a plain write (pk_ndsd_write, as the app's RAM writes)
            const u32 v = num(b);
            const u8 bytes[4] = {(u8) v, (u8) (v >> 8), (u8) (v >> 16), (u8) (v >> 24)};
            pk_ndsd_write(num(a), bytes, cmd[4] == '8' ? 1 : cmd[4] == '1' ? 2 : 4);
        } else if (!strcmp(cmd, "crashed")) {
            printf("crashed: %d\n", pk_ndsd_game_crashed());
        } else if (!strcmp(cmd, "codewrite")) {
            // codewrite ADDR HEX: our code into the game as INSTANT TEXT / REUSABLE TMS write it (pk_ndsd_code_write)
            std::vector<u8> bytes;
            for (const char* p = b; p[0] && p[1]; p += 2) bytes.push_back((u8) strtoul(std::string(p, 2).c_str(), nullptr, 16));
            printf("codewrite %s: %d\n", a, pk_ndsd_code_write(num(a), bytes.data(), (int) bytes.size()));
        } else if (!strcmp(cmd, "scriptgo")) {
            // scriptgo FILE: a field script run as nds_dump's scriptgo does (pk_nds_call's job), back once it has started
            std::vector<u8> bytes;
            if (FILE* f = fopen(a, "rb")) {
                int ch;
                while ((ch = fgetc(f)) != EOF) bytes.push_back((u8) ch);
                fclose(f);
            }
            const int seq = pk_nds_call_script(toolMemory(), toolGame, bytes.data(), (u32) bytes.size());
            int f = 0;
            while (seq && pk_nds_call_status(seq) == 0 && f < 20) { runFrames(1, heldKeys); f++; }
            printf("scriptgo %s: %s\n", a, seq ? "started" : "refused");
        } else if (!strcmp(cmd, "action")) {
            // action N [A0 A1 A2 A3]: pk_ndsd_action N as the app posts it, then when it ran and its results
            u32 args[4] = {};
            sscanf(line, "%*s %*s %i %i %i %i", (int*) &args[0], (int*) &args[1], (int*) &args[2], (int*) &args[3]);
            const int seq = pk_ndsd_action((int) num(a), args);
            int st = 0, f = 0;
            while (seq && (st = pk_ndsd_action_status(seq)) == 0 && f < 20) { runFrames(1, heldKeys); f++; }
            printf("action %s: job %d %s after %d frames\n", a, seq, !seq ? "refused" : st > 0 ? "ran" : "never ran", f);
            u32 res[PK_NDS_MAX_RESULTS];
            if (st > 0 && pk_ndsd_action_results(seq, res)) {
                printf("results:");
                for (int i = 0; i < PK_NDS_MAX_RESULTS; i++) printf(" %X", res[i]);
                printf("\n");
            }
        } else if (!strcmp(cmd, "post")) {
            // post N [A0 A1 A2 A3]: the job armed and no frame run (a savestate / loadstate over it)
            u32 args[4] = {};
            sscanf(line, "%*s %*s %i %i %i %i", (int*) &args[0], (int*) &args[1], (int*) &args[2], (int*) &args[3]);
            printf("post %s: job %d\n", a, pk_ndsd_action((int) num(a), args));
        } else if (!strcmp(cmd, "itemfx")) {
            // itemfx HEAL HEALDIV REVIVE STATUSMASK PP PPALL: Gen 5's USE effect for the next `action 4`
            u32 e[6] = {};
            sscanf(line, "%*s %i %i %i %i %i %i", (int*) &e[0], (int*) &e[1], (int*) &e[2], (int*) &e[3], (int*) &e[4], (int*) &e[5]);
            pk_ndsd_item5_effect(e);
            printf("itemfx set\n");
        } else if (!strcmp(cmd, "itcmkeep")) {
            // itcmkeep FILE ADDR: a hack's own ITCM bytes from ADDR, put back after every job as the app does; - 0 forgets them
            std::vector<u8> bytes;
            if (FILE* f = strcmp(a, "-") ? fopen(a, "rb") : nullptr) {
                int ch;
                while ((ch = fgetc(f)) != EOF) bytes.push_back((u8) ch);
                fclose(f);
            }
            pk_nds_call_keep_itcm(num(b), bytes.data(), (u32) bytes.size());
            printf("itcmkeep %u bytes\n", (unsigned) bytes.size());
        } else if (!strcmp(cmd, "itcmdump")) {
            // itcmdump FILE ADDR LEN: the console's ITCM as it is now (to compare with what itcmkeep put back)
            u32 len = 0;
            sscanf(line, "%*s %*s %*s %i", (int*) &len);
            std::vector<u8> bytes(len);
            pk_ndsd_read(num(b), bytes.data(), (int) len);
            if (FILE* f = fopen(a, "wb")) { fwrite(bytes.data(), 1, len, f); fclose(f); }
        } else if (!strcmp(cmd, "alwayscatch")) { pk_ndsd_set_always_catch(num(a) != 0); printf("alwayscatch: %s\n", num(a) ? "on" : "off"); }
        else if (!strcmp(cmd, "lowhpquiet")) { pk_ndsd_set_low_hp_quiet(num(a) != 0); printf("lowhpquiet: %s\n", num(a) ? "on" : "off"); }
        else if (!strcmp(cmd, "fieldpoisonquiet")) { pk_ndsd_set_field_poison_quiet(num(a) != 0); printf("fieldpoisonquiet: %s\n", num(a) ? "on" : "off"); }
        else if (!strcmp(cmd, "easyfishing")) { pk_ndsd_set_easy_fishing(num(a) != 0); printf("easyfishing: %s\n", num(a) ? "on" : "off"); }
        else if (!strcmp(cmd, "levelcap")) { pk_ndsd_set_level_cap((int) num(a)); printf("levelcap: cap %d\n", (int) num(a)); }
        else if (!strcmp(cmd, "expshare")) { pk_ndsd_set_exp_share((int) num(a), num(b)); printf("expshare: mode %d mask %X\n", (int) num(a), num(b)); }
        else if (!strcmp(cmd, "hmfree")) { pk_ndsd_set_hm_free(num(a) != 0); printf("hmfree %d\n", (int) num(a)); }
        else if (!strcmp(cmd, "hmowned")) { hmOwned = num(a); printf("hmowned %X\n", hmOwned); }
        else if (!strcmp(cmd, "wide")) {
            // wide MX [MY]: EXPAND with MX DS pixels left and right, MY above and below (0 = off; MY defaults to 0)
            const int mx = (int) num(a), my = b[0] ? (int) num(b) : 0;
            pk_ndsd_wide_enable(mx > 0 || my > 0);
            // Twice: a window that grew has more drawn ahead of it until it's asked for again, as the app does each frame.
            for (int i = 0; i < 2; i++) pk_ndsd_wide_window(-mx, -my, PK_NDS_W + 2 * mx, PK_NDS_H + 2 * my);
        } else if (!strcmp(cmd, "wideshot")) {
            int x = 0, y = 0, w = 0, h = 0;
            pk_nds_dsp_wide_rect(&x, &y, &w, &h);
            std::vector<u32> px((size_t) std::max(w, 0) * std::max(h, 0));
            if (px.empty() || !pk_ndsd_wide_draw(px.data(), x, y, w, h)) { fprintf(stderr, "wideshot: no wide frame\n"); continue; }
            writePng(a, px.data(), w, h);
        } else if (!strcmp(cmd, "skip")) pk_ndsd_set_draw(num(a) == 0, num(a) == 0);   // skip 1: frames not drawn (FF)
        else if (!strcmp(cmd, "ff")) {
            // ff G N: N groups of G frames, only each group's last one drawn, as fast-forward runs them
            const int g = (int) num(a), groups = (int) num(b);
            for (int i = 0; i < groups; i++) for (int j = 0; j < g; j++) {
                pk_ndsd_set_draw(j == g - 1, (j + 1) % g == g - 1);
                runFrames(1, heldKeys);
            }
            pk_ndsd_set_draw(true, true);
            printf("ff: %d groups of %d\n", groups, g);
        }
        else if (!strcmp(cmd, "bench")) {
            // bench N: N frames as fast as they go: wall and process CPU per frame, audio frames made
            int frames = (int) num(a);
            long long audio0 = audioFrames;
            double c0 = cpuMs();
            auto t0 = std::chrono::steady_clock::now();
            runFrames(frames, heldKeys);
            double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
            double cpu = cpuMs() - c0;
            printf("bench %d frames: %.3f ms a frame wall, %.3f ms CPU, %.1f audio frames a frame\n", frames, ms / frames,
                cpu / frames, (double) (audioFrames - audio0) / frames);
        } else fprintf(stderr, "unknown command %s\n", cmd);
        fflush(stdout);
    }
    pk_ndsd_deinit();
    return 0;
}
