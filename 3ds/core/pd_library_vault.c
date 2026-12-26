// THE VAULT's page: pd_library_vault.h.
#include "pd_library_vault.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

#include "pd_game.h"
#include "pd_icon.h"
#include "pd_library_internal.h"
#include "pd_library_saves_ds.h"
#include "pd_library_saves_gb.h"
#include "pd_sha1.h"
#include "pd_tr.h"
#include "pd_ui.h"
#include "pd_vault_moves.h"

enum stage { V_SHUT, V_PICK, V_LOADING, V_OPEN };
enum tab { V_GAME, V_VAULT, V_OUT, V_TABS };
enum dialog { V_NONE, V_MESSAGE, V_CONFIRM };
enum confirm_of { C_SAVE, C_LEAVE, C_QUIT, C_UNDO, C_RELEASE, C_PUT_BACK, C_NEW };
#define V_ICONS 128
#define V_ROW 34
#define V_READ_MAX (0x80000 + 0x1000) // a save and an emulator's footer after it (kept as it is)
#define V_PLACES (PD_SAVE_PARTY + 24 * PD_SAVE_BOX_SLOTS)
#define V_BUTTONS 4

struct cart_from { const struct pd_library_host* host; char file[512]; };

// One save read: a GBA game's, a DS one's or a Game Boy one's, with what the rules ask of its game.
struct open_save {
    struct pd_save gba;
    struct pd_ds_save ds;
    struct pd_ds_cart* cart;
    struct pd_gbs gb;
    struct pd_gbs_cart* gbCart;
    uint8_t* gbRom; // the game's own party pictures come out of it
    struct cart_from from;
    struct pd_vault_side side;
    uint8_t* bytes; // as read or last written: what UNDO ALL goes back to
    size_t len;
    bool open;
};

struct page {
    int stage, tab, loadingFrames, picked;
    struct lib_list pick;
    // The Vault: as last written, as it is here.
    enum pd_library_vault how;
    char where[300];
    uint8_t* saved;
    size_t savedLen;
    struct pd_vault* vault;
    bool vaultChanged;
    // The game's save, and a second one read to look for a Pokémon in.
    struct open_save game, other;
    int gameIndex; // in the library, -1 = the Vault alone
    struct pd_game names;
    bool icons; // names has its ROM
    struct cart_from iconFrom;
    struct pd_ds_cart* iconCart; // a DS game's of the library, for the icons the open game has none of
    int gameBox, vaultBox, cursor, button; // gameBox -1: the party
    bool ticked[V_PLACES], kept[PD_VAULT_BOXES_MAX * PD_VAULT_BOX];
    int outRow, outScroll;
    bool outFollow;
    int dialog, confirmOf, confirmArg;
    char title[40], text[640], note[360];
    const char *yes, *no;
    // What the cursor is on, read once (a DS game's reads its cart).
    int lookAt, lookOf, revision;
    bool lookHas;
    struct pd_vault_look look;
    int iconNext;
    struct { int key; bool ok; uint32_t px[32 * 32]; } iconCache[V_ICONS];
};
static struct page* P;

static bool vault_game(const struct pd_library* l, const struct pd_library_game* g) {
    return lib_saves_editable(l, g);
}

static void message(const char* title, const char* text) {
    P->dialog = V_MESSAGE;
    snprintf(P->title, sizeof P->title, "%s", title);
    snprintf(P->text, sizeof P->text, "%s", text ? pd_tr(text) : "");
}

static void confirm(int of, int arg, const char* title, const char* text, const char* yes) {
    message(title, text);
    P->dialog = V_CONFIRM;
    P->confirmOf = of;
    P->confirmArg = arg;
    P->yes = yes;
    P->no = "CANCEL";
}

static const char* today(void) {
    static char day[16];
    time_t now = time(NULL);
    struct tm* t = localtime(&now);
    if (!t || !strftime(day, sizeof day, "%Y-%m-%d", t)) snprintf(day, sizeof day, "2000-01-01");
    return day;
}

// --- a save read ---

static size_t cart_read(void* ctx, uint32_t off, void* buf, size_t len) {
    const struct cart_from* f = ctx;
    long n = f->host->read_rom(f->host->ctx, f->file, (long) off, buf, (long) len);
    return n < 0 ? 0 : (size_t) n;
}

static void save_close(struct open_save* o) {
    pd_ds_close(&o->ds);
    pd_ds_cart_close(o->cart);
    free(o->gbCart);
    free(o->gbRom);
    free(o->bytes);
    memset(o, 0, sizeof *o);
}

// A Game Boy cart's tables, which its save can't be read without; NULL = open.
static const char* gb_cart_open(struct open_save* o, const struct pd_library_host* h, const char* file) {
    const size_t max = 2 * 1024 * 1024;
    o->gbRom = h->read_rom ? malloc(max) : NULL;
    o->gbCart = malloc(sizeof *o->gbCart);
    if (!o->gbRom || !o->gbCart) return "This game's ROM can't be read.";
    const long n = h->read_rom(h->ctx, file, 0, o->gbRom, (long) max);
    char sha1[41] = "";
    struct pd_sha1 sha;
    pd_sha1_init(&sha);
    if (n > 0) pd_sha1_update(&sha, o->gbRom, (size_t) n);
    pd_sha1_hex(&sha, sha1);
    if (n <= 0 || !pd_gbs_cart_read(o->gbCart, sha1, o->gbRom, (size_t) n)) return "It isn't a save the Vault reads.";
    o->gbCart->names.rom = o->gbRom;
    o->gbCart->names.romSize = (size_t) n;
    return NULL;
}

// [o]'s save as [bytes] has it (its own copy, or what was just written).
static const char* save_parse(struct open_save* o, const struct pd_library_game* g) {
    if (g->console == PD_CONSOLE_DS) {
        pd_ds_close(&o->ds);
        if (pd_ds_open(&o->ds, o->bytes, o->len)) return "It isn't a save the Vault reads.";
        o->side.ds = &o->ds;
        o->side.cart = o->cart;
    } else if (o->gbCart) {
        const char* why = pd_gbs_parse(&o->gb, o->gbCart, o->bytes, o->len);
        if (why) return why;
        o->side.gb = &o->gb;
    } else {
        const char* why = pd_save_parse(&o->gba, o->bytes, o->len, pd_save_layout_for(g->code));
        if (!why) why = pd_save_mismatch(&o->gba);
        if (why) return why;
        o->side.gba = &o->gba;
        o->side.names = &P->names;
    }
    return pd_vault_side_read(&o->side, g->title, g->code, "") ? NULL : "It isn't a save the Vault reads.";
}

// [cart]: a DS game's cart too (its names, its items' pockets), which is a few reads more.
static const char* save_open(struct pd_library* l, struct open_save* o, int game, bool cart) {
    const struct pd_library_host* h = l->host;
    const struct pd_library_game* g = &l->games[game];
    save_close(o);
    o->bytes = malloc(V_READ_MAX);
    if (!o->bytes) return "Out of memory.";
    long n = h->read_save(h->ctx, g->file, o->bytes, V_READ_MAX);
    if (n <= 0) return "This game has no save yet.";
    o->len = (size_t) n;
    if (cart && g->console == PD_CONSOLE_DS) {
        o->from.host = h;
        snprintf(o->from.file, sizeof o->from.file, "%s", g->file);
        o->cart = pd_ds_cart_open(cart_read, &o->from, g->code);
        // Without it an item can't go back to its pocket, nor a Pokémon know its own level.
        if (!o->cart) return "This game's ROM can't be read.";
    }
    const char* why = lib_gbed_game(g) ? gb_cart_open(o, h, g->file) : NULL;
    if (!why) why = save_parse(o, g);
    o->open = !why;
    return why;
}

static bool save_changed(const struct open_save* o) {
    return o->open && (o->side.gb ? pd_gbs_changed(&o->gb) : o->side.ds ? o->ds.dirty : pd_save_changed(&o->gba));
}

static bool unsaved(void) { return P && (P->vaultChanged || save_changed(&P->game)); }

static void untick(void) {
    memset(P->ticked, 0, sizeof P->ticked);
    memset(P->kept, 0, sizeof P->kept);
}

static void changed_here(void) {
    P->revision++;
    P->note[0] = 0;
}

// The Vault and the save as they were last written.
static bool undo_all(struct pd_library* l) {
    struct pd_vault* v = NULL;
    if (pd_vault_parse(P->saved, P->savedLen, &v) != PD_VAULT_OK) return false;
    pd_vault_free(P->vault);
    P->vault = v;
    P->vaultChanged = false;
    if (P->game.open) {
        if (save_parse(&P->game, &l->games[P->gameIndex])) return false;
        pd_vault_saw(P->vault, &P->game.side.src);
    }
    untick();
    changed_here();
    return true;
}

// --- the Vault opened ---

static void shut_text(void) {
    const char* say = P->how == PD_LIBRARY_VAULT_MISSING ? "Your Vault isn't in PokeDaisy's folder any more: {0}. If you moved it, put it back and try again."
                    : P->how == PD_LIBRARY_VAULT_NEWER   ? "This Vault was written by a newer PokeDaisy. Update the app to open it. Nothing in it is changed."
                    : P->how == PD_LIBRARY_VAULT_DAMAGED ? "The Vault's file can't be read, and neither can any of its copies: {0}. The app leaves them as they are."
                                                         : "The app can't open the Vault's folder: {0}.";
    PD_TRF1(P->text, say, P->where);
}

static void read_vault(struct pd_library* l, bool startOver) {
    const struct pd_library_host* h = l->host;
    free(P->saved);
    P->saved = NULL;
    pd_vault_free(P->vault);
    P->vault = NULL;
    P->how = h && h->vault_read ? h->vault_read(h->ctx, startOver, &P->saved, &P->savedLen, P->where, sizeof P->where) : PD_LIBRARY_VAULT_NO_ACCESS;
    if (P->how <= PD_LIBRARY_VAULT_RESTORED && pd_vault_parse(P->saved, P->savedLen, &P->vault) != PD_VAULT_OK) P->how = PD_LIBRARY_VAULT_NO_ACCESS;
    P->stage = P->how <= PD_LIBRARY_VAULT_RESTORED ? V_PICK : V_SHUT;
    if (P->stage == V_SHUT) shut_text();
    else if (P->how == PD_LIBRARY_VAULT_RESTORED) message("VAULT", "The Vault's file was damaged or gone, so this is its newest copy");
}

static void fill_pick(struct pd_library* l) {
    P->pick.count = 0;
    for (int i = 0; i < l->list.count; i++) {
        const struct pd_library_game* g = &l->games[l->list.items[i]];
        if (!vault_game(l, g)) continue;
        if (l->host->has_save && !l->host->has_save(l->host->ctx, g->file)) continue;
        P->pick.items[P->pick.count++] = l->list.items[i];
    }
    if (P->pick.selected >= P->pick.count) P->pick.selected = 0;
}

bool lib_vault_open(struct pd_library* l) {
    lib_vault_close();
    P = calloc(1, sizeof *P);
    if (!P) return false;
    P->gameIndex = -1;
    P->button = -1;
    P->lookAt = PD_AT_NONE;
    for (int i = 0; i < V_ICONS; i++) P->iconCache[i].key = -1;
    fill_pick(l);
    read_vault(l, false);
    return true;
}

void lib_vault_close(void) {
    if (!P) return;
    save_close(&P->game);
    save_close(&P->other);
    pd_ds_cart_close(P->iconCart);
    pd_vault_free(P->vault);
    free(P->saved);
    free(P);
    P = NULL;
}

// A DS game of the library for the icons: a Gen 5 one has them all.
static void open_icons(struct pd_library* l) {
    int best = -1;
    for (int i = 0; i < P->pick.count; i++) {
        const struct pd_library_game* g = &l->games[P->pick.items[i]];
        if (g->console != PD_CONSOLE_DS) continue;
        if (best < 0 || (!strncmp(g->code, "IR", 2) && strncmp(l->games[best].code, "IR", 2))) best = P->pick.items[i];
    }
    if (P->iconCart || best < 0) return;
    P->iconFrom.host = l->host;
    snprintf(P->iconFrom.file, sizeof P->iconFrom.file, "%s", l->games[best].file);
    P->iconCart = pd_ds_cart_open(cart_read, &P->iconFrom, l->games[best].code);
}

static void load_names(struct pd_library* l, int game) {
    const struct pd_library_host* h = l->host;
    const struct pd_library_game* g = &l->games[game];
    uint8_t header[0xC0] = { 0 };
    if (h->read_rom) h->read_rom(h->ctx, g->file, 0, header, sizeof header);
    size_t size = 0;
    const uint8_t* rom = h->load_rom ? h->load_rom(h->ctx, g->file, &size) : NULL;
    memset(&P->names, 0, sizeof P->names);
    pd_game_detect(&P->names, rom ? rom : header, rom ? size : (size_t) g->size);
    P->names.rom = rom;
    P->names.romSize = rom ? size : 0;
    P->icons = rom != NULL;
}

static void pick_game(int game) {
    P->picked = game;
    P->stage = V_LOADING;
    P->loadingFrames = 0;
}

void lib_vault_tick(struct pd_library* l) {
    if (!P || P->stage != V_LOADING || ++P->loadingFrames < 2) return;
    l->dirty = true;
    const int game = P->picked;
    P->icons = false;
    for (int i = 0; i < V_ICONS; i++) P->iconCache[i].key = -1;
    open_icons(l);
    save_close(&P->game);
    P->gameIndex = -1;
    if (game >= 0) {
        if (l->games[game].console == PD_CONSOLE_GBA) load_names(l, game);
        const char* why = save_open(l, &P->game, game, true);
        if (why) {
            save_close(&P->game);
            P->stage = V_PICK;
            message("CAN'T OPEN IT", why);
            return;
        }
        P->gameIndex = game;
        pd_vault_saw(P->vault, &P->game.side.src);
        P->gameBox = P->game.side.gb ? pd_gbs_current_box(&P->game.gb) : P->game.side.ds ? pd_ds_current_box(&P->game.ds) : pd_save_current_box(&P->game.gba);
    }
    P->stage = V_OPEN;
    P->tab = game >= 0 ? V_GAME : V_VAULT;
    P->cursor = 0;
    P->button = -1;
    P->outRow = P->outScroll = 0;
    untick();
    changed_here();
}

// --- where the cursor is ---

static int game_boxes(void) { return pd_vault_side_boxes(&P->game.side); }
static bool party_shown(void) { return P->tab == V_GAME && P->gameBox < 0; }
static bool gb_box(void) { return P->tab == V_GAME && P->gameBox >= 0 && P->game.side.gb; } // 20 places, not 30
static int cols(void) { return party_shown() ? 2 : gb_box() ? 5 : 6; }
static int rows(void) { return party_shown() ? 3 : gb_box() ? 4 : 5; }
static int place_of(int slot) {
    if (P->tab == V_VAULT) return P->vaultBox * PD_VAULT_BOX + slot;
    return P->gameBox < 0 ? PD_AT_PARTY(slot) : PD_AT_BOX(P->gameBox, slot);
}
static int tick_index(int at) { return PD_AT_IS_PARTY(at) ? PD_AT_PARTY_INDEX(at) : PD_SAVE_PARTY + at; }
static int tick_at(int i) { return i < PD_SAVE_PARTY ? PD_AT_PARTY(i) : i - PD_SAVE_PARTY; }
static bool* tick_of(int at) { return P->tab == V_VAULT ? &P->kept[at] : &P->ticked[tick_index(at)]; }

// Enough of the Pokémon at [at] in the save to draw it in its box.
static bool brief(int at, int* national, bool* egg) {
    if (P->game.side.gb) {
        struct pd_gbm m;
        if (!pd_gbs_mon(&P->game.gb, at, &m)) return false;
        *national = pd_gbm_species(P->game.gbCart, &m);
        *egg = pd_gbm_egg(P->game.gbCart, &m);
        return true;
    }
    if (P->game.side.ds) {
        struct pd_ds_mon m;
        const struct pd_ds_save* s = &P->game.ds;
        if (PD_AT_IS_PARTY(at)) {
            if (PD_AT_PARTY_INDEX(at) >= pd_ds_party_count(s) || !pd_ds_party_mon(s, PD_AT_PARTY_INDEX(at), &m)) return false;
        } else if (!pd_ds_box_mon(s, at / PD_SAVE_BOX_SLOTS, at % PD_SAVE_BOX_SLOTS, &m)) return false;
        if (m.empty) return false;
        *national = m.species;
        *egg = m.egg || m.badEgg;
        return true;
    }
    struct pd_box_mon m;
    if (PD_AT_IS_PARTY(at) && PD_AT_PARTY_INDEX(at) >= pd_save_party_count(&P->game.gba)) return false;
    if (!pd_save_record_at(&P->game.gba, at, &m) || pd_box_mon_empty(&m)) return false;
    const int sp = pd_box_mon_species(&m);
    *national = sp > 0 && sp < PD_SAVE_SPECIES ? pd_species_national[sp] : 0;
    *egg = pd_box_mon_egg(&m) || pd_box_mon_bad_egg(&m);
    return true;
}

static bool holds(int at) {
    int n;
    bool egg;
    return P->tab == V_VAULT ? pd_vault_at(P->vault, at / PD_VAULT_BOX, at % PD_VAULT_BOX) != NULL : brief(at, &n, &egg);
}

static int count_ticked(void) {
    int n = 0;
    if (P->tab == V_VAULT) for (size_t i = 0; i < sizeof P->kept; i++) n += P->kept[i];
    else if (P->tab == V_GAME) for (size_t i = 0; i < sizeof P->ticked; i++) n += P->ticked[i];
    return n;
}

static int cursor_at(void) { return P->button >= 0 || P->tab == V_OUT ? PD_AT_NONE : place_of(P->cursor); }

// The card of what the cursor is on, NULL = nothing.
static const struct pd_vault_card* card_here(const struct pd_vault_mon** mon) {
    *mon = NULL;
    if (P->tab == V_OUT) *mon = pd_vault_out(P->vault, P->outRow);
    else if (P->tab == V_VAULT && P->button < 0) *mon = pd_vault_at(P->vault, P->vaultBox, P->cursor);
    if (*mon) return &(*mon)->card;
    const int at = cursor_at();
    if (P->tab != V_GAME || at == PD_AT_NONE) return NULL;
    if (P->lookAt != at || P->lookOf != P->revision) {
        P->lookHas = pd_vault_look_at(&P->game.side, at, &P->look);
        P->lookAt = at;
        P->lookOf = P->revision;
    }
    return P->lookHas ? &P->look.card : NULL;
}

static const char* name_of(const struct pd_vault_card* c) { return c->egg ? pd_tr("EGG") : c->nickname && *c->nickname ? c->nickname : c->species; }

// --- the moves ---

// The rules say something broke: nothing done here is to be written.
static bool broke(struct pd_library* l, const char* why) {
    if (why != PD_VAULT_BROKEN) return false;
    if (undo_all(l)) message("NOT MOVED", "That went wrong. Nothing was written, and everything here is back to how it was last saved.");
    else {
        // Not even that: nothing open that could be written.
        save_close(&P->game);
        P->gameIndex = -1;
        P->vaultChanged = false;
        P->stage = V_PICK;
        read_vault(l, false);
        message("NOT MOVED", "That went wrong. Nothing was written, and everything here is back to how it was last saved.");
    }
    return true;
}

// The save's first empty PC place from the box shown on, then round.
static int free_in_pc(void) {
    for (int i = 0; P->game.side.gb && i < game_boxes(); i++) { // a list each: the place after its last
        const int box = ((P->gameBox < 0 ? 0 : P->gameBox) + i) % game_boxes(), n = pd_gbs_box_count(&P->game.gb, box);
        if (n < PD_GBS_BOX_SLOTS) return PD_AT_BOX(box, n);
    }
    if (P->game.side.gb) return PD_AT_NONE;
    const int places = game_boxes() * PD_SAVE_BOX_SLOTS, from = P->gameBox < 0 ? 0 : P->gameBox * PD_SAVE_BOX_SLOTS;
    for (int i = 0; i < places; i++) {
        int n;
        bool egg;
        if (!brief((from + i) % places, &n, &egg)) return (from + i) % places;
    }
    return PD_AT_NONE;
}

static void say_moved(int moved, int stayed, bool held, const char* name, const char* why, bool in) {
    char a[16], b[16], text[200];
    snprintf(a, sizeof a, "%d", moved);
    snprintf(b, sizeof b, "%d", stayed);
    const char* game = P->game.side.title;
    if (!moved) {
        message(in ? "CAN'T DEPOSIT IT" : "CAN'T WITHDRAW IT", why);
        return;
    }
    if (moved == 1) PD_TRF2(text, in ? "{0} is in the Vault now" : "{0} is in {1}'s PC now", name, game);
    else PD_TRF2(text, in ? "{0} Pokémon are in the Vault now" : "{0} Pokémon are in {1}'s PC now", a, game);
    if (held) snprintf(P->note, sizeof P->note, "%s. %s", text, pd_tr(moved == 1 ? "What it held is back in the bag" : "What they held is back in the bag"));
    else snprintf(P->note, sizeof P->note, "%s", text);
    if (stayed) {
        PD_TRF2(text, "{0} moved, {1} stayed", a, b);
        message(text, why);
    }
}

static void deposit(struct pd_library* l) {
    if (!P->game.open) return;
    const bool one = !count_ticked();
    const int here = cursor_at();
    if (one && (here == PD_AT_NONE || !holds(here))) {
        message("DEPOSIT", "Put the cursor on a Pokémon first.");
        return;
    }
    char name[40] = "", buf[200], why[200] = "";
    int moved = 0, stayed = 0, first = -1, next = P->vaultBox * PD_VAULT_BOX, box = -1, gone = 0;
    bool held = false;
    // The party from its end: it closes up behind one that left.
    for (int k = 0; k < V_PLACES; k++) {
        const int i = k < PD_SAVE_PARTY ? PD_SAVE_PARTY - 1 - k : k;
        int at = tick_at(i);
        if (one ? at != here : !P->ticked[i]) continue;
        if (P->game.side.gb && !PD_AT_IS_PARTY(at)) { // a Game Boy box closes up too: this one is where those before it left it
            if (at / PD_SAVE_BOX_SLOTS != box) box = at / PD_SAVE_BOX_SLOTS, gone = 0;
            at -= gone;
        }
        struct pd_vault_look look;
        if (!pd_vault_look_at(&P->game.side, at, &look)) continue;
        int item = 0;
        if (P->game.side.gb) {
            struct pd_gbm m;
            if (pd_gbs_mon(&P->game.gb, at, &m)) item = pd_gbm_item(P->game.gbCart, &m);
        } else if (P->game.side.ds) {
            struct pd_ds_mon m;
            if (PD_AT_IS_PARTY(at) ? pd_ds_party_mon(&P->game.ds, PD_AT_PARTY_INDEX(at), &m) : pd_ds_box_mon(&P->game.ds, at / 30, at % 30, &m)) item = m.heldItem;
        } else {
            struct pd_box_mon m;
            if (pd_save_record_at(&P->game.gba, at, &m)) item = pd_box_mon_item(&m);
        }
        const int place = pd_vault_free_place(P->vault, next);
        const char* no = place < 0 ? "The Vault is full" : pd_vault_deposit(P->vault, place, &P->game.side, at, today(), buf, sizeof buf);
        if (broke(l, no)) return;
        if (no) {
            if (!stayed++) snprintf(why, sizeof why, "%s", no);
            continue;
        }
        P->vaultChanged = true;
        held |= item != 0;
        gone++;
        if (!moved++) snprintf(name, sizeof name, "%s", name_of(&look.card)), first = place;
        next = place;
    }
    changed_here();
    untick();
    if (first >= 0) P->vaultBox = first / PD_VAULT_BOX;
    say_moved(moved, stayed, held, name, why, true);
}

static void withdraw(struct pd_library* l) {
    if (!P->game.open) {
        message("WITHDRAW", "Open one of your games beside the Vault first: go back and pick it.");
        return;
    }
    const bool one = !count_ticked();
    const int here = cursor_at();
    if (one && (here == PD_AT_NONE || !holds(here))) {
        message("WITHDRAW", "Put the cursor on a Pokémon first.");
        return;
    }
    char name[40] = "", buf[200], why[200] = "";
    int moved = 0, stayed = 0;
    for (int i = 0; i < pd_vault_boxes(P->vault) * PD_VAULT_BOX; i++) {
        if (one ? i != here : !P->kept[i]) continue;
        const struct pd_vault_mon* m = pd_vault_at(P->vault, i / PD_VAULT_BOX, i % PD_VAULT_BOX);
        if (!m) continue;
        char who[40];
        int landed = PD_AT_NONE;
        snprintf(who, sizeof who, "%s", name_of(&m->card));
        const int at = free_in_pc();
        const char* no = at == PD_AT_NONE ? "The PC is full" : pd_vault_withdraw(P->vault, i, &P->game.side, at, today(), &landed, buf, sizeof buf);
        if (broke(l, no)) return;
        if (no) {
            if (!stayed++) snprintf(why, sizeof why, "%s", no);
            continue;
        }
        P->vaultChanged = true;
        if (!moved++) {
            snprintf(name, sizeof name, "%s", who);
            P->gameBox = landed / PD_SAVE_BOX_SLOTS;
        }
    }
    changed_here();
    untick();
    say_moved(moved, stayed, false, name, why, false);
}

// The ticked ones to the Vault's empty places from [to] on.
static void arrange(int to) {
    for (int i = 0; i < pd_vault_boxes(P->vault) * PD_VAULT_BOX; i++) {
        if (!P->kept[i]) continue;
        const int place = pd_vault_free_place(P->vault, to);
        if (place < 0 || !pd_vault_move(P->vault, i, place)) break;
        P->vaultChanged = true;
        to = place;
    }
    changed_here();
    untick();
}

static void release(void) {
    const bool one = !count_ticked();
    const int here = cursor_at();
    for (int i = 0; i < pd_vault_boxes(P->vault) * PD_VAULT_BOX; i++)
        if ((one ? i == here : P->kept[i]) && pd_vault_take_out(P->vault, i, "", "", today())) P->vaultChanged = true;
    changed_here();
    untick();
}

static void ask_release(void) {
    const int n = count_ticked(), here = cursor_at();
    if (!n && (here == PD_AT_NONE || !holds(here))) {
        message("RELEASE", "Put the cursor on a Pokémon first.");
        return;
    }
    char text[240], many[16];
    const struct pd_vault_mon* m;
    if (n) {
        snprintf(many, sizeof many, "%d", n);
        PD_TRF1(text, "{0} Pokémon leave the Vault. TAKEN OUT still has them, if you change your mind.", many);
    } else PD_TRF1(text, "{0} leaves the Vault. TAKEN OUT still has it, if you change your mind.", name_of(card_here(&m)));
    confirm(C_RELEASE, 0, "RELEASE?", text, "RELEASE");
}

// PUT BACK: only one no save here has any more, or there would be two of it.
static void ask_put_back(struct pd_library* l) {
    const struct pd_vault_mon* out = pd_vault_out(P->vault, P->outRow);
    if (!out) return;
    char in[200] = "", unread[200] = "", text[500];
    bool found = !out->toHome || !out->toHome[0]; // released: it went to no save
    for (int i = 0; i < P->pick.count; i++) {
        const int game = P->pick.items[i];
        struct open_save* o = game == P->gameIndex ? &P->game : &P->other;
        const char* title = l->games[game].title;
        const char* why = o == &P->game ? NULL : save_open(l, o, game, false);
        if (why) {
            snprintf(unread + strlen(unread), sizeof unread - strlen(unread), "%s%s", unread[0] ? ", " : "", title);
            continue;
        }
        found |= out->toHome && !strcmp(out->toHome, o->side.home);
        if (pd_vault_is_in(&out->card, &o->side)) snprintf(in + strlen(in), sizeof in - strlen(in), "%s%s", in[0] ? ", " : "", title);
    }
    save_close(&P->other);
    if (in[0]) {
        PD_TRF2(text, "{0} is in {1}. Pick that game and DEPOSIT it, or there would be two.", name_of(&out->card), in);
        message("PUT BACK?", text);
    } else if (unread[0]) {
        PD_TRF2(text, "These saves can't be read to see whether {0} is in one of them: {1}.", name_of(&out->card), unread);
        message("PUT BACK?", text);
    } else {
        if (found) PD_TRF1(text, "{0} isn't in any save here. It comes back to the Vault just as it left.", name_of(&out->card));
        else PD_TRF2(text, "{0} went to {1}, a save that can't be read here. Put it back only if it's gone from there, or there will be two.", name_of(&out->card), out->toTitle);
        confirm(C_PUT_BACK, P->outRow, "PUT BACK?", text, "PUT BACK");
    }
}

static void put_back(int out) {
    const struct pd_vault_mon* m = pd_vault_out(P->vault, out);
    const int at = pd_vault_free_place(P->vault, P->vaultBox * PD_VAULT_BOX);
    char name[40], text[160];
    if (!m) return;
    snprintf(name, sizeof name, "%s", name_of(&m->card));
    if (at < 0 || !pd_vault_put_back(P->vault, out, at, today())) {
        message("PUT BACK", at < 0 ? "The Vault is full" : "Out of memory.");
        return;
    }
    P->vaultChanged = true;
    changed_here();
    P->vaultBox = at / PD_VAULT_BOX;
    if (P->outRow >= pd_vault_outs(P->vault)) P->outRow = P->outRow > 0 ? P->outRow - 1 : 0;
    PD_TRF1(text, "{0} is in the Vault now", name);
    snprintf(P->note, sizeof P->note, "%s", text);
}

// --- SAVE ---

static void ask_save(void) {
    if (!unsaved()) {
        message("NOTHING TO SAVE", "Move a Pokémon first.");
        return;
    }
    char text[480];
    if (save_changed(&P->game)) PD_TRF1(text, "The Vault and this game's save are written together, the save backed up first: {0}. If one can't be written, neither is, so no Pokémon is lost or copied.", P->game.side.title);
    else snprintf(text, sizeof text, "%s", pd_tr("The Vault is written, and a copy of it kept."));
    confirm(C_SAVE, 0, "SAVE", text, "SAVE");
}

static bool save_all(struct pd_library* l) {
    const struct pd_library_host* h = l->host;
    const struct pd_library_game* g = P->gameIndex >= 0 ? &l->games[P->gameIndex] : NULL;
    const bool game = save_changed(&P->game);
    char why[160] = "";
    const char* no = NULL;
    size_t vaultLen = 0, len = 0;
    uint8_t *vault = pd_vault_encode(P->vault, &vaultLen), *bytes = NULL;
    if (!vault) no = "Out of memory.";
    else if (vaultLen > PD_VAULT_BYTES_MAX) no = "The Vault is full";
    else if (game && P->game.side.ds) no = pd_ds_build(&P->game.ds, &bytes, &len);
    else if (game && P->game.side.gb) {
        len = P->game.len;
        bytes = malloc(len);
        if (bytes) memcpy(bytes, P->game.bytes, len); // what follows the save's 32 KB stays
        no = bytes ? pd_gbs_build(&P->game.gb, bytes, len) : "Out of memory.";
    }
    else if (game) {
        bytes = malloc(PD_SAVE_MAX_SIZE);
        no = bytes ? pd_save_build(&P->game.gba, bytes) : "Out of memory.";
        len = P->game.gba.rawLen;
    }
    if (!no && !(h && h->vault_write && h->vault_write(h->ctx, vault, vaultLen, game ? g->file : NULL, bytes, len, why, sizeof why)))
        no = why[0] ? why : "Couldn't write the saves";
    if (no) {
        char text[300];
        no = pd_tr(no);
        snprintf(text, sizeof text, "%s%s %s", no, *no && no[strlen(no) - 1] == '.' ? "" : ".", pd_tr("The Vault and the save are as they were."));
        message("NOT WRITTEN", text);
        free(vault);
        free(bytes);
        return false;
    }
    // What was written is what's here now.
    free(P->saved);
    P->saved = vault;
    P->savedLen = vaultLen;
    P->vaultChanged = false;
    if (game) {
        free(P->game.bytes);
        P->game.bytes = bytes;
        P->game.len = len;
        if (save_parse(&P->game, g)) { // read back whole a moment ago: it can only be the memory
            save_close(&P->game);
            P->gameIndex = -1;
            P->stage = V_PICK;
        }
    }
    changed_here();
    snprintf(P->note, sizeof P->note, "%s", pd_tr("Saved"));
    return true;
}

// --- input ---

static void leave(void) {
    if (unsaved()) {
        confirm(C_LEAVE, 0, "DISCARD CHANGES?", "Your changes aren't saved. Leave without saving them?", "LEAVE");
        return;
    }
    save_close(&P->game);
    P->gameIndex = -1;
    P->stage = V_PICK;
    untick();
}

static void answer(struct pd_library* l, bool yes) {
    P->dialog = V_NONE;
    if (!yes) return;
    switch (P->confirmOf) {
        case C_SAVE: save_all(l); break;
        case C_QUIT: l->quit = true; break;
        case C_RELEASE: release(); break;
        case C_PUT_BACK: put_back(P->confirmArg); break;
        case C_NEW: read_vault(l, true); break;
        default: // UNDO ALL, LEAVE
            if (!undo_all(l)) {
                save_close(&P->game);
                P->gameIndex = -1;
                read_vault(l, false);
                return;
            }
            if (P->confirmOf == C_LEAVE) leave();
    }
}

static int buttons_of(const char** labels, int* ids) {
    enum { B_MOVE, B_RELEASE, B_UNDO, B_SAVE };
    int n = 0;
    ids[n] = B_MOVE, labels[n++] = P->tab == V_GAME ? "DEPOSIT" : P->tab == V_VAULT ? "WITHDRAW" : "PUT BACK";
    if (P->tab == V_VAULT) ids[n] = B_RELEASE, labels[n++] = "RELEASE";
    ids[n] = B_UNDO, labels[n++] = "UNDO ALL";
    ids[n] = B_SAVE, labels[n++] = "SAVE";
    return n;
}

static void act_move(struct pd_library* l) {
    if (P->tab == V_GAME) deposit(l);
    else if (P->tab == V_VAULT) withdraw(l);
    else ask_put_back(l);
}

static void act_button(struct pd_library* l, int b) {
    const char* labels[V_BUTTONS];
    int ids[V_BUTTONS];
    if (b >= buttons_of(labels, ids)) return;
    if (ids[b] == 0) act_move(l);
    else if (ids[b] == 1) ask_release();
    else if (ids[b] == 3) ask_save();
    else if (unsaved()) confirm(C_UNDO, 0, "UNDO ALL", "Drop every change since the last save?", "UNDO ALL");
}

static void act_slot(int slot) {
    const int at = place_of(slot);
    if (holds(at)) *tick_of(at) ^= true;
    else if (P->tab == V_VAULT && count_ticked()) arrange(at);
    P->note[0] = 0;
}

static void step_box(int by) {
    if (P->tab == V_VAULT) {
        const int n = pd_vault_boxes(P->vault);
        P->vaultBox = (P->vaultBox + by + n) % n;
    } else if (P->tab == V_GAME) {
        const int n = game_boxes() + 1; // the party, then the boxes
        P->gameBox = (P->gameBox + 1 + by + n) % n - 1;
    }
    if (P->cursor >= cols() * rows()) P->cursor = cols() * rows() - 1;
}

static void open_tab(int tab) {
    P->tab = tab;
    P->button = -1;
    P->outFollow = true;
    if (P->cursor >= cols() * rows()) P->cursor = cols() * rows() - 1;
}

static void step_tab(void) { open_tab(P->tab == V_OUT ? (P->game.open ? V_GAME : V_VAULT) : P->tab + 1); }

static void move_cursor(int dx, int dy) {
    const char* labels[V_BUTTONS];
    int ids[V_BUTTONS];
    const int n = buttons_of(labels, ids), w = cols(), h = rows();
    if (P->button >= 0) {
        if (dy < 0) {
            P->cursor = (h - 1) * w + P->button * w / n;
            P->button = -1;
        } else if (dx) P->button = (P->button + dx + n) % n;
        return;
    }
    if (P->tab == V_OUT) {
        const int many = pd_vault_outs(P->vault);
        P->outFollow = true;
        if (dy > 0 && P->outRow + 1 >= many) P->button = 0;
        else if (dy) P->outRow = P->outRow + dy < 0 ? 0 : P->outRow + dy;
        return;
    }
    int col = P->cursor % w, row = P->cursor / w;
    if (dx) col = (col + dx + w) % w;
    row += dy;
    if (row >= h) {
        P->button = col * n / w;
        return;
    }
    if (row < 0) row = h - 1;
    P->cursor = row * w + col;
}

void lib_vault_keys(struct pd_library* l, unsigned down) {
    if (!P) return;
    if (P->dialog == V_MESSAGE) {
        if (down & (PD_LIB_A | PD_LIB_B)) P->dialog = V_NONE;
        return;
    }
    if (P->dialog == V_CONFIRM) {
        if (down & (PD_LIB_A | PD_LIB_B)) answer(l, down & PD_LIB_A);
        return;
    }
    const int dx = !!(down & PD_LIB_RIGHT) - !!(down & PD_LIB_LEFT), dy = !!(down & PD_LIB_DOWN) - !!(down & PD_LIB_UP);
    if (P->stage == V_SHUT) {
        if (down & PD_LIB_A && P->how != PD_LIBRARY_VAULT_NEWER && P->how != PD_LIBRARY_VAULT_NO_ACCESS)
            confirm(C_NEW, 0, "START A NEW VAULT?", "An empty Vault starts here. A file that's there now is kept beside it, not deleted.", "START");
        return;
    }
    if (P->stage == V_PICK) {
        const bool grid = lib_grid(l);
        if (dx || dy) lib_list_move(&P->pick, grid ? dx : 0, dy, l->columns, 0, grid);
        if (down & PD_LIB_A && P->pick.count) pick_game(P->pick.items[P->pick.selected]);
        if (down & PD_LIB_Y) pick_game(-1);
        return;
    }
    if (P->stage != V_OPEN) return;
    if (dx || dy) move_cursor(dx, dy);
    if (P->tab == V_OUT && down & (PD_LIB_L | PD_LIB_R)) {
        const int many = pd_vault_outs(P->vault);
        P->outRow += down & PD_LIB_L ? -6 : 6;
        P->outRow = P->outRow >= many ? many - 1 : P->outRow;
        P->outRow = P->outRow < 0 ? 0 : P->outRow;
        P->outFollow = true;
    } else {
        if (down & PD_LIB_L) step_box(-1);
        if (down & PD_LIB_R) step_box(1);
    }
    if (down & PD_LIB_X) step_tab();
    else if (down & PD_LIB_Y) act_move(l);
    else if (down & PD_LIB_SELECT) ask_save();
    else if (down & PD_LIB_A) {
        if (P->button >= 0) act_button(l, P->button);
        else if (P->tab == V_OUT) ask_put_back(l);
        else act_slot(P->cursor);
    } else if (down & PD_LIB_B) {
        if (count_ticked()) untick();
        else leave();
    }
}

void lib_vault_tap(struct pd_library* l, int hit) {
    if (!P) return;
    if (P->dialog == V_MESSAGE) {
        if (hit == HIT_YES || hit == HIT_NO || hit == HIT_MESSAGE) P->dialog = V_NONE;
        return;
    }
    if (P->dialog == V_CONFIRM) {
        if (hit == HIT_YES || hit == HIT_NO) answer(l, hit == HIT_YES);
        return;
    }
    if (P->stage == V_SHUT) {
        if (hit == HIT_BUTTON) lib_vault_keys(l, PD_LIB_A);
        return;
    }
    if (P->stage == V_PICK) {
        const int i = lib_list_hit(&P->pick, hit);
        if (i >= 0) {
            if (i == P->pick.selected) pick_game(P->pick.items[i]);
            P->pick.selected = i;
        }
        if (hit == HIT_COLLECTION) pick_game(-1);
        return;
    }
    if (P->stage != V_OPEN) return;
    if (hit >= HIT_TAB && hit < HIT_TAB + V_TABS) open_tab(hit - HIT_TAB);
    else if (hit == HIT_BOX_PREV) step_box(-1);
    else if (hit == HIT_BOX_NEXT) step_box(1);
    else if (hit >= HIT_BUTTON && hit < HIT_BUTTON + V_BUTTONS) act_button(l, hit - HIT_BUTTON); // the cursor stays on its Pokémon
    else if (P->tab == V_OUT && hit >= HIT_COL_ROW && hit < HIT_COL_ROW + PD_VAULT_OUT_MAX) {
        const bool again = P->outRow == hit - HIT_COL_ROW;
        P->outRow = hit - HIT_COL_ROW;
        P->button = -1;
        if (again) ask_put_back(l);
    } else if (P->tab != V_OUT && hit >= HIT_SLOT && hit < HIT_SLOT + cols() * rows()) {
        P->cursor = hit - HIT_SLOT;
        P->button = -1;
        act_slot(P->cursor);
    }
}

void lib_vault_wheel(struct pd_library* l, int pixels) {
    (void) l;
    if (!P || P->dialog != V_NONE) return;
    if (P->stage == V_PICK || (P->stage == V_OPEN && P->tab == V_OUT)) {
        int* scroll = P->stage == V_PICK ? &P->pick.scroll : &P->outScroll;
        *scroll = *scroll + pixels < 0 ? 0 : *scroll + pixels; // the drawing keeps it in the list
        P->outFollow = false;
        return;
    }
    static int rest;
    rest += pixels;
    if (P->stage == V_OPEN && (rest >= 48 || rest <= -48)) {
        step_box(rest > 0 ? 1 : -1);
        rest = 0;
    }
}

bool lib_vault_busy(void) { return P && (P->stage == V_LOADING || P->stage == V_OPEN || P->dialog != V_NONE); }
bool lib_vault_dialog(void) { return P && P->dialog != V_NONE; }
bool lib_vault_unsaved(void) { return unsaved(); }
void lib_vault_ask_quit(void) {
    if (P && P->dialog == V_NONE) confirm(C_QUIT, 0, "DISCARD CHANGES?", "Your changes aren't saved. Leave without saving them?", "LEAVE");
}

// --- drawing ---

static const uint32_t* icon_of(int national, bool egg) {
    const int key = national | (egg ? 0x10000 : 0);
    for (int i = 0; i < V_ICONS; i++)
        if (P->iconCache[i].key == key) return P->iconCache[i].ok ? P->iconCache[i].px : NULL;
    const int i = P->iconNext;
    P->iconNext = (P->iconNext + 1) % V_ICONS;
    P->iconCache[i].key = key;
    P->iconCache[i].ok = (P->game.cart && pd_ds_cart_icon(P->game.cart, national, egg, P->iconCache[i].px)) ||
                         (P->iconCart && pd_ds_cart_icon(P->iconCart, national, egg, P->iconCache[i].px));
    // A Game Boy game's own: one shape for many species, so only where no DS game is there to draw each.
    uint32_t px[256];
    const struct pd_gbs_cart* gb = P->game.side.gb ? P->game.gbCart : NULL;
    if (!P->iconCache[i].ok && gb && (egg ? gb->gen == 2 : national > 0 && national <= gb->species) &&
        pd_game_gb_icon(&gb->names, egg ? PD_SPECIES_EGG : national, px)) {
        P->iconCache[i].ok = true;
        for (int k = 0; k < 32 * 32; k++) P->iconCache[i].px[k] = px[k / 64 * 16 + k % 32 / 2];
    }
    return P->iconCache[i].ok ? P->iconCache[i].px : NULL;
}

static void draw_mon(struct pd_canvas* c, int national, bool egg, int x, int y, int scale) {
    if (P->icons && (egg || national <= 386)) { // the GBA game's own
        int species = egg ? PD_SPECIES_EGG : 0;
        for (int i = 1; !species && i < PD_SAVE_SPECIES; i++)
            if (pd_species_national[i] == national) species = i;
        if (species && pd_draw_mon_icon_scaled(c, &P->names, species, x, y, scale, false)) return;
    }
    const uint32_t* px = icon_of(national, egg);
    if (!px) {
        pd_draw_party_ball(c, x + (32 * scale - 20) / 2, y + (32 * scale - 20) / 2);
        return;
    }
    for (int i = 0; i < 32 * 32; i++)
        if (px[i] >> 24) pd_fill(c, x + i % 32 * scale, y + i / 32 * scale, scale, scale, px[i] & 0xFFFFFF);
}

static void tabs(struct pd_canvas* c) {
    static const char* const NAMES[V_TABS] = { "", "VAULT", "TAKEN OUT" };
    const int first = P->game.open ? V_GAME : V_VAULT, n = V_TABS - first, gap = 4, w = (PAGE_W - gap * (n - 1)) / n;
    for (int i = first; i < V_TABS; i++) {
        const int x = PAGE_X + (i - first) * (w + gap);
        const char* title = P->game.side.title;
        if (!strncmp(title, "Pokémon ", strlen("Pokémon "))) title += strlen("Pokémon ");
        const char* name = i == V_GAME ? title : pd_tr(NAMES[i]);
        const bool on = P->tab == i;
        const int tw = pd_text_width(name);
        pd_chip_face(c, x, TITLE_Y, w, TITLE_H, on);
        pd_text_fit(c, x + (w - tw > 12 ? (w - tw) / 2 : 6), pd_text_y(TITLE_Y, TITLE_H), w - 12, name, pd_chip_text(on), pd_chip_shadow(on));
        if (on && !pd_style) pd_fill(c, x + 6, TITLE_Y + TITLE_H - 5, w - 12, 2, PD_VALUE);
        lib_hit(x, TITLE_Y, w, TITLE_H, HIT_TAB + i);
    }
}

static void box_draw(struct pd_canvas* c, int y, int h) {
    const int x = PAGE_X, w = PAGE_W;
    char head[80], name[48], number[16];
    if (P->tab == V_VAULT) {
        const char* own = pd_vault_box_name(P->vault, P->vaultBox);
        snprintf(number, sizeof number, "%d", P->vaultBox + 1);
        if (*own) snprintf(name, sizeof name, "%s", own);
        else PD_TRF1(name, "BOX {0}", number);
        snprintf(head, sizeof head, "%s  %d/%d", name, pd_vault_box_count(P->vault, P->vaultBox), PD_VAULT_BOX);
    } else if (P->gameBox < 0) {
        snprintf(head, sizeof head, pd_tr("PARTY  %d/6"), P->game.side.gb ? pd_gbs_party_count(&P->game.gb) : P->game.side.ds ? pd_ds_party_count(&P->game.ds) : pd_save_party_count(&P->game.gba));
    } else if (P->game.side.gb) {
        pd_gbs_box_name(&P->game.gb, P->gameBox, name, sizeof name);
        snprintf(head, sizeof head, "%s  %d/%d", name, pd_gbs_box_count(&P->game.gb, P->gameBox), PD_GBS_BOX_SLOTS);
    } else if (P->game.side.ds) {
        pd_ds_box_name(&P->game.ds, P->gameBox, name, sizeof name);
        snprintf(head, sizeof head, "%s  %d/%d", name, pd_ds_box_count(&P->game.ds, P->gameBox), PD_SAVE_BOX_SLOTS);
    } else {
        pd_save_box_name(&P->game.gba, P->gameBox, name, sizeof name);
        snprintf(head, sizeof head, "%s  %d/%d", name, pd_save_box_count(&P->game.gba, P->gameBox), PD_SAVE_BOX_SLOTS);
    }
    lib_arrow_head(c, x, y, w, head);
    y += 23;
    h -= 23;
    const int f = pd_list_box(c, x, y, w, h), n = cols(), m = rows();
    const int cw = (w - 2 * f - 4) / n, ch = (h - 2 * f - 4) / m, gx = x + f + 2 + (w - 2 * f - 4 - cw * n) / 2, gy = y + f + 2;
    pd_clip(c, x + f, y + f, w - 2 * f, h - 2 * f);
    for (int i = 0; i < n * m; i++) {
        const int cx = gx + i % n * cw, cy = gy + i / n * ch, at = place_of(i);
        const bool cursor = P->cursor == i && P->button < 0;
        int national = 0;
        bool egg = false, has;
        if (P->tab == V_VAULT) {
            const struct pd_vault_mon* v = pd_vault_at(P->vault, P->vaultBox, i);
            has = v != NULL;
            if (v) national = v->card.national, egg = v->card.egg;
        } else has = brief(at, &national, &egg);
        if (has && *tick_of(at)) {
            pd_round_rect(c, cx + 1, cy, cw - 2, ch, 3, PD_VALUE);
            pd_round_rect(c, cx + 3, cy + 2, cw - 6, ch - 4, 2, cursor ? PD_ROW_SELECTED : PD_LIST_FILL);
        } else if (cursor) pd_round_rect(c, cx + 1, cy, cw - 2, ch, 3, PD_ROW_SELECTED);
        struct pd_vault_look look;
        if (has && party_shown() && pd_vault_look_at(&P->game.side, at, &look)) { // the party menu's row: its name over its level
            char lv[16];
            snprintf(lv, sizeof lv, "Lv%d", look.card.level);
            draw_mon(c, national, egg, cx + 4, cy + (ch - 32) / 2 - 1, 1);
            pd_text_fit(c, cx + 40, cy + ch / 2 - 15, cw - 44, name_of(&look.card), PD_LABEL, PD_LABEL_SHADOW);
            if (!egg) pd_text(c, cx + 40, cy + ch / 2 + 1, lv, PD_VALUE, PD_VALUE_SHADOW);
        } else if (has) draw_mon(c, national, egg, cx + (cw - 32) / 2, cy + (ch - 32) / 2 - 1, 1);
        lib_hit(cx, cy, cw, ch, HIT_SLOT + i);
    }
    pd_unclip(c);
}

static void where_to(const struct pd_vault_mon* out, char* text, size_t len) {
    if (out->toTitle && *out->toTitle) pd_trf(text, len, "To {0}, {1}", out->toTitle, out->day, NULL, NULL);
    else pd_trf(text, len, "Released {0}", out->day, NULL, NULL, NULL);
}

static void outs_draw(struct pd_library* l, struct pd_canvas* c, int y, int h) {
    const int x = PAGE_X, w = PAGE_W, f = pd_list_box(c, x, y, w, h), n = pd_vault_outs(P->vault);
    const int top = y + f + 2, view = h - 2 * f - 4, total = n * V_ROW;
    if (!n) {
        pd_text_wrap(c, x + f + 8, top + 6, w - 2 * f - 16, 18, 3, pd_tr("Nothing has left the Vault yet."), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    if (P->outFollow) {
        if (P->outRow * V_ROW < P->outScroll) P->outScroll = P->outRow * V_ROW;
        if ((P->outRow + 1) * V_ROW > P->outScroll + view) P->outScroll = (P->outRow + 1) * V_ROW - view;
    }
    if (P->outScroll > total - view) P->outScroll = total - view;
    if (P->outScroll < 0) P->outScroll = 0;
    const int bar = total > view ? 12 : 0;
    pd_clip(c, x + f, top, w - 2 * f, view);
    for (int i = P->outScroll / V_ROW; i < n; i++) {
        const int ry = top + i * V_ROW - P->outScroll;
        if (ry >= top + view) break;
        const struct pd_vault_mon* m = pd_vault_out(P->vault, i);
        const bool on = i == P->outRow && P->button < 0;
        char text[160];
        if (on || l->pressedHit == HIT_COL_ROW + i) pd_fill(c, x + f + 2, ry, w - 2 * f - 4 - bar, V_ROW, PD_ROW_SELECTED);
        draw_mon(c, m->card.national, m->card.egg, x + f + 4, ry, 1);
        snprintf(text, sizeof text, "%s  Lv%d", name_of(&m->card), m->card.level);
        const int tx = x + f + 42, tw = w - 2 * f - 48 - bar;
        pd_text_fit(c, tx, ry + 2, tw, text, PD_LABEL, PD_LABEL_SHADOW);
        where_to(m, text, sizeof text);
        pd_text_fit(c, tx, ry + 17, tw, text, PD_MUTED, PD_MUTED_SHADOW);
        const int vy = ry < top ? top : ry, vh = (ry + V_ROW > top + view ? top + view : ry + V_ROW) - vy;
        lib_hit(x + f, vy, w - 2 * f - bar, vh, HIT_COL_ROW + i);
    }
    pd_unclip(c);
    if (bar) lib_scroll_bar(c, x + w - f - 8, top + 1, view - 2, total, view, &P->outScroll);
}

static void bottom(struct pd_library* l, struct pd_canvas* c, int n, const char* const* labels, int base) {
    const int y = LIB_H - LIB_M - BUTTON_H, gap = 4, w = (PAGE_W - gap * (n - 1)) / n;
    for (int i = 0; i < n; i++)
        lib_button(c, PAGE_X + i * (w + gap), y, i == n - 1 ? PAGE_W - i * (w + gap) : w, BUTTON_H, labels[i], P->button == i || l->pressedHit == base + i, base + i);
}

// A question or an answer, its text on as many lines as it takes.
static void dialog_draw(struct pd_canvas* c) {
    lib_dim(c);
    lib_hit(0, 0, LIB_W, LIB_H, HIT_MESSAGE);
    const int w = LIB_W - 24 < 380 ? LIB_W - 24 : 380, x = (LIB_W - w) / 2, tw = w - 24;
    // How many lines: written once out of sight.
    pd_clip(c, 0, 0, 0, 0);
    const int lines = P->text[0] ? pd_text_wrap(c, 0, 0, tw, 17, 9, P->text, PD_LABEL, PD_LABEL_SHADOW) : 0;
    pd_unclip(c);
    int h = 32 + lines * 17 + BUTTON_H + 18, y = (LIB_H - h) / 2;
    if (y < 2) y = 2;
    const int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    pd_text_fit(c, x + 12, y + f + 5, tw, pd_tr(P->title), PD_VALUE, PD_VALUE_SHADOW);
    pd_text_wrap(c, x + 12, y + f + 24, tw, 17, 9, P->text, PD_LABEL, PD_LABEL_SHADOW);
    const int by = y + h - f - BUTTON_H - 5, bw = (tw - 8) / 2 < 130 ? (tw - 8) / 2 : 130;
    if (P->dialog == V_MESSAGE) lib_button(c, x + (w - bw) / 2, by, bw, BUTTON_H, "OK", true, HIT_YES);
    else {
        lib_button(c, x + w / 2 - bw - 4, by, bw, BUTTON_H, P->yes, true, HIT_YES);
        lib_button(c, x + w / 2 + 4, by, bw, BUTTON_H, P->no, false, HIT_NO);
    }
}

void lib_vault_draw(struct pd_library* l, struct pd_canvas* c) {
    if (!P) return;
    const int top = TITLE_Y + TITLE_H + LIB_M, under = BUTTON_H + LIB_M;
    if (P->stage == V_OPEN) {
        const char* labels[V_BUTTONS];
        int ids[V_BUTTONS];
        tabs(c);
        if (P->tab == V_OUT) outs_draw(l, c, top, LIB_H - top - LIB_M - under);
        else box_draw(c, top, LIB_H - top - LIB_M - under);
        bottom(l, c, buttons_of(labels, ids), labels, HIT_BUTTON);
    } else if (P->stage == V_PICK) {
        static const char* const ALONE[1] = { "THE VAULT ALONE" };
        lib_title(c, "VAULT", "PICK A GAME", false);
        bottom(l, c, 1, ALONE, HIT_COLLECTION);
        lib_list_draw(l, c, &P->pick, top, LIB_H - top - LIB_M - under, lib_grid(l), "No game here has a save the Vault can open. Save once in a game first.",
                      "FireRed, LeafGreen, Ruby, Sapphire, Emerald and the DS games");
    } else {
        lib_title(c, "VAULT", NULL, false);
        const int f = pd_list_box(c, PAGE_X, top, PAGE_W, LIB_H - top - LIB_M - under);
        const char* text = P->stage == V_LOADING ? pd_tr("Loading the game...") : P->text;
        // A question over it has the text for now.
        if (P->stage == V_LOADING || P->dialog == V_NONE) {
            if (P->stage == V_SHUT) shut_text();
            pd_text_wrap(c, PAGE_X + f + 10, top + f + 8, PAGE_W - 2 * f - 20, 18, 10, text, PD_LABEL, PD_LABEL_SHADOW);
        }
        static const char* const NEW[1] = { "START A NEW VAULT" };
        if (P->stage == V_SHUT && (P->how == PD_LIBRARY_VAULT_MISSING || P->how == PD_LIBRARY_VAULT_DAMAGED)) bottom(l, c, 1, NEW, HIT_BUTTON);
        if (P->stage == V_LOADING) l->dirty = true;
    }
    if (P->dialog != V_NONE) dialog_draw(c);
}

static void card_draw(struct pd_canvas* c, const struct pd_vault_card* m, int x, int y, int w, int h) {
    const int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL), top = y + f + 4, well = 70;
    if (!m) {
        pd_text_fit(c, x + f + 6, top + 4, w - 2 * f - 12, pd_tr("An empty place."), PD_LABEL, PD_LABEL_SHADOW);
        return;
    }
    pd_round_rect(c, x + f + 4, top, well, well, 4, PD_LIST_FILL);
    draw_mon(c, m->national, m->egg, x + f + 7, top - 1, 2);
    const int tx = x + f + well + 10, tw = x + w - f - 6 - tx;
    char text[96];
    pd_text_fit(c, tx, top, tw, name_of(m), PD_LABEL, PD_LABEL_SHADOW);
    if (m->egg) return;
    snprintf(text, sizeof text, "Lv%d  %s", m->level, m->species);
    pd_text_fit(c, tx, top + 18, tw, text, PD_VALUE, PD_VALUE_SHADOW);
    snprintf(text, sizeof text, "%s%s%s", !m->gameBoy && m->nature >= 0 && m->nature < pd_nature_names_count ? pd_nature_names[m->nature] : "", m->shiny && !m->gameBoy ? "  " : "",
             m->shiny ? pd_tr("SHINY") : "");
    pd_text_fit(c, tx, top + 36, tw, text, PD_LABEL, PD_LABEL_SHADOW);
    snprintf(text, sizeof text, "OT %s  %05d", m->ot, m->tid);
    pd_text_fit(c, tx, top + 54, tw, text, PD_MUTED, PD_MUTED_SHADOW);
    const int my = top + well + 6, cw = (w - 2 * f - 12) / 2;
    for (int i = 0; i < 4; i++) {
        if (!m->moves[i] || !*m->moves[i] || my + i / 2 * 18 + 16 > y + h - f) continue;
        pd_text_fit(c, x + f + 6 + i % 2 * cw, my + i / 2 * 18, cw - 4, m->moves[i], PD_LABEL, PD_LABEL_SHADOW);
    }
}

void lib_vault_draw_top(struct pd_library* l, struct pd_canvas* c) {
    (void) l;
    if (!P) return;
    lib_page_backdrop(c);
    const int x = TOP_M, w = TOP_W - 2 * TOP_M;
    if (P->stage != V_OPEN) {
        const int f = pd_list_box(c, x, TOP_M, w, TOP_BODY_END - TOP_M);
        int y = TOP_M + f + 6;
        y += 20 * pd_text_wrap(c, x + f + 8, y, w - 2 * f - 16, 20, 10,
                               pd_tr("The Vault keeps Pokémon outside your games. Pick a game to bring some in."), PD_LABEL, PD_LABEL_SHADOW) + 10;
        pd_text_wrap(c, x + f + 8, y, w - 2 * f - 16, 20, 10, pd_tr("Nothing is written until you SAVE, and the game's save is backed up first."), PD_MUTED, PD_MUTED_SHADOW);
        lib_hint_bar(c, P->stage == V_PICK ? pd_tr("A: OPEN ITS SAVE   Y: THE VAULT ALONE   B: CLOSE") : P->stage == V_LOADING ? pd_tr("Loading...") : pd_tr("B: CLOSE"));
        return;
    }
    const struct pd_vault_mon* mon;
    const struct pd_vault_card* card = card_here(&mon);
    const int h = 126 + 4;
    card_draw(c, card, x, TOP_M, w, h);
    // What the page has to say: the last move, else what the rules say of this one.
    const int y = TOP_M + h + 6, f = pd_list_box(c, x, y, w, TOP_BODY_END - y);
    int ty = y + f + 4;
    const int tw = w - 2 * f - 16;
    char text[260], buf[200], many[16];
    const int n = count_ticked();
#define LINES(str, color, shadow) ty += 17 * pd_text_wrap(c, x + f + 8, ty, tw, 17, 4, str, color, shadow) + 5
    if (P->note[0]) LINES(P->note, PD_VALUE, PD_VALUE_SHADOW);
    if (n) {
        snprintf(many, sizeof many, "%d", n);
        PD_TRF1(text, "{0} picked", many);
        LINES(text, PD_LABEL, PD_LABEL_SHADOW);
    }
    if (card && P->tab == V_GAME) {
        const char* no = pd_vault_deposit_blocker(&P->game.side, cursor_at(), buf, sizeof buf);
        LINES(no ? pd_tr(no) : pd_tr("It can go in the Vault."), no ? PD_MUTED : PD_LABEL, no ? PD_MUTED_SHADOW : PD_LABEL_SHADOW);
    } else if (card && mon && P->tab == V_VAULT) {
        const struct pd_vault_source* src = pd_vault_source_of(P->vault, mon);
        PD_TRF2(text, "From {0}, here since {1}", src->title, mon->day);
        LINES(text, PD_LABEL, PD_LABEL_SHADOW);
        if (P->game.open) {
            const char* no = pd_vault_withdraw_blocker(P->vault, cursor_at(), &P->game.side, buf, sizeof buf);
            PD_TRF1(text, "It can go to {0}.", P->game.side.title);
            LINES(no ? pd_tr(no) : text, no ? PD_MUTED : PD_LABEL, no ? PD_MUTED_SHADOW : PD_LABEL_SHADOW);
        }
    } else if (mon && P->tab == V_OUT) {
        where_to(mon, text, sizeof text);
        LINES(text, PD_LABEL, PD_LABEL_SHADOW);
    }
    if (unsaved()) LINES(pd_tr("Not saved yet."), PD_VALUE, PD_VALUE_SHADOW);
#undef LINES
    lib_hint_bar(c, P->tab == V_GAME    ? pd_tr("A: PICK   Y: DEPOSIT   L R: BOXES   X: NEXT TAB   SELECT: SAVE")
                  : P->tab == V_VAULT ? pd_tr("A: PICK   Y: WITHDRAW   L R: BOXES   X: NEXT TAB   SELECT: SAVE")
                                      : pd_tr("A: PUT IT BACK   L R: PAGE   X: NEXT TAB   SELECT: SAVE"));
}
