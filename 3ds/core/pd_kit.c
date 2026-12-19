#include "pd_kit.h"

#include "pd_blocked.h"

#include <ctype.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../../shared/src/commonMain/cpp/pk_rom_touch.h"
#include "pd_engine_sites.h"
#include "pd_snapshot.h"
#include "pd_tables.h"

// What a kit may be, in all (the app's KitLimits).
#define TOML_LINES 6000
#define LINE_CHARS 4000
#define TABLES_MAX 400
#define KEYS_MAX 400
#define NESTING 4
#define LIST_ITEMS 4096
#define STRING_CHARS 512
#define LABEL_CHARS 64
#define BUILDS_MAX 32
#define COUNT_MAX 4096

#define ROM_LO 0x08000000LL
#define ROM_HI 0x09FFFFFFLL

// ---- The file: one `key = value` a line, [tables], numbers, strings, lists, inline tables (the app's KitToml) ----------

enum { V_NUM, V_BOOL, V_STR, V_ARR, V_INLINE };
struct value {
    int type;
    long long num; // V_NUM, V_BOOL
    char* str;     // V_STR
    struct value* items; // V_ARR, V_INLINE (with keys)
    char** keys;
    int count;
};
struct entry { char* key; struct value v; int line; };
struct table { char* name; int line; struct entry* e; int count; };
struct doc { struct table* t; int count; };

struct fault { char* why; bool set; }; // the first thing wrong (256 bytes)

static bool fail(struct fault* f, const char* fmt, ...) {
    if (!f->set) {
        va_list ap;
        va_start(ap, fmt);
        vsnprintf(f->why, 256, fmt, ap);
        va_end(ap);
        f->set = true;
    }
    return false;
}

static void value_free(struct value* v) {
    free(v->str);
    for (int i = 0; i < v->count; i++) {
        value_free(&v->items[i]);
        if (v->keys) free(v->keys[i]);
    }
    free(v->items);
    free(v->keys);
    memset(v, 0, sizeof *v);
}

static void doc_free(struct doc* d) {
    for (int i = 0; i < d->count; i++) {
        for (int k = 0; k < d->t[i].count; k++) {
            free(d->t[i].e[k].key);
            value_free(&d->t[i].e[k].v);
        }
        free(d->t[i].e);
        free(d->t[i].name);
    }
    free(d->t);
    memset(d, 0, sizeof *d);
}

static char* dup_n(const char* s, size_t n) {
    char* d = malloc(n + 1);
    if (d) {
        memcpy(d, s, n);
        d[n] = 0;
    }
    return d;
}

struct reader { const char* s; size_t pos, len; int line; struct fault* f; };

static bool key_char(char c) { return isalnum((unsigned char) c) || c == '_' || c == '-'; }
static void skip_ws(struct reader* r) {
    while (r->pos < r->len && (r->s[r->pos] == ' ' || r->s[r->pos] == '\t')) r->pos++;
}

// `key =` at the cursor: the key (malloc'd), past the '='; NULL = not one.
static char* read_key(struct reader* r) {
    size_t a = r->pos, b = a;
    while (b < r->len && key_char(r->s[b])) b++;
    size_t c = b;
    while (c < r->len && isspace((unsigned char) r->s[c])) c++;
    if (b == a || c >= r->len || r->s[c] != '=') return NULL;
    r->pos = c + 1;
    return dup_n(r->s + a, b - a);
}

// No control or text-direction characters in a kit's strings (the app's isHiddenInAKit), over UTF-8.
static bool hidden(const char* s) {
    for (const unsigned char* p = (const unsigned char*) s; *p; p++) {
        if ((*p < 0x20 && *p != '\t') || *p == 0x7F) return true;
        if (*p == 0xC2 && p[1] >= 0x80 && p[1] <= 0x9F) return true;
        if (*p == 0xE2 && p[1] == 0x80 && ((p[2] >= 0x8B && p[2] <= 0x8F) || (p[2] >= 0xAA && p[2] <= 0xAE))) return true;
        if (*p == 0xE2 && p[1] == 0x81 && p[2] >= 0xA6 && p[2] <= 0xA9) return true;
        if (*p == 0xEF && p[1] == 0xBB && p[2] == 0xBF) return true;
    }
    return false;
}

static bool read_value(struct reader* r, struct value* v, int depth);

static bool read_string(struct reader* r, struct value* v) {
    char quote = r->s[r->pos++];
    char* out = malloc(r->len - r->pos + 1);
    size_t n = 0;
    if (!out) return fail(r->f, "Out of memory");
    v->type = V_STR;
    v->str = out;
    for (;;) {
        if (r->pos >= r->len) return fail(r->f, "Line %d: a string isn't closed", r->line);
        char c = r->s[r->pos++];
        if (c == quote) break;
        if (c == '\\' && quote == '"') {
            if (r->pos >= r->len) return fail(r->f, "Line %d: a string isn't closed", r->line);
            char e = r->s[r->pos++];
            if (e == 'n') c = '\n';
            else if (e == 't') c = '\t';
            else if (e == '\\' || e == '"') c = e;
            else if (e == 'u') {
                unsigned cp = 0;
                for (int i = 0; i < 4; i++, r->pos++) {
                    if (r->pos >= r->len || !isxdigit((unsigned char) r->s[r->pos])) return fail(r->f, "Line %d: a bad \\u escape", r->line);
                    char h = (char) tolower((unsigned char) r->s[r->pos]);
                    cp = cp << 4 | (unsigned) (h <= '9' ? h - '0' : h - 'a' + 10);
                }
                if (!cp || (cp >= 0xD800 && cp < 0xE000)) return fail(r->f, "Line %d: a string holds a hidden character", r->line);
                if (cp < 0x80) out[n++] = (char) cp;
                else if (cp < 0x800) { out[n++] = (char) (0xC0 | cp >> 6); out[n++] = (char) (0x80 | (cp & 0x3F)); }
                else {
                    out[n++] = (char) (0xE0 | cp >> 12);
                    out[n++] = (char) (0x80 | (cp >> 6 & 0x3F));
                    out[n++] = (char) (0x80 | (cp & 0x3F));
                }
                continue;
            } else return fail(r->f, "Line %d: the escape \\%c isn't allowed", r->line, e);
        }
        out[n++] = c;
    }
    out[n] = 0;
    if (n > STRING_CHARS) return fail(r->f, "Line %d: a string is too long", r->line);
    return hidden(out) ? fail(r->f, "Line %d: a string holds a hidden character", r->line) : true;
}

static bool add_item(struct reader* r, struct value* v, char* key, struct value* item) {
    if (v->count >= LIST_ITEMS) return fail(r->f, "Line %d: an array has too many items", r->line);
    if ((v->count & (v->count - 1)) == 0) { // a power of two (or none): the next size up
        size_t cap = v->count ? (size_t) v->count * 2 : 1;
        struct value* items = realloc(v->items, cap * sizeof *items);
        if (!items) return fail(r->f, "Out of memory");
        v->items = items;
        if (v->type == V_INLINE) {
            char** keys = realloc(v->keys, cap * sizeof *keys);
            if (!keys) return fail(r->f, "Out of memory");
            v->keys = keys;
        }
    }
    if (v->type == V_INLINE) v->keys[v->count] = key;
    v->items[v->count++] = *item;
    return true;
}

static bool read_many(struct reader* r, struct value* v, int depth) {
    bool table = r->s[r->pos++] == '{';
    v->type = table ? V_INLINE : V_ARR;
    for (;;) {
        skip_ws(r);
        if (r->pos >= r->len) return fail(r->f, "Line %d: %s isn't closed", r->line, table ? "an inline table" : "an array");
        if (r->s[r->pos] == (table ? '}' : ']')) {
            r->pos++;
            return true;
        }
        char* key = table ? read_key(r) : NULL;
        if (table && !key) return fail(r->f, "Line %d: bad inline table", r->line);
        for (int i = 0; table && i < v->count; i++)
            if (!strcmp(v->keys[i], key)) {
                fail(r->f, "Line %d: `%.40s` is set twice", r->line, key);
                free(key);
                return false;
            }
        struct value item = { 0 };
        if (!read_value(r, &item, depth + 1) || !add_item(r, v, key, &item)) {
            value_free(&item);
            free(key);
            return false;
        }
        skip_ws(r);
        if (r->pos < r->len && r->s[r->pos] == ',') r->pos++;
        else if (r->pos < r->len && r->s[r->pos] != (table ? '}' : ']')) return fail(r->f, "Line %d: expected , or %s", r->line, table ? "}" : "]");
    }
}

static bool word_at(const struct reader* r, size_t i) {
    return i < r->len && (isalnum((unsigned char) r->s[i]) || r->s[i] == '_' || (r->s[i] & 0x80));
}

static bool read_value(struct reader* r, struct value* v, int depth) {
    if (depth > NESTING) return fail(r->f, "Line %d: values nested too deep", r->line);
    skip_ws(r);
    if (r->pos >= r->len) return fail(r->f, "Line %d: a value is missing", r->line);
    const char* s = r->s + r->pos;
    size_t left = r->len - r->pos;
    if (*s == '[' || *s == '{') return read_many(r, v, depth);
    if (*s == '\'' || *s == '"') return read_string(r, v);
    if (left >= 4 && !memcmp(s, "true", 4) && !word_at(r, r->pos + 4)) {
        *v = (struct value) { .type = V_BOOL, .num = 1 };
        r->pos += 4;
        return true;
    }
    if (left >= 5 && !memcmp(s, "false", 5) && !word_at(r, r->pos + 5)) {
        *v = (struct value) { .type = V_BOOL };
        r->pos += 5;
        return true;
    }
    bool neg = *s == '-';
    if (*s == '-' || *s == '+') r->pos++;
    int base = 10, digits = 0;
    if (r->pos + 1 < r->len && r->s[r->pos] == '0' && r->s[r->pos + 1] == 'x') base = 16, r->pos += 2;
    else if (r->pos < r->len && r->s[r->pos] == '_') return fail(r->f, "Line %d: can't read a value", r->line);
    long long n = 0;
    for (; r->pos < r->len; r->pos++) {
        char c = r->s[r->pos];
        if (c == '_') continue;
        int d = c >= '0' && c <= '9' ? c - '0' : base == 16 && isxdigit((unsigned char) c) ? tolower((unsigned char) c) - 'a' + 10 : -1;
        if (d < 0) break;
        if (n > 0xFFFFFFFFFFFFLL) return fail(r->f, "Line %d: a number is too big", r->line);
        n = n * base + d;
        digits++;
    }
    if (!digits || word_at(r, r->pos)) return fail(r->f, "Line %d: can't read a value", r->line);
    *v = (struct value) { .type = V_NUM, .num = neg ? -n : n };
    return true;
}

static struct table* table_of(const struct doc* d, const char* name) {
    for (int i = 0; i < d->count; i++)
        if (!strcmp(d->t[i].name, name)) return &d->t[i];
    return NULL;
}

static const struct entry* entry_of(const struct table* t, const char* key) {
    for (int i = 0; t && i < t->count; i++)
        if (!strcmp(t->e[i].key, key)) return &t->e[i];
    return NULL;
}

static bool parse(const char* text, size_t len, struct doc* d, struct fault* f) {
    if (len > PD_KIT_TOML_MAX) return fail(f, "The kit's file is too big");
    if (memchr(text, 0, len)) return fail(f, "The kit's file isn't text");
    d->t = calloc(TABLES_MAX, sizeof *d->t);
    if (!d->t || !(d->t[0].name = dup_n("", 0))) return fail(f, "Out of memory");
    d->count = 1;
    struct table* cur = &d->t[0];
    int n = 0;
    for (size_t at = 0; at <= len;) {
        const char* nl = at < len ? memchr(text + at, '\n', len - at) : NULL;
        size_t end = nl ? (size_t) (nl - text) : len, a = at;
        at = end + 1;
        if (++n > TOML_LINES) return fail(f, "The kit's file has too many lines");
        while (a < end && isspace((unsigned char) text[a])) a++;
        while (end > a && isspace((unsigned char) text[end - 1])) end--;
        if (end - a > LINE_CHARS) return fail(f, "Line %d is too long", n);
        if (a == end || text[a] == '#') continue;
        if (text[a] == '[') {
            size_t b = a + 1;
            while (b < end && (key_char(text[b]) || text[b] == '.')) b++;
            bool ok = b == end - 1 && text[b] == ']' && b > a + 1 && text[a + 1] != '.' && text[b - 1] != '.';
            for (size_t i = a + 1; ok && i + 1 < b; i++) ok = !(text[i] == '.' && text[i + 1] == '.');
            if (!ok) return fail(f, "Line %d isn't a table's name", n);
            char* name = dup_n(text + a + 1, b - a - 1);
            if (!name) return fail(f, "Out of memory");
            if (table_of(d, name) || d->count >= TABLES_MAX) {
                bool twice = d->count < TABLES_MAX;
                free(name);
                return twice ? fail(f, "Line %d: a table is opened twice", n) : fail(f, "The kit has too many tables");
            }
            cur = &d->t[d->count++];
            cur->name = name;
            cur->line = n;
            continue;
        }
        struct reader r = { text + a, 0, end - a, n, f };
        char* key = read_key(&r);
        if (!key) return fail(f, "Line %d: can't read it (one `key = value` a line)", n);
        struct value v = { 0 };
        bool ok = read_value(&r, &v, 0);
        skip_ws(&r);
        if (ok && r.pos < r.len && r.s[r.pos] != '#') ok = fail(f, "Line %d: something after the value", n);
        if (ok && entry_of(cur, key)) ok = fail(f, "Line %d: `%.40s` is set twice", n, key);
        if (ok && cur->count >= KEYS_MAX) ok = fail(f, "Line %d: too many keys in one table", n);
        if (ok && (cur->count & (cur->count - 1)) == 0) {
            struct entry* e = realloc(cur->e, (cur->count ? (size_t) cur->count * 2 : 1) * sizeof *e);
            if (e) cur->e = e;
            else ok = fail(f, "Out of memory");
        }
        if (!ok) {
            free(key);
            value_free(&v);
            return false;
        }
        cur->e[cur->count++] = (struct entry) { key, v, n };
    }
    return true;
}

// ---- What a kit's pointers point at: kept in one list, freed with it ---------------------------------------------------

struct block { struct block* next; };
struct own {
    struct block* blocks;
    struct pd_text text;
};

static void* keep(struct pd_kit* k, size_t size) {
    struct own* o = k->own;
    struct block* b = calloc(1, sizeof(struct block) + 8 + size); // the payload on 16 bytes, whatever the pointer's size
    if (!b) return NULL;
    b->next = o->blocks;
    o->blocks = b;
    return (char*) b + (sizeof(struct block) + 7) / 8 * 8;
}

static char* keep_text(struct pd_kit* k, const char* s) {
    size_t n = strlen(s) + 1;
    char* d = keep(k, n);
    if (d) memcpy(d, s, n);
    return d;
}

void pd_kit_free(struct pd_kit* k) {
    if (!k) return;
    struct own* o = k->own;
    while (o && o->blocks) {
        struct block* b = o->blocks;
        o->blocks = b->next;
        free(b);
    }
    free(o);
    free(k);
}

// ---- [config]: the base's struct, with the kit's fields on top ---------------------------------------------------------

struct build { struct pd_kit* k; const struct doc* d; struct fault* f; };

static bool is_none(const struct value* v) { return v->type == V_STR && !strcmp(v->str, "none"); }

static const struct value* inline_of(const struct value* v, const char* key) {
    for (int i = 0; v->type == V_INLINE && i < v->count; i++)
        if (!strcmp(v->keys[i], key)) return &v->items[i];
    return NULL;
}

// A name given as 'NAME' or { ref = 'NAME' }.
static const char* name_of(const struct value* v) {
    if (v->type == V_STR) return v->str;
    const struct value* r = v->count == 1 ? inline_of(v, "ref") : NULL;
    if (!r && v->count == 1) r = inline_of(v, "kotlin");
    return r && r->type == V_STR ? r->str : NULL;
}

static void put_num(struct pd_config* c, const struct pd_kit_field* f, long long n) {
    char* at = (char*) c + f->off;
    if (f->none != PD_KIT_NO_NONE && n == f->none) n = 0;
    if (f->kind == PD_KF_BOOL) *(bool*) at = n != 0;
    else if (f->size == 1) *(uint8_t*) at = (uint8_t) n;
    else if (f->size == 2) { uint16_t v = (uint16_t) n; memcpy(at, &v, 2); }
    else if (f->size == 4) { uint32_t v = (uint32_t) n; memcpy(at, &v, 4); }
}

// Nothing set it: the app's default.
static void put_default(struct pd_config* c, const struct pd_kit_field* f) {
    char* at = (char*) c + f->off;
    memset(at, 0, f->size);
    if (f->ptr && f->size == sizeof(void*)) memcpy(at, &f->ptr, sizeof f->ptr);
    else if (f->kind == PD_KF_NUMBER || f->kind == PD_KF_BOOL || (f->kind == PD_KF_NAMED && f->size <= 4)) put_num(c, f, f->def);
}

static bool under(const char* path, const char* prefix) {
    size_t n = strlen(prefix);
    return !strncmp(path, prefix, n) && path[n] == '.';
}

static void copy_record(struct pd_config* c, const char* prefix, const struct pd_config* from) {
    for (const struct pd_kit_field* f = pd_kit_fields; f->path; f++)
        if (under(f->path, prefix)) {
            if (from) memcpy((char*) c + f->off, (const char*) from + f->off, f->size);
            else put_default(c, f);
        }
}

static const struct pd_config* base_config(const char* key) {
    for (const struct pd_kit_base* b = pd_kit_bases; b->key; b++)
        if (!strcmp(b->key, key)) return b->cfg;
    return NULL;
}

static bool bad(struct build* b, const struct entry* e, const char* path, const char* what) {
    return fail(b->f, "Line %d: `config.%s` %s", e->line, path, what);
}

static bool number(struct build* b, const struct entry* e, const char* path, const struct value* v, long long* out) {
    if (v->type != V_NUM) return bad(b, e, path, "should be a number");
    size_t n = strlen(e->key);
    bool crc = (n > 3 && !strcmp(e->key + n - 3, "Crc")) || (n > 4 && !strcmp(e->key + n - 4, "Crcs")) || !strcmp(e->key, "statusMask") ||
               !strcmp(e->key, "magic");
    if (crc ? v->num < 0 || v->num > 0xFFFFFFFFLL : v->num < -0x10000 || v->num > 0x0E00FFFF) return bad(b, e, path, "is out of range");
    *out = v->num;
    return true;
}

static bool item_descs(struct build* b, const struct entry* e, const char* path, const struct value* v, const struct pd_item_descs** out,
                       int depth) {
    if (v->type != V_INLINE || depth > NESTING) return bad(b, e, path, "should be an inline table");
    struct pd_item_descs d = { .idOff = -1 };
    const struct value* preset = inline_of(v, "preset");
    if (preset) {
        bool ja = preset->type == V_STR && !strcmp(preset->str, "japanese");
        if (!ja && (preset->type != V_STR || strcmp(preset->str, "vanilla"))) return bad(b, e, path, "has no such preset");
        d = ja ? (struct pd_item_descs) { .stride = 40, .descOff = 0x10, .idOff = 0x0A } : (struct pd_item_descs) { .stride = 44, .descOff = 0x14, .idOff = 0x0E };
    }
    for (int i = 0; i < v->count; i++) {
        const char* key = v->keys[i];
        if (!strcmp(key, "preset")) continue;
        if (!strcmp(key, "next")) {
            if (!is_none(&v->items[i]) && !item_descs(b, e, path, &v->items[i], &d.next, depth + 1)) return false;
            continue;
        }
        long long n;
        if (!number(b, e, path, &v->items[i], &n)) return false;
        if (!strcmp(key, "base")) d.base = (uint32_t) n;
        else if (!strcmp(key, "stride")) d.stride = (int) n;
        else if (!strcmp(key, "descOff")) d.descOff = (int) n;
        else if (!strcmp(key, "idOff")) d.idOff = (int) n;
        else if (!strcmp(key, "first")) d.first = (int) n;
        else if (!strcmp(key, "count")) d.count = (int) n;
        else return bad(b, e, path, "has a part it can't have");
    }
    if (!d.base || !d.stride) return bad(b, e, path, "needs base and stride (or a preset)");
    struct pd_item_descs* own = keep(b->k, sizeof *own);
    if (!own) return fail(b->f, "Out of memory");
    *own = d;
    *out = own;
    return true;
}

static bool pockets(struct build* b, const struct entry* e, const char* path, const struct pd_kit_field* f) {
    static const char* const NAMES[] = { "ITEMS", "POKE_BALLS", "TM_HM", "BERRIES", "KEY_ITEMS", "MEDICINE", "MAIL", "BATTLE_ITEMS", "MEGA_STONES" };
    static const uint8_t IDS[] = { PD_POCKET_ITEMS, PD_POCKET_BALLS, PD_POCKET_TMHM, PD_POCKET_BERRIES, PD_POCKET_KEY, PD_POCKET_MEDICINE,
                                   PD_POCKET_MAIL, PD_POCKET_BATTLE_ITEMS, PD_POCKET_MEGA_STONES };
    struct pd_config* c = &b->k->cfg;
    uint8_t order[PD_BAG_POCKETS_MAX] = { 0 };
    int n = 0;
    if (e->v.type == V_ARR) {
        if (e->v.count < 1 || e->v.count > PD_BAG_POCKETS_MAX) return bad(b, e, path, "has 1 to 12 pockets here");
        for (n = 0; n < e->v.count; n++) {
            int p = -1;
            for (int i = 0; e->v.items[n].type == V_STR && i < (int) (sizeof IDS); i++)
                if (!strcmp(NAMES[i], e->v.items[n].str)) p = IDS[i];
            if (p < 0) return bad(b, e, path, "lists pockets by name (ITEMS, POKE_BALLS, TM_HM, BERRIES, KEY_ITEMS...)");
            order[n] = (uint8_t) p;
        }
    } else {
        const char* name = name_of(&e->v);
        const struct pd_kit_order* o = pd_kit_orders;
        while (o->name && (!name || strcmp(o->name, name))) o++;
        if (!o->name) return bad(b, e, path, "names a bag this version doesn't have");
        memcpy(order, o->pockets, sizeof order);
        n = o->count;
    }
    (void) f;
    memcpy(c->bagOrder, order, sizeof order);
    c->bagCount = n;
    return true;
}

// A layout spelled out ([config.battleMonLayout]...): each number's name, place and default in the C struct.
struct part { const char* name; size_t off; int kind; long long def; }; // kind: 0 int, 1 bool, 2 u32, 3 read by the app alone
#define NEEDED (-0x7FFFFFFFLL)
#define P(T, n, m, kind, def) { n, offsetof(struct T, m), kind, def }
static const struct part PARTY_PARTS[] = {
    P(pd_party_layout, "size", size, 0, 100), P(pd_party_layout, "status", status, 0, 80), P(pd_party_layout, "level", level, 0, 84),
    P(pd_party_layout, "hp", hp, 0, 86), P(pd_party_layout, "maxHp", maxHp, 0, 88), P(pd_party_layout, "flags", flags, 0, 19),
    P(pd_party_layout, "eggMask", eggMask, 0, 4), P(pd_party_layout, "plainBox", plainBox, 0, 32),
    P(pd_party_layout, "plainSpeciesMask", plainSpeciesMask, 2, 0xFFFF), P(pd_party_layout, "plainItemMask", plainItemMask, 2, 0xFFFF),
    P(pd_party_layout, "plainExp", plainExp, 1, 0), P(pd_party_layout, "hpBits", hpBits, 0, 16), P(pd_party_layout, "statusShift", statusShift, 0, 0),
    P(pd_party_layout, "statusMask", statusMask, 2, 0xFFFFFFFFLL), P(pd_party_layout, "eggInIvWord", eggInIvWord, 1, 0),
    P(pd_party_layout, "hasStats", hasStats, 1, -1), P(pd_party_layout, "natureModifier", natureModifier, 1, 1),
    P(pd_party_layout, "natureInSheen", natureInSheen, 1, 0),
    P(pd_party_layout, "nicknameOff", nicknameOff, 0, 8), P(pd_party_layout, "nicknameLen", nicknameLen, 0, 10), P(pd_party_layout, "rowe", rowe, 1, 0),
    P(pd_party_layout, "eliteRedux", eliteRedux, 1, 0), P(pd_party_layout, "monomythKey", monomythKey, 1, 0),
    P(pd_party_layout, "packedAttacks", packedAttacks, 1, 0), P(pd_party_layout, "shinyBelow", shinyBelow, 0, 0),
    P(pd_party_layout, "shinyModifier", shinyModifier, 0, 0), P(pd_party_layout, "shinyBits", shinyBits, 0, 0),
    P(pd_party_layout, "shinyBitsMask", shinyBitsMask, 2, 0), { "language", 0, 3, 0 }, { "packedExpansionNickname", 0, 3, 0 }, { NULL, 0, 0, 0 },
};
static const struct part BATTLE_PARTS[] = {
    P(pd_battle_layout, "size", size, 0, NEEDED), P(pd_battle_layout, "species", species, 0, 0), P(pd_battle_layout, "moves", moves, 0, NEEDED),
    P(pd_battle_layout, "type1", type1, 0, NEEDED), P(pd_battle_layout, "type2", type2, 0, NEEDED), P(pd_battle_layout, "pp", pp, 0, NEEDED),
    P(pd_battle_layout, "hp", hp, 0, NEEDED), P(pd_battle_layout, "level", level, 0, NEEDED), P(pd_battle_layout, "maxHp", maxHp, 0, NEEDED),
    P(pd_battle_layout, "status1", status, 0, NEEDED), P(pd_battle_layout, "speciesMask", speciesMask, 2, 0xFFFF),
    P(pd_battle_layout, "ability", ability, 0, 0x20), P(pd_battle_layout, "abilityU16", abilityU16, 1, 0), P(pd_battle_layout, "item", item, 0, 0x2E),
    P(pd_battle_layout, "stats", stats, 0, 2), P(pd_battle_layout, "statStages", stages, 0, 0x18), P(pd_battle_layout, "personality", personality, 0, 0),
    P(pd_battle_layout, "otId", otId, 0, 0), { "type3", 0, 3, 0 }, { NULL, 0, 0, 0 },
};
static const struct part DEX_PARTS[] = {
    P(pd_dex_x, "stride", stride, 0, NEEDED), P(pd_dex_x, "catchRateOff", catchRateOff, 0, 8), P(pd_dex_x, "genderOff", genderOff, 0, 18),
    P(pd_dex_x, "eggGroupsOff", eggGroupsOff, 0, 22), P(pd_dex_x, "abilitiesOff", abilitiesOff, 0, 24), P(pd_dex_x, "categoryOff", categoryOff, 0, 31),
    P(pd_dex_x, "natDexOff", natDexOff, 0, 60), P(pd_dex_x, "descriptionOff", descriptionOff, 0, 76), P(pd_dex_x, "frontPicOff", frontPicOff, 0, 88),
    P(pd_dex_x, "paletteOff", paletteOff, 0, NEEDED), P(pd_dex_x, "footprintOff", footprintOff, 0, -1), P(pd_dex_x, "levelUpOff", levelUpOff, 0, -1),
    P(pd_dex_x, "teachableOff", teachableOff, 0, -1), P(pd_dex_x, "evolutionsOff", evolutionsOff, 0, -1), { NULL, 0, 0, 0 },
};
static const struct part WILD_PARTS[] = {
    P(pd_wild_layout, "stride", stride, 0, NEEDED), P(pd_wild_layout, "land", land, 0, 0), P(pd_wild_layout, "water", water, 0, 1),
    P(pd_wild_layout, "rockSmash", rockSmash, 0, 2), P(pd_wild_layout, "fishing", fishing, 0, 3), { "sand", 0, 3, 0 }, { "odds", 0, 3, 0 }, { NULL, 0, 0, 0 },
};
static const struct shape { const char* path; const struct part* parts; size_t size; } SHAPES[] = {
    { "partyMonLayout", PARTY_PARTS, sizeof(struct pd_party_layout) }, { "battleMonLayout", BATTLE_PARTS, sizeof(struct pd_battle_layout) },
    { "pokedex.expansion", DEX_PARTS, sizeof(struct pd_dex_x) }, { "guideTables.wildLayout", WILD_PARTS, sizeof(struct pd_wild_layout) },
};

static const struct pd_kit_field* field_at(const char* path) {
    for (const struct pd_kit_field* f = pd_kit_fields; f->path; f++)
        if (!strcmp(f->path, path)) return f;
    return NULL;
}

static const struct pd_kit_value* value_named(const char* name) {
    for (const struct pd_kit_value* v = pd_kit_values; name && v->name; v++)
        if (!strcmp(v->name, name)) return v;
    return NULL;
}

static void put_part(char* at, int kind, long long n) {
    if (kind == 1) *(bool*) at = n != 0;
    else if (kind == 2) { uint32_t v = (uint32_t) n; memcpy(at, &v, 4); }
    else if (kind == 0) { int v = (int) n; memcpy(at, &v, sizeof v); }
}

// [t] (a table under [config]) spells out the layout at [path]. [from]: the layout it starts from, NULL = the defaults.
static bool shape(struct build* b, const struct table* t, const struct shape* s, const void* from) {
    char* out = keep(b->k, s->size);
    if (!out) return fail(b->f, "Out of memory");
    const struct entry* base = entry_of(t, "base");
    if (base) {
        const struct pd_kit_value* v = value_named(name_of(&base->v));
        if (!v || !v->ptr) return bad(b, base, s->path, "builds on a layout this version doesn't have");
        from = v->ptr;
    }
    if (from) memcpy(out, from, s->size);
    bool stats = false;
    for (const struct part* p = s->parts; p->name; p++) {
        const struct entry* e = entry_of(t, p->name);
        if (p->kind == 3) continue;
        if (!e) {
            if (from) continue;
            if (p->def == NEEDED) return fail(b->f, "[%s] needs %s", t->name, p->name);
            put_part(out + p->off, p->kind, p->def);
            continue;
        }
        if (!strcmp(p->name, "hasStats")) stats = true;
        long long n = e->v.num;
        if (p->kind == 1 ? e->v.type != V_BOOL : !is_none(&e->v) && !number(b, e, s->path, &e->v, &n))
            return b->f->set ? false : bad(b, e, s->path, "should be true or false");
        if (is_none(&e->v)) n = -1;
        // -1 is the app's "not mapped" for these, 0 here.
        if (n == -1 && (!strcmp(p->name, "personality") || !strcmp(p->name, "otId") || !strcmp(p->name, "shinyBits"))) n = 0;
        put_part(out + p->off, p->kind, n);
    }
    for (int i = 0; i < t->count; i++) {
        bool known = !strcmp(t->e[i].key, "base");
        for (const struct part* p = s->parts; !known && p->name; p++) known = !strcmp(p->name, t->e[i].key);
        if (!known) return bad(b, &t->e[i], s->path, "has a part it can't have");
    }
    if (s->parts == PARTY_PARTS && !from && !stats) ((struct pd_party_layout*) out)->hasStats = ((struct pd_party_layout*) out)->size == 100;
    if (s->parts == BATTLE_PARTS && !from) ((struct pd_battle_layout*) out)->facts = true;
    memcpy((char*) &b->k->cfg + field_at(s->path)->off, &out, sizeof out);
    return true;
}

static bool set_field(struct build* b, const struct pd_kit_field* f, const struct entry* e) {
    struct pd_config* c = &b->k->cfg;
    char* at = (char*) c + f->off;
    const struct value* v = &e->v;
    const struct value* from = inline_of(v, "from");
    if (from) { // { from = <config>, field = <name> }
        const struct value* name = inline_of(v, "field");
        const struct pd_config* src = from->type == V_STR ? base_config(from->str) : NULL;
        const struct pd_kit_field* sf = name ? (name->type == V_STR ? field_at(name->str) : NULL) : field_at(e->key);
        if (!src || !sf || sf->size != f->size) return bad(b, e, f->path, "takes a value this version doesn't have");
        memcpy(at, (const char*) src + sf->off, f->size);
        return true;
    }
    long long n;
    switch (f->kind) {
    case PD_KF_NUMBER:
        if (is_none(v)) memset(at, 0, f->size);
        else {
            const struct pd_kit_value* named = value_named(name_of(v));
            if (named && !named->ptr) n = named->num;
            else if (!number(b, e, f->path, v, &n)) return false;
            put_num(c, f, n);
        }
        return true;
    case PD_KF_BOOL:
        if (v->type != V_BOOL) return bad(b, e, f->path, "should be true or false");
        put_num(c, f, v->num);
        return true;
    case PD_KF_TEXT: {
        char* s = v->type == V_STR && !is_none(v) ? keep_text(b->k, v->str) : NULL;
        if (v->type != V_STR) return bad(b, e, f->path, "should be a string");
        memcpy(at, &s, sizeof s);
        return true;
    }
    case PD_KF_LIST:
    case PD_KF_PAIRS: {
        size_t one = (size_t) f->none, per = f->kind == PD_KF_PAIRS ? 2 : 1, max = f->size / one;
        if (v->type != V_ARR) return bad(b, e, f->path, "should be a list");
        if ((size_t) v->count > max) return bad(b, e, f->path, "has more than this version reads");
        memset(at, 0, f->size);
        for (int i = 0; i < v->count; i++) {
            const struct value* item = &v->items[i];
            if (per == 2 && (item->type != V_ARR || item->count != 2)) return bad(b, e, f->path, "should be [[key, value], ...]");
            for (size_t k = 0; k < per; k++) {
                if (!number(b, e, f->path, per == 2 ? &item->items[k] : item, &n)) return false;
                uint32_t w = (uint32_t) n;
                uint8_t byte = (uint8_t) n;
                if (one / per == 1) at[(size_t) i * one + k] = (char) byte;
                else if (one / per == 2) { uint16_t half = (uint16_t) n; memcpy(at + (size_t) i * one + k * 2, &half, 2); }
                else memcpy(at + (size_t) i * one + k * 4, &w, 4);
            }
        }
        return true;
    }
    case PD_KF_POCKETS:
        return pockets(b, e, f->path, f);
    case PD_KF_ITEM_DESCS:
        if (is_none(v)) {
            memset(at, 0, f->size);
            return true;
        }
        return item_descs(b, e, f->path, v, (const struct pd_item_descs**) (void*) at, 0);
    default: // PD_KF_NAMED
        break;
    }
    if (f->size == sizeof(void*) || f->size <= 4) memset(at, 0, f->size);
    if (is_none(v)) return true;
    const char* name = name_of(v);
    if (!strcmp(f->path, "partyMonLayout")) {
        // pokeemerald-expansion 1.17's twelve-letter nicknames are a flag of their own here.
        c->longNicknames = name && !strcmp(name, "EXPANSION_LONG_NAME_PARTY_MON");
        if (c->longNicknames) name = "VANILLA_PARTY_MON";
    }
    const struct pd_kit_value* named = value_named(name);
    if (named && f->size == sizeof(void*) && named->ptr) memcpy(at, &named->ptr, sizeof named->ptr);
    else if (named && f->size <= 4 && !named->ptr) put_num(c, f, named->num);
    else if (!strcmp(f->path, "partyMonLayout") || !strcmp(f->path, "battleMonLayout")) return bad(b, e, f->path, "names a layout this version doesn't have");
    else {
        memset(at, 0, f->size); // a part of the game this version can't read: off rather than the base game's
        b->k->passedOver++;
    }
    return true;
}

// [t] ([config], or a record or build's under it) at [path] ("" = the config's own fields).
static bool apply(struct build* b, const struct table* t, const char* path, bool inherit) {
    struct pd_config* c = &b->k->cfg;
    const struct entry* base = entry_of(t, "base");
    if (*path) {
        for (size_t i = 0; i < sizeof SHAPES / sizeof *SHAPES; i++)
            if (!strcmp(SHAPES[i].path, path)) {
                const void* from = NULL;
                if (inherit) memcpy(&from, (char*) c + field_at(path)->off, sizeof from);
                return shape(b, t, &SHAPES[i], from);
            }
        if (base) {
            const char* name = name_of(&base->v);
            const struct pd_kit_record* r = pd_kit_records;
            while (r->name && (!name || strcmp(r->name, name) || strcmp(r->path, path))) r++;
            if (!r->name) return bad(b, base, path, "builds on a record this version doesn't have");
            copy_record(c, path, r->cfg);
        } else if (!inherit) copy_record(c, path, NULL);
    }
    for (int i = 0; i < t->count; i++) {
        const struct entry* e = &t->e[i];
        if (!strcmp(e->key, "base")) continue;
        char full[200];
        snprintf(full, sizeof full, "%s%s%s", path, *path ? "." : "", e->key);
        if (!strcmp(full, "shinyBelow")) {
            if (e->v.type != V_NUM || (e->v.num && (e->v.num < 8 || e->v.num > 4096))) return bad(b, e, full, "is 8 to 4096, or 0");
            b->k->shinyBelow = (int) e->v.num;
            continue;
        }
        const struct pd_kit_field* f = field_at(full);
        if (f) {
            if (!set_field(b, f, e)) return false;
            continue;
        }
        // A list this core reads element by element ("pokedex.flags.seenCopies.0").
        bool known = false;
        for (f = pd_kit_fields; f->path; f++) {
            if (!under(f->path, full)) continue;
            const char* rest = f->path + strlen(full) + 1;
            if (!known && !isdigit((unsigned char) *rest)) { // a record by name, or none
                const char* name = is_none(&e->v) ? NULL : name_of(&e->v);
                const struct pd_kit_record* r = pd_kit_records;
                while (r->name && (!name || strcmp(r->name, name) || strcmp(r->path, full))) r++;
                if (name && !r->name) return bad(b, e, full, "names a record this version doesn't have");
                copy_record(c, full, name ? r->cfg : NULL);
                known = true;
                break;
            }
            known = true;
            int at = atoi(rest);
            long long n = 0;
            if (!is_none(&e->v) && e->v.type != V_ARR) return bad(b, e, full, "should be a list");
            if (at < e->v.count && !number(b, e, full, &e->v.items[at], &n)) return false;
            put_num(c, f, n);
        }
        if (!known) b->k->passedOver++; // a value of the app's alone (or a newer one's)
    }
    // The records spelled out under it, after its own fields, each before what's under it.
    char prefix[260];
    snprintf(prefix, sizeof prefix, "%s.", t->name);
    size_t pn = strlen(prefix);
    for (int i = 0; i < b->d->count; i++) {
        const struct table* sub = &b->d->t[i];
        if (strncmp(sub->name, prefix, pn) || strchr(sub->name + pn, '.')) continue;
        char full[200];
        snprintf(full, sizeof full, "%s%s%s", path, *path ? "." : "", sub->name + pn);
        bool known = false;
        for (const struct pd_kit_field* f = pd_kit_fields; !known && f->path; f++) known = !strcmp(f->path, full) || under(f->path, full);
        bool shaped = false;
        for (size_t s = 0; s < sizeof SHAPES / sizeof *SHAPES; s++) shaped |= !strcmp(SHAPES[s].path, full);
        const struct pd_kit_field* own = field_at(full);
        if (own && !shaped) { // a layout spelled out that only the app can read that way (the PC's boxes): off
            memset((char*) c + own->off, 0, own->size);
            b->k->passedOver++;
            continue;
        }
        if (!known) {
            b->k->passedOver += sub->count;
            continue;
        }
        if (!apply(b, sub, full, inherit || (*path && base))) return false;
    }
    return true;
}

// Sizes and offsets the core reads by without asking again: inside their records and its buffers (the app's KitLayoutChecks).
static bool within(int off, int bytes, int size) { return off >= 0 && off + bytes <= size; }

// The PC, FLY, USE, TMs and trade evolutions write through these and call the game's own functions: every function's code is
// checked by its CRC32 before any call (fly_supported and the rest; a missing CRC never matches), and here every address is
// in the cart or the GBA's work RAM (the app's KitFieldChecks).
static bool field_addresses_ok(struct build* b) {
    for (const struct pd_kit_field* f = pd_kit_fields; f->path; f++) {
        const size_t n = strlen(f->path);
        if (!under(f->path, "fieldItems") || f->kind != PD_KF_NUMBER || f->size != 4 || (n > 3 && !strcmp(f->path + n - 3, "Crc"))) continue;
        uint32_t a;
        memcpy(&a, (const char*) &b->k->cfg + f->off, 4);
        if (a < 0x01000000u || a > 0xFF000000u) continue; // a number, not an address
        if ((a >= 0x02000000u && a < 0x02040000u) || (a >= 0x03000000u && a < 0x03008000u) || (a >= 0x08000000u && a < 0x0E000000u)) continue;
        return fail(b->f, "[config.%s] isn't in the game's cart or memory", f->path);
    }
    return true;
}

static bool layouts_ok(struct build* b) {
    if (!field_addresses_ok(b)) return false;
    const struct pd_config* c = &b->k->cfg;
    const struct pd_party_layout* p = c->partyLayout;
    if (p) {
        bool packed = p->rowe || p->eliteRedux;
        if (p->size < (packed ? 0x4C : 0x50) || p->size > 128 || !within(p->status, 4, p->size) || !within(p->level, 1, p->size) ||
            !within(p->hp, 2, p->size) || !within(p->maxHp, p->hasStats ? 12 : 2, p->size) || !within(p->flags, 1, p->size) ||
            !within(p->plainBox, 0x2C, p->size) || !within(p->shinyModifier, 1, p->size) || !within(p->shinyBits, 1, p->size) ||
            p->nicknameLen < 1 || p->nicknameLen > 20 || !within(p->nicknameOff, p->nicknameLen, p->size) || p->hpBits < 1 || p->hpBits > 16 ||
            p->statusShift < 0 || p->statusShift > 31)
            return fail(b->f, "[config.partyMonLayout] has a part outside its record");
    }
    const struct pd_battle_layout* m = c->battleLayout;
    if (m && (m->size < 0x40 || m->size > 0x98 || !within(m->species, 2, m->size) || !within(m->moves, 8, m->size) || !within(m->type1, 1, m->size) ||
              !within(m->type2, 1, m->size) || !within(m->pp, 4, m->size) || !within(m->hp, 2, m->size) || !within(m->level, 1, m->size) ||
              !within(m->maxHp, 2, m->size) || !within(m->status, 4, m->size) || !within(m->personality, 4, m->size) || !within(m->otId, 4, m->size) ||
              !within(m->ability, 2, m->size) || !within(m->item, 2, m->size) || !within(m->stats, 10, m->size) || !within(m->stages, 8, m->size)))
        return fail(b->f, "[config.battleMonLayout] has a part outside its record");
    const struct pd_dex_x* x = c->expansion;
    if (x) {
        const int need[] = { x->abilitiesOff, x->categoryOff, x->natDexOff, x->descriptionOff, x->frontPicOff, x->paletteOff, x->catchRateOff,
                             x->genderOff, x->eggGroupsOff };
        const int bytes[] = { 6, 13, 6, 4, 4, 4, 1, 1, 2 };
        bool ok = x->stride >= 0x20 && x->stride <= 0x400;
        for (size_t i = 0; ok && i < sizeof need / sizeof *need; i++) ok = within(need[i], bytes[i], x->stride);
        const int may[] = { x->footprintOff, x->levelUpOff, x->teachableOff, x->evolutionsOff };
        for (size_t i = 0; ok && i < sizeof may / sizeof *may; i++) ok = may[i] < 0 || within(may[i], 4, x->stride);
        if (!ok) return fail(b->f, "[config.pokedex.expansion] has a part outside its record");
    }
    const struct pd_wild_layout* w = c->wildLayout;
    if (w && (w->stride < 8 || w->stride > 0x100 || w->land > 63 || w->water > 63 || w->rockSmash > 63 || w->fishing > 63 || w->land < -1 ||
              w->water < -1 || w->rockSmash < -1 || w->fishing < -1))
        return fail(b->f, "[config.guideTables.wildLayout] has a part outside its record");
    if (c->dexEntries && !c->expansion) {
        int s = (int) c->dexEntryStride;
        if (s < 8 || s > 0x100 || !within(c->entryHeightOff, 4, s) || (c->entryDescOff >= 0 && !within(c->entryDescOff, 4, s)) ||
            (c->descriptionPage2Off >= 0 && !within(c->descriptionPage2Off, 4, s)) || c->entryCategoryLen < 0 || c->entryCategoryLen > 32 ||
            (!c->entryCategoryPtr && c->entryCategoryLen > s))
            return fail(b->f, "[config.pokedex]'s entries have a part outside their record");
    }
    if (c->regionalCount < 0 || c->regionalCount > PD_DEX_BYTES * 8 || c->abilityNameLength < 0 || c->abilityNameLength > 64 ||
        c->abilityNameStride < 0 || c->abilityNameStride > 256)
        return fail(b->f, "[config.pokedex] has a count this version can't read");
    if (c->trainerStride) {
        int s = c->trainerStride;
        if (s < 0x10 || s > 0x100 || !within(c->trainerNameOff, c->trainerNamePtr ? 4 : 1, s) || c->trainerNameLen < 0 || c->trainerNameLen > 64 ||
            !within(c->trainerSizeOff, 1, s) || !within(c->trainerPartyOff, 4, s) || (c->trainerHardPartyOff >= 0 && !within(c->trainerHardPartyOff, 4, s)))
            return fail(b->f, "[config.guideTables]' trainers have a part outside their record");
    }
    if (c->trainerMonStride) {
        int s = c->trainerMonStride;
        if (s < 8 || s > 0x100 || !within(c->trainerMonMovesOff, 8, s) || !within(c->trainerMonSpeciesOff, 2, s) || !within(c->trainerMonItemOff, 2, s) ||
            !within(c->trainerMonLevelOff, 1, s))
            return fail(b->f, "[config.guideTables]' trainer Pokémon have a part outside their record");
    }
    if (c->missionTable) {
        int s = c->missionStride > 0 ? c->missionStride : 16;
        if (c->missionMax < 0 || c->missionMax > 256 || s > 64 || c->missionFlagsCount < 0 || c->missionVarsCount < 0 || c->missionFlagsCount > 0x10000 ||
            c->missionVarsCount > 0x8000 ||
            (c->missionStride > 0 && (!within(c->missionNameOff, 4, s) || !within(c->missionTextOff, 4, s) || !within(c->missionUnlockOff, 2, s) ||
                                      !within(c->missionDoneOff, 2, s))))
            return fail(b->f, "[config.missions] has a part outside its record");
    }
    if (c->achievementsNeeded < 0 || c->achievementsNeeded > 128) return fail(b->f, "[config.trainerCard] has a count this version can't read");
    return true;
}

// ---- [names]: where the game's own names are, read from the player's ROM (the app's KitNames and KitText) ---------------

struct names {
    const struct table* t;
    uint32_t species, baseStats, moves, battleMoves, items, typeChart, mapSections;
    int speciesCount, speciesNameLength, speciesStride, speciesNameAt, baseStatsStride, typesAt, genderAt, growthAt, moveCount, moveNameLength,
        moveStride, moveNameAt, battleMovesStride, powerAt, typeAt, itemCount, itemStride, itemNameAt, itemNameLength, mapSectionCount,
        mapSectionFirst, mapSectionStride, mapSectionNameAt, mapSectionNameLength;
    bool speciesPointers, movePointers, movePacked, itemNamePointer, mapSectionNamePointer, mixedCase;
};

#define AT(m) offsetof(struct names, m)
static const struct { const char* key; size_t off; int def, lo, hi; } NAME_SIZES[] = {
    { "speciesCount", AT(speciesCount), 0, 0, COUNT_MAX }, { "speciesNameLength", AT(speciesNameLength), 11, 4, 32 },
    { "speciesStride", AT(speciesStride), 0, 0, 1024 }, { "speciesNameAt", AT(speciesNameAt), 0, 0, 1020 },
    { "baseStatsStride", AT(baseStatsStride), 28, 8, 1024 }, { "typesAt", AT(typesAt), 6, 0, 1022 }, { "genderAt", AT(genderAt), -1, 0, 1023 },
    { "growthAt", AT(growthAt), 19, 0, 1023 }, { "moveCount", AT(moveCount), 0, 0, COUNT_MAX }, { "moveNameLength", AT(moveNameLength), 13, 4, 32 },
    { "moveStride", AT(moveStride), 0, 0, 256 }, { "moveNameAt", AT(moveNameAt), 0, 0, 252 }, { "battleMovesStride", AT(battleMovesStride), 12, 4, 256 },
    { "powerAt", AT(powerAt), 1, 0, 255 }, { "typeAt", AT(typeAt), 2, 0, 255 }, { "itemCount", AT(itemCount), 0, 0, COUNT_MAX },
    { "itemStride", AT(itemStride), 44, 4, 256 }, { "itemNameAt", AT(itemNameAt), 0, 0, 252 }, { "itemNameLength", AT(itemNameLength), 14, 4, 32 },
    { "mapSectionCount", AT(mapSectionCount), 0, 0, COUNT_MAX }, { "mapSectionFirst", AT(mapSectionFirst), 0, 0, 1023 },
    { "mapSectionStride", AT(mapSectionStride), 8, 4, 64 }, { "mapSectionNameAt", AT(mapSectionNameAt), 4, 0, 60 },
    { "mapSectionNameLength", AT(mapSectionNameLength), 24, 4, 32 },
};
static const struct { const char* key; size_t off; } NAME_PLACES[] = {
    { "species", AT(species) }, { "baseStats", AT(baseStats) }, { "moves", AT(moves) }, { "battleMoves", AT(battleMoves) },
    { "items", AT(items) }, { "typeChart", AT(typeChart) }, { "mapSections", AT(mapSections) },
};
static const struct { const char* key; size_t off; } NAME_FLAGS[] = {
    { "speciesPointers", AT(speciesPointers) }, { "movePointers", AT(movePointers) }, { "movePacked", AT(movePacked) },
    { "itemNamePointer", AT(itemNamePointer) }, { "mapSectionNamePointer", AT(mapSectionNamePointer) }, { "mixedCase", AT(mixedCase) },
};
static const char* const TYPE_NAMES[] = { "Normal", "Fighting", "Flying", "Poison", "Ground", "Rock", "Bug", "Ghost", "Steel", "Fire", "Water",
                                          "Grass", "Electric", "Psychic", "Ice", "Dragon", "Dark", "Fairy" };

static bool read_names(const struct table* t, struct names* n, struct fault* f) {
    memset(n, 0, sizeof *n);
    n->t = t;
    n->mapSectionNamePointer = true;
    for (size_t i = 0; i < sizeof NAME_SIZES / sizeof *NAME_SIZES; i++) *(int*) ((char*) n + NAME_SIZES[i].off) = NAME_SIZES[i].def;
    for (int i = 0; i < t->count; i++) {
        const struct entry* e = &t->e[i];
        bool known = !strcmp(e->key, "typeNames");
        for (size_t k = 0; !known && k < sizeof NAME_PLACES / sizeof *NAME_PLACES; k++)
            if (!strcmp(e->key, NAME_PLACES[k].key)) {
                if (e->v.type != V_NUM || (e->v.num && (e->v.num < ROM_LO || e->v.num > ROM_HI))) return fail(f, "Line %d: `names.%s` isn't in the ROM", e->line, e->key);
                *(uint32_t*) ((char*) n + NAME_PLACES[k].off) = (uint32_t) e->v.num;
                known = true;
            }
        for (size_t k = 0; !known && k < sizeof NAME_SIZES / sizeof *NAME_SIZES; k++)
            if (!strcmp(e->key, NAME_SIZES[k].key)) {
                if (e->v.type != V_NUM || e->v.num < NAME_SIZES[k].lo || e->v.num > NAME_SIZES[k].hi)
                    return fail(f, "Line %d: `names.%s` is %d to %d", e->line, e->key, NAME_SIZES[k].lo, NAME_SIZES[k].hi);
                *(int*) ((char*) n + NAME_SIZES[k].off) = (int) e->v.num;
                known = true;
            }
        for (size_t k = 0; !known && k < sizeof NAME_FLAGS / sizeof *NAME_FLAGS; k++)
            if (!strcmp(e->key, NAME_FLAGS[k].key)) {
                if (e->v.type != V_BOOL) return fail(f, "Line %d: `names.%s` should be true or false", e->line, e->key);
                *(bool*) ((char*) n + NAME_FLAGS[k].off) = e->v.num != 0;
                known = true;
            }
        if (!known) return fail(f, "Line %d: `%.40s` isn't something [names] has", e->line, e->key);
    }
    // A name or a byte past its record's end would be the next one's.
    if ((n->speciesStride && !within(n->speciesNameAt, n->speciesPointers ? 4 : n->speciesNameLength, n->speciesStride)) ||
        (n->moveStride && !within(n->moveNameAt, n->movePointers ? 4 : n->moveNameLength, n->moveStride)) ||
        !within(n->typesAt, 2, n->baseStatsStride) || (n->genderAt >= 0 && !within(n->genderAt, 1, n->baseStatsStride)) ||
        !within(n->typeAt, n->movePacked ? 2 : 1, n->battleMovesStride) || !within(n->powerAt, 1, n->battleMovesStride) ||
        !within(n->itemNameAt, n->itemNamePointer ? 4 : n->itemNameLength, n->itemStride) ||
        !within(n->mapSectionNameAt, n->mapSectionNamePointer ? 4 : n->mapSectionNameLength, n->mapSectionStride))
        return fail(f, "[%s] has a name past its record's end", t->name);
    if (n->mapSectionFirst + n->mapSectionCount > 1024) return fail(f, "[%s]' map sections go past section 1023", t->name);
    return true;
}

static const uint8_t* rom_at(const struct pd_kit_rom* r, uint32_t addr, size_t len) {
    size_t off = addr - 0x08000000u;
    if (addr < 0x08000000u || off > r->size || len > r->size - off) return NULL;
    pk_rom_touch(r->rom + off, len);
    return r->rom + off;
}
static uint32_t u32(const uint8_t* p) { return (uint32_t) p[0] | (uint32_t) p[1] << 8 | (uint32_t) p[2] << 16 | (uint32_t) p[3] << 24; }

// The name in (or pointed at by) a record: false for an empty one or one that isn't text.
static bool rom_name(const struct pd_kit_rom* r, uint32_t table, int i, int stride, int at, int len, bool pointer, bool mixedCase, char* out,
                     size_t outLen) {
    const uint8_t* p = rom_at(r, table + (uint32_t) i * (uint32_t) stride + (uint32_t) at, pointer ? 4 : (size_t) len);
    if (p && pointer) p = rom_at(r, u32(p), (size_t) len);
    if (!p) return false;
    pd_gen3_text(p, (size_t) len, out, outLen);
    if (!out[0] || strstr(out, "\xEF\xBF\xBD")) return false;
    for (char* c = out; !mixedCase && *c; c++)
        if (*c >= 'a' && *c <= 'z') *c = (char) (*c - 'a' + 'A');
    return true;
}

static int at_least(int a, int b) { return a > b ? a : b; }

static bool build_text(struct build* b, const struct names* n, const struct pd_kit_rom* r) {
    struct pd_kit* k = b->k;
    struct pd_text* t = &((struct own*) k->own)->text;
    const struct pd_text* bt = k->base ? k->base->text : NULL;
    // The base game's own names, asked as it would be.
    struct pd_game bg = { .kind = k->firered ? PD_GAME_FIRERED : PD_GAME_EMERALD, .cfg = k->base ? k->base : &k->cfg };
    struct pd_config plain = *bg.cfg;
    if (!k->base) plain.text = NULL;
    bg.cfg = &plain;
    if (bt) *t = *bt;
    char name[64], buf[64];
    if (n->species || n->baseStats) {
        int count = at_least(n->speciesCount, bt && bt->species ? bt->speciesCount : pd_species_names_count);
        const char** own = keep(k, (size_t) count * sizeof *own);
        if (!own) return fail(b->f, "Out of memory");
        for (int id = 1; id < count; id++) {
            const char* s = NULL;
            int stride = n->speciesStride ? n->speciesStride : n->speciesPointers ? 4 : n->speciesNameLength;
            if (n->species && id < n->speciesCount &&
                rom_name(r, n->species, id, stride, n->speciesNameAt, n->speciesNameLength, n->speciesPointers, n->mixedCase, name, sizeof name))
                s = name;
            else if (*(s = pd_species_name(&bg, id, buf, sizeof buf)) == '#') s = NULL;
            own[id] = s ? keep_text(k, s) : NULL;
        }
        t->species = own;
        t->speciesCount = count;
        if (n->baseStats) {
            uint8_t (*types)[2] = keep(k, (size_t) count * 2);
            uint8_t* gender = n->genderAt >= 0 ? keep(k, (size_t) count) : NULL;
            if (!types || (n->genderAt >= 0 && !gender)) return fail(b->f, "Out of memory");
            for (int id = 0; id < count; id++) {
                const uint8_t* s = id && id < n->speciesCount ? rom_at(r, n->baseStats + (uint32_t) (id * n->baseStatsStride), (size_t) n->baseStatsStride) : NULL;
                int t1 = PD_TYPE_NONE, t2 = PD_TYPE_NONE, ratio = pd_gender_ratio(&bg, id);
                if (s) {
                    t1 = s[n->typesAt];
                    t2 = s[n->typesAt + 1];
                } else if (id) pd_species_type_pair(&bg, id, &t1, &t2);
                types[id][0] = (uint8_t) t1;
                types[id][1] = (uint8_t) t2;
                if (gender) gender[id] = s ? s[n->genderAt] : ratio < 0 ? 255 : (uint8_t) ratio;
            }
            t->speciesTypes = (const uint8_t (*)[2]) types;
            t->speciesTypesCount = count;
            if (gender) {
                t->genderRatios = gender;
                t->genderRatiosCount = count;
            }
        }
    }
    if (n->moves || n->battleMoves) {
        int count = at_least(n->moveCount, bt && bt->moves ? bt->movesCount : pd_moves_count);
        struct pd_move_info* own = keep(k, (size_t) count * sizeof *own);
        if (!own) return fail(b->f, "Out of memory");
        for (int id = 1; id < count; id++) {
            const char* s = NULL;
            int stride = n->moveStride ? n->moveStride : n->movePointers ? 4 : n->moveNameLength;
            if (n->moves && id < n->moveCount &&
                rom_name(r, n->moves, id, stride, n->moveNameAt, n->moveNameLength, n->movePointers, n->mixedCase, name, sizeof name))
                s = name;
            else if (!strncmp(s = pd_move_name(&bg, id, buf, sizeof buf), "MOVE#", 5)) continue;
            own[id] = (struct pd_move_info) { keep_text(k, s), pd_move_type(&bg, id), pd_move_power(&bg, id) };
            const uint8_t* m = n->battleMoves && id < n->moveCount
                ? rom_at(r, n->battleMoves + (uint32_t) (id * n->battleMovesStride), (size_t) n->battleMovesStride) : NULL;
            if (m && n->movePacked) {
                int bits = m[n->typeAt] | m[n->typeAt + 1] << 8;
                own[id].type = bits & 0x1F;
                own[id].power = bits >> 7;
            } else if (m) {
                own[id].type = m[n->typeAt];
                own[id].power = m[n->powerAt];
            }
        }
        t->moves = own;
        t->movesCount = count;
    }
    if (n->items) {
        int count = at_least(n->itemCount, bt && bt->items ? bt->itemsCount : k->firered ? pd_item_names_firered_count : pd_item_names_emerald_count);
        const char** own = keep(k, (size_t) count * sizeof *own);
        if (!own) return fail(b->f, "Out of memory");
        const char* const* retail = k->firered ? pd_item_names_firered : pd_item_names_emerald;
        int retailCount = k->firered ? pd_item_names_firered_count : pd_item_names_emerald_count;
        for (int id = 1; id < count; id++) {
            const char* s = NULL;
            if (id < n->itemCount && rom_name(r, n->items, id, n->itemStride, n->itemNameAt, n->itemNameLength, n->itemNamePointer, n->mixedCase, name, sizeof name))
                s = name;
            else if (bt && bt->items) s = id < bt->itemsCount ? bt->items[id] : NULL;
            else s = id < retailCount ? retail[id] : NULL;
            own[id] = s ? keep_text(k, s) : NULL;
        }
        t->items = own;
        t->itemsCount = count;
    }
    const struct entry* tn = entry_of(n->t, "typeNames");
    if (tn) {
        const char** own = keep(k, 64 * sizeof *own);
        if (!own) return fail(b->f, "Out of memory");
        int count = pd_type_count(&bg);
        for (int i = 0; i < 64 && i < count; i++) own[i] = *pd_type_name(&bg, i) ? pd_type_name(&bg, i) : NULL;
        if (tn->v.type != V_ARR) return fail(b->f, "Line %d: `names.typeNames` should be [[id, 'Name'], ...]", tn->line);
        for (int i = 0; i < tn->v.count; i++) {
            const struct value* p = &tn->v.items[i];
            const char* type = NULL;
            bool ok = p->type == V_ARR && p->count == 2 && p->items[0].type == V_NUM && p->items[0].num >= 0 && p->items[0].num < 64 && p->items[1].type == V_STR;
            for (size_t j = 0; ok && j < sizeof TYPE_NAMES / sizeof *TYPE_NAMES; j++)
                if (!strcmp(TYPE_NAMES[j], p->items[1].str)) type = TYPE_NAMES[j];
            if (!type) return fail(b->f, "Line %d: `names.typeNames` is [[id, 'Name'], ...], each one of the games' types", tn->line);
            own[p->items[0].num] = type;
            if (p->items[0].num >= count) count = (int) p->items[0].num + 1;
        }
        t->typeNames = own;
        t->typeNamesCount = count;
    }
    if (n->typeChart) {
        struct pd_type_pair* own = keep(k, 0x400 / 3 * sizeof *own);
        if (!own) return fail(b->f, "Out of memory");
        int count = 0;
        for (int i = 0; i + 2 < 0x400; i += 3) {
            const uint8_t* e = rom_at(r, n->typeChart + (uint32_t) i, 3);
            if (!e || e[0] == 0xFF) break;
            if (e[0] != 0xFE) own[count++] = (struct pd_type_pair) { e[0], e[1], e[2] * 10 };
        }
        if (count) {
            t->typeChart = own;
            t->typeChartCount = count;
        }
    }
    if (n->mapSections && n->mapSectionCount) {
        const char** own = keep(k, 1024 * sizeof *own);
        if (!own) return fail(b->f, "Out of memory");
        for (int id = 0; id < 1024; id++) {
            int i = id - n->mapSectionFirst;
            const char* s;
            if (i >= 0 && i < n->mapSectionCount &&
                rom_name(r, n->mapSections, i, n->mapSectionStride, n->mapSectionNameAt, n->mapSectionNameLength, n->mapSectionNamePointer, n->mixedCase, name, sizeof name))
                s = name;
            else s = pd_mapsec_name(&bg, id);
            own[id] = s && *s ? keep_text(k, s) : NULL;
        }
        t->mapsecs = own;
        t->mapsecsCount = 1024;
        t->mapsecsRom = false;
    }
    k->cfg.text = t;
    return true;
}

// ---- [map], [wide], [features], [battle] -------------------------------------------------------------------------------

static bool read_map(struct build* b, const struct table* t, const struct names* n) {
    struct pd_kit_map* m = &b->k->map;
    const struct entry* style = entry_of(t, "style");
    memset(m, 0, sizeof *m);
    const char* s = style && style->v.type == V_STR ? style->v.str : "";
    m->firered = !strcmp(s, "firered");
    if (!m->firered && strcmp(s, "emerald")) return fail(b->f, "[%s]'s style is 'emerald' or 'firered'", t->name);
    m->paletteColours = 48;
    m->firstColour = 112;
    m->gridW = 28, m->gridH = 15, m->gridX = 1, m->gridY = 2;
    m->gridNone = m->firered ? 0xC5 : 0xFF;
    m->regionsStart = 0x100;
    m->first = 0x58;
    m->sections = 109;
    const struct { const char* key; int* at; int lo, hi; } sizes[] = {
        { "tilesSize", &m->tilesSize, 0, 0x10000 }, { "tilemapSize", &m->tilemapSize, 0, 0x10000 }, { "paletteColours", &m->paletteColours, 1, 256 },
        { "firstColour", &m->firstColour, 0, 255 }, { "gridWidth", &m->gridW, 1, 64 }, { "gridHeight", &m->gridH, 1, 64 }, { "gridX", &m->gridX, 0, 30 },
        { "gridY", &m->gridY, 0, 20 }, { "gridNone", &m->gridNone, 0, 255 }, { "regionsStart", &m->regionsStart, 0, 0x100 }, { "first", &m->first, 0, 255 },
        { "sections", &m->sections, 1, 256 },
    };
    const struct { const char* key; uint32_t* at; } places[] = {
        { "tiles", &m->tiles }, { "tilemap", &m->tilemap }, { "palette", &m->palette }, { "grid", &m->grid }, { "names", &m->names },
        { "corners", &m->corners }, { "boxes", &m->dims }, { "regions", &m->regions },
    };
    for (int i = 0; i < t->count; i++) {
        const struct entry* e = &t->e[i];
        bool known = !strcmp(e->key, "style"), ok = true;
        for (size_t k = 0; !known && k < sizeof sizes / sizeof *sizes; k++)
            if (!strcmp(e->key, sizes[k].key)) {
                known = true;
                ok = e->v.type == V_NUM && e->v.num >= sizes[k].lo && e->v.num <= sizes[k].hi;
                if (ok) *sizes[k].at = (int) e->v.num;
            }
        for (size_t k = 0; !known && k < sizeof places / sizeof *places; k++)
            if (!strcmp(e->key, places[k].key)) {
                known = true;
                ok = e->v.type == V_NUM && e->v.num >= ROM_LO && e->v.num <= ROM_HI;
                if (ok) *places[k].at = (uint32_t) e->v.num;
            }
        if (!known && (!strcmp(e->key, "tilesPacking") || !strcmp(e->key, "tilemapPacking"))) {
            const char* p = e->v.type == V_STR ? e->v.str : "";
            int kind = !strcmp(p, "lz77") ? PD_KIT_LZ77 : !strcmp(p, "smol") ? PD_KIT_SMOL : !strcmp(p, "none") ? PD_KIT_PLAIN : -1;
            known = true;
            ok = kind >= 0;
            if (ok) *(e->key[5] == 'P' ? &m->tilesPacking : &m->tilemapPacking) = kind;
        }
        if (!known && (!strcmp(e->key, "tilemaps") || !strcmp(e->key, "grids"))) {
            bool grids = *e->key == 'g';
            known = true;
            ok = e->v.type == V_ARR && e->v.count >= 1 && e->v.count <= PD_KIT_SCREENS;
            for (int k = 0; ok && k < e->v.count; k++) {
                ok = e->v.items[k].type == V_NUM && e->v.items[k].num >= ROM_LO && e->v.items[k].num <= ROM_HI;
                if (ok) (grids ? m->grids : m->tilemaps)[k] = (uint32_t) e->v.items[k].num;
            }
            if (ok) *(grids ? &m->gridCount : &m->tilemapCount) = e->v.count;
        }
        if (!known || !ok) return fail(b->f, "Line %d: `%s.%.40s` isn't something a map has", e->line, t->name, e->key);
    }
    if (m->firered) {
        if (!m->tiles || !m->palette || !m->tilemapCount || !m->names || !m->corners || !m->dims || (m->gridCount && m->gridCount != m->tilemapCount))
            return fail(b->f, "[%s] needs tiles, palette, tilemaps, names, corners and boxes", t->name);
    } else {
        if (!m->tiles || !m->palette || !m->tilemap || !m->grid || m->firstColour + m->paletteColours > 256 ||
            (m->tilesPacking == PD_KIT_PLAIN && !m->tilesSize) || (m->tilemapPacking == PD_KIT_PLAIN && !m->tilemapSize))
            return fail(b->f, "[%s] needs tiles, tilemap, palette and grid", t->name);
        if (!n || !n->mapSections || !n->mapSectionCount) return fail(b->f, "A [map] takes its places from [names]' mapSections");
        m->boxes = n->mapSections;
        m->boxesStride = n->mapSectionStride;
        m->boxesFirst = n->mapSectionFirst;
        m->boxesCount = n->mapSectionCount;
    }
    b->k->hasMap = true;
    return true;
}

// FireRed's screens name their places too, for a kit whose [names] doesn't: a pointer a section.
static bool map_names(struct build* b, const struct pd_kit_rom* r) {
    const struct pd_kit_map* m = &b->k->map;
    struct pd_text* t = &((struct own*) b->k->own)->text;
    const char** own = keep(b->k, 512 * sizeof *own);
    if (!own) return fail(b->f, "Out of memory");
    char name[64];
    for (int i = 0; i < m->sections && m->first + i < 512; i++)
        if (rom_name(r, m->names, i, 4, 0, 24, true, true, name, sizeof name)) own[m->first + i] = keep_text(b->k, name);
    if (b->k->cfg.text != t && b->k->cfg.text) *t = *b->k->cfg.text;
    t->mapsecs = own;
    t->mapsecsCount = 512;
    t->mapsecsRom = false;
    b->k->cfg.text = t;
    return true;
}

static bool read_wide(struct build* b, const struct table* t) {
    static const char* const FIELDS[PD_KIT_WIDE_FIELDS] = { // KitWide.FIELDS: pk_wide.h's row, the addresses a kit may move
        "vmap", "map_header", "map_groups", "save_block1_ptr", "camera_offset", "object_events", "sprites", "coord_offset", "coord_offset_y",
        "sprite_order", "gmain", "controls_locked", "obj_gfx_info", "obj_palettes", "obj_facing", "sprite_pal_tags", "elevation_prio", NULL, NULL,
        NULL, NULL, NULL, NULL, "obj_gfx_tables", NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, "transition_ptr", "quest_log", "expanded_flags",
    };
    const struct entry* base = entry_of(t, "base");
    char* end = NULL;
    unsigned long crc = base && base->v.type == V_STR && strlen(base->v.str) == 8 ? strtoul(base->v.str, &end, 16) : 0;
    if (!crc || *end) return fail(b->f, "[%s]'s base is the CRC32 of a game EXPAND knows", t->name);
    b->k->wideBase = (uint32_t) crc;
    memset(b->k->wideSet, 0, sizeof b->k->wideSet);
    for (int i = 0; i < t->count; i++) {
        const struct entry* e = &t->e[i];
        if (e == base) continue;
        int at = -1;
        for (int k = 0; k < PD_KIT_WIDE_FIELDS; k++)
            if (FIELDS[k] && !strcmp(FIELDS[k], e->key)) at = k;
        long long v = e->v.num;
        bool ok = at >= 0 && e->v.type == V_NUM && (!v || (v >= 0x02000000 && v <= 0x0203FFFF) || (v >= 0x03000000 && v <= 0x03007FFF) || (v >= ROM_LO && v <= ROM_HI));
        if (!ok) return fail(b->f, "Line %d: `%s.%.40s` isn't an address EXPAND has", e->line, t->name, e->key);
        b->k->wideSet[at] = true;
        b->k->wide[at] = (uint32_t) v;
    }
    return true;
}

static bool read_features(struct build* b, const struct table* t) {
    static const char* const KEYS[] = { "wildEncounters", "instantText", "reusableTms", "hmFree", "expShare", "levelCap", "lowHpBeep", "fieldPoison", "pokemonCenter" };
    const struct entry* off = entry_of(t, "off");
    b->k->off = 0;
    for (int i = 0; off && i < off->v.count; i++)
        for (size_t k = 0; k < sizeof KEYS / sizeof *KEYS; k++)
            if (off->v.items[i].type == V_STR && !strcmp(off->v.items[i].str, KEYS[k])) b->k->off |= 1u << k;
    // A hint (where the app's search missed a helper's code) isn't read here: that helper stays off unless found.
    b->k->passedOver += t->count - (off != NULL);
    return true;
}

static bool read_battle(struct build* b, const struct table* t) {
    for (int i = 0; i < t->count; i++) {
        const struct entry* e = &t->e[i];
        if (e->v.type != V_BOOL) return fail(b->f, "Line %d: `%s.%.40s` should be true or false", e->line, t->name, e->key);
        if (!strcmp(e->key, "partyGrid")) b->k->cfg.partyMenuGrid = e->v.num != 0;
        else if (!strcmp(e->key, "plainMons")) b->k->plainMons = e->v.num != 0;
        else if (!strcmp(e->key, "nationalSpecies")) b->k->nationalSpecies = e->v.num != 0;
        else return fail(b->f, "Line %d: `%.40s` isn't something [battle] has", e->line, e->key);
    }
    return true;
}

// ---- The kit -----------------------------------------------------------------------------------------------------------

static const char* text_in(const struct table* t, const char* key) {
    const struct entry* e = entry_of(t, key);
    return e && e->v.type == V_STR ? e->v.str : NULL;
}

// Whether [key] (one string, or a list of them) holds [want], whatever the case.
static bool lists_text(const struct table* t, const char* key, const char* want) {
    const struct entry* e = entry_of(t, key);
    for (int i = 0; e && *want && i < (e->v.type == V_ARR ? e->v.count : 1); i++) {
        const struct value* v = e->v.type == V_ARR ? &e->v.items[i] : &e->v;
        const char *a = v->type == V_STR ? v->str : "", *c = want;
        while (*a && tolower((unsigned char) *a) == tolower((unsigned char) *c)) a++, c++;
        if (!*a && !*c) return true;
    }
    return false;
}

// [t]'s game ([game], or a build's, whose code and sizes default to the kit's): one of its hashes, its code and its size.
static bool is_game(const struct table* t, const struct table* parent, const struct pd_kit_rom* r) {
    char crc[9];
    snprintf(crc, sizeof crc, "%08x", (unsigned) r->crc32);
    if (!lists_text(t, "sha1", r->sha1) && !lists_text(t, "crc32", crc)) return false;
    const char* code = text_in(t, "code") ? text_in(t, "code") : text_in(parent, "code");
    if (code && strcmp(code, r->code)) return false;
    const struct entry* size = entry_of(t, "size") ? entry_of(t, "size") : entry_of(parent, "size");
    if (!size) return true;
    for (int i = 0; i < (size->v.type == V_ARR ? size->v.count : 1); i++) {
        const struct value* v = size->v.type == V_ARR ? &size->v.items[i] : &size->v;
        if (v->type == V_NUM && v->num == (long long) r->size) return true;
    }
    return false;
}

static bool label(const struct table* t, const char* key, char* out, size_t len, struct fault* f) {
    const char* s = text_in(t, key);
    size_t chars = 0;
    for (const char* p = s; p && *p; p++) chars += (*p & 0xC0) != 0x80;
    if (!s || !*s || chars > LABEL_CHARS) return fail(f, "[%s]'s %s should be 1 to %d characters", t->name, key, LABEL_CHARS);
    snprintf(out, len, "%s", s);
    return true;
}

// [names], [map]... of the kit, or the build's own in its place.
static const struct table* own_or(const struct doc* d, const char* build, const char* name) {
    char full[160];
    snprintf(full, sizeof full, "%s.%s", build, name);
    const struct table* t = *build ? table_of(d, full) : NULL;
    return t ? t : table_of(d, name);
}

static bool read_kit(struct pd_kit* k, const struct doc* d, const struct pd_kit_rom* r, struct fault* f, bool* mine, char* named) {
    const struct entry* format = entry_of(&d->t[0], "format");
    if (!format || format->v.type != V_NUM || format->v.num != 1) return fail(f, "This kit's format isn't one this version reads");
    const struct table *kit = table_of(d, "kit"), *game = table_of(d, "game");
    if (!kit || !game) return fail(f, "The kit has no [%s] table", kit ? "game" : "kit");
    if (!label(kit, "name", k->name, sizeof k->name, f) || !label(game, "title", k->title, sizeof k->title, f)) return false;
    if (named) snprintf(named, 260, "%s", k->name);
    const struct entry* version = entry_of(kit, "version");
    k->version = version && version->v.type == V_NUM ? (int) version->v.num : 0;
    if (text_in(kit, "id")) snprintf(k->id, sizeof k->id, "%s", text_in(kit, "id"));
    const char* engine = text_in(game, "engine");
    if (!engine) return fail(f, "[game] has no engine");
    if (strcmp(engine, "firered") && strcmp(engine, "emerald")) return true; // a DS kit: not read by this version, and no GBA game's

    // Which of its games this is: a build's own table first, else [game].
    char build[80] = "";
    const struct table* bt = NULL;
    int builds = 0;
    for (int i = 0; i < d->count; i++) {
        const struct table* t = &d->t[i];
        if (strncmp(t->name, "build.", 6) || strchr(t->name + 6, '.')) continue;
        if (++builds > BUILDS_MAX || strlen(t->name) >= sizeof build) return fail(f, "A kit has %d builds at most", BUILDS_MAX);
        if (!bt && is_game(t, game, r)) bt = t;
    }
    if (!bt && !is_game(game, game, r)) return true;
    *mine = true;
    if (pd_blocked_crc(r->crc32) || pd_blocked_sha1(r->sha1)) return fail(f, "This version can't use a kit for this game");
    if (bt) {
        snprintf(build, sizeof build, "%s", bt->name);
        if (text_in(bt, "title") && !label(bt, "title", k->title, sizeof k->title, f)) return false;
        if (text_in(bt, "engine")) engine = text_in(bt, "engine");
    }
    k->firered = !strcmp(engine, "firered");

    const struct table* config = table_of(d, "config");
    if (!config) return fail(f, "The kit has no [config] table");
    for (int i = 0; i < d->count; i++) { // a record under one that isn't there would never be read (the app's check too)
        const char *name = d->t[i].name, *dot = strrchr(name, '.');
        if (!dot || (strncmp(name, "config.", 7) && !strstr(name, ".config."))) continue;
        char parent[200];
        snprintf(parent, sizeof parent, "%.*s", (int) (dot - name), name);
        if (!table_of(d, parent)) return fail(f, "A kit has no [%.100s] table", name);
    }
    const char* base = text_in(config, "base");
    if (base) {
        k->base = base_config(base);
        if (!k->base) return fail(f, "It builds on a game this version doesn't read (%.60s)", base);
        snprintf(k->baseKey, sizeof k->baseKey, "%s", base);
        k->cfg = *k->base;
        k->cfg.partyFns = NULL; // USE, GIVE and TAKE call code at the base build's own addresses
    } else {
        for (const struct pd_kit_field* p = pd_kit_fields; p->path; p++) put_default(&k->cfg, p);
        static const char* const NEED[] = { "playerParty", "playerPartyCount", "gMain", "saveBlock1Ptr", "saveBlock2Ptr", "mapHeader" };
        for (size_t i = 0; i < sizeof NEED / sizeof *NEED; i++)
            if (!entry_of(config, NEED[i])) return fail(f, "`config.%s` must be set (the kit's config has no base)", NEED[i]);
    }
    struct build b = { k, d, f };
    if (!apply(&b, config, "", false)) return false;
    char path[96];
    snprintf(path, sizeof path, "%s.config", build);
    const struct table* more = *build ? table_of(d, path) : NULL;
    if (more && !apply(&b, more, "", true)) return false;
    if (!layouts_ok(&b)) return false;

    const struct table* t;
    struct names n;
    bool hasNames = false;
    if ((t = own_or(d, build, "names"))) {
        if (!read_names(t, &n, f) || !build_text(&b, &n, r)) return false;
        hasNames = true;
    }
    if ((t = own_or(d, build, "map")) && !read_map(&b, t, hasNames ? &n : NULL)) return false;
    if (k->hasMap && k->map.firered && !(hasNames && n.mapSections) && !map_names(&b, r)) return false;
    if ((t = own_or(d, build, "wide")) && !read_wide(&b, t)) return false;
    if ((t = own_or(d, build, "features")) && !read_features(&b, t)) return false;
    if ((t = own_or(d, build, "battle")) && !read_battle(&b, t)) return false;
    for (int i = 0; i < d->count; i++) {
        const char* s = d->t[i].name;
        size_t bn = strlen(build);
        if (bn && !strncmp(s, build, bn) && s[bn] == '.') s += bn + 1;
        k->ownGuide |= !strcmp(s, "guide") || !strncmp(s, "guide.", 6);
    }
    // The battle menus' cursors are written to: only where this ROM's own code has them too (the app's KitProof).
    if (k->cfg.actionCursor || k->cfg.moveCursor) {
        uint32_t found[PD_ES_COUNT] = { 0 };
        if (!pd_engine_sites_find(r->rom, r->size, found) || found[PD_ES_ACTION_CURSOR] != k->cfg.actionCursor ||
            found[PD_ES_MOVE_CURSOR] != k->cfg.moveCursor)
            k->cfg.actionCursor = k->cfg.moveCursor = 0;
    }
    return true;
}

struct pd_kit* pd_kit_read(const char* toml, size_t len, const struct pd_kit_rom* r, char* why, char* named) {
    struct fault f = { why, false };
    struct doc d = { 0 };
    struct pd_kit* k = calloc(1, sizeof *k);
    bool mine = false, ok = false;
    why[0] = 0;
    if (named) named[0] = 0;
    if (k && (k->own = calloc(1, sizeof(struct own)))) {
        k->shinyBelow = k->plainMons = k->nationalSpecies = -1;
        ok = parse(toml, len, &d, &f) && read_kit(k, &d, r, &f, &mine, named);
    }
    doc_free(&d);
    if (ok && mine) return k;
    pd_kit_free(k);
    return NULL;
}
