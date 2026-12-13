import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { loadConfig } from '../src/config.js';

const read = (extra) => (p) => (p === 'extra.json' ? JSON.stringify(extra) : readFileSync(p, 'utf8'));

test('defaults: everything in shadow, auto-remove off', () => {
  const cfg = loadConfig({});
  assert.deepEqual(cfg.modes, { help: 'shadow', reports: 'shadow', moderation: 'shadow' });
  assert.equal(cfg.autoRemove, false);
});

test('a config file and the environment override', () => {
  const cfg = loadConfig({ CONFIG_PATH: 'extra.json', HELP_MODE: 'on', MOD_LOG_CHANNEL: '42' }, read({ modes: { reports: 'off' }, channels: { botLog: '7' } }));
  assert.deepEqual(cfg.modes, { help: 'on', reports: 'off', moderation: 'shadow' });
  assert.equal(cfg.channels.botLog, '7');
  assert.equal(cfg.channels.modLog, '42');
  assert.equal(cfg.channels.help, '1565722720627331133');
});

test('a wrong mode is an error', () => {
  assert.throws(() => loadConfig({ HELP_MODE: 'yes' }));
});
