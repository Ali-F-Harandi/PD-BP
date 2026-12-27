// The updater's short list for the computers, the 3DS and the iPhone (/api/releases/v1/updates.txt, read by 3ds/core/pd_update.c
// and the iOS app): a line for each platform's newest file, "<stable|beta> <platform> <version> <size> <file>". The full list
// (releases.json) is a quarter of a megabyte, too much to read at every start on a handheld. A file's link is
// /dl/v<version>/<file>, the download counter. Android reads releases.json itself.
import data from '../data/releases.json' with { type: 'json' };
import files from '../data/release-files.json' with { type: 'json' };

/** Which file is a platform's own program (scripts/sign_update.py's UPDATES names the ones installed in place). */
export const UPDATE_FILES = {
  'linux-x86_64': /^pokedaisy-linux-x86_64\.zip$/,
  'linux-aarch64': /^pokedaisy-linux-aarch64\.zip$/,
  portmaster: /^pokedaisy-portmaster-aarch64\.zip$/,
  windows: /^PokeDaisy-.*-windows-x86_64\.zip$/,
  macos: /^PokeDaisy-.*-macos\.zip$/,
  '3dsx': /^pokedaisy\.3dsx$/,
  cia: /^pokedaisy\.cia$/,
  ios: /^PokeDaisy\.ipa$/,
};

const split = (v) => {
  const [core, ...pre] = v.replace(/^v/, '').split('-');
  return { core: core.split('.').map(Number), pre: pre.length ? pre.join('-').split('.') : [] };
};

/** AppUpdater.compareVersions' order: 1.7.3-beta.2 < 1.7.3-rc.1 < 1.7.3 < 1.7.3.1. */
export function compareVersions(a, b) {
  const x = split(a), y = split(b);
  for (let i = 0; i < Math.max(x.core.length, y.core.length); i++) {
    const d = (x.core[i] ?? 0) - (y.core[i] ?? 0);
    if (d) return d;
  }
  if (!x.pre.length || !y.pre.length) return Math.min(y.pre.length, 1) - Math.min(x.pre.length, 1);
  for (let i = 0; i < Math.max(x.pre.length, y.pre.length); i++) {
    const p = x.pre[i], q = y.pre[i];
    if (p === undefined) return -1;
    if (q === undefined) return 1;
    const pn = /^\d+$/.test(p), qn = /^\d+$/.test(q);
    const d = pn && qn ? p - q : pn ? -1 : qn ? 1 : p < q ? -1 : p > q ? 1 : 0;
    if (d) return d;
  }
  return 0;
}

/** The list's text. A release is there under its own files only: a hotfix for one platform is that platform's newest. */
export function updatesList(releases = data.releases, filesOf = (tag) => files.releases[tag] ?? []) {
  const lines = [];
  for (const [platform, name] of Object.entries(UPDATE_FILES)) {
    for (const channel of ['stable', 'beta']) {
      let best = null;
      for (const r of releases) {
        if (!!r.prerelease !== (channel === 'beta')) continue;
        const f = filesOf(r.tag).find((x) => name.test(x.name));
        if (f && (!best || compareVersions(r.tag, best.tag) > 0)) best = { tag: r.tag, ...f };
      }
      if (best) lines.push(`${channel} ${platform} ${best.tag.replace(/^v/, '')} ${best.size} ${best.name}`);
    }
  }
  return `${lines.join('\n')}\n`;
}
