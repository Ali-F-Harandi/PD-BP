// #help answers: pick manual pages (the router on Haiku + the site's search), answer from them (Sonnet), and turn the
// result into a Discord message. No Discord objects here, so it runs from tests and the command line (src/try.js).
import { ANSWER_SCHEMA, ANSWER_SYSTEM, ROUTER_SCHEMA, routerSystem } from './prompts.js';
import { pageUrl } from './docs.js';

const MAX_MESSAGE = 2000;
export const FOOTER = '-# AI answer from the manual. Not right? Press ASK A HUMAN.';

/** The player's post as the model reads it. [history]: earlier lines of the thread, oldest first. */
export function postText({ title, text, history = [] }) {
  const parts = [];
  if (history.length) parts.push(`Earlier in the thread:\n${history.map((h) => `${h.who}: ${h.text}`).join('\n')}`);
  parts.push(`<post>\n${title ? `Title: ${title}\n` : ''}${text}\n</post>`);
  return parts.join('\n\n');
}

/**
 * Answers a question. [images]: up to a few { media_type, data } (base64). Returns
 * { covered, answer, links: [url], pages: [slug] } or null (refused, budget, nothing usable).
 */
export async function answer({ manual, claude, models, post, images = [] }) {
  const question = postText(post);
  const route = await claude.json({
    model: models.fast,
    system: routerSystem(manual.catalog()),
    content: question,
    schema: ROUTER_SCHEMA,
    maxTokens: 2000,
  });
  const queries = [`${post.title ?? ''} ${post.text}`.slice(0, 300), route?.query].filter(Boolean);
  const pages = manual.select(route?.pages ?? [], queries);
  if (!pages.length) return { covered: false, answer: '', links: [], pages: [] };

  const docs = pages.map((p) => `<page slug="${p.slug}">\n${p.text}\n</page>`).join('\n\n');
  const content = [
    ...images.map((img) => ({ type: 'image', source: { type: 'base64', media_type: img.media_type, data: img.data } })),
    { type: 'text', text: `${docs}\n\n${question}` },
  ];
  const result = await claude.json({
    model: models.help,
    system: ANSWER_SYSTEM,
    content,
    schema: ANSWER_SCHEMA,
    maxTokens: 6000,
  });
  if (!result) return null;
  return {
    covered: result.covered && result.answer.trim().length > 0,
    answer: result.answer.trim(),
    links: linksFor(manual, result.used, pages),
    pages: pages.map((p) => p.slug),
  };
}

/** Up to 3 links: the pages the answer says it used (with their anchors), else the first page it got. */
export function linksFor(manual, used = [], pages = []) {
  const out = [];
  for (const ref of used) {
    const [slug, anchor] = ref.replace(/^#/, '').split('#');
    if (!manual.pages.has(slug)) continue;
    const valid = !anchor || manual.sectionsOf.get(slug).some((s) => s.anchor === anchor);
    const url = pageUrl(manual.site, slug, valid ? anchor : undefined);
    if (!out.includes(url)) out.push(url);
  }
  if (!out.length && pages.length) out.push(pages[0].url);
  return out.slice(0, 3);
}

/** The Discord message for an answer: the text, the links (no previews), the AI footer; under 2000 characters. */
export function formatAnswer({ answer, links }) {
  const tail = [links.length ? `**In the manual:** ${links.map((l) => `<${l}>`).join(' · ')}` : '', FOOTER]
    .filter(Boolean)
    .join('\n');
  const room = MAX_MESSAGE - tail.length - 2;
  const body = answer.length > room ? answer.slice(0, room - 1).replace(/\s+\S*$/, '') + '…' : answer;
  return `${body}\n\n${tail}`;
}
