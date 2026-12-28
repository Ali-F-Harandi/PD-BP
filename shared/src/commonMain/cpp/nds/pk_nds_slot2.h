// A GBA game in the DS's Slot 2 (pk_nds_set_slot2): the Gen 4 games read its header for their dual-slot Pokemon and its
// save to migrate six of them (Pal Park), which they take out of it. The same for the three cores.
//
// The GBA save is never written to its file from here: the cart holds a copy, and what the game wrote is handed to the
// host (pk_nds_slot2_save), which stores it by the app's rules (a backup, the file unchanged, read back). Handed over
// only once the game has left the cart alone for a second and its own save is on the disk: a migration writes both, the
// GBA's half way through the DS's, and stored the other way round a crash in between would lose the six.
#pragma once

#include <cstdint>
#include <vector>

namespace pk::nds {

class Slot2Save {
public:
    static constexpr int QUIET_FRAMES = 60;

    void wrote() { waiting = true; quiet = 0; }
    void frame() { if (waiting && quiet < QUIET_FRAMES) ++quiet; }
    // The game is still at it: the core runs on before it stops (pk_nds_finish_save).
    bool settling() const { return waiting && quiet < QUIET_FRAMES; }
    bool ready() const { return waiting && quiet >= QUIET_FRAMES; }
    void taken() { waiting = false; quiet = 0; }

private:
    bool waiting = false;
    int quiet = 0;
};

// melonDS and BananaDS (its fork): a state holds the GBA cart's save as it was then and puts it back. Never here: the six
// a migration took out would be back in the GBA game as well as in the DS one. [slot2Kept] before a load, [slot2Restore]
// after it, with the host's save callback off.
template <class Nds>
std::vector<uint8_t> slot2Kept(Nds& nds)
{
    const uint8_t* mem = nds.GetGBASave();
    return mem ? std::vector<uint8_t>(mem, mem + nds.GetGBASaveLength()) : std::vector<uint8_t>();
}

template <class Nds>
void slot2Restore(Nds& nds, const std::vector<uint8_t>& kept)
{
    if (!nds.GetGBACart()) return;
    uint8_t* mem = const_cast<uint8_t*>(nds.GetGBASave());
    const uint32_t len = nds.GetGBASaveLength();
    if (mem && len == kept.size()) {
        for (uint32_t i = 0; i < len; i++) mem[i] = kept[i];
    } else if (!kept.empty()) {
        nds.SetGBASave(kept.data(), (uint32_t) kept.size());   // the state was made with this game and no save
    } else if (mem) {
        for (uint32_t i = 0; i < len; i++) mem[i] = 0xFF;       // ...and the other way round: no save now
    }
}

} // namespace pk::nds
