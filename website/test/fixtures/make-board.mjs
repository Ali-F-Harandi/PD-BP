// Writes board.json beside it: a public board (src/lib/board.js) with every type and column, invented entries only.
//   node test/fixtures/make-board.mjs        then build or run the dev server with PD_BOARD_FIXTURE=test/fixtures/board.json
import { writeFileSync } from 'node:fs';

export const NOW = Date.UTC(2026, 10, 30, 12); // 30 Nov 2026
const D = 864e5;
const v = {
  next: { name: '1.7.0', released: false, releasedAt: null, url: null },
  beta: { name: '1.7.0-beta.1', released: true, releasedAt: NOW - 2 * D, url: 'https://pokedaisy.com/releases/v1.7.0-beta.1/' },
  hot: { name: '1.6.2.2', released: true, releasedAt: NOW - 4 * D, url: 'https://pokedaisy.com/releases/v1.6.2.2/' },
  old: { name: '1.6.2', released: true, releasedAt: NOW - 6 * D, url: 'https://pokedaisy.com/releases/v1.6.2/' },
};
let n = 0;
const e = (o) => ({
  id: `fx${++n}`, type: 'bug', title: '', note: '', status: 'open', statusLabel: 'Open', page: 'known_issues', column: 'open',
  people: 1, seenIn: null, fixedIn: null, discussUrl: null, createdAt: NOW - 30 * D, updatedAt: NOW - D, closedAt: null, publishedAt: NOW - 3 * D, ...o,
});
const entries = [
  e({ title: 'Black screen after loading a save state in a DS game', note: 'Load the state a second time, or turn DS RESOLUTION back to ORIGINAL.', people: 14, seenIn: v.beta, discussUrl: 'https://discord.gg/example', about: { features: ['save-states'], systems: ['ds'], devices: ['windows', 'linux-pc'] } }),
  e({ title: 'Sound crackles at 4x fast forward on the Retroid Pocket 5', note: 'Use STEADY under FF MUSIC.', status: 'planned', statusLabel: 'Planned', column: 'planned', people: 6, seenIn: v.old }),
  e({ title: 'The HUD minimap shows the wrong floor in some caves', status: 'in_progress', statusLabel: 'In progress', column: 'in_progress', people: 3, seenIn: v.beta, about: { features: ['hud'], games: ['unbound'] } }),
  e({ title: 'Touch controls stay hidden after a controller disconnects', note: 'Set TOUCH CONTROLS to ON instead of AUTO.', status: 'fixed', statusLabel: 'Coming in 1.7', column: 'coming', people: 9, seenIn: v.old, fixedIn: v.next, discussUrl: 'https://www.reddit.com/r/PokeDaisy/' }),
  e({ title: 'Library covers flicker when scrolling fast', people: 1, about: { devices: ['android', 'Not An Id', 7] } }),
  e({ title: 'The app closes when rotating the phone in a game', status: 'released', statusLabel: 'Fixed', column: 'released', people: 7, seenIn: v.old, about: { devices: ['android'] }, fixedIn: v.hot, closedAt: NOW - 4 * D }),
  e({ title: 'Freezes on the title screen', people: 2, about: { devices: ['windows', 'mac'], games: ['unbound'] } }),
  e({ title: 'Wrong money shown in the status bar', status: 'released', statusLabel: 'Fixed', column: 'released', people: 2, fixedIn: { name: '1.5.0', released: true, releasedAt: NOW - 90 * D, url: null }, closedAt: NOW - 90 * D }),
  e({ title: 'Emulator speed differs from real hardware by a frame', status: 'wont_do', statusLabel: "Won't do", column: 'wont_do', people: 1 }),
  e({ type: 'feature', page: 'roadmap', title: 'A save state preview on the library cards', people: 22, discussUrl: 'https://discord.gg/example' }),
  e({ type: 'game', page: 'roadmap', title: 'Pokemon Starfall Crystal (v1.2)', people: 31 }),
  e({ type: 'request', page: 'roadmap', title: 'More colour themes for the companion', people: 4 }),
  e({ type: 'question', page: null, column: 'open', title: 'Does it run on a phone?', people: 2 }),
  e({ type: 'feature', page: 'roadmap', title: 'Cloud sync for save states', note: 'Saves first, states later.', status: 'planned', statusLabel: 'Planned', column: 'planned', people: 8 }),
  e({ type: 'game', page: 'roadmap', title: 'Pokemon Moonlit Ruby (v3.0)', status: 'in_progress', statusLabel: 'In progress', column: 'in_progress', people: 12 }),
  e({ type: 'feature', page: 'roadmap', title: 'Rebind hotkeys from the companion screen', status: 'fixed', statusLabel: 'Coming in 1.7', column: 'coming', people: 5, fixedIn: v.next }),
  e({ type: 'other', page: 'roadmap', title: 'A Korean translation of the app', status: 'released', statusLabel: 'Shipped', column: 'released', people: 3, fixedIn: v.old, closedAt: NOW - 6 * D }),
  e({ type: 'feature', page: 'roadmap', title: 'Online battles with strangers', note: 'Co-op stays between friends only.', status: 'wont_do', statusLabel: "Won't do", column: 'wont_do', people: 10 }),
  e({ type: 'request', page: 'roadmap', title: 'A bigger font option for the HUD', people: 0 }),
];
entries.sort((a, b) => b.people - a.people);

if (import.meta.url === `file://${process.argv[1]}`) {
  const board = { v: 1, project: { id: 'pokedaisy', name: 'PokeDaisy' }, generatedAt: NOW, versions: [v.next, v.beta, v.hot, v.old], entries };
  writeFileSync(new URL('./board.json', import.meta.url), `${JSON.stringify(board, null, 2)}\n`);
}
