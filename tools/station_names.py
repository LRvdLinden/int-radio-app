#!/usr/bin/env python3
"""Zendernamen voor de icoontabellen: de sleutel "n" (workflow Icons, job publish; build 52 §1).

Tabel website/assets/data/icons/<CC>.json (+ _world.json) = {"u": {stationuuid: url}, "n": {naamsleutel: url}}.
"n" wordt elke publish opnieuw opgebouwd uit "u" en de zendernaam per stationuuid (Radio Browser): per tabel
alleen naamsleutels die binnen die tabel naar precies één logo wijzen; ambigue namen en sleutels korter dan 2
tekens worden weggelaten. "u" verandert hier nooit.

`normalize_station_name` moet in alle clients identiek zijn (Apple, Android, Windows/webspeler):
1. Unicode NFKD, combining marks (categorie M*) weg, kleine letters;
2. alles wat geen letter (categorie L*) of decimaal cijfer (Nd) is wordt een spatie; spaties samenvoegen, trimmen;
3. losse woorden "radio", "fm", "online", "live", "the", "de", "het" weg als er daarna nog iets overblijft;
4. de woorden zonder spaties aan elkaar → sleutel ("Qmusic Non-Stop" → "qmusicnonstop", "Radio 538" → "538",
   "NPO Radio 2" → "npo2").

Namen komen uit de cache names-cache.json (branch icons-data; {uuid: {"n": naam, "c": land, "d": datum}}),
aangevuld via Radio Browser `POST /json/stations/byuuid` (eigen User-Agent, blokken van 500, ≥ 1 s ertussen).

Gebruik:
    python3 tools/station_names.py fetch --tables DIR --cache names-cache.json [--refresh-days 30] [--offline]
    python3 tools/station_names.py rebuild --tables DIR --cache names-cache.json   (alleen "n" opnieuw, lokaal)
"""
import argparse, json, os, random, sys, time, unicodedata, urllib.parse, urllib.request
from datetime import date, datetime, timedelta

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import merge_icon_tables  # noqa: E402

UA = {'User-Agent': 'Tunr/1.0.0 (+https://tunr.online)'}
STOPWORDS = ('radio', 'fm', 'online', 'live', 'the', 'de', 'het')
MIN_KEY = 2
CHUNK = 500


# ---------------------------------------------------------------- normaliseren

def normalize_station_name(name):
    """Genormaliseerde zendernaam (sleutel van "n"); leeg als er niets overblijft."""
    s = unicodedata.normalize('NFKD', str(name or ''))
    s = ''.join(c for c in s if not unicodedata.category(c).startswith('M')).lower()
    s = ''.join(c if (unicodedata.category(c).startswith('L') or unicodedata.category(c) == 'Nd') else ' '
                for c in s)
    words = s.split()
    rest = [w for w in words if w not in STOPWORDS]
    return ''.join(rest if rest else words)


def build_name_map(urls_by_uuid, names):
    """{naamsleutel: url} voor één tabel: alleen sleutels (≥ 2 tekens) die naar precies één URL wijzen."""
    seen = {}
    for uuid, url in (urls_by_uuid or {}).items():
        if not url:
            continue
        k = normalize_station_name(names.get(uuid) or '')
        if len(k) < MIN_KEY:
            continue
        seen.setdefault(k, set()).add(url)
    return {k: next(iter(v)) for k, v in sorted(seen.items()) if len(v) == 1}


def names_from_cache(items):
    """{uuid: naam} uit de cache-items (lege namen overgeslagen)."""
    return {u: e.get('n') for u, e in (items or {}).items() if isinstance(e, dict) and e.get('n')}


def rebuild_tables(tables, names, previous=None):
    """"n" van elke tabel opnieuw opbouwen uit "u" + namen. Zonder namen: de "n" van `previous` (de tabellen van
    vóór deze run) blijft staan, zodat een mislukte naamstap niets weggooit. "u" blijft ongewijzigd."""
    previous = previous or {}
    for f, t in tables.items():
        if names:
            t['n'] = build_name_map(t.get('u'), names)
        else:
            t['n'] = dict((previous.get(f) or {}).get('n') or {})
    return tables


# ---------------------------------------------------------------- Radio Browser

def rb_servers():
    names = []
    try:
        req = urllib.request.Request('https://all.api.radio-browser.info/json/servers', headers=UA)
        with urllib.request.urlopen(req, timeout=20) as r:
            names = ['https://' + s['name'] for s in json.loads(r.read())]
    except Exception:
        pass
    random.shuffle(names)
    return list(dict.fromkeys(names + ['https://de1.api.radio-browser.info', 'https://de2.api.radio-browser.info',
                                       'https://fi1.api.radio-browser.info']))


def rb_byuuid(uuids, servers):
    body = urllib.parse.urlencode({'uuids': ','.join(uuids)}).encode()
    last = None
    for base in servers:
        try:
            req = urllib.request.Request(base + '/json/stations/byuuid', data=body, headers=dict(
                UA, **{'Content-Type': 'application/x-www-form-urlencoded'}))
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.loads(r.read())
        except Exception as e:
            last = e
    raise RuntimeError(f'Radio Browser niet bereikbaar: {last}')


def is_fresh(entry, today, days):
    try:
        return today - datetime.strptime(entry.get('d', ''), '%Y-%m-%d').date() < timedelta(days=days)
    except Exception:
        return False


def fetch_names(uuids, items, refresh_days=30, delay=1.0, lookup=None, log=print):
    """Ontbrekende of oude namen ophalen. Een zender die Radio Browser niet meer kent houdt zijn oude naam (datum
    wel bijgewerkt, zodat hij pas na `refresh_days` opnieuw gevraagd wordt). Geeft het aantal opgehaalde namen."""
    today = date.today()
    todo = sorted(u for u in uuids if not is_fresh(items.get(u) or {}, today, refresh_days))
    if not todo:
        return 0
    if lookup is None:
        servers = rb_servers()
        lookup = lambda chunk: rb_byuuid(chunk, servers)  # noqa: E731
    got = 0
    for i in range(0, len(todo), CHUNK):
        chunk = todo[i:i + CHUNK]
        if i:
            time.sleep(delay)
        try:
            res = lookup(chunk)
        except Exception as e:
            log(f'namen: blok {i // CHUNK + 1} mislukt: {e}')
            continue
        found = {}
        for s in res or []:
            u = str(s.get('stationuuid') or '').strip()
            if u:
                found[u] = s
        for u in chunk:
            old = items.get(u) if isinstance(items.get(u), dict) else {}
            s = found.get(u)
            if s:
                items[u] = {'n': ' '.join(str(s.get('name') or '').split()),
                            'c': str(s.get('countrycode') or '').upper(), 'd': today.isoformat()}
                got += 1
            else:
                items[u] = {'n': old.get('n') or '', 'c': old.get('c') or '', 'd': today.isoformat()}
    return got


def table_uuids(tables):
    return {u for t in tables.values() for u in (t.get('u') or {})}


def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument('cmd', choices=['fetch', 'rebuild'])
    ap.add_argument('--tables', required=True)
    ap.add_argument('--cache', required=True)
    ap.add_argument('--refresh-days', type=int, default=30)
    ap.add_argument('--offline', action='store_true')
    a = ap.parse_args(argv)

    tables = merge_icon_tables.load_dir(a.tables)
    items = merge_icon_tables.load_items(a.cache)
    if a.cmd == 'fetch':
        uuids = table_uuids(tables)
        got = 0
        if not a.offline:
            try:
                got = fetch_names(uuids, items, a.refresh_days)
            except Exception as e:  # nooit de publish laten stoppen: dan de cache zoals hij is
                print(f'namen ophalen mislukt: {e}')
        merge_icon_tables.save_items(a.cache, items)
        known = sum(1 for u in uuids if (items.get(u) or {}).get('n'))
        print(f'namen: {got} opgehaald, {known}/{len(uuids)} zenders met naam')
        return
    names = names_from_cache(items)
    rebuild_tables(tables, names, merge_icon_tables.load_dir(a.tables))
    merge_icon_tables.write_dir(tables, a.tables)
    print(f'n opnieuw: {sum(len(t["n"]) for t in tables.values())} sleutels in {len(tables)} tabellen')


if __name__ == '__main__':
    main()
