import { test } from 'node:test';
import assert from 'node:assert/strict';
import { updatesList, compareVersions } from '../src/lib/updates.js';

const f = (name, size = 5) => ({ name, size });

test('versions order as the app orders them', () => {
  const v = ['0.9', '1.0.0-beta.1', '1.0.0-beta.2', '1.0.0-beta.10', '1.0.0-rc.1', '1.0.0', '1.0.0.4', '1.0.1', '1.7.10', '2'];
  for (let i = 0; i < v.length; i++)
    for (let j = 0; j < v.length; j++) assert.equal(Math.sign(compareVersions(v[i], v[j])), Math.sign(i - j), `${v[i]} ${v[j]}`);
});

test("a platform's newest file, whichever release has it", () => {
  const files = {
    'v1.7.3-beta.1': [f('PokeDaisy-1.7.3-beta.1-windows-x86_64.zip', 9), f('pokedaisy.cia')],
    'v1.7.2.4': [f('PokeDaisy-1.7.2.4-windows-x86_64.zip', 7), f('pokedaisy-1.7.2.4-source.tar.gz')],
    'v1.7.2': [f('PokeDaisy-1.7.2-windows-x86_64.zip'), f('pokedaisy.cia', 3), f('PokeDaisy.ipa')],
  };
  const releases = [{ tag: 'v1.7.2' }, { tag: 'v1.7.3-beta.1', prerelease: true }, { tag: 'v1.7.2.4', hotfixOf: 'v1.7.2' }];
  assert.equal(updatesList(releases, (t) => files[t]), [
    'stable windows 1.7.2.4 7 PokeDaisy-1.7.2.4-windows-x86_64.zip',
    'beta windows 1.7.3-beta.1 9 PokeDaisy-1.7.3-beta.1-windows-x86_64.zip',
    'stable cia 1.7.2 3 pokedaisy.cia',
    'beta cia 1.7.3-beta.1 5 pokedaisy.cia',
    'stable ios 1.7.2 5 PokeDaisy.ipa',
    '',
  ].join('\n'));
});

test("the site's own list is lines the builds take", () => {
  const lines = updatesList().trim().split('\n');
  for (const l of lines) assert.match(l, /^(stable|beta) [a-z0-9_-]+ \d+(\.\d+){1,3}(-[a-z]+\.\d+)? [1-9]\d* [A-Za-z0-9_][A-Za-z0-9._-]{0,94}$/);
  for (const p of ['linux-x86_64', 'linux-aarch64', 'windows', 'macos', '3dsx', 'cia', 'ios'])
    assert.ok(lines.some((l) => l.startsWith(`stable ${p} `)) || lines.some((l) => l.startsWith(`beta ${p} `)), p);
});
