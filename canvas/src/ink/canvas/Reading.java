package ink.canvas;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.text.*;
import android.util.Log;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/**
 * The book from KOReader, sentence by sentence, with room to write.
 * Everything known about a sentence was worked out by Yomu beforehand (tools/reading); this shows it, and asks.
 * The buttons are Yomu's: on, back; on twice: meanings; back twice: English; both: furigana. All of it stands over the
 * sentence, one thing at a time, as in KOReader. Under the sentence there is nothing: that is the user's space.
 */
class Reading implements Thing {
    static final int L = 90, R = 1174, EVERY = 0, AGAIN = 8; // EVERY: sentences between questions about a word; 0: none, saying what each sentence means is the job
    static final Typeface JP = Typeface.create("serif", Typeface.NORMAL), EN = Typeface.create("sans-serif", Typeface.NORMAL);
    static final String HANG = "、。，．！？!?」』）〉》…";

    static class Word { int start, len, jlpt, helped; String dict, reading, gloss, kind; }
    static class Sentence { int[] cp; String text, english, by; int chapter; JSONArray ruby, meanings; List<Word> words = new ArrayList<>(); }
    static class Question { int at, type; Word w; boolean shown; } // type 0: read it, 1: what does it mean, 2: write it

    final Main m; final List<String> lines = new ArrayList<>(); JSONObject head; final SharedPreferences prefs; JSONObject asked;
    static final String ON = "›", BACK = "‹"; final Map<String, RectF> buttons = new LinkedHashMap<>(); // where they were drawn last
    JSONObject answers = new JSONObject(); final Set<Integer> sent = new HashSet<>(); int news = -1; // by sentence: what was answered, what is on its way; news: answered while the user was elsewhere
    final Map<Integer, List<Stroke>> ink = new HashMap<>(); List<Stroke> answerInk = new ArrayList<>();
    final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG); final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    int at, since, turns, picked = -1, key, nextId = 1; long keyAt; boolean meanings, furigana, english, dirty = true; String said; Sentence s; Question q;
    float[] cx = new float[0], cw = new float[0], cy = new float[0]; float size, below; // below: where the sentence ends; everything under it is the user's

    // ---- the book
    static File file(Main m) { return new File(m.getExternalFilesDir(null), "reading.jsonl"); }
    static List<String> load(Main m) {
        List<String> l = new ArrayList<>(); if (!file(m).exists()) return l;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(file(m)), StandardCharsets.UTF_8))) { for (String x; (x = r.readLine()) != null; ) l.add(x); }
        catch (IOException e) { Log.e(Main.TAG, "book", e); }
        return l;
    }
    static String bare(String t) { return t.replaceAll("[\\s　]", ""); }
    /** A line shared from the book (KOReader: Share Text) opens the reading there. */
    static boolean goTo(Main m, String text) {
        String t = bare(text); if (t.length() < 4) return false;
        List<String> l = load(m); int from = m.getSharedPreferences("reading", 0).getInt("at", 0), n = l.size() - 1;
        for (int k = 0; k < n; k++) { int i = (from + k) % n; // from where we are, once around
            try { String u = bare(new JSONObject(l.get(i + 1)).getString("t"));
                if (u.contains(t) || u.length() >= 6 && t.contains(u)) { m.getSharedPreferences("reading", 0).edit().putInt("at", i).apply(); return true; } }
            catch (JSONException e) { return false; } }
        return false;
    }

    Reading(Main m) {
        this.m = m; prefs = m.getSharedPreferences("reading", 0); lines.addAll(load(m));
        p.setTextLocale(Locale.JAPAN); line.setStrokeWidth(2);
        try {
            asked = new JSONObject(prefs.getString("asked", "{}"));
            if (lines.isEmpty()) return;
            head = new JSONObject(lines.remove(0)); String title = head.getString("title"); int start = head.getInt("start");
            // another book: where KOReader is. The same book: whichever is further when it was brought anew from another place
            int was = title.equals(prefs.getString("title", "")) ? prefs.getInt("at", start) : -1;
            at = was >= 0 && (start == prefs.getInt("start", -1) || was >= start) ? was : start;
            if (was >= 0) answers = new JSONObject(prefs.getString("answers", "{}"));
            prefs.edit().putString("answers", answers.toString()).putString("title", title).putInt("start", start).apply(); go(Math.min(at, lines.size() - 1));
        } catch (JSONException e) { Log.e(Main.TAG, "book", e); head = null; }
        if (s == null) head = null;
    }
    static Sentence parse(String l) throws JSONException {
        JSONObject o = new JSONObject(l); Sentence s = new Sentence(); s.text = o.getString("t"); s.cp = s.text.codePoints().toArray();
        s.chapter = o.getInt("c"); s.english = o.optString("e"); s.by = o.optString("k"); s.ruby = o.getJSONArray("r"); s.meanings = o.getJSONArray("m");
        JSONArray a = o.getJSONArray("w");
        for (int i = 0; i < a.length(); i++) { JSONArray x = a.getJSONArray(i); Word w = new Word(); w.start = x.getInt(0); w.len = x.getInt(1); w.dict = x.getString(2);
            w.reading = x.getString(3); w.gloss = x.getString(4); w.kind = x.getString(5); w.jlpt = x.getInt(6); w.helped = x.getInt(7); s.words.add(w); }
        return s;
    }
    void clean() { answerInk = new ArrayList<>(); picked = -1; meanings = furigana = english = false; said = null; turns++; dirty = true; m.event("clear"); }
    void go(int i) {
        if (head == null || i < 0 || i >= lines.size()) return;
        try { s = parse(lines.get(i)); } catch (JSONException e) { Log.e(Main.TAG, "sentence " + i, e); return; }
        at = i; q = null; if (news == i) news = -1; clean(); prefs.edit().putInt("at", at).apply(); m.event("reading", "at", at);
    }
    void on() {
        if (q != null) { if (!q.shown) { q.shown = true; dirty = true; } else grade(true); return; }
        if (EVERY > 0 && ++since >= EVERY && question()) { since = 0; return; }
        go(at + 1);
    }
    void back() { if (q != null) { if (q.shown) grade(false); else go(at); return; } since = Math.max(0, since - 1); go(at - 1); }

    // ---- questions: words of the last sentences, first those that went wrong before and those Yomu was asked about
    static boolean kanji(String t) { return t.codePoints().anyMatch(c -> c >= 0x4E00 && c <= 0x9FFF); }
    boolean question() {
        Question best = null; double top = 0; Random rnd = new Random();
        try {
            for (Iterator<String> it = asked.keys(); it.hasNext(); ) { String k = it.next(); JSONArray a = asked.getJSONArray(k); // right in a row, wrong, asked at, its sentence
                if (a.getInt(0) > 0 || a.getInt(1) == 0 || Math.abs(at - a.getInt(2)) < AGAIN || a.getInt(3) >= lines.size()) continue;
                for (Word w : parse(lines.get(a.getInt(3))).words) if (w.dict.equals(k)) { double v = 20 + a.getInt(1) + rnd.nextDouble(); if (v > top) { top = v; best = ask(a.getInt(3), w, rnd); } } }
            for (int i = Math.max(0, at - EVERY + 1); i <= at; i++) { Sentence x = parse(lines.get(i));
                for (Word w : x.words) {
                    if (!w.kind.equals("word") || w.reading.isEmpty() || w.gloss.isEmpty() || !kanji(w.dict)) continue;
                    if (w.jlpt == 0 && !kanji(sub(x, w))) continue; // grammar and rare spellings
                    JSONArray a = asked.optJSONArray(w.dict); if (a != null && (a.getInt(0) > 1 || Math.abs(at - a.getInt(2)) < AGAIN)) continue;
                    double v = 3 * Math.min(3, w.helped) + (w.jlpt == 0 ? 2 : 5 - w.jlpt) + 2 * rnd.nextDouble() + .01; if (v > top) { top = v; best = ask(i, w, rnd); }
                } }
            if (best == null) return false;
            s = parse(lines.get(best.at));
        } catch (JSONException e) { Log.e(Main.TAG, "question", e); return false; }
        q = best; clean(); return true;
    }
    Question ask(int i, Word w, Random rnd) throws JSONException {
        Question x = new Question(); x.at = i; x.w = w; x.type = kanji(sub(parse(lines.get(i)), w)) ? rnd.nextInt(3) : 1; return x;
    }
    static String sub(Sentence s, Word w) { return new String(s.cp, w.start, Math.min(w.len, s.cp.length - w.start)); }
    void grade(boolean knew) {
        try { JSONArray a = asked.optJSONArray(q.w.dict); if (a == null) a = new JSONArray("[0,0,0,0]");
            asked.put(q.w.dict, new JSONArray().put(knew ? a.getInt(0) + 1 : 0).put(a.getInt(1) + (knew ? 0 : 1)).put(at).put(q.at));
            prefs.edit().putString("asked", asked.toString()).apply(); m.event("asked", "word", q.w.dict, "type", q.type, "knew", knew);
        } catch (JSONException e) { Log.e(Main.TAG, "grade", e); }
        go(Math.min(at + 1, lines.size() - 1));
    }

    // ---- hands
    List<Stroke> page() { return q != null ? answerInk : ink.computeIfAbsent(at, k -> new ArrayList<>()); }
    @Override public void pen(Stroke t) {
        if (head == null) return;
        t.id = nextId++; t.page = 0; page().add(t); try { m.write(t.json()); } catch (JSONException e) { Log.e(Main.TAG, "json", e); }
    }
    @Override public void erase(Stroke path) { if (head != null) page().removeIf(t -> { for (int i = 0; i < path.n; i++) if (t.hit(path.x[i], path.y[i], 14)) return true; return false; }); dirty = true; }
    @Override public void undo() { if (head != null && !page().isEmpty()) { page().remove(page().size() - 1); dirty = true; } }
    @Override public boolean swipe(int d) { if (head == null) return false; if (d < 0) back(); else on(); return true; }
    @Override public boolean keys() { return head != null; }
    @Override public void key(int d) {
        if (q != null) { if (d > 0) on(); else back(); return; }
        if (key == 0) { key = d; keyAt = SystemClock.uptimeMillis(); return; }
        press(key != d ? "furigana" : d > 0 ? "meanings" : "english"); key = 0;
    }
    @Override public void step() { if (key != 0 && SystemClock.uptimeMillis() - keyAt > 350) { int d = key; key = 0; if (d > 0) on(); else back(); } }
    /** what the page-turn buttons do, by name; of what stands over the sentence one takes the place of the other */
    void press(String b) {
        dirty = true;
        if (b.equals(ON)) { on(); return; } if (b.equals(BACK)) { back(); return; }
        boolean f = b.equals("furigana") && !furigana, w = b.equals("meanings") && !meanings, e = b.equals("english") && !english;
        furigana = f; meanings = w; english = e; picked = -1;
    }
    @Override public boolean tap(float x, float y) {
        for (Map.Entry<String, RectF> b : buttons.entrySet()) if (b.getValue().contains(x, y)) { key = 0; press(b.getKey()); return true; }
        if (q != null || s == null) return false;
        for (int i = 0; i < cx.length; i++) if (x >= cx[i] && x < cx[i] + cw[i] && y > cy[i] - size * 1.5f && y < cy[i] + size * .4f)
            for (int k = 0; k < s.words.size(); k++) { Word w = s.words.get(k); if (i >= w.start && i < w.start + w.len) { picked = picked == k ? -1 : k; meanings = english = furigana = false; dirty = true; return true; } }
        return false;
    }
    @Override public boolean canHand() { return head != null && !page().isEmpty(); }
    @Override public JSONArray hand() {
        sent.add(at);
        try {
            String t = "reading, sentence " + ((q != null ? q.at : at) + 1) + ": " + s.text + "\nEnglish (" + s.by + "): " + s.english
                + (q != null ? "\nduring a question about " + q.w.dict + " (" + q.w.reading + ": " + q.w.gloss + ")" : picked >= 0 ? "\nword picked: " + s.words.get(picked).dict : "");
            JSONArray a = new JSONArray().put(new JSONObject().put("e", "in").put("page", 0).put("text", t)); for (Stroke x : page()) a.put(x.json()); return a;
        } catch (JSONException e) { throw new RuntimeException(e); }
    }
    /** An answer belongs to its sentence and stays with it, wherever the user is by then. */
    static JSONObject keep(Main m, int sentence, String text) {
        SharedPreferences f = m.getSharedPreferences("reading", 0);
        try { JSONObject a = new JSONObject(f.getString("answers", "{}")).put(String.valueOf(sentence), text); f.edit().putString("answers", a.toString()).apply(); return a; }
        catch (JSONException e) { throw new RuntimeException(e); }
    }
    /** it takes the place of what was written there, so that there is room to write on */
    @Override public boolean said(JSONObject o) {
        if (head == null || !o.has("text")) return false; int n = o.optInt("sentence", at); String t = o.optString("text"); dirty = true;
        if (q != null && n == at) { said = t; answerInk.clear(); } else { answers = keep(m, n, t); ink.remove(n); if (n != at) news = n; }
        sent.remove(n); if (n == at) m.event("clear"); return true;
    }

    // ---- picture
    @Override public boolean dirty() { return dirty; }
    @Override public boolean fresh() { dirty = false; return turns % 8 == 0; }
    @Override public int pace() { return 0; }
    @Override public float top() { return below; }
    @Override public void resumed() {}

    float say(Canvas c, String t, float x, float y, float w, float sz, Typeface f, int color) {
        p.setTypeface(f); p.setTextSize(sz); p.setColor(color); p.setTextAlign(Paint.Align.LEFT);
        StaticLayout l = StaticLayout.Builder.obtain(t, 0, t.length(), p, (int) w).setLineSpacing(0, 1.12f).build(); c.save(); c.translate(x, y); l.draw(c); c.restore(); return y + l.getHeight();
    }
    String glyph(int i) { return new String(Character.toChars(s.cp[i])); }
    int rows(float sz) { // lays the characters out; returns the number of lines
        int n = s.cp.length; cx = new float[n]; cw = new float[n]; cy = new float[n]; size = sz; p.setTypeface(JP); p.setTextSize(sz); float x = L; int row = 0;
        for (int i = 0; i < n; i++) { cw[i] = p.measureText(glyph(i)); if (x + cw[i] > R && HANG.indexOf(s.cp[i]) < 0) { x = L; row++; } cx[i] = x; cy[i] = row; x += cw[i]; }
        return row + 1;
    }
    /** the part of a stretch that is on one line: the longer one */
    int[] part(int a, int len) {
        int b = Math.min(a + len, cx.length), k = a; while (k < b && cy[k] == cy[a]) k++;
        return k == b || k - a >= b - k ? new int[]{ a, k - 1 } : new int[]{ k, b - 1 };
    }
    void sentence(Canvas c, float top, float room, int mark, boolean hide, boolean furi) {
        for (float z : new float[]{ 68, 60, 52, 46, 40, 34, 28 }) if (rows(z) * z * 2.05f <= room) break;
        float lead = size * 2.05f; for (int i = 0; i < cy.length; i++) cy[i] = top + cy[i] * lead + size * 1.55f;
        below = cy[cy.length - 1] + size * .32f; // just under the line that marks a word
        Word w = mark >= 0 ? s.words.get(mark) : null; p.setTypeface(JP); p.setTextSize(size); p.setColor(Color.BLACK); p.setTextAlign(Paint.Align.LEFT);
        for (int i = 0; i < cx.length; i++) { boolean in = w != null && i >= w.start && i < w.start + w.len;
            if (!(in && hide)) c.drawText(glyph(i), cx[i], cy[i], p);
            if (in) { line.setStrokeWidth(4); c.drawLine(cx[i], cy[i] + size * .22f, cx[i] + cw[i], cy[i] + size * .22f, line); } }
        if (!furi) return;
        p.setTextSize(size * .4f); p.setTextAlign(Paint.Align.CENTER);
        for (int i = 0; i < s.ruby.length(); i++) { JSONArray r = s.ruby.optJSONArray(i); int a = r.optInt(0); if (a >= cx.length || q != null && q.type != 1 && w != null && a >= w.start && a < w.start + w.len) continue;
            int[] k = part(a, r.optInt(1)); c.drawText(r.optString(2), (cx[k[0]] + cx[k[1]] + cw[k[1]]) / 2, cy[k[0]] - size * .98f, p); }
    }
    /** Yomu's meanings over the words: each over its own, moved apart where they would touch, smaller where a line is too full */
    void over(Canvas c) {
        float gap = 16, lo = 24, hi = 1240; p.setTypeface(EN); p.setTextAlign(Paint.Align.LEFT); p.setColor(Color.BLACK); line.setStrokeWidth(1.5f);
        for (int i = 0; i < s.meanings.length(); ) {
            List<float[]> spans = new ArrayList<>(); List<String> texts = new ArrayList<>(); float y = -1;
            for (; i < s.meanings.length(); i++) { JSONArray a = s.meanings.optJSONArray(i); if (a.optInt(0) >= cx.length) continue; int[] k = part(a.optInt(0), a.optInt(1)); if (y >= 0 && cy[k[0]] != y) break;
                y = cy[k[0]]; spans.add(new float[]{ cx[k[0]], cx[k[1]] + cw[k[1]] }); texts.add(a.optString(2)); }
            int n = texts.size(); if (n == 0) break; float[] w = new float[n], x = new float[n];
            for (float sz = Math.min(30, size * .46f); ; sz -= 1) { p.setTextSize(sz); float sum = gap * (n - 1); for (int k = 0; k < n; k++) sum += w[k] = p.measureText(texts.get(k)); if (sum <= hi - lo || sz <= 14) break; }
            for (int k = 0; k < n; k++) x[k] = Math.max((spans.get(k)[0] + spans.get(k)[1] - w[k]) / 2, k == 0 ? lo : x[k-1] + w[k-1] + gap);
            float right = hi; for (int k = n - 1; k >= 0; k--) { x[k] = Math.min(x[k], right - w[k]); right = x[k] - gap; }
            for (int k = 0; k < n; k++) { c.drawText(texts.get(k), x[k], y - size * 1.1f, p); c.drawLine(spans.get(k)[0] + 3, y - size * .97f, spans.get(k)[1] - 3, y - size * .97f, line); }
        }
    }
    /** the English of the sentence over its lines, set like text: from line to line, on to the edge of the page, smaller if it must be */
    void english(Canvas c) {
        String nb = String.valueOf((char) 160); // keeps the mark with the first word
        String[] t = ((s.by.equals("m") ? "~" + nb : s.by.equals("r") ? "≈" + nb : "") + s.english).split(" ");
        List<Float> ys = new ArrayList<>(); for (float y : cy) if (ys.isEmpty() || ys.get(ys.size() - 1) != y) ys.add(y);
        p.setTypeface(EN); p.setTextAlign(Paint.Align.LEFT); p.setColor(Color.BLACK); String[] out = new String[ys.size()];
        for (float sz = Math.min(34, size * .52f); ; sz -= 1) {
            p.setTextSize(sz); Arrays.fill(out, ""); int row = 0, k = 0;
            for (; k < t.length; k++) { String more = out[row].isEmpty() ? t[k] : out[row] + " " + t[k]; if (p.measureText(more) <= R - L + 40) out[row] = more; else if (++row < out.length) out[row] = t[k]; else break; }
            if (k == t.length) break;
            if (sz <= 18) { out[out.length - 1] += "…"; break; }
        }
        for (int i = 0; i < out.length; i++) c.drawText(out[i], L, ys.get(i) - size * 1.08f, p);
    }
    /** what the dictionary says of one word, over the word: its reading, and the meaning above that */
    void entry(Canvas c, Word w, boolean spelled) {
        int[] k = part(w.start, w.len); float mid = (cx[k[0]] + cx[k[1]] + cw[k[1]]) / 2, y = cy[k[0]]; p.setColor(Color.BLACK); p.setTextAlign(Paint.Align.LEFT);
        String r = w.reading.equals(w.dict) ? "" : w.reading; if (spelled && !w.dict.equals(sub(s, w))) r = r.isEmpty() ? w.dict : w.dict + " " + r;
        p.setTypeface(JP); p.setTextSize(Math.max(24, size * .4f)); at(c, r, mid, y - size * .98f);
        p.setTypeface(EN); p.setTextSize(Math.max(22, size * .42f)); String g = w.gloss; int cut;
        while (p.measureText(g) > 1200 && (cut = g.lastIndexOf(", ")) > 0) g = g.substring(0, cut);
        at(c, TextUtils.ellipsize(g, p, 1200, TextUtils.TruncateAt.END).toString(), mid, y - (r.isEmpty() ? size * 1.05f : size * 1.42f));
    }
    /** the small buttons at the top, beside the page number, ending left of the arrow; returns where they begin */
    float buttons(Canvas c, String[] does, String[] says) {
        buttons.clear(); p.setTypeface(EN); p.setTextSize(26); p.setTextAlign(Paint.Align.CENTER); float x = 1130;
        for (int i = does.length - 1; i >= 0; i--) {
            float w = Math.max(56, p.measureText(says[i]) + 28); RectF r = new RectF(x - w, 24, x, 70);
            boolean lit = does[i].equals("meanings") && meanings || does[i].equals("english") && english || does[i].equals("furigana") && furigana;
            line.setStrokeWidth(2); line.setStyle(lit ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE); c.drawRoundRect(r, 10, 10, line); line.setStyle(Paint.Style.FILL);
            p.setColor(lit ? Color.WHITE : Color.BLACK); c.drawText(says[i], r.centerX(), 56, p);
            buttons.put(does[i], new RectF(r.left - 6, 0, r.right + 6, 84)); x = r.left - 12;
        }
        return x;
    }
    void head(Canvas c, String t, float till, float sz, Typeface f, int color) {
        p.setTypeface(f); p.setTextSize(sz); p.setColor(color); p.setTextAlign(Paint.Align.LEFT); c.drawText(TextUtils.ellipsize(t, p, till - L - 10, TextUtils.TruncateAt.START).toString(), L, 57, p);
    }
    void at(Canvas c, String t, float mid, float y) { float w = p.measureText(t); c.drawText(t, Math.max(24, Math.min(1240 - w, mid - w / 2)), y, p); }
    @Override public void draw(Canvas c) {
        c.drawColor(Color.WHITE);
        if (head == null) { say(c, "no book here yet.\nopen one in KOReader, then: ./ink book", L, 300, R - L, 44, EN, Color.BLACK); return; }
        if (q == null) {
            float till = buttons(c, new String[]{ BACK, ON, "meanings", "english", "furigana" }, new String[]{ BACK, ON, "meanings", "english", "furigana" });
            head(c, (news >= 0 ? (news + 1) + " is corrected" : "what does it say?") + "   " + (at + 1) + " / " + lines.size(), till, 26, JP, 0xFF505050);
            sentence(c, 105, 700, picked, false, furigana); if (meanings) over(c); else if (english) english(c); else if (picked >= 0) entry(c, s.words.get(picked), true);
        } else {
            String[] ask = { "how do you read it?", "what does it mean here?", "write it in kanji" };
            float till = buttons(c, new String[]{ BACK, ON }, q.shown ? new String[]{ "not yet", "knew it" } : new String[]{ "skip", "show" });
            head(c, ask[q.type], till, 34, EN, Color.BLACK);
            int mark = -1; for (int i = 0; i < s.words.size(); i++) if (s.words.get(i).start == q.w.start) mark = i;
            boolean entry = q.shown || q.type == 2; sentence(c, 105, 700, mark, q.type == 2 && !q.shown, !entry); if (entry) entry(c, q.w, q.shown);
        }
        String said = q != null ? this.said : answers.optString(String.valueOf(at), null);
        if (said != null) say(c, said, L, below + 40, R - L, 36, JP, 0xFF303030);
        if (sent.contains(at) || m.trouble != null) { String w = m.waits(); say(c, w == null ? "· · ·" : w, L, w == null || w.length() < 70 ? 1610 : 1570, R - L, 30, EN, Color.BLACK); }
        for (Stroke t : page()) c.drawPath(t.path(), m.paper.ink);
    }
}
