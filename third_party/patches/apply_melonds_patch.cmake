# Our changes to melonDS (third_party/melonds, pinned to upstream 1.1) live in ordered patches:
#   1. melonds-pokedaisy.patch: EXPAND's hooks in GPU3D, the software renderer's column range, fast-forward's frame
#      skip (GPU::SkipDraw), OpenGL ES 3.2 port, NDS::Current as a plain static, and no 3D command lost while the FIFO is
#      full (GPU3D::CmdStallMore).
#   2. melonds-pokedaisy-mmap.patch: custom-deleter / MAP_PRIVATE mmap ROM backing in NDSCart::CartCommon plus
#      unpadded ROM bounds validation (ParseROM, SetupDirectBoot, DecryptSecureArea, Checksum, wrapped zero-fill), and
#      a 512 KB save for a Pokemon hack whose game code isn't in melonDS's list (it gave those 8 KB: no save fit).
#   3. melonds-pokedaisy-metal.patch: match GL_INT vertex attribute 3 to `in ivec3 vPolygonAttr` for ANGLE Metal.
#   4. melonds-pokedaisy-jit.patch: a crashed game jumping into memory with no code no longer takes the app with it;
#      a Thumb load from PC with the literal optimisation reads from PC aligned to a word (melonDS issue 2816), and on AArch64
#      has a base of its own once its literal was written to (it read from a register nobody set: games froze).
#      The fault handler leaves a fault alone while no DS is running (it faulted again inside itself without end).
# Each patch is checked and applied independently at configure time so clean checkouts, checkouts with only the base
# or base+mmap patches pre-applied, and already-upgraded checkouts all configure cleanly.
#   include(.../apply_melonds_patch.cmake) after setting MELONDS_DIR
set(PK_MELONDS_PATCHES
    "${CMAKE_CURRENT_LIST_DIR}/melonds-pokedaisy.patch"
    "${CMAKE_CURRENT_LIST_DIR}/melonds-pokedaisy-mmap.patch"
    "${CMAKE_CURRENT_LIST_DIR}/melonds-pokedaisy-metal.patch"
    "${CMAKE_CURRENT_LIST_DIR}/melonds-pokedaisy-jit.patch")

# A checkout that carries an older version of a patch (one changed since it was applied) is neither patched nor
# patchable: put back every file the patches touch (a file one adds is removed) and apply them all again, in order.
function(pk_melonds_reapply_all)
    set(PK_FILES "")
    foreach(PK_P IN LISTS PK_MELONDS_PATCHES)
        execute_process(COMMAND git apply --numstat "${PK_P}"
            WORKING_DIRECTORY "${MELONDS_DIR}" OUTPUT_VARIABLE PK_STAT ERROR_QUIET)
        string(REGEX MATCHALL "[^\n]+" PK_LINES "${PK_STAT}")
        foreach(PK_L IN LISTS PK_LINES)
            string(REGEX REPLACE "^[0-9-]+\t[0-9-]+\t" "" PK_F "${PK_L}")
            list(APPEND PK_FILES "${PK_F}")
        endforeach()
    endforeach()
    list(REMOVE_DUPLICATES PK_FILES)
    foreach(PK_F IN LISTS PK_FILES)
        execute_process(COMMAND git ls-files --error-unmatch -- "${PK_F}"
            WORKING_DIRECTORY "${MELONDS_DIR}" RESULT_VARIABLE PK_TRACKED OUTPUT_QUIET ERROR_QUIET)
        if(PK_TRACKED EQUAL 0)
            execute_process(COMMAND git checkout -- "${PK_F}" WORKING_DIRECTORY "${MELONDS_DIR}" OUTPUT_QUIET ERROR_QUIET)
        else()
            file(REMOVE "${MELONDS_DIR}/${PK_F}")
        endif()
    endforeach()
    foreach(PK_P IN LISTS PK_MELONDS_PATCHES)
        execute_process(COMMAND git apply "${PK_P}"
            WORKING_DIRECTORY "${MELONDS_DIR}" RESULT_VARIABLE PK_R ERROR_VARIABLE PK_E)
        if(NOT PK_R EQUAL 0)
            message(FATAL_ERROR "melonDS patch didn't apply after putting its files back (${PK_P}): ${PK_E}")
        endif()
    endforeach()
    message(STATUS "melonDS: an older patch was in place; its files put back and every patch applied again")
endfunction()

# Two DS builds of one host configure at the same time (the Switch's): one at a time in here. (Not GUARD FILE: the CMake 3.31
# in devkitPro's image crashes on it.)
string(MD5 PK_MELONDS_ID "${MELONDS_DIR}")
if(DEFINED ENV{TMPDIR})
    set(PK_MELONDS_LOCK "$ENV{TMPDIR}/pk-melonds-${PK_MELONDS_ID}.lock")
else()
    set(PK_MELONDS_LOCK "/tmp/pk-melonds-${PK_MELONDS_ID}.lock")
endif()
file(LOCK "${PK_MELONDS_LOCK}" GUARD PROCESS TIMEOUT 120 RESULT_VARIABLE PK_MELONDS_LOCKED)

# The whole set in place already: a later patch may change lines beside an earlier one's, and the earlier one checked by itself
# then looks missing (every configure put the files back and built all of melonDS again). So what the patches made is
# remembered beside the submodule's index: the patches' own sums and the sum of the working tree's changes.
function(pk_melonds_state OUT)
    set(PK_ALL "")
    foreach(PK_P IN LISTS PK_MELONDS_PATCHES)
        file(MD5 "${PK_P}" PK_SUM)
        string(APPEND PK_ALL "${PK_SUM} ")
    endforeach()
    execute_process(COMMAND git diff --no-ext-diff --no-color --full-index HEAD
        WORKING_DIRECTORY "${MELONDS_DIR}" OUTPUT_VARIABLE PK_DIFF ERROR_QUIET)
    execute_process(COMMAND git ls-files --others --exclude-standard
        WORKING_DIRECTORY "${MELONDS_DIR}" OUTPUT_VARIABLE PK_NEW ERROR_QUIET)
    string(MD5 PK_SUM "${PK_DIFF}${PK_NEW}")
    set(${OUT} "${PK_ALL}${PK_SUM}" PARENT_SCOPE)
endfunction()
execute_process(COMMAND git rev-parse --absolute-git-dir
    WORKING_DIRECTORY "${MELONDS_DIR}" OUTPUT_VARIABLE PK_MELONDS_GIT OUTPUT_STRIP_TRAILING_WHITESPACE ERROR_QUIET)
set(PK_MELONDS_STAMP "${PK_MELONDS_GIT}/pk-patches-applied")
if(PK_MELONDS_GIT AND EXISTS "${PK_MELONDS_STAMP}")
    file(READ "${PK_MELONDS_STAMP}" PK_MELONDS_WAS)
    pk_melonds_state(PK_MELONDS_IS)
    if(PK_MELONDS_WAS STREQUAL PK_MELONDS_IS)
        file(LOCK "${PK_MELONDS_LOCK}" RELEASE RESULT_VARIABLE PK_MELONDS_LOCKED)
        return()
    endif()
endif()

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
            pk_melonds_reapply_all()
            break()
        endif()
        message(STATUS "melonDS: applied ${PK_PATCH_NAME}")
    endif()
endforeach()
if(PK_MELONDS_GIT)
    pk_melonds_state(PK_MELONDS_IS)
    file(WRITE "${PK_MELONDS_STAMP}" "${PK_MELONDS_IS}")
endif()
file(LOCK "${PK_MELONDS_LOCK}" RELEASE RESULT_VARIABLE PK_MELONDS_LOCKED)
