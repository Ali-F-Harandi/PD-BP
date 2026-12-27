// The updates list (src/lib/updates.js) as a file in the downloads bucket, http://dl.pokedaisy.com/updates.txt: the 3DS reads it
// there, since it can't open the site's https. The other builds read the site's own (/api/releases/v1/updates.txt). What it says
// is only an offer: a build installs nothing the release's signed list doesn't hold.
//   node scripts/updates-list.mjs            # prints it
//   node scripts/updates-list.mjs --upload   # scripts/ci/publish.sh, after the site is deployed
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { updatesList } from '../src/lib/updates.js';

const list = updatesList();
if (!process.argv.includes('--upload')) {
  process.stdout.write(list);
} else {
  const dir = mkdtempSync(join(tmpdir(), 'pokedaisy-updates-'));
  try {
    writeFileSync(join(dir, 'updates.txt'), list);
    execFileSync('npx', ['--yes', 'wrangler', 'r2', 'object', 'put', 'pokedaisy-downloads/updates.txt', '--remote',
      '--file', join(dir, 'updates.txt'), '--content-type', 'text/plain; charset=utf-8', '--cache-control', 'public, max-age=300'],
    { stdio: 'inherit' });
  } finally {
    rmSync(dir, { recursive: true });
  }
}
