// A sign-in kept without its password as typed (secret_file.h).
#include "secret_file.h"

#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#ifdef _WIN32
#include <direct.h>
#define make_dir(p) _mkdir(p)
#else
#include <sys/stat.h>
#include <unistd.h>
#define make_dir(p) mkdir(p, 0755)
#endif

static char dir[2048];
static const char *in(const char *name) {
  static char p[4][4096];
  static int at;
  at = (at + 1) % 4;
  snprintf(p[at], sizeof p[at], "%s/%s", dir, name);
  return p[at];
}
static const char *text(const char *path) {
  static char b[8192];
  FILE *f = fopen(path, "rb");
  b[f ? fread(b, 1, sizeof b - 1, f) : 0] = 0;
  if (f)
    fclose(f);
  return b;
}
static void put(const char *path, const char *t) {
  FILE *f = fopen(path, "wb");
  assert(f);
  fputs(t, f);
  fclose(f);
}

int main(int argc, char **argv) {
  assert(argc > 1);
  snprintf(dir, sizeof dir, "%s", argv[1]);
  make_dir(dir);
  char user[96], secret[96], again[8192];
  bool plain;
  const char *path = in("sign-in.txt");
  char file[4096];
  snprintf(file, sizeof file, "%s", path);
  remove(file);
#ifndef _WIN32
  make_dir(in("home"));
  setenv("HOME", in("home"), 1);
  unsetenv("XDG_CONFIG_HOME");
#endif
  assert(!secret_file_load(file, "t", user, sizeof user, secret, sizeof secret, &plain));

  // There and back, the password nowhere in the file, and never the same file twice.
  static const char LONGEST[] = "0123456789012345678901234567890123456789012345678901234567890123456789012345678901234567890123 ";
  static const char *const words[] = {"p", "a b\"c\\d%", "p\xc3\xa4sswort", "pokedaisy", LONGEST};
  for (size_t i = 0; i < sizeof words / sizeof *words; i++) {
    assert(secret_file_save(file, "t", "pup", words[i]));
    snprintf(again, sizeof again, "%s", text(file));
    assert(!strncmp(again, "pup\n", 4));
    if (strstr(again + 4, "pokedaisy-")) { // not where the key has no folder that lasts (a test in a container's overlay)
      assert(i == 0 || !strstr(strchr(again + 4, ':'), words[i]));
      assert(secret_file_save(file, "t", "pup", words[i]) && strcmp(again, text(file)));
    }
    assert(secret_file_load(file, "t", user, sizeof user, secret, sizeof secret, &plain));
    assert(!strcmp(user, "pup") && !strcmp(secret, words[i]) && plain == !strstr(again + 4, "pokedaisy-"));
  }
  const bool kept = strstr(again + 4, "pokedaisy-") != NULL;
  printf("secret file: %s\n", kept ? "protected" : "no lasting folder for a key here, as typed");

  // An older version's file.
  put(file, "pup\nas typed\n");
  assert(secret_file_load(file, "t", user, sizeof user, secret, sizeof secret, &plain) && plain && !strcmp(secret, "as typed"));

  // Damaged, or from another account: signed out, never a wrong password sent.
  put(file, "pup\npokedaisy-key:00ff\n");
  assert(!secret_file_load(file, "t", user, sizeof user, secret, sizeof secret, &plain) && !user[0] && !secret[0]);
  put(file, "pup\npokedaisy-account:00ff\n");
  assert(!secret_file_load(file, "t", user, sizeof user, secret, sizeof secret, &plain) && !user[0]);
#ifndef _WIN32
  if (kept) {
    const char *key = in("home/.config/pokedaisy/t.key");
    struct stat st;
    assert(secret_file_save(file, "t", "pup", "word"));
    assert(!stat(key, &st) && (st.st_mode & 0777) == 0600 && !stat(file, &st) && (st.st_mode & 0777) == 0600);
    snprintf(again, sizeof again, "%s", text(file));
    assert(secret_file_save(file, "t", "pup", "word")); // a new key: the file from before doesn't open with it
    put(file, again);
    assert(!secret_file_load(file, "t", user, sizeof user, secret, sizeof secret, &plain) && !secret[0]);
    remove(key);
    assert(secret_file_save(file, "t", "pup", "word") && !access(key, F_OK));
    assert(secret_file_save(file, "t", "", "") && access(file, F_OK) && access(key, F_OK)); // signed out: both gone
  }
  // Nowhere for the key: kept as before, still the user's alone.
  setenv("HOME", "/dev/null", 1);
  struct stat st;
  assert(secret_file_save(file, "t", "pup", "word") && !strcmp(text(file), "pup\nword\n") && !stat(file, &st) && (st.st_mode & 0777) == 0600);
#endif
  assert(secret_file_save(file, "t", "", ""));
  puts("secret file: ok");
  return 0;
}
