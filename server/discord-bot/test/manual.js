// The manual built from docs/manual with the website's own code, the same JSON the site serves.
import { loadDocs, docsApi } from '../../../website/src/lib/docs.js';
import { Manual } from '../src/docs.js';

let cached;
export function realManual() {
  cached ??= new Manual(docsApi(loadDocs(new URL('../../../docs/manual', import.meta.url).pathname), 'https://pokedaisy.com'));
  return cached;
}
