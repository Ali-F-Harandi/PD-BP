/* The keys a release's list of files may be signed with (pd_update.h): the public halves, 32 bytes each. The private ones are the
 * owner's alone (~/.config/pokedaisy/update-signing, never in the repo or CI). `python3 scripts/sign_update.py --new-key 1` makes
 * one and prints the line for here; a second, spare one lets a lost or leaked key be replaced without stranding old versions.
 * Empty: the builds offer a new release's page and never install. */
#ifndef PD_UPDATE_KEYS_H
#define PD_UPDATE_KEYS_H

#include <stdint.h>

static const uint8_t PD_UPDATE_KEYS[][32] = {
    { 0x4f, 0x8e, 0x75, 0x76, 0xc4, 0x9e, 0xa5, 0xec, 0x13, 0xe8, 0x21, 0xa1, 0x1b, 0x30, 0x6c, 0x6e, 0x46, 0xf1, 0xff, 0xfd, 0x72, 0x6d, 0x71, 0x96, 0x2f, 0x39, 0xb9, 0x1f, 0x73, 0xff, 0xc8, 0x0e }, /* 1 */
    { 0 }, /* the end of the table: never a key */
};

#endif
