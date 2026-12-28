#include "pick.h"

#include <limits.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "library.h"

#ifndef PATH_MAX
#define PATH_MAX 4096
#endif

static bool windowedHost;
static char out[PATH_MAX];

/* The files each kind takes: their endings, and what Windows' and Linux' filters call them. */
#define KIND_EXTS 24
struct kind {
  const char *name;
  const char *exts[KIND_EXTS];
};
static const struct kind KINDS[] = {
    [LIB_PICK_SAVE] = {"Save files", {"sav", "dsv", "srm", "sps", "xps", "gsv"}},  [LIB_PICK_PICTURE] = {"PNG pictures", {"png"}},
    [LIB_PICK_ZIP] = {"Zip files", {"zip"}},                  [LIB_PICK_BPS] = {"BPS patches", {"bps"}},
    [LIB_PICK_ROM] = {"ROMs", {"gba", "gb", "gbc", "nds"}},   [LIB_PICK_FOLDER] = {"", {0}},
    [LIB_PICK_CHEATS] = {"Cheat databases", {"dat"}},
    [LIB_PICK_SETTINGS] = {"Settings files", {"txt"}},       [LIB_PICK_KIT] = {"Game kits", {"pdkit"}},
    [LIB_PICK_GAME] = {"Games", {"gba", "gb", "gbc", "nds", "zip", "3ds", "cci", "cxi", "iso", "gcm", "ciso", "rvz", "gcz", "wbfs", "wia", "tgc"}},
    [LIB_PICK_CARD] = {"Wonder Cards", {"pcd", "pgt", "pgf"}},
    [LIB_PICK_BIN] = {"Save files", {"bin"}},
};

bool pd_pick_takes(int kind, const char *name) {
  const char *dot = strrchr(name, '.');
  for (int i = 0; dot && i < KIND_EXTS && KINDS[kind].exts[i]; i++)
    if (!strcasecmp(dot + 1, KINDS[kind].exts[i]))
      return true;
  return false;
}

/* POCKET_PICK=PATH (tests): that's what the player picked. */
static const char *test_pick(void) {
  const char *path = getenv("POCKET_PICK");
  return path && *path ? path : NULL;
}

#if defined(PD_SWITCH) || defined(PD_UWP)

void pd_pick_init(bool windowed) { windowedHost = windowed; }
bool pd_pick_available(void) { return false; }
const char *pd_pick(const char *title, int kind, const char *start, void (*idle)(void)) {
  (void)title, (void)kind, (void)start, (void)idle, (void)out, (void)KINDS, (void)windowedHost, (void)test_pick;
  return NULL;
}

#elif defined(__APPLE__)

/* NSOpenPanel through the Objective-C runtime (this host is plain C): modal on this thread, as AppKit wants it. */
#include <objc/message.h>
#include <objc/runtime.h>

#define CLS(name) ((id)objc_getClass(name))
#define SEL_(name) sel_registerName(name)
static id msg(id o, const char *s) { return ((id(*)(id, SEL))objc_msgSend)(o, SEL_(s)); }
static id msg_id(id o, const char *s, id a) { return ((id(*)(id, SEL, id))objc_msgSend)(o, SEL_(s), a); }
static void msg_bool(id o, const char *s, bool a) { ((void (*)(id, SEL, BOOL))objc_msgSend)(o, SEL_(s), a ? YES : NO); }
static id str(const char *utf8) {
  return ((id(*)(id, SEL, const char *))objc_msgSend)(CLS("NSString"), SEL_("stringWithUTF8String:"), utf8);
}

void pd_pick_init(bool windowed) { windowedHost = windowed; }
bool pd_pick_available(void) { return windowedHost || test_pick(); }
const char *pd_pick(const char *title, int kind, const char *start, void (*idle)(void)) {
  (void)idle;
  if (test_pick())
    return test_pick();
  if (!windowedHost)
    return NULL;
  id pool = msg(msg(CLS("NSAutoreleasePool"), "alloc"), "init");
  id panel = msg(CLS("NSOpenPanel"), "openPanel");
  const bool folder = kind == LIB_PICK_FOLDER;
  msg_bool(panel, "setCanChooseFiles:", !folder);
  msg_bool(panel, "setCanChooseDirectories:", folder);
  msg_bool(panel, "setCanCreateDirectories:", folder);
  msg_bool(panel, "setAllowsMultipleSelection:", false);
  msg_id(panel, "setMessage:", str(title)); // the panel has no title bar of its own since macOS 11
  if (!folder) {
    id types = msg(CLS("NSMutableArray"), "array");
    for (int i = 0; i < KIND_EXTS && KINDS[kind].exts[i]; i++)
      msg_id(types, "addObject:", str(KINDS[kind].exts[i]));
    msg_id(panel, "setAllowedFileTypes:", types); // endings no app has declared (.sav, .bps): the older call takes them as they are
  }
  if (start && *start)
    msg_id(panel, "setDirectoryURL:",
           ((id(*)(id, SEL, id, BOOL))objc_msgSend)(CLS("NSURL"), SEL_("fileURLWithPath:isDirectory:"), str(start), YES));
  id key = msg(msg(CLS("NSApplication"), "sharedApplication"), "keyWindow");
  const long answer = ((long (*)(id, SEL))objc_msgSend)(panel, SEL_("runModal"));
  const char *got = NULL;
  if (answer == 1) { // NSModalResponseOK
    id path = msg(msg(panel, "URL"), "path");
    const char *utf8 = path ? ((const char *(*)(id, SEL))objc_msgSend)(path, SEL_("UTF8String")) : NULL;
    if (utf8 && strlen(utf8) < sizeof out) {
      memcpy(out, utf8, strlen(utf8) + 1);
      got = out;
    }
  }
  if (key) // the game list has the keyboard again
    msg_id(key, "makeKeyAndOrderFront:", NULL);
  msg(pool, "drain");
  return got;
}

#elif defined(_WIN32)

#define COBJMACROS
#include <windows.h>
#include <commdlg.h>
#include <shlobj.h>

void pd_pick_init(bool windowed) { windowedHost = windowed; }
bool pd_pick_available(void) { return windowedHost || test_pick(); }

/* Folders by the same window as files (IFileOpenDialog), not the old tree. */
static bool pick_folder(const char *title, const char *start) {
  bool got = false;
  const HRESULT com = CoInitializeEx(NULL, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE);
  IFileOpenDialog *d = NULL;
  if (SUCCEEDED(CoCreateInstance(&CLSID_FileOpenDialog, NULL, CLSCTX_INPROC_SERVER, &IID_IFileOpenDialog, (void **)&d)) && d) {
    DWORD flags = 0;
    IFileOpenDialog_GetOptions(d, &flags);
    IFileOpenDialog_SetOptions(d, flags | FOS_PICKFOLDERS | FOS_FORCEFILESYSTEM | FOS_NOCHANGEDIR);
    WCHAR wide[PATH_MAX];
    if (MultiByteToWideChar(CP_UTF8, 0, title, -1, wide, PATH_MAX))
      IFileOpenDialog_SetTitle(d, wide);
    if (start && *start && MultiByteToWideChar(CP_ACP, 0, start, -1, wide, PATH_MAX)) {
      for (WCHAR *p = wide; *p; p++)
        if (*p == L'/')
          *p = L'\\';
      IShellItem *at = NULL;
      if (SUCCEEDED(SHCreateItemFromParsingName(wide, NULL, &IID_IShellItem, (void **)&at)) && at) {
        IFileOpenDialog_SetFolder(d, at);
        IShellItem_Release(at);
      }
    }
    IShellItem *item = NULL;
    if (SUCCEEDED(IFileOpenDialog_Show(d, GetActiveWindow())) && SUCCEEDED(IFileOpenDialog_GetResult(d, &item)) && item) {
      PWSTR path = NULL;
      if (SUCCEEDED(IShellItem_GetDisplayName(item, SIGDN_FILESYSPATH, &path)) && path) {
        BOOL lost = FALSE; // a name this program's code page can't hold: opening it later would fail
        got = WideCharToMultiByte(CP_ACP, 0, path, -1, out, sizeof out, NULL, GetACP() == CP_UTF8 ? NULL : &lost) > 0 && !lost;
        CoTaskMemFree(path);
      }
      IShellItem_Release(item);
    }
    IFileOpenDialog_Release(d);
  }
  if (SUCCEEDED(com))
    CoUninitialize();
  return got;
}

const char *pd_pick(const char *title, int kind, const char *start, void (*idle)(void)) {
  (void)idle;
  if (test_pick())
    return test_pick();
  if (!windowedHost)
    return NULL;
  if (kind == LIB_PICK_FOLDER) {
    if (!pick_folder(title, start))
      return NULL;
  } else {
    char file[PATH_MAX] = "", list[64] = "", filter[192], from[PATH_MAX];
    for (int i = 0; i < KIND_EXTS && KINDS[kind].exts[i]; i++)
      snprintf(list + strlen(list), sizeof list - strlen(list), "%s*.%s", i ? ";" : "", KINDS[kind].exts[i]);
    // "name (*.x)\0*.x\0All files (*.*)\0*.*\0\0"
    int n = snprintf(filter, sizeof filter, "%s (%s)%c%s%cAll files (*.*)%c*.*%c", KINDS[kind].name, list, 0, list, 0, 0, 0);
    filter[n < (int)sizeof filter - 1 ? n : (int)sizeof filter - 1] = 0;
    OPENFILENAMEA ofn;
    memset(&ofn, 0, sizeof ofn);
    ofn.lStructSize = sizeof ofn;
    ofn.hwndOwner = GetActiveWindow();
    ofn.lpstrFile = file;
    ofn.nMaxFile = (DWORD)sizeof file;
    ofn.lpstrTitle = title;
    ofn.lpstrFilter = filter;
    if (start && *start) {
      snprintf(from, sizeof from, "%s", start);
      for (char *p = from; *p; p++)
        if (*p == '/')
          *p = '\\';
      ofn.lpstrInitialDir = from;
    }
    ofn.Flags = OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST | OFN_NOCHANGEDIR | OFN_HIDEREADONLY;
    if (!GetOpenFileNameA(&ofn))
      return NULL;
    snprintf(out, sizeof out, "%s", file);
  }
  for (char *p = out; *p; p++)
    if (*p == '\\')
      *p = '/';
  return out;
}

#else

#include <pthread.h>
#include <sys/wait.h>
#include <time.h>
#include <unistd.h>

enum { NONE, ZENITY, KDIALOG };
static int program = -1;

static bool on_path(const char *name) {
  const char *path = getenv("PATH");
  char buf[4096], *save = NULL, full[PATH_MAX];
  snprintf(buf, sizeof buf, "%s", path ? path : "/usr/bin:/bin");
  for (char *dir = strtok_r(buf, ":", &save); dir; dir = strtok_r(NULL, ":", &save)) {
    snprintf(full, sizeof full, "%s/%s", dir, name);
    if (!access(full, X_OK))
      return true;
  }
  return false;
}

void pd_pick_init(bool windowed) {
  windowedHost = windowed;
  const char *desktop = getenv("XDG_CURRENT_DESKTOP");
  const bool kde = desktop && strstr(desktop, "KDE"); // the desktop's own window first
  program = !windowed ? NONE : kde && on_path("kdialog") ? KDIALOG : on_path("zenity") ? ZENITY : on_path("kdialog") ? KDIALOG : NONE;
}
bool pd_pick_available(void) { return program > NONE || test_pick(); }

/* The dialog on a thread of its own, its arguments passed as they are (no shell to quote for). */
static char *args[16];
static char answer[PATH_MAX];
static volatile int done;
static void *run(void *unused) {
  (void)unused;
  answer[0] = 0;
  int fd[2];
  if (!pipe(fd)) {
    const pid_t child = fork();
    if (!child) {
      dup2(fd[1], STDOUT_FILENO);
      close(fd[0]);
      close(fd[1]);
      execvp(args[0], args);
      _exit(127);
    }
    close(fd[1]);
    size_t n = 0;
    ssize_t got;
    while (child > 0 && n < sizeof answer - 1 && (got = read(fd[0], answer + n, sizeof answer - 1 - n)) > 0)
      n += (size_t)got;
    close(fd[0]);
    answer[n] = 0;
    int status = 1;
    if (child > 0)
      waitpid(child, &status, 0);
    if (child <= 0 || !WIFEXITED(status) || WEXITSTATUS(status))
      answer[0] = 0;
  }
  __atomic_store_n(&done, 1, __ATOMIC_RELEASE);
  return NULL;
}

const char *pd_pick(const char *title, int kind, const char *start, void (*idle)(void)) {
  if (test_pick())
    return test_pick();
  if (!pd_pick_available())
    return NULL;
  static char t[256], filter[256], from[PATH_MAX + 8];
  int n = 0;
  const bool folder = kind == LIB_PICK_FOLDER;
  snprintf(from, sizeof from, "%s%s", start && *start ? start : ".", start && *start ? "/" : "");
  if (program == ZENITY) {
    args[n++] = "zenity";
    args[n++] = "--file-selection";
    snprintf(t, sizeof t, "--title=%s", title);
    args[n++] = t;
    if (folder)
      args[n++] = "--directory";
    else {
      snprintf(filter, sizeof filter, "--file-filter=%s |", KINDS[kind].name);
      for (int i = 0; i < KIND_EXTS && KINDS[kind].exts[i]; i++)
        snprintf(filter + strlen(filter), sizeof filter - strlen(filter), " *.%s", KINDS[kind].exts[i]);
      args[n++] = filter;
    }
    static char file[sizeof from + 16];
    if (start && *start) {
      snprintf(file, sizeof file, "--filename=%s", from);
      args[n++] = file;
    }
  } else {
    args[n++] = "kdialog";
    args[n++] = "--title";
    snprintf(t, sizeof t, "%s", title);
    args[n++] = t;
    args[n++] = folder ? "--getexistingdirectory" : "--getopenfilename";
    args[n++] = from;
    if (!folder) {
      snprintf(filter, sizeof filter, "%s (", KINDS[kind].name);
      for (int i = 0; i < KIND_EXTS && KINDS[kind].exts[i]; i++)
        snprintf(filter + strlen(filter), sizeof filter - strlen(filter), "%s*.%s", i ? " " : "", KINDS[kind].exts[i]);
      snprintf(filter + strlen(filter), sizeof filter - strlen(filter), ")");
      args[n++] = filter;
    }
  }
  args[n] = NULL;
  done = 0;
  pthread_t thread;
  if (pthread_create(&thread, NULL, run, NULL))
    return NULL;
  while (!__atomic_load_n(&done, __ATOMIC_ACQUIRE)) {
    if (idle)
      idle();
    nanosleep(&(struct timespec){0, 16000000}, NULL);
  }
  pthread_join(thread, NULL);
  size_t len = strlen(answer);
  while (len && (answer[len - 1] == '\n' || answer[len - 1] == '\r' || (len > 1 && answer[len - 1] == '/')))
    answer[--len] = 0;
  if (!len || access(answer, R_OK))
    return NULL;
  memcpy(out, answer, len + 1);
  return out;
}

#endif
