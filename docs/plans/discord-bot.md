# Discord helper bot

A bot for PokeDaisy's Discord server (2026-12-01, the user's request) with three jobs:

1. **#help**: answer a new post from the manual, with links to the pages it used.
2. **#bug-reports / #beta-feedback**: ask once for what a report is missing (device, app version, game...).
3. **Moderation**: spot posts that break the server's rules; remove the clear cases, send the rest to the
   moderators.

Code: `server/discord-bot/` (Node 22, discord.js, the Anthropic SDK), beside the co-op relay and run on the same
VM. Its README has setup and deploying. The decisions (`help.js`, `reports.js`, `moderation.js`, `prompts.js`)
don't touch Discord, so `src/try.js` runs them from the command line; `bot.js` is the Discord side.

## Why our own bot

No open-source project covered all three (looked at 2026-12-01: DocsGPT and its Discord extension, LLMod,
Modcord, Liquid Mod, Answer Overflow). DocsGPT answers from docs but brings a whole stack (database, vector store)
for 41 pages. We already have what that stack is for:

- the manual as JSON, `https://pokedaisy.com/api/docs/v1/docs.json` (the app's HELP reads it too), and
- its search, `website/src/lib/docsearch.js`, synonyms included.

So the bot imports the site's search as is: no embeddings, no import step. A manual change reaches the bot with the
next site deploy (it reloads the JSON every hour).

## Channels

All in server 1563861809046495260 (`config.json`):

| Channel | Id | Kind | Job |
|---|---|---|---|
| #help | 1565722720627331133 | forum | answer the first post |
| #bug-reports | 1565722288853098537 | forum | ask for missing details |
| #beta-feedback | 1572987868509380609 | forum | ask for missing details |
| #rules | 1563905551081930842 | text | read for moderation, every hour |
| the other-languages channel | 1569434236312621066 | text | rule 5 (English) doesn't apply |
| every other channel | | | moderation |

Plus two private channels the user makes: **#bot-log** (what the bot did, shadow-mode output, help answers marked
unhelpful, its daily spend) and **#mod-log** (posts for a moderator to decide, with buttons).

## How each job works

### #help

On a new #help post (its first message, screenshots included, at most 2):

1. **Find pages.** Claude Haiku 5.5 gets the manual's table of contents (title + summary of each page) and the
   question, and returns up to 4 pages plus a search query. The site's search runs on the question and on that
   query. Up to 5 pages, about 20k tokens, go on to the answer. A page too big for that (the settings reference)
   is cut to its sections that matched.
2. **Answer.** Claude Sonnet 5.5 (effort `low`) answers from those pages only, as JSON: the answer, whether the
   pages covered it, which pages it used. Covered: posted with links to the pages and two buttons, HELPED /
   ASK A HUMAN (a press goes to #bot-log). Not covered (or a bug rather than a question): no reply at all, just a
   note in #bot-log, so the thread looks unanswered to the people who usually help.
3. Later in the thread the asker gets another answer only when they reply to the bot's message or mention it
   (at most 3 a thread). Anyone mentioning the bot elsewhere gets the same treatment in a reply.

The bot stays quiet in a thread a moderator / the developer has already answered.

### #bug-reports and #beta-feedback

On a new post, Haiku reads the first message (and its screenshots' names) and says which of these it lacks:

- bug: device, app version, game (name and version, never the file), what happened, how to make it happen;
- beta feedback: the beta's number, device, game.

It also says when the post is really a question: then the #help answer runs instead. If something is missing it
asks once, listing only that, in two or three short lines. When the author writes again, it checks again and
either reacts ✅ (complete) or asks one last time (2 asks at most a thread). Screenshots and logs are asked for
only when the report is about something you'd see.

### Moderation

Discord's own **AutoMod** goes first (free, instant): turn on its spam, mention-spam and keyword filters, and add
the usual ROM-site names to a keyword rule. The bot sees what gets past it.

Every message outside #bot-log / #mod-log from someone without a staff role, longer than a few characters or with a
link / file, goes into a batch; every 20 seconds (or 25 messages) Haiku checks the batch against the rules, read
live from #rules. For each flagged message it gives the rule, how sure it is and a one-line reason:

| Verdict | What happens |
|---|---|
| `remove` (sure, rules 2, 7, 8 or 9: ROMs / piracy, spam / ads / scams, leaked keys or personal info, NSFW) | message deleted; a short notice in the channel, gone after 30 s; the message's text in #mod-log with TIME OUT 1H / 1D buttons |
| `review` (anything else, or not sure) | #mod-log with DELETE / TIME OUT 1H / DISMISS buttons |
| `ok` | nothing |

The bot never bans and never times out on its own. Reminders for rules 4-6 (wrong channel, English, "when is it
coming") go to #mod-log too; a moderator decides whether to say something. Three removals in 30 days for one person
ping the moderators in #mod-log.

## Modes and rollout

Each job is `off`, `shadow` (does everything but post: writes to #bot-log what it would have done) or `on`
(`config.json`, or `HELP_MODE` / `REPORTS_MODE` / `MODERATION_MODE`). Rollout:

1. A week of all three in `shadow`. Read #bot-log; tune the prompts.
2. #help `on`, then reports `on`.
3. Moderation `on`. Until a week of `on` looks right, `autoRemove` stays false: everything goes to #mod-log.

## Cost

List prices (2026-11): Haiku 5.5 $0.10 / $0.50 per million tokens in / out (prompts under 100k), Sonnet 5.5
$2 / $10. The rules and the table of contents sit at the front of the prompt with cache control.

| Job | Per call | Guessed volume | A month |
|---|---|---|---|
| #help (router + answer) | ~3 cents | 30 a day | ~$25 |
| reports | ~0.1 cent | 20 a day | <$1 |
| moderation (batches) | ~0.05 cent a batch | ~1,000 messages a day | ~$1-5 |

`dailyBudgetUsd` (default $3) stops every Claude call for the rest of the day (UTC) once spent, with one line in
#bot-log. Spend is counted from each response's `usage`. `HELP_MODEL=claude-haiku-5-5` cuts #help to ~$2 a month
if its answers hold up.

## Rules the prompts carry

- Answer from the given pages only; say so when they don't cover it. Never invent a setting, a menu or a date.
- Never help find ROMs, BIOS or firmware, and never link a site that has them (rule 2).
- Never promise a release, game or feature (rule 6).
- Short and plain: second person, straight apostrophes, no em / en dashes, no headings. Each answer ends with
  "AI answer from the manual" so nobody takes it for the developer.
- Where to get the app: pokedaisy.com (GitHub is suspended since 2026-11-26).

## Privacy

Only message text, attachment names and up to two images per help post go to Anthropic's API (not used for training
by default). No user ids or names go to the model: messages are numbered within a batch. The bot keeps per-thread
state and removal counts (user id + time) in `data/state.json` on the VM, nothing else.

## Hosting

The co-op relay's VM (Google Cloud e2-micro, docker compose): one more container, ~80 MB of memory, no port
opened (the bot connects out to Discord). Firebase Functions / Cloud Run don't fit: reading every message needs a
connection that stays open. Secrets (`DISCORD_TOKEN`, `ANTHROPIC_API_KEY`) live in an `.env` on the VM, never in the
repo.

## Later

- Feed complete bug reports into the project hub (it already tracks feedback).
- Answer Overflow on #help, so solved threads show up in web searches.
- A weekly #bot-log summary: answers, HELPED / ASK A HUMAN counts, removals, spend.
