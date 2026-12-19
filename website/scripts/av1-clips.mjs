// The homepage's clips in AV1 beside their H.264 originals: Home.astro's `Clip` offers `<name>.av1.mp4` first and the
// browser falls back to `<name>.mp4` where it can't play AV1 (older Safari, older phones). The AV1 copies are 30-60%
// smaller at the same look (SSIM against the original ~0.96), which matters: video was most of the site's hosting
// bandwidth once 1.6.0's homepage went up (2026-11-18: ~20 GB a day, the Firebase bill). CRF per clip: the menu-heavy
// one needs a higher CRF to come out smaller at all. Rerun after replacing a clip: `node scripts/av1-clips.mjs`
// (`--force` redoes the ones already written). Needs ffmpeg with libsvtav1.
import { execFileSync } from 'node:child_process';
import { existsSync, statSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const media = join(dirname(fileURLToPath(import.meta.url)), '..', 'public', 'media');

/** Kept in step with the clips Home.astro shows. */
export const CLIPS = {
  'hero/free-flight-720': 50,
  'on-the-game-screen': 56,
  'free-flight': 50,
  'fly-on': 50,
  'follower': 50,
};

for (const [name, crf] of Object.entries(CLIPS)) {
  const src = join(media, `${name}.mp4`);
  const out = join(media, `${name}.av1.mp4`);
  if (existsSync(out) && !process.argv.includes('--force')) continue;
  execFileSync('ffmpeg', ['-y', '-v', 'error', '-i', src,
    '-c:v', 'libsvtav1', '-preset', '4', '-crf', String(crf), '-svtav1-params', 'tune=0', '-g', '240',
    '-pix_fmt', 'yuv420p', '-an', '-movflags', '+faststart', out], { stdio: 'inherit' });
  const kb = (f) => Math.round(statSync(f).size / 1024);
  console.log(`${name}: ${kb(src)} KB -> ${kb(out)} KB`);
}
