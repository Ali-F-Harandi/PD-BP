// The PS Vita's copy of 3ds/core/pd_library_saves.c, built in place of the original (vita/core/pd_one_screen.h says why). Keep it in step
// with the original by hand: `diff 3ds/core/pd_library_saves.c vita/core/pd_library_saves.c` shows the Vita's changes.
// SAVE EDITOR and TRADE SAVES on the 3DS (and, on the computers, on its games' saves too): the app's library tools (SaveEditorActivity's pages and TRADE), cut down to what
// fits a 320x240 touch screen and the D-pad. The save is the file beside the ROM (the game isn't running here, so nothing
// else writes it); every write goes the game's way (pd_save_build: the other slot, read back) and the host backs the file up
// first. Retail English / European FireRed, LeafGreen, Ruby, Sapphire and Emerald saves, as in the app.
//
// SAVE EDITOR has the app's three tabs (SELECT or a tap steps them):
// - POKéMON: the party and the 14 boxes (L / R), A picks a Pokémon up and puts it down (party <-> PC by the PC's rules),
//   Y (or EDIT) opens its page - level, nature, gender, shiny, ability, friendship, IVs, EVs, nickname, item, moves,
//   RELEASE - each value only one the game could give it; BOX renames or sorts the box. MORE: CHECK looks for what the game
//   never makes, and where the host has a clipboard it's copied as text and a set pasted on it (pd_library_saves_text.c).
// - BAG: the pockets (L / R), A changes a stack's count, Y adds an item the game files there; key items and HMs stay.
// - TRAINER: money, coins, the Pokédex (register what the save holds, mark all seen / caught) and the event tickets.
// TRADE SAVES: a tab per side over its party or a box, a Pokémon (or an empty place) picked on each, Y trades.
//
// The touch screen shows what's under work, the top screen the Pokémon / item / trainer on the cursor.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <time.h>

#include "pd_game.h"
#include "pd_gifts.h"
#include "pd_tr.h"
#include "pd_icon.h"
#include "pd_library_internal.h"
#include "pd_one_screen.h" // the Vita's changes (this is its copy of 3ds/core's)
#include "pd_library_saves_ctr.h"
#include "pd_library_saves_ds.h"
#include "pd_library_saves_gb.h"
#include "pd_library_saves_journey.h"
#include "pd_memory_link.h"
#include "pd_library_saves_text.h"
#include "pd_save.h"
#include "pd_stats.h"
#include "pd_tables.h"
#include "pd_ui.h"

enum stage { PICK_A, PICK_B, LOADING, OPEN, COLLECTION };
enum tab { TAB_MONS, TAB_BAG, TAB_TRAINER, TAB_JOURNEY, TABS };
enum dialog { NONE, CONFIRM, MESSAGE, NUMBER, PICK };
enum confirm_of { C_WRITE, C_EVOLVE, C_LEAVE, C_RELEASE, C_REGISTER, C_SEEN, C_CAUGHT, C_EVENT, C_QUIT, C_TRADE_BACK, C_BRING_BACK, C_PUT_BACK, C_ADD_CARD, C_LINK };
enum number_of { N_MONEY, N_COINS, N_LEVEL, N_FRIENDSHIP, N_IV, N_EV, N_QUANTITY, N_ADD };
enum pick_of { P_NATURE, P_ITEM, P_MOVE, P_ADD_ITEM, P_BOX_MENU, P_LINK };
#define BOX_SLOTS PD_SAVE_BOX_SLOTS
#define PARTY_VIEW (-1) // side->box: the party, then the boxes 0..13
#define BUTTONS 3       // the row under the box
#define ROW_H 18
#define PICK_MAX 640 // the moves (Gen 3: 354) or a pocket's items (the 3DS games' ITEMS: ~430)
#define LABEL_LEN 28

// A row of a list (row_list): [wide] its label takes the value's place too, [right] the label takes all the value leaves.
struct row_draw { const char* label; char value[64]; bool group, muted, steps, wide, right; };

// A Pokémon's page: its rows (groups have no value and the cursor skips them).
enum row {
    R_LEVEL, R_NATURE, R_GENDER, R_SHINY, R_ABILITY, R_FRIENDSHIP, R_NICKNAME, R_ITEM, G_IVS, R_IV, G_EVS = R_IV + 6, R_EV,
    G_MOVES = R_EV + 6, R_MOVE, G_MORE = R_MOVE + 4, R_CHECK, R_COPY, R_COPY_PARTY, R_PASTE, R_RELEASE, ROW_COUNT,
};
// TRAINER's rows.
enum trainer_row { T_MONEY, T_COINS, TG_DEX, T_REGISTER, T_SEEN, T_CAUGHT, T_MISSING, TG_EVENTS, TG_GIFTS, TN_GIFTS, T_ADD_CARD, T_GIFT, T_EVENT = T_GIFT + PD_GIFTS_HELD };
#define TRAINER_ROWS (T_EVENT + PD_EVENTS)
#define MISSING_MAX 810 // the Ultra games' National Pokédex: 807
// JOURNEY's rows: the Pokémon met once, three a Day Care (the last its egg), the ones roaming, the wins, the bosses, MEMORY LINK's
// LINK A SAVE and its memories, a window's note where it has none, the titles.
enum journey_row { J_ITEMS, J_ONCE, J_CARE = J_ONCE + PD_JOURNEY_ONCE, J_ROAM = J_CARE + 6, J_FAME = J_ROAM + 6, J_BOSS = J_FAME + PD_JOURNEY_TEAMS,
                   J_LINK = J_BOSS + PD_JOURNEY_BOSSES, J_MEMORY, JN_CARE = J_MEMORY + PD_LINK_MEMORIES, JN_ROAM, JN_FAME, JN_LINKED, JN_LINK_BAD,
                   JG_ITEMS, JG_ONCE, JG_CARE, JG_ROAM, JG_FAME, JG_BOSSES, JG_LINK, J_ROWS };

struct side {
    int game;
    bool ds; // a DS, Game Boy or 3DS game's save: pd_library_saves_ds.c has it, or hands it to pd_library_saves_gb.c / _ctr.c
    struct pd_save save;
    int box;  // PARTY_VIEW or a box
    int mark; // TRADE: this side's pick (an `at`), PD_AT_NONE = none
    struct pd_trade_side trade;
};

static void step_box(struct pd_library_saves* s, int step);
static void leave(struct pd_library* l);
static void ask_write(struct pd_library_saves* s);
static int dy_of(unsigned down);
static void ask_link(struct pd_library* l, int game);
// COLLECTION (below).
static void col_open(struct pd_library* l);
static void col_back(struct pd_library* l);
static void col_keys(struct pd_library* l, unsigned down);
static void col_tap(struct pd_library* l, int hit);
static void col_read(struct pd_library* l);
static void collection_tab(struct pd_library* l, struct pd_canvas* c);
static void collection_top(struct pd_library* l, struct pd_canvas* c);
struct pd_library_saves {
    int page, stage, loadingFrames;
    struct lib_list pick;
    struct side sides[2];
    int active;         // the side the touch screen shows (TRADE)
    int tab;            // SAVE EDITOR's
    int cursor, button; // a slot of the view shown, or (button >= 0) a button under it
    int held;           // SAVE EDITOR: the Pokémon picked up (an `at`), PD_AT_NONE = none
    // A Pokémon's page: whose, the row, the list's scroll.
    int monAt, row, rowScroll;
    bool monPage;
    // Over that page: CHECK's findings, or what a pasted set would change (setLines), and how many changes it has.
    enum { NO_TEXT, CHECK_TEXT, PASTE_TEXT } textPage;
    int textScroll, pasteChanges;
    // BAG: the pocket, the row, the scroll. TRAINER: the row, the scroll.
    int pocket, bagRow, bagScroll, trainerRow, trainerScroll;
    // TRAINER > MISSING: the list (pd_missing), its other saves' games by source, the row, the scroll.
    bool missingOpen;
    int missingCount, missingRow, missingScroll, missingSources;
    int missingGames[PD_LIBRARY_MAX];
    // JOURNEY (read into [journey] as the tab opens): the row, the scroll. Its ITEMS: open, those picked up or those still there.
    int journeyRow, journeyScroll, itemRow, itemScroll;
    bool itemsOpen, itemsLeft;
    // COLLECTION: read yet, how many in all and shown, the row, its scroll, the order, SHINY ONLY, a row the list must show,
    // and whether the editor open now was opened from it (BACK goes back there).
    bool colLoaded, colShiny, colFollow, fromCollection;
    int colCount, colShown, colRow, colScroll, colOrder;
    struct pd_game names; // side 0's game, for its names and (with its ROM loaded) its icons
    bool icons;
    int dialog, confirmOf, confirmArg;
    char title[PD_GIFT_TITLE], line1[400], line2[240];
    const char *yes, *no; // the confirm's buttons
    char tradeNote[240];  // TRADE: what the last trade did (the top screen's status)
    // NUMBER: what for (and which IV / EV / stack), the digit, the value, its range.
    int numberOf, numberArg, digit, digits;
    long number, numberMin, numberMax;
    // PICK: what for, its choices (ids) and their labels, the cursor and the scroll.
    int pickOf, pickArg, pickCount, pickSelected, pickScroll;
    uint16_t pickIds[PICK_MAX];
    char pickLabels[PICK_MAX][LABEL_LEN];
    char pickTitle[64];
};

static struct pd_library_saves state;
static uint8_t written[2][PD_SAVE_MAX_SIZE];
static uint8_t readBuf[PD_SAVE_MAX_SIZE];
static struct pd_missing missing[MISSING_MAX];
static struct pd_save missingSave; // each other save in turn, read for MISSING
static struct pd_set_lines setLines;
static char pasteText[PD_SET_MAX_TEXT];
// TRAINER's WONDER CARDS, read as the tab opens and after ADD A CARD ([giftCount] -1: none to show here); the card asked about.
static struct pd_gift_held gifts[PD_GIFTS_HELD];
static int giftCount = -1;
static struct pd_gift_card giftCard;

// Which of the save tools' screens shows (a host animating between them): its stage, tab, side, a Pokémon's page, MISSING, JOURNEY's ITEMS,
// a dialog, a pick-list or a number.
uint32_t lib_saves_screen(const struct pd_library* l) {
    const struct pd_library_saves* t = l->saves;
    if (!t) return 0;
    return (uint32_t) t->stage | (uint32_t) (t->tab & 15) << 4 | (uint32_t) (t->active & 1) << 8 | (uint32_t) t->monPage << 9 |
           (uint32_t) t->missingOpen << 10 | (uint32_t) (t->monPage && t->textPage) << 27 | (uint32_t) t->itemsOpen << 28 | (uint32_t) (t->dialog & 15) << 11 | (uint32_t) (t->pickOf & 63) << 15 |
           (uint32_t) (t->numberOf & 63) << 21;
}

static struct pd_library_saves* S(struct pd_library* l) {
    if (!l->saves) l->saves = &state;
    return l->saves;
}

// A DS game's generation by its code (Black / White and their sequels: IRB, IRA, IRE, IRD).
static bool ds_gen5(const char* code) { return code[0] == 'I' && code[1] == 'R'; }

// The saves a game trades with: the GBA's, a DS generation's, the Game Boy's (the Time Capsule between its two), the 3DS's X to
// Alpha Sapphire. Sun to Ultra Moon trade with nothing here: their saves are only looked at.
enum link_group { LINK_GBA, LINK_GEN4, LINK_GEN5, LINK_GB, LINK_GEN6, LINK_GEN7 };
static enum link_group link_group(const struct pd_library_game* g) {
    if (lib_ctred_game(g)) return lib_ctred_alola(g) ? LINK_GEN7 : LINK_GEN6;
    return lib_gbed_game(g) ? LINK_GB : g->console != PD_CONSOLE_DS ? LINK_GBA : ds_gen5(g->code) ? LINK_GEN5 : LINK_GEN4;
}

static bool editable(const struct pd_library_game* g) {
    // A 32 MB game under a retail code is a CFRU / expansion hack, whose save is its own layout (0 = not measured yet).
    // A 16 MB one can be too, under the same header: Recharged Yellow's SaveBlock1, FireRed & LeafGreen+'s bag, Emerald
    // Legacy's 120-slot pocket. Only a cart the library knows as retail (by hash or its No-Intro name) opens here; one still
    // being hashed waits (the app's editor reads the hacks it knows with their own layouts: Gen3SaveReader's HACKS).
    return g->console == PD_CONSOLE_GBA && pd_save_layout_for(g->code) != NULL && g->size <= 16 * 1024 * 1024 &&
           g->named && !g->hack;
}

// The saves MISSING reads for one of [g]'s: its own kind (which of the DS games link is lib_dsed_missing_add's to say).
static enum link_group missing_group(const struct pd_library_game* g) {
    const enum link_group k = link_group(g);
    return k == LINK_GEN5 ? LINK_GEN4 : k;
}

bool lib_saves_editable(const struct pd_library* l, const struct pd_library_game* g) { return editable(g) || lib_dsed_editable(l, g); }

// The games the tool can open, in the library's order (the other side's game left out when picking a trade's second save).
static void fill_pick(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    int keep = s->pick.count ? s->pick.items[s->pick.selected] : -1;
    s->pick.count = 0;
    for (int i = 0; i < l->list.count + l->count; i++) {
        // GAMES' order first (its view), then anything that view hides.
        int game = i < l->list.count ? l->list.items[i] : i - l->list.count;
        bool seen = false;
        for (int k = 0; k < s->pick.count; k++) seen |= s->pick.items[k] == game;
        const struct pd_library_game* g = &l->games[game];
        if (seen || !lib_saves_editable(l, g)) continue;
        if (s->page == PD_PAGE_TRADE && link_group(g) == LINK_GEN7) continue;
        if (l->host && l->host->has_save && !l->host->has_save(l->host->ctx, g->file)) continue;
        if (s->stage == PICK_B && game == s->sides[0].game) continue;
        if (s->stage == PICK_B && link_group(g) != link_group(&l->games[s->sides[0].game])) continue;
        s->pick.items[s->pick.count++] = game;
    }
    s->pick.selected = 0;
    for (int i = 0; i < s->pick.count; i++)
        if (s->pick.items[i] == keep) s->pick.selected = i;
}

void lib_saves_reset(void) {
    lib_dsed_close_all();
    state.page = -1;
    state.stage = PICK_A;
    state.dialog = NONE;
    state.held = PD_AT_NONE;
    state.monPage = false;
    state.icons = false;
    memset(&state.names, 0, sizeof state.names);
}

static const struct pd_library_host* clipboard; // the host, for its copy_text and paste_text

void lib_saves_open(struct pd_library* l, int page) {
    struct pd_library_saves* s = S(l);
    clipboard = l->host;
    if (s->page == page && s->stage != PICK_A) return; // back to where it was
    memset(&s->sides[0].trade, 0, sizeof s->sides[0].trade);
    s->page = page;
    s->stage = PICK_A;
    s->dialog = NONE;
    s->held = PD_AT_NONE;
    s->monPage = false;
    s->missingOpen = false;
    s->fromCollection = false;
    s->pick.count = 0;
    s->pick.scroll = 0;
    fill_pick(l);
}

struct lib_list* lib_saves_list(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    return s->stage == PICK_A || s->stage == PICK_B ? &s->pick : NULL;
}

int* lib_saves_scroll(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    if (s->stage == COLLECTION && s->dialog == NONE) return &s->colScroll;
    if (s->stage != OPEN) return NULL;
    if (s->dialog == PICK) return &s->pickScroll;
    if (s->dialog != NONE || s->page != PD_PAGE_EDITOR) return NULL;
    if (s->monPage) return s->textPage ? &s->textScroll : &s->rowScroll;
    if (s->tab == TAB_BAG) return &s->bagScroll;
    if (s->tab == TAB_TRAINER) return &s->trainerScroll;
    if (s->tab == TAB_JOURNEY) return s->itemsOpen ? &s->itemScroll : &s->journeyScroll;
    return NULL;
}

bool lib_saves_dialog(const struct pd_library* l) { return l->saves && l->saves->dialog != NONE; }

void lib_saves_wheel(struct pd_library* l, int pixels) {
    struct pd_library_saves* s = S(l);
    struct lib_list* list = s->dialog == NONE ? lib_saves_list(l) : NULL;
    int* scroll = list ? &list->scroll : s->dialog == NONE && s->stage == OPEN && s->tab == TAB_TRAINER && s->missingOpen ? &s->missingScroll
                                                                                                                          : lib_saves_scroll(l);
    if (scroll) {
        *scroll += pixels; // the drawing keeps it in the list
        if (*scroll < 0) *scroll = 0;
        return;
    }
    static int rest; // over the boxes: the next / last one
    rest += pixels;
    if (s->stage == OPEN && s->dialog == NONE && (rest >= 48 || rest <= -48)) {
        step_box(s, rest > 0 ? 1 : -1);
        rest = 0;
    }
}

bool lib_saves_busy(const struct pd_library* l) {
    const struct pd_library_saves* s = l->saves;
    return s && (s->stage != PICK_A || s->dialog != NONE);
}

static void message(struct pd_library_saves* s, const char* title, const char* line1, const char* line2) {
    s->dialog = MESSAGE;
    snprintf(s->title, sizeof s->title, "%s", title);
    snprintf(s->line1, sizeof s->line1, "%s", line1 ? line1 : "");
    snprintf(s->line2, sizeof s->line2, "%s", line2 ? line2 : "");
}

// A save that's only looked at (Sun, Moon and the Ultra games): says so and answers true, so the change isn't begun.
static void ds_use(const struct side* side);
static bool look_only(struct pd_library_saves* s) {
    if (!s->sides[0].ds) return false;
    ds_use(&s->sides[0]);
    const char* why = lib_dsed_look_only();
    if (why) message(s, "ONLY TO LOOK AT", why, NULL);
    return why != NULL;
}

// An edit's answer: nothing to say when it went through, else why not.
static bool done_or_why(struct pd_library_saves* s, const char* why) {
    if (why) message(s, "THE GAME WOULDN'T", why, NULL);
    return !why;
}

static void confirm(struct pd_library_saves* s, int of, int arg, const char* title, const char* line1, const char* line2) {
    s->dialog = CONFIRM;
    s->confirmOf = of;
    s->confirmArg = arg;
    s->yes = "YES";
    s->no = "NO";
    snprintf(s->title, sizeof s->title, "%s", title);
    snprintf(s->line1, sizeof s->line1, "%s", line1 ? line1 : "");
    snprintf(s->line2, sizeof s->line2, "%s", line2 ? line2 : "");
}

// --- names ---

static const char* species_text(struct pd_library_saves* s, int species, char* buf, size_t len) {
    return pd_species_name(&s->names, species, buf, len);
}

static const char* move_text(struct pd_library_saves* s, int move, char* buf, size_t len) {
    if (!move) return "-";
    return pd_move_name(&s->names, move, buf, len);
}

static const char* item_text(struct pd_library_saves* s, int item, char* buf, size_t len) {
    if (!item) return "NONE";
    const char* name = pd_item_name(&s->names, item);
    if (name && name[0]) snprintf(buf, len, "%s", name);
    else snprintf(buf, len, pd_tr("ITEM %d"), item);
    return buf;
}

static const char* money_text(long v, char* buf, size_t len) {
    char n[24];
    pd_ui_format_money(v, n, sizeof n);
    snprintf(buf, len, "$%s", n);
    return buf;
}

// --- opening a save ---

// Reads the side's save; false (with the reason shown) if it isn't one the tools can open.
static bool open_side(struct pd_library* l, int i, int game) {
    struct pd_library_saves* s = S(l);
    const struct pd_library_game* g = &l->games[game];
    const struct pd_library_host* h = l->host;
    struct side* side = &s->sides[i];
    side->game = game;
    side->box = 0;
    side->mark = PD_AT_NONE;
    side->ds = g->console != PD_CONSOLE_GBA;
    if (side->ds) {
        lib_dsed_use(i);
        const char* why = lib_dsed_load(l, game);
        if (why) {
            message(s, "CAN'T OPEN IT", why, NULL);
            return false;
        }
        side->box = lib_dsed_current_box();
        return true;
    }
    long n = h && h->read_save ? h->read_save(h->ctx, g->file, readBuf, sizeof readBuf) : -1;
    if (n <= 0) {
        message(s, "NO SAVE", "This game has no save yet.", "Save once in the game first.");
        return false;
    }
    const char* why = pd_save_parse(&side->save, readBuf, (size_t) n, pd_save_layout_for(g->code));
    if (!why) why = pd_save_mismatch(&side->save);
    if (why) {
        message(s, "CAN'T OPEN IT", why, NULL);
        return false;
    }
    side->box = pd_save_current_box(&side->save);
    side->trade.save = &side->save;
    side->trade.label = g->title;
    snprintf(side->trade.code, sizeof side->trade.code, "%s", g->code);
    return true;
}

// The names (and with its ROM, the icons) come from side 0's game: the Gen 3 games share their species, moves and items.
static void load_names(struct pd_library* l, int game) {
    struct pd_library_saves* s = S(l);
    const struct pd_library_host* h = l->host;
    const struct pd_library_game* g = &l->games[game];
    uint8_t header[0xC0] = { 0 };
    if (h && h->read_rom) h->read_rom(h->ctx, g->file, 0, header, sizeof header);
    size_t size = 0;
    const uint8_t* rom = h && h->load_rom ? h->load_rom(h->ctx, g->file, &size) : NULL;
    pd_game_detect(&s->names, rom ? rom : header, rom ? size : (size_t) g->size);
    s->names.rom = rom;
    s->names.romSize = rom ? size : 0;
    s->icons = rom != NULL;
}

static void picked(struct pd_library* l, int game) {
    struct pd_library_saves* s = S(l);
    int i = s->stage == PICK_B ? 1 : 0;
    if (!open_side(l, i, game)) return;
    if (s->page == PD_PAGE_TRADE && i == 0) {
        s->stage = PICK_B;
        fill_pick(l);
        s->pick.scroll = 0;
        return;
    }
    // The ROM is read after a frame showing LOADING (a 16 MB file takes a few seconds off the SD card).
    s->stage = LOADING;
    s->loadingFrames = 0;
    s->active = 0;
    s->tab = TAB_MONS;
    s->cursor = 0;
    s->button = -1;
    s->held = PD_AT_NONE;
    s->monPage = false;
    s->missingOpen = false;
    s->itemsOpen = false;
    s->pocket = PD_BAG_ITEMS;
    s->bagRow = s->bagScroll = s->trainerScroll = 0;
    s->trainerRow = T_MONEY;
}

void lib_saves_tick(struct pd_library* l) {
    struct pd_library_saves* s = l->saves;
    // COLLECTION reads every save a frame after showing that it does.
    if (s && s->stage == COLLECTION && !s->colLoaded && ++s->loadingFrames >= 2) col_read(l);
    if (!s || s->stage != LOADING || ++s->loadingFrames < 2) return;
    if (s->sides[0].ds) {
        for (int i = s->page == PD_PAGE_TRADE ? 1 : 0; i >= 0; i--) {
            lib_dsed_use(i);
            lib_dsed_cart(l, s->sides[i].game);
        }
    } else load_names(l, s->sides[0].game);
    s->stage = OPEN;
    l->dirty = true;
}

// --- the party / box view ---

static struct side* active_side(struct pd_library_saves* s) {
    return &s->sides[s->page == PD_PAGE_TRADE ? s->active : 0];
}

// What a place of the view holds, from either kind of save (a DS one's through pd_library_saves_ds.c).
struct slot_view { bool egg; int level; char name[40]; struct pd_mon m; };

// The DS editor's calls act on this side's save.
static void ds_use(const struct side* side) {
    if (side->ds) lib_dsed_use((int) (side - state.sides));
}

static bool slot_at(struct side* side, int at, struct slot_view* v) {
    ds_use(side);
    if (side->ds) {
        struct lib_ds_view d;
        if (!lib_dsed_mon(at, &d)) return false;
        v->egg = d.egg;
        v->level = d.level;
        snprintf(v->name, sizeof v->name, "%s", d.name);
        return true;
    }
    if (!pd_save_mon_at(&side->save, at, &v->m)) return false;
    v->egg = v->m.egg;
    v->level = v->m.level;
    snprintf(v->name, sizeof v->name, "%.23s", v->m.nickname);
    return true;
}

static int side_party_count(struct side* side) {
    ds_use(side);
    return side->ds ? lib_dsed_party_count() : pd_save_party_count(&side->save);
}

static bool side_changed(struct side* side) {
    ds_use(side);
    return side->ds ? lib_dsed_changed() : pd_save_changed(&side->save);
}

// A box's places: 30 in rows of six, a Game Boy game's 20 in rows of five.
static int box_slots(const struct side* side) {
    ds_use(side);
    return side->ds ? lib_dsed_traits()->boxSlots : BOX_SLOTS;
}
static int view_cols(const struct side* side) { return side->box == PARTY_VIEW ? 2 : box_slots(side) == 20 ? 5 : 6; }
static int view_rows(const struct side* side) { return side->box == PARTY_VIEW ? 3 : box_slots(side) / view_cols(side); }
static int view_slots(const struct side* side) { return view_cols(side) * view_rows(side); }

static int at_of(const struct side* side, int slot) {
    return side->box == PARTY_VIEW ? PD_AT_PARTY(slot) : PD_AT_BOX(side->box, slot);
}

static int cursor_at(struct pd_library_saves* s) {
    return s->button >= 0 ? PD_AT_NONE : at_of(active_side(s), s->cursor);
}

static void step_box(struct pd_library_saves* s, int step) {
    struct side* side = active_side(s);
    ds_use(side);
    // PARTY, BOX 1 .. BOX 14, round again.
    int n = (side->ds ? lib_dsed_boxes() : PD_SAVE_BOXES) + 1, i = side->box + 1;
    side->box = (i + step + n) % n - 1;
    if (s->cursor >= view_slots(side)) s->cursor = view_slots(side) - 1;
}

static void move_cursor(struct pd_library_saves* s, int dx, int dy) {
    struct side* side = active_side(s);
    int cols = view_cols(side), rows = view_rows(side);
    if (s->button >= 0) {
        if (dy < 0) {
            s->cursor = (rows - 1) * cols + s->button * cols / BUTTONS;
            s->button = -1;
        } else if (dx) s->button = (s->button + dx + BUTTONS) % BUTTONS;
        return;
    }
    int col = s->cursor % cols, row = s->cursor / cols;
    if (dx) col = (col + dx + cols) % cols;
    if (dy) {
        row += dy;
        if (row >= rows) {
            s->button = col * BUTTONS / cols;
            return;
        }
        if (row < 0) row = rows - 1;
    }
    s->cursor = row * cols + col;
}

// --- writing ---

// A DS save (SAVE EDITOR only): built by pd_ds_save.c, written by the host the same way.
// DS saves (the editor's one, TRADE SAVES' two): built by pd_ds_save.c, written by the host together, all or none.
static bool write_ds(struct pd_library* l, int n) {
    struct pd_library_saves* s = S(l);
    const struct pd_library_host* h = l->host;
    uint8_t* bytes[2] = { NULL, NULL };
    size_t len[2] = { 0, 0 };
    const char* files[2];
    const uint8_t* all[2];
    long lens[2];
    for (int i = 0; i < n; i++) {
        lib_dsed_use(i);
        const char* why = lib_dsed_build(&bytes[i], &len[i]);
        if (why) {
            message(s, "NOT WRITTEN", why, n > 1 ? "Both saves are as they were." : "The save is as it was.");
            free(bytes[0]);
            lib_dsed_use(0);
            return false;
        }
        files[i] = l->games[s->sides[i].game].file;
        all[i] = bytes[i];
        lens[i] = (long) len[i];
    }
    char reason[96] = "";
    bool ok = h && h->write_saves && h->write_saves(h->ctx, n, files, all, lens, reason, sizeof reason);
    for (int i = 0; i < n; i++) {
        lib_dsed_use(i);
        if (ok) lib_dsed_written(bytes[i], len[i]);
        free(bytes[i]);
    }
    lib_dsed_use(0);
    if (!ok)
        message(s, "NOT WRITTEN", reason[0] ? reason : "The SD card didn't take it.", n > 1 ? "Both saves are as they were." : "The save is as it was.");
    return ok;
}

static bool write_sides(struct pd_library* l, int n) {
    struct pd_library_saves* s = S(l);
    const struct pd_library_host* h = l->host;
    if (s->sides[0].ds) return write_ds(l, n);
    const char* files[2];
    const uint8_t* bytes[2];
    long lens[2];
    for (int i = 0; i < n; i++) {
        struct side* side = &s->sides[i];
        const char* why = pd_save_build(&side->save, written[i]);
        if (why) {
            message(s, "NOT WRITTEN", why, "The save is as it was.");
            return false;
        }
        files[i] = l->games[side->game].file;
        bytes[i] = written[i];
        lens[i] = (long) side->save.rawLen;
    }
    char why[96] = "";
    if (!h || !h->write_saves || !h->write_saves(h->ctx, n, files, bytes, lens, why, sizeof why)) {
        message(s, "NOT WRITTEN", why[0] ? why : "The SD card didn't take it.", "The save is as it was.");
        return false;
    }
    // What was written is the save now: the next edit starts from it.
    for (int i = 0; i < n; i++) {
        struct side* side = &s->sides[i];
        int box = side->box;
        pd_save_parse(&side->save, written[i], side->save.rawLen, side->save.f);
        side->box = box;
    }
    return true;
}

static void ask_write(struct pd_library_saves* s) {
    if (look_only(s)) return;
    if (side_changed(&s->sides[0]))
        confirm(s, C_WRITE, 0, "SAVE", "Write these changes to the save?", "A backup of it is kept first.");
    else message(s, "NOTHING CHANGED", "Change a Pokémon, the bag or the trainer", "first.");
}

// --- the number window ---

static void edit_number(struct pd_library_saves* s, int of, int arg, long value, long min, long max) {
    s->dialog = NUMBER;
    s->numberOf = of;
    s->numberArg = arg;
    s->numberMin = min;
    s->numberMax = max;
    s->number = value;
    s->digits = 1;
    for (long m = max; m >= 10; m /= 10) s->digits++;
    s->digit = s->digits - 1;
}

static void number_step(struct pd_library_saves* s, int digit, int step) {
    long p = 1;
    for (int i = 0; i < s->digits - 1 - digit; i++) p *= 10;
    long d = s->number / p % 10, next = (d + step + 10) % 10;
    s->number += (next - d) * p;
    if (s->number > s->numberMax) s->number = s->numberMax;
}

static const char* const STAT_NAMES[6] = { "HP", "ATTACK", "DEFENSE", "SPEED", "SP. ATK", "SP. DEF" };

// A stat's name on this save's pages (Gen 1's one Special).
static const char* stat_name(const struct pd_library_saves* s, int i) {
    return i == 4 && s->sides[0].ds && lib_dsed_traits()->oneSpecial ? "SPECIAL" : STAT_NAMES[i];
}

static const char* number_title(const struct pd_library_saves* s) {
    static char buf[48];
    const bool dvs = s->sides[0].ds && lib_dsed_traits()->dvs;
    switch (s->numberOf) {
    case N_MONEY: return "MONEY";
    case N_COINS: return "COINS";
    case N_LEVEL: return "LEVEL";
    case N_FRIENDSHIP: return "FRIENDSHIP";
    case N_IV: snprintf(buf, sizeof buf, pd_tr(dvs ? "%s DV" : "%s IV"), stat_name(s, s->numberArg)); return buf;
    case N_EV: snprintf(buf, sizeof buf, pd_tr(dvs ? "%s EXP" : "%s EV"), stat_name(s, s->numberArg)); return buf;
    default: return "HOW MANY";
    }
}

static void number_done(struct pd_library_saves* s, bool ok) {
    s->dialog = NONE;
    if (!ok) return;
    struct pd_save* sv = &s->sides[0].save;
    long v = s->number;
    if (v < s->numberMin || v > s->numberMax) {
        char line[64];
        snprintf(line, sizeof line, pd_tr("From %ld to %ld."), s->numberMin, s->numberMax);
        message(s, "NOT THAT ONE", line, NULL);
        return;
    }
    int at = s->monAt, ivs[6], evs[6];
    struct pd_box_mon m;
    struct lib_ds_page dp;
    if (s->sides[0].ds && s->numberOf >= N_LEVEL && s->numberOf <= N_EV) {
        if (!lib_dsed_page(at, &dp)) return;
        if (s->numberOf == N_LEVEL) done_or_why(s, lib_dsed_set_level(at, (int) v));
        else if (s->numberOf == N_FRIENDSHIP) done_or_why(s, lib_dsed_set_friendship(at, (int) v));
        else if (s->numberOf == N_IV) {
            dp.ivs[s->numberArg] = (int) v;
            done_or_why(s, lib_dsed_set_ivs(at, dp.ivs));
        } else {
            dp.evs[s->numberArg] = (int) v;
            done_or_why(s, lib_dsed_set_evs(at, dp.evs));
        }
        return;
    }
    switch (s->numberOf) {
    case N_MONEY:
        if (s->sides[0].ds) done_or_why(s, lib_dsed_set_money(v));
        else pd_save_set_money(sv, v);
        break;
    case N_COINS: pd_save_set_coins(sv, (int) v); break;
    case N_LEVEL: done_or_why(s, pd_save_set_level(sv, at, (int) v)); break;
    case N_FRIENDSHIP: done_or_why(s, pd_save_set_friendship(sv, at, (int) v)); break;
    case N_IV:
        pd_save_record_at(sv, at, &m);
        pd_box_mon_ivs(&m, ivs);
        ivs[s->numberArg] = (int) v;
        done_or_why(s, pd_save_set_ivs(sv, at, ivs));
        break;
    case N_EV:
        pd_save_record_at(sv, at, &m);
        pd_box_mon_evs(&m, evs);
        evs[s->numberArg] = (int) v;
        done_or_why(s, pd_save_set_evs(sv, at, evs));
        break;
    case N_QUANTITY:
        if (s->sides[0].ds) done_or_why(s, lib_dsed_set_count(s->pocket, s->numberArg, (int) v));
        else done_or_why(s, pd_save_set_quantity(sv, (enum pd_save_pocket) s->pocket, s->numberArg, (int) v));
        break;
    case N_ADD:
        if (s->sides[0].ds) done_or_why(s, lib_dsed_add(s->pocket, s->numberArg, (int) v));
        else done_or_why(s, pd_save_add_item(sv, (enum pd_save_pocket) s->pocket, s->numberArg, (int) v));
        break;
    }
}

// --- pick-lists ---

static int cmp_labels(const void* a, const void* b) {
    int ia = *(const int*) a, ib = *(const int*) b;
    return strcmp(state.pickLabels[ia], state.pickLabels[ib]);
}

// Sorts the pick-list's choices by their labels, keeping the first [first] where they are (NONE).
static void sort_pick(struct pd_library_saves* s, int first) {
    static int order[PICK_MAX];
    static uint16_t ids[PICK_MAX];
    static char labels[PICK_MAX][LABEL_LEN];
    int n = s->pickCount - first;
    for (int i = 0; i < n; i++) order[i] = first + i;
    qsort(order, (size_t) n, sizeof order[0], cmp_labels);
    for (int i = 0; i < n; i++) {
        ids[i] = s->pickIds[order[i]];
        memcpy(labels[i], s->pickLabels[order[i]], LABEL_LEN);
    }
    for (int i = 0; i < n; i++) {
        s->pickIds[first + i] = ids[i];
        memcpy(s->pickLabels[first + i], labels[i], LABEL_LEN);
    }
}

static void pick_add(struct pd_library_saves* s, int id, const char* label) {
    if (s->pickCount >= PICK_MAX) return;
    s->pickIds[s->pickCount] = (uint16_t) id;
    snprintf(s->pickLabels[s->pickCount], LABEL_LEN, "%s", label);
    s->pickCount++;
}

static void open_pick(struct pd_library_saves* s, int of, int arg, const char* title, int current) {
    s->dialog = PICK;
    s->pickOf = of;
    s->pickArg = arg;
    snprintf(s->pickTitle, sizeof s->pickTitle, "%s", title);
    s->pickSelected = 0;
    for (int i = 0; i < s->pickCount; i++)
        if (s->pickIds[i] == current) s->pickSelected = i;
    s->pickScroll = s->pickSelected * ROW_H - 3 * ROW_H;
}

static void pick_item_ds(struct pd_library_saves* s) {
    struct lib_ds_page p;
    if (!lib_dsed_page(s->monAt, &p)) return;
    if (lib_dsed_is_mail(p.heldItem)) {
        message(s, "MAIL", "A Pokémon keeps its mail: take it off in", "the game.");
        return;
    }
    static uint16_t items[PICK_MAX];
    int n = lib_dsed_holdable(items, PICK_MAX - 2);
    char name[LABEL_LEN];
    s->pickCount = 0;
    pick_add(s, 0, "NONE");
    bool listed = p.heldItem == 0;
    for (int i = 0; i < n; i++) {
        pick_add(s, items[i], lib_dsed_item_name(items[i], name, sizeof name));
        listed |= items[i] == p.heldItem;
    }
    if (!listed) pick_add(s, p.heldItem, lib_dsed_item_name(p.heldItem, name, sizeof name)); // what it holds stays offered
    sort_pick(s, 1);
    open_pick(s, P_ITEM, 0, "ITEM", p.heldItem);
}

static void pick_item(struct pd_library_saves* s) {
    if (s->sides[0].ds) {
        pick_item_ds(s);
        return;
    }
    struct pd_box_mon m;
    if (!pd_save_record_at(&s->sides[0].save, s->monAt, &m)) return;
    if (pd_save_is_mail(pd_box_mon_item(&m))) {
        message(s, "MAIL", "A Pokémon keeps its mail: take it off in", "the game.");
        return;
    }
    static uint16_t items[400];
    int n = pd_save_holdable(&s->sides[0].save, items, 400);
    char name[LABEL_LEN];
    s->pickCount = 0;
    pick_add(s, 0, "NONE");
    int now = pd_box_mon_item(&m);
    bool listed = now == 0;
    for (int i = 0; i < n; i++) {
        pick_add(s, items[i], item_text(s, items[i], name, sizeof name));
        listed |= items[i] == now;
    }
    if (!listed) pick_add(s, now, item_text(s, now, name, sizeof name)); // what it holds stays offered
    sort_pick(s, 1);
    open_pick(s, P_ITEM, 0, "ITEM", now);
}

// A DS Pokémon's MOVE n: the moves it knows or could learn by the cart, none twice (Gen4Save.setMoves' rule).
static void pick_move_ds(struct pd_library_saves* s, int slot) {
    struct lib_ds_page p;
    if (!lib_dsed_page(s->monAt, &p)) return;
    static uint16_t learn[1024];
    int n = lib_dsed_learnable(s->monAt, learn, 1024), count = 0;
    for (int i = 0; i < 4; i++) count += p.moves[i] != 0;
    s->pickCount = 0;
    if (p.moves[slot] && count > 1) pick_add(s, 0, "FORGET IT");
    for (int i = -4; i < n && s->pickCount < PICK_MAX; i++) {
        int mv = i < 0 ? p.moves[i + 4] : learn[i];
        if (!mv) continue;
        bool listed = false;
        for (int k = 0; k < s->pickCount && !listed; k++) listed = s->pickIds[k] == mv;
        for (int k = 0; k < 4 && !listed; k++) listed = k != slot && p.moves[k] == mv;
        if (!listed) pick_add(s, mv, lib_dsed_move_name(mv));
    }
    sort_pick(s, s->pickCount && s->pickIds[0] == 0 ? 1 : 0);
    char title[24];
    snprintf(title, sizeof title, pd_tr("MOVE %d"), slot + 1);
    open_pick(s, P_MOVE, slot, title, p.moves[slot]);
}

static void pick_move(struct pd_library_saves* s, int slot) {
    if (s->sides[0].ds) {
        pick_move_ds(s, slot);
        return;
    }
    struct pd_box_mon m;
    if (!pd_save_record_at(&s->sides[0].save, s->monAt, &m)) return;
    uint8_t learn[(PD_SAVE_LAST_MOVE + 8) / 8];
    pd_save_learnable(&s->sides[0].save, s->monAt, learn);
    int known[4], count = 0;
    for (int i = 0; i < 4; i++) {
        known[i] = pd_box_mon_move(&m, i);
        count += known[i] != 0;
    }
    char name[LABEL_LEN];
    s->pickCount = 0;
    // FORGET IT (never the last one), then the moves it knows or can learn, none twice.
    if (known[slot] && count > 1) pick_add(s, 0, "FORGET IT");
    for (int mv = 1; mv <= PD_SAVE_LAST_MOVE; mv++) {
        bool knows = false, other = false;
        for (int i = 0; i < 4; i++) {
            knows |= known[i] == mv;
            other |= known[i] == mv && i != slot;
        }
        if (other || (!knows && !(learn[mv / 8] >> (mv % 8) & 1))) continue;
        pick_add(s, mv, move_text(s, mv, name, sizeof name));
    }
    sort_pick(s, s->pickCount && s->pickIds[0] == 0 ? 1 : 0);
    char title[24];
    snprintf(title, sizeof title, pd_tr("MOVE %d"), slot + 1);
    open_pick(s, P_MOVE, slot, title, known[slot]);
}

static void pick_nature(struct pd_library_saves* s) {
    struct lib_ds_page p;
    if (s->sides[0].ds) {
        if (!lib_dsed_page(s->monAt, &p)) return;
        s->pickCount = 0;
        for (int i = 0; i < 25; i++) pick_add(s, i, pd_nature_names[i]);
        open_pick(s, P_NATURE, 0, "NATURE", p.nature);
        return;
    }
    struct pd_box_mon m;
    if (!pd_save_record_at(&s->sides[0].save, s->monAt, &m)) return;
    s->pickCount = 0;
    for (int i = 0; i < 25; i++) pick_add(s, i, pd_nature_names[i]);
    open_pick(s, P_NATURE, 0, "NATURE", (int) (pd_box_mon_personality(&m) % 25));
}

// A DS save's ADD AN ITEM: what the cart files in this pocket (pd_ds_cart_item_pocket), not held yet.
static void pick_add_item_ds(struct pd_library_saves* s) {
    if (look_only(s)) return;
    if (!strcmp(lib_dsed_pocket_name(s->pocket), "KEY ITEMS")) {
        message(s, "KEY ITEMS", "Key items come from the story: they aren't", "added here.");
        return;
    }
    if (lib_dsed_pocket_full(s->pocket)) {
        message(s, "POCKET FULL", "Take something out of this pocket first.", NULL);
        return;
    }
    static uint16_t items[PICK_MAX];
    int n = lib_dsed_addable(s->pocket, items, PICK_MAX);
    if (!n) {
        message(s, "NOTHING TO ADD", "This pocket holds every item the game", "files in it.");
        return;
    }
    char name[LABEL_LEN];
    s->pickCount = 0;
    for (int i = 0; i < n; i++) pick_add(s, items[i], lib_dsed_item_name(items[i], name, sizeof name));
    if (strcmp(lib_dsed_pocket_name(s->pocket), "TMs & HMs")) sort_pick(s, 0); // TMs keep their numbers' order
    open_pick(s, P_ADD_ITEM, 0, "ADD AN ITEM", -1);
}

static void pick_add_item(struct pd_library_saves* s) {
    if (s->sides[0].ds) {
        pick_add_item_ds(s);
        return;
    }
    struct pd_save* sv = &s->sides[0].save;
    enum pd_save_pocket p = (enum pd_save_pocket) s->pocket;
    if (p == PD_BAG_KEY) {
        message(s, "KEY ITEMS", "Key items come from the story: they aren't", "added here. The events are on TRAINER.");
        return;
    }
    struct pd_stack st[64];
    if (pd_save_pocket(sv, p, st, 64) >= pd_save_pocket_slots(sv, p)) {
        message(s, "POCKET FULL", "Take something out of this pocket first.", NULL);
        return;
    }
    static uint16_t items[400];
    int n = pd_save_addable(sv, p, items, 400);
    if (!n) {
        message(s, "NOTHING TO ADD", "This pocket holds every item the game", "files in it.");
        return;
    }
    char name[LABEL_LEN];
    s->pickCount = 0;
    for (int i = 0; i < n; i++) pick_add(s, items[i], item_text(s, items[i], name, sizeof name));
    if (p != PD_BAG_TMHM) sort_pick(s, 0); // TMs keep their numbers' order
    open_pick(s, P_ADD_ITEM, 0, "ADD AN ITEM", -1);
}

// A DS save's BOX: rename and sort a box, and (on the party too) UNDO ALL.
static void pick_box_menu_ds(struct pd_library_saves* s) {
    if (look_only(s)) return;
    struct side* side = active_side(s);
    s->pickCount = 0;
    if (side->box != PARTY_VIEW) {
        if (lib_dsed_traits()->boxNames) pick_add(s, 0, "RENAME THE BOX");
        pick_add(s, 1, "SORT BY POKéDEX NUMBER");
        pick_add(s, 2, "SORT BY LEVEL");
        pick_add(s, 3, "SORT BY NAME");
    }
    if (lib_dsed_changed()) pick_add(s, 4, "UNDO ALL");
    if (!s->pickCount) {
        message(s, "THE PARTY", "Sort and rename are for the PC's boxes.", "Move a Pokémon with A.");
        return;
    }
    char name[48] = "THE PARTY";
    if (side->box != PARTY_VIEW) lib_dsed_box_name(side->box, name, sizeof name);
    open_pick(s, P_BOX_MENU, 0, name, -1);
}

static void pick_box_menu(struct pd_library_saves* s) {
    struct side* side = active_side(s);
    if (side->ds) {
        pick_box_menu_ds(s);
        return;
    }
    if (side->box == PARTY_VIEW) {
        message(s, "THE PARTY", "Sort and rename are for the PC's boxes.", "Move a Pokémon with A.");
        return;
    }
    s->pickCount = 0;
    pick_add(s, 0, "RENAME THE BOX");
    pick_add(s, 1, "SORT BY POKéDEX NUMBER");
    pick_add(s, 2, "SORT BY LEVEL");
    pick_add(s, 3, "SORT BY NAME");
    char name[16];
    pd_save_box_name(&side->save, side->box, name, sizeof name);
    open_pick(s, P_BOX_MENU, 0, name, -1);
}

static bool typedBox; // the last name asked for was a box's
static void type_name(struct pd_library* l, bool box) {
    typedBox = box;
    struct pd_library_saves* s = S(l);
    const struct pd_library_host* h = l->host;
    struct pd_save* sv = &s->sides[0].save;
    char initial[64], out[96], hint[64];
    struct lib_ds_page dp;
    if (box && s->sides[0].ds) lib_dsed_box_name(s->sides[0].box, initial, sizeof initial);
    else if (box) pd_save_box_name(sv, s->sides[0].box, initial, sizeof initial);
    else if (s->sides[0].ds) {
        if (!lib_dsed_page(s->monAt, &dp)) return;
        snprintf(initial, sizeof initial, "%s", dp.nickname);
    } else {
        struct pd_mon m;
        pd_save_mon_at(sv, s->monAt, &m);
        snprintf(initial, sizeof initial, "%s", m.nickname);
    }
    if (!h || !h->edit_text) {
        message(s, "NO KEYBOARD", "Names can't be typed here.", NULL);
        return;
    }
    const struct lib_ds_traits* t = s->sides[0].ds ? lib_dsed_traits() : NULL;
    int most = !t ? 0 : box ? t->boxNameMost : t->nicknameMost;
    if (most) {
        char n[8];
        snprintf(n, sizeof n, "%d", most);
        pd_trf(hint, sizeof hint, box ? "Box name ({0} letters)" : "Nickname ({0} letters)", n, NULL, NULL, NULL);
    } else {
        most = box ? 8 : 10;
        snprintf(hint, sizeof hint, "%s", box ? "Box name (8 letters)" : "Nickname (10 letters)");
    }
    if (!h->edit_text(h->ctx, hint, initial, most, out, sizeof out)) return;
    if (box && s->sides[0].ds) done_or_why(s, lib_dsed_rename_box(s->sides[0].box, out));
    else if (s->sides[0].ds) done_or_why(s, lib_dsed_set_nickname(s->monAt, out));
    else done_or_why(s, box ? pd_save_rename_box(sv, s->sides[0].box, out) : pd_save_set_nickname(sv, s->monAt, out));
}

void lib_saves_typed(struct pd_library* l) { type_name(l, typedBox); }

static void pick_done(struct pd_library* l, bool ok) {
    struct pd_library_saves* s = S(l);
    s->dialog = NONE;
    if (!ok || s->pickSelected < 0 || s->pickSelected >= s->pickCount) return;
    struct pd_save* sv = &s->sides[0].save;
    int id = s->pickIds[s->pickSelected];
    switch (s->pickOf) {
    case P_NATURE:
        if (s->sides[0].ds) done_or_why(s, lib_dsed_set_nature(s->monAt, id));
        else done_or_why(s, pd_save_reroll(sv, s->monAt, id, -1, -1, -1));
        break;
    case P_ITEM:
        if (s->sides[0].ds) done_or_why(s, lib_dsed_set_item(s->monAt, id));
        else done_or_why(s, pd_save_set_held_item(sv, s->monAt, id));
        break;
    case P_MOVE: {
        if (s->sides[0].ds) {
            struct lib_ds_page p;
            int moves[4], n = 0;
            if (!lib_dsed_page(s->monAt, &p)) break;
            for (int i = 0; i < 4; i++) {
                int mv = i == s->pickArg ? id : p.moves[i];
                if (mv) moves[n++] = mv;
            }
            done_or_why(s, lib_dsed_set_moves(s->monAt, moves, n));
            break;
        }
        struct pd_box_mon m;
        pd_save_record_at(sv, s->monAt, &m);
        int moves[4], n = 0;
        for (int i = 0; i < 4; i++) {
            int mv = i == s->pickArg ? id : pd_box_mon_move(&m, i);
            if (mv) moves[n++] = mv;
        }
        done_or_why(s, pd_save_set_moves(sv, s->monAt, moves, n));
        break;
    }
    case P_ADD_ITEM: {
        int most = s->sides[0].ds ? lib_dsed_add_most(s->pocket, id) : pd_save_stack_max(sv, (enum pd_save_pocket) s->pocket, id);
        if (most <= 1 && s->sides[0].ds) done_or_why(s, lib_dsed_add(s->pocket, id, 1)); // a Gen 5 TM: one, nothing to ask
        else edit_number(s, N_ADD, id, 1, 1, most);
        break;
    }
    case P_LINK:
        ask_link(l, id);
        break;
    case P_BOX_MENU:
        if (id == 0) type_name(l, true);
        else if (id == 4) confirm(s, C_LEAVE, 1, "UNDO ALL", "Drop every change since the last save?", NULL);
        else if (s->sides[0].ds) lib_dsed_sort_box(s->sides[0].box, id - 1);
        else pd_save_sort_box(sv, s->sides[0].box, id == 1 ? PD_SORT_DEX : id == 2 ? PD_SORT_LEVEL : PD_SORT_NAME);
        break;
    }
}

// --- a Pokémon's page ---

static bool row_shown(const struct pd_library_saves* s, int r) {
    if (r == R_COPY || r == R_COPY_PARTY) {
        if (!clipboard || !clipboard->copy_text) return false;
        return r == R_COPY || (PD_AT_IS_PARTY(s->monAt) && (s->sides[0].ds ? lib_dsed_party_count() : pd_save_party_count(&s->sides[0].save)) > 1);
    }
    if (r == R_PASTE) return clipboard && clipboard->paste_text;
    if (s->sides[0].ds) { // what this game's Pokémon have (RELEASE is under the boxes)
        const struct lib_ds_traits* t = lib_dsed_traits();
        if (t->oneSpecial && (r == R_IV + 5 || r == R_EV + 5)) return false;
        return r == R_NATURE ? t->nature : r == R_GENDER ? t->gender : r == R_SHINY ? t->shiny : r == R_ABILITY ? t->ability :
               r == R_FRIENDSHIP ? t->friendship : r == R_ITEM ? t->item : r != R_RELEASE;
    }
    return r != R_RELEASE || !PD_AT_IS_PARTY(s->monAt);
}

static bool row_group(int r) { return r == G_IVS || r == G_EVS || r == G_MOVES || r == G_MORE; }

static const char* mon_editable(struct pd_library_saves* s, int at) {
    return s->sides[0].ds ? lib_dsed_page_editable(at) : pd_save_editable(&s->sides[0].save, at);
}

static void open_mon_page(struct pd_library_saves* s, int at) {
    if (at == PD_AT_NONE) return;
    const char* why = mon_editable(s, at);
    if (why) {
        message(s, "NOT THIS ONE", why, NULL);
        return;
    }
    s->monAt = at;
    s->monPage = true;
    s->textPage = NO_TEXT;
    s->row = R_LEVEL;
    s->rowScroll = 0;
}

// --- MORE: CHECK, COPY AS TEXT, COPY THE PARTY, PASTE A SET ---

static struct pd_save* gba_save(struct pd_library_saves* s) { return s->sides[0].ds ? NULL : &s->sides[0].save; }

static void open_check(struct pd_library_saves* s) {
    struct pd_set_mon m;
    if (!lib_set_mon(gba_save(s), &s->names, s->monAt, &m)) return;
    pd_set_check(&m, &setLines);
    s->textPage = CHECK_TEXT;
    s->textScroll = 0;
}

static void copy_sets(struct pd_library_saves* s, bool party) {
    static char text[6 * 700];
    struct pd_set_mon m;
    size_t n = 0;
    const int count = !party ? 1 : s->sides[0].ds ? lib_dsed_party_count() : pd_save_party_count(&s->sides[0].save);
    text[0] = 0;
    for (int i = 0; i < count; i++) {
        const int at = party ? PD_AT_PARTY(i) : s->monAt;
        if (!lib_set_mon(gba_save(s), &s->names, at, &m) || m.egg || m.badEgg) continue;
        if (n) n += (size_t) snprintf(text + n, sizeof text - n, "\n");
        n += pd_set_write(&m, text + n, sizeof text - n);
    }
    const bool ok = n && clipboard->copy_text(clipboard->ctx, text);
    message(s, party ? "COPY THE PARTY" : "COPY AS TEXT", ok ? "Copied" : "It couldn't be copied.", NULL);
}

// Asks about the set in the clipboard: what would change and what this game wouldn't take. Nothing is changed yet.
static void open_paste(struct pd_library_saves* s) {
    if (look_only(s)) return;
    if (!clipboard->paste_text(clipboard->ctx, pasteText, sizeof pasteText)) pasteText[0] = 0;
    const char* why = lib_set_paste(gba_save(s), &s->names, s->monAt, pasteText, false, &setLines, &s->pasteChanges);
    if (why) {
        message(s, "PASTE A SET", why, NULL);
        return;
    }
    s->textPage = PASTE_TEXT;
    s->textScroll = 0;
}

static void text_done(struct pd_library_saves* s, bool yes) {
    const bool put = yes && s->textPage == PASTE_TEXT && s->pasteChanges;
    s->textPage = NO_TEXT;
    if (!put) return;
    const char* why = lib_set_paste(gba_save(s), &s->names, s->monAt, pasteText, true, &setLines, &s->pasteChanges);
    message(s, "PASTE A SET", why ? why : "The set is in. SAVE keeps it", NULL);
}

static bool more_act(struct pd_library_saves* s, int r) {
    if (r == R_CHECK) open_check(s);
    else if (r == R_COPY || r == R_COPY_PARTY) copy_sets(s, r == R_COPY_PARTY);
    else if (r == R_PASTE) open_paste(s);
    else return false;
    return true;
}

// Those rows as they're drawn: their words take the whole line.
static bool more_row(struct row_draw* d, int r) {
    if (r == G_MORE) d->label = "MORE";
    else if (r == R_CHECK) d->label = "CHECK";
    else if (r == R_COPY) d->label = "COPY AS TEXT";
    else if (r == R_COPY_PARTY) d->label = "COPY THE PARTY";
    else if (r == R_PASTE) d->label = "PASTE A SET";
    else return false;
    d->wide = r != G_MORE;
    return true;
}

// The next / previous Pokémon of the same box or party that can be edited (L / R on its page).
static void step_mon(struct pd_library_saves* s, int step) {
    struct side* side = &s->sides[0];
    int slots = view_slots(side);
    int slot = PD_AT_IS_PARTY(s->monAt) ? PD_AT_PARTY_INDEX(s->monAt) : s->monAt % BOX_SLOTS;
    for (int k = 1; k < slots; k++) {
        int i = (slot + step * k + slots * 2) % slots, at = at_of(side, i);
        if (!mon_editable(s, at)) {
            s->monAt = at;
            s->cursor = i;
            if (!row_shown(s, s->row)) s->row = R_LEVEL;
            if (s->textPage == CHECK_TEXT) open_check(s);
            return;
        }
    }
}

static void page_step_ds(struct pd_library_saves* s, int dir) {
    const struct lib_ds_traits* t = lib_dsed_traits();
    struct lib_ds_page p;
    int at = s->monAt, r = s->row;
    if (!lib_dsed_page(at, &p) || r >= R_CHECK || look_only(s)) return;
    if (r == R_LEVEL) {
        if (p.level + dir >= p.levelMin && p.level + dir <= 100) done_or_why(s, lib_dsed_set_level(at, p.level + dir));
    } else if (r == R_NATURE) {
        done_or_why(s, lib_dsed_set_nature(at, (p.nature + 25 + dir) % 25));
    } else if (r == R_GENDER) {
        if (p.bothGenders) done_or_why(s, lib_dsed_flip(at, true, false, false));
    } else if (r == R_SHINY) {
        done_or_why(s, lib_dsed_flip(at, false, true, false));
    } else if (r == R_ABILITY) {
        if (p.otherAbility) done_or_why(s, lib_dsed_flip(at, false, false, true));
    } else if (r == R_FRIENDSHIP) {
        if (p.friendship + dir >= 0 && p.friendship + dir <= 255) done_or_why(s, lib_dsed_set_friendship(at, p.friendship + dir));
    } else if (r >= R_IV && r < R_IV + 6) {
        int i = r - R_IV;
        if (p.ivs[i] + dir >= 0 && p.ivs[i] + dir <= t->ivMax && !(t->dvs && i == 0)) {
            p.ivs[i] += dir;
            done_or_why(s, lib_dsed_set_ivs(at, p.ivs));
        }
    } else if (r >= R_EV && r < R_EV + 6) {
        int i = r - R_EV, total = 0;
        if (t->dvs) { // stat experience, a thousand at a time
            int v = p.evs[i] + 1000 * dir;
            p.evs[i] = v < 0 ? 0 : v > t->evMax ? t->evMax : v;
            done_or_why(s, lib_dsed_set_evs(at, p.evs));
            return;
        }
        for (int k = 0; k < 6; k++) total += p.evs[k];
        if (p.evs[i] + dir >= 0 && p.evs[i] + dir <= t->evMax && total + dir <= t->evTotal) {
            p.evs[i] += dir;
            done_or_why(s, lib_dsed_set_evs(at, p.evs));
        }
    }
}

static void page_step(struct pd_library_saves* s, int dir) {
    if (s->sides[0].ds) {
        page_step_ds(s, dir);
        return;
    }
    struct pd_save* sv = &s->sides[0].save;
    int at = s->monAt, r = s->row;
    struct pd_box_mon m;
    if (!pd_save_record_at(sv, at, &m)) return;
    int species = pd_box_mon_species(&m), ivs[6], evs[6];
    uint32_t p = pd_box_mon_personality(&m);
    pd_box_mon_ivs(&m, ivs);
    pd_box_mon_evs(&m, evs);
    if (r == R_LEVEL) {
        int lv = pd_save_level_at(sv, at) + dir, min = pd_save_level_as_read(sv, at);
        if (lv >= min && lv <= 100) done_or_why(s, pd_save_set_level(sv, at, lv));
    } else if (r == R_NATURE) {
        done_or_why(s, pd_save_reroll(sv, at, (int) ((p % 25 + 25 + (unsigned) dir) % 25), -1, -1, -1));
    } else if (r == R_GENDER) {
        if (pd_save_both_genders(species))
            done_or_why(s, pd_save_reroll(sv, at, -1, -1, pd_save_gender_of(species, p) == PD_SAVE_MALE ? PD_SAVE_FEMALE : PD_SAVE_MALE, -1));
    } else if (r == R_SHINY) {
        done_or_why(s, pd_save_reroll(sv, at, -1, pd_save_is_shiny(p, pd_box_mon_ot_id(&m)) ? 0 : 1, -1, -1));
    } else if (r == R_ABILITY) {
        if (pd_save_ability_count(species) == 2) done_or_why(s, pd_save_reroll(sv, at, -1, -1, -1, 1 - pd_box_mon_ability_num(&m)));
    } else if (r == R_FRIENDSHIP) {
        int v = pd_box_mon_friendship(&m) + dir;
        if (v >= 0 && v <= 255) pd_save_set_friendship(sv, at, v);
    } else if (r >= R_IV && r < R_IV + 6) {
        int i = r - R_IV, v = ivs[i] + dir;
        if (v >= 0 && v <= 31) {
            ivs[i] = v;
            pd_save_set_ivs(sv, at, ivs);
        }
    } else if (r >= R_EV && r < R_EV + 6) {
        int i = r - R_EV, v = evs[i] + dir, total = 0;
        for (int k = 0; k < 6; k++) total += evs[k];
        if (v >= 0 && v <= 255 && total + dir <= 510) {
            evs[i] = v;
            pd_save_set_evs(sv, at, evs);
        }
    }
}

static void page_act_ds(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    const struct lib_ds_traits* t = lib_dsed_traits();
    struct lib_ds_page p;
    int r = s->row, total = 0;
    if (!lib_dsed_page(s->monAt, &p) || look_only(s)) return;
    for (int i = 0; i < 6; i++) total += p.evs[i];
    if (r == R_LEVEL) edit_number(s, N_LEVEL, 0, p.level, p.levelMin, 100);
    else if (r == R_NATURE) pick_nature(s);
    else if (r == R_GENDER || r == R_SHINY || r == R_ABILITY) page_step_ds(s, 1);
    else if (r == R_FRIENDSHIP) edit_number(s, N_FRIENDSHIP, 0, p.friendship, 0, 255);
    else if (r == R_ITEM) pick_item(s);
    else if (r == R_NICKNAME) {
        if (!p.own) message(s, "NOT YOURS", "Only the trainer who caught it can rename", "it (the Name Rater's rule).");
        else type_name(l, false);
    } else if (t->dvs && r == R_IV) message(s, "HP DV", "The HP DV comes from the other DVs.", NULL);
    else if (r >= R_IV && r < R_IV + 6) edit_number(s, N_IV, r - R_IV, p.ivs[r - R_IV], 0, t->ivMax);
    else if (r >= R_EV && r < R_EV + 6) {
        int i = r - R_EV, room = t->evTotal ? t->evTotal - total + p.evs[i] : t->evMax;
        edit_number(s, N_EV, i, p.evs[i], 0, room < t->evMax ? room : t->evMax);
    } else if (r >= R_MOVE && r < R_MOVE + 4) {
        int slot = r - R_MOVE, count = 0;
        for (int i = 0; i < 4; i++) count += p.moves[i] != 0;
        pick_move(s, slot < count ? slot : count); // an empty place: the next move
    }
}

static void page_act(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    if (more_act(s, s->row)) return;
    if (s->sides[0].ds) {
        page_act_ds(l);
        return;
    }
    struct pd_save* sv = &s->sides[0].save;
    int at = s->monAt, r = s->row;
    struct pd_box_mon m;
    if (!pd_save_record_at(sv, at, &m)) return;
    int ivs[6], evs[6], total = 0;
    pd_box_mon_ivs(&m, ivs);
    pd_box_mon_evs(&m, evs);
    for (int i = 0; i < 6; i++) total += evs[i];
    if (r == R_LEVEL) edit_number(s, N_LEVEL, 0, pd_save_level_at(sv, at), pd_save_level_as_read(sv, at), 100);
    else if (r == R_NATURE) pick_nature(s);
    else if (r == R_GENDER || r == R_SHINY || r == R_ABILITY) page_step(s, 1);
    else if (r == R_FRIENDSHIP) edit_number(s, N_FRIENDSHIP, 0, pd_box_mon_friendship(&m), 0, 255);
    else if (r >= R_IV && r < R_IV + 6) edit_number(s, N_IV, r - R_IV, ivs[r - R_IV], 0, 31);
    else if (r >= R_EV && r < R_EV + 6) {
        int i = r - R_EV, room = 510 - total + evs[i];
        edit_number(s, N_EV, i, evs[i], 0, room < 255 ? room : 255);
    } else if (r == R_NICKNAME) {
        if (!pd_save_is_own(sv, at)) message(s, "NOT YOURS", "Only the trainer who caught it can rename", "it (the Name Rater's rule).");
        else type_name(l, false);
    } else if (r == R_ITEM) pick_item(s);
    else if (r >= R_MOVE && r < R_MOVE + 4) {
        int slot = r - R_MOVE, count = 0;
        for (int i = 0; i < 4; i++) count += pd_box_mon_move(&m, i) != 0;
        pick_move(s, slot < count ? slot : count); // an empty place: the next move
    } else if (r == R_RELEASE) {
        struct pd_mon mm;
        char name[24], line[96];
        pd_save_mon_at(sv, at, &mm);
        snprintf(line, sizeof line, pd_tr("Release %s (%s)?"), mm.nickname, species_text(s, mm.species, name, sizeof name));
        confirm(s, C_RELEASE, at, "RELEASE", line, "It's gone once the save is written.");
    }
}

static void page_move_row(struct pd_library_saves* s, int dy) {
    int r = s->row;
    for (int k = 0; k < ROW_COUNT; k++) {
        r = (r + dy + ROW_COUNT) % ROW_COUNT;
        if (!row_group(r) && row_shown(s, r)) break;
    }
    s->row = r;
}

// --- BAG ---

static int bag_count(struct pd_library_saves* s) {
    static int items[LIB_DS_BAG_MAX], counts[LIB_DS_BAG_MAX];
    if (s->sides[0].ds) return lib_dsed_stacks(s->pocket, items, counts, LIB_DS_BAG_MAX);
    struct pd_stack st[64];
    return pd_save_pocket(&s->sides[0].save, (enum pd_save_pocket) s->pocket, st, 64);
}

// A DS save's stack: how many (the game's most), or why it stays.
static void bag_act_ds(struct pd_library_saves* s) {
    if (look_only(s)) return;
    static int items[LIB_DS_BAG_MAX], counts[LIB_DS_BAG_MAX];
    int n = lib_dsed_stacks(s->pocket, items, counts, LIB_DS_BAG_MAX);
    if (s->bagRow >= n) return;
    int most = lib_dsed_stack_most(s->pocket, items[s->bagRow]);
    if (!most) message(s, "IT STAYS", lib_dsed_stays(s->pocket, items[s->bagRow]), NULL);
    else edit_number(s, N_QUANTITY, s->bagRow, counts[s->bagRow], 0, most);
}

static void bag_act(struct pd_library_saves* s) {
    if (s->sides[0].ds) {
        bag_act_ds(s);
        return;
    }
    struct pd_save* sv = &s->sides[0].save;
    enum pd_save_pocket p = (enum pd_save_pocket) s->pocket;
    struct pd_stack st[64];
    int n = pd_save_pocket(sv, p, st, 64);
    if (s->bagRow >= n) {
        pick_add_item(s);
        return;
    }
    if (pd_save_stack_fixed(p, st[s->bagRow].item)) {
        message(s, "IT STAYS", p == PD_BAG_KEY ? "Key items come from the story and stay." : "HMs are handed out once and stay.", NULL);
        return;
    }
    edit_number(s, N_QUANTITY, s->bagRow, st[s->bagRow].quantity, 0, pd_save_stack_max(sv, p, st[s->bagRow].item));
}

static void step_pocket(struct pd_library_saves* s, int step) {
    int n = s->sides[0].ds ? lib_dsed_pockets() : PD_BAG_POCKETS;
    if (n < 1) return;
    s->pocket = (s->pocket + step + n) % n;
    s->bagRow = s->bagScroll = 0;
}

// --- TRAINER ---

// WONDER CARDS (pd_gifts.h) of a DS save.
static void gifts_read(struct pd_library_saves* s) {
    struct pd_gifts g;
    giftCount = -1;
    if (!s->sides[0].ds) return;
    ds_use(&s->sides[0]);
    if (lib_dsed_gifts(&g)) giftCount = pd_gifts_held(&g, gifts);
}

static const char* gift_name(int i, char* buf, size_t len) {
    return gifts[i].title[0] ? gifts[i].title : lib_dsed_gift_text(&gifts[i].gift, buf, len);
}

// ADD A CARD: a file picked, then its card asked about, or why the game can't have it.
static void pick_gift(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    static uint8_t file[PD_GIFT_FILE_MAX];
    struct pd_gifts g;
    const long n = l->host->pick_card(l->host->ctx, file, sizeof file);
    l->dirty = true;
    if (n < 0 || !lib_dsed_gifts(&g)) return;
    const char* why = n ? pd_gifts_read(&g, file, (size_t) n, &giftCard) : "Can't read that file";
    if (!why) why = pd_gifts_refusal(&g, &giftCard);
    if (why) {
        message(s, "WONDER CARDS", why, NULL);
        return;
    }
    char gift[96], line[240];
    lib_dsed_gift_text(&giftCard.gift, gift, sizeof gift);
    PD_TRF2(line, "The gift: {0}. {1}.", gift, pd_tr(pd_gifts_pick_up(&g)));
    confirm(s, C_ADD_CARD, 0, giftCard.title[0] ? giftCard.title : gift, line, NULL);
    s->yes = "ADD";
    s->no = "CANCEL";
}

static void add_gift(struct pd_library_saves* s) {
    struct pd_gifts g;
    ds_use(&s->sides[0]);
    if (!lib_dsed_gifts(&g)) return;
    const time_t now = time(NULL);
    const struct tm* t = localtime(&now);
    const char* why = pd_gifts_add(&g, &giftCard, t->tm_year + 1900, t->tm_mon + 1, t->tm_mday);
    message(s, "WONDER CARDS", why ? why : pd_gifts_pick_up(&g), NULL);
    gifts_read(s);
}

// One Pokédex, with no regional one before a National (the Game Boy's and the 3DS games').
static bool one_dex(void) { return lib_gbed_open() || lib_ctred_open(); }

static int trainer_rows(const struct pd_library* l, int* ids) {
    const struct pd_library_saves* s = l->saves;
    int n = 0;
    ids[n++] = T_MONEY;
    if (s->sides[0].ds) { // a DS save: its money and REGISTER (the rest is the app's for now)
        ids[n++] = TG_DEX;
        ids[n++] = T_REGISTER;
        ids[n++] = T_SEEN;
        ids[n++] = T_CAUGHT;
        ids[n++] = T_MISSING;
        if (giftCount < 0) return n;
        ids[n++] = TG_GIFTS;
        if (l->host && l->host->pick_card) ids[n++] = T_ADD_CARD;
        for (int i = 0; i < giftCount; i++) ids[n++] = T_GIFT + i;
        if (!giftCount) ids[n++] = TN_GIFTS;
        return n;
    }
    ids[n++] = T_COINS;
    ids[n++] = TG_DEX;
    ids[n++] = T_REGISTER;
    ids[n++] = T_SEEN;
    ids[n++] = T_CAUGHT;
    ids[n++] = T_MISSING;
    int events = 0;
    for (int e = 0; e < PD_EVENTS; e++) events += pd_save_event_state(&s->sides[0].save, (enum pd_save_event) e) != PD_EVENT_NOT_HERE;
    if (events) {
        ids[n++] = TG_EVENTS;
        for (int e = 0; e < PD_EVENTS; e++)
            if (pd_save_event_state(&s->sides[0].save, (enum pd_save_event) e) != PD_EVENT_NOT_HERE) ids[n++] = T_EVENT + e;
    }
    return n;
}

// MISSING: this Pokédex's gaps, and the library's other saves of its kind read one by one for the Pokémon to fill them.
static void open_missing(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    const struct pd_library_host* h = l->host;
    s->missingSources = 0;
    if (s->sides[0].ds) { // the other DS saves of its generation, read one at a time
        lib_dsed_use(0);
        s->missingCount = lib_dsed_missing_list(missing, MISSING_MAX);
        for (int game = 0; game < l->count && s->missingSources < PD_LIBRARY_MAX; game++)
            if (game != s->sides[0].game && lib_dsed_editable(l, &l->games[game]) &&
                missing_group(&l->games[game]) == missing_group(&l->games[s->sides[0].game]) &&
                lib_dsed_missing_add(l, game, missing, s->missingCount, s->missingSources))
                s->missingGames[s->missingSources++] = game;
        lib_dsed_use(0);
        s->missingOpen = true;
        s->missingRow = s->missingScroll = 0;
        return;
    }
    s->missingCount = pd_missing_list(&s->sides[0].save, missing, MISSING_MAX);
    for (int game = 0; game < l->count && s->missingSources < PD_LIBRARY_MAX; game++) {
        const struct pd_library_game* g = &l->games[game];
        if (game == s->sides[0].game || !editable(g) || !h || !h->read_save) continue;
        long n = h->read_save(h->ctx, g->file, readBuf, sizeof readBuf);
        if (n <= 0 || pd_save_parse(&missingSave, readBuf, (size_t) n, pd_save_layout_for(g->code)) || pd_save_mismatch(&missingSave)) continue;
        struct pd_trade_side other = { &missingSave, g->title, { 0 } };
        snprintf(other.code, sizeof other.code, "%s", g->code);
        pd_missing_add(missing, s->missingCount, &s->sides[0].trade, &other, s->missingSources);
        s->missingGames[s->missingSources++] = game;
    }
    s->missingOpen = true;
    s->missingRow = s->missingScroll = 0;
}

static void trainer_act(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    struct pd_save* sv = &s->sides[0].save;
    int r = s->trainerRow;
    if (s->sides[0].ds) {
        const long most = lib_dsed_traits()->moneyMost;
        if (r != T_MISSING && r < T_GIFT && r != T_ADD_CARD && look_only(s)) return;
        if (r == T_MONEY) edit_number(s, N_MONEY, 0, lib_dsed_money(), 0, most ? most : 999999);
        else if (r == T_REGISTER) confirm(s, C_REGISTER, 0, "POKéDEX", "Mark every Pokémon in the party and the PC", "as caught?");
        else if (r == T_MISSING) open_missing(l);
        else if (r == T_ADD_CARD) pick_gift(l);
        else if (r >= T_GIFT && r < T_GIFT + giftCount) {
            char name[96], line[240];
            const struct pd_gift_held* h = &gifts[r - T_GIFT];
            struct pd_gifts g;
            if (!lib_dsed_gifts(&g)) return;
            lib_dsed_gift_text(&h->gift, name, sizeof name);
            PD_TRF2(line, "The gift: {0}. {1}.", name, pd_tr(h->waiting ? pd_gifts_pick_up(&g) : "It's been picked up"));
            message(s, h->title[0] ? h->title : name, line, NULL);
        } else if (r == T_SEEN || r == T_CAUGHT) {
            int seen, caught, total;
            bool national = lib_dsed_dex_listed(&seen, &caught, &total);
            char line[96];
            if (one_dex()) snprintf(line, sizeof line, "%s", pd_tr(r == T_SEEN ? "Mark the whole Pokédex as seen?" : "Mark the whole Pokédex as caught?"));
            else snprintf(line, sizeof line, pd_tr("Mark all of the %s Pokédex as %s?"), pd_tr(national ? "National" : "regional"),
                          pd_tr(r == T_SEEN ? "seen" : "caught"));
            confirm(s, r == T_SEEN ? C_SEEN : C_CAUGHT, 0, "POKéDEX", line, national ? NULL : "The regional one: no National Dex yet.");
        }
        return;
    }
    struct pd_save_dex d;
    pd_save_dex_counts(sv, &d);
    char line[96];
    if (r == T_MONEY) edit_number(s, N_MONEY, 0, pd_save_money(sv), 0, PD_SAVE_MAX_MONEY);
    else if (r == T_COINS) edit_number(s, N_COINS, 0, pd_save_coins(sv), 0, PD_SAVE_MAX_COINS);
    else if (r == T_REGISTER) confirm(s, C_REGISTER, 0, "POKéDEX", "Mark every Pokémon in the party and the PC", "as caught?");
    else if (r == T_MISSING) open_missing(l);
    else if (r == T_SEEN || r == T_CAUGHT) {
        snprintf(line, sizeof line, pd_tr("Mark all of the %s Pokédex as %s?"), d.national ? pd_tr("National") : d.region[0] == 'K' ? "Kanto" : "Hoenn",
                 pd_tr(r == T_SEEN ? "seen" : "caught"));
        confirm(s, r == T_SEEN ? C_SEEN : C_CAUGHT, 0, "POKéDEX", line, d.national ? NULL : "The regional one: no National Dex yet.");
    } else if (r >= T_EVENT) {
        enum pd_save_event e = (enum pd_save_event) (r - T_EVENT);
        enum pd_event_state st = pd_save_event_state(sv, e);
        if (st == PD_EVENT_HAS) message(s, pd_save_event_name(e), "It's in the bag already.", pd_save_event_note(sv));
        else if (st == PD_EVENT_DONE) message(s, pd_save_event_name(e), "This save got it once already.", NULL);
        else {
            snprintf(line, sizeof line, pd_tr("Give the %s, as its event did?"), pd_save_event_name(e));
            confirm(s, C_EVENT, e, "EVENT", line, pd_save_event_note(sv));
        }
    }
}

static void trainer_move(struct pd_library* l, int dy) {
    struct pd_library_saves* s = S(l);
    int ids[TRAINER_ROWS], n = trainer_rows(l, ids), at = 0;
    for (int i = 0; i < n; i++)
        if (ids[i] == s->trainerRow) at = i;
    for (int k = 0; k < n; k++) {
        at = (at + dy + n) % n;
        if (ids[at] != TG_DEX && ids[at] != TG_EVENTS && ids[at] != TG_GIFTS && ids[at] != TN_GIFTS) break;
    }
    s->trainerRow = ids[at];
}

// --- JOURNEY (the app's page of it: pd_journey.h) ---

static struct pd_journey journey;
// MEMORY LINK, a Black 2 / White 2 save's: read with the page ([linkable] false: this save has none), and the link asked about.
static struct lib_ds_link memoryLink;
static bool linkable;
static struct pd_link_plan linkPlan;
// The Ultra games' and Sun and Moon's saves have no JOURNEY tab: nothing of it is known there.
static int editor_tab_count(const struct pd_library_saves* s) {
    if (!s->sides[0].ds) return TABS;
    ds_use(&s->sides[0]);
    return lib_dsed_look_only() ? TAB_JOURNEY : TABS;
}
static struct pd_save* journey_gba(struct pd_library_saves* s) { return s->sides[0].ds ? NULL : &s->sides[0].save; }

static int journey_rows(int* ids) {
    int n = 0;
    if (linkable) {
        ids[n++] = JG_LINK;
        if (memoryLink.damaged) ids[n++] = JN_LINK_BAD;
        else ids[n++] = J_LINK;
        for (int i = 0; i < PD_LINK_MEMORIES && !memoryLink.damaged; i++) ids[n++] = J_MEMORY + i;
        if (memoryLink.names[0][0]) ids[n++] = JN_LINKED;
    }
    if (journey.items) ids[n++] = JG_ITEMS, ids[n++] = J_ITEMS;
    if (journey.t && journey.t->onceCount) {
        ids[n++] = JG_ONCE;
        for (int i = 0; i < journey.t->onceCount; i++) ids[n++] = J_ONCE + i;
    }
    if (journey.dayCares) {
        ids[n++] = JG_CARE;
        const int first = n;
        for (int d = 0; d < journey.dayCares; d++) {
            for (int i = 0; i < journey.dayCare[d].count; i++) ids[n++] = J_CARE + d * 3 + i;
            if (journey.dayCare[d].egg) ids[n++] = J_CARE + d * 3 + 2;
        }
        if (n == first) ids[n++] = JN_CARE;
    }
    if (journey.roamers >= 0) {
        ids[n++] = JG_ROAM;
        for (int i = 0; i < journey.roamers; i++) ids[n++] = J_ROAM + i;
        if (!journey.roamers) ids[n++] = JN_ROAM;
    }
    if (journey.t && journey.t->bossCount) {
        ids[n++] = JG_BOSSES;
        for (int i = 0; i < journey.t->bossCount; i++) ids[n++] = J_BOSS + i;
    }
    // Last: up to fifty of them.
    ids[n++] = JG_FAME;
    for (int i = 0; i < journey.teams; i++) ids[n++] = J_FAME + i;
    if (!journey.teams) ids[n++] = JN_FAME;
    return n;
}

// ITEMS' rows: indexes into journey.item.
static int item_rows(const struct pd_library_saves* s, int* ids) {
    int n = 0;
    for (int i = 0; i < journey.items; i++)
        if (journey.taken[i] != s->itemsLeft) ids[n++] = i;
    return n;
}

// The row [by] on from [row] ([wrap]: over the ends), or the first where that one's gone.
static int item_step(const int* ids, int n, int row, int by, bool wrap) {
    int at = -1;
    for (int i = 0; i < n; i++)
        if (ids[i] == row) at = i;
    if (!n) return row;
    if (at < 0) at = 0;
    else if (wrap) at = (at + by + n) % n;
    else at = at + by < 0 ? 0 : at + by >= n ? n - 1 : at + by;
    return ids[at];
}
// The same past the titles.
static int journey_step(const int* ids, int n, int row, int by, bool wrap) {
    row = item_step(ids, n, row, by, wrap);
    for (int k = 0; k < n && row >= JG_ITEMS; k++) row = item_step(ids, n, row, by < 0 && row != ids[0] ? -1 : 1, true);
    return row;
}

static void journey_read(struct pd_library_saves* s) {
    ds_use(&s->sides[0]);
    if (!lib_journey_read(journey_gba(s), &journey)) memset(&journey, 0, sizeof journey), journey.roamers = -1;
    linkable = s->sides[0].ds && lib_dsed_link(&memoryLink);
}

static void open_tab(struct pd_library_saves* s, int tab) {
    s->tab = tab;
    if (tab == TAB_TRAINER) gifts_read(s);
    s->monPage = s->missingOpen = s->itemsOpen = false;
    s->held = PD_AT_NONE;
    if (tab != TAB_JOURNEY) return;
    journey_read(s);
    int ids[J_ROWS];
    s->journeyRow = journey_step(ids, journey_rows(ids), -1, 0, false);
    s->journeyScroll = 0;
}

static const char* once_text(struct pd_library_saves* s, int i, char* buf, size_t len) {
    ds_use(&s->sides[0]);
    return lib_journey_once(journey_gba(s), &s->names, &journey, i, buf, len);
}
static const char* journey_item_text(struct pd_library_saves* s, int i, char* buf, size_t len) {
    ds_use(&s->sides[0]);
    return lib_journey_item(journey_gba(s), &s->names, journey.t->items[journey.item[i]].item, buf, len);
}

// LINK A SAVE: the library's Black / White games with a save.
static void pick_link(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    static const char poke[] = "Pokémon ";
    s->pickCount = 0;
    for (int i = 0; i < l->count; i++) {
        const struct pd_library_game* g = &l->games[i];
        if (g->console != PD_CONSOLE_DS || (strncmp(g->code, "IRB", 3) && strncmp(g->code, "IRA", 3)) || !lib_dsed_editable(l, g)) continue;
        if (l->host->has_save && !l->host->has_save(l->host->ctx, g->file)) continue;
        pick_add(s, i, strlen(g->title) >= LABEL_LEN && !strncmp(g->title, poke, sizeof poke - 1) ? g->title + sizeof poke - 1 : g->title);
    }
    if (s->pickCount) open_pick(s, P_LINK, 0, "LINK A SAVE", -1);
    else message(s, "MEMORY LINK", "No Black or White game with a save in your library", NULL);
}

// The one picked: what its save would bring, asked about.
static void ask_link(struct pd_library* l, int game) {
    struct pd_library_saves* s = S(l);
    ds_use(&s->sides[0]);
    const char* why = lib_dsed_link_plan(l, game, &linkPlan);
    ds_use(&s->sides[0]);
    if (why) {
        message(s, "MEMORY LINK", why, NULL);
        return;
    }
    char line[400], more[240], n[12];
    snprintf(n, sizeof n, "%d", linkPlan.opens);
    if (linkPlan.opens) PD_TRF1(more, "Memories it opens: {0}.", n);
    else snprintf(more, sizeof more, "%s", pd_tr("It opens no new memory, but brings the link up to date."));
    snprintf(line, sizeof line, "%.60s · %s. %s", l->games[game].title, linkPlan.trainer.name, more);
    if (linkPlan.replaces) PD_TRF1(more, "This game was linked with {0} before. This save takes over from it.", linkPlan.before.name);
    confirm(s, C_LINK, 0, "LINK THIS SAVE?", line, linkPlan.replaces ? more : NULL);
    s->yes = "LINK SAVES";
    s->no = "CANCEL";
}

static void do_link(struct pd_library_saves* s) {
    char line[120];
    ds_use(&s->sides[0]);
    lib_dsed_link_apply(&linkPlan);
    journey_read(s);
    PD_TRF1(line, "Linked with {0}", linkPlan.trainer.name);
    message(s, "MEMORY LINK", line, "SAVE writes it into the save.");
}

static void journey_act(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    char line[120], name[64];
    if (s->itemsOpen) {
        const int i = s->itemRow;
        if (i < 0 || i >= journey.items || !journey.taken[i] || s->itemsLeft) return;
        snprintf(line, sizeof line, "%s · %s", journey_item_text(s, i, name, sizeof name), journey.t->items[journey.item[i]].place);
        confirm(s, C_PUT_BACK, i, "PUT BACK?", line, "The one you have stays in your bag.");
        return;
    }
    const int r = s->journeyRow;
    if (r == J_ITEMS) {
        int ids[PD_JOURNEY_ITEMS];
        s->itemsOpen = true;
        s->itemsLeft = false;
        s->itemScroll = 0;
        s->itemRow = item_rows(s, ids) ? ids[0] : -1;
    } else if (r == J_LINK) {
        pick_link(l);
    } else if (r >= J_MEMORY && r < JN_CARE) {
        const int i = r - J_MEMORY;
        if (memoryLink.open[i] && memoryLink.hint[i][0]) message(s, memoryLink.title[i], memoryLink.hint[i], NULL);
    } else if (r >= J_ONCE && r < J_CARE && journey.canReturn[r - J_ONCE]) {
        PD_TRF1(line, "{0} will be where you first met it.", once_text(s, r - J_ONCE, name, sizeof name));
        confirm(s, C_BRING_BACK, r - J_ONCE, "BRING BACK?", line,
                journey.met[r - J_ONCE] == PD_MET_FOUGHT ? "The game itself never does this." : "The game does so after a League win.");
    }
}

// PUT BACK / BRING BACK said yes to.
static void journey_answer(struct pd_library_saves* s, int of, int i) {
    char name[64], line[120];
    ds_use(&s->sides[0]);
    if (of == C_PUT_BACK) {
        int ids[PD_JOURNEY_ITEMS], n = item_rows(s, ids), at = 0;
        while (at < n && ids[at] != i) at++;
        journey_item_text(s, i, name, sizeof name);
        if (!done_or_why(s, lib_journey_put_back(journey_gba(s), &journey, i))) return;
        n = item_rows(s, ids); // it left the list: the next one has its place
        s->itemRow = n ? ids[at < n ? at : n - 1] : -1;
    } else {
        once_text(s, i, name, sizeof name);
        if (!done_or_why(s, lib_journey_bring_back(journey_gba(s), &journey, i))) return;
    }
    PD_TRF1(line, "{0} is back", name);
    message(s, "JOURNEY", line, "SAVE writes it into the save.");
}

static void items_show(struct pd_library_saves* s, bool left) {
    int ids[PD_JOURNEY_ITEMS];
    if (s->itemsLeft == left) return;
    s->itemsLeft = left;
    s->itemScroll = 0;
    s->itemRow = item_rows(s, ids) ? ids[0] : -1;
}

static void journey_keys(struct pd_library* l, unsigned down) {
    struct pd_library_saves* s = S(l);
    static int ids[PD_JOURNEY_ITEMS];
    const int dy = dy_of(down), n = s->itemsOpen ? item_rows(s, ids) : journey_rows(ids);
    int* row = s->itemsOpen ? &s->itemRow : &s->journeyRow;
    if (dy) *row = s->itemsOpen ? item_step(ids, n, *row, dy, true) : journey_step(ids, n, *row, dy, true);
    if (down & (PD_LIB_L | PD_LIB_R)) {
        const int by = down & PD_LIB_L ? -8 : 8;
        *row = s->itemsOpen ? item_step(ids, n, *row, by, false) : journey_step(ids, n, *row, by, false);
    }
    if (down & PD_LIB_A) journey_act(l);
    if (s->itemsOpen && down & PD_LIB_Y) items_show(s, !s->itemsLeft);
    if (down & PD_LIB_B) {
        if (s->itemsOpen) s->itemsOpen = false;
        else leave(l);
    }
}

static void journey_tap(struct pd_library* l, int hit) {
    struct pd_library_saves* s = S(l);
    if (hit >= HIT_EDIT_ROW && hit < HIT_EDIT_ROW + PD_JOURNEY_ITEMS) {
        int* row = s->itemsOpen ? &s->itemRow : &s->journeyRow;
        const int r = hit - HIT_EDIT_ROW, was = *row;
        *row = r;
        if (r == was) journey_act(l);
    } else if (hit == HIT_WRITE) ask_write(s);
    else if (hit == HIT_DONE) s->itemsOpen = false;
    else if (hit == HIT_BUTTON || hit == HIT_BUTTON + 1) items_show(s, hit != HIT_BUTTON);
}

// --- the trade ---

// The app's TRADE: each trade is made in both saves' working copies at once (a trade evolution asks first, like the game's
// evolution scene), they pile up until SAVE writes the two together, and UNDO ALL drops them.

static bool trades_changed(const struct pd_library_saves* s) {
    if (s->sides[0].ds) return side_changed(&state.sides[0]) || side_changed(&state.sides[1]);
    return pd_save_changed(&s->sides[0].save) || pd_save_changed(&s->sides[1].save);
}

// TRADE SAVES between two DS saves (Gen4Trade / Gen5Trade through pd_library_saves_ds.c): a trade evolution asks first.
static void do_trade_ds(struct pd_library* l, bool evolve) {
    struct pd_library_saves* s = S(l);
    struct side *a = &s->sides[0], *b = &s->sides[1];
    struct slot_view va, vb;
    bool fromA = slot_at(a, a->mark, &va), fromB = slot_at(b, b->mark, &vb);
    int intoA = 0, intoB = 0;
    lib_dsed_trade_check(a->mark, b->mark, &intoA, &intoB);
    const char* no = lib_dsed_trade(a->mark, b->mark, evolve);
    if (no) {
        message(s, "THE GAMES WON'T", no, NULL);
        return;
    }
    const struct pd_library_game* g = &l->games[(fromA ? b : a)->game];
    const char* game = !strncmp(g->title, "Pokémon ", strlen("Pokémon ")) ? g->title + strlen("Pokémon ") : g->title;
    if (fromA && fromB) snprintf(s->tradeNote, sizeof s->tradeNote, pd_tr("%.40s and %.40s traded."), va.name, vb.name);
    else snprintf(s->tradeNote, sizeof s->tradeNote, pd_tr("%.40s went to %.40s."), fromA ? va.name : vb.name, game);
    int evolves = evolve ? (intoB ? intoB : intoA) : 0;
    if (evolves) {
        lib_dsed_use(intoB ? 1 : 0);
        size_t n = strlen(s->tradeNote);
        snprintf(s->tradeNote + n, sizeof s->tradeNote - n, pd_tr(" It evolved into %s."), lib_dsed_species_text(evolves));
    }
    a->mark = b->mark = PD_AT_NONE;
}

static const char* short_title(const struct pd_library_game* g);

// DS TRADE AND BACK: one Pokémon picked alone (its side, else -1) that the other save would evolve.
static int ds_trip_home(struct pd_library_saves* s, int* into) {
    struct side *a = &s->sides[0], *b = &s->sides[1];
    *into = 0;
    if ((a->mark == PD_AT_NONE) == (b->mark == PD_AT_NONE)) return -1;
    int home = a->mark != PD_AT_NONE ? 0 : 1;
    return lib_dsed_trade_back_check(home, s->sides[home].mark, into) ? -1 : home;
}

static void start_trade_ds(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    struct side *a = &s->sides[0], *b = &s->sides[1];
    int into = 0, home = ds_trip_home(s, &into);
    if (home >= 0) {
        struct slot_view v;
        slot_at(&s->sides[home], s->sides[home].mark, &v);
        char line1[240], line2[240];
        snprintf(line1, sizeof line1, pd_tr("%.40s goes to %.24s,"), v.name, short_title(&l->games[s->sides[1 - home].game]));
        lib_dsed_use(1 - home);
        snprintf(line2, sizeof line2, pd_tr("becomes %s and comes back."), lib_dsed_species_text(into));
        confirm(s, C_TRADE_BACK, 0, "TRADE AND BACK", line1, line2);
        s->yes = "TRADE BACK";
        s->no = "CANCEL";
        return;
    }
    if (a->mark == PD_AT_NONE || b->mark == PD_AT_NONE) {
        message(s, "PICK BOTH", "Pick a Pokémon on one side and", "a Pokémon or an empty place on the other.");
        return;
    }
    int intoA = 0, intoB = 0;
    const char* no = lib_dsed_trade_check(a->mark, b->mark, &intoA, &intoB);
    if (no) {
        message(s, "THE GAMES WON'T", no, NULL);
        return;
    }
    if (!intoA && !intoB) {
        do_trade_ds(l, true);
        return;
    }
    struct slot_view va, vb;
    slot_at(a, a->mark, &va);
    slot_at(b, b->mark, &vb);
    char line1[240], line2[240];
    lib_dsed_use(intoB ? 1 : 0);
    snprintf(line1, sizeof line1, pd_tr("%.40s evolves into %s."), intoB ? va.name : vb.name, lib_dsed_species_text(intoB ? intoB : intoA));
    if (intoA && intoB) {
        lib_dsed_use(0);
        snprintf(line2, sizeof line2, pd_tr("%.40s evolves into %s."), vb.name, lib_dsed_species_text(intoA));
    } else snprintf(line2, sizeof line2, "Or trade it as it is?");
    confirm(s, C_EVOLVE, 0, "EVOLVING", line1, line2);
    s->yes = "EVOLVE";
    s->no = "DON'T";
}

// What the picks would do: from side [from] (its Pokémon) to the other; false if nothing would move.
static bool trade_picks(struct pd_library_saves* s, struct pd_mon* ma, struct pd_mon* mb, bool* fromA, bool* fromB) {
    struct side *a = &s->sides[0], *b = &s->sides[1];
    if (a->mark == PD_AT_NONE || b->mark == PD_AT_NONE) return false;
    *fromA = pd_save_mon_at(&a->save, a->mark, ma);
    *fromB = pd_save_mon_at(&b->save, b->mark, mb);
    return *fromA || *fromB;
}

static void do_trade(struct pd_library* l, bool evolve) {
    struct pd_library_saves* s = S(l);
    struct side *a = &s->sides[0], *b = &s->sides[1];
    struct pd_mon ma, mb;
    bool fromA, fromB;
    if (!trade_picks(s, &ma, &mb, &fromA, &fromB)) return;
    struct side *from = fromA ? a : b, *to = fromA ? b : a;
    struct pd_mon* sent = fromA ? &ma : &mb;
    int evolves = evolve ? pd_trade_evolution(&from->trade, from->mark, &to->trade) : 0;
    char why[160], name[24];
    const char* no = pd_trade(&from->trade, from->mark, &to->trade, to->mark, evolve, why, sizeof why);
    if (no) {
        message(s, "THE GAMES WON'T", no, NULL);
        return;
    }
    const struct pd_library_game* g = &l->games[to->game];
    const char* game = !strncmp(g->title, "Pokémon ", strlen("Pokémon ")) ? g->title + strlen("Pokémon ") : g->title;
    if (fromA && fromB) snprintf(s->tradeNote, sizeof s->tradeNote, pd_tr("%.40s and %.40s traded."), ma.nickname, mb.nickname);
    else snprintf(s->tradeNote, sizeof s->tradeNote, pd_tr("%.40s went to %.40s."), sent->nickname, game);
    if (evolves) {
        size_t n = strlen(s->tradeNote);
        snprintf(s->tradeNote + n, sizeof s->tradeNote - n, pd_tr(" It evolved into %s."), species_text(s, evolves, name, sizeof name));
    }
    a->mark = b->mark = PD_AT_NONE;
}

// A game's name without the series' ("Pokémon FireRed" -> "FireRed").
static const char* short_title(const struct pd_library_game* g) {
    return !strncmp(g->title, "Pokémon ", strlen("Pokémon ")) ? g->title + strlen("Pokémon ") : g->title;
}

// TRADE AND BACK: one Pokémon picked alone that the other save would evolve: its side, or NULL; [into] what it becomes.
static struct side* trip_home(struct pd_library_saves* s, int* into) {
    struct side *a = &s->sides[0], *b = &s->sides[1];
    if ((a->mark == PD_AT_NONE) == (b->mark == PD_AT_NONE)) return NULL;
    struct side *home = a->mark != PD_AT_NONE ? a : b, *partner = home == a ? b : a;
    struct pd_mon m;
    if (!pd_save_mon_at(&home->save, home->mark, &m)) return NULL;
    *into = pd_trade_evolution(&home->trade, home->mark, &partner->trade);
    return *into ? home : NULL;
}

static void do_trade_back(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    int into = 0;
    struct side* home = trip_home(s, &into);
    if (!home) return;
    struct side* partner = home == &s->sides[0] ? &s->sides[1] : &s->sides[0];
    struct pd_mon m;
    pd_save_mon_at(&home->save, home->mark, &m);
    char why[160], name[24];
    const char* no = pd_trade_back(&home->trade, home->mark, &partner->trade, why, sizeof why);
    if (no) {
        message(s, "THE GAMES WON'T", no, NULL);
        return;
    }
    snprintf(s->tradeNote, sizeof s->tradeNote, pd_tr("%.40s went to %.30s and came back as %s."), m.nickname, short_title(&l->games[partner->game]),
             species_text(s, into, name, sizeof name));
    home->mark = PD_AT_NONE;
}

static void do_trade_back_ds(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    int into = 0, home = ds_trip_home(s, &into);
    if (home < 0) return;
    struct slot_view v;
    slot_at(&s->sides[home], s->sides[home].mark, &v);
    const char* no = lib_dsed_trade_back(home, s->sides[home].mark, &into);
    if (no) {
        message(s, "THE GAMES WON'T", no, NULL);
        return;
    }
    lib_dsed_use(1 - home);
    snprintf(s->tradeNote, sizeof s->tradeNote, pd_tr("%.40s went to %.30s and came back as %s."), v.name,
             short_title(&l->games[s->sides[1 - home].game]), lib_dsed_species_text(into));
    s->sides[home].mark = PD_AT_NONE;
}

static void start_trade(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    if (s->sides[0].ds) {
        start_trade_ds(l);
        return;
    }
    struct side *a = &s->sides[0], *b = &s->sides[1];
    int into = 0;
    struct side* home = trip_home(s, &into);
    if (home) {
        struct side* partner = home == a ? b : a;
        char why[160], line1[240], name[24];
        const char* no = pd_trade_back_blocker(&home->trade, home->mark, &partner->trade, why, sizeof why);
        if (no) {
            message(s, "THE GAMES WON'T", no, NULL);
            return;
        }
        struct pd_mon m;
        pd_save_mon_at(&home->save, home->mark, &m);
        char line2[240];
        snprintf(line1, sizeof line1, pd_tr("%.40s goes to %.24s,"), m.nickname, short_title(&l->games[partner->game]));
        snprintf(line2, sizeof line2, pd_tr("becomes %s and comes back."), species_text(s, into, name, sizeof name));
        confirm(s, C_TRADE_BACK, 0, "TRADE AND BACK", line1, line2);
        s->yes = "TRADE BACK";
        s->no = "CANCEL";
        return;
    }
    if (a->mark == PD_AT_NONE || b->mark == PD_AT_NONE) {
        message(s, "PICK BOTH", "Pick a Pokémon on one side and", "a Pokémon or an empty place on the other.");
        return;
    }
    struct pd_mon ma, mb;
    bool fromA, fromB;
    if (!trade_picks(s, &ma, &mb, &fromA, &fromB)) {
        message(s, "NOTHING TO TRADE", "Both places are empty.", NULL);
        return;
    }
    char why[160];
    const char* no = fromA ? pd_trade_blocker(&a->trade, a->mark, &b->trade, why, sizeof why) : NULL;
    if (!no && fromB) no = pd_trade_blocker(&b->trade, b->mark, &a->trade, why, sizeof why);
    if (no) {
        message(s, "THE GAMES WON'T", no, NULL);
        return;
    }
    // A trade evolution asks first: EVOLVE, or the game's B (traded as it is).
    int evoA = fromA ? pd_trade_evolution(&a->trade, a->mark, &b->trade) : 0;
    int evoB = fromB ? pd_trade_evolution(&b->trade, b->mark, &a->trade) : 0;
    if (!evoA && !evoB) {
        do_trade(l, true);
        return;
    }
    char line1[240], line2[240], name[24];
    const struct pd_mon* first = evoA ? &ma : &mb;
    snprintf(line1, sizeof line1, pd_tr("%.40s evolves into %s."), first->nickname, species_text(s, evoA ? evoA : evoB, name, sizeof name));
    if (evoA && evoB) snprintf(line2, sizeof line2, pd_tr("%.40s evolves into %s."), mb.nickname, species_text(s, evoB, name, sizeof name));
    else snprintf(line2, sizeof line2, "Or trade it as it is?");
    confirm(s, C_EVOLVE, 0, "EVOLVING", line1, line2);
    s->yes = "EVOLVE";
    s->no = "DON'T";
}

static void ask_write_trades(struct pd_library_saves* s) {
    if (!trades_changed(s)) {
        message(s, "NOTHING TO SAVE", "Make a trade first.", NULL);
        return;
    }
    confirm(s, C_WRITE, 0, "SAVE BOTH?", "Both saves are written, each backed up first.", "If one can't be written, neither is.");
}

static void undo_trades(struct pd_library_saves* s) {
    if (s->sides[0].ds) {
        for (int i = 0; i < 2; i++) {
            lib_dsed_use(i);
            lib_dsed_revert();
        }
        s->sides[0].mark = s->sides[1].mark = PD_AT_NONE;
        s->tradeNote[0] = 0;
        return;
    }
    pd_save_revert(&s->sides[0].save);
    pd_save_revert(&s->sides[1].save);
    s->sides[0].mark = s->sides[1].mark = PD_AT_NONE;
    s->tradeNote[0] = 0;
}

// --- input ---

// A DS save's buttons: RELEASE the Pokémon on the cursor, UNDO ALL, SAVE.
static void act_button_ds(struct pd_library_saves* s, int b) {
    if (look_only(s)) return;
    struct slot_view v;
    int at = at_of(&s->sides[0], s->cursor);
    if (b == 0) {
        if (!slot_at(&s->sides[0], at, &v)) message(s, "RELEASE", "Put the cursor on a Pokémon first.", NULL);
        else {
            char line[80];
            snprintf(line, sizeof line, pd_tr("Release %s?"), v.name);
            confirm(s, C_RELEASE, at, "RELEASE", line, "It's gone for good once you save.");
        }
    } else if (b == 1) pick_box_menu(s);
    else ask_write(s);
}

static void act_button(struct pd_library* l, int b) {
    struct pd_library_saves* s = S(l);
    if (s->page == PD_PAGE_EDITOR && s->sides[0].ds) {
        act_button_ds(s, b);
        return;
    }
    if (s->page == PD_PAGE_EDITOR) {
        if (b == 0) open_mon_page(s, at_of(&s->sides[0], s->cursor));
        else if (b == 1) pick_box_menu(s);
        else ask_write(s);
    } else {
        if (b == 0) start_trade(l);
        else if (b == 1) undo_trades(s);
        else ask_write_trades(s);
    }
}

static void act_slot(struct pd_library* l, int slot) {
    struct pd_library_saves* s = S(l);
    struct side* side = active_side(s);
    int at = at_of(side, slot);
    if (s->page == PD_PAGE_TRADE) {
        side->mark = side->mark == at ? PD_AT_NONE : at;
        return;
    }
    struct slot_view m;
    if (s->held == PD_AT_NONE) {
        if (slot_at(side, at, &m) && !look_only(s)) s->held = at;
        return;
    }
    const char* why = side->ds ? lib_dsed_move(s->held, at) : pd_save_move_at(&side->save, s->held, at);
    if (why) message(s, "CAN'T MOVE IT", why, NULL);
    s->held = PD_AT_NONE;
}

static void leave(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    if (s->page == PD_PAGE_TRADE && s->stage == PICK_B) {
        s->stage = PICK_A;
        fill_pick(l);
        return;
    }
    if (s->page == PD_PAGE_EDITOR && s->stage == OPEN && side_changed(&s->sides[0])) {
        confirm(s, C_LEAVE, 0, "LEAVE", "Leave without writing the changes?", NULL);
        return;
    }
    if (s->page == PD_PAGE_TRADE && s->stage == OPEN && trades_changed(s)) {
        confirm(s, C_LEAVE, 0, "DISCARD CHANGES?", "The trades you made aren't saved.", "Leave without saving them?");
        return;
    }
    s->stage = PICK_A;
    s->held = PD_AT_NONE;
    s->monPage = false;
    lib_dsed_close();
    s->sides[0].ds = false;
    fill_pick(l);
    col_back(l);
}

static void answer(struct pd_library* l, bool yes) {
    struct pd_library_saves* s = S(l);
    int d = s->confirmOf;
    s->dialog = NONE;
    struct pd_save* sv = &s->sides[0].save;
    if (d == C_EVOLVE) {
        if (s->sides[0].ds) do_trade_ds(l, yes);
        else do_trade(l, yes);
        return;
    }
    if (d == C_TRADE_BACK) {
        if (yes && s->sides[0].ds) do_trade_back_ds(l);
        else if (yes) do_trade_back(l);
        return;
    }
    if (!yes) return;
    if (d == C_QUIT) {
        l->quit = true;
    } else if (d == C_WRITE && s->page == PD_PAGE_TRADE) {
        if (write_sides(l, 2)) {
            s->tradeNote[0] = 0;
            message(s, "SAVED", "Both saves are written.", "Backups are in pokedaisy-backups.");
        }
    } else if (d == C_WRITE) {
        if (write_sides(l, 1)) message(s, "SAVED", "The save is written.", "A backup is in pokedaisy-backups.");
    } else if (d == C_LEAVE && s->sides[0].ds && s->confirmArg == 1) {
        lib_dsed_revert(); // UNDO ALL
        gifts_read(s);
    } else if (d == C_LEAVE) {
        if (!s->sides[0].ds) pd_save_revert(sv);
        lib_dsed_close_all();
        s->sides[0].ds = false;
        pd_save_revert(&s->sides[1].save);
        s->tradeNote[0] = 0;
        s->stage = PICK_A;
        s->monPage = false;
        fill_pick(l);
        col_back(l);
    } else if (d == C_RELEASE && s->sides[0].ds) {
        done_or_why(s, lib_dsed_release(s->confirmArg));
    } else if (d == C_RELEASE) {
        if (done_or_why(s, pd_save_release(sv, s->confirmArg))) s->monPage = false;
    } else if (d == C_REGISTER && s->sides[0].ds) {
        lib_dsed_register_owned();
    } else if (d == C_REGISTER) {
        pd_save_register_owned(sv);
    } else if ((d == C_SEEN || d == C_CAUGHT) && s->sides[0].ds) {
        lib_dsed_mark_all(d == C_CAUGHT);
    } else if (d == C_SEEN || d == C_CAUGHT) {
        pd_save_mark_all_dex(sv, d == C_CAUGHT);
    } else if (d == C_EVENT) {
        if (done_or_why(s, pd_save_give_event(sv, (enum pd_save_event) s->confirmArg)))
            message(s, "GIVEN", "It's in the key items pocket.", pd_save_event_note(sv));
    } else if (d == C_ADD_CARD) {
        add_gift(s);
    } else if (d == C_LINK) {
        do_link(s);
    } else if (d == C_BRING_BACK || d == C_PUT_BACK) {
        journey_answer(s, d, s->confirmArg);
    }
}

bool lib_saves_unsaved(const struct pd_library* l) {
    const struct pd_library_saves* s = l->saves;
    if (!s || s->stage != OPEN) return false;
    return s->page == PD_PAGE_TRADE ? trades_changed(s) : side_changed((struct side*) &s->sides[0]);
}

void lib_saves_ask_quit(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    if (s->dialog != NONE) return;
    confirm(s, C_QUIT, 0, "CLOSE POKEDAISY?", s->page == PD_PAGE_TRADE ? "The trades you made aren't saved." : "Your changes aren't saved.",
            "Close without saving them?");
}

static int dx_of(unsigned down) { return !!(down & PD_LIB_RIGHT) - !!(down & PD_LIB_LEFT); }
static int dy_of(unsigned down) { return !!(down & PD_LIB_DOWN) - !!(down & PD_LIB_UP); }

static void pick_keys(struct pd_library* l, unsigned down) {
    struct pd_library_saves* s = S(l);
    int dy = dy_of(down), n = s->pickCount;
    if (down & PD_LIB_L) dy = -8;
    if (down & PD_LIB_R) dy = 8;
    if (dy && n) {
        int at = s->pickSelected + dy;
        if (dy == 1 || dy == -1) at = (at + n) % n;
        else at = at < 0 ? 0 : at >= n ? n - 1 : at;
        s->pickSelected = at;
        // Keep it in view (the window's list shows about nine rows).
        int view = lib_embedded ? ((LIB_H - 37 - BUTTON_H - 2 * LIB_M - 2 - 18) / ROW_H) * ROW_H : 9 * ROW_H;
        if (at * ROW_H < s->pickScroll) s->pickScroll = at * ROW_H;
        if ((at + 1) * ROW_H > s->pickScroll + view) s->pickScroll = (at + 1) * ROW_H - view;
    }
    if (down & (PD_LIB_A | PD_LIB_B)) pick_done(l, down & PD_LIB_A);
}

void lib_saves_keys(struct pd_library* l, unsigned down) {
    struct pd_library_saves* s = S(l);
    if (s->dialog == MESSAGE) {
        if (down & (PD_LIB_A | PD_LIB_B)) s->dialog = NONE;
        return;
    }
    if (s->dialog == NUMBER) {
        int dx = dx_of(down);
        s->digit = (s->digit + dx + s->digits) % s->digits;
        if (down & PD_LIB_UP) number_step(s, s->digit, 1);
        if (down & PD_LIB_DOWN) number_step(s, s->digit, -1);
        if (down & (PD_LIB_A | PD_LIB_B)) number_done(s, down & PD_LIB_A);
        return;
    }
    if (s->dialog == PICK) {
        pick_keys(l, down);
        return;
    }
    if (s->dialog != NONE) {
        if (down & (PD_LIB_A | PD_LIB_B)) answer(l, down & PD_LIB_A);
        return;
    }
    if (s->stage == LOADING) return;
    if (s->stage == COLLECTION) {
        col_keys(l, down);
        return;
    }
    int dx = dx_of(down), dy = dy_of(down);
    if (s->stage != OPEN) {
        if (down & PD_LIB_Y && s->page == PD_PAGE_EDITOR && s->stage == PICK_A) {
            col_open(l);
            return;
        }
        bool grid = lib_grid(l);
        if (dx || dy) lib_list_move(&s->pick, grid ? dx : 0, dy, l->columns, 0, grid);
        if (down & PD_LIB_A && s->pick.count) picked(l, s->pick.items[s->pick.selected]);
        if (down & PD_LIB_B) leave(l);
        return;
    }
    if (s->page == PD_PAGE_EDITOR) {
        if (s->monPage && s->textPage) {
            s->textScroll += dy * 24; // the drawing keeps it in the text
            if (s->textScroll < 0) s->textScroll = 0;
            if (s->textPage == CHECK_TEXT && down & (PD_LIB_L | PD_LIB_R)) step_mon(s, down & PD_LIB_L ? -1 : 1);
            if (down & (PD_LIB_A | PD_LIB_B)) text_done(s, !(down & PD_LIB_B));
            return;
        }
        if (down & PD_LIB_X) {
            ask_write(s);
            return;
        }
        if (s->monPage) {
            if (dy) page_move_row(s, dy);
            if (dx) page_step(s, dx);
            if (down & PD_LIB_L) step_mon(s, -1);
            if (down & PD_LIB_R) step_mon(s, 1);
            if (down & PD_LIB_A) page_act(l);
            if (down & PD_LIB_B) s->monPage = false;
            return;
        }
        if (down & PD_LIB_SELECT) {
            open_tab(s, (s->tab + 1) % editor_tab_count(s));
            return;
        }
        if (s->tab == TAB_JOURNEY) {
            journey_keys(l, down);
            return;
        }
        if (s->tab == TAB_BAG) {
            int n = bag_count(s), rows = s->sides[0].ds ? n : n + 1; // past the last stack: ADD AN ITEM (GBA)
            if (dy && rows) s->bagRow = (s->bagRow + dy + rows) % rows;
            if (down & PD_LIB_L) step_pocket(s, -1);
            if (down & PD_LIB_R) step_pocket(s, 1);
            if (down & PD_LIB_A) bag_act(s);
            if (down & PD_LIB_Y) pick_add_item(s);
            if (down & PD_LIB_B) leave(l);
            return;
        }
        if (s->tab == TAB_TRAINER && s->missingOpen) {
            int n = s->missingCount;
            if (n && dy) s->missingRow = (s->missingRow + dy + n) % n;
            if (n && down & PD_LIB_L) s->missingRow = s->missingRow > 8 ? s->missingRow - 8 : 0;
            if (n && down & PD_LIB_R) s->missingRow = s->missingRow + 8 < n ? s->missingRow + 8 : n - 1;
            if (down & PD_LIB_B) s->missingOpen = false;
            return;
        }
        if (s->tab == TAB_TRAINER) {
            if (dy) trainer_move(l, dy);
            if (down & PD_LIB_A) trainer_act(l);
            if (down & PD_LIB_B) leave(l);
            return;
        }
    }
    if (dx || dy) move_cursor(s, dx, dy);
    if (down & PD_LIB_L) step_box(s, -1);
    if (down & PD_LIB_R) step_box(s, 1);
    if (down & PD_LIB_A) {
        if (s->button >= 0) act_button(l, s->button);
        else act_slot(l, s->cursor);
    }
    if (s->page == PD_PAGE_EDITOR && down & PD_LIB_Y && s->button < 0 && s->held == PD_AT_NONE) open_mon_page(s, cursor_at(s));
    if (s->page == PD_PAGE_TRADE && down & PD_LIB_X) s->active = 1 - s->active;
    if (s->page == PD_PAGE_TRADE && down & PD_LIB_Y) start_trade(l);
    if (s->page == PD_PAGE_TRADE && down & PD_LIB_SELECT) ask_write_trades(s);
    if (down & PD_LIB_B) {
        if (s->held != PD_AT_NONE) s->held = PD_AT_NONE;
        else leave(l);
    }
}

void lib_saves_tap(struct pd_library* l, int hit) {
    struct pd_library_saves* s = S(l);
    if (s->dialog == MESSAGE) {
        if (hit == HIT_YES || hit == HIT_NO || hit == HIT_MESSAGE) s->dialog = NONE;
        return;
    }
    if (s->dialog == NUMBER) {
        if (hit >= HIT_DIGIT_UP && hit < HIT_DIGIT_UP + 8) {
            s->digit = hit - HIT_DIGIT_UP;
            number_step(s, s->digit, 1);
        } else if (hit >= HIT_DIGIT_DOWN && hit < HIT_DIGIT_DOWN + 8) {
            s->digit = hit - HIT_DIGIT_DOWN;
            number_step(s, s->digit, -1);
        } else if (hit == HIT_YES || hit == HIT_NO) number_done(s, hit == HIT_YES);
        return;
    }
    if (s->dialog == PICK) {
        if (hit >= HIT_CHOICE && hit < HIT_CHOICE + PICK_MAX) {
            s->pickSelected = hit - HIT_CHOICE;
            pick_done(l, true);
        } else if (hit == HIT_NO || hit == HIT_PICK_CLOSE) pick_done(l, false);
        return;
    }
    if (s->dialog != NONE) {
        if (hit == HIT_YES || hit == HIT_NO) answer(l, hit == HIT_YES);
        return;
    }
    if (s->stage == COLLECTION) {
        col_tap(l, hit);
        return;
    }
    if (s->stage == PICK_A || s->stage == PICK_B) {
        if (hit == HIT_COLLECTION) {
            col_open(l);
            return;
        }
        int i = lib_list_hit(&s->pick, hit);
        if (i >= 0) {
            if (i == s->pick.selected) picked(l, s->pick.items[i]);
            s->pick.selected = i;
        }
        if (hit == HIT_DONE) leave(l);
        return;
    }
    if (s->stage != OPEN) return;
    if (s->page == PD_PAGE_EDITOR) {
        if (hit >= HIT_TAB && hit < HIT_TAB + editor_tab_count(s)) {
            open_tab(s, hit - HIT_TAB);
            return;
        }
        if (s->monPage && s->textPage) {
            if (s->textPage == CHECK_TEXT && (hit == HIT_BOX_PREV || hit == HIT_BOX_NEXT)) step_mon(s, hit == HIT_BOX_PREV ? -1 : 1);
            else if (hit == HIT_DONE || hit == HIT_WRITE) text_done(s, hit == HIT_WRITE);
            return;
        }
        if (s->monPage) {
            if (hit >= HIT_EDIT_ROW && hit < HIT_EDIT_ROW + ROW_COUNT) {
                int r = hit - HIT_EDIT_ROW;
                if (r == s->row) page_act(l);
                s->row = r;
            } else if (hit >= HIT_EDIT_DEC && hit < HIT_EDIT_DEC + ROW_COUNT) {
                s->row = hit - HIT_EDIT_DEC;
                page_step(s, -1);
            } else if (hit >= HIT_EDIT_INC && hit < HIT_EDIT_INC + ROW_COUNT) {
                s->row = hit - HIT_EDIT_INC;
                page_step(s, 1);
            } else if (hit == HIT_BOX_PREV) step_mon(s, -1);
            else if (hit == HIT_BOX_NEXT) step_mon(s, 1);
            else if (hit == HIT_DONE) s->monPage = false;
            else if (hit == HIT_WRITE) ask_write(s);
            return;
        }
        if (s->tab == TAB_JOURNEY) {
            journey_tap(l, hit);
            return;
        }
        if (s->tab == TAB_BAG) {
            if (hit >= HIT_POCKET && hit < HIT_POCKET + PD_BAG_POCKETS) {
                s->pocket = hit - HIT_POCKET;
                s->bagRow = s->bagScroll = 0;
            } else if (hit >= HIT_EDIT_ROW && hit < HIT_EDIT_ROW + LIB_DS_BAG_MAX) {
                int r = hit - HIT_EDIT_ROW;
                if (r == s->bagRow) bag_act(s);
                s->bagRow = r;
            } else if (hit == HIT_BUTTON) pick_add_item(s);
            else if (hit == HIT_BOX_PREV) step_pocket(s, -1);
            else if (hit == HIT_BOX_NEXT) step_pocket(s, 1);
            else if (hit == HIT_WRITE) ask_write(s);
            return;
        }
        if (s->tab == TAB_TRAINER && s->missingOpen) {
            if (hit >= HIT_EDIT_ROW && hit < HIT_EDIT_ROW + MISSING_MAX) s->missingRow = hit - HIT_EDIT_ROW;
            else if (hit == HIT_DONE) s->missingOpen = false;
            return;
        }
        if (s->tab == TAB_TRAINER) {
            if (hit >= HIT_EDIT_ROW && hit < HIT_EDIT_ROW + 32) {
                int r = hit - HIT_EDIT_ROW;
                if (r == s->trainerRow) trainer_act(l);
                s->trainerRow = r;
            } else if (hit == HIT_WRITE) ask_write(s);
            return;
        }
    }
    struct side* side = active_side(s);
    if (hit >= HIT_SLOT && hit < HIT_SLOT + view_slots(side)) {
        s->cursor = hit - HIT_SLOT;
        s->button = -1;
        act_slot(l, s->cursor);
    } else if (hit == HIT_BOX_PREV) {
        step_box(s, -1);
    } else if (hit == HIT_BOX_NEXT) {
        step_box(s, 1);
    } else if (hit == HIT_SIDE_A || hit == HIT_SIDE_B) {
        s->active = hit == HIT_SIDE_B;
    } else if (hit >= HIT_BUTTON && hit < HIT_BUTTON + BUTTONS) {
        s->button = hit - HIT_BUTTON;
        act_button(l, s->button);
    } else if (hit == HIT_DONE) {
        leave(l);
    }
}

// --- drawing: the touch screen ---

static void draw_mon(struct pd_library_saves* s, struct pd_canvas* c, const struct pd_mon* m, int x, int y, bool faded) {
    int species = m->egg ? PD_SPECIES_EGG : m->species;
    if (!s->icons || !pd_draw_mon_icon(c, &s->names, species, x, y, faded)) pd_draw_party_ball(c, x + 6, y + 8);
}

static void slot_draw(struct pd_library_saves* s, struct pd_canvas* c, struct side* side, int at, const struct slot_view* v, int x, int y, bool faded) {
    ds_use(side);
    if (side->ds) lib_dsed_draw_mon(c, at, x, y, faded);
    else draw_mon(s, c, &v->m, x, y, faded);
}

// A title between two arrow buttons (the box's name, a Pokémon's).
void lib_arrow_head(struct pd_canvas* c, int x, int y, int w, const char* head) {
    lib_button(c, x, y, 26, 20, "", false, HIT_BOX_PREV);
    pd_triangle(c, x + 9, y + 5, 5, PD_LEFT, PD_VALUE);
    lib_button(c, x + w - 26, y, 26, 20, "", false, HIT_BOX_NEXT);
    pd_triangle(c, x + w - 15, y + 5, 5, PD_RIGHT, PD_VALUE);
    int tf = pd_title_box(c, x + 29, y, w - 58, 20, PD_TITLE_FILL);
    pd_text_fit(c, x + 29 + (w - 58 - pd_text_width(head)) / 2, pd_text_y(y, 20), w - 58 - 2 * tf, head, PD_TITLE_TEXT, PD_TITLE_SHADOW);
}

static void box_view(struct pd_library* l, struct pd_canvas* c, struct side* side, int y, int h) {
    ds_use(side);
    struct pd_library_saves* s = S(l);
    int x = PAGE_X, w = PAGE_W;
    // The party's or the box's name between its arrows (L / R).
    char name[48], head[72];
    if (side->box == PARTY_VIEW) snprintf(head, sizeof head, pd_tr("PARTY  %d/6"), side_party_count(side));
    else if (side->ds) {
        lib_dsed_box_name(side->box, name, sizeof name);
        snprintf(head, sizeof head, "%s  %d/%d", name, lib_dsed_box_count(side->box), box_slots(side));
    } else {
        pd_save_box_name(&side->save, side->box, name, sizeof name);
        snprintf(head, sizeof head, "%s  %d/%d", name, pd_save_box_count(&side->save, side->box), BOX_SLOTS);
    }
    lib_arrow_head(c, x, y, w, head);
    y += 23;
    h -= 23;
    int f = pd_list_box(c, x, y, w, h);
    int cols = view_cols(side), rows = view_rows(side), slots = view_slots(side);
    int cw = (w - 2 * f - 4) / cols, ch = (h - 2 * f - 4) / rows;
    int gx = x + f + 2 + (w - 2 * f - 4 - cw * cols) / 2, gy = y + f + 2;
    bool party = side->box == PARTY_VIEW;
    int count = side_party_count(side);
    pd_clip(c, x + f, y + f, w - 2 * f, h - 2 * f);
    for (int i = 0; i < slots; i++) {
        int cx = gx + (i % cols) * cw, cy = gy + (i / cols) * ch, at = at_of(side, i);
        bool cursor = s->cursor == i && s->button < 0 && s->dialog == NONE, marked = side->mark == at, held = s->held == at;
        if (party && i < count) pd_round_rect(c, cx + 2, cy + 1, cw - 4, ch - 2, 3, pd_mix(PD_LIST_FILL, PD_TITLE_FILL, 110));
        if (cursor) pd_round_rect(c, cx + 1, cy, cw - 2, ch, 3, PD_ROW_SELECTED);
        if (marked) {
            pd_round_rect(c, cx + 1, cy, cw - 2, ch, 3, PD_VALUE);
            pd_round_rect(c, cx + 3, cy + 2, cw - 6, ch - 4, 2, cursor ? PD_ROW_SELECTED : PD_LIST_FILL);
        }
        struct slot_view m;
        if (slot_at(side, at, &m)) {
            if (party) {
                // The party menu's row: the icon, then the name over its level.
                slot_draw(s, c, side, at, &m, cx + 4, cy + (ch - 32) / 2 - 1, held);
                char lv[16];
                if (m.egg) snprintf(lv, sizeof lv, "EGG");
                else snprintf(lv, sizeof lv, "Lv%d", m.level);
                pd_text_fit(c, cx + 40, cy + ch / 2 - 15, cw - 44, m.name, held ? PD_MUTED : PD_LABEL, held ? PD_MUTED_SHADOW : PD_LABEL_SHADOW);
                pd_text(c, cx + 40, cy + ch / 2 + 1, lv, PD_VALUE, PD_VALUE_SHADOW);
            } else {
                slot_draw(s, c, side, at, &m, cx + (cw - 32) / 2, cy + (ch - 32) / 2 - 1, held);
            }
        } else if (party && i == count && (s->held != PD_AT_NONE || s->page == PD_PAGE_TRADE)) {
            pd_text_fit(c, cx + 10, pd_text_y(cy, ch), cw - 14, pd_tr("Join the party"), PD_MUTED, PD_MUTED_SHADOW);
        }
        lib_hit(cx, cy, cw, ch, HIT_SLOT + i);
    }
    pd_unclip(c);
    // The Pokémon picked up rides on the cursor, a little raised (the PC's hand).
    if (s->held != PD_AT_NONE && s->button < 0) {
        struct slot_view m;
        if (slot_at(side, s->held, &m)) {
            int cx = gx + (s->cursor % cols) * cw, cy = gy + (s->cursor / cols) * ch;
            slot_draw(s, c, side, s->held, &m, party ? cx + 4 : cx + (cw - 32) / 2, cy + (ch - 32) / 2 - 9, false);
        }
    }
}

static void buttons(struct pd_library* l, struct pd_canvas* c, const char* const labels[BUTTONS], int on) {
    struct pd_library_saves* s = S(l);
    int y = LIB_H - LIB_M - BUTTON_H, gap = 4, w = (PAGE_W - gap * (BUTTONS - 1)) / BUTTONS;
    for (int i = 0; i < BUTTONS; i++) {
        bool picked = s->button == i || i == on || l->pressedHit == HIT_BUTTON + i;
        lib_button(c, PAGE_X + i * (w + gap), y, i == BUTTONS - 1 ? PAGE_W - i * (w + gap) : w, BUTTON_H, labels[i], picked, HIT_BUTTON + i);
    }
}

// A row of [n] buttons along the bottom, [hits] theirs.
static void bottom_buttons(struct pd_library* l, struct pd_canvas* c, int n, const char* const* labels, const int* hits) {
    int y = LIB_H - LIB_M - BUTTON_H, gap = 4, w = (PAGE_W - gap * (n - 1)) / n;
    for (int i = 0; i < n; i++)
        lib_button(c, PAGE_X + i * (w + gap), y, i == n - 1 ? PAGE_W - i * (w + gap) : w, BUTTON_H, labels[i], l->pressedHit == hits[i], hits[i]);
}

static void number_dialog(struct pd_library_saves* s, struct pd_canvas* c) {
    lib_dim(c);
    lib_hit(0, 0, LIB_W, LIB_H, HIT_MESSAGE);
    int digits = s->digits, dw = 20, w = 232, h = 132, x = (LIB_W - w) / 2, y = (LIB_H - h) / 2;
    int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    pd_text(c, x + f + 6, y + f + 4, number_title(s), PD_VALUE, PD_VALUE_SHADOW);
    char range[32];
    snprintf(range, sizeof range, "%ld - %ld", s->numberMin, s->numberMax);
    pd_text_right(c, x + w - f - 6, y + f + 4, range, PD_MUTED, PD_MUTED_SHADOW);
    char text[12];
    snprintf(text, sizeof text, "%0*ld", digits, s->number);
    bool money = s->numberOf == N_MONEY;
    int dx = x + (w - digits * dw) / 2 + (money ? 6 : 0), dy = y + 44;
    if (money) pd_text(c, dx - 14, dy + 2, "$", PD_LABEL, PD_LABEL_SHADOW);
    for (int i = 0; i < digits; i++) {
        int cx = dx + i * dw;
        bool on = i == s->digit;
        pd_triangle(c, cx + 5, dy - 14, 5, PD_UP, on ? PD_VALUE : PD_MUTED);
        pd_triangle(c, cx + 5, dy + 22, 5, PD_DOWN, on ? PD_VALUE : PD_MUTED);
        if (on) pd_round_rect(c, cx, dy, dw - 2, 20, 3, PD_LIST_FILL);
        char d[2] = { text[i], 0 };
        pd_text(c, cx + (dw - 2 - pd_text_width(d)) / 2, dy + 2, d, PD_LABEL, PD_LABEL_SHADOW);
        lib_hit(cx - 2, dy - 18, dw, 18, HIT_DIGIT_UP + i);
        lib_hit(cx - 2, dy + 20, dw, 18, HIT_DIGIT_DOWN + i);
    }
    int by = y + h - f - BUTTON_H - 4, bw = 84;
    lib_button(c, x + w / 2 - bw - 6, by, bw, BUTTON_H, "OK", true, HIT_YES);
    lib_button(c, x + w / 2 + 6, by, bw, BUTTON_H, "CANCEL", false, HIT_NO);
}

static void pick_dialog(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    lib_dim(c);
    lib_hit(0, 0, LIB_W, LIB_H, HIT_PICK_CLOSE);
    int x = PAGE_X + 8, w = PAGE_W - 16, y = 10, th = 24;
    int tf = pd_title_box(c, x, y, w, th, PD_TITLE_FILL);
    pd_text_fit(c, x + tf + 6, pd_text_y(y, th), w - 2 * tf - 12, pd_tr(s->pickTitle), PD_TITLE_TEXT, PD_TITLE_SHADOW);
    int ly = y + th + 3, lh = LIB_H - ly - BUTTON_H - 2 * LIB_M - 2;
    int f = pd_list_box(c, x, ly, w, lh);
    int top = ly + f + 2, view = lh - 2 * f - 4, total = s->pickCount * ROW_H;
    if (s->pickScroll > total - view) s->pickScroll = total - view;
    if (s->pickScroll < 0) s->pickScroll = 0;
    int lx = x + f + 6, lw = w - 2 * f - 12 - (total > view ? 10 : 0);
    pd_clip(c, x + f, top, w - 2 * f, view);
    for (int i = 0; i < s->pickCount; i++) {
        int ry = top + i * ROW_H - s->pickScroll;
        if (ry + ROW_H <= top || ry >= top + view) continue;
        bool on = i == s->pickSelected || l->pressedHit == HIT_CHOICE + i;
        if (on) pd_fill(c, lx - 4, ry, lw + 8, ROW_H, PD_ROW_SELECTED);
        pd_text_fit(c, lx, pd_text_y(ry, ROW_H), lw, pd_tr(s->pickLabels[i]), on ? PD_VALUE : PD_LABEL, on ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        int vy = ry < top ? top : ry, vh = (ry + ROW_H > top + view ? top + view : ry + ROW_H) - vy;
        lib_hit(x + f, vy, w - 2 * f, vh, HIT_CHOICE + i);
    }
    pd_unclip(c);
    lib_scroll_bar(c, x + w - f - 8, top + 1, view - 2, total, view, &s->pickScroll);
    int by = LIB_H - LIB_M - BUTTON_H - 2;
    lib_button(c, x + (w - 100) / 2, by, 100, BUTTON_H, "CANCEL", l->pressedHit == HIT_NO, HIT_NO);
}

static const char* tool_title(const struct pd_library_saves* s) {
    return s->page == PD_PAGE_EDITOR ? "SAVE EDITOR" : "TRADE SAVES";
}

// SAVE EDITOR's tabs along the title row, the battery in a window of its own at its right.
static void editor_tabs(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    static const char* const NAMES[TABS] = { "POKéMON", "BAG", "TRAINER", "JOURNEY" };
    static const int tabs[TABS] = { TAB_MONS, TAB_BAG, TAB_TRAINER, TAB_JOURNEY };
    const int n = editor_tab_count(s);
    int y = TITLE_Y, gap = 4, bw = lib_battery_width() ? lib_battery_width() + 14 : 0;
    int w = (PAGE_W - gap * (n - 1) - (bw ? bw + gap : 0)) / n;
    if (bw) lib_battery_box(c, PAGE_X + PAGE_W - bw, y, bw, TITLE_H);
    // As wide as each other, or where a language's word doesn't fit that, as wide as their words.
    int words = 0, longest = 0;
    for (int k = 0; k < n; k++) {
        const int tw = pd_text_width(pd_tr(NAMES[k]));
        words += tw;
        if (tw > longest) longest = tw;
    }
    const int spare = n * w - words;
    const bool byWord = longest > w - 8 && spare >= n * 4;
    int x = PAGE_X - gap;
    for (int k = 0, before = 0; k < n; k++) {
        int i = tabs[k], tw = pd_text_width(pd_tr(NAMES[i]));
        x += before + gap;
        if (byWord) w = tw + spare / n;
        before = w;
        bool on = s->tab == i;
        pd_chip_face(c, x, y, w, TITLE_H, on);
        pd_text_fit(c, x + (byWord || w - tw > 8 ? (w - tw) / 2 : 4), pd_text_y(y, TITLE_H), byWord ? tw : w - 8, pd_tr(NAMES[i]), pd_chip_text(on),
                    pd_chip_shadow(on));
        if (on && !pd_style) pd_fill(c, x + 6, y + TITLE_H - 5, w - 12, 2, PD_VALUE);
        lib_hit(x, y, w, TITLE_H, HIT_TAB + i);
    }
}

// A list of rows (label, value) in a window, the cursor's row white, ◀ / ▶ where a value steps.

static void row_list(struct pd_library* l, struct pd_canvas* c, int y, int h, const struct row_draw* rows, const int* ids, int n, int selected,
                     int* scroll, int valuesAt, bool follow) {
    int x = PAGE_X, w = PAGE_W;
    int f = pd_list_box(c, x, y, w, h);
    int top = y + f + 2, view = h - 2 * f - 4, total = n * ROW_H;
    int sel = -1;
    for (int i = 0; i < n; i++)
        if (ids[i] == selected) sel = i;
    if (follow && sel >= 0) {
        if (sel * ROW_H < *scroll) *scroll = sel * ROW_H - (sel > 0 && rows[sel - 1].group ? ROW_H : 0);
        if ((sel + 1) * ROW_H > *scroll + view) *scroll = (sel + 1) * ROW_H - view;
    }
    if (*scroll > total - view) *scroll = total - view;
    if (*scroll < 0) *scroll = 0;
    int lx = x + f + 6, lw = w - 2 * f - 12 - (total > view ? 10 : 0);
    pd_clip(c, x + f, top, w - 2 * f, view);
    for (int i = 0; i < n; i++) {
        int ry = top + i * ROW_H - *scroll;
        if (ry + ROW_H <= top || ry >= top + view) continue;
        const struct row_draw* r = &rows[i];
        int ty = pd_text_y(ry, ROW_H);
        if (r->group) {
            if (pd_cur->groupTitleFill != PD_NO_SHADOW) pd_fill(c, lx - 4, ry + 1, pd_text_width(pd_tr(r->label)) + 8, ROW_H - 2, pd_cur->groupTitleFill);
            pd_text(c, lx, ty, pd_tr(r->label), pd_cur->groupTitleText, pd_cur->groupTitleShadow);
            if (r->value[0]) pd_text_right(c, lx + lw, ty, pd_tr(r->value), PD_MUTED, PD_MUTED_SHADOW);
            continue;
        }
        bool on = i == sel || l->pressedHit == HIT_EDIT_ROW + ids[i];
        if (on) pd_fill(c, lx - 4, ry, lw + 8, ROW_H, PD_ROW_SELECTED);
        const int valueAt = r->right ? lw - pd_text_width(pd_tr(r->value)) : valuesAt;
        pd_text_fit(c, lx, ty, r->wide ? lw : valueAt - 6, pd_tr(r->label), PD_LABEL, PD_LABEL_SHADOW);
        int vx = lx + valueAt, vw = lw - valueAt;
        int vy = ry < top ? top : ry, vh = (ry + ROW_H > top + view ? top + view : ry + ROW_H) - vy;
        lib_hit(x + f, vy, w - 2 * f, vh, HIT_EDIT_ROW + ids[i]);
        uint32_t vc = r->muted ? PD_MUTED : PD_VALUE, vs = r->muted ? PD_MUTED_SHADOW : PD_VALUE_SHADOW;
        if (r->steps) {
            // ◀ value ▶: the arrows step it, a tap on the row opens its window.
            pd_triangle(c, vx, ty + 3, 4, PD_LEFT, on ? PD_VALUE : PD_MUTED);
            pd_triangle(c, lx + lw - 5, ty + 3, 4, PD_RIGHT, on ? PD_VALUE : PD_MUTED);
            pd_text_fit(c, vx + 10, ty, vw - 22, pd_tr(r->value), vc, vs);
            lib_hit(vx - 6, vy, 22, vh, HIT_EDIT_DEC + ids[i]);
            lib_hit(lx + lw - 16, vy, 24, vh, HIT_EDIT_INC + ids[i]);
        } else {
            pd_text_fit(c, vx, ty, vw, pd_tr(r->value), vc, vs);
        }
    }
    pd_unclip(c);
    lib_scroll_bar(c, x + w - f - 8, top + 1, view - 2, total, view, scroll);
}

// CHECK's findings or a pasted set's changes, wrapped lines that scroll; the marks as in the app: ! never made, ? odd, - fine.
static void text_page(struct pd_library* l, struct pd_canvas* c, const char* name) {
    struct pd_library_saves* s = S(l);
    const bool checked = s->textPage == CHECK_TEXT;
    int y = TITLE_Y + TITLE_H + LIB_M;
    if (checked) lib_arrow_head(c, PAGE_X, y, PAGE_W, name);
    else {
        const char* title = pd_tr("PASTE A SET");
        int tf = pd_title_box(c, PAGE_X, y, PAGE_W, 20, PD_TITLE_FILL);
        pd_text_fit(c, PAGE_X + (PAGE_W - pd_text_width(title)) / 2, pd_text_y(y, 20), PAGE_W - 2 * tf, title, PD_TITLE_TEXT, PD_TITLE_SHADOW);
    }
    y += 23;
    const int h = LIB_H - y - BUTTON_H - 2 * LIB_M, line = 15, f = pd_list_box(c, PAGE_X, y, PAGE_W, h);
    const int top = y + f + 2, view = h - 2 * f - 4, lx = PAGE_X + f + 6, lw = PAGE_W - 2 * f - 22;
    const enum pd_set_mark worst = pd_set_worst(&setLines);
    static int total;
    if (s->textScroll > total - view) s->textScroll = total - view;
    if (s->textScroll < 0) s->textScroll = 0;
    int ty = top + 2 - s->textScroll;
    pd_clip(c, PAGE_X + f, top, PAGE_W - 2 * f, view);
#define LINES(text, x, color) do { \
        int n_ = pd_text_wrap(NULL, (x), ty, lx + lw - (x), line, 40, text, color, color##_SHADOW); \
        if (ty + n_ * line > top && ty < top + view) pd_text_wrap(c, (x), ty, lx + lw - (x), line, 40, text, color, color##_SHADOW); \
        ty += n_ * line; \
    } while (0)
    if (checked)
        LINES(pd_tr(worst == PD_SET_WRONG ? "This game never makes the lines marked !" : worst == PD_SET_ODD ? "Nothing impossible, but look at the lines marked ?"
                                                                                                       : "Nothing wrong in what's checked"), lx, PD_VALUE);
    else if (!s->pasteChanges) LINES(pd_tr("Nothing here would change."), lx, PD_LABEL);
    static const enum pd_set_mark PARTS[2][3] = { { PD_SET_OK, PD_SET_NOT_COVERED, PD_SET_NOT_COVERED }, { PD_SET_CHANGE, PD_SET_REFUSED, PD_SET_NOTE } };
    for (int k = 0; k < (checked ? 2 : 3); k++) {
        const enum pd_set_mark of = PARTS[!checked][k];
        bool first = true;
        for (int i = 0; i < setLines.count; i++) {
            const struct pd_set_line* t = &setLines.at[i];
            if (t->mark != of && !(of == PD_SET_OK && (t->mark == PD_SET_ODD || t->mark == PD_SET_WRONG))) continue;
            if (first && (k || checked)) ty += 6;
            if (first && of == PD_SET_NOT_COVERED) LINES(pd_tr("NOT CHECKED"), lx, PD_VALUE);
            if (first && of == PD_SET_REFUSED) LINES(pd_tr("Left as it is:"), lx, PD_VALUE);
            first = false;
            if (!checked) {
                LINES(t->text, lx, PD_LABEL);
                continue;
            }
            const char* mark = t->mark == PD_SET_WRONG ? "!" : t->mark == PD_SET_ODD ? "?" : "-";
            if (ty + line > top && ty < top + view) {
                if (t->mark == PD_SET_WRONG || t->mark == PD_SET_ODD) pd_text(c, lx, ty, mark, PD_VALUE, PD_VALUE_SHADOW);
                else pd_text(c, lx, ty, mark, PD_MUTED, PD_MUTED_SHADOW);
            }
            if (t->mark == PD_SET_NOT_COVERED) LINES(t->text, lx + 10, PD_MUTED);
            else LINES(t->text, lx + 10, PD_LABEL);
        }
    }
#undef LINES
    pd_unclip(c);
    total = ty + s->textScroll - top + 4;
    lib_scroll_bar(c, PAGE_X + PAGE_W - f - 8, top + 1, view - 2, total, view, &s->textScroll);
    static const char* const ASK[2] = { "CANCEL", "PASTE" };
    static const char* const BACK[1] = { "BACK" };
    static const int HITS[2] = { HIT_DONE, HIT_WRITE };
    if (!checked && s->pasteChanges) bottom_buttons(l, c, 2, ASK, HITS);
    else bottom_buttons(l, c, 1, BACK, HITS);
}

// A DS save's page: its name between the arrows, LEVEL, FRIENDSHIP, IVs and EVs.
static void mon_page_ds(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    const struct lib_ds_traits* t = lib_dsed_traits();
    struct lib_ds_page p;
    if (!lib_dsed_page(s->monAt, &p)) {
        s->monPage = false;
        return;
    }
    if (s->textPage) {
        text_page(l, c, p.nickname);
        return;
    }
    int y = TITLE_Y + TITLE_H + LIB_M;
    lib_arrow_head(c, PAGE_X, y, PAGE_W, p.nickname);
    y += 23;
    int total = 0;
    for (int i = 0; i < 6; i++) total += p.evs[i];
    static struct row_draw rows[ROW_COUNT];
    static int ids[ROW_COUNT];
    int n = 0;
    for (int r = 0; r < ROW_COUNT; r++) {
        if (!row_shown(s, r)) continue;
        struct row_draw* d = &rows[n];
        memset(d, 0, sizeof *d);
        ids[n++] = r;
        d->group = row_group(r);
        if (r == R_LEVEL) {
            d->label = "LEVEL";
            snprintf(d->value, sizeof d->value, "%d", p.level);
            d->steps = true;
        } else if (r == R_NATURE) {
            d->label = "NATURE";
            snprintf(d->value, sizeof d->value, "%s", pd_nature_names[p.nature % 25]);
            d->steps = true;
        } else if (r == R_GENDER) {
            d->label = "GENDER";
            snprintf(d->value, sizeof d->value, "%s", p.gender == 0 ? "MALE" : p.gender == 1 ? "FEMALE" : "NONE");
            d->muted = !p.bothGenders;
        } else if (r == R_SHINY) {
            d->label = "SHINY";
            snprintf(d->value, sizeof d->value, "%s", p.shiny ? "YES" : "NO");
        } else if (r == R_ABILITY) {
            d->label = "ABILITY";
            snprintf(d->value, sizeof d->value, "%s", lib_dsed_ability_name(p.ability));
            d->muted = !p.otherAbility;
        } else if (r == R_FRIENDSHIP) {
            d->label = "FRIENDSHIP";
            snprintf(d->value, sizeof d->value, "%d", p.friendship);
            d->steps = true;
        } else if (r == R_NICKNAME) {
            d->label = "NICKNAME";
            snprintf(d->value, sizeof d->value, "%s", p.nickname);
            d->muted = !p.own;
        } else if (r == R_ITEM) {
            char name[64];
            d->label = "ITEM";
            snprintf(d->value, sizeof d->value, "%s", p.heldItem ? lib_dsed_item_name(p.heldItem, name, sizeof name) : "NONE");
            d->muted = lib_dsed_is_mail(p.heldItem);
        } else if (r == G_IVS) {
            d->label = t->dvs ? "DVs" : "IVs";
            snprintf(d->value, sizeof d->value, "0 - %d", t->ivMax);
        } else if (r >= R_IV && r < R_IV + 6) {
            d->label = stat_name(s, r - R_IV);
            snprintf(d->value, sizeof d->value, "%d", p.ivs[r - R_IV]);
            d->muted = t->dvs && r == R_IV;
            d->steps = !d->muted;
        } else if (r == G_EVS) {
            d->label = t->dvs ? "STAT EXPERIENCE" : "EVs";
            if (t->evTotal) snprintf(d->value, sizeof d->value, "%d / %d", total, t->evTotal);
            else snprintf(d->value, sizeof d->value, "0 - %d", t->evMax);
        } else if (r >= R_EV && r < R_EV + 6) {
            d->label = stat_name(s, r - R_EV);
            snprintf(d->value, sizeof d->value, "%d", p.evs[r - R_EV]);
            d->steps = true;
        } else if (r == G_MOVES) {
            d->label = "MOVES";
        } else if (r >= R_MOVE && r < R_MOVE + 4) {
            static const char* const MOVES[4] = { "MOVE 1", "MOVE 2", "MOVE 3", "MOVE 4" };
            int mv = p.moves[r - R_MOVE];
            d->label = MOVES[r - R_MOVE];
            snprintf(d->value, sizeof d->value, "%s", mv ? lib_dsed_move_name(mv) : "-");
            d->muted = !mv;
        } else more_row(d, r);
    }
    static int lastRow = -1;
    row_list(l, c, y, LIB_H - y - BUTTON_H - 2 * LIB_M, rows, ids, n, s->row, &s->rowScroll, 104, lastRow != s->row);
    lastRow = s->row;
    static const char* const LABELS[2] = { "DONE", "SAVE" };
    static const int HITS[2] = { HIT_DONE, HIT_WRITE };
    bottom_buttons(l, c, 2, LABELS, HITS);
}

static void mon_page(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    if (s->sides[0].ds) {
        mon_page_ds(l, c);
        return;
    }
    struct pd_save* sv = &s->sides[0].save;
    struct pd_box_mon m;
    struct pd_mon pm;
    if (!pd_save_record_at(sv, s->monAt, &m) || !pd_save_mon_at(sv, s->monAt, &pm)) {
        s->monPage = false;
        return;
    }
    if (s->textPage) {
        text_page(l, c, pm.nickname);
        return;
    }
    // Its name between the arrows to the next one (L / R).
    int y = TITLE_Y + TITLE_H + LIB_M;
    lib_arrow_head(c, PAGE_X, y, PAGE_W, pm.nickname);
    y += 23;
    int species = pd_box_mon_species(&m), ivs[6], evs[6], total = 0;
    uint32_t p = pd_box_mon_personality(&m);
    pd_box_mon_ivs(&m, ivs);
    pd_box_mon_evs(&m, evs);
    for (int i = 0; i < 6; i++) total += evs[i];
    static struct row_draw rows[ROW_COUNT];
    static int ids[ROW_COUNT];
    int n = 0;
    char name[32];
    for (int r = 0; r < ROW_COUNT; r++) {
        if (!row_shown(s, r)) continue;
        struct row_draw* d = &rows[n];
        memset(d, 0, sizeof *d);
        ids[n++] = r;
        d->group = row_group(r);
        if (r == R_LEVEL) {
            d->label = "LEVEL";
            snprintf(d->value, sizeof d->value, "%d", pd_save_level_at(sv, s->monAt));
            d->steps = true;
        } else if (r == R_NATURE) {
            d->label = "NATURE";
            snprintf(d->value, sizeof d->value, "%s", pd_nature_names[p % 25]);
            d->steps = true;
        } else if (r == R_GENDER) {
            enum pd_save_gender g = pd_save_gender_of(species, p);
            d->label = "GENDER";
            snprintf(d->value, sizeof d->value, "%s", g == PD_SAVE_MALE ? "MALE" : g == PD_SAVE_FEMALE ? "FEMALE" : "NONE");
            d->muted = !pd_save_both_genders(species);
        } else if (r == R_SHINY) {
            d->label = "SHINY";
            snprintf(d->value, sizeof d->value, "%s", pd_save_is_shiny(p, pd_box_mon_ot_id(&m)) ? "YES" : "NO");
        } else if (r == R_ABILITY) {
            d->label = "ABILITY";
            snprintf(d->value, sizeof d->value, "%s", pd_save_ability_name(pd_save_ability(species, pd_box_mon_ability_num(&m))));
            d->muted = pd_save_ability_count(species) < 2;
        } else if (r == R_FRIENDSHIP) {
            d->label = "FRIENDSHIP";
            snprintf(d->value, sizeof d->value, "%d", pd_box_mon_friendship(&m));
            d->steps = true;
        } else if (r == R_NICKNAME) {
            d->label = "NICKNAME";
            snprintf(d->value, sizeof d->value, "%s", pm.nickname);
            d->muted = !pd_save_is_own(sv, s->monAt);
        } else if (r == R_ITEM) {
            d->label = "ITEM";
            snprintf(d->value, sizeof d->value, "%s", item_text(s, pd_box_mon_item(&m), name, sizeof name));
            d->muted = pd_save_is_mail(pd_box_mon_item(&m));
        } else if (r == G_IVS) {
            d->label = "IVs";
            snprintf(d->value, sizeof d->value, "0 - 31");
        } else if (r >= R_IV && r < R_IV + 6) {
            d->label = STAT_NAMES[r - R_IV];
            snprintf(d->value, sizeof d->value, "%d", ivs[r - R_IV]);
            d->steps = true;
        } else if (r == G_EVS) {
            d->label = "EVs";
            snprintf(d->value, sizeof d->value, "%d / 510", total);
        } else if (r >= R_EV && r < R_EV + 6) {
            d->label = STAT_NAMES[r - R_EV];
            snprintf(d->value, sizeof d->value, "%d", evs[r - R_EV]);
            d->steps = true;
        } else if (r == G_MOVES) {
            d->label = "MOVES";
        } else if (r >= R_MOVE && r < R_MOVE + 4) {
            static const char* const MOVES[4] = { "MOVE 1", "MOVE 2", "MOVE 3", "MOVE 4" };
            int mv = pd_box_mon_move(&m, r - R_MOVE);
            d->label = MOVES[r - R_MOVE];
            snprintf(d->value, sizeof d->value, "%s", mv ? move_text(s, mv, name, sizeof name) : "-");
            d->muted = !mv;
        } else if (r == R_RELEASE) {
            d->label = "RELEASE";
            snprintf(d->value, sizeof d->value, "LET IT GO");
        } else more_row(d, r);
    }
    static int lastRow = -1;
    row_list(l, c, y, LIB_H - y - BUTTON_H - 2 * LIB_M, rows, ids, n, s->row, &s->rowScroll, 104, lastRow != s->row);
    lastRow = s->row;
    static const char* const LABELS[2] = { "DONE", "SAVE" };
    static const int HITS[2] = { HIT_DONE, HIT_WRITE };
    bottom_buttons(l, c, 2, LABELS, HITS);
}

static const char* const POCKET_NAMES[PD_BAG_POCKETS] = { "ITEMS", "BALLS", "TMs", "BERRIES", "KEY" };

// A DS save's bag: the pocket between its arrows (L / R: eight of them, too many for chips), its stacks.
static void bag_tab_ds(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    static int items[LIB_DS_BAG_MAX], counts[LIB_DS_BAG_MAX];
    int y = TITLE_Y + TITLE_H + LIB_M;
    int n = lib_dsed_stacks(s->pocket, items, counts, LIB_DS_BAG_MAX);
    char head[48];
    snprintf(head, sizeof head, "%s  %d", pd_tr(lib_dsed_pocket_name(s->pocket)), n);
    lib_arrow_head(c, PAGE_X, y, PAGE_W, head);
    y += 23;
    if (s->bagRow >= n) s->bagRow = n ? n - 1 : 0;
    static struct row_draw rows[LIB_DS_BAG_MAX];
    static int ids[LIB_DS_BAG_MAX];
    static char names[LIB_DS_BAG_MAX][64];
    for (int i = 0; i < n; i++) {
        memset(&rows[i], 0, sizeof rows[i]);
        ids[i] = i;
        rows[i].label = lib_dsed_item_name(items[i], names[i], sizeof names[i]);
        int most = lib_dsed_stack_most(s->pocket, items[i]);
        if (most || counts[i] > 1) snprintf(rows[i].value, sizeof rows[i].value, "x%d", counts[i]);
        rows[i].muted = !most;
    }
    static int lastRow = -1, lastPocket = -1;
    bool follow = lastRow != s->bagRow || lastPocket != s->pocket;
    row_list(l, c, y, LIB_H - y - BUTTON_H - 2 * LIB_M, rows, ids, n, s->bagRow, &s->bagScroll, PAGE_W - 76, follow);
    lastRow = s->bagRow;
    lastPocket = s->pocket;
    static const char* const LABELS[2] = { "ADD ITEM", "SAVE" };
    static const int HITS[2] = { HIT_BUTTON, HIT_WRITE };
    bottom_buttons(l, c, 2, LABELS, HITS);
}

static void bag_tab(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    if (s->sides[0].ds) {
        bag_tab_ds(l, c);
        return;
    }
    struct pd_save* sv = &s->sides[0].save;
    // The pockets' chips, each as wide as its name and the room left shared out (BERRIES is the long one).
    int y = TITLE_Y + TITLE_H + LIB_M, gap = 3, text = 0;
    for (int i = 0; i < PD_BAG_POCKETS; i++) text += pd_text_width(pd_tr(POCKET_NAMES[i]));
    int extra = (PAGE_W - gap * (PD_BAG_POCKETS - 1) - text) / PD_BAG_POCKETS, x = PAGE_X;
    for (int i = 0; i < PD_BAG_POCKETS; i++) {
        int w = i == PD_BAG_POCKETS - 1 ? PAGE_X + PAGE_W - x : pd_text_width(pd_tr(POCKET_NAMES[i])) + extra;
        lib_button(c, x, y, w, 20, POCKET_NAMES[i], s->pocket == i, HIT_POCKET + i);
        x += w + gap;
    }
    y += 23;
    enum pd_save_pocket p = (enum pd_save_pocket) s->pocket;
    struct pd_stack st[64];
    int n = pd_save_pocket(sv, p, st, 64);
    if (s->bagRow > n) s->bagRow = n;
    static struct row_draw rows[66];
    static int ids[66];
    static char names[66][32];
    for (int i = 0; i <= n; i++) {
        memset(&rows[i], 0, sizeof rows[i]);
        ids[i] = i;
        if (i == n) {
            rows[i].label = p == PD_BAG_KEY ? "" : "+ ADD AN ITEM";
            snprintf(rows[i].value, sizeof rows[i].value, "%d/%d", n, pd_save_pocket_slots(sv, p));
            rows[i].muted = true;
            continue;
        }
        rows[i].label = item_text(s, st[i].item, names[i], sizeof names[i]);
        if (p != PD_BAG_KEY) snprintf(rows[i].value, sizeof rows[i].value, "x%d", st[i].quantity);
        rows[i].muted = pd_save_stack_fixed(p, st[i].item);
    }
    static int lastRow = -1, lastPocket = -1;
    bool follow = lastRow != s->bagRow || lastPocket != s->pocket;
    row_list(l, c, y, LIB_H - y - BUTTON_H - 2 * LIB_M, rows, ids, n + 1, s->bagRow, &s->bagScroll, PAGE_W - 76, follow);
    lastRow = s->bagRow;
    lastPocket = s->pocket;
    static const char* const LABELS[2] = { "ADD ITEM", "SAVE" };
    static const int HITS[2] = { HIT_BUTTON, HIT_WRITE };
    bottom_buttons(l, c, 2, LABELS, HITS);
}

// MISSING's touch screen: the gaps in the Pokédex's order, each with the game that can fill it (grey: none, or not yet).
// A MISSING entry's species: a DS save's by its cart (side 0's).
static const char* missing_species(struct pd_library_saves* s, int species, char* buf, size_t len) {
    if (!s->sides[0].ds) return species_text(s, species, buf, len);
    lib_dsed_use(0);
    snprintf(buf, len, "%s", lib_dsed_species_text(species));
    return buf;
}

static const char* missing_game(struct pd_library* l, const struct pd_missing* e) {
    struct pd_library_saves* s = S(l);
    if (e->source < 0 || e->source >= s->missingSources) return NULL;
    const char* t = l->games[s->missingGames[e->source]].title;
    return !strncmp(t, "Pokémon ", strlen("Pokémon ")) ? t + strlen("Pokémon ") : t;
}

// The long lists' rows (MISSING, JOURNEY: one at a time).
static struct row_draw longRows[MISSING_MAX];
static int longIds[MISSING_MAX];
static char longLabels[MISSING_MAX][64];
static char linkedWith[160];

static void missing_tab(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    int y = TITLE_Y + TITLE_H + LIB_M;
    struct row_draw* rows = longRows;
    int* ids = longIds;
    char name[40];
    for (int i = 0; i < s->missingCount; i++) {
        const struct pd_missing* e = &missing[i];
        struct row_draw* r = &rows[i];
        memset(r, 0, sizeof *r);
        ids[i] = i;
        snprintf(longLabels[i], sizeof longLabels[i], "No.%03d %s", e->number, missing_species(s, e->species, name, sizeof name));
        r->label = longLabels[i];
        const char* game = missing_game(l, e);
        if (!game) snprintf(r->value, sizeof r->value, "NONE");
        else snprintf(r->value, sizeof r->value, "%s", game);
        r->muted = !e->reachable;
    }
    static int lastRow = -1;
    if (!s->missingCount) {
        int f = pd_list_box(c, PAGE_X, y, PAGE_W, 60);
        pd_text(c, PAGE_X + f + 8, y + f + 16, pd_tr("Every Pokémon this Pokédex lists is caught."), PD_LABEL, PD_LABEL_SHADOW);
    } else {
        row_list(l, c, y, LIB_H - y - BUTTON_H - 2 * LIB_M, rows, ids, s->missingCount, s->missingRow, &s->missingScroll, 170,
                 lastRow != s->missingRow);
    }
    lastRow = s->missingRow;
    static const char* const LABELS[1] = { "BACK" };
    static const int HITS[1] = { HIT_DONE };
    bottom_buttons(l, c, 1, LABELS, HITS);
}

static void trainer_tab(struct pd_library* l, struct pd_canvas* c) {
    if (S(l)->missingOpen) {
        missing_tab(l, c);
        return;
    }
    struct pd_library_saves* s = S(l);
    struct pd_save* sv = &s->sides[0].save;
    int y = TITLE_Y + TITLE_H + LIB_M;
    int ids[TRAINER_ROWS], n = trainer_rows(l, ids);
    struct pd_save_dex d;
    if (s->sides[0].ds) memset(&d, 0, sizeof d);
    else pd_save_dex_counts(sv, &d);
    static struct row_draw rows[TRAINER_ROWS];
    static char giftNames[PD_GIFTS_HELD][PD_GIFT_TITLE];
    for (int i = 0; i < n; i++) {
        struct row_draw* r = &rows[i];
        memset(r, 0, sizeof *r);
        int id = ids[i];
        if (id == T_MONEY) {
            r->label = "MONEY";
            money_text(s->sides[0].ds ? lib_dsed_money() : pd_save_money(sv), r->value, sizeof r->value);
        } else if (id == T_COINS) {
            r->label = "COINS";
            snprintf(r->value, sizeof r->value, "%d", pd_save_coins(sv));
        } else if (id == TG_DEX) {
            r->label = "POKéDEX";
            r->group = true;
            if (s->sides[0].ds) {
                int seen, caught, total;
                bool national = lib_dsed_dex_listed(&seen, &caught, &total);
                if (!one_dex()) snprintf(r->value, sizeof r->value, "%s", national ? "NATIONAL" : "REGIONAL");
            } else snprintf(r->value, sizeof r->value, "%s", d.national ? "NATIONAL" : d.region);
        } else if (id == T_REGISTER) {
            r->label = "REGISTER";
            snprintf(r->value, sizeof r->value, "PARTY + PC");
        } else if (id == T_SEEN || id == T_CAUGHT) {
            r->label = id == T_SEEN ? "ALL SEEN" : "ALL CAUGHT";
            if (s->sides[0].ds) {
                int seen, caught, total;
                lib_dsed_dex_listed(&seen, &caught, &total);
                snprintf(r->value, sizeof r->value, "%d/%d", id == T_SEEN ? seen : caught, total);
                continue;
            }
            int have = id == T_SEEN ? (d.national ? d.seen : d.regionalSeen) : (d.national ? d.caught : d.regionalCaught);
            snprintf(r->value, sizeof r->value, "%d/%d", have, d.national ? 386 : d.regionalSize);
        } else if (id == T_MISSING) {
            r->label = "MISSING";
            int left = d.national ? 386 - d.caught : d.regionalSize - d.regionalCaught;
            if (s->sides[0].ds) {
                int seen, caught, total;
                lib_dsed_dex_listed(&seen, &caught, &total);
                left = total - caught;
            }
            snprintf(r->value, sizeof r->value, pd_tr("%d NOT CAUGHT"), left);
        } else if (id == TG_EVENTS) {
            r->label = "EVENTS";
            r->group = true;
        } else if (id == TG_GIFTS) {
            r->label = "WONDER CARDS";
            r->group = true;
        } else if (id == TN_GIFTS) {
            r->label = "This save has no Wonder Cards";
            r->wide = true;
        } else if (id == T_ADD_CARD) {
            r->label = "ADD A CARD";
            r->wide = true;
        } else if (id < T_EVENT) {
            const int g = id - T_GIFT;
            r->label = gift_name(g, giftNames[g], sizeof giftNames[g]);
            snprintf(r->value, sizeof r->value, "%s", gifts[g].waiting ? "WAITING" : "PICKED UP");
            r->muted = !gifts[g].waiting;
            r->right = true;
        } else {
            enum pd_save_event e = (enum pd_save_event) (id - T_EVENT);
            enum pd_event_state st = pd_save_event_state(sv, e);
            r->label = pd_save_event_name(e);
            snprintf(r->value, sizeof r->value, "%s", st == PD_EVENT_AVAILABLE ? "GIVE IT" : st == PD_EVENT_HAS ? "IN THE BAG" : "DONE");
            r->muted = st != PD_EVENT_AVAILABLE;
        }
    }
    static int lastRow = -1;
    row_list(l, c, y, LIB_H - y - BUTTON_H - 2 * LIB_M, rows, ids, n, s->trainerRow, &s->trainerScroll, 104, lastRow != s->trainerRow);
    lastRow = s->trainerRow;
    static const char* const LABELS[1] = { "SAVE" };
    static const int HITS[1] = { HIT_WRITE };
    bottom_buttons(l, c, 1, LABELS, HITS);
}

static const char* once_state(int i) {
    const int met = journey.met[i];
    return journey.canReturn[i] ? "BRING BACK" : met == PD_MET_CAUGHT ? "CAUGHT" : met == PD_MET_FOUGHT ? "MET" : met == PD_MET_GONE ? "GOT AWAY" : "-";
}

static const char* journey_species(struct pd_library_saves* s, int species, char* buf, size_t len) {
    ds_use(&s->sides[0]);
    return lib_journey_species(journey_gba(s), &s->names, species, buf, len);
}

static const char* win_text(const struct pd_journey_team* t, char* buf, size_t len) {
    char number[12];
    snprintf(number, sizeof number, "%d", t->number);
    if (t->number) pd_trf(buf, len, "WIN {0}", number, NULL, NULL, NULL);
    else snprintf(buf, len, "%s", pd_tr("WIN"));
    return buf;
}

static void journey_items_tab(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    const int y = TITLE_Y + TITLE_H + LIB_M, n = item_rows(s, longIds);
    char name[40];
    for (int i = 0; i < n; i++) {
        const struct pd_journey_item* t = &journey.t->items[journey.item[longIds[i]]];
        struct row_draw* r = &longRows[i];
        memset(r, 0, sizeof *r);
        journey_item_text(s, longIds[i], name, sizeof name);
        if (t->quantity > 1) snprintf(longLabels[i], sizeof longLabels[i], "%.30s x%d", name, t->quantity > 999 ? 999 : t->quantity);
        else snprintf(longLabels[i], sizeof longLabels[i], "%s", name);
        r->label = longLabels[i];
        snprintf(r->value, sizeof r->value, "%s", t->place);
        r->muted = true;
    }
    static int lastRow = -1;
    const int h = LIB_H - y - BUTTON_H - 2 * LIB_M;
    if (n) row_list(l, c, y, h, longRows, longIds, n, s->itemRow, &s->itemScroll, 136, lastRow != s->itemRow);
    else {
        const int f = pd_list_box(c, PAGE_X, y, PAGE_W, 60);
        pd_text_wrap(c, PAGE_X + f + 8, y + f + 8, PAGE_W - 2 * f - 16, 16, 2, pd_tr(s->itemsLeft ? "You've picked up every item." : "Nothing picked up yet."), PD_LABEL,
                     PD_LABEL_SHADOW);
    }
    lastRow = s->itemRow;
    static const char* const LABELS[3] = { "TAKEN", "STILL THERE", "BACK" };
    static const int HITS[3] = { HIT_BUTTON, HIT_BUTTON + 1, HIT_DONE };
    const int by = LIB_H - LIB_M - BUTTON_H, gap = 4, w = (PAGE_W - 2 * gap) / 3;
    for (int i = 0; i < 3; i++)
        lib_button(c, PAGE_X + i * (w + gap), by, w, BUTTON_H, LABELS[i], l->pressedHit == HITS[i] || i == (s->itemsLeft ? 1 : 0), HITS[i]);
}

static void journey_tab(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    if (s->itemsOpen) {
        journey_items_tab(l, c);
        return;
    }
    const int y = TITLE_Y + TITLE_H + LIB_M, n = journey_rows(longIds);
    char name[64];
    for (int i = 0; i < n; i++) {
        const int id = longIds[i];
        struct row_draw* r = &longRows[i];
        memset(r, 0, sizeof *r);
        r->label = longLabels[i];
        longLabels[i][0] = 0;
        if (id >= JG_ITEMS) {
            static const char* const TITLES[] = { "ITEMS", "MET ONCE", "DAY CARE", "ROAMING", "HALL OF FAME", "BOSSES", "MEMORY LINK" };
            r->label = TITLES[id - JG_ITEMS];
            r->group = true;
            if (id == JG_BOSSES) snprintf(r->value, sizeof r->value, "%d/%d", journey.bossesDone, journey.t->bossCount);
        } else if (id >= JN_CARE) {
            if (id == JN_LINKED) {
                char names[100] = "";
                for (int k = 0; k < 3 && memoryLink.names[k][0]; k++) {
                    const size_t at = strlen(names);
                    snprintf(names + at, sizeof names - at, "%s%s", at ? " · " : "", memoryLink.names[k]);
                }
                PD_TRF1(linkedWith, "Linked with {0}", names);
            }
            r->label = id == JN_LINKED ? linkedWith : id == JN_LINK_BAD ? "This save's Memory Link data is damaged" : id == JN_CARE ? "No Pokémon there." : id == JN_ROAM ? "No Pokémon is roaming now." : "No wins at the League in this save.";
            r->wide = true;
        } else if (id >= J_MEMORY) {
            r->label = memoryLink.title[id - J_MEMORY];
            r->right = true;
            snprintf(r->value, sizeof r->value, "%s", memoryLink.open[id - J_MEMORY] ? "UNLOCKED" : "-");
            r->muted = !memoryLink.open[id - J_MEMORY];
        } else if (id == J_LINK) {
            r->label = "LINK A SAVE";
            r->right = true;
            snprintf(r->value, sizeof r->value, "%s", "From Black or White");
        } else if (id >= J_BOSS) {
            r->label = journey.t->bosses[id - J_BOSS].title;
            snprintf(r->value, sizeof r->value, "%s", journey.bossDone[id - J_BOSS] ? "BEATEN" : "-");
            r->muted = !journey.bossDone[id - J_BOSS];
        } else if (id >= J_FAME) {
            const struct pd_journey_team* t = &journey.team[id - J_FAME];
            win_text(t, longLabels[i], sizeof longLabels[i]);
            if (t->year) snprintf(r->value, sizeof r->value, "%d-%02d-%02d", t->year, t->month, t->day);
            else // no date in this game: who won it
                for (int m = 0; m < t->count; m++) {
                    const struct pd_journey_fame_mon* f = &t->mons[m];
                    const size_t len = strlen(r->value);
                    if (len + 26 > sizeof r->value) break; // a whole name or none
                    snprintf(r->value + len, sizeof r->value - len, "%s%s", len ? ", " : "", f->egg ? pd_tr("EGG") : f->name[0] ? f->name : journey_species(s, f->species, name, sizeof name));
                }
        } else if (id >= J_ROAM) {
            const struct pd_journey_roaming* m = &journey.roaming[id - J_ROAM];
            snprintf(longLabels[i], sizeof longLabels[i], "%s", journey_species(s, m->species, name, sizeof name));
            if (m->maxHp) snprintf(r->value, sizeof r->value, "Lv%d · %d/%d", m->level, m->hp, m->maxHp);
            else snprintf(r->value, sizeof r->value, "Lv%d", m->level);
        } else if (id >= J_CARE) {
            const struct pd_journey_day_care* d = &journey.dayCare[(id - J_CARE) / 3];
            if ((id - J_CARE) % 3 == 2) {
                r->label = "An egg is waiting";
                r->wide = true;
                continue;
            }
            const struct pd_journey_left* m = &d->mons[(id - J_CARE) % 3];
            snprintf(longLabels[i], sizeof longLabels[i], "%s", m->name[0] ? m->name : journey_species(s, m->species, name, sizeof name));
            if (m->levelNow > m->level) snprintf(r->value, sizeof r->value, "Lv%d > Lv%d", m->level, m->levelNow);
            else snprintf(r->value, sizeof r->value, "Lv%d", m->level);
        } else if (id >= J_ONCE) {
            snprintf(longLabels[i], sizeof longLabels[i], "%s", once_text(s, id - J_ONCE, name, sizeof name));
            snprintf(r->value, sizeof r->value, "%s", once_state(id - J_ONCE));
            r->muted = !journey.canReturn[id - J_ONCE];
        } else {
            r->label = "PICKED UP ON THE WAY";
            snprintf(r->value, sizeof r->value, "%d/%d", journey.itemsTaken, journey.items);
        }
    }
    static int lastRow = -1;
    row_list(l, c, y, LIB_H - y - BUTTON_H - 2 * LIB_M, longRows, longIds, n, s->journeyRow, &s->journeyScroll, 160, lastRow != s->journeyRow);
    lastRow = s->journeyRow;
    static const char* const LABELS[1] = { "SAVE" };
    static const int HITS[1] = { HIT_WRITE };
    bottom_buttons(l, c, 1, LABELS, HITS);
}

// --- COLLECTION (the app's SaveCollection): every readable save's party and PC in one list, opened from SAVE EDITOR's
// game pick (Y or COLLECTION). A row opens that save in the editor on that Pokémon; BACK there comes back here, read again
// (the edit may have been written). Its order is the saves' own (GAME), LEVEL or NAME; SHINY ONLY leaves the rest out. ---

#if defined(__3DS__) || defined(__vita__)
#define COL_MAX 4800 // a library's saves, each up to 6 + 14 x 30
#else
#define COL_MAX 16000 // with the DS and 3DS games' in, up to 6 + 32 x 30
#endif
#define COL_ICONS 96  // the Game Boy carts' different party icons (theirs go with each save; the GBA's come from one ROM)
struct col_entry {
    int16_t game, at;
    uint8_t level;
    bool shiny, egg;
    int16_t icon; // a Game Boy one's in colIcons, -1 = none; -2 = a GBA one's; from COL_BIG on a DS or 3DS one's in colBig
    int species;
    char name[24], kind[24];
};
static uint32_t colIcons[COL_ICONS][256];
static int colIconCount;
// The DS and 3DS games' own, 32 x 32: each once, as many as the saves need.
#define COL_BIG 1000
static uint32_t (*colBig)[32 * 32];
static int colBigCount, colBigRoom;
static struct col_entry col[COL_MAX];
static int colView[COL_MAX]; // the rows shown, in order: indexes into col
enum { COL_BY_GAME, COL_BY_LEVEL, COL_BY_NAME, COL_ORDERS };
static const char* const COL_ORDER_LABELS[COL_ORDERS] = { "BY GAME", "BY LEVEL", "BY NAME" };
static int colOrderNow;

static int col_cmp(const void* a, const void* b) {
    int i = *(const int*) a, j = *(const int*) b;
    const struct col_entry *x = &col[i], *y = &col[j];
    int d = colOrderNow == COL_BY_LEVEL ? y->level - x->level : colOrderNow == COL_BY_NAME ? strcmp(x->kind, y->kind) : 0;
    return d ? d : i - j;
}

static void col_filter(struct pd_library_saves* s) {
    s->colShown = 0;
    for (int i = 0; i < s->colCount; i++)
        if (!s->colShiny || col[i].shiny) colView[s->colShown++] = i;
    colOrderNow = s->colOrder;
    qsort(colView, (size_t) s->colShown, sizeof colView[0], col_cmp);
    if (s->colRow >= s->colShown) s->colRow = s->colShown ? s->colShown - 1 : 0;
}

static int col_icon(const uint32_t* px) {
    int i = 0;
    if (!px) return -1;
    while (i < colIconCount && memcmp(colIcons[i], px, sizeof colIcons[i])) i++;
    if (i == COL_ICONS) return -1;
    if (i == colIconCount) memcpy(colIcons[colIconCount++], px, sizeof colIcons[i]);
    return i;
}

// [text] in [out], cut between two letters.
static void cut(char* out, size_t len, const char* text) {
    size_t n = strlen(text);
    if (n >= len) for (n = len - 1; n && ((unsigned char) text[n] & 0xC0) == 0x80; n--) { }
    memcpy(out, text, n);
    out[n] = 0;
}

static int col_big(const uint32_t* px) {
    int i = 0;
    if (!px) return -1;
    while (i < colBigCount && memcmp(colBig[i], px, sizeof colBig[i])) i++;
    if (i < colBigCount) return COL_BIG + i;
    if (i == colBigRoom) {
        void* more = realloc(colBig, (size_t) (colBigRoom + 128) * sizeof *colBig);
        if (!more) return -1;
        colBig = more;
        colBigRoom += 128;
    }
    memcpy(colBig[colBigCount++], px, sizeof *colBig);
    return COL_BIG + i;
}

// A Game Boy, DS or 3DS save's: opened (its cart read) and closed again.
static void col_read_ds(struct pd_library* l, int game) {
    struct pd_library_saves* s = S(l);
    lib_dsed_use(1);
    bool ok = !lib_dsed_load(l, game);
    if (ok) lib_dsed_cart(l, game);
    const int slots = ok ? lib_dsed_traits()->boxSlots : 0;
    for (int i = 0; ok && i < PD_PARTY_SIZE + lib_dsed_boxes() * slots && s->colCount < COL_MAX; i++) {
        int k = i - PD_PARTY_SIZE, at = k < 0 ? PD_AT_PARTY(i) : PD_AT_BOX(k / slots, k % slots);
        struct lib_ds_view v;
        struct lib_ds_page p;
        if (!lib_dsed_mon(at, &v)) continue;
        struct col_entry* e = &col[s->colCount++];
        e->game = (int16_t) game;
        e->at = (int16_t) at;
        e->species = v.species;
        e->level = (uint8_t) v.level;
        e->egg = v.egg;
        e->shiny = lib_dsed_page(at, &p) && p.shiny;
        e->icon = (int16_t) (lib_gbed_open() ? col_icon(lib_gbed_icon(v.species, v.egg)) : col_big(lib_dsed_icon(at)));
        cut(e->name, sizeof e->name, v.name);
        cut(e->kind, sizeof e->kind, v.egg ? pd_tr("EGG") : lib_dsed_species_text(v.species));
    }
    lib_dsed_close();
    lib_dsed_use(0);
}

static void col_read(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    const struct pd_library_host* h = l->host;
    s->colCount = 0;
    colIconCount = colBigCount = 0;
    bool named = false;
    for (int i = 0; i < s->pick.count && s->colCount < COL_MAX; i++) {
        int game = s->pick.items[i];
        const struct pd_library_game* g = &l->games[game];
        if (!editable(g)) {
            if (lib_dsed_editable(l, g)) col_read_ds(l, game);
            continue;
        }
        long n = h && h->read_save ? h->read_save(h->ctx, g->file, readBuf, sizeof readBuf) : -1;
        if (n <= 0 || pd_save_parse(&missingSave, readBuf, (size_t) n, pd_save_layout_for(g->code)) || pd_save_mismatch(&missingSave)) continue;
        if (!named) {
            load_names(l, game); // the names, and the icons with its ROM: the Gen 3 games share them
            named = true;
        }
        int party = pd_save_party_count(&missingSave);
        for (int k = -PD_PARTY_SIZE; k < PD_SAVE_BOXES * PD_SAVE_BOX_SLOTS && s->colCount < COL_MAX; k++) {
            if (k < 0 && k + PD_PARTY_SIZE >= party) continue;
            int at = k < 0 ? PD_AT_PARTY(k + PD_PARTY_SIZE) : k;
            struct pd_mon m;
            struct pd_box_mon b;
            if (!pd_save_mon_at(&missingSave, at, &m) || !pd_save_record_at(&missingSave, at, &b) || (!m.species && !m.egg)) continue;
            struct col_entry* e = &col[s->colCount++];
            e->game = (int16_t) game;
            e->at = (int16_t) at;
            e->species = m.species;
            e->level = (uint8_t) m.level;
            e->egg = m.egg;
            e->icon = -2;
            e->shiny = !m.egg && pd_save_is_shiny(pd_box_mon_personality(&b), pd_box_mon_ot_id(&b));
            snprintf(e->name, sizeof e->name, "%.23s", m.nickname);
            if (m.egg) snprintf(e->kind, sizeof e->kind, "%s", pd_tr("EGG"));
            else species_text(s, m.species, e->kind, sizeof e->kind);
        }
    }
    s->colLoaded = true;
    col_filter(s);
    l->dirty = true;
}

static void col_open(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    s->stage = COLLECTION;
    s->colLoaded = false;
    s->loadingFrames = 0;
    s->fromCollection = false;
    l->dirty = true;
}

// Back from the editor to the list, read again.
static void col_back(struct pd_library* l) {
    struct pd_library_saves* s = S(l);
    if (!s->fromCollection) return;
    s->fromCollection = false;
    fill_pick(l);
    col_open(l);
}

// A row: that save in the editor, on that Pokémon.
static void col_pick(struct pd_library* l, int row) {
    struct pd_library_saves* s = S(l);
    if (row < 0 || row >= s->colShown) return;
    const struct col_entry* e = &col[colView[row]];
    s->stage = PICK_A;
    picked(l, e->game);
    if (s->stage != LOADING) { // it couldn't be opened: picked() said why
        s->stage = COLLECTION;
        return;
    }
    s->fromCollection = true;
    struct side* side = &s->sides[0];
    if (PD_AT_IS_PARTY(e->at)) {
        side->box = PARTY_VIEW;
        s->cursor = PD_AT_PARTY_INDEX(e->at);
    } else {
        side->box = e->at / PD_SAVE_BOX_SLOTS;
        s->cursor = e->at % PD_SAVE_BOX_SLOTS;
    }
}

static void col_keys(struct pd_library* l, unsigned down) {
    struct pd_library_saves* s = S(l);
    if (!s->colLoaded) return;
    int n = s->colShown, dy = dy_of(down);
    if (down & PD_LIB_L) dy = -8;
    if (down & PD_LIB_R) dy = 8;
    if (dy && n) {
        int at = s->colRow + dy;
        if (dy == 1 || dy == -1) at = (at + n) % n;
        else at = at < 0 ? 0 : at >= n ? n - 1 : at;
        s->colRow = at;
        s->colFollow = true;
    }
    if (down & PD_LIB_X) {
        s->colOrder = (s->colOrder + 1) % COL_ORDERS;
        col_filter(s);
    }
    if (down & PD_LIB_Y) {
        s->colShiny = !s->colShiny;
        s->colRow = 0;
        col_filter(s);
    }
    if (down & PD_LIB_A) col_pick(l, s->colRow);
    if (down & PD_LIB_B) {
        s->stage = PICK_A;
        fill_pick(l);
    }
}

static void col_tap(struct pd_library* l, int hit) {
    struct pd_library_saves* s = S(l);
    if (hit >= HIT_COL_ROW && hit < HIT_COL_ROW + COL_MAX) {
        int row = hit - HIT_COL_ROW;
        if (row == s->colRow) col_pick(l, row);
        else s->colRow = row;
    } else if (hit == HIT_COL_ORDER) {
        col_keys(l, PD_LIB_X);
    } else if (hit == HIT_COL_SHINY) {
        col_keys(l, PD_LIB_Y);
    } else if (hit == HIT_DONE) {
        col_keys(l, PD_LIB_B);
    }
}

static const char* col_game(const struct pd_library* l, const struct col_entry* e) {
    const char* t = l->games[e->game].title;
    return !strncmp(t, "Pokémon ", strlen("Pokémon ")) ? t + strlen("Pokémon ") : t;
}

static void col_where(const struct col_entry* e, char* out, size_t len) {
    if (PD_AT_IS_PARTY(e->at)) snprintf(out, len, "%s", pd_tr("PARTY"));
    else snprintf(out, len, pd_tr("BOX %d"), e->at / PD_SAVE_BOX_SLOTS + 1);
}

static void collection_tab(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    char count[40];
    snprintf(count, sizeof count, pd_tr("%d POKéMON"), s->colShown);
    lib_title(c, "COLLECTION", s->colLoaded ? count : NULL, false);
    int y = TITLE_Y + TITLE_H + LIB_M, h = LIB_H - y - BUTTON_H - 2 * LIB_M;
    int x = PAGE_X, w = PAGE_W, f = pd_list_box(c, x, y, w, h);
    if (!s->colLoaded) {
        pd_text(c, x + f + 10, y + f + 16, pd_tr("Reading your saves..."), PD_LABEL, PD_LABEL_SHADOW);
        l->dirty = true;
    } else if (!s->colShown) {
        pd_text_wrap(c, x + f + 8, y + f + 10, w - 2 * f - 16, 18, 4,
                     pd_tr(s->colShiny ? "No shiny Pokémon in your saves." : "No save here holds a Pokémon yet."), PD_LABEL, PD_LABEL_SHADOW);
    } else {
        int top = y + f + 2, view = h - 2 * f - 4, total = s->colShown * ROW_H;
        if (s->colFollow) {
            if (s->colRow * ROW_H < s->colScroll) s->colScroll = s->colRow * ROW_H;
            if ((s->colRow + 1) * ROW_H > s->colScroll + view) s->colScroll = (s->colRow + 1) * ROW_H - view;
            s->colFollow = false;
        }
        if (s->colScroll > total - view) s->colScroll = total - view;
        if (s->colScroll < 0) s->colScroll = 0;
        int lx = x + f + 6, lw = w - 2 * f - 12 - (total > view ? 10 : 0);
        pd_clip(c, x + f, top, w - 2 * f, view);
        for (int i = s->colScroll / ROW_H; i < s->colShown; i++) {
            int ry = top + i * ROW_H - s->colScroll;
            if (ry >= top + view) break;
            const struct col_entry* e = &col[colView[i]];
            int ty = pd_text_y(ry, ROW_H);
            if (i == s->colRow || l->pressedHit == HIT_COL_ROW + i) pd_fill(c, lx - 4, ry, lw + 8, ROW_H, PD_ROW_SELECTED);
            // A shiny one: a gold mark before its name.
            int nx = lx;
            if (e->shiny) {
                pd_soft_rect(c, lx, ry + (ROW_H - 6) / 2, 6, 6, 3, 0xE0A820);
                nx += 10;
            }
            pd_text_fit(c, nx, ty, 96 - (nx - lx), e->name, PD_LABEL, PD_LABEL_SHADOW);
            char lv[12], where[24], right[64];
            if (e->egg) lv[0] = 0;
            else snprintf(lv, sizeof lv, "Lv%d", e->level);
            pd_text(c, lx + 100, ty, lv, PD_VALUE, PD_VALUE_SHADOW);
            col_where(e, where, sizeof where);
            snprintf(right, sizeof right, "%s  %s", col_game(l, e), where);
            pd_text_right(c, lx + lw, ty, right, PD_MUTED, PD_MUTED_SHADOW);
            int vy = ry < top ? top : ry, vh = (ry + ROW_H > top + view ? top + view : ry + ROW_H) - vy;
            if (vh > 0) lib_hit(x + f, vy, w - 2 * f, vh, HIT_COL_ROW + i);
        }
        pd_unclip(c);
        lib_scroll_bar(c, x + w - f - 8, top + 1, view - 2, total, view, &s->colScroll);
    }
    const char* labels[3] = { COL_ORDER_LABELS[s->colOrder], s->colShiny ? "SHINY ONLY" : "ALL", "BACK" };
    static const int HITS[3] = { HIT_COL_ORDER, HIT_COL_SHINY, HIT_DONE };
    bottom_buttons(l, c, 3, labels, HITS);
}

static void collection_top(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_M;
    int f = pd_title_box(c, x, TOP_M, w, h, PD_TITLE_FILL);
    int lx = x + f + 8, ty = TOP_M + f + 6, cw = w - 2 * f - 16;
    pd_text(c, lx, ty, pd_tr("COLLECTION"), PD_MUTED, PD_MUTED_SHADOW);
    if (s->colLoaded && s->colShown) {
        const struct col_entry* e = &col[colView[s->colRow]];
        struct pd_mon m;
        memset(&m, 0, sizeof m);
        m.species = e->species;
        m.egg = e->egg;
        if (e->icon == -2) draw_mon(s, c, &m, lx, ty + 22, false);
        else if (e->icon >= COL_BIG) lib_dsed_draw_icon(c, colBig[e->icon - COL_BIG], lx, ty + 22);
        else lib_gbed_draw_icon(c, e->icon < 0 ? NULL : colIcons[e->icon], lx, ty + 22, 1, false);
        char text[96], where[24];
        int tx = lx + 40;
        pd_text_fit(c, tx, ty + 22, cw - 40, e->name, PD_VALUE, PD_VALUE_SHADOW);
        if (e->egg) snprintf(text, sizeof text, "%s", e->kind);
        else snprintf(text, sizeof text, "%s  Lv%d%s", e->kind, e->level, e->shiny ? pd_tr("  SHINY") : "");
        pd_text_fit(c, tx, ty + 40, cw - 40, text, PD_LABEL, PD_LABEL_SHADOW);
        col_where(e, where, sizeof where);
        snprintf(text, sizeof text, "%s  %s", l->games[e->game].title, where);
        pd_text_fit(c, lx, ty + 66, cw, text, PD_LABEL, PD_LABEL_SHADOW);
        pd_text_wrap(c, lx, ty + 94, cw, 16, 3, pd_tr("A opens its save in the editor on this Pokémon. BACK there comes back to this list."),
                     PD_MUTED, PD_MUTED_SHADOW);
    } else if (s->colLoaded) {
        pd_text_wrap(c, lx, ty + 24, cw, 16, 4, pd_tr(l->host && l->host->dsSaves ? "Every Pokémon in your saves, party and PC, in one list."
                                                                                 : "Every Pokémon in your GBA and Game Boy saves, party and PC, in one list."), PD_LABEL, PD_LABEL_SHADOW);
    }
    lib_hint_bar(c, pd_tr("A: OPEN   X: ORDER   Y: SHINY   B: BACK"));
}

void lib_saves_draw(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    if (s->stage == PICK_A || s->stage == PICK_B) {
        const char* which = s->page == PD_PAGE_EDITOR ? "PICK A GAME" : s->stage == PICK_A ? "FIRST GAME" : "SECOND GAME";
        lib_title(c, tool_title(s), which, false);
        int top = TITLE_Y + TITLE_H + LIB_M;
        // SAVE EDITOR: COLLECTION under the games (every save's Pokémon in one list).
        bool collection = s->page == PD_PAGE_EDITOR && s->stage == PICK_A && s->pick.count;
        if (collection) {
            static const char* const LABELS[1] = { "COLLECTION" };
            static const int HITS[1] = { HIT_COLLECTION };
            bottom_buttons(l, c, 1, LABELS, HITS);
        }
        lib_list_draw(l, c, &s->pick, top, LIB_H - top - LIB_M - (collection ? BUTTON_H + LIB_M : 0), lib_grid(l),
                      s->stage == PICK_B ? "None of your other saves trades with this one." : "No game here has a save these tools open.",
                      s->stage == PICK_B ? "GBA saves trade with GBA ones, Game Boy saves with Game Boy ones, a DS save with one of its generation."
                                         : "FireRed, LeafGreen, Ruby, Sapphire, Emerald, and Red to Crystal on the Game Boy");
    } else if (s->stage == COLLECTION) {
        collection_tab(l, c);
    } else if (s->stage == LOADING) {
        lib_title(c, tool_title(s), NULL, false);
        int f = pd_list_box(c, PAGE_X, 60, PAGE_W, 60);
        pd_text(c, PAGE_X + f + 10, 60 + f + 16, pd_tr("Loading the game..."), PD_LABEL, PD_LABEL_SHADOW);
        l->dirty = true;
    } else if (s->page == PD_PAGE_EDITOR) {
        editor_tabs(l, c);
        if (s->monPage) mon_page(l, c);
        else if (s->tab == TAB_BAG) bag_tab(l, c);
        else if (s->tab == TAB_TRAINER) trainer_tab(l, c);
        else if (s->tab == TAB_JOURNEY) journey_tab(l, c);
        else {
            int top = TITLE_Y + TITLE_H + LIB_M;
            box_view(l, c, &s->sides[0], top, LIB_H - top - BUTTON_H - 2 * LIB_M);
            static const char* const LABELS[BUTTONS] = { "EDIT", "BOX", "SAVE" };
            static const char* const DS_LABELS[BUTTONS] = { "RELEASE", "BOX", "SAVE" };
            buttons(l, c, s->sides[0].ds ? DS_LABELS : LABELS, -1);
        }
    } else {
        // TRADE: a tab per side over its party or box, the battery in a window of its own at the right.
        int y = TITLE_Y, gap = 4, bw = lib_battery_width() ? lib_battery_width() + 14 : 0;
        int w = (PAGE_W - gap - (bw ? bw + gap : 0)) / 2;
        if (bw) lib_battery_box(c, PAGE_X + PAGE_W - bw, y, bw, TITLE_H);
        for (int i = 0; i < 2; i++) {
            const struct pd_library_game* g = &l->games[s->sides[i].game];
            int x = PAGE_X + i * (w + gap);
            bool on = s->active == i, marked = s->sides[i].mark != PD_AT_NONE;
            pd_chip_face(c, x, y, w, TITLE_H, on);
            // The games' own names without the series' (two of them share the row with the battery).
            const char* name = !strncmp(g->title, "Pokémon ", strlen("Pokémon ")) ? g->title + strlen("Pokémon ") : g->title;
            pd_text_fit(c, x + 6, pd_text_y(y, TITLE_H), w - 12 - (marked ? 10 : 0), name, pd_chip_text(on),
                        pd_chip_shadow(on));
            if (marked) pd_soft_rect(c, x + w - 12, y + (TITLE_H - 6) / 2, 6, 6, 3, pd_chip_text(on));
            if (on && !pd_style) pd_fill(c, x + 6, y + TITLE_H - 5, w - 12, 2, PD_VALUE);
            lib_hit(x, y, w, TITLE_H, i ? HIT_SIDE_B : HIT_SIDE_A);
        }
        int top = TITLE_Y + TITLE_H + LIB_M;
        box_view(l, c, &s->sides[s->active], top, LIB_H - top - BUTTON_H - 2 * LIB_M);
        static const char* const LABELS[BUTTONS] = { "TRADE", "UNDO ALL", "SAVE" };
        buttons(l, c, LABELS, -1);
    }
    if (s->dialog == NUMBER) number_dialog(s, c);
    else if (s->dialog == PICK) pick_dialog(l, c);
    else if (s->dialog == MESSAGE) lib_dialog(c, s->title, s->line1, s->line2[0] ? s->line2 : NULL, "OK", NULL);
    else if (s->dialog != NONE) lib_dialog(c, s->title, s->line1[0] ? s->line1 : NULL, s->line2[0] ? s->line2 : NULL, s->yes, s->no);
}

// --- drawing: the top screen ---


static void mon_window(struct pd_library_saves* s, struct pd_canvas* c, const struct pd_mon* m, int x, int y, int w, int h, const char* heading,
                       const char* empty) {
    int f = pd_title_box(c, x, y, w, h, PD_TITLE_FILL);
    if (heading) pd_text_fit(c, x + f + 6, y + f + 2, w - 2 * f - 12, pd_tr(heading), PD_MUTED, PD_MUTED_SHADOW);
    int top = y + f + (heading ? 20 : 4);
    if (!m) {
        pd_text_fit(c, x + f + 6, top + 4, w - 2 * f - 12, pd_tr(empty), PD_LABEL, PD_LABEL_SHADOW);
        return;
    }
    // The icon at twice its size on a well, then who it is.
    int well = 70;
    pd_round_rect(c, x + f + 4, top, well, well, 4, PD_LIST_FILL);
    int species = m->egg ? PD_SPECIES_EGG : m->species;
    if (!s->icons || !pd_draw_mon_icon_scaled(c, &s->names, species, x + f + 4 + 3, top - 1, 2, false)) pd_draw_party_ball(c, x + f + 4 + 25, top + 25);
    int tx = x + f + well + 10, tw = x + w - f - 6 - tx;
    char text[48], name[24];
    pd_text_fit(c, tx, top, tw, m->nickname, PD_LABEL, PD_LABEL_SHADOW);
    if (m->egg) snprintf(text, sizeof text, "EGG");
    else snprintf(text, sizeof text, "Lv%d  %s", m->level, species_text(s, m->species, name, sizeof name));
    pd_text_fit(c, tx, top + 18, tw, text, PD_VALUE, PD_VALUE_SHADOW);
    if (!m->egg) {
        snprintf(text, sizeof text, "%s%s", pd_nature_names[m->personality % 25], m->shiny ? "  SHINY" : "");
        pd_text_fit(c, tx, top + 36, tw, text, PD_LABEL, PD_LABEL_SHADOW);
        char item[32];
        snprintf(text, sizeof text, pd_tr("ITEM  %s"), item_text(s, m->heldItem, item, sizeof item));
        pd_text_fit(c, tx, top + 54, tw, text, PD_MUTED, PD_MUTED_SHADOW);
    }
    // Its moves, two to a row.
    int my = top + well + 6;
    for (int i = 0; !m->egg && i < PD_NUM_MOVES && my + 18 <= y + h - f; i++) {
        if (!m->moves[i]) continue;
        int mx = x + f + 6 + (i % 2) * ((w - 2 * f - 12) / 2), ry = my + (i / 2) * 18;
        if (ry + 16 > y + h - f) break;
        pd_text_fit(c, mx, ry, (w - 2 * f - 12) / 2 - 4, move_text(s, m->moves[i], name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
    }
}

// Beside a Pokémon: its stats with the IVs and EVs behind them, its ability, OT and friendship.
static void stats_window(struct pd_library_saves* s, struct pd_canvas* c, int at, int x, int y, int w, int h) {
    struct pd_save* sv = &s->sides[0].save;
    int f = pd_list_box(c, x, y, w, h);
    struct pd_box_mon m;
    if (!pd_save_record_at(sv, at, &m) || pd_box_mon_egg(&m) || pd_box_mon_bad_egg(&m)) return;
    int stats[6], hp, ivs[6], evs[6];
    pd_save_stats_at(sv, at, stats, &hp);
    pd_box_mon_ivs(&m, ivs);
    pd_box_mon_evs(&m, evs);
    int nature = (int) (pd_box_mon_personality(&m) % 25), up = pd_nature_raises(nature), down = pd_nature_lowers(nature);
    int lx = x + f + 6, ty = y + f + 4, cw = w - 2 * f - 12;
    static const char* const SHORT[6] = { "HP", "ATK", "DEF", "SPD", "SP.A", "SP.D" };
    pd_text_right(c, lx + cw - 34, ty, pd_tr("IV"), PD_MUTED, PD_MUTED_SHADOW);
    pd_text_right(c, lx + cw, ty, pd_tr("EV"), PD_MUTED, PD_MUTED_SHADOW);
    for (int i = 0; i < 6; i++) {
        int ry = ty + 18 + i * 17;
        // The nature's stats: raised red, lowered blue (the summary's colours).
        uint32_t lc = i == up ? PD_VALUE : i == down ? 0x3060D0 : PD_LABEL;
        pd_text(c, lx, ry, SHORT[i], lc, PD_LABEL_SHADOW);
        char v[16];
        if (i == 0) snprintf(v, sizeof v, "%d/%d", hp, stats[0]);
        else snprintf(v, sizeof v, "%d", stats[i]);
        pd_text_right(c, lx + cw - 60, ry, v, PD_LABEL, PD_LABEL_SHADOW);
        snprintf(v, sizeof v, "%d", ivs[i]);
        pd_text_right(c, lx + cw - 34, ry, v, ivs[i] == 31 ? PD_VALUE : PD_LABEL, ivs[i] == 31 ? PD_VALUE_SHADOW : PD_LABEL_SHADOW);
        snprintf(v, sizeof v, "%d", evs[i]);
        pd_text_right(c, lx + cw, ry, v, PD_LABEL, PD_LABEL_SHADOW);
    }
    int species = pd_box_mon_species(&m), by = ty + 18 + 6 * 17 + 6;
    pd_text_fit(c, lx, by, cw, pd_save_ability_name(pd_save_ability(species, pd_box_mon_ability_num(&m))), PD_VALUE, PD_VALUE_SHADOW);
    char ot[32], text[48];
    pd_gen3_text(m.header + 0x14, 7, ot, sizeof ot);
    snprintf(text, sizeof text, "OT %s  %05u", ot, (unsigned) (pd_box_mon_ot_id(&m) & 0xFFFF));
    pd_text_fit(c, lx, by + 18, cw, text, PD_MUTED, PD_MUTED_SHADOW);
}

static void tool_help(struct pd_library* l, struct pd_library_saves* s, struct pd_canvas* c) {
    lib_top_title(c, s->page, tool_title(s), NULL);
    int lf = pd_list_box(c, TOP_M, TOP_BODY_Y, TOP_W - 2 * TOP_M, TOP_BODY_END - TOP_BODY_Y);
    static const char* const EDIT[] = {
        "Your party and PC, a Pokémon's level, nature,",
        "IVs, EVs, item and moves, the bag, money and",
        "the Pokédex: only values the game itself could",
        "give, then SAVE. A backup of the old save is kept.",
        "FireRed, LeafGreen, Ruby, Sapphire and Emerald.",
        "Red, Blue, Yellow, Gold, Silver and Crystal.",
    };
    static const char* const TRADE[] = {
        "Trade Pokémon between two saves, party or PC,",
        "by the games' own rules: trade evolutions, the",
        "Pokédex, and what each game takes before its",
        "National Dex. Both saves are written.",
        "FireRed, LeafGreen, Ruby, Sapphire and Emerald.",
        "Red, Blue, Yellow, Gold, Silver and Crystal.",
    };
    const char* const* lines = s->page == PD_PAGE_EDITOR ? EDIT : TRADE;
    bool ds = s->page == PD_PAGE_EDITOR && l->host && l->host->dsSaves;
    if (lib_embedded) { // a pane of any width: the lines run on and wrap
        char all[640] = "";
        int x = TOP_M + lf + 8, y = TOP_BODY_Y + lf + 6, w = TOP_W - 2 * TOP_M - 2 * lf - 16;
        for (int i = 0; i < 4; i++) {
            size_t n = strlen(all);
            snprintf(all + n, sizeof all - n, "%s%s", n ? " " : "", pd_tr(lines[i]));
        }
        y += 20 * pd_text_wrap(c, x, y, w, 20, 12, all, PD_LABEL, PD_LABEL_SHADOW) + 12;
        for (int i = 4; i < 6; i++) y += 20 * pd_text_wrap(c, x, y, w, 20, 4, pd_tr(lines[i]), PD_MUTED, PD_MUTED_SHADOW);
        if (ds) y += 20 * pd_text_wrap(c, x, y, w, 20, 4, pd_tr("DS games: the party, the boxes, the bag and the money."), PD_MUTED, PD_MUTED_SHADOW);
        if (l->host && l->host->ctr_cart)
            pd_text_wrap(c, x, y, w, 20, 4, pd_tr(s->page == PD_PAGE_EDITOR ? "3DS games: X, Y, Omega Ruby and Alpha Sapphire. Sun, Moon and the Ultra games only to look at."
                                                                            : "3DS games: X, Y, Omega Ruby and Alpha Sapphire."), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    for (int i = 0; i < 6; i++) pd_text_fit(c, TOP_M + lf + 8, TOP_BODY_Y + lf + 6 + i * 20, TOP_W - 2 * TOP_M - 2 * lf - 16, lines[i], i >= 4 ? PD_MUTED : PD_LABEL,
                                            i >= 4 ? PD_MUTED_SHADOW : PD_LABEL_SHADOW);
    // The DS games (the desktop): their party, boxes and money.
    if (ds) pd_text_fit(c, TOP_M + lf + 8, TOP_BODY_Y + lf + 6 + 6 * 20, TOP_W - 2 * TOP_M - 2 * lf - 16,
                        pd_tr("DS games: the party, the boxes, the bag and the money."), PD_MUTED, PD_MUTED_SHADOW);
}

// The save at a glance (right of the top screen).
static void glance(struct pd_library_saves* s, struct pd_canvas* c, struct lib_area at) {
    struct side* side = &s->sides[0];
    if (at.w <= 0) return;
    int x = at.x, w = at.w;
    int f = pd_list_box(c, x, at.y, w, at.h);
    char text[40], name[16];
    pd_save_trainer_name(&side->save, name, sizeof name);
    int ty = at.y + f + 4;
    pd_text(c, x + f + 6, ty, pd_tr("PLAYER"), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, x + f + 6, ty + 16, w - 2 * f - 12, name, PD_VALUE, PD_VALUE_SHADOW);
    pd_text(c, x + f + 6, ty + 38, pd_tr("MONEY"), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, x + f + 6, ty + 54, w - 2 * f - 12, money_text(pd_save_money(&side->save), text, sizeof text), PD_VALUE, PD_VALUE_SHADOW);
    struct pd_save_dex d;
    pd_save_dex_counts(&side->save, &d);
    snprintf(text, sizeof text, "%d / %d", d.national ? d.caught : d.regionalCaught, d.national ? 386 : d.regionalSize);
    pd_text(c, x + f + 6, ty + 76, pd_tr("POKéDEX"), PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, x + f + 6, ty + 92, w - 2 * f - 12, text, PD_VALUE, PD_VALUE_SHADOW);
    if (pd_save_changed(&side->save)) pd_text_fit(c, x + f + 6, ty + 122, w - 2 * f - 12, pd_tr("Not saved yet"), PD_MUTED, PD_MUTED_SHADOW);
}

static void bag_top(struct pd_library_saves* s, struct pd_canvas* c) {
    struct pd_save* sv = &s->sides[0].save;
    enum pd_save_pocket p = (enum pd_save_pocket) s->pocket;
    struct pd_stack st[64];
    struct lib_area a, b;
    lib_top_split(&a, &b);
    int n = pd_save_pocket(sv, p, st, 64), x = a.x, w = a.w;
    int f = pd_title_box(c, x, a.y, w, a.h, PD_TITLE_FILL);
    int lx = x + f + 6, ty = TOP_M + f + 4, cw = w - 2 * f - 12;
    pd_text(c, lx, ty, pd_tr(POCKET_NAMES[p]), PD_MUTED, PD_MUTED_SHADOW);
    char text[64], name[32];
    if (s->bagRow >= n) {
        snprintf(text, sizeof text, pd_tr("%d of %d places used."), n, pd_save_pocket_slots(sv, p));
        pd_text_fit(c, lx, ty + 24, cw, text, PD_LABEL, PD_LABEL_SHADOW);
        pd_text_wrap(c, lx, ty + 48, cw, 16, 4,
                     p == PD_BAG_KEY ? pd_tr("Key items come from the story. The event tickets are on TRAINER.")
                                     : pd_tr("ADD AN ITEM offers what this game files in this pocket, and only that."),
                     PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    int item = st[s->bagRow].item;
    pd_text_fit(c, lx, ty + 24, cw, item_text(s, item, name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
    if (p != PD_BAG_KEY) {
        snprintf(text, sizeof text, pd_tr("x%d  (a stack holds %d)"), st[s->bagRow].quantity, pd_save_stack_max(sv, p, item));
        pd_text_fit(c, lx, ty + 42, cw, text, PD_VALUE, PD_VALUE_SHADOW);
    }
    int teaches = pd_save_tmhm_move(item);
    if (teaches) {
        snprintf(text, sizeof text, pd_tr("TEACHES  %s"), move_text(s, teaches, name, sizeof name));
        pd_text_fit(c, lx, ty + 64, cw, text, PD_LABEL, PD_LABEL_SHADOW);
    }
    if (pd_save_stack_fixed(p, item))
        pd_text_wrap(c, lx, ty + 90, cw, 16, 3, p == PD_BAG_KEY ? pd_tr("Key items stay: the story needs them.") : pd_tr("HMs are handed out once and stay."), PD_MUTED,
                     PD_MUTED_SHADOW);
}

// MISSING's top screen: the species on the cursor, where the one to bring is and how it comes, or why it can't yet.
static void missing_top(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_M;
    int f = pd_title_box(c, x, TOP_M, w, h, PD_TITLE_FILL);
    int lx = x + f + 8, ty = TOP_M + f + 6, cw = w - 2 * f - 16;
    char text[240], name[40], owned[40];
    snprintf(text, sizeof text, pd_tr("MISSING  %d NOT CAUGHT"), s->missingCount);
    pd_text(c, lx, ty, text, PD_MUTED, PD_MUTED_SHADOW);
    if (!s->missingCount) return;
    const struct pd_missing* e = &missing[s->missingRow];
    snprintf(text, sizeof text, "No.%03d %s", e->number, missing_species(s, e->species, name, sizeof name));
    pd_text_fit(c, lx, ty + 24, cw, text, PD_VALUE, PD_VALUE_SHADOW);
    const char* game = missing_game(l, e);
    if (!game) {
        pd_text_wrap(c, lx, ty + 52, cw, 16, 3, pd_tr(s->sides[0].ds && lib_ctred_open() ? "None of your other 3DS saves has one, or one that evolves into it by trading."
                                           : s->sides[0].ds && lib_gbed_open() ? "None of your other Game Boy saves has one, or one that evolves into it by trading."
                                           : s->sides[0].ds ? "None of your other DS saves has one, or one that evolves into it by trading."
                                                                       : "None of your other GBA saves has one, or one that evolves into it by trading."),
                     PD_LABEL, PD_LABEL_SHADOW);
        return;
    }
    char where[24];
    if (PD_AT_IS_PARTY(e->at)) snprintf(where, sizeof where, "PARTY");
    else snprintf(where, sizeof where, pd_tr("BOX %d"), e->at / PD_SAVE_BOX_SLOTS + 1);
    missing_species(s, e->owned, owned, sizeof owned);
    if (e->way == PD_MISSING_TRADE_BACK)
        snprintf(text, sizeof text, pd_tr("Your %s Lv%d (%s) evolves into it on a trip to %s and back: TRADE SAVES, pick it alone, then Y."), owned, e->level, where, game);
    else if (e->way == PD_MISSING_EVOLVES)
        snprintf(text, sizeof text, pd_tr("%s's %s Lv%d (%s) evolves into it as it arrives: TRADE SAVES."), game, owned, e->level, where);
    else snprintf(text, sizeof text, pd_tr("%s has one, Lv%d (%s): TRADE SAVES brings it."), game, e->level, where);
    pd_text_wrap(c, lx, ty + 52, cw, 16, 4, text, PD_LABEL, PD_LABEL_SHADOW);
    if (!e->reachable) pd_text_wrap(c, lx, ty + 52 + 4 * 16 + 8, cw, 16, 4, pd_tr(e->why), PD_VALUE, PD_VALUE_SHADOW);
}

static void trainer_top(struct pd_library_saves* s, struct pd_canvas* c) {
    struct pd_save* sv = &s->sides[0].save;
    int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_M;
    int f = pd_title_box(c, x, TOP_M, w, h, PD_TITLE_FILL);
    int lx = x + f + 8, ty = TOP_M + f + 6, vx = lx + 120;
    char name[16], text[64];
    pd_save_trainer_name(sv, name, sizeof name);
    pd_text(c, lx, ty, name, PD_VALUE, PD_VALUE_SHADOW);
    snprintf(text, sizeof text, "IDNo. %05d", pd_save_trainer_id(sv));
    pd_text_right(c, x + w - f - 8, ty, text, PD_LABEL, PD_LABEL_SHADOW);
    struct pd_save_dex d;
    pd_save_dex_counts(sv, &d);
    struct { const char* label; char value[40]; } lines[6];
    lines[0].label = "MONEY";
    money_text(pd_save_money(sv), lines[0].value, sizeof lines[0].value);
    lines[1].label = "COINS";
    snprintf(lines[1].value, sizeof lines[1].value, "%d", pd_save_coins(sv));
    lines[2].label = "TIME";
    snprintf(lines[2].value, sizeof lines[2].value, "%d:%02d", pd_save_play_hours(sv), pd_save_play_minutes(sv));
    lines[3].label = "BADGES";
    snprintf(lines[3].value, sizeof lines[3].value, "%d", pd_save_badges(sv));
    lines[4].label = d.region[0] == 'K' ? "KANTO DEX" : "HOENN DEX";
    snprintf(lines[4].value, sizeof lines[4].value, pd_tr("%d seen, %d caught"), d.regionalSeen, d.regionalCaught);
    lines[5].label = "NATIONAL DEX";
    if (d.national) snprintf(lines[5].value, sizeof lines[5].value, pd_tr("%d seen, %d caught"), d.seen, d.caught);
    else snprintf(lines[5].value, sizeof lines[5].value, "not yet");
    for (int i = 0; i < 6; i++) {
        int ry = ty + 30 + i * 22;
        pd_text(c, lx, ry, pd_tr(lines[i].label), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_fit(c, vx, ry, x + w - f - 8 - vx, pd_tr(lines[i].value), PD_VALUE, PD_VALUE_SHADOW);
    }
    if (pd_save_changed(sv)) pd_text(c, lx, ty + 30 + 6 * 22 + 4, pd_tr("Not saved yet"), PD_MUTED, PD_MUTED_SHADOW);
}

// TRADE's two sides: beside each other, or one over the other in a narrow pane; the arrows between them, and where the status
// window under them starts.
static bool trade_stacked(void) { return lib_embedded && TOP_W < 396; }
static struct lib_area trade_area(int i) {
    if (!trade_stacked()) return (struct lib_area) { i ? TOP_W / 2 + 4 : TOP_M, TOP_M, TOP_W / 2 - TOP_M - 4, 160 };
    int h = (TOP_BODY_END - TOP_M - 2 * 6 - 66) / 2; // three lines under them
    if (h > 160) h = 160;
    return (struct lib_area) { TOP_M, TOP_M + i * (h + 6), TOP_W - 2 * TOP_M, h };
}
static int trade_arrows(struct pd_canvas* c) {
    struct lib_area b = trade_area(1);
    if (!trade_stacked()) {
        pd_triangle(c, TOP_W / 2 - 2, 72, 3, PD_RIGHT, PD_ON_BACKDROP);
        pd_triangle(c, TOP_W / 2 - 1, 82, 3, PD_LEFT, PD_ON_BACKDROP);
    }
    return b.y + b.h + 6;
}

static void journey_icon(struct pd_library_saves* s, struct pd_canvas* c, int species, bool egg, bool shiny, int x, int y, int scale) {
    if (s->sides[0].ds) {
        ds_use(&s->sides[0]);
        lib_dsed_draw_species(c, species, egg, x, y, scale);
    } else if (!s->icons || !pd_draw_mon_icon_shiny(c, &s->names, egg ? PD_SPECIES_EGG : species, shiny, x, y, scale, false))
        pd_draw_party_ball(c, x + (32 * scale - 20) / 2, y + (32 * scale - 20) / 2);
}

// JOURNEY's row in full: who with its icon, a win's six, a boss's or an item's place.
static void journey_top(struct pd_library_saves* s, struct pd_canvas* c) {
    const int x = TOP_M, w = TOP_W - 2 * TOP_M, h = TOP_BODY_END - TOP_M;
    const int f = pd_title_box(c, x, TOP_M, w, h, PD_TITLE_FILL);
    const int lx = x + f + 8, ty = TOP_M + f + 6, cw = w - 2 * f - 16;
    char name[64], text[240], second[64];
    if (s->itemsOpen) {
        snprintf(text, sizeof text, "%s  %d/%d", pd_tr("ITEMS"), journey.itemsTaken, journey.items);
        pd_text(c, lx, ty, text, PD_MUTED, PD_MUTED_SHADOW);
        if (s->itemRow < 0 || s->itemRow >= journey.items) return;
        const struct pd_journey_item* t = &journey.t->items[journey.item[s->itemRow]];
        journey_item_text(s, s->itemRow, name, sizeof name);
        if (t->quantity > 1) snprintf(text, sizeof text, "%s x%d", name, t->quantity);
        else snprintf(text, sizeof text, "%s", name);
        pd_text_fit(c, lx, ty + 24, cw, text, PD_VALUE, PD_VALUE_SHADOW);
        snprintf(text, sizeof text, "%s%s%s", t->place, t->where[0] ? " · " : "", t->where);
        pd_text_fit(c, lx, ty + 42, cw, text, PD_LABEL, PD_LABEL_SHADOW);
        if (t->hidden) pd_text_fit(c, lx, ty + 60, cw, pd_tr("hidden item"), PD_LABEL, PD_LABEL_SHADOW);
        if (!journey.taken[s->itemRow]) return;
        pd_text_fit(c, lx, ty + 84, cw, pd_tr("PUT BACK"), PD_VALUE, PD_VALUE_SHADOW);
        PD_TRF2(text, "{0} will be at {1} to pick up again. The one you have stays in your bag.", name, t->place);
        pd_text_wrap(c, lx, ty + 102, cw, 16, 5, text, PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    const int r = s->journeyRow;
    const char* title = r >= JN_CARE ? NULL : r >= J_LINK ? "MEMORY LINK" : r >= J_BOSS ? "BOSSES" : r >= J_FAME ? NULL : r >= J_ROAM ? "ROAMING" : r >= J_CARE ? "DAY CARE" : r >= J_ONCE ? "MET ONCE" : "ITEMS";
    if (title) pd_text(c, lx, ty, pd_tr(title), PD_MUTED, PD_MUTED_SHADOW);
    if (r >= JN_CARE) return;
    if (r >= J_MEMORY) {
        const int i = r - J_MEMORY;
        const int lines = pd_text_wrap(c, lx, ty + 24, cw, 16, 3, memoryLink.title[i], PD_VALUE, PD_VALUE_SHADOW);
        const int ny = ty + 24 + 16 * (lines > 0 ? lines : 1) + 2;
        pd_text(c, lx, ny, memoryLink.open[i] ? pd_tr("UNLOCKED") : "-", PD_LABEL, PD_LABEL_SHADOW);
        if (memoryLink.open[i]) pd_text_wrap(c, lx, ny + 22, cw, 16, 5, memoryLink.hint[i], PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    if (r == J_LINK) {
        pd_text_fit(c, lx, ty + 24, cw, pd_tr("LINK A SAVE"), PD_VALUE, PD_VALUE_SHADOW);
        pd_text_fit(c, lx, ty + 42, cw, pd_tr("From Black or White"), PD_LABEL, PD_LABEL_SHADOW);
        pd_text_wrap(c, lx, ty + 66, cw, 16, 4, pd_tr("The game's save is only read, never changed."), PD_MUTED, PD_MUTED_SHADOW);
        return;
    }
    if (r >= J_BOSS) {
        const struct pd_journey_boss* b = &journey.t->bosses[r - J_BOSS];
        pd_text_fit(c, lx, ty + 24, cw, b->title, PD_VALUE, PD_VALUE_SHADOW);
        pd_text_fit(c, lx, ty + 42, cw, b->where, PD_LABEL, PD_LABEL_SHADOW);
        if (journey.bossDone[r - J_BOSS]) pd_text_fit(c, lx, ty + 60, cw, pd_tr("BEATEN"), PD_LABEL, PD_LABEL_SHADOW);
        return;
    }
    if (r >= J_FAME) {
        const struct pd_journey_team* t = &journey.team[r - J_FAME];
        pd_text(c, lx, ty, win_text(t, text, sizeof text), PD_VALUE, PD_VALUE_SHADOW);
        if (t->year) {
            snprintf(text, sizeof text, "%d-%02d-%02d", t->year, t->month, t->day);
            pd_text_right(c, lx + cw, ty, text, PD_LABEL, PD_LABEL_SHADOW);
        }
        const int gap = 6, cellW = (cw - gap) / 2, room = (TOP_M + h - f - 4 - (ty + 20)) / 3, cellH = room > 44 ? 44 : room;
        for (int i = 0; i < t->count; i++) {
            const struct pd_journey_fame_mon* m = &t->mons[i];
            const int cx = lx + (i % 2) * (cellW + gap), cy = ty + 20 + (i / 2) * cellH + (cellH - 36) / 2;
            pd_round_rect(c, cx, cy, cellW, 36, 4, PD_LIST_FILL);
            journey_icon(s, c, m->species, m->egg, m->shiny, cx + 2, cy + 2, 1);
            const int tx = cx + 38, tw = cellW - 42;
            pd_text_fit(c, tx, cy + 3, tw, m->egg ? pd_tr("EGG") : m->name[0] ? m->name : journey_species(s, m->species, name, sizeof name), PD_LABEL, PD_LABEL_SHADOW);
            if (m->egg) continue;
            snprintf(text, sizeof text, "Lv%d%s%s", m->level, m->shiny ? "  " : "", m->shiny ? pd_tr("SHINY") : "");
            pd_text_fit(c, tx, cy + 18, tw, text, PD_VALUE, PD_VALUE_SHADOW);
        }
        return;
    }
    if (r == J_ITEMS) {
        pd_text_fit(c, lx, ty + 24, cw, pd_tr("PICKED UP ON THE WAY"), PD_LABEL, PD_LABEL_SHADOW);
        snprintf(text, sizeof text, "%d/%d", journey.itemsTaken, journey.items);
        pd_text(c, lx, ty + 42, text, PD_VALUE, PD_VALUE_SHADOW);
        return;
    }
    // A Pokémon: its icon at twice its size on a well, then who and how it is.
    int species = 0;
    bool egg = false, shiny = false;
    const char *who = name, *note = NULL;
    second[0] = text[0] = 0;
    if (r >= J_ROAM) {
        const struct pd_journey_roaming* m = &journey.roaming[r - J_ROAM];
        species = m->species;
        shiny = m->shiny;
        journey_species(s, species, name, sizeof name);
        if (m->maxHp) snprintf(text, sizeof text, "Lv%d · %d/%d", m->level, m->hp, m->maxHp);
        else snprintf(text, sizeof text, "Lv%d", m->level);
        if (shiny) snprintf(second, sizeof second, "%s", pd_tr("SHINY"));
    } else if (r >= J_CARE) {
        const struct pd_journey_day_care* d = &journey.dayCare[(r - J_CARE) / 3];
        const int k = (r - J_CARE) % 3;
        if (d->name) snprintf(second, sizeof second, "%s", d->name);
        if (k == 2) {
            egg = true;
            who = pd_tr("An egg is waiting");
        } else {
            const struct pd_journey_left* m = &d->mons[k];
            species = m->species;
            journey_species(s, species, name, sizeof name);
            if (m->name[0]) who = m->name;
            const bool named = m->name[0] && strcasecmp(m->name, name);
            if (m->levelNow > m->level) snprintf(text, sizeof text, "%s%sLv%d > Lv%d", named ? name : "", named ? "  " : "", m->level, m->levelNow);
            else snprintf(text, sizeof text, "%s%sLv%d", named ? name : "", named ? "  " : "", m->level);
        }
    } else {
        const int i = r - J_ONCE;
        species = journey.nationalIds ? journey.t->once[i].national : journey.t->once[i].gen3;
        once_text(s, i, name, sizeof name);
        const int met = journey.met[i];
        snprintf(text, sizeof text, "%s", pd_tr(met == PD_MET_CAUGHT ? "CAUGHT" : met == PD_MET_FOUGHT ? "MET" : met == PD_MET_GONE ? "GOT AWAY" : "-"));
        if (journey.canReturn[i])
            note = met == PD_MET_FOUGHT ? "{0} will be where you first met it. The game itself never brings this one back."
                                        : "{0} will be where you first met it, the way the game puts it back after a win at the League.";
    }
    const int top = ty + 22, well = 70;
    pd_round_rect(c, lx, top, well, well, 4, PD_LIST_FILL);
    journey_icon(s, c, species, egg, shiny, lx + 3, top + 1, 2);
    const int tx = lx + well + 8, tw = cw - well - 8;
    pd_text_fit(c, tx, top + 4, tw, who, PD_LABEL, PD_LABEL_SHADOW);
    pd_text_fit(c, tx, top + 22, tw, text, PD_VALUE, PD_VALUE_SHADOW);
    pd_text_fit(c, tx, top + 40, tw, second, PD_LABEL, PD_LABEL_SHADOW);
    if (note) {
        pd_text_fit(c, lx, top + well + 6, cw, pd_tr("BRING BACK"), PD_VALUE, PD_VALUE_SHADOW);
        PD_TRF1(text, note, name);
        pd_text_wrap(c, lx, top + well + 24, cw, 16, 5, text, PD_MUTED, PD_MUTED_SHADOW);
    }
}

static const char* page_hint(const struct pd_library_saves* s) {
    return pd_tr(s->textPage == CHECK_TEXT ? "UP DOWN: SCROLL   L R: NEXT   B: BACK" : s->textPage == PASTE_TEXT ? "UP DOWN: SCROLL   A: PASTE   B: CANCEL"
                                           : "LEFT RIGHT: CHANGE   A: PICK   L R: NEXT   X: SAVE   B: BACK");
}

void lib_saves_draw_top(struct pd_library* l, struct pd_canvas* c) {
    struct pd_library_saves* s = S(l);
    struct lib_area a, b;
    lib_top_split(&a, &b);
    lib_page_backdrop(c);
    if (s->stage == COLLECTION) {
        collection_top(l, c);
        return;
    }
    if (s->stage == PICK_A || s->stage == PICK_B || s->stage == LOADING) {
        tool_help(l, s, c);
        lib_hint_bar(c, s->stage == LOADING ? pd_tr("Loading...") : s->stage == PICK_B ? pd_tr("A: OPEN THE SECOND SAVE   B: BACK")
                        : s->page == PD_PAGE_EDITOR ? pd_tr("A: OPEN ITS SAVE   Y: COLLECTION   B: GAMES") : pd_tr("A: OPEN ITS SAVE   B: GAMES"));
        return;
    }
    if (s->page == PD_PAGE_EDITOR && s->tab == TAB_JOURNEY) {
        journey_top(s, c);
        const bool back = s->journeyRow >= J_ONCE && s->journeyRow < J_CARE && journey.canReturn[s->journeyRow - J_ONCE];
        lib_hint_bar(c, pd_tr(s->itemsOpen ? (s->itemsLeft ? "Y: TAKEN   L R: PAGE   B: BACK" : "A: PUT BACK   Y: STILL THERE   L R: PAGE   B: BACK")
                              : s->journeyRow == J_ITEMS ? "A: OPEN   X: SAVE   SELECT: TABS   B: CLOSE"
                              : back ? "A: BRING BACK   X: SAVE   SELECT: TABS   B: CLOSE" : "L R: PAGE   X: SAVE   SELECT: TABS   B: CLOSE"));
        return;
    }
    if (s->page == PD_PAGE_EDITOR && s->sides[0].ds && s->tab == TAB_BAG) {
        lib_dsed_draw_bag_top(c, s->pocket, s->bagRow, pd_tr("A: HOW MANY   Y: ADD   L R: POCKETS   X: SAVE   SELECT: TABS"));
        return;
    }
    if (s->page == PD_PAGE_EDITOR && s->sides[0].ds && s->tab == TAB_TRAINER && s->missingOpen) {
        missing_top(l, c);
        lib_hint_bar(c, pd_tr("UP DOWN: STEP   L R: PAGE   B: BACK"));
        return;
    }
    if (s->page == PD_PAGE_EDITOR && s->sides[0].ds) {
        bool trainer = s->tab == TAB_TRAINER && !s->monPage;
        int at = s->monPage ? s->monAt : s->held != PD_AT_NONE ? s->held : cursor_at(s);
        lib_dsed_draw_top(c, at, trainer, s->monPage ? page_hint(s)
                                          : trainer ? pd_tr("A: CHANGE   X: SAVE   SELECT: TABS   B: CLOSE")
                                          : s->held != PD_AT_NONE ? pd_tr("A: PUT IT HERE   L R: PARTY / BOXES   B: PUT IT BACK")
                                                                  : pd_tr("A: MOVE   Y: EDIT   L R: PARTY / BOXES   X: SAVE   SELECT: TABS"));
        return;
    }
    if (s->page == PD_PAGE_EDITOR) {
        struct side* side = &s->sides[0];
        if (s->monPage) {
            struct pd_mon m;
            bool has = pd_save_mon_at(&side->save, s->monAt, &m);
            mon_window(s, c, has ? &m : NULL, a.x, a.y, a.w, a.h, NULL, "");
            if (b.w > 0) stats_window(s, c, s->monAt, b.x, b.y, b.w, b.h);
            lib_hint_bar(c, page_hint(s));
            return;
        }
        if (s->tab == TAB_BAG) {
            bag_top(s, c);
            glance(s, c, b);
            lib_hint_bar(c, pd_tr("A: HOW MANY   Y: ADD   L R: POCKETS   X: SAVE   SELECT: TABS"));
            return;
        }
        if (s->tab == TAB_TRAINER && s->missingOpen) {
            missing_top(l, c);
            lib_hint_bar(c, pd_tr("UP DOWN: STEP   L R: PAGE   B: BACK"));
            return;
        }
        if (s->tab == TAB_TRAINER) {
            trainer_top(s, c);
            lib_hint_bar(c, pd_tr("A: CHANGE   X: SAVE   SELECT: TABS   B: CLOSE"));
            return;
        }
        struct pd_mon m;
        int at = s->held != PD_AT_NONE ? s->held : cursor_at(s);
        bool has = at != PD_AT_NONE && pd_save_mon_at(&side->save, at, &m);
        mon_window(s, c, has ? &m : NULL, a.x, a.y, a.w, a.h, s->held != PD_AT_NONE ? "MOVING" : NULL, "An empty place.");
        glance(s, c, b);
        lib_hint_bar(c, s->held != PD_AT_NONE ? pd_tr("A: PUT IT HERE   L R: PARTY / BOXES   B: PUT IT BACK")
                                              : pd_tr("A: MOVE   Y: EDIT   L R: PARTY / BOXES   X: SAVE   SELECT: TABS"));
        return;
    }
    // TRADE: each side's pick, the arrow between them, and whether the games would do it.
    if (s->sides[0].ds) {
        for (int i = 0; i < 2; i++) {
            struct lib_area t = trade_area(i);
            lib_dsed_draw_trade_side(c, i, s->sides[i].mark, t.x, t.y, t.w, t.h, l->games[s->sides[i].game].title);
        }
        int sy = trade_arrows(c);
        int f = pd_list_box(c, TOP_M, sy, TOP_W - 2 * TOP_M, TOP_BODY_END - sy);
        const char* status = s->tradeNote[0] ? s->tradeNote : trades_changed(s) ? "Not saved yet." : "Pick a Pokémon on either side, then TRADE.";
        char why[160];
        int tripInto = 0, tripHome = ds_trip_home(s, &tripInto);
        if (tripHome >= 0) {
            lib_dsed_use(1 - tripHome);
            snprintf(why, sizeof why, pd_tr("Picked alone: Y trades it there and back as %s."), lib_dsed_species_text(tripInto));
            status = why;
        }
        if (s->sides[0].mark != PD_AT_NONE && s->sides[1].mark != PD_AT_NONE) {
            int intoA = 0, intoB = 0;
            const char* no = lib_dsed_trade_check(s->sides[0].mark, s->sides[1].mark, &intoA, &intoB);
            if (no) status = no;
            else if (intoA || intoB) {
                lib_dsed_use(intoB ? 1 : 0);
                snprintf(why, sizeof why, pd_tr("Ready. It evolves into %s on arrival."), lib_dsed_species_text(intoB ? intoB : intoA));
                status = why;
            } else status = "Ready to trade.";
        }
        pd_text_wrap(c, TOP_M + f + 8, sy + f + 2, TOP_W - 2 * TOP_M - 2 * f - 16, 16, 2, pd_tr(status), PD_LABEL, PD_LABEL_SHADOW);
        lib_hint_bar(c, pd_tr("A: PICK   L R: BOXES   X: OTHER SIDE   Y: TRADE   SELECT: SAVE"));
        return;
    }
    struct pd_mon ms[2];
    bool has[2];
    for (int i = 0; i < 2; i++) {
        struct side* side = &s->sides[i];
        has[i] = side->mark != PD_AT_NONE && pd_save_mon_at(&side->save, side->mark, &ms[i]);
        char heading[72];
        snprintf(heading, sizeof heading, "%s", l->games[side->game].title);
        struct lib_area t = trade_area(i);
        mon_window(s, c, has[i] ? &ms[i] : NULL, t.x, t.y, t.w, t.h, heading, side->mark != PD_AT_NONE ? "An empty place: send here." : "Pick one below.");
    }
    int sy = trade_arrows(c);
    int f = pd_list_box(c, TOP_M, sy, TOP_W - 2 * TOP_M, TOP_BODY_END - sy);
    const char* status = s->tradeNote[0] ? s->tradeNote : trades_changed(s) ? "Not saved yet." : "Pick a Pokémon on either side, then TRADE.";
    char why[160] = "";
    int tripInto = 0;
    if (trip_home(s, &tripInto)) {
        char name[24];
        snprintf(why, sizeof why, pd_tr("Picked alone: Y trades it there and back as %s."), species_text(s, tripInto, name, sizeof name));
        status = why;
    }
    struct side *sa = &s->sides[0], *sb = &s->sides[1];
    if (sa->mark != PD_AT_NONE && sb->mark != PD_AT_NONE && (has[0] || has[1])) {
        const char* no = has[0] ? pd_trade_blocker(&sa->trade, sa->mark, &sb->trade, why, sizeof why) : NULL;
        if (!no && has[1]) no = pd_trade_blocker(&sb->trade, sb->mark, &sa->trade, why, sizeof why);
        int evolves = has[0] ? pd_trade_evolution(&sa->trade, sa->mark, &sb->trade) : 0;
        if (!evolves && has[1]) evolves = pd_trade_evolution(&sb->trade, sb->mark, &sa->trade);
        if (no) status = no;
        else if (evolves) {
            char name[24];
            snprintf(why, sizeof why, pd_tr("Ready. It evolves into %s on arrival."), species_text(s, evolves, name, sizeof name));
            status = why;
        } else status = "Ready to trade.";
    }
    pd_text_wrap(c, TOP_M + f + 8, sy + f + 2, TOP_W - 2 * TOP_M - 2 * f - 16, 16, 2, pd_tr(status), PD_LABEL, PD_LABEL_SHADOW);
    lib_hint_bar(c, pd_tr("A: PICK   L R: BOXES   X: OTHER SIDE   Y: TRADE   SELECT: SAVE"));
}
