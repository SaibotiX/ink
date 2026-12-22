package ink.canvas;
import android.content.*;
import android.database.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

/**
 * Talking to other programs, through Android's own share system.
 * In:  any app that shares text (KOReader: select, then Share Text) puts it on the page.
 * Out: the page as a picture, to any app that takes one. This provider only ever hands out that one file.
 */
public class Outside extends ContentProvider {
    static final Uri PAGE = Uri.parse("content://ink.canvas.page/page.png");

    static String textFrom(Intent i) {
        if (i == null || !Intent.ACTION_SEND.equals(i.getAction()) || (i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return null;
        CharSequence t = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
        return t == null || t.toString().trim().isEmpty() ? null : t.toString().trim();
    }
    static void send(Main m, Bitmap page) throws IOException {
        try (FileOutputStream o = new FileOutputStream(new File(m.getCacheDir(), "page.png"))) { page.compress(Bitmap.CompressFormat.PNG, 100, o); }
        Intent i = new Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, PAGE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        i.setClipData(ClipData.newRawUri("page", PAGE));
        m.startActivity(Intent.createChooser(i, null));
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return "image/png"; }
    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!PAGE.equals(u) || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(new File(getContext().getCacheDir(), "page.png"), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        MatrixCursor c = new MatrixCursor(new String[]{ OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE });
        c.addRow(new Object[]{ "page.png", new File(getContext().getCacheDir(), "page.png").length() }); return c;
    }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
