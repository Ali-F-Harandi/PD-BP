#pragma once
// DS 60 FPS on DSperate (pk_nds_dsp_smooth.cpp): pk_nds_smooth.h's, with DSperate's console.

#include "pk_nds_smooth.h"

namespace ds { struct NDS; }

/** On or off for this console; off before it goes (null). Off forgets everything recorded. Emulator thread only. */
void pk_nds_dsp_smooth_set(ds::NDS* nds, bool on);

/** Round writing a savestate (true before, false after): it gets the game's own 3D picture, never an in-between one. */
void pk_nds_dsp_smooth_saving(bool on);

/** pk_nds_smooth_counts for DSperate's scenes. */
void pk_nds_dsp_smooth_counts(int out[PK_SMOOTH_COUNT]);
