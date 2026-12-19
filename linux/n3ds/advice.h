// GPL-3.0. Whether a Pokemon should learn a move and in place of which, for a 3DS game's moves: MoveAdvice.kt's
// MoveAdvisor without its effects, which a 3DS cart's records don't give (keep in sync). Status moves stay unrated.
#pragma once
#include "cart.h"
#include "../dsperate/companion.h"

struct N3dsAdvice {
    enum Verdict { None, Learn, Replace, Skip } verdict = None;
    int forget = 0;
};
N3dsAdvice n3ds_advise(const N3dsCart& cart, const DsMon& mon, int move);
