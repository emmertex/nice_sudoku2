#!/usr/bin/env python3
"""Check shipped puzzle data, the daily schedule, translations, icon resources, and release asset consistency."""
import hashlib
import json
from pathlib import Path
import re
import struct

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'web/src/jsMain/resources'
count = 0
for path in (RES / 'puzzles').glob('*.json'):
    ids = set()
    for puzzle in json.loads(path.read_text())['puzzles']:
        count += 1
        givens, solution = puzzle['givens'], puzzle['solution']
        assert puzzle['puzzleId'] not in ids, (path, 'duplicate ID')
        ids.add(puzzle['puzzleId'])
        assert len(givens) == len(solution) == 81
        assert set(givens) <= set('0123456789.')
        assert all(a in '0.' or a == b for a, b in zip(givens, solution))
        units = [solution[i*9:i*9+9] for i in range(9)] + [solution[i::9] for i in range(9)]
        units += [''.join(solution[(r+j)*9+c:(r+j)*9+c+3] for j in range(3))
                  for r in range(0,9,3) for c in range(0,9,3)]
        assert all(set(unit) == set('123456789') for unit in units)
# The daily schedule refers to these puzzles by ID. Their boards must never change, or a published date would get
# another puzzle. New puzzles may be added after them; see DailySchedule.kt.
SCHEDULE_V1 = dict(beginner=200, easy=200, medium=200, tough=100, hard=64, expert=67, diabolical=30)
SCHEDULE_V1_DIGEST = 'd1604e44a0c2ec174b606ba5b9ebd8594bfff7a716e8af17936dc3eec59a3e54'
digest = hashlib.sha256()
for category, size in SCHEDULE_V1.items():
    boards = {p['puzzleId']: p['givens'] for p in json.loads((RES / f'puzzles/{category}.json').read_text())['puzzles']}
    for number in range(1, size + 1):
        digest.update(f"{category}_{number}:{boards[number].replace('.', '0')}\n".encode())
assert digest.hexdigest() == SCHEDULE_V1_DIGEST, 'a puzzle used by the daily schedule has changed'

# Every language has the interface texts of English, with the same placeholders, and the plural forms it needs (CLDR)
PLURALS = {'ar': 'zero one two few many other', 'ru': 'one few many other', 'zh': 'other',
           'es': 'one many other', 'fr': 'one many other', 'pt': 'one many other'}
def texts(node, path=''):
    if isinstance(node, dict) and 'other' in node:
        yield path, node
    elif isinstance(node, dict):
        for key, value in node.items():
            yield from texts(value, f'{path}.{key}')
    else:
        yield path, node
def names(text):
    return sorted(re.findall(r'\{\{(\w+)\}\}', text))
languages = {path.stem: dict(texts(json.loads(path.read_text())['ui'])) for path in (RES / 'languages').glob('*.json')}
assert len(languages) == 11
for language, found in languages.items():
    assert not languages['en'].keys() - found.keys(), (language, languages['en'].keys() - found.keys())
    for key, english in languages['en'].items():
        text = found[key]
        if isinstance(english, dict):
            assert set(text) == set(PLURALS.get(language, 'one other').split()), (language, key)
            # Forms for exactly one number may spell it out
            assert all(names(t) == ['count'] or form in ('zero', 'one', 'two') for form, t in text.items()), (language, key)
        else:
            assert text.strip() or not english.strip(), (language, key, 'empty')
            # A sentence may need a name once where English repeats it
            assert set(names(text)) == set(names(english)), (language, key, names(text), names(english))

# The lessons in every language, and exercises that fit the puzzles they were taken from. The reasoning in them is
# checked by BundledExercisesTest and ExerciseSolverTest.
LEARN = RES / 'learn'
lessons = {path.stem: dict(texts(json.loads(path.read_text()))) for path in LEARN.glob('*.json') if not path.stem.startswith('exercises')}
assert lessons.keys() == languages.keys()
for language, found in lessons.items():
    assert found.keys() == lessons['en'].keys(), (language, lessons['en'].keys() ^ found.keys())
    for key, english in lessons['en'].items():
        assert found[key].strip() and set(names(found[key])) == set(names(english)), (language, key)
# A published position never changes, or an ID in someone's progress would mean another board. Additions get a new file
PUBLISHED = {'exercises': '5b611889e64f2355758beeb1554a35bdf05694c8781c0d6aa0900d1215010e6b',
             'exercises-2': 'ea760cb6b8637d6ecc99d30fee9d2760b6b8a26736684f11bcfb646d0b0e1799'}
exercises = []
for name, expected in PUBLISHED.items():
    data = (LEARN / f'{name}.json').read_bytes()
    assert hashlib.sha256(data).hexdigest() == expected, (name, 'a published exercise file has changed')
    assert f'/learn/{name}.json' in (RES / 'service-worker.js').read_text(), (name, 'not available offline')
    exercises += json.loads(data)['exercises']
assert {path.stem for path in LEARN.glob('exercises*.json')} == PUBLISHED.keys()
assert len({e['id'] for e in exercises}) == len(exercises)
library = {f"{path.stem}_{p['puzzleId']}": p for path in (RES / 'puzzles').glob('*.json') for p in json.loads(path.read_text())['puzzles']}
for exercise in exercises:
    puzzle = library[exercise['source']['puzzleId']]
    assert exercise['givens'] == puzzle['givens'].replace('.', '0') and exercise['solution'] == puzzle['solution'], exercise['id']
for technique in {e['technique'] for e in exercises}:
    assert f'.lessons.{technique}.look' in lessons['en'] and f'.ask.{technique}' in languages['en'], technique
    assert sum(e['technique'] == technique and not e['id'].endswith('/example') for e in exercises) >= 6, technique
for icon in json.loads((RES / 'manifest.json').read_text())['icons']:
    data = (RES / icon['src'].lstrip('/')).read_bytes()
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    width, height = struct.unpack('>II', data[16:24])
    assert f'{width}x{height}' == icon['sizes']
assert struct.unpack('<HHH', (RES / 'favicon.ico').read_bytes()[:6]) == (0, 1, 3)
version = re.search(r'APP_VERSION = "v([\d.]+)"', (ROOT / 'web/src/jsMain/kotlin/AppUtils.kt').read_text())[1]
assert (RES / 'CHANGELOG.md').read_text().startswith(f'# v{version} - ')
assert f'/web.js?v={version}' in (RES / 'index.html').read_text()
assert f'/web.js?v={version}' in (RES / 'service-worker.js').read_text()
print(f'{count} puzzles, {len(exercises)} exercises, daily schedule, translations, lessons, manifest icons, ICO sizes and release references passed.')
