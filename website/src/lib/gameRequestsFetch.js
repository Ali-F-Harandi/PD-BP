// The game requests' list at build time (gameRequests.js has how the page uses it). PD_GAME_REQUESTS_FIXTURE=<path> reads
// that file instead (test/fixtures/game-requests.json: invented games in every state) and tells the page not to fetch
// the live list in the browser, which would replace it. A failure (offline, the function not deployed yet) is an empty
// list, never a failed build: the page shows its empty state and the browser tries again.
// The blocked games' titles come from the app's BlockedGames.kt when the repo is there: a game listed by mistake under
// one of them is left off the page (the owner's script refuses them too).
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { LIST_URL, blockedTitles, isBlocked, normalizeList } from './gameRequests.js';

let cached;

/** The blocked games' folded titles, or [] when the app's source isn't beside the site. */
export function loadBlocked() {
  try {
    // From the working directory (website/): in a build this file runs from dist/, where import.meta.url leads nowhere.
    return blockedTitles(readFileSync(resolve(process.cwd(), '../shared/src/commonMain/kotlin/com/pokedaisy/app/companion/data/BlockedGames.kt'), 'utf8'));
  } catch {
    return [];
  }
}

/** { list (normalized, blocked games out), live (the browser should fetch it again), blocked }. */
export async function getGameRequests() {
  if (cached) return cached;
  const blocked = loadBlocked();
  const keep = (list) => list && { ...list, games: list.games.filter((g) => !isBlocked(g.name, blocked)) };
  const fixture = process.env.PD_GAME_REQUESTS_FIXTURE;
  if (fixture) {
    cached = { list: keep(normalizeList(JSON.parse(readFileSync(resolve(fixture), 'utf8')))), live: false, blocked };
    return cached;
  }
  let list = null;
  try {
    const res = await fetch(LIST_URL, { headers: { 'User-Agent': 'pokedaisy-website' }, signal: AbortSignal.timeout(10000) });
    if (res.ok) list = normalizeList(await res.json());
    else if (res.status !== 404) throw new Error(`HTTP ${res.status}`);
  } catch (e) {
    console.warn(`[game-requests] couldn't read the list: ${e.message}`);
  }
  cached = { list: keep(list), live: true, blocked };
  return cached;
}
