cmake_minimum_required(VERSION 3.22.1)
project(pokedaisy C CXX)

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
            "-DCMAKE_C_FLAGS=-O2"
            "-DCMAKE_CXX_FLAGS=-O2"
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
add_library(pokedaisy SHARED pokedaisy_jni.c pokedaisy_ra.c pk_coop_lock_jni.c pk_link_jni.c pk_pc.c
    nds/pk_nds_dsp.cpp nds/pk_nds_bnd_load.cpp)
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
target_link_libraries(pokedaisy
    pk_api
    pk_nds
    pk_ra_client
    core
    dsperate_core
    z
    android
    log)
