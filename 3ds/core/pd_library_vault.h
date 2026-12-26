// THE VAULT's page on the desktop hosts (the app's VaultScreen, cut down to the save tools' panes): one game's save and the
// player's own boxes behind two tabs, and TAKEN OUT behind a third. Pokémon are ticked and moved by the games' own rules
// (pd_vault_moves.h); nothing is written until SAVE, which writes the Vault and the save together. A page of its own beside
// pd_library_saves.c's: the host draws its two panes and hands it the keys, the taps and the wheel.
#ifndef PD_LIBRARY_VAULT_H
#define PD_LIBRARY_VAULT_H

#include <stdbool.h>

struct pd_canvas;
struct pd_library;

// Opens the Vault (the host's vault_read) over the list of games to pick from. false = out of memory.
bool lib_vault_open(struct pd_library* l);
void lib_vault_close(void);
// Once a frame: the save read once LOADING has shown.
void lib_vault_tick(struct pd_library* l);
void lib_vault_keys(struct pd_library* l, unsigned down);
void lib_vault_tap(struct pd_library* l, int hit);
void lib_vault_wheel(struct pd_library* l, int pixels);
// B is the page's (a save open, a question); else it closes the page.
bool lib_vault_busy(void);
bool lib_vault_dialog(void);
bool lib_vault_unsaved(void);
// Closing over changes that aren't saved: the question (its YES sets l->quit).
void lib_vault_ask_quit(void);
void lib_vault_draw(struct pd_library* l, struct pd_canvas* c);
void lib_vault_draw_top(struct pd_library* l, struct pd_canvas* c);

#endif
