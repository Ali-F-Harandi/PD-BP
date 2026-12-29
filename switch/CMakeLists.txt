cmake_minimum_required(VERSION 3.18)
project(pokedaisy_switch C CXX)
# PokeDaisy for a Nintendo Switch that runs homebrew: pokedaisy.nro, opened from the Homebrew Menu. Not released
# (docs/plans/switch-port.md, whose legal rules hold for everything here: a plain homebrew program, never a key,
# firmware file, decryption, .nsp or network call). It is the Linux host (linux/main.c, the same SDL2 libretro
# frontend) with its cores linked in (linux/static_cores.cmake: the .nro has no dynamic loader): mGBA for .gb, .gbc
# and .gba, the app's melonDS DS engine and DSperate for .nds. Built with devkitPro's devkitA64 + libnx and its SDL2 (the switch-sdl2 package), from
# the repo root (third_party/mgba, zlib, melonds and dsperate-lr, recursively, checked out):
#   docker run --rm -v "$PWD":/src -w /src devkitpro/devkita64:20260219 sh -c \
#     'cmake -S switch -B build/switch -DCMAKE_TOOLCHAIN_FILE=/opt/devkitpro/cmake/Switch.cmake -DCMAKE_BUILD_TYPE=Release &&
#      cmake --build build/switch -j8'
# -> build/switch/pokedaisy.nro. Its tests are the Linux build of the same (linux/CMakeLists.txt's POCKET_STATIC_CORES):
# never a Switch emulator, which would want the console's keys.
set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
if(NOT CMAKE_BUILD_TYPE)
  set(CMAKE_BUILD_TYPE Release)
endif()
if(NOT NINTENDO_SWITCH)
  message(FATAL_ERROR "Build with devkitPro's Switch toolchain: -DCMAKE_TOOLCHAIN_FILE=/opt/devkitpro/cmake/Switch.cmake")
endif()

find_package(PkgConfig REQUIRED)
pkg_check_modules(SDL2 REQUIRED IMPORTED_TARGET sdl2)

# The cores, one object each whose only globals are their renamed entry points (built with this toolchain by their own
# CMake projects): mGBA's for .gb / .gbc / .gba, and the app's melonDS DS engine for .nds twice: with melonDS's ARM64
# recompiler on libnx's code memory (switch/melonds) and without it, the fallback the host starts when a start with
# the recompiler didn't get going (docs/plans/switch-port.md). DSperate beside it for DS CORE, with its own ARM64
# recompiler on the same kind of memory (switch/dsperate).
set(POCKET_STATIC_DS ON CACHE BOOL "" FORCE)
set(POCKET_STATIC_DS_CORE MELONDS CACHE STRING "" FORCE)
set(POCKET_STATIC_DS_FALLBACK ON CACHE BOOL "" FORCE)
set(POCKET_STATIC_DS_DSPERATE ON CACHE BOOL "" FORCE)
include(../linux/static_cores.cmake)

file(GLOB PD_CORE CONFIGURE_DEPENDS ../3ds/core/*.c)
add_library(pd_puff STATIC ../third_party/zlib/contrib/puff/puff.c)
target_include_directories(pd_puff PUBLIC ../third_party/zlib/contrib/puff)
# Zipped ROMs: zlib's inflate (linux/rom_zip.c).
add_library(pd_inflate STATIC ../third_party/zlib/adler32.c ../third_party/zlib/crc32.c ../third_party/zlib/inffast.c
  ../third_party/zlib/inflate.c ../third_party/zlib/inftrees.c ../third_party/zlib/zutil.c)
set(PD_ZLIB_GEN ${CMAKE_CURRENT_BINARY_DIR}/zlib)
file(MAKE_DIRECTORY ${PD_ZLIB_GEN})
set(PD_ZCONF ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/zlib/zconf.h)
if(NOT EXISTS ${PD_ZCONF})
  set(PD_ZCONF ${PD_ZCONF}.included)
endif()
configure_file(${PD_ZCONF} ${PD_ZLIB_GEN}/zconf.h COPYONLY)
target_include_directories(pd_inflate PUBLIC ${PD_ZLIB_GEN} ../third_party/zlib)

# SETTINGS > VERSION and the Homebrew Menu's version: the app's versionName.
file(STRINGS ${CMAKE_CURRENT_SOURCE_DIR}/../app/build.gradle.kts POCKET_VERSION_LINE REGEX "versionName = ")
string(REGEX MATCH "\"[^\"]+\"" POCKET_VERSION "${POCKET_VERSION_LINE}")
string(REPLACE "\"" "" PD_VERSION_TEXT "${POCKET_VERSION}")

# No web.c: the web companion is a server, and this build opens no socket (web_off.c answers "off").
add_executable(pokedaisy ../linux/main.c ../linux/library.c ../linux/system_theme.c ../linux/support_ask.c ../linux/test_runs.c ../linux/cover_png.c ../linux/side_bars.c ../linux/rom_zip.c ../linux/texture_pack.c
  ../linux/save_writer.c ../linux/save_journal.c ../linux/vault_files.c ../linux/secret_file.c ../linux/shared_save.c ../linux/settings_file.c ../linux/pick.c ../linux/osk.c ../linux/browse.c ../linux/kit_files.c ../linux/screenscraper.c ../linux/pc_json.c ../linux/status_bar.c ../linux/names_font_gen.c ../linux/battery.c ../linux/web_off.c ../linux/static_cores.c ../linux/switch_host.c ../3ds/desktop/pd_png.c
  rename.c ${PD_CORE})
include(../linux/modern/modern.cmake)
pd_add_modern(pokedaisy)
target_include_directories(pokedaisy PRIVATE ../3ds/core ../linux ../third_party/mgba/src/platform/libretro)
target_compile_definitions(pokedaisy PRIVATE PD_SWITCH POCKET_STATIC_CORES POCKET_STATIC_DS POCKET_STATIC_DS_FALLBACK
  POCKET_STATIC_DS_DSPERATE _GNU_SOURCE)
if(POCKET_VERSION)
  target_compile_definitions(pokedaisy PRIVATE POCKET_VERSION=${POCKET_VERSION})
endif()
target_compile_options(pokedaisy PRIVATE -Wall -Wextra)
# Every rename in the .nro (the cores' too) replaces a file that's there: the SD card's own refuses to (rename.c).
target_link_options(pokedaisy PRIVATE -Wl,--wrap=rename)
target_link_libraries(pokedaisy PRIVATE ${PD_STATIC_CORE_OBJECTS} ${PD_STATIC_CORE_LIBS} pd_puff pd_inflate PkgConfig::SDL2 m)
add_dependencies(pokedaisy ${PD_STATIC_CORE_TARGETS})
set_target_properties(pokedaisy PROPERTIES LINKER_LANGUAGE CXX) # the DS core is C++

# SETTINGS > LICENSES: the .nro is one file, so the notices its parts' licences ask for go inside it (linux/licenses.cmake):
# NOTICE, then each licence's text. Ours and the submodules' from the repo; devkitPro's libraries (libnx, SDL2, Mesa's
# EGL / glapi, libdrm_nouveau, newlib: the toolchain's image carries none of their texts) from switch/licenses/, copied
# from each project's own repository. A library added to the link adds its text here and to NOTICE.
include(../linux/licenses.cmake)
set(PD_DSPERATE_SRC ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/dsperate-lr/DSperate/src/core)
pd_embed_licenses(pokedaisy
  "GNU General Public License 3.0 (PokeDaisy, melonDS, DSperate)" ${CMAKE_CURRENT_SOURCE_DIR}/../LICENSE
  "Mozilla Public License 2.0 (mGBA)" ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/mgba/LICENSE
  "GNU Lesser General Public License 2.1 (blip_buf, in mGBA)" ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/mgba/src/third-party/blip_buf/license.txt
  "BSD license (inih, in mGBA)" ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/mgba/src/third-party/inih/LICENSE.txt
  "BSD license (FreeBIOS, in DSperate)" ${PD_DSPERATE_SRC}/bios/LICENSE.freebios
  "MIT license (miniz, in DSperate)" ${PD_DSPERATE_SRC}/cart/miniz/LICENSE
  "SIL Open Font License 1.1 (Noto Sans, in DSperate)" ${PD_DSPERATE_SRC}/io/dsi_font/LICENSE-NotoSans-OFL-1.1.txt
  "GPL 3 with the font exception (WenQuanYi Micro Hei, in DSperate)" ${PD_DSPERATE_SRC}/io/dsi_font/LICENSE-WenQuanYi-MicroHei.txt
  "zlib license (zlib)" ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/zlib/LICENSE
  "ISC license (libnx)" ${CMAKE_CURRENT_SOURCE_DIR}/licenses/libnx.txt
  "zlib license (SDL2 for Switch)" ${CMAKE_CURRENT_SOURCE_DIR}/licenses/SDL2.txt
  "MIT license (Mesa: EGL, glapi)" ${CMAKE_CURRENT_SOURCE_DIR}/licenses/mesa.txt
  "MIT license (libdrm_nouveau)" ${CMAKE_CURRENT_SOURCE_DIR}/licenses/libdrm.txt
  "newlib's licences (the C library)" ${CMAKE_CURRENT_SOURCE_DIR}/licenses/newlib.txt
  "M+ FONT LICENSE (PixelMplus10: the Japanese menus)" ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/fonts/LICENSE-PixelMplus.txt
  "SIL Open Font License 1.1 (Galmuri9: the Korean menus)" ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/fonts/LICENSE-Galmuri.txt
  "SIL Open Font License 1.1 (Fusion Pixel Font: the Chinese menus)" ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/fonts/LICENSE-PixelCJK.txt
  "SIL Open Font License 1.1 (Nunito: the MODERN view)" ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/fonts/LICENSE-Nunito.txt
  "SIL Open Font License 1.1 (Atkinson Hyperlegible: the SMOOTH fonts)" ${CMAKE_CURRENT_SOURCE_DIR}/../app/src/main/assets/fonts/LICENSE-AtkinsonHyperlegible.txt
  "SIL Open Font License 1.1 (Noto Sans CJK: the MODERN view's Japanese, Korean and Chinese)" ${CMAKE_CURRENT_SOURCE_DIR}/../linux/modern/fonts/LICENSE-NotoSansCJK.txt
  "MIT License or public domain (stb_truetype)" ${CMAKE_CURRENT_SOURCE_DIR}/../linux/modern/stb_truetype-LICENSE.txt)

# The Homebrew Menu's entry: our name, our icon (switch/make_icon.py), the version. Nothing of Nintendo's.
nx_generate_nacp(pokedaisy.nacp NAME "PokeDaisy" AUTHOR "PokeDaisy" VERSION "${PD_VERSION_TEXT}")
nx_create_nro(pokedaisy NACP pokedaisy.nacp ICON ${CMAKE_CURRENT_SOURCE_DIR}/icon.jpg)
