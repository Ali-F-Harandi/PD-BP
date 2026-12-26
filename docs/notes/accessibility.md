# Accessibility: GAME FONT, TEXT COLORS, TEXT SHADOWS, READ ALOUD, HIGH CONTRAST, REDUCE MOTION

The plan and its phases: `docs/plans/accessibility.md`.

## GAME FONT

**GAME FONT** (was DIALOGUE FONT, the code's names still; 2026-12-19, a prototype behind `FeatureFlags.accessibility`, off: `-Ppokedaisy.accessibility=true` / marker `accessibility`; ON THE GAME on
both screens, `Prefs.dialogueFont`; manual draft `accessibility.md`): the game's text in a smooth font, nothing patched, two ways. **The line being said**: `DialogueReader`
(shared, `Dialogue.kt`) reads the text printer of window 0 and its buffer (gStringVar4 on the field, gDisplayedStringBattle in a battle) after every frame (its engine found by DeactivateAllTextPrinters' code: FireRed / LeafGreen /
Emerald in the Western languages and the hacks on their code; not Ruby / Sapphire, Japanese or gcc builds); the frame's `DialogueFrame` travels with `EmulatorView`'s published frame and
`DialogueText` draws it in the GL renderer, so letters, scroll and arrow never run ahead of the picture. The letters take the game's size
(`DialogueLetters`, per engine), colours and one-pixel shadow; the arrow is the game's own, read from the box's tiles. What it can't read (a button icon, letters put in the
box round the printer) gives null and the game's letters stay. A battle's "What will ... do?" is window 1's,
printed whole by the shared sTempTextPrinter and shown at BG0VOFS 160 (with HIDE BATTLE MENU also over the moves, 320: `menuHidden`); a level-up's numbers on a background in front cut the box short
(`visible`). Scroll registers are write-only: `pk_api_read` gives what mGBA kept. A hack that moved the battle buffer keeps the game's letters in battles. It's the base for translated or spoken dialogue.
**Every other text** (menus, health boxes, lists, popups, and dialogue in games the reader doesn't know: the gcc / expansion hacks) is found on the finished 240x160 picture by the fonts
in the running ROM: `pk_text.c` takes them from sGlyphWidthFuncs (ids 0, 1, 2 ... with a function each; a font's glyphs stand right before its widths), matches letters pixel for pixel
(a frame stands by itself: nothing to follow, nothing lost on a state load; rows that didn't change aren't looked at again), and takes them out of the *copy* of the frame `EmulatorView` publishes
(`pkTextErase`; never mGBA's own buffer, which keeps unchanged lines). `ScreenText` (shared) decodes the runs, `ScreenTextLayer` draws them with their colours on the quads, so fades raster nothing
again. A word with unmatched ink of its colour against it stays the game's whole (half covered, hand drawn), so do type badges and label pills (`onBadge`). No fonts found (Ruby / Sapphire's older
engine, Japanese, Game Boy, DS): N/A. After touching `pk_text.c`, look at captures of several games before / after, not one: each rebuilt game sets its letters a little differently.

**The fonts**: GAME FONT is a `GameFont`: one of ours (`DialogueFont`, by its id) or an added one (`AddedGameFont`, `file:` + its file's name in
MY LOOK's folder; SMOOTH once it's gone). `GameFonts.menu()` is the list on both screens, `drawnIn` what each is drawn in; the lists go by
names, so `CustomLook.fontName` never gives an added font one of ours ("OPENDYSLEXIC 2"). ADD A FONT is at the end of the top screen's list only
(the companion has no file picker) and leaves the app's own font alone. **OpenDyslexic** (OFL, unchanged: its name is reserved, so never cut or
rescale the files) is in FONT TYPE and GAME FONT behind the flag. Its letters are about 40% wider than SMOOTH's for their height. We never say it
helps dyslexia: studies found no reliable gain, some readers prefer it.
Where the companion's text doesn't fit in it (battle buttons, the stats page, GEN 5's plates), `Modifier.shrinkToFit()` (`GbaText.kt`) draws a
smooth font's line smaller instead of cutting it, and text sized in sp takes `AppFonts.plainScale`. New one-line labels in a fixed width
want the same: look at them in OPENDYSLEXIC BOLD (`dyslexic*` in `CompanionScreenshotTest`). Paparazzi draws no pick-list (a dialog): look on
a device.

## READ ALOUD

**READ ALOUD** (2026-12-20, settings 2026-12-22; the same flag): field conversations in the device's own voice, `Prefs.readAloud` OFF / BUTTON
(`ReadAloudButton` on the dialogue box's corner, in GAME FONT's letters) / ALWAYS. What to say and when is pure: `SpokenLines` over the
`DialogueFrame`s (`SpokenLinesTest`). The Western carts, each in its own language (`SpokenLanguage`:
its cart letter, short forms, words for the signs); VOICE LANGUAGE overrides it, as translated hacks still say English. Each language keeps its own voice
picks. **Battles** (READ BATTLES) don't wait for a voice: a sentence is finished, then the newest message is said, the ones between are
skipped. "What will ... do?" (`DialogueFrame.question`) is never said, and the button never sits on a battle's box. `ReadAloud.kt` is the game's side (box, on / off, SAY AGAIN, quiet
under FF, `GameVolume.duck`), `DeviceVoice.kt` the engine (Android TextToSpeech, offline voices only) and the VOICE page's `VoiceSettings`;
the rows are shared (`VoiceRows.kt`), so both screens show the same. Both are made with the activity, never lazily on the emu thread (their
Compose state crashed there). Retroids ship with no speech engine: `VoiceAskHost` offers one, and coming back tries again.
**Who is talking** (`Speakers`, `SpeakersTest`): a name at the line's start ("MOM:") wins and holds for the message's next boxes. Else
FireRed / LeafGreen's *starting* ink (8 blue = man, 4 red = woman; a word's own colour says nothing, and past one the ink is unknown),
else Emerald's selected person's sprite, only on the retail cart (`retailRom`): a hack's sprites aren't its numbers. Unsure = OTHER, never a guess.
The same words printed anew are a new message (`DialogueBox.reached`): another person may say them.
**Voices**: Android doesn't tell a man's from a woman's, so `VoicePicks` lists the ones we know by name.

## TEXT COLORS

`TextColors` / `TextPair` (`Prefs.textPair`), drawn by the same two as GAME FONT: `DialogueText` fills the box, `ScreenTextLayer` puts one behind each
run (`TextBoxes`: runs on a line join only from the same left edge, else a box ran over the HP bar). Picking a pair with the game's own letters
turns GAME FONT to SMOOTH BOLD. A fade is followed by how far the game's ink and shadow still are apart.

## TEXT SHADOWS

`TextShadows.off` (the user's ask, 2026-12-22): `GbaText` draws none, and so do GAME FONT's two layers (`EmulatorView.textShadows`). Text that
draws a drop shadow of its own asks `TextShadows.of(color)` or `.off`. Outlines all round (GEN 5, HG, X / Y, PBR) stay: over a picture they're what
makes the letters readable. An icon's shadow beside text goes with it (`ShadowedPixelIcon`).
White on a pale tag (ICE, STEEL) only read by its shadow: `TextShadows.ink` turns it black, and the ROM's type tags give way to the drawn ones.

## HIGH CONTRAST

`HighContrast` (`ui/theme`): `OptionColors` asks it first, so a screen using those needs nothing. New screens: a backdrop starts with
`if (PlainBackdrop(modifier)) return`, and nothing says something by color alone. `HighContrastTest` holds text to 7:1 and lines to 3:1.
Look at it with `contrast*` in `CompanionScreenshotTest` or `-Pcontrast=true` in ui-preview.

The PC boxes, the trainer card, the map and GEN 5's battle plates keep the game's own art. The card (grey on pale green) is the weakest spot:
a plain one was left out for now. `OptionListWindow` keeps a frame of 2 in MODERN, or its last line is cut.

## REDUCE MOTION

`ReduceMotion.still` (LIGHT COMPANION counts too). New motion that slides, scales or drifts asks it: `unlessStill()` on a transition. Fades
stay, they move nothing. FLY acts as CLASSIC, the player's pick kept.

## The ACCESSIBILITY page and setup

`ACCESS_PARTS` lists rows that already live elsewhere: the page shows them a second time, on both screens, out of the same list (a new
helpful row: add its label there). A page opened from it goes back to it (`fromAccess`). Setup's MAKE IT EASIER is its first step
(`SetupAccessPage`; Android only, iOS's steps are its own). The READ ALOUD tip waits for a fourth box in one talk (`longTalk`) and keeps the
usual half hour. ui-preview: `-Paccess=true -Ponly=access-`.
