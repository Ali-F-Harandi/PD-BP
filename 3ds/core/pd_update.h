/* Updates of the C builds, the parts every host shares (the app's AppUpdater.kt): which release is newer, the site's short list
 * of the newest file for each platform, and the signed list of a release's files. Nothing here goes online or writes a file.
 *
 * The site's list (/api/releases/v1/updates.txt, website/src/lib/updates.js) only says what to offer. What gets installed is
 * decided by the release's own pokedaisy-update.txt, signed on the owner's machine (scripts/sign_update.py) with a key of
 * pd_update_keys.h: a file whose size and SHA-256 aren't in a list that checks out is never put in place, wherever it came from.
 * With no key in that table a host offers the release's page alone. */
#ifndef PD_UPDATE_H
#define PD_UPDATE_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

struct pd_update {
    char version[32]; /* "1.7.3-beta.2" */
    char file[96];    /* its file for this platform: letters, digits, . _ - only */
    int64_t size;
    char sha256[65];  /* only from a signed list: empty until pd_update_signed_file */
};

/* < 0, 0, > 0: 1.0.0-beta.1 < 1.0.0-beta.2 < 1.0.0-rc.1 < 1.0.0 < 1.0.0.1 < 1.0.1. A "v" in front and a +build are ignored. */
int pd_version_compare(const char* a, const char* b);

/* [list]: the site's lines, "<stable|beta> <platform> <version> <size> <file>". The newest of [platform]'s newer than [current]
 * into [out], betas only with [betas]. Lines it doesn't know are skipped. */
bool pd_update_pick(const char* list, const char* platform, const char* current, bool betas, struct pd_update* out);

/* Whether this build can check a signature at all (a key in pd_update_keys.h). */
bool pd_update_can_install(void);

/* [text] ([len] bytes): a release's pokedaisy-update.txt; [signature]: its .sig, "ed25519 <128 hex digits>". True when one of
 * the keys signed it, it is for [u]'s version, and it holds [u]'s file: the signed size and SHA-256 are then in [u]. */
bool pd_update_signed_file(const char* text, size_t len, const char* signature, struct pd_update* u);

/* The window over the game list (the app's UpdateDialog): LATER, RELEASE PAGE where there's a browser, UPDATE where the build can
 * put it in place. The host opens it with an offer in hand and does what's chosen. */
enum { PD_UPDATE_NOTHING, PD_UPDATE_LATER, PD_UPDATE_PAGE, PD_UPDATE_INSTALL };
struct pd_update_window {
    bool open, shown[3];
    int cursor;              /* the button: PD_UPDATE_* - 1 */
    int hit[3][4], frame[4]; /* where each was drawn: x, y, w, h */
};
struct pd_canvas;
void pd_update_open(struct pd_update_window* w, bool page, bool install);
void pd_update_move(struct pd_update_window* w, int dx);
int pd_update_press(struct pd_update_window* w);
int pd_update_back(struct pd_update_window* w);
int pd_update_tap(struct pd_update_window* w, int x, int y);
/* [percent]: how far a download is, -1 = none. [note]: a line under the text (what went wrong, where to get it), or NULL. */
void pd_update_draw(struct pd_update_window* w, struct pd_canvas* c, const char* version, const char* current, int percent, const char* note);

/* Ed25519 (RFC 8032), checking only. */
bool pd_ed25519_verify(const uint8_t signature[64], const uint8_t* message, size_t len, const uint8_t key[32]);

/* SHA-256 in pieces, for a download too big to hold. */
struct pd_sha256 { uint32_t h[8]; uint64_t n; uint8_t block[64]; };
void pd_sha256_start(struct pd_sha256* s);
void pd_sha256_add(struct pd_sha256* s, const void* data, size_t n);
void pd_sha256_hex(struct pd_sha256* s, char out[65]);

#endif
