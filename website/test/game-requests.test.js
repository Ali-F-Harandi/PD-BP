// The game requests page (/game-requests/): the vote function's pure parts (functions/game-requests.js: the body, the
// stored keys, one vote per device, a few per address, the hourly limit, undo, what the list serves and what the owner's
// script may set), the page's (src/lib/gameRequests.js: platforms summed, supported / kit / beta / planned, blocked
// games, name matching), and that firebase.json and firestore.rules route and close what the function uses.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  PLATFORMS, ADMIN_PLATFORMS, PER_IP_PER_GAME, PER_HOUR, IP_DAYS, parseVote, deviceKey, ipKey, voteDocs, hourWindow,
  decideVote, voteAnswer, voteOriginAllowed, countsOf, publicGame, publicList, adminFields, ipCutoff, takesVotes,
} from '../functions/game-requests.js';
import {
  PLATFORMS as PAGE_PLATFORMS, GAME_REQUESTS_TEXT, normalizeList, normalizeName, slugOf, supportedTitles, statusOf, splitList,
  listHtml, rowHtml, voteMessage, blockedTitles, isBlocked, matchTitle, matchKit,
} from '../src/lib/gameRequests.js';
import { cleanEvent } from '../src/lib/analytics.js';

const HOUR = 3600_000;
const DEVICE = '0f8b5c1e-4a2d-4f7a-9c3b-2e6d1a7b8c90';
const open = { name: 'Tidal Legends', counts: {}, links: {} };
const fixture = JSON.parse(readFileSync(new URL('./fixtures/game-requests.json', import.meta.url), 'utf8'));

test('the page and the function list the same platforms, the page\'s votes first', () => {
  assert.deepEqual(PAGE_PLATFORMS, PLATFORMS);
  assert.equal(PLATFORMS[0], 'votes');
  assert.ok(!ADMIN_PLATFORMS.includes('votes'));
  for (const p of ['form', 'discord', 'github', 'gitlab', 'reddit']) assert.ok(ADMIN_PLATFORMS.includes(p), p);
});

test('a vote body: a game id, a device id, an optional undo', () => {
  assert.deepEqual(parseVote({ game: 'tidal-legends', device: DEVICE }), { game: 'tidal-legends', device: DEVICE, undo: false });
  assert.deepEqual(parseVote({ game: 'tidal-legends', device: DEVICE, undo: true }).undo, true);
  for (const bad of [null, [], 'x', {}, { game: 'Tidal Legends', device: DEVICE }, { game: '../x', device: DEVICE },
    { game: 'tidal-legends', device: 'short' }, { game: 'tidal-legends', device: `${DEVICE}<script>` },
    { game: 'tidal-legends', device: DEVICE, undo: 'yes' }, { game: '-x', device: DEVICE }, { game: 'x'.repeat(61), device: DEVICE }]) {
    assert.equal(parseVote(bad), null, JSON.stringify(bad));
  }
});

test('votes come from the site\'s own pages only', () => {
  for (const o of ['https://pokedaisy.com', 'https://www.pokedaisy.com', 'http://localhost:4331', undefined, '']) assert.equal(voteOriginAllowed(o), true, o);
  for (const o of ['https://evil.example', 'https://pokedaisy.com.evil.example', 'http://pokedaisy.com', 'https://x.pokedaisy.com', 'null']) assert.equal(voteOriginAllowed(o), false, o);
});

test('stored keys: hashes only, the address under the secret salt', () => {
  assert.match(deviceKey(DEVICE), /^[0-9a-f]{32}$/);
  assert.notEqual(deviceKey(DEVICE), deviceKey(`${DEVICE.slice(0, -1)}1`));
  const ip = '203.0.113.7';
  assert.match(ipKey(ip, 'salt-a'), /^[0-9a-f]{32}$/);
  assert.notEqual(ipKey(ip, 'salt-a'), ipKey(ip, 'salt-b'), 'another salt, another key');
  assert.throws(() => ipKey(ip, ''), /VOTE_SALT/);
  const docs = voteDocs('tidal-legends', DEVICE, ip, 'salt-a');
  assert.deepEqual(Object.keys(docs), ['game', 'device', 'ip', 'limit']);
  for (const path of Object.values(docs)) {
    assert.ok(!path.includes(ip) && !path.includes(DEVICE), `${path} keeps nothing raw`);
    assert.equal(path.split('/').length, 2, path);
  }
  assert.equal(docs.game, 'gameRequests/tidal-legends');
  assert.ok(docs.device.startsWith('gameRequestVotes/tidal-legends_'));
  assert.ok(docs.ip.startsWith('gameRequestIpVotes/tidal-legends_'));
  assert.ok(docs.limit.startsWith('gameRequestLimits/'));
});

test('one vote per device, a few per address, an hourly limit', () => {
  const now = Date.UTC(2026, 11, 9, 12);
  assert.deepEqual(decideVote({ game: open, deviceVoted: false, ipDoc: null, limitDoc: null, now }),
    { result: 'added', ipCount: 1, limit: { hour: Math.floor(now / HOUR), count: 1 } });
  assert.equal(decideVote({ game: open, deviceVoted: true, now }).result, 'already');
  assert.equal(decideVote({ game: open, deviceVoted: false, ipDoc: { count: PER_IP_PER_GAME - 1 }, now }).result, 'added');
  assert.equal(decideVote({ game: open, deviceVoted: false, ipDoc: { count: PER_IP_PER_GAME }, now }).result, 'ip_limit');
  const full = { hour: Math.floor(now / HOUR), count: PER_HOUR };
  assert.equal(decideVote({ game: open, deviceVoted: false, limitDoc: full, now }).result, 'rate_limited');
  assert.equal(decideVote({ game: open, deviceVoted: false, limitDoc: full, now: now + HOUR }).result, 'added', 'a new hour starts at 0');
  assert.deepEqual(hourWindow({ hour: 1, count: 99 }, 5 * HOUR), { allowed: true, next: { hour: 5, count: 1 } });
});

test('undo takes this device\'s vote back, and only that', () => {
  assert.deepEqual(decideVote({ game: open, deviceVoted: true, ipDoc: { count: 2 }, undo: true }), { result: 'removed', ipCount: 1 });
  assert.deepEqual(decideVote({ game: open, deviceVoted: true, ipDoc: null, undo: true }), { result: 'removed', ipCount: 0 });
  assert.equal(decideVote({ game: open, deviceVoted: false, undo: true }).result, 'not_voted');
});

test('only a listed, shown, unsupported game takes votes', () => {
  for (const game of [null, { ...open, hidden: true }, { ...open, links: { game: 'Pokémon Unbound' } }, { ...open, links: { kit: 'official.x' } }]) {
    assert.equal(takesVotes(game), false);
    assert.equal(decideVote({ game, deviceVoted: false }).result, 'closed');
    assert.equal(decideVote({ game, deviceVoted: true, undo: true }).result, 'closed');
  }
  assert.equal(takesVotes({ ...open, links: { page: 'unbound' } }), true, 'a game page alone isn\'t support');
});

test('answers', () => {
  assert.deepEqual(voteAnswer('added', 5), [200, { ok: true, voted: true, votes: 5 }]);
  assert.deepEqual(voteAnswer('removed', 4), [200, { ok: true, voted: false, votes: 4 }]);
  assert.equal(voteAnswer('ip_limit')[0], 429);
  assert.equal(voteAnswer('rate_limited')[0], 429);
  assert.equal(voteAnswer('closed')[0], 409);
  assert.equal(voteAnswer('nonsense')[0], 400);
});

test('counts: every platform apart, summed for the total', () => {
  assert.deepEqual(countsOf({ votes: 3, discord: 40, github: 2, junk: 99, gitlab: -4, reddit: 1.5, form: '7' }),
    { counts: { votes: 3, form: 7, discord: 40, github: 2, gitlab: 0, reddit: 0 }, total: 52 });
  assert.deepEqual(countsOf(undefined).total, 0);
});

test('the list: visible games only, cleaned, most requested first', () => {
  const list = publicList([
    ['b', { name: 'Beta Game', system: 'nds', counts: { votes: 1, discord: 9 }, plannedIn: '1.7.2', links: {} }],
    ['a', { name: 'Alpha Game', system: 'nope', counts: { form: 10 }, plannedIn: 'soon', links: { game: 'X', kit: 'evil', page: 'Bad Slug' } }],
    ['hidden', { name: 'Hidden', counts: { form: 500 }, hidden: true }],
    ['NOT AN ID', { name: 'Bad', counts: {} }],
    ['empty', { name: '  ', counts: {} }],
  ]);
  assert.deepEqual(list.games.map((g) => g.id), ['a', 'b'], 'ties by name');
  assert.equal(list.games[0].system, 'other');
  assert.equal(list.games[0].plannedIn, null);
  assert.deepEqual(list.games[0].links, { game: 'X' });
  assert.equal(list.games[1].plannedIn, '1.7.2');
  assert.equal(publicGame('x', null), null);
});

test('the owner\'s script can set everything but the page\'s votes', () => {
  assert.deepEqual(adminFields({ counts: { discord: 40, github: 0 }, plannedIn: '1.7.1', system: 'nds' }),
    { 'counts.discord': 40, 'counts.github': 0, plannedIn: '1.7.1', system: 'nds' });
  assert.deepEqual(adminFields({ plannedIn: null, links: { game: null, kit: 'official.journey' } }),
    { plannedIn: null, 'links.game': null, 'links.kit': 'official.journey' });
  assert.throws(() => adminFields({ counts: { votes: 1000 } }), /votes/);
  assert.throws(() => adminFields({ counts: { discord: -1 } }));
  assert.throws(() => adminFields({ counts: { discord: 1.5 } }));
  assert.throws(() => adminFields({ plannedIn: 'next week' }));
  assert.throws(() => adminFields({ links: { kit: 'someone.elses' } }));
  assert.throws(() => adminFields({ 'counts.votes': 5 }));
  assert.throws(() => adminFields({ createdAt: 1 }));
});

test('address markers go after a month', () => {
  const now = Date.UTC(2026, 11, 9);
  assert.equal(now - ipCutoff(now), IP_DAYS * 24 * HOUR);
});

test('names fold for matching and ids', () => {
  assert.equal(normalizeName('Pokémon Unbound v2.1.1.1'), 'unbound');
  assert.equal(normalizeName('Pokemon - Diamond Version (USA) (Rev 5)'), 'diamond version');
  assert.equal(normalizeName('Pokémon Heart & Soul'), 'heart and soul');
  assert.equal(normalizeName('Boundless Black 2 v1.0.9'), 'boundless black 2');
  assert.equal(slugOf('Pokémon Generation 3 Evolved (v1.0.26)'), 'generation-3-evolved');
  assert.equal(slugOf("Pokémon Let's Go Pikachu"), 'let-s-go-pikachu');
});

test('blocked games are never listed', () => {
  const kt = readFileSync(new URL('../../shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/BlockedGames.kt', import.meta.url), 'utf8');
  const blocked = blockedTitles(kt);
  assert.ok(blocked.length >= 1);
  for (const b of blocked) {
    assert.equal(isBlocked(b, blocked), true, b);
    assert.equal(isBlocked(`Pokemon ${b} v1.0.5`, blocked), true, b);
  }
  assert.equal(isBlocked('Pokemon Emerald', ['recharged emerald']), false, 'a word of a blocked title isn\'t enough');
  assert.equal(isBlocked('Pokemon Unbound', blocked), false);
});

test('supported titles, kits and the owner\'s matching', () => {
  const compat = { hacks: [{ title: 'Pokémon Unbound' }], dsHacks: [{ title: 'Pokémon Boundless Black 2' }], titles: { abc: 'Pokémon FireRed' } };
  const titles = supportedTitles(compat, { version: '1.7.1-beta.2', hacks: [{ title: 'Pokémon Tidal Legends' }, { title: 'Pokémon Unbound' }] });
  assert.equal(titles.get('unbound'), null, 'the release\'s wins over the beta\'s');
  assert.equal(titles.get('tidal legends'), '1.7.1-beta.2');
  assert.equal(matchTitle('Unbound v2.1.1.1', titles, compat), 'Pokémon Unbound');
  assert.equal(matchTitle('Pokemon FireRed', titles, compat), 'Pokémon FireRed');
  assert.equal(matchTitle('Emberpup Quest', titles, compat), null);
  assert.equal(matchKit('Pokemon Hyper Emerald 5.7', { kits: [{ id: 'official.hyper-emerald', name: 'Hyper Emerald' }] }), 'official.hyper-emerald');
});

test('where a game stands', () => {
  const titles = new Map([['unbound', null], ['tidal legends', '1.7.1']]);
  const kits = new Set(['official.hyper-emerald']);
  const ctx = { titles, kits };
  assert.deepEqual(statusOf({ links: { kit: 'official.hyper-emerald' } }, ctx), { state: 'kit' });
  assert.deepEqual(statusOf({ links: { game: 'Pokémon Unbound' }, plannedIn: '1.2.0' }, ctx), { state: 'supported', version: '1.2.0' });
  assert.deepEqual(statusOf({ links: { game: 'Pokémon Unbound' } }, ctx), { state: 'supported' });
  assert.deepEqual(statusOf({ links: { game: 'Tidal Legends' } }, ctx), { state: 'beta', version: '1.7.1' });
  assert.deepEqual(statusOf({ links: {}, plannedIn: '1.7.2' }, ctx), { state: 'planned', version: '1.7.2' });
  assert.deepEqual(statusOf({ links: {} }, ctx), { state: 'open' });
});

test('the page: ranked games, then the supported ones, every text translatable', () => {
  const list = normalizeList(fixture);
  const ctx = { titles: new Map([['unbound', null]]), kits: new Set(['official.hyper-emerald']) };
  const { ranked, done } = splitList(list, ctx);
  assert.deepEqual(ranked.map((g) => g.id), ['emberpup-quest', 'tidal-legends', 'mossback-redux', 'sky-tower-3d', 'dewdrop-fan-game']);
  assert.deepEqual(done.map((g) => g.id), ['pokemon-unbound', 'hyper-emerald']);
  assert.equal(ranked[0].total, 300);
  const t = Object.fromEntries(GAME_REQUESTS_TEXT.map((k) => [k, `«${k}»`]));
  const html = listHtml(list, t, ctx, { kits: '/kits/', compat: '/compatibility/', page: (s) => `/g/${s}/` });
  assert.match(html, /«PLANNED FOR v1\.7\.2»/);
  assert.match(html, /«SUPPORTED IN v1\.2\.0»/);
  assert.match(html, /«GAME KIT AVAILABLE»/);
  assert.match(html, /href="\/g\/unbound\/"/);
  assert.match(html, /href="\/kits\/"/);
  assert.equal((html.match(/data-vote=/g) ?? []).length, ranked.length, 'only ranked games have a vote button');
  // Every count apart, zero ones left out.
  const row = rowHtml(ranked[0], 1, 300, t);
  for (const label of ['«VOTES HERE» <b>42</b>', '«REQUEST FORM» <b>180</b>', 'DISCORD <b>61</b>', 'GITHUB <b>4</b>', 'GITLAB <b>1</b>', 'REDDIT <b>12</b>']) {
    assert.ok(row.includes(label), label);
  }
  assert.ok(!rowHtml(ranked[4], 5, 300, t).includes('GITHUB'), 'a platform with nothing isn\'t listed');
  assert.match(listHtml({ games: [] }, t, ctx, {}), /«No game requests yet\.»/);
});

test('names are escaped, odd list data dropped', () => {
  const list = normalizeList({ games: [{ id: 'x-game', name: '<img src=x onerror=alert(1)>', counts: { votes: 'lots' } }, { id: 'Bad Id', name: 'y' }] });
  assert.equal(list.games.length, 1);
  assert.equal(list.games[0].total, 0);
  const html = listHtml(list, {}, {}, {});
  assert.ok(!html.includes('<img'), html);
  assert.equal(normalizeList({}), null);
});

test('vote messages', () => {
  const t = {};
  assert.equal(voteMessage(200, { ok: true, voted: true }, false, t), 'Thanks! Your vote is in.');
  assert.equal(voteMessage(200, { ok: true, voted: false }, true, t), 'Your vote was taken back.');
  assert.match(voteMessage(429, { error: 'ip_limit' }, false, t), /address/);
  assert.match(voteMessage(429, { error: 'rate_limited' }, false, t), /hour/);
  assert.match(voteMessage(0, null, false, t), /didn't go through/);
});

test('the vote\'s analytics event says nothing about the game', () => {
  assert.deepEqual(cleanEvent('game_vote', { action: 'vote', ok: 'yes', game: 'tidal-legends' }), { action: 'vote', ok: 'yes' });
  assert.deepEqual(cleanEvent('game_vote', { action: 'spam', ok: 'maybe' }), {});
});

test('firebase.json routes the API to the function, and the rules close its collections', () => {
  const fb = JSON.parse(readFileSync(new URL('../firebase.json', import.meta.url), 'utf8'));
  const rule = fb.hosting.rewrites.find((r) => r.source === '/api/game-requests/v1/**');
  assert.equal(rule?.function?.functionId, 'gameRequests');
  const rules = readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8');
  for (const c of ['gameRequests', 'gameRequestVotes', 'gameRequestIpVotes', 'gameRequestLimits']) {
    assert.match(rules, new RegExp(`match /${c}/\\{\\w+\\} \\{\\s*allow read, write: if false;`), c);
  }
  const index = readFileSync(new URL('../functions/index.js', import.meta.url), 'utf8');
  assert.match(index, /export const gameRequests = onRequest/);
  assert.match(index, /defineSecret\('VOTE_SALT'\)/);
});
