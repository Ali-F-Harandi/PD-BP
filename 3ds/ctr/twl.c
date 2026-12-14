#include "twl.h"

#include <3ds.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "../core/pd_tr.h"
#include "../core/pd_twl.h"
#include "host.h"

#define TWL_TID 0x0004800453524C41ULL
#define SETTINGS_INI "sdmc:/_nds/TWiLightMenu/settings.ini"
#define SETTINGS_NEW SETTINGS_INI ".new"
// The player's settings.ini as it was before PokeDaisy first changed it; written once, never over.
#define SETTINGS_BACKUP SETTINGS_INI ".pokedaisy-backup"
#define RESTORE_FILE "sdmc:/pokedaisy/twl_autorun_restore.txt"
#define RETURN_FILE "sdmc:/pokedaisy/twl_return.txt"
#define INI_MAX (64 * 1024)
#define RESTORE_MAX 4096

static char* read_all(const char* path, size_t* len) {
    FILE* f = fopen(path, "rb");
    if (!f) return NULL;
    char* buf = malloc(INI_MAX);
    if (!buf) {
        fclose(f);
        return NULL;
    }
    size_t n = fread(buf, 1, INI_MAX - 1, f);
    int tooBig = !feof(f);
    fclose(f);
    if (tooBig) {
        free(buf);
        return NULL;
    }
    buf[n] = 0;
    if (strlen(buf) != n) { // a NUL inside: the text edits would cut the file short
        free(buf);
        return NULL;
    }
    if (len) *len = n;
    return buf;
}

static bool write_all(const char* path, const char* text, size_t len) {
    FILE* f = fopen(path, "wb");
    if (!f) return false;
    bool ok = fwrite(text, 1, len, f) == len;
    return fclose(f) == 0 && ok;
}

static bool exists(const char* path) {
    FILE* f = fopen(path, "rb");
    if (f) fclose(f);
    return f != NULL;
}

// settings.ini replaced whole: written beside itself, read back, then put in place (the SD card's rename won't replace a
// file, so the old one goes first). Never left half written.
static bool write_ini(const char* text, size_t len) {
    if (!write_all(SETTINGS_NEW, text, len)) {
        remove(SETTINGS_NEW);
        return false;
    }
    size_t got = 0;
    char* back = read_all(SETTINGS_NEW, &got);
    bool same = back && got == len && !memcmp(back, text, len);
    free(back);
    if (!same) {
        remove(SETTINGS_NEW);
        return false;
    }
    remove(SETTINGS_INI);
    if (rename(SETTINGS_NEW, SETTINGS_INI)) {
        host_log("twl: settings.ini is in " SETTINGS_NEW " (rename failed)");
        return false;
    }
    return true;
}

void twl_restore(void) {
    // A write stopped between taking the old file away and putting the new one in place.
    if (!exists(SETTINGS_INI) && exists(SETTINGS_NEW)) rename(SETTINGS_NEW, SETTINGS_INI);
    char* saved = read_all(RESTORE_FILE, NULL);
    if (!saved) return;
    char* ini = read_all(SETTINGS_INI, NULL);
    char* out = malloc(INI_MAX + RESTORE_MAX);
    if (ini && out) {
        int n = pd_twl_restore_ini(ini, saved, out, INI_MAX + RESTORE_MAX);
        if (n >= 0 && write_ini(out, (size_t) n)) remove(RESTORE_FILE);
        else host_log("twl: couldn't put TWiLight Menu++'s settings back");
    } else if (!exists(SETTINGS_INI)) {
        remove(RESTORE_FILE); // TWiLight Menu++ is gone; one it can't read (too big) keeps the file for later
    }
    free(saved);
    free(ini);
    free(out);
}

void twl_remember(const char* key) {
    if (!key || !write_all(RETURN_FILE, key, strlen(key))) remove(RETURN_FILE);
}

bool twl_take_return(char* out, size_t len) {
    size_t n = 0;
    char* key = read_all(RETURN_FILE, &n);
    remove(RETURN_FILE);
    bool ok = key && n > 0 && n < len && !strchr(key, '\n');
    if (ok) memcpy(out, key, n + 1);
    free(key);
    return ok;
}

// The title's media type: NAND or SD, -1 = not installed.
static int title_media(void) {
    static const u8 MEDIA[] = { MEDIATYPE_NAND, MEDIATYPE_SD };
    u64 tid = TWL_TID;
    for (int i = 0; i < 2; i++) {
        AM_TitleEntry entry;
        if (R_SUCCEEDED(AM_GetTitleInfo(MEDIA[i], 1, &tid, &entry))) return MEDIA[i];
    }
    return -1;
}

bool twl_launch(const char* path, char* why, size_t whyLen) {
    char* ini = read_all(SETTINGS_INI, NULL);
    if (!ini) {
        snprintf(why, whyLen, "%s", pd_tr("DS games need TWiLight Menu++ installed."));
        return false;
    }
    char rom[600];
    char* out = malloc(INI_MAX + 1024);
    char* restore = malloc(RESTORE_MAX);
    if (!pd_twl_rom_path(path, rom, sizeof rom) || !out || !restore) {
        free(ini);
        free(out);
        free(restore);
        snprintf(why, whyLen, "%s", pd_tr("Can't start this game."));
        return false;
    }
    if (R_FAILED(amInit())) {
        free(ini);
        free(out);
        free(restore);
        snprintf(why, whyLen, "%s", pd_tr("Can't look for TWiLight Menu++."));
        return false;
    }
    int media = title_media();
    if (media < 0) {
        amExit();
        free(ini);
        free(out);
        free(restore);
        snprintf(why, whyLen, "%s", pd_tr("DS games need TWiLight Menu++ installed."));
        return false;
    }
    size_t iniLen = strlen(ini);
    int n = pd_twl_launch_ini(ini, rom, out, INI_MAX + 1024, restore, RESTORE_MAX);
    bool ok = n >= 0;
    // The player's file as it was, kept once beside it.
    if (ok && !exists(SETTINGS_BACKUP)) ok = write_all(SETTINGS_BACKUP, ini, iniLen);
    // The first change remembers every key it sets as it was, before settings.ini changes; a file left by an earlier
    // launch already has the player's values.
    if (ok && !exists(RESTORE_FILE)) ok = write_all(RESTORE_FILE, restore, strlen(restore));
    ok = ok && write_ini(out, (size_t) n);
    free(restore);
    if (!ok) {
        amExit();
        free(ini);
        free(out);
        snprintf(why, whyLen, "%s", pd_tr("Couldn't change TWiLight Menu++'s settings."));
        return false;
    }
    Result r = APT_PrepareToDoApplicationJump(0, TWL_TID, (u8) media);
    if (R_SUCCEEDED(r)) {
        u8 param[0x300] = { 0 }, hmac[0x20] = { 0 };
        r = APT_DoApplicationJump(param, sizeof param, hmac);
    }
    if (R_FAILED(r) && R_SUCCEEDED(nsInit())) {
        r = NS_RebootToTitle((u8) media, TWL_TID, 0);
        nsExit();
    }
    amExit();
    if (R_FAILED(r)) {
        host_log("twl: jump failed (%08lX)", (unsigned long) r);
        twl_restore();
        free(ini);
        free(out);
        snprintf(why, whyLen, "%s", pd_tr("Couldn't start TWiLight Menu++."));
        return false;
    }
    free(ini);
    free(out);
    return true;
}
