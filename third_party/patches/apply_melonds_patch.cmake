# Our changes to melonDS (third_party/melonds, pinned to upstream 1.1) live in ordered patches:
#   1. melonds-pokedaisy.patch: EXPAND's hooks in GPU3D, the software renderer's column range, fast-forward's frame
#      skip (GPU::SkipDraw), OpenGL ES 3.2 port, and NDS::Current as a plain static.
#   2. melonds-pokedaisy-mmap.patch: custom-deleter / MAP_PRIVATE mmap ROM backing in NDSCart::CartCommon plus
#      unpadded ROM bounds validation (ParseROM, SetupDirectBoot, DecryptSecureArea, Checksum, wrapped zero-fill).
#   3. melonds-pokedaisy-metal.patch: match GL_INT vertex attribute 3 to `in ivec3 vPolygonAttr` for ANGLE Metal.
# Each patch is checked and applied independently at configure time so clean checkouts, checkouts with only the base
# or base+mmap patches pre-applied, and already-upgraded checkouts all configure cleanly.
#   include(.../apply_melonds_patch.cmake) after setting MELONDS_DIR
set(PK_MELONDS_PATCHES
    "${CMAKE_CURRENT_LIST_DIR}/melonds-pokedaisy.patch"
    "${CMAKE_CURRENT_LIST_DIR}/melonds-pokedaisy-mmap.patch"
    "${CMAKE_CURRENT_LIST_DIR}/melonds-pokedaisy-metal.patch")

foreach(PK_MELONDS_PATCH IN LISTS PK_MELONDS_PATCHES)
    get_filename_component(PK_PATCH_NAME "${PK_MELONDS_PATCH}" NAME)
    execute_process(COMMAND git apply --reverse --check "${PK_MELONDS_PATCH}"
        WORKING_DIRECTORY "${MELONDS_DIR}" RESULT_VARIABLE PK_MELONDS_PATCHED OUTPUT_QUIET ERROR_QUIET)
    if(NOT PK_MELONDS_PATCHED EQUAL 0)
        execute_process(COMMAND git apply "${PK_MELONDS_PATCH}"
            WORKING_DIRECTORY "${MELONDS_DIR}" RESULT_VARIABLE PK_MELONDS_APPLY ERROR_VARIABLE PK_MELONDS_ERR)
        if(NOT PK_MELONDS_APPLY EQUAL 0 AND PK_PATCH_NAME STREQUAL "melonds-pokedaisy-mmap.patch")
            # A checkout patched before the split carries the old single patch's Checksum() hunk in NDSCart.cpp, which
            # the mmap patch now holds (the base patch no longer touches that file): put the file back and retry once.
            execute_process(COMMAND git checkout -- src/NDSCart.cpp
                WORKING_DIRECTORY "${MELONDS_DIR}" OUTPUT_QUIET ERROR_QUIET)
            execute_process(COMMAND git apply "${PK_MELONDS_PATCH}"
                WORKING_DIRECTORY "${MELONDS_DIR}" RESULT_VARIABLE PK_MELONDS_APPLY ERROR_VARIABLE PK_MELONDS_ERR)
        endif()
        if(NOT PK_MELONDS_APPLY EQUAL 0)
            message(FATAL_ERROR "melonDS patch didn't apply (${PK_PATCH_NAME}): ${PK_MELONDS_ERR}")
        endif()
        message(STATUS "melonDS: applied ${PK_PATCH_NAME}")
    endif()
endforeach()
