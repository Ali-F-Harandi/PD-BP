// Moderation's pieces that don't touch Discord: which messages are worth a look, batching them, asking Claude about a
// batch, and what to do with each flag.
import { MODERATION_SCHEMA, REMOVABLE_RULES, moderationSystem } from './prompts.js';

const LINK = /https?:\/\/|discord\.gg\/|www\./i;
const DAY = 24 * 60 * 60 * 1000;

/** A message worth sending: long enough, or carrying a link or a file. [m]: { text, attachments: [names] }. */
export function worthChecking(m, minChars = 4) {
  return m.text.trim().length >= minChars || LINK.test(m.text) || m.attachments.length > 0;
}

/** Collects messages and calls [flush] with a batch every [seconds] or at [size] messages, one batch at a time. */
export class Batcher {
  constructor({ seconds, size, flush, setTimer = setTimeout, clearTimer = clearTimeout }) {
    Object.assign(this, { seconds, size, flush, setTimer, clearTimer });
    this.queue = [];
    this.timer = null;
    this.running = Promise.resolve();
  }

  add(item) {
    this.queue.push(item);
    if (this.queue.length >= this.size) this.drain();
    else if (!this.timer) {
      this.timer = this.setTimer(() => this.drain(), this.seconds * 1000);
      this.timer?.unref?.();
    }
  }

  drain() {
    if (this.timer) this.clearTimer(this.timer);
    this.timer = null;
    const batch = this.queue.splice(0, this.size);
    if (!batch.length) return this.running;
    this.running = this.running.then(() => this.flush(batch)).catch((e) => console.error('moderation batch:', e));
    if (this.queue.length) this.add(this.queue.pop()); // re-arm the timer for what's left
    return this.running;
  }
}

function age(ms, now) {
  if (!ms) return 'unknown';
  const days = Math.floor((now - ms) / DAY);
  return days < 1 ? 'under a day' : `${days} days`;
}

/** The batch as the model reads it: numbered from 1, no names or ids. */
export function batchText(batch, now = Date.now()) {
  return batch
    .map((m, i) => {
      const files = m.attachments.length ? ` [files: ${m.attachments.join(', ')}]` : '';
      return (
        `${i + 1}. #${m.channelName} (account ${age(m.accountCreated, now)} old, member for ${age(m.joined, now)})` +
        `${files}\n<msg>${m.text.slice(0, 1500)}</msg>`
      );
    })
    .join('\n\n');
}

/** Asks Claude about a batch; returns [{ message, rule, verdict, sure, reason }] for flagged ones only. */
export async function judge({ claude, models, rules, batch, ignoreRules = [3], now = Date.now() }) {
  const result = await claude.json({
    model: models.fast,
    system: moderationSystem(rules),
    content: batchText(batch, now),
    schema: MODERATION_SCHEMA,
    maxTokens: 3000,
  });
  if (!result) return [];
  return result.flags
    .filter((f) => f.n >= 1 && f.n <= batch.length && !ignoreRules.includes(f.rule))
    .map((f) => ({ message: batch[f.n - 1], rule: f.rule, verdict: f.verdict, sure: f.sure, reason: f.reason }));
}

/** "remove" only when the model is sure, the rule is a removable one and auto-removing is on; else "review". */
export function action(flag, autoRemove) {
  return autoRemove && flag.verdict === 'remove' && flag.sure && REMOVABLE_RULES.includes(flag.rule) ? 'remove' : 'review';
}
