/* DARK MODE's AUTO: whether this computer is set to a dark look. */
#ifndef PD_SYSTEM_THEME_H
#define PD_SYSTEM_THEME_H
/* 1 dark, 0 light, -1 it doesn't say (a handheld's firmware, a console). Asks the system: not for every frame. */
int pd_system_dark(void);
#endif
