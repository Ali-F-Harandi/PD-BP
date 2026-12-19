// The website's download counter (since GitHub stopped hosting the releases, 2026-11-26). Every download link on the
// site and in the app's releases list is /dl/<tag>/<file> (Hosting rewrites it to the `downloads` function in index.js):
// the function adds one to a Firestore count and redirects to the file itself, in Cloudflare R2 (FILES_ORIGIN/<tag>/<file>,
// the `pokedaisy-downloads` bucket on dl.pokedaisy.com: free egress, where a CDN for big files belongs). A file only
// counts once it's known to exist there, so made-up names can't grow the counts. The counts are spread over
// SHARDS documents (`downloadCounts/<n>`: `total` and `files.<tag>/<file>`), since one document takes only about one
// write a second; /api/downloads/v1/count.json sums them for the site, which adds the downloads counted on GitHub
// before (releases.json's downloadsOnGitHub). Pure helpers here, tested by website/test/downloads.test.js.

export const SHARDS = 20;
/** Where the release files are served: the R2 bucket's own domain. */
export const FILES_ORIGIN = 'https://dl.pokedaisy.com';
/** Until [until], downloads go to a copy of the files on Firebase Hosting (website/public/downloads/<tag>/, gitignored)
 *  instead: DNS resolvers that cached pokedaisy.com's old nameservers (before Cloudflare, 2026-11-26) don't know
 *  dl.pokedaisy.com for up to two days (the .com NS TTL), but find pokedaisy.com. After it, delete that copy and deploy. */
export const FALLBACK = { origin: 'https://pokedaisy.com/downloads', until: Date.parse('2026-11-28T15:00:00Z') };

/** The origin to send a download to at [now]. */
export const filesOrigin = (now = Date.now(), fallback = FALLBACK) => (fallback.origin && now < fallback.until ? fallback.origin : FILES_ORIGIN);

const TAG = /^v\d{1,3}(\.\d{1,3}){2,3}(-[a-z]{1,10}\.\d{1,3})?$/;
const FILE = /^[A-Za-z0-9][A-Za-z0-9._-]{0,119}$/;
/** What counts as a download: the app's builds and the source, never a picture (the 3DS QR code) or source.json. */
const DOWNLOAD = /\.(apk|ipa|zip|3dsx|cia|nro|vpk|tar\.gz)$/i;
/** The app's downloadable cores (NativePacks.kt: the 3DS core, the PC games' core): counted on their own, in a shard's
 *  `packs`, never in `total` (the site's download count is the app's, and a core is fetched by an app already counted). */
const PACK = /\.so\.gz$/i;

/** /dl/<tag>/<file>(/) -> { tag, file } when both are a release file's shape, else null. */
export function parseDownload(path) {
  const m = /^\/dl\/([^/]+)\/([^/]+)\/?$/.exec(path ?? '');
  if (!m) return null;
  let tag, file;
  try { tag = decodeURIComponent(m[1]); file = decodeURIComponent(m[2]); } catch { return null; }
  if (!TAG.test(tag) || !FILE.test(file) || file.includes('..')) return null;
  const pack = PACK.test(file);
  return { tag, file, counts: DOWNLOAD.test(file) || pack, pack };
}

/** The file's path under FILES_ORIGIN. */
export const filePath = ({ tag, file }) => `/${tag}/${encodeURIComponent(file)}`;

/** The key a file is counted under in a shard's `files` map. */
export const fileKey = ({ tag, file }) => `${tag}/${file}`;

// Official game kits (docs/plans/game-kits.md's "Kit downloads"): /dl/kits/<id>-<version>.pdkit(?via=app|auto) counts
// one download of that kit in a shard's `kits.<id>.<via>` (never in `total`: a kit isn't the app) and redirects to
// FILES_ORIGIN/kits/v1/<file>, where scripts/publish_kits.py put it. `via` says who asked: the site's DOWNLOAD (site,
// the default), the app's GET (app) or the app's own OFFICIAL KITS: AUTO (auto); any other value counts as the site.
// Anonymous: a kit's id and who asked, nothing about the player.
export const KIT_VIAS = ['site', 'app', 'auto'];
const KIT_FILE = /^(official\.[a-z0-9._-]{1,60})-(\d{1,7})\.pdkit$/;

/** /dl/kits/<file>(/) with its query -> { id, version, file, via } when the file is an official kit's shape, else null. */
export function parseKitDownload(path, query = {}) {
  const m = /^\/dl\/kits\/([^/]+)\/?$/.exec(path ?? '');
  if (!m) return null;
  let file;
  try { file = decodeURIComponent(m[1]); } catch { return null; }
  const k = KIT_FILE.exec(file);
  if (!k || file.includes('..')) return null;
  const via = KIT_VIAS.includes(query?.via) ? query.via : 'site';
  return { id: k[1], version: Number(k[2]), file, via };
}

/** A kit's path under FILES_ORIGIN. */
export const kitFilePath = ({ file }) => `/kits/v1/${encodeURIComponent(file)}`;

/** Where the site's function reads the published kits' catalog (scripts/kits_catalog.py). */
export const KIT_CATALOG_URL = `${FILES_ORIGIN}/kits/v1/catalog.json`;

/** A catalog read from the bucket, kept to its known fields (it's served on as the site's /api/kits/v1/kits.json). */
export function cleanCatalog(cat) {
  if (!cat || cat.format !== 1 || !Array.isArray(cat.kits)) return null;
  const str = (v, max = 120) => (typeof v === 'string' && v.length <= max ? v : undefined);
  const hex = (list, len) => (Array.isArray(list) ? list.filter((h) => typeof h === 'string' && new RegExp(`^[0-9a-f]{${len}}$`).test(h)) : undefined);
  const kits = cat.kits.slice(0, 200).flatMap((k) => {
    const file = str(k?.file);
    const m = file && KIT_FILE.exec(file);
    if (!m || m[1] !== k.id) return [];
    return [{
      id: k.id, version: Number(k.version) || 0, file, name: str(k.name, 64), author: str(k.author, 64), title: str(k.title, 64),
      platform: k.platform === 'nds' ? 'nds' : 'gba', code: str(k.code, 4),
      builds: (Array.isArray(k.builds) ? k.builds : []).slice(0, 32).map((b) => ({
        name: str(b?.name, 64) ?? '', version: str(b?.version, 64) ?? '', sha1: hex(b?.sha1, 40), crc32: hex(b?.crc32, 8),
      })),
      parts: (Array.isArray(k.parts) ? k.parts : []).filter((p) => ['dex', 'guide', 'expand', 'fly'].includes(p)),
      minApp: str(k.minApp, 20), retiredIn: str(k.retiredIn, 20),
      size: Number.isInteger(k.size) && k.size > 0 ? k.size : undefined, sha256: str(k.sha256, 64),
    }];
  });
  return { format: 1, kits };
}

/** The shards' documents summed: { total, files: { '<tag>/<file>': n }, tags: { '<tag>': n }, packs: { '<tag>/<file>': n },
 *  kits: { '<id>': { site, app, auto, total } } }. */
export function sumShards(docs) {
  const out = { total: 0, files: {}, tags: {}, packs: {}, kits: {} };
  for (const d of docs) {
    out.total += Number(d?.total) || 0;
    for (const [id, by] of Object.entries(d?.kits ?? {})) {
      const k = (out.kits[id] ??= { site: 0, app: 0, auto: 0, total: 0 });
      for (const via of KIT_VIAS) {
        const n = Number(by?.[via]) || 0;
        k[via] += n;
        k.total += n;
      }
    }
    for (const [k, n] of Object.entries(d?.packs ?? {})) out.packs[k] = (out.packs[k] ?? 0) + (Number(n) || 0);
    for (const [k, n] of Object.entries(d?.files ?? {})) {
      const v = Number(n) || 0;
      out.files[k] = (out.files[k] ?? 0) + v;
      const tag = k.split('/')[0];
      out.tags[tag] = (out.tags[tag] ?? 0) + v;
    }
  }
  return out;
}
