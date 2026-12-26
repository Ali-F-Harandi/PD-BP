/* save_journal.c with the power going at every step it takes, in the write and again in what puts it right: a trade is
 * always whole or not made, and a Pokemon that moved between the Vault and a save is never in neither. */
#include "save_journal.h"

#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

#include "pd_fs.h"

static char dir[3000], journal[3100], paths[3][3100];
static int left; // steps until the power goes, -1 = it never does
static bool dead;
static bool step(void) {
  if (dead)
    return false;
  if (left == 0)
    dead = true;
  else if (left > 0)
    left--;
  return !dead;
}
static void write_text(const char *path, const char *text) {
  if (!text) {
    remove(path);
    return;
  }
  FILE *f = fopen(path, "wb");
  assert(f && fputs(text, f) >= 0 && !fclose(f));
}
static const char *text_of(const char *path) {
  static char buf[4][200];
  static int at;
  char *b = buf[at++ % 4];
  FILE *f = fopen(path, "rb");
  if (!f)
    return "";
  b[fread(b, 1, sizeof buf[0] - 1, f)] = 0;
  fclose(f);
  return b;
}
static bool is(const char *path, const char *text) { return !strcmp(text_of(path), text); }
static bool there(const char *path) {
  struct stat st;
  return !stat(path, &st);
}
static void clean(void) {
  char p[3200];
  static const char *const EXT[] = {"", ".new", ".undo"};
  for (int i = 0; i < 3; i++)
    for (int k = 0; k < 3; k++) {
      snprintf(p, sizeof p, "%.3099s%s", paths[i], EXT[k]);
      remove(p);
    }
  remove(journal);
  snprintf(p, sizeof p, "%s.unreadable", journal);
  remove(p);
  left = -1;
  dead = false;
}
static void nothing_left_over(void) {
  char p[3200];
  assert(!there(journal));
  for (int i = 0; i < 3; i++) {
    snprintf(p, sizeof p, "%.3099s.new", paths[i]);
    assert(!there(p));
    snprintf(p, sizeof p, "%.3099s.undo", paths[i]);
    assert(!there(p));
  }
}
static bool write_them(const char *const *text, int n, bool vault, char *why) {
  struct save_write w[3];
  for (int i = 0; i < n; i++)
    w[i] = (struct save_write){paths[i], (const uint8_t *)text[i], strlen(text[i]), vault && i == 0};
  return save_journal_write(journal, w, n, why, 200);
}
static void power_back(int steps) {
  dead = false;
  left = steps;
}

/* A Pokemon ("mon") on its way: into the Vault from the first save, and another ("two") out of it into the second. */
#define VAULT_OLD "vault: two"
#define VAULT_NEW "vault: mon, taken out: two"
#define GAME_OLD "game: mon"
#define GAME_NEW "game:"
#define OTHER_OLD "other:"
#define OTHER_NEW "other: two"
static bool has(int i, const char *mon) { return strstr(text_of(paths[i]), mon) != NULL; }
static void nobody_lost(void) {
  assert(has(0, "mon") || has(1, "mon"));
  assert(has(0, "two") || has(2, "two"));
}

int main(int argc, char **argv) {
  assert(argc == 2);
  snprintf(dir, sizeof dir, "%s", argv[1]);
  pd_mkdir(dir);
  snprintf(journal, sizeof journal, "%s/%s", dir, SAVE_JOURNAL_NAME);
  snprintf(paths[0], sizeof paths[0], "%s/a", dir);
  snprintf(paths[1], sizeof paths[1], "%s/b", dir);
  snprintf(paths[2], sizeof paths[2], "%s/c", dir);
  save_journal_step = step;
  char why[200];
  static const char *const TRADE[] = {"A2", "B2"};
  static const char *const VAULT[] = {VAULT_NEW, GAME_NEW, OTHER_NEW};

  // Nothing wrong: both written, nothing left lying about; a first save (no file yet) too.
  clean();
  write_text(paths[0], "A1");
  assert(write_them(TRADE, 2, false, why) && is(paths[0], "A2") && is(paths[1], "B2"));
  nothing_left_over();
  assert(save_journal_recover(journal) == SAVE_JOURNAL_NONE);

  // The power goes at step [k] of a trade, then at step [r] of the next start: whole or not made, whatever happens.
  int cuts = 0, finished = 0, undone = 0;
  for (int k = 0;; k++) {
    bool ran = false;
    for (int r = 0;; r++) {
      clean();
      write_text(paths[0], "A1");
      write_text(paths[1], "B1");
      left = k;
      write_them(TRADE, 2, false, why);
      if (!dead) {
        ran = true;
        break;
      }
      power_back(r);
      save_journal_recover(journal);
      bool cutAgain = dead;
      power_back(-1);
      save_journal_recover(journal);
      assert((is(paths[0], "A1") && is(paths[1], "B1")) || (is(paths[0], "A2") && is(paths[1], "B2")));
      assert(!there(journal));
      is(paths[0], "A2") ? finished++ : undone++;
      cuts++;
      if (!cutAgain)
        break;
    }
    if (ran)
      break;
  }
  assert(cuts > 12 && finished && undone);

  // The same with one side played in another emulator before the next start: never one Pokemon twice or none.
  for (int k = 0;; k++) {
    for (int who = 0; who < 2; who++) {
      clean();
      write_text(paths[0], "A1");
      write_text(paths[1], "B1");
      left = k;
      write_them(TRADE, 2, false, why);
      if (!dead)
        goto traded;
      bool in[2] = {is(paths[0], "A2"), is(paths[1], "B2")};
      write_text(paths[who], in[who] ? "played with the new one" : "played with the old one");
      power_back(-1);
      save_journal_recover(journal);
      assert(!there(journal) && !strncmp(text_of(paths[who]), "played", 6));
      // The other side goes with what the played one has.
      assert(is(paths[1 - who], in[who] ? (who ? "A2" : "B2") : (who ? "A1" : "B1")));
    }
  }
traded:

  // The Vault and two saves, cut at every step, any of the three played on since, cut again on the way back.
  cuts = 0;
  for (int k = 0;; k++) {
    for (int played = 0; played < 8; played++)
      for (int r = 0;; r++) {
        clean();
        write_text(paths[0], VAULT_OLD);
        write_text(paths[1], GAME_OLD);
        write_text(paths[2], OTHER_OLD);
        left = k;
        write_them(VAULT, 3, true, why);
        if (!dead)
          goto stored;
        char now[3][300];
        for (int i = 0; i < 3; i++)
          if (played & 1 << i) { // it keeps the Pokemon it has
            snprintf(now[i], sizeof now[i], "%s, played", text_of(paths[i]));
            write_text(paths[i], now[i]);
          }
        power_back(r);
        save_journal_recover(journal);
        nobody_lost();
        bool cutAgain = dead;
        power_back(-1);
        save_journal_recover(journal);
        nobody_lost();
        assert(!there(journal));
        for (int i = 0; i < 3; i++)
          assert(!(played & 1 << i) || is(paths[i], now[i]));
        if (!played)
          assert(is(paths[0], VAULT_OLD) ? is(paths[1], GAME_OLD) && is(paths[2], OTHER_OLD) : is(paths[1], GAME_NEW) && is(paths[2], OTHER_NEW));
        cuts++;
        if (!cutAgain)
          break;
      }
  }
stored:
  assert(cuts > 60);

  // Another device's Vault synced over it in between: it's left alone, and a save that still has its Pokemon keeps it.
  int kept = 0;
  for (int k = 0;; k++) {
    clean();
    write_text(paths[0], VAULT_OLD);
    write_text(paths[1], GAME_OLD);
    write_text(paths[2], OTHER_OLD);
    left = k;
    write_them(VAULT, 3, true, why);
    if (!dead)
      break;
    const bool had = has(1, "mon");
    write_text(paths[0], "another device's vault: two");
    power_back(-1);
    save_journal_recover(journal);
    assert(!there(journal) && is(paths[0], "another device's vault: two") && has(1, "mon") == had);
    kept += had;
  }
  assert(kept > 3);

  // A card that's out when the next start comes: it waits, writes nothing else meanwhile, and finishes with the card back.
  clean();
  write_text(paths[0], "A1");
  write_text(paths[1], "B1");
  char out[3200], temp[3200], undo[3200], tempOut[3300], undoOut[3300];
  for (int k = 0; !is(paths[0], "A2"); k++) {
    clean();
    write_text(paths[0], "A1");
    write_text(paths[1], "B1");
    left = k;
    write_them(TRADE, 2, false, why);
  }
  assert(dead && is(paths[1], "B1"));
  snprintf(out, sizeof out, "%.3099s.out", paths[1]);
  snprintf(temp, sizeof temp, "%.3099s.new", paths[1]), snprintf(tempOut, sizeof tempOut, "%s.out", temp);
  snprintf(undo, sizeof undo, "%.3099s.undo", paths[1]), snprintf(undoOut, sizeof undoOut, "%s.out", undo);
  assert(!pd_rename(paths[1], out) && !pd_rename(temp, tempOut) && !pd_rename(undo, undoOut));
  power_back(-1);
  assert(save_journal_recover(journal) == SAVE_JOURNAL_WAITING && there(journal));
  assert(!write_them(TRADE, 2, false, why) && strstr(why, "card") && is(paths[0], "A2"));
  assert(!pd_rename(out, paths[1]) && !pd_rename(tempOut, temp) && !pd_rename(undoOut, undo));
  assert(save_journal_recover(journal) == SAVE_JOURNAL_DONE && is(paths[1], "B2"));
  nothing_left_over();

  // A save that can't be put in place (a folder has its name): the one before it goes back, and it says so.
  clean();
  write_text(paths[0], "A1");
  assert(!pd_mkdir(paths[1]));
  assert(!write_them(TRADE, 2, false, why) && is(paths[0], "A1") && strstr(why, "Couldn't"));
  assert(!there(journal));
  remove(paths[1]);

  // A file under the journal's name that isn't one is put aside, and touches no save.
  clean();
  write_text(paths[0], "A1");
  write_text(journal, "pokedaisy-saves 1\tnot a journal\n");
  assert(save_journal_recover(journal) == SAVE_JOURNAL_PARTLY && is(paths[0], "A1") && !there(journal));
  clean();
  puts("PASS saves written together, the power going at every step");
  return 0;
}
