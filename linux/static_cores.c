/* The cores a POCKET_STATIC_CORES host has linked in (static_dl.h): mGBA's, which plays .gb, .gbc and .gba there, and
 * with POCKET_STATIC_DS a DS one for .nds (with POCKET_STATIC_DS_FALLBACK, the melonDS one again without its recompiler,
 * which the Switch's host starts when a start with the recompiler didn't get going; with POCKET_STATIC_DS_DSPERATE,
 * DSperate beside it, for DS CORE). Each core's object keeps only its entry points global, renamed pd_gbc_retro_* /
 * pd_ds_retro_* / pd_dsi_retro_* / pd_dsp_retro_* (libretro/core_object.cmake), so naming them here reaches nothing
 * else of it, and two cores' retro_init never meet. */
#define POCKET_STATIC_CORES 1
#include "static_dl.h"

#define PD_CORE_DECLARE(p)                                                                                              \
  extern void p##retro_init(void), p##retro_deinit(void), p##retro_api_version(void), p##retro_set_environment(void),  \
      p##retro_set_video_refresh(void), p##retro_set_audio_sample(void), p##retro_set_audio_sample_batch(void),        \
      p##retro_set_input_poll(void), p##retro_set_input_state(void), p##retro_set_controller_port_device(void),        \
      p##retro_get_system_info(void), p##retro_get_system_av_info(void), p##retro_load_game(void),                     \
      p##retro_unload_game(void), p##retro_run(void), p##retro_reset(void), p##retro_serialize_size(void),            \
      p##retro_serialize(void), p##retro_unserialize(void), p##retro_get_memory_data(void),                           \
      p##retro_get_memory_size(void), p##retro_cheat_reset(void), p##retro_cheat_set(void);
#define PD_SYM(p, n) {#n, (void *)p##n}
#define PD_CORE_TABLE(p)                                                                                                \
  {PD_SYM(p, retro_init), PD_SYM(p, retro_deinit), PD_SYM(p, retro_api_version), PD_SYM(p, retro_set_environment),    \
   PD_SYM(p, retro_set_video_refresh), PD_SYM(p, retro_set_audio_sample), PD_SYM(p, retro_set_audio_sample_batch),    \
   PD_SYM(p, retro_set_input_poll), PD_SYM(p, retro_set_input_state), PD_SYM(p, retro_set_controller_port_device),    \
   PD_SYM(p, retro_get_system_info), PD_SYM(p, retro_get_system_av_info), PD_SYM(p, retro_load_game),                 \
   PD_SYM(p, retro_unload_game), PD_SYM(p, retro_run), PD_SYM(p, retro_reset), PD_SYM(p, retro_serialize_size),       \
   PD_SYM(p, retro_serialize), PD_SYM(p, retro_unserialize), PD_SYM(p, retro_get_memory_data),                       \
   PD_SYM(p, retro_get_memory_size), PD_SYM(p, retro_cheat_reset), PD_SYM(p, retro_cheat_set), {NULL, NULL}}

PD_CORE_DECLARE(pd_gbc_)
static const struct pd_static_sym gbcSyms[] = PD_CORE_TABLE(pd_gbc_);
#ifdef POCKET_STATIC_DS
PD_CORE_DECLARE(pd_ds_)
static const struct pd_static_sym dsSyms[] = PD_CORE_TABLE(pd_ds_);
#endif
#ifdef POCKET_STATIC_DS_FALLBACK
PD_CORE_DECLARE(pd_dsi_)
static const struct pd_static_sym dsiSyms[] = PD_CORE_TABLE(pd_dsi_);
#endif
#ifdef POCKET_STATIC_DS_DSPERATE
PD_CORE_DECLARE(pd_dsp_)
static const struct pd_static_sym dspSyms[] = PD_CORE_TABLE(pd_dsp_);
#endif
const struct pd_static_core pd_static_cores[] = {
  {"pokedaisy_gbc_libretro.so", gbcSyms},
#ifdef POCKET_STATIC_DS
  {"pokedaisy_ds_libretro.so", dsSyms},
#endif
#ifdef POCKET_STATIC_DS_FALLBACK
  {"pokedaisy_ds_interp_libretro.so", dsiSyms},
#endif
#ifdef POCKET_STATIC_DS_DSPERATE
  {"pokedaisy_ds_dsperate_libretro.so", dspSyms},
#endif
  {NULL, NULL},
};
