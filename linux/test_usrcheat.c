/* usrcheat.h: a tiny cheat database made by hand in R4's layout (two games, a folder and a loose cheat), as
 * shared-ui's UsrCheatTest builds it, read for one game. */
#include "usrcheat.h"

#include <assert.h>
#include <stdio.h>
#include <string.h>

static uint8_t db[0x400];
static size_t len;

static void u32(uint32_t v) {
  for (int i = 0; i < 4; i++)
    db[len++] = (uint8_t)(v >> (8 * i));
}
static void str(const char *s) {
  memcpy(db + len, s, strlen(s) + 1);
  len += strlen(s) + 1;
}
static void pad(void) {
  while (len % 4)
    db[len++] = 0;
}
static void cheat(const char *name, const uint32_t *words, int n) {
  size_t start = len;
  u32(0); // the record's size, filled in below
  str(name);
  str("");
  pad();
  u32((uint32_t)n);
  for (int i = 0; i < n; i++)
    u32(words[i]);
  uint32_t size = (uint32_t)((len - start) / 4 - 1);
  for (int i = 0; i < 4; i++)
    db[start + i] = (uint8_t)(size >> (8 * i));
}

static void build(void) {
  memset(db, 0, sizeof db);
  len = 0;
  str("R4 CheatCode");
  len = 0x100;
  memcpy(db + len, "CPUE", 4), len += 4, u32(0), u32(0x300), u32(0);
  memcpy(db + len, "IPKE", 4), len += 4, u32(0), u32(0x200), u32(0);
  len = 0x200;
  str("HeartGold");
  pad();
  u32(3);
  for (int i = 0; i < 8; i++)
    u32(0);
  u32(0x10000001);
  str("Money");
  str("a note");
  pad();
  const uint32_t max[] = {0x94000130, 0xFFFB0000, 0x00000001, 0x0098967F}, walls[] = {0x521DCAD0, 0xE3530000};
  cheat("Max", max, 4);
  cheat("Walk through walls", walls, 2);
  len = 0x300;
  str("Platinum");
  pad();
  u32(1);
  for (int i = 0; i < 8; i++)
    u32(0);
  const uint32_t other[] = {0x12345678, 0};
  cheat("Other", other, 2);
}

static char names[8][160], codes[8][256];
static int got;
static bool keep(void *ctx, const char *name, const char *code) {
  (void)ctx;
  snprintf(names[got], sizeof names[got], "%.159s", name);
  snprintf(codes[got], sizeof codes[got], "%.255s", code);
  got++;
  return true;
}

int main(void) {
  build();
  got = 0;
  assert(pd_usrcheat_read(db, len, "IPKE", 2048, keep, NULL) == 2);
  assert(!strcmp(names[0], "Money: Max") && !strcmp(names[1], "Walk through walls"));
  assert(!strcmp(codes[0], "94000130 FFFB0000\n00000001 0098967F"));
  assert(!strcmp(codes[1], "521DCAD0 E3530000"));
  got = 0;
  assert(pd_usrcheat_read(db, len, "CPUE", 2048, keep, NULL) == 1 && !strcmp(names[0], "Other"));
  assert(pd_usrcheat_read(db, len, "IRBO", 2048, keep, NULL) == 0);
  // A code longer than the caller keeps is left out whole, never cut.
  got = 0;
  assert(pd_usrcheat_read(db, len, "IPKE", 30, keep, NULL) == 1 && !strcmp(names[0], "Walk through walls"));
  // Not a database; one cut off anywhere is read as far as it goes, never past its end.
  uint8_t zero[64] = {0};
  assert(pd_usrcheat_read(zero, sizeof zero, "IPKE", 2048, keep, NULL) == -1);
  for (size_t cut = 12; cut < len; cut++) {
    got = 0;
    int n = pd_usrcheat_read(db, cut, "IPKE", 2048, keep, NULL);
    assert(n >= 0 && n <= 2);
  }
  puts("usrcheat: ok");
  return 0;
}
