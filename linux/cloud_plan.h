// CLOUD SYNC's rule for the Linux / Windows host: the app's SyncPlanner and SaveFacts (app/.../cloud/), ported. Pure: no
// files, no network, so every case is a test (test_cloud.c, beside SyncPlannerTest). Nothing here trusts a device's
// clock: "newer" is the head's rev against the rev this device last matched (its baseline).
#ifndef POCKET_CLOUD_PLAN_H
#define POCKET_CLOUD_PLAN_H

#include <stdbool.h>
#include <stddef.h>

// What a save says about the game (the app's SaveSummary): every field may be missing (-1, trainer "").
struct cloud_summary {
  char trainer[24];
  long long trainerId, saveCounter;
  int playMinutes, badges, dexSeen, dexCaught;
};
void cloud_summary_none(struct cloud_summary *s);
bool cloud_summary_empty(const struct cloud_summary *s);

// A save file's facts (SaveFacts): [sha1] of its data only (the clock footer left out), blank = all 0xFF / 0x00,
// unreadable = a Gen 3 save neither of whose slots is intact.
struct cloud_facts {
  char sha1[41];
  size_t size;
  bool blank, unreadable;
  struct cloud_summary sum;
};

// The data part of a save: past the last whole 512 bytes is mGBA's / RetroArch's clock footer, which changes on every flush.
size_t cloud_data_length(size_t size);
void cloud_sha1_of(const unsigned char *bytes, size_t n, char out[41]);
bool cloud_is_blank(const unsigned char *bytes, size_t n);
// [gameCode]: the ROM header's (BPRE, BPEE, AXVE...), which picks the Gen 3 layout; [retail]: a retail cart, where the badge
// flags and the Pokédex sit where the decomps say.
void cloud_facts_read(const unsigned char *bytes, size_t n, const char *gameCode, bool retail, struct cloud_facts *out);

// The cloud save this device last matched for a game.
struct cloud_base {
  bool has;
  int rev;
  char sha1[41];
};

// A game's newest save in the cloud (the app's CloudHead). [updateTime]: the document's, the next upload's precondition.
struct cloud_head {
  bool has;
  char gameKey[41];
  int rev, size;
  char versionId[48], kind[12], sha1[41], platform[8], title[96], deviceId[48], deviceName[48], updateTime[40];
  long long updatedAt; // server time, ms
  struct cloud_summary sum;
};

enum cloud_action {
  CLOUD_NOTHING,        // in step
  CLOUD_UPLOAD,         // the local save becomes the cloud's next rev
  CLOUD_DOWNLOAD,       // the cloud's head replaces the local save (after a backup)
  CLOUD_ADOPT,          // same bytes on both sides: only the baseline moves
  CLOUD_CONFLICT,       // both changed since the baseline: the player picks
  CLOUD_FIRST_CONFLICT, // no baseline and different bytes: a device's first sync, the player picks
  CLOUD_ASK_ROLLBACK,   // the local save looks older than the cloud's: ask before uploading it
  CLOUD_WAIT,           // a download is due, but the game has its save open
  CLOUD_EMPTY,          // nothing on either side
  CLOUD_UNREADABLE,     // a corrupted save with nothing in the cloud: not uploaded
};

// [local] NULL = no save file. [older]: the SHA-1s of the game's older cloud versions (not the head's), when known.
enum cloud_action cloud_plan(const struct cloud_facts *local, const struct cloud_base *base, const struct cloud_head *head,
                             bool gameOpen, const char (*older)[41], int olderCount);
bool cloud_looks_older(const struct cloud_facts *local, const struct cloud_head *head, const char (*older)[41], int olderCount);

// Which side of a conflict looks further on, for the FURTHER tag: more play time, else a higher save counter for the same
// trainer. 1 = this device's, 2 = the cloud's, 0 = can't tell.
int cloud_further(const struct cloud_summary *local, const struct cloud_summary *cloud);

#endif
