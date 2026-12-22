// The public board (src/lib/board.js): where entries go on /known-issues/ and /roadmap/, from the fixture that covers
// every column and type (test/fixtures/make-board.mjs), from boards without page / column (the hub before them), and
// what's drawn of them.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  normalizeBoard, knownIssues, roadmap, nextVersion, matchIssues, boardSignature, knownIssuesHtml, roadmapHtml, say, BOARD_TEXT, taggedIssues, issuesFor,
} from '../src/lib/board.js';
import { keysIn } from '../scripts/i18n-keys.mjs';
import { NOW } from './fixtures/make-board.mjs';

const fixture = JSON.parse(readFileSync(new URL('./fixtures/board.json', import.meta.url), 'utf8'));
const board = normalizeBoard(fixture);
const titles = (list) => list.map((e) => e.title);

test('the fixture is a board with every type and column', () => {
  assert.equal(board.entries.length, 19);
  assert.deepEqual(new Set(board.entries.map((e) => e.type)), new Set(['bug', 'feature', 'game', 'request', 'question', 'other']));
  assert.deepEqual(new Set(board.entries.map((e) => e.column)), new Set(['open', 'planned', 'in_progress', 'coming', 'released', 'wont_do']));
  assert.equal(board.versions[0].name, '1.7.0');
});

test('known issues: open bugs by the version they were seen in, newest first, others last', () => {
  const k = knownIssues(board, NOW);
  assert.deepEqual(k.groups.map((g) => g.version), ['1.7.0-beta.1', '1.6.2', null]);
  assert.deepEqual(titles(k.groups[0].entries), ['Black screen after loading a save state in a DS game', 'The HUD minimap shows the wrong floor in some caves']);
  assert.deepEqual(titles(k.groups[1].entries), ['Touch controls stay hidden after a controller disconnects', 'Sound crackles at 4x fast forward on the Retroid Pocket 5']);
  assert.equal(k.count, 6);
  // Fixed in the last 60 days only, won't-do never.
  assert.deepEqual(titles(k.fixed), ['The app closes when rotating the phone in a game']);
  const all = JSON.stringify(k);
  assert.ok(!all.includes('Emulator speed'));
  assert.ok(!all.includes('Wrong money'));
});

test('roadmap: columns, the next version, the most requested', () => {
  const r = roadmap(board, NOW);
  assert.equal(r.next, '1.7.0');
  assert.deepEqual(titles(r.requested), ['Pokemon Starfall Crystal (v1.2)', 'A save state preview on the library cards', 'More colour themes for the companion']);
  assert.deepEqual(titles(r.planned), ['Cloud sync for save states']);
  assert.deepEqual(titles(r.inProgress), ['Pokemon Moonlit Ruby (v3.0)']);
  assert.deepEqual(titles(r.coming), ['Rebind hotkeys from the companion screen']);
  assert.deepEqual(titles(r.shipped), ['A Korean translation of the app']);
  assert.deepEqual(titles(r.wontDo), ['Online battles with strangers']);
  // A question has no page: on neither.
  assert.ok(!JSON.stringify([r, knownIssues(board, NOW)]).includes('Does it run on a phone'));
  assert.equal(roadmap(board, NOW, 2).requested.length, 2);
});

test('shipped and recently fixed age out after 60 days', () => {
  const later = NOW + 61 * 864e5;
  assert.deepEqual(knownIssues(board, later).fixed, []);
  assert.deepEqual(roadmap(board, later).shipped, []);
});

test('page and column are taken as given, never re-derived from status', () => {
  const b = normalizeBoard({ entries: [{ id: 1, type: 'bug', title: 'A bug on the roadmap', status: 'open', page: 'roadmap', column: 'planned' }] });
  assert.equal(b.entries[0].page, 'roadmap');
  assert.equal(b.entries[0].column, 'planned');
  const hidden = normalizeBoard({ entries: [{ id: 2, type: 'bug', title: 'Nowhere', page: null, column: 'open' }] });
  assert.equal(hidden.entries[0].page, null);
});

test('a board without page, column or versions falls back by type', () => {
  const b = normalizeBoard({
    v: 1, entries: [
      { id: 'a', type: 'bug', title: 'Old bug', status: 'open', people: 2 },
      { id: 'b', type: 'feature', title: 'Old idea', status: 'planned', people: 5 },
      { id: 'c', type: 'game', title: 'Old game', status: 'open', people: 9 },
      { id: 'd', type: 'request', title: 'Old ask', status: 'in_progress', people: 1 },
      { id: 'e', type: 'question', title: 'Old question', people: 3 },
      { id: 'f', type: 'bug', title: 'Old fixed', status: 'fixed', closedAt: NOW - 864e5, fixedIn: { name: '1.6.2', released: true } },
      { id: 'g', type: 'feature', title: 'Old soon', status: 'fixed', fixedIn: { name: '1.7.0', released: false } },
    ],
  });
  const place = Object.fromEntries(b.entries.map((e) => [e.id, `${e.page}/${e.column}`]));
  assert.deepEqual(place, {
    a: 'known_issues/open', b: 'roadmap/planned', c: 'roadmap/open', d: 'roadmap/in_progress', e: 'null/open',
    f: 'known_issues/released', g: 'roadmap/coming',
  });
  assert.deepEqual(b.versions, []);
  assert.equal(nextVersion(b), '1.7.0');
});

test('anything else is no board, or an empty one', () => {
  for (const bad of [null, 'x', {}, { error: 'not_found' }, { entries: 'no' }]) assert.equal(normalizeBoard(bad), null);
  const live = normalizeBoard({ v: 1, project: { id: 'pokedaisy', name: 'PokeDaisy' }, generatedAt: 1, entries: [] });
  assert.deepEqual(knownIssues(live).groups, []);
  assert.deepEqual(knownIssues(null).groups, []);
  assert.deepEqual(roadmap(null).planned, []);
  // Junk entries are dropped, odd fields cleaned.
  const odd = normalizeBoard({ entries: [null, { id: 1 }, { id: 2, title: 'T', type: 'weird', people: 'lots', discussUrl: 'javascript:alert(1)', column: 'nope' }] });
  assert.equal(odd.entries.length, 1);
  assert.equal(odd.entries[0].type, 'other');
  assert.equal(odd.entries[0].people, 0);
  assert.equal(odd.entries[0].discussUrl, null);
});

test('the signature changes with what the page shows, not with when it was made', () => {
  const again = normalizeBoard({ ...fixture, generatedAt: NOW + 1 });
  assert.equal(boardSignature(again), boardSignature(board));
  const changed = normalizeBoard({ ...fixture, entries: fixture.entries.slice(1) });
  assert.notEqual(boardSignature(changed), boardSignature(board));
});

test('a bug report finds the known issues it may be about', () => {
  assert.deepEqual(titles(matchIssues(board, 'After I load a save state the screen goes black')), ['Black screen after loading a save state in a DS game']);
  assert.deepEqual(titles(matchIssues(board, 'touch controls are hidden')), ['Touch controls stay hidden after a controller disconnects']);
  assert.deepEqual(matchIssues(board, 'the game is great'), []);
  assert.deepEqual(matchIssues(board, ''), []);
  // Fixed ones aren't offered.
  assert.deepEqual(matchIssues(board, 'closes when rotating the phone'), []);
});

test('the pages draw their entries, escaped, in the page\'s words', () => {
  const t = { 'Fix coming in {version}': 'Correctif dans la {version}', 'Workaround:': 'Astuce :' };
  const html = knownIssuesHtml(board, t, { now: NOW, links: { feedback: '/feedback/#bug' } });
  assert.ok(html.includes('Correctif dans la 1.7.0'));
  assert.ok(html.includes('<strong>Astuce :</strong> Set TOUCH CONTROLS'));
  assert.ok(html.includes('href="https://discord.gg/example"'));
  assert.ok(html.includes('14 players'));
  assert.ok(html.includes('Recently fixed') && html.includes('Fixed in 1.6.2.2'));
  const road = roadmapHtml(board, {}, { now: NOW });
  assert.ok(road.includes('COMING IN 1.7.0') && road.includes('Most requested') && road.includes('<details class="b-wont">'));
  assert.ok(road.includes('b-type b-game'));
  const evil = normalizeBoard({ entries: [{ id: '"><x', type: 'bug', title: '<img src=x onerror=alert(1)>', note: '<script>', page: 'known_issues', column: 'open' }] });
  const out = knownIssuesHtml(evil, {});
  assert.ok(!out.includes('<img') && !out.includes('<script') && !out.includes('"><x'));
});

test('empty boards say so, with a way to report', () => {
  assert.ok(knownIssuesHtml(null, {}, { links: { feedback: '/feedback/#bug' } }).includes('No known issues right now.'));
  assert.ok(knownIssuesHtml(null, {}, { links: { feedback: '/feedback/#bug' } }).includes('href="/feedback/#bug"'));
  assert.ok(roadmapHtml(normalizeBoard({ entries: [] }), {}).includes('Nothing on the roadmap yet.'));
});

test('every text the board draws is in BOARD_TEXT, so the pages translate it', () => {
  const src = readFileSync(new URL('../src/lib/board.js', import.meta.url), 'utf8');
  const used = [...src.matchAll(/say\(t, '([^']+)'/g), ...src.matchAll(/say\(t, "([^"]+)"/g)].map((m) => m[1]);
  for (const k of used) assert.ok(BOARD_TEXT.includes(k), k);
  for (const k of ['BUG', 'FEATURE', 'GAME', 'REQUEST', 'QUESTION', 'OTHER']) assert.ok(BOARD_TEXT.includes(k), k);
  assert.ok(keysIn(src).length >= BOARD_TEXT.length);
  assert.equal(say({ '{n} players': '{n} joueurs' }, '{n} players', { n: 3 }), '3 joueurs');
});

test('the What works page marks the open issues that say what they are about', () => {
  const issues = taggedIssues(board);
  assert.equal(issues.length, 4); // the fixed one says what it was about too, and is gone
  const ask = (at) => issuesFor(issues, at).map((i) => i.title.split(' ').slice(0, 2).join(' '));
  const at = { feature: 'save-states', device: 'windows', game: 'platinum', system: 'ds' };
  assert.deepEqual(ask(at), ['Black screen']);
  assert.deepEqual(ask({ ...at, device: 'android' }), []);
  assert.deepEqual(ask({ ...at, game: 'emerald', system: 'gba' }), []); // only in DS games
  assert.deepEqual(ask({ feature: 'save-states', device: 'windows', game: null }), ['Black screen']);
  // One game's: on that game, on every device; never on a device with no game picked.
  assert.deepEqual(ask({ feature: 'hud', device: 'android', game: 'unbound' }), ['The HUD']);
  assert.deepEqual(ask({ feature: 'hud', device: 'android', game: null }), []);
  // About a device as a whole; an id that isn't one is dropped.
  assert.deepEqual(ask({ feature: null, device: 'android', game: null }), ['Library covers']);
  assert.deepEqual(issues.find((i) => i.title.startsWith('Library')).about.devices, ['android']);
  assert.equal(normalizeBoard({ entries: [{ id: 1, title: 'x', about: 'windows' }] }).entries[0].about, null);
});
