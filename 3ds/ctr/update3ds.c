// See update3ds.h.
#include "update3ds.h"

#include <3ds.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>

#include "host.h"
#include "pd_tr.h"
#include "pd_update.h"

#define FILES "http://dl.pokedaisy.com"
#define CHOICE_FILE "sdmc:/pokedaisy/updates.txt"
#define CIA_FILE "sdmc:/pokedaisy/update.cia"
#define MAX_LIST 0x4000
#define PIECE 0x8000
#define SECOND 1000000000ULL
#define PATIENCE 15 // seconds without a byte
#define THREAD_STACK 0x8000

enum state { IDLE, CHECKING, NEWEST, OFFLINE, OFFER, FETCHING, DONE, FAILED, REFUSED, STUCK };

static volatile int state;
static volatile bool wantStop;
static volatile u32 gotBytes;
static Thread thread;
static char self[256], version[32];
static struct pd_update offer;
static struct pd_update_window window;
static bool looked, asked, offered, shownDone;
static int betas = -1, shownPercent = -1, shownState;

static bool cia(void) { return !envIsHomebrew(); }

// One GET. [to]: into this file, its SHA-256 in [sum]; else into [out], NUL-ended. At most [max] bytes.
static bool fetch(const char* url, FILE* to, char* out, u32 max, char sum[65]) {
    httpcContext http;
    if (R_FAILED(httpcOpenContext(&http, HTTPC_METHOD_GET, url, 1))) return false;
    httpcSetKeepAlive(&http, HTTPC_KEEPALIVE_DISABLED);
    httpcAddRequestHeaderField(&http, "User-Agent", "PokeDaisy-3DS");
    u8* piece = malloc(PIECE);
    u32 code = 0, total = 0;
    // Every wait is a second at most, so a game that's picked never waits for the network.
    Result begun = piece ? httpcBeginRequest(&http) : -1;
    for (int s = 0; R_SUCCEEDED(begun) && s < PATIENCE && !wantStop; s++)
        if (httpcGetResponseStatusCodeTimeout(&http, &code, SECOND) != (Result) HTTPC_RESULTCODE_TIMEDOUT) break;
    bool ok = R_SUCCEEDED(begun) && code == 200;
    int quiet = 0;
    struct pd_sha256 sha;
    pd_sha256_start(&sha);
    for (bool more = ok; more;) {
        u32 before = 0, after = 0;
        if (wantStop || R_FAILED(httpcGetDownloadSizeState(&http, &before, NULL))) {
            ok = false;
            break;
        }
        Result r = httpcReceiveDataTimeout(&http, piece, PIECE, SECOND);
        const bool late = r == (Result) HTTPC_RESULTCODE_TIMEDOUT;
        more = late || r == (Result) HTTPC_RESULTCODE_DOWNLOADPENDING;
        if ((!more && R_FAILED(r)) || R_FAILED(httpcGetDownloadSizeState(&http, &after, NULL)) || after < before || after - before > PIECE ||
            after - before > max - total) {
            ok = false;
            break;
        }
        const u32 n = after - before;
        quiet = n ? 0 : quiet + 1;
        if (quiet >= PATIENCE) ok = false;
        if (to) {
            pd_sha256_add(&sha, piece, n);
            ok = ok && fwrite(piece, 1, n, to) == n;
            gotBytes = total + n;
        } else {
            memcpy(out + total, piece, n);
        }
        total += n;
        more = more && ok;
    }
    if (out) out[ok ? total : 0] = 0;
    if (sum) pd_sha256_hex(&sha, sum);
    if (!ok) httpcCancelConnection(&http);
    httpcCloseContext(&http);
    free(piece);
    return ok;
}

static bool online(void) {
    u32 wifi = 0;
    if (R_FAILED(acInit())) return false;
    const bool on = R_SUCCEEDED(ACU_GetWifiStatus(&wifi)) && wifi;
    acExit();
    return on;
}

static void check_thread(void* arg) {
    (void) arg;
    int end = OFFLINE;
    char* list = malloc(MAX_LIST + 1);
    if (list && online() && R_SUCCEEDED(httpcInit(0))) {
        if (fetch(FILES "/updates.txt", NULL, list, MAX_LIST, NULL)) {
            struct pd_update u;
            end = NEWEST;
            if (pd_update_pick(list, cia() ? "cia" : "3dsx", version, update3ds_betas(), &u)) {
                offer = u;
                end = OFFER;
            }
        }
        httpcExit();
    }
    free(list);
    state = end;
}

// AM takes the checked file; it only counts once it's whole, so one cut short leaves the version that's there.
static bool install_cia(const char* path) {
    FILE* f = fopen(path, "rb");
    u8* piece = malloc(PIECE);
    Handle to = 0;
    Result r = f && piece ? amInit() : -1;
    const bool am = R_SUCCEEDED(r);
    if (am) r = AM_StartCiaInstall(MEDIATYPE_SD, &to);
    u64 off = 0;
    size_t n;
    while (R_SUCCEEDED(r) && (n = fread(piece, 1, PIECE, f)) > 0) {
        u32 wrote = 0;
        r = FSFILE_Write(to, &wrote, off, piece, (u32) n, 0);
        if (R_SUCCEEDED(r) && wrote != n) r = -1;
        off += n;
    }
    if (R_SUCCEEDED(r) && off != (u64) offer.size) r = -1;
    if (R_SUCCEEDED(r)) r = AM_FinishCiaInstall(to);
    else if (to) AM_CancelCIAInstall(to);
    if (am) amExit();
    if (f) fclose(f);
    free(piece);
    host_log("update: the CIA %08lX", (unsigned long) r);
    return R_SUCCEEDED(r);
}

// The new .3dsx beside the old one, which stays as .old until the new one has its name.
static bool swap_3dsx(const char* fresh) {
    char old[300];
    snprintf(old, sizeof old, "%s.old", self);
    remove(old);
    if (rename(self, old)) return false;
    if (rename(fresh, self)) {
        rename(old, self);
        return false;
    }
    remove(old);
    return true;
}

static void fetch_thread(void* arg) {
    (void) arg;
    int end = FAILED;
    char url[200], sig[256], sum[65] = "", path[300];
    char* list = malloc(MAX_LIST + 1);
    struct pd_update u = offer;
    if (cia()) snprintf(path, sizeof path, CIA_FILE);
    else snprintf(path, sizeof path, "%s.new", self);
    remove(path);
    if (list && R_SUCCEEDED(httpcInit(0))) {
        snprintf(url, sizeof url, FILES "/v%s/pokedaisy-update.sig", u.version);
        bool ok = fetch(url, NULL, sig, sizeof sig - 1, NULL);
        snprintf(url, sizeof url, FILES "/v%s/pokedaisy-update.txt", u.version);
        ok = ok && fetch(url, NULL, list, MAX_LIST, NULL);
        if (ok && !pd_update_signed_file(list, strlen(list), sig, &u)) ok = false, end = REFUSED;
        if (ok) {
            offer.size = u.size;
            snprintf(url, sizeof url, FILES "/v%s/%s", u.version, u.file);
            FILE* f = fopen(path, "wb");
            ok = f && fetch(url, f, NULL, (u32) u.size, sum);
            if (f && fclose(f)) ok = false;
        }
        struct stat s;
        if (ok && (stat(path, &s) || s.st_size != u.size || strcmp(sum, u.sha256))) ok = false, end = REFUSED;
        if (ok) end = (cia() ? install_cia(path) : swap_3dsx(path)) ? DONE : STUCK;
        httpcExit();
    }
    remove(path);
    free(list);
    host_log("update: %s %s", u.version, end == DONE ? "in place" : end == REFUSED ? "not signed by us" : end == STUCK ? "not put in place" : "not fetched");
    state = end;
}

static void join(void) {
    if (!thread) return;
    threadJoin(thread, U64_MAX);
    threadFree(thread);
    thread = NULL;
}

static void start(ThreadFunc run, int doing) {
    join();
    wantStop = false;
    gotBytes = 0;
    state = doing;
    s32 priority = 0x30;
    svcGetThreadPriority(&priority, CUR_THREAD_HANDLE);
    thread = threadCreate(run, NULL, THREAD_STACK, priority + 1, -2, false);
    if (!thread) state = doing == CHECKING ? OFFLINE : FAILED;
}

void update3ds_init(const char* path, const char* current) {
    snprintf(version, sizeof version, "%s", current);
    const size_t n = path ? strlen(path) : 0;
    if (n > 5 && n < sizeof self && !strncmp(path, "sdmc:/", 6) && !strcasecmp(path + n - 5, ".3dsx")) {
        strcpy(self, path);
        // A swap the power cut short: the old one back under its name.
        char old[300];
        struct stat s;
        snprintf(old, sizeof old, "%s.old", self);
        if (stat(self, &s)) rename(old, self);
        else remove(old);
    }
    FILE* f = fopen(CHOICE_FILE, "r");
    if (f) {
        if (fscanf(f, "betas=%d", &betas) != 1 || betas < 0 || betas > 1) betas = -1;
        fclose(f);
    }
}

bool update3ds_betas(void) { return betas < 0 ? strchr(version, '-') != NULL : betas > 0; }
void update3ds_set_betas(bool on) {
    betas = on;
    FILE* f = fopen(CHOICE_FILE, "w");
    if (!f) return;
    fprintf(f, "betas=%d\n", betas);
    fclose(f);
}

static void look(bool byPlayer) {
    if (state == CHECKING || state == FETCHING || state == DONE) return;
    asked = byPlayer;
    start(check_thread, CHECKING);
}
void update3ds_check(void) { look(true); }

void update3ds_list_opened(void) {
#ifndef PD_DEV // a dev build looks only when asked
    if (!looked) {
        looked = true;
        look(false);
    }
#endif
}

void update3ds_list_closed(void) {
    wantStop = true;
    join();
    if (state == CHECKING) state = IDLE;
    window.open = false;
}

static bool can_install(void) { return pd_update_can_install() && (cia() || self[0]); }

bool update3ds_tick(bool plain, char* notice, unsigned noticeLen) {
    const int now = state;
    if (asked && (now == NEWEST || now == OFFLINE)) {
        asked = false;
        if (now == NEWEST) pd_trf(notice, noticeLen, "PokeDaisy {0} is the newest version", version, NULL, NULL, NULL);
        else snprintf(notice, noticeLen, "%s", pd_tr("pokedaisy.com doesn't answer."));
        return true;
    }
    if (now == OFFER && !window.open && (asked || (plain && !offered))) {
        asked = false;
        offered = true;
        pd_update_open(&window, false, can_install());
        return true;
    }
    if (!window.open) return false;
    const int percent = now == FETCHING && offer.size > 0 ? (int) ((u64) gotBytes * 100 / (u64) offer.size) : -1;
    if (percent == shownPercent && now == shownState) return false;
    shownPercent = percent;
    shownState = now;
    if (now == DONE && !shownDone) {
        shownDone = true;
        pd_update_open(&window, false, false);
    }
    return true;
}

bool update3ds_open(void) { return window.open; }

static bool chose(int what) {
    if (what == PD_UPDATE_INSTALL && state != FETCHING && state != DONE) start(fetch_thread, FETCHING);
    if (state == FETCHING) window.open = true; // on its way: nothing puts it off
    return true;
}
bool update3ds_keys(int dx, bool a, bool b) {
    if (!dx && !a && !b) return false;
    if (a) return chose(pd_update_press(&window));
    if (b) return chose(pd_update_back(&window));
    pd_update_move(&window, dx);
    return true;
}
bool update3ds_touch(int x, int y) { return chose(pd_update_tap(&window, x, y)); }

void update3ds_draw(struct pd_canvas* c) {
    const char* note = NULL;
    switch (state) {
    case DONE: note = pd_tr("It's in place. Close PokeDaisy and open it again."); break;
    case FAILED: note = pd_tr("THE DOWNLOAD FAILED - CHECK THE CONNECTION AND TRY AGAIN"); break;
    case REFUSED: note = pd_tr("THE DOWNLOAD ISN'T A POKEDAISY UPDATE - NOT INSTALLED"); break;
    case STUCK: note = pd_tr("It couldn't be put in place. Get it from its release page."); break;
    case FETCHING: break;
    default: note = can_install() ? NULL : pd_tr("Get it at pokedaisy.com"); break;
    }
    pd_update_draw(&window, c, offer.version, version, state == FETCHING ? (shownPercent < 0 ? 0 : shownPercent) : -1, note);
}
