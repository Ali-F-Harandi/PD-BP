// CLOUD SYNC's HTTPS for the Linux / Windows host (the app's CloudHttp): one request, its status and body. Linux runs the
// system's curl with everything that could carry a token (the URL, the headers, a text body) on its stdin as a config,
// never on its command line (`ps` shows that); Windows uses WinHTTP. Never logs a header or a body: they carry tokens.
#ifndef POCKET_CLOUD_HTTP_H
#define POCKET_CLOUD_HTTP_H

#include <stdbool.h>
#include <stddef.h>

struct cloud_resp {
  int code;            // the HTTP status; 0 = no answer (offline, a timeout, no curl)
  unsigned char *body; // malloc'd, NUL-ended (len excludes it); NULL with no answer
  size_t len;
};

// [headers]: "Name: value" each, [count] of them. [body] / [n]: what goes out (NULL = none). [tmpDir]: a folder only this
// user can read, for a binary body on Linux (a save's bytes; never a token). False = no answer (r->code 0).
bool cloud_http(const char *method, const char *url, const char *const *headers, int count, const void *body, size_t n,
                const char *tmpDir, struct cloud_resp *r);
void cloud_resp_free(struct cloud_resp *r);

#endif
