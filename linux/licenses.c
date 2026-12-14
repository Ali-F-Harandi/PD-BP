/* SETTINGS > LICENSES' text (licenses.h). With PD_LICENSES_FILE (linux/licenses.cmake: NOTICE and the licence texts
 * gathered into one file at configure time) the file is assembled into the program as is, ending in a 0. */
#include "licenses.h"

#ifdef PD_LICENSES_FILE
#define PD_STR2(x) #x
#define PD_STR(x) PD_STR2(x)
__asm__(".section .rodata\n"
        ".balign 16\n"
        ".global pd_licenses_blob\n"
        "pd_licenses_blob:\n"
        ".incbin \"" PD_STR(PD_LICENSES_FILE) "\"\n"
        ".byte 0\n"
        ".previous\n");
extern const char pd_licenses_blob[];
const char *pd_licenses_text(void) { return pd_licenses_blob; }
#else
const char *pd_licenses_text(void) {
  return "PokeDaisy is free software under the GNU General Public License 3.0 or later.\n"
         "\n"
         "What it's built from, and each part's licence, are in NOTICE and the licenses folder beside the program, and in\n"
         "every release's source archive on https://pokedaisy.com/releases/. The source code:\n"
         "https://gitlab.com/pokedaisy/pokedaisy\n";
}
#endif
