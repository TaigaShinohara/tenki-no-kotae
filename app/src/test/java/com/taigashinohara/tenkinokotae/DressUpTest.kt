package com.taigashinohara.tenkinokotae

import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.widget.ImageView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
class DressUpTest {
    @org.junit.Before fun initializeWidgetScheduler() {
        androidx.startup.AppInitializer.getInstance(app)
            .initializeComponent(androidx.work.WorkManagerInitializer::class.java)
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    }

    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun eachSlotCanFollowTheWeatherIndependently() {
        val winter = PersonFigure.spec(6, Rules.UmbrellaLevel.NONE, 0.0, snow = true)
        val rain = PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, 1.0)
        assertEquals(winter, DressUp().wear(winter))
        assertEquals(rain, DressUp().wear(rain))
        assertEquals(PersonNeck.NONE, DressUp(scarf = DressScarf.MILK).wear(rain).neck)
        assertEquals(DressScarf.MILK, DressUp(scarf = DressScarf.MILK).wear(winter).scarf)
        val custom = DressUp(top = DressTop.SAGE).wear(winter)
        assertTrue(custom.mittens && custom.shiver && custom.visibleHead == PersonHead.KNITCAP)
        assertEquals(PersonNeck.MUFFLER, custom.neck)
        assertEquals(PersonNeck.NONE, DressUp(scarf = DressScarf.NONE).wear(winter).neck)
        val wet = DressUp(DressTop.QUILT, DressScarf.BERRY).wear(rain)
        assertEquals(PersonNeck.NONE, wet.neck)
        assertEquals(PersonHeld.OPEN, wet.held)
        app.getSharedPreferences("person_dress_up", 0).edit()
            .putString("top", "old_id").putString("scarf", DressScarf.SKY.name).apply()
        assertEquals(DressUp(DressTop.AUTO, DressScarf.SKY), DressUp.load(app))
    }

    @Test fun allSixteenCombinationsAreDistinctAtWidgetSizeWithEveryArmPose() {
        val pixels = IntArray(192 * 384)
        val bitmap = Bitmap.createBitmap(192, 384, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // A cold day, the only kind that shows a chosen muffler.
        val base = PersonFigure.spec(5, Rules.UmbrellaLevel.NONE, 0.0)
        for (held in PersonHeld.entries) {
            val images = mutableSetOf<Int>()
            for (top in DressTop.entries.filter { it != DressTop.AUTO }) {
                for (scarf in DressScarf.entries.filter { it.art != 0 }) {
                    bitmap.eraseColor(Color.TRANSPARENT)
                    PersonComposer.draw(canvas, app, DressUp(top, scarf).wear(base.copy(held = held)),
                        0f, 0f, 192f, 384f)
                    bitmap.getPixels(pixels, 0, 192, 0, 0, 192, 384)
                    assertTrue("Duplicate appearance for $top / $scarf / $held", images.add(pixels.contentHashCode()))
                }
            }
            assertEquals(16, images.size)
        }
    }

    /** 原寸（1座標 = 1px）で描き、鼻を x=0 とする人物の座標で読む。 */
    private class Portrait(val bitmap: Bitmap, private val left: Int, private val top: Int) {
        fun at(x: Int, y: Int) = bitmap.getPixel(left + x, top + y)
        fun opaque(x: Int, y: Int) = Color.alpha(at(x, y)) >= 128
    }

    private fun portrait(spec: PersonSpec): Portrait {
        val above = PersonComposer.headroom(spec).toInt()
        val half = if (spec.held == PersonHeld.OPEN || spec.held == PersonHeld.PARASOL) {
            if (spec.mood == PersonMood.WIND) 420 else 327
        } else if (spec.held == PersonHeld.UCHIWA) 316 else 235
        // 状態の髪が横や上にはみ出す姿は、比較する2枚が同じ大きさになればよい。
        val width = half * 2 + 12
        val height = 1024 + above + 12
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        PersonComposer.draw(Canvas(bitmap), app, spec, 0f, 0f, width.toFloat(), height.toFloat())
        return Portrait(bitmap, width / 2, above + 6)
    }

    private fun plain(rank: Int, held: PersonHeld = PersonHeld.NONE) =
        PersonFigure.spec(rank, Rules.UmbrellaLevel.NONE, 0.0).copy(held = held)

    private val designs = DressTop.entries.filter { it != DressTop.AUTO }

    @Test fun aDesignNeverChangesTheShapeTheWeatherChose() {
        for (rank in 0..6) for (held in PersonHeld.entries) for (mood in PersonMood.entries) {
            val spec = plain(rank, held).copy(mood = mood)
            val standard = portrait(spec).bitmap
            val a = IntArray(standard.width * standard.height)
            standard.getPixels(a, 0, standard.width, 0, 0, standard.width, standard.height)
            for (design in designs) {
                val dyed = portrait(spec.copy(top = design)).bitmap
                val b = IntArray(a.size)
                dyed.getPixels(b, 0, dyed.width, 0, 0, dyed.width, dyed.height)
                var different = 0
                for (i in a.indices) if ((Color.alpha(a[i]) >= 128) != (Color.alpha(b[i]) >= 128)) different++
                assertEquals("Shape changed: $design/$rank/$held/$mood", 0, different)
                assertFalse("Design is invisible: $design/$rank/$held/$mood", standard.sameAs(dyed))
                dyed.recycle()
            }
            standard.recycle()
        }
    }

    @Test fun theChosenColourIsTheSameColourOnEveryGarment() {
        for (design in designs) for (rank in 0..6) {
            val picture = portrait(plain(rank).copy(top = design))
            // 胴の範囲で、選んだ色そのものの画素を数える（陰や色味の置き換えは数えない）。
            var chosen = 0
            for (y in 340..640) for (x in -150..150) if (picture.at(x, y) == design.color) chosen++
            assertTrue("$design at rank $rank shows only $chosen px of its colour", chosen > 4000)
        }
    }

    @Test fun theRaisedArmKeepsItsWidthAndTheChosenSleeve() {
        for (rank in 0..6) {
            val picture = portrait(plain(rank, PersonHeld.OPEN).copy(top = DressTop.SAGE))
            // ひじの下を縦に切った太さ。輪郭線だけに崩れると塗りが残らない。
            val fill = (440..560).count { y ->
                picture.opaque(135, y) && Color.red(picture.at(135, y)) > 80 && Color.green(picture.at(135, y)) > 80
            }
            assertTrue("Thin raised arm at rank $rank: $fill px", fill >= 24)
            // 肩から上腕にかけては、半袖でも長袖でも選んだ色の袖がある。
            val sleeve = (370..470).sumOf { y -> (90..140).count { x -> picture.at(x, y) == DressTop.SAGE.color } }
            assertTrue("Missing sleeve at rank $rank: $sleeve px", sleeve > 500)
        }
    }

    @Test fun anUmbrellaDoesNotCutTheCoatHem() {
        for (design in DressTop.entries) {
            val resting = portrait(plain(4).copy(top = design))
            val holding = portrait(plain(4, PersonHeld.OPEN).copy(top = design))
            fun edge(picture: Portrait, y: Int) = (180 downTo 0).first { picture.opaque(it, y) }
            for (y in 645..750) {
                assertTrue("$design: right hem cut at y=$y", edge(holding, y) >= edge(resting, y) - 3)
                // 裾の内側に穴が無い。
                val hole = (60..edge(holding, y) - 4).count { !holding.opaque(it, y) }
                assertTrue("$design: $hole px hole in the skirt at y=$y", hole <= 3)
            }
        }
    }

    @Test fun longCoatsKeepBothRestingHandsAndTheUmbrellaGripVisible() {
        for (design in DressTop.entries.filter { it != DressTop.AUTO }) {
            for (held in listOf(PersonHeld.NONE, PersonHeld.FOLDED, PersonHeld.OPEN)) {
                val base = DressUp(design).wear(PersonFigure.spec(6, Rules.UmbrellaLevel.NONE, 0.0))
                fun render(mittens: Boolean) = Bitmap.createBitmap(132, 200, Bitmap.Config.ARGB_8888).also {
                    PersonComposer.draw(Canvas(it), app, base.copy(held = held, mittens = mittens), 0f, 0f, 132f, 200f)
                }
                val bare = render(false)
                val gloved = render(true)
                for (left in listOf(0, 66)) {
                    val handVisible = (left until left + 66).any { x ->
                        (80 until 153).any { y -> bare.getPixel(x, y) != gloved.getPixel(x, y) }
                    }
                    assertTrue("Coat covered one hand: $design/$held/$left", handVisible)
                }
            }
        }
    }

    @Test fun customDesignLeavesTheRaincoatAndItsHoodInPlace() {
        val rain = PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, 1.0).copy(raincoat = true)
        fun render(spec: PersonSpec) = Bitmap.createBitmap(132, 200, Bitmap.Config.ARGB_8888).also {
            PersonComposer.draw(Canvas(it), app, spec, 0f, 0f, 132f, 200f)
        }
        for (top in DressTop.entries) {
            assertTrue(render(rain).sameAs(render(DressUp(top = top).wear(rain))))
        }
    }

    @Test fun aHairstyleSavedByAnOlderVersionIsIgnored() {
        val outfit = DressUp(DressTop.STRIPE, DressScarf.MILK)
        outfit.save(app)
        for (legacy in listOf("GALE", "CYCLONE", "unknown")) {
            app.getSharedPreferences("person_dress_up", 0).edit().putString("hair", legacy).apply()
            assertEquals(outfit, DressUp.load(app))
            val worn = DressUp.load(app).wear(PersonFigure.spec(1, Rules.UmbrellaLevel.NONE, 0.0))
            assertEquals(DressHair.ORIGINAL, worn.visibleHair)
        }
    }

    @Test fun bareHeadsAreDistinctAndFitTheWidget() {
        val base = PersonFigure.spec(1, Rules.UmbrellaLevel.NONE, 0.0)
        val margin = 16
        val w = 192
        val h = 384
        val portraits = mutableSetOf<Int>()
        val sheet = Bitmap.createBitmap(w * 3, h, Bitmap.Config.ARGB_8888)
        val sheetCanvas = Canvas(sheet)
        val moods = listOf(PersonMood.NONE, PersonMood.HOT, PersonMood.RAIN, PersonMood.WIND)
        for ((index, mood) in moods.withIndex()) {
            val image = Bitmap.createBitmap(w + 2 * margin, h + 2 * margin, Bitmap.Config.ARGB_8888)
            PersonComposer.draw(Canvas(image), app, base.copy(mood = mood),
                margin.toFloat(), margin.toFloat(), w.toFloat(), h.toFloat())
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            assertTrue(portraits.add(pixels.contentHashCode()))
            for (i in pixels.indices) {
                if (Color.alpha(pixels[i]) == 0) continue
                check(i % image.width in margin until margin + w && i / image.width in margin until margin + h) {
                    "Clipped hairstyle: $mood"
                }
            }
            if (mood != PersonMood.NONE) {
                val cell = Bitmap.createBitmap(image, margin, margin, w, h)
                sheetCanvas.drawBitmap(cell, ((index - 1) * w).toFloat(), 0f, null)
            }
        }
        ScreenshotSupport.captureGolden(sheet, "hair_bare_heads.png")
    }

    @Test fun aCapKnitHatOrHoodKeepsTheMoodHairHidden() {
        val outfits = listOf(
            PersonFigure.spec(1, Rules.UmbrellaLevel.NONE, 7.0),
            PersonFigure.spec(6, Rules.UmbrellaLevel.NONE, 0.0, snow = true),
            PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, 0.0).copy(raincoat = true)
        )
        for (weather in outfits) {
            for (mood in listOf(PersonMood.RAIN, PersonMood.HOT)) {
                assertEquals(DressHair.ORIGINAL, weather.copy(mood = mood).visibleHair)
            }
        }
    }

    private fun previewOf(root: android.view.View) = ScreenshotSupport.allViews(root)
        .filterIsInstance<PersonView>().single { it.contentDescription == "ホームの今日の人のプレビュー" }

    @Test fun dressUpIsAccessibleBeforeTheFirstForecastArrives() {
        ScreenshotSupport.repinClock()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        val decor = activity.window.decorView
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        controller.start().resume().visible()
        ScreenshotSupport.findByText(decor, "服を選ぶ")!!.performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        shadowOf(Looper.getMainLooper()).idle()
        val decorDialog = dialog.window!!.decorView
        val names = DressTop.entries.map { "服、${it.label}" } + DressScarf.entries.map { "マフラー、${it.label}" }
        val min = (48 * app.resources.displayMetrics.density).toInt()
        for (name in names) {
            val tile = ScreenshotSupport.findByContentDescription(decorDialog, name)
            assertTrue("Missing choice: $name", tile != null && tile.isClickable && tile.isFocusable)
            assertTrue("$name is ${tile!!.width}x${tile.height}", tile.width >= min && tile.height >= min)
        }
        assertTrue(ScreenshotSupport.findByContentDescription(decorDialog, "服、標準")!!.isSelected)
        assertEquals(DressHair.ORIGINAL, previewOf(decorDialog).spec.visibleHair)

        ScreenshotSupport.awaitSettled(activity)
        dialog.dismiss()
        assertTrue(ScreenshotSupport.findByText(decor, "服を選ぶ")!!.isShown)
    }

    @Test fun settingsSelectionSurvivesRelaunchAndUpdatesTheWidget() {
        val now = System.currentTimeMillis()
        val today = java.time.Instant.ofEpochMilli(now).atZone(WidgetSnapshot.tokyo).toLocalDate()
        MainActivity.nowMillis = { now }
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ForecastStore.save(ForecastStore.preferences(app), Cities.list.first(), ForecastSource.PRIMARY,
            ScreenshotSupport.onDate(ScreenshotSupport.sunnyCacheJson(), today), now, now)
        val manager = AppWidgetManager.getInstance(app)
        val widget = shadowOf(manager)
        val id = widget.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        fun widgetImage(): Bitmap {
            val image = widget.getViewFor(id).findViewById<ImageView>(R.id.widget_person)
            return (image.drawable as BitmapDrawable).bitmap
        }
        val first = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = first.get()
        ScreenshotSupport.awaitSettled(activity)
        val homeBefore = ScreenshotSupport.allViews(activity.window.decorView).filterIsInstance<PersonView>().single().spec
        val initial = widgetImage()
        val decor = activity.window.decorView
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        ScreenshotSupport.findByText(decor, "服を選ぶ")!!.performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val dialogViews = ScreenshotSupport.allViews(dialog.window!!.decorView)
        val preview = previewOf(dialog.window!!.decorView)
        // プレビューはホームの人物と同じ姿。
        assertEquals(homeBefore, preview.spec)
        fun choose(name: String) = dialogViews.first { it.contentDescription == name }.performClick()
        choose("服、${DressTop.CABLE.label}")
        choose("マフラー、${DressScarf.BERRY.label}")
        assertTrue(dialogViews.first { it.contentDescription == "服、${DressTop.CABLE.label}" }.isSelected)
        assertFalse(dialogViews.first { it.contentDescription == "服、標準" }.isSelected)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PersonHeld.NONE, preview.spec.held)
        assertFalse(preview.spec.sunglasses)
        assertEquals(DressTop.CABLE, preview.spec.top)
        assertEquals(DressScarf.AUTO, preview.spec.scarf)
        assertFalse(preview.spec.neck == PersonNeck.MUFFLER)
        assertFalse(initial.sameAs(widgetImage()))
        val selected = DressUp.load(app)
        assertEquals(DressUp(DressTop.CABLE, DressScarf.BERRY), selected)
        choose("服、標準")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(DressUp(scarf = DressScarf.BERRY), DressUp.load(app))
        dialog.dismiss()
        first.pause().stop().destroy()
        val again = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ScreenshotSupport.awaitSettled(again)
        val home = ScreenshotSupport.allViews(again.window.decorView).filterIsInstance<PersonView>().single()
        assertEquals(DressScarf.AUTO, home.spec.scarf)
        assertFalse(home.contentDescription.contains(DressScarf.BERRY.label))
        // Back on the standard top with no muffler in this weather, the widget returns to its first picture.
        TenkiWidgetProvider().onUpdate(app, manager, intArrayOf(id))
        assertTrue(initial.sameAs(widgetImage()))
    }
}
