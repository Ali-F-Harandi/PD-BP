// The "what works" model the pages are built with (src/lib/supportModel.js): the newest release's games and features, the
// newest beta's on top. Build time only.
import release from '../data/compat.json';
import support from '../data/support.json';
import { getReleases, rawReleases } from './releases.js';
import { getBeta } from './betaRelease.js';
import { pickBeta, withBeta } from './beta.js';
import { loadRomFeatures } from './romFeatures.js';
import { supportModel } from './supportModel.js';

/** The newest release's and beta's versions; the list's newest beta, also when its games can't be read here (betaRelease.js). */
export async function getVersions() {
  return {
    released: (await getReleases())[0]?.version ?? null,
    beta: pickBeta(rawReleases(''))?.tag_name.replace(/^v/, '') ?? null,
  };
}

let model;
export function getSupport() {
  model ??= (async () => {
    const [versions, beta] = await Promise.all([getVersions(), getBeta()]);
    return supportModel({
      support, data: withBeta(release, beta?.add), features: loadRomFeatures(), betaFeatures: beta?.features, ...versions,
    });
  })();
  return model;
}
