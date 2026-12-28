// LOOK AT A SAVE's page on the desktop hosts (the app's SaveViewPicker and the save editor's pages with nothing to change): a
// Brilliant Diamond or Shining Pearl save (pd_gen8_save.h) from a file the player picks, or found in a folder. A page of its own
// beside pd_library_saves.c's, like the Vault's (pd_library_vault.h), so nothing it reaches can write a save.
#ifndef PD_LIBRARY_VIEW_H
#define PD_LIBRARY_VIEW_H

#include <stdbool.h>

struct pd_canvas;
struct pd_library;

// The page that asks for a file. false = out of memory, or a host with no way to pick one.
bool lib_view_open(struct pd_library* l);
void lib_view_close(void);
void lib_view_keys(struct pd_library* l, unsigned down);
void lib_view_tap(struct pd_library* l, int hit);
void lib_view_wheel(int pixels);
// B is the page's (a save or a folder's list open); else it closes the page.
bool lib_view_busy(void);
void lib_view_draw(struct pd_library* l, struct pd_canvas* c);
void lib_view_draw_top(struct pd_library* l, struct pd_canvas* c);

#endif
