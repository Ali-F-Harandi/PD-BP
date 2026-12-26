/* Saves that go together (a trade, PAL PARK, POKé TRANSFER, the Vault and the games it took from) written all or none, a
 * console switched off or a crash in between included: the app's SaveTradeJournal.
 *
 * Every new file is written beside its save and read back, with the old bytes of each, before the journal says so; only
 * then are they put in place, one by one, and the journal goes. A journal found at the next start is a write cut off: it's
 * finished, or, when a save was changed by something else since, undone. With the Vault among them it's never undone:
 * what left it is in its TAKEN OUT and what went in is in its boxes, so two copies of a Pokemon may be left, never none. */
#ifndef SAVE_JOURNAL_H
#define SAVE_JOURNAL_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#define SAVE_JOURNAL_FILES 16 // the Vault and 15 games, as the app
#define SAVE_JOURNAL_NAME "pokedaisy-saves.journal"

struct save_write {
  const char *path;
  const uint8_t *bytes;
  size_t len;
  bool vault; // the Vault's file: put it first
};

enum save_journal_end {
  SAVE_JOURNAL_NONE,    // there was no journal
  SAVE_JOURNAL_DONE,    // the write is finished
  SAVE_JOURNAL_UNDONE,  // every save is as it was before it
  SAVE_JOURNAL_PARTLY,  // a save was changed by something else since: the rest is finished, or left (the backups have it)
  SAVE_JOURNAL_WAITING, // a save can't be reached (a card that's out): the journal stays for the next time
};

/* [n] files put in place together, [journal] the journal's path. The caller has checked that each is still what was read
 * and has backed it up. false = none was changed, with why. */
bool save_journal_write(const char *journal, const struct save_write *files, int n, char *why, size_t whyLen);
/* A write that was cut off, finished or undone. Call before anything reads or writes a save. */
enum save_journal_end save_journal_recover(const char *journal);

/* One file on its own, in one step: written beside [path], read back, then put in its place. */
bool save_journal_publish(const char *path, const uint8_t *bytes, size_t len);

/* The tests': called before every step that touches the disk; false = the power goes there. */
extern bool (*save_journal_step)(void);

#endif
