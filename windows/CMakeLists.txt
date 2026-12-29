cmake_minimum_required(VERSION 3.18)
project(pokedaisy_windows C CXX)
enable_language(RC) # pokedaisy.rc: the exe's icon
# PokeDaisy on Windows: the same SDL2 libretro frontend as linux/ (its host is shared, unlocked: input, sound, pacing,
# the battery save and its backups, states, fast-forward, rewind, the host menu), loading the cores' .dlls from beside
# the executable: pokedaisy_gbc_libretro.dll (GB / GBC, mGBA), pokedaisy_gba_libretro.dll (GBA, armGBA),
# pokedaisy_ds_libretro.dll (DS, the app's melonDS engine) and dolphin_libretro.dll (GameCube, libretro's Dolphin core,
# with its dolphin-emu/Sys folder; windows/fetch-dolphin.sh brings both). Build the cores first into the same folder.
#
# With MinGW-w64 from MSYS2 (C:/msys64/mingw64/bin on PATH), from the repo root:
#   cmake -G "MinGW Makefiles" -S libretro         -B build/win-gbc
#   cmake --build build/win-gbc --target pokedaisy_gbc_libretro -j 8
#   cmake -G "MinGW Makefiles" -S libretro/armgba  -B build/win-gba -DARMGBA_JIT=OFF
#   cmake --build build/win-gba --target pokedaisy_gba_libretro -j 8
#   cmake -G "MinGW Makefiles" -S windows/ds-core  -B build/win-ds
#   cmake --build build/win-ds -j 8
#   cmake -G "MinGW Makefiles" -S windows          -B build/win-host
#   cmake --build build/win-host -j 8
# ARMGBA_JIT=OFF is required: armGBA's x64 recompiler emits code for the SysV calling convention, so on Win64 it
# crashes as soon as a game runs and the core uses its exact-CPU interpreter instead.
set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
if(NOT CMAKE_BUILD_TYPE)
  set(CMAKE_BUILD_TYPE Release)
endif()

find_path(SDL2_INCLUDE_DIR SDL.h PATH_SUFFIXES SDL2 REQUIRED)
find_library(SDL2_LIBRARY NAMES SDL2 REQUIRED)

# RetroAchievements: rcheevos' rc_client (the same vendored v12.5 the app uses).
get_filename_component(RCHEEVOS_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/rcheevos ABSOLUTE)
if(NOT EXISTS ${RCHEEVOS_DIR}/include/rc_client.h)
  message(FATAL_ERROR "rcheevos submodule missing at ${RCHEEVOS_DIR} - run: git submodule update --init third_party/rcheevos")
endif()
file(GLOB RCHEEVOS_SOURCES
  ${RCHEEVOS_DIR}/src/*.c
  ${RCHEEVOS_DIR}/src/rapi/*.c
  ${RCHEEVOS_DIR}/src/rcheevos/*.c
  ${RCHEEVOS_DIR}/src/rhash/hash.c
  ${RCHEEVOS_DIR}/src/rhash/hash_rom.c
  ${RCHEEVOS_DIR}/src/rhash/md5.c)
list(FILTER RCHEEVOS_SOURCES EXCLUDE REGEX "rc_client_external\.c$|rc_client_raintegration\.c$")
add_library(pd_rcheevos STATIC ${RCHEEVOS_SOURCES})
target_include_directories(pd_rcheevos PUBLIC
  ${RCHEEVOS_DIR}/include
  ${RCHEEVOS_DIR}/src # rc_libretro.h, which main.c asks for with RetroAchievements on
  ../third_party/mgba/src/platform/libretro) # libretro.h for rc_libretro.c
target_compile_definitions(pd_rcheevos PUBLIC
  RC_CLIENT_SUPPORTS_HASH RC_HASH_NO_DISC RC_HASH_NO_ENCRYPTED RC_HASH_NO_ZIP)

file(GLOB PD_CORE CONFIGURE_DEPENDS ../3ds/core/*.c)
# The host's new game library: the app's own list with covers (linux/library.c), and zlib's puff for its PNGs.
# PD_HW_RENDER: the GameCube / Wii core (dolphin_libretro.dll) draws with OpenGL, so the host gives it a context of its
# own and reads its framebuffer back (linux/main.c). No OpenGL import library is needed: every GL call is loaded by
# SDL_GL_GetProcAddress.
add_library(pd_puff STATIC ../third_party/zlib/contrib/puff/puff.c)
target_include_directories(pd_puff PUBLIC ../third_party/zlib/contrib/puff)
# Zipped ROMs: zlib's inflate (linux/rom_zip.c).
add_library(pd_inflate STATIC ../third_party/zlib/adler32.c ../third_party/zlib/crc32.c ../third_party/zlib/inffast.c
  ../third_party/zlib/inflate.c ../third_party/zlib/inftrees.c ../third_party/zlib/zutil.c)
# zconf.h: a clean zlib checkout has it; once zlib's own CMake has run in the tree (another core's build) it's renamed
# zconf.h.included. Either is copied into the build tree, so this build never depends on which state the submodule is in.
set(PD_ZLIB_GEN ${CMAKE_CURRENT_BINARY_DIR}/zlib)
file(MAKE_DIRECTORY ${PD_ZLIB_GEN})
set(PD_ZCONF ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/zlib/zconf.h)
if(NOT EXISTS ${PD_ZCONF})
  set(PD_ZCONF ${PD_ZCONF}.included)
endif()
configure_file(${PD_ZCONF} ${PD_ZLIB_GEN}/zconf.h COPYONLY)
target_include_directories(pd_inflate PUBLIC ${PD_ZLIB_GEN} ../third_party/zlib)
# SETTINGS > VERSION and the exe's version resource (pokedaisy.rc's VERSIONINFO): the app's version, from
# linux/pd_version.h. An unsigned exe with no name or version reads as suspicious to Defender's machine-learning
# check (1.7.0 beta 1 was flagged Trojan:Win32/Sprisky.U!cl).
file(STRINGS ${CMAKE_CURRENT_SOURCE_DIR}/../linux/pd_version.h PD_DESKTOP_VERSION_LINE REGEX "#define PD_DESKTOP_VERSION ")
string(REGEX MATCH "\"([^\"]+)\"" PD_DESKTOP_VERSION_MATCH "${PD_DESKTOP_VERSION_LINE}")
set(PD_VERSION_TEXT "${CMAKE_MATCH_1}")
# Bug reports' version: the app's versionName.
file(STRINGS ${CMAKE_CURRENT_SOURCE_DIR}/../app/build.gradle.kts POCKET_VERSION_LINE REGEX "versionName = ")
string(REGEX MATCH "\"[^\"]+\"" POCKET_VERSION "${POCKET_VERSION_LINE}")
# Bug reports' build number: the app's versionCode.
file(STRINGS ${CMAKE_CURRENT_SOURCE_DIR}/../app/build.gradle.kts POCKET_BUILD_LINE REGEX "versionCode = [0-9]+")
string(REGEX MATCH "[0-9]+" POCKET_BUILD "${POCKET_BUILD_LINE}")
string(REGEX MATCH "^([0-9]+)\\.([0-9]+)\\.([0-9]+)(\\.([0-9]+))?" PD_VERSION_NUMBERS "${PD_VERSION_TEXT}")
foreach(i 1 2 3)
  set(PD_V${i} "${CMAKE_MATCH_${i}}")
  if(PD_V${i} STREQUAL "")
    set(PD_V${i} 0)
  endif()
endforeach()
set(PD_V4 "${CMAKE_MATCH_5}")
if(PD_V4 STREQUAL "")
  set(PD_V4 0)
endif()
configure_file(pokedaisy_version.h.in ${CMAKE_CURRENT_BINARY_DIR}/pokedaisy_version.h @ONLY)
# The resource script embeds the manifest (per-monitor DPI awareness): rebuild it when the manifest changes.
set_source_files_properties(pokedaisy.rc PROPERTIES OBJECT_DEPENDS
  "${CMAKE_CURRENT_SOURCE_DIR}/pokedaisy.manifest;${CMAKE_CURRENT_BINARY_DIR}/pokedaisy_version.h")
add_executable(PokeDaisy ../linux/main.c ../linux/library.c ../linux/system_theme.c ../linux/support_ask.c ../linux/update.c ../linux/update_files.c ../linux/licenses.c ../linux/save_writer.c ../linux/save_journal.c ../linux/vault_files.c ../linux/secret_file.c ../linux/test_runs.c ../linux/status_bar.c ../linux/names_font_gen.c ../linux/web.c ../linux/bug_report.c ../linux/cover_png.c ../linux/steam.c ../linux/side_bars.c ../linux/rom_zip.c ../linux/texture_pack.c ../linux/shared_save.c ../linux/settings_file.c ../linux/ra.c ../linux/discord.c ../linux/open_file.c ../linux/pick.c ../linux/osk.c ../linux/browse.c ../linux/kit_files.c ../linux/screenscraper.c ../linux/pc_json.c ../3ds/desktop/pd_png.c ${PD_CORE} pokedaisy.rc)
include(../linux/modern/modern.cmake) # VIEW MODERN and the smooth fonts
pd_add_modern(PokeDaisy)
include(../linux/screenscraper.cmake)
pd_screenscraper(PokeDaisy)
# The save tools on the 3DS games' saves: what they need from a cart is read in C++ (n3ds/cart.cpp, the 3DS companion's too),
# its library linked in, so the program asks for nothing it didn't before.
target_sources(PokeDaisy PRIVATE ../linux/n3ds/cart.cpp ../linux/n3ds/save_cart.cpp)
target_compile_definitions(PokeDaisy PRIVATE PD_N3DS_SAVES)
set_target_properties(PokeDaisy PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON)
if(NOT APPLE)
  target_link_options(PokeDaisy PRIVATE -static-libstdc++ -static-libgcc)
endif()
# DISCORD STATUS (linux/discord.h), as linux/CMakeLists.txt.
set(POCKET_DISCORD_APP_ID "" CACHE STRING "PokeDaisy's Discord application id (discord.h's default when empty)")
target_compile_definitions(PokeDaisy PRIVATE POCKET_DISCORD)
if(POCKET_DISCORD_APP_ID)
  target_compile_definitions(PokeDaisy PRIVATE "PD_DISCORD_APP_ID=\"${POCKET_DISCORD_APP_ID}\"")
endif()
target_include_directories(PokeDaisy PRIVATE
  ${CMAKE_CURRENT_BINARY_DIR} # pokedaisy_version.h, for pokedaisy.rc
  ../3ds/core
  ../third_party/mgba/src/platform/libretro # libretro.h
  ${SDL2_INCLUDE_DIR})
# The host keeps its own main(): SDL's WinMain shim isn't needed, and none of SDL_main applies to it.
target_compile_definitions(PokeDaisy PRIVATE _CRT_SECURE_NO_WARNINGS NOMINMAX SDL_MAIN_HANDLED PD_RETROACHIEVEMENTS=1 PD_HW_RENDER=1)
if(POCKET_VERSION)
  target_compile_definitions(PokeDaisy PRIVATE POCKET_VERSION=${POCKET_VERSION})
endif()
if(POCKET_BUILD)
  target_compile_definitions(PokeDaisy PRIVATE POCKET_BUILD=${POCKET_BUILD})
endif()
target_compile_options(PokeDaisy PRIVATE -Wall -Wextra)
# A Vulkan context for the 3DS core (linux/hw_vk.c, as on Linux and the Mac): vulkan-1.dll is loaded when a 3DS game
# starts, so only Vulkan's headers are needed here (Azahar's copy, else the toolchain's). Azahar's is looked for by hand:
# MinGW's toolchain keeps find_path inside its own sysroot, so its HINTS never found it (1.7.2 shipped without Vulkan).
set(AZAHAR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../third_party/azahar" CACHE PATH "Azahar's source tree")
if(NOT PD_VULKAN_INCLUDE AND EXISTS "${AZAHAR_DIR}/externals/vulkan-headers/include/vulkan/vulkan.h")
  set(PD_VULKAN_INCLUDE "${AZAHAR_DIR}/externals/vulkan-headers/include" CACHE PATH "Vulkan's headers" FORCE)
endif()
find_path(PD_VULKAN_INCLUDE vulkan/vulkan.h)
option(POCKET_VULKAN "A Vulkan context for the 3DS core (linux/hw_vk.c)" ON)
if(POCKET_VULKAN AND PD_VULKAN_INCLUDE)
  target_sources(PokeDaisy PRIVATE ../linux/hw_vk.c)
  target_include_directories(PokeDaisy PRIVATE ${PD_VULKAN_INCLUDE})
  target_compile_definitions(PokeDaisy PRIVATE POCKET_VULKAN=1)
  message(STATUS "Vulkan for the 3DS core: ${PD_VULKAN_INCLUDE}")
elseif(POCKET_VULKAN)
  message(WARNING "No Vulkan headers: 3DS games would be drawn on the processor (windows/package.sh refuses that)")
endif()
if(MINGW)
  # The host's library uses the same POSIX odds and ends as the cores (mkdir's mode, localtime_r, ...).
  target_include_directories(PokeDaisy PRIVATE ../windows/include)
  # C alone: the header isn't C++, and n3ds/cart.cpp needs none of it.
  target_compile_options(PokeDaisy PRIVATE "$<$<COMPILE_LANGUAGE:C>:SHELL:-include ${CMAKE_CURRENT_SOURCE_DIR}/../windows/include/pd_win_compat.h>")
endif()
# WinHTTP is the Windows RetroAchievements transport (linux/ra.c, WIN32): MSVC's pragma comment links it, mingw needs it
# named.
target_link_libraries(PokeDaisy PRIVATE pd_puff pd_inflate pd_rcheevos ${SDL2_LIBRARY} ws2_32 winhttp crypt32)
# CLOUD SYNC (linux/cloud*.c): off by default, like the app's FeatureFlags.cloudSync; the project's keys are build secrets
# (-DPOCKET_CLOUD_API_KEY=... -DPOCKET_CLOUD_PROJECT=... -DPOCKET_CLOUD_BUCKET=...), never committed. WinHTTP carries the
# requests, DPAPI keeps the sign-in (crypt32), as it does ScreenScraper's (secret_file.c).
option(POCKET_CLOUD "CLOUD SYNC: saves synced with the app's cloud" OFF)
set(POCKET_CLOUD_API_KEY "" CACHE STRING "The project's Firebase Web API key (a build secret)")
set(POCKET_CLOUD_PROJECT "" CACHE STRING "The Firebase project id")
set(POCKET_CLOUD_BUCKET "" CACHE STRING "The Firebase Storage bucket")
if(POCKET_CLOUD)
  target_sources(PokeDaisy PRIVATE ../linux/cloud.c ../linux/cloud_http.c ../linux/cloud_plan.c ../linux/cloud_host.c)
  target_compile_definitions(PokeDaisy PRIVATE POCKET_CLOUD)
  foreach(k POCKET_CLOUD_API_KEY POCKET_CLOUD_PROJECT POCKET_CLOUD_BUCKET)
    if(${k})
      target_compile_definitions(PokeDaisy PRIVATE "${k}=\"${${k}}\"")
    endif()
  endforeach()
  target_link_libraries(PokeDaisy PRIVATE winhttp crypt32)
endif()
set_target_properties(PokeDaisy PROPERTIES WIN32_EXECUTABLE OFF)

# SDL2.dll has to sit beside the game's exe.
get_filename_component(SDL2_LIB_DIR ${SDL2_LIBRARY} DIRECTORY)
find_file(SDL2_DLL NAMES SDL2.dll PATHS ${SDL2_LIB_DIR}/../bin ${SDL2_LIB_DIR} NO_DEFAULT_PATH)
if(SDL2_DLL)
  add_custom_command(TARGET PokeDaisy POST_BUILD COMMAND ${CMAKE_COMMAND} -E copy_if_different ${SDL2_DLL}
                     $<TARGET_FILE_DIR:PokeDaisy>/SDL2.dll)
endif()
