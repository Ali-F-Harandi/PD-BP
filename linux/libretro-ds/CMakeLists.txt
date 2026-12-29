cmake_minimum_required(VERSION 3.18)
project(pokedaisy_ds_libretro LANGUAGES C CXX)
set(CMAKE_POLICY_VERSION_MINIMUM 3.5)
set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../..)
set(LR ${ROOT}/third_party/dsperate-lr)
set(DS ${LR}/DSperate)
if(NOT EXISTS ${DS}/src/core/nds.h)
  message(FATAL_ERROR "Run git submodule update --init --recursive third_party/dsperate-lr")
endif()
# PD_CORE_OBJECT: the core for a host that links it in (the Switch's .nro: linux/static_cores.cmake), as an archive
# that pokedaisy_ds_core below turns into one object (libretro/core_object.cmake). Its C++ is built without GNU unique
# symbols (C++17 inline variables and statics are made those by GCC): objcopy can't make them local, and they would
# be the only names of the core left global in the object.
option(PD_CORE_OBJECT "Build the core as one object to link into a host" OFF)
if(PD_CORE_OBJECT AND CMAKE_CXX_COMPILER_ID STREQUAL "GNU")
  string(APPEND CMAKE_CXX_FLAGS " -fno-gnu-unique")
endif()
foreach(feature DSPERATE_SDL DSPERATE_HEADLESS DSPERATE_TESTS DSPERATE_CHEEVOS DSPERATE_NET DSPERATE_VULKAN DSPERATE_GLES)
  set(${feature} OFF CACHE BOOL "" FORCE)
endforeach()
# The Switch's recompiler is DSperate's with that console's memory (switch/dsperate): added below, DSperate's own
# build has it off. Kept in the cache: configuring again finds DSPERATE_JIT already off.
set(PD_SWITCH_JIT OFF CACHE BOOL "DSperate's recompiler as the Switch runs it")
if(NINTENDO_SWITCH AND DSPERATE_JIT)
  set(PD_SWITCH_JIT ON CACHE BOOL "" FORCE)
  set(DSPERATE_JIT OFF CACHE BOOL "" FORCE)
endif()
add_subdirectory(${DS} dsperate EXCLUDE_FROM_ALL)
if(PD_SWITCH_JIT)
  include(${ROOT}/switch/dsperate/dsperate_switch.cmake)
endif()
# The TrimUI SDK has no lto1; this path deliberately uses no release PGO.
set_property(TARGET dsperate_core PROPERTY INTERPROCEDURAL_OPTIMIZATION FALSE)
if(WIN32)
  # pc_sampler is ITIMER_PROF / SIGPROF / ucontext (the headless frontend's profiler, which this build doesn't have):
  # Windows builds the core without it. Everything else POSIX in DSperate is answered by windows/include.
  get_target_property(DS_CORE_SRC dsperate_core SOURCES)
  list(REMOVE_ITEM DS_CORE_SRC pc_sampler.cpp)
  set_property(TARGET dsperate_core PROPERTY SOURCES ${DS_CORE_SRC})
  set(PD_WIN_COMPAT ${ROOT}/windows/include CACHE INTERNAL "")
  target_include_directories(dsperate_core PRIVATE ${PD_WIN_COMPAT})
  target_compile_options(dsperate_core PRIVATE -include ${PD_WIN_COMPAT}/pd_win_compat_cxx.h)
endif()
set(APP ${ROOT}/shared/src/commonMain/cpp/nds)
set(SHARED_KOTLIN ${ROOT}/shared/src/commonMain/kotlin/com/pokedaisy/app)
set(SHARED_DATA ${SHARED_KOTLIN}/companion/data)
find_package(Python3 COMPONENTS Interpreter REQUIRED)
set(DS_DATA ${CMAKE_CURRENT_BINARY_DIR}/data_gen.h)
set(DATA_READER ${ROOT}/linux/dsperate/gen_data.py)
set(DATA_INPUTS ${SHARED_KOTLIN}/GameTitleCatalog.kt ${ROOT}/linux/names_font_gen.c ${ROOT}/gamedata/nds/contents.toml)
foreach(name Gen4Reader Gen4TablesPlatinum Gen4TablesDiamond Gen4TownMapDiamond Gen4TablesHeartGold Gen4Dex Gen4MachinesPlatinum Gen4TownMapPlatinum Gen4TownMapHeartGold PokegearMap Gen5TownMapBlack Gen5TownMapBlack2 Gen5Reader Gen5DexBlack Gen5TablesBlack Gen5ItemsBlack Gen5TablesBlack2 NdsArt NdsPortsGen RegionMapModel MonStats Gen4Charmap)
  list(APPEND DATA_INPUTS ${SHARED_DATA}/${name}.kt)
endforeach()
add_custom_command(OUTPUT ${DS_DATA}
  COMMAND ${Python3_EXECUTABLE} ${DATA_READER} --output ${DS_DATA}
  DEPENDS ${DATA_READER} ${DATA_INPUTS}
  VERBATIM)
set(GUIDE_DATA ${CMAKE_CURRENT_BINARY_DIR}/guide_gen.h)
set(GUIDE_READER ${ROOT}/linux/dsperate/gen_guide.py)
set(GUIDE_INPUTS ${SHARED_DATA}/GuideGen4.kt ${SHARED_DATA}/GuideGen5.kt)
foreach(name Gen4FieldDiamondGen GuideGen4PlatinumGen GuideGen4HeartGoldGen GuideGen5BlackGen GuideGen5WhiteGen GuideGen5Black2Gen GuideGen5White2Gen GuidePlatinum GuideHeartGold GuideBlack GuideBlack2 Gen4TownMapPlatinum Gen4TablesPlatinum Gen4TownMapHeartGold Gen5TownMapWhite Gen5TownMapWhite2 Gen5TablesBlack Gen5TablesBlack2 Gen4Reader Gen5Reader)
  list(APPEND GUIDE_INPUTS ${SHARED_DATA}/${name}.kt)
endforeach()
add_custom_command(OUTPUT ${GUIDE_DATA}
  COMMAND ${Python3_EXECUTABLE} ${GUIDE_READER} ${SHARED_DATA} ${GUIDE_DATA}
  DEPENDS ${GUIDE_READER} ${GUIDE_INPUTS}
  VERBATIM)
add_custom_target(ds-app-data DEPENDS ${DS_DATA} ${GUIDE_DATA})
file(GLOB PD_CORE CONFIGURE_DEPENDS ${ROOT}/3ds/core/*.c)
add_library(pd_ds_presentation STATIC companion_ui.cpp layout.cpp battle_strip.cpp battle_taps.cpp battle_style.cpp shiny_odds.cpp ${PD_CORE}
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
  ${ROOT}/linux/dsperate/map_art.cpp
  ${ROOT}/linux/names_font_gen.c
  ${ROOT}/linux/dsperate/battle_moves.cpp
  ${ROOT}/linux/dsperate/boundless.cpp
  ${ROOT}/linux/dsperate/map_view.cpp
  ${ROOT}/linux/dsperate/area_cart.cpp
  ${APP}/pk_nds_field.cpp)
add_dependencies(pd_ds_presentation ds-app-data)
# SIDE BARS' pictures (side_bars.c): zlib's puff, as the host's covers, without its warnings.
set_source_files_properties(${ROOT}/third_party/zlib/contrib/puff/puff.c PROPERTIES COMPILE_OPTIONS -w)
target_include_directories(pd_ds_presentation PUBLIC ${CMAKE_CURRENT_BINARY_DIR} ${LR}/include
  ${ROOT}/3ds/core ${ROOT}/linux/dsperate ${ROOT}/third_party/zlib/contrib/puff ${APP})
target_link_libraries(pd_ds_presentation PUBLIC m)

if(PD_CORE_OBJECT)
  set(PD_CORE_KIND STATIC)
else()
  set(PD_CORE_KIND SHARED)
endif()
add_library(pokedaisy_ds_libretro ${PD_CORE_KIND} pd_ds_libretro.cpp ${APP}/pk_nds_call.cpp)
set_target_properties(pokedaisy_ds_libretro PROPERTIES PREFIX "")
if(WIN32)
  foreach(target pd_ds_presentation pokedaisy_ds_libretro)
    target_include_directories(${target} PRIVATE ${PD_WIN_COMPAT})
    target_compile_options(${target} PRIVATE -include ${PD_WIN_COMPAT}/pd_win_compat_cxx.h)
  endforeach()
endif()
target_include_directories(pokedaisy_ds_libretro PRIVATE ${LR} ${DS}/src)
if(NINTENDO_SWITCH)
  # libnx's newlib: POSIX names (fileno, realpath, strnlen) are hidden in strict C++17 without _GNU_SOURCE, and two
  # headers DSperate asks for are answered by switch/include (no memory mapping, no auxiliary vector).
  foreach(target dsperate_core pd_ds_presentation pokedaisy_ds_libretro)
    target_include_directories(${target} PRIVATE ${ROOT}/switch/include)
    target_compile_definitions(${target} PRIVATE _GNU_SOURCE)
  endforeach()
endif()
if(WIN32)
  target_link_libraries(pokedaisy_ds_libretro PRIVATE pd_ds_presentation dsperate_core pthread)
else()
  target_link_libraries(pokedaisy_ds_libretro PRIVATE pd_ds_presentation dsperate_core pthread dl)
endif()
if(CMAKE_CXX_COMPILER_ID STREQUAL "GNU" AND CMAKE_CXX_COMPILER_VERSION VERSION_LESS 9)
  target_link_libraries(pokedaisy_ds_libretro PRIVATE stdc++fs)
endif()
if(PD_CORE_OBJECT)
  # pokedaisy_ds_core.o, its entry points pd_ds_retro_* (a host with two DS cores names them); the host that links it
  # brings the C++ runtime.
  include(${ROOT}/libretro/core_object.cmake)
  set(PD_DS_OBJECT pokedaisy_ds_core CACHE STRING "The object's name")
  set(PD_DS_PREFIX pd_ds_ CACHE STRING "Its entry points' prefix")
  pd_core_object(${PD_DS_OBJECT} ${PD_DS_PREFIX} pokedaisy_ds_libretro pd_ds_presentation dsperate_core)
else()
  if(NOT WIN32)
    target_link_options(pokedaisy_ds_libretro PRIVATE -Wl,--version-script=${LR}/src/link.T -Wl,--no-undefined)
  endif()
  # A self-contained pak should not depend on firmware C++ runtime versions.
  if(CMAKE_CXX_COMPILER_ID STREQUAL "GNU")
    target_link_options(pokedaisy_ds_libretro PRIVATE -static-libstdc++ -static-libgcc)
  endif()
endif()

include(CTest)
if(BUILD_TESTING)
  add_executable(ds-layout-test test/layout.cpp)
  target_include_directories(ds-layout-test PRIVATE . ${APP} ${ROOT}/3ds/core)
  target_compile_options(ds-layout-test PRIVATE -UNDEBUG)
  target_link_libraries(ds-layout-test PRIVATE pd_ds_presentation)
  add_test(NAME ds-layout-policy COMMAND ds-layout-test)
  # The core's own host contract test dlopens the core and is POSIX-only.
  if(NOT WIN32)
    add_executable(ds-libretro-host test/host.c)
    target_include_directories(ds-libretro-host PRIVATE ${LR}/include)
    target_link_libraries(ds-libretro-host PRIVATE dl)
    target_compile_options(ds-libretro-host PRIVATE -UNDEBUG)
    # Run this target with either the stock wrapper or the enhanced core.
    set(DIAGNOSTIC ${CMAKE_CURRENT_BINARY_DIR}/diagnostic.nds)
    add_test(NAME ds-diagnostic-generate COMMAND ${Python3_EXECUTABLE} ${ROOT}/linux/dsperate/make_diagnostic.py ${DIAGNOSTIC})
    set_tests_properties(ds-diagnostic-generate PROPERTIES FIXTURES_SETUP diagnostic)
    file(MAKE_DIRECTORY ${CMAKE_CURRENT_BINARY_DIR}/validation)
    add_test(NAME ds-libretro-contract COMMAND ds-libretro-host $<TARGET_FILE:pokedaisy_ds_libretro> ${DIAGNOSTIC} ${CMAKE_CURRENT_BINARY_DIR}/validation)
    set_tests_properties(ds-libretro-contract PROPERTIES FIXTURES_REQUIRED diagnostic TIMEOUT 90
      ENVIRONMENT "PD_EXPECT_ENHANCED=1;PD_TEST_WEB=1" PASS_REGULAR_EXPRESSION "PASS .*format=1 enhanced=1")
    # The same over a frontend that takes RGB565 alone (the core's fallback).
    file(MAKE_DIRECTORY ${CMAKE_CURRENT_BINARY_DIR}/validation-565)
    add_test(NAME ds-libretro-contract-565 COMMAND ds-libretro-host $<TARGET_FILE:pokedaisy_ds_libretro> ${DIAGNOSTIC} ${CMAKE_CURRENT_BINARY_DIR}/validation-565)
    set_tests_properties(ds-libretro-contract-565 PROPERTIES FIXTURES_REQUIRED diagnostic TIMEOUT 90
      ENVIRONMENT "PD_EXPECT_ENHANCED=1;PD_ONLY565=1" PASS_REGULAR_EXPRESSION "PASS .*format=2 enhanced=1")
    # EXPAND on a wide screen: the picture takes the screen's shape (the game fills it, its own soft edges in the room
    # DSperate can't draw the map into) instead of the DS's 4:3 in bars.
    file(MAKE_DIRECTORY ${CMAKE_CURRENT_BINARY_DIR}/validation-wide)
    add_test(NAME ds-libretro-wide COMMAND ds-libretro-host $<TARGET_FILE:pokedaisy_ds_libretro> ${DIAGNOSTIC} ${CMAKE_CURRENT_BINARY_DIR}/validation-wide)
    set_tests_properties(ds-libretro-wide PROPERTIES FIXTURES_REQUIRED diagnostic TIMEOUT 90
      ENVIRONMENT "PD_EXPECT_ENHANCED=1;PD_TEST_PANEL=854x480" PASS_REGULAR_EXPRESSION "PASS .*enhanced=1")
  endif()
  add_executable(ds-companion-fixture test/fixture.cpp)
  add_executable(ds-shared-default-ui ${ROOT}/3ds/test/host_display_test.c)
  add_executable(ds-battle-strip-test test/battle_strip.cpp)
  target_include_directories(ds-battle-strip-test PRIVATE .)
  target_compile_options(ds-battle-strip-test PRIVATE -UNDEBUG)
  target_link_libraries(ds-battle-strip-test PRIVATE pd_ds_presentation)
  # The RAM fixtures come from commercial ROMs and are not in the repo (test-fixtures/README.md): these tests skip without them.
  function(pd_add_fixture_test name)
    foreach(arg ${ARGN})
      if(arg MATCHES "mainram\\.bin$" AND NOT EXISTS "${arg}")
        message(STATUS "${name}: skipped, no RAM fixtures")
        return()
      endif()
    endforeach()
    add_test(NAME ${name} COMMAND ${ARGN})
  endfunction()
  pd_add_fixture_test(ds-platinum-battle-strip ds-battle-strip-test
    ${ROOT}/test-fixtures/resources/fixtures/platinum_battle/mainram.bin
    ${ROOT}/test-fixtures/resources/fixtures/black_wild/mainram.bin)
  add_executable(ds-shiny-odds-test test/shiny_odds.cpp)
  target_include_directories(ds-shiny-odds-test PRIVATE .)
  target_compile_options(ds-shiny-odds-test PRIVATE -UNDEBUG)
  target_link_libraries(ds-shiny-odds-test PRIVATE pd_ds_presentation)
  pd_add_fixture_test(ds-shiny-odds ds-shiny-odds-test
    ${ROOT}/test-fixtures/resources/fixtures/platinum_shiny_window/mainram.bin
    ${ROOT}/test-fixtures/resources/fixtures/heartgold_shiny_window/mainram.bin
    ${ROOT}/test-fixtures/resources/fixtures/black2_shiny_window/mainram.bin)
  add_executable(ds-settings-test test/settings.cpp)
  add_executable(ds-companion-parity test/companion_parity.cpp)
  foreach(test ds-companion-fixture ds-shared-default-ui ds-settings-test ds-companion-parity)
    target_compile_options(${test} PRIVATE -UNDEBUG)
    target_link_libraries(${test} PRIVATE pd_ds_presentation)
    if(MINGW)
      # The same static C++ runtime as the cores: a test exe carries no libstdc++ / libgcc DLL beside it.
      target_link_options(${test} PRIVATE -static-libgcc -static-libstdc++)
    endif()
  endforeach()
  target_include_directories(ds-settings-test PRIVATE .)
  target_include_directories(ds-companion-parity PRIVATE .)
  add_test(NAME ds-shared-default-ui COMMAND ds-shared-default-ui)
  if(CMAKE_CXX_COMPILER_ID STREQUAL "GNU" AND CMAKE_CXX_COMPILER_VERSION VERSION_LESS 9)
    target_link_libraries(ds-settings-test PRIVATE stdc++fs)
  endif()
  pd_add_fixture_test(ds-settings ds-settings-test ${ROOT}/test-fixtures/resources/fixtures/platinum/mainram.bin ${CMAKE_CURRENT_BINARY_DIR}/validation)
  pd_add_fixture_test(ds-companion-fixture ds-companion-fixture ${ROOT}/test-fixtures/resources/fixtures/platinum/mainram.bin)
  set(DS_FIXTURES ${ROOT}/test-fixtures/resources/fixtures)
  # Boundless Black 2: the player's carts (the ROM folder) and its captures; what isn't there is left out.
  set(DS_ROMS "$ENV{HOME}/Downloads/Game ROMs & Emulation/nds" CACHE PATH "Where the DS carts the tests read are")
  add_executable(ds-boundless-test test/boundless.cpp)
  target_include_directories(ds-boundless-test PRIVATE .)
  target_compile_options(ds-boundless-test PRIVATE -UNDEBUG)
  target_link_libraries(ds-boundless-test PRIVATE pd_ds_presentation)
  add_test(NAME ds-boundless COMMAND ds-boundless-test ${DS_FIXTURES} ${DS_ROMS})
  add_executable(ds-dumps-test test/dumps.cpp)
  target_include_directories(ds-dumps-test PRIVATE .)
  target_compile_options(ds-dumps-test PRIVATE -UNDEBUG)
  target_link_libraries(ds-dumps-test PRIVATE pd_ds_presentation)
  add_test(NAME ds-dumps COMMAND ds-dumps-test ${DS_ROMS})
  add_executable(ds-ports-test test/ports.cpp)
  target_include_directories(ds-ports-test PRIVATE .)
  target_compile_options(ds-ports-test PRIVATE -UNDEBUG)
  target_link_libraries(ds-ports-test PRIVATE pd_ds_presentation)
  add_test(NAME ds-ports COMMAND ds-ports-test ${DS_ROMS})
  # AREA MAP, the same way: the carts and the captures that are there.
  add_executable(ds-areas-test test/areas.cpp)
  target_include_directories(ds-areas-test PRIVATE .)
  target_compile_options(ds-areas-test PRIVATE -UNDEBUG)
  target_link_libraries(ds-areas-test PRIVATE pd_ds_presentation)
  add_test(NAME ds-areas COMMAND ds-areas-test ${DS_FIXTURES} ${DS_ROMS})
  # Diamond and Pearl, the same way.
  add_executable(ds-diamond-test test/diamond.cpp)
  target_include_directories(ds-diamond-test PRIVATE .)
  target_compile_options(ds-diamond-test PRIVATE -UNDEBUG)
  target_link_libraries(ds-diamond-test PRIVATE pd_ds_presentation)
  add_test(NAME ds-diamond COMMAND ds-diamond-test ${DS_FIXTURES} ${DS_ROMS})
  pd_add_fixture_test(ds-companion-parity ds-companion-parity
    ${DS_FIXTURES}/heartgold/mainram.bin ${DS_FIXTURES}/soulsilver/mainram.bin ${DS_FIXTURES}/black/mainram.bin
    ${DS_FIXTURES}/white/mainram.bin ${DS_FIXTURES}/black2/mainram.bin ${DS_FIXTURES}/white2/mainram.bin)
endif()
