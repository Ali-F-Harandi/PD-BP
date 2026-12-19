// The game's ROM on demand (rom_pager.h has why). Checked on an Old 3DS with devlink's pagetest (2026-12-14): 1,083 pieces
// of Unbound read and run on with no byte wrong; 6.6 ms a piece, almost all of it the SD card, as long as the app leaves
// the system core a fair share (at 80% of it the same read took 38 ms).
//
// The simulator (desktop/sim, PD_SIM_PAGER_MB) runs this same file over mmap / mprotect, to find reads nobody asked for.
#include "rom_pager.h"
#include "pk_rom_touch.h"

#include <limits.h>
#include <stdlib.h>
#include <string.h>
#ifdef __3DS__
#include "gpu.h"
#include "host.h"
#include <3ds.h>
#else
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <signal.h>
#include <stdio.h>
#include <sys/mman.h>
#include <sys/ucontext.h>
#include <unistd.h>
#endif

#define CHUNK 0x8000u
#define CHUNKS (PAGER_WINDOW_SIZE / CHUNK)
#define COMPANION_PIECES 96 // kept out of the core's hands: what everything but the core reads (pager_core_pages)
#define RECENT 32           // a piece asked for stays through this many more being read in

enum { ABSENT, PRESENT, PINNED };

static uint32_t poolBytes;
static uint32_t fileSize;
static volatile uint8_t state[CHUNKS];
static uint8_t mapped[CHUNKS];           // the core reads it through its own map, so only the core's say drops it
static volatile uint32_t asked[CHUNKS];  // [loads] when it was last asked for
static volatile uint32_t loads;
static uint16_t queue[CHUNKS]; // what may go, oldest first; one that may not any more is skipped when its turn comes
static bool queued[CHUNKS];
static uint32_t qHead, qCount;
static uint32_t resident; // pieces mapped
static struct pager_stats stats;
static uint32_t capBytes;  // the dev build's smaller pool (pager_stress, pager_cap), 0 = poolBytes
static bool stressing;     // pieces filled with their own number, no file

void (*pk_rom_touch_hook)(const void* at, size_t len, int write);

// --- The console / the simulator: a piece's memory, the file, a lock ---

#ifdef __3DS__
#define WINDOW_BASE (OS_HEAP_AREA_END - PAGER_WINDOW_SIZE) // the heap area's top: the app's heap stays far below it

extern FS_Archive sdmcArchive; // host.c's
static Handle selfHandle, file;
static LightLock lock;

#define lock_init() LightLock_Init(&lock)
#define lock_take() LightLock_Lock(&lock)
#define lock_give() LightLock_Unlock(&lock)
#define barrier() __dmb()
#define now_us() (svcGetSystemTick() / 268)

static bool protect(uint32_t idx, uint32_t count, bool writable) {
    if (!selfHandle && R_FAILED(svcDuplicateHandle(&selfHandle, CUR_PROCESS_HANDLE))) return false;
    return R_SUCCEEDED(svcControlProcessMemory(selfHandle, WINDOW_BASE + idx * CHUNK, 0, count * CHUNK, MEMOP_PROT,
                                               writable ? MEMPERM_READ | MEMPERM_WRITE : MEMPERM_READ));
}

static bool piece_alloc(uint32_t idx, uint32_t count) {
    u32 out;
    return R_SUCCEEDED(svcControlMemory(&out, WINDOW_BASE + idx * CHUNK, 0, count * CHUNK, MEMOP_ALLOC, MEMPERM_READ | MEMPERM_WRITE));
}

static void piece_free(uint32_t idx) {
    u32 out;
    svcControlMemory(&out, WINDOW_BASE + idx * CHUNK, 0, CHUNK, MEMOP_FREE, 0);
}

// The last open's answer from the system, for the log (pager_open_error).
static uint32_t openError;

// The name goes over as UTF-16, as fopen's does: as PATH_ASCII a game called "Pokémon ..." didn't open.
static bool file_open(const char* path) {
    static uint16_t name[PATH_MAX + 1];
    if (!strncmp(path, "sdmc:", 5)) path += 5;
    ssize_t units = utf8_to_utf16(name, (const uint8_t*) path, PATH_MAX);
    openError = 0xFFFFFFFFu; // the name itself: not UTF-8, or too long
    if (units <= 0 || units > PATH_MAX) return false;
    name[units] = 0;
    openError = (uint32_t) FSUSER_OpenFile(&file, sdmcArchive, fsMakePath(PATH_UTF16, name), FS_OPEN_READ, 0);
    if (R_FAILED(openError)) file = 0;
    return file != 0;
}

static void file_close(void) {
    if (file) FSFILE_Close(file);
    file = 0;
}

static uint32_t file_read(uint32_t offset, void* buf, uint32_t len) {
    u32 got = 0;
    return R_FAILED(FSFILE_Read(file, &got, offset, buf, len)) ? 0 : got;
}
#else
static uintptr_t windowBase;
#define WINDOW_BASE windowBase
static int file; // 0 = none
static pthread_mutex_t lock = PTHREAD_MUTEX_INITIALIZER;
#define lock_init() ((void) 0)
#define lock_take() pthread_mutex_lock(&lock)
#define lock_give() pthread_mutex_unlock(&lock)
#define barrier() __sync_synchronize()
#define now_us() 0ull

static bool protect(uint32_t idx, uint32_t count, bool writable) {
    return !mprotect((void*) (windowBase + idx * CHUNK), (size_t) count * CHUNK, writable ? PROT_READ | PROT_WRITE : PROT_READ);
}

static bool piece_alloc(uint32_t idx, uint32_t count) {
    return !mprotect((void*) (windowBase + idx * CHUNK), (size_t) count * CHUNK, PROT_READ | PROT_WRITE);
}

static void piece_free(uint32_t idx) {
    memset((void*) (windowBase + idx * CHUNK), 0xEE, state[idx] == PINNED ? CHUNK : 0);
    mprotect((void*) (windowBase + idx * CHUNK), CHUNK, PROT_NONE);
}

static bool file_open(const char* path) {
    file = open(path, O_RDONLY);
    if (file < 0) file = 0;
    return file != 0;
}

static void file_close(void) {
    if (file) close(file);
    file = 0;
}

static uint32_t file_read(uint32_t offset, void* buf, uint32_t len) {
    ssize_t got = pread(file, buf, len, offset);
    return got < 0 ? 0 : (uint32_t) got;
}
#endif

// --- The pieces ---

void pager_setup(uint32_t pool) {
    lock_init();
    poolBytes = pool & ~(CHUNK - 1);
#ifndef __3DS__
    if (!windowBase) {
        void* p = mmap(NULL, PAGER_WINDOW_SIZE, PROT_NONE, MAP_PRIVATE | MAP_ANON, -1, 0);
        if (p == MAP_FAILED) poolBytes = 0;
        else windowBase = (uintptr_t) p;
    }
#endif
}

bool pager_active(void) {
    return poolBytes != 0;
}

size_t pager_pool(void) {
    return poolBytes;
}

uint8_t* pager_window(void) {
    return (uint8_t*) WINDOW_BASE;
}

uint32_t pager_core_pages(void) {
    uint32_t budget = (capBytes ? capBytes : poolBytes) / CHUNK;
    return budget > 2 * COMPANION_PIECES ? budget - COMPANION_PIECES : budget / 2;
}

static void enqueue(uint32_t idx) {
    if (queued[idx]) return;
    queue[(qHead + qCount) % CHUNKS] = (uint16_t) idx;
    qCount++;
    queued[idx] = true;
}

// Room for one more piece: the oldest that nobody wrote to, the core doesn't have mapped and nothing asked for lately.
// Only when all of those were asked for lately does one of them go. False: every piece must stay.
static bool make_room(void) {
    for (uint32_t tries = 0, all = qCount; resident * CHUNK >= (capBytes ? capBytes : poolBytes); tries++) {
        if (!qCount) return false;
        uint16_t idx = queue[qHead];
        qHead = (qHead + 1) % CHUNKS;
        qCount--;
        queued[idx] = false;
        if (state[idx] != PRESENT || mapped[idx]) continue;
        uint32_t last = asked[idx];
        if (tries < all && loads - last < RECENT) {
            enqueue(idx);
            continue;
        }
        // Gone for whoever asks from here on; one who asked a moment before this keeps it (pager_touch's other half).
        state[idx] = ABSENT;
        barrier();
        if (asked[idx] != last) {
            state[idx] = PRESENT;
            enqueue(idx);
            continue;
        }
        piece_free(idx);
        resident--;
        stats.evictions++;
    }
    return true;
}

static void read_into(uint32_t offset, void* buf, uint32_t len) {
    uint32_t got = offset < fileSize ? file_read(offset, buf, fileSize - offset < len ? fileSize - offset : len) : 0;
    if (got < len) memset((uint8_t*) buf + got, 0xFF, len - got); // past the file's end: open bus reads 0xFF here too
}

// A piece made real: mapped, read, read-only unless it's being written. Under the lock.
static bool bring_in(uint32_t idx, bool write) {
    if (!make_room() || !piece_alloc(idx, 1)) return false;
    resident++;
    uint8_t* at = (uint8_t*) WINDOW_BASE + idx * CHUNK;
    uint64_t t0 = now_us();
    if (stressing) *(uint32_t*) at = *(uint32_t*) (at + CHUNK - 4) = idx ^ 0x5A5A0000u;
    else read_into(idx * CHUNK, at, CHUNK);
    stats.readUs += now_us() - t0;
    stats.reads++;
    asked[idx] = ++loads;
    bool keep = write || !protect(idx, 1, false);
    if (keep) stats.pinned++;
    else enqueue(idx);
    barrier();
    state[idx] = keep ? PINNED : PRESENT;
    return true;
}

static bool want(uint32_t idx, bool write) {
    if (state[idx] == ABSENT) return bring_in(idx, write);
    if (write && state[idx] == PRESENT) {
        // A patch / cheat writing the game: kept for good from now on.
        if (!protect(idx, 1, true)) return false;
        state[idx] = PINNED;
        stats.pinned++;
    }
    return true;
}

void pager_touch(const void* at, size_t len, int write) {
    uintptr_t off = (uintptr_t) at - (uintptr_t) WINDOW_BASE;
    if (off >= PAGER_WINDOW_SIZE || !len) return;
    uint32_t last = (uint32_t) ((len > PAGER_WINDOW_SIZE - off ? PAGER_WINDOW_SIZE - 1 : off + len - 1) / CHUNK);
    for (uint32_t idx = (uint32_t) (off / CHUNK); idx <= last; idx++) {
        asked[idx] = loads;
        barrier();
        uint8_t now = state[idx];
        if (now == PINNED || (now == PRESENT && !write)) continue;
        lock_take();
        want(idx, write != 0);
        lock_give();
    }
}

void pager_core_page(uint32_t idx, int on) {
    if (idx >= CHUNKS) return;
    lock_take();
    if (on) {
        want(idx, idx == 0); // the first holds the cartridge's GPIO registers, which the core writes
        mapped[idx] = 1;
    } else {
        mapped[idx] = 0;
        if (state[idx] == PRESENT) enqueue(idx);
    }
    lock_give();
}

// --- Reading ahead: a pass over the whole game (a first start's, host/pd_rom_scan.c) names what it reads next, and a
// thread brings that in while the pass works on what's there. The SD card and the searches took turns before. ---

#define AHEAD_PIECES 4 // read in one go: one request to the system for 128 KB costs less than four
static volatile uint32_t aheadFrom, aheadTo; // pieces still to come
static volatile bool aheadOver;
static bool aheadOn;

// The first pieces of [from, to) not in memory, a few at once. Where to go on from.
static uint32_t bring_ahead(uint32_t from, uint32_t to) {
    while (from < to && state[from] != ABSENT) from++;
    if (from >= to) return to;
    lock_take();
    uint32_t count = 0;
    while (count < AHEAD_PIECES && from + count < to && state[from + count] == ABSENT && make_room()) {
        resident++;
        count++;
    }
    if (count && piece_alloc(from, count)) {
        uint64_t t0 = now_us();
        read_into(from * CHUNK, (uint8_t*) WINDOW_BASE + from * CHUNK, count * CHUNK);
        stats.readUs += now_us() - t0;
        stats.reads += count;
        bool keep = !protect(from, count, false);
        for (uint32_t i = from; i < from + count; i++) {
            asked[i] = ++loads;
            if (keep) stats.pinned++;
            else enqueue(i);
        }
        barrier();
        for (uint32_t i = from; i < from + count; i++) state[i] = keep ? PINNED : PRESENT;
    } else {
        resident -= count; // no memory for them: the pass asks for its own
        count = to - from;
    }
    lock_give();
    return from + count;
}

#ifdef __3DS__
static LightEvent aheadWake;
static Thread aheadThread;
#define ahead_wait() LightEvent_Wait(&aheadWake)
#define ahead_signal() LightEvent_Signal(&aheadWake)
#else
static pthread_mutex_t aheadLock = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t aheadCond = PTHREAD_COND_INITIALIZER;
static bool aheadSignal;
static pthread_t aheadThread;

static void ahead_signal(void) {
    pthread_mutex_lock(&aheadLock);
    aheadSignal = true;
    pthread_cond_signal(&aheadCond);
    pthread_mutex_unlock(&aheadLock);
}

static void ahead_wait(void) {
    pthread_mutex_lock(&aheadLock);
    while (!aheadSignal) pthread_cond_wait(&aheadCond, &aheadLock);
    aheadSignal = false;
    pthread_mutex_unlock(&aheadLock);
}
#endif

static void ahead_run(void) {
    uint32_t next = 0;
    while (!aheadOver) {
        uint32_t from = aheadFrom, to = aheadTo;
        if (next < from) next = from;
        if (next < to) next = bring_ahead(next, to);
        else ahead_wait();
    }
}

#ifdef __3DS__
static void ahead_main(void* p) {
    (void) p;
    ahead_run();
}
#else
static void* ahead_main(void* p) {
    (void) p;
    ahead_run();
    return NULL;
}
#endif

void pager_ahead(const void* at, size_t len) {
    if (!len) {
        if (!aheadOn) return;
        aheadOver = true;
        ahead_signal();
#ifdef __3DS__
        threadJoin(aheadThread, U64_MAX);
        threadFree(aheadThread);
#else
        pthread_join(aheadThread, NULL);
#endif
        aheadOn = false;
        return;
    }
    uintptr_t off = (uintptr_t) at - (uintptr_t) WINDOW_BASE;
    if (!file || off >= PAGER_WINDOW_SIZE) return; // the whole game is in memory
    aheadTo = (uint32_t) ((len > PAGER_WINDOW_SIZE - off ? PAGER_WINDOW_SIZE : off + len) + CHUNK - 1) / CHUNK;
    aheadFrom = (uint32_t) (off / CHUNK);
    if (aheadOn) {
        ahead_signal();
        return;
    }
    aheadOver = false;
#ifdef __3DS__
    // Over the pass on its own core: it only runs to ask for the next pieces, and the pass goes on while they're read.
    LightEvent_Init(&aheadWake, RESET_ONESHOT);
    s32 priority = 0x30;
    svcGetThreadPriority(&priority, CUR_THREAD_HANDLE);
    aheadThread = threadCreate(ahead_main, NULL, 0x2000, priority - 1, -2, false);
    aheadOn = aheadThread != NULL;
#else
    aheadSignal = false;
    aheadOn = !pthread_create(&aheadThread, NULL, ahead_main, NULL);
#endif
}

// --- The net: a read nobody asked for, caught as a data abort. Counted, so the dev link can say where (`pager`). ---

static bool handle(uintptr_t far, bool write, uintptr_t pc, uintptr_t lr) {
    uint32_t idx = (uint32_t) ((far - WINDOW_BASE) / CHUNK);
    if (!file && !resident && !stressing) return false; // nothing open: a real stray access
    lock_take();
    bool ok = want(idx, write);
    if (ok) {
        uint32_t n = stats.faults++;
        if (n < PAGER_FAULTS_KEPT) stats.at[n] = (struct pager_fault) { pc, lr, (uint32_t) (far - WINDOW_BASE) };
    }
    lock_give();
    return ok;
}

#ifdef __3DS__
// Back to the faulting instruction with every register as it was (user mode has no exception return): pc and r0 are put
// just under the thread's stack pointer and popped last.
__attribute__((naked, target("arm"), noreturn)) static void resume(CpuRegisters* r __attribute__((unused))) {
    __asm__ volatile(
        "ldr r1, [r0, #0x3C]\n" // pc
        "ldr r2, [r0, #0x40]\n" // cpsr
        "tst r2, #0x20\n"
        "orrne r1, r1, #1\n"    // a Thumb instruction
        "ldr r3, [r0, #0x34]\n" // sp
        "sub r3, r3, #8\n"
        "str r1, [r3, #4]\n"
        "ldr r1, [r0]\n"
        "str r1, [r3]\n"
        "msr CPSR_fs, r2\n"     // the flags and GE bits
        "ldr lr, [r0, #0x38]\n"
        "mov sp, r3\n"
        "add r0, r0, #4\n"
        "ldm r0, {r1-r12}\n"
        "pop {r0, pc}\n");
}

// A fault a piece can answer: nothing mapped there (a section's or a page's translation), or a write to a read-only one.
// Any other (an unaligned ldm ...) would fault again for ever.
static bool missing_piece(u32 fsr) {
    u32 status = (fsr & 0xF) | (fsr >> 6 & 0x10);
    return status == 0x5 || status == 0x7 || status == 0xD || status == 0xF;
}

// Runs on the faulting thread's own stack, below the exception data the kernel wrote there; the registers are copied
// further down first, since resume() writes just under the thread's stack pointer.
__attribute__((target("arm"), noreturn)) static void on_fault(ERRF_ExceptionInfo* e, CpuRegisters* r) {
    CpuRegisters regs = *r;
    if (e->type == ERRF_EXCEPTION_DATA_ABORT && e->far >= WINDOW_BASE && e->far < WINDOW_BASE + PAGER_WINDOW_SIZE &&
        missing_piece(e->fsr)) {
        // The faulting thread may have been filling its IPC command buffer: the file's read uses the same buffer.
        u32 saved[64];
        u32* cmd = getThreadCommandBuffer();
        memcpy(saved, cmd, sizeof saved);
        bool ok = handle(e->far, (e->fsr >> 11) & 1, regs.pc, regs.lr);
        memcpy(cmd, saved, sizeof saved);
        if (ok) resume(&regs);
    }
    // Not the game's window: the handler goes and the instruction faults again, for the system (Luma's dump) to see.
    *(u32*) ((u8*) getThreadLocalStorage() + 0x40) = 0;
    resume(&regs);
}

void pager_thread_init(void) {
    if (!poolBytes) return;
    threadOnException(on_fault, RUN_HANDLER_ON_FAULTING_STACK, WRITE_DATA_TO_FAULTING_STACK);
}

#else
static void on_fault(int sig, siginfo_t* si, void* uc) {
    uintptr_t far = (uintptr_t) si->si_addr, pc = 0, lr = 0;
    bool write = false;
#if defined(__APPLE__) && defined(__aarch64__)
    ucontext_t* u = uc;
    pc = (uintptr_t) u->uc_mcontext->__ss.__pc;
    lr = (uintptr_t) u->uc_mcontext->__ss.__lr;
    write = u->uc_mcontext->__es.__esr >> 6 & 1;
#else
    (void) uc;
#endif
    if (windowBase && far >= windowBase && far < windowBase + PAGER_WINDOW_SIZE && handle(far, write, pc, lr)) return;
    signal(sig, SIG_DFL);
    raise(sig);
}

void pager_thread_init(void) {
    struct sigaction sa = { 0 };
    sa.sa_sigaction = on_fault;
    sa.sa_flags = SA_SIGINFO;
    sigaction(SIGSEGV, &sa, NULL);
    sigaction(SIGBUS, &sa, NULL);
}
#endif

// --- A game opened and closed ---

static void drop_all(void) {
    for (uint32_t i = 0; i < CHUNKS; i++) {
        if (state[i] != ABSENT) piece_free(i);
        state[i] = ABSENT;
        mapped[i] = 0;
        queued[i] = false;
    }
    resident = qHead = qCount = 0;
}

static void close_game(void) {
    pk_rom_touch_hook = NULL;
    drop_all();
    file_close();
    fileSize = 0;
    memset(&stats, 0, sizeof stats);
}

bool pager_open(const char* path, uint32_t size) {
    if (!poolBytes) return false;
    lock_take();
    close_game();
    bool ok = file_open(path);
    if (ok) {
        fileSize = size;
        pk_rom_touch_hook = pager_touch;
    }
    lock_give();
    return ok;
}

uint32_t pager_open_error(void) {
#ifdef __3DS__
    return openError;
#else
    return (uint32_t) errno;
#endif
}

uint8_t* pager_commit(uint32_t size) {
    if (!poolBytes) return NULL;
    size = (size + CHUNK - 1) & ~(CHUNK - 1);
    if (size > poolBytes || size > PAGER_WINDOW_SIZE) return NULL;
    lock_take();
    close_game();
    bool ok = size == 0 || piece_alloc(0, size / CHUNK);
    if (ok) {
        for (uint32_t i = 0; i < size / CHUNK; i++) state[i] = PINNED;
        resident = size / CHUNK;
        stats.pinned = resident;
    }
    lock_give();
    return ok ? (uint8_t*) WINDOW_BASE : NULL;
}

void pager_close(void) {
    if (!poolBytes) return;
    lock_take();
    close_game();
    lock_give();
}

void pager_get_stats(struct pager_stats* out) {
    lock_take();
    *out = stats;
    out->resident = resident;
    out->budget = poolBytes / CHUNK;
    lock_give();
}

#if defined(PD_DEV) && defined(__3DS__)
// The dev link's `pagercap`: the next game gets this much of the pool, so pieces go and come back within a minute's play.
void pager_cap(uint32_t bytes) {
    lock_take();
    capBytes = bytes & ~(CHUNK - 1);
    if (capBytes > poolBytes) capBytes = 0;
    lock_give();
}

// The dev link's check of the two ways a piece comes in, with no SD card in between (a piece is filled with its number):
// through the exception handler, or through a plain call. Two threads, one a core, over a small pool, so nearly every
// access brings one in and drops another; a little float work between, as a game's threads have. Returns the words read
// back wrong; *done the pieces brought in. Only from the library (it drops whatever is mapped).
#define STRESS_CAP (64 * CHUNK)
struct stress {
    bool faults, sleeps;
    uint32_t count, seed;
    volatile uint32_t wrong, done;
    volatile float sum;
};

static volatile bool stressOver;

static void stress_run(void* p) {
    struct stress* s = p;
    uint32_t x = s->seed;
    float f = 1.0f;
    for (uint32_t i = 0; i < s->count; i++) {
        x ^= x << 13;
        x ^= x >> 17;
        x ^= x << 5;
        uint32_t idx = x % CHUNKS, got;
        const volatile u32* at = (const volatile u32*) (WINDOW_BASE + idx * CHUNK + (x & 0x10000 ? CHUNK - 4 : 0));
        if (s->faults) {
            got = *at;
        } else {
            lock_take();
            if (state[idx] == ABSENT) bring_in(idx, false);
            got = state[idx] == ABSENT ? 0 : *at;
            lock_give();
        }
        if (got != (idx ^ 0x5A5A0000u)) s->wrong++;
        f = f * 1.0001f + (float) (got & 0xFF);
        if (f > 1e6f) f = 1.0f;
        s->done = i + 1;
        if (s->sleeps) {
            if (stressOver) break;
            svcSleepThread(20000 + (x >> 8) % 300000);
        }
    }
    s->sum = f;
}

// with: 1 = the draw thread (core 1) at it too, 2 = a higher thread on this core waking every 20-320 us, which
// interrupts this one anywhere.
uint32_t pager_stress(bool faults, uint32_t with, uint32_t count, uint32_t* done) {
    if (!poolBytes) return 0;
    pager_close();
    lock_take();
    stressing = true;
    capBytes = STRESS_CAP;
    memset(&stats, 0, sizeof stats);
    lock_give();
    static struct stress a, b;
    a = (struct stress) { .faults = faults, .count = count, .seed = 0x1234567 };
    b = (struct stress) { .faults = faults, .count = count, .seed = 0x89ABCDE };
    s32 priority = 0x30;
    svcGetThreadPriority(&priority, CUR_THREAD_HANDLE);
    static struct stress c;
    c = (struct stress) { .faults = faults, .sleeps = true, .count = UINT32_MAX, .seed = 0x7654321 };
    stressOver = false;
    bool core1 = (with & 1) && gpu_borrow_draw_thread(stress_run, &b);
    Thread higher = with & 2 ? threadCreate(stress_run, &c, 0x4000, 0x28, 0, false) : NULL;
    host_log("pager stress: %s, core 1 %d, higher thread %d", faults ? "faults" : "calls", core1, higher != NULL);
    stress_run(&a);
    if (core1) gpu_borrow_wait();
    stressOver = true;
    if (higher) {
        threadJoin(higher, U64_MAX);
        threadFree(higher);
    }
    lock_take();
    drop_all();
    stressing = false;
    capBytes = 0;
    if (done) *done = stats.reads;
    lock_give();
    return a.wrong + b.wrong + c.wrong;
}
#endif
