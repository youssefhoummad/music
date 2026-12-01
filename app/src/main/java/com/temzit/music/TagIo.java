package com.temzit.music;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Reads and writes the tags of the playing file. MP3: tags inside the file. Other types: library entry only. */
final class TagIo {
    static final class Info {
        boolean mp3;          // true when cover and lyrics can be written into the file
        String kind = "";     // mp3, m4a, flac, ogg, wav or empty
        String title = "", artist = "", year = "", lyrics = "";
        byte[] cover;
        String coverMime = "image/jpeg";
    }

    static Info read(Context c, Track t) {
        Info i = new Info();
        i.title = t.title;
        i.artist = t.artist.equals(Loc.s(R.string.unknown_artist)) ? "" : t.artist;
        i.year = t.year > 0 ? String.valueOf(t.year) : "";
        try (android.os.ParcelFileDescriptor pfd = c.getContentResolver().openFileDescriptor(t.uri, "r");
             FileInputStream fin = new FileInputStream(pfd.getFileDescriptor());
             java.nio.channels.FileChannel ch = fin.getChannel()) {
            i.kind = Meta.sniff(ch);
            i.mp3 = Meta.rich(i.kind);
            Id3.Tag p = null;
            if (i.kind.equals("mp3")) {
                try (InputStream in = c.getContentResolver().openInputStream(t.uri)) { p = Id3.parse(in).tag; }
            } else if (!i.kind.isEmpty()) p = Meta.read(ch, i.kind);
            if (p != null) {
                if (!p.title.isEmpty()) i.title = p.title;
                i.artist = p.artist;
                if (!p.year.isEmpty()) i.year = p.year;
                i.lyrics = p.lyrics;
                i.cover = p.cover;
                i.coverMime = p.coverMime;
            }
        } catch (Exception ignored) {}
        return i;
    }

    private static String readTitle(Context c, Uri u, String kind) {
        try {
            if (kind.equals("mp3")) {
                try (InputStream in = c.getContentResolver().openInputStream(u)) { return Id3.parse(in).tag.title; }
            }
            try (android.os.ParcelFileDescriptor pfd = c.getContentResolver().openFileDescriptor(u, "r");
                 FileInputStream fin = new FileInputStream(pfd.getFileDescriptor());
                 java.nio.channels.FileChannel ch = fin.getChannel()) {
                return Meta.read(ch, kind).title;
            }
        } catch (Exception e) { return null; }
    }

    private static String readTitleFile(File f, String kind) {
        try {
            if (kind.equals("mp3")) { try (FileInputStream in = new FileInputStream(f)) { return Id3.parse(in).tag.title; } }
            try (java.io.RandomAccessFile r = new java.io.RandomAccessFile(f, "r"); java.nio.channels.FileChannel ch = r.getChannel()) {
                return Meta.read(ch, kind).title;
            }
        } catch (Exception e) { return null; }
    }

    private static void pipe(InputStream in, OutputStream out) throws java.io.IOException {
        byte[] b = new byte[64 * 1024];
        int k;
        while ((k = in.read(b)) > 0) out.write(b, 0, k);
    }

    /** Returns null on success, or an error message. Needs write access to the uri to be granted already. */
    static String save(Context c, Track t, String kind, Id3.Tag n) {
        android.content.ContentResolver cr = c.getContentResolver();
        boolean inFile = !kind.isEmpty();
        if (inFile) {
            File backup = null, tmp = null;
            try {
                backup = File.createTempFile("tagbak", ".bin", c.getCacheDir());
                tmp = File.createTempFile("tagnew", ".bin", c.getCacheDir());
                try (InputStream in = cr.openInputStream(t.uri); FileOutputStream o = new FileOutputStream(backup)) { pipe(in, o); }
                try (OutputStream o = new java.io.BufferedOutputStream(new FileOutputStream(tmp), 64 * 1024)) {
                    if (kind.equals("mp3")) {
                        Id3.Parsed old;
                        try (FileInputStream in = new FileInputStream(backup)) { old = Id3.parse(in); }
                        Id3.write(backup, o, old, n);
                    } else Meta.write(backup, o, kind, n);
                }
                String chk = readTitleFile(tmp, kind);
                if (chk == null || !chk.equals(n.title.trim())) return Loc.s(R.string.save_failed_unchanged);
                boolean ok;
                try {
                    try (InputStream in = new FileInputStream(tmp); OutputStream out = cr.openOutputStream(t.uri, "wt")) { pipe(in, out); }
                    long len = -1;
                    try (android.os.ParcelFileDescriptor pfd = cr.openFileDescriptor(t.uri, "r")) { len = pfd.getStatSize(); }
                    String after = readTitle(c, t.uri, kind);
                    ok = len == tmp.length() && after != null && after.equals(n.title.trim());
                } catch (Exception e) { ok = false; }
                if (!ok) {
                    try (OutputStream out = cr.openOutputStream(t.uri, "wt"); FileInputStream in = new FileInputStream(backup)) { pipe(in, out); } catch (Exception ignored) {}
                    return Loc.s(R.string.save_failed_restored);
                }
            } catch (Exception e) {
                return Loc.s(R.string.save_failed);
            } catch (OutOfMemoryError e) {
                return Loc.s(R.string.file_too_big);
            } finally {
                if (backup != null) backup.delete();
                if (tmp != null) tmp.delete();
            }
        }
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Audio.Media.TITLE, n.title.trim());
            v.put(MediaStore.Audio.Media.ARTIST, n.artist.trim());
            if (!n.year.trim().isEmpty()) { try { v.put(MediaStore.Audio.Media.YEAR, Integer.parseInt(n.year.trim())); } catch (Exception ignored) {} }
            cr.update(t.uri, v, null, null);
        } catch (Exception e) {
            if (!inFile) return Loc.s(R.string.save_failed);
        }
        if (inFile) {
            ArtLoader.fresh.add(t.id);
            try (Cursor q = cr.query(t.uri, new String[]{MediaStore.Audio.Media.DATA}, null, null, null)) {
                if (q != null && q.moveToFirst() && q.getString(0) != null)
                    MediaScannerConnection.scanFile(c, new String[]{q.getString(0)}, null, null);
            } catch (Exception ignored) {}
        }
        return null;
    }
}
