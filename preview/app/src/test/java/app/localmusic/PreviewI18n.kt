package com.temzit.music

import android.net.Uri
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.LayoutDirection
import com.android.resources.NightMode
import com.android.ide.common.rendering.api.SessionParams
import org.junit.Rule
import org.junit.Test

/** Language x form-factor matrix: English phone, Arabic tablet, English tablet (portrait + landscape). */
class PreviewI18n {
    private val enPhone = DeviceConfig.PIXEL_5.copy(screenHeight = 2400, screenWidth = 1080,
        density = Density.create(440), xdpi = 440, ydpi = 440, locale = "en",
        layoutDirection = LayoutDirection.LTR, nightMode = NightMode.NOTNIGHT)
    private val tabP = DeviceConfig.PIXEL_C.copy(screenWidth = 1800, screenHeight = 2560, nightMode = NightMode.NOTNIGHT)
    private val tabL = DeviceConfig.PIXEL_C.copy(screenWidth = 2560, screenHeight = 1800, nightMode = NightMode.NOTNIGHT)

    @get:Rule val en = Paparazzi(deviceConfig = enPhone, theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)
    @get:Rule val arP = Paparazzi(deviceConfig = tabP.copy(locale = "ar", layoutDirection = LayoutDirection.RTL), theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)
    @get:Rule val arL = Paparazzi(deviceConfig = tabL.copy(locale = "ar", layoutDirection = LayoutDirection.RTL), theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)
    @get:Rule val enP = Paparazzi(deviceConfig = tabP.copy(locale = "en", layoutDirection = LayoutDirection.LTR), theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)
    @get:Rule val enL = Paparazzi(deviceConfig = tabL.copy(locale = "en", layoutDirection = LayoutDirection.LTR), theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)

    private fun tracks(): List<Track> {
        val d = listOf(
            Triple("يا حبيبي", "فيروز", 214000L), Triple("Blinding Lights", "The Weeknd", 200000L),
            Triple("أنت عمري", "أم كلثوم", 3600000L / 2), Triple("Shape of You", "Ed Sheeran", 234000L),
            Triple("قارئة الفنجان", "عبد الحليم حافظ", 790000L), Triple("Numb", "Linkin Park", 187000L),
            Triple("لسه فاكر", "عمرو دياب", 251000L), Triple("Hotel California", "Eagles", 391000L),
            Triple("ريمكس", "فنان غير معروف", 183000L), Triple("Believer", "Imagine Dragons", 204000L))
        return d.mapIndexed { i, t -> Track(i + 1L, t.first, t.second, "", t.third, Uri.parse("content://x/$i"), 0) }
    }

    private fun screen(p: Paparazzi): MusicScreen {
        Ui.blurOn = false; val ts = tracks()
        PlayerService.queue = ts; PlayerService.index = 1; PlayerService.playing = true; PlayerService.sleepEnd = 0
        PlayerService.shuffle = false; PlayerService.repeat = 0
        Prefs.sp(p.context).edit().putBoolean("introDone", true).apply()
        Loc.setExact(p.context)
        val v = MusicScreen(p.context)
        Store.favs.clear(); Store.lists.clear()
        Store.favs.addAll(listOf(2L, 4L, 7L))
        val a = Store.create("للسفر"); a.ids.addAll(listOf(2L, 5L, 8L))
        val b = Store.create("الرياضة"); b.ids.addAll(listOf(3L, 6L))
        v.setInsets(110, 70); v.setTracks(ts)
        return v
    }

    private fun snap(name: String, build: (MusicScreen) -> android.view.View) {
        en.snapshot(fx(build(screen(en))), name = name + "_en_phone")
        arP.snapshot(fx(build(screen(arP))), name = name + "_ar_tablet_port")
        arL.snapshot(fx(build(screen(arL))), name = name + "_ar_tablet_land")
        enP.snapshot(fx(build(screen(enP))), name = name + "_en_tablet_port")
        enL.snapshot(fx(build(screen(enL))), name = name + "_en_tablet_land")
    }

    @Test fun main() = snap("i18n_main") { it }
    @Test fun player() = snap("i18n_player") { v -> PlayerService.index = 2; v.showPlayerNow(); v }
    @Test fun settings() = snap("i18n_settings") { v -> v.showSettingsNow(); v }
    @Test fun sortMenu() = snap("i18n_sort") { v -> v.previewBox(99) }
    @Test fun infoDialog() = snap("i18n_info") { v -> v.previewBox(8) }
    @Test fun trackMenu() = snap("i18n_menu") { v -> v.previewBox(3) }
    @Test fun intro() = snap("i18n_intro") { v -> v.setIntroPage(0); v.showIntroNow(); v }
    @Test fun introLast() = snap("i18n_intro_last") { v -> v.setIntroPage(3); v.showIntroNow(); v }

    private fun fx(v: android.view.View): android.view.View {
        if (v is ArtView) v.finishNow(); v.animate().cancel(); v.alpha = 1f; v.translationY = 0f
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) fx(v.getChildAt(i))
        return v
    }
}
