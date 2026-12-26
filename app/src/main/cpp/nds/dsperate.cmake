# DSperate (third_party/dsperate, GPL-3.0-or-later): the second Nintendo DS core, for devices too slow for melonDS
# (nds/pk_nds_dsp.cpp). Its core library only - src/core, through its own CMakeLists - never its frontends, Wi-Fi or
# RetroAchievements (we have our own). Its top-level CMakeLists is skipped on purpose: it turns LTO on for everything
# under it and picks the host from CMAKE_SYSTEM_PROCESSOR, which the NDK spells "armv7-a" (its ARMv7 check wants
# "armv7"), and it builds ARMv7 with -mfloat-abi=hard, which isn't Android's ABI (softfp). So the host is set here.
get_filename_component(DSPERATE_DIR "${CMAKE_CURRENT_LIST_DIR}/../../../../../third_party/dsperate" ABSOLUTE)

if(NOT EXISTS "${DSPERATE_DIR}/src/core/nds.h")
    message(FATAL_ERROR "DSperate submodule missing at ${DSPERATE_DIR} - run: git submodule update --init third_party/dsperate")
endif()

set(DSPERATE_JIT ON)
set(DSPERATE_NEON ON)
set(DSPERATE_HOST_AARCH64 OFF)
set(DSPERATE_HOST_ARM32 OFF)
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(DSPERATE_HOST_AARCH64 ON)
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    # Its ARMv7 recompiler: melonDS has no JIT on 32-bit ARM, which is why the 32-bit devices need this core.
    set(DSPERATE_HOST_ARM32 ON)
else()
    # x86_64 (the emulator): the interpreter, no NEON kernels.
    set(DSPERATE_JIT OFF)
    set(DSPERATE_NEON OFF)
endif()
# 3D is drawn on the CPU (its worker threads): the Vulkan / GLES rasters are built as the stubs that decline.
set(DSPERATE_VULKAN OFF CACHE BOOL "" FORCE)
set(DSPERATE_GLES OFF CACHE BOOL "" FORCE)

add_subdirectory("${DSPERATE_DIR}/src/core" "${CMAKE_CURRENT_BINARY_DIR}/dsperate" EXCLUDE_FROM_ALL)
set_target_properties(dsperate_core PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON CXX_EXTENSIONS OFF
    POSITION_INDEPENDENT_CODE ON INTERPROCEDURAL_OPTIMIZATION OFF)
# Its own build's flags (top-level CMakeLists): -O3, no stack protector / fortify in the pixel loops.
target_compile_options(dsperate_core PRIVATE -O3 -fno-stack-protector -U_FORTIFY_SOURCE -D_FORTIFY_SOURCE=0
    -Wno-unused-parameter)
if(DSPERATE_HOST_ARM32)
    # NEON + VFPv4 as DSperate pins them, but Android's softfp calling convention.
    target_compile_options(dsperate_core PRIVATE -mfpu=neon-vfpv4)
endif()

# DSperate is built with GCC upstream; the NDK's clang and bionic need a few things it doesn't. None of them is a change to
# the submodule (the Linux port builds it unmodified): the sources clang refuses are copied into the build directory with
# the fix, and a header forced into every file covers bionic (dsperate_android.h).
target_compile_options(dsperate_core PRIVATE "SHELL:-include \"${CMAKE_CURRENT_LIST_DIR}/dsperate_android.h\"")
# Replaces [from] with [to] in src/core/[rel] (each must be there: a moved line fails the build, not the fix), into a copy
# the library builds instead. Uses ARGVn directly so C++ semicolons inside quoted replacements aren't split as CMake lists.
function(dsperate_fix rel)
    set(out "${CMAKE_CURRENT_BINARY_DIR}/dsperate-android/${rel}")
    file(READ "${DSPERATE_DIR}/src/core/${rel}" text)
    math(EXPR last2 "${ARGC} - 2")
    foreach(i RANGE 1 ${last2} 2)
        math(EXPR j "${i} + 1")
        set(from "${ARGV${i}}")
        set(to "${ARGV${j}}")
        string(FIND "${text}" "${from}" at)
        if(at EQUAL -1)
            message(FATAL_ERROR "dsperate.cmake: '${from}' isn't in ${rel} any more - check the fix against the new DSperate")
        endif()
        string(REPLACE "${from}" "${to}" text "${text}")
    endforeach()
    file(WRITE "${out}.new" "${text}")
    file(COPY_FILE "${out}.new" "${out}" ONLY_IF_DIFFERENT)
    get_target_property(srcs dsperate_core SOURCES)
    list(TRANSFORM srcs REPLACE "^${rel}$" "${out}")
    set_target_properties(dsperate_core PROPERTIES SOURCES "${srcs}")
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${DSPERATE_DIR}/src/core/${rel}")
endfunction()

# Patched headers live under dsperate-android/core/ and precede third_party/dsperate/src on dsperate_core's PUBLIC include path.
target_include_directories(dsperate_core BEFORE PUBLIC "${CMAKE_CURRENT_BINARY_DIR}/dsperate-android")
function(dsperate_fix_header rel)
    set(out "${CMAKE_CURRENT_BINARY_DIR}/dsperate-android/core/${rel}")
    file(READ "${DSPERATE_DIR}/src/core/${rel}" text)
    math(EXPR last2 "${ARGC} - 2")
    foreach(i RANGE 1 ${last2} 2)
        math(EXPR j "${i} + 1")
        set(from "${ARGV${i}}")
        set(to "${ARGV${j}}")
        string(FIND "${text}" "${from}" at)
        if(at EQUAL -1)
            message(FATAL_ERROR "dsperate.cmake: '${from}' isn't in ${rel} any more - check the fix against the new DSperate")
        endif()
        string(REPLACE "${from}" "${to}" text "${text}")
    endforeach()
    file(WRITE "${out}.new" "${text}")
    file(COPY_FILE "${out}.new" "${out}" ONLY_IF_DIFFERENT)
    set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${DSPERATE_DIR}/src/core/${rel}")
endfunction()
# clang's arm_neon.h makes the intrinsics macros, where a braced vector's comma splits the arguments. And byte buffers
# read or written through a u16* / u32* (32-bit ARM faults on clang's aligned forms of those: dsperate_android.h's
# helpers). One call per file: each starts from the submodule's copy.
dsperate_fix(gpu/kernels_neon.cpp
    "uint32x2_t{c, cs}" "(uint32x2_t{c, cs})" "uint32x2_t{cd, c}" "(uint32x2_t{cd, c})"
    "vld1_dup_u16(reinterpret_cast<const u16*>(ctl))" "vdup_n_u16(pk_dsp_load16(ctl))"
    "*reinterpret_cast<const u32*>(w + i)" "pk_dsp_load32(w + i)"
    "vst1_lane_u32(reinterpret_cast<u32*>(pass + i), vreinterpret_u32_u8(v8), 0)"
    "pk_dsp_store32(pass + i, vget_lane_u32(vreinterpret_u32_u8(v8), 0))")
# EXPAND (pk_nds_dsp_wide.cpp): hooks on Gpu3D (polygon submit, box test retry, SWAP_BUFFERS, VBlank, sync_raster),
# Engine2D's line-191 register snapshot (Gpu::step_engine), and slice rendering on Renderer3D (custom vertex array + column clip).
dsperate_fix_header(gpu/gpu3d.h
    "u64 swap_count() const { return swaps_; }"
    "u64 swap_count() const { return swaps_; }
  void (*wide_submit_hook)(Gpu3D&, const Vertex* const*, int, bool, void*) = nullptr;
  void (*wide_swap_hook)(Gpu3D&, bool, void*) = nullptr;
  void (*wide_vblank_hook)(Gpu3D&, void*) = nullptr;
  bool (*wide_box_hook)(Gpu3D&, Vertex*, void*) = nullptr;
  void (*wide_sync_hook)(void*) = nullptr;
  void* wide_hook_user = nullptr;
  s32 pk_zoom = 0x1000;
  friend struct PkSmooth3D;
  void (*smooth_record_hook)(u8 cmd, const u32* params, u32 num, void*) = nullptr;
  void (*smooth_swap_hook)(Gpu3D&, void*) = nullptr;
  void (*smooth_vblank_hook)(Gpu3D&, void*) = nullptr;
  const Gpu3D* (*smooth_render_hook)(Gpu3D&, void*) = nullptr;
  void (*smooth_latch_hook)(Gpu3D&, void*) = nullptr;
  void* smooth_hook_user = nullptr;
  int clip_polygon_for_hook(Vertex* v, int nverts) const;
  const std::array<u32, 6>& viewport() const { return viewport_; }
  u32 cur_polygon_attr() const { return cur_polygon_attr_; }
  u32 texparam() const { return texparam_; }
  u32 texpal() const { return texpal_; }
  u32 zero_dot_w_limit() const { return zero_dot_w_limit_; }
  u32 flush_attr() const { return flush_attr_; }
  u32 clear_attr2() const { return clear_attr2_; }")
# DS 60 FPS (pk_nds_dsp_smooth.cpp): each geometry command as it runs, a scene's end at its SWAP_BUFFERS, VBlank, and line
# 215's render, which draws the engine the hook hands it instead (the next frame is then drawn whatever changed). Line 0,
# before the frame takes the renderer's picture: a capture armed since then gets the game's own scene (pk_redraw, over the
# in-between one: the last frame's lines may still be read from the other buffer).
# BATTLE ZOOM (pk_zoom, 4.12: 0x1000 = the game's own view): every vertex's and box test's clip x and y times it.
dsperate_fix(gpu/gpu3d.cpp
    "  for (int c = 0; c < 3; ++c) vt.col[c] = (vertex_color_[c] << 12) + 0xFFF;"
    "  if (pk_zoom != 0x1000) {
    vt.pos[0] = static_cast<s32>((static_cast<s64>(vt.pos[0]) * pk_zoom) >> 12);
    vt.pos[1] = static_cast<s32>((static_cast<s64>(vt.pos[1]) * pk_zoom) >> 12);
    vt.oc = outcode(vt.pos);
  }
  for (int c = 0; c < 3; ++c) vt.col[c] = (vertex_color_[c] << 12) + 0xFFF;"
    "void Gpu3D::submit_polygon() {"
    "int Gpu3D::clip_polygon_for_hook(Vertex* v, int nverts) const { return clip_polygon<true>(v, nverts, 0, cur_polygon_attr_ & (1 << 12)); }
void Gpu3D::submit_polygon() {"
    "if (oc_all) { last_strip_poly_ = nullptr; return; }"
    "if (oc_all && !wide_submit_hook) { last_strip_poly_ = nullptr; return; }"
    "if (oc_any == 0) emit_polygon_unclipped(src, nverts, clipstart, reused_idx, facing);"
    "if (wide_submit_hook) { wide_submit_hook(*this, vptr_, nverts, facing, wide_hook_user); if (oc_all) { last_strip_poly_ = nullptr; return; } }
  if (oc_any == 0) emit_polygon_unclipped(src, nverts, clipstart, reused_idx, facing);"
    "  static const int faces[6][4] = {{0, 1, 2, 3}, {4, 5, 6, 7}, {0, 3, 4, 5}, {1, 2, 7, 6}, {0, 1, 6, 5}, {2, 3, 4, 7}};
  for (const auto& f : faces) {
    Vertex face[10];
    for (int i = 0; i < 4; ++i) face[i] = cube[f[i]];
    if (clip_polygon<false>(face, 4, 0, cur_polygon_attr_ & (1 << 12)) > 0) { box_result_ = 1u << 1; return; }
  }"
    "  static const int faces[6][4] = {{0, 1, 2, 3}, {4, 5, 6, 7}, {0, 3, 4, 5}, {1, 2, 7, 6}, {0, 1, 6, 5}, {2, 3, 4, 7}};
  if (pk_zoom != 0x1000)
    for (auto& c : cube) {
      c.pos[0] = static_cast<s32>((static_cast<s64>(c.pos[0]) * pk_zoom) >> 12);
      c.pos[1] = static_cast<s32>((static_cast<s64>(c.pos[1]) * pk_zoom) >> 12);
    }
  bool wide_retried = false;
retest:
  for (const auto& f : faces) {
    Vertex face[10];
    for (int i = 0; i < 4; ++i) face[i] = cube[f[i]];
    if (clip_polygon<false>(face, 4, 0, cur_polygon_attr_ & (1 << 12)) > 0) { box_result_ = 1u << 1; return; }
  }
  if (!wide_retried && wide_box_hook && wide_box_hook(*this, cube, wide_hook_user)) { wide_retried = true; goto retest; }"
    "    exec_single(k, q + pi);"
    "    if (smooth_record_hook) smooth_record_hook(k, q + pi, CMD_PARAMS[k], smooth_hook_user);
    exec_single(k, q + pi);"
    "    num_vertices_ = num_polygons_ = num_opaque_ = 0;
    break;"
    "    num_vertices_ = num_polygons_ = num_opaque_ = 0;
    if (smooth_swap_hook) smooth_swap_hook(*this, smooth_hook_user);
    break;"
    "  renderer_.render(*this);"
    "  if (const Gpu3D* other = smooth_render_hook ? smooth_render_hook(*this, smooth_hook_user) : nullptr) {
    renderer_.render(*other);
    render_stale_ = true;
    return;
  }
  renderer_.render(*this);"
    "if (rendering_on_) finalise_list();"
    "if (wide_swap_hook) wide_swap_hook(*this, rendering_on_, wide_hook_user);
    if (rendering_on_) finalise_list();"
    "if (!geometry_on_) return;\n  drain_all();"
    "if (!geometry_on_) { if (wide_sync_hook) wide_sync_hook(wide_hook_user); if (smooth_vblank_hook) smooth_vblank_hook(*this, smooth_hook_user); return; }\n  drain_all();"
    "{ std::lock_guard<std::mutex> lk(bank_mu_); pending_bank_ = render_bank_; }"
    "{ std::lock_guard<std::mutex> lk(bank_mu_); pending_bank_ = render_bank_; }
  if (wide_vblank_hook) wide_vblank_hook(*this, wide_hook_user);
  if (smooth_vblank_hook) smooth_vblank_hook(*this, smooth_hook_user);"
    "void Gpu3D::sync_raster() { renderer_.sync_all(); }"
    "void Gpu3D::sync_raster() { if (wide_sync_hook) wide_sync_hook(wide_hook_user); renderer_.sync_all(); }")
dsperate_fix_header(gpu/gpu.h
    "Engine2D engine[2];"
    "Engine2D engine[2];
  u32 pk_capcnt() const { return capcnt_; }
  void (*wide_line191_hook)(const Engine2D&, void*) = nullptr;
  void* wide_line191_user = nullptr;")
dsperate_fix(gpu/gpu.cpp
    "if (capcnt_ & (1u << 31)) capture_on_ = true;"
    "if (capcnt_ & (1u << 31)) capture_on_ = true;
  if (nds_.gpu3d.smooth_latch_hook) nds_.gpu3d.smooth_latch_hook(nds_.gpu3d, nds_.gpu3d.smooth_hook_user);"
    "if (draw) { en.render_line(line); output_engine(e, line); }"
    "if (draw) { en.render_line(line); output_engine(e, line); }
  if (e == 0 && line == SCREEN_H - 1 && wide_line191_hook) wide_line191_hook(en, wide_line191_user);")
dsperate_fix_header(gpu/render3d.h
    "void render(const Gpu3D& gx);"
    "void render(const Gpu3D& gx);
  void pk_redraw(const Gpu3D& gx) { sync_all(); const u32 at = display_; display_ ^= 1; render(gx); display_ = at; }
  std::array<u32, 256 * 192>& pk_picture() { sync_all(); return out_[display_]; }
  void render_slice(const Vertex* verts, const Polygon* const* polys, u32 npoly,
                    const RenderState& rs, const VramMap& vm, u64 frame_id,
                    s32 col_min, s32 col_max, s32 y0, s32 y1, u32* dst);"
    "const Gpu3D* gx_ = nullptr;"
    "const Gpu3D* gx_ = nullptr;
  const Vertex* verts_ = nullptr;
  s32 col_min_ = 0, col_max_ = 256;
  inline const Vertex& vertex_at(u32 idx) const;")
# clang won't reinterpret_cast a const void* to a function pointer ("casts away qualifiers"); GCC does.
dsperate_fix(gpu/render3d.cpp
    "reinterpret_cast<GatherNFn>(sh.gather4)"
    "reinterpret_cast<GatherNFn>(const_cast<void*>(sh.gather4))"
    "gx_->vertex("
    "vertex_at("
    "void Renderer3D::reset() {"
    "inline const Vertex& Renderer3D::vertex_at(u32 idx) const { return verts_ ? verts_[idx] : gx_->vertex(idx); }
void Renderer3D::reset() {"
    "gx_ = &gx;\n  // Sum over workers"
    "gx_ = &gx; verts_ = nullptr; col_min_ = 0; col_max_ = 256;\n  // Sum over workers"
    "void Renderer3D::prepare_worker(const Gpu3D& gx, const Polygon* const* polys, u32 npoly, const std::vector<const u32*>* texels, const RenderState* rs) {\n  gx_ = &gx;"
    "void Renderer3D::prepare_worker(const Gpu3D& gx, const Polygon* const* polys, u32 npoly, const std::vector<const u32*>* texels, const RenderState* rs) {\n  gx_ = &gx; verts_ = nullptr; col_min_ = 0; col_max_ = 256;"
    "if (x < 0) x = 0;"
    "if (x < col_min_) x = col_min_;"
    "const s32 xa = x, xb = std::min(xend + 1, 256);"
    "const s32 xa = x, xb = std::min(xend + 1, col_max_);"
    "s32 xlimit = std::min({xstart + l_len, xend + 1, 256});\n  if (!l_fill) x = xlimit; else stencil_span(xlimit);"
    "s32 xlimit = std::min({xstart + l_len, xend + 1, col_max_});\n  if (!l_fill) x = std::max(x, xlimit); else stencil_span(xlimit);"
    "xlimit = std::min({xend - r_len + 1, xend + 1, 256});"
    "xlimit = std::min({xend - r_len + 1, xend + 1, col_max_});"
    "xlimit = std::min(xend + 1, 256);"
    "xlimit = std::min(xend + 1, col_max_);"
    "ls.xa = x; ls.xb = std::min(xend + 1, 256);"
    "ls.xa = x; ls.xb = std::min(xend + 1, col_max_);"
    "j.lim0 = std::min({ls.xstart + ls.l_len, ls.xend + 1, 256});"
    "j.lim0 = std::min({ls.xstart + ls.l_len, ls.xend + 1, col_max_});"
    "j.lim1 = std::min({ls.xend - ls.r_len + 1, ls.xend + 1, 256});"
    "j.lim1 = std::min({ls.xend - ls.r_len + 1, ls.xend + 1, col_max_});"
    "j.lim2 = std::min(ls.xend + 1, 256);"
    "j.lim2 = std::min(ls.xend + 1, col_max_);"
    "template void Renderer3D::sync_output<state::Reader>(state::Reader&);"
    "template void Renderer3D::sync_output<state::Reader>(state::Reader&);
void Renderer3D::render_slice(const Vertex* verts, const Polygon* const* polys, u32 npoly,
                              const RenderState& rs, const VramMap& vm, u64 frame_id,
                              s32 col_min, s32 col_max, s32 y0, s32 y1, u32* dst) {
  gx_ = nullptr;
  verts_ = verts;
  col_min_ = col_min;
  col_max_ = col_max;
  rs_frame_ = rs;
  rs_ = &rs_frame_;
  game_aa_ = aa_ && (rs_->dispcnt & (1u << 4));
  dispcnt_ = rs_->dispcnt & (aa_ ? ~0u : ~(1u << 4));
  expand_toon();
  vm_ = &vm;
  texv_ = &vm_->texture;
  palv_ = &vm_->texpal;
  texcache_.begin_frame(frame_id);
  list_polys_ = polys;
  list_count_ = npoly;
  poly_texels_.assign(npoly, nullptr);
  for (u32 i = 0; i < npoly; ++i) {
    const Polygon& p = *polys[i];
    if (p.degenerate) continue;
    Shade sh;
    if (texture_fields(sh, p)) {
      const TextureCache::Ref r = texcache_.lookup_ref(*vm_, sh.fmt, sh.base,
          static_cast<u32>(sh.width), static_cast<u32>(sh.height), sh.texpal, sh.alpha0);
      poly_texels_[i] = r.texels;
    }
  }
  texels_in_ = &poly_texels_;
  build_edges();
  if (y0 < y1 && col_min < col_max) render_band(y0, y1, dst, nullptr);
}")
# DSperate and melonDS both bundle tiny-AES-c, each its own build of it (DSperate's has an ARMv8 path): its copy is
# renamed in all of its sources so each core keeps its own.
foreach(sym AES_CBC_decrypt_buffer AES_CTR_next_keystream AES_CTR_xcrypt_buffer AES_ECB_encrypt AES_ctx_set_iv AES_force_software AES_init_ctx AES_init_ctx_iv )
    target_compile_definitions(dsperate_core PRIVATE "${sym}=pk_dsp_${sym}")
endforeach()
# DS CPU BOOST (Bus::set_clock9_shift(2) on a DS cart): DSperate can run the ARM9 at twice the DS's clock, but its
# scheduler turns the ARM9's cycles back into time only for a DSi. It does whenever the clock is raised here.
dsperate_fix_header(sched/scheduler.h
    "    if (!dsi_) return consumed9;"
    "    if (!dsi_ && !shift9_) return consumed9;")
dsperate_fix(sched/scheduler.cpp
    "running_rshift_ = dsi_ ? shift9_ + 1 : 0;"
    "running_rshift_ = dsi_ || shift9_ ? shift9_ + 1 : 0;")
