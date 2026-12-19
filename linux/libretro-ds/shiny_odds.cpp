#include "shiny_odds.h"
#include <algorithm>
#include <cstring>
#include <vector>

namespace {

constexpr int GEN4_BOX = 0x88, GEN4_MON = 236, GEN5_MON = 220;
// pret's BATTLE_TYPE_* a wild foe is never made shiny in: TRAINER, LINK, TAG, FRONTIER, ROAMER, PAL_PARK, CATCH_TUTORIAL,
// DEBUG (a roaming one is built again from its stored personality at each meeting, so a shiny one that fled came back plain).
constexpr uint32_t GEN4_NOT_WILD = 0x1u | 0x4u | 0x10u | 0x80u | 0x100u | 0x200u | 0x400u | (1u << 31);
const char* const ORDERS[24] = {
    "ABCD", "ABDC", "ACBD", "ACDB", "ADBC", "ADCB", "BACD", "BADC", "BCAD", "BCDA", "BDAC", "BDCA",
    "CABD", "CADB", "CBAD", "CBDA", "CDAB", "CDBA", "DABC", "DACB", "DBAC", "DBCA", "DCAB", "DCBA"};

struct Ram {
  uint8_t* bytes;
  size_t size;
  uint32_t u32(uint32_t addr) const {
    if (addr < 0x02000000u || addr - 0x02000000u + 4 > size) return 0;
    uint32_t v;
    std::memcpy(&v, bytes + (addr - 0x02000000u), 4);
    return v;
  }
};
bool in_main(uint32_t p) { return p >= 0x02000000u && p < 0x02400000u; }
uint16_t rd16(const uint8_t* b, int o) { return uint16_t(b[o] | b[o + 1] << 8); }
uint32_t rd32(const uint8_t* b, int o) { return uint32_t(b[o] | b[o + 1] << 8 | b[o + 2] << 16) | uint32_t(b[o + 3]) << 24; }

// The game's record cipher: each u16 XORed with the top half of an LCG seeded by [seed].
void crypt(uint8_t* p, int n, uint32_t seed) {
  for (int i = 0; i + 1 < n; i += 2) {
    seed = seed * 0x41C64E6Du + 0x6073u;
    const uint16_t k = uint16_t(seed >> 16);
    p[i] ^= uint8_t(k);
    p[i + 1] ^= uint8_t(k >> 8);
  }
}

// The decrypted blocks (in their shuffled order) if the record is encrypted (flags clear) and its checksum holds.
bool blocks_of(const uint8_t* record, uint8_t blocks[0x80]) {
  if (rd16(record, 4) != 0) return false;
  const uint16_t sum = rd16(record, 6);
  std::memcpy(blocks, record + 8, 0x80);
  crypt(blocks, 0x80, sum);
  uint32_t total = 0;
  for (int i = 0; i < 0x80; i += 2) total += rd16(blocks, i);
  return (total & 0xFFFF) == sum;
}

const char* order_of(uint32_t personality) { return ORDERS[((personality >> 13) & 0x1F) % 24]; }
int block_at(const char* order, char block) { return int(std::strchr(order, block) - order) * 32; }

uint32_t unown_letter(uint32_t p) {
  const uint32_t bits = ((p >> 24) & 3) << 6 | ((p >> 16) & 3) << 4 | ((p >> 8) & 3) << 2 | (p & 3);
  return bits % 28;
}

// ShinyOdds.shinyPersonality (national ids): a shiny personality for [otId] that decides what [old] did for [species].
bool shiny_personality(uint32_t old, uint32_t otId, int species, uint32_t keep, std::mt19937& random, uint32_t& out) {
  constexpr int UNOWN = 201, WURMPLE = 265, WURMPLE_FEMALE_BELOW = 127;
  const uint32_t tsv = (otId >> 16) ^ (otId & 0xFFFF);
  const int oldLow = int(old & 0xFF);
  std::vector<uint32_t> found;
  for (int low = 0; low < 256; ++low) {
    if (species == UNOWN ? (low & 3) != (oldLow & 3)
        : species == WURMPLE ? ((low & 1) != (oldLow & 1) || (low < WURMPLE_FEMALE_BELOW) != (oldLow < WURMPLE_FEMALE_BELOW))
        : low != oldLow)
      continue;
    for (int mid = 0; mid < 256; ++mid) {
      const uint32_t lo = uint32_t(mid) << 8 | uint32_t(low);
      for (uint32_t x = 0; x < 8; ++x) {
        const uint32_t p = ((tsv ^ lo ^ x) << 16) | lo;
        if (p % 25 != old % 25 || ((p ^ old) & keep)) continue;
        if (species == UNOWN && unown_letter(p) != unown_letter(old)) continue;
        if (species == WURMPLE && ((p >> 16) % 10 <= 4) != ((old >> 16) % 10 <= 4)) continue;
        found.push_back(p);
      }
    }
  }
  if (found.empty()) return false;
  out = found[std::uniform_int_distribution<size_t>(0, found.size() - 1)(random)];
  return true;
}

// The foe party of a wild battle in its window, or 0 (the readers' own chains: Gen4Battle / Gen5Battle in the app).
uint32_t foe_party(const Ram& ram, const DsShinyTarget& t) {
  const uint32_t sys = ram.u32(t.systemPtr);
  if (!in_main(sys)) return 0;
  if (t.gen5) {
    const uint32_t procSys = ram.u32(sys + 8);
    if (!in_main(procSys)) return 0;
    const uint32_t proc = ram.u32(procSys + 8);
    if (!in_main(proc) || ram.u32(proc + 4) != t.battleOverlay) return 0;
    if (ram.u32(proc + 0x14) != 0) return 0;  // the main module made: too late
    const uint32_t param = ram.u32(proc + 0x10);
    if (!in_main(param) || ram.u32(param) != 0) return 0;  // competitor 0: a wild Pokémon
    const uint32_t party = ram.u32(param + 0x28);
    return in_main(party) ? party : 0;
  }
  const uint32_t pm = ram.u32(sys + t.offProcessManager);
  if (!in_main(pm)) return 0;
  const uint32_t child = ram.u32(pm + 4);
  if (!in_main(child) || ram.u32(child) != ram.u32(t.battleTemplate)) return 0;
  if (ram.u32(child + 0x1C) != 0) return 0;  // the BattleSystem made: too late
  const uint32_t setup = ram.u32(child + 0x18);
  if (!in_main(setup) || (ram.u32(setup) & GEN4_NOT_WILD)) return 0;
  const uint32_t party = ram.u32(setup + 8);
  return in_main(party) ? party : 0;
}

}  // namespace

int ds_shiny_value(const uint8_t* record) {
  uint8_t blocks[0x80];
  if (!blocks_of(record, blocks)) return -1;
  const uint32_t personality = rd32(record, 0);
  const uint32_t otId = rd32(blocks, block_at(order_of(personality), 'A') + 4);
  return int((otId >> 16) ^ (otId & 0xFFFF) ^ (personality >> 16) ^ (personality & 0xFFFF));
}

int ds_shiny_roll(uint8_t* bytes, size_t size, const DsShinyTarget& target, int odds, uint64_t seen[2], std::mt19937& random) {
  const Ram ram {bytes, size};
  const double base = 8.0 / 65536.0;
  if (odds <= 0 || odds >= 8192) return 0;
  const double chance = std::clamp((1.0 / odds - base) / (1.0 - base), 0.0, 1.0);
  const uint32_t party = foe_party(ram, target);
  if (!party) return 0;
  const int recordSize = target.gen5 ? GEN5_MON : GEN4_MON;
  const int count = int(std::min<uint32_t>(ram.u32(party + 4), 2));
  int changed = 0;
  for (int slot = 0; slot < count; ++slot) {
    const uint32_t at = party + 8 + uint32_t(slot) * uint32_t(recordSize);
    if (at - 0x02000000u + uint32_t(recordSize) > size) break;
    uint8_t* record = bytes + (at - 0x02000000u);
    const uint64_t key = uint64_t(rd32(record, 0)) | uint64_t(rd16(record, 6)) << 32;
    if (key == seen[slot]) continue;
    uint8_t blocks[0x80];
    if (!blocks_of(record, blocks)) continue;  // decrypted in place right now: looked at again next frame
    const uint32_t personality = rd32(record, 0);
    const char* order = order_of(personality);
    const int a = block_at(order, 'A'), b = block_at(order, 'B');
    const int species = rd16(blocks, a);
    if (!species) continue;
    seen[slot] = key;
    const uint32_t otId = rd32(blocks, a + 4);
    const bool egg = (rd32(blocks, b + 0x10) >> 30) & 1;
    const uint32_t value = (otId >> 16) ^ (otId & 0xFFFF) ^ (personality >> 16) ^ (personality & 0xFFFF);
    if (egg || value < 8) continue;
    if (std::uniform_real_distribution<double>(0, 1)(random) >= chance) continue;
    uint32_t shiny;
    if (!shiny_personality(personality, otId, species, target.gen5 ? (1u << 16 | 1u << 31) : 0, random, shiny)) continue;
    // gen4WithPersonality: the blocks into the new personality's order, encrypted again under the same checksum (their
    // contents don't change); the party fields encrypted again under the new personality.
    const char* newOrder = order_of(shiny);
    uint8_t shuffled[0x80];
    for (int i = 0; i < 4; ++i) std::memcpy(shuffled + i * 32, blocks + block_at(order, newOrder[i]), 32);
    crypt(shuffled, 0x80, rd16(record, 6));
    std::vector<uint8_t> fields(record + GEN4_BOX, record + recordSize);
    crypt(fields.data(), int(fields.size()), personality);
    crypt(fields.data(), int(fields.size()), shiny);
    for (int i = 0; i < 4; ++i) record[i] = uint8_t(shiny >> (8 * i));
    std::memcpy(record + 8, shuffled, 0x80);
    std::memcpy(record + GEN4_BOX, fields.data(), fields.size());
    seen[slot] = uint64_t(shiny) | (key & 0xFFFF00000000ull);
    ++changed;
  }
  return changed;
}
