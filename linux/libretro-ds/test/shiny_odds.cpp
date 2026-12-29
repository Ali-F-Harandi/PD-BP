// SHINY ODDS on the DS (shiny_odds.cpp) over the app's own fixtures (DsShinyOddsTest): RAM dumps of a wild battle in the
// frames between its setup being handed over and the parties being copied. Arguments: Platinum's, HeartGold's and Black
// 2's *_shiny_window/mainram.bin.
#include "shiny_odds.h"
#include "../../dsperate/companion.h"
#include <cassert>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <vector>

namespace {

uint32_t u32(const std::vector<uint8_t>& ram, uint32_t addr) {
  uint32_t v;
  std::memcpy(&v, ram.data() + (addr - 0x02000000u), 4);
  return v;
}

// The foe's record, as the app's test finds it.
uint32_t foe(const std::vector<uint8_t>& ram, const DsShinyTarget& t) {
  if (t.gen5) {
    const uint32_t proc = u32(ram, u32(ram, u32(ram, t.systemPtr) + 8) + 8);
    return u32(ram, u32(ram, proc + 0x10) + 0x28) + 8;
  }
  const uint32_t child = u32(ram, u32(ram, u32(ram, t.systemPtr)) + 4);
  return u32(ram, u32(ram, child + 0x18) + 8) + 8;
}

void check(const char* path, const DsShinyTarget& t) {
  std::ifstream f(path, std::ios::binary);
  std::vector<uint8_t> ram {std::istreambuf_iterator<char>(f), {}};
  assert(ram.size() == 4u << 20);
  const uint32_t at = foe(ram, t) - 0x02000000u;
  const size_t size = t.gen5 ? 220 : 236;
  const std::vector<uint8_t> before(ram.begin() + at, ram.begin() + at + size);
  const int was = ds_shiny_value(before.data());
  assert(was >= 8);
  std::mt19937 random(3);
  uint64_t seen[2] = {~0ull, ~0ull};
  // The game's own odds change nothing.
  assert(ds_shiny_roll(ram.data(), ram.size(), t, 8192, seen, random) == 0);
  assert(std::memcmp(ram.data() + at, before.data(), size) == 0);
  // 1 in 1: made shiny, once.
  assert(ds_shiny_roll(ram.data(), ram.size(), t, 1, seen, random) == 1);
  const uint8_t* after = ram.data() + at;
  const int now = ds_shiny_value(after);
  assert(now >= 0 && now < 8);
  // And the companion reads what the game draws: SHINY ALERT looks at DsMon::shiny (it never fired while the OT ID was read
  // from another word).
  const DsGame game = t.gen5 ? DsGame::Black2 : t.systemPtr == 0x021C07DC ? DsGame::Platinum : DsGame::Johto;
  DsMon plain, made;
  assert(ds_decode_mon(before.data(), size, plain, game) && !plain.shiny);
  assert(ds_decode_mon(after, size, made, game) && made.shiny);
  uint32_t oldP, newP;
  std::memcpy(&oldP, before.data(), 4);
  std::memcpy(&newP, after, 4);
  assert(oldP % 25 == newP % 25);               // nature
  assert((oldP & 0xFF) == (newP & 0xFF));       // gender, ability bit
  if (t.gen5) assert((oldP & 0x80010000u) == (newP & 0x80010000u));
  assert(std::memcmp(before.data() + 4, after + 4, 4) == 0); // flags and checksum: the blocks' contents are the same
  assert(ds_shiny_roll(ram.data(), ram.size(), t, 1, seen, random) == 0); // looked at once
  // A window that isn't one (another proc / child): nothing happens.
  std::vector<uint8_t> blank(4u << 20);
  uint64_t fresh[2] = {~0ull, ~0ull};
  assert(ds_shiny_roll(blank.data(), blank.size(), t, 1, fresh, random) == 0);
  std::printf("%s: shiny value %d -> %d\n", path, was, now);
}

}  // namespace

int main(int argc, char** argv) {
  assert(argc == 4);
  check(argv[1], DsShinyTarget {false, 0x021C07DC, 0x020EA358, 0, 0});  // Platinum (USA, rev 1)
  check(argv[2], DsShinyTarget {false, 0x021D4158, 0x020FA484, 0, 0});  // HeartGold (USA)
  check(argv[3], DsShinyTarget {true, 0x021410F4, 0, 0, 167});          // Black 2 (USA, Europe)
  std::puts("PASS DS shiny odds");
  return 0;
}
