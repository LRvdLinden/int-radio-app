#!/usr/bin/env python3
"""Offline tests voor tools/station_names.py (sleutel "n" van de icoontabellen, build 52 §1) en de optie
--names van tools/merge_icon_tables.py. Geen netwerk.

    python3 tools/test_station_names.py
"""
import json, os, sys, tempfile, unittest
from datetime import date

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import merge_icon_tables as mt  # noqa: E402
import station_names as sn  # noqa: E402
from station_names import normalize_station_name as norm  # noqa: E402

A = 'https://is1-ssl.mzstatic.com/image/thumb/a/256x256bb.png'
B = 'https://play-lh.googleusercontent.com/b=s256'
C = 'https://www.example.nl/apple-touch-icon.png'


class Normalize(unittest.TestCase):
    def test_spec_examples(self):
        self.assertEqual(norm('Qmusic Non-Stop'), 'qmusicnonstop')
        self.assertEqual(norm('Radio 538'), '538')
        self.assertEqual(norm('NPO Radio 2'), 'npo2')

    def test_accents(self):
        self.assertEqual(norm('Radio España'), 'espana')
        self.assertEqual(norm('Radio Españа'), 'espanа')  # laatste letter Cyrillisch: blijft een letter
        self.assertEqual(norm('Ö1'), 'o1')
        self.assertEqual(norm('Ràdio Estel'), 'estel')  # accent weg, daarna is "radio" een stopwoord
        self.assertEqual(norm('Café Crème FM'), 'cafecreme')
        self.assertEqual(norm('RTÉ Radio 1'), 'rte1')
        self.assertEqual(norm('Ｒａｄｉｏ ５３８'), '538')  # NFKD: breedteletters → ASCII

    def test_separators_and_case(self):
        self.assertEqual(norm('  SKY   radio  '), 'sky')
        self.assertEqual(norm('100% NL'), '100nl')
        self.assertEqual(norm('Radio_10 | Live!'), '10')
        self.assertEqual(norm('Het Is Live'), 'is')
        self.assertEqual(norm('The Voice'), 'voice')
        self.assertEqual(norm('Radioland'), 'radioland')  # alleen losse woorden weg
        self.assertEqual(norm('Радио Рекорд'), 'радиорекорд')
        self.assertEqual(norm('ラジオ 日本'), 'ラシオ日本')  # NFKD: dakuten is een combining mark

    def test_only_stopwords_kept(self):
        self.assertEqual(norm('Radio FM'), 'radiofm')
        self.assertEqual(norm('The Radio'), 'theradio')
        self.assertEqual(norm('Live'), 'live')

    def test_empty(self):
        for s in ('', None, '---', '★★★', '   '):
            self.assertEqual(norm(s), '')


class NameMap(unittest.TestCase):
    def test_unique_ambiguous_short(self):
        u = {'1': A, '2': A, '3': B, '4': C, '5': A, '6': B, '7': C}
        names = {'1': 'Radio 538', '2': 'RADIO 538 ', '3': 'Sky Radio', '4': 'Sky Radio FM',
                 '5': 'Radio X', '6': '---', '7': 'Onbekend'}
        n = sn.build_name_map(u, names)
        self.assertEqual(n['538'], A)          # twee uuids, zelfde logo → één sleutel
        self.assertNotIn('sky', n)             # twee logo's → ambigu, weg
        self.assertNotIn('x', n)               # korter dan 2 tekens
        self.assertEqual(n['onbekend'], C)
        self.assertEqual(set(n), {'538', 'onbekend'})

    def test_missing_names(self):
        self.assertEqual(sn.build_name_map({'1': A}, {}), {})

    def test_rebuild_without_names_keeps_n(self):
        tables = {'NL': {'u': {'1': A}, 'n': {'radio538': B}}}
        sn.rebuild_tables(tables, {})
        self.assertEqual(tables['NL'], {'u': {'1': A}, 'n': {'radio538': B}})

    def test_union_old_and_new_keys_nl(self):
        # apps t/m build 51 zoeken met de oude sleutel (norm_key), nieuwe apps met de SPEC-sleutel: beide moeten werken
        npo2 = 'https://www.nporadio2.nl/android-chrome-256x256.png'
        tables = {'NL': {'u': {'n1': npo2, 'n2': npo2, 's1': A, 's2': B, 'q': C},
                         'n': {'oldonly': A, 'qmusic': B, 'sky': C}}}
        names = {'n1': 'NPO Radio 2', 'n2': 'NPO Radio 2 Soul & Jazz', 's1': 'Sky Radio', 's2': 'Sky Radio FM',
                 'q': 'Qmusic'}
        sn.rebuild_tables(tables, names)
        n = tables['NL']['n']
        self.assertEqual(n['nporadio2'], npo2)        # oude sleutel
        self.assertEqual(n['npo2'], npo2)             # nieuwe sleutel
        self.assertEqual(n['nporadio2souljazz'], npo2)
        self.assertEqual(n['npo2souljazz'], npo2)
        self.assertEqual(n['oldonly'], A)             # oude items blijven
        self.assertEqual(n['qmusic'], C)              # botsing: nieuwe waarde wint
        self.assertNotIn('sky', n)                    # ambigue nieuwe sleutel blijft weg (ook als hij er stond)
        self.assertEqual(n['skyradio'], A)            # oude sleutels van beide Sky-zenders blijven
        self.assertEqual(n['skyradiofm'], B)
        self.assertEqual(tables['NL']['u'], {'n1': npo2, 'n2': npo2, 's1': A, 's2': B, 'q': C})

    def test_legacy_key_matches_make_station_icons(self):
        import make_station_icons as ms
        for s in ('NPO Radio 2', 'Radio España', 'Qmusic Non-Stop', '100% NL'):
            self.assertEqual(sn.legacy_key(s), ms.norm_key(s))
        self.assertEqual(sn.legacy_key('NPO Radio 2'), 'nporadio2')


class Fetch(unittest.TestCase):
    def test_fetch_keeps_old_name_and_skips_fresh(self):
        today = date.today().isoformat()
        items = {'fresh': {'n': 'Fresh FM', 'c': 'NL', 'd': today},
                 'gone': {'n': 'Old Name', 'c': 'NL', 'd': '2020-01-01'}}
        asked = []

        def lookup(chunk):
            asked.extend(chunk)
            return [{'stationuuid': 'new', 'name': '  Radio   538 ', 'countrycode': 'nl'}]
        got = sn.fetch_names({'fresh', 'gone', 'new'}, items, lookup=lookup, delay=0, log=lambda *_: None)
        self.assertEqual(got, 1)
        self.assertEqual(sorted(asked), ['gone', 'new'])
        self.assertEqual(items['new'], {'n': 'Radio 538', 'c': 'NL', 'd': today})
        self.assertEqual(items['gone'], {'n': 'Old Name', 'c': 'NL', 'd': today})

    def test_fetch_error_is_not_fatal(self):
        items = {}

        def boom(chunk):
            raise OSError('down')
        self.assertEqual(sn.fetch_names({'a'}, items, lookup=boom, delay=0, log=lambda *_: None), 0)
        self.assertEqual(items, {})


class MergeWithNames(unittest.TestCase):
    def test_tables_names_option(self):
        with tempfile.TemporaryDirectory() as d:
            ex, sd, out = (os.path.join(d, x) for x in ('ex', 'site', 'out'))
            mt.write_dir({'NL': {'u': {'1': A, '2': C}, 'n': {'radio538': A}},
                          '_world': {'u': {'w': B}, 'n': {}}}, ex)
            mt.write_dir({'NL': {'u': {'3': B}, 'n': {'oldstyle': B}}}, sd)
            names = os.path.join(d, 'names-cache.json')
            mt.save_items(names, {'1': {'n': 'Radio 538', 'd': '2026-12-10'},
                                  '2': {'n': 'Sky Radio', 'd': '2026-12-10'},
                                  '3': {'n': 'Sky Radio 101 FM', 'd': '2026-12-10'},
                                  'w': {'n': 'The World Live', 'd': '2026-12-10'}})
            mt.main(['tables', '--existing', ex, '--site', sd, '--out', out, '--names', names])
            got = mt.load_dir(out)
            self.assertEqual(got['NL']['u'], {'1': A, '2': C, '3': B})
            self.assertEqual(got['NL']['n'], {'538': A, 'radio538': A, 'sky': C, 'skyradio': C, 'sky101': B,
                                              'skyradio101fm': B, 'oldstyle': B})
            self.assertEqual(got['_world']['n'], {'world': B, 'theworldlive': B})
            with open(os.path.join(out, 'NL.json'), encoding='utf-8') as fh:
                raw = fh.read()
            self.assertNotIn('\n', raw)
            self.assertNotIn(': ', raw)
            self.assertEqual(json.loads(raw)['n']['538'], A)

    def test_tables_names_missing_file_keeps_previous_n(self):
        with tempfile.TemporaryDirectory() as d:
            ex = os.path.join(d, 'ex')
            mt.write_dir({'NL': {'u': {'1': A}, 'n': {'538': A}}}, ex)
            mt.main(['tables', '--existing', ex, '--out', ex, '--names', os.path.join(d, 'nope.json')])
            self.assertEqual(mt.load_dir(ex)['NL'], {'u': {'1': A}, 'n': {'538': A}})


if __name__ == '__main__':
    unittest.main(verbosity=1)
