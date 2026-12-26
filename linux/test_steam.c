/* ADD TO STEAM (steam.c) on a made-up Steam folder: argv[1], a folder of the build's. Never a real one. */
#include "steam.h"

#include <assert.h>
#include <dirent.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "cover_png.h"
#include "pd_fs.h"
#include "../3ds/desktop/pd_png.h"

#ifdef _WIN32
#define EXE_Q "\"\\opt\\Poke Daisy\\PokeDaisy-1.7.3.AppImage\""
#define DIR_Q "\"\\opt\\Poke Daisy\""
#define ROM_Q "\"\\games\\A Game.gba\""
#define setenv(k, v, o) _putenv_s(k, v)
#else
#define EXE_Q "\"/opt/Poke Daisy/PokeDaisy-1.7.3.AppImage\""
#define DIR_Q "\"/opt/Poke Daisy\""
#define ROM_Q "\"/games/A Game.gba\""
#endif

static const struct steam_shortcut GAME = {.name = "A Game", .exe = "/opt/Poke Daisy/PokeDaisy-1.7.3.AppImage", .rom = "/games/A Game.gba"};
static const struct steam_shortcut SELF = {.name = "PokeDaisy", .exe = "/opt/Poke Daisy/PokeDaisy-1.7.3.AppImage"};

// Another program's entry, with a field of every kind and tags of its own, as Steam writes them.
#define OTHER(key) \
  "\0" key "\0" \
  "\2appid\0\x01\x02\x03\x84" \
  "\1AppName\0Caf\xc3\xa9\0" \
  "\1Exe\0\"/usr/bin/cafe\"\0" \
  "\1LaunchOptions\0--fast\0" \
  "\2LastPlayTime\0\x10\x20\x30\x40" \
  "\7Big\0\1\2\3\4\5\6\7\x08" \
  "\0tags\0" "\1" "0\0favorite\0" "\x08" \
  "\x08"
static const char HEAD[] = "\0shortcuts";
static const char ONE[] = "\0shortcuts\0" OTHER("0") "\x08\x08";
static const char GAP[] = "\0shortcuts\0" OTHER("0") OTHER("7") "\x08\x08";
#define LEN(a) (sizeof(a) - 1)

static const char *find(const uint8_t *d, size_t n, const char *what, size_t len) {
  for (size_t i = 0; i + len <= n; i++)
    if (!memcmp(d + i, what, len))
      return (const char *)d + i;
  return NULL;
}
#define HAS(d, n, lit) (find(d, n, lit, LEN(lit)) != NULL)

static int count(const uint8_t *d, size_t n, const char *what, size_t len) {
  int c = 0;
  for (size_t i = 0; i + len <= n; i++)
    c += !memcmp(d + i, what, len);
  return c;
}

static void the_file(void) {
  size_t n, n2;
  uint32_t id, id2;
  enum steam_result r;
  // No file yet.
  uint8_t *a = steam_shortcuts_with(NULL, 0, &GAME, &n, &id, &r);
  assert(a && r == STEAM_ADDED && id & 0x80000000u && !memcmp(a, HEAD, sizeof HEAD));
  assert(HAS(a, n, "\1AppName\0A Game\0") && HAS(a, n, "\1Exe\0" EXE_Q "\0") && HAS(a, n, "\1StartDir\0" DIR_Q "\0"));
  assert(HAS(a, n, "\1LaunchOptions\0" ROM_Q "\0") && HAS(a, n, "\0" "0\0\2appid\0"));
  // The same again: nothing changes, not a byte.
  uint8_t *b = steam_shortcuts_with(a, n, &GAME, &n2, &id2, &r);
  assert(b && r == STEAM_UPDATED && id2 == id && n2 == n && !memcmp(a, b, n));
  free(b);
  // PokeDaisy itself is another entry, not that game's, and is found again too.
  b = steam_shortcuts_with(a, n, &SELF, &n2, &id2, &r);
  assert(b && r == STEAM_ADDED && id2 != id && HAS(b, n2, "\1LaunchOptions\0\0") && HAS(b, n2, "\0" "1\0\2appid\0"));
  size_t n3;
  uint8_t *c = steam_shortcuts_with(b, n2, &SELF, &n3, &id, &r);
  assert(c && r == STEAM_UPDATED && id == id2 && n3 == n2);
  free(a), free(b), free(c);

  // Beside another program's: that one stays byte for byte, and ours goes last with the next free number.
  a = steam_shortcuts_with((const uint8_t *)GAP, LEN(GAP), &GAME, &n, &id, &r);
  assert(a && r == STEAM_ADDED && !memcmp(a, GAP, LEN(GAP) - 2) && !memcmp(a + n - 2, "\x08\x08", 2));
  assert(HAS(a, n, "\0" "8\0\2appid\0"));

  // A newer version's file name: the program and its folder change; the number, the name the player gave it, their
  // options and the time played stay.
  static const char MINE[] = "\0shortcuts\0" OTHER("0") "\0" "1\0"
                             "\2appid\0\x11\x22\x33\x94" "\1appname\0My name for it\0" "\1exe\0\"/old/pokedaisy-1.7.0\"\0"
                             "\1StartDir\0\"/old\"\0" "\1LaunchOptions\0mangohud %command% " ROM_Q "\0"
                             "\2LastPlayTime\0\x10\x20\x30\x40" "\x08" OTHER("2") "\x08\x08";
  free(a);
  a = steam_shortcuts_with((const uint8_t *)MINE, LEN(MINE), &GAME, &n, &id, &r);
  assert(a && r == STEAM_UPDATED && id == 0x94332211u);
  assert(HAS(a, n, "\1exe\0" EXE_Q "\0\1StartDir\0" DIR_Q "\0\1LaunchOptions\0mangohud %command% " ROM_Q "\0\2LastPlayTime\0\x10\x20\x30\x40\x08"));
  assert(HAS(a, n, "\1appname\0My name for it\0") && !HAS(a, n, "/old") && count(a, n, "Caf\xc3\xa9", 5) == 2);
  free(a);

  // Two games of one title: a number each, and each found again.
  struct steam_shortcut one = GAME, two = GAME;
  one.data = two.data = "/my data";
  two.rom = "/games/other/A Game.gba";
  a = steam_shortcuts_with(NULL, 0, &one, &n, &id, &r);
  b = steam_shortcuts_with(a, n, &two, &n2, &id2, &r);
  assert(b && r == STEAM_ADDED && id != id2 && id2 & 0x80000000u);
  uint32_t again;
  c = steam_shortcuts_with(b, n2, &two, &n3, &again, &r);
  assert(c && r == STEAM_UPDATED && again == id2 && n3 == n2 && !memcmp(b, c, n2));
  free(c);
  c = steam_shortcuts_with(b, n2, &one, &n3, &again, &r);
  assert(c && r == STEAM_UPDATED && again == id && !memcmp(b, c, n2));
  free(c);
  // PokeDaisy itself on the same folder isn't either of them; on another folder it's another entry.
  struct steam_shortcut self = SELF;
  self.data = "/my data";
  c = steam_shortcuts_with(b, n2, &self, &n3, &again, &r);
  assert(c && r == STEAM_ADDED);
  free(a), free(b);
  self.data = "/elsewhere";
  a = steam_shortcuts_with(c, n3, &self, &n, &id, &r);
  assert(a && r == STEAM_ADDED && id != again);
  free(a), free(c);

  // Added in Steam by hand, as the manual had it: found by the folder it starts in, and left as it is.
  static const char HAND[] = "\0shortcuts\0\0" "0\0\2appid\0\x11\x22\x33\x94" "\1Exe\0\"/my data/pokedaisy-linux\"\0"
                             "\1StartDir\0\"/my data/\"\0\1LaunchOptions\0\0\x08\x08\x08";
  self.data = "/my data";
  a = steam_shortcuts_with((const uint8_t *)HAND, LEN(HAND), &self, &n, &id, &r);
  assert(a && r == STEAM_UPDATED && id == 0x94332211u && n == LEN(HAND) && !memcmp(a, HAND, n));
  free(a);
  a = steam_shortcuts_with((const uint8_t *)HAND, LEN(HAND), &one, &n, &id, &r); // a game isn't it
  assert(a && r == STEAM_ADDED);
  free(a);

  // A program beside PokeDaisy in its folder isn't PokeDaisy.
  static const char NEAR[] = "\0shortcuts\0\0" "0\0\1Exe\0\"/opt/pokedaisy/other\"\0\1LaunchOptions\0\0\x08\x08\x08";
  a = steam_shortcuts_with((const uint8_t *)NEAR, LEN(NEAR), &SELF, &n, &id, &r);
  assert(a && r == STEAM_ADDED && HAS(a, n, "\"/opt/pokedaisy/other\""));
  free(a);

  // Cut off anywhere, or with something after its end, or a kind of field nobody knows: not touched.
  for (size_t cut = 1; cut < LEN(ONE); cut++) {
    uint8_t *part = malloc(cut); // its own size, so a read past it is caught
    memcpy(part, ONE, cut);
    a = steam_shortcuts_with(part, cut, &GAME, &n, &id, &r);
    assert(!a && r == STEAM_UNREADABLE);
    free(part);
  }
  char more[sizeof ONE + 1];
  memcpy(more, ONE, sizeof ONE);
  assert(!steam_shortcuts_with((const uint8_t *)more, sizeof ONE, &GAME, &n, &id, &r) && r == STEAM_UNREADABLE);
  static const char ODD[] = "\0shortcuts\0\0" "0\0\x0cWhat\0abc\0\x08\x08\x08";
  assert(!steam_shortcuts_with((const uint8_t *)ODD, LEN(ODD), &GAME, &n, &id, &r) && r == STEAM_UNREADABLE);

#ifndef _WIN32
  // A name a shell would read something into.
  const struct steam_shortcut shell = {.name = "x", .exe = "/a/pokedaisy", .rom = "/g/$(a) \"b\" `c`.gba", .data = "/my data"};
  a = steam_shortcuts_with(NULL, 0, &shell, &n, &id, &r);
  assert(a && HAS(a, n, "\1LaunchOptions\0--data \"/my data\" \"/g/\\$(a) \\\"b\\\" \\`c\\`.gba\"\0"));
  free(a);
#endif
}

static char root[600], config[700], vdf[800], backups[700];
static int asked, runsFrom; // runsFrom: Steam runs from that ask on (0 = never)
static bool changeIt;
static void write_file(const char *path, const char *d, size_t n) {
  FILE *f = fopen(path, "wb");
  assert(f && fwrite(d, 1, n, f) == n);
  fclose(f);
}
static bool runs(void) {
  asked++;
  if (changeIt && asked == 2) // another program writes the file between our reading and our writing
    write_file(vdf, GAP, LEN(GAP));
  return runsFrom && asked >= runsFrom;
}
static bool file_is(const char *path, const char *d, size_t n) {
  char *have = malloc(n + 1);
  FILE *f = fopen(path, "rb");
  const bool same = f && fread(have, 1, n + 1, f) == n && !memcmp(have, d, n);
  if (f)
    fclose(f);
  free(have);
  return same;
}
static int files_in(const char *dir, const char *with) {
  int n = 0;
  DIR *d = opendir(dir);
  for (struct dirent *e; d && (e = readdir(d));)
    n += strstr(e->d_name, with) != NULL;
  if (d)
    closedir(d);
  return n;
}
static void empty(const char *dir) {
  char path[1400];
  DIR *d = opendir(dir);
  for (struct dirent *e; d && (e = readdir(d));)
    if (e->d_name[0] != '.') {
      snprintf(path, sizeof path, "%s/%s", dir, e->d_name);
      remove(path);
    }
  if (d)
    closedir(d);
}
static enum steam_result add(const struct steam_shortcut *s) {
  asked = 0;
  return steam_add(s, backups);
}

static void the_folder(const char *dir) {
  char path[1400], grid[800], cover[800];
  snprintf(root, sizeof root, "%s/Steam", dir);
  snprintf(backups, sizeof backups, "%s/backups", dir);
  snprintf(config, sizeof config, "%s/userdata/1000/config", root);
  snprintf(vdf, sizeof vdf, "%s/shortcuts.vdf", config);
  snprintf(grid, sizeof grid, "%s/grid", config);
  snprintf(cover, sizeof cover, "%s/cover.png", dir);
  pd_mkdir(dir);
  // What an earlier run left.
  empty(grid), empty(backups), remove(vdf);
  setenv("POKEDAISY_STEAM_DIR", root, 1);
  steam_running_ask = runs;

  snprintf(path, sizeof path, "%s/nowhere", dir);
  setenv("POKEDAISY_STEAM_DIR", path, 1);
  assert(add(&GAME) == STEAM_NONE);
  setenv("POKEDAISY_STEAM_DIR", root, 1);
  static const char *const DIRS[] = {"", "/userdata", "/config", "/userdata/0", "/userdata/1000", "/userdata/1000/config", "/userdata/2000",
                                     "/userdata/2000/config"};
  for (size_t i = 0; i < sizeof DIRS / sizeof *DIRS; i++) {
    snprintf(path, sizeof path, "%s%s", root, DIRS[i]);
    pd_mkdir(path);
  }
  static const char USERS[] = "\"users\"\n{\n\t\"76561197960267728\"\n\t{\n\t\t\"AccountName\"\t\t\"a \\\" b\"\n\t\t\"MostRecent\"\t\t\"0\"\n"
                              "\t\t\"Timestamp\"\t\t\"1900000000\"\n\t}\n\t\"76561197960266728\"\n\t{\n\t\t\"PersonaName\"\t\t\"x\"\n"
                              "\t\t\"MostRecent\"\t\t\"1\"\n\t\t\"Timestamp\"\t\t\"1700000000\"\n\t}\n}\n";
  snprintf(path, sizeof path, "%s/config/loginusers.vdf", root);
  write_file(path, USERS, LEN(USERS));
  char who[32];
  assert(steam_account(root, who, sizeof who) && !strcmp(who, "1000"));

  // Steam open: nothing is written, whether from the start or by the time of the write.
  write_file(vdf, ONE, LEN(ONE));
  for (runsFrom = 1; runsFrom <= 2; runsFrom++)
    assert(add(&GAME) == STEAM_RUNNING && file_is(vdf, ONE, LEN(ONE)));
  runsFrom = 0;
  assert(!files_in(config, "tmp") && !files_in(grid, ".png"));
  // Changed meanwhile: the newer file stays.
  changeIt = true;
  assert(add(&GAME) == STEAM_FAILED && file_is(vdf, GAP, LEN(GAP)));
  changeIt = false;
  assert(!files_in(config, "tmp"));
  // No place for the backup: not touched.
  char keep[700];
  snprintf(keep, sizeof keep, "%s", backups);
  empty(backups);
  snprintf(backups, sizeof backups, "%s/no/such/place", dir);
  assert(add(&GAME) == STEAM_NO_BACKUP && file_is(vdf, GAP, LEN(GAP)));
  snprintf(backups, sizeof backups, "%s", keep);
  // Not a shortcuts file.
  write_file(vdf, "hello", 5);
  assert(add(&GAME) == STEAM_UNREADABLE && file_is(vdf, "hello", 5) && !files_in(backups, ".vdf"));

  // Added: the backup holds the file as it was.
  write_file(vdf, ONE, LEN(ONE));
  uint32_t px[40 * 60];
  for (int i = 0; i < 40 * 60; i++)
    px[i] = i / 40 < 30 ? 0xFFE04020 : 0xFF2040E0;
  assert(pd_png_write(cover, 40, 60, px));
  struct steam_shortcut s = GAME;
  s.cover = cover;
  assert(add(&s) == STEAM_ADDED && files_in(backups, "shortcuts-1000-") == 1 && !files_in(config, "tmp"));
  DIR *d = opendir(backups);
  for (struct dirent *e; (e = readdir(d));)
    if (strstr(e->d_name, ".vdf")) {
      snprintf(path, sizeof path, "%s/%s", backups, e->d_name);
      assert(file_is(path, ONE, LEN(ONE)));
    }
  closedir(d);
  // The artwork, by the entry's number: the cover whole in the middle, itself behind it.
  size_t n;
  uint32_t id;
  enum steam_result r;
  uint8_t *now = steam_shortcuts_with((const uint8_t *)ONE, LEN(ONE), &s, &n, &id, &r);
  assert(now && file_is(vdf, (const char *)now, n));
  free(now);
  static const struct {
    const char *end;
    int w, h;
  } ART[] = {{"p", 600, 900}, {"", 920, 430}, {"_hero", 960, 310}};
  for (int i = 0; i < 3; i++) {
    int w, h;
    snprintf(path, sizeof path, "%s/%u%s.png", grid, id, ART[i].end);
    uint32_t *got = cover_png_read(path, &w, &h);
    assert(got && w == ART[i].w && h == ART[i].h);
    if (i < 2) {
      const uint32_t up = got[(h / 2 - 60) * w + w / 2], down = got[(h / 2 + 60) * w + w / 2];
      assert((up >> 16 & 0xFF) > 200 && (up & 0xFF) < 60 && (down & 0xFF) > 200);
    }
    assert((got[0] >> 16 & 0xFF) < 130 && (got[0] >> 16 & 0xFF) > 60); // the corner: darker, not black
    free(got);
  }
  // Again: the file isn't written, no new backup, and a picture the player chose since stays.
  snprintf(path, sizeof path, "%s/%up.png", grid, id);
  write_file(path, "mine", 4);
  assert(add(&s) == STEAM_UPDATED && files_in(backups, ".vdf") == 1 && file_is(path, "mine", 4));
  // No file at all yet: made, with nothing to back up.
  remove(vdf);
  assert(add(&SELF) == STEAM_ADDED && files_in(backups, ".vdf") == 1);
  // Ten backups are kept.
  for (int i = 0; i < 14; i++) {
    write_file(vdf, ONE, LEN(ONE));
    assert(add(&SELF) == STEAM_ADDED);
  }
  assert(files_in(backups, ".vdf") == 10);
}

int main(int argc, char **argv) {
  assert(argc == 2);
  the_file();
  the_folder(argv[1]);
  puts("steam: ok");
  return 0;
}
