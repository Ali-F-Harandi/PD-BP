# App languages, translations, other-language carts

**European Emeralds** (BPES / BPED / BPEF / BPEI; `NATIVE_EMERALD_ES` / `_DE` / `_FR` / `_IT`): English's RAM and
save layout, their own ROM tables, and **names in the game's language** (the user's call): species / moves / items /
natures / map sections from each ROM (`scripts/gen_emerald_lang_tables.py` -> `EmeraldText<Lang>Gen.kt`), switched by
`NativeConfig.language` -> `romLanguage` -> `localEmerald` (types are keyed in English - colours, the chart - and drawn in the game's words by `typeLabel` /
`typeInText`, data/TypeNames.kt, GitHub #40). The dex page
follows each game's wording and metric units; party art is per language (`partyem_<lang>/`); no TRAINER CARD yet. See
docs/DEVELOPMENT.md. **Japanese Emerald** (BPEJ, `NATIVE_EMERALD_JA`) is its own build: every RAM global and the battle
code moved (structs didn't - English's save loads), shorter ROM records (dex entries 0x1C, trainers 0x20, items 40,
names 6/8/10 bytes - `PokedexTables.entry*`, `GuideTables.trainer*`), kana text (`romLanguage == 'J'` switches
`Gen3Text` to its Japanese table; line breaks = full-width spaces), and the app's palette party slot (its fonts aren't
the Western ones the slot art draws with).

**Other-language FireRed / LeafGreen / Ruby / Sapphire** are generated, not hand-ported: `scripts/port_retail.py
<roms dir>` maps each ROM's addresses from its English one (literal pools, code bytes, content fallbacks, layout
detection) into `gamedata/gen3/ports/*.toml` (`RETAIL_PORTS` by code + rev, consulted first by `otherRetailConfig`) +
`GameText<Code>Gen.kt` (names), and `scripts/verify_ports.py` checks every one headlessly against English (the English
saves load in them) -> `build/ports/report.md` / `fields.png`. Rerun both after touching a FireRed / LeafGreen / Ruby /
Sapphire config. `GameText` (EmeraldLanguages.kt) is keyed by game code (`NativeConfig.gameCode` -> `romGameCode` ->
`localText`). Japanese FireRed / LeafGreen can't read the English saves: verify_ports boots them with Japanese
ones (`firered_ja` / `leafgreen_ja`) and checks them absolutely.

**Languages** (`companion/i18n/`): the app's own text in EN / JA / FR / DE / IT / ES / BR / PT / KO / ZH - not game
data (species / moves / items / types / statuses, which come from each ROM in its own language).

**GUIDE text** (issue #35: a French game's guide was half English) is translated for the games that come in
other languages - FireRed / LeafGreen, Emerald, Ruby / Sapphire, HeartGold / SoulSilver, Unbound (FR), Quetzal (ES): `trGuide()`
(`i18n/GuideText.kt`) looks a whole hand-written line (entry, hint, answer, note, boss, HERE's building names) up
in `i18n/guide/GuideText<Game>.kt`, whose names are the localized games' own (from their ROM tables). Separate
from the app's `Tr*.kt` (not checked by check_translations.py); `GuideTranslationsTest` fails while one of
those guides has a line without all five languages (Portuguese is optional there: `Tr.br` / `.pt` default null, so
guides show English in Portuguese) and lists them in `app/build/guide-missing/`. A new or
changed line in those guides needs its translations; English-only hacks' guides stay English.
`tr("ENGLISH")` looks the English up in the `Tr<Area>.kt` tables (one line per entry, parsed by
`scripts/check_translations.py`; `TranslationsTest` runs the same check), `tr("{0} LEFT", n)` for
arguments - never a `$template` key. `tk()` marks a string the code compares (selector options,
enum labels, GUIDE state keys) - it stays English and the OPTION pieces (OptionLine label/value,
OptionTitleWindow, OptionButton, OptionBadge, group titles) translate what they draw. `L10n.language`
is Compose state: a pick redraws both screens at once. Prefs.appLanguage AUTO = the ROM header's
language letter (BPR**E**/F/D/I/S/J - every ROM the companion supports today is E) in game, the
device's in the Library / Settings. **Portuguese** (GitHub #61) is two languages, BR (Brazil) and PT (Portugal), picked by
the device's region (`ofLocale`); no ROM is in Portuguese (`romLetter` null), so a Portuguese device's AUTO wins over an
English game too. Both use the Brazilian games' terms (MOCHILA, GOLPES, PS, MT); PT only swaps everyday words (ECRÃ,
GUARDAR, FICHEIRO, DEFINIÇÕES). **Korean** (KO, 2026-11-09): rom letter K, so the Korean DS carts pick it; the Korean games'
terms (가방, 도감, 기술), labels as nouns, sentences in 해요체, no particle right after a `{0}`; GUIDE text stays English
(`Tr.ko` optional there, like BR / PT). **Simplified Chinese** (ZH, 2026-12-03, kc4401cn's fork): the app's UI text,
and on a Chinese screen only its game names (`GameNamesZh`, 2026-12-09: species / moves / items / abilities / types / places /
dex categories, looked up by the game's English name, never by id; no Pokédex text, item descriptions or GUIDE pages;
docs/DEVELOPMENT.md's "Chinese names"); `Tr.zh` is optional everywhere (an entry without it shows the
English; check_translations.py / `TranslationsTest` still check one that's there, `--zh` lists the gaps); rom letter C, and a
Chinese device's AUTO wins over an English game like Portuguese (`overEnglishGames`: its players play English carts and
fan translations); the official Chinese games' words, no spaces, full-width punctuation. Japanese is kana only, like Gen 3's;
translations use the localized games' own words and stay about as short as the English (chips and buttons are sized
for it - `LocalizedScreenshotTest` renders the main screens per language). New UI text: wrap it
and add its eight translations in the area's table (a ninth, Chinese, where you can).
