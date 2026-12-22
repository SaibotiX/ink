package ink.canvas;
import java.util.*;

/**
 * The physics under Bean: every line the user draws is a stiff wire with weight. Lines drawn across each other stick together,
 * but a joint carries only so much: one crossing is weak, several, or a long overlap, are strong. Plain Java, so the PC can try it (tools/WorldTest.java).
 */
class World {
    static final double CELL = 24, G = 1400, R = 5, STEP = 1 / 120.0, WATER = 1545, BALL = 58;
    static final double SNAP = 1.25e8; static final int CUTS = 14, EACH = 2; /* loads are looked at every so many steps */ // the bending a single line stands in its middle; at how many places along a body that is looked at
    static final double PULL = 3e6, BEND = 6e7; // what a joint of one crossing carries. Bean on the middle of a gap bends it with 5e7, the wire itself with 3.5e7

    /** one stroke, in its own coordinates; where it sits in its body (dx, dy, da) */
    static class Part { double[] px, py, hx, hy; /* hooks: where a point drawn into the ground holds on; NaN: it does not */ boolean crumb; double m, dx, dy, da, X, Y, A, fx, fy, t, cx, cy, in; int id; Object art; }
    static class Joint { Part p, q; double[] ax, ay; int[] ip, iq; double bx, by, pull, bend, load; Set<Part> side; } // ax, ay: the crossings, as p sees them; side: what hangs on p's end, null if there is another way around
    static class Body {
        double[] lx, ly, wx, wy; double x, y, a, vx, vy, w, im, ii, top, bottom, left, right, still, born, ox, oy, ow, wet, load, sx, sy, px, py, pa; double[] pm; final double[][] bent = new double[2][CUTS]; // load: how near it is to snapping, and where; wet: seconds in the water
        List<Part> parts = new ArrayList<>(); List<Joint> joints = new ArrayList<>(); Part[] of; boolean[] root; int[] pins = {}; double[] pinX, pinY; Map<Body, Double> apart = new HashMap<>();
        boolean[] ends = {}; int[][] grid; int gw; double gx, gy; // the wire stops at this point; which pieces are near a place, in its own coordinates
        boolean asleep() { return still > .6; }
        void place() { double c = Math.cos(a), s = Math.sin(a), l = 1e9, t = 1e9, r = -1e9, u = -1e9; double[] lx = this.lx, ly = this.ly, wx = this.wx, wy = this.wy; px = x; py = y; pa = a;
            for (int i = 0, n = lx.length; i < n; i++) { double qx = x + lx[i] * c - ly[i] * s, qy = y + lx[i] * s + ly[i] * c; wx[i] = qx; wy[i] = qy; if (qx < l) l = qx; if (qx > r) r = qx; if (qy < t) t = qy; if (qy > u) u = qy; } left = l; right = r; top = t; bottom = u; }
        void follow() { if (lx.length < 40 || Math.abs(x - px) + Math.abs(y - py) + Math.abs(a - pa) * 400 > .12) place(); } // what hardly moves need not be worked out again
        void index() {
            double x1 = -1e9, y1 = -1e9; gx = gy = 1e9; for (int i = 0; i < lx.length; i++) { gx = Math.min(gx, lx[i] - 12); gy = Math.min(gy, ly[i] - 12); x1 = Math.max(x1, lx[i] + 12); y1 = Math.max(y1, ly[i] + 12); }
            gw = (int) ((x1 - gx) / CELL) + 1; int gh = (int) ((y1 - gy) / CELL) + 1; List<List<Integer>> g = new ArrayList<>(); for (int i = 0; i < gw * gh; i++) g.add(null);
            for (int j = 0; j + 1 < lx.length; j++) if (!ends[j]) for (int cy = (int) ((Math.min(ly[j], ly[j+1]) - 11 - gy) / CELL); cy <= (int) ((Math.max(ly[j], ly[j+1]) + 11 - gy) / CELL); cy++) for (int cx = (int) ((Math.min(lx[j], lx[j+1]) - 11 - gx) / CELL); cx <= (int) ((Math.max(lx[j], lx[j+1]) + 11 - gx) / CELL); cx++)
                { int k = cy * gw + cx; if (cx < gw && k < g.size()) { if (g.get(k) == null) g.set(k, new ArrayList<>()); g.get(k).add(j); } }
            grid = new int[g.size()][]; for (int i = 0; i < grid.length; i++) if (g.get(i) != null) { grid[i] = new int[g.get(i).size()]; for (int k = 0; k < grid[i].length; k++) grid[i][k] = g.get(i).get(k); }
        }
        /** the pieces near a place on the page; null: none */
        int[] at(double px, double py) { double c = Math.cos(a), s = Math.sin(a), qx = (px - x) * c + (py - y) * s - gx, qy = -(px - x) * s + (py - y) * c - gy; if (qx < 0 || qy < 0) return null; int cx = (int) (qx / CELL), k = (int) (qy / CELL) * gw + cx; return cx < gw && k < grid.length ? grid[k] : null; }
        double[] spot(Joint j) { double c = Math.cos(a), s = Math.sin(a); return new double[]{x + j.bx * c - j.by * s, y + j.bx * s + j.by * c}; }
    }
    static class Hit { Body a, b; Part pa, pb; boolean pin; double nx, ny, ax, ay, bx, by, jn, jt, mn, mt, bias, mu, want, am, ai, bm, bi; } // n points from b to a; b null: the ground

    double left = 420, right = 850, ly = 1000, ry = 1000; // the two cliffs: their edges and heights
    final List<Body> lines = new ArrayList<>(); final Body bean = new Body(); final List<Hit> hits = new ArrayList<>(), spare = new ArrayList<>(); int beat; final List<double[]> broke = new ArrayList<>(); // broke: where, for the picture to take
    double ball = BALL, power, quaked, shouted, burnt; boolean siege; // siege: the other game, the user holds her back; power grows without end, and with it everything she is
    static final int HOPS = 0, RAMS = 1, QUAKES = 6, SCREAMS = 8, GOD = 11;
    double walk; boolean stands, hop, going, bump, struck, stomp, dig, berserk; int temper, dir = 1; final Random dice = new Random(); double whim, leap, side, dug, far, back, ram, rage, snapped; /* temper: hops in a row that led nowhere; back, ram: until when it steps back, and storms; rage 0..1: how violently the user draws */ double rest, calm, stuck, clock, air; int ids; // seconds since anything moved, since a line moved, since Bean got no further

    World() { bean.lx = bean.ly = new double[]{0}; bean.wx = new double[1]; bean.wy = new double[1]; bean.im = 1 / 350.0; }
    void start(double x) { bean.x = x; bean.y = ly - ball; bean.vx = bean.vy = 0; bean.place(); rest = 0; going = false; temper = 0; whim = leap = 0; dir = 1; far = x; back = ram = 0; }

    /** the longer she is held back, the more of everything */
    void grow(double p) { power = p; rage = Math.min(1, p / 5.1); double b = Math.min(150, BALL * (1 + .05 * p)); bean.y -= b - ball; ball = b; bean.place(); }
    final Wish wish = new Wish(this); // what the user can draw for an effect
    // ---- disasters (Disaster.java) happen anywhere, to whoever is there
    final List<Disaster> dooms = new ArrayList<>(), over = new ArrayList<>(); final List<Integer> deck = new ArrayList<>(); /* each comes once before one comes again */ double nextDoom = 4, dazed, sick; boolean slick; // over: for the log; dazed, sick: until when she is; slick: no hold under her feet
    /** burns points away: circles {x, y, r}, or boxes {x, y, half its width, half its height}. No might asked, no word said. Returns how many */
    int burn(List<double[]> at) {
        int all = 0; if (at.isEmpty()) return 0;
        for (Body b : new ArrayList<>(lines)) { boolean[] gone = null; for (double[] c : at) { double rx = c[2], ry = c.length > 3 ? c[3] : rx; if (b.left > c[0] + rx || b.right < c[0] - rx || b.top > c[1] + ry || b.bottom < c[1] - ry) continue;
                for (int i = 0; i < b.wx.length; i++) { double dx = b.wx[i] - c[0], dy = b.wy[i] - c[1]; if (c.length > 3 ? Math.abs(dx) < rx && Math.abs(dy) < ry : dx * dx + dy * dy < rx * rx) { if (gone == null) gone = new boolean[b.wx.length]; if (!gone[i]) all++; gone[i] = true; } } }
            if (gone != null) carve(b, gone); }
        if (all > 0) wake(); return all;
    }
    int burn(double... c) { return burn(Collections.singletonList(c)); }
    /** the highest point of line near x; the ground if there is none */
    double top(double x) { double t = ry; for (Body b : lines) if (b.left < x + 14 && b.right > x - 14 && b.top < t) for (int i = 0; i < b.wx.length; i++) if (Math.abs(b.wx[i] - x) < 14 && b.wy[i] < t) t = b.wy[i]; return t; }
    /** any point of line within r of a place, a random one; null if there is none */
    double[] some(double x, double y, double r) { double[] s = null; int n = 0; for (Body b : lines) if (b.left < x + r && b.right > x - r && b.top < y + r && b.bottom > y - r) for (int i = 0; i < b.wx.length; i++) if (Math.abs(b.wx[i] - x) < r && Math.abs(b.wy[i] - y) < r && dice.nextInt(++n) == 0) s = new double[]{b.wx[i], b.wy[i]}; return s; }
    /** moves the lines between x - r and x + r, below top, towards a speed, each by as much of it as is in there */
    boolean press(double x, double r, double top, double vx, double vy, double rate) {
        boolean any = false; for (Body b : lines) { if (b.left > x + r || b.right < x - r || b.bottom < top) continue; int in = 0; for (int i = 0; i < b.wx.length; i++) if (Math.abs(b.wx[i] - x) < r && b.wy[i] > top) in++; if (in == 0) continue;
            double k = Math.min(1, rate * in / b.wx.length); if (!Double.isNaN(vx)) b.vx += (vx - b.vx) * k; if (!Double.isNaN(vy)) b.vy += (vy - b.vy) * k; b.still = 0; any = true; } if (any) rest = 0; return any; }
    static final double STAGE = 8, CLUTTER = 2200; double wound; // seconds a stage takes on an empty field; so many points of line, and she gets worked up twice as fast
    void wind() { double n = 0; for (Body b : lines) n += b.wx.length; double dt = clock - wound; wound = clock; grow(power + dt / STAGE * (1 + n / CLUTTER)); }
    boolean god() { return siege && power >= GOD; }
    /** is Bean down at the level of the music, not on a heap high above it? */
    boolean home() { return Math.abs(bean.y + ball - ry) < 100; }
    boolean there() { return clock > wish.ghost && bean.x > 930 && (stands && home() || god()); }
    /** Where does Bean want to go? It stays away from the edge until something leads over it and lies still. */
    void think() {
        boolean love = siege && clock < wish.charm; double goal = love ? wish.heart : 945; int way1 = goal < bean.x ? -1 : 1; if (clock < dazed) { walk = 0; dig = hop = false; leap = 0; ram = back = 0; return; }
        if (love) { walk = lim((goal - bean.x) * 4, 260); dig = hop = berserk = false; leap = 0; ram = back = 0; rest = 0; return; }
        if (god()) { walk = 150; berserk = true; dig = hop = false; ram = 0; rest = 0; return; }
        boolean here = !siege && bean.x < left - 10 && bean.y + ball > ly - 40, lies = !Double.isNaN(floor(left + 45, ly)), way = going = lies && (going || calm > .35 * (1 - rage)), on = !Double.isNaN(floor(bean.x + 62)) || !here && !Double.isNaN(floor(bean.x + 80, bean.y + ball, Math.max(ly, ry) + 60)); // down from a heap is fine, if something is there to land on
        double to = here && !way ? left - 230 : goal, d = to - bean.x; walk = Math.abs(d) < 8 || !here && d > 0 && !on ? 0 : d > 0 ? (siege ? 120 + 14 * power : 150) * (1 + .9 * rage) : siege ? -(150 + 14 * power) : -110;
        boolean above = bean.x > Math.max(900, right + 10) && bean.y + ball < ry - 100, lost = !here && walk == 0 && !home() && !Double.isNaN(floor(bean.x, bean.y + ball + 150, Math.max(ly, ry) + 60)); // on a heap: over the music, or with no way on but something further down
        dig = stands && (above || lost && rest > .6) && clock > ram; if (dig) { walk = 0; rest = Math.min(rest, 1); return; }
        berserk = rage > .78 || berserk && rage > .45; dir = clock < ram ? dir : siege ? way1 : 1;
        if (berserk) { // no plan any more: she storms, leaps, slams, turns round
            if (!stands || clock < whim) return; boolean stay = here && !lies; double q = dice.nextDouble(); hop = false; temper = 0; stuck = 0; rest = 0;
            whim = clock + .25 + dice.nextDouble() * .45;
            if (q < (stay ? .7 : .6 + Math.min(.2, power * .02))) { dir = stay ? bean.x < left / 2 ? 1 : -1 : siege ? way1 : q < .08 ? -1 : 1; back = clock; ram = whim; } // storms
            else { leap = siege ? -330 - 45 * power - dice.nextInt(200) : -620 - dice.nextInt(400); side = stay ? (left / 2 - bean.x) * 1.5 : q < .8 ? siege ? way1 * (120 + 30 * power) : 330 : 40; } // leaps, or straight up and down on it with all her weight
            return; }
        if (bean.x > far + 40) { far = bean.x; temper = 0; } else if (bean.x < far - 250) far = bean.x;
        if ((walk > 0 || siege && walk < 0) && stuck > (siege ? .2 : .4) && stands && clock > ram) { stuck = 0; if (siege && power < RAMS) hop = power >= HOPS; else if (++temper < (rage > .65 ? 1 : siege || rage > .35 ? 2 : 3)) hop = true; else { back = clock + (siege ? .3 : .5); ram = back + .8; rest = 0; } } // twice it hops, then it has had enough; in a rage at once
        if (rage > .5 && walk == 0 && here && stands && rest > 1.3 - rage) stomp = true; // it can not stand still
    }

    // ---- drawing, joining, coming apart
    /** a drawn line becomes a wire, stuck to what it crosses; null if it is too short to be one */
    Part add(float[] px, float[] py, int n) {
        double all = 0; for (int i = 1; i < n; i++) all += Math.hypot(px[i] - px[i-1], py[i] - py[i-1]);
        List<double[]> p = new ArrayList<>(); double[] q = {px[0], py[0]}; p.add(q); double gap = Math.max(12, Math.min(27, all / 110));
        for (int i = 1; i < n; i++) for (double d; (d = Math.hypot(px[i] - q[0], py[i] - q[1])) >= gap; ) p.add(q = new double[]{q[0] + (px[i] - q[0]) * gap / d, q[1] + (py[i] - q[1]) * gap / d});
        if (p.size() < 3) return null;
        Part me = new Part(); int k = p.size(); me.id = ++ids; me.m = all < 500 ? all : 500 + (all - 500) * (siege ? .5 : .12); /* a scribble is mostly air */ me.px = new double[k]; me.py = new double[k];
        for (double[] o : p) { me.X += o[0] / k; me.Y += o[1] / k; } for (int i = 0; i < k; i++) { me.px[i] = p.get(i)[0] - me.X; me.py[i] = p.get(i)[1] - me.Y; }
        me.hx = new double[k]; me.hy = new double[k]; for (int i = 0; i < k; i++) { double[] o = p.get(i); boolean in = rock(o[0], o[1]); me.hx[i] = in ? o[0] : Double.NaN; me.hy[i] = in ? o[1] : Double.NaN; }
        List<Part> parts = new ArrayList<>(); List<Joint> joints = new ArrayList<>(); parts.add(me); double vx = 0, vy = 0, m = me.m;
        for (Iterator<Body> it = lines.iterator(); it.hasNext(); ) { Body o = it.next(); Map<Part, List<double[]>> on = new LinkedHashMap<>(); Map<Part, Integer> first = new HashMap<>(); int go = 0; for (Part q1 : o.parts) { first.put(q1, go); go += q1.px.length; }
            for (int i = 0; i < k; i++) for (int h = 0; h < 2; h++) { double[] u = p.get(i), v = p.get(Math.min(k - 1, i + 1)); double x = (u[0] * (2 - h) + v[0] * h) / 2, y = (u[1] * (2 - h) + v[1] * h) / 2; int[] c = o.at(x, y); if (c == null) continue;
                for (int j : c) { double[] e = near(o, j, x, y); if (Math.hypot(x - e[0], y - e[1]) > 9) continue; List<double[]> l = on.computeIfAbsent(o.of[j], z -> new ArrayList<>()); if (l.size() > 40) continue; boolean known = false; for (double[] z : l) if (Math.hypot(z[0] - x, z[1] - y) < 25) known = true; if (!known) l.add(new double[]{x, y, i, j - first.get(o.of[j])}); } }
            if (on.isEmpty()) continue;
            it.remove(); lift(o); parts.addAll(o.parts); joints.addAll(o.joints); vx += o.vx / o.im; vy += o.vy / o.im; m += 1 / o.im;
            for (Map.Entry<Part, List<double[]>> e : on.entrySet()) { Joint j = new Joint(); j.p = me; j.q = e.getKey(); int c = e.getValue().size(); j.ax = new double[c]; j.ay = new double[c]; j.ip = new int[c]; j.iq = new int[c]; for (int i = 0; i < c; i++) { j.ip[i] = (int) e.getValue().get(i)[2]; j.iq[i] = (int) e.getValue().get(i)[3]; j.ax[i] = e.getValue().get(i)[0] - me.X; j.ay[i] = e.getValue().get(i)[1] - me.Y; } joints.add(j); } }
        build(parts, joints, vx / m, vy / m, 0, me.X, me.Y, .7); wake(); return me;
    }
    /** inside of the ground: what is drawn there is a hook, it holds on instead of being pushed out */
    boolean rock(double x, double y) { return siege ? y > ry + 3 : x < left - 3 && y > ly + 3 || x > right + 3 && y > ry + 3; }
    /** the hooks of a body: both ends of every stretch that is in the ground, a few of them if there are many */
    static void hook(Body b) {
        int n = b.wx.length, k = 0; b.root = new boolean[n]; List<double[]> at = new ArrayList<>();
        for (Part p : b.parts) { int len = p.px.length; if (p.hx != null) for (int i = 0; i < len; i++) if (!Double.isNaN(p.hx[i])) { b.root[k + i] = true; if (i == 0 || i == len - 1 || Double.isNaN(p.hx[i-1]) || Double.isNaN(p.hx[i+1])) at.add(new double[]{k + i, p.hx[i], p.hy[i]}); } k += len; }
        if (at.size() > 8) { at.sort((p, q) -> Double.compare(p[1], q[1])); List<double[]> few = new ArrayList<>(); for (int i = 0; i < 8; i++) few.add(at.get(i * (at.size() - 1) / 7)); at = few; }
        b.pins = new int[at.size()]; b.pinX = new double[at.size()]; b.pinY = new double[at.size()]; for (int i = 0; i < b.pins.length; i++) { b.pins[i] = (int) at.get(i)[0]; b.pinX[i] = at.get(i)[1]; b.pinY[i] = at.get(i)[2]; }
    }
    /** where every part is on the page now */
    static void lift(Body b) { double c = Math.cos(b.a), s = Math.sin(b.a); for (Part p : b.parts) { p.X = b.x + p.dx * c - p.dy * s; p.Y = b.y + p.dx * s + p.dy * c; p.A = b.a + p.da; } }
    /** one body out of parts that lie where lift() left them; it moves on as the point (cx, cy) of the old one did */
    Body build(List<Part> parts, List<Joint> joints, double vx, double vy, double w, double cx, double cy, double grace) {
        Body b = new Body(); b.parts = parts; b.joints = joints; int n = 0; double m = 0; for (Part p : parts) { n += p.px.length; m += p.m; }
        double[] x = new double[n], y = new double[n]; b.pm = new double[n]; b.of = new Part[n]; b.ends = new boolean[n]; int k = 0;
        for (Part p : parts) { double c = Math.cos(p.A), s = Math.sin(p.A), w1 = p.m / p.px.length / m; for (int i = 0; i < p.px.length; i++, k++) { x[k] = p.X + p.px[i] * c - p.py[i] * s; y[k] = p.Y + p.px[i] * s + p.py[i] * c; b.of[k] = p; b.pm[k] = p.m / p.px.length; b.x += x[k] * w1; b.y += y[k] * w1; } b.ends[k-1] = true; }
        double in = 0; b.lx = x; b.ly = y; b.wx = new double[n]; b.wy = new double[n]; for (Part p : parts) { p.dx = p.X - b.x; p.dy = p.Y - b.y; p.da = p.A; p.cx = p.cy = p.in = 0; }
        for (int i = 0; i < n; i++) { Part p = b.of[i]; x[i] -= b.x; y[i] -= b.y; double mi = p.m / p.px.length, r = mi * (x[i] * x[i] + y[i] * y[i]); in += r; p.in += r; p.cx += x[i] / p.px.length; p.cy += y[i] / p.px.length; }
        b.im = 1 / m; b.ii = 1 / (in + m * 100); b.vx = vx - w * (b.y - cy); b.vy = vy + w * (b.x - cx); b.w = w; b.born = clock + grace; b.place(); b.index();
        for (Joint j : joints) { double c = Math.cos(j.p.da), s = Math.sin(j.p.da), ax = 0, ay = 0, far = 0; int z = j.ax.length; for (int i = 0; i < z; i++) { ax += j.ax[i] / z; ay += j.ay[i] / z; } for (int i = 0; i < z; i++) far += Math.hypot(j.ax[i] - ax, j.ay[i] - ay);
            j.bx = j.p.dx + ax * c - ay * s; j.by = j.p.dy + ax * s + ay * c; j.pull = PULL * z; j.bend = BEND * (1 + far / 40); j.side = null; }
        bridges(parts, joints);
        hook(b); lines.add(b); return b;
    }
    static Map<Part, List<Joint>> web(List<Joint> js) { Map<Part, List<Joint>> m = new HashMap<>(); for (Joint j : js) { m.computeIfAbsent(j.p, z -> new ArrayList<>()).add(j); m.computeIfAbsent(j.q, z -> new ArrayList<>()).add(j); } return m; }
    static Set<Part> reach(Part from, Map<Part, List<Joint>> web, Joint without) {
        Set<Part> in = new HashSet<>(); ArrayDeque<Part> todo = new ArrayDeque<>(); in.add(from); todo.add(from);
        for (Part p; (p = todo.poll()) != null; ) for (Joint j : web.getOrDefault(p, Collections.emptyList())) if (j != without) { Part o = j.p == p ? j.q : j.p; if (in.add(o)) todo.add(o); } return in;
    }
    /** finds the joints without another way around them (Tarjan) and notes what hangs on them */
    static void bridges(List<Part> parts, List<Joint> joints) {
        if (joints.isEmpty()) return; Map<Part, List<Joint>> web = web(joints); Map<Part, Integer> seen = new HashMap<>(), low = new HashMap<>(); Map<Part, Joint> came = new HashMap<>(); Map<Part, Iterator<Joint>> next = new HashMap<>(); int n = 0;
        for (Part s : parts) { if (seen.containsKey(s) || !web.containsKey(s)) continue; ArrayDeque<Part> way = new ArrayDeque<>(); way.push(s); seen.put(s, n); low.put(s, n++); next.put(s, web.get(s).iterator());
            while (!way.isEmpty()) { Part p = way.peek(); Iterator<Joint> it = next.get(p);
                if (it.hasNext()) { Joint j = it.next(); if (j == came.get(p)) continue; Part o = j.p == p ? j.q : j.p; if (seen.containsKey(o)) low.put(p, Math.min(low.get(p), seen.get(o))); else { came.put(o, j); seen.put(o, n); low.put(o, n++); next.put(o, web.get(o).iterator()); way.push(o); } }
                else { way.pop(); Joint j = came.get(p); if (j != null) { Part o = j.p == p ? j.q : j.p; low.put(o, Math.min(low.get(o), low.get(p))); if (low.get(p) > seen.get(o)) j.side = reach(j.p, web, j); } } } }
    }
    /** what is left of a body once some joints or parts are gone: as many bodies as there are loose pieces */
    void split(Body b, List<Part> parts, List<Joint> joints) {
        lines.remove(b); lift(b); List<Part> left = new ArrayList<>(parts); List<Body> made = new ArrayList<>();
        Map<Part, List<Joint>> web = web(joints); while (!left.isEmpty()) { Set<Part> in = reach(left.get(0), web, null); List<Part> ps = new ArrayList<>(); List<Joint> js = new ArrayList<>(); for (Part p : left) if (in.contains(p)) ps.add(p); for (Joint j : joints) if (in.contains(j.p)) js.add(j); left.removeIf(in::contains); made.add(build(ps, js, b.vx, b.vy, b.w, b.x, b.y, .25)); }
        for (Body p : made) { p.wet = b.wet; for (Body q : made) if (p != q) p.apart.put(q, clock + .3); p.apart.putAll(b.apart); for (Body o : lines) if (o.apart.containsKey(b)) o.apart.put(p, o.apart.get(b)); }
        for (Body o : lines) o.apart.remove(b);
        rest = 0;
    }
    void remove(Set<Part> gone) {
        for (Body b : new ArrayList<>(lines)) { List<Part> ps = new ArrayList<>(b.parts); if (!ps.removeAll(gone)) continue; List<Joint> js = new ArrayList<>(); for (Joint j : b.joints) if (!gone.contains(j.p) && !gone.contains(j.q)) js.add(j); split(b, ps, js); }
        wake();
    }
    /** Bean takes after the user: wild 0..1 is how violently the last line was drawn */
    void feel(double wild) { rage += (wild - rage) * (wild > rage ? .6 : .35); }
    void undo() { Part l = null; for (Body b : lines) for (Part p : b.parts) if (l == null || p.id > l.id) l = p; if (l == null) return; Set<Part> all = new HashSet<>(); for (Body b : lines) for (Part p : b.parts) if (p.id == l.id) all.add(p); remove(all); }
    void wake() { for (Body b : lines) b.still = 0; rest = 0; }

    // ---- time
    void run(double t) { if (!siege) rage *= Math.exp(-t / 30); bean.im = 1 / (350 * (1 + .8 * rage) * (1 + .12 * power)); long end = System.nanoTime() + 45000000L; // too much to do: rather slow motion than a page that does not answer
        for (int n = (int) Math.round(t / STEP); n > 0 && System.nanoTime() < end; n--) if (rest > 2 && walk == 0 && !hop && !stomp && !dig && !berserk && dry()) { rest += STEP; calm += STEP; } else step(); }
    boolean dry() { for (Body b : lines) if (b.bottom > WATER) return false; return true; }
    void step() {
        clock += STEP; List<Body> all = new ArrayList<>(lines); all.add(bean);
        for (Body b : all) { if (b != bean && b.asleep()) { b.vx = b.vy = b.w = 0; if (b.bottom > WATER && (b.wet += STEP) > 14) { b.still = 0; rest = 0; } continue; } /* soaked: it sinks */ b.ox = b.vx; b.oy = b.vy; b.ow = b.w; b.vy += G * STEP;
            if (b == bean) continue;
            int in = 0, k = b.wx.length; double tq = 0, lift = 1.7 * Math.max(0, Math.min(1, (18 - b.wet) / 4)); if (b.bottom > WATER) for (int i = 0; i < k; i++) if (b.wy[i] > WATER) { double up = Math.min(1, (b.wy[i] - WATER) / 12); in++; b.vy -= lift * G * STEP * up / k; tq -= (b.wx[i] - b.x) * lift * G * up / k; }
            if (in > 0) { b.wet += STEP; b.w += tq * STEP * b.ii / b.im; double d = 1 - 3 * STEP * in / k; b.vx *= d; b.vy *= d; b.w *= d; }
        }
        if (clock < ram) walk = clock > back ? dir * (siege ? (330 + 55 * power) : 560 + 340 * rage) : Double.isNaN(floor(bean.x - 62)) ? 0 : -110;
        spare.addAll(hits); hits.clear(); stands = false;
        for (Body b : lines) if (!b.asleep() && b.bottom > Math.min(ly, ry) - 10) for (int i = 0; i < b.wx.length; i++) if (!b.root[i] && b.wy[i] > Math.min(ly, ry) - R && (b.wx[i] < left + R || b.wx[i] > right - R)) ground(b, b.of[i], b.wx[i], b.wy[i], R, siege ? 1.6 : .75);
        for (Body b : lines) if (!b.asleep()) for (int i = 0; i < b.pins.length; i++) { int k = b.pins[i]; double x = b.wx[k], y = b.wy[k]; hit(b, null, b.of[k], null, 0, -1, x, y, 0, 0); Hit h = hits.get(hits.size() - 1); h.pin = true; h.bias = -(b.pinY[i] - y) * .15 / STEP; h.want = (b.pinX[i] - x) * .15 / STEP; }
        for (int i = 0; i < lines.size(); i++) for (int j = 0; j < lines.size(); j++) if (i != j && !(lines.get(i).asleep() && lines.get(j).asleep())) touch(lines.get(i), lines.get(j));
        ground(bean, null, bean.x, bean.y, ball, slick ? .12 : 1.7); if (clock > wish.ghost) for (Body b : lines) ball(b); if (wish.stone != null && clock > wish.ghost) ball(wish.stone); if (clock > wish.ghost && held != null && clock > through) ball(held);
        for (Hit h : hits) ready(h);
        if (air > 0) { air += STEP; if (stands && air > .2) air = 0; else bean.vx += (190 - bean.vx) * STEP * 7; } // it still pushes forward once it is over the edge
        if (hop) { hop = false; if (stands) { bean.vy = -640 * (1 + .3 * rage); bean.vx = 190 * (1 + .5 * rage); air = .01; for (Iterator<Hit> i = hits.iterator(); i.hasNext(); ) { Hit h = i.next(); if (h.a == bean) i.remove(); } } }
        if (leap != 0) { if (stands) { bean.vy = leap; bean.vx = side; for (Iterator<Hit> i = hits.iterator(); i.hasNext(); ) if (i.next().a == bean) i.remove(); } leap = 0; }
        if (stomp) { stomp = false; if (stands) { bean.vy = -420 * rage; for (Iterator<Hit> i = hits.iterator(); i.hasNext(); ) if (i.next().a == bean) i.remove(); } }
        for (int it = 0, much = hits.size() > 160 ? 7 : 12; it < much; it++) for (Hit h : hits) solve(h);
        List<Joint> snap = Collections.emptyList(); if (++beat % EACH == 0) { snap = strain(); bend(); } all = new ArrayList<>(lines); all.add(bean); double most = 0, moved = 0;
        for (Body b : all) { if (b != bean) { double v = Math.max(Math.hypot(b.vx, b.vy), Math.abs(b.w) * 150); b.still = b.asleep() ? b.still : v < 20 ? b.still + STEP : v < 70 ? b.still + STEP / 6 : 0; if (b.asleep()) continue; }
            double most1 = b == bean ? 1100 + 60 * Math.min(20, power) : 1100; b.vx = lim(b.vx, most1); b.vy = lim(b.vy, most1); b.w = lim(b.w, 14); b.x += b.vx * STEP; b.y += b.vy * STEP; b.a += b.w * STEP; b.follow(); most = Math.max(most, Math.max(Math.hypot(b.vx, b.vy), Math.abs(b.w) * 150)); if (b != bean && b.top < WATER - 150) moved = most; }
        calm = moved > 40 ? 0 : calm + STEP; stuck = walk != 0 && (bump || Math.abs(bean.vx) < 25) ? stuck + STEP : Math.max(0, stuck - STEP * 2); bump = false; // pushing something along is no way to get on
        if (berserk && bean.x > left - 40 && bean.x < left && bean.vx > 0 && bean.y + ball > ly - 450 && Double.isNaN(floor(left + 45, ly))) { bean.x = left - 40; bean.vx *= -.7; dir = -1; } // mad, not stupid: nothing leads over
        bean.x = Math.max(ball, Math.min(1264 - ball, bean.x)); rest = most > 25 ? 0 : rest + STEP;
        for (Joint j : snap) for (Body b : new ArrayList<>(lines)) if (b.joints.contains(j)) { double[] s = b.spot(j); broke.add(new double[]{s[0], s[1], j.ax.length}); List<Joint> js = new ArrayList<>(b.joints); js.remove(j); split(b, b.parts, js); wake(); }
        if (dig && stands && clock > dug + .75 - .5 * rage) { dug = clock; dig(); }
        if (siege) { mayhem(); Disaster.all(this); wish.step(); }
        if (struck) { struck = false; ram = back = 0; smash(); }
        for (Iterator<Body> i = lines.iterator(); i.hasNext(); ) { Body b = i.next(); /* crumbs vanish, or they jitter in the cracks for ever */ if (b.parts.size() == 1 && b.pins.length == 0 && b.parts.get(0).crumb && clock > b.born + 2.5 || b.top > 1720 || b.right < -200 || b.left > 1464) i.remove(); }
    }
    /** Bean goes through: a hole of its own size in whatever stands in front of it, loops and all. What it walks on stays. */
    void smash() {
        double hx = bean.x + (siege ? (walk < 0 ? -1 : 1) * ball * .95 : 45), hy = bean.y - 8, foot = bean.y + ball, wide = siege ? 40 + 9 * power : 82 + 40 * rage; Set<Body> under = new HashSet<>(); for (Hit h : hits) if (h.a == bean && h.b != null && h.ny < -.5) under.add(h.b); int cut = 0;
        if (held != null) through = clock + .8; if (siege) { cut = hole(hx, hy, wide, 1); if (cut > 0 || held != null || wish.stone != null) { bean.vx = (walk < 0 ? -1 : 1) * Math.min(170, -650 + 50 * power); whim = clock + Math.max(.1, .7 - .05 * power); temper = 1; far = bean.x; } return; }
        for (Body b : new ArrayList<>(lines)) {
            if (b.left > hx + wide || b.right < hx - wide || b.top > hy + wide || b.bottom < hy - wide) continue;
            int n = b.wx.length, lost = 0; boolean[] gone = new boolean[n];
            for (int i = 0; i < n; i++) { if (Math.hypot(b.wx[i] - hx, b.wy[i] - hy) > wide || b.wy[i] > foot - 8) continue; int j = b.ends[i] ? i - 1 : i; double dx = Math.abs(b.wx[j+1] - b.wx[j]), dy = Math.abs(b.wy[j+1] - b.wy[j]); if (b.wy[i] > bean.y + 15 && dy < dx) continue; gone[i] = true; lost++; }
            if (lost == 0) continue; cut += lost;
            for (Body o : carve(b, gone)) { if (under.contains(b) && o.left < bean.x + 20 && o.bottom > foot - 12) continue; double kick = 200000 * o.im; o.vx += Math.min(520, kick); o.vy -= Math.min(260, kick / 2); o.w += Math.min(4, kick / 100); } // it flies, except for the floor
        }
        if (cut > 0) { broke.add(new double[]{hx + 15, hy, cut, 1}); bean.vx = 170; temper = 0; far = bean.x; wake(); }
    }
    /** takes points out of a body; what is left of it are its pieces */
    List<Body> carve(Body b, boolean[] gone) {
            lift(b);
            List<Part> parts = new ArrayList<>(); Map<Part, Part[]> now = new HashMap<>(); Map<Part, int[]> at = new HashMap<>(); int k = 0; // in which piece every point is now, and where
            for (Part p : b.parts) { int len = p.px.length; boolean whole = true; for (int i = 0; i < len; i++) if (gone[k + i]) whole = false;
                if (whole) parts.add(p); else { Part[] to = new Part[len]; int[] w = new int[len]; for (int i = 0, from = 0; i <= len; i++) if (i == len || gone[k + i]) { if (i - from >= 6) { Part q = piece(p, from, i); parts.add(q); for (int z = from; z < i; z++) { to[z] = q; w[z] = z - from; } } from = i + 1; } now.put(p, to); at.put(p, w); }
                k += len; }
            Map<Part, Map<Part, List<double[]>>> tie = new LinkedHashMap<>(); // every crossing goes to the pieces that still have it
            for (Joint j : b.joints) { double c = Math.cos(j.p.A), s = Math.sin(j.p.A); Part[] tp = now.get(j.p), tq = now.get(j.q);
                for (int i = 0; i < j.ax.length; i++) { int a = j.ip[i], e = j.iq[i]; if (tp != null && tp[a] == null && a + 1 < tp.length) a++; if (tq != null && tq[e] == null && e + 1 < tq.length) e++; Part p = tp == null ? j.p : tp[a], q = tq == null ? j.q : tq[e]; if (p == null || q == null) continue;
                    tie.computeIfAbsent(p, z -> new LinkedHashMap<>()).computeIfAbsent(q, z -> new ArrayList<>()).add(new double[]{j.p.X + j.ax[i] * c - j.ay[i] * s, j.p.Y + j.ax[i] * s + j.ay[i] * c, tp == null ? a : at.get(j.p)[a], tq == null ? e : at.get(j.q)[e]}); } }
            List<Joint> js = new ArrayList<>(); for (Map.Entry<Part, Map<Part, List<double[]>>> e : tie.entrySet()) for (Map.Entry<Part, List<double[]>> f : e.getValue().entrySet()) { Joint j = new Joint(); Part p = j.p = e.getKey(); j.q = f.getKey(); int z = f.getValue().size(); j.ax = new double[z]; j.ay = new double[z]; j.ip = new int[z]; j.iq = new int[z]; double c = Math.cos(p.A), s = Math.sin(p.A); for (int i = 0; i < z; i++) { double x = f.getValue().get(i)[0] - p.X, y = f.getValue().get(i)[1] - p.Y; j.ip[i] = (int) f.getValue().get(i)[2]; j.iq[i] = (int) f.getValue().get(i)[3]; j.ax[i] = x * c + y * s; j.ay[i] = -x * s + y * c; } js.add(j); }
            Set<Body> old = new HashSet<>(lines); split(b, parts, js); List<Body> made = new ArrayList<>(); for (Body o : lines) if (!old.contains(o)) made.add(o); return made;
    }
    /** Does it snap in the middle? Cut each body in thought at some places, across and along: what must the cut carry to hold both halves together? */
    void bend() {
        List<Object[]> snap = new ArrayList<>(); Map<Body, List<double[]>> on = new HashMap<>();
        for (Hit h : hits) { double x = (h.jn * h.nx - h.jt * h.ny) / STEP, y = (h.jn * h.ny + h.jt * h.nx) / STEP; if (h.a != bean) on.computeIfAbsent(h.a, z -> new ArrayList<>()).add(new double[]{h.ax, h.ay, x, y}); if (h.b != null) on.computeIfAbsent(h.b, z -> new ArrayList<>()).add(new double[]{h.bx, h.by, -x, -y}); }
        for (Body b : lines) { if (b.asleep()) continue; if (b.bottom > WATER || clock < b.born) { b.load = 0; for (double[] l : b.bent) Arrays.fill(l, 0); continue; }
            double ax = (b.vx - b.ox) / STEP, ay = (b.vy - b.oy) / STEP - G, al = (b.w - b.ow) / STEP; int n = b.wx.length; List<double[]> f = on.getOrDefault(b, Collections.emptyList()); b.load = 0; int way = 0, at = 0;
            for (int d = 0; d < 2; d++) { double from = d == 0 ? b.left : b.top, size = (d == 0 ? b.right : b.bottom) - from, w = size / (CUTS + 1); if (size < 260) { Arrays.fill(b.bent[d], 0); continue; }
                double[][] s = new double[CUTS + 1][3]; double[] lo = new double[CUTS], hi = new double[CUTS]; int[] many = new int[CUTS]; Arrays.fill(lo, 1e9); Arrays.fill(hi, -1e9); int was = 0;
                for (int i = 0; i < n; i++) { double rx = b.wx[i] - b.x, ry = b.wy[i] - b.y, m = b.pm[i]; int k = (int) Math.min(CUTS, ((d == 0 ? b.wx[i] : b.wy[i]) - from) / w); double fx = m * (ax - al * ry), fy = m * (ay + al * rx); s[k][0] += fx; s[k][1] += fy; s[k][2] += rx * fy - ry * fx;
                    if (i > 0 && !b.ends[i-1]) for (int c = Math.min(k, was); c < Math.max(k, was); c++) { double o = d == 0 ? b.wy[i] : b.wx[i]; many[c]++; lo[c] = Math.min(lo[c], o); hi[c] = Math.max(hi[c], o); } was = k; }
                for (double[] h : f) { int k = (int) Math.max(0, Math.min(CUTS, ((d == 0 ? h[0] + b.x : h[1] + b.y) - from) / w)); s[k][0] -= h[2]; s[k][1] -= h[3]; s[k][2] -= h[0] * h[3] - h[1] * h[2]; }
                double fx = 0, fy = 0, t = 0;
                for (int c = 0; c < CUTS; c++) { fx += s[c][0]; fy += s[c][1]; t += s[c][2]; if (many[c] == 0 || many[c] > 14) { b.bent[d][c] = 0; continue; }
                    double p = from + (c + 1) * w, q = (lo[c] + hi[c]) / 2, jx = (d == 0 ? p : q) - b.x, jy = (d == 0 ? q : p) - b.y, holds = SNAP * Math.min(Math.max(6, .0025 / b.im), (1 + .5 * (many[c] - 1)) * (1 + (hi[c] - lo[c]) / 200)); // thicker is stronger, deeper too
                    double l = Math.min(5, Math.abs(t - (jx * fy - jy * fx)) / holds); b.bent[d][c] += (l - b.bent[d][c]) * EACH * STEP / .15; if (b.bent[d][c] > b.load) { b.load = b.bent[d][c]; way = d; at = c; b.sx = b.x + jx; b.sy = b.y + jy; } } }
            if (b.load > 1 && clock > snapped + .35 && snap.isEmpty() && lines.size() < 25) { snapped = clock; snap.add(new Object[]{b, way, at}); } } // one after the other, not everything to crumbs at once
        for (Object[] o : snap) { Body b = (Body) o[0]; int d = (Integer) o[1], n = b.wx.length, many = 0; double p = d == 0 ? b.sx : b.sy; boolean[] gone = new boolean[n]; if (!lines.contains(b)) continue;
            for (int i = 0; i + 1 < n; i++) if (!b.ends[i]) { double u = (d == 0 ? b.wx[i] : b.wy[i]) - p, v = (d == 0 ? b.wx[i+1] : b.wy[i+1]) - p; if (u * v <= 0) { gone[Math.abs(u) < Math.abs(v) ? i : i + 1] = true; many++; } }
            broke.add(new double[]{b.sx, b.sy, many, 2}); for (Body q : carve(b, gone)) q.born = clock + .8; wake(); }
    }
    Body held; double through; // the line under the pen right now: it stands still in the air, and holds her, until she storms through it
    void hold(float[] px, float[] py, int n) { held = fixed(px, py, n); }
    Body fixed(float[] px, float[] py, int n) {
        if (n < 3) return null; List<double[]> p = new ArrayList<>(); double lx = px[0], ly = py[0]; p.add(new double[]{lx, ly}); for (int i = 1; i < n; i++) if (Math.hypot(px[i] - lx, py[i] - ly) >= 14) p.add(new double[]{lx = px[i], ly = py[i]}); int k = p.size(); if (k < 2) return null;
        Body b = new Body(); Part all = new Part(); b.lx = new double[k]; b.ly = new double[k]; b.wx = new double[k]; b.wy = new double[k]; b.of = new Part[k]; b.ends = new boolean[k]; b.ends[k-1] = true; Arrays.fill(b.of, all); for (int i = 0; i < k; i++) { b.lx[i] = p.get(i)[0]; b.ly[i] = p.get(i)[1]; } b.place(); return b; // no weight given: nothing moves it
    }
    /** what comes with power: the ground shakes where she lands, she screams, and at last she is a god */
    void mayhem() {
        if (power >= QUAKES && stands && bean.oy > 420 && clock > quaked + .4) { quaked = clock; for (Body b : lines) { double d = Math.abs(b.x - bean.x); if (d < 520) { double k = (1 - d / 520) * (300 + 30 * power); b.vy -= k; b.vx += b.x > bean.x ? k * .5 : -k * .5; b.w += (dice.nextDouble() - .5) * 5; b.still = 0; } } rest = 0; }
        if (power >= SCREAMS && clock > shouted + Math.max(1, 5 - .25 * power)) { shouted = clock; for (Body b : lines) if (b.right > bean.x && b.left < bean.x + 650) { double k = 260 + 40 * power; b.vx += k; b.vy -= k * .4; b.still = 0; } hole(bean.x + ball * 1.6, bean.y - 10, ball * 1.5, 1); rest = 0; }
        if (!god() || clock < dazed) return;
        double p = power - GOD, to = ry - ball - 70 - 30 * Math.sin(clock * 3); bean.vx += ((clock < wish.charm ? lim((wish.heart - bean.x) * 4, 260) : 170 + 45 * p) - bean.vx) * STEP * 4; bean.vy += ((to - bean.y) * 5 - bean.vy) * STEP * 8 - G * STEP; // she does not need the ground any more
        if (clock > burnt + Math.max(.12, .5 - .04 * p)) { burnt = clock; through = clock + .3; hole(bean.x + 20, bean.y, aura(), 4); }
    }
    /** too much for the machine: what lies behind her goes first, then the oldest. Returns how many points there are */
    int crowd(int limit) { int n = 0; for (Body b : lines) n += b.wx.length;
        for (int how = 0; how < 2; how++) for (Iterator<Body> i = lines.iterator(); n > limit && i.hasNext() && lines.size() > 1; ) { Body b = i.next(); if (how == 1 || b.right < bean.x - ball - 60) { n -= b.wx.length; i.remove(); } }
        if (n > limit) { Set<Part> old = new HashSet<>(); List<Part> all = new ArrayList<>(); for (Body b : lines) all.addAll(b.parts); all.sort((p, q) -> p.id - q.id); for (Part p : all) { if (n <= limit * .9) break; old.add(p); n -= p.px.length; } remove(old); } // all in one lump: its oldest lines
        return n; }
    double aura() { return ball + 45 + 14 * (power - GOD); }
    /** how many points of line one blow of hers breaks: a thick wall holds longer, but every stage makes it nearly half as much again, for ever */
    int might() { return (int) Math.min(1e6, 4 * Math.pow(1.33, power)); }
    /** takes out what is within r, the nearest first, as far as her might goes */
    int hole(double hx, double hy, double r, int how) { return hole(hx, hy, r, how, might()); }
    int hole(double hx, double hy, double r, int how, int can) { List<double[]> near = new ArrayList<>(); List<Body> bs = new ArrayList<>(lines);
        for (int k = 0; k < bs.size(); k++) { Body b = bs.get(k); if (b.left > hx + r || b.right < hx - r || b.top > hy + r || b.bottom < hy - r) continue; for (int i = 0; i < b.wx.length; i++) { double d = (b.wx[i] - hx) * (b.wx[i] - hx) + (b.wy[i] - hy) * (b.wy[i] - hy); if (d < r * r) near.add(new double[]{(b.wx[i] - bean.x) * (b.wx[i] - bean.x) + (b.wy[i] - bean.y) * (b.wy[i] - bean.y), k, i}); } }
        if (near.isEmpty()) return 0; if (near.size() > can) { near.sort((p, q) -> Double.compare(p[0], q[0])); near = near.subList(0, can); }
        Map<Integer, boolean[]> gone = new HashMap<>(); for (double[] p : near) gone.computeIfAbsent((int) p[1], z -> new boolean[bs.get(z).wx.length])[(int) p[2]] = true;
        for (Map.Entry<Integer, boolean[]> e : gone.entrySet()) carve(bs.get(e.getKey()), e.getValue());
        broke.add(new double[]{hx, hy, near.size(), how}); wake(); return near.size(); }
    /** she digs: what is right under her feet goes */
    void dig() {
        double hx = bean.x, hy = bean.y + ball - 10; int cut = 0;
        for (Body b : new ArrayList<>(lines)) { if (b.left > hx + 78 || b.right < hx - 78 || b.top > hy + 78 || b.bottom < hy - 78) continue;
            boolean[] gone = new boolean[b.wx.length]; int lost = 0; for (int i = 0; i < gone.length; i++) if (Math.hypot(b.wx[i] - hx, b.wy[i] - hy) < 78) { gone[i] = true; lost++; }
            for (int i = 0; i + 1 < gone.length; i++) if (!b.ends[i] && !gone[i] && !gone[i+1]) { double[] c = near(b, i, hx, hy); if (Math.hypot(c[0] - hx, c[1] - hy) < 70) { gone[i] = true; lost++; } }
            if (lost > 0) { cut += lost; carve(b, gone); } }
        if (cut > 0) { broke.add(new double[]{hx, bean.y + ball, cut, 3}); wake(); }
    }
    static Part piece(Part p, int from, int to) {
        Part q = new Part(); int n = to - from; q.id = p.id; q.crumb = n < 14; if (p.hx != null) { q.hx = Arrays.copyOfRange(p.hx, from, to); q.hy = Arrays.copyOfRange(p.hy, from, to); } q.A = p.A; q.m = Math.max(30, p.m * n / p.px.length); q.px = new double[n]; q.py = new double[n]; double x = 0, y = 0; for (int i = from; i < to; i++) { x += p.px[i] / n; y += p.py[i] / n; }
        for (int i = 0; i < n; i++) { q.px[i] = p.px[from + i] - x; q.py[i] = p.py[from + i] - y; } double c = Math.cos(p.A), s = Math.sin(p.A); q.X = p.X + x * c - y * s; q.Y = p.Y + x * s + y * c; return q; // no art: it is drawn from its points
    }
    static double lim(double v, double m) { return Math.max(-m, Math.min(m, v)); }

    /** What does each joint carry? Whatever hangs on one side of it must be moved, and held up, through it. Returns those that give way. */
    List<Joint> strain() {
        List<Joint> snap = new ArrayList<>(); boolean any = false; for (Body b : lines) if (!b.asleep() && !b.joints.isEmpty()) { any = true; for (Part p : b.parts) p.fx = p.fy = p.t = 0; } if (!any) return snap;
        for (Hit h : hits) { double x = (h.jn * h.nx - h.jt * h.ny) / STEP, y = (h.jn * h.ny + h.jt * h.nx) / STEP;
            if (h.pa != null) { h.pa.fx += x; h.pa.fy += y; h.pa.t += h.ax * y - h.ay * x; } if (h.pb != null) { h.pb.fx -= x; h.pb.fy -= y; h.pb.t -= h.bx * y - h.by * x; } }
        for (Body b : lines) { if (b.asleep() || b.joints.isEmpty() || b.bottom > WATER) continue; double ax = (b.vx - b.ox) / STEP, ay = (b.vy - b.oy) / STEP - G, al = (b.w - b.ow) / STEP, c = Math.cos(b.a), s = Math.sin(b.a); Joint worst = null;
            for (Joint j : b.joints) { if (j.side == null) continue; double fx = 0, fy = 0, t = 0; // loops are stiff: only what hangs on a single joint can break off
                for (Part p : j.side) { double rx = p.cx * c - p.cy * s, ry = p.cx * s + p.cy * c; fx += p.m * (ax - al * ry) - p.fx; fy += p.m * (ay + al * rx) - p.fy; t += p.m * (rx * ay - ry * ax) + p.in * al - p.t; }
                double jx = j.bx * c - j.by * s, jy = j.bx * s + j.by * c; t -= jx * fy - jy * fx; double load = Math.min(5, Math.hypot(fx, fy) / j.pull + Math.abs(t) / j.bend); j.load += (load - j.load) * EACH * STEP / .15;
                if (j.load > 1 && clock > b.born && (worst == null || j.load > worst.load)) worst = j; }
            if (worst != null) snap.add(worst); }
        return snap;
    }

    // ---- touching
    void ground(Body b, Part part, double x, double y, double r, double mu) {
        if (siege) { if (y > ry - r && y < ry + 260) hit(b, null, part, null, 0, -1, x, ry, Math.min(r + y - ry, 12), mu); return; } // no gap here: only up
        for (int side = 0; side < 2; side++) {
            double edge = side == 0 ? left : right, top = side == 0 ? ly : ry, out = side == 0 ? x - edge : edge - x, over = top - y; // how far outside of the cliff, how far above it
            double sx = side == 0 ? 1 : -1;
            if (out >= r || over >= r) continue;
            if (out > 0 && over > 0) { double d = Math.hypot(out, over); if (d < r && d > 1e-6) hit(b, null, part, null, sx * out / d, -over / d, x - sx * out, y + over, r - d, mu); }
            else if (out < -90 && over < -90) { } // drawn deep inside the rock: it falls out of the world
            else if (over > out) hit(b, null, part, null, 0, -1, x, top, r - over, mu);
            else hit(b, null, part, null, sx, 0, edge, y, r - out, mu);
        }
    }
    void touch(Body a, Body b) { // the points of a against the wire b
        if (a.left > b.right + 12 || b.left > a.right + 12 || a.top > b.bottom + 12 || b.top > a.bottom + 12) return;
        Double free = a.apart.get(b); boolean tangled = free != null, still = false; // just broken off: they pass through each other until they have come free
        double co = Math.cos(b.a), si = Math.sin(b.a), l = b.left - 12, r = b.right + 12, t = b.top - 12, u = b.bottom + 12; double[] wx = b.wx, wy = b.wy; int[][] grid = b.grid; int gw = b.gw, found = 0; double lastX = 1e9, lastY = 0;
        for (int i = 0, n = a.wx.length; i < n; i++) {
            double x = a.wx[i], y = a.wy[i]; if (x < l || x > r || y < t || y > u) continue;
            double px = x - b.x, py = y - b.y, qx = px * co + py * si - b.gx, qy = py * co - px * si - b.gy; if (qx < 0 || qy < 0) continue; int gx = (int) (qx / CELL), k = (int) (qy / CELL) * gw + gx; if (gx >= gw || k >= grid.length) continue; int[] some = grid[k]; if (some == null) continue;
            double best = 4 * R * R, cx = 0, cy = 0; int on = -1;
            for (int j : some) { double ax = wx[j], ay = wy[j], dx = wx[j+1] - ax, dy = wy[j+1] - ay, s = ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy + 1e-9); s = s < 0 ? 0 : s > 1 ? 1 : s; double ex = ax + s * dx, ey = ay + s * dy, d = (x - ex) * (x - ex) + (y - ey) * (y - ey); if (d < best && d > 1e-12) { best = d; on = j; cx = ex; cy = ey; } }
            if (on < 0) continue; if (tangled) { still = true; break; }
            if (found > 24 && Math.abs(x - lastX) + Math.abs(y - lastY) < 40) continue; // two scribbles in each other touch in a hundred places: some of them will do
            double d = Math.sqrt(best), nx = (x - cx) / d, ny = (y - cy) / d; found++; lastX = x; lastY = y; hit(a, b, a.of[i], b.of[on], nx, ny, cx + nx * R, cy + ny * R, 2 * R - d, .75);
        }
        if (tangled && !still && clock > free) a.apart.remove(b);
    }
    void ball(Body b) { // Bean against the wire b: the deepest places that push in different directions
        double x = bean.x, y = bean.y, r = ball + R; if (b.left > x + r || b.right < x - r || b.top > y + r || b.bottom < y - r) return;
        List<double[]> in = new ArrayList<>();
        for (int j = 0; j + 1 < b.wx.length; j++) if (!b.ends[j] && Math.abs(b.wx[j] - x) < r + 20 && Math.abs(b.wy[j] - y) < r + 20) { double[] c = near(b, j, x, y); double d = Math.hypot(x - c[0], y - c[1]); if (d < r && d > 1e-6) in.add(new double[]{d, (x - c[0]) / d, (y - c[1]) / d, c[0], c[1], j}); }
        in.sort((p, q) -> Double.compare(p[0], q[0])); List<double[]> took = new ArrayList<>();
        for (double[] p : in) { boolean ok = took.size() < 4; for (double[] q : took) if (p[1] * q[1] + p[2] * q[2] > .85) ok = false; if (!ok) continue; took.add(p); hit(bean, b, null, b.of[(int) p[5]], p[1], p[2], p[3], p[4], r - p[0], slick ? .12 : 1.7); }
    }
    static double[] near(Body b, int j, double x, double y) {
        double ax = b.wx[j], ay = b.wy[j], dx = b.wx[j+1] - ax, dy = b.wy[j+1] - ay, t = Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / (dx * dx + dy * dy + 1e-9))); return new double[]{ax + t * dx, ay + t * dy};
    }
    void hit(Body a, Body b, Part pa, Part pb, double nx, double ny, double px, double py, double deep, double mu) {
        if (b != null) { if (a == bean) b.still = Math.min(b.still, .3); else if (Math.hypot(a.vx - b.vx, a.vy - b.vy) > 60) { if (a.asleep()) a.still = 0; if (b.asleep()) b.still = 0; } } // Bean, or something fast, wakes what it touches
        Hit h = spare.isEmpty() ? new Hit() : spare.remove(spare.size() - 1); h.jn = h.jt = h.want = h.bx = h.by = 0; h.pin = false; h.a = a; h.b = b; h.pa = pa; h.pb = pb; h.nx = nx; h.ny = ny; h.mu = mu; h.ax = px - a.x; h.ay = py - a.y; if (b != null) { h.bx = px - b.x; h.by = py - b.y; }
        h.bias = Math.min(260, Math.max(0, deep - .8) * .15 / STEP);
        if (a == bean) { if (ny < -.5) { stands = true; h.want = walk; } else { h.mu = .1; if (nx < -.3 && walk > 0 || siege && nx > .3 && walk < 0) { bump = true; if (b != null && clock > back && clock < ram) struck = true; } } }
        hits.add(h);
    }
    void ready(Hit h) {
        double ra = h.ax * h.ny - h.ay * h.nx, rb = h.bx * h.ny - h.by * h.nx, ta = h.ax * h.nx + h.ay * h.ny, tb = h.bx * h.nx + h.by * h.ny, am = h.a.asleep() ? 0 : h.a.im, ai = h.a.asleep() ? 0 : h.a.ii, bm = h.b == null || h.b.asleep() ? 0 : h.b.im, bi = h.b == null || h.b.asleep() ? 0 : h.b.ii;
        h.am = am; h.ai = ai; h.bm = bm; h.bi = bi; h.mn = 1 / (am + bm + ra * ra * ai + rb * rb * bi + 1e-12); h.mt = 1 / (am + bm + ta * ta * ai + tb * tb * bi + 1e-12);
    }
    void solve(Hit h) {
        double tx = -h.ny, ty = h.nx, vx = h.a.vx - h.a.w * h.ay, vy = h.a.vy + h.a.w * h.ax; if (h.b != null) { vx -= h.b.vx - h.b.w * h.by; vy -= h.b.vy + h.b.w * h.bx; }
        double j = h.jn - (vx * h.nx + vy * h.ny - h.bias) * h.mn, d; if (j < 0 && !h.pin) j = 0; d = j - h.jn; h.jn = j; push(h, d * h.nx, d * h.ny);
        vx = h.a.vx - h.a.w * h.ay; vy = h.a.vy + h.a.w * h.ax; if (h.b != null) { vx -= h.b.vx - h.b.w * h.by; vy -= h.b.vy + h.b.w * h.bx; }
        j = h.jt - (vx * tx + vy * ty - h.want) * h.mt; if (!h.pin) j = lim(j, h.mu * h.jn); d = j - h.jt; h.jt = j; push(h, d * tx, d * ty);
    }
    void push(Hit h, double x, double y) {
        h.a.vx += x * h.am; h.a.vy += y * h.am; h.a.w += (h.ax * y - h.ay * x) * h.ai;
        if (h.b != null) { h.b.vx -= x * h.bm; h.b.vy -= y * h.bm; h.b.w -= (h.bx * y - h.by * x) * h.bi; }
    }
    /** the highest thing to stand on at x, looking from a little above Bean's feet down to one step below; NaN: nothing there */
    double floor(double x) { return floor(x, bean.y + ball); }
    double floor(double x, double feet) { return floor(x, feet, feet + 75); }
    double floor(double x, double feet, double to) {
        double from = feet - 100, best = Double.NaN;
        if (x < left && ly > from && ly < to) best = ly; if (x > right && ry > from && ry < to) best = ry;
        for (Body b : lines) if (b.left <= x && b.right >= x) for (int j = 0; j + 1 < b.wx.length; j++) { double p = b.wx[j], q = b.wx[j+1]; if (b.ends[j] || p == q || (p - x) * (q - x) > 0) continue;
            double y = b.wy[j] + (b.wy[j+1] - b.wy[j]) * (x - p) / (q - p); if (y > from && y < to && !(y > best)) best = y; }
        return best;
    }
}
