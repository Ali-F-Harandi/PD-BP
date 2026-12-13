# The emulator core for iOS: pk_api (mGBA + the portable pk_*.c), pk_ra (rcheevos), and pk_nds (melonDS interpreter +
# the portable pk_nds*.cpp) built for one iOS slice. build_ios_core.sh runs it for the iPhone/iPad and the simulator and
# packs the result for Kotlin (cinterop) and Xcode (PkCore.xcframework).
cmake_minimum_required(VERSION 3.22.1)
project(pk_core_ios C CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(PK_NDS_ENABLE_JIT OFF)
set(PK_NDS_GL ON)
set(PK_NDS_MULTI_CORE OFF)
include("${CMAKE_CURRENT_SOURCE_DIR}/../src/commonMain/cpp/pk_api.cmake")
include("${CMAKE_CURRENT_SOURCE_DIR}/../src/commonMain/cpp/pk_ra.cmake")
include("${CMAKE_CURRENT_SOURCE_DIR}/../src/commonMain/cpp/pk_nds.cmake")
