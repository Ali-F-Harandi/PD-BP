// GPL-3.0. A running 3DS Pokemon game's memory as the desktop companion reads it: the app's Gen6Reader, and the parts of
// N3dsSession that follow the game (its scene, its battle, the field camera, AUTO REFILL), in
// app/src/main/kotlin/com/pokedaisy/app/n3ds - keep in sync. No Azahar here: the host gives it the memory.
#pragma once
#include "cart.h"
#include "../dsperate/companion.h"
#include <functional>
#include <optional>
extern "C" {
#include "pd_snapshot.h"
}

// The game process's memory. A read is whole or not at all.
struct N3dsMemory {
    std::function<bool(uint32_t address, void* out, size_t n)> read;
    std::function<bool(uint32_t address, const void* data, size_t n)> write;
};

// What the game's two screens show, for where the touch screen goes (Gen6Reader.Scene).
enum class N3dsScene {
    Field,  // the touch screen its own (PSS): nothing to touch there that buttons can't do
    Menu,   // the X menu, on the touch screen alone, the top screen still the field
    Screen, // a screen of its own (party, bag...): both screens matter
    Battle, // the app's strip for its commands, the game's bag / party floating in
};

struct N3dsConfig;
const N3dsConfig* n3ds_config(N3dsTitle title, uint64_t titleId);

struct N3dsMon : DsMon {
    int form = 0, ability = 0;
    uint32_t pid = 0;
};
struct N3dsBattleMove { int id = 0, pp = 0, maxPp = 0; };
struct N3dsBattleMon {
    int species = 0, level = 0, hp = 0, maxHp = 0;
    std::array<N3dsBattleMove, 4> moves {};
    uint32_t source = 0, battle = 0; // the record's Pokemon object, and its word into the battle's table of parties
    bool hasStats = false;
    std::array<int, 5> stats {};     // Attack, Defense, Speed, Sp. Atk, Sp. Def
    std::array<int, 7> stages {};    // the same, then accuracy and evasion (-6..+6)
    bool operator==(const N3dsBattleMon&) const = default;
};

class N3dsReader {
public:
    N3dsReader(const N3dsCart& cart, N3dsMemory memory);
    bool known() const { return config != nullptr; }

    // The fast read, about ten times a second: the scene, whether the game holds the player, the battle. True when the
    // scene or the battle's state changed. [sinceX] is the time since the player pressed X.
    bool tick(int64_t nowMs, int64_t sinceX);
    // The full read, about once a second: party, bag, place, trainer, Pokedex; the boxes every fifth. False before a save.
    bool sample(DsCompanion& out);
    // The battle with the last sample's party, as the shared views and the strip take it.
    void battle_snapshot(const DsCompanion& live, pd_snapshot& out) const;
    void reset(); // after a state load or a restart

    N3dsScene scene = N3dsScene::Field;
    bool fieldHeld = false; // the game's text box may be up
    bool onField = false;   // its field module is loaded (not the title's default Field)
    pd_battle_state battleInput = PD_BATTLE_NONE;
    bool inBattle = false;
    std::optional<N3dsBattleMon> player, foe;
    // The foe's side from the battle's own objects; empty until they hold up.
    std::vector<N3dsMon> foeTeam;
    int foeActive = -1;
    int wild() const; // 1 wild, 0 a trainer's, -1 not known
    bool reads_foe() const;

    int language = 0; // the save's (MyStatus), 0 before one is loaded
    int zone = -1;
    bool champion = false;
    std::vector<N3dsMon> party;
    // Sun / Moon's player on the island's picture (256 x 256), the last outdoor spot kept indoors; island 0 = none.
    int island = 0;
    float islandX = 0, islandY = 0;

    // AUTO REFILL: another [item] ([steps] steps) on top of the spray working, one taken from the bag.
    bool refill(int item, int steps);
    bool has_refill() const;

    // The party screen's place (1-5) of [key] (a party Pokemon's encryption constant), -1 when it isn't there.
    int switch_slot(uint32_t key) const;
    bool can_switch() const;

    // The field camera: [zoom] times the game's distance, [lookX] / [lookY] the right stick (-1..1), [dt] seconds. Gives
    // back how far the circle pad has to be turned with it (degrees).
    float camera(float zoom, float lookX, float lookY, float dt);
    void camera_restore(); // the game's own, before a state is saved
    bool has_camera() const;

private:
    bool words(uint32_t at, uint32_t& out) const;
    uint32_t chained(uint32_t root, const std::vector<int>& path) const;
    std::vector<std::string> modules() const;
    std::optional<N3dsScene> scene_of(const std::vector<std::string>& names) const;
    bool field_held() const;
    void read_battle(bool battleModule);
    void read_battlers(uint32_t playerAt, uint32_t foeAt);
    std::optional<N3dsBattleMon> battle_mon(const uint8_t* rec) const;
    uint32_t find_battle_ui();
    std::optional<N3dsMon> param_mon(uint32_t param) const;
    void read_foe_side();
    void read_party_order();
    void read_boxes(DsCompanion& out);
    uint32_t camera_setup() const;

    const N3dsCart& cart;
    N3dsMemory memory;
    const N3dsConfig* config = nullptr;
    int64_t now = 0;

    // The scene: a change counts once two reads in a row agree.
    std::optional<N3dsScene> seen;
    int streak = 0, freeReads = 0;
    int64_t sinceXPress = 1 << 30;

    uint32_t battleUiAt = 0;
    bool battleUiSure = false;
    int64_t battleUiSearched = -100000;
    uint32_t foeSource = 0;
    int foeSpecies = 0, foeLevel = 0;
    std::vector<uint32_t> partyOrder;
    uint32_t partyOut = 0;
    uint32_t trainerId = 0; // public and secret
    bool trainerRead = false;

    int samples = 0;
    uint32_t boxSum = 0;
    std::vector<DsBox> boxes;

    uint32_t camSetup = 0;
    float camResolved = 1.0f;
    std::array<float, 3> camBase {}, camWritten {};
    bool camBased = false, camOurs = false;
    float camShown = 1.0f, yawOff = 0, pitchOff = 0;
    int camZone = -1;
};

// A Pokemon's record (0x104 bytes; 0xE8 with [stored]) decoded; nothing for an empty slot or a wrong checksum.
std::optional<N3dsMon> n3ds_decode(const uint8_t* raw, bool stored);
// Where a world position sits on its island's 256 x 256 picture (SmTownMap.spot).
void n3ds_island_spot(float x, float z, float& px, float& py);
