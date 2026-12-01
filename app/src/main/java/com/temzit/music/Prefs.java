package com.temzit.music;

import android.content.Context;
import android.content.SharedPreferences;

final class Prefs {
    static SharedPreferences sp(Context c) { return c.getSharedPreferences("prefs", Context.MODE_PRIVATE); }
    static int theme(Context c) { return sp(c).getInt("theme", 0); } // 0 system, 1 light, 2 dark
    static int lang(Context c) { return sp(c).getInt("lang", Loc.AUTO); } // Loc.AUTO/AR/EN
    static void setLang(Context c, int v) { sp(c).edit().putInt("lang", v).apply(); }
    static Boolean previewIntroDone; // layout-render tests only (their SharedPreferences is a stub)
    static boolean introDone(Context c) { return previewIntroDone != null ? previewIntroDone : sp(c).getBoolean("introDone", false); }
    static boolean showAll(Context c) { return sp(c).getBoolean("showAll", false); }
    static int minLen(Context c) { return sp(c).getInt("minLen", 30); }
    static java.util.Set<String> previewExc; // preview renders only
    static java.util.Set<String> excluded(Context c) {
        if (previewExc != null) return new java.util.HashSet<>(previewExc); return new java.util.HashSet<>(sp(c).getStringSet("excluded", new java.util.HashSet<>())); }
    static int home(Context c) { return sp(c).getInt("home", 0); } // 0 all, 1 artists, 2 albums, 3 playlists
    static boolean blurCover(Context c) { return sp(c).getBoolean("blurCover", false); }
    static int fade(Context c) { return sp(c).getInt("fade", 5); }
    static int sortKey(Context c) { return sp(c).getInt("sortKey", 0); } // 0 title 1 artist 2 album 3 year
    static boolean sortAsc(Context c) { return sp(c).getBoolean("sortAsc", true); }
    static boolean skipSilence(Context c) { return sp(c).getBoolean("skipSil", false); }
    static boolean resume(Context c) { return sp(c).getBoolean("resume", true); }
    static boolean eqOn(Context c) { return sp(c).getBoolean("eqOn", false); }
    static int[] eqLevels(Context c, int n) {
        int[] r = new int[n];
        String[] p = sp(c).getString("eqLv", "").split(",");
        for (int i = 0; i < n && i < p.length; i++) { try { r[i] = Integer.parseInt(p[i].trim()); } catch (Exception ignored) {} }
        return r;
    }
    static void setEqLevels(Context c, int[] v) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length; i++) { if (i > 0) b.append(','); b.append(v[i]); }
        sp(c).edit().putString("eqLv", b.toString()).apply();
    }
}
