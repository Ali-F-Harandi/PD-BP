// The DS HUD drawn for the window (PD_ENV_GET_HUD_ROOM), shared by the two DS cores: hud_fit_window's pick over the box the top
// screen has, the full-detail parts where the 256x192 picture only had room for the mini ones. GPL-3.0.
#pragma once
extern "C" {
#include "../hud.h"
#include "../pd_env.h"
}

struct DsHudWindow {
  int px = 0;            // the window's pixels a HUD pixel gets; 0: the host can't say, the 256x192 picture as before
  int w = 256, h = 192;  // the HUD's canvas
  bool compact = false;
};

// environment: the core's (a callable taking a command and its data); x, y, w, h: the HUD's box on the core's canvas; right: how
// much of w its bottom row may use (a picture in picture's touch screen sits in that corner: the compact parts beside it).
template<class Env>
DsHudWindow ds_hud_window(Env&& environment, int x, int y, int w, int h, const pd_snapshot& party, const hud_state& state,
                          const pd_settings& settings, int right) {
  DsHudWindow out;
  pd_hud_room room{x, y, w, h, 0, 0};
  if (w <= 0 || h <= 0 || !environment(PD_ENV_GET_HUD_ROOM, &room) || room.out_w < 160 || room.out_h < 144) return out;
  struct Ask { const pd_snapshot* party; const hud_state* state; const pd_settings* settings; int right, w; } ask{&party, &state, &settings, right, w};
  const hud_fit fit = hud_fit_window(room.out_w, room.out_h, settings.hudSize, [](void* ctx, const hud_fit* f) {
    const Ask& a = *static_cast<const Ask*>(ctx);
    if (a.right < a.w && !f->compact) return true;
    hud_state s = *a.state;
    s.mini = false;
    s.compact = f->compact;
    return hud_ds_crowded(a.party, &s, a.settings, int(long(f->w) * a.right / a.w));
  }, &ask);
  out.px = fit.px;
  out.w = fit.w;
  out.h = fit.h;
  out.compact = fit.compact;
  return out;
}
