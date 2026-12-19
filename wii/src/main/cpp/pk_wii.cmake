# libpk_wii.so: our front end to Dolphin (pk_wii_jni.cpp), included into Dolphin's top-level CMakeLists by hook.cmake,
# so Dolphin's targets are in scope. Dolphin's own Android library (Source/Android/jni, `main`) isn't built: Gradle asks
# for pk_wii alone.
add_library(pk_wii SHARED "${CMAKE_CURRENT_LIST_DIR}/pk_wii_jni.cpp")
target_link_libraries(pk_wii PRIVATE core uicommon inputcommon videocommon audiocommon androidcommon android log)
target_include_directories(pk_wii PRIVATE "${CMAKE_SOURCE_DIR}/Source/Android")
# Dolphin sets its C++ standard in Source/, not at the top where this file is included.
set_target_properties(pk_wii PROPERTIES CXX_STANDARD 23 CXX_STANDARD_REQUIRED ON)
