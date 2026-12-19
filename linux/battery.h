/* The device's own battery, as Linux lists it under /sys/class/power_supply. Apart from main.c for its test. */
#ifndef POCKET_BATTERY_H
#define POCKET_BATTERY_H

/* The charge of the battery listed under [root], 0..100 (-1 = none), and whether it's charging. */
int pd_battery_read(const char *root, int *charging);

#endif
