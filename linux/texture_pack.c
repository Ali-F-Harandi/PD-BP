/* A 3DS game's texture pack: see texture_pack.h. */
#define _FILE_OFFSET_BITS 64
#include "texture_pack.h"

#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <unistd.h>

#include "pd_fs.h"
#include "zlib.h"

#ifdef _WIN32
#define pk_seek _fseeki64
#define pk_tell _ftelli64
#else
#define pk_seek fseeko
#define pk_tell ftello
#endif

#define MAX_TEXTURES 60000
#define MAX_ENTRIES 65534u
#define MAX_TEXTURE (64u << 20)
#define MAX_PACK ((uint64_t)4 << 30)
#define MAX_JSON (4u << 20)
#define MAX_DEPTH 8
#define CHUNK 65536u

static unsigned le16(const unsigned char *p) { return (unsigned)p[0] | (unsigned)p[1] << 8; }
static uint32_t le32(const unsigned char *p) { return (uint32_t)le16(p) | (uint32_t)le16(p + 2) << 16; }

uint64_t n3ds_title_id(const char *path) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return 0;
  unsigned char h[0x200];
  long ncch = -1;
  if (fread(h, 1, sizeof h, f) == sizeof h) {
    if (!memcmp(h + 0x100, "NCCH", 4))
      ncch = 0;
    else if (!memcmp(h + 0x100, "NCSD", 4) && le32(h + 0x120) < 0x100000)
      ncch = (long)le32(h + 0x120) * 0x200;
  }
  unsigned char id[8];
  bool ok = ncch >= 0 && !fseek(f, ncch + 0x118, SEEK_SET) && fread(id, 1, 8, f) == 8;
  fclose(f);
  return ok ? (uint64_t)le32(id + 4) << 32 | le32(id) : 0;
}

#define ZEROS "00000000000000000000000000000000" // the ids of the console Azahar is, both of them
bool n3ds_save_main(const char *saves, uint64_t title, char *out, size_t size) {
  return title && snprintf(out, size, "%s/Azahar/sdmc/Nintendo 3DS/" ZEROS "/" ZEROS "/title/%08x/%08x/data/00000001/main", saves,
                           (unsigned)(title >> 32), (unsigned)title) < (int)size;
}

static bool folder_of(const char *root, uint64_t title, char *out, size_t size) {
  return title && snprintf(out, size, "%s/load/textures/%016llX", root, (unsigned long long)title) < (int)size;
}

static bool is_texture(const char *path) {
  const char *name = strrchr(path, '/');
  name = name ? name + 1 : path;
  const char *ext = strrchr(name, '.');
  return !strncmp(name, "tex1_", 5) && ext && (!strcasecmp(ext, ".png") || !strcasecmp(ext, ".dds"));
}

// Everything under [dir]: counted (textures only), or taken away with the folder itself.
static int walk(const char *dir, bool take, uint64_t *bytes, int depth) {
  DIR *d = depth <= MAX_DEPTH + 1 ? opendir(dir) : NULL;
  if (!d)
    return 0;
  int n = 0;
  char path[PATH_MAX];
  for (struct dirent *e; (e = readdir(d));) {
    if (!strcmp(e->d_name, ".") || !strcmp(e->d_name, "..") ||
        snprintf(path, sizeof path, "%s/%s", dir, e->d_name) >= (int)sizeof path)
      continue;
    struct stat st;
#ifdef _WIN32
    if (stat(path, &st))
      continue;
#else
    if (lstat(path, &st)) // a link is the player's own: never followed
      continue;
#endif
    if (S_ISDIR(st.st_mode))
      n += walk(path, take, bytes, depth + 1);
    else if (take)
      remove(path);
    else if (S_ISREG(st.st_mode) && is_texture(e->d_name)) {
      n++;
      if (bytes)
        *bytes += (uint64_t)st.st_size;
    }
  }
  closedir(d);
  if (take)
    rmdir(dir);
  return n;
}

int texture_pack_installed(const char *root, uint64_t title, uint64_t *bytes) {
  char dir[PATH_MAX];
  if (bytes)
    *bytes = 0;
  return folder_of(root, title, dir, sizeof dir) ? walk(dir, false, bytes, 0) : 0;
}

bool texture_pack_remove(const char *root, uint64_t title) {
  char dir[PATH_MAX];
  if (!folder_of(root, title, dir, sizeof dir))
    return false;
  walk(dir, true, NULL, 0);
  return access(dir, F_OK) != 0;
}

// The zip's central directory (free it), its size and how many entries. Zip64 (a pack past 4 GB, or 65,535 entries): NULL.
static unsigned char *directory(FILE *f, uint32_t *size, unsigned *count) {
  if (pk_seek(f, 0, SEEK_END))
    return NULL;
  const int64_t len = pk_tell(f);
  const int64_t n = len < 65557 ? len : 65557;
  unsigned char *tail = malloc(65557), *dir = NULL;
  if (tail && n >= 22 && !pk_seek(f, len - n, SEEK_SET) && fread(tail, 1, (size_t)n, f) == (size_t)n)
    for (int64_t i = n - 22; i >= 0 && !dir; i--) {
      if (le32(tail + i) != 0x06054b50u)
        continue;
      const uint32_t bytes = le32(tail + i + 12), at = le32(tail + i + 16);
      if (bytes > (64u << 20) || (int64_t)at + bytes > len || le16(tail + i + 10) > MAX_ENTRIES)
        continue;
      dir = malloc(bytes ? bytes : 1);
      if (dir && (pk_seek(f, at, SEEK_SET) || fread(dir, 1, bytes, f) != bytes)) {
        free(dir);
        dir = NULL;
        break;
      }
      *size = bytes;
      *count = le16(tail + i + 10);
    }
  free(tail);
  return dir;
}

struct entry {
  char name[1024];
  uint32_t crc, packed, size, offset;
  unsigned method, flags;
};
// The directory's entry at [*p], which moves on; false at the end (or where it stops making sense: [*bad]).
static bool next_entry(const unsigned char *dir, uint32_t size, uint32_t *p, struct entry *e, bool *bad) {
  if (*p + 46 > size || le32(dir + *p) != 0x02014b50u) {
    *bad = *p != size;
    return false;
  }
  const unsigned char *h = dir + *p;
  const uint32_t nameLen = le16(h + 28), next = 46 + nameLen + le16(h + 30) + le16(h + 32);
  if (next > size - *p) {
    *bad = true;
    return false;
  }
  *p += next;
  *e = (struct entry){.crc = le32(h + 16), .packed = le32(h + 20), .size = le32(h + 24), .offset = le32(h + 42),
                      .method = le16(h + 10), .flags = le16(h + 8)};
  if (nameLen < sizeof e->name && !memchr(h + 46, 0, nameLen)) { // else no name: passed over
    memcpy(e->name, h + 46, nameLen);
    // Windows' own zipper writes names in a DOS code page without saying so (and \ for /): a folder's name is all that
    // can hold such a letter, and nothing reads it.
    for (uint32_t i = 0; i < nameLen; i++) {
      unsigned char c = (unsigned char)e->name[i];
      if (c == '\\')
        e->name[i] = '/';
      else if (c < 0x20 || strchr(":*?\"<>|", c) || (c >= 0x80 && !(e->flags & 0x800)))
        e->name[i] = '_';
    }
  }
  return true;
}

// Where an entry lands under [base]: its own folders, made as needed. Nothing may leave the pack's folder.
static enum texture_pack_result place(const char *base, const char *name, char *out, size_t size) {
  size_t n = (size_t)snprintf(out, size, "%s", base);
  int parts = 0;
  for (const char *p = name; *p;) {
    size_t len = strcspn(p, "/");
    if (len && !(len == 1 && *p == '.')) {
      if ((len == 2 && p[0] == '.' && p[1] == '.') || ++parts > MAX_DEPTH)
        return TEXTURE_PACK_DAMAGED;
      if (parts > 1 && pd_mkdir(out) && access(out, F_OK))
        return TEXTURE_PACK_FAILED;
      const int wrote = n < size ? snprintf(out + n, size - n, "/%.*s", (int)len, p) : -1;
      if (wrote < 0 || (size_t)wrote >= size - n)
        return TEXTURE_PACK_FAILED;
      n += (size_t)wrote;
      // Windows drops a name's last dots and spaces, so one ending in them would land elsewhere.
      if (out[n - 1] == '.' || out[n - 1] == ' ')
        out[n - 1] = '_';
    }
    p += len + (p[len] == '/');
  }
  return parts ? TEXTURE_PACK_OK : TEXTURE_PACK_DAMAGED;
}

// The entry's bytes to [out], or into [mem] (its size there). A zip can lie about a size: what comes out is counted.
static enum texture_pack_result unpack(FILE *f, const struct entry *e, FILE *out, unsigned char *mem) {
  unsigned char h[30];
  if (pk_seek(f, e->offset, SEEK_SET) || fread(h, 1, sizeof h, f) != sizeof h || le32(h) != 0x04034b50u ||
      pk_seek(f, (int64_t)e->offset + 30 + le16(h + 26) + le16(h + 28), SEEK_SET))
    return TEXTURE_PACK_DAMAGED;
  static unsigned char in[CHUNK], room[CHUNK];
  z_stream z = {0};
  const bool packed = e->method == Z_DEFLATED;
  if (packed && inflateInit2(&z, -MAX_WBITS) != Z_OK)
    return TEXTURE_PACK_FAILED;
  uint32_t left = e->packed, done = 0;
  uLong crc = crc32(0, NULL, 0);
  enum texture_pack_result result = TEXTURE_PACK_OK;
  for (bool end = !packed && !left; !end && result == TEXTURE_PACK_OK;) {
    size_t n;
    const unsigned char *data = room;
    if ((!packed || !z.avail_in) && left) {
      const size_t want = left < CHUNK ? left : CHUNK;
      if (fread(in, 1, want, f) != want) {
        result = TEXTURE_PACK_DAMAGED;
        break;
      }
      left -= (uint32_t)want;
      z.next_in = in;
      z.avail_in = (uInt)want;
    }
    if (!packed) {
      n = z.avail_in;
      data = in;
      end = !left;
    } else {
      z.next_out = room;
      z.avail_out = CHUNK;
      const int r = inflate(&z, Z_NO_FLUSH);
      n = CHUNK - z.avail_out;
      end = r == Z_STREAM_END;
      if (!end && (r != Z_OK || (!n && !z.avail_in && !left)))
        result = TEXTURE_PACK_DAMAGED;
    }
    if (n > e->size - done)
      result = TEXTURE_PACK_DAMAGED;
    if (result != TEXTURE_PACK_OK)
      break;
    crc = crc32(crc, data, (uInt)n);
    if (mem)
      memcpy(mem + done, data, n);
    else if (fwrite(data, 1, n, out) != n)
      result = TEXTURE_PACK_FAILED;
    done += (uint32_t)n;
  }
  if (packed)
    inflateEnd(&z);
  if (result == TEXTURE_PACK_OK && (done != e->size || (uint32_t)crc != e->crc))
    result = TEXTURE_PACK_DAMAGED;
  return result;
}

static bool is_json(const char *path) {
  const char *name = strrchr(path, '/');
  return !strcmp(name ? name + 1 : path, "pack.json");
}
static int slashes(const char *s) {
  int n = 0;
  for (; *s; s++)
    n += *s == '/';
  return n;
}
/* pack.json as Azahar's own parser has to find it: an object whose "options" object has the three settings it reads
 * without checking, strings closed and brackets matching. Anything else is left out, and Azahar goes by its defaults. */
static bool json_usable(const unsigned char *s, uint32_t n) {
  char stack[64];
  int depth = 0;
  static const char *const READ[3] = {"skip_mipmap", "flip_png_files", "use_new_hash"};
  unsigned found = 0;
  bool options = false, ended = false; // options: the object open at depth 2 is "options"
  uint32_t i = n >= 3 && s[0] == 0xEF && s[1] == 0xBB && s[2] == 0xBF ? 3 : 0;
  for (; i < n; i++) {
    const unsigned char c = s[i];
    if (c == ' ' || c == '\t' || c == '\r' || c == '\n')
      continue;
    if (ended || (!depth && c != '{'))
      return false;
    if (c == '"') {
      const uint32_t from = ++i;
      while (i < n && s[i] != '"') {
        if (s[i] < 0x20)
          return false;
        i += s[i] == '\\' ? 2 : 1;
      }
      if (i >= n)
        return false;
      uint32_t at = i + 1;
      while (at < n && strchr(" \t\r\n", s[at]) && s[at])
        at++;
      if (at >= n || s[at] != ':')
        continue;
      at++;
      while (at < n && s[at] && strchr(" \t\r\n", s[at]))
        at++;
      if (depth == 1)
        options = i - from == 7 && !memcmp(s + from, "options", 7) && at < n && s[at] == '{';
      for (int k = 0; depth == 2 && options && k < 3; k++)
        if (i - from == strlen(READ[k]) && !memcmp(s + from, READ[k], i - from) &&
            ((n - at > 4 && !memcmp(s + at, "true", 4)) || (n - at > 5 && !memcmp(s + at, "false", 5))))
          found |= 1u << k;
    } else if (c == '{' || c == '[') {
      if (depth == (int)sizeof stack)
        return false;
      stack[depth++] = c == '{' ? '}' : ']';
    } else if (c == '}' || c == ']') {
      if (stack[--depth] != (char)c)
        return false;
      ended = !depth;
    }
  }
  return ended && found == 7;
}

enum texture_pack_result texture_pack_install(const char *zip, const char *root, uint64_t title, void (*progress)(int percent)) {
  char dir[PATH_MAX], fresh[PATH_MAX + 8], path[PATH_MAX + 1100];
  if (!folder_of(root, title, dir, sizeof dir))
    return TEXTURE_PACK_FAILED;
  snprintf(fresh, sizeof fresh, "%s.new", dir);
  FILE *f = fopen(zip, "rb");
  if (!f)
    return TEXTURE_PACK_FAILED;
  uint32_t size = 0;
  unsigned count = 0;
  unsigned char *list = directory(f, &size, &count);
  enum texture_pack_result result = list ? TEXTURE_PACK_OK : TEXTURE_PACK_DAMAGED;
  struct entry *e = malloc(sizeof *e), *json = malloc(sizeof *json);
  bool bad = false, hasJson = false;
  int textures = 0;
  uint64_t total = 0;
  if (!e || !json)
    result = TEXTURE_PACK_FAILED;
  for (uint32_t p = 0; result == TEXTURE_PACK_OK && next_entry(list, size, &p, e, &bad);) {
    if (!strncmp(e->name, "__MACOSX/", 9))
      continue;
    if (is_texture(e->name)) {
      textures++;
      total += e->size;
      if (textures > MAX_TEXTURES || e->size > MAX_TEXTURE || total > MAX_PACK)
        result = TEXTURE_PACK_TOO_BIG;
      if ((e->flags & 1) || (e->method != 0 && e->method != Z_DEFLATED))
        result = TEXTURE_PACK_DAMAGED;
    } else if (is_json(e->name) && e->size && e->size <= MAX_JSON && !(e->flags & 1) && (!hasJson || slashes(e->name) < slashes(json->name))) {
      *json = *e; // the pack's own settings: the one nearest the zip's top
      hasJson = true;
    }
  }
  if (result == TEXTURE_PACK_OK && bad)
    result = TEXTURE_PACK_DAMAGED;
  if (result == TEXTURE_PACK_OK && !textures)
    result = TEXTURE_PACK_NONE;
  if (result == TEXTURE_PACK_OK) {
    walk(fresh, true, NULL, 0); // one left half done
    static const char *const FOLDERS[] = {"", "/load", "/load/textures"};
    for (int i = 0; i < 3; i++) {
      snprintf(path, sizeof path, "%s%s", root, FOLDERS[i]);
      pd_mkdir(path);
    }
    if (pd_mkdir(fresh))
      result = TEXTURE_PACK_FAILED;
  }
  if (result == TEXTURE_PACK_OK && hasJson) {
    unsigned char *text = malloc(json->size);
    if (text && unpack(f, json, NULL, text) == TEXTURE_PACK_OK && json_usable(text, json->size)) {
      snprintf(path, sizeof path, "%s/pack.json", fresh);
      FILE *out = fopen(path, "wb");
      if (!out || fwrite(text, 1, json->size, out) != json->size)
        result = TEXTURE_PACK_FAILED;
      if (out && fclose(out))
        result = TEXTURE_PACK_FAILED;
    }
    free(text);
  }
  uint64_t done = 0;
  int said = -1;
  for (uint32_t p = 0; result == TEXTURE_PACK_OK && next_entry(list, size, &p, e, &bad);) {
    if (!is_texture(e->name) || !strncmp(e->name, "__MACOSX/", 9))
      continue;
    result = place(fresh, e->name, path, sizeof path);
    if (result != TEXTURE_PACK_OK)
      break;
    FILE *out = fopen(path, "wb");
    if (!out) {
      result = TEXTURE_PACK_FAILED;
      break;
    }
    result = unpack(f, e, out, NULL);
    if (fclose(out) && result == TEXTURE_PACK_OK)
      result = TEXTURE_PACK_FAILED;
    done += e->size;
    const int percent = total ? (int)(done * 100 / total) : 100;
    if (progress && percent != said)
      progress(said = percent);
  }
  if (result == TEXTURE_PACK_OK) {
    walk(dir, true, NULL, 0);
    if (pd_rename(fresh, dir))
      result = TEXTURE_PACK_FAILED;
  }
  if (result != TEXTURE_PACK_OK && strlen(fresh) > 4)
    walk(fresh, true, NULL, 0);
  free(e);
  free(json);
  free(list);
  fclose(f);
  return result;
}
