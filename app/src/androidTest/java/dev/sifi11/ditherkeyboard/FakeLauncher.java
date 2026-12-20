package dev.sifi11.ditherkeyboard;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * Dither Launcher's end of the link, for tests. It runs in the test package's own process, as the
 * launcher runs in its own. Java, because Kotlin's library is only in the app's APK, not the test's.
 */
public class FakeLauncher extends ContentProvider {
    private String palette = "MOSS", mode = "LIGHT", asked = "";
    private float dither = 1f;
    private boolean done;

    @Override public synchronized Bundle call(String method, String arg, Bundle extras) {
        Bundle reply = new Bundle();
        switch (method) {
            case "theme":
                palette = extras.getString("palette");
                mode = extras.getString("mode");
                dither = extras.getFloat("dither");
                changed();
                // Falls through: it answers with the new state.
            case "state":
                reply.putString("palette", palette);
                reply.putString("mode", mode);
                reply.putFloat("dither", dither);
                return reply;
            case "ask":
                asked = arg;
                done = false;
                new Handler(Looper.getMainLooper()).postDelayed(this::finish, 1500);
                reply.putString("run", "r1");
                return reply;
            case "run":
                reply.putString("state", done ? "done" : "working");
                if (done) reply.putString("answer", "Answer to " + asked);
                return reply;
            default:
                return null;
        }
    }

    private synchronized void finish() {
        done = true;
        changed();
    }

    private void changed() {
        getContext().getContentResolver().notifyChange(Uri.parse("content://" + getContext().getPackageName() + ".link"), null);
    }

    @Override public boolean onCreate() { return true; }
    @Override public Cursor query(Uri uri, String[] columns, String where, String[] args, String order) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String where, String[] args) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { return 0; }
}
