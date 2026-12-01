package com.temzit.music;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;

final class Library {
    static java.util.TreeMap<String, Integer> preview; // preview renders only
    /** All folders that contain audio, with the number of files in each. */
    static java.util.TreeMap<String, Integer> folders(Context c) {
        if (preview != null) return preview;
        java.util.TreeMap<String, Integer> m = new java.util.TreeMap<>();
        String sel = MediaStore.Audio.Media.IS_PENDING + " = 0 AND " + MediaStore.Audio.Media.DURATION + " >= 1000";
        try (Cursor q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Audio.Media.RELATIVE_PATH}, sel, null, null)) {
            if (q != null) while (q.moveToNext()) {
                String p = q.getString(0);
                if (p == null || p.isEmpty()) continue;
                Integer n = m.get(p);
                m.put(p, n == null ? 1 : n + 1);
            }
        } catch (Exception ignored) {}
        return m;
    }

    static ArrayList<Track> load(Context c) {
        ArrayList<Track> out = new ArrayList<>();
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] proj = {MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.YEAR, MediaStore.Audio.Media.RELATIVE_PATH};
        boolean all = Prefs.showAll(c);
        int minMs = Math.max(1000, Prefs.minLen(c) * 1000);
        String sel = all ? MediaStore.Audio.Media.IS_PENDING + " = 0 AND " + MediaStore.Audio.Media.DURATION + " >= " + minMs : MediaStore.Audio.Media.IS_MUSIC + " != 0 AND " + MediaStore.Audio.Media.DURATION + " >= " + minMs
                + " AND " + MediaStore.Audio.Media.IS_RINGTONE + " = 0 AND " + MediaStore.Audio.Media.IS_NOTIFICATION + " = 0"
                + " AND " + MediaStore.Audio.Media.IS_ALARM + " = 0 AND " + MediaStore.Audio.Media.IS_PENDING + " = 0"
                + " AND (" + MediaStore.Audio.Media.RELATIVE_PATH + " IS NULL OR ("
                + MediaStore.Audio.Media.RELATIVE_PATH + " NOT LIKE '%Voice Notes%' AND "
                + MediaStore.Audio.Media.RELATIVE_PATH + " NOT LIKE '%Recordings%' AND "
                + MediaStore.Audio.Media.RELATIVE_PATH + " NOT LIKE '%Call%'))";
        java.util.Set<String> exc = Prefs.excluded(c);
        try (Cursor q = c.getContentResolver().query(base, proj, sel, null, null)) {
            if (q != null) while (q.moveToNext()) {
                String rp = q.getString(7);
                if (rp != null) { boolean skip = false; for (String e : exc) if (rp.startsWith(e)) { skip = true; break; } if (skip) continue; }
                long id = q.getLong(0);
                String title = q.getString(1);
                String artist = q.getString(2);
                String album = q.getString(3);
                if (title == null || title.trim().isEmpty()) title = Loc.s(R.string.untitled);
                if (artist == null || artist.equals("<unknown>")) artist = Loc.s(R.string.unknown_artist);
                if (album == null || album.equals("<unknown>")) album = "";
                Track tr = new Track(id, title.trim(), artist.trim(), album.trim(), q.getLong(4),
                        ContentUris.withAppendedId(base, id), q.getLong(5));
                tr.year = q.getInt(6);
                out.add(tr);
            }
        } catch (Exception ignored) {}
        return out;
    }
}
