// Each platform's newest file, a line each (src/lib/updates.js): what the computers', the 3DS's and the iPhone's updaters read.
import { updatesList } from '../../../../lib/updates.js';

export function GET() {
  return new Response(updatesList(), { headers: { 'Content-Type': 'text/plain; charset=utf-8' } });
}
