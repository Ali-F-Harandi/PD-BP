// In-app bug reports' pure parts (functions/bug-reports.js): the meta header, the code, the zip check, the address's
// hash and the limits; and that firebase.json and firestore.rules route and close what the function uses.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import {
  ALPHABET, CODE, MAX_BYTES, META_MAX, PER_HOUR, PER_DAY, PLATFORMS, KINDS,
  newCode, isZip, decodeMeta, cleanMeta, cleanText, clientIp, limitKey, rateWindow, reportCutoff, limitCutoff, objectPath,
} from '../functions/bug-reports.js';
import { FORMS, REPORT_CODE, clean, validate } from '../functions/feedback-form.js';

const b64 = (o) => Buffer.from(typeof o === 'string' ? o : JSON.stringify(o)).toString('base64url');
const HOUR = 3600_000;

test('codes: PD- and 6 of the alphabet, every letter reachable, no look-alikes', () => {
  assert.equal(ALPHABET.length, 32);
  assert.doesNotMatch(ALPHABET, /[01IO]/);
  assert.equal(newCode(() => Buffer.from([0, 1, 2, 3, 4, 31])), 'PD-23456Z');
  assert.equal(newCode(() => Buffer.from([32, 33, 255, 224, 8, 16])), 'PD-23Z2AJ', 'only the low 5 bits count');
  const seen = new Set();
  for (let i = 0; i < 2000; i++) {
    const code = newCode();
    assert.match(code, CODE);
    for (const c of code.slice(3)) seen.add(c);
  }
  assert.equal(seen.size, 32);
  assert.equal(String(CODE), String(REPORT_CODE), 'the feedback form takes the same codes');
});

test('the body must be a zip', () => {
  assert.ok(isZip(Buffer.from('PK\x03\x04rest', 'latin1')));
  assert.ok(!isZip(Buffer.from('PK\x05\x06', 'latin1')), 'an empty zip has nothing in it');
  assert.ok(!isZip(Buffer.from('PK')));
  assert.ok(!isZip(Buffer.alloc(0)));
  assert.ok(!isZip(null));
  assert.ok(!isZip(Buffer.from('\x1f\x8b\x08\x00', 'latin1')), 'gzip is not a zip');
  assert.equal(MAX_BYTES, 2_097_152);
});

test('the meta header: base64url JSON, padding allowed, at most 2048 bytes', () => {
  const meta = { v: 1, platform: 'android', kind: 'picture' };
  assert.deepEqual(decodeMeta(b64(meta)), meta);
  assert.deepEqual(decodeMeta(Buffer.from(JSON.stringify(meta)).toString('base64')), meta, 'padded');
  assert.deepEqual(decodeMeta(` ${b64(meta)} `), meta);
  for (const bad of [undefined, '', '!!!', b64('[1,2]'), b64('"x"'), b64('null'), b64('{nope'),
    Buffer.from([0xff, 0xfe, 0x7b, 0x7d]).toString('base64url'), b64({ ...meta, pad: 'x'.repeat(META_MAX) })]) {
    assert.equal(decodeMeta(bad), null, String(bad).slice(0, 40));
  }
  assert.ok(decodeMeta(b64({ ...meta, pad: 'x'.repeat(META_MAX - 60) })), 'just under the limit');
});

test('the meta fields: required ones checked, strings cleaned, the rest dropped', () => {
  const raw = {
    v: 1, app: ' 1.7.0 ', build: 1700, platform: 'android', device: 'AYN Thor\u0000\n', os: 'Android 13', game: 'Pokémon Platinum',
    kind: 'picture', core: 'melonDS', ip: '203.0.113.9', note: 'hi', extra: { a: 1 },
  };
  assert.deepEqual(cleanMeta(raw), {
    v: 1, platform: 'android', kind: 'picture', build: 1700, app: '1.7.0', device: 'AYN Thor', os: 'Android 13', game: 'Pokémon Platinum', core: 'melonDS',
  });
  assert.deepEqual(cleanMeta({ v: 1, platform: '3ds', kind: 'other' }), { v: 1, platform: '3ds', kind: 'other' });
  assert.deepEqual(cleanMeta({ v: 1, platform: 'linux', kind: 'crash', build: 1.5, game: 7, device: '   ' }), { v: 1, platform: 'linux', kind: 'crash' });
  assert.equal(cleanMeta({ v: 2, platform: 'android', kind: 'other' }), null);
  assert.equal(cleanMeta({ v: '1', platform: 'android', kind: 'other' }), null);
  assert.equal(cleanMeta({ v: 1, platform: 'switch', kind: 'other' }), null);
  assert.equal(cleanMeta({ v: 1, platform: 'android', kind: 'boredom' }), null);
  assert.equal(cleanMeta({ v: 1, kind: 'other' }), null);
  assert.equal(cleanMeta(null), null);
  for (const p of PLATFORMS) for (const k of KINDS) assert.ok(cleanMeta({ v: 1, platform: p, kind: k }));
  const long = cleanText('é'.repeat(100));
  assert.equal([...long].length, 80);
  assert.equal(cleanText('a‮b​c\u0007'), 'abc', 'bidi overrides, zero widths and bells go');
  assert.equal([...cleanText('😀'.repeat(90))].length, 80, 'cut by characters, never mid-pair');
});

test('the address: Cloudflare\'s first, then x-forwarded-for, then the request\'s', () => {
  assert.equal(clientIp({ 'cf-connecting-ip': '203.0.113.9', 'x-forwarded-for': '198.51.100.1' }, '10.0.0.1'), '203.0.113.9');
  assert.equal(clientIp({ 'x-forwarded-for': '198.51.100.1, 172.70.1.1' }, '10.0.0.1'), '198.51.100.1');
  assert.equal(clientIp({ 'cf-connecting-ip': 'not an ip', 'x-forwarded-for': '2001:db8::1' }), '2001:db8::1');
  assert.equal(clientIp({}, '10.0.0.1'), '10.0.0.1');
  assert.equal(clientIp({}, ''), 'unknown');
});

test('limit keys: 32 hex digits, peppered, one per address', () => {
  const key = limitKey('203.0.113.9');
  assert.match(key, /^[0-9a-f]{32}$/);
  assert.equal(limitKey('203.0.113.9'), key);
  assert.notEqual(limitKey('203.0.113.10'), key);
  assert.notEqual(limitKey('203.0.113.9', 'another pepper'), key);
});

test('limits: 5 an hour, 20 a day, counted in UTC hours and days', () => {
  assert.equal(PER_HOUR, 5);
  assert.equal(PER_DAY, 20);
  const start = Date.UTC(2026, 10, 29, 10, 0, 0);
  let doc = null;
  const send = (at) => { const r = rateWindow(doc, at); doc = r.next; return r.allowed; };
  for (let i = 0; i < 5; i++) assert.ok(send(start + i * 60_000), `report ${i + 1}`);
  assert.ok(!send(start + 10 * 60_000), 'the 6th in an hour');
  assert.equal(doc.hourCount, 5, 'a refused one isn\'t counted');
  let sent = 5;
  for (let h = 1; h < 14 && sent < 20; h++) for (let i = 0; i < 5 && sent < 20; i++) { assert.ok(send(start + h * HOUR + i * 1000)); sent++; }
  assert.equal(doc.dayCount, 20);
  assert.ok(!send(start + 13 * HOUR + 30 * 60_000), 'the 21st in a day');
  assert.ok(send(Date.UTC(2026, 10, 30, 0, 0, 1)), 'a new day');
  assert.deepEqual(doc, { hour: Math.floor(Date.UTC(2026, 10, 30, 0, 0, 1) / HOUR), hourCount: 1, day: Math.floor(Date.UTC(2026, 10, 30) / (24 * HOUR)), dayCount: 1 });
});

test('cleanup cutoffs and where a report is stored', () => {
  const now = Date.UTC(2026, 10, 29);
  assert.equal(now - reportCutoff(now), 90 * 24 * HOUR);
  assert.equal(now - limitCutoff(now), 2 * 24 * HOUR);
  assert.equal(objectPath('PD-7KQ3MX'), 'bug-reports/PD-7KQ3MX.zip');
});

test('Hosting sends the endpoint to the function, and the rules keep clients out', () => {
  const hosting = JSON.parse(readFileSync(new URL('../firebase.json', import.meta.url), 'utf8')).hosting;
  for (const source of ['/api/bug-reports/v1', '/api/bug-reports/v1/']) {
    const r = hosting.rewrites.find((x) => x.source === source);
    assert.deepEqual(r?.function, { functionId: 'bugReports', region: 'us-central1' }, source);
  }
  const rules = readFileSync(new URL('../firestore.rules', import.meta.url), 'utf8');
  for (const name of ['bugReports', 'bugReportLimits']) {
    assert.match(rules, new RegExp(`match /${name}/\\{\\w+\\} \\{\\s*allow read, write: if false;\\s*\\}`), name);
  }
  const index = readFileSync(new URL('../functions/index.js', import.meta.url), 'utf8');
  assert.match(index, /export const bugReports = onRequest\(\s*\{ region: 'us-central1', maxInstances: 5/);
  assert.match(index, /export const bugReportsCleanup = onSchedule\(/);
});

test('the feedback form\'s bug report code: optional, upper-cased, checked', () => {
  assert.ok(FORMS.bug.fields.some((f) => f.id === 'report_code' && !f.required));
  const base = { app_version: '1.7.0', device: 'AYN Thor', game: 'Platinum', what_happened: 'White screen' };
  const sub = clean('bug', { ...base, report_code: ' pd-7kq3mx ' });
  assert.equal(sub.values.report_code, 'PD-7KQ3MX');
  assert.deepEqual(validate(sub), {});
  assert.deepEqual(validate(clean('bug', base)), {});
  for (const bad of ['PD-7KQ3M', 'PD-7KQ3MO', 'PD-1KQ3MX', 'XX-7KQ3MX', 'PD7KQ3MX']) {
    assert.ok(validate(clean('bug', { ...base, report_code: bad })).report_code, bad);
  }
});
