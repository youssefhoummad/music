package com.temzit.music;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Export and import of favorites and playlists as one JSON file. Songs are matched by title, artist and length, not by device ids. */
final class Backup {
    static final class Result { int lists, songs, missing, favs; }

    private static String norm(String s) { return s == null ? "" : s.trim().toLowerCase(Locale.ROOT); }

    private static JSONObject ref(Track t) throws Exception {
        JSONObject o = new JSONObject();
        o.put("t", t.title); o.put("a", t.artist); o.put("d", t.duration / 1000);
        return o;
    }

    static byte[] export(List<Track> tracks) throws Exception {
        HashMap<Long, Track> m = new HashMap<>();
        for (Track t : tracks) m.put(t.id, t);
        JSONObject root = new JSONObject();
        root.put("app", "LocalMusic");
        root.put("version", 1);
        JSONArray f = new JSONArray();
        for (long id : Store.favs) { Track t = m.get(id); if (t != null) f.put(ref(t)); }
        root.put("favs", f);
        JSONArray l = new JSONArray();
        for (Store.Playlist p : Store.lists) {
            JSONObject j = new JSONObject();
            j.put("name", p.name);
            JSONArray a = new JSONArray();
            for (long id : p.ids) { Track t = m.get(id); if (t != null) a.put(ref(t)); }
            j.put("tracks", a);
            l.put(j);
        }
        root.put("lists", l);
        return root.toString(1).getBytes("UTF-8");
    }

    private static Track find(JSONObject o, List<Track> tracks) {
        String t = norm(o.optString("t")), a = norm(o.optString("a"));
        long d = o.optLong("d", -1);
        Track byTitle = null;
        for (Track x : tracks) {
            if (!norm(x.title).equals(t)) continue;
            boolean dur = d < 0 || Math.abs(x.duration / 1000 - d) <= 2;
            if (norm(x.artist).equals(a) && dur) return x;
            if (dur && byTitle == null) byTitle = x;
        }
        return byTitle;
    }

    /** Merges the file into the current favorites and playlists. Throws if it is not a valid backup. */
    static Result importFrom(byte[] data, List<Track> tracks) throws Exception {
        try { return merge(data, tracks); } catch (Exception e) { Store.revert(); throw e; }
    }

    private static Result merge(byte[] data, List<Track> tracks) throws Exception {
        JSONObject root = new JSONObject(new String(data, "UTF-8"));
        if (!"LocalMusic".equals(root.optString("app"))) throw new Exception("format");
        Result r = new Result();
        JSONArray f = root.optJSONArray("favs");
        if (f != null) for (int i = 0; i < f.length(); i++) {
            Track t = find(f.getJSONObject(i), tracks);
            if (t == null) { r.missing++; continue; }
            if (Store.favs.add(t.id)) r.favs++;
        }
        JSONArray l = root.optJSONArray("lists");
        if (l != null) for (int i = 0; i < l.length(); i++) {
            JSONObject j = l.getJSONObject(i);
            String name = j.optString("name", "").trim();
            if (name.isEmpty()) continue;
            Store.Playlist p = null;
            for (Store.Playlist x : Store.lists) if (x.name.equals(name)) { p = x; break; }
            boolean fresh = p == null;
            if (fresh) { p = new Store.Playlist(System.currentTimeMillis() + i, name); Store.lists.add(p); r.lists++; }
            JSONArray a = j.optJSONArray("tracks");
            if (a != null) for (int k = 0; k < a.length(); k++) {
                Track t = find(a.getJSONObject(k), tracks);
                if (t == null) { r.missing++; continue; }
                if (!p.ids.contains(t.id)) { p.ids.add(t.id); r.songs++; }
            }
        }
        Store.save();
        return r;
    }
}
