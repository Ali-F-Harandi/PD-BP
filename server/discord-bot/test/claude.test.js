import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fakeClient } from './fakes.js';
import { Claude, OverBudget, costOf, strictObject } from '../src/claude.js';
import { State } from '../src/state.js';

const schema = strictObject({ ok: { type: 'boolean' } });

test('costs', () => {
  assert.equal(costOf('claude-haiku-5-5', { input_tokens: 1e6, output_tokens: 1e6 }), 0.6);
  assert.equal(costOf('claude-sonnet-5-5', { input_tokens: 1e6, cache_read_input_tokens: 1e6 }), 2.1);
  assert.equal(costOf('something-new', { input_tokens: 1e6 }), 4);
});

test('haiku calls go to the plain endpoint with the system prompt cached and a JSON schema', async () => {
  const client = fakeClient([{ json: { ok: true } }]);
  const c = new Claude({ budgetUsd: 1, state: new State(null), client });
  assert.deepEqual(await c.json({ model: 'claude-haiku-5-5', system: 's', content: 'u', schema }), { ok: true });
  const req = client.calls[0];
  assert.equal(req.betas, undefined);
  assert.deepEqual(req.system[0].cache_control, { type: 'ephemeral' });
  assert.equal(req.output_config.format.type, 'json_schema');
});

test('refusals, cut-off answers and bad JSON give null', async () => {
  const client = fakeClient([{ stop_reason: 'refusal', json: {} }, { stop_reason: 'max_tokens', json: {} }, { json: 'not json' }]);
  const c = new Claude({ budgetUsd: 1, state: new State(null), client });
  for (let i = 0; i < 3; i++) assert.equal(await c.json({ model: 'claude-haiku-5-5', system: 's', content: 'u', schema }), null);
});

test('the budget stops calls and says so once', async () => {
  const state = new State(null);
  let told = 0;
  const client = fakeClient([{ json: { ok: true }, usage: { input_tokens: 2e6, output_tokens: 0 } }]);
  const c = new Claude({ budgetUsd: 0.1, state, client, onBudget: () => told++ });
  await c.json({ model: 'claude-haiku-5-5', system: 's', content: 'u', schema });
  await assert.rejects(c.json({ model: 'claude-haiku-5-5', system: 's', content: 'u', schema }), OverBudget);
  await assert.rejects(c.json({ model: 'claude-haiku-5-5', system: 's', content: 'u', schema }), OverBudget);
  assert.equal(told, 1);
});
