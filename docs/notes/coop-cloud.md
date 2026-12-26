# Co-op link, joined battles, cloud sync, friends and trades

**Co-op link** (`companion/coop/`; docs/DEVELOPMENT.md's "Co-op connection"): pure Kotlin, no native code - `RelayCoopTransport` over
our own WebSocket relay (a separate program, never in the APK, in a private repo since 2026-12-22: never add it here; `app/src/relayTest` runs only where its checkout is found) plus direct
TCP and Android NSD on the same Wi-Fi, every path carrying a Noise IK channel (`CoopChannel`, `Noise_IK_25519_AESGCM_SHA256`, Bouncy
Castle's X25519), poll-based (`poll()`); nothing from the network reaches game memory (`CoopSafetyTest`); pairs per save
(`CoopSaveId`), English Emerald (German, BPED: seeing each other only), refused with cheats loaded; the relay URL (`COOP_RELAY_URL`) is a build secret, never committed,
and with none the link is the same Wi-Fi and BY IP only. **Behind `FeatureFlags.coop`** (off; `-Ppokedaisy.coop=true` /
local.properties / marker `files/features/coop`): its rows' keywords sit in `FLAGGED_SETTING_KEYWORDS` and the manual page is a draft
in `docs/manual-drafts/coop.md` (move it into `docs/manual/` with the settings-reference / synonyms entries when the flag goes).
Transport start / close / poll never on the UI thread.

**Co-op joined battles** (Emerald, behind the same flag; docs/DEVELOPMENT.md's "Co-op joined battles" and "The link bridge", messages `0x0200`-`0x02FF`):
a nearby free partner (same map, within SETTINGS > CO-OP > NEARBY RANGE, `Prefs.coopNearbyRange`, 2 / 4 / 8 / 16 / 32 steps) joins a wild,
two-trainer or one-trainer (2+ Pokémon) battle with their first three able Pokémon, and a story battle (gym leader, rival, a boss) in every save when they
stand at the same spot (same trainer, not beaten; the game's own choose-three screen). **A joined battle is Emerald's own link battle on both devices** (the tower's
link multi, host = link master, `pk_coop_link*.c`, link.c's blocks carried by `CoopLinkFlow` over the co-op link, no serial emulation): each player sees it from their
own side with their own game's menus, the app draws only the join prompt, the waits and notices. Rules: the prize is what a two-trainer battle pays (no x2); a ball works
only with one wild Pokémon left and whoever catches it keeps it (the host holds the partner's catch until the partner has saved it); the EXP is one normal battle's total shared between the two sides (a foe's yield halved per side), each side's bag is its own; a player
blacks out only when no Pokémon in the whole party can fight; PLAYER LOOK / TEXT LOOK must be off; a dropped link waits 60 s, then a story battle is a loss with a blackout for
both (every save, also on the team-pick screen) and any other battle ends for both with no prize, the trainer not beaten, what was earned kept, no evolution from it. A stop
always puts the game back before any resume / suspend state is written (a stop that can't be confirmed writes none). Its manual text is the "Battling together" part of the draft.

**Cloud sync** (the app's side: `cloud/`, `CloudSettingsPages.kt`, `CloudFriendsPages.kt`; docs/DEVELOPMENT.md's "Cloud sync"; manual
draft `docs/manual-drafts/cloud-sync.md`): every game's save (+ older versions) in the project's Firebase, **saves only, never games** (the user's call,
2026-11-24: don't bring cloud ROMs back), by tier (Free and Basic: `CloudLimits.kt` mirrors the server's numbers), **off by default
again** (`FeatureFlags.cloudSync`, the user's call for 1.7.0, 2026-11-27: its manual page a draft, its keywords in `FLAGGED_SETTING_KEYWORDS`;
`-Ppokedaisy.cloudSync=true` / marker `cloudsync` turn it on) in a build with `firebase.apiKey` /
`firebase.bucket` / `google.webClientId` (never committed; empty = no cloud). REST only, no Firebase SDK in the app. **The server and the web
pages are a private repo** (`pokedaisy-cloud` on gitlab.com/pokedaisy, since 2026-11-27, the user's call): Cloud Functions (codebase `cloud`),
Firestore's and Storage's rules, the players' pages and the admin page on `cloud.pokedaisy.com` (`website/firebase.json` redirects `/cloud/`,
`/link/`, `/admin/cloud/` there). Never add the server's code, rules or web pages back here, and never deploy Firestore's rules or `functions:cloud`
from this repo: Firestore takes one rules file, which the cloud repo puts together from `website/firestore.rules` (its `// @cloud-rules` line)
and deploys. **Invite only, enforced by the server** (the user's rule): people on the list are **members** (paying ones later), never "testers";
nothing in the app is trusted (the repo is public and the key ships in every APK); forks get no cloud anyway (`CloudOrigin`: our package + our signing keys only, and every request names its package / certificate for the API key's Android restriction). **A stale save never overwrites newer progress**: `SyncPlanner`
(a per-game baseline: both changed = a conflict the player picks, nothing lost) and the server (a head moves only rev -> rev + 1). Never write a
save without a backup first (`SaveHooks.backup`), never while a core has it open, never count a blank save as progress; save files only, no
states (the user's call). Sign-in: Google (Credential Manager) or a code (`/link/`, ADD A DEVICE). The web reads a ROM hack's save with the
rules sheet the app sends from the player's ROM (`Gen3WebSheet` / `cloud/CloudRules.kt`) and draws sprites from the sheet the app sends
(`cloud/CloudArt.kt`): what the app sends and how the cloud repo's JavaScript reads it change together (docs/DEVELOPMENT.md's "Cloud sync"
lists what must stay in step).
The Linux / Windows host syncs too (`linux/cloud*.c`, 2026-12-02, players' most asked missing piece: phone + PC / Steam Deck): the
app's client ported to C over the same REST calls, `-DPOCKET_CLOUD=ON` + the keys (off by default), USE A CODE only; keep `cloud.c` /
`cloud_plan.c` in step with `FirebaseCloudApi` / `SyncPlanner` (`linux-cloud-test`, the cloud repo's `test/e2e/pc-client.test.js`).
RetroAchievements go up beside each game's save (`cloud/CloudAchievements.kt`, `linux/cloud.c`'s `cloud_put_achievements`, 2026-12-05,
the user's picks: the app sends rcheevos' list, no RA key or account link on the server; shown on the web's game cards, Overview,
ACHIEVEMENTS tab and friends' cards, and the app's CLOUD SAVES; CLOUD SYNC > ACHIEVEMENTS turns it off).

**More cloud** (2026-11-25, the user's picks of the low-risk ones): SETTINGS on the app's CLOUD SYNC page (the SETTINGS FILE's text;
`cloud_*` prefs never travel), and **FRIENDS** (by code only: no search, no public profile, no free text between players) with **trades**
between friends' Gen 3 saves, PC to PC by the games' rules; in the app, CLOUD SYNC > FRIENDS (`CloudFriendsPages.kt`, `cloud/CloudTrades.kt`,
`Gen3CloudTrade`; each step through `Cloud.trade`, which syncs the game before and after); DS saves (Gen 4 / 5, one generation at a time) trade
in the app only, read with the device's own cart (`CloudTradeSave`, `Cloud.cartFinder`); a ROM hack's Gen 3 save trades with the same hack only
(`E:<hack>`), by its own rules. Keep it friends-only: never a public pool, search, chat, public pages with game sprites, selling, or Nintendo's
service names (GTS, Wonder Trade...).
