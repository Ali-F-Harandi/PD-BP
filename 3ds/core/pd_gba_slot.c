// See pd_gba_slot.h.
#include "pd_gba_slot.h"

#include <stdlib.h>
#include <string.h>

bool pd_gba_slot_looks(const char* dsCode) {
    static const char* const GAMES[] = {"ADA", "APA", "CPU", "IPK", "IPG"};
    if (!dsCode || strlen(dsCode) != 4) return false;
    for (size_t i = 0; i < sizeof GAMES / sizeof *GAMES; i++)
        if (!strncmp(dsCode, GAMES[i], 3)) return true;
    return false;
}

// A code's last letter, the European English carts' P / O as the American ones' E.
static char language(const char* code) { return code[3] == 'P' || code[3] == 'O' ? 'E' : code[3]; }

bool pd_gba_slot_same_language(const char* dsCode, const char* gbaCode) {
    return dsCode && gbaCode && strlen(dsCode) == 4 && strlen(gbaCode) == 4 && language(dsCode) == language(gbaCode);
}

static bool sound(const uint8_t* bytes, size_t len, const struct pd_save_layout* f) {
    if (!bytes || !f || len < PD_GBA_SLOT_CHIP) return false;
    struct pd_save* s = calloc(1, sizeof *s);
    const bool ok = s && !pd_save_parse(s, bytes, len, f) && !pd_save_mismatch(s);
    free(s);
    return ok;
}

bool pd_gba_slot_chip(const uint8_t* file, size_t len, const struct pd_save_layout* f, uint8_t chip[PD_GBA_SLOT_CHIP]) {
    const bool ok = sound(file, len, f);
    if (ok) memcpy(chip, file, PD_GBA_SLOT_CHIP);
    else memset(chip, 0xFF, PD_GBA_SLOT_CHIP);
    return ok;
}

bool pd_gba_slot_updated(const uint8_t* file, size_t len, const struct pd_save_layout* f, const uint8_t* chip, size_t chipLen, uint8_t* out) {
    if (!chip || chipLen < PD_GBA_SLOT_CHIP || !sound(file, len, f)) return false;
    memcpy(out, file, len);
    memcpy(out, chip, PD_GBA_SLOT_CHIP);
    return sound(out, len, f);
}
