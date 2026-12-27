// See update.h.
#include "update.h"

#include <SDL.h>
#include <fcntl.h>
#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#include "pd_fs.h"
#include "rom_zip.h"
#include "update_files.h"

#ifdef _WIN32
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#else
#include <errno.h>
#include <signal.h>
#include <spawn.h>
#include <sys/wait.h>
extern char **environ;
#endif

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

#define SITE "https://pokedaisy.com"
#define FILES "https://dl.pokedaisy.com"
#define MAX_LIST (64 << 10)

static char exePath[PATH_MAX], stage[PATH_MAX], target[PATH_MAX], program[256], version[32];
static struct pd_update offer;
static SDL_atomic_t state, wantStop;
static SDL_Thread *thread;
static bool withBetas, canInstall, packaged;

/* A test's own server (POCKET_UPDATE_URL), only on this machine. What it serves still has to be signed. */
static const char *test_server(void) {
  const char *u = getenv("POCKET_UPDATE_URL");
  return u && (!strncmp(u, "http://127.0.0.1:", 17) || !strncmp(u, "http://localhost:", 17)) && !strpbrk(u, "\"\\ ") ? u : NULL;
}

static bool program_exists(const char *path) { return !access(path, F_OK); }

/* The system's curl on [url], into [out] ([cap] bytes, NUL-ended) or the file [to], at most [max] bytes. True = all of it. The site
 * is asked over https alone, redirects included. */
static bool fetch(const char *url, const char *to, char *out, size_t cap, long long max) {
  char limit[32];
  const char *proto = test_server() ? "=http" : "=https";
  snprintf(limit, sizeof limit, "%lld", max);
  size_t len = 0;
  if (out)
    out[0] = 0;
#ifdef _WIN32
  char exe[MAX_PATH], cmd[PATH_MAX + 1024];
  GetSystemDirectoryA(exe, sizeof exe);
  strncat(exe, "\\curl.exe", sizeof exe - strlen(exe) - 1);
  if (GetFileAttributesA(exe) == INVALID_FILE_ATTRIBUTES)
    return false;
  if (snprintf(cmd, sizeof cmd,
               "\"%s\" -q -sS -f -L --proto %s --proto-redir %s --max-redirs 3 --connect-timeout 10 --speed-limit 500 --speed-time 30 "
               "--max-filesize %s -A PokeDaisy/%s %s%s%s \"%s\"",
               exe, proto, proto, limit, version, to ? "-o \"" : "", to ? to : "", to ? "\"" : "", url) >= (int)sizeof cmd)
    return false;
  SECURITY_ATTRIBUTES sa = {sizeof sa, NULL, TRUE};
  HANDLE rd, wr;
  if (!CreatePipe(&rd, &wr, &sa, 0))
    return false;
  SetHandleInformation(rd, HANDLE_FLAG_INHERIT, 0);
  STARTUPINFOA si = {.cb = sizeof si, .dwFlags = STARTF_USESTDHANDLES, .hStdOutput = wr};
  PROCESS_INFORMATION pi;
  if (!CreateProcessA(NULL, cmd, NULL, NULL, TRUE, CREATE_NO_WINDOW, NULL, NULL, &si, &pi)) {
    CloseHandle(rd);
    CloseHandle(wr);
    return false;
  }
  CloseHandle(wr);
  while (WaitForSingleObject(pi.hProcess, 50) == WAIT_TIMEOUT || !to) {
    DWORD got = 0, there = 0;
    if (SDL_AtomicGet(&wantStop)) {
      TerminateProcess(pi.hProcess, 1);
      break;
    }
    if (to)
      continue;
    if (!PeekNamedPipe(rd, NULL, 0, NULL, &there, NULL))
      break; // it has ended and all is read
    if (there && len + 1 < cap && ReadFile(rd, out + len, (DWORD)(cap - len - 1), &got, NULL))
      len += got;
    else if (there)
      break; // more than a list has
  }
  CloseHandle(rd);
  WaitForSingleObject(pi.hProcess, 5000);
  DWORD code = 255;
  GetExitCodeProcess(pi.hProcess, &code);
  CloseHandle(pi.hProcess);
  CloseHandle(pi.hThread);
  if (out)
    out[len] = 0;
  return code == 0;
#else
  char agent[64];
  snprintf(agent, sizeof agent, "PokeDaisy/%s", version);
  const char *argv[] = {"curl", "-q", "-sS", "-f", "-L", "--proto", proto, "--proto-redir", proto, "--max-redirs", "3", "--connect-timeout", "10",
                        "--speed-limit", "500", "--speed-time", "30", "--max-filesize", limit, "-A", agent, url, to ? "-o" : NULL, to, NULL};
  int fd[2];
  if (pipe(fd))
    return false;
  fcntl(fd[0], F_SETFD, FD_CLOEXEC);
  posix_spawn_file_actions_t fa;
  posix_spawn_file_actions_init(&fa);
  posix_spawn_file_actions_adddup2(&fa, fd[1], 1);
  posix_spawn_file_actions_addclose(&fa, fd[1]);
  pid_t pid;
  const int err = posix_spawnp(&pid, "curl", &fa, NULL, (char *const *)argv, environ);
  posix_spawn_file_actions_destroy(&fa);
  close(fd[1]);
  if (err) {
    close(fd[0]);
    return false;
  }
  fcntl(fd[0], F_SETFL, O_NONBLOCK);
  int status = 0;
  for (bool ended = false, over = false; !over;) {
    const pid_t w = ended ? 0 : waitpid(pid, &status, WNOHANG);
    if (w == pid)
      ended = true;
    else if (w < 0 && errno != EINTR)
      ended = true, status = -1;
    if (SDL_AtomicGet(&wantStop) && !ended)
      kill(pid, SIGTERM);
    ssize_t got = out && len + 1 < cap ? read(fd[0], out + len, cap - len - 1) : ended ? 0 : -1;
    if (got > 0)
      len += (size_t)got;
    else if (ended)
      over = true;
    else
      SDL_Delay(20);
  }
  close(fd[0]);
  if (out)
    out[len] = 0;
  return WIFEXITED(status) && WEXITSTATUS(status) == 0;
#endif
}

// Which of the site's files is this program's (website/src/lib/updates.js).
static const char *platform(void) {
#if defined(_WIN32)
  return "windows";
#elif defined(__APPLE__)
  return "macos";
#elif defined(__x86_64__)
  return "linux-x86_64";
#elif defined(__aarch64__)
  char port[PATH_MAX + 16];
  snprintf(port, sizeof port, "%s/port.json", target);
  return program_exists(port) ? "portmaster" : "linux-aarch64";
#else
  return "none";
#endif
}

static bool path_of(char out[PATH_MAX], const char *name) { return snprintf(out, PATH_MAX, "%s/%s", stage, name) < PATH_MAX; }

static bool sum_is(const char *path, long long size, const char *want) {
  FILE *f = fopen(path, "rb");
  struct pd_sha256 s;
  char got[65];
  unsigned char *buf = f ? malloc(1 << 16) : NULL;
  long long n = 0;
  pd_sha256_start(&s);
  for (size_t k; buf && !SDL_AtomicGet(&wantStop) && (k = fread(buf, 1, 1 << 16, f)) > 0; n += (long long)k)
    pd_sha256_add(&s, buf, k);
  pd_sha256_hex(&s, got);
  free(buf);
  if (f)
    fclose(f);
  return n == size && !strcmp(got, want);
}

static int check_thread(void *arg) {
  (void)arg;
  char url[512], *list = malloc(MAX_LIST);
  int end = UPDATE_OFFLINE;
  snprintf(url, sizeof url, "%s/api/releases/v1/updates.txt", test_server() ? test_server() : SITE);
  if (list && fetch(url, NULL, list, MAX_LIST, MAX_LIST - 1)) {
    struct pd_update u;
    end = UPDATE_NEWEST;
    if (pd_update_pick(list, platform(), version, withBetas, &u)) {
      offer = u;
      end = UPDATE_OFFER;
    }
  }
  free(list);
  SDL_AtomicSet(&state, end);
  return 0;
}

static int fetch_thread(void *arg) {
  (void)arg;
  char url[512], sig[256], zip[PATH_MAX], unpacked[PATH_MAX], *list = malloc(MAX_LIST);
  const char *files = test_server() ? test_server() : FILES;
  int end = UPDATE_FAILED;
  struct pd_update u = offer;
  update_clear(stage);
  pd_mkdir(stage);
  // The signed list first: nothing big is fetched for a release that has none.
  snprintf(url, sizeof url, "%s/v%s/pokedaisy-update.sig", files, u.version);
  bool ok = list && path_of(zip, "download.zip") && path_of(unpacked, "new") && fetch(url, NULL, sig, sizeof sig, sizeof sig - 1);
  snprintf(url, sizeof url, "%s/v%s/pokedaisy-update.txt", files, u.version);
  ok = ok && fetch(url, NULL, list, MAX_LIST, MAX_LIST - 1);
  if (ok && !pd_update_signed_file(list, strlen(list), sig, &u))
    ok = false, end = UPDATE_REFUSED;
  if (ok) {
    offer.size = u.size; // for the bar: the signed size, not the site's
    snprintf(url, sizeof url, "%s/v%s/%s", test_server() ? test_server() : SITE "/dl", u.version, u.file);
    ok = fetch(url, zip, NULL, 0, u.size);
  }
  if (ok && !sum_is(zip, u.size, u.sha256))
    ok = false, end = UPDATE_REFUSED;
  if (ok) {
    pd_mkdir(unpacked);
    end = zip_unpack(zip, unpacked) ? UPDATE_READY : UPDATE_STUCK;
  }
  if (end != UPDATE_READY)
    update_clear(stage);
  else
    remove(zip);
  fprintf(stderr, "[update] %s: %s\n", u.version, end == UPDATE_READY ? "ready" : end == UPDATE_REFUSED ? "not signed by us, thrown away" : "not fetched");
  free(list);
  SDL_AtomicSet(&state, end);
  return 0;
}

static void join_thread(void) {
  if (thread)
    SDL_WaitThread(thread, NULL);
  thread = NULL;
}
static void start(int (*run)(void *), int doing) {
  join_thread();
  SDL_AtomicSet(&state, doing);
  thread = SDL_CreateThread(run, "update", NULL);
  if (!thread)
    SDL_AtomicSet(&state, doing == UPDATE_CHECKING ? UPDATE_OFFLINE : UPDATE_FAILED);
}

void update_init(const char *exe, const char *current) {
  char *slash;
  snprintf(version, sizeof version, "%s", current);
  if (!exe || !*exe || strlen(exe) >= sizeof exePath || strpbrk(exe, "\""))
    return;
  strcpy(exePath, exe);
#ifdef __APPLE__
  // The whole X.app is one entry of the folder it's in; a program outside one is a build of its own.
  char *app = strstr(exePath, ".app/Contents/MacOS/");
  if (!app)
    return;
  app[4] = 0;
#endif
  slash = strrchr(exePath, '/');
#ifdef _WIN32
  char *back = strrchr(exePath, '\\');
  slash = !slash || (back && back > slash) ? back : slash;
#endif
  if (!slash || strlen(slash + 1) >= sizeof program)
    return;
  strcpy(program, slash + 1);
  *slash = 0;
  if (snprintf(target, sizeof target, "%s", exePath) >= (int)sizeof target || snprintf(stage, sizeof stage, "%s/.pokedaisy-update", target) >= (int)sizeof stage) {
    stage[0] = 0;
    return;
  }
  if (update_recover(stage, target))
    fprintf(stderr, "[update] the last one was cut off: put back as it was\n");
#ifndef PD_UWP // a packaged app's folder is Windows' own
  // A package of ours has its SOURCE.txt beside the program (in the app's Resources on a Mac); a port is its port manager's.
  char mark[PATH_MAX + 64], port[PATH_MAX + 64];
#ifdef __APPLE__
  snprintf(mark, sizeof mark, "%s/%s/Contents/Resources/SOURCE.txt", target, program);
#else
  snprintf(mark, sizeof mark, "%s/SOURCE.txt", target);
#endif
  snprintf(port, sizeof port, "%s/port.json", target);
  packaged = program_exists(mark);
  canInstall = pd_update_can_install() && packaged && !program_exists(port) && !access(target, W_OK) &&
               !(getenv("APPIMAGE") && *getenv("APPIMAGE"));
#endif
}

void update_check(bool betas) {
  const int s = update_state();
  if (s == UPDATE_CHECKING || s == UPDATE_FETCHING || s == UPDATE_READY || !version[0])
    return;
  withBetas = betas;
  start(check_thread, UPDATE_CHECKING);
}

int update_state(void) { return SDL_AtomicGet(&state); }
const struct pd_update *update_offer(void) { return &offer; }
bool update_can_install(void) { return canInstall; }
bool update_packaged(void) { return packaged; }

int update_percent(void) {
  char zip[PATH_MAX];
  struct stat s;
  if (offer.size <= 0 || !path_of(zip, "download.zip") || stat(zip, &s))
    return 0;
  const long long p = (long long)s.st_size * 100 / offer.size;
  return p > 100 ? 100 : (int)p;
}

void update_fetch(void) {
  const int s = update_state();
  if (canInstall && (s == UPDATE_OFFER || s == UPDATE_FAILED || s == UPDATE_REFUSED || s == UPDATE_STUCK))
    start(fetch_thread, UPDATE_FETCHING);
}

bool update_install(void) {
  char from[PATH_MAX], top[256], one[PATH_MAX], named[PATH_MAX];
  if (update_state() != UPDATE_READY)
    return false;
  join_thread();
  bool ok = path_of(from, "new") && update_only_folder(from, top, sizeof top);
#ifdef __APPLE__
  // The app under the name the player gave it.
  ok = ok && snprintf(one, sizeof one, "%s/%s", from, top) < (int)sizeof one && snprintf(named, sizeof named, "%s/%s", from, program) < (int)sizeof named &&
       (!strcmp(top, program) || !rename(one, named)) && update_swap(stage, from, target, program);
#else
  (void)named;
  // The program must be in it under the name this one was started by: a renamed one would leave the old version to be started.
  ok = ok && snprintf(one, sizeof one, "%s/%s", from, top) < (int)sizeof one && update_swap(stage, one, target, program);
#endif
  fprintf(stderr, "[update] %s: %s\n", offer.version, ok ? "in place" : "couldn't be put in place");
  if (!ok)
    SDL_AtomicSet(&state, UPDATE_STUCK);
  return ok;
}

void update_close(void) {
  SDL_AtomicSet(&wantStop, 1);
  join_thread();
  SDL_AtomicSet(&wantStop, 0);
}
