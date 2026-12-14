#pragma once

// The DS console's language in melonDS's firmware: both copies of its user settings (bits 0-2 of Settings, 0 Japanese ..
// 5 Spanish), their checksums redone. Set before SetupDirectBoot, which copies the user settings to 0x027FFC80: a game
// reads the language there or from the firmware chip itself, and Mystery Dungeon's European carts read the chip, so the
// RAM copy alone (pk_nds_core.cpp's applyLanguage) still started them in English (Discord, 1.7.1-beta.2; nds_dump with
// NDS_LANG, Explorers of Darkness (Europe)). Shared with native-capture/nds_dump, which checks it headless.

#include <NDS.h>
#include <SPI_Firmware.h>

inline void pk_nds_firmware_language(melonDS::NDS& nds, int language)
{
    if (language < 0 || language > 5) return;
    for (auto& user : nds.GetFirmware().GetUserData()) {
        user.Settings = (melonDS::u16) ((user.Settings & ~7u) | (unsigned) language);
        user.UpdateChecksum();
    }
}
