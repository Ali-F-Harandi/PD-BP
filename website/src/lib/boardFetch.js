// The public board at build time (board.js has why and how the pages use it). PD_BOARD_FIXTURE=<path to a board
// JSON> reads that file instead (test/fixtures/board.json covers every column and type) and tells the pages not to
// fetch the live board in the browser, which would replace it. Any failure (offline, the board off: 404) is an empty
// board, never a failed build: the page then shows its empty state and the browser tries again.
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { BOARD_URL, normalizeBoard } from './board.js';

let board;

/** { board (normalized, or null), live (the browser should fetch it again) }. */
export async function getBoard() {
  if (board) return board;
  const fixture = process.env.PD_BOARD_FIXTURE;
  if (fixture) {
    board = { board: normalizeBoard(JSON.parse(readFileSync(resolve(fixture), 'utf8'))), live: false };
    return board;
  }
  let data = null;
  try {
    const res = await fetch(BOARD_URL, { headers: { 'User-Agent': 'pokedaisy-website' }, signal: AbortSignal.timeout(10000) });
    if (res.ok) data = normalizeBoard(await res.json());
    else if (res.status !== 404) throw new Error(`HTTP ${res.status}`);
  } catch (e) {
    console.warn(`[board] couldn't read the public board: ${e.message}`);
  }
  board = { board: data, live: true };
  return board;
}
