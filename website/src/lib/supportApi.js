// What works where, for programs: /api/support/v1/support.json. The same answers as the What works page (support.js over
// supportModel.js), worked out, so a reader needs no rules of its own: a letter per feature for each game on each device.
// Fields are only ever added; anything else is a v2.
import { answer, plays } from './support.js';

export const ANSWERS = {
  y: 'works', p: 'works in part', b: 'only in the beta', v: 'may work, the manual says in which games',
  n: 'not on this device yet', c: "needs the companion, which doesn't read this game on this device", g: 'not in this game', a: "doesn't apply to this kind of game",
};
export const COMPANION = {
  full: 'reads the game', langs: 'reads it in some languages', versions: 'reads some versions of it', basic: 'reads the party, the bag and battles',
  none: "doesn't read it", unchecked: 'nobody has checked',
};

const letter = (a) => (a.state !== 'n' ? a.state : { game: 'g', limit: 'c' }[a.why] ?? 'n');

/** [model]: supportModel's. [released] / [beta]: the versions it was made for. [site]: the website's address. */
export function supportApi(model, { site, released = null, beta = null }) {
  const at = (path) => new URL(path, site).href;
  const doc = (m) => at(`/docs/${m.replace(/\.md/, '/')}`);
  return {
    v: 1, release: released, beta, page: at('/compatibility/'), answers: ANSWERS, companion: COMPANION,
    systems: model.systems.map(({ id, name }) => ({ id, name })),
    devices: model.devices.map((d) => ({ id: d.id, name: d.name, says: d.says, preview: d.preview, beta: d.beta, plays: d.plays, guide: doc(d.guide), url: at(`/compatibility/?on=${d.id}`) })),
    features: model.features.map((f) => ({ id: f.id, label: f.label, says: f.says, group: f.group, url: doc(f.manual) })),
    games: model.games.map((g) => ({
      id: g.slug, name: g.name, system: g.system, official: g.official, beta: !!g.beta, url: at(`/compatibility/?game=${g.slug}`),
      // Only the devices that play its system; features in the order above.
      on: Object.fromEntries(model.devices.filter((d) => d.plays[g.system]).map((d) => [d.id, {
        companion: plays(d, g) === 'all' ? 'full' : plays(d, g), features: model.features.map((f) => letter(answer(model, f, d, { game: g }))).join(''),
      }])),
    })),
  };
}
