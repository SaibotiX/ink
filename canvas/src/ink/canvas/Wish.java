package ink.canvas;
import java.util.*;

/** The events the user can set off in mayhem: a picture shows up, and whoever draws it, anywhere, gets what it shows. No words. What is not it is just a line, so trying costs nothing. Plain Java, like World. */
class Wish {
    static final int BOLT = 0, BUBBLE = 1, ROCK = 2, WHIRL = 3, TIDE = 4, STARS = 5, HEART = 6, N = 64; static final double LAST = 9, NEAR = .175; // LAST: seconds it can be drawn; NEAR: how far off the picture a drawing may be on average, in parts of its size
    final World w; int kind = -1; double born, next = 2.5, ghost; final List<Integer> deck = new ArrayList<>(); // kind -1: none; ghost: until when she passes through lines
    double zap = -9, bubble, whirl, wx, wy, tide = -999, rock, charm, heart, hy, nextStar; int stars; World.Body stone; final List<double[]> sky = new ArrayList<>(); // until when; where
    Wish(World w) { this.w = w; }

    // ---- the pictures, each in one stroke, in a box of 1 by 1
    static double[][] shape(int kind) {
        List<double[]> p = new ArrayList<>();
        if (kind == BOLT) return new double[][]{{.72, 0}, {.1, .56}, {.86, .44}, {.25, 1}};
        if (kind == ROCK) return new double[][]{{.5, 0}, {1, 1}, {0, 1}, {.5, 0}};
        if (kind == STARS) { for (int i = 0; i <= 5; i++) { double a = -Math.PI / 2 + i * Math.PI * .8; p.add(new double[]{.5 + .5 * Math.cos(a), .5 + .5 * Math.sin(a)}); } }
        else if (kind == TIDE) return wave(2.5, 1);
        else if (kind == WHIRL) return spiral(3, 0, 1);
        else for (int i = 0; i <= 40; i++) { double a = i * Math.PI / 20; p.add(kind == BUBBLE ? new double[]{.5 + .5 * Math.sin(a), .5 - .5 * Math.cos(a)} : new double[]{.5 + .5 * Math.pow(Math.sin(a), 3), .45 - (13 * Math.cos(a) - 5 * Math.cos(2 * a) - 2 * Math.cos(3 * a) - Math.cos(4 * a)) / 29}); }
        return p.toArray(new double[0][]);
    }
    static double[][] wave(double humps, int up) { double[][] p = new double[61][]; for (int i = 0; i <= 60; i++) p[i] = new double[]{i / 60.0, .5 - up * .5 * Math.sin(i / 60.0 * humps * 2 * Math.PI)}; return p; }
    static double[][] spiral(double turns, double from, int way) { int n = (int) (turns * 24); double[][] p = new double[n + 1][]; for (int i = 0; i <= n; i++) { double a = from + way * i * Math.PI / 12, r = .5 * i / n; p[i] = new double[]{.5 + r * Math.cos(a), .5 + r * Math.sin(a)}; } return p; }

    // ---- is it this picture?
    /** N points at equal steps along the line, stretched into the box of 1 by 1 */
    static double[] even(double[][] p) {
        double all = 0; for (int i = 1; i < p.length; i++) all += Math.hypot(p[i][0] - p[i-1][0], p[i][1] - p[i-1][1]);
        double[] o = new double[2 * N]; double x1 = 1e9, y1 = 1e9, x2 = -1e9, y2 = -1e9, gone = 0; int k = 0;
        for (int i = 1; i < p.length && k < N; i++) { double d = Math.hypot(p[i][0] - p[i-1][0], p[i][1] - p[i-1][1]); while (k < N && k * all / (N - 1) <= gone + d + 1e-9) { double t = d < 1e-9 ? 0 : (k * all / (N - 1) - gone) / d; o[2*k] = p[i-1][0] + (p[i][0] - p[i-1][0]) * t; o[2*k+1] = p[i-1][1] + (p[i][1] - p[i-1][1]) * t; k++; } gone += d; }
        for (; k < N; k++) { o[2*k] = p[p.length-1][0]; o[2*k+1] = p[p.length-1][1]; }
        for (int i = 0; i < N; i++) { x1 = Math.min(x1, o[2*i]); x2 = Math.max(x2, o[2*i]); y1 = Math.min(y1, o[2*i+1]); y2 = Math.max(y2, o[2*i+1]); }
        for (int i = 0; i < N; i++) { o[2*i] = (o[2*i] - x1) / Math.max(1e-6, x2 - x1); o[2*i+1] = (o[2*i+1] - y1) / Math.max(1e-6, y2 - y1); } return o;
    }
    static final List<List<double[]>> KNOWN = new ArrayList<>(); // for every kind the ways to draw it; its mirror image is one too
    static { for (int k = 0; k <= HEART; k++) { List<double[][]> l = new ArrayList<>(); if (k == TIDE) for (double h = 1.5; h <= 4; h += .5) { l.add(wave(h, 1)); l.add(wave(h, -1)); } else if (k == WHIRL) for (double t = 1.5; t <= 5; t += .5) for (int a = 0; a < 8; a++) l.add(spiral(t, a * Math.PI / 4, 1)); else l.add(shape(k));
            List<double[]> e = new ArrayList<>(); for (double[][] p : l) { e.add(even(p)); double[][] m = new double[p.length][]; for (int i = 0; i < p.length; i++) m[i] = new double[]{1 - p[i][0], p[i][1]}; e.add(even(m)); } KNOWN.add(e); } }
    static boolean closed(int k) { return k == BUBBLE || k == ROCK || k == STARS || k == HEART; }
    /** how far a drawing is from a kind on average, 0 is exactly it */
    static double off(double[] a, int kind, double wide, double high) {
        if (kind == BOLT && high < wide * 1.05 || kind == TIDE && wide < high * 1.3 || kind != BOLT && kind != TIDE && Math.max(wide, high) > 2.3 * Math.min(wide, high)) return 1;
        boolean round = closed(kind); if (round && Math.hypot(a[0] - a[2*N-2], a[1] - a[2*N-1]) > .4) return 1; double best = 1;
        for (double[] t : KNOWN.get(kind)) for (int way = 0; way < 2; way++) for (int s = 0; s < (round ? N : 1); s++) { double d = 0; for (int i = 0; i < N && d < best * N; i++) { int j = round ? (i + s) % N : i; if (way == 1) j = N - 1 - j; d += Math.hypot(a[2*i] - t[2*j], a[2*i+1] - t[2*j+1]); } best = Math.min(best, d / N); }
        return best;
    }
    /** always the same way round, twice or nearly, from its middle outwards or back */
    static boolean whirls(double[][] p, double wide, double high) {
        double size = Math.max(wide, high), sum = 0, all = 0, was = 0; if (size > 2 * Math.min(wide, high)) return false; double[] q = p[0]; boolean any = false;
        for (double[] o : p) { double d = Math.hypot(o[0] - q[0], o[1] - q[1]); if (d < size * .05) continue; double a = Math.atan2(o[1] - q[1], o[0] - q[0]); if (any) { double t = a - was; while (t > Math.PI) t -= 2 * Math.PI; while (t < -Math.PI) t += 2 * Math.PI; sum += t; all += Math.abs(t); } any = true; was = a; q = o; }
        if (Math.abs(sum) < 8.5 || Math.abs(sum) < all * .8) return false; // one turn and a third
        double[] e = even(p); double[] r = new double[4]; for (int i = 0; i < N; i++) r[i * 4 / N] += Math.hypot(e[2*i] - .5, e[2*i+1] - .5) / (N / 4); double in = Math.min(r[0], r[3]), out = Math.max(r[0], r[3]); return in < .3 && out > in * 1.5 && Math.max(r[1], r[2]) < out * 1.12;
    }
    /** once around or more often, always at about the same distance from the middle */
    static boolean rounds(double[][] p, double wide, double high) {
        double size = Math.max(wide, high), sum = 0, all = 0; if (size > 1.9 * Math.min(wide, high)) return false; double[] e = even(p); double mean = 0, off = 0, was = 0; double[] r = new double[N];
        for (int i = 0; i < N; i++) { r[i] = Math.hypot(e[2*i] - .5, e[2*i+1] - .5); mean += r[i] / N; } for (double d : r) off += Math.abs(d - mean) / N; if (mean < .36 || off > mean * .16) return false;
        boolean any = false; for (int i = 0; i < p.length; i++) { double a = Math.atan2((p[i][1] - p[0][1]) / high - (.5 - e[1]), (p[i][0] - p[0][0]) / wide - (.5 - e[0])); if (any) { double t = a - was; while (t > Math.PI) t -= 2 * Math.PI; while (t < -Math.PI) t += 2 * Math.PI; sum += t; all += Math.abs(t); } any = true; was = a; }
        return Math.abs(sum) > 5.2 && Math.abs(sum) > all * .85;
    }
    /** goes one way, up and down at least one and a half times */
    static boolean waves(double[][] p, double wide, double high) {
        if (wide < high * 1.25 || high < 12) return false; double way = 0; for (int i = 1; i < p.length; i++) way += Math.abs(p[i][0] - p[i-1][0]); if (Math.abs(p[p.length-1][0] - p[0][0]) < way * .8) return false;
        int turns = 0, dir = 0; double low = p[0][1], top = low; for (double[] o : p) { low = Math.max(low, o[1]); top = Math.min(top, o[1]); if (dir >= 0 && o[1] < low - high * .35) { turns += dir == 0 ? 0 : 1; dir = -1; top = o[1]; } else if (dir <= 0 && o[1] > top + high * .35) { turns += dir == 0 ? 0 : 1; dir = 1; low = o[1]; } if (dir < 0) low = top; if (dir > 0) top = low; }
        return turns >= 2 && turns <= 11;
    }
    double last = 1; // how far off the last drawing was, for the log
    /** a line was drawn: is it what the picture shows? */
    static double judge(int kind, float[] x, float[] y, int n) {
        float x1 = 1e9f, x2 = -1e9f, y1 = 1e9f, y2 = -1e9f; double[][] p = new double[n][]; for (int i = 0; i < n; i++) { p[i] = new double[]{x[i], y[i]}; x1 = Math.min(x1, x[i]); x2 = Math.max(x2, x[i]); y1 = Math.min(y1, y[i]); y2 = Math.max(y2, y[i]); }
        if (n < 5 || Math.max(x2 - x1, y2 - y1) < 60) return 1; if (kind == WHIRL) return whirls(p, x2 - x1, y2 - y1) ? 0 : 1; if (kind == TIDE) return waves(p, x2 - x1, y2 - y1) ? 0 : 1; if (kind == BUBBLE) return rounds(p, x2 - x1, y2 - y1) ? 0 : 1;
        if (closed(kind)) { double size = Math.max(x2 - x1, y2 - y1), all = 0, gone = 0; for (int i = 1; i < n; i++) all += Math.hypot(x[i] - x[i-1], y[i] - y[i-1]); boolean away = false; int cut = 0, at = 0; double near = 1e9; // more than once around: the first time counts
            for (int i = 1; i < n; i++) { gone += Math.hypot(x[i] - x[i-1], y[i] - y[i-1]); double d = Math.hypot(x[i] - x[0], y[i] - y[0]); if (d > size * .45) { if (near < size * .22 && gone < all * .85 && at > 0) { cut = at; break; } away = true; near = 1e9; } else if (away && d < near && gone > size * 1.8) { near = d; at = i; } }
            if (cut > 5) { double q = judge(kind, Arrays.copyOf(x, cut + 1), Arrays.copyOf(y, cut + 1), cut + 1); if (q <= NEAR) return q; } }
        double[] a = even(p); double q = off(a, kind, x2 - x1, y2 - y1); if (q > NEAR) return q;
        for (int k = 0; k <= HEART; k++) if (k != kind && k != WHIRL && k != TIDE && off(a, k, x2 - x1, y2 - y1) < q - .012) return Math.max(q, NEAR) + .001; return q; // rather something else
    }
    static class Try { float[] x, y; int n, id; double t; } final ArrayDeque<Try> tries = new ArrayDeque<>(); // the last lines while the picture is there: a heart may be two halves, a triangle three lines
    boolean drawn(float[] x, float[] y, int n) {
        if (kind < 0) return false; last = judge(kind, x, y, n); Set<Integer> used = new HashSet<>(); Try now = new Try(); now.x = x; now.y = y; now.n = n; List<Try> set = new ArrayList<>(); set.add(now);
        for (Try t : tries) { if (last <= NEAR || set.size() > 2 || w.clock - t.t > 4) break; set.add(t); double q = any(set, new ArrayList<>()); if (q <= NEAR) { last = q; for (Try s : set) if (s != now) used.add(s.id); } }
        if (last > NEAR) return false; float[][] all = join(used.isEmpty() ? Collections.singletonList(now) : set, 0);
        if (!used.isEmpty()) { Set<World.Part> gone = new HashSet<>(); for (World.Body b : w.lines) for (World.Part p : b.parts) if (used.contains(p.id)) gone.add(p); w.remove(gone); } // its other strokes were lines until now
        give(kind, all[0], all[1], all[0].length); kind = -1; tries.clear(); next = w.clock + 3 + w.dice.nextInt(4); return true; }
    void keep(float[] x, float[] y, int n, int id) { if (kind < 0) return; Try t = new Try(); t.x = Arrays.copyOf(x, n); t.y = Arrays.copyOf(y, n); t.n = n; t.id = id; t.t = w.clock; tries.addFirst(t); if (tries.size() > 3) tries.removeLast(); }
    static float[][] join(List<Try> l, int back) { int n = 0, k = 0; for (Try t : l) n += t.n; float[][] o = new float[2][n]; for (int j = 0; j < l.size(); j++) { Try t = l.get(j); for (int i = 0; i < t.n; i++, k++) { int z = (back >> j & 1) == 1 ? t.n - 1 - i : i; o[0][k] = t.x[z]; o[1][k] = t.y[z]; } } return o; }
    /** the strokes as one line, in every order and direction: how near is the best */
    double any(List<Try> left, List<Try> in) {
        double best = 1; if (left.isEmpty()) { for (int b = 0; b < 1 << in.size(); b++) { float[][] o = join(in, b); double q = judge(kind, o[0], o[1], o[0].length); best = Math.min(best, q); if (best <= NEAR) return best; } return best; }
        for (Try t : new ArrayList<>(left)) { List<Try> l = new ArrayList<>(left), i = new ArrayList<>(in); l.remove(t); i.add(t); best = Math.min(best, any(l, i)); if (best <= NEAR) return best; } return best;
    }

    // ---- what it does
    void give(int k, float[] x, float[] y, int n) {
        double mx = 0, my = 0; for (int i = 0; i < n; i++) { mx += x[i] / n; my += y[i] / n; } World.Body b = w.bean; double now = w.clock; w.rest = 0;
        if (k == BOLT) { zap = now; hurl(-650, -520, 4); } else if (k == BUBBLE) bubble = now + 7; else if (k == WHIRL) { whirl = now + 7; wx = Math.min(850, mx); wy = Math.min(my, w.ry - w.ball); }
        else if (k == TIDE) tide = 1324; else if (k == STARS) { stars = 7; nextStar = now; } else if (k == HEART) { charm = now + 8; heart = Math.max(80, Math.min(850, mx)); hy = my; }
        else { float low = -1e9f; for (int i = 0; i < n; i++) low = Math.max(low, y[i]); float[] v = new float[n]; for (int i = 0; i < n; i++) v[i] = (float) (y[i] + w.ry + 6 - low); stone = w.fixed(x, v, n); rock = now + 11; } // it stands on the ground
    }
    void hurl(double vx, double vy, double daze) { w.bean.vx = vx; w.bean.vy = vy; w.dazed = Math.max(w.dazed, w.clock + daze); w.ram = w.back = 0; w.leap = 0; ghost = w.clock + .5; }
    /** she is in its hands: she can do nothing, and no line is in the way */
    void hold() { w.dazed = Math.max(w.dazed, w.clock + .1); w.ram = w.back = 0; ghost = Math.max(ghost, w.clock + .05); }

    void step() {
        double now = w.clock, t = World.STEP; World.Body b = w.bean;
        if (kind < 0 && now > next) { if (deck.isEmpty()) { for (int i = 0; i <= HEART; i++) deck.add(i); Collections.shuffle(deck, w.dice); } kind = deck.remove(0); born = now; tries.clear(); } else if (kind >= 0 && now > born + LAST) { kind = -1; next = now + 2 + w.dice.nextInt(3); }
        if (now < bubble) { hold(); double to = Math.max(-240, Math.min(240, (w.ry - 640 + 25 * Math.sin(now * 2) - b.y) * 2)); b.vx += (-70 - b.vx) * t * 4; b.vy += (to - b.vy) * t * 8 - World.G * t; }
        else if (now < whirl) { hold(); double a = now * 5, to = 46; b.vx += (Math.max(-900, Math.min(900, (wx + to * Math.cos(a) - b.x) * 6)) - b.vx) * t * 10; b.vy += (Math.max(-900, Math.min(900, (wy + to * .5 * Math.sin(a) - b.y) * 6)) - b.vy) * t * 10 - World.G * t; }
        if (tide > -300) { tide -= 640 * t; if (Math.abs(b.x - tide - 60) < 90 || b.x > tide + 60 && b.x < tide + 400) { hold(); b.vx = -680; b.vy += ((w.ry - w.ball - 90 - b.y) * 5 - b.vy) * t * 8 - World.G * t; w.dazed = now + 1; } }
        if (stars > 0 && now > nextStar) { nextStar = now + .75; stars--; sky.add(new double[]{b.x + 260, -60}); }
        for (Iterator<double[]> i = sky.iterator(); i.hasNext(); ) { double[] s = i.next(); s[1] += 1500 * t; s[0] += (b.x - s[0]) * t * 5; if (s[1] > b.y - w.ball) { i.remove(); if (Math.abs(s[0] - b.x) < w.ball + 40) hurl(-560, -330, .7); } }
        if (now < charm) { w.ram = w.back = 0; w.berserk = false; }
        if (stone != null && now > rock) { w.broke.add(new double[]{(stone.left + stone.right) / 2, (stone.top + stone.bottom) / 2, 9}); stone = null; }
    }
}
