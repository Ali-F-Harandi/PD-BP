// The site's icon files, from the logo sprite the page header draws (src/lib/pixel.js's spriteSvg('logo')): Google Search
// takes a favicon only from a file at its own address (the page's inline data: icon showed a blank globe in its results).
// Writes public/favicon.svg, favicon-48.png / -96.png / -192.png (multiples of 48 px, as Google asks), favicon.ico (the
// 48 px PNG inside: crawlers that ask for /favicon.ico) and apple-touch-icon.png (180 px, from public/app-icon.png).
// Run from website/: node scripts/favicons.mjs (again after the logo sprite changes).
import { writeFileSync } from 'node:fs';
import sharp from 'sharp';
import { spriteSvg } from '../src/lib/pixel.js';

const out = new URL('../public/', import.meta.url);
const { w, h, svg } = spriteSvg('logo');
// Square, the sprite centred in it (a favicon is shown square).
const side = Math.max(w, h);
const square = svg
  .replace(/viewBox="0 0 \d+ \d+"/, `viewBox="${-(side - w) / 2} ${-(side - h) / 2} ${side} ${side}"`)
  .replace(/width="\d+" height="\d+"/, `width="${side}" height="${side}"`);
writeFileSync(new URL('favicon.svg', out), square);

// Each size: the sprite drawn at a whole number of pixels per sprite pixel, then centred on a transparent square, so the
// pixel art stays sharp.
async function png(size) {
  const scale = Math.floor(size / side);
  const drawn = await sharp(Buffer.from(square), { density: 72 * scale }).png().toBuffer();
  const meta = await sharp(drawn).metadata();
  const left = Math.floor((size - meta.width) / 2), top = Math.floor((size - meta.height) / 2);
  return sharp({ create: { width: size, height: size, channels: 4, background: { r: 0, g: 0, b: 0, alpha: 0 } } })
    .composite([{ input: drawn, left, top }]).png().toBuffer();
}

for (const size of [48, 96, 192]) writeFileSync(new URL(`favicon-${size}.png`, out), await png(size));

// favicon.ico: one image, PNG-compressed (allowed since Windows Vista; browsers and crawlers read it).
const ico48 = await png(48);
const header = Buffer.alloc(6 + 16);
header.writeUInt16LE(0, 0); header.writeUInt16LE(1, 2); header.writeUInt16LE(1, 4);
header.writeUInt8(48, 6); header.writeUInt8(48, 7); header.writeUInt8(0, 8); header.writeUInt8(0, 9);
header.writeUInt16LE(1, 10); header.writeUInt16LE(32, 12);
header.writeUInt32LE(ico48.length, 14); header.writeUInt32LE(6 + 16, 18);
writeFileSync(new URL('favicon.ico', out), Buffer.concat([header, ico48]));

// Home-screen icon on iPhone / iPad: the app's own icon (no transparency there).
writeFileSync(new URL('apple-touch-icon.png', out),
  await sharp(new URL('app-icon.png', out).pathname).resize(180, 180).png().toBuffer());

console.log(`favicons: logo ${w}x${h} -> favicon.svg, favicon-48/96/192.png, favicon.ico, apple-touch-icon.png`);
