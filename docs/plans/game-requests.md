# Most requested games: a voting page on pokedaisy.com

Status: approved 2026-12-09 (the page named after the Discord channel, game-requests).

## What it is

`/game-requests/` (and `/<lang>/game-requests/`): a ranked list of the games players asked PokeDaisy to support, each with its
total, a small per-platform breakdown, an optional PLANNED FOR vX pill, and an UPVOTE button that needs no account.
Games that got support (or an official kit) leave the ranking for a NOW SUPPORTED list under it, with their pill and a
link to the game's page / the kit. Linked from the roadmap, the feedback form's game request tab and the footer.

Only the owner adds games (an admin script, below). Visitors can't create entries: a game that isn't listed goes
through the feedback form as today. That keeps spam, blocked games and duplicate spellings off the page.

## Storage (Firestore, project `pokedaisy`, no client access)

- `gameRequests/{id}`: one game. `id` is a slug (`boundless-black-2`).
  ```
  { name: 'Boundless Black 2', system: 'nds',              // gba / gb / nds / 3ds / pc / other: a small tag
    counts: { votes: 12, form: 332, discord: 40, github: 3, gitlab: 0, reddit: 5 },
    plannedIn: '1.7.1' | null,                             // shown as PLANNED FOR v1.7.1
    links: { game: '<compat title>' | null, kit: 'official.<id>' | null, page: '<gamePages slug>' | null },
    hidden: false, createdAt, updatedAt }
  ```
  `counts` keeps every platform apart; the page's total is their sum. The keys are one list in
  `functions/game-requests.js` (`PLATFORMS`): adding a platform is a line there and its label's translations.
  - `votes` = this page's upvotes, written only by the vote function (the admin script never sets it).
  - `form` = the website's request form (the hub's `website_feedback` game groups), `discord` / `github` / `gitlab` /
    `reddit` = what the owner reads off those (requests plus their upvotes), all set by the admin script.
- `gameRequestVotes/<game>_<sha256(device id)>`: one per (game, device), `{ game, at }`, kept.
- `gameRequestIpVotes/<game>_<hmac(ip)>`: `{ game, count, at }`, deleted 30 days after its last vote (daily cleanup).
- `gameRequestLimits/<hmac(ip)>`: the hourly counter, deleted after 2 days.
- Rules: the catch-all `/{document=**}` already closes both to clients. Explicit `allow read, write: if false` blocks are
  added to `website/firestore.rules` for the record; they change nothing, so the cloud repo can pick them up whenever.

## The API (one new function, `gameRequests`, in `website/functions/index.js`; pure helpers in `game-requests.js`)

- `GET /api/game-requests/v1/list.json`: `{ format: 1, games: [{ id, name, system, counts, total, plannedIn, links }] }`,
  hidden ones left out, cached 60 s at the edge. The build reads it too (like the roadmap's board) so the page is
  static HTML for search engines, then the browser fetches it again for fresh counts.
- `POST /api/game-requests/v1/vote` with `{ game, device, undo? }` -> `{ ok, voted, votes }` or `{ error }`.

## Voting without a login

1. The page makes a random device id once (`crypto.randomUUID()`, localStorage `pd-voter`) and sends it with a vote.
   The server stores only its SHA-256, so a stored id can't be replayed as anyone's.
2. The server takes the address (Cloudflare's `cf-connecting-ip`, the same `clientIp` as bug reports) and keeps only
   `HMAC-SHA256(secret, ip)`; the secret is a Firebase secret (`VOTE_SALT`), never in the repo, so a stored hash can't be
   matched against guessed addresses. Never the raw address.
3. In one transaction: refused if this device already voted for this game, or if this address already cast
   **3** votes for it (`PER_IP_PER_GAME`: a family or a school behind one address still gets a few); else both
   markers are written and `counts.votes` goes up by one. A per-address limit of 30 votes an hour across all games
   (a counter doc under the same hash, cleaned like the bug reports' limits) stops a script walking the list.
4. UNDO (a second tap) takes the vote back for the same device: its marker and the address count go, `votes` down one.
5. The page also remembers its votes in localStorage, so the button shows VOTED without asking the server.

Limits, said plainly: anyone who clears their storage *and* changes address (a VPN, mobile data) can vote again; the
3-per-address allowance lets one person with an empty localStorage vote up to 3 times from home; address markers go
after 30 days, so after that a cleared browser can vote once more. It resists casual repeat voting, not a determined
bot. If that becomes a problem: Cloudflare Turnstile on the vote button (free, no account for players) is the next step.

## Supported / kit / planned (the pills)

- **SUPPORTED** comes from `compat.json` at build time (the site deploys with each release, so it matches the
  released app): a request whose `links.game` names a compat title (any version of it) is supported. Reads
  "SUPPORTED IN v{plannedIn}" when `plannedIn` was set, else "SUPPORTED". A game in the newest beta's compat
  (`betaRelease.js`) reads "IN THE v{x} BETA".
- **KIT AVAILABLE** comes from the live kits catalog (`/api/kits/v1/kits.json`) by `links.kit`, so a kit published
  between releases shows without a deploy. Links to `/kits/`.
- **PLANNED FOR v{x}** from `plannedIn` while it's neither.
- The admin script fills `links` itself when a request's name matches a compat title or a kit name (after the
  same normalising as the ROM check: case, accents, "Pokemon", versions), and prints what it couldn't match.
- A request with a game page (`links.page`, `src/lib/gamePages.js`) links to `/g/<slug>/`.
- Supported and kit games stop taking votes and move to NOW SUPPORTED (most requested first).

## Admin: `website/scripts/game-requests.mjs` (run by the owner, nothing deployed)

Uses `firebase-admin` from `website/functions/node_modules` with the Mac's gcloud application default credentials
(already set up, quota project `pokedaisy`):

```
node scripts/game-requests.mjs list
node scripts/game-requests.mjs add "Pokemon Journey" --system gba
node scripts/game-requests.mjs set journey --discord 14 --github 2 --planned 1.7.1
node scripts/game-requests.mjs set journey --planned none --kit official.journey
node scripts/game-requests.mjs import requests.json          # many at once, see below
node scripts/game-requests.mjs hide journey | merge journey-v2 journey
```

`set` only writes the fields given (never `votes`), so boosting Discord never touches the site's votes. Every name goes
through a blocked check (the titles in `BlockedGames.kt`, parsed from the repo) and is refused if it matches, so a
blocked game can't be listed by accident.

**From the hub**: no direct link between the hub and this store (the hub is private, this repo is public). The step is
manual: ask Claude to "refresh the requested games' counts"; it reads the hub (`website_feedback` kind game: per game
key counts; `top_requests` and the Discord / GitHub / GitLab threads for the rest), writes a `requests.json`
(`[{ id, name, system, counts: { form, discord, ... } }]`) in the scratchpad, shows it, and runs `import` on the
owner's OK. The first import seeds the list (I'd take the top ~40 game keys, merging spellings like "bndlssblck2" into
their game).

## The page

- `src/views/GameRequests.astro` (+ `src/pages/game-requests/index.astro`, `src/pages/[lang]/game-requests/index.astro`), pure
  rendering in `src/lib/gameRequests.js` (shared by build and browser, like `board.js`).
- Rows: rank, name, system tag, pills, total with a bar, the breakdown as small labelled numbers
  (SITE 12 · FORM 332 · DISCORD 40 ...; zero ones left out), UPVOTE / VOTED button. A search box filters the list.
  NOW SUPPORTED under it. "Not here? Ask for it" to `/feedback/#game`.
- Analytics: `game_vote` (`{ action: vote | undo, ok: yes | no }`, no game id) added to `analytics.js`' `EVENTS`.
- Text through `tr()` with all eight translations; game names stay as they are. No dashes.

## Tests (`website/test/game-requests.test.js`)

Helpers only, like the other function tests: request / vote body validation, platform totals, marker ids, the HMAC (no raw
IP anywhere in what's written), per-address and per-hour limits, undo, blocked-name refusal, compat / kit matching,
the page's ordering and pills. Plus `i18n.test.js` and `analytics.test.js` for the new keys and event.

## Docs

- `website/README.md`: "Requested games" (the contract, the admin script, deploy steps).
- Manual: one line where it explains asking for a game (`docs/manual/`), pointing to the page.
- README: a line under the website / feedback part.

## Deploying (the owner, later, with a release)

1. `firebase functions:secrets:set VOTE_SALT` (a long random value).
2. `firebase deploy --only functions:default` (adds `gameRequests` and its cleanup) and hosting with the release.
3. The rules' explicit blocks: whenever the cloud repo next takes `website/firestore.rules` (no change in behaviour).
4. Seed: the first `import` (above).
