/* The web companion (web.h): a tiny HTTP server in the host that hands the core's companion screen to a browser on the
 * local network. The page is one file and the picture is a BMP (no encoder needed); a phone on the same Wi-Fi opens
 * http://<this PC>:8422/ and sees the companion. It is a second screen: the core draws the companion for the page every
 * frame, whether or not the player has it open in the game, and a tap on the page works that same companion without
 * pressing a game button or changing the PC's picture. The core takes the tap through PD_ENV_WEB_COMPANION, not the
 * frontend pointer. Every path starts with a code made anew each time the server starts (/<code>/...), so only a device
 * that was given the address can read or tap: a web page in some browser on the network can't guess it. Requests name the
 * server by its IP address (a Host that is a name could be a DNS rebinding page), and a tap is a POST. */
#ifdef _WIN32
#define _CRT_RAND_S // rand_s: the system's random numbers
#endif
#include "web.h"

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <winsock2.h>
#include <ws2tcpip.h>
#ifdef __MINGW32__
int __cdecl rand_s(unsigned int *randomValue); // the C runtime exports it; MinGW's stdlib.h doesn't always declare it
#endif
typedef SOCKET pd_sock;
#define PD_INVALID_SOCKET INVALID_SOCKET
#define pd_close_socket closesocket
#else
#include <arpa/inet.h>
#include <fcntl.h>
#include <ifaddrs.h>
#include <net/if.h>
#include <netinet/in.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <unistd.h>
typedef int pd_sock;
#define PD_INVALID_SOCKET (-1)
#define pd_close_socket close
#endif

#include <SDL.h>
#ifdef _MSC_VER
#define strncasecmp _strnicmp
#elif !defined(_WIN32)
#include <strings.h>
#endif
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define WEB_DEFAULT_PORT 8422

static volatile int running;
static pd_sock listener = PD_INVALID_SOCKET;
static SDL_Thread *server;
static SDL_mutex *lock;
static int port = WEB_DEFAULT_PORT;
static char address[96] = "127.0.0.1:8422";
static char url[128] = "http://127.0.0.1:8422/";
/* The address's code: letters and digits that read apart on a phone's keyboard (no 0 / o, 1 / l / i). */
#define CODE_LEN 8
static char code[CODE_LEN + 1];
static const char CODE_ALPHABET[] = "abcdefghjkmnpqrstuvwxyz23456789";

/* The companion picture the core last sent, copied here so the server thread can build a BMP without touching the
 * core's pixels. */
static unsigned char *frame;
static size_t frameSize;
static int frameW, frameH, framePitch, frameFormat;
static bool frameHave;
static uint32_t frameAt;

/* Where the page last tapped (0..1 over the companion picture) and whether it is holding. */
static double tapX = 0.5, tapY = 0.5;
static bool tapDown;
static uint32_t tapAt;

static SDL_mutex *web_lock(void) {
  if (!lock)
    lock = SDL_CreateMutex();
  return lock;
}

/* ---- the page ----------------------------------------------------------------------------------------------- */

static const char PAGE[] =
"<!doctype html>\n"
"<html><head><meta charset=\"utf-8\">\n"
"<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no\">\n"
"<title>PokeDaisy companion</title>\n"
"<style>\n"
"html,body{margin:0;height:100%;background:#000;overflow:hidden}\n"
"#wrap{position:fixed;left:0;right:0;top:0;bottom:0;display:flex;align-items:center;justify-content:center}\n"
"#v{max-width:100%;max-height:100%;width:auto;height:auto;display:block;image-rendering:pixelated;touch-action:none;background:#000}\n"
"</style></head>\n"
"<body>\n"
"<div id=\"wrap\"><img id=\"v\" alt=\"PokeDaisy companion\"></div>\n"
"<script>\n"
"var img=document.getElementById('v'),busy=false;\n"
"function grab(){if(busy)return;busy=true;img.src='frame.bmp?t='+Date.now();}\n"
"img.onload=function(){busy=false;setTimeout(grab,60);};\n"
"img.onerror=function(){busy=false;setTimeout(grab,1000);};\n"
"grab();\n"
"var down=false,last=0;\n"
"function at(e){var r=img.getBoundingClientRect();return [(e.clientX-r.left)/r.width,(e.clientY-r.top)/r.height];}\n"
"function tap(x,y,d){var u='tap?x='+x.toFixed(4)+'&y='+y.toFixed(4)+'&d='+(d?1:0);fetch(u,{method:'POST',keepalive:true}).catch(function(){});}\n"
"img.addEventListener('pointerdown',function(e){e.preventDefault();down=true;if(img.setPointerCapture){try{img.setPointerCapture(e.pointerId);}catch(_){}}var p=at(e);tap(p[0],p[1],1);});\n"
"img.addEventListener('pointermove',function(e){if(!down)return;e.preventDefault();var n=Date.now();if(n-last<40)return;last=n;var p=at(e);tap(p[0],p[1],1);});\n"
"function up(e){if(!down)return;down=false;var p=at(e);tap(p[0],p[1],0);}\n"
"img.addEventListener('pointerup',up);img.addEventListener('pointercancel',up);\n"
"</script>\n"
"</body></html>\n";

/* ---- sockets ------------------------------------------------------------------------------------------------ */

static void send_all(pd_sock c, const void *data, size_t len) {
  const char *p = data;
  size_t off = 0;
  while (off < len) {
    int flags = 0;
#ifdef MSG_NOSIGNAL
    flags = MSG_NOSIGNAL; // a browser that closed the tab must not raise SIGPIPE and end the game
#endif
    int n = send(c, p + off, (int)(len - off), flags);
    if (n <= 0)
      return;
    off += (size_t)n;
  }
}

static void reply(pd_sock c, int code, const char *type, const void *body, size_t len) {
  const char *why = code == 200 ? "OK" : code == 204 ? "No Content" : code == 400 ? "Bad Request" : code == 404 ? "Not Found"
                    : code == 405 ? "Method Not Allowed" : "Service Unavailable";
  char head[256];
  int n = snprintf(head, sizeof head,
                   "HTTP/1.1 %d %s\r\nContent-Type: %s\r\nContent-Length: %zu\r\nCache-Control: no-store\r\n"
                   "Connection: close\r\n\r\n",
                   code, why, type, len);
  if (n > 0)
    send_all(c, head, (size_t)n);
  if (body && len)
    send_all(c, body, len);
}

/* A copy of the latest frame, or NULL when no game has drawn one yet. */
static unsigned char *frame_copy(int *w, int *h, size_t *pitch, int *format) {
  unsigned char *out = NULL;
  SDL_LockMutex(web_lock());
  if (frameHave && frame && frameW > 0 && frameH > 0 && framePitch > 0) {
    size_t bytes = (size_t)framePitch * (size_t)frameH;
    out = malloc(bytes);
    if (out) {
      memcpy(out, frame, bytes);
      *w = frameW;
      *h = frameH;
      *pitch = (size_t)framePitch;
      *format = frameFormat;
    }
  }
  SDL_UnlockMutex(lock);
  return out;
}

static void put32(unsigned char *p, uint32_t v) {
  p[0] = (unsigned char)(v & 255);
  p[1] = (unsigned char)((v >> 8) & 255);
  p[2] = (unsigned char)((v >> 16) & 255);
  p[3] = (unsigned char)((v >> 24) & 255);
}

/* A 24-bit BMP, bottom-up as BMP wants. */
static unsigned char *bmp_build(const unsigned char *src, int w, int h, size_t pitch, int format, size_t *size) {
  const size_t row = (size_t)w * 3;
  const size_t pad = (4 - (row & 3)) & 3;
  const size_t stride = row + pad;
  const size_t total = 54 + stride * (size_t)h;
  unsigned char *b = calloc(1, total);
  if (!b)
    return NULL;
  b[0] = 'B';
  b[1] = 'M';
  put32(b + 2, (uint32_t)total);
  put32(b + 10, 54);
  put32(b + 14, 40);
  put32(b + 18, (uint32_t)w);
  put32(b + 22, (uint32_t)h);
  b[26] = 1;  /* planes */
  b[28] = 24; /* bits a pixel */
  put32(b + 34, (uint32_t)(stride * (size_t)h));
  put32(b + 38, 2835); /* 72 dpi, the usual value */
  put32(b + 42, 2835);
  for (int y = 0; y < h; y++) {
    const unsigned char *line = src + (size_t)(h - 1 - y) * pitch;
    unsigned char *o = b + 54 + (size_t)y * stride;
    for (int x = 0; x < w; x++) {
      unsigned r, g, bl;
      if (format == 1) {
        uint32_t v = ((const uint32_t *)line)[x];
        r = (v >> 16) & 255;
        g = (v >> 8) & 255;
        bl = v & 255;
      } else {
        uint16_t v = ((const uint16_t *)line)[x];
        if (format == 2) {
          r = ((v >> 11) & 31) * 255 / 31;
          g = ((v >> 5) & 63) * 255 / 63;
          bl = (v & 31) * 255 / 31;
        } else {
          r = ((v >> 10) & 31) * 255 / 31;
          g = ((v >> 5) & 31) * 255 / 31;
          bl = (v & 31) * 255 / 31;
        }
      }
      o[x * 3] = (unsigned char)bl;
      o[x * 3 + 1] = (unsigned char)g;
      o[x * 3 + 2] = (unsigned char)r;
    }
  }
  *size = total;
  return b;
}

static bool query_value(const char *query, const char *key, char *out, size_t cap) {
  size_t k = strlen(key);
  const char *p = query;
  while (p && *p) {
    if (strlen(p) > k && !strncmp(p, key, k) && p[k] == '=') {
      const char *v = p + k + 1;
      const char *end = strchr(v, '&');
      size_t n = end ? (size_t)(end - v) : strlen(v);
      if (n >= cap)
        n = cap - 1;
      memcpy(out, v, n);
      out[n] = 0;
      return true;
    }
    p = strchr(p, '&');
    if (p)
      p++;
  }
  return false;
}

/* The request's Host names this server by an IPv4 address or localhost (with a port or not): a name might be another
 * site's, pointed here by DNS to reach the page from a browser. */
static bool host_ok(const char *req) {
  const char *h = NULL;
  for (const char *p = strstr(req, "\r\n"); p && p[2]; p = strstr(p + 2, "\r\n"))
    if (!strncasecmp(p + 2, "Host:", 5)) {
      h = p + 7;
      break;
    }
  if (!h)
    return false;
  while (*h == ' ' || *h == '\t')
    h++;
  size_t n = strcspn(h, ":\r\n");
  if (n == 9 && !strncasecmp(h, "localhost", 9))
    return true;
  int dots = 0;
  for (size_t i = 0; i < n; i++) {
    if (h[i] == '.')
      dots++;
    else if (h[i] < '0' || h[i] > '9')
      return false;
  }
  return n >= 7 && dots == 3;
}

/* A new code from the system's random numbers; false (the server stays off) when there are none to be had. */
static bool make_code(void) {
  unsigned char r[CODE_LEN];
#ifdef _WIN32
  for (int i = 0; i < CODE_LEN; i++) {
    unsigned v;
    if (rand_s(&v))
      return false;
    r[i] = (unsigned char)v;
  }
#else
  int fd = open("/dev/urandom", O_RDONLY);
  if (fd < 0)
    return false;
  ssize_t got = read(fd, r, sizeof r);
  close(fd);
  if (got != (ssize_t)sizeof r)
    return false;
#endif
  const size_t k = sizeof CODE_ALPHABET - 1;
  for (int i = 0; i < CODE_LEN; i++)
    code[i] = CODE_ALPHABET[r[i] % k]; // 256 % 31 leaves a slight lean to the first letters; 31^8 codes either way
  code[CODE_LEN] = 0;
  return true;
}

static void handle_request(pd_sock c) {
  /* A browser that opens the port and says nothing must not hold the thread (and the stop) forever. */
#ifdef _WIN32
  DWORD timeout = 2000;
  setsockopt(c, SOL_SOCKET, SO_RCVTIMEO, (const char *)&timeout, sizeof timeout);
  setsockopt(c, SOL_SOCKET, SO_SNDTIMEO, (const char *)&timeout, sizeof timeout);
#else
  struct timeval timeout = {2, 0};
  setsockopt(c, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof timeout);
  setsockopt(c, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof timeout);
#endif
  char req[2048];
  int n = recv(c, req, (int)sizeof req - 1, 0);
  if (n <= 0)
    return;
  req[n] = 0;
  char method[8], path[1024];
  if (sscanf(req, "%7s %1023s", method, path) != 2)
    return;
  static const char missing[] = "Not found\n";
  if (!host_ok(req)) {
    static const char bad[] = "Open the address PokeDaisy shows\n";
    reply(c, 400, "text/plain", bad, sizeof bad - 1);
    return;
  }
  const bool get = !strcmp(method, "GET"), post = !strcmp(method, "POST");
  if (!get && !post) {
    static const char denied[] = "GET or POST only\n";
    reply(c, 405, "text/plain", denied, sizeof denied - 1);
    return;
  }
  char *query = strchr(path, '?');
  if (query)
    *query++ = 0;
  // Every path is under the code: /<code>/, /<code>/frame.bmp, ... Anything else is a 404 that says nothing.
  if (path[0] != '/' || strncmp(path + 1, code, CODE_LEN) || (path[1 + CODE_LEN] && path[1 + CODE_LEN] != '/')) {
    reply(c, 404, "text/plain", missing, sizeof missing - 1);
    return;
  }
  if (!path[1 + CODE_LEN]) { // the address without its last slash: the page's relative paths need it
    char head[160];
    int hn = snprintf(head, sizeof head, "HTTP/1.1 301 Moved Permanently\r\nLocation: /%s/\r\nContent-Length: 0\r\n"
                                         "Connection: close\r\n\r\n", code);
    if (hn > 0)
      send_all(c, head, (size_t)hn);
    return;
  }
  memmove(path, path + 1 + CODE_LEN, strlen(path + 1 + CODE_LEN) + 1);
  if (post != !strcmp(path, "/tap")) { // a tap is a POST, nothing else is
    static const char denied[] = "Wrong method\n";
    reply(c, 405, "text/plain", denied, sizeof denied - 1);
    return;
  }

  if (!strcmp(path, "/") || !strcmp(path, "/index.html")) {
    reply(c, 200, "text/html; charset=utf-8", PAGE, sizeof PAGE - 1);
    return;
  }
  if (!strcmp(path, "/frame.bmp")) {
    int w = 0, h = 0, format = 1;
    size_t pitch = 0, len = 0;
    unsigned char *src = frame_copy(&w, &h, &pitch, &format);
    if (!src) {
      static const char wait[] = "No frame yet\n";
      reply(c, 503, "text/plain", wait, sizeof wait - 1);
      return;
    }
    unsigned char *bmp = bmp_build(src, w, h, pitch, format, &len);
    free(src);
    if (!bmp) {
      static const char no[] = "Out of memory\n";
      reply(c, 503, "text/plain", no, sizeof no - 1);
      return;
    }
    reply(c, 200, "image/bmp", bmp, len);
    free(bmp);
    return;
  }
  if (!strcmp(path, "/tap")) {
    char buf[32];
    double x = tapX, y = tapY;
    int d = tapDown ? 1 : 0;
    if (query_value(query ? query : "", "x", buf, sizeof buf))
      x = atof(buf);
    if (query_value(query ? query : "", "y", buf, sizeof buf))
      y = atof(buf);
    if (query_value(query ? query : "", "d", buf, sizeof buf))
      d = atoi(buf) != 0;
    if (x != x) // a hand-made ?x=nan would make the cast below undefined
      x = 0.5;
    if (y != y)
      y = 0.5;
    if (x < 0)
      x = 0;
    if (x > 1)
      x = 1;
    if (y < 0)
      y = 0;
    if (y > 1)
      y = 1;
    SDL_LockMutex(web_lock());
    tapX = x, tapY = y, tapDown = d != 0, tapAt = SDL_GetTicks();
    SDL_UnlockMutex(lock);
    reply(c, 204, "text/plain", NULL, 0);
    return;
  }
  if (!strcmp(path, "/status")) {
    char body[320];
    int w = 0, h = 0, format = 0;
    size_t pitch = 0;
    unsigned char *src = frame_copy(&w, &h, &pitch, &format);
    free(src);
    SDL_LockMutex(web_lock());
    int n = snprintf(body, sizeof body, "running %d\nframe %dx%d format %d\npointer %.3f %.3f down %d\nurl %s\n",
                     running, w, h, format, tapX, tapY, tapDown ? 1 : 0, url);
    SDL_UnlockMutex(lock);
    if (n > 0)
      reply(c, 200, "text/plain; charset=utf-8", body, (size_t)n);
    return;
  }
  reply(c, 404, "text/plain", missing, sizeof missing - 1);
}

static int web_thread(void *unused) {
  (void)unused;
  while (running) {
    fd_set set;
    FD_ZERO(&set);
    FD_SET(listener, &set);
    struct timeval wait = {0, 200000};
    int ready = select((int)listener + 1, &set, NULL, NULL, &wait);
    if (ready <= 0)
      continue;
    pd_sock c = accept(listener, NULL, NULL);
    if (c == PD_INVALID_SOCKET)
      continue;
    handle_request(c);
    pd_close_socket(c);
  }
  pd_close_socket(listener);
  listener = PD_INVALID_SOCKET;
  return 0;
}

/* ---- address ------------------------------------------------------------------------------------------------ */

/* A phone on the Wi-Fi can only reach a real LAN address: 127 and 169.254 (a link-local adapter or a tunnel) are
 * not it, and a VPN's 10.x is rarely the one the player means. Rank the usual home ranges above the rest. */
static int lan_score(const char *ip) {
  unsigned a = 0, b = 0;
  if (sscanf(ip, "%u.%u", &a, &b) != 2)
    return -1;
  if (a == 127 || (a == 169 && b == 254))
    return -1;
  if (a == 192 && b == 168)
    return 4;
  if (a == 10)
    return 2;
  if (a == 172 && b >= 16 && b <= 31)
    return 2;
  return 1;
}

static void lan_address(char *out, size_t cap) {
  out[0] = 0;
  int best = 0;
#ifdef _WIN32
  char host[128];
  if (!gethostname(host, sizeof host)) {
    struct addrinfo hints, *res = NULL;
    memset(&hints, 0, sizeof hints);
    hints.ai_family = AF_INET;
    hints.ai_socktype = SOCK_STREAM;
    if (!getaddrinfo(host, NULL, &hints, &res)) {
      for (struct addrinfo *a = res; a; a = a->ai_next) {
        char ip[INET_ADDRSTRLEN] = "";
        const struct sockaddr_in *sin = (const struct sockaddr_in *)a->ai_addr;
        if (!inet_ntop(AF_INET, &sin->sin_addr, ip, sizeof ip))
          continue;
        int score = lan_score(ip);
        if (score > best) {
          snprintf(out, cap, "%s", ip);
          best = score;
        }
      }
      freeaddrinfo(res);
    }
  }
#else
  struct ifaddrs *ifs = NULL;
  if (!getifaddrs(&ifs)) {
    for (struct ifaddrs *i = ifs; i; i = i->ifa_next) {
      if (!i->ifa_addr || i->ifa_addr->sa_family != AF_INET)
        continue;
      if (!(i->ifa_flags & IFF_UP) || (i->ifa_flags & IFF_LOOPBACK))
        continue;
      char ip[INET_ADDRSTRLEN] = "";
      const struct sockaddr_in *sin = (const struct sockaddr_in *)i->ifa_addr;
      if (!inet_ntop(AF_INET, &sin->sin_addr, ip, sizeof ip))
        continue;
      int score = lan_score(ip);
      if (score > best) {
        snprintf(out, cap, "%s", ip);
        best = score;
      }
    }
    freeifaddrs(ifs);
  }
#endif
  if (!out[0])
    snprintf(out, cap, "127.0.0.1");
}

/* ---- public ------------------------------------------------------------------------------------------------- */

bool web_start(void) {
  if (running)
    return true;
  if (!web_lock())
    return false;
  const char *env = getenv("POCKET_WEB_PORT");
  int wanted = env ? atoi(env) : WEB_DEFAULT_PORT;
  port = wanted >= 1024 && wanted <= 65535 ? wanted : WEB_DEFAULT_PORT;
#ifdef _WIN32
  WSADATA wsa;
  if (WSAStartup(MAKEWORD(2, 2), &wsa))
    return false;
#endif
  char ip[INET_ADDRSTRLEN];
  lan_address(ip, sizeof ip);
  if (!make_code()) {
#ifdef _WIN32
    WSACleanup();
#endif
    return false;
  }
  snprintf(address, sizeof address, "%s:%d/%s", ip, port, code);
  snprintf(url, sizeof url, "http://%s/", address);

  listener = socket(AF_INET, SOCK_STREAM, 0);
  if (listener == PD_INVALID_SOCKET) {
#ifdef _WIN32
    WSACleanup();
#endif
    return false;
  }
  int one = 1;
  setsockopt(listener, SOL_SOCKET, SO_REUSEADDR, (const char *)&one, sizeof one);
  struct sockaddr_in at;
  memset(&at, 0, sizeof at);
  at.sin_family = AF_INET;
  at.sin_addr.s_addr = htonl(INADDR_ANY);
  at.sin_port = htons((unsigned short)port);
  if (bind(listener, (struct sockaddr *)&at, sizeof at) || listen(listener, 4)) {
    pd_close_socket(listener);
    listener = PD_INVALID_SOCKET;
#ifdef _WIN32
    WSACleanup();
#endif
    return false;
  }
  running = 1;
  server = SDL_CreateThread(web_thread, "web", NULL);
  if (!server) {
    running = 0;
    pd_close_socket(listener);
    listener = PD_INVALID_SOCKET;
#ifdef _WIN32
    WSACleanup();
#endif
    return false;
  }
  fprintf(stderr, "Web companion: %s\n", url);
  return true;
}

void web_stop(void) {
  if (!running)
    return;
  running = 0;
  if (server) {
    SDL_WaitThread(server, NULL);
    server = NULL;
  }
#ifdef _WIN32
  WSACleanup();
#endif
  fprintf(stderr, "Web companion: stopped\n");
}

bool web_running(void) { return running != 0; }

const char *web_url(void) { return url; }

const char *web_address(void) { return address; }

void web_panel(const void *data, int w, int h) {
  if (!running || !data || w <= 0 || h <= 0)
    return;
  uint32_t now = SDL_GetTicks();
  size_t bytes = (size_t)w * (size_t)h * sizeof(uint32_t);
  SDL_LockMutex(web_lock());
  if (frameHave && w == frameW && h == frameH && now - frameAt < 33) {
    SDL_UnlockMutex(lock);
    return;
  }
  if (bytes > frameSize) {
    unsigned char *grown = realloc(frame, bytes);
    if (!grown) {
      SDL_UnlockMutex(lock);
      return;
    }
    frame = grown;
    frameSize = bytes;
  }
  memcpy(frame, data, bytes);
  frameW = w;
  frameH = h;
  framePitch = w * (int)sizeof(uint32_t);
  frameFormat = 1; // XRGB8888, the companion canvas's own format
  frameHave = true;
  frameAt = now;
  SDL_UnlockMutex(lock);
}

void web_touch(int *x, int *y, int *down) {
  SDL_LockMutex(web_lock());
  if (tapDown && SDL_GetTicks() - tapAt > 5000)
    tapDown = false; // the page went away mid-press
  int fx = (int)(tapX * 65535.0 + 0.5), fy = (int)(tapY * 65535.0 + 0.5);
  *x = fx < 0 ? 0 : fx > 65535 ? 65535 : fx;
  *y = fy < 0 ? 0 : fy > 65535 ? 65535 : fy;
  *down = tapDown;
  SDL_UnlockMutex(lock);
}

void web_clear_frame(void) {
  SDL_LockMutex(web_lock());
  frameHave = false;
  tapDown = false;
  SDL_UnlockMutex(lock);
}
