// The support API: which device has which feature in which game (src/lib/supportApi.js), for the hub, bots and anyone else.
// Built with the site, so it changes with an app release, like every other page.
import { supportApi } from '../../../../lib/supportApi.js';
import { getSupport, getVersions } from '../../../../lib/supportData.js';

export async function GET({ site }) {
  const body = supportApi(await getSupport(), { site: site ?? 'https://pokedaisy.com', ...await getVersions() });
  return new Response(JSON.stringify(body), { headers: { 'Content-Type': 'application/json; charset=utf-8' } });
}
