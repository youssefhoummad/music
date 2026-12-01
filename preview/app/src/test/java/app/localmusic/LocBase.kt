package com.temzit.music

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.LayoutDirection
import com.android.resources.NightMode
import com.android.ide.common.rendering.api.SessionParams
import org.junit.Rule
import java.util.Locale

/** One rendering environment per class (layoutlib allows a single scene per test class). */
open class LocBase(lang: String, dir: LayoutDirection) {
    @get:Rule val p = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(screenHeight = 2400, screenWidth = 1080,
            density = Density.create(440), xdpi = 440, ydpi = 440, locale = lang, layoutDirection = dir, nightMode = NightMode.NOTNIGHT),
        theme = "android:Theme.Material.Light.NoActionBar", renderingMode = SessionParams.RenderingMode.NORMAL, supportsRtl = true)

    protected fun withDefaultLocale(l: Locale, block: () -> Unit) {
        val old = Locale.getDefault()
        Locale.setDefault(l)
        try { block() } finally { Locale.setDefault(old) }
    }
}
