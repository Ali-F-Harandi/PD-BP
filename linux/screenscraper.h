/* ScreenScraper (screenscraper.fr, API v2) for the game list: a game's box art, its facts and its description, as the app's
 * ScreenScraperClient and GameMedia have them. This file only reads answers and matches names (tested without a network:
 * test_screenscraper.c); library.c's download thread asks, one request at a time (a free account's allowance).
 *
 * Every request carries two logins: PokeDaisy's own developer account (a build secret: screenscraper.devId / devPassword in
 * the untracked local.properties or SCREENSCRAPER_DEV_ID / _PASSWORD, written into the build folder's ss_login.h by
 * screenscraper.cmake) and the player's screenscraper.fr account. Neither is ever logged, and a request's address goes to
 * curl in a file only this user can read. A build without the developer login has no SCREENSCRAPER row. */
#ifndef PD_SCREENSCRAPER_H
#define PD_SCREENSCRAPER_H

#include <stdbool.h>
#include <stddef.h>

struct pc_json;

/* This build carries the developer login (never on the Switch, which stays offline). */
bool ss_built(void);

/* A game's media kept as DATA/media/<rom>.txt. [found] false: ScreenScraper doesn't know it ([checked] when that was). */
struct ss_info {
  bool found;
  long long checked; // seconds since 1970
  char name[128], released[16], developer[64], publisher[64], genre[96], players[16], rating[8], synopsis[2048];
  char box[1024]; // where its box art is (not kept: the address carries the logins)
};

enum { SS_GB = 9, SS_GBC = 10, SS_GBA = 12, SS_DS = 15, SS_GC = 13, SS_3DS = 17 }; // ScreenScraper's system ids

/* A request's whole address into out: [endpoint] (jeuInfos.php...), the logins, then key / value pairs up to a NULL key
 * (empty values left out). false when it doesn't fit. */
bool ss_url(char *out, size_t len, const char *endpoint, const char *user, const char *password, const char *const *params);

/* What an answer means: 200 with *json (the caller frees it with pc_json_free), else the code a refusal really is - it
 * answers most with HTTP 200 and a line of French. [body] is changed (trailing commas). */
int ss_answer(int http, char *body, struct pc_json **json);
/* No use asking for the next game either: a bad login, the day's quota, the API closed. */
bool ss_fatal(int code);
/* A refusal in words for the player (English, a pd_tr key). */
const char *ss_reason(int code);

/* jeuInfos.php's game; [letter] the cart's language letter (its media's region), [lang] "en", "fr"... */
bool ss_game(const struct pc_json *json, char letter, const char *lang, struct ss_info *out);
/* jeuRecherche.php's best hit that really is the game [title] names (GameMedia.nameMatches). */
bool ss_search(const struct pc_json *json, const char *title, char letter, const char *lang, struct ss_info *out);
/* ssuserInfos.php's account name and the day's requests; false when the answer holds none. */
bool ss_account(const struct pc_json *json, char *name, size_t len, int *used, int *most);

/* The search for [title]: accents and what's in brackets dropped. */
void ss_query(const char *title, char *out, size_t len);
/* The retail game a hack with this header code is built on (BPR -> FireRed), NULL for none. */
const char *ss_base_title(const char *code);

bool ss_info_write(const char *path, const struct ss_info *info);
bool ss_info_read(const char *path, struct ss_info *out);

#endif
