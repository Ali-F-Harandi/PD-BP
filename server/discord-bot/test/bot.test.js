// The Discord side with stand-in messages and threads: who gets answered, asked, flagged, and what shadow mode does.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { Bot } from '../src/bot.js';
import { Claude } from '../src/claude.js';
import { State } from '../src/state.js';
import { loadConfig } from '../src/config.js';
import { fakeClient } from './fakes.js';
import { realManual } from './manual.js';

const BOT = 'bot-id';
const OWNER = 'owner-id';

function setup(modes, replies, extra = {}) {
  const cfg = loadConfig({});
  cfg.modes = { help: 'off', reports: 'off', moderation: 'off', ...modes };
  Object.assign(cfg, extra);
  const state = new State(null);
  const client = fakeClient(replies);
  const claude = new Claude({ budgetUsd: 5, state, client });
  const bot = new Bot({ cfg, claude, state, manual: realManual });
  Object.defineProperty(bot.client, 'user', { value: { id: BOT, tag: 'bot#0' } });
  const logs = [];
  bot.log = async (text) => logs.push(text);
  bot.rules = readFileSync(new URL('./rules.txt', import.meta.url), 'utf8');
  return { bot, cfg, state, client, logs };
}

function thread(id, parentId, name = 'A post', history = []) {
  return {
    id,
    parentId,
    name,
    ownerId: OWNER,
    isThread: () => true,
    messages: { fetch: async () => new Map(history.map((m) => [m.id, m])) },
  };
}

function message({ id, channel, author = OWNER, text, staff = false, mentionsBot = false, repliedToBot = false }) {
  const sent = { replies: [], reactions: [] };
  const m = {
    id,
    channel,
    guildId: '1563861809046495260',
    inGuild: () => true,
    author: { id: author, bot: false, createdTimestamp: Date.now() - 400 * 864e5 },
    member: { permissions: { has: () => staff }, roles: { cache: new Map() }, joinedTimestamp: Date.now() - 30 * 864e5 },
    content: text,
    attachments: new Map(),
    mentions: { users: new Map(mentionsBot ? [[BOT, {}]] : []), repliedUser: repliedToBot ? { id: BOT } : null },
    url: `https://discord.com/channels/x/${channel.id}/${id}`,
    createdTimestamp: Date.now(),
    reply: async (r) => sent.replies.push(r),
    react: async (e) => sent.reactions.push(e),
    sent,
  };
  return m;
}

test('#help: the first post gets an answer with buttons', async () => {
  const { bot, cfg, state } = setup({ help: 'on' }, [
    { json: { pages: ['fast-forward'], query: 'fast forward' } },
    { json: { covered: true, answer: 'Press **FF**.', used: ['fast-forward'] } },
  ]);
  const th = thread('t1', cfg.channels.help, 'Speed up?');
  const m = message({ id: 't1', channel: th, text: 'how do I make the game faster' });
  await bot.onMessage(m);
  assert.equal(m.sent.replies.length, 1);
  assert.ok(m.sent.replies[0].content.startsWith('Press **FF**.'));
  assert.equal(m.sent.replies[0].components.length, 1);
  assert.equal(state.thread('t1').answers, 1);
});

test('#help shadow: nothing posted, the answer goes to the bot log', async () => {
  const { bot, cfg, logs } = setup({ help: 'shadow' }, [
    { json: { pages: ['saves'], query: 'saves' } },
    { json: { covered: true, answer: 'In the saves folder.', used: [] } },
  ]);
  const th = thread('t2', cfg.channels.help);
  const m = message({ id: 't2', channel: th, text: 'where are my saves kept' });
  await bot.onMessage(m);
  assert.equal(m.sent.replies.length, 0);
  assert.ok(logs[0].includes('would answer') && logs[0].includes('In the saves folder.'));
});

test('#help: not in the manual means no reply and a note', async () => {
  const { bot, cfg, logs } = setup({ help: 'on' }, [
    { json: { pages: [], query: 'crash' } },
    { json: { covered: false, answer: '', used: [] } },
  ]);
  const th = thread('t3', cfg.channels.help);
  const m = message({ id: 't3', channel: th, text: 'my phone gets really hot when playing' });
  await bot.onMessage(m);
  assert.equal(m.sent.replies.length, 0);
  assert.ok(logs[0].includes('left for a person'));
});

test('#help: a moderator in the thread keeps the bot out; follow-ups need to be aimed at the bot', async () => {
  const { bot, cfg, state, client } = setup({ help: 'on' }, []);
  const th = thread('t4', cfg.channels.help);
  state.thread('t4').answers = 1;
  await bot.onMessage(message({ id: 'f1', channel: th, text: 'thanks but it still does not work' }));
  assert.equal(client.calls.length, 0, 'not aimed at the bot');
  await bot.onMessage(message({ id: 'f2', channel: th, author: 'mod', staff: true, text: 'try 1.7.0' }));
  await bot.onMessage(message({ id: 'f3', channel: th, text: 'still broken', repliedToBot: true }));
  assert.equal(client.calls.length, 0, 'a moderator answered');
});

test('#bug-reports: asks once for what is missing, then reacts when the author fills it in', async () => {
  const { bot, cfg, state } = setup({ reports: 'on' }, [
    { json: { kind: 'bug', missing: ['device', 'app_version'], reply: 'Thanks! Which device and app version?' } },
    { json: { kind: 'bug', missing: [], reply: '' } },
  ]);
  const starterMsg = { id: 'r1', author: { id: OWNER }, content: 'Map crashes', createdTimestamp: 1, attachments: new Map(), member: null };
  const follow = { id: 'r2', author: { id: OWNER }, content: 'Thor, 1.6.2', createdTimestamp: 2, attachments: new Map(), member: null };
  const th = thread('r1', cfg.channels.reports[0], 'Crash', [starterMsg, follow]);
  const first = message({ id: 'r1', channel: th, text: 'Map crashes' });
  await bot.onMessage(first);
  assert.deepEqual(first.sent.replies.map((r) => r.content), ['Thanks! Which device and app version?']);
  assert.equal(state.thread('r1').asks, 1);
  const second = message({ id: 'r2', channel: th, text: 'Thor, 1.6.2' });
  await bot.onMessage(second);
  assert.deepEqual(second.sent.reactions, ['✅']);
  assert.equal(state.thread('r1').done, true);
});

test('#bug-reports: a complete first post gets nothing', async () => {
  const { bot, cfg, state } = setup({ reports: 'on' }, [{ json: { kind: 'bug', missing: [], reply: '' } }]);
  const th = thread('r3', cfg.channels.reports[0]);
  const m = message({ id: 'r3', channel: th, text: 'full report' });
  await bot.onMessage(m);
  assert.equal(m.sent.replies.length + m.sent.reactions.length, 0);
  assert.equal(state.thread('r3').done, true);
});

test('#beta-feedback: a question gets a help answer instead', async () => {
  const { bot, cfg } = setup({ reports: 'on', help: 'on' }, [
    { json: { kind: 'question', missing: [], reply: '' } },
    { json: { pages: ['install'], query: 'beta updates' } },
    { json: { covered: true, answer: 'Turn on **BETA UPDATES**.', used: ['install'] } },
  ]);
  const th = thread('q1', cfg.channels.betaFeedback);
  const m = message({ id: 'q1', channel: th, text: 'How do I get the 1.7.0 beta?' });
  await bot.onMessage(m);
  assert.ok(m.sent.replies[0].content.startsWith('Turn on **BETA UPDATES**.'));
});

test('moderation shadow: a flagged message is logged, not touched', async () => {
  const { bot, logs } = setup({ moderation: 'shadow' }, [
    { json: { flags: [{ n: 1, rule: 7, verdict: 'remove', sure: true, reason: 'Scam link.' }] } },
  ]);
  const general = { id: 'g', name: 'general', isThread: () => false };
  await bot.onMessage(message({ id: 'm1', channel: general, author: 'someone', text: 'free nitro at discord.gg/x' }));
  await bot.batcher.drain();
  assert.equal(logs.length, 1);
  assert.ok(logs[0].includes('send for review') && logs[0].includes('Scam link.'), 'autoRemove is off by default');
});

test('moderation skips staff and the log channels', async () => {
  const { bot, cfg } = setup({ moderation: 'on' }, []);
  cfg.channels.modLog = 'modlog';
  await bot.onMessage(message({ id: 'm2', channel: { id: 'g', name: 'general', isThread: () => false }, staff: true, text: 'a long staff message' }));
  await bot.onMessage(message({ id: 'm3', channel: { id: 'modlog', name: 'mod-log', isThread: () => false }, author: 'x', text: 'a long message here' }));
  assert.equal(bot.batcher.queue.length, 0);
});
