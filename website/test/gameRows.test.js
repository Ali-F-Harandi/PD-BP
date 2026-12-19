// The games table's rows told apart by system and by official game / ROM hack (src/lib/gameRows.js).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { OFFICIAL, classify, gamesOf } from '../src/lib/gameRows.js';

const data = JSON.parse(readFileSync(new URL('../src/data/compat.json', import.meta.url), 'utf8'));
const games = gamesOf(data.matrix.rows);

test('a README name becomes name, system and note', () => {
  assert.deepEqual(classify('Red / Blue (GB)'), { name: 'Red / Blue', system: 'GB', chip: 'gb', note: null, official: true });
  assert.deepEqual(classify('Crystal Clear (GBC)'), { name: 'Crystal Clear', system: 'GBC', chip: 'gb', note: null, official: false });
  assert.deepEqual(classify('X / Y (3DS, Android + computers)'), { name: 'X / Y', system: '3DS', chip: '3ds', note: 'Android + computers', official: true });
  assert.deepEqual(classify('Green (Translated) (GB)').name, 'Green (Translated)');
  // A bracket that isn't a system stays in the name, and the game is a GBA one.
  assert.deepEqual(classify('Hasep (Heart and Soul fork)'), { name: 'Hasep (Heart and Soul fork)', system: 'GBA', chip: 'gba', note: null, official: false });
  assert.equal(classify('Mystery Dungeon: Red Rescue Team').official, true);
  assert.equal(classify('Unbound').official, false);
});

test('every official name is still in the table', () => {
  const names = new Set(games.map((g) => g.name));
  assert.deepEqual(OFFICIAL.filter((n) => !names.has(n)), []);
});

test('every row lands on a system chip, and no name keeps a system bracket', () => {
  for (const g of games) {
    assert.ok(['gb', 'gba', 'ds', '3ds'].includes(g.chip), g.game);
    assert.ok(!/\((GB|GBC|DS|3DS)[,)]/.test(g.name), g.name);
  }
});

test('a game with several rows is one entry with every version', () => {
  const unbound = games.filter((g) => g.name === 'Unbound');
  assert.equal(unbound.length, 1);
  assert.equal(unbound[0].versions.length, data.matrix.rows.filter((r) => r.game === 'Unbound').length);
});

test('hack links are https pages, never for an official game', () => {
  const links = JSON.parse(readFileSync(new URL('../src/data/hack-links.json', import.meta.url), 'utf8'));
  for (const [name, url] of Object.entries(links)) {
    assert.match(url, /^https:\/\/[^\s]+$/, name);
    assert.equal(classify(name).official, false, name);
  }
});
