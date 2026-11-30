package com.temzit.music;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.util.Size;

final class ArtLoader {
    /** Tracks whose tags were edited in this session: read the cover from the file, not the system cache. */
    static final java.util.Set<Long> fresh = new java.util.HashSet<>();

    static Bitmap load(Context c, Track t, int px) {
        if (!fresh.contains(t.id)) try {
            return c.getContentResolver().loadThumbnail(t.uri, new Size(px, px), null);
        } catch (Exception ignored) {}
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(c, t.uri);
            byte[] d = r.getEmbeddedPicture();
            if (d != null) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
                int s = 1;
                while (o.outWidth / (s * 2) >= px) s *= 2;
                o = new android.graphics.BitmapFactory.Options();
                o.inSampleSize = s;
                return android.graphics.BitmapFactory.decodeByteArray(d, 0, d.length, o);
            }
        } catch (Exception ignored) {
        } finally { try { r.release(); } catch (Exception ignored) {} }
        return null;
    }
}
