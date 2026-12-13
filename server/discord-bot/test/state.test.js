import { test } from 'node:test';
import assert from 'node:assert/strict';
import { mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { State } from '../src/state.js';

test('spend resets at midnight UTC', () => {
  let now = Date.UTC(2026, 11, 1, 23);
  const s = new State(null, () => now);
  s.addSpend(1.5);
  assert.equal(s.spend().usd, 1.5);
  now = Date.UTC(2026, 11, 2, 0, 1);
  assert.equal(s.spend().usd, 0);
});

test('removals count only the window', () => {
  let now = 0;
  const s = new State(null, () => now);
  s.addRemoval('u', 30);
  now = 31 * 864e5;
  assert.equal(s.addRemoval('u', 30), 1);
  assert.equal(s.addRemoval('u', 30), 2);
});

test('state survives a restart', () => {
  const dir = mkdtempSync(join(tmpdir(), 'bot-state-'));
  const a = new State(dir);
  a.thread('t1').asks = 1;
  a.flush();
  assert.equal(new State(dir).thread('t1').asks, 1);
});
