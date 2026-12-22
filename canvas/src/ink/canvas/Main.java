package ink.canvas;
import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.text.InputType;
import android.util.Log;
import android.view.*;
import android.widget.EditText;
import com.onyx.android.sdk.api.device.epd.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

/** The page. It always starts blank; what it becomes is up to whoever holds the pen. */
public class Main extends Activity {
    static final String TAG = "InkCanvas";
    static final int KEEP = 20; // sessions kept on the device
    static final List<String> SIDES = List.of("adb", "termux", "api"); // who the pages are for: Claude at the PC (./ink), Claude Code in Termux (Door), or the API (Api)
    final Handler ui = new Handler(Looper.getMainLooper());
    final List<Stroke> strokes = new ArrayList<>();
    final List<JSONObject> notes = new ArrayList<>();            // what the other side put on the page
    final ArrayDeque<JSONArray> next = new ArrayDeque<>();       // pages the other side has ready
    Paper paper; Pen pen; Thing thing; File log, inbox;
    long inboxRead, rawAfter, lastFrame; volatile long lastPen;
    int page, nextId = 1; boolean listening, waiting, hintShown, buttonShown;
    String who = "adb"; Api api; Door door; volatile String trouble; volatile boolean told; // trouble: why the last page did not get through

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        log = new File(getExternalFilesDir(null), "ink.jsonl"); inbox = new File(getExternalFilesDir(null), "reply.jsonl");
        archive(); inbox.delete();
        paper = new Paper(this); setContentView(paper); pen = new Pen(this, paper); api = new Api(this); door = new Door(this);
        try { who = Api.text(new File(getExternalFilesDir(null), "who")); } catch (IOException e) { Log.i(TAG, "talks to " + who); } if (who.equals("termux")) door.open();
        String t = Outside.textFrom(getIntent()); if (t != null) arrive(t);
        ui.postDelayed(poll, 700); ui.postDelayed(clock, 700);
    }
    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i); String t = Outside.textFrom(i);
        if (t != null) arrive(t); else if (Intent.ACTION_MAIN.equals(i.getAction())) blankSlate();
    }
    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) paper.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        pen.enable(f);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode(), d = k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_PAGE_DOWN ? 1 : k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_PAGE_UP ? -1 : 0;
        if (d == 0 || thing == null || !thing.keys()) return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && paper.menu == null) thing.key(d);
        return true;
    }
    @Override protected void onPause() { pen.enable(false); super.onPause(); }
    @Override protected void onDestroy() { ui.removeCallbacksAndMessages(null); pen.close(); door.close(); unregisterReceiver(door.ended); super.onDestroy(); }

    // ---- blank, always
    void blankSlate() {
        archive(); strokes.clear(); notes.clear(); next.clear(); page = 0; waiting = false; trouble = null; paper.menu = null;
        if (thing != null) open(null); else refresh();
    }
    /** The last session is put aside, never shown again by itself. */
    void archive() {
        if (log.length() == 0) return;
        File d = new File(log.getParentFile(), "sessions"); d.mkdirs();
        log.renameTo(new File(d, new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date()) + ".jsonl"));
        File[] old = d.listFiles(); if (old == null) return; Arrays.sort(old);
        for (int i = 0; i < old.length - KEEP; i++) old[i].delete();
    }
    void write(JSONObject o) {
        try (FileOutputStream f = new FileOutputStream(log, true)) { f.write((o + "\n").getBytes(StandardCharsets.UTF_8)); }
        catch (IOException e) { Log.e(TAG, "log", e); }
    }
    void event(String kind, Object... kv) {
        try { JSONObject o = new JSONObject().put("e", kind).put("t", System.currentTimeMillis()).put("page", page);
            for (int i = 0; i < kv.length; i += 2) o.put((String) kv[i], kv[i+1]);
            write(o);
        } catch (JSONException e) { Log.e(TAG, "event", e); }
    }

    // ---- the page becomes something, or paper again
    void open(String name) {
        thing = name == null || !Things.ALL.containsKey(name) ? null : Things.ALL.get(name).apply(this);
        pen.top = 0; event("open", "what", thing == null ? "blank" : name);
        if (thing != null) { pen.pause(); frame(); } else { mode(UpdateMode.GU); refresh(); }
    }
    final Runnable clock = new Runnable() { public void run() {
        if (thing == null) { }
        else if (!pen.on || paper.menu != null) thing.resumed();
        else if (still()) { thing.step(); if (!pen.down && pen.soft == null && thing.dirty()) frame(); }
        else { thing.step(); if ((!pen.down || live()) && (thing.dirty() || System.currentTimeMillis() - lastFrame > thing.pace())) frame(); }
        ui.postDelayed(this, thing == null ? 150 : 80);
    } };
    /** paper, or a thing that stands still like paper: the fast pen layer is simply on */
    boolean live() { return thing != null && thing.live(); }
    void quick() { mode(UpdateMode.ANIMATION); }
    boolean still() { return thing == null || thing.pace() == 0; }
    void frame() {
        if (thing == null || paper.c == null || paper.menu != null) return;
        if (still()) {
            boolean clean = thing.fresh(); pen.pause(); mode(UpdateMode.GU); thing.draw(paper.c); pen.top = thing.top(); buttonShown = canHand(); paper.invalidate(); ui.removeCallbacks(resume);
            if (clean) ui.postDelayed(() -> { try { EpdController.repaintEveryThing(UpdateMode.GC); } catch (Throwable t) { Log.w(TAG, "epd " + t); } }, 120); // the whole panel; the pen layer would cut it short, so it waits
            ui.postDelayed(resume, clean ? 950 : 350); return;
        }
        lastFrame = System.currentTimeMillis(); rawAfter = lastFrame + 300; pen.pause();
        mode(live() && pen.soft != null ? UpdateMode.ANIMATION : thing.fresh() ? UpdateMode.GC : UpdateMode.DU); // no flash in the middle of a line
        thing.draw(paper.c); paper.invalidate();
    }
    void mode(UpdateMode u) { try { EpdController.setViewDefaultUpdateMode(paper, u); } catch (Throwable t) { Log.w(TAG, "epd " + t); } }

    // ---- the button: the user hands the page over
    boolean canHand() { return paper.menu == null && (full() || trouble != null && still()); } // after trouble it means: try again
    boolean full() { return thing != null ? thing.canHand() : !blank() || held(); }
    /** The page is kept as a file of its own until the other side takes it, so nobody has to be listening right now. */
    void hand() {
        if (!canHand()) return;
        if (who.equals("api") && !api.key.exists()) { askKey(); return; }
        if (who.equals("termux") && checkSelfPermission(Door.RUN) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{ Door.RUN }, 1); return; }
        trouble = null; if (!full()) { waiting = waiting().length > 0; kick(); if (thing != null) frame(); else refresh(); return; }
        File d = new File(log.getParentFile(), "handed"), part = new File(d, "part"); d.mkdirs();
        StringBuilder b = new StringBuilder();
        try {
            JSONArray own = thing == null ? null : thing.hand();
            if (own != null) for (int i = 0; i < own.length(); i++) b.append(own.getJSONObject(i)).append('\n');
            else for (JSONObject n : notes) if (n.optInt("page") == page) b.append(new JSONObject(n.toString()).put("e", n.has("from") ? "in" : "said").put("page", page)).append('\n');
            if (own == null) for (Stroke s : strokes) if (!s.dead && s.page == page) b.append(s.json()).append('\n');
            try (FileOutputStream f = new FileOutputStream(part)) { f.write(b.toString().getBytes(StandardCharsets.UTF_8)); }
            if (!part.renameTo(new File(d, System.currentTimeMillis() + ".jsonl"))) throw new IOException("rename");
        } catch (IOException | JSONException e) { Log.e(TAG, "hand", e); return; } // the page stays: nothing is lost
        kick(); if (thing != null) { frame(); return; }
        event("hand"); for (Stroke s : strokes) if (s.page == page) s.dead = true;
        for (Iterator<JSONObject> i = notes.iterator(); i.hasNext(); ) if (i.next().optInt("page") == page) i.remove();
        JSONArray a = next.poll(); waiting = a == null;
        if (a != null) for (int i = 0; i < a.length(); i++) notes.add(a.optJSONObject(i));
        refresh();
    }
    File[] waiting() { File[] f = new File(log.getParentFile(), "handed").listFiles((d, n) -> n.endsWith(".jsonl")); if (f == null) return new File[0]; Arrays.sort(f); return f; }
    /** pages wait: tell the one they are for. At the PC ./ink looks for itself */
    void kick() { if (waiting().length > 0) { if (who.equals("api")) api.kick(); else if (who.equals("termux")) door.wake(); } }
    void side() {
        who = SIDES.get((SIDES.indexOf(who) + 1) % SIDES.size()); trouble = null; if (who.equals("termux")) door.open(); else door.close();
        try { Api.save(new File(log.getParentFile(), "who"), who); } catch (IOException e) { Log.e(TAG, "who", e); }
    }
    void tell(String t) { trouble = t; told = true; }
    /** what stands on a page that is waiting; null: somebody is at it, three dots */
    String waits() { return trouble != null ? trouble : listening || !who.equals("adb") ? null : "handed over. waiting to be picked up."; }
    void askKey() {
        EditText t = new EditText(this); t.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); t.setHint("sk-ant-...");
        new AlertDialog.Builder(this).setTitle("a key for the Claude API").setMessage("from platform.claude.com. it stays in this app; what it is used for is billed there.").setView(t).setNegativeButton("not now", null)
            .setPositiveButton("ok", (d, w) -> { String k = t.getText().toString().trim(); if (k.isEmpty()) return; try { Api.save(api.key, k); hand(); } catch (IOException e) { Log.e(TAG, "key", e); } }).show();
    }
    @Override public void onRequestPermissionsResult(int r, String[] p, int[] g) {
        if (g.length > 0 && g[0] == PackageManager.PERMISSION_GRANTED) hand(); else tell("canvas may not start claude in Termux. it needs the permission \"run commands in Termux\".");
    }
    boolean blank() { for (Stroke s : strokes) if (!s.dead && s.page == page) return false; return true; }
    /** something from another program is on this page */
    boolean held() { for (JSONObject n : notes) if (n.has("from") && n.optInt("page") == page) return true; return false; }
    void arrive(String text) {
        if (Reading.goTo(this, text)) { paper.menu = null; open("reading"); return; } // a line of the book: go there
        if (thing != null) open(null);
        paper.menu = null;
        while (!blank() || held()) page++;
        try { notes.add(new JSONObject().put("page", page).put("from", "share").put("text", text).put("x", 90).put("y", 90).put("size", 36).put("wrap", 1084)); } catch (JSONException e) { throw new RuntimeException(e); }
        event("in", "text", text); refresh();
    }

    // ---- the other side: one JSON object per line in reply.jsonl
    final Runnable poll = new Runnable() { public void run() {
        if (System.currentTimeMillis() - lastPen > 900 && (readInbox() || told || (hintShown && !blank()))) { if (told && thing != null && still()) frame(); told = false; refresh(); }
        // the panel shows nothing but ink while the fast pen layer is on: let the button through as soon as the pen rests
        if (still() && pen.on && !pen.down && pen.soft == null && paper.menu == null && System.currentTimeMillis() - lastPen > 900 && canHand() != buttonShown) {
            pen.pause(); mode(UpdateMode.GU); paper.invalidate(); buttonShown = canHand(); ui.removeCallbacks(resume); ui.postDelayed(resume, 350);
        }
        ui.postDelayed(this, 700);
    } };
    boolean readInbox() {
        long len = inbox.length(); if (len < inboxRead) inboxRead = 0;
        if (len == inboxRead) return false;
        try (RandomAccessFile f = new RandomAccessFile(inbox, "r")) {
            f.seek(inboxRead); byte[] b = new byte[(int) (len - inboxRead)]; f.readFully(b);
            int end = b.length; while (end > 0 && b[end-1] != '\n') end--;
            if (end == 0) return false;
            inboxRead += end;
            for (String l : new String(b, 0, end, StandardCharsets.UTF_8).split("\n")) if (!l.trim().isEmpty())
                try { said(new JSONObject(l)); } catch (JSONException e) { Log.w(TAG, "bad line " + l); }
            return true;
        } catch (IOException e) { Log.e(TAG, "inbox", e); return false; }
    }
    void said(JSONObject o) throws JSONException {
        if (!o.has("listen") && !o.has("next")) { waiting = false; trouble = null; } // it is an answer
        if (o.has("listen")) listening = o.getBoolean("listen");
        else if (o.has("open")) open(o.isNull("open") ? null : o.getString("open"));
        else if (o.has("next")) next.add(o.getJSONArray("next"));
        else if (o.optBoolean("clear")) { for (Stroke s : strokes) s.dead = true; notes.clear(); next.clear(); page = 0; event("clear"); }
        else if (o.has("go")) { // turn the book to a sentence
            if (thing instanceof Reading) ((Reading) thing).go(o.getInt("go"));
            else { getSharedPreferences("reading", 0).edit().putInt("at", o.getInt("go")).apply(); open("reading"); }
        }
        else if (o.has("sentence") && !(thing instanceof Reading)) Reading.keep(this, o.getInt("sentence"), o.getString("text")); // waits in the book
        else if (thing == null || !thing.said(o)) notes.add(o);
    }

    // ---- the pen on paper
    void add(Stroke s) {
        if (paper.menu != null) { paper.choose(s.x[0], s.y[0]); return; }
        if (paper.onButton(s.x[0], s.y[0])) { hand(); return; }
        if (thing != null) { thing.pen(s); if (!still()) frame(); else if (!thing.dirty()) paper.ink(s); return; }
        waiting = false; s.id = nextId++; s.page = page; strokes.add(s); paper.ink(s);
        try { write(s.json()); } catch (JSONException e) { Log.e(TAG, "json", e); }
    }
    void erase(Stroke path) {
        if (thing != null) { thing.erase(path); frame(); return; }
        JSONArray ids = new JSONArray();
        for (Stroke s : strokes) if (!s.dead && s.page == page)
            for (int i = 0; i < path.n; i++) if (s.hit(path.x[i], path.y[i], 14)) { s.dead = true; ids.put(s.id); break; }
        if (ids.length() > 0) event("erase", "ids", ids);
        refresh();
    }
    void undo() {
        if (thing != null) { thing.undo(); return; }
        for (int i = strokes.size() - 1; i >= 0; i--) { Stroke s = strokes.get(i);
            if (!s.dead && s.page == page) { s.dead = true; event("undo", "ids", new JSONArray().put(s.id)); refresh(); return; } }
    }
    /** Swiping leaves a thing for the paper underneath, or turns the page. */
    void turn(int d) {
        if (thing != null) { if (!thing.swipe(d)) open(null); return; }
        if (page + d < 0) return;
        event("page", "to", page + d); page += d; refresh();
    }
    /** Raw pen rendering owns the screen while enabled, so hand it back before repainting. */
    void refresh() { if (thing != null) return; pen.pause(); paper.redraw(); buttonShown = canHand(); ui.removeCallbacks(resume); ui.postDelayed(resume, 350); }
    final Runnable resume = new Runnable() { public void run() {
        if (pen.soft != null) ui.postDelayed(this, 200); // a stroke began meanwhile: after it
        else if (still() && paper.menu == null) pen.resume();
    } };
}
