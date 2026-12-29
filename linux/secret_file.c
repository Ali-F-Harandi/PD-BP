#include "secret_file.h"

#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#ifdef _WIN32
#include <windows.h>
#include <wincrypt.h>
#else
#include <errno.h>
#include <fcntl.h>
#include <sys/stat.h>
#include <unistd.h>
#ifdef __linux__
#include <sys/vfs.h>
#endif
#endif
#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

// The second line of a file whose password isn't as typed: how it's kept, then hex.
static const char MARK_ACCOUNT[] = "pokedaisy-account:", MARK_KEY[] = "pokedaisy-key:";
enum { HEX_MAX = 4096 };

static void wipe(void *p, size_t n) {
  volatile unsigned char *b = p;
  while (n--)
    *b++ = 0;
}

static void to_hex(char *out, const unsigned char *in, size_t n) {
  for (size_t i = 0; i < n; i++)
    snprintf(out + 2 * i, 3, "%02x", in[i]);
}
/* The bytes, or 0 for anything that isn't hex all through or doesn't fit. */
static size_t from_hex(unsigned char *out, size_t max, const char *hex) {
  const size_t len = strlen(hex);
  if (!len || len % 2 || len / 2 > max || strspn(hex, "0123456789abcdef") != len)
    return 0;
  for (size_t i = 0; i < len / 2; i++) {
    unsigned v = 0;
    sscanf(hex + 2 * i, "%2x", &v);
    out[i] = (unsigned char)v;
  }
  return len / 2;
}

/* A file of the user's own, written beside the old one and moved over it. */
static bool write_private(const char *path, const char *text) {
  char tmp[PATH_MAX + 64];
  if (snprintf(tmp, sizeof tmp, "%s.tmp", path) >= (int)sizeof tmp)
    return false;
  remove(tmp);
#ifdef _WIN32
  FILE *f = fopen(tmp, "wb");
#else
  const int fd = open(tmp, O_WRONLY | O_CREAT | O_EXCL, 0600);
  FILE *f = fd >= 0 ? fdopen(fd, "w") : NULL;
#endif
  if (!f)
    return false;
  bool ok = fputs(text, f) >= 0 && fflush(f) == 0;
#ifndef _WIN32
  ok = ok && fsync(fileno(f)) == 0;
#endif
  ok = !fclose(f) && ok;
#ifdef _WIN32
  ok = ok && MoveFileExA(tmp, path, MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH);
#else
  ok = ok && rename(tmp, path) == 0;
#endif
  if (!ok)
    remove(tmp);
  return ok;
}

#ifndef _WIN32
/* The key's file; [make] creates its folder. false when there's no home for it, or one that's gone at the next start. */
static bool key_path(char *out, size_t len, const char *name, bool make) {
  const char *config = getenv("XDG_CONFIG_HOME"), *home = getenv("HOME");
  char dir[PATH_MAX];
  if (config && config[0] == '/') {
    if (snprintf(dir, sizeof dir, "%s", config) >= (int)sizeof dir)
      return false;
  } else if (!home || home[0] != '/' || !home[1] || snprintf(dir, sizeof dir, "%s/.config", home) >= (int)sizeof dir)
    return false;
  if (make)
    mkdir(dir, 0700);
  const size_t used = strlen(dir);
  if (snprintf(dir + used, sizeof dir - used, "/pokedaisy") >= (int)(sizeof dir - used))
    return false;
  if (make && mkdir(dir, 0700) && errno != EEXIST)
    return false;
#ifdef __linux__
  struct statfs fs;
  if (make && (statfs(dir, &fs) || (unsigned long)fs.f_type == 0x01021994ul /* tmpfs */ || (unsigned long)fs.f_type == 0x858458f6ul /* ramfs */ ||
               (unsigned long)fs.f_type == 0x794c7630ul /* overlayfs: a firmware's read-only home, its changes in memory */))
    return false;
#endif
  return snprintf(out, len, "%s/%s.key", dir, name) < (int)len;
}

static bool random_bytes(unsigned char *out, size_t n) {
  FILE *f = fopen("/dev/urandom", "rb");
  const bool ok = f && fread(out, 1, n, f) == n;
  if (f)
    fclose(f);
  return ok;
}
#endif

/* [secret] as the file's second line, not as typed. false where that can't be done. */
static bool lock(char *out, size_t len, const char *name, const char *secret) {
  unsigned char block[SECRET_MAX] = {0};
  snprintf((char *)block, sizeof block, "%s", secret); // always the whole block: its length tells nothing
  bool ok = false;
#ifdef _WIN32
  (void)name;
  DATA_BLOB in = {sizeof block, block}, kept = {0};
  if (CryptProtectData(&in, L"PokeDaisy sign-in", NULL, NULL, NULL, CRYPTPROTECT_UI_FORBIDDEN, &kept)) {
    if (sizeof MARK_ACCOUNT + 2 * (size_t)kept.cbData <= len) {
      to_hex(out + snprintf(out, len, "%s", MARK_ACCOUNT), kept.pbData, kept.cbData);
      ok = true;
    }
    LocalFree(kept.pbData);
  }
#else
  char path[PATH_MAX + 64], text[2 * SECRET_MAX + 2];
  unsigned char key[SECRET_MAX];
  if (sizeof MARK_KEY + 2 * sizeof block <= len && key_path(path, sizeof path, name, true) && random_bytes(key, sizeof key)) {
    to_hex(text, key, sizeof key);
    strcat(text, "\n");
    if (write_private(path, text)) {
      for (size_t i = 0; i < sizeof block; i++)
        block[i] ^= key[i];
      to_hex(out + snprintf(out, len, "%s", MARK_KEY), block, sizeof block);
      ok = true;
    }
  }
  wipe(key, sizeof key);
  wipe(text, sizeof text);
#endif
  wipe(block, sizeof block);
  return ok;
}

static bool unlock(const char *line, const char *name, char *secret, size_t len) {
  bool ok = false;
#ifdef _WIN32
  (void)name;
  unsigned char kept[HEX_MAX / 2];
  const size_t n = strncmp(line, MARK_ACCOUNT, sizeof MARK_ACCOUNT - 1) ? 0 : from_hex(kept, sizeof kept, line + sizeof MARK_ACCOUNT - 1);
  DATA_BLOB in = {(DWORD)n, kept}, out = {0};
  if (n && CryptUnprotectData(&in, NULL, NULL, NULL, NULL, CRYPTPROTECT_UI_FORBIDDEN, &out)) {
    if (out.cbData == SECRET_MAX && !out.pbData[SECRET_MAX - 1] && strlen((char *)out.pbData) < len) {
      snprintf(secret, len, "%s", (char *)out.pbData);
      ok = true;
    }
    SecureZeroMemory(out.pbData, out.cbData);
    LocalFree(out.pbData);
  }
#else
  char path[PATH_MAX + 64], text[2 * SECRET_MAX + 4] = "";
  unsigned char block[SECRET_MAX], key[SECRET_MAX];
  if (!strncmp(line, MARK_KEY, sizeof MARK_KEY - 1) && from_hex(block, sizeof block, line + sizeof MARK_KEY - 1) == sizeof block &&
      key_path(path, sizeof path, name, false)) {
    FILE *f = fopen(path, "r");
    if (f) {
      if (fgets(text, sizeof text, f))
        text[strcspn(text, "\r\n")] = 0;
      fclose(f);
    }
    if (from_hex(key, sizeof key, text) == sizeof key) {
      for (size_t i = 0; i < sizeof block; i++)
        block[i] ^= key[i];
      // Zeros to the end of the block: a key from another save gives noise there instead.
      const void *end = memchr(block, 0, sizeof block);
      size_t at = end ? (size_t)((const unsigned char *)end - block) : sizeof block;
      ok = at > 0 && at < sizeof block && at < len;
      for (size_t i = at; ok && i < sizeof block; i++)
        ok = !block[i];
      if (ok)
        snprintf(secret, len, "%s", (char *)block);
    }
  }
  wipe(block, sizeof block);
  wipe(key, sizeof key);
  wipe(text, sizeof text);
#endif
  return ok;
}

bool secret_file_save(const char *path, const char *name, const char *user, const char *secret) {
  if (!user[0]) {
    remove(path);
#ifndef _WIN32
    char key[PATH_MAX + 64];
    if (key_path(key, sizeof key, name, false))
      remove(key);
#endif
    return true;
  }
  static char line[HEX_MAX + 64], text[HEX_MAX + 512];
  if (strlen(secret) >= SECRET_MAX)
    return false;
  if (!lock(line, sizeof line, name, secret))
    snprintf(line, sizeof line, "%s", secret);
  const bool ok = snprintf(text, sizeof text, "%s\n%s\n", user, line) < (int)sizeof text && write_private(path, text);
  wipe(line, sizeof line);
  wipe(text, sizeof text);
  return ok;
}

bool secret_file_load(const char *path, const char *name, char *user, size_t userLen, char *secret, size_t secretLen, bool *plain) {
  static char line[HEX_MAX + 64];
  user[0] = secret[0] = 0;
  *plain = false;
  FILE *f = fopen(path, "r");
  if (!f)
    return false;
  if (fgets(user, (int)userLen, f) && fgets(line, sizeof line, f)) {
    user[strcspn(user, "\r\n")] = 0;
    line[strcspn(line, "\r\n")] = 0;
    if (!strncmp(line, MARK_ACCOUNT, sizeof MARK_ACCOUNT - 1) || !strncmp(line, MARK_KEY, sizeof MARK_KEY - 1)) {
      if (!unlock(line, name, secret, secretLen))
        secret[0] = 0;
    } else if (line[0] && strlen(line) < secretLen) {
      snprintf(secret, secretLen, "%s", line);
      *plain = true;
    }
  }
  fclose(f);
  wipe(line, sizeof line);
  if (!user[0] || !secret[0]) {
    user[0] = secret[0] = 0;
    return false;
  }
  return true;
}
