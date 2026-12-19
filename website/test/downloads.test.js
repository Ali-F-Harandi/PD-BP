// The download counter's pure parts (functions/downloads.js): which paths count, where they go, how shards add up.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { parseDownload, filePath, fileKey, sumShards, filesOrigin, FILES_ORIGIN, parseKitDownload, kitFilePath, cleanCatalog } from '../functions/downloads.js';

test('a release file counts, anything else is refused or let through uncounted', () => {
  assert.deepEqual(parseDownload('/dl/v1.6.2.2/PokeDaisy-1.6.2.2.apk'), { tag: 'v1.6.2.2', file: 'PokeDaisy-1.6.2.2.apk', counts: true, pack: false });
  assert.deepEqual(parseDownload('/dl/v1.7.0/PokeDaisy.ipa'), { tag: 'v1.7.0', file: 'PokeDaisy.ipa', counts: true, pack: false });
  assert.deepEqual(parseDownload('/dl/v1.7.0/source.json'), { tag: 'v1.7.0', file: 'source.json', counts: false, pack: false });
  assert.equal(parseDownload('/dl/v1.6.2.2/pokedaisy.cia/').counts, true);
  assert.equal(parseDownload('/dl/v1.7.0/pokedaisy.nro').counts, true);
  assert.equal(parseDownload('/dl/v1.7.2-beta.2/pokedaisy.vpk').counts, true);
  assert.equal(parseDownload('/dl/v1.7.0-beta.1/pokedaisy-1.7.0-beta.1-source.tar.gz').counts, true);
  assert.equal(parseDownload('/dl/v1.6.2.2/pokedaisy-cia-qr.png').counts, false);
  // The app's cores count as packs, apart from the app's downloads.
  const core = parseDownload('/dl/v1.7.0-beta.1/libpk_n3ds-arm64-0123456789ab.so.gz');
  assert.equal(core.counts, true);
  assert.equal(core.pack, true);
  // The second 3DS core (Azahar RF) is a pack too.
  assert.equal(parseDownload('/dl/v1.7.2/libpk_n3ds_rf-arm64-0123456789ab.so.gz').pack, true);
  assert.equal(parseDownload('/dl/v1.6.2.2/PokeDaisy-1.6.2.2.apk').pack, false);
  for (const bad of ['/dl/latest/x.apk', '/dl/v1.6/x.apk', '/dl/v1.6.2.2/../x.apk', '/dl/v1.6.2.2/a%2Fb.apk', '/dl/v1.6.2.2/.hidden.zip',
    '/dl/v1.6.2.2/', '/downloads/v1.6.2.2/x.apk', '/dl/v1.6.2.2/x.apk/y', '/dl/v1.6.2.2/%E0%A4%A.apk']) {
    assert.equal(parseDownload(bad), null, bad);
  }
});

test('a counted path goes to its file', () => {
  const d = parseDownload('/dl/v1.6.2.2/PokeDaisy-1.6.2.2-windows-x86_64.zip');
  assert.equal(filePath(d), '/v1.6.2.2/PokeDaisy-1.6.2.2-windows-x86_64.zip');
  assert.equal(fileKey(d), 'v1.6.2.2/PokeDaisy-1.6.2.2-windows-x86_64.zip');
});

test('shards add up by file and by release', () => {
  const sum = sumShards([
    { total: 3, files: { 'v1.6.2.2/a.apk': 2, 'v1.6.2.2/b.zip': 1 } },
    { total: 2, files: { 'v1.6.2.2/a.apk': 1, 'v1.7.0/a.apk': 1 }, packs: { 'v1.7.0/core.so.gz': 2 } },
    { packs: { 'v1.7.0/core.so.gz': 1 } },
    {},
  ]);
  assert.deepEqual(sum, {
    total: 5, files: { 'v1.6.2.2/a.apk': 3, 'v1.6.2.2/b.zip': 1, 'v1.7.0/a.apk': 1 }, tags: { 'v1.6.2.2': 4, 'v1.7.0': 1 },
    packs: { 'v1.7.0/core.so.gz': 3 }, kits: {},
  });
});

test('an official kit counts by its id and who asked, apart from the site total', () => {
  assert.deepEqual(parseKitDownload('/dl/kits/official.hyper-emerald-2.pdkit'),
    { id: 'official.hyper-emerald', version: 2, file: 'official.hyper-emerald-2.pdkit', via: 'site' });
  assert.equal(parseKitDownload('/dl/kits/official.hyper-emerald-2.pdkit', { via: 'app' }).via, 'app');
  assert.equal(parseKitDownload('/dl/kits/official.hyper-emerald-2.pdkit/', { via: 'auto' }).via, 'auto');
  // An unknown `via` is the site's; an id ending in digits keeps them.
  assert.equal(parseKitDownload('/dl/kits/official.hyper-emerald-2.pdkit', { via: 'me@example.com' }).via, 'site');
  assert.equal(parseKitDownload('/dl/kits/official.game-2-3.pdkit').id, 'official.game-2');
  assert.equal(kitFilePath(parseKitDownload('/dl/kits/official.hyper-emerald-2.pdkit')), '/kits/v1/official.hyper-emerald-2.pdkit');
  for (const bad of ['/dl/kits/mine.hyper-emerald-2.pdkit', '/dl/kits/official.x.pdkit', '/dl/kits/official.x-2.zip', '/dl/kits/index.toml',
    '/dl/kits/official..%2F-2.pdkit', '/dl/kits/a/official.x-2.pdkit', '/dl/kits/official.X-2.pdkit', '/dl/v1.7.0/official.x-2.pdkit']) {
    assert.equal(parseKitDownload(bad), null, bad);
  }
  // Not a release file either.
  assert.equal(parseDownload('/dl/kits/official.hyper-emerald-2.pdkit'), null);
  const sum = sumShards([
    { total: 1, kits: { 'official.a': { site: 2, auto: 1 } } },
    { kits: { 'official.a': { app: 1 }, 'official.b': { site: 1, x: 9 } } },
  ]);
  assert.equal(sum.total, 1);
  assert.deepEqual(sum.kits, { 'official.a': { site: 2, app: 1, auto: 1, total: 4 }, 'official.b': { site: 1, app: 0, auto: 0, total: 1 } });
});

test('the kit catalog is served on with its known fields only', () => {
  const cat = cleanCatalog({ format: 1, kits: [
    { id: 'official.a', version: 2, file: 'official.a-2.pdkit', name: 'A', author: 'PokeDaisy', title: 'A', platform: 'gba', code: 'BPEE',
      builds: [{ name: 'v1', version: '1.0', sha1: ['f785bed9d9e82e8da13ea4a5ad747e3ea4ec7ba9', 'nope'], crc32: ['3c691b99'] }],
      parts: ['dex', '<script>'], minApp: '1.7.0', size: 4096, sha256: 'ab', extra: 'dropped' },
    { id: 'official.b', version: 1, file: 'official.c-1.pdkit' },
  ] });
  assert.equal(cat.kits.length, 1);
  assert.deepEqual(cat.kits[0].builds[0].sha1, ['f785bed9d9e82e8da13ea4a5ad747e3ea4ec7ba9']);
  assert.deepEqual(cat.kits[0].parts, ['dex']);
  assert.equal(cat.kits[0].extra, undefined);
  assert.equal(cleanCatalog({ format: 2, kits: [] }), null);
});

test('the r2.dev fallback lasts until its date, then downloads go to dl.pokedaisy.com', () => {
  const fallback = { origin: 'https://pub-x.r2.dev', until: Date.parse('2026-11-28T15:00:00Z') };
  assert.equal(filesOrigin(Date.parse('2026-11-27T00:00:00Z'), fallback), 'https://pub-x.r2.dev');
  assert.equal(filesOrigin(Date.parse('2026-11-28T15:00:00Z'), fallback), FILES_ORIGIN);
  assert.equal(filesOrigin(Date.parse('2026-11-27T00:00:00Z'), { origin: null, until: fallback.until }), FILES_ORIGIN);
});
