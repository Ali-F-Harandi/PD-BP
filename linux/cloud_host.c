// See cloud_host.h. One worker thread runs every cloud call, one job at a time; the loop that draws only reads a snapshot
// of what the worker last learned (under [mx]).
#include "cloud_host.h"

// Names, titles and device names are cut to the fields' sizes on purpose (the server takes 40 / 80 characters anyway);
// paths and URLs are made of a uid, a 40-hex key and fixed words, far under their buffers.
#if defined(__GNUC__) && !defined(__clang__)
#pragma GCC diagnostic ignored "-Wformat-truncation"
#endif

#include <SDL.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>
#include <time.h>
#ifdef _WIN32
#include <windows.h>
#else
#include <sys/utsname.h>
#include <unistd.h>
#endif

#include "pd_fs.h"
#include "pd_games.h"
#include "pd_sha1.h"
#include "rom_zip.h"
#include "shared_save.h"

#define MAX_LIB 1024
#define MAX_JOBS 64
#define LAUNCH_CHECK_MS 4000
#define LEASE_BEAT_MS 120000
#define PLAYING_UPLOAD_MS 600000

enum job_kind { J_LINK_START, J_LINK_POLL, J_STATUS, J_PREVIEW, J_SYNC_ALL, J_SIGN_OUT, J_BEFORE, J_LOCAL, J_CLOUD, J_UPLOAD, J_HOLD, J_DROP, J_ACH };
struct job {
  enum job_kind kind;
  struct cloud_game g;
  struct cloud_ach_set *ach; // J_ACH's, the job's own (freed once sent)
};

// What was last sent of each game's RetroAchievements (cloud_ach_fingerprint): an unchanged list isn't sent again.
#define ACH_SENT 32
static struct {
  char key[41];
  uint64_t print;
} achSent[ACH_SENT];
static int achSentNext;

static void ach_free(struct cloud_ach_set *s) {
  if (s)
    free(s->items);
  free(s);
}

static SDL_Thread *worker;
static SDL_mutex *mx;
static SDL_cond *wake;
static struct job jobs[MAX_JOBS];
static int jobHead, jobCount;
static bool quitting, available;
static char savesDir[4096], dataDir[4096];
static char deviceName[64], deviceModel[64], version[32];

// What the loop shows, written by the worker under [mx].
static struct {
  bool signedIn, confirmed, syncOn;
  char email[128], plan[16];
  enum cloud_reason status; // the account's (invite only, paused...), CLOUD_OK = fine
  // USE A CODE
  bool linking, linkWaiting;
  char code[16], url[160];
  enum cloud_reason linkError;
  // FIRST SYNC's summary: -1 = still looking
  int up, down, same, pick;
  bool busy; // a sync of the library runs
  long long lastSync;
  enum cloud_reason problem; // the last sync's trouble
  // the game about to start
  bool beforeDone;
  struct cloud_result before;
} view;

static char *libPaths[MAX_LIB];
static int libCount;

/* ---- ROM keys: DATA/cloud/keys.tsv, by path + size + modified time (a DS cart takes a while to hash) ---- */

struct key_entry {
  char path[4096];
  long long size, mtime;
  char sha1[41], code[5], platform[8];
};
static struct key_entry *keys;
static int keyCount, keyCap;

static void keys_load(void) {
  char file[4200], line[4400];
  snprintf(file, sizeof file, "%s/cloud/keys.tsv", dataDir);
  FILE *f = fopen(file, "r");
  while (f && fgets(line, sizeof line, f)) {
    line[strcspn(line, "\r\n")] = 0;
    if (keyCount == keyCap) {
      int c = keyCap ? keyCap * 2 : 64;
      struct key_entry *g = realloc(keys, (size_t)c * sizeof *g);
      if (!g)
        break;
      keys = g;
      keyCap = c;
    }
    struct key_entry *e = &keys[keyCount];
    memset(e, 0, sizeof *e);
    char *t[6] = {0};
    int n = 0;
    for (char *p = line, *tab; n < 6 && p; p = tab ? tab + 1 : NULL, n++) {
      tab = strchr(p, '\t');
      if (tab)
        *tab = 0;
      t[n] = p;
    }
    if (n == 6 && strlen(t[3]) == 40) {
      snprintf(e->path, sizeof e->path, "%s", t[0]);
      e->size = atoll(t[1]);
      e->mtime = atoll(t[2]);
      snprintf(e->sha1, sizeof e->sha1, "%s", t[3]);
      snprintf(e->code, sizeof e->code, "%s", t[4]);
      snprintf(e->platform, sizeof e->platform, "%s", t[5]);
      keyCount++;
    }
  }
  if (f)
    fclose(f);
}

struct hashing {
  struct pd_sha1 s;
  unsigned char head[0x200];
  size_t got;
};
static bool hash_take(void *user, const void *data, size_t n) {
  struct hashing *h = user;
  if (h->got < sizeof h->head) {
    size_t k = n < sizeof h->head - h->got ? n : sizeof h->head - h->got;
    memcpy(h->head + h->got, data, k);
    h->got += k;
  }
  pd_sha1_update(&h->s, data, n);
  return true;
}

static const char *platform_of(const char *name) {
  const char *dot = strrchr(name, '.');
  if (!dot)
    return NULL;
  if (!strcasecmp(dot, ".gba"))
    return "gba";
  if (!strcasecmp(dot, ".gbc"))
    return "gbc";
  if (!strcasecmp(dot, ".gb"))
    return "gb";
  if (!strcasecmp(dot, ".nds"))
    return "nds";
  return NULL;
}

// [rom] as the cloud sees it: its key (the ROM inside, for a .zip), platform, header code, title. [save] given or worked
// out the way run_game does for a game's own save. False = not a game the cloud syncs (a disc, a PC game).
static bool game_of(const char *rom, const char *save, struct cloud_game *g) {
  memset(g, 0, sizeof *g);
  char name[512];
  if (!rom_name(rom, name, sizeof name))
    return false;
  const char *platform = platform_of(name);
  if (!platform)
    return false;
  struct stat st;
  if (stat(rom, &st))
    return false;
  struct key_entry *e = NULL;
  for (int i = 0; i < keyCount; i++)
    if (!strcmp(keys[i].path, rom) && keys[i].size == (long long)st.st_size && keys[i].mtime == (long long)st.st_mtime) {
      e = &keys[i];
      break;
    }
  if (!e) {
    struct hashing *h = calloc(1, sizeof *h);
    if (!h)
      return false;
    pd_sha1_init(&h->s);
    bool whole = rom_read(rom, hash_take, h);
    if (!whole) {
      free(h);
      return false;
    }
    char sha[41], code[5] = "";
    pd_sha1_hex(&h->s, sha);
    if (!strcmp(platform, "gba") && h->got >= 0xB0)
      for (int i = 0; i < 4; i++)
        code[i] = h->head[0xAC + i] >= 0x20 && h->head[0xAC + i] < 0x7F ? (char)h->head[0xAC + i] : '?';
    free(h);
    if (keyCount == keyCap) {
      int c = keyCap ? keyCap * 2 : 64;
      struct key_entry *grown = realloc(keys, (size_t)c * sizeof *grown);
      if (!grown)
        return false;
      keys = grown;
      keyCap = c;
    }
    e = &keys[keyCount++];
    memset(e, 0, sizeof *e);
    snprintf(e->path, sizeof e->path, "%s", rom);
    e->size = (long long)st.st_size;
    e->mtime = (long long)st.st_mtime;
    snprintf(e->sha1, sizeof e->sha1, "%s", sha);
    snprintf(e->code, sizeof e->code, "%s", code);
    snprintf(e->platform, sizeof e->platform, "%s", platform);
    if (!strchr(rom, '\t') && !strchr(rom, '\n')) {
      char file[4200];
      snprintf(file, sizeof file, "%s/cloud/keys.tsv", dataDir);
      FILE *f = fopen(file, "a");
      if (f) {
        fprintf(f, "%s\t%lld\t%lld\t%s\t%s\t%s\n", e->path, e->size, e->mtime, e->sha1, e->code, e->platform);
        fclose(f);
      }
    }
  }
  snprintf(g->key, sizeof g->key, "%s", e->sha1);
  snprintf(g->platform, sizeof g->platform, "%s", e->platform);
  snprintf(g->gameCode, sizeof g->gameCode, "%s", e->code);
  const struct pd_game_entry *known = pd_game_entry_for(e->sha1);
  if (known)
    snprintf(g->title, sizeof g->title, "%s", known->title);
  else {
    const char *dot = strrchr(name, '.');
    snprintf(g->title, sizeof g->title, "%.*s", dot ? (int)(dot - name) : (int)strlen(name), name);
  }
  if (save)
    snprintf(g->save, sizeof g->save, "%s", save);
  else {
    char saveName[512];
    if (!rom_save_name(rom, savesDir, saveName, sizeof saveName))
      snprintf(saveName, sizeof saveName, "%s", name);
    pd_save_path_named(savesDir, rom, saveName, g->save, sizeof g->save);
    // Played from an ALSO LOOK IN or a shared folder (run_game's rule): that file is the one to sync. A copy downloaded into
    // the save folder would be the save from then on.
    struct stat own;
    char elsewhere[4200];
    const int share = stat(g->save, &own) ? shared_save_path(rom, saveName, elsewhere, sizeof elsewhere) : 0;
    if (share < 0)
      return false; // there and it can't be used: the game doesn't open either
    if (share && !stat(elsewhere, &own))
      snprintf(g->save, sizeof g->save, "%s", elsewhere);
  }
  return true;
}

/* ---- the worker ---- */

static void snapshot(void) { // with [mx] held, from the worker (it alone calls cloud_*)
  view.signedIn = cloud_signed_in();
  view.confirmed = cloud_confirmed();
  view.syncOn = cloud_sync_on();
  view.lastSync = cloud_last_sync();
  snprintf(view.email, sizeof view.email, "%s", cloud_email());
}

static void post(enum job_kind kind, const struct cloud_game *g) {
  SDL_LockMutex(mx);
  // A poll, status, preview or library sync already waiting isn't queued twice.
  bool dup = false;
  for (int i = 0; i < jobCount && kind != J_UPLOAD && kind != J_HOLD && kind != J_DROP; i++)
    dup |= jobs[(jobHead + i) % MAX_JOBS].kind == kind;
  if (!dup && jobCount < MAX_JOBS) {
    struct job *j = &jobs[(jobHead + jobCount++) % MAX_JOBS];
    j->kind = kind;
    if (g)
      j->g = *g;
    else
      memset(&j->g, 0, sizeof j->g);
    j->ach = NULL;
    SDL_CondSignal(wake);
  }
  SDL_UnlockMutex(mx);
}

// The library's games, read with [mx] held (the loop may hand over a new list meanwhile).
static int lib_copy(char ***out) {
  SDL_LockMutex(mx);
  int n = libCount;
  char **copy = n ? calloc((size_t)n, sizeof *copy) : NULL;
  for (int i = 0; copy && i < n; i++)
    copy[i] = strdup(libPaths[i]);
  SDL_UnlockMutex(mx);
  *out = copy;
  return copy ? n : 0;
}
static void lib_free(char **list, int n) {
  for (int i = 0; i < n; i++)
    free(list[i]);
  free(list);
}

static void run(const struct job *j) {
  switch (j->kind) {
  case J_LINK_START: {
    char code[16], url[160];
    enum cloud_reason why = cloud_link_start(code, url);
    SDL_LockMutex(mx);
    view.linkWaiting = why == CLOUD_OK;
    view.linkError = why;
    snprintf(view.code, sizeof view.code, "%s", why ? "" : code);
    snprintf(view.url, sizeof view.url, "%s", why ? "" : url);
    SDL_UnlockMutex(mx);
    break;
  }
  case J_LINK_POLL: {
    enum cloud_reason why;
    int s = cloud_link_poll(&why);
    SDL_LockMutex(mx);
    if (s != 0) {
      view.linking = view.linkWaiting = false;
      view.linkError = s > 0 ? CLOUD_OK : why ? why : CLOUD_REFUSED;
      view.up = -1;
    }
    snapshot();
    SDL_UnlockMutex(mx);
    if (s > 0) {
      post(J_STATUS, NULL);
      post(J_PREVIEW, NULL);
    }
    break;
  }
  case J_STATUS: {
    char plan[16] = "";
    enum cloud_reason why = cloud_signed_in() ? cloud_status(plan) : CLOUD_SIGNED_OUT;
    SDL_LockMutex(mx);
    view.status = why == CLOUD_OFFLINE ? view.status : why;
    snprintf(view.plan, sizeof view.plan, "%s", plan);
    snapshot();
    SDL_UnlockMutex(mx);
    break;
  }
  case J_PREVIEW: {
    struct cloud_head *heads = NULL;
    int count = 0;
    enum cloud_reason why;
    if (!cloud_heads(&heads, &count, &why)) {
      SDL_LockMutex(mx);
      view.problem = why;
      SDL_UnlockMutex(mx);
      break;
    }
    char **list;
    int n = lib_copy(&list);
    int up = 0, down = 0, same = 0, pick = 0;
    for (int i = 0; i < n && !quitting; i++) {
      struct cloud_game g;
      if (!game_of(list[i], NULL, &g))
        continue;
      struct cloud_head none = {0}, *h = &none;
      for (int k = 0; k < count; k++)
        if (!strcmp(heads[k].gameKey, g.key))
          h = &heads[k];
      switch (cloud_preview(&g, h)) {
      case CLOUD_UPLOAD: up++; break;
      case CLOUD_DOWNLOAD: down++; break;
      case CLOUD_NOTHING:
      case CLOUD_ADOPT: same++; break;
      case CLOUD_CONFLICT:
      case CLOUD_FIRST_CONFLICT:
      case CLOUD_ASK_ROLLBACK: pick++; break;
      default: break;
      }
    }
    lib_free(list, n);
    free(heads);
    SDL_LockMutex(mx);
    view.up = up, view.down = down, view.same = same, view.pick = pick;
    SDL_UnlockMutex(mx);
    break;
  }
  case J_SYNC_ALL: {
    SDL_LockMutex(mx);
    view.busy = true;
    SDL_UnlockMutex(mx);
    char **list;
    int n = lib_copy(&list);
    enum cloud_reason trouble = CLOUD_OK;
    for (int i = 0; i < n && !quitting; i++) {
      struct cloud_game g;
      if (!game_of(list[i], NULL, &g))
        continue;
      struct cloud_result r;
      cloud_sync(&g, false, &r); // a conflict keeps its mark: asked when that game starts
      if (r.out == CLOUD_FAILED) {
        trouble = r.why;
        if (r.why == CLOUD_OFFLINE || r.why == CLOUD_SIGNED_OUT || r.why == CLOUD_NOT_INVITED || r.why == CLOUD_PAUSED ||
            r.why == CLOUD_REVOKED)
          break; // no use going on
      }
    }
    lib_free(list, n);
    SDL_LockMutex(mx);
    view.busy = false;
    view.problem = trouble;
    snapshot();
    SDL_UnlockMutex(mx);
    break;
  }
  case J_SIGN_OUT:
    cloud_sign_out();
    SDL_LockMutex(mx);
    snapshot();
    view.status = CLOUD_OK;
    SDL_UnlockMutex(mx);
    break;
  case J_BEFORE:
  case J_LOCAL:
  case J_CLOUD: {
    struct cloud_result r;
    memset(&r, 0, sizeof r);
    if (j->kind == J_BEFORE) {
      char other[48];
      cloud_sync(&j->g, false, &r);
      if (r.out != CLOUD_FAILED && r.out != CLOUD_CONFLICTED && r.out != CLOUD_ROLLBACK && cloud_lease_elsewhere(j->g.key, other)) {
        // Played elsewhere right now: asked before this one starts too (the sync's answer is kept).
        snprintf(r.head.deviceName, sizeof r.head.deviceName, "%s", other);
        r.out = CLOUD_WAITING; // read by the loop as "open on <device>"
      }
    } else if (j->kind == J_LOCAL)
      cloud_keep_local(&j->g, &r);
    else
      cloud_keep_cloud(&j->g, &r);
    SDL_LockMutex(mx);
    view.before = r;
    view.beforeDone = true;
    snapshot();
    SDL_UnlockMutex(mx);
    break;
  }
  case J_UPLOAD: {
    struct cloud_result r;
    cloud_sync(&j->g, true, &r);
    SDL_LockMutex(mx);
    view.problem = r.out == CLOUD_FAILED ? r.why : CLOUD_OK;
    snapshot();
    SDL_UnlockMutex(mx);
    break;
  }
  case J_HOLD:
    cloud_hold_lease(j->g.key);
    break;
  case J_DROP:
    cloud_drop_lease(j->g.key);
    break;
  case J_ACH: {
    if (!cloud_signed_in() || !cloud_confirmed() || !cloud_sync_on())
      break; // the saves don't move either
    uint64_t print = cloud_ach_fingerprint(j->ach);
    int slot = -1;
    for (int i = 0; i < ACH_SENT; i++)
      if (!strcmp(achSent[i].key, j->g.key))
        slot = i;
    if (slot >= 0 && achSent[slot].print == print)
      break;
    if (cloud_put_achievements(j->g.key, j->ach, NULL)) {
      if (slot < 0) {
        slot = achSentNext;
        achSentNext = (achSentNext + 1) % ACH_SENT;
      }
      snprintf(achSent[slot].key, sizeof achSent[slot].key, "%s", j->g.key);
      achSent[slot].print = print;
    }
    break;
  }
  }
}

static int work(void *unused) {
  (void)unused;
  for (;;) {
    SDL_LockMutex(mx);
    while (!jobCount && !quitting)
      SDL_CondWait(wake, mx);
    if (quitting && !jobCount) {
      SDL_UnlockMutex(mx);
      return 0;
    }
    struct job j = jobs[jobHead];
    jobHead = (jobHead + 1) % MAX_JOBS;
    jobCount--;
    SDL_UnlockMutex(mx);
    cloud_lock();
    run(&j);
    cloud_unlock();
    ach_free(j.ach);
  }
}

/* ---- setup ---- */

void cloud_host_init(const char *data, const char *saves, const char *ver, cloud_backup_fn backup) {
  snprintf(dataDir, sizeof dataDir, "%s", data);
  snprintf(savesDir, sizeof savesDir, "%s", saves);
  snprintf(version, sizeof version, "%s", ver);
#ifdef _WIN32
  DWORD n = sizeof deviceName;
  if (!GetComputerNameA(deviceName, &n))
    snprintf(deviceName, sizeof deviceName, "Windows PC");
  snprintf(deviceModel, sizeof deviceModel, "Windows");
  const char *platform = "windows";
#else
  if (gethostname(deviceName, sizeof deviceName))
    snprintf(deviceName, sizeof deviceName, "Linux");
  deviceName[sizeof deviceName - 1] = 0;
  struct utsname u;
  snprintf(deviceModel, sizeof deviceModel, "Linux %s", uname(&u) ? "" : u.machine);
  const char *platform = "linux";
#endif
  struct cloud_device dev = {deviceName, deviceModel, platform, version};
  cloud_init(dataDir, &dev, backup);
  available = cloud_configured();
  if (!available)
    return;
  keys_load();
  view.up = -1;
  mx = SDL_CreateMutex();
  wake = SDL_CreateCond();
  SDL_LockMutex(mx);
  snapshot();
  SDL_UnlockMutex(mx);
  worker = mx && wake ? SDL_CreateThread(work, "cloud", NULL) : NULL;
  available = worker != NULL;
  if (available && view.signedIn)
    post(J_STATUS, NULL);
}

void cloud_host_quit(void) {
  if (!worker)
    return;
  SDL_LockMutex(mx);
  quitting = true; // a library sync stops between games; the worker ends once the queue is empty
  // Uploads already queued still go (a game just closed); the rest is dropped.
  int kept = 0;
  for (int i = 0; i < jobCount; i++) {
    struct job j = jobs[(jobHead + i) % MAX_JOBS];
    if (j.kind == J_UPLOAD || j.kind == J_DROP || j.kind == J_ACH)
      jobs[(jobHead + kept++) % MAX_JOBS] = j;
    else
      ach_free(j.ach);
  }
  jobCount = kept;
  SDL_CondSignal(wake);
  SDL_UnlockMutex(mx);
  SDL_WaitThread(worker, NULL);
  worker = NULL;
}

bool cloud_host_available(void) { return available; }

void cloud_host_value(char *out, int len) {
  if (!available) {
    snprintf(out, (size_t)len, "OFF");
    return;
  }
  SDL_LockMutex(mx);
  if (!view.signedIn)
    snprintf(out, (size_t)len, "SIGN IN");
  else if (!view.confirmed)
    snprintf(out, (size_t)len, "FIRST SYNC");
  else
    snprintf(out, (size_t)len, "%s", view.syncOn ? "ON" : "OFF");
  SDL_UnlockMutex(mx);
}

void cloud_host_library(char *const *paths, int count, const char *saves) {
  if (!available)
    return;
  SDL_LockMutex(mx);
  snprintf(savesDir, sizeof savesDir, "%s", saves);
  for (int i = 0; i < libCount; i++)
    free(libPaths[i]);
  libCount = 0;
  for (int i = 0; i < count && i < MAX_LIB; i++)
    if ((libPaths[libCount] = strdup(paths[i])))
      libCount++;
  bool sync = view.signedIn && view.confirmed && view.syncOn;
  SDL_UnlockMutex(mx);
  if (sync)
    post(J_SYNC_ALL, NULL);
}

/* ---- the page ---- */

enum act { A_NONE, A_CODE, A_CANCEL_CODE, A_START, A_NOT_NOW, A_TOGGLE, A_SYNC_NOW, A_SIGN_OUT, A_LOCAL, A_CLOUD, A_LATER, A_SEND, A_HERE, A_CANCEL };
#define ROWS 12
static char rowText[ROWS][96];
static const char *rowPtr[ROWS];
static enum act rowAct[ROWS];
static int rowCount;
static struct pd_menu page;
static bool pageOpen;
static char pageTitle[64];
static unsigned lastPoll;

static void row(enum act a, const char *fmt, const char *arg) {
  if (rowCount >= ROWS)
    return;
  snprintf(rowText[rowCount], sizeof rowText[rowCount], fmt, arg ? arg : "");
  rowAct[rowCount] = a;
  rowPtr[rowCount] = rowText[rowCount];
  rowCount++;
}

static void ago(long long ms, char *out, size_t n) {
  long long now = (long long)time(NULL) * 1000, d = (now - ms) / 60000;
  if (ms <= 0)
    snprintf(out, n, "NEVER");
  else if (d < 1)
    snprintf(out, n, "JUST NOW");
  else if (d < 60)
    snprintf(out, n, "%lld MIN AGO", d);
  else if (d < 48 * 60)
    snprintf(out, n, "%lld H AGO", d / 60);
  else
    snprintf(out, n, "%lld DAYS AGO", d / 1440);
}

static void build(void) {
  int keep = page.selected;
  rowCount = 0;
  SDL_LockMutex(mx);
  snprintf(pageTitle, sizeof pageTitle, "CLOUD SYNC");
  if (view.linking) {
    if (view.linkWaiting) {
      row(A_NONE, "CODE  %s", view.code);
      row(A_NONE, "OPEN CLOUD.POKEDAISY.COM/LINK", NULL);
      row(A_NONE, "OR ADD A DEVICE ON A SIGNED-IN ONE", NULL);
      row(A_NONE, "WAITING FOR YOUR OK...", NULL);
    } else
      row(A_NONE, "GETTING A CODE...", NULL);
    row(A_CANCEL_CODE, "CANCEL", NULL);
  } else if (!view.signedIn) {
    row(A_NONE, "YOUR SAVES ON EVERY DEVICE", NULL);
    if (view.linkError)
      row(A_NONE, "%s", cloud_reason_text(view.linkError));
    row(A_CODE, "USE A CODE", NULL);
  } else {
    row(A_NONE, "SIGNED IN AS %s", view.email[0] ? view.email : "YOU");
    if (view.status != CLOUD_OK)
      row(A_NONE, "%s", cloud_reason_text(view.status));
    if (!view.confirmed) {
      char line[96];
      if (view.up < 0)
        snprintf(line, sizeof line, "LOOKING AT YOUR GAMES...");
      else
        snprintf(line, sizeof line, "%d UP, %d DOWN, %d SAME, %d TO PICK", view.up, view.down, view.same, view.pick);
      row(A_NONE, "%s", line);
      row(A_START, "START SYNC", NULL);
      row(A_NOT_NOW, "NOT NOW", NULL);
    } else {
      row(A_TOGGLE, view.syncOn ? "SYNC SAVES  ON" : "SYNC SAVES  OFF", NULL);
      char when[32], line[96];
      ago(view.lastSync, when, sizeof when);
      if (view.busy)
        snprintf(line, sizeof line, "SYNCING...");
      else if (view.problem != CLOUD_OK)
        snprintf(line, sizeof line, "%s", cloud_reason_text(view.problem));
      else
        snprintf(line, sizeof line, "UP TO DATE, %s", when);
      row(A_NONE, "%s", line);
      row(A_SYNC_NOW, "SYNC NOW", NULL);
      row(A_NONE, "THIS DEVICE  %s", deviceName);
    }
    row(A_SIGN_OUT, "SIGN OUT", NULL);
  }
  SDL_UnlockMutex(mx);
  pd_menu_init(&page, pageTitle, rowPtr, rowCount);
  page.overlay = true;
  page.selected = keep >= 0 && keep < rowCount ? keep : 0;
  // The cursor starts on something to do, not a line of text.
  if (rowAct[page.selected] == A_NONE)
    for (int i = 0; i < rowCount; i++)
      if (rowAct[i] != A_NONE) {
        page.selected = i;
        break;
      }
}

void cloud_host_open(void) {
  if (!available)
    return;
  pageOpen = true;
  page.selected = -1;
  SDL_LockMutex(mx);
  bool in = view.signedIn, confirmed = view.confirmed;
  if (in && !confirmed)
    view.up = -1;
  SDL_UnlockMutex(mx);
  if (in) {
    post(J_STATUS, NULL);
    if (!confirmed)
      post(J_PREVIEW, NULL);
  }
  build();
}

bool cloud_host_page_open(void) { return pageOpen; }
struct pd_menu *cloud_host_page(void) { return &page; }

void cloud_host_back(void) {
  SDL_LockMutex(mx);
  bool linking = view.linking;
  view.linking = view.linkWaiting = false;
  SDL_UnlockMutex(mx);
  if (linking) {
    cloud_lock(); // the worker may be mid-poll: wait for it, then forget the code
    cloud_link_cancel();
    cloud_unlock();
  }
  pageOpen = false;
}

void cloud_host_pick(int r) {
  if (r < 0 || r >= rowCount)
    return;
  switch (rowAct[r]) {
  case A_CODE:
    SDL_LockMutex(mx);
    view.linking = true;
    view.linkWaiting = false;
    view.linkError = CLOUD_OK;
    SDL_UnlockMutex(mx);
    post(J_LINK_START, NULL);
    break;
  case A_CANCEL_CODE:
    cloud_host_back();
    pageOpen = true;
    break;
  case A_START:
    cloud_lock();
    cloud_set_confirmed(true);
    cloud_unlock();
    SDL_LockMutex(mx);
    view.confirmed = true;
    SDL_UnlockMutex(mx);
    post(J_SYNC_ALL, NULL);
    break;
  case A_NOT_NOW:
    pageOpen = false;
    break;
  case A_TOGGLE: {
    SDL_LockMutex(mx);
    bool on = !view.syncOn;
    view.syncOn = on;
    SDL_UnlockMutex(mx);
    cloud_lock();
    cloud_set_sync_on(on);
    cloud_unlock();
    if (on)
      post(J_SYNC_ALL, NULL);
    break;
  }
  case A_SYNC_NOW:
    post(J_SYNC_ALL, NULL);
    break;
  case A_SIGN_OUT:
    post(J_SIGN_OUT, NULL);
    break;
  default:
    break;
  }
  build();
}

void cloud_host_tick(void) {
  if (!available)
    return;
  SDL_LockMutex(mx);
  bool waiting = view.linking && view.linkWaiting;
  SDL_UnlockMutex(mx);
  unsigned now = SDL_GetTicks();
  if (waiting && now - lastPoll > 2000) {
    lastPoll = now;
    post(J_LINK_POLL, NULL);
  }
  if (pageOpen)
    build();
}

/* ---- around a game ---- */

static struct cloud_game playing;
static bool playingSynced;
static unsigned lastBeat, lastCopy;
static long long savedAt;

static long long modified(const char *path) {
  struct stat st;
  return stat(path, &st) ? 0 : (long long)st.st_mtime;
}

// Waits for the worker's answer to the game about to start (true), or the player's SKIP / the time running out (false).
static bool wait_before(const struct cloud_host_ui *ui, unsigned limitMs) {
  unsigned start = SDL_GetTicks();
  for (;;) {
    SDL_LockMutex(mx);
    bool done = view.beforeDone;
    SDL_UnlockMutex(mx);
    if (done)
      return true;
    if (ui->step("Checking your cloud save..."))
      return false;
    if (limitMs && SDL_GetTicks() - start > limitMs)
      return false;
    SDL_Delay(16);
  }
}

static void summary_line(const char *who, const struct cloud_summary *s, bool further, char *out, size_t n) {
  char play[24] = "";
  if (s->playMinutes >= 0)
    snprintf(play, sizeof play, " %d:%02d", s->playMinutes / 60, s->playMinutes % 60);
  snprintf(out, n, "%s: %s%s%s", who, s->trainer[0] ? s->trainer : "?", play, further ? "  FURTHER" : "");
}

static int ask(const struct cloud_host_ui *ui, const char *title) {
  snprintf(pageTitle, sizeof pageTitle, "%s", title);
  pd_menu_init(&page, pageTitle, rowPtr, rowCount);
  page.overlay = true;
  for (int i = 0; i < rowCount; i++)
    if (rowAct[i] != A_NONE) {
      page.selected = i;
      break;
    }
  for (;;) {
    int r = ui->ask(&page);
    if (r < 0)
      return -1;
    if (r < rowCount && rowAct[r] != A_NONE)
      return rowAct[r];
  }
}

bool cloud_host_before(const char *rom, const char *playable, const char *save, const struct cloud_host_ui *ui) {
  playingSynced = false;
  if (!available)
    return true;
  SDL_LockMutex(mx);
  bool on = view.signedIn && view.confirmed && view.syncOn;
  SDL_UnlockMutex(mx);
  if (!on)
    return true;
  // The key is the ROM's (rom_read reads the one inside a .zip); the file picked is what the keys file knows it by.
  struct cloud_game g;
  (void)playable;
  if (!game_of(rom, save, &g))
    return true;
  playing = g;
  SDL_LockMutex(mx);
  view.beforeDone = false;
  SDL_UnlockMutex(mx);
  post(J_BEFORE, &g);
  if (!wait_before(ui, LAUNCH_CHECK_MS))
    return true; // SKIP, or no answer in time: the local save, synced after
  for (int round = 0; round < 3; round++) {
    SDL_LockMutex(mx);
    struct cloud_result r = view.before;
    SDL_UnlockMutex(mx);
    char a[96], b[96], line[96];
    rowCount = 0;
    int choice;
    if (r.out == CLOUD_CONFLICTED) {
      int further = cloud_further(&r.local.sum, &r.head.sum);
      summary_line("THIS DEVICE", &r.local.sum, further == 1, a, sizeof a);
      snprintf(line, sizeof line, "CLOUD (%s)", r.head.deviceName[0] ? r.head.deviceName : "ANOTHER DEVICE");
      summary_line(line, &r.head.sum, further == 2, b, sizeof b);
      row(A_NONE, "%s", a);
      row(A_NONE, "%s", b);
      row(A_LOCAL, "USE THIS DEVICE'S", NULL);
      row(A_CLOUD, "USE THE CLOUD'S", NULL);
      row(A_LATER, "DECIDE LATER", NULL);
      choice = ask(ui, "WHICH SAVE?");
    } else if (r.out == CLOUD_ROLLBACK) {
      snprintf(line, sizeof line, "OLDER THAN THE CLOUD'S FROM %s", r.head.deviceName[0] ? r.head.deviceName : "ANOTHER DEVICE");
      row(A_NONE, "%s", line);
      row(A_SEND, "SEND IT ANYWAY", NULL);
      row(A_CLOUD, "USE THE CLOUD'S", NULL);
      row(A_LATER, "DECIDE LATER", NULL);
      choice = ask(ui, "AN OLDER SAVE?");
    } else if (r.out == CLOUD_WAITING && r.head.deviceName[0]) {
      snprintf(line, sizeof line, "THIS GAME IS OPEN ON %s", r.head.deviceName);
      row(A_NONE, "%s", line);
      row(A_HERE, "PLAY HERE", NULL);
      row(A_CANCEL, "CANCEL", NULL);
      choice = ask(ui, "PLAYING ELSEWHERE");
    } else {
      playingSynced = r.out != CLOUD_FAILED;
      break;
    }
    if (choice == A_CANCEL)
      return false;
    if (choice == A_HERE) {
      playingSynced = true;
      break;
    }
    if (choice < 0 || choice == A_LATER) {
      if (r.out == CLOUD_CONFLICTED) {
        cloud_lock();
        cloud_decide_later(g.key);
        cloud_unlock();
      }
      break; // plays this device's save; asked again next time
    }
    SDL_LockMutex(mx);
    view.beforeDone = false;
    SDL_UnlockMutex(mx);
    post(choice == A_CLOUD ? J_CLOUD : J_LOCAL, &g);
    wait_before(ui, 0); // the player picked: wait for it to be done
  }
  pageOpen = false;
  if (playingSynced) {
    lastBeat = SDL_GetTicks();
    post(J_HOLD, &g);
  }
  lastCopy = SDL_GetTicks();
  savedAt = modified(save);
  return true;
}

void cloud_host_playing(void) {
  if (!available || !playing.key[0])
    return;
  unsigned now = SDL_GetTicks();
  if (playingSynced && now - lastBeat > LEASE_BEAT_MS) {
    lastBeat = now;
    post(J_HOLD, &playing);
  }
  if (now - lastCopy > PLAYING_UPLOAD_MS) {
    lastCopy = now;
    long long m = modified(playing.save);
    if (m != savedAt) { // the host writes the save whole (a temporary file, then renamed): what's there is complete
      savedAt = m;
      post(J_UPLOAD, &playing);
    }
  }
}

void cloud_host_achievements(struct cloud_ach_set *set) {
  if (!available || !playing.key[0] || !set || set->count <= 0) {
    ach_free(set);
    return;
  }
  SDL_LockMutex(mx);
  if (jobCount < MAX_JOBS) {
    struct job *j = &jobs[(jobHead + jobCount++) % MAX_JOBS];
    j->kind = J_ACH;
    j->g = playing;
    j->ach = set;
    set = NULL;
    SDL_CondSignal(wake);
  }
  SDL_UnlockMutex(mx);
  ach_free(set);
}

void cloud_host_after(void) {
  if (!available || !playing.key[0])
    return;
  post(J_UPLOAD, &playing);
  if (playingSynced)
    post(J_DROP, &playing);
  memset(&playing, 0, sizeof playing);
  playingSynced = false;
}
