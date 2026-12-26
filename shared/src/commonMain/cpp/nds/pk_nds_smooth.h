#pragma once
// DS 60 FPS: the DS games' 30 fps 3D shown at 60, an in-between scene from a halfway camera on every other frame
// (docs/plans/ds-60fps.md). melonDS's: hooks in its GPU3D (third_party/patches/melonds-pokedaisy.patch). DSperate's: pk_nds_dsp_smooth.h.

namespace melonDS { class NDS; }

/** On or off for this core. Off forgets everything recorded and puts the game's scene back. Emulator thread only. */
void pk_nds_smooth_set(melonDS::NDS* nds, bool on);

/** Counts since the last call, for nds_dump and the fps line: scenes, in-between scenes shown, then each reason one wasn't. */
enum PkNdsSmoothCount
{
    PK_SMOOTH_SCENES,
    PK_SMOOTH_SHOWN,
    PK_SMOOTH_NOT_LOCKED,
    PK_SMOOTH_CAPTURE,
    PK_SMOOTH_STREAM,
    PK_SMOOTH_SHARE,
    PK_SMOOTH_FAR,
    PK_SMOOTH_STILL,
    PK_SMOOTH_EMPTY,
    PK_SMOOTH_FULL,
    PK_SMOOTH_PAIRED,
    PK_SMOOTH_UNPAIRED,
    PK_SMOOTH_COUNT
};
void pk_nds_smooth_counts(int out[PK_SMOOTH_COUNT]);
