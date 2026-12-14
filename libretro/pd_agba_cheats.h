/* CHEATS on armGBA: the same .cheats file the mGBA build reads, run by armGBA's own cheat engine
 * (third_party/armgba/src/cheats.c). GPL-3.0, see ../NOTICE. */
#ifndef PD_AGBA_CHEATS_H
#define PD_AGBA_CHEATS_H

/* Replaces the codes in force with the enabled ones in `text` ("" or NULL clears them). */
void pd_agba_cheats_apply(const char *text);

/* Runs the codes once, as a frame ends (ROM patches are put in on the first run). */
void pd_agba_cheats_frame(void);

/* Undoes the codes' ROM patches and forgets them. */
void pd_agba_cheats_clear(void);

#endif
