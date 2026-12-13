import { test } from 'node:test';
import assert from 'node:assert/strict';
import { fakeClient } from './fakes.js';
import { Claude } from '../src/claude.js';
import { State } from '../src/state.js';
import { Batcher, action, batchText, judge, worthChecking } from '../src/moderation.js';

const msg = (text, extra = {}) => ({ id: text, channelId: 'c', channelName: 'general', authorId: 'u', text, attachments: [], ...extra });

test('short chatter is skipped, links and files are not', () => {
  assert.equal(worthChecking(msg('lol')), false);
  assert.equal(worthChecking(msg('ok see www.x.io')), true);
  assert.equal(worthChecking(msg('', { attachments: ['a.zip'] })), true);
  assert.equal(worthChecking(msg('hello there')), true);
});

test('the batch carries no names or ids', () => {
  const now = Date.UTC(2026, 11, 1);
  const t = batchText([msg('hi all', { accountCreated: now - 3 * 864e5, joined: now - 3600e3 })], now);
  assert.equal(t, '1. #general (account 3 days old, member for under a day)\n<msg>hi all</msg>');
});

test('flags map back to messages; bad numbers and ignored rules drop', async () => {
  const client = fakeClient([{ json: { flags: [
    { n: 1, rule: 7, verdict: 'remove', sure: true, reason: 'scam link' },
    { n: 2, rule: 3, verdict: 'review', sure: false, reason: 'did not search' },
    { n: 9, rule: 1, verdict: 'review', sure: false, reason: 'out of range' },
  ] } }]);
  const claude = new Claude({ budgetUsd: 1, state: new State(null), client });
  const flags = await judge({ claude, models: { fast: 'claude-haiku-5-5' }, rules: 'rules', batch: [msg('free nitro'), msg('how do i x')] });
  assert.equal(flags.length, 1);
  assert.equal(flags[0].message.text, 'free nitro');
});

test('only sure removals of removable rules are removed, and only with autoRemove', () => {
  const f = (rule, verdict, sure) => ({ rule, verdict, sure });
  assert.equal(action(f(7, 'remove', true), true), 'remove');
  assert.equal(action(f(7, 'remove', true), false), 'review');
  assert.equal(action(f(7, 'remove', false), true), 'review');
  assert.equal(action(f(1, 'remove', true), true), 'review');
  assert.equal(action(f(2, 'review', true), true), 'review');
});

test('the batcher flushes on size and on its timer, one batch at a time', async () => {
  const flushed = [];
  let fire;
  const b = new Batcher({ seconds: 20, size: 3, flush: async (x) => flushed.push(x.map((m) => m.text)), setTimer: (fn) => (fire = fn, 1), clearTimer: () => {} });
  for (const t of ['a', 'b', 'c', 'd']) b.add(msg(t));
  await b.running;
  assert.deepEqual(flushed, [['a', 'b', 'c']]);
  fire();
  await b.running;
  assert.deepEqual(flushed, [['a', 'b', 'c'], ['d']]);
});
