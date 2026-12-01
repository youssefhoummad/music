package com.temzit.music

import com.android.resources.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Arabic environment: strings, plurals, direction, AUTO resolution. */
class LocArTest : LocBase("ar", LayoutDirection.RTL) {
    @Test fun arabicStringsAndDirection() {
        Loc.setExact(p.context)
        assertEquals("موسيقى", Loc.s(R.string.app_name))
        assertEquals("الإعدادات", Loc.s(R.string.settings))
        assertTrue(Loc.rtl())
    }
    @Test fun arabicPlurals() {
        Loc.setExact(p.context)
        assertEquals("أغنية واحدة", Loc.plural(R.plurals.n_songs, 0, 1))
        assertEquals("أغنيتان", Loc.plural(R.plurals.n_songs, 0, 2))
        assertEquals("5 أغانٍ", Loc.plural(R.plurals.n_songs, 0, 5))
        assertEquals("12 أغنية", Loc.plural(R.plurals.n_songs, 0, 12))
        assertEquals("42 فنان", Loc.plural(R.plurals.n_artists, 0, 42))
        assertEquals("لا توجد أغانٍ", Loc.plural(R.plurals.n_songs, R.string.songs_zero, 0))
    }
    @Test fun arabicDigitsStayWestern() {
        Loc.setExact(p.context)
        assertTrue(Loc.plural(R.plurals.n_songs, 0, 12).contains("12"))
        assertTrue(Loc.f(R.string.selected_count, 7).contains("7"))
    }
    @Test fun autoOnArabicSystemIsArabicRtl() = withDefaultLocale(Locale("ar")) {
        val c = Loc.cfgFor(p.context, Loc.AUTO)
        assertEquals("ar", c.locale.language)
        assertEquals(android.view.View.LAYOUT_DIRECTION_RTL, c.layoutDirection)
    }
    @Test fun autoOnFrenchSystemFallsBackToArabicRtl() = withDefaultLocale(Locale.FRENCH) {
        val c = Loc.cfgFor(p.context, Loc.AUTO)
        assertEquals("ar", c.locale.language)
        assertEquals(android.view.View.LAYOUT_DIRECTION_RTL, c.layoutDirection)
    }
    @Test fun forcedEnglishConfigIsLtr() {
        val c = Loc.cfgFor(p.context, Loc.EN)
        assertEquals("en", c.locale.language)
        assertEquals(android.view.View.LAYOUT_DIRECTION_LTR, c.layoutDirection)
    }
    @Test fun fmtClock() {
        assertEquals("0:00", Ui.fmt(0))
        assertEquals("3:05", Ui.fmt(185000))
        assertEquals("1:02:09", Ui.fmt(3729000))
    }
}
