#include "pd_twl.h"

#include <stdio.h>
#include <string.h>

#define SECTION "SRLOADER"

// A key to set: [val] ([len] bytes), or NULL to take the key out.
struct kv {
    const char* key;
    const char* val;
    size_t len;
};

// A key's value as [ini] had it: [at] / [len] inside [ini], [had] = 0 when the section had no such key.
struct old {
    const char* at;
    size_t len;
    int had;
};

// The keys a launch sets, in the order they're added when missing.
static const char* const LAUNCH_KEYS[] = { "AUTORUNGAME", "ROM_PATH", "PREVIOUS_USED_DEVICE", "LAUNCH_TYPE" };
#define LAUNCH_KEY_COUNT 4

struct buf {
    char* p;
    size_t cap, len;
    int over;
};

static void put(struct buf* b, const char* s, size_t n) {
    if (b->len + n + 1 > b->cap) {
        b->over = 1;
        return;
    }
    memcpy(b->p + b->len, s, n);
    b->len += n;
}

static void puts_(struct buf* b, const char* s) {
    put(b, s, strlen(s));
}

// The line [ls, le) as "KEY = value": where the key ends and the value starts, -1 when it isn't one.
static int split_line(const char* ls, const char* le, size_t* keyLen, size_t* valAt) {
    const char* p = ls;
    while (p < le && (*p == ' ' || *p == '\t')) p++;
    const char* k = p;
    while (p < le && *p != '=' && *p != ' ' && *p != '\t') p++;
    size_t kl = (size_t) (p - k);
    while (p < le && (*p == ' ' || *p == '\t')) p++;
    if (p >= le || *p != '=' || !kl) return -1;
    p++;
    while (p < le && (*p == ' ' || *p == '\t')) p++;
    *keyLen = kl;
    *valAt = (size_t) (p - ls);
    return (int) (k - ls);
}

static int match(const char* ls, int keyAt, size_t keyLen, const struct kv* kvs, int n) {
    for (int i = 0; i < n; i++)
        if (strlen(kvs[i].key) == keyLen && !strncmp(ls + keyAt, kvs[i].key, keyLen)) return i;
    return -1;
}

// What a line is: end of its text (before \r\n) and where the next starts.
static const char* line_end(const char* ls, const char** next) {
    const char* nl = strchr(ls, '\n');
    const char* end = nl ? nl : ls + strlen(ls);
    *next = nl ? nl + 1 : end;
    if (end > ls && end[-1] == '\r') end--;
    return end;
}

static int in_section(const char* ls, const char* le, int* isHeader) {
    const char* p = ls;
    while (p < le && (*p == ' ' || *p == '\t')) p++;
    *isHeader = p < le && *p == '[';
    if (!*isHeader) return 0;
    size_t n = strlen(SECTION);
    return (size_t) (le - p) >= n + 2 && !strncmp(p + 1, SECTION, n) && p[n + 1] == ']';
}

// [ini] with each of [kvs] set in [SRLOADER] (or taken out: val NULL); [olds] (n entries, may be NULL) gets the values
// they had there.
static int set_keys(const char* ini, const struct kv* kvs, int n, char* out, size_t cap, struct old* olds) {
    int seen[8] = { 0 };
    int found = 0;
    size_t insertAt = 0;
    int crlf = strstr(ini, "\r\n") != NULL;
    const char* eol = crlf ? "\r\n" : "\n";
    if (olds) memset(olds, 0, (size_t) n * sizeof *olds);

    int inSec = 0;
    for (const char* ls = ini; *ls;) {
        const char* next;
        const char* le = line_end(ls, &next);
        int header;
        int is = in_section(ls, le, &header);
        if (header) {
            inSec = is;
            if (is) {
                found = 1;
                insertAt = (size_t) (next - ini);
            }
        } else if (inSec) {
            size_t kl, va;
            int ka = split_line(ls, le, &kl, &va);
            int hit = ka >= 0 ? match(ls, ka, kl, kvs, n) : -1;
            if (hit >= 0) {
                seen[hit] = 1;
                if (olds) {
                    size_t vl = (size_t) (le - ls) - va;
                    while (vl && (ls[va + vl - 1] == ' ' || ls[va + vl - 1] == '\t')) vl--;
                    olds[hit].at = ls + va;
                    olds[hit].len = vl;
                    olds[hit].had = 1;
                }
            }
            for (const char* q = ls; q < le; q++)
                if (*q != ' ' && *q != '\t') {
                    insertAt = (size_t) (next - ini);
                    break;
                }
        }
        ls = next;
    }

    struct buf b = { out, cap, 0, 0 };
    size_t total = strlen(ini);
    int inserted = 0, toAdd = 0;
    for (int i = 0; i < n; i++) toAdd += !seen[i] && kvs[i].val;
    inSec = 0;
    const char* ls = ini;
    for (;;) {
        if (found && !inserted && (size_t) (ls - ini) == insertAt) {
            inserted = 1;
            if (toAdd && insertAt && ini[insertAt - 1] != '\n') puts_(&b, eol);
            for (int i = 0; i < n; i++) {
                if (seen[i] || !kvs[i].val) continue;
                puts_(&b, kvs[i].key);
                puts_(&b, " = ");
                put(&b, kvs[i].val, kvs[i].len);
                puts_(&b, eol);
            }
        }
        if (!*ls) break;
        const char* next;
        const char* le = line_end(ls, &next);
        int header;
        int is = in_section(ls, le, &header);
        if (header) inSec = is;
        size_t kl, va;
        int ka = inSec && !header ? split_line(ls, le, &kl, &va) : -1;
        int hit = ka >= 0 ? match(ls, ka, kl, kvs, n) : -1;
        if (hit >= 0 && !kvs[hit].val) {
            // taken out: the line and its line end
        } else if (hit >= 0) {
            put(&b, ls, va);
            put(&b, kvs[hit].val, kvs[hit].len);
            put(&b, le, (size_t) (next - le));
        } else {
            put(&b, ls, (size_t) (next - ls));
        }
        ls = next;
    }
    if (!found && toAdd) {
        if (total && ini[total - 1] != '\n') puts_(&b, eol);
        puts_(&b, "[" SECTION "]");
        puts_(&b, eol);
        for (int i = 0; i < n; i++) {
            if (!kvs[i].val) continue;
            puts_(&b, kvs[i].key);
            puts_(&b, " = ");
            put(&b, kvs[i].val, kvs[i].len);
            puts_(&b, eol);
        }
    }
    if (b.over || b.len + 1 > b.cap) return -1;
    b.p[b.len] = 0;
    return (int) b.len;
}

int pd_twl_rom_path(const char* path, char* out, size_t cap) {
    if (strncmp(path, "sdmc:/", 6)) return 0;
    int n = snprintf(out, cap, "sd:/%s", path + 6);
    return n > 0 && (size_t) n < cap;
}

int pd_twl_launch_ini(const char* ini, const char* romPath, char* out, size_t cap, char* restore, size_t restoreCap) {
    const char* vals[LAUNCH_KEY_COUNT] = { "1", romPath, "0", "1" };
    struct kv kvs[LAUNCH_KEY_COUNT];
    for (int i = 0; i < LAUNCH_KEY_COUNT; i++) kvs[i] = (struct kv) { LAUNCH_KEYS[i], vals[i], strlen(vals[i]) };
    struct old olds[LAUNCH_KEY_COUNT];
    int n = set_keys(ini, kvs, LAUNCH_KEY_COUNT, out, cap, olds);
    if (n < 0) return -1;
    struct buf r = { restore, restoreCap, 0, 0 };
    for (int i = 0; i < LAUNCH_KEY_COUNT; i++) {
        puts_(&r, LAUNCH_KEYS[i]);
        if (olds[i].had) {
            puts_(&r, "=");
            put(&r, olds[i].at, olds[i].len);
        }
        puts_(&r, "\n");
    }
    if (r.over || !restoreCap) return -1;
    r.p[r.len] = 0;
    return n;
}

int pd_twl_restore_ini(const char* ini, const char* restore, char* out, size_t cap) {
    struct kv kvs[LAUNCH_KEY_COUNT];
    int n = 0, any = 0;
    for (const char* ls = restore; *ls;) {
        const char* next;
        const char* le = line_end(ls, &next);
        const char* eq = memchr(ls, '=', (size_t) (le - ls));
        size_t kl = (size_t) ((eq ? eq : le) - ls);
        for (int i = 0; i < LAUNCH_KEY_COUNT; i++) {
            if (strlen(LAUNCH_KEYS[i]) != kl || strncmp(ls, LAUNCH_KEYS[i], kl)) continue;
            any = 1;
            int dup = 0;
            for (int k = 0; k < n; k++) dup |= kvs[k].key == LAUNCH_KEYS[i];
            if (!dup) kvs[n++] = (struct kv) { LAUNCH_KEYS[i], eq ? eq + 1 : NULL, eq ? (size_t) (le - eq - 1) : 0 };
        }
        ls = next;
    }
    // A file from the first builds held only AUTORUNGAME's old value.
    if (!any) {
        const char* le;
        const char* next;
        le = line_end(restore, &next);
        kvs[0] = (struct kv) { "AUTORUNGAME", le > restore ? restore : "0", le > restore ? (size_t) (le - restore) : 1 };
        n = 1;
    }
    return set_keys(ini, kvs, n, out, cap, NULL);
}
