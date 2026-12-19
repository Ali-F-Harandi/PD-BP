// test_kit_files.py's program: the kit for a ROM (hash, CRC32, size and code given) in a folder of .pdkit files.
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "kit_files.h"

int main(int argc, char **argv) {
  if (argc != 5)
    return 2;
  const size_t size = (size_t)strtoul(argv[3], NULL, 10);
  uint8_t *rom = calloc(1, size);
  struct pd_kit_rom r = {rom, size, "", (uint32_t)strtoul(argv[2], NULL, 16), argv[4]};
  const char *dirs[] = {NULL, "", argv[1], "/nowhere/at/all"};
  char why[600];
  bool own;
  struct pd_kit *k = pd_kit_files_find(dirs, 4, &r, why, &own);
  printf("%s|%d|%s|%s\n", k ? k->name : "-", k ? k->version : 0, why, own ? "own" : "");
  pd_kit_free(k);
  free(rom);
  return 0;
}
