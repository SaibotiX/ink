package ink.canvas;
import android.graphics.*;
import org.json.*;

/** One pen stroke: position, pressure, tilt and per-point timing. */
class Stroke {
    int id, page; long t; int n; boolean dead;
    float[] x = new float[64], y = new float[64], p = new float[64]; int[] dt = new int[64], tx = new int[64], ty = new int[64];
    final RectF box = new RectF();

    void add(float px, float py, float pr, long time, int tiltX, int tiltY) {
        if (n == 0) { t = time; box.set(px, py, px, py); }
        if (n == x.length) {
            int m = n * 2;
            x = java.util.Arrays.copyOf(x, m); y = java.util.Arrays.copyOf(y, m); p = java.util.Arrays.copyOf(p, m);
            dt = java.util.Arrays.copyOf(dt, m); tx = java.util.Arrays.copyOf(tx, m); ty = java.util.Arrays.copyOf(ty, m);
        }
        x[n] = px; y[n] = py; p[n] = pr; dt[n] = (int) (time - t); tx[n] = tiltX; ty[n] = tiltY; n++;
        box.union(px, py);
    }
    Path path() {
        Path q = new Path(); if (n == 0) return q;
        q.moveTo(x[0], y[0]);
        if (n == 1) q.lineTo(x[0] + .1f, y[0]);
        for (int i = 1; i < n; i++) q.quadTo(x[i-1], y[i-1], (x[i-1] + x[i]) / 2, (y[i-1] + y[i]) / 2);
        q.lineTo(x[n-1], y[n-1]);
        return q;
    }
    boolean hit(float px, float py, float r) {
        if (px < box.left - r || px > box.right + r || py < box.top - r || py > box.bottom + r) return false;
        if (n == 1) return Math.hypot(px - x[0], py - y[0]) < r;
        for (int i = 1; i < n; i++) {
            float ax = x[i-1], ay = y[i-1], dx = x[i] - ax, dy = y[i] - ay, l = dx*dx + dy*dy;
            float k = l == 0 ? 0 : Math.max(0, Math.min(1, ((px-ax)*dx + (py-ay)*dy) / l));
            if (Math.hypot(px - ax - k*dx, py - ay - k*dy) < r) return true;
        }
        return false;
    }
    JSONObject json() throws JSONException {
        JSONArray a = new JSONArray();
        for (int i = 0; i < n; i++) { a.put(Math.round(x[i]*10)/10.0); a.put(Math.round(y[i]*10)/10.0); a.put(Math.round(p[i])); a.put(dt[i]); a.put(tx[i]); a.put(ty[i]); }
        return new JSONObject().put("e", "stroke").put("id", id).put("page", page).put("t", t).put("pts", a);
    }
    static Stroke from(JSONObject o) throws JSONException {
        Stroke s = new Stroke(); JSONArray a = o.getJSONArray("pts"); long t = o.getLong("t");
        for (int i = 0; i + 5 < a.length(); i += 6)
            s.add((float) a.getDouble(i), (float) a.getDouble(i+1), (float) a.getDouble(i+2), t + a.getInt(i+3), a.getInt(i+4), a.getInt(i+5));
        s.t = t; s.id = o.getInt("id"); s.page = o.getInt("page"); return s;
    }
}
