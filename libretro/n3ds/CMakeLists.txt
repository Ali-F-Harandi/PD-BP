# The desktop 3DS core: Azahar's own libretro core (third_party/azahar/src/citra_libretro, upstream 2126.2 + our patch),
# built as pokedaisy_3ds_libretro for the Linux / Windows / Mac hosts. docs/plans/macos-port.md's phase 2.
#   cmake -S libretro/n3ds -B build/n3ds [-DAZAHAR_DIR=<an Azahar checkout with its externals>]
# Like n3ds/ (the Android core): our patch applied once, the console's key blob forced off, and the configure refused if
# it comes back on. Only decrypted carts play.
cmake_minimum_required(VERSION 3.25)
project(pokedaisy_3ds_libretro C CXX)

if(NOT AZAHAR_DIR)
    get_filename_component(AZAHAR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../third_party/azahar" ABSOLUTE)
endif()
if(NOT EXISTS "${AZAHAR_DIR}/CMakeLists.txt" OR NOT EXISTS "${AZAHAR_DIR}/externals/dynarmic/CMakeLists.txt")
    message(FATAL_ERROR "Azahar missing at ${AZAHAR_DIR} - run: git submodule update --init --recursive third_party/azahar")
endif()
include("${CMAKE_CURRENT_SOURCE_DIR}/../../third_party/patches/apply_azahar_patch.cmake")
execute_process(COMMAND git rev-parse HEAD WORKING_DIRECTORY "${AZAHAR_DIR}" OUTPUT_VARIABLE PK_AZAHAR_REV
    OUTPUT_STRIP_TRAILING_WHITESPACE RESULT_VARIABLE PK_AZAHAR_REV_RESULT)
if(NOT PK_AZAHAR_REV_RESULT EQUAL 0 OR NOT PK_AZAHAR_REV MATCHES "^[0-9a-f]+$")
    message(FATAL_ERROR "Can't read the Azahar submodule's commit (${AZAHAR_DIR})")
endif()

# Never the console's keys (as n3ds/src/main/cpp/CMakeLists.txt; scripts/check_azahar_patch.py checks both lines).
set(ENABLE_BUILTIN_KEYBLOB OFF CACHE BOOL "" FORCE)

set(ENABLE_LIBRETRO ON CACHE BOOL "" FORCE)
foreach(off ENABLE_TESTS ENABLE_DISCORD_RPC CITRA_WARNINGS_AS_ERRORS)
    set(${off} OFF CACHE BOOL "" FORCE)
endforeach()
# Software everywhere; Vulkan where the host can give the core a Vulkan context (MoltenVK on the Mac); OpenGL off on the
# Mac (Azahar's own CMake forbids it there).
set(ENABLE_SOFTWARE_RENDERER ON CACHE BOOL "" FORCE)

# Cross-building for Windows on Linux, Azahar calls its archiver by MXE's name, x86_64-w64-mingw32.<libtype>-gcc-ar (its
# CMakeLists.txt from a LIBTYPE it never sets; its src/ then uses it for thin archives). Another MinGW (Fedora's, the
# windows CI job's) has x86_64-w64-mingw32-gcc-ar instead: scripts/ci/windows.sh puts a link by MXE's name on PATH.
if(MINGW AND CMAKE_HOST_SYSTEM_NAME STREQUAL "Linux")
    if(NOT LIBTYPE)
        set(LIBTYPE STATIC CACHE STRING "")
    endif()
    string(TOLOWER "${LIBTYPE}" PD_LIBTYPE_LOWER)
    find_program(PD_MXE_GCC_AR x86_64-w64-mingw32.${PD_LIBTYPE_LOWER}-gcc-ar)
    if(NOT PD_MXE_GCC_AR)
        message(FATAL_ERROR "Azahar wants x86_64-w64-mingw32.${PD_LIBTYPE_LOWER}-gcc-ar on PATH: link it to your "
            "MinGW's gcc-ar (scripts/ci/windows.sh does)")
    endif()
    # MinGW's GCC with LTO left Crypto++'s vtable thunks in discarded sections ("defined in discarded section") and the
    # DLL wouldn't link.
    set(ENABLE_LTO OFF CACHE BOOL "" FORCE)
endif()

# GCC before 13 defines __FLT16_MANT_DIG__ in C++ without the _Float16 type it describes (it came to C++ in GCC 13), and
# Azahar's video_core/pica_types.h tests that macro: there the core takes its plain path instead. This keeps the Linux
# build on Ubuntu 22.04's GCC 12 and its libstdc++ (SteamOS's baseline).
if(CMAKE_CXX_COMPILER_ID STREQUAL "GNU" AND CMAKE_CXX_COMPILER_VERSION VERSION_LESS 13)
    add_compile_options($<$<COMPILE_LANGUAGE:CXX>:-U__FLT16_MANT_DIG__>)
endif()

add_subdirectory("${AZAHAR_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/azahar" EXCLUDE_FROM_ALL)

# Vulkan-Hpp hands its own structs over as the C ones by reinterpret_cast, which breaks C++'s aliasing rules: GCC 14 read an
# image's queue list before the struct was cleared, and AMD's Windows driver, which hashes that list even when it doesn't
# count, crashed on the garbage (PD-3YVWTU, PD-JXKSHH). The validation layer and llvmpipe don't look at it.
foreach(pd_vk video_core citra_libretro_common citra_libretro)
    if(TARGET ${pd_vk})
        target_compile_options(${pd_vk} PRIVATE $<$<COMPILE_LANGUAGE:CXX>:-fno-strict-aliasing>)
    endif()
endforeach()

if(ENABLE_BUILTIN_KEYBLOB)
    message(FATAL_ERROR "ENABLE_BUILTIN_KEYBLOB is on: PokeDaisy never ships console keys")
endif()

# The app's companion over it: pk_n3ds_core.cpp is the core's entry points, Azahar's own renamed azahar_retro_* below it.
# The companion itself is the DS cores' presentation (windows/ds-core/CMakeLists.txt, the same sources) on linux/n3ds's
# cart and memory readers.
get_filename_component(PD_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../.." ABSOLUTE)
find_package(Python3 COMPONENTS Interpreter REQUIRED)
set(PD_KOTLIN ${PD_ROOT}/shared/src/commonMain/kotlin/com/pokedaisy/app)
file(GLOB PD_DATA_INPUTS CONFIGURE_DEPENDS ${PD_KOTLIN}/companion/data/*.kt)
add_custom_command(OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/data_gen.h
    COMMAND ${CMAKE_COMMAND} -E env PYTHONUTF8=1 ${Python3_EXECUTABLE} ${PD_ROOT}/linux/dsperate/gen_data.py
        --output ${CMAKE_CURRENT_BINARY_DIR}/data_gen.h
    DEPENDS ${PD_ROOT}/linux/dsperate/gen_data.py ${PD_ROOT}/gamedata/nds/contents.toml ${PD_DATA_INPUTS} VERBATIM)
add_custom_command(OUTPUT ${CMAKE_CURRENT_BINARY_DIR}/guide_gen.h
    COMMAND ${CMAKE_COMMAND} -E env PYTHONUTF8=1 ${Python3_EXECUTABLE} ${PD_ROOT}/linux/dsperate/gen_guide.py
        ${PD_KOTLIN}/companion/data ${CMAKE_CURRENT_BINARY_DIR}/guide_gen.h
    DEPENDS ${PD_ROOT}/linux/dsperate/gen_guide.py ${PD_DATA_INPUTS} VERBATIM)
add_custom_target(pk-n3ds-data DEPENDS ${CMAKE_CURRENT_BINARY_DIR}/data_gen.h ${CMAKE_CURRENT_BINARY_DIR}/guide_gen.h)
file(GLOB PD_APP_CORE CONFIGURE_DEPENDS ${PD_ROOT}/3ds/core/*.c)
set(PD_DS ${PD_ROOT}/linux/libretro-ds)
set(PD_VIEWS ${PD_ROOT}/linux/dsperate)
add_library(pk_n3ds_companion STATIC pk_n3ds_overlay.cpp
    ${PD_ROOT}/linux/n3ds/cart.cpp ${PD_ROOT}/linux/n3ds/reader.cpp ${PD_ROOT}/linux/n3ds/external.cpp ${PD_ROOT}/linux/n3ds/advice.cpp
    ${PD_DS}/companion_ui.cpp ${PD_DS}/layout.cpp ${PD_DS}/battle_strip.cpp ${PD_DS}/battle_taps.cpp ${PD_DS}/battle_style.cpp ${PD_DS}/shiny_odds.cpp
    ${PD_APP_CORE} ${PD_ROOT}/linux/hud.c ${PD_ROOT}/linux/quick_menu.c ${PD_ROOT}/linux/side_bars.c
    ${PD_ROOT}/linux/cover_png.c ${PD_ROOT}/third_party/zlib/contrib/puff/puff.c
    ${PD_VIEWS}/companion.cpp ${PD_VIEWS}/party_view.cpp ${PD_VIEWS}/bag_view.cpp ${PD_VIEWS}/dex_view.cpp
    ${PD_VIEWS}/guide_view.cpp ${PD_VIEWS}/map_view.cpp ${PD_VIEWS}/area_cart.cpp ${PD_VIEWS}/map_art.cpp ${PD_VIEWS}/battle_moves.cpp ${PD_VIEWS}/boundless.cpp
    ${PD_ROOT}/shared/src/commonMain/cpp/nds/pk_nds_field.cpp)
add_dependencies(pk_n3ds_companion pk-n3ds-data)
set_source_files_properties(${PD_ROOT}/third_party/zlib/contrib/puff/puff.c PROPERTIES COMPILE_OPTIONS -w)
target_include_directories(pk_n3ds_companion PRIVATE ${CMAKE_CURRENT_BINARY_DIR} ${PD_ROOT}/3ds/core ${PD_ROOT}/linux
    ${PD_DS} ${PD_VIEWS} ${PD_ROOT}/linux/n3ds ${PD_ROOT}/third_party/zlib/contrib/puff
    ${PD_ROOT}/shared/src/commonMain/cpp/nds
    ${PD_ROOT}/third_party/armgba/libretro/deps/libretro-common/include)
if(WIN32)
    target_include_directories(pk_n3ds_companion PRIVATE ${PD_ROOT}/windows/include)
    target_compile_options(pk_n3ds_companion PRIVATE -include ${PD_ROOT}/windows/include/pd_win_compat_cxx.h)
else()
    target_include_directories(pk_n3ds_companion PRIVATE ${PD_ROOT}/linux/include)
endif()
set_target_properties(pk_n3ds_companion PROPERTIES POSITION_INDEPENDENT_CODE ON CXX_STANDARD 20 C_STANDARD 11
    CXX_VISIBILITY_PRESET hidden C_VISIBILITY_PRESET hidden)

set(PD_RENAMES "")
foreach(name init deinit api_version run reset load_game load_game_special unload_game get_region serialize_size serialize
        unserialize get_memory_data get_memory_size cheat_reset cheat_set get_system_info get_system_av_info set_environment
        set_video_refresh set_audio_sample set_audio_sample_batch set_input_poll set_input_state set_controller_port_device)
    list(APPEND PD_RENAMES "retro_${name}=azahar_retro_${name}")
endforeach()
set(PD_AZAHAR_CORE "${AZAHAR_DIR}/src/citra_libretro")
set_property(SOURCE "${PD_AZAHAR_CORE}/citra_libretro.cpp" TARGET_DIRECTORY citra_libretro
    APPEND PROPERTY COMPILE_DEFINITIONS ${PD_RENAMES})
set_property(SOURCE "${PD_AZAHAR_CORE}/environment.cpp" TARGET_DIRECTORY citra_libretro_common
    APPEND PROPERTY COMPILE_DEFINITIONS ${PD_RENAMES})
target_sources(citra_libretro PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}/pk_n3ds_core.cpp")
target_link_libraries(citra_libretro PRIVATE pk_n3ds_companion video_core)
set_property(SOURCE "${CMAKE_CURRENT_SOURCE_DIR}/pk_n3ds_core.cpp" TARGET_DIRECTORY citra_libretro
    PROPERTY INCLUDE_DIRECTORIES "${PD_ROOT}/3ds/core")

# Our name for it: the hosts load pokedaisy_3ds_libretro.<so|dll|dylib> from beside themselves.
set_target_properties(citra_libretro PROPERTIES OUTPUT_NAME "pokedaisy_3ds_libretro"
    LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}" RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}")
add_custom_target(pokedaisy_3ds_libretro ALL DEPENDS citra_libretro)
# Only the libretro entry points (libretro/test/check_exports.sh): on ELF by a version script, as the DS core does.
if(NOT APPLE AND NOT WIN32)
    target_link_options(citra_libretro PRIVATE -Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/link.T)
endif()
