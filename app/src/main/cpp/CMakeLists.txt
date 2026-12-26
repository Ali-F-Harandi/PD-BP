cmake_minimum_required(VERSION 3.22.1)
project(pokedaisy C CXX)

# Release / benchmark builds override Gradle's -O2 with -O3 for tighter emulation & wrapper codegen.
add_compile_options("$<$<CONFIG:Release,RelWithDebInfo>:-O3>")

# ---------------------------------------------------------------------------
# mGBA and the plain C API over it (pk_api.h, the portable pk_*.c): pk_api.cmake,
# shared with the other hosts (the iPad app, the host test).
# ---------------------------------------------------------------------------
set(PK_CORE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../shared/src/commonMain/cpp")
include("${PK_CORE_DIR}/pk_api.cmake")

include("${PK_CORE_DIR}/pk_ra.cmake")

# ---------------------------------------------------------------------------
# Vendored melonDS (git submodule, pinned to 1.1) and the portable DS C++
# (shared/src/commonMain/cpp/nds/): pk_nds.cmake. Android turns on the ARM64 JIT,
# the OpenGL ES 3.2 renderer (DS RESOLUTION, nds/pk_nds_gl.cpp) and multi-core
# dispatch (DSperate / BananaDS alongside melonDS).
# ---------------------------------------------------------------------------
set(PK_NDS_ENABLE_JIT ON)
set(PK_NDS_GL ON)
set(PK_NDS_MULTI_CORE ON)
include("${PK_CORE_DIR}/pk_nds.cmake")

# DSperate (git submodule): the second DS core, for weak devices (nds/pk_nds_dsp.cpp). Its core library only.
include("${CMAKE_CURRENT_SOURCE_DIR}/nds/dsperate.cmake")

# ---------------------------------------------------------------------------
# BananaDS (third_party/bananads + third_party/melonds-bananads): the third DS core, its own shared library
# (bananads/CMakeLists.txt says why), built as a project of its own with this build's toolchain. AArch64 only (its
# melonDS JIT as BananaDS ships it): other ABIs build no libpkbananads.so, and nds/pk_nds_bnd_load.cpp's dlopen() finds
# none, so the core never starts there (DS CORE doesn't offer it: DsCore.bananaRuns).
# ---------------------------------------------------------------------------
if(CMAKE_SYSTEM_PROCESSOR MATCHES "aarch64|arm64")
    include(ExternalProject)
    set(PKB_DIR "${CMAKE_CURRENT_BINARY_DIR}/pkbananads")
    set(PKB_LIB "${PKB_DIR}/libpkbananads.so")
    ExternalProject_Add(pkbananads_build
        SOURCE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/bananads"
        BINARY_DIR "${PKB_DIR}"
        CMAKE_ARGS
            -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE}
            -DANDROID_ABI=${ANDROID_ABI}
            -DANDROID_PLATFORM=${ANDROID_PLATFORM}
            -DANDROID_STL=${ANDROID_STL}
            -DCMAKE_BUILD_TYPE=Release
            -DCMAKE_MAKE_PROGRAM=${CMAKE_MAKE_PROGRAM}
            "-DCMAKE_C_FLAGS=-O3"
            "-DCMAKE_CXX_FLAGS=-O3"
        BUILD_ALWAYS ON
        INSTALL_COMMAND ""
        BUILD_BYPRODUCTS "${PKB_LIB}")
    add_library(pkbananads SHARED IMPORTED)
    set_target_properties(pkbananads PROPERTIES IMPORTED_LOCATION "${PKB_LIB}")
    add_dependencies(pkbananads pkbananads_build)
    # libpokedaisy loads it at run time (nds/pk_nds_bnd_load.cpp: it needs Android 10's ELF TLS), so nothing links it;
    # this empty library does, so that the build packages it into the APK beside the others.
    add_library(pkbananads_pkg SHARED nds/pk_nds_bnd_pkg.c)
    target_link_libraries(pkbananads_pkg pkbananads)
endif()

# ---------------------------------------------------------------------------
# Our JNI bridge (plus the Android-only DS files: DSperate, BananaDS loader, GLES).
# ---------------------------------------------------------------------------
add_library(pokedaisy SHARED pokedaisy_jni.c pokedaisy_ra.c pk_coop_lock_jni.c pk_link_jni.c pk_pc.c pk_zstd_jni.c pk_gpu_clocks.c
    nds/pk_nds_dsp.cpp nds/pk_nds_dsp_wide.cpp nds/pk_nds_dsp_smooth.cpp
    nds/pk_nds_bnd_load.cpp)
# 7z patch sets (pk_7z.c): the LZMA SDK's decoder from mGBA's tree (public domain; mGBA's own copy stays off,
# pk_api.cmake's USE_LZMA). Native, because their 384 MB dictionary doesn't fit in an app's Java heap.
set(PK_LZMA_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/mgba/src/third-party/lzma")
add_library(pk_lzma STATIC
    ${PK_LZMA_DIR}/7zArcIn.c ${PK_LZMA_DIR}/7zBuf.c ${PK_LZMA_DIR}/7zCrc.c ${PK_LZMA_DIR}/7zCrcOpt.c
    ${PK_LZMA_DIR}/7zDec.c ${PK_LZMA_DIR}/7zFile.c ${PK_LZMA_DIR}/7zStream.c ${PK_LZMA_DIR}/CpuArch.c
    ${PK_LZMA_DIR}/Delta.c ${PK_LZMA_DIR}/LzmaDec.c ${PK_LZMA_DIR}/Lzma2Dec.c ${PK_LZMA_DIR}/Bra.c
    ${PK_LZMA_DIR}/Bra86.c ${PK_LZMA_DIR}/BraIA64.c ${PK_LZMA_DIR}/Bcj2.c)
target_include_directories(pk_lzma PUBLIC ${PK_LZMA_DIR})
target_compile_definitions(pk_lzma PUBLIC _7ZIP_ST)
target_compile_options(pk_lzma PRIVATE -w)
target_sources(pokedaisy PRIVATE pk_7z.c)
set_target_properties(pokedaisy PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON)
# PC fan games (pk_pc.c): a libretro host for the mkxp-z core, which is loaded from the app's files, never linked.
# libretro.h from mGBA's tree (the API header, the same in every core).
set_source_files_properties(pk_pc.c PROPERTIES INCLUDE_DIRECTORIES "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/mgba/src/platform/libretro")
# melonDS's headers test these (its own sources get them from its directory's add_definitions).
if(CMAKE_SYSTEM_PROCESSOR MATCHES "aarch64|arm64")
    target_compile_definitions(pokedaisy PRIVATE ARCHITECTURE_ARM64=1)
endif()

# pk_api brings mGBA with its headers and the definitions they need (pk_api.cmake);
# pk_nds brings melonDS and the portable DS C++ (pk_nds.cmake).
# ---------------------------------------------------------------------------
# zstd's decoder alone (git submodule third_party/zstd, pinned to v1.5.7): the first bytes of a compressed 3DS game
# (.zcci, Azahar's Z3DS container) for its cart header, before the 3DS core is downloaded (pk_zstd_jni.c, Z3dsFile).
# Hidden symbols and its own xxhash names: the 3DS core carries Azahar's zstd, melonDS its own xxhash.
# ---------------------------------------------------------------------------
set(PK_ZSTD_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/zstd/lib")
add_library(pk_zstd_dec STATIC
    ${PK_ZSTD_DIR}/common/debug.c ${PK_ZSTD_DIR}/common/entropy_common.c ${PK_ZSTD_DIR}/common/error_private.c
    ${PK_ZSTD_DIR}/common/fse_decompress.c ${PK_ZSTD_DIR}/common/xxhash.c ${PK_ZSTD_DIR}/common/zstd_common.c
    ${PK_ZSTD_DIR}/decompress/huf_decompress.c ${PK_ZSTD_DIR}/decompress/zstd_ddict.c
    ${PK_ZSTD_DIR}/decompress/zstd_decompress.c ${PK_ZSTD_DIR}/decompress/zstd_decompress_block.c)
target_include_directories(pk_zstd_dec PUBLIC ${PK_ZSTD_DIR})
target_compile_definitions(pk_zstd_dec PRIVATE ZSTD_DISABLE_ASM=1 XXH_NAMESPACE=PK_ZSTD_ ZSTD_LEGACY_SUPPORT=0
    ZSTDLIB_VISIBLE= ZSTDERRORLIB_VISIBLE=)
set_target_properties(pk_zstd_dec PROPERTIES C_VISIBILITY_PRESET hidden POSITION_INDEPENDENT_CODE ON)

target_link_libraries(pokedaisy
    pk_zstd_dec
    pk_api
    pk_lzma
    pk_nds
    pk_ra_client
    core
    dsperate_core
    z
    android
    log)

# Release / benchmark builds: hide internal symbols & run ThinLTO across mGBA + DS cores (DSperate, melonDS, pk_nds)
# + pk_api + JNI so hot memory/timing/audio/3D kernels inline across translation units instead of hopping through PLT
# stubs (JNIEXPORT keeps Java_* visible; dsperate's pow_compat.c overrides with its per-source -fno-lto).
foreach(_t mgba pk_api pokedaisy dsperate_core core pk_nds)
    target_compile_options(${_t} PRIVATE "$<$<CONFIG:Release,RelWithDebInfo>:-flto=thin;-fvisibility=hidden>")
endforeach()
target_link_options(pokedaisy PRIVATE "$<$<CONFIG:Release,RelWithDebInfo>:-flto=thin;-Wl,--exclude-libs,ALL;-Wl,-Bsymbolic>")
