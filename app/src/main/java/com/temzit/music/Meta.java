package com.temzit.music;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Tag reader/writer for M4A (MP4), FLAC, OGG (Vorbis/Opus) and WAV. MP3 lives in Id3. */
final class Meta {
    private static final Charset U8 = Charset.forName("UTF-8");
    private static final Charset L1 = Charset.forName("ISO-8859-1");
    private static final int MAX = 48 * 1024 * 1024;

    // ---------- helpers ----------
    static byte[] rd(FileChannel ch, long pos, int len) throws IOException {
        if (len < 0 || len > MAX) throw new IOException("big");
        ByteBuffer b = ByteBuffer.allocate(len);
        long p = pos;
        while (b.hasRemaining()) {
            int k = ch.read(b, p);
            if (k < 0) throw new EOFException();
            p += k;
        }
        return b.array();
    }

    static void copy(FileChannel ch, long pos, long len, OutputStream out) throws IOException {
        byte[] buf = new byte[64 * 1024];
        while (len > 0) {
            int want = (int) Math.min(buf.length, len);
            ByteBuffer b = ByteBuffer.wrap(buf, 0, want);
            int k = ch.read(b, pos);
            if (k <= 0) throw new EOFException();
            out.write(buf, 0, k);
            pos += k; len -= k;
        }
    }

    private static int be32(byte[] b, int o) { return ((b[o] & 255) << 24) | ((b[o + 1] & 255) << 16) | ((b[o + 2] & 255) << 8) | (b[o + 3] & 255); }
    private static int le32(byte[] b, int o) { return (b[o] & 255) | ((b[o + 1] & 255) << 8) | ((b[o + 2] & 255) << 16) | ((b[o + 3] & 255) << 24); }
    private static void w32(ByteArrayOutputStream o, int v) { o.write(v >>> 24); o.write(v >>> 16); o.write(v >>> 8); o.write(v); }
    private static void wl32(ByteArrayOutputStream o, int v) { o.write(v); o.write(v >>> 8); o.write(v >>> 16); o.write(v >>> 24); }
    private static void put32(byte[] b, int o, int v) { b[o] = (byte) (v >>> 24); b[o + 1] = (byte) (v >>> 16); b[o + 2] = (byte) (v >>> 8); b[o + 3] = (byte) v; }

    /** Returns mp3, m4a, flac, ogg, wav or "" from the first bytes of the file. */
    static String sniff(FileChannel ch) {
        try {
            byte[] h = rd(ch, 0, 12);
            if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') return "mp3";
            if ((h[0] & 255) == 0xFF && (h[1] & 0xE0) == 0xE0) return "mp3";
            if (h[0] == 'f' && h[1] == 'L' && h[2] == 'a' && h[3] == 'C') return "flac";
            if (h[0] == 'O' && h[1] == 'g' && h[2] == 'g' && h[3] == 'S') return "ogg";
            if (h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F' && h[8] == 'W') return "wav";
            if (h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') return "m4a";
        } catch (Exception ignored) {}
        return "";
    }

    static boolean rich(String kind) { return kind.equals("mp3") || kind.equals("m4a") || kind.equals("flac") || kind.equals("ogg"); }

    static Id3.Tag read(FileChannel ch, String kind) throws IOException {
        switch (kind) {
            case "m4a": return readMp4(ch);
            case "flac": return readFlac(ch);
            case "ogg": return readOgg(ch);
            case "wav": return readWav(ch);
        }
        return new Id3.Tag();
    }

    static void write(File src, OutputStream out, String kind, Id3.Tag n) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(src, "r"); FileChannel ch = raf.getChannel()) {
            switch (kind) {
                case "m4a": writeMp4(ch, out, n); break;
                case "flac": writeFlac(ch, out, n); break;
                case "ogg": writeOgg(ch, out, n); break;
                case "wav": writeWav(ch, out, n); break;
                default: throw new IOException("kind");
            }
        }
        out.flush();
    }

    // ---------- picture block (FLAC / Ogg) ----------
    private static byte[] pictureBlock(byte[] img, String mime) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        w32(o, 3);
        byte[] m = mime.getBytes(L1);
        w32(o, m.length); o.write(m, 0, m.length);
        w32(o, 0);
        w32(o, 0); w32(o, 0); w32(o, 0); w32(o, 0);
        w32(o, img.length); o.write(img, 0, img.length);
        return o.toByteArray();
    }

    private static final int MAX_PIC = 16 * 1024 * 1024;

    private static void readPicture(byte[] d, Id3.Tag t) {
        try {
            int p = 4;
            if (d.length < p + 4) return;
            int ml = be32(d, p); p += 4;
            if (ml < 0 || ml > d.length - p) return;
            String mime = new String(d, p, ml, L1); p += ml;
            if (d.length < p + 4) return;
            int dl = be32(d, p); p += 4;
            if (dl < 0 || dl > d.length - p - 16) return;
            p += dl + 16;
            if (d.length < p + 4) return;
            int il = be32(d, p); p += 4;
            if (il <= 0 || il > MAX_PIC || il > d.length - p) return; // a broken length must not allocate gigabytes
            byte[] img = new byte[il];
            System.arraycopy(d, p, img, 0, il);
            int type = be32(d, 0);
            if (t.cover == null || type == 3) { t.cover = img; t.coverMime = mime.isEmpty() ? "image/jpeg" : mime; }
        } catch (Exception ignored) {}
    }

    // ---------- Vorbis comments ----------
    private static final class Vc {
        String vendor = "LocalMusic";
        List<String> items = new ArrayList<>();
    }

    private static Vc parseVc(byte[] d, int p) {
        Vc v = new Vc();
        try {
            int vl = le32(d, p); p += 4;
            v.vendor = new String(d, p, vl, U8); p += vl;
            int c = le32(d, p); p += 4;
            for (int i = 0; i < c; i++) {
                int l = le32(d, p); p += 4;
                v.items.add(new String(d, p, l, U8)); p += l;
            }
        } catch (Exception ignored) {}
        return v;
    }

    private static String key(String s) { int e = s.indexOf('='); return (e < 0 ? s : s.substring(0, e)).toUpperCase(java.util.Locale.ROOT); }
    private static String val(String s) { int e = s.indexOf('='); return e < 0 ? "" : s.substring(e + 1); }

    private static Id3.Tag tagFromVc(Vc v, Id3.Tag t) {
        for (String s : v.items) {
            String k = key(s), x = val(s);
            if (k.equals("TITLE") && t.title.isEmpty()) t.title = x;
            else if (k.equals("ARTIST") && t.artist.isEmpty()) t.artist = x;
            else if ((k.equals("DATE") || k.equals("YEAR")) && t.year.isEmpty()) t.year = x.length() >= 4 ? x.substring(0, 4) : x;
            else if ((k.equals("LYRICS") || k.equals("UNSYNCEDLYRICS")) && t.lyrics.isEmpty()) t.lyrics = x;
            else if (k.equals("METADATA_BLOCK_PICTURE")) {
                try { readPicture(Base64.getMimeDecoder().decode(x), t); } catch (Exception ignored) {}
            }
        }
        return t;
    }

    private static byte[] buildVc(Vc old, Id3.Tag n, boolean ogg) {
        List<String> out = new ArrayList<>();
        for (String s : old.items) {
            String k = key(s);
            if (k.equals("TITLE") || k.equals("ARTIST") || k.equals("DATE") || k.equals("YEAR") || k.equals("LYRICS") || k.equals("UNSYNCEDLYRICS")) continue;
            if (ogg && n.coverChanged && k.equals("METADATA_BLOCK_PICTURE")) continue;
            out.add(s);
        }
        if (!n.title.trim().isEmpty()) out.add("TITLE=" + n.title.trim());
        if (!n.artist.trim().isEmpty()) out.add("ARTIST=" + n.artist.trim());
        if (!n.year.trim().isEmpty()) out.add("DATE=" + n.year.trim());
        if (!n.lyrics.trim().isEmpty()) out.add("LYRICS=" + n.lyrics.trim().replace("\r\n", "\n"));
        if (ogg && n.coverChanged && n.cover != null && n.cover.length > 0)
            out.add("METADATA_BLOCK_PICTURE=" + Base64.getEncoder().encodeToString(pictureBlock(n.cover, n.coverMime)));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] vd = old.vendor.getBytes(U8);
        wl32(o, vd.length); o.write(vd, 0, vd.length);
        wl32(o, out.size());
        for (String s : out) { byte[] b = s.getBytes(U8); wl32(o, b.length); o.write(b, 0, b.length); }
        return o.toByteArray();
    }

    // ---------- FLAC ----------
    private static final class FBlock { int type; byte[] data; }

    private static List<FBlock> flacBlocks(FileChannel ch, long[] audioStart) throws IOException {
        List<FBlock> l = new ArrayList<>();
        long p = 4, total = 0;
        while (true) {
            if (l.size() >= 128 || total > MAX) throw new IOException("blocks"); // corrupt header: stop instead of eating memory
            byte[] h = rd(ch, p, 4);
            boolean last = (h[0] & 0x80) != 0;
            int len = ((h[1] & 255) << 16) | ((h[2] & 255) << 8) | (h[3] & 255);
            FBlock b = new FBlock();
            b.type = h[0] & 0x7F;
            b.data = rd(ch, p + 4, len);
            total += len;
            l.add(b);
            p += 4 + len;
            if (last) break;
        }
        audioStart[0] = p;
        return l;
    }

    private static Id3.Tag readFlac(FileChannel ch) throws IOException {
        Id3.Tag t = new Id3.Tag();
        for (FBlock b : flacBlocks(ch, new long[1])) {
            if (b.type == 4) tagFromVc(parseVc(b.data, 0), t);
            else if (b.type == 6) readPicture(b.data, t);
        }
        return t;
    }

    private static void flacHead(ByteArrayOutputStream o, int type, boolean last, byte[] d) {
        o.write((last ? 0x80 : 0) | type);
        o.write(d.length >>> 16); o.write(d.length >>> 8); o.write(d.length);
        o.write(d, 0, d.length);
    }

    private static void writeFlac(FileChannel ch, OutputStream out, Id3.Tag n) throws IOException {
        long[] as = new long[1];
        List<FBlock> bl = flacBlocks(ch, as);
        Vc vc = new Vc();
        List<FBlock> keep = new ArrayList<>();
        for (FBlock b : bl) {
            if (b.type == 4) vc = parseVc(b.data, 0);
            else if (b.type == 1) continue;
            else if (b.type == 6) { if (!n.coverChanged) keep.add(b); }
            else keep.add(b);
        }
        FBlock cm = new FBlock(); cm.type = 4; cm.data = buildVc(vc, n, false);
        keep.add(cm);
        if (n.coverChanged && n.cover != null && n.cover.length > 0) {
            FBlock pb = new FBlock(); pb.type = 6; pb.data = pictureBlock(n.cover, n.coverMime);
            keep.add(pb);
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write('f'); o.write('L'); o.write('a'); o.write('C');
        for (int i = 0; i < keep.size(); i++) flacHead(o, keep.get(i).type, i == keep.size() - 1, keep.get(i).data);
        out.write(o.toByteArray());
        copy(ch, as[0], ch.size() - as[0], out);
    }

    // ---------- OGG ----------
    private static final int[] CRC = new int[256];
    static {
        for (int i = 0; i < 256; i++) {
            int r = i << 24;
            for (int k = 0; k < 8; k++) r = (r & 0x80000000) != 0 ? (r << 1) ^ 0x04C11DB7 : r << 1;
            CRC[i] = r;
        }
    }

    private static int crc(byte[] d, int len) {
        int c = 0;
        for (int i = 0; i < len; i++) c = (c << 8) ^ CRC[((c >>> 24) ^ (d[i] & 255)) & 255];
        return c;
    }

    private static final class OggHead {
        List<byte[]> packets = new ArrayList<>();
        long next;       // file offset after the header pages
        int pages;       // header pages count
        int serial;
        boolean opus;
    }

    private static OggHead oggHead(FileChannel ch) throws IOException {
        OggHead h = new OggHead();
        long p = 0;
        ByteArrayOutputStream cur = new ByteArrayOutputStream();
        int need = -1;
        boolean open = false;
        while (true) {
            byte[] ph = rd(ch, p, 27);
            if (ph[0] != 'O' || ph[1] != 'g' || ph[2] != 'g' || ph[3] != 'S') throw new IOException("ogg");
            int ns = ph[26] & 255;
            byte[] seg = rd(ch, p + 27, ns);
            int total = 0;
            for (byte b : seg) total += b & 255;
            byte[] data = rd(ch, p + 27 + ns, total);
            if (h.pages == 0) h.serial = le32(ph, 14);
            int off = 0;
            for (int i = 0; i < ns; i++) {
                int l = seg[i] & 255;
                cur.write(data, off, l); off += l;
                open = true;
                if (l < 255) {
                    h.packets.add(cur.toByteArray()); cur.reset(); open = false;
                    if (need < 0) {
                        byte[] f = h.packets.get(0);
                        if (f.length >= 7 && f[0] == 1 && f[1] == 'v') need = 3;
                        else if (f.length >= 8 && f[0] == 'O' && f[1] == 'p' && f[2] == 'u') { need = 2; h.opus = true; }
                        else throw new IOException("codec");
                    }
                }
            }
            p += 27 + ns + total;
            h.pages++;
            if (need > 0 && h.packets.size() >= need) {
                if (open || h.packets.size() > need) throw new IOException("layout");
                h.next = p;
                return h;
            }
            if (h.pages > 64) throw new IOException("long");
        }
    }

    private static Id3.Tag readOgg(FileChannel ch) throws IOException {
        OggHead h = oggHead(ch);
        byte[] c = h.packets.get(1);
        return tagFromVc(parseVc(c, h.opus ? 8 : 7), new Id3.Tag());
    }

    private static void writePage(OutputStream out, byte[] hdr0, int type, long gran, int serial, int seq, byte[] segs, int nseg, byte[] data, int dlen) throws IOException {
        byte[] pg = new byte[27 + nseg + dlen];
        pg[0] = 'O'; pg[1] = 'g'; pg[2] = 'g'; pg[3] = 'S';
        pg[5] = (byte) type;
        for (int i = 0; i < 8; i++) pg[6 + i] = (byte) (gran >>> (8 * i));
        for (int i = 0; i < 4; i++) { pg[14 + i] = (byte) (serial >>> (8 * i)); pg[18 + i] = (byte) (seq >>> (8 * i)); }
        pg[26] = (byte) nseg;
        System.arraycopy(segs, 0, pg, 27, nseg);
        System.arraycopy(data, 0, pg, 27 + nseg, dlen);
        int c = crc(pg, pg.length);
        for (int i = 0; i < 4; i++) pg[22 + i] = (byte) (c >>> (8 * i));
        out.write(pg);
    }

    private static void writeOgg(FileChannel ch, OutputStream out, Id3.Tag n) throws IOException {
        OggHead h = oggHead(ch);
        Vc vc = parseVc(h.packets.get(1), h.opus ? 8 : 7);
        byte[] body = buildVc(vc, n, true);
        ByteArrayOutputStream cp = new ByteArrayOutputStream();
        if (h.opus) { byte[] m = "OpusTags".getBytes(L1); cp.write(m, 0, m.length); }
        else { cp.write(3); byte[] m = "vorbis".getBytes(L1); cp.write(m, 0, m.length); }
        cp.write(body, 0, body.length);
        if (!h.opus) cp.write(1);
        List<byte[]> pk = new ArrayList<>();
        pk.add(cp.toByteArray());
        if (!h.opus) pk.add(h.packets.get(2));
        int seq = 0;
        // identification page
        byte[] id = h.packets.get(0);
        byte[] segs = new byte[255];
        int ns = 0, l = id.length;
        while (l >= 255) { segs[ns++] = (byte) 255; l -= 255; }
        segs[ns++] = (byte) l;
        writePage(out, null, 2, 0, h.serial, seq++, segs, ns, id, id.length);
        // comment (+ setup) pages
        List<byte[]> sd = new ArrayList<>(); // segment data
        List<Boolean> term = new ArrayList<>();
        for (byte[] p : pk) {
            int off = 0;
            while (true) {
                int len = Math.min(255, p.length - off);
                byte[] s = new byte[len];
                System.arraycopy(p, off, s, 0, len);
                sd.add(s); off += len;
                if (len < 255) { term.add(true); break; }
                term.add(false);
                if (off == p.length) { sd.add(new byte[0]); term.add(true); break; }
            }
        }
        int i = 0;
        boolean cont = false;
        while (i < sd.size()) {
            int cnt = Math.min(255, sd.size() - i);
            ByteArrayOutputStream d = new ByteArrayOutputStream();
            byte[] sg = new byte[255];
            for (int k = 0; k < cnt; k++) { byte[] s = sd.get(i + k); sg[k] = (byte) s.length; d.write(s, 0, s.length); }
            boolean lastTerm = term.get(i + cnt - 1);
            byte[] db = d.toByteArray();
            writePage(out, null, cont ? 1 : 0, lastTerm ? 0 : -1L, h.serial, seq++, sg, cnt, db, db.length);
            cont = !lastTerm;
            i += cnt;
        }
        // the rest: renumber and re-checksum
        long p = h.next, size = ch.size();
        while (p < size) {
            byte[] ph = rd(ch, p, 27);
            int nseg = ph[26] & 255;
            byte[] sgm = rd(ch, p + 27, nseg);
            int total = 0;
            for (byte b : sgm) total += b & 255;
            byte[] pg = rd(ch, p, 27 + nseg + total);
            for (int k = 0; k < 4; k++) { pg[18 + k] = (byte) (seq >>> (8 * k)); pg[22 + k] = 0; }
            seq++;
            int c = crc(pg, pg.length);
            for (int k = 0; k < 4; k++) pg[22 + k] = (byte) (c >>> (8 * k));
            out.write(pg);
            p += pg.length;
        }
    }

    // ---------- MP4 ----------
    private static byte[] box(String type, byte[] content) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        w32(o, content.length + 8);
        o.write(type.getBytes(L1), 0, 4);
        o.write(content, 0, content.length);
        return o.toByteArray();
    }

    private static byte[] box4(byte[] type, byte[] content) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        w32(o, content.length + 8);
        o.write(type, 0, 4);
        o.write(content, 0, content.length);
        return o.toByteArray();
    }

    private static byte[] dataBox(int flags, byte[] payload) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        w32(o, flags); w32(o, 0);
        o.write(payload, 0, payload.length);
        return box("data", o.toByteArray());
    }

    private static final byte[] T_NAM = {(byte) 0xA9, 'n', 'a', 'm'}, T_ART = {(byte) 0xA9, 'A', 'R', 'T'},
            T_DAY = {(byte) 0xA9, 'd', 'a', 'y'}, T_LYR = {(byte) 0xA9, 'l', 'y', 'r'}, T_COVR = {'c', 'o', 'v', 'r'};

    private static boolean same(byte[] b, int o, byte[] t) { return b[o] == t[0] && b[o + 1] == t[1] && b[o + 2] == t[2] && b[o + 3] == t[3]; }

    private static boolean same(byte[] b, int o, String t) { return same(b, o, t.getBytes(L1)); }

    /** Finds a child box inside body[from..]; returns {offset, size} or null. */
    private static int[] child(byte[] body, int from, String type) {
        int p = from;
        while (p + 8 <= body.length) {
            int sz = be32(body, p);
            if (sz < 8 || p + sz > body.length) return null;
            if (same(body, p + 4, type)) return new int[]{p, sz};
            p += sz;
        }
        return null;
    }

    private interface Edit { byte[] apply(byte[] content); }

    private static byte[] editChild(byte[] body, int from, String type, Edit e, byte[] dflt) {
        int[] c = child(body, from, type);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (c == null) {
            o.write(body, 0, body.length);
            byte[] nb = box(type, e.apply(dflt));
            o.write(nb, 0, nb.length);
        } else {
            o.write(body, 0, c[0]);
            byte[] nb = box(type, e.apply(java.util.Arrays.copyOfRange(body, c[0] + 8, c[0] + c[1])));
            o.write(nb, 0, nb.length);
            o.write(body, c[0] + c[1], body.length - c[0] - c[1]);
        }
        return o.toByteArray();
    }

    private static byte[] editIlst(byte[] il, Id3.Tag n) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int p = 0;
        while (p + 8 <= il.length) {
            int sz = be32(il, p);
            if (sz < 8 || p + sz > il.length) break;
            boolean drop = same(il, p + 4, T_NAM) || same(il, p + 4, T_ART) || same(il, p + 4, T_DAY) || same(il, p + 4, T_LYR)
                    || (n.coverChanged && same(il, p + 4, T_COVR));
            if (!drop) o.write(il, p, sz);
            p += sz;
        }
        byte[] b;
        if (!n.title.trim().isEmpty()) { b = box4(T_NAM, dataBox(1, n.title.trim().getBytes(U8))); o.write(b, 0, b.length); }
        if (!n.artist.trim().isEmpty()) { b = box4(T_ART, dataBox(1, n.artist.trim().getBytes(U8))); o.write(b, 0, b.length); }
        if (!n.year.trim().isEmpty()) { b = box4(T_DAY, dataBox(1, n.year.trim().getBytes(U8))); o.write(b, 0, b.length); }
        if (!n.lyrics.trim().isEmpty()) { b = box4(T_LYR, dataBox(1, n.lyrics.trim().replace("\r\n", "\n").getBytes(U8))); o.write(b, 0, b.length); }
        if (n.coverChanged && n.cover != null && n.cover.length > 0) {
            boolean png = n.coverMime != null && n.coverMime.contains("png");
            b = box4(T_COVR, dataBox(png ? 14 : 13, n.cover)); o.write(b, 0, b.length);
        }
        return o.toByteArray();
    }

    private static byte[] newMeta() {
        ByteArrayOutputStream h = new ByteArrayOutputStream();
        w32(h, 0); w32(h, 0);
        byte[] t = "mdir".getBytes(L1); h.write(t, 0, 4);
        t = "appl".getBytes(L1); h.write(t, 0, 4);
        w32(h, 0); w32(h, 0); h.write(0);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        w32(o, 0);
        byte[] hb = box("hdlr", h.toByteArray());
        o.write(hb, 0, hb.length);
        return o.toByteArray();
    }

    private static byte[] editMoov(byte[] moovBody, final Id3.Tag n) {
        return editChild(moovBody, 0, "udta", udta -> editChild(udta, 0, "meta", meta ->
                editChild(meta, 4, "ilst", il -> editIlst(il, n), new byte[0]), newMeta()), new byte[0]);
    }

    private static void shiftOffsets(byte[] b, int from, int to, long delta, long threshold) {
        int p = from;
        while (p + 8 <= to) {
            int sz = be32(b, p);
            if (sz < 8 || p + sz > to) return;
            if (same(b, p + 4, "trak") || same(b, p + 4, "mdia") || same(b, p + 4, "minf") || same(b, p + 4, "stbl")) {
                shiftOffsets(b, p + 8, p + sz, delta, threshold);
            } else if (same(b, p + 4, "stco")) {
                int c = be32(b, p + 12);
                for (int i = 0; i < c; i++) {
                    int o = p + 16 + i * 4;
                    long v = be32(b, o) & 0xFFFFFFFFL;
                    if (v >= threshold) put32(b, o, (int) (v + delta));
                }
            } else if (same(b, p + 4, "co64")) {
                int c = be32(b, p + 12);
                for (int i = 0; i < c; i++) {
                    int o = p + 16 + i * 8;
                    long v = ((be32(b, o) & 0xFFFFFFFFL) << 32) | (be32(b, o + 4) & 0xFFFFFFFFL);
                    if (v >= threshold) { v += delta; put32(b, o, (int) (v >>> 32)); put32(b, o + 4, (int) v); }
                }
            }
            p += sz;
        }
    }

    private static long[] topBox(FileChannel ch, long p) throws IOException {
        byte[] h = rd(ch, p, 8);
        long sz = be32(h, 0) & 0xFFFFFFFFL;
        if (sz == 1) { byte[] x = rd(ch, p + 8, 8); sz = ((be32(x, 0) & 0xFFFFFFFFL) << 32) | (be32(x, 4) & 0xFFFFFFFFL); }
        else if (sz == 0) sz = ch.size() - p;
        return new long[]{sz, be32(h, 4)};
    }

    private static final int MOOV = 0x6d6f6f76;

    private static Id3.Tag readMp4(FileChannel ch) throws IOException {
        Id3.Tag t = new Id3.Tag();
        long p = 0, size = ch.size();
        while (p + 8 <= size) {
            long[] b = topBox(ch, p);
            if (b[0] < 8) break;
            if (b[1] == MOOV) {
                byte[] moov = rd(ch, p + 8, (int) (b[0] - 8));
                int[] u = child(moov, 0, "udta");
                if (u == null) return t;
                byte[] udta = java.util.Arrays.copyOfRange(moov, u[0] + 8, u[0] + u[1]);
                int[] m = child(udta, 0, "meta");
                if (m == null) return t;
                byte[] meta = java.util.Arrays.copyOfRange(udta, m[0] + 8, m[0] + m[1]);
                int[] il = child(meta, 4, "ilst");
                if (il == null) return t;
                int q = il[0] + 8, end = il[0] + il[1];
                while (q + 8 <= end) {
                    int sz = be32(meta, q);
                    if (sz < 8 || q + sz > end) break;
                    int d = q + 8;
                    if (d + 16 <= q + sz && same(meta, d + 4, "data")) {
                        int flags = be32(meta, d + 8);
                        byte[] pay = java.util.Arrays.copyOfRange(meta, d + 16, q + sz);
                        if (same(meta, q + 4, T_NAM)) t.title = new String(pay, U8);
                        else if (same(meta, q + 4, T_ART)) t.artist = new String(pay, U8);
                        else if (same(meta, q + 4, T_DAY)) { String s = new String(pay, U8); t.year = s.length() >= 4 ? s.substring(0, 4) : s; }
                        else if (same(meta, q + 4, T_LYR)) t.lyrics = new String(pay, U8);
                        else if (same(meta, q + 4, T_COVR)) { t.cover = pay; t.coverMime = (flags & 0xFFFFFF) == 14 ? "image/png" : "image/jpeg"; }
                    }
                    q += sz;
                }
                return t;
            }
            p += b[0];
        }
        return t;
    }

    private static void writeMp4(FileChannel ch, OutputStream out, Id3.Tag n) throws IOException {
        long size = ch.size();
        long moovPos = -1, moovLen = 0, mdatPos = Long.MAX_VALUE;
        long p = 0;
        while (p + 8 <= size) {
            long[] b = topBox(ch, p);
            if (b[0] < 8) break;
            if (b[1] == MOOV && moovPos < 0) { moovPos = p; moovLen = b[0]; }
            if (b[1] == 0x6d646174 && mdatPos == Long.MAX_VALUE) mdatPos = p;
            p += b[0];
        }
        if (moovPos < 0) throw new IOException("moov");
        byte[] moov = rd(ch, moovPos + 8, (int) (moovLen - 8));
        byte[] nb = editMoov(moov, n);
        byte[] full = box("moov", nb);
        long delta = full.length - moovLen;
        if (delta != 0 && moovPos < mdatPos) shiftOffsets(full, 8, full.length, delta, moovPos + moovLen);
        copy(ch, 0, moovPos, out);
        out.write(full);
        copy(ch, moovPos + moovLen, size - moovPos - moovLen, out);
    }

    // ---------- WAV (LIST INFO, text only) ----------
    private static Id3.Tag readWav(FileChannel ch) throws IOException {
        Id3.Tag t = new Id3.Tag();
        long p = 12, size = ch.size();
        while (p + 8 <= size) {
            byte[] h = rd(ch, p, 8);
            long sz = le32(h, 4) & 0xFFFFFFFFL;
            if (same(h, 0, "LIST") && sz >= 4 && sz < MAX) {
                byte[] d = rd(ch, p + 8, (int) sz);
                if (same(d, 0, "INFO")) {
                    int q = 4;
                    while (q + 8 <= d.length) {
                        int l = le32(d, q + 4);
                        if (l < 0 || q + 8 + l > d.length) break;
                        String s = new String(d, q + 8, l, U8);
                        int z = s.indexOf(0); if (z >= 0) s = s.substring(0, z);
                        if (same(d, q, "INAM")) t.title = s;
                        else if (same(d, q, "IART")) t.artist = s;
                        else if (same(d, q, "ICRD")) t.year = s.length() >= 4 ? s.substring(0, 4) : s;
                        q += 8 + l + (l & 1);
                    }
                }
            }
            p += 8 + sz + (sz & 1);
        }
        return t;
    }

    private static void info(ByteArrayOutputStream o, String id, String v) {
        if (v.trim().isEmpty()) return;
        byte[] b = v.trim().getBytes(U8);
        byte[] t = id.getBytes(L1); o.write(t, 0, 4);
        wl32(o, b.length + 1);
        o.write(b, 0, b.length); o.write(0);
        if (((b.length + 1) & 1) != 0) o.write(0);
    }

    private static void writeWav(FileChannel ch, OutputStream out, Id3.Tag n) throws IOException {
        long size = ch.size();
        ByteArrayOutputStream li = new ByteArrayOutputStream();
        byte[] t = "INFO".getBytes(L1); li.write(t, 0, 4);
        info(li, "INAM", n.title); info(li, "IART", n.artist); info(li, "ICRD", n.year);
        ByteArrayOutputStream list = new ByteArrayOutputStream();
        if (li.size() > 4) {
            t = "LIST".getBytes(L1); list.write(t, 0, 4);
            wl32(list, li.size());
            list.write(li.toByteArray(), 0, li.size());
        }
        List<long[]> keep = new ArrayList<>();
        long p = 12;
        while (p + 8 <= size) {
            byte[] h = rd(ch, p, 8);
            long sz = le32(h, 4) & 0xFFFFFFFFL;
            long tot = Math.min(8 + sz + (sz & 1), size - p);
            boolean drop = false;
            if (same(h, 0, "LIST") && sz >= 4) { byte[] f = rd(ch, p + 8, 4); drop = same(f, 0, "INFO"); }
            if (!drop) keep.add(new long[]{p, tot});
            p += tot;
        }
        long total = 12 + list.size();
        for (long[] k : keep) total += k[1];
        byte[] hd = rd(ch, 0, 12);
        hd[4] = (byte) (total - 8); hd[5] = (byte) ((total - 8) >>> 8); hd[6] = (byte) ((total - 8) >>> 16); hd[7] = (byte) ((total - 8) >>> 24);
        out.write(hd);
        for (long[] k : keep) copy(ch, k[0], k[1], out);
        out.write(list.toByteArray());
    }
}
