// The DS spike's benchmark (pd_dsbench.h): DSperate's core, a game, timed frames, a report.
#include "pd_dsbench.h"

#include <algorithm>
#include <chrono>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <string>
#include <vector>

#include "core/cart/cart.h"
#include "core/cart/rom_source.h"
#include "core/host_cores.h"
#include "core/nds.h"
#include "core/profile.h"
#include "core/state/state.h"

#ifdef __3DS__
#include <3ds.h>
#endif

namespace {

using ds::u32;
using ds::u8;

constexpr int W = 256, H = 192;

struct Report {
    std::FILE* f = nullptr;
    void line(const char* fmt, ...) __attribute__((format(printf, 2, 3))) {
        va_list ap;
        va_start(ap, fmt);
        if (f) {
            std::vfprintf(f, fmt, ap);
            std::fputc('\n', f);
            std::fflush(f);
        }
        va_end(ap);
#ifndef __3DS__
        va_start(ap, fmt);
        std::vfprintf(stdout, fmt, ap);
        std::fputc('\n', stdout);
        va_end(ap);
#endif
    }
};

double now_ms() {
#ifdef __3DS__
    return (double) svcGetSystemTick() / (SYSCLOCK_ARM11 / 1000.0);
#else
    return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now().time_since_epoch()).count();
#endif
}

bool read_file(const char* path, std::vector<u8>& out) {
    std::FILE* f = std::fopen(path, "rb");
    if (!f) return false;
    std::fseek(f, 0, SEEK_END);
    long n = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    out.resize(n > 0 ? (size_t) n : 0);
    bool ok = n <= 0 || std::fread(out.data(), 1, (size_t) n, f) == (size_t) n;
    std::fclose(f);
    return ok;
}

// "A+START" -> DSperate's button bits (1 << Io::BTN_*); -1 for an unknown name.
long buttons_of(const char* text) {
    static const struct { const char* name; int bit; } NAMES[] = {
        { "A", 0 }, { "B", 1 }, { "SELECT", 2 }, { "START", 3 }, { "RIGHT", 4 }, { "LEFT", 5 },
        { "UP", 6 }, { "DOWN", 7 }, { "R", 8 }, { "L", 9 }, { "X", 10 }, { "Y", 11 },
    };
    long bits = 0;
    std::string s(text);
    size_t at = 0;
    while (at <= s.size()) {
        size_t end = s.find('+', at);
        if (end == std::string::npos) end = s.size();
        std::string part = s.substr(at, end - at);
        bool found = false;
        for (const auto& n : NAMES)
            if (part == n.name) {
                bits |= 1L << n.bit;
                found = true;
            }
        if (!found) return -1;
        at = end + 1;
    }
    return bits;
}

struct Step { long buttons; int touchX, touchY; bool touch; int frames; };

bool parse_keys(const char* path, std::vector<Step>& steps, Report& r) {
    std::FILE* f = std::fopen(path, "r");
    if (!f) {
        r.line("error: can't open the key script %s", path);
        return false;
    }
    char line[256];
    int no = 0;
    bool ok = true;
    while (std::fgets(line, sizeof line, f)) {
        no++;
        char what[64], keys[128];
        int a, b, n;
        if (line[0] == '#' || line[0] == '\n' || line[0] == '\r') continue;
        if (std::sscanf(line, "wait %d", &n) == 1) steps.push_back({ 0, 0, 0, false, n });
        else if (std::sscanf(line, "hold %127s %d", keys, &n) == 2 && buttons_of(keys) >= 0)
            steps.push_back({ buttons_of(keys), 0, 0, false, n });
        else if (std::sscanf(line, "touch %d %d %d", &a, &b, &n) == 3) steps.push_back({ 0, a, b, true, n });
        else if (std::sscanf(line, "%63s", what) == 1) {
            r.line("error: key script line %d: %s", no, what);
            ok = false;
        }
    }
    std::fclose(f);
    return ok;
}

void memory_line(const pd_dsbench_args* a, Report& r, const char* stage) {
    if (!a->memory) return;
    char text[160];
    a->memory(a->ctx, text, sizeof text);
    r.line("memory: %s: %s", stage, text);
}

int run(const pd_dsbench_args* a, Report& r);

}  // namespace

extern "C" uint32_t pd_dsbench_hash(const uint32_t* top, const uint32_t* bottom) {
    uint32_t h = 2166136261u;
    const uint32_t* screens[2] = { top, bottom };
    for (const uint32_t* s : screens)
        for (int i = 0; i < W * H; i++) {
            uint32_t p = s[i] & 0xFFFFFF;
            for (int k = 0; k < 3; k++) {
                h = (h ^ ((p >> (8 * k)) & 0xFF)) * 16777619u;
            }
        }
    return h;
}

extern "C" int pd_dsbench_run(const struct pd_dsbench_args* a) {
    Report r;
    r.f = a->report ? std::fopen(a->report, "a") : nullptr;
    int rc;
    try {
        rc = run(a, r);
    } catch (const std::bad_alloc&) {
        r.line("error: out of memory");
        memory_line(a, r, "out of memory");
        rc = 2;
    }
    if (r.f) std::fclose(r.f);
    return rc;
}

namespace {

int run(const pd_dsbench_args* a, Report& r) {
    const double t0 = now_ms();
    r.line("== dsbench: %s", a->rom);
#ifdef __3DS__
    r.line("host: 3ds, cores told %d, cart cache %d x 32 KB", a->cores, a->romSlots);
#else
    r.line("host: desktop, cores told %d, cart cache %d x 32 KB", a->cores, a->romSlots);
#endif

    ds::set_host_cores((u32) std::max(1, a->cores));
    ds::cart::RomSource::set_stream_slots((u32) std::max(4, a->romSlots));
    if (a->profile) ds::prof::set_level("1");

    memory_line(a, r, "before the core");
    auto nds = std::make_unique<ds::NDS>();
    memory_line(a, r, "the core made");
    std::string err;
    if (!nds->load_bios("", "", "", {}, &err)) {
        r.line("error: no BIOS (%s)", err.c_str());
        return 1;
    }
    auto src = ds::cart::RomSource::stream_file(a->rom, err);
    if (!src || !nds->load_rom_source(std::move(src))) {
        r.line("error: can't load the ROM (%s%s)", err.c_str(), nds->rom_error.c_str());
        return 1;
    }
    if (a->save) {
        std::vector<u8> save;
        if (!read_file(a->save, save)) {
            r.line("error: can't read the save %s", a->save);
            return 1;
        }
        if (!nds->cart->load_save(save.data(), save.size()).fitted) r.line("warning: the save didn't fit the cart's chip");
    }
    nds->setup_direct_boot();
    const double tBoot = now_ms();
    r.line("boot: %.0f ms", tBoot - t0);
    memory_line(a, r, "booted");

    if (a->stateIn) {
        std::vector<u8> data;
        if (!read_file(a->stateIn, data)) {
            r.line("error: can't read the state %s", a->stateIn);
            return 1;
        }
        ds::state::Reader rd(data.data(), data.size());
        if (!nds->load_state(rd, err)) {
            r.line("error: the state didn't load (%s)", err.c_str());
            return 1;
        }
        r.line("state: loaded in %.0f ms (%zu KB)", now_ms() - tBoot, data.size() / 1024);
    }
    memory_line(a, r, "ready");

    std::vector<Step> steps;
    if (a->keys && !parse_keys(a->keys, steps, r)) return 1;
    int scripted = 0;
    for (const Step& s : steps) scripted += s.frames;

    // The script runs from the first frame; the timed frames are the ones after the warmup (the script's included).
    const int total = std::max(scripted, a->warmup + a->frames);
    std::vector<double> ms;
    ms.reserve((size_t) std::max(0, a->frames));
    size_t step = 0;
    int stepLeft = steps.empty() ? 0 : steps[0].frames;
    const auto missesBefore = ds::cart::RomSource::stream_stats();
    double timedStart = 0;
    for (int f = 0; f < total; f++) {
        if (a->cancel && *a->cancel) {
            r.line("cancelled at frame %d", f);
            break;
        }
        u32 buttons = 0;
        bool touch = false;
        int tx = 0, ty = 0;
        while (step < steps.size() && stepLeft <= 0) {
            step++;
            stepLeft = step < steps.size() ? steps[step].frames : 0;
        }
        if (step < steps.size()) {
            buttons = (u32) steps[step].buttons;
            touch = steps[step].touch;
            tx = steps[step].touchX;
            ty = steps[step].touchY;
            stepLeft--;
        }
        nds->io.set_buttons(buttons);
        nds->io.set_touch(tx, ty, touch);
        const bool timed = f >= a->warmup;
        if (timed && ms.empty()) {
            timedStart = now_ms();
            if (a->profile) ds::prof::frame_mark();
        }
        const double s = now_ms();
        nds->run_frame();
        const double took = now_ms() - s;
        nds->spu.drain();
        if (timed) {
            ms.push_back(took);
            const int k = (int) ms.size();
            if (a->hashEvery > 0 && k % a->hashEvery == 0)
                r.line("frame %d hash %08x", k, pd_dsbench_hash(nds->gpu.framebuffer(0), nds->gpu.framebuffer(1)));
        }
        if (a->progress && (f % 30 == 29 || f == total - 1)) a->progress(a->ctx, f + 1, total, took);
    }
    const double timedEnd = now_ms();

    if (!ms.empty()) {
        std::vector<double> sorted = ms;
        std::sort(sorted.begin(), sorted.end());
        double sum = 0;
        for (double v : ms) sum += v;
        const auto pick = [&](double q) { return sorted[std::min(sorted.size() - 1, (size_t) (q * (double) sorted.size()))]; };
        const double avg = sum / (double) ms.size();
        r.line("frames: %zu timed, %.2f ms avg (%.1f FPS), p50 %.2f, p90 %.2f, p99 %.2f, worst %.2f; wall %.0f ms", ms.size(), avg,
               1000.0 / avg, pick(0.5), pick(0.9), pick(0.99), sorted.back(), timedEnd - timedStart);
    }
    const auto st = ds::cart::RomSource::stream_stats();
    r.line("cart: %llu chunk reads (%llu KB) in %.0f ms; while timed %llu reads, %.0f ms",
           (unsigned long long) st.misses, (unsigned long long) (st.bytes / 1024), (double) st.ns / 1e6,
           (unsigned long long) (st.misses - missesBefore.misses), (double) (st.ns - missesBefore.ns) / 1e6);
    r.line("hash: %08x", pd_dsbench_hash(nds->gpu.framebuffer(0), nds->gpu.framebuffer(1)));

    if (a->profile) {
#ifdef __3DS__
        // DSperate's stage report goes to stderr: into the report here.
        if (r.f) {
            std::fclose(r.f);
            r.f = nullptr;
        }
        if (a->report && std::freopen(a->report, "a", stderr)) {
            ds::prof::report();
            std::fflush(stderr);
        }
        r.f = a->report ? std::fopen(a->report, "a") : nullptr;
#else
        ds::prof::report();
#endif
    }

    if (a->shot) {
        std::string path = std::string(a->shot) + ".ppm";
        if (std::FILE* f = std::fopen(path.c_str(), "wb")) {
            std::fprintf(f, "P6\n%d %d\n255\n", W, H * 2);
            for (int s = 0; s < 2; s++) {
                const uint32_t* fb = nds->gpu.framebuffer(s);
                std::vector<u8> row((size_t) W * 3);
                for (int y = 0; y < H; y++) {
                    for (int x = 0; x < W; x++) {
                        uint32_t p = fb[y * W + x];
                        row[(size_t) x * 3] = (u8) (p >> 16);
                        row[(size_t) x * 3 + 1] = (u8) (p >> 8);
                        row[(size_t) x * 3 + 2] = (u8) p;
                    }
                    std::fwrite(row.data(), 1, row.size(), f);
                }
            }
            std::fclose(f);
        }
    }
    if (a->stateOut) {
        ds::state::Writer w;
        if (!nds->save_state(w, err)) r.line("error: the state wasn't written (%s)", err.c_str());
        else if (std::FILE* f = std::fopen(a->stateOut, "wb")) {
            std::fwrite(w.data().data(), 1, w.data().size(), f);
            std::fclose(f);
            r.line("state: written (%zu KB)", w.data().size() / 1024);
        }
    }
    memory_line(a, r, "after the frames");
    r.line("done in %.1f s", (now_ms() - t0) / 1000.0);
    return 0;
}

}  // namespace
