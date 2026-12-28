// GPL-3.0. A 3DS cart's tables for the save tools (3ds/core/pd_ctr_save.h), read by cart.cpp: the app's N3dsSaveTables.read.
#ifndef PD_N3DS_SAVE_CART_H
#define PD_N3DS_SAVE_CART_H

#include "pd_ctr_save.h"

#ifdef __cplusplus
extern "C" {
#endif
// [out] filled, its names in the save's [language] (0 = English), and ready; false = not a cart whose saves open, encrypted,
// or no memory (then nothing is left to free).
bool n3ds_save_cart(const char* path, int language, struct pd_ctr_cart* out);
#ifdef __cplusplus
}
#endif
#endif
