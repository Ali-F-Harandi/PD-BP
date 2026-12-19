/* linux-second-panel-test's stand-in for the kernel: preloaded into the host, it answers the mode setting calls on the
 * leased "device" (a plain file the test passes as the lease, which holds the panel's two pictures) and the touch
 * screen's ranges. What it was asked goes to PD_PANEL_LOG. PD_PANEL_SIZE=WxH, PD_PANEL_WAY (the "panel orientation"),
 * PD_PANEL_DENY=FROM-TO (commits that fail with EACCES, as when another session has the screens). */
#define _GNU_SOURCE
#if __has_include(<drm/drm_mode.h>)
#include <drm/drm.h>
#include <drm/drm_mode.h>
#else
#include <libdrm/drm.h>
#include <libdrm/drm_mode.h>
#endif
#include <dlfcn.h>
#include <errno.h>
#include <linux/input.h>
#include <poll.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

enum { CONNECTOR = 36, PLANE = 49, OTHER_PLANE = 48, CRTC = 261, BLOB = 900 };
enum { P_DPMS = 1, P_WAY, P_CONN_CRTC, P_MODE, P_ACTIVE, P_PLANE }; // the plane's follow P_PLANE
static const char *const planeNames[] = {"type",  "FB_ID",  "CRTC_ID", "SRC_X",  "SRC_Y", "SRC_W",
                                         "SRC_H", "CRTC_X", "CRTC_Y",  "CRTC_W", "CRTC_H"};
static const char *const ways[] = {"Normal", "Upside Down", "Left Side Up", "Right Side Up"};
static struct stat panel;
static int havePanel, pending, commits, fbs, on;
static struct {
  int made, mapped, fb;
} buf[3];
static struct drm_mode_modeinfo blob;

static void say(const char *f, ...) {
  FILE *o = fopen(getenv("PD_PANEL_LOG"), "a");
  va_list a;
  va_start(a, f);
  vfprintf(o, f, a);
  va_end(a);
  fclose(o);
}
static void size(int *w, int *h) { sscanf(getenv("PD_PANEL_SIZE"), "%dx%d", w, h); }
static unsigned pitch(void) {
  int w, h;
  size(&w, &h);
  return (unsigned)(w * 4 + 255) & ~255u; // wider than the picture, as a GPU's are
}
static unsigned long bytes(void) {
  int w, h;
  size(&w, &h);
  return ((unsigned long)pitch() * h + 65535) & ~65535ul;
}
static int way(void) {
  for (int i = 0; i < 4; i++)
    if (getenv("PD_PANEL_WAY") && !strcmp(getenv("PD_PANEL_WAY"), ways[i]))
      return i;
  return -1;
}
static int no(int e) {
  errno = e;
  return -1;
}

static int atomic(const struct drm_mode_atomic *a) {
  const uint32_t *obj = (void *)(uintptr_t)a->objs_ptr, *n = (void *)(uintptr_t)a->count_props_ptr,
                 *prop = (void *)(uintptr_t)a->props_ptr;
  const uint64_t *v = (void *)(uintptr_t)a->prop_values_ptr;
  const int whole = (a->flags & DRM_MODE_ATOMIC_ALLOW_MODESET) != 0;
  int from = 0, to = 0, w, h, shown = 0, linked = 0, mode = 0, active = 0;
  size(&w, &h);
  commits++;
  if (getenv("PD_PANEL_DENY") && sscanf(getenv("PD_PANEL_DENY"), "%d-%d", &from, &to) == 2 && commits >= from && commits <= to) {
    say("denied\n");
    on = 0;
    return no(EACCES);
  }
  if (pending && !whole)
    return no(EBUSY);
  for (uint32_t i = 0; i < a->count_objs; i++)
    for (uint32_t k = 0; k < n[i]; k++, prop++, v++) {
      const uint32_t p = *prop;
      const char *name = obj[i] == PLANE && p >= P_PLANE && p < P_PLANE + 11 ? planeNames[p - P_PLANE] : "";
      if (obj[i] == CONNECTOR && p == P_CONN_CRTC && *v == CRTC)
        linked = 1;
      else if (obj[i] == CRTC && p == P_MODE && *v == BLOB)
        mode = 1;
      else if (obj[i] == CRTC && p == P_ACTIVE && *v == 1)
        active = 1;
      else if (!strcmp(name, "FB_ID") && *v >= 1 && *v <= 2 && buf[*v].fb)
        shown = (int)*v;
      else if ((!strcmp(name, "CRTC_ID") && *v == CRTC) || (!strcmp(name, "SRC_W") && *v == (uint64_t)w << 16) ||
               (!strcmp(name, "SRC_H") && *v == (uint64_t)h << 16) || (!strcmp(name, "CRTC_W") && *v == (uint64_t)w) ||
               (!strcmp(name, "CRTC_H") && *v == (uint64_t)h) || (strchr(name, 'X') && !*v) || (strchr(name, 'Y') && !*v))
        ;
      else {
        say("bad property %u of %u = %llu\n", p, obj[i], (unsigned long long)*v);
        return no(EINVAL);
      }
    }
  if (!shown || (whole && !(linked && mode && active)) || (!whole && !on))
    return no(EINVAL);
  if (whole)
    say("mode %dx%d on=%d\n", blob.hdisplay, blob.vdisplay, shown), on = 1;
  else
    say("flip on=%d\n", shown);
  if (a->flags & DRM_MODE_PAGE_FLIP_EVENT)
    pending = 1;
  return 0;
}

static int drm_call(unsigned long r, void *arg) {
  int w, h;
  size(&w, &h);
  switch (r) {
  case DRM_IOCTL_SET_CLIENT_CAP:
    return 0;
  case DRM_IOCTL_MODE_GETCONNECTOR: {
    struct drm_mode_get_connector *c = arg;
    struct drm_mode_modeinfo m[2] = {{.hdisplay = 640, .vdisplay = 480, .name = "640x480"},
                                     {.hdisplay = (uint16_t)w, .vdisplay = (uint16_t)h, .type = DRM_MODE_TYPE_PREFERRED}};
    if (c->connector_id != CONNECTOR)
      return no(ENOENT);
    if (c->count_modes >= 2)
      memcpy((void *)(uintptr_t)c->modes_ptr, m, sizeof m);
    c->count_modes = 2;
    return 0;
  }
  case DRM_IOCTL_MODE_GETRESOURCES: {
    struct drm_mode_card_res *c = arg;
    if (c->count_crtcs >= 1)
      *(uint32_t *)(uintptr_t)c->crtc_id_ptr = CRTC;
    c->count_crtcs = 1;
    return 0;
  }
  case DRM_IOCTL_MODE_GETPLANERESOURCES: {
    struct drm_mode_get_plane_res *c = arg;
    if (c->count_planes >= 2) {
      uint32_t *p = (void *)(uintptr_t)c->plane_id_ptr;
      p[0] = OTHER_PLANE, p[1] = PLANE;
    }
    c->count_planes = 2;
    return 0;
  }
  case DRM_IOCTL_MODE_GETPLANE: {
    struct drm_mode_get_plane *p = arg;
    p->possible_crtcs = p->plane_id == PLANE ? 1 : 2;
    return 0;
  }
  case DRM_IOCTL_MODE_OBJ_GETPROPERTIES: {
    struct drm_mode_obj_get_properties *q = arg;
    uint32_t ids[16];
    uint64_t values[16] = {0};
    uint32_t n = 0;
    if (q->obj_id == CONNECTOR) {
      ids[n++] = P_DPMS;
      if (way() >= 0)
        values[n] = (uint64_t)way(), ids[n++] = P_WAY;
      ids[n++] = P_CONN_CRTC;
    } else if (q->obj_id == CRTC)
      ids[n++] = P_MODE, ids[n++] = P_ACTIVE;
    else if (q->obj_id == PLANE)
      for (int i = 0; i < 11; i++)
        ids[n++] = P_PLANE + i;
    if (q->count_props >= n) {
      memcpy((void *)(uintptr_t)q->props_ptr, ids, n * 4);
      memcpy((void *)(uintptr_t)q->prop_values_ptr, values, n * 8);
    }
    q->count_props = n;
    return 0;
  }
  case DRM_IOCTL_MODE_GETPROPERTY: {
    struct drm_mode_get_property *p = arg;
    const uint32_t id = p->prop_id;
    const char *const own[] = {"", "DPMS", "panel orientation", "CRTC_ID", "MODE_ID", "ACTIVE"};
    if (id < 1 || id >= P_PLANE + 11)
      return no(ENOENT);
    snprintf(p->name, sizeof p->name, "%s", id < P_PLANE ? own[id] : planeNames[id - P_PLANE]);
    if (id == P_WAY) {
      if (p->count_enum_blobs >= 4) {
        struct drm_mode_property_enum *e = (void *)(uintptr_t)p->enum_blob_ptr;
        for (int i = 0; i < 4; i++) {
          e[i].value = (uint64_t)i;
          snprintf(e[i].name, sizeof e[i].name, "%s", ways[i]);
        }
      }
      p->count_enum_blobs = 4;
    }
    return 0;
  }
  case DRM_IOCTL_MODE_CREATE_DUMB: {
    struct drm_mode_create_dumb *d = arg;
    const int i = !buf[1].made ? 1 : !buf[2].made ? 2 : 0;
    if (!i || (int)d->width != w || (int)d->height != h || d->bpp != 32)
      return no(EINVAL);
    buf[i].made = 1;
    d->handle = (uint32_t)i, d->pitch = pitch(), d->size = bytes();
    return 0;
  }
  case DRM_IOCTL_MODE_MAP_DUMB: {
    struct drm_mode_map_dumb *m = arg;
    m->offset = (m->handle - 1) * bytes();
    return 0;
  }
  case DRM_IOCTL_MODE_ADDFB: {
    struct drm_mode_fb_cmd *f = arg;
    if (f->pitch != pitch() || f->depth != 24 || !buf[f->handle].made)
      return no(EINVAL);
    buf[f->handle].fb = 1;
    f->fb_id = f->handle;
    fbs++;
    return 0;
  }
  case DRM_IOCTL_MODE_RMFB:
    buf[*(uint32_t *)arg].fb = 0;
    fbs--;
    return 0;
  case DRM_IOCTL_MODE_DESTROY_DUMB:
    buf[((struct drm_mode_destroy_dumb *)arg)->handle].made = 0;
    if (!buf[1].made && !buf[2].made)
      say("freed, %d left\n", fbs);
    return 0;
  case DRM_IOCTL_MODE_CREATEPROPBLOB: {
    struct drm_mode_create_blob *b = arg;
    if (b->length != sizeof blob)
      return no(EINVAL);
    memcpy(&blob, (void *)(uintptr_t)b->data, sizeof blob);
    b->blob_id = BLOB;
    return 0;
  }
  case DRM_IOCTL_MODE_DESTROYPROPBLOB:
    return 0;
  case DRM_IOCTL_MODE_ATOMIC:
    return atomic(arg);
  }
  say("unknown call %lx\n", r);
  return no(EINVAL);
}

int ioctl(int fd, unsigned long r, ...) {
  va_list a;
  va_start(a, r);
  void *arg = va_arg(a, void *);
  va_end(a);
  if (_IOC_TYPE(r) == DRM_IOCTL_BASE) {
    if (!havePanel)
      havePanel = !fstat(fd, &panel);
    return drm_call(r, arg);
  }
  if (_IOC_TYPE(r) == 'E' && (r == EVIOCGABS(ABS_MT_POSITION_X) || r == EVIOCGABS(ABS_MT_POSITION_Y))) {
    int s[2];
    size(&s[0], &s[1]);
    *(struct input_absinfo *)arg = (struct input_absinfo){.maximum = s[r == EVIOCGABS(ABS_MT_POSITION_Y)] - 1};
    return 0;
  }
  return (int)syscall(SYS_ioctl, fd, r, arg);
}
ssize_t read(int fd, void *to, size_t n) { // a flip that's done is an event on the device
  struct stat s;
  if (havePanel && !fstat(fd, &s) && s.st_ino == panel.st_ino && s.st_dev == panel.st_dev) {
    struct drm_event_vblank e = {.base = {.type = DRM_EVENT_FLIP_COMPLETE, .length = sizeof e}};
    if (!pending || n < sizeof e)
      return no(EAGAIN);
    pending = 0;
    memcpy(to, &e, sizeof e);
    return sizeof e;
  }
  // The touch screen (a FIFO the test filled): one report every tenth look, from the thirtieth on, so a tap lasts a while.
  static int looks;
  if (n >= sizeof(struct input_event) && n % sizeof(struct input_event) == 0 && !fstat(fd, &s) && S_ISFIFO(s.st_mode)) {
    struct input_event *e = to;
    size_t got = 0;
    if (++looks < 30 || looks % 10)
      return no(EAGAIN);
    while ((got + 1) * sizeof *e <= n && syscall(SYS_read, fd, e + got, sizeof *e) == sizeof *e)
      if (e[got++].type == EV_SYN)
        break;
    return got ? (ssize_t)(got * sizeof *e) : no(EAGAIN);
  }
  return syscall(SYS_read, fd, to, n);
}
/* The host looks at gamescope's socket every frame. PD_PANEL_SLOW=MS: a headless run at a real game's pace, for what
 * takes seconds. */
int poll(struct pollfd *f, nfds_t n, int ms) {
  const char *slow = getenv("PD_PANEL_SLOW");
  struct sockaddr_un at = {0};
  socklen_t size = sizeof at;
  if (slow && !ms && n == 1 && !getpeername(f->fd, (struct sockaddr *)&at, &size) && strstr(at.sun_path, "gamescope-0"))
    usleep((useconds_t)atoi(slow) * 1000);
  struct timespec t = {ms / 1000, ms % 1000 * 1000000L};
  return (int)syscall(SYS_ppoll, f, n, ms < 0 ? NULL : &t, NULL, 0);
}
