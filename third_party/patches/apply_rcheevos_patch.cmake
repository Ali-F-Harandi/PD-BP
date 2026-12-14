# Our changes to rcheevos (third_party/rcheevos, pinned upstream 12.5) live in one patch:
#   rcheevos-pd-bp.patch: Softcore Act as Hardcore - softcore sessions report unlocks with h=1,
#   mark both unlock bits, count the hardcore score, activate/track/submit leaderboards, start
#   the session and ping as hardcore - while the app stays softcore (save states, cheats and
#   fast-forward keep working). Adds rc_client_ra_set/get_softcore_as_hardcore() to the public API.
#   It also adds rc_client_ra_award_achievement(): the app's achievements list awards an
#   achievement manually - the same award, events and server request as a triggered unlock.
# The patch is checked and applied at configure time so clean checkouts and already-patched
# checkouts both configure cleanly.
#   include(.../apply_rcheevos_patch.cmake) after setting RCHEEVOS_DIR
set(PK_RCHEEVOS_PATCH "${CMAKE_CURRENT_LIST_DIR}/rcheevos-pd-bp.patch")

execute_process(COMMAND git apply --reverse --check "${PK_RCHEEVOS_PATCH}"
    WORKING_DIRECTORY "${RCHEEVOS_DIR}" RESULT_VARIABLE PK_RCHEEVOS_PATCHED OUTPUT_QUIET ERROR_QUIET)
if(NOT PK_RCHEEVOS_PATCHED EQUAL 0)
    execute_process(COMMAND git apply "${PK_RCHEEVOS_PATCH}"
        WORKING_DIRECTORY "${RCHEEVOS_DIR}" RESULT_VARIABLE PK_RCHEEVOS_APPLY ERROR_VARIABLE PK_RCHEEVOS_ERR)
    if(NOT PK_RCHEEVOS_APPLY EQUAL 0)
        message(FATAL_ERROR "rcheevos patch didn't apply: ${PK_RCHEEVOS_ERR}")
    endif()
    message(STATUS "rcheevos: applied rcheevos-pd-bp.patch")
endif()
