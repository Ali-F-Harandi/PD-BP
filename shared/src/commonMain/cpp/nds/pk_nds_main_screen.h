// Which DS screen is the main picture of a game played on the lower one (pk_nds_plays_lower: Pokemon Conquest): that one,
// but for the films and titles it shows on the upper screen alone, the lower left black. Shared by the DS cores' glue.
#pragma once

#include "pk_nds_field.h"

struct PkNdsMainScreen {
    /** The DS screen (0 the upper, 1 the lower) that is the main picture of the next frame. */
    int screen(const PkNdsFieldGame* game) const { return pk_nds_plays_lower(game) && !upper ? 1 : 0; }

    /** After a drawn frame: [mainBlank] / [otherBlank] the two pictures handed out are one colour, [bits] the field read. */
    void after(const PkNdsFieldGame* game, int bits, bool mainBlank, bool otherBlank)
    {
        if (!pk_nds_plays_lower(game) || (bits & PK_NDS_FIELD_BATTLE)) {
            upper = false;
            frames = 0;
            return;
        }
        // DS RESOLUTION's copies come a frame or two late: after a change the pictures are the old way round for a moment.
        if (settle > 0) { settle--; return; }
        const bool lowerBlank = upper ? otherBlank : mainBlank, upperBlank = upper ? mainBlank : otherBlank;
        // A fade takes the two a moment apart: only a lower screen that stays black gives its place up, and has it back at once.
        const bool was = upper;
        if (!lowerBlank) upper = false;
        frames = lowerBlank && !upperBlank ? frames + 1 : 0;
        if (frames >= 20) upper = true;
        if (upper != was) settle = 4;
    }

private:
    bool upper = false;
    int frames = 0;
    int settle = 0;
};
