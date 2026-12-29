# Per-ROM features

Which supported ROM has the features that need per-ROM addresses. README's Supported games table says what the
companion *reads* (party, bag, battle, map, dex, guide); this one tracks what each ROM can *do*. Keep it current: a
change to any of the places listed under "Where it's decided" updates its game in `support/games/` in the same commit, then
`python3 scripts/gen_support.py`, which writes the table below (and README's, and the manual's). The notes under it are
written here by hand.

✅ yes · ◐ partly (see the note) · — no · n/a doesn't apply

<!-- games: scripts/gen_support.py writes this from support/games/, don't edit -->

| Game | Version | EXPAND | Battle buttons | One-press picks | POKéMON switch | Field items | FLY | Trainer card | Field reads | Bike / surf | Wild encounters | PC anywhere | Reusable TMs | Player look | Shiny odds | TMs from the bag | FLASH | Area map | Wild pin |
| --- | --- | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
| Red / Blue (GB) | USA/Europe | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶⁵ ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | n/a | — | — | ✅ ³⁶ | ✅ ¹¹⁰ |
| Red / Blue (GB) | DE (Rote Edition / Blaue Edition) | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶⁵ ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | n/a | — | — | ✅ ³⁶ | ◐ ¹¹⁰ |
| Red / Blue (GB) | FR / IT / ES (Version Rouge / Version Bleue, Versione Rossa / Versione Blu, Edición Roja / Edición Azul) | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶⁵ ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | n/a | — | — | ✅ ³⁶ | ◐ ¹¹⁰ |
| PureRed / PureBlue / PureGreen (GB) | 2.7.6, 2.7.8 | n/a | ✅ | ✅ ¹ | ✅ ⁸ | — | ✅ ¹³ | — | n/a | n/a | ✅ ¹³ | ✅ ¹³ | — | n/a | n/a | — | — | — ³⁶ | — |
| Yellow (GB) | USA/Europe | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶⁵ ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | n/a | n/a | — | — | ✅ ³⁶ | ✅ ¹¹⁰ |
| Yellow (GB) | DE (Gelbe Edition) | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶⁵ ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | n/a | n/a | — | — | ✅ ³⁶ | ◐ ¹¹⁰ |
| Yellow (GB) | FR / IT / ES | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | — | ✅ ¹³ | — | n/a | n/a | ✅ ¹³ | ✅ ¹³ | ✅ ⁴⁸ | n/a | n/a | — | — | — ³⁶ | ◐ ¹¹⁰ |
| Yellow Legacy (GB) | 1.0.10 | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | — | ✅ ¹³ | — | n/a | n/a | ✅ ¹³ | ✅ ¹³ | ✅ ⁴⁸ | n/a | n/a | — | — | — ³⁶ | — |
| Red Gen II Graphics (GB) | 2.0 ⁵⁶ | ✅ ⁵⁶ | ✅ | ✅ ¹ | ✅ ⁸ | — | ✅ ⁵⁶ | — | n/a | n/a | ✅ ⁵⁶ | ✅ ⁵⁶ | — | n/a | n/a | — | — | — ³⁶ | ◐ ¹¹⁰ |
| Yellow Gen II Graphics (GB) | 1.1 ⁵⁶ | ✅ ⁵⁶ | ✅ | ✅ ¹ | ✅ ⁸ | — | — | — | n/a | n/a | — | — | — | n/a | n/a | — | — | — ³⁶ | ◐ ¹¹⁰ |
| Shin Pokémon Red (GB) | 1.25.0 ⁸⁰ | ✅ ⁹⁵ | ◐ ⁸⁰ | ◐ ⁸⁰ | ◐ ⁸⁰ | — | — | — | n/a | n/a | — | — | — | n/a | n/a | — | — | ✅ | — |
| Shin Pokémon Blue (GB) | 1.25.0 ⁸⁰ | ✅ ⁹⁵ | ◐ ⁸⁰ | ◐ ⁸⁰ | ◐ ⁸⁰ | — | — | — | n/a | n/a | — | — | — | n/a | n/a | — | — | ✅ | — |
| Brown (GB) | 6.0.1, 6.1.2 | ✅ ⁹⁵ | ✅ ³⁸ | ✅ ³⁸ | ✅ ³⁸ | — | ✅ ³⁸ | — | n/a | n/a | ✅ ³⁸ | ✅ ³⁸ | ✅ ⁴⁸ | n/a | n/a | — | — | — ³⁶ | — |
| Green (Translated) (GB) | JP v1.0, LandaR | ✅ ⁷⁰ | ✅ ⁷⁰ | ✅ ⁷⁰ | ✅ ⁷⁰ | — | ✅ ⁷⁰ | — | n/a | n/a | ✅ ⁷⁰ | ✅ ⁷⁰ | ✅ ⁷⁰ | ◐ ⁷⁰ | n/a | — | — | ✅ ³⁶ | — |
| Gold / Silver (GBC) | USA/Europe | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶⁴ ¹¹¹ ¹¹² ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | ✅ ⁵⁵ | — | — | ✅ ³⁶ | ✅ ¹¹⁰ |
| Gold / Silver (GBC) | DE (Goldene Edition, Silberne Edition) | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶⁴ ¹¹¹ ¹¹² ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | ✅ ⁵⁵ | — | — | ✅ ³⁶ | — ¹¹⁰ |
| Gold / Silver (GBC) | FR / IT / ES (Version Or / Version Argent, Versione Oro / Versione Argento, Edición Oro / Edición Plata) | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶⁴ ¹¹¹ ¹¹² ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | ✅ ⁵⁵ | — | — | ✅ ³⁶ | — ¹¹⁰ |
| Crystal (GBC) | USA, USA/Europe rev 1, AU | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶² ¹¹¹ ¹¹² ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | ✅ ⁵⁵ | — | — | ✅ ³⁶ | ✅ ¹¹⁰ |
| Crystal (GBC) | DE (Kristall) | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶² ¹¹¹ ¹¹² ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | ✅ ⁵⁵ | — | — | ✅ ³⁶ | ◐ ¹¹⁰ |
| Crystal (GBC) | FR / IT / ES (Version Cristal, Versione Cristallo, Edición Cristal) | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | ◐ ⁶² ¹¹¹ ¹¹² ¹¹³ | ✅ ¹³ | ✅ ⁵⁸ | n/a | n/a | ✅ ¹³ | ✅ ¹³ ⁷³ | ✅ ⁴⁸ | ◐ ⁵⁹ | ✅ ⁵⁵ | — | — | ✅ ³⁶ | ◐ ¹¹⁰ |
| Crystal Legacy (GBC) | 1.3.1 | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | — | ✅ ¹³ | — | n/a | n/a | ✅ ¹³ | ✅ ¹³ | ✅ ⁴⁸ | n/a | — | — | — | — ³⁶ | — |
| Ambrosia (GBC) | 3.2.0, 3.2.1, 3.2.2 | ✅ ¹¹⁴ | ✅ | ✅ ¹ | ✅ ⁸ | — ¹¹⁴ | ✅ ¹¹⁴ | — | n/a | n/a | ✅ ¹¹⁴ | ✅ ¹¹⁴ | ✅ ¹⁶ | n/a | — | — | — | — ³⁶ | — |
| Crystal Clear (GBC) | 2.5.11, 2.6.0 (4 builds) | ✅ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | — | — | — | n/a | n/a | n/a | n/a | ✅ ⁴⁸ | n/a | — | — | — | — ³⁶ | — |
| Prism (GBC) | 0.95 build 254 | n/a | ✅ | ✅ ¹ | ✅ ⁸ | — | — | — | n/a | n/a | n/a | n/a | ✅ ¹⁶ | n/a | — | — | — | — ³⁶ | — |
| Polished Crystal (GBC) | 3.2.0 - 3.3.0 (20 builds) | ◐ ¹² | ✅ | ✅ ¹ | ✅ ⁸ | — | — | — | n/a | n/a | n/a | n/a | ✅ ¹⁶ | n/a | — | — | — | — ³⁶ | — |
| FireRed | USA/Europe rev 0 and 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | ✅ ⁶³ |
| FireRed | ES | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ ⁴⁹ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| FireRed | DE / FR / IT | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ ⁴⁹ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| FireRed | JP | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| LeafGreen | USA/Europe rev 0 and 1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | ✅ ⁶³ |
| LeafGreen | ES / DE / FR / IT | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ ⁴⁹ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| LeafGreen | JP | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| Emerald | USA/Europe | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | ✅ ⁶³ |
| Emerald | ES / DE / FR / IT | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ ⁴⁹ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| Emerald | JP | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| Emerald, MWisBest's RTC + RNG fix | 1.0 | ✅ ⁶⁰ | ✅ | ✅ ⁶⁰ | ✅ | ✅ ⁶⁰ | ✅ ³⁴ ⁶⁰ | ✅ | ✅ ⁶⁰ | ✅ | ✅ | ✅ ⁶⁰ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | ✅ ⁶³ |
| FireRed / Emerald, randomized | FireRed USA/Europe rev 1 | ✅ ²³ | ✅ | ✅ ²³ | ✅ | ✅ ²³ | ✅ ²³ ³⁴ | ✅ | ✅ ²³ | ✅ | ✅ ²³ | ✅ ²³ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | ✅ ⁶³ |
| FireRed / Emerald, randomized | FireRed USA/Europe rev 0 | ✅ ²³ | ✅ | ✅ ²³ | ✅ | ✅ ²³ | ✅ ²³ ³⁴ | ✅ | ✅ ²³ | ✅ | ✅ ²³ | ✅ ²³ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | ✅ ⁶³ |
| FireRed / Emerald, randomized | Emerald USA/Europe | ✅ ²³ | ✅ | ✅ ²³ | ✅ | ✅ ²³ | ✅ ²³ ³⁴ | ✅ | ✅ ²³ | ✅ | ✅ ²³ | ✅ ²³ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | ✅ ⁶³ |
| Ruby | USA rev 0, 1 and 2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ ¹¹⁸ | ◐ ⁵ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ ⁵³ | ✅ | ✅ | ✅ ⁶³ |
| Ruby | ES / DE / FR / IT | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — ¹¹⁸ | ◐ ⁵ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | — | ✅ | ✅ | — |
| Ruby | JP | ✅ | ✅ | ✅ | — | ✅ | ✅ ³⁴ | — ¹¹⁸ | ◐ ⁵ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | — | ✅ | ✅ | — |
| Sapphire | USA rev 0, 1 and 2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ ¹¹⁸ | ◐ ⁵ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ ⁵³ | ✅ | ✅ | ✅ ⁶³ |
| Sapphire | ES / DE / FR / IT | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — ¹¹⁸ | ◐ ⁵ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | — | ✅ | ✅ | — |
| Sapphire | JP | ✅ | ✅ | ✅ | — | ✅ | ✅ ³⁴ | — ¹¹⁸ | ◐ ⁵ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | — | ✅ | ✅ | — |
| Mystery Dungeon: Red Rescue Team | USA, Europe | — | n/a | n/a | n/a | n/a | n/a | n/a | — | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a |
| Platinum (DS) | USA rev 1 | ✅ ¹⁴ | ✅ ²⁶ | — | ✅ ⁵⁰ | ✅ ⁶¹ | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | ✅ ⁵⁴ | ✅ ¹⁰⁹ | — | ✅ ³⁶ | ✅ ⁶³ |
| Platinum (DS) | France rev 0 | ✅ ¹⁴ | ✅ ²⁶ | — | ✅ ⁵⁰ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | — | — | — | ✅ ³⁶ | — |
| Platinum (DS) | Spain, Germany, Italy rev 0, USA rev 0, Europe rev 10 ³¹ | ✅ ¹⁴ | ✅ ²⁶ | — | ✅ ⁵⁰ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ³¹ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | — | — | — | ✅ ³⁶ | ◐ ³¹ |
| Diamond / Pearl (DS) | USA, FR/ES/DE/IT rev 5, Europe rev 13, KO, JP ⁶⁷ | ✅ ⁶⁷ | ✅ ⁶⁷ | — | ✅ ⁶⁷ | — | ✅ ⁶⁷ | — | ✅ ⁶⁷ | — | ✅ ⁶⁷ | ✅ ⁶⁷ | — | n/a | — | — | — | ✅ ³⁶ | — |
| HeartGold (DS) | USA | ✅ ¹⁴ | ✅ ²⁴ | — | ✅ ⁵⁰ | ✅ ⁶¹ | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | ✅ ⁵⁴ | ✅ ¹⁰⁹ | — | ✅ ³⁶ | ✅ ⁶³ |
| HeartGold (DS) | France rev 0 | ✅ ¹⁴ | ✅ ²⁴ | — | ✅ ⁵⁰ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | — | — | — | ✅ ³⁶ | — |
| HeartGold (DS) | Spain, Italy, Japan, Korea rev 0; Europe rev 10 ³¹ | ✅ ¹⁴ | ✅ ²⁴ | — | ✅ ⁵⁰ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | ◐ ⁵⁴ | — | — | ✅ ³⁶ | ◐ ³¹ |
| HeartGold (DS) | Germany rev 0 | ✅ ¹⁴ | ✅ ²⁵ | — | ✅ ⁵⁰ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | — | — | — | ✅ ³⁶ | — |
| SoulSilver (DS) | USA | ✅ ¹⁴ | ✅ ²⁴ | — | ✅ ⁵⁰ | ✅ ⁶¹ | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | ✅ ⁵⁴ | ✅ ¹⁰⁹ | — | ✅ ³⁶ | ✅ ⁶³ |
| SoulSilver (DS) | France rev 0 | ✅ ¹⁴ | ✅ ²⁴ | — | ✅ ⁵⁰ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | — | — | — | ✅ ³⁶ | — |
| SoulSilver (DS) | Spain, Italy, Japan, Korea rev 0; Europe rev 10 ³¹ | ✅ ¹⁴ | ✅ ²⁴ | — | ✅ ⁵⁰ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | ◐ ⁵⁴ | — | — | ✅ ³⁶ | ◐ ³¹ |
| SoulSilver (DS) | Germany rev 0 | ✅ ¹⁴ | ✅ ²⁵ | — | ✅ ⁵⁰ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ⁵² | n/a | — | — | — | ✅ ³⁶ | — |
| Black (DS) | USA/Europe | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | ✅ ⁶¹ | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | ✅ ⁵⁴ | ✅ ¹⁰⁹ | — | ✅ ³⁶ | ✅ ⁶³ |
| Black (DS) | France | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| Black (DS) | Germany, Spain, Italy, Japan, Korea ³¹ | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| White (DS) | USA/Europe | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | ✅ ⁶¹ | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | ✅ ⁵⁴ | ✅ ¹⁰⁹ | — | ✅ ³⁶ | ✅ ⁶³ |
| White (DS) | France | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| White (DS) | Germany, Spain, Italy, Japan, Korea ³¹ | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| Black 2 (DS) | USA/Europe | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | ✅ ⁶¹ | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | ✅ ⁵⁴ | ✅ ¹⁰⁹ | — | ✅ ³⁶ | ✅ ⁶³ |
| Black 2 (DS) | France, Germany, Spain, Italy, Korea; Japan rev 1 ³¹ | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| White 2 (DS) | USA/Europe | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | ✅ ⁶¹ | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | ✅ ⁵⁴ | ✅ ¹⁰⁹ | — | ✅ ³⁶ | ✅ ⁶³ |
| White 2 (DS) | France, Germany, Spain, Italy, Korea; Japan rev 1 ³¹ | ✅ ¹⁴ | ✅ ²⁷ | — | ✅ ⁷⁵ | — | ✅ ¹⁴ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁴ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| Mystery Dungeon: Explorers of Sky (DS) | USA | — | n/a | n/a | n/a | n/a | n/a | n/a | — | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a |
| Mystery Dungeon: Explorers of Time / Darkness (DS) | USA, Europe | — | n/a | n/a | n/a | n/a | n/a | n/a | — | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a |
| Conquest (DS) | USA rev 0 and 1, Europe, Japan | ✅ | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a | n/a |
| Origin HeartGold (DS) | 4.0.3 English 1.0.0 | ✅ ¹⁴ | ✅ ²⁹ | — | — | — | ✅ ²⁹ | — | ✅ ²⁹ | ✅ ¹⁴ | ✅ ²⁹ | ✅ ²⁹ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| Heartfelt Gold (DS) | 1.0.15 (+ Zoomed In) | ✅ ³⁷ | ✅ ³⁷ | — | — | — | ✅ ³⁷ | — | ✅ ³⁷ | — | ✅ ³⁷ | ✅ ³⁷ | — | n/a | — | — | — | ✅ ³⁶ | — |
| HG Reloaded (DS) | 0.9.6.4 | ✅ ¹²⁰ | ✅ ¹²⁰ | — | ✅ ¹²⁰ | — | ✅ ¹²⁰ | — | ✅ ¹²⁰ | ✅ ¹²⁰ | ✅ ¹²⁰ | ✅ ¹²⁰ | ✅ ¹²⁰ | n/a | — | — | — | ✅ ³⁶ | — |
| Sacred Gold (DS) | 1.05 (+ Classic) | ✅ ⁴³ | ◐ ⁴³ | — | — | — | ◐ ⁴³ | — | ✅ ⁴³ | ◐ ⁴³ | ◐ ⁴³ | ◐ ⁴³ | — | n/a | — | — | — | ✅ ³⁶ | — |
| Storm Silver (DS) | 1.05 | ✅ ⁴³ | ◐ ⁴³ | — | — | — | ◐ ⁴³ | — | ✅ ⁴³ | ◐ ⁴³ | ◐ ⁴³ | ◐ ⁴³ | — | n/a | — | — | — | ✅ ³⁶ | — |
| Renegade Platinum (DS) | 1.3.0 (+ Classic, shiny rate, Speed Up), 1.2.0 | ✅ ³² | ✅ ³² | — | — | — | ✅ ³² | — | ✅ ³² | ◐ ³² | ◐ ³² | ✅ ³² | — | n/a | — | — | — | ✅ ³⁶ | — |
| Following Renegade Platinum (DS) | 1.2.0 ⁷⁶ | ✅ ⁷⁶ | — ⁷⁶ | — | — | — | ✅ ⁷⁶ | — | ✅ ⁷⁶ | ◐ ⁷⁶ | ◐ ⁷⁶ | ✅ ⁷⁶ | — | n/a | — | — | — | ✅ ³⁶ | — |
| Following Platinum (DS) | 1.1.3, 1.1.2 Fairy Type ⁷⁶ | ✅ ⁷⁶ | — ⁷⁶ | — | — | — | ✅ ⁷⁶ | — | ✅ ⁷⁶ | ◐ ⁷⁶ | ◐ ⁷⁶ | ✅ ⁷⁶ | — | n/a | — | — | — | ✅ ³⁶ | — |
| Platinum Redux (DS) | 4.0 (+ HC, TC6) ¹⁰⁷ | ◐ ¹⁰⁷ | — ¹⁰⁷ | — | — | — | ✅ ¹⁰⁷ | — | ✅ ¹⁰⁷ | ◐ ¹⁰⁷ | ◐ ¹⁰⁷ | ✅ ¹⁰⁷ | — | n/a | — | — | — | ✅ ³⁶ | — |
| Platinum Kaizo (DS) | Nightmare ¹³⁰ | ✅ ¹³⁰ | ✅ ¹³⁰ | — | — | — | ✅ ¹³⁰ | — | ✅ ¹³⁰ | ◐ ¹³⁰ | ◐ ¹³⁰ | ✅ ¹³⁰ | — | n/a | — | — | — | ✅ ³⁶ | — |
| Platinum Reforged (DS) | 0.7.4 beta ¹³¹ | ✅ ¹³¹ | ✅ ¹³¹ | — | ✅ ¹³¹ | — | ✅ ¹³¹ | — | ✅ ¹³¹ | ◐ ¹³¹ | ◐ ¹³¹ | ✅ ¹³¹ | — | n/a | — | — | — | ✅ ³⁶ | — |
| Blaze Black (DS) | 3.1 Clean / Full | ✅ ¹⁰³ | ✅ ²⁷ | — | — | — | ✅ ¹⁰³ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁰³ | ✅ ¹⁰³ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| Volt White (DS) | 3.1 Clean / Full | ✅ ¹⁰³ | ✅ ²⁷ | — | — | — | ✅ ¹⁰³ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁰³ | ✅ ¹⁰³ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| Blaze Black 2 Redux (DS) | 1.4.1, + Classic / EVless / Classic EVless | ✅ ³⁵ | ✅ ³⁵ | — | ✅ ⁷⁵ | — | ✅ ³⁵ | — | ✅ ³⁵ | ◐ ¹⁴ | ✅ ³⁵ | ✅ ³⁵ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| Volt White 2 Redux (DS) | 1.4.1, + Classic / EVless / Classic EVless | ✅ ³⁵ | ✅ ³⁵ | — | ✅ ⁷⁵ | — | ✅ ³⁵ | — | ✅ ³⁵ | ◐ ¹⁴ | ✅ ³⁵ | ✅ ³⁵ | ✅ ¹⁶ | n/a | — | — | — | ✅ ³⁶ | — |
| Black 2 251 Edition (DS) | 2.1 ¹⁰⁶ | ✅ ¹⁰⁶ | ✅ ²⁷ | — | ✅ ⁷⁵ | ✅ ¹⁰⁶ | ✅ ¹⁰⁶ | — | ✅ ¹⁴ | ◐ ¹⁴ | ✅ ¹⁰⁶ | ✅ ¹⁰⁶ | ✅ ¹⁶ | n/a | ✅ ¹⁰⁶ | — | — | ✅ ³⁶ | — |
| Boundless Black 2 (DS) | 1.0, 1.0.8, 1.0.9, 1.0.10, 1.1.0, Definitive (1.0.9, 1.1.0), Overworld Encounters | ✅ ⁷¹ | ✅ ⁷¹ | — | ✅ ⁷⁵ | ◐ ⁷¹ | ✅ ⁷¹ | — | ✅ ⁷¹ | — | ✅ ⁷¹ | ✅ ⁷¹ | — | n/a | ◐ ⁷¹ | ◐ ⁷¹ ¹⁰⁹ | — | ✅ ³⁶ | — |
| X / Y (3DS, Android + computers) | USA | ✅ ⁷² | ✅ ⁷² | n/a | n/a | ✅ ⁷² | — | — | ✅ ⁷² | n/a | ✅ ⁷² | — | n/a | n/a | — | ✅ ⁷² | n/a | — | — |
| Omega Ruby / Alpha Sapphire (3DS, Android + computers) | USA rev 2 | ✅ ⁷² | ✅ ⁷² | n/a | n/a | ✅ ⁷² | — | — | ✅ ⁷² | n/a | ✅ ⁷² | — | n/a | n/a | — | ✅ ⁷² | n/a | — | — |
| Sun / Moon (3DS, Android + computers) | USA | ✅ ⁷² | ✅ ⁷² | n/a | n/a | ✅ ⁷² | — | — | ✅ ⁷² | n/a | ✅ ⁷² | — | n/a | n/a | — | ✅ ⁷² | n/a | — | — |
| Ultra Sun / Ultra Moon (3DS, Android + computers) | USA, Europe | ✅ ⁷² | ✅ ⁷² | n/a | n/a | ✅ ⁷² | — | — | ✅ ⁷² | n/a | ✅ ⁷² | — | n/a | n/a | — | ✅ ⁷² | n/a | — | — |
| X Legacy / Y Legacy (3DS, Android + computers) | 1.0 | ✅ ⁷² | ✅ ⁷² | n/a | n/a | ✅ ⁷² | — | — | ✅ ⁷² | n/a | ✅ ⁷² | — | n/a | n/a | — | ✅ ⁷² | n/a | — | — |
| Unbound | 2.1.1.1, 2.1.1.1 French, 2.1.1.1 German (v2.0.0 and v2.1.3), 2.1.1.1 Italian (patch v7), 2.1.1.1 Spanish (v1.25, both builds), 2.1.1.1 + ZA Megas patch v1.2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ ⁴⁰ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | ✅ | ✅ ³³ | ✅ | — |
| Radical Red | 4.1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | ✅ | ✅ ³³ | ✅ | — |
| Gaia | 3.2 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | ✅ | ✅ ³³ | ✅ | — |
| Odyssey | 4.1.1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | ✅ | ✅ ³³ | ✅ | — |
| Heart and Soul | 2.0.6 ¹⁰⁰ | ✅ | ✅ | ✅ | ✅ | — | ✅ ³⁴ | — | ◐ ⁶ | — | ✅ | ✅ | ✅ ¹⁵ | — | ✅ | — | ✅ ³³ | ✅ | — |
| Heart and Soul | German patch (CRC32 DCC4406E) ⁷⁴ | — | — | — | — | — | — | — | — | — | — | ✅ ⁷⁴ | — | — | — | — | — | — | — |
| Hasep (Heart and Soul fork) | 2.0.6.PLUS.11+ | ✅ ⁹⁸ | ✅ | ✅ | ✅ | ◐ ⁹⁸ | ✅ ⁹⁸ | — | ✅ ⁹⁸ | ✅ ⁹⁸ | ✅ | ✅ ⁹⁸ | — | — | ✅ ⁹⁸ | — | ✅ ⁹⁸ | — | — |
| Heart and Soul Legends | M9.16, M9.17f ⁶⁹ | ✅ ⁸³ | — | — | — | — | — | — | ◐ ⁶ | — | — | — | ✅ ¹⁵ | — | — | — | — | ◐ ³⁶ | — |
| Heart and Soul Legends | M8.1b ⁷⁴ | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| Amethyst | 1.3.0, 1.4.1 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | — ³³ | ✅ ³³ | ✅ | — |
| Amethyst | 1.4.3 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | — | — ³³ | ✅ ³³ | ✅ | — |
| Celia's Stupid Romhack | 1.1.4 | ✅ | ✅ | ✅ | ✅ | — | — | — | ✅ | ✅ | ✅ | — | ✅ ¹⁵ | — | — | — | — | ✅ | — |
| Orange Islands | Beta 5.7, an older beta | ◐ ³ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | — | ✅ ¹⁹ ²⁰ | ✅ | ✅ ³³ | ✅ | — |
| Ultra Violet | 1.22 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| FireRed Rocket Edition | the one release | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ✅ ¹⁵ | — | ✅ ¹⁹ | ✅ | — ³³ | ✅ | — |
| Ash Gray | 4.5.3, Fork Bug Fix 1.0 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ✅ ¹⁶ | — | ✅ ¹⁹ | ✅ | — ³³ | ✅ | — |
| Let's Go Pikachu / Eevee | English, Translation Only (4 builds) | ✅ ²⁸ | ✅ | ✅ ²⁸ | ✅ ²⁸ | ✅ ²⁸ | ✅ ²⁸ ³⁴ | — | ✅ ²⁸ | ◐ ²⁸ | ◐ ²⁸ | ✅ ²⁸ | ✅ ¹⁶ | — | — | ✅ | ✅ ³³ | ✅ | — |
| Royal Sapphire | 1.7 | ✅ ⁹⁹ | ✅ | ✅ | ✅ | ✅ | ✅ ⁹⁹ | ✅ ¹¹⁸ | ◐ ⁵ | ✅ | ✅ | ✅ | ✅ ¹⁵ | — ⁹⁹ | ✅ ¹⁹ | ✅ ⁵³ | ✅ ⁹⁹ | ✅ | ✅ ⁶³ |
| Light Platinum | Light Platinum+ | ✅ ¹⁰⁴ | ✅ | ✅ ¹⁰⁴ | ✅ ¹⁰⁴ | ✅ ¹⁰⁴ | ✅ ¹⁰⁴ | — | ◐ ⁵ | ✅ | ✅ | ✅ | ✅ ¹⁵ | — | ✅ ¹⁹ | ✅ ¹⁰⁴ | ✅ ¹⁰⁴ | — | — |
| Light Platinum | Light Platinum+ (hacksrepairman's update, 2026-07-25) | ✅ ¹¹⁹ | ✅ | ✅ ¹¹⁹ | ✅ ¹¹⁹ | ✅ ¹¹⁹ | ✅ ¹¹⁹ | — ¹¹⁹ | ◐ ⁵ | ✅ | ✅ ¹¹⁹ | ✅ ¹¹⁹ | ✅ ¹⁵ | — ¹¹⁹ | ✅ ¹⁹ | ✅ ¹¹⁹ | ✅ ¹¹⁹ | ✅ | ✅ ¹¹⁹ |
| Light Platinum | the original, without the "+" | ✅ ¹³² | ✅ | ✅ ¹³² | ✅ ¹³² | ✅ ¹³² | ✅ ¹³² | — ¹³² | ◐ ⁵ | ✅ | ✅ | ✅ ¹³² | ✅ ¹⁵ | — ¹³² | ✅ ¹⁹ | ✅ ¹³² | ✅ ¹³² | ✅ ¹³² | ✅ ¹³² |
| Clover | 1.3.3 | ✅ ⁴¹ | ✅ | ✅ ⁴¹ | — | — ⁴¹ | — ⁴¹ | — | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | — ⁴¹ | ✅ ¹⁶ | — | — | — | — | ✅ | — |
| Elysium (Part A) | 2.5.0 | ✅ ⁴² | ✅ | ✅ ⁴² | — | ◐ ⁹ | ◐ ⁹ | — | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ✅ ¹⁵ | — | — | — | — | ✅ | — |
| Elysium (Part B) | 2.5.0 | ✅ ⁴² | ✅ | ✅ ⁴² | — | ◐ ⁹ | ◐ ⁹ | — | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ✅ ¹⁵ | — | — | — | — | ✅ | — |
| Phoenix Red | 2.0 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹³⁴ | — ¹³⁴ | ✅ ¹⁹ ¹³⁴ | ✅ | ✅ | ✅ | ✅ ¹³⁴ |
| Crystal Advance Redux | 22-11-25 build | ✅ ⁶⁸ | ✅ | ✅ ⁶⁸ | — | — | — | — | ✅ ⁶⁸ | — | — | — | ✅ ¹⁶ | — | — | — | — | — | — |
| Sword and Shield Ultimate Plus | 1.2.1.2 + its 3 patches | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | ✅ | ✅ ³³ | ◐ ³⁶ | — |
| GS Chronicles | 2.7.6 | ✅ | ✅ | ✅ | ✅ | ✅ | ◐ ⁹ ³⁴ | — | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ◐ ⁹ | ✅ ¹⁶ | — | ✅ ¹⁹ | ✅ | ✅ ³³ | — ³⁶ | — |
| Rhythm | 1.4.0, 1.6.0, 1.7.1 | ✅ ⁹³ | ✅ | ✅ ⁴⁴ | — | — | — | — | ✅ ⁹³ | — | ✅ ⁹⁷ | — | ✅ ¹⁶ | — | — | — | — | — ³⁶ | — |
| Oops All Eevees! | 1.3.2 | ✅ ⁹³ | ✅ | ✅ ⁴⁵ | — | — | — | — | ✅ ⁹³ | — | ✅ ⁹⁷ | — | ✅ ¹⁶ | — | — | — | — | — ³⁶ | — |
| Super Dark Worship | 2.0.3 (English) ⁷⁷ | ✅ ⁸⁶ | ✅ | ✅ ⁷⁷ | — | — | — | — | ✅ ⁸⁶ | — | ✅ ⁹⁷ | — | ✅ ¹⁶ | — | — | — | — | ✅ | — |
| Azoth | Beta 32, Beta 33 (English) ⁸¹ ¹²⁵ | ✅ ⁸⁶ | ✅ | ✅ ⁸¹ | ✅ ⁸¹ | — | — | — | ✅ ⁸⁶ | — | ◐ ⁹⁷ | — | ✅ ¹⁶ | — | — | — | — | ✅ | — |
| FireRed & LeafGreen+ | 1.5.1 ⁷⁸ | ✅ ⁸⁸ | ✅ | ✅ ⁷⁸ | ✅ ⁷⁸ | — | — | — | ✅ ⁸⁸ | — | — | — | — ⁷⁸ | — | — | — | — | ✅ | — |
| Azul Agua | Beta 1.4 (multilingual) ¹⁴² | — | ✅ | ✅ ¹⁴² | — ¹⁴² | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| FireRed Reignited | 2.19.5 ¹³⁵ | ✅ ¹³⁵ | ✅ | ✅ | ✅ | ✅ | ✅ | — ¹³⁵ | ✅ | ✅ | ✅ | ✅ | ✅ | — ¹³⁵ | ✅ ¹⁹ | ✅ | ✅ | ✅ | ✅ |
| Pisces | 1.5.4 ⁷⁹ | ✅ ⁸⁷ | ✅ | ✅ ⁷⁹ | ✅ ⁷⁹ | — | — | — | ✅ ⁸⁷ | — | ✅ ⁹⁷ | — | — | — | — | — | — | ✅ | — |
| Platinum Emerald | 0.52.1, 0.54.8 ⁸² ¹²⁴ | ✅ ⁸⁹ ¹²⁴ | ✅ | ✅ ⁸² | ✅ ⁸² | — | ✅ ¹²⁸ | — | ◐ ⁶ | — | ✅ ¹³³ | ✅ ¹²⁸ | — | — | — | — | — | ◐ ³⁶ | — |
| Ceruleum | 1.1.1 (2 builds) | ✅ ⁹² | ✅ ⁴⁶ | ✅ ⁴⁶ | ✅ ⁴⁶ | — | — | — | ◐ ⁶ | — | ✅ ⁹⁷ | — | ✅ ¹⁶ | — | — | — | — | ◐ ³⁶ | — |
| RecordKeepers | 1.2.1 | ✅ ⁹⁴ | — ⁴⁷ | ◐ ⁴⁷ | — ⁴⁷ | — | — | — | ◐ ⁶ | — | ✅ ⁹⁷ | — | — | — | — | — | — | ◐ ³⁶ | — |
| Generation 3 Evolved | 1.0.17, 1.0.22, 1.0.26 | ✅ ⁸⁴ | ✅ ⁶⁶ | ✅ ⁶⁶ | ✅ ⁶⁶ | — | ✅ ¹²¹ | — | ◐ ⁶ | — | ✅ ⁹⁷ | ✅ ¹²¹ | ✅ ¹⁶ | — | — | — | — | ◐ ³⁶ | — |
| Generation 3 Evolved | 1.1.6 ¹¹⁵ | ✅ ¹¹⁵ | ✅ ¹¹⁵ | ✅ ¹¹⁵ | ✅ ¹¹⁵ | — | — | — | ◐ ⁶ | — | — ¹¹⁵ | — | ✅ ¹⁶ | — | — | — | — | ◐ ³⁶ | — |
| Generation 3 Evolved | 1.1.7 ¹²² | ✅ ¹²² | ✅ ¹²² | ✅ ¹²² | ✅ ¹²² | — | ✅ ¹²¹ | — | ◐ ⁶ | — | — ¹²² | ✅ ¹²¹ | ✅ ¹⁶ | — | — | — | — | ◐ ³⁶ | — |
| Generation 3 Evolved | 1.0.0 ⁷⁴ | — | — | — | — | — | — | — | — | — | — | ✅ ⁷⁴ | — | — | — | — | — | — | — |
| Journey | 1.0.3, 1.0.4 ¹⁰² | — ¹⁰² | ✅ ¹⁰² | ✅ ¹⁰² | ✅ ¹⁰² | — | — | — | ✅ ¹⁰² | ✅ ¹⁰² | — ¹⁰² | ✅ ¹⁰² | — | — | — | — | — | — | — |
| Emerald Kaizo | 2.0 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ⁴ ³⁴ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ | ✅ | ✅ | — |
| RiverTeal | 2026-12-07 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ ¹³⁶ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹³⁶ | ✅ ¹⁸ ¹³⁶ | ✅ ¹⁹ ¹³⁶ | ✅ | ✅ | ✅ | ✅ ¹³⁶ |
| Emerald Legacy | 1.1.4 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ³⁴ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | ✅ ¹⁸ | ✅ ¹⁹ | ✅ ³³ | ✅ ³³ | ✅ | — |
| Lazarus | 2.0 | ✅ | ✅ | ✅ | ✅ | — | ✅ ³⁴ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | — | ✅ ³³ | ✅ | — |
| Emerald Seaglass | 3.0 | ✅ | ✅ | ✅ | ✅ | — | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁵ | — | ✅ ¹⁹ | — | — | ✅ | — |
| Too Many Types 2 | 1.5.2 | ✅ | ✅ | ✅ | ✅ | — | ✅ ³⁴ | — | ◐ ⁶ | — | ✅ | — | ✅ ¹⁶ | — | ✅ ¹⁹ | — | — | ✅ | — |
| Glazed | 9.2.0 | ✅ | ✅ | ✅ | ✅ | ✅ | ◐ ⁷ ³⁴ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | ✅ | ✅ ³³ | ✅ | — |
| Emerald Imperium | 1.3.1 | ✅ | ✅ | ✅ | ✅ | — | ✅ ³⁴ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹⁶ | ✅ ¹⁸ | ✅ ¹⁹ | — | ✅ ³³ | ✅ | — |
| Quetzal | English / Spanish Alpha 9 v0 | ◐ ³ | ✅ | ✅ | ✅ | — | ◐ ³⁴ | — | ◐ ⁶ | — | ✅ ¹³³ | ✅ | — | — | — | — | — | — ³⁶ | — |
| Quetzal | English / Spanish Alpha 9 v1 | — | ✅ | ✅ | ✅ | — | ◐ ³⁴ | — | — | — | ✅ ¹³³ | ✅ | — | — | — | — | — | — ³⁶ | — |
| Quetzal | Alpha 9 v1 (DE v0.17) ⁷⁴ | — | — | — | — | — | — | — | — | — | — | ✅ ⁷⁴ | — | — | — | — | — | — | — |
| Quetzal | English / Spanish Alpha 0.8.4 | — | ✅ | ✅ | ✅ | — | — | — | — | — | ✅ ¹³³ | — | — | — | — | — | — | ✅ | — |
| Moemon Quetzal | English / Spanish Alpha 0.8.4 Hotfix | — | ✅ | ✅ | ✅ | — | — | — | — | — | ✅ ¹³³ | — | — | — | — | — | — | ✅ | — |
| Super Mariomon | 1.2.1-1.4.2, 1.5.1, 1.5.2 | ✅ | ✅ | ✅ | ✅ | — | ◐ ³⁴ | — | ✅ | ✅ | ✅ | ◐ | — | — | ✅ ¹⁹ | — | — | ✅ | — |
| Modern Emerald | 3.6 | ✅ ⁸⁵ | ✅ | ✅ | ✅ | ✅ ¹⁰¹ | ✅ ¹⁰¹ | ✅ ¹⁰¹ | ✅ ⁸⁵ | ✅ ¹⁰¹ | ✅ ⁹⁷ | ✅ ¹⁰¹ | ✅ ¹⁰¹ | — | ✅ ¹⁰¹ | ✅ ¹⁰¹ | ✅ ¹⁰¹ | ✅ | ✅ ¹⁰¹ |
| Epsilon Emerald | 1.0.0, 1.0.3, 1.0.4, 1.0.5, 1.0.6 | ✅ ³⁹ | ✅ | ✅ | ✅ | ✅ ³⁹ | ✅ ³⁹ | — | ✅ ³⁹ | — | ✅ ³⁹ | ✅ ³⁹ | — | — | — | — | — | — | — |
| Elite Redux | 2.65.3b, 2.65.4.1b | ✅ | ✅ ¹⁰ | ✅ ¹⁰ | ✅ | — | — | — | ✅ ¹⁰ | ✅ ¹⁰ | ✅ ¹⁰ | — ¹⁰ | n/a ¹⁵ | — | ✅ ¹⁹ | — | — | ✅ | — |
| Elite Redux | 2.65.5.2b | ✅ | ✅ ¹⁰ | ✅ ¹⁰ | ✅ | — | — | — | ✅ ¹⁰ | ✅ ¹⁰ | ✅ ¹⁰ | — ¹⁰ | n/a ¹⁵ | — | — ¹⁹ | — | — | ✅ | — |
| Team Rocket Dragonsden | 1.5 | ✅ ⁹¹ | ✅ | ✅ | ✅ | — | — | — | ◐ ⁶ | — | ✅ ⁹⁷ | — | — | — | ✅ ¹⁹ | — | — | ◐ ³⁶ | — |
| Team Rocket Dragonsden | 2026 3.0.9, 3.1 (Spanish) | ◐ ⁹¹ | ✅ | ✅ | ✅ | — | — | — | ◐ ⁶ ⁹¹ | — | ◐ ⁹⁷ | — | ✅ ¹⁶ | — | — | — | — | ◐ ³⁶ | — |
| Wishes of Tomorrow | 1.2.6 | ✅ ⁹⁰ | ✅ ²¹ | ✅ ²¹ | ✅ ²¹ | — | — | — | ◐ ⁶ | — | ✅ ²¹ | — | ✅ ¹⁵ | — | — | — | — | ◐ ³⁶ | — |
| Wishes of Tomorrow | 1.3.0 | ✅ ¹²⁷ | ✅ ¹²⁷ | ✅ ¹²⁷ | ✅ ¹²⁷ | — | — | — | ◐ ⁶ | — | ✅ ¹²⁷ | — | ✅ ¹⁶ | — | — | — | — | ◐ ³⁶ | — |
| Wishes of Tomorrow | 1.3.2 | ✅ ¹²⁷ | ✅ ¹²⁷ | ✅ ¹²⁷ | ✅ ¹²⁷ | — | — | — | ◐ ⁶ | — | ✅ ¹²⁷ | ✅ ¹²⁷ | ✅ ¹⁶ | — | ✅ ¹²⁷ | — | — | ◐ ³⁶ | — |
| Crestfall | 2.0.0, 2.1.0 ⁷⁴ | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| Petalburg Dynasty | 1.11.1 ⁷⁴ | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| Petalburg Dynasty | 1.9.1 ¹²⁶ | ✅ ¹²⁶ | — | — | — | — | — | — | ✅ ¹²⁶ | — | — | — | — | — | — | — | — | — | — |
| Mercury | DE Beta 28 ⁷⁴ | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| Homestead | 1.0.1 ¹⁰⁵ | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — | — |
| Super Emerald | 1.8 ¹²³ | ✅ ¹²³ | ✅ ¹²³ | ✅ ¹²³ | ✅ ¹²³ | — | ✅ ¹²⁸ | — | ✅ ¹²³ | ◐ ¹²³ | ✅ ¹³³ | ✅ ¹²⁸ | — | — | — | — | — | — | — |
| Light and Shadow | 2.0.4 | ✅ ¹³⁷ | ✅ ¹³⁷ | ✅ ¹³⁷ | ✅ ¹³⁷ | — | ✅ ¹³⁷ | — | ✅ ¹³⁷ | ◐ ¹³⁷ | ✅ ¹³⁷ | ✅ ¹³⁷ | ✅ ¹³⁷ | — | — | — | — | ✅ | — |
| Fire of Sky | 1.0.3 | ✅ ¹³⁸ | ✅ ¹³⁸ | ✅ ¹³⁸ | ✅ ¹³⁸ | — | — ¹³⁸ | — | ✅ ¹³⁸ | ◐ ¹³⁸ | — | ✅ ¹³⁸ | — | — | — | — | — | ✅ | — |
| Wild Indigo | 1.0.2 | ✅ ¹³⁹ | ✅ ¹³⁹ | ✅ ¹³⁹ | ✅ ¹³⁹ | — | — ¹³⁹ | — | ✅ ¹³⁹ | ◐ ¹³⁹ | ✅ ¹³⁹ | ✅ ¹³⁹ | — | — | — | — | — | ✅ | — |
| RougeRogue | 1.0.2 ¹²⁹ | n/a ¹²⁹ | ✅ ¹²⁹ | ✅ ¹²⁹ | ✅ ¹²⁹ | n/a ¹²⁹ | n/a ¹²⁹ | — | n/a ¹²⁹ | n/a | n/a ¹²⁹ | n/a ¹²⁹ | — | — | — | — | — | — | — |
| Dreamstone Mysteries | the one release | ✅ ⁹⁶ | ✅ | ✅ | ✅ | — | ✅ ²² | — | ✅ ²² | ✅ ²² | ✅ ²² | ✅ ²² | — | — | ✅ ²² | — | — | ✅ | — |
| Emerald Ex | 1.0.5 | ✅ ¹¹⁶ | ✅ | ✅ ¹¹⁶ | ✅ ¹¹⁶ | — ¹¹⁶ | ✅ ¹¹⁶ | — | ✅ | ✅ | ✅ ¹¹⁶ | ✅ ¹¹⁶ | ✅ ¹⁵ | — | — ¹¹⁶ | — | — | ✅ | — |
| Monomyth | 1.0, 1.1 | ✅ ²³ | ✅ | ✅ | ✅ | — | ✅ ²³ | — | ✅ ²³ | — | ✅ ²³ | ✅ ²³ | — | — | — | — | — | ✅ | ✅ ⁶³ |
| Monomyth | 1.2 | ✅ ²³ | ✅ | ✅ | ✅ | — | ✅ ²³ | — | ✅ ²³ | — | ✅ ²³ | ✅ ²³ | — | — | — | — | — | ✅ | — ⁶³ |
| Emerald Rogue | 2.2.1-EX | ✅ | — | — | — | — | — | — | ◐ ⁶ | — | — | — | — | — | — | — | — | ✅ | — |
| Emerald Rogue | 2.2.1-Vanilla | ✅ ¹¹⁷ | — | — | — | — | — | — | ◐ ⁶ | — | — | — | — | — | — | — | — | ✅ | — |
| SoulGold | 1.1.4, 1.2 (3 builds), 1.2.1 (2 builds) | ✅ | ✅ | ✅ | ✅ | ◐ ¹⁷ | ✅ ³⁴ | ✅ | ◐ ⁶ | — | ✅ | ✅ | ✅ ¹⁶ | — | ✅ ¹⁹ | — | ✅ ³³ | ✅ | ✅ |
| SoulGold | v1.2 German Alpha 1 ⁷⁴ | — | — | — | — | — | — | — | — | — | — | ✅ ⁷⁴ | — | — | — | — | — | — | — |
| R.O.W.E. | 2.1.9.1 Experimental | ✅ ³ | ✅ | ✅ | ✅ | — | ✅ ³⁴ | — | ✅ | ✅ | ✅ | ✅ | — | — | ✅ ¹⁹ | — | — | ✅ | — |
| Unknown FireRed / Emerald hacks edited in place | any (proven by code) | ◐ ³⁰ | ◐ ³⁰ | ◐ ³⁰ | ◐ ³⁰ | — | — | — | ◐ ³⁰ | ◐ ³⁰ | — | — | — | — | — | — | — | — ³⁶ | — |
| Ghost Grey (blocked ¹¹) | 1.0.1, 1.0.2, 1.0.4 | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ ¹¹ ³⁴ | — | ✅ ¹¹ | ✅ ¹¹ | ✅ ¹¹ | ✅ ¹¹ | — | — | — | ✅ | ✅ ³³ | — ¹¹ | — |
| Recharged Emerald (blocked ¹¹) | 2.2.5, 2.2.8, Rebalanced 2.2.8 | — | ✅ | ✅ | ✅ | ✅ | — | — | — | — | — | — | — | — | ✅ ¹⁹ | ✅ ³³ | ✅ ³³ | ✅ | — |
| Recharged Yellow (blocked ¹¹) | 1.8.0, 1.9.0, 1.9.4, 1.9.7 | ✅ | ✅ | ✅ | ✅ | — | — | ✅ | ✅ | ✅ | ✅ | — | — | — | ✅ ¹⁹ | — | — | ✅ | — |

<!-- end of games -->

1. Yellow's and Crystal's battle controls steer from the cursor they read off the screen (`readGen1BattleInput`,
   `readGen2BattleInput`: the menu's own cursor variables, checked against the filled ▶ on screen), not from addresses
   on a config. Crystal's were run headless with the controls' own timing: a move used, RUN taken; Crystal Clear keeps
   Crystal's menus and their variables at Crystal's addresses, run the same way in both of its versions; so does Prism
   (its words mixed case: Fight / PkMn / Pack / Run), run the same way in a wild battle.
   Polished Crystal has Crystal's battle menus at Crystal's places (Fight / PkMn / Bag / Run, its ▶ is tile 0xF0): reads
   checked on the `polished_crystal_battle*` / `_trainer` fixtures; its menus read every frame, but drop a press in the 3
   frames after a cursor move and in the first frames after the action menu or the move list shows (headless). Run
   through the real controller and readers against the running game, frame by frame (3.2.3, a wild SENTRET from the
   save and LYRA's trainer battle started headless): every move from either menu (one tap from the action menu too) with
   the cursor elsewhere, BAG, RUN (out of the wild battle; refused by the trainer, back on the menu), also with the state
   polled every 16 frames (FF 4x). That run found taps lost to those dropped presses (a FIGHT tap as a turn's menu
   showed did nothing; a DOWN dropped as the move list opened used the wrong move), on Crystal rev 1 too: the Game Boy
   picks now steer on the menu read every frame (`GbPartySwitch.battleMenu`) and press again what was dropped, A
   included. A pick takes 15-31 frames.
   German Crystal (Kristall) has Crystal's menus at its own columns (KMPF / PkMn / BEUTEL / FLUCHT from column 5, the
   TAUSCH / STATUS / ZURÜCK menu at column 10: `Gen2Config.battleMenuLeft` / `switchMenuLeft`): reads checked on the
   `crystal_de_battle*` fixtures, not yet through the controller against the running game.
   Gold / Silver have Crystal's battle menus (their own addresses, `GEN2_GOLD`): reads checked on the `gold_battle*` /
   `silver_battle` fixtures, the controls' timing not run on them. German Gold / Silver (Goldene / Silberne Edition) have
   them at Kristall's columns (`GEN2_GOLD_DE`): reads checked on the `gold_de_battle*` / `silver_de_battle` fixtures.
   French, Italian and Spanish Crystal / Gold / Silver (2026-11-25) have them at their own columns (French 7 / 11, Italian 8 / 12,
   Spanish 7 / 12, the same in Crystal and Gold / Silver of a language): reads checked on each cart's `<cart>_battle` /
   `<cart>_battle_menu` fixtures.
   Red / Blue have Yellow's battle menus and menu variables (at Yellow's addresses, the cursor columns 9 / 15): their
   reads are checked on the `red_battle*` fixtures, the controls' timing wasn't run on them. German Red / Blue have German
   Yellow's columns (KMPF / ITEM 7, PkMn / FLUCHT 12): reads checked on `red_de_battle*` / `blue_de_battle`. French / Italian /
   Spanish Red / Blue have their own (7 / 13, 7 / 14, 9 / 15, read off each cart's menu headless): reads checked on
   `<cart>_battle` / `<cart>_battle_menu` for all six.
   PureRed / PureBlue / PureGreen keep Red's battle menus at Red's places (FIGHT / ITEM column 9, PkMn / RUN 15, the move list at
   (5, 12)): reads checked on the `purered_battle*` / `pureblue_battle` fixtures, the controls' timing not run on them.
2. (No longer used: Spanish FireRed's cursors were checked headless with the other ports, 2026-11-18.)
3. Mapped and checked, but `pending` in `gen_wide_tables.py` (the middle isn't exact yet), so the app doesn't offer
   EXPAND (the field reads use their rows anyway, `PK_FIELD_ONLY_ROMS`): Orange Islands (the top tile row once the walk turns north) and Quetzal (its own engine).
   R.O.W.E. was here until 2026-11-16: its gSprites, read off the symbol table its ROM carries, sat 58 entries past the
   address found in dumps, so the player and an NPC weren't drawn; with it every map frame of the walk (430) and every
   battle frame (978) is exact headless.
4. Kaizo has Emerald's FLY code, but the shortcut crashed its map reload headless (on retail Emerald's save: the
   first flight, or the fourth with the overworld's windows freed first), while its own Fly map flies fine. So no
   classic FLY there (`FieldItemFns.classicFly` false): FLY always goes over the map (the scenic way, ³⁴), which never
   takes that warp, and a town with no way there over the map says so (`FlyResult.NO_ROUTE`).
5. RUN INDOORS doesn't apply: Ruby / Sapphire tell indoor maps by the map's type, which flash, weather and the region
   map read too. TEXT SPEED and AUTO-RUN work.
6. TEXT SPEED and RUN INDOORS work, but AUTO-RUN can't tell a bike from walking there (no player state found; the sprite
   ids it falls back on are Hoenn's / Kanto's), so it may hold B on one. Heart and Soul: its gPlayerAvatar sits 0x30
   before gObjectEvents (found on Hasep, note 76; 2.0.6's build has it there too), which `playerAvatar` now tries, but
   that's not been checked on Heart and Soul's own release, so its row stays.
7. Glazed's first region only (Tunod, in Hoenn's map slots: Emerald's tables fly there); its Johto isn't in the
   table.
8. The Game Boy games' switch drives their own party menus (`GbPartySwitch.kt`: Yellow's HandleMenuInput list, Crystal's
   _2DMenu with its CANCEL row, the SWITCH / STATS / CANCEL menu after a pick, none after a faint) and finds the Pokémon
   by species, OT ID and DVs (no personality in those games). Run headless through the real controller and readers
   against the running game: English Yellow and all four European ones (a switch from PkMn; English and German after
   a faint too, the one already out refused before a press), Crystal rev 1 (from PKMN, from inside its SWITCH menu,
   after a faint), Crystal Clear 2.6.0 and Prism (from the menu and after a faint). Crystal rev 0 / AU and Crystal
   Clear 2.5.11 share that RAM and code; Prism takes a menu press only if it spans two frames, so every switch press
   does. Gold / Silver have Crystal's party menus (CANCEL row, SWITCH menu, none after a faint): their reads are checked
   on the `gold_battle_*` fixtures and the faint's pick by pressing headless (an A on SWITCH took 6 frames after the ▶
   showed), not through the controller; German Gold's the same way on the `gold_de_battle_*` fixtures (A after the faint sent the
   picked Pokemon in). Polished Crystal's party menu is Crystal's (CANCEL row, A after a faint sends the
   slot out) with its SWITCH / SUMMARY / CANCEL a column left (from (11, 12)); like Prism's it reads keys every other frame
   and its SWITCH menu takes A from 3 frames after its ▶ shows: reads checked on the `polished_crystal_battle_*` fixtures,
   and the switch run through the real controller against 3.2.3 (wild and trainer battles): from Bag's cell via PkMn
   (57 frames, the frame held throughout), from the party list already open (35), from its SWITCH / SUMMARY / CANCEL over
   the target or over the one out (40 / 47), after a faint (16, one A, no submenu), the one out and a fainted one refused
   before any press; the SWITCH menu's first A is dropped and pressed again every time. Red / Blue have Yellow's party menu code: their reads (the list, SWITCH / STATS / CANCEL, the pick after a
   faint) are checked on the `red_battle_*` fixtures and by pressing headless (an A on SWITCH takes from 2 frames after
   the menu shows, as Yellow's Delay3 lets it), not through the controller. PureRed / PureBlue / PureGreen have Red's party menus,
   but number BATTLE_PARTY_MENU (the pick after a faint) 1, not 2 (`Gen1Config.battlePartyMenu`): reads checked on the
   `purered_battle_*` fixtures and by pressing headless (A, then A on SWITCH 4 frames later, sent the slot in; A after a
   faint sent the slot out), not through the controller.
9. Should work, not run on this hack yet: it is FireRed rev 0's code edited in place (Rocket Edition, Ash Gray) or a
   CFRU hack (GS Chronicles), and the tables these columns use are FireRed rev 0's / the CFRU hacks', each checked on
   other games.
10. Elite Redux's battle menu is its own: FIGHT / INFO over POKéMON / RUN, valued 0 / 3 over 1 / 2, no BAG, and the moves
    one column of four (`BattleInputController.MenuCells.ELITE_REDUX`). Checked headless on both builds: a written RUN cell
    + A ran, a written move cell + A used that move; the target screen's handler was read in a forced double battle
    (single battles never open it in this game); a trainer battle's FOE TEAM and next foe checked. EXPAND: its own WIDE
    rows on the expansion family (`verify_wide.py`: map 440/440, battle 959/959 exact on both builds). The field reads
    (`fieldinfo`): free / text / battle, the MACH and ACRO BIKE and SURF from gPlayerAvatar. WILD ENCOUNTERS: 0x0203D214
    (2.65.3b) / 0x0203D21C (2.65.4.1b) / 0x0203D234 (2.65.5.2b); 2.65.5.2b (2026-12-10) checked the same way headless: a written
    RUN cell + A ran, a written move cell + A spent that move's PP, the party menu's grid and SHIFT, the field 440/440 exact; its
    SHINY ODDS isn't mapped (the column's tick is the older builds'); off = no battle in 300 steps of Route 101's grass, 100 = one within ~24. No PC
    anywhere: its START menu has its own PC.
11. **Blocked at its developer's request** (`BlockedGames`, by SHA-1 and CRC32; Ghost Grey since 2026-11-12, Recharged Emerald and
    Recharged Yellow since 2026-12-02): it plays as a plain game, the companion shows the reason and its Discord link, and nothing
    below runs. The code is kept, as it was (the save editor and FOLLOWER's sprites from Recharged Yellow still use them). Ghost Grey, checked headless on v1.0.4 and v1.0.1 with its own save (FireRed rev 0's table, `FIELD_ITEMS_PORTS["BPRE0"]`):
    a RAGECANDYBAR through ExecuteTableBasedItemEffect healed the lead 85 -> 93; the PC script opened the PC in its cave;
    after a warp to Pewter City, DRIFBLIM taught FLY, the badge check, SetUpFieldMove_Fly and SetFlyWarpDestination flew it
    to Viridian's Pokémon Center, controls free after; `fieldinfo` read the field free / locked with text (START menu) /
    in battle, and the MACH BIKE (registered, SELECT) as bike 1; WILD ENCOUNTERS (0x020386DC) off = no battle in 80 walks
    of its cave, 100 = one within two.
12. Yellow's EXPAND is `pk_wide_gb.c` (the Game Boy's own rebuild, by ROM CRC like the GBA's; docs/DEVELOPMENT.md's "WIDE on
    the Game Boy"): the field and its text boxes / START menu / SAVE prompt / OPTION, ZOOM and the look-around; battles
    and menu screens get plain bars in the screen's background (white), not a wider scene. Checked headless with `widecheck` on a walk through Vermilion City's Pokémon Center, the city and
    Route 6 and back (zoomed out to 480 x 288): every map frame matched the real one pixel for pixel but the four the game
    wrote a palette in mid-frame (a door's fade, a connection's new colours). Crystal (rev 0, rev 1, Australia: the same
    RAM) has the same, with its own reads: the tileset's palette map for the colours, the object structs and the map's
    objects for the NPCs off screen, its battle transition for the pull-in. Checked on rev 1's save at night: Route 29 into
    New Bark Town (its name sign up), in and out of a house, the START menu, OPTION, SAVE, a wild battle and RUN: every
    map frame exact but those the game wrote VRAM or a palette in mid-frame. Crystal Clear (all four builds) has the same
    over its own tables: palette maps a byte per tile, 256 blocks, its compressed connected maps, its own object sprites.
    Polished Crystal has it on 3.2.3's normal build only (CRC32 `f98367e4`; Keegan's profile, first in the libretro core, now
    the app's too): its own structs and LZ (`pk_wide_gb_polished.inc`, addresses from the release's `.sym` by
    `scripts/gen_polished_wide.py`). Checked headless on the new-game save: a walk round its route and grass, the START menu and OPTION
    (2197 of 2265 map frames exact; the other 68 are a wild battle's wipe, which the camera now pulls in for, as on Crystal).
    German Crystal (Kristall) is English's rebuild but for one ROM address (SpriteMovementData, 0x4276 in bank 1): a walk on
    Route 29 and its grass, 777 map frames, every one exact. German Red / Blue (Rote / Blaue Edition, 2026-11-20) are English
    Red's rebuild with the RAM 5 bytes on from wOnSGB up (`GB_RED_BLUE_DE`): the same walk as English Red's on both carts, 1404
    of 1408 map frames exact, the other four the door's fade English Red also shows. French, Italian and Spanish Red / Blue
    (2026-11-25) share German Red's row (their RAM and EXPAND's tables at German Red's places): the same walk on all six carts, 834
    of 838 map frames exact, the same four as German Red's on the same save.
    German Gold / Silver (Goldene / Silberne Edition, 2026-11-20) are English Gold's row with SpriteMovementData a byte later
    (`GB_GOLD_SILVER_DE`, found by its bytes; every other table and the RAM where English's are): Route 29 from the gold
    fixture's save, the START menu, east and back west through the grass, every map frame exact (Silberne 2836, Goldene 2065
    up to a wild battle) but those the game wrote VRAM or a palette in mid-frame.
    French, Italian and Spanish Crystal / Gold / Silver (2026-11-25) are English's rows with SpriteMovementData where each cart
    has it (bank 1, 0x4272 to 0x4274, found by its bytes): Route 29 from each fixture's save, every map frame exact on all nine
    but those written mid-frame (the unchecked ones were a wild battle's).
    Prism and the other Polished Crystal builds aren't mapped yet (—).
13. FLY, WILD ENCOUNTERS and PC anywhere on Red / Blue (English, German, French, Italian, Spanish), Yellow (all five languages) and Crystal (rev 0, rev 1, Australia)
    are `GbField.kt`, each the game's own way in (pret/pokered's, pokeyellow's and pokecrystal's sources; the European
    Yellows' addresses mapped by scripts/port_gen1.py; each cart's code checked in it first: `GbFieldTest` finds every Gen 1
    cart's own config and no other's). Crystal queues a map script the overworld runs once the player stands free
    (RunMemScript): the PC is the standard PC script, FLY its field move's script after wDefaultSpawnpoint; its encounters
    wait while wWildEncounterCooldown is held at 5. Gen 1's PC is the Pokémon Center PC tile's routine, called from the
    overworld loop through Bankswitch (`pk_gb_field.c`, `MgbaCore.pkGbCallAt`); FLY sets what the town map's A leaves
    (destination, BIT_FLY_WARP / BIT_USED_FLY, Yellow's Pikachu hidden); encounters are the map's wGrassRate / wWaterRate
    held at 0 and put back from its wild data. Checked headless with mgba_dump (`gbpoke`, `gbcallat`): every cart's PC (in
    its own language) opened over the field and backed out of; flights to Pewter (every Gen 1 config, German, French, Italian and Spanish Red / Blue too; Blue on pret's
    pokeblue.gbc) and Cherrygrove landing at their Pokémon Centers; Crystal's Route 29 grass with no battle in 100 steps
    (one within ~15 without), Yellow's Route 1 at a forced rate of 255 meeting one at once; then on the Thor: Crystal's PC
    from PACK, Yellow's FLY to Vermilion from MAP. The European Yellows and Red / Blue have no EXPAND scene, so their PC /
    FLY go by RAM alone (the walk counter, wFontLoaded's text box bit, the joypad and warp flags). FLY's list is the game's
    own (Gen 1: the visited towns in town map order; Crystal: the visited flypoints of the region the Fly map would show).
    German Crystal (Kristall, `GbField.CrystalDe`): English's RAM and scripts, RunMemScript and the Flypoints table moved;
    headless on its own save its PC opened ("CHRIS schaltet den PC ein.") and FLY landed at Rosalia City's Pokémon Center.
    Gold / Silver (USA / Europe, `GbField.Gold` / `.Silver`, 2026-11-18): Crystal's way in at pret/pokegold's addresses (its `symbols`
    branch): PCScript in bank 0x40, wDefaultSpawnpoint in bank 0, the Kanto landmarks from 46, Silver's Fly script 2 bytes before
    Gold's. Headless on the Gold / Silver save in Route 29: the PC opened ("GOLD turned on the PC.") and backed out of, FLY (the badge,
    the move and Cherrygrove's spawn poked in) landed at Cherrygrove's Pokémon Center, 100 steps in the grass with the cooldown held met
    nothing (one without). German Gold / Silver (`GbField.GoldDe` / `.SilverDe`, 2026-11-20): English's RAM, PCScript, Fly scripts and
    cooldown check, RunMemScript 0x1F later (0x7A80) and the Flypoints table 0x31 later (0x5BFD); headless on the German Gold / Silver
    save in Route 29: the PC opened ("GOLD schaltet den PC ein."), FLY (the badge, the move and Cherrygrove's spawn poked in) landed
    at Rosalia City's Pokémon Center, 100 steps in the grass with the cooldown held met nothing (one within ~30 without). French,
    Italian and Spanish Crystal / Gold / Silver (`GbField.CrystalFr` ... `.SilverEs`, 2026-11-25): English's RAM, PCScript and cooldown
    check, RunMemScript, the Fly script and the Flypoints table at each cart's place; headless on each cart's save in Route 29 the PC
    opened in its language ("GOLD allume le PC.", "CHRIS accende il PC.", "GOLD encendió el PC.") and FLY landed at Cherrygrove's
    Pokémon Center, all nine. The Crystal
    hacks: not yet (their ROM / RAM moved).
    PureRed / PureBlue / PureGreen (`GB_FIELD_PURE_RGB`, pureRGB's own source; both carts the same code): Red's ways in at its places -
    the PC routine in bank 0x33, called from 0x03D7 (its loop waits at OverworldLoop's `rst DelayFrame`), the wild data in
    bank 0x2C, the game state in WRAM bank 1 (read and written by bank). Checked headless on the converted Red save: the PC
    opened from Vermilion's Pokémon Center and backed out of, FLY's flags taken from the field (landed in Saffron, then
    walked); the encounter hold is the same bytes Red's is (TryDoWildEncounter reads them as Red does), its put-back
    checked against the cart's data (`GbFieldTest`: ROUTE 21's 25 / 7), not walked in grass.
14. The DS games' features are `app/src/main/cpp/nds/`: EXPAND draws the 3D overworld's margins from the game's own
    polygons (`pk_nds_wide.cpp`; battles carry their background, HP boxes and text box to the edges, tuned on HG/SS);
    the field read, WILD ENCOUNTERS' hold (the map's rates at 0) and the bike / surf bits are `pk_nds_field.cpp`; PC and FLY
    run the game's own functions and scripts from its main loop (`pk_nds_call.cpp`, the hook and scripts from
    `scripts/gen_nds_stub.py`). Addresses from pret/pokeplatinum's and pokeheartgold's `.xMAP`s (both build the retail
    ROMs byte for byte), checked headless with `native-capture/nds_dump` (`fieldinfo`, `action`, `wildoff`, `widecheck`).
    No battle input yet: SMART FF's battle wait reads HG/SS's battle controller, but nothing presses the game's menus.
    Black (Gen 5, no decomp): every address from headless captures of the player's save (docs/DEVELOPMENT.md's "Black");
    the field read goes by the GameSystem's running proc (its overlay: field, battle or an app), field map and event,
    the bike bit by the GameData's move form (surf not checked: no surfer in the save), WILD ENCOUNTERS zeroes the zone's
    seven rates in its loaded encounter table (80 steps in Route 1's grass, no battle; back on, one within a few), SMART
    FF's battle wait reads the player's battle adapter (3 = choosing). EXPAND as on Gen 4 (`widecheck` on the Gear
    Station platform: as many far pixels in the overlap as HeartGold's field, ~20 a frame, all on the outer rows; Route 1
    ~10). Its battles are all 3D (sky, ground, platforms, the Pokemon), so their margins are the overworld's - the 3D past
    the screen, the text box's band carried - not HG/SS's battle carry, which streaked its HP boxes (`pk_nds_battle_3d`;
    a cave battle from the player's Thor save, start to a move, software and GPU at 3x). PC and
    FLY take the GameSystem's field event check's place for one frame (it runs only while no event does) and start the
    game's own events: the Pokémon Center PC's script (10090), and FLY the party menu's way (its field-skill check of the
    place, then the skill's event to the town's zone); traced with nds_dump's `watch`, checked headless (the PC's boxes
    opened and closed, FLY to all 15 open towns, refused indoors, an in-game save after each loaded again).
    White (IRAO rev 0) is Black's code with its overlays and statics 0x20 higher (the ARM9's low code where Black's is):
    each address found again through the code that uses it in both carts, then checked headless on Black's save, which
    White loads (`fieldinfo` on the field, a text box and a wild battle with its command 3; the PC's boxes; FLY refused
    on the platform, then to Accumula Town and to White Forest, White's own town; WILD ENCOUNTERS' hold on Route 1).
    Black's Russian fan translation keeps a retail Black's header, so it runs as Black and its row is Black's; only its
    text differs: Latin-1 codes standing for Cyrillic letters, mapped back once the cart is known as it
    (`Gen5Text.isRussianBlack`, by its species list; no Russian cart was at hand to hash).
    Black 2 (IREO rev 0) is a new build of the same engine: every static moved (the field map is overlay 36, the battle
    167), each found again through the code that uses it in Black and Black 2 (the PC's script event, FLY's skill calls
    and the event check matched by their code with the BLs masked; the PC's script is still 10090); White 2 (IRDO) is
    Black 2's code 0x40 higher. Checked headless on the player's saves: `fieldinfo` on the field, the X menu, the party
    screen and a wild battle on Humilau City's water (command 3 at FIGHT), the bike and SURF, the PC's boxes, FLY to
    Humilau City and Virbank City, WILD ENCOUNTERS' hold on the water (no battle in 80 steps, one soon after it's back on).
15. REUSABLE TMS patches the branch where the game uses a TM up after it teaches a move (`if (item < ITEM_HM01)
    RemoveBagItem`), found in the ROM by its code (`ReusableTms.find`): the FireRed engine has three (after the TM case's
    animation, after forgetting a move, Task_LearnedMove), Emerald and Ruby / Sapphire one; every one must call the same
    function and there must be as many as the engine has. A hack laid over retail's code that edited those spots did it to
    keep its TMs (2026-12-22, `ReusableTms.keptInPlace`): the compare against the item before TM01, the call blanked, or a
    jump to CFRU's IsTMHMReusable that says yes to every TM; such a game reads ON, greyed. Taught headless into a free
    slot and over a forgotten move, the pocket's bytes compared: Ash Gray (over a move), Let's Go Pikachu (both) and
    Odyssey (over a move) kept the TM. Elysium edited all but the free slot's spot (5 -> 4 there, kept over a move), so
    that one spot is its patch. `ReusableTmsTest` checks each retail build's sites call the RemoveBagItem of its field-item table. Played headless
    with mgba_dump's `rompatch` on real saves, a TM taught and the move checked, each with the TM kept (and, on FireRed
    rev 0 / 1, Emerald, Emerald Legacy, Ruby and Celia, used up with the same steps unpatched): FireRed rev 1 (into a free
    slot and over a forgotten move), FireRed rev 0, LeafGreen rev 1, German FireRed, Orange Islands, Rocket Edition and
    Ultra Violet (FireRed's save, over a forgotten move), Emerald, Kaizo, German and Japanese Emerald (Emerald's save),
    Emerald Legacy, Ruby and Celia (their own saves, a TM given by AddBagItem or an `additem` script); `romcheck` read the
    file's bytes through the overlay and the swap. The other languages and revisions share those sites' code (the test).
    n/a: Elite Redux keeps no counts at all. **The hacks on pokeemerald-expansion** (2026-12-02, `ReusableTms.readNewer`,
    any ROM with the engine's RHHEXP block from 1.6 on) keep the rule as data: the party menu removes a taught TM
    `if (!GetItemImportance(item))`, so each TM's record in gItemsInfo gets the byte its HMs have (importance 1), one
    byte a TM and no code touched. The table comes from the Game Freak header, the record's size from the first four
    items' names (Balls), the TMs and HMs from their names (two capitals and a number, any language), the byte from
    what the HMs, the TMs and the Balls hold there. Played headless on real saves with a TM given by an `additem`
    script and taught from the bag, with and without the bytes changed: Wishes of Tomorrow (pointer names, 0x10 ->
    0x11: gone from the bag without, still there and usable again with) and Emerald Seaglass (the older record with
    the name inside, 0x00 -> 0x01: the same). Heart and Soul and Heart and Soul Legends are found the same way (0x18 ->
    0x19), not replayed. A TM that stays this way can't be sold either, as an HM can't.
16. Built into the game: its own TMs never run out, so there's nothing to patch and the row shows ON, greyed
    (`ReusableTms.BUILT_IN`). Radical Red, Unbound and SoulGold checked headless on their saves (a TM taught, unpatched,
    stayed in the TM Case / bag: SoulGold v1.1.4 and v1.2's third build, the others share its code); Prism and Polished
    Crystal keep a bit per TM, no count. Origin HeartGold checked headless on a new game (TM01 taught from the bag, still
    there with its count of 1); it runs as HEARTGOLD, so `ReusableTms.builtIn` checks its flag too. A hack on
    pokeemerald-expansion built with reusable TMs is told by its data (note 15's byte: every TM already holds the HMs'
    value, `ReusableTms.alreadyReusable`): Lazarus, Emerald Imperium, Too Many Types 2, Generation 3 Evolved, Ceruleum
    and Team Rocket 2026, read from their ROMs, not replayed (SoulGold reads the same and was).
17. SoulGold: the Repels only (USE on the bag, the QUICK MENU's REPEL), its own item ids 114..116 and its expansion
    Repel rules (a Lure's bit 15 in VAR_REPEL_STEP_COUNT, VAR_LAST_REPEL_LURE_USED 0x40BD), every build
    (`scripts/find_field_items_soulgold.py`); checked headless on v1.2 with a player's save (GitHub #242: the bag 5 -> 4,
    the steps 100). Its QUICK MENU BIKE / ROD go through its SELECT wheel (`KeyItems.selectWheel`): no USE / GIVE / TAKE
    for other items (its renumbered items and gItemsInfo aren't mapped).
18. PLAYER LOOK dresses the player as another game's hero (Red / Leaf, Emerald's Brendan / May or Ruby / Sapphire's,
    whichever games the player has), their graphics taken from the player's own ROM of that game and patched into this one
    in memory (`PlayerLook.kt`, the blocks through `pk_cheats_block`). Every graphic is found by fingerprint
    (`scripts/gen_player_look_sigs.py`: all FireRed / LeafGreen / Ruby / Sapphire / Emerald carts, every language and
    revision, hold the whole set), so it needs no per-ROM table. Offered on retail carts and on the hacks in
    `PlayerLook.HACKS` (Emerald Kaizo, Emerald Legacy, Emerald Imperium, Ultra Violet: retail's hero graphics and the tables
    pointing at them, each played dressed up); another hack may load its hero's pictures or palettes its own way. Played
    headless with mgba_dump's `romblocks` on the English saves (FireRed rev 1, Emerald, Ruby and Sapphire rev 1, each hack's
    own save or retail's): walking, running, the bikes, surfing and the field move, the trainer card, a battle's throw, the
    look put on and taken off mid-game, `romcheck` reading the file's bytes through the overlay and the swap, and FireRed's
    patch refused by Emerald (the CRCs). The shared palette slot's colours (surf blob, shadows, warp arrows) are kept
    (`LOOK_SHARED_COLOURS`). Ruby / Sapphire give the front and back picture palettes one tag, so the back one is told
    apart by where it sits (24 bytes past the hero's back picture entry); their reflections are one flat colour, so a
    Ruby / Sapphire hero worn elsewhere gets a reflection palette made from their own (`PlayerLook.reflect`). Super
    Mariomon kept May, but the only save to play it with is Mario's: not offered. Heart and Soul's Gold and Kris are
    worn by the others (`LookEngine.HEART_AND_SOUL`: Emerald's sheets frame for frame, the front picture smol-compressed,
    found at a ROM pointer's target), played headless in Emerald, FireRed and Sapphire (on mid-game there); Heart and Soul
    itself isn't dressed up (its row stays —). RIVAL LOOK dresses the other gender's hero as the look's counterpart in the same patch: in Emerald
    and Ruby / Sapphire that's the rival (same sheets, palette tag and trainer picture), checked headless in all three.
    TEXT LOOK (same group, same patch) swaps FireRed's and Emerald's dialogue box and font (`TextLook.kt`): the box on every
    Western FireRed / LeafGreen / Emerald (Emerald's frame code found by its bytes: not Imperium), the font between English ones.
    A Pokémon as the look (the follower sprites of Heart and Soul, R.O.W.E., Recharged Yellow or Seaglass) works on the same games, checked in Emerald, FireRed, Ruby,
    Sapphire. DAY AND NIGHT (same group) works on every GBA game but Unbound, Heart and Soul and Elite Redux: no table, so no column.
19. SHINY ODDS rewrites a new wild foe in gEnemyParty (the player's OT ID: CreateWildMon and the scripted legendaries;
    trainers' never match) on the frames between its creation and the battle (nothing once gMain.inBattle is set), once
    its record reads the same two frames running (a frame can end mid-CreateMon: on the RP6 every new foe did): a
    personality shiny for the player's ID keeping the nature, the low byte (gender, ability bit), UNOWN's letter and
    WURMPLE's branch, the substructs reordered and encrypted again (`Gen3BoxMon.withPersonality`). Starters and gifts
    (`ShinyOdds.GiftWatch`, retail carts only: `targetFor(gifts = retailRom)`): ScriptGiveMon puts them straight into
    gPlayerParty, so the party is watched too and a new record rolled the same way - one whose personality + OT ID was
    never seen this session (party, foes, the daycare's two at SaveBlock1 0x2F80 / 0x3030 / 0x2F9C on the Western carts,
    the PC re-read every 5 s), the player's OT, no EVs, met at its level (an egg at 0), out of a battle, alone, and either
    turned up with the field up (gMain.callback2 = the learned field's) or after the party was seen empty on the field
    (Emerald's starter screen); a state load or turning it on looks at everything again. Checked by
    `scripts/verify_shiny_gifts.py` (headless `givemon`, then a battle led by the gift, with and without the rewrite): English
    FireRed rev 0 / 1, LeafGreen rev 1, Ruby rev 1 and Emerald, and with `--languages` all 37 other carts (2026-11-30: every
    Japanese / German / French / Italian / Spanish FireRed, LeafGreen, Ruby, Sapphire and Emerald, all passed).
    By the Poller's retail
    hash only (`knownShinyTarget`; English FireRed / Emerald the Poller's own, the other 45 retail versions
    `ShinyOdds.RETAIL_SHA1S`): hacks on retail's RAM keep other box formats (CFRU's plaintext). Every retail version was
    checked by `scripts/verify_shiny.py` (headless: a scripted wild battle with and without the rewrite, the foe found
    where the config says, gBattleMons' foe shiny, the frames differing, the shiny icon palette). FireRed / LeafGreen's
    gEnemyParty sits right before gPlayerParty where a config doesn't name it; Ruby / Sapphire's gSaveBlock2 is static.
    Hacks: by hash (`ShinyOdds.HACK_SHINY_BELOW`), each passed the same check, its own shiny rule measured by `--probe`
    (foes at chosen shiny values, the colours the game loaded: Glazed, Unbound, Amethyst 1.4.1 and the expansion hacks 16,
    Imperium 36 on the save checked, SoulGold 256, Odyssey 255, the rest 8; Recharged Emerald / Yellow and Lazarus tint
    by personality, so 8 / 16 there). Unbound and Amethyst on a walked encounter (CFRU's scripted setwildbattle makes an
    empty foe; Unbound warped into map 3.69's grass, found from the layouts' metatile behaviours), Imperium too (no
    ScriptContext_SetupScript). The box formats (`ShinyOdds.targetFor`, from the config's `PartyMonLayout`): CFRU's,
    SoulGold's and Quetzal's plaintext boxes get the personality written alone (`PLAINTEXT_SHA1S`, or a stride other
    than 100); Team Rocket's egg flags sit a byte early; Elite Redux (+0x14 bit 26) and R.O.W.E. (+0x28 bit 15) keep
    shininess as a bit of their own, found by toggling bits headless: the bit is set, the personality left be, and the
    battle's SHINY marks come from the matching gEnemyParty record (their battlers carry no copy). Expansion and the
    own-engine hacks use National Dex ids (`NATIONAL_SHA1S`: WURMPLE 265). SoulGold's battlers keep personality / otId
    at +0x50 / +0x88. Not yet: Ghost Grey (draws no shinies), Celia (not tried since its battlers read right),
    Quetzal (it colours its Pokémon by personality: several plain ones drew a blue variant, and shiny value 0 drew
    plain with one low half and the shiny colours with another, so its rule is its own), Heart and Soul (no
    gEnemyParty), Emerald Rogue. RetroAchievements
    pause while it's raised. Gen 1 has no shinies (n/a); Gen 2's are DVs (note 55). The same
    retail check (`NativeConfig.shinyBelow`) gives the battle's SHINY marks and shiny icons on PARTY, the summary, the HUD
    and battle: the shared-palette icon recoloured through the species' normal / shiny battle palettes
    (`shinyIconPalette`; gMonShinyPaletteTable 0xDC0 past gMonPaletteTable, every entry's tag checked).
20. SHINY ODDS on Orange Islands: the build with a save on this machine (8bac897d...) only; the other one isn't checked.
21. Wishes of Tomorrow (pokeemerald-expansion 1.15.3, `NATIVE_WISHES`), checked headless on its new-game save: the five
    controller handlers read live (the target screen's in a double battle), RIGHT / DOWN walked the action cursor 0 -> 1
    -> 2, a written move cell + A spent that move's PP, and the switch (Emerald's list at its own gPartyMenu) went
    written POKéMON cell + A, DOWN, A, SHIFT: party slot 1 out (`wishes_battle`'s README). `WildEncounters.find` finds its
    switch (0x0203788C, where an expansion 1.15.3 build's sits plus the 0xAC every global around it moved), which the field
    read rolls since EXPAND's row (note 90): pacing its snowy route's grass headless met nothing in 60 paces with it OFF and
    a battle within two with it NORMAL. Its JOKAIM TOWN MAP is
    on the MAP tab (rebuilt from the ROM), but with no field item functions mapped there is no FLY button on it yet.
22. Dreamstone Mysteries (2026-12-01, read off its ROM against Lazarus's verified tables; on a Thor: EXPAND, AUTO-RUN, RUN
    INDOORS, WILD ENCOUNTERS, PC and SHINY ODDS worked, FLY and the bike not tried yet). EXPAND and the field reads: a full
    EX row in `pk_wide_games.h` (note 96: exact headless), mapped a second time from the ROM and the fixtures
    (`gen_wide_tables.py`'s comment has how each address was found: the camera from FieldUpdateBgTilemapScroll, PAN_OFF
    -4), which agreed with note 96's row address for address and added the far-off people's tables and TRANSITION_PTR. Its controls lock is sLockFieldControls 0x030015C0 (Lock / Unlock /
    ArePlayerFieldControlsLocked at 0x081EAC88 / 94 / A0; free on every field fixture, set in the scripted battles); special
    flag 0x4005, which ScriptContext_SetupScript sets beside it, is FLAG_SAFE_FOLLOWER_MOVEMENT, not the lock. Its map-name
    sign is expansion's Black / White style (a band across the top and one across the bottom): `textUp` doesn't count BG0
    only in those bands as a text box in this game (`bannerSign`, by CRC: it stopped AUTO-RUN while it showed). Known
    leftover: walking out of a door, EXPAND's camera still pulls in and back out (the sign's see-through bands change
    registers line by line, which reads as a screen effect while the controls are locked). A battle's transition is told by
    sTransitionData (0x02000928, `TRANSITION_PTR`), so EXPAND treats it as the start of a battle, as on FireRed: without
    it, the Poke Balls of its transition were drawn in the margins where the GBA frame's edge is. gPlayerAvatar is 0x28 before
    gObjectEvents (0x02001814, probed for this game only: pk_wide.c's `playerAvatar`), so bike / surf read. WILD ENCOUNTERS
    rolls its switch (0x02037F88). PC anywhere and FLY: `FIELD_ITEMS_DREAMSTONE` (FieldItems.kt's comment has every
    address: special 71, FLAG_BADGE06_GET 0x86C, its Cormoria towns from section 0xD5), no bag `USE` / `GIVE` / `TAKE`, no
    FREE FLIGHT. SHINY ODDS / SHINY ALERT: its own 1 in 256 (`HACK_SHINY_BELOW` 256, GetBoxMonData's IS_SHINY), on
    National Dex ids. `DreamstoneDecodeTest` checks the code CRCs against the ROM, the lock / avatar bytes and EXPAND's RAM
    addresses in the fixtures.
    WILD ENCOUNTERS was also checked headless: set, 160 steps in ROUTE 1's grass met nothing; left alone, a PIDOVE came, and
    60 paces with it OFF met nothing, NORMAL a battle within a few.
23. Monomyth (its own pokeemerald build, game code MONE, `NATIVE_MONOMYTH`), checked headless on the user's save: the five
    controller handlers read live, a written POKéMON cell + A opened its party grid (DOWN slot 0 -> 2, SHIFT sent slot 2 in),
    a written move cell + A used that move (its PP 19 -> 18). EXPAND and field reads: its own WIDE family
    (`PK_WIDE_FAMILY_MM`: 16-bit camera offsets, 80 sprites, inBattle 0x17 before gMain's callback1), checked with
    verify_wide.py (map 440/440, battle 814/814 exact) and walks in CATSEAR CITY, Routes 1 and 3 and under snow, ash and
    sandstorm (all exact); under rain 25 of 440 frames show raindrops a frame late. Far-off
    characters and item balls are drawn since 2026-12-20 (its sheets are packed like its party icons: `pk_wide_packed.inc`),
    pictured in a house and two towns, all three builds still exact.
    sLockFieldControls 0x0203BF67 (1 under a scripted lockall, 0 after); gPlayerAvatar isn't after gObjectEvents, so no bike / surf. PC
    anywhere: special 57 through its ScriptContext_SetupScript (`FIELD_ITEMS_MONOMYTH`, PC only), opened and closed
    headless. WILD ENCOUNTERS: its StandardWildEncounter (1.0 0x080B3F58, 1.1 0x080B41EC, 1.2 0x080B4414) has no switch
    byte to hold (`WildEncounters.find` passes over a look-alike function there); it first calls a gate of its own that
    answers 1 = no encounter while bit 3 of SaveBlock1 + 0x19E7 is clear (a save bit, so never held from RAM). That gate
    (1.0 0x080B3EF0, 1.1 0x080B4184, 1.2 0x080B43AC) is also Sweet Scent's first call, so the app patches
    StandardWildEncounter itself to `movs r0, #0; bx lr` while OFF (`wildGate` in each config, `WildEncounters.Gate`, a
    game-option patch; its first 20 bytes are the same in all three builds, checked against each ROM by
    `WildEncountersTest`). Walked headless on all three (the v1.0 save, warped to ROUTE 1's grass, mgba_dump `rompatch`):
    patched, 363 steps and no battle; unpatched, a wild battle within 72. REUSABLE TMS doesn't know its game code.
    FLY (2026-12-18, all three builds, `FLY_MONOMYTH*` on `FIELD_ITEMS_MONOMYTH*`): Emerald's way (CB_ExitFlyMap's heal warp
    + ReturnToFieldFromFlyMapSelect, `HealWarp`, sMapHealLocations 0x08A17084 on v1.0), each function found in its code. It
    has no FlagGet: its flags are read from SaveBlock1 + 0x18C4 (`FlyFns.flagsPtr`, badge 6 = flag 0x88C). Its party menu
    offers Fly by a bit, not by the move: GetMonData(mon, 89) bit 4 (its field-move table at 0x08AB1B2C names the bit;
    `moveBitField` / `moveBit`), which the app reads the same way. Checked headless on the user's save in each build (the bit
    set with SetMonData, the game's own party menu then offering Fly): flown to Chamomile Town, the cut-in, controls free,
    an in-game save and a reboot from it there. Its bag USE / GIVE / TAKE stay off: its items are its own ids and the
    medicine routines weren't mapped.
    v1.1 (`NATIVE_MONOMYTH_V1_1`, game code BPEE) is the same game rebuilt: v1.0's RAM and save, so every row is v1.0's. Run
    on that save headless: the five handlers read live at their new addresses, the POKéMON switch (DOWN slot 0 -> 2, SHIFT
    sent slot 2 in), a written move cell + A (its PP 19 -> 18), BAG, the PC opened and closed (`FIELD_ITEMS_MONOMYTH_V1_1`),
    verify_wide.py (map 440/440, battle 1064/1064 exact). `ReusableTms.find` does read BPEE there, and finds no site.
    v1.2 (`NATIVE_MONOMYTH_V1_2`, BPEE, released 2026-11-15) is v1.1 rebuilt with a word added before gMapHeader: the map, the
    player's objects, the bag, the field lock and gPartyMenu sit 4 bytes later, the battle globals don't. v1.0's save loads in
    it; the same checks headless (the handlers, the switch, a move's PP 19 -> 18, BAG, the PC through `FIELD_ITEMS_MONOMYTH_V1_2`,
    verify_wide.py map 440/440, battle 1079/1079 exact). Its tables are v1.0's but LIFTOFF's power (150, `moveDataMonomythV1_2`).
    GUIDE > HERE on v1.2 also lists each area's item balls, hidden items and gifts, ticked by their flags, and WHERE IS is
    built from them (`GuideId.MONOMYTH_V1_2`, from the ROM by `scripts/gen_guide_areas_monomyth.py`: docs/DEVELOPMENT.md);
    v1.0 and v1.1 keep HERE's wild Pokémon only. The 3DS build lists them too.

23. Retail FireRed / Emerald run through Universal Pokémon Randomizer ZX 4.6.1 (`RandomizedRetail.kt`, docs/DEVELOPMENT.md's
    "Randomized ROMs"): retail's code and RAM, so retail's row. EXPAND and the field reads look it up by retail's CRC
    (`WideScreen.tablesCrc`): `wideon 22 <retail CRC>` + `widecheck` + `widestats` walking on a seed of each with every
    option on gave 636 of 637 frames exact, as retail does on the same script; a scripted wild and trainer battle with
    `layers 0x18` + `widecheck all` had exactly as many inexact frames as retail (its transitions). One-press picks: a
    written move cell + A spent that move's PP on rev 1 and Emerald (`firered_randomized_battle` /
    `emerald_randomized_battle`'s READMEs). The field item, FLY and PC functions' code CRCs, WILD ENCOUNTERS' switch and
    REUSABLE TMS' sites are retail's in every randomized ROM (`RandomizedRetailTest`); they weren't used headless.
24. HeartGold / SoulSilver's battle is touch-screen panels, so a pick on the top screen's buttons (`DsBattleMenu`, the D-pad or a tap) is
    the stylus on the game's own button (`NdsBattleTaps`: FIGHT, then the move's card once the move panel is reported drawn;
    BAG / POKéMON / RUN), from the
    battle state `readGen4BattleInput` reads (BattleContext's command + battler 0's selection step, BattleSystem.battleInput's
    drawn panel; docs/DEVELOPMENT.md's "DS LAYOUT"). Checked headless on the player's save in a scripted wild battle: each
    tap at those places, a move tapped from 7 frames after FIGHT on. BAG and POKéMON open the game's own screens (the
    touch screen floats in on one screen); there's no switch of our own. On two screens the bag, and the party where the
    companion has no switch, take the companion's place while open, and the companion's BACK taps their return arrow
    (`NdsBattleTaps.HEARTGOLD`, headless on HeartGold and Origin HeartGold).
25. German HeartGold / SoulSilver rev 0 (`IPKD` / `IPGD`): the USA carts' code and layouts with their globals moved, the
    battle read through the German `sFieldSysPtr` / `gOverlayTemplate_Battle` (`GEN4_HEARTGOLD_DE`), so the buttons should
    work as note 24's, but no German battle has been checked yet. Their touch-screen moments are followed since 2026-11-07
    (`pk_nds_field.cpp`'s TOUCH_RULES: the USA apps with their overlays 0x20 lower, found by `scripts/port_nds_fns.py` and
    each opened headless: the X menu, the party, the options, the Pokédex).
26. Platinum's battle panels are HeartGold's ancestors: the same touch rects (`battle_subscreen.c`), the same selection steps
    and BattleSystem.battleSubscreen at 0x19C with its first font OAM at 0x4D0, so note 24's taps and reads work as they are
    (`GEN4_PLATINUM_US`'s `offBattleInput`). Checked headless on a new game given two Pokémon and a wild battle through its
    own script commands (GivePokemon, StartWildBattle): FIGHT, a move tapped from 6 frames after FIGHT on, BAG, POKéMON.
    The strip is drawn in Platinum's look (`DsLook.PLATINUM`).
    Screens a Gen 4 battle opens over its own touch screen (GitHub #490, HeartGold and Platinum headless): the party (also the
    one a fainted Pokémon forces, outside the command selection, which read as nothing), the bag, the move to forget for a
    new one and the naming screen after a catch all take BattleInput's block, whose first word is the BattleSystem only while
    the battle's own touch screen is up. Anything else there floats the touch screen in (`battleTouch`).
    Double battles (GitHub #663, Renegade Platinum headless in a two-trainer battle, 2026-11-14): BattleContext's first
    four bytes are each battler's selection step, and once battler 0 has chosen (14) the player's second, battler 2, has
    its own (1 its commands, 3 / 4 its moves); the read follows it while BattleSystem.battleType (the word before the
    BattleContext pointer) has BATTLE_TYPE_DOUBLES. Which foe to hit (steps 5 / 6) has no panel text (BattleInput +0x4D0
    NULL) and no BATTLE BUTTONS of ours, so it floats the touch screen in. Before, both Pokemon's target choices floated
    nothing (the player brought them up with L2). A single battle reads as it did. HeartGold's double battles weren't run.
    Picked on the companion (2026-12-17, HeartGold and Origin HeartGold headless in a wild double battle): steps 5 / 6 read
    as the target screen (`BATTLE_INPUT_TARGET_SELECT`; Origin: its moves panel with id 5 at +0x580), the asking Pokemon's
    move from BattleContext +0x30B4 (Origin: the panel's entry at +0x534, 12 bytes a Pokemon, the move from bit 8), and
    the boxes the game lights from the cart's move range (+8 of each `/a/0/1/1` / `pl_waza_tbl.narc` record; Origin: byte
    20 of `new_move_data`, the newer games' numbering), every kind checked against the boxes the game lit on both Pokemon's
    turns (`Gen4TargetsTest`). The boxes sit at (64, 39) / (192, 39) over (64, 118) / (192, 118), the foes' second battler
    top left, CANCEL at (128, 175); a box tapped 6+ frames after the move landed, the first frames dropped it
    (`NdsBattleTaps.selectTarget`). Platinum's are the same: checked headless in a double battle against the Twins (trainer
    15, started by a field script with two Pokemon given): the boxes, a box tapped, the second's CANCEL, Growl's two foes.
    The companion's POKéMON in HeartGold's double battles (2026-12-20, a device's German HeartGold): both Pokemon's party
    screens go by battler 0's partyOrder, the two out first (places 0 and 1: `gen4SwitchSlot` picks from 2 on), and
    BattleContext +0x21A0 is the party index each battler makes way for this turn (a byte a battler, 6 none), which the
    second can't pick (`gen4SwitchPick`, `takenMons`). A battle with a partner (link, multi, AI: `gen4DoublePlayed`) and
    Platinum keep the game's own party screen, and so does iOS (`IosDsBattleInput.canSwitch`). Played on an AYN Thor (two screens), a trainer flagged as a double battle in
    a ROM copy: a switch for either Pokemon, the first's pick refused for the second; one's faint and both in one turn (the
    party the game opens then is its own, once for each place). Played with an AI partner too
    (type 0x4B, a script edited to start it): only the player's own Pokemon is asked, the targets and the partner's fainted
    one stand right, and the party is the game's, from the menu and after a faint. Not played: a link battle, SoulSilver.
    The companion's party takes HP, status and level from the battle's own party (BattleSystem.parties[0], +0x68 on
    HeartGold: `gen4BattleParty`): the save's keeps them from before the battle (a fainted Pokemon read full HP).
    The new game's naming screen (the player's, the rival's) comes before any FieldSystem, so nothing the field read follows
    runs; it's known by engine A's DISPCNT, 0x00013710, the naming app's in both games and in a battle too
    (`pk_nds_field_screen_touch`, only while the read has nothing else: the title, the menu and Rowan's speech never show it).
    HeartGold / SoulSilver's script menus on the touch screen (2026-11-14, a player's report: PC anywhere's DEPOSIT / WITHDRAW
    never came up on one screen): scrcmd's MenuExec (the PC's list, a move tutor's) draws its list on the touch screen while
    the field's own touch screen task (a SysTask at FieldSystem +0xD8: its data's first byte 3 while a script holds the touch
    screen) has a sub task in state 7 / 8 (its data's first word; 1 for a text box). That floats it in like the X menu
    (`pk_nds_field.cpp`'s `fieldScriptMenu`). Struct offsets only: checked headless with the PC job on the player's save in
    US, Europe rev 10, German, French, Spanish, Italian and Japanese HeartGold, US, German and Japanese SoulSilver and Origin
    HeartGold (its own save), each 1 / 8 / 1 at the text, the menu and the boxes. Korean wasn't (the save doesn't load
    there). The yes / no prompt (scrcmd's YesNo) is drawn on the top screen (the main engine's BG3) and needs nothing, but a
    field move's (Cut's "Would you like to cut it?", Rock Smash's...: TouchscreenMenuHide + GetMenuChoice) is on the touch
    screen, the same sub task in states 3 / 4 / 5 (set up, waiting for a tap, the button pressed; ov27's state table at
    0x0225D4D4), so those float it in too (2026-12-05, a Discord report: Cut's YES / NO never came up). A menu's picked
    button (state 9, 12 frames) keeps it up through the press, as YES / NO's 5 does. The field touch task's other modes
    (its data's first byte; the second its phase, 1 = up): a Poke Mart's list (2) and the bank's number pad (5) are touch
    screen only, so they float it in at phase 1 (2026-12-06: both reached headless on the player's US HeartGold save with
    their own script commands, MartBuy and BankTransaction, through nds_dump; the touch screen gone as each closed); SAVE
    (1) runs inside the X menu's task, already covered; the Dowsing Machine (4), the Union Room's (7) and mode 6 stay up
    while the player walks and never float it in. The older multichoice (SCRIPTENV_MENU_WINDOW's) wasn't reached.
27. Black / White's battle panels (no decomp: headless in White's Route 1 wild battle on the player's save, frame by frame):
    client 0 -> btlv_core (+0x54) -> btlv_scd (+0x180) -> btlv_input (+0xB0); the panel's kind at input +0x58 (1 the
    commands, 2 the moves, 4 a prompt), its slide task at input +0x08 (a tap lands only once it's NULL: the moves 10 frames
    after +0x58 says 2, the commands 12 after CANCEL), scd +0x60 a panel up, scd +0x98 the bag (2) / party (3) it opened
    while the adapter's command is 3; command 5 is a fainted Pokémon's party, 7 a prompt, 4 "Will you switch your Pokémon?" after a foe faints (its prompt, then on SWITCH POKéMON its party with the panel at 0 and no opened screen: Black 2 headless on the player's state, 2026-11-09) (`readGen5BattleInput`,
    `pk_nds_field.cpp`'s `gen5BattleTouch`). Their buttons are elsewhere (`NdsBattleTaps.GEN5`), each tap checked. The strip
    is drawn in their look, the round panel made a 2 x 2 (`DsLook.UNOVA`, the user's call). Black 2 / White 2 (2026-11-02): the
    same, with btlv_scd at core +0x1C4, btlv_input at scd +0xBC and the opened screen at scd +0xA4 (headless in Black 2's wild
    battle: every button, each move card, the way back; the move panel's 3-frame gap too). White 2's battle wasn't reached
    headless: its structs are Black 2's, its chain from its own GameSystem. Their look is `DsLook.UNOVA2`.
    Double and triple battles (GitHub #833, Black headless on the player's save, 2026-11-16: the Super Single Train's battle
    with BATTLE_SETUP_PARAM's rule poked to 1 / 2 before it began): the target choice is panel 3, which read as nothing
    (the player brought it up with L2); it floats the touch screen in now, for each Pokémon's turn. Any rule but 0 (single)
    reads as a double (`Gen5Reader`), so a triple's (its SHIFT button) and a rotation's own panels float in instead of
    BATTLE BUTTONS' strip; a rotation battle wasn't run. Black 2's are the same (below).
    Picked on the companion (2026-12-20, Black 2's wild battle and Black's Super Single Train battle made doubles headless:
    the rule poked to 1 and, in the wild one, the foe copied into a second slot while the battle's proc had no work yet):
    panel 3, slid in, reads as `BATTLE_INPUT_TARGET_SELECT` in a plain double (`gen5PlainDouble`: not a triple, a rotation or a
    tag battle, whose partners are clients 2 and 3 with parties of their own - those stay the game's, `unmappedDouble`). BATTLE shows
    a tag battle's partner and second foe from there (2026-12-28, Boundless Black 2 headless: a wild double with the setup's parties
    +0x2C / +0x30 filled in and byte +0x22, the multi mode, at 2 or 3 before the proc has work). The
    boxes are at (63, 45) / (191, 45) over (63, 92) / (191, 92), the foes' second battler top left, the arrow at (230, 175);
    they take a tap from the frame the screen is ready. The aimed move is in the client's command word a Pokemon (bits
    7-22; target in 4-6, 3 the left foe): client +0x124 in Black / White, +0x12C in their sequels, the second's 4 bytes on.
    Who a move hits is byte 20 of its `/a/0/2/1` record, Origin HeartGold's numbering: all 14 kinds lit what
    `gen5TargetBoxes` says on both Pokemon's turns (`Gen5TargetsTest`); Counter's lights the user alone, not all four.
    A fifth move at a level-up (GitHub #916 / #1077, Black headless on the player's save with a PC CHARMELEON led out one
    EXP point short of Lv 17, Route 1, 2026-11-18): FORGET / KEEP OLD MOVES! is panel 4 under command 8, and after FORGET the
    moves are a screen of their own with the panel at 0 and btlv_input's resource pointer (+0x48) cleared until a move is
    picked; it floats in right after that prompt, held over the 20 frames between them (`gen5ForgetAsked`, up to 48 field
    reads: on KEEP OLD MOVES / give up it stays that long into the next message). Black 2's wasn't reached headless (its
    btlv_input is read with Black's offsets, so the rule is the same there).
    The way back from a battle (Black headless, 2026-11-18): about 5 frames of a closing overlay (92), then the field's
    overlay 21 with no field map for ~95 frames while it loads. Both read as an app, so the touch screen floated in empty,
    loading dots and all, after every battle (a player's report); they're the battle closing now (`gen5SinceBattle`: no
    MENU / TOUCH until the field map is back, other overlays only for the first 16 reads), and the X menu right after
    floats in as before.
    A new game's intro (Black 2 / White 2 headless, 2026-11-19): there's no GameSystem yet, so nothing was read and the name
    entry's keyboard never came up on one screen (a player's report). The running app's overlay is a static word there
    (0x02141910, White 2 0x02141950; `PkNdsGen5Touch.introOverlay`): 31 on the player's and the rival's name entry, 21
    through the rest, 0 from the field on, so 31 floats the touch screen in. Black / White's word isn't mapped (their
    intros aren't laid out the same).
28. Let's Go Pikachu / Eevee (FireRed rev 0 edited in place; all four builds share rev 0's RAM, code and tables for these),
    checked headless on Let's Go Pikachu with its new game's save (the `lets_go` fixtures' READMEs): EXPAND by `verify_wide.py`
    on all four (map 440/440, battle 895/895 exact); a written action cell 2 + A opened the party menu and a written move
    cell 1 + A used TAIL WHIP; its party menu is a two-column grid (`runningLetsGo`: DOWN 0 -> 2 -> 4, RIGHT 0 -> 1), A and
    SHIFT on slot 3 sent SNOM in; rev 0's field-item table (`FIELD_ITEMS_PORTS["BPRE0"]`, its CRCs on all four): a POTION
    through ExecuteTableBasedItemEffect healed PIKACHU 10 -> 30, the PC script opened the PC in the player's room; with
    FLY taught by SetMonData and badge 3 / VIRIDIAN's map flag set, outside in PALLET TOWN, SetUpFieldMove_Fly, the map
    type and SetFlyWarpDestination flew to Viridian's Pokémon Center, controls free after; `fieldinfo` read the field.
    Bike / surf: rev 0's gPlayerAvatar, not ridden here. WILD ENCOUNTERS: rev 0's switch is found (0x020386DC), but this
    game's wild Pokémon walk in the grass and battle when touched, which the switch doesn't stop; not walked. No REUSABLE
    TMS sites (none of FireRed's three kept).
29. Origin HeartGold (`IPKJ` rev 0, a Japanese HeartGold's header: `OriginHeartGold.matches` checks SaveData_Get's pool
    word at cart 0x2B73C, so only this build reads): HeartGold's code rebuilt over the Japanese game, every global moved,
    found through the US code that uses it (`pk_nds_field.cpp`'s `ORIGIN_HEARTGOLD`, `pk_nds_call.cpp`'s `ORIGIN_HEARTGOLD`).
    PC anywhere and FLY ran headless through its own script engine and flight task (landed in Pallet Town); WILD ENCOUNTERS'
    cart rates come from its map headers and encounter archive (`NdsArt.readOrigin`). Its battle engine is its own (a
    manager at 0x02255BAC, no BattleSystem): the BATTLE tab reads its battle objects (`Gen4ManagedBattle`). Its commands and
    moves sit where HeartGold's do, so BATTLE BUTTONS press them with HeartGold's taps (`NdsBattleTaps.HEARTGOLD`): its battle
    UI's input handler is set while it waits (+0x238 -> +0x10) and another UI object (+0x234) runs the waiting panel's
    handler at +0x57C (0x02202445 the commands, 0x02202F4D the moves, 0x02202955 the bag, 0x0220270D the party;
    `readManagedBattleInput`, `battleTouch`), checked headless in a wild and a trainer battle. Not the panel's id at
    +0x580: the bag and the party share one, and on the way back to the commands after a turn it still reads the moves'
    for a few frames while the commands' handler runs. The bag, the party and any other panel float the game's touch
    screen in (DS LAYOUT), and SMART FF slows down while it waits. No POKéMON switch (its party panel isn't HeartGold's). EXPAND and STEADY music work as HeartGold's (widecheck's overlap as US HeartGold's).
30. A FireRed (rev 0 / 1) or Emerald hack nothing knows by its hash, made by editing retail in place: `RetailEngine.kt`
    proves from its code that it kept retail's engine (every RAM global these features use is loaded by retail's code,
    unchanged, from a pool word still holding retail's address; docs/DEVELOPMENT.md's "Retail engine"). Proven, it gets
    retail's battle cursors and gPartyMenu while BEST EFFORT reads it as retail FireRed / Emerald (battle buttons need
    BEST EFFORT's config, so they come with it), and EXPAND / the field reads get a row rebuilt from retail's with the ROM
    tables the hack repointed followed to where they are now; a table of the far-off people that can't be followed is
    dropped (those people aren't drawn), any other one refuses EXPAND. A rebuild of the game (expansion, gcc builds,
    Recharged, Legacy, a QoL rebuild of FireRed) fails at once. Checked: every hand-made row of an in-place hack rebuilt
    (`RetailEngineTest`), and headless on a QoL build of Emerald (no row of its own): map 440 / 440 and battle 1124 / 1124
    frames exact, the field read on, the action cursor walked by RIGHT and RUN written + A ending the battle.
    Field items, FLY, PC and WILD ENCOUNTERS go by their own code checks, as before.

31. The DS language ports (`gamedata/nds/ports.toml`, 2026-11-07): Spanish / Italian / Japanese / Korean HeartGold and SoulSilver
    and Europe's rev 10 (the USA carts' code under the same game code, a revision of its own), German / Spanish / Italian / Japanese
    / Korean Black and White, Black 2 / White 2 in French, German, Spanish, Italian, Korean and Japanese (rev 1), and Platinum in
    Spanish, German, USA rev 0 and Europe's rev 10 (the last two rev 1's code byte for byte). Each is its USA cart's tables with its own globals (`scripts/gen_nds_ports.py`
    writes `pk_nds_ports_gen.h` and `NdsPortsGen.kt`), found by `scripts/port_nds_fns.py` and run headless next to its USA cart on
    the USA save with the same script: the field, the X menu, EXPAND's `widecheck`, FLY's checks and the PC equal, and on
    HeartGold / SoulSilver the party, options and Pokédex pages (their touch moments) and a wild battle's command menu too.
    Europe's rev 10 carts are the US ones' code whole (the ARM9 and every overlay byte for byte, the wild data too) and so is US
    Platinum rev 0 but for one overlay (94) no helper is in, so every helper of the US cart's runs on them (`DsBag.SAME_CODE_BUILDS`,
    pk_nds_field.cpp's `usSet`, 2026-12-19: EXP SHARE, LEVEL CAP, ALWAYS CATCH, EASY FISHING, LOW HP BEEP, FIELD POISON, QUICK
    HATCH, WILD PIN, the built-in cheats): each patch put in and taken out over each cart's own code, the field's two in the
    running European SoulSilver. The ◐ for WILD PIN is these builds; the other languages don't have it.
    Korean HeartGold / SoulSilver took the USA save with its footer's magic word changed (0x20070903 for 0x20060623; the
    checksums don't cover it); Japanese HeartGold / SoulSilver's X menu, options and Pokédex functions were read off the running
    game (the tool leaves them UNRESOLVED). Then every one flew and fought headless: Black / White from the
    platform (its zone record given FLY's bit) to Accumula Town and Black 2 / White 2 from Humilau City, then onto Route 1's grass
    into a wild battle, its command menu read (adapter command 3) as on the USA carts; HeartGold / SoulSilver from Goldenrod to
    Pallet Town, landing on the USA cart's picture. Not yet: a check on a device.
    Spanish Platinum (rev 0, 2026-11-09) is the first Platinum port (`base = "platinum"`: the USA rev 1 tables, callSet 300 + n):
    the French cart's functions at the same addresses, its globals and field overlays 0x20 higher. No Platinum save exists here,
    so a new game was played headless in it (its own intro): the field read and PC anywhere checked on it, EXPAND drawn in the
    player's room. FLY (no badge or flyer that early) wasn't tried. The "5216" Japanese Black is No-Intro's cart with 512 bytes
    of overlay 12 changed; on the USA save it ran screen for screen as the No-Intro cart (title, CONTINUE, the field, PC).
    German Platinum (rev 0, 2026-11-18): the same functions again, its globals and field overlays 0x40 below the French cart's.
    A new game played headless in the USA cart loads in it: beside the USA cart with one script, the field bits, PC anywhere,
    FLY's checks (no flyer: refused as on the USA cart), the X menu and EXPAND in the player's room came out the same.
    Italian Platinum (rev 0, 2026-12-25): the French cart's functions, its globals and field overlays 0x80 below. On a new game
    saved in the USA cart, beside it with one script: the X menu, options, party and bag pages, the PC, a flight to a town,
    `widecheck`, a wild battle's panels and a fight to its end; Route 203's grass with WILD ENCOUNTERS off (none) and back on
    (a battle), NO HMS NEEDED's two hooks in and out, and QUICK HATCH through the hatch scene.

32. Renegade Platinum (Drayano's, 1.3.0) is US Platinum rev 1 edited in place: the same header (`CPUE` rev 1) and RAM,
    its ARM9 retail's but one word (the shiny odds), so the native side runs it as Platinum (`pk_nds_field.cpp` /
    `pk_nds_call.cpp` go by the header). The app tells it apart by a word of battle overlay 16 that points at its moved
    type chart (`RenegadePlatinum.matches`: cart 0x221060) and reads its types, moves, chart, TMs, icon palettes and the
    maps' wild rates from the cart (`NdsArt.readRenegade`). Checked headless on a save made in it: PC anywhere opened
    the storage system; FLY's job flew to Sandgem Town (its check refused for the missing badge, as the game would);
    EXPAND outdoors in Twinleaf Town, with `widecheck`'s overlap differences the same as retail Platinum's on the same
    save and warp; a wild battle's input state read and FIGHT pressed through the touch screen. Bike / surf (not ridden)
    and WILD ENCOUNTERS (not walked) are retail Platinum's code, untried here. Its Classic patch and v1.2.0 (2026-11-09) pass
    the same check: v1.2.0's ARM9 and every place read are v1.3.0's byte for byte (overlay 16 one data byte apart), its own
    species, moves, trainers and encounters in 12 data files the reader takes through the file system (`RenegadePlatinumTest`).
    v1.3.0's other add-on patches (2026-11-15): ShinyRate_1_4096 / _1_8192 change one byte of the shiny check (cart 0x79E50),
    SpeedUpPatch 21 bytes of the ARM9 (text, the HP / EXP bars, the 30 fps cap) and overlay 16; none is read or called by the
    app, `matches` and the tables hold, and the Speed Up build boots and plays headless. The patches stack: a combination
    reads the same, titled by its file name.
    The helpers its table has no column for (EXP SHARE, NO HMS NEEDED, TRADE EVOS, the bag's USE / GIVE / TAKE) are on
    since 2026-12-02: `DsRetailCode` proves from the file that each one's code is US Platinum's (every build above: all
    five helpers), and headless on v1.3.0 EXP SHARE's three patch sites went in on FULL EXP and out on SPLIT in a wild
    battle, NO HMS NEEDED's two hooks in and out on the field.
33. TMs from the bag and FLASH on the hacks edited into retail's code: FireRed rev 0's tables (`tmFnsFor` /
    `flashFnsFor` by kind, `FIRERED_REV0_HACKS`) and Emerald's (Glazed, Kaizo), each checked by
    `scripts/verify_tm_flash.py` on the hack's own save (the TM screen opened and backed out of, the field back after;
    FLASH in the first dark map of the hack's map table). FLASH's badge is the party menu's own rule, read from the ROM
    (`flashBadgeRule`): retail's on Ghost Grey, Let's Go, Odyssey, Ultra Violet; none on Gaia and Orange Islands (they
    patched the check out); the CFRU hacks (Unbound, Radical Red, GS Chronicles, Sword and Shield, Amethyst) jump to a rule
    of their own (a badge number per field move, then FlagGet), which the companion calls as their party menu does
    (`FlashFns.badgeFn`, found through the hook, whose two ways on must be retail's own): Unbound asks no badge for FLASH,
    Radical Red and GS Chronicles the first, Sword and Shield's always says yes. Gaia, Orange Islands, Odyssey, Let's Go and Glazed have no dark map in their tables, so
    FLASH shows dimmed ("It isn't dark here"); it was run on a map counted as a cave. Rocket Edition and Ash Gray: FLASH off,
    their player sprites never finish the field move's pose (the cut-in waits with the controls locked; their own party
    menu's FLASH row is blank). Amethyst: no TM screen, CleanupOverworldWindowsAndTilemaps restarted the game there (FLASH works). CFRU's
    TMs past 58 (item ids past 346) aren't offered. The rebuilds have records of their own: Emerald Legacy's from its source
    built byte for byte (`TM_EMERALD_LEGACY` / `FLASH_EMERALD_LEGACY`: its system flags at 0x8C0, FLASH's badge 0x8C8,
    lit flag 0x8E8), Recharged Emerald's three builds' found through the game's own code by
    `scripts/find_tm_flash_recharged_emerald.py` (`tmCandidatesFor` / `flashCandidatesFor`: the code CRCs pick the build;
    its MON_DATA ids 9 past vanilla's). HM05 was taught through each one's screens headless and FLASH run (Legacy in a dark
    cave; Recharged on a map counted as one, no warp known there). FLASH alone on the gcc-built Emerald hacks FLY knows (Lazarus, Emerald
    Imperium, Heart and Soul, SoulGold's five builds: their bag has no USE, so no TM screen), found by
    `scripts/find_flash_expansion.py` (`FLASH_LAZARUS` ... `FLASH_SOULGOLD_V1_2_1`, SoulGold's by `flashCandidatesFor`):
    SetUpFieldMove_Flash from the expansion's gFieldMoveInfo entry for the move, or the 0x888 function; its own flags
    (Heart and Soul lit 0x865, badge 0x880; SoulGold 0x9B4 / 0x993 and its cave byte at +0x16, `FlashFns.caveOff`), the
    badge from isUnlocked or the party menu (Lazarus's switch asks badge 3, 0x869). Each lit a dark cave of its own map
    table headless.

34. FREE FLIGHT and the scenic FLY (`Flight.kt`, `ScenicFly.kt`, `shared/src/commonMain/cpp/pk_flight.c`; `FieldItemFns.flight`,
    `FLIGHT_FIRERED_REV1` from pret's pokefirered built as firered_rev1): TAKE OFF / LAND on the MAP tab, the QUICK MENU and
    the FREE FLIGHT hotkey, and FLY STYLE > SCENIC. Retail FireRed rev 1 and Emerald (`FLIGHT_EMERALD`, from pret's
    pokeemerald symbols; its rider a sprite of its own, the player's surfing graphics as its FLY seats them). Emerald was
    flown headless on the user's save from Route 114: free flight both ways, B down on the nearest ground, a state saved in
    the air loading back flying with its rider, and the scenic route to Fallarbor Town (its sign, the landing in front of
    the Pokemon Center). FireRed was flown headless with mgba_dump's
    `flighton` / `flight` / `flightroute` on the user's save: over Route 20's mountain and sea into Cinnabar Island, B landing
    on the nearest sand, a state saved in the air loading back flying, and ScenicFly's route from Route 20 to Fuchsia City
    (Route 19's and Fuchsia's map signs, the landing in front of its Pokemon Center). Saffron City has no map connection
    (its gatehouses are warps), nor have the Sevii Islands to Kanto: FLY's classic way there.
    Since 2026-11-10 also FireRed rev 0, LeafGreen rev 0 / 1 and Ruby / Sapphire rev 1 / 2 (`FLIGHT_FIRERED_REV0`,
    `FLIGHT_LEAFGREEN_REV0` / `_REV1`, `FLIGHT_RUBY` / `FLIGHT_SAPPHIRE`: pret's symbols; Ruby / Sapphire ride as Emerald,
    with the covering ground effects turned off for the hidden player and their own gSpriteCoordOffsetY), the randomized
    retail builds (retail's code: retail's records, EXPAND by retail's CRC), and three hacks on retail code, each flown headless
    on its save (free flight, then scenic routes with EXPAND on, every frame's margins matched): Radical Red and Unbound
    (`FLIGHT_RADICAL_RED` / `FLIGHT_UNBOUND`: FireRed rev 0's addresses, CFRU's hooked DestroySprite / PlaySE CRCs, the bird's
    palette from the loader CFRU's CreateFlyBirdSprite hook calls - `birdPalette` / `birdPaletteTag`; Unbound's gMapGroups
    XORed, `mapGroupsXor`, and its FLY's fly spots as the landing places, from Frozen Heights to Dehara and over Borrius'
    mainland to ten towns, the French build too) and Glazed (`FLIGHT_GLAZED`: Emerald's, its own map group sizes; seven Tunod
    towns from its save's map). `flightAllowed` lets a game in by kind: retail FireRed / Emerald by the Poller's retail hash
    (randomized included), the three hacks by their own hash.
    Then every language: German, French, Italian, Spanish and Japanese FireRed, LeafGreen, Emerald, Ruby and Sapphire (40
    carts), the English records mapped by `scripts/port_field_items.py`'s port_flight (the bird template through
    gFieldEffectObjectTemplatePointers; MapGridGetCollisionAt placed at English's distance from MapGridGetElevationAt and
    checked, since their first 32 bytes are the same), each flown headless: its save booted, free flight and a scenic route
    with EXPAND matched every frame, and the mapped gSaveBlock1Ptr reading the right map. The hacks on FireRed rev 0's code
    (`FLIGHT_ULTRA_VIOLET`, `_ORANGE_ISLANDS`, `_GHOST_GREY`, `_LETS_GO`, `_ODYSSEY`, `_GAIA`, `_AMETHYST(_V141)`,
    `_SWORD_SHIELD`, `_GS_CHRONICLES`: rev 0's record with their own map groups, heal locations and DestroySprite CRCs) and
    Emerald Legacy (`FLIGHT_EMERALD_LEGACY`, Emerald's mapped by code into its rebuild), each flown headless on its save the
    same way. Ghost Grey blanked its bird's graphics: the flight carries the player in the air balloon there, drawn in the
    game's greys (any vehicle in a game whose player palette is grey is). Orange Islands has no EXPAND, Odyssey's save town
    joins no other map (free flight only from there). Rocket Edition and Ash Gray came later (below).
    The pokeemerald-expansion hacks with FLY (`FLIGHT_IMPERIUM`, `_LAZARUS`, `_HEART_AND_SOUL`, `_SOULGOLD` and its four v1.2
    builds): mapped from expansion 1.13's build by masked code and by shape (CreateSprite from CreateFlyBirdSprite's 0xFF /
    0xB4 / 1 call, the palette loader after it taking the player's gender - `birdPaletteTag` 0xFFFF; ObjectEvent.spriteId at
    +0x23, `objSpriteId`), Heart and Soul's and SoulGold's grid reads checked by calling them on known tiles (a mapped entry
    two instructions past the start read tile 0,0 everywhere), the field's callback2 live; SoulGold's v1.2 builds from v1.1.4
    by masked code and the matched functions' pool words. Lazarus, Heart and Soul and SoulGold have no rider graphics: the
    player's own sprite sits on the bird. Their following Pokemon goes at take-off and comes back once down
    (RemoveFollowingPokemon / UpdateFollowingPokemon, the calls round their return-to-field code's FieldCallback_UseFly check:
    `followerRemove` / `followerUpdate`; left on the ground it was lost on the next map). Heart and Soul keeps the position at
    SaveBlock1 +4 (`saveBlock1PosOff`) and nulls gMapGroups' groups past 30; SoulGold's metatile ids are 11 bits, its
    undefined square 0x7FF (`mapGridUndefined`), its DestroySprite the inUse-less body gcc split off, its heal table 80 rows.
    Each flown headless on its save: free flight, two scenic routes with EXPAND matched every frame, the follower walking
    again after a landing. ScenicFly drops a town whose landing tile lies where two of the game's maps overlap in the layout
    (a loop of connections that doesn't close: Heart and Soul's Violet side), and crosses a map edge only where the game's
    first connection that way is the map the layout shows there.
    Then Emerald Kaizo (`FLIGHT_EMERALD_KAIZO`: Emerald's record under its own name, flown on retail's save booted in it; its
    FLY is the scenic one alone, note 4), Rocket Edition (`FLIGHT_ROCKET_EDITION`: rev 0's with its hooked DestroySprite's
    CRC) and Ash Gray (`FLIGHT_ASH_GRAY`, both builds: its own gMapGroups, bigger lists, which is why rev 0's read no world
    there). Rocket Edition had reset to its copyright screen on most long flights: the flight's fast movements start the
    "go faster / fastest" step animations, which the player's own table doesn't have (FireRed's has 13), so the hidden
    sprite's animation read EWRAM as commands and in time jumped through a bad pointer (traced headless instruction by
    instruction into AnimateSprite). Retail had harmless bytes there. The player is now inanimate while up
    (ObjectEvent.inanimate: no step animation starts), cleared on landing, in every game. Every route of both flown
    headless, EXPAND matched every frame.
    Then FLY itself and the flight for Emerald Seaglass (Lazarus's build of the expansion: Lazarus's whole verified table ported
    by masked code, callers' BLs and pool words; PC anywhere came with it) and Too Many Types 2 (expansion 1.12.3, its code
    unlike a plain build of the tag: each function matched by its instruction sequence against 1.12.3's build, then checked by
    calls on known tiles, pool words and neighbours; FLY only). Both: Emerald's FLY rules (TMT2 adds map section 0x49 to heal
    location 21), seated on the bird, flown headless on their saves, every route landing, the game's own FLY too.
    Then R.O.W.E. and Super Mariomon (1.5.1 / 1.5.2; ◐: its 1.2.x / 1.3 / 1.4.2 builds, the other RAM layout, aren't mapped), both
    pokeemerald forks: retail Emerald's verified table ported by masked code, callers and pool words (R.O.W.E.'s RAM landing on
    its ROM's own symbol table). Both load the bird's palette before CreateSprite (index 0x1A; `birdPaletteTag` bit 16 keeps
    the slot CreateSprite gives). R.O.W.E.'s CB_ExitFlyMap is a switch over map sections, decoded into `HealWarp.special`
    (Kanto and Sevii past retail's 50 rows; FLAG_BADGE01_GET 0xCD7); Mariomon's has its own 168-row table and four special
    towns, no gender case, and GetMonData two numbers past vanilla's. FLY, PC anywhere and the flight; flown headless.
    Then Quetzal Alpha 9.0 / 9v1, English and Spanish (◐: Hoenn's towns; its other regions' FLY has handlers of its own): agbcc
    pokeemerald grown into its own engine, so retail's table ported the same way. Its gate is the game's own: the party menu
    checks the current region's badge for a field move through its own function (asked with MOVE_FLY, 19), used as FLY's flag check;
    its objects keep the sprite id at +0x23 (24 slots, 16-bit graphics ids); 9v1 creates the bird through a field-effect
    helper of its own (template from that helper's table). Emerald Rogue: no FLY at all - its party menu refuses FLY, Dig,
    Teleport and Secret Power always (party_menu.c's CursorCb_FieldMove), so no flight either.
    **Water** (2026-12-07; English FireRed / LeafGreen rev 0 / 1, Emerald, Ruby / Sapphire rev 0 / 1 / 2, Royal Sapphire): a take-off from the surf blob, and a landing on still water when the game would let the
    player surf there (the fifth badge, FlagGet, and the game's own PartyHasMonWithSurf, which NO HMS NEEDED patches).
    B (and LAND) lands on the tile under the shadow's centre (two tiles south of the player at full height) when it can be
    landed on, ground winning a tie with water; shallow water (MB_SHALLOW_WATER 0x17) is on every record's `landOk` as ground. Both ends are the game's
    own SetPlayerAvatarTransitionFlags (SURFING puts the blob under the player; ON_FOOT before the take-off, the blob's sprite
    kept in the bird's data[7] and destroyed) and its MUS_SURF / map music calls. Its functions are a CRC list of their own
    (`surfCrcs`, `flightSurfMatches`): a mismatch turns water off, never the flight. Played headless on Royal Sapphire's save in
    Slateport: B over the harbour landing straight down on the blob (avatar flags 0x28, surf music, the player moving on
    the water), a take-off from there and a landing on ground (on foot, the map's music back), and with the badge cleared
    (FlagClear 0x80B) B over the same tile landing on the nearest shore; B from full height landing two tiles south, under
    the shadow; and on Route 109's beach B over its shallow water (0x17) landing in it on foot. Then each of the others headless, from the
    tile the shadow covered to the water, surfing (avatar 0x28, the game's own MUS_SURF header), and up again on foot: Sapphire
    rev 0 / 2 and Ruby rev 0 / 1 / 2 on Royal Sapphire's save (it loads in each; the music checked as gSongTable's entry 365), Emerald on emerald_coop_newgame.txt's new game (Route 103),
    FireRed / LeafGreen rev 0 and rev 1 on a new game warped to Pallet Town by the game's own `warp` (its pond), each with the
    fifth badge set by FlagSet and Surf put on the lead by SetMonData. Ruby rev 1 has rev 2's addresses, Sapphire rev 1 rev 2's;
    rev 0 of both is a port (`port_field_items.py` maps the routines by code, `surfCrcs` from the cart, 0x20 under rev 1's).
    Off: the other languages until `port_field_items.py` is rerun with their carts (their entries copy the English records,
    whose CRCs fail there), and every hack but Royal Sapphire (`surfCrcs = []` on the records that inherit
    one: never played there, Emerald Kaizo included).
35. Blaze Black 2 Redux and Volt White 2 Redux (Drayano and AphexCubed's, 1.4.1, and their Classic, EVless and Classic
    EVless patches) are US / Europe Black 2 and White 2 edited in place: the same headers (`IREO` / `IRDO` rev 0), RAM and
    save, and the field code the native side calls, so it runs them as Black 2 / White 2. The app tells them apart by
    battle overlay 167's load address in the overlay table (`Black2Redux.matches`: cart 0xA02E4 holds 0x02199740 /
    0x02199780 where retail's holds 0x021998C0 / 0x02199900: they moved it to put an 18 x 18 type chart with Fairy at its start)
    and reads their types, moves, categories, chart, TMs, icon palettes, item icons and the zones' wild rates from the cart
    (`NdsArt.readRedux`; Fairy is Gen 5's 17, the app's 9). Checked headless on the player's retail Black 2 and White 2 saves,
    which load in them: PC anywhere opened the storage system; FLY's job flew to Nuvema Town; EXPAND on Humilau City's
    beach, `widecheck`'s overlap differences the same as retail Black 2's on the same walk; a wild battle on its water
    (the command menu's input state read, FIGHT pressed through the touch screen); WILD ENCOUNTERS OFF: no battle in 120 steps of surfing, where one came within 16
    with it on. All eight builds pass the same check and read their own species records (`Black2ReduxTest`).

    The helpers without a column are on since 2026-12-02 where `DsRetailCode` proves their code from the file: EXP SHARE,
    NO HMS NEEDED and TRADE EVOS (the battle overlay grew at its front and loads 0x180 lower, its code where retail's is:
    34 halfwords differ, the type count and the chart's pointer). The bag's USE stays off: Gen 5's goes by the app's list
    of the retail items' effects. Headless on Blaze Black 2 Redux: NO HMS NEEDED's hooks in and out, the game's own party
    move check answering through them; EXP SHARE's payout not replayed (no wild battle came up).
36. AREA maps (`AreaMap.kt`; docs/DEVELOPMENT.md's "AREA maps"): a cave's or a building's own map with its floors, and a town's or a route's own map outdoors (one floor, no label;
    `AreaMap.OUTDOOR_AREAS` turns that off), on the MAP tab and the HUD's minimap. Every building has one, a Pokémon Center,
    a mart or a house too: under SETTINGS > MAP OPENS ON's AUTO a floor bigger than the screen opens on it, a room of a
    screen or less on the region map, or on its AREA map while an item ball or hidden item in it is still there
    (`AreaMarkers.anyLeft`). With SETTINGS > MAP ITEMS on (off by default: `AreaMapChoice.items`, `Prefs.mapItems`), item
    balls and hidden items sit on it as
    markers (`AreaMarkers.kt`, read from each map's events; tap one for its name), greyed once the save's flag for it is set;
    with it off there are no markers, no minimap dots and no names, and a small room doesn't open on its items;
    the ROM's row carries `itemBallScript`, `hiddenFlagBase`, `hiddenIdWide` and `groundBalls` (written by `gen_area_maps.py --markers`; the last one for
    Wishes of Tomorrow 1.3.2, whose Walnut Woods and Munen Village paint their balls into the map, picked up through a sign's script),
    and `AreaMarkersRomTest` checks retail FireRed, LeafGreen and Emerald against the guide's HERE rows. Every GBA ROM in `gamedata/gen3/area_maps.toml`, by CRC32, written by `scripts/gen_area_maps.py
    --scan` (gMapGroups from EXPAND's rows or a scan of the ROM, the rest read from it) and drawn by `AreaMapTest` for every
    ROM on this machine. Monomyth LZ77-packs its indoor maps' grids (unpacked by their header); Heart and Soul mixes
    Emerald-style layouts (MapLayout +0x18 = 0: 512 tiles / 512 metatiles / 6 palettes) with FireRed-style ones (640 / 640 /
    7: the row's `alt*`). ◐: Sword and Shield Ultimate Plus draws a few magenta specks where the game loads its own palettes
    at run time; Wishes of Tomorrow's maps draw, but haven't been looked at in the game, nor have (2026-12-03, once their
    EXPAND rows gave the scan their numbers; each row's drawing looked at) Ceruleum's, RecordKeepers', Generation 3 Evolved's,
    Heart and Soul Legends', Platinum Emerald's and both Team Rocket Dragonsden's: Pisces and RecordKeepers have triple-layer
    metatiles (24 bytes: Pisces' maps came out scrambled until then), Team Rocket's are triple-layer over 640 primaries, and
    Dragonsden's group lists sit 2 bytes past a word (`group_lists` takes that). Not yet: GS Chronicles and Quetzal
    Alpha 9 (where their secondary tiles start isn't clear: their tilesets are their own), the
    hacks proven only by their code (no row: they'd need retail's, checked), and the other Game Boy games and the DS games (other engines).
    Gold, Silver and Crystal in every language (2026-11-27) by `Gen2AreaMap.kt` instead, straight from the cart: MapGroupPointers
    (0x25:4000, Gold / Silver 0x25:40ED), the Tilesets table found in its bank (0x13 / 0x05: 15-byte records), the palette maps'
    bank (0x13 / 0x02), the colours from wBGPals1 (WRAM bank 5); an area is the maps joined by warps with the same landmark that
    aren't a town or route, floors numbered in the maps' order, sizes and screen in steps (10 x 9). `Gen2AreaMapTest` draws them
    and checks every cart on this machine gives the same areas and pictures.
    Red, Blue and Yellow (English, German, French, Italian, Spanish Red / Blue; English and German Yellow) and Green
    (2026-11-27) by `Gen1AreaMap.kt`: MapHeaderPointers / MapHeaderBanks (pk_wide_gb.c's rows), the Tilesets table and the
    town map's entries found by shape and code, the colours the game's SuperPalettes picked the way SetPal_Overworld does. An
    area is the indoor maps joined by warps with the same town map name or tileset, floors named by map id (Mt. Moon 1F, B1F,
    B2F ... Silph Co. 1F-11F). French / Italian / Spanish Yellow likely read the
    same way but weren't tried (no cart here). `Gen1AreaMapTest`.
    Towns and routes too on both (2026-11-28): the current map stitched with the maps its header connects (pret's
    `connection` macro: the neighbour's scroll byte is -2 x the offset), each neighbour cut to a band of 5 blocks and dimmed,
    one floor whose `originX` / `originY` place the player; `Area.outdoor` keeps the region map first (`opensOn` false) under
    MAP OPENS ON's AUTO.
37. Heartfelt Gold (1.0.15, and its Zoomed In camera patch; 2026-11-16) is hg-engine over the US HeartGold, its header the
    retail cart's (`IPKE` rev 0), so the native side runs it as HeartGold: told apart by its header's ARM9 size and overlay
    count (`HeartfeltGold.matches`). Its RAM is the US cart's (sSaveDataPtr, sFieldSysPtr), each column checked headless on
    the player's save with `nds_dump`: the field read; PC anywhere opened the storage system; EXPAND's middle matches the
    game's picture but for its two edge columns (x 0 and 255), which its own picture draws dark (its edge marking, on as
    in retail, where polygons meet the screen's edge; retail HeartGold's frames have none there): the wider picture has
    no edge there to outline (both builds, walking outdoors and indoors; its battles carried as HeartGold's); FLY landed in New Bark Town and
    Violet City, whose arrival set retail's flypoint flag (2482), so the list read from those flags holds; the battle
    buttons' taps at HeartGold's places (`NdsBattleTaps.GEN4`) opened its move panel and used the move; WILD ENCOUNTERS
    OFF walked 160 steps of Route 29's grass with no battle, ON met one, and its maps' own rates (`HeartfeltGold.Data.wildRates`,
    its map headers' banks into its own `/a/0/3/7`) are what it puts back. Bike / surf weren't tried. Its battles are
    HeartGold's own battle system, read by the companion (a wild battle, headless).
    NO HMS NEEDED is on since 2026-12-02: `DsRetailCode` proves the two party move checks and what the helper calls are
    HeartGold's (hg-engine rewrote the EXP routine, the bag's functions and the evolution: those stay off). Headless, the
    game's own check called directly: nobody for Surf / Cut / Rock Climb with the hooks out, slot 0 with them in, nobody
    for a move that isn't an HM either way.
38. Pokémon Brown (6.1.2, 6.0.1; 2026-11-16) is a 2 MB hack of Red with Red's RAM (`GEN1_BROWN`) and Red's battle menus and
    party menus at Red's places. Its controls were run through the app's own `BattleInputController` against the running
    game (`BrownLiveControlsTest`, mgba_dump's `gbwram` read every frame; opt-in, POKEDAISY_GB_LIVE=1): FIGHT and a move from
    the battle menu (that move's PP down, the others not), a move from the move list, RUN, the POKéMON switch from the
    battle menu (237 frames, the frame held throughout) and the pick after a faint (one A, no SWITCH menu), on 6.1.2, and a
    move and the switch on 6.0.1. PC anywhere, FLY and WILD ENCOUNTERS are `GB_FIELD_BROWN`: Red's PC routine, Bankswitch,
    RAM and wild data code, but its own town map's Fly list (BuildFlyLocationsList, 1D:6BE0: 14 places from
    wTownVisitedFlag in an order of its own, SENECA CAVERNS flying to map 0x21) and its own outside check for FLY (4:792C).
    Checked headless with mgba_dump on the player's saves: the PC opened over the field and backed out of (both versions);
    flights to GRAVEL TOWN, map 0x21 and 0xCA, its own Fly menu listing the same places in the same order; Route 67's path
    counted as grass (wGrassTile) met a battle on the second step at a rate of 255, at step 21 at the map's own 25, and none
    in 100 steps held at 0.
39. Epsilon Emerald (1.0.0, a closed gcc pokeemerald; 2026-11-16; 1.0.3 the same way on 2026-11-24, 1.0.4 on 2026-12-02, 1.0.5 on 2026-12-06, docs/DEVELOPMENT.md), each checked headless on retail Emerald's save, which
    it loads as it is. EXPAND and the field reads: its own family (`PK_WIDE_FAMILY_EX32`: Emerald's maps and expansion's
    objects, but FireRed's u32 metatile attributes, the layer type in bits 29-30, and 6-byte subsprites: s16 x / y, a tile
    byte, a shape / size / priority byte), verify_wide.py map 440/440, battle 1133/1133, two more towns 440/440 each (Petalburg's
    door, opening as you walk in, is drawn shut, as on retail Emerald); no far-off people (its graphics records are 0x20
    bytes). The field lock is a byte (0x03000F2C). WILD ENCOUNTERS: 0x020398E0, OFF walked 180 steps of Route 101's grass
    with no battle. PC anywhere (gSpecials[63], the storage alone) and FLY (`FIELD_ITEMS_EPSILON_EMERALD`, found through
    the game's own callers): flown to Rustboro, Fortree, Littleroot and Route 101 (it flies to the routes you've been to,
    as the remakes do). Bike / surf, FREE FLIGHT and the AREA map weren't tried.
    The bag's USE / GIVE / TAKE and a Repel (2026-12-18, every build): its own CheckBagHasItem / RemoveBagItem / AddBagItem
    work on its packed bag, so the app calls them as on retail; gItems' records are 36 bytes (`FieldItemFns.itemStride`),
    medicine goes through ExecuteTableBasedItemEffect (its own Lure bit 0x8000 on the Repel's var). The vitamins are left
    out: an option of its own (SaveBlock2 + 0x15 bit 6) turns EV items off inside the medicine routine. Checked headless on
    each build: the dry run left RAM untouched but the stack, a Potion healed (HP 1 -> 21), a Full Restore cured poison, a
    Repel set its 100 steps, an Oran Berry given and an item taken, the summary's move order changed, then an in-game save
    and a reboot kept every change. 1.0.5: EXPAND 440/440 and 1133/1133, the PC opened and closed, FLY landed in Rustboro, WILD ENCOUNTERS'
    switch found at 0x020398E4 (v1.0.4's; not walked).
    1.0.6 (2026-12-18, the build its site's patcher serves): v1.0.5's RAM, its ROM moved; the five handlers read live, a
    written POKéMON cell + A opened the party (DOWN to slot 2, SHIFT sent TRAPINCH in), a written move cell + A used that
    move (its PP 25 -> 24), EXPAND 440/440 and 1133/1133, FLY landed in Rustboro (controls free, an in-game save and a
    reboot there), the bag as above. Its one table change is HIDDEN POWER's power, now a flat 60, so the summary leaves
    the power out there.
40. Unbound's FLY and FREE FLIGHT (2026-11-17) go by its own party menu's rule (`FlyFns.withoutMove`, CFRU's
    ONLY_CHECK_ITEM_FOR_HM_USAGE, read off its code at 0x08A03522, the same in the French build): a Pokémon that knows Fly
    first, else any Pokémon once flag 0x152D (the bought device) or 0x16E4 (sandbox mode) is set, else with HM02 (item
    438) in the bag one that CanMonLearnTMTutor (0x089F3B6C) says can learn it. Before, the quick menu said "No one in your
    party knows FLY" while the game offered Fly (Discord). Checked headless on the user's save: HM02 given, then a Pidgey
    lead can learn it (0), a Pikachu can't (1); the flags read 0 there (no save with the device bought to try).
41. Clover (1.3.3, 2026-11-18) is FireRed 1.0 edited in place, but its cart header says BPEE: it's found by its hash and
    runs on FireRed's engine. Checked headless on retail FireRed's save booted in it: EXPAND exact (`verify_wide.py`), a
    written move cell + A picked that move, a written POKéMON cell + A opened its party menu (FireRed's list; the switch
    isn't hooked up yet). The field items, PC and FLY go by the header's code and turn themselves off (Emerald's tables
    don't match its code); they'd need FireRed rev 0's tables picked by its hash.
42. Elysium (2.5.0, its two parts, 2026-11-18): FireRed 1.0 edited in place, checked headless on a save of each (Part A deletes
    retail FireRed's save, so its own new game played headless; Part B keeps retail FireRed's): EXPAND exact on both
    (`verify_wide.py`), a written move cell + A used that move (Part A), a written POKéMON cell + A opened the party (Part B).
    Part B's people graphics table sits at an odd address the far-off people can't be read from: EXPAND draws none there.
43. Sacred Gold / Storm Silver (1.05, Drayano's; 2026-11-18) are the US HeartGold / SoulSilver edited in place: their RAM, save
    and field are the retail carts' (the player's HeartGold / SoulSilver saves boot in them, `fieldinfo` reads the field as
    retail's), so the native side runs them as HeartGold / SoulSilver. Checked headless: EXPAND's overlap check gives the
    same counts as retail HeartGold's on the same save and walk. WILD ENCOUNTERS puts back their own maps' rates
    (`SacredGold.Data.wildRates`, the reader proven on retail HeartGold against pokeheartgold's data); the rest (battle
    buttons, FLY, PC, the bike) is HeartGold's code but wasn't run on them yet. Storm Silver's Classic patch didn't rebuild to
    its own target MD5 from the user's SoulSilver dump, so it's left out.
    The helpers without a column (EXP SHARE, NO HMS NEEDED, TRADE EVOS, the bag's USE / GIVE / TAKE) are on since
    2026-12-02: these builds change no overlay and 212 bytes of the ARM9, none of them a helper's, which `DsRetailCode`
    proves from the file (all five helpers, both games).
44. Rhythm (1.4.0, a CFRU hack; 2026-11-18): FireRed rev 0's RAM on a new game played headless (it deletes retail FireRed's
    save). A written move cell + A used that move, so one-press picks are on; the switch, field items, FLY, EXPAND and the
    rest weren't mapped yet. 1.6.0 and 1.7.1 (2026-12-18) load its save and were checked the same way (a written move cell +
    A spent that move's PP).
45. Oops All Eevees! (1.3.2, a CFRU hack with DPE; 2026-11-18): FireRed rev 0's RAM on a new game played headless (it deletes
    retail FireRed's save). A written move cell + A used that move, so one-press picks are on; the switch, field items, FLY,
    EXPAND and the rest weren't mapped yet.
46. Ceruleum (1.1.1, pokeemerald-expansion 1.13.2, `NATIVE_CERULEUM`; 2026-11-18), checked headless on its new-game save:
    the five battle handlers read live (the target one in a double battle), a written move cell + A used that move, and
    the POKéMON switch (a two-column grid) sent party slot 2 in. EXPAND, the field reads and WILD ENCOUNTERS came later
    (notes 92, 97); FLY and the rest aren't mapped yet.
47. RecordKeepers (1.2.1, a roguelike on pokeemerald-expansion, `NATIVE_RECORDKEEPERS`; 2026-11-18): its battle screen is
    its own (the moves shown at once, L / R switch the active battler), so the companion reads battles (INFO). One-press
    picks (2026-12-26): a move tap writes its cell and presses A (headless, the tutorial's battle: a written cell 0 / 1 + A used the
    first / second move, and so did the walk by key presses). There's no FIGHT / BAG menu on its screen, and the bag's and party's
    handlers aren't known, so no battle buttons or switch. Field reads, EXPAND, FLY and the rest weren't mapped yet.
48. The Game Boy's game options (`GbGamePatches.kt`, 2026-11-18): INSTANT TEXT (PrintLetterDelay returns at once), REUSABLE TMS (Gen 1:
    ItemUseTMHM's `ret c` made a `ret`; Gen 2: TeachTMHM's `call ConsumeTM` three `nop`s) and LOW HP BEEP off (the HUD's `set 7, [hl]` on
    the alarm two `nop`s), each found by its code's shape and unique in the cart, patched through `pk_cheats_patch`'s Game Boy branch
    (`PK_GB_ROM_TAG` + the cart offset, mGBA's GBPatch8; the cart's bytes overlaid for the Poller's hash). Played headless (mgba_dump
    `rompatch`): Yellow (the nurse's line whole at once, TM01 taught and still in the bag, the alarm byte 0 at 5 HP) and Crystal (TM10
    taught and kept, the alarm byte 0). Found in every retail Red / Blue / Yellow / Gold / Silver / Crystal here (the German carts too: the same code, each
    patch put in with `rompatch` on Rote / Blaue / Gelbe / Goldene / Silberne / Kristall-Edition, 2026-11-20) and Brown, Yellow Legacy,
    Crystal Clear, Crystal Legacy; PureRed / PureBlue / PureGreen get the beep only. FIELD POISON off: Gen 1's ApplyOutOfBattlePoisonDamage `jp nz`
    (every fourth step) made a `jp`, Gen 2's DoPoisonStep `jr z, .no_faint` made a `jr`; walked headless with a poisoned lead: Yellow
    182 HP -> 178 without, 182 with; Crystal (a repel on) 19 -> 14 without, 19 with.
    EXP SHARE: Gen 1's DivideExpDataByNumMonsGainingExp / Gen 2's .EvenlyDivideExpAmongParticipants load the participants byte
    (wPartyGainExpFlags / wBattleParticipantsNotFainted, read from that load) and skip the division on `cp 2; ret c`: SPLIT sets the
    party's bits each frame (fainted ones left out: Gen 1 counts every bit), FULL makes the `cp` a `ret`. Yellow headless (a Lv 2
    Rattata, 16 EXP): the others got 0 / 2 / 16 with OFF / SPLIT / FULL; Crystal and Gold / Silver's places match pret's symbols.
    Every retail cart here, Brown, Yellow Legacy, Crystal Clear, PureRed / PureBlue / PureGreen (not Crystal Legacy, Polished, Prism).
    MODERN (Gen 2, 2026-11-23: `GbGamePatches.expModern`): FULL's `ret` plus three hooks into bank 0F's padding, two passes
    as Gen 6 pays. The loop's NotFainted check pays only the fighters (wBattleParticipantsIncludingFainted) on the first pass, with
    their boxes, level ups and moves; at .done one line ("The others gained EXP. Points!", German "Die anderen erhalten auch EP!",
    two lines of the text box) shows when anyone else is marked, and the loop runs again for them alone: wStringBuffer2 (the amount)
    halved, no gained box, their level ups and moves kept. The pass is wGivingExperienceToExpShareHolders = 2 (nothing reads that
    byte; the win code writes 0, then 1 for a held Exp. Share's pass), put back to 0 before ResetBattleParticipants. Played headless on
    Crystal rev 1 and Kristall: the fighter's box and level up, the line, then the other's level up (+16 / +8); with the Exp. Share
    held the game's own two passes as with FULL. Found in every retail Gold / Silver / Crystal in English, German, French,
    Italian and Spanish (`GbGamePatchesTest`), each with the line in its language (French "Les autres gagnent des Points EXP!",
    Italian "Gli altri ricevono Punti ESP.", Spanish "Los otros ganan Puntos EXP."), played headless on all nine European carts
    (2026-11-25: the second Pokémon half the fighter's EXP). Falls back to FULL where not found.
    MODERN on Red / Blue / Yellow (2026-11-24, `GbGamePatches.expModernGen1`): the same two passes in GainExperience's bank (0x15 in
    Red / Blue, the end of its padding), four hooks. The loop's flag check pays on the first pass the marked ones that fought
    (wPartyFoughtCurrentEnemyFlags, set with the gain bit as a Pokémon goes out), on the rest's pass the marked ones that didn't;
    `call nz, BoostExp` goes by a trampoline that, on the rest's pass, halves hQuotient's EXP after the boosts (stat EXP stays whole);
    `ld hl, GainedText; call PrintText` shows no box on that pass; .done's `ld hl, wPartyGainExpFlags` jumps to the line and the second
    pass. The pass is wBoostExpByExpAll = 2 (FaintEnemyPokemon writes 0 before the first pass and 1 before the EXP.ALL item's; only
    the gained box reads it), back to 0 after. German carts (their box says "erhält") get the German line, French / Italian /
    Spanish ones theirs ("Les autres gagnent des points d'EXP!", "Gli altri ricevono anche Punti ESP.!", "¡Los otros también ganan
    Puntos EXP!"), told apart by the gained box's words. Played headless: Rote
    Edition and English Red (the German save), English Yellow (a new game with Red's party poked in): the fighter's box and level up,
    the line, the others' level ups (+23 / +11 each; FULL +23 each); with EXP.ALL in the bag MODERN's passes, then the item's own
    as the game. Found in Red / Blue / Yellow (USA, Europe), Rote / Blaue Edition (pret's builds of the English carts byte for byte)
    and French / Italian / Spanish Red / Blue (2026-11-25: Version Rouge, Versione Blu and Edición Roja played the same way on the
    German save, each line in its box);
    the hacks on that code aren't checked.

49. The European FireRed / LeafGreen / Emerald carts' TRAINER CARD (2026-11-18, `CardStyle.KANTO_DE` ... `HOENN_ES`): English's save
    offsets, each cart's own card tiles (their words are drawn in them), FONT_NORMAL, widths and redrawn tilemaps (found by mapping
    English's blobs through the card code's literal pools; `gen_rom_art_sigs.py`'s FIRERED_EU_CARD / EMERALD_EU_CARD) and its
    strings, read from the cart as one more blob (`*_CARD_TEXT`, no game text in the app). FireRed's builds moved a few lines (the
    ID's x, the money's sign after the number, the back's name and wins): `TrainerCardArt.EURO_KANTO`; Emerald's are worked out
    from the strings. All twelve rendered against the game's own card headless, front and back, pixel for pixel
    (`TrainerCardTest`). Japanese: not yet.

50. The DS POKéMON switch (2026-11-18, HeartGold / SoulSilver, single battles): the companion's pick tapped on the game's touch screen
    (`NdsBattleTaps.switchTo`): POKéMON, the party screen's panel where the battle shows that Pokémon (BattleContext.partyOrder at
    +0x312C, the battle's party index of its personality: `gen4SwitchSlot`), its SHIFT. The party screen drops touches while it
    fades in (a panel 45 frames after POKéMON did nothing, 60 did): the panel waits 60 frames after the screen is reported up, and
    a screen still up a second after SHIFT gets the panel and SHIFT once more. Played headless on the player's HeartGold (a wild
    PIDGEY by `WildBattle`; the order and the slot read back after each switch). After a faint the game's controller isn't
    waiting on the player's selection (command 22), so that screen stays the player's. Platinum (2026-12-15): the same structs
    and HeartGold's panels and return arrow, played headless on US rev 1 (a new game given three Pokemon and a wild STARLY by
    its own GivePokemon / StartWildBattle: the party screen read open, the order and the slot read back after a SHIFT each way,
    a panel 60 frames after POKEMON taken); its other carts run the same battle code at their own addresses, as for the battle
    buttons. Not on Renegade Platinum, the Redux builds or Following Platinum's Fairy build (battle overlays of their own). A
    battle order that isn't the party shuffled (a hack whose BattleContext moved) gives no switch.

51. INSTANT TEXT on the Gen 4 DS games (2026-11-18, `DsInstantText.kt`, `scripts/ds_instant_text.s`): the text printer task's one
    `bl RenderFont` (text.c's RunTextPrinter) pointed at a routine of ours in the spare ITCM (0x01FFF000), which renders on
    after each letter (the letter delay zeroed) until a wait, a scroll, a pause or the end, so a page comes up whole at any
    text speed. Code into the game through `pk_nds_code_write` (main RAM or ITCM, the core's recompiler told); found in RAM by the
    switch around the call, one place in every HeartGold / SoulSilver / Platinum cart (and Diamond's); checked twice a second,
    so a state from the other setting is set right. Headless: HeartGold's battle openings whole in a frame; Platinum's intro
    at MID, every page whole with its arrow, in order. Every DS core since note 108.

    Gen 5 (2026-12-13, Android, `DsInstantText.findGen5`): Black / White / Black 2 / White 2 US / Europe, not a hack's header. Their printer counts a
    wait down (+0x1E) or prints as many letters a step as it says (+0x1B, or +0x1D while a flag is set), leaving the loop at any wait for a button,
    page break or control code; both loads become `movs r4, #0xFF` in place (Black 0x0201CFCA, White 0x0201CFE6, Black 2 0x0202254E, White 2
    0x0202257A; found by its code, no decomp). Played headless on Black 2: "Wild ... appeared!" in 2 frames (13 without), "Go! ...!" whole; the
    other three carts' battle intros reached the menu with it in. Boundless Black 2 v1.0.9, v1.1.0 and the Definitive Edition
    (`DsInstantText.gen5Offered`, note 71): Black 2's printer at Black 2's address, the only one found.
52. REUSABLE TMS on the Gen 4 DS games (2026-11-18, `DsReusableTms.kt`): LearnMoveToSlot's `if (!MoveIsHM(move)) Bag_TakeItem(...)`,
    its `bne` past the call made a `b` (`pk_nds_code_write`, checked twice a second like INSTANT TEXT's). In the static ARM9 of every
    HeartGold / SoulSilver / Platinum cart, one place each. Headless on HeartGold: the function called on the lead with TM01 and the
    real bag: with the `b` the move is written and TM01 stays at 1; without it the code goes on into Bag_TakeItem.

53. TMs from the bag on Ruby / Sapphire (2026-11-18, English rev 0 / 1 / 2; `TM_RUBY*` / `TM_SAPPHIRE*` in
    `gamedata/gen3/records/ruby_sapphire.toml`, from pret's pokeruby symbols): their party menu's exit is a fixed
    `SetMainCallback2(sub_80A5B40)` back to the bag, so the TM screen is opened the bag's way (gPokemonItemUseType 0,
    gPokemonItemUseCallback = TeachMonTMMove, sub_808B020) and, a frame at a time while it runs, that callback is swapped for
    CB2_ReturnToField before the bag runs (`tmBagReturnWatch`; it's set for 8 frames before the bag's own). POKéMON CENTER's
    RELEARN keeps the Fallarbor tutor's script there. Headless on Ruby rev 1: "Teach which POKéMON?" with ABLE / NOT ABLE /
    LEARNED for HM01, B, and the field back (CB2_Overworld, the controls free). The other languages: not mapped yet.

54. SHINY ODDS on the DS (`ShinyOdds.DsRoller`, `DsTarget`; 2026-11-14): a wild foe made shiny in the frames between the
    battle being handed its setup and copying the parties. Gen 4 (pret's pokeplatinum / pokeheartgold): the field's child
    ApplicationManager / OverlayManager is the battle's (its template's init word, `Gen4Battle.battleTemplate`) with its data
    still NULL - its init does nothing and Battle_Main's first step only makes a heap, so the BattleSystem (and its copy of
    `FieldBattleDTO` / `BattleSetup.parties[1]`) comes two frames later; wild battle types only (not TRAINER / LINK / TAG /
    FRONTIER / ROAMER - rebuilt from its stored personality at each meeting, so a shiny one that fled came back plain -
    / PAL_PARK / TUTORIAL / DEBUG). Gen 5: the GameSystem's running proc is the battle overlay's with its work
    (the main module) NULL, ~14 frames; `BATTLE_SETUP_PARAM` competitor 0 (wild), foe party at +0x28. The record's
    personality is swapped for a shiny one (the Pokémon's own OT ID, a wild one's the player's) keeping the nature (Gen 4's
    is the personality's), the low byte (gender, ability bit), Gen 5's ability bit 16 and wild bit 31, WURMPLE's branch;
    its blocks re-shuffled and encrypted again with the same checksum, its party fields with the new personality
    (`gen4WithPersonality`). Checked headless on every cart of `ShinyOdds.DS_VERIFIED` - Platinum USA rev 1 and HG / SS USA
    on new games (a field script: give a Pokémon, StartWildBattle / WildBattle), HG / SS Europe rev 10 on HG's save, Black /
    White / Black 2 / White 2 USA on the player's saves in grass - the foe drawn in its shiny colours beside the same battle
    left alone, the battle's own copy carrying the new personality. ◐: Europe rev 10 only; the other language ports, the
    French carts, Origin HeartGold, Renegade Platinum and the Redux builds aren't on the list (not checked, or rules of their
    own). Fixtures `platinum_shiny_window`, `heartgold_shiny_window`, `black2_shiny_window` (`DsShinyOddsTest`).

55. SHINY ODDS on Gold / Silver / Crystal (`ShinyOdds.GbRoller`, `GbTarget`; 2026-11-14): Gen 2's shininess is the DVs
    (Defense, Speed, Special 10, Attack 2 / 3 / 6 / 7 / 10 / 11 / 14 / 15), with no OT check, so the foe gets new DVs. pret's
    LoadEnemyMon makes a wild foe after the battle transition, all in one frame (DVs, CalcMonStats with no stat experience, full
    HP, the wEnemyStats copy), and InitBattleDisplay only reads the DVs for the sparkle and the colours after its slide-in.
    In that window, once wEnemyMon reads the same two frames running, a new foe that isn't shiny gets shiny DVs of the same
    gender (GetGender: female when Attack DV << 4 | Speed DV is at or under the ratio, so a female of a 12.5% species stays
    plain) and its stats worked out again from wBaseStats (only while wBaseDexNo is its species, and only when the game's
    own stats are what that formula gives), into wEnemyMon and wEnemyStats. Wild battle types only: NORMAL, FISH, CONTEST,
    TREE, TRAP, FORCEITEM, Crystal's CELEBI / SUICUNE (not CANLOSE, TUTORIAL, DEBUG, ROAMING - the beasts keep their DVs in
    their own struct - or FORCESHINY), never in a link; never UNOWN (its letter is the DVs). Forcing BATTLETYPE_FORCESHINY
    instead was turned down: it also stops RUN and Roar. Addresses from pokecrystal / pokegold built with rgbds (every Crystal
    release's .sym agrees: rev 0, rev 1, AU; Gold's and Silver's do). Checked headless in Crystal rev 1, Gold and Silver from
    the `crystal` / `gold` fixtures' saves (`scripts/gen2_save_from_fixture.py`): a wild Lv3 grass foe, the game's stats
    equal to the formula's, the rewrite still in place after the battle started, the foe sliding in shiny with the game's own
    sparkle beside the same battle left plain (`GbShinyOddsTest`). The German carts (Goldene / Silberne Edition, Kristall, 2026-11-20)
    keep English's RAM: battle mode / type, wEnemyMon, wEnemyStats, wBaseDexNo and wBaseGender read the same on their
    `gold_de_battle` / `silver_de_battle` / `crystal_de_battle` fixtures as on English's, so they share its target. So do the
    French, Italian and Spanish carts (2026-11-25, read the same on their `<cart>_battle` fixtures).

## What each column is

- **EXPAND**: ASPECT > EXPAND, the overworld rebuilt past the GBA's edges (`pk_wide.c`; a Game Boy game's past its
  160 x 144, `pk_wide_gb.c`).
- **Battle buttons**: the BATTLE tab's FIGHT / BAG / POKéMON / RUN and the move buttons press the game's own menus
  (`BattleInputController`). Without them the battle panes are information only.
- **One-press picks**: a FIGHT / move tap writes the menu's cursor and presses A once (GitHub #33). Without it a tap
  walks the cursor blind, 46-90 frames a tap (the "taps take a while" report). Retail English FireRed rev 0 and LeafGreen
  rev 0 / 1 (2026-11-14): FireRed rev 1's cursors, checked headless on each retail cart, on configs of their own
  (`firered_rev0_retail`, `leafgreen_rev*_retail`) the Poller picks on a retail hash only - the bases carry the hacks and
  the language ports.
- **POKéMON switch**: the battle POKéMON pane switches the tapped party slot in (the closed loop on gPartyMenu, or on
  a Game Boy game's own party menu).
- **Field items**: ITEMS' USE (Repels, medicine, PP items) and GIVE / TAKE on a Pokémon (`FieldItems.kt`).
- **FLY**: the MAP tab's FLY button (`Fly.kt`); ³⁴ marks FREE FLIGHT and the scenic FLY too (`Flight.kt`).
- **Trainer card**: the CARD tab (`TrainerCard.kt`).
- **Wild pin**: GUIDE > HERE's and the HUD's PIN, the next encounter that way (grass / cave, surfing, rock smash, a rod) on the map (`WildPin.kt`). The Game Boy's (grass / cave and surfing, `GbWildPin.kt`): note 110.
- **AUTO-RUN**: never while surfing or diving (B surfaces: `TrySetupDiveEmergeScript`, GitHub #338; Ruby / Sapphire by the map's type). SoulGold's Autorun option and Odyssey's L are their own, on by default, so the row is ON and greyed there (`GAMES_WITH_OWN_AUTO_RUN`): our flip of B made them walk. Wishes of Tomorrow 1.3 too (`gameRunsByItself`): its AUTO SPRINT is TOGGLE by default, each press of B switching, so AUTO-RUN changed the speed at every start (played headless on 1.3.2; 1.3.0 taken as the same, 1.2.6 not checked). With AUTO SPRINT on HOLD B the player holds B, as our row doesn't press it there. Its map-name and quest banner (6 rows across the top) isn't read as a window on 1.3.2 (`topBanner`, pk_wide.c). Other hacks have one that starts off (Unbound, Radical Red, Lazarus, Seaglass, Imperium, Quetzal, R.O.W.E., Heart and Soul, Elite Redux, the Recharged games): with both on, B flips back.
- **Field reads**: SCENE SPEEDS' TEXT SPEED, CONTROLS > AUTO-RUN and RUN INDOORS (`pk_field_state`). BATTLE / MENU
  SPEED and GUIDE > HERE's caught count need no per-ROM table: every game.
- **Bike / surf**: SCENE SPEEDS' BIKE / SURF SPEED, from the game's own player state (and AUTO-RUN's bike check).
- **Wild encounters**: CONTROLS > WILD ENCOUNTERS (`WildEncounters.kt`).
- **PC anywhere**: the BAG's `PC` button (`Pc.kt`).
- **Instant text**: GAMEPLAY > INSTANT TEXT, a text box's words at once, nothing else sped up (`InstantText.kt`). FireRed / LeafGreen / Emerald in every language and the hacks on agbcc's build of their text code: RenderFont rewritten in its own 40 bytes; Ruby / Sapphire: one branch in UpdateWindowText. Played headless with `rompatch` on FireRed, Emerald and Ruby: pages, scrolling, a wild battle's messages. The hacks on pokeemerald-expansion 1.14 and later (2026-12-02, `InstantText.findNewer`): the engine's own instant speed, which GetPlayerTextSpeed answers when `FlagGet(FLAG_TEXT_SPEED_INSTANT)` does; the flag is 0 in most hacks, so each such call near the text code (gcc builds the routine into five small users and twice into RunTextPrinters: fourteen `movs r0, #0; bl FlagGet` in every build measured, told by the five small copies' shape) becomes `movs r0, #1; nop`. Never the dozens of FlagGet(0) calls elsewhere. Wishes of Tomorrow, Heart and Soul 2.0.6, Homestead, Team Rocket 2026, Generation 3 Evolved; played headless on Wishes, Generation 3 Evolved and Team Rocket 2026 (a two-line message by script: letter by letter without, both lines at the first picture with). The other gcc builds (2026-12-22, `InstantText.findFonts`: the expansion before 1.14, and the hacks with text speed code of their own), where RenderFont is built into RunTextPrinters: gFontInfos' pointers go to a loop written over the three FONT_SHORT_COPY fonts' functions (they print what FONT_SHORT does), which calls the font's own function until a control code. Played headless, letter by letter without and whole at once with: a battle's line in Epsilon Emerald 1.0.6, Platinum Emerald 0.54.8, RecordKeepers, Modern Emerald, Super Emerald, Ceruleum, Dreamstone and Too Many Types 2; the save prompt in SoulGold 1.2.1 (and the save itself), Imperium and Crestfall; a talk in Seaglass and the PC's line in Lazarus. By the code only: Elite Redux (its own INSTANT too), Emerald Rogue EX, Journey, RougeRogue, Heart and Soul Legends. N/A: Monomyth (one function for every font).
- **Reusable TMs**: GAMEPLAY > REUSABLE TMS, a TM kept in the bag after it teaches a move (`ReusableTms.kt`).
- **No HMs needed**: GAMEPLAY > NO HMS NEEDED, the field moves (Cut, Surf, Strength, Rock Smash, Waterfall, Dive) with the badge alone, the first Pokémon that isn't an egg doing them when nobody knows the move; the companion's FLY / FREE FLIGHT / FLASH follow it (`HmFree.kt`). ScrCmd_checkpartymove rewritten in its own 124 bytes (`scripts/hm_free.s`) and PartyHasMonWithSurf's `beq` made a `nop`, both found by agbcc's code: retail FireRed / LeafGreen / Emerald / Ruby / Sapphire in every language and revision and the hacks on that code (Unbound, Radical Red, the other CFRU hacks, Glazed, Kaizo, Emerald Legacy, Ultra Violet, Orange Islands, Rocket Edition, Ash Gray, Ghost Grey, Let's Go, Team Rocket Edition 1.5). Builds with other shapes (2026-12-02, `HmFree.locateNewer`: gcc's - the expansion hacks, Recharged Yellow - and agbcc builds that changed either function): the script command table found by shape (a long run of code pointers, flagged 0x0A...... in some builds, starting with two `return FALSE` commands), its command 0x7C (checkpartymove, the expansion's checkfieldmove since 1.12) bounded by the next command, the one routine both it and a `movs r1, #57` call test (MonKnowsMove), and each test's branch made to go the "knows it" way (a `nop` or an unconditional `b`): two halfwords, nothing rewritten. The first Pokémon that isn't an egg always answers there (a knower isn't preferred) and Secret Power's check passes too. All or nothing: one such routine, tested once in the command (which must answer PARTY_SIZE exactly once) and once about Surf. Found in 40 more of the GBA ROMs here (142 of 164 have the helper now, 102 before): Lazarus, SoulGold (5 builds), Imperium, Seaglass, Wishes, Homestead, Too Many Types 2, Dreamstone, Ceruleum, RecordKeepers, Modern Emerald, Team Rocket 2026, Recharged Yellow (4), Monomyth (3), Quetzal (every build), Super Mariomon (5), Celia. Played headless on each one's save but Homestead's (none): the command called with Cut and PartyHasMonWithSurf called, with and without the two writes (PARTY_SIZE and 0 without; slot 0, its species in VAR_0x8004, and 1 with), nine of them also by a script through the game's own runner. N/A where the hack has its own rule or the tests have another shape: Generation 3 Evolved (the HM in the bag first), Heart and Soul and Legends (a Pokémon that could learn it, with the HM in the bag), Crestfall, Recharged Emerald, Epsilon Emerald, Elite Redux, R.O.W.E., Clover, Emerald Rogue. Played headless with `rompatch`: FireRed rev 1 (Cut, nobody knowing it; Surf with and without a Pokémon knowing it), Emerald (Rock Smash), Ruby rev 1 (the command and Surf's check called directly; Secret Power keeps the game's rule). The Game Boy (`HmFreeGb.kt`, the English Red / Blue / Yellow / Gold / Silver / Crystal): our code in a bank's unused end (`scripts/hm_free_gb.asm`, assembled per cart from pret's .sym by `scripts/gen_hm_free_gb.py`). Gen 1 uses field moves only from the party menu: GetMonFieldMoves is wrapped to add the HMs whose badge is in (CUT, SURF, STRENGTH, FLASH, FLY, four rows at most), the game's handlers running them. Gen 2's CheckPartyMove (Cut, Surf, Strength, Whirlpool, Waterfall from the field) answers the first Pokémon that isn't an egg for those five; Headbutt / Rock Smash (TMs) keep the game's rule; the party submenu gets FLY / FLASH with their badges and room beside CANCEL. The companion's Game Boy FLY follows it. The German / French / Italian / Spanish carts get the same from `GbGamePatches` (`Found.hm`), found by code: Gen 1's call to GetMonFieldMoves made a call to ours, Gen 2's CheckPartyMove a jump to ours (Cut, Fly, Surf, Strength, Waterfall, Flash, Whirlpool) and GetMonSubmenuItems' STATS a call to ours adding the FLY / FLASH rows as on the English carts, its addresses read from the cart, only on those carts by SHA-1 (the hacks on that code match it too, untried); placed in the bank's last ~100 bytes, after LEVEL CAP's code, never over another option's bytes on any cart (`GbGamePatchesTest`); played on the Thor in German Red (FLY from the party menu, nobody knowing it) and German Crystal (Cut, nobody knowing it); German Crystal's party submenu with FLY and FLASH headless (FLY's own check run: not from a forest). Played headless with `rompatch`: Red / Blue / Yellow's menus (STRENGTH, FLASH used), Gold's (FLY to New Bark) and Gold surfing with nobody knowing the move; CheckPartyMove called directly on Gold, Silver and Crystal with an egg in the lead. The DS (`DsHmFree.kt`, every DS core since note 108): the game's two party move checks - the field move scripts' command (Platinum's FindPartySlotWithMove, HG / SS's GetPartySlotWithMove, Gen 5's command 44 of the field scripts' table) and the field's own (Party_HasMonWithMove / GetIdxOfFirstPartyMonWithMove: the A press on water and waterfalls; Gen 5's (gameData, move) counterpart) - start with a Thumb `bx pc` into an ARM jump to `stub/pk_nds_hm.c` at the ITCM's top (`pk_nds_call_hm_free`, every frame, only where the routine's own bytes are; out again where ours are), which answers the first Pokémon that isn't an egg for that game's HMs (Gen 4: Cut, Fly, Surf, Strength, Waterfall, Rock Smash, Rock Climb, Defog / Whirlpool; Gen 5: Cut, Fly, Surf, Strength, Waterfall, Dive). US Platinum rev 1 / HeartGold / SoulSilver from pret's xMAPs; Black / White / Black 2 / White 2 found with Ghidra on Black 2 and matched by code in the others. Checked headless with nds_dump's `hmfree`: every cart's field check (and Gen 4's script command run as a script) answering slot 0 for the HMs and the game's own answer for other moves, back when off; Black 2 surfing from Route 19 with nobody knowing Surf. The other Gen 4 carts (2026-12-02, `scripts/gen_ds_hm_ports.py` -> `pk_nds_hm_ports_gen.h`, `DsHmFree.GEN4_BUILDS`): every build of Platinum / HeartGold / SoulSilver has the two checks byte for byte but for their calls, one place each in its ARM9, and the seven routines the helper calls are what those checks call. The German, French, Italian and Europe rev 10 HeartGold / SoulSilver, Spanish SoulSilver, US Platinum rev 0 and Europe rev 10 have them at the US addresses; Japanese HeartGold / SoulSilver, Korean HeartGold, Korean SoulSilver, Spanish HeartGold and French / Spanish Platinum get a generated table each. `pk_nds_call_hm_free` picks the table whose seven routines' first words are in the game's memory (no game code involved) and hooks only where the check's own 16 bytes are. Checked headless on all 21 carts: booted, the hooks in at that cart's two checks, out again, its own bytes back; the US table's answers rerun with the new code. Not played on those carts' fields (the US saves start a new game there). German Platinum's cart wasn't at hand; Gen 5's other languages aren't done (their checks are in overlays). Then played on the carts the US saves do load in (the player's own HeartGold / SoulSilver saves, copies): on Japanese HeartGold and Spanish HeartGold the field check called with the hooks out, in and out - Surf and Cut answered by the Pokémon that know them all three times, a move nobody has by the first Pokémon only while in, a move that isn't an HM by nobody; Japanese SoulSilver the same answers in and out (its party knows them all). French and Spanish Platinum only with an empty party (the answer "nobody" in and out, as US Platinum gives on that save); the Korean carts start a new game on a US save. **The bag and TRADE EVOS on the builds with the US cart's code** (same day, `DsBag.US_CODE_BUILDS`, pk_nds_call.cpp's `usCodeFamily`): the English HeartGold / SoulSilver / Platinum sold in Europe (rev 10) and US Platinum rev 0 are the US cart byte for byte at every routine those helpers' tables name (gen_ds_retail_code.py's windows compared across every cart here), and the German, French and Italian HeartGold / SoulSilver and Spanish SoulSilver are too but for three words, each a routine's pointer to that cart's own data (the tables name routines only, all at the US addresses); so they use the US tables. Spanish HeartGold, the Japanese and Korean carts and French / Spanish Platinum have those routines elsewhere: N/A. Headless on each of the eleven beside its US cart, on the US save (they all load it): TRADE EVOS' check job and the bag's check job ran with the same results; Japanese and Spanish HeartGold are refused. The bag's real jobs too, on German, French, Italian and Europe rev 10 HeartGold and Spanish SoulSilver beside the US carts: TAKE, GIVE a Potion, TAKE it back, USE it at full HP - the same outcome on every cart (taken or "holds nothing", given, the Potion back, no effect). No evolution was played on them (nobody in those saves evolves by trade).
- **Exp share**: GAMEPLAY > EXP SHARE, OFF / SPLIT / FULL EXP (`ExpShare.kt`): getexp's gSentPokesToOpponent set to the party's non-egg slots every frame (only getexp reads it), and for FULL EXP its two divisions by the count `nop`ed. Found by agbcc's Cmd_getexp, only where the game runs it (`ExpShare.getexp`: its address in a battle script command table the code loads): FireRed / LeafGreen / Emerald in every language and the hacks on that code (Gaia, Glazed, Kaizo, Emerald Legacy, Ultra Violet, Orange Islands, Rocket Edition, Ash Gray, Ghost Grey, the randomized builds). Ruby / Sapphire too (2026-11-18: their own build of it, `ExpShare.GETEXP_RS`, every language; played headless on Ruby rev 1: OFF nothing past the Lv 100 lead, SPLIT +454 to each of the three below 100, FULL EXP +2731 each). Games whose getexp was built from C with gcc (2026-12-02, `ExpShare.findNewer`): pokeemerald-expansion and the hacks on it, Recharged, Elite Redux, and CFRU's own routine (Radical Red, Unbound, Amethyst, GS Chronicles, Rhythm, Sword and Shield Ultimate Plus: FireRed's 0x02023F4E, read by CFRU's code). There gSentPokesToOpponent is the one EWRAM byte array the ROM loads by `(battler & 2) >> 1` (`lsls #30`, `lsrs #31`, the pool word, `ldrb [base, index]`): one address in each of the 51 such ROMs here, the ELF's symbol on two reference builds, the lead's bit set there in the 13 battle fixtures `ExpShareTest` reads. No patch: the game's own setting divides the EXP, so the row is OFF / ON (`Found.gameDivides`), and a write only goes over bytes that read as sent-in bits. Played headless, the same wild battle won with and without the bits: Dreamstone Mysteries' bench got twice the EXP (its own share pays the bench half), Radical Red's bench (two copies of the lead) got none without and its share with. The builds that changed that read (2026-12-22, `ExpShare.findByWriter`): Quetzal, Moemon Quetzal, Monomyth, R.O.W.E., Super Mariomon, Epsilon Emerald, Pisces, Team Rocket Dragonsden, Celia's and Clover keep agbcc's loop that sets the bits, whose literal is the array, and it's taken only when the getexp the battle runs reads it too; Platinum Emerald shifts before it masks. Elysium and Crystal Advance Redux keep retail's getexp with a switch of their own in it (off in their saves), where the bits still decide. Each played headless, a wild battle won twice with two copies of the lead on the bench: the bench went from nothing (or the half the game's own share pays: Quetzal, Monomyth, R.O.W.E., Super Mariomon, Clover) to the lead's share. Odyssey and Let's Go pay the whole party always (`ExpShare.sharedByGame`: the did-it-fight test passes for everyone; played), so the row reads ON, greyed. Still N/A: Hyper Emerald (its own routine reads the bits another way; no save of it here to play), Journey 1.0.3, RougeRogue, Crestfall (`QolCoverageReport` lists them). Pauses RetroAchievements. Played headless: a wild battle on FireRed rev 1 and Emerald, every party Pokémon's EXP read before and after, each mode.
  MODERN on the GBA (2026-12-25, `ExpShare.modernWrites`): agbcc's getexp only (FireRed / LeafGreen / Emerald, Ruby / Sapphire and the hacks that kept these places; not the ON / OFF ones). gSentPokesToOpponent is left to the game (`Found.marks`), the two divisions go as for FULL EXP, the first from the whole EXP instead of its half, and two places are rewritten in the room they had: "holds an Exp. Share or fought?" asks for MON_DATA_IS_EGG instead, and the amount of one whose bit isn't set is half (at least 1) instead of 0. Each Pokémon keeps its own message. The writes are 4 bytes at most (pk_cheats_patch refuses more). Played: German Emerald on a Thor (a level 2 Poochyena: 15 / 7 / 7, FULL EXP 15 each, OFF 15 / 0 / 0), and English Emerald headless (a level 12 Zigzagoon: 102 for the one that fought, 51 on the bench, two that fought 102 each, an egg and a fainted one nothing, a holder of the item its 51 on top). The getexp of all ten retail carts here (Emerald, FireRed, LeafGreen, Ruby, Sapphire, English and German), run in a CPU emulator with the game's calls answered by the test: 600 / 300, two that fought 600 each. Switched from FULL EXP in the middle of a battle, the foe that's out still finds the whole party marked.
  The DS: Platinum US rev 1, HeartGold / SoulSilver US, on every DS core since note 108 (`ExpShare.dsFind`; `pk_nds_exp_share_tick` in `pk_nds_field.cpp`, run after every frame by `pk_nds.cpp` and `nds_dump`'s `expshare`). BtlCmd_CalcExpGain (Platinum 0x02241D34, HG / SS 0x0223E6A0, in the battle's overlay) counts the standing Pokémon with their bit in BattleContext.sideGetExpMask (+0xA4) and gives each `gainedExp` (+0x9C) = the EXP over that count, or with an Exp. Share held half of it over the count and the other half over the holders (`sharedExp`, +0xA0). SPLIT sets both sides' masks to the non-egg party slots every frame of a battle; FULL EXP patches three halfwords at +0x102 / +0x104 / +0x142 (the count -> 1, the halved EXP -> the whole on the item's path), all three or none, only over the expected bytes, put back when FULL goes, so with the item everyone gets the whole EXP and a holder its half on top. Gen 5 (Black / White / Black 2 / White 2, `IRBO` / `IRAO` / `IREO` / `IRDO`; no decomp: the battle overlay's EXP routine - Black 0x021CB2D4 in overlay 93, Black 2 0x021AEE0C in overlay 167; White / White 2 the same code 0x20 / 0x40 higher - found by the traded bonus's fx32 0x1B33 and read in Ghidra) keeps who fought each foe on the foe's BTL_POKEPARAM (+0xD0 a count, +0xD1 the ids, up to 24), counts the standing ones and divides by them, after halving for an Exp. Share (item 216) held. The EXP routine reads the server's BTL_POKECON (the main module's second, +0xC8 + 0xE8; the clients' at +0xC8), so SPLIT fills every foe's list in both with the party's non-egg places; FULL EXP is two halfwords: the halving's `subs r1, r1, r0` -> `nop`, the count -> 1. Played headless on all four the same six ways (Black 2 gains 34 / 17 + 17 / 34 + 34; held 17 + 17, 9 + 26, 34 + 51), FULL off and on mid-battle putting the bytes back. Not on Renegade Platinum or the Redux builds (retail's headers, their battle code not checked), or Gen 5's other languages. The other Gen 4 carts (2026-11-24: French / Spanish Platinum, German / French / Spanish / Italian / Japanese / Korean HeartGold and SoulSilver, the English ones sold in Europe, rev 10) have BtlCmd_CalcExpGain byte for byte at their own address in their battle overlay (16 / 12; found with the BLs and literal pools masked, one match each: `EXP_GEN4_CARTS`, keyed by the game table's name since the German / French HG / SS share the US callSet). Played headless on European SoulSilver (the US save, two Lv 5 Pokemon given by the game's GiveMon, a Lv 2 wild battle won by the Lv 100 lead): the Lv 5 RATTATA that didn't fight gained 0 / 4 / 16 with OFF / SPLIT / FULL EXP. German Platinum's cart isn't on this Mac: its address (0x02241FDC) is worked out from the French and Spanish carts' (its overlays sit 0x40 / 0x60 below theirs), and the row is offered only where the player's own cart has the routine there, compared with its calls left open (`DsExpRoutine`, since 2026-12-24; never played). Diamond / Pearl (USA rev 5, 2026-12-24): the same routine in overlay 11 at 0x022338FC (pokediamond's CalcExperienceGain), two constants apart, the BattleContext words and the three sites at the same offsets. Played headless on all three Gen 4 carts: the same wild battle won with OFF / SPLIT / FULL, and again with the second Pokémon holding the item (Platinum 24 / 12 + 12 / 24 + 24; held: 12 + 12, 6 + 18, 24 + 36; the fainted third nothing), and FULL turned off and on mid-battle putting the game's bytes back. Boundless Black 2 (2026-12-14, the builds note 71's `gen5Qol` names: v1.0.9, the Definitive Edition, v1.1.0 and the Definitive Edition over v1.1.0) replaced that routine in overlay 167 with its own, byte for byte the same in all four: each standing party Pokémon that isn't an egg gets the EXP, those on the foe's who-fought-it list the whole and the rest half, with no division. So the row is OFF / ON (`Found.gameDivides`): ON fills the lists as on Black 2 and everyone gets the whole EXP; FULL's two halfwords aren't there, so the native patch never writes. Played headless with the Definitive Edition's save (the lead copied into the second slot so a Pokémon sat out): on melonDS the bench got half without it and the whole with it on all four (v1.1.0 +12 / +6 then +12 / +12, v1.0.9 +21 / +10 then +21 / +21), on DSperate on v1.0.9, v1.1.0 and the Definitive Edition over v1.1.0 the same (the Definitive Edition v1.0.9 met no walking Pokemon there in 40 steps).
  MODERN on Gen 4 (2026-12-24 / 25; HeartGold / SoulSilver, Platinum, Diamond / Pearl, every cart EXP SHARE knows; `EXP_MODERN` in `pk_nds_field.cpp`): FULL EXP's three halfwords, the game's own masks left alone, and twenty halfwords of Task_GetExp (+0x723C from BtlCmd_CalcExpGain), all or none, rewritten in the room they had (Platinum's are at +0x7184, Diamond / Pearl's at +0x6EE4 (the French, Spanish, German, Italian and Korean carts' 8 further) with the stack a word lower and the item's effect 0x32; looked for up to 0x100 either way of that). The search for the next slot to pay takes every one that isn't an egg (MON_DATA_IS_EGG for the held item); the amount is `gainedExp`, halved (at least 1) unless the slot's bit is in the mask, a holder's `sharedExp` on top. CalcExpGain and GetExp run in a CPU emulator after the app's own tick patched them (the English, European and German HeartGold's from the carts; Platinum US rev 1's and Diamond US rev 5's assembled from pret's disassemblies, not from a cart): 600 EXP pays 600 / 300, two that fought 600 each, an egg, a fainted one and a Lv 100 nothing, a holder of the item its 300 on top. Where GetExp isn't that code it runs as FULL EXP. Each Pokémon keeps its own message box. Played on the Thor in German HeartGold, one trainer battle from the same state (a Lv 21 RATTATA, an egg in the party): MODERN 256 for the lead and 127 for each of the others, 256 each for two that fought, FULL EXP 256 each, OFF 256 for the lead alone. Played again on 2026-12-26 with the search for GetExp in: the same amounts, MODERN also right after FULL EXP. Every Gen 4 cart on this Mac has that code once in its battle overlay, within reach of where it's looked for (`DsExpShareTest`, 2026-12-28), but for the Japanese Diamond / Pearl, another compiler's: no MODERN there.
  The Game Boy (GbGamePatches' `EXP1` / `EXP2`): the participants byte is written only while the game's battle byte says a wild (1) or trainer (2) battle is on (`ExpShare.mark`): outside one, Gen 2's wBattleParticipantsNotFainted shares its RAM with wSurroundingTiles and the PC's wBoxPartialData (pokecrystal's `SECTION UNION`). Gen 1's battle byte is wIsInBattle, the byte before wPartyGainExpFlags in every pokered build (`GbExpShareGateTest`); Gen 2's the config's wBattleMode. While a party Pokémon holds the Exp. Share (0x39) Gen 2 marks nothing: its holders' pass sets the byte itself. The mark used to stop at `GameRuntime.sampled`'s GBA-only return, so until 2026-11-19 it never reached a Game Boy game.
- **Level cap**: GAMEPLAY > LEVEL CAP, no Pokémon past the top level of the first boss NEXT BOSS has ahead (`LevelCap.kt`): getexp's two `cmp r0, #100` (before the EXP message, and before each one-level step of Task_GiveExpToMon's) become `cmp r0, #cap` with `bcc` / `bcs`, so a Pokémon at the cap gets nothing and one that reaches it mid-win stops with that level's EXP. Re-patched as the cap moves (worked out off the emu thread from the save's flags and the ROM's trainer table, every 2 s at most). Same getexp as EXP SHARE, so the same games (Ruby / Sapphire too: capped at 56 on Ruby rev 1 nobody gained, at 57 only its Lv 56) plus Let's Go, less Gaia (its first check was rewritten); N/A in a game without a NEXT BOSS list. Doesn't pause RetroAchievements. Played headless: a Lv 100 wild foe at 1 HP with the whole party sharing, FireRed rev 1 capped at 8 and Emerald at 12 (the Lv 7 / Lv 11 stopped at exactly the cap's EXP, everyone at or past it unchanged). Game Boy (2026-11-27, `GbGamePatches.levelCap`): Red / Blue / Yellow in every language and Gold / Silver / Crystal, each cart's GainExperience / GiveExperiencePoints loop hooked into a trampoline in its battle bank's padding (skips a Pokémon at the cap) and its `ld d, MAX_LEVEL` cuts set to the cap; the cap from the guide's world (Gold / Silver's since 2026-12-15: English carts only, the other languages have no GUIDE), so Japanese Green (no padding) is N/A. Played headless on Crystal rev 1 and the German Red: a Lv 5 one EXP short of Lv 7 won to Lv 7 without, to Lv 6 at exactly its EXP capped at 6, and gained nothing (no EXP line) capped at 5. The DS (`LevelCap.dsFind`, `pk_nds_level_cap_tick` in `pk_nds_field.cpp`, run after every frame by `pk_nds.cpp` and `nds_dump`'s `levelcap`; every DS core (note 108), the carts EXP SHARE's US table knows: Platinum US rev 1, HeartGold / SoulSilver US, Black / White / Black 2 / White 2): Gen 4's GetExp task gives EXP at `level != 100` -> `level < cap`, and Pokemon_ShouldLevelUp's (ARM9) next level `<= 100` -> `<= cap`, only while the battle overlay holds our bytes (the day care calls the same function on the field: put back the first frame the overlay's bytes aren't ours); Gen 5's EXP loop (`level >= 100` skip) and one-level step (returns without the rest of the EXP at 100), read by hand in Black's overlay 93 and found by bytes in the others. Gen 4 keeps a crossing win's whole EXP (the game adds it before the level-up check): the level stops at the cap and catches up once the cap moves, or when the game works the level out from the EXP (out of the PC or the day care: Pokemon_FromBoxPokemon / the day care's CalcLevelAndStats). Played headless with nds_dump on US Platinum rev 1: a Lv 10 given by the game's GivePokemon against a Lv 100 wild foe at 1 HP won to Lv 16 uncapped, stopped at Lv 12 capped at 12 (its EXP 4642, Lv 16's), then gained nothing at the cap; capped at 20 it reached Lv 16 and evolved, the cap staying in through the evolution scene and out (ARM9 back) on the field. HeartGold US: the three sites read the game's bytes, patched for the battle (its Lv 100 lead) and put back after it; SoulSilver US: the same bytes at the same places. Gen 5 not yet played in a battle. A game whose every level check asks one cap routine of its own (`LevelCap.findPartyLevelCap`: Modern Emerald's GetCurrentPartyLevelCap, behind its LEVEL CAP challenge option, which getexp, Rare Candies, the day care and the summary call) gets that routine's first instruction as `movs r0, #cap; bx lr`; played headless on Modern Emerald (note 101).
- **Auto refill**: GAMEPLAY > AUTO REFILL (`RepelRefill.kt`): while a REPEL has 1..20 steps left (the companion samples once a second; a bike covers ~15 steps in that), one more of the kind working (else the smallest the bag has) goes on top of them, so the game's "wore off" never comes. GBA: `refillRepel`, the field items' VarGet / VarSet / RemoveBagItem past the game's "still working" check, wherever the bag's REPEL USE works (SoulGold too); DS: `useGen4Repel` / `useGen5Repel` with `topUp` (the step byte capped at 255) in Platinum, HG / SS, Black / White and their sequels. Field only, controls free, no battle. Played headless on FireRed rev 1 and Emerald (3 steps left + a REPEL: 100 left three steps on, no message; without: the game's own box); the DS top-up not yet.
- **Quick hatch** (not a column): GAMEPLAY > QUICK HATCH, an Egg's summary gets HATCH (`QuickHatch.kt`). GBA: the Egg's cycles
  to 0 through SetMonData and the day care's step counter to 254, so the game's own step hatches it. DS (2026-12-13, English Black,
  White, Black 2 and White 2, any DS core: `hatchGen5Soon`): their step check hatches the first party Egg with no cycles left
  whatever the step counter says, so it's one write, the Egg's record in the save image in RAM with its friendship 0 and its
  checksum again (`gen4WithFriendship`). Played headless on Black 2 (an Egg at 0 cycles: "Oh?" and the hatch scene on the next
  step, IS_EGG 0 and friendship 120 after; at 5 cycles, nothing). Gen 4 (2026-12-13, US Platinum rev 1, HeartGold and
  SoulSilver, any DS core: `hatchGen4Soon`, `GEN4_QUICK_HATCH_CARTS`): Gen 3's rule, the party walked only when the day care's
  u8 counter (struct Daycare +0x1DC: body + 0x1654 Platinum, + 0x15FC HG / SS) reaches the cycle length, 255 or 230 on the
  cart's own dates unless GameTime has a penalty, so the Egg's friendship goes to 0 the same way and the counter to one below
  today's length; an Egg ahead the walk would bring to 0 (cycles at or under 1, 2 with Flame Body / Magma Armor) refuses.
  Played headless on all three (a record made an Egg at 0 cycles, the counter at 254: "Oh?", the scene and the nickname
  question on the next step, IS_EGG 0 and friendship 120 after; without the counter, or at 5 cycles, nothing hatched).
  Diamond / Pearl rev 5 hatched headless too (day care at body + 0x141C), offered since their field read (note 67, 2026-12-18).
  Boundless Black 2 v1.0.9, v1.1.0 and the Definitive
  Edition too (`gen5QuickHatchOffered`, note 71), any DS core. Not yet: the other languages, the other DS hacks.
- **Built-in cheats** (not a column): CHEATS > BUILT IN, INFINITE HP / INFINITE PP / MAX MONEY (`BuiltInCheats.kt`), written
  between frames while CHEATS is on (achievements pause). GBA: wherever the config maps gBattleMons / the money. A move takes PP from the party's record as well as
  gBattleMons, so both are refilled (`PartyRefill`, C: `pd_party_refill`): the record only while its checksum holds and none of its
  PP is above the battle's, since the game can have it open between two frames. DS (2026-12-13,
  English Black, White, Black 2 and White 2, not a hack on their header, any DS core: `BuiltInCheats.GEN5_CARTS`, `stepGen5`): the
  battle read from the running proc as the reader does (overlay 93 / 167); the player's Pokemon out (member 0, 0-1 in a double,
  0-2 in a triple / rotation) are written in both of the main module's BTL_POKEPARAM copies (lists at +0xCC and +0x1B4, matched by
  the id at +0x19: the battle changes both as a turn plays, and a write into one alone left the other counting down), HP (+0x10)
  to its max (+0x0E) while above 0, each move's PP (+0x104 + 14n + 2) back to what it had when it came out; money the save image's
  u32 (Black / White 0x21200, the sequels 0x21100) held at 9,999,999. Played headless with nds_dump on all four (a wild battle,
  the writes made every frame: three turns of the foe's hits, HP and PP unchanged in both copies; without them both fell), money
  through an in-game save (the save file's u32) and a reboot from it (the trainer card's $9999999). A hit past the whole HP (a
  recoil move's) still knocks it out. Gen 4 (2026-12-13, English Platinum rev 1, HeartGold and SoulSilver, not a hack on their
  header, any DS core: `BuiltInCheats.GEN4_CARTS`, `stepGen4`): the battle the field's child app's BattleSystem as the reader finds
  it (`gen4BattleSystem`); the player's own Pokemon out (battler 0, and 2 in a double; one not in BattleSystem.parties[0] by
  personality, a multi battle's partner, is left alone) written in both places the battle keeps it: the BattleContext's BattleMon
  (+0x2D40 + 0xC0 n: HP s32 +0x4C to max +0x50 while above 0, PP +0x2C back to what it had when it came out) and its record in the
  battle party (parties[0], +0x68: the party fields' HP and block B's PP, checksum and encryption again, `gen4WithHpPp`; PP only
  while its moves are the BattleMon's), which BattleMon_CopyToParty fills after each hit and move and the battle hands back to the
  save; money TrainerInfo's u32 in the save in RAM (body + trainer + 0x14) held at 999,999 (MONEY_MAX). Played headless with
  nds_dump on all three, the writes made every frame from a Python copy of `stepGen4` over the tool's stdin: a scripted wild
  battle (Platinum StartWildBattle 0x124, HG / SS WildBattle 589, a Lv 60 / 100 SNORLAX), three turns of its hits with HP and PP
  unchanged in both copies (both fell without them); a double trainer battle (Platinum's ZAC & JEN, HG / SS's JO & ZOE) with
  both of the player's held (Platinum's second Pokemon lost 92 HP without); money through an in-game save and a reboot from it,
  the trainer card showing $999999; at the end of a Platinum wild battle the save's party had the HP and PP held (HP 63 of 210 without). dsp_dump (DSperate, x86_64 interpreter; it gains poke8 / 16 / 32 and echo): a Platinum wild battle (Ravaged Path), PP held over four turns (fell without), HP poked down to 100 put back to full through the core's write and held through a turn. BananaDS has no headless tool, not tried on a device. The HP bar keeps its own copy and shows the last hit until the next change. Boundless Black 2 v1.0.9, v1.1.0 and both Definitive Editions too (note 71).
  Not yet: the other
  languages, the other DS hacks.
- **Shiny alert**: GAMEPLAY > SHINY ALERT (`ShinyHunt.kt`): counts wild battles per game and, on a shiny foe, turns FF off, lets go of turbo, plays the fanfare and says so on the game screen. Where battlers read shiny (the configs SHINY ODDS marks: retail FireRed / LeafGreen / Ruby / Sapphire / Emerald and the hacks in its list), and (2026-11-18) the Game Boy Color and DS games by their own rules (`shinyAlertWorks`): Gen 2's DVs (`gen2Shiny`: Gold / Silver, Crystal and its hacks, not Polished Crystal's own bit), Gen 4 / 5's trainer and secret IDs against the personality (`gen45Shiny`; a hack with other odds, Renegade Platinum's shiny-rate build, is read at the retail rule); and (2026-12-04) X / Y and Omega Ruby / Alpha Sapphire, whose foe is read as its own record through the battle's objects (`Gen6Reader.foeSide`: wild = it carries the player's trainer ID; found in dumps of two Omega Ruby wild battles and read the same in one of X's; not yet seen on a trainer battle or on a device), and (2026-12-14) Sun / Moon / Ultra Sun / Ultra Moon the same way (the record's link at +0x2F8, the party stats apart: an Ultra Sun and a Moon wild battle dumped); else N/A. Checked on the `firered_shiny_battle` / `emerald_shiny_battle` fixtures (`ShinyHuntTest`) and the rules alone (`GbDsShinyTest`); no Game Boy / DS shiny battle fixture yet.
- **Last ball**: the BATTLE tab's ball button (COMPANION > LAST BALL, `BattleBall.kt`): BAG picked, then the player's controller caught at `OpenBagAndChooseItem` before the bag opens: RemoveBagItem (the bag's own ItemUseInBattle_PokeBall does it), the ball into `gSpecialVar_ItemId`, the controller on `CompleteWhenChoseItem`, the fade's active bit cleared and `BeginNormalPaletteFade(all, 0, 0, 0)`. The functions come from the ROM through the config's `completeWhenChoseItem` / `battlerControllerFuncs` (agbcc's shape), RemoveBagItem from the field items' table; shown only in a wild battle with one foe and room for a catch, GEN 4 look. Played headless: FireRed rev 1 (a POKé BALL, through "Gotcha!" and the nickname question, the bag's last one gone) and Emerald (an ULTRA BALL); then (2026-11-18) Japanese Emerald (an ULTRA BALL) and German FireRed (a POKé BALL), and `BattleBallTest` reads the functions from every retail FireRed / LeafGreen / Emerald / Ruby / Sapphire cart in every language (Ruby / Sapphire's OpenBagAndChooseItem is 0x38 before CompleteWhenChoseItem, not 0x3C); Ruby rev 1 caught a PIKACHU with an ULTRA BALL headless. Platinum (2026-12-15, any language: `NdsBattleTaps.PLATINUM`'s `bag`) taps the game's battle bag instead (battle_bag.c's touch rects): BAG, then LAST USED ITEM when the bag's cursor (FieldSystem +0x98, its battle part: the Poké Balls pocket's page at +0x16, the last used item at +0x1E) says it's this ball, else the pocket and the ball's panel on the page it opens on, then USE (`dsBallThrow`); played headless with eight kinds of ball over two pages (the first page arrow on a pocket that opens past its first page is lost, so other pages get no button). HeartGold / SoulSilver the same way (`NdsBattleTaps.HEARTGOLD`'s `bag`, the cursor at FieldSystem +0x94: its battle part as Platinum's after a throw, headless): LAST USED ITEM and the pocket's panels threw the chosen balls, but which page the pocket opens on isn't checked there, so its panels only when every ball fits on one page (`Gen4Battle.bagPageKnown`). Black / White the same (`NdsBattleTaps.GEN5`'s `bag`: Gen 4's places; `gen5BallCursor`: GameSystem +0x238 points at the cursor, the pocket's page at +0x1C, slot +0x24, last used item +0x28, its pocket +0x2A, found by throwing from both pages of Black's pocket headless): LAST USED ITEM and a page 2 panel threw headless, the pocket opened on its stored page; White's cursor read the same after a throw. Black 2 / White 2 not mapped. Gen 5 keeps its balls in the Items pocket, so they're told by id there (`isGen5Ball`). In every game the Master Ball (`isMasterBall`) is offered only when it was the last ball thrown.
- **Boss retry**: GAMEPLAY > BOSS RETRY (`updateBattleRetry`, `SaveStates.retryFile`): a state on the first sample of a trainer battle (`isTrainerBattle`), and after a battle that ended with the whole party fainted the TIP-style card (`BattleRetryAsk`); RETRY loads it like a slot (undoable). Wherever the reader says trainer or wild: the Gen 3 GBA reads, Black / White / Black 2 / White 2, and (2026-11-18) the Game Boy games (wIsInBattle / wBattleMode: 1 wild, 2 trainer) and HeartGold / SoulSilver / Platinum and the hacks on them (the battle type's trainer bit), checked on the `gold_trainer`, `origin_heartgold_trainer` and wild fixtures; (2026-12-15) the Game Boy loss played headless (`GbBossRetryLiveTest`, opt-in: no code of their own: Gen 1's wIsInBattle 2 and Gen 2's wBattleMode 2 already give `isTrainerBattle`, and co-op refuses it as on the GBA; a YOUNGSTER battle started through the game's own trainer loading (Gen 1 wCurOpponent, Gen 2 a queued `winlosstext` / `loadtrainer` / `startbattle` script) in English Red, Blue, Yellow, Gold, Silver and Crystal from the collected saves, lost and won, `GameBattleRetry` fed by the app's readers every 30 frames: it asks after the loss only); and (2026-12-14) the 3DS games (X / Y, Omega Ruby / Alpha Sapphire, Sun / Moon / Ultra Sun / Ultra Moon), by the foe's own record (`PokeDaisyActivity.n3dsObserve`: Azahar's state into the retry file, loaded through the session; not tried on a trainer battle yet). Not played on a device yet.
- **Low HP beep / field poison**: GAMEPLAY > LOW HP BEEP / FIELD POISON, OFF = a game-option patch each (`QuietPatches.kt`): HandleLowHpMusicChange's `bl PlaySE` (SE_LOW_HEALTH 83 FireRed family / 90 Emerald family: the one call of that id whose target the m4aSongNumStop ones don't share, within 0x60 bytes of one of those since 2026-12-22: without that, Elite Redux 2.65.3b and Too Many Types 2 were given an unrelated place; gcc's `adds r0, #88` and an instruction before the `bl` read too, so 30 more ROMs have it, the C hosts' finder the same on all 188 here; a lead at 2 HP into a wild battle, song 90 (83) on a player without and never with, on Generation 3 Evolved 1.0.26, Wishes 1.3.2, Super Emerald 1.8, RecordKeepers, Monomyth 1.2 and Clover) becomes two `nop`s; UpdatePoisonStepCounter's `bl DoPoisonFieldEffect` (after the SECRET_BASE map type check, before its switch) becomes `movs r0, #0`. Every retail FireRed / LeafGreen / Emerald / Ruby / Sapphire cart (`QuietPatchesTest`) and the hacks on that code. Played headless on FireRed rev 1: a poisoned lead walking ten steps, 127 HP -> 125 without, 127 with. gcc's builds (`QuietPatches.poisonNewer`, the expansion's inlined UpdatePoisonStepCounter): Heart and Soul (note 100), Dreamstone Mysteries (0x08125E4C) and Platinum Emerald v0.52.1 (0x081058CC) and v0.54.8 (0x0810704C), each walked headless on its own save with the lead poisoned by its status word: Dreamstone 24 tiles, 35 HP -> 29 and the poison mosaic each fourth tile without, 35 and no mosaic with; Platinum Emerald 12 steps in the bedroom, 27 -> 24 without, 27 with (both builds). Modern Emerald (0x08106506, note 101): its UpdatePoisonStepCounter isn't inlined, the `bl` followed by `subs r0, #2` (gcc's r0 == FLDPSN_FNT); 24 steps in Oldale, 19 HP -> 13 without, 19 with. Generation 3 Evolved (1.0.26 0x0814004C) and Heart and Soul Legends (M9.17f 0x081749A8, M9.16 0x08179FA0: all inlined, `QuietPatches.poisonInlined` makes the fourth step's `bne` a `b`), 2026-12-22: 28 steps, 33 HP -> 19 and 21 -> 7 without, no HP lost with. The other expansion hacks here have no step counter for it (the Gen 5 rule). On the DS (2026-12-13), LOW HP BEEP OFF: Black / White and Black 2 / White 2, US / Europe, on every DS core (note 108). Each frame the battle's sound manager walks its eight battlers and asks the HP gauge's colour (`bl <gauge>; cmp r0, #2; bne; movs r7, #1`): one red asks for the low-HP sound, none for the song back. The native side makes that `cmp r0, #0xFF` while the code holds the game's bytes (pk_nds_field.cpp's `pk_nds_low_hp_quiet_tick`: Black 0x02208AB6, White 0x02208AD6, Black 2 0x021F1966, White 2 0x021F19A6; no decomp, found by the sound handle that starts only with the lead in the red, nds_dump's watch). Played headless on each cart's save: the lead at 5 HP into a wild battle started the low-HP sound player without the patch, not with it; at full HP neither. Boundless Black 2 v1.0.9, v1.1.0 and the Definitive Edition too (note 71), on every DS core. Gen 5 has no field poison damage (a poisoned Black 2 lead walked 16 steps at full HP): FIELD POISON stays N/A on the DS. Platinum (USA, rev 1) and HeartGold / SoulSilver (USA) too (2026-12-13), every DS core: SysTask_UpdateRedHPSound (pokeplatinum's battle_main.c; HG / SS's battle overlay 12) asks each battler's gauge the same way with red = 1 (`movs r2, #0x30; bl HealthBar_Color; cmp r0, #1; bne`), made `cmp r0, #0xFF` while the battle's code holds the game's bytes (Platinum 0x0223D02A in overlay 16, HG / SS 0x022398F2 in overlay 12; the US carts only). Played headless on each cart's save (a wild battle started by the game's own wild battle script command): with the lead at 5 HP a sound player more ran without the patch than with it or at full HP, and turning it on mid-battle stopped the sound already going, off again started it. FIELD POISON OFF on the same three (2026-12-13), every DS core: every step the field overlay's Field_UpdatePoison (pokeplatinum's overlay005/field_control.c; HG / SS's FieldSystem_UpdatePoison in overlay 1) counts the save's poison steps modulo 4 and on 0 calls Pokemon_DoPoisonDamage; its `cmp r0, #0; beq` after the count made `cmp r0, #0; nop`, so each step returns FALSE before the damage (no HP lost, no flash, no fainting on the way) while the field's code holds the game's bytes (pk_nds_field.cpp's `pk_nds_field_poison_quiet_tick`: Platinum 0x021D2BBC in overlay 5, HG / SS 0x021E7974 in overlay 1; found by the party record's HP write in a poisoned walk, nds_dump's watch and its callers). Walked headless on each cart's save with the lead poisoned by its status word, 24 steps: Platinum 210 -> 204 HP without, 210 with; HeartGold 321 -> 309 / 321; SoulSilver 294 -> 282 / 294; turned off after the first 24, the next 24 hurt again.
- **Always catch**: GAMEPLAY > ALWAYS CATCH, ON = a game-option patch (`AlwaysCatch.kt`): Cmd_handleballthrow's `if (gLastUsedItem == ITEM_MASTER_BALL) shakes = BALL_3_SHAKES_SUCCESS` has its `bne` made a `nop`, so every ball thrown at a wild Pokémon gets the Master Ball's three shakes (trainer battles and the tutorials are turned away before that). Two shapes: agbcc's (`ldrh; cmp #1; bne +0; movs rS, #4` after the shake loop) and gcc's (`ldrh; cmp #1; bne +0; b <movs r1, #4; movs r0, #0; bl BtlController_EmitBallThrowAnim>`), taken only when the function is entry 0xEF of a battle script command table the code loads. Retail FireRed / LeafGreen (rev 0 / 1), Emerald, Ruby / Sapphire (rev 0 / 1 / 2), Royal Sapphire, Crystal Advance Redux, Modern Emerald. The hacks with their own ball code (2026-12-22, `AlwaysCatch.findOdds`): the sure catch's `if (odds > 254)`, whose side is then always taken (`bls` a `nop`, `bhi` a `b`), told by what each side does (four shakes thrown; 0xFF0000 / odds worked out) and by a loaded command table running its function; a foe at full HP made a rate-3 species, one Poke Ball: broke free without and caught with in Pisces, Wishes of Tomorrow 1.3.2, Generation 3 Evolved 1.0.26, Quetzal Alpha 9.0 and Rhythm 1.7.1. 171 of the 188 GBA ROMs here have it (86 before); not Generation 3 Evolved 1.1.6 and 1.1.7 (they check that code while they run: note 122, `GuardedCode`), Amethyst, Hyper Emerald, Elite Redux (no odds in it), Journey or Emerald Rogue. Played headless on Royal Sapphire and Modern Emerald (a Lv70 RAYQUAZA at full HP, one ball: caught with the patch, broke free without). Pauses RetroAchievements (`setAlwaysCatchActive`); left out during a Nuzlocke run. The Game Boy (2026-12-14, `GbGamePatches.catchPatch`): Gen 1's ItemUseBall.loop (`call Random; ld b, a; ld hl, wCurItem; ld a, [hl]; cp MASTER_BALL; jp z, .captured`) and Gen 2's PokeBallEffect (`cp BATTLETYPE_TUTORIAL; jp z, .catch_without_fail; ld a, [wCurItem]; cp MASTER_BALL; jp z, .catch_without_fail`, both jumps to the same place) have the Master Ball's `jp z` made a `jp`, found by shape, one in the cart: English Red / Blue / Yellow / Gold / Silver / Crystal (rev 0 / 1), and any other language or hack holding the same bytes (the German carts weren't at hand). The trainer check, the full box and Gen 1's ghosts (Pokemon Tower's unidentified ghost and the Marowak) come before it and stay. Played headless with `rompatch` from the collected saves (a wild battle poked in: Gen 1's wCurEnemyLevel / wCurOpponent, Gen 2's `loadwildmon; startbattle` queued as a map script), one Poke Ball at a Lv 70 legend at full HP: Red and Yellow "You missed" without, "All right! ... caught" with; Gold and Crystal "broke free" without, "Gotcha!" with. Not in the Linux / 3DS hosts (their game options are the GBA's C ports). On the DS (2026-12-13): Black / White (battle overlay 93) and Black 2 / White 2 (167), US / Europe, on every DS core (note 108): the battle server's catch routine opens with the Master Ball's rule (`cmp r0, #1; bne <formula>; movs r0, #3; strb r0, [shakes]; return 1`), its `bne` made a `nop` by the native side each frame the overlay holds the game's bytes (pk_nds_field.cpp's `pk_nds_always_catch_tick`; no decomp, traced from the ball's bag write in a Black 2 battle). Played headless on each cart's save (a Lv 3-4 PATRAT / PURRLOIN on Route 1 / Route 20, one POKé BALL: broke free without, caught with). Gen 4 (2026-12-13): Platinum (USA, rev 1; overlay 16, 0x0224A94A) and HeartGold / SoulSilver (USA; overlay 12, 0x02247614, the same code in both), every DS core: pret's pokeplatinum BattleScript_CalcCatchShakes / pokeheartgold BattleSystem_CalculateBallShakes, after the shake loop `ldr r0, [ctx, #0x128]; cmp r0, #1; bne +0; movs r5, #4` (the Master Ball's four shakes), its `bne` made a `nop` the same way. Played headless on each cart's save (a scripted wild battle against a Lv 70 MEWTWO at full HP, the bag's ball pocket given ten POKé BALLs, one thrown: broke free without, caught with). Boundless Black 2 v1.0.9, its Definitive Edition and v1.1.0 (2026-12-13, note 71: the routine byte for byte at Black 2's address in its overlay 167), on every DS core. Not yet: Platinum rev 0, the other languages, the other DS hacks and Boundless's other builds.
- **Easy fishing**: GAMEPLAY > EASY FISHING, ON = a game-option patch (`EasyFishing.kt`): Fishing_CheckForBite's coin toss `beq` becomes `b` and Fishing_CheckMoreDots' `strh` of FISHING_START_ROUND a `nop`, both functions three apart in the task's step table. Every retail FireRed / LeafGreen / Emerald / Ruby / Sapphire cart (`EasyFishingTest`) and the hacks on that code. Called headless on retail Emerald: CheckForBite on a fishing map bit 6 of 8 times unpatched, 8 of 8 patched; CheckMoreDots with rounds left went back to the dots unpatched, on to the hook patched. pokeemerald-expansion and its relatives (2026-12-22, `EasyFishing.findNewer`): the roll that ends in "no bite" (told by CHECK_FOR_BITE's opening and its two abilities) never does, and the step that starts another round doesn't. Called headless 16 times each on a map made to have fish, some "no bite" without and 16 of 16 bites with, one round leading to the hook: Imperium, SoulGold 1.2.1, Seaglass, Wishes 1.3.2, Generation 3 Evolved 1.0.26, Super Emerald, Platinum Emerald 0.54.8, Modern Emerald; the bite alone (one round already) in Pisces, R.O.W.E. and Super Mariomon 1.5.2. N/A: Lazarus, Dreamstone and Elite Redux (every cast bites and hooks), Epsilon Emerald (a roll of its own), Journey (three), Radical Red, Crestfall, Heart and Soul Legends, RougeRogue. The Game Boy (2026-12-14, `GbGamePatches.fishPatch`): Gen 1's ItemUseGoodRod (`call Random; srl a; jr c, .SetBite`, carry = no bite) has its `jr c` made two `nop`s, and the Super Rod's toss too: Red / Blue's ReadSuperRodData `ret c` a `nop`, Yellow's ItemUseSuperRod `call Random` a `ld a, 1; nop` (its `and 1` then leaves the bite); the Old Rod always bites. Gen 2's Fish (`call Random; cp [hl]; jr nc, .no_bite`, the fish group's bite chance) has its `jr nc` made two `nop`s. All of a cart's rolls or none, each shape one in the cart: English Red / Blue / Yellow / Gold / Silver / Crystal (rev 0 / 1), and any cart holding the same bytes (no German one at hand). Called headless 16 times each with `gbfar`: Red's Good Rod 7 bites unpatched, 16 patched (its Super Rod 3 of 8, 8 of 8); Yellow's Good Rod 5 of 16 / 16 of 16, its Super Rod 6 of 16 / 16 of 16; Crystal's and Gold's .Fish over a group with a 50% bite came back with the group's species 16 of 16 patched, by chance without. Gen 1 and Gen 2 have no rounds of dots. Not in the Linux / 3DS hosts. On the DS (2026-12-13): Black / White and Black 2 / White 2, US / Europe, on every DS core (note 108). As the rod goes out the field's code asks for a bite: no fishing rate in the zone = nothing, a rippling spot always bites, else the rate (doubled by the lead's ability) against a random 0..99 (`cmp r0, r4; bls <bite>`, then the "Not even a nibble" return). The native side makes that `bls` a `b` while the code holds the game's bytes (pk_nds_field.cpp's `pk_nds_easy_fishing_tick`: Black 0x021AA1E6, White 0x021AA206, Black 2 0x021A1A5C, White 2 0x021A1A9C; no decomp, found by the reads of the zone's fishing rate byte as the rod went out, nds_dump's watch). Gen 5 has no rounds of dots: the wait, the window for A ("Reeled it in too late!") and pressing early ("Reeled it in too quickly!") stay the game's. Played headless on each cart's save (Undella Town's beach in Black / White, Aspertia City's pond in Black 2 / White 2, a SUPER ROD poked into the Black 2 / White 2 key items): 20 casts with the game's random state poked to 20 seeds, 10 bites without the patch and 20 with on every cart, and A on the bite started the wild battle. Gen 4 (2026-12-13): Platinum US rev 1 and HeartGold / SoulSilver US, on every DS core. pret's WildEncounters_TryFishingEncounter (Platinum, overlay 6) / FieldSystem_PerformFishEncounterCheck (HG / SS) return no bite when the map has no fishing slots for the rod, else `if (LCRNG_RandMod(100) >= rate) return FALSE` (HG / SS add the walking Pokémon's friendship to the rate), compiled `cmp; blt <bite>` then the `movs r0, #0` return: the native side makes that `blt` a `b` (Platinum 0x022410DA, HG / SS 0x02246FD2, each guarded by four halfwords round it). The FishingTask's wait, the window for A and both early / late messages stay the game's (Gen 4 has no rounds of dots either). Played headless with nds_dump: the decision called on a fishing map with the LCRNG (Platinum 0x021BFB14, HG / SS 0x021D15A8) poked to 20 seeds, Platinum (Twinleaf Town's pond, OLD ROD) 2 bites without the patch and 20 with, HeartGold (Olivine City) and SoulSilver (Fuchsia City) 13 and 20; a real cast in Platinum (the rod registered, Y) and the game's own fishing task started by calls in HG / SS (its CreateFishingRodTaskEnv + FieldSystem_CreateTask: the pier's tile refused the rod) bit, and A on the bite started the wild battle in all three. DSperate (dsp_dump, Platinum): the patch in and out on the field. Not yet: the other languages, the DS hacks.
- **Mirage Island**: GAMEPLAY > MIRAGE ISLAND, ON = a game-option patch (`MirageIsland.kt`): time_events.c's IsMirageIslandPresent (a party Pokémon's personality low half against GetMirageRnd's top half) starts `movs r0, #1; bx lr`, so Route 130's on-load script always picks the island's layout. Found by code (GetMirageRnd's two VarGets of 0x4024 / 0x4025, then its one caller reading MON_DATA_SPECIES): every retail Ruby / Sapphire / Emerald (Japanese too, `MirageIslandTest`) and the hacks on that code; FireRed / LeafGreen and gcc rebuilds N/A. Pauses RetroAchievements. Played headless on retail Emerald (a warp into Route 130 at 38, 18): open sea without the patch, the island with it (gMapHeader.mapLayout 0x0844AE48 against 0x08417FC4). Not in the Linux / 3DS hosts.
- **Skip nicknames**: GAMEPLAY > SKIP NICKNAMES, ON = a game-option patch (`SkipNicknames.kt`, 2026-12-22). The catch script's `printstring; waitstate; setbyte MULTIUSE_STATE, 0; trygivecaughtmonnick` becomes three `waitstate`s and a 4 (the command's step after a NO), each gift's yes / no `msgbox` a `setvar VAR_RESULT, NO`, and CB2_EggHatch's two question steps its fade out and its way back. Found in 185 of the 188 GBA ROMs here at least in part; the row needs the catch: N/A in Petalburg Dynasty, RougeRogue and Super Emerald. No egg in Heart and Soul Legends; no gifts in Amethyst, Let's Go, Recharged Emerald / Yellow and the Spanish Team Rocket; SoulGold's catch is a menu and stays. The Game Boy (`GbGamePatches.nickPatch`): Gen 1's AskName goes to .declinedNickname, Gen 2's four `call YesNoBox` are `scf`. N/A: PureRed / Blue / Green, Shin, Crystal Clear, Polished Crystal. Played headless, out and in: catch, gift and egg in Emerald, FireRed rev 1, Sapphire rev 1, Unbound, Too Many Types 2, Seaglass, Generation 3 Evolved 1.0.26, Monomyth 1.2, Wishes 1.3.2 and Crystal rev 1; gift and egg in SoulGold 1.2.1; the catch in GS Chronicles, Generation 3 Evolved 1.1.7 (which checks its own code) and Red. A full party's "sent to the PC" in Emerald, FireRed, Monomyth, Red and Crystal. Prism and the others by code only.
- **POKéMON CENTER**: the summary's CENTER (heal, relearn, forget a move, nickname) and the QUICK MENU's HEAL (`PokemonCenter.kt`): the game's own specials - HealPlayerParty, TeachMoveRelearnerMove's screen, MoveDeleterForgetMove, ChangePokemonNickname - found in gSpecials by agbcc's code, run by a few script commands in free EWRAM (0x0203FFD8). Every retail FireRed / LeafGreen / Emerald / Ruby / Sapphire (all languages) and most binary hacks; CFRU rewrote ChangePokemonNickname (no NICKNAME there); RELEARN needs a TM screen table (`tmFnsFor`) and the learnsets; Ruby / Sapphire, with no TM screen table, run the Fallarbor tutor's own script instead (`centerRelearnScript`: `special DisplayMoveTutorMenu`, which fades, opens the screen and hands the field back by itself; Ruby rev 1 headless, 2026-11-18). FireRed's relearner needs LoadStdWindowFrameGfx first: its words use the message box's palette, which the recap after a loaded save replaces. Played headless on FireRed rev 1 (all four, the relearner right after loading), Emerald (relearner) and Ruby (the move checks). The DS games (retail Platinum USA rev 1, HeartGold / SoulSilver USA, Black / White, Black 2 / White 2; `DsCenter.kt`, 2026-12-14): HEAL THE PARTY, the QUICK MENU's HEAL and FORGET A MOVE as plain writes to the party's records in main RAM (HP to max, status 0, PP to the cart's PP plus a fifth per PP Up; FORGET moves the later moves, PP and PP Ups up), each record put back in the form it was found in (HG / SS keep a slot's blocks decrypted between frames, flags clear), so every DS core runs it; free field only. Checked headless on each game's save (nds_dump): poisoned, HP 1 and PP 0 written in, the game's party screen showing it, then HEAL and the party screen full; FORGET on HeartGold and Black saved in game and read back after a reboot (HeartGold's damaged party too). RELEARN A MOVE is picked on the companion (2026-12-14): the moves the cart's level-up list gives it up to its level that it doesn't know, written into its record like a TM (note 109: full PP, PP Ups cleared, never over an HM's move), so it needs no Move Reminder; checked on each game's save with the TMs' runs, HeartGold and Black saved in game and read back after a reboot. NICKNAME is typed on the companion's letter keys (the game's naming screen is an overlay the field can't open): the name written into the record's block C in the game's characters (Gen 4's table, Gen 5's UTF-16), the nicknamed bit set unless it's the species' own name, the Name Rater's rules kept (not an egg, not a Pokémon from a trade: its OT's ID and name must be the trainer's), up to ten characters; checked with the TMs' runs, HeartGold and Black saved in game and read back after a reboot. Boundless Black 2 v1.0.9, v1.1.0 and both Definitive Editions (2026-12-15, note 71): all four, played headless the same way with the Definitive Edition's save, saved in game and read back after a reboot; RELEARN's list comes from the cart's level-up lists (checked against the game's MOVE RELEARNER on an added species too).
- **Party and move order on the DS** (PARTY's drag, the summary's SWITCH and its move drag; `DsPartyOrder.kt`, 2026-12-14): retail Platinum USA rev 1, HeartGold / SoulSilver USA, Black / White, Black 2 / White 2, on every DS core. A move moves with its PP and PP Ups inside block B; two Pokémon trade whole records, on a frame where the game isn't reading either (`DsCenter.Open.atRest`). Free field only. Checked headless (nds_dump) on HeartGold (the first two slots traded, a third's moves moved) and Black (the same): the game's party screen shows the new order, and both saved in game and read back after a reboot. Platinum, SoulSilver, White, Black 2 and White 2 run the same code (records as HEAL found them) but weren't played. Boundless Black 2 v1.0.9, v1.1.0 and both Definitive Editions (2026-12-15, note 71): two slots swapped and a move moved, the game's party and summary screens showing it, saved in game and read back after a reboot.
- **Shiny odds**: GAMEPLAY > SHINY ODDS, a new wild foe made shiny at the odds picked (`ShinyOdds.kt`).
- **Player look**: MAKEOVER > PLAYER LOOK, the player as another game's hero (`PlayerLook.kt`); RIVAL LOOK dresses the rival too (Emerald, Ruby, Sapphire). ◐ on Crystal: FOLLOWER alone (note 58).
- **Area map**: the MAP tab's and the HUD minimap's AREA map, a cave's or a building's own map with its floors (every building, a house too), and a town's or a route's own map outdoors (`AreaMap.kt`), with its item balls and hidden items marked (`AreaMarkers.kt`), greyed once the save has taken them.

## Where it's decided

- **Area map** (the DS games have no row: `DsAreaMap.kt` reads any cart's own movement grids): `gamedata/gen3/area_maps.toml` by ROM CRC32 (`AreaMapTablesGen.kt`), written by `scripts/gen_area_maps.py
  --scan <ROM folder>` from EXPAND's rows and the ROMs; a ROM it can't do is listed at the file's end with why. Check with
  `make test-quick T='*AreaMapTest'` (every row against its ROM, drawn). The marker fields come from
  `gen_area_maps.py --markers <ROM folder>` (merged into the rows; `make test-quick T='*AreaMarkersRomTest'` compares them
  with the guide).
- **EXPAND**: `shared/src/commonMain/cpp/pk_wide_games.h`, generated by `scripts/gen_wide_tables.py` (retail by SHA-1, the
  hacks in its `HACKS`; `pending` ones only in `verify_wide.py`'s build). Check with `scripts/verify_wide.py`. A
  randomized retail ROM goes by retail's CRC (`WideScreen.tablesCrc`, `RandomizedRetail`), the field reads too. An
  unknown hack proven to keep retail's engine gets a rebuilt row under its own CRC (`RetailEngine`, `pk_wide_add_derived`).
- **Battle buttons**: `NativeConfig.hasBattleInputAddrs` (gBattlerControllerFuncs + the action / move input
  handlers). Ruby / Sapphire: pokeruby's ELFs (its static controller functions, the same in both games and in rev 2),
  the other languages mapped by `port_retail.py` (Japanese R / S's HandleInputChooseMove read off the game headless,
  its `HEADLESS` table) and checked by `verify_ports.py` (action, FIGHT, BAG and POKéMON handlers on every port). One-press
  picks walked and written headless on English Sapphire rev 1 (`sapphire_rev1_battle`), German Sapphire rev 1 and
  Japanese Sapphire rev 1; the other ports' cursors are mapped through the literal pools (English's RAM in the Western
  ones). The POKéMON switch (2026-11-18): R / S's party menu keeps its cursor in a sprite's data, not in a gPartyMenu - the one in-use,
  invisible sprite whose callback is SpriteCallbackDummy (`SwitchAddrs.cursorSpriteCallback`), checked headless on English and French
  Ruby rev 1 (DOWN, A, SHIFT sent slot 1 in; gPlayerParty in battle order while the menu is up, as FireRed's); not Japanese R / S.
- **Hide battle menu** (two screens; not a column: it follows the battle buttons): `PokeDaisyActivity.battleMenuHideSupported`
  (a BPR / BPG / BPE header, or Ultra Violet's PUVV, running as FireRed / Emerald with the battle buttons' addresses and the one-press picks' cursors:
  the D-pad steers the hidden action menu by writing gActionSelectionCursor, `HiddenMenuSteer`), the menus found on screen by
  `pk_wide.c`'s `menuHideBegin` (no address of its own; gBattleTypeFlags keeps doubles' and the Safari Zone's). Checked
  headless on English FireRed rev 1 and Emerald (mgba_dump `battlemenu`), then (2026-11-15) a wild battle in every covered
  game, both menus hidden with the sign drawn (`battlemenuinfo`): FireRed rev 0 / 1, LeafGreen rev 0 / 1, Emerald, German / Spanish /
  French / Italian Emerald, Spanish FireRed / LeafGreen, Emerald Kaizo, Emerald Legacy, randomized FireRed rev 0 / 1 and Emerald,
  Modern Emerald, Recharged Emerald (three builds: its message box is a band with no right edge), Rocket Edition, Ash Gray and its
  fork, Ghost Grey v1.0.1 / v1.0.4 (white on black text with no shadow colour), Let's Go Pikachu / Eevee; then (2026-11-18, once their
  cursors were mapped) German / French / Italian / Japanese FireRed and LeafGreen and Japanese Emerald. The Japanese boxes draw an inner
  edge with the frame's T + 6 tile, so the plain middle is T + 7 (the Western ones' too). Ruby / Sapphire too (2026-11-18): their cursor is
  sprites (menu_cursor.c), hidden for the frame with the menu (the shown OBJ entries whose top is inside the box), and their empty
  message box has no text tiles of its own, so the sign borrows the hidden menu's (off screen that frame); both menus hidden with the
  sign drawn on English Ruby rev 1. Ultra Violet too (2026-11-24): FireRed rev 0 under its own code PUVV, which the check now takes;
  both menus hidden with the sign drawn on its own save. Gold, Silver and Crystal in English, German, French, Italian and Spanish too (2026-11-28 / 12-01, `gbBattleMenuHideSupported`): no BG layer to
  swap per line, so the finished frame is painted over (`pk_wide_gb.c`'s gbmFinish, the renderer's finishFrame wrapped): the action menu's
  box (rows 12-17 from its left column to 18: column 8 in English / Italian, 6 in French / Spanish, 4 in German, found by its drawn corners) becomes the empty text box from that box's own cells, the move menu (its box and the TYPE box over the
  player's picture) gets rows 8-17 as the last hidden action menu left them, the sign in the box's ink and paper. The D-pad steers the
  2 x 2 by presses (`BattleInputController.steerGbLocked`: a pick without the A). Both menus hidden with the sign drawn headless on all
  15 carts (mgba_dump `battlemenu` / `battlemenuinfo`; the European Gold / Silver saves boot the English carts too). Only while wBattleMode is
  set (the app passes `Gen2Config.battleMode` where a GBA game passes gBattleTypeFlags; mgba_dump `battlemenu 1 1D22D` on
  Crystal), so a field box of the action menu's shape is never painted over: checked headless, clearing it mid-battle shows the
  game's menu again.
- **One-press picks**: `NativeConfig.actionCursor` / `moveCursor`, handed out only for a hash-verified ROM
  (`TelemetrySampler.knownCursorAddrs`; a randomized retail ROM's masked hash counts, `RandomizedRetail`), or for a hack
  whose code proves retail's engine (`RetailEngine`, note 30). Configs made with `.copy()` inherit them: zero them where the RAM moved.
- **POKéMON switch**: `PokeDaisyActivity.switchAddrsFor` (by `GameKind`, game code and revision; `RetailEngine`'s proof first), or
  `NativeConfig.partyMenu` for the games it reads from their config (SoulGold, Recharged Yellow, Recharged Emerald, Super
  Mariomon, the FireRed / LeafGreen ports); the Game Boy games through `TelemetrySampler.gbPartySwitch` (Yellow in every
  language, the Crystal family), with their addresses on `Gen1Config` / `Gen2Config` (`partyMenuType` /
  `playerMonNumber`, `partyMenuAction` / `curBattleMon`). A menu whose shape is the player's option reads it at every step
  (`NativeConfig.partyMenuStyleOff` -> `SwitchAddrs.gridOption`): SoulGold's OPTIONS > PARTY MENU, CUSTOM a list, HGSS / BW a
  two-column grid (GitHub #316: steered as a list on HGSS, the cursor bounced between two slots).
- **Field items**: `fieldItemsForGame` in `FieldItems.kt` (retail tables + `FieldItemsPortsGen.kt`), or the config's
  own `NativeConfig.fieldItems` for a rebuild that shares retail's game code (Recharged Emerald:
  `FieldItemsRechargedEmeraldGen.kt` from `scripts/find_field_items_recharged_emerald.py`), each gated on its
  functions' code CRCs at run time.
- **TMs from the bag** and **FLASH**: `tmFnsFor` (`TmTeach.kt`: USE opens the game's own TM screen, its party menu sent
  back to the field) and `flashFnsFor` (`Flash.kt`: the party menu's field move run on the field), records `TM_*` / `FLASH_*`
  in `gamedata/gen3/records/` from pret's builds at the pinned commits (FireRed rev 1 as firered_rev1, Emerald), each
  gated on its functions' code CRCs. Retail English FireRed rev 0 / 1, LeafGreen rev 0 / 1 and Emerald, and FLASH alone on
  Ruby / Sapphire rev 0 / 1 / 2 (pret's pokeruby builds): their TM party menu goes back to the bag by a fixed call, with no exit
  to point at the field. The other languages (and Japanese) are `TM_PORTS` / `FLASH_PORTS` in `FieldItemsPortsGen.kt`, mapped by
  `scripts/port_field_items.py` from the English records (functions by code, RAM through the literal pools or the mapped
  function's own pool) and checked by `scripts/verify_tm_flash.py`: all 37 carts, HM05 taught through the game's screens with
  the English saves (Japanese FireRed / LeafGreen's own saves back out of it with B), the field back after, then FLASH lit
  in Rock Tunnel / Granite Cave. The hacks on retail's code (note 33) take FireRed rev 0's / Emerald's tables, the randomized
  carts their retail cart's. Checked headless on the user's saves: HM05 taught through the
  game's screens (a move forgotten on its summary, the field back after, the HM still in the bag), then FLASH in Rock Tunnel
  1F / Granite Cave B1F (the cut-in, the cave lit, the field free after, a second FLASH refused). Modern Emerald (note 101):
  `TM_MODERN_EMERALD` / `FLASH_MODERN_EMERALD`, offered beside Recharged Emerald's in the rebuild branch, the CRCs picking. The DS
  games teach from their bag by a write to the party's record (note 109).
- **FLY**: `FieldItemFns.fly`: the English FireRed rev 1, LeafGreen and Emerald tables, `FieldItemsPortsGen.kt`'s
  (`scripts/port_field_items.py`, FireRed rev 0 from rev 1) and the hacks using FireRed rev 0's (the 16-bit map
  section ones through `GET_MAPSEC_TYPE_U16`). Flown headless (party slot 0 given the move with SetMonData, the
  badge flags set where the save hadn't them) on English FireRed rev 0, LeafGreen rev 0 / 1, Japanese FireRed /
  LeafGreen, Spanish / French / German / Italian Emerald, Radical Red, Ultra Violet, Gaia, Amethyst, Sword and
  Shield and Orange Islands, Ruby rev 1 / 2, Sapphire rev 1 / 2, German Ruby, French Sapphire and Glazed. Ruby /
  Sapphire: `FLY_RUBY` / `FLY_SAPPHIRE` (Emerald's heal warp, their static map-type function, the map-type check with
  gMapHeader in place of SetUpFieldMove_Fly, gLastFieldPokeMenuOpened), the other languages ported from Ruby rev 1.
  Unbound: `flyUnbound` - CFRU's own GetMapsecType / SetFlyWarpDestination (their jump stubs' CRCs), the towns from
  its list of fly spots, sRegionMap pinned for the warp (`RegionMapPin`); flown headless to Frozen Heights and another
  spot. Not Kaizo, Celia (its VarGet isn't found, so no field-item table at all) or the other expansion builds. Heart and Soul, Lazarus
  and Emerald Imperium (pokeemerald-expansion, gcc - nothing maps from retail): `FIELD_ITEMS_HEART_AND_SOUL` /
  `_LAZARUS` / `_IMPERIUM`, FLY and PC only (`bagActions = false`; the Field items column stays —). Heart and Soul from its
  own source (2.0.6) built plain with Debian's gcc 12; Lazarus and Imperium from pokeemerald-expansion 1.10.0 built the
  same way - each function found by its masked first instructions or through its callers' BLs. The expansion renumbered
  MON_DATA (`FlyFns.monMoveField` / `monEggField`); Lazarus's town table is 122 rows (its towns from section 90); Heart
  and Soul's FLY gate is its gFieldMoveInfo entry's own functions. Flown headless on each, the PC opened on each. SoulGold (its six
  builds, `fieldItemsCandidatesForGame`: the code CRCs pick one): v1.1.4 from pokeemerald-expansion 1.13.0's build plus its
  own code (gFieldMoveInfo, SetFlyDestination's literal and calls, GetMapsecType's switch); the v1.2 builds from v1.1.4,
  v1.2.1 (one table for its two builds) from v1.2's third build.
  Emerald Legacy (`FIELD_ITEMS_EMERALD_LEGACY`, `FLY_EMERALD_LEGACY`, `PC_EMERALD_LEGACY`): its source at V1.1.4 built with
  agbcc is the release byte for byte, so every address is its ELF's and every CRC its own code's (retail's functions,
  their calls moved; FLAG_BADGE06_GET 0x8CC). Flown headless four times in a row (Oldale, Littleroot, both twice: no
  reload trouble as on Kaizo), the PC opened and closed, a Potion used on a damaged Pokémon. Red, Blue, Yellow and Crystal:
  `GbField.kt` (note 13).
- **PC anywhere** (the BAG's `PC`): `FieldItemFns.pc` (`Pc.kt`): the retail tables, `FieldItemsPortsGen.kt`'s
  (`scripts/port_field_items.py` maps them, each entry checked against its gSpecials) and the hacks that use those
  tables; gated on ScriptContext_SetupScript / the PC special's CRCs and its gSpecials entry. Opened headless on
  Ruby rev 1, German Emerald, Japanese FireRed and Unbound. Red, Blue, Yellow and Crystal: `GbField.kt` (note 13).
- **Field reads**: every row of `pk_wide_games.h` with CONTROLS_LOCKED, `PK_WIDE_ROMS` and the pending hacks'
  `PK_FIELD_ONLY_ROMS` (`pk_field_knows`, `WideScreen.fieldGameFor`); RUN INDOORS not on Ruby / Sapphire. RUN INDOORS'
  gMapHeader bit was checked on retail FireRed / Emerald; the hacks are assumed to keep it.
- **Bike / surf**: `pk_wide.c`'s `playerAvatar`: gPlayerAvatar at gObjectEvents + 0x240 (R.O.W.E. + 0x4A8), checked
  live (objectEventId, gender, one movement flag) and kept once found; Ruby / Sapphire by the player's sprite ids.
  Probed headless on one save per game (FireRed, LeafGreen, Emerald with its German and Japanese releases, and every
  hack marked ✅); the other languages and versions are assumed to share it - the live check turns it off where not.
- **Wild encounters**: the games with field reads where `WildEncounters.find` finds the game's sWildEncountersDisabled by
  StandardWildEncounter's code: retail FireRed / LeafGreen / Emerald / Ruby / Sapphire in every language, the hacks that
  kept that code (Glazed, Kaizo, Gaia, Odyssey, Orange Islands, Ultra Violet, Celia, and Emerald Legacy's agbcc rebuild of
  Emerald's: OFF walked headless in Route 101's grass), the CFRU hacks (their own
  StandardWildEncounter reads FireRed's switch) and the gcc builds by a looser shape of the same check (`gccRead`:
  SoulGold, Lazarus, Recharged Yellow, Seaglass, Imperium, Too Many Types 2, Heart and Soul, R.O.W.E., Super Mariomon).
  A game with no such switch has StandardWildEncounter itself made `movs r0, #0; bx lr` while OFF (`WildEncounters.Gate`,
  note 133): Monomyth by its config, the others found by the function's code.
  Each gcc one walked headless: warped onto grass (Seaglass and Imperium on water) with the `warp` script command, OFF
  gave 180 steps without a battle, NORMAL one within 80 (SoulGold v1.1.4 and v1.2, Recharged Yellow v1.8.0 and v1.9.7,
  Mariomon v1.3, v1.4.2 and v1.5.2). A game with no switch byte gets a game-option ROM patch instead, its StandardWildEncounter
  returning FALSE at once while OFF (`NativeConfig.wildGate`, `WildEncounters.Gate`: Monomyth 1.0 / 1.1 / 1.2, note 23).
  Not Emerald Rogue or Quetzal (their checks aren't found). Red, Blue, Yellow and Crystal:
  `GbField.kt`, held by the engine every frame while OFF (note 13).
- **Reusable TMs**: `ReusableTms.find` (the sites by their code, counted per engine by the header's game code, all
  calling one function; the native patch checks them again, `pk_cheats_patch`) and `ReusableTms.BUILT_IN` (by
  `GameKind`). The hacks on pokeemerald-expansion keep the rule as data: `ReusableTms.readNewer` (a byte a TM, or
  "already reusable", from the ROM's own item table; note 15).
- **Player look**: `PlayerLook.scan` (every hero's graphics by fingerprint, `PlayerLookSigsGen.kt`) and
  `PlayerLookAssets` (retail carts, `GameTitleCatalog.isRetail` or a collection dump of one (`RetailDumps`), and
  `PlayerLook.HACKS`).
- **Trainer card**: `NativeConfig.trainerCard` (Emerald Legacy's: its own card style, `CardStyle.LEGACY`, for its fifth
  star's black card). SoulGold (every build), Lazarus and Recharged Yellow (every build) draw their own cards
  (`CardStyle.SOULGOLD` / `.LAZARUS` / `.RECHARGED_YELLOW`): their art found from headless VRAM dumps of the open card and
  each card's code, their save fields and star rules poked in and checked against the game's card. Each matched the
  game's frames pixel for pixel on the save as it is and with everything the card shows poked in (`TrainerCardTest`).

## Next up (from the table)

- Battle buttons for Emerald Rogue; the POKéMON switch for Japanese Ruby / Sapphire.

## Linux / 3DS companion: tabs read per hack

The Linux (and 3DS) companion reads each tab from the game's own data. For the ROM hacks it draws from the player's own ROM
and save, so every row needs the exact build listed; any other build of the same hack shows the tab as unavailable rather
than guessing. Checked: the DEX against the app's seen / caught sets for each fixture save, the CARD pixel for pixel
against the app's recorded cards (`make -C 3ds test-card`), the GUIDE's boss teams read from the ROM (`make -C 3ds test-guide`).

| Game | DEX | CARD | GUIDE |
| ---- | :-: | :--: | :---: |
| Unbound 2.1.1.1 (and the French, German, Italian and Spanish fan translations, and the ZA Megas patch) | ✅ | ✅ | ✅ ²⁶ |
| Lazarus | ✅ | ✅ | ✅ ²⁹ |
| Recharged Yellow 1.8.0 | ✅ | ✅ | ✅ ²⁸ |
| Recharged Yellow 1.9.x | ✅ | ✅ | ✅ ²⁸ |
| SoulGold | ✅ | ✅ | ✅ ²⁹ |
| Glazed | ✅ | ✅ ²³ | ✅ |
| Imperium | ✅ | — ²⁴ | ✅ |
| Quetzal (Alpha 0.8.4 and 9.x, English and Spanish) | ✅ | — | ✅ ²⁹ |
| Rocket Edition, Ash Gray, GS Chronicles, Radical Red, Orange Islands | ✅ | — | ✅ |
| Odyssey, Sword and Shield Ultimate Plus, Gaia, Recharged Emerald ²⁸ | ✅ | — | ✅ |
| Kaizo | ✅ | ✅ ³¹ | ✅ ²⁹ |
| Amethyst, Heart and Soul, Seaglass, Too Many Types 2, Super Mariomon, Dreamstone Mysteries, Ultra Violet | ✅ | — | ✅ ²⁹ |
| Wishes of Tomorrow, Team Rocket Edition, Elite Redux, Emerald Ex | ✅ | — | ◐ ³⁰ |
| FireRed & LeafGreen+ | ✅ ⁷⁸ | — | ◐ ⁷⁸ |
| R.O.W.E., Emerald Rogue (EX) | ✅ | — | — |
| Celia's Stupid Romhack | ◐ ²⁵ | — | ✅ |
| Ghost Grey (blocked ¹¹) | ✅ | — | ✅ ²⁷ |

²³ Checked against a screenshot of the game's own card (0 pixels differ), not the app's recorded output.
²⁴ No reference render of Imperium's card exists to check against, so the tab stays off.
²⁵ The dex probe the C reader uses (the first entry's category) does not match this ROM; whether the app's own check passes was not tested.

²⁶ Boss teams with several difficulties (Unbound's four, Odyssey's NORMAL / HARD) show one section per team. Gaia's Elite Four count as beaten once the game is cleared; Celia's BLAINE shows his eight one-on-one battles.

²⁸ Recharged Emerald / Yellow: every gym and Elite Four member lists NORMAL and HARD teams (the HARD party is a second pointer in the trainer record). Yellow's League shows the rematch teams once the game is cleared; Emerald's Elite Four count as beaten once champion.

²⁹ The app's own rules for who comes next: Amethyst's RAINE and CHANCE by the badges held (four tables each), SoulGold's and
Heart and Soul's CHUCK / JASMINE / PRYCE by how many of the other two are beaten and their League by its progress var,
Lazarus's and Dreamstone's teams by the save's difficulty, Too Many Types 2's rival by the starter, Quetzal's three regions
with the player's own first. HERE reads each game's own wild header shape, its time-of-day sets and Lazarus's night set by the
game's clock. Kaizo uses retail Emerald's guide over its own wild table, Ultra Violet FireRed's bosses over its own maps.

³¹ Retail Emerald's card, which the app gives Kaizo too (its config is retail's); drawn from Kaizo's ROM, not checked
against a recorded render.

³⁰ HERE and TIPS only, as in the app (no NEXT BOSS: their stories don't follow the badge order).

²⁷ Ghost Grey's last boss, SUMMER, has a team that answers the starter; the guide shows all three (LITWICK, SPIRITLE, ROWLET) and counts her beaten when any of them is.

**Game Boy**: Red, Blue and Yellow have DEX pages (sprite, category, size, text, stats from the cart), GUIDE HERE / WHERE IS
(GuideGen1Gen.kt's wild tables and area things, regrouped by town map name) and NEXT BOSS; every Game Boy game draws in its
own font, Red / Blue in their Super Game Boy colours, and Red, Blue, Yellow, Crystal, Gold and Silver with their own party
icons. Crystal has the GUIDE too (NEXT BOSS incl. RED, HERE by time of day without headbutt trees, TIPS, WHERE IS). `make -C
3ds test-gbdex ROMS=...` reads all 151 pages and sprites of each Gen 1 cart, `test-gbguide` Route 1's and Crystal's HERE.

**Item descriptions**: from each game's own ROM through its config's `itemDescs` (the app's RomItemText); `make -C 3ds
test-roms` checks every verified build gives one.

**Shiny** marks and icons: by ROM hash as in the app (`3ds/tools/gen_shiny.py` from `ShinyOdds.kt`: every retail cart and
the checked hacks, each with its own shiny value); icons recoloured from the shiny battle palette (SoulGold: its own). `make -C
3ds test-shiny` checks retail Emerald's on the `emerald_shiny_battle` fixture.

**Place names** (WHERE IS, HERE, the MAP's label): every hack the companion reads names its map sections as the app does.
FireRed 1.0 hacks (Unbound, Radical Red, Odyssey, Gaia, Amethyst, GS Chronicles, Sword and Shield Ultimate Plus, Orange Islands,
Ash Gray, Ghost Grey, Celia) read their own names from the ROM's region map code, where it keeps them (Celia's doesn't: FireRed's names);
the others use the app's tables for them (Glazed, Imperium, Lazarus, SoulGold, Heart and Soul, Quetzal in English and Spanish,
R.O.W.E., Emerald Rogue, Elite Redux, Team Rocket, Wishes, Dreamstone, Super Mariomon, Recharged Yellow, Rocket Edition, Ultra
Violet) or their engine's retail names (Kaizo, Seaglass, Too Many Types 2, Recharged Emerald, Emerald Legacy). The
other-language retail carts use their own language's names. `make -C 3ds test-roms` checks every ROM names at least 20 sections.

Hacks that are not in the table have no DEX, CARD or GUIDE yet. The MAP tab draws the FireRed 1.0 hacks' own region maps from their ROM, as the app's RomRegionMap (Unbound, Odyssey, Gaia, Amethyst, Radical Red, GS Chronicles, Sword and Shield, Orange Islands, Ash Gray, Ghost Grey; `make -C 3ds test-roms` checks them against the app's pins), and elsewhere a region map where the ROM's art is found by fingerprint (Rocket Edition, Recharged Yellow, Ultra Violet, Kaizo, Emerald Legacy, Quetzal, Emerald Rogue, Too Many Types 2); else it says "NO MAP".

56. Red and Yellow with the Gen II Graphics patch (Red V2.0, Yellow V1.1; marthinmooy's PR #802, 2026-11-19): retail's RAM
    and save untouched, so they run on Red's / Yellow's configs (`GEN1_RED_GEN2_GRAPHICS`, `GEN1_YELLOW_GEN2_GRAPHICS`), found
    by hash. The patch redraws the Pokémon, trainers and tiles, so their art goes to files of their own (`gen1Gen2Graphics`,
    `Gen1Art.*_GEN2_GRAPHICS_*`) and their Pokédex pictures take each species' bank from byte 27 of its base stats
    (`picBankOffset`). Checked 2026-11-20 on the patches from their PokeCommunity threads (Red's graphics-only IPS: its
    GFX & Music one is another hash, not supported) applied to retail: both carts booted headless from retail's saves read
    exactly as retail's fixtures (`Gen2GraphicsDecodeTest`, fixtures `red_gen2_graphics` / `yellow_gen2_graphics`), all 151
    pictures decode in both (`RedBlueArtTest`), and STEADY's song plays and loops as retail's from each cart's PlayMusic and
    park (Yellow's bank 0 moved 0x12 from 0x1400 on: 0x21FF / 0x1745). Red's bank 0 is retail's where GbField looks, so its
    PC, FLY and WILD are Red's (`GbFieldTest`; the PC opened headless); Yellow's matches no field config, so its stay off.
    The bag's patches aren't tried here. EXPAND (2026-12-03): retail's Game Boy rows (`pk_wide_gb.c`); Red's map header
    tables are retail's byte for byte, Yellow's sit at retail's places (8 of its map header pointers moved, read from the
    cart like the rest). `widecheck` on the walk from retail's saves: Yellow 426 of 426 frames exact, Red 419 of 427 (the
    same door-fade frames retail Red has, a Super Game Boy fade the check doesn't see).

57. RUNNING SHOES on the Game Boy (2026-11-19, from marthinmooy's PR #1171, ported to `GbGamePatches.run`): B held while
    walking gives the bike's speed. Red / Blue hook .moveAhead2's bike check (0x05CC), Yellow DoBikeSpeedup's (0x049D),
    Gold / Silver / Crystal DoPlayerMovement's .BikeCheck (04:43CA / 20:43CA), each by its shape with its RAM and joypad
    operands read from the cart's own code; the trampoline (21 / 16 / 18 bytes) at the end of the hook's bank in the cart's
    padding, which its write checks. Only walking speeds up: the bike and the skates keep the game's own answer, and every
    other state (surfing) is "not the bike". Found in English Red, Blue, Yellow, Gold, Silver, Crystal (rev 0, rev 1, AU),
    Italian Yellow and Crystal Legacy (not played), and in German Red / Blue, Gold / Silver and Crystal (Kristall; tried on a
    Thor in Goldene, Blaue and Kristall, 2026-11-20); N/A in the Spanish / German / French Yellows (12 to 14 bytes of bank 0
    padding for a 16-byte trampoline), Brown, PureRed / PureBlue / PureGreen, Yellow Legacy, Crystal Clear (1 byte), Prism (27 bytes,
    under the 64 kept) and Polished Crystal (no .GetDPad). `GbRunningShoesTest`.
58. Crystal's TRAINER CARD (2026-11-21, `Gen2TrainerCard`, `CardStyle.CRYSTAL`): the game's two pages (STATUS, then BADGES with
    the leaders and the spinning badges; Kanto's third page is never reached in the game) rebuilt from the cart's tiles,
    palettes and words (`Gen2Art.extractTo` -> `gen2/crystal/trainer_card.bin`), the save's side from wPlayerID / wPlayerName,
    wMoney, wGameTime, wPokedexCaught (left out without the POKéDEX flag, wStatusFlags bit 0) and wJohtoBadges. The card's
    addresses come from its own code (`scripts/find_crystal_card.py`); Kristall's are English's shifted, its top line without
    NAME/. Every frame of both pages matched the games' own card headless, English and German, on the save as it is and with
    everything poked in (`CrystalTrainerCardTest`). Not on Crystal's hacks (Clear, Legacy, Prism, Polished).
    French, Italian and Spanish Crystal / Gold / Silver (2026-11-25): Kristall's layout (no NAME/ label) at each cart's addresses,
    found by their bytes; rendered in each cart's words and pinned (`CrystalTrainerCardTest`, `GoldSilverTrainerCardTest`), not yet
    compared with the games' own card frame by frame.
    Gold / Silver (2026-11-24, `CardStyle.GOLD_SILVER`, English and German, `gen2/gold_silver/trainer_card.bin`): the same code
    in pokegold, but the picture and frame are one blob drawn row by row (`Tables.rowMajor`), the border's corner is the
    picture's tile $04, BADGES sits two tiles right in English, and the RAM is pokegold's (`Gen2TrainerCard.Ram`). Silver's
    card art is Gold's byte for byte. Checked the same way (`GoldSilverTrainerCardTest`).
    Red / Blue and Yellow (2026-11-24, `Gen1TrainerCard`, `CardStyle.RED_BLUE` / `YELLOW` and their `_DE`, English and German,
    `gen1/<style>/trainer_card.bin`): pokered / pokeyellow's DrawTrainerInfo + DrawBadges, one screen (no second page, so no
    flip): the player's picture (RedPicFront, columns 1-4 of its box after the game's tile shift), NAME / MONEY / TIME and the
    leaders, a badge for each one beaten, coloured by SET_PAL_TRAINER_CARD (the POKéDEX's palette table: SuperPalettes on
    Red / Blue, which run as a Super Game Boy; CGBBasePalettes on Yellow) and the cart's own BlkPacket_TrainerCard (Red / Blue's
    RAINBOWBADGE blocks are a row taller). Addresses from DrawTrainerInfo's immediates (`scripts/find_gen1_card.py`). English
    Yellow, German Yellow, English Blue and German Red each matched the game's card headless pixel for pixel, with every badge,
    none and four (`Gen1TrainerCardTest`); English Red's art is Blue's, German Blue's German Red's. French, Italian and Spanish
    Red / Blue (2026-11-25, `CardStyle.RED_BLUE_FR` / `_IT` / `_ES`, their tables by `find_gen1_card.py`): all six carts matched
    the same way; French and Spanish print the money without MONEY_SIGN and put the ¥ after the number (`SIGN_AFTER`). Not yet:
    French, Italian and Spanish Yellow (no carts to check), the hacks (Yellow Legacy, Brown, PureRed / PureBlue / PureGreen, the Gen II Graphics builds).
59. FOLLOWER on Crystal, Gold, Silver, Red and Blue (2026-11-20, `pk_gb_follow.c`, rev 0 / rev 1 / AU, the German, French, Italian and Spanish Red / Blue by CRC32): the lead's party icon
    (`Gen2Art`'s, from the cart) drawn into the finished frame 16 pixels of the screen's scroll path behind the player, nothing of
    the game written. Hidden in battles (wBattleMode, hVBlank 1), on water (wPlayerState 4 / 8), with the sprites off or the
    player's sprite gone, and until the first step after a warp (the map or the player's tile jumped with the screen standing; walking over a map's
    edge into the next keeps it); the battle's slide
    doesn't count as walking. Its lower half goes behind tall grass (the player object's OVERHEAD flag) and every BG-priority
    tile, the window and, with wStateFlags bit 6, the menu / text tiles (0x60+) cover it; it goes behind the game's sprites
    unless it stands lower than the player. Its colours follow fades and the time of day off the player's OBJ palette.
    Checked headless on rev 1 (`gbfollow` / `gbfollowinfo`): turns, tall grass, the START menu, a wild battle and back.
    Route 29 into New Bark Town headless; played on the Thor (2026-11-20). Gold / Silver in English and German (2026-11-24): pokegold's
    RAM, their own party icons; they keep no menu / text flag, so the font's tiles (0x60+) always cover it. Checked headless on Gold and
    the Goldene Edition: turns, tall grass, the START menu, a wild battle and running from it. Red / Blue in English and German
    (2026-11-24): pokered's RAM, their own party icons drawn through OBP0 and the Super Game Boy's palette of the area, so fades and
    each place's colours match the game's sprites; with a menu or text up they show the screen through the window, which is read like
    the BG then, and wUpdateSpritesEnabled hides it from a trainer battle's transition on. Checked headless on Blue and the Rote
    Edition: turns, leaving a building, the START menu, a wild battle and running from it. Yellow's Pikachu follows already: no.
    Other Game Boy games: no.
60. MWisBest's "32-bit RTC + Timer RNG Fix" v1.0 of retail Emerald (USA, Europe), 2026-11-22: retail byte for byte but 76
    bytes (AgbMain calls a new routine, one callback pointer, the routine itself in retail's zero space at 0x089C0D00), so it
    runs as retail by its SHA-1 (`EMERALD_MWISBEST_V1_0_SHA1`, retail's config and cursors) and EXPAND / the field reads take
    retail's CRC (`TelemetrySampler.retailTablesCrc`, through `WideTables.resolve`). Headless on the user's own save
    (`emerald_mwisbest*`): `wideon 22 <retail CRC>` + `widecheck` walking, 271 of 271 frames exact, `fieldinfo` known; a
    scripted wild battle with FIGHT on the cursor, a written move cell + A spending that move's PP; the PC opened through
    special 63. Every field item, FLY, PC, trade evolution, TM and FLASH function passes its code CRC on the file, WILD
    ENCOUNTERS', REUSABLE TMS' and INSTANT TEXT's sites are retail's (`MWisBestDecodeTest`). FLY wasn't flown (the save has
    no badge yet). RetroAchievements knows the file's MD5 as Emerald (game 668).
61. The DS games' bag on a Pokémon (`DsBag.kt`, `nds/stub/pk_nds_item.c`, `pk_nds_call.cpp`'s `PK_NDS_ACTION_ITEM`, 2026-11-14):
    USE of medicine, PP items, vitamins and the field berries, GIVE and TAKE, each the party menu's own functions in one job
    (Platinum's `Pokemon_CheckItemEffects` / `Pokemon_ApplyItemEffects` / `Bag_TryRemoveItem` / `Bag_TryAddItem` /
    `Pokemon_SetValue` / `Pokemon_SetArceusForm`, HeartGold / SoulSilver's `CanUseItemOnPokemon` / `UseItemOnPokemon` /
    `Bag_TakeItem` / `Bag_AddItem` / `SetMonData` / `Pokemon_UpdateArceusForm`; addresses from pret's xMAPs - Platinum's
    `xmap` branch, HeartGold built in its Docker image, its checksum test passing) through a helper in the spare ITCM (the
    apply takes five arguments). It re-reads the Pokémon's personality before acting, takes the item out of the bag only after
    the game's own check says it would do something, and leaves Rare Candy, the stones, Sacred Ash, Mail and the Griseous Orb
    to the game's menus. Proved headless on each cart (a new game, two Pokémon and items given by its own script commands,
    HP / PP / status set with `Pokemon_SetValue`, every case through nds_dump's `action 4`, then an in-game save and a cold
    reboot with every change kept); SoulSilver on the HeartGold save. The German / French carts share callSet 2 but aren't
    tried, so `DsBag.CARTS` leaves them out, as it does the language ports; Renegade Platinum, Blaze Black 2 / Volt White 2
    Redux, Heartfelt Gold, HG Reloaded and Sacred Gold / Storm Silver keep a retail header and are turned away by their layout (the
    activity's `dsRetailHeaderHack`, which TRADE EVOLUTIONS and NO HMS NEEDED share).
    Black, White, Black 2 and White 2 (US / Europe) have no decomp, and their item effects live in an overlay only the party
    screen loads, where the field's own overlay sits: the field can't call them. So there USE applies the effect `DsBag`
    gives the item (HP, a revive, status, PP; not the herbs, vitamins, PP Up or Rare Candy) through the game's own getter /
    setter of a Pokémon (`stub/pk_nds_item5.c`; the setter takes the value itself, fixes the checksum and encrypts) and its
    own bag calls; GIVE / TAKE are the game's calls alone, the Drives, Plates and Griseous Orb left to the game. Found by
    nds_dump's `watch` on the Pokémon's record and the bag's slot while the game's own bag used a Potion on the player's
    Black 2 save, then White 2's / Black's / White's by Black 2's code with calls masked and by shape (Black / White's bag
    calls take a heap: HEAPID 1, which the field always has). Each proved like Gen 4 (every case, an in-game save through
    the X menu, a cold reboot), Black and White on the player's Black save, Black 2 and White 2 on the Black 2 one.
    The QUICK MENU's BIKE / ROD (2026-12-14): Platinum and HeartGold / SoulSilver write the item into the bag's register
    (`gen4RegisterAddr`); Black / White and their sequels keep Y's items as a list of places in the game's list of items that
    can be registered, in the save's misc block (`Gen5Config.registerOff`: Black's 0x21500, its end 0x19; Black 2's 0x1C05C,
    its end 0xFF; the BICYCLE place 0, the SUPER ROD 4: `GEN5_REGISTER_INDEX`), found by ticking key items in the game's bag
    headless and diffing the save image. The list made the one item (two bytes: its place, the end), Y held 2 frames, the
    two bytes put back 30 frames later. Played headless on Black and Black 2 (their own saves, Black 2's with a SUPER ROD
    poked into the key items): the list cleared, Y did nothing; two items ticked, Y opened the game's menu of both; the
    BICYCLE alone, the player rode; the SUPER ROD alone, the game's "no fishing here" line, the list back as it was after.
    White / White 2 share their pair's save, every language its own pointers (`DsPorts`), Black 2 251 Edition Black 2's code;
    Blaze Black 2 / Volt White 2 Redux and Boundless Black 2 are left out (untried).
62. Bag USE on Crystal (2026-11-23, `Gen2ItemCalls` in `Gen2ItemUse.kt`, `GbField.CrystalEngine.useItem`; rev 0 / rev 1 / AU and the
    German cart, each by its code): healing items, status cures, REVIVE / MAX REVIVE, FULL RESTORE, ETHER / ELIXER kinds and the
    three Repels, the BICYCLE and the three rods, on the field only (the engine's `free`). The BICYCLE and the rods run ReanchorMap first, as SELECT's item
    use does (without it the get-off script's CloseText left EXPAND's margins wrong until the next map), then far-calls the game's BikeFunction with
    wUsingItemWithSelect set (its checks, the music) and moves the script it queues into wMapReentryScriptQueue, which the overworld runs; a rod far-calls its own item effect (OldRodEffect + 4 * rod: FishFunction) the same way. The item leaves the bag through the game's own TossItem (called from the
    overworld loop like the PC), then the effect is written into the party struct by the decomp's rules (HealingHPAmounts /
    StatusHealingActions / the moves' PP read from the cart; PP Ups kept), wRepelEffect for a Repel. Every other item the pack can use
    goes through the game's own SELECT item use, UseRegisteredItem (bank 04, EN 0x73C3 / DE 0x73C8) far-called from the overworld loop with
    wCurItem set: COIN CASE / BLUE CARD
    show their text (ITEMMENU_CURRENT), ESCAPE ROPE, SACRED ASH, ITEMFINDER, SQUIRTBOTTLE and the two keys (ITEMMENU_CLOSE) run their
    effect and queue its script like the bike (wItemEffectSucceeded = 1), else the game's own "not the time". TMs / HMs pick the Pokémon
    in the companion like the medicine: who can learn it by the cart's BaseData TM / HM bits (CanLearnTMHMMove), not one that knows it
    (KnowsMove), and with four moves the one it forgets, never an HM's (ForgetMove's rule), asked once more (FORGET / CANCEL). A routine at
    wStackBottom (C000, `Gen2TmFns.routine`: 42 bytes, 47 with a move to forget) runs TeachTMHM over the map with wCurPartyMon /
    wCurPartySpecies set: OpenText, GetTMHMItemMove, the move's name, wOptions' NO_TEXT_SCROLL off, the forgotten move's slot zeroed (so
    LearnMove puts the new move and its PP there without ForgetMove's menu, which over the field leaves the map's attributes on the text
    palette until CloseText; zeroed by the routine itself, so a call that never runs leaves the move alone), TeachTMHM (it spends a TM),
    CloseText.
    The bitter herbs, the vitamins and PP UP pick the Pokémon here as well: the herbs heal like their kind, then ChangeHappiness's row of
    HappinessChanges (bank 01, EN 0x7221 / DE 0x7242) by the friendship's band; a vitamin adds 10 to its stat experience's high byte while
    it's under 100 (VitaminEffect), its friendship change, then RareCandy_StatBooster_GetParameters + UpdateStatsAfterItem (bank 03, EN
    0x6EF5 / 0x6E8C, DE 0x6EC4 / 0x6E60) far-called by a 13-byte routine at C000 (`vitaminRoutine`); PP UP one move, not SKETCH, under
    three PP Ups, the count + 1 and ApplyPPUp's ComputeMaxPP, which with wUsePPUp (= wTempPP) at 1 adds min(base / 5, 7) once.
    RARE CANDY (below level 100, a fainted one too) and the stones (EvosAttacks has that stone, no EVERSTONE held) pick the Pokémon here,
    then an 81-byte routine at C000 (`partyItemRoutine`, `Gen2PartyItemFns`) runs SELECT's ITEMMENU_PARTY with the pick left out:
    ReanchorMap, FadeToMenu, wPartyMenuActionText / wPartyMenuCursor, ClearBGPalettes, ChooseMonToUseItemOn's party menu up to
    PartyMenuSelect (bank 14), wCurPartyMon / wCurPartySpecies, then RareCandyEffect / EvoStoneEffect + 8 (bank 03, past their
    UseItem_SelectMon; EN 0x6F14 / 0x6E0F, DE 0x6EE3 / 0x6DE3) far-called: the game's level-up text and stats, LearnLevelMoves, the
    evolution, UseDisposableItem; CloseSubmenu, CloseText. The companion window closes for it (`USING_IN_GAME`).
    Each function and table found by its bytes in both carts. Left out: NORMAL BOX / GORGEOUS BOX and GIVE. Checked headless on the German
    cart (a TM taught into a free slot and into a forgotten one, a vitamin's stats: max HP 110 -> 112 as the formula says, RARE CANDY
    picked here on a level 35 QUILAVA: level 36, the stats box, the evolution, one candy spent, back on the map; a THUNDERSTONE on a
    PIKACHU: RAICHU, the stone spent; ESCAPE ROPE refused in town, ITEMFINDER), the rest on the Thor. French, Italian and Spanish
    Crystal (2026-11-25, `GEN2_ITEM_CALLS_CRYSTAL_FR` / `_IT` / `_ES`): the same set, each function and table found by its bytes
    (`Gen2ItemUseTest`), not played.
    `Gen2ItemUseTest`.
63. WILD PIN (`WildPin.kt`): while a pin is on, the pinned method's slots on the map ({u8 min, u8 max, u16 species},
    the WildPokemonInfo's slot array, `GuideRomSource.pinSlots`: `WildPin.Method` LAND 12, WATER 5, ROCK_SMASH 5,
    FISHING 10 - all three rods' slots, so any rod catches it) are one ROM block beside PLAYER LOOK's (one `pkRomBlocks`
    call: each replaces every block), every slot the pinned species at its own level range over that method's slots,
    guarded by the file's bytes' CRC32. One pin at a time. It goes out on the frame a battle starts with
    gBattleTypeFlags' TRAINER clear, on another map, on UNPIN, when NUZLOCKE goes on or co-op starts for the game (PIN is
    greyed in both), and with its core; RetroAchievements stay paused until that wild battle ends. Offered by the running GUIDE tables
    (`WildPin.offered`): retail English FireRed rev 0 / 1, LeafGreen rev 0 / 1 and Emerald, so their randomized builds too
    (the ROM's own species), and Monomyth v1.0 / v1.1 (vanilla's wild headers; every v1.1 water / rock smash / fishing
    table checked: 93 / 39 / 87, all valid 5 / 5 / 10 slots, like retail Emerald's 55 / 6 / 53; not v1.2 yet), English Ruby /
    Sapphire rev 1 / 2 and Royal Sapphire (2026-12-06: Sapphire rev 1's Route 101 grass gave ZIGZAGOON Lv2 unpinned and
    POOCHYENA Lv3 pinned, Royal Sapphire's Slateport grass SUNKERN Lv14 unpinned and SPEAROW, its 1% slot, Lv14 pinned;
    Ruby rev 1 / 2 share the code and table shapes, not run), English FireRed rev 0 and Ruby / Sapphire rev 0 (2026-12-21: their
    own tables, `GUIDE_TABLES_FIRERED_REV0` and the `port_axve0` / `port_axpe0` configs' by identity; a collected save of each
    game warped onto the grass, Route 1 gave PIDGEY Lv3 unpinned and RATTATA Lv2 pinned, Route 101 WURMPLE Lv2 unpinned and
    POOCHYENA Lv3 pinned in both; FireRed rev 0's randomized build reads on the same config and should behave as plain rev 0 does (the randomizer
    rewrites the slot tables in place and leaves this code alone), not played on its own ROM; the
    other languages are port copies, left off). Headless:
    mgba_dump `romblocks` takes `WildPin.Pin.toText()`'s line.
    On the DS (2026-12-13): English Black, White, Black 2 and White 2 (US / Europe) on every DS core (`WildPin.dsOffered`, `dsPin`), grass,
    surfing and fishing. No ROM block: the zone's encounter table is in RAM (the GameData's event data + 0x38: 8 rate bytes, then 56
    slots of {u16 species | form << 11, u8 min, u8 max}: grass 12 from slot 0, surf 5 from 36, fishing 5 from 46), and the field read
    (`pk_nds_field.cpp`'s pin, `pk_nds_field_set_wild_pin`) writes the pinned species over that way's slots while the field is free,
    only over the cart's own slots as the app read them (`Gen5World.pinSlots`, a RANDOMIZE cart's species too) or a pin already there
    (a state taken with one in), its form from its own slot, and puts the slots back as a battle starts: BATTLE_SETUP_PARAM's
    competitor 0 (wild) ends it, a trainer's keeps it for the field. Played headless (nds_dump `wildpin`): Black / White's zone 317
    grass gave each of PATRAT and LILLIPUP when pinned, Black 2 / White 2's zone 437 PATRAT pinned where PURRLOIN came unpinned (and
    PURRLOIN pinned), the cart's slots back after each.
    Gen 4 (2026-12-13): Platinum USA rev 1, HeartGold and SoulSilver USA, grass (Platinum's day / night, swarm, radar and dual-slot
    words; HG / SS's morning / day / night lists and the radio / swarm species), surfing, rock smash (HG / SS) and the three rods
    (HG / SS's night and swarm fish too). The map's table is in RAM (the FieldSystem's MapHeaderData + 0x920 in both: Platinum's
    WildEncounters, 0x1A8 bytes; HG / SS's EncounterData, 0xC4), and its layouts differ, so the app hands over the writes value by
    value (`GuideGen4.pinWrites`: offset, width, the cart's value, the pin's; `WildPin.gen4Pin`, `pk_nds_field_set_wild_pin_writes`):
    the slots HERE reads go in only while they hold the cart's values (a RANDOMIZE cart's from `DsRandomizer`), the stand-in words
    whatever they hold, and every one goes back as the battle starts (the battle template's setup + 0x18 bit 0 clear ends it, a
    trainer's keeps it), and a state or REWIND entry made with one in gets the cart's values back on that map's next field frame (`pinHeal4`, as Gen 5's `pinHeal`); the OTHER VERSION roll waits while one is in. Every DS core takes it (melonDS, DSperate, BananaDS: the field
    read's own code). Played headless (nds_dump `wildpin`, the player's own saves warped into a cave, map 254 / 99): Platinum's
    Ravaged Path grass gave PSYDUCK Lv4 unpinned and ZUBAT Lv3 pinned, the same on DSperate (dsp_dump, x86_64 interpreter, an
    in-game save made there); HeartGold's Union Cave grass GEODUDE Lv6 unpinned, ONIX Lv6 pinned, its water WOOPER Lv13 unpinned,
    QUAGSIRE Lv19 pinned; SoulSilver's grass ZUBAT Lv6 / ONIX Lv6, water WOOPER Lv16 / QUAGSIRE Lv13; the table equal to an unpinned
    run's after each. Platinum's surfing and every game's rods: the writes checked going in and coming back out in RAM, not met in a
    battle. Not pinned: the Great Marsh's daily lists, the Trophy Garden, the Bug-Catching Contest, Safari Zone and headbutt trees
    (their own tables). BananaDS not run (no headless tool). Not yet: the other languages, the DS hacks (Boundless Black 2 keeps
    the table's shape).
64. Bag USE on Gold / Silver (2026-11-24, `GEN2_ITEM_CALLS_GOLD` / `_SILVER` / `_GOLD_DE` / `_SILVER_DE` in `Gen2ItemUse.kt`,
    `GbField.GoldSilver(itemCalls)`; English and German, each by its code): note 62's whole set, the same way, from pret/pokegold's
    symbols (each function and table found by its bytes in all four carts). Its RAM is its own (wCurItem D002, wCurPartyMon D005,
    wRepelEffect D9EB, wPlayerState D682, the registered item D681), and the routines run at wStackBottom DF03, not C000. Gold and
    Silver have no BLUE CARD. Checked headless on all four carts (`GoldItemUseLiveTest`, opt-in `POKEDAISY_GB_LIVE=1`, with the German
    saves: no English one exists here): a Repel, a Potion, a vitamin, PP UP, HM01 taught, RARE CANDY, a MOON STONE evolution, the bike on
    and off, a rod and ESCAPE ROPE refused in town; the COIN CASE's text on the German carts only (a German save in an English cart
    leaves the game's own SELECT COIN CASE broken too). French, Italian and Spanish Gold / Silver (2026-11-25, each by its code):
    the same run on all six with the German save under each cart's name, the COIN CASE's text too.
65. Bag USE on Red / Blue (English, German, French, Italian, Spanish) and Yellow (English and German) (2026-11-24, `Gen1ItemCalls` in `Gen1ItemUse.kt`,
    `GbField.Gen1.bagUse`, each cart by its code): healing items, FULL RESTORE, status cures, REVIVE / MAX REVIVE, ETHER / ELIXER kinds,
    PP UP and the three Repels, on the field only. The item leaves the bag through the game's own RemoveItemFromInventory (home, called
    from the overworld loop like the PC: hl = wNumBagItems, wWhichPokemon = its place, wItemQuantity = 1), then the effect is written
    into the party struct by pokered's / pokeyellow's item_effects.asm (the moves' base PP read from the cart's Moves table, PP Ups
    kept), wRepelRemainingSteps for a Repel. Yellow's starter Pikachu gets ModifyPikachuHappiness's PIKAHAPPY_USEDITEM for an item up
    to CALCIUM (HappinessChangeTable / PikachuMoods read from the cart) and follows again after a REVIVE (wPikachuSpawnState =
    PIKACHU_SPAWN_DELAYED). TMs / HMs (ItemUseTMHM): CanLearnTM's bit in the cart's BaseStats by Pokédex number (Red's MEW in
    MewBaseStats), not known already; LearnMove's slot (the first empty one, else the one picked to forget, never an HM's move) gets the
    move and its base PP; a TM is spent, an HM stays (checked on the field first); Yellow's starter gets PIKAHAPPY_USEDTMHM and THUNDERBOLT
    / THUNDER's mood. The BICYCLE (ItemUseBicycle): not surfing, not off where BIT_ALWAYS_ON_BIKE holds the player on it, on only where
    IsBikeRidingAllowed (ROUTE 23, INDIGO PLATEAU, BikeRidingTilesets read from the cart); wWalkBikeSurfState written, then PlayDefaultMusic
    and LoadPlayerSpriteGraphics called from the loop; Yellow's Pikachu back on getting off. The rods and the ESCAPE ROPE (`Gen1GameUse`)
    run the game's own UseItem: a routine in the stack section's bottom (0xDF1A, past Yellow's CGB palette buffer) saves the ROM bank,
    calls DisplayTextIDInit, sets wPseudoItemID 0 / wCurItem / wWhichPokemon = the bag slot and jumps to UseItem with the return pointed
    at the start menu's closing rebuilt inline (CloseTextDisplay's body: it ends in `pop af`; no GBPalWhiteOutWithDelay3, which flashed the
    screen white); a bite (wCurOpponent) or a warp (wStatusFlags6 FLY_WARP / DUNGEON_WARP) leaves the rest to the overworld loop. The
    vitamins, RARE CANDY and the stones are picked on the companion (vitamins: stat experience's high byte under 100; RARE CANDY: under
    level 100; a stone: an EVOLVE_ITEM entry in the cart's EvosMovesPointerTable for it at the Pokémon's level, never Yellow's starter)
    and skip their party menu: the same routine pushes what their routine pushes before DisplayPartyMenu (wWhichPokemon, wCurItem; the
    stone's wEvoStoneItemID), sets wWhichPokemon / wCurPartySpecies as the menu leaves them, switches to bank 3 with carry clear and jumps
    past the menu's call (ItemUseMedicine's `jp c`, ItemUseEvoStone's next line). RARE CANDY first runs DisplayPartyMenu but its
    input (GBPalWhiteOutWithDelay3, ClearSprites, PartyMenuInit with the cursor on the Pokémon, DrawPartyMenu): its level-up message
    redraws the party menu, which without its tiles showed the field's in their place. That part sits right after the closing, low,
    since it runs after the menu's calls (in the way in, the stack overwrote it). RARE CANDY and the stones get the whiteout and
    RestoreScreenTilesAndReloadTilePatterns back (their screens), then the bank is put back. Evolution, level-up, learned moves and the bag
    are the game's. Left out: GIVE / TAKE (Gen 1 has no held items). English Red is pokered's build (= the cart); Blue shares its code. The
    removal was run headless on the German Red cart (three POTIONs out one by one, the emptied slot closed up, the game running on), and
    the BICYCLE there (on in Vermilion City with the bike sprite and speed, then off), and the game's own UseItem on German Red (a stone's
    evolution, HP UP, B on its party menu, the OLD ROD's bite and battle, the ESCAPE ROPE's warp, RARE CANDY learning a move; picked from
    the companion: HP UP with no white flash, RARE CANDY's level and stats over the party menu, a THUNDER STONE evolving PIKACHU, the OLD ROD's bite with the
    light closing) and German Yellow (the rope, a stone, RARE CANDY forgetting a move; the partner back behind the player; picked: a vitamin,
    a stone refused by the starter with the bag untouched, the rod refused indoors); Yellow and English Red only by their code (no save
    here). French, Italian and Spanish Red / Blue (2026-11-25, `GEN1_ITEM_CALLS_RED_BLUE_FR` / `_RED_IT` / `_BLUE_IT` /
    `_RED_BLUE_ES`: German Red's RAM, the home and bank-3 routines found again by their code; Italian Blu's UseItem setup sits a
    byte before Rossa's): run as the app runs it against all six carts headless (`RedBlueEuropeItemUseLiveTest`: a REPEL, a
    POTION, PP UP, HP UP through UseItem, RARE CANDY's level over the party menu, a THUNDER STONE evolving PIKACHU, the field free
    after). `Gen1ItemUseTest`.
66. Generation 3 Evolved (1.0.17, 1.0.22 and 1.0.26, pokeemerald-expansion 1.16.3's FireRed build, `NATIVE_GEN3_EVOLVED` /
    `NATIVE_GEN3_EVOLVED_V1_0_17` / `_V1_0_26`; 2026-11-24), checked headless on its new-game save in all three builds: the action, move, bag and
    party handlers read live, a written action cell + A opened the bag and the party, a written move cell + A used that move,
    and the POKéMON switch (FireRed's list) sent party slot 1 in. EXPAND, the field reads and WILD ENCOUNTERS came later
    (notes 84, 97), PC anywhere and FLY later still (note 121); its target handler (a double battle) and the rest aren't mapped yet.
67. Diamond / Pearl (USA rev 5, `GEN4_DIAMOND_US` / `GEN4_PEARL_US`; 2026-11-24, the native side 2026-12-18): run as PLATINUM on
    its reader with their own config (`diamondPearl`): party, bag, money and place, icons from the cart. One native table for both
    (`pk_nds_field.cpp`'s `DIAMOND_PEARL_US`, callSet 11; Pearl's ARM9 is Diamond's but for its calls into overlays), every address
    from pret/pokediamond's asm and checked in RAM dumps of the headless Diamond save, then the same runs on Pearl:
    - Field reads: field 0x181, the X menu 0x18B (top screen, as Platinum's), the bag side by side, the party and the options
      top-screen pages, the PC's box app, a battle's intro, command panel and moves (the battle buttons' panel: BattleInput at the
      battle system + 0x19C as Platinum's, its panel pointer at + 0x4CC, not 0x4D0), its bag and party floating in after their fades.
    - Battle buttons and the POKéMON switch: Platinum's tap layout. FIGHT + a move used it, BAG and back, POKéMON + the panel +
      SHIFT switched (BattleContext.partyOrder at + 0x312C, as Platinum's). The BATTLE tab reads the battlers (Platinum's
      BattleMon).
    - CATCH and the last ball (2026-12-24): the shake routine is overlay 11's at 0x0223BFD8, Platinum's compiled again (the
      disassembly differs in registers and one spelling of a constant; its two tables are the same bytes), but BattleSystem's
      terrain, time and Safari Balls are 4 bytes earlier (0x23FC, 0x240C, 0x2410, from the getters it calls). FieldSystem's
      bag cursor is at + 0x94: a Great Ball thrown headless in Oreburgh Gate came back as its last used item, and the pocket
      opens on its page.
    - EXPAND: `wide 64` + `widecheck` on Route 201, Twinleaf and Sandgem differ in the middle at the same few overlap pixels as
      Platinum's at the same spots (Route 201 3,150 vs 3,060, Twinleaf 1,980 vs 1,740, Sandgem 1,230 vs 1,650); the pictures read right.
    - WILD ENCOUNTERS: Route 201's grass, 80 steps with none on both carts, the rate back to 30 when turned on (a battle followed),
      and a state saved while off put right in a new run by the cart's rates (`scripts/gen_dp_field_tables.py` from map_header.c
      and each version's enc_data -> `Gen4FieldDiamondGen.kt`).
    - PC anywhere: no field-script special like Platinum's, so a script of ours (`scripts/gen_dp_pc_script.py` ->
      `pk_nds_diamond_pc.h`) is the PC's own std script (file 205, 0xB71) without the prop's animation: DEPOSIT / WITHDRAW /
      MOVE / MOVE ITEMS / SEE YA, the box app opened and closed, back on a free field. A deposit saved in game wasn't tried.
    - FLY: FieldMove_InitCheckData + FieldMove_CheckFly (the field move table at 0x020F7CE4), the fly flag per spawn
      (sub_02034FC0, UNK_020F2224's 20 spots), the fly context and task (sub_02063888 / sub_020638BC) and the journal. Indoors
      answers NOT_HERE, without the Cobble Badge NEED_BADGE; flown to Sandgem on both carts, landing outside its Pokemon
      Center on a free field, its flag set after.
    - QUICK HATCH: played headless before (the Quick hatch section above), offered now that the field read says when the
      field is free.
    Left off: the code helpers (EXP SHARE, REUSABLE TMS, NO HMS NEEDED, INSTANT TEXT...), the bag's USE / GIVE / TAKE, key
    items, TRADE EVOS, CENTER, SHINY ODDS, DS RESOLUTION's own check (it rides the same GPU path); bike / surf weren't walked.
    - MAP, DEX, GUIDE (2026-12-24): `scripts/gen_dp_world.py` writes the wild sets of each version, the bosses, HERE's things
      and the Town Map's places from pret/pokediamond (`GuideGen4DiamondGen.kt`, `Gen4TownMapDiamond.kt`); run on Platinum's
      cart its script reader gives the shipped Platinum data. The save has VarsFlags at body + 0xD9C and the Pokédex at
      0x12DC; the player's avatar is at FieldSystem + 0x38, its map object at + 0x2C. DEX pages and pictures come from the
      cart (`NdsArt.DEX_DIAMOND` / `DEX_PEARL`); the pictures are scrambled from their last word back, Platinum's from the first.
      The Town Map's drawing is Platinum's to the pixel, but for the player's heads.
    - The Linux handhelds' own DS companion (C, `linux/dsperate`) doesn't know these two carts.
    Europe's English Diamond / Pearl (`ADAE` / `APAE` rev 13, 2026-12-27): the USA carts' ARM9, ARM7 and every overlay byte for
    byte (only the title's `op_demo.narc` and a few bytes of `msg.narc` differ), so rows of the same words, and the USA carts'
    helpers (`usSet`); run beside them on the USA save: the same answers and the same pictures.
    Italian Diamond / Pearl (Versione Diamante and Versione Perla, `ADAI` / `APAI` rev 5, 2026-12-25): rows of `gamedata/nds/ports.toml` (base `diamond`, callSet
    400 + n), Pearl's words the same as Diamond's; run beside the USA carts on the USA save with the list Italian Platinum had
    (note 31; no NO HMS NEEDED, which Diamond / Pearl don't have). The save editor and the DEX read their text off the cart.
    French, Spanish and German Diamond / Pearl (`ADAF` / `APAF`, `ADAS` / `APAS`, `ADAD` / `APAD` rev 5, 2026-12-27): the same way, on
    the USA save: the X menu, the bag, the options, PC anywhere, FLY, a wild battle with FULL EXP, an Egg hatched.
    Korean Diamond / Pearl (`ADAK` / `APAK` rev 0, 2026-12-27): the same way, on the USA save with its footer's magic word changed
    (0x20070903, as for Korean HeartGold); their text banks are numbered their own way (`NdsArt`'s `NAMES_DIAMOND_KO`).
    Japanese Diamond (`ADAJ` rev 0, 5) / Pearl (`APAJ` rev 0, 1, 5, 6), 2026-12-27: another compiler's build, checked the same way on the
    USA save (Diamond rev 5, Pearl rev 5 and 1; the others are one of those three byte for byte in code). No `CATCH` line: their ball
    throw's code isn't compared with the other carts' yet. Japanese Diamond rev 1 and 6 aren't here to map.
    Diamond / Pearl's other revisions: nothing native.


68. Crystal Advance Redux (its 22-11-25 build, 2026-11-25): FireRed 1.0 edited in place, its species grown to 753 ids and its
    tables repointed. The save of it on disk is another build's, so it was checked on a new game played headless (its party
    and bag given by the game's own script commands, saved in game): EXPAND exact (`verify_wide.py`), a written move cell + A
    used that move (its PP spent), the field read by retail's addresses. Field items, FLY, PC, the bike and wild encounters
    weren't checked there, so they're left off; its Pokédex keeps 753 species past FireRed's flag bytes (no DEX yet), and its
    region map isn't FireRed 1.0's code any more (the MAP tab names the place only).
69. Heart and Soul Legends (M9.16, pokeemerald-expansion 1.15.2, 2026-11-25): the companion only so far, on Heart and Soul's
    save booted in it: party, bag, money and place, HnS's party look and Johto + Kanto map from its own ROM. The field
    features (field items, FLY, wild encounters, the code patches) aren't mapped yet (EXPAND is: note 83).
    Battles (2026-12-18, both builds): no battle column applies, because its battles aren't pokeemerald-expansion's. A wild
    battle (`setwildbattle` / `dowildbattle` run through its ScriptContext_SetupScript, 0x082B44FC; M9.17f 0x082B54F0) and a
    trainer battle (`trainerbattle` with no intro) are both fought on the field by an engine of its own: gMain.callback2
    stays the overworld's (0x081D9F8D), gMain.inBattle is never set, and gBattleMons, gBattleTypeFlags, gBattlersCount and
    the controller funcs stay zero. It has no FIGHT / BAG / POKéMON / RUN menu or move menu to steer: the moves sit along the
    bottom of the screen and are picked with A, R opens the bag (SELECT switches and START Mega Evolves, its tip says). So there are no
    handlers, cursors or gPartyMenu for battle buttons, one-press picks or the POKéMON switch, and the BATTLE tab can't be fed
    the usual way. What was found, for a reader of its own later: its state is a struct at 0x0201FDB4 in both builds (+0 is 1
    while a battle runs and 0 once it has ended, +2 its step: 2 while it waits for the player, 8 / 9 while a turn plays, 0x14
    once it's over; +0x0A the trainer's id, 0 in a wild battle; gPlayerParty and gEnemyParty's addresses at +0x9C / +0xA0 and the
    HP bars' shown HP at +0xB6 / +0xB8, each 8 bytes later in M9.17f). gEnemyParty is gPlayerParty + 0x258 (0x02000530) and
    the party structs' HP changes as the turn plays out (a hit taken shows there first, then on the bar). Still unknown: which
    party slot is out on each side (a Pokémon copied into the party or gEnemyParty by hand wasn't taken in, so no switch could
    be made headless), which is what a BATTLE tab for it needs first.
70. Green (Japan) in LandaR's English translation (v1.0, `GEN1_GREEN_LANDAR`, 2026-11-25): the Japanese cart's RAM (pret's
    `pokegreen.sym`), English's species, move and item ids. Its battle menu is the Japanese one: ITEM top right, POKéMON bottom
    left (`Gen1Config.itemTopRight`, `GbPartySwitch.actionCell`), the moves a row apart from row 8. Battle buttons, one-press
    picks and the POKéMON switch read their menus on the `green_landar_battle*` fixtures (a new game played headless); the
    controls' timing wasn't run against the running game. The rest, each from `pokegreen.sym` and checked headless on that save:
    - EXPAND (`pk_wide_gb.c`'s row for CRC32 `5b4cdebb`): `widecheck` exact on every walking frame; the frames that don't match
      are the FLY landing's BGP fade and a battle's opening, as on Red. FOLLOWER (`pk_gb_follow.c`'s `gbfGreen`): walks behind,
      tall grass covers its lower half.
    - FLY, PC anywhere and WILD ENCOUNTERS (`GB_FIELD_GREEN_LANDAR`): Red's ways in at the Japanese addresses (wJoyIgnore CD66).
    - BOXES and the PC's moves (`GEN1_GREEN_BOXES`, `GEN1_BOX_CALLS_GREEN_LANDAR`): 8 boxes of 30, 6-byte names, boxes 1-4 in SRAM
      bank 2, 5-8 in bank 3; two deposits, the first box change and one more deposit by the game's own functions
      (`green_landar_boxes`), the save ChangeBox wrote rebooted. The party order (SWITCH) trades 6-byte names.
    - Game options (`GbGamePatches`): INSTANT TEXT, LOW HP BEEP, FIELD POISON, REUSABLE TMS (BootedUpTMText is inline here,
      `TM1_INLINE`: taught with `rompatch`, the TM still in the bag) and EXP SHARE. No RUNNING SHOES or EXP SHARE's modern
      mode (their code's shape isn't in the cart), no NO HMS NEEDED (bank 1 has no free room for its trampoline and the
      Japanese RAM has no wFieldMovesLeftmostXCoord).
    - STEADY music (`GEN1_MUSIC_GREEN_LANDAR`): Red's songs, park and loop points, its own PlayMusic (0x0E35).
    Not done: bag USE (its item routines aren't mapped) and the TRAINER CARD (the Japanese card is laid out apart).
71. Boundless Black 2 (v1.0, 2026-11-29; `BoundlessBlack2`): US / Europe Black 2 edited in place under a game code of its
    own (`IMWE`), its ARM9 retail's with hooks into 167 KB of added code, every overlay and static where Black 2 has it. The
    app and the native side tell it by its header (title, ARM9 offset and size) and run it on Black 2's reader and field
    table; its species (1,085 ids), moves, items, types (Fairy), chart, icon palettes and item icons are read from the cart
    (`NdsArt.readBoundless`: the offsets came from reading each hooked function). No save existed and a retail Black 2 save
    is erased by it, so a new game was played headless (`boundless_black2`, `boundless_black2_battle`): EXPAND's `widecheck`
    counts as retail Black 2's own do (about a fifth of the overlap within a texel on both), the field read and DS LAYOUT's
    touch rules are Black 2's, PC anywhere opened the game's PC, and in the first trainer battle a tap on FIGHT and on a
    move (`NdsBattleTaps.GEN5`) played the turn. BAG, RUN and POKéMON (2026-11-30, the wild battle on Route 1): each tap
    opened the game's own bag / ran ("Couldn't get away!" at Lv 6 against Lv 75) / opened its party screen, as on Black 2.
    They first hung the battle: its own code fills the ITCM to 0x01FFFDA0 (retail Black 2's ends at 0x01FF9400), our PC /
    FLY hook and its job were written over part of it (from 0x01FFC000) and left there, and the battle's bag and party
    screens then jumped into the job's arguments (a data abort in the interpreter, the battle waiting on a screen that
    never opened; retail Black 2 after the same FLY opened its party screen fine). The cart's own bytes (its ARM9 holds
    the ITCM's image) now go to the core, which puts them back after every job and over a loaded state
    (`pk_nds_call_keep_itcm`, `BoundlessBlack2.ITCM_KEEP_*`): the damaged state's battle opened both screens again, and
    after PC anywhere and FLY with it on, the ITCM matched the cart byte for byte and the next wild battle's party opened.
    The POKéMON switch is Black 2's (note 75). WILD
    ENCOUNTERS (2026-11-29): its 615 retail zones keep Black 2's encounter tables (135 of 135 the same) and it added 84;
    the rates come from its cart (`DsWildRates.resolver`). Walked headless on Route 1 (`boundless_black2_wild`'s game,
    after FLY's job flew it to Accumula Town): OFF 300 grass steps without a battle, the zone's rates zeroed in RAM and
    put back exactly when turned on again, then a wild battle. FLY (2026-11-29): its 40 towns from the cart (Black 2's
    24, Johto's 16), Johto's arrival flags (15801 on, past the save's 3,064) from the hack's own flag bank in RAM
    (`BoundlessBlack2.FLAG_BANKS`); headless, the job flew to New Bark Town (its flag set at the computed bit), the
    check passed there and it flew back to Aspertia City (`boundless_black2_johto`). Not tried, so off: the bag's USE,
    SHINY ODDS and the other game options. Its first save takes about a minute; saved and booted again headless,
    CONTINUE loads it. melonDS only at first: DSperate named a 512 KB save chip for it until pk_nds_dsp.cpp gave it the
    1 MB one (2026-12-13: the Definitive Edition's save loads in dsp_dump, the helpers below were played there too).
    v1.0.8 (2026-12-01, `BoundlessBlack2.V1_0_8`): the same header with its added code rebuilt (told apart by its
    ARM9's CRC32), every table and buffer at its own place (`BoundlessBlack2.Build`). v1.0's save loaded in it with
    CONTINUE and was played on headless (`boundless_black2_v108*`): the field read; EXPAND's `widecheck` counts the same
    as v1.0's at the same spot; the rival's battle read and a tap on FIGHT and on a move played the turn; PC anywhere
    opened the game's PC and the ITCM window held v1.0.8's own bytes after it; FLY flew to Accumula Town; WILD ENCOUNTERS
    OFF walked 300 grass steps on Route 1 without a battle (the same walk on met one at the 13th step); an in-game save.
    Not tried on v1.0.8: BAG, RUN and the POKéMON switch from the battle buttons (v1.0's checks run Black 2's code,
    unchanged here), Johto's FLY.
    v1.0.9 (2026-12-06, `BoundlessBlack2.V1_0_9`): the same header but its stored ARM9 0x200 longer (`Build.arm9Size`; the
    native check takes both sizes), only code past the tables changed: every table and buffer where v1.0.8's are, its ITCM
    image 0x200 later (65 bytes of the keep window its own). v1.0's save loaded in it with CONTINUE and was played on
    headless (`boundless_black2_v109*`): the field read; EXPAND's `widecheck` counts of v1.0.8's order at the same spot; the
    rival's battle read at the command menu; PC anywhere opened the game's PC and the ITCM window held v1.0.9's own bytes
    after it; FLY flew to Accumula Town; WILD ENCOUNTERS OFF walked 120 grass steps on Route 1 without a battle (back on,
    one within 30). Not tried on v1.0.9: the battle buttons' taps, an in-game save, Johto's FLY.
    Definitive Edition (`BoundlessBlack2.DEFINITIVE`, the English community add-on on v1.0.9): the same header with a
    bigger ARM9 (told apart by the CRC32 of its packed part), v1.0.8's tables and buffers, its ITCM image 0x200 later.
    Mapped from its patch, then played headless on its v1.0.9.3 (the same ARM9; 2026-12-09, docs/DEVELOPMENT.md): v1.0's
    save on the lookout, the rival's battle (the battle buttons' taps land on its restyled panel), PC anywhere, FLY to
    Accumula Town, and WILD ENCOUNTERS OFF also keeping the add-on's own Pokemon out of Route 1's grass. Its wild battles
    start when one of those runs into the player, set up by the game as a trainer's (no running): catching is in the field.
    Overworld Encounters (`BoundlessBlack2.OVERWORLD`, 2026-12-10, a community add-on on v1.0.9 by the Definitive Edition's
    maker: Pokemon walking the grass and nothing else): v1.0.9's code but a few calls (its ARM9 0x91564 bytes, told apart by
    its CRC32), every table, buffer and the ITCM image at v1.0.9's offsets, the keep window v1.0.9's bytes. Played headless on
    v1.0's save (`boundless_black2_overworld*`): the lookout, the rival's battle at the command menu, PC anywhere and FLY to
    Accumula Town with the ITCM window kept, an overworld Pokemon's battle on Route 1 (a trainer's battle, as the Definitive
    Edition's: "no running"), and WILD ENCOUNTERS OFF keeping them out of the grass. Not tried: the battle buttons' taps.
    v1.0.10 (`BoundlessBlack2.V1_0_10`, 2026-12-12): the same header, its added code rebuilt again (its ARM9 0x910A4 bytes, told
    apart by its CRC32): every table at its own offset (the chart, the item icon list and the machines 0x670 past v1.0.9's,
    the species words 0x8C), its buffers 0x5AC past v1.0.9's, its ITCM image 0x1428 later (docs/DEVELOPMENT.md). It has the
    walking wild Pokemon of the Overworld Encounters add-on in it. Played headless on v1.0's save (`boundless_black2_v1010*`):
    the lookout, the hack's Pokedex block at its new place, PC anywhere and FLY to Accumula Town with the ITCM window kept,
    EXPAND's `widecheck` counts as v1.0.9's on the same walk, a walking Pokemon's battle on Route 1 (a trainer's battle, BAG
    greyed) where the battle buttons' FIGHT and move taps used the move, and WILD ENCOUNTERS OFF keeping Route 1's grass
    empty (on, a wild battle). Not tried: the rival's battle, an in-game save, Johto's FLY.
    v1.1.0 (`BoundlessBlack2.V1_1_0`, 2026-12-13): its ARM9 stored at a new cart offset (the header's 0x20: `Build.arm9Offset`,
    the native check takes it), its added code rebuilt again, every table and buffer at its own place, 100 added machines in
    8-byte records (`Build.machineCount` / `machineStride`) and 76 more item icons (docs/DEVELOPMENT.md). Played headless on
    v1.0's save (`boundless_black2_v110*`) the same way as v1.0.10, with the same results: the lookout, PC anywhere and FLY
    with the ITCM window kept, EXPAND's `widecheck` counts as v1.0.10's on the same walk, the walking OMASTAR's battle where
    FIGHT and a move tap ran the turn, and WILD ENCOUNTERS OFF. Not tried: the rival's battle, an in-game save, Johto's FLY.
    A build the app doesn't know (from 1.7.2, `BoundlessFinder`, 2026-12-15): its tables are looked up in the cart, all of them
    or it stays not supported; PC and FLY only where the code they call is Black 2's (docs/DEVELOPMENT.md).
    Black 2's Gen 5 helpers on v1.0.9, the Definitive Edition and v1.1.0 (2026-12-13, `BoundlessBlack2.Build.gen5Qol`, by
    the build's ARM9 CRC32; the Definitive Edition's save, which loads in v1.0.9 and v1.1.0 too): ALWAYS CATCH, its overlay
    167 changed just before the catch routine but not in it (the routine byte for byte at Black 2's 0x021AF6B0, in the cart
    and in RAM in a battle); on v1.0.9 a Lv 2 PATRAT and on v1.1.0 a Lv 3 SKWOVET at full HP broke out of a POKé BALL, the
    same throw caught each with the patch; on the Definitive Edition (whose wild battles are the walking Pokemon's: A on
    one) the patch went in and the ball caught. On DSperate (dsp_dump) the patch went into the battle's code and came out
    when turned off on all three, and the ball caught (Lv 3 foes, caught without it too). LOW HP BEEP OFF: its overlay 168
    keeps the sound manager byte for byte at Black 2's address (0x021F1966's compare); on each of the three the lead at 3 HP
    into a wild battle started the low-HP sound player without the patch and not with it, at 24 HP neither; on DSperate the
    compare went in (0x28FF) and back out on all three. INSTANT TEXT: its ARM9 keeps Black 2's printer at 0x0202254E (the
    only one `findGen5` finds in its RAM); "A wild ... appeared!" printed in 2 frames with it, 12 (v1.0.9), 13 (v1.1.0) and
    14 (the Definitive Edition) without; on DSperate (`pk_ndsd_code_write`) the loads went in and out on all three, the
    Definitive Edition's battle reaching its menu 15 frames sooner. QUICK HATCH: Black 2's party in the save image (0x18E00)
    and its step check; on each of the three the lead made an Egg at 0 cycles gave "Oh?" on the next step (on the Definitive
    Edition the whole hatch scene, IS_EGG 0 and friendship 120 after), at 5 cycles nothing in two steps; the same on
    DSperate on all three. WILD PIN stays off: the pins are offered from GUIDE > HERE and the HUD's WILD, which Boundless has
    no guide data for (its zones' tables in RAM are Black 2's shape, its added species' ids past 709). Not tried, so off: its
    other builds.
    Definitive Edition over v1.1.0 (`BoundlessBlack2.DEFINITIVE_V1_1_0`, 2026-12-14, the add-on over v1.1.0): v1.1.0's cart
    offset with a longer ARM9 (0x96790 bytes, the native check takes it there), v1.1.0's tables, buffers and ITCM image, its
    machines moved to a copy with five more (105, docs/DEVELOPMENT.md). Played headless on the Definitive Edition's save: CONTINUE
    on Route 19, PC anywhere opened the game's PC and FLY flew to Aspertia City with the ITCM window kept, EXPAND's `widecheck`
    counts as the other builds' (about a fifth of the overlap within a texel), and a walking PURRLOIN's battle (A on it). Its
    helpers (`gen5Qol`): ALWAYS CATCH and LOW HP BEEP OFF went into the battle's code at the routines' Black 2 addresses and
    came out when turned off, on melonDS and DSperate; INSTANT TEXT's printer is the one `findGen5` finds (0x0202254E), the
    battle reaching its command menu 11 frames sooner with it on melonDS, the loads in and out through `pk_ndsd_code_write` on
    DSperate. QUICK HATCH writes through v1.1.0's config (the same RAM); not hatched on this build. Not tried: a ball thrown,
    the battle buttons' taps, an in-game save, Johto's FLY.
    EXP SHARE (2026-12-14) on v1.0.9, the Definitive Edition, v1.1.0 and the Definitive Edition over v1.1.0: the hack's own EXP
    routine already gives the bench half, so the row is OFF / ON and ON gives it the whole (the Exp share section).
    CHEATS' BUILT IN (2026-12-14) on the same four builds (`BuiltInCheats.supportedDs`'s boundless argument): its battle
    keeps Black 2's main module and BTL_POKEPARAMs, its save image Black 2's money. Played headless with the writes made
    between frames (`BuiltInCheats.stepGen5`'s rules, run over nds_dump / dsp_dump's stdin): a walking Pokemon's battle,
    the lead's HP and PP unchanged in both copies through three turns with them, falling without (melonDS on all four,
    DSperate on the Definitive Edition over v1.1.0); MAX MONEY's u32 shown by the game's own trainer card as $9999999.
    The bag's USE, GIVE and TAKE (2026-12-14) on the same four builds (`DsWildRates.cartFeatures`' `boundlessFeatures`): its
    item data is Black 2's byte for byte for every item the bag acts on, but its own code hooks the Pokemon setter's head
    (0x0201CD1C, a jump into the added code), so the job checks that hook in place of Black 2's words
    (`BOUNDLESS_BLACK2_ITEMS`). Its ITCM leaves no room at Black 2's job arguments (0x01FFF800 is its live code there: the
    field froze with it written over, headless), so the keep window grew to 12 KB (0x01FFC000 to 0x01FFF000, all the cart's
    image: the running ITCM matched it on the field, party and bag screens) and the bag job's arguments sit at 0x01FFEF00
    inside it (`PK_NDS_ITEM5_ARGS_KEPT`), put back after the job. Played headless on melonDS on all four with the Definitive
    Edition's save: a Potion took the lead from 5 HP to its 24 and left the bag, a second answered no effect; an Antidote
    cleared its poison and an Ether gave its first move 10 PP; GIVE of a POKé BALL and TAKE back; the ITCM window the cart's
    byte for byte after each, and the X menu and walking went on. On DSperate too since note 108's last paragraph. Not
    tried: an in-game save after it, the battle's bag after it.
    TRADE EVOS (2026-12-14) on the same four builds: its evolution table keeps Black 2's trade evolutions (methods 5 to 7)
    and adds its own (16 with an item held, 9 plain, 2 for a given partner), and its evolution check (0x02020788) is a jump
    into its added code that takes Black 2's arguments and runs Black 2's rule for the trade's method class, so the job's
    table is Black 2's with that hook as its word (`BOUNDLESS_BLACK2_EVO`). The job's code and arguments sit in the kept
    window (0x01FFC680 .. 0x01FFCE00 and after), which the core puts back once the scene's event is gone (`restoreKept`
    waits for it). Played headless on melonDS on all four with the Definitive Edition's save, the lead made a KADABRA:
    CHECK named its trade target (and none for the save's own lead), START played the scene, the field came back with the lead
    evolved, the ITCM window the cart's byte for byte and the X menu opening. On DSperate too (note 108).
    SHINY ODDS and SHINY ALERT (2026-12-14) on v1.0.9 and v1.1.0 (`BoundlessBlack2.shinyOddsProven`): its battle is set up
    as Black 2's (the battle overlay 167's proc, its work NULL for the frames before the battle copies the parties, a wild
    setup's competitor 0 party at +0x28), so Black 2's roller (`ShinyOdds.DsRoller`) runs it unchanged. Played headless on
    the Definitive Edition's save, the same walk into Route 19's grass on melonDS and DSperate: in the window the foe's
    record (one of the hack's added species) was given a shiny personality the roller's way (nature, low byte and bits 16 /
    31 kept, blocks moved and encrypted again) and the battle drew it in its shiny colours, the same battle left alone drew
    it plain. Its walking wild Pokemon (v1.1.0's and the Definitive Editions') are set up as a trainer's battle, which the
    roller and SHINY ALERT leave alone; the Definitive Editions stay off (no wild battle of theirs met headless). NO HMS
    NEEDED stays off: its code is built to run at 0x01FFFC00 with its arguments at 0x01FFFF00, the hack's live code on all
    four builds; moving it needs the stub built for another place and that place checked unused in battles and menus.
    The QUICK MENU there (2026-12-14): PC and FLY are the companion's (the jobs above, melonDS and DSperate: not on
    BananaDS); REPEL uses a keep-away spray from the bag by Black 2's way (`useGen5Repel`: the bag's
    count and the step counter at the save image's 0x2192D, RAM only, every DS core), and the game counts it down (headless
    on all four builds, set to 100: 93 to 95 after a walk in the grass); WILD flips WILD ENCOUNTERS (above); SAVE STATE,
    LOAD STATE, FF, TURBO A, TOUCH SCREEN, SOFT RESET and COMPANION are the app's own, as in every DS game. BIKE and ROD
    aren't offered: the DS key items' register is Gen 4's only for now.
    The POKéMON CENTER (HEAL, the QUICK MENU's HEAL, FORGET, RELEARN, NICKNAME), TMs from the bag (note 109) and the party
    and move order (2026-12-15) on the same four builds, on every DS core (`DsFieldActions.canCenter` follows the bag): its
    party records, trainer block and TM pocket are Black 2's in Black 2's save image, so `DsCenter` / `DsTm` / `DsPartyOrder`
    run unchanged. Played headless (nds_dump, `DsCenterLiveTest` over its RAM, which reads Boundless as the app does) with the
    Definitive Edition's save on all four: the lead copied into a second slot and TM06 put in the pocket, both poisoned at
    HP 1 with a move's PP 0 (the game's party screen and summary showing it), then HEAL (24 / 24, status clear, PP full),
    FORGET of the second move, RELEARN offering it back from the cart's level-up list and writing it in, TM06 into the free
    slot (the game's bag naming the same move the app does, the TM kept as Black 2 keeps them), a move moved, NICKNAME and
    the two slots swapped: the party and summary screens drawing each, then saved in game and the records read back the same
    after a reboot. The machines the hack added past TM95 (2026-12-15) are its own: a record each in its added code
    (`BoundlessBlack2.Machine`: item, move, the compatibility bit and the number the bag shows, HM07's with its HM bit;
    v1.0.9's 25, the Definitive Edition over it 31 (TM120 .. TM125 in a copy after v1.0.9's table, which the code reads),
    v1.1.0's 100, the Definitive Edition over it 105), owned as a bit each in a buffer of that code (`Build.ownedMachines`:
    the game's TM pocket lists them from it, never from the save's pocket), fitting by a bit past retail's 101 in the cart's
    `/a/0/2/5` "TML1" file (a row a machine, a bit a personal record): all three read off the TM pocket's and the party
    check's code. The app lists them in the bag's TM pocket under the game's numbers, teaches them from it and lists the ones
    that fit on the DEX's machines. Headless on all four: TM101 (and TM120 on v1.1.0, TM120 or TM195 on the Definitive
    Editions, the six / five they added) given by its bit, the game's bag listing it as "No. 101 Iron Tail" and so on, taught
    from the companion, the summary showing the move, saved in game and read back after a reboot, the bits kept. RELEARN on
    an added species: a FROAKIE (710) at Lv. 6, the game's own MOVE RELEARNER listing what the app does on each build (POUND,
    GROWL and WATER GUN; BUBBLE in place of WATER GUN on the Definitive Edition over v1.0.9; all four over v1.1.0): the
    cart's level-up lists. DSperate's run isn't tried (dsp_dump is arm64 only), but the writes are the same RAM.
72. The 3DS games (Azahar: the app's `n3ds` module, and the desktop's `libretro/n3ds` core for Windows, macOS and x86_64
    Linux with its companion in `linux/n3ds`; not on iOS, the Linux handhelds, the Switch or the 3DS homebrew;
    on for players in 1.7.0's beta, 2026-11-29; docs/3DS_GAMES_PLAN.md): Battle buttons = ONE SCREEN's corner buttons,
    which tap the game's own touch screen (`N3dsBattleTaps`: X / Y and the Legacy hacks, ORAS, Sun / Moon's column of
    moves, which Ultra Sun / Ultra Moon share; drawn as X's round buttons, `XyBattleCorner`, or from 1.7.2 as the Alola
    games' plates and move cards, `SmBattleCorner`, with the game's ball button in a wild battle: it taps the game's,
    whose ball panel the battle reads as the bag, 1 / 5); with two screens the game's own touch screen is on the bottom one.
    Field reads = the scene reader (`Gen6Reader.sceneOf`: the loaded modules and the X menu's byte), which floats the
    touch screen in and shows the HUD on the field. EXPAND = the top screen's draws widened in clip space on ONE SCREEN
    or two displays (docs/plans/3ds-expand-battle-zoom.md; on AZAHAR RF from 1.7.2, its own widescreen); ZOOM pulls the
    game's own camera back. Gen 6 / 7 TMs never run out, so REUSABLE TMS is n/a. Ultra Sun / Ultra Moon (1.7.2,
    `Gen6Reader.POKEMON_USUM`): every address mapped headless on the players' saves (Ultra Sun's and Ultra Moon's own
    a player's Ultra Sun and Ultra Moon saves, a Blacephalon one, a Tapu Koko one for the battle: dumps at the command menu, the moves, the bag, the
    party and mid-turn, `SmBattleDumpTest`'s POKEDAISY_USUM_DUMPS), Sun / Moon's battle addresses and tap places held;
    the European carts run the same code byte for byte (Ultra Sun's checked in memory). Battle INFO (2026-12-14): in the Alola
    games the battlers' stats and stat stages come from their battle records (+0x1DA, the stages 0x10 on: a Moon battle's
    Intimidate and Swords Dance read headless), and FOE TEAM's member that's out follows its record's HP. Omega Ruby / Alpha
    Sapphire's too (2026-12-15): the stats at +0xF6 and the stages at +0x104 (an Omega Ruby battle's Nasty Plot and Howl read
    headless); X / Y's at the same places (both sides' Growl). Double battles (2026-12-15, headless in X, Omega Ruby and
    Sun: two trainers against two of the player's, the carts' own trainers made doubles in the test): both battlers a side,
    the one the game asks and the "which target" screen, which floats in (`Gen6Reader.battlerRecords`, `battleUiRoot`). The
    POKéMON pick works in every one (Sun / Moon's party screen: Moon headless), and the keep-away spray's steps and AUTO
    REFILL too (X / Y's count at the bag + 0x160D6). X's double, its REFILL, Sun's pick and a wild Pokémon calling another
    (two against one) played on the RP6. Not seen: hordes, triple battles.
    Field items (2026-12-15, the Android app alone: `N3dsBag`, plain RAM writes on the free field): USE of medicine, revives,
    cures, PP items and berries, read from the cart's item records (`Gen6Items`, the archive eight after the moves': a hack's
    changes and Sun's smaller heals follow), the keep-away sprays (+ the QUICK MENU's REPEL), GIVE / TAKE. Left to the game:
    vitamins, herbs (friendship), PP Up, level and evolution items, what changes a form (Plates, Drives, Memories, the two
    orbs), Z-Crystals. Headless on X, Omega Ruby, Sun and Ultra Sun: the app's own writes, each game's party and bag
    screens after them, a save in the game and a reboot from it, every field the same. Not yet on a device.
    The party (2026-12-15, the Android app alone: `N3dsParty`, the same writes): the POKéMON CENTER's four (relearning from the
    cart's level-up list of the species and form, names of 12 letters), TMs / HMs from the bag (who can learn one by the cart's
    personal records; a machine is never used up, an HM's move never forgotten for another), the party's and the moves'
    order. The party's order is a list of pointers before the records, which the games' own SWITCH changes and the records
    don't follow (`Gen6Reader.partyOrder`; the companion showed the old order until then, on computers too). Tried headless in
    the same four games, on top of their own SWITCH too, then saved in the game. Not yet on a device.
    QUICK HATCH (2026-12-16, `N3dsParty.hatch`): the Egg's friendship byte (its cycles) to 0, and the game hatches it on the next
    step, as Gen 5 does. Headless in X (the whole scene), Omega Ruby and Sun ("Oh?" on the first step).
    WILD ENCOUNTERS (2026-12-16, `N3dsWild`): the field module's table of how the chance of a battle grows by the step, each
    row's steps and most at 0 (72 bytes in X / Y and Omega Ruby / Alpha Sapphire, 36 in the Alola games), written only over the
    cart's own bytes and put back with ON. Omega Ruby's Route 110 headless: 110 steps in grass and no battle, the chance at 0
    throughout; ON again, a battle in the first lap. Ultra Sun's cave: 9 laps and none, ON again one in the third. X's and Sun's
    code is the same, not walked.
73. PC items from the bag (2026-11-28, `GbPcItems.kt`): on Gold, Silver and Crystal (every language) and Red, Blue (every language)
    and Yellow (English and German), the bag's `PC` button switches the list to the PC's item storage, with WITHDRAW / DEPOSIT and a
    quantity, by the games' own functions as their PC does: Gen 2 ReceiveItem (TossItem + 0x13 in every cart) and TossItem on
    wNumItems / wNumPCItems (Crystal D8F1, Gold / Silver D616, WRAM bank 1), deposits from ITEMS, BALLS and KEY ITEMS; Gen 1
    AddItemToInventory (RemoveItemFromInventory + 0x14, Yellow + 0x10: its homecall goes through BankswitchCommon) and RemoveItemFromInventory on wNumBagItems / wNumBoxItems (the bag's
    + 0x21D in every retail cart, read on every fixture). Each cart's code checked (`Gen1PcItemsTest`, `Gen2PcItemsTest`: 15 Gen 2
    and 9 Gen 1 carts), the moves against stand-ins of the games' functions; tried on a Thor in Red, Yellow and Crystal, not yet run headless. The game's own
    PC stays on the HUD and the QUICK MENU there.
74. The exact builds of Crestfall, Petalburg Dynasty, Mercury, Generation 3 Evolved, German Heart and Soul, German Quetzal and
    German SoulGold show the party, bag, place names and live battle information. Battle commands use the game controls.
    Heart and Soul Legends M8.1b shows the party, bag and place names. Generation 3 Evolved 1.0.0 and the German builds
    of Heart and Soul, Quetzal and SoulGold use their own in-game PC menus. The German Quetzal build shares Alpha 9 v1
    map support. See the compatibility table for the companion tabs.
75. The POKéMON switch on Black 2 / White 2 (every language) and the hacks on them (Blaze Black 2 / Volt White 2 Redux,
    Boundless Black 2), 2026-11-30: the companion's pick taps the game's own touch screen as HeartGold's does
    (`NdsBattleTaps.GEN5`: POKéMON, the party screen's panel, the SHIFT it opens; their places are HeartGold's).
    `gen5SwitchSlot` finds the panel: the battle's member list is the party screen's order, each member's +0x19 the
    save's slot it came from (BATTLE_SETUP_PARAM's party). Headless on the player's Black 2 save (a wild WATCHOG on
    Route 1): the third panel and SHIFT sent APPLE in, and the party screen then showed the battle's order
    (`black2_switched`). The screen is reported up 11 frames after POKéMON, but a panel tapped at 65 / 66 frames was lost
    or opened another Pokémon's page; from 72 on each took, so Gen 5 waits 75 frames (`Layout.partySettle`). Singles only
    (a double's screen has two sides). White 2, the ports, the Redux builds and Boundless weren't switched headless: their
    battle and party code is Black 2's (Boundless's new game has one Pokémon). Black / White (2026-12-15): the same taps and
    reads (Black's battle config), played headless on the player's Black (a wild PATRAT on Route 1, six in the party: the party
    screen read open, the slots read back after a SHIFT, a panel 86 frames after POKéMON taken); White and the ports run
    Black's battle code. Not Blaze Black / Volt White (not tried).
76. Following Platinum v1.1.3 and Following Renegade Platinum (2026-12-02; Mikelan98 and AdAstra's following Pokémon, and
    chensquared's merge of it with Renegade Platinum, whose patch says v1.2.0 and which players call "v2.0"): US Platinum
    rev 1 edited in place, the header saying rev 0, whose addresses are rev 1's, so the native side runs them as Platinum.
    Following Platinum keeps retail's species and moves; Following Renegade reads Renegade Platinum v1.3.0's tables (its
    species, moves, chart, TMs and icon palettes equal v1.3.0's, `RenegadePlatinumTest`), told apart by v1.3.0's chart,
    which it keeps in a file of its own at cart 0xC1D23C (`RenegadePlatinum.typeChartOffset`). Checked headless on
    Platinum's save, which loads in both, with two Pokémon given by the game's own GivePokemon: the party read
    (`FollowingPlatinumDecodeTest`), FLY's job flew to Twinleaf Town, PC anywhere opened the storage system, EXPAND drew the
    town widened with the following Pokémon beside the player, `widecheck`'s overlap differences the same as retail
    Platinum's on the same save and flight. Battle buttons weren't tried (their battle overlay changed); bike / surf and
    WILD ENCOUNTERS are retail's code, untried. The Fairy Type build of Following Platinum (v1.1.2, 2026-12-13) gives 20
    species and 4 moves Gen 6's Fairy type (9, "???"'s slot) and keeps Gen 6's chart packed in battle overlay 16, where
    retail's sits (cart 0x210194: type pairs, then a nibble each, `RenegadePlatinum.packedChart`; Following Renegade's
    overlay holds the same chart, equal to its file's). It's read Renegade's way (types, moves, chart from the cart) but
    keeps Platinum's GUIDE (its world is retail's: `RenegadePlatinum.platinumWorld`). Checked headless on Platinum's save
    with the same two gifts and a wild SNUBBULL, Fairy in the battle (`following_platinum_fairy(_battle)`).
77. Super Dark Worship (2.0.3, GRILOX's hack in Raizen's English translation, a CFRU hack with DPE; 2026-12-02): FireRed rev 0's RAM
    (every RAM pool word of its code is rev 0's) on a new game played headless (it deletes retail FireRed's save; Normal
    difficulty, no randomizer or level cap; the party and items through rev 0's ScriptContext_SetupScript, saved in game). Its
    tables through FireRed 1.0's literal pools (`gen_cfru_tables.py super_dark_worship`), Fairy as CFRU's 23. One-press picks:
    a written move cell + A used QUICK ATTACK (its PP 30 -> 29) in `super_dark_worship_battle`. Its region map and the AREA map
    from the ROM. The POKéMON switch, field items, FLY, EXPAND and the field reads weren't tried. On boot it calls its newest
    save copy corrupted and loads the previous one (the same game), on a save made headless.
78. FireRed & LeafGreen+ (1.5.1, Deokishisu's pokefirered fork, its source public; 2026-12-02): a rebuild of FireRed rev 0 with
    agbcc, so every address moved; each paired with rev 0's by the masked code around its literal-pool words, then read in its own
    captures. Retail FireRed's save loads, but its bag doesn't fit FRLG+'s (seven pockets, key items and TMs packed as indices /
    bits), so the fixtures are a new game played headless (givemon / additem through its ScriptContext_SetupScript, saved in game).
    One-press picks: a written move cell + A used GROWL (its PP 40 -> 39) in `frlg_plus_battle`; a written POKéMON cell + A opened
    the party menu, DOWN, A, SHIFT sent party slot 1 in (FireRed's list, its own gPartyMenu). The DEX reads its moved tables;
    its TM learnsets are lists behind pointers, so MOVES lists level-up moves only. GUIDE: NEXT BOSS (FireRed's gym and League
    trainers, their teams from its own gTrainers: its held-item, custom-moves records have an ability byte before the moves; the
    EV parties of its Challenge rematches aren't read) and HERE; no area data, so no WHERE IS. It has infinite TMs of its own
    (REUSABLE TMS isn't offered). EXPAND, field items, FLY, field reads and WILD ENCOUNTERS aren't mapped (its code moved).
79. Pisces (1.5.4, Pebbler Platoon's Hoenn hack, an older pokeemerald-expansion built with agbcc; 2026-12-02): no save existed,
    so its fixtures are a new game played headless (givemon / additem through its ScriptContext_SetupScript, retail Emerald's code
    moved; saved through its START menu on the S.S. Tidal). Its RAM paired with Super Mariomon v1.5.1's code site by site, then
    read in captures. One-press picks: a written move cell + A spent that move's PP (40 -> 39) in `pisces_battle`; a written
    POKéMON cell + A opened the party menu, DOWN, A, SHIFT sent party slot 1 in (Emerald's list, its own gPartyMenu). Its
    setwildbattle is the newer expansion's (a second Pokémon's fields after the first). Its own RELIC type (19) and a Dragon on
    Fairy of 0.5x are in its type chart. The MAP tab names the place (its region map picture isn't read); no DEX or GUIDE yet.
    EXPAND, field items, FLY, field reads and WILD ENCOUNTERS aren't mapped.
80. Shin Pokémon Red and Shin Pokémon Blue (1.25.0, jojobear13's pret/pokered fork; 2026-12-02): run as RED / BLUE with Red's RAM to the byte
    (every pokered.sym symbol scripts/port_gen1.py maps lands on Red's address) and its own ROM tables (moved; Shin Blue's at
    Shin Red's places): its art and Pokédex pages (each picture's bank in base stats' byte 27, MEW in the main table), its
    BIDE / METRONOME / STRUGGLE typeless (printed TYPELESS), NIGHT SHADE's power, GHOST 2x on PSYCHIC and three item names
    (gen_gen1_tables.py shin_red). Retail Red's save stops at a blank screen after Shin's warp question, so the fixtures are a
    new game played headless with the retail save's party copied in, saved in game (Shin Blue loads it as is). Its battle menus
    read as Red's (the action menu waiting at `shin_red_battle`), but the battle buttons, one-press picks and the POKéMON switch
    weren't driven headless. No GUIDE (its trainers and wild Pokémon weren't checked against Red's), field helpers, STEADY
    music, boxes or card yet (EXPAND: note 95).
81. Azoth (English Beta 33, sum-light's Johto and Kanto on CFRU with DPE; 2026-12-02): FireRed rev 0's RAM (CFRU keeps its
    EWRAM) on a new game played headless (it ignores retail FireRed's save; the party and items through rev 0's
    ScriptContext_SetupScript, saved from its START menu once the story gives the Bag). Its tables through FireRed 1.0's literal
    pools (`gen_cfru_tables.py azoth`; gItems is CFRU's copy, found by its records), Fairy as CFRU's 23. One-press picks: a
    written move cell + A used THUNDER WAVE (its PP 20 -> 19) in `azoth_battle`. Its Johto and Kanto map and the AREA map from the
    ROM. The POKéMON switch is CFRU's grid at FireRed's gPartyMenu (headless: a written POKéMON cell + A, DOWN 0 -> 2, A, Replace
    sent slot 2 in). Field items, FLY, EXPAND and the field reads weren't tried.
82. Platinum Emerald (0.52.1, built by its own patcher from Emerald, FireRed 1.0, Platinum and SoulSilver; pokeemerald-expansion
    1.17.1; 2026-12-02): no save existed, so its fixtures are a new game played headless (Kanto picked as the start; the party
    through expansion's `callnative ScrCmd_createmon`; saved in game). Every RAM address read in its captures (the save blocks
    through its save-location table, the battle handlers read live in each menu, both battle cursors found by moving them).
    One-press picks: a written move cell + A used GROWL (its PP 40 -> 39) in `platinum_emerald_battle`; the POKéMON switch: its
    gPartyMenu's slot walked 0 -> 1 -> 2 with DOWN (a list), A, SHIFT sent party slot 1 in. Not mapped: gBattlerPartyIndexes and
    gBattleStruct (no NEXT pill on the FOE TEAM), the MAP picture, the AREA map (its tilesets are laid out
    its own way), field items, FLY, EXPAND and the field reads weren't done.
83. Heart and Soul Legends EXPAND (M9.16 and M9.17f, 2026-12-02): every address found headless on Heart and Soul's Discord save
    (`find_wide_addrs.py --pos 4`, `find_wide_objects.py`; M9.17f's tables by M9.16's contents, its gSprites the same as M9.16's:
    the finder took the shadows' part of the array for its start). gMapGroups from the current map's header; the controls lock is
    the byte its ScriptContext_SetupScript sets. Its follower is moved after the game has built the frame's OAM, so pk_wide.c's
    buildPieces now takes a world sprite's place from its own OamData when the two are a few pixels apart (a no-op elsewhere:
    FireRed, Emerald, Ruby, Rogue, Heart and Soul, Lazarus, Recharged Yellow and Unbound stayed exact). The walk is exact (440 of
    440 frames on both); its battles are fought on the field, so the map check ran through one too (M9.16 1205 of 1205, M9.17f
    1192 of 1195: a move effect's sprite caught mid-load). Its var-picked people aren't drawn past the edges.
84. Generation 3 Evolved EXPAND (1.0.17, 1.0.22, 1.0.26, 2026-12-02): pokeemerald-expansion's FireRed build, a family of its own
    (`PK_WIDE_FAMILY_EX80`: 80 sprites) and two kinds of map: its Kanto layouts (MapLayout +0x18 = 1) carry FireRed's tilesets
    (u32 attributes, 640 tiles, 7 palettes) and their border's size at +0x19 / +0x1A, its Hoenn ones (0) Emerald's
    (`LAYOUT_VERSIONED` 2: `syncSplit` switches the tileset layout per map). Addresses by `find_wide_addrs.py --sprites 80` on its
    own save (each build's gSprites and gMapGroups its own), the controls lock the byte the START menu sets. Exact headless:
    the walk (440 of 440), the battle (880 of 880) and warps into Hoenn's towns and routes (440 of 440 each). A warp onto a
    door plays its opening into the tilemap, which the check counts as a difference. Far-off people aren't drawn yet (one live
    object in the save's bedroom: the graphics table not proven).
85. Modern Emerald EXPAND (3.6, 2026-12-02): on the EX family (expansion's object events: spriteId +0x23, u16 template graphics
    ids). Its RAM is its tag's build's (`$DECOMPS/pokemodernemerald`'s .map, the statics by `find_wide_addrs.py`), gMapGroups
    through the current map's header, the far-off people by `find_wide_objects.py` (SaveBlock1's templates, flags and vars 0xF4
    past Emerald's: its Items pocket holds 90). Exact headless: the battle (1127 of 1127), Hoenn warps (440 of 440 each) and the
    walk but a door's opening (380 of 429: the game draws it into the tilemap). Field reads: the lock, text and the player's
    state read (`fieldinfo`).
86. Azoth and Super Dark Worship EXPAND (2026-12-02): CFRU on FireRed rev 0, so their rows map through rev 0's literal pools
    like Unbound's; gMapGroups Azoth's repointed table (0x08B3B100, through the current map's header), Super Dark Worship's
    at rev 0's address (rewritten in place). Exact headless on their own new games: Azoth 440 of 440 map and 911 of 911
    battle frames, Super Dark Worship 440 of 440 and 894 of 894; the field reads (lock, text, the player's state) read right.
    Far-off people aren't drawn: their CFRU graphics lookups aren't mapped yet.
87. Pisces EXPAND (1.5.4, 2026-12-02): Emerald's family, mapped through retail's literal pools (an agbcc build, Super Mariomon's
    shape) with its moved RAM from `find_wide_addrs.py`, gMapGroups its one code reference (0x0879B400) and triple-layer
    metatiles (24 bytes, as Lazarus: its tilesets' metatiles run 0x3000 bytes to their attributes). Exact headless on its own new
    game: 440 of 440 map and 1097 of 1097 battle frames; the field reads (lock, text, the player's state) read right. Far-off
    people aren't drawn (its SaveBlock1 grew: the templates at 0x16FC, its flags and vars not proven).
88. FireRed & LeafGreen+ EXPAND (1.5.1, 2026-12-02): FireRed's family mapped through rev 0's literal pools (an agbcc pokefirered
    fork: rev 0's code, moved), sSpriteOrder (no pool word) by `find_wide_addrs.py`. Exact headless on its own new game (440 of
    440 map and 891 of 891 battle frames) and warps into Pallet Town and Viridian City (440 of 440 each, the people past the
    edges drawn right); the field reads (lock, text, the player's state) read right.
89. Platinum Emerald EXPAND (0.52.1, 2026-12-02): expansion 1.17.1 on the EX family with Generation 3 Evolved's two kinds of map
    (`LAYOUT_VERSIONED` 2: its Kanto layouts carry FireRed's tilesets and border size; on 64 sprites). `find_wide_addrs.py` on
    its own new game (its gSpriteCoordOffsetY sits before X: found apart), gMapGroups through the current map's header (16 code
    references), the controls lock the byte its ScriptContext_SetupScript sets. Exact headless: 440 of 440 map and 1124 of
    1124 battle frames, and warps into Hoenn (440 of 440 each). Far-off people aren't drawn yet.
90. Wishes of Tomorrow EXPAND (1.2.6, 2026-12-03): expansion 1.15.3 on the EX family (its camera pans at +12, like
    Generation 3 Evolved). `find_wide_addrs.py` on its own new game (from two steps up and left of the bedroom door: the
    first walk met a wall), gMapGroups through the current map's header, the controls lock the byte its
    ScriptContext_SetupScript sets (find_wide_objects.py's lock pair agrees; 0 on the field, 1 under a script). Exact
    headless: 440 of 440 map and 1078 of 1078 battle frames, and warps into five more of its towns and routes (440 of 440
    each; on one snowy route 166 of 167, a column the game redrew a frame late). Far-off people aren't drawn yet (its
    graphics table matched only two of three live objects).
91. Team Rocket Dragonsden EXPAND (1.5, 2026-12-03): an older pokeemerald-expansion built with agbcc on the EX family, with
    triple-layer metatiles over FireRed's 640-metatile primaries. `find_wide_addrs.py` on the Discord save; gMapGroups is
    its one code reference's (its group lists sit 2 bytes past a word, so the shape search missed them); the controls lock
    is ScriptContext2_Enable's byte. Exact headless: 440 of 440 map and 1131 of 1131 battle frames, and warps into five more
    of its towns, routes and seas (440 of 440 each; on one more, a door the warp left half open, which the game draws into
    the tilemap, differs). Far-off people aren't drawn yet (no sprite palette tag list found). The 2026 edition's 3.1
    (Spanish, expansion 1.14.4) has the same metatiles: its own RAM (`find_wide_addrs.py` on its save, its camera pans 4
    bytes before the camera offset), exact headless on 440 of 440 map and 1066 of 1066 battle frames and on warps into six
    more maps (440 of 440 each), field reads too. 3.0.9 isn't covered (no ROM here to check it on).
92. Ceruleum EXPAND (1.1.1, both builds, 2026-12-03): expansion 1.13.2 on the EX family, Wishes of Tomorrow's recipe (note
    90: camera pans at +12, gMapGroups through the current map's header, the controls lock the byte its
    ScriptContext_SetupScript sets). The other build has the same RAM and its gMapGroups 0x30 lower. Exact headless on both:
    440 of 440 map and 1131 of 1131 battle frames, and warps into six of its towns and routes (two on the other build; 440
    of 440 each). Far-off people aren't drawn yet.
93. Rhythm and Oops All Eevees! EXPAND (Rhythm 1.4.0 / 1.6.0, Oops All Eevees! 1.3.2, 2026-12-03): CFRU on FireRed rev 0,
    mapped through rev 0's literal pools like Azoth (note 86); both keep gMapGroups at rev 0's address (Rhythm with its own
    groups added). Exact headless on their own saves (1.6.0 boots 1.4.0's): 440 of 440 map frames each, 889 of 889 (Rhythm)
    and 1087 of 1087 (Oops All Eevees!) battle frames, and warps into four of each game's maps (440 of 440, or every frame
    checked). Field reads too. Far-off people aren't drawn yet (their graphics lookups not mapped). Rhythm 1.7.1
    (2026-12-18) keeps 1.6.0's row with its own CRC: on 1.4.0's save, 440 of 440 map and 889 of 889 battle frames exact, and
    warps into four of its maps (Route 3, Kindle Road, Route 10, a forest of tall grass: 440 of 440 each).
94. RecordKeepers EXPAND (1.2.1, 2026-12-03): a newer expansion on the EX family with triple-layer metatiles, its camera pans
    4 bytes before the camera offset (`PAN_OFF` -4, like Team Rocket Edition 2026); otherwise Wishes of Tomorrow's recipe
    (note 90) on its own new game. Exact headless: 440 of 440 map and 1324 of 1324 battle frames, and warps into five more
    maps (440 of 440 each). Field reads too. Far-off people aren't drawn yet.
95. Brown and Shin Pokémon Red / Blue EXPAND (Brown 6.1.2 / 6.0.1, Shin 1.25.0, 2026-12-03): Red's Game Boy row
    (`pk_wide_gb.c`), as all three keep Red's RAM. Brown loads its map headers from Red's tables at Red's addresses; Shin's
    MapHeaderPointers is a byte lower (0x01AD), its banks table at Red's (the code that loads them matched to Red's, the
    table by its contents). Exact headless (`widecheck` on the walk): Brown from both its saves (a town), Shin Red and Blue
    in the player's house and outdoors in Pallet Town (440 of 440 frames each).
96. Dreamstone Mysteries EXPAND (2026-12-03): expansion 1.11.2 on the EX family by Wishes of Tomorrow's recipe (note 90),
    its camera pans 4 bytes before the camera offset (`PAN_OFF` -4). Its player always runs, so `find_wide_addrs.py` now
    takes a step of two tiles (turned right first: a short press only turns the player). Exact headless: 440 of 440 map and
    1093 of 1093 battle frames, and warps into five maps across its groups (440 of 440 each). Field reads too (note 22's
    lock). Far-off people aren't drawn yet.
97. WILD ENCOUNTERS on this batch's EXPAND games (2026-12-03): the app rolls the switch `WildEncounters.find` finds through
    the field read, which these games have since their EXPAND rows, so each was paced headless in its own grass (a warp
    onto it, 60 paces up and down or left and right): NORMAL met a battle within a few paces, OFF none in 60, on Ceruleum
    (0x0203D388, both builds), Modern Emerald (0x02021867), RecordKeepers (0x0202FBE4), Team Rocket Dragonsden 1.5
    (0x02039BE0) and 2026 3.1 (0x0203E9F4; 3.0.9 not here to check), Generation 3 Evolved 1.0.17 / 1.0.22 / 1.0.26
    (0x0203954C / 0x020395B4 / 0x020395A0), Pisces (0x0203A080), and FireRed's 0x020386DC on the CFRU hacks Rhythm (1.4.0;
    1.6.0 keeps the code and RAM; 1.7.1 paced on its Route 3 on 2026-12-18: NORMAL met a battle within 12 paces, OFF none in
    60), Oops All Eevees! and Super Dark Worship. Azoth finds FireRed's too, but no encounter came
    headless where its wild tables have land (a cave, two of its fields), on or off, so it's unproven. Heart and Soul Legends,
    Platinum Emerald and FireRed & LeafGreen+ have no switch found.
98. Hasep (a Heart and Soul fork, `Hasep.kt`): every address comes from the table its ROM carries (from 2.0.6.PLUS.11 on;
    PLUS.10 and older have none), so each Hasep release reads without a new app. Checked headless on Hasep builds
    (mgba_dump, the app's own calls at the table's addresses): the party, bag, map and battle (HasepTest); PC anywhere (the
    storage menu over the bedroom, SEE YA!, the controls free); FLY (IsFieldMoveUnlocked_Fly 1 with the badges,
    SetUpFieldMove_Fly 0 indoors and 1 outdoors, the heal-location warp to Cherrygrove, the controls free on landing);
    FLASH (Dark Cave unlit: SetUpFieldMove_Flash 1 with gPostMenuFieldCallback = FieldCallback_Flash, the light opened,
    FLAG_SYS_USE_FLASH set); EXPAND (Heart and Soul's row with the table's addresses, `hasepWideRow`, through
    pk_wide_add_derived: the bedroom 59 of 60 frames' centre exact, Cherrygrove 203 of 204, the first frame after a loaded
    state aside). Field reads and Bike / surf: its gPlayerAvatar sits 0x30 before gObjectEvents (`playerAvatar`'s third
    place; Heart and Soul 2.0.6's build keeps it there too), `fieldinfo` read avatar / bike 0 / 0 before and 1 / 1 after
    with GetOnOffBike. Field items: the Repels only (SoulGold's way, `bagActions` false: expansion's ids 114..116 and Lure
    bit from the table, the steps at gItemsInfo +0x1D; the calls `useFieldItem` makes, run headless, gave 100 steps, the
    bag back to none, 99 after a step; HasepRepelTest). SHINY ODDS and the FOE TEAM: gEnemyParty / gBattlerPartyIndexes /
    gBattleStruct and SHINY_ODDS (8: what the game draws; Hasep's challenge option changes a new Pokemon's odds, not
    that) from the table, BoxPokemon's forced-shiny bit at +0x1F; a setwildbattle PIKACHU rewritten by `ShinyOdds.Roller`
    (HasepShinyTest) read shiny by the game's own GetMonData(MON_DATA_IS_SHINY) and drawn shiny in battle, the same foe
    unpatched neither; Falkner's PIDGEY / NOCTOWL as the FOE TEAM (HasepFoeTeamTest).
    FREE FLIGHT, the scenic FLY and FLY ON (2.0.6.PLUS.12 on: the table's flight names, `hasepFlight`), headless on a new game
    built from Hasep's source (mgba_dump's `flighton` with the words `hasepFlight` computed from that ROM, which also matched
    every function's code): off from New Bark Town into Route 27 and down on land, the controls free; the balloon the same;
    the scenic route ScenicFly worked out over its 106 map groups (111 steps) flown to Cherrygrove, landing on its heal
    location (0.1 at 47,8) in front of the Pokemon Center. Not tried on a device yet.
99. Royal Sapphire v1.7 (`NATIVE_ROYAL_SAPPHIRE`, 2026-12-05): retail Sapphire rev 1 edited in place and padded out to
    32 MB, so it is found by its SHA-1 over the 16 MB retail limit (`TelemetrySampler.rubySapphireHackConfig`, in detect()'s
    `OTHER_RETAIL_CODES` branch) and reads on Sapphire's config with its own names laid over it (`hackTextRoyalSapphire`:
    4 species, 17 re-typed, 56 moves, 1 item, 17 places, and every move's stats for the move advice). One table moved,
    gWildMonHeaders, to 0x0859E840 (`GUIDE_TABLES_ROYAL_SAPPHIRE`): all ten literal-pool sites that load it point there,
    it keeps retail's 20-byte shape and holds 109 headers to retail's 97 (the towns and a few indoor maps gained grass),
    which is what GUIDE > HERE, the HUD's WILD and the DEX's AREA read. Everything else is retail's code at retail's
    addresses, each feature still gated on its own CRCs: the bag, PC anywhere, FLY, the TM screen and FLASH all match
    AXPE rev 1's tables (`RoyalSapphireDecodeTest`), the PC with retail's whole menu (`Pc.kt`'s `PC_MENU_HACKS`: its ROM loads
    nothing in `PcMenuScript.RAM` that retail doesn't, opened headless to SAM's PC's ITEM STORAGE and back to a free field), and the TM / FLASH candidate lists now offer retail Ruby / Sapphire's
    table to a hack with its own text (`tmCandidatesFor` / `flashCandidatesFor`'s rebuild branch returned nothing for an
    AXVE / AXPE header before). Flown and lit headless on the user's save: Slateport City to Rustboro City by heal
    location (the landing outside its POKeMON CENTER, controls free), and FLASH in the one map its headers mark dark
    (SetUpFieldMove_Flash 1, the post-menu callback the record's FieldCallback_Flash, the lit flag set after it, the cave's
    circle wider). EXPAND and the field reads borrow retail Sapphire rev 1's WIDE row through `retailTablesCrc`
    (`wideon 22 bafedae5`): a Slateport walk came out 1677/1723 exact, the 46 misses one door-opening animation that is a
    known leftover for retail too, a battle 900/900 and standing still 600/600. FREE FLIGHT and the scenic FLY
    (`FLIGHT_ROYAL_SAPPHIRE`): flown headless on the user's save, free flight and scenic routes from Slateport to Mauville,
    Fortree, Lilycove and Pacifidlog, each landing on its town's spot. QUICK HATCH (`QuickHatch.kt`'s `QUICK_HATCH_HACKS`, with
    retail Ruby / Sapphire's 0x30B6): an Egg made headless hatched on the next step, the game's own scene. WILD PIN by its own moved table (note 63). No item icons (neither has retail Ruby / Sapphire's bag), but the HUD's ball counts and LAST BALL draw each kind from the battle's ball sprites (`Gen3BallArt`: gBallSpriteSheets' 12 sheets and gBallSpritePalettes found by their tag 55000+ shape, frame 0 into rom-art `balls3/<item>.png`; 0x20A8D4 in Sapphire rev 1 and Royal Sapphire). Left off: PLAYER LOOK (its hero graphics aren't
    checked in this build). Its area-map row was scanned into `gamedata/gen3/area_maps.toml` by hand rather than
    by a full `gen_area_maps.py --scan` rerun: only three ROMs sit on the machine it was mapped on, and that rerun rewrites
    the whole file.
100. Heart and Soul v2.0.6's quality-of-life helpers (2026-12-06), each played headless on the player's Goldenrod save. NO HMS
    NEEDED: its checkfieldmove asks MonKnowsMove first and, only with the HM in the bag, who could learn it; `HmFree.locateNewer`
    now also takes a command with tests of several routines, making the earliest test of the one also asked about Surf pass,
    and checkpartymove's own test the same way (`HmFree.Newer.more`; the badge check kept). Cut and Surf run through its
    script runner and PartyHasMonWithSurf called, without and with the three writes. LEVEL CAP: its gcc getexp has a cap of
    its own behind its challenge option (`tx_Challenges_LevelCap`); `LevelCap.findChallengeCap` makes that test a `nop` and
    the GetCurrentLevelCap call `movs r0, #cap` (getexp only). A Lv 27 two EXP short of Lv 28 beat a Lv 5 wild foe: 17286 EXP
    and Lv 28 uncapped, exactly Lv 28's 17242 capped at 28, nothing capped at 27. QUICK HATCH: its daycare's step counter is a
    u32 at SaveBlock1 + 0x386C that hatches past 255 (`FieldItemFns.daycareCounterU32`); an Egg hatched on the next step with
    the game's scene and nickname screen. SHINY ODDS / SHINY ALERT: SHINY_ODDS 8 XOR the box's shinyModifier (+0x1F's 0x40),
    by its hash like every other hack (`ShinyOdds.HACK_SHINY_BELOW`; `HNS_PARTY_MON` carries the bit), never on its config,
    which game kits and BEST EFFORT matches copy (QUICK HATCH asks `activeUnmarkedNativeConfig` for its identity); passed
    `scripts/verify_shiny.py --only HEART_AND_SOUL` (the foe rewritten, drawn shiny, the plain one not). FIELD POISON: gcc's
    UpdatePoisonStepCounter (`QuietPatches.poisonNewer`); a poisoned party walking a dozen steps lost 3 HP each
    without the write, none with it. LOW HP BEEP was found
    already. FREE FLIGHT needed no change: its record was right, flown and landed headless; TAKE OFF follows FLY's rule there,
    the fifth badge.
101. Modern Emerald v3.6's field helpers (2026-12-08): its tag's build (`Release3.6`, Debian's arm-none-eabi-gcc 12 in a
    container) is the map, the release's RAM equal to the build's, its functions found in the release by their bytes (calls
    and literals masked) or beside their neighbours, each pinned by a CRC. USE / GIVE / TAKE (`FIELD_ITEMS_MODERN_EMERALD`):
    its GetMonData is GetMonData3 and its MON_DATA ids are one higher than retail's (`monFieldShift`); a Potion on a
    5 HP Pokemon healed it to 19 and a second said no effect, a Repel was given and Leftovers taken, an in-game save and a
    reboot kept every change. PC anywhere: special 63 from the field, the menu then the boxes, out with the controls free.
    FLY: the visited flag, GetMapsecType and SetUpFieldMove_Fly as the party menu asks, then the heal warp; landed outside
    Oldale's Pokemon Center. FREE FLIGHT and the scenic FLY (`FLIGHT_MODERN_EMERALD`): expansion's ObjectEvent (spriteId
    +0x23), the bird's template through gFieldEffectObjectTemplatePointers, its palette by LoadObjectEventPalette (it loads
    object palettes on the fly), its following Pokemon removed at take off and brought back once down. Flown over Oldale and
    Route 103, landed on the ground and on its pond on the surf blob (MUS_SURF is 337 there), taken off again from the water.
    Bike / surf: gPlayerAvatar's flags through the EX family's field read, no change: GetOnOffBike called twice read riding
    then not, and a landing on Route 103's pond read surfing. REUSABLE TMS (2026-12-09): its TMs are reusable unless the
    save's FINITE TMS flag (0x71) is set, Task_LearnedMove's `if (item < ITEM_HM01 && FlagGet(FLAG_FINITE_TMS))` then
    removing it; `ReusableTms.findFlagGated` finds that shape (gcc's: the HM bound, FlagGet, `cmp r0, #1; bne`, the
    RemoveBagItem call) and turns the `bne` into a `b`. Headless with the flag set: TM09 used up without the patch, kept
    at x1 with it after teaching the move.
    FIELD POISON (2026-12-09): `QuietPatches.poisonNewer`'s call-in-place shape, 0x08106506. LEVEL CAP: its own
    GetCurrentPartyLevelCap (0x0820D684) answers the cap (`LevelCap.findPartyLevelCap`); a Lv 5 TREECKO beat a Lv 2 wild
    foe and gained 15 EXP without it, and no EXP line at all with the cap at 5. WILD PIN: vanilla's 20-byte headers, the
    one its ENCOUNTERS var picks (`wildSetOf`): Route 101 on NEW (header 1), its land slots all EEVEE Lv 3 (its 1% slot);
    the same walk met a Lv 2 POOCHYENA without the block and the EEVEE with it. CARD: retail's card code over its own
    save (`TRAINER_CARD_MODERN_EMERALD`: flags, vars and stats past its bigger bag, a 432-number Pokedex, its Hoenn dex of
    215 all counted by the star), offsets by `offsetof` with the release's `-mabi=apcs-gnu`, its own mixed-case
    words and 7 money digits (`CardStyle.MODERN_EMERALD`); the Modern-preset save's card (IDNo.49849, 3000, Pokedex 5,
    eight badges) drawn like the game's own headless screenshots, front and back, pixel for pixel (`TrainerCardTest`).
    SHINY ODDS / SHINY ALERT and the shiny marks: its shiny check follows the save's SHINY CHANCE (SaveBlock1 + 0x3DA4,
    bits 4-7: shiny below 8 << chance, 1 in 8192 to 1 in 512), read each sample (`ModernEmerald.Settings.shinyBelow`, the
    Poller marking its config again when it moves). scripts/verify_shiny.py with probes on the Modern-preset save, at
    chance 0 and 2: the foe made shiny drawn shiny both times, and the game drew the probes shiny below 8 and below 32.
    TMs from the bag and FLASH (2026-12-09, `TM_MODERN_EMERALD` / `FLASH_MODERN_EMERALD`): mapped from the build like the
    bag's, ItemUseCB_TMHM by its first 16 bytes, CB2_InitPartyMenu as the one InitPartyMenu's pool names, SetUpFieldMove_Flash
    and its two callbacks from FieldCallback_Flash's place and the function's own pool; retail's badge (FLAG_BADGE02_GET) and
    lit flag (0x888). scripts/verify_tm_flash.py on the Modern-preset save: HM05 taught to TREECKO through the game's own
    TM screen (it knew FLASH after, the field back), then FLASH in a dark cave (the cut-in, the cave lit, the controls free).
102. Journey v1.0.3 (`NATIVE_JOURNEY`, `GameKind.JOURNEY`, 2026-12-09): pokeemerald-expansion 1.17.2's FireRed build (32 MB,
    BPRE rev 0), its names read from the ROM like Crestfall's (`JOURNEY_ROM_TEXT`: its GF ROM header's species, moves and
    items, gRegionMapEntries' places). RAM from its own code (`EngineSites`) and checked on a new game played headless
    (retail FireRed's save reads as erased): party, money, place, then a wild battle on Route 1 (its wild Pokemon walk the
    grass, so no scripted battle): the action, move, bag and party handlers read live, a written action cell + A opened the
    bag and the party, RIGHT moved the move cursor, and the POKéMON switch (FireRed's list) sent party slot 1 in. Its bag is
    one 180-slot list the game splits into pockets on screen by item, so the BAG tab shows it as one list. Not mapped yet:
    gBattleStruct (no NEXT pill), EXPAND, field items, FLY, DEX and GUIDE (the field reads and PC below).
    v1.0.4 (`NATIVE_JOURNEY_V1_0_4`, `JOURNEY_V1_0_4_ROM_TEXT`, 2026-12-13): 1.0.3 rebuilt, every RAM and ROM address moved,
    its tables entry for entry 1.0.3's. 1.0.3's save loads in it; the same checks on a wild Togepi walked into on Route 1
    (cursors, the four handlers, a written move cell + A spending that move's PP, the switch sending Hoppip in).
    Field reads, PC anywhere (2026-12-18, both builds): WIDE's rows (`gen_wide_tables.py`, `pending`, so in
    `PK_FIELD_ONLY_ROMS`: the field reads use them, EXPAND doesn't) from find_wide_addrs.py on its own save (64 sprites, EX);
    the controls lock is the byte its ScriptContext_SetupScript and START menu set (1.0.3 0x03000C1B, 1.0.4 0x03002008), and
    gPlayerAvatar sits apart from gObjectEvents (0x02024900 / 0x02004928, the EWRAM word its code loads most that holds the
    player's flags: `F.avatarAlt` by CRC; 1.0.3's +0x240 is a palette buffer that read as a bike in the START menu). Checked
    headless with mgba_dump's `fieldinfo` on both: free field, START menu (locked, text), B back, a scripted wild battle
    (battle), the avatar's DASH bit while B is held; RUN INDOORS sets gMapHeader +0x1A bit 2 in a Pallet Town house, map 38.0 (1.17's
    header), though Journey lets the player run indoors by itself. PC: special 62 (1.0.3 0x0834DA88, 1.0.4 0x082EA798,
    `special`'s pool word through gScriptCmdTable), its lock byte as `fieldLockFlag`: the storage menu opened over Route 1,
    BOXES showed, B closed it and the player walked again, on both builds (`PcSetupScriptTest.journeysPcIsEachBuildsOwn`).
    EXPAND stays off: battles come out exact (verify_wide.py: 1008 / 815 frames) but no map frame does. Journey draws
    metatiles through code of its own (0x09F7C4E8 in 1.0.3, from DrawMetatileAt): a per-map table swaps a metatile's tile
    entries for tiles it loads past the tilesets (0x3B0 and up: the autumn trees' colours by place), some by the cell's
    coordinates and some animated, and the rebuild also left the field's sprites out. Its layouts carry a third kind
    (`LAYOUT_VERSIONED` 3, pk_wide.c: 2 = the engine's u16 attributes and 2x2 border over FireRed's 640-metatile primary
    tilesets), kept for when that drawing is mapped. WILD ENCOUNTERS: `WildEncounters.find` matches none of its shapes,
    and its wild Pokemon walk the grass and start a battle when they meet the player. No field items, FLY, DEX or GUIDE.
103. Blaze Black / Volt White v3.1 (`BlazeBlack`, 2026-12-10): Drayano's xdelta patches over US / Europe Black and White, a
    Clean build (wild Pokemon, trainers, evolutions, items) and a Full one (also the species' stats and types, learnsets,
    46 moves). Retail's header (IRBO / IRAO rev 0) but for its maker code ("KX" at 0x10, `BlazeBlack.SIG`), every overlay
    and the ARM7 retail's, the ARM9 changed elsewhere than any helper's code (`gen_ds_retail_code.py --hack`: EXP, CALLS,
    BAG, EVO and HM all retail on both games). The player's retail Black save loads in all four builds; headless on it: the
    field (the Gear Station, `blaze_black`, `volt_white`), PC anywhere (the PC's own boot line), FLY's check (indoors: not
    here, as the game says), EXPAND's `widecheck` the same numbers as retail Black's on that map, and a Battle Subway
    battle at its command menu (`blaze_black_trainer`). Their species' types, moves and the zones' wild rates are read from
    the cart (`NdsArt.readBlazeBlack`); the machines, chart and icons are retail's. The bag's USE stays the game's own
    (a Gen 5 hack's items aren't checked), SHINY ODDS is off for them, and there's no GUIDE (their own wild Pokemon and
    trainers). Not tried: a flight outdoors and WILD ENCOUNTERS in grass (their code is retail's).
104. Light Platinum+ (`NATIVE_LIGHT_PLATINUM`, 2026-12-10): WesleyFG's Light Platinum with its "+" patch, an IPS over retail
    Ruby rev 0, edited in place at retail's 16 MB under retail's own header (AXVE rev 0), so it is found by its SHA-1 in detect()'s
    `OTHER_RETAIL_CODES` branch (`rubySapphireHackConfig`, now asked whatever the size) and reads on Ruby rev 0's config
    (`port_axve0`). Its own text over Ruby's ids (`hackTextLightPlatinum`, `gen_light_platinum_tables.py`): every species slot
    renamed in mixed case, 137 re-typed, its moves repointed and grown to 511, its items and places; its own region map (Zhery
    and Lauren on one screen: RomArt's `LPT_REGION_*`, its boxes and cursor grid in `MapSecDataLightPlatinum.kt`). gWildMonHeaders
    moved to 0x08ACED20 (`GUIDE_TABLES_LIGHT_PLATINUM`, HERE only: its own guide id, Ruby's pages are Hoenn's). No save of its own:
    retail Ruby rev 1's save loads in it on retail's layout (`light_platinum`, on one of its own maps). Headless on it: a scripted
    wild battle (`light_platinum_battle`), a written move cell + A spending that move's PP, POKéMON / DOWN / A / SHIFT sending slot 1
    in (the R / S switch gate names the config, `BattleInputController`), and EXPAND on retail Ruby rev 0's WIDE row through
    `retailTablesCrc` (every ROM table the row names is still at rev 0's address): a town walk 757 / 758 exact (the first frame
    after `wideon`), a battle 807 / 807. The bag's USE, PC anywhere, FLY, the TM screen and FLASH are gated on rev 0's code
    CRCs, which all match (`LightPlatinumDecodeTest`); FLY and FLASH weren't tried in the game. The save editor turns its
    saves away (`Gen3SaveReader.NOT_RETAIL_SAVES`): its species aren't Ruby's, so they mustn't trade as Ruby's. Left off:
    PLAYER LOOK, FREE FLIGHT, QUICK HATCH, the WILD PIN, an AREA map row and NEXT BOSS (its gyms aren't traced).
105. Homestead v1.0.1 (`NATIVE_HOMESTEAD`, `GameKind.HOMESTEAD`, 2026-12-13): pokeemerald-expansion 1.16.3 (32 MB BPEE), on
    Crestfall's path: its names read from the ROM (`HOMESTEAD_ROM_TEXT`: its GF ROM header's species, moves and items,
    gRegionMapEntries' 210 places), every RAM global from its own code (`EngineSites`), the save key, bag and money as
    `ExpansionAuto` settles them. Checked on a new game played headless and saved in game in the player's bedroom (the party
    it starts with: Pichu, Azurill, Tyrogue, Buneary), the `homestead_party` dump and a scripted wild battle (its
    ScriptContext_SetupScript, 0x081F2BC4, found by Generation 3 Evolved's code). The party, bag, place and battle information;
    the battle commands are the game's own controls (its cursors and handlers aren't checked yet). Before this it was read with
    no config by `ExpansionAuto` (PARTIALLY SUPPORTED).
106. Black 2 251 Edition v2.1 (`Black2Edition251`, 2026-12-13): US / Europe Black 2 with 8 data files edited (the wild
    encounters, trainers, evolutions, held items and a little text); its ARM9, ARM7 and every overlay are retail's byte for
    byte, so it runs as Black 2 with every Black 2 helper (EXPAND, the bag, FLY, PC, WILD ENCOUNTERS, SHINY ODDS on retail's
    code). Told apart by its header's moved overlay table offset (0x776A4) and its wild encounter archive's CRC32; WILD
    ENCOUNTERS puts back its own rates (two zones changed theirs) from the cart (`NdsArt.read251`). No GUIDE: its wild
    Pokémon and trainers are its own. Checked on the player's retail Black 2 save booted in it headless (`black2_251`,
    Humilau City) and a wild battle on Route 1 (`black2_251_wild`, whose encounters it left as retail's).
107. Platinum Redux v4.0 (`RenegadePlatinum`'s `REDUX_*`, 2026-12-13): its standard, HC and TC6 builds, xdelta patches over US
    Platinum rev 0 made on a dump with bytes 0x200-0x3FFF zeroed (a No-Intro dump fails the first window's checksum, so the
    app's PATCH A ROM refuses it; built here from a zeroed copy). Its data files rewrite 219 species' types, 358 moves, its
    machines, trainers and wild Pokémon; its type chart stays in retail's format and place in battle overlay 16 (13 matchups
    of its own; TC6 Gen 6's without Fairy; HC every immunity a resistance). No Fairy type. Its ARM9 keeps retail's layout,
    so it's read on Renegade Platinum's path (types, moves, chart, machines, icon palettes and wild rates from the cart, no
    GUIDE), told apart by its machine table's first word (TM01 and TM02 its own). Checked headless on Platinum's save, which
    loads in it, with two Pokémon given by the game's own GivePokemon (`platinum_redux`) and a wild FEAROW, Electric / Flying
    in the battle (`platinum_redux_battle`); PC anywhere opened the storage system and FLY's job flew to Twinleaf Town.
    EXPAND, bike / surf and WILD ENCOUNTERS run retail's code, untried. EXP SHARE, NO HMS NEEDED, TRADE EVOS and the bag's
    USE stay off: they need the hack's code proven against retail's (`DsRetailCode`), which has no rev 0 Platinum cart yet,
    as for the Following builds. Battle buttons weren't tried. The save editor reads only rev 1 Platinum, so not this.
108. The DS code helpers on every DS core (2026-12-13): EXP SHARE, LEVEL CAP, ALWAYS CATCH, LOW HP BEEP, FIELD POISON, EASY
    FISHING, NO HMS NEEDED, INSTANT TEXT and REUSABLE TMS were melonDS only (each patches the game's code, and a recompiler
    keeps running its old copy unless told). Their ticks are one call now (`pk_nds_helpers_tick` in `pk_nds_field.cpp`, a
    `PkNdsHelpers` per core), run after every frame by all three glues with a write16 that drops the recompiler's copy:
    melonDS's and BananaDS's `JIT.CheckAndInvalidate` (main RAM, ITCM), DSperate's `ds::mem::store_code` (its JIT's
    `code_write_hook`, a plain write without the JIT). NO HMS NEEDED's hooks go in through `pk_nds_call_hm_free` over each core's
    memory (`PkNdsCallMemory`; the bag's HMs handed to BananaDS too, `pk_ndsb_set_hm_owned`); INSTANT TEXT / REUSABLE TMS through
    `pk_ndsd_code_write` / `pk_ndsb_code_write` (main RAM, or the ITCM from 0x01FFD000 as on melonDS). Played headless on DSperate
    with dsp_dump (x86_64, interpreter: its recompiler's invalidation can't be run there) over Platinum (USA, rev 1): ALWAYS CATCH
    (a POKé BALL at a Lv 70 MEWTWO from a script: broke free off, caught on), LOW HP BEEP's compare (0x0223D02A 2801 / 28FF / back)
    in that battle, FIELD POISON's (0x021D2BBC) and NO HMS NEEDED's hooks (0x020549A0 / 0x0204D2D8 to `bx pc`, the helper at
    0x01FFFC00, back) on the field, a code write into the ITCM read back; and Black: EASY FISHING's `bls` (0x021AA1E6 D902 / E002 /
    back) on the field (no Black battle state was at hand, so LOW HP BEEP's Gen 5 compare wasn't run there). melonDS unchanged
    (nds_dump: the same MEWTWO broke free off, caught on). BananaDS builds into the APK; not run (no headless tool, no device
    tried). TRADE EVOS stayed melonDS only then: it runs the game's own routines through `pk_nds_call`'s job caller, as PC / FLY / the
    bag's USE do.
    The job caller on DSperate (2026-12-23; `pk_ndsd_action`, not BananaDS): PC, FLY, the bag on a Pokémon and TRADE EVOS. Played
    headless on an arm64 handheld with the recompiler on (dsp_dump built with the NDK, its `action`): Platinum (USA, rev 1) opened
    the PC, flew to Jubilife's Pokémon Center and walked free after, answered the bag's CHECK / GIVE / TAKE (none in the bag) and
    evolved a lead made a KADABRA; Boundless Black 2's Definitive Edition opened the PC, flew to Aspertia, gave a POTION and took
    it back and evolved the same way, its ITCM window the cart's byte for byte after each. A state saved with a job armed, and one
    loaded over a job, both came back with the field free and no job run. HeartGold / SoulSilver and Black / White weren't
    tried there: they run the same shared job code.
109. TMs from the bag on the DS games (`DsTm.kt`, 2026-12-14; retail Platinum USA rev 1, HeartGold / SoulSilver USA, Black / White
    and Black 2 / White 2 USA/Europe): the game's TM path runs in its party menu's overlay, which the field can't call, so `USE` on a
    TM or HM writes the move into the Pokémon's record in main RAM (block B's move, the cart's PP, its PP Ups cleared), the record
    written only while the game isn't reading it, on every DS core. The
    pick is the bag's own (`ItemPartyPicker`: who can learn it from the cart's machine bits, a full moveset forgets one, never an
    HM's); free field only. Platinum / HeartGold / SoulSilver use a TM up (its pocket slot emptied and the pocket closed up, as the
    game does), Black / White and their sequels keep it; an HM is never used up. Checked headless (nds_dump) on the player's
    HeartGold (TM19 over a full moveset's fourth move, the TM gone) and Black (TM82 over the third, the TM kept), each saved in game and
    read back after a reboot, and on Platinum, SoulSilver, White, Black 2 and White 2 the write left running and read back,
    the game's party screen drawing the records. Only on melonDS so far: DSperate and BananaDS take the same RAM writes, untried. With REUSABLE
    TMS on (Platinum, HeartGold / SoulSilver) the TM stays in the bag. The friendship and mood the game adds for a TM aren't added. Black /
    White's move gets at most the PP the one it replaces had left. The party and move order, the POKéMON CENTER and these TMs are
    offered where `DsCartFeatures.bag` says the cart's code is one the bag was proved on (a Gen 4 hack whose code is retail's
    too; of the Gen 5 hacks Boundless Black 2's four builds with the bag, note 71, its added machines too).
110. WILD PIN on the Game Boy (`GbWildPin.kt`, 2026-12-14): GRASS / CAVE and SURFING only. Gen 1 keeps the map's slots in WRAM
    (LoadWildData's copy in wGrassMons / wWaterMons, 10 {level, species} after each rate), so the pin is written there each free
    frame on the map out of battle (the map's own read from the cart's wild data), and put back when it ends. A state, a REWIND
    entry or an in-game save made while pinned holds the pin's slots: `GbWildPin.heal` puts the cart's back within 8 frames of
    the game running without that pin.
    Gen 2 reads the map's record in ROM at each encounter (ChooseWildEncounter), so its slots (all three times of day) go in as a
    game-option patch, each write checked against the file's bytes; the records are found by the tables' shape (Johto's and
    Kanto's grass runs, each region's water right after), not by address. Each slot keeps the level of one of the species' own
    slots there, in turn. It ends on the frame wIsInBattle / wBattleMode turns 1 (a trainer's 2 keeps it), on another map or on
    UNPIN; achievements idle meanwhile. Not the rods (Gen 1's first two aren't the map's; Gen 2's go through shared fish groups
    with time-of-day tables), headbutt or rock smash; a swarm on the map keeps its swarm. Played headless: Red's Route 1 slots in
    WRAM with the rate at 255 met PIDGEY / RATTATA without, PIDGEY 8 of 8 (Lv 2-5) with; Crystal's and Gold's ChooseWildEncounter
    called on Route 29 (wMapGroup / wMapNumber poked) gave the usual mix without, the pinned HOPPIP (Crystal) / SENTRET (Gold)
    16 of 16 with. The other languages (◐) take the same code through their own [GbField] / Gen 2 configs, not tried; Gold and Silver
    outside English have no GUIDE, so no row to pin from. The Gen II Graphics
    carts keep retail's wild data byte for byte (`GbWildPinTest`), so the pin works there too, not played. Android
    only so far (the iOS host has no Game Boy pin, so no PIN shows there), not the Linux / 3DS hosts.
111. QUICK HATCH on Gold / Silver / Crystal (2026-12-15, `GbField.CrystalEngine.hatchSoon`, `STEP_COUNT` on each config): the
    Egg's remaining cycles are its party struct's happiness byte (+0x1B), which DoEggStep takes one from for every Egg in party order
    each time CountStep's wStepCount reaches 0x80, stopping at the first that reaches 0 (PLAYEREVENT_HATCH, then HatchEggs hatches every
    Egg at 0 with the game's own scene). HATCH writes the Egg's byte to 1 and wStepCount to 0x7F (Crystal D:DC73, Gold / Silver D:D9BD),
    both read back, on the free field only; an Egg ahead in the party at 1 or less is EGG_AHEAD, as on the GBA, and the record is found
    again by its key (MOVED). Offered only where CountStep's `inc [wStepCount]` and its `cp $80` are found in the cart
    (`hatchMatches`: every Crystal and Gold / Silver build, not Crystal Legacy). Checked headless on English Gold, Silver and Crystal
    with the collected saves (`GbQuickHatchLiveTest`, opt-in `POKEDAISY_GB_LIVE=1`): an Egg put in the party's last place didn't hatch
    over three steps unasked, refused EGG_AHEAD / MOVED / NOT_EGG, then hatched on the next step after HATCH with the game's scene
    (the cycles byte back at 120, HatchEggs' value). The German, French, Italian and Spanish carts share the English RAM and pass by the
    code scan; not played.
112. The bag's GIVE / TAKE on Gold / Silver / Crystal (2026-12-15, `Gen2ItemCalls.give` / `take` in `Gen2ItemUse.kt`, `GbField.CrystalEngine`):
    the party menu's rules (engine/pokemon/mon_menu.asm): an Egg holds nothing, key items and TMs / HMs aren't held, a Pokemon
    holding mail keeps it (HOLDS_MAIL, as "Please remove the MAIL"). The item leaves the bag through the game's own TossItem and the
    old one comes back through its ReceiveItem (TossItem + 0x13 in every build, its first bytes checked: `giveMatches`), both called
    from the overworld loop on the free field like the bag's USE; when the old one doesn't fit, the new one is received back and
    nothing changes (BAG_FULL, as ItemStorageFullText). The party struct's item byte (+1) is written last and read back, else the
    bag is put back. Checked headless on English Gold, Silver and Crystal with the collected saves (`GbGiveTakeLiveTest`, opt-in
    `POKEDAISY_GB_LIVE=1`): an item onto an empty hand, a ball over it (the first back in the bag), TAKE, a full ITEMS pocket
    refused both ways with nothing changed, mail and an Egg refused. The German, French, Italian and Spanish carts pass by the code
    checks (`codeMatches` and `giveMatches`); not played.
113. The Game Boy POKéMON CENTER, the QUICK MENU's items and AUTO REFILL (2026-12-14, `GbCenter.kt`, `GbBagUse.center` /
    `repels` / `repelStepsAddr` / `topUpRepel`, `GbField.centerHeal` / `centerForget` / `refillRepel`), on every cart notes 62 / 64 / 65
    give bag USE, on the free field only (`pcFree`). HEAL THE PARTY writes each record as the nurse's HealParty / HealPartyMon would:
    HP to the max HP, status 0, each move's PP to its max (the cart's base PP + min(base / 5, 7) per PP Up, the PP Up bits kept), an
    EGG skipped; every record is worked out before any is written, then read back. FORGET A MOVE follows Gold / Silver / Crystal's
    Move Deleter (no EGG, not the only move; the moves after it move up with their PP); Red / Blue / Yellow have no deleter, so their
    LearnMove rule (IsMoveHM: an HM's move never goes) is kept, and in both the GBA's last-SURF rule, both off with NO HMS NEEDED. No
    RELEARN or NICKNAME: Gen 2's Name Rater and both generations' naming screen run in scripts of their own. The QUICK MENU's REPEL,
    BIKE and ROD go through the bag USE (`REPEL_KINDS`, `KeyItems.BIKES` / `RODS` by generation; the activity's `gbKeyItemsWork`),
    HEAL through the CENTER; BIKE stays BIKE while riding (no riding read on the Game Boy). AUTO REFILL tops up wRepelRemainingSteps
    (Gen 1) / wRepelEffect (Gen 2) at 1..20 steps left: one spray out through the game's own RemoveItemFromInventory / TossItem, then its
    steps added (capped at 255); the Poller reads those steps into the snapshot (`gbRepelSteps`), so the HUD's steps and the quick
    menu's "still working" show there too. Checked headless (`GbCenterLiveTest`, opt-in `POKEDAISY_GB_LIVE=1`) on English Red, Blue,
    Yellow, Gold, Silver and Crystal (rev 1) with collected saves; the other languages share the code and are not run.
114. Ambrosia v3.2.1 (2026-12-15, `GEN2_AMBROSIA`, `GbField.Ambrosia`, `GB_AMBROSIA_CRC` in `pk_wide_gb.c`): AndrewC101's pokecrystal fork.
    Its v3.2.1 tag doesn't build the release byte for byte, but bank 0, the WRAM and every table and routine used here are the
    release's at the tag's .sym addresses (checked byte for byte; only FollowerSpritePointers, 79:43E5, and TrainerGroups sit
    elsewhere). EXPAND is Crystal's rebuild with its addresses and one change: its LoadMetatiles has pokecrystal's 128-block wrap
    fixed (`gbBlocks256`), so every block id is used whole; exact on 1,500+ walking frames headless (the player's room, New Bark
    Town, the way to Route 29). Its 18 map objects are read as Crystal's 16 (the last two aren't drawn far off). FLY, PC and WILD
    ENCOUNTERS are Crystal's scripts at its addresses (`codeMatches`); PC and FLY run headless (Bill's PC menu, FLY to Viridian
    City). The battle POKéMON switch: its party menu is a 2 x 3 grid with no CANCEL row and no cursor tile (`Gen2Config.partyGrid`:
    DOWN / UP step two slots, RIGHT / LEFT one; told by its own first tiles) and its SWITCH / STATS / MOVES / CANCEL menu starts on
    row 10 (`switchMenuTop`, `switchMenuRows`); run through the app's controller against the running game (`AmbrosiaLiveControlsTest`,
    slots 3, 4 and 6). QUICK HATCH passes `hatchMatches`. Its TMs never run out (its TeachTMHM never calls ConsumeTM). From the game options:
    INSTANT TEXT, LOW HP BEEP, FIELD POISON, EXP SHARE (OFF / SPLIT / FULL EXP) and EASY FISHING are found in the cart; AUTO-RUN
    isn't (it has its own running shoes), nor LEVEL CAP (no NEXT BOSS), NO HMS NEEDED or ALWAYS CATCH. Not mapped: the bag's USE,
    GIVE / TAKE, the CENTER and AUTO REFILL (its items are renumbered: TM01 is item 0xC1, so Crystal's item lists don't fit),
    BOXES (not mapped yet), TRADE EVOS (it has no trade evolutions), GUIDE and the DEX's AREA (no guide world: its trainer
    tables sit elsewhere in the release than in the tag's build, so `gen_crystal_guide.py` would need a run of its own).
    v3.2.0 (2026-12-18, `GEN2_AMBROSIA_V3_2_0`, `GB_AMBROSIA_V3_2_0_CRC`): its tag builds the release byte for byte, and its
    .sym has every WRAM, HRAM, SRAM and bank 0 address of 3.2.1's, so the same reads, scripts and EXPAND row serve both; of the
    ROM tables only EvosAttacksPointers (10:4BA7), FollowerSpritePointers (79:43E7) and the type chart (0D:4CF3) sit elsewhere,
    every name / type / move / item / landmark table equal (`gen_gen2_tables.py ambrosia_v3_2_0 --base`), and it has two songs
    fewer (no HGSS Cerulean City / Mart themes). Checked headless on its own save (`ambrosia_v320*`, which loads in 3.2.1 too):
    EXPAND exact on 6,000+ walking frames (the room, the house, New Bark Town, Route 29), PC (Bill's PC menu) and FLY (to
    Viridian City) through the queued scripts, 240 grass steps with the cooldown held against a battle within 48 without, the
    POKEMON switch, FIGHT + a move and RUN through the app's controller (`AmbrosiaLiveControlsTest`), STEADY's park and a
    27.73 s loop on ROUTE 1.
    v3.2.2 (2026-12-20, `GEN2_AMBROSIA_V3_2_2`, `GB_AMBROSIA_V3_2_2_CRC`): no source to hand, so compared with 3.2.1's cart: every
    RAM address the shared code names is the same, and of what is read only the type chart (0D:4AB0), the move descriptions
    (0B:4F82) and bank 0's sound (PlayMusic 3C38, the park 2957) moved; names, types, moves, items, landmarks, maps, dex pages
    and item texts are 3.2.1's, and it has five songs more. 3.2.1's save loads in it. Checked headless: EXPAND exact on 1,835 of
    1,835 walking frames, the POKEMON switch, FIGHT + a move and RUN through the app's controller, the new songs' loops; PC and
    FLY (to Violet City) in the 3DS app's simulator.
    3.2.2's replaced release (2026-12-28, sha1 `e53be24c…`): the same tables, RAM and sound places, on the same config.
    The 3DS app and the desktop cores read all three since 2026-12-20 (`pd_gb_ambrosia`, `linux/gb_field.c`'s `CR_ADDRS_AMBROSIA`).
115. Generation 3 Evolved 1.1.6 (2026-12-15, `NATIVE_GEN3_EVOLVED_V1_1_6`): the same pokeemerald-expansion 1.16.3 FireRed
    build, rebuilt: every RAM global and ROM table moved (found by `EngineSites` and checked in dumps; its species, types and
    places are 1.0.22's, five new moves and two renamed items an overlay, `gen_expansion_tables.py`'s `diff_of`). No save of
    its own: a new game played headless (Normal, no randomizing), its party and bag given through its own createmon / additem,
    saved in game in the player's bedroom. Checked headless there: the four battle handlers read live, a written action cell +
    A opened the bag and the party, the POKéMON switch sent slot 1 in (`monToSwitchIntoId` moved to gBattleStruct + 0x15B),
    a written move cell + A spent that move's PP (with the badges set: under them its Lv12 starter disobeys). EXPAND exact
    (`verify_wide.py`: the walk 440 of 440, the battle 877 of 877), the controls lock the byte its START menu sets
    (0x03001744). WILD ENCOUNTERS can't work there: the game guards its encounter switch (0x0203AA06, kept beside a copy of
    its last value) and StandardWildEncounter's code, and stops on a screen of its own when either changes (headless: the
    switch set, or the function patched to return at once), so `WildEncounters.find` finds none. INSTANT TEXT works there
    (a wild battle's line came whole, letter by letter without it) and the EXP SHARE bits marked a whole battle through drew
    no reaction either. Far-off people and the rest: as 1.0.22 (note 66). No PC anywhere or FLY: they were mapped with
    no 1.1.6 ROM or save on hand (note 121), so it keeps none.

116. Emerald Ex v1.0.5 (2026-12-15): a closed hack on pokeemerald-expansion 1.8.2 whose RAM is a plain build of that tag byte
    for byte (every global the companion reads at the reference build's address, checked in dumps of a new game played
    headless: retail Emerald's save is erased by it), its code and ROM tables moved. EXPAND: the EM family, every address
    the reference build's (`find_wide_addrs.py`), the far-off people's tables from the ROM (`find_wide_objects.py`: two of two
    live objects agree); `verify_wide.py` exact on its save (the walk 440 of 440, a scripted wild battle 1115 of 1115).
    One-press picks and the POKéMON switch: the five handlers read live, the written cursors opened the bag and the party
    (Emerald's list, DOWN 0 -> 1) and used the move written. WILD ENCOUNTERS: sWildEncountersDisabled at the reference
    build's 0x0201DCBC, which `WildEncounters.find` finds too; paced headless on Route 101's grass, 200 steps with the switch
    set and no battle, a battle without it. PC anywhere and FLY (`FIELD_ITEMS_EMERALD_EX`): each function found in the
    release by its first instructions; MON_DATA as 1.8 (moves at 18, IS_EGG 50); FOOTHILL TOWN sits at map section 15, so
    Ever Grande is 16, the Battle Frontier 59 and Southern Island 74 in CB_ExitFlyMap's specials. The PC's menu opened from
    the field headless; FLY's steps called by hand (lock, fade, the slot, the heal location, the return) landed outside
    Petalburg's Pokemon Center with the controls free, and its gates answered as the game's own (no flying from indoors,
    an unvisited town refused). No FREE FLIGHT or scenic FLY (their tables aren't mapped), no bag USE / GIVE / TAKE.
    REUSABLE TMS, NO HMS NEEDED, EXP SHARE (the game divides) and LOW HP BEEP are found by their code (`ReusableTmsTest`,
    `HmFreeTest`, `ExpShareTest`), not replayed. N/A: INSTANT TEXT (the expansion before 1.14), FIELD POISON, ALWAYS CATCH,
    LEVEL CAP (no NEXT BOSS: its sixteen gym leaders' order isn't known). No SHINY ODDS: its shiny rule
    hasn't been measured (`ShinyOdds.HACK_SHINY_BELOW` goes by hash).
117. Emerald Rogue v2.2.1-Vanilla (2026-12-15, `NATIVE_EMERALD_ROGUE_VANILLA`, `rogueVanilla`): the build of Rogue on plain
    pokeemerald, not the expansion, so Gen 3's 386 species, retail's moves and types with Rogue's 21 moves (taken from its
    Revised move table: the Mainline one keeps them as placeholders) and its own items from 377. Every RAM global moved from
    the EX build's; found in dumps of a new game played headless (`emerald_rogue_vanilla`, `_battle`, `_money`). Its own
    WIDE row (`gen_wide_tables.py`, EX's family; its object graphics table holds 600 entries): `verify_wide.py` exact on the
    walk (413 of 413 frames) and a scripted wild battle (1129 of 1129). Everything else as the EX build: no battle input
    (by design), no FLY (its party menu refuses it), none of the code helpers found but EXP SHARE's bits.
118. Ruby / Sapphire's TRAINER CARD (2026-12-16, `CardStyle.RUBY_SAPPHIRE` / `_REV0`, `TRAINER_CARD_RUBY` in
    gamedata/gen3/records/ruby_sapphire.toml, `TrainerCardArt.renderRubySapphire`): pret's pokeruby built clean (rev 0, rev 1 and
    Sapphire rev 1, each SHA-1 the cart's) for every offset and coordinate in src/trainer_card.c. Its own card tiles, tilemaps,
    badges, text palettes and front pics are `RS_*` blobs; the star-count, female and badge palettes
    are Emerald's bytes (`EM_*`); the text is the old engine's font 3 (`RS_FONT3`, rev 0's `RS0_FONT3`: six glyphs differ), drawn 4 px lower with BG0-2.
    The backdrop is one tile in every cell, drawn in code (too plain to fingerprint). Its own stars: the Hall of Fame, the Hoenn
    dex's first 200, a Battle Tower streak past 49, the museum's five paintings; the back's BATTLE TOWER line reads SaveBlock2
    +0x570 / +0x572 (`battleTowerOff`). Checked headless on a Sapphire rev 1 save (front and back pixel for pixel, plus a Ruby
    save and poked values: her card, every back line, no Pokédex, four stars); Ruby / Sapphire rev 2 hold the same bytes.
    The European and Japanese carts redrew the card's words in its tiles and their font: not mapped. The Gen 3 hacks built on
    Ruby / Sapphire that keep the game's card get it too, each checked headless the same way; other hacks are left off until checked.
119. Light Platinum+'s later release (`NATIVE_LIGHT_PLATINUM_B`, 2026-12-16; sha1 `a4dc4641…`, CRC32 `4499ae2f`): the same "+" patch
    over retail Ruby rev 0, a later build (hacksrepairman's update of 2026-07-25 in the hack's PokeCommunity thread; the first build,
    `06efa797…`, is WesleyFG's patch of 2017-05-11 from the same thread), 16 MB under retail's header (AXVE rev 0). Found by its SHA-1 beside the first build
    (`rubySapphireHackConfig`); the first build's support is untouched. Every table the first build moved sits at the same
    address here (gMoveNames, gBattleMoves, gWildMonHeaders, gTrainers, the dex tables: the same literal-pool sites load them),
    so it runs on the first build's config (`base = 'light_platinum'`). What differs is data: its routes renumbered (401+ /
    501+) and a few places moved on the map (its own boxes and cursor grid over the same map picture), 20 gender ratios and one
    move's accuracy (`LightPlatinumBGen.kt` / `MapSecDataLightPlatinumB.kt`, from `gen_light_platinum_tables.py`, which reads
    both builds and writes the second as differences from the first). Retail Ruby rev 1's save still loads in it, but the
    fixtures are a new game of its own played headless and saved in game in Yellow Town (`light_platinum_b`), and a scripted
    wild battle there (`light_platinum_b_battle`). Headless on it: a written move cell + A spending that move's PP; POKéMON /
    DOWN / A / SHIFT sending slot 1 in; EXPAND on retail Ruby rev 0's WIDE row (`wideon 22 f0815ee7`): a town walk 284/285
    exact (the first frame after `wideon`), a Route 401 walk 260/285 (its first 25 frames, the place name sliding away), a
    battle 120/120; WILD ENCOUNTERS' switch (gWildEncountersDisabled, 0x0202FF7C: StandardWildEncounter on grass 40 times
    with it set, no battle, then battles once cleared); PC anywhere with retail's whole menu (`PC_MENU_HACKS`: opened, the
    storage menu, LOG OFF to a free field); FLY to Esmerald City (the landing outside its POKéMON CENTER, controls free);
    QUICK HATCH (`QUICK_HATCH_HACKS`: one step, "Huh?" and the hatch scene, IS_EGG 0 after); HEAL THE PARTY (3 HP to 89).
    Its FLY is its own (`FLY_LIGHT_PLATINUM_B`): GetMapsecType was rewritten to read a flag per section from its own table
    (the same answers, its own CRC, `getMapsecTypeAltCrc`) and the Fly map's exit reads its towns' heal locations from
    0x08EEA750 (56 sections), so the bag table is copied with it and BOXES' moves name the build (`boxSwapFor`). FREE FLIGHT
    and the scenic FLY (`FLIGHT_LIGHT_PLATINUM_B`): its heal locations moved to 0x08EEA5D0 (31 of them); flown headless (take-off
    in Yellow Town, flown up onto Route 401, landed with the controls free); scenic routes from Yellow Town reach its towns
    joined by land (`ScenicFlyTest`); water on, its surf routines being Ruby's (`flightSurfMatches`): flown headless on Route
    405's pond (Surf's badge 0x80B and a Pokemon knowing Surf given first, as the game asks), landed on the water surfing,
    took off from it and landed on foot, the controls free each time. NEXT BOSS (its
    own guide id, `GuideLightPlatinumB.kt`, which LEVEL CAP needs): the 26 LEADER / ELITE FOUR / CHAMPION trainers of gTrainers,
    each gym's town the map section whose event scripts lead to its `trainerbattle`; the Zhery leaders are done by Ruby's badge
    flags (their scripts set 0x807..0x80E), its Elite Four by Ruby's 0x4DD..0x4E0, its champion by game clear, the Lauren
    region's by their trainer flags (no badge flag of Ruby's there). The bag's USE, the TM screen and FLASH are gated on
    rev 0's code CRCs, which match. WILD PIN on this build alone (`WildPin.offered`, its
    GUIDE tables; retail Ruby rev 0 and the first build stay without): its moved gWildMonHeaders (0x08ACED20) are vanilla's
    20-byte headers with 12 grass, 5 surfing, 5 rock smash and 10 rod slots; played headless through `romblocks` with
    `Pin.toText()`: Route 401's 1% grass Pokemon met on two pinned walks (the same walk unpinned met a slot-0 one), Route 405's
    1% surfing Pokemon met surfing; the rods and rock smash weren't played. It drops at a wild battle's start by the battle's
    flags (the battle fixture reads as wild) and on another map, the app's own rules. FOLLOWER: as on any GBA game with field
    reads, drawn headless walking behind the player. Left off: the trainer card (Ruby's own, note 118, not checked on this hack yet), PLAYER
    LOOK and RIVAL LOOK (its hero is its own art: none of Ruby's hero sheets, bike, surf or map-head pictures is in it, so
    there's nothing to dress, and PLAYER LOOK knows no hero of its to lend), TEXT LOOK (FireRed's and Emerald's only, never
    Ruby's) and the save editor (`NOT_RETAIL_SAVES`, as the first build: its species aren't Ruby's). Its area-map row was scanned into `gamedata/gen3/area_maps.toml` by hand, as Royal
    Sapphire's (a full `--scan` rewrites the file).
120. HG Reloaded 0.9.6.4 (2026-12-17, `HgReloaded.kt`, `GEN4_HG_RELOADED`) is hg-engine over the US HeartGold, Heartfelt Gold's
    sibling: its header is the retail cart's, its ARM9 as long as Heartfelt's, so it's told apart by a word of its own in the
    ARM9 (`HgReloaded.SIG`). Its RAM and save are Heartfelt's, whose save loads in it. Each column headless (`nds_dump`) on that save, with a
    party and bag given by the game's own script commands and saved in game:
    EXPAND, the field's differing pixels as many as retail's on the same walk, its battles carried as HeartGold's (wild and
    trainer); the battle buttons' taps at HeartGold's places used a move, opened and closed the bag, threw a ball (the ball
    remembered, so LAST BALL) and tried RUN; the POKéMON switch, the party panel then SHIFT, and the battle's order read after it;
    FLY landed in Violet City and set its flag; PC anywhere opened the storage system, two Pokémon went in and the field came
    back; WILD ENCOUNTERS OFF walked up and down Route 29's grass with no battle, ON met one on the same walk; BIKE (Y with
    the bike registered) got on and off, the rod's message came up; a Repel counted down and the game asked about another.
    Its TMs never run out: its ARM9 ships with the branch `DsReusableTms` writes, a TM taught stayed in the bag, and the row
    reads ON, greyed (`ReusableTms.builtIn`; the option never puts retail's branch back there).
    NO HMS NEEDED: `DsRetailCode` proves the party move checks and the PC / FLY calls; Surf and Cut answered nobody with the
    hooks out, slot 0 with them in, a move that isn't an HM nobody either way. EXP SHARE, the bag's USE / GIVE / TAKE, TMs from
    the bag, the POKéMON CENTER and TRADE EVOS are off: that code is rewritten. INSTANT TEXT is off: the printer it patches
    jumps into the hack's own, where the patch did nothing (its own TEXT SPEED, FAST, puts a page up at once). SHINY ODDS,
    the CATCH line, ALWAYS CATCH, WILD PIN, the save editor and trades aren't tried, so off. No GUIDE.

121. Generation 3 Evolved PC anywhere and FLY (1.0.17, 1.0.22, 1.0.26 and 1.1.7, 2026-12-18; `FIELD_ITEMS_GEN3_EVOLVED*`
    in `gamedata/gen3/records/gen3_evolved.toml`): pokeemerald-expansion 1.16.3's FireRed build, its functions found in each
    release by their code (the expansion tag's build matched by first instructions, then through their callers), MON_DATA
    renumbered (moves at 20, IS_EGG 54, SPECIES_OR_EGG 72). PC is special 69 run as the four-command script, the game's own
    PC menu (1.0.x) or the boxes straight away (1.1.7's special does that itself). FLY is Emerald's way (`HealWarp`:
    SetWarpDestinationToHealLocation, then ReturnToFieldFromFlyMapSelect; the FireRed build has no SetFlyWarpDestination),
    gated by gFieldMoveInfo's IsFieldMoveUnlocked_Fly (the badge) and the map's type. The game's party menu offers Fly by
    the HM in the bag and whether the species can learn it, never by a move known (a Pokemon that knows Fly doesn't fly
    without the HM), so the companion asks the same (`FlyWithoutMove.itemOnly`). 1.1.7's SetUpFieldMove_Fly also lets one
    map fly whatever its type; the routine that checks that and then the type is the gate there. Checked headless on the
    1.0.22 save in all four builds: indoors, without the badge, without the HM, a species that can't learn it and an
    unvisited town all refused; PC opened and closed back to the field with the controls free; FLY (badge, HM and a
    flyer given) played the game's cut-in and landed outside Viridian's Pokemon Center with the controls free, saved in game
    and rebooted from the save there. Off on 1.1.6 (no ROM on hand to map it) and 1.0.0. No bag USE / GIVE / TAKE, BIKE /
    ROD, FREE FLIGHT or scenic FLY (their tables aren't mapped); none of these trips 1.1.6 / 1.1.7's guards (note 115),
    which watch the encounter switch and StandardWildEncounter only.
122. Generation 3 Evolved 1.1.7 (2026-12-18, `NATIVE_GEN3_EVOLVED_V1_1_7`, sha1 `3ea196b3…`, CRC32 `2afcfb87`): 1.1.6 rebuilt,
    its RAM and ROM tables moved again, its names, types, moves and chart 1.1.6's (`gen_expansion_tables.py`'s
    `gen3_evolved_v1_1_7` comes out the same overlay, so it runs on `gen3EvolvedV1_1_6`). 1.0.22's save loads in it (the
    party, bag and bedroom), so it was mapped on that: `EngineSites` found every RAM global by full votes, each read in
    dumps (`gen3_evolved_v1_1_7`, `_battle`). In a scripted wild battle the four handlers read live (the target one in a
    scripted wild double), a written action cell + A opened the bag and the party, the POKéMON switch sent slot 1 in
    (`monToSwitchIntoId` at gBattleStruct + 0x15B), a written move cell + A spent that move's PP. EXPAND exact
    (`verify_wide.py`: the walk 440 of 440, the battle 877 of 877). INSTANT TEXT played headless (a battle's line whole at
    the first picture, letter by letter without it). WILD ENCOUNTERS: the same guard as 1.1.6, none found. PC anywhere and
    FLY: note 121.
123. Super Emerald v1.8 (`NATIVE_SUPER_EMERALD`, `GameKind.SUPER_EMERALD`, 2026-12-18; sha1 `9c0715a0…`, CRC32 `9baaffdf`): the
    author's BPS over Emerald, pokeemerald-expansion 1.18.0 (32 MB BPEE), on Homestead's path (note 105): its names read from
    the ROM (`SUPER_EMERALD_ROM_TEXT`: its GF ROM header's tables, Homestead's record sizes, gRegionMapEntries' 209 places),
    every RAM global from its own code (`EngineSites`). No save of its own: retail Emerald's loads in it as it is (CONTINUE;
    retail's species and item ids read as the hack's), saved in game from its START menu (`super_emerald`, Route 114). Its
    gBagPockets (0x02006C34) is a new shape: 12-byte records, a second pointer before a u16 of capacity:10 and pocket id:6
    (`bagPocketStride` 12); the ITEMS pocket the game's bag showed reads the same. Battle: a scripted wild battle
    (`super_emerald_battle`, its ScriptContext_SetupScript 0x0821084D found by Homestead's code): the four handlers read live
    in each menu; a written action cell 2 + A opened the party, a written move cell 2 + A used that move (its PP down by
    one), RIGHT / DOWN / LEFT walked gActionSelectionCursor 0 -> 1 -> 3 -> 2; the POKéMON switch walked gPartyMenu's slotId
    with DOWN / UP (a list), A and SHIFT sent slot 1 in and gBattlerPartyIndexes (0x02000378) followed. EXPAND: an EX row by
    `find_wide_addrs.py` / `find_wide_objects.py` (PAN_OFF 12), its metatiles triple-layer (24 bytes, `METATILE_SIZE`: a
    16-byte read drew other metatiles than the screen's); exact headless (`verify_wide.py`: 440 of 440 map and 1318 of 1318
    battle frames). Field reads: the controls lock and the field as EXPAND's row has them; gPlayerAvatar sits 0x30 before
    gObjectEvents (Heart and Soul's place), its flags read on foot and running (0x81) headless, but no bike or surf was played
    (its save's bikes are retail ids, other items here). WILD ENCOUNTERS: `WildEncounters.find` finds no switch (as Platinum
    Emerald's 1.17.1). Not yet: DEX, GUIDE, map picture, field items, FLY, the trainer card.
124. Platinum Emerald v0.54.8 (2026-12-18; sha1 `5cb695ee…`, CRC32 `e666d66a`, the build its patcher makes now from the same four
    carts): v0.52.1 rebuilt, still expansion 1.17.1. v0.52.1's save loads in it (the same bedroom, party, bag and money), so its
    fixtures are that save booted (`platinum_emerald_v0_54_8`, `_battle`). Every global moved: each of v0.52.1's addresses was
    paired with this build's through their literal-pool sites (the instructions round each site, pool offsets and calls
    blanked: IWRAM +0x98, the high EWRAM globals +0x1B0, the rest of EWRAM +0x10, gPartyMenu -0x6C, the battle handlers
    +0x55C), then read live: each handler in its menu (a wild double for the target one); a written move cell + A used GROWL
    (PP 40 -> 39); a written POKéMON cell + A opened the party, DOWN walked slotId 0 -> 1 -> 2, UP back to 1, A, SHIFT sent
    CLEFAIRY in. Its tables equal v0.52.1's (`gen_expansion_tables.py platinum_emerald_v0_54_8`, `same_as`). EXPAND exact
    headless (`verify_wide.py`): 440 of 440 map and 1124 of 1124 battle frames, and warps into Littleroot Town, Route 101 and
    Rustboro City (440 of 440 each); the field reads (lock, text, battle) the same as v0.52.1's. Not done, as on v0.52.1:
    field items, FLY, the bike's read, far-off people in EXPAND.
125. Azoth English Beta 32 (2026-12-18; sha1 `52aeda81…`, CRC32 `3b916362`, the translation team's BPS over FireRed 1.0): Beta
    33's code byte for byte (the two ROMs differ in 12.9 KB of scripts, text and map data, and the last map group's pointer), so
    it runs on `NATIVE_AZOTH`: `gen_cfru_tables.py azoth_beta_32` reads every name, type, move, item, gender and map name table
    at Beta 33's places and checks they come out equal. Beta 33's save loads in it as is (`azoth_beta_32`: the same party,
    bag, money and place). Each column headless on it: one-press picks (a written move cell + A used THUNDER WAVE, PP 20 -> 19,
    `azoth_beta_32_battle`); the POKéMON switch (the grid opened from a written cell, DOWN 0 -> 2, Replace sent slot 2 in);
    EXPAND its own row, exact on 440 of 440 map and 912 of 912 battle frames (`verify_wide.py --only 3b916362`); the field
    reads (free field, the START menu and a text box read right); its Johto and Kanto map reads the same as Beta 33's
    (RomRegionMapTest); the AREA map its own row. WILD ENCOUNTERS stays as Beta 33's (note 97: unproven).
126. Petalburg Dynasty v1.9.1 (2026-12-18, `NATIVE_PETALBURG_DYNASTY_V1_9_1`, `PETALBURG_DYNASTY_V1_9_1_ROM_TEXT`; sha1
    `0d2e71cb…`, CRC32 `0b5e0b28`, the author's BPS over Emerald): the engine of 1.11.1 (expansion 1.16.4's RHHEXP block, 1574
    species, 849 moves) built earlier, so its RAM sits a step from 1.11.1's (the battle globals, gObjectEvents and gMapHeader
    0x14 lower, the party, gEnemyParty and gBagPockets 0x88 lower, gMain and the save pointers the same) and its tables are its
    GF ROM header's. Every RAM global is the engine sites' unanimous answer from its own code, then read in a new game played
    headless (no save of either build was at hand; 1.11.1's ROM neither): the party, the bag's five pockets with the Rule
    Book, 3750 money and PETALBURG CITY as the game's own party, bag, LEADER CARD and save screens show them; a scripted wild
    Pidgey through its ScriptContext_SetupScript (0x08216DB4, Homestead's function found by its code) for the battle's two
    0x8C-byte BattlePokemon. So it shows what 1.11.1 shows: the party, bag, place names and the battle's Pokemon; battle
    commands use the game's controls.
    EXPAND (Wishes of Tomorrow's recipe, note 90): `find_wide_addrs.py` on its own save from two steps down from the gym's
    door (64 sprites, camera pans at +12), gMapGroups through the current map's header (19 code references), the controls
    lock the byte its ScriptContext_SetupScript sets (0x03001964; find_wide_objects.py's lock pair agrees). Exact headless:
    440 of 440 map and 1264 of 1264 battle frames (`verify_wide.py`), and warps into Rustboro, Slateport, Oldale,
    Littleroot, Route 104 and Route 102 (440 of 440 each). Far-off people aren't drawn yet (its graphics table matched 7 of 8
    live objects). The field reads (`fieldinfo`): free on the field, locked with text under the START menu, free again after
    B, locked under a script, battle in the scripted battle; gPlayerAvatar is the one 0x30 before gObjectEvents (Heart and
    Soul's place: 302 code references, flags ON_FOOT | CONTROLLABLE, the player's object). The bike and surf bits aren't
    tried (a new game has neither), nor WILD ENCOUNTERS, PC anywhere or FLY: off. 1.11.1 has no row in the WIDE table (no ROM
    here to map it on).
127. Wishes of Tomorrow 1.3.2 and 1.3.0 (2026-12-18, `NATIVE_WISHES_V1_3_2` / `_V1_3_0`): 1.2.6 rebuilt on the same expansion,
    the two builds sharing their RAM (docs/DEVELOPMENT.md's Wishes section has how each address was found). 1.2.6's saves load
    in both, so the checks ran on them, each in both builds: the five controller handlers read live (the target screen's in
    HEX MANIAC The Oracle's double battle), RIGHT / DOWN walked the action cursor 0 -> 1 -> 3, DOWN in FIGHT the move cursor
    0 -> 2, a written move cell 1 + A spent LEER's PP (30 -> 29); the switch is a two-column grid now (gPartyMenu 0x02031E38:
    DOWN 0 -> 2; RIGHT 0 -> 1, DOWN 1 -> 3 -> 5 -> CANCEL): a written POKéMON cell + A, DOWN, A, SHIFT sent party slot 2 out (`wishes_v1_3_*_battle`'s READMEs).
    EXPAND: `find_wide_addrs.py` on the save in each (the camera offset 1.2.6's, the sprites +0x290), the lock the byte its
    ScriptContext_SetupScript sets; exact headless, 440 of 440 map and 1077 of 1077 battle frames on each; the field read
    says free on the field, text under the START menu, battle in a battle. WILD ENCOUNTERS: `WildEncounters.find` gives
    0x02037B20 in both; the game's own StandardWildEncounter (0x0824133C / 0x08241030), called 60 times with tall grass's
    behaviour on MELTING MILE, met nothing with that byte set and started a wild battle with it clear. REUSABLE TMS:
    1.3 builds its TMs reusable (every TM record carries the HMs' byte), so the row shows ON, greyed (`ReusableTms
    .alreadyReusable`). EXP SHARE, NO HMS NEEDED and INSTANT TEXT find 1.2.6's shapes (their tests pin each build's
    addresses), played headless on 1.3.2: the save question and a whole battle with instant text; `checkfieldmove` answered the
    lead for every field move with NO HMS NEEDED, nobody without; EXP SHARE changes nothing (the game's own shares already: the
    same EXP, a message each). GUIDE: 1.3 added to MELTING MILE's grass and gave GENERAL EDWARDS a new six; the
    ROM's party for trainer 885 equals what the battle put in gEnemyParty. Left out as on 1.2.6: field items, FLY, the card,
    NEXT BOSS; also the save editor (its SaveBlock1 grew).
    PC anywhere (1.3.2 alone, `FIELD_ITEMS_WISHES_V1_3_2`): special 63 through ScriptContext_SetupScript 0x082021B4, the lock
    byte 0x0300171C. Played headless from a new game: deposited, back on the field, walked, saved, rebooted, withdrawn.
    STEADY music (1.3.2): a song call of its own shape (`M4aSongs`: 0x0817E968, gSongTable 0x09101E98; song 413 played
    through it on a parked core).
    SHINY ODDS / SHINY ALERT (1.3.2): its own 1 in 256 (`HACK_SHINY_BELOW` 256, SetBoxMonData's IS_SHINY at 0x081B945C, with the
    shinyModifier of `HNS_PARTY_MON`), on National Dex ids. `verify_shiny.py`'s check, headless: the game drew shiny values 8,
    128, 254 and 255 shiny and 256 not, gBattleMons read the same (its otId is at +0x80, not expansion's +0x58:
    `WISHES_BATTLE_MON`); a foe made shiny was caught, saved in game and still shiny after a reboot. No recoloured icons (the
    ROM has no retail palette tables). FIELD POISON has nothing to turn off: a poisoned lead lost no HP over eight walks.
    LOW HP BEEP (1.3.2, 0x0807B03A): about three seconds of beeps as the lead at 3 / 33 HP comes in, the battle's sound without
    them the same samples as at full HP. TM names (1.3.2): the bag and the AREA map's balls add the move (`ExpansionMachines`,
    gTMHMItemMoveIds 0x086E9270). LEARN and a TM's party row (1.3.2): the effects are learned from gMovesInfo by the original
    games' moves (`ExpansionAdvice`), read over by eye for the 730 moves its Pokémon and TMs teach; about 140 get no verdict.
    Its TMs have no icon in the bag: the game picks theirs by the move's type (iconPic is 0), not read yet.
128. Platinum Emerald (0.52.1, 0.54.8) and Super Emerald (1.8) PC anywhere and FLY (2026-12-18; `FIELD_ITEMS_PLATINUM_EMERALD*`
    in `gamedata/gen3/records/platinum_emerald.toml`, `FIELD_ITEMS_SUPER_EMERALD` in `super_emerald.toml`): expansion 1.17.1
    and 1.18.0 builds, each function found through the game's own callers (the script command table's `special` /
    `fadescreen`, gFieldMoveInfo's FLY entry, the Fly map's exit) and matched into 0.54.8 by its code. PC is special 62 run
    as the four-command script. FLY is Emerald's way (`HealWarp`: the heal location, else the map warp, then
    ReturnToFieldFromFlyMapSelect), gated by the badge the game's own unlock asks (Super Emerald FlagGet(0x86C); Platinum
    Emerald HasBadgeForFieldMove(5), which asks Kanto's own flag in Kanto) and SetUpFieldMove_Fly. Each party menu has its
    own rule, asked the game's way (`FlyWithoutMove.fieldMove`): Super Emerald's per Pokemon (the HM in the bag, then the
    move known or learnable: a Pokemon that knows Fly doesn't fly without the HM), Platinum Emerald's a knower first, then
    with its HM option on any Pokemon that isn't an egg (`wholeParty`). Their Fly maps keep to regions: Super Emerald's
    lists the player's region only (Hoenn from Hoenn, Kanto from Kanto: its GetMapsecType does that while a byte is set,
    `regionOnly`); Platinum Emerald's goes through the player's region and those the save has opened by L / R (Hoenn
    reaches Kanto and its islands, Kanto not Hoenn until opened: `regionOf` / `regionOpen`, the game's two functions).
    Checked headless: Super Emerald on the user's save (Route 114), Platinum Emerald on both builds with the fixtures'
    save (flags, the HM and Fly given by the game's own functions): the PC opened and closed back to the field with the
    controls free; the game's own party menu and Fly map looked at from Hoenn and Kanto; indoors and without the badge
    refused; FLY's steps landed Super Emerald outside Petalburg's Pokemon Center, Platinum Emerald in Pallet Town from
    Route 1 and outside Oldale's Pokemon Center from Littleroot, the controls free, then saved in game and rebooted from
    the save there. Left out: the Battle Frontier and Southern Island (not visited in either save), Super Emerald's Johto
    and Sinnoh (sections past 0x100 its names don't cover yet) and Platinum Emerald's two regions past 0x100 (they land
    on spots picked by the cursor). No bag USE / GIVE / TAKE, Repels or BIKE / ROD.
129. RougeRogue v1.0.2 (`NATIVE_ROUGEROGUE`, `GameKind.ROUGEROGUE`, 2026-12-18; DigiThorn's, the author's xdelta over English
    Emerald): pokeemerald-expansion 1.16.4 (32 MB BPEE, gcc), on Homestead's path: its names read from the ROM
    (`ROUGEROGUE_ROM_TEXT`: its GF ROM header's species, moves and items), every RAM global from
    its own code (`EngineSites`, each one unanimous), the save key, bag and money as `ExpansionAuto` settles them. Not Emerald
    Rogue's engine. A battle-only roguelike: no overworld, waves of battles (wild, trainers, doubles once a lure is won) with a
    reward and shop screen between them, so EXPAND, the field reads, field items, FLY, WILD ENCOUNTERS and PC anywhere have
    nothing to act on (n/a). No save of its own existed (Crestfall's and Homestead's reset it, Heart and Soul's reads as corrupted), so a new
    run was played headless (a Phantump, a Skwovet caught in wave 3) and saved with its pause menu's SAVE PROGRESS (it saves
    as the wave ends); `rougerogue_trainer` boots that save into wave 5's trainer battle. Battle input, each checked headless
    on that run: the action / move cursors (0x02020B34 / 0x02020620) walked by the D-pad and written (2 + A opened the party,
    move cell 1 + A used the second move, its PP 15 to 14); the controller funcs (0x03002F14) read live at the action menu, the
    moves, the bag (wave 3's wild battle: a trainer battle refuses the bag), the party and the target screen (a double
    battle, B going back to the moves); the POKéMON switch on gPartyMenu 0x0202456C (Emerald's list: DOWN 0 to 1, A, SHIFT,
    gBattlerPartyIndexes[0] 0 to 1 and the second Pokémon sent out). Its bag is Emerald's, holding the run's Poké Balls (the
    battle bag's count, 10 in wave 3, read the same); the other rewards are held items. No place name: every battle stands
    on one map whose section is LITTLEROOT TOWN, a name the game never shows, so the Poller leaves it out. No DEX, GUIDE or map.
130. Platinum Kaizo, Nightmare (2026-12-22, SHA-1 `e8d13c65…`): US Platinum rev 1 edited in place under a game code of its own
    (JAK7), so Platinum's helpers find their code where it was: `DsRetailCode` proves all but the bag's from the file (USE / GIVE /
    TAKE stays off: it patched the map check they call), and headless on Platinum's save the PC opened, FLY landed in Twinleaf
    Town, EXPAND drew as on the retail cart, a wild battle ran through its touch buttons to its EXP, EXP SHARE's SPLIT and FULL
    EXP reached the benched Pokémon, and LEVEL CAP, ALWAYS CATCH, LOW HP BEEP, FIELD POISON and EASY FISHING went in. WILD
    ENCOUNTERS kept a walk in town free of battles; its own tall grass and the bike weren't walked.
131. Platinum Reforged v0.7.4 beta (2026-12-22, SHA-1 `8d58f724…`): a rebuild under US Platinum rev 1's header, with every
    address its own (the `CPUZ` row of `gamedata/nds/ports.toml`) and Black 2 / White 2's battle engine and touch screen. Played
    headless: the PC opened, FLY landed, EXPAND in the field and through a whole battle's 3D scene, a wild, a trainer's and a
    double battle by the battle buttons' places (each kind of target's boxes looked at), and a POKéMON switch. No helper that writes at retail's addresses is on (EXP SHARE, LEVEL CAP, NO HMS NEEDED, TRADE EVOS, USE / GIVE /
    TAKE, ALWAYS CATCH...): their code moved. INSTANT TEXT, found by its code's shape, put a page up whole. LAST BALL is off (its bag's cursor isn't found). WILD ENCOUNTERS
    kept a scripted grass walk free of battles; the bike wasn't ridden.
132. Light Platinum without the "+" patch (`NATIVE_LIGHT_PLATINUM_ORIGINAL`, 2026-12-22; sha1 `ff84d28f…`, CRC32 `3dc1f0a8`):
    WesleyFG's own game, retail Ruby rev 0 edited in place at 16 MB (AXVE rev 0), found by its SHA-1 beside the two "+" builds
    (`rubySapphireHackConfig`). It is closer to Ruby than they are: its moves are retail's at retail's addresses, its text is in
    capitals and only 96 species slots are reused, so its text holds what differs (`LightPlatinumOriginalGen.kt`, the shared
    casing). Its places, boxes, cursor grid and region map picture are its own, rewritten in place (`LPO_REGION_*`), and
    gWildMonHeaders is at 0x089B8D2C. Fixtures: the later "+" build's own save, which loads in it (`light_platinum_original`),
    and a scripted wild battle (`light_platinum_original_battle`). Headless on it: a written move cell + A used that move;
    POKéMON / DOWN / A / SHIFT sent slot 1 in; EXPAND on Ruby rev 0's WIDE row 283 / 284 exact on a town walk (all but the first
    frame after `wideon`; battles weren't counted); the PC's whole menu opened and closed to a free field; FLY landed outside four
    towns' POKéMON CENTERS with the controls free (GetMapsecType is the later "+" build's rewrite, reading its flags from
    0x089BE290; its towns' and heal locations' tables are at retail's addresses); FREE FLIGHT took off in Yellow City, flew up
    over the trees and landed with the controls free; QUICK HATCH (one step, "Huh?", the hatch scene); WILD PIN (Route 401's 5%
    Pokemon met first on a pinned walk). Not played: flying over water (its surf routines' CRCs are Ruby's), FLASH and the TM
    screen (the same CRC gates). Left off: the trainer card, PLAYER LOOK (its own hero) and NEXT BOSS (its gym leaders share their
    classes with rivals and grunts in gTrainers), so LEVEL CAP too. The save editor turns its saves away, as the "+" builds'.
133. WILD ENCOUNTERS without a switch (2026-12-22, `WildEncounters.Gate.find`): where `WildEncounters.find` has no answer,
    StandardWildEncounter is found by its lines (the map's header compared with HEADER_NONE, gMapHeader.mapLayoutId for the
    Battle Pike and Pyramid, the last step's tile as its second argument, a caller that tests the answer) and answers "no"
    while OFF. Called headless 40 to 60 times on tall grass: Super Emerald 1.8 (3 wild battles of 40 without, 0 with),
    Platinum Emerald 0.54.8 on Route 101 (6 of 60, 0) and Quetzal Alpha 9.0 with its classic encounters forced on (9 of 60, 0).
    The other Quetzal builds (Alpha 9 v1, 0.8.4, Moemon) and Platinum Emerald 0.52.1 have the same function, not called.
    Quetzal's own setting for wild Pokémon that walk in the grass is left alone: only the random battles stop. The C hosts
    don't have the gate. Generation 3 Evolved 1.1.7's is found too, but the game checks that code (`GuardedCode`): N/A.
134. Phoenix Red v2.0 (`NATIVE_PHOENIX_RED`, 2026-12-20): FireRed rev 0 edited in place at 16 MB (BPRE), found by hash in the small-BPRE
    check and run as `GameKind.FIRERED` like Ultra Violet: `fireRedHackPhoenixRed` (`gen_firered_hack_tables.py phoenix_red`) lays its
    names, types (FAIRY as type 18, its names moved to 0x08739200), moves, items, map sections, growth rates and type chart over FireRed's.
    Retail rev 0's RAM, code and save, so retail FireRed's save boots it (`firered_hack.txt`). What moved: gWildMonHeaders (0x087331C0,
    `GUIDE_TABLES_PHOENIX_RED`), gMonIconPaletteTable (0x087480C0: rev 0's place reads 0xFF), sHealLocations (0x08757A80) and map groups
    4, 14 and 36 grew (`FLIGHT_PHOENIX_RED`'s `mapGroupSizes`). BATTLE is partly: its gBattleMoves keep a physical / special byte per move,
    which the app doesn't read, so the hints and SUGGESTIONS split by type as in Gen 3. REUSABLE TMS is built in: the `bl RemoveBagItem`
    at all three agbcc sites is two `nop`s (`ReusableTms.keptInPlace`), so the row reads ON, greyed. SHINY ODDS: its shiny test is a
    value under 255 (`HACK_SHINY_BELOW`), checked by probes from 128 to 255. PLAYER LOOK is off: its hero is redrawn, so no FireRed
    fingerprint is found. TRADE EVOS is n/a: the game evolves its trade species by level. The PC's moves (`boxSwapFor`) found FireRed rev 0's
    table by the field items' identity, which an in-place hack's copy with its own flight record never had (Ultra Violet, Rocket Edition,
    Ash Gray, Ghost Grey and this one): it goes by the party record for those now. Checked headless on that save: the one-press picks
    (action cursor 0x02023FF8 written 1 + A opened the bag, move cell 1 + A used the second move), the POKéMON switch (SHIFT, the lead
    called back), a Potion from the bag (HP 10 to 30, kept through an in-game save and a reboot), PC anywhere (special 60), FLY to Pallet
    Town, WILD ENCOUNTERS (160 grass steps with none, a battle within 8 at NORMAL), the bike from SELECT, QUICK HATCH (an Egg given, the
    counter at 254, one step: the scene, IS_EGG 1 to 0), the PC's moves (`verify_box_swap.py`), the TM screen and FLASH
    (`verify_tm_flash.py`), the shiny icon and rewrite (`verify_shiny.py`) and EXPAND (`verify_wide.py`, every frame exact). No card.
    WILD PIN (note 63) reads its own moved gWildMonHeaders (`WildPin.offered` takes `GUIDE_TABLES_PHOENIX_RED`): warped onto Route 1's
    grass (x 15, y 9: rev 0's spot is the fence here) on that save, TYROGUE unpinned and EEVEE, one slot, Lv3 pinned (2026-12-21).
135. FireRed Reignited v2.19.5 (`NATIVE_FIRERED_REIGNITED`, 2026-12-21; Bruhcation's pokefireredlegacy, FireRed rev 0 rebuilt with
    agbcc, 16 MB BPRE): its tag V2.19.5 builds the release byte for byte once `midi.cfg` has FireRed's `se_contest_heart.mid` line,
    so every address is that build's ELF symbol and every struct offset its headers'. Found by hash in the small-BPRE check, run
    as `GameKind.FIRERED` with its own names, moves, items, map sections and growth rates (`fireRedHackFireRedReignited`,
    `gen_firered_hack_tables.py firered_reignited`). The game shows no version on its screens (its title says 2025): v2.19.5 is
    the release's tag. Its own shapes, each a field: the Items pocket holds 120 (SaveBlock1 moves 0x138 bytes from the Key
    Items pocket on; its two seen copies at 0x730 / 0x39D8), the summary's mon index sits 0x34 past its struct
    (`summaryMonIndexOff`), struct Trainer is 0x18 bytes with the name behind a pointer and the party size in its low 7 bits
    (`GuideTables.trainerSizeMask`), its ObjectEvent is the expansion's (u16 graphicsId, spriteId at +0x23) and a Pokemon
    follows the player (FREE FLIGHT's `followerRemove` / `followerUpdate`), the day care's offspring personality is a u32
    (QUICK HATCH's counter at 0x31D0), ShowPokemonStorageSystemPC is special 61, and its HealPlayerParty skips a Nuzlocke
    run's dead Pokemon (POKéMON CENTER's finder knows that build). No save of its own: retail FireRed's (Raheem 34h,
    projectpokemon 5883) rewritten to its layout by `scripts/convert_save_firered_reignited.py` (the bag, object events and
    templates converted, the quest log cleared); the game's own party screen and bag show it as retail did. Checked headless on
    that save: the one-press picks (move cell 1 + A used the second move, its PP 15 to 14; action cell 2 + A opened the party),
    the POKéMON switch (FireRed's list, DOWN 0 to 1, A, SHIFT, gBattlerPartyIndexes[0] 0 to 1), a Potion from the bag (HP 10 to
    30) and a held item given (both kept through an in-game save and a reboot), PC anywhere, FLY to Pallet Town, WILD ENCOUNTERS
    (160 grass steps on Route 1 with none, a battle within 20 at NORMAL), the field reads (bike from GetOnOffBike, a battle),
    POKéMON CENTER's HEAL (HP 5 to full), TRADE EVOS (an Onix holding a Metal Coat to Steelix), QUICK HATCH (an Egg given, one
    step: "Huh?", IS_EGG 1 to 0), the PC's moves (`verify_box_swap.py`), the TM screen and FLASH (`verify_tm_flash.py`), the
    shiny icon and rewrite (`verify_shiny.py`), WILD PIN (Route 1's grass pinned, the next wild Pokemon the pinned one) and
    EXPAND (`verify_wide.py`, every map and battle frame exact). EXPAND's far-off people aren't drawn: its object graphics are
    compressed and its templates the expansion's shape. The QoL finders (INSTANT TEXT, EXP SHARE, LEVEL CAP, REUSABLE TMS, LOW
    HP BEEP, FIELD POISON, ALWAYS CATCH, LAST BALL) find retail's agbcc code, its source being FireRed's there. NO HMS NEEDED goes
    the other way (`HmFree.locateNewer`): its checkpartymove also asks about a Nuzlocke run's dead Pokemon, so the two tests'
    branches are changed in place (headless: a WATERFALL check nobody in the party passes answered 6, patched 0).
    Left out: CATCH chances (its Safari Ball's bonus is its own and its ball throw builds to another shape, so the finder
    refuses it), the QUICK MENU's BIKE and ROD (SELECT opens its own menu of 16 registered items, with no single register to
    write), the trainer card and PLAYER LOOK (not mapped for its longer SaveBlock1 and compressed overworld sprites) and the
    save editor (no save format for its layout yet).
136. RiverTeal (`NATIVE_RIVERTEAL`, 2026-12-21; the build of 2026-12-07, the only version it carries: the title says RIVERTEAL VERSION,
    the ROM the date): retail Emerald edited in place at 32 MB (BPEE), found by hash with the big BPEE hacks and run as
    `GameKind.EMERALD` under its own text key (`RIVERTEAL_TEXT`, `EmeraldTextRiverTealGen.kt` / `MapSecDataRiverTealGen.kt` from
    `gen_emerald_lang_tables.py riverteal`: its names, its moves' powers and types, growth rates, map sections and its own
    regional Pokédex order written over retail's). Retail's RAM, code and save, so retail Emerald's save boots it. What moved:
    gTrainers (0x08FF2000) and gWildMonHeaders (0x08F91540, `GUIDE_TABLES_RIVERTEAL`), the object palettes (EXPAND's row), the
    region map's tilemap (`RT_REGION_*`); its gyms are retail's gym maps under its own towns' names, the leaders, Elite Four
    and champion (GENESIS, trainer 335) its own teams on retail's flags (`GuideRiverTeal.kt`: NEXT BOSS and HERE). Three of
    retail's routines lead to its own code first: GetMapsecType jumps to one (three sections by flags of its own, the rest
    retail's: `RIVERTEAL_GET_MAPSEC_TYPE`, the FLY check's other CRC), and Cmd_handleballthrow's table entry to a wrapper that
    catches with its own ball (item 52) and hands every other ball on to retail's routine (CATCH CHANCE and ALWAYS CATCH find
    retail's routine behind it: `CatchChance.live`). REUSABLE TMS is built in: Emerald's one site compares with `#0x90`
    (288) for `#0xA9`, so no TM is used up (`ReusableTms.keptInPlace`, the row ON, greyed). SHINY ODDS: its shiny test is a
    value under 256 (`HACK_SHINY_BELOW`, probes from 8 to 256). TEXT LOOK gives the letters only: the ROM's last 2 KB aren't
    free for FireRed's frame code. TRADE EVOS is n/a: every trade evolution was turned into a level or item one. Checked
    headless on retail Emerald's save (`~/Documents/RetroArch/saves/mGBA/Pokemon RiverTeal (2026-12-07).sav`): the one-press
    picks (move cell 1 + A used the second move), the POKéMON switch (SHIFT), a Potion from the bag (kept through an in-game save
    and a reboot), PC anywhere (special 63), HEAL THE PARTY (special 0: HP 1 to full), the classic FLY (landed outside
    Valleystone City's Pokémon Center), FREE FLIGHT and the scenic FLY (`flightroute`, landed at the next town's door),
    WILD ENCOUNTERS (none in 120 grass steps OFF, a battle within 50 at NORMAL), WILD PIN (the land slots' block: every
    encounter the pinned species at its level), the bike from SELECT, QUICK HATCH (the scene, IS_EGG 1 to 0), ALWAYS CATCH (a
    Lv70 foe caught with a POKé BALL patched, broke free without), PLAYER LOOK (Brendan as Red, walking and on the bike), RIDE ON (the motorcycle
    under him, its smoke behind), TEXT LOOK's letters (FireRed's font on the trainer card), the save editor (its money shown by the game's own trainer card), the PC's moves (`verify_box_swap.py`), the TM screen and
    FLASH (`verify_tm_flash.py`), the shiny rewrite (`verify_shiny.py`) and EXPAND (`verify_wide.py`, every frame exact). The
    other code helpers (INSTANT TEXT, NO HMS NEEDED, EXP SHARE, LEVEL CAP, LOW HP BEEP, FIELD POISON) are retail's code at retail's
    places (`RiverTealDecodeTest` compares their patches with retail Emerald's).
137. Light and Shadow v2.0.4 (`NATIVE_LIGHT_AND_SHADOW`, `GameKind.LIGHT_AND_SHADOW`, 2026-12-19; sha1 `369aca7d…`, CRC32
    `7648783e`): pokeemerald-expansion 1.15.2 (32 MB BPEE, gcc, no source), on Homestead's path (note 105): its names, its own
    types and its own type chart read from the ROM (`LIGHT_AND_SHADOW_ROM_TEXT`). No save of its own existed, so a new game was
    played headless, its party, bag and Pokédex given by the game's own script commands, then saved in game. Addresses from a
    build of expansion's 1.15.2 tag, each then read live. Battle input: the cursors walked by the D-pad and written (a written
    move cell + A used that move), the five handlers read at the action menu, moves, bag, party and target screens (a wild
    battle, a double and a three-Pokémon trainer), the switch on Emerald's list (DOWN, A, SHIFT sent slot 1 in). EXPAND by
    Wishes of Tomorrow's recipe (note 90): 440 of 440 map and 1079 of 1079 battle frames exact, from the house and from Route
    101, far-off people drawn. WILD ENCOUNTERS: the switch 0x02037818, about 3,800 frames of pacing in grass with none, a
    battle at once without it. REUSABLE TMS: its 41 TMs are named after their moves ("Swift") and only the spare ones "TM42",
    so note 15's search also takes every item on the TMs' routine; played headless with `rompatch`, its one Body Slam TM gone
    from the bag without, still there with. INSTANT TEXT and EXP SHARE find their code in the ROM (not played
    through here); LOW HP BEEP is gcc's shape (0x080798C4; the search first took a random pick's call at 0x080155AA, so the
    beep stayed), played headless at 3 / 33 HP: the same sound as at full HP; NO HMS NEEDED, FIELD POISON and ALWAYS CATCH don't. PC anywhere is special 63. FLY was checked to be the
    game's own before it was mapped: a script hands the HM out and sets flag 0x6E, the one its party menu asks (no badge;
    without it the menu has no FLY), all sixteen Hoenn towns have a landing spot on their own map and town scripts that mark
    them visited (its system flags sit 0x84 above Emerald's). Its Fly map opened and refused an unvisited town; the shortcut
    landed at Littleroot, Oldale, Rustboro, Ever Grande and the Battle Frontier with the controls free. Its own places past
    Hoenn's (0xD1 to 0xDD) aren't on its map: there HOME, the HUD and MAP show the place's own map (AREA) alone, and
    elsewhere MAP opens on it first (`regionMapAt`, `areaMapFirst`). Left out: NEXT BOSS (its story's order isn't known), the
    card, bag USE / GIVE / TAKE, BIKE / ROD, FREE FLIGHT and AREA's forms.
138. Fire of Sky v1.0.3 (`NATIVE_FIRE_OF_SKY`, `GameKind.FIRE_OF_SKY`, 2026-12-19; sha1 `b9a94b4d…`, CRC32 `989e7d4b`):
    pokeemerald-expansion 1.13.4 (32 MB BPEE, gcc with link-time optimization, so its EWRAM and code sit in an order of their
    own; no source), on Light and Shadow's path (note 137): its names, its Shadow type and its chart read from the ROM
    (`FIRE_OF_SKY_ROM_TEXT`). No save of its own existed, so a new game was played headless, its party, bag and Pokédex given by
    the game's own script commands, then saved in game. Battle input: the cursors walked by the D-pad and written (a written move
    cell + A used that move), the four handlers read at the action menu, moves, bag and party (a wild battle and a three-Pokémon
    trainer), the switch on its two-column grid (A, SHIFT sent slot 3 in). No target handler: a double battle stops dead in the
    game itself, and its story has none. EXPAND by Wishes of Tomorrow's recipe (note 90), triple-layer metatiles: 440 of 440 map
    and 1099 of 1099 battle frames exact, from TOWN SQUARE and from the MOUNTAIN PATH, far-off people drawn. PC anywhere is
    special 63. **FLY isn't the game's own, so there's no button**: its story is 12 maps (group 35 and 34.0) whose scripts hand out
    no HM and no badge and mark no town visited, and with Fly taught by hand its party menu answers that a new badge is needed.
    WILD ENCOUNTERS and the code helpers (INSTANT TEXT, REUSABLE TMS, NO HMS NEEDED...) don't find their code in this build.
    STEADY music has a song call of its own shape there (`M4aSongs`: 0x0817E7CC, gSongTable 0x08ED39AC; song 350 played through it
    headless). Battle INFO's damage ranges were held against the game: ten plain hits of one move all inside the range, the one past
    it called a critical hit (`ExpansionMoveFactsTest`).
    Its places took over Hoenn's section numbers and its PokéNav still shows Emerald's Hoenn map with their names on Hoenn's
    spots (opened headless), which isn't its world: left out, so MAP is the place's own map (AREA), the player on it a
    red arrow of ours (`PlayerArrow`: its hero is its own, so no head of ours fits). The bike and surf flags are read (gPlayerAvatar, 0x260 past gObjectEvents), never seen set. Left out: NEXT BOSS (its story hasn't
    been followed), the card, bag USE / GIVE / TAKE.
139. Wild Indigo v1.0.2 (`NATIVE_WILD_INDIGO`, `GameKind.WILD_INDIGO`, 2026-12-19; sha1 `f6229466…`, CRC32 `21f7c396`):
    pokeemerald-expansion 1.16.0 (32 MB BPEE, gcc, no source), on Light and Shadow's path (note 137): its names read from the ROM
    (`WILD_INDIGO_ROM_TEXT`), Pokémon of its own among them. No save of its own existed, so a new game was played headless, its party,
    bag and Pokédex given by the game's own script commands, then saved in game (a reloaded save always starts aboard the SHIP).
    Battle input: the cursors walked by the D-pad and written (a written move cell + A used that move), the five handlers read at
    the action menu, moves, bag, party and target screens (a wild battle, a double and a three-Pokémon trainer), the switch on
    Emerald's list (A, SHIFT sent slot 1 in). Its fourth command says Scan in a wild battle and gets away all the same: RUN. EXPAND
    by Wishes of Tomorrow's recipe (note 90): 440 of 440 map and 1133 of 1133 battle frames exact, from the SHIP and from the
    TWILIGHT PLATEAU (its walks differ with the clock: on some, a few frames differ only in the game's own stale column at the
    screen's edge, which `widecheck` doesn't count). Its object events are 0x28 bytes, 4 more than any other game's (`pk_wide.c`'s `objectMem` puts them in the
    usual shape), and the far-off ones aren't drawn (most are roaming Pokémon, whose graphics ids aren't in the graphics table).
    WILD ENCOUNTERS: the switch 0x02037648, 3,900 frames of pacing in grass with none from it, a battle in the first steps without
    it; **the Pokémon you see walking about still start a battle when they touch you** (the engine's overworld encounters, not its
    grass roll). Its Oxygen gauge (8 x 2 tiles on BG0 at the top right, up all the time away from the SHIP) read as an open window and
    stopped AUTO-RUN and the HUD outdoors: `pk_wide.c`'s `oxygenTile` leaves it out (253 of 253 frames walked on the TWILIGHT PLATEAU
    read as the free field, START and text boxes still as themselves), and the HUD's corners keep off it (`fieldGaugeRect`). PC
    anywhere is special 63: its world has one PC tile group, in the MYSTERIOUS CAVE (map 77.11, opened there headless), and a catch
    with a full party sends a Pokémon to it from the first battle on. **FLY isn't the game's own, so there's no button**: no script of its world (groups 75 to
    77) hands out the HM or marks a place visited, and with Fly taught by hand its party menu says it can't be used here. INSTANT
    TEXT, NO HMS NEEDED, EXP SHARE and LOW HP BEEP find their code in the ROM (not played through here); REUSABLE TMS doesn't. Its
    PokéNav still shows Emerald's Hoenn map, the SHIP in the middle of it (opened headless), which isn't its world: left out, so
    MAP is the place's own map (AREA). Left out: NEXT BOSS (its story hasn't been followed), the
    card, bag USE / GIVE / TAKE.
140. Battle buttons in GBA double battles (2026-12-21): the DS doubles' interface (`BattleInput.doubles` / `targetScreen` /
    `selectTarget`, the shared `TargetPicker`) on the original GBA games: retail FireRed, LeafGreen, Ruby, Sapphire and
    Emerald, every language and their randomized builds (`retailRom`) whose battle buttons carry action / move cursors and
    a target handler (`knownCursorAddrs` + `handleInputChooseTarget`), and the hacks played headless in a double
    (`gen3DoublesRuleFor`, by config identity: the rest stay off, their engines may offer other boxes). The target screen's cursor (gMultiUsePlayerCursor) is found in the
    handler's own literal pool (`TargetCursor.find`: the IWRAM word it loads most, 5+ times and twice the next; Emerald
    0x03005D74, FireRed rev 1 0x03004FF4, Ruby / Sapphire rev 1 0x03004344, as the decomps' symbols; every retail cart here
    finds one; a config's `targetCursor` names it where gcc's code doesn't load it plainly). The original games open that screen
    only for a move with one target and let it reach every battler but the chooser, the chooser too for a move that may hit
    its user (gBattleMoves' target byte, +6, bit 2: the table found from the handler's pool word whose second record is
    POUND's, `TargetCursor.moveTable`), so `gen3TargetScreen` lights both foes and the partner (and the user then), never
    together (a spread move's pick goes straight on). A box is steered with RIGHT until the cursor reads its battler, then A (one it can't reach in 6
    presses is left to the player); on the second battler's action menu RUN is BACK (B: the game's cancel to the first).
    POKéMON keeps the companion's party list (the game's switch works in a double, headless on Emerald), without the one the
    first Pokémon already makes way for (gBattleStruct's `monToSwitchIntoId[0]`, 6 for none, read while battler 2 chooses).
    With the first one down RUN stays RUN: there's nothing to go back to. Checked headless,
    the save's own team each time: Emerald (TATE&LIZA, `emerald_double_battle` / `emerald_double_target` fixtures, cursor
    1 -> 0 -> 3 from battler 2, RIGHT, RIGHT + A on battler 3, which fainted), FireRed rev 1 (the twins ELI & ANNE,
    `firered_double_target.txt`: 1 -> 2 -> 3 from battler 0, RIGHT, RIGHT + A and the foe on the left fainted; B on
    battler 2's menu back to battler 0's) and Sapphire rev 1 (TATE&LIZA, `sapphire_double_target.txt`: the move aimed at
    battler 3, the game naming that foe). LeafGreen, Ruby, the other revisions and languages run the same code, unplayed.
    The hacks (2026-12-21; `HackDoublesTest` over each one's `*_double_target` fixture, stopped at battler 0's target
    screen: the sampler hands out the handler and rule, the cursor on battler 1): on retail's handler (`Gen3TargetRule.RETAIL`)
    Light Platinum+ and its 2026-07-25 update (Ruby rev 0's code, DEZ & LUKE: A on battler 3 hit it), the Sapphire hack in
    note 99 (GABBY & TY: battler 3 fainted, battler 1 untouched), Elysium Part B and FireRed & LeafGreen+ (FireRed rev 0's,
    on a retail FireRed save: JIM & LARA, ELI & ANNE, battler 3 fainted; on Elysium a may-hit-the-user move walked all four);
    on CFRU's own handler (`Gen3TargetRule.CFRU`, 0x0947D6ED, FireRed's cursor named by the config) Rhythm v1.7.1 (Nina &
    Josh: battler 3 hit; a one-target move walks the three others, a may-hit-the-user one only battlers 0 and 2, starting on
    the user; the other target kinds open no screen). Every one: RIGHT walks 1 -> 2 -> 3 -> 1, B on battler 2's action menu
    back to battler 0's. Left off: Elysium Part A (no save of its own takes it past its intro), Pisces and R.O.W.E. (cursor
    found, no save here), the gcc / expansion builds whose handler keeps the cursor in a register (Unbound, Amethyst,
    Heart and Soul, Modern Emerald, Gen 3 Evolved, Emerald Ex, SoulGold, Ceruleum; their engines also offer other boxes,
    unplayed), the games without battle cursors, and Ghost Grey (blocked).
141. Pokémon Conquest (`GameKind.CONQUEST`, 2026-12-19; `VPYT` rev 0 and 1, `VPYP`, `VPYJ`; docs/DEVELOPMENT.md's "Pokémon
    Conquest"): a strategy game with armies and kingdoms, so every column about walking, wild encounters or party battles is
    n/a. Its tabs are its own: ARMY, MAP, LINKS, ITEMS, GOALS and, in a battle, BATTLE (both sides' HP and what the picked
    Pokémon deals and takes). It's played on the DS's lower screen, so the Android app makes that the main picture, touched
    directly, with the companion in the other's place (`pk_nds_main_first`), on all three DS cores. EXPAND (melonDS and
    BananaDS) fills the sides of the Ransei and kingdom maps, the story scenes and the battlefields; the title, the lists and
    the other full pages keep the game's 4:3 over the blurred picture. The middle isn't checked exact: `widecheck` finds the
    2D the game lays over its 3D (a0 480 of 1,388 samples apart). Checked headless and on an emulator with the player's saves
    (the US cart; Europe and Japan by their own new game and `conquest_ja`). Left out: the damage numbers don't count height,
    facing or stat changes; which legendary Pokémon show up when isn't listed; on iPhone and iPad both screens stay as the DS
    has them; the Windows, Linux and Mac cores play it without a companion or EXPAND.
142. Azul Agua (beta 1.4, the multilingual build: English, Spanish and Portuguese in one ROM; 2026-12-26; sha1 `7f557088…`):
    FireRed rev 0 rebuilt with Kanto's map sections and FireRed's species, moves and item ids, so it runs as FireRed with
    FireRed's names at addresses of its own (`NATIVE_AZUL_AGUA`). Its key is at SaveBlock2 +0xF24, its items are 80-byte
    records, its dex entries name their category by an id into a table (`PokedexTables.entryCategoryNames`) and its seen bits
    start at +0x5D. One-press picks, headless in a wild battle on a save of its own: a written move cell + A took 1 PP off
    that move for each of three moves; written action cells + A opened FIGHT, BAG and POKéMON, and RUN ran. The companion's
    text is English whatever language the game is set to. Left off: the POKéMON switch (no gPartyMenu found), the target
    screen in double battles, EVOLVE in the dex (its evolutions aren't FireRed's rows), footprints, the guide, the card and
    everything that calls the game's code. The save editor turns its saves away. No RAM fixture is in the fixtures checkout.
