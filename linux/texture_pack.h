/* A 3DS game's TEXTURE PACK (the app's N3dsTexturePack: keep in step): replacement pictures in the format Citra and Azahar
 * share, a zip of tex1_<w>x<h>_<hash>_<format>_mip0.png (or .dds) in any folders and a pack.json. Azahar looks for them in
 * <user folder>/load/textures/<title id>/, so a pack is unpacked there for one game, and the game's next start turns
 * custom textures on. Somebody's files off the internet: every entry's name, place and size is checked, and only the
 * pictures and pack.json are taken. */
#ifndef PD_TEXTURE_PACK_H
#define PD_TEXTURE_PACK_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

enum texture_pack_result { TEXTURE_PACK_OK, TEXTURE_PACK_NONE, TEXTURE_PACK_TOO_BIG, TEXTURE_PACK_DAMAGED, TEXTURE_PACK_FAILED };

/* A 3DS cart's title id (its NCCH's program id, 0x118): from a CXI's start, or the cart's first partition. 0: not read. */
uint64_t n3ds_title_id(const char *path);

/* Where Azahar keeps a cart's save: its archive's `main`, under the saves folder [saves]. false = a path too long, no title. */
bool n3ds_save_main(const char *saves, uint64_t title, char *out, size_t size);

/* How many replacement pictures [title] has under Azahar's user folder [root] (ones copied in by hand count too), their
 * size in [bytes] (NULL: not wanted). 0 = no pack. */
int texture_pack_installed(const char *root, uint64_t title, uint64_t *bytes);

/* [zip] unpacked for [title] in place of any pack there: beside the folder first, swapped in whole, so one that turns out
 * broken halfway leaves the old one. [progress] (NULL: none) is called now and then with 0 to 100. */
enum texture_pack_result texture_pack_install(const char *zip, const char *root, uint64_t title, void (*progress)(int percent));

/* The pack taken away: the game looks as it was from its next start. */
bool texture_pack_remove(const char *root, uint64_t title);

#endif
