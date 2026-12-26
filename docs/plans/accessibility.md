# Accessibility, first release: plan

Status: phases 0 to 6 written (2026-12-22), behind the flag, which is still off. It builds on the GAME FONT and READ ALOUD prototypes (`FeatureFlags.dialogueFont`, off). For the
release after 1.7.2, which takes small fixes only. Sizes: S / M / L, rough.

The goal: a child who can't read yet, a player with dyslexia and a player with low vision can each play FireRed, LeafGreen or
Emerald from start to end, and can find the settings for it in one place.

## Why these

Players' answers to the r/PokeDaisy video (461 upvotes) and Discord, up to 2026-12-22. The r/disabledgamers post had no comments
yet, so this is mostly what our own players want. Read that thread again before phase 3.

| What | Asked by | Size | Phase |
|---|---|---|---|
| Voice speed, choice of voice, voice volume | our idea (slow readers) | S | 1 |
| READ ALOUD without tapping the screen, always on, say it again | our idea | S | 1 |
| A male and a female voice, by who is speaking | the user; 1 person asked for different voices | S + M | 1 |
| Help when the device has no voice | found on both Retroids | S | 1 |
| OpenDyslexic, and any font from a file (promised in the thread) | 3 people, one an educator; the thread's most upvoted request | S | 2 |
| High contrast text in the game, and your own letter and box colors | standard; we asked about it in our own post | M | 3 |
| High contrast in the app | standard | M | 4 |
| Reduce motion | standard | S | 4 |
| Battle messages read out | our idea | M | 5 |
| Spanish, French, German, Italian | 2 people | M | 5 |
| One ACCESSIBILITY page, and a step in first-time setup | our idea | S | 6 |

## Phase 0: onto dev

**Done 2026-12-22**, but for the look on the RP6.

The branch is 330 commits behind dev. A trial merge conflicts in two files: `CLAUDE.md` and `SettingRows.kt`. Merge dev in first, then
look at GAME FONT and READ ALOUD again on the RP6 before adding anything.

Everything below stays behind one flag. Rename `dialogueFont` to `accessibility` (marker, Gradle property, `FlaggedFeatures`), since
it will cover more than fonts.

## Phase 1: a voice people can really use

**Built 2026-12-22**, not yet tried on a real device. What changed from the plan below:

- The no-voice window is a card with one button, GET A VOICE: it opens the store where the device has no speech engine, else Android's
  own voice settings. The VOICE page has the same button.
- Our voices were told apart by measuring their pitch on Google's engine (men 133 to 150 Hz, women 205 to 235), not by listening. Someone
  should still listen before launch.
- No pitch change on a device with one voice: its own voice reads for everyone.
- The Emerald sprite list only counts on the retail cart; Emerald hacks go by names alone.

New rows, on both screens, in ON THE GAME next to `GAME FONT`:

| Row | Choices | Notes |
|---|---|---|
| `READ ALOUD` | OFF / BUTTON / ALWAYS | BUTTON is today's: a button on the text box. ALWAYS reads from the first box, no tap |
| `VOICE` | a page | the four rows below |
| `VOICE SPEED` | slider, 50% to 150% | `TextToSpeech.setSpeechRate`; says a sample when let go |
| `VOICE VOLUME` | slider, 0% to 100% | `KEY_PARAM_VOLUME`, apart from GAME VOLUME. MUTE GAME doesn't mute the voice |
| `VOICES` | BY CHARACTER / ONE VOICE, then which voice for MALE, FEMALE and everything else | offline voices only, as now: the game's text never leaves the device. Listed as VOICE 1, 2, 3, since Android gives only codes; a pick says a sample |
| `TEST VOICE` | a button, first on the page: each voice in turn | an invented sentence, not a line from a game |

- **Buttons.** Two hotkeys, READ ALOUD (on / off) and SAY AGAIN, with no keys by default, and a QUICK MENU tile for each.
- **Say again.** Repeats the box that's up, or the last one said if it has closed. `SpokenLines` has to keep its last line.
- **No voice.** Today a notice says to install a text-to-speech app. Make it a window: GET A VOICE (the store page of Speech Services by
  Google), VOICE SETTINGS (Android's own page), NOT NOW. Coming back tries again by itself.
- **Fast-forward.** The voice keeps quiet while FF is on.
- **Start-up.** With ALWAYS, start the voice as the game loads, so the first box isn't late.
- **Off the button.** The voice works with GAME FONT on GAME'S OWN too, as today.

Code: `ReadAloud.kt`, `SpokenLines.kt`, `Prefs`, `Hotkeys.Action`, `QuickAction` (+ its `ModernGlyph`), both settings screens.

### Male and female voices (the user's ask, 2026-12-22)

Who is speaking, per box, as MALE / FEMALE / OTHER (signs, items, Pokémon, unknown). Checked in pret's source, not yet in a running game.

- **FireRed / LeafGreen: the game says so itself.** It prints a man's words in blue and a woman's in red, from the sprite of whoever you
  talk to, or as the script sets it in a scene (`ContextNpcGetTextColor`, `textcolor`). `DialogueReader` already reads that color: the
  printer's own starting ink, 8 blue, 4 red, 2 everything else. Use the starting ink, not a letter's: a colored word inside a line
  says nothing. No new address.
- **Emerald: not marked, so worked out**, the first that answers:
  1. a name at the start of the line ("MOM: ..."), looked up in a short list of the story's people. {RIVAL} is the player's opposite;
  2. the sprite of the person you talked to: `gSelectedObjectEvent` (the game sets it back to 0 before each new press, so a sign doesn't keep the last person),
     `graphicsId`, then a list of ours of the 239 sprites as male / female / neither;
  3. else OTHER.
  A name wins over the sprite, since other people join in once a conversation has started. A name stays for the message's next boxes.
- **Hacks**: FireRed ones keep the game's rule, but a new sprite may carry the old one's color. Emerald ones only where the sprite
  list is known to be retail's; else names alone.
- **The voices.** Android doesn't say which voice is male or female. We keep a list by voice code, made by listening, per language. Today's
  has three American male ones and no female. A device with a single voice gets a small pitch change instead, if it sounds
  all right; else ONE VOICE.
- **Wrong is worse than plain**: when unsure, use the OTHER voice, never a guess.
- It also gives back what TEXT COLORS takes away (phase 3): the voice still tells who is speaking.

FireRed / LeafGreen is S, Emerald M. Test: every scripted message's speaker over the decomps' scripts, listed to be read through by a person.

## Phase 2: fonts

**Built 2026-12-22**, not yet tried on a real device. What changed from the plan below:

- `DialogueFont` stays an enum for our fonts; `GameFont` is either one of them or an added font.
- The top screen's list ends with ADD A FONT, which puts the font on in the games only.
- OpenDyslexic comes from its author's own repository (forge.hackers.town/antijingoist/opendyslexic, `compiled/`, 2025), not the 2019 release.

- **Any font from a file.** MY LOOK already imports, checks and measures TTF / OTF files (`CustomFont`, `LookLimits`). GAME FONT's list
  gets the same fonts after its own. `DialogueFont` is an enum stored by id, so it becomes a `FontChoice`, stored by file name for an
  added one. A font that's been removed falls back to SMOOTH.
- **OpenDyslexic built in**, regular and bold, for both `FONT TYPE` and `GAME FONT`. Version 3 is under the SIL Open Font License by its
  author's page. Read the licence in the release itself first, then add it to NOTICE and the LICENSES page.
- **What we say about it.** Studies, a 2026 meta-analysis among them, found no reliable gain in reading speed or accuracy. Some readers strongly
  prefer it, which is reason enough to offer it. Never write that it helps dyslexia.
- **Fit.** It's a wide font, and the game's lines are narrow. Our drawing narrows letters first, then shrinks them. Check long lines, the
  bag, move names and a level up. If it comes out too small, that's an argument for the bigger text box (later list).

Code: `DialogueFont.kt`, `dialogueTypeface` (PixelTypeface.kt), `AppFont`, `CustomLook`, both settings screens.

## Phase 3: high contrast in the game

**Written 2026-12-22.** As planned. A picked pair turns GAME FONT to SMOOTH BOLD. The game's own ♀ and ♂ beside a name stay as they are: they're pictures.

A row under GAME FONT, `TEXT COLORS`: GAME'S OWN / WHITE ON BLACK / YELLOW ON BLACK / BLACK ON WHITE / MY COLORS.

- **MY COLORS** (the user's ask, 2026-12-22): a page with `LETTERS` and `BOX`, each a list of ready colors plus any color, over an
  invented text box that changes as you pick. Soft pairs matter too: some readers find pure black on white tiring, so the ready ones
  include dark grey on cream and cream on dark blue. `BOX` can also be NONE: colored letters straight on the game's own screens.
- A line under the preview says when a pair is hard to read (under 4.5:1). It warns, it never refuses.
- With `BOX` on NONE only the letters change, and the game's own background decides how well they read. The page says so.

- **The conversation box** is easy: `drawDialogue` already fills the box with the game's paper color and draws the letters over it. Use our
  two colors, no shadow, and the arrow in the text's color.
- **Every other text** (`ScreenTextLayer`): the letters are already taken out of the picture, so draw a solid box behind each run, then the
  letters. Merge boxes on one line so a list doesn't look like patchwork. Boxes stay inside the picture and fade with the screen.
- **What it can't reach**: words the game draws as pictures (type tags, small labels, hand-drawn titles) and words half hidden by a
  window. They keep the game's colors. Say so in the manual.
- **Colors that mean something** get lost (red and blue for female and male speakers) with any choice but GAME'S OWN.
  Accepted: the text itself says enough.
- It needs our letters, so picking a color with GAME'S OWN font switches GAME FONT to SMOOTH BOLD and says so.

First make one battle, one bag and one conversation in each game as pictures, and decide from those before building the rest.

## Phase 4: high contrast and less motion in the app

**Written 2026-12-22.** As planned, with one difference: fades stay with REDUCE MOTION on, as they move nothing.

`HIGH CONTRAST` (LOOK, OFF / ON), for the library, Settings and the companion:

- Works like DARK MODE: one place, `OptionColors`, gives every color a high contrast twin, in light (black on white) and dark (white on
  black). Aim for 7:1 for text and 3:1 for lines and icons (WCAG's AAA text and its non-text minimum), checked by a test over every pair.
- Off while it's on: themes, GAME COLORS, background pictures, text shadows, see-through panels. The HUD takes its WINDOW look.
- The cursor and focus ring get thicker and never rely on color alone.
- Screens that draw their own colors need a look each: party slots, the bag, the DEX, battle buttons, MODERN's cards. The game's own art
  (map, trainer card, icons) stays, on a plain page.
- If the player has Android's high contrast setting on (Android 14 and later), offer it in setup rather than switching by itself.

`REDUCE MOTION` (LOOK, AUTO / ON / OFF; AUTO follows Android's "Remove animations"):

- Turns off TWEAKS' three animations (through `CompanionTweaks.get`, as LIGHT COMPANION does), moving backgrounds and snow, sliding tabs
  and windows, box and trade animations, and makes FLY STYLE act as CLASSIC. The player's own choices are kept for when it's off.
- 25 files use an animation. Go over each: cut it, or leave it because it tells the player something.
- It doesn't touch flashes inside the game. That's a feature of its own, on the later list.

## Phase 5: battles and four more languages

**Written 2026-12-22.** The voice skips to the newest message. Holding the game until it's done isn't built: decide after hearing it on a
device. Nobody who speaks the four languages has listened yet.

**Battle messages.** GAME FONT already reads them; `SpokenLines` leaves them out because they move on by themselves, faster than a voice.
Plan: let the voice finish its sentence, then say the newest message and skip the ones between. If that loses too much, hold the game until the
voice is done, as an option. Try both on a device before choosing. "What will ... do?" isn't read, and menus aren't either.

A row on the VOICE page, `READ BATTLES`, ON by default once READ ALOUD is on.

**Languages.** The text reader already works in the Western languages; the voice is limited to English carts in one line of
`PokeDaisyActivity`.

- The voice's language is the game's. Many translated hacks still carry an English header, so `VOICE LANGUAGE` offers AUTO and the five.
- `SpokenLines.speakable` needs each language's short forms (HP is KP in German, PV in French, PS in Spanish and Italian) and its words for
  the male and female signs.
- Each language needs its own voice installed. The no-voice window names the one that's missing.
- Someone who speaks each language should listen before we say it's supported.

## Phase 6: one place to find it all, then turn it on

**Written 2026-12-22, not turned on.** The setup step is the first after the welcome (RESTORE is on the welcome now). The READ ALOUD tip
waits for a talk of four boxes and keeps the tips' usual half hour. The manual page is ready as `docs/manual-drafts/accessibility.md`: it moves
when the flag goes, as the website would show it before players have it. iOS's setup has no such step.

- **ACCESSIBILITY page**, on both screens, in four parts: SEEING (text size, fonts, TEXT COLORS, HIGH CONTRAST, DARK MODE), HEARING AND VOICE
  (READ ALOUD, VOICE, volumes), CONTROLS (GAME BUTTONS, TOUCH CONTROLS, AUTO-RUN, game speed), MOTION (REDUCE MOTION).
- Its rows are the same rows, shown a second time. `SETTINGS_PAGES` moves rows off HOME, so this needs a second kind of page that copies.
- **First-time setup** gets a step after RESTORE: READ TO ME / BIGGER TEXT / HIGH CONTRAST / LESS MOTION, each a switch, all off, with
  each change visible at once. Skipping it changes nothing.
- A feature tip for READ ALOUD, on its first long conversation.
- NEW tags, all eight translations, search words, `docs/manual/accessibility.md` from the draft, the settings tables, and a line in
  the manual on what doesn't work yet.

## Where it works

| | GAME FONT, TEXT COLORS, READ ALOUD | HIGH CONTRAST, REDUCE MOTION, the page |
|---|---|---|
| Android | FireRed, LeafGreen, Emerald and hacks on their code. In other hacks, letters and colors only where the ROM's fonts are found | everywhere |
| iPhone / iPad | later: the reading is shared code, the drawing and the voice are Android's | comes with the shared screens; build and look before saying so |
| Linux, Windows, Mac, 3DS, Switch, Vita | later | later |

Not in this release on any platform: Ruby / Sapphire, Japanese games, Game Boy, DS and 3DS games. Their rows say N/A.

## Checking it

- Pure code gets tests by name: `SpokenLinesTest` (say again, battles, each language's short forms), a contrast test over
  `OptionColors`, the font choice's save and fallback, and MY COLORS' warning.
- Pictures: `gradle render` of the changed screens in high contrast, light and dark, RETRO and MODERN.
- On the RP6, after asking: one hour of FireRed and one of Emerald with only the voice and high contrast on, plus one hack. Both Retroids need a
  voice installed first.
- **With people.** Before it leaves beta, ask at least one parent of a young child, one player with dyslexia and one with low vision from the
  thread to try it, and fix what they trip on.

## Later, in this order

1. Right stick as D-pad, then a one-handed layout. Tap instead of hold for rewind, slow motion and turbo.
2. Colorblind filter with a short test. Mono sound. A check that nothing is told by color alone.
3. A much bigger text box, or the text large on the second screen. Each word lit as it's read. Children's and
   named characters' own voices.
4. Move effectiveness in side by side and in the GBA games' own move list.
5. "What now?": where to go next, from the save. Who to catch before the next gym.
6. TalkBack through the app, then playing without seeing the screen, designed with blind players.
7. Less flashing. We can't promise it's safe for epilepsy, and must say so.
8. Ruby / Sapphire, Game Boy and DS for the voice and fonts.

## Decisions for the user

1. **READ ALOUD's default.** Suggested: OFF, offered in setup and by a tip. BUTTON would put a button on everyone's text boxes.
2. **Languages now or next release?** Suggested: in, but last. Phase 5's languages can slip without holding up the rest.
3. **Where the ACCESSIBILITY row sits.** Suggested: first in LOOK, on both screens.
4. **TEXT COLORS' ready pairs.** Suggested: the ones above, decided from phase 3's first pictures.
5. **The app's own letters.** They already take a color, but only inside a theme you make (EDIT THEME > `TEXT COLOR`). Suggested: leave
   it there and link it from the ACCESSIBILITY page.
