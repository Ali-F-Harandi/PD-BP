// The public board: the entries the maintainer publishes from the project hub (Discord, Reddit, the feedback form...),
// served as JSON at BOARD_URL with public titles and notes only (never names, descriptions or contacts). Two pages
// read it: /known-issues/ (bugs, with a way around them) and /roadmap/ (what's planned, being built, coming, shipped).
// The build fetches it for the static HTML (no JavaScript needed, search engines see it) and the page fetches it again
// in the browser, re-rendering when it changed, so a publish in the hub shows up without a rebuild.
//
// Pure functions and HTML strings, no Astro and no Node: src/views/KnownIssues.astro / Roadmap.astro render with them
// at build time, and their scripts render with the same functions in the browser. Texts are English keys looked up in
// a table the page passes in ([t]: English -> the page's language), so the browser carries only its language.

import { compareVersions } from './beta.js';

// Marks a string for translation (src/i18n, scripts/i18n-keys.mjs finds these); the page translates each into [t].
const msg = (s) => s;

export const BOARD_URL = 'https://lidor-project-hub.web.app/api/public/v1/pokedaisy/board.json';
/** "Recently fixed" / "Shipped": closed this many days ago at most. */
export const RECENT_DAYS = 60;
const DAY = 24 * 60 * 60 * 1000;

export const TYPES = ['bug', 'feature', 'game', 'request', 'question', 'other'];
export const COLUMNS = ['open', 'planned', 'in_progress', 'coming', 'released', 'wont_do'];
export const PAGES = ['known_issues', 'roadmap'];

/** Every text the pages draw, for their translation tables. */
export const BOARD_TEXT = [
  msg('BUG'), msg('FEATURE'), msg('GAME'), msg('REQUEST'), msg('QUESTION'), msg('OTHER'),
  msg('PLANNED'), msg('IN PROGRESS'), msg('COMING IN {version}'), msg('COMING NEXT'), msg('SHIPPED'),
  msg('Planned'), msg('In progress'), msg('Coming in {version}'), msg('Coming soon'), msg('Fix coming in {version}'),
  msg('Fix coming soon'), msg('Fixed in {version}'), msg('Fixed'), msg('Shipped in {version}'), msg('Shipped'), msg("Won't do"),
  msg('1 player'), msg('{n} players'), msg('Workaround:'), msg('Discuss'), msg('Seen in {version}'), msg('Other versions'),
  msg('Recently fixed'), msg('Most requested'), msg('Nothing here right now.'), msg("Won't do ({n})"),
  msg('No known issues right now.'), msg('Nothing on the roadmap yet.'), msg('Something wrong? Tell PokeDaisy about it.'),
  msg('Have an idea or a game you want? Ask for it.'),
];

/** [key] from the page's table [t], with {placeholders} filled. */
export function say(t, key, vars) {
  const text = t?.[key] ?? key;
  return vars ? String(text).replace(/\{(\w+)\}/g, (m, k) => (k in vars ? String(vars[k]) : m)) : text;
}

const escape = (s) =>
  String(s ?? '').replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#39;');
/** Only http(s) links reach an href. */
const safeUrl = (u) => (typeof u === 'string' && /^https?:\/\//i.test(u) ? u : null);
const num = (n) => (Number.isFinite(Number(n)) ? Number(n) : 0);
const time = (n) => (n == null || !Number.isFinite(Number(n)) ? null : Number(n));

const ids = (list) => (Array.isArray(list) ? list.filter((x) => typeof x === 'string' && /^[a-z0-9-]{1,60}$/.test(x)) : []);
/** What an entry is about, by the ids of the support API (devices, features, systems, games); null when the hub says nothing. */
function about(a) {
  const out = { devices: ids(a?.devices), features: ids(a?.features), systems: ids(a?.systems), games: ids(a?.games) };
  return Object.values(out).some((l) => l.length) ? out : null;
}

function version(v) {
  if (!v || typeof v !== 'object' || !v.name) return null;
  return { name: String(v.name), released: !!v.released, releasedAt: time(v.releasedAt), url: safeUrl(v.url) };
}

/**
 * Where an entry goes when the board doesn't say (boards from before `page` / `column`): bugs on the known issues,
 * features, games and requests on the roadmap, anything else nowhere; its column from what it carries.
 */
export function fallbackPlace(e) {
  const page = e.type === 'bug' ? 'known_issues' : ['feature', 'game', 'request'].includes(e.type) ? 'roadmap' : null;
  const s = String(e.status ?? '').toLowerCase();
  let column = 'open';
  if (/won|wont|reject|declin/.test(s)) column = 'wont_do';
  else if (e.fixedIn?.released || (e.closedAt && /fix|done|releas|ship|clos/.test(s))) column = 'released';
  else if (e.fixedIn || /coming/.test(s)) column = 'coming';
  else if (/progress|doing|working/.test(s)) column = 'in_progress';
  else if (/plan/.test(s)) column = 'planned';
  return { page, column };
}

/**
 * The board as the pages use it, or null when [json] isn't one: every field checked, entries placed by their own
 * `page` and `column` (never re-derived from `status` when they're there), versions in the board's order.
 */
export function normalizeBoard(json) {
  if (!json || typeof json !== 'object' || !Array.isArray(json.entries)) return null;
  const entries = json.entries
    .filter((e) => e && typeof e === 'object' && e.id != null && e.title)
    .map((raw) => {
      const e = {
        id: String(raw.id),
        type: TYPES.includes(raw.type) ? raw.type : 'other',
        title: String(raw.title),
        note: raw.note ? String(raw.note) : '',
        status: raw.status ?? '',
        statusLabel: raw.statusLabel ?? '',
        people: Math.max(0, Math.round(num(raw.people))),
        seenIn: version(raw.seenIn),
        fixedIn: version(raw.fixedIn),
        discussUrl: safeUrl(raw.discussUrl),
        createdAt: time(raw.createdAt),
        updatedAt: time(raw.updatedAt),
        closedAt: time(raw.closedAt),
        publishedAt: time(raw.publishedAt),
        about: about(raw.about),
      };
      const fallback = fallbackPlace(e);
      e.page = 'page' in raw ? (PAGES.includes(raw.page) ? raw.page : null) : fallback.page;
      e.column = COLUMNS.includes(raw.column) ? raw.column : fallback.column;
      return e;
    });
  // Most people first, as the board sends them (kept stable for equal counts).
  entries.sort((a, b) => b.people - a.people);
  const versions = Array.isArray(json.versions) ? json.versions.map(version).filter(Boolean) : [];
  return { generatedAt: time(json.generatedAt), versions, entries };
}

/** What the page shows of [board], to tell whether a fresh copy changed anything. */
export const boardSignature = (board) => JSON.stringify(board ? [board.versions, board.entries] : null);

/** When an entry was closed, for "recently": its closing, else its version's release. */
const closedOf = (e) => e.closedAt ?? e.fixedIn?.releasedAt ?? null;
const recent = (e, now) => {
  const at = closedOf(e);
  return at != null && now - at <= RECENT_DAYS * DAY && at <= now + DAY;
};

/** The version the next release will be: the board's first upcoming one, else the coming entries' most common. */
export function nextVersion(board) {
  const upcoming = board?.versions?.find((v) => !v.released);
  if (upcoming) return upcoming.name;
  const counts = new Map();
  for (const e of board?.entries ?? []) {
    if (e.column === 'coming' && e.fixedIn && !e.fixedIn.released) counts.set(e.fixedIn.name, (counts.get(e.fixedIn.name) ?? 0) + 1);
  }
  return [...counts].sort((a, b) => b[1] - a[1] || compareVersions(a[0], b[0]))[0]?.[0] ?? null;
}

/**
 * The known issues: the open, planned, in-progress and coming bugs grouped by the version they were seen in
 * (newest first, "other" last), and the ones fixed in the last [RECENT_DAYS] days, newest first. Won't-do is left out.
 */
export function knownIssues(board, now = Date.now()) {
  const ours = (board?.entries ?? []).filter((e) => e.page === 'known_issues');
  const open = ours.filter((e) => ['open', 'planned', 'in_progress', 'coming'].includes(e.column));
  const byVersion = new Map();
  for (const e of open) {
    const key = e.seenIn?.name ?? null;
    if (!byVersion.has(key)) byVersion.set(key, []);
    byVersion.get(key).push(e);
  }
  const groups = [...byVersion]
    .map(([version, entries]) => ({ version, entries }))
    .sort((a, b) => (a.version == null) - (b.version == null) || compareVersions(b.version ?? '', a.version ?? ''));
  const fixed = ours
    .filter((e) => e.column === 'released' && recent(e, now))
    .sort((a, b) => closedOf(b) - closedOf(a));
  return { groups, fixed, count: open.length };
}

/**
 * The roadmap: its columns (planned, in progress, coming, shipped in the last [RECENT_DAYS] days), the most
 * requested open entries (top [top] by people) and the won't-do ones.
 */
export function roadmap(board, now = Date.now(), top = 10) {
  const ours = (board?.entries ?? []).filter((e) => e.page === 'roadmap');
  const col = (c) => ours.filter((e) => e.column === c);
  return {
    next: nextVersion(board),
    requested: col('open').filter((e) => e.people > 0).slice(0, top),
    planned: col('planned'),
    inProgress: col('in_progress'),
    coming: col('coming'),
    shipped: col('released').filter((e) => recent(e, now)).sort((a, b) => closedOf(b) - closedOf(a)),
    wontDo: col('wont_do'),
  };
}

/** The open known issues that say what they're about, as the What works page needs them. */
export const taggedIssues = (board) => (board?.entries ?? [])
  .filter((e) => e.page === 'known_issues' && e.about && ['open', 'planned', 'in_progress', 'coming'].includes(e.column))
  .map(({ id, title, about }) => ({ id, title, about }));

/**
 * The [issues] (taggedIssues) about [feature] (null: about no feature in particular) on [device] in [game]. An issue
 * that names no device is on all of them, one that names no game or system in all of them. [game] null: only the issues
 * that name none (no game's picked, so an issue of one game isn't news). What's left out of [at] fits any.
 */
export function issuesFor(issues, { feature, ...at }) {
  const hits = (list, key) => !list.length || !(key in at) || (at[key] != null && list.includes(at[key]));
  return issues.filter(({ about: a }) => (feature ? a.features.includes(feature) : !a.features.length) && hits(a.devices, 'device') && hits(a.systems, 'system') && hits(a.games, 'game'));
}

const WORD = /[\p{L}\p{N}]+/gu;
const STOP = new Set(('the a an and or of to in on at for is it its it\'s my i me with when after from not no can cant ' +
  'does doesnt dont do this that be was are game app pokedaisy').split(' '));
const words = (s) => (String(s).toLowerCase().normalize('NFKD').replace(/\p{M}/gu, '').match(WORD) ?? [])
  .map((w) => w.replace(/'/g, ''))
  .filter((w) => w.length > 2 && !STOP.has(w));

/**
 * The known issues a bug report's text [text] may be about: entries sharing at least two of its words (one, for a
 * title of one or two words), most shared first, at most [max]. For the feedback form's "Is it one of these?".
 */
export function matchIssues(board, text, max = 3) {
  const wanted = new Set(words(text));
  if (wanted.size === 0) return [];
  const { groups } = knownIssues(board);
  return groups
    .flatMap((g) => g.entries)
    .map((e) => {
      const own = new Set(words(`${e.title} ${e.note}`));
      let hits = 0;
      for (const w of wanted) if (own.has(w) || [...own].some((o) => o.length > 4 && w.length > 4 && (o.startsWith(w) || w.startsWith(o)))) hits++;
      return { e, hits, need: Math.min(2, new Set(words(e.title)).size) };
    })
    .filter((m) => m.hits >= Math.max(1, m.need))
    .sort((a, b) => b.hits - a.hits || b.e.people - a.e.people)
    .slice(0, max)
    .map((m) => m.e);
}

// ---- HTML ----

const TYPE_LABEL = { bug: 'BUG', feature: 'FEATURE', game: 'GAME', request: 'REQUEST', question: 'QUESTION', other: 'OTHER' };

/** The entry's state, in the page's words: [text, pill colour], or null (an open entry says nothing). */
function stateOf(e, t, page) {
  const v = (x) => (x ? { version: x.name } : null);
  const bug = page === 'known_issues';
  switch (e.column) {
    case 'planned': return [say(t, 'Planned'), 'pillYellow'];
    case 'in_progress': return [say(t, 'In progress'), 'pillBlue'];
    case 'coming':
      return e.fixedIn
        ? [say(t, bug ? 'Fix coming in {version}' : 'Coming in {version}', v(e.fixedIn)), 'pillGreen']
        : [say(t, bug ? 'Fix coming soon' : 'Coming soon'), 'pillGreen'];
    case 'released':
      return e.fixedIn
        ? [say(t, bug ? 'Fixed in {version}' : 'Shipped in {version}', v(e.fixedIn)), 'pillGreen']
        : [say(t, bug ? 'Fixed' : 'Shipped'), 'pillGreen'];
    case 'wont_do': return [say(t, "Won't do"), 'pillGrey'];
    default: return null;
  }
}

const people = (e, t) => (e.people > 0
  ? `<span class="b-people tiny"><span class="b-heart" aria-hidden="true"></span>${escape(say(t, e.people === 1 ? '1 player' : '{n} players', { n: e.people }))}</span>`
  : '');

const discuss = (e, t) => (e.discussUrl
  ? `<a class="b-discuss tiny" href="${escape(e.discussUrl)}" rel="noopener nofollow">${escape(say(t, 'Discuss'))} <span aria-hidden="true">›</span></a>`
  : '');

function dateText(ms, locale) {
  if (ms == null) return '';
  try {
    return new Date(ms).toLocaleDateString(locale === 'en-US' ? 'en-GB' : locale, { day: 'numeric', month: 'short', year: 'numeric' }).toUpperCase();
  } catch {
    return new Date(ms).toISOString().slice(0, 10);
  }
}

/** One entry's card. [opts.page]: which page draws it; [opts.workaround]: the note reads as a workaround; [opts.type] /
 *  [opts.state]: its type and state chips (off where the heading already says it). */
export function entryHtml(e, t, { page, workaround = false, type = true, state: showState = true } = {}) {
  const state = showState ? stateOf(e, t, page) : null;
  const chips = [
    type ? `<span class="chip f-chip b-type b-${e.type}">${escape(say(t, TYPE_LABEL[e.type]))}</span>` : '',
    state ? `<span class="chip f-${state[1]}">${escape(state[0])}</span>` : '',
  ].join('');
  const note = e.note
    ? workaround
      ? `<p class="b-workaround small" lang="en"><strong>${escape(say(t, 'Workaround:'))}</strong> ${escape(e.note)}</p>`
      : `<p class="b-note small" lang="en">${escape(e.note)}</p>`
    : '';
  const foot = people(e, t) + discuss(e, t);
  return `<article class="f-card b-entry" id="${escape(`e-${e.id}`)}">` +
    (chips ? `<div class="b-chips">${chips}</div>` : '') +
    `<h3 class="b-title" lang="en">${escape(e.title)}</h3>${note}` +
    (foot ? `<div class="b-foot">${foot}</div>` : '') +
    '</article>';
}

const empty = (text, link) => `<div class="f-card b-empty"><p>${escape(text)}</p>${link ?? ''}</div>`;

/** The known issues page's board ([links.feedback]: where a new bug is reported). */
export function knownIssuesHtml(board, t, { now = Date.now(), locale = 'en-US', links = {} } = {}) {
  const { groups, fixed } = knownIssues(board, now);
  const report = links.feedback ? `<a class="small" href="${escape(links.feedback)}">${escape(say(t, 'Something wrong? Tell PokeDaisy about it.'))}</a>` : '';
  let html = '';
  if (groups.length === 0) {
    html += empty(say(t, 'No known issues right now.'), report);
  } else {
    for (const g of groups) {
      const title = g.version ? say(t, 'Seen in {version}', { version: g.version }) : say(t, 'Other versions');
      html += `<section class="b-group"><h2 class="b-head pf">${escape(title)} <span class="b-count">${g.entries.length}</span></h2>` +
        `<div class="b-list">${g.entries.map((e) => entryHtml(e, t, { page: 'known_issues', workaround: true, type: false })).join('')}</div></section>`;
    }
  }
  if (fixed.length > 0) {
    html += `<section class="b-group b-fixed"><h2 class="b-head pf">${escape(say(t, 'Recently fixed'))} <span class="b-count">${fixed.length}</span></h2><ul class="f-card b-fixed-list">` +
      fixed.map((e) => {
        const state = stateOf(e, t, 'known_issues');
        return `<li id="${escape(`e-${e.id}`)}"><span class="b-fixed-title" lang="en">${escape(e.title)}</span>` +
          `<span class="b-fixed-meta">${state ? `<span class="chip f-${state[1]}">${escape(state[0])}</span>` : ''}` +
          `<span class="tiny muted">${escape(dateText(closedOf(e), locale))}</span>${discuss(e, t)}</span></li>`;
      }).join('') + '</ul></section>';
  }
  return html;
}

/** The roadmap page's board ([links.feedback]: where an idea or a game is asked for). */
export function roadmapHtml(board, t, { now = Date.now(), links = {} } = {}) {
  const r = roadmap(board, now);
  const ask = links.feedback ? `<a class="small" href="${escape(links.feedback)}">${escape(say(t, 'Have an idea or a game you want? Ask for it.'))}</a>` : '';
  const any = r.requested.length + r.planned.length + r.inProgress.length + r.coming.length + r.shipped.length + r.wontDo.length;
  if (any === 0) return empty(say(t, 'Nothing on the roadmap yet.'), ask);
  let html = '';
  if (r.requested.length > 0) {
    html += `<section class="b-requested"><h2 class="b-head pf">${escape(say(t, 'Most requested'))}</h2><ol class="b-strip">` +
      r.requested.map((e) => `<li class="f-card b-req" id="${escape(`e-${e.id}`)}">` +
        `<span class="b-req-n pf">${e.people}</span>` +
        `<span class="b-req-body"><span class="chip f-chip b-type b-${e.type}">${escape(say(t, TYPE_LABEL[e.type]))}</span>` +
        `<span class="b-req-title" lang="en">${escape(e.title)}</span>${discuss(e, t)}</span></li>`).join('') +
      '</ol></section>';
  }
  const columns = [
    ['planned', say(t, 'PLANNED'), r.planned],
    ['in_progress', say(t, 'IN PROGRESS'), r.inProgress],
    ['coming', r.next ? say(t, 'COMING IN {version}', { version: r.next }) : say(t, 'COMING NEXT'), r.coming],
    ['released', say(t, 'SHIPPED'), r.shipped],
  ];
  html += '<div class="b-columns">' + columns.map(([id, title, list]) =>
    `<section class="b-col b-col-${id}"><h2 class="b-head pf">${escape(title)} <span class="b-count">${list.length}</span></h2>` +
    (list.length > 0
      ? `<div class="b-list">${list.map((e) => entryHtml(e, t, { page: 'roadmap', state: id === 'coming' || id === 'released' })).join('')}</div>`
      : `<p class="b-none small muted">${escape(say(t, 'Nothing here right now.'))}</p>`) +
    '</section>').join('') + '</div>';
  if (r.wontDo.length > 0) {
    html += `<details class="b-wont"><summary class="pf small">${escape(say(t, "Won't do ({n})", { n: r.wontDo.length }))}</summary>` +
      `<div class="b-list">${r.wontDo.map((e) => entryHtml(e, t, { page: 'roadmap' })).join('')}</div></details>`;
  }
  if (ask) html += `<p class="b-ask">${ask}</p>`;
  return html;
}
