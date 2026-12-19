#!/usr/bin/env node
// The owner's tool for the game requests page (/game-requests/, website/README.md's "Game requests"): adds games, sets
// each platform's count (the request form, Discord, GitHub, GitLab, Reddit: never the page's own votes), the version a
// game is planned for and what it links to once supported. Writes Firestore directly as the owner, with the Mac's gcloud
// application default credentials (`gcloud auth application-default login`, quota project pokedaisy) and the
// firebase-admin of website/functions (`npm ci --prefix functions` once). Nothing here is deployed.
//
//   node scripts/game-requests.mjs list
//   node scripts/game-requests.mjs add "Pokemon Journey" --system gba [--id journey] [--planned 1.7.2] [--discord 14 ...]
//   node scripts/game-requests.mjs set journey --discord 14 --github +2 --planned 1.7.2   (+n adds to what's there)
//   node scripts/game-requests.mjs set journey --planned none --name "Pokemon Journey"
//   node scripts/game-requests.mjs link journey --game "Pokémon Journey" | --kit official.journey | --page journey | --game none
//   node scripts/game-requests.mjs sync [--write]          (links games whose name is a supported title or an official kit)
//   node scripts/game-requests.mjs import requests.json [--write]
//   node scripts/game-requests.mjs hide journey | show journey
//   node scripts/game-requests.mjs merge journey-v2 journey     (adds the first's counts to the second, hides the first)
//
// `import` takes [{ id?, name, system?, plannedIn?, counts: { form, discord, github, gitlab, reddit } }] and sets those
// counts as they are (the hub's numbers, gathered by hand or by Claude from the project hub); without --write it only
// prints what it would do. A name that is (or contains) a blocked game's title (the app's BlockedGames.kt) is refused.
import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { ADMIN_PLATFORMS, SYSTEMS, GAME_ID, adminFields, publicList } from '../functions/game-requests.js';
import { blockedTitles, isBlocked, matchKit, matchTitle, slugOf, supportedTitles } from '../src/lib/gameRequests.js';

const PROJECT = 'pokedaisy';
const here = (p) => new URL(p, import.meta.url);
const compat = JSON.parse(readFileSync(here('../src/data/compat.json'), 'utf8'));
const blocked = blockedTitles(readFileSync(here('../../shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/BlockedGames.kt'), 'utf8'));
const titles = supportedTitles(compat);

const die = (m) => { console.error(`game-requests: ${m}`); process.exit(1); };

/** --key value pairs and bare words. */
function parseArgs(argv) {
  const words = [];
  const opts = {};
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a.startsWith('--')) {
      const key = a.slice(2);
      const next = argv[i + 1];
      if (next === undefined || next.startsWith('--')) opts[key] = true;
      else { opts[key] = next; i++; }
    } else words.push(a);
  }
  return { words, opts };
}

async function firestore() {
  const require = createRequire(here('../functions/package.json'));
  let admin;
  try {
    admin = { app: require('firebase-admin/app'), fs: require('firebase-admin/firestore') };
  } catch {
    die('firebase-admin not found: run `npm ci --prefix functions` in website/ first');
  }
  process.env.GOOGLE_CLOUD_PROJECT ??= PROJECT;
  admin.app.initializeApp({ credential: admin.app.applicationDefault(), projectId: PROJECT });
  return { db: admin.fs.getFirestore(), FieldValue: admin.fs.FieldValue };
}

const checkName = (name) => {
  if (isBlocked(name, blocked)) die(`"${name}" is a blocked game: it can't be listed`);
};

/** The counts given as options: { set: { platform: n }, add: { platform: n } } (+n adds). */
function countOpts(opts) {
  const set = {};
  const add = {};
  for (const p of ADMIN_PLATFORMS) {
    if (!(p in opts)) continue;
    const m = /^(\+)?(\d{1,9})$/.exec(String(opts[p]));
    if (!m) die(`--${p}: a whole number, or +n to add`);
    (m[1] ? add : set)[p] = Number(m[2]);
  }
  if ('votes' in opts) die("--votes: the page's votes are only counted by the page");
  return { set, add };
}

/** The non-count fields given as options, for adminFields. */
function fieldOpts(opts) {
  const change = {};
  if (opts.name !== undefined) { checkName(opts.name); change.name = opts.name; }
  if (opts.system !== undefined) change.system = opts.system;
  if (opts.planned !== undefined) change.plannedIn = opts.planned === 'none' ? null : opts.planned;
  return change;
}

const pad = (s, n) => String(s).padEnd(n).slice(0, n);

async function main() {
  const [cmd, ...rest] = process.argv.slice(2);
  const { words, opts } = parseArgs(rest);
  if (!cmd || cmd === 'help' || opts.help) {
    console.log(readFileSync(new URL(import.meta.url), 'utf8').split('\n').filter((l) => l.startsWith('//')).slice(0, 22).join('\n'));
    return;
  }
  const { db, FieldValue } = await firestore();
  const col = db.collection('gameRequests');
  const now = FieldValue.serverTimestamp();

  if (cmd === 'list') {
    const snap = await col.get();
    const all = snap.docs.map((d) => [d.id, d.data()]);
    const shown = publicList(all).games;
    for (const g of shown) {
      const state = g.links.kit ? `kit ${g.links.kit}` : g.links.game ? `supported: ${g.links.game}` : g.plannedIn ? `planned ${g.plannedIn}` : '';
      console.log(`${pad(g.total, 6)} ${pad(g.id, 34)} ${pad(g.system, 5)} ${ADMIN_PLATFORMS.concat('votes').map((p) => `${p} ${g.counts[p]}`).join(' · ')}  ${state}`);
    }
    const hidden = all.filter(([, d]) => d.hidden).map(([id]) => id);
    if (hidden.length) console.log(`hidden: ${hidden.join(', ')}`);
    return;
  }

  if (cmd === 'add') {
    const name = words[0] ?? die('add "<name>" --system <system>');
    checkName(name);
    const id = opts.id ?? slugOf(name);
    if (!GAME_ID.test(id)) die(`"${id}" isn't a valid id: give one with --id`);
    if (!SYSTEMS.includes(opts.system)) die(`--system: one of ${SYSTEMS.join(', ')}`);
    const { set, add } = countOpts(opts);
    if (Object.keys(add).length) die('add: give counts as numbers, not +n');
    const fields = adminFields({ ...fieldOpts({ ...opts, name: undefined }), name, system: opts.system });
    const counts = Object.fromEntries(['votes', ...ADMIN_PLATFORMS].map((p) => [p, set[p] ?? 0]));
    const title = matchTitle(name, titles, compat);
    if (title) console.log(`note: "${name}" is already supported as "${title}" (link it with: link ${id} --game "${title}")`);
    await col.doc(id).create({ ...fields, counts, links: {}, hidden: false, createdAt: now, updatedAt: now });
    console.log(`added ${id}`);
    return;
  }

  if (cmd === 'set') {
    const id = words[0] ?? die('set <id> --<platform> n ...');
    const ref = col.doc(id);
    const { set, add } = countOpts(opts);
    await db.runTransaction(async (t) => {
      const snap = await t.get(ref);
      if (!snap.exists) die(`no game ${id}`);
      const have = snap.data().counts ?? {};
      for (const [p, n] of Object.entries(add)) set[p] = (Number(have[p]) || 0) + n;
      const fields = adminFields({ ...fieldOpts(opts), ...(Object.keys(set).length ? { counts: set } : {}) });
      if (!Object.keys(fields).length) die('nothing to set');
      t.update(ref, { ...fields, updatedAt: now });
      console.log(`${id}: ${Object.entries(fields).map(([k, v]) => `${k} = ${v}`).join(', ')}`);
    });
    return;
  }

  if (cmd === 'link') {
    const id = words[0] ?? die('link <id> --game "<title>" | --kit <id> | --page <slug>');
    const links = {};
    if (opts.game !== undefined) {
      if (opts.game === 'none') links.game = null;
      else {
        const title = matchTitle(opts.game, titles, compat);
        if (!title && !opts.force) die(`"${opts.game}" isn't a supported title in this build's compat.json (--force to link it anyway, e.g. a beta's)`);
        links.game = title ?? opts.game;
      }
    }
    if (opts.kit !== undefined) links.kit = opts.kit === 'none' ? null : opts.kit;
    if (opts.page !== undefined) links.page = opts.page === 'none' ? null : opts.page;
    const fields = adminFields({ links });
    if (!Object.keys(fields).length) die('nothing to link');
    await col.doc(id).update({ ...fields, updatedAt: now });
    console.log(`${id}: ${JSON.stringify(fields)} (a linked game stops taking votes)`);
    return;
  }

  if (cmd === 'sync') {
    let catalog = JSON.parse(readFileSync(here('../src/data/kits.json'), 'utf8'));
    try {
      const r = await fetch('https://pokedaisy.com/api/kits/v1/kits.json');
      if (r.ok) catalog = await r.json();
    } catch {}
    const snap = await col.get();
    for (const doc of snap.docs) {
      const d = doc.data();
      if (d.hidden || d.links?.game || d.links?.kit) continue;
      const title = matchTitle(d.name, titles, compat);
      const kit = matchKit(d.name, catalog);
      if (!title && !kit) continue;
      const links = kit ? { kit } : { game: title };
      console.log(`${doc.id}: ${JSON.stringify(links)}${opts.write ? '' : ' (dry run: --write to save)'}`);
      if (opts.write) await doc.ref.update({ ...adminFields({ links }), updatedAt: now });
    }
    return;
  }

  if (cmd === 'hide' || cmd === 'show') {
    const id = words[0] ?? die(`${cmd} <id>`);
    await col.doc(id).update({ hidden: cmd === 'hide', updatedAt: now });
    console.log(`${id}: ${cmd === 'hide' ? 'hidden' : 'shown'}`);
    return;
  }

  if (cmd === 'merge') {
    const [from, into] = words;
    if (!from || !into || from === into) die('merge <from> <into>');
    await db.runTransaction(async (t) => {
      const [a, b] = await Promise.all([t.get(col.doc(from)), t.get(col.doc(into))]);
      if (!a.exists || !b.exists) die('both games must exist');
      // Every platform, the page's votes too: one game's requests, written two ways. (The first's voters could vote
      // for the second again: their markers name the first.)
      const inc = {};
      for (const [p, n] of Object.entries(a.data().counts ?? {})) if (Number(n) > 0) inc[`counts.${p}`] = FieldValue.increment(Number(n));
      t.update(b.ref, { ...inc, updatedAt: now });
      t.update(a.ref, { hidden: true, mergedInto: into, updatedAt: now });
    });
    console.log(`${from} merged into ${into} (and hidden)`);
    return;
  }

  if (cmd === 'import') {
    const file = words[0] ?? die('import <file.json> [--write]');
    const rows = JSON.parse(readFileSync(file, 'utf8'));
    if (!Array.isArray(rows)) die('the file must hold a list');
    const plan = rows.map((r, i) => {
      if (!r?.name) die(`row ${i + 1}: no name`);
      checkName(r.name);
      const id = r.id ?? slugOf(r.name);
      if (!GAME_ID.test(id)) die(`row ${i + 1}: "${id}" isn't a valid id`);
      const counts = Object.fromEntries(Object.entries(r.counts ?? {}).filter(([p]) => p !== 'votes'));
      const fields = adminFields({
        name: r.name, ...(r.system ? { system: r.system } : {}), ...('plannedIn' in r ? { plannedIn: r.plannedIn } : {}), counts,
      });
      return { id, fields, title: matchTitle(r.name, titles, compat) };
    });
    for (const p of plan) {
      const snap = await col.doc(p.id).get();
      console.log(`${snap.exists ? 'update' : 'create'} ${p.id}: ${JSON.stringify(p.fields)}${p.title ? `  (supported as "${p.title}": sync links it)` : ''}`);
      if (!opts.write) continue;
      if (snap.exists) await snap.ref.update({ ...p.fields, updatedAt: now });
      else {
        const counts = Object.fromEntries(['votes', ...ADMIN_PLATFORMS].map((x) => [x, p.fields[`counts.${x}`] ?? 0]));
        const rest = Object.fromEntries(Object.entries(p.fields).filter(([k]) => !k.startsWith('counts.')));
        await snap.ref.create({ system: 'other', plannedIn: null, ...rest, counts, links: {}, hidden: false, createdAt: now, updatedAt: now });
      }
    }
    if (!opts.write) console.log('(dry run: --write to save)');
    return;
  }

  die(`unknown command ${cmd}: list, add, set, link, sync, import, hide, show, merge`);
}

main().catch((e) => die(e.message ?? String(e)));
