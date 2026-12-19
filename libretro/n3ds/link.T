/* A frontend loads the core by its libretro entry points: nothing else needs to be visible (Azahar's own build exports
 * every symbol on Linux, OpenSSL's and Zydis' included). */
{
  global: retro_*;
  local: *;
};
