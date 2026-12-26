import { test } from 'node:test';
import assert from 'node:assert/strict';
import { markdown, highlights, releaseDownloads, getReleases, getReleasePages, latestRelease, withHotfixes, filesByPlatform, unlisted } from '../src/lib/releases.js';
import { PLATFORMS } from '../src/lib/downloads.js';

test('release notes keep their markdown', () => {
  assert.equal(markdown('## New\n- **Big** `x` [site](https://a.b/c)'),
    '<h4>New</h4><ul><li><strong>Big</strong> <code>x</code> <a href="https://a.b/c" rel="noopener nofollow">site</a></li></ul>');
});

test("release notes can't inject HTML", () => {
  const html = markdown('<img src=x onerror=alert(1)>\n- [x](https://a"onmouseover="alert(1))\n- [y](javascript:alert(1))');
  assert.ok(!html.includes('<img'));
  assert.ok(!/href="[^"]*"on/.test(html));
  assert.ok(!html.includes('href="javascript'));
  assert.ok(!highlights('## New\n- <script>alert(1)</script>')[0].includes('<script'));
});

test('downloads count every file, pre-releases too, never drafts', () => {
  const apk = (n) => ({ name: 'PokeDaisy-1.0.apk', download_count: n });
  assert.equal(releaseDownloads([
    { assets: [apk(10), { name: 'pokedaisy-linux-x86_64.zip', download_count: 99 }] },
    { prerelease: true, assets: [apk(5)] },
    { draft: true, assets: [apk(1000)] },
    { assets: [] },
  ]), 114);
});

test('a hotfix for one platform gives its file to the release it mends', () => {
  const f = (name) => ({ name });
  const own = [f('PokeDaisy-1.7.2.apk'), f('PokeDaisy-1.7.2-windows-x86_64.zip'), f('pokedaisy-1.7.2-source.tar.gz')];
  const fix = (tag) => ({ tag, files: [f(`PokeDaisy-${tag.slice(1)}-windows-x86_64.zip`), f(`pokedaisy-${tag.slice(1)}-source.tar.gz`)] });
  assert.deepEqual(withHotfixes('v1.7.2', own, [fix('v1.7.2.4'), fix('v1.7.2.1')]).map((x) => x.name),
    ['PokeDaisy-1.7.2.apk', 'PokeDaisy-1.7.2.4-windows-x86_64.zip', 'pokedaisy-1.7.2-source.tar.gz']);
  assert.deepEqual(withHotfixes('v1.7.2', own, []), own);
});

test("a hotfix is no release of its own, and its page stays", async () => {
  const pages = await getReleasePages();
  const listed = (await getReleases()).map((r) => r.tag);
  for (const h of pages.filter((r) => r.hotfixOf)) {
    assert.ok(!listed.includes(h.tag), `${h.tag} is listed`);
    const mended = pages.find((r) => r.tag === h.hotfixOf);
    assert.ok(mended, `${h.tag} mends ${h.hotfixOf}, which isn't there`);
    const zip = h.assets.find((a) => !a.name.endsWith('-source.tar.gz'));
    assert.ok(mended.assets.some((a) => a.url === zip.url), `${mended.tag} doesn't give ${zip.name}`);
    assert.ok(h.assets.some((a) => a.name.endsWith('-source.tar.gz')), `${h.tag} keeps its source`);
  }
  assert.ok(latestRelease().assets.some((a) => a.name.endsWith('.apk')));
});

test("a release's files are grouped by platform, none lost, the source apart", async () => {
  for (const r of await getReleasePages()) {
    const { groups, source, count } = filesByPlatform(r.assets, PLATFORMS);
    const shown = [...groups.flatMap((p) => p.files), ...(source ? [source] : [])].map((f) => f.name);
    assert.equal(new Set(shown).size, shown.length, `${r.tag} lists a file twice`);
    assert.equal(count, shown.length, r.tag);
    const wanted = r.assets.map((a) => a.name).filter((n) => !unlisted(n));
    assert.deepEqual([...shown].sort(), wanted.sort(), r.tag);
  }
});
