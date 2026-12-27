// New versions on the 3DS (3ds/core/pd_update.h): the site's short list, the window over the game list, and the new file put in
// place. Plain HTTP from the download server: the console's own HTTPS is too old for the site, and nothing is installed that a
// signed list doesn't name by its size and SHA-256. Only while the library is up, on a thread of its own.
#pragma once

#include <stdbool.h>

#include "pd_canvas.h"

// Before the list opens the first time: [self] = argv[0], the .3dsx that runs (NULL or another = no way to swap it).
void update3ds_init(const char* self, const char* version);
// The library opened: looks once a run by itself. It closed (a game opens, the app ends): a download is cut short.
void update3ds_list_opened(void);
void update3ds_list_closed(void);

// Once a frame with the list up. [plain]: nothing over it. A line for the player goes into [notice]. True = draw again.
bool update3ds_tick(bool plain, char* notice, unsigned noticeLen);
bool update3ds_open(void);
bool update3ds_keys(int dx, bool a, bool b);
bool update3ds_touch(int x, int y);
void update3ds_draw(struct pd_canvas* c);

// SETTINGS' rows: VERSION pressed, and BETA UPDATES.
void update3ds_check(void);
bool update3ds_betas(void);
void update3ds_set_betas(bool on);
