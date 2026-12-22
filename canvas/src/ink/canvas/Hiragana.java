package ink.canvas;
import android.content.SharedPreferences;
import android.graphics.*;
import android.util.Log;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * One hiragana at a time, at first five seconds to write it, then as many as the user just about needs. The next one is there at once; what was wrong with the last one stands small beside it.
 * What went wrong comes back soon and more often, what went right less and less. It goes on until the user stops it; an x means: i do not know it.
 * Before that, learning: every character once, in order, without a clock, from memory. A tap on the corner shows it for two seconds.
 * There, too, what needed help (a wrong try, a look, a long time) comes back after a few others, until it goes without.
 */
class Hiragana implements Thing {
    static final int TOP = 400;
    static final Typeface JP = Typeface.create("serif", Typeface.NORMAL), EN = Typeface.create("sans-serif", Typeface.NORMAL);
    final Main m; final SharedPreferences prefs; final List<Kana> all = new ArrayList<>(); final Random rnd = new Random();
    JSONObject weights = new JSONObject(); final Map<Kana, Integer> due = new HashMap<>(); final ArrayDeque<Kana> recent = new ArrayDeque<>();
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    Kana now, last; Kana.Verdict verdict, was; List<Stroke> ink = new ArrayList<>(), wasInk = new ArrayList<>(); // was...: of the last one
    static final RectF CORNER = new RectF(60, 40, 320, 340); long peek; // until when the corner shows it
    long stray; // a stroke begun before this cannot be meant for the new one yet
    long start, stepped, busy, ended; float seconds; double had; int count, right, wrong, blanks, nextId = 1; double limit = 5000; int lesson, turn, misses, looks, tries, begun; long began; boolean retry; final Map<Kana, int[]> again = new LinkedHashMap<>(); // to come back while learning: when, and how often still
    static final int OPEN = 4; // so many of them, and nothing new comes before they are seen to
    final Map<String, RectF> buttons = new LinkedHashMap<>(); // lesson: how far the learning is
    boolean rest = true, lost, half, learn, skip, gaveUp, late, good, dirty = true, flash = true;

    Hiragana(Main m) {
        this.m = m; prefs = m.getSharedPreferences("hiragana", 0); p.setTextLocale(Locale.JAPAN);
        line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND); line.setStrokeJoin(Paint.Join.ROUND);
        try (InputStream in = m.getAssets().open("hiragana.json")) {
            ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            JSONArray a = new JSONObject(new String(b.toByteArray(), StandardCharsets.UTF_8)).getJSONArray("kana");
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Kana k = new Kana(o.getString("k"), o.getString("r"), strokes(o.getJSONArray("s"))); all.add(k);
                JSONArray also = o.optJSONArray("also"); for (int j = 0; also != null && j < also.length(); j++) k.also.add(new Kana(k.kana, k.romaji, strokes(also.getJSONArray(j)))); }
            limit = prefs.getFloat("limit", 5000); lesson = prefs.getInt("lesson", 0);
            JSONObject o = prefs.contains("again") ? new JSONObject(prefs.getString("again", "{}")) : null; weights = new JSONObject(prefs.getString("weights", "{}"));
            for (int i = 0; i < all.size(); i++) { Kana k = all.get(i); int need = o != null ? o.optInt(k.kana) : i < lesson && weight(k) > 1 ? 1 : 0; if (need > 0) again.put(k, new int[]{ 0, need }); }
        } catch (IOException | JSONException e) { Log.e(Main.TAG, "hiragana", e); }
    }
    static float[][] strokes(JSONArray s) throws JSONException {
        float[][] f = new float[s.length()][]; for (int j = 0; j < f.length; j++) { JSONArray q = s.getJSONArray(j); f[j] = new float[q.length()]; for (int k = 0; k < f[j].length; k++) f[j][k] = (float) q.getDouble(k); }
        return f;
    }
    /** the time for this one: more strokes, more time */
    double allowed(Kana k) { return limit * (.7 + .15 * k.model.length); }
    /** A little less time after every success, clearly more after being too slow: that settles where about four of five succeed. */
    void adapt(boolean slow) {
        if (good) limit *= seconds * 1000 < .6 * allowed(now) ? .9 : .97; else if (slow) limit *= 1.12; else if (was != null && !was.shape) limit *= 1.04;
        limit = Math.max(1000, Math.min(8000, limit)); prefs.edit().putFloat("limit", (float) limit).apply();
    }
    double weight(Kana k) { return weights.optDouble(k.kana, 1); }

    void ask() {
        rest = false; if (learn) {
            if (!retry) { Kana k = lesson(); misses = looks = tries = 0; began = System.currentTimeMillis() + 450; if (k != null) { begin(k); return; }
                learn = false; lesson = 0; last = null; limit = 5000; flash = true; prefs.edit().putFloat("limit", 5000).putInt("lesson", 0).putString("again", "{}").apply(); } // all known: now the test
            else { begin(now); peek = tries > 1 ? Long.MAX_VALUE : System.currentTimeMillis() + 3900; return; } // wrong: there it is, with what to look at marked
        }
        count++; Kana next = null;
        for (Kana k : due.keySet()) if (due.get(k) <= count && k != now && (next == null || due.get(k) < due.get(next))) next = k;
        if (next == null) {
            double sum = 0; for (Kana k : all) if (!recent.contains(k) && !due.containsKey(k)) sum += weight(k);
            double r = rnd.nextDouble() * sum; for (Kana k : all) if (!recent.contains(k) && !due.containsKey(k)) { next = k; if ((r -= weight(k)) <= 0) break; }
        }
        due.remove(next); recent.add(next); if (recent.size() > 3) recent.poll();
        begin(next);
    }
    /** what to learn next: one that is due again, or a new one; null: nothing is left */
    Kana lesson() {
        turn++; Kana k = null; for (Kana x : again.keySet()) if (x != now && (k == null || again.get(x)[0] < again.get(k)[0])) k = x;
        if (k != null && (again.get(k)[0] <= turn || again.size() >= OPEN || lesson >= all.size())) return k;
        return lesson < all.size() ? all.get(lesson) : again.isEmpty() ? null : again.keySet().iterator().next();
    }
    /** done with one while learning: how much help did it need? */
    void learned() {
        int help = misses + looks + (gaveUp ? 3 : 0) + (int) Math.min(3, Math.max(0, System.currentTimeMillis() - began) / 8000); int[] a = again.get(now);
        if (help > 0) again.put(now, new int[]{ turn + (help > 2 ? 3 : 4), help > 2 ? 2 : 1 });
        else if (a != null) { if (--a[1] <= 0) again.remove(now); else a[0] = turn + 7; }
        if (lesson < all.size() && now == all.get(lesson)) lesson++;
        if (help > 0) try { weights.put(now.kana, Math.max(weight(now), help > 2 ? 3 : 2)); } catch (JSONException e) { Log.e(Main.TAG, "weight", e); }
        JSONObject o = new JSONObject(); try { for (Kana k : again.keySet()) o.put(k.kana, again.get(k)[1]); } catch (JSONException e) { Log.e(Main.TAG, "again", e); }
        prefs.edit().putInt("lesson", lesson).putString("again", o.toString()).putString("weights", weights.toString()).apply();
        m.event("learned", "kana", now.kana, "misses", misses, "looks", looks, "help", help);
    }
    void begin(Kana k) {
        if (++begun % 5 == 0 || peek > 0 && k != now) flash = true; // a clean panel: what was there before shines through, and would give it away
        stray = System.currentTimeMillis() + 450; now = k; gaveUp = false; peek = 0; ink = new ArrayList<>(); verdict = null; long t = System.currentTimeMillis(); start = t + (flash ? 1050 : 450); busy = ended = t; dirty = true; m.event("clear"); // the panel needs that long to show it
    }
    void done() {
        boolean blank = ink.isEmpty() && !gaveUp; if (gaveUp) { verdict = null; ink = new ArrayList<>(); }
        seconds = Math.max(0, ended - start) / 1000f; had = allowed(now) / 1000; late = !learn && !blank && !gaveUp && seconds > had + .1;
        good = verdict != null && verdict.right() && !late; last = now; was = verdict; wasInk = ink; blanks = blank ? blanks + 1 : 0;
        if (blanks > 2) { ask(); return; } // nobody is writing: it goes on, but nothing is held against anyone
        double w = weight(now); boolean known = verdict != null && verdict.shape;
        if (!learn) {
            adapt(late || blank);
            if (good) { right++; if (w > 1) due.put(now, count + 8); w = w > 1 ? Math.max(1, w / 2) : Math.max(.1, w / 2); }
            else { wrong++; due.put(now, count + (known ? 4 : 3)); w = Math.min(8, Math.max(1, w) * (known ? 2 : 3)); }
        }
        try { weights.put(now.kana, w); } catch (JSONException e) { Log.e(Main.TAG, "weight", e); }
        prefs.edit().putString("weights", weights.toString()).apply();
        m.event("kana", "kana", now.kana, "good", good, "learn", learn, "x", gaveUp, "seconds", Math.round(seconds * 10) / 10.0, "had", Math.round(had * 10) / 10.0, "said", good ? "" : reason());
        if (learn) { retry = !good && !skip; if (retry) { tries++; misses += gaveUp ? 3 : 1; } else learned(); skip = false; } // an x: it is shown, and then to be written
        ask();
    }
    void press(String b) {
        switch (b) {
            case "learn": case "test": learn = b.equals("learn"); retry = false; last = null; blanks = 0; flash = true; ask(); break;
            case "see": if (peek == Long.MAX_VALUE) break; looks++; busy = System.currentTimeMillis(); peek = busy + 2400; dirty = true; break; // the panel takes the first 400
            case "next": gaveUp = skip = true; done(); break;
            case "stop": rest = true; dirty = flash = true; m.event("clear"); break;
        }
    }
    String reason() {
        if (was == null || was.strokes == 0) return "this one";
        if (!was.shape && was.bad.isEmpty() && was.all == null && !was.pieces) return "not it";
        List<String> r = new ArrayList<>();
        if (was.strokes != was.wanted) r.add(was.wanted + (was.wanted == 1 ? " stroke" : " strokes") + ", not " + was.strokes);
        if (was.order != null) { int[] n = new int[was.order.length]; for (int i = 0; i < n.length; i++) n[was.order[i]] = i + 1; StringBuilder b = new StringBuilder("order: you wrote"); for (int i : n) b.append(' ').append(i); r.add(b.toString()); }
        if (was.order != null) return String.join(",  ", r); // one thing at a time
        for (int i : was.reversed) r.add("stroke " + (i + 1) + " goes the other way");
        for (int i : was.partly) r.add("part of stroke " + (i + 1) + " is missing"); if (was.worst >= 0 && was.hints.isEmpty()) r.add("stroke " + (was.worst + 1) + " is off");
        for (Map.Entry<Integer,String> h : was.hints.entrySet()) r.add("stroke " + (h.getKey() + 1) + (h.getValue().isEmpty() ? " is off" : ": " + h.getValue()));
        if (was.all != null) r.add(0, was.all);
        if (late) r.add(String.format(Locale.ROOT, "%.1f s, you had %.1f", seconds, had));
        return String.join(was.hints.isEmpty() ? ",  " : "   ", r);
    }

    // ---- hands
    void look() {
        verdict = null; if (ink.isEmpty()) return; float[][] f = new float[ink.size()][];
        for (int i = 0; i < f.length; i++) { Stroke s = ink.get(i); f[i] = new float[2 * s.n]; for (int j = 0; j < s.n; j++) { f[i][2*j] = s.x[j]; f[i][2*j+1] = s.y[j]; } }
        gaveUp = Kana.crossed(f, now.model.length == 1); half = Kana.half(f[f.length-1]); verdict = gaveUp ? null : now.judge(f, all); lost = verdict != null && !verdict.shape && verdict.strokes < verdict.wanted && now.begun(f) > .16f; // this will not become it any more: no use waiting for the rest
    }
    @Override public void pen(Stroke s) {
        if (all.isEmpty() || rest) return;
        if (s.box.width() < 14 && s.box.height() < 14) return; // the pen touched down: no stroke is that small
        if (!learn && ink.isEmpty() && last != null && last != now && wasInk.isEmpty() && s.t < stray) { stray = s.t + s.dt[s.n - 1] + 500; dirty = true; return; } // time ran out just as they began: that was for the last one
        s.id = nextId++; ink.add(s); busy = System.currentTimeMillis(); ended = s.t + s.dt[s.n - 1]; look();
        try { m.write(s.json()); } catch (JSONException e) { Log.e(Main.TAG, "json", e); }
        if (gaveUp) done(); // at once
    }
    @Override public void step() {
        long t = System.currentTimeMillis(); if (stepped > 0 && t - stepped > 500) { start += t - stepped; busy += t - stepped; began += t - stepped; } stepped = t; // the list was open, or the page hidden
        if (rest) return; if (peek > 0 && t > peek) { peek = 0; dirty = flash = true; }
        if (m.pen.down || m.pen.soft != null) { busy = t; return; }
        if (gaveUp) { done(); return; } long still = t - busy; if (still < 250) return; boolean over = !learn && t - start > allowed(now); // whoever has begun may finish: it is late then, but not cut off
        if (over && (ink.isEmpty() || still > 700) || verdict != null && still > (verdict.right() ? 250 : verdict.strokes >= verdict.wanted || lost ? half ? 1000 : 500 : verdict.shape ? 1300 : learn ? 8000 : 2500)) done();
    }
    @Override public boolean tap(float x, float y) {
        for (Map.Entry<String, RectF> b : new ArrayList<>(buttons.entrySet())) if (b.getValue().contains(x, y)) { press(b.getKey()); return true; }
        if (rest || y > TOP) return false; if (!learn && ink.isEmpty()) { gaveUp = true; done(); } return true; // up there: the same as an x
    }
    @Override public void erase(Stroke path) { if (rest) return; ink.removeIf(s -> { for (int i = 0; i < path.n; i++) if (s.hit(path.x[i], path.y[i], 14)) return true; return false; }); look(); dirty = true; }
    @Override public void undo() { if (!rest && !ink.isEmpty()) { ink.remove(ink.size() - 1); look(); dirty = true; } }
    @Override public float top() { return rest ? 1500 : TOP; }

    // ---- picture
    @Override public int pace() { return 0; }
    @Override public boolean dirty() { return dirty; }
    @Override public boolean fresh() { dirty = false; boolean f = flash; flash = false; return f; }
    @Override public void resumed() {}
    void say(Canvas c, String t, float x, float y, float size, Typeface f, Paint.Align a) { p.setTypeface(f); p.setTextSize(size); p.setTextAlign(a); p.setColor(Color.BLACK); float w = p.measureText(t); if (w > 1180) p.setTextSize(size * 1180 / w); c.drawText(t, x, y, p); }
    void button(Canvas c, String t, float x, float y, float size) {
        p.setTypeface(EN); p.setTextSize(size); float w = p.measureText(t) / 2 + size * .6f; RectF r = new RectF(x - w, y - size * 1.25f, x + w, y + size * .6f);
        line.setStrokeWidth(2); line.setColor(Color.BLACK); c.drawRoundRect(r, 12, 12, line); say(c, t, x, y, size, EN, Paint.Align.CENTER); r.inset(-14, -18); buttons.put(t, r);
    }
    /** strokes in a square, each with its number where it begins */
    void show(Canvas c, float[][] s, float x, float y, float size) { show(c, s, x, y, size, Collections.emptySet()); }
    /** the right form of the last one, and on it what was wrong */
    void model(Canvas c, Kana k, float x, float y, float size) {
        Set<Integer> bad = new HashSet<>(); if (k == last && !good && was != null) { bad.addAll(was.bad); if (was.wanted < k.raw.length && bad.contains(was.wanted - 1)) bad.add(k.raw.length - 1); } // written joined: both parts
        show(c, k.raw, x, y, size, bad);
    }
    void show(Canvas c, float[][] s, float x, float y, float size, Set<Integer> marked) {
        float x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f; for (float[] q : s) for (int i = 0; i < q.length; i += 2) { x0 = Math.min(x0, q[i]); x1 = Math.max(x1, q[i]); y0 = Math.min(y0, q[i+1]); y1 = Math.max(y1, q[i+1]); }
        float k = size / Math.max(1, Math.max(x1 - x0, y1 - y0)), dx = x + (size - (x1 - x0) * k) / 2 - x0 * k, dy = y + (size - (y1 - y0) * k) / 2 - y0 * k; line.setStrokeWidth(5); line.setColor(Color.BLACK);
        for (int j : marked) if (j < s.length) { float[] q = s[j]; Path a = new Path(); a.moveTo(q[0] * k + dx, q[1] * k + dy); for (int i = 2; i < q.length; i += 2) a.lineTo(q[i] * k + dx, q[i+1] * k + dy); line.setStrokeWidth(26); line.setColor(0xFFC4C4C4); c.drawPath(a, line); }
        line.setStrokeWidth(5); line.setColor(Color.BLACK);
        for (int j = 0; j < s.length; j++) { float[] q = s[j]; if (q.length < 4) continue; Path a = new Path(); a.moveTo(q[0] * k + dx, q[1] * k + dy); for (int i = 2; i < q.length; i += 2) a.lineTo(q[i] * k + dx, q[i+1] * k + dy); c.drawPath(a, line);
            float nx = q[0] * k + dx - 18, ny = q[1] * k + dy - 8; if (marked.contains(j)) { p.setColor(Color.BLACK); c.drawCircle(nx, ny - 9, 19, p); }
            say(c, String.valueOf(j + 1), nx, ny, 26, EN, Paint.Align.CENTER); if (marked.contains(j)) { p.setColor(Color.WHITE); c.drawText(String.valueOf(j + 1), nx, ny, p); } }
    }
    /** in the writing box, to be traced: after more than three wrong tries */
    void under(Canvas c, Kana kana) {
        float x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f; for (float[] q : kana.raw) for (int i = 0; i < q.length; i += 2) { x0 = Math.min(x0, q[i]); x1 = Math.max(x1, q[i]); y0 = Math.min(y0, q[i+1]); y1 = Math.max(y1, q[i+1]); }
        float k = 480 / Math.max(1, Math.max(x1 - x0, y1 - y0)), dx = 632 - (x0 + x1) / 2 * k, dy = 910 - (y0 + y1) / 2 * k; line.setStrokeWidth(24); line.setColor(0xFFD0D0D0);
        for (float[] q : kana.raw) { Path a = new Path(); a.moveTo(q[0] * k + dx, q[1] * k + dy); for (int i = 2; i < q.length; i += 2) a.lineTo(q[i] * k + dx, q[i+1] * k + dy); c.drawPath(a, line); }
        for (int j = 0; j < kana.raw.length; j++) say(c, String.valueOf(j + 1), kana.raw[j][0] * k + dx - 30, kana.raw[j][1] * k + dy - 14, 34, EN, Paint.Align.CENTER);
    }
    void right(Canvas c, float x) {
        say(c, last.kana, x, 130, 80, JP, Paint.Align.LEFT); line.setStrokeWidth(5); line.setColor(Color.BLACK); c.drawLine(x + 105, 105, x + 122, 124, line); c.drawLine(x + 122, 124, x + 154, 76, line);
        if (!learn) say(c, String.format(Locale.ROOT, "%.1f s", seconds), x, 180, 30, EN, Paint.Align.LEFT);
    }
    void yours(Canvas c) {
        if (wasInk.isEmpty()) return; float[][] f = new float[wasInk.size()][];
        for (int i = 0; i < f.length; i++) { Stroke s = wasInk.get(i); f[i] = new float[2 * s.n]; for (int j = 0; j < s.n; j++) { f[i][2*j] = s.x[j]; f[i][2*j+1] = s.y[j]; } }
        show(c, f, 980, 50, 210); say(c, "yours", 1085, 310, 28, EN, Paint.Align.CENTER);
    }
    @Override public void draw(Canvas c) {
        c.drawColor(Color.WHITE); buttons.clear();
        if (rest) {
            say(c, "hiragana", 632, 380, 110, EN, Paint.Align.CENTER);
            button(c, "learn", 440, 560, 60); button(c, "test", 824, 560, 60);
            say(c, "learn:  from memory, until you know them. tap the corner to see it." + (lesson > 0 && lesson < all.size() ? "  on from " + all.get(lesson).romaji + "." : ""), 632, 690, 34, EN, Paint.Align.CENTER);
            say(c, String.format(Locale.ROOT, "test:  about %.1f seconds each, until you stop it.", limit / 1000), 632, 745, 34, EN, Paint.Align.CENTER);
            say(c, "you do not know it?  write an x.", 632, 800, 34, EN, Paint.Align.CENTER);
            if (count > 0) { List<Kana> l = new ArrayList<>(); for (Kana k : all) if (weight(k) > 1) l.add(k); l.sort((a, b) -> Double.compare(weight(b), weight(a))); StringBuilder b = new StringBuilder(); for (int i = 0; i < Math.min(12, l.size()); i++) b.append(l.get(i).kana).append(' ');
                say(c, right + " right, " + wrong + " not", 632, 960, 40, EN, Paint.Align.CENTER); if (b.length() > 0) { say(c, "coming back:", 632, 1060, 32, EN, Paint.Align.CENTER); say(c, b.toString().trim(), 632, 1140, 60, JP, Paint.Align.CENTER); } }
            return;
        }
        say(c, now.romaji, 632, 270, 190, EN, Paint.Align.CENTER);
        say(c, learn ? Math.min(lesson + 1, all.size()) + " / " + all.size() + (again.isEmpty() ? "" : "   +" + again.size()) : String.format(Locale.ROOT, "%.1f s", allowed(now) / 1000), 632, 60, 28, EN, Paint.Align.CENTER);
        if (learn) { button(c, "test", 420, 60, 30); button(c, "next", 845, 60, 30); } else button(c, "stop", 845, 60, 30);
        if (learn) {
            line.setStrokeWidth(2); line.setColor(0xFFB0B0B0); c.drawRoundRect(CORNER, 20, 20, line); buttons.put("see", CORNER);
            if (peek > 0) model(c, now, 95, 90, 200); else say(c, "tap to see", 190, 200, 32, EN, Paint.Align.CENTER);
            if (last != null && good) right(c, 1050);
            else if (last == now && !good) { yours(c); say(c, reason(), 632, 372, 34, JP, Paint.Align.CENTER); } // what was wrong, not how it goes
        } else if (last != null) {
            if (good) right(c, 70);
            else { model(c, last, 80, 50, 210); yours(c); say(c, last.kana + "  " + last.romaji, 185, 315, 34, JP, Paint.Align.CENTER); say(c, reason(), 632, 372, 34, JP, Paint.Align.CENTER); }
        }
        line.setStrokeWidth(1.5f); line.setColor(Color.BLACK); c.drawLine(60, TOP, 1204, TOP, line); line.setStrokeWidth(2); line.setColor(0xFFB0B0B0); c.drawRoundRect(new RectF(282, 560, 982, 1260), 20, 20, line);
        if (learn && tries > 3) under(c, now);
        for (Stroke s : ink) c.drawPath(s.path(), m.paper.ink);
    }
}
