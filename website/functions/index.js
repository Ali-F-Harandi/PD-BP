// Posts each website feedback submission (Firestore `feedback/{id}`, written by src/pages/feedback.astro
// under firestore.rules) on lidor30/pokedaisy, in the matching form's layout and labels: a game request or an
// idea as a discussion in its category (Game requests / Ideas), a bug as an issue. The submission is checked
// again here (the rules can't read every limit), one with lots of links is held back as likely spam, and the
// result is written onto the document: `issue` / `discussion` (number + url) or `status` ('held' / 'invalid'
// / 'failed'). The sender's contact never leaves Firestore.
//
// Needs the Blaze plan and a fine-grained GitHub token on that one repository with Issues: read and write
// and Discussions: read and write:
//   firebase functions:secrets:set GITHUB_TOKEN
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
import { clean, validate, linkCount, toPost } from './feedback-form.js';
import { SHARDS, filesOrigin, parseDownload, filePath, fileKey, sumShards, parseKitDownload, kitFilePath, KIT_CATALOG_URL, cleanCatalog, FILES_ORIGIN } from './downloads.js';
import {
  MAX_BYTES, decodeMeta, cleanMeta, isZip, newCode, clientIp, limitKey, rateWindow, reportCutoff, limitCutoff, objectPath,
} from './bug-reports.js';

initializeApp();

const GITHUB_TOKEN = defineSecret('GITHUB_TOKEN');
const OWNER = 'lidor30';
const NAME = 'pokedaisy';
/** More links than this in one submission: held for a look in the console instead of posted. */
const MAX_LINKS = 3;

export const feedbackToGithub = onDocumentCreated(
  { document: 'feedback/{id}', secrets: [GITHUB_TOKEN], region: 'us-central1', maxInstances: 2 },
  async (event) => {
    const snap = event.data;
    if (!snap) return;
    const data = snap.data();
    const sub = clean(data.kind, data.values ?? {});
    const done = (fields) => snap.ref.update({ ...fields, processedAt: FieldValue.serverTimestamp() });
    if (!sub || Object.keys(validate({ ...sub, contact: '' })).length) return done({ status: 'invalid' });
    if (linkCount(sub) > MAX_LINKS) return done({ status: 'held' });
    const post = toPost(sub);
    try {
      if (post.category) {
        const created = await createDiscussion(post);
        return done({ discussion: { number: created.number, url: created.url } });
      }
      const { title, body, labels } = post;
      const created = await github(`https://api.github.com/repos/${OWNER}/${NAME}/issues`, { title, body, labels });
      return done({ issue: { number: created.number, url: created.html_url } });
    } catch (e) {
      logger.error('feedback: not posted', { id: event.params.id, error: String(e) });
      return done({ status: 'failed' });
    }
  },
);

async function github(url, body) {
  const res = await fetch(url, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${GITHUB_TOKEN.value()}`,
      Accept: 'application/vnd.github+json',
      'X-GitHub-Api-Version': '2022-11-28',
      'User-Agent': 'pokedaisy-feedback',
    },
    body: JSON.stringify(body),
  });
  if (!res.ok) throw new Error(`GitHub ${res.status}: ${(await res.text()).slice(0, 300)}`);
  return res.json();
}

async function graphql(query, variables) {
  const answer = await github('https://api.github.com/graphql', { query, variables });
  if (answer.errors?.length) throw new Error(`GitHub GraphQL: ${JSON.stringify(answer.errors).slice(0, 300)}`);
  return answer.data;
}

/** A discussion in `post.category` (by slug), labelled like the form. A label that doesn't take isn't a failure. */
async function createDiscussion(post) {
  const { repository: repo } = await graphql(
    `query($owner: String!, $name: String!, $slug: String!, $label: String!) {
      repository(owner: $owner, name: $name) { id discussionCategory(slug: $slug) { id } label(name: $label) { id } }
    }`,
    { owner: OWNER, name: NAME, slug: post.category, label: post.labels[0] ?? '' },
  );
  if (!repo?.discussionCategory) throw new Error(`no discussion category '${post.category}'`);
  const { createDiscussion: { discussion } } = await graphql(
    `mutation($repo: ID!, $category: ID!, $title: String!, $body: String!) {
      createDiscussion(input: { repositoryId: $repo, categoryId: $category, title: $title, body: $body }) {
        discussion { id number url }
      }
    }`,
    { repo: repo.id, category: repo.discussionCategory.id, title: post.title, body: post.body },
  );
  if (repo.label) {
    await graphql(
      `mutation($id: ID!, $labels: [ID!]!) { addLabelsToLabelable(input: { labelableId: $id, labelIds: $labels }) { clientMutationId } }`,
      { id: discussion.id, labels: [repo.label.id] },
    ).catch((e) => logger.warn('feedback: discussion not labelled', { number: discussion.number, error: String(e) }));
  }
  return discussion;
}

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
