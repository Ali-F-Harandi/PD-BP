import { defineConfig } from 'astro/config';

// The cloud's pages (sign-in, saves, admin) are cloud.pokedaisy.com, the private cloud repo's own site; firebase.json
// redirects /cloud/, /link/ and /admin/cloud/ there.
export default defineConfig({
  site: 'https://pokedaisy.com',
});
