package com.temzit.music;

import android.content.Context;
import android.content.res.Configuration;
import android.view.View;

import java.util.Locale;

/** App language: Arabic (RTL), English (LTR) or follow the system. Arabic is the default. */
final class Loc {
    static final int AUTO = 0, AR = 1, EN = 2;
    private static Context cur;

    private Loc() {}

    static Context wrap(Context base) {
        return base.createConfigurationContext(cfgFor(base, Prefs.lang(base)));
    }

    /** AUTO follows the system only for Arabic and English; any other system language falls back to Arabic. */
    static Configuration cfgFor(Context base, int lang) {
        Locale loc;
        if (lang == EN) loc = Locale.ENGLISH;
        else if (lang == AR) loc = new Locale("ar");
        else loc = "en".equals(Locale.getDefault().getLanguage()) ? Locale.ENGLISH : new Locale("ar");
        Configuration cfg = new Configuration(base.getResources().getConfiguration());
        cfg.setLocale(loc);
        cfg.setLayoutDirection(loc);
        return cfg;
    }

    static void set(Context c) {
        Context app = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        cur = wrap(app);
    }

    /** Test hook: use a ready-made localized context as is. */
    static void setExact(Context c) { cur = c; }

    static String s(int id) { return cur.getString(id); }

    static String f(int id, Object... a) { return cur.getString(id, a); }

    /** Plural text with a Western-digit count; zeroId (if not 0) is used when n == 0. */
    static String plural(int pluralId, int zeroId, int n) {
        if (n == 0 && zeroId != 0) return cur.getString(zeroId);
        return cur.getResources().getQuantityString(pluralId, n, String.valueOf(n));
    }

    static boolean rtl() {
        return cur == null || cur.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
    }
}
