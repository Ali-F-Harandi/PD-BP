/* VIEW MODERN's letter case: ModernCase.kt in C. The menus' words are written in capitals (RETRO draws them so); MODERN writes a
 * label as a sentence ("SAVE EDITOR" -> "Save editor") and anything else in capitals, a game's names, with each word's
 * capital ("PALLET TOWN" -> "Pallet Town"). Keep the lists in step with the Kotlin's. */
#include "modern.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "pd_tr.h"

static const char *const KEEP[] = {"HUD", "GBA", "EXP", "IV", "EV", "RA", "CPU", "FPS", "OK", "KO", "ID", "ROM", "BIOS", "USB", "UI", "QR", "USA",
  "EU", "JPEG", "PNG", "GIF", "TTF", "OTF", "AI", "OT", "VS", "NPC", "IP", "DNS", "API", "AM", "PM", "PKMN", "BGM", "SHA", "IPS", "UPS", "BPS",
  "TV", "LED", "OLED", "GPU", "SOC", NULL};
static const char *const NAMES[][2] = {{"POKEDAISY", "PokeDaisy"}, {"POKéMON", "Pokémon"}, {"POKéDEX", "Pokédex"}, {"POKé", "Poké"}, {"IVS", "IVs"},
  {"EVS", "EVs"}, {"TMS", "TMs"}, {"HMS", "HMs"}, {"ROMS", "ROMs"}, {"ROM'S", "ROM's"}, {"NPCS", "NPCs"}, {"POKéNAV", "PokéNav"}, {"POKéGEAR", "PokéGear"},
  {"POKéMART", "PokéMart"}, {"RETROACHIEVEMENTS", "RetroAchievements"}, {"SCREENSCRAPER", "ScreenScraper"}, {"STEAMGRIDDB", "SteamGridDB"}, {"STEAM", "Steam"},
  {"DISCORD", "Discord"}, {"ANDROID", "Android"}, {"BOOTMII", "BootMii"}, {"KEYS.BIN", "keys.bin"}, {"WII", "Wii"}, {"NINTENDO", "Nintendo"},
  {"MGBA", "mGBA"}, {"MELONDS", "melonDS"}, {"DSPERATE", "DSperate"}, {"BANANADS", "BananaDS"}, {"AZAHAR", "Azahar"}, {"DOLPHIN", "Dolphin"},
  {"RETROARCH", "RetroArch"}, {"GAMESHARK", "GameShark"}, {"CODEBREAKER", "CodeBreaker"}, {"XBRZ", "xBRZ"}, {"XBR", "xBR"}, {"SCALEFX", "ScaleFX"},
  {"GITHUB", "GitHub"}, {"GOOGLE", "Google"}, {"KO-FI", "Ko-fi"}, {"PATREON", "Patreon"}, {"FIRERED", "FireRed"}, {"LEAFGREEN", "LeafGreen"},
  {"HEARTGOLD", "HeartGold"}, {"SOULSILVER", "SoulSilver"}, {"THOR", "Thor"}, {"BLUETOOTH", "Bluetooth"}, {"WI-FI", "Wi-Fi"}, {"NUZLOCKE", "Nuzlocke"},
  {"RAOFFLINEPROXY", "RAOfflineProxy"}, {"DELTA", "Delta"}, {"NR", "Nr"}, {"SP", "Sp"}, {NULL, NULL}};
static const char *const GERMAN_KEEP[] = {"EP", "AP", NULL};
static const char *const GERMAN_SMALL[] = {"der", "die", "das", "den", "dem", "des", "ein", "eine", "einen", "einem", "einer", "und", "oder", "für", "mit",
  "im", "in", "am", "an", "auf", "aus", "von", "vom", "zu", "zum", "zur", "bei", "beim", "nach", "über", "unter", "nicht", "kein", "keine", "ist", "sind",
  "wird", "alle", "jedes", "jeden", "dieses", "diesen", "dieser", "als", "wie", "gegen", "ohne", "durch", "bis", "um", "vor", "pro", NULL};
static const char *const FRENCH_SMALL[] = {"en", "de", "du", "des", "la", "le", "les", "sur", "sous", "et", "à", NULL};
static const char *const ENGLISH_SMALL[] = {"and", "or", "of", "the", "in", "on", "at", "to", "for", "a", "an", "by", "with", NULL};
static const char *const BUTTON_WORDS[] = {"TURBO", "BUTTON", "PRESS", "HOLD", "TAP", "AND", NULL};
static const char *const ARTICLE_BEFORE[] = {"PICK", "ADD", "CREATE", "SEND", "CHOOSE", "MAKE", "USE", "FIND", "START", "RUN", "TAKE", "GIVE", NULL};

static bool among(const char *w, const char *const *list) {
  for (; *list; list++)
    if (!strcmp(*list, w))
      return true;
  return false;
}

/* ---- letters (ASCII and Latin-1, two bytes each: the case never changes a word's length) ---- */
static int size_at(const char *s) { const unsigned char c = (unsigned char)*s; return c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4; }
static bool upper_at(const char *s) {
  const unsigned char c = (unsigned char)s[0], d = (unsigned char)s[1];
  return (c >= 'A' && c <= 'Z') || (c == 0xC3 && d >= 0x80 && d <= 0x9E && d != 0x97) || (c == 0xC5 && d == 0x92);
}
static bool lower_at(const char *s) {
  const unsigned char c = (unsigned char)s[0], d = (unsigned char)s[1];
  return (c >= 'a' && c <= 'z') || (c == 0xC3 && d >= 0xA0 && d != 0xB7) || (c == 0xC3 && d == 0x9F) || (c == 0xC5 && d == 0x93);
}
static bool e_acute(const char *s) { return (unsigned char)s[0] == 0xC3 && (unsigned char)s[1] == 0xA9; }
static bool letter_at(const char *s) { return upper_at(s) || lower_at(s); }
static bool digit_at(const char *s) { return *s >= '0' && *s <= '9'; }
static bool word_at(const char *s) {
  return letter_at(s) || digit_at(s) || *s == '\'' || *s == '-' || ((unsigned char)s[0] == 0xE2 && (unsigned char)s[1] == 0x80 && (unsigned char)s[2] == 0x99);
}
static void lower(char *s) {
  for (; *s; s += size_at(s))
    if (upper_at(s)) {
      if ((unsigned char)*s < 0x80) *s += 32;
      else if ((unsigned char)*s == 0xC3) s[1] = (char)((unsigned char)s[1] + 0x20);
      else s[1] = (char)0x93;
    }
}
static void capital(char *s) {
  if (*s >= 'a' && *s <= 'z') *s -= 32;
  else if ((unsigned char)s[0] == 0xC3 && lower_at(s) && (unsigned char)s[1] != 0x9F) s[1] = (char)((unsigned char)s[1] - 0x20);
}

/* ---- a word ---- */
static bool keeps(const char *w, const char *previous, bool atEnd) {
  int letters = 0, vowels = 0, dots = 0, run = 0, longest = 0;
  char only = 0;
  for (const char *p = w; *p; p += size_at(p)) {
    if (digit_at(p))
      return true; /* 3DS, L2, 2X */
    if (*p == '.') {
      dots++, run = 0;
      continue;
    }
    run++;
    longest = run > longest ? run : longest;
    if (!letter_at(p))
      continue;
    letters++;
    only = *p;
    if ((unsigned char)*p >= 0x80 || strchr("AEIOUY", *p))
      vowels++;
  }
  if (dots && longest <= 1)
    return true; /* S.S */
  if (among(w, KEEP))
    return true;
  if (letters == 1) /* a button (TURBO B), not the article A or the pronoun I */
    return only == 'A' ? (previous && *previous && (among(previous, BUTTON_WORDS) || (atEnd && !among(previous, ARTICLE_BEFORE)))) : only != 'I';
  return letters >= 2 && letters <= 4 && !vowels;
}
static void word(char *w, bool first, bool title, const char *previous, int lang, bool atEnd);
static void hyphenated(char *w, int lang) {
  for (char *p = w; p;) {
    char *dash = strchr(p, '-');
    if (dash)
      *dash = 0;
    if (*p) {
      char small[96];
      snprintf(small, sizeof small, "%s", p);
      lower(small);
      const bool inside = p != w && dash;
      if ((lang == PD_LANG_DE && ((p != w && (!strcmp(small, "up") || !strcmp(small, "ups"))) || (inside && among(small, GERMAN_SMALL)))) ||
          (lang == PD_LANG_FR && inside && among(small, FRENCH_SMALL)))
        lower(p);
      else
        word(p, true, true, NULL, lang, false);
    }
    if (dash)
      *dash = '-';
    p = dash ? dash + 1 : NULL;
  }
}
static void word(char *w, bool first, bool title, const char *previous, int lang, bool atEnd) {
  for (const char *p = w; *p; p += size_at(p))
    if (lower_at(p) && !e_acute(p))
      return;
  for (int i = 0; NAMES[i][0]; i++)
    if (!strcmp(NAMES[i][0], w)) {
      memcpy(w, NAMES[i][1], strlen(w));
      return;
    }
  if (strchr(w, '-') && (title || lang == PD_LANG_DE)) {
    hyphenated(w, lang);
    return;
  }
  for (int i = 0; NAMES[i][0]; i++) { /* POKéDEX'S, POKéMON-LIKE */
    const size_t n = strlen(NAMES[i][0]);
    if (strlen(w) > n && !strncmp(w, NAMES[i][0], n) && !letter_at(w + n)) {
      memcpy(w, NAMES[i][1], n);
      lower(w + n);
      return;
    }
  }
  if (keeps(w, previous, atEnd) || (lang == PD_LANG_DE && among(w, GERMAN_KEEP)) || (lang == PD_LANG_EN && !strcmp(w, "PAR")))
    return;
  lower(w);
  if (first)
    capital(w);
  else if (title && lang == PD_LANG_EN && among(w, ENGLISH_SMALL))
    return;
  else if ((title || lang == PD_LANG_DE) && !(lang == PD_LANG_DE && among(w, GERMAN_SMALL)))
    capital(w);
  else if (lang == PD_LANG_EN && !strcmp(w, "i"))
    *w = 'I';
}

/* [s] (its first [n] bytes) in place: a sentence, or every word with its capital. */
static void plain(char *s, size_t n, bool title, int lang) {
  bool start = true;
  char previous[96] = "";
  bool any = false;
  char *end = s + n;
  for (char *p = s; p < end;) {
    if (!word_at(p)) {
      bool small = false; /* a full stop after an abbreviation written small (e.g.) starts no sentence */
      for (const char *q = previous; *q; q += size_at(q))
        small |= lower_at(q);
      if ((*p == '.' && !small) || *p == '!' || *p == '?')
        start = true;
      p += size_at(p);
      continue;
    }
    char *q = p;
    while (q < end && word_at(q))
      q += size_at(q);
    while (q + 1 < end && *q == '.' && word_at(q + 1)) { /* KEYS.BIN is one word */
      q++;
      while (q < end && word_at(q))
        q += size_at(q);
    }
    char w[96], was[96];
    const size_t len = (size_t)(q - p);
    if (len < sizeof w) {
      memcpy(w, p, len);
      w[len] = 0;
      snprintf(was, sizeof was, "%s", w);
      /* A plural's ending in brackets, "GAME(S)", is part of its word. */
      if (p - s >= 2 && p[-1] == '(' && len <= 3 && q < end && *q == ')' && ((p[-2] >= 'A' && p[-2] <= 'z') || (unsigned char)p[-2] >= 0x80))
        lower(w);
      else
        word(w, start, title, any ? previous : NULL, lang, q >= end);
      memcpy(p, w, len);
      snprintf(previous, sizeof previous, "%s", was);
      any = true;
    }
    start = false;
    p = q;
  }
}

/* ---- is it one of the menus' labels? ---- */
static int by_text(const void *a, const void *b) { return strcmp(*(const char *const *)a, *(const char *const *)b); }
static const char **sorted[PD_LANGS];
static int sortedCount[PD_LANGS];
static const char **labels(int lang, int *n) {
  if (!sorted[lang]) {
    const char **t = malloc((size_t)(pd_tr_table_count + 1) * sizeof *t);
    int k = 0;
    for (int i = 0; t && i < pd_tr_table_count; i++)
      if (pd_tr_table[i].text[lang])
        t[k++] = pd_tr_table[i].text[lang];
    if (t)
      qsort(t, (size_t)k, sizeof *t, by_text);
    sorted[lang] = t;
    sortedCount[lang] = k;
  }
  *n = sortedCount[lang];
  return sorted[lang];
}
static bool is_label(const char *s, int lang) {
  int n;
  const char **t = labels(lang, &n);
  return t && bsearch(&s, t, (size_t)n, sizeof *t, by_text);
}
/* A label with blanks in it ("{0} LEFT", "%d TABS") that [s] fills in: its words a sentence, what's filled in a name. */
static int blank_at(const char *p) {
  if (p[0] == '{' && p[1] >= '0' && p[1] <= '9' && p[2] == '}')
    return 3;
  if (p[0] == '%' && p[1] && strchr("dsu", p[1]))
    return 2;
  return 0;
}
struct fill { const char *from; size_t n; };
static bool fills(const char *label, const char *s, struct fill *out, int depth) {
  for (; *label; label++, s++) {
    const int b = blank_at(label);
    if (b) {
      if (depth >= 4)
        return false;
      for (const char *e = s + 1; ; e++) {
        if (e - s >= 1 && strlen(s) >= (size_t)(e - s) && fills(label + b, e, out, depth + 1)) {
          out[depth] = (struct fill){s, (size_t)(e - s)};
          return true;
        }
        if (!e[-1] || !*e)
          break;
      }
      return false;
    }
    if (*label != *s)
      return false;
  }
  return !*s;
}
static bool filled(char *s, int lang) {
  int n;
  const char **t = labels(lang, &n);
  for (int i = 0; t && i < n; i++) {
    bool blank = false, letters = false;
    for (const char *p = t[i]; *p; p += size_at(p)) {
      const int b = blank_at(p);
      blank |= b > 0;
      if (!b && upper_at(p))
        letters = true;
    }
    if (!blank || !letters)
      continue;
    struct fill f[4] = {{0}};
    char whole[256];
    snprintf(whole, sizeof whole, "%s", s);
    if (!fills(t[i], whole, f, 0))
      continue;
    plain(s, strlen(s), false, lang);
    for (int k = 0; k < 4 && f[k].from; k++) {
      const size_t at = (size_t)(f[k].from - whole);
      memcpy(s + at, f[k].from, f[k].n);
      plain(s + at, f[k].n, true, lang);
    }
    return true;
  }
  return false;
}

/* "in SETTINGS > SETTINGS FILE." inside a sentence: each step reads as that label does. */
static void paths(char *s, int lang) {
  for (char *gt = strstr(s, " > "); gt; gt = strstr(gt + 3, " > ")) {
    char *a = gt, *b = gt + 3;
    while (a > s) { /* back over the words in capitals */
      char *w = a;
      while (w > s && w[-1] != ' ')
        w--;
      if (!upper_at(w) || lower_at(w + size_at(w)))
        break;
      a = w;
      if (a <= s || a[-1] != ' ')
        break;
      char *before = a - 1;
      if (before > s && before[-1] == '>')
        break;
      a = before;
    }
    while (*a == ' ')
      a++;
    char *e = b;
    while (*e) {
      char *w = e;
      if (!upper_at(w) || lower_at(w + size_at(w)))
        break;
      while (*w && word_at(w))
        w += size_at(w);
      e = w;
      if (*e != ' ' || !upper_at(e + 1))
        break;
      e++;
    }
    while (e > b && e[-1] == ' ')
      e--;
    if (a < gt)
      plain(a, (size_t)(gt - a), false, lang);
    if (e > b)
      plain(b, (size_t)(e - b), false, lang);
  }
}

const char *modern_label(const char *s) {
  /* Worked out once a text: the last ones asked for, by hash. */
  static struct kept { uint32_t hash; int lang; char *from, *to; } kept[2048];
  const int lang = pd_tr_language();
  if (!s || !*s || lang == PD_LANG_JA || lang == PD_LANG_KO || lang == PD_LANG_ZH)
    return s;
  int small = 0, big = 0;
  size_t n = 0;
  uint32_t h = 2166136261u;
  const char *last = NULL;
  for (const char *p = s; *p;) {
    const int b = size_at(p);
    if (upper_at(p))
      big++;
    else if (lower_at(p) && !e_acute(p) && !(*p == 'x' && last && (digit_at(last) || (unsigned char)*last == 0xC2)))
      small++;
    last = p;
    for (int i = 0; i < b && *p; i++, n++)
      h = (h ^ (unsigned char)*p++) * 16777619u;
  }
  if (big < 2 || n > 900 || (small * 4 >= big && !strstr(s, " > ")))
    return s;
  struct kept *k = &kept[h % 2048];
  if (k->from && k->hash == h && k->lang == lang && !strcmp(k->from, s))
    return k->to;
  char *from = malloc(n + 1), *to = malloc(n + 1);
  if (!from || !to) {
    free(from);
    free(to);
    return s;
  }
  memcpy(from, s, n + 1);
  memcpy(to, s, n + 1);
  if (small * 4 >= big)
    paths(to, lang);
  else if (is_label(s, lang))
    plain(to, n, false, lang);
  else if (n > 250 || !filled(to, lang))
    plain(to, n, true, lang);
  free(k->from);
  free(k->to);
  *k = (struct kept){h, lang, from, to};
  return to;
}
