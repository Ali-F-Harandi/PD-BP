# HG-Engine ROM hacks in general

Status: planned (2026-11-30). Not started.

Today each hg-engine hack is its own entry (Heartfelt Gold, Origin HeartGold: docs/DEVELOPMENT.md's sections, their own
`*.matches` checks and table readers). Many more hacks are built on hg-engine (Mirror Gold, Hardlove Gold, Iridium,
Garbage Gold, Mythic Silver, HeartGold Generations, Golden Shield, Shadows of Time and others). This plan recognises the
engine itself and reads every hack built on it from its own cart, so a new one works without a per-hack entry.

## Detection

hg-engine leaves fingerprints a plain HeartGold doesn't have: its grown ARM9 (Heartfelt Gold's 0x111EF8), its added
overlays and NARCs (the species past 493 in `/a/0/0/2`, forms tables), its battle engine's overlay. A
`HgEngine.matches(cart)` from those, US base first (Heartfelt Gold's case), then the Japanese base (Origin's).
Unknown builds stay unmapped rather than guessed: the engine check only enables what the cart's own data proves.

## What's read from the cart (generalised from Heartfelt Gold / Origin)

- Species ids and the National Dex map (`speciesOf` / `nationalOf`), forms, names, types (Fairy 9), the type chart from
  the battle overlay, learnsets, evolutions (hg-engine's methods past 26), abilities (the ninth bit), items and their
  descriptions (also after the engine's own items), trainer teams with level scaling shown as "?".
- The RAM: hg-engine keeps the US / JP RAM layouts of its base, so the field reads, EXPAND, FLY, PC and WILD come from
  the base game's tables, as for Heartfelt Gold. Anything that moved is checked headless per base, not per hack.
- The save editor: hg-engine's records (`Gen4GameData.hgEngine`) already decode; generalise the family check.

## Steps

1. Collect hacks (the user's ROMs): which base each is on, ARM9 sizes, the NARC sizes that differ.
2. `HgEngine.matches` + a common cart reader (from `HeartfeltGold.kt` / `OriginHeartGold.kt`), the two existing hacks
   moved onto it with their tests unchanged.
3. Each new hack: boot headless, check PARTY / BAG / DEX / BATTLE, add its row to docs/ROM_FEATURES.md and the
   website's list only once checked.

## Risks

- hg-engine versions differ (older ones: the changelog's "earlier versions" group); keep a version probe per table.
- Hacks that also change the RAM layout (rare) fall back to plain support with the companion off.
