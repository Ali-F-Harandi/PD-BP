#include <cerrno>
#include <chrono>
#include <csignal>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iterator>
#include <string>
#include <thread>
#include <vector>
#include <fcntl.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <unistd.h>

// The kernel's file-size limit produces real short writes. The other failure points use injected
// return values around real file operations, so each test checks the actual replacement on disk.
enum class Fault { none, fdopen, flush, sync, close, replace };
static thread_local Fault fault = Fault::none;
static thread_local int failedStreamFd = -1;

static int failIo()
{
    errno = EIO;
    return -1;
}

static FILE* openStream(int fd, const char* mode)
{
    if (fault != Fault::fdopen) return fdopen(fd, mode);
    failedStreamFd = fd;
    errno = EINTR;
    return nullptr;
}

static int flushFile(FILE* file) { return fault == Fault::flush ? failIo() : fflush(file); }
static int syncFile(int fd) { return fault == Fault::sync ? failIo() : fsync(fd); }
static int closeFile(FILE* file)
{
    int result = fclose(file);
    return fault == Fault::close ? failIo() : result;
}
static int renameFile(const char* from, const char* to)
{
    return fault == Fault::replace ? failIo() : rename(from, to);
}

// Every save written is given the current time by name (a file system can leave the old one: PD-JV44N9).
static std::string stamped;
static int stamps = 0;
static int stampFile(int dir, const char* path, const timespec* times, int flags)
{
    stamped = path;
    ++stamps;
    return times ? failIo() : utimensat(dir, path, times, flags);
}

#define fdopen openStream
#define utimensat stampFile
#define fflush flushFile
#define fsync syncFile
#define fclose closeFile
#define rename renameFile
#include "pk_nds_save.h"
#undef utimensat
#undef rename
#undef fclose
#undef fsync
#undef fflush
#undef fdopen

namespace fs = std::filesystem;
using pk::nds::BatterySave;

#define CHECK(c) do { if (!(c)) { fprintf(stderr, "FAIL line %d: %s\n", __LINE__, #c); return false; } } while (0)

static const std::vector<uint8_t> oldBattery(512 * 1024, 0xA5);
static const std::vector<uint8_t> newBattery(512 * 1024, 0x3C);

static bool writeBaseline(const fs::path& path)
{
    std::ofstream file(path, std::ios::binary);
    file.write(reinterpret_cast<const char*>(oldBattery.data()), oldBattery.size());
    file.close();
    return !!file;
}

static std::vector<uint8_t> readBattery(const fs::path& path)
{
    std::ifstream file(path, std::ios::binary);
    return {std::istreambuf_iterator<char>(file), std::istreambuf_iterator<char>()};
}

static bool testFaults(const fs::path& folder)
{
    BatterySave save;
    save.path = (folder / "battery.sav").string();
    CHECK(writeBaseline(save.path));
    rlimit original{};
    CHECK(getrlimit(RLIMIT_FSIZE, &original) == 0);
    CHECK(signal(SIGXFSZ, SIG_IGN) != SIG_ERR);
    for (auto limit : {0, 4096}) {
        save.update(newBattery.data(), newBattery.size());
        rlimit capped{static_cast<rlim_t>(limit), original.rlim_max};
        CHECK(setrlimit(RLIMIT_FSIZE, &capped) == 0);
        bool result = save.flush();
        CHECK(setrlimit(RLIMIT_FSIZE, &original) == 0);
        CHECK(!result && save.pending() && save.failed());
        CHECK(readBattery(save.path) == oldBattery);
    }

    for (auto mode : {Fault::flush, Fault::sync, Fault::close, Fault::replace}) {
        fault = mode;
        const bool result = save.flush();
        fault = Fault::none;
        CHECK(!result && save.pending() && save.failed());
        CHECK(readBattery(save.path) == oldBattery);
    }
    fault = Fault::fdopen;
    const bool opened = save.flush();
    fault = Fault::none;
    CHECK(!opened && save.pending() && save.failed());
    CHECK(failedStreamFd >= 0 && fcntl(failedStreamFd, F_GETFD) == -1 && errno == EBADF);
    CHECK(readBattery(save.path) == oldBattery);
    CHECK(std::distance(fs::directory_iterator(folder), fs::directory_iterator()) == 1);

    // Clearing the I/O fault allows the latest staged bytes to commit after the retry interval.
    std::vector<uint8_t> latestBattery(512 * 1024, 0x64);
    save.update(latestBattery.data(), latestBattery.size());
    for (int i = 0; i < 119; ++i) CHECK(!save.frameElapsed());
    CHECK(readBattery(save.path) == oldBattery);
    CHECK(save.frameElapsed() && save.flush());
    CHECK(!save.settling() && !save.pending() && !save.failed() && !save.flush());
    CHECK(readBattery(save.path) == latestBattery);
    return true;
}

static bool testDisabledAndEmptyWrites(const fs::path& folder)
{
    BatterySave save;
    CHECK(!save.settling());
    save.update(newBattery.data(), newBattery.size());
    CHECK(save.settling() && !save.pending() && !save.failed() && !save.flush());
    for (int i = 0; i < 30; ++i) CHECK(!save.frameElapsed());
    CHECK(!save.settling());
    save.path = (folder / "readonly.sav").string();
    CHECK(writeBaseline(save.path));
    save.readOnly = true;
    save.update(newBattery.data(), newBattery.size());
    CHECK(save.settling() && !save.pending() && !save.failed() && !save.flush());
    for (int i = 0; i < 30; ++i) CHECK(!save.frameElapsed());
    CHECK(!save.settling());
    CHECK(readBattery(save.path) == oldBattery);
    save.readOnly = false;
    save.update(nullptr, 0);
    CHECK(!save.pending() && !save.flush());
    CHECK(readBattery(save.path) == oldBattery);
    save.update(newBattery.data(), newBattery.size());
    save.update(nullptr, 0);
    CHECK(save.pending() && save.flush());
    CHECK(readBattery(save.path) == newBattery);
    // Write protection can also change after opening an originally writable file.
    if (geteuid() != 0) {
        fs::permissions(save.path, fs::perms::owner_write, fs::perm_options::remove);
        save.update(oldBattery.data(), oldBattery.size());
        CHECK(!save.flush() && save.pending() && save.failed());
        CHECK(readBattery(save.path) == newBattery);
    }
    return true;
}

static bool testNewSaveAndDistinctTemporaryFiles(const fs::path& folder)
{
    BatterySave first;
    BatterySave second;
    first.path = (folder / (std::string(244, 'a') + ".sav")).string();
    second.path = (folder / "second.sav").string();
    CHECK(!fs::exists(first.path) && !fs::exists(second.path));
    first.update(oldBattery.data(), oldBattery.size());
    second.update(newBattery.data(), newBattery.size());
    for (int i = 0; i < 29; ++i) CHECK(!first.frameElapsed() && !second.frameElapsed());
    CHECK(first.frameElapsed() && second.frameElapsed());

    bool firstResult = false, secondResult = false;
    std::thread firstCommit([&] { firstResult = first.flush(); });
    std::thread secondCommit([&] { secondResult = second.flush(); });
    firstCommit.join();
    secondCommit.join();
    CHECK(firstResult && secondResult);
    CHECK(readBattery(first.path) == oldBattery && readBattery(second.path) == newBattery);
    return true;
}

static bool testLinkedSavePreservesFileMode(const fs::path& folder)
{
    const auto original = folder / "target.sav";
    const auto link = folder / "link.sav";
    CHECK(writeBaseline(original));
    const auto mode = fs::perms::owner_read | fs::perms::owner_write | fs::perms::group_read;
    fs::permissions(original, mode);
    fs::create_symlink(original.filename(), link);

    BatterySave save;
    save.path = link.string();
    save.update(newBattery.data(), newBattery.size());
    CHECK(save.flush());
    CHECK(fs::is_symlink(link) && readBattery(original) == newBattery);
    CHECK(fs::status(original).permissions() == mode);

    fs::remove(original);
    save.update(oldBattery.data(), oldBattery.size());
    CHECK(save.flush() && fs::is_symlink(link));
    CHECK(readBattery(original) == oldBattery);

    fs::remove(original);
    fs::create_symlink(link.filename(), original);
    save.update(newBattery.data(), newBattery.size());
    CHECK(!save.flush() && save.pending());
    CHECK(fs::is_symlink(original) && fs::is_symlink(link));
    return true;
}

static bool testFolderWithoutNewFiles(const fs::path& folder)
{
    // A folder that takes no new file, the save in it writable: written in place, the folder left as it was.
    if (geteuid() == 0) return true; // root writes anywhere
    const auto locked = folder / "locked";
    fs::create_directory(locked);
    const auto path = locked / "inplace.sav";
    CHECK(writeBaseline(path));
    fs::permissions(locked, fs::perms::owner_read | fs::perms::owner_exec);
    BatterySave save;
    save.path = path.string();
    save.update(newBattery.data(), newBattery.size());
    const bool flushed = save.flush();
    const auto after = readBattery(path);
    const auto entries = std::distance(fs::directory_iterator(locked), fs::directory_iterator());
    fs::permissions(locked, fs::perms::owner_all);
    CHECK(flushed && !save.pending() && !save.failed());
    CHECK(after == newBattery && entries == 1);
    // No file yet there: nothing to write over, so it waits (pending) as before.
    fs::permissions(locked, fs::perms::owner_read | fs::perms::owner_exec);
    BatterySave fresh;
    fresh.path = (locked / "new.sav").string();
    fresh.update(newBattery.data(), newBattery.size());
    const bool created = fresh.flush();
    fs::permissions(locked, fs::perms::owner_all);
    CHECK(!created && fresh.pending() && !fs::exists(fresh.path));
    return true;
}

// The async path (pk_nds.cpp's runFrame / pk_ndsm_flush_save): a write that finishes only settles the save when it
// wrote the bytes staged now. A state load's save (update) or a newer stage while it ran must still reach the file.
static bool testAsyncResultOnlySettlesItsOwnBytes(const fs::path& folder)
{
    using pk::nds::AsyncBatteryFlusher;
    BatterySave save;
    save.path = (folder / "async.sav").string();
    CHECK(writeBaseline(save.path));
    AsyncBatteryFlusher flusher;
    auto settle = [&] { for (int i = 0; i < 30; ++i) save.frameElapsed(); };
    auto harvest = [&] {
        flusher.waitIdle();
        bool ok = false;
        if (flusher.pollResult(ok)) save.noteAsyncResult(ok);
    };

    // The game writes A; it settles and goes to the flusher.
    save.markDirty();
    settle();
    CHECK(save.frameElapsed() && save.dirty());
    CHECK(save.stage(newBattery.data(), newBattery.size()));
    std::string path;
    std::vector<uint8_t> bytes;
    CHECK(save.takeForAsyncFlush(path, bytes) && save.inFlight());
    CHECK(!save.takeForAsyncFlush(path, bytes));   // one write at a time
    CHECK(!save.flush());                          // never beside one in flight
    flusher.enqueue(path, bytes);
    // While it runs a state is loaded: its save (B) is staged by update().
    std::vector<uint8_t> stateBattery(512 * 1024, 0x77);
    save.update(stateBattery.data(), stateBattery.size());
    // pk_ndsm_flush_save: the old write's success must not drop B.
    harvest();
    CHECK(!save.inFlight() && save.pending() && !save.failed());
    CHECK(readBattery(save.path) == newBattery);
    CHECK(save.flush() && !save.pending());
    CHECK(readBattery(save.path) == stateBattery);

    // A write that matches what's staged settles it.
    save.markDirty();
    settle();
    CHECK(save.frameElapsed());
    CHECK(save.stage(oldBattery.data(), oldBattery.size()));
    CHECK(save.takeForAsyncFlush(path, bytes));
    flusher.enqueue(path, bytes);
    // The game writes again meanwhile: dirty, so still pending after the old write lands.
    save.markDirty();
    harvest();
    CHECK(save.pending() && save.dirty());
    CHECK(readBattery(save.path) == oldBattery);
    settle();
    CHECK(save.frameElapsed());
    CHECK(save.stage(newBattery.data(), newBattery.size()));
    CHECK(save.takeForAsyncFlush(path, bytes));
    flusher.enqueue(path, bytes);
    harvest();
    CHECK(!save.pending() && !save.inFlight() && !save.failed());
    CHECK(readBattery(save.path) == newBattery);

    // A failed write keeps the bytes and retries them after the back-off.
    save.update(stateBattery.data(), stateBattery.size());
    settle();
    CHECK(save.frameElapsed());
    CHECK(save.takeForAsyncFlush(path, bytes));
    flusher.enqueue(save.path + "/not-a-folder/x.sav", bytes);
    harvest();
    CHECK(save.pending() && save.failed() && !save.inFlight());
    for (int i = 0; i < 119; ++i) CHECK(!save.frameElapsed());
    CHECK(save.frameElapsed() && save.takeForAsyncFlush(path, bytes));
    flusher.enqueue(path, bytes);
    harvest();
    CHECK(!save.pending() && !save.failed());
    CHECK(readBattery(save.path) == stateBattery);
    flusher.shutdown();
    return true;
}

static bool testSaveGetsTheCurrentTime(const fs::path& folder)
{
    const auto lastYear = fs::file_time_type::clock::now() - std::chrono::hours(24 * 365);
    const auto isNew = [&](const fs::path& path) {
        return fs::file_time_type::clock::now() - fs::last_write_time(path) < std::chrono::minutes(1);
    };
    const std::string path = (folder / "times.sav").string();
    for (const bool inPlace : {false, true}) {
        CHECK(writeBaseline(path));
        fs::last_write_time(path, lastYear);
        stamps = 0;
        CHECK(inPlace ? pk::nds::writeBatteryInPlace(path, newBattery.data(), newBattery.size())
                      : pk::nds::replaceBatteryFile(path, newBattery.data(), newBattery.size()));
        CHECK(stamps == 1 && stamped == path && isNew(path));
        CHECK(readBattery(path) == newBattery);
    }
    // A write that failed leaves the old save its old time.
    CHECK(writeBaseline(path));
    fs::last_write_time(path, lastYear);
    stamps = 0;
    fault = Fault::replace;
    const bool written = pk::nds::replaceBatteryFile(path, newBattery.data(), newBattery.size());
    fault = Fault::none;
    CHECK(!written && stamps == 0 && !isNew(path) && readBattery(path) == oldBattery);
    fs::remove(path);
    return true;
}

int main()
{
    std::string pattern = (fs::temp_directory_path() / "pk-nds-save-test-XXXXXX").string();
    if (!mkdtemp(pattern.data())) return 1;
    const fs::path folder = pattern;
    const bool passed = testFaults(folder) && testSaveGetsTheCurrentTime(folder) && testDisabledAndEmptyWrites(folder) &&
        testNewSaveAndDistinctTemporaryFiles(folder) && testLinkedSavePreservesFileMode(folder) &&
        testFolderWithoutNewFiles(folder) && testAsyncResultOnlySettlesItsOwnBytes(folder);
    fs::remove_all(folder);
    if (passed) puts("pk_nds_save: all passed");
    return passed ? 0 : 1;
}
