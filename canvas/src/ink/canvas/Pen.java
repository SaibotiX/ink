package ink.canvas;
import android.graphics.*;
import android.util.Log;
import android.view.*;
import com.onyx.android.sdk.data.note.TouchPoint;
import com.onyx.android.sdk.pen.*;
import com.onyx.android.sdk.pen.data.TouchPointList;
import java.util.*;

/** Low-latency pen through the Onyx raw-drawing path; plain MotionEvents if that is unavailable. */
class Pen extends RawInputCallback {
    final Main m; final View v; TouchHelper h; Stroke soft; boolean on, raw; volatile boolean down;
    long shown; volatile float top; float limit; int w, hh; // top: above it the pen does not write; limit: what the fast layer was told
    Pen(Main m, View v) { this.m = m; this.v = v; }

    void open(int w, int hh) {
        if (h != null) return; this.w = w; this.hh = hh;
        try {
            org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("");
            h = TouchHelper.create(v, this);
            h.setStrokeWidth(3f).setStrokeStyle(TouchHelper.STROKE_STYLE_PENCIL).setStrokeColor(Color.BLACK)
             .setLimitRect(new Rect(0, 0, w, hh), Collections.singletonList(new Rect(w - Paper.BOX, 0, w, Paper.BOX))).openRawDrawing();
            h.enableFingerTouch(false);
            h.enableSideBtnErase(true);
            on = true; raw = m.still(); h.setRawDrawingEnabled(raw);
            Log.i(Main.TAG, "raw pen open " + w + "x" + hh + " created=" + h.isRawDrawingCreated());
        } catch (Throwable t) { Log.e(Main.TAG, "raw pen unavailable, using soft pen", t); h = null; }
    }
    void enable(boolean b) { on = b; down = false; if (h != null) { raw = b && m.still() && m.paper.menu == null; if (raw) limit(); h.setRawDrawingEnabled(raw); } }
    void pause() { if (h != null && raw) { raw = false; h.setRawDrawingEnabled(false); } }
    void resume() { if (h != null && on && !raw && soft == null) { raw = true; limit(); h.setRawDrawingEnabled(true); } }
    void limit() { if (limit != top) { limit = top; h.setLimitRect(new Rect(0, (int) Math.ceil(top), w, hh), Collections.singletonList(new Rect(w - Paper.BOX, 0, w, Paper.BOX))); } }
    boolean writes(float y) { return m.paper.menu != null || y >= top; }
    void close() { if (h != null) h.closeRawDrawing(); }

    Stroke convert(TouchPointList l) {
        Stroke s = new Stroke();
        for (TouchPoint p : l.getPoints()) if (writes(p.y)) s.add(p.x, p.y, p.pressure, p.timestamp, p.tiltX, p.tiltY);
        return s;
    }
    @Override public void onPenActive(TouchPoint p) { touched(); }
    void touched() { m.lastPen = System.currentTimeMillis(); }
    @Override public void onBeginRawDrawing(boolean b, TouchPoint p) { down = true; touched(); }
    @Override public void onEndRawDrawing(boolean b, TouchPoint p) { down = false; touched(); }
    @Override public void onRawDrawingTouchPointMoveReceived(TouchPoint p) { touched(); }
    @Override public void onRawDrawingTouchPointListReceived(TouchPointList l) { Stroke s = convert(l); if (s.n > 0) m.ui.post(() -> m.add(s)); }
    @Override public void onBeginRawErasing(boolean b, TouchPoint p) { touched(); }
    @Override public void onEndRawErasing(boolean b, TouchPoint p) { touched(); }
    @Override public void onRawErasingTouchPointMoveReceived(TouchPoint p) { touched(); }
    @Override public void onRawErasingTouchPointListReceived(TouchPointList l) { Stroke s = convert(l); if (s.n > 0) m.ui.post(() -> m.erase(s)); }

    boolean soft(MotionEvent e) {
        if (h != null && raw) return true;
        touched();
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) { soft = new Stroke(); down = true; }
        if (a == MotionEvent.ACTION_CANCEL) { soft = null; down = false; }
        if (soft == null) return true;
        for (int i = 0; i < e.getHistorySize(); i++) if (writes(e.getHistoricalY(i))) soft.add(e.getHistoricalX(i), e.getHistoricalY(i), e.getHistoricalPressure(i) * 4096, wall(e.getHistoricalEventTime(i)), 0, 0);
        if (writes(e.getY())) soft.add(e.getX(), e.getY(), e.getPressure() * 4096, wall(e.getEventTime()), 0, 0);
        if (a == MotionEvent.ACTION_UP) {
            boolean er = e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER || (e.getButtonState() & MotionEvent.BUTTON_STYLUS_PRIMARY) != 0;
            Stroke s = soft; soft = null; down = false;
            if (s.n > 0) { if (er) m.erase(s); else m.add(s); }
        }
        if (!m.live()) v.invalidate(); else if (soft == null || System.currentTimeMillis() - shown > 40) { shown = System.currentTimeMillis(); m.quick(); v.invalidate(); } // not more than the panel can take
        return true;
    }
    static long wall(long up) { return System.currentTimeMillis() - android.os.SystemClock.uptimeMillis() + up; }
}
