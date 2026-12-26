import { defineConfig } from 'astro/config';

// The cloud's pages (sign-in, saves, admin) are cloud.pokedaisy.com, the private cloud repo's own site; firebase.json
// redirects /cloud/, /link/ and /admin/cloud/ there.
export default defineConfig({
  site: 'https://pokedaisy.com',
  // Handhelds' browsers are old: the RG Rotate's is from before Chrome 79 (2026-12-24). Without this the build writes
  // `@media (width<=760px)` and `inset:`, which those skip, so they got the wide layout on a 480px screen.
  vite: { build: { target: ['chrome74', 'firefox78', 'safari13.1'], cssTarget: ['chrome74', 'firefox78', 'safari13.1'] } },
});
