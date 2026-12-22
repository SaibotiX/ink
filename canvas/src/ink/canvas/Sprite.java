package ink.canvas;
import android.graphics.*;
import org.json.*;

/** A drawing made of pen strokes, placed by its centre. */
class Sprite {
    final Path[] paths; final RectF box = new RectF(); final float w, h;
    private final Matrix m = new Matrix(); private final Path q = new Path();
    Sprite(JSONArray ss) throws JSONException {
        paths = new Path[ss.length()]; boolean first = true;
        for (int i = 0; i < paths.length; i++) {
            Stroke s = new Stroke(); JSONArray a = ss.getJSONArray(i);
            for (int j = 0; j + 1 < a.length(); j += 2) s.add(a.getInt(j), a.getInt(j+1), 0, 0, 0, 0);
            paths[i] = s.path(); if (first) box.set(s.box); else { box.union(s.box.left, s.box.top); box.union(s.box.right, s.box.bottom); } first = false;
        }
        w = box.width(); h = box.height();
    }
    void draw(Canvas c, float cx, float cy, float sx, float sy, float rot, Paint p) { draw(c, cx, cy, sx, sy, rot, p, -1, 1); }
    /** part: index of one stroke to stretch vertically around its own middle (Samuel's mouth) */
    void draw(Canvas c, float cx, float cy, float sx, float sy, float rot, Paint p, int part, float stretch) {
        for (int i = 0; i < paths.length; i++) {
            m.reset();
            if (i == part) { RectF b = new RectF(); paths[i].computeBounds(b, true); m.postScale(1, stretch, b.centerX(), b.centerY()); }
            m.postTranslate(-box.centerX(), -box.centerY()); m.postScale(sx, sy); m.postRotate(rot); m.postTranslate(cx, cy);
            paths[i].transform(m, q); c.drawPath(q, p);
        }
    }
}
