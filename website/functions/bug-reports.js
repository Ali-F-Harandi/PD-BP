// In-app bug reports (docs/plans/bug-reports.md, phase 2): the app zips its logs and POSTs them to
// /api/bug-reports/v1 (a Hosting rewrite to the `bugReports` function in index.js), which stores the zip in Cloud
// Storage (`bug-reports/<code>.zip`, no public access), a few fields about it in Firestore (`bugReports/<code>`, no
// client access) and answers with a short code the player pastes in Discord or the feedback form. Nothing in a report
// is trusted: the zip is stored as bytes, never opened here, and the header's fields are cleaned below. The player's
// address is never stored: the per-address limits are kept under a hash of it. Pure helpers here, tested by
// website/test/bug-reports.test.js; website/README.md's "Bug reports" has the whole contract.
import { createHash, randomBytes } from 'node:crypto';

/** The largest zip taken: 2 MiB. */
export const MAX_BYTES = 2 * 1024 * 1024;
/** The largest X-PokeDaisy-Meta, decoded. */
export const META_MAX = 2048;
/** The longest string kept from the meta header, in characters. */
export const TEXT_MAX = 80;
export const PLATFORMS = ['android', 'linux', 'windows', 'macos', 'ios', '3ds'];
export const KINDS = ['picture', 'sound', 'controls', 'crash', 'save', 'other'];
/** The meta header's string fields beside `platform` and `kind` (all optional). */
const TEXT_KEYS = ['app', 'device', 'os', 'game', 'core'];

/** The code's letters and digits: no 0 / O, 1 / I. 32 of them, so a random byte's low 5 bits pick one evenly. */
export const ALPHABET = '23456789ABCDEFGHJKLMNPQRSTUVWXYZ';
export const CODE_LENGTH = 6;
export const CODE = /^PD-[2-9A-HJ-NP-Z]{6}$/;

/** At most this many reports per address in an hour / a day. */
export const PER_HOUR = 5;
export const PER_DAY = 20;
const HOUR = 3600_000;
const DAY = 24 * HOUR;
/** Reports are deleted after this many days, the limit counters after this many. */
export const REPORT_DAYS = 90;
export const LIMIT_DAYS = 2;
/** Mixed into the address before hashing, so a limit document's id isn't a plain hash of an address. The repo is
 *  public, so this isn't a secret: what keeps addresses private is that none is stored and the counters go in 2 days. */
export const PEPPER = 'pokedaisy-bug-reports-v1:9f3c1e7a52b84d06';

/** A new code, `PD-` + 6 of [ALPHABET]; [random] (n) gives n random bytes (crypto's by default). */
export function newCode(random = randomBytes) {
  const bytes = random(CODE_LENGTH);
  let out = 'PD-';
  for (let i = 0; i < CODE_LENGTH; i++) out += ALPHABET[bytes[i] & 31];
  return out;
}

/** Whether the body is a zip: it starts with a local file header, PK\x03\x04. */
export function isZip(body) {
  return !!body && body.length >= 4 && body[0] === 0x50 && body[1] === 0x4b && body[2] === 0x03 && body[3] === 0x04;
}

/** X-PokeDaisy-Meta decoded: base64url (padding allowed) of a UTF-8 JSON object of at most META_MAX bytes, else null. */
export function decodeMeta(header) {
  if (typeof header !== 'string') return null;
  const s = header.trim();
  if (!s || s.length > Math.ceil((META_MAX * 4) / 3) + 2 || !/^[A-Za-z0-9_-]+={0,2}$/.test(s)) return null;
  const bytes = Buffer.from(s.replace(/=+$/, ''), 'base64url');
  if (!bytes.length || bytes.length > META_MAX) return null;
  let text;
  try { text = new TextDecoder('utf-8', { fatal: true }).decode(bytes); } catch { return null; }
  let value;
  try { value = JSON.parse(text); } catch { return null; }
  return value && typeof value === 'object' && !Array.isArray(value) ? value : null;
}

/** A string made safe to keep: control / format characters and lone surrogates out, trimmed, at most TEXT_MAX characters. */
export function cleanText(v) {
  if (typeof v !== 'string') return '';
  const s = v.replace(/[\p{Cc}\p{Cf}\p{Cs}\p{Zl}\p{Zp}]/gu, '').trim();
  return [...s].slice(0, TEXT_MAX).join('').trim();
}

/**
 * The fields kept from a [decodeMeta]d object: v (1), platform and kind from their lists (all three required),
 * build when it's a whole number, and the optional strings cleaned; anything else dropped. Null when a required
 * one is missing or wrong.
 */
export function cleanMeta(raw) {
  if (!raw || typeof raw !== 'object' || raw.v !== 1) return null;
  const platform = cleanText(raw.platform);
  const kind = cleanText(raw.kind);
  if (!PLATFORMS.includes(platform) || !KINDS.includes(kind)) return null;
  const meta = { v: 1, platform, kind };
  if (Number.isSafeInteger(raw.build) && raw.build >= 0) meta.build = raw.build;
  for (const key of TEXT_KEYS) {
    const v = cleanText(raw[key]);
    if (v) meta[key] = v;
  }
  return meta;
}

const IP = /^[0-9A-Fa-f:.]{2,45}$/;
/**
 * The sender's address, for the limits only: Cloudflare's cf-connecting-ip when it's there (the site is behind
 * Cloudflare), else x-forwarded-for's first entry, else the request's own. [headers] keys are lower case.
 */
export function clientIp(headers = {}, reqIp = '') {
  const pick = (v) => (Array.isArray(v) ? v[0] : v);
  const cf = String(pick(headers['cf-connecting-ip']) ?? '').trim();
  if (IP.test(cf)) return cf;
  const xff = String(pick(headers['x-forwarded-for']) ?? '').split(',')[0].trim();
  if (IP.test(xff)) return xff;
  return String(reqIp ?? '').trim() || 'unknown';
}

/** The limit document's id for an address: the first 32 hex digits of sha256(ip + pepper). */
export function limitKey(ip, pepper = PEPPER) {
  return createHash('sha256').update(String(ip) + pepper).digest('hex').slice(0, 32);
}

/**
 * The limit counters after one more report at [now] (ms): `{ allowed, next }`. [doc] is the stored
 * `{ hour, hourCount, day, dayCount }` (null for a first report): `hour` / `day` are the UTC hour / day numbers
 * since 1970, and a counter starts again at 0 in a new one. When it isn't allowed, `next` is the doc unchanged.
 */
export function rateWindow(doc, now = Date.now()) {
  const hour = Math.floor(now / HOUR);
  const day = Math.floor(now / DAY);
  const hourCount = doc && doc.hour === hour ? Number(doc.hourCount) || 0 : 0;
  const dayCount = doc && doc.day === day ? Number(doc.dayCount) || 0 : 0;
  const allowed = hourCount < PER_HOUR && dayCount < PER_DAY;
  const next = allowed ? { hour, hourCount: hourCount + 1, day, dayCount: dayCount + 1 } : { hour, hourCount, day, dayCount };
  return { allowed, next };
}

/** Reports created before this (ms) are deleted. */
export const reportCutoff = (now = Date.now()) => now - REPORT_DAYS * DAY;
/** Limit documents last written before this (ms) are deleted. */
export const limitCutoff = (now = Date.now()) => now - LIMIT_DAYS * DAY;

/** The Storage object of a report. */
export const objectPath = (code) => `bug-reports/${code}.zip`;
