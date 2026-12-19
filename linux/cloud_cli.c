// pokedaisy-cloud-cli: the host's cloud client (cloud.c) from a command line, for the end-to-end test against the Firebase
// emulators (the private cloud repo's test/e2e/pc-client.test.js drives it) and for checking a build by hand. It prints one
// line per answer; nothing it prints carries a token.
//
//   pokedaisy-cloud-cli DATA link                      shows CODE <code>, waits up to 2 minutes for the approval
//   pokedaisy-cloud-cli DATA status | signout | confirm | heads
//   pokedaisy-cloud-cli DATA sync|keep-local|keep-cloud KEY PLATFORM SAVE [GAMECODE] [open]
//   pokedaisy-cloud-cli DATA lease|hold|drop KEY
//   pokedaisy-cloud-cli DATA achievements KEY           a made-up RetroAchievements set, sent as a closing game sends one
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#ifdef _WIN32
#include <windows.h>
#define sleep_s(n) Sleep((n) * 1000)
#else
#include <unistd.h>
#define sleep_s(n) sleep(n)
#endif

#include "cloud.h"

// Names, titles and device names are cut to the fields' sizes on purpose (the server takes 40 / 80 characters anyway);
// paths and URLs are made of a uid, a 40-hex key and fixed words, far under their buffers.
#if defined(__GNUC__) && !defined(__clang__)
#pragma GCC diagnostic ignored "-Wformat-truncation"
#endif

static bool backup(const char *save) {
  char to[4200];
  snprintf(to, sizeof to, "%s.bak", save);
  FILE *in = fopen(save, "rb"), *out = in ? fopen(to, "wb") : NULL;
  bool ok = in && out;
  char buf[65536];
  size_t n;
  while (ok && (n = fread(buf, 1, sizeof buf, in)) > 0)
    ok = fwrite(buf, 1, n, out) == n;
  if (in)
    fclose(in);
  if (out)
    ok = fclose(out) == 0 && ok;
  return ok;
}

static const char *outcome(enum cloud_outcome o) {
  static const char *const N[] = {"IN_STEP", "UPLOADED", "DOWNLOADED", "NOTHING", "WAITING", "CONFLICT", "ROLLBACK", "UNREADABLE", "FAILED"};
  return N[o];
}

static void print_result(const struct cloud_result *r) {
  printf("%s", outcome(r->out));
  if (r->out == CLOUD_FAILED)
    printf(" %s", cloud_reason_text(r->why));
  if (r->out == CLOUD_CONFLICTED)
    printf(" %s further=%d", r->first ? "first" : "both", cloud_further(&r->local.sum, &r->head.sum));
  if (r->head.has)
    printf(" rev=%d", r->head.rev);
  if (r->local.sum.trainer[0])
    printf(" trainer=%s minutes=%d", r->local.sum.trainer, r->local.sum.playMinutes);
  printf("\n");
}

int main(int argc, char **argv) {
  if (argc < 3) {
    fprintf(stderr, "usage: %s DATA command ...\n", argv[0]);
    return 2;
  }
  struct cloud_device dev = {"Test PC", "Linux test", "linux", "test"};
  cloud_init(argv[1], &dev, backup);
  if (!cloud_configured()) {
    printf("NOT CONFIGURED\n");
    return 1;
  }
  const char *cmd = argv[2];
  if (!strcmp(cmd, "link")) {
    char code[16], url[160];
    enum cloud_reason why = cloud_link_start(code, url);
    if (why) {
      printf("FAILED %s\n", cloud_reason_text(why));
      return 1;
    }
    printf("CODE %s\n", code);
    fflush(stdout);
    for (int i = 0; i < 120; i++) {
      sleep_s(1);
      int s = cloud_link_poll(&why);
      if (s > 0) {
        printf("SIGNED-IN\n");
        return 0;
      }
      if (s < 0) {
        printf("FAILED %s\n", why ? cloud_reason_text(why) : "DECLINED");
        return 1;
      }
    }
    printf("FAILED TIMEOUT\n");
    return 1;
  }
  if (!strcmp(cmd, "status")) {
    char plan[16];
    enum cloud_reason why = cloud_signed_in() ? cloud_status(plan) : CLOUD_SIGNED_OUT;
    printf("%s %s\n", cloud_reason_text(why), why ? "" : plan);
    return why ? 1 : 0;
  }
  if (!strcmp(cmd, "signout")) {
    cloud_sign_out();
    printf("SIGNED-OUT\n");
    return 0;
  }
  if (!strcmp(cmd, "confirm")) {
    cloud_set_confirmed(true);
    printf("CONFIRMED\n");
    return 0;
  }
  if (!strcmp(cmd, "heads")) {
    struct cloud_head *h;
    int n;
    enum cloud_reason why;
    if (!cloud_heads(&h, &n, &why)) {
      printf("FAILED %s\n", cloud_reason_text(why));
      return 1;
    }
    for (int i = 0; i < n; i++)
      printf("HEAD %s rev=%d sha1=%s device=%s\n", h[i].gameKey, h[i].rev, h[i].sha1, h[i].deviceName);
    free(h);
    return 0;
  }
  if (argc < 4)
    return 2;
  const char *key = argv[3];
  if (!strcmp(cmd, "lease")) {
    char name[48];
    printf(cloud_lease_elsewhere(key, name) ? "ELSEWHERE %s\n" : "FREE%s\n", name);
    return 0;
  }
  if (!strcmp(cmd, "hold") || !strcmp(cmd, "drop")) {
    if (!strcmp(cmd, "hold"))
      cloud_hold_lease(key);
    else
      cloud_drop_lease(key);
    printf("OK\n");
    return 0;
  }
  if (!strcmp(cmd, "achievements")) { // KEY: a made-up set of three, the first two unlocked (one in hardcore)
    struct cloud_ach items[3] = {
        {1001, 10, 1, 1700000000, "First steps", "Leave home", "250001"},
        {1002, 25, 3, 1700003600, "Boulder", "Beat the first leader \"in style\"", "250002"},
        {1003, 50, 0, 0, "Champion", "Win the league", "250003"},
    };
    struct cloud_ach_set set = {515, "Pokemon FireRed", "pcuser", 3, items};
    enum cloud_reason why;
    if (cloud_put_achievements(key, &set, &why))
      printf("OK\n");
    else
      printf("FAILED %s\n", cloud_reason_text(why));
    return 0;
  }
  if (argc < 6)
    return 2;
  struct cloud_game g = {0};
  snprintf(g.key, sizeof g.key, "%s", key);
  snprintf(g.title, sizeof g.title, "Test game");
  snprintf(g.platform, sizeof g.platform, "%s", argv[4]);
  snprintf(g.save, sizeof g.save, "%s", argv[5]);
  if (argc > 6)
    snprintf(g.gameCode, sizeof g.gameCode, "%s", argv[6]);
  g.retail = true;
  bool open = argc > 7 && !strcmp(argv[7], "open");
  struct cloud_result r;
  if (!strcmp(cmd, "sync"))
    cloud_sync(&g, open, &r);
  else if (!strcmp(cmd, "keep-local"))
    cloud_keep_local(&g, &r);
  else if (!strcmp(cmd, "keep-cloud"))
    cloud_keep_cloud(&g, &r);
  else
    return 2;
  print_result(&r);
  return r.out == CLOUD_FAILED ? 1 : 0;
}
