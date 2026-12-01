package com.temzit.music

import com.android.resources.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** English environment: strings, plurals, direction, AUTO resolution. */
class LocEnTest : LocBase("en", LayoutDirection.LTR) {
    @Test fun englishStringsAndDirection() {
        Loc.setExact(p.context)
        assertEquals("Music", Loc.s(R.string.app_name))
        assertEquals("Settings", Loc.s(R.string.settings))
        assertTrue(!Loc.rtl())
    }
    @Test fun englishPlurals() {
        Loc.setExact(p.context)
        assertEquals("1 song", Loc.plural(R.plurals.n_songs, 0, 1))
        assertEquals("2 songs", Loc.plural(R.plurals.n_songs, 0, 2))
        assertEquals("42 artists", Loc.plural(R.plurals.n_artists, 0, 42))
        assertEquals("No songs", Loc.plural(R.plurals.n_songs, R.string.songs_zero, 0))
    }
    @Test fun composedStrings() {
        Loc.setExact(p.context)
        assertEquals("Added to \"Trip\"", Loc.f(R.string.added_to_named, "Trip"))
        assertEquals("Imported: 2 new playlists, 9 songs in playlists, 3 in favorites", Loc.f(R.string.import_done, 2, 9, 3))
    }
    @Test fun autoOnEnglishSystemIsEnglishLtr() = withDefaultLocale(Locale.ENGLISH) {
        val c = Loc.cfgFor(p.context, Loc.AUTO)
        assertEquals("en", c.locale.language)
        assertEquals(android.view.View.LAYOUT_DIRECTION_LTR, c.layoutDirection)
    }
    @Test fun autoOnGermanSystemFallsBackToArabic() = withDefaultLocale(Locale.GERMAN) {
        assertEquals("ar", Loc.cfgFor(p.context, Loc.AUTO).locale.language)
    }
}
