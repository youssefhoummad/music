package com.temzit.music

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.LayoutDirection
import com.android.resources.NightMode
import com.android.ide.common.rendering.api.SessionParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

/** Locale resolution, AUTO fallback, strings and plurals in both languages. Runs under Paparazzi for a real Resources. */
class LocTest {
    private val dev = DeviceConfig.PIXEL_5.copy(screenHeight = 2400, screenWidth = 1080,
        density = Density.create(440), xdpi = 440, ydpi = 440, locale = "ar",
        layoutDirection = LayoutDirection.RTL, nightMode = NightMode.NOTNIGHT)
    @get:Rule val p = Paparazzi(deviceConfig = dev, theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)

    private fun ctxFor(lang: Int): android.content.Context =
        p.context.createConfigurationContext(Loc.cfgFor(p.context, lang))

    @Test fun forcedArabicStrings() {
        Loc.setExact(ctxFor(Loc.AR))
        assertEquals("موسيقى", Loc.s(R.string.app_name))
        assertTrue(Loc.rtl())
    }

    @Test fun forcedEnglishStrings() {
        Loc.setExact(ctxFor(Loc.EN))
        assertEquals("Music", Loc.s(R.string.app_name))
        assertTrue(!Loc.rtl())
    }

    @Test fun autoFollowsArabicSystem() = withDefaultLocale(Locale("ar")) {
        val cfg = Loc.cfgFor(p.context, Loc.AUTO)
        assertEquals("ar", cfg.locale.language)
    }

    @Test fun autoFollowsEnglishSystem() = withDefaultLocale(Locale.ENGLISH) {
        val cfg = Loc.cfgFor(p.context, Loc.AUTO)
        assertEquals("en", cfg.locale.language)
    }

    @Test fun autoFallsBackToArabicForOtherSystems() = withDefaultLocale(Locale.FRENCH) {
        val cfg = Loc.cfgFor(p.context, Loc.AUTO)
        assertEquals("ar", cfg.locale.language)
    }

    @Test fun autoFallbackResolvesArabicStrings() = withDefaultLocale(Locale.FRENCH) {
        // A French phone in AUTO must get Arabic, never English (default resources are English).
        Loc.setExact(p.context.createConfigurationContext(Loc.cfgFor(p.context, Loc.AUTO)))
        assertEquals("موسيقى", Loc.s(R.string.app_name))
        assertTrue(Loc.rtl())
    }

    @Test fun arabicPlurals() {
        Loc.setExact(ctxFor(Loc.AR))
        assertEquals("أغنية واحدة", Loc.plural(R.plurals.n_songs, 0, 1))
        assertEquals("أغنيتان", Loc.plural(R.plurals.n_songs, 0, 2))
        assertEquals("5 أغانٍ", Loc.plural(R.plurals.n_songs, 0, 5))
        assertEquals("12 أغنية", Loc.plural(R.plurals.n_songs, 0, 12))
        assertEquals("42 فنان", Loc.plural(R.plurals.n_artists, 0, 42))
    }

    @Test fun englishPlurals() {
        Loc.setExact(ctxFor(Loc.EN))
        assertEquals("1 song", Loc.plural(R.plurals.n_songs, 0, 1))
        assertEquals("2 songs", Loc.plural(R.plurals.n_songs, 0, 2))
        assertEquals("42 artists", Loc.plural(R.plurals.n_artists, 0, 42))
    }

    @Test fun pluralsKeepWesternDigitsInArabic() {
        Loc.setExact(ctxFor(Loc.AR))
        val s = Loc.plural(R.plurals.n_songs, 0, 12)
        assertTrue(s.contains("12"))
    }

    @Test fun fmtClock() {
        assertEquals("0:00", Ui.fmt(0))
        assertEquals("3:05", Ui.fmt(185000))
        assertEquals("1:02:09", Ui.fmt(3729000))
    }

    private fun withDefaultLocale(l: Locale, block: () -> Unit) {
        val old = Locale.getDefault()
        Locale.setDefault(l)
        try { block() } finally { Locale.setDefault(old) }
    }
}
