// The most requested games (/game-requests/, docs/plans/game-requests.md, website/README.md's "Game requests"): one
// Firestore document per game (`gameRequests/<id>`) with its count from each platform kept apart (`counts`: this page's
// upvotes, the site's request form, Discord, GitHub, GitLab, Reddit), the version it's planned for and what it links to
// once it's supported (a compat title, an official kit, a game page). The owner adds games and sets every count but
// `votes` with scripts/game-requests.mjs; only the vote endpoint changes `votes`.
//
// A vote needs no account: at most one per device (a random id the page keeps, stored here only as its SHA-256) and
// PER_IP_PER_GAME per address (stored only as an HMAC under a secret salt, VOTE_SALT, so a stored key can't be matched
// to an address by guessing), and at most PER_HOUR votes an hour from one address across every game. The address
// markers go after IP_DAYS days. Pure helpers here, tested by website/test/game-requests.test.js; the function itself
// is `gameRequests` in index.js.
import { createHash, createHmac } from 'node:crypto';

/** Every platform a game's requests are counted on, in the order the page lists them. `votes` is this page's. */
export const PLATFORMS = ['votes', 'form', 'discord', 'github', 'gitlab', 'reddit'];
/** The platforms the owner sets by hand (scripts/game-requests.mjs): all but the page's own votes. */
export const ADMIN_PLATFORMS = PLATFORMS.filter((p) => p !== 'votes');
/** What a game runs on: a small tag on the page. */
export const SYSTEMS = ['gba', 'gb', 'nds', '3ds', 'pc', 'other'];

/** A game's id: a slug. */
export const GAME_ID = /^[a-z0-9](?:[a-z0-9-]{0,58}[a-z0-9])?$/;
/** A device id as the page makes it (crypto.randomUUID), or any 16-64 letters, digits and dashes. */
export const DEVICE_ID = /^[A-Za-z0-9-]{16,64}$/;
/** A version as the app's: 1.7.1, 1.7.1.2. */
export const VERSION = /^\d{1,3}(\.\d{1,3}){1,3}$/;
const KIT_ID = /^official\.[a-z0-9._-]{1,60}$/;

/** Votes from one address for one game, at most. A family or a school behind one address still gets a few. */
export const PER_IP_PER_GAME = 3;
/** Votes from one address in an hour, every game together. */
export const PER_HOUR = 30;
/** The address markers (and the hourly counters, after LIMIT_DAYS) are deleted after this many days. */
export const IP_DAYS = 30;
export const LIMIT_DAYS = 2;
const HOUR = 3600_000;
const DAY = 24 * HOUR;

/** The pages a vote may come from: the site (and a local dev server). A browser always sends Origin on a POST, so another
 *  site can't make its visitors vote; a request without one (a script) still meets every limit below. */
export function voteOriginAllowed(origin) {
  if (origin === undefined || origin === null || origin === '') return true;
  return /^https:\/\/(www\.)?pokedaisy\.com$/.test(origin) || /^http:\/\/(localhost|127\.0\.0\.1)(:\d{1,5})?$/.test(origin);
}

/** The vote body ({ game, device, undo? }) checked, or null. */
export function parseVote(body) {
  if (!body || typeof body !== 'object' || Array.isArray(body)) return null;
  const { game, device, undo } = body;
  if (typeof game !== 'string' || !GAME_ID.test(game)) return null;
  if (typeof device !== 'string' || !DEVICE_ID.test(device)) return null;
  if (undo !== undefined && typeof undo !== 'boolean') return null;
  return { game, device, undo: undo === true };
}

const sha = (s) => createHash('sha256').update(s).digest('hex').slice(0, 32);

/** The stored key of a device id: its SHA-256 (32 hex digits). */
export const deviceKey = (device) => sha(`pokedaisy-game-requests-device:${device}`);

/** The stored key of an address: HMAC-SHA256 under [salt] (the VOTE_SALT secret), 32 hex digits. Never the address. */
export function ipKey(ip, salt) {
  if (!salt) throw new Error('VOTE_SALT is not set');
  return createHmac('sha256', String(salt)).update(String(ip)).digest('hex').slice(0, 32);
}

/** The documents a vote reads and writes, by collection. */
export function voteDocs(game, device, ip, salt) {
  const ipHash = ipKey(ip, salt);
  return {
    game: `gameRequests/${game}`,
    device: `gameRequestVotes/${game}_${deviceKey(device)}`,
    ip: `gameRequestIpVotes/${game}_${ipHash}`,
    limit: `gameRequestLimits/${ipHash}`,
  };
}

/** The hour counter after one more vote at [now]: { allowed, next } (next is the doc unchanged when not allowed). */
export function hourWindow(doc, now = Date.now()) {
  const hour = Math.floor(now / HOUR);
  const count = doc && doc.hour === hour ? Number(doc.count) || 0 : 0;
  const allowed = count < PER_HOUR;
  return { allowed, next: { hour, count: allowed ? count + 1 : count } };
}

/** Whether a game takes votes: listed, not hidden, and not supported yet (a compat title or a kit linked). */
export const takesVotes = (game) => !!game && !game.hidden && !game.links?.game && !game.links?.kit;

/**
 * What one vote does, from what's stored: { result, ... } where result is
 *   'added' (write the device marker, the address count + 1, votes + 1), 'removed' (the reverse),
 *   'already' (this device's vote is in, nothing to do), 'not_voted' (an undo with nothing to undo),
 *   'closed' (no such game, hidden or supported), 'ip_limit' / 'rate_limited' (refused).
 * [ipDoc] is { count }, [limitDoc] the hour counter; [now] in ms.
 */
export function decideVote({ game, deviceVoted, ipDoc, limitDoc, undo, now = Date.now() }) {
  if (!takesVotes(game)) return { result: 'closed' };
  const ipCount = Math.max(0, Number(ipDoc?.count) || 0);
  if (undo) {
    if (!deviceVoted) return { result: 'not_voted' };
    return { result: 'removed', ipCount: Math.max(0, ipCount - 1) };
  }
  if (deviceVoted) return { result: 'already' };
  if (ipCount >= PER_IP_PER_GAME) return { result: 'ip_limit' };
  const hour = hourWindow(limitDoc, now);
  if (!hour.allowed) return { result: 'rate_limited' };
  return { result: 'added', ipCount: ipCount + 1, limit: hour.next };
}

/** The HTTP status and body a vote's result answers with. */
export function voteAnswer(result, votes) {
  switch (result) {
    case 'added': return [200, { ok: true, voted: true, votes }];
    case 'already': return [200, { ok: true, voted: true, votes }];
    case 'removed': return [200, { ok: true, voted: false, votes }];
    case 'not_voted': return [200, { ok: true, voted: false, votes }];
    case 'closed': return [409, { error: 'closed' }];
    case 'ip_limit': return [429, { error: 'ip_limit' }];
    case 'rate_limited': return [429, { error: 'rate_limited' }];
    default: return [400, { error: 'bad_request' }];
  }
}

/** A count as stored: a whole number from 0 up, else 0. */
export const count = (n) => (Number.isSafeInteger(Number(n)) && Number(n) > 0 ? Number(n) : 0);

/** A game's counts on every platform (missing ones 0) and their sum. */
export function countsOf(raw) {
  const counts = Object.fromEntries(PLATFORMS.map((p) => [p, count(raw?.[p])]));
  return { counts, total: PLATFORMS.reduce((n, p) => n + counts[p], 0) };
}

const str = (v, max) => (typeof v === 'string' && v.trim() && v.length <= max ? v.trim() : null);

/** One stored game as the list shows it, or null when it's hidden or broken. */
export function publicGame(id, doc) {
  if (!GAME_ID.test(id) || !doc || doc.hidden) return null;
  const name = str(doc.name, 120);
  if (!name) return null;
  const { counts, total } = countsOf(doc.counts);
  const links = {};
  const game = str(doc.links?.game, 120);
  if (game) links.game = game;
  if (typeof doc.links?.kit === 'string' && KIT_ID.test(doc.links.kit)) links.kit = doc.links.kit;
  if (typeof doc.links?.page === 'string' && GAME_ID.test(doc.links.page)) links.page = doc.links.page;
  return {
    id, name,
    system: SYSTEMS.includes(doc.system) ? doc.system : 'other',
    counts, total,
    plannedIn: typeof doc.plannedIn === 'string' && VERSION.test(doc.plannedIn) ? doc.plannedIn : null,
    links,
  };
}

/** The list the API serves: the visible games, most requested first (then by name). */
export function publicList(entries) {
  const games = entries.map(([id, doc]) => publicGame(id, doc)).filter(Boolean);
  games.sort((a, b) => b.total - a.total || a.name.localeCompare(b.name));
  return { format: 1, games };
}

/** Address markers last written before this (ms) are deleted. */
export const ipCutoff = (now = Date.now()) => now - IP_DAYS * DAY;
/** Hour counters last written before this (ms) are deleted. */
export const limitCutoff = (now = Date.now()) => now - LIMIT_DAYS * DAY;

/**
 * The fields an admin change writes, as Firestore field paths, from [change]: { name?, system?, plannedIn? (null
 * clears it), counts? { platform: n } (ADMIN_PLATFORMS only), links? { game, kit, page } (null clears one),
 * hidden? }. Throws on anything else, so `votes` can never be set from the script.
 */
export function adminFields(change) {
  const out = {};
  for (const [key, value] of Object.entries(change ?? {})) {
    if (key === 'name') {
      if (!str(value, 120)) throw new Error('name: 1 to 120 characters');
      out.name = value.trim();
    } else if (key === 'system') {
      if (!SYSTEMS.includes(value)) throw new Error(`system: one of ${SYSTEMS.join(', ')}`);
      out.system = value;
    } else if (key === 'plannedIn') {
      if (value !== null && !(typeof value === 'string' && VERSION.test(value))) throw new Error('planned: a version like 1.7.1, or none');
      out.plannedIn = value;
    } else if (key === 'hidden') {
      if (typeof value !== 'boolean') throw new Error('hidden: true or false');
      out.hidden = value;
    } else if (key === 'counts') {
      for (const [p, n] of Object.entries(value ?? {})) {
        if (!ADMIN_PLATFORMS.includes(p)) throw new Error(`counts: ${p} isn't one of ${ADMIN_PLATFORMS.join(', ')}`);
        if (!Number.isSafeInteger(n) || n < 0) throw new Error(`counts.${p}: a whole number from 0`);
        out[`counts.${p}`] = n;
      }
    } else if (key === 'links') {
      for (const [k, v] of Object.entries(value ?? {})) {
        const ok = v === null || (k === 'game' && str(v, 120)) || (k === 'kit' && KIT_ID.test(v)) || (k === 'page' && GAME_ID.test(v));
        if (!['game', 'kit', 'page'].includes(k) || !ok) throw new Error(`links.${k}: not a valid value`);
        out[`links.${k}`] = v;
      }
    } else {
      throw new Error(`can't set ${key}`);
    }
  }
  return out;
}
