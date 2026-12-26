// The games table's rows (README.md's "Supported games", exported into compat.json) told apart two ways: the system a
// game runs on, from the brackets README ends its name with ("(GB)", "(GBC)", "(DS)", "(3DS, Android + computers)"; none =
// a GBA game), and whether it's one of Nintendo's own games or a ROM hack. Matrix.astro's chips and the ROM check
// page's versions cards both go by it.

/** Systems in the order the chips show them: [key, label]. GB and GBC share the GAME BOY chip. */
export const SYSTEMS = [['gb', 'GAME BOY'], ['gba', 'GBA'], ['ds', 'DS'], ['3ds', '3DS']];
/** What a row's tag says for its own system. */
export const SYSTEM_LABEL = {
  GB: 'GAME BOY', GBC: 'GAME BOY COLOR', GBA: 'GAME BOY ADVANCE', DS: 'NINTENDO DS', '3DS': 'NINTENDO 3DS',
};
const BRACKET_SYSTEMS = ['GB', 'GBC', 'DS', '3DS'];

/**
 * The official games, by their name in README's table without the system bracket. Patched official games the app
 * reads as the original (a randomizer's output, MWisBest's clock fix) count as the game itself. A new official
 * game in README goes here, else it shows as a ROM hack (test/gameRows.test.js checks every name here is still in
 * the table, so a rename shows up).
 */
export const OFFICIAL = [
  'Red / Blue', 'Yellow', 'Gold / Silver', 'Crystal',
  'FireRed', 'LeafGreen', 'Emerald', 'Ruby', 'Sapphire', "Emerald, MWisBest's RTC + RNG fix", 'FireRed / Emerald, randomized',
  'Diamond / Pearl', 'Platinum', 'HeartGold', 'SoulSilver', 'Black', 'White', 'Black 2', 'White 2', 'Conquest',
  'X / Y', 'Omega Ruby / Alpha Sapphire', 'Sun / Moon', 'Ultra Sun / Ultra Moon',
];
const OFFICIAL_PREFIXES = ['Mystery Dungeon: '];

/**
 * A README game name taken apart: `name` without the system bracket, `system` (GB / GBC / GBA / DS / 3DS), `chip`
 * (its SYSTEMS key), `note` (the rest of the bracket: "Android + computers"), `official`.
 */
export function classify(game) {
  let name = game;
  let system = 'GBA';
  let note = null;
  const m = /^(.*?)\s*\(([^()]*)\)$/.exec(game);
  if (m) {
    const [first, ...rest] = m[2].split(/,\s*/);
    if (BRACKET_SYSTEMS.includes(first)) {
      name = m[1];
      system = first;
      note = rest.join(', ') || null;
    }
  }
  const official = OFFICIAL.includes(name) || OFFICIAL_PREFIXES.some((p) => name.startsWith(p));
  const chip = system === 'GBC' ? 'gb' : system.toLowerCase();
  return { name, system, chip, note, official };
}

/**
 * The table's rows by game, in README's order: one entry a game with its versions (a row each in README: `{ version,
 * beta }`, beta = the beta's version when only the newest beta reads it), the classify() fields and `beta` (set when
 * only the newest beta reads every row of it).
 */
export function gamesOf(rows) {
  const byGame = new Map();
  for (const r of rows) {
    if (!byGame.has(r.game)) byGame.set(r.game, { game: r.game, ...classify(r.game), versions: [], rows: [] });
    const g = byGame.get(r.game);
    g.versions.push({ version: r.version, beta: r.beta });
    g.rows.push(r);
  }
  return [...byGame.values()].map(({ rows: own, ...g }) => ({ ...g, beta: own.every((r) => r.beta) ? own[0].beta : undefined }));
}
