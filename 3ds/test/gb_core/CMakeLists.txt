# The Game Boy core's speed-ups (3ds/emu/pd_sm83.c, pd_gb_sound.inc) against mGBA's own: gb_core_test.c, `make -C 3ds test-gb-core`.
cmake_minimum_required(VERSION 3.13)
project(pd_gb_core_test C)
set(CMAKE_POLICY_VERSION_MINIMUM 3.5)
get_filename_component(REPO "${CMAKE_CURRENT_SOURCE_DIR}/../../.." ABSOLUTE)
foreach(off BUILD_SHARED BUILD_GL BUILD_GLES2 BUILD_GLES3 BUILD_PERF BUILD_TEST BUILD_SUITE BUILD_LIBRETRO BUILD_PYTHON
            USE_DEBUGGERS USE_GDB_STUB USE_EDITLINE USE_FFMPEG USE_DISCORD_RPC USE_LZMA USE_LUA USE_ELF USE_SQLITE3
            USE_LIBZIP USE_MINIZIP USE_PNG USE_ZLIB BUILD_LTO)
    set(${off} OFF CACHE BOOL "" FORCE)
endforeach()
foreach(on BUILD_STATIC DISABLE_FRONTENDS DISABLE_DEPS M_CORE_GBA M_CORE_GB SKIP_INSTALL_ALL)
    set(${on} ON CACHE BOOL "" FORCE)
endforeach()
set(SKIP_LIBRARY OFF CACHE BOOL "" FORCE)
add_subdirectory("${REPO}/third_party/mgba" mgba EXCLUDE_FROM_ALL)
# The test picks whose SM83Run a core gets.
set(PD_SM83_RUN pd_test_run)
include("${REPO}/3ds/emu/pd_gb_core.cmake")
target_compile_definitions(mgba PRIVATE PD_GB_CORE_TEST)
add_executable(pd_gb_core_test gb_core_test.c ${PD_GB_GLUE} "${REPO}/shared/src/commonMain/cpp/pk_gb_audio.c")
target_include_directories(pd_gb_core_test PRIVATE "${REPO}/third_party/mgba/include" "${REPO}/third_party/mgba/src"
    "${CMAKE_CURRENT_BINARY_DIR}/mgba/include"
    "${REPO}/3ds/emu" "${REPO}/shared/src/commonMain/cpp")
target_compile_definitions(pd_gb_core_test PRIVATE M_CORE_GBA M_CORE_GB BUILD_STATIC)
target_compile_options(pd_gb_core_test PRIVATE -std=gnu11 -O2 -g -Wall -Wextra)
find_package(Threads REQUIRED)
target_link_libraries(pd_gb_core_test mgba Threads::Threads m)
