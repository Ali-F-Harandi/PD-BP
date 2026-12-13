// #bug-reports / #beta-feedback: what a new report is missing, and the message asking for it. No Discord objects here.
import { REPORT_SCHEMA, REPORT_SYSTEM } from './prompts.js';
import { postText } from './help.js';

/**
 * [forum]: "bug-reports" or "beta-feedback". [attachments]: [{ name, isImage }]. [history]: the thread so far.
 * Returns { kind, missing, reply } or null.
 */
export async function checkReport({ claude, models, forum, post, attachments = [] }) {
  const files = attachments.length
    ? `Attached: ${attachments.map((a) => `${a.name}${a.isImage ? ' (picture)' : ''}`).join(', ')}`
    : 'Nothing attached.';
  const result = await claude.json({
    model: models.fast,
    system: REPORT_SYSTEM,
    content: `Forum: #${forum}\n${files}\n\n${postText(post)}`,
    schema: REPORT_SCHEMA,
    maxTokens: 2000,
  });
  if (!result) return null;
  const missing = [...new Set(result.missing)];
  return { kind: result.kind, missing, reply: missing.length ? result.reply.trim() : '' };
}
