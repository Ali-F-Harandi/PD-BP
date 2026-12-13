// Every call to Claude goes through here: JSON answers (structured outputs), the rules / table of contents cached at
// the front of the prompt, refusals and bad JSON turned into null, and each call's cost added to today's spend,
// which stops all calls once it passes the daily budget.
import Anthropic from '@anthropic-ai/sdk';

/** $ per million tokens: input, output, cache read, cache write (5 minutes). List prices, 2026-11. */
const PRICES = {
  'claude-sonnet-5-5': { in: 2, out: 10, read: 0.1, write: 2.5 },
  'claude-haiku-5-5': { in: 0.1, out: 0.5, read: 0.01, write: 0.125 },
  'claude-sonnet-5': { in: 2, out: 10, read: 0.2, write: 2.5 },
  'claude-opus-5-5': { in: 4, out: 20, read: 0.2, write: 5 },
};
const UNKNOWN = PRICES['claude-opus-5-5']; // count an unlisted model high rather than low

export function costOf(model, usage) {
  const p = PRICES[model] ?? UNKNOWN;
  const m = 1e6;
  return (
    ((usage.input_tokens ?? 0) * p.in +
      (usage.output_tokens ?? 0) * p.out +
      (usage.cache_read_input_tokens ?? 0) * p.read +
      (usage.cache_creation_input_tokens ?? 0) * p.write) /
    m
  );
}

export class OverBudget extends Error {}

export class Claude {
  /**
   * [state] keeps the spend; [onBudget] is called once a day when the budget runs out.
   * [client] is for tests (anything with messages.create / beta.messages.create).
   */
  constructor({ budgetUsd, state, onBudget = () => {}, client = new Anthropic({ maxRetries: 3 }) }) {
    this.client = client;
    this.budgetUsd = budgetUsd;
    this.state = state;
    this.onBudget = onBudget;
  }

  overBudget() {
    const s = this.state.spend();
    if (s.usd < this.budgetUsd) return false;
    if (!s.notified) {
      s.notified = true;
      this.state.save();
      this.onBudget(s.usd);
    }
    return true;
  }

  /**
   * One call that must answer with JSON matching [schema]. [system] is cached; [content] is the user turn (a string or
   * content blocks). Returns the parsed object, or null when the model refused, ran out of tokens or sent bad JSON.
   * Throws OverBudget once today's spend is past the budget.
   */
  async json({ model, system, content, schema, maxTokens = 4000, effort = 'low' }) {
    if (this.overBudget()) throw new OverBudget('daily budget spent');
    const request = {
      model,
      max_tokens: maxTokens,
      system: [{ type: 'text', text: system, cache_control: { type: 'ephemeral' } }],
      messages: [{ role: 'user', content }],
      output_config: { effort, format: { type: 'json_schema', schema } },
    };
    // Sonnet 5.5's safety classifiers can decline a harmless request; the server-side fallback re-runs it on the
    // model the API picks for that kind of decline, in the same call. (Haiku has no server-side fallback.)
    const response = model.startsWith('claude-sonnet-5-5')
      ? await this.client.beta.messages.create({ ...request, betas: ['server-side-fallback-2026-07-01'], fallbacks: 'default' })
      : await this.client.messages.create(request);
    this.state.addSpend(costOf(response.model ?? model, response.usage ?? {}));
    if (response.stop_reason === 'refusal') {
      console.warn(`claude: ${model} refused (${response.stop_details?.category ?? 'no category'})`);
      return null;
    }
    if (response.stop_reason === 'max_tokens') {
      console.warn(`claude: ${model} ran out of tokens (${maxTokens})`);
      return null;
    }
    const text = response.content.filter((b) => b.type === 'text').map((b) => b.text).join('');
    try {
      return JSON.parse(text);
    } catch {
      console.warn(`claude: ${model} sent text that isn't JSON: ${text.slice(0, 200)}`);
      return null;
    }
  }
}

/** A JSON schema object with every property required and nothing else allowed (what structured outputs want). */
export function strictObject(properties) {
  return { type: 'object', properties, required: Object.keys(properties), additionalProperties: false };
}
