// The official game kits on the site (README's "Game kits"): the GAME KITS page, the homepage's block and the ROM check.
// The list is src/data/kits.json at build time (scripts/kits_catalog.py) and /api/kits/v1/kits.json in the browser
// (the published catalog, read by the downloads function), so a kit published between releases shows without a deploy.
// A kit's DOWNLOAD goes through the counter, /dl/kits/<file> (functions/downloads.js).

/** Where the browser reads the published catalog. */
export const KITS_API = '/api/kits/v1/kits.json';

/** A kit's download, through the site's counter. */
export const kitHref = (kit) => `/dl/kits/${encodeURIComponent(kit.file)}`;

/** The kit (and its build) a ROM is, by its whole file's SHA-1 or CRC32 (lower-case hex), else null. */
export function kitFor(catalog, { sha1, crc32 }) {
  for (const kit of catalog?.kits ?? []) {
    for (const build of kit.builds ?? []) {
      if ((sha1 && build.sha1?.includes(sha1)) || (crc32 && build.crc32?.includes(crc32))) return { kit, build };
    }
  }
  return null;
}

/** A dotted version's parts compared: below 0 when a < b. */
export function compareVersions(a, b) {
  const pa = String(a).split('.').map((n) => parseInt(n, 10) || 0);
  const pb = String(b).split('.').map((n) => parseInt(n, 10) || 0);
  for (let i = 0; i < Math.max(pa.length, pb.length); i++) {
    const d = (pa[i] ?? 0) - (pb[i] ?? 0);
    if (d) return d;
  }
  return 0;
}

/** The catalog to show: the live one when it reads, else the build's. */
export async function loadKits(fallback, fetcher = globalThis.fetch) {
  try {
    const r = await fetcher(KITS_API, { headers: { Accept: 'application/json' } });
    if (!r.ok) return fallback;
    const live = await r.json();
    return live?.format === 1 && Array.isArray(live.kits) ? live : fallback;
  } catch {
    return fallback;
  }
}

const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

/** The words a card uses, already in the page's language: { DOWNLOAD, BUILDS, ... } (Kits.astro fills them). */
export const fillIn = (s, values) => s.replace(/\{(\w+)\}/g, (m, k) => (k in values ? values[k] : m));

/**
 * One kit's card as HTML (escaped), the same on the server (Astro's set:html) and in the browser (a live catalog).
 * [t] holds the words, [parts] each part's label (dex, guide, expand, fly).
 */
export function kitCardHtml(kit, t, parts, { where = 'kits' } = {}) {
  const versions = (kit.builds ?? []).map((b) => b.version).filter(Boolean);
  const chips = [t.PARTY, t.BAG, t.BATTLE, ...(kit.parts ?? []).map((p) => parts[p]).filter(Boolean)];
  const size = kit.size ? ` · ${fillIn(t.KB, { n: Math.max(1, Math.round(kit.size / 1024)) })}` : '';
  return `<article class="kit f-cardShadow" data-kit="${esc(kit.id)}" data-track-where="${esc(where)}">
  <div class="kit-head">
    <span class="kit-sys chip f-pillYellow">${kit.platform === 'nds' ? 'DS' : 'GBA'}</span>
    <h3 class="kit-title">${esc(kit.title)}</h3>
  </div>
  <p class="kit-by">${esc(fillIn(t.BY, { author: kit.author, version: kit.version }))}</p>
  ${versions.length ? `<p class="kit-label">${esc(t.BUILDS)}</p><ul class="kit-builds">${versions.map((v) => `<li>${esc(v)}</li>`).join('')}</ul>` : ''}
  <p class="kit-label">${esc(t.WORKS)}</p>
  <p class="kit-parts">${chips.map((c) => `<span>${esc(c)}</span>`).join(' · ')}</p>
  ${kit.retiredIn ? `<p class="kit-note">${esc(fillIn(t.RETIRED, { version: kit.retiredIn }))}</p>` : ''}
  <p class="kit-note">${esc(fillIn(t.NEEDS, { version: kit.minApp ?? '1.7.0' }))}</p>
  <div class="kit-actions">
    <a class="btn f-primary h-primaryHot primary small" href="${esc(kitHref(kit))}" download>${esc(t.DOWNLOAD)}${esc(size)}</a>
  </div>
</article>`;
}
