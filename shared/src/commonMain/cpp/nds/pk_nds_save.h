#pragma once

#include <atomic>
#include <cerrno>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <mutex>
#include <sys/stat.h>
#include <string>
#include <thread>
#include <vector>

#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
// MoveFileExA only: no min / max macros, which would break melonDS's headers and std::min after this one.
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#else
#include <fcntl.h>
#include <unistd.h>
#endif

namespace pk::nds {

// The save just written gets the current time by name, as mGBA does for its own (vfs-fd.c's futimes): on a player's Thor the
// bytes changed and the file kept its old time, so Syncthing never sent the save (PD-JV44N9). A file system that takes no
// times is no failure: the save itself is written. The consoles' C libraries declare the call and don't have it (the Switch
// app didn't link).
inline void stampBattery(const std::string& destination)
{
#if !defined(_WIN32) && !defined(__SWITCH__) && !defined(__vita__) && !defined(__3DS__)
    (void) !utimensat(AT_FDCWD, destination.c_str(), nullptr, 0);
#else
    (void) destination;   // the write sets it by itself
#endif
}

// The folder takes no new file but the save itself can be written (some shared storage lets an app write a file it may
// not create a neighbour of): the bytes go over the file where it is, never truncating it first, so a write that fails
// part way leaves the old bytes after it rather than an empty file. Cut to the save's length only once it's all written.
inline bool writeBatteryInPlace(const std::string& destination, const uint8_t* bytes, size_t count)
{
    FILE* file = fopen(destination.c_str(), "r+b");
    if (!file) return false;
    bool ok = fwrite(bytes, 1, count, file) == count && fflush(file) == 0;
#ifdef _WIN32
    ok = ok && _commit(_fileno(file)) == 0 && _chsize_s(_fileno(file), (long long) count) == 0;
#else
    ok = ok && ftruncate(fileno(file), (off_t) count) == 0 && fsync(fileno(file)) == 0;
#endif
    ok = fclose(file) == 0 && ok;
    if (ok) stampBattery(destination);
    return ok;
}

inline bool replaceBatteryFile(const std::string& path, const uint8_t* bytes, size_t count)
{
    // A save can be linked to another folder. Replace the data at the target and keep the link.
    namespace fs = std::filesystem;
    fs::path resolved(path);
    for (int links = 0;; ++links) {
        std::error_code error;
        const auto status = fs::symlink_status(resolved, error);
        if (error && error != std::errc::no_such_file_or_directory) return false;
        if (!fs::is_symlink(status)) break;
        if (links == 40) return false; // Bound traversal if the links form a cycle.
        const auto target = fs::read_symlink(resolved, error);
        if (error) return false;
        resolved = resolved.parent_path() / target;
    }
    const std::string destination = resolved.string();
    // Replacing a directory entry can be allowed even if the existing file is write-protected.
#ifdef _WIN32
    const bool replacing = _access(destination.c_str(), 0) == 0;
    if (_access(destination.c_str(), 2) != 0 && errno != ENOENT) return false;
#else
    struct stat existing {};
    const bool replacing = stat(destination.c_str(), &existing) == 0;
    if (replacing) {
        if (!S_ISREG(existing.st_mode) || access(destination.c_str(), W_OK) != 0) return false;
    } else if (errno != ENOENT) {
        return false;
    }
#endif
    // A short name in the destination directory works even for a long ROM name.
#ifdef _WIN32
    const auto slash = destination.find_last_of("/\\");
    const size_t prefix = slash == std::string::npos ? (destination.size() > 1 && destination[1] == ':' ? 2 : 0) : slash + 1;
#else
    const auto slash = destination.find_last_of('/');
    const size_t prefix = slash == std::string::npos ? 0 : slash + 1;
#endif
    std::string temporary = destination.substr(0, prefix) + ".pokedaisy-save-XXXXXX";
#ifdef _WIN32
    if (_mktemp_s(temporary.data(), temporary.size() + 1) != 0) return false;
    const int fd = _open(temporary.c_str(), _O_WRONLY | _O_CREAT | _O_EXCL | _O_BINARY | _O_NOINHERIT,
        _S_IREAD | _S_IWRITE);
#else
    const int fd = mkstemp(temporary.data());
#endif
    if (fd < 0) return replacing && writeBatteryInPlace(destination, bytes, count);

    // The original remains in place until the complete replacement is on disk and closed.
#ifdef _WIN32
    FILE* file = _fdopen(fd, "wb");
#else
    FILE* file = fdopen(fd, "wb");
#endif
    if (file) {
        bool ok = fwrite(bytes, 1, count, file) == count && fflush(file) == 0;
#ifdef _WIN32
        ok = ok && _commit(fd) == 0;
#else
        if (ok && replacing) {
            // Some shared-storage filesystems report fixed modes and do not support chmod.
            struct stat staged {};
            const auto mode = existing.st_mode & 0777;
            ok = fstat(fd, &staged) == 0 &&
                ((staged.st_mode & 0777) == mode || fchmod(fd, mode) == 0);
        }
        ok = ok && fsync(fd) == 0;
#endif
        const int closed = fclose(file);
        if (ok && closed == 0) {
#ifdef _WIN32
            if (MoveFileExA(temporary.c_str(), destination.c_str(), MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH)) return true;
#else
            if (rename(temporary.c_str(), destination.c_str()) == 0) {
                stampBattery(destination);
                return true;
            }
#endif
        }
    } else {
#ifdef _WIN32
        _close(fd);
#else
        close(fd);
#endif
    }
    remove(temporary.c_str());
    return false;
}

class BatterySave {
public:
    std::string path;
    bool readOnly = false;

    void markDirty()
    {
        quietFrames_ = 0;
        if (path.empty() || readOnly) return;
        dirty_ = true;
    }

    bool stage(const uint8_t* data, size_t length)
    {
        if (!data || length == 0 || path.empty() || readOnly) return false;
        bytes_.assign(data, data + length);
        ++generation_;
        dirty_ = false;
        pending_ = true;
        return true;
    }

    void update(const uint8_t* data, size_t length)
    {
        if (!data || length == 0) return;
        quietFrames_ = 0;
        if (path.empty() || readOnly) return;
        bytes_.assign(data, data + length);
        ++generation_;
        dirty_ = false;
        pending_ = true;
    }

    bool dirty() const { return dirty_; }
    bool pending() const { return pending_ || dirty_; }
    bool failed() const { return failed_; }
    bool inFlight() const { return inFlight_; }
    bool settling() const { return quietFrames_ < QUIET_FRAMES; }

    // Called once after each emulated frame. A failed commit gets another attempt only after backoff.
    bool frameElapsed()
    {
        if (settling()) ++quietFrames_;
        if (!pending_ && !dirty_) return false;
        if (inFlight_) return false;
        if (retryFrames_ > 0) --retryFrames_;
        return !settling() && retryFrames_ == 0;
    }

    bool takeForAsyncFlush(std::string& outPath, std::vector<uint8_t>& outBytes)
    {
        if (!pending_ || inFlight_) return false;
        outPath = path;
        outBytes = bytes_;
        inFlight_ = true;
        inFlightGeneration_ = generation_;
        return true;
    }

    // The result of the write takeForAsyncFlush handed out. It settles the save only if those were the bytes staged
    // now: a state load (update) or a new stage since then left newer bytes that still have to reach the file.
    void noteAsyncResult(bool ok)
    {
        if (!inFlight_) return;
        inFlight_ = false;
        if (ok) {
            if (!dirty_ && generation_ == inFlightGeneration_) pending_ = false;
            failed_ = false;
            retryFrames_ = 0;
        } else {
            failed_ = true;
            retryFrames_ = RETRY_FRAMES;
        }
    }

    // Writes the staged bytes now. The caller makes sure no async write is still running (AsyncBatteryFlusher::waitIdle
    // and its result taken), else that older write could land after this one.
    bool flush()
    {
        if (!pending_ || inFlight_) return false;
        if (!replaceBatteryFile(path, bytes_.data(), bytes_.size())) {
            failed_ = true;
            retryFrames_ = RETRY_FRAMES;
            return false;
        }
        pending_ = false;
        failed_ = false;
        retryFrames_ = 0;
        return true;
    }

private:
    static constexpr int QUIET_FRAMES = 30;
    static constexpr int RETRY_FRAMES = 120;
    std::vector<uint8_t> bytes_;
    bool dirty_ = false;
    bool pending_ = false;
    bool failed_ = false;
    bool inFlight_ = false;
    uint64_t generation_ = 0;   // bumped whenever bytes_ changes
    uint64_t inFlightGeneration_ = 0;
    int quietFrames_ = QUIET_FRAMES;
    int retryFrames_ = 0;
};

class AsyncBatteryFlusher {
public:
    AsyncBatteryFlusher() = default;
    ~AsyncBatteryFlusher() { shutdown(); }

    AsyncBatteryFlusher(const AsyncBatteryFlusher&) = delete;
    AsyncBatteryFlusher& operator=(const AsyncBatteryFlusher&) = delete;

    void enqueue(std::string path, std::vector<uint8_t> bytes)
    {
        std::lock_guard<std::mutex> lock(mu_);
        if (!started_) {
            started_ = true;
            stop_ = false;
            worker_ = std::thread(&AsyncBatteryFlusher::run, this);
        }
        jobPath_ = std::move(path);
        jobBytes_ = std::move(bytes);
        hasJob_ = true;
        cv_.notify_one();
    }

    bool pollResult(bool& okOut)
    {
        std::lock_guard<std::mutex> lock(mu_);
        if (!hasResult_) return false;
        okOut = lastOk_;
        hasResult_ = false;
        return true;
    }

    void waitIdle()
    {
        std::unique_lock<std::mutex> lock(mu_);
        if (!started_) return;
        doneCv_.wait(lock, [this] { return !busy_ && !hasJob_; });
    }

    void shutdown()
    {
        {
            std::lock_guard<std::mutex> lock(mu_);
            if (!started_) return;
            stop_ = true;
            cv_.notify_one();
        }
        if (worker_.joinable()) worker_.join();
        std::lock_guard<std::mutex> lock(mu_);
        started_ = false;
        busy_ = false;
        hasJob_ = false;
    }

private:
    void run()
    {
        while (true) {
            std::string path;
            std::vector<uint8_t> bytes;
            {
                std::unique_lock<std::mutex> lock(mu_);
                cv_.wait(lock, [this] { return stop_ || hasJob_; });
                if (stop_ && !hasJob_) break;
                path = std::move(jobPath_);
                bytes = std::move(jobBytes_);
                hasJob_ = false;
                busy_ = true;
            }
            const bool ok = replaceBatteryFile(path, bytes.data(), bytes.size());
            {
                std::lock_guard<std::mutex> lock(mu_);
                busy_ = false;
                lastOk_ = ok;
                hasResult_ = true;
                if (!hasJob_) doneCv_.notify_all();
            }
        }
    }

    std::mutex mu_;
    std::condition_variable cv_;
    std::condition_variable doneCv_;
    std::thread worker_;
    bool started_ = false;
    bool stop_ = false;
    bool busy_ = false;
    bool hasJob_ = false;
    bool hasResult_ = false;
    bool lastOk_ = false;
    std::string jobPath_;
    std::vector<uint8_t> jobBytes_;
};

} // namespace pk::nds
