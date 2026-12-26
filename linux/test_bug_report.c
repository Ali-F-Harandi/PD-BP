/* SEND A BUG REPORT's pure parts (bug_report.c built with PD_BUG_PURE: no SDL, no curl): base64url, the code picked out
 * of the endpoint's answer, the secret lines, the redaction, JSON escaping, the typed note, CRC-32 and the stored zip.
 *   linux-bug-report-test OUT.zip   (the zip is left there: `python3 -m zipfile -t OUT.zip` reads it too) */
#include "bug_report.h"

#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static void b64(void) {
  char out[64];
  // RFC 4648's vectors, base64url without padding.
  assert(pd_bug_b64url((const unsigned char *)"", 0, out, sizeof out) == 0 && !strcmp(out, ""));
  pd_bug_b64url((const unsigned char *)"f", 1, out, sizeof out);
  assert(!strcmp(out, "Zg"));
  pd_bug_b64url((const unsigned char *)"fo", 2, out, sizeof out);
  assert(!strcmp(out, "Zm8"));
  pd_bug_b64url((const unsigned char *)"foobar", 6, out, sizeof out);
  assert(!strcmp(out, "Zm9vYmFy"));
  const unsigned char bin[] = {0xfb, 0xff, 0xbf};
  pd_bug_b64url(bin, 3, out, sizeof out);
  assert(!strcmp(out, "-_-_")); // the url alphabet: - and _, never + and /
  char tiny[4];
  assert(pd_bug_b64url((const unsigned char *)"foobar", 6, tiny, sizeof tiny) == 0 && tiny[0] == 0);
}

static void codes(void) {
  char c[10];
  assert(pd_bug_code_from("{\"code\":\"PD-7KQ3MX\"}\n201", c) && !strcmp(c, "PD-7KQ3MX"));
  assert(!pd_bug_code_from("{\"error\":\"rate_limited\"}\n429", c) && c[0] == 0);
  assert(!pd_bug_code_from("PD-7KQ3M", c));    // too short
  assert(!pd_bug_code_from("PD-7KQ0MX", c));   // 0 isn't in the alphabet
  assert(!pd_bug_code_from("PD-7KQ3MXA", c));  // too long
  assert(!pd_bug_code_from(NULL, c));
}

static void secrets(void) {
  assert(pd_bug_secret_line("ra_token=abc"));
  assert(pd_bug_secret_line("SteamGridDB_Key = x"));
  assert(pd_bug_secret_line("password=1"));
  assert(!pd_bug_secret_line("ff_speed=4"));
  assert(!pd_bug_secret_line("hk_menu=SELECT")); // a hotkey is no key
}

static void redaction(void) {
  const char *log = "saves in /home/deck/PokeDaisy/saves, user deck\n";
  size_t n = 0;
  char *r = pd_bug_redact(log, strlen(log), "/home/deck", "deck", &n);
  assert(r && !strcmp(r, "saves in ~/PokeDaisy/saves, user <user>\n") && n == strlen(r));
  free(r);
  // A short name (under 3 letters) and a lone "/" are left alone: they'd match everywhere.
  r = pd_bug_redact("a/b xy", 6, "/", "xy", &n);
  assert(r && !strcmp(r, "a/b xy"));
  free(r);
  // A name shorter than "<user>" grows the text: the copy has room.
  r = pd_bug_redact("bob bob bob", 11, NULL, "bob", &n);
  assert(r && !strcmp(r, "<user> <user> <user>"));
  free(r);
}

static void json(void) {
  char out[64];
  pd_bug_json_escape("a \"b\"\\c\n", out, sizeof out);
  assert(!strcmp(out, "a \\\"b\\\"\\\\c\\u000a"));
}

static void notes(void) {
  char out[16];
  pd_bug_clean_note(NULL, out, sizeof out);
  assert(!strcmp(out, ""));
  pd_bug_clean_note("  bag\r\n\tcrash  ", out, sizeof out); // breaks and tabs as spaces, ends trimmed, none doubled
  assert(!strcmp(out, "bag crash"));
  pd_bug_clean_note("a\x01" "b\x7f", out, sizeof out);
  assert(!strcmp(out, "ab"));
  pd_bug_clean_note("0123456789abcdefgh", out, sizeof out); // cut to the buffer
  assert(!strcmp(out, "0123456789abcde"));
  pd_bug_clean_note("01234567890123\xc3\xa9", out, sizeof out); // é doesn't fit whole: left out
  assert(!strcmp(out, "01234567890123"));
  pd_bug_clean_note("0123456789012\xc3\xa9" "x", out, sizeof out); // é fits whole: kept
  assert(!strcmp(out, "0123456789012\xc3\xa9"));
  pd_bug_clean_note("012345678901\xe3\x81\x82\xe3\x81\x82", out, sizeof out); // the second あ is cut: dropped
  assert(!strcmp(out, "012345678901\xe3\x81\x82"));
  pd_bug_clean_note("Pokemon \xc3\xa9", out, sizeof out); // short: as it is
  assert(!strcmp(out, "Pokemon \xc3\xa9"));
  pd_bug_clean_note("abc", out, 1);
  assert(!strcmp(out, ""));
}

static void zip(const char *path) {
  assert(pd_bug_crc32("123456789", 9) == 0xCBF43926u);
  struct pd_zip z;
  assert(pd_zip_open(&z, path));
  const char *report = "PokeDaisy bug report\n";
  assert(pd_zip_add(&z, "report.txt", report, strlen(report)));
  assert(pd_zip_add(&z, "logs/2026-12-02_10-00-00/app.log", "line\n", 5));
  assert(pd_zip_add(&z, "empty.txt", "", 0));
  assert(pd_zip_close(&z));
  FILE *f = fopen(path, "rb");
  assert(f);
  unsigned char buf[4096];
  size_t n = fread(buf, 1, sizeof buf, f);
  fclose(f);
  // A local file header first (the endpoint's isZip), the end record last with its 3 entries.
  assert(n > 22 && buf[0] == 'P' && buf[1] == 'K' && buf[2] == 3 && buf[3] == 4);
  const unsigned char *end = buf + n - 22;
  assert(end[0] == 'P' && end[1] == 'K' && end[2] == 5 && end[3] == 6 && end[8] == 3 && end[10] == 3);
  // The first entry's data: right after its header and name, stored as is.
  assert(!memcmp(buf + 30 + strlen("report.txt"), report, strlen(report)));
}

static void game_from_log(void) {
  char f[64], c[64];
  assert(!pd_bug_game_from_log("PokeDaisy 1.7.2 started\nFrame: 683x384\n", f, sizeof f, c, sizeof c));
  assert(pd_bug_game_from_log("PokeDaisy started\r\n[bug] game: Emberpup (USA).gba, core pokedaisy_gba_libretro.dll\r\nFrame\n"
                              "[bug] game: Odd, core name.nds, core pokedaisy_ds_libretro.dll\n",
                              f, sizeof f, c, sizeof c));
  assert(!strcmp(f, "Odd, core name.nds") && !strcmp(c, "pokedaisy_ds_libretro.dll"));
  // Only at a line's start: a game's own text that quotes the tag isn't one.
  assert(pd_bug_game_from_log("[bug] game: A.gb, core gb\nsays [bug] game: B.gb, core x", f, sizeof f, c, sizeof c));
  assert(!strcmp(f, "A.gb") && !strcmp(c, "gb"));
}

int main(int argc, char **argv) {
  b64();
  codes();
  secrets();
  redaction();
  json();
  notes();
  game_from_log();
  zip(argc > 1 ? argv[1] : "bug-report-test.zip");
  puts("bug report: ok");
  return 0;
}
