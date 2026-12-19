// The most requested games (/game-requests/, website/README.md's "Game requests"): the list the `gameRequests` function
// serves (functions/game-requests.js), drawn the same way at build time (the static page, for search engines) and in
// the browser (fresh counts, the visitor's votes). Which games are supported comes from this build's compat.json (plus
// the newest beta's) and the live kits catalog, by the title / kit id the owner linked each request to.
//
// Pure functions and HTML strings, no Astro and no Node, like board.js. The owner's script (scripts/game-requests.mjs)
// uses the name helpers at the bottom.

// Marks a string for translation (src/i18n); the page translates each into the table it passes in ([t]).
const msg = (s) => s;

/** Where the page reads the list: the build from the live site, the browser from its own origin. */
export const LIST_PATH = '/api/game-requests/v1/list.json';
export const LIST_URL = `https://pokedaisy.com${LIST_PATH}`;
export const VOTE_PATH = '/api/game-requests/v1/vote';
/** The visitor's device id and the games it voted for (localStorage). */
export const VOTER_KEY = 'pd-voter';
export const VOTES_KEY = 'pd-game-votes';

/** The platforms in the order the page lists them: functions/game-requests.js' PLATFORMS, with their labels. */
export const PLATFORM_LABELS = {
  votes: msg('VOTES HERE'), form: msg('REQUEST FORM'), discord: 'DISCORD', github: 'GITHUB', gitlab: 'GITLAB', reddit: 'REDDIT',
};
export const PLATFORMS = Object.keys(PLATFORM_LABELS);
const SYSTEM_LABELS = { gba: 'GBA', gb: 'GB', nds: 'DS', '3ds': '3DS', pc: 'PC', other: msg('OTHER') };

/** Every text the page draws, for its translation table. */
export const GAME_REQUESTS_TEXT = [
  ...Object.values(PLATFORM_LABELS).filter((s) => /\s/.test(s)), SYSTEM_LABELS.other,
  msg('UPVOTE'), msg('VOTED'), msg('Take back your vote for {game}'), msg('Upvote {game}'),
  msg('SUPPORTED'), msg('SUPPORTED IN v{version}'), msg('IN THE v{version} BETA'), msg('GAME KIT AVAILABLE'),
  msg('PLANNED FOR v{version}'), msg('1 request'), msg('{n} requests'), msg('Now supported'), msg('Most requested'),
  msg('No game requests yet.'), msg('No game matches your search.'), msg('Get the kit'), msg('See what works'),
  msg('Thanks! Your vote is in.'), msg('Your vote was taken back.'), msg('You already voted for this game from this address.'),
  msg('Too many votes from your address for now. Try again in an hour.'), msg('This game no longer takes votes.'),
  msg("Your vote didn't go through. Try again in a moment."),
];

/** [key] from the page's table [t], with {placeholders} filled. */
export function say(t, key, vars) {
  const text = t?.[key] ?? key;
  return vars ? String(text).replace(/\{(\w+)\}/g, (m, k) => (k in vars ? String(vars[k]) : m)) : text;
}

const escape = (s) =>
  String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
const whole = (n) => (Number.isSafeInteger(Number(n)) && Number(n) > 0 ? Number(n) : 0);
const ID = /^[a-z0-9](?:[a-z0-9-]{0,58}[a-z0-9])?$/;
const VERSION = /^\d{1,3}(\.\d{1,3}){1,3}$/;

/** The list as the page uses it (every field checked again: it comes over the network), or null when it isn't one. */
export function normalizeList(json) {
  if (!json || typeof json !== 'object' || !Array.isArray(json.games)) return null;
  const games = json.games
    .filter((g) => g && typeof g === 'object' && typeof g.id === 'string' && ID.test(g.id) && typeof g.name === 'string' && g.name.trim())
    .map((g) => {
      const counts = Object.fromEntries(PLATFORMS.map((p) => [p, whole(g.counts?.[p])]));
      const links = {};
      if (typeof g.links?.game === 'string' && g.links.game.trim()) links.game = g.links.game;
      if (typeof g.links?.kit === 'string' && /^official\.[a-z0-9._-]{1,60}$/.test(g.links.kit)) links.kit = g.links.kit;
      if (typeof g.links?.page === 'string' && ID.test(g.links.page)) links.page = g.links.page;
      return {
        id: g.id, name: g.name.trim().slice(0, 120),
        system: g.system in SYSTEM_LABELS ? g.system : 'other',
        counts, total: PLATFORMS.reduce((n, p) => n + counts[p], 0),
        plannedIn: typeof g.plannedIn === 'string' && VERSION.test(g.plannedIn) ? g.plannedIn : null,
        links,
      };
    });
  games.sort((a, b) => b.total - a.total || a.name.localeCompare(b.name));
  return { games };
}

/** What the page shows of [list], to tell whether a fresh copy changed anything. */
export const listSignature = (list) => JSON.stringify(list?.games ?? null);

/**
 * A title or name folded for matching: lower case, accents and "Pokemon" gone, "&" read as "and", punctuation and a
 * trailing version ("v1.0.9", "(Rev 5)", "1.1") dropped, spaces squeezed.
 */
export function normalizeName(s) {
  return String(s ?? '')
    .normalize('NFKD').replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/&/g, ' and ')
    .replace(/\([^)]*\)|\[[^\]]*\]/g, ' ')
    .replace(/\bpokemon\b/g, ' ')
    .replace(/\bv?\d+(\.\d+)+[a-z]?\b|\bv\d+\b/g, ' ')
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim()
    .replace(/\s+/g, ' ');
}

/** A game's id from its name: its folded name with dashes. */
export const slugOf = (name) => normalizeName(name).replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 60).replace(/-+$/, '');

/**
 * The titles this build supports, folded: Map(folded title -> beta version or null). From compat.json's games (every
 * list with a `title`, the `titles` map) and the newest beta's additions ([beta]: beta.js' betaAdditions).
 */
export function supportedTitles(compat, beta = null) {
  const out = new Map();
  const add = (title, version = null) => {
    const k = normalizeName(title);
    if (k && !(out.has(k) && out.get(k) === null)) out.set(k, version);
  };
  const walk = (data, version) => {
    for (const v of Object.values(data ?? {})) {
      if (Array.isArray(v)) for (const e of v) if (e && typeof e.title === 'string') add(e.title, version);
    }
    for (const title of Object.values(data?.titles ?? {})) add(title, version);
  };
  walk(compat, null);
  if (beta) walk(beta, beta.version ?? null);
  return out;
}

/**
 * Where a game stands: { state, version? } with state 'kit' (an official kit for it is published), 'supported' (its
 * linked title is in this build's games; version = its planned version, if one was set), 'beta' (only the newest beta
 * plays it; version = the beta's), 'planned' (version) or 'open'. [ctx]: { titles (supportedTitles), kits (a Set of
 * the published kits' ids) }.
 */
export function statusOf(game, { titles = new Map(), kits = new Set() } = {}) {
  if (game.links?.kit && kits.has(game.links.kit)) return { state: 'kit' };
  if (game.links?.game) {
    const k = normalizeName(game.links.game);
    const beta = titles.get(k);
    if (beta) return { state: 'beta', version: beta };
    return game.plannedIn ? { state: 'supported', version: game.plannedIn } : { state: 'supported' };
  }
  if (game.links?.kit) return { state: 'kit' };
  if (game.plannedIn) return { state: 'planned', version: game.plannedIn };
  return { state: 'open' };
}

/** The list split: { ranked (still taking votes, most requested first), done (supported or with a kit) }. */
export function splitList(list, ctx) {
  const games = (list?.games ?? []).map((g) => ({ ...g, status: statusOf(g, ctx) }));
  return {
    ranked: games.filter((g) => g.status.state === 'open' || g.status.state === 'planned'),
    done: games.filter((g) => !['open', 'planned'].includes(g.status.state)),
  };
}

// ---- HTML ----

function pill(status, t) {
  const v = status.version ? { version: status.version } : null;
  switch (status.state) {
    case 'kit': return `<span class="chip f-pillYellow gr-pill">${escape(say(t, 'GAME KIT AVAILABLE'))}</span>`;
    case 'beta': return `<span class="chip f-pillBlue gr-pill">${escape(say(t, 'IN THE v{version} BETA', v))}</span>`;
    case 'supported': return `<span class="chip f-pillGreen gr-pill">${escape(v ? say(t, 'SUPPORTED IN v{version}', v) : say(t, 'SUPPORTED'))}</span>`;
    case 'planned': return `<span class="chip f-pillBlue gr-pill">${escape(say(t, 'PLANNED FOR v{version}', v))}</span>`;
    default: return '';
  }
}

const requests = (n, t) => say(t, n === 1 ? '1 request' : '{n} requests', { n });

/** The platforms a game was asked for on, zero ones left out: "VOTES HERE 12 · DISCORD 40". */
function breakdown(g, t) {
  return PLATFORMS.filter((p) => g.counts[p] > 0)
    .map((p) => `<span class="gr-src gr-src-${p}">${escape(say(t, PLATFORM_LABELS[p]))} <b>${g.counts[p]}</b></span>`)
    .join('<span class="gr-dot" aria-hidden="true"> · </span>');
}

/** One ranked game's row; [top] is the first game's total (the bars' full length). */
export function rowHtml(g, rank, top, t) {
  const width = top > 0 ? Math.max(2, Math.round((g.total / top) * 100)) : 0;
  return `<li class="gr-row f-card" id="g-${escape(g.id)}" data-game="${escape(g.id)}" data-name="${escape(normalizeName(g.name))}">
  <span class="gr-rank" aria-hidden="true">${rank}</span>
  <div class="gr-body">
    <div class="gr-head"><span class="chip gr-sys">${escape(say(t, SYSTEM_LABELS[g.system]))}</span><h3 class="gr-name">${escape(g.name)}</h3>${pill(g.status, t)}</div>
    <div class="gr-bar" aria-hidden="true"><span style="width:${width}%"></span></div>
    <p class="gr-from tiny"><span class="gr-total">${escape(requests(g.total, t))}</span>${g.total ? ` <span class="gr-dot" aria-hidden="true">· </span>${breakdown(g, t)}` : ''}</p>
  </div>
  <button type="button" class="btn f-btn h-btnHot gr-vote" data-vote="${escape(g.id)}" aria-pressed="false" aria-label="${escape(say(t, 'Upvote {game}', { game: g.name }))}" data-on="${escape(say(t, 'Take back your vote for {game}', { game: g.name }))}" data-off="${escape(say(t, 'Upvote {game}', { game: g.name }))}">
    <span class="gr-arrow" aria-hidden="true"></span><span class="gr-label" data-on="${escape(say(t, 'VOTED'))}" data-off="${escape(say(t, 'UPVOTE'))}">${escape(say(t, 'UPVOTE'))}</span>
  </button>
</li>`;
}

/** A supported game's line, with a link to where to read more ([links]: { page (slug -> path), kits, compat }). */
export function doneHtml(g, t, links) {
  const href = g.status.state === 'kit' ? links.kits : g.links.page ? links.page(g.links.page) : links.compat;
  const label = g.status.state === 'kit' ? say(t, 'Get the kit') : say(t, 'See what works');
  return `<li class="gr-done-row" id="g-${escape(g.id)}" data-name="${escape(normalizeName(g.name))}">
  <span class="gr-done-name"><span class="chip gr-sys">${escape(say(t, SYSTEM_LABELS[g.system]))}</span> ${escape(g.name)}</span>
  <span class="gr-done-meta">${pill(g.status, t)}<span class="tiny muted">${escape(requests(g.total, t))}</span><a class="tiny" href="${escape(href)}">${escape(label)} <span aria-hidden="true">›</span></a></span>
</li>`;
}

/** The whole list's HTML (ranked, then the supported ones); [links] as doneHtml's. */
export function listHtml(list, t, ctx, links) {
  const { ranked, done } = splitList(list, ctx);
  if (!ranked.length && !done.length) return `<p class="gr-empty f-card">${escape(say(t, 'No game requests yet.'))}</p>`;
  const top = ranked[0]?.total ?? 0;
  return [
    ranked.length
      ? `<section><h2 class="gr-h">${escape(say(t, 'Most requested'))}</h2><ol class="gr-list">${ranked.map((g, i) => rowHtml(g, i + 1, top, t)).join('')}</ol>
<p class="gr-none small muted" data-none hidden>${escape(say(t, 'No game matches your search.'))}</p></section>`
      : '',
    done.length
      ? `<section><h2 class="gr-h">${escape(say(t, 'Now supported'))}</h2><ul class="gr-done f-card">${done.map((g) => doneHtml(g, t, links)).join('')}</ul></section>`
      : '',
  ].join('');
}

/** The message a vote's answer shows: [status] the HTTP status, [body] its JSON; [undo] whether it took a vote back. */
export function voteMessage(status, body, undo, t) {
  if (status === 200 && body?.ok) return say(t, body.voted ? 'Thanks! Your vote is in.' : 'Your vote was taken back.');
  if (body?.error === 'ip_limit') return say(t, 'You already voted for this game from this address.');
  if (body?.error === 'rate_limited') return say(t, 'Too many votes from your address for now. Try again in an hour.');
  if (body?.error === 'closed') return say(t, 'This game no longer takes votes.');
  return say(t, "Your vote didn't go through. Try again in a moment.");
}

// ---- The owner's script (scripts/game-requests.mjs) ----

/** The blocked games' titles in BlockedGames.kt's source (`title = "GHOST GREY"`), folded. */
export const blockedTitles = (ktSource) =>
  [...String(ktSource).matchAll(/\btitle\s*=\s*"([^"]+)"/g)].map((m) => normalizeName(m[1])).filter(Boolean);

/** Whether [name] is one of the blocked games: its folded name is a blocked title or holds one as whole words
 *  ("Ghost Grey 1.0.5 Fork" is; plain "Emerald" isn't, though "Recharged Emerald" is blocked). */
export function isBlocked(name, blocked) {
  const k = normalizeName(name);
  if (!k) return false;
  return blocked.some((b) => (` ${k} `).includes(` ${b} `));
}

/** The supported title [name] is, by its folded name (a title in [titles], supportedTitles), else null. */
export function matchTitle(name, titles, compat = null) {
  const k = normalizeName(name);
  if (!titles.has(k)) return null;
  // The title as written, for the stored link: the first in compat with that folded name, else the folded one.
  for (const v of Object.values(compat ?? {})) {
    if (Array.isArray(v)) for (const e of v) if (e?.title && normalizeName(e.title) === k) return e.title;
  }
  for (const title of Object.values(compat?.titles ?? {})) if (normalizeName(title) === k) return title;
  return k;
}

/** The official kit for [name] in the catalog ({ kits: [{ id, name, title }] }), by folded name, else null. */
export function matchKit(name, catalog) {
  const k = normalizeName(name);
  return (catalog?.kits ?? []).find((kit) => [kit.name, kit.title].some((n) => n && normalizeName(n) === k))?.id ?? null;
}
