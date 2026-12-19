// See cloud_plan.h: the app's SyncPlanner and SaveFacts, case for case.
#include "cloud_plan.h"

#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "../3ds/core/pd_save.h"
#include "../3ds/core/pd_sha1.h"

void cloud_summary_none(struct cloud_summary *s) {
  memset(s, 0, sizeof *s);
  s->trainerId = s->saveCounter = -1;
  s->playMinutes = s->badges = s->dexSeen = s->dexCaught = -1;
}

bool cloud_summary_empty(const struct cloud_summary *s) {
  return !s->trainer[0] && s->trainerId < 0 && s->saveCounter < 0 && s->playMinutes < 0 && s->badges < 0 && s->dexSeen < 0 &&
         s->dexCaught < 0;
}

size_t cloud_data_length(size_t size) { return size > 512 && size % 512 ? size - size % 512 : size; }

void cloud_sha1_of(const unsigned char *bytes, size_t n, char out[41]) {
  struct pd_sha1 s;
  pd_sha1_init(&s);
  pd_sha1_update(&s, bytes, cloud_data_length(n));
  pd_sha1_hex(&s, out);
}

bool cloud_is_blank(const unsigned char *bytes, size_t n) {
  size_t len = cloud_data_length(n);
  if (!len)
    return true;
  unsigned char first = bytes[0];
  if (first != 0xFF && first != 0)
    return false;
  for (size_t i = 0; i < len; i++)
    if (bytes[i] != first)
      return false;
  return true;
}

static unsigned u8at(const uint8_t *b, int o) { return b[o]; }
static unsigned u16at(const uint8_t *b, int o) { return b[o] | b[o + 1] << 8; }
static int bits(const uint8_t *b, int o, int n) {
  int c = 0;
  for (int i = 0; i < n; i++)
    c += b[o + i / 8] >> (i % 8) & 1;
  return c;
}

void cloud_facts_read(const unsigned char *bytes, size_t n, const char *gameCode, bool retail, struct cloud_facts *out) {
  memset(out, 0, sizeof *out);
  cloud_summary_none(&out->sum);
  out->size = n;
  out->blank = cloud_is_blank(bytes, n);
  cloud_sha1_of(bytes, n, out->sha1);
  const struct pd_save_layout *f = pd_save_layout_for(gameCode);
  if (!f || out->blank || n < PD_SAVE_MIN_SIZE || n > PD_SAVE_MAX_SIZE)
    return;
  struct pd_save *s = malloc(sizeof *s); // ~300 KB: never on a thread's stack
  if (!s)
    return;
  const char *why = pd_save_parse(s, bytes, n, f);
  if (why) {
    // The app's rule: a Gen 3 save its parser can't read (no slot whole, an empty one too) never goes up over a cloud save.
    out->unreadable = true;
  } else {
    const uint8_t *sb2 = s->block2;
    pd_save_trainer_name(s, out->sum.trainer, sizeof out->sum.trainer);
    // Trailing spaces off, as the app's trim().
    for (size_t k = strlen(out->sum.trainer); k && out->sum.trainer[k - 1] == ' '; k--)
      out->sum.trainer[k - 1] = 0;
    out->sum.trainerId = (long long)(u16at(sb2, 0x0A) | (uint32_t)u16at(sb2, 0x0C) << 16);
    out->sum.playMinutes = (int)(u16at(sb2, 0x0E) * 60 + u8at(sb2, 0x10));
    out->sum.saveCounter = (long long)s->counter;
    if (retail) {
      out->sum.badges = pd_save_badges(s);
      out->sum.dexCaught = bits(sb2, 0x28, 386); // SaveBlock2.pokedex (+0x18): owned at +0x10, seen at +0x44
      out->sum.dexSeen = bits(sb2, 0x5C, 386);
    }
  }
  free(s);
}

static bool in_older(const char *sha1, const char (*older)[41], int count) {
  for (int i = 0; i < count; i++)
    if (!strcmp(older[i], sha1))
      return true;
  return false;
}

bool cloud_looks_older(const struct cloud_facts *local, const struct cloud_head *head, const char (*older)[41], int olderCount) {
  if (in_older(local->sha1, older, olderCount))
    return true;
  const struct cloud_summary *a = &local->sum, *b = &head->sum;
  bool sameTrainer = a->trainerId >= 0 && a->trainerId == b->trainerId && !strcmp(a->trainer, b->trainer);
  return sameTrainer && a->saveCounter >= 0 && b->saveCounter >= 0 && a->saveCounter < b->saveCounter;
}

enum cloud_action cloud_plan(const struct cloud_facts *local, const struct cloud_base *base, const struct cloud_head *head,
                             bool gameOpen, const char (*older)[41], int olderCount) {
  enum cloud_action download = gameOpen ? CLOUD_WAIT : CLOUD_DOWNLOAD;
  bool hasHead = head && head->has, hasBase = base && base->has;
  if (!local || local->blank)
    return hasHead ? download : CLOUD_EMPTY;
  if (!hasHead)
    return local->unreadable ? CLOUD_UNREADABLE : CLOUD_UPLOAD;
  if (!strcmp(local->sha1, head->sha1))
    return hasBase && base->rev == head->rev && !strcmp(base->sha1, head->sha1) ? CLOUD_NOTHING : CLOUD_ADOPT;
  if (local->unreadable) // a corrupted save never goes up; the cloud's comes down (backed up first)
    return download;
  if (!hasBase)
    return CLOUD_FIRST_CONFLICT;
  bool localChanged = strcmp(local->sha1, base->sha1) != 0, cloudMoved = head->rev != base->rev;
  if (!localChanged && !cloudMoved)
    return CLOUD_NOTHING;
  if (localChanged && !cloudMoved)
    return cloud_looks_older(local, head, older, olderCount) ? CLOUD_ASK_ROLLBACK : CLOUD_UPLOAD;
  if (!localChanged)
    return download;
  return CLOUD_CONFLICT;
}

int cloud_further(const struct cloud_summary *local, const struct cloud_summary *cloud) {
  if (!local || !cloud)
    return 0;
  if (local->playMinutes >= 0 && cloud->playMinutes >= 0 && local->playMinutes != cloud->playMinutes)
    return local->playMinutes > cloud->playMinutes ? 1 : 2;
  bool sameTrainer = local->trainerId >= 0 && local->trainerId == cloud->trainerId;
  if (sameTrainer && local->saveCounter >= 0 && cloud->saveCounter >= 0 && local->saveCounter != cloud->saveCounter)
    return local->saveCounter > cloud->saveCounter ? 1 : 2;
  return 0;
}
