package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 目視確認用の一覧（全デザイン×全ランク×持ち物、全状態）を build/outputs/prototype に出す。 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DressSheetTest {
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xff1e2c5f.toInt(); textSize = 26f }

    private fun sheet(name: String, rows: List<Pair<String, (Int) -> PersonSpec>>) {
        val w = 260
        val h = 440
        val bitmap = Bitmap.createBitmap(w * 7, h * rows.size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xffc2dcf5.toInt())
        rows.forEachIndexed { row, (label, spec) ->
            for (rank in 0..6) {
                PersonComposer.draw(canvas, RuntimeEnvironment.getApplication(), spec(rank),
                    (rank * w).toFloat(), row * h + 30f, w.toFloat(), h - 32f)
            }
            canvas.drawText(label, 8f, row * h + 26f, text)
        }
        val dir = File("build/outputs/prototype").apply { mkdirs() }
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun base(rank: Int, held: PersonHeld) =
        PersonFigure.spec(rank, Rules.UmbrellaLevel.NONE, 0.0).copy(held = held)

    @Test
    fun sheets() {
        for (held in PersonHeld.entries) {
            sheet("dress_${held.name.lowercase()}.png", DressTop.entries.map { top ->
                top.label to { rank: Int -> base(rank, held).copy(top = top) }
            })
        }
        for (held in listOf(PersonHeld.NONE, PersonHeld.OPEN)) {
            for (top in listOf(DressTop.AUTO, DressTop.STRIPE, DressTop.CABLE)) {
                sheet("mood_${top.name.lowercase()}_${held.name.lowercase()}.png", PersonMood.entries.map { mood ->
                    mood.name to { rank: Int -> base(rank, held).copy(top = top, mood = mood) }
                })
            }
        }
    }

    private fun dialog(name: String, json: String, saved: DressUp, night: Boolean = false) {
        val app = RuntimeEnvironment.getApplication()
        androidx.startup.AppInitializer.getInstance(app)
            .initializeComponent(androidx.work.WorkManagerInitializer::class.java)
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        if (night) ScreenshotSupport.repinNightClock() else ScreenshotSupport.repinClock()
        val now = if (night) ScreenshotSupport.fixedNightMillis() else ScreenshotSupport.fixedNowMillis()
        ForecastStore.save(ForecastStore.preferences(app), Cities.list.first(), ForecastSource.PRIMARY, json, now, now)
        saved.save(app)
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ScreenshotSupport.awaitSettled(activity)
        val decor = activity.window.decorView
        val dir = File("build/outputs/prototype").apply { mkdirs() }
        fun write(file: String, bitmap: Bitmap) =
            File(dir, file).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        write("home_$name.png", ScreenshotSupport.drawToBitmap(decor))
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        decor.findViewWithTag<android.view.View>("dress-up").performClick()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val shown = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().window!!.decorView
        write("dialog_$name.png", ScreenshotSupport.drawToBitmap(shown))
        val scroll = ScreenshotSupport.findByContentDescription(shown, "マフラー、なし")!!.parent.parent.parent as android.widget.ScrollView
        check(scroll.height > 0)
        if (night) {
            check(ScreenshotSupport.findByText(shown, "着せ替え")!!.currentTextColor == Himekuri.PAPER)
            val preview = ScreenshotSupport.findByContentDescription(shown, "着せ替えのプレビュー")!!
            check((preview.parent as android.view.View).width == scroll.width)
        }
        scroll.scrollTo(0, 100000)
        write("dialog_${name}_bottom.png", ScreenshotSupport.drawToBitmap(shown))
    }

    @Test
    @Config(qualifiers = "ja-w360dp-h780dp-xhdpi")
    fun dialogOnACoolDay() = dialog("cool", ScreenshotSupport.rainCacheJson(), DressUp(DressTop.CABLE, DressScarf.BERRY))

    @Test
    @Config(qualifiers = "ja-w320dp-h640dp-xhdpi")
    fun dialogOnASmallSnowyScreen() = dialog("snow", ScreenshotSupport.snowCacheJson(), DressUp(DressTop.STRIPE, DressScarf.MILK))

    @Test
    @Config(qualifiers = "ja-w740dp-h360dp-land-xhdpi")
    fun dialogOnShortNightScreen() = dialog("land", ScreenshotSupport.rainCacheJson(), DressUp(), night = true)

    @Test
    @Config(qualifiers = "ja-w800dp-h1100dp-xhdpi")
    fun dialogOnTablet() = dialog("tablet", ScreenshotSupport.sunnyCacheJson(), DressUp())
}
