package vn.tomtom.nhonhanh;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

/** /tot/x: tệp thường. /treo/x: mở tệp không bao giờ xong. /treoten/x: hỏi tên không bao giờ xong. Viết bằng Java vì tiến trình của gói thử không có thư viện Kotlin. */
public class NguonTreo extends ContentProvider {
    private static void ngu() { while (true) try { Thread.sleep(60000); } catch (InterruptedException e) { /* cố ý không dừng */ } }
    private static boolean la(Uri u, String s) { return u.getPathSegments().get(0).equals(s); }
    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        if (la(u, "treoten")) ngu();
        MatrixCursor c = new MatrixCursor(new String[]{"_display_name", "_size"}); c.addRow(new Object[]{u.getLastPathSegment(), null}); return c;
    }
    @Override public ParcelFileDescriptor openFile(Uri u, String m) throws FileNotFoundException {
        if (!la(u, "tot")) ngu();
        File f = new File(getContext().getCacheDir(), u.getLastPathSegment());
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(("noi dung " + u.getLastPathSegment()).getBytes()); } catch (IOException e) { throw new FileNotFoundException(e.getMessage()); }
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }
    @Override public String getType(Uri u) { return "text/plain"; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
