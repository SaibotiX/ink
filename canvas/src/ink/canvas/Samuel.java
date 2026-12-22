package ink.canvas;
import android.graphics.*;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * SAMUEL. A ghost cow wants to eat your children and fears only test papers.
 * Any box you draw becomes a test paper. While the pen inks, e-paper cannot show anything else,
 * so Samuel keeps moving while you draw and you only see where he got to when you lift the pen.
 */
class Samuel implements Thing {
    static final int TITLE = 0, PLAY = 1, TEST = 2, FLEE = 3, EAT = 4, FLEX = 5, OVER = 6;
    static class Test { RectF r; int a, b, wrong; boolean failed; }
    static class Child { String name; float x, y; boolean gone; Child(String n, float x, float y) { name = n; this.x = x; this.y = y; } }

    final Main m; final Random rnd = new Random();
    final Map<String, Sprite> cast = new HashMap<>();
    final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG), halo = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG), white = new Paint();
    final List<Test> tests = new ArrayList<>(); final List<Stroke> group = new ArrayList<>(); long groupT;
    final Child kevin = new Child("kevin", 215, 1425), joe = new Child("sleepi joe", 1000, 1400); Child target = joe;
    int state = TITLE, fails, best, frame; float x = 632, y = 100; long until, last; boolean flexed; String line = "";
    boolean full = true; // next frame deserves a clean full refresh

    static final String[] EXCUSES = { "whuuu. i did not study.", "i was a cow. how would i know.", "there was no math in the field.", "is this graded?",
        "can i retake it?", "i had grass for lunch. i can not focus.", "nobody told me about this test.", "i died for this?", "the question is unfair.", "moo. final answer.",
        "my teacher ate me.", "i left it blank on purpose." };

    Samuel(Main m) {
        this.m = m; best = m.getPreferences(0).getInt("best", 0);
        ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(3.5f); ink.setStrokeCap(Paint.Cap.ROUND); ink.setStrokeJoin(Paint.Join.ROUND);
        halo.set(ink); halo.setColor(Color.WHITE); halo.setStrokeWidth(16); white.setColor(Color.WHITE);
        txt.setTypeface(Typeface.create("casual", Typeface.NORMAL));
        try (InputStream in = m.getAssets().open("samuel.json")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            JSONObject j = new JSONObject(new String(o.toByteArray(), StandardCharsets.UTF_8));
            for (Iterator<String> it = j.keys(); it.hasNext(); ) { String k = it.next(); cast.put(k, new Sprite(j.getJSONArray(k))); }
        } catch (IOException | JSONException e) { throw new RuntimeException(e); }
    }

    // ---- pen: a loop or four walls, in one stroke or several, is a box
    @Override public void pen(Stroke s) {
        long now = SystemClock.uptimeMillis();
        if (now - groupT > 1500) group.clear();
        group.add(s); groupT = now;
        RectF r = box(group); if (r == null) { List<Stroke> one = Collections.singletonList(s); r = box(one); }
        if (r == null) return;
        group.clear();
        if (state == TITLE || state == OVER) { start(); return; }
        if (state == EAT || state == FLEX) return;
        float w = Math.min(r.width(), 360), h = Math.min(r.height(), 460), cx = r.centerX(), cy = r.centerY();
        Test t = new Test(); t.r = new RectF(cx - w/2, cy - h/2, cx + w/2, cy + h/2);
        t.a = 3 + rnd.nextInt(7); t.b = 3 + rnd.nextInt(7); do t.wrong = t.a * t.b + rnd.nextInt(19) - 9; while (t.wrong == t.a * t.b);
        int open = 0; for (Test q : tests) if (!q.failed) open++;
        if (open >= 2) for (Test q : tests) if (!q.failed) { tests.remove(q); break; }
        tests.add(t); if (state == PLAY) collide();
    }
    static RectF box(List<Stroke> ss) {
        RectF r = null; int n = 0;
        for (Stroke s : ss) { if (r == null) r = new RectF(s.box); else { r.union(s.box.left, s.box.top); r.union(s.box.right, s.box.bottom); } n += s.n; }
        if (r == null || r.width() < 80 || r.height() < 80) return null;
        float tol = .24f * Math.min(r.width(), r.height()), per = 2 * (r.width() + r.height()); boolean[] seen = new boolean[32]; int near = 0;
        for (Stroke s : ss) for (int i = 0; i < s.n; i++) {
            int steps = i == 0 ? 1 : Math.max(1, (int) (Math.hypot(s.x[i]-s.x[i-1], s.y[i]-s.y[i-1]) / 8)); boolean ok = false;
            for (int k = 1; k <= steps; k++) {
                float f = k / (float) steps, px = i == 0 ? s.x[0] : s.x[i-1] + (s.x[i]-s.x[i-1])*f, py = i == 0 ? s.y[0] : s.y[i-1] + (s.y[i]-s.y[i-1])*f;
                float l = px - r.left, t = py - r.top, rr = r.right - px, b = r.bottom - py, d = Math.min(Math.min(l, rr), Math.min(t, b));
                ok = d <= tol; if (!ok) continue;
                float pos = d == t ? l : d == rr ? r.width() + t : d == b ? r.width() + r.height() + rr : 2 * r.width() + r.height() + b;
                seen[Math.min(31, Math.max(0, (int) (pos / per * 32)))] = true;
            }
            if (ok) near++;
        }
        int cov = 0; for (boolean b : seen) if (b) cov++;
        return near > .85f * n && cov >= 25 ? r : null;
    }

    // ---- world
    void start() { tests.clear(); fails = 0; flexed = false; kevin.gone = joe.gone = false; full = true; line = "whuuu."; spawn(); m.event("samuel", "start", true); }
    void spawn() {
        x = 200 + rnd.nextInt(860); y = 190; state = PLAY; full = true;
        for (Iterator<Test> i = tests.iterator(); i.hasNext(); ) if (i.next().failed) i.remove();
        target = kevin.gone ? joe : joe.gone ? kevin : rnd.nextBoolean() ? kevin : joe;
    }
    float speed() { return Math.min(270, 75 + 12 * fails); }
    boolean collide() {
        RectF me = new RectF(x - 80, y - 100, x + 80, y + 100);
        for (Test t : tests) if (!t.failed && RectF.intersects(me, t.r)) {
            t.failed = true; fails++; state = TEST; until = SystemClock.uptimeMillis() + 2000; full = true;
            line = EXCUSES[rnd.nextInt(EXCUSES.length)];
            if (fails > best) { best = fails; m.getPreferences(0).edit().putInt("best", best).apply(); }
            return true;
        }
        return false;
    }
    @Override public void step() {
        long now = SystemClock.uptimeMillis(); float dt = Math.min(.25f, (now - last) / 1000f); last = now;
        switch (state) {
            case PLAY:
                float dx = target.x - x, dy = target.y - y, d = (float) Math.hypot(dx, dy), v = speed(), fwd = 1, side = 0;
                // after four failed tests he starts walking around them
                if (fails >= 4) for (Test t : tests) if (!t.failed && t.r.bottom > y - 60 && t.r.top - y < 330 && Math.abs(t.r.centerX() - x) < t.r.width()/2 + 120)
                    { side = x < t.r.centerX() && x > 150 || x > 1110 ? -1 : 1; fwd = .35f; }
                x += (dx / d * fwd + side * 1.1f) * v * dt + (float) Math.sin(now / 700.0) * 55 * dt; y += dy / d * fwd * v * dt;
                x = Math.max(110, Math.min(1154, x));
                if (collide()) break;
                if (Math.hypot(target.x - x, target.y - y) < 150) {
                    full = true; until = now + 2300;
                    if (target == kevin && !flexed) { flexed = true; state = FLEX; line = "kevin flexes. samuel leaves."; }
                    else { state = EAT; line = target == joe ? "sleepi joe slept through it." : "kevin's muscles did not help."; }
                }
                break;
            case TEST: if (now > until) { state = FLEE; until = now + 1200; y = Math.max(y, 500); full = true; } break;
            case FLEE: y -= 380 * dt; if (now > until) { spawn(); line = ""; } break;
            case FLEX: if (now > until) { spawn(); line = ""; } break;
            case EAT: if (now > until) { target.gone = true; full = true;
                if (kevin.gone && joe.gone) { state = OVER; m.event("samuel", "failed_tests", fails); } else spawn(); } break;
        }
    }

    // ---- picture
    void put(Canvas c, String who, float cx, float cy, float s, float rot) { Sprite p = cast.get(who); p.draw(c, cx, cy, s, s, rot, halo); p.draw(c, cx, cy, s, s, rot, ink); }
    void text(Canvas c, String s, float cx, float cy, float size, Paint.Align al) { txt.setTextSize(size); txt.setTextAlign(al); for (String l : s.split("\n")) { c.drawText(l, cx, cy, txt); cy += size * 1.35f; } }
    void samuel(Canvas c, float cx, float cy, float s, float mouth) {
        float rot = frame % 2 == 0 ? -4 : 4; Sprite p = cast.get("samuel");
        p.draw(c, cx, cy, s, s, rot, halo, 8, mouth); p.draw(c, cx, cy, s, s, rot, ink, 8, mouth);
    }
    @Override public boolean fresh() { boolean f = full; full = false; return f; }
    @Override public boolean dirty() { return full; }
    @Override public int pace() { return state == TITLE || state == OVER ? 1500 : 450; }
    @Override public void resumed() { last = SystemClock.uptimeMillis(); }
    @Override public void draw(Canvas c) {
        frame++; c.drawColor(Color.WHITE);
        if (state == TITLE) {
            text(c, "samuel", 632, 190, 130, Paint.Align.CENTER);
            samuel(c, 660, 620, .72f, 1);
            text(c, "he wants to eat your children.\nhe is afraid of test papers.", 632, 1090, 48, Paint.Align.CENTER);
            text(c, "draw a box: it becomes a test.\nhe keeps moving while you draw. you just can't see it.", 632, 1260, 36, Paint.Align.CENTER);
            put(c, "sth", 330, 1510, .95f, 0);
            text(c, "draw a box to begin", 900, 1530, 42, Paint.Align.CENTER);
            return;
        }
        if (state == OVER) {
            put(c, "house", 632, 520, 2.4f, 0);
            text(c, "it is quiet in the house.", 632, 900, 56, Paint.Align.CENTER);
            text(c, "samuel failed " + fails + (fails == 1 ? " test" : " tests") + " and passed none.\nyour record: " + best, 632, 1010, 42, Paint.Align.CENTER);
            put(c, "ghost", 632, 1240, 1.3f, frame % 2 == 0 ? -5 : 5); put(c, "whuuu", 400, 1160, 1, 0);
            text(c, "draw a box to try again", 632, 1500, 42, Paint.Align.CENTER);
            return;
        }
        put(c, "house", 610, 1410, 1.75f, 0);
        put(c, "bed", joe.x, 1400, .62f, 0);
        if (!joe.gone) { Sprite b = cast.get("bed"), j = cast.get("joe"); float s = .62f;
            j.draw(c, joe.x + (j.box.centerX() - b.box.centerX()) * s, 1400 + (j.box.centerY() - b.box.centerY()) * s, s, s, 0, ink);
            text(c, frame % 2 == 0 ? "z z" : "z z z", joe.x + 110, 1250, 36, Paint.Align.LEFT); }
        put(c, "joeName", joe.x, 1615, .5f, 0);
        if (!kevin.gone) put(c, "kevin", kevin.x, 1425, .72f, state == FLEX ? (frame % 2 == 0 ? -6 : 6) : 0);
        put(c, "kevinName", kevin.x, 1615, .6f, 0);
        for (Child k : new Child[]{kevin, joe}) if (k.gone) c.drawLine(k.x - 80, 1622, k.x + 80, 1606, ink);

        if (state == PLAY) { double d = Math.hypot(target.x - x, target.y - y); samuel(c, x, y, .26f, d < 420 ? 4 : 1); }
        if (state == TEST) samuel(c, x, y, .26f, 1);
        if (state == EAT) samuel(c, target.x, 1400, .42f, frame % 2 == 0 ? 6 : 1);
        if (state == FLEX) samuel(c, kevin.x + 230, 1200, .26f, 1);
        if (state == FLEE) { put(c, "ghost", x, y, .9f, frame % 2 == 0 ? -8 : 8); put(c, "whuuu", x + (x > 632 ? -190 : 190), y - 40, .8f, 0); }
        for (Test t : tests) {
            Sprite p = cast.get("paper"); float sx = t.r.width() / p.w, sy = t.r.height() / p.h;
            c.drawRect(t.r, white); p.draw(c, t.r.centerX(), t.r.centerY(), sx, sy, 0, ink);
            String q = t.a + "×" + t.b + "=" + (t.failed ? "" + t.wrong : ""); txt.setTextSize(40); float k = Math.min(1.2f, t.r.width() * .52f / txt.measureText(q));
            txt.setTextAlign(Paint.Align.CENTER); txt.setTextSize(40 * k); c.drawText(q, t.r.left + t.r.width() * .455f, t.r.top + t.r.height() * .215f, txt);
            if (t.failed) { float s = Math.min(t.r.width(), t.r.height()) * .62f; txt.setTextSize(s); txt.setFakeBoldText(true);
                c.save(); c.rotate(-10, t.r.centerX(), t.r.centerY()); c.drawText("F", t.r.centerX(), t.r.centerY() + s * .62f, txt); c.restore(); txt.setFakeBoldText(false); }
        }
        text(c, "tests failed: " + fails, 60, 80, 36, Paint.Align.LEFT); text(c, "record: " + best, 1204, 80, 36, Paint.Align.RIGHT);
        if (!line.isEmpty()) { txt.setTextSize(44); float w = txt.measureText(line) / 2 + 20; c.drawRect(632 - w, 105, 632 + w, 172, white); text(c, line, 632, 155, 44, Paint.Align.CENTER); }
    }
}
