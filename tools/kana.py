"""Makes canvas/assets/hiragana.json: the strokes of the 46 hiragana, in order and direction, from KanjiVG
(https://kanjivg.tagaini.net, (c) Ulrich Apel, CC BY-SA 3.0). Points are in KanjiVG's 109 x 109 box."""
import json, os, re, urllib.request
ROOT = os.path.dirname(os.path.dirname(os.path.realpath(__file__)))
KANA = 'あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをん'
ROMAJI = ('a i u e o ka ki ku ke ko sa shi su se so ta chi tsu te to na ni nu ne no ha hi fu he ho ma mi mu me mo ya yu yo ra ri ru re ro wa wo n').split()

def points(d, steps=12):
    t = re.findall(r'[A-Za-z]|-?(?:\d+\.?\d*|\.\d+)', d); i = 0; x = y = 0; out = []; cmd = ''; cx = cy = 0
    while i < len(t):
        if t[i].isalpha(): cmd = t[i]; i += 1
        n = {'m': 2, 'c': 6, 's': 4, 'l': 2}[cmd.lower()]; v = [float(a) for a in t[i:i+n]]; i += n
        if cmd.islower(): v = [a + (x if k % 2 == 0 else y) for k, a in enumerate(v)]
        if cmd in 'Mm': x, y = v; out.append((x, y)); cx, cy = x, y; cmd = 'L' if cmd == 'M' else 'l'; continue
        if cmd in 'Ll': x, y = v; out.append((x, y)); cx, cy = x, y; continue
        if cmd in 'Ss': v = [2*x - cx, 2*y - cy] + v
        x1, y1, x2, y2, x3, y3 = v
        for k in range(1, steps + 1):
            u = k / steps; w = 1 - u
            out.append((w**3*x + 3*w*w*u*x1 + 3*w*u*u*x2 + u**3*x3, w**3*y + 3*w*w*u*y1 + 3*w*u*u*y2 + u**3*y3))
        x, y, cx, cy = x3, y3, x2, y2
    return [round(a, 1) for p in out for a in p]

assert len(KANA) == len(ROMAJI) == 46
out = []
for k, r in zip(KANA, ROMAJI):
    svg = urllib.request.urlopen(f'https://raw.githubusercontent.com/KanjiVG/kanjivg/master/kanji/{ord(k):05x}.svg', timeout=30).read().decode()
    out.append({'k': k, 'r': r, 's': [points(d) for d in re.findall(r'<path [^>]*?\bd="([^"]+)"', svg)]})
own = json.load(open(ROOT + '/tools/own.json'))  # other accepted ways to write some of them, as right as the model
for o in out:
    if o['k'] in own: o['also'] = own[o['k']]
json.dump({'source': 'KanjiVG, (c) Ulrich Apel, CC BY-SA 3.0', 'kana': out}, open(ROOT + '/canvas/assets/hiragana.json', 'w'), ensure_ascii=False, separators=(',', ':'))
print(' '.join(f"{o['k']}{len(o['s'])}" for o in out))
