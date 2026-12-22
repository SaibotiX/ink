package ink.canvas;
import android.graphics.*;
import android.os.SystemClock;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * BEAN. A bean (a hand-drawn stroke) wants to get to the music on the other side.
 * Every line drawn is a wire with weight: it falls, lies, rolls, floats. A tap on Bean makes her jump.
 * She goes on while the pen is down.
 */
class Bean implements Thing {
    static final int PLAY = 0, WET = 1, PARTY = 2;
    static final int[][] LEVELS = { {420, 850, 1000, 1000}, {420, 850, 1000, 830}, {330, 930, 1000, 1000}, {330, 930, 1000, 780}, {420, 900, 900, 1150} }; // edges and heights of the two cliffs
    static final String[] HAPPY = { "loud with loud.", "bean can not hear you anymore.", "low zaag does not exist.", "bean found the volume knob. it is broken. good.", "urusai!" },
        CROSS = { "fine. she is here. happy now?", "that was not a bridge. that was an insult.", "bean is not angry. bean is LOUD.", "next time draw properly." },
        MAD = { "AAAAAAAAAAAAAAA", "WHO DREW THAT. WHO.", "MORE. ZAAG. MORE.", "bean has eaten the bridge.", "SHE IS THE BASS NOW." },
        SAD = { "the fin says thank you.", "bean did not float.", "that was a good bean.", "physics." };
    final Main m; final Random rnd = new Random(); final Sprite body; World w;
    final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG), txt = new Paint(Paint.ANTI_ALIAS_FLAG), white = new Paint();
    int level, state, frame, wet; long last, until; boolean full = true, tidy; String line = ""; final List<Path> land = new ArrayList<>();
    final List<float[]> bits = new ArrayList<>(), cracks = new ArrayList<>(); final long base = SystemClock.uptimeMillis(); // splinters: x, y, vx, vy, angle, turn, size, age; cracks: x, y, when, turned by

    /** the other game: hold her back as long as you can. Stage by stage she gets more of everything, without end (World.wind) */
    static final String[] GETS = { "", "she goes through walls.", "faster.", "patience: gone.", "she has lost it.", "she is growing.", "the ground shakes.", "heavier. louder.", "she screams.", "that was a wall. was.", "something is wrong with bean.", "GOD MODE" };
    final Skies sky;
    final boolean siege; boolean started; double held; int stage, best; long told;

    Bean(Main m) { this(m, false); }
    Bean(Main m, boolean siege) {
        this.siege = siege; this.m = m; ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(4); ink.setStrokeCap(Paint.Cap.ROUND); ink.setStrokeJoin(Paint.Join.ROUND);
        white.setColor(Color.WHITE); txt.setTypeface(Typeface.create("casual", Typeface.NORMAL)); txt.setTextAlign(Paint.Align.CENTER); sky = new Skies(ink, dot, white, txt);
        try (InputStream in = m.getAssets().open("bean.json")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[4096]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            body = new Sprite(new JSONArray(new String(o.toByteArray(), StandardCharsets.UTF_8)));
        } catch (IOException | JSONException e) { throw new RuntimeException(e); }
        level = m.getPreferences(0).getInt("bean", 0); best = m.getPreferences(0).getInt("held", 0); begin(); // a new build throws the user out, not back
    }
    void begin() {
        m.getPreferences(0).edit().putInt("bean", level).apply(); bits.clear(); cracks.clear();
        double rage = w == null ? 0 : w.rage; w = new World(); w.rage = rage; if (level < LEVELS.length) { int[] l = LEVELS[level]; w.left = l[0]; w.right = l[1]; w.ly = l[2]; w.ry = l[3]; }
        else { w.left = 310 + rnd.nextInt(120); w.right = 800 + rnd.nextInt(130); w.ly = 850 + rnd.nextInt(250); w.ry = 780 + rnd.nextInt(370); }
        if (siege) { w.siege = true; w.left = w.right = 640; w.ly = w.ry = 1300; w.rage = 0; started = false; held = 0; stage = 0; }
        w.start(siege ? 90 : w.left - 230); state = PLAY; mood = 0; full = true; last = SystemClock.uptimeMillis();
        line = level == 0 ? "bean wants to get to the music.\nyour lines have weight. tap bean and she jumps." : ""; if (siege) line = "she must not get to the music.\nhold her back. your first line starts the clock.";
        land.clear(); float l = (float) w.left, r = (float) w.right, a = (float) w.ly, b = (float) w.ry;
        if (siege) land.add(rough(0, a, 1264, a)); else { land.add(rough(0, a, l, a, l + 12, (a + 1680) / 2, l - 4, 1680)); land.add(rough(1264, b, r, b, r - 12, (b + 1680) / 2, r + 4, 1680)); }
        land.add(rough(1012, b, 1014, b - 300, 1190, b - 298, 1188, b));
    }
    /** a line as a hand draws it */
    Path rough(float... p) {
        Path q = new Path(); q.moveTo(p[0], p[1]);
        for (int i = 2; i < p.length; i += 2) { float x = p[i-2], y = p[i-1], d = (float) Math.hypot(p[i] - x, p[i+1] - y); int n = Math.max(1, (int) (d / 60));
            for (int k = 1; k <= n; k++) q.lineTo(x + (p[i] - x) * k / n + (k < n ? rnd.nextFloat() * 5 - 2.5f : 0), y + (p[i+1] - y) * k / n + (k < n ? rnd.nextFloat() * 5 - 2.5f : 0)); }
        return q;
    }

    // ---- pen and finger
    @Override public void pen(Stroke s) {
        if (state != PLAY) return;
        if (Math.max(s.box.width(), s.box.height()) < 30) { tap(s.x[0], s.y[0]); return; }
        if (siege && !started) { started = true; line = ""; full = true; }
        if (siege && w.wish.kind >= 0) { int k = w.wish.kind; boolean yes = w.wish.drawn(s.x, s.y, s.n); JSONArray at = new JSONArray(); for (int i = 0; i < s.n; i += Math.max(1, s.n / 60)) at.put(Math.round(s.x[i])).put(Math.round(s.y[i])); m.event("shape", "kind", k, "yes", yes, "off", Math.round(w.wish.last * 1000) / 1000.0, "at", (int) held, "xy", at); if (yes) { full = true; return; } }
        World.Part b = w.add(s.x, s.y, s.n); if (b == null) return; if (siege) w.wish.keep(s.x, s.y, s.n, b.id); burst = s.t - lastEnd < 400 ? Math.min(8, burst + 1) : 0; lastEnd = s.t + s.dt[s.n-1]; double wild = Math.min(1, wild(s) * (1 + burst * .08)); if (!siege) w.feel(wild); // stroke upon stroke without a breath is violent too
        Path p = s.path(); p.offset((float) -b.X, (float) -b.Y); b.art = p;  if (!siege && w.lines.size() > 60) w.lines.remove(0);
        if (level == 0) line = "";
        m.event("bean", "level", level + 1, "line", Math.round(Math.hypot(s.box.width(), s.box.height())), "wild", how, "rage", Math.round(w.rage * 100), "ms", Math.round(work * 10) / 10.0, "peak", Math.round(peak)); peak = 0;
    }
    float work, peak; /* ms the physics takes per frame, and at worst */ int burst; long lastEnd; String how = ""; double mood; // with what temper she arrived
    /** how violently a line was drawn, 0..1: fast, hard, back and forth */
    double wild(Stroke s) {
        double len = 0, hard = 0; int turns = 0, k = 0; float vx = 0, vy = 0;
        for (int i = 1; i < s.n; i++) { len += Math.hypot(s.x[i] - s.x[i-1], s.y[i] - s.y[i-1]); hard += s.p[i] / s.n; float dx = s.x[i] - s.x[k], dy = s.y[i] - s.y[k]; if (Math.hypot(dx, dy) < 40) continue; if (dx * vx + dy * vy < 0) turns++; vx = dx; vy = dy; k = i; }
        double fast = len / Math.max(60, s.dt[s.n-1]); how = Math.round(fast * 100) / 100.0 + " " + Math.round(hard) + " " + turns; // for tuning: speed in px per ms, pressure, turns
        return Math.min(1, Math.max(0, Math.min(1, (fast - 1.2) / 3)) * .7 + Math.min(1, Math.max(0, turns - 1) / 6.0) * .35 + Math.max(0, Math.min(1, (hard - 2200) / 1500)) * .25);
    }
    @Override public boolean tap(float x, float y) {
        if (!siege && x > 1060 && y < 130) { begin(); return true; }
        if (siege || state != PLAY || Math.hypot(x - w.bean.x, y - w.bean.y) > 130) return false;
        w.hop = true; w.rest = 0; return true;
    }
    @Override public void undo() { w.undo(); full = true; }
    @Override public void erase(Stroke path) {
        Set<World.Part> gone = new HashSet<>(); for (World.Body b : w.lines) for (int i = 0; i < b.wx.length; i++) if (!gone.contains(b.of[i]) && path.hit((float) b.wx[i], (float) b.wy[i], 18)) gone.add(b.of[i]);
        w.remove(gone); full = true;
    }

    // ---- world
    @Override public void resumed() { last = SystemClock.uptimeMillis(); }
    @Override public void step() {
        long now = SystemClock.uptimeMillis(); double dt = Math.min(.2, (now - last) / 1000.0); last = now;
        Stroke now1 = m.pen.soft; if (now1 != null && state == PLAY) w.hold(now1.x, now1.y, now1.n); else w.held = null; // she goes on while the user draws, and the line is in her way at once
        if (state != PLAY) { if (now > until) { if (state == PARTY) { if (!siege) level++; begin(); } else { w.start(w.left - 230); state = PLAY; line = ""; full = true; } } else if (state == PARTY) { w.walk = 0; w.run(dt); } breaking(dt); return; }
        if (siege) { if (!started) return; hold(now, dt); if (state != PLAY) return; }
        long t0 = System.nanoTime(); w.think(); w.run(dt); breaking(dt); float ms = (System.nanoTime() - t0) / 1e6f; work += (ms - work) * .1f; peak = Math.max(peak, ms); if (w.rest < .2) tidy = true; else if (w.rest > 1.2 && tidy) { tidy = false; full = true; } // once it is quiet: a clean page, without the traces of moving
        if (siege) return;
        if (w.bean.y > World.WATER) { state = WET; wet++; until = now + 2600; line = SAD[rnd.nextInt(SAD.length)]; full = true; m.event("bean", "level", level + 1, "wet", wet); }
        else if (w.there()) { state = PARTY; until = now + 5000; mood = w.berserk ? 1 : w.rage; w.ram = 0; String[] say = mood > .7 ? MAD : mood > .35 ? CROSS : HAPPY; line = say[level % say.length]; full = true; m.event("bean", "level", level + 1, "mood", Math.round(mood * 100), "done", Math.round(w.bean.x) + "," + Math.round(w.bean.y + World.BALL - w.ry)); }
    }
    void hold(long now, double dt) {
        held = w.clock; w.wind();
        if ((int) w.power > stage) { stage = (int) w.power; told = now; int over = stage - World.GOD; line = stage < GETS.length ? GETS[stage] : "GOD MODE x" + (over + 1); }
        else if (now - told > 3500 && !line.isEmpty()) line = "";
        for (Disaster d : w.over) m.event("disaster", "kind", Disaster.NAME[d.kind], "hit", d.her && d.lines ? "both" : d.her ? "her" : d.lines ? "lines" : "nobody", "at", (int) held); w.over.clear();
        w.crowd(11000);
        if (!w.there()) return;
        int s = (int) held; boolean record = s > best; if (record) { best = s; m.getPreferences(0).edit().putInt("held", best).apply(); }
        mood = w.berserk ? 1 : w.rage; w.ram = 0; w.dooms.clear(); w.nextDoom = w.wish.next = 1e9; w.wish.kind = -1; w.dazed = w.sick = 0; state = PARTY; until = now + 7000; full = true; line = "you held her for " + s + " seconds." + (record ? "\nnobody ever held her longer." : "\nbest: " + best + ".");
        m.event("mayhem", "held", s, "stage", stage, "best", best, "ms", Math.round(work * 10) / 10.0, "peak", Math.round(peak));
    }
    /** something gave way: splinters fly, and it says so */
    void breaking(double dt) {
        for (double[] k : w.broke) { if (k.length < 4 || k[3] != 3) cracks.add(new float[]{(float) k[0], (float) k[1], SystemClock.uptimeMillis() - base, rnd.nextFloat(), k.length > 3 ? (float) k[3] : 0}); if (!siege) m.event("bean", "level", level + 1, k.length < 4 ? "broke" : k[3] == 1 ? "smashed" : k[3] == 3 ? "dug" : "snapped", (int) k[2]);
            for (int i = 0; i < 12 && bits.size() < 40; i++) { double q = rnd.nextDouble() * 6.28, v = 150 + rnd.nextInt(330); bits.add(new float[]{(float) k[0], (float) k[1], (float) (v * Math.cos(q)), (float) (v * Math.sin(q)) - 260, (float) q, rnd.nextFloat() * 16 - 8, 5 + rnd.nextInt(11), 0}); } }
        w.broke.clear(); float t = (float) dt;
        for (Iterator<float[]> i = bits.iterator(); i.hasNext(); ) { float[] b = i.next(); b[3] += 1100 * t; b[0] += b[2] * t; b[1] += b[3] * t; b[4] += b[5] * t; if ((b[7] += t) > 1.5f || b[1] > World.WATER) i.remove(); }
        for (Iterator<float[]> i = cracks.iterator(); i.hasNext(); ) if (SystemClock.uptimeMillis() - base - i.next()[2] > 1100) i.remove();
        if (!bits.isEmpty() || !cracks.isEmpty()) w.rest = 0;
    }
    @Override public boolean live() { return true; }
    @Override public int pace() { return state == PARTY ? 260 : state == WET ? 500 : siege && !started ? 1500 : siege || w.rest < .3 ? 130 : 1500; }
    @Override public boolean dirty() { return full; }
    @Override public boolean fresh() { boolean f = full; full = false; return f; }

    // ---- picture
    @Override public void draw(Canvas c) {
        frame++; c.drawColor(Color.WHITE); boolean odd = frame % 2 == 0, wildly = w.berserk && state != WET; c.save(); if (wildly && (state == PARTY || !cracks.isEmpty() || !w.stands)) c.translate(rnd.nextInt(13) - 6, rnd.nextInt(11) - 5); // the page shakes with her
        for (Disaster d : w.dooms) if (d.kind == Disaster.QUAKE && d.age(w) > 0) { c.translate(rnd.nextInt(15) - 7, rnd.nextInt(15) - 7); break; }
        for (Path p : land) c.drawPath(p, ink);
        float r = (float) w.right, l = (float) w.left, top = (float) w.ry, jump = state == PARTY && odd ? 6 : 0;
        c.drawCircle(1100, top - 100, 62 + jump, ink); c.drawCircle(1100, top - 100, 22 + jump, ink); c.drawCircle(1100, top - 235, 30 + jump / 2, ink);
        for (int i = 0; i < 3; i++) { float q = 55 + i * 34 + (odd ? 8 : 0) + jump * 3; c.drawArc(995 - q, top - 150 - q, 995 + q, top - 150 + q, 150, 60, false, ink); }
        if (!siege) for (int k = 0; k < 2; k++) { Path p = new Path(); float y = (float) World.WATER + k * 48; for (float x = l + 16; x < r - 12; x += 10) { float yy = y + (float) Math.sin(x / 19 + k * 2 + frame * .8) * 8; if (x == l + 16) p.moveTo(x, yy); else p.lineTo(x, yy); } c.drawPath(p, ink); }
        float fx = state == WET ? (float) Math.max(l + 80, Math.min(r - 80, w.bean.x)) : (l + r) / 2 + (float) Math.sin(frame * .35) * (r - l) * .3f, fh = state == WET ? 110 : 70; // the fin
        Path f = new Path(); f.moveTo(fx - 45, 1534); f.quadTo(fx - 20, 1534 - fh, fx + 22, 1534 - fh); f.quadTo(fx + 8, 1534 - fh / 2, fx + 34, 1534); if (!siege) c.drawPath(f, ink);
        for (World.Body b : w.lines) {
            double load = 0; if (!b.asleep()) for (World.Joint j : b.joints) if (j.side != null) load = Math.max(load, j.load); if (!b.asleep()) load = Math.max(load, b.load); float shake = load > .6 ? (odd ? 2.5f : -2.5f) : 0; // it trembles before it gives way
            c.save(); c.translate((float) b.x + shake, (float) b.y); c.rotate((float) Math.toDegrees(b.a));
            for (World.Part p : b.parts) { c.save(); c.translate((float) p.dx, (float) p.dy); c.rotate((float) Math.toDegrees(p.da)); if (p.art == null) p.art = shape(p); c.drawPath((Path) p.art, ink); c.restore(); } c.restore();
            if (!b.asleep() && b.load > .6) { float x = (float) b.sx, y = (float) b.sy, k = (float) Math.min(1, b.load) * 1.3f; Path q = new Path(); q.moveTo(x - 5, y - 12); q.lineTo(x + 7 * k, y - 22 * k); q.lineTo(x - 6 * k, y - 32 * k); q.lineTo(x + 5 * k, y - 46 * k); c.drawPath(q, ink); q = new Path(); q.moveTo(x + 5, y + 12); q.lineTo(x - 7 * k, y + 22 * k); q.lineTo(x + 6 * k, y + 32 * k); c.drawPath(q, ink); } // where it is about to go
            if (shake != 0) for (World.Joint j : b.joints) if (j.side != null && j.load > .6) { double[] s = b.spot(j); float x = (float) s[0], y = (float) s[1] - 26, k = (float) Math.min(1, j.load); c.drawLine(x - 14 * k, y, x - 26 * k, y - 16 * k, ink); c.drawLine(x, y - 6, x, y - 6 - 20 * k, ink); c.drawLine(x + 14 * k, y, x + 26 * k, y - 16 * k, ink); } }
        long t0 = SystemClock.uptimeMillis();
        for (float[] b : bits) { float z = b[6]; c.drawLine(b[0] - z * (float) Math.cos(b[4]), b[1] - z * (float) Math.sin(b[4]), b[0] + z * (float) Math.cos(b[4]), b[1] + z * (float) Math.sin(b[4]), ink); }
        for (float[] k : cracks) { float age = (t0 - (long) k[2] - base) / 1000f, in = 24 + age * 170, out = in + Math.max(8, 46 - age * 70); if (age < .55f) for (int i = 0; i < 9; i++) { double q = i * .698 + k[3]; c.drawLine(k[0] + in * (float) Math.cos(q), k[1] + in * (float) Math.sin(q), k[0] + out * (float) Math.cos(q), k[1] + out * (float) Math.sin(q), ink); }
            if (k != cracks.get(cracks.size() - 1)) continue;
            txt.setTextSize(k[4] > 0 ? 110 : 64); c.save(); c.rotate(-9, k[0], k[1]); c.drawText(k[4] == 1 ? "BAM!" : k[4] == 2 ? "SNAP!" : k[4] == 4 ? "ZZAPP!" : "krk!", k[0], k[1] - 80 - age * 60, txt); c.restore(); }
        float grown = (float) (w.ball / World.BALL); c.save(); c.scale(grown, grown, (float) w.bean.x, (float) w.bean.y);
        if (state != WET) bean(c, (float) w.bean.x, (float) w.bean.y - (state == PARTY && odd ? 34 + (float) mood * 60 : 0), odd);
        c.restore(); if (siege) powers(c, (float) w.bean.x, (float) w.bean.y);
        c.restore(); 
        txt.setTextSize(48); String[] t = line.split("\n"); for (int i = 0; i < t.length; i++) c.drawText(t[i], 632, 170 + i * 72, txt);
        txt.setTextSize(36); txt.setTextAlign(Paint.Align.LEFT); if (siege) { txt.setTextSize(64); c.drawText((int) held + " s", 60, 92, txt); txt.setTextSize(36); c.drawText(best > 0 ? "best " + best : "", 230, 88, txt); if (stage > 0) { txt.setTextAlign(Paint.Align.RIGHT); c.drawText("stage " + stage, 1204, 88, txt); txt.setTextAlign(Paint.Align.LEFT); } }
        else c.drawText((level + 1) + (wet > 0 ? "     " + wet + (wet == 1 ? " bean lost" : " beans lost") : ""), 60, 80, txt);
        txt.setTextAlign(Paint.Align.RIGHT); if (!siege) c.drawText("again", 1204, 80, txt); txt.setTextAlign(Paint.Align.CENTER);
    }
    /** a piece that broke out of a line has no stroke of its own any more */
    static Path shape(World.Part p) { Path q = new Path(); float x = (float) p.px[0], y = (float) p.py[0]; q.moveTo(x, y); for (int i = 1; i < p.px.length; i++) { float u = (float) p.px[i], v = (float) p.py[i]; q.quadTo(x, y, (x + u) / 2, (y + v) / 2); x = u; y = v; } q.lineTo(x, y); return q; }
    void bean(Canvas c, float x, float y, boolean odd) {
        boolean walks = w.walk != 0 && state == PLAY, air = !w.stands && state == PLAY, waits = !walks && !air && state == PLAY; float d = w.walk < 0 ? -1 : 1, s = .1625f, cy = y - 19, foot = y + (float) World.BALL;
        if (w.berserk && state != WET) { mad(c, x, cy, foot, d, s, odd); return; }
        body.draw(c, x, cy, s * d, s, walks ? odd ? -4 : 4 : 0, ink);
        for (int i = 0; i < 2; i++) { float hx = x + d * (i == 0 ? -24 : 20), st = air ? -14 : walks ? (odd == (i == 0) ? 16 : -12) : 0, fy = air ? foot - 6 : walks && odd == (i == 0) ? foot - 8 : foot; c.drawLine(hx, y + 26, hx + d * st, fy, ink); c.drawLine(hx + d * st, fy, hx + d * (st + 16), fy, ink); }
        for (int i = 0; i < 2; i++) { float ex = x + d * (24 + i * 28), ey = cy - 7; if (waits && frame % 5 == 4) { c.drawLine(ex - 9, ey, ex + 9, ey, ink); continue; } // it blinks
            c.drawCircle(ex, ey, air ? 12 : 10, ink); c.drawCircle(ex + d * 3, ey + (air ? 4 : 1), 4, dot); }
        double mad = state == PARTY ? mood : Math.max(w.rage, Math.max(w.temper * .4, w.clock < w.ram ? 1 : 0)); // brows, then teeth, then steam
        if (mad > .3) { float k = (float) Math.min(1, mad) * 11; for (int i = 0; i < 2; i++) { float ex = x + d * (24 + i * 28), ey = cy - 20; float in = i == 0 ? 1 : -1; c.drawLine(ex - d * in * 14, ey - k, ex + d * in * 12, ey + k * .7f, ink); } }
        if (w.dig && state == PLAY) for (int i = 0; i < 4; i++) { float gx = x + (i - 1.5f) * 34 + (odd ? 9 : -9); c.drawLine(gx, foot - 14, gx + (odd ? -12 : 12), foot + 12, ink); } // claws at work
        if (mad > .75) for (int i = 0; i < 3; i++) { float sx = x - d * (6 + i * 24), sy = cy - 74 - (odd ? 12 : 0) - i % 2 * 10; Path q = new Path(); q.moveTo(sx, sy + 14); q.quadTo(sx + 12, sy + 4, sx, sy - 6); q.quadTo(sx - 12, sy - 16, sx, sy - 26); c.drawPath(q, ink); }
        float mx = x + d * 38, my = cy + 17; if (state == PARTY && mad > .55) grin(c, mx - 4, my, 24, 13); // she is there, and somebody will pay for it
        else if (state == PARTY && mad > .3) { Path q = new Path(); q.moveTo(mx - 15, my + 3); q.quadTo(mx + 4, my + 7, mx + 15, my - 9); c.drawPath(q, ink); } // a smirk
        else if (mad > .55) { Path q = new Path(); q.moveTo(mx - 15, my + 4); for (int i = 1; i <= 5; i++) q.lineTo(mx - 15 + i * 6, my + (i % 2 == 0 ? 4 : -4)); c.drawPath(q, ink); } else if (state == PARTY) c.drawArc(mx - 13, my - 12, mx + 13, my + 9, 15, 150, false, ink); else if (air) c.drawCircle(mx, my + 1, 6, ink); else c.drawLine(mx - 10, my, mx + 10, my, ink);
    }
    /** bared teeth, w and h half of its size */
    void grin(Canvas c, float x, float y, float w, float h) {
        Path q = new Path(); q.moveTo(x - w, y - h * .6f); q.quadTo(x, y, x + w, y - h); q.quadTo(x + w * .8f, y + h, x, y + h); q.quadTo(x - w * .8f, y + h, x - w, y - h * .6f); q.close(); c.drawPath(q, white); c.drawPath(q, ink);
        c.drawLine(x - w * .8f, y + h * .25f, x + w * .85f, y + h * .1f, ink); for (int i = -2; i <= 2; i++) c.drawLine(x + i * w * .32f, y - h * .3f, x + i * w * .3f, y + h * .8f, ink);
    }
    /** she has lost it: nothing about her holds still */
    void mad(Canvas c, float x, float y, float foot, float d, float s, boolean odd) {
        c.save(); c.translate(rnd.nextInt(15) - 7, rnd.nextInt(11) - 5); float turn = w.god() ? rnd.nextInt(17) - 8 : w.stands ? rnd.nextInt(37) - 18 : frame * 47 % 360; c.save(); c.rotate(turn, x, y + 6); // in the air she tumbles
        float big = 1 + rnd.nextFloat() * .22f; body.draw(c, x, y, s * d * big, s * (2.05f - big), 0, ink);
        for (int i = 0; i < 7; i++) { double q = -2.7 + i * .37; float r = 66 + rnd.nextInt(10), l = 16 + rnd.nextInt(24); c.drawLine(x + r * (float) Math.cos(q), y + r * .8f * (float) Math.sin(q), x + (r + l) * (float) Math.cos(q + .12), y + (r + l) * .85f * (float) Math.sin(q + .12), ink); } // her hair stands up
        for (int i = 0; i < 2; i++) { float ex = x + d * (18 + i * 38), ey = y - 12, r = odd == (i == 0) ? 20 : 12; c.drawCircle(ex, ey, r, white); c.drawCircle(ex, ey, r, ink);
            if (r > 15) { Path q = new Path(); for (int k = 0; k <= 22; k++) { float a = k * .62f + frame, z = k * .72f, px = ex + z * (float) Math.cos(a), py = ey + z * (float) Math.sin(a); if (k == 0) q.moveTo(px, py); else q.lineTo(px, py); } c.drawPath(q, ink); } else c.drawCircle(ex + rnd.nextInt(9) - 4, ey + rnd.nextInt(9) - 4, 3, dot);
            float in = i == 0 ? 1 : -1; c.drawLine(ex - d * in * 18, ey - 36, ex + d * in * 14, ey - 18, ink); }
        if (state == PARTY) grin(c, x + d * 34, y + 24, 36, 17); else { float o = 13 + rnd.nextInt(8); RectF m = new RectF(x + d * 36 - 22, y + 20 - o * .6f, x + d * 36 + 22, y + 20 + o); c.drawOval(m, white); c.drawOval(m, ink); for (int i = -1; i <= 1; i++) { c.drawLine(m.centerX() + i * 11 - 5, m.top + 3, m.centerX() + i * 11, m.top + 11, ink); c.drawLine(m.centerX() + i * 11, m.top + 11, m.centerX() + i * 11 + 5, m.top + 3, ink); } } // screaming
        for (int i = 0; i < 4; i++) { float hx = x - 34 + i * 22, a = rnd.nextInt(41) - 20; c.drawLine(hx, y + 44, hx + a, foot - rnd.nextInt(12), ink); } // too many legs, that is how fast they go
        c.restore();
        if (state == PLAY) { txt.setTextSize(40 + rnd.nextInt(22)); c.save(); c.rotate(rnd.nextInt(31) - 15, x, y - 130); c.drawText(new String[]{"#@!%&", "AAAAA", "!!?!", "GRRAAH", "@#$!!"}[frame / 5 % 5], x, y - 118, txt); c.restore(); }
        c.restore();
    }
    /** the ground cracks, she screams, and then there is light */
    void powers(Canvas c, float x, float y) {
        float b = (float) w.ball, g = (float) w.ry;
        if (w.quaked > 0 && w.clock - w.quaked < .5) for (int d = -1; d <= 1; d += 2) { Path q = new Path(); q.moveTo(x + d * b * .5f, g); for (int i = 1; i <= 7; i++) q.lineTo(x + d * (b * .5f + i * 44), g + (i % 2 == 0 ? -4 : 1) * (10 + rnd.nextInt(24))); c.drawPath(q, ink); }
        if (w.shouted > 0 && w.clock - w.shouted < .7) { for (int i = 0; i < 5; i++) { float r = b * 1.3f + i * 70 + (float) (w.clock - w.shouted) * 200; c.drawArc(x - r, y - r, x + r, y + r, -24, 48, false, ink); } txt.setTextSize(100 + stage * 4); c.save(); c.rotate(-6, x, y); c.drawText(stage % 2 == 0 ? "BEEEAAAN!" : "ZAAAAG!", Math.min(860, x + 200), y - b - 130, txt); c.restore(); }
        for (Disaster d : w.dooms) sky.draw(c, w, d, frame); if (state == PLAY && started) sky.wish(c, w, frame);
        if (w.clock < w.dazed) for (int i = 0; i < 3; i++) { double q = frame * .7 + i * 2.1; float sx = x + (float) Math.cos(q) * b * .9f, sy = y - b * 1.45f + (float) Math.sin(q) * 14; for (int k = 0; k < 3; k++) { float u = 11 * (float) Math.cos(k * 1.047), v = 11 * (float) Math.sin(k * 1.047); c.drawLine(sx - u, sy - v, sx + u, sy + v, ink); } } // she sees stars
        if (w.clock < w.sick) for (int i = 0; i < 7; i++) c.drawCircle(x + (rnd.nextFloat() - .5f) * b * 1.5f, y + (rnd.nextFloat() - .6f) * b * 1.2f, 5, i % 2 == 0 ? dot : ink); // spots
        if (!w.god()) return;
        float r = (float) w.aura(); c.drawOval(x - b * .8f, y - b * 1.9f, x + b * .8f, y - b * 1.55f, ink); c.drawOval(x - b * .7f, y - b * 1.86f, x + b * .7f, y - b * 1.6f, ink); // a halo, of all things
        int n = Math.min(16, 5 + stage - World.GOD); for (int i = 0; i < n; i++) { double q = (i + rnd.nextFloat() * .7) * 6.283 / n; Path p = new Path(); for (int k = 0; k <= 5; k++) { double l = b * 1.05 + (r * 1.15 - b * 1.05) * k / 5, z = q + (k % 2 == 0 ? .1 : -.1) * (k == 0 ? 0 : 1); float px = x + (float) (l * Math.cos(z)), py = y + (float) (l * Math.sin(z)); if (k == 0) p.moveTo(px, py); else p.lineTo(px, py); } c.drawPath(p, ink); } // lightning, as far as it burns
    }
}
