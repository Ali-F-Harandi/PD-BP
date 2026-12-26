#include "pd_vault.h"

#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAGIC "pokedaisy-vault"
#define VERSION 2
#define PLACES (PD_VAULT_BOXES_MAX * PD_VAULT_BOX)

struct box { char* name; int colour; };
struct pd_vault {
    int boxCount;
    struct box boxes[PD_VAULT_BOXES_MAX];
    struct pd_vault_mon* mons[PLACES];
    struct pd_vault_source* sources; // in the order they came
    int sourceCount, sourceRoom;
    struct pd_vault_mon** outs; // oldest first
    int outCount, outRoom;
};

// --- SHA-256 (FIPS 180-4) ---

static uint32_t ror(uint32_t v, int n) { return v >> n | v << (32 - n); }

static void sha_block(uint32_t h[8], const uint8_t* p) {
    static const uint32_t K[64] = {
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5, 0xd807aa98, 0x12835b01, 0x243185be,
        0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174, 0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa,
        0x5cb0a9dc, 0x76f988da, 0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967, 0x27b70a85,
        0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85, 0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3,
        0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070, 0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f,
        0x682e6ff3, 0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    };
    uint32_t w[64], s[8];
    for (int i = 0; i < 16; i++) w[i] = (uint32_t) p[i * 4] << 24 | (uint32_t) p[i * 4 + 1] << 16 | (uint32_t) p[i * 4 + 2] << 8 | p[i * 4 + 3];
    for (int i = 16; i < 64; i++)
        w[i] = w[i - 16] + w[i - 7] + (ror(w[i - 15], 7) ^ ror(w[i - 15], 18) ^ w[i - 15] >> 3) + (ror(w[i - 2], 17) ^ ror(w[i - 2], 19) ^ w[i - 2] >> 10);
    memcpy(s, h, sizeof s);
    for (int i = 0; i < 64; i++) {
        uint32_t t1 = s[7] + (ror(s[4], 6) ^ ror(s[4], 11) ^ ror(s[4], 25)) + ((s[4] & s[5]) ^ (~s[4] & s[6])) + K[i] + w[i];
        uint32_t t2 = (ror(s[0], 2) ^ ror(s[0], 13) ^ ror(s[0], 22)) + ((s[0] & s[1]) ^ (s[0] & s[2]) ^ (s[1] & s[2]));
        memmove(s + 1, s, 7 * sizeof *s);
        s[4] += t1;
        s[0] = t1 + t2;
    }
    for (int i = 0; i < 8; i++) h[i] += s[i];
}

void pd_sha256(const uint8_t* bytes, size_t len, uint8_t out[32]) {
    uint32_t h[8] = { 0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19 };
    size_t at = 0;
    for (; len - at >= 64; at += 64) sha_block(h, bytes + at);
    uint8_t last[128] = { 0 };
    size_t rest = len - at, end = rest < 56 ? 64 : 128;
    if (rest) memcpy(last, bytes + at, rest);
    last[rest] = 0x80;
    for (int i = 0; i < 8; i++) last[end - 1 - i] = (uint8_t) ((uint64_t) len * 8 >> i * 8);
    sha_block(h, last);
    if (end == 128) sha_block(h, last + 64);
    for (int i = 0; i < 32; i++) out[i] = (uint8_t) (h[i / 4] >> (24 - i % 4 * 8));
}

// --- the pieces ---

static char* copy(const char* s) {
    size_t n = strlen(s ? s : "") + 1;
    char* out = malloc(n);
    if (out) memcpy(out, s ? s : "", n);
    return out;
}

static void source_clear(struct pd_vault_source* s) {
    free(s->home), free(s->title), free(s->code), free(s->family), free(s->rom);
    memset(s, 0, sizeof *s);
}

static bool source_copy(struct pd_vault_source* to, const struct pd_vault_source* from) {
    *to = *from;
    to->home = copy(from->home), to->title = copy(from->title), to->code = copy(from->code);
    to->family = copy(from->family), to->rom = copy(from->rom);
    if (to->home && to->title && to->code && to->family && to->rom) return true;
    source_clear(to);
    return false;
}

static void mon_free(struct pd_vault_mon* m) {
    if (!m) return;
    free(m->card.ot), free(m->card.species), free(m->card.nickname);
    for (int i = 0; i < 4; i++) free(m->card.moves[i]);
    free(m->toHome), free(m->toTitle);
    free(m);
}

static struct pd_vault_mon* mon_copy(const struct pd_vault_mon* from) {
    struct pd_vault_mon* m = malloc(sizeof *m);
    if (!m) return NULL;
    *m = *from;
    m->toHome = m->toTitle = NULL;
    m->card.ot = copy(from->card.ot), m->card.species = copy(from->card.species), m->card.nickname = copy(from->card.nickname);
    bool ok = m->card.ot && m->card.species && m->card.nickname;
    for (int i = 0; i < 4; i++) ok = (m->card.moves[i] = copy(from->card.moves[i])) && ok;
    if (ok) return m;
    mon_free(m);
    return NULL;
}

static bool set_day(char out[11], const char* day) {
    if (!day || strlen(day) != 10) return false;
    for (int i = 0; i < 10; i++)
        if (i == 4 || i == 7 ? day[i] != '-' : day[i] < '0' || day[i] > '9') return false;
    int y = atoi(day), m = atoi(day + 5), d = atoi(day + 8);
    static const int DAYS[12] = { 31, 28, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31 };
    if (m < 1 || m > 12 || d < 1 || d > DAYS[m - 1] + (m == 2 && y % 4 == 0 && (y % 100 || y % 400 == 0))) return false;
    memcpy(out, day, 11);
    return true;
}

static int source_find(const struct pd_vault* v, const char* home) {
    for (int i = 0; i < v->sourceCount; i++)
        if (!strcmp(v->sources[i].home, home)) return i;
    return -1;
}

// [src] under its home: the one there replaced, or a new one. Its place, or -1.
static int source_set(struct pd_vault* v, const struct pd_vault_source* src) {
    struct pd_vault_source mine;
    int at = source_find(v, src->home);
    if (at < 0 && v->sourceCount == v->sourceRoom) {
        int room = v->sourceRoom ? v->sourceRoom * 2 : 16;
        struct pd_vault_source* more = realloc(v->sources, (size_t) room * sizeof *more);
        if (!more) return -1;
        v->sources = more;
        v->sourceRoom = room;
    }
    if (!source_copy(&mine, src)) return -1;
    if (at < 0) at = v->sourceCount++;
    else source_clear(&v->sources[at]);
    v->sources[at] = mine;
    return at;
}

static bool out_room(struct pd_vault* v) {
    if (v->outCount < v->outRoom) return true;
    int room = v->outRoom ? v->outRoom * 2 : 64;
    struct pd_vault_mon** more = realloc(v->outs, (size_t) room * sizeof *more);
    if (!more) return false;
    v->outs = more;
    v->outRoom = room;
    return true;
}

static bool box_add(struct pd_vault* v, const char* name, int colour) {
    if (v->boxCount == PD_VAULT_BOXES_MAX) return false;
    char* mine = copy(name);
    if (!mine) return false;
    v->boxes[v->boxCount++] = (struct box) { mine, colour };
    return true;
}

// Another box once the last one is in use.
static void room_to_spare(struct pd_vault* v) {
    while (v->boxCount < PD_VAULT_BOXES_MAX && pd_vault_box_count(v, v->boxCount - 1) > 0)
        if (!box_add(v, "", v->boxCount % PD_VAULT_COLOURS)) return; // the next change asks again
}

struct pd_vault* pd_vault_new(void) {
    struct pd_vault* v = calloc(1, sizeof *v);
    for (int i = 0; v && i < PD_VAULT_BOXES_FIRST; i++)
        if (!box_add(v, "", i % PD_VAULT_COLOURS)) {
            pd_vault_free(v);
            v = NULL;
        }
    return v;
}

void pd_vault_free(struct pd_vault* v) {
    if (!v) return;
    for (int i = 0; i < v->boxCount; i++) free(v->boxes[i].name);
    for (int i = 0; i < PLACES; i++) mon_free(v->mons[i]);
    for (int i = 0; i < v->outCount; i++) mon_free(v->outs[i]);
    for (int i = 0; i < v->sourceCount; i++) source_clear(&v->sources[i]);
    free(v->sources);
    free(v->outs);
    free(v);
}

// --- reading it ---

int pd_vault_boxes(const struct pd_vault* v) { return v->boxCount; }
const char* pd_vault_box_name(const struct pd_vault* v, int box) { return box >= 0 && box < v->boxCount ? v->boxes[box].name : ""; }

int pd_vault_box_count(const struct pd_vault* v, int box) {
    int n = 0;
    for (int i = 0; box >= 0 && box < PD_VAULT_BOXES_MAX && i < PD_VAULT_BOX; i++) n += v->mons[box * PD_VAULT_BOX + i] != NULL;
    return n;
}

int pd_vault_count(const struct pd_vault* v) {
    int n = 0;
    for (int i = 0; i < PLACES; i++) n += v->mons[i] != NULL;
    return n;
}

static bool place_ok(const struct pd_vault* v, int at) { return at >= 0 && at < v->boxCount * PD_VAULT_BOX; }

const struct pd_vault_mon* pd_vault_at(const struct pd_vault* v, int box, int slot) {
    if (box < 0 || box >= v->boxCount || slot < 0 || slot >= PD_VAULT_BOX) return NULL;
    return v->mons[box * PD_VAULT_BOX + slot];
}

int pd_vault_outs(const struct pd_vault* v) { return v->outCount; }
const struct pd_vault_mon* pd_vault_out(const struct pd_vault* v, int i) { return i >= 0 && i < v->outCount ? v->outs[v->outCount - 1 - i] : NULL; }
const struct pd_vault_source* pd_vault_source_of(const struct pd_vault* v, const struct pd_vault_mon* m) { return &v->sources[m->source]; }

// How long a record of [family]'s generation is.
static int record_len(const char* family) {
    static const int LEN[7] = { 0, 67, 71, 80, 136, 136, 232 };
    return LEN[pd_vault_generation(family)];
}

bool pd_vault_is_hack(const char* family) { return strchr(family, ':') != NULL; }
int pd_vault_generation(const char* family) {
    size_t n = strcspn(family, ":");
    static const struct { const char* name; int gen; } OF[] = { { "RS", 3 }, { "E", 3 }, { "FRLG", 3 }, { "BW", 5 }, { "B2W2", 5 },
                                                              { "RBY", 1 }, { "GSC", 2 }, { "XY", 6 }, { "ORAS", 6 } };
    for (size_t i = 0; i < sizeof OF / sizeof *OF; i++)
        if (strlen(OF[i].name) == n && !strncmp(family, OF[i].name, n)) return OF[i].gen;
    return 4;
}

int pd_vault_free_place(const struct pd_vault* v, int at) {
    int all = v->boxCount * PD_VAULT_BOX;
    if (at < 0 || at >= all) at = 0;
    for (int i = 0; i < all; i++)
        if (!v->mons[(at + i) % all]) return (at + i) % all;
    return -1;
}

// --- the edits ---

bool pd_vault_saw(struct pd_vault* v, const struct pd_vault_source* src) {
    int at = source_find(v, src->home);
    if (at < 0) return false;
    const struct pd_vault_source* old = &v->sources[at];
    struct pd_vault_source now = *src;
    if (!now.rom || !now.rom[0]) now.rom = old->rom;
    if (!strcmp(now.title, old->title) && !strcmp(now.code, old->code) && !strcmp(now.family, old->family) && !strcmp(now.rom, old->rom) &&
        now.language == old->language && now.maxItem == old->maxItem && now.national == old->national && now.linkRs == old->linkRs &&
        now.english == old->english)
        return false;
    // Copied before the old one goes: [now]'s ROM may be the old one's own text.
    return source_set(v, &now) >= 0;
}

bool pd_vault_put(struct pd_vault* v, int at, const struct pd_vault_mon* m, const struct pd_vault_source* src, const char* day) {
    char in[11];
    if (!place_ok(v, at) || v->mons[at] || !set_day(in, day) || m->len != record_len(src->family)) return false;
    struct pd_vault_mon* mine = mon_copy(m);
    if (!mine) return false;
    int source = source_set(v, src);
    if (source < 0) {
        mon_free(mine);
        return false;
    }
    mine->source = source;
    memcpy(mine->day, in, sizeof in);
    v->mons[at] = mine;
    room_to_spare(v);
    return true;
}

bool pd_vault_take_out(struct pd_vault* v, int at, const char* toHome, const char* toTitle, const char* day) {
    char on[11];
    if (!place_ok(v, at) || !v->mons[at] || !set_day(on, day) || !out_room(v)) return false;
    char *home = copy(toHome), *title = copy(toTitle);
    if (!home || !title) {
        free(home), free(title);
        return false;
    }
    struct pd_vault_mon* m = v->mons[at];
    v->mons[at] = NULL;
    memcpy(m->day, on, sizeof on);
    m->toHome = home, m->toTitle = title;
    v->outs[v->outCount++] = m;
    while (v->outCount > PD_VAULT_OUT_MAX) {
        mon_free(v->outs[0]);
        memmove(v->outs, v->outs + 1, (size_t) --v->outCount * sizeof *v->outs);
    }
    return true;
}

bool pd_vault_put_back(struct pd_vault* v, int out, int at, const char* day) {
    char in[11];
    if (out < 0 || out >= v->outCount || !place_ok(v, at) || v->mons[at] || !set_day(in, day)) return false;
    int i = v->outCount - 1 - out;
    struct pd_vault_mon* m = v->outs[i];
    memmove(v->outs + i, v->outs + i + 1, (size_t) (--v->outCount - i) * sizeof *v->outs);
    free(m->toHome), free(m->toTitle);
    m->toHome = m->toTitle = NULL;
    memcpy(m->day, in, sizeof in);
    v->mons[at] = m;
    room_to_spare(v);
    return true;
}

bool pd_vault_move(struct pd_vault* v, int from, int to) {
    if (!place_ok(v, from) || !place_ok(v, to) || !v->mons[from]) return false;
    struct pd_vault_mon* m = v->mons[from];
    v->mons[from] = v->mons[to];
    v->mons[to] = m;
    room_to_spare(v);
    return true;
}

// --- writing the file ---

struct text { char* at; size_t len, room; bool failed; };

static void add(struct text* t, const char* s, size_t n) {
    if (t->failed) return;
    if (t->len + n > t->room) {
        size_t room = t->room ? t->room : 4096;
        while (room < t->len + n) room *= 2;
        char* more = realloc(t->at, room);
        if (!more) {
            t->failed = true;
            return;
        }
        t->at = more;
        t->room = room;
    }
    memcpy(t->at + t->len, s, n);
    t->len += n;
}

static void cell(struct text* t, const char* s) {
    add(t, "\t", 1);
    for (; *s; s++) {
        const char* esc = *s == '\\' ? "\\\\" : *s == '\t' ? "\\t" : *s == '\n' ? "\\n" : *s == '\r' ? "\\r" : NULL;
        add(t, esc ? esc : s, esc ? 2 : 1);
    }
}

static void number(struct text* t, long long n) {
    char buf[24];
    snprintf(buf, sizeof buf, "%lld", n);
    cell(t, buf);
}

static void hex(const uint8_t* bytes, int n, char* out) {
    for (int i = 0; i < n; i++) snprintf(out + i * 2, 3, "%02x", bytes[i]);
}

static void mon_cells(struct text* t, const struct pd_vault_mon* m) {
    const struct pd_vault_card* c = &m->card;
    char record[2 * sizeof m->record + 1] = "";
    hex(m->record, m->len, record);
    cell(t, record);
    number(t, (long long) c->personality), number(t, c->tid), number(t, c->sid);
    cell(t, c->ot);
    number(t, c->national), number(t, c->form);
    cell(t, c->species), cell(t, c->nickname);
    number(t, c->level), number(t, c->gender), number(t, c->nature), number(t, c->shiny), number(t, c->egg);
    for (int i = 0; i < 4; i++) cell(t, c->moves[i]);
    add(t, "\n", 1);
}

uint8_t* pd_vault_encode(const struct pd_vault* v, size_t* len) {
    struct text t = { 0 };
    int* numbers = malloc((size_t) (v->sourceCount + 1) * sizeof *numbers);
    if (!numbers) return NULL;
    for (int i = 0; i < v->sourceCount; i++) numbers[i] = -1;
    for (int i = 0; i < PLACES; i++) if (v->mons[i]) numbers[v->mons[i]->source] = 0;
    for (int i = 0; i < v->outCount; i++) numbers[v->outs[i]->source] = 0;
    // The oldest version that can hold what's in it: 1 for the GBA and DS games' alone.
    int version = 1;
    for (int i = 0; i < v->sourceCount; i++) {
        const int gen = pd_vault_generation(v->sources[i].family);
        if (numbers[i] == 0 && (gen < 3 || gen > 5)) version = VERSION;
    }
    // The first line's place, filled in once the rest is known.
    char head[64 + 40];
    int headLen = snprintf(head, sizeof head, MAGIC "\t%d\t%064d\n", version, 0);
    add(&t, head, (size_t) headLen);
    for (int i = 0, n = 0; i < v->sourceCount; i++) {
        if (numbers[i] < 0) continue;
        const struct pd_vault_source* s = &v->sources[i];
        add(&t, "source", 6);
        number(&t, numbers[i] = n++);
        cell(&t, s->home), cell(&t, s->title), cell(&t, s->code);
        number(&t, s->language);
        cell(&t, s->family);
        number(&t, s->national), number(&t, s->linkRs), number(&t, s->english), number(&t, s->maxItem);
        cell(&t, s->rom);
        add(&t, "\n", 1);
    }
    for (int i = 0; i < v->boxCount; i++) {
        add(&t, "box", 3);
        cell(&t, v->boxes[i].name);
        number(&t, v->boxes[i].colour);
        add(&t, "\n", 1);
    }
    for (int i = 0; i < PLACES; i++) {
        const struct pd_vault_mon* m = v->mons[i];
        if (!m) continue;
        add(&t, "mon", 3);
        number(&t, i / PD_VAULT_BOX), number(&t, i % PD_VAULT_BOX), number(&t, numbers[m->source]);
        cell(&t, m->day);
        mon_cells(&t, m);
    }
    for (int i = 0; i < v->outCount; i++) {
        const struct pd_vault_mon* m = v->outs[i];
        add(&t, "out", 3);
        number(&t, numbers[m->source]);
        cell(&t, m->day), cell(&t, m->toHome), cell(&t, m->toTitle);
        mon_cells(&t, m);
    }
    free(numbers);
    if (t.failed) {
        free(t.at);
        return NULL;
    }
    uint8_t sum[32];
    char sumText[65];
    pd_sha256((const uint8_t*) t.at + headLen, t.len - (size_t) headLen, sum);
    hex(sum, 32, sumText);
    memcpy(t.at + headLen - 1 - 64, sumText, 64);
    *len = t.len;
    return (uint8_t*) t.at;
}

// --- reading the file ---

static bool utf8_ok(const uint8_t* p, size_t len) {
    for (size_t i = 0; i < len;) {
        uint8_t b = p[i];
        int more = b < 0x80 ? 0 : b >= 0xC2 && b <= 0xDF ? 1 : b >= 0xE0 && b <= 0xEF ? 2 : b >= 0xF0 && b <= 0xF4 ? 3 : -1;
        if (!b || more < 0 || (size_t) more >= len - i) return false;
        for (int k = 1; k <= more; k++) if ((p[i + k] & 0xC0) != 0x80) return false;
        if ((b == 0xE0 && p[i + 1] < 0xA0) || (b == 0xED && p[i + 1] > 0x9F) || (b == 0xF0 && p[i + 1] < 0x90) || (b == 0xF4 && p[i + 1] > 0x8F)) return false;
        i += (size_t) more + 1;
    }
    return true;
}

static bool read_number(const char* s, long long min, long long max, long long* out) {
    bool minus = *s == '-';
    if (minus) s++;
    if (!*s || strlen(s) > 13) return false;
    long long n = 0;
    for (; *s; s++) {
        if (*s < '0' || *s > '9') return false;
        n = n * 10 + (*s - '0');
    }
    if (minus) n = -n;
    *out = n;
    return n >= min && n <= max;
}

static bool read_int(const char* s, int* out) {
    long long n;
    if (!read_number(s, INT_MIN, INT_MAX, &n)) return false;
    *out = (int) n;
    return true;
}

static bool read_flag(const char* s, bool* out) {
    *out = s[0] == '1';
    return (s[0] == '0' || s[0] == '1') && !s[1];
}

// [s] in place, its escapes undone.
static bool unescape(char* s) {
    char* to = s;
    for (; *s; s++) {
        if (*s != '\\') {
            *to++ = *s;
            continue;
        }
        s++;
        if (*s != 't' && *s != 'n' && *s != 'r' && *s != '\\') return false;
        *to++ = *s == 't' ? '\t' : *s == 'n' ? '\n' : *s == 'r' ? '\r' : '\\';
    }
    *to = 0;
    return true;
}

static int nibble(char c) { return c >= '0' && c <= '9' ? c - '0' : c >= 'a' && c <= 'f' ? c - 'a' + 10 : c >= 'A' && c <= 'F' ? c - 'A' + 10 : -1; }

#define MON_CELLS 18
#define CELLS_MAX 24

// The Pokémon in the cells from [c] on, of source [source]: allocated, or NULL (*memory: for want of it).
static struct pd_vault_mon* read_mon(char* const* c, const struct pd_vault* v, int source, const char* day, bool* memory) {
    struct pd_vault_mon m = { .source = source };
    m.len = record_len(v->sources[source].family);
    m.card.gameBoy = pd_vault_generation(v->sources[source].family) <= 2;
    if (strlen(c[0]) != (size_t) m.len * 2 || !set_day(m.day, day)) return NULL;
    for (int i = 0; i < m.len; i++) {
        int hi = nibble(c[0][i * 2]), lo = nibble(c[0][i * 2 + 1]);
        if (hi < 0 || lo < 0) return NULL;
        m.record[i] = (uint8_t) (hi << 4 | lo);
    }
    long long personality;
    if (!read_number(c[1], 0, 0xFFFFFFFFFFLL, &personality)) return NULL; // a Game Boy one's key is 40 bits
    m.card.personality = (uint64_t) personality;
    if (!read_int(c[2], &m.card.tid) || !read_int(c[3], &m.card.sid) || !read_int(c[5], &m.card.national) || !read_int(c[6], &m.card.form) ||
        !read_int(c[9], &m.card.level) || !read_int(c[10], &m.card.gender) || m.card.gender < 0 || m.card.gender > 2 ||
        !read_int(c[11], &m.card.nature) || !read_flag(c[12], &m.card.shiny) || !read_flag(c[13], &m.card.egg))
        return NULL;
    m.card.ot = c[4], m.card.species = c[7], m.card.nickname = c[8];
    for (int i = 0; i < 4; i++) m.card.moves[i] = c[14 + i];
    struct pd_vault_mon* mine = mon_copy(&m);
    *memory = !mine;
    return mine;
}

static enum pd_vault_parsed read_row(struct pd_vault* v, char* line) {
    char* c[CELLS_MAX];
    int n = 0;
    for (char* p = line; p; n++) {
        if (n == CELLS_MAX) return PD_VAULT_DAMAGED;
        c[n] = p;
        if ((p = strchr(p, '\t'))) *p++ = 0;
    }
    for (int i = 0; i < n; i++) if (!unescape(c[i])) return PD_VAULT_DAMAGED;
    int a, b, s;
    bool memory = false;
    if (!strcmp(c[0], "source")) {
        struct pd_vault_source src = { 0 };
        if (n != 12 || !read_int(c[1], &a) || a != v->sourceCount || source_find(v, c[2]) >= 0 || !read_int(c[5], &src.language) ||
            !read_flag(c[7], &src.national) || !read_flag(c[8], &src.linkRs) || !read_flag(c[9], &src.english) || !read_int(c[10], &src.maxItem))
            return PD_VAULT_DAMAGED;
        src.home = c[2], src.title = c[3], src.code = c[4], src.family = c[6], src.rom = c[11];
        return source_set(v, &src) < 0 ? PD_VAULT_NO_MEMORY : PD_VAULT_OK;
    }
    if (!strcmp(c[0], "box")) {
        if (n != 3 || !read_int(c[2], &a) || a < 0 || a >= PD_VAULT_COLOURS || v->boxCount == PD_VAULT_BOXES_MAX) return PD_VAULT_DAMAGED;
        return box_add(v, c[1], a) ? PD_VAULT_OK : PD_VAULT_NO_MEMORY;
    }
    if (!strcmp(c[0], "mon")) {
        if (n != 5 + MON_CELLS || !read_int(c[1], &a) || !read_int(c[2], &b) || !read_int(c[3], &s) || a < 0 || a >= v->boxCount || b < 0 ||
            b >= PD_VAULT_BOX || s < 0 || s >= v->sourceCount || v->mons[a * PD_VAULT_BOX + b])
            return PD_VAULT_DAMAGED;
        struct pd_vault_mon* m = read_mon(c + 5, v, s, c[4], &memory);
        if (!m) return memory ? PD_VAULT_NO_MEMORY : PD_VAULT_DAMAGED;
        v->mons[a * PD_VAULT_BOX + b] = m;
        return PD_VAULT_OK;
    }
    if (!strcmp(c[0], "out")) {
        if (n != 5 + MON_CELLS || !read_int(c[1], &s) || s < 0 || s >= v->sourceCount) return PD_VAULT_DAMAGED;
        struct pd_vault_mon* m = read_mon(c + 5, v, s, c[2], &memory);
        if (!m) return memory ? PD_VAULT_NO_MEMORY : PD_VAULT_DAMAGED;
        m->toHome = copy(c[3]), m->toTitle = copy(c[4]);
        if (!m->toHome || !m->toTitle || !out_room(v)) {
            mon_free(m);
            return PD_VAULT_NO_MEMORY;
        }
        v->outs[v->outCount++] = m;
        return PD_VAULT_OK;
    }
    return PD_VAULT_DAMAGED;
}

enum pd_vault_parsed pd_vault_parse(const uint8_t* bytes, size_t len, struct pd_vault** out) {
    *out = NULL;
    const uint8_t* end = len ? memchr(bytes, '\n', len > 201 ? 201 : len) : NULL;
    if (!end || end == bytes) return PD_VAULT_DAMAGED;
    char head[202];
    memcpy(head, bytes, (size_t) (end - bytes));
    head[end - bytes] = 0;
    char *version = strchr(head, '\t'), *sum = version ? strchr(version + 1, '\t') : NULL;
    if (!version) return PD_VAULT_DAMAGED;
    *version++ = 0;
    if (sum) *sum++ = 0;
    int number;
    if (strcmp(head, MAGIC) || !read_int(version, &number)) return PD_VAULT_DAMAGED;
    if (number > VERSION) return PD_VAULT_NEWER;
    if (!sum) return PD_VAULT_DAMAGED;
    sum[strcspn(sum, "\t")] = 0;
    const uint8_t* body = end + 1;
    size_t bodyLen = len - (size_t) (body - bytes);
    uint8_t have[32];
    char haveText[65];
    pd_sha256(body, bodyLen, have);
    hex(have, 32, haveText);
    if (strcmp(haveText, sum) || !utf8_ok(body, bodyLen)) return PD_VAULT_DAMAGED;
    char* text = malloc(bodyLen + 1);
    struct pd_vault* v = calloc(1, sizeof *v);
    enum pd_vault_parsed is = text && v ? PD_VAULT_OK : PD_VAULT_NO_MEMORY;
    if (is == PD_VAULT_OK) {
        memcpy(text, body, bodyLen);
        text[bodyLen] = 0;
        for (char* line = text; line && is == PD_VAULT_OK;) {
            char* next = strchr(line, '\n');
            if (next) *next++ = 0;
            if (*line) is = read_row(v, line);
            line = next;
        }
        if (is == PD_VAULT_OK && !v->boxCount) is = PD_VAULT_DAMAGED;
    }
    free(text);
    if (is == PD_VAULT_OK) *out = v;
    else pd_vault_free(v);
    return is;
}
