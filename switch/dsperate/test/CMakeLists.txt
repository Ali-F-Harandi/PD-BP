cmake_minimum_required(VERSION 3.18)
project(pokedaisy_dsperate_switch_test LANGUAGES C CXX)
# The Switch's DSperate recompiler checked on a PC (recompiler_test.cpp), from the repo root:
#   cmake -S switch/dsperate/test -B build/dsperate-switch-test -DCMAKE_BUILD_TYPE=Release
#   cmake --build build/dsperate-switch-test && build/dsperate-switch-test/recompiler_test GAME.nds 600
# Any .nds does (linux/dsperate/make_diagnostic.py makes one); ctest runs that one. With DS_JIT_STRICT=1 set the two must
# match in everything; without it the recompiler looks at the time once a block, so the sound's timing may differ.
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(ROOT ${CMAKE_CURRENT_SOURCE_DIR}/../../..)
set(LR ${ROOT}/third_party/dsperate-lr)
foreach(feature DSPERATE_SDL DSPERATE_HEADLESS DSPERATE_TESTS DSPERATE_CHEEVOS DSPERATE_NET DSPERATE_VULKAN DSPERATE_GLES
    DSPERATE_JIT)
  set(${feature} OFF CACHE BOOL "" FORCE)
endforeach()
add_subdirectory(${LR}/DSperate dsperate EXCLUDE_FROM_ALL)
set_property(TARGET dsperate_core PROPERTY INTERPROCEDURAL_OPTIMIZATION FALSE)
set(PD_DSP_SWITCH_TEST ON)
include(../dsperate_switch.cmake)
find_package(Threads REQUIRED)
add_executable(recompiler_test recompiler_test.cpp ${LR}/src/libretro.cpp)
target_include_directories(recompiler_test PRIVATE ${LR}/include)
target_link_libraries(recompiler_test PRIVATE dsperate_core Threads::Threads)
if(WIN32)
  set(PD_WIN_COMPAT ${ROOT}/windows/include)
  get_target_property(DS_CORE_SRC dsperate_core SOURCES)
  list(REMOVE_ITEM DS_CORE_SRC pc_sampler.cpp)
  set_property(TARGET dsperate_core PROPERTY SOURCES ${DS_CORE_SRC})
  foreach(target dsperate_core recompiler_test)
    target_include_directories(${target} PRIVATE ${PD_WIN_COMPAT})
    target_compile_options(${target} PRIVATE -include ${PD_WIN_COMPAT}/pd_win_compat_cxx.h)
  endforeach()
  target_link_options(recompiler_test PRIVATE -static)
endif()
find_package(Python3 COMPONENTS Interpreter REQUIRED)
enable_testing()
add_test(NAME diagnostic-nds COMMAND ${Python3_EXECUTABLE} ${ROOT}/linux/dsperate/make_diagnostic.py
  ${CMAKE_CURRENT_BINARY_DIR}/diagnostic.nds)
set_tests_properties(diagnostic-nds PROPERTIES FIXTURES_SETUP diagnostic)
add_test(NAME dsperate-switch-recompiler COMMAND recompiler_test ${CMAKE_CURRENT_BINARY_DIR}/diagnostic.nds 300)
set_tests_properties(dsperate-switch-recompiler PROPERTIES FIXTURES_REQUIRED diagnostic TIMEOUT 120
  ENVIRONMENT DS_JIT_STRICT=1)
