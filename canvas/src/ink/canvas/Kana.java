package ink.canvas;
import java.util.*;

/** Compares pen strokes with the strokes a character should have: shape, number, order, direction. Plain Java, so it can be tried on the PC (tools/KanaTest.java). */
class Kana {
    static final int N = 24;
    final String kana, romaji; final float[][] raw; final float[][] model; // raw: as drawn in the source; model: resampled, normalized. x, y, x, y, ...
    final List<Kana> also = new ArrayList<>(); // other ways to write it that are just as right
    Kana(String kana, String romaji, float[][] strokes) { this.kana = kana; this.romaji = romaji; raw = strokes; model = normal(strokes);
        if ("きさ".contains(kana) && !kana.isEmpty()) { // as printed: the last two strokes in one, just as right
            int n = strokes.length; float[][] f = Arrays.copyOf(strokes, n - 1); float[] a = strokes[n-2], b = strokes[n-1], j = Arrays.copyOf(a, a.length + b.length); System.arraycopy(b, 0, j, a.length, b.length); f[n-2] = j; also.add(new Kana("", romaji, f)); }
    }

    static class Verdict {
        boolean shape; String looksLike; int strokes, wanted; int[] order; int worst = -1; /* when the shape is refused: the stroke that fits least */ List<Integer> reversed = new ArrayList<>(), partly = new ArrayList<>(); float off; // order: which of the user's strokes is the 1st, 2nd, ...; null: as it should be
        final Set<Integer> bad = new TreeSet<>(); // strokes of the model to look at again
        final Map<Integer,String> hints = new TreeMap<>(); // what to change in a stroke that is off
        boolean pieces; // the ink is right, the number of strokes is not
        String all; // what is wrong with the character as a whole
        boolean right() { return shape && strokes == wanted && order == null && reversed.isEmpty() && partly.isEmpty(); }
    }

    /** every stroke to N points at even distances; the whole character centred, its longer side 1 */
    static float[][] normal(float[][] in) {
        float x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f;
        for (float[] s : in) for (int i = 0; i < s.length; i += 2) { x0 = Math.min(x0, s[i]); x1 = Math.max(x1, s[i]); y0 = Math.min(y0, s[i+1]); y1 = Math.max(y1, s[i+1]); }
        float k = 1 / Math.max(1e-3f, Math.max(x1 - x0, y1 - y0)), mx = (x0 + x1) / 2, my = (y0 + y1) / 2; float[][] out = new float[in.length][];
        for (int j = 0; j < in.length; j++) {
            float[] s = in[j], o = out[j] = new float[2 * N]; int n = s.length / 2; float len = 0;
            for (int i = 1; i < n; i++) len += dist(s[2*i] - s[2*i-2], s[2*i+1] - s[2*i-1]);
            int a = 0; float done = 0;
            for (int q = 0; q < N; q++) { float want = len * q / (N - 1), seg = 0;
                while (a < n - 1) { seg = (float) dist(s[2*a+2] - s[2*a], s[2*a+3] - s[2*a+1]); if (done + seg >= want || a == n - 2) break; done += seg; a++; }
                float u = n < 2 || seg == 0 ? 0 : Math.max(0, Math.min(1, (want - done) / seg)); int b = Math.min(a + 1, n - 1);
                o[2*q] = (s[2*a] + (s[2*b] - s[2*a]) * u - mx) * k; o[2*q+1] = (s[2*a+1] + (s[2*b+1] - s[2*a+1]) * u - my) * k; }
        }
        return out;
    }
    static double dist(double x, double y) { return Math.sqrt(x * x + y * y); }
    static float side(float[][] a, int xy) { float lo = 9, hi = -9; for (float[] s : a) for (int i = xy; i < s.length; i += 2) { lo = Math.min(lo, s[i]); hi = Math.max(hi, s[i]); } return Math.max(.12f, hi - lo); }
    /** Hands differ in how wide they write: u in the proportions of this character, as far as that is still the same character. */
    static float[][] fit(float[][] model, float[][] u) {
        double g = Math.max(1 / STRETCH, Math.min(STRETCH, side(model, 0) / side(model, 1) * side(u, 1) / side(u, 0))), fx = Math.sqrt(g), fy = 1 / fx, k = 1 / Math.max(side(u, 0) * fx, side(u, 1) * fy);
        float[][] o = new float[u.length][]; for (int i = 0; i < u.length; i++) { o[i] = new float[2 * N]; for (int j = 0; j < 2 * N; j += 2) { o[i][j] = (float) (u[i][j] * fx * k); o[i][j+1] = (float) (u[i][j+1] * fy * k); } }
        return o;
    }
    /** how far two strokes are apart, walking along both together; one may be ahead for a while */
    static float apart(float[] a, float[] b, boolean back) {
        double[] was = new double[N], now = new double[N];
        for (int i = 0; i < N; i++) {
            for (int j = 0; j < N; j++) {
                if (Math.abs(i - j) > AHEAD) { now[j] = 1e9; continue; }
                int q = back ? N - 1 - j : j; double c = dist(a[2*i] - b[2*q], a[2*i+1] - b[2*q+1]);
                now[j] = i == 0 && j == 0 ? 2 * c : Math.min(i > 0 && j > 0 ? was[j-1] + 2 * c : 1e9, Math.min(i > 0 ? was[j] + c : 1e9, j > 0 ? now[j-1] + c : 1e9));
            }
            double[] t = was; was = now; now = t;
        }
        return (float) (was[N-1] / (2 * N));
    }
    /** every way to write strokes that follow each other in one go, so that n are left */
    static List<float[][]> joined(float[][] s, int n) {
        List<float[][]> out = new ArrayList<>(); int m = s.length;
        for (int cuts = 0; cuts < 1 << m - 1; cuts++) if (Integer.bitCount(cuts) == n - 1) { // a set bit: a new stroke begins after this one
            List<float[]> o = new ArrayList<>(); float[] now = s[0];
            for (int i = 1; i < m; i++) if ((cuts >> i - 1 & 1) != 0) { o.add(now); now = s[i]; } else { float[] j = Arrays.copyOf(now, now.length + s[i].length); System.arraycopy(s[i], 0, j, now.length, s[i].length); now = j; }
            o.add(now); out.add(o.toArray(new float[0][]));
        }
        return out;
    }
    static float near(float[][] a, float[][] b) { // how far the ink of a is from the ink of b
        float sum = 0; for (float[] s : a) for (int i = 0; i < N; i++) { float m = 9; for (float[] t : b) for (int j = 0; j < N; j++) m = Math.min(m, (float) dist(s[2*i] - t[2*j], s[2*i+1] - t[2*j+1])); sum += m; }
        return sum / (a.length * N);
    }
    /** the pairing of strokes that fits best; into best[i] goes the user's stroke that is stroke i */
    static float pair(float[][] cost, int i, boolean[] used, int[] now, int[] best, float sum, float top) {
        if (sum >= top) return top; int n = cost.length;
        if (i == n) { System.arraycopy(now, 0, best, 0, n); return sum; }
        for (int j = 0; j < n; j++) if (!used[j]) { used[j] = true; now[i] = j; top = pair(cost, i + 1, used, now, best, sum + cost[i][j], top); used[j] = false; }
        return top;
    }
    /** how unlike, whatever the order and direction; into best goes the pairing */
    static float unlike(float[][] model, float[][] user, int[] best) { return unlike(model, user, best, false); }
    static float unlike(float[][] model, float[][] user, int[] best, boolean shapeOnly) {
        float[][] u = fit(model, user); int n = u.length; float[][] c = new float[n][n]; for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) c[i][j] = Math.min(apart(model[i], u[j], false), apart(model[i], u[j], true));
        float free = pair(c, 0, new boolean[n], new int[n], best, 0, 1e9f) / n, taught = 0; for (int i = 0; i < n; i++) taught += apart(model[i], u[i], false) / n;
        return (free + Math.max(near(u, model), near(model, u)) * 1.5f) / 2 + (shapeOnly ? 0 : 1) * Math.min(.03f, (taught - free) * .3f); // written as taught: a little more likely
    }
    /** the same for any number of strokes: some may have been joined, or lifted in between */
    float unlike(float[][] written) {
        int n = written.length, m = model.length; float best = 9; for (Kana k : also) best = Math.min(best, k.unlike(written)); if (Math.abs(n - m) > 2) return best;
        if (n == m) return Math.min(best, unlike(model, normal(written), new int[n]));
        float other = 9;
        if (n < m) { float[][] u = normal(written); for (float[][] j : joined(raw, n)) other = Math.min(other, unlike(normal(j), u, new int[n])); }
        else for (float[][] j : joined(written, m)) other = Math.min(other, unlike(model, normal(j), new int[m]));
        return Math.min(best, other + (n < m ? .045f : .1f)); // lifting the pen where there is one stroke is rarer than joining two
    }
    /** Joined ki and sa: the last stroke, once at its left, goes far to the right again, below. Without that it is not finished, only not yet lifted. */
    static boolean curved(float[][] w) {
        float lo = 1e9f, hi = -1e9f; for (float[] s : w) for (int i = 0; i < s.length; i += 2) { lo = Math.min(lo, s[i]); hi = Math.max(hi, s[i]); }
        float[] s = w[w.length-1]; float left = 1e9f; for (int i = s.length / 4 * 2; i < s.length; i += 2) left = Math.min(left, s[i]);
        return s[s.length-2] - left > .35f * (hi - lo);
    }
    static final double LOOP = 250, OPEN = 80, SHORT = .72;
    static double length(float[] s) { double l = 0; for (int i = 2; i < s.length; i += 2) l += dist(s[i] - s[i-2], s[i+1] - s[i-1]); return l; }
    /** by how many degrees the pen turns along a stroke; at a sharp corner it can come out 360 more or less */
    static double turn(float[] s) {
        double sum = 0, was = 0; boolean any = false;
        for (int i = 1; i + 2 < N - 1; i++) { double dx = s[2*i+4] - s[2*i], dy = s[2*i+5] - s[2*i+1]; if (dist(dx, dy) < .004) continue; double a = Math.atan2(dy, dx);
            if (any) { double d = a - was; while (d > Math.PI) d -= 2 * Math.PI; while (d < -Math.PI) d += 2 * Math.PI; sum += d; } was = a; any = true; }
        return Math.toDegrees(sum);
    }
    static final float TWIN = 1.8f;
    /** ね わ れ (ぬ め) are the same but for how the last stroke ends: does this one end like this kana, and not like the other? */
    boolean ends(float[][] written, Kana other) {
        int n = model.length; if (written.length != n || other.model.length != n) return false;
        double is = tail(model[n-1]), no = tail(other.model[n-1]), did = tail(normal(written)[n-1]);
        return Math.abs(is - no) > 100 && Math.abs(did - is) < 90 && Math.abs(did - is) < Math.abs(did - no) * .6;
    }
    /** degrees turned in the last part of a stroke, after its corners */
    static double tail(float[] s) { float[] t = s.clone(); int from = N * 11 / 20; for (int i = 0; i < from; i++) { t[2*i] = s[2*from]; t[2*i+1] = s[2*from+1]; } return turn(t); }
    /** Each stroke must be right in every one of these: where it starts, where it ends, where it lies, which way it goes, how long it is.
        The idea is Hanzi Writer's (strokeMatches.ts, (c) David Chanin, MIT); the limits here are much tighter. */
    static final double ENDS = .305, LIES = .175, LIES_SMALL = .21, GOES = .3, LONG = 1.75, BRIEF = .45;
    static boolean strays(float[] m, float[] s) {
        int e = 2 * N - 2; double part = length(s) / Math.max(.05, length(m)), same = 0; int c = 0;
        for (int i = 0; i + 3 < N; i++) { double ax = m[2*i+6] - m[2*i], ay = m[2*i+7] - m[2*i+1], bx = s[2*i+6] - s[2*i], by = s[2*i+7] - s[2*i+1], n = dist(ax, ay) * dist(bx, by); if (n > 1e-7) { same += (ax * bx + ay * by) / n; c++; } }
        return dist(s[0] - m[0], s[1] - m[1]) > ENDS || dist(s[e] - m[e], s[e+1] - m[e+1]) > ENDS || place(m, s) != null || same / Math.max(1, c) < GOES || part > LONG || part < BRIEF;
    }
    /** ろ and る: a loop at the end of a long stroke that does not belong there, or one that is missing; null when it ends as it should */
    static String ending(float[] m, float[] s) {
        if (length(m) < 1) return null; double early = firstLoop(m); if (early >= 1 && early < 3 && firstLoop(s) > 9) return "start it above the bow"; // め, ぬ: the bow crosses its own beginning
        int late = lateLoop(m), has = lateLoop(s); // め and ぬ
        if (Math.abs(tail(m)) < 250 && late < 14 && has >= 14 && Math.abs(turn(m)) > LOOP) return "no loop at the end"; if (late >= 14 && has < 12) return "it ends in a loop";
        double is = tail(m), did = tail(s), more = did * Math.signum(is) - Math.abs(is); if (Math.abs(is) < 60 || Math.abs(is) < 250 && Math.abs(turn(m)) > LOOP) return null; // み, ま: a loop of their own reaches into the last part
        return more > 80 ? "no loop at the end" : Math.abs(is) > 250 && more < -80 ? "it ends in a loop" : null;
    }
    static final float PIECES = .075f;
    static final double FLAT = .36, NARROW = 1.65, WIDE = .56; // how small a loop may be; how far from the right proportions the whole may be
    /** where a stroke is first crossed by itself, 99 if never */
    static double firstLoop(float[] s) {
        for (int i = 0; i + 1 < N; i++) { double at = 9; for (int j = i + 3; j + 1 < N; j++) {
            double ax = s[2*i], ay = s[2*i+1], ux = s[2*i+2] - ax, uy = s[2*i+3] - ay, cx = s[2*j], cy = s[2*j+1], vx = s[2*j+2] - cx, vy = s[2*j+3] - cy, den = ux * vy - uy * vx; if (Math.abs(den) < 1e-9) continue;
            double t = ((cx - ax) * vy - (cy - ay) * vx) / den, r = ((cx - ax) * uy - (cy - ay) * ux) / den; if (t >= 0 && t <= 1 && r >= 0 && r <= 1) at = Math.min(at, t); }
            if (at < 9) return i + at; }
        return 99;
    }
    /** where the last loop of a stroke begins, -1 without one */
    static int lateLoop(float[] s) {
        int at = -1; for (int i = 0; i + 1 < N; i++) for (int j = i + 3; j + 1 < N; j++) {
            double ax = s[2*i], ay = s[2*i+1], ux = s[2*i+2] - ax, uy = s[2*i+3] - ay, cx = s[2*j], cy = s[2*j+1], vx = s[2*j+2] - cx, vy = s[2*j+3] - cy, den = ux * vy - uy * vx; if (Math.abs(den) < 1e-9) continue;
            double t = ((cx - ax) * vy - (cy - ay) * vx) / den, r = ((cx - ax) * uy - (cy - ay) * ux) / den; if (t >= 0 && t <= 1 && r >= 0 && r <= 1) at = i; }
        return at;
    }
    /** the size of the last loop of a stroke, 0 without one */
    static double opening(float[] s) {
        double last = 0; for (int i = 0; i + 1 < N; i++) for (int j = i + 3; j + 1 < N; j++) {
            double ax = s[2*i], ay = s[2*i+1], ux = s[2*i+2] - ax, uy = s[2*i+3] - ay, cx = s[2*j], cy = s[2*j+1], vx = s[2*j+2] - cx, vy = s[2*j+3] - cy, den = ux * vy - uy * vx; if (Math.abs(den) < 1e-9) continue;
            double t = ((cx - ax) * vy - (cy - ay) * vx) / den, r = ((cx - ax) * uy - (cy - ay) * ux) / den; if (t < 0 || t > 1 || r < 0 || r > 1) continue;
            double area = 0; for (int k = i + 1; k <= j; k++) { int l = k == j ? i + 1 : k + 1; area += s[2*k] * s[2*l+1] - s[2*l] * s[2*k+1]; } if (i > 8 || last == 0) last = Math.abs(area) / 2; }
        return last;
    }
    /** does the stroke cross itself around a real opening? */
    static boolean loops(float[] s) {
        for (int i = 0; i + 1 < N; i++) for (int j = i + 3; j + 1 < N; j++) {
            double ax = s[2*i], ay = s[2*i+1], ux = s[2*i+2] - ax, uy = s[2*i+3] - ay, cx = s[2*j], cy = s[2*j+1], vx = s[2*j+2] - cx, vy = s[2*j+3] - cy, den = ux * vy - uy * vx; if (Math.abs(den) < 1e-9) continue;
            double t = ((cx - ax) * vy - (cy - ay) * vx) / den, r = ((cx - ax) * uy - (cy - ay) * ux) / den; if (t < 0 || t > 1 || r < 0 || r > 1) continue;
            double area = 0; for (int k = i + 1; k <= j; k++) { int l = k == j ? i + 1 : k + 1; area += s[2*k] * s[2*l+1] - s[2*l] * s[2*k+1]; } if (Math.abs(area) / 2 > .008) return true; }
        return false;
    }
    /** null when it lies where it should */
    static String place(float[] m, float[] s) {
        double x = 0, y = 0; for (int i = 0; i < 2 * N; i += 2) { x += (s[i] - m[i]) / N; y += (s[i+1] - m[i+1]) / N; }
        if (dist(x, y) <= (length(m) < .5 ? LIES_SMALL : LIES)) return null;
        return "move it " + (Math.abs(y) >= Math.abs(x) ? y > 0 ? "up" : "down" : x > 0 ? "left" : "right");
    }
    /** all of it is off to one side, so that moving it is the thing to say */
    static boolean whole(float[] m, float[] s) {
        int e = 2 * N - 2; double x = 0, y = 0; for (int i = 0; i < 2 * N; i += 2) { x += (s[i] - m[i]) / N; y += (s[i+1] - m[i+1]) / N; }
        int c = Math.abs(y) >= Math.abs(x) ? 1 : 0; double by = c == 1 ? y : x, a = (s[c] - m[c]) * Math.signum(by), b = (s[e+c] - m[e+c]) * Math.signum(by);
        return a > .5 * Math.abs(by) && b > .5 * Math.abs(by) && a < 1.8 * Math.abs(by) && b < 1.8 * Math.abs(by);
    }
    /** a stroke in its own box */
    static float[] own(float[] s) {
        float x0 = 9, x1 = -9, y0 = 9, y1 = -9; for (int i = 0; i < s.length; i += 2) { x0 = Math.min(x0, s[i]); x1 = Math.max(x1, s[i]); y0 = Math.min(y0, s[i+1]); y1 = Math.max(y1, s[i+1]); }
        float k = 1 / Math.max(.02f, Math.max(x1 - x0, y1 - y0)); float[] o = new float[s.length]; for (int i = 0; i < s.length; i += 2) { o[i] = (s[i] - (x0 + x1) / 2) * k; o[i+1] = (s[i+1] - (y0 + y1) / 2) * k; } return o;
    }
    /** in a few words what to change so that s becomes m, the two biggest things; "" when there is nothing simple to say */
    static String hint(float[] m, float[] s) {
        List<Object[]> all = new ArrayList<>(); int e = 2 * N - 2; double part = length(s) / Math.max(.05, length(m));
        if (part > 1.2) all.add(new Object[]{ (part - 1) / .25, "shorter" }); if (part < .8) all.add(new Object[]{ (1 / part - 1) / .25, "longer" });
        { double mx = m[e] - m[0], my = m[e+1] - m[1], sx = s[e] - s[0], sy = s[e+1] - s[1]; // a short dash: its slant says more than where it begins
          if (dist(mx, my) > .6 * length(m) && dist(sx, sy) > .8 * length(s) && length(m) < 1.2) { double a = Math.toDegrees(Math.atan2(my, mx)), b = Math.toDegrees(Math.atan2(sy, sx)), d = b - a; while (d > 180) d -= 360; while (d < -180) d += 360;
            if (Math.abs(d) > 20 && Math.abs(d) < 100) { boolean up = Math.abs(my) > 1.5 * Math.abs(mx) && Math.abs(sy) > 1.5 * Math.abs(sx); String lean = up ? "slant it to the " + (mx / Math.abs(my) < sx / Math.abs(sy) ? "left" : "right") : null, way; boolean steep = Math.abs(Math.sin(Math.toRadians(a))) > Math.abs(Math.sin(Math.toRadians(b))); way = steep ? "steeper" + (my > 0 ? ", down to the " + (mx > 0 ? "right" : "left") : "") : "flatter"; all.add(new Object[]{ 9.0, up ? lean : way }); } } }
        for (int at = 0; at <= e; at += e) { String w = at == 0 ? "start " : "end "; double dx = s[at] - m[at], dy = s[at+1] - m[at+1];
            if (Math.abs(dy) >= Math.abs(dx)) { if (Math.abs(dy) > .1) all.add(new Object[]{ Math.abs(dy) / .12, w + (dy > 0 ? "higher" : "lower") }); }
            else if (Math.abs(dx) > .1) all.add(new Object[]{ Math.abs(dx) / .12, w + "further " + (dx > 0 ? "left" : "right") }); }
        Collections.sort(all, (a, b) -> Double.compare((Double) b[0], (Double) a[0])); StringBuilder o = new StringBuilder();
        for (int i = 0; i < Math.min(2, all.size()); i++) o.append(i > 0 ? ", " : "").append(all.get(i)[1]); return o.toString();
    }
    /** an x: two straight slanting strokes, one each way, that cross. Not the start of さ or た, where one of them lies flat. */
    /** could this be the first line of an x? */
    static boolean half(float[] s) {
        int n = s.length; double dx = s[n-2] - s[0], dy = s[n-1] - s[1], a = Math.toDegrees(Math.atan2(Math.abs(dy), Math.abs(dx))); return dist(dx, dy) > .78 * length(s) && a > 15 && a < 78;
    }
    static boolean crossed(float[][] w) { return crossed(w, false); }
    /** sure: the character has one stroke only, so two that cross can hardly be anything else */
    static boolean crossed(float[][] w, boolean sure) {
        boolean after = w.length > 2; if (after) { float[][] x = Arrays.copyOfRange(w, w.length - 2, w.length); float x0 = 1e9f, y0 = 1e9f, x1 = -1e9f, y1 = -1e9f;
            for (float[] s : x) for (int i = 0; i < s.length; i += 2) { x0 = Math.min(x0, s[i]); x1 = Math.max(x1, s[i]); y0 = Math.min(y0, s[i+1]); y1 = Math.max(y1, s[i+1]); }
            for (int j = 0; j < w.length - 2; j++) for (int i = 0; i < w[j].length; i += 2) after &= w[j][i] < x0 || w[j][i] > x1 || w[j][i+1] < y0 || w[j][i+1] > y1; // apart from the rest, so it need not be a neat one
            w = x; } // or after something else: whoever was not understood writes another
        if (w.length != 2) return false; double[][] v = new double[2][];
        for (int i = 0; i < 2; i++) { float[] s = w[i]; int n = s.length; double dx = s[n-2] - s[0], dy = s[n-1] - s[1];
            double a = Math.toDegrees(Math.atan2(Math.abs(dy), Math.abs(dx))); boolean rising = dx * dy < 0, kana = rising && dx > 0; // a slope drawn upward to the right is how さ, た, お begin: there it must be steep
            if (dist(dx, dy) < (after ? .62 : .78) * length(s) || a > 78 || a < (sure ? 15 : rising ? kana ? 36 : 28 : 20)) return false; v[i] = new double[]{ s[0], s[1], dx, dy }; }
        double[] a = v[0], b = v[1]; if (a[2] * a[3] * b[2] * b[3] >= 0) return false; double la = dist(a[2], a[3]), lb = dist(b[2], b[3]); if (Math.min(la, lb) < .35 * Math.max(la, lb)) return false;
        double d = a[2] * b[3] - a[3] * b[2], t = ((b[0] - a[0]) * b[3] - (b[1] - a[1]) * b[2]) / d, u = ((b[0] - a[0]) * a[3] - (b[1] - a[1]) * a[2]) / d;
        return t > .1 && t < .95 && u > .1 && u < .97;
    }
    /** Too few strokes so far: how far are they from being some of this character's? Small: whoever writes may still be at it. */
    float begun(float[][] w) {
        float least = 9; int m = w.length; float[][] u = normal(w); List<Kana> forms = new ArrayList<>(also); forms.add(this);
        for (Kana k : forms) { int n = k.raw.length; if (m > n) continue; for (int set = 1; set < 1 << n; set++) { if (Integer.bitCount(set) != m) continue; float[][] part = new float[m][]; int c = 0; for (int i = 0; i < n; i++) if ((set >> i & 1) == 1) part[c++] = k.raw[i];
            part = normal(part); least = Math.min(least, Math.min(unlike(part, u, new int[m], true), unlike(part, u, new int[m]))); } }
        return least;
    }
    /** a stroke too few: the one of the model that has the least ink near it */
    void missing(Verdict v, float[][] u) { float far = 0; int which = -1; for (int i = 0; i < model.length; i++) { float d = near(new float[][]{ model[i] }, u); if (d > far) { far = d; which = i; } } if (which >= 0) v.bad.add(which); }
    Verdict judge(float[][] written, List<Kana> all) {
        Verdict v = new Verdict(); v.strokes = written.length; v.wanted = model.length; if (written.length == 0) return v;
        v.off = unlike(written); if (v.strokes == v.wanted) { float[][] u = normal(written); int n = u.length; v.off = Math.min(v.off, unlike(model, u, new int[n], true)); } // for the one asked for, a wrong order is not a wrong shape
        float top = 9; Kana like = null;
        for (Kana k : all) if (k != this) { float d = k.unlike(written); if (d < top) { top = d; like = k; } }
        v.shape = v.off < LOOSE && (v.off < top * NEAR || v.off < top * TWIN && like != null && ends(written, like));
        if (!v.shape && top < v.off && top < LOOSE) v.looksLike = like.kana;
        float[][] model = this.model; // the form that was written
        if (v.strokes != v.wanted) for (Kana k : also) if (k.model.length == v.strokes && curved(written) && k.unlike(written) <= v.off + .001f) { model = k.model; v.wanted = v.strokes; break; }
        if (v.strokes == v.wanted && model == this.model) { float least = unlike(model, normal(written), new int[v.strokes]); for (Kana k : also) if (k.model.length == v.strokes) { float d = unlike(k.model, normal(written), new int[v.strokes]); if (d < least) { least = d; model = k.model; } } }
        if (v.strokes != v.wanted && !v.shape) { float[][] u = fit(model, normal(written)); v.pieces = Math.max(near(model, u), near(u, model)) < PIECES; }
        if (v.strokes != v.wanted || !v.shape && v.off > (v.looksLike == null ? 1.8f : 1.5f) * LOOSE) { if (v.strokes < v.wanted && v.shape) missing(v, normal(written)); return v; }
        int[] best = new int[model.length]; unlike(model, normal(written), best); float[][] u = fit(model, normal(written));
        Map<Integer,String> closed = new TreeMap<>(); // the loop is there, but something else about it is wrong
        float asis = 0, paired = 0; int n = u.length; boolean moved = false;
        for (int i = 0; i < n; i++) { asis += Math.min(apart(model[i], u[i], false), apart(model[i], u[i], true)); paired += Math.min(apart(model[i], u[best[i]], false), apart(model[i], u[best[i]], true)); moved |= best[i] != i; }
        if (moved && (asis - paired) / n > .06f) v.order = best;
        for (int i = 0; i < n; i++) { float[] s = u[v.order == null ? i : best[i]]; if (apart(model[i], s, true) + .08f < apart(model[i], s, false) || apart(own(model[i]), own(s), true) + .15f < apart(own(model[i]), own(s), false)) v.reversed.add(i);
            double is = turn(model[i]), did = turn(s) * (v.reversed.contains(i) ? -1 : 1), d = Math.abs(is - did); // a missing loop hardly moves the average, but it shows here
            double long0 = length(model[i]), part = length(s) / long0;
            if (Math.abs(is) > LOOP && (d > OPEN && Math.abs(d - 360) > OPEN || part < (loops(s) ? .6 : SHORT))) { if (loops(s)) { String h = hint(model[i], s); closed.put(i, h.isEmpty() ? "is off" : h); } else v.partly.add(i); } }
        Map<Integer,String> odd = new TreeMap<>(); // each stroke by itself, whatever its size: in the whole a small one hardly counts
        for (int i = 0; i < n; i++) { if (v.reversed.contains(i)) continue; float[] s = u[v.order == null ? i : best[i]]; double is = turn(model[i]), did = turn(s);
            boolean bent = Math.abs(is) > 60 && Math.abs(is) < LOOP && Math.abs(did) > 60 && is * did < 0 && Math.abs(Math.abs(is - did) - 360) > 80;
            String place = place(model[i], s), end = ending(model[i], s);
            if (end != null) odd.put(i, end);
            else if (bent || apart(own(model[i]), own(s), false) > FORM || strays(model[i], s)) { String h = hint(model[i], s); odd.put(i, bent ? "bend it the other way" : place != null && (h.isEmpty() || whole(model[i], s)) ? place : h); } }
        for (Map.Entry<Integer,String> h : closed.entrySet()) if (!odd.containsKey(h.getKey())) odd.put(h.getKey(), h.getValue().equals("is off") ? "" : h.getValue());
        for (int i = 0; i < n; i++) { float[] s = u[v.order == null ? i : best[i]]; double m = opening(model[i]), o = opening(s), part = length(s) / Math.max(.05, length(model[i])); m *= Math.min(1, part * part); /* open for its own size */ if (length(model[i]) > 1 && m > .015 && o > 0 && o < FLAT * m && (odd.get(i) == null || !odd.get(i).contains("loop"))) odd.put(i, "make the loop bigger"); }
        { float[][] w = normal(written); double g = side(model, 0) / side(model, 1) * side(w, 1) / side(w, 0); if (g > NARROW) v.all = "make it wider"; else if (g < WIDE) v.all = "not so wide"; if (v.all != null) v.shape = false; }
        if (!odd.isEmpty()) v.shape = false;
        for (int i = 0; i < n; i++) { float[] s = u[v.order == null ? i : best[i]]; if (length(model[i]) > .5 && Math.min(apart(model[i], s, false), apart(model[i], s, true)) > ONE) v.shape = false; } // one bad stroke is enough, however good the others are
        if (!v.shape && (v.order != null ? 1 : 0) + (v.reversed.isEmpty() ? 0 : 1) + (v.partly.isEmpty() ? 0 : 1) > 1) { v.order = null; v.reversed.clear(); v.partly.clear(); return v; } // something else altogether
        v.hints.putAll(odd); v.bad.addAll(odd.keySet());
        if (!v.shape && v.all == null && odd.isEmpty() && v.order == null && v.reversed.isEmpty() && v.partly.isEmpty()) { float far = 0; for (int i = 0; i < n; i++) { float d = apart(model[i], u[i], false); if (d > far) { far = d; v.worst = i; } }
            for (int i = 0; i < n; i++) if (i == v.worst || apart(model[i], u[i], false) > Math.max(.09f, .7f * far)) { v.bad.add(i); v.hints.put(i, hint(model[i], u[i])); } }
        v.bad.addAll(v.reversed); v.bad.addAll(v.partly); if (v.worst >= 0) v.bad.add(v.worst); if (v.order != null) for (int i = 0; i < n; i++) if (v.order[i] != i) v.bad.add(i);
        return v;
    }
    /** LOOSE: strict on purpose, so that something is learned from it */
    static final int AHEAD = 7; static float LOOSE = .115f, NEAR = 1.15f, ONE = .15f, FORM = .23f; static double STRETCH = 1.8;
}
