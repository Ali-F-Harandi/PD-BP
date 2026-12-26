// What works where: the answer for a device and a game, from support/'s table (src/data/support.json, written and checked
// against the app's code by scripts/gen_support.py), README's games table (compat.json) and docs/ROM_FEATURES.md. An answer is the
// weakest of three things: the device plays the game's system, the feature is built there, the game has it.
//
// supportModel.js makes a small model of all that when the site is built; these read it, in the browser too. Pure functions.

export const slugOf = (name) => name.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/&/g, 'and')
  .replace(/['’!]/g, '').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');

/** README's names for what the ROM check calls otherwise ("Pokémon " and a version's bracket already dropped). */
const TITLE_OF = {
  'Heart & Soul': 'Heart and Soul', 'Heart & Soul (Deutsch)': 'Heart and Soul', Hasep: 'Hasep (Heart and Soul fork)',
  'Red (Gen II Graphics)': 'Red Gen II Graphics', 'Yellow (Gen II Graphics)': 'Yellow Gen II Graphics',
  'Green (Translated)': 'Green (Translated)', 'Quetzal (Deutsch v0.17)': 'Quetzal', 'SoulGold (Deutsch Alpha 1)': 'SoulGold',
  'Emerald Rogue (Vanilla)': 'Emerald Rogue', 'Generation 3 Evolved (v1.0.0)': 'Generation 3 Evolved',
  'Heart and Soul Legends (M8.1b)': 'Heart and Soul Legends', 'Heart and Soul Legends (M9.17f)': 'Heart and Soul Legends',
  'Ash Gray Fork Bug Fix': 'Ash Gray', 'Team Rocket Edition 2026 (ES)': 'Team Rocket Dragonsden',
  'Team Rocket Edition: Dragonsden Version': 'Team Rocket Dragonsden',
  'Mystery Dungeon: Explorers of Darkness': 'Mystery Dungeon: Explorers of Time / Darkness',
  PureRed: 'PureRed / PureBlue / PureGreen', PureBlue: 'PureRed / PureBlue / PureGreen', PureGreen: 'PureRed / PureBlue / PureGreen',
};
// The official games' titles in their own languages, by what tells them apart.
export const CODES = {
  BPR: 'FireRed', BPG: 'LeafGreen', BPE: 'Emerald', AXV: 'Ruby', AXP: 'Sapphire', ADA: 'Diamond / Pearl', APA: 'Diamond / Pearl', CPU: 'Platinum',
  IPK: 'HeartGold', IPG: 'SoulSilver', IRB: 'Black', IRA: 'White', IRE: 'Black 2', IRD: 'White 2', VPY: 'Conquest',
};
const GB_TITLES = [
  ['Yellow', ['Yellow', 'Gelbe Edition', 'Version Jaune', 'Versione Gialla', 'Edición Amarilla']],
  ['Red / Blue', ['Red', 'Blue', 'Rote Edition', 'Blaue Edition', 'Version Rouge', 'Version Bleue', 'Versione Rossa', 'Versione Blu', 'Edición Roja', 'Edición Azul']],
  ['Gold / Silver', ['Gold', 'Silver', 'Goldene Edition', 'Silberne Edition', 'Version Or', 'Version Argent', 'Versione Oro', 'Versione Argento', 'Edición Oro', 'Edición Plata']],
  ['Crystal', ['Crystal', 'Kristall', 'Version Cristal', 'Versione Cristallo', 'Edición Cristal']],
];

/**
 * The games table's name for a ROM the check knows: its title ("Pokémon Unbound"), and for an official GBA or DS cart its
 * game code, since its title is in its own language. [names]: the table's names, classify()'d. Null when it's none of them.
 */
export function gameOfTitle(names, { title, code, hack }) {
  const t = String(title ?? '').replace(/^Pokémon /, '');
  if (/\(Randomized\)$/.test(t)) return 'FireRed / Emerald, randomized';
  const own = TITLE_OF[t] ?? t;
  if (names.has(own)) return own;
  const pair = [...names].find((n) => n.includes(' / ') && n.split(' / ').some((p) => p === own));
  if (pair) return pair;
  // "Let's Go Pikachu (Translation Only)" is the table's "Let's Go Pikachu / Eevee".
  if (/^Let's Go /.test(own)) return [...names].find((n) => n.startsWith("Let's Go ")) ?? null;
  const gb = GB_TITLES.find(([, list]) => list.includes(t));
  if (gb) return gb[0];
  return (!hack && CODES[String(code ?? '').slice(0, 3)]) || null;
}

/** What [f] needs of a game, for one the companion reads there: [letter, the versions that have it]. */
function inGame(model, f, g) {
  if (f.needs) return ['y'];
  const name = f.tab ?? f.column;
  if (name) return [(f.tab ? g.tabs[model.tabs.indexOf(name)] : g.cols[model.columns.indexOf(name)]) ?? 'n', g.mixed[name]];
  if (f.games?.includes(g.name)) return ['y'];
  if (f.some?.includes(g.name)) return ['p'];
  if (f.without?.includes(g.name)) return ['n'];
  return [{ varies: 'v', yes: 'y', no: 'n' }[f.others]];
}
/** What a game read with no table of its own still has there (support/platforms.toml's "basic"): the map's places only. */
const BASIC = { party: 'y', bag: 'y', 'battle-info': 'y', map: 'p' };

/**
 * [f] on device [d], for [game] or for a system's games in general: { state: one of y works, p partly, b only in the beta,
 * v depends on the version or the game (the manual says), n not there, a doesn't apply to this kind of game;
 * beta: a v that's only in the beta there; why: 'device' | 'game' | 'limit' (the device reads this game without that); note; versions: the ones that have it }.
 */
export function answer(model, f, d, { game, system }) {
  const s = game ? game.system : system;
  if (!f.on[s]) return { state: 'a' };
  const [has, versions] = game ? inGame(model, f, game) : ['y'];
  if (has === 'a') return { state: 'a' };
  const i = model.devices.indexOf(d);
  const on = f.on[s][i];
  if (on === 'n') return { state: 'n', why: 'device' };
  if (has === 'n') return { state: 'n', why: 'game' };
  const note = f.notes?.[`${s}${i}`];
  const limit = f.needs !== 'nothing' && game?.limit?.devices.includes(d.id) ? game.limit.state : null;
  if (limit === 'none' || limit === 'unchecked') {
    return limit === 'none' && game.limit.hack && model.keeps.includes(f.id) ? { state: 'v', note } : { state: 'n', why: 'limit' };
  }
  if (limit === 'basic' && game.limit.has) {
    const { has: read, soon, without, beta } = game.limit;
    if (!read.includes(f.id) || without[d.id]?.includes(f.id)) return { state: 'n', why: 'limit' };
    // Read only since the beta: what every hack keeps was there before.
    if ((beta || soon.includes(f.id)) && !d.beta && !model.keeps.includes(f.id) && has !== 'v') return { state: 'b', note };
  } else if (limit === 'basic') return BASIC[f.id] ? { state: BASIC[f.id], why: 'limit', note } : { state: 'n', why: 'limit' };
  // A game that may not have it: that first, else a device with it in the beta would promise what the others don't.
  if (has === 'v') return { state: 'v', note, ...(on === 'b' && { beta: true }) };
  if (on === 'b') return { state: 'b', note };
  if (on === 'p' || has === 'p') return { state: 'p', note, versions };
  return { state: 'y', note };
}

/** The devices [f] works on now, at least partly, for a game or a system's games. */
export const worksOn = (model, f, where) => model.devices.filter((d) => /[ypv]/.test(answer(model, f, d, where).state));

/** How a game plays on a device: 'no' (its system doesn't run there), 'full', or the limit: 'none', 'unchecked',
 * 'basic', 'langs' (only some languages have the companion), 'versions' (some versions are limited). */
export function plays(d, g) {
  if (!d.plays[g.system]) return 'no';
  return g.limit?.devices.includes(d.id) ? g.limit.state : 'full';
}

/**
 * A game on a device, its features by how they stand: { y, p, b, v: [[feature, answer]], device: what this device lacks
 * and others have there ([feature, answer, devices]), limit: what its companion would need to read the game for, game:
 * what the game has on no device }. What doesn't apply to this kind of game is left out.
 */
export function onDevice(model, d, game) {
  const out = { y: [], p: [], b: [], v: [], device: [], limit: [], game: [] };
  for (const f of model.features) {
    const a = answer(model, f, d, { game });
    if (a.state === 'a') continue;
    if (a.state !== 'n') { out[a.state].push([f, a]); continue; }
    if (a.why === 'limit') { out.limit.push([f, a]); continue; }
    const others = a.why === 'device' ? worksOn(model, f, { game }) : [];
    (others.length ? out.device : out.game).push([f, a, others]);
  }
  return out;
}

/** A device with no game picked: [feature, the systems it works on there, its state, note], and what it lacks: [feature, devices]. */
export function ofDevice(model, d) {
  const has = [], lacks = [];
  for (const f of model.features) {
    const mine = Object.keys(f.on).filter((s) => d.plays[s]);
    if (!mine.length) continue;
    const cells = mine.map((s) => [s, answer(model, f, d, { system: s })]);
    const on = cells.filter(([, a]) => /[yp]/.test(a.state));
    const beta = cells.filter(([, a]) => a.state === 'b');
    if (!on.length && !beta.length) {
      lacks.push([f, model.devices.filter((o) => mine.some((s) => /[yp]/.test(answer(model, f, o, { system: s }).state)))]);
      continue;
    }
    const from = on.length ? on : beta;
    has.push([f, from.length < mine.length ? from.map(([s]) => s) : null, on.length ? (on.every(([, a]) => a.state === 'p') ? 'p' : 'y') : 'b', from.find(([, a]) => a.note)?.[1].note]);
  }
  return { has, lacks };
}

/** [model] with its words in [tr]'s language (the manual's links and the games' names stay). */
export function inLanguage(model, tr) {
  const say = (o, ...keys) => ({ ...o, ...Object.fromEntries(keys.filter((k) => o[k]).map((k) => [k, tr(o[k])])) });
  return {
    ...model, dsNote: tr(model.dsNote), systems: model.systems.map((s) => say(s, 'name')), groups: model.groups.map((g) => say(g, 'name')),
    devices: model.devices.map((d) => say(d, 'name', 'says', 'note')),
    features: model.features.map((f) => ({ ...say(f, 'label', 'says'), ...(f.notes ? { notes: Object.fromEntries(Object.entries(f.notes).map(([k, n]) => [k, tr(n)])) } : {}) })),
  };
}
