// See cloud_http.h.
#include "cloud_http.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define MAX_BODY (8u << 20) // a save is 2 MB at most; Firestore's lists of a few hundred games far less

void cloud_resp_free(struct cloud_resp *r) {
  free(r->body);
  r->body = NULL;
  r->len = 0;
}

#ifndef _WIN32
#include <errno.h>
#include <fcntl.h>
#include <signal.h>
#include <spawn.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>

extern char **environ;

// A value for curl's config file: in quotes, with its escapes (\\ \" \t \n \r); false if it holds a NUL or isn't text.
static bool config_value(char **out, size_t *len, size_t *cap, const char *key, const unsigned char *v, size_t n) {
  size_t need = strlen(key) + 6 + n * 2;
  if (*len + need + 1 > *cap) {
    size_t c = (*cap + need) * 2;
    char *g = realloc(*out, c);
    if (!g)
      return false;
    *out = g;
    *cap = c;
  }
  *len += (size_t)sprintf(*out + *len, "%s = \"", key);
  for (size_t i = 0; i < n; i++) {
    unsigned char ch = v[i];
    if (!ch)
      return false;
    char *o = *out + *len;
    if (ch == '"' || ch == '\\') {
      o[0] = '\\';
      o[1] = (char)ch;
      *len += 2;
    } else if (ch == '\n' || ch == '\r' || ch == '\t') {
      o[0] = '\\';
      o[1] = ch == '\n' ? 'n' : ch == '\r' ? 'r' : 't';
      *len += 2;
    } else {
      o[0] = (char)ch;
      *len += 1;
    }
  }
  (*out)[(*len)++] = '"';
  (*out)[(*len)++] = '\n';
  (*out)[*len] = 0;
  return true;
}

static bool is_text(const unsigned char *b, size_t n) {
  for (size_t i = 0; i < n; i++)
    if (!b[i] || (b[i] < 0x20 && b[i] != '\n' && b[i] != '\r' && b[i] != '\t'))
      return false;
  return true;
}

bool cloud_http(const char *method, const char *url, const char *const *headers, int count, const void *body, size_t n,
                const char *tmpDir, struct cloud_resp *r) {
  memset(r, 0, sizeof *r);
  char *cfg = NULL;
  size_t len = 0, cap = 0;
  char bodyFile[4096] = {0};
  bool ok = config_value(&cfg, &len, &cap, "url", (const unsigned char *)url, strlen(url)) &&
            config_value(&cfg, &len, &cap, "request", (const unsigned char *)method, strlen(method));
  for (int i = 0; ok && i < count; i++)
    ok = config_value(&cfg, &len, &cap, "header", (const unsigned char *)headers[i], strlen(headers[i]));
  if (ok && body && n && is_text(body, n)) {
    ok = config_value(&cfg, &len, &cap, "data-raw", body, n);
  } else if (ok && body && n) {
    // A save's bytes: a file of ours, gone once curl has read it.
    snprintf(bodyFile, sizeof bodyFile, "%s/up-XXXXXX", tmpDir ? tmpDir : "/tmp");
    int fd = mkstemp(bodyFile);
    ok = fd >= 0;
    if (ok) {
      const unsigned char *p = body;
      for (size_t done = 0; ok && done < n;) {
        ssize_t w = write(fd, p + done, n - done);
        if (w < 0 && errno == EINTR)
          continue;
        ok = w > 0;
        done += w > 0 ? (size_t)w : 0;
      }
      close(fd);
      char at[4200];
      snprintf(at, sizeof at, "@%s", bodyFile);
      ok = ok && config_value(&cfg, &len, &cap, "data-binary", (const unsigned char *)at, strlen(at));
    } else
      bodyFile[0] = 0;
  } else if (ok && body && !n && strcmp(method, "GET")) {
    ok = config_value(&cfg, &len, &cap, "data-raw", (const unsigned char *)"", 0);
  }
  if (!ok) {
    free(cfg);
    if (bodyFile[0])
      remove(bodyFile);
    return false;
  }
  int in[2], out[2];
  if (pipe(in)) {
    free(cfg);
    if (bodyFile[0])
      remove(bodyFile);
    return false;
  }
  if (pipe(out)) {
    close(in[0]);
    close(in[1]);
    free(cfg);
    if (bodyFile[0])
      remove(bodyFile);
    return false;
  }
  for (int i = 0; i < 2; i++) {
    fcntl(in[i], F_SETFD, FD_CLOEXEC);
    fcntl(out[i], F_SETFD, FD_CLOEXEC);
  }
  posix_spawn_file_actions_t fa;
  posix_spawn_file_actions_init(&fa);
  posix_spawn_file_actions_adddup2(&fa, in[0], 0);
  posix_spawn_file_actions_adddup2(&fa, out[1], 1);
  posix_spawn_file_actions_addopen(&fa, 2, "/dev/null", O_WRONLY, 0);
  // -q: no ~/.curlrc; -K -: the request from stdin. A status line after the body, which is read back from the end.
  const char *argv[] = {"curl", "-q", "-sS", "--connect-timeout", "8", "--max-time", "30", "--proto", "=https,http",
                        "-K", "-", "-w", "\n%{http_code}", NULL};
  pid_t pid = 0;
  int err = posix_spawnp(&pid, "curl", &fa, NULL, (char *const *)argv, environ);
  posix_spawn_file_actions_destroy(&fa);
  close(in[0]);
  close(out[1]);
  if (err) {
    close(in[1]);
    close(out[0]);
    free(cfg);
    if (bodyFile[0])
      remove(bodyFile);
    return false;
  }
  // The config is small: written whole before reading (a pipe holds 64 KB; a JSON body past that is still read by curl as
  // it goes, so write it in full, then read).
  void (*was)(int) = signal(SIGPIPE, SIG_IGN);
  for (size_t done = 0; done < len;) {
    ssize_t w = write(in[1], cfg + done, len - done);
    if (w < 0 && errno == EINTR)
      continue;
    if (w <= 0)
      break;
    done += (size_t)w;
  }
  close(in[1]);
  signal(SIGPIPE, was);
  memset(cfg, 0, len); // it held a token
  free(cfg);
  size_t got = 0, bufCap = 1 << 16;
  unsigned char *buf = malloc(bufCap);
  bool whole = buf != NULL;
  for (;;) {
    unsigned char drain[4096];
    ssize_t k = whole ? read(out[0], buf + got, bufCap - got - 1) : read(out[0], drain, sizeof drain);
    if (k < 0 && errno == EINTR)
      continue;
    if (k <= 0)
      break;
    if (!whole)
      continue;
    got += (size_t)k;
    if (got + 1 >= bufCap) {
      unsigned char *g = bufCap < MAX_BODY ? realloc(buf, bufCap * 2) : NULL;
      if (g) {
        buf = g;
        bufCap *= 2;
      } else {
        free(buf);
        buf = NULL;
        whole = false;
      }
    }
  }
  close(out[0]);
  int status = 0;
  while (waitpid(pid, &status, 0) < 0 && errno == EINTR)
    ;
  if (bodyFile[0])
    remove(bodyFile);
  if (!buf || !WIFEXITED(status) || WEXITSTATUS(status)) {
    free(buf);
    return false;
  }
  buf[got] = 0;
  unsigned char *nl = NULL;
  for (size_t i = got; i > 0; i--)
    if (buf[i - 1] == '\n') {
      nl = buf + i - 1;
      break;
    }
  if (!nl) {
    free(buf);
    return false;
  }
  r->code = atoi((const char *)nl + 1);
  *nl = 0;
  r->body = buf;
  r->len = (size_t)(nl - buf);
  return r->code > 0;
}

#else
#include <windows.h>
#include <winhttp.h>

static wchar_t *wide(const char *s) {
  int n = MultiByteToWideChar(CP_UTF8, 0, s, -1, NULL, 0);
  wchar_t *w = n > 0 ? malloc((size_t)n * sizeof *w) : NULL;
  if (w)
    MultiByteToWideChar(CP_UTF8, 0, s, -1, w, n);
  return w;
}

bool cloud_http(const char *method, const char *url, const char *const *headers, int count, const void *body, size_t n,
                const char *tmpDir, struct cloud_resp *r) {
  (void)tmpDir;
  memset(r, 0, sizeof *r);
  wchar_t *wurl = wide(url), *wmethod = wide(method);
  HINTERNET session = NULL, conn = NULL, req = NULL;
  bool ok = false;
  unsigned char *buf = NULL;
  if (!wurl || !wmethod)
    goto done;
  URL_COMPONENTS parts = {0};
  parts.dwStructSize = sizeof parts;
  wchar_t host[256] = {0}, path[4096] = {0};
  parts.lpszHostName = host;
  parts.dwHostNameLength = 255;
  parts.lpszUrlPath = path;
  parts.dwUrlPathLength = 4095;
  wchar_t extra[4096] = {0};
  parts.lpszExtraInfo = extra;
  parts.dwExtraInfoLength = 4095;
  if (!WinHttpCrackUrl(wurl, 0, 0, &parts))
    goto done;
  wcsncat(path, extra, 4095 - wcslen(path));
  session = WinHttpOpen(L"PokeDaisy", WINHTTP_ACCESS_TYPE_AUTOMATIC_PROXY, WINHTTP_NO_PROXY_NAME, WINHTTP_NO_PROXY_BYPASS, 0);
  if (!session)
    goto done;
  WinHttpSetTimeouts(session, 8000, 8000, 30000, 30000);
  conn = WinHttpConnect(session, host, parts.nPort, 0);
  if (!conn)
    goto done;
  req = WinHttpOpenRequest(conn, wmethod, path, NULL, WINHTTP_NO_REFERER, WINHTTP_DEFAULT_ACCEPT_TYPES,
                           parts.nScheme == INTERNET_SCHEME_HTTPS ? WINHTTP_FLAG_SECURE : 0);
  if (!req)
    goto done;
  DWORD noRedirect = WINHTTP_DISABLE_REDIRECTS;
  WinHttpSetOption(req, WINHTTP_OPTION_DISABLE_FEATURE, &noRedirect, sizeof noRedirect);
  for (int i = 0; i < count; i++) {
    wchar_t *h = wide(headers[i]);
    if (h) {
      WinHttpAddRequestHeaders(req, h, (DWORD)-1, WINHTTP_ADDREQ_FLAG_ADD | WINHTTP_ADDREQ_FLAG_REPLACE);
      SecureZeroMemory(h, wcslen(h) * sizeof *h);
      free(h);
    }
  }
  if (!WinHttpSendRequest(req, WINHTTP_NO_ADDITIONAL_HEADERS, 0, (LPVOID)body, (DWORD)(body ? n : 0), (DWORD)(body ? n : 0), 0) ||
      !WinHttpReceiveResponse(req, NULL))
    goto done;
  DWORD status = 0, size = sizeof status;
  if (!WinHttpQueryHeaders(req, WINHTTP_QUERY_STATUS_CODE | WINHTTP_QUERY_FLAG_NUMBER, WINHTTP_HEADER_NAME_BY_INDEX, &status,
                           &size, WINHTTP_NO_HEADER_INDEX))
    goto done;
  size_t got = 0, cap = 1 << 16;
  buf = malloc(cap);
  for (;;) {
    if (!buf)
      goto done;
    DWORD avail = 0, read = 0;
    if (!WinHttpQueryDataAvailable(req, &avail))
      goto done;
    if (!avail)
      break;
    if (got + avail + 1 > cap) {
      size_t c = cap;
      while (got + avail + 1 > c)
        c *= 2;
      unsigned char *g = c <= MAX_BODY * 2 ? realloc(buf, c) : NULL;
      if (!g)
        goto done;
      buf = g;
      cap = c;
    }
    if (!WinHttpReadData(req, buf + got, avail, &read))
      goto done;
    got += read;
  }
  buf[got] = 0;
  r->code = (int)status;
  r->body = buf;
  r->len = got;
  buf = NULL;
  ok = true;
done:
  free(buf);
  if (req)
    WinHttpCloseHandle(req);
  if (conn)
    WinHttpCloseHandle(conn);
  if (session)
    WinHttpCloseHandle(session);
  free(wurl);
  free(wmethod);
  return ok;
}
#endif
