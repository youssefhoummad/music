package com.temzit.music;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/** Minimal ID3v2 (v2.3 / v2.4) reader and writer for MP3 files: title, artist, year, lyrics, cover. */
final class Id3 {
    static final class Tag {
        String title = "", artist = "", year = "", lyrics = "";
        byte[] cover;
        String coverMime = "image/jpeg";
        boolean coverChanged;
    }

    static final class Parsed {
        Tag tag = new Tag();
        int version = 3;          // version used when writing
        long tagSize;             // bytes to skip at the start of the file (0 = no tag)
        final List<byte[]> others = new ArrayList<>(); // untouched frames (header + body)
        final List<byte[]> oldPics = new ArrayList<>(); // original cover frames
    }

    private static final Charset L1 = Charset.forName("ISO-8859-1");
    private static final Charset U16 = Charset.forName("UTF-16");
    private static final Charset U16LE = Charset.forName("UTF-16LE");
    private static final Charset U16BE = Charset.forName("UTF-16BE");
    private static final Charset U8 = Charset.forName("UTF-8");

    private static void readFully(InputStream in, byte[] b) throws IOException {
        int o = 0;
        while (o < b.length) {
            int n = in.read(b, o, b.length - o);
            if (n < 0) throw new IOException("short");
            o += n;
        }
    }

    private static int synchsafe(byte[] b, int o) {
        return ((b[o] & 0x7F) << 21) | ((b[o + 1] & 0x7F) << 14) | ((b[o + 2] & 0x7F) << 7) | (b[o + 3] & 0x7F);
    }

    private static int be32(byte[] b, int o) {
        return ((b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16) | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    /** Reads only the tag at the start of the stream. */
    static Parsed parse(InputStream in) throws IOException {
        Parsed p = new Parsed();
        byte[] h = new byte[10];
        try { readFully(in, h); } catch (IOException e) { return p; }
        if (h[0] != 'I' || h[1] != 'D' || h[2] != '3') return p;
        int ver = h[3] & 0xFF, flags = h[5] & 0xFF;
        int size = synchsafe(h, 6);
        if (size < 0 || size > 64 * 1024 * 1024) return p;
        p.tagSize = 10L + size + ((flags & 0x10) != 0 && ver == 4 ? 10 : 0);
        byte[] body = new byte[size];
        readFully(in, body);
        if (ver != 3 && ver != 4) { p.version = 3; return p; } // v2.2 etc.: old frames are dropped
        p.version = ver;
        if ((flags & 0x80) != 0) body = deUnsync(body);
        int pos = 0;
        if ((flags & 0x40) != 0 && body.length >= 4) { // extended header
            int es = ver == 4 ? synchsafe(body, 0) : be32(body, 0) + 4;
            if (es > 0 && es < body.length) pos = es;
        }
        while (pos + 10 <= body.length) {
            if (body[pos] == 0) break;
            String id = new String(body, pos, 4, L1);
            int fs = ver == 4 ? synchsafe(body, pos + 4) : be32(body, pos + 4);
            int f1 = body[pos + 8] & 0xFF, f2 = body[pos + 9] & 0xFF;
            if (fs < 0 || pos + 10 + fs > body.length) break;
            byte[] data = new byte[fs];
            System.arraycopy(body, pos + 10, data, 0, fs);
            boolean plain = f2 == 0; // no compression, encryption, grouping or per-frame unsync
            if (ver == 4 && f2 == 0x01) plain = false;
            if (id.equals("TIT2")) { p.tag.title = text(data, 0); }
            else if (id.equals("TPE1")) { p.tag.artist = text(data, 0); }
            else if (id.equals("TYER") || id.equals("TDRC")) {
                String y = text(data, 0).trim();
                if (y.length() >= 4 && p.tag.year.isEmpty()) p.tag.year = y.substring(0, 4);
            } else if (id.equals("USLT")) { if (plain && p.tag.lyrics.isEmpty()) p.tag.lyrics = lyrics(data); }
            else if (id.equals("APIC")) {
                byte[] raw = new byte[10 + fs];
                System.arraycopy(body, pos, raw, 0, 10 + fs);
                if (plain) { p.oldPics.add(raw); readPic(data, p.tag); }
            } else if (plain) {
                byte[] raw = new byte[10 + fs];
                System.arraycopy(body, pos, raw, 0, 10 + fs);
                p.others.add(raw);
            }
            pos += 10 + fs;
        }
        return p;
    }

    private static byte[] deUnsync(byte[] b) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(b.length);
        for (int i = 0; i < b.length; i++) {
            o.write(b[i]);
            if ((b[i] & 0xFF) == 0xFF && i + 1 < b.length && b[i + 1] == 0) i++;
        }
        return o.toByteArray();
    }

    private static Charset cs(int enc, byte[] d, int off) {
        switch (enc) {
            case 1: return U16;
            case 2: return U16BE;
            case 3: return U8;
            default: return L1;
        }
    }

    private static String text(byte[] d, int off) {
        if (d.length <= off + 1) return "";
        int enc = d[off] & 0xFF;
        String s = decode(d, off + 1, d.length - (off + 1), enc);
        int z = s.indexOf('\0');
        return (z >= 0 ? s.substring(0, z) : s).trim();
    }

    private static String decode(byte[] d, int o, int len, int enc) {
        if (len <= 0) return "";
        if (enc == 1) {
            if (len >= 2) {
                int a = d[o] & 0xFF, b = d[o + 1] & 0xFF;
                if (a == 0xFF && b == 0xFE) return new String(d, o + 2, len - 2, U16LE);
                if (a == 0xFE && b == 0xFF) return new String(d, o + 2, len - 2, U16BE);
            }
            return new String(d, o, len, U16LE);
        }
        return new String(d, o, len, cs(enc, d, o));
    }

    /** End of a terminated string starting at o (returns index after the terminator). */
    private static int skipString(byte[] d, int o, int enc) {
        if (enc == 1 || enc == 2) {
            while (o + 1 < d.length) { if (d[o] == 0 && d[o + 1] == 0) return o + 2; o += 2; }
            return d.length;
        }
        while (o < d.length) { if (d[o] == 0) return o + 1; o++; }
        return d.length;
    }

    private static String lyrics(byte[] d) {
        if (d.length < 5) return "";
        int enc = d[0] & 0xFF;
        int o = skipString(d, 4, enc);
        if (o >= d.length) return "";
        String s = decode(d, o, d.length - o, enc);
        return s.replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private static void readPic(byte[] d, Tag t) {
        if (d.length < 4) return;
        int enc = d[0] & 0xFF;
        int o = 1;
        int e = o;
        while (e < d.length && d[e] != 0) e++;
        String mime = new String(d, o, e - o, L1);
        o = e + 1;
        if (o >= d.length) return;
        int type = d[o] & 0xFF;
        o++;
        o = skipString(d, o, enc);
        if (o >= d.length) return;
        if (t.cover != null && type != 3) return; // prefer the front cover
        byte[] img = new byte[d.length - o];
        System.arraycopy(d, o, img, 0, img.length);
        t.cover = img;
        t.coverMime = mime.isEmpty() || mime.equals("image/jpg") ? "image/jpeg" : mime;
    }

    // ---------- writing ----------
    private static void put32(ByteArrayOutputStream o, int v, boolean sync) {
        if (sync) { o.write((v >> 21) & 0x7F); o.write((v >> 14) & 0x7F); o.write((v >> 7) & 0x7F); o.write(v & 0x7F); }
        else { o.write(v >>> 24); o.write(v >> 16); o.write(v >> 8); o.write(v); }
    }

    private static void frame(ByteArrayOutputStream o, String id, byte[] data, int ver) {
        byte[] idb = id.getBytes(L1);
        o.write(idb, 0, 4);
        put32(o, data.length, ver == 4);
        o.write(0); o.write(0);
        o.write(data, 0, data.length);
    }

    private static byte[] utf16(String s) {
        byte[] b = s.getBytes(U16LE);
        byte[] r = new byte[b.length + 2];
        r[0] = (byte) 0xFF; r[1] = (byte) 0xFE;
        System.arraycopy(b, 0, r, 2, b.length);
        return r;
    }

    private static byte[] textFrame(String s) {
        byte[] t = utf16(s);
        byte[] d = new byte[t.length + 1];
        d[0] = 1;
        System.arraycopy(t, 0, d, 1, t.length);
        return d;
    }

    /** Builds the complete new tag (header + frames). */
    static byte[] build(Parsed old, Tag n) {
        int ver = old.version == 4 ? 4 : 3;
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        for (byte[] raw : old.others) {
            String id = new String(raw, 0, 4, L1);
            if (id.equals("TIT2") || id.equals("TPE1") || id.equals("TYER") || id.equals("TDRC") || id.equals("USLT")) continue;
            f.write(raw, 0, raw.length);
        }
        if (!n.coverChanged) for (byte[] raw : old.oldPics) f.write(raw, 0, raw.length);
        if (!n.title.trim().isEmpty()) frame(f, "TIT2", textFrame(n.title.trim()), ver);
        if (!n.artist.trim().isEmpty()) frame(f, "TPE1", textFrame(n.artist.trim()), ver);
        if (!n.year.trim().isEmpty()) frame(f, ver == 4 ? "TDRC" : "TYER", textFrame(n.year.trim()), ver);
        if (!n.lyrics.trim().isEmpty()) {
            ByteArrayOutputStream u = new ByteArrayOutputStream();
            u.write(1);
            u.write('a'); u.write('r'); u.write('a');
            u.write(0xFF); u.write(0xFE); u.write(0); u.write(0); // empty descriptor
            byte[] t = utf16(n.lyrics.trim().replace("\r\n", "\n"));
            u.write(t, 0, t.length);
            frame(f, "USLT", u.toByteArray(), ver);
        }
        if (n.coverChanged && n.cover != null && n.cover.length > 0) {
            ByteArrayOutputStream a = new ByteArrayOutputStream();
            a.write(0);
            byte[] m = n.coverMime.getBytes(L1);
            a.write(m, 0, m.length);
            a.write(0);
            a.write(3);
            a.write(0);
            a.write(n.cover, 0, n.cover.length);
            frame(f, "APIC", a.toByteArray(), ver);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write('I'); out.write('D'); out.write('3');
        out.write(ver); out.write(0); out.write(0);
        put32(out, f.size(), true);
        byte[] fb = f.toByteArray();
        out.write(fb, 0, fb.length);
        return out.toByteArray();
    }

    /** Writes new tag, then the audio part of src (skipping the old tag). */
    static void write(java.io.File src, OutputStream out, Parsed old, Tag n) throws IOException {
        byte[] tag = build(old, n);
        out.write(tag);
        try (java.io.FileInputStream in = new java.io.FileInputStream(src)) {
            long skip = old.tagSize;
            while (skip > 0) { long s = in.skip(skip); if (s <= 0) break; skip -= s; }
            byte[] buf = new byte[64 * 1024];
            int n2;
            while ((n2 = in.read(buf)) > 0) out.write(buf, 0, n2);
        }
        out.flush();
    }
}
