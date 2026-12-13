// The Discord side: events in, the three jobs' decisions out as messages, reactions, deletions and #mod-log entries.
import {
  ActionRowBuilder,
  ButtonBuilder,
  ButtonStyle,
  Client,
  Events,
  GatewayIntentBits,
  MessageFlags,
  Partials,
  PermissionFlagsBits,
} from 'discord.js';
import { answer, formatAnswer } from './help.js';
import { checkReport } from './reports.js';
import { Batcher, action, judge, worthChecking } from './moderation.js';
import { OverBudget } from './claude.js';

const HOUR = 60 * 60 * 1000;
const IMAGE_TYPES = ['image/png', 'image/jpeg', 'image/gif', 'image/webp'];
const MAX_IMAGE_BYTES = 3.5 * 1024 * 1024;
const NO_PINGS = { parse: [] };

export class Bot {
  /** [manual]: () => the current Manual. [rules]: the text of #rules, refreshed by the bot itself. */
  constructor({ cfg, claude, state, manual }) {
    this.cfg = cfg;
    this.claude = claude;
    this.state = state;
    this.manual = manual;
    this.rules = '';
    this.locks = new Map();
    this.client = new Client({
      intents: [GatewayIntentBits.Guilds, GatewayIntentBits.GuildMessages, GatewayIntentBits.MessageContent],
      partials: [Partials.Channel, Partials.Message],
      allowedMentions: NO_PINGS,
    });
    this.batcher = new Batcher({
      seconds: cfg.moderation.batchSeconds,
      size: cfg.moderation.batchSize,
      flush: (batch) => this.moderateBatch(batch),
    });
    this.client.once(Events.ClientReady, () => this.ready());
    this.client.on(Events.MessageCreate, (m) => this.safely('message', () => this.onMessage(m)));
    this.client.on(Events.InteractionCreate, (i) => this.safely('button', () => this.onInteraction(i)));
    this.client.on(Events.Error, (e) => console.error('discord:', e));
  }

  start(token) {
    return this.client.login(token);
  }

  async ready() {
    console.log(`ready as ${this.client.user.tag}; modes ${JSON.stringify(this.cfg.modes)}`);
    await this.refreshRules();
    setInterval(() => this.refreshRules(), HOUR).unref();
    await this.log(`Started. Modes: help ${this.cfg.modes.help}, reports ${this.cfg.modes.reports}, moderation ${this.cfg.modes.moderation}${this.cfg.autoRemove ? ' (auto-remove on)' : ''}.`);
  }

  async refreshRules() {
    try {
      const ch = await this.client.channels.fetch(this.cfg.channels.rules);
      const msgs = await ch.messages.fetch({ limit: 20 });
      const text = [...msgs.values()].sort((a, b) => a.createdTimestamp - b.createdTimestamp).map((m) => m.content).join('\n\n');
      if (text.trim()) this.rules = text;
    } catch (e) {
      console.error('rules: could not read #rules:', e.message);
    }
  }

  /** Runs [fn], logging instead of crashing; a spent budget is logged once by Claude itself. */
  async safely(what, fn) {
    try {
      await fn();
    } catch (e) {
      if (e instanceof OverBudget) return;
      console.error(`${what}:`, e);
    }
  }

  /** One thing at a time per thread (two quick messages mustn't both start an answer). */
  async inThread(id, fn) {
    const prev = this.locks.get(id) ?? Promise.resolve();
    const next = prev.then(fn, fn);
    this.locks.set(id, next.catch(() => {}));
    try {
      return await next;
    } finally {
      if (this.locks.get(id) === next) this.locks.delete(id);
    }
  }

  // --- helpers ---

  isStaff(member) {
    if (!member) return false;
    if (member.permissions?.has(PermissionFlagsBits.ManageMessages)) return true;
    return this.cfg.moderatorRoleIds.some((id) => member.roles?.cache?.has(id));
  }

  async channel(id) {
    if (!id) return null;
    try {
      return await this.client.channels.fetch(id);
    } catch {
      return null;
    }
  }

  /** A line in #bot-log (or the console without one). Long text is cut to Discord's 2000. */
  async log(content, extra = {}) {
    const ch = await this.channel(this.cfg.channels.botLog);
    if (!ch) return console.log(`[bot-log] ${content}`);
    await ch.send({ content: content.slice(0, 2000), allowedMentions: NO_PINGS, ...extra });
  }

  async images(message) {
    const out = [];
    for (const a of message.attachments.values()) {
      if (out.length >= this.cfg.help.maxImages) break;
      const type = a.contentType?.split(';')[0];
      if (!IMAGE_TYPES.includes(type) || a.size > MAX_IMAGE_BYTES) continue;
      try {
        const res = await fetch(a.url);
        if (res.ok) out.push({ media_type: type, data: Buffer.from(await res.arrayBuffer()).toString('base64') });
      } catch (e) {
        console.warn('image:', e.message);
      }
    }
    return out;
  }

  /** The thread so far, oldest first, as { who, text } (who: the author, staff, the bot or someone). */
  async history(thread, ownerId, limit = 30) {
    const msgs = await thread.messages.fetch({ limit });
    return [...msgs.values()]
      .sort((a, b) => a.createdTimestamp - b.createdTimestamp)
      .filter((m) => m.content?.trim())
      .map((m) => ({
        who: m.author.id === this.client.user.id ? 'Bot' : m.author.id === ownerId ? 'Author' : this.isStaff(m.member) ? 'Moderator' : 'Someone else',
        text: m.content.slice(0, 1500),
        id: m.id,
      }));
  }

  forumOf(channelId) {
    if (channelId === this.cfg.channels.help) return 'help';
    if (this.cfg.channels.reports.includes(channelId)) return channelId === this.cfg.channels.betaFeedback ? 'beta-feedback' : 'bug-reports';
    return null;
  }

  // --- events ---

  async onMessage(message) {
    if (!message.inGuild() || message.guildId !== this.cfg.guildId) return;
    if (message.author.bot || message.webhookId || message.system) return;
    const staff = this.isStaff(message.member);
    const ch = message.channel;
    const forum = ch.isThread() ? this.forumOf(ch.parentId) : null;

    if (!staff && this.cfg.modes.moderation !== 'off' && ![this.cfg.channels.botLog, this.cfg.channels.modLog].includes(ch.id)) {
      const m = {
        id: message.id,
        channelId: ch.id,
        channelName: ch.name ?? 'unknown',
        authorId: message.author.id,
        text: message.content ?? '',
        attachments: [...message.attachments.values()].map((a) => a.name),
        accountCreated: message.author.createdTimestamp,
        joined: message.member?.joinedTimestamp,
        url: message.url,
      };
      if (worthChecking(m, this.cfg.moderation.minChars)) this.batcher.add(m);
    }

    if (forum) {
      if (staff) {
        this.state.thread(ch.id).staff = true;
        this.state.save();
        return;
      }
      return this.inThread(ch.id, () => (forum === 'help' ? this.onHelpPost(message, ch) : this.onReportPost(message, ch, forum)));
    }
    if (!staff && message.mentions.users.has(this.client.user.id) && this.cfg.modes.help !== 'off') {
      return this.inThread(ch.id, () => this.answerMention(message));
    }
  }

  // --- #help ---

  async onHelpPost(message, thread) {
    if (this.cfg.modes.help === 'off') return;
    const t = this.state.thread(thread.id);
    if (t.staff || t.done) return;
    const starter = message.id === thread.id;
    if (!starter) {
      // A follow-up is answered only when it's the asker talking to the bot.
      const toBot = message.mentions.users.has(this.client.user.id) || message.mentions.repliedUser?.id === this.client.user.id;
      if (message.author.id !== thread.ownerId || !toBot || t.answers === 0) return;
    }
    if (t.answers >= this.cfg.help.maxAnswersPerThread) return;
    const history = starter ? [] : (await this.history(thread, thread.ownerId)).filter((h) => h.id !== message.id);
    await this.reply(message, { title: thread.name, text: message.content, history }, t);
  }

  async answerMention(message) {
    const text = message.content.replace(new RegExp(`<@!?${this.client.user.id}>`, 'g'), '').trim();
    if (text.length < 4) return;
    await this.reply(message, { text }, null);
  }

  /** Answers [post] under [message]; [t] is the thread's record (null outside the help forum). */
  async reply(message, post, t) {
    const result = await answer({ manual: this.manual(), claude: this.claude, models: this.cfg.models, post, images: await this.images(message) });
    if (!result) return;
    if (!result.covered) {
      await this.log(`#help: not in the manual, left for a person: ${message.url} (looked at: ${result.pages.join(', ') || 'nothing'})`);
      return;
    }
    const content = formatAnswer(result);
    if (this.cfg.modes.help === 'shadow') {
      await this.log(`#help (shadow) would answer ${message.url}:\n${content}`);
    } else {
      const row = new ActionRowBuilder().addComponents(
        new ButtonBuilder().setCustomId('help:yes').setLabel('HELPED').setStyle(ButtonStyle.Success),
        new ButtonBuilder().setCustomId('help:human').setLabel('ASK A HUMAN').setStyle(ButtonStyle.Secondary),
      );
      await message.reply({ content, components: [row], allowedMentions: { repliedUser: false } });
    }
    if (t) {
      t.answers++;
      t.kind = 'help';
      this.state.save();
    }
  }

  // --- #bug-reports / #beta-feedback ---

  async onReportPost(message, thread, forum) {
    if (this.cfg.modes.reports === 'off') return;
    const t = this.state.thread(thread.id);
    if (t.staff || t.done) return;
    const starter = message.id === thread.id;
    if (!starter && (message.author.id !== thread.ownerId || t.asks === 0)) return;

    const history = starter ? [] : await this.history(thread, thread.ownerId);
    const authorText = starter ? message.content : history.filter((h) => h.who === 'Author').map((h) => h.text).join('\n\n');
    const attachments = starter
      ? [...message.attachments.values()]
      : [...(await thread.messages.fetch({ limit: 30 })).values()].filter((m) => m.author.id === thread.ownerId).flatMap((m) => [...m.attachments.values()]);
    const result = await checkReport({
      claude: this.claude,
      models: this.cfg.models,
      forum,
      post: { title: thread.name, text: authorText },
      attachments: attachments.map((a) => ({ name: a.name, isImage: a.contentType?.startsWith('image/') || a.contentType?.startsWith('video/') })),
    });
    if (!result) return;
    t.kind = result.kind;

    if (starter && result.kind === 'question') {
      t.done = true;
      this.state.save();
      if (this.cfg.modes.help !== 'off') await this.reply(message, { title: thread.name, text: message.content }, null);
      return;
    }
    if (!result.missing.length || result.kind === 'other') {
      t.done = true;
      this.state.save();
      if (this.cfg.modes.reports === 'shadow') await this.log(`reports (shadow): complete: ${message.url}`);
      else if (!starter || t.asks > 0) await message.react('✅');
      return;
    }
    if (t.asks >= this.cfg.reports.maxAsksPerThread) {
      t.done = true;
      this.state.save();
      return;
    }
    t.asks++;
    if (t.asks >= this.cfg.reports.maxAsksPerThread) t.done = true;
    this.state.save();
    if (this.cfg.modes.reports === 'shadow') {
      await this.log(`reports (shadow) would ask in ${message.url} (missing: ${result.missing.join(', ')}):\n${result.reply}`);
    } else {
      await message.reply({ content: result.reply.slice(0, 2000), allowedMentions: { repliedUser: false } });
    }
  }

  // --- moderation ---

  async moderateBatch(batch) {
    if (!this.rules) await this.refreshRules();
    if (!this.rules) return console.error('moderation: no rules to check against');
    let flags;
    try {
      flags = await judge({ claude: this.claude, models: this.cfg.models, rules: this.rules, batch });
    } catch (e) {
      if (e instanceof OverBudget) return;
      throw e;
    }
    for (const flag of flags) await this.safely('flag', () => this.handleFlag(flag));
  }

  async handleFlag(flag) {
    const m = flag.message;
    const what = action(flag, this.cfg.autoRemove);
    const quoted = m.text ? m.text.slice(0, 800).split('\n').map((l) => `> ${l}`).join('\n') : '> (no text)';
    const files = m.attachments.length ? `\nFiles: ${m.attachments.join(', ')}` : '';
    const head = `rule ${flag.rule} · <#${m.channelId}> · ${m.url}\nAuthor: <@${m.authorId}>\n${quoted}${files}\nWhy: ${flag.reason}`;

    if (this.cfg.modes.moderation === 'shadow') {
      return this.log(`moderation (shadow) would ${what === 'remove' ? 'REMOVE' : 'send for review'} (${flag.verdict}${flag.sure ? ', sure' : ''}): ${head}`);
    }
    const modLog = await this.channel(this.cfg.channels.modLog);
    let ping = '';
    if (what === 'remove') {
      const ch = await this.channel(m.channelId);
      try {
        await ch.messages.delete(m.id);
      } catch (e) {
        console.warn('remove: could not delete', m.url, e.message);
      }
      const notice = await ch.send({
        content: `<@${m.authorId}> your message was removed: ${flag.reason} (rule ${flag.rule}). The rules: <#${this.cfg.channels.rules}>`,
        allowedMentions: { users: [m.authorId] },
      });
      setTimeout(() => notice.delete().catch(() => {}), this.cfg.moderation.noticeSeconds * 1000).unref();
      const count = this.state.addRemoval(m.authorId, this.cfg.moderation.removalWindowDays);
      if (count >= this.cfg.moderation.removalsToPing && this.cfg.moderatorRoleIds.length) {
        ping = `\n${this.cfg.moderatorRoleIds.map((r) => `<@&${r}>`).join(' ')}: ${count} removals in ${this.cfg.moderation.removalWindowDays} days for this person.`;
      }
    }
    if (!modLog) return console.log(`[mod-log] ${what}: ${head}`);
    const buttons = [
      what === 'review' && new ButtonBuilder().setCustomId(`mod:delete:${m.channelId}:${m.id}`).setLabel('DELETE').setStyle(ButtonStyle.Danger),
      new ButtonBuilder().setCustomId(`mod:timeout:${m.authorId}:1`).setLabel('TIME OUT 1H').setStyle(ButtonStyle.Secondary),
      new ButtonBuilder().setCustomId(`mod:timeout:${m.authorId}:24`).setLabel('TIME OUT 1D').setStyle(ButtonStyle.Secondary),
      new ButtonBuilder().setCustomId('mod:dismiss').setLabel(what === 'review' ? 'DISMISS' : 'OK').setStyle(ButtonStyle.Success),
    ].filter(Boolean);
    await modLog.send({
      content: `**${what === 'remove' ? 'Removed' : 'Review'}** · ${head}${ping}`.slice(0, 2000),
      components: [new ActionRowBuilder().addComponents(buttons)],
      allowedMentions: { roles: ping ? this.cfg.moderatorRoleIds : [] },
    });
  }

  // --- buttons ---

  async onInteraction(i) {
    if (!i.isButton()) return;
    const [kind, verb, a, b] = i.customId.split(':');
    if (kind === 'help') return this.onHelpButton(i, verb);
    if (kind !== 'mod') return;
    if (!i.memberPermissions?.has(PermissionFlagsBits.ModerateMembers)) {
      return i.reply({ content: 'Only moderators can use these.', flags: MessageFlags.Ephemeral });
    }
    let done;
    if (verb === 'delete') {
      const ch = await this.channel(a);
      await ch?.messages.delete(b).catch(() => {});
      done = `Deleted by <@${i.user.id}>`;
    } else if (verb === 'timeout') {
      const member = await i.guild.members.fetch(a).catch(() => null);
      if (!member) return i.reply({ content: 'That person has left the server.', flags: MessageFlags.Ephemeral });
      await member.timeout(Number(b) * HOUR, `PokeDaisy bot flag, by ${i.user.tag}`);
      done = `Timed out ${b === '1' ? '1 hour' : '1 day'} by <@${i.user.id}>`;
    } else {
      done = `Closed by <@${i.user.id}>`;
    }
    await i.update({ content: `${i.message.content}\n**${done}**`.slice(0, 2000), components: [], allowedMentions: NO_PINGS });
  }

  async onHelpButton(i, verb) {
    this.state.vote(i.message.id, i.user.id, verb);
    if (verb === 'human') {
      await this.log(`#help: ASK A HUMAN pressed by <@${i.user.id}>: ${i.message.url}`);
      return i.reply({ content: "Thanks, I've asked a person to take a look.", flags: MessageFlags.Ephemeral });
    }
    return i.reply({ content: 'Glad it helped!', flags: MessageFlags.Ephemeral });
  }
}
