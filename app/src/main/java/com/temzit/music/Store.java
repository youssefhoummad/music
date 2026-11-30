package com.temzit.music;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Favorites and playlists, kept on the device in app preferences. */
final class Store {
    static final class Playlist {
        long id; String name; List<Long> ids = new ArrayList<>();
        Playlist(long id, String name) { this.id = id; this.name = name; }
    }

    static final LinkedHashSet<Long> favs = new LinkedHashSet<>();
    static final List<Playlist> lists = new ArrayList<>();
    private static Context app;

    static void load(Context c) {
        app = c.getApplicationContext();
        favs.clear(); lists.clear();
        try {
            JSONObject o = new JSONObject(Prefs.sp(app).getString("lib", "{}"));
            JSONArray f = o.optJSONArray("favs");
            if (f != null) for (int i = 0; i < f.length(); i++) favs.add(f.getLong(i));
            JSONArray l = o.optJSONArray("lists");
            if (l != null) for (int i = 0; i < l.length(); i++) {
                JSONObject p = l.getJSONObject(i);
                Playlist pl = new Playlist(p.getLong("id"), p.getString("name"));
                JSONArray ids = p.getJSONArray("ids");
                for (int k = 0; k < ids.length(); k++) pl.ids.add(ids.getLong(k));
                lists.add(pl);
            }
        } catch (Exception ignored) {}
    }

    /** Drops unsaved changes by reading the saved copy again. */
    static void revert() { if (app != null) load(app); }

    static void save() {
        try {
            JSONObject o = new JSONObject();
            JSONArray f = new JSONArray();
            for (long id : favs) f.put(id);
            o.put("favs", f);
            JSONArray l = new JSONArray();
            for (Playlist p : lists) {
                JSONObject j = new JSONObject();
                j.put("id", p.id); j.put("name", p.name);
                JSONArray a = new JSONArray();
                for (long id : p.ids) a.put(id);
                j.put("ids", a);
                l.put(j);
            }
            o.put("lists", l);
            Prefs.sp(app).edit().putString("lib", o.toString()).apply();
        } catch (Exception ignored) {}
    }

    static boolean isFav(long id) { return favs.contains(id); }

    static void toggleFav(long id) { if (!favs.remove(id)) favs.add(id); save(); }

    static Playlist create(String name) {
        Playlist p = new Playlist(System.currentTimeMillis(), name);
        lists.add(p); save();
        return p;
    }

    static void delete(Playlist p) { lists.remove(p); save(); }

    static int addTo(Playlist p, java.util.Collection<Long> ids) {
        int n = 0;
        for (long id : ids) if (!p.ids.contains(id)) { p.ids.add(id); n++; }
        save();
        return n;
    }

    static void removeFrom(Playlist p, java.util.Collection<Long> ids) { p.ids.removeAll(ids); save(); }
}
