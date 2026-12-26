# DSperate's ARM64 recompiler as the Switch runs it, added to the dsperate_core target (built with DSPERATE_JIT OFF, whose
# sources have none of it): its files from DSperate, the few that differ on the console from checked copies
# (dsperate_switch.py), and the console's memory and threads (code_memory.cpp). The submodule stays untouched.
# PD_DSP_SWITCH_TEST ON: the same for a PC, its code run by test/a64_run.cpp.
set(PD_DSP_SWITCH ${CMAKE_CURRENT_LIST_DIR})
set(PD_DSP_SRC ${PD_DSP_SWITCH}/../../third_party/dsperate-lr/DSperate/src)
set(PD_DSP_COPIES ${CMAKE_CURRENT_BINARY_DIR}/dsperate-switch)
set(PD_DSP_TEST)
if(PD_DSP_SWITCH_TEST)
  set(PD_DSP_TEST --test)
endif()
find_package(Python3 COMPONENTS Interpreter REQUIRED)
execute_process(COMMAND ${Python3_EXECUTABLE} ${PD_DSP_SWITCH}/dsperate_switch.py ${PD_DSP_SRC} ${PD_DSP_COPIES}
  ${PD_DSP_TEST} RESULT_VARIABLE PD_DSP_FIX)
if(NOT PD_DSP_FIX EQUAL 0)
  message(FATAL_ERROR "switch/dsperate/dsperate_switch.py failed")
endif()
set(PD_DSP_JIT core/cpu/jit)
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${PD_DSP_SWITCH}/dsperate_switch.py
  ${PD_DSP_SRC}/core/profile.h ${PD_DSP_SRC}/core/host_cores.cpp ${PD_DSP_SRC}/${PD_DSP_JIT}/runtime.cpp
  ${PD_DSP_SRC}/${PD_DSP_JIT}/a64/emit.h
  ${PD_DSP_SRC}/${PD_DSP_JIT}/a64/convention.h ${PD_DSP_SRC}/${PD_DSP_JIT}/a64/stubs.cpp
  ${PD_DSP_SRC}/${PD_DSP_JIT}/a64/translate.cpp)
get_target_property(PD_DSP_SOURCES dsperate_core SOURCES)
list(TRANSFORM PD_DSP_SOURCES REPLACE "^host_cores\\.cpp$" "${PD_DSP_COPIES}/core/host_cores.cpp")
list(APPEND PD_DSP_SOURCES ${PD_DSP_COPIES}/${PD_DSP_JIT}/runtime.cpp ${PD_DSP_COPIES}/${PD_DSP_JIT}/a64/stubs.cpp
  ${PD_DSP_COPIES}/${PD_DSP_JIT}/a64/translate.cpp ${PD_DSP_SRC}/${PD_DSP_JIT}/bios_sha1.cpp)
if(PD_DSP_SWITCH_TEST)
  list(APPEND PD_DSP_SOURCES ${PD_DSP_SWITCH}/test/a64_run.cpp ${PD_DSP_SWITCH}/test/code_memory_pc.cpp)
  if(WIN32)
    list(TRANSFORM PD_DSP_SOURCES REPLACE "^(io/dsi_font|cheat/analog_db)\\.cpp$" "${PD_DSP_COPIES}/core/\\1.cpp")
    set_source_files_properties(${PD_DSP_COPIES}/core/io/dsi_font.cpp ${PD_DSP_COPIES}/core/cheat/analog_db.cpp
      TARGET_DIRECTORY dsperate_core PROPERTIES COMPILE_DEFINITIONS
      "DSPERATE_DSI_FONT_DIR=\"${PD_DSP_SRC}/core/io/dsi_font\";DSPERATE_ANALOG_DB_DIR=\"${PD_DSP_SRC}/core/cheat/analog_db\"")
  endif()
else()
  list(APPEND PD_DSP_SOURCES ${PD_DSP_SWITCH}/code_memory.cpp)
endif()
set_property(TARGET dsperate_core PROPERTY SOURCES ${PD_DSP_SOURCES})
target_include_directories(dsperate_core BEFORE PUBLIC ${PD_DSP_COPIES} ${PD_DSP_SWITCH})
target_compile_definitions(dsperate_core PUBLIC DSPERATE_JIT=1)
