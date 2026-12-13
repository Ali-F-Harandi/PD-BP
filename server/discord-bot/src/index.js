// Starts the bot: config, the manual (reloaded every hour), state, Claude, then Discord.
import { loadConfig } from './config.js';
import { loadManual } from './docs.js';
import { State } from './state.js';
import { Claude } from './claude.js';
import { Bot } from './bot.js';

const HOUR = 60 * 60 * 1000;

for (const key of ['DISCORD_TOKEN', 'ANTHROPIC_API_KEY']) {
  if (!process.env[key]) {
    console.error(`${key} isn't set (see .env.example)`);
    process.exit(1);
  }
}

const cfg = loadConfig();
const state = new State(cfg.dataDir);
let manual = await loadManual(cfg.docsUrl);
console.log(`manual: ${manual.pages.size} pages (rev ${manual.rev})`);
setInterval(async () => {
  try {
    const next = await loadManual(cfg.docsUrl);
    if (next.rev !== manual.rev) console.log(`manual: now rev ${next.rev}`);
    manual = next;
  } catch (e) {
    console.error('manual: reload failed, keeping the one I have:', e.message);
  }
}, HOUR).unref();

let bot;
const claude = new Claude({
  budgetUsd: cfg.dailyBudgetUsd,
  state,
  onBudget: (usd) => bot?.log(`Today's budget ($${cfg.dailyBudgetUsd}) is spent ($${usd.toFixed(2)}): no more answers or checks until midnight UTC.`),
});
bot = new Bot({ cfg, claude, state, manual: () => manual });

for (const sig of ['SIGINT', 'SIGTERM']) {
  process.on(sig, async () => {
    state.flush();
    await bot.client.destroy();
    process.exit(0);
  });
}

await bot.start(process.env.DISCORD_TOKEN);
