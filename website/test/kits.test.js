// The site's official game kits (src/lib/kits.js): a ROM finds its kit, the live list falls back to the build's, and a
// card's HTML is escaped and goes through the counter.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { kitFor, kitHref, loadKits, kitCardHtml, compareVersions, KITS_API } from '../src/lib/kits.js';
import built from '../src/data/kits.json' with { type: 'json' };

const cat = { format: 1, kits: [{ id: 'official.a', version: 2, file: 'official.a-2.pdkit', name: 'A', author: 'PokeDaisy', title: 'Game <A>',
  platform: 'gba', builds: [{ name: 'v1', version: '1.0', sha1: ['aa'.repeat(20)], crc32: ['3c691b99'] }], parts: ['dex'], minApp: '1.7.0' }] };

test('a ROM finds its kit by SHA-1 or CRC32', () => {
  assert.equal(kitFor(cat, { sha1: 'aa'.repeat(20) }).build.version, '1.0');
  assert.equal(kitFor(cat, { sha1: 'bb'.repeat(20), crc32: '3c691b99' }).kit.id, 'official.a');
  assert.equal(kitFor(cat, { sha1: 'bb'.repeat(20), crc32: '00000000' }), null);
  assert.equal(kitFor(null, { sha1: 'aa'.repeat(20) }), null);
});

test('the build\'s list has every kit in kits/official with its hashes', () => {
  assert.equal(built.format, 1);
  for (const k of built.kits) {
    assert.match(k.id, /^official\./);
    assert.equal(k.file, `${k.id}-${k.version}.pdkit`);
    assert.ok(k.builds.length && k.builds.every((b) => b.sha1?.length || b.crc32?.length), k.id);
  }
});

test('the live list wins when it reads, else the build\'s', async () => {
  const live = { format: 1, kits: [] };
  let asked;
  assert.equal(await loadKits(cat, async (url) => { asked = url; return { ok: true, json: async () => live }; }), live);
  assert.equal(asked, KITS_API);
  assert.equal(await loadKits(cat, async () => ({ ok: false })), cat);
  assert.equal(await loadKits(cat, async () => { throw new Error('offline'); }), cat);
  assert.equal(await loadKits(cat, async () => ({ ok: true, json: async () => ({ format: 2 }) })), cat);
});

test('a card is escaped and downloads through the counter', () => {
  const t = { DOWNLOAD: 'DOWNLOAD', BY: 'By {author} v{version}', BUILDS: 'B', WORKS: 'W', PARTY: 'P', BAG: 'G', BATTLE: 'T', KB: '{n} KB', NEEDS: 'n {version}', RETIRED: 'r {version}' };
  const html = kitCardHtml({ ...cat.kits[0], size: 4096 }, t, { dex: 'DEX' });
  assert.ok(html.includes('Game &lt;A&gt;') && !html.includes('<A>'));
  assert.ok(html.includes(`href="${kitHref(cat.kits[0])}"`) && kitHref(cat.kits[0]) === '/dl/kits/official.a-2.pdkit');
  assert.ok(html.includes('DOWNLOAD · 4 KB') && html.includes('<span>T</span> · <span>DEX</span>'));
  assert.ok(compareVersions('1.7.1', '1.7.0') > 0 && compareVersions('1.7', '1.7.0') === 0);
});
