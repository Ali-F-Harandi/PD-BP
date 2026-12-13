# PokeDaisy's Discord bot

Answers #help posts from the manual, asks #bug-reports / #beta-feedback posts for what they're missing, and helps
moderate. Why and how it decides: [docs/plans/discord-bot.md](../../docs/plans/discord-bot.md).

Node 22, discord.js and the Anthropic SDK. It imports the website's docs search
(`website/src/lib/docsearch.js`) and reads the manual from `https://pokedaisy.com/api/docs/v1/docs.json`.

## Set it up once

1. **Discord app.** In the [Developer Portal](https://discord.com/developers/applications): New Application,
   then Bot: Reset Token (that's `DISCORD_TOKEN`), turn **Message Content Intent** on, and Public Bot off.
2. **Invite it** with this link, the app's id in place of `APP_ID`:
   `https://discord.com/oauth2/authorize?client_id=APP_ID&scope=bot&permissions=1374389611584`
   (View Channels, Send Messages, Send Messages in Threads, Read Message History, Add Reactions, Manage Messages,
   Moderate Members). In Server Settings > Roles, drag its role above the members' roles, or it can't time anyone out.
3. **Two private channels**, seen by moderators and the bot only: `#bot-log` and `#mod-log`. Put their ids in
   `.env` (Developer Mode on, right click > Copy Channel ID). Make sure the bot can read #rules.
4. **Moderator roles** (optional): their ids in `config.json`'s `moderatorRoleIds`, for the repeat-offender ping.
   Anyone with Manage Messages counts as staff whatever their role: the bot never moderates or answers over them.
5. **AutoMod** (Server Settings > AutoMod), the free first layer: Block Mention Spam, Block Spam Content, Flagged
   Words, and a keyword rule with ROM-site names. Server Settings > Safety Setup: the explicit media filter on for
   everyone (the bot doesn't look at pictures for moderation).
6. **Anthropic key**: an API key from the Console (`ANTHROPIC_API_KEY`). Set a monthly spend limit there too; the
   bot's own `dailyBudgetUsd` ($3) is the second guard.

## Modes

Each job is `off`, `shadow` (decides everything, posts nothing, writes what it would have done to #bot-log) or `on`.
All three start in `shadow`. `config.json` (`modes`, `autoRemove`) or `.env` (`HELP_MODE`, `REPORTS_MODE`,
`MODERATION_MODE`, `AUTO_REMOVE`). Suggested: a week of shadow, then help on, reports on, moderation on with
`autoRemove` false (everything to #mod-log), and `autoRemove` true once #mod-log looks right.

## Run it

```bash
cd server/discord-bot && npm install && cp .env.example .env
```

```bash
node --env-file=.env src/index.js
```

Try its decisions without Discord (each run calls Claude, a few cents; reads `ANTHROPIC_API_KEY` from `.env`):

```bash
node --env-file=.env src/try.js help "How do I turn on fast forward?"
```

```bash
node --env-file=.env src/try.js report bug-reports "The game crashes when I open the map"
```

```bash
node --env-file=.env src/try.js moderate "free nitro at discord.gg/abc" "where can I download the firered rom"
```

`node src/try.js pages "<question>"` shows the pages the site's search picks, with no Claude call.

Tests (no network, no Claude; they build the manual from `docs/manual` with the website's code, so run
`npm install` in `website/` first):

```bash
npm test
```

## Deploy (the co-op relay's VM)

One more container on the e2-micro, ~80 MB; it opens no port. On the VM
(`gcloud compute ssh coop-relay --tunnel-through-iap`):

```bash
git clone --depth 1 --filter=blob:none --sparse https://gitlab.com/pokedaisy/pokedaisy.git /opt/pokedaisy
```

```bash
cd /opt/pokedaisy && git sparse-checkout set server/discord-bot website/src/lib
```

Then put the `.env` in `server/discord-bot/` (`chmod 600`) and start it:

```bash
cd /opt/pokedaisy && sudo docker compose -f server/discord-bot/compose.yml up -d --build
```

To update: `git pull` and the same `up -d --build`. Logs: `sudo docker compose -f server/discord-bot/compose.yml
logs -f`. Its state (threads, removals, today's spend) is in the `bot_data` volume.
