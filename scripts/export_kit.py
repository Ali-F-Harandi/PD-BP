#!/usr/bin/env python3
"""Writes a built-in config (gamedata/gen3/) out as a game kit's kit.toml (docs/plans/game-kits.md): a start for a kit
author, or for an official kit of a build the app will learn in its next release.

    python3 scripts/export_kit.py <config key> --id <kit id> --title <game title> --engine firered|emerald
                                  (--sha1 <hex> | --crc32 <hex>)... [--size <bytes>] [--code BPEE] [--out <dir>]

The [config] table is the config's own lines (its `base` kept, its records spelled out as [config.<field>] tables),
so the kit reads back as the very same config (KitRoundTripTest checks every one). A blocked game's config isn't
exported.
"""
import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import gen_gamedata as g  # noqa: E402


def toml_value(v):
    if isinstance(v, bool):
        return "true" if v else "false"
    if isinstance(v, int):
        return getattr(v, "raw", None) or str(int(v))
    if isinstance(v, str):
        return f"'{v}'" if "'" not in v and "\n" not in v else '"' + v.replace("\\", "\\\\").replace('"', '\\"') + '"'
    if isinstance(v, list):
        return "[" + ", ".join(toml_value(x) for x in v) + "]"
    if isinstance(v, dict):
        return "{ " + ", ".join(f"{k} = {toml_value(x)}" for k, x in v.items()) + " }"
    raise ValueError(v)


def tables(name, base, entries):
    lines = [f"[{name}]"] + ([f"base = {toml_value(base)}"] if base else [])
    subs = []
    for key, value, *_ in entries:
        if isinstance(value, dict) and "record" in value:
            subs += [""] + tables(f"{name}.{key}", value["base"], value["entries"])
        else:
            lines.append(f"{key} = {toml_value(value)}")
    return lines + subs


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("config")
    ap.add_argument("--id", required=True)
    ap.add_argument("--name")
    ap.add_argument("--author", default="PokeDaisy")
    ap.add_argument("--version", type=int, default=1)
    ap.add_argument("--title", required=True)
    ap.add_argument("--engine", choices=["firered", "emerald"], required=True)
    ap.add_argument("--sha1", action="append", default=[])
    ap.add_argument("--crc32", action="append", default=[])
    ap.add_argument("--size", type=int)
    ap.add_argument("--code")
    ap.add_argument("--out", default=".")
    a = ap.parse_args()
    schema = g.load_schema(g.CONFIG_SCHEMA)
    configs = g.load_configs(schema)
    if a.config not in configs:
        sys.exit(f"export_kit: no config {a.config}")
    if a.config in g.blocked_keys(configs):
        sys.exit(f"export_kit: {a.config} is a blocked game's")
    if not a.sha1 and not a.crc32:
        sys.exit("export_kit: name the game by --sha1 or --crc32")
    c = configs[a.config]
    out = ["format = 1", "", "[kit]", f"id = {toml_value(a.id)}", f"name = {toml_value(a.name or a.title)}",
           f"author = {toml_value(a.author)}", f"version = {a.version}", "", "[game]", f"title = {toml_value(a.title)}",
           f"engine = '{a.engine}'"]
    if a.code:
        out.append(f"code = '{a.code}'")
    if a.sha1:
        out.append(f"sha1 = {toml_value(a.sha1)}")
    if a.crc32:
        out.append(f"crc32 = {toml_value(a.crc32)}")
    if a.size:
        out.append(f"size = {a.size}")
    out += [""] + tables("config", c["base"], c["entries"])
    os.makedirs(a.out, exist_ok=True)
    path = os.path.join(a.out, "kit.toml")
    open(path, "w", encoding="utf-8").write("\n".join(out) + "\n")
    print(f"export_kit: {a.config} -> {path}")


if __name__ == "__main__":
    main()
