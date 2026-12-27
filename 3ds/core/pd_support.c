#include "pd_support.h"

#include <inttypes.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define HOUR PD_SUPPORT_HOUR
#define MIN_GAP (10 * HOUR)
#define MAX_STEP 60000
#define SAVE_AT 30000

static const int ASK_HOURS[] = { 5, 20, 50, 100, 200, 350, 500, 750, 1000 };

const struct pd_support_site pd_support_sites[PD_SUPPORT_SITES] = {
    { "BUY ME A COFFEE", "https://buymeacoffee.com/lidor30g" },
    { "PATREON", "https://www.patreon.com/cw/pokedaisy" },
    { "KO-FI", "https://ko-fi.com/pokedaisy" },
};

/* The first ask point at least MIN_GAP of play away, [skip] points further on. */
static int64_t next_at(int64_t played, int skip) {
    for (size_t i = 0; i < sizeof(ASK_HOURS) / sizeof(*ASK_HOURS); i++)
        if (ASK_HOURS[i] * HOUR >= played + MIN_GAP && skip-- == 0)
            return ASK_HOURS[i] * HOUR;
    return PD_SUPPORT_NEVER;
}

void pd_support_init(struct pd_support* s) {
    memset(s, 0, sizeof(*s));
    s->askAt = ASK_HOURS[0] * HOUR;
    s->last = -1;
}

bool pd_support_due(const struct pd_support* s) { return !s->supporter && s->played >= s->askAt; }

void pd_support_answer(struct pd_support* s, int answer) {
    if (answer == PD_SUPPORT_SUPPORTER)
        s->supporter = true;
    else
        s->askAt = next_at(s->played, answer == PD_SUPPORT_NO_THANKS ? 1 : 0);
}

bool pd_support_tick(struct pd_support* s, int64_t now, bool playing) {
    if (s->last >= 0 && playing && now > s->last) {
        const int64_t step = now - s->last < MAX_STEP ? now - s->last : MAX_STEP;
        s->played += step;
        s->unsaved += step;
    }
    s->last = now;
    if (s->unsaved < SAVE_AT)
        return false;
    s->unsaved = 0;
    return true;
}

void pd_support_stop(struct pd_support* s) { s->last = -1; }

int pd_support_write(const struct pd_support* s, char* out, int cap) {
    return snprintf(out, (size_t) cap, "support_played=%" PRId64 "\nsupport_ask_at=%" PRId64 "\nsupport_supporter=%d\n",
                    s->played, s->askAt, s->supporter);
}

bool pd_support_read(struct pd_support* s, const char* line) {
    const char* eq = strchr(line, '=');
    if (!eq || strncmp(line, "support_", 8))
        return false;
    const size_t n = (size_t) (eq - line);
    char* end;
    const long long v = strtoll(eq + 1, &end, 10);
    const bool number = end != eq + 1 && v >= 0; /* a damaged line keeps what was there */
    if (n == 14 && !strncmp(line, "support_played", n)) {
        if (number)
            s->played = v;
    } else if (n == 14 && !strncmp(line, "support_ask_at", n)) {
        if (number)
            s->askAt = v;
    } else if (n == 17 && !strncmp(line, "support_supporter", n)) {
        if (number)
            s->supporter = v != 0;
    } else
        return false;
    return true;
}
