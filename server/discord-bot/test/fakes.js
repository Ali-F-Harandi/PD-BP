// A stand-in for the Anthropic client: answers each call with the next queued reply and remembers the requests.
export function fakeClient(replies) {
  const calls = [];
  const create = async (req) => {
    calls.push(req);
    const r = replies.shift();
    if (!r) throw new Error('no more fake replies');
    return {
      model: req.model,
      stop_reason: r.stop_reason ?? 'end_turn',
      stop_details: r.stop_details ?? null,
      usage: r.usage ?? { input_tokens: 1000, output_tokens: 100 },
      content: [{ type: 'text', text: typeof r.json === 'string' ? r.json : JSON.stringify(r.json ?? {}) }],
    };
  };
  return { calls, messages: { create }, beta: { messages: { create } } };
}
