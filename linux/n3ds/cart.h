// GPL-3.0. What the desktop companion reads from a 3DS Pokemon cart, the player's own decrypted file (never bundled): the
// app's Gen6Text / Gen6Personal / Gen6Moves / Gen6Dex / Gen6Wild / Gen6Icons / Gen6TownMap / SmTownMap / Gen6Trainers /
// Gen6Code (app/src/main/kotlin/com/pokedaisy/app/n3ds), keep in sync. No Azahar here: linux/n3ds/test.cpp runs it alone.
#pragma once
#include <array>
#include <cstdint>
#include <cstdio>
#include <map>
#include <memory>
#include <string>
#include <utility>
#include <vector>

enum class N3dsFamily { XY, ORAS, SM };

// The carts the app plays (N3dsCart.kt's KINDS).
enum class N3dsTitle { None, X, Y, OmegaRuby, AlphaSapphire, Sun, Moon, UltraSun, UltraMoon };

using N3dsBytes = std::vector<uint8_t>;

// Where a cart keeps it (N3dsLayout.kt).
struct N3dsLayout {
    N3dsFamily family;
    bool ultra;
    int textFirst;          // the number after "a/0/7/" or "a/0/3/"
    const char* textPrefix;
    std::array<int, 11> textArchives; // by the save's language (0 = none)
    int speciesFile, movesFile, itemsFile, abilitiesFile, naturesFile, placesFile;
    const char* movesPath;
    bool movesPacked;
    const char* personalPath;
    const char* levelUpPath;
    const char* evolutionPath;
    const char* zonesPath;
    int zoneRecordsFile, zoneRecord, zonePlaceMask;
    const char* iconPath;
    const char* itemIconPath;
    int maxSpecies;
    int itemDescriptionsFile, categoriesFile, dexTextFile;
    const char* townMapPath;
};

struct N3dsMove { int type = 0, category = 0, power = 0, accuracy = 0, pp = 0, priority = 0; };
struct N3dsPersonal {
    std::array<int, 6> stats {}; // HP, Attack, Defense, Speed, Sp. Atk, Sp. Def
    int type1 = 0, type2 = 0, growth = 0;
    std::array<int, 3> abilities {};
    int formStats = 0, formCount = 0;
    std::array<uint8_t, 16> machines {};
    int heightCm = 0, weightHg = 0, catchRate = 0, genderRatio = 255, eggGroup1 = 0, eggGroup2 = 0, friendship = 70;
};
struct N3dsLevelMove { int level, move; };
struct N3dsEvolution { int method, argument, species, form, level; };
struct N3dsWildSlot { int species, form, low, high, percent; };
struct N3dsWildTable { const char* method; std::vector<N3dsWildSlot> slots; };
struct N3dsPicture { int w = 0, h = 0; std::vector<uint32_t> argb; };
struct N3dsSpot { float x, y, w, h; };
struct N3dsPlace { std::string name; float x, y, w, h; };
struct N3dsBossMon { int species, form, level, item; std::vector<int> moves; };
struct N3dsBoss { int id; std::string name; std::vector<N3dsBossMon> team; };

class N3dsRomFs {
public:
    ~N3dsRomFs();
    bool open(const std::string& path);
    bool read(const char* path, N3dsBytes& out) const;
    // One file of the GARC at [path], without reading the rest (Sun / Moon's encounters are 348 MB).
    bool garc_file(const char* path, int index, N3dsBytes& out) const;
    bool exe(const char* name, N3dsBytes& out) const;
    uint64_t title = 0;
    uint64_t size = 0;
    bool decrypted = false;

private:
    bool read_at(uint64_t at, size_t n, N3dsBytes& out) const;
    bool find(const char* path, uint64_t& at, uint64_t& size) const;
    std::FILE* file = nullptr;
    N3dsBytes dirs, files;
    uint64_t data = 0, exefs = 0;
};

// The types by their Gen 6 numbers (Fairy 17), as the companion names them.
extern const char* const n3ds_type_names[18];
// How hard a move of type [atk] hits [def1] / [def2], in percent.
int n3ds_type_pct(int atk, int def1, int def2);

class N3dsCart {
public:
    // Opens and reads everything but the pictures; false when it isn't a cart the companion knows (encrypted, another game).
    // [saveTables]: what the save tools need and no more (save_cart.cpp), without the places, maps and trainers.
    bool open(const std::string& path, bool saveTables = false);
    // The names in the save's language (MyStatus +0x2D); English to start with.
    void set_language(int language);
    // The species icons as 32 x 32 ARGB pictures by species, the egg at [egg_icon()]; the item icons by item.
    std::vector<std::vector<uint32_t>> species_icons() const;
    std::vector<std::vector<uint32_t>> item_icons() const;
    int egg_icon() const { return int(records.size()); }
    // The companion's id for a species in a form: the form's own personal record (its types, stats, abilities) where it has
    // one, past the last species; else the species. species() names both.
    int shown_id(int species, int form) const;
    int plain_id(int shown) const { return shown > layout->maxSpecies && size_t(shown) < formOf.size() ? formOf[size_t(shown)].first : shown; }

    const char* species(int id) const { return line(speciesNames, plain_id(id)); }
    const char* move(int id) const { return line(moveNames, id); }
    const char* item(int id) const; // a TM's / HM's with its move: "TM06 Toxic"
    const char* ability(int id) const { return line(abilityNames, id); }
    const char* place(int zone) const;
    std::string item_description(int id) const { return flowed(itemDescriptions, id); }
    std::string move_description(int id) const { return flowed(moveDescriptions, id); }
    std::string category(int id) const { return flowed(categories, id); }
    std::string dex_text(int id) const { return flowed(dexTexts, id); }
    // The personal record of [species] in [form].
    const N3dsPersonal* personal(int species, int form = 0) const;
    const N3dsMove* move_data(int id) const { return id > 0 && size_t(id) < moves.size() ? &moves[id] : nullptr; }
    const std::vector<N3dsWildTable>& wild(int zone) const;
    // An evolution's requirement in the DEX page's words.
    std::string how(const N3dsEvolution&) const;
    // The gyms not beaten (one) or the League's five: GUIDE > NEXT BOSS. Empty for Sun / Moon.
    std::vector<N3dsBoss> bosses_ahead(int badges) const;
    bool has_bosses() const { return !trainers.empty(); }
    static std::string machine_label(int index);
    static int machine_item(int index);

    N3dsTitle title = N3dsTitle::None;
    uint64_t titleId = 0;
    const N3dsLayout* layout = nullptr;
    std::string path;
    int language = 2;
    std::vector<N3dsMove> moves;
    std::vector<N3dsPersonal> records;
    std::vector<std::vector<N3dsLevelMove>> levelUp;
    std::vector<std::vector<N3dsEvolution>> evolutions;
    std::vector<int> zonePlaces;       // a zone's line of the place names
    std::vector<std::vector<N3dsWildTable>> wilds;
    std::vector<int> machines;         // a machine's move: 0 = TM01
    std::vector<int> itemPockets;      // [saveTables]: an item's bag pocket, the cart's own number (Gen6Items.pocket), -1 = none
    std::vector<std::pair<int, int>> dexForms; // the species whose forms the Pokedex keeps, in its order, and how many (Gen6Code)
    const std::vector<std::string>& species_lines() const { return speciesNames; }
    const std::vector<std::string>& move_lines() const { return moveNames; }
    const std::vector<std::string>& item_lines() const { return itemNames; }
    const std::vector<std::string>& ability_lines() const { return abilityNames; }
    // The map: one picture (X / Y, Omega Ruby / Alpha Sapphire) with each zone's spot, or Sun / Moon's four islands.
    N3dsPicture mapPicture, pin, girlPin;
    std::map<int, N3dsSpot> spots;
    std::array<N3dsPicture, 4> islands;
    std::vector<int> zoneIsland;       // Sun / Moon: 1..4, 0 = none
    std::vector<uint8_t> zoneOutdoor;
    std::vector<std::pair<float, float>> zoneArrival;

private:
    const char* line(const std::vector<std::string>& lines, int id) const;
    static std::string flowed(const std::vector<std::string>& lines, int id);
    void read_map(const N3dsRomFs&, const std::vector<N3dsBytes>& zoneFiles);
    void read_islands(const N3dsRomFs&, const std::vector<N3dsBytes>& zoneFiles);
    void read_wild(const N3dsRomFs&, const std::vector<N3dsBytes>& zoneFiles);
    void read_trainers(const N3dsRomFs&);
    void read_code(const N3dsRomFs&);
    int itemIconFiles = 0;
    std::vector<std::pair<int, int>> formOf; // by record: the species and form it is, (0, 0) for a plain species
    std::vector<int> itemPictures;
    std::map<int, std::vector<N3dsBossMon>> trainers;
    std::vector<std::string> speciesNames, moveNames, itemNames, abilityNames, placeNames, categories, itemDescriptions,
        moveDescriptions, dexTexts, trainerNames, machineNames;
};

// Test hooks and shared helpers.
std::vector<N3dsBytes> n3ds_garc(const N3dsBytes& blob);
std::vector<std::string> n3ds_text(const N3dsBytes& file);
N3dsBytes n3ds_lz11(const N3dsBytes& file);       // an LZ11 file unpacked, any other as it is
std::vector<N3dsBytes> n3ds_packed(const N3dsBytes& file);
N3dsTitle n3ds_title(uint64_t titleId);
