package ink.canvas;
import java.util.*;

/** What happens to the field in mayhem, wherever it likes: to the lines, to Bean, to both or to nobody (no powers for anyone, just disasters). The later, the bigger and the more. Plain Java, like World. */
class Disaster {
    static final int RAIN = 0, STORM = 1, BOLT = 2, QUAKE = 3, WAVE = 4, LAVA = 5, METEOR = 6, UFO = 7, GERMS = 8, HOLE = 9;
    static final String[] NAME = { "rain", "storm", "lightning", "earthquake", "tsunami", "volcano", "meteor", "aliens", "bacteria", "black hole" };
    static final double[] WARN = { .6, .6, .9, .7, .9, 1, 1.4, .8, .5, .8 }, LAST = { 5, 4, .5, 2.6, 9, 4, .9, 5, 8, 3.6 };
    final int kind; int dir, left; double x, y, size, born, last, next, gone, reach; boolean her, lines, struck; final List<double[]> bits = new ArrayList<>(); // left: strikes to come; gone, reach: how far the wave is, and gets; bits: strikes, lava, germs

    Disaster(World w, int kind, double x) {
        this.kind = kind; this.x = x; born = w.clock; dir = w.dice.nextBoolean() ? 1 : -1; size = Math.min(3.2, (.8 + .4 * w.dice.nextDouble()) * (1 + .1 * w.power)); last = LAST[kind]; y = w.ry;
        if (kind == BOLT) { left = 1 + (int) Math.min(12, w.power / 2); last += left * .28; } if (kind == WAVE) { this.x = dir > 0 ? -60 : 1324; reach = (450 + 550 * w.dice.nextDouble()) * size; } if (kind == UFO) y = 430; if (kind == HOLE) y = w.ry - 170 - w.dice.nextInt(260);
    }
    double age(World w) { return w.clock - born - WARN[kind]; }
    double high() { double q = gone / reach; return Math.min(480, 170 * size) * (1 - q * q * q); } // of the wave

    static void all(World w) {
        w.slick = false; if (w.clock > w.nextDoom && w.dooms.size() < 1 + Math.min(4, (int) (w.power / 3))) {
            if (w.deck.isEmpty()) { for (int i = 0; i < NAME.length; i++) w.deck.add(i); Collections.shuffle(w.deck, w.dice); } int kind = w.deck.remove(0), n = kind == METEOR && w.power > 6 ? 1 + (int) Math.min(5, (w.power - 5) / 2) : 1; // in the end it rains meteors
            for (int i = 0; i < n; i++) { Disaster d = new Disaster(w, kind, 60 + w.dice.nextInt(1140)); d.born += i * .35; if (i > 0) d.size *= .6; w.dooms.add(d); }
            w.nextDoom = w.clock + Math.max(1, 5 - .35 * w.power) * (.6 + .8 * w.dice.nextDouble()); }
        for (Iterator<Disaster> i = w.dooms.iterator(); i.hasNext(); ) { Disaster d = i.next(); double age = d.age(w); if (age < 0) continue; w.rest = 0; d.act(w); if (age > d.last || d.kind == WAVE && d.gone > d.reach) { i.remove(); w.over.add(d); } }
        if (w.clock < w.sick) { w.bean.vx *= 1 - 3 * World.STEP; if (w.stands && w.dice.nextInt(50) == 0) w.bean.vy = -260; } // it itches
    }
    /** she is thrown, and does not know for a moment where the music is */
    void hurl(World w, double vx, double vy, double daze) { w.bean.vx = vx; w.bean.vy = vy; w.dazed = Math.max(w.dazed, w.clock + daze); w.ram = w.back = 0; w.leap = 0; her = true; }

    void act(World w) {
        World.Body b = w.bean; Random r = w.dice; double dx = b.x - x, t = World.STEP, t4 = 4 * t; boolean tick = w.beat % 4 == 0; List<double[]> fire = new ArrayList<>(); int side = dx < 0 ? -1 : 1;
        if (kind == RAIN) { double wide = 120 * size; if (Math.abs(dx) < wide) { w.slick = true; her = true; }
            if (w.clock > next) { next = w.clock + .3; for (int i = 0; i < 2 + size * 2; i++) { double px = x + (r.nextDouble() * 2 - 1) * wide, py = w.top(px); if (py < w.ry - 5) fire.add(new double[]{px, py + 6, 15}); } lines |= w.burn(fire) > 0; } } // the ink runs
        else if (kind == STORM) { double wide = 250 * size; if (Math.abs(dx) < wide) { b.vx += (dir * (330 + 110 * size) - b.vx) * t * 6; b.vy -= World.G * t * .5; w.ram = w.back = 0; her = true; } if (tick) lines |= w.press(x, wide, -1e9, dir * 260 * size, Double.NaN, t4 * 3); }
        else if (kind == BOLT) { if (left > 0 && w.clock > next) { next = w.clock + .28; left--; double px = bits.isEmpty() ? x : x + (r.nextDouble() * 2 - 1) * 200 * size, py = w.top(px); boolean hit = Math.abs(b.x - px) < b(w) + 14; if (hit) py = Math.min(py, b.y - b(w)); px = Math.max(20, Math.min(1244, px)); bits.add(new double[]{px, py, w.clock});
                fire.add(new double[]{px, py + 100 * size, 13 + 5 * size, 100 * size}); fire.add(new double[]{px, py, 40 * size}); int cut = w.burn(fire); if (cut > 0) { lines = true; w.broke.add(new double[]{px, py, cut, 4}); } if (hit) hurl(w, (b.x < px ? -1 : 1) * 280 * size, -380, 1.2); } }
        else if (kind == QUAKE) { double wide = 270 * size; if (w.clock > next) { next = w.clock + .22; for (World.Body o : w.lines) { double d = Math.abs(o.x - x); if (d > wide) continue; double k = 1 - d / wide; o.vy -= 210 * size * k * r.nextDouble(); o.vx += (r.nextDouble() - .5) * 200 * size * k; o.w += (r.nextDouble() - .5) * 3 * size * k; o.still = 0; lines = true; }
                double[] s = w.some(x + (r.nextDouble() * 2 - 1) * wide * .8, w.ry - r.nextInt(350), 60); if (s != null) w.burn(s[0], s[1], 20 * size);
                if (Math.abs(dx) < wide && b.y + b(w) > w.ry - 260) hurl(w, b.vx * .4 + (r.nextDouble() - .5) * 420 * size, w.stands ? -140 - 110 * size * r.nextDouble() : b.vy, 0); } }
        else if (kind == WAVE) { double v = 400 + 50 * size, h, long1 = 130 * size; gone += v * t; x += dir * v * t; h = high(); double mid = x - dir * long1; if (Math.abs(b.x - mid) < long1 + 20 && b.y + b(w) > w.ry - h) { b.vx += (dir * v - b.vx) * t * 9; b.vy -= World.G * t * 1.25; w.ram = w.back = 0; her = true; } if (tick) lines |= w.press(mid, long1, w.ry - h, dir * v, -60, t4 * 6); }
        else if (kind == LAVA) { if (!struck) { struck = true; lines |= w.burn(x, w.ry - 20, 45 * size) > 0; if (Math.abs(dx) < 80 && b.y > w.ry - 300) hurl(w, side * 200, -950, .6); }
            if (w.clock > next && w.clock < born + WARN[LAVA] + last - .8) { next = w.clock + .16 / size; bits.add(new double[]{x, w.ry - 60 * size, (r.nextDouble() * 2 - 1) * (300 + 60 * size), -650 - r.nextDouble() * (350 + 120 * size)}); }
            for (Iterator<double[]> i = bits.iterator(); i.hasNext(); ) { double[] p = i.next(); p[3] += World.G * t; p[0] += p[2] * t; p[1] += p[3] * t; if (p[1] > w.ry) { i.remove(); continue; }
                if (Math.hypot(b.x - p[0], b.y - p[1]) < b(w) + 12) { hurl(w, Math.signum(p[2]) * 420, -260, .3); i.remove(); } else if (w.beat % 8 == 0 && w.some(p[0], p[1], 14) != null) { fire.add(new double[]{p[0], p[1], 24 * size}); i.remove(); } } lines |= w.burn(fire) > 0; }
        else if (kind == METEOR) { if (struck) return; struck = true; double wide = Math.min(300, 95 * size); y = Math.min(w.ry - 10, w.top(x) + wide * .5); int cut = w.burn(x, y, wide); lines = cut > 0; w.broke.add(new double[]{x, y, cut, 1});
            for (World.Body o : w.lines) { double d = Math.hypot(o.x - x, o.y - y) / (3 * wide); if (d > 1) continue; o.vx += (o.x < x ? -1 : 1) * 480 * size * (1 - d); o.vy -= 300 * size * (1 - d); o.w += (r.nextDouble() - .5) * 8; o.still = 0; lines = true; }
            double d = Math.hypot(dx, b.y - y) / (2.6 * wide); if (d < 1) hurl(w, side * (250 + 900 * (1 - d)), -300 - 400 * (1 - d), 1); }
        else if (kind == UFO) { double wide = 75 * size; x += dir * (45 + 10 * w.power) * t; if (x < 90 && dir < 0 || x > 1170 && dir > 0) dir = -dir; if (Math.abs(dx) < wide && b.y > y) { b.vy += ((b.y > y + 210 ? -260 : 0) - b.vy) * t * 9 - World.G * t; b.vx += ((x - b.x) * 4 + dir * 45 - b.vx) * t * 6; w.ram = w.back = 0; her = true; } if (tick) lines |= w.press(x, wide, y + 90, dir * (45 + 10 * w.power), -230, t4 * 7); }
        else if (kind == GERMS) { if (bits.isEmpty()) { double[] s = w.some(x, w.ry - 200, 260); bits.add(s != null ? s : new double[]{x, w.ry - 14}); }
            if (w.clock > next) { next = w.clock + .35; for (int i = 0; i < 1 + size; i++) { double[] g = bits.get(r.nextInt(bits.size())), s = w.some(g[0], g[1], 100); if (s == null) { g[0] = Math.max(20, Math.min(1244, g[0] + r.nextInt(121) - 60)); g[1] = w.ry - 14; } else if (bits.size() < 5 + 7 * size) bits.add(s); else { g[0] = s[0]; g[1] = s[1]; } if (s != null) fire.add(new double[]{g[0], g[1], 13 + 4 * size}); } lines |= w.burn(fire) > 0; } // they eat
            for (double[] g : bits) if (Math.hypot(b.x - g[0], b.y - g[1]) < b(w) + 8) { w.sick = w.clock + 3; her = true; } }
        else if (kind == HOLE) { double wide = 330 * size, d = Math.hypot(dx, b.y - y); if (d < wide) { double k = (1 - d / wide) * 3200 * t + 500 * t; b.vx -= dx / (d + 1) * k; b.vy -= (b.y - y) / (d + 1) * k + World.G * t * .6; w.ram = w.back = 0; her = true; if (d < 55 && !struck) { struck = true; b.x = 80 + r.nextInt(820); b.y = 260; hurl(w, 0, 0, .8); b.place(); w.far = b.x; } } // swallowed, and spat out somewhere
            if (tick) for (World.Body o : w.lines) { double ox = o.x - x, oy = o.y - y, q = Math.hypot(ox, oy); if (q > wide * 1.2) continue; double k = 2600 * size * t4 * (1 - q / (wide * 1.2)); o.vx -= ox / (q + 1) * k; o.vy -= oy / (q + 1) * k + World.G * t4 * .5; o.still = 0; lines = true; }
            if (w.clock > next) { next = w.clock + .2; lines |= w.burn(x, y, 42 * size) > 0; } }
    }
    static double b(World w) { return w.ball; }
}
