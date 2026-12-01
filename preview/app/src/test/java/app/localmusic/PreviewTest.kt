package com.temzit.music

import android.net.Uri
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import com.android.ide.common.rendering.api.SessionParams
import org.junit.Rule
import org.junit.Test

class PreviewTest {
    private val dev = DeviceConfig.PIXEL_5.copy(screenHeight = 2400, screenWidth = 1080,
        density = com.android.resources.Density.create(440), xdpi = 440, ydpi = 440, locale = "ar", layoutDirection = com.android.resources.LayoutDirection.RTL, nightMode = NightMode.NOTNIGHT)
    @get:Rule val light = Paparazzi(deviceConfig = dev, theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)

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
        Prefs.previewIntroDone = true
        Loc.setExact(light.context)
        val v = MusicScreen(light.context)
        Store.favs.clear(); Store.lists.clear()
        Store.favs.addAll(listOf(2L, 4L, 7L))
        val a = Store.create("للسفر"); a.ids.addAll(listOf(2L, 5L, 8L))
        val b = Store.create("الرياضة"); b.ids.addAll(listOf(3L, 6L))
        v.setInsets(110, 70); v.setTracks(ts)
        return v
    }
    @Test fun main() { light.snapshot(fx(screen())) }
    @Test fun favs() { val v = screen(); v.setMode(1, null); light.snapshot(fx(v)) }
    @Test fun pls() { val v = screen(); v.setMode(2, null); light.snapshot(fx(v)) }
    @Test fun pldetail() { val v = screen(); v.setMode(3, Store.lists[0]); light.snapshot(fx(v)) }
    @Test fun select() { val v = screen(); v.previewSelect(2L); light.snapshot(fx(v)) }
    @Test fun settings() { val v = screen(); v.showSettingsNow(); light.snapshot(fx(v)) }
    @Test fun timer() { val v = screen(); light.snapshot(fx(v.previewBox(1))) }
    @Test fun folders() { val v = screen(); Library.preview = java.util.TreeMap(mapOf("Music/Rock/" to 42, "Music/Arabic/" to 118, "Download/" to 7, "WhatsApp/Media/WhatsApp Audio/" to 63, "Podcasts/" to 12)); Prefs.previewExc = setOf("WhatsApp/Media/WhatsApp Audio/"); light.snapshot(fx(v.previewBox(4))) }
    @Test fun settings2() { val v = screen(); Prefs.previewExc = setOf("Download/"); v.showSettingsNow(); light.snapshot(fx(v)) }
    @Test fun add() { val v = screen(); light.snapshot(fx(v.previewBox(2))) }
    @Test fun queue() { val v = screen(); PlayerService.queue = ArrayList(tracks().subList(0, 6)); PlayerService.index = 1; v.setMode(4, null); light.snapshot(fx(v)) }
    @Test fun menu() { val v = screen(); light.snapshot(fx(v.previewBox(3))) }
    @Test fun sortMenu() { val v = screen(); light.snapshot(fx(v.previewBox(99))) }
    @Test fun playerPaused() {
        val v = screen(); PlayerService.index = 2; PlayerService.playing = false; PlayerService.shuffle = true; PlayerService.repeat = 1
        v.showPlayerNow(); light.snapshot(fx(v))
    }
    private fun withAlbums(v: MusicScreen) {
        val al = listOf("After Hours", "Divide", "Hybrid Theory", "الأطلال", "After Hours", "Divide", "الأطلال", "", "Hybrid Theory", "")
        v.setTracks(tracks().mapIndexed { i, t -> Track(t.id, t.title, t.artist, al[i % al.size], t.duration, t.uri, 0) })
    }
    @Test fun albums() { val v = screen(); withAlbums(v); v.setMode(5, null); light.snapshot(fx(v)) }
    @Test fun albumDetail() { val v = screen(); withAlbums(v); v.setMode(5, null); v.openAlbumForPreview(0); light.snapshot(fx(v)) }
    @Test fun artists() { val v = screen(); withAlbums(v); v.setMode(7, null); light.snapshot(fx(v)) }
    @Test fun artistDetail() { val v = screen(); withAlbums(v); v.setMode(7, null); v.openArtistForPreview(0); light.snapshot(fx(v)) }
    @Test fun miniBlur() {
        val v = screen()
        val bm = android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bm); val pt = android.graphics.Paint()
        pt.shader = android.graphics.LinearGradient(0f, 0f, 300f, 300f, 0xFFE6B98F.toInt(), 0xFF6B5A4E.toInt(), android.graphics.Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, 300f, 300f, pt)
        v.previewArt(bm); light.snapshot(fx(v))
    }
    @Test fun playerBlur() {
        val v = screen(); PlayerService.index = 2; PlayerService.playing = true
        val bm = android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(bm); val pt = android.graphics.Paint()
        pt.shader = android.graphics.LinearGradient(0f, 0f, 300f, 300f, 0xFFE6B98F.toInt(), 0xFF6B5A4E.toInt(), android.graphics.Shader.TileMode.CLAMP)
        cv.drawRect(0f, 0f, 300f, 300f, pt); pt.shader = null; pt.color = 0xFFC49A6C.toInt(); cv.drawCircle(110f, 120f, 70f, pt)
        v.showPlayerNow(); v.previewArt(bm); light.snapshot(fx(v))
    }
    @Test fun pLongMenu() { val v = screen(); v.showPlayerNow(); light.snapshot(fx(v.previewBox(11))) }
    @Test fun pMenu() { val v = screen(); v.showPlayerNow(); light.snapshot(fx(v.previewBox(5))) }
    @Test fun pLyrics() { val v = screen(); v.showPlayerNow(); v.showLyricsNow("اللهم اجعل القرآن ربيع قلوبنا\nونور صدورنا\nوجلاء أحزاننا\nوذهاب همومنا\n\nاللهم ذكّرنا منه ما نسينا\nوعلّمنا منه ما جهلنا"); light.snapshot(fx(v)) }
    @Test fun pEq() { val v = screen(); light.snapshot(fx(v.previewBox(9))) }
    @Test fun pSpeed() { val v = screen(); PlayerService.speed = 1.25f; light.snapshot(fx(v.previewBox(10))) }
    @Test fun pRecent() { val v = screen(); Stats.load(light.context); Stats.started(4L); Stats.started(1L); Stats.started(6L); Stats.played(1L); Stats.played(1L); Stats.played(6L); v.setMode(9, null); light.snapshot(fx(v)) }
    @Test fun pSet2() { val v = screen(); v.showSettingsNow(); v.scrollSettings(430); light.snapshot(fx(v)) }
    @Test fun pSet3() { val v = screen(); v.showSettingsNow(); v.scrollSettings(1150); light.snapshot(fx(v)) }
    @Test fun pInfo() { val v = screen(); light.snapshot(fx(v.previewBox(8))) }
    @Test fun pEdit() { val v = screen(); light.snapshot(fx(v.previewBox(6))) }
    @Test fun pEdit2() { val v = screen(); light.snapshot(fx(v.previewBox(7))) }
    @Test fun player() {
        val v = screen(); PlayerService.index = 2; PlayerService.shuffle = true; PlayerService.repeat = 1
        PlayerService.sleepEnd = android.os.SystemClock.elapsedRealtime() + 25 * 60000L
        v.showPlayerNow(); light.snapshot(fx(v))
    }
    @Test fun intro1() { val v = screen(); v.setIntroPage(0); v.showIntroNow(); light.snapshot(fx(v)) }
    @Test fun intro2() { val v = screen(); v.setIntroPage(1); v.showIntroNow(); light.snapshot(fx(v)) }
    @Test fun intro3() { val v = screen(); v.setIntroPage(2); v.showIntroNow(); light.snapshot(fx(v)) }
    @Test fun intro4() { val v = screen(); v.setIntroPage(3); v.showIntroNow(); light.snapshot(fx(v)) }

    private fun fx(v: android.view.View): android.view.View {
        if (v is ArtView) v.finishNow(); v.animate().cancel(); v.alpha = 1f; v.translationY = 0f
        if (v is android.view.ViewGroup) for (i in 0 until v.childCount) fx(v.getChildAt(i))
        return v
    }
}
