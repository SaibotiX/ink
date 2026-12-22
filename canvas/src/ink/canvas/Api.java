package ink.canvas;
import android.graphics.*;
import android.util.*;
import dalvik.system.DexClassLoader;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.*;
import java.util.function.Function;
import org.json.*;

/**
 * Claude over the network, with the user's own key: for when nobody is at the PC. It does what ./ink does there: takes the pages that
 * were handed over and puts the answer into reply.jsonl. What Claude is told is in assets/api.txt, how it has to answer in assets/api.json.
 */
class Api {
    static final int KEEP = 8; static final long PAUSE = 3600_000; // so many pages back it remembers; after an hour of nothing it starts afresh
    final Main m; final File key, talk; final ExecutorService one = Executors.newSingleThreadExecutor(); Function<JSONObject, JSONObject> wire; int tries;
    Api(Main m) { this.m = m; key = new File(m.getFilesDir(), "key"); talk = new File(m.getFilesDir(), "talk.json"); }

    void kick() { one.execute(this::answer); }
    static String text(File f) throws IOException { return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8); }
    static void save(File f, String s) throws IOException { Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8)); }
    String asset(String n) throws IOException { try (InputStream in = m.getAssets().open(n)) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); } }

    /** The SDK is a file of its own, with its own libraries, apart from the older ones the pen brings along. */
    @SuppressWarnings("unchecked") Function<JSONObject, JSONObject> wire() throws Exception {
        if (wire != null) return wire; File f = new File(m.getCodeCacheDir(), "wire.jar");
        try (InputStream in = m.getAssets().open("wire.jar"); FileOutputStream o = new FileOutputStream(f)) { o.write(in.readAllBytes()); }
        return wire = (Function<JSONObject, JSONObject>) new DexClassLoader(f.getPath(), null, null, Object.class.getClassLoader()).loadClass("ink.canvas.Wire").getDeclaredConstructor().newInstance();
    }
    /** the page as it was: what stood there, and the ink */
    String picture(File page, StringBuilder words) throws IOException, JSONException {
        Bitmap b = Bitmap.createBitmap(m.paper.getWidth(), m.paper.getHeight(), Bitmap.Config.ARGB_8888); Canvas c = new Canvas(b); c.drawColor(Color.WHITE); Paint ink = Paper.line(Color.BLACK, 3);
        for (String l : text(page).split("\n")) { if (l.isEmpty()) continue; JSONObject o = new JSONObject(l); String e = o.getString("e");
            if (e.equals("stroke")) c.drawPath(Stroke.from(o).path(), ink); else if (o.has("x")) Paper.note(c, o);
            if (e.equals("in")) words.append("\nbrought in: ").append(o.getString("text")); }
        ByteArrayOutputStream o = new ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, o); b.recycle(); return Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP);
    }

    /** all pages that wait, in one question */
    void answer() {
        File[] pages = m.waiting(); if (pages.length == 0 || !key.exists() || !m.who.equals("api")) return;
        try {
            JSONArray was = System.currentTimeMillis() - talk.lastModified() < PAUSE ? new JSONArray(text(talk)) : new JSONArray(), turns = new JSONArray(), pictures = new JSONArray();
            for (int i = was.length() < KEEP ? 0 : was.length() - KEEP / 2; i < was.length(); i++) turns.put(was.get(i)); // full: the older half goes, all at once, or nothing of it could be cached
            StringBuilder words = new StringBuilder(pages.length == 1 ? "The page." : pages.length + " pages, in this order."); for (File f : pages) pictures.put(picture(f, words));
            JSONObject now = new JSONObject().put("text", words.toString()).put("pictures", pictures); turns.put(now);
            JSONObject q = new JSONObject().put("key", text(key)).put("system", asset("api.txt").replace("{things}", String.join(", ", Things.ALL.keySet()))).put("schema", new JSONObject(asset("api.json"))).put("turns", turns), a = wire().apply(q);
            if (a.optString("stop").equals("schema_enforcement_failed")) a = wire().apply(q); // it happens; the second time it mostly works
            if (a.has("trouble")) { trouble(a.getString("trouble"), a.getString("why")); return; }
            tries = 0; m.event("api", "in", a.getLong("in"), "cached", a.getLong("cached"), "out", a.getLong("out"), "stop", a.getString("stop")); boolean pass = false; StringBuilder b = new StringBuilder();
            if (!a.getString("stop").equals("end_turn")) b.append(new JSONObject().put("text", a.getString("stop").equals("refusal") ? "i would rather not." : "that got too long. ask me for less.").put("x", 90).put("y", 90).put("size", 44)).append('\n');
            else {
                JSONArray lines = new JSONObject(a.getString("text")).getJSONArray("lines");
                for (int i = 0; i < lines.length(); i++) { JSONObject o = lines.getJSONObject(i); if (o.has("pass")) { pass = o.getBoolean("pass"); continue; }
                    for (String n : new String[]{ "sentence", "go" }) if (o.has(n)) o.put(n, o.getInt(n) - 1); // the user counts from one
                    b.append(o).append('\n'); }
                now.put("answer", a.getString("text")); save(talk, turns.toString());
            }
            try (FileOutputStream f = new FileOutputStream(m.inbox, true)) { f.write(b.toString().getBytes(StandardCharsets.UTF_8)); }
            File later = new File(m.inbox.getParentFile(), "later"); later.mkdirs(); for (File f : pages) if (!pass || !f.renameTo(new File(later, f.getName()))) f.delete();
        } catch (Exception | LinkageError e) { Log.e(Main.TAG, "api", e); m.tell("that went wrong here: " + e); } // the pages stay
    }
    /** The pages stay where they are; the arrow sends them again, and without a network it tries by itself for a while. */
    void trouble(String kind, String why) {
        Log.w(Main.TAG, "api " + kind + ": " + why); boolean again = (kind.equals("network") || kind.equals("later")) && tries++ < 10;
        if (kind.equals("key")) key.delete(); if (again) m.ui.postDelayed(this::kick, 30_000);
        m.tell((kind.equals("key") ? "the key was refused (" + why + "). the arrow asks for another." : kind.equals("network") ? "no way to claude just now." : kind.equals("later") ? "claude is busy (" + why + ")." : why + " the arrow tries again.")
            + (again ? " it tries again by itself." : ""));
    }
}
