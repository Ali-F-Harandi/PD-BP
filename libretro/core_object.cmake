# pd_core_object(NAME PREFIX LIB...): a libretro core as one relocatable object for a host that links its cores in
# (the Switch's .nro: linux/static_cores.cmake), the static twin of a .so's version script. Its archives are linked the
# way the .so links them (only the members its retro_* entry points need, -u), then every global symbol but those (and
# the C++ standard library's, below) made local, then the entry points renamed PREFIXretro_*, so two cores (mGBA's and
# the DS one) can sit in one program. Each keeps its own mGBA / DSperate and its own copy of 3ds/core, as inside its
# .so; undefined symbols (the C / C++ runtime) stay. The C++ COMDAT groups are dissolved (--force-group-allocation): two
# cores built from the same sources (the Switch's two melonDS builds) would otherwise have the final link keep one
# core's copy of each inline function while the other's references point into its own copy, made local.
# Makes the target NAME and the object ${CMAKE_CURRENT_BINARY_DIR}/NAME.o.
function(pd_core_object name prefix)
  set(syms ${CMAKE_CURRENT_FUNCTION_LIST_DIR}/retro.syms)
  # A C++ core's instantiations of the standard library's templates (std::, __gnu_cxx::) stay global: they're the same
  # wherever they're made, and the C++ library's own objects may need the core's copy (libstdc++'s facet shims wanted
  # std::string's _M_construct<true> on the Switch, whose libstdc++.a doesn't carry it).
  # libnx's hooks (its exception handler and stack) stay global too, or libnx never sees them.
  set(shared ${CMAKE_CURRENT_FUNCTION_LIST_DIR}/core_object_shared.syms)
  file(STRINGS ${syms} entries)
  set(undef)
  set(renames "")
  foreach(e ${entries})
    list(APPEND undef -u ${e})
    string(APPEND renames "${e} ${prefix}${e}\n")
  endforeach()
  set(renameFile ${CMAKE_CURRENT_BINARY_DIR}/${name}.renames)
  file(WRITE ${renameFile} "${renames}")
  set(libs)
  foreach(lib ${ARGN})
    list(APPEND libs $<TARGET_FILE:${lib}>)
  endforeach()
  set(out ${CMAKE_CURRENT_BINARY_DIR}/${name}.o)
  add_custom_command(OUTPUT ${out}
    COMMAND ${CMAKE_LINKER} -r --force-group-allocation -o ${out}.all ${undef} --start-group ${libs} --end-group
    COMMAND ${CMAKE_OBJCOPY} --wildcard --keep-global-symbols=${syms} --keep-global-symbols=${shared} ${out}.all ${out}.kept
    COMMAND ${CMAKE_OBJCOPY} --redefine-syms=${renameFile} ${out}.kept ${out}
    DEPENDS ${ARGN} ${syms} ${shared} ${renameFile}
    VERBATIM)
  add_custom_target(${name} ALL DEPENDS ${out})
endfunction()
