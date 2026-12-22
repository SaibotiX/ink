package ink.canvas;
import android.app.PendingIntent;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * The way in for Claude Code in Termux, on this device. Android lets no other program into our folder, so this hands its files out and takes
 * them in: on 127.0.0.1 only, and only for who has the key, which Termux gets from us when we wake it.
 * GET, PUT, POST (append), DELETE /name; GET /handed lists the pages, ?wait=N waits so many seconds for the first; GET /project.tgz: ./ink and what belongs to it.
 */
class Door {
    static final int PORT = 4165; static final String RUN = "com.termux.permission.RUN_COMMAND", ENDED = "ink.canvas.TERMUX";
    final Main m; final File dir; final String key; ServerSocket s; volatile long until; // so long somebody is surely listening
    final BroadcastReceiver ended = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) {
        Bundle r = i.getBundleExtra("result"); if (r == null || !m.who.equals("termux") || m.waiting().length == 0) return; String why = r.getString("errmsg"), e = r.getString("stderr", "").trim(); int code = r.getInt("exitCode", 0);
        if (why == null && code == 3) return; // another one is at it
        until = 0; if (why == null && code == 0) { m.kick(); return; } // a page came just as it went to sleep
        m.tell(why != null && (why.contains("bin/canvas") || why.contains("allow-external-apps")) ? "there is no claude in Termux yet. open Termux and type: sh /sdcard/canvas.sh" : "Termux: " + (why != null ? why : e.isEmpty() ? "ended with " + code : e.substring(e.lastIndexOf('\n') + 1)));
    } };

    Door(Main m) {
        this.m = m; dir = m.getExternalFilesDir(null); SharedPreferences p = m.getSharedPreferences("door", 0);
        if (!p.contains("key")) p.edit().putString("key", new java.math.BigInteger(130, new java.security.SecureRandom()).toString(32)).apply(); key = p.getString("key", "");
        m.registerReceiver(ended, new IntentFilter(ENDED), Context.RECEIVER_NOT_EXPORTED);
    }
    void open() {
        if (s != null) return;
        try { s = new ServerSocket(); s.setReuseAddress(true); s.bind(new InetSocketAddress("127.0.0.1", PORT)); } catch (IOException e) { Log.e(Main.TAG, "door", e); s = null; return; }
        ServerSocket mine = s; new Thread(() -> { try { while (true) { Socket c = mine.accept(); new Thread(() -> serve(c)).start(); } } catch (IOException e) { Log.i(Main.TAG, "door closed"); } }).start();
    }
    void close() { try { if (s != null) s.close(); } catch (IOException e) { Log.w(Main.TAG, "door", e); } s = null; until = 0; }

    /** A page was handed over. If nobody listens, Termux starts `canvas` (tools/termux.sh put it there), which takes the pages until it gets bored. */
    void wake() {
        synchronized (this) { notifyAll(); } if (System.currentTimeMillis() < until || m.checkSelfPermission(RUN) != PackageManager.PERMISSION_GRANTED) return;
        try {
            Intent i = new Intent("com.termux.RUN_COMMAND").setClassName("com.termux", "com.termux.app.RunCommandService").putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/canvas")
                .putExtra("com.termux.RUN_COMMAND_ARGUMENTS", new String[]{ PORT + ":" + key }).putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                .putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", PendingIntent.getBroadcast(m, 0, new Intent(ENDED).setPackage(m.getPackageName()), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            if (m.startForegroundService(i) == null) m.tell("there is no Termux here.");
        } catch (RuntimeException e) { Log.w(Main.TAG, "termux", e); m.tell("Termux does not answer: " + e.getMessage()); }
    }

    static String line(InputStream in) throws IOException { StringBuilder b = new StringBuilder(); for (int c; (c = in.read()) >= 0 && c != '\n'; ) if (c != '\r') b.append((char) c); return b.toString(); }
    static String[] pages(File d) { String[] n = d.list((x, name) -> name.endsWith(".jsonl")); if (n == null) return new String[0]; Arrays.sort(n); return n; }
    void serve(Socket k) {
        try (Socket c = k; InputStream in = new BufferedInputStream(c.getInputStream())) {
            c.setSoTimeout(60_000); String[] q = line(in).split(" "); int n = 0, code = 200; boolean known = false; byte[] out = {};
            for (String h; !(h = line(in)).isEmpty(); ) { if (h.equals("Authorization: Bearer " + key)) known = true; if (h.toLowerCase(Locale.ROOT).startsWith("content-length:")) n = Integer.parseInt(h.substring(15).trim()); }
            String[] p = q.length < 2 ? new String[]{ "/" } : q[1].split("\\?wait="); File f = new File(dir, p[0]); long now = System.currentTimeMillis(), wait = p.length > 1 ? Long.parseLong(p[1]) * 1000 : 0;
            if (!known || !f.getCanonicalPath().startsWith(dir.getCanonicalPath() + "/")) code = 403;
            else {
                until = Math.max(until, now + wait + 5000);
                if (q[0].equals("GET")) {
                    synchronized (this) { for (long left; pages(f).length == 0 && (left = now + wait - System.currentTimeMillis()) > 0; ) wait(left); }
                    if (p[0].equals("/project.tgz")) try (InputStream a = m.getAssets().open("project.tgz")) { out = a.readAllBytes(); }
                    else if (f.isFile()) out = Files.readAllBytes(f.toPath()); else if (f.isDirectory() || wait > 0) out = String.join("\n", pages(f)).getBytes(StandardCharsets.UTF_8); else code = 404;
                } else if (q[0].equals("DELETE")) code = f.delete() ? 200 : 404;
                else { byte[] b = new byte[n]; new DataInputStream(in).readFully(b); f.getParentFile().mkdirs(); try (FileOutputStream o = new FileOutputStream(f, q[0].equals("POST"))) { o.write(b); } }
            }
            OutputStream o = c.getOutputStream(); o.write(("HTTP/1.1 " + code + " -\r\nContent-Length: " + out.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8)); o.write(out); o.flush();
        } catch (IOException | InterruptedException | RuntimeException e) { Log.w(Main.TAG, "door: " + e); }
    }
}
