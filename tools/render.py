"""Turns an ink log into pictures."""
from PIL import Image, ImageDraw

def pages(events):
    """-> [(strokes, texts from other programs)], one per page that has something on it now"""
    live, notes = {}, {}
    def drop(page=None):
        for i in [i for i, s in live.items() if page in (None, s['page'])]: del live[i]
        for p in [p for p in notes if page in (None, p)]: del notes[p]
    for e in events:
        k = e['e']
        if k == 'stroke': live[e['id']] = e
        elif k in ('erase', 'undo'):
            for i in e['ids']: live.pop(i, None)
        elif k == 'in': notes.setdefault(e['page'], []).append(e['text'])
        elif k == 'hand': drop(e['page'])
        elif k == 'clear': drop()
    return [([s for s in live.values() if s['page'] == p], notes.get(p, [])) for p in sorted({s['page'] for s in live.values()} | set(notes))]

def draw(strokes, path):
    im = Image.new('L', (1264, 1680), 255); d = ImageDraw.Draw(im)
    for s in strokes:
        p = s['pts']; q = [(p[i], p[i+1]) for i in range(0, len(p), 6)]
        x, y = q[0]
        if len(q) > 1: d.line(q, fill=0, width=3)
        d.ellipse([x-1.5, y-1.5, x+1.5, y+1.5], fill=0)
    im.save(path)
