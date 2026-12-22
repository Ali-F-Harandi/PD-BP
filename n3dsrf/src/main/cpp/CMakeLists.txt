# The second 3DS core: Azahar RF's core libraries (third_party/azahar-rf + our patch, azahar-rf-pokedaisy.patch) under
# the n3ds module's front end, libpk_n3ds_rf.so. Everything as n3ds/src/main/cpp/CMakeLists.txt but the tree, the patch,
# PK_N3DS_RF and the library's name: keep the two in step.
cmake_minimum_required(VERSION 3.25)
project(pk_n3ds_rf C CXX)

get_filename_component(AZAHAR_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../third_party/azahar-rf" ABSOLUTE)
get_filename_component(PK_N3DS_SRC "${CMAKE_CURRENT_SOURCE_DIR}/../../../../n3ds/src/main/cpp" ABSOLUTE)
if(NOT EXISTS "${AZAHAR_DIR}/CMakeLists.txt" OR NOT EXISTS "${AZAHAR_DIR}/externals/dynarmic/CMakeLists.txt")
    message(FATAL_ERROR "Azahar RF submodule missing at ${AZAHAR_DIR} - run: git submodule update --init --recursive third_party/azahar-rf")
endif()
set(PK_AZAHAR_PATCH "${AZAHAR_DIR}/../patches/azahar-rf-pokedaisy.patch")
include("${AZAHAR_DIR}/../patches/apply_azahar_patch.cmake")
execute_process(COMMAND git rev-parse HEAD WORKING_DIRECTORY "${AZAHAR_DIR}" OUTPUT_VARIABLE PK_AZAHAR_REV
    OUTPUT_STRIP_TRAILING_WHITESPACE RESULT_VARIABLE PK_AZAHAR_REV_RESULT)
if(NOT PK_AZAHAR_REV_RESULT EQUAL 0 OR NOT PK_AZAHAR_REV MATCHES "^[0-9a-f]+$")
    message(FATAL_ERROR "Can't read the Azahar RF submodule's commit (${AZAHAR_DIR})")
endif()

# Never the console's keys (scripts/check_azahar_patch.py checks both lines are here too).
set(ENABLE_BUILTIN_KEYBLOB OFF CACHE BOOL "" FORCE)

set(ENABLE_CUBEB ON CACHE BOOL "" FORCE)
foreach(off ENABLE_QT ENABLE_SDL2 ENABLE_TESTS ENABLE_ROOM ENABLE_ROOM_STANDALONE ENABLE_WEB_SERVICE ENABLE_SCRIPTING
        ENABLE_GDBSTUB ENABLE_OPENAL ENABLE_LIBUSB ENABLE_DISCORD_RPC ENABLE_LIBRETRO CITRA_WARNINGS_AS_ERRORS
        ENABLE_DEVELOPER_OPTIONS)
    set(${off} OFF CACHE BOOL "" FORCE)
endforeach()
# `-Ppokedaisy.n3dsProfile=true`: Azahar RF's profiling build (frame pointers, trace markers, the hitch tracker's
# summaries) and our own hooks for measuring on a device (pk_n3ds_profile.h). Never in a release.
option(PK_N3DS_PROFILE "Measuring build" OFF)
set(ENABLE_PROFILING ${PK_N3DS_PROFILE} CACHE BOOL "" FORCE)
set(ENABLE_OPENGL ON CACHE BOOL "" FORCE)
set(ENABLE_VULKAN ON CACHE BOOL "" FORCE)

add_subdirectory("${AZAHAR_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/azahar-rf" EXCLUDE_FROM_ALL)

if(ENABLE_BUILTIN_KEYBLOB)
    message(FATAL_ERROR "ENABLE_BUILTIN_KEYBLOB is on: PokeDaisy never ships console keys")
endif()

add_library(pk_n3ds_rf SHARED "${PK_N3DS_SRC}/pk_n3ds_jni.cpp")
target_include_directories(pk_n3ds_rf PRIVATE "${AZAHAR_DIR}/src")
target_link_libraries(pk_n3ds_rf PRIVATE citra_core citra_common audio_core video_core input_common android log mediandk)
target_compile_definitions(pk_n3ds_rf PRIVATE ENABLE_OPENGL ENABLE_VULKAN PK_N3DS_RF)
if(PK_N3DS_PROFILE)
    target_compile_definitions(pk_n3ds_rf PRIVATE PK_N3DS_PROFILE)
endif()
target_link_options(pk_n3ds_rf PRIVATE "-Wl,--version-script=${PK_N3DS_SRC}/exports.map" "-Wl,-Bsymbolic")
set_property(TARGET pk_n3ds_rf APPEND PROPERTY LINK_DEPENDS "${PK_N3DS_SRC}/exports.map")
