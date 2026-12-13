# Wii games (Dolphin, the wii module): Gradle configures Dolphin's own top-level CMakeLists (its CMake only works as the
# top project) with this file as CMAKE_PROJECT_INCLUDE. Right after Dolphin's project() call it applies our patch,
# turns POKEDAISY on (the patch's switches) and defers the include of pk_wii.cmake, our library, to the end of the top
# directory, when Dolphin's targets exist. native-capture/wii_dump/hook.cmake does the same on the Mac.
# CMAKE_PROJECT_INCLUDE runs after every project() call (the externals have their own), so only the top one counts.
if(CMAKE_CURRENT_SOURCE_DIR STREQUAL CMAKE_SOURCE_DIR)
  include_guard(GLOBAL)
  set(DOLPHIN_DIR "${CMAKE_SOURCE_DIR}")
  include("${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/patches/apply_dolphin_patch.cmake")
  # Never the console's keys in a build we hand out (docs/plans/battle-revolution.md): Dolphin's IOS carries the Wii
  # common key and SD key in Source/Core/Core/IOS/IOSC.cpp. Our patch leaves them out under POKEDAISY (the marker
  # PK_WII_NO_BUILTIN_KEYS in that file; the player's own keys.bin is read instead, WiiKeys.kt). Should a Dolphin
  # without that patch come through, this build is refused unless it says it stays on this machine:
  # pokedaisy.wiiLocalKeys=true, which wii/build.gradle.kts never passes to a release.
  # scripts/check_dolphin_patch.py checks these lines stay.
  file(READ "${CMAKE_SOURCE_DIR}/Source/Core/Core/IOS/IOSC.cpp" PK_WII_IOSC)
  string(FIND "${PK_WII_IOSC}" "PK_WII_NO_BUILTIN_KEYS" PK_WII_KEYS_OUT)
  if(PK_WII_KEYS_OUT EQUAL -1)
    if(NOT PK_WII_LOCAL_KEYS)
      message(FATAL_ERROR "Dolphin's built-in Wii keys are still in IOSC.cpp: PokeDaisy never ships console keys")
    endif()
    message(WARNING "Dolphin's built-in Wii keys are in this build: a local experiment, never to be handed out")
  endif()
  set(POKEDAISY ON)
  add_compile_definitions(POKEDAISY)
  # A deferred call reads its variables when it runs, so the path is written in now (and a deferred call may not add a
  # directory: the target file is included into Dolphin's top one).
  cmake_language(EVAL CODE
    "cmake_language(DEFER DIRECTORY [[${CMAKE_SOURCE_DIR}]] CALL include [[${CMAKE_CURRENT_LIST_DIR}/pk_wii.cmake]])")
endif()
