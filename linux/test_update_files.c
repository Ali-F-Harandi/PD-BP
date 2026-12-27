// Putting an update in place (update_files.c), the power going before every step of it: what starts next is the old version whole or
// the new one whole, and DATA is never touched. Then a zip like a release's, and ones that shouldn't unpack.
#include <assert.h>
#include <setjmp.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#include "rom_zip.h"
#include "update_files.h"

static int cut = -1, refuse = -1, steps; // the step the power goes at, or the drive says no at; -1 = never
static bool links = true;
static jmp_buf off;
static bool step(void) {
  if (steps == cut)
    longjmp(off, 1);
  return steps++ != refuse;
}
static int t_rename(const char *a, const char *b) { return step() ? rename(a, b) : -1; }
static int t_link(const char *a, const char *b) { return links && step() ? link(a, b) : -1; }
static int t_remove(const char *a) { return step() ? remove(a) : -1; }
#define rename t_rename
#define link t_link
#define remove t_remove
#include "update_files.c"
#undef rename
#undef link
#undef remove

static char base[PATH_MAX];
static const char *at(const char *p) {
  static char out[4][PATH_MAX + 64];
  static int n;
  n = (n + 1) % 4;
  snprintf(out[n], sizeof *out, "%s/%s", base, p);
  return out[n];
}
static void put(const char *p, const char *text) {
  FILE *f = fopen(at(p), "wb");
  assert(f && fputs(text, f) >= 0 && !fclose(f));
}
static bool holds(const char *p, const char *text) {
  char got[64] = {0};
  FILE *f = fopen(at(p), "rb");
  if (!f)
    return !text;
  const size_t n = fread(got, 1, sizeof got - 1, f);
  fclose(f);
  return text && n == strlen(text) && !strcmp(got, text);
}

// An installed version 1 and an unpacked version 2: a core, the program, a folder, a file only the new one has, one only the old.
static void lay_out(void) {
  cut = refuse = -1;
  update_clear(base);
  mkdir(base, 0755);
  const char *const dirs[] = {"app", "app/DATA", "app/licenses", "app/.up", "app/.up/new", "app/.up/new/pkg", "app/.up/new/pkg/licenses"};
  for (size_t i = 0; i < sizeof dirs / sizeof *dirs; i++)
    assert(!mkdir(at(dirs[i]), 0755));
  put("app/DATA/save.sav", "the player's"), put("app/prog", "p1"), put("app/core.so", "c1"), put("app/licenses/a", "l1"), put("app/mine.txt", "own");
  put("app/.up/new/pkg/prog", "p2"), put("app/.up/new/pkg/core.so", "c2"), put("app/.up/new/pkg/licenses/b", "l2"), put("app/.up/new/pkg/new.txt", "n2");
}
static bool is_old(void) { return holds("app/prog", "p1") && holds("app/core.so", "c1") && holds("app/licenses/a", "l1") && holds("app/licenses/b", NULL) && holds("app/new.txt", NULL); }
static bool is_new(void) { return holds("app/prog", "p2") && holds("app/core.so", "c2") && holds("app/licenses/b", "l2") && holds("app/licenses/a", NULL) && holds("app/new.txt", "n2"); }
static bool players(void) { return holds("app/DATA/save.sav", "the player's") && holds("app/mine.txt", "own"); }
static bool swap(void) {
  steps = 0;
  return update_swap(at("app/.up"), at("app/.up/new/pkg"), at("app"), "prog");
}

static void swapping(void) {
  lay_out();
  char top[64];
  assert(update_only_folder(at("app/.up/new"), top, sizeof top) && !strcmp(top, "pkg"));
  assert(!update_only_folder(at("app"), top, sizeof top));
  assert(swap() && is_new() && players());
  const int all = steps;
  assert(!update_recover(at("app/.up"), at("app")) && is_new() && players() && access(at("app/.up"), F_OK));
  int olds = 0, news = 0;
  for (volatile int i = 0; i < all; i++) {
    lay_out();
    cut = i;
    if (!setjmp(off))
      swap();
    cut = -1;
    assert(!links || !access(at("app/prog"), F_OK)); // always a program to start, where a file can have two names
    // And cut off again in the middle of putting it right, wherever that is.
    for (volatile int j = 0; j < 12; j++) {
      steps = 0, cut = j;
      if (!setjmp(off))
        update_recover(at("app/.up"), at("app"));
      cut = -1;
      assert(players());
    }
    update_recover(at("app/.up"), at("app"));
    assert((is_old() || is_new()) && players() && access(at("app/.up"), F_OK));
    is_old() ? olds++ : news++;
  }
  assert(olds && !news); // the marker goes last: until then it's undone
  for (int i = 0; i < all; i++) { // a drive that refuses one step: put back at once
    lay_out();
    refuse = i;
    const bool done = swap();
    refuse = -1;
    assert(players());
    if (!done)
      update_recover(at("app/.up"), at("app"));
    assert(done ? is_new() : is_old());
  }
  lay_out(); // not packages of ours: nothing is moved
  mkdir(at("app/.up/new/pkg/Data"), 0755);
  assert(!swap() && is_old() && players());
  lay_out();
  assert(!update_swap(at("app/.up"), at("app/.up/new/pkg"), at("app"), "other") && is_old());
  // A link in the way is removed, never followed.
  lay_out();
  assert(!symlink(at("app/DATA"), at("app/.up/new/data")));
  update_clear(at("app/.up"));
  assert(access(at("app/.up"), F_OK) && players());
}

int main(int argc, char **argv) {
  assert(argc >= 2);
  snprintf(base, sizeof base, "%s", argv[1]);
  swapping();
  links = false; // a FAT card
  swapping();
  // The zips test_update_files.py made: good.zip, then ones to refuse.
  for (int i = 2; i < argc; i++) {
    update_clear(base);
    mkdir(base, 0755), mkdir(at("out"), 0755);
    const bool good = strstr(argv[i], "good") != NULL;
    const bool ok = zip_unpack(argv[i], at("out"));
    if (ok != good)
      printf("%s: %d\n", argv[i], ok);
    assert(ok == good);
    assert(access(at("evil"), F_OK) && access(at("out/evil"), F_OK));
    if (good) {
      struct stat s;
      assert(holds("out/pkg/prog", "p2") && holds("out/pkg/empty", "") && holds("out/pkg/deep/er/file", "deep") && access(at("out/__MACOSX"), F_OK));
      assert(!stat(at("out/pkg/prog"), &s) && (s.st_mode & 0100) && !stat(at("out/pkg/empty"), &s) && !(s.st_mode & 0111));
    }
  }
  update_clear(base);
  puts("test_update_files: ok");
  return 0;
}
