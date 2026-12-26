# Draft: the Accessibility page

Not shown to players yet (`FeatureFlags.accessibility`, off). When the flag goes: everything under the line becomes
`docs/manual/accessibility.md` (its place in `sections.yml`, its words in `synonyms.yml`), `screen.md` links to it, the rows of its tables go into
`docs/manual/settings-reference.md` (both screens' tables), its words from `FLAGGED_SETTING_KEYWORDS` into `SETTING_KEYWORDS`. `FONT TYPE`
gets `OPENDYSLEXIC` and `OPENDYSLEXIC BOLD` with the same flag: add them to its list in `screen.md` and to both `FONT TYPE` rows in
`settings-reference.md`. The setup pages in `install.md` get the MAKE IT EASIER step.

---

# Accessibility

Settings > LOOK > `ACCESSIBILITY` has everything that makes PokeDaisy easier to see, hear and play on one page. The same rows are
also in their usual places in Settings. The first time you open the app, setup asks about the four most useful ones on its
`MAKE IT EASIER` page: `READ TO ME`, `BIGGER TEXT`, `HIGH CONTRAST` and `LESS MOTION`. You can skip it.

| Part | What's there |
| --- | --- |
| `SEEING` | `FONT SIZE`, `FONT TYPE`, `HIGH CONTRAST`, `DARK MODE`, `GAME FONT`, `TEXT COLORS`, `TEXT SHADOWS`, `MY LOOK` |
| `HEARING AND VOICE` | `READ ALOUD`, `VOICE`, `GAME VOLUME` |
| `BUTTONS AND SPEED` | `GAME BUTTONS`, `HOTKEYS`, `TOUCH CONTROLS`, `AUTO-RUN`, `GAME SPEED` |
| `MOTION` | `REDUCE MOTION` |

`AUTO-RUN` and `GAME SPEED` are on the companion's page only, because they belong to the game you're playing.

## High contrast

`HIGH CONTRAST` draws the app in black on white, or in white on black when `DARK MODE` is on. Lines and the frame around the
button you're on get thicker. Themes, background pictures and text shadows are off while it's on, and come back when you turn
it off. The HUD over the game becomes a plain window. The game's own picture doesn't change: that's what `TEXT COLORS` is for.

## Less motion

`REDUCE MOTION` stops the app from sliding, bouncing and drifting. Pages and windows appear in place, snow and moving backgrounds
stand still, and flying takes you straight there whatever `FLY STYLE` says. On `AUTO` it follows Android's Remove animations.
It doesn't change anything inside the game, so battle flashes are still there.

## Game font

The games write in their own pixel letters. Settings > ON THE GAME > `GAME FONT` draws them in a smooth font instead, at
your screen's full sharpness: what people say, menus, lists, names, levels, HP and the numbers after a level up.

- **GAME'S OWN** (default): the letters the game draws.
- **MODERN**, **SMOOTH**, **SMOOTH BOLD**, **SYSTEM**: the same fonts as `FONT TYPE`.
- **OPENDYSLEXIC**, **OPENDYSLEXIC BOLD**: letters with heavy bottoms that some readers prefer. They're wide, so long lines come
  out a little smaller than in the other fonts.
- **NARROW**: your device's narrow letters.
- Any font you added, by its file's name.

Want another font? Pick `ADD A FONT` at the end of the list in the top screen's Settings and choose a `.ttf` or `.otf` file. It goes
on in your games at once and the app keeps its own letters. Fonts you added under `MY LOOK` are in the list too, and
`MY LOOK` > `REMOVE A FONT` takes one out. If the game was using that font, it changes to `SMOOTH`.

The letters keep their place, their height, and the colors and the small shadow the game gives its own.

Some words are pictures and stay as they are: type tags, the small labels on the summary pages, titles drawn by hand, the
signs for male and female. A word half hidden behind a window also keeps the game's letters until it's whole again.

It works in FireRed, LeafGreen and Emerald and in most hacks of them. In Ruby, Sapphire, Japanese games, Game Boy games and
DS games the row says `N/A`. Your game and its save aren't changed.

| Setting | Choices | What it does |
| --- | --- | --- |
| `GAME FONT` | **`GAME'S OWN`**, `MODERN`, `SMOOTH`, `SMOOTH BOLD`, `OPENDYSLEXIC`, `OPENDYSLEXIC BOLD`, `SYSTEM`, `NARROW`, and the fonts you added | The letters of the game's text, menus and battles. |

## Text colors

Settings > ON THE GAME > `TEXT COLORS` puts the game's words in two clear colors, with a solid box behind them.

- **GAME'S OWN** (default): the game's colors.
- **WHITE ON BLACK**, **YELLOW ON BLACK**, **BLACK ON WHITE**.
- **MY COLORS**: pick a color for the `LETTERS` and one for the `TEXT BOX`, from the list or with the sliders. A sample shows the two
  together. If they're hard to read, a line says so, but you can still use them. With `TEXT BOX` on `NONE` only the letters change.

It uses our letters, so with `GAME FONT` on `GAME'S OWN` it switches that to `SMOOTH BOLD`. The red and blue some games use for women
and men is gone while it's on. Words that are pictures, like type tags, keep their own colors.

| Setting | Choices | What it does |
| --- | --- | --- |
| `TEXT COLORS` | **`GAME'S OWN`**, `WHITE ON BLACK`, `YELLOW ON BLACK`, `BLACK ON WHITE`, `MY COLORS` | The colors of the game's words. |

## Text shadows

Settings > LOOK > `TEXT SHADOWS` on `OFF` takes away the drop shadow under text: in the app's menus, on the touch buttons, and under
the game's words when `GAME FONT` is on. The game's own letters keep theirs. In the MODERN view and with `HIGH CONTRAST` the app's menus have
none to begin with. Some DS and 3DS battle buttons keep the line around their letters, so you can read them over the picture.

| Setting | Choices | What it does |
| --- | --- | --- |
| `TEXT SHADOWS` | **`ON`**, `OFF` | The drop shadow under the app's text and `GAME FONT`'s letters. |

## Read aloud

A voice can read what people in the game say. Pick how in Settings > ON THE GAME > `READ ALOUD`:

- **OFF** (default): no voice, no button.
- **BUTTON**: while someone talks to you, a `READ ALOUD` button sits on the corner of the text box. Tap it and the voice reads
  each new text box until you tap it again.
- **ALWAYS**: the voice reads from the first text box. The button is still there to stop it.

Press A whenever you like: the voice moves on with you. The game's own sound gets quieter while it speaks, and it keeps quiet
while you fast-forward.

You can also use buttons. `HOTKEYS` has `READ ALOUD`, which turns the voice on and off, and `SAY AGAIN`, which repeats the
text box you're on or the last one you saw. They have no keys until you pick some. The QUICK MENU has a tile for each.

### The voice

Settings > ON THE GAME > `VOICE` has the voice's own settings. Each change says a few words so you can hear it.

- **TEST VOICE**: says a line in each voice in turn, men, women, then everything else. The row shows whose voice it is. Tap again to stop.
- **VOICE SPEED** and **VOICE VOLUME**: the volume is apart from `GAME VOLUME`, and `MUTE GAME` doesn't mute the voice.
- **VOICES**: `BY CHARACTER` gives men and women different voices, and signs a third one. `ONE VOICE` reads everything alike.
- **MEN**, **WOMEN**, **EVERYTHING ELSE**: which of your device's voices reads for each. They only have numbers, because your
  device doesn't say what they sound like, so try a few.

In FireRed and LeafGreen the game marks who is talking. In Emerald we go by the name in the text box and by the person you
talked to, so in some scenes you hear the voice for everything else. Hacks with new characters can get it wrong now and then.

The voice is your device's own and works without internet. If your device has none, PokeDaisy says so and opens the store,
where Speech Services by Google is free.

### Battles

In a battle the voice reads the messages too. They don't wait for it, so it finishes its sentence and then says the newest one.
In a fast battle you'll miss some. Turn it off with `VOICE` > `READ BATTLES`.

### Languages

It reads English, Spanish, French, German and Italian games, each with a voice in that language. If your device has none, the
app tells you which one is missing. Playing a game somebody translated? It may still call itself English, so pick the language yourself
in `VOICE` > `VOICE LANGUAGE`. You choose the voices for each language separately.

### What it can't do yet

It doesn't read menus, your moves or the question a battle asks each turn, so you still need to see those. In Ruby, Sapphire, Japanese
games, Game Boy games and DS games the row says `N/A`.

| Setting | Choices | What it does |
| --- | --- | --- |
| `READ ALOUD` | **`OFF`**, `BUTTON`, `ALWAYS` | A voice reads what people say. |
| `VOICE` | A page | How fast, how loud and which voices. |
| `READ BATTLES` | **`ON`**, `OFF` | Reads battle messages, as many as there's time for. |
| `VOICE LANGUAGE` | **`AUTO`**, `ENGLISH`, `ESPAÑOL`, `FRANÇAIS`, `DEUTSCH`, `ITALIANO` | The language the voice speaks. `AUTO` is the game's own. |
| `HIGH CONTRAST` | **`OFF`**, `ON` | The app in black and white. |
| `REDUCE MOTION` | **`AUTO`**, `ON`, `OFF` | Nothing in the app slides, bounces or drifts. |
