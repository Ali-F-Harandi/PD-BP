/* Crash and bug reports on the desktop hosts (docs/plans/desktop-bug-reports.md): each session's stderr kept in
 * DATA/logs/<session>/app.log, a crash noted in crash.txt beside it, and SEND A BUG REPORT, which zips the newest logs
 * with the device and the settings (redacted) and POSTs them to the app's bug-report endpoint for a PD-XXXXXX code, as
 * Android's does. Nothing is sent unless the player says so. Not on the Switch or the UWP build: there every call is a
 * no-op (no curl, no POSIX signals). */
#ifndef PD_BUG_REPORT_H
#define PD_BUG_REPORT_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

/* The longest note a player types for a report, with its NUL (the game list's typing field holds less). */
#define PD_BUG_NOTE_MAX 400

/* Where a report is going, for the game list's notices ([pd_bug_take]). */
enum pd_bug_state { PD_BUG_IDLE, PD_BUG_SENDING, PD_BUG_SENT, PD_BUG_FAILED, PD_BUG_NO_CURL };

#if defined(PD_SWITCH) || defined(PD_UWP)
static inline void pd_bug_init(const char *dataDir, const char *savesDir, const char *version, int build) {
  (void)dataDir, (void)savesDir, (void)version, (void)build;
}
static inline bool pd_bug_available(void) { return false; }
static inline bool pd_bug_crash_pending(void) { return false; }
static inline void pd_bug_crash_asked(void) {}
static inline void pd_bug_note_game(const char *file, const char *core) { (void)file, (void)core; }
static inline void pd_bug_send(bool crash) { (void)crash; }
static inline void pd_bug_send_note(bool crash, const char *note) { (void)crash, (void)note; }
static inline enum pd_bug_state pd_bug_take(char *code, size_t len) {
  if (len)
    code[0] = 0;
  return PD_BUG_IDLE;
}
static inline const char *pd_bug_last_code(void) { return ""; }
static inline bool pd_bug_sending(void) { return false; }
static inline void pd_bug_before_exec(void) {}
#else
/* Before the program replaces itself (SETTINGS FILE): stderr back to where it went before the log's pipe, whose
 * reader goes with this process. */
void pd_bug_before_exec(void);
/* Once, as the host starts (DATA and the saves folder known): the session's folder, the log, the crash handlers. */
void pd_bug_init(const char *dataDir, const char *savesDir, const char *version, int build);
/* SEND A BUG REPORT is offered (this build can send one). */
bool pd_bug_available(void);
/* The session before this one crashed and the player hasn't been asked about it yet; [pd_bug_crash_asked] once asked. */
bool pd_bug_crash_pending(void);
void pd_bug_crash_asked(void);
/* The game that's starting (its file name, the core's), for the report and the log. */
void pd_bug_note_game(const char *file, const char *core);
/* Makes the report and sends it on its own thread ([crash]: kind "crash", else "other"). The UI thread: SDL's displays and
 * controllers are read here. Does nothing while one is on its way. */
void pd_bug_send(bool crash);
/* [pd_bug_send] with the player's own words about it ([note], NULL or "" for none), at the top of report.txt. */
void pd_bug_send_note(bool crash, const char *note);
/* The finished send's state once (SENT with its code in [code], FAILED, NO_CURL), then IDLE; SENDING meanwhile. */
enum pd_bug_state pd_bug_take(char *code, size_t len);
/* The last code this session's reports got ("" before one). */
const char *pd_bug_last_code(void);
/* A report is on its way. */
bool pd_bug_sending(void);
#endif

/* ---- the pure parts (bug_report.c, tested by test_bug_report.c) ---- */

/* base64url of [n] bytes, no padding, NUL-ended; the length written (0 if [cap] is too small). */
size_t pd_bug_b64url(const unsigned char *in, size_t n, char *out, size_t cap);
/* The PD-XXXXXX code in an answer's body ({"code":"PD-7KQ3MX"}), into out[10]; false when there's none. */
bool pd_bug_code_from(const char *answer, char out[10]);
/* A settings line that names a secret (its key holds key / token / password / secret): left out of a report. */
bool pd_bug_secret_line(const char *line);
/* [text] with [home] (a folder's path) as "~" and [user] (a user name, 3+ letters) as "<user>": a malloc'd copy, its
 * length in *outLen. */
char *pd_bug_redact(const char *text, size_t len, const char *home, const char *user, size_t *outLen);
/* A typed note as the report keeps it: line breaks and tabs as spaces, other control characters dropped, the spaces
 * at both ends trimmed, cut to [cap] - 1 bytes without splitting a UTF-8 letter. NULL is "". */
void pd_bug_clean_note(const char *note, char *out, size_t cap);
/* A JSON string's contents for [s] (quotes and control characters escaped), into out. */
void pd_bug_json_escape(const char *s, char *out, size_t cap);
/* The game a session's log says it started last ("[bug] game: <file>, core <core>", [pd_bug_note_game]'s line), for a crash
 * report sent from the next session: the crashed one's game, not this one's. False when the log names none. */
bool pd_bug_game_from_log(const char *log, char *file, size_t fileCap, char *core, size_t coreCap);

/* A zip of stored (uncompressed) files, written as it goes: [pd_zip_open], [pd_zip_add] each file, [pd_zip_close]
 * writes the central directory. At most PD_ZIP_MAX files. */
#define PD_ZIP_MAX 32
struct pd_zip {
  void *f; // FILE*
  uint32_t offset, count;
  struct { char name[96]; uint32_t crc, size, at; } entries[PD_ZIP_MAX];
  bool failed;
};
uint32_t pd_bug_crc32(const void *data, size_t n);
bool pd_zip_open(struct pd_zip *z, const char *path);
bool pd_zip_add(struct pd_zip *z, const char *name, const void *data, size_t n);
bool pd_zip_close(struct pd_zip *z);

#endif
