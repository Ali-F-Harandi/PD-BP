// See cloud.h. The REST calls are FirebaseCloudApi's and CloudAuth's, field for field: the server's rules check exactly
// those fields, so a head written here is one the app and the website read as their own.
#include "cloud.h"

// Names, titles and device names are cut to the fields' sizes on purpose (the server takes 40 / 80 characters anyway);
// paths and URLs are made of a uid, a 40-hex key and fixed words, far under their buffers.
#if defined(__GNUC__) && !defined(__clang__)
#pragma GCC diagnostic ignored "-Wformat-truncation"
#endif

#include <ctype.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <time.h>

#include "../3ds/core/pd_sha1.h"
#include "cloud_http.h"
#include "pc_json.h"
#include "pd_fs.h"

#ifdef _WIN32
#include <windows.h>
#include <wincrypt.h>
static CRITICAL_SECTION lockCs;
static bool lockMade;
#else
#include <pthread.h>
#include <unistd.h>
static pthread_mutex_t lockMx = PTHREAD_MUTEX_INITIALIZER;
#endif

#ifndef POCKET_CLOUD_API_KEY
#define POCKET_CLOUD_API_KEY ""
#endif
#ifndef POCKET_CLOUD_PROJECT
#define POCKET_CLOUD_PROJECT ""
#endif
#ifndef POCKET_CLOUD_BUCKET
#define POCKET_CLOUD_BUCKET ""
#endif

#define CONFLICT_DAYS 30
#define LEASE_STALE_MS 360000LL
#define MAX_SAVE_NDS 2097152
#define MAX_SAVE_OTHER 262144

static char dataDir[4096], cloudDir[4200], tmpDir[4300], sessionFile[4300];
static struct cloud_device device;
static cloud_backup_fn backupFn;
static char apiKey[128], project[64], bucket[128];
static char eIdentity[256], eToken[256], eFirestore[256], eStorage[256], eFunctions[256];

// The session (CloudSession): whose account, which device of it, the Firebase tokens.
static struct {
  bool has;
  char uid[129], did[64], email[128];
  char *idToken, *refreshToken;
  long long expiresAt; // ms, this device's clock
} sess;

// The code waiting for an approval (LinkTicket).
static struct {
  bool has;
  char code[16], secret[96];
  long long expiresAt;
} ticket;

// SyncState: per game, the baseline this device last matched, and a waiting conflict.
struct gstate {
  char key[41];
  struct cloud_base base;
  long long at;
  bool conflict;
};
static struct gstate *games;
static int gameCount, gameCap;
static bool confirmedFlag, syncOff;
static long long lastSync;
static char stateFile[4400];
static long long skew; // server time minus ours, from the last commit's answer (unused for ordering)

void cloud_lock(void) {
#ifdef _WIN32
  if (!lockMade) {
    InitializeCriticalSection(&lockCs);
    lockMade = true;
  }
  EnterCriticalSection(&lockCs);
#else
  pthread_mutex_lock(&lockMx);
#endif
}

void cloud_unlock(void) {
#ifdef _WIN32
  LeaveCriticalSection(&lockCs);
#else
  pthread_mutex_unlock(&lockMx);
#endif
}

static long long now_ms(void) {
#ifdef _WIN32
  FILETIME ft;
  GetSystemTimeAsFileTime(&ft);
  unsigned long long t = ((unsigned long long)ft.dwHighDateTime << 32) | ft.dwLowDateTime;
  return (long long)(t / 10000ULL - 11644473600000ULL);
#else
  struct timespec ts;
  clock_gettime(CLOCK_REALTIME, &ts);
  return (long long)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
#endif
}

const char *cloud_reason_text(enum cloud_reason r) {
  switch (r) {
  case CLOUD_OK: return "OK";
  case CLOUD_OFFLINE: return "NO CONNECTION";
  case CLOUD_SIGNED_OUT: return "SIGNED OUT";
  case CLOUD_NOT_INVITED: return "INVITE ONLY";
  case CLOUD_PAUSED: return "CLOUD PAUSED";
  case CLOUD_REVOKED: return "DEVICE REMOVED";
  case CLOUD_LIMIT: return "LIMIT REACHED";
  case CLOUD_FULL: return "CLOUD FULL";
  case CLOUD_PLAN_ENDED: return "PLAN ENDED";
  default: return "REFUSED";
  }
}

/* ---- a little JSON writing (pc_json reads) ---- */

struct jb {
  char *s;
  size_t len, cap;
  bool bad;
};

static void jb_raw(struct jb *b, const char *t, size_t n) {
  if (b->bad)
    return;
  if (b->len + n + 1 > b->cap) {
    size_t c = (b->cap + n + 1) * 2;
    char *g = realloc(b->s, c);
    if (!g) {
      b->bad = true;
      return;
    }
    b->s = g;
    b->cap = c;
  }
  memcpy(b->s + b->len, t, n);
  b->len += n;
  b->s[b->len] = 0;
}
static void jb_put(struct jb *b, const char *t) { jb_raw(b, t, strlen(t)); }
static void jb_fmt(struct jb *b, const char *fmt, long long v) {
  char t[64];
  snprintf(t, sizeof t, fmt, v);
  jb_put(b, t);
}
static void jb_str(struct jb *b, const char *v) {
  jb_put(b, "\"");
  for (const unsigned char *p = (const unsigned char *)v; *p; p++) {
    if (*p == '"' || *p == '\\') {
      char e[2] = {'\\', (char)*p};
      jb_raw(b, e, 2);
    } else if (*p < 0x20) {
      char e[8];
      snprintf(e, sizeof e, "\\u%04x", *p);
      jb_put(b, e);
    } else
      jb_raw(b, (const char *)p, 1);
  }
  jb_put(b, "\"");
}
static void jb_free(struct jb *b) {
  if (b->s)
    memset(b->s, 0, b->len); // it may have held a token
  free(b->s);
  memset(b, 0, sizeof *b);
}

/* ---- the session file: DATA/cloud/session, the user's alone (Windows: DPAPI) ---- */

static bool file_write_private(const char *path, const void *data, size_t n) {
  char tmp[4400];
  snprintf(tmp, sizeof tmp, "%s.tmp", path);
  FILE *f = fopen(tmp, "wb");
  if (!f)
    return false;
#ifndef _WIN32
  fchmod(fileno(f), 0600);
#endif
  bool ok = fwrite(data, 1, n, f) == n;
  ok = fflush(f) == 0 && ok;
  fclose(f);
  if (!ok || pd_rename(tmp, path)) {
    remove(tmp);
    return false;
  }
  return true;
}

static unsigned char *file_read_all(const char *path, size_t *n, size_t max) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return NULL;
  size_t cap = 4096, len = 0;
  unsigned char *b = malloc(cap + 1);
  while (b) {
    size_t k = fread(b + len, 1, cap - len, f);
    len += k;
    if (k == 0)
      break;
    if (len == cap) {
      if (cap >= max) {
        free(b);
        b = NULL;
        break;
      }
      unsigned char *g = realloc(b, cap * 2 + 1);
      if (!g) {
        free(b);
        b = NULL;
        break;
      }
      b = g;
      cap *= 2;
    }
  }
  fclose(f);
  if (b) {
    b[len] = 0;
    *n = len;
  }
  return b;
}

static void session_clear(void) {
  if (sess.idToken)
    memset(sess.idToken, 0, strlen(sess.idToken));
  if (sess.refreshToken)
    memset(sess.refreshToken, 0, strlen(sess.refreshToken));
  free(sess.idToken);
  free(sess.refreshToken);
  memset(&sess, 0, sizeof sess);
}

static void session_save(void) {
  if (!sess.has) {
    remove(sessionFile);
    return;
  }
  struct jb b = {0};
  jb_put(&b, "{\"uid\":");
  jb_str(&b, sess.uid);
  jb_put(&b, ",\"did\":");
  jb_str(&b, sess.did);
  jb_put(&b, ",\"email\":");
  jb_str(&b, sess.email);
  jb_put(&b, ",\"idToken\":");
  jb_str(&b, sess.idToken);
  jb_put(&b, ",\"refreshToken\":");
  jb_str(&b, sess.refreshToken);
  jb_fmt(&b, ",\"expiresAt\":%lld}", sess.expiresAt);
  if (b.bad) {
    jb_free(&b);
    return;
  }
#ifdef _WIN32
  DATA_BLOB in = {(DWORD)b.len, (BYTE *)b.s}, out = {0};
  if (CryptProtectData(&in, L"PokeDaisy cloud", NULL, NULL, NULL, CRYPTPROTECT_UI_FORBIDDEN, &out)) {
    file_write_private(sessionFile, out.pbData, out.cbData);
    LocalFree(out.pbData);
  }
#else
  file_write_private(sessionFile, b.s, b.len);
#endif
  jb_free(&b);
}

static void session_load(void) {
  session_clear();
  size_t n = 0;
  unsigned char *raw = file_read_all(sessionFile, &n, 1 << 16);
  if (!raw)
    return;
  char *text = (char *)raw;
#ifdef _WIN32
  DATA_BLOB in = {(DWORD)n, raw}, out = {0};
  text = NULL;
  if (CryptUnprotectData(&in, NULL, NULL, NULL, NULL, CRYPTPROTECT_UI_FORBIDDEN, &out)) {
    text = malloc(out.cbData + 1);
    if (text) {
      memcpy(text, out.pbData, out.cbData);
      text[out.cbData] = 0;
      n = out.cbData;
    }
    SecureZeroMemory(out.pbData, out.cbData);
    LocalFree(out.pbData);
  }
  free(raw);
  if (!text)
    return;
#endif
  struct pc_json *j = pc_json_parse(text, n);
  memset(text, 0, n);
  free(text);
  const char *uid = pc_json_str(pc_json_get(j, "uid"), ""), *did = pc_json_str(pc_json_get(j, "did"), "");
  const char *id = pc_json_str(pc_json_get(j, "idToken"), ""), *rt = pc_json_str(pc_json_get(j, "refreshToken"), "");
  if (*uid && *did && *rt) {
    sess.has = true;
    snprintf(sess.uid, sizeof sess.uid, "%s", uid);
    snprintf(sess.did, sizeof sess.did, "%s", did);
    snprintf(sess.email, sizeof sess.email, "%s", pc_json_str(pc_json_get(j, "email"), ""));
    sess.idToken = strdup(id);
    sess.refreshToken = strdup(rt);
    sess.expiresAt = (long long)pc_json_num(pc_json_get(j, "expiresAt"), 0);
    if (!sess.idToken || !sess.refreshToken)
      session_clear();
  }
  pc_json_free(j);
}

/* ---- the account's state: DATA/cloud/<uid>/state.json ---- */

static struct gstate *game_state(const char *key, bool make) {
  for (int i = 0; i < gameCount; i++)
    if (!strcmp(games[i].key, key))
      return &games[i];
  if (!make)
    return NULL;
  if (gameCount == gameCap) {
    int c = gameCap ? gameCap * 2 : 64;
    struct gstate *g = realloc(games, (size_t)c * sizeof *g);
    if (!g)
      return NULL;
    games = g;
    gameCap = c;
  }
  struct gstate *g = &games[gameCount++];
  memset(g, 0, sizeof *g);
  snprintf(g->key, sizeof g->key, "%s", key);
  return g;
}

static void state_save(void) {
  if (!sess.has)
    return;
  struct jb b = {0};
  jb_put(&b, confirmedFlag ? "{\"confirmed\":true" : "{\"confirmed\":false");
  jb_put(&b, syncOff ? ",\"syncOff\":true" : ",\"syncOff\":false");
  jb_fmt(&b, ",\"lastSync\":%lld,\"games\":{", lastSync);
  for (int i = 0; i < gameCount; i++) {
    struct gstate *g = &games[i];
    if (i)
      jb_put(&b, ",");
    jb_str(&b, g->key);
    jb_put(&b, ":{");
    if (g->base.has) {
      jb_fmt(&b, "\"rev\":%lld,\"sha1\":", g->base.rev);
      jb_str(&b, g->base.sha1);
      jb_put(&b, ",");
    }
    jb_fmt(&b, "\"at\":%lld", g->at);
    if (g->conflict)
      jb_put(&b, ",\"conflict\":true");
    jb_put(&b, "}");
  }
  jb_put(&b, "}}");
  if (!b.bad) {
    char dir[4300];
    snprintf(dir, sizeof dir, "%s/%s", cloudDir, sess.uid);
    pd_mkdir(dir);
    file_write_private(stateFile, b.s, b.len);
  }
  jb_free(&b);
}

static void state_load(void) {
  free(games);
  games = NULL;
  gameCount = gameCap = 0;
  confirmedFlag = syncOff = false;
  lastSync = 0;
  if (!sess.has)
    return;
  // A uid is Firebase's: letters, digits. Anything else never becomes a folder name.
  for (const char *p = sess.uid; *p; p++)
    if (!isalnum((unsigned char)*p) && *p != '-' && *p != '_') {
      session_clear();
      return;
    }
  snprintf(stateFile, sizeof stateFile, "%s/%s/state.json", cloudDir, sess.uid);
  size_t n = 0;
  unsigned char *raw = file_read_all(stateFile, &n, 16u << 20);
  if (!raw)
    return;
  struct pc_json *j = pc_json_parse((const char *)raw, n);
  free(raw);
  confirmedFlag = pc_json_bool(pc_json_get(j, "confirmed"));
  syncOff = pc_json_bool(pc_json_get(j, "syncOff"));
  lastSync = (long long)pc_json_num(pc_json_get(j, "lastSync"), 0);
  const struct pc_json *g = pc_json_get(j, "games");
  for (int i = 0; g && g->type == PC_JSON_OBJECT && i < g->count; i++) {
    if (strlen(g->keys[i]) != 40)
      continue;
    struct gstate *s = game_state(g->keys[i], true);
    if (!s)
      break;
    const struct pc_json *o = &g->items[i];
    const char *sha = pc_json_str(pc_json_get(o, "sha1"), "");
    if (pc_json_get(o, "rev") && strlen(sha) == 40) {
      s->base.has = true;
      s->base.rev = (int)pc_json_num(pc_json_get(o, "rev"), 0);
      snprintf(s->base.sha1, sizeof s->base.sha1, "%s", sha);
    }
    s->at = (long long)pc_json_num(pc_json_get(o, "at"), 0);
    s->conflict = pc_json_bool(pc_json_get(o, "conflict"));
  }
  pc_json_free(j);
}

/* ---- setup ---- */

static void env_or(char *out, size_t n, const char *name, const char *fallback) {
  const char *v = getenv(name);
  snprintf(out, n, "%s", v && *v ? v : fallback);
}

void cloud_init(const char *dir, const struct cloud_device *dev, cloud_backup_fn backup) {
  cloud_lock();
  snprintf(dataDir, sizeof dataDir, "%s", dir);
  snprintf(cloudDir, sizeof cloudDir, "%s/cloud", dataDir);
  snprintf(tmpDir, sizeof tmpDir, "%s/tmp", cloudDir);
  snprintf(sessionFile, sizeof sessionFile, "%s/session", cloudDir);
  pd_mkdir(cloudDir);
  pd_mkdir(tmpDir);
#ifndef _WIN32
  chmod(cloudDir, 0700);
  chmod(tmpDir, 0700);
#endif
  device = *dev;
  backupFn = backup;
  env_or(apiKey, sizeof apiKey, "POCKET_CLOUD_API_KEY", POCKET_CLOUD_API_KEY);
  env_or(project, sizeof project, "POCKET_CLOUD_PROJECT", POCKET_CLOUD_PROJECT);
  env_or(bucket, sizeof bucket, "POCKET_CLOUD_BUCKET", POCKET_CLOUD_BUCKET);
  env_or(eIdentity, sizeof eIdentity, "POCKET_CLOUD_IDENTITY", "https://identitytoolkit.googleapis.com/v1");
  env_or(eToken, sizeof eToken, "POCKET_CLOUD_TOKEN", "https://securetoken.googleapis.com/v1");
  env_or(eFirestore, sizeof eFirestore, "POCKET_CLOUD_FIRESTORE", "https://firestore.googleapis.com/v1");
  env_or(eStorage, sizeof eStorage, "POCKET_CLOUD_STORAGE", "https://firebasestorage.googleapis.com/v0");
  char fn[256];
  snprintf(fn, sizeof fn, "https://us-central1-%s.cloudfunctions.net", project);
  env_or(eFunctions, sizeof eFunctions, "POCKET_CLOUD_FUNCTIONS", fn);
  session_load();
  state_load();
  cloud_unlock();
}

bool cloud_configured(void) { return apiKey[0] && project[0] && bucket[0]; }
bool cloud_signed_in(void) { return sess.has; }
const char *cloud_email(void) { return sess.email; }
bool cloud_confirmed(void) { return confirmedFlag; }
bool cloud_sync_on(void) { return !syncOff; }
long long cloud_last_sync(void) { return lastSync; }

void cloud_set_confirmed(bool yes) {
  confirmedFlag = yes;
  state_save();
}

void cloud_set_sync_on(bool on) {
  syncOff = !on;
  state_save();
}

void cloud_sign_out(void) {
  session_clear();
  session_save();
  state_load();
}

/* ---- HTTP plumbing ---- */

static void url_enc(const char *in, char *out, size_t n) {
  size_t o = 0;
  for (const unsigned char *p = (const unsigned char *)in; *p && o + 4 < n; p++) {
    if (isalnum(*p) || *p == '-' || *p == '_' || *p == '.' || *p == '~')
      out[o++] = (char)*p;
    else
      o += (size_t)snprintf(out + o, n - o, "%%%02X", *p);
  }
  out[o] = 0;
}

static bool send_req(const char *method, const char *url, const char *const *headers, int count, const void *body, size_t n,
                     struct cloud_resp *r) {
  return cloud_http(method, url, headers, count, body, n, tmpDir, r);
}

static struct pc_json *resp_json(const struct cloud_resp *r) {
  return r->body ? pc_json_parse((const char *)r->body, r->len) : NULL;
}

// Identity Toolkit's / securetoken's error, as a reason (the app's identityError).
static enum cloud_reason identity_error(const struct cloud_resp *r) {
  struct pc_json *j = resp_json(r);
  const char *msg = pc_json_str(pc_json_get(pc_json_get(j, "error"), "message"), "");
  enum cloud_reason why = strstr(msg, "invite only") || strstr(msg, "BLOCKING_FUNCTION") || strstr(msg, "USER_DISABLED")
                              ? CLOUD_NOT_INVITED
                          : r->code >= 500 ? CLOUD_OFFLINE
                                           : CLOUD_SIGNED_OUT;
  pc_json_free(j);
  return why;
}

static enum cloud_reason callable_error(const char *status, const char *message, int code) {
  if (status && !strcmp(status, "PERMISSION_DENIED") && message && !strcmp(message, "invite only"))
    return CLOUD_NOT_INVITED;
  if (status && !strcmp(status, "UNAVAILABLE") && message && !strcmp(message, "cloud paused"))
    return CLOUD_PAUSED;
  if (status && !strcmp(status, "UNAUTHENTICATED"))
    return CLOUD_SIGNED_OUT;
  if (status && !strcmp(status, "RESOURCE_EXHAUSTED"))
    return CLOUD_LIMIT;
  if (code >= 500 || (status && (!strcmp(status, "UNAVAILABLE") || !strcmp(status, "INTERNAL"))))
    return CLOUD_OFFLINE;
  return CLOUD_REFUSED;
}

// A payload claim of a JWT (read, not verified: the server verifies every token it gets).
static bool jwt_claim(const char *jwt, const char *name, char *out, size_t n) {
  const char *a = strchr(jwt, '.');
  const char *b = a ? strchr(a + 1, '.') : NULL;
  if (!a || !b)
    return false;
  size_t len = (size_t)(b - a - 1);
  unsigned char *dec = malloc(len + 4);
  if (!dec)
    return false;
  size_t o = 0;
  unsigned acc = 0;
  int bitsHeld = 0;
  for (const char *p = a + 1; p < b; p++) {
    int v = *p >= 'A' && *p <= 'Z' ? *p - 'A' : *p >= 'a' && *p <= 'z' ? *p - 'a' + 26 : *p >= '0' && *p <= '9' ? *p - '0' + 52
            : *p == '-' || *p == '+' ? 62 : *p == '_' || *p == '/' ? 63 : -1;
    if (v < 0)
      continue;
    acc = acc << 6 | (unsigned)v;
    bitsHeld += 6;
    if (bitsHeld >= 8) {
      bitsHeld -= 8;
      dec[o++] = (unsigned char)(acc >> bitsHeld);
    }
  }
  struct pc_json *j = pc_json_parse((const char *)dec, o);
  free(dec);
  const struct pc_json *v = pc_json_get(j, name);
  bool ok = v && (v->type == PC_JSON_STRING || v->type == PC_JSON_NUMBER);
  if (ok && v->type == PC_JSON_STRING)
    snprintf(out, n, "%s", v->string);
  else if (ok)
    snprintf(out, n, "%.0f", v->number);
  pc_json_free(j);
  return ok;
}

// A callable function: {"data": ...} in, {"result": ...} out (*result, to free) or a reason.
static enum cloud_reason call_fn(const char *name, const char *dataJson, const char *bearer, struct pc_json **result) {
  if (result)
    *result = NULL;
  char url[512];
  snprintf(url, sizeof url, "%s/%s", eFunctions, name);
  struct jb body = {0};
  jb_put(&body, "{\"data\":");
  jb_put(&body, dataJson);
  jb_put(&body, "}");
  struct jb auth = {0};
  const char *headers[2] = {"Content-Type: application/json", NULL};
  int count = 1;
  if (bearer) {
    jb_put(&auth, "Authorization: Bearer ");
    jb_put(&auth, bearer);
    headers[count++] = auth.s;
  }
  struct cloud_resp r;
  bool got = !body.bad && !auth.bad && send_req("POST", url, headers, count, body.s, body.len, &r);
  jb_free(&body);
  jb_free(&auth);
  if (!got)
    return CLOUD_OFFLINE;
  struct pc_json *j = resp_json(&r);
  enum cloud_reason why = CLOUD_OK;
  const struct pc_json *res = pc_json_get(j, "result");
  if (r.code >= 200 && r.code < 300 && res) {
    if (result) {
      // Keep the whole answer; the caller reads "result" out of it.
      *result = j;
      j = NULL;
    }
  } else {
    const struct pc_json *e = pc_json_get(j, "error");
    why = callable_error(pc_json_str(pc_json_get(e, "status"), NULL), pc_json_str(pc_json_get(e, "message"), NULL), r.code);
  }
  pc_json_free(j);
  cloud_resp_free(&r);
  return why;
}

static void device_json(struct jb *b) {
  jb_put(b, "{\"name\":");
  jb_str(b, device.name ? device.name : "");
  jb_put(b, ",\"model\":");
  jb_str(b, device.model ? device.model : "");
  jb_put(b, ",\"platform\":");
  jb_str(b, device.platform ? device.platform : "linux");
  jb_put(b, ",\"appVersion\":");
  jb_str(b, device.version ? device.version : "");
  jb_put(b, "}");
}

// Every sign-in ends as this device's own: a custom token our functions minted, carrying its `did`.
static enum cloud_reason from_custom_token(const char *custom, const char *did) {
  char url[512];
  snprintf(url, sizeof url, "%s/accounts:signInWithCustomToken?key=%s", eIdentity, apiKey);
  struct jb body = {0};
  jb_put(&body, "{\"token\":");
  jb_str(&body, custom);
  jb_put(&body, ",\"returnSecureToken\":true}");
  const char *headers[] = {"Content-Type: application/json"};
  struct cloud_resp r;
  bool got = !body.bad && send_req("POST", url, headers, 1, body.s, body.len, &r);
  jb_free(&body);
  if (!got)
    return CLOUD_OFFLINE;
  enum cloud_reason why = CLOUD_OK;
  if (r.code < 200 || r.code > 299) {
    why = identity_error(&r);
  } else {
    struct pc_json *j = resp_json(&r);
    const char *id = pc_json_str(pc_json_get(j, "idToken"), ""), *rt = pc_json_str(pc_json_get(j, "refreshToken"), "");
    char uid[129] = "", email[128] = "";
    if (!jwt_claim(id, "user_id", uid, sizeof uid))
      jwt_claim(id, "sub", uid, sizeof uid);
    jwt_claim(id, "email", email, sizeof email);
    if (!*uid || !*rt) {
      why = CLOUD_REFUSED;
    } else {
      session_clear();
      sess.has = true;
      snprintf(sess.uid, sizeof sess.uid, "%s", uid);
      snprintf(sess.did, sizeof sess.did, "%s", did);
      snprintf(sess.email, sizeof sess.email, "%s", email);
      sess.idToken = strdup(id);
      sess.refreshToken = strdup(rt);
      sess.expiresAt = now_ms() + (long long)atof(pc_json_str(pc_json_get(j, "expiresIn"), "3600")) * 1000;
      if (!sess.idToken || !sess.refreshToken) {
        session_clear();
        why = CLOUD_REFUSED;
      } else {
        session_save();
        state_load();
      }
    }
    pc_json_free(j);
  }
  cloud_resp_free(&r);
  return why;
}

// A valid ID token, renewed when it has under 5 minutes left (NULL + *why when it can't be).
static const char *id_token(enum cloud_reason *why) {
  *why = CLOUD_OK;
  if (!sess.has) {
    *why = CLOUD_SIGNED_OUT;
    return NULL;
  }
  if (sess.expiresAt - now_ms() > 5 * 60000)
    return sess.idToken;
  char url[512];
  snprintf(url, sizeof url, "%s/token?key=%s", eToken, apiKey);
  char enc[4096];
  url_enc(sess.refreshToken, enc, sizeof enc);
  struct jb body = {0};
  jb_put(&body, "grant_type=refresh_token&refresh_token=");
  jb_put(&body, enc);
  memset(enc, 0, sizeof enc);
  const char *headers[] = {"Content-Type: application/x-www-form-urlencoded"};
  struct cloud_resp r;
  bool got = !body.bad && send_req("POST", url, headers, 1, body.s, body.len, &r);
  jb_free(&body);
  if (!got) {
    *why = CLOUD_OFFLINE;
    return NULL;
  }
  if (r.code < 200 || r.code > 299) {
    *why = identity_error(&r);
    // A refresh token revoked (the account removed, a device signed out everywhere) or gone: signed out.
    if (r.code >= 400 && r.code <= 403) {
      session_clear();
      session_save();
      state_load();
      *why = *why == CLOUD_NOT_INVITED ? CLOUD_NOT_INVITED : CLOUD_SIGNED_OUT;
    }
    cloud_resp_free(&r);
    return NULL;
  }
  struct pc_json *j = resp_json(&r);
  const char *id = pc_json_str(pc_json_get(j, "id_token"), NULL), *rt = pc_json_str(pc_json_get(j, "refresh_token"), NULL);
  if (!id) {
    *why = CLOUD_REFUSED;
  } else {
    char *nid = strdup(id), *nrt = rt ? strdup(rt) : NULL;
    if (nid) {
      memset(sess.idToken, 0, strlen(sess.idToken));
      free(sess.idToken);
      sess.idToken = nid;
      if (nrt) {
        memset(sess.refreshToken, 0, strlen(sess.refreshToken));
        free(sess.refreshToken);
        sess.refreshToken = nrt;
      }
      sess.expiresAt = now_ms() + (long long)atof(pc_json_str(pc_json_get(j, "expires_in"), "3600")) * 1000;
      session_save();
    } else {
      free(nrt);
      *why = CLOUD_REFUSED;
    }
  }
  pc_json_free(j);
  cloud_resp_free(&r);
  return *why == CLOUD_OK ? sess.idToken : NULL;
}

/* ---- sign-in by code ---- */

enum cloud_reason cloud_link_start(char code[16], char url[160]) {
  memset(&ticket, 0, sizeof ticket);
  if (!cloud_configured())
    return CLOUD_REFUSED;
  struct jb data = {0};
  jb_put(&data, "{\"device\":");
  device_json(&data);
  jb_put(&data, "}");
  struct pc_json *j = NULL;
  enum cloud_reason why = data.bad ? CLOUD_REFUSED : call_fn("startLink", data.s, NULL, &j);
  jb_free(&data);
  if (why)
    return why;
  const struct pc_json *res = pc_json_get(j, "result");
  const char *c = pc_json_str(pc_json_get(res, "code"), ""), *s = pc_json_str(pc_json_get(res, "secret"), "");
  if (!*c || !*s || strlen(c) >= sizeof ticket.code || strlen(s) >= sizeof ticket.secret) {
    pc_json_free(j);
    return CLOUD_REFUSED;
  }
  ticket.has = true;
  snprintf(ticket.code, sizeof ticket.code, "%s", c);
  snprintf(ticket.secret, sizeof ticket.secret, "%s", s);
  ticket.expiresAt = now_ms() + (long long)pc_json_num(pc_json_get(res, "expiresIn"), 600) * 1000;
  snprintf(code, 16, "%s", c);
  snprintf(url, 160, "%s", pc_json_str(pc_json_get(res, "url"), "https://pokedaisy.com/link"));
  pc_json_free(j);
  return CLOUD_OK;
}

int cloud_link_poll(enum cloud_reason *why) {
  *why = CLOUD_OK;
  if (!ticket.has)
    return -1;
  struct jb data = {0};
  jb_put(&data, "{\"code\":");
  jb_str(&data, ticket.code);
  jb_put(&data, ",\"secret\":");
  jb_str(&data, ticket.secret);
  jb_put(&data, "}");
  struct pc_json *j = NULL;
  *why = data.bad ? CLOUD_REFUSED : call_fn("pollLink", data.s, NULL, &j);
  jb_free(&data);
  if (*why) {
    if (*why != CLOUD_OFFLINE)
      memset(&ticket, 0, sizeof ticket);
    return *why == CLOUD_OFFLINE ? 0 : -1;
  }
  const struct pc_json *res = pc_json_get(j, "result");
  const char *state = pc_json_str(pc_json_get(res, "state"), "");
  int out;
  if (!strcmp(state, "approved")) {
    *why = from_custom_token(pc_json_str(pc_json_get(res, "customToken"), ""), pc_json_str(pc_json_get(res, "did"), ""));
    out = *why == CLOUD_OK ? 1 : -1;
    memset(&ticket, 0, sizeof ticket);
  } else if (!strcmp(state, "pending")) {
    out = now_ms() > ticket.expiresAt ? -1 : 0;
  } else {
    out = -1;
    memset(&ticket, 0, sizeof ticket);
  }
  pc_json_free(j);
  return out;
}

void cloud_link_cancel(void) { memset(&ticket, 0, sizeof ticket); }

/* ---- Firestore / Storage ---- */

static enum cloud_reason status_json(struct pc_json **out) {
  enum cloud_reason why;
  const char *tok = id_token(&why);
  if (!tok)
    return why;
  return call_fn("cloudStatus", "{}", tok, out);
}

enum cloud_reason cloud_status(char plan[16]) {
  plan[0] = 0;
  struct pc_json *j = NULL;
  enum cloud_reason why = status_json(&j);
  if (why)
    return why;
  const struct pc_json *s = pc_json_get(j, "result");
  snprintf(plan, 16, "%s", pc_json_str(pc_json_get(s, "plan"), ""));
  if (!pc_json_bool(pc_json_get(s, "invited")))
    why = CLOUD_NOT_INVITED;
  else if (!pc_json_bool(pc_json_get(s, "enabled")))
    why = CLOUD_PAUSED;
  else if (pc_json_bool(pc_json_get(s, "revoked")))
    why = CLOUD_REVOKED;
  else if (pc_json_bool(pc_json_get(s, "expired")))
    why = CLOUD_PLAN_ENDED;
  pc_json_free(j);
  return why;
}

// Why the server said no (the app's refusal): a 401 is signed out, 429 a limit, a 400 / 403 / 409 asked about.
static enum cloud_reason refusal(const struct cloud_resp *r) {
  if (r->code == 401)
    return CLOUD_SIGNED_OUT;
  if (r->code == 429)
    return CLOUD_LIMIT;
  if (r->code == 403 || r->code == 400 || r->code == 409) {
    char plan[16];
    enum cloud_reason why = cloud_status(plan);
    if (why == CLOUD_OK)
      return CLOUD_LIMIT; // the account is fine: a size, a count, writing too often (or no room: FULL isn't told apart here)
    return why == CLOUD_OFFLINE ? CLOUD_REFUSED : why;
  }
  return r->code >= 500 ? CLOUD_OFFLINE : CLOUD_REFUSED;
}

// GET / POST / DELETE with the ID token ([storage]: Storage's "Firebase" scheme, else "Bearer").
static enum cloud_reason authed(const char *method, const char *url, const char *contentType, const void *body, size_t n,
                                bool storage, struct cloud_resp *r) {
  memset(r, 0, sizeof *r);
  enum cloud_reason why;
  const char *tok = id_token(&why);
  if (!tok)
    return why;
  struct jb auth = {0};
  jb_put(&auth, storage ? "Authorization: Firebase " : "Authorization: Bearer ");
  jb_put(&auth, tok);
  char type[96] = "";
  const char *headers[2] = {auth.s, NULL};
  int count = 1;
  if (contentType) {
    snprintf(type, sizeof type, "Content-Type: %s", contentType);
    headers[count++] = type;
  }
  bool got = !auth.bad && send_req(method, url, headers, count, body, n, r);
  jb_free(&auth);
  if (!got)
    return CLOUD_OFFLINE;
  if (r->code >= 500) {
    cloud_resp_free(r);
    return CLOUD_OFFLINE;
  }
  return CLOUD_OK;
}

static void docs_base(char *out, size_t n) { snprintf(out, n, "%s/projects/%s/databases/(default)/documents", eFirestore, project); }
static void doc_name(char *out, size_t n, const char *rest) {
  snprintf(out, n, "projects/%s/databases/(default)/documents/users/%s/%s", project, sess.uid, rest);
}

// An RFC 3339 UTC time ("2026-12-02T07:18:04.123456Z") as ms since 1970.
static long long parse_time(const char *t) {
  int y, mo, d, h, mi;
  double s;
  if (!t || sscanf(t, "%d-%d-%dT%d:%d:%lf", &y, &mo, &d, &h, &mi, &s) != 6)
    return 0;
  y -= mo <= 2;
  long long era = (y >= 0 ? y : y - 399) / 400;
  long long yoe = y - era * 400;
  long long doy = (153 * (mo + (mo > 2 ? -3 : 9)) + 2) / 5 + d - 1;
  long long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
  long long days = era * 146097 + doe - 719468;
  return ((days * 24 + h) * 60 + mi) * 60000 + (long long)(s * 1000);
}

static void iso_time(long long ms, char out[40]) {
  time_t t = (time_t)(ms / 1000);
  struct tm tm;
#ifdef _WIN32
  gmtime_s(&tm, &t);
#else
  gmtime_r(&t, &tm);
#endif
  snprintf(out, 40, "%04d-%02d-%02dT%02d:%02d:%02d.%03dZ", tm.tm_year + 1900, tm.tm_mon + 1, tm.tm_mday, tm.tm_hour, tm.tm_min,
           tm.tm_sec, (int)(ms % 1000));
}

// A Firestore typed value's string / integer / timestamp.
static const char *fs_str(const struct pc_json *fields, const char *k) {
  return pc_json_str(pc_json_get(pc_json_get(fields, k), "stringValue"), "");
}
static long long fs_int(const struct pc_json *fields, const char *k, long long fallback) {
  const struct pc_json *v = pc_json_get(fields, k);
  const struct pc_json *i = pc_json_get(v, "integerValue");
  if (i && i->type == PC_JSON_STRING)
    return atoll(i->string);
  const struct pc_json *dbl = pc_json_get(v, "doubleValue");
  return dbl ? (long long)pc_json_num(dbl, (double)fallback) : fallback;
}
static long long fs_time(const struct pc_json *fields, const char *k) {
  return parse_time(pc_json_str(pc_json_get(pc_json_get(fields, k), "timestampValue"), NULL));
}

static void summary_of(const struct pc_json *fields, struct cloud_summary *s) {
  cloud_summary_none(s);
  const struct pc_json *m = pc_json_get(pc_json_get(pc_json_get(fields, "summary"), "mapValue"), "fields");
  if (!m)
    return;
  snprintf(s->trainer, sizeof s->trainer, "%s", fs_str(m, "trainer"));
  s->trainerId = fs_int(m, "trainerId", -1);
  s->saveCounter = fs_int(m, "saveCounter", -1);
  s->playMinutes = (int)fs_int(m, "playMinutes", -1);
  s->badges = (int)fs_int(m, "badges", -1);
  s->dexSeen = (int)fs_int(m, "dexSeen", -1);
  s->dexCaught = (int)fs_int(m, "dexCaught", -1);
}

static void head_of(const struct pc_json *doc, struct cloud_head *h) {
  memset(h, 0, sizeof *h);
  const char *name = pc_json_str(pc_json_get(doc, "name"), "");
  const char *slash = strrchr(name, '/');
  snprintf(h->gameKey, sizeof h->gameKey, "%s", slash ? slash + 1 : name);
  const struct pc_json *f = pc_json_get(doc, "fields");
  h->has = true;
  h->rev = (int)fs_int(f, "rev", 0);
  h->size = (int)fs_int(f, "size", 0);
  snprintf(h->versionId, sizeof h->versionId, "%s", fs_str(f, "versionId"));
  snprintf(h->kind, sizeof h->kind, "%s", fs_str(f, "kind"));
  snprintf(h->sha1, sizeof h->sha1, "%s", fs_str(f, "sha1"));
  snprintf(h->platform, sizeof h->platform, "%s", fs_str(f, "platform"));
  snprintf(h->title, sizeof h->title, "%s", fs_str(f, "title"));
  snprintf(h->deviceId, sizeof h->deviceId, "%s", fs_str(f, "deviceId"));
  snprintf(h->deviceName, sizeof h->deviceName, "%s", fs_str(f, "deviceName"));
  snprintf(h->updateTime, sizeof h->updateTime, "%s", pc_json_str(pc_json_get(doc, "updateTime"), ""));
  h->updatedAt = fs_time(f, "updatedAt");
  summary_of(f, &h->sum);
}

static bool key_ok(const char *key) {
  if (strlen(key) != 40)
    return false;
  for (const char *p = key; *p; p++)
    if (!isxdigit((unsigned char)*p) || isupper((unsigned char)*p))
      return false;
  return true;
}

// The game's head: *h->has false when it has none.
static enum cloud_reason get_head(const char *key, struct cloud_head *h) {
  memset(h, 0, sizeof *h);
  if (!key_ok(key))
    return CLOUD_REFUSED;
  char base[512], url[700];
  docs_base(base, sizeof base);
  snprintf(url, sizeof url, "%s/users/%s/games/%s", base, sess.uid, key);
  struct cloud_resp r;
  enum cloud_reason why = authed("GET", url, NULL, NULL, 0, false, &r);
  if (why)
    return why;
  if (r.code == 404) {
    cloud_resp_free(&r);
    return CLOUD_OK;
  }
  if (r.code < 200 || r.code > 299) {
    why = refusal(&r);
    cloud_resp_free(&r);
    return why;
  }
  struct pc_json *j = resp_json(&r);
  head_of(j, h);
  pc_json_free(j);
  cloud_resp_free(&r);
  return CLOUD_OK;
}

bool cloud_heads(struct cloud_head **out, int *count, enum cloud_reason *why) {
  *out = NULL;
  *count = 0;
  *why = CLOUD_OK;
  char base[512], url[1200], page[512] = "";
  docs_base(base, sizeof base);
  int cap = 0;
  do {
    char enc[600] = "";
    if (*page) {
      url_enc(page, enc, sizeof enc);
      snprintf(url, sizeof url, "%s/users/%s/games?pageSize=300&pageToken=%s", base, sess.uid, enc);
    } else
      snprintf(url, sizeof url, "%s/users/%s/games?pageSize=300", base, sess.uid);
    struct cloud_resp r;
    *why = authed("GET", url, NULL, NULL, 0, false, &r);
    if (*why)
      break;
    if (r.code < 200 || r.code > 299) {
      *why = refusal(&r);
      cloud_resp_free(&r);
      break;
    }
    struct pc_json *j = resp_json(&r);
    cloud_resp_free(&r);
    const struct pc_json *docs = pc_json_get(j, "documents");
    for (int i = 0; i < pc_json_len(docs); i++) {
      if (*count == cap) {
        cap = cap ? cap * 2 : 32;
        struct cloud_head *g = realloc(*out, (size_t)cap * sizeof *g);
        if (!g) {
          *why = CLOUD_REFUSED;
          break;
        }
        *out = g;
      }
      head_of(pc_json_at(docs, i), &(*out)[(*count)++]);
    }
    snprintf(page, sizeof page, "%s", pc_json_str(pc_json_get(j, "nextPageToken"), ""));
    pc_json_free(j);
  } while (*page && !*why);
  if (*why) {
    free(*out);
    *out = NULL;
    *count = 0;
    return false;
  }
  return true;
}

// A version's id: 20 random characters (the rules want 8-40 of [A-Za-z0-9_-]).
static void new_id(char out[21]) {
  static const char C[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
  unsigned char raw[20];
  bool got = false;
#ifdef _WIN32
  HCRYPTPROV p;
  if (CryptAcquireContextW(&p, NULL, NULL, PROV_RSA_FULL, CRYPT_VERIFYCONTEXT)) {
    got = CryptGenRandom(p, sizeof raw, raw) != 0;
    CryptReleaseContext(p, 0);
  }
#else
  FILE *f = fopen("/dev/urandom", "rb");
  if (f) {
    got = fread(raw, 1, sizeof raw, f) == sizeof raw;
    fclose(f);
  }
#endif
  if (!got) {
    unsigned long long x = (unsigned long long)now_ms() ^ (unsigned long long)(uintptr_t)raw;
    for (int i = 0; i < 20; i++) {
      x = x * 6364136223846793005ULL + 1442695040888963407ULL;
      raw[i] = (unsigned char)(x >> 33);
    }
  }
  for (int i = 0; i < 20; i++)
    out[i] = C[raw[i] % 62];
  out[20] = 0;
}

static enum cloud_reason put_blob(const char *path, const unsigned char *bytes, size_t n) {
  char enc[600], url[1000];
  url_enc(path, enc, sizeof enc);
  snprintf(url, sizeof url, "%s/b/%s/o?name=%s", eStorage, bucket, enc);
  struct cloud_resp r;
  enum cloud_reason why = authed("POST", url, "application/octet-stream", bytes, n, true, &r);
  if (why)
    return why;
  if (r.code < 200 || r.code > 299)
    why = refusal(&r);
  cloud_resp_free(&r);
  return why;
}

static enum cloud_reason get_blob(const char *key, const char *versionId, unsigned char **bytes, size_t *n) {
  *bytes = NULL;
  *n = 0;
  char path[200], enc[600], url[1000];
  snprintf(path, sizeof path, "users/%s/saves/%s/%s", sess.uid, key, versionId);
  url_enc(path, enc, sizeof enc);
  snprintf(url, sizeof url, "%s/b/%s/o/%s?alt=media", eStorage, bucket, enc);
  struct cloud_resp r;
  enum cloud_reason why = authed("GET", url, NULL, NULL, 0, true, &r);
  if (why)
    return why;
  if (r.code < 200 || r.code > 299) {
    why = refusal(&r);
    cloud_resp_free(&r);
    return why;
  }
  *bytes = r.body;
  *n = r.len;
  return CLOUD_OK;
}

static enum cloud_reason commit(const char *writesJson, struct cloud_resp *r) {
  char base[512], url[700];
  docs_base(base, sizeof base);
  snprintf(url, sizeof url, "%s:commit", base);
  struct jb body = {0};
  jb_put(&body, "{\"writes\":");
  jb_put(&body, writesJson);
  jb_put(&body, "}");
  enum cloud_reason why = body.bad ? CLOUD_REFUSED : authed("POST", url, "application/json", body.s, body.len, false, r);
  jb_free(&body);
  return why;
}

static void fs_field_str(struct jb *b, const char *k, const char *v, bool *first) {
  jb_put(b, *first ? "" : ",");
  *first = false;
  jb_str(b, k);
  jb_put(b, ":{\"stringValue\":");
  jb_str(b, v);
  jb_put(b, "}");
}
static void fs_field_int(struct jb *b, const char *k, long long v, bool *first) {
  jb_put(b, *first ? "" : ",");
  *first = false;
  jb_str(b, k);
  jb_fmt(b, ":{\"integerValue\":\"%lld\"}", v);
}
static void fs_field_summary(struct jb *b, const struct cloud_summary *s, bool *first) {
  if (cloud_summary_empty(s))
    return;
  jb_put(b, *first ? "" : ",");
  *first = false;
  jb_put(b, "\"summary\":{\"mapValue\":{\"fields\":{");
  bool f = true;
  if (s->trainer[0]) {
    char t[17];
    snprintf(t, sizeof t, "%s", s->trainer); // the app's take(16)
    fs_field_str(b, "trainer", t, &f);
  }
  if (s->trainerId >= 0)
    fs_field_int(b, "trainerId", s->trainerId, &f);
  if (s->playMinutes >= 0)
    fs_field_int(b, "playMinutes", s->playMinutes, &f);
  if (s->badges >= 0)
    fs_field_int(b, "badges", s->badges, &f);
  if (s->dexSeen >= 0)
    fs_field_int(b, "dexSeen", s->dexSeen, &f);
  if (s->dexCaught >= 0)
    fs_field_int(b, "dexCaught", s->dexCaught, &f);
  if (s->saveCounter >= 0)
    fs_field_int(b, "saveCounter", s->saveCounter, &f);
  jb_put(b, "}}}");
}

static void short_name(char out[41]) { snprintf(out, 41, "%s", device.name ? device.name : ""); }

static size_t max_save(const char *platform) { return !strcmp(platform, "nds") ? MAX_SAVE_NDS : MAX_SAVE_OTHER; }

// [bytes] as the game's new head over [expected] (has false: the game has none yet). Lands only if the head is still
// [expected]; else CLOUD_REFUSED with *moved true and *now the head that's there. Never overwrites: the bytes go to a new
// version first. [kind]: "save" / "restored".
static enum cloud_reason push(const struct cloud_game *g, const unsigned char *bytes, size_t n, const struct cloud_facts *facts,
                              const struct cloud_head *expected, const char *kind, bool *moved, struct cloud_head *now) {
  *moved = false;
  if (!n || n > max_save(g->platform))
    return CLOUD_LIMIT;
  char vid[21], path[200];
  new_id(vid);
  snprintf(path, sizeof path, "users/%s/saves/%s/%s", sess.uid, g->key, vid);
  enum cloud_reason why = put_blob(path, bytes, n);
  if (why)
    return why;
  int rev = (expected->has ? expected->rev : 0) + 1;
  char dev[41], title[81], name[400];
  short_name(dev);
  snprintf(title, sizeof title, "%s", g->title);
  struct jb w = {0};
  // The version: create-only, server time.
  snprintf(name, sizeof name, "games/%s/versions/%s", g->key, vid);
  char full[600];
  doc_name(full, sizeof full, name);
  jb_put(&w, "[{\"update\":{\"name\":");
  jb_str(&w, full);
  jb_put(&w, ",\"fields\":{");
  bool f = true;
  fs_field_str(&w, "kind", kind, &f);
  fs_field_int(&w, "rev", rev, &f);
  fs_field_str(&w, "sha1", facts->sha1, &f);
  fs_field_int(&w, "size", (long long)n, &f);
  fs_field_str(&w, "platform", g->platform, &f);
  fs_field_str(&w, "deviceId", sess.did, &f);
  fs_field_str(&w, "deviceName", dev, &f);
  jb_put(&w, ",\"pinned\":{\"booleanValue\":false}");
  fs_field_summary(&w, &facts->sum, &f);
  jb_put(&w, "}},\"updateTransforms\":[{\"fieldPath\":\"createdAt\",\"setToServerValue\":\"REQUEST_TIME\"}],");
  jb_put(&w, "\"currentDocument\":{\"exists\":false}},");
  // The head: rev -> rev + 1, only over the one this device saw.
  snprintf(name, sizeof name, "games/%s", g->key);
  doc_name(full, sizeof full, name);
  jb_put(&w, "{\"update\":{\"name\":");
  jb_str(&w, full);
  jb_put(&w, ",\"fields\":{");
  f = true;
  fs_field_int(&w, "rev", rev, &f);
  fs_field_int(&w, "parentRev", expected->has ? expected->rev : 0, &f);
  fs_field_str(&w, "versionId", vid, &f);
  fs_field_str(&w, "kind", kind, &f);
  fs_field_str(&w, "sha1", facts->sha1, &f);
  fs_field_int(&w, "size", (long long)n, &f);
  fs_field_str(&w, "platform", g->platform, &f);
  fs_field_str(&w, "title", title, &f);
  fs_field_str(&w, "deviceId", sess.did, &f);
  fs_field_str(&w, "deviceName", dev, &f);
  fs_field_summary(&w, &facts->sum, &f);
  jb_put(&w, "}},\"updateTransforms\":[{\"fieldPath\":\"updatedAt\",\"setToServerValue\":\"REQUEST_TIME\"}],");
  if (expected->has && expected->updateTime[0]) {
    jb_put(&w, "\"currentDocument\":{\"updateTime\":");
    jb_str(&w, expected->updateTime);
    jb_put(&w, "}}]");
  } else
    jb_put(&w, "\"currentDocument\":{\"exists\":false}}]");
  struct cloud_resp r;
  why = w.bad ? CLOUD_REFUSED : commit(w.s, &r);
  jb_free(&w);
  if (why)
    return why;
  bool ok = r.code >= 200 && r.code <= 299;
  if (!ok) {
    // Lost the race, or a stale device: the head isn't [expected] any more. A head that's still it means a refusal of
    // another kind (writing too often, removed, paused).
    enum cloud_reason again = get_head(g->key, now);
    if (!again && (now->has ? now->rev : 0) != (expected->has ? expected->rev : 0)) {
      *moved = true;
      cloud_resp_free(&r);
      return CLOUD_REFUSED;
    }
    why = refusal(&r);
    cloud_resp_free(&r);
    return why;
  }
  cloud_resp_free(&r);
  why = get_head(g->key, now);
  if (!why && !now->has)
    why = CLOUD_OFFLINE;
  return why;
}

// A side that lost a conflict, kept as a version for 30 days; the head untouched.
static enum cloud_reason keep_conflict(const struct cloud_game *g, const unsigned char *bytes, size_t n,
                                       const struct cloud_facts *facts, int baseRev) {
  if (!n || n > max_save(g->platform))
    return CLOUD_LIMIT;
  char vid[21], path[200], name[400], full[600], dev[41], expire[40];
  new_id(vid);
  snprintf(path, sizeof path, "users/%s/saves/%s/%s", sess.uid, g->key, vid);
  enum cloud_reason why = put_blob(path, bytes, n);
  if (why)
    return why;
  short_name(dev);
  iso_time(now_ms() + skew + CONFLICT_DAYS * 86400000LL, expire);
  snprintf(name, sizeof name, "games/%s/versions/%s", g->key, vid);
  doc_name(full, sizeof full, name);
  struct jb w = {0};
  jb_put(&w, "[{\"update\":{\"name\":");
  jb_str(&w, full);
  jb_put(&w, ",\"fields\":{");
  bool f = true;
  fs_field_str(&w, "kind", "conflict", &f);
  fs_field_int(&w, "baseRev", baseRev, &f);
  fs_field_str(&w, "sha1", facts->sha1, &f);
  fs_field_int(&w, "size", (long long)n, &f);
  fs_field_str(&w, "platform", g->platform, &f);
  fs_field_str(&w, "deviceId", sess.did, &f);
  fs_field_str(&w, "deviceName", dev, &f);
  jb_put(&w, ",\"pinned\":{\"booleanValue\":false},\"expireAt\":{\"timestampValue\":");
  jb_str(&w, expire);
  jb_put(&w, "}");
  fs_field_summary(&w, &facts->sum, &f);
  jb_put(&w, "}},\"updateTransforms\":[{\"fieldPath\":\"createdAt\",\"setToServerValue\":\"REQUEST_TIME\"}],");
  jb_put(&w, "\"currentDocument\":{\"exists\":false}}]");
  struct cloud_resp r;
  why = w.bad ? CLOUD_REFUSED : commit(w.s, &r);
  jb_free(&w);
  if (why)
    return why;
  if (r.code < 200 || r.code > 299)
    why = refusal(&r);
  cloud_resp_free(&r);
  return why;
}

// The SHA-1s of [key]'s older versions (not the head's, no lost conflicts): an old state loaded writes its old save back.
static int older_sha1s(const char *key, const struct cloud_head *head, char (*out)[41], int max) {
  char base[512], url[700];
  docs_base(base, sizeof base);
  snprintf(url, sizeof url, "%s/users/%s/games/%s/versions?pageSize=100", base, sess.uid, key);
  struct cloud_resp r;
  if (authed("GET", url, NULL, NULL, 0, false, &r))
    return 0;
  int n = 0;
  if (r.code >= 200 && r.code <= 299) {
    struct pc_json *j = resp_json(&r);
    const struct pc_json *docs = pc_json_get(j, "documents");
    for (int i = 0; i < pc_json_len(docs) && n < max; i++) {
      const struct pc_json *d = pc_json_at(docs, i);
      const char *name = pc_json_str(pc_json_get(d, "name"), "");
      const char *id = strrchr(name, '/');
      const struct pc_json *f = pc_json_get(d, "fields");
      if ((id && !strcmp(id + 1, head->versionId)) || !strcmp(fs_str(f, "kind"), "conflict"))
        continue;
      snprintf(out[n++], 41, "%s", fs_str(f, "sha1"));
    }
    pc_json_free(j);
  }
  cloud_resp_free(&r);
  return n;
}

/* ---- leases: "open on <device>" ---- */

bool cloud_lease_elsewhere(const char *key, char deviceName[48]) {
  deviceName[0] = 0;
  if (!sess.has || !key_ok(key))
    return false;
  char base[512], url[700];
  docs_base(base, sizeof base);
  snprintf(url, sizeof url, "%s/users/%s/leases/%s", base, sess.uid, key);
  struct cloud_resp r;
  if (authed("GET", url, NULL, NULL, 0, false, &r))
    return false;
  bool other = false;
  if (r.code >= 200 && r.code <= 299) {
    struct pc_json *j = resp_json(&r);
    const struct pc_json *f = pc_json_get(j, "fields");
    long long beat = fs_time(f, "heartbeat");
    // The server's clock against ours: a stale lease (an app that died) doesn't count.
    long long age = now_ms() + skew - beat;
    if (strcmp(fs_str(f, "deviceId"), sess.did) && beat && age < LEASE_STALE_MS) {
      other = true;
      snprintf(deviceName, 48, "%s", fs_str(f, "deviceName"));
    }
    pc_json_free(j);
  }
  cloud_resp_free(&r);
  return other;
}

void cloud_hold_lease(const char *key) {
  if (!sess.has || !key_ok(key))
    return;
  char name[200], full[600], dev[41];
  snprintf(name, sizeof name, "leases/%s", key);
  doc_name(full, sizeof full, name);
  short_name(dev);
  struct jb w = {0};
  jb_put(&w, "[{\"update\":{\"name\":");
  jb_str(&w, full);
  jb_put(&w, ",\"fields\":{");
  bool f = true;
  fs_field_str(&w, "deviceId", sess.did, &f);
  fs_field_str(&w, "deviceName", dev, &f);
  jb_put(&w, "}},\"updateTransforms\":[{\"fieldPath\":\"heartbeat\",\"setToServerValue\":\"REQUEST_TIME\"}]}]");
  struct cloud_resp r;
  if (!w.bad && !commit(w.s, &r))
    cloud_resp_free(&r); // a 403 is a heartbeat too soon after the last: harmless
  jb_free(&w);
}

// ---- RetroAchievements beside the save ----

void cloud_ach_counts(const struct cloud_ach_set *s, int *total, int *unlocked, long long *points, long long *pointsUnlocked) {
  int t = 0, u = 0;
  long long p = 0, pu = 0;
  for (int i = 0; s && i < s->count && i < CLOUD_ACH_MAX; i++) {
    t++;
    p += s->items[i].points;
    if (s->items[i].unlocked) {
      u++;
      pu += s->items[i].points;
    }
  }
  // the rules' caps (achievementCounts): never more points than 100,000
  *total = t;
  *unlocked = u;
  *points = p > 100000 ? 100000 : p;
  *pointsUnlocked = pu > *points ? *points : pu;
}

uint64_t cloud_ach_fingerprint(const struct cloud_ach_set *s) {
  uint64_t h = 1469598103934665603ULL; // FNV-1a over the game, the user and each achievement's unlocked bits
  const unsigned char *u = (const unsigned char *)s->user;
  h = (h ^ s->gameId) * 1099511628211ULL;
  for (; *u; u++)
    h = (h ^ *u) * 1099511628211ULL;
  for (int i = 0; i < s->count; i++)
    h = (h ^ ((uint64_t)s->items[i].id << 2 | (unsigned)(s->items[i].unlocked & 3))) * 1099511628211ULL;
  return h;
}

// [in] cut to at most [max] bytes, never inside a UTF-8 character.
static void utf8_cut(char *out, size_t size, const char *in, size_t max) {
  size_t n = strlen(in);
  if (n > max)
    n = max;
  if (n >= size)
    n = size - 1;
  while (n > 0 && n < strlen(in) && ((unsigned char)in[n] & 0xC0) == 0x80)
    n--;
  memcpy(out, in, n);
  out[n] = 0;
}

bool cloud_put_achievements(const char *key, const struct cloud_ach_set *s, enum cloud_reason *why) {
  enum cloud_reason no = CLOUD_OK;
  if (!why)
    why = &no;
  *why = CLOUD_OK;
  if (!sess.has || !key_ok(key) || !s || s->gameId == 0 || s->count <= 0) {
    *why = CLOUD_REFUSED;
    return false;
  }
  int total, unlocked;
  long long points, pointsUnlocked;
  cloud_ach_counts(s, &total, &unlocked, &points, &pointsUnlocked);
  char name[200], full[600], dev[41], text[401];
  short_name(dev);
  struct jb w = {0};
  snprintf(name, sizeof name, "achievements/%s", key);
  doc_name(full, sizeof full, name);
  jb_put(&w, "[{\"update\":{\"name\":");
  jb_str(&w, full);
  jb_put(&w, ",\"fields\":{");
  bool f = true;
  fs_field_int(&w, "gameId", s->gameId, &f);
  utf8_cut(text, sizeof text, s->title, 120);
  fs_field_str(&w, "title", text, &f);
  if (s->user[0]) {
    utf8_cut(text, sizeof text, s->user, 40);
    fs_field_str(&w, "raUser", text, &f);
  }
  fs_field_int(&w, "total", total, &f);
  fs_field_int(&w, "unlocked", unlocked, &f);
  fs_field_int(&w, "points", points, &f);
  fs_field_int(&w, "pointsUnlocked", pointsUnlocked, &f);
  fs_field_str(&w, "deviceId", sess.did, &f);
  fs_field_str(&w, "deviceName", dev, &f);
  jb_put(&w, "}},\"updateTransforms\":[{\"fieldPath\":\"updatedAt\",\"setToServerValue\":\"REQUEST_TIME\"}]},");
  // The list, in the same commit (the rules want both).
  snprintf(name, sizeof name, "achievements/%s/list/current", key);
  doc_name(full, sizeof full, name);
  jb_put(&w, "{\"update\":{\"name\":");
  jb_str(&w, full);
  jb_put(&w, ",\"fields\":{\"items\":{\"arrayValue\":{\"values\":[");
  for (int i = 0; i < s->count && i < CLOUD_ACH_MAX; i++) {
    const struct cloud_ach *a = &s->items[i];
    jb_put(&w, i ? ",{\"mapValue\":{\"fields\":{" : "{\"mapValue\":{\"fields\":{");
    bool g = true;
    fs_field_int(&w, "i", a->id, &g);
    utf8_cut(text, sizeof text, a->title, 120);
    fs_field_str(&w, "t", text, &g);
    utf8_cut(text, sizeof text, a->desc, 400);
    fs_field_str(&w, "d", text, &g);
    fs_field_int(&w, "p", a->points > 10000 ? 10000 : a->points, &g);
    fs_field_int(&w, "u", a->unlocked & 3, &g);
    fs_field_int(&w, "at", a->unlocked && a->at > 0 ? a->at : 0, &g);
    if (a->badge[0])
      fs_field_str(&w, "b", a->badge, &g);
    jb_put(&w, "}}}");
  }
  jb_put(&w, "]}}}},\"updateTransforms\":[{\"fieldPath\":\"updatedAt\",\"setToServerValue\":\"REQUEST_TIME\"}]}]");
  struct cloud_resp r;
  *why = w.bad ? CLOUD_REFUSED : commit(w.s, &r);
  jb_free(&w);
  if (*why)
    return false;
  bool ok = r.code >= 200 && r.code <= 299;
  if (!ok)
    *why = CLOUD_REFUSED; // too soon after the last (10 s), or not allowed: tried again next time
  cloud_resp_free(&r);
  return ok;
}

void cloud_drop_lease(const char *key) {
  char name[48];
  if (!sess.has || !key_ok(key) || cloud_lease_elsewhere(key, name))
    return;
  char base[512], url[700];
  docs_base(base, sizeof base);
  snprintf(url, sizeof url, "%s/users/%s/leases/%s", base, sess.uid, key);
  struct cloud_resp r;
  if (!authed("DELETE", url, NULL, NULL, 0, false, &r))
    cloud_resp_free(&r);
}

/* ---- the engine (CloudSync) ---- */

static unsigned char *read_save(const struct cloud_game *g, size_t *n, bool *tooBig) {
  *tooBig = false;
  struct stat st;
  if (stat(g->save, &st) || !S_ISREG(st.st_mode) || st.st_size == 0)
    return NULL;
  if ((size_t)st.st_size > max_save(g->platform)) {
    *tooBig = true;
    return NULL;
  }
  return file_read_all(g->save, n, max_save(g->platform) + 1);
}

static void mark(const struct cloud_game *g, const struct cloud_head *h) {
  struct gstate *s = game_state(g->key, true);
  if (!s)
    return;
  s->base.has = true;
  s->base.rev = h->rev;
  snprintf(s->base.sha1, sizeof s->base.sha1, "%s", h->sha1);
  s->at = now_ms();
  s->conflict = false;
  lastSync = s->at;
  state_save();
}

static void set_conflict(const char *key, bool on) {
  struct gstate *s = game_state(key, true);
  if (s) {
    s->conflict = on;
    state_save();
  }
}

// Backup, then a temporary file, flushed, renamed over the save, then read back; the baseline moves only once the bytes
// are there.
static enum cloud_reason write_save(const struct cloud_game *g, const unsigned char *bytes, size_t n, const struct cloud_head *h) {
  struct stat st;
  if (!stat(g->save, &st) && st.st_size > 0 && (!backupFn || !backupFn(g->save)))
    return CLOUD_REFUSED; // no backup, so nothing is written
  char tmp[4200];
  snprintf(tmp, sizeof tmp, "%s.cloud.tmp", g->save);
  FILE *f = fopen(tmp, "wb");
  if (!f)
    return CLOUD_REFUSED;
  bool ok = fwrite(bytes, 1, n, f) == n && fflush(f) == 0;
#ifndef _WIN32
  ok = ok && fsync(fileno(f)) == 0;
#endif
  fclose(f);
  if (!ok || pd_rename(tmp, g->save)) {
    remove(tmp);
    return CLOUD_REFUSED;
  }
  size_t back = 0;
  unsigned char *check = file_read_all(g->save, &back, n + 1);
  bool same = check && back == n && !memcmp(check, bytes, n);
  free(check);
  if (!same)
    return CLOUD_REFUSED;
  mark(g, h);
  return CLOUD_OK;
}

static void facts_of(const struct cloud_game *g, const unsigned char *bytes, size_t n, struct cloud_facts *out) {
  cloud_facts_read(bytes, n, g->gameCode, g->retail, out);
}

static enum cloud_reason download(const struct cloud_game *g, const struct cloud_head *h) {
  unsigned char *bytes;
  size_t n;
  enum cloud_reason why = get_blob(g->key, h->versionId, &bytes, &n);
  if (why)
    return why;
  char sha[41];
  cloud_sha1_of(bytes, n, sha);
  why = strcmp(sha, h->sha1) ? CLOUD_REFUSED : write_save(g, bytes, n, h);
  free(bytes);
  return why;
}

static void conflict_out(const struct cloud_game *g, const struct cloud_facts *local, const struct cloud_head *h, bool first,
                         struct cloud_result *res) {
  set_conflict(g->key, true);
  res->out = CLOUD_CONFLICTED;
  res->first = first;
  res->local = *local;
  res->head = *h;
}

static void upload(const struct cloud_game *g, const struct cloud_head *h, bool force, struct cloud_result *res) {
  size_t n = 0;
  bool big;
  unsigned char *bytes = read_save(g, &n, &big);
  if (!bytes) {
    res->out = big ? CLOUD_FAILED : CLOUD_NOTHING_TO_DO;
    res->why = CLOUD_LIMIT;
    return;
  }
  // The file may have changed since it was planned: what goes up is what's read now.
  struct cloud_facts now;
  facts_of(g, bytes, n, &now);
  if (now.blank) {
    free(bytes);
    res->out = CLOUD_NOTHING_TO_DO;
    return;
  }
  if (now.unreadable && !force) {
    free(bytes);
    res->out = CLOUD_UNREADABLE_SAVE;
    return;
  }
  bool moved;
  struct cloud_head pushed;
  enum cloud_reason why = push(g, bytes, n, &now, h, "save", &moved, &pushed);
  free(bytes);
  if (moved) {
    // Someone else got there first: plan again against what's there now.
    if (!strcmp(now.sha1, pushed.sha1)) {
      mark(g, &pushed);
      res->out = CLOUD_IN_STEP;
    } else {
      struct gstate *s = game_state(g->key, false);
      conflict_out(g, &now, &pushed, !s || !s->base.has, res);
    }
    return;
  }
  if (why) {
    res->out = CLOUD_FAILED;
    res->why = why;
    return;
  }
  mark(g, &pushed);
  res->out = CLOUD_UPLOADED;
  res->head = pushed;
}

void cloud_sync(const struct cloud_game *g, bool gameOpen, struct cloud_result *res) {
  memset(res, 0, sizeof *res);
  if (!sess.has) {
    res->out = CLOUD_FAILED;
    res->why = CLOUD_SIGNED_OUT;
    return;
  }
  if (syncOff || !confirmedFlag || !key_ok(g->key)) {
    res->out = CLOUD_NOTHING_TO_DO;
    return;
  }
  struct cloud_head h;
  enum cloud_reason why = get_head(g->key, &h);
  if (why) {
    res->out = CLOUD_FAILED;
    res->why = why;
    return;
  }
  size_t n = 0;
  bool big;
  unsigned char *bytes = read_save(g, &n, &big);
  if (big) {
    res->out = CLOUD_FAILED;
    res->why = CLOUD_LIMIT;
    return;
  }
  struct cloud_facts local;
  if (bytes)
    facts_of(g, bytes, n, &local);
  free(bytes);
  struct gstate *s = game_state(g->key, false);
  struct cloud_base base = s ? s->base : (struct cloud_base){0};
  static char older[64][41];
  int olderCount = 0;
  if (h.has && bytes && base.has && strcmp(local.sha1, base.sha1) && h.rev == base.rev)
    olderCount = older_sha1s(g->key, &h, older, 64);
  res->head = h;
  if (bytes)
    res->local = local;
  switch (cloud_plan(bytes ? &local : NULL, &base, &h, gameOpen, (const char(*)[41])older, olderCount)) {
  case CLOUD_NOTHING:
  case CLOUD_ADOPT:
    mark(g, &h);
    res->out = CLOUD_IN_STEP;
    break;
  case CLOUD_UPLOAD:
    upload(g, &h, false, res);
    break;
  case CLOUD_DOWNLOAD:
    why = download(g, &h);
    res->out = why ? CLOUD_FAILED : CLOUD_DOWNLOADED;
    res->why = why;
    break;
  case CLOUD_WAIT:
    res->out = CLOUD_WAITING;
    break;
  case CLOUD_CONFLICT:
    conflict_out(g, &local, &h, false, res);
    break;
  case CLOUD_FIRST_CONFLICT:
    conflict_out(g, &local, &h, true, res);
    break;
  case CLOUD_ASK_ROLLBACK:
    res->out = CLOUD_ROLLBACK;
    break;
  case CLOUD_EMPTY:
    res->out = CLOUD_NOTHING_TO_DO;
    break;
  case CLOUD_UNREADABLE:
    res->out = CLOUD_UNREADABLE_SAVE;
    break;
  }
}

enum cloud_action cloud_preview(const struct cloud_game *g, const struct cloud_head *head) {
  size_t n = 0;
  bool big;
  unsigned char *bytes = read_save(g, &n, &big);
  struct cloud_facts local;
  if (bytes)
    facts_of(g, bytes, n, &local);
  free(bytes);
  struct gstate *s = game_state(g->key, false);
  struct cloud_base base = s ? s->base : (struct cloud_base){0};
  return cloud_plan(bytes ? &local : NULL, &base, head, false, NULL, 0);
}

void cloud_keep_local(const struct cloud_game *g, struct cloud_result *res) {
  memset(res, 0, sizeof *res);
  struct cloud_head h;
  enum cloud_reason why = get_head(g->key, &h);
  if (why) {
    res->out = CLOUD_FAILED;
    res->why = why;
    return;
  }
  upload(g, &h, true, res);
}

void cloud_keep_cloud(const struct cloud_game *g, struct cloud_result *res) {
  memset(res, 0, sizeof *res);
  struct cloud_head h;
  enum cloud_reason why = get_head(g->key, &h);
  if (why) {
    res->out = CLOUD_FAILED;
    res->why = why;
    return;
  }
  if (!h.has) {
    upload(g, &h, true, res);
    return;
  }
  size_t n = 0;
  bool big;
  unsigned char *bytes = read_save(g, &n, &big);
  if (bytes && !cloud_is_blank(bytes, n)) {
    struct cloud_facts local;
    facts_of(g, bytes, n, &local);
    if (strcmp(local.sha1, h.sha1)) {
      struct gstate *s = game_state(g->key, false);
      why = keep_conflict(g, bytes, n, &local, s && s->base.has ? s->base.rev : 0);
      if (why) { // the local save must be safe in the cloud before the cloud's replaces it
        free(bytes);
        res->out = CLOUD_FAILED;
        res->why = why;
        return;
      }
    }
  }
  free(bytes);
  why = download(g, &h);
  res->out = why ? CLOUD_FAILED : CLOUD_DOWNLOADED;
  res->why = why;
  res->head = h;
}

void cloud_decide_later(const char *key) { set_conflict(key, true); }

bool cloud_has_conflict(const char *key) {
  struct gstate *s = game_state(key, false);
  return s && s->conflict;
}
