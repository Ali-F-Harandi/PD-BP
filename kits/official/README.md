# Official game kits

Kits we publish between releases (docs/plans/game-kits.md): one folder per kit, its `kit.toml` and pictures, and
`index.toml` here for the list's own settings (revoked versions, the release a kit's game is built into).
`scripts/publish_kits.py` signs each kit and the list with the owner's key and, with `--upload`, puts them on
dl.pokedaisy.com/kits/v1/, where the app's OFFICIAL KITS AUTO reads them. Only the owner can run it: the keys are theirs
(`~/.config/pokedaisy/kit-signing/`). An official kit is our own support, so the rules for a game in the app apply: no
blocked game (the signing refuses one), and no kit pitched to a ROM hack's team.

Published so far: `hyper-emerald/` (Hyper Emerald Lost Artifacts v5.7, two builds).

```toml
# kits/official/index.toml
revoked = ['official.some-game:2']   # versions to take off every device

[retired]
'official.some-game' = '1.8.0'       # the release that has its game built in: the app drops the kit from then on
```
