// Monomyth's object sheets, for the far-off characters (included by pk_wide.c). Its graphics records' images don't point at
// raw tiles but at one packed sheet, the word beside the pointer saying which of its frames (0xFF00 | frame). The coder is its
// party icons' (the app's MonomythIcons.kt has the format; 3ds/core/pd_icon.c reads those), here for any frame and size. A
// frame is unpacked the first time it's wanted and kept.

struct PackedStreams { uint32_t w, h, b; };
struct Packed {
    const uint8_t* b;
    uint32_t room;   // bytes at b
    uint8_t* out;
    int n, size, shift;
    bool bad;
};

static uint32_t packed8(struct Packed* p, uint32_t o) {
    if (o >= p->room) {
        p->bad = true;
        return 0;
    }
    return p->b[o];
}
static uint32_t packed16(struct Packed* p, uint32_t o) { return packed8(p, o) | packed8(p, o + 1) << 8; }
static uint32_t packed32(struct Packed* p, uint32_t o) { return packed16(p, o) | packed16(p, o + 2) << 16; }

static void packedPut32(struct Packed* p, uint32_t v) {
    for (int k = 0; k < 4; k++, v >>= 8) {
        if (p->n < p->size) p->out[p->n] = (uint8_t) v;
        p->n++;
    }
}

static void packedTile(struct Packed* p, uint32_t at) {
    for (int i = 0; i < 32; i += 4) packedPut32(p, packed32(p, at + (uint32_t) i));
}

static void packedBuilt(struct Packed* p, struct PackedStreams* s, int counter) {
    uint32_t mask = packed16(p, s->h) << 16;
    s->h += 2;
    bool right = (counter >> (p->shift - 1)) & 1;
    for (int i = 0; i < 8; i++, mask <<= 2) {
        uint32_t v = 0;
        switch (mask >> 30) {
        case 2: v = packed32(p, s->w); s->w += 4; break;
        case 1: v = packed16(p, s->h) << (right ? 16 : 0); s->h += 2; break;
        case 0: v = packed8(p, s->b) << (right ? 24 : 0); s->b += 1; break;
        }
        packedPut32(p, v);
    }
}

/** Frame `frame` of the packed sheet at b (`room` bytes there) as `size` bytes of 4bpp tiles; false when it doesn't add up. */
static bool packedFrame(const uint8_t* b, uint32_t room, int frame, uint8_t* out, int size) {
    static const uint8_t CODE_BYTES[4] = { 1, 2, 4, 16 }, TILES[4] = { 4, 8, 16, 64 }, SHIFT[4] = { 1, 1, 2, 3 };
    struct Packed p = { b, room, out, 0, size, 1, false };
    uint32_t h = packed32(&p, 0), dictTiles = h & 0xFF, records = (h >> 8) & 0xFF, frames = h >> 24;
    int mode = (int) (h >> 16 & 3), tiles = TILES[mode];
    if (p.bad || frame < 0 || (uint32_t) frame >= frames || tiles * 32 != size) return false;
    p.shift = SHIFT[mode];
    uint32_t codes = 4 + (uint32_t) frame * CODE_BYTES[mode];
    uint32_t recordsAt = (4 + frames * CODE_BYTES[mode] + 3) & ~3u;
    uint32_t dict = recordsAt + records * 4, table = dict + dictTiles * 32 + (uint32_t) frame * 6;
    uint32_t data = (dict + dictTiles * 32 + frames * 6 + 3) & ~3u;
    struct PackedStreams own = { data + packed16(&p, table + 4) * 4, data + packed16(&p, table + 2) * 2, data + packed16(&p, table) };
    int perWord = tiles < 16 ? tiles : 16;
    for (int k = 0; k < tiles / perWord && !p.bad; k++) {
        uint32_t code = mode == 0 ? packed8(&p, codes) << 24 : mode == 1 ? packed16(&p, codes) << 16 : packed32(&p, codes + 4 * (uint32_t) k);
        for (int counter = perWord - 1; counter >= 0 && !p.bad; counter--, code <<= 2) {
            switch (code >> 30) {
            case 0: for (int i = 0; i < 8; i++) packedPut32(&p, 0); break;
            case 1: packedTile(&p, own.w); own.w += 32; break;
            case 2: packedBuilt(&p, &own, counter); break;
            default: {
                uint32_t ip = packed8(&p, own.b++);
                if (ip >= records) {
                    packedTile(&p, dict + (ip - records) * 32);
                } else {
                    uint32_t r = packed32(&p, recordsAt + ip * 4), at = data + (r >> 16) * 4;
                    struct PackedStreams s = { at, at + (r >> 8 & 0xFF) * 2, at + (r & 0xFF) };
                    packedBuilt(&p, &s, counter);
                }
            }
            }
        }
    }
    return !p.bad && p.n == size;
}

#define PACKED_KEPT 48
#define PACKED_BYTES 2048   // 64 x 64
struct PackedKept {
    uint32_t sheet, used;
    int frame, size;
    bool ok;
    uint8_t px[PACKED_BYTES];
};
static struct PackedKept* packedKept;   // made at the first packed sheet
static uint32_t packedClock;            // a snapshot each

static void packedReset(void) {
    if (packedKept) memset(packedKept, 0, PACKED_KEPT * sizeof *packedKept);
}

/** The tiles of one frame, unpacked once; NULL when they can't be. A frame drawn in the last snapshots is never given up: a
 * host may still be drawing one on its other thread. */
static const uint8_t* packedPixels(uint32_t sheet, int frame, int size) {
    if (size > PACKED_BYTES || sheet >> 25 != 4 || (!packedKept && !(packedKept = calloc(PACKED_KEPT, sizeof *packedKept)))) return NULL;
    struct PackedKept* at = NULL;
    for (int i = 0; i < PACKED_KEPT; i++) {
        struct PackedKept* k = &packedKept[i];
        if (k->sheet == sheet && k->frame == frame && k->size == size) {
            k->used = packedClock;
            return k->ok ? k->px : NULL;
        }
        if (!k->sheet || packedClock - k->used > 8) {
            if (!at || !k->sheet || (at->sheet && k->used < at->used)) at = k;
        }
    }
    uint32_t off = sheet - 0x08000000, rom = (uint32_t) G->memory.romSize;
    if (!at || off >= rom) return NULL;
    uint32_t room = rom - off < 0x8000 ? rom - off : 0x8000;   // the largest sheets are well under that
    const uint8_t* b = mem(sheet, room);
    if (!b) return NULL;
    at->sheet = sheet;
    at->frame = frame;
    at->size = size;
    at->used = packedClock;
    at->ok = packedFrame(b, room, frame, at->px, size);
    return at->ok ? at->px : NULL;
}
