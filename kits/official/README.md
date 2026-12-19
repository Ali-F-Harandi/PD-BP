# Official game kits

Kits we publish between releases (docs/plans/game-kits.md): one folder per kit, its `kit.toml` and pictures, and
`index.toml` here for the list's own settings (revoked versions, the release a kit's game is built into).
`scripts/publish_kits.py` signs each kit and the list with the owner's key and, with `--upload`, puts them on
dl.pokedaisy.com/kits/v1/, where the app's OFFICIAL KITS AUTO reads them. Only the owner can run it: the keys are theirs
(`~/.config/pokedaisy/kit-signing/`). An official kit is our own support, so the rules for a game in the app apply: no
blocked game (the signing refuses one), and no kit pitched to a ROM hack's team.

Published so far: `hyper-emerald/` (Hyper Emerald Lost Artifacts v5.7: its first release, bugfix 2, EN+QoL and EN+QoL 2.0; version 3 with the first release is ready to sign). Ready to sign, each until the release
after 1.7.1 reads its game by itself (`[retired]`): `journey/` (Journey v1.0.3, 1.7.0 on), `boundless-black2/` (Boundless
Black 2's Definitive Edition and Overworld Encounters builds and v1.0.10, 1.7.1 on) and `super-mariomon/` (Super Mariomon v1.4.2, 1.7.1 on:
`[minApp]`).

A new Boundless Black 2 build: `python3 scripts/boundless_kit.py ROM.nds --version v1.1.1 --play SAVE.sav --add
kits/official/boundless-black2` finds its tables, plays it headless and adds its `[build.<name>]`, one version up; then
publish. It's for 1.7.1's players: from 1.7.2 the app finds the same by itself, which is why the kit stays retired there.

```toml
# kits/official/index.toml
revoked = ['official.some-game:2']   # versions to take off every device

[minApp]
'official.some-game' = '1.7.1'       # the lowest app it's for (1.7.0 when left out)

[retired]
'official.some-game' = '1.8.0'       # the release that has its game built in: the app drops the kit from then on
```
