package com.temzit.music;

import android.content.Context;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;

/** Listening history kept on the device: last played, play counts and saved positions of long files. */
final class Stats {
    static final long LONG_MS = 10 * 60 * 1000L;
    private static final HashMap<Long, Integer> count = new HashMap<>();
    private static final HashMap<Long, Long> last = new HashMap<>();
    private static final LinkedHashMap<Long, Long> pos = new LinkedHashMap<>();
    private static Context app;
    private static boolean loaded;

    static synchronized void load(Context c) {
        if (loaded) return;
        loaded = true;
        app = c.getApplicationContext();
        try {
            JSONObject o = new JSONObject(Prefs.sp(app).getString("stats", "{}"));
            JSONObject a = o.optJSONObject("c"), b = o.optJSONObject("l"), d = o.optJSONObject("p");
            if (a != null) for (java.util.Iterator<String> it = a.keys(); it.hasNext(); ) { String k = it.next(); count.put(Long.parseLong(k), a.getInt(k)); }
            if (b != null) for (java.util.Iterator<String> it = b.keys(); it.hasNext(); ) { String k = it.next(); last.put(Long.parseLong(k), b.getLong(k)); }
            if (d != null) for (java.util.Iterator<String> it = d.keys(); it.hasNext(); ) { String k = it.next(); pos.put(Long.parseLong(k), d.getLong(k)); }
        } catch (Exception ignored) {}
    }

    private static synchronized void save() {
        if (app == null) return;
        try {
            JSONObject o = new JSONObject(), a = new JSONObject(), b = new JSONObject(), d = new JSONObject();
            for (java.util.Map.Entry<Long, Integer> e : count.entrySet()) a.put(String.valueOf(e.getKey()), e.getValue());
            for (java.util.Map.Entry<Long, Long> e : last.entrySet()) b.put(String.valueOf(e.getKey()), e.getValue());
            for (java.util.Map.Entry<Long, Long> e : pos.entrySet()) d.put(String.valueOf(e.getKey()), e.getValue());
            o.put("c", a); o.put("l", b); o.put("p", d);
            Prefs.sp(app).edit().putString("stats", o.toString()).apply();
        } catch (Exception ignored) {}
    }

    /** A song started playing. */
    static synchronized void started(long id) {
        last.put(id, System.currentTimeMillis());
        if (last.size() > 150) {
            long oldest = -1, ot = Long.MAX_VALUE;
            for (java.util.Map.Entry<Long, Long> e : last.entrySet()) if (e.getValue() < ot) { ot = e.getValue(); oldest = e.getKey(); }
            last.remove(oldest);
        }
        save();
    }

    /** A song was listened to long enough to count as a play. */
    static synchronized void played(long id) {
        Integer c = count.get(id);
        count.put(id, c == null ? 1 : c + 1);
        save();
    }

    static synchronized List<Long> recent() {
        ArrayList<java.util.Map.Entry<Long, Long>> l = new ArrayList<>(last.entrySet());
        java.util.Collections.sort(l, (x, y) -> Long.compare(y.getValue(), x.getValue()));
        ArrayList<Long> r = new ArrayList<>();
        for (java.util.Map.Entry<Long, Long> e : l) r.add(e.getKey());
        return r;
    }

    static synchronized List<Long> mostPlayed() {
        ArrayList<java.util.Map.Entry<Long, Integer>> l = new ArrayList<>(count.entrySet());
        java.util.Collections.sort(l, (x, y) -> {
            int c = Integer.compare(y.getValue(), x.getValue());
            if (c != 0) return c;
            Long a = last.get(x.getKey()), b = last.get(y.getKey());
            return Long.compare(b == null ? 0 : b, a == null ? 0 : a);
        });
        ArrayList<Long> r = new ArrayList<>();
        for (java.util.Map.Entry<Long, Integer> e : l) if (e.getValue() > 0) r.add(e.getKey());
        return r;
    }

    static synchronized int plays(long id) { Integer c = count.get(id); return c == null ? 0 : c; }

    /** Forgets a deleted song. */
    static synchronized void forget(long id) { count.remove(id); last.remove(id); pos.remove(id); save(); }

    static synchronized long pos(long id) { Long p = pos.get(id); return p == null ? 0 : p; }

    static synchronized void setPos(long id, long ms) {
        pos.remove(id);
        pos.put(id, ms);
        while (pos.size() > 120) { Long k = pos.keySet().iterator().next(); pos.remove(k); }
        save();
    }

    static synchronized void clearPos(long id) { if (pos.remove(id) != null) save(); }
}
