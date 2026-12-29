// What works where (src/lib/support.js, supportModel.js): the answers for a device and a game, over the real table and games.
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { gameOfTitle, answer, onDevice, ofDevice, plays, worksOn, slugOf } from '../src/lib/support.js';
import { supportModel } from '../src/lib/supportModel.js';
import { supportApi, ANSWERS, COMPANION } from '../src/lib/supportApi.js';
import { gamesOf } from '../src/lib/gameRows.js';
import { loadRomFeatures } from '../src/lib/romFeatures.js';

const read = (f) => JSON.parse(readFileSync(new URL(`../src/data/${f}`, import.meta.url), 'utf8'));
const data = read('compat.json'), support = read('support.json');
const features = loadRomFeatures();
const build = (o) => supportModel({ support, data, features, ...o });
// With nothing held back by a version, and as the site was while 1.7.2 was a beta.
const all = build({}), during = build({ released: '1.7.1', beta: '1.7.2-beta.4' });
const of = (m) => ({ d: (id) => m.devices.find((x) => x.id === id), g: (slug) => m.games.find((x) => x.slug === slug), f: (id) => m.features.find((x) => x.id === id) });
const ask = (m, feature, device, game) => answer(m, of(m).f(feature), of(m).d(device), { game: of(m).g(game) });

test('every build the ROM check knows is a game of the table', () => {
  const names = new Set(gamesOf(data.matrix.rows).map((g) => g.name));
  const hacks = [...data.hacks, ...data.dsHacks, ...data.tableHacks];
  const lost = [
    ...hacks.filter((h) => !gameOfTitle(names, { title: h.title, hack: true })),
    ...[...data.gameBoy, ...data.retail, ...data.ds].filter((g) => !gameOfTitle(names, g)),
  ].map((g) => g.title);
  assert.deepEqual([...new Set(lost)], [], "give these README's name in support.js' TITLE_OF");
  assert.equal(gameOfTitle(names, { title: 'Pokémon Feuerrote Edition', code: 'BPRD' }), 'FireRed');
  assert.equal(gameOfTitle(names, { title: "Pokémon + Nobunaga's Ambition", code: 'VPYJ' }), 'Conquest');
  assert.equal(gameOfTitle(names, { title: 'Pokémon Emerald (Randomized)', code: 'BPEE' }), 'FireRed / Emerald, randomized');
  assert.equal(gameOfTitle(names, { title: 'Pokémon Somebody\'s New Hack', code: 'BPRE', hack: true }), null);
});

test('every game has a page address of its own', () => {
  const slugs = all.games.map((g) => g.slug);
  assert.equal(new Set(slugs).size, slugs.length);
  assert.ok(slugs.every((s) => /^[a-z0-9-]+$/.test(s)), slugs.find((s) => !/^[a-z0-9-]+$/.test(s)));
  assert.equal(slugOf("Let's Go Pikachu / Eevee"), 'lets-go-pikachu-eevee');
});

test('an answer is the weakest of the device, the feature there and the game', () => {
  assert.equal(ask(all, 'party', 'windows', 'unbound').state, 'y');
  assert.deepEqual(ask(all, 'touch-controls', 'windows', 'emerald'), { state: 'n', why: 'device' });
  assert.deepEqual(ask(all, 'missions', 'android', 'emerald'), { state: 'n', why: 'game' });
  assert.equal(ask(all, 'missions', 'android', 'unbound').state, 'y');
  assert.equal(ask(all, 'ds-layout', 'android', 'emerald').state, 'a'); // a GBA game has no second screen
  assert.equal(ask(all, 'instant-text', 'android', 'radical-red').state, 'v'); // the manual names some hacks, not all
  // Only in the beta there, and nobody knows whether the game has it: not a promise.
  assert.equal(ask(during, 'follower', 'android', 'unbound').state, 'v');
  assert.deepEqual([ask(during, 'follower', 'windows', 'unbound').state, ask(during, 'follower', 'windows', 'unbound').beta], ['v', true]);
  // A console that doesn't play the system has nothing of it.
  assert.equal(plays(of(all).d('vita'), of(all).g('platinum')), 'no');
  assert.equal(ask(all, 'party', 'vita', 'platinum').state, 'n');
  assert.deepEqual(worksOn(all, of(all).f('hide-battle-menu'), { game: of(all).g('emerald') }).map((d) => d.id),
    ['android', 'linux-pc', 'linux-handheld', 'windows', 'mac', 'switch', '3ds']);
});

test("a game a device can't read keeps what needs no companion", () => {
  const { d, g } = of(all);
  assert.equal(plays(d('windows'), g('renegade-platinum')), 'none');
  assert.equal(plays(d('android'), g('renegade-platinum')), 'full');
  assert.deepEqual(ask(all, 'party', 'windows', 'renegade-platinum'), { state: 'n', why: 'limit' });
  assert.equal(ask(all, 'save-states', 'windows', 'renegade-platinum').state, 'y');
  assert.equal(ask(all, 'battle-buttons', 'windows', 'renegade-platinum').state, 'v'); // most DS hacks keep them
  // The original DS games in the languages the computers read.
  assert.deepEqual([plays(d('windows'), g('platinum')), g('platinum').limit.langs], ['langs', ['en', 'fr', 'it', 'es']]);
  assert.deepEqual([plays(d('windows'), g('black')), g('black').limit], ['full', undefined]); // all of them
  // A hack they read for a part of what it has; the handheld core has no PC and no FLY for it.
  assert.equal(plays(d('windows'), g('boundless-black-2')), 'basic');
  assert.deepEqual(['party', 'bag', 'hud', 'pc', 'dex', 'map', 'fly', 'boxes'].map((f) => ask(all, f, 'windows', 'boundless-black-2').state), ['y', 'y', 'y', 'y', 'y', 'y', 'y', 'n']);
  for (const f of ['pc', 'fly']) assert.deepEqual(ask(all, f, 'linux-handheld', 'boundless-black-2'), { state: 'n', why: 'limit' });
  assert.equal(ask(all, 'map', 'linux-handheld', 'boundless-black-2').state, 'y');
  // Its map and Pokédex came a release after the rest: not there in 1.7.2, in the beta of the next one, then there.
  const at = (o) => ['party', 'map', 'dex'].map((f) => ask(build(o), f, 'windows', 'boundless-black-2').state);
  assert.deepEqual(at({ released: '1.7.2' }), ['y', 'n', 'n']);
  assert.deepEqual(at({ released: '1.7.2', beta: '1.7.3-beta.1' }), ['y', 'b', 'b']);
  assert.deepEqual(at({ released: '1.7.3' }), ['y', 'y', 'y']);
  assert.deepEqual([ask(during, 'party', 'windows', 'boundless-black-2').state, ask(during, 'save-states', 'windows', 'boundless-black-2').state], ['b', 'y']);
  assert.equal(plays(of(build({ released: '1.7.1' })).d('windows'), of(build({ released: '1.7.1' })).g('boundless-black-2')), 'none');
  // Read by shape alone there: the party, the bag and battles.
  assert.equal(plays(d('3ds'), g('homestead')), 'basic');
  assert.deepEqual(['bag', 'map', 'expand'].map((f) => ask(all, f, '3ds', 'homestead').state), ['y', 'p', 'n']);
});

test("what's only in the beta says so, and a device only in the beta answers as the beta does", () => {
  const { d, g } = of(during);
  assert.equal(ask(during, 'last-ball', 'windows', 'emerald').state, 'b');
  assert.equal(ask(all, 'last-ball', 'windows', 'emerald').state, 'y');
  assert.equal(d('mac').beta, true);
  assert.equal(ask(during, 'last-ball', 'mac', 'emerald').state, 'y');
  assert.equal(d('windows').plays['3ds'], 'b'); // 3DS games reached computers in 1.7.2
  assert.equal(ask(during, 'party', 'windows', 'x-y').state, 'y');
  // Before it, with no beta out: no Mac, and no feature nobody has.
  const before = build({ released: '1.7.1' });
  assert.equal(of(before).d('mac'), undefined);
  assert.equal(ask(before, 'last-ball', 'windows', 'emerald').state, 'n');
  assert.ok(onDevice(during, d('windows'), g('emerald')).b.some(([f]) => f.id === 'last-ball'));
});

test('the lists leave nothing out and say where the rest is', () => {
  for (const d of all.devices) {
    const { has, lacks } = ofDevice(all, d);
    for (const [f, devices] of lacks) assert.ok(devices.length && !devices.includes(d), `${f.id} on ${d.id}`);
    for (const g of all.games.filter((x) => d.plays[x.system])) {
      const sorted = onDevice(all, d, g);
      const n = Object.values(sorted).reduce((a, l) => a + l.length, 0);
      assert.equal(n, all.features.filter((f) => answer(all, f, d, { game: g }).state !== 'a').length, `${g.slug} on ${d.id}`);
      for (const [f, , others] of sorted.device) assert.ok(others.length, `${f.id}, ${g.slug} on ${d.id}`);
    }
    assert.ok(has.length > 30, d.id);
  }
});

test('a game blocked at its maker\'s request is nowhere in it', () => {
  const doc = readFileSync(new URL('../../docs/ROM_FEATURES.md', import.meta.url), 'utf8');
  const blocked = [...doc.matchAll(/^\|\s*([^|]+?)\s*\(blocked/gm)].map((m) => m[1]);
  assert.ok(blocked.length);
  for (const name of blocked) assert.ok(!JSON.stringify(all).includes(name), 'a blocked game is on the page');
});

test('the API has an answer per feature for every game on every device that plays it', () => {
  const api = supportApi(during, { site: 'https://pokedaisy.com', released: '1.7.1', beta: '1.7.2-beta.4' });
  const at = (id) => api.features.findIndex((f) => f.id === id);
  const on = (game, device) => api.games.find((g) => g.id === game).on[device];
  for (const g of api.games) {
    for (const [device, a] of Object.entries(g.on)) {
      assert.equal(a.features.length, api.features.length, `${g.id} on ${device}`);
      assert.ok([...a.features].every((c) => c in ANSWERS) && a.companion in COMPANION, `${g.id} on ${device}`);
    }
  }
  assert.equal(on('unbound', 'windows').features[at('party')], 'y');
  assert.equal(on('emerald', 'windows').features[at('hide-battle-menu')], 'n');
  assert.equal(on('emerald', 'android').features[at('missions')], 'g');
  assert.deepEqual([on('renegade-platinum', 'windows').companion, on('renegade-platinum', 'windows').features[at('party')]], ['none', 'c']);
  assert.equal(on('platinum', 'vita'), undefined);
  assert.equal(api.devices.find((d) => d.id === 'windows').url, 'https://pokedaisy.com/compatibility/?on=windows');
  assert.ok(!/ghost gr[ae]y|recharged/i.test(JSON.stringify(api))); // never a game blocked at its maker's request
});

test("the app's own table (INFO's WHAT WORKS HERE) gives the website's answers", () => {
  const gen = readFileSync(new URL('../../shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/SupportGen.kt', import.meta.url), 'utf8');
  const features = [...gen.matchAll(/SupportFeature\("([\w-]+)", tk\(".*?"\), "(\w{4})", "(\w{4})"/g)].map(([, id, android, ios]) => ({ id, android, ios }));
  const games = new Map([...gen.matchAll(/SupportGame\("((?:[^"\\]|\\.)+)", (\d), "(\w+)"\)/g)].map(([, name, system, has]) => [name, { system: +system, has }]));
  assert.deepEqual([...games.keys()].sort(), all.games.map((g) => g.name).sort());
  // The app's: the device's letter with the game's, as Support.kt's whatWorks puts them together.
  const app = (here, has) => (here === 'a' || has === 'a' ? 'a' : here === 'n' || has === 'n' ? 'n' : has === 'v' ? 'v' : here === 'p' || 'pm'.includes(has) ? 'p' : 'y');
  for (const g of all.games) {
    const { system, has } = games.get(g.name);
    for (const id of ['android', 'ios']) {
      const d = all.devices.find((x) => x.id === id);
      if (!d.plays[g.system]) continue;
      for (const f of all.features) {
        const i = features.findIndex((x) => x.id === f.id);
        assert.equal(app(features[i][id][system], has[i]), answer(all, f, d, { game: g }).state, `${g.name}, ${id}: ${f.id}`);
      }
    }
  }
});
