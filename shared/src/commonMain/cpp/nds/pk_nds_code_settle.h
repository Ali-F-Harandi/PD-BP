// When the DS game's own code may be changed: once it's unpacked, never while it is being unpacked.
//
// The games unpack an overlay in place, from its end down, and copy bytes from up to 4 KB above the place they are
// writing. A frame can end in the middle of that. The code we look for is already there then, but a hook written into it
// is copied on into the functions still to come: White's field loaded with four pieces of NO HMS NEEDED's hook in other
// functions and died on a white screen at 02275950 (2026-12-17, two players' reports; the same shape on White 2).
//
// So the code around a place must have stood unchanged for SETTLE_FRAMES frames before it's changed: the stretch that
// could still copy from it, and the place itself. Costs nothing once a change is in.
#pragma once

#include <cstdint>

namespace pk_nds_settle {

constexpr uint32_t REACH = 0x1010;       // how far above itself the unpacker copies from (a 12-bit distance + 3), rounded up
constexpr int SETTLE_FRAMES = 3;

struct Entry { uint32_t site, hash; int frames; };
inline Entry entries[16] = {};
inline unsigned nextOut = 0;

inline Entry& entryOf(uint32_t site)
{
    for (Entry& e : entries) if (e.site == site) return e;
    for (Entry& e : entries) if (!e.site) { e = {site, 0, 0}; return e; }
    // Full of the games played before: the oldest goes. In turn, never by the address: two of this game's places sharing
    // one would push each other out every frame and neither would ever settle (a game has about ten, the list holds 16).
    Entry& e = entries[nextOut++ % 16];
    e = {site, 0, 0};
    return e;
}

/** The game's code at [site] isn't there (or is ours already): the next time it shows up the wait starts over. */
inline void forget(uint32_t site) { entryOf(site).frames = 0; }

/** Once a frame while the game's own code stands at [site] (its [len] bytes) and wants changing: true when it has
 * settled. [read32] reads main RAM. */
template <typename Read32>
bool settled(uint32_t site, uint32_t len, Read32 read32)
{
    uint32_t from = (site & ~3u) - REACH;
    if (from < 0x02000000u) from = 0x02000000u;
    uint32_t hash = 2166136261u;
    for (uint32_t a = from; a < site + len; a += 4) hash = (hash ^ read32(a)) * 16777619u;
    Entry& e = entryOf(site);
    if (!e.frames || e.hash != hash) e = {site, hash, 1};
    else if (e.frames < SETTLE_FRAMES) e.frames++;
    return e.frames >= SETTLE_FRAMES;   // stays so until [forget]: a game's places settle at different times
}

}  // namespace pk_nds_settle
