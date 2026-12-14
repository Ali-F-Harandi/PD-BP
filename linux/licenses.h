/* The licence texts a build carries inside the program (SETTINGS > LICENSES): the Switch's .nro is one file, so the
 * notices its parts' licences ask for travel inside it (linux/licenses.cmake builds the text). Other builds carry a
 * licenses/ folder beside the program, and their page points there. */
#pragma once

/* The whole text, UTF-8, lines ending in '\n', never NULL. */
const char *pd_licenses_text(void);
