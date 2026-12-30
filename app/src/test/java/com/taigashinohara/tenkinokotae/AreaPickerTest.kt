package com.taigashinohara.tenkinokotae

import android.os.Looper
import android.view.View
import android.widget.EditText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 初めて開いたときは、予報より先に地域を選ぶ。使っている人の地域は変えない。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class AreaPickerTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val prefs get() = app.getSharedPreferences("tenki_prefs", 0)
    private var controller: ActivityController<MainActivity>? = null

    @Before fun setUp() {
        ScreenshotSupport.repinClock()
        android.provider.Settings.Global.putFloat(
            app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f
        )
    }

    @After fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        ScreenshotSupport.repinClock()
    }

    private fun seed(city: String) {
        prefs.edit().putString("cache_$city", ScreenshotSupport.sunnyCacheJson())
            .putLong("cache_at_$city", ScreenshotSupport.fixedNowMillis() - 60_000).commit()
    }

    private fun launch(): MainActivity {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        return controller!!.get()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun picker(decor: View) = decor.findViewWithTag<View>("area-picker")

    private fun capture(activity: MainActivity, name: String, night: Boolean = false) {
        val decor = activity.window.decorView
        ScreenshotSupport.allViews(decor).filterIsInstance<SkyView>().forEach {
            it.clockMillis = if (night) ScreenshotSupport::fixedNightMillis else ScreenshotSupport::fixedNowMillis
        }
        val bitmap = ScreenshotSupport.drawToBitmap(decor)
        ScreenshotSupport.assertNotBlank(bitmap, name)
        ScreenshotSupport.captureGolden(bitmap, name)
    }

    @Test fun firstLaunchAsksForAnAreaBeforeAnyForecast() {
        val activity = launch()
        val decor = activity.window.decorView
        assertNotNull(picker(decor))
        assertNotNull(ScreenshotSupport.findByText(decor, "予報地点を選ぶ"))
        val back = MainActivity::class.java.getDeclaredField("backCallbackRegistered").apply { isAccessible = true }
        assertFalse("initial back must go to the system", back.getBoolean(activity))
        assertFalse("tabs wait for an area", ScreenshotSupport.findByContentDescription(decor, "設定")!!.isShown)
        val min = (48 * app.resources.displayMetrics.density).toInt()
        ScreenshotSupport.drawToBitmap(decor)
        for (area in Cities.list) {
            val chip = decor.findViewWithTag<View>("地点/${area.name}")
            assertTrue("${area.name} is ${chip.height}px", chip.height >= min)
            assertEquals("${area.name}、${area.prefecture}", chip.contentDescription)
            val row = chip.parent as View
            assertEquals("${area.name} must fit inside its row", 0, chip.top)
            assertEquals("${area.name} row height", row.height, chip.bottom)
            val label = chip as android.widget.TextView
            assertTrue("${area.name} text must fit", label.layout.height <= chip.height)
        }
        assertTrue(prefs.all.keys.none { it == "city" || it.startsWith("cache_") || it.startsWith("metcache_") })
        capture(activity, "area_first.png")
        @Suppress("DEPRECATION")
        activity.onBackPressed()
        assertTrue("back leaves the app on first launch", activity.isFinishing)
    }

    @Test fun firstLaunchAtNight() {
        ScreenshotSupport.repinNightClock()
        capture(launch(), "area_night.png", night = true)
    }

    @Test fun unsupportedCityKeepsAllActualStationsAvailableWithoutRewritingTheQuery() {
        val decor = launch().window.decorView
        seed("横浜")
        val search = decor.findViewWithTag<EditText>("area-search")
        search.setText("川崎市")
        idle()
        assertEquals("川崎市", search.text.toString())
        assertFalse(prefs.contains("city"))
        for (city in Cities.list) assertNotNull(decor.findViewWithTag<View>("地点/${city.name}"))
        val choice = decor.findViewWithTag<android.widget.TextView>("地点/横浜")
        assertEquals("神奈川県\n横浜", choice.text.toString())
        assertEquals("横浜、神奈川県", choice.contentDescription)
        assertTrue(choice.performClick())
        idle()
        assertEquals("横浜", prefs.getString("city", null))
        assertNull(picker(decor))
    }

    @Test fun choosingASearchedAreaOpensItsAnswer() {
        val activity = launch()
        seed("仙台")
        val decor = activity.window.decorView
        val search = decor.findViewWithTag<EditText>("area-search")
        search.setText("ない街")
        assertNotNull(ScreenshotSupport.findByText(decor, "該当なし。全47地点を表示"))
        search.setText("宮城")
        assertNull(decor.findViewWithTag<View>("地点/札幌"))
        val clear = decor.findViewWithTag<View>("area-clear")
        assertTrue(clear.isShown && clear.performClick())
        assertFalse(clear.isShown)
        assertNotNull(decor.findViewWithTag<View>("地点/札幌"))
        search.setText("せんだい")
        decor.findViewWithTag<View>("地点/仙台").performClick()
        idle()
        assertEquals("仙台", prefs.getString("city", null))
        assertNull(picker(decor))
        assertNotNull(ScreenshotSupport.findByContentDescription(decor, "地点を変更、仙台"))
        assertNotNull(decor.findViewWithTag<View>("home-headline"))
        assertTrue(ScreenshotSupport.findByContentDescription(decor, "設定")!!.isShown)
    }

    @Test fun peopleWhoNeverChoseButAlreadyUseOsakaAreNotAsked() {
        seed("大阪")
        val decor = launch().window.decorView
        assertNull(picker(decor))
        assertNotNull(ScreenshotSupport.findByContentDescription(decor, "地点を変更、大阪"))
    }

    @Test fun theOpenListSurvivesARefreshAndBackReturns() {
        seed("大阪")
        val activity = launch()
        ScreenshotSupport.awaitSettled(activity)
        val decor = activity.window.decorView
        ScreenshotSupport.findByContentDescription(decor, "地点を変更、大阪")!!.performClick()
        idle()
        assertTrue(decor.findViewWithTag<View>("地点/大阪").isSelected)
        val later = MainActivity.nowMillis() + 3_600_000
        MainActivity.nowMillis = { later }
        ForecastStore.save(prefs, Cities.list.first(), ForecastSource.PRIMARY, ScreenshotSupport.rainCacheJson(), later, later)
        idle()
        assertNotNull("a refresh must not close the list", picker(decor))
        @Suppress("DEPRECATION")
        activity.onBackPressed()
        idle()
        assertNull(picker(decor))
        assertFalse(activity.isFinishing)

        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        decor.findViewWithTag<View>("area").performClick()
        idle()
        assertNotNull(picker(decor))
        @Suppress("DEPRECATION")
        activity.onBackPressed()
        idle()
        assertNotNull(decor.findViewWithTag<View>("settings-scroll"))
    }

    @Test fun outingHoursCanBeChangedFromHome() {
        seed("大阪")
        val decor = launch().window.decorView
        val hours = decor.findViewWithTag<View>("home-hours")
        assertEquals("今から22時の帰宅まで、外出する時間を変更", hours.contentDescription)
        ScreenshotSupport.drawToBitmap(decor)
        assertTrue(hours.width >= (48 * app.resources.displayMetrics.density).toInt())
        hours.performClick()
        idle()
        assertTrue(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing)
    }
}
