# Passed to Dolphin's configure as CMAKE_PROJECT_INCLUDE: once Dolphin's top-level CMakeLists has added every target,
# a deferred include adds wii_dump next to them, so it links Dolphin's own libraries without a change to Dolphin's tree.
# CMAKE_PROJECT_INCLUDE runs after every project() call (the externals have their own), so only the top one counts.
if(CMAKE_CURRENT_SOURCE_DIR STREQUAL CMAKE_SOURCE_DIR)
  include_guard(GLOBAL)
  # A deferred call reads its variables when it runs, so the path is written in now (and a deferred call may not
  # add a directory: the target file is included into Dolphin's top one).
  cmake_language(EVAL CODE
    "cmake_language(DEFER DIRECTORY [[${CMAKE_SOURCE_DIR}]] CALL include [[${CMAKE_CURRENT_LIST_DIR}/src/wii_dump.cmake]])")
endif()
