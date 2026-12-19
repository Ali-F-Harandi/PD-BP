#pragma once

#include <cerrno>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <sys/stat.h>
#include <string>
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
#include <unistd.h>
#endif

namespace pk::nds {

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
    return fclose(file) == 0 && ok;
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
            if (rename(temporary.c_str(), destination.c_str()) == 0) return true;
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

    void update(const uint8_t* data, size_t length)
    {
        if (!data || length == 0) return;
        quietFrames_ = 0;
        if (path.empty() || readOnly) return;
        bytes_.assign(data, data + length);
        pending_ = true;
    }

    bool pending() const { return pending_; }
    bool failed() const { return failed_; }
    bool settling() const { return quietFrames_ < QUIET_FRAMES; }

    // Called once after each emulated frame. A failed commit gets another attempt only after backoff.
    bool frameElapsed()
    {
        if (settling()) ++quietFrames_;
        if (!pending_) return false;
        if (retryFrames_ > 0) --retryFrames_;
        return !settling() && retryFrames_ == 0;
    }

    bool flush()
    {
        if (!pending_) return false;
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
    bool pending_ = false;
    bool failed_ = false;
    int quietFrames_ = QUIET_FRAMES;
    int retryFrames_ = 0;
};

} // namespace pk::nds
