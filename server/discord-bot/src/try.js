// Tries the bot's brains from the command line, without Discord. Each run calls Claude (it costs a few cents).
//   node src/try.js help "How do I turn on fast forward?"
//   node src/try.js report bug-reports "The game crashes when I open the map"
//   node src/try.js moderate "free nitro here discord.gg/abc" "anyone know where to get the firered rom?"
//   node src/try.js pages "fast forward speed"            (no Claude: what the site's search picks)
// DOCS_URL=<url> or DOCS_FILE=<docs.json> to use another manual than pokedaisy.com's.
import { readFileSync } from 'node:fs';
import { loadConfig } from './config.js';
import { Manual, loadManual } from './docs.js';
import { State } from './state.js';
import { Claude } from './claude.js';
import { answer, formatAnswer } from './help.js';
import { checkReport } from './reports.js';
import { batchText, judge } from './moderation.js';

const [what, ...args] = process.argv.slice(2);
const cfg = loadConfig();
const manual = process.env.DOCS_FILE
  ? new Manual(JSON.parse(readFileSync(process.env.DOCS_FILE, 'utf8')))
  : await loadManual(process.env.DOCS_URL ?? cfg.docsUrl);
const state = new State(null);
const claude = () => new Claude({ budgetUsd: 1, state });
const spent = () => console.log(`\n(spent $${state.spend().usd.toFixed(4)})`);

if (what === 'pages') {
  for (const p of manual.select([], [args.join(' ')])) console.log(`${p.slug} (${p.text.length} chars)`);
} else if (what === 'help') {
  const r = await answer({ manual, claude: claude(), models: cfg.models, post: { text: args.join(' ') } });
  console.log(r?.covered ? formatAnswer(r) : `Not covered (pages: ${r?.pages.join(', ') ?? 'none'})`);
  spent();
} else if (what === 'report') {
  const [forum, ...text] = args;
  console.log(await checkReport({ claude: claude(), models: cfg.models, forum, post: { text: text.join(' ') } }));
  spent();
} else if (what === 'moderate') {
  const rules = process.env.RULES_FILE ? readFileSync(process.env.RULES_FILE, 'utf8') : readFileSync(new URL('../test/rules.txt', import.meta.url), 'utf8');
  const batch = args.map((text, i) => ({ id: String(i), channelName: 'general', text, attachments: [], accountCreated: Date.now() - 400 * 864e5, joined: Date.now() - 30 * 864e5 }));
  console.log(batchText(batch));
  console.log(await judge({ claude: claude(), models: cfg.models, rules, batch }));
  spent();
} else {
  console.log('usage: node src/try.js help|report|moderate|pages ...');
}
