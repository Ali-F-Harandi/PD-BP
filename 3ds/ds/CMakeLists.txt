# The DS spike's desktop bench (docs/plans/3ds-ds-games.md, A0): the same DSperate build and pd_dsbench.cpp the 3DS dev
# build links, as a command-line tool - it makes the states the console starts from and the frame hashes it's checked
# against. `make -C 3ds ds-bench-host`.
cmake_minimum_required(VERSION 3.18)
project(pd_dsbench C CXX)
set(CMAKE_CXX_STANDARD 17)
include("${CMAKE_CURRENT_SOURCE_DIR}/dsperate.cmake")
add_executable(pd_dsbench_host pd_dsbench_host.cpp pd_dsbench.cpp pd_ds_maps.c)
target_link_libraries(pd_dsbench_host dsperate_core)
