#!/usr/bin/env python3
"""Rewrites a retail FireRed / LeafGreen save in Pokémon FireRed Reignited v2.19.5's save layout - how the
`firered_reignited*` fixtures boot a retail FireRed save (there is no Reignited save on hand; the retail one
loads as is, but with everything past the Items pocket read from the wrong places).

    scripts/convert_save_firered_reignited.py <firered.sav> <out.sav>

Reignited is pokefirered rebuilt with agbcc (Bruhcation/pokefireredlegacy at tag V2.19.5 builds the release
byte for byte), so every offset below is `offsetof` from its headers against pret's:

    0x0310  Items           120 slots (retail 42): +0x138 from here on
    0x07D8  objectEvents    ObjectEvent.graphicsId a u16 at +4 (retail a u8 at +5), spriteId at +0x23 (retail +4)
    0x0A18  templates       ObjectEventTemplate: localId, kind, u16 graphicsId at +2 (retail: localId, graphicsId, kind)
    0x1438  questLog        its QuestLogObjectEvent's graphicsId grew to a u16: the scenes are cleared (no recap)
    0x30B4  daycare         offspringPersonality a u32 (retail u16): the struct is 4 bytes longer
    0x35DC  ramScript       retail's unused_348C[0x190] is 0x18 bytes here: -0x40 against retail from here on
    0x3D28  registered items (its SELECT menu), new: zeroed
    size 0x3D6C (retail 0x3D68)

SaveBlock2 and the PC are retail's. Both save slots are written from the newer one. The input is never written to.
"""
import struct
import sys

SECTOR, DATA, FOOTER, SIGNATURE = 0x1000, 0xF80, 0xFF4, 0x08012025
OLD_SB1, NEW_SB1, SB2 = 0x3D68, 0x3D6C, 0xF24


def convert_object_event(o):
    n = bytearray(o)
    n[4:6] = struct.pack("<H", o[5])   # graphicsId
    n[0x23] = o[4]                      # spriteId
    return bytes(n)


def convert_template(o):
    n = bytearray(o)
    n[1] = o[2]                         # kind
    n[2:4] = struct.pack("<H", o[1])    # graphicsId
    return bytes(n)


def convert_sb1(o):
    n = bytearray(NEW_SB1)
    n[0:0x310] = o[0:0x310]
    n[0x310:0x310 + 42 * 4] = o[0x310:0x3B8]                     # Items, 42 of 120 slots
    n[0x4F0:0x4F0 + (0x2F18 - 0x3B8)] = o[0x3B8:0x2F18]          # Key Items .. additional phrases
    for i in range(16):                                          # object events
        a = 0x6A0 + 0x24 * i
        n[0x7D8 + 0x24 * i:0x7FC + 0x24 * i] = convert_object_event(o[a:a + 0x24])
    for i in range(64):                                          # object event templates
        a = 0x8E0 + 0x18 * i
        n[0xA18 + 0x18 * i:0xA30 + 0x18 * i] = convert_template(o[a:a + 0x18])
    n[0x1438:0x1438 + 4 * 0x668] = bytes(4 * 0x668)              # quest log scenes
    n[0x30B4:0x30B4 + 0x118] = o[0x2F80:0x3098]                  # daycare mons
    n[0x31CC:0x31D0] = struct.pack("<I", struct.unpack_from("<H", o, 0x3098)[0])
    n[0x31D0] = o[0x309A]                                        # step counter
    n[0x31D4:0x31D4 + (0x348C - 0x309C)] = o[0x309C:0x348C]      # gift ribbons .. mystery gift
    n[0x35DC:0x35DC + (OLD_SB1 - 0x361C)] = o[0x361C:OLD_SB1]    # ram script .. trainer tower
    assert n[0x1018:0x1018 + 0x120] == o[0xEE0:0xEE0 + 0x120]   # flags
    assert n[0x1138:0x1338] == o[0x1000:0x1200]                  # vars
    return bytes(n)


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    b = bytearray(open(sys.argv[1], "rb").read())
    newest = {}
    for slot in range(2):
        for s in range(14):
            o = (slot * 14 + s) * SECTOR
            sid, _, sig, counter = struct.unpack_from("<HHII", b, o + FOOTER)
            if sig == SIGNATURE and sid <= 4:
                newest.setdefault(slot, {})[sid] = o
                newest[slot]["counter"] = counter
    best = max(newest, key=lambda s: newest[s]["counter"])
    sec = newest[best]
    sb2 = bytes(b[sec[0]:sec[0] + SB2])
    sb1 = convert_sb1(b"".join(bytes(b[sec[i]:sec[i] + DATA]) for i in range(1, 5))[:OLD_SB1])
    chunks = {0: sb2, **{i: sb1[(i - 1) * DATA:i * DATA] for i in range(1, 5)}}
    for slot, ids in newest.items():
        counter = sec["counter"] - (slot != best)
        for sid in range(5):
            o, data = ids[sid], chunks[sid]
            b[o:o + DATA] = data + bytes(DATA - len(data))
            total = sum(struct.unpack_from(f"<{len(data) // 4}I", data)) & 0xFFFFFFFF
            struct.pack_into("<HHII", b, o + FOOTER, sid, ((total >> 16) + total) & 0xFFFF, SIGNATURE, counter)
    open(sys.argv[2], "wb").write(b)
    print(f"wrote {sys.argv[2]}: SaveBlock1 {len(sb1):#x}, SaveBlock2 {len(sb2):#x}")


if __name__ == "__main__":
    main()
