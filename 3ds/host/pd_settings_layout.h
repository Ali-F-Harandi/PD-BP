// SETTINGS FILE on the 3DS and the PS Vita (the library's SETTINGS > APP): linux/settings_file.c over the console's own
// files, all in its PokeDaisy folder ("data/"): settings.ini (+ the Vita's vita.ini), each game's own settings and BUILT IN
// cheats (games/<crc>-settings.txt / -builtin.txt) and the .cheats files. Never states, saves, hunts, spoilers or the
// library's list. The bundles sit beside them as pokedaisy-settings-<date>.txt.
#ifndef PD_SETTINGS_LAYOUT_H
#define PD_SETTINGS_LAYOUT_H

#include "../../linux/settings_file.h"

static const struct pd_settings_file_folder PD_SF_FOLDERS[] = {
    { "data/games", "-settings.txt", true }, { "data/games", "-builtin.txt", false }, { "data/cheats", ".cheats", false },
    { NULL, NULL, false },
};
static const char* const PD_SF_FILES_3DS[] = { "data/settings.ini", NULL };
static const char* const PD_SF_FILES_VITA[] = { "data/settings.ini", "data/vita.ini", NULL };
static const struct pd_settings_file_layout PD_SF_3DS = { PD_SF_FILES_3DS, PD_SF_FOLDERS, NULL, NULL, NULL };
static const struct pd_settings_file_layout PD_SF_VITA = { PD_SF_FILES_VITA, PD_SF_FOLDERS, NULL, NULL, NULL };

#endif
