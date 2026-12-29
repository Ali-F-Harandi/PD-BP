#!/usr/bin/env python3
"""Tests for gen_area_maps.py's marker numbers: the ball-script rule, the merge into area_maps.toml, and the Kotlin extras.
Synthetic data only.

    python3 scripts/test_gen_area_maps.py [-v]
"""
import os
import sys
import unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import gen_area_maps as G  # noqa: E402

TOML = (
    '# header\n'
    '# more header\n'
    '\n'
    '[rom.aaaaaaaa]\n'
    'name = "One.gba"\n'
    'mapGroups = 0x08000000\n'
    'metatileMask = 0x3FF\n'
    '\n'
    '[rom.bbbbbbbb]\n'
    'name = "Two.gba"\n'
    'mapGroups = 0x08000010\n'
    'itemBallScript = 0x08123456\n'
    'hiddenFlagBase = 500\n'
    'hiddenIdWide = true\n'
    'metatileMask = 0x3FF\n'
    '\n'
    '# Not yet (scripts/gen_area_maps.py --scan says why):\n'
    '#   Three.gba: why\n'
)
CLASSIC = bytes([0x1A, 0, 0x80, 5, 0, 0x1A, 1, 0x80, 1, 0, 9, 1])


COUNT = 1000      # an item count nothing in the synthetic objects reaches


def never_classic(script):
    return False


class BallScriptTest(unittest.TestCase):
    def objs(self, script, n, flags=None, word=None):
        return [(script, 1 + i if word is None else word, (flags[i] if flags else 0x200 + i)) for i in range(n)]

    def test_one_qualifying_script_is_picked(self):
        objs = self.objs(0x08100000, 10) + self.objs(0x08200000, 3)
        got, why = G.pick_ball_script(objs, never_classic, COUNT)
        self.assertEqual(got, 0x08100000)

    def test_two_close_qualifying_scripts_pick_none(self):
        objs = self.objs(0x08100000, 10) + self.objs(0x08200000, 9, flags=range(0x300, 0x400))
        got, why = G.pick_ball_script(objs, never_classic, COUNT)
        self.assertIsNone(got)
        self.assertIn('08100000', why)
        self.assertIn('08200000', why)

    def test_a_dominant_script_beats_a_small_one(self):
        objs = self.objs(0x08100000, 50) + self.objs(0x08200000, 10, flags=range(0x300, 0x400))
        got, why = G.pick_ball_script(objs, never_classic, COUNT)
        self.assertEqual(got, 0x08100000)
        self.assertIn('08200000', why)
        # Four times as many is not enough.
        got, _ = G.pick_ball_script(self.objs(0x08100000, 40) + self.objs(0x08200000, 10, flags=range(0x300, 0x400)), never_classic, COUNT)
        self.assertIsNone(got)

    def test_berry_like_group_without_flags_is_none(self):
        objs = self.objs(0x08100000, 20, flags=[0] * 20)
        got, why = G.pick_ball_script(objs, never_classic, COUNT)
        self.assertIsNone(got)
        self.assertTrue(why)

    def test_shared_flags_and_classic_scripts_and_small_groups_fail(self):
        # Few distinct flags (an NPC script all sharing one flag).
        self.assertIsNone(G.pick_ball_script(self.objs(0x08100000, 10, flags=[0x300] * 10), never_classic, COUNT)[0])
        # Eight objects need to be there, not seven.
        self.assertIsNone(G.pick_ball_script(self.objs(0x08100000, 7), never_classic, COUNT)[0])
        self.assertEqual(G.pick_ball_script(self.objs(0x08100000, 8), never_classic, COUNT)[0], 0x08100000)
        # A script that is the classic one.
        self.assertIsNone(G.pick_ball_script(self.objs(0x08100000, 10), lambda s: True, COUNT)[0])
        # Every object carrying the same +0xE number is not a ball script.
        self.assertIsNone(G.pick_ball_script(self.objs(0x08100000, 10, word=5), never_classic, COUNT)[0])
        # Objects with no +0xE value don't count.
        self.assertIsNone(G.pick_ball_script(self.objs(0x08100000, 10, word=0), never_classic, COUNT)[0])

    def test_an_item_id_outside_the_count_rejects_the_script(self):
        # One object of ten carries a +0xE value at the item count: not a ball script, and the run says which.
        objs = self.objs(0x08100000, 9) + [(0x08100000, 50, 0x300)]
        got, why = G.pick_ball_script(objs, never_classic, 50)
        self.assertIsNone(got)
        self.assertIn('08100000', why)
        self.assertIn('50', why)
        self.assertEqual(G.pick_ball_script(objs, never_classic, 51)[0], 0x08100000)

    def test_an_id_past_the_count_in_one_script_leaves_the_other(self):
        good = self.objs(0x08100000, 50)
        bad = [(0x08200000, 900 + i, 0x400 + i) for i in range(10)]
        got, why = G.pick_ball_script(good + bad, never_classic, 100)
        self.assertEqual(got, 0x08100000)
        self.assertIn('08200000', why)

    def test_an_unknown_item_count_picks_none(self):
        got, why = G.pick_ball_script(self.objs(0x08100000, 10), never_classic, None)
        self.assertIsNone(got)
        self.assertEqual(why, 'item count unknown')

    def test_classic_pattern(self):
        self.assertTrue(G.is_classic_ball(CLASSIC))
        self.assertFalse(G.is_classic_ball(CLASSIC[:10] + bytes([2, 0])))
        self.assertFalse(G.is_classic_ball(b'\x00' * 12))


class MergeTest(unittest.TestCase):
    def test_merge_keeps_other_rows(self):
        out, missing = G.merge_markers(TOML, {'aaaaaaaa': dict(itemBallScript=0x08ABCDEF, hiddenFlagBase=1000, hiddenIdWide=False)})
        self.assertEqual(missing, [])
        a, b = TOML.split('[rom.bbbbbbbb]')
        oa, ob = out.split('[rom.bbbbbbbb]')
        self.assertEqual(b, ob)                      # the second section and the tail: byte-identical
        self.assertTrue(oa.startswith(a.rstrip('\n')))
        self.assertIn('itemBallScript = 0x08ABCDEF\n', oa)
        self.assertIn('hiddenFlagBase = 1000\n', oa)
        self.assertIn('hiddenIdWide = false\n', oa)
        # Every other line of the first section is kept in order.
        self.assertEqual([l for l in oa.splitlines() if not l.startswith(G.MARKER_KEYS)], a.splitlines())

    def test_merge_removes_stale_keys(self):
        out, _ = G.merge_markers(TOML, {'bbbbbbbb': {}})
        self.assertNotIn('itemBallScript', out)
        self.assertNotIn('hiddenFlagBase', out)
        self.assertNotIn('hiddenIdWide', out)
        self.assertIn('metatileMask = 0x3FF\n\n# Not yet', out)
        self.assertEqual(out.split('[rom.bbbbbbbb]')[0], TOML.split('[rom.bbbbbbbb]')[0])

    def test_merge_changes_in_place_and_is_stable(self):
        fields = dict(itemBallScript=0x08111111, hiddenFlagBase=500, hiddenIdWide=True)
        once, _ = G.merge_markers(TOML, {'bbbbbbbb': fields})
        self.assertIn('itemBallScript = 0x08111111\n', once)
        self.assertNotIn('0x08123456', once)
        twice, _ = G.merge_markers(once, {'bbbbbbbb': fields})
        self.assertEqual(once, twice)

    def test_merge_keeps_crlf_and_last_section_without_blank(self):
        crlf = TOML.replace('\n', '\r\n')
        out, _ = G.merge_markers(crlf, {'aaaaaaaa': dict(hiddenFlagBase=1000, hiddenIdWide=False)})
        self.assertNotIn('\n', out.replace('\r\n', ''))
        tail = '[rom.cccccccc]\nname = "x"'
        out, _ = G.merge_markers(TOML.split('# Not yet')[0] + tail, {'cccccccc': dict(hiddenFlagBase=500, hiddenIdWide=True)})
        self.assertTrue(out.endswith('name = "x"\nhiddenFlagBase = 500\nhiddenIdWide = true\n'))

    def test_merge_reports_a_crc_with_no_section(self):
        out, missing = G.merge_markers(TOML, {'dddddddd': dict(hiddenFlagBase=500, hiddenIdWide=True)})
        self.assertEqual(out, TOML)
        self.assertEqual(missing, ['dddddddd'])


class KotlinTest(unittest.TestCase):
    ROW = dict(name='X.gba', mapGroups=0x08000000, mapGroupSizes=[1, 2], primaryTiles=512, primaryMetatiles=512,
               primaryPalettes=6, floorNumOff=-1, metatileSize=16, metatileMask=0x3FF)

    def test_extras_when_present(self):
        row = dict(self.ROW, itemBallScript=0x08123456, hiddenFlagBase=500, hiddenIdWide=True)
        text = G.kotlin({'aaaaaaaa': row})
        self.assertIn(', itemBallScript = 0x08123456L, hiddenFlagBase = 500, hiddenIdWide = true)', text)

    def test_narrow_row_has_only_a_base(self):
        text = G.kotlin({'aaaaaaaa': dict(self.ROW, hiddenFlagBase=1000, hiddenIdWide=False)})
        self.assertIn(', hiddenFlagBase = 1000)', text)
        self.assertNotIn('hiddenIdWide', text)
        self.assertNotIn('itemBallScript', text)

    def test_no_extras_when_absent(self):
        text = G.kotlin({'aaaaaaaa': self.ROW})
        for k in G.MARKER_KEYS:
            self.assertNotIn(k, text)
        self.assertIn('0x3FF),', text)


class HiddenTest(unittest.TestCase):
    def test_flags_inside_the_count(self):
        got, why = G.hidden_fields([(5, 0x20, 0x20), (0, 0xFF, 0xFF)], (1000, False), 0x900)
        self.assertEqual(got, dict(hiddenFlagBase=1000, hiddenIdWide=False))
        self.assertEqual(why, '')

    def test_a_flag_at_the_count_is_refused(self):
        got, why = G.hidden_fields([(5, 0, 0x7B0)], (500, True), 0x9A4)
        self.assertEqual(got, {})
        self.assertIn('0x9A4', why)
        self.assertEqual(G.hidden_fields([(5, 0, 0x7AF)], (500, True), 0x9A4)[0]['hiddenFlagBase'], 500)

    def test_a_wide_id_wraps_at_16_bits(self):
        # Monomyth's negative ids: (0xFFA4 + 500) & 0xFFFF = 0x198.
        got, why = G.hidden_fields([(4, 0, 0xFFA4)], (500, True), 0x9C0)
        self.assertEqual(got['hiddenFlagBase'], 500)

    def test_narrow_id_is_a_byte(self):
        self.assertEqual(G.hidden_fields([(5, 0xFF, 0x1FF)], (1000, False), 0x900)[0]['hiddenFlagBase'], 1000)


class CopiedRowTest(unittest.TestCase):
    def test_a_copied_row_carries_no_marker_keys(self):
        sib = dict(primaryTiles=512, metatileMask=0x3FF, markers=dict(itemBallScript=0x08123456, hiddenFlagBase=500, hiddenIdWide=True))
        got = G.copied_tables(sib)
        self.assertEqual(got['primaryTiles'], 512)
        self.assertEqual(G.marker_lines(got.get('markers', {})), [])
        self.assertIn('itemBallScript', sib['markers'])      # the sibling keeps its own


class MarkerNumbersTest(unittest.TestCase):
    ROM = G.Rom(bytes(0x100))

    def test_no_engine_family_writes_no_hidden_fields(self):
        fields, why = G.marker_numbers(self.ROM, {}, None, 'BPEE', 'X.gba', False, 0x900, 500)
        self.assertNotIn('hiddenFlagBase', fields)
        self.assertNotIn('hiddenIdWide', fields)
        self.assertIn('no hidden fields (engine family unknown)', why)

    def test_a_known_family_still_writes_them(self):
        fields, why = G.marker_numbers(self.ROM, {}, 'PK_WIDE_FAMILY_EM', 'BPEE', 'X.gba', False, 0x900, 500)
        self.assertEqual((fields['hiddenFlagBase'], fields['hiddenIdWide']), (500, True))
        self.assertNotIn('no hidden fields (engine family unknown)', why)

    def test_an_unknown_item_count_says_so(self):
        _, why = G.marker_numbers(self.ROM, {}, 'PK_WIDE_FAMILY_EM', 'BPEE', 'X.gba', False, 0x900, None)
        self.assertIn('no itemBallScript (item count unknown)', why)


class FamilyTest(unittest.TestCase):
    def test_a_rom_with_no_expand_row_has_no_family(self):
        self.assertIsNone(G.family_of(1, {}))
        self.assertEqual(G.family_of(1, {1: ('PK_WIDE_FAMILY_MM', [], '')}), 'PK_WIDE_FAMILY_MM')

    def test_scan_still_guesses_for_its_map_numbers(self):
        self.assertEqual(G.engine_guess('BPRE'), 'PK_WIDE_FAMILY_FR')
        self.assertEqual(G.engine_guess('BPEE'), 'PK_WIDE_FAMILY_EM')


class ItemCountTest(unittest.TestCase):
    RECS = {'G1': dict(schema='gen3_guide', mapGroups=0x08000100), 'G2': dict(base='G1')}

    def test_a_count_comes_through_the_guide_record_and_base(self):
        cfgs = {'a': dict(guideTables='G1', itemDescs=dict(base=1, count=447)),
                'b': dict(base='a', guideTables='G2'),
                'c': dict(guideTables='G1', itemDescs=dict(base=1, stride=2)),    # no count: not a count
                'e': dict(guideTables='G1', itemDescs=dict(count=dict(ref='X'))),   # a ref, not a number
                'd': dict(itemDescs=dict(count=9))}                              # no guide record: not linked to a ROM
        self.assertEqual(G.item_counts_from(cfgs, self.RECS), {0x08000100: 447})

    def test_a_guide_record_inside_the_config(self):
        cfgs = {'a': dict(guideTables=dict(base='G1', mapGroups=0x08000900), itemDescs=dict(count=956)),
                'b': dict(guideTables=dict(base='G1'), itemDescs=dict(count=924))}     # the base record's gMapGroups
        self.assertEqual(G.item_counts_from(cfgs, self.RECS), {0x08000900: 956, 0x08000100: 924})

    def test_conflicting_counts_take_the_smaller(self):
        cfgs = {'a': dict(guideTables='G1', itemDescs=dict(count=500)), 'b': dict(guideTables='G2', itemDescs=dict(count=447))}
        self.assertEqual(G.item_counts_from(cfgs, self.RECS), {0x08000100: 447})


class HeaderTest(unittest.TestCase):
    def test_write_toml_header_names_the_marker_keys(self):
        import tempfile
        with tempfile.TemporaryDirectory() as d:
            old, G.TOML = G.TOML, os.path.join(d, 'area_maps.toml')
            try:
                G.write_toml([], [])
                head = open(G.TOML, encoding='utf-8').read()
            finally:
                G.TOML = old
        for key in G.MARKER_KEYS:
            self.assertIn('# %s:' % key, head)


class EngineTest(unittest.TestCase):
    def test_families(self):
        self.assertEqual(G.hidden_numbers('PK_WIDE_FAMILY_FR', 'BPRE'), (1000, False))
        for fam in ('PK_WIDE_FAMILY_EM', 'PK_WIDE_FAMILY_EX', 'PK_WIDE_FAMILY_MM', 'PK_WIDE_FAMILY_EX32'):
            self.assertEqual(G.hidden_numbers(fam, 'BPEE'), (500, True))
        for fam in ('PK_WIDE_FAMILY_RS', 'PK_WIDE_FAMILY_RS_JA', 'PK_WIDE_FAMILY_FR_EX'):
            self.assertIsNone(G.hidden_numbers(fam, 'AXVE'))
        # A Ruby / Sapphire code guessed as Emerald's family (a ROM EXPAND has no row for) gets nothing.
        self.assertIsNone(G.hidden_numbers('PK_WIDE_FAMILY_EM', 'AXVE'))

    def test_primary_palettes(self):
        self.assertEqual(G.primary_palettes('Pokemon SoulGold (v1.2.1).gba', 'PK_WIDE_FAMILY_EX'), 7)
        self.assertEqual(G.primary_palettes('Pokemon Wishes of Tomorrow (v1.3.2).gba', 'PK_WIDE_FAMILY_EX'), 6)
        self.assertEqual(G.primary_palettes('Pokemon - FireRed Version (USA).gba', 'PK_WIDE_FAMILY_FR'), 7)

    def test_no_hidden_flags_names(self):
        self.assertTrue(G.no_hidden_flags('Pokemon Recharged Yellow (v1.9.7).gba'))
        self.assertFalse(G.no_hidden_flags('Pokemon Monomyth (v1.2).gba'))


if __name__ == '__main__':
    unittest.main()
