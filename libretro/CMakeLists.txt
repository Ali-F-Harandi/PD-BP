cmake_minimum_required(VERSION 3.18)
project(pokedaisy_gbc_libretro C)
set(CMAKE_POLICY_VERSION_MINIMUM 3.5) # mGBA 0.10 declares an old minimum
set(CMAKE_C_STANDARD 11)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_VISIBILITY_PRESET hidden)
# Everything below, the pinned mGBA included, is built the way mGBA's own libretro target builds it.
foreach(feature BUILD_QT BUILD_SDL BUILD_GL BUILD_GLES2 BUILD_GLES3 BUILD_SHARED USE_DISCORD_RPC USE_LUA USE_FFMPEG USE_LIBZIP USE_PNG USE_SQLITE3 USE_ELF USE_LZMA USE_DEBUGGERS)
  set(${feature} OFF CACHE BOOL "" FORCE)
endforeach()
set(BUILD_STATIC OFF CACHE BOOL "" FORCE)
set(SKIP_LIBRARY ON CACHE BOOL "" FORCE)
set(BUILD_LIBRETRO ON CACHE BOOL "" FORCE)
set(MGBA ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/mgba)
if(NOT EXISTS ${MGBA}/CMakeLists.txt)
  message(FATAL_ERROR "Initialize the pinned core: git submodule update --init third_party/mgba")
endif()
add_subdirectory(${MGBA} mgba EXCLUDE_FROM_ALL)
# mGBA's own libretro target names the sources, definitions and includes of the minimal
# core; this one compiles the same set, with the companion layer added, into one object.
get_target_property(MGBA_SRC mgba_libretro SOURCES)
get_target_property(MGBA_DEFS mgba_libretro COMPILE_DEFINITIONS)
get_directory_property(MGBA_DIR_DEFS DIRECTORY ${MGBA} COMPILE_DEFINITIONS)
list(REMOVE_ITEM MGBA_DIR_DEFS USE_PTHREADS) # threading is off; pk_rewind.c is not built
get_target_property(MGBA_INC mgba_libretro INCLUDE_DIRECTORIES)
list(FILTER MGBA_SRC EXCLUDE REGEX "platform/libretro/libretro\\.c$") # pd_libretro.c includes it, renamed
# mGBA adds its file-descriptor VFile only for Windows and Unix, which devkitPro's Switch toolchain is neither of, yet
# its vfs.c calls it: the Switch build of the core takes it as every other one does (newlib has the calls it makes).
if(NINTENDO_SWITCH AND NOT MGBA_SRC MATCHES "vfs-fd\\.c")
  list(APPEND MGBA_SRC ${MGBA}/src/util/vfs/vfs-fd.c)
endif()
set(APP ${CMAKE_CURRENT_SOURCE_DIR}/../shared/src/commonMain/cpp)
file(GLOB PD_CORE CONFIGURE_DEPENDS ../3ds/core/*.c)
# PD_CORE_OBJECT: the core for a host that links it in (the Switch's .nro: linux/static_cores.cmake), as an archive
# that pokedaisy_gbc_core below turns into one object.
option(PD_CORE_OBJECT "Build the core as one object to link into a host" OFF)
if(PD_CORE_OBJECT)
  set(PD_CORE_KIND STATIC)
else()
  set(PD_CORE_KIND SHARED)
endif()
add_library(pokedaisy_gbc_libretro ${PD_CORE_KIND} ${MGBA_SRC} pd_libretro.c pd_lr_mem.c ${PD_CORE}
  ../linux/hud.c ../linux/quick_menu.c ../linux/fly.c ../linux/flight.c ../linux/flash.c ../linux/field_items.c ../linux/game_save.c ../linux/wild.c ../linux/gb_field.c
  ../linux/polished_field.c ../3ds/host/pd_rom_options.c ../3ds/host/pd_items.c
  ../linux/side_bars.c ../linux/kit_files.c ../linux/cover_png.c ../third_party/zlib/contrib/puff/puff.c
  pd_flight_area.c pd_ffmusic.c pd_ffmusic_common.c ${APP}/pk_host.c ${APP}/pk_call.c ${APP}/pk_cheats.c ${APP}/pk_flight.c ${APP}/pk_wide.c ${APP}/pk_wide_gb.c ${APP}/pk_gb_field.c ${APP}/pk_gb_follow.c ${APP}/pk_gb_audio.c)
set_source_files_properties(${APP}/pk_wide.c ${APP}/pk_wide_gb.c PROPERTIES COMPILE_OPTIONS -Wno-unused-parameter)
# SIDE BARS' pictures (linux/side_bars.c): zlib's puff, as the host's covers, without its warnings.
set_source_files_properties(../third_party/zlib/contrib/puff/puff.c PROPERTIES COMPILE_OPTIONS -w)
# The launcher core draws a Game Boy game's margins off the field as a glow; the app keeps plain bars (pk_wide_gb.c).
set_source_files_properties(${APP}/pk_wide_gb.c PROPERTIES COMPILE_DEFINITIONS PK_WIDE_GB_GLOW=1)
# The Switch (libnx) has no POSIX signals or sigsetjmp: EXPAND's fault guard is left out there, as on the 3DS
# (3ds/ctr/CMakeLists.txt's PK_WIDE_NO_GUARD).
if(NINTENDO_SWITCH)
  set_property(SOURCE ${APP}/pk_wide.c APPEND PROPERTY COMPILE_DEFINITIONS PK_WIDE_NO_GUARD)
endif()
# Apple clang 21 at -O3 vectorizes gbReadScreen's loop wrongly where it is inlined: tiles past the map's edge, which wrap
# round, are misread, so EXPAND takes the field for a fade and the HUD hides.
if(APPLE)
  set_property(SOURCE ${APP}/pk_wide_gb.c APPEND PROPERTY COMPILE_OPTIONS -fno-vectorize)
endif()
set_target_properties(pokedaisy_gbc_libretro PROPERTIES PREFIX "" COMPILE_DEFINITIONS "${MGBA_DEFS};${MGBA_DIR_DEFS};_GNU_SOURCE")
target_include_directories(pokedaisy_gbc_libretro PRIVATE ${MGBA_INC} ${MGBA}/include ${CMAKE_CURRENT_BINARY_DIR}/mgba/include ${MGBA}/src/platform/libretro ${MGBA}/src ../3ds/core ../linux ../third_party/zlib/contrib/puff ${APP})
find_package(Threads REQUIRED) # FF MUSIC STEADY's recorder thread (pd_ffmusic.c)
target_link_libraries(pokedaisy_gbc_libretro PRIVATE m Threads::Threads)
# Only retro_* leaves the object: a second mGBA is resident beside the stock core (ADR-0006).
# An ELF version script is Linux's: a Windows .dll exports the retro_* entry points by itself, and a macOS build (for
# looking at the companion on a Mac: linux/README.md's previews) links without one.
if(NOT WIN32 AND NOT APPLE AND NOT PD_CORE_OBJECT)
  target_link_options(pokedaisy_gbc_libretro PRIVATE -Wl,--exclude-libs,ALL -Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/retro.map)
endif()
# The static twin of that version script (core_object.cmake): pokedaisy_gbc_core.o, its entry points pd_gbc_retro_*.
if(PD_CORE_OBJECT)
  include(core_object.cmake)
  pd_core_object(pokedaisy_gbc_core pd_gbc_ pokedaisy_gbc_libretro)
endif()

# FF MUSIC STEADY's recorder over a real ROM: ffmusic_test ROM DIR SONG_ID... (each song's clip into DIR).
add_executable(ffmusic_test EXCLUDE_FROM_ALL test/ffmusic_test.c pd_ffmusic.c pd_ffmusic_common.c ${APP}/pk_call.c ${APP}/pk_gb_audio.c ${MGBA_SRC})
set_target_properties(ffmusic_test PROPERTIES COMPILE_DEFINITIONS "${MGBA_DEFS};${MGBA_DIR_DEFS};_GNU_SOURCE")
target_include_directories(ffmusic_test PRIVATE ${MGBA_INC} ${MGBA}/include ${CMAKE_CURRENT_BINARY_DIR}/mgba/include ${MGBA}/src . ${APP})
target_link_libraries(ffmusic_test PRIVATE m Threads::Threads)

# gb_field_find over real carts (each matches only its own config, like the app's GbFieldTest): gb_field_test ROM NAME ...
add_executable(gb_field_test EXCLUDE_FROM_ALL test/gb_field_test.c)
set_target_properties(gb_field_test PROPERTIES COMPILE_DEFINITIONS "${MGBA_DEFS};${MGBA_DIR_DEFS};_GNU_SOURCE")
target_include_directories(gb_field_test PRIVATE ${MGBA_INC} ${MGBA}/include ${CMAKE_CURRENT_BINARY_DIR}/mgba/include ${MGBA}/src ../3ds/core ../linux ${APP})
