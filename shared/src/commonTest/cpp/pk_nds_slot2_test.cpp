// A GBA game in the DS's Slot 2 (pk_nds_slot2.h): when its save is handed over. Given HeartGold (USA), a COPY of a save with
// the National Dex, an English Gen 3 game and its save (16 or more in Box 1, the first six with no HM move), the game's own
// migration too: pk_nds_slot2_test ROM SAVE GBA_ROM GBA_SAVE. PK_NDS_CORE picks the DS core where a build has more than one.
#include "pk_nds.h"
#include "pk_nds_slot2.h"

#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#define CHECK(expr) do { if (!(expr)) { \
    std::fprintf(stderr, "FAIL %s:%d: %s\n", __FILE__, __LINE__, #expr); \
    return EXIT_FAILURE; \
} } while (0)

using Bytes = std::vector<uint8_t>;

static int handover()
{
    pk::nds::Slot2Save s;
    for (int i = 0; i < 200; i++) s.frame();
    CHECK(!s.ready() && !s.settling());   // nothing written: nothing to store
    s.wrote();
    CHECK(s.settling() && !s.ready());
    for (int i = 0; i < pk::nds::Slot2Save::QUIET_FRAMES - 1; i++) s.frame();
    CHECK(!s.ready());
    s.wrote();   // still at it: from the start again
    for (int i = 0; i < pk::nds::Slot2Save::QUIET_FRAMES - 1; i++) s.frame();
    CHECK(!s.ready() && s.settling());
    s.frame();
    CHECK(s.ready() && !s.settling());
    s.taken();
    CHECK(!s.ready() && !s.settling());   // once
    return EXIT_SUCCESS;
}

static Bytes file(const std::string& path)
{
    Bytes out;
    if (FILE* f = fopen(path.c_str(), "rb")) {
        uint8_t b[65536];
        for (size_t n; (n = fread(b, 1, sizeof(b), f)) > 0;) out.insert(out.end(), b, b + n);
        fclose(f);
    }
    return out;
}

static Bytes given(256 * 1024);   // what pk_nds_slot2_save handed over last
static int times = 0;             // ...and how often
static bool dsFirst = true;       // the DS save was on the disk before it, every time
static std::string dsSave;
static Bytes dsBefore;

static void run(int frames, uint32_t keys = 0)
{
    pk_nds_set_keys(keys);
    for (int i = 0; i < frames; i++) {
        pk_nds_run_frame();
        if (const size_t n = pk_nds_slot2_save(given.data(), given.size())) {
            times++;
            printf("handed over: %zu bytes\n", n);
            if (file(dsSave) == dsBefore) dsFirst = false;
        }
    }
    pk_nds_set_keys(0);
}

static void press(uint32_t keys, int then) { run(6, keys); run(then); }
static void tap(int x, int y, int then) { pk_nds_touch(true, x, y); run(6); pk_nds_touch(false, x, y); run(then); }

static bool holds(const Bytes& in, const uint8_t* what, size_t len) { return std::search(in.begin(), in.end(), what, what + len) != in.end(); }

static int migration(const char* rom, const char* save, const char* gbaRom, const char* gbaSave)
{
#ifdef PK_NDS_MULTI_CORE
    if (const char* which = std::getenv("PK_NDS_CORE")) pk_nds_set_core(std::atoi(which));
#endif
    constexpr uint32_t A = 1, START = 8, DOWN = 128;
    const Bytes cart = file(gbaRom), was = file(gbaSave);
    dsSave = save;
    dsBefore = file(save);
    CHECK(!cart.empty() && was.size() >= 0x20000 && !dsBefore.empty());
    pk_nds_set_slot2(cart.data(), cart.size(), was.data(), 0x20000);
    CHECK(pk_nds_init(rom, save, 48000) && pk_nds_slot2_in());
    run(600);
    for (int i = 0; i < 3; i++) press(START, 110);
    for (int i = 0; i < 4; i++) press(DOWN, 40);
    press(A, 200);        // MIGRATE FROM ...
    tap(224, 72, 300);    // YES
    const std::string old = std::string(save) + ".before";
    for (int i = 0; i < 10; i++) { press(A, 60); tap(224, 72, 100); }   // its warnings, to the boxes (the tap is YES, then a Pokemon there)
    CHECK(pk_nds_save_state(old.c_str()));
    for (const auto& at : {std::pair {27, 46}, {67, 46}, {107, 46}, {148, 46}, {188, 46}, {27, 68}, {67, 68}, {148, 68}}) tap(at.first, at.second, 60);
    CHECK(times == 0);
    for (int i = 0; i < 12 && !times; i++) tap(224, 72, 150);   // YES, YES, and it saves
    CHECK(times == 1 && dsFirst);
    CHECK(file(gbaSave) == was);   // the file is the host's
    CHECK(memcmp(given.data(), was.data(), 0x20000) != 0);
    const Bytes now(given.begin(), given.begin() + 0x20000);

    // A state from before it: the DS game as it was, the GBA game's save as it is now.
    const uint8_t* changed = nullptr;   // a sector only the migration's save has (most only move from one slot to the other)
    for (size_t at = 0; at < 0x20000 && !changed; at += 0x1000)
        if (!holds(was, now.data() + at, 0xF80)) changed = now.data() + at;
    CHECK(changed);
    const std::string after = std::string(save) + ".after";
    CHECK(!holds(file(old), changed, 0xF80));
    CHECK(pk_nds_load_state(old.c_str()));
    run(120);
    CHECK(times == 1);             // a load is no write
    CHECK(pk_nds_save_state(after.c_str()));
    CHECK(holds(file(after), changed, 0xF80));

    // The same state with the slot empty: it loads, and there's no cart.
    CHECK(pk_nds_init(rom, save, 48000) && !pk_nds_slot2_in());
    CHECK(pk_nds_load_state(old.c_str()));
    run(120);
    CHECK(!pk_nds_slot2_in() && times == 1);
    pk_nds_deinit();
    remove(old.c_str());
    remove(after.c_str());
    if (FILE* f = fopen((std::string(save) + ".gba").c_str(), "wb")) {   // for a look at it
        fwrite(now.data(), 1, now.size(), f);
        fclose(f);
    }
    printf("migrated on core %s\n", std::getenv("PK_NDS_CORE") ? std::getenv("PK_NDS_CORE") : "0");
    return EXIT_SUCCESS;
}

int main(int argc, char** argv)
{
    if (handover() != EXIT_SUCCESS) return EXIT_FAILURE;
    if (argc >= 5) return migration(argv[1], argv[2], argv[3], argv[4]);
    return EXIT_SUCCESS;
}
