/* pd_support: the app's SupportAskTest and PlayClockTest, on the C copy. */
#include "../core/pd_support.h"

#include <stdio.h>
#include <string.h>

static int failed;
#define CHECK(x) do { if (!(x)) { printf("support_test: line %d: %s\n", __LINE__, #x); failed = 1; } } while (0)
#define H PD_SUPPORT_HOUR

static struct pd_support at(int64_t hours, int answer) {
    struct pd_support s;
    pd_support_init(&s);
    s.played = hours * H;
    pd_support_answer(&s, answer);
    return s;
}

int main(void) {
    struct pd_support s;
    pd_support_init(&s);
    s.played = 5 * H - 1;
    CHECK(!pd_support_due(&s));
    s.played = 5 * H;
    CHECK(pd_support_due(&s));

    CHECK(at(5, PD_SUPPORT_LATER).askAt == 20 * H);
    CHECK(at(20, PD_SUPPORT_LATER).askAt == 50 * H);
    CHECK(at(45, PD_SUPPORT_LATER).askAt == 100 * H); /* 50 is closer than ten hours */
    CHECK(at(40, PD_SUPPORT_LATER).askAt == 50 * H);
    CHECK(at(750, PD_SUPPORT_LATER).askAt == 1000 * H);
    CHECK(at(1000, PD_SUPPORT_LATER).askAt == PD_SUPPORT_NEVER);
    CHECK(at(5, PD_SUPPORT_NO_THANKS).askAt == 50 * H);
    CHECK(at(50, PD_SUPPORT_NO_THANKS).askAt == 200 * H);
    CHECK(at(750, PD_SUPPORT_NO_THANKS).askAt == PD_SUPPORT_NEVER);
    s = at(5, PD_SUPPORT_SUPPORTER);
    s.played = 5000 * H;
    CHECK(!pd_support_due(&s));

    int asks = 0;
    pd_support_init(&s);
    for (; s.played < 3000 * H; s.played += H / 2)
        if (pd_support_due(&s)) {
            asks++;
            pd_support_answer(&s, PD_SUPPORT_LATER);
        }
    CHECK(asks == 9);

    pd_support_init(&s);
    CHECK(!pd_support_tick(&s, 1000, true)); /* the first tick only starts the clock */
    CHECK(s.played == 0);
    pd_support_tick(&s, 11000, true);
    CHECK(s.played == 10000);
    pd_support_tick(&s, 21000, false);       /* paused */
    CHECK(s.played == 10000);
    CHECK(pd_support_tick(&s, 9000000, true)); /* a stall: a minute at most, and time to save */
    CHECK(s.played == 70000);
    pd_support_stop(&s);
    pd_support_tick(&s, 9900000, true);
    CHECK(s.played == 70000);
    pd_support_tick(&s, 9800000, true);      /* a clock that went back */
    CHECK(s.played == 70000);

    char text[160];
    struct pd_support r;
    s.supporter = true;
    s.askAt = PD_SUPPORT_NEVER;
    CHECK(pd_support_write(&s, text, sizeof(text)) < (int) sizeof(text));
    pd_support_init(&r);
    for (char* line = strtok(text, "\n"); line; line = strtok(NULL, "\n"))
        CHECK(pd_support_read(&r, line));
    CHECK(r.played == s.played && r.askAt == s.askAt && r.supporter);
    CHECK(!pd_support_read(&r, "sort=2") && !pd_support_read(&r, "support_other=1"));
    CHECK(pd_support_read(&r, "support_played=x") && r.played == s.played);
    if (!failed)
        puts("support_test: ok");
    return failed;
}
