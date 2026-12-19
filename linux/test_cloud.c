// cloud_plan.c's rule, case for case with the app's SyncPlannerTest: a PC host and the app must decide the same way, or
// two devices would disagree about which save is newer.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../3ds/core/pd_save.h"
#include "cloud_plan.h"

static int failures;
#define CHECK(c)                                                                                                               \
  do {                                                                                                                         \
    if (!(c)) {                                                                                                                \
      fprintf(stderr, "%s:%d: %s\n", __FILE__, __LINE__, #c);                                                                  \
      failures++;                                                                                                              \
    }                                                                                                                          \
  } while (0)

static struct cloud_facts facts(const char *sha, bool blank, bool unreadable) {
  struct cloud_facts f;
  memset(&f, 0, sizeof f);
  snprintf(f.sha1, sizeof f.sha1, "%s", sha);
  f.blank = blank;
  f.unreadable = unreadable;
  cloud_summary_none(&f.sum);
  return f;
}
static struct cloud_head head(int rev, const char *sha) {
  struct cloud_head h;
  memset(&h, 0, sizeof h);
  h.has = true;
  h.rev = rev;
  snprintf(h.sha1, sizeof h.sha1, "%s", sha);
  cloud_summary_none(&h.sum);
  return h;
}
static struct cloud_base base(int rev, const char *sha) {
  struct cloud_base b = {true, rev, ""};
  snprintf(b.sha1, sizeof b.sha1, "%s", sha);
  return b;
}
static const struct cloud_base NO_BASE = {0};
static const struct cloud_head NO_HEAD = {0};

static enum cloud_action plan(const struct cloud_facts *f, struct cloud_base b, struct cloud_head h) {
  return cloud_plan(f, &b, &h, false, NULL, 0);
}

static void the_table(void) {
  struct cloud_base b = base(3, "A");
  struct cloud_facts a = facts("A", 0, 0), bb = facts("B", 0, 0), c = facts("C", 0, 0);
  CHECK(plan(&a, b, head(3, "A")) == CLOUD_NOTHING);
  CHECK(plan(&bb, b, head(3, "A")) == CLOUD_UPLOAD);
  CHECK(plan(&a, b, head(4, "C")) == CLOUD_DOWNLOAD);
  CHECK(plan(&bb, b, head(4, "C")) == CLOUD_CONFLICT);
  CHECK(plan(&c, b, head(4, "C")) == CLOUD_ADOPT);
  CHECK(plan(&bb, NO_BASE, NO_HEAD) == CLOUD_UPLOAD);
  CHECK(plan(&c, NO_BASE, head(4, "C")) == CLOUD_ADOPT);
  CHECK(plan(&bb, NO_BASE, head(4, "C")) == CLOUD_FIRST_CONFLICT);
}

static void the_offline_device(void) {
  // Played offline from rev 3 while another device pushed rev 4 and 5: never an upload over them.
  struct cloud_facts off = facts("offline", 0, 0), a = facts("A", 0, 0);
  CHECK(plan(&off, base(3, "A"), head(5, "E")) == CLOUD_CONFLICT);
  CHECK(plan(&a, base(3, "A"), head(5, "E")) == CLOUD_DOWNLOAD);
}

static void blank_and_missing_saves_are_never_progress(void) {
  struct cloud_facts ff = facts("FF", 1, 0);
  CHECK(plan(&ff, base(3, "A"), head(3, "A")) == CLOUD_DOWNLOAD);
  CHECK(plan(NULL, base(3, "A"), head(3, "A")) == CLOUD_DOWNLOAD);
  CHECK(plan(&ff, NO_BASE, head(1, "A")) == CLOUD_DOWNLOAD);
  CHECK(plan(&ff, NO_BASE, NO_HEAD) == CLOUD_EMPTY);
  CHECK(plan(NULL, NO_BASE, NO_HEAD) == CLOUD_EMPTY);
}

static void a_corrupted_save_is_never_uploaded(void) {
  struct cloud_facts x = facts("X", 0, 1);
  CHECK(plan(&x, NO_BASE, NO_HEAD) == CLOUD_UNREADABLE);
  CHECK(plan(&x, base(3, "A"), head(3, "A")) == CLOUD_DOWNLOAD);
  CHECK(plan(&x, NO_BASE, head(3, "A")) == CLOUD_DOWNLOAD);
}

static void no_download_while_the_game_is_open(void) {
  struct cloud_facts a = facts("A", 0, 0), b = facts("B", 0, 0);
  struct cloud_base b3 = base(3, "A");
  struct cloud_head h4 = head(4, "C"), h3 = head(3, "A");
  CHECK(cloud_plan(&a, &b3, &h4, true, NULL, 0) == CLOUD_WAIT);
  CHECK(cloud_plan(NULL, &NO_BASE, &h4, true, NULL, 0) == CLOUD_WAIT);
  CHECK(cloud_plan(&b, &b3, &h3, true, NULL, 0) == CLOUD_UPLOAD);
}

static void an_older_save_asks_first(void) {
  struct cloud_head cloud = head(3, "A");
  snprintf(cloud.sum.trainer, sizeof cloud.sum.trainer, "MAY");
  cloud.sum.trainerId = 12345;
  cloud.sum.saveCounter = 40;
  struct cloud_facts b = facts("B", 0, 0);
  b.sum = cloud.sum;
  b.sum.saveCounter = 31;
  CHECK(plan(&b, base(3, "A"), cloud) == CLOUD_ASK_ROLLBACK);
  b.sum.saveCounter = 41;
  CHECK(plan(&b, base(3, "A"), cloud) == CLOUD_UPLOAD);
  b.sum.trainerId = 1;
  b.sum.saveCounter = 2; // another trainer: a new game, not an old save
  CHECK(plan(&b, base(3, "A"), cloud) == CLOUD_UPLOAD);
  // An older version's very bytes (an old state loaded wrote its save back).
  struct cloud_facts old = facts("OLD", 0, 0);
  const char older[1][41] = {"OLD"};
  struct cloud_base b3 = base(3, "A");
  struct cloud_head h3 = head(3, "A");
  CHECK(cloud_plan(&old, &b3, &h3, false, older, 1) == CLOUD_ASK_ROLLBACK);
}

static void further_side(void) {
  struct cloud_summary a;
  cloud_summary_none(&a);
  a.trainerId = 7;
  a.playMinutes = 100;
  a.saveCounter = 9;
  struct cloud_summary c = a;
  c.playMinutes = 90;
  CHECK(cloud_further(&a, &c) == 1);
  c.playMinutes = 101;
  CHECK(cloud_further(&a, &c) == 2);
  c = a;
  c.saveCounter = 10;
  CHECK(cloud_further(&a, &c) == 2);
  c.trainerId = 2;
  CHECK(cloud_further(&a, &c) == 0);
  CHECK(cloud_further(NULL, &a) == 0);
}

static void the_clock_footer_is_not_the_save(void) {
  enum { N = 131072 };
  unsigned char *data = malloc(N + 16), *two = malloc(N + 16);
  for (int i = 0; i < N; i++)
    data[i] = (unsigned char)(i * 7);
  memcpy(two, data, N);
  memset(data + N, 1, 16);
  memset(two + N, 2, 16);
  char a[41], b[41], c[41];
  cloud_sha1_of(data, N + 16, a);
  cloud_sha1_of(two, N + 16, b);
  cloud_sha1_of(data, N, c);
  CHECK(!strcmp(a, b));
  CHECK(!strcmp(a, c));
  memset(data, 0xFF, N);
  memset(data + N, 5, 16);
  CHECK(cloud_is_blank(data, N + 16));
  memset(two, 0, 32768);
  CHECK(cloud_is_blank(two, 32768));
  two[100] = 3;
  CHECK(!cloud_is_blank(two, 32768));
  // The app's own SHA-1 for an empty file and for "abc", as SaveFacts.sha1Of gives them.
  cloud_sha1_of((const unsigned char *)"abc", 3, a);
  CHECK(!strcmp(a, "a9993e364706816aba3e25717850c26c9cd0d89d"));
  free(data);
  free(two);
}

// A save that's all zeros past the slots isn't a Gen 3 save the game wrote: unreadable, never sent over the cloud's.
static void gen3_facts(void) {
  unsigned char *junk = calloc(1, 131072);
  junk[5] = 1;
  struct cloud_facts f;
  cloud_facts_read(junk, 131072, "BPEE", true, &f);
  CHECK(!f.blank);
  CHECK(f.unreadable);
  cloud_facts_read(junk, 131072, "AXXE", true, &f); // not a Gen 3 layout: nothing to say about it
  CHECK(!f.unreadable && f.sum.trainerId < 0);
  free(junk);
}

int main(void) {
  the_table();
  the_offline_device();
  blank_and_missing_saves_are_never_progress();
  a_corrupted_save_is_never_uploaded();
  no_download_while_the_game_is_open();
  an_older_save_asks_first();
  further_side();
  the_clock_footer_is_not_the_save();
  gen3_facts();
  if (failures) {
    fprintf(stderr, "%d failed\n", failures);
    return 1;
  }
  printf("cloud plan: all passed\n");
  return 0;
}
