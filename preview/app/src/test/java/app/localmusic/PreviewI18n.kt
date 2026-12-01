package com.temzit.music

import android.net.Uri
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.LayoutDirection
import com.android.resources.NightMode
import com.android.resources.ScreenOrientation
import com.android.ide.common.rendering.api.SessionParams
import org.junit.Rule
import org.junit.Test

/** Language x form-factor matrix. One class per device (layoutlib allows one scene per class). */
open class I18nBase(lang: String, dir: LayoutDirection, w: Int, h: Int, private val tag: String, phone: Boolean) {
    private val base = if (phone) DeviceConfig.PIXEL_5.copy(density = Density.create(440), xdpi = 440, ydpi = 440) else DeviceConfig.PIXEL_C
    @get:Rule val p = Paparazzi(deviceConfig = base.copy(screenWidth = w, screenHeight = h, orientation = if (h > w) ScreenOrientation.PORTRAIT else ScreenOrientation.LANDSCAPE, locale = lang, layoutDirection = dir, nightMode = NightMode.NOTNIGHT),
        theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)

    private fun tracks(): List<Track> {
        val d = listOf(
            Triple("يا حبيبي", "فيروز", 214000L), Triple("Blinding Lights", "The Weeknd", 200000L),
            Triple("أنت عمري", "أم كلثوم", 3600000L / 2), Triple("Shape of You", "Ed Sheeran", 234000L),
            Triple("قارئة الفنجان", "عبد الحليم حافظ", 790000L), Triple("Numb", "Linkin Park", 187000L),
            Triple("لسه فاكر", "عمرو دياب", 251000L), Triple("Hotel California", "Eagles", 391000L),
            Triple("ريمكس", "فنان غير معروف", 183000L), Triple("Believer", "Imagine Dragons", 204000L))
        return d.mapIndexed { i, t -> Track(i + 1L, t.first, t.second, "", t.third, Uri.parse("content://x/$i"), 0) }
    }

    private fun screen(): MusicScreen {
        Ui.blurOn = false; val ts = tracks()
        PlayerService.queue = ts; PlayerService.index = 1; PlayerService.playing = true; PlayerService.sleepEnd = 0
        PlayerService.shuffle = false; PlayerService.repeat = 0
        Prefs.previewIntroDone = true
        Loc.setExact(p.context)
        val v = MusicScreen(p.context)
        Store.favs.clear(); Store.lists.clear()
        Store.favs.addAll(listOf(2L, 4L, 7L))
        val a = Store.create("للسفر"); a.ids.addAll(listOf(2L, 5L, 8L))
        val b = Store.create("الرياضة"); b.ids.addAll(listOf(3L, 6L))
        v.setInsets(110, 70); v.setTracks(ts)
        return v
    }

    private fun snap(name: String, build: (MusicScreen) -> android.view.View) = p.snapshot(fx(build(screen())), name = name + "_" + tag)

    @Test fun main() = snap("main") { it }
    @Test fun player() = snap("player") { v -> PlayerService.index = 2; v.showPlayerNow(); v }
    @Test fun settings() = snap("settings") { v -> v.showSettingsNow(); v }
    @Test fun sortMenu() = snap("sort") { v -> v.previewBox(99) }
    @Test fun infoDialog() = snap("info") { v -> v.previewBox(8) }
    @Test fun trackMenu() = snap("menu") { v -> v.previewBox(3) }
    @Test fun longMenu() = snap("longmenu") { v -> v.showPlayerNow(); v.previewBox(11) }
    @Test fun intro() = snap("intro1") { v -> v.setIntroPage(0); v.showIntroNow(); v }
    @Test fun introLast() = snap("intro4") { v -> v.setIntroPage(3); v.showIntroNow(); v }

    private fun fx(v: android.view.View): android.view.View {
        if (v is ArtView) v.finishNow(); v.animate().cancel(); v.alpha = 1f; v.translationY = 0f
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) fx(v.getChildAt(i))
        return v
    }
}

class I18nEnPhone : I18nBase("en", LayoutDirection.LTR, 1080, 2400, "en_phone", true)
class I18nArTabletPort : I18nBase("ar", LayoutDirection.RTL, 1800, 2560, "ar_tablet_port", false)
class I18nArTabletLand : I18nBase("ar", LayoutDirection.RTL, 2560, 1800, "ar_tablet_land", false)
class I18nEnTabletPort : I18nBase("en", LayoutDirection.LTR, 1800, 2560, "en_tablet_port", false)
class I18nEnTabletLand : I18nBase("en", LayoutDirection.LTR, 2560, 1800, "en_tablet_land", false)
