/* switch_host.h on libnx. */
#include "switch_host.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <switch.h>
#include <time.h>
#include <unistd.h>

#define PD_SWITCH_DIR "sdmc:/switch/pokedaisy"
static char self[512];

/* The console's time zone for localtime(): newlib reads TZ, which nothing sets here, so every core's clock (mGBA's RTC,
 * the DS's) ran on UTC, the hours off by the player's zone (HeartGold's day and night, Emerald's berries). The zone's
 * offset now, from the time service's rule for the console, as a fixed POSIX TZ: the program starts again for each game,
 * so a change of summer time is picked up at the next one. */
static void time_zone(void) {
  u64 now = 0;
  TimeCalendarTime cal;
  TimeCalendarAdditionalInfo info;
  if (R_FAILED(timeGetCurrentTime(TimeType_Default, &now)) || R_FAILED(timeToCalendarTimeWithMyRule(now, &cal, &info))) {
    fprintf(stderr, "Switch: the console's time zone couldn't be read, clocks on UTC\n");
    return;
  }
  // POSIX counts the other way: "LOC-3" is three hours east of UTC.
  s32 off = info.offset;
  unsigned a = (unsigned)(off < 0 ? -off : off);
  char tz[48];
  snprintf(tz, sizeof tz, "LOC%c%u:%02u:%02u", off >= 0 ? '-' : '+', a / 3600, a / 60 % 60, a % 60);
  setenv("TZ", tz, 1);
  tzset();
  fprintf(stderr, "Switch: time zone %.8s (%s), %04u-%02u-%02u %02u:%02u\n", info.timezoneName, tz, cal.year, cal.month,
          cal.day, cal.hour, cal.minute);
}

/* Started from the album, the program runs as an applet, with far less memory than one started over a game: said once
 * on the screen (a marker in DATA afterwards), before SDL takes it. A goes on, + leaves. */
static bool album_notice(const char *dataDir) {
  char marker[1024];
  snprintf(marker, sizeof marker, "%s/album-notice-shown", dataDir);
  if (!access(marker, F_OK))
    return true;
  FILE *f = fopen(marker, "wb");
  if (f)
    fclose(f);
  PadState pad;
  padConfigureInput(1, HidNpadStyleSet_NpadStandard);
  padInitializeDefault(&pad);
  consoleInit(NULL);
  printf("\n\n  PokeDaisy is running with less memory than it can have.\n\n"
         "  Started this way, a homebrew program gets only part of the console's memory,\n"
         "  so a DS game may not start. Game Boy and Game Boy Advance games are fine.\n\n"
         "  For the full memory, start PokeDaisy from the Homebrew Menu opened over a game.\n\n"
         "  This is said once.\n\n"
         "  A: go on        +: leave\n");
  consoleUpdate(NULL);
  bool go = true;
  while (appletMainLoop()) {
    padUpdate(&pad);
    u64 down = padGetButtonsDown(&pad);
    if (down & HidNpadButton_A)
      break;
    if (down & HidNpadButton_Plus) {
      go = false;
      break;
    }
    consoleUpdate(NULL);
  }
  consoleExit(NULL);
  return go;
}

bool pd_switch_init(const char *dataDir) {
  time_zone();
  // What the host has to work with, for the beta's reports: an applet (the Homebrew Menu from the album) gets far less
  // memory than a program started over a game.
  AppletType type = appletGetAppletType();
  const bool full = type == AppletType_Application || type == AppletType_SystemApplication;
  u64 total = 0, used = 0;
  svcGetInfo(&total, InfoType_TotalMemorySize, CUR_PROCESS_HANDLE, 0);
  svcGetInfo(&used, InfoType_UsedMemorySize, CUR_PROCESS_HANDLE, 0);
  fprintf(stderr, "Switch: %s, %llu of %llu MB in use\n",
          full ? "started over a game (full memory)" : "started as an applet (less memory)",
          (unsigned long long)(used >> 20), (unsigned long long)(total >> 20));
  return full || album_notice(dataDir);
}

/* ---- the program's threads over the console's cores ----
 * A thread made without a core (SDL's sound thread, every pthread and so melonDS's 3D thread) runs on the process's
 * default core, core 0, so the emulation, the drawing, the sound and the DS's 3D all took turns on one core while two sat
 * idle. The main thread (the emulation and the drawing) moves to core 1 here, before SDL makes its threads, which stay on
 * core 0 with libnx's own; the DS core puts its 3D thread on core 2 (pk_nds_platform.cpp's Thread_Create).
 * POCKET_SWITCH_CORES=0 (a test run's `env`) leaves everything on core 0, to compare. */
void pd_switch_spread_cores(void) {
  const char *env = getenv("POCKET_SWITCH_CORES");
  if (env && !strcmp(env, "0")) {
    fprintf(stderr, "Switch: every thread on core 0 (POCKET_SWITCH_CORES=0)\n");
    return;
  }
  Result rc = svcSetThreadCoreMask(CUR_THREAD_HANDLE, 1, 1u << 1);
  if (R_FAILED(rc))
    fprintf(stderr, "Switch: the main thread stays on core %d (0x%x)\n", (int)svcGetCurrentProcessorNumber(),
            (unsigned)rc);
  else
    fprintf(stderr, "Switch: the emulation and drawing on core %d, the sound on core 0\n",
            (int)svcGetCurrentProcessorNumber());
}

/* host.log as the last one left: kept as host-previous.log when it was a game's (a "game:" line), so the game list's
 * few lines after QUIT (a fresh start of the program) don't replace the log of the game just played. */
void pd_switch_log(const char *dataDir) {
  char log[1024], previous[1024], line[256];
  snprintf(log, sizeof log, "%s/host.log", dataDir);
  snprintf(previous, sizeof previous, "%s/host-previous.log", dataDir);
  FILE *f = fopen(log, "r");
  bool game = false;
  if (f) {
    while (!game && fgets(line, sizeof line, f))
      game = !strncmp(line, "game: ", 6);
    fclose(f);
  }
  if (game) {
    remove(previous); // the card won't rename onto a file
    rename(log, previous);
  }
  freopen(log, "w", stderr);
}

static void exit_watch_stop(void);

void pd_switch_exit(void) {
  pd_switch_boost(false);
  exit_watch_stop();
}

/* ---- the closing down, watched ----
 * Closing a game or the program has been known to stop for good on this console (the sound's close never coming back),
 * with the save already on the card. While armed, the program ends by itself 5 s after: back to the HOME Menu rather
 * than the Homebrew Menu, nothing lost. */
static volatile u64 watchDeadline; // armGetSystemTick's, 0 = not armed
static volatile bool watchStop;
static Thread watchThread;
static bool watchStarted;

static void watch_main(void *arg) {
  (void)arg;
  while (!watchStop) {
    svcSleepThread(100000000ull);
    u64 d = watchDeadline;
    if (d && armGetSystemTick() > d) {
      fprintf(stderr, "exit: stuck for 5 s after the save, ending here\n");
      fflush(stderr);
      svcExitProcess();
    }
  }
}

void pd_switch_exit_watch(bool on) {
  if (!on) {
    watchDeadline = 0;
    return;
  }
  if (!watchStarted) {
    // Its own small thread on another core, so a stuck main thread can't hold it up.
    if (R_FAILED(threadCreate(&watchThread, watch_main, NULL, NULL, 0x4000, 0x2C, 1)))
      return;
    if (R_FAILED(threadStart(&watchThread))) {
      threadClose(&watchThread);
      return;
    }
    watchStarted = true;
  }
  watchDeadline = armGetSystemTick() + armNsToTicks(5000000000ull);
}

/* The watch ends with the program, joined before main returns: returning hands the process back to the Homebrew
 * Menu's loader, which loads the next program (this one again with a game, every game's start) into the same process,
 * and libnx stops no thread on the way. A watch left running there woke in memory the next start had reused or the
 * loader had unmapped, and every game crashed as it started (1.7.1-beta.1). */
static void exit_watch_stop(void) {
  watchDeadline = 0;
  if (!watchStarted)
    return;
  watchStop = true;
  threadWaitForExit(&watchThread);
  threadClose(&watchThread);
  watchStarted = false;
  watchStop = false;
}

/* ---- typing: the console's own keyboard ----
 * SDL's text input has brought this console down; the system's keyboard applet types instead. False when it's closed
 * without text. */
bool pd_switch_keyboard(const char *guide, const char *initial, char *out, size_t size) {
  SwkbdConfig kbd;
  if (!size || R_FAILED(swkbdCreate(&kbd, 0)))
    return false;
  swkbdConfigMakePresetDefault(&kbd);
  swkbdConfigSetGuideText(&kbd, guide);
  if (initial)
    swkbdConfigSetInitialText(&kbd, initial);
  // Past 32 characters the keyboard is a box of several lines, its Return a new line (a cheat's code lines).
  swkbdConfigSetStringLenMax(&kbd, (u32)(size - 1 < 500 ? size - 1 : 500));
  Result rc = swkbdShow(&kbd, out, size);
  swkbdClose(&kbd);
  return R_SUCCEEDED(rc);
}

/* ---- a DS game: melonDS's recompiler with fast memory, without it, or the build without the recompiler ----
 * Fast memory (the DS's memory mapped where the recompiled code reaches it directly, its misses through the fault
 * handler: switch/melonds/melonds_switch.py) and the recompiler's code memory are what no other platform tries first, so
 * a start leaves a marker (DATA/ds-recompiler-starting, naming how it started) that only a game that got going
 * (pd_switch_ds_running, about 10 s in) or ended normally takes away. Found at the next start: after fast memory, the
 * recompiler without it from now on (DATA/ds-fastmem-off, holding the version, so the next version tries again); after
 * the recompiler without it, the build without the recompiler, once. Holding L while a DS game starts does that too. DSperate (DS CORE) leaves the same marker: after a start of its
 * that didn't get going, melonDS takes over (the host puts DS CORE back). */
static char dsMarker[1024];

#ifdef POCKET_VERSION
#define PD_STR2(x) #x
#define PD_STR(x) PD_STR2(x)
static const char *dsVersion = PD_STR(POCKET_VERSION);
#else
static const char *dsVersion = "dev";
#endif

static bool read_line(const char *path, char *out, size_t size) {
  FILE *f = fopen(path, "rb");
  if (!f)
    return false;
  size_t n = fread(out, 1, size - 1, f);
  fclose(f);
  while (n && (out[n - 1] == '\n' || out[n - 1] == '\r'))
    n--;
  out[n] = 0;
  return true;
}

static void write_line(const char *path, const char *text) {
  FILE *f = fopen(path, "wb");
  if (f) {
    fprintf(f, "%s\n", text);
    fclose(f);
  }
}

enum pd_switch_ds_mode pd_switch_ds_mode(const char *dataDir, bool dsperate) {
  snprintf(dsMarker, sizeof dsMarker, "%s/ds-recompiler-starting", dataDir);
  char offPath[1024], text[64];
  snprintf(offPath, sizeof offPath, "%s/ds-fastmem-off", dataDir);
  PadState pad;
  padConfigureInput(1, HidNpadStyleSet_NpadStandard);
  padInitializeDefault(&pad);
  padUpdate(&pad);
  if (padGetButtons(&pad) & HidNpadButton_L) {
    fprintf(stderr, "DS: L held, without the recompiler this time\n");
    dsMarker[0] = 0;
    return PD_DS_INTERPRETER;
  }
  bool fastMem = !(read_line(offPath, text, sizeof text) && !strcmp(text, dsVersion));
  if (read_line(dsMarker, text, sizeof text)) {
    if (!strcmp(text, "fastmem")) {
      write_line(offPath, dsVersion);
      fprintf(stderr, "DS: the last start with fast memory didn't get going: without it from now on\n");
      fastMem = false;
    } else if (!strcmp(text, "dsperate")) {
      fprintf(stderr, "DS: the last start with DSperate didn't get going%s\n", dsperate ? ": melonDS from now on" : "");
      dsperate = false;
    } else if (!dsperate) {
      remove(dsMarker);
      fprintf(stderr, "DS: the last start with the recompiler didn't get going: without it this time\n");
      dsMarker[0] = 0;
      return PD_DS_INTERPRETER;
    }
  }
  if (dsperate) {
    write_line(dsMarker, "dsperate");
    fprintf(stderr, "DS: DSperate\n");
    return PD_DS_DSPERATE;
  }
  write_line(dsMarker, fastMem ? "fastmem" : "plain");
  fprintf(stderr, "DS: with the recompiler, %s fast memory\n", fastMem ? "with" : "without");
  return fastMem ? PD_DS_FAST_MEMORY : PD_DS_RECOMPILER;
}

void pd_switch_ds_running(void) {
  if (dsMarker[0]) {
    remove(dsMarker);
    dsMarker[0] = 0;
  }
}

/* ---- the CPU boost while a DS game runs ----
 * The processor at 1785 MHz (the speed the console itself boosts to while a game loads), the memory at 1600 MHz (the
 * docked speed) and the GPU at 460.8 MHz (the handheld's own top speed; docked it's faster already: DS RESOLUTION draws the
 * 3D there), through the clock service: one short session per change, closed at once (the service has few, and the
 * console stops when they run out). The speeds before are put back when the game ends or the program leaves. No change
 * where the clocks are already that fast, or on a system older than 8.0.0 (no clkrst). */
static u32 cpuBefore, memBefore, gpuBefore;
static bool boosted;

static const char *pd_clock_name(PcvModuleId module) {
  return module == PcvModuleId_CpuBus ? "processor" : module == PcvModuleId_GPU ? "GPU" : "memory";
}

static void clock_set(PcvModuleId module, u32 fast, u32 *before, bool on) {
  ClkrstSession s;
  if (R_FAILED(clkrstOpenSession(&s, module, 3)))
    return;
  if (on) {
    u32 cur = 0;
    if (R_SUCCEEDED(clkrstGetClockRate(&s, &cur)) && cur && cur < fast && R_SUCCEEDED(clkrstSetClockRate(&s, fast))) {
      *before = cur;
      fprintf(stderr, "boost: %s %u -> %u MHz\n", pd_clock_name(module), cur / 1000000,
              fast / 1000000);
    }
  } else if (*before) {
    clkrstSetClockRate(&s, *before);
    fprintf(stderr, "boost: %s back to %u MHz\n", pd_clock_name(module),
            *before / 1000000);
    *before = 0;
  }
  clkrstCloseSession(&s);
}

/* While boosted: the system sets its own clocks again when the console is docked or taken out (and now and then by
 * itself). Then the speed it chose is the one to put back later, and the boost goes on again. Two short sessions,
 * every 10 s at most (main.c). */
static void clock_check(PcvModuleId module, u32 fast, u32 *before) {
  ClkrstSession s;
  if (R_FAILED(clkrstOpenSession(&s, module, 3)))
    return;
  u32 cur = 0;
  if (R_SUCCEEDED(clkrstGetClockRate(&s, &cur)) && cur && cur < fast && R_SUCCEEDED(clkrstSetClockRate(&s, fast))) {
    *before = cur;
    fprintf(stderr, "boost: %s changed by the system to %u MHz, back to %u\n",
            pd_clock_name(module), cur / 1000000, fast / 1000000);
  }
  clkrstCloseSession(&s);
}

void pd_switch_boost_check(void) {
  if (!boosted || R_FAILED(clkrstInitialize()))
    return;
  clock_check(PcvModuleId_CpuBus, 1785000000u, &cpuBefore);
  clock_check(PcvModuleId_EMC, 1600000000u, &memBefore);
  clock_check(PcvModuleId_GPU, 460800000u, &gpuBefore);
  clkrstExit();
}

void pd_switch_boost(bool on) {
  if (on == boosted || !hosversionAtLeast(8, 0, 0) || R_FAILED(clkrstInitialize()))
    return;
  boosted = on;
  clock_set(PcvModuleId_CpuBus, 1785000000u, &cpuBefore, on);
  clock_set(PcvModuleId_EMC, 1600000000u, &memBefore, on);
  clock_set(PcvModuleId_GPU, 460800000u, &gpuBefore, on);
  clkrstExit();
}

bool pd_switch_handheld(void) { return appletGetOperationMode() == AppletOperationMode_Handheld; }

long pd_switch_self(const char *argv0, char *out, size_t size) {
  if (argv0 && !strncmp(argv0, "sdmc:/", 6))
    snprintf(self, sizeof self, "%s", argv0);
  else
    snprintf(self, sizeof self, "%s/pokedaisy.nro", PD_SWITCH_DIR);
  return snprintf(out, size, "%s", self);
}

bool pd_switch_relaunch(const char *rom) {
  if (!envHasNextLoad() || !self[0])
    return false;
  static char args[1536];
  // The loader splits the line at spaces outside quotes: each argument is quoted, since a ROM's name may hold spaces.
  // A name with a quote in it can't be passed that way, so that game runs in this program instead.
  if (rom && strchr(rom, '"'))
    return false;
  if (rom)
    snprintf(args, sizeof args, "\"%s\" --from-list \"%s\"", self, rom);
  else
    snprintf(args, sizeof args, "\"%s\"", self);
  return R_SUCCEEDED(envSetNextLoad(self, args));
}

/* libnx's newlib declares sysconf but has none: the DS core (DSperate) asks it for the page size before mapping a ROM,
 * which switch/include/sys/mman.h then refuses, so it reads the ROM into memory. */
long sysconf(int name) {
  return name == _SC_PAGESIZE ? 4096 : -1;
}
