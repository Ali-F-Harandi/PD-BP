// The bot's settings: config.json (committed: channel ids aren't secret), then CONFIG_PATH's file over it, then a few
// environment variables. Secrets (DISCORD_TOKEN, ANTHROPIC_API_KEY) only ever come from the environment.
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
export const ROOT = join(here, '..');

export const MODES = ['off', 'shadow', 'on'];

function merge(base, over) {
  if (over === undefined) return base;
  if (Array.isArray(base) || typeof base !== 'object' || base === null) return over;
  const out = { ...base };
  for (const [k, v] of Object.entries(over)) out[k] = merge(base[k], v);
  return out;
}

function mode(value, fallback) {
  if (value === undefined || value === '') return fallback;
  if (!MODES.includes(value)) throw new Error(`mode must be one of ${MODES.join(' / ')}, got "${value}"`);
  return value;
}

/** The merged config. [env] and [read] are for tests. */
export function loadConfig(env = process.env, read = (p) => readFileSync(p, 'utf8')) {
  let cfg = JSON.parse(read(join(ROOT, 'config.json')));
  if (env.CONFIG_PATH) cfg = merge(cfg, JSON.parse(read(env.CONFIG_PATH)));
  cfg.modes = {
    help: mode(env.HELP_MODE, cfg.modes.help),
    reports: mode(env.REPORTS_MODE, cfg.modes.reports),
    moderation: mode(env.MODERATION_MODE, cfg.modes.moderation),
  };
  for (const m of Object.values(cfg.modes)) mode(m, 'off');
  if (env.HELP_MODEL) cfg.models.help = env.HELP_MODEL;
  if (env.DAILY_BUDGET_USD) cfg.dailyBudgetUsd = Number(env.DAILY_BUDGET_USD);
  if (env.AUTO_REMOVE) cfg.autoRemove = env.AUTO_REMOVE === 'true';
  if (env.BOT_LOG_CHANNEL) cfg.channels.botLog = env.BOT_LOG_CHANNEL;
  if (env.MOD_LOG_CHANNEL) cfg.channels.modLog = env.MOD_LOG_CHANNEL;
  cfg.dataDir = env.DATA_DIR ?? join(ROOT, 'data');
  return cfg;
}
