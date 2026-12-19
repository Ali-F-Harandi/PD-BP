// DISCORD STATUS (discord.h): Discord's local IPC. Frames are a little-endian opcode and length, then JSON: HANDSHAKE (0)
// with the application's id, then FRAME (1)s with SET_ACTIVITY commands; CLOSE (2) ends it, a PING (3) is answered PONG (4).
#include "discord.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#ifdef _WIN32
#include <windows.h>
#else
#include <errno.h>
#include <fcntl.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>
#endif

enum { OP_HANDSHAKE, OP_FRAME, OP_CLOSE, OP_PING, OP_PONG };
#define RETRY_MS 15000u // looking for Discord again
#define SEND_MS 5000u   // between two statuses: Discord takes five in twenty seconds
#define ANSWER_MS 10000u // a handshake nobody answered: another program's pipe, or a Discord still starting
#define FRAME_MAX 4096

static struct {
  bool on;
  bool open, ready; // connected; Discord answered the handshake
  uint32_t nextTry, openedAt, nextSend;
  bool tried, sent; // nextTry / nextSend hold a time
  char game[128], place[96];
  int64_t since;
  bool dirty;   // the status Discord shows isn't this one
  bool showing; // Discord shows one of ours
  unsigned nonce;
  unsigned char in[FRAME_MAX + 8];
  size_t inLen;
  size_t skip; // what's left of a message too long to keep
#ifdef _WIN32
  HANDLE pipe;
#else
  int fd;
#endif
} dc;

static const char *app_id(void) {
  const char *e = getenv("POCKET_DISCORD_APP_ID");
  const char *id = e && *e ? e : PD_DISCORD_APP_ID;
  for (const char *p = id; *p; p++)
    if (*p < '0' || *p > '9')
      return "";
  return id;
}
bool discord_available(void) { return app_id()[0] != 0; }

/* ---- the socket / pipe ---- */
static void io_close(void) {
  if (!dc.open)
    return;
#ifdef _WIN32
  CloseHandle(dc.pipe);
#else
  close(dc.fd);
#endif
  dc.open = dc.ready = false;
  dc.inLen = dc.skip = 0;
  dc.showing = false; // Discord takes the status away with the connection
  dc.dirty = dc.since != 0;
}
#ifdef _WIN32
static bool io_open(void) {
  for (int i = 0; i < 10; i++) {
    char name[64];
    snprintf(name, sizeof name, "\\\\.\\pipe\\discord-ipc-%d", i);
    HANDLE h = CreateFileA(name, GENERIC_READ | GENERIC_WRITE, 0, NULL, OPEN_EXISTING, 0, NULL);
    if (h == INVALID_HANDLE_VALUE)
      continue;
    dc.pipe = h;
    return true;
  }
  return false;
}
static int io_read(void *out, int n) { // bytes read, 0 = nothing now, -1 = closed
  DWORD have = 0, got = 0;
  if (!PeekNamedPipe(dc.pipe, NULL, 0, NULL, &have, NULL))
    return -1;
  if (!have)
    return 0;
  if (!ReadFile(dc.pipe, out, have < (DWORD)n ? have : (DWORD)n, &got, NULL))
    return -1;
  return (int)got;
}
static bool io_write(const void *data, int n) {
  DWORD did = 0;
  return WriteFile(dc.pipe, data, (DWORD)n, &did, NULL) && did == (DWORD)n;
}
#else
static bool connect_at(const char *path) {
  struct sockaddr_un a;
  if (strlen(path) >= sizeof a.sun_path)
    return false;
  memset(&a, 0, sizeof a);
  a.sun_family = AF_UNIX;
  strcpy(a.sun_path, path);
  int fd = socket(AF_UNIX, SOCK_STREAM, 0);
  if (fd < 0)
    return false;
  fcntl(fd, F_SETFD, FD_CLOEXEC);
  fcntl(fd, F_SETFL, fcntl(fd, F_GETFL, 0) | O_NONBLOCK); // a local connect is done or refused at once
#ifdef SO_NOSIGPIPE
  int one = 1;
  setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, &one, sizeof one);
#endif
  if (connect(fd, (struct sockaddr *)&a, sizeof a) == 0) {
    dc.fd = fd;
    return true;
  }
  close(fd);
  return false;
}
static bool io_open(void) {
  // Where Discord keeps it: the session's runtime folder (the temporary one on a Mac), and inside it the folders of the
  // Flatpak (the Steam Deck's) and Snap ones.
  static const char *const VARS[] = {"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP", NULL};
  static const char *const SUBS[] = {"", "app/com.discordapp.Discord/", "app/com.discordapp.DiscordCanary/",
                                     "app/dev.vencord.Vesktop/", "snap.discord/", "snap.discord-canary/"};
  for (int v = 0; v < (int)(sizeof VARS / sizeof *VARS); v++) {
    const char *dir = VARS[v] ? getenv(VARS[v]) : "/tmp";
    if (!dir || !*dir)
      continue;
    const bool slash = dir[strlen(dir) - 1] == '/';
    for (int s = 0; s < (int)(sizeof SUBS / sizeof *SUBS); s++)
      for (int i = 0; i < 10; i++) {
        char path[512];
        snprintf(path, sizeof path, "%s%s%sdiscord-ipc-%d", dir, slash ? "" : "/", SUBS[s], i);
        if (connect_at(path))
          return true;
      }
  }
  return false;
}
static int io_read(void *out, int n) {
  const ssize_t got = recv(dc.fd, out, (size_t)n, 0);
  if (got > 0)
    return (int)got;
  return got < 0 && (errno == EAGAIN || errno == EWOULDBLOCK || errno == EINTR) ? 0 : -1;
}
static bool io_write(const void *data, int n) {
#ifdef MSG_NOSIGNAL
  return send(dc.fd, data, (size_t)n, MSG_NOSIGNAL) == n;
#else
  return send(dc.fd, data, (size_t)n, 0) == n;
#endif
}
#endif

/* ---- messages ---- */
static void put32(unsigned char *p, uint32_t v) {
  p[0] = (unsigned char)v, p[1] = (unsigned char)(v >> 8), p[2] = (unsigned char)(v >> 16), p[3] = (unsigned char)(v >> 24);
}
static uint32_t get32(const unsigned char *p) {
  return p[0] | (uint32_t)p[1] << 8 | (uint32_t)p[2] << 16 | (uint32_t)p[3] << 24;
}
static bool message(uint32_t op, const char *json, size_t n) {
  unsigned char buf[FRAME_MAX + 8];
  if (n > FRAME_MAX)
    return false;
  put32(buf, op);
  put32(buf + 4, (uint32_t)n);
  memcpy(buf + 8, json, n);
  if (io_write(buf, (int)n + 8))
    return true;
  io_close(); // a half-written message can't be finished: a new connection
  return false;
}
/* [text] as a JSON string's inside, whole UTF-8 characters only, at most [max] of them (Discord's field limit is 128);
 * Discord wants at least two characters, so a single one is padded with a space. */
static void quoted(char *out, size_t size, const char *text, int max) {
  size_t n = 0;
  int chars = 0;
  for (const unsigned char *p = (const unsigned char *)text; *p && chars < max;) {
    const int len = *p < 0x80 ? 1 : *p >= 0xF0 ? 4 : *p >= 0xE0 ? 3 : *p >= 0xC0 ? 2 : 0;
    bool whole = len > 0;
    for (int i = 1; i < len && whole; i++)
      whole = (p[i] & 0xC0) == 0x80;
    if (!whole || *p < 0x20) { // a control character, or a byte that isn't UTF-8
      p++;
      continue;
    }
    if (n + (size_t)len + 2 >= size)
      break;
    if (*p == '"' || *p == '\\')
      out[n++] = '\\';
    memcpy(out + n, p, (size_t)len);
    n += (size_t)len;
    p += len;
    chars++;
  }
  if (chars == 1 && n + 1 < size)
    out[n++] = ' ';
  out[n] = 0;
}
int discord_activity_json(char *out, size_t size, const char *game, const char *place, int64_t since, int pid, unsigned nonce) {
  if (!since) // no activity: the status goes
    return snprintf(out, size, "{\"cmd\":\"SET_ACTIVITY\",\"args\":{\"pid\":%d},\"nonce\":\"%u\"}", pid, nonce);
  char name[300], at[300], lines[700] = "";
  quoted(name, sizeof name, game ? game : "", 100);
  quoted(at, sizeof at, place ? place : "", 60);
  if (*name)
    snprintf(lines, sizeof lines, "\"details\":\"%s\",%s%s%s", name, *at ? "\"state\":\"" : "", at, *at ? "\"," : "");
  // The flower on our own site (Discord fetches it): never a game's picture.
  return snprintf(out, size,
                  "{\"cmd\":\"SET_ACTIVITY\",\"args\":{\"pid\":%d,\"activity\":{%s\"timestamps\":{\"start\":%lld},"
                  "\"assets\":{\"large_image\":\"https://pokedaisy.com/app-icon.png\",\"large_text\":\"PokeDaisy\"}}},"
                  "\"nonce\":\"%u\"}",
                  pid, lines, (long long)since, nonce);
}

static int own_pid(void) {
#ifdef _WIN32
  return (int)GetCurrentProcessId();
#else
  return (int)getpid();
#endif
}

/* What Discord sent: its answer to the handshake, a ping, a goodbye. The rest (the status' echo) isn't needed. */
static void take(uint32_t op, const char *json, size_t n) {
  if (op == OP_PING)
    message(OP_PONG, json, n);
  else if (op == OP_CLOSE) {
    fprintf(stderr, "discord: closed (%.*s)\n", (int)(n > 120 ? 120 : n), json);
    io_close();
  } else if (op == OP_FRAME && !dc.ready) {
    dc.ready = true;
    dc.dirty = dc.since != 0;
    fprintf(stderr, "discord: connected\n");
  }
}
static void receive(void) {
  for (int turn = 0; dc.open && turn < 8; turn++) {
    unsigned char tmp[1024];
    const int got = io_read(tmp, sizeof tmp);
    if (got < 0) {
      io_close();
      return;
    }
    if (!got)
      return;
    for (int i = 0; i < got && dc.open; i++) {
      if (dc.skip) {
        dc.skip--;
        continue;
      }
      dc.in[dc.inLen++] = tmp[i];
      if (dc.inLen < 8)
        continue;
      const uint32_t n = get32(dc.in + 4);
      if (n > FRAME_MAX) { // longer than anything we look at: an answer all the same
        const uint32_t op = get32(dc.in);
        dc.skip = n;
        dc.inLen = 0;
        take(op == OP_PING ? OP_FRAME : op, "", 0);
      } else if (dc.inLen == 8 + (size_t)n) {
        const uint32_t op = get32(dc.in);
        dc.inLen = 0;
        take(op, (const char *)dc.in + 8, n);
      }
    }
  }
}

void discord_enable(bool on) {
  if (dc.on == on)
    return;
  dc.on = on;
  dc.tried = false;
  if (!on)
    io_close();
}
void discord_playing(const char *game, const char *place, int64_t since) {
  if (!game)
    game = "";
  if (!place || !*game)
    place = "";
  if (since == dc.since && !strncmp(game, dc.game, sizeof dc.game - 1) && !strncmp(place, dc.place, sizeof dc.place - 1))
    return;
  snprintf(dc.game, sizeof dc.game, "%s", game);
  snprintf(dc.place, sizeof dc.place, "%s", place);
  dc.since = since;
  dc.dirty = true;
}
void discord_tick(uint32_t now) {
  if (!dc.on || !discord_available())
    return;
  if (!dc.open) {
    if (!dc.since || (dc.tried && (int32_t)(now - dc.nextTry) < 0)) // nothing to show: no need to look for Discord
      return;
    dc.tried = true;
    dc.nextTry = now + RETRY_MS;
    if (!io_open())
      return;
    dc.open = true;
    dc.openedAt = now;
    char hello[96];
    const int n = snprintf(hello, sizeof hello, "{\"v\":1,\"client_id\":\"%s\"}", app_id());
    message(OP_HANDSHAKE, hello, (size_t)n);
    return;
  }
  receive();
  if (dc.open && !dc.ready && now - dc.openedAt > ANSWER_MS)
    io_close();
  if (!dc.ready || !dc.dirty || (dc.sent && (int32_t)(now - dc.nextSend) < 0))
    return;
  dc.dirty = false;
  if (!dc.since && !dc.showing)
    return;
  char json[FRAME_MAX];
  const int n = discord_activity_json(json, sizeof json, dc.game, dc.place, dc.since, own_pid(), ++dc.nonce);
  if (n <= 0 || n >= (int)sizeof json || !message(OP_FRAME, json, (size_t)n))
    return;
  dc.showing = dc.since != 0;
  dc.sent = true;
  dc.nextSend = now + SEND_MS;
}
void discord_close(void) {
  io_close();
  dc.on = false;
}
