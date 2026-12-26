/* The Vault's folder on the desktop hosts (the app's VaultFiles): its file (pd_vault.h) and, under backups/, the newest 20
 * copies of it. A copy is made after each write as well as before: what went in left its save, so a damaged file must not
 * cost even the last change. Nothing here ever starts an empty Vault over one that can't be read: the page asks first. */
#ifndef VAULT_FILES_H
#define VAULT_FILES_H

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#include "../3ds/core/pd_library.h" // enum pd_library_vault

#define VAULT_COPIES 20

/* Opens the Vault in [dir], making an empty one the first time. [known]: there was one here before. The file's bytes go to
 * [bytes] (free them). Call after save_journal_recover: a write that was cut off may have the Vault in it. */
enum pd_library_vault vault_files_open(const char *dir, bool known, uint8_t **bytes, size_t *len);
/* An empty Vault, the player having said so: a file that's there is kept beside it. */
enum pd_library_vault vault_files_start_over(const char *dir, uint8_t **bytes, size_t *len);
/* The file as it is now, copied (nothing to do when the newest copy already is it). */
bool vault_files_backup(const char *dir);

#endif
