import { test } from 'node:test';
import assert from 'node:assert/strict';
import { realManual } from './manual.js';
import { pageUrl } from '../src/docs.js';

test('catalog lists every page once', () => {
  const m = realManual();
  const lines = m.catalog().split('\n').filter((l) => l.startsWith('- '));
  assert.equal(lines.length, m.pages.size);
  assert.ok(lines.some((l) => l.startsWith('- fast-forward: ')));
});

test("the site's search finds the fast-forward page", () => {
  const picked = realManual().select([], ['how do I turn on fast forward']);
  assert.ok(picked.length > 0);
  assert.ok(picked.slice(0, 3).some((p) => p.slug === 'fast-forward'), picked.map((p) => p.slug).join());
});

test('router picks come first and unknown slugs are dropped', () => {
  const picked = realManual().select(['saves', 'no-such-page', 'library#info'], []);
  assert.deepEqual(picked.map((p) => p.slug), ['saves', 'library']);
});

test('pages stay within the per-page cap and the whole budget', () => {
  const m = realManual();
  const picked = m.select(['settings-reference', 'controls', 'screen', 'linux', 'companion', 'library'], []);
  assert.ok(picked.length <= 5);
  for (const p of picked) assert.ok(p.text.length <= 24000, `${p.slug} ${p.text.length}`);
  assert.ok(picked.reduce((n, p) => n + p.text.length, 0) <= 80000 + 24000);
});

test('a page over the cap keeps its intro and the matched sections, and names the rest', () => {
  const m = realManual();
  const secs = m.sectionsOf.get('settings-reference').filter((s) => s.anchor);
  const text = m.pageText('settings-reference', new Set([secs[1].anchor]));
  assert.ok(text.includes(`(#${secs[1].anchor})`));
  assert.ok(text.includes('Other sections of this page'));
});

test('page text keeps links, lists and tables readable', () => {
  const text = realManual().pageText('welcome');
  assert.ok(text.startsWith('# '));
  assert.ok(text.includes('https://pokedaisy.com/docs/'));
  assert.ok(!text.includes('[object Object]'));
});

test('page urls', () => {
  assert.equal(pageUrl('https://pokedaisy.com', 'saves'), 'https://pokedaisy.com/docs/saves/');
  assert.equal(pageUrl('https://pokedaisy.com', 'saves', 'backups'), 'https://pokedaisy.com/docs/saves/#backups');
});
