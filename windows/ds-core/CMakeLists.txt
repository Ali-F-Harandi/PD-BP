cmake_minimum_required(VERSION 3.16)
project(pokedaisy_ds_libretro LANGUAGES C CXX)

# The Windows DS core: the app's own melonDS engine (pk_nds.cpp) behind libretro (pd_ds_core.cpp). Built with the same
# melonDS and the same patch as the Android app and native-capture/nds_dump.
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
if(NOT CMAKE_BUILD_TYPE)
    set(CMAKE_BUILD_TYPE Release)
endif()

get_filename_component(ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../.." ABSOLUTE)
# PD_CORE_OBJECT: the core for a host that links it in (the Switch's .nro: linux/static_cores.cmake), as archives that
# pokedaisy_ds_core below turns into one object (libretro/core_object.cmake). Its C++ is built without GNU unique
# symbols, which objcopy can't make local.
option(PD_CORE_OBJECT "Build the core as one object to link into a host" OFF)
if(PD_CORE_OBJECT AND CMAKE_CXX_COMPILER_ID STREQUAL "GNU")
    string(APPEND CMAKE_CXX_FLAGS " -fno-gnu-unique")
endif()
if(PD_CORE_OBJECT)
    # melonDS's release LTO leaves bitcode objcopy can't rename symbols in.
    set(ENABLE_LTO_RELEASE OFF CACHE BOOL "" FORCE)
    set(ENABLE_LTO OFF CACHE BOOL "" FORCE)
endif()
get_filename_component(MELONDS_DIR "${ROOT}/third_party/melonds" ABSOLUTE)
set(APP ${ROOT}/shared/src/commonMain/cpp/nds)

# melonDS's core library alone: no Qt frontend, no GDB stub. Its OpenGL renderer is in (DS RESOLUTION): the context is
# our own WGL, CGL or (the Switch) EGL one (pk_nds_gl_desktop.cpp), not a frontend's.
set(BUILD_QT_SDL OFF CACHE BOOL "" FORCE)
set(ENABLE_OGLRENDERER ON CACHE BOOL "" FORCE)
set(ENABLE_GDBSTUB OFF CACHE BOOL "" FORCE)
# No LTO across melonDS's core: with the GL renderer in, one LTO partition's assembly ran the toolchain out of memory
# (a silent as.exe failure), and the DLL is loaded once.
set(ENABLE_LTO_RELEASE OFF CACHE BOOL "" FORCE)
# PD_DS_JIT OFF: melonDS without its recompiler, nothing of the JIT's memory code compiled in (the Switch's fallback
# core: linux/static_cores.cmake links both, and the host picks).
option(PD_DS_JIT "Build melonDS's recompiler where the host has one" ON)
if(NOT PD_DS_JIT)
    set(ENABLE_JIT OFF CACHE BOOL "" FORCE)
endif()
include("${ROOT}/third_party/patches/apply_melonds_patch.cmake")
add_subdirectory("${MELONDS_DIR}" melonds EXCLUDE_FROM_ALL)
# melonDS's GL sources include "frontend/glad/glad.h" relative to src/ (its Qt frontend normally sets this up): with no
# frontend here, core gets the path and the header itself.
target_include_directories(core PUBLIC "${MELONDS_DIR}/src")
target_compile_definitions(core PUBLIC MELONDS_GL_HEADER=\"frontend/glad/glad.h\")
find_package(Python3 COMPONENTS Interpreter REQUIRED)
if(NINTENDO_SWITCH AND TARGET core)
    # -O3 here, where the release build's -O2 is everywhere else: the DS itself is what a DS game waits for on the Switch.
    target_compile_options(core PRIVATE -O3)
    # melonDS's ARM64 recompiler on libnx (docs/plans/switch-port.md): its global code memory replaced by
    # switch/melonds/ARMJIT_Global.cpp, and two of its sources built from checked copies (switch/melonds/melonds_switch.py),
    # the submodule untouched. Without the recompiler (PD_DS_JIT OFF) none of these files is built.
    get_target_property(PD_MDS_SRC core SOURCES)
    if(PD_MDS_SRC MATCHES "ARMJIT_Global\\.cpp")
        set(PD_MDS_SWITCH ${CMAKE_CURRENT_BINARY_DIR}/melonds-switch)
        execute_process(COMMAND ${Python3_EXECUTABLE} ${ROOT}/switch/melonds/melonds_switch.py ${MELONDS_DIR}/src ${PD_MDS_SWITCH}
            RESULT_VARIABLE PD_MDS_FIX)
        if(NOT PD_MDS_FIX EQUAL 0)
            message(FATAL_ERROR "switch/melonds/melonds_switch.py failed")
        endif()
        set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${ROOT}/switch/melonds/melonds_switch.py
            ${MELONDS_DIR}/src/ARMJIT_Memory.cpp ${MELONDS_DIR}/src/ARMJIT_A64/ARMJIT_Compiler.cpp)
        list(TRANSFORM PD_MDS_SRC REPLACE "^ARMJIT_Global\\.cpp$" "${ROOT}/switch/melonds/ARMJIT_Global.cpp")
        list(TRANSFORM PD_MDS_SRC REPLACE "^ARMJIT_Memory\\.cpp$" "${PD_MDS_SWITCH}/ARMJIT_Memory.cpp")
        list(TRANSFORM PD_MDS_SRC REPLACE "^ARMJIT_A64/ARMJIT_Compiler\\.cpp$" "${PD_MDS_SWITCH}/ARMJIT_A64/ARMJIT_Compiler.cpp")
        set_target_properties(core PROPERTIES SOURCES "${PD_MDS_SRC}")
        # The copies include their neighbours by relative paths: melonDS's own folders are searched too.
        target_include_directories(core PRIVATE ${MELONDS_DIR}/src ${MELONDS_DIR}/src/ARMJIT_A64)
    endif()
endif()

if(MINGW)
    # zlib linked into the core, no zlib1.dll beside it: one antivirus of 68 called Fedora's own zlib1.dll (mingw64-zlib,
    # unmodified) a trojan in the 1.7.0 zip, a false positive players kept asking about. Needs mingw64-zlib-static.
    set(ZLIB_USE_STATIC_LIBS ON)
endif()
find_package(ZLIB REQUIRED)

# The companion and the quick menu: the same presentation the Linux DS core (linux/libretro-ds/) and the 3DS port draw -
# the app's portable UI (3ds/core), the DS views, the companion's reader - with the tables generated from the app's
# Kotlin (linux/dsperate/gen_data.py, gen_guide.py).
set(SHARED_KOTLIN ${ROOT}/shared/src/commonMain/kotlin/com/pokedaisy/app)
set(SHARED_DATA ${SHARED_KOTLIN}/companion/data)
set(DS_DATA ${CMAKE_CURRENT_BINARY_DIR}/data_gen.h)
set(DATA_READER ${ROOT}/linux/dsperate/gen_data.py)
set(DATA_INPUTS ${SHARED_KOTLIN}/GameTitleCatalog.kt ${ROOT}/linux/names_font_gen.c ${ROOT}/gamedata/nds/contents.toml)
foreach(name Gen4Reader Gen4TablesPlatinum Gen4TablesDiamond Gen4TownMapDiamond Gen4TablesHeartGold Gen4Dex Gen4MachinesPlatinum Gen4TownMapPlatinum
             Gen4TownMapHeartGold PokegearMap Gen5TownMapBlack Gen5TownMapBlack2 Gen5Reader Gen5DexBlack Gen5TablesBlack
             Gen5ItemsBlack Gen5TablesBlack2 NdsArt NdsPortsGen RegionMapModel MonStats Gen4Charmap)
  list(APPEND DATA_INPUTS ${SHARED_DATA}/${name}.kt)
endforeach()
add_custom_command(OUTPUT ${DS_DATA}
  COMMAND ${CMAKE_COMMAND} -E env PYTHONUTF8=1 ${Python3_EXECUTABLE} ${DATA_READER} --output ${DS_DATA}
  DEPENDS ${DATA_READER} ${DATA_INPUTS} VERBATIM)
set(GUIDE_DATA ${CMAKE_CURRENT_BINARY_DIR}/guide_gen.h)
set(GUIDE_READER ${ROOT}/linux/dsperate/gen_guide.py)
set(GUIDE_INPUTS ${SHARED_DATA}/GuideGen4.kt ${SHARED_DATA}/GuideGen5.kt)
foreach(name Gen4FieldDiamondGen GuideGen4PlatinumGen GuideGen4HeartGoldGen GuideGen5BlackGen GuideGen5WhiteGen GuideGen5Black2Gen
             GuideGen5White2Gen GuidePlatinum GuideHeartGold GuideBlack GuideBlack2 Gen4TownMapPlatinum Gen4TablesPlatinum
             Gen4TownMapHeartGold Gen5TownMapWhite Gen5TownMapWhite2 Gen5TablesBlack Gen5TablesBlack2 Gen4Reader Gen5Reader)
  list(APPEND GUIDE_INPUTS ${SHARED_DATA}/${name}.kt)
endforeach()
add_custom_command(OUTPUT ${GUIDE_DATA}
  COMMAND ${CMAKE_COMMAND} -E env PYTHONUTF8=1 ${Python3_EXECUTABLE} ${GUIDE_READER} ${SHARED_DATA} ${GUIDE_DATA}
  DEPENDS ${GUIDE_READER} ${GUIDE_INPUTS} VERBATIM)
add_custom_target(ds-app-data DEPENDS ${DS_DATA} ${GUIDE_DATA})

file(GLOB PD_APP_CORE CONFIGURE_DEPENDS ${ROOT}/3ds/core/*.c)
add_library(pd_ds_presentation STATIC
    ${ROOT}/linux/libretro-ds/companion_ui.cpp
    ${ROOT}/linux/libretro-ds/layout.cpp
    ${ROOT}/linux/libretro-ds/battle_strip.cpp
    ${ROOT}/linux/libretro-ds/battle_taps.cpp
    ${ROOT}/linux/libretro-ds/battle_style.cpp
    ${ROOT}/linux/libretro-ds/shiny_odds.cpp
    ${PD_APP_CORE}
    ${ROOT}/linux/hud.c
    ${ROOT}/linux/quick_menu.c
    ${ROOT}/linux/side_bars.c
    ${ROOT}/linux/cover_png.c
    ${ROOT}/third_party/zlib/contrib/puff/puff.c
    ${ROOT}/linux/dsperate/companion.cpp
    ${ROOT}/linux/dsperate/party_view.cpp
    ${ROOT}/linux/dsperate/bag_view.cpp
    ${ROOT}/linux/dsperate/dex_view.cpp
    ${ROOT}/linux/dsperate/guide_view.cpp
    ${ROOT}/linux/dsperate/map_view.cpp
    ${ROOT}/linux/dsperate/area_cart.cpp
    ${ROOT}/linux/dsperate/map_art.cpp
    ${ROOT}/linux/names_font_gen.c
    ${ROOT}/linux/dsperate/battle_moves.cpp
    ${ROOT}/linux/dsperate/boundless.cpp
    ${APP}/pk_nds_field.cpp)
add_dependencies(pd_ds_presentation ds-app-data)
# SIDE BARS' pictures (side_bars.c): zlib's puff, as the host's covers, without its warnings.
set_source_files_properties(${ROOT}/third_party/zlib/contrib/puff/puff.c PROPERTIES COMPILE_OPTIONS -w)
target_include_directories(pd_ds_presentation PUBLIC
    ${CMAKE_CURRENT_BINARY_DIR} ${ROOT}/3ds/core ${ROOT}/linux/dsperate ${ROOT}/third_party/zlib/contrib/puff ${APP}
    ${ROOT}/third_party/dsperate-lr/include                     # libretro.h
    ${ROOT}/third_party/armgba/libretro/deps/libretro-common/include)
set_target_properties(pd_ds_presentation PROPERTIES POSITION_INDEPENDENT_CODE ON)

set(PD_DS_GL_SOURCES ${MELONDS_DIR}/src/frontend/glad/glad.c)
if(WIN32 OR APPLE OR NINTENDO_SWITCH)
    # The Switch's context is EGL on Mesa's driver for its GPU: SDL links Mesa's EGL and glapi into the program already.
    list(APPEND PD_DS_GL_SOURCES pk_nds_gl_desktop.cpp)
else()
    # No WGL or CGL here: the Linux core uses the software renderer.
    list(APPEND PD_DS_GL_SOURCES pk_nds_gl_stub.cpp)
endif()

if(PD_CORE_OBJECT)
    set(PD_CORE_KIND STATIC)
else()
    set(PD_CORE_KIND MODULE)
endif()
add_library(pokedaisy_ds_libretro ${PD_CORE_KIND}
    pd_ds_core.cpp
    pd_ds_overlay.cpp
    ${PD_DS_GL_SOURCES}
    ${APP}/pk_nds.cpp
    ${APP}/pk_nds_platform.cpp
    ${APP}/pk_nds_field_gpu.cpp
    ${APP}/pk_nds_call.cpp
    ${APP}/pk_nds_call_melonds.cpp
    ${APP}/pk_nds_wide.cpp
    ${APP}/pk_nds_smooth.cpp
    ${APP}/pk_nds_music.cpp)

target_include_directories(pokedaisy_ds_libretro PRIVATE
    ${APP}
    ${CMAKE_CURRENT_BINARY_DIR}                              # data_gen.h / guide_gen.h
    ${ROOT}/3ds/core
    ${ROOT}/linux/libretro-ds
    ${ROOT}/linux/dsperate
    ${ROOT}/linux                                             # hud.h / quick_menu.h
    ${MELONDS_DIR}/src                                      # sha1/sha1.h (the ROM's digest names the companion)
    ${ROOT}/third_party/dsperate-lr/include                   # libretro.h
    ${ROOT}/third_party/armgba/libretro/deps/libretro-common/include)
target_link_libraries(pokedaisy_ds_libretro PRIVATE core pd_ds_presentation ZLIB::ZLIB)
if(WIN32)
    target_link_libraries(pokedaisy_ds_libretro PRIVATE opengl32)
elseif(APPLE)
    # CGL's context (pk_nds_gl_desktop.cpp); OpenGL's own calls are loaded by glad.
    target_link_libraries(pokedaisy_ds_libretro PRIVATE "-framework OpenGL")
    target_compile_definitions(pokedaisy_ds_libretro PRIVATE GL_SILENCE_DEPRECATION)
endif()
if(WIN32 OR APPLE OR NINTENDO_SWITCH)
    # The engine's own side of DS RESOLUTION (pk_nds.cpp): left out, the row reads N/A whatever the GPU can do.
    target_compile_definitions(pokedaisy_ds_libretro PRIVATE PK_NDS_GL)
endif()
set_target_properties(pokedaisy_ds_libretro PROPERTIES PREFIX "" OUTPUT_NAME "pokedaisy_ds_libretro")
if(UNIX AND NOT APPLE)
    # Every libretro entry point, and nothing else (libretro/test/check_exports.sh): the engine's and the presentation's
    # symbols stay inside the core.
    target_link_options(pokedaisy_ds_libretro PRIVATE -Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/pd_ds_link.T)
endif()

if(WIN32)
    # android/log.h and the Windows stand-ins for the POSIX calls the app's engine sources use.
    target_include_directories(pokedaisy_ds_libretro PRIVATE ${ROOT}/windows/include)
endif()
if(MINGW)
    # The app's engine sources are POSIX-flavoured (localtime_r, ...): windows/include's shims, as the DSperate core gets.
    target_compile_options(pokedaisy_ds_libretro PRIVATE -include ${ROOT}/windows/include/pd_win_compat_cxx.h)
    # The shared companion's own sources too: its settings file uses fsync / mkdir / access.
    target_include_directories(pd_ds_presentation PRIVATE ${ROOT}/windows/include)
    target_compile_options(pd_ds_presentation PRIVATE -include ${ROOT}/windows/include/pd_win_compat_cxx.h)
    # A core the host loads with SDL_LoadObject: no libgcc/libstdc++ DLLs to carry beside it.
    target_link_options(pokedaisy_ds_libretro PRIVATE -static-libgcc -static-libstdc++)
endif()
if(NOT WIN32)
    # The shared DS engine sources' android/log.h shim; the host's own sources use the portable 3ds/core headers.
    target_include_directories(pokedaisy_ds_libretro PRIVATE ${ROOT}/linux/include)
    target_include_directories(pd_ds_presentation PRIVATE ${ROOT}/linux/include)
endif()
if(PD_CORE_OBJECT)
    # pokedaisy_ds_core.o, its entry points pd_ds_retro_*; the host links zlib and the C++ runtime for it.
    include(${ROOT}/libretro/core_object.cmake)
    # The fallback core without the recompiler has its own name and entry points (the host links both on the Switch).
    set(PD_DS_OBJECT pokedaisy_ds_core CACHE STRING "The object's name")
    set(PD_DS_PREFIX pd_ds_ CACHE STRING "Its entry points' prefix")
    pd_core_object(${PD_DS_OBJECT} ${PD_DS_PREFIX} pokedaisy_ds_libretro pd_ds_presentation core teakra)
endif()
if(NINTENDO_SWITCH)
    # libnx's newlib: no sys/mman.h (pk_nds.cpp's iOS ROM mapping then reads the file) and no dlfcn.h (OpenGL's loader,
    # unused): switch/include's stand-ins, and _GNU_SOURCE for newlib's POSIX names.
    foreach(target pokedaisy_ds_libretro pd_ds_presentation)
        target_include_directories(${target} PRIVATE ${ROOT}/switch/include)
        target_compile_definitions(${target} PRIVATE _GNU_SOURCE)
    endforeach()
endif()
