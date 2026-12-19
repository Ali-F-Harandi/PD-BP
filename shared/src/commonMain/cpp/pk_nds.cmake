# PokeDaisy's portable Nintendo DS core (shared/src/commonMain/cpp/nds/): vendored melonDS 1.1 + portable pk_nds*.cpp.
# Host CMakeLists.txt controls these options before including this file:
#   PK_NDS_ENABLE_JIT  (default OFF) — enable melonDS's JIT recompiler (ON on Android, OFF on iOS)
#   PK_NDS_GL          (default OFF) — enable melonDS OpenGL ES 3.2 renderer + pk_nds_gl hooks (ON on Android, OFF on iOS)
#   PK_NDS_MULTI_CORE  (default OFF) — dispatch between melonDS / DSperate / BananaDS (ON on Android, OFF on iOS)
#   PK_NDS_GL_DIR      (optional)    — include directory containing pk_nds_gl.h when PK_NDS_GL is ON
#
# Needs CMake 3.22.1+ (project(... C CXX) first). Leaves the targets `core` (melonDS) and `pk_nds`. GPL-3.0 (see NOTICE).

set(PK_NDS_DIR "${CMAKE_CURRENT_LIST_DIR}/nds")
get_filename_component(MELONDS_DIR "${CMAKE_CURRENT_LIST_DIR}/../../../../third_party/melonds" ABSOLUTE)

if(NOT EXISTS "${MELONDS_DIR}/src/NDS.h")
    message(FATAL_ERROR "melonDS submodule missing at ${MELONDS_DIR} — run: git submodule update --init third_party/melonds")
endif()

option(PK_NDS_ENABLE_JIT "Enable melonDS JIT recompiler" OFF)
option(PK_NDS_GL "Enable melonDS OpenGL ES 3.2 renderer and pk_nds_gl hooks" OFF)
option(PK_NDS_MULTI_CORE "Enable multi-core DS dispatch (melonDS / DSperate / BananaDS)" OFF)

set(BUILD_QT_SDL        OFF CACHE BOOL "" FORCE)
set(ENABLE_OGLRENDERER  OFF CACHE BOOL "" FORCE)
set(ENABLE_GDBSTUB      OFF CACHE BOOL "" FORCE)
set(ENABLE_LTO_RELEASE  OFF CACHE BOOL "" FORCE)
set(ENABLE_LTO          OFF CACHE BOOL "" FORCE)
if(PK_NDS_ENABLE_JIT)
    set(ENABLE_JIT ON CACHE BOOL "" FORCE)
else()
    set(ENABLE_JIT OFF CACHE BOOL "" FORCE)
endif()

include("${MELONDS_DIR}/../patches/apply_melonds_patch.cmake")
add_subdirectory("${MELONDS_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/melonds" EXCLUDE_FROM_ALL)

if(PK_NDS_GL)
    target_sources(core PRIVATE
        "${MELONDS_DIR}/src/GPU_OpenGL.cpp"
        "${MELONDS_DIR}/src/GPU3D_OpenGL.cpp"
        "${MELONDS_DIR}/src/OpenGLSupport.cpp")
    target_compile_definitions(core PUBLIC OGLRENDERER_ENABLED MELONDS_GLES "MELONDS_GL_HEADER=<GLES3/gl32.h>")
    if(PK_NDS_ANGLE_INCLUDE)
        target_include_directories(core PUBLIC "${PK_NDS_ANGLE_INCLUDE}")
    endif()
    if(ANDROID)
        target_link_libraries(core PUBLIC GLESv3 EGL)
    endif()
endif()

set(PK_NDS_SOURCES
    pk_nds.cpp
    pk_nds_core.cpp
    pk_nds_platform.cpp
    pk_nds_field.cpp
    pk_nds_field_gpu.cpp
    pk_nds_call.cpp
    pk_nds_call_melonds.cpp
    pk_nds_wide.cpp
    pk_nds_smooth.cpp
    pk_nds_music.cpp)
if(PK_NDS_GL)
    list(APPEND PK_NDS_SOURCES pk_nds_gl.cpp)
endif()
list(TRANSFORM PK_NDS_SOURCES PREPEND "${PK_NDS_DIR}/")

add_library(pk_nds STATIC ${PK_NDS_SOURCES})
set_target_properties(pk_nds PROPERTIES
    CXX_STANDARD 17
    CXX_STANDARD_REQUIRED ON
    POSITION_INDEPENDENT_CODE ON)
target_include_directories(pk_nds PUBLIC "${PK_NDS_DIR}")
target_link_libraries(pk_nds PUBLIC core)

if(CMAKE_SYSTEM_PROCESSOR MATCHES "aarch64|arm64" OR CMAKE_OSX_ARCHITECTURES MATCHES "arm64")
    target_compile_definitions(pk_nds PRIVATE ARCHITECTURE_ARM64=1)
endif()

if(PK_NDS_GL)
    target_compile_definitions(pk_nds PUBLIC PK_NDS_GL=1)
    if(PK_NDS_GL_DIR)
        target_include_directories(pk_nds PRIVATE "${PK_NDS_GL_DIR}")
    endif()
endif()

if(PK_NDS_MULTI_CORE)
    target_compile_definitions(pk_nds PUBLIC PK_NDS_MULTI_CORE=1)
endif()

if(ANDROID)
    target_link_libraries(pk_nds PUBLIC z log)
elseif(IOS)
    target_link_libraries(pk_nds PUBLIC z)
else()
    find_package(ZLIB REQUIRED)
    target_link_libraries(pk_nds PUBLIC ZLIB::ZLIB)
endif()

if(TARGET pk_api)
    target_compile_definitions(pk_api PUBLIC PK_NDS_ENABLED=1)
    target_link_libraries(pk_api PUBLIC pk_nds)
endif()
