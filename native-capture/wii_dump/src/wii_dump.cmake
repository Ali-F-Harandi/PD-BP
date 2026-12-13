# Included into Dolphin's top-level CMakeLists by ../hook.cmake (CMAKE_PROJECT_INCLUDE), so its targets are in scope.
add_executable(wii_dump
  ${CMAKE_CURRENT_LIST_DIR}/wii_dump.cpp
  # Dolphin builds its input overrider for Android only; it's plain core code, and the app uses the same one.
  ${CMAKE_SOURCE_DIR}/Source/Core/InputCommon/ControllerInterface/Touch/InputOverrider.cpp
)
target_link_libraries(wii_dump PRIVATE core uicommon inputcommon videocommon)
if(APPLE)
  target_link_libraries(wii_dump PRIVATE ${APPKIT_LIBRARY} ${COREFOUNDATION_LIBRARY} ${IOK_LIBRARY})
endif()
# Dolphin sets its C++ standard in Source/, not at the top where this file is included.
set_target_properties(wii_dump PROPERTIES CXX_STANDARD 23 CXX_STANDARD_REQUIRED ON
  RUNTIME_OUTPUT_DIRECTORY ${CMAKE_BINARY_DIR}/Binaries)

# Dolphin finds its Sys folder (game settings, shaders) in an app bundle's Contents/Resources on macOS, else beside
# the binary. Without it no GameSettings/RPBE01.ini loads, and PBR draws its text with letters missing.
if(APPLE)
  set(_wii_dump_sys ${CMAKE_BINARY_DIR}/Binaries/Contents/Resources)
else()
  set(_wii_dump_sys ${CMAKE_BINARY_DIR}/Binaries)
endif()
add_custom_command(TARGET wii_dump POST_BUILD
  COMMAND ${CMAKE_COMMAND} -E make_directory ${_wii_dump_sys}
  COMMAND ${CMAKE_COMMAND} -E create_symlink ${CMAKE_SOURCE_DIR}/Data/Sys ${_wii_dump_sys}/Sys)
