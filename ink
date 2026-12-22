#!/usr/bin/env python3
"""ink: the other side of the page.

  ink watch            wait until the user hands a page over (also finds pages handed over earlier), save it as a picture
  ink page             save the pages of this session as pictures now
  ink say TEXT [--x --y --size --page --hint]    write on the page
  ink say TEXT --sentence N                      correct sentence N of the book; it stays with that sentence
  ink go N                                       turn the book to sentence N
  ink send FILE|-      send raw JSON lines (see CLAUDE.md for what they can hold)
  ink clear            blank the page
  ink open THING|blank turn the page into a thing, or back into paper

at the PC only:
  ink book [--model N] bring the Japanese book open in KOReader to the canvas, from the place it is at;
                       the next N sentences get a translation from Yomu's model where they have none (default 10)
  ink build            build and install (this ends the session on the device)
  ink key              ask for a key for the Claude API and put it into the app
  ink termux           put the setup for Claude Code in Termux on the device

in Termux only:
  ink stay             the app calls this when a page is handed over: a Claude Code takes the pages, and goes to sleep when none come
  ink pass             leave the pages just taken for the one at the PC as well: only that one can change the app
"""
import argparse, http.client, json, os, subprocess, sys, time
ROOT = os.path.dirname(os.path.realpath(__file__)); sys.path.insert(0, ROOT + '/tools'); sys.dont_write_bytecode = True
FILES = '/sdcard/Android/data/ink.canvas/files'; OUT = ROOT + '/canvas/build/pages'
ADB = ['adb'] + (['-s', os.environ['INK_DEVICE']] if os.environ.get('INK_DEVICE') else ['-d'])
DOOR = os.environ.get('INK_DOOR') or (open(ROOT + '/.door').read().strip() if os.path.exists(ROOT + '/.door') else '') # port:key of the app, when this runs on the device itself (Door.java)

# ---- the app's files: over adb from the PC, through its door from Termux
def adb(*a, **k): return subprocess.run([*ADB, *a], capture_output=True, **k)
def door(how, name, data=None, wait=600):
    """while the app is closed or asleep this waits for it: the user comes back"""
    port, key = DOOR.split(':'); end = time.time() + wait
    while True:
        try:
            c = http.client.HTTPConnection('127.0.0.1', int(port), timeout=wait); c.request(how, '/' + name, data, {'Authorization': 'Bearer ' + key}); r = c.getresponse(); b = r.read()
            if r.status == 403: sys.exit('the canvas does not know this key: hand a page over, that brings the right one')
            return b if r.status == 200 else b''
        except OSError:
            if time.time() > end: sys.exit('the canvas is not open')
            time.sleep(2)
def read(n): return door('GET', n) if DOOR else adb('exec-out', f'cat {FILES}/{n} 2>/dev/null').stdout
def drop(n): door('DELETE', n) if DOOR else adb('shell', f'rm {FILES}/{n}')
def names(d, wait=0): return [n for n in (door('GET', f'{d}?wait={wait}', wait=wait + 30) if DOOR else adb('shell', f'ls {FILES}/{d} 2>/dev/null').stdout).decode().split() if n.endswith('.jsonl')]
def put(n, data, more=False):
    if DOOR: return door('POST' if more else 'PUT', n, data)
    r = adb('shell', f'cat {">>" if more else ">"} {FILES}/{n}', input=data)
    if r.returncode: sys.exit('the canvas did not take it: ' + (r.stderr or r.stdout).decode().strip())

def events():
    out = []
    for l in read('ink.jsonl').decode('utf-8', 'replace').splitlines():
        try: out.append(json.loads(l))
        except ValueError: pass
    return out
def send(*objs):
    put('reply.jsonl', ''.join(json.dumps(o, ensure_ascii=False) + '\n' for o in objs).encode(), True)
    if DOOR: open(ROOT + '/.said', 'w').close()
def save(which, state='still open'):
    import render
    os.makedirs(OUT, exist_ok=True); stamp = time.strftime('%Y%m%d-%H%M%S') + f'-{time.time_ns() // 10**6 % 1000:03}'; out = []
    for n, (strokes, notes) in enumerate(which):
        f = f'{OUT}/{stamp}-{n}.png'; render.draw(strokes, f); print(f, f'({len(strokes)} strokes, {state})'); out.append((f, notes))
        for t in notes: print('  brought in:', t)
    return out
def mine(): return (read('who').decode().strip() or 'adb') == ('termux' if DOOR else 'adb')
def handed(wait=0):
    """take every page that is for this side; it leaves the device only once it is saved here. -> [(name, pictures and what was brought in)]"""
    import render
    got = []; os.makedirs(OUT, exist_ok=True)
    for d, how in ([('handed', 'handed over')] if DOOR or mine() else []) + ([] if DOOR else [('later', 'passed on to you: only you can do this')]):
        for n in names(d, wait):
            raw = read(f'{d}/{n}')
            with open(f'{OUT}/{n}', 'wb') as f: f.write(raw)
            got.append((n, save(render.pages([json.loads(l) for l in raw.decode().splitlines()]), how))); drop(f'{d}/{n}')
    return got
def watch(limit):
    if handed(): return
    if not DOOR and adb('shell', 'pidof ink.canvas').returncode: adb('shell', 'am start -n ink.canvas/.Main'); time.sleep(3)
    if not mine(): print(f'the pages go to {read("who").decode()} now, not to you. to change that: double tap, "claude: ...". waiting for what is passed on')
    send({'listen': True}); end = time.time() + limit
    try:
        while time.time() < end:
            if handed(): return
            time.sleep(1.5)
        print('nothing yet')
    except KeyboardInterrupt: pass
    send({'listen': False})

# ---- in Termux: Claude Code at the other side, without anybody at a terminal
TOLD = '''You are on the tablet itself, in Termux (see "In Termux" in CLAUDE.md). The pages come to you as messages, with their picture; never run ./ink watch.
Answer on the page with ./ink say, send, open or go: what you write anywhere else, nobody sees. Then end your turn; the next page comes by itself.
You cannot build the app here. If a page asks for a new thing or a change, say on the page in a few words that it waits for the PC, and run ./ink pass.'''
def stay(nap=600):
    import base64, fcntl, shutil, uuid
    lock = open(ROOT + '/.stay', 'w')
    try: fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
    except OSError: sys.exit(3) # another one is at it, and takes this page too
    talk = ROOT + '/.talk'; said = ROOT + '/.said'; log = ROOT + '/.claude.log'; p = None; last = time.time()
    def wake():
        on = os.path.exists(talk) and time.time() - os.path.getmtime(talk) < 6 * 3600 # the talk goes on, unless it was long ago
        if not on: open(talk, 'w').write(str(uuid.uuid4()))
        return subprocess.Popen([shutil.which('claude') or os.path.expanduser('~/.local/bin/claude'), '-p', '--input-format', 'stream-json', '--output-format', 'stream-json', '--verbose', '--append-system-prompt', TOLD,
            '--effort', 'medium', '--permission-mode', 'auto', '--permission-prompts', 'none', '--allowedTools', 'Bash(./ink:*)', '--resume' if on else '--session-id', open(talk).read()], cwd=ROOT, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=open(log, 'w'), text=True)
    def ask(p, content):
        try: p.stdin.write(json.dumps({'type': 'user', 'message': {'role': 'user', 'content': content}, 'parent_tool_use_id': None}) + '\n'); p.stdin.flush()
        except OSError: return None
        for l in p.stdout:
            try: e = json.loads(l)
            except ValueError: continue
            if e.get('type') == 'result': return e
    while time.time() - last < nap:
        got = handed(25)
        if not got: continue
        open(ROOT + '/.now', 'w').write('\n'.join(n for n, _ in got)); pages = [x for _, s in got for x in s]
        content = [{'type': 'image', 'source': {'type': 'base64', 'media_type': 'image/png', 'data': base64.b64encode(open(f, 'rb').read()).decode()}} for f, _ in pages]
        content.append({'type': 'text', 'text': '\n'.join(['The user handed over:'] + [f'{f}' + ''.join('\n  brought in: ' + t for t in notes) for f, notes in pages])})
        if os.path.exists(said): os.remove(said)
        if p is None or p.poll() is not None: p = wake()
        r = ask(p, content)
        if r is None: # it did not start: perhaps the old talk is gone. once more, with a new one
            p.wait(); os.remove(talk); p = wake(); r = ask(p, content)
        if r is None: os.remove(talk); r = {'is_error': True, 'result': open(log).read().strip()[-300:] or f'it ended with {p.wait()}'}
        else: os.utime(talk)
        if r.get('is_error'): # no login, no more of the plan: the pages go back, the app says why (Door.ended), and the arrow there tries again
            for n, _ in got: put('handed/' + n, open(f'{OUT}/{n}', 'rb').read())
            sys.exit(' '.join(str(r.get('result')).split()) + ' (to see to it, open Termux and type: canvas)')
        if not os.path.exists(said) and r.get('result'): send({'text': r['result'], 'x': 90, 'y': 90, 'size': 40}) # it talked instead of writing
        for f in sorted(os.listdir(OUT))[:-80]: os.remove(f'{OUT}/{f}')
        last = time.time()
    if p and p.poll() is None: p.stdin.close(); p.wait()

p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter); s = p.add_subparsers(dest='do', required=True)
a = s.add_parser('watch'); a.add_argument('--limit', type=int, default=540)
for x in ('page', 'clear', 'build', 'key', 'termux', 'stay', 'pass'): s.add_parser(x)
a = s.add_parser('say'); a.add_argument('text'); a.add_argument('--hint', action='store_true'); a.add_argument('--sentence', type=int)
for k, v in dict(x=90, y=90, size=44, page=0).items(): a.add_argument('--' + k, type=int, default=v)
a = s.add_parser('go'); a.add_argument('n', type=int)
a = s.add_parser('send'); a.add_argument('file'); a = s.add_parser('open'); a.add_argument('thing')
a = s.add_parser('book'); a.add_argument('--model', type=int, default=10)
o = p.parse_args()
if DOOR and o.do in ('build', 'book', 'key', 'termux'): sys.exit('only at the PC. ./ink pass leaves the page for the one there')
if o.do == 'watch': watch(o.limit)
elif o.do == 'page':
    import render; save(render.pages(events()))
elif o.do == 'say' and o.sentence: send({'text': o.text, 'sentence': o.sentence - 1})
elif o.do == 'say': send({k: v for k, v in dict(text=o.text, x=o.x, y=o.y, size=o.size, page=o.page, hint=o.hint).items() if v is not False})
elif o.do == 'go': send({'go': o.n - 1})
elif o.do == 'send': send(*[json.loads(l) for l in (sys.stdin if o.file == '-' else open(o.file)) if l.strip()])
elif o.do == 'clear': send({'clear': True})
elif o.do == 'open': send({'open': None if o.thing == 'blank' else o.thing})
elif o.do == 'build': sys.exit(subprocess.run([ROOT + '/build.sh', 'install']).returncode)
elif o.do == 'stay': stay()
elif o.do == 'pass':
    for n in open(ROOT + '/.now').read().split(): put('later/' + n, open(f'{OUT}/{n}', 'rb').read())
elif o.do == 'key':
    import getpass; k = getpass.getpass('the key, from platform.claude.com (it goes into the app and nowhere else): ').strip()
    r = adb('shell', "run-as ink.canvas sh -c 'umask 077; cat > files/key'", input=k.encode())
    if r.returncode: sys.exit((r.stderr or r.stdout).decode())
    print('it is there. on the page: double tap, then "claude: ..." until it says api')
elif o.do == 'termux':
    adb('shell', 'pm grant ink.canvas com.termux.permission.RUN_COMMAND'); r = adb('push', ROOT + '/tools/termux.sh', '/sdcard/canvas.sh')
    if r.returncode: sys.exit((r.stderr or r.stdout).decode())
    print('on the device, open Termux and type:\n\n  sh /sdcard/canvas.sh\n\nit asks you to sign in once. then on the page: double tap, and "claude: ..." until it says termux')
elif o.do == 'book':
    sys.path.insert(0, ROOT + '/tools/reading'); import book
    f = book.make(adb, o.model); put('reading.jsonl', open(f, 'rb').read())
