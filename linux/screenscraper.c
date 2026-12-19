#include "screenscraper.h"

#include <ctype.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pc_json.h"
#if __has_include("ss_login.h")
#include "ss_login.h"
#else
#define SS_DEV_ID ""
#define SS_DEV_PASSWORD ""
#endif

// Names and descriptions are cut to their buffers on purpose.
#if defined(__GNUC__) && !defined(__clang__)
#pragma GCC diagnostic ignored "-Wformat-truncation"
#endif

#define API "https://api.screenscraper.fr/api2/"

bool ss_built(void) {
#ifdef PD_SWITCH
  return false;
#else
  return sizeof SS_DEV_ID > 1 && sizeof SS_DEV_PASSWORD > 1;
#endif
}

static bool put(char *out, size_t len, size_t *o, const char *s) {
  size_t n = strlen(s);
  if (*o + n >= len)
    return false;
  memcpy(out + *o, s, n + 1);
  *o += n;
  return true;
}
static bool put_value(char *out, size_t len, size_t *o, const char *s) {
  for (; *s; s++) {
    char e[4];
    const unsigned char c = (unsigned char)*s;
    if (isalnum(c) || strchr("-._~", c))
      e[0] = (char)c, e[1] = 0;
    else
      snprintf(e, sizeof e, "%%%02X", c);
    if (!put(out, len, o, e))
      return false;
  }
  return true;
}

bool ss_url(char *out, size_t len, const char *endpoint, const char *user, const char *password, const char *const *params) {
  size_t o = 0;
  out[0] = 0;
  const char *const own[] = {"devid", SS_DEV_ID, "devpassword", SS_DEV_PASSWORD, "softname", "PokeDaisy", "output", "json",
                             "ssid", user, "sspassword", password, NULL};
  const char *api = getenv("POCKET_SS_URL"); // tests: a stand-in on this machine
  bool ok = put(out, len, &o, api ? api : API) && put(out, len, &o, endpoint);
  char sep[2] = "?";
  for (int set = 0; ok && set < 2; set++)
    for (const char *const *p = set ? params : own; ok && p && *p; p += 2) {
      if (!p[1] || !p[1][0])
        continue;
      ok = put(out, len, &o, sep) && put(out, len, &o, p[0]) && put(out, len, &o, "=") && put_value(out, len, &o, p[1]);
      sep[0] = '&';
    }
  return ok;
}

/* [needle] (lower case ASCII, or bytes as they are) in [hay], any case. */
static bool has(const char *hay, const char *needle) {
  const size_t n = strlen(needle);
  for (; *hay; hay++) {
    size_t i = 0;
    while (i < n && hay[i] && (char)tolower((unsigned char)hay[i]) == needle[i])
      i++;
    if (i == n)
      return true;
  }
  return false;
}

static int refusal(int http, const char *body) {
  if (has(body, "non trouv") || has(body, "not found"))
    return 404;
  if (has(body, "quota"))
    return 430;
  if (has(body, "blacklist"))
    return 426;
  if (strstr(body, "ferm\xC3\xA9") || strstr(body, "ferm\xE9") || has(body, "closed"))
    return 423;
  if (has(body, "non membre") || has(body, "non-registered") || has(body, "threads"))
    return 429;
  if (has(body, "identifiant") || has(body, "login"))
    return 401;
  if (has(body, "manque") || has(body, "missing"))
    return 400;
  return http >= 200 && http < 300 ? 500 : http;
}

bool ss_fatal(int code) {
  return code == 400 || code == 401 || code == 403 || code == 423 || code == 426 || code == 429 || code == 430 || code == 431;
}

const char *ss_reason(int code) {
  switch (code) {
  case 401: case 403: return "Wrong username or password";
  case 404: return "Game not found";
  case 423: return "ScreenScraper's API is closed for now";
  case 426: return "ScreenScraper doesn't accept this app version";
  case 429: return "Too many requests at once";
  case 430: return "Today's ScreenScraper quota is used up";
  case 431: return "Too many unknown ROMs today";
  default: return "ScreenScraper doesn't answer";
  }
}

int ss_answer(int http, char *body, struct pc_json **json) {
  *json = NULL;
  const char *start = body;
  while (*start && isspace((unsigned char)*start))
    start++;
  if (http < 200 || http >= 300 || *start != '{')
    return refusal(http, body);
  // Its JSON sometimes has a comma before a closing brace: taken out, outside strings.
  bool string = false;
  char *o = body;
  for (const char *p = start; *p; p++) {
    if (string) {
      *o++ = *p;
      if (*p == '\\' && p[1])
        *o++ = *++p;
      else if (*p == '"')
        string = false;
      continue;
    }
    if (*p == ',') {
      const char *q = p + 1;
      while (*q && isspace((unsigned char)*q))
        q++;
      if (*q == '}' || *q == ']')
        continue;
    }
    string = *p == '"';
    *o++ = *p;
  }
  *o = 0;
  struct pc_json *v = pc_json_parse(body, (size_t)(o - body));
  if (!v)
    return 500;
  const struct pc_json *header = pc_json_get(v, "header");
  if (header && strcmp(pc_json_str(pc_json_get(header, "success"), "true"), "true")) {
    const int code = refusal(500, pc_json_str(pc_json_get(header, "error"), ""));
    pc_json_free(v);
    return code;
  }
  *json = v;
  return 200;
}

/* ---- a game ---- */

/* [{"region": "us", "text": "..."}]: the text of the first of [keys] there is, else the first text. */
static const char *pick_text(const struct pc_json *list, const char *key, const char *const *keys) {
  const char *any = "";
  for (int i = 0; i < pc_json_len(list); i++) {
    const char *t = pc_json_str(pc_json_get(pc_json_at(list, i), "text"), "");
    if (*t && !*any)
      any = t;
  }
  for (; *keys; keys++)
    for (int i = 0; i < pc_json_len(list); i++) {
      const struct pc_json *o = pc_json_at(list, i);
      const char *t = pc_json_str(pc_json_get(o, "text"), "");
      if (*t && !strcmp(pc_json_str(pc_json_get(o, key), ""), *keys))
        return t;
    }
  return any;
}

static const char *const *regions(char letter) {
  static const char *const JP[] = {"jp", "wor", "us", "eu", "ss", NULL}, *const EU[] = {"eu", "wor", "us", "ss", "jp", NULL},
                    *const FR[] = {"fr", "eu", "wor", "us", "ss", "jp", NULL}, *const DE[] = {"de", "eu", "wor", "us", "ss", "jp", NULL},
                    *const SP[] = {"sp", "eu", "wor", "us", "ss", "jp", NULL}, *const IT[] = {"it", "eu", "wor", "us", "ss", "jp", NULL},
                    *const US[] = {"us", "wor", "eu", "ss", "jp", NULL};
  return letter == 'J' ? JP : letter == 'P' ? EU : letter == 'F' ? FR : letter == 'D' ? DE : letter == 'S' ? SP : letter == 'I' ? IT : US;
}

static const char *media(const struct pc_json *medias, const char *type, const char *const *order) {
  const char *any = "", *plain = "";
  int best = 99;
  const char *found = "";
  for (int i = 0; i < pc_json_len(medias); i++) {
    const struct pc_json *m = pc_json_at(medias, i);
    const char *url = pc_json_str(pc_json_get(m, "url"), ""), *region = pc_json_str(pc_json_get(m, "region"), "");
    if (strcmp(pc_json_str(pc_json_get(m, "type"), ""), type) || strncmp(url, "http", 4))
      continue;
    if (!*any)
      any = url;
    if (!*region && !*plain)
      plain = url;
    for (int r = 0; order[r]; r++)
      if (r < best && !strcmp(region, order[r]))
        best = r, found = url;
  }
  return *found ? found : *plain ? plain : any;
}

static void one_line(char *out, size_t len, const char *s) { // runs of white space as one space
  size_t o = 0;
  bool gap = false;
  for (; *s && o + 1 < len; s++) {
    if (isspace((unsigned char)*s)) {
      gap = o > 0;
      continue;
    }
    if (gap && o + 2 < len)
      out[o++] = ' ';
    gap = false;
    out[o++] = *s;
  }
  while (o && *s && ((unsigned char)*s & 0xC0) == 0x80) // cut inside a character: the whole character goes
    if (((unsigned char)out[--o] & 0xC0) != 0x80)
      break;
  out[o] = 0;
}

static bool game_from(const struct pc_json *jeu, char letter, const char *lang, struct ss_info *out) {
  memset(out, 0, sizeof *out);
  const struct pc_json *id = pc_json_get(jeu, "id");
  const char *ids = pc_json_str(id, "");
  if (pc_json_num(id, 0) <= 0 && (!*ids || !strcmp(ids, "0")))
    return false;
  const char *const *order = regions(letter);
  const char *const langs[] = {lang, "en", NULL};
  out->found = true;
  one_line(out->name, sizeof out->name, pick_text(pc_json_get(jeu, "noms"), "region", order));
  one_line(out->synopsis, sizeof out->synopsis, pick_text(pc_json_get(jeu, "synopsis"), "langue", langs));
  one_line(out->released, sizeof out->released, pick_text(pc_json_get(jeu, "dates"), "region", order));
  one_line(out->developer, sizeof out->developer, pc_json_str(pc_json_get(pc_json_get(jeu, "developpeur"), "text"), ""));
  one_line(out->publisher, sizeof out->publisher, pc_json_str(pc_json_get(pc_json_get(jeu, "editeur"), "text"), ""));
  one_line(out->players, sizeof out->players, pc_json_str(pc_json_get(pc_json_get(jeu, "joueurs"), "text"), ""));
  one_line(out->rating, sizeof out->rating, pc_json_str(pc_json_get(pc_json_get(jeu, "note"), "text"), ""));
  const struct pc_json *genres = pc_json_get(jeu, "genres");
  for (int i = 0, n = 0; i < pc_json_len(genres) && n < 2; i++) {
    const char *g = pick_text(pc_json_get(pc_json_at(genres, i), "noms"), "langue", langs);
    if (!*g)
      continue;
    const size_t at = strlen(out->genre);
    snprintf(out->genre + at, sizeof out->genre - at, "%s%s", n++ ? " / " : "", g);
  }
  // Its box, as a PNG no bigger than the list needs (the API scales and converts).
  const char *box = media(pc_json_get(jeu, "medias"), "box-2D", order);
  if (*box && strlen(box) + 48 < sizeof out->box)
    snprintf(out->box, sizeof out->box, "%s&outputformat=png&maxwidth=512&maxheight=512", box);
  return true;
}

bool ss_game(const struct pc_json *json, char letter, const char *lang, struct ss_info *out) {
  return game_from(pc_json_get(pc_json_get(json, "response"), "jeu"), letter, lang, out);
}

bool ss_account(const struct pc_json *json, char *name, size_t len, int *used, int *most) {
  const struct pc_json *u = pc_json_get(pc_json_get(json, "response"), "ssuser");
  if (!u)
    return false;
  snprintf(name, len, "%s", pc_json_str(pc_json_get(u, "id"), ""));
  *used = atoi(pc_json_str(pc_json_get(u, "requeststoday"), "0"));
  *most = atoi(pc_json_str(pc_json_get(u, "maxrequestsperday"), "0"));
  return true;
}

/* ---- names ---- */

/* [s] with its Latin letters' accents dropped (Pokémon -> Pokemon), other characters as they are. */
static void fold(const char *s, char *out, size_t len) {
  static const char LATIN[] = "AAAAAA\0CEEEEIIII\0NOOOOO\0OUUUUY\0\0aaaaaa\0ceeeeiiii\0nooooo\0ouuuuy\0y"; // U+00C0..U+00FF
  size_t o = 0;
  for (; *s && o + 1 < len; s++) {
    const unsigned char a = (unsigned char)s[0], b = (unsigned char)s[1];
    if (a == 0xC3 && b >= 0x80 && b < 0xC0 && LATIN[b - 0x80]) {
      out[o++] = LATIN[b - 0x80];
      s++;
    } else
      out[o++] = *s;
  }
  out[o] = 0;
}

static void drop_brackets(char *s) {
  char *o = s;
  int in = 0;
  for (const char *p = s; *p; p++) {
    if (*p == '(' || *p == '[')
      in++;
    else if ((*p == ')' || *p == ']') && in)
      in--, *o++ = ' ';
    else if (!in)
      *o++ = *p;
  }
  *o = 0;
}

void ss_query(const char *title, char *out, size_t len) {
  char t[256];
  fold(title, t, sizeof t);
  drop_brackets(t);
  one_line(out, len, t);
}

/* A title's words that tell one game from another: lower case, a run of single letters one word (R.O.W.E. -> rowe). */
#define WORDS 16
static int words(const char *title, char w[WORDS][32]) {
  static const char *const COMMON[] = {"pokemon", "version", "the", "and", "of"};
  char t[256], run[32] = "", cur[32] = "";
  int n = 0;
  ss_query(title, t, sizeof t);
  for (const char *p = t;; p++) {
    const size_t c = strlen(cur);
    if (*p && isalnum((unsigned char)*p)) {
      if (c + 1 < sizeof cur)
        cur[c] = (char)tolower((unsigned char)*p), cur[c + 1] = 0;
      continue;
    }
    const size_t r = strlen(run);
    if (c == 1 && r + 1 < sizeof run)
      run[r] = cur[0], run[r + 1] = 0;
    const char *const add[2] = {(c > 1 || !*p) && *run ? run : "", c > 1 ? cur : ""};
    for (int k = 0; k < 2; k++) {
      bool common = !add[k][0];
      for (size_t i = 0; i < sizeof COMMON / sizeof *COMMON; i++)
        common |= !strcmp(add[k], COMMON[i]);
      if (!common && n < WORDS)
        snprintf(w[n++], 32, "%s", add[k]);
    }
    if (c > 1)
      run[0] = 0;
    cur[0] = 0;
    if (!*p)
      return n;
  }
}

/* 0 = another game, 1 = one of its names has every telling word of [title], 2 = and no other. */
static int name_match(const struct pc_json *jeu, const char *title) {
  char ours[WORDS][32], theirs[WORDS][32];
  const int n = words(title, ours);
  const struct pc_json *names = pc_json_get(jeu, "noms");
  int best = 0;
  for (int i = 0; n && i < pc_json_len(names); i++) {
    const char *name = pc_json_str(pc_json_get(pc_json_at(names, i), "text"), "");
    char plain[256], compact[256];
    size_t o = 0;
    fold(name, plain, sizeof plain);
    for (const char *p = plain; *p; p++)
      if (isalnum((unsigned char)*p))
        compact[o++] = (char)tolower((unsigned char)*p);
    compact[o] = 0;
    const int m = words(name, theirs);
    int hit = 0, own = 0;
    for (int k = 0; k < n; k++) {
      bool word = false;
      for (int j = 0; j < m; j++)
        word |= !strcmp(ours[k], theirs[j]);
      own += word;
      hit += word || (strlen(ours[k]) > 2 && strstr(compact, ours[k])); // "x" only as a word of its own
    }
    if (hit == n)
      best = own == n && m == n ? 2 : best ? best : 1;
  }
  return best;
}

bool ss_search(const struct pc_json *json, const char *title, char letter, const char *lang, struct ss_info *out) {
  const struct pc_json *list = pc_json_get(pc_json_get(json, "response"), "jeux");
  for (int want = 2; want; want--) // the one named exactly that first
    for (int i = 0; i < pc_json_len(list); i++)
      if (name_match(pc_json_at(list, i), title) >= want && game_from(pc_json_at(list, i), letter, lang, out))
        return true;
  return false;
}

const char *ss_base_title(const char *code) {
  static const struct { const char *code, *title; } BASE[] = {
      {"BPR", "Pokemon FireRed Version"}, {"BPG", "Pokemon LeafGreen Version"}, {"BPE", "Pokemon Emerald Version"},
      {"AXV", "Pokemon Ruby Version"},    {"AXP", "Pokemon Sapphire Version"}};
  for (size_t i = 0; code && i < sizeof BASE / sizeof *BASE; i++)
    if (!strncmp(code, BASE[i].code, 3))
      return BASE[i].title;
  return NULL;
}

/* ---- kept on the device: one "key=value" a line ---- */

static const struct { const char *key; size_t at, size; } FIELDS[] = {
#define F(f) {#f, offsetof(struct ss_info, f), sizeof((struct ss_info *)0)->f}
    F(name), F(released), F(developer), F(publisher), F(genre), F(players), F(rating), F(synopsis),
#undef F
};

bool ss_info_write(const char *path, const struct ss_info *info) {
  char tmp[4200];
  if (snprintf(tmp, sizeof tmp, "%s.tmp", path) >= (int)sizeof tmp)
    return false;
  FILE *f = fopen(tmp, "w");
  if (!f)
    return false;
  fprintf(f, "found=%d\nchecked=%lld\n", info->found, info->checked);
  for (size_t i = 0; i < sizeof FIELDS / sizeof *FIELDS; i++)
    fprintf(f, "%s=%s\n", FIELDS[i].key, (const char *)info + FIELDS[i].at);
  if (fclose(f)) {
    remove(tmp);
    return false;
  }
#ifdef _WIN32
  remove(path);
#endif
  return !rename(tmp, path);
}

bool ss_info_read(const char *path, struct ss_info *out) {
  memset(out, 0, sizeof *out);
  FILE *f = fopen(path, "r");
  if (!f)
    return false;
  char line[sizeof out->synopsis + 64];
  while (fgets(line, sizeof line, f)) {
    line[strcspn(line, "\r\n")] = 0;
    char *eq = strchr(line, '=');
    if (!eq)
      continue;
    *eq++ = 0;
    if (!strcmp(line, "found"))
      out->found = atoi(eq) != 0;
    else if (!strcmp(line, "checked"))
      out->checked = atoll(eq);
    for (size_t i = 0; i < sizeof FIELDS / sizeof *FIELDS; i++)
      if (!strcmp(line, FIELDS[i].key))
        snprintf((char *)out + FIELDS[i].at, FIELDS[i].size, "%s", eq);
  }
  fclose(f);
  return true;
}
