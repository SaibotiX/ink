package ink.canvas;
import android.graphics.*;
import android.text.*;
import android.util.Log;
import android.view.*;
import java.io.IOException;
import java.util.*;
import org.json.*;

/** What is on the page, and what fingers do: they never draw. */
class Paper extends View {
    static final int BOX = 120; // the button's corner (top right, away from the palm), kept free of the fast pen layer
    static final String SEND = "send this page", BLANK = "blank page", SIDE = "claude: "; // SIDE: who the pages are for
    final Main m; Bitmap bmp; Canvas c; List<String> menu;
    final Paint ink = line(Color.BLACK, 3), mark = new Paint(Paint.ANTI_ALIAS_FLAG);
    float dx, dy, tapX, tapY, penX, penY; boolean above, moved; final float[] sx = new float[32], sy = new float[32]; /* where each finger came down */ long downAt, tapAt; int fingers;

    Paper(Main m) { super(m); this.m = m; mark.setTypeface(Typeface.create("casual", Typeface.BOLD)); mark.setTextAlign(Paint.Align.CENTER); }
    static Paint line(int color, float w) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(w); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setColor(color); return p; }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); c = new Canvas(bmp); redraw(); m.pen.open(w, h); }
    boolean onButton(float x, float y) { return m.canHand() && x > getWidth() - BOX && y < BOX; }
    void ink(Stroke s) { if (c != null) { c.drawPath(s.path(), ink); invalidate(); } }
    void redraw() {
        if (c == null || m.thing != null) return;
        c.drawColor(Color.WHITE); m.hintShown = false; boolean blank = m.blank();
        for (JSONObject n : m.notes) if (n.optInt("page", 0) == m.page) {
            if (n.optBoolean("hint")) { if (!blank) continue; m.hintShown = true; }
            note(c, n);
        }
        for (Stroke s : m.strokes) if (!s.dead && s.page == m.page) c.drawPath(s.path(), ink);
        invalidate();
    }
    /** what did not come from the pen: from the other side, or from another program */
    static void note(Canvas c, JSONObject n) {
        Paint other = line(0xFF606060, (float) n.optDouble("w", 3)); JSONArray ss = n.optJSONArray("strokes");
        if (ss != null) for (int i = 0; i < ss.length(); i++) { JSONArray a = ss.optJSONArray(i); Stroke s = new Stroke();
            for (int j = 0; j + 1 < a.length(); j += 2) s.add((float) a.optDouble(j), (float) a.optDouble(j+1), 0, 0, 0, 0);
            c.drawPath(s.path(), other); }
        if (!n.has("text")) return;
        TextPaint words = new TextPaint(Paint.ANTI_ALIAS_FLAG); words.setColor(0xFF404040); words.setTypeface(Typeface.create("casual", Typeface.NORMAL));
        String t = n.optString("text"); float x = (float) n.optDouble("x", 90); words.setTextSize((float) n.optDouble("size", 40));
        StaticLayout l = StaticLayout.Builder.obtain(t, 0, t.length(), words, n.optInt("wrap", (int) (c.getWidth() - x - 40))).setLineSpacing(0, 1.15f).build();
        c.save(); c.translate(x, (float) n.optDouble("y", 90)); l.draw(c); c.restore();
    }
    @Override protected void onDraw(Canvas k) {
        if (bmp == null) return; k.drawBitmap(bmp, 0, 0, null);
        if (m.pen != null && m.pen.soft != null) k.drawPath(m.pen.soft.path(), ink);
        if (menu != null) { menu(k); return; }
        if (m.canHand()) { // an arrow going up, out of the page
            float x = getWidth() - BOX / 2f, y = BOX / 2f; k.drawCircle(x, y, 40, ink);
            k.drawLine(x, y + 20, x, y - 20, ink); k.drawLine(x - 14, y - 6, x, y - 20, ink); k.drawLine(x + 14, y - 6, x, y - 20, ink);
        }
        if (m.thing == null && (m.waiting && m.blank() || m.trouble != null)) { String w = m.waits();
            if (w == null) for (int i = -1; i <= 1; i++) k.drawCircle(getWidth() / 2f + i * 34, getHeight() / 2f, 6, mark);
            else if (m.trouble == null) { mark.setTextSize(40); k.drawText(w, getWidth() / 2f, getHeight() / 2f, mark); }
            else try { note(k, new JSONObject().put("text", w).put("size", 34).put("y", m.blank() && m.notes.isEmpty() ? getHeight() / 2 - 60 : getHeight() - 130)); } catch (JSONException e) { throw new RuntimeException(e); }
        }
    }

    // ---- the list: double tap
    static final int ROW = 120, WIDE = 640;
    RectF frame() { float w = getWidth() / 2f, h = getHeight() / 2f, t = menu.size() * ROW / 2f + 30; return new RectF(w - WIDE / 2f, h - t, w + WIDE / 2f, h + t); }
    void menu(Canvas k) {
        RectF r = frame(); Paint p = new Paint(); p.setColor(Color.WHITE); k.drawRect(r, p); k.drawRoundRect(r, 24, 24, ink);
        mark.setTextSize(52); for (int i = 0; i < menu.size(); i++) k.drawText(menu.get(i), r.centerX(), r.top + 30 + i * ROW + 78, mark);
    }
    void ask() {
        menu = new ArrayList<>(Things.ALL.keySet()); menu.add(SIDE + m.who); if (m.thing != null || !m.blank() || !m.notes.isEmpty()) { menu.add(SEND); menu.add(BLANK); }
        m.pen.pause(); m.mode(com.onyx.android.sdk.api.device.epd.UpdateMode.GU); invalidate();
    }
    void choose(float x, float y) {
        RectF r = frame(); int i = (int) Math.floor((y - r.top - 30) / ROW); String s = r.contains(x, y) && i >= 0 && i < menu.size() ? menu.get(i) : null;
        m.lastPen = System.currentTimeMillis(); if (s != null && s.startsWith(SIDE)) { m.side(); menu.set(i, SIDE + m.who); invalidate(); return; } // tap until it is the right one
        menu = null; tapAt = 0; m.kick();
        if (s == null) { if (m.thing != null) m.frame(); else m.refresh(); }
        else if (s.equals(BLANK)) m.blankSlate();
        else if (s.equals(SEND)) { try { Outside.send(m, bmp); } catch (IOException | android.content.ActivityNotFoundException e) { Log.e(Main.TAG, "send", e); } if (m.thing != null) m.frame(); else m.refresh(); }
        else m.open(s);
    }

    /** Inside a thing the fast pen layer is only armed while the pen is near, so the page can move otherwise. */
    @Override public boolean onHoverEvent(MotionEvent e) {
        if (!m.still() && !m.live() && menu == null && e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS && System.currentTimeMillis() > m.rawAfter) m.pen.resume();
        return true;
    }
    /** swipe: turn the page or leave a thing. two-finger tap: undo. double tap: the list. */
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && menu == null && onButton(e.getX(), e.getY())) { m.lastPen = System.currentTimeMillis(); m.hand(); return true; }
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { above = !m.pen.writes(e.getY()); penX = e.getX(); penY = e.getY(); }
            if (above) { // where the pen does not write it taps
                m.pen.touched();
                if (e.getActionMasked() == MotionEvent.ACTION_UP && m.thing != null && Math.hypot(e.getX() - penX, e.getY() - penY) < 30) m.thing.tap(penX, penY);
                return true;
            }
            return m.pen.soft(e);
        }
        long now = System.currentTimeMillis(); int act = e.getActionMasked(), ix = e.getActionIndex(), id = e.getPointerId(ix) & 31;
        if (act == MotionEvent.ACTION_DOWN) moved = false;
        if (act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_POINTER_DOWN) { sx[id] = e.getX(ix); sy[id] = e.getY(ix); }
        // each finger against its own start: either of two may be the last to leave
        if ((act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_POINTER_UP) && Math.hypot(e.getX(ix) - sx[id], e.getY(ix) - sy[id]) >= 50) moved = true;
        switch (act) {
            case MotionEvent.ACTION_DOWN: dx = e.getX(); dy = e.getY(); downAt = now; fingers = 1; break;
            case MotionEvent.ACTION_POINTER_DOWN: fingers = Math.max(fingers, e.getPointerCount()); break;
            case MotionEvent.ACTION_CANCEL: fingers = 0; break;
            case MotionEvent.ACTION_UP:
                float x = e.getX(), y = e.getY(), mx = x - dx, my = y - dy; long d = now - downAt; boolean still = Math.hypot(mx, my) < 50;
                if (menu != null) { if (fingers == 1 && still) choose(x, y); break; }
                if (now - m.lastPen < 700) break; // resting palm
                if (fingers == 2 && d < 500 && !moved) m.undo();
                else if (fingers == 1 && d < 600 && still && onButton(x, y)) m.hand();
                else if (fingers == 1 && d < 300 && still && m.thing != null && m.thing.tap(x, y)) tapAt = 0;
                else if (fingers == 1 && d < 300 && still) {
                    if (now - tapAt < 450 && Math.hypot(x - tapX, y - tapY) < 120) { tapAt = 0; ask(); } else { tapAt = now; tapX = x; tapY = y; }
                } else if (fingers == 1 && d < 700 && Math.abs(mx) > 260 && Math.abs(mx) > 2.5 * Math.abs(my)) m.turn(mx < 0 ? 1 : -1);
        }
        return true;
    }
}
