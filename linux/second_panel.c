/* See second_panel.h. Three parts: the lease (a few messages of Wayland's wire protocol, spoken here: no libwayland), the
 * panel (the kernel's mode setting calls: no libdrm) and its touch screen (the kernel's input events).
 *
 * What ArmadaOS does (its gamescope patches 0011 - 0016): the main gamescope leases the lower connector with one CRTC and
 * one plane, and hands that lease to one Wayland client at a time. A second gamescope, which shows the lower screen's own
 * session, steps aside while a client has it and comes back when the client's connection closes, so a crash gives the
 * panel back too. The main gamescope drops the lower touch screen's touches: whoever has the panel reads the device. */
#include "second_panel.h"
#if defined(__linux__) && !defined(PD_SWITCH)
#include <stdio.h>

#if defined(__has_include)
#if __has_include(<drm/drm_mode.h>) // never <linux/...> here: GCC 8 (the TrimUI toolchain) makes it <1/...>
#define HAVE_PANEL 1
#include <drm/drm.h>
#include <drm/drm_mode.h>
#elif __has_include(<libdrm/drm_mode.h>) // Debian's place for them
#define HAVE_PANEL 1
#include <libdrm/drm.h>
#include <libdrm/drm_mode.h>
#endif
#endif

#ifndef HAVE_PANEL // a toolchain without the kernel's headers
bool second_panel_offered(void) { return false; }
bool second_panel_open(int *w, int *h) { (void)w, (void)h; return false; }
bool second_panel_poll(void) { return false; }
void second_panel_show(const uint32_t *px, int stride) { (void)px, (void)stride; }
enum panel_touch second_panel_touch(int *x, int *y) { (void)x, (void)y; return PANEL_TOUCH_NONE; }
void second_panel_close(void) {}
#else

#include <dirent.h>
#include <errno.h>
#include <fcntl.h>
#include <limits.h>
#include <linux/input.h>
#include <poll.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <sys/syscall.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

#define LOG(...) fprintf(stderr, "Second panel: " __VA_ARGS__)
#define ANSWER_MS 1500 // gamescope waits up to 500 ms itself for the lower screen's session to step aside
#define ASK_AGAIN_MS 3000
#define ASKS 6
#define FLIP_MS 250 // a flip whose event never came

static long long now_ms(void) {
  struct timespec t;
  clock_gettime(CLOCK_MONOTONIC, &t);
  return (long long)t.tv_sec * 1000 + t.tv_nsec / 1000000;
}

/* ---- the lease: Wayland ----
 * A message is the object's id, (its size << 16 | its opcode), then its arguments in 32-bit words; a string is its length
 * with the NUL, then its bytes, padded. File descriptors travel beside the bytes, in order. We make ids from 2 up, one
 * after the other (the server refuses a gap); the server's own start at 0xFF000000. */
enum { WL_DISPLAY = 1, WL_REGISTRY = 2, WL_SYNC = 3, LEASE_DEVICE = 4, FIRST_ID = 5 };

static struct connector {
  uint32_t object, id;
  char name[32];
  bool ready;
} offers[4];
static int offerCount;

static int wl = -1; // the connection to gamescope
static uint32_t nextId, deviceName, leaseObject;
static bool synced, deviceReady;
static uint8_t in[8192];
static size_t inLen;
static int inFds[8], inFdCount;

static int leaseFd = -1;
static bool asking, refused;
static int asks;
static long long askAt;

static void wl_close(void) {
  if (wl >= 0)
    close(wl);
  wl = -1;
  for (int i = 0; i < inFdCount; i++)
    close(inFds[i]);
  inFdCount = 0;
  inLen = 0;
  leaseObject = 0;
  asking = false;
}

static bool wl_send(uint32_t object, uint32_t opcode, const uint32_t *words, int count) {
  uint32_t m[16] = {object, (uint32_t)(8 + count * 4) << 16 | opcode};
  if (wl < 0 || count > 14)
    return false;
  if (count)
    memcpy(m + 2, words, (size_t)count * 4);
  const ssize_t want = 8 + count * 4;
  return send(wl, m, (size_t)want, MSG_NOSIGNAL) == want;
}

static int take_fd(void) {
  if (!inFdCount)
    return -1;
  const int fd = inFds[0];
  memmove(inFds, inFds + 1, (size_t)--inFdCount * sizeof *inFds);
  return fd;
}

/* A string argument at word [at] of an event with [count] words: its text, or "" when it doesn't fit. */
static const char *text_at(const uint32_t *w, int count, int at) {
  if (at >= count || !w[at] || w[at] > (uint32_t)(count - at - 1) * 4)
    return "";
  const char *s = (const char *)(w + at + 1);
  return s[w[at] - 1] ? "" : s;
}

static void wl_event(uint32_t object, uint32_t opcode, const uint32_t *w, int count) {
  if (object == WL_DISPLAY && opcode == 0) {
    LOG("gamescope refused a request: %s\n", text_at(w, count, 2));
    wl_close();
  } else if (object == WL_REGISTRY && opcode == 0 && count >= 2) {
    if (!deviceName && !strcmp(text_at(w, count, 1), "wp_drm_lease_device_v1"))
      deviceName = w[0];
  } else if (object == WL_SYNC && opcode == 0)
    synced = true;
  else if (object == LEASE_DEVICE && opcode == 0) { // a device to look around in: the lease itself says all we need
    const int fd = take_fd();
    if (fd >= 0)
      close(fd);
  } else if (object == LEASE_DEVICE && opcode == 1 && count >= 1 && offerCount < 4)
    offers[offerCount++] = (struct connector){.object = w[0]};
  else if (object == LEASE_DEVICE && opcode == 2)
    deviceReady = true;
  else if (leaseObject && object == leaseObject && opcode == 0) {
    const int fd = take_fd();
    if (leaseFd >= 0)
      close(leaseFd);
    leaseFd = fd;
  } else if (leaseObject && object == leaseObject && opcode == 1)
    refused = true;
  else
    for (int i = 0; i < offerCount; i++)
      if (offers[i].object == object) {
        if (opcode == 0)
          snprintf(offers[i].name, sizeof offers[i].name, "%.31s", text_at(w, count, 0));
        else if (opcode == 2 && count >= 1)
          offers[i].id = w[0];
        else if (opcode == 3)
          offers[i].ready = true;
        else if (opcode == 4)
          offers[i].ready = false;
      }
}

/* What gamescope has sent, waiting up to [ms] for it to start. False when the connection is gone. */
static bool wl_read(int ms) {
  if (wl < 0)
    return false;
  struct pollfd p = {wl, POLLIN, 0};
  if (poll(&p, 1, ms) <= 0)
    return true;
  for (;;) {
    union {
      char buf[CMSG_SPACE(sizeof(int) * 8)];
      struct cmsghdr align;
    } control;
    struct iovec iov = {in + inLen, sizeof in - inLen};
    struct msghdr msg = {.msg_iov = &iov, .msg_iovlen = 1, .msg_control = control.buf, .msg_controllen = sizeof control.buf};
    const ssize_t n = recvmsg(wl, &msg, MSG_DONTWAIT | MSG_CMSG_CLOEXEC);
    if (n < 0 && errno == EINTR)
      continue;
    if (n < 0 && (errno == EAGAIN || errno == EWOULDBLOCK))
      return true;
    if (n <= 0) {
      LOG("gamescope closed the connection\n");
      wl_close();
      return false;
    }
    for (struct cmsghdr *c = CMSG_FIRSTHDR(&msg); c; c = CMSG_NXTHDR(&msg, c))
      if (c->cmsg_level == SOL_SOCKET && c->cmsg_type == SCM_RIGHTS)
        for (size_t i = 0; i < (c->cmsg_len - CMSG_LEN(0)) / sizeof(int); i++) {
          int fd;
          memcpy(&fd, CMSG_DATA(c) + i * sizeof(int), sizeof fd);
          if (inFdCount < 8)
            inFds[inFdCount++] = fd;
          else
            close(fd);
        }
    inLen += (size_t)n;
    size_t at = 0;
    while (wl >= 0 && inLen - at >= 8) {
      uint32_t head[2];
      memcpy(head, in + at, 8);
      const size_t size = head[1] >> 16;
      if (size < 8 || size % 4 || size > 4096) {
        LOG("gamescope sent something unexpected\n");
        wl_close();
        return false;
      }
      if (inLen - at < size)
        break;
      uint32_t words[1024];
      memcpy(words, in + at + 8, size - 8);
      wl_event(head[0], head[1] & 0xFFFF, words, (int)(size - 8) / 4);
      at += size;
    }
    if (wl < 0)
      return false;
    inLen -= at;
    memmove(in, in + at, inLen);
  }
}
static bool wl_wait(const bool *done) {
  const long long end = now_ms() + ANSWER_MS;
  while (!*done) {
    const long long left = end - now_ms();
    if (left <= 0 || !wl_read((int)left))
      return *done;
  }
  return true;
}

static const struct connector *offered_panel(void) { // a built-in one: a TV or a headset offered is somebody else's
  static const char *const kinds[] = {"DSI-", "eDP-", "LVDS-", "DPI-"};
  for (int i = 0; i < offerCount; i++)
    for (size_t k = 0; offers[i].ready && k < sizeof kinds / sizeof *kinds; k++)
      if (!strncmp(offers[i].name, kinds[k], strlen(kinds[k])))
        return &offers[i];
  return NULL;
}

bool second_panel_offered(void) {
  if (wl >= 0)
    return offered_panel() != NULL;
  const char *name = getenv("GAMESCOPE_WAYLAND_DISPLAY"), *dir = getenv("XDG_RUNTIME_DIR");
  if (!name || !*name || (*name != '/' && (!dir || !*dir)))
    return false;
  struct sockaddr_un a = {.sun_family = AF_UNIX};
  const int n = *name == '/' ? snprintf(a.sun_path, sizeof a.sun_path, "%s", name)
                             : snprintf(a.sun_path, sizeof a.sun_path, "%s/%s", dir, name);
  if (n < 0 || n >= (int)sizeof a.sun_path || (wl = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0)) < 0)
    return false;
  if (connect(wl, (struct sockaddr *)&a, sizeof a)) {
    wl_close();
    return false;
  }
  offerCount = 0;
  deviceName = 0;
  synced = deviceReady = false;
  nextId = FIRST_ID;
  const uint32_t registry = WL_REGISTRY, sync = WL_SYNC;
  if (!wl_send(WL_DISPLAY, 1, &registry, 1) || !wl_send(WL_DISPLAY, 0, &sync, 1) || !wl_wait(&synced) || !deviceName) {
    wl_close(); // the Steam Deck's gamescope, say: it has no panel to lend
    return false;
  }
  uint32_t bind[10] = {deviceName, 23};
  memcpy(bind + 2, "wp_drm_lease_device_v1", 23);
  bind[8] = 1; // its version
  bind[9] = LEASE_DEVICE;
  if (!wl_send(WL_REGISTRY, 0, bind, 10) || !wl_wait(&deviceReady) || !offered_panel()) {
    LOG("gamescope lends screens, but none of this device's (%d offered)\n", offerCount);
    wl_close();
    return false;
  }
  LOG("gamescope offers %s\n", offered_panel()->name);
  return true;
}

static bool lease_ask(void) {
  const struct connector *c = offered_panel();
  if (!c)
    return false;
  const uint32_t request = nextId++, lease = nextId++;
  refused = false;
  asks++;
  askAt = now_ms();
  asking = wl_send(LEASE_DEVICE, 0, &request, 1) && wl_send(request, 0, &c->object, 1) && wl_send(request, 1, &lease, 1);
  leaseObject = asking ? lease : 0;
  return asking;
}

/* ---- the panel: the kernel's mode setting, through the leased device ---- */
static struct buffer {
  uint32_t handle, fb, pitch;
  uint64_t size;
  uint32_t *px;
} buffers[2];
static uint32_t connectorId, crtcId, planeId;
static struct drm_mode_modeinfo mode;
static int turn; // the picture is turned this much to lie right on the panel: its "panel orientation"
static int shown;
static bool lit, flipping, modeNeeded, troubleSaid;
static long long flipAt, retryAt;
static const uint32_t *picture;
static int pictureStride;
static bool pictureNew;
static struct {
  uint32_t connCrtc, crtcMode, crtcActive, plane[10];
} prop;
static const char *const planeProps[10] = {"FB_ID",  "CRTC_ID", "SRC_X",  "SRC_Y",  "SRC_W",
                                           "SRC_H", "CRTC_X",  "CRTC_Y", "CRTC_W", "CRTC_H"};

static int drm(unsigned long request, void *arg) {
  int r;
  do
    r = ioctl(leaseFd, request, arg);
  while (r < 0 && (errno == EINTR || errno == EAGAIN));
  return r;
}
#define PTR(p) ((uint64_t)(uintptr_t)(p))

#define PROPS_MAX 128
static int object_props(uint32_t object, uint32_t type, uint32_t *ids, uint64_t *values) {
  struct drm_mode_obj_get_properties q = {.obj_id = object, .obj_type = type, .count_props = PROPS_MAX,
                                          .props_ptr = PTR(ids), .prop_values_ptr = PTR(values)};
  return drm(DRM_IOCTL_MODE_OBJ_GETPROPERTIES, &q) || q.count_props > PROPS_MAX ? 0 : (int)q.count_props;
}
static uint32_t prop_id(uint32_t object, uint32_t type, const char *name) {
  uint32_t ids[PROPS_MAX];
  uint64_t values[PROPS_MAX];
  const int n = object_props(object, type, ids, values);
  for (int i = 0; i < n; i++) {
    struct drm_mode_get_property p = {.prop_id = ids[i]};
    if (!drm(DRM_IOCTL_MODE_GETPROPERTY, &p) && !strncmp(p.name, name, sizeof p.name))
      return ids[i];
  }
  return 0;
}
/* How the panel sits in the device, as the kernel says it: "Right Side Up" = the panel's right edge is the top. */
static int panel_turn(void) {
  const char *want = getenv("POCKET_SECOND_TURN");
  if (want && *want)
    return atoi(want) / 90 * 90 % 360;
  uint32_t ids[PROPS_MAX];
  uint64_t values[PROPS_MAX];
  const int n = object_props(connectorId, DRM_MODE_OBJECT_CONNECTOR, ids, values);
  for (int i = 0; i < n; i++) {
    struct drm_mode_property_enum e[8];
    struct drm_mode_get_property p = {.prop_id = ids[i], .count_enum_blobs = 8, .enum_blob_ptr = PTR(e)};
    struct drm_mode_get_property head = {.prop_id = ids[i]};
    if (drm(DRM_IOCTL_MODE_GETPROPERTY, &head) || strncmp(head.name, "panel orientation", sizeof head.name) ||
        drm(DRM_IOCTL_MODE_GETPROPERTY, &p))
      continue;
    for (uint32_t k = 0; k < p.count_enum_blobs && k < 8; k++)
      if (e[k].value == values[i])
        return !strcmp(e[k].name, "Right Side Up") ? 270 : !strcmp(e[k].name, "Left Side Up") ? 90
               : !strcmp(e[k].name, "Upside Down") ? 180 : 0;
  }
  return 0;
}

static bool find_mode(void) { // the panel's preferred one, else its first
  struct drm_mode_modeinfo modes[32];
  struct drm_mode_get_connector c = {.connector_id = connectorId, .count_modes = 32, .modes_ptr = PTR(modes)};
  memset(modes, 0, sizeof modes);
  if (drm(DRM_IOCTL_MODE_GETCONNECTOR, &c) || !c.count_modes || c.count_modes > 32)
    return false;
  mode = modes[0];
  for (uint32_t i = 0; i < c.count_modes; i++)
    if (modes[i].type & DRM_MODE_TYPE_PREFERRED) {
      mode = modes[i];
      break;
    }
  return mode.hdisplay >= 240 && mode.vdisplay >= 240;
}
static bool find_objects(void) { // the lease holds one CRTC, and the plane that goes with it
  uint32_t crtcs[8] = {0}, planes[32] = {0};
  struct drm_mode_card_res r = {.count_crtcs = 8, .crtc_id_ptr = PTR(crtcs)};
  struct drm_mode_get_plane_res pr = {.count_planes = 32, .plane_id_ptr = PTR(planes)};
  crtcId = planeId = 0;
  if (!drm(DRM_IOCTL_MODE_GETRESOURCES, &r) && r.count_crtcs && r.count_crtcs <= 8)
    crtcId = crtcs[0];
  if (!drm(DRM_IOCTL_MODE_GETPLANERESOURCES, &pr) && pr.count_planes <= 32)
    for (uint32_t i = 0; i < pr.count_planes && !planeId; i++) {
      struct drm_mode_get_plane p = {.plane_id = planes[i]};
      if (!drm(DRM_IOCTL_MODE_GETPLANE, &p) && (p.possible_crtcs & 1))
        planeId = planes[i];
    }
  if (!crtcId || !planeId)
    return false;
  prop.connCrtc = prop_id(connectorId, DRM_MODE_OBJECT_CONNECTOR, "CRTC_ID");
  prop.crtcMode = prop_id(crtcId, DRM_MODE_OBJECT_CRTC, "MODE_ID");
  prop.crtcActive = prop_id(crtcId, DRM_MODE_OBJECT_CRTC, "ACTIVE");
  bool all = prop.connCrtc && prop.crtcMode && prop.crtcActive;
  for (int i = 0; i < 10; i++)
    all &= (prop.plane[i] = prop_id(planeId, DRM_MODE_OBJECT_PLANE, planeProps[i])) != 0;
  return all;
}

static bool buffer_make(struct buffer *b) {
  struct drm_mode_create_dumb make = {.width = mode.hdisplay, .height = mode.vdisplay, .bpp = 32};
  if (drm(DRM_IOCTL_MODE_CREATE_DUMB, &make))
    return false;
  b->handle = make.handle, b->pitch = make.pitch, b->size = make.size;
  struct drm_mode_fb_cmd fb = {.width = mode.hdisplay, .height = mode.vdisplay, .pitch = make.pitch, .bpp = 32, .depth = 24,
                               .handle = make.handle};
  struct drm_mode_map_dumb map = {.handle = make.handle};
  if (drm(DRM_IOCTL_MODE_ADDFB, &fb))
    return false;
  b->fb = fb.fb_id;
  if (drm(DRM_IOCTL_MODE_MAP_DUMB, &map))
    return false;
  void *p = mmap(NULL, b->size, PROT_READ | PROT_WRITE, MAP_SHARED, leaseFd, (off_t)map.offset);
  if (p == MAP_FAILED)
    return false;
  b->px = p;
  memset(p, 0, b->size);
  return true;
}
/* gamescope keeps the leased device open, so what isn't freed here stays in its memory. */
static void buffer_free(struct buffer *b) {
  if (b->px)
    munmap(b->px, b->size);
  if (b->fb)
    drm(DRM_IOCTL_MODE_RMFB, &b->fb);
  if (b->handle) {
    struct drm_mode_destroy_dumb gone = {.handle = b->handle};
    drm(DRM_IOCTL_MODE_DESTROY_DUMB, &gone);
  }
  *b = (struct buffer){0};
}

/* Buffer [b] on the panel. [whole]: with the mode, on a panel that may be off; else a flip that tells when it's done. */
static int commit(const struct buffer *b, bool whole) {
  uint32_t objects[3], counts[3], props[13];
  uint64_t values[13];
  int o = 0, p = 0;
  struct drm_mode_create_blob blob = {.data = PTR(&mode), .length = sizeof mode};
  if (whole) {
    if (drm(DRM_IOCTL_MODE_CREATEPROPBLOB, &blob))
      return -1;
    objects[o] = connectorId, counts[o++] = 1;
    props[p] = prop.connCrtc, values[p++] = crtcId;
    objects[o] = crtcId, counts[o++] = 2;
    props[p] = prop.crtcMode, values[p++] = blob.blob_id;
    props[p] = prop.crtcActive, values[p++] = 1;
  }
  const uint64_t w = mode.hdisplay, h = mode.vdisplay;
  const uint64_t place[10] = {b->fb, crtcId, 0, 0, w << 16, h << 16, 0, 0, w, h};
  const int n = whole ? 10 : 1;
  objects[o] = planeId, counts[o++] = (uint32_t)n;
  for (int i = 0; i < n; i++)
    props[p] = prop.plane[i], values[p++] = place[i];
  struct drm_mode_atomic a = {.flags = whole ? DRM_MODE_ATOMIC_ALLOW_MODESET : DRM_MODE_PAGE_FLIP_EVENT | DRM_MODE_ATOMIC_NONBLOCK,
                              .count_objs = (uint32_t)o, .objs_ptr = PTR(objects), .count_props_ptr = PTR(counts),
                              .props_ptr = PTR(props), .prop_values_ptr = PTR(values)};
  const int r = drm(DRM_IOCTL_MODE_ATOMIC, &a), err = errno;
  if (whole) {
    struct drm_mode_destroy_blob gone = {.blob_id = blob.blob_id};
    drm(DRM_IOCTL_MODE_DESTROYPROPBLOB, &gone);
  }
  errno = err;
  return r;
}

static int upright_w(void) { return turn % 180 ? mode.vdisplay : mode.hdisplay; }
static int upright_h(void) { return turn % 180 ? mode.hdisplay : mode.vdisplay; }

/* The upright picture onto the panel's own rows. The panel's memory likes whole runs written in order, the picture is read
 * across its rows when turned: 16 pixels by 16 rows at a time suits both. */
static void draw_turned(struct buffer *b) {
  const int w = mode.hdisplay, h = mode.vdisplay;
  const long row = pictureStride;
  // Panel (0, 0)'s pixel of the picture, and the step in it for a pixel right and a row down on the panel.
  const long first = turn == 270 ? (w - 1) * row : turn == 180 ? (h - 1) * row + w - 1 : turn == 90 ? h - 1 : 0;
  const long right = turn == 270 ? -row : turn == 180 ? -1 : turn == 90 ? row : 1;
  const long down = turn == 270 ? 1 : turn == 180 ? -row : turn == 90 ? -1 : row;
  for (int y0 = 0; y0 < h; y0 += 16)
    for (int x0 = 0; x0 < w; x0 += 16)
      for (int y = y0; y < y0 + 16 && y < h; y++) {
        const uint32_t *s = picture + first + x0 * right + y * down;
        uint32_t *d = b->px + (size_t)y * (b->pitch / 4) + x0;
        for (int x = x0; x < x0 + 16 && x < w; x++, s += right)
          *d++ = *s;
      }
}

static void flip_events(void) {
  struct pollfd p = {leaseFd, POLLIN, 0};
  while (flipping && poll(&p, 1, 0) > 0 && (p.revents & POLLIN)) {
    _Alignas(8) char buf[1024];
    const ssize_t n = read(leaseFd, buf, sizeof buf);
    if (n <= 0)
      break;
    for (ssize_t at = 0; at + (ssize_t)sizeof(struct drm_event) <= n;) {
      struct drm_event e;
      memcpy(&e, buf + at, sizeof e);
      if (e.type == DRM_EVENT_FLIP_COMPLETE)
        flipping = false;
      if (e.length < sizeof e)
        break;
      at += e.length;
    }
  }
  if (flipping && now_ms() - flipAt > FLIP_MS)
    flipping = false;
}
static void draw(void) {
  flip_events();
  if (!lit || !picture || flipping || (!pictureNew && !modeNeeded) || (modeNeeded && now_ms() < retryAt))
    return;
  struct buffer *b = &buffers[!shown];
  draw_turned(b);
  if (!commit(b, modeNeeded)) {
    flipping = !modeNeeded; // a commit with the mode is done when it returns
    flipAt = now_ms();
    shown = !shown;
    pictureNew = modeNeeded = false;
    if (troubleSaid)
      LOG("showing again\n");
    troubleSaid = false;
  } else if (errno != EBUSY) { // the device asleep, or another session on the screens: the whole mode again in a second
    if (!troubleSaid)
      LOG("couldn't show a picture: %s\n", strerror(errno));
    troubleSaid = modeNeeded = true;
    retryAt = now_ms() + 1000;
  }
}

/* ---- its touch screen ---- */
static int touchFd = -1;
static struct {
  int min, max;
} touchAxis[2];
static bool touchMany, touchUpright, touchLost; // touchMany: it says which finger is which
static struct finger {
  bool down;
  int at[2];
} fingers[16];
static int slot, held = -1; // held: the finger the pointer follows, -1 none
static int lastDown = -1, heldAt[2];
static struct {
  enum panel_touch act;
  int x, y;
} touches[64];
static int touchHead, touchCount;

static void touch_say(enum panel_touch act, const int at[2]) {
  if (touchCount == 64)
    return;
  double t[2], u, v;
  for (int i = 0; i < 2; i++) {
    const int span = touchAxis[i].max - touchAxis[i].min;
    t[i] = span > 0 ? (double)(at[i] - touchAxis[i].min) / span : 0;
    t[i] = t[i] < 0 ? 0 : t[i] > 1 ? 1 : t[i];
  }
  const int by = touchUpright ? 0 : turn; // as the picture is turned
  u = by == 270 ? t[1] : by == 180 ? 1 - t[0] : by == 90 ? 1 - t[1] : t[0];
  v = by == 270 ? 1 - t[0] : by == 180 ? 1 - t[1] : by == 90 ? t[0] : t[1];
  const int n = (touchHead + touchCount++) % 64;
  touches[n].act = act;
  touches[n].x = (int)(u * (upright_w() - 1) + 0.5);
  touches[n].y = (int)(v * (upright_h() - 1) + 0.5);
}
/* A report is whole. The pointer follows the newest finger: the Thor's lower touch screen can keep a finger that has gone
 * (its driver's fault), and one that stayed the pointer's would leave the screen dead. */
static void touch_report(void) {
  if (held >= 0 && (!fingers[held].down || (lastDown >= 0 && lastDown != held))) {
    touch_say(PANEL_TOUCH_UP, heldAt);
    held = -1;
  }
  const bool starts = lastDown >= 0 && fingers[lastDown].down && held < 0;
  if (starts)
    held = lastDown;
  lastDown = -1;
  if (held < 0)
    return;
  const int *at = fingers[held].at;
  if (starts || at[0] != heldAt[0] || at[1] != heldAt[1])
    touch_say(starts ? PANEL_TOUCH_DOWN : PANEL_TOUCH_MOVE, at);
  memcpy(heldAt, at, sizeof heldAt);
}
static void touch_forget(void) {
  memset(fingers, 0, sizeof fingers);
  lastDown = -1;
}
static void touch_input(const struct input_event *e) {
  if (e->type == EV_SYN && e->code == SYN_DROPPED) {
    touch_forget();
    touchLost = true;
  } else if (e->type == EV_SYN && e->code == SYN_REPORT) {
    touch_report();
    touchLost = false;
  } else if (touchLost)
    return;
  else if (e->type == EV_ABS && touchMany) {
    if (e->code == ABS_MT_SLOT)
      slot = e->value;
    if (slot < 0 || slot > 15)
      return;
    if (e->code == ABS_MT_TRACKING_ID) {
      fingers[slot].down = e->value >= 0;
      if (fingers[slot].down)
        lastDown = slot;
    } else if (e->code == ABS_MT_POSITION_X || e->code == ABS_MT_POSITION_Y)
      fingers[slot].at[e->code == ABS_MT_POSITION_Y] = e->value;
  } else if (!touchMany && e->type == EV_ABS && (e->code == ABS_X || e->code == ABS_Y))
    fingers[0].at[e->code == ABS_Y] = e->value;
  else if (!touchMany && e->type == EV_KEY && e->code == BTN_TOUCH) {
    fingers[0].down = e->value != 0;
    if (fingers[0].down)
      lastDown = 0;
  }
}
/* ArmadaOS's devices all name it bottom_touchscreen. POCKET_SECOND_TOUCH picks another: a device file, or a part of its
 * name or its place in /sys (as main.c's touch_is_second). */
static void touch_open(void) {
  const char *want = getenv("POCKET_SECOND_TOUCH"), *said = getenv("ARMADA_SECONDARY_TOUCHSCREEN");
  char found[300] = "", name[128] = "";
  if (want && *want == '/' && !access(want, R_OK))
    snprintf(found, sizeof found, "%s", want);
  DIR *d = found[0] ? NULL : opendir("/sys/class/input");
  for (struct dirent *e; d && !found[0] && (e = readdir(d));) {
    char path[320], real[PATH_MAX] = "";
    if (strncmp(e->d_name, "event", 5))
      continue;
    snprintf(path, sizeof path, "/sys/class/input/%s/device/name", e->d_name);
    FILE *f = fopen(path, "r");
    const bool named = f && fgets(name, sizeof name, f);
    if (f)
      fclose(f);
    if (!named)
      continue;
    name[strcspn(name, "\n")] = 0;
    snprintf(path, sizeof path, "/sys/class/input/%s/device", e->d_name);
    if (!realpath(path, real))
      real[0] = 0;
    if (want && *want ? strstr(name, want) || strstr(real, want)
                      : !strcmp(name, said && *said ? said : "bottom_touchscreen"))
      snprintf(found, sizeof found, "/dev/input/%s", e->d_name);
  }
  if (d)
    closedir(d);
  // Straight to the kernel: under Steam its overlay (preloaded) answers open() with "No such device" for anything
  // SDL_GAMECONTROLLER_IGNORE_DEVICES names, and Steam names 0x0000/0x0000, the Thor's touch screens' ids.
  if (!found[0] || (touchFd = (int)syscall(SYS_openat, AT_FDCWD, found, O_RDONLY | O_NONBLOCK | O_CLOEXEC)) < 0) {
    LOG("no touch: %s%s%s\n", found[0] ? found : "its touch screen wasn't found", found[0] ? ": " : "",
        found[0] ? strerror(errno) : "");
    return;
  }
  struct input_absinfo a[2] = {{0}, {0}};
  touchMany = !ioctl(touchFd, EVIOCGABS(ABS_MT_POSITION_X), &a[0]) && !ioctl(touchFd, EVIOCGABS(ABS_MT_POSITION_Y), &a[1]) &&
              a[0].maximum > a[0].minimum;
  if (!touchMany && (ioctl(touchFd, EVIOCGABS(ABS_X), &a[0]) || ioctl(touchFd, EVIOCGABS(ABS_Y), &a[1]))) {
    LOG("no touch: %s is no touch screen\n", found);
    close(touchFd);
    touchFd = -1;
    return;
  }
  for (int i = 0; i < 2; i++)
    touchAxis[i].min = a[i].minimum, touchAxis[i].max = a[i].maximum;
  // It reports the panel's own rows, so it's turned with the picture. One whose long side is the picture's was turned by
  // its driver already.
  const int sx = a[0].maximum - a[0].minimum, sy = a[1].maximum - a[1].minimum;
  touchUpright = turn % 180 && sx != sy && (sx > sy) == (upright_w() > upright_h());
  touch_forget();
  held = -1;
  slot = touchHead = touchCount = 0;
  touchLost = false;
  LOG("touch from %s, %dx%d%s\n", found, sx + 1, sy + 1, touchUpright ? ", already upright" : "");
}
enum panel_touch second_panel_touch(int *x, int *y) {
  struct input_event e[32];
  ssize_t n;
  while (!touchCount && touchFd >= 0) {
    n = read(touchFd, e, sizeof e);
    if (n < (ssize_t)sizeof *e) {
      if (n < 0 && errno == ENODEV) {
        close(touchFd);
        touchFd = -1;
      }
      return PANEL_TOUCH_NONE;
    }
    for (int i = 0; i < (int)(n / (ssize_t)sizeof *e); i++)
      touch_input(&e[i]);
  }
  if (!touchCount)
    return PANEL_TOUCH_NONE;
  const enum panel_touch act = touches[touchHead].act;
  *x = touches[touchHead].x, *y = touches[touchHead].y;
  touchHead = (touchHead + 1) % 64;
  touchCount--;
  return act;
}

/* ---- the whole ---- */
static void panel_dark(void) { // the lease goes back, the connection stays: it can be asked for again
  const long long end = now_ms() + 60;
  while (lit && flipping && now_ms() < end) {
    struct pollfd p = {leaseFd, POLLIN, 0};
    poll(&p, 1, 20);
    flip_events();
  }
  for (int i = 0; leaseFd >= 0 && i < 2; i++)
    buffer_free(&buffers[i]);
  if (leaseFd >= 0)
    close(leaseFd);
  leaseFd = -1;
  if (leaseObject)
    wl_send(leaseObject, 0, NULL, 0);
  leaseObject = 0;
  asking = lit = flipping = pictureNew = modeNeeded = troubleSaid = false;
  picture = NULL;
  if (touchFd >= 0)
    close(touchFd);
  touchFd = -1;
  touchCount = 0;
}
static bool panel_light(void) {
  struct drm_set_client_cap atomic = {.capability = DRM_CLIENT_CAP_ATOMIC, .value = 1};
  const char *failed = NULL;
  connectorId = offered_panel() ? offered_panel()->id : 0;
  if (drm(DRM_IOCTL_SET_CLIENT_CAP, &atomic))
    failed = "atomic mode setting";
  else if (!find_mode())
    failed = "the panel's mode";
  else if (!find_objects())
    failed = "the lease's CRTC and plane";
  else if (!buffer_make(&buffers[0]) || !buffer_make(&buffers[1]))
    failed = "the pictures' memory";
  else if (commit(&buffers[0], true))
    failed = "turning it on";
  if (failed) {
    LOG("%s failed: %s\n", failed, strerror(errno));
    panel_dark();
    asks = ASKS; // the next try would fail the same way
    return false;
  }
  turn = panel_turn();
  shown = 0;
  lit = true;
  asks = 1; // taken back later, it's asked for as often again
  LOG("%s is ours: %dx%d, turned %d, %s\n", offered_panel()->name, mode.hdisplay, mode.vdisplay, turn, mode.name);
  touch_open();
  return true;
}
/* gamescope's answer, if it came. */
static void lease_answer(void) {
  if (leaseFd >= 0 && !lit) {
    asking = false;
    panel_light();
  } else if (refused || (asking && now_ms() - askAt > ANSWER_MS * 2)) {
    LOG("%s\n", lit ? "gamescope took the panel back" : "gamescope didn't give the panel (something else has it)");
    refused = false;
    panel_dark();
    askAt = now_ms();
  }
}
bool second_panel_open(int *w, int *h) {
  if (!lit && !asks && second_panel_offered()) { // asked already: second_panel_poll goes on with it, and nothing waits
    const long long end = now_ms() + ANSWER_MS;
    for (lease_ask(); asking && now_ms() < end;) {
      wl_read((int)(end - now_ms()));
      lease_answer();
    }
  }
  if (lit)
    *w = upright_w(), *h = upright_h();
  return lit;
}
bool second_panel_poll(void) {
  if (wl < 0 && !lit)
    return false;
  if (!wl_read(0)) { // gamescope has gone, and the lease with it
    if (lit || leaseFd >= 0)
      panel_dark();
    return false;
  }
  lease_answer();
  if (!lit && !asking && asks > 0 && asks < ASKS && now_ms() - askAt > ASK_AGAIN_MS)
    lease_ask();
  draw();
  return lit;
}
void second_panel_show(const uint32_t *px, int stride) {
  if (!lit)
    return;
  picture = px, pictureStride = stride;
  pictureNew = true;
  draw();
}
void second_panel_close(void) {
  panel_dark();
  asks = 0;
}
#endif
#endif
