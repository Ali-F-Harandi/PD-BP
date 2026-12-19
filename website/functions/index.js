// Checks each website feedback submission (Firestore `feedback/{id}`, written by src/pages/feedback.astro
// under firestore.rules) and stamps it: `status` 'received', or 'held' (lots of links, likely spam) / 'invalid'
// (the rules can't read every limit), plus `processedAt`, which the project hub's sync reads new submissions by.
// Nothing is posted anywhere: submissions stay in Firestore and the project hub picks them up. (Until 2026-12 this
// posted them on GitHub with a personal token; that went with the old account. The export keeps its name so a
// deploy replaces the running function in place.) The sender's contact never leaves Firestore.
//
//   firebase deploy --only functions:default   (this codebase alone: the cloud's functions are the private cloud
//   repo's own codebase, `cloud`; Firestore's rules are deployed from there too)
import { onDocumentCreated } from 'firebase-functions/v2/firestore';
import { onRequest } from 'firebase-functions/v2/https';
import { onSchedule } from 'firebase-functions/v2/scheduler';
import { defineSecret } from 'firebase-functions/params';
import { logger } from 'firebase-functions';
import { initializeApp } from 'firebase-admin/app';
import { FieldValue, Timestamp, getFirestore } from 'firebase-admin/firestore';
import { getStorage } from 'firebase-admin/storage';
import { clean, validate, linkCount } from './feedback-form.js';
import { SHARDS, filesOrigin, parseDownload, filePath, fileKey, sumShards, parseKitDownload, kitFilePath, KIT_CATALOG_URL, cleanCatalog, FILES_ORIGIN } from './downloads.js';
import {
  MAX_BYTES, decodeMeta, cleanMeta, isZip, newCode, clientIp, limitKey, rateWindow, reportCutoff, limitCutoff, objectPath,
} from './bug-reports.js';
import {
  parseVote, voteOriginAllowed, voteDocs, decideVote, voteAnswer, countsOf, publicList, ipCutoff, limitCutoff as voteLimitCutoff,
} from './game-requests.js';

initializeApp();

/** The game requests' vote salt (game-requests.js' ipKey): a long random value, set once with
 *  `firebase functions:secrets:set VOTE_SALT`. Changing it lets every address vote again. */
const VOTE_SALT = defineSecret('VOTE_SALT');
/** More links than this in one submission: held for a look before anyone answers it. */
const MAX_LINKS = 3;

export const feedbackToGithub = onDocumentCreated(
  { document: 'feedback/{id}', region: 'us-central1', maxInstances: 2 },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const data = snap.data();
    const sub = clean(data.kind, data.values ?? {});
    const done = (fields) => snap.ref.update({ ...fields, processedAt: FieldValue.serverTimestamp() });
    if (!sub || Object.keys(validate({ ...sub, contact: '' })).length) return done({ status: 'invalid' });
    if (linkCount(sub) > MAX_LINKS) return done({ status: 'held' });
    return done({ status: 'received' });
  },
);

// The download counter (downloads.js): /dl/<tag>/<file> counts and redirects to the file, /api/downloads/v1/count.json
// sums the counts. Both are Hosting rewrites to this one function (firebase.json).
/** Where downloads go now: FILES_ORIGIN, or the r2.dev fallback while it lasts (downloads.js). */
const files = () => process.env.FILES_ORIGIN || filesOrigin();
/** Whether a release file is in the bucket, by a HEAD of it, remembered a while per instance. */
const seen = new Map();
async function inBucket(path, origin = files()) {
  const hit = seen.get(path);
  if (hit && Date.now() - hit.at < 10 * 60_000) return hit.ok;
  let ok = false;
  try { ok = (await fetch(origin + path, { method: 'HEAD', redirect: 'manual' })).status === 200; } catch {}
  seen.set(path, { ok, at: Date.now() });
  return ok;
}

export const downloads = onRequest({ region: 'us-central1', maxInstances: 10, concurrency: 80 }, async (req, res) => {
  if (req.path === '/api/downloads/v1/count.json') {
    try {
      const snap = await getFirestore().collection('downloadCounts').get();
      const sum = sumShards(snap.docs.map((d) => d.data()));
      res.set('Cache-Control', 'public, max-age=60, s-maxage=300');
      // packs: the app's downloadable cores, by file (3DS / PC), outside the site's count; kits: the official game
      // kits' downloads by kit id and who asked (site / app / auto), outside it too.
      res.json({ site: sum.total, tags: sum.tags, files: sum.files, packs: sum.packs, kits: sum.kits });
    } catch (e) {
      logger.error('download count', e);
      res.set('Cache-Control', 'no-store').status(503).json({ error: 'unavailable' });
    }
    return;
  }
  if (req.path === '/api/kits/v1/kits.json') {
    // The official game kits' catalog (scripts/kits_catalog.py) from the bucket, for the site's GAME KITS page and ROM
    // check: kits published between releases show without a site deploy.
    try {
      const r = await fetch(KIT_CATALOG_URL, { headers: { Accept: 'application/json' } });
      const cat = r.ok ? cleanCatalog(await r.json()) : null;
      if (!cat) throw new Error(`catalog: ${r.status}`);
      res.set('Cache-Control', 'public, max-age=300, s-maxage=300');
      res.json(cat);
    } catch (e) {
      logger.warn('kit catalog', String(e));
      res.set('Cache-Control', 'no-store').status(503).json({ error: 'unavailable' });
    }
    return;
  }
  const kit = parseKitDownload(req.path, req.query);
  if (kit) {
    res.set('Cache-Control', 'no-store');
    const path = kitFilePath(kit);
    // Kits are always on dl.pokedaisy.com (never the old Hosting copy). Counted like a release file: GET only, and
    // only once the file is known to be in the bucket.
    if (req.method === 'GET' && await inBucket(path, FILES_ORIGIN)) {
      const shard = getFirestore().collection('downloadCounts').doc(String(Math.floor(Math.random() * SHARDS)));
      try {
        await shard.set({ kits: { [kit.id]: { [kit.via]: FieldValue.increment(1) } } }, { merge: true });
      } catch (e) { logger.error('kit download count', e); }
    }
    res.redirect(302, FILES_ORIGIN + path);
    return;
  }
  const dl = parseDownload(req.path);
  res.set('Cache-Control', 'no-store');
  if (!dl) { res.status(404).send('Not found'); return; }
  const path = filePath(dl);
  // The download never waits on a failed count: the file is served whatever happens here.
  // Only a real download counts (a HEAD, a link checker's look, doesn't).
  if (req.method === 'GET' && dl.counts && await inBucket(path)) {
    const shard = getFirestore().collection('downloadCounts').doc(String(Math.floor(Math.random() * SHARDS)));
    try {
      await shard.set(dl.pack
        ? { packs: { [fileKey(dl)]: FieldValue.increment(1) } }
        : { total: FieldValue.increment(1), files: { [fileKey(dl)]: FieldValue.increment(1) } }, { merge: true });
    } catch (e) { logger.error('download count', e); }
  }
  res.redirect(302, files() + path);
});

// In-app bug reports (bug-reports.js, website/README.md's "Bug reports"): POST /api/bug-reports/v1 (a Hosting rewrite
// to this function, firebase.json) with the zip as the body and X-PokeDaisy-Meta, answered with { code }. The zip goes
// into the project's default bucket as bug-reports/<code>.zip, its fields into bugReports/<code>; the address only as
// a hash, for the limits (bugReportLimits/<hash>). Firestore's rules give clients neither collection, and the cloud
// repo's Storage rules must keep bug-reports/ closed: only this function (as admin) and the developer read them.
export const bugReports = onRequest(
  { region: 'us-central1', maxInstances: 5, concurrency: 20, memory: '256MiB', timeoutSeconds: 60 },
  async (req, res) => {
    res.set('Cache-Control', 'no-store');
    const fail = (status, error) => { res.status(status).json({ error }); };
    if (req.method === 'OPTIONS') { res.status(204).end(); return; }
    if (req.method !== 'POST') { res.set('Allow', 'POST, OPTIONS'); return fail(405, 'method_not_allowed'); }
    if (Number(req.get('content-length')) > MAX_BYTES) return fail(413, 'too_large');
    const body = req.rawBody;
    if (!body || !body.length) return fail(400, 'bad_request');
    if (body.length > MAX_BYTES) return fail(413, 'too_large');
    const meta = cleanMeta(decodeMeta(req.get('x-pokedaisy-meta')));
    if (!meta || !isZip(body)) return fail(400, 'bad_request');

    const db = getFirestore();
    try {
      const limit = db.collection('bugReportLimits').doc(limitKey(clientIp(req.headers, req.ip)));
      const allowed = await db.runTransaction(async (t) => {
        const snap = await t.get(limit);
        const { allowed, next } = rateWindow(snap.exists ? snap.data() : null, Date.now());
        if (allowed) t.set(limit, { ...next, updatedAt: FieldValue.serverTimestamp() });
        return allowed;
      });
      if (!allowed) return fail(429, 'rate_limited');
    } catch (e) {
      logger.error('bug report: limit', { error: String(e) });
      return fail(503, 'unavailable');
    }

    // A fresh code: the document's create() fails on one already taken, so try a few.
    let code = null;
    try {
      for (let tries = 0; tries < 5 && !code; tries++) {
        const candidate = newCode();
        try {
          await db.collection('bugReports').doc(candidate).create({
            ...meta, code: candidate, createdAt: FieldValue.serverTimestamp(), size: body.length, status: 'new',
          });
          code = candidate;
        } catch (e) {
          if (e?.code !== 6 && !/already exists/i.test(String(e?.message))) throw e;   // 6 = ALREADY_EXISTS
        }
      }
    } catch (e) {
      logger.error('bug report: not recorded', { error: String(e) });
      return fail(503, 'unavailable');
    }
    if (!code) { logger.error('bug report: no free code'); return fail(503, 'unavailable'); }

    try {
      await getStorage().bucket().file(objectPath(code)).save(body, {
        resumable: false,
        contentType: 'application/zip',
        metadata: { contentType: 'application/zip', cacheControl: 'private, no-store' },
        preconditionOpts: { ifGenerationMatch: 0 },
      });
    } catch (e) {
      logger.error('bug report: not stored', { code, error: String(e) });
      await db.collection('bugReports').doc(code).delete().catch(() => {});
      return fail(503, 'unavailable');
    }
    logger.info('bug report', { code, size: body.length, platform: meta.platform, kind: meta.kind, app: meta.app });
    res.status(201).json({ code });
  },
);

// Every day: reports older than 90 days go (their document and their zip, and any zip left without a document),
// and limit counters not written for 2 days.
export const bugReportsCleanup = onSchedule(
  { schedule: 'every day 04:30', timeZone: 'UTC', region: 'us-central1', timeoutSeconds: 540 },
  async () => {
    const db = getFirestore();
    const bucket = getStorage().bucket();
    const now = Date.now();
    const oldReports = Timestamp.fromMillis(reportCutoff(now));
    let reports = 0, files = 0, limits = 0;
    for (;;) {
      const snap = await db.collection('bugReports').where('createdAt', '<', oldReports).limit(200).get();
      if (snap.empty) break;
      for (const doc of snap.docs) {
        await bucket.file(objectPath(doc.id)).delete({ ignoreNotFound: true });
        await doc.ref.delete();
        reports++;
      }
    }
    let pageToken;
    do {
      const [found, next] = await bucket.getFiles({ prefix: 'bug-reports/', maxResults: 500, autoPaginate: false, pageToken });
      for (const f of found) {
        const created = Date.parse(f.metadata?.timeCreated ?? '');
        if (Number.isFinite(created) && created < reportCutoff(now)) { await f.delete({ ignoreNotFound: true }); files++; }
      }
      pageToken = next?.pageToken;
    } while (pageToken);
    const oldLimits = Timestamp.fromMillis(limitCutoff(now));
    for (;;) {
      const snap = await db.collection('bugReportLimits').where('updatedAt', '<', oldLimits).limit(400).get();
      if (snap.empty) break;
      const batch = db.batch();
      for (const doc of snap.docs) batch.delete(doc.ref);
      await batch.commit();
      limits += snap.size;
    }
    logger.info('bug reports cleanup', { reports, files, limits });
  },
);

// The most requested games (game-requests.js, website/README.md's "Game requests"): GET /api/game-requests/v1/list.json
// lists them, POST /api/game-requests/v1/vote counts (or takes back) one visitor's vote. Both are Hosting rewrites to this
// function (firebase.json). Every collection it uses is closed to clients (firestore.rules); the owner sets everything
// but the votes with scripts/game-requests.mjs.
export const gameRequests = onRequest(
  { region: 'us-central1', maxInstances: 5, concurrency: 40, memory: '256MiB', secrets: [VOTE_SALT] },
  async (req, res) => {
    const db = getFirestore();
    if (req.path === '/api/game-requests/v1/list.json') {
      if (req.method !== 'GET' && req.method !== 'HEAD') { res.set('Allow', 'GET').status(405).json({ error: 'method_not_allowed' }); return; }
      try {
        const snap = await db.collection('gameRequests').get();
        res.set('Cache-Control', 'public, max-age=30, s-maxage=60');
        res.json(publicList(snap.docs.map((d) => [d.id, d.data()])));
      } catch (e) {
        logger.error('game requests: list', { error: String(e) });
        res.set('Cache-Control', 'no-store').status(503).json({ error: 'unavailable' });
      }
      return;
    }
    res.set('Cache-Control', 'no-store');
    if (!/^\/api\/game-requests\/v1\/vote\/?$/.test(req.path)) { res.status(404).json({ error: 'not_found' }); return; }
    if (req.method === 'OPTIONS') { res.status(204).end(); return; }
    if (req.method !== 'POST') { res.set('Allow', 'POST, OPTIONS').status(405).json({ error: 'method_not_allowed' }); return; }
    if (!voteOriginAllowed(req.get('origin'))) { res.status(403).json({ error: 'forbidden' }); return; }
    const vote = parseVote(req.body);
    if (!vote) { res.status(400).json({ error: 'bad_request' }); return; }
    const paths = voteDocs(vote.game, vote.device, clientIp(req.headers, req.ip), VOTE_SALT.value());
    try {
      const [status, body] = await db.runTransaction(async (t) => {
        const [game, device, ip, limit] = await Promise.all(
          [paths.game, paths.device, paths.ip, paths.limit].map((p) => t.get(db.doc(p))),
        );
        const g = game.exists ? game.data() : null;
        const d = decideVote({
          game: g, deviceVoted: device.exists, ipDoc: ip.exists ? ip.data() : null,
          limitDoc: limit.exists ? limit.data() : null, undo: vote.undo,
        });
        let votes = countsOf(g?.counts).counts.votes;
        const now = FieldValue.serverTimestamp();
        if (d.result === 'added') {
          t.create(db.doc(paths.device), { game: vote.game, at: now });
          t.set(db.doc(paths.ip), { game: vote.game, count: d.ipCount, at: now });
          t.set(db.doc(paths.limit), { ...d.limit, at: now });
          t.update(db.doc(paths.game), { 'counts.votes': FieldValue.increment(1) });
          votes += 1;
        } else if (d.result === 'removed') {
          t.delete(db.doc(paths.device));
          if (ip.exists) t.set(db.doc(paths.ip), { game: vote.game, count: d.ipCount, at: now });
          t.update(db.doc(paths.game), { 'counts.votes': FieldValue.increment(-1) });
          votes = Math.max(0, votes - 1);
        }
        return voteAnswer(d.result, votes);
      });
      res.status(status).json(body);
    } catch (e) {
      logger.error('game requests: vote', { game: vote.game, error: String(e) });
      res.status(503).json({ error: 'unavailable' });
    }
  },
);

// Every day: the address markers older than IP_DAYS (so an address's votes are forgotten after a month: only the
// device's stay) and the hour counters older than LIMIT_DAYS.
export const gameRequestsCleanup = onSchedule(
  { schedule: 'every day 04:45', timeZone: 'UTC', region: 'us-central1', timeoutSeconds: 540 },
  async () => {
    const db = getFirestore();
    const now = Date.now();
    let removed = 0;
    for (const [name, cutoff] of [['gameRequestIpVotes', ipCutoff(now)], ['gameRequestLimits', voteLimitCutoff(now)]]) {
      for (;;) {
        const snap = await db.collection(name).where('at', '<', Timestamp.fromMillis(cutoff)).limit(400).get();
        if (snap.empty) break;
        const batch = db.batch();
        for (const doc of snap.docs) batch.delete(doc.ref);
        await batch.commit();
        removed += snap.size;
      }
    }
    logger.info('game requests cleanup', { removed });
  },
);
