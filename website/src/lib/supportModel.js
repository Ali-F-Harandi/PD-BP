// The model "what works" answers from (support.js), made when the site is built: support/'s table (support.json),
// README's games table (compat.json) and docs/ROM_FEATURES.md in one, small enough to sit in the page.
import { gamesOf } from './gameRows.js';
import { compareVersions } from './beta.js';
import { rowsFor, shortVersion } from './romFeatures.js';
import { CODES, gameOfTitle, slugOf } from './support.js';

const LETTER = { yes: 'y', part: 'p', no: 'n', na: 'a' };

/** One letter for several versions of a game: the same everywhere, else partly with the versions that have it. */
function merged(list) {
  const real = list.filter(([c]) => c !== 'a');
  if (!real.length) return ['a'];
  if (real.every(([c]) => c === real[0][0])) return [real[0][0]];
  const has = real.filter(([c]) => c === 'y').map(([, v]) => v);
  return ['p', has.length ? [...new Set(has)] : null];
}

/**
 * Everything the page answers from, small enough to sit in it. [support]: support.json; [data]: compat.json with the
 * beta's games (beta.js' withBeta); [features] / [betaFeatures]: ROM_FEATURES.md parsed, the release's and the beta's;
 * [released] / [beta]: the newest release's and beta's versions, or null. What's newer than both isn't out; what only the
 * beta has says so, but for a device (or a system on it) that's only in the beta itself: its answers are the beta's.
 */
export function supportModel({ support, data, features, betaFeatures = null, released = null, beta = null }) {
  const inBeta = beta && beta.split('-')[0];
  // Where a version stands: 'y' out, 'b' in the beta, 'n' neither.
  const stands = (since) => (!since || !released || compareVersions(since, released) <= 0 ? 'y' : inBeta && compareVersions(since, inBeta) <= 0 ? 'b' : 'n');
  const devices = support.devices.filter((d) => stands(d.since) !== 'n').map((d) => ({
    id: d.id, name: d.name, says: d.says, download: d.download, guide: d.guide, preview: !!d.preview, note: d.note,
    beta: stands(d.since) === 'b',
    plays: Object.fromEntries(Object.entries(d.plays).map(([s, since]) => [s, stands(since)]).filter(([, o]) => o !== 'n')),
  }));
  const cell = (c, d, s) => {
    if (!c || c.state === 'no' || !d.plays[s]) return 'n';
    const o = stands(c.since);
    return o === 'y' || (o === 'b' && (d.beta || d.plays[s] === 'b')) ? (c.state === 'part' ? 'p' : 'y') : o;
  };
  const feats = support.features.map((f) => {
    const notes = {};
    const on = Object.fromEntries(f.systems.map((s) => [s, devices.map((d, i) => {
      const c = f.on[d.id]?.[s];
      const letter = cell(c, d, s);
      if (c?.note && letter !== 'n') notes[`${s}${i}`] = c.note;
      return letter;
    }).join('')]));
    return {
      id: f.id, group: f.group, label: f.label, says: f.says, manual: f.manual, on, ...(Object.keys(notes).length ? { notes } : {}),
      ...Object.fromEntries(['needs', 'tab', 'column', 'games', 'some', 'without', 'others'].filter((k) => k in f).map((k) => [k, f[k]])),
    };
  }).filter((f) => Object.values(f.on).some((l) => /[^n]/.test(l))); // a feature no version out has yet isn't news
  const index = Object.fromEntries(devices.map((d, i) => [d.id, i]));

  const list = gamesOf(data.matrix.rows);
  const names = new Set(list.map((g) => g.name));
  // The DS carts the computers' companion knows, by the games table's name.
  const ds = support.dsCompanion;
  const carts = {};
  for (const c of data.ds ?? []) (carts[CODES[c.code.slice(0, 3)]] ??= new Set()).add(c.code);
  const limits = {};
  for (const l of support.limits) {
    for (const entry of l.games) {
      const [title, version] = entry.split('|');
      const name = gameOfTitle(names, { title, hack: true });
      if (name) ((limits[name] ??= {})[l.state] ??= { devices: Object.keys(l.devices), entries: [] }).entries.push([title, version]);
    }
  }
  // Every build the ROM check tells apart, by the table's name: a limit on all of them is the game's, on some a note.
  const builds = {};
  const count = (title, version, code, hack) => {
    const name = gameOfTitle(names, { title, code, hack });
    if (name) (builds[name] ??= new Set()).add(`${title}|${version ?? ''}`);
  };
  for (const h of data.hacks) count(h.title, h.version, null, true);
  for (const g of data.gameBoy) count(g.title, g.version, null, false);
  for (const [, title] of Object.entries(data.titles)) count(title, null, null, false);

  const games = list.map((g) => {
    const rows = data.matrix.rows.filter((r) => r.game === g.game);
    const own = rowsFor(g.beta && betaFeatures ? betaFeatures : features, g.game);
    const mixed = {};
    const pack = (c, cells) => {
      const [letter, versions] = merged(cells);
      if (versions) mixed[c] = versions;
      return letter;
    };
    const out = {
      slug: slugOf(g.name), name: g.name, system: g.chip, official: g.official, beta: g.beta || undefined,
      tabs: data.matrix.columns.map((c, i) => pack(c, rows.map((r) => [LETTER[r.cells[i]], shortVersion(r.version)]))).join(''),
      cols: own.length ? features.columns.map((c) => pack(c, own.map((r) => [LETTER[r.cells[c]] ?? 'n', shortVersion(r.version)]))).join('') : '',
      mixed,
    };
    if (g.chip === 'ds') {
      const all = [...(carts[g.name] ?? [])];
      const read = all.filter((c) => ds.carts.includes(c));
      out.limit = { devices: ds.devices, state: !read.length ? 'none' : read.length < all.length ? 'langs' : 'all', langs: [...new Set(read.map((c) => ({ D: 'de', F: 'fr', S: 'es', I: 'it', J: 'ja', K: 'ko' })[c[3]] ?? 'en'))].sort((a, b) => (b === 'en') - (a === 'en')) };
      if (!g.official) out.limit.hack = true;
      // A hack they read for a part of what it has: its party, bag and battles, and what goes with them.
      const reads = ds.reads?.[g.name], from = reads && stands(reads.since);
      if (reads && from !== 'n') {
        // What a later release added: with the rest once it's out, `soon` while only a beta has it.
        const added = (state) => Object.entries(reads.later ?? {}).filter(([v]) => stands(v) === state).flatMap(([, ids]) => ids);
        const soon = added('b');
        out.limit = { devices: ds.devices, state: 'basic', has: [...reads.has, ...added('y'), ...soon], soon, without: reads.without, ...(from === 'b' && { beta: true }) };
      }
      if (out.limit.state === 'all') delete out.limit;
    }
    const mine = limits[g.name];
    if (mine) {
      const total = builds[g.name]?.size ?? 1;
      const hit = Object.entries(mine).map(([state, l]) => ({ state, ...l }));
      const limited = hit.reduce((n, l) => n + l.entries.length, 0);
      const worst = hit.find((l) => l.state === 'basic') ?? hit[0];
      out.limit = limited >= total
        ? { devices: worst.devices, state: worst.state }
        : { devices: worst.devices, state: 'versions', basic: hit.filter((l) => l.state === 'basic').flatMap((l) => l.entries.map(label)), unchecked: hit.filter((l) => l.state !== 'basic').flatMap((l) => l.entries.map(label)) };
    }
    return out;
  });
  for (const g of games) if (g.limit) g.limit.devices = g.limit.devices.filter((d) => d in index);
  return {
    systems: support.systems, devices, groups: support.groups, features: feats, games, keeps: ds.keeps, dsNote: ds.note,
    tabs: data.matrix.columns, columns: features.columns,
  };
}
const label = ([title, version]) => version ?? title.replace(/^Pokémon /, '');
