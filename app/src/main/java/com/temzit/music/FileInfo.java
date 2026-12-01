package com.temzit.music;

import android.content.Context;
import android.database.Cursor;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Read-only facts about one audio file, taken from the media library and the file itself. "-" when unknown. */
final class FileInfo {
    String album = "-", duration = "-", track = "-", disc = "-", year = "-", genre = "-";
    String type = "-", size = "-", channels = "-", bitrate = "-", modified = "-", inLib = "-", path = "-";

    private static String s(String v) { return v == null || v.trim().isEmpty() ? "-" : v.trim(); }

    static String clock(long ms) {
        long sec = Math.max(0, ms / 1000);
        long h = sec / 3600, m = (sec % 3600) / 60, x = sec % 60;
        return h > 0 ? String.format(Locale.ENGLISH, "%d:%02d:%02d", h, m, x) : String.format(Locale.ENGLISH, "%02d:%02d", m, x);
    }

    static String sizeText(long b) {
        if (b <= 0) return "-";
        if (b >= 1024L * 1024) return Loc.f(R.string.size_mb, String.format(Locale.ENGLISH, "%.2f", b / 1048576.0));
        return Loc.f(R.string.size_kb, String.valueOf(Math.max(1, b / 1024)));
    }

    static FileInfo load(Context c, Track t) {
        FileInfo f = new FileInfo();
        f.album = s(t.album);
        if (t.duration > 0) f.duration = clock(t.duration);
        if (t.year > 0) f.year = String.valueOf(t.year);
        long bytes = 0, bps = 0;
        List<String> cols = new ArrayList<>();
        cols.add(MediaStore.Audio.Media.TRACK);
        cols.add(MediaStore.Audio.Media.SIZE);
        cols.add(MediaStore.Audio.Media.DATE_MODIFIED);
        cols.add(MediaStore.Audio.Media.DATA);
        cols.add(MediaStore.Audio.Media.DISPLAY_NAME);
        cols.add(MediaStore.Audio.Media.MIME_TYPE);
        cols.add(MediaStore.Audio.Media.RELATIVE_PATH);
        boolean r30 = Build.VERSION.SDK_INT >= 30;
        if (r30) {
            cols.add(MediaStore.Audio.Media.GENRE);
            cols.add(MediaStore.Audio.Media.BITRATE);
            cols.add(MediaStore.Audio.Media.DISC_NUMBER);
        }
        try (Cursor q = c.getContentResolver().query(t.uri, cols.toArray(new String[0]), null, null, null)) {
            if (q != null && q.moveToFirst()) {
                int tr = q.getInt(0);
                int disc = tr >= 1000 ? tr / 1000 : 0;
                int num = tr >= 1000 ? tr % 1000 : tr;
                if (num > 0) f.track = String.valueOf(num);
                bytes = q.getLong(1);
                f.size = sizeText(bytes);
                long dm = q.getLong(2);
                if (dm > 0) f.modified = new java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.ENGLISH).format(new Date(dm * 1000));
                String data = q.getString(3), name = q.getString(4), mime = q.getString(5), rel = q.getString(6);
                if (data != null && !data.isEmpty()) f.path = data;
                else if (rel != null) f.path = rel + (name == null ? "" : name);
                String ext = "";
                if (name != null && name.lastIndexOf('.') > 0) ext = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ENGLISH);
                if (ext.isEmpty() && mime != null && mime.contains("/")) ext = mime.substring(mime.indexOf('/') + 1).replace("x-", "");
                f.type = s(ext);
                if (r30) {
                    f.genre = s(q.getString(7));
                    bps = q.getLong(8);
                    String dn = q.getString(9);
                    if (dn != null && !dn.trim().isEmpty()) {
                        String d0 = dn.contains("/") ? dn.substring(0, dn.indexOf('/')) : dn;
                        try { int dv = Integer.parseInt(d0.trim()); if (dv > 0) disc = dv; } catch (Exception ignored) {}
                    }
                }
                if (disc > 0) f.disc = String.valueOf(disc);
                f.inLib = Loc.s(R.string.yes);
            } else f.inLib = Loc.s(R.string.no);
        } catch (Exception ignored) {}
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(c, t.uri, null);
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat mf = ex.getTrackFormat(i);
                String m = mf.getString(MediaFormat.KEY_MIME);
                if (m == null || !m.startsWith("audio/")) continue;
                if (mf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) f.channels = String.valueOf(mf.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                if (mf.containsKey(MediaFormat.KEY_BIT_RATE) && mf.getInteger(MediaFormat.KEY_BIT_RATE) > 0) bps = mf.getInteger(MediaFormat.KEY_BIT_RATE);
                break;
            }
        } catch (Exception ignored) {
        } finally { try { ex.release(); } catch (Exception ignored) {} }
        if (bps <= 0 && bytes > 0 && t.duration > 0) bps = bytes * 8000L / t.duration;
        if (bps > 0) f.bitrate = Loc.f(R.string.bitrate_fmt, String.valueOf(Math.round(bps / 1000.0)));
        return f;
    }
}
