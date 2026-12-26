// BananaDS's pk_ndsb_* calls (pk_nds_cores.h) as libpokedaisy sees them: libpkbananads.so is dlopen()ed the first time
// BananaDS starts, not linked. It's built with native ELF TLS (bananads/CMakeLists.txt says why), which Android only
// loads from 10 (API 29) - linked, it would take the whole app down on an older one. Where it can't load (an older
// Android, an ABI it isn't built for: AArch64 only) pk_ndsb_init says no and the game doesn't start, as any core that
// can't run a cart. libpkbananads.so binds its own calls to itself (-Bsymbolic), never to these.
#include "pk_nds_cores.h"

#include <android/log.h>
#include <android/native_window.h>
#include <dlfcn.h>

#include <cstring>
#include <mutex>
#include <vector>

#define LOG_TAG "pokedaisy/nds"

namespace {

struct Fns {
#define PK_NDSB_FN(ret, name, params, args) ret(*name) params = nullptr;
    PK_NDS_CORE_CALLS(PK_NDSB_FN)
#undef PK_NDSB_FN
    bool (*init)(const char*, const char*, int) = nullptr;
    void (*deinit)(void) = nullptr;
    bool (*active)(void) = nullptr;
    void (*set_wild_rates)(const int32_t*, int) = nullptr;
    void (*main_first)(bool) = nullptr;
    void (*set_kit_port)(int, const char*, int, const uint32_t*, int) = nullptr;
    void (*set_kit_arm9)(uint32_t, uint32_t) = nullptr;
    void (*set_window)(ANativeWindow*) = nullptr;
    void (*set_language)(int) = nullptr;
    void (*set_hm_owned)(uint32_t) = nullptr;
};

Fns fns;
bool loaded = false, tried = false;
std::mutex lock;   // set_window comes from any thread; the rest from the emu thread
// What came before the library was loaded, handed over once it is.
std::vector<int32_t> rates;
bool ratesSet = false;
bool mainFirst = false;   // pk_ndsb_main_first
struct KitPort { int base = 0; char code[4] = {}; int revision = 0; std::vector<uint32_t> words; };
KitPort kitPort;
uint32_t kitArm9 = 0, kitArm9Offset = 0;   // a Boundless Black 2 build of a kit's or read off the cart (pk_ndsb_set_kit_arm9)
int language = -1;      // the console's language (pk_ndsb_set_language)
uint32_t hmOwned = 0xFFFFFFFFu;   // the HMs the bag holds (pk_ndsb_set_hm_owned)
ANativeWindow* window = nullptr;
bool windowSet = false;

bool load()
{
    std::lock_guard<std::mutex> l(lock);
    if (tried) return loaded;
    tried = true;
    void* h = dlopen("libpkbananads.so", RTLD_NOW | RTLD_LOCAL);
    if (!h) {
        __android_log_print(ANDROID_LOG_WARN, LOG_TAG, "BananaDS isn't available here: %s", dlerror());
        return false;
    }
    bool ok = true;
    auto sym = [&](const char* n) {
        void* p = dlsym(h, n);
        if (!p) {
            __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, "BananaDS: no %s", n);
            ok = false;
        }
        return p;
    };
#define PK_NDSB_SYM(ret, name, params, args) fns.name = (ret(*) params) sym("pk_ndsb_" #name);
    PK_NDS_CORE_CALLS(PK_NDSB_SYM)
#undef PK_NDSB_SYM
    fns.init = (bool (*)(const char*, const char*, int)) sym("pk_ndsb_init");
    fns.deinit = (void (*)(void)) sym("pk_ndsb_deinit");
    fns.active = (bool (*)(void)) sym("pk_ndsb_active");
    fns.set_wild_rates = (void (*)(const int32_t*, int)) sym("pk_ndsb_set_wild_rates");
    fns.main_first = (void (*)(bool)) sym("pk_ndsb_main_first");
    fns.set_kit_port = (void (*)(int, const char*, int, const uint32_t*, int)) sym("pk_ndsb_set_kit_port");
    fns.set_kit_arm9 = (void (*)(uint32_t, uint32_t)) sym("pk_ndsb_set_kit_arm9");
    fns.set_window = (void (*)(ANativeWindow*)) sym("pk_ndsb_set_window");
    fns.set_language = (void (*)(int)) sym("pk_ndsb_set_language");
    fns.set_hm_owned = (void (*)(uint32_t)) sym("pk_ndsb_set_hm_owned");
    if (!ok) {
        dlclose(h);
        fns = Fns {};
        return false;
    }
    loaded = true;
    fns.main_first(mainFirst);
    if (ratesSet) fns.set_wild_rates(rates.data(), (int) rates.size() / 3);
    if (kitPort.base) fns.set_kit_port(kitPort.base, kitPort.code, kitPort.revision, kitPort.words.data(), (int) kitPort.words.size());
    if (kitArm9) fns.set_kit_arm9(kitArm9, kitArm9Offset);
    fns.set_language(language);
    fns.set_hm_owned(hmOwned);
    if (windowSet) fns.set_window(window);   // (its reference goes with it)
    window = nullptr;
    windowSet = false;
    return true;
}

} // namespace

extern "C" {

bool pk_ndsb_init(const char* romPath, const char* savePath, int sampleRate)
{
    return load() && fns.init(romPath, savePath, sampleRate);
}

void pk_ndsb_deinit(void)
{
    if (loaded) fns.deinit();
}

bool pk_ndsb_active(void) { return loaded && fns.active(); }

void pk_ndsb_main_first(bool on)
{
    mainFirst = on;
    if (loaded) fns.main_first(on);
}

void pk_ndsb_set_wild_rates(const int32_t* triples, int n)
{
    if (loaded) {
        fns.set_wild_rates(triples, n);
        return;
    }
    rates.assign(triples, triples + (n > 0 ? n * 3 : 0));
    ratesSet = true;
}

void pk_ndsb_set_kit_port(int base, const char* code, int revision, const uint32_t* words, int count)
{
    {
        std::lock_guard<std::mutex> l(lock);
        kitPort.base = base && code && words ? base : 0;
        if (kitPort.base) {
            memcpy(kitPort.code, code, 4);
            kitPort.revision = revision;
            kitPort.words.assign(words, words + (count > 0 ? count : 0));
        }
        if (!loaded) return;
    }
    fns.set_kit_port(base, code, revision, words, count);
}

void pk_ndsb_set_kit_arm9(uint32_t size, uint32_t offset)
{
    {
        std::lock_guard<std::mutex> l(lock);
        kitArm9 = size;
        kitArm9Offset = offset;
        if (!loaded) return;
    }
    fns.set_kit_arm9(size, offset);
}

void pk_ndsb_set_language(int lang)
{
    {
        std::lock_guard<std::mutex> l(lock);
        language = lang;
        if (!loaded) return;
    }
    fns.set_language(lang);
}

void pk_ndsb_set_hm_owned(uint32_t mask)
{
    {
        std::lock_guard<std::mutex> l(lock);
        hmOwned = mask;
        if (!loaded) return;
    }
    fns.set_hm_owned(mask);
}

void pk_ndsb_set_window(ANativeWindow* w)
{
    {
        std::lock_guard<std::mutex> l(lock);
        if (!loaded) {
            if (window) ANativeWindow_release(window);
            window = w;
            windowSet = true;
            return;
        }
    }
    fns.set_window(w);
}

// The rest are called only while BananaDS is the core that's up (pk_nds_core.cpp), so loaded.
#define PK_NDSB_FWD(ret, name, params, args) ret pk_ndsb_##name params { return fns.name args; }
PK_NDS_CORE_CALLS(PK_NDSB_FWD)
#undef PK_NDSB_FWD

} // extern "C"
