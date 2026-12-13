// What the bot remembers across restarts, in one JSON file: per-thread progress, removals per person (for the
// repeat ping), today's spend and HELPED / ASK A HUMAN votes. Written at most once a second.
import { mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const DAY = 24 * 60 * 60 * 1000;

export class State {
  constructor(dir, now = () => Date.now()) {
    this.now = now;
    this.file = dir ? join(dir, 'state.json') : null;
    this.data = { threads: {}, removals: {}, spend: { day: '', usd: 0, notified: false }, votes: {} };
    if (this.file) {
      mkdirSync(dir, { recursive: true });
      try {
        this.data = { ...this.data, ...JSON.parse(readFileSync(this.file, 'utf8')) };
      } catch (e) {
        if (e.code !== 'ENOENT') console.error('state: unreadable, starting empty:', e.message);
      }
    }
    this.timer = null;
  }

  /** A thread's record, made on first use: { kind, answers, asks, done, at }. */
  thread(id) {
    const t = (this.data.threads[id] ??= { answers: 0, asks: 0, done: false, at: this.now() });
    return t;
  }

  /** Notes a removal for [userId]; returns how many in the last [days]. */
  addRemoval(userId, days) {
    const since = this.now() - days * DAY;
    const list = (this.data.removals[userId] ?? []).filter((t) => t >= since);
    list.push(this.now());
    this.data.removals[userId] = list;
    this.save();
    return list.length;
  }

  vote(messageId, userId, value) {
    (this.data.votes[messageId] ??= {})[userId] = value;
    this.save();
  }

  /** Today's spend (UTC), reset at midnight. */
  spend() {
    const day = new Date(this.now()).toISOString().slice(0, 10);
    if (this.data.spend.day !== day) this.data.spend = { day, usd: 0, notified: false };
    return this.data.spend;
  }

  addSpend(usd) {
    this.spend().usd += usd;
    this.save();
  }

  save() {
    if (!this.file || this.timer) return;
    this.timer = setTimeout(() => {
      this.timer = null;
      this.flush();
    }, 1000);
    this.timer.unref?.();
  }

  flush() {
    if (!this.file) return;
    const cutoff = this.now() - 90 * DAY;
    for (const [id, t] of Object.entries(this.data.threads)) if (t.at < cutoff) delete this.data.threads[id];
    const tmp = this.file + '.tmp';
    writeFileSync(tmp, JSON.stringify(this.data));
    renameSync(tmp, this.file);
  }
}
