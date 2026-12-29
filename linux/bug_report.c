/* Crash and bug reports on the desktop hosts: see bug_report.h and docs/plans/desktop-bug-reports.md. */
#include "bug_report.h"

// Every snprintf here cuts a long path or name on purpose (the buffers are bounded): GCC's guess at it isn't an error.
#if defined(__GNUC__) && !defined(__clang__)
#pragma GCC diagnostic ignored "-Wformat-truncation"
#endif

#include <ctype.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

/* ---- the pure parts ---- */

size_t pd_bug_b64url(const unsigned char *in, size_t n, char *out, size_t cap) {
  static const char A[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";
  size_t need = (n / 3) * 4 + (n % 3 ? n % 3 + 1 : 0);
  if (need + 1 > cap) {
    if (cap)
      out[0] = 0;
    return 0;
  }
  size_t o = 0;
  for (size_t i = 0; i < n; i += 3) {
    uint32_t v = (uint32_t)in[i] << 16;
    if (i + 1 < n)
      v |= (uint32_t)in[i + 1] << 8;
    if (i + 2 < n)
      v |= in[i + 2];
    out[o++] = A[(v >> 18) & 63];
    out[o++] = A[(v >> 12) & 63];
    if (i + 1 < n)
      out[o++] = A[(v >> 6) & 63];
    if (i + 2 < n)
      out[o++] = A[v & 63];
  }
  out[o] = 0;
  return o;
}

static bool code_char(char c) { return strchr("23456789ABCDEFGHJKLMNPQRSTUVWXYZ", c) != NULL && c; }

bool pd_bug_code_from(const char *answer, char out[10]) {
  out[0] = 0;
  for (const char *p = answer ? strstr(answer, "PD-") : NULL; p; p = strstr(p + 1, "PD-")) {
    int i = 0;
    while (i < 6 && code_char(p[3 + i]))
      i++;
    if (i == 6 && !isalnum((unsigned char)p[9])) {
      memcpy(out, p, 9);
      out[9] = 0;
      return true;
    }
  }
  return false;
}

bool pd_bug_secret_line(const char *line) {
  const char *eq = strchr(line, '=');
  size_t n = eq ? (size_t)(eq - line) : strlen(line);
  char key[128];
  if (n >= sizeof key)
    n = sizeof key - 1;
  for (size_t i = 0; i < n; i++)
    key[i] = (char)tolower((unsigned char)line[i]);
  key[n] = 0;
  return strstr(key, "key") || strstr(key, "token") || strstr(key, "password") || strstr(key, "passwd") ||
         strstr(key, "secret");
}

char *pd_bug_redact(const char *text, size_t len, const char *home, const char *user, size_t *outLen) {
  size_t hl = home ? strlen(home) : 0, ul = user ? strlen(user) : 0;
  if (hl < 2)
    hl = 0; // "/" alone would hide every path's start
  if (ul < 3)
    ul = 0; // a short name matches inside ordinary words
  // "<user>" is 6 bytes: a shorter name grows, so room for the worst case.
  size_t cap = len * (ul && ul < 6 ? 6 / ul + 1 : 1) + 1;
  char *out = malloc(cap);
  if (!out)
    return NULL;
  size_t o = 0;
  for (size_t i = 0; i < len;) {
    if (hl && i + hl <= len && !memcmp(text + i, home, hl)) {
      out[o++] = '~';
      i += hl;
    } else if (ul && i + ul <= len && !memcmp(text + i, user, ul)) {
      memcpy(out + o, "<user>", 6);
      o += 6;
      i += ul;
    } else
      out[o++] = text[i++];
  }
  out[o] = 0;
  if (outLen)
    *outLen = o;
  return out;
}

void pd_bug_clean_note(const char *note, char *out, size_t cap) {
  if (!cap)
    return;
  size_t o = 0;
  const unsigned char *p = (const unsigned char *)(note ? note : "");
  for (; *p && o + 1 < cap; p++) {
    unsigned char ch = *p;
    if (ch == '\n' || ch == '\r' || ch == '\t')
      ch = ' ';
    else if (ch < 0x20 || ch == 0x7F)
      continue;
    if (ch == ' ' && (o == 0 || out[o - 1] == ' '))
      continue; // no spaces at the start, none doubled
    out[o++] = (char)ch;
  }
  if (*p) { // cut short: never half a letter
    size_t lead = o;
    while (lead && ((unsigned char)out[lead - 1] & 0xC0) == 0x80)
      lead--;
    if (lead) {
      const unsigned char b = (unsigned char)out[lead - 1];
      const size_t need = b >= 0xF0 ? 4 : b >= 0xE0 ? 3 : b >= 0xC0 ? 2 : 1;
      if (o - (lead - 1) < need)
        o = lead - 1;
    }
  }
  while (o && out[o - 1] == ' ')
    o--;
  out[o] = 0;
}

void pd_bug_json_escape(const char *s, char *out, size_t cap) {
  size_t o = 0;
  for (; s && *s && o + 7 < cap; s++) {
    unsigned char c = (unsigned char)*s;
    if (c == '"' || c == '\\') {
      out[o++] = '\\';
      out[o++] = (char)c;
    } else if (c < 0x20)
      o += (size_t)snprintf(out + o, cap - o, "\\u%04x", c);
    else
      out[o++] = (char)c;
  }
  if (cap)
    out[o < cap ? o : cap - 1] = 0;
}

bool pd_bug_game_from_log(const char *log, char *file, size_t fileCap, char *core, size_t coreCap) {
  static const char TAG[] = "[bug] game: ";
  const char *line = NULL;
  for (const char *p = log; p && (p = strstr(p, TAG)); p += sizeof TAG - 1)
    if (p == log || p[-1] == '\n')
      line = p + sizeof TAG - 1;
  if (!line)
    return false;
  const char *end = strchr(line, '\n');
  size_t n = end ? (size_t)(end - line) : strlen(line);
  if (n && line[n - 1] == '\r')
    n--;
  // The file name can hold ", core " itself: the core is after the last one.
  const char *sep = NULL;
  for (const char *q = line; (q = strstr(q, ", core ")) && q < line + n; q++)
    sep = q;
  size_t fn = sep ? (size_t)(sep - line) : n;
  if (!fn || !fileCap)
    return false;
  snprintf(file, fileCap, "%.*s", (int)fn, line);
  if (coreCap) {
    const char *c = sep ? sep + strlen(", core ") : line + n;
    snprintf(core, coreCap, "%.*s", (int)(line + n - c), c);
  }
  return true;
}

uint32_t pd_bug_crc32(const void *data, size_t n) {
  static uint32_t table[256];
  static bool made;
  if (!made) {
    for (uint32_t i = 0; i < 256; i++) {
      uint32_t c = i;
      for (int k = 0; k < 8; k++)
        c = c & 1 ? 0xEDB88320u ^ (c >> 1) : c >> 1;
      table[i] = c;
    }
    made = true;
  }
  uint32_t c = 0xFFFFFFFFu;
  const unsigned char *p = data;
  for (size_t i = 0; i < n; i++)
    c = table[(c ^ p[i]) & 0xFF] ^ (c >> 8);
  return c ^ 0xFFFFFFFFu;
}

static void put16(unsigned char *b, uint16_t v) { b[0] = (unsigned char)v, b[1] = (unsigned char)(v >> 8); }
static void put32(unsigned char *b, uint32_t v) {
  for (int i = 0; i < 4; i++)
    b[i] = (unsigned char)(v >> (8 * i));
}

/* Midnight 1 Jan 2026 as a DOS date: the files' own times aren't needed, and a fixed one keeps a test's zip the same. */
#define ZIP_DATE ((2026 - 1980) << 9 | 1 << 5 | 1)

bool pd_zip_open(struct pd_zip *z, const char *path) {
  memset(z, 0, sizeof *z);
  z->f = fopen(path, "wb");
  return z->f != NULL;
}

bool pd_zip_add(struct pd_zip *z, const char *name, const void *data, size_t n) {
  if (!z->f || z->failed || z->count >= PD_ZIP_MAX || strlen(name) >= sizeof z->entries[0].name) {
    z->failed = true;
    return false;
  }
  unsigned char h[30];
  uint32_t crc = pd_bug_crc32(data, n);
  size_t nl = strlen(name);
  put32(h, 0x04034b50);
  put16(h + 4, 20);   // version needed
  put16(h + 6, 0);    // flags
  put16(h + 8, 0);    // stored
  put16(h + 10, 0);   // time
  put16(h + 12, ZIP_DATE);
  put32(h + 14, crc);
  put32(h + 18, (uint32_t)n);
  put32(h + 22, (uint32_t)n);
  put16(h + 26, (uint16_t)nl);
  put16(h + 28, 0);
  FILE *f = z->f;
  if (fwrite(h, 1, 30, f) != 30 || fwrite(name, 1, nl, f) != nl || (n && fwrite(data, 1, n, f) != n)) {
    z->failed = true;
    return false;
  }
  struct pd_zip *e = z;
  snprintf(e->entries[z->count].name, sizeof e->entries[0].name, "%s", name);
  e->entries[z->count].crc = crc;
  e->entries[z->count].size = (uint32_t)n;
  e->entries[z->count].at = z->offset;
  z->count++;
  z->offset += 30 + (uint32_t)nl + (uint32_t)n;
  return true;
}

bool pd_zip_close(struct pd_zip *z) {
  FILE *f = z->f;
  if (!f)
    return false;
  bool ok = !z->failed;
  uint32_t start = z->offset, size = 0;
  for (uint32_t i = 0; ok && i < z->count; i++) {
    unsigned char c[46];
    size_t nl = strlen(z->entries[i].name);
    put32(c, 0x02014b50);
    put16(c + 4, 20); // made by
    put16(c + 6, 20); // needed
    put16(c + 8, 0);
    put16(c + 10, 0);
    put16(c + 12, 0);
    put16(c + 14, ZIP_DATE);
    put32(c + 16, z->entries[i].crc);
    put32(c + 20, z->entries[i].size);
    put32(c + 24, z->entries[i].size);
    put16(c + 28, (uint16_t)nl);
    put16(c + 30, 0);
    put16(c + 32, 0);
    put16(c + 34, 0);
    put16(c + 36, 0);
    put32(c + 38, 0);
    put32(c + 42, z->entries[i].at);
    ok = fwrite(c, 1, 46, f) == 46 && fwrite(z->entries[i].name, 1, nl, f) == nl;
    size += 46 + (uint32_t)nl;
  }
  unsigned char e[22];
  put32(e, 0x06054b50);
  put16(e + 4, 0);
  put16(e + 6, 0);
  put16(e + 8, (uint16_t)z->count);
  put16(e + 10, (uint16_t)z->count);
  put32(e + 12, size);
  put32(e + 16, start);
  put16(e + 20, 0);
  ok = ok && fwrite(e, 1, 22, f) == 22;
  ok = fclose(f) == 0 && ok;
  z->f = NULL;
  return ok;
}

#if !defined(PD_SWITCH) && !defined(PD_UWP) && !defined(PD_BUG_PURE)

#include "pd_fs.h"
#include <SDL.h>
#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <signal.h>

#ifdef _WIN32
#define WIN32_LEAN_AND_MEAN
#ifndef NOMINMAX
#define NOMINMAX
#endif
#include <windows.h>
#define PD_PLATFORM "windows"
#else
#include <execinfo.h>
#ifdef __APPLE__
#include <sys/ucontext.h> // the type alone: <ucontext.h> there refuses to compile over its old makecontext calls
#else
#include <ucontext.h>
#endif
#include <poll.h>
#include <spawn.h>
#include <sys/utsname.h>
#include <sys/wait.h>
#include <unistd.h>
#ifdef __APPLE__
#define PD_PLATFORM "macos"
#else
#define PD_PLATFORM "linux"
#endif
extern char **environ;
#endif

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

#define BUG_URL "https://pokedaisy.com/api/bug-reports/v1"
#define SESSIONS_KEPT 6
#define LOG_CAP (1 << 20)          // a session's log stops growing here
#define LOG_TAIL (400 * 1024)      // what of each log goes in a report
#define REPORT_BUDGET (1900 * 1024) // the zip stays under the endpoint's 2 MiB

static char dataDir[PATH_MAX], savesDir[PATH_MAX], logsDir[PATH_MAX], sessionDir[PATH_MAX], prevSession[PATH_MAX];
static char appVersion[64], lastFile[256], lastCore[96], lastCode[16], sdlInfo[4096];
static int appBuild;
static bool crashPending, started;
static SDL_atomic_t state; // enum pd_bug_state
static SDL_atomic_t taken; // the finished state not yet taken
static char sentCode[16];

static bool is_session(const char *name) {
  // yyyy-mm-dd_hh-mm-ss
  if (strlen(name) != 19)
    return false;
  for (int i = 0; i < 19; i++) {
    bool sep = i == 4 || i == 7 || i == 13 || i == 16;
    if (i == 10 ? name[i] != '_' : sep ? name[i] != '-' : !isdigit((unsigned char)name[i]))
      return false;
  }
  return true;
}

static int cmp_desc(const void *a, const void *b) { return strcmp(*(char *const *)b, *(char *const *)a); }

/* The session folders' names, newest first (malloc'd strings in out); how many. */
static int sessions(char **out, int max) {
  int n = 0;
  DIR *d = opendir(logsDir);
  if (!d)
    return 0;
  struct dirent *e;
  while ((e = readdir(d)) && n < max)
    if (is_session(e->d_name))
      out[n++] = strdup(e->d_name);
  closedir(d);
  qsort(out, (size_t)n, sizeof *out, cmp_desc);
  return n;
}

static bool exists(const char *path) {
  FILE *f = fopen(path, "rb");
  if (f)
    fclose(f);
  return f != NULL;
}

static void remove_session(const char *name) {
  static const char *const FILES[] = {"app.log", "crash.txt", "crash.asked"};
  char p[PATH_MAX * 2];
  for (size_t i = 0; i < sizeof FILES / sizeof *FILES; i++) {
    snprintf(p, sizeof p, "%s/%s/%s", logsDir, name, FILES[i]);
    remove(p);
  }
  snprintf(p, sizeof p, "%s/%s", logsDir, name);
#ifdef _WIN32
  _rmdir(p);
#else
  rmdir(p);
#endif
}

/* A file's contents (at most [max] bytes from its end when [tail]), malloc'd and NUL-ended; NULL if unreadable. */
static char *read_file(const char *path, size_t max, bool tail, size_t *len) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return NULL;
  fseek(f, 0, SEEK_END);
  long size = ftell(f);
  if (size < 0)
    size = 0;
  size_t n = (size_t)size > max ? max : (size_t)size;
  fseek(f, tail ? size - (long)n : 0, SEEK_SET);
  char *buf = malloc(n + 1);
  if (buf) {
    n = fread(buf, 1, n, f);
    buf[n] = 0;
    if (len)
      *len = n;
  }
  fclose(f);
  return buf;
}

/* ---- the session's log ---- */

#ifndef _WIN32
static int logFd = -1, consoleFd = -1, pipeRead = -1;
static size_t logWritten;
static SDL_atomic_t logFull;

static int SDLCALL tee_thread(void *unused) {
  (void)unused;
  char buf[4096];
  for (;;) {
    ssize_t n = read(pipeRead, buf, sizeof buf);
    if (n < 0 && errno == EINTR)
      continue;
    if (n <= 0)
      break;
    if (consoleFd >= 0 && write(consoleFd, buf, (size_t)n) < 0) {
      // the terminal went: the log still gets it
    }
    if (logFd >= 0 && logWritten < LOG_CAP) {
      size_t take = (size_t)n;
      if (logWritten + take > LOG_CAP)
        take = LOG_CAP - logWritten;
      if (write(logFd, buf, take) > 0)
        logWritten += take;
      if (logWritten >= LOG_CAP && !SDL_AtomicGet(&logFull)) {
        SDL_AtomicSet(&logFull, 1);
        static const char full[] = "\n[log] 1 MB: the rest of this session isn't kept\n";
        if (write(logFd, full, sizeof full - 1) < 0) {
        }
      }
    }
  }
  return 0;
}

/* stderr into the session's log as well as wherever it went before (a thread copies the pipe it now writes into). */
static void log_start(const char *path) {
  logFd = open(path, O_WRONLY | O_CREAT | O_TRUNC | O_CLOEXEC, 0644);
  int p[2];
  if (logFd < 0 || pipe(p))
    return;
  consoleFd = dup(2);
  fcntl(consoleFd, F_SETFD, FD_CLOEXEC);
  fcntl(p[0], F_SETFD, FD_CLOEXEC);
  pipeRead = p[0];
  if (dup2(p[1], 2) < 0) {
    close(p[0]);
    close(p[1]);
    return;
  }
  close(p[1]);
  setvbuf(stderr, NULL, _IONBF, 0);
  SDL_Thread *t = SDL_CreateThread(tee_thread, "pd-log", NULL);
  if (t)
    SDL_DetachThread(t);
}
#else
static void log_start(const char *path) {
  // The exe has no console: stderr goes to the file alone.
  if (freopen(path, "w", stderr))
    setvbuf(stderr, NULL, _IONBF, 0);
}
#endif

/* ---- the crash note ---- */

static char crashPath[PATH_MAX * 2], crashHead[512];

#ifndef _WIN32
static void w(int fd, const char *s) {
  if (write(fd, s, strlen(s)) < 0) {
  }
}
static void w_hex(int fd, uintptr_t v) {
  char b[2 + 2 * sizeof v + 1];
  int i = (int)sizeof b - 1;
  b[i--] = 0;
  do {
    b[i--] = "0123456789abcdef"[v & 15];
    v >>= 4;
  } while (v && i >= 2);
  b[i--] = 'x';
  b[i] = '0';
  w(fd, b + i);
}

static const char *signal_name(int sig) {
  switch (sig) {
  case SIGSEGV: return "SIGSEGV (a bad memory access)";
  case SIGBUS: return "SIGBUS (a bad memory access)";
  case SIGILL: return "SIGILL (an illegal instruction)";
  case SIGFPE: return "SIGFPE (an arithmetic error)";
  case SIGABRT: return "SIGABRT (aborted)";
  default: return "a signal";
  }
}

/* Where the program was, and for a call through a null pointer who called: backtrace can't step out of address 0, so
 * its stack held this handler and nothing else (a LINK PLAY crash on 1.7.3-beta.1 couldn't be placed). The return
 * address is still on top of the stack (x86_64) or in the link register (arm64). */
static void crash_place(const void *ctx, uintptr_t *pc, uintptr_t *caller) {
  *pc = *caller = 0;
  if (!ctx)
    return;
  const ucontext_t *u = ctx;
#if defined(__linux__) && defined(__x86_64__)
  *pc = (uintptr_t)u->uc_mcontext.gregs[REG_RIP];
  const uintptr_t sp = (uintptr_t)u->uc_mcontext.gregs[REG_RSP];
  if (*pc < 4096 && sp >= 4096 && sp % sizeof sp == 0)
    *caller = *(const uintptr_t *)sp;
#elif defined(__linux__) && defined(__aarch64__)
  *pc = (uintptr_t)u->uc_mcontext.pc;
  *caller = (uintptr_t)u->uc_mcontext.regs[30]; // always there, and recompiled code has no other caller to show
#else
  (void)u;
#endif
}

/* Async-signal-safe only: open, write, read, close, backtrace (loaded at start). */
static void crash_handler(int sig, siginfo_t *info, void *ctx) {
  int fd = open(crashPath, O_WRONLY | O_CREAT | O_TRUNC, 0644);
  if (fd >= 0) {
    w(fd, crashHead);
    w(fd, "signal: ");
    w(fd, signal_name(sig));
    w(fd, "\naddress: ");
    w_hex(fd, (uintptr_t)(info ? info->si_addr : 0));
    // The stack comes last: walking out of a core's recompiled code can fault in here, and what comes after is lost
    // (a 3DS game's SIGBUS on an arm64 handheld left a note with no place in it at all, PD-ZW6BEZ).
    uintptr_t pc, caller;
    crash_place(ctx, &pc, &caller);
    w(fd, "\npc: ");
    w_hex(fd, pc);
    if (caller) {
      w(fd, "\nreturns to: ");
      w_hex(fd, caller);
    }
    w(fd, "\n");
    // The code's mappings, so an address in a core's .so is found from its module's base.
    w(fd, "\n== code mappings (/proc/self/maps, executable)\n");
    int maps = open("/proc/self/maps", O_RDONLY);
    if (maps >= 0) {
      static char buf[8192], line[1024];
      size_t ll = 0;
      ssize_t got;
      while ((got = read(maps, buf, sizeof buf)) > 0)
        for (ssize_t i = 0; i < got; i++) {
          if (ll < sizeof line - 1)
            line[ll++] = buf[i];
          if (buf[i] == '\n') {
            // "start-end perms ...": the third character of the perms is x for code.
            char *sp = memchr(line, ' ', ll);
            if (sp && sp + 4 < line + ll && sp[3] == 'x' && write(fd, line, ll) < 0) {
            }
            ll = 0;
          }
        }
      close(maps);
    }
    w(fd, "\n== stack (module(+offset) [address])\n");
    if (caller) {
      void *from[1] = {(void *)caller};
      w(fd, "called from: ");
      backtrace_symbols_fd(from, 1, fd);
    }
    void *frames[64];
    int n = backtrace(frames, 64);
    backtrace_symbols_fd(frames, n, fd);
    close(fd);
  }
  poll(NULL, 0, 150); // the log's thread still has the last lines to write
  // Then the signal does what it did before: a fault returns into its default action, an abort is raised again. Set it
  // here and not only by SA_RESETHAND: a core's own handler (the 3DS core's recompiler, for its fast memory) may be the
  // one installed and pass an unhandled fault on to this one, and it would then fault again forever.
  signal(sig, SIG_DFL);
  if (sig == SIGABRT) {
    signal(SIGABRT, SIG_DFL);
    raise(SIGABRT);
  }
}

static void crash_handlers(void) {
  void *preload[1];
  backtrace(preload, 1); // libgcc in before a crash needs it
  static char altStack[64 * 1024];
  stack_t ss = {.ss_sp = altStack, .ss_size = sizeof altStack};
  sigaltstack(&ss, NULL);
  struct sigaction sa;
  memset(&sa, 0, sizeof sa);
  sa.sa_sigaction = crash_handler;
  sa.sa_flags = SA_SIGINFO | SA_ONSTACK | SA_RESETHAND;
  sigemptyset(&sa.sa_mask);
  int sigs[] = {SIGSEGV, SIGBUS, SIGILL, SIGFPE, SIGABRT};
  for (size_t i = 0; i < sizeof sigs / sizeof *sigs; i++)
    sigaction(sigs[i], &sa, NULL);
}
#else
static void w_module(HANDLE f, void *addr) {
  char line[MAX_PATH + 64];
  HMODULE mod = NULL;
  char name[MAX_PATH] = "?";
  if (GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT,
                         (LPCSTR)addr, &mod) &&
      mod) {
    GetModuleFileNameA(mod, name, sizeof name);
    const char *base = strrchr(name, '\\');
    snprintf(line, sizeof line, "%s+0x%llx [%p]\n", base ? base + 1 : name,
             (unsigned long long)((char *)addr - (char *)mod), addr);
  } else
    snprintf(line, sizeof line, "? [%p]\n", addr);
  DWORD wrote;
  WriteFile(f, line, (DWORD)strlen(line), &wrote, NULL);
}

/* The crashed thread's own callers: what's on its stack that points into code (a core's recompiled code has no module:
 * "?"). The filter's own stack, below, ends in Windows' dispatcher, so a call to address 0 named nobody (PD-M93LV3). */
static void w_callers(HANDLE f, const CONTEXT *c) {
#if defined(__x86_64__) || defined(_M_X64)
  const char *head = "\n== the crashed code's callers (newest first, some may be old)\n";
  DWORD wrote;
  MEMORY_BASIC_INFORMATION m;
  if (!c || !VirtualQuery((const void *)(uintptr_t)c->Rsp, &m, sizeof m) || m.State != MEM_COMMIT)
    return;
  const DWORD64 *sp = (const DWORD64 *)(uintptr_t)(c->Rsp & ~(DWORD64)7);
  const DWORD64 *end = (const DWORD64 *)((char *)m.BaseAddress + m.RegionSize);
  WriteFile(f, head, (DWORD)strlen(head), &wrote, NULL);
  const DWORD code = PAGE_EXECUTE | PAGE_EXECUTE_READ | PAGE_EXECUTE_READWRITE | PAGE_EXECUTE_WRITECOPY;
  for (int words = 0, found = 0; sp < end && words < 2048 && found < 40; sp++, words++) {
    if (*sp < 0x10000 || !VirtualQuery((const void *)(uintptr_t)*sp, &m, sizeof m) || m.State != MEM_COMMIT ||
        !(m.Protect & code))
      continue;
    w_module(f, (void *)(uintptr_t)*sp);
    found++;
  }
#else
  (void)f;
  (void)c;
#endif
}

static LONG WINAPI crash_filter(EXCEPTION_POINTERS *ep) {
  HANDLE f = CreateFileA(crashPath, GENERIC_WRITE, 0, NULL, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
  if (f != INVALID_HANDLE_VALUE) {
    char text[256];
    DWORD wrote;
    WriteFile(f, crashHead, (DWORD)strlen(crashHead), &wrote, NULL);
    snprintf(text, sizeof text, "exception: 0x%08lx\naddress: ",
             ep && ep->ExceptionRecord ? (unsigned long)ep->ExceptionRecord->ExceptionCode : 0ul);
    WriteFile(f, text, (DWORD)strlen(text), &wrote, NULL);
    w_module(f, ep && ep->ExceptionRecord ? ep->ExceptionRecord->ExceptionAddress : NULL);
    // What it couldn't reach (0 read, 1 write, 8 run), and the registers: enough to see a null or a bad argument.
    if (ep && ep->ExceptionRecord && ep->ExceptionRecord->NumberParameters >= 2) {
      snprintf(text, sizeof text, "access: %llu at %016llx\n", (unsigned long long)ep->ExceptionRecord->ExceptionInformation[0],
               (unsigned long long)ep->ExceptionRecord->ExceptionInformation[1]);
      WriteFile(f, text, (DWORD)strlen(text), &wrote, NULL);
    }
#if defined(__x86_64__) || defined(_M_X64)
    if (ep && ep->ContextRecord) {
      const CONTEXT *c = ep->ContextRecord;
      const struct { const char *name; DWORD64 v; } regs[] = {
          {"rax", c->Rax}, {"rbx", c->Rbx}, {"rcx", c->Rcx}, {"rdx", c->Rdx}, {"rsi", c->Rsi}, {"rdi", c->Rdi},
          {"rbp", c->Rbp}, {"rsp", c->Rsp}, {"r8", c->R8},   {"r9", c->R9},   {"r10", c->R10}, {"r11", c->R11},
          {"r12", c->R12}, {"r13", c->R13}, {"r14", c->R14}, {"r15", c->R15}};
      for (size_t i = 0; i < sizeof regs / sizeof *regs; i++) {
        snprintf(text, sizeof text, "%s=%016llx%s", regs[i].name, (unsigned long long)regs[i].v, i % 4 == 3 ? "\n" : " ");
        WriteFile(f, text, (DWORD)strlen(text), &wrote, NULL);
      }
    }
#endif
    const char *head = "\n== stack (module+offset [address])\n";
    WriteFile(f, head, (DWORD)strlen(head), &wrote, NULL);
    void *frames[64];
    USHORT n = RtlCaptureStackBackTrace(0, 64, frames, NULL);
    for (USHORT i = 0; i < n; i++)
      w_module(f, frames[i]);
    w_callers(f, ep ? ep->ContextRecord : NULL);
    CloseHandle(f);
  }
  Sleep(150); // the log's thread still has the last lines to write
  return EXCEPTION_CONTINUE_SEARCH;
}

static void crash_handlers(void) { SetUnhandledExceptionFilter(crash_filter); }
#endif

/* ---- start ---- */

void pd_bug_init(const char *dir, const char *saves, const char *version, int build) {
  if (started)
    return;
  started = true;
  snprintf(dataDir, sizeof dataDir, "%s", dir);
  snprintf(savesDir, sizeof savesDir, "%s", saves ? saves : dir);
  snprintf(appVersion, sizeof appVersion, "%s", version ? version : "dev");
  appBuild = build;
  snprintf(logsDir, sizeof logsDir, "%s/logs", dataDir);
  pd_mkdir(logsDir);
  // The newest older sessions stay (one less than kept: this one is the last); the one before this tells of a crash.
  char *names[256];
  int n = sessions(names, 256);
  for (int i = 0; i < n; i++) {
    if (i == 0) {
      snprintf(prevSession, sizeof prevSession, "%s/%s", logsDir, names[0]);
      char p[PATH_MAX * 2], asked[PATH_MAX * 2];
      snprintf(p, sizeof p, "%s/crash.txt", prevSession);
      snprintf(asked, sizeof asked, "%s/crash.asked", prevSession);
      crashPending = exists(p) && !exists(asked);
    }
    if (i >= SESSIONS_KEPT - 1)
      remove_session(names[i]);
    free(names[i]);
  }
  time_t now = time(NULL);
  struct tm tm = *localtime(&now);
  char stamp[32];
  strftime(stamp, sizeof stamp, "%Y-%m-%d_%H-%M-%S", &tm);
  snprintf(sessionDir, sizeof sessionDir, "%s/%s", logsDir, stamp);
  pd_mkdir(sessionDir);
  char logPath[PATH_MAX * 2];
  snprintf(logPath, sizeof logPath, "%s/app.log", sessionDir);
  snprintf(crashPath, sizeof crashPath, "%s/crash.txt", sessionDir);
  snprintf(crashHead, sizeof crashHead, "PokeDaisy %s (build %d, %s) crashed\n", appVersion, appBuild, PD_PLATFORM);
  if (!getenv("POCKET_NO_LOG_FILE"))
    log_start(logPath);
  crash_handlers();
  char when[32];
  strftime(when, sizeof when, "%Y-%m-%d %H:%M:%S", &tm);
  fprintf(stderr, "PokeDaisy %s (build %d, %s), started %s\n", appVersion, appBuild, PD_PLATFORM, when);
  if (crashPending)
    fprintf(stderr, "[bug] the last session crashed (%s/crash.txt)\n", prevSession);
}

void pd_bug_before_exec(void) {
#ifndef _WIN32
  if (consoleFd >= 0)
    dup2(consoleFd, 2);
#endif
}

bool pd_bug_available(void) { return started; }
bool pd_bug_crash_pending(void) { return crashPending; }

void pd_bug_crash_asked(void) {
  if (!crashPending)
    return;
  crashPending = false;
  char p[PATH_MAX * 2];
  snprintf(p, sizeof p, "%s/crash.asked", prevSession);
  FILE *f = fopen(p, "w");
  if (f)
    fclose(f);
}

void pd_bug_note_game(const char *file, const char *core) {
  const char *slash = file ? strrchr(file, '/') : NULL, *back = file ? strrchr(file, '\\') : NULL;
  if (back && (!slash || back > slash))
    slash = back;
  snprintf(lastFile, sizeof lastFile, "%s", file ? (slash ? slash + 1 : file) : "");
  snprintf(lastCore, sizeof lastCore, "%s", core ? core : "");
  fprintf(stderr, "[bug] game: %s, core %s\n", lastFile, lastCore);
}

const char *pd_bug_last_code(void) { return lastCode; }
bool pd_bug_sending(void) { return SDL_AtomicGet(&state) == PD_BUG_SENDING; }

/* ---- the report ---- */

struct text {
  char *s;
  size_t n, cap;
};

static void add(struct text *t, const char *fmt, ...) __attribute__((format(printf, 2, 3)));
static void add(struct text *t, const char *fmt, ...) {
  va_list ap;
  for (;;) {
    size_t room = t->cap - t->n;
    va_start(ap, fmt);
    int k = t->s ? vsnprintf(t->s + t->n, room, fmt, ap) : -1;
    va_end(ap);
    if (t->s && k >= 0 && (size_t)k < room) {
      t->n += (size_t)k;
      return;
    }
    size_t want = t->cap ? t->cap * 2 : 8192;
    while (k >= 0 && want < t->n + (size_t)k + 1)
      want *= 2;
    char *grown = realloc(t->s, want);
    if (!grown)
      return;
    t->s = grown;
    t->cap = want;
  }
}

#ifndef _WIN32
/* The first line of a small file (sysfs, os-release's PRETTY_NAME), trimmed. */
static void first_line(const char *path, const char *key, char *out, size_t cap) {
  out[0] = 0;
  FILE *f = fopen(path, "r");
  if (!f)
    return;
  char line[512];
  while (fgets(line, sizeof line, f)) {
    char *v = line;
    if (key) {
      if (strncmp(line, key, strlen(key)))
        continue;
      v = line + strlen(key);
    }
    v[strcspn(v, "\r\n")] = 0;
    if (*v == '"') {
      v++;
      char *q = strrchr(v, '"');
      if (q)
        *q = 0;
    }
    while (*v == ' ' || *v == '\t' || *v == ':')
      v++;
    snprintf(out, cap, "%s", v);
    break;
  }
  fclose(f);
}

#endif

static void device_os(char *device, size_t dcap, char *os, size_t ocap, struct text *t) {
#ifdef _WIN32
  char maker[128] = "", product[128] = "", cpu[160] = "";
  DWORD n = sizeof maker;
  RegGetValueA(HKEY_LOCAL_MACHINE, "HARDWARE\\DESCRIPTION\\System\\BIOS", "SystemManufacturer", RRF_RT_REG_SZ, NULL, maker, &n);
  n = sizeof product;
  RegGetValueA(HKEY_LOCAL_MACHINE, "HARDWARE\\DESCRIPTION\\System\\BIOS", "SystemProductName", RRF_RT_REG_SZ, NULL, product, &n);
  n = sizeof cpu;
  RegGetValueA(HKEY_LOCAL_MACHINE, "HARDWARE\\DESCRIPTION\\System\\CentralProcessor\\0", "ProcessorNameString",
               RRF_RT_REG_SZ, NULL, cpu, &n);
  snprintf(device, dcap, "%s %s", maker, product);
  // RtlGetVersion: GetVersionEx answers with the manifest's version, not the system's.
  typedef LONG(WINAPI * rtl_get_version)(OSVERSIONINFOW *);
  OSVERSIONINFOW v = {.dwOSVersionInfoSize = sizeof v};
  rtl_get_version get = (rtl_get_version)(void *)GetProcAddress(GetModuleHandleA("ntdll.dll"), "RtlGetVersion");
  if (get && !get(&v))
    snprintf(os, ocap, "Windows %lu.%lu build %lu", v.dwMajorVersion, v.dwMinorVersion, v.dwBuildNumber);
  else
    snprintf(os, ocap, "Windows");
  MEMORYSTATUSEX mem = {.dwLength = sizeof mem};
  GlobalMemoryStatusEx(&mem);
  SYSTEM_INFO si;
  GetNativeSystemInfo(&si);
  add(t, "device        %s\nos            %s\ncpu           %s (%lu threads)\nmemory        %.1f GB\n", device, os, cpu,
      (unsigned long)si.dwNumberOfProcessors, mem.ullTotalPhys / 1073741824.0);
#else
  char vendor[128], product[128], model[160], cpu[160], mem[64];
  first_line("/sys/class/dmi/id/sys_vendor", NULL, vendor, sizeof vendor);
  first_line("/sys/class/dmi/id/product_name", NULL, product, sizeof product);
  first_line("/proc/device-tree/model", NULL, model, sizeof model); // the ARM handhelds
  if (vendor[0] || product[0])
    snprintf(device, dcap, "%s %s", vendor, product);
  else
    snprintf(device, dcap, "%s", model);
  first_line("/etc/os-release", "PRETTY_NAME=", os, ocap);
  first_line("/proc/cpuinfo", "model name", cpu, sizeof cpu);
  if (!cpu[0])
    first_line("/proc/cpuinfo", "Hardware", cpu, sizeof cpu);
  first_line("/proc/meminfo", "MemTotal", mem, sizeof mem);
  struct utsname u;
  if (uname(&u))
    memset(&u, 0, sizeof u);
  add(t, "device        %s\nos            %s\nkernel        %s %s %s\ncpu           %s (%ld threads)\nmemory        %s\n",
      device, os, u.sysname, u.release, u.machine, cpu, sysconf(_SC_NPROCESSORS_ONLN), mem);
#endif
}

static void add_settings(struct text *t, const char *title, const char *path) {
  size_t n = 0;
  char *s = read_file(path, 64 * 1024, false, &n);
  add(t, "\n-- %s\n", title);
  if (!s) {
    add(t, "(none)\n");
    return;
  }
  for (char *line = strtok(s, "\n"); line; line = strtok(NULL, "\n")) {
    line[strcspn(line, "\r")] = 0;
    if (pd_bug_secret_line(line))
      continue;
    add(t, "%s\n", line);
  }
  free(s);
}

static const char *home_dir(void) {
#ifdef _WIN32
  const char *h = getenv("USERPROFILE");
#else
  const char *h = getenv("HOME");
#endif
  return h && strlen(h) > 1 ? h : NULL;
}

static const char *user_name(void) {
#ifdef _WIN32
  return getenv("USERNAME");
#else
  return getenv("USER");
#endif
}

/* The player's words for the report being sent (pd_bug_send_note): set before its thread starts, read by it alone. */
static char sendNote[PD_BUG_NOTE_MAX];

/* The report's zip, DATA/logs/report.zip; the meta header's fields into meta. */
static bool make_report(bool crash, const char *zipPath, char *meta, size_t mcap) {
  struct text t = {0};
  char device[300] = "", os[160] = "", made[32];
  time_t now = time(NULL);
  strftime(made, sizeof made, "%Y-%m-%d %H:%M:%S", localtime(&now));
  add(&t, "PokeDaisy bug report\napp: %s (build %d, %s)\nmade: %s\nwhat: %s\n", appVersion, appBuild, PD_PLATFORM, made,
      crash ? "crash" : "other");
  if (sendNote[0]) // what the player typed, under the same title as the app's (BugReport.text)
    add(&t, "\n== The player's words\n%s\n", sendNote);
  add(&t, "\n== Device\n");
  device_os(device, sizeof device, os, sizeof os, &t);
  add(&t, "%s", sdlInfo);
  // A crash report goes out from the session after the crash: the game is the crashed session's, from its own log.
  char crashFile[256] = "", crashCore[96] = "";
  if (crash && prevSession[0]) {
    char p[PATH_MAX * 2];
    size_t n;
    snprintf(p, sizeof p, "%s/app.log", prevSession);
    // Its end (the last game it started), else its start (a log longer than that, full of a core's messages).
    for (int tail = 1; tail >= 0 && !crashFile[0]; tail--) {
      char *s = read_file(p, LOG_TAIL, tail, &n);
      if (s)
        pd_bug_game_from_log(s, crashFile, sizeof crashFile, crashCore, sizeof crashCore);
      free(s);
    }
  }
  add(&t, "\n== Game\n");
  if (crashFile[0])
    add(&t, "crashed in    %s\ncore          %s\n", crashFile, crashCore);
  add(&t, "last          %s\ncore          %s\n", lastFile[0] ? lastFile : "(none this session)", lastCore[0] ? lastCore : "");
  add(&t, "\n== Settings\n");
  char p[PATH_MAX * 2];
  snprintf(p, sizeof p, "%s/host.ini", dataDir);
  add_settings(&t, "host.ini", p);
  snprintf(p, sizeof p, "%s/pokedaisy/settings.ini", savesDir);
  add_settings(&t, "settings.ini", p);

  const char *home = home_dir(), *user = user_name();
  struct pd_zip z;
  if (!pd_zip_open(&z, zipPath)) {
    free(t.s);
    return false;
  }
  size_t rl = 0;
  char *report = pd_bug_redact(t.s ? t.s : "", t.n, home, user, &rl);
  free(t.s);
  pd_zip_add(&z, "report.txt", report ? report : "", report ? rl : 0);
  size_t total = rl + 200;
  free(report);
  // The sessions' logs, newest first (this one first), each its last LOG_TAIL bytes, while they fit.
  char *names[SESSIONS_KEPT + 4];
  int n = sessions(names, SESSIONS_KEPT + 4);
  for (int i = 0; i < n; i++) {
    static const char *const FILES[] = {"crash.txt", "app.log"};
    for (int k = 0; k < 2; k++) {
      snprintf(p, sizeof p, "%s/%s/%s", logsDir, names[i], FILES[k]);
      size_t len = 0;
      char *s = read_file(p, LOG_TAIL, true, &len);
      if (!s)
        continue;
      size_t red = 0;
      char *r = pd_bug_redact(s, len, home, user, &red);
      free(s);
      if (r && total + red + 120 <= REPORT_BUDGET) {
        char name[96];
        snprintf(name, sizeof name, "logs/%s/%s", names[i], FILES[k]);
        if (pd_zip_add(&z, name, r, red))
          total += red + 120;
      }
      free(r);
    }
    free(names[i]);
  }
  bool ok = pd_zip_close(&z);

  char dev[200], osj[200], app[96], game[300], core[120], json[1400];
  pd_bug_json_escape(device, dev, sizeof dev);
  pd_bug_json_escape(os, osj, sizeof osj);
  pd_bug_json_escape(appVersion, app, sizeof app);
  pd_bug_json_escape(crashFile[0] ? crashFile : lastFile, game, sizeof game);
  pd_bug_json_escape(crashFile[0] ? crashCore : lastCore, core, sizeof core);
  snprintf(json, sizeof json,
           "{\"v\":1,\"platform\":\"%s\",\"kind\":\"%s\",\"build\":%d,\"app\":\"%s\",\"device\":\"%s\",\"os\":\"%s\","
           "\"game\":\"%s\",\"core\":\"%s\"}",
           PD_PLATFORM, crash ? "crash" : "other", appBuild, app, dev, osj, game, core);
  pd_bug_b64url((const unsigned char *)json, strlen(json), meta, mcap);
  return ok;
}

/* ---- the upload: the system's curl ---- */

/* curl's answer (its body, then a line with the HTTP status) into out; -1 when curl couldn't start, else its exit code. */
static int curl_post(const char *url, const char *zipPath, const char *meta, char *out, size_t cap) {
  char header[3000], data[PATH_MAX + 8];
  snprintf(header, sizeof header, "X-PokeDaisy-Meta: %s", meta);
  snprintf(data, sizeof data, "@%s", zipPath);
  out[0] = 0;
#ifdef _WIN32
  char exe[MAX_PATH];
  GetSystemDirectoryA(exe, sizeof exe);
  strncat(exe, "\\curl.exe", sizeof exe - strlen(exe) - 1);
  if (GetFileAttributesA(exe) == INVALID_FILE_ATTRIBUTES)
    return -1;
  char cmd[8192];
  snprintf(cmd, sizeof cmd,
           "\"%s\" -sS --max-time 60 -X POST -H \"Content-Type: application/zip\" -H \"%s\" --data-binary \"%s\" -w "
           "\"\\n%%{http_code}\" \"%s\"",
           exe, header, data, url);
  SECURITY_ATTRIBUTES sa = {sizeof sa, NULL, TRUE};
  HANDLE rd, wr;
  if (!CreatePipe(&rd, &wr, &sa, 0))
    return -1;
  SetHandleInformation(rd, HANDLE_FLAG_INHERIT, 0);
  STARTUPINFOA si = {.cb = sizeof si, .dwFlags = STARTF_USESTDHANDLES, .hStdOutput = wr, .hStdError = wr};
  PROCESS_INFORMATION pi;
  if (!CreateProcessA(NULL, cmd, NULL, NULL, TRUE, CREATE_NO_WINDOW, NULL, NULL, &si, &pi)) {
    CloseHandle(rd);
    CloseHandle(wr);
    return -1;
  }
  CloseHandle(wr);
  size_t len = 0;
  DWORD got;
  while (len + 1 < cap && ReadFile(rd, out + len, (DWORD)(cap - len - 1), &got, NULL) && got)
    len += got;
  out[len] = 0;
  CloseHandle(rd);
  WaitForSingleObject(pi.hProcess, 90000);
  DWORD code = 255;
  GetExitCodeProcess(pi.hProcess, &code);
  CloseHandle(pi.hProcess);
  CloseHandle(pi.hThread);
  return (int)code;
#else
  int fd[2];
  if (pipe(fd))
    return -1;
  fcntl(fd[0], F_SETFD, FD_CLOEXEC);
  posix_spawn_file_actions_t fa;
  posix_spawn_file_actions_init(&fa);
  posix_spawn_file_actions_adddup2(&fa, fd[1], 1);
  posix_spawn_file_actions_adddup2(&fa, fd[1], 2);
  posix_spawn_file_actions_addclose(&fa, fd[1]);
  const char *argv[] = {"curl", "-sS", "--max-time", "60", "-X", "POST", "-H", "Content-Type: application/zip", "-H",
                        header, "--data-binary", data, "-w", "\n%{http_code}", url, NULL};
  pid_t pid;
  int err = posix_spawnp(&pid, "curl", &fa, NULL, (char *const *)argv, environ);
  posix_spawn_file_actions_destroy(&fa);
  close(fd[1]);
  if (err) {
    close(fd[0]);
    return -1;
  }
  size_t len = 0;
  for (;;) {
    ssize_t got = read(fd[0], out + len, cap - len - 1);
    if (got < 0 && errno == EINTR)
      continue;
    if (got <= 0)
      break;
    len += (size_t)got;
    if (len + 1 >= cap)
      break;
  }
  out[len] = 0;
  close(fd[0]);
  int status = 0;
  while (waitpid(pid, &status, 0) < 0 && errno == EINTR)
    ;
  // 127: the shell's "not found" when curl is a wrapper script without its program.
  return WIFEXITED(status) ? WEXITSTATUS(status) : 255;
#endif
}

/* A test's own endpoint (POCKET_BUG_URL), only on this machine. */
static const char *bug_url(void) {
  const char *u = getenv("POCKET_BUG_URL");
  if (u && (!strncmp(u, "http://127.0.0.1:", 17) || !strncmp(u, "http://localhost:", 17)))
    return u;
  return BUG_URL;
}

static int SDLCALL send_thread(void *arg) {
  bool crash = arg != NULL;
  char zipPath[PATH_MAX * 2], meta[2900], answer[4096];
  snprintf(zipPath, sizeof zipPath, "%s/report.zip", logsDir);
  enum pd_bug_state result = PD_BUG_FAILED;
  if (make_report(crash, zipPath, meta, sizeof meta)) {
    int rc = curl_post(bug_url(), zipPath, meta, answer, sizeof answer);
    const char *last = strrchr(answer, '\n');
    int http = last ? atoi(last + 1) : 0;
    char code[10];
    if (rc < 0 || rc == 127)
      result = PD_BUG_NO_CURL;
    else if (rc == 0 && http == 201 && pd_bug_code_from(answer, code)) {
      snprintf(sentCode, sizeof sentCode, "%s", code);
      result = PD_BUG_SENT;
      remove(zipPath); // sent: the report is the server's now
      char p[PATH_MAX * 2];
      snprintf(p, sizeof p, "%s/reports.txt", logsDir);
      FILE *f = fopen(p, "a");
      if (f) {
        char when[32];
        time_t now = time(NULL);
        strftime(when, sizeof when, "%Y-%m-%d %H:%M", localtime(&now));
        fprintf(f, "%s  %s  %s\n", when, code, crash ? "crash" : "other");
        fclose(f);
      }
    }
    fprintf(stderr, "[bug] report: curl %d, HTTP %d, %s\n", rc, http,
            result == PD_BUG_SENT ? sentCode : result == PD_BUG_NO_CURL ? "no curl" : "not sent");
  } else
    fprintf(stderr, "[bug] report: couldn't write %s\n", zipPath);
  SDL_AtomicSet(&taken, (int)result);
  SDL_AtomicSet(&state, (int)result);
  return 0;
}

/* SDL's view of the screens and controllers: read on the UI thread (send's caller). */
static void sdl_info(void) {
  struct text t = {0};
  const char *driver = SDL_GetCurrentVideoDriver();
  add(&t, "video driver  %s\n", driver ? driver : "(none)");
  const char *sound = SDL_GetCurrentAudioDriver();
  int outputs = sound ? SDL_GetNumAudioDevices(0) : 0;
  add(&t, "audio driver  %s, %d outputs\n", sound ? sound : "(none)", outputs);
  for (int i = 0; i < outputs && i < 6; i++) {
    const char *name = SDL_GetAudioDeviceName(i, 0);
    add(&t, "output %d      %s\n", i, name ? name : "?");
  }
  int displays = SDL_GetNumVideoDisplays();
  for (int i = 0; i < displays && i < 4; i++) {
    SDL_DisplayMode m;
    if (!SDL_GetCurrentDisplayMode(i, &m))
      add(&t, "display %d     %s: %dx%d @ %d Hz\n", i, SDL_GetDisplayName(i) ? SDL_GetDisplayName(i) : "", m.w, m.h,
          m.refresh_rate);
  }
  int pads = SDL_NumJoysticks();
  for (int i = 0; i < pads && i < 6; i++) {
    const char *name = SDL_JoystickNameForIndex(i);
    add(&t, "controller    %s%s\n", name ? name : "?", SDL_IsGameController(i) ? "" : " (no mapping)");
  }
  if (!pads)
    add(&t, "controller    (none)\n");
  snprintf(sdlInfo, sizeof sdlInfo, "%s", t.s ? t.s : "");
  free(t.s);
}

void pd_bug_send(bool crash) { pd_bug_send_note(crash, NULL); }

void pd_bug_send_note(bool crash, const char *note) {
  if (!started || SDL_AtomicGet(&state) == PD_BUG_SENDING)
    return;
  pd_bug_clean_note(note, sendNote, sizeof sendNote);
  sdl_info();
  fprintf(stderr, "[bug] sending a report (%s)\n", crash ? "crash" : "other");
  SDL_AtomicSet(&taken, PD_BUG_IDLE);
  SDL_AtomicSet(&state, PD_BUG_SENDING);
  SDL_Thread *t = SDL_CreateThread(send_thread, "pd-bug-report", crash ? (void *)1 : NULL);
  if (t)
    SDL_DetachThread(t);
  else
    SDL_AtomicSet(&state, PD_BUG_FAILED), SDL_AtomicSet(&taken, PD_BUG_FAILED);
}

enum pd_bug_state pd_bug_take(char *code, size_t len) {
  if (len)
    code[0] = 0;
  int s = SDL_AtomicGet(&state);
  if (s == PD_BUG_SENDING)
    return PD_BUG_SENDING;
  int done = SDL_AtomicGet(&taken);
  if (done == PD_BUG_IDLE || !SDL_AtomicCAS(&taken, done, PD_BUG_IDLE))
    return PD_BUG_IDLE;
  SDL_AtomicSet(&state, PD_BUG_IDLE);
  if (done == PD_BUG_SENT) {
    snprintf(lastCode, sizeof lastCode, "%s", sentCode);
    if (len)
      snprintf(code, len, "%s", sentCode);
  }
  return (enum pd_bug_state)done;
}

#endif
