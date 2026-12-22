package ink.canvas;
import java.nio.file.*;
import java.util.*;

/** Tries Kana on the PC. Input: lines "kana romaji x,y,..;x,y,.." (the models), and the same with handwriting samples. */
class KanaTest {
    static float[][] read(String s) { String[] a = s.split(";"); float[][] o = new float[a.length][]; for (int i = 0; i < a.length; i++) { String[] v = a[i].split(","); o[i] = new float[v.length]; for (int j = 0; j < v.length; j++) o[i][j] = Float.parseFloat(v[j]); } return o; }
    static float[][] shake(float[][] in, Random r, float amount) { // a different hand: slanted, stretched, every stroke a little off, wobbling
        double sl = r.nextGaussian() * .12 * amount, sx = 1 + r.nextGaussian() * .12 * amount, ro = r.nextGaussian() * .07 * amount; float[][] o = new float[in.length][];
        for (int i = 0; i < in.length; i++) { double dx = r.nextGaussian() * 4 * amount, dy = r.nextGaussian() * 4 * amount, k = 1 + r.nextGaussian() * .08 * amount, wx = 0, wy = 0; float[] s = in[i]; o[i] = new float[s.length];
            for (int j = 0; j < s.length; j += 2) { wx = wx * .9 + r.nextGaussian() * .5 * amount; wy = wy * .9 + r.nextGaussian() * .5 * amount; double x = (s[j] - 54) * k, y = (s[j+1] - 54) * k; x = x * sx + y * sl; double X = x - y * ro + dx + wx, Y = y + x * ro + dy + wy; o[i][j] = (float) X; o[i][j+1] = (float) Y; } }
        return o;
    }
    static float[] back(float[] s) { float[] o = new float[s.length]; for (int i = 0; i < s.length; i += 2) { o[i] = s[s.length-2-i]; o[i+1] = s[s.length-1-i]; } return o; }
    static String say(Kana.Verdict v) { return (v.right() ? "RIGHT" : v.shape ? "shape ok" : "NOT IT") + String.format(" off %.3f", v.off) + (v.looksLike != null ? " looks like " + v.looksLike : "") + (v.strokes != v.wanted ? " strokes " + v.strokes + "/" + v.wanted : "") + (v.order != null ? " order " + Arrays.toString(v.order) : "") + (v.reversed.isEmpty() ? "" : " reversed " + v.reversed) + (v.worst >= 0 ? " worst stroke " + (v.worst + 1) : "") + (v.bad.isEmpty() ? "" : " marked " + v.bad) + (v.partly.isEmpty() ? "" : " missing part " + v.partly); }
    public static void main(String[] a) throws Exception {
        List<Kana> all = new ArrayList<>(); for (String l : Files.readAllLines(Paths.get(a[0]))) { String[] p = l.split(" "); Kana n = new Kana(p[0], p[1], read(p[2])); if (!all.isEmpty() && all.get(all.size() - 1).kana.equals(p[0])) all.get(all.size() - 1).also.add(n); else all.add(n); }
        System.out.println("-- handwriting samples"); for (String l : Files.readAllLines(Paths.get(a[1]))) { String[] p = l.split(" "); for (Kana k : all) if (k.kana.equals(p[0])) System.out.println(p[0] + " " + say(k.judge(read(p[2]), all)));
            String also = ""; for (Kana k : all) if (!k.kana.equals(p[0]) && k.judge(read(p[2]), all).shape) also += k.kana; if (!also.isEmpty()) System.out.println("    also accepted as " + also); }
        for (float amount : new float[]{ .6f, 1f, 1.4f }) {
            Random r = new Random(7); int n = 0, ok = 0, orderSeen = 0, orders = 0, revSeen = 0, revs = 0, wrongTaken = 0, wrongs = 0, orderFalse = 0; Map<String,Integer> bad = new TreeMap<>(), taken = new TreeMap<>(), missed = new TreeMap<>();
            for (Kana k : all) for (int t = 0; t < 12; t++) {
                float[][] u = shake(k.raw, r, amount); Kana.Verdict v = k.judge(u, all); n++; if (v.right()) ok++; else { bad.merge(k.kana, 1, Integer::sum); if (v.shape) orderFalse++; }
                if (u.length > 1) { orders++; int i = r.nextInt(u.length - 1); float[][] w = u.clone(); w[i] = u[i+1]; w[i+1] = u[i]; v = k.judge(w, all); if (v.shape && v.order != null) orderSeen++; else if (v.shape) missed.merge(k.kana + (i+1), 1, Integer::sum); }
                { revs++; int i = r.nextInt(u.length); float[][] w = u.clone(); w[i] = back(u[i]); v = k.judge(w, all); if (v.shape && v.reversed.contains(i)) revSeen++; }
                Kana o = all.get(r.nextInt(all.size())); if (o != k) { wrongs++; if (o.judge(u, all).shape) { wrongTaken++; taken.merge(k.kana + ">" + o.kana, 1, Integer::sum); } }
            }
            System.out.printf("-- amount %.1f: right %d/%d (order or direction doubted %d) not right: %s%n   swapped seen %d/%d, not seen: %s%n   reversed seen %d/%d   another kana accepted %d/%d %s%n", amount, ok, n, orderFalse, bad, orderSeen, orders, missed, revSeen, revs, wrongTaken, wrongs, taken);
        }
        { Random r = new Random(3); Map<String,Integer> x = new TreeMap<>(); int n = 0; for (Kana k : all) if (k.raw.length > 1) for (int t = 0; t < 400; t++) { float[][] u = shake(k.raw, r, 1.2f); n++; if (Kana.crossed(new float[][]{ u[0], u[1] })) x.merge(k.kana, 1, Integer::sum); }
          int seen = 0; for (int t = 0; t < 400; t++) if (Kana.crossed(shake(new float[][]{ { 20, 20, 50, 52, 85, 90 }, { 85, 18, 52, 50, 18, 88 } }, r, 1.2f))) seen++; System.out.println("-- x: seen " + seen + "/400; taken for an x after two strokes, of 400 each: " + x);
          if (a.length > 2) for (String l : Files.readAllLines(Paths.get(a[2]))) if (l.length() > 5) System.out.println("   sample x: " + Kana.crossed(read(l.split(" ")[2]))); }
        { Random r = new Random(5); Map<String,Integer> x = new TreeMap<>(); for (Kana k : all) for (int n = 1; n < k.raw.length; n++) for (int t = 0; t < 40; t++) if (k.judge(Arrays.copyOf(shake(k.raw, r, 1f), n), all).right()) x.merge(k.kana + n, 1, Integer::sum);
          System.out.println("-- unfinished but taken as right, of 40 each: " + x);
          for (String l : Files.readAllLines(Paths.get(a[1]))) { String[] p = l.split(" "); for (Kana k : all) if (k.kana.equals(p[0])) { float[][] u = read(p[2]); for (int n = 1; n < u.length; n++) if (k.judge(Arrays.copyOf(u, n), all).right()) System.out.println("   the user's " + p[0] + " after " + n + " of " + u.length); } }
          int ok = 0, rev = 0; for (Kana k : all) if ("きさ".contains(k.kana)) for (int t = 0; t < 100; t++) { float[][] u = shake(k.also.get(0).raw, r, 1f); if (k.judge(u, all).right()) ok++; u[0] = back(u[0]); if (!k.judge(u, all).reversed.isEmpty()) rev++; }
          System.out.println("-- joined ki and sa: right " + ok + "/200, a reversed stroke seen " + rev + "/200"); }
        { Random r = new Random(9); Map<String,Integer> cutSeen = new TreeMap<>(), falsely = new TreeMap<>(); String loops = ""; for (Kana k : all) for (int i = 0; i < k.model.length; i++) if (Math.abs(Kana.turn(k.model[i])) > Kana.LOOP) { loops += k.kana + (i + 1) + String.format(":%.0f ", Kana.turn(k.model[i]));
            for (int t = 0; t < 60; t++) { float[][] u = shake(k.raw, r, 1f); Kana.Verdict v = k.judge(u, all); if (!v.partly.isEmpty()) falsely.merge(k.kana, 1, Integer::sum);
                for (int side = 0; side < 2; side++) { float[] s = u[i]; int c = (int) (s.length / 2 * .35) * 2; float[][] w = u.clone(); w[i] = side == 0 ? Arrays.copyOfRange(s, c, s.length) : Arrays.copyOf(s, s.length - c); if (!k.judge(w, all).right()) cutSeen.merge(k.kana + (side == 0 ? "start" : "end"), 1, Integer::sum); } } }
          System.out.println("-- loops: " + loops + "\n   good but called open, of 60: " + falsely + "\n   loops cut by a third and refused, of 60: " + cutSeen); }
        System.out.println("-- pairs often confused"); for (String p : "るろ ねれ ねわ れわ はほ きさ さち ぬめ しつ いり こに たに まも".split(" ").length > 0 ? "るろ ねれ ねわ れわ はほ きさ さち ぬめ しつ いり こに けは まも うつ らう くへ".split(" ") : new String[0]) { Kana x = null, y = null; for (Kana k : all) { if (p.startsWith(k.kana)) x = k; if (p.endsWith(k.kana)) y = k; } System.out.println(p + ": " + say(y.judge(x.raw, all)) + "  |  " + say(x.judge(y.raw, all))); }
    }
}
