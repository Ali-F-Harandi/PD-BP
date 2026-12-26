# POCKET_STATIC_CORES: the cores built as one object each (libretro/core_object.cmake) and linked into the host, the way
# the Switch's .nro has to (no dynamic loader there; docs/plans/switch-port.md). mGBA's (.gb / .gbc / .gba, entry points
# pd_gbc_retro_*) always, and with POCKET_STATIC_DS a DS one (.nds, pd_ds_retro_*: POCKET_STATIC_DS_CORE below). Each
# core is built as its own CMake project with this build's toolchain, as for every other host. Sets
# PD_STATIC_CORE_OBJECTS, the libraries they need (PD_STATIC_CORE_LIBS) and PD_STATIC_CORE_TARGETS.
include(ExternalProject)
set(PD_CORE_ARGS -DPD_CORE_OBJECT=ON -DCMAKE_BUILD_TYPE=${CMAKE_BUILD_TYPE} -DBUILD_TESTING=OFF)
if(CMAKE_TOOLCHAIN_FILE)
  list(APPEND PD_CORE_ARGS -DCMAKE_TOOLCHAIN_FILE=${CMAKE_TOOLCHAIN_FILE})
endif()
# Each core's build runs from inside this build's make. cmake --build there finds make's jobserver in MAKEFLAGS but not
# its pipe (make hands that only to recipes it knows run make) and stops with "write jobserver: Bad file descriptor"
# (CI's Ubuntu 22.04, GNU make 4.3), so each core builds on its own with the machine's cores, MAKEFLAGS dropped.
cmake_host_system_information(RESULT PD_CORE_JOBS QUERY NUMBER_OF_LOGICAL_CORES)
set(PD_CORE_BUILD ${CMAKE_COMMAND} -E env --unset=MAKEFLAGS --unset=MFLAGS --unset=MAKELEVEL ${CMAKE_COMMAND} --build)
set(PD_GBC_BIN ${CMAKE_BINARY_DIR}/static-core)
ExternalProject_Add(pd_static_core
  SOURCE_DIR ${CMAKE_CURRENT_LIST_DIR}/../libretro
  BINARY_DIR ${PD_GBC_BIN}
  CMAKE_ARGS ${PD_CORE_ARGS}
  BUILD_COMMAND ${PD_CORE_BUILD} ${PD_GBC_BIN} --target pokedaisy_gbc_core --parallel ${PD_CORE_JOBS}
  INSTALL_COMMAND ""
  BUILD_ALWAYS ON
  BUILD_BYPRODUCTS ${PD_GBC_BIN}/pokedaisy_gbc_core.o)
set(PD_STATIC_CORE_OBJECTS ${PD_GBC_BIN}/pokedaisy_gbc_core.o)
set(PD_STATIC_CORE_TARGETS pd_static_core)
set(PD_STATIC_CORE_LIBS)

option(POCKET_STATIC_DS "With POCKET_STATIC_CORES: link a DS core in too" OFF)
# Which: MELONDS (the app's own DS engine, windows/ds-core: EXPAND and the full companion, melonDS's recompiler where the
# host has one) or DSPERATE (linux/libretro-ds, without its recompiler: DSperate beside melonDS is
# POCKET_STATIC_DS_DSPERATE below).
set(POCKET_STATIC_DS_CORE MELONDS CACHE STRING "The linked-in DS core: MELONDS or DSPERATE")
if(POCKET_STATIC_DS)
  enable_language(CXX) # the DS core is C++: the host links the C++ runtime for it
  set(PD_DS_BIN ${CMAKE_BINARY_DIR}/static-ds)
  if(POCKET_STATIC_DS_CORE STREQUAL "DSPERATE")
    set(PD_DS_SOURCE ${CMAKE_CURRENT_LIST_DIR}/libretro-ds)
    set(PD_DS_ARGS -DDSPERATE_JIT=OFF)
  else()
    set(PD_DS_SOURCE ${CMAKE_CURRENT_LIST_DIR}/../windows/ds-core)
    set(PD_DS_ARGS)
    find_package(ZLIB REQUIRED) # the melonDS core reads compressed things with it; the host links it
    # Patch melonDS here, once: the recompiler's build and the fallback's configure side by side and would both patch
    # an unpatched checkout at the same moment (one of them then fails).
    set(MELONDS_DIR ${CMAKE_CURRENT_LIST_DIR}/../third_party/melonds)
    include(${CMAKE_CURRENT_LIST_DIR}/../third_party/patches/apply_melonds_patch.cmake)
  endif()
  ExternalProject_Add(pd_static_ds
    SOURCE_DIR ${PD_DS_SOURCE}
    BINARY_DIR ${PD_DS_BIN}
    CMAKE_ARGS ${PD_CORE_ARGS} ${PD_DS_ARGS}
    BUILD_COMMAND ${PD_CORE_BUILD} ${PD_DS_BIN} --target pokedaisy_ds_core --parallel ${PD_CORE_JOBS}
    INSTALL_COMMAND ""
    BUILD_ALWAYS ON
    BUILD_BYPRODUCTS ${PD_DS_BIN}/pokedaisy_ds_core.o)
  list(APPEND PD_STATIC_CORE_OBJECTS ${PD_DS_BIN}/pokedaisy_ds_core.o)
  # POCKET_STATIC_DS_FALLBACK (the Switch): the melonDS core a second time, without its recompiler, under its own name
  # (pokedaisy_ds_interp_libretro, entry points pd_dsi_retro_*). Nothing of the recompiler's memory code is in it, so it
  # runs where a start with the recompiler didn't get going (the host picks: linux/switch_host.c).
  option(POCKET_STATIC_DS_FALLBACK "With the melonDS DS core: link its build without the recompiler too" OFF)
  if(POCKET_STATIC_DS_FALLBACK AND NOT POCKET_STATIC_DS_CORE STREQUAL "DSPERATE")
    set(PD_DSI_BIN ${CMAKE_BINARY_DIR}/static-dsi)
    ExternalProject_Add(pd_static_dsi
      SOURCE_DIR ${PD_DS_SOURCE}
      BINARY_DIR ${PD_DSI_BIN}
      CMAKE_ARGS ${PD_CORE_ARGS} -DPD_DS_JIT=OFF -DPD_DS_OBJECT=pokedaisy_dsi_core -DPD_DS_PREFIX=pd_dsi_
      BUILD_COMMAND ${PD_CORE_BUILD} ${PD_DSI_BIN} --target pokedaisy_dsi_core --parallel ${PD_CORE_JOBS}
      INSTALL_COMMAND ""
      BUILD_ALWAYS ON
      BUILD_BYPRODUCTS ${PD_DSI_BIN}/pokedaisy_dsi_core.o)
    list(APPEND PD_STATIC_CORE_OBJECTS ${PD_DSI_BIN}/pokedaisy_dsi_core.o)
    list(APPEND PD_STATIC_CORE_TARGETS pd_static_dsi)
  endif()
  # POCKET_STATIC_DS_DSPERATE (the Switch): DSperate beside the melonDS core, under its own name
  # (pokedaisy_ds_dsperate_libretro, entry points pd_dsp_retro_*), for the host's DS CORE. On the Switch with its
  # recompiler (switch/dsperate); a PC's build interprets.
  option(POCKET_STATIC_DS_DSPERATE "With the melonDS DS core: link DSperate too, for DS CORE" OFF)
  if(POCKET_STATIC_DS_DSPERATE AND NOT POCKET_STATIC_DS_CORE STREQUAL "DSPERATE")
    set(PD_DSP_BIN ${CMAKE_BINARY_DIR}/static-dsp)
    set(PD_DSP_JIT OFF)
    if(NINTENDO_SWITCH)
      set(PD_DSP_JIT ON)
    endif()
    ExternalProject_Add(pd_static_dsp
      SOURCE_DIR ${CMAKE_CURRENT_LIST_DIR}/libretro-ds
      BINARY_DIR ${PD_DSP_BIN}
      CMAKE_ARGS ${PD_CORE_ARGS} -DDSPERATE_JIT=${PD_DSP_JIT} -DPD_DS_OBJECT=pokedaisy_dsp_core -DPD_DS_PREFIX=pd_dsp_
      BUILD_COMMAND ${PD_CORE_BUILD} ${PD_DSP_BIN} --target pokedaisy_dsp_core --parallel ${PD_CORE_JOBS}
      INSTALL_COMMAND ""
      BUILD_ALWAYS ON
      BUILD_BYPRODUCTS ${PD_DSP_BIN}/pokedaisy_dsp_core.o)
    list(APPEND PD_STATIC_CORE_OBJECTS ${PD_DSP_BIN}/pokedaisy_dsp_core.o)
    list(APPEND PD_STATIC_CORE_TARGETS pd_static_dsp)
  endif()
  if(NOT POCKET_STATIC_DS_CORE STREQUAL "DSPERATE")
    list(APPEND PD_STATIC_CORE_LIBS ZLIB::ZLIB)
  endif()
  list(APPEND PD_STATIC_CORE_TARGETS pd_static_ds)
endif()
