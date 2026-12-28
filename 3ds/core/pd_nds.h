// A DS cart's file system, NARC archives and Gen 4 and 5 message files read through a callback, never loaded whole: the app's
// NdsArt.file / Narc and Gen4Text (companion/data), ported. Nothing of the cart's text or art is bundled.
#ifndef PD_NDS_H
#define PD_NDS_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

// Reads len bytes at file offset off into buf; returns the bytes read (short at the end of the file).
typedef size_t (*pd_nds_read_fn)(void* ctx, uint32_t off, void* buf, size_t len);

struct pd_nds {
    pd_nds_read_fn read;
    void* ctx;
    uint8_t header[0x20]; // game code at 0x0C, revision at 0x1E
    uint32_t fntOff, fntLen, fatOff;
};

bool pd_nds_open(struct pd_nds* n, pd_nds_read_fn read, void* ctx);

// A file by path ("/a/0/2/7", "poketool/icongra/x.narc"): its offset and size in the cart.
bool pd_nds_find(const struct pd_nds* n, const char* path, uint32_t* off, uint32_t* len);

// Backward LZ (the app's Gen5Lz.blz), as the carts pack their code: the footer closes it, unpacked from the end to the front.
// Frees [d]; NULL when it isn't packed that way.
uint8_t* pd_nds_unpack(uint8_t* d, uint32_t* len);
// The cart's ARM9 binary as it sits in RAM, unpacked where it is packed (Gen5Lz.arm9): freed by the caller.
uint8_t* pd_nds_arm9(const struct pd_nds* n, uint32_t* len);

struct pd_narc {
    const struct pd_nds* nds;
    uint32_t fatOff; // absolute offset of the first BTAF entry
    uint32_t dataOff; // absolute offset of the first member's byte
    uint32_t count;
};

bool pd_narc_open(struct pd_narc* a, const struct pd_nds* n, const char* path);
// Member i's absolute offset and size.
bool pd_narc_member(const struct pd_narc* a, uint32_t i, uint32_t* off, uint32_t* len);
// Member i's bytes into buf (cap bytes at most); returns the member's size, 0 when missing or it doesn't fit.
uint32_t pd_narc_read(const struct pd_narc* a, uint32_t i, void* buf, size_t cap);

// One message file decoded to UTF-8 lines: offsets into one pool.
struct pd_msg {
    uint32_t count;
    uint32_t* off; // count + 1 entries
    char* pool;
    uint32_t poolBytes;
};

// Reads member i of a (a message file) and decodes it; false when it isn't one. Free with pd_msg_free.
bool pd_msg_load(struct pd_msg* m, const struct pd_narc* a, uint32_t i);
// The same for a Gen 5 (Black / White) message file: sections, lines XOR-keyed backwards, UTF-16 codes (Gen5Text.lines).
bool pd_msg_load5(struct pd_msg* m, const struct pd_narc* a, uint32_t i);
void pd_msg_free(struct pd_msg* m);
// Line n (0-based), or "" out of range.
const char* pd_msg_line(const struct pd_msg* m, uint32_t n);

#endif
