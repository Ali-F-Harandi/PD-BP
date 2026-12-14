# DSperate (third_party/dsperate, GPL-3.0-or-later) for the 3DS port's DS spike (docs/plans/3ds-ds-games.md) and the
# desktop bench beside it (3ds/ds/CMakeLists.txt): its core library only, through its own src/core CMakeLists, never its
# frontends. The New 3DS's ARM11 is ARMv6K with no NEON, so no recompiler and no NEON kernels yet: the interpreters,
# the reference 2D kernels, the software 3D.
#
# The submodule is never changed (the Linux port builds it as is): src/core is copied into the build directory and the
# few files that need it are rewritten there (pd_dsp_fix), each fix failing the configure if its line moved.
get_filename_component(PD_DSPERATE_DIR "${CMAKE_CURRENT_LIST_DIR}/../../third_party/dsperate" ABSOLUTE)
if(NOT EXISTS "${PD_DSPERATE_DIR}/src/core/nds.h")
    message(FATAL_ERROR "DSperate submodule missing at ${PD_DSPERATE_DIR} - run: git submodule update --init third_party/dsperate")
endif()

set(PD_DSP_COPY "${CMAKE_BINARY_DIR}/dsperate-copy")
# The fixed files are left out of the copy, so a reconfigure doesn't put the originals back over them.
set(PD_DSP_FIXED rom_source.h rom_source.cpp render3d.cpp bus.cpp page_table.h line_worker.h)
set(_pd_dsp_excludes)
foreach(f ${PD_DSP_FIXED})
    list(APPEND _pd_dsp_excludes PATTERN "${f}" EXCLUDE)
endforeach()
file(COPY "${PD_DSPERATE_DIR}/src/core" DESTINATION "${PD_DSP_COPY}" ${_pd_dsp_excludes})

# Replaces [from] with [to] in src/core/[rel] (each must be there), into the copy. A ';' is written <SC> (CMake lists).
function(pd_dsp_fix rel)
    file(READ "${PD_DSPERATE_DIR}/src/core/${rel}" text)
    set(pairs ${ARGN})
    list(LENGTH pairs n)
    math(EXPR last "${n} - 1")
    foreach(i RANGE 0 ${last} 2)
        math(EXPR j "${i} + 1")
        list(GET pairs ${i} from)
        list(GET pairs ${j} to)
        string(REPLACE "<SC>" ";" from "${from}")
        string(REPLACE "<SC>" ";" to "${to}")
        string(FIND "${text}" "${from}" at)
        if(at EQUAL -1)
            message(FATAL_ERROR "3ds/ds/dsperate.cmake: '${from}' isn't in ${rel} any more - check the fix against the new DSperate")
        endif()
        string(REPLACE "${from}" "${to}" text "${text}")
    endforeach()
    set(out "${PD_DSP_COPY}/core/${rel}")
    file(WRITE "${out}.new" "${text}")
    file(COPY_FILE "${out}.new" "${out}" ONLY_IF_DIFFERENT)
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${PD_DSPERATE_DIR}/src/core/${rel}")
endfunction()

# The cart streamed from the file in 32 KB chunks (pd_ds_rom_stream.inc): the 3DS has no mmap and a DS cart is up to
# 512 MB. On the 3DS map_file goes there; the bench takes it on every host, so the desktop checks the same code.
pd_dsp_fix(cart/rom_source.h
    "    if (p + PAGE <= size_) return data_ + p<SC>"
    "    if (p + PAGE <= size_) return data_ ? data_ + p : stream_page(p)<SC>"
    "  void* map_ = nullptr<SC> size_t map_len_ = 0<SC>\n}<SC>"
    "  void* map_ = nullptr<SC> size_t map_len_ = 0<SC>
public:
  // PokeDaisy's 3DS build: the cart read from its file as the game asks (3ds/ds/pd_ds_rom_stream.inc).
  struct Stream<SC>
  struct StreamStats { u64 misses = 0, bytes = 0, ns = 0<SC> }<SC>
  static std::unique_ptr<RomSource> stream_file(const std::string& path, std::string& err)<SC>
  static void set_stream_slots(u32 slots)<SC>
  static StreamStats stream_stats()<SC>
private:
  Stream* stream_ = nullptr<SC>
  const u8* stream_page(u32 p) const<SC>
}<SC>")
pd_dsp_fix(cart/rom_source.cpp
    "#include <cerrno>"
    "#include <cerrno>\n#include <chrono>\n#include <new>"
    "static constexpr u64 MAX_ROM = 512ull << 20<SC>   // a DS card tops out at 512 MB"
    "static constexpr u64 MAX_ROM = 512ull << 20<SC>   // a DS card tops out at 512 MB\nvoid pd_stream_close(RomSource::Stream* s)<SC>"
    "  if (map_) munmap(map_, map_len_)<SC>"
    "  if (map_) munmap(map_, map_len_)<SC>\n  pd_stream_close(stream_)<SC>"
    "    std::memcpy(tail_.data(), data_ + (size_ - rem), rem)<SC>"
    "    if (data_) std::memcpy(tail_.data(), data_ + (size_ - rem), rem)<SC>"
    "  err.clear()<SC>\n  const int fd = open(path.c_str(), O_RDONLY | O_CLOEXEC)<SC>"
    "  err.clear()<SC>\n#if defined(__3DS__)\n  if (offset == 0 && size == 0) return stream_file(path, err)<SC>\n#endif\n  const int fd = open(path.c_str(), O_RDONLY | O_CLOEXEC)<SC>"
    "} // namespace ds::cart"
    "#include \"${CMAKE_CURRENT_LIST_DIR}/pd_ds_rom_stream.inc\"\n} // namespace ds::cart")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${CMAKE_CURRENT_LIST_DIR}/pd_ds_rom_stream.inc")
# Memory (the New 3DS's app has ~55 MB of heap beside the library, DSperate's core asks ~70 MB): main RAM at the DS's
# 4 MB, never the DSi's 16 (DS mode only: the spike loads no DSi BIOS), and the page-aligned buffers through
# pd_ds_maps.c, which the dev build points at the GBA's ROM buffer. On every host, so the desktop's frames are the console's.
pd_dsp_fix(mem/bus.cpp
    "main_ram(take_buf(MAIN_RAM_SIZE_DSI))" "main_ram(take_buf(MAIN_RAM_SIZE))"
    "? MAIN_RAM_SIZE_DSI : MAIN_RAM_SIZE<SC>" "? MAIN_RAM_SIZE : MAIN_RAM_SIZE<SC>")
pd_dsp_fix(mem/page_table.h
    "struct PageBufFree {"
    "extern \"C\" void* pd_ds_page_alloc(size_t align, size_t bytes)<SC> // 3ds/ds/pd_ds_maps.c
extern \"C\" void pd_ds_page_free(void* p)<SC>
struct PageBufFree {"
    "if (owned) std::free(p)<SC>" "if (owned) pd_ds_page_free(p)<SC>"
    "static_cast<u8*>(std::aligned_alloc(PAGE_SIZE, n))" "static_cast<u8*>(pd_ds_page_alloc(PAGE_SIZE, n))")
# One core (the bench's "cores 1"): the 2D engines' line worker runs its job in dispatch() instead of on a thread. On the 3DS a
# thread of another priority on the same core never gets the CPU from a spin-wait (no time slicing), so the worker's
# hand-off hung the first frame. The 3D bands already go inline on one core (Renderer3D::band_count).
pd_dsp_fix(gpu/line_worker.h
    "    thread_ = std::thread([this] { loop()<SC> })<SC>"
    "    if (host_cores() <= 1) { inline_ = true<SC> return<SC> }
    thread_ = std::thread([this] { loop()<SC> })<SC>"
    "    const u32 n = req_.load(std::memory_order_relaxed) + 1<SC>"
    "    const u32 n = req_.load(std::memory_order_relaxed) + 1<SC>
    if (inline_) { fn_(arg_)<SC> req_.store(n, std::memory_order_relaxed)<SC> ack_.store(n, std::memory_order_relaxed)<SC> return<SC> }"
    "  std::thread thread_<SC>"
    "  std::thread thread_<SC>
  bool inline_ = false<SC>   // PokeDaisy's 3DS build: one core, so no thread (dsperate.cmake)")
# Braced lists of a u32 / s32 and an unsigned / int: one type on glibc, two on devkitARM (dsperate_3ds.h).
pd_dsp_fix(gpu/render3d.cpp
    "for (u32 i : {1u, n - 1})" "for (u32 i : {u32{1}, n - 1})"
    "std::min({xstart + l_len, xend + 1, 256})" "std::min<s32>({xstart + l_len, xend + 1, 256})"
    "std::min({xend - r_len + 1, xend + 1, 256})" "std::min<s32>({xend - r_len + 1, xend + 1, 256})"
    "std::min({ls.xstart + ls.l_len, ls.xend + 1, 256})" "std::min<s32>({ls.xstart + ls.l_len, ls.xend + 1, 256})"
    "std::min({ls.xend - ls.r_len + 1, ls.xend + 1, 256})" "std::min<s32>({ls.xend - ls.r_len + 1, ls.xend + 1, 256})")

set(DSPERATE_JIT OFF)
set(DSPERATE_NEON OFF)
set(DSPERATE_HOST_AARCH64 OFF)
set(DSPERATE_HOST_ARM32 OFF)
set(DSPERATE_VULKAN OFF CACHE BOOL "" FORCE)
set(DSPERATE_GLES OFF CACHE BOOL "" FORCE)
add_subdirectory("${PD_DSP_COPY}/core" "${CMAKE_BINARY_DIR}/dsperate" EXCLUDE_FROM_ALL)
set_target_properties(dsperate_core PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON CXX_EXTENSIONS OFF
    INTERPROCEDURAL_OPTIMIZATION OFF)
target_compile_options(dsperate_core PRIVATE -O3 -fno-stack-protector -Wno-unused-parameter)
if(3DS)
    target_compile_definitions(dsperate_core PUBLIC __3DS__=1)
    # gnu++17: newlib hides fileno / strnlen / realpath from strict C++17.
    set_target_properties(dsperate_core PROPERTIES CXX_EXTENSIONS ON)
    target_include_directories(dsperate_core BEFORE PRIVATE "${CMAKE_CURRENT_LIST_DIR}/shim")
    target_compile_options(dsperate_core PRIVATE "SHELL:-include \"${CMAKE_CURRENT_LIST_DIR}/dsperate_3ds.h\"")
endif()
