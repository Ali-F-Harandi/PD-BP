cmake_minimum_required(VERSION 3.18)
project(pokedaisy_linux C CXX)
set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
# Build only the pinned emulator library, never another platform frontend.
foreach(feature BUILD_QT BUILD_SDL BUILD_GL BUILD_GLES2 BUILD_GLES3 BUILD_SHARED USE_DISCORD_RPC USE_LUA USE_FFMPEG USE_LIBZIP USE_PNG USE_SQLITE3 USE_ELF USE_LZMA USE_DEBUGGERS)
  set(${feature} OFF CACHE BOOL "" FORCE)
endforeach()
set(BUILD_STATIC ON CACHE BOOL "" FORCE)
if(NOT EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/../third_party/mgba/CMakeLists.txt")
  message(FATAL_ERROR "Initialize the pinned core: git submodule update --init third_party/mgba")
endif()
add_subdirectory(../third_party/mgba mgba)
find_path(SDL2_INCLUDE_DIR SDL.h PATH_SUFFIXES SDL2 REQUIRED)
find_library(SDL2_LIBRARY NAMES SDL2 REQUIRED)
find_package(Threads REQUIRED)
file(GLOB PD_CORE CONFIGURE_DEPENDS ../3ds/core/*.c)
add_library(pd_linux_common STATIC host_io.c wild.c fly.c flash.c flight.c ../shared/src/commonMain/cpp/pk_flight.c tm_teach.c field_items.c hud.c quick_menu.c ${PD_CORE} ../3ds/desktop/pd_png.c ../shared/src/commonMain/cpp/pk_savevf.c
  ../shared/src/commonMain/cpp/pk_call.c ../shared/src/commonMain/cpp/pk_host.c ../shared/src/commonMain/cpp/pk_wide.c ../shared/src/commonMain/cpp/pk_wide_gb.c
  ../shared/src/commonMain/cpp/pk_rewind.c)
target_include_directories(pd_linux_common PUBLIC ../3ds/core ../third_party/mgba/include ${CMAKE_CURRENT_BINARY_DIR}/mgba/include ${SDL2_INCLUDE_DIR})
target_compile_definitions(pd_linux_common PUBLIC _GNU_SOURCE _POSIX_C_SOURCE=200809L
  USE_PTHREADS) # plorpOS: libmgba is, and pk_rewind.c needs its threaded mCoreRewindContext
target_compile_options(pd_linux_common PRIVATE -Wall -Wextra)
# The app's EXPAND sources, built as they are.
set_source_files_properties(../shared/src/commonMain/cpp/pk_wide.c ../shared/src/commonMain/cpp/pk_wide_gb.c PROPERTIES COMPILE_OPTIONS -Wno-unused-parameter)
target_link_libraries(pd_linux_common PUBLIC mgba ${SDL2_LIBRARY} m Threads::Threads ${CMAKE_DL_LIBS})
# The executable is a libretro frontend: it loads pokedaisy_gba / pokedaisy_gbc / pokedaisy_ds from beside itself and links no
# emulator, only SDL2 and the portable canvas for its menus (3ds/core).
add_library(pd_host_ui STATIC ${PD_CORE} ../3ds/desktop/pd_png.c)
target_include_directories(pd_host_ui PUBLIC ../3ds/core)
target_compile_definitions(pd_host_ui PUBLIC _GNU_SOURCE)
# VIEW MODERN and the smooth fonts.
include(modern/modern.cmake)
pd_add_modern(pd_host_ui)
# The library's cover PNGs: zlib's puff (its small inflate), built on its own, without the host's -Werror.
add_library(pd_puff STATIC ../third_party/zlib/contrib/puff/puff.c)
target_include_directories(pd_puff PUBLIC ../third_party/zlib/contrib/puff)
# Zipped ROMs: zlib's inflate, which streams (a DS ROM is too big to unpack in memory).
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
# RetroAchievements: rcheevos' rc_client, the same vendored copy the app and the Windows host use. Linux reaches
# RetroAchievements through the firmware's curl (the cover downloads' optional dependency), so no new build dependency.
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

# SETTINGS > VERSION: the app's versionName.
file(STRINGS ${CMAKE_CURRENT_SOURCE_DIR}/../app/build.gradle.kts POCKET_VERSION_LINE REGEX "versionName = ")
string(REGEX MATCH "\"[^\"]+\"" POCKET_VERSION "${POCKET_VERSION_LINE}")
# Bug reports' build number: the app's versionCode.
file(STRINGS ${CMAKE_CURRENT_SOURCE_DIR}/../app/build.gradle.kts POCKET_BUILD_LINE REGEX "versionCode = [0-9]+")
string(REGEX MATCH "[0-9]+" POCKET_BUILD "${POCKET_BUILD_LINE}")
add_executable(pokedaisy-linux main.c battery.c library.c system_theme.c support_ask.c update.c update_files.c licenses.c test_runs.c bug_report.c cover_png.c steam.c side_bars.c save_writer.c save_journal.c vault_files.c secret_file.c rom_zip.c texture_pack.c shared_save.c status_bar.c names_font_gen.c web.c ra.c settings_file.c
  discord.c open_file.c pick.c osk.c browse.c kit_files.c screenscraper.c second_panel.c)
if(CMAKE_SYSTEM_NAME STREQUAL "Linux")
  include(CheckIncludeFile)
  check_include_file(drm/drm_mode.h HAVE_DRM_HEADERS) # the kernel's
  check_include_file(libdrm/drm_mode.h HAVE_LIBDRM_HEADERS) # Debian has them in libdrm-dev alone
  if(NOT HAVE_DRM_HEADERS AND NOT HAVE_LIBDRM_HEADERS)
    message(WARNING "No DRM headers (linux-libc-dev, libdrm-dev): built without the second panel of ArmadaOS's Game Mode")
  endif()
endif()
include(screenscraper.cmake)
pd_screenscraper(pokedaisy-linux)
# The save tools on the 3DS games' saves: what they need from a cart is read in C++ (n3ds/cart.cpp, the 3DS companion's too),
# its library linked in, so the program asks for nothing it didn't before.
target_sources(pokedaisy-linux PRIVATE n3ds/cart.cpp n3ds/save_cart.cpp)
target_compile_definitions(pokedaisy-linux PRIVATE PD_N3DS_SAVES)
set_target_properties(pokedaisy-linux PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON)
if(NOT APPLE)
  target_link_options(pokedaisy-linux PRIVATE -static-libstdc++ -static-libgcc)
endif()
# DISCORD STATUS (discord.h): another application id than discord.h's own, for a fork's build.
set(POCKET_DISCORD_APP_ID "" CACHE STRING "PokeDaisy's Discord application id (discord.h's default when empty)")
target_compile_definitions(pokedaisy-linux PRIVATE POCKET_DISCORD)
if(POCKET_DISCORD_APP_ID)
  target_compile_definitions(pokedaisy-linux PRIVATE "PD_DISCORD_APP_ID=\"${POCKET_DISCORD_APP_ID}\"")
endif()
if(POCKET_VERSION)
  target_compile_definitions(pokedaisy-linux PRIVATE POCKET_VERSION=${POCKET_VERSION})
endif()
if(POCKET_BUILD)
  target_compile_definitions(pokedaisy-linux PRIVATE POCKET_BUILD=${POCKET_BUILD})
endif()
target_include_directories(pokedaisy-linux PRIVATE
  ../third_party/mgba/src/platform/libretro # libretro.h
  ${SDL2_INCLUDE_DIR})
# PD_HW_RENDER: the GameCube / Wii core (dolphin_libretro.so) draws with OpenGL, so the host gives it a context of its
# own and reads its framebuffer back. Every GL call is loaded through SDL_GL_GetProcAddress, so no GL library is linked.
target_compile_definitions(pokedaisy-linux PRIVATE PD_RETROACHIEVEMENTS=1 PD_HW_RENDER=1)
target_compile_options(pokedaisy-linux PRIVATE -Wall -Wextra -Werror)
target_link_libraries(pokedaisy-linux PRIVATE pd_host_ui pd_puff pd_inflate pd_rcheevos ${SDL2_LIBRARY} m Threads::Threads ${CMAKE_DL_LIBS})
# POCKET_VULKAN: a Vulkan context for a core that asks for one (the 3DS core, Azahar's: hw_vk.c), its frames read back.
# The Vulkan library is loaded when a 3DS game starts (MoltenVK beside the app on a Mac), so only the headers are needed
# here: Azahar's copy, else the system's. On by default where they are found.
find_path(PD_VULKAN_INCLUDE vulkan/vulkan.h HINTS ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/azahar/externals/vulkan-headers/include)
option(POCKET_VULKAN "A Vulkan context for the 3DS core (hw_vk.c)" ON)
if(POCKET_VULKAN AND PD_VULKAN_INCLUDE)
  target_sources(pokedaisy-linux PRIVATE hw_vk.c)
  target_include_directories(pokedaisy-linux PRIVATE ${PD_VULKAN_INCLUDE})
  target_compile_definitions(pokedaisy-linux PRIVATE POCKET_VULKAN=1)
  message(STATUS "Vulkan for the 3DS core: ${PD_VULKAN_INCLUDE}")
endif()
# A small JSON reader: the PC games' companion snapshot and CLOUD SYNC's answers.
add_library(pd_json STATIC pc_json.c)
target_compile_options(pd_json PRIVATE -Wall -Wextra)
target_link_libraries(pokedaisy-linux PRIVATE pd_json) # screenscraper.c
# CLOUD SYNC (cloud.c, cloud_host.c): the app's cloud saves on this host. Off by default, like the app's
# FeatureFlags.cloudSync; a build with it on and without the project's keys has no CLOUD SYNC row (the keys are build
# secrets, never committed: pass them on the command line, as the release scripts do).
option(POCKET_CLOUD "CLOUD SYNC: saves synced with the app's cloud" OFF)
set(POCKET_CLOUD_API_KEY "" CACHE STRING "The project's Firebase Web API key (a build secret)")
set(POCKET_CLOUD_PROJECT "" CACHE STRING "The Firebase project id")
set(POCKET_CLOUD_BUCKET "" CACHE STRING "The Firebase Storage bucket")
function(pocket_cloud_keys target)
  foreach(k POCKET_CLOUD_API_KEY POCKET_CLOUD_PROJECT POCKET_CLOUD_BUCKET)
    if(${k})
      target_compile_definitions(${target} PRIVATE "${k}=\"${${k}}\"")
    endif()
  endforeach()
endfunction()
if(POCKET_CLOUD)
  target_sources(pokedaisy-linux PRIVATE cloud.c cloud_http.c cloud_plan.c cloud_host.c)
  target_compile_definitions(pokedaisy-linux PRIVATE POCKET_CLOUD)
  target_link_libraries(pokedaisy-linux PRIVATE pd_json)
  pocket_cloud_keys(pokedaisy-linux)
endif()
# POCKET_STATIC_CORES: the mGBA core linked in instead of loaded (.gb / .gbc / .gba), the Switch build's way
# (docs/plans/switch-port.md), so that path is tested on Linux: linux-host-test runs it like the loading build.
option(POCKET_STATIC_CORES "Link the mGBA core into the host instead of loading cores" OFF)
if(POCKET_STATIC_CORES)
  include(static_cores.cmake)
  target_sources(pokedaisy-linux PRIVATE static_cores.c)
  target_compile_definitions(pokedaisy-linux PRIVATE POCKET_STATIC_CORES)
  target_link_libraries(pokedaisy-linux PRIVATE ${PD_STATIC_CORE_OBJECTS} ${PD_STATIC_CORE_LIBS})
  add_dependencies(pokedaisy-linux ${PD_STATIC_CORE_TARGETS})
  if(POCKET_STATIC_DS)
    target_compile_definitions(pokedaisy-linux PRIVATE POCKET_STATIC_DS)
    if(POCKET_STATIC_DS_FALLBACK)
      target_compile_definitions(pokedaisy-linux PRIVATE POCKET_STATIC_DS_FALLBACK)
    endif()
    if(POCKET_STATIC_DS_DSPERATE)
      target_compile_definitions(pokedaisy-linux PRIVATE POCKET_STATIC_DS_DSPERATE)
    endif()
    set_target_properties(pokedaisy-linux PROPERTIES LINKER_LANGUAGE CXX)
  endif()
endif()
# PC fan games (Pokemon Essentials) on the mkxp-z libretro core, which draws with OpenGL: an offscreen EGL context
# (hw_gl.c). Off by default while it's a spike (docs/specs/pc-fan-games.md).
option(POCKET_PC_GAMES "PC fan games on the mkxp-z core (needs EGL)" OFF)
if(POCKET_PC_GAMES)
  find_library(EGL_LIBRARY NAMES EGL REQUIRED)
  find_package(ZLIB REQUIRED) # pc_png.c: the games' icons
  add_library(pd_pc_companion STATIC pc_companion.c pc_png.c)
  target_link_libraries(pd_pc_companion PUBLIC pd_host_ui pd_json ZLIB::ZLIB m)
  target_compile_options(pd_pc_companion PRIVATE -Wall -Wextra)
  target_sources(pokedaisy-linux PRIVATE hw_gl.c pc_mailbox.c pc_state.c)
  target_compile_definitions(pokedaisy-linux PRIVATE POCKET_PC_GAMES)
  # States (512 MB each) go zstd-compressed where libzstd is found, else as they are (pc_state.c).
  find_path(ZSTD_INCLUDE_DIR zstd.h)
  find_library(ZSTD_LIBRARY NAMES zstd)
  if(ZSTD_INCLUDE_DIR AND ZSTD_LIBRARY)
    target_compile_definitions(pokedaisy-linux PRIVATE POCKET_ZSTD)
    target_include_directories(pokedaisy-linux PRIVATE ${ZSTD_INCLUDE_DIR})
    target_link_libraries(pokedaisy-linux PRIVATE ${ZSTD_LIBRARY})
  else()
    message(STATUS "libzstd not found: PC game states are written uncompressed")
  endif()
  target_link_libraries(pokedaisy-linux PRIVATE ${EGL_LIBRARY} pd_pc_companion)
  # Draws the companion's pages from a saved snapshot to PNGs (pc_companion_shot.c).
  add_executable(pc-companion-shot pc_companion_shot.c ../3ds/desktop/pd_png.c)
  target_link_libraries(pc-companion-shot PRIVATE pd_pc_companion)
  # The companion's Ruby preload scripts, built into the binary and installed into the core's Scripts/Preload.
  file(GLOB PC_PRELOADS CONFIGURE_DEPENDS ${CMAKE_CURRENT_SOURCE_DIR}/pc_games/*.rb)
  add_custom_command(OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/pc_preloads.h
    COMMAND ${CMAKE_COMMAND} -DOUT=${CMAKE_CURRENT_BINARY_DIR}/pc_preloads.h -DDIR=${CMAKE_CURRENT_SOURCE_DIR}/pc_games
            -P ${CMAKE_CURRENT_SOURCE_DIR}/pc_games/embed.cmake
    VERBATIM
    DEPENDS ${PC_PRELOADS} ${CMAKE_CURRENT_SOURCE_DIR}/pc_games/embed.cmake)
  target_sources(pokedaisy-linux PRIVATE ${CMAKE_CURRENT_BINARY_DIR}/pc_preloads.h)
  target_include_directories(pokedaisy-linux PRIVATE ${CMAKE_CURRENT_BINARY_DIR})
endif()
if(APPLE)
  target_link_libraries(pokedaisy-linux PRIVATE objc) # pick.c: the open panel
endif()
if(WIN32)
  target_link_libraries(pokedaisy-linux PRIVATE comdlg32 ole32 uuid shell32 crypt32)
endif()
include(CTest)
option(POCKET_DSPERATE "Optional DSperate Linux backend" OFF)
if(POCKET_DSPERATE)
  enable_language(CXX)
  set(CMAKE_CXX_STANDARD 17)
  include(dsperate/build.cmake)
  set(ds_package_args --dsperate)
endif()
if(BUILD_TESTING)
  add_executable(linux-io-test test_host_io.c)
  add_executable(linux-wild-test test_wild.c)
  add_executable(linux-hud-names-test test_hud_names.c)
  add_executable(linux-ff-test test_ff.c)
  target_link_libraries(linux-ff-test PRIVATE m)
  add_executable(linux-stick-test test_stick.c)
  foreach(test linux-io-test linux-wild-test linux-hud-names-test linux-ff-test linux-stick-test)
    target_compile_options(${test} PRIVATE -UNDEBUG -Wall -Wextra -Werror)
    target_link_libraries(${test} PRIVATE pd_linux_common)
    add_test(NAME ${test} COMMAND ${test})
  endforeach()
  if(APPLE)
    target_compile_definitions(linux-io-test PRIVATE _DARWIN_C_SOURCE) # mkdtemp, which _POSIX_C_SOURCE alone hides there
  endif()
  # Game kits (the cores' kit_files.c): the .pdkit files a player downloads, good, damaged and wrong ones.
  add_executable(linux-kit-files-test kit_files_test.c kit_files.c)
  target_compile_options(linux-kit-files-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_link_libraries(linux-kit-files-test PRIVATE pd_host_ui pd_puff m)
  add_executable(linux-rom-zip-test test_rom_zip.c rom_zip.c shared_save.c)
  target_compile_options(linux-rom-zip-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-rom-zip-test PRIVATE _GNU_SOURCE)
  target_link_libraries(linux-rom-zip-test PRIVATE pd_inflate)
  add_executable(linux-texture-pack-test test_texture_pack.c texture_pack.c)
  target_compile_options(linux-texture-pack-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-texture-pack-test PRIVATE _GNU_SOURCE)
  target_link_libraries(linux-texture-pack-test PRIVATE pd_inflate)
  # CLOUD SYNC's rule, case for case with the app's SyncPlannerTest; and its client from a command line, for the end-to-end
  # test against the Firebase emulators (the private cloud repo's test/e2e/pc-client.test.js, PD_CLOUD_CLI=<its path>).
  add_executable(linux-cloud-test test_cloud.c cloud_plan.c)
  target_compile_options(linux-cloud-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_link_libraries(linux-cloud-test PRIVATE pd_host_ui m)
  add_test(NAME cloud-plan COMMAND linux-cloud-test)
  add_executable(pokedaisy-cloud-cli cloud_cli.c cloud.c cloud_http.c cloud_plan.c)
  target_compile_options(pokedaisy-cloud-cli PRIVATE -Wall -Wextra -Werror)
  target_link_libraries(pokedaisy-cloud-cli PRIVATE pd_host_ui pd_json m Threads::Threads)
  pocket_cloud_keys(pokedaisy-cloud-cli)
  # SETTINGS FILE (settings_file.c): export, import, the backup, refusals, in a folder of the build's.
  add_executable(linux-settings-file-test test_settings_file.c settings_file.c)
  target_compile_options(linux-settings-file-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-settings-file-test PRIVATE _GNU_SOURCE)
  file(MAKE_DIRECTORY ${CMAKE_CURRENT_BINARY_DIR}/settings-file-test)
  add_test(NAME settings-file COMMAND linux-settings-file-test ${CMAKE_CURRENT_BINARY_DIR}/settings-file-test)
  # A 3DS game's backups (n3ds_backups.h): short enough for Windows, and the ones made before moved in, in a folder of the build's.
  add_executable(linux-n3ds-backups-test test_n3ds_backups.c)
  target_compile_options(linux-n3ds-backups-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-n3ds-backups-test PRIVATE _GNU_SOURCE)
  add_test(NAME n3ds-backups COMMAND linux-n3ds-backups-test ${CMAKE_CURRENT_BINARY_DIR}/n3ds-backups-test)
  # ADD TO STEAM (steam.c): Steam's shortcuts file, its backup and the artwork, in a made-up Steam folder of the build's.
  add_executable(linux-steam-test test_steam.c steam.c cover_png.c ../3ds/desktop/pd_png.c)
  target_compile_options(linux-steam-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-steam-test PRIVATE _GNU_SOURCE)
  target_link_libraries(linux-steam-test PRIVATE pd_puff m)
  add_test(NAME steam COMMAND linux-steam-test ${CMAKE_CURRENT_BINARY_DIR}/steam-test)
  find_package(Python3 COMPONENTS Interpreter REQUIRED) # before the first test that names it
  # An update's zip unpacked and its files swapped in, the power going at every step (update_files.h).
  if(NOT WIN32)
    add_executable(linux-update-files-test test_update_files.c rom_zip.c shared_save.c)
    target_compile_options(linux-update-files-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
    target_compile_definitions(linux-update-files-test PRIVATE _GNU_SOURCE)
    target_link_libraries(linux-update-files-test PRIVATE pd_inflate)
    add_test(NAME update-files COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_update_files.py $<TARGET_FILE:linux-update-files-test>
      ${CMAKE_CROSSCOMPILING_EMULATOR})
  endif()
  # CHEATS' IMPORT FILE (usrcheat.h, header only): a database made by hand, read for one game, and cut off anywhere.
  add_executable(linux-usrcheat-test test_usrcheat.c)
  target_compile_options(linux-usrcheat-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  add_test(NAME usrcheat COMMAND linux-usrcheat-test)
  add_executable(linux-shared-save-test test_shared_save.c shared_save.c)
  target_compile_options(linux-shared-save-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-shared-save-test PRIVATE _GNU_SOURCE)
  add_test(NAME shared-save COMMAND linux-shared-save-test)
  # Saves written together, the power going at every step of the write and of what puts it right.
  add_executable(linux-save-journal-test test_save_journal.c save_journal.c)
  target_compile_options(linux-save-journal-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-save-journal-test PRIVATE _GNU_SOURCE)
  target_link_libraries(linux-save-journal-test PRIVATE pd_host_ui m)
  add_test(NAME save-journal COMMAND linux-save-journal-test ${CMAKE_CURRENT_BINARY_DIR}/save-journal-test)
  # The Vault's folder: its copies, a file that's damaged or gone, never an empty one over one that was there.
  add_executable(linux-vault-files-test test_vault_files.c vault_files.c save_journal.c)
  target_compile_options(linux-vault-files-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-vault-files-test PRIVATE _GNU_SOURCE)
  target_link_libraries(linux-vault-files-test PRIVATE pd_host_ui m)
  add_test(NAME vault-files COMMAND linux-vault-files-test ${CMAKE_CURRENT_BINARY_DIR}/vault-files-test
           ${CMAKE_CURRENT_SOURCE_DIR}/../3ds/test/vault/sample.vault)
  # The battery save on a thread of its own, over a slow card and one that refuses.
  add_executable(linux-save-writer-test test_save_writer.c save_writer.c)
  target_compile_options(linux-save-writer-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_include_directories(linux-save-writer-test PRIVATE ${SDL2_INCLUDE_DIR})
  target_compile_definitions(linux-save-writer-test PRIVATE SDL_MAIN_HANDLED)
  target_link_libraries(linux-save-writer-test PRIVATE ${SDL2_LIBRARY} Threads::Threads)
  add_test(NAME save-writer COMMAND linux-save-writer-test)
  # SEND A BUG REPORT's pure parts (its zip, redaction, meta, code): bug_report.c without SDL.
  add_executable(linux-screenscraper-test test_screenscraper.c screenscraper.c)
  target_compile_options(linux-screenscraper-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_link_libraries(linux-screenscraper-test PRIVATE pd_json)
  add_test(NAME screenscraper COMMAND linux-screenscraper-test)
  add_executable(linux-secret-file-test test_secret_file.c secret_file.c)
  target_compile_options(linux-secret-file-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  if(WIN32)
    target_link_libraries(linux-secret-file-test PRIVATE crypt32)
  endif()
  add_test(NAME secret-file COMMAND linux-secret-file-test ${CMAKE_CURRENT_BINARY_DIR}/secret-file-test)
  if(NOT WIN32)
    add_executable(linux-battery-test test_battery.c battery.c)
    target_compile_options(linux-battery-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
    add_test(NAME battery COMMAND linux-battery-test ${CMAKE_CURRENT_BINARY_DIR}/battery-test)
  endif()
  add_executable(linux-bug-report-test test_bug_report.c bug_report.c)
  target_compile_options(linux-bug-report-test PRIVATE -UNDEBUG -Wall -Wextra -Werror)
  target_compile_definitions(linux-bug-report-test PRIVATE PD_BUG_PURE)
  add_test(NAME bug-report COMMAND linux-bug-report-test ${CMAKE_CURRENT_BINARY_DIR}/bug-report-test.zip)
  if(NOT CMAKE_CROSSCOMPILING)
    # The host itself: a crash's note, then a report sent to a stand-in for the endpoint (skipped without curl).
    add_test(NAME bug-report-host COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_bug_report.py $<TARGET_FILE:pokedaisy-linux>)
    set_tests_properties(bug-report-host PROPERTIES SKIP_RETURN_CODE 77)
    # SCREENSCRAPER's sign-in and fetching, over a stand-in for its API (skipped without curl or the developer login).
    add_test(NAME screenscraper-host COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_screenscraper.py $<TARGET_FILE:pokedaisy-linux>)
    set_tests_properties(screenscraper-host PROPERTIES SKIP_RETURN_CODE 77)
  endif()
  # A cross build runs the tool through its emulator: from Python it's not started the way CTest starts a test's binary.
  add_test(NAME texture-pack COMMAND linux-texture-pack-test)
  add_test(NAME rom-zip COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_rom_zip.py $<TARGET_FILE:linux-rom-zip-test>
    ${CMAKE_CROSSCOMPILING_EMULATOR})
  if(NOT CMAKE_CROSSCOMPILING)
    add_test(NAME kit-files COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_kit_files.py $<TARGET_FILE:linux-kit-files-test>)
  endif()
  add_test(NAME package-smoke COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_package.py $<TARGET_FILE:pokedaisy-linux> ${ds_package_args})
  # No SDL call past 2.0.10 (the old ArkOS's SDL): reads the ELF, so cross builds run it too. Not for the static-core
  # build, which only tests the Switch's path and is never packaged for a handheld (it calls SDL 2.0.12's scale mode).
  if(NOT POCKET_STATIC_CORES)
    add_test(NAME sdl-2010-symbols COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_sdl_symbols.py $<TARGET_FILE:pokedaisy-linux>)
  endif()
  # The launcher starts the binary itself, which a cross build can't without its emulator's sysroot.
  if(NOT CMAKE_CROSSCOMPILING)
    add_test(NAME portmaster-launcher COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_portmaster.py $<TARGET_FILE:pokedaisy-linux>)
  endif()
  add_test(NAME diagnostic-roms COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/make_diagnostic.py)
  if(POCKET_STATIC_CORES AND NOT CMAKE_CROSSCOMPILING)
    add_test(NAME static-host COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_static_host.py
      $<TARGET_FILE:pokedaisy-linux> ${CMAKE_CURRENT_BINARY_DIR} ${PD_STATIC_CORE_OBJECTS})
    if(POCKET_STATIC_DS)
      add_test(NAME diagnostic-nds-static COMMAND ${Python3_EXECUTABLE}
        ${CMAKE_CURRENT_SOURCE_DIR}/dsperate/make_diagnostic.py ${CMAKE_CURRENT_BINARY_DIR}/diagnostic.nds)
      set_tests_properties(diagnostic-nds-static PROPERTIES FIXTURES_SETUP diagnostics)
    endif()
    set_tests_properties(static-host PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 240
      ENVIRONMENT "SDL_VIDEODRIVER=dummy;SDL_AUDIODRIVER=dummy;SDL_RENDER_DRIVER=software")
    # ADD TO STEAM and ADD TO DESKTOP: the row picked, then what the shortcut starts, from another folder.
    if(UNIX)
      add_test(NAME steam-host COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_steam.py
        $<TARGET_FILE:pokedaisy-linux> ${CMAKE_CURRENT_BINARY_DIR})
      set_tests_properties(steam-host PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 120)
      # A game file opened from a file manager, and a second start's handed to the open one.
      add_test(NAME open-file-host COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_open_file.py
        $<TARGET_FILE:pokedaisy-linux> ${CMAKE_CURRENT_BINARY_DIR})
      set_tests_properties(open-file-host PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 180)
    endif()
  endif()
  set_tests_properties(diagnostic-roms PROPERTIES FIXTURES_SETUP diagnostics)
  set(POCKET_TEST_CORES "" CACHE PATH "Folder with the GB, GBA and DS libretro cores for linux-host-test")
  if(POCKET_TEST_CORES AND NOT CMAKE_CROSSCOMPILING)
    add_test(NAME diagnostic-nds COMMAND ${Python3_EXECUTABLE}
      ${CMAKE_CURRENT_SOURCE_DIR}/dsperate/make_diagnostic.py ${CMAKE_CURRENT_BINARY_DIR}/diagnostic.nds)
    set_tests_properties(diagnostic-nds PROPERTIES FIXTURES_SETUP diagnostics)
    add_test(NAME linux-host-test COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_host.py
      $<TARGET_FILE:pokedaisy-linux> ${POCKET_TEST_CORES} ${CMAKE_CURRENT_BINARY_DIR})
    set_tests_properties(linux-host-test PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 120)
    # DISCORD STATUS against a stand-in socket: a game the library doesn't know by hash never sends its file name.
    if(UNIX)
      add_test(NAME discord-status COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_discord.py
        $<TARGET_FILE:pokedaisy-linux> ${POCKET_TEST_CORES} ${CMAKE_CURRENT_BINARY_DIR}/diagnostic.gb --unnamed)
      set_tests_properties(discord-status PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 180)
    endif()
    if(UNIX)
      add_test(NAME steam-host-cores COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_steam.py
        $<TARGET_FILE:pokedaisy-linux> ${CMAKE_CURRENT_BINARY_DIR} ${POCKET_TEST_CORES})
      set_tests_properties(steam-host-cores PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 120)
      add_test(NAME open-file-host-cores COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_open_file.py
        $<TARGET_FILE:pokedaisy-linux> ${CMAKE_CURRENT_BINARY_DIR} ${POCKET_TEST_CORES})
      set_tests_properties(open-file-host-cores PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 180)
    endif()
    add_test(NAME linux-dual-screen-test COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_dual_screen.py
      $<TARGET_FILE:pokedaisy-linux> ${POCKET_TEST_CORES} ${CMAKE_CURRENT_BINARY_DIR})
    set_tests_properties(linux-dual-screen-test PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 120)
    # The second screen on a panel gamescope lends (second_panel.c), against a stand-in gamescope and kernel.
    if(HAVE_DRM_HEADERS OR HAVE_LIBDRM_HEADERS)
      add_library(test_panel_shim MODULE test_panel_shim.c)
      target_compile_options(test_panel_shim PRIVATE -Wall -Wextra -Werror)
      target_link_libraries(test_panel_shim PRIVATE ${CMAKE_DL_LIBS})
      add_test(NAME linux-second-panel-test COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_SOURCE_DIR}/test_second_panel.py
        $<TARGET_FILE:pokedaisy-linux> ${POCKET_TEST_CORES} ${CMAKE_CURRENT_BINARY_DIR} $<TARGET_FILE:test_panel_shim>)
      set_tests_properties(linux-second-panel-test PROPERTIES FIXTURES_REQUIRED diagnostics TIMEOUT 300)
    endif()
  endif()
  if(CMAKE_CROSSCOMPILING)
    set(headless offscreen)
  else()
    set(headless dummy)
  endif()
  if(POCKET_TEST_CORES AND NOT CMAKE_CROSSCOMPILING)
    set_tests_properties(linux-host-test PROPERTIES ENVIRONMENT "SDL_VIDEODRIVER=${headless};SDL_AUDIODRIVER=dummy;SDL_RENDER_DRIVER=software")
    set_tests_properties(linux-dual-screen-test PROPERTIES ENVIRONMENT "SDL_VIDEODRIVER=${headless};SDL_AUDIODRIVER=dummy;SDL_RENDER_DRIVER=software")
  endif()
endif()
