"""The Japanese book that is open in KOReader -> reading.jsonl for the canvas, made by the installed Yomu.

Reads from the device only: KOReader's place in the book, the book, Yomu, its dictionaries and what it has kept.
"""
import json, os, re, sqlite3, subprocess, sys, time, urllib.request, zipfile
import xml.etree.ElementTree as ET
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.realpath(__file__)))); W = ROOT + '/reading'; LUA = ROOT + '/.toolchain/lua'
KO = '/sdcard/koreader'; PORT = 18080
BLOCKS = {'p', 'div', 'h1', 'h2', 'h3', 'h4', 'h5', 'h6', 'li', 'blockquote', 'section', 'body', 'td', 'dt', 'dd'}

def fetch(adb):
    def pull(a, b):
        r = adb('pull', '-q', a, b)
        if r.returncode: sys.exit(f'cannot read {a}: ' + (r.stderr or r.stdout).decode().strip())
    os.makedirs(W + '/dict', exist_ok=True)
    s = adb('exec-out', f'cat {KO}/settings.reader.lua').stdout.decode()
    path = re.search(r'\["lastfile"\] = "(.*)"', s)[1].replace('/storage/emulated/0', '/sdcard')
    # Yomu says when it was last installed: copy it and the dictionaries only when that changed
    stamp = adb('exec-out', f'cat {KO}/plugins/yomu.koplugin/data/.deployed; ls -l {KO}/data/dict/*/*.dict').stdout
    seen = W + '/.copied'
    if not os.path.exists(seen) or open(seen, 'rb').read() != stamp:
        print('copying Yomu and its dictionaries...')
        pull(KO + '/plugins/yomu.koplugin', W)
        for d in ('JMdict_en', 'JMnedict_Other', 'JMnedict_People', 'JMnedict_Places', 'KANJIDIC2'): pull(f'{KO}/data/dict/{d}', W + '/dict')
        open(seen, 'wb').write(stamp)
    pull(path, W + '/book.epub'); pull(path.rsplit('.', 1)[0] + '.sdr/metadata.epub.lua', W + '/metadata.lua'); pull(KO + '/settings/yomu.sqlite3', W + '/yomu.sqlite3')

tag = lambda e: e.tag.split('}')[-1] if isinstance(e.tag, str) else ''
def blocks(root):
    """-> [(path, runs, marks)]; runs: (text, reading or None); marks: {node: where it begins in the text} as crengine names nodes"""
    out = []
    def leaf(e, path):
        runs, marks, pos, texts, count = [], {}, 0, 0, {}
        def text(t, where):
            nonlocal pos, texts
            t = re.sub(r'[\n\r\t]', '', t or '')
            if t: texts += 1; marks[f'text()[{texts}]'] = pos; runs.append((t, None)); pos += len(t)
        def inside(x):
            nonlocal pos
            if tag(x) == 'ruby':
                count['ruby'] = count.get('ruby', 0) + 1; marks[f"ruby[{count['ruby']}]"] = pos; base = x.text or ''
                for y in x:
                    if tag(y) == 'rt':
                        rt = ''.join(y.itertext()).strip(); base = base.strip()
                        if base: runs.append((base, rt)); pos += len(base)
                        base = ''
                    elif tag(y) != 'rp': base += ''.join(y.itertext())
                    base += (y.tail or '').strip()
                if base: runs.append((base, None)); pos += len(base)
            else:
                text(x.text, x)
                for y in x: inside(y); text(y.tail, y)
        text(e.text, e)
        for x in e: inside(x); text(x.tail, x)
        if any(t.strip() for t, _ in runs): out.append((path, runs, marks))
    def walk(e, path):
        kids = [x for x in e if tag(x) in BLOCKS]
        if not kids: return leaf(e, path)
        n = {}
        for x in e:
            t = tag(x); n[t] = n.get(t, 0) + 1
            if t in BLOCKS: walk(x, f'{path}/{t}[{n[t]}]')
    walk(root, '/body'); return out

def book():
    z = zipfile.ZipFile(W + '/book.epub'); X = lambda n: ET.fromstring(z.read(n)); ns = lambda r, t: [e for e in r.iter() if tag(e) == t]
    opf = ns(X('META-INF/container.xml'), 'rootfile')[0].get('full-path'); o = X(opf); base = os.path.dirname(opf); at = lambda h: os.path.normpath(os.path.join(base, h))
    items = {i.get('id'): i for i in ns(o, 'item')}; spine = [at(items[r.get('idref')].get('href')) for r in ns(o, 'itemref')]
    title = (ns(o, 'title') or [None])[0]; titles = {}
    ncx = [i for i in items.values() if 'ncx' in (i.get('media-type') or '')]
    if ncx:
        f = at(ncx[0].get('href'))
        for p in ns(X(f), 'navPoint'):
            src = os.path.normpath(os.path.join(os.path.dirname(f), ns(p, 'content')[0].get('src').split('#')[0])); titles.setdefault(src, ''.join(ns(p, 'text')[0].itertext()).strip())
    names, docs = [''], []
    for n, f in enumerate(spine, 1):
        if f in titles and titles[f] != names[-1]: names.append(titles[f])
        docs.append((n, len(names) - 1, blocks([e for e in X(f) if tag(e) == 'body'][0])))
    return title.text if title is not None else '', names, docs

def where(docs, meta):
    """Yomu's place in the book (or KOReader's) -> (document, block number, characters into it)"""
    for key in ('yomu_cursor', 'last_xpointer'):
        m = re.search(r'\["%s"\] = "/body/DocFragment\[(\d+)\](/body[^"]*)"' % key, meta)
        if not m: continue
        doc, xp = int(m[1]), m[2]; plain = lambda p: p.replace('[1]', '')
        for n, _, bs in docs:
            if n != doc: continue
            for i, (path, _, marks) in enumerate(bs):
                if plain(xp).startswith(plain(path) + '/'):
                    rest = xp[len(path):] if xp.startswith(path) else plain(xp)[len(plain(path)):]
                    node = re.match(r'/(text\(\)|ruby)(\[\d+\])?', rest); off = re.search(r'\.(\d+)$', xp)
                    start = marks.get(node[1] + (node[2] or '[1]'), 0) if node else 0
                    return n, i, start + (int(off[1]) if off and node and node[1] != 'ruby' else 0)
    return None

esc = lambda s: re.sub(r'[\x00-\x1f\\]', lambda c: '\\%03d' % ord(c[0]), s)
def engine():
    env = dict(os.environ, READING=W, LD_LIBRARY_PATH=LUA)
    r = subprocess.run([LUA + '/usr/bin/luajit', ROOT + '/tools/reading/book.lua'], env=env)
    if r.returncode: sys.exit('Yomu did not get through the book')

def ask(told, text):
    """the small model of Yomu, asked the way Yomu asks it (yomu/model.lua)"""
    body = json.dumps({'messages': [{'role': 'system', 'content': 'Translate to English.'}, {'role': 'user', 'content': told}], 'temperature': 0, 'max_tokens': min(400, 32 + 3 * len(told)), 'stream': False}).encode()
    q = urllib.request.Request(f'http://127.0.0.1:{PORT}/v1/chat/completions', body, {'Content-Type': 'application/json'})
    s = json.load(urllib.request.urlopen(q, timeout=60))['choices'][0]['message']['content']
    s = re.sub(r'^([-–—]+ ?)+', '', re.sub(r'\s+', ' ', s).strip()); return s[:1].upper() + s[1:] if re.search('[A-Za-z]', s) else None

def make(adb, limit):
    fetch(adb); title, names, docs = book(); meta = open(W + '/metadata.lua', encoding='utf8').read(); spot = where(docs, meta)
    with open(W + '/blocks.tsv', 'w', encoding='utf8') as f:
        for n, ch, bs in docs:
            for i, (_, runs, _) in enumerate(bs):
                f.write(f'B\t{n}\t{i}\t{ch}\n')
                for t, rt in runs: f.write(f'R\t{t}\t{rt}\n' if rt else f'T\t{t}\n')
    db = sqlite3.connect(f'file:{W}/yomu.sqlite3?mode=ro', uri=True)
    known = {k: v for k, v in db.execute("select text, result from translations where lang = 'en'")}
    helped = {k: (h, s) for k, h, s in db.execute('select key, helped, seen from words')}
    mine = W + '/model.json'; model = json.load(open(mine)) if os.path.exists(mine) else {}
    def run():
        with open(W + '/known.tsv', 'w', encoding='utf8') as f:
            for k, v in {**{'\2' + k: v for k, v in model.items()}, **known}.items(): f.write(esc(k) + '\t' + re.sub(r'[\t\n\r]', ' ', v) + '\n')
        engine(); return [json.loads(l) for l in open(W + '/sentences.jsonl', encoding='utf8')]
    ss = run(); start = 0
    if spot:
        for i, s in enumerate(ss):
            if (s['d'], s['b'], s['s']) <= spot: start = i
    told = dict(l.rstrip('\n').split('\t', 1) for l in open(W + '/ask.tsv', encoding='utf8'))
    todo = [s['t'] for s in ss[start:start + 1 + limit] if s['t'] in told] if limit else []
    if todo:
        adb('forward', f'tcp:{PORT}', 'tcp:8080'); t0 = time.time(); n = 0
        try:
            for t in todo:
                r = ask(told[t], t)
                if r: model[t] = r; n += 1
        except OSError as e: print('the model does not answer:', e)
        adb('forward', '--remove', f'tcp:{PORT}')
        if n: json.dump(model, open(mine, 'w'), ensure_ascii=False); print(f'{n} sentences translated by the model in {time.time() - t0:.0f} s'); ss = run()
    for s in ss:
        for w in s['w']: h = helped.get(w[7]); w[7] = h[0] if h else 0
        for k in 'dbs': del s[k]
    with open(W + '/reading.jsonl', 'w', encoding='utf8') as f:
        f.write(json.dumps({'title': title, 'chapters': names, 'start': start, 'count': len(ss)}, ensure_ascii=False) + '\n')
        for s in ss: f.write(json.dumps(s, ensure_ascii=False, separators=(',', ':')) + '\n')
    print(f"{title}: {len(ss)} sentences, you are at {start + 1}: {ss[start]['t']}"); return W + '/reading.jsonl'
