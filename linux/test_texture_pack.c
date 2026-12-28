/* texture_pack.c: what a pack's zip may put in Azahar's folder, and what's refused. The zips are written here (stored). */
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

#include "pd_fs.h"
#include "texture_pack.h"
#include "zlib.h"

#define TITLE 0x0004000000055D00ull
static unsigned char zip[65536], dir[65536];
static size_t zipLen, dirLen;
static unsigned entries;

static void put(unsigned char *p, uint32_t v, int bytes) {
  for (int i = 0; i < bytes; i++)
    p[i] = (unsigned char)(v >> (8 * i));
}
static void add(const char *name, const char *data, bool badCrc) {
  const uint32_t n = (uint32_t)strlen(data), len = (uint32_t)strlen(name);
  const uint32_t crc = (uint32_t)crc32(0, (const Bytef *)data, n) ^ (badCrc ? 1 : 0);
  unsigned char *c = dir + dirLen, *l = zip + zipLen;
  memset(c, 0, 46);
  put(c, 0x02014b50, 4), put(c + 8, 0x800, 2), put(c + 16, crc, 4), put(c + 20, n, 4), put(c + 24, n, 4), put(c + 28, len, 2);
  put(c + 42, (uint32_t)zipLen, 4);
  memcpy(c + 46, name, len);
  dirLen += 46 + len;
  memset(l, 0, 30);
  put(l, 0x04034b50, 4), put(l + 14, crc, 4), put(l + 18, n, 4), put(l + 22, n, 4), put(l + 26, len, 2);
  memcpy(l + 30, name, len);
  memcpy(l + 30 + len, data, n);
  zipLen += 30 + len + n;
  entries++;
}
static const char *const ZIP = "texture-pack-test.zip", *const ROOT = "texture-pack-test";
static enum texture_pack_result install(void) {
  unsigned char end[22] = {0};
  put(end, 0x06054b50, 4), put(end + 8, entries, 2), put(end + 10, entries, 2), put(end + 12, (uint32_t)dirLen, 4);
  put(end + 16, (uint32_t)zipLen, 4);
  FILE *f = fopen(ZIP, "wb");
  assert(f && fwrite(zip, 1, zipLen, f) == zipLen && fwrite(dir, 1, dirLen, f) == dirLen && fwrite(end, 1, 22, f) == 22);
  fclose(f);
  zipLen = dirLen = entries = 0;
  return texture_pack_install(ZIP, ROOT, TITLE, NULL);
}
static bool there(const char *name) {
  char path[512];
  snprintf(path, sizeof path, "%s/load/textures/0004000000055D00/%s", ROOT, name);
  return !access(path, F_OK);
}

int main(void) {
  uint64_t bytes = 0;
  texture_pack_remove(ROOT, TITLE);
  // The pictures and the pack.json nearest the top; nothing else in the zip.
  add("Pack/sub/pack.json", "{\"options\":{}, \"name\":\"deep\"}", false);
  add("Pack/pack.json", "{\"name\":\"a \\\"b\\\"\", \"options\" : {\"x\":[1,2], \"skip_mipmap\": true,\n\"flip_png_files\":false,\"use_new_hash\" :true}}", false);
  add("Pack/a/tex1_8x8_0123456789ABCDEF_0_mip0.png", "picture", false);
  add("Pack\\b\\tex1_8x8_1123456789ABCDEF_0_mip0.DDS", "dds", false);
  add("Pack/readme.exe", "no", false);
  add("__MACOSX/Pack/tex1_8x8_2_0_mip0.png", "no", false);
  assert(install() == TEXTURE_PACK_OK);
  assert(texture_pack_installed(ROOT, TITLE, &bytes) == 2 && bytes == 10);
  assert(there("pack.json") && there("Pack/a/tex1_8x8_0123456789ABCDEF_0_mip0.png") && there("Pack/b/tex1_8x8_1123456789ABCDEF_0_mip0.DDS"));
  assert(!there("Pack/readme.exe") && !there("__MACOSX"));

  // Refused, and the pack there stays.
  add("../../tex1_8x8_3_0_mip0.png", "out", false);
  assert(install() == TEXTURE_PACK_DAMAGED);
  add("tex1_8x8_3_0_mip0.png", "first", false);
  add("tex1_8x8_4_0_mip0.png", "broken", true);
  assert(install() == TEXTURE_PACK_DAMAGED);
  add("a/b/c/d/e/f/g/h/tex1_8x8_3_0_mip0.png", "deep", false);
  assert(install() == TEXTURE_PACK_DAMAGED);
  add("readme.txt", "no pictures", false);
  assert(install() == TEXTURE_PACK_NONE);
  assert(texture_pack_installed(ROOT, TITLE, NULL) == 2);
  assert(access("texture-pack-test/load/textures/0004000000055D00.new", F_OK));

  // A new pack takes the old one's place whole; a pack.json Azahar would trip on is left out.
  add("tex1_8x8_5_0_mip0.png", "new", false);
  add("pack.json", "{\"options\":{\"skip_mipmap\":true}}", false);
  assert(install() == TEXTURE_PACK_OK);
  assert(texture_pack_installed(ROOT, TITLE, NULL) == 1 && !there("pack.json") && !there("Pack"));
  add("tex1_8x8_5_0_mip0.png", "new", false);
  add("pack.json", "{\"options\":{}", false);
  assert(install() == TEXTURE_PACK_OK && !there("pack.json"));

  assert(texture_pack_remove(ROOT, TITLE) && !texture_pack_installed(ROOT, TITLE, NULL));
  assert(texture_pack_install(ZIP, ROOT, 0, NULL) == TEXTURE_PACK_FAILED);
  remove(ZIP);
  rmdir("texture-pack-test/load/textures");
  rmdir("texture-pack-test/load");
  rmdir(ROOT);
  // Where a 3DS game keeps its save: the save tools write there.
  char save[256], small[40];
  assert(n3ds_save_main("s", 0x000400000011C400ull, save, sizeof save));
  assert(!strcmp(save, "s/Azahar/sdmc/Nintendo 3DS/00000000000000000000000000000000/00000000000000000000000000000000/title/00040000/0011c400/data/00000001/main"));
  assert(!n3ds_save_main("s", 0x000400000011C400ull, small, sizeof small) && !n3ds_save_main("s", 0, save, sizeof save));
  puts("texture pack: ok");
  return 0;
}
