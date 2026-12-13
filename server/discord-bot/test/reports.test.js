import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fakeClient } from './fakes.js';
import { Claude } from '../src/claude.js';
import { State } from '../src/state.js';
import { checkReport } from '../src/reports.js';

const models = { fast: 'claude-haiku-5-5' };

test('missing fields come back once each, with the reply', async () => {
  const client = fakeClient([{ json: { kind: 'bug', missing: ['device', 'device', 'app_version'], reply: 'Thanks! Which device?' } }]);
  const claude = new Claude({ budgetUsd: 1, state: new State(null), client });
  const r = await checkReport({ claude, models, forum: 'bug-reports', post: { title: 'Crash', text: 'it crashes' }, attachments: [{ name: 'a.png', isImage: true }] });
  assert.deepEqual(r, { kind: 'bug', missing: ['device', 'app_version'], reply: 'Thanks! Which device?' });
  const content = client.calls[0].messages[0].content;
  assert.ok(content.startsWith('Forum: #bug-reports\nAttached: a.png (picture)'));
});

test('a complete report has no reply', async () => {
  const client = fakeClient([{ json: { kind: 'bug', missing: [], reply: 'stray text' } }]);
  const claude = new Claude({ budgetUsd: 1, state: new State(null), client });
  const r = await checkReport({ claude, models, forum: 'bug-reports', post: { text: 'full report' } });
  assert.equal(r.reply, '');
});
