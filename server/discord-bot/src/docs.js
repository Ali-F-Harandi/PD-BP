// The manual, as the site serves it (/api/docs/v1/docs.json), searched with the site's own search
// (website/src/lib/docsearch.js, imported as is) and turned into plain text for the model.
import { buildIndex, search } from '../../../website/src/lib/docsearch.js';

const PAGE_CAP = 24000; // characters: a bigger page goes in cut to the sections that matched
const BUDGET = 80000; // characters across every page an answer gets (~20k tokens)
const MAX_PAGES = 5;

/** Spans to Markdown-ish text: bold kept, code in backticks, links as [text](url). */
function spans(list, site) {
  return list
    .map((s) => {
      let t = s.text;
      if (s.code) t = '`' + t + '`';
      else if (s.b) t = `**${t}**`;
      else if (s.i) t = `*${t}*`;
      if (s.page) t = `[${t}](${pageUrl(site, s.page, s.anchor)})`;
      else if (s.href) t = `[${t}](${s.href})`;
      return t;
    })
    .join('');
}

export function pageUrl(site, slug, anchor) {
  return `${site}/docs/${slug}/${anchor ? '#' + anchor : ''}`;
}

/** A page as sections: { anchor: null (the text before the first ##) | id, heading, text }. */
export function pageSections(page, site) {
  const out = [{ anchor: null, heading: page.title, lines: [] }];
  let cur = out[0];
  const walk = (blocks, indent = '') => {
    for (const b of blocks) {
      if (b.t === 'h2') {
        cur = { anchor: b.id, heading: b.text, lines: [] };
        out.push(cur);
      } else if (b.t === 'h3') cur.lines.push(`### ${b.text}`);
      else if (b.t === 'p') cur.lines.push(indent + spans(b.c, site));
      else if (b.t === 'ul' || b.t === 'ol') {
        b.items.forEach((item, i) => {
          const mark = b.t === 'ol' ? `${i + 1}. ` : '- ';
          const sub = [];
          const save = cur.lines;
          cur.lines = sub;
          walk(item, indent + '  ');
          cur.lines = save;
          if (sub.length) cur.lines.push(indent + mark + sub[0].trimStart(), ...sub.slice(1));
        });
      } else if (b.t === 'note') {
        const sub = [];
        const save = cur.lines;
        cur.lines = sub;
        walk(b.c);
        cur.lines = save;
        cur.lines.push(`> ${b.kind.toUpperCase()}: ${sub.join(' ')}`);
      } else if (b.t === 'table') {
        const row = (r) => '| ' + r.map((cell) => spans(cell, site)).join(' | ') + ' |';
        cur.lines.push(row(b.head), ...b.rows.map(row));
      } else if (b.t === 'img' && (b.caption || b.alt)) cur.lines.push(`(picture: ${b.caption ?? b.alt})`);
    }
  };
  walk(page.blocks);
  return out.map(({ anchor, heading, lines }) => ({ anchor, heading, text: lines.join('\n') }));
}

export class Manual {
  constructor(api) {
    this.site = api.site;
    this.rev = api.rev;
    this.pages = new Map(api.pages.map((p) => [p.slug, p]));
    this.sectionsOf = new Map(api.pages.map((p) => [p.slug, pageSections(p, api.site)]));
    this.index = buildIndex(api);
    this.sectionTitles = api.sections ?? [];
  }

  /** The table of contents the router reads: one line a page, grouped like the site. */
  catalog() {
    const seen = new Set();
    const lines = [];
    for (const group of this.sectionTitles) {
      lines.push(`## ${group.title}`);
      for (const slug of group.pages) {
        const p = this.pages.get(slug);
        if (!p) continue;
        seen.add(slug);
        lines.push(`- ${slug}: ${p.title}. ${p.summary}`);
      }
    }
    const rest = [...this.pages.values()].filter((p) => !seen.has(p.slug));
    if (rest.length) lines.push('## Other', ...rest.map((p) => `- ${p.slug}: ${p.title}. ${p.summary}`));
    return lines.join('\n');
  }

  search(query, limit = 8) {
    return query?.trim() ? search(this.index, query, limit) : [];
  }

  /** One page's text for the model, cut to [anchors] (+ its intro) when it's over the cap. */
  pageText(slug, anchors = new Set(), cap = PAGE_CAP) {
    const p = this.pages.get(slug);
    const secs = this.sectionsOf.get(slug);
    const head = `# ${p.title} (${pageUrl(this.site, slug)})`;
    const whole = [head, ...secs.map((s) => (s.anchor ? `## ${s.heading} (#${s.anchor})\n${s.text}` : s.text))].join('\n\n');
    if (whole.length <= cap) return whole;
    const kept = secs.filter((s) => s.anchor === null || anchors.has(s.anchor));
    const others = secs.filter((s) => s.anchor !== null && !anchors.has(s.anchor)).map((s) => s.heading);
    // The note goes up front so a cut at the cap never takes it.
    const parts = [head];
    if (others.length) parts.push(`(Other sections of this page, not included: ${others.join('; ')})`);
    parts.push(...kept.map((s) => (s.anchor ? `## ${s.heading} (#${s.anchor})\n${s.text}` : s.text)));
    return parts.join('\n\n').slice(0, cap);
  }

  /**
   * The pages an answer gets: the router's [picks] first, then the site search's hits for each of [queries].
   * Returns [{ slug, title, url, text }], at most MAX_PAGES and BUDGET characters.
   */
  select(picks = [], queries = [], budget = BUDGET) {
    const anchors = new Map();
    const order = [];
    const add = (slug, anchor) => {
      if (!this.pages.has(slug)) return;
      if (!anchors.has(slug)) {
        anchors.set(slug, new Set());
        order.push(slug);
      }
      if (anchor) anchors.get(slug).add(anchor);
    };
    for (const slug of picks) add(slug.split('#')[0], slug.split('#')[1]);
    for (const q of queries) for (const hit of this.search(q, 6)) add(hit.page, hit.anchor);
    const out = [];
    let used = 0;
    for (const slug of order) {
      if (out.length >= MAX_PAGES) break;
      const text = this.pageText(slug, anchors.get(slug), Math.min(PAGE_CAP, budget - used));
      if (text.length < 200 && out.length) break;
      used += text.length;
      const p = this.pages.get(slug);
      out.push({ slug, title: p.title, url: pageUrl(this.site, slug), text });
      if (used >= budget) break;
    }
    return out;
  }
}

/** Fetches the docs API and builds the manual. */
export async function loadManual(url, fetchImpl = fetch) {
  const res = await fetchImpl(url, { headers: { 'user-agent': 'PokeDaisy Discord bot' } });
  if (!res.ok) throw new Error(`docs ${url}: HTTP ${res.status}`);
  return new Manual(await res.json());
}
