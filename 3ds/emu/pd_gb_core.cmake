# mGBA's Game Boy core with the app's speed-ups for a weak device, the submodule untouched: after add_subdirectory(mgba).
# pd_sm83.c runs the CPU (core.c's SM83Run); gb/audio.c and gb/renderers/software.c are built from copies whose sampling
# and tile loops give way to pd_gb_sound.inc and pd_gb_draw.inc. A text that isn't where it was fails the configure.
if(NOT PD_SM83_RUN)
    set(PD_SM83_RUN pd_sm83_run)
endif()
get_filename_component(PD_EMU_DIR "${CMAKE_CURRENT_LIST_DIR}" ABSOLUTE)
get_filename_component(PD_MGBA_SRC "${PD_EMU_DIR}/../../third_party/mgba/src" ABSOLUTE)

# pd_gb_copy(FILE INC FROM TO [FROM TO]...): FILE of mGBA's gb/ with each text replaced and INC after it, in the build folder.
function(pd_gb_copy file inc)
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${PD_MGBA_SRC}/gb/${file}")
    file(READ "${PD_MGBA_SRC}/gb/${file}" text)
    set(i 2)
    while(i LESS ARGC)
        math(EXPR j "${i} + 1")
        string(FIND "${text}" "${ARGV${i}}" at)
        if(at EQUAL -1)
            message(FATAL_ERROR "mGBA's gb/${file} moved: no \"${ARGV${i}}\" (3ds/emu/pd_gb_core.cmake)")
        endif()
        string(REPLACE "${ARGV${i}}" "${ARGV${j}}" text "${text}")
        math(EXPR i "${i} + 2")
    endwhile()
    get_filename_component(name "${file}" NAME)
    set(out "${CMAKE_CURRENT_BINARY_DIR}/pd_gb_${name}")
    file(WRITE "${out}.new" "${text}\n#include \"${PD_EMU_DIR}/${inc}\"\n")
    configure_file("${out}.new" "${out}" COPYONLY)
endfunction()
pd_gb_copy(audio.c pd_gb_sound.inc
    "\nvoid GBAudioSample(struct GBAudio* audio, int32_t timestamp) {"
    "\nstatic void mgbaAudioSample(struct GBAudio* audio, int32_t timestamp) {"
    "\nstatic void _sample(struct mTiming* timing, void* user, uint32_t cyclesLate) {\n\tstruct GBAudio* audio = user;\n\tGBAudioSample("
    "\nstatic void mgbaSample(struct mTiming* timing, void* user, uint32_t cyclesLate) {\n\tstruct GBAudio* audio = user;\n\tmgbaAudioSample(")
pd_gb_copy(renderers/software.c pd_gb_draw.inc
    "\nstatic void GBVideoSoftwareRendererDrawBackground(struct GBVideoSoftwareRenderer* renderer, uint8_t* maps, int startX, int endX, int sx, int sy, bool highlight) {"
    "\nstatic void mgbaDrawBackground(struct GBVideoSoftwareRenderer* renderer, uint8_t* maps, int startX, int endX, int sx, int sy, bool highlight) {"
    "\n\t\tfor (; x + 7 < (endX & ~7); x += 8) {\n\t\t\tif ((softwareRenderer->model"
    "\n\t\tx = pdGbColors(softwareRenderer, row, x, endX);\n\t\tfor (; x + 7 < (endX & ~7); x += 8) {\n\t\t\tif ((softwareRenderer->model"
    "\nstatic void GBVideoSoftwareRendererDrawRange("
    "\nstatic int pdGbColors(const struct GBVideoSoftwareRenderer* renderer, color_t* restrict out, int x, int endX);\nstatic void GBVideoSoftwareRendererDrawRange(")

get_target_property(pd_mgba_sources mgba SOURCES)
set(pd_mgba_own "")
foreach(source IN LISTS pd_mgba_sources)
    # gba/CMakeLists.txt lists gb/audio.c once more, as gba/../gb/audio.c: left in, the linker took that one and a Game Boy
    # game had no sound.
    if(source MATCHES "/gb/(audio|renderers/software)\\.c$")
        get_filename_component(name "${source}" NAME)
        set(source "${CMAKE_CURRENT_BINARY_DIR}/pd_gb_${name}")
        set(pd_mgba_has_${name} TRUE)
    endif()
    list(APPEND pd_mgba_own "${source}")
endforeach()
list(REMOVE_DUPLICATES pd_mgba_own)
if(NOT pd_mgba_has_audio.c OR NOT pd_mgba_has_software.c)
    message(FATAL_ERROR "mGBA's target has no gb/audio.c or gb/renderers/software.c (3ds/emu/pd_gb_core.cmake)")
endif()
set_target_properties(mgba PROPERTIES SOURCES "${pd_mgba_own}")
set_source_files_properties("${PD_MGBA_SRC}/gb/core.c" TARGET_DIRECTORY mgba PROPERTIES COMPILE_DEFINITIONS "SM83Run=${PD_SM83_RUN}")
set(PD_GB_GLUE "${PD_EMU_DIR}/pd_sm83.c" "${PD_EMU_DIR}/pd_gb_sound.c")
