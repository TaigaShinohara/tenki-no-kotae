package com.taigashinohara.tenkinokotae

import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.widget.ImageView
import android.widget.Spinner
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

    @Test fun eachDesignKeepsSevenDistinctWeatherCutsAtBothDisplaySizesAndInEveryPose() {
        val designs = DressTop.entries.filter { it != DressTop.AUTO }
        val poses = listOf(PersonHeld.NONE, PersonHeld.FOLDED, PersonHeld.OPEN)
        val evidence = System.getProperty("tenki.figure.audit").orEmpty()
        for ((width, height) in listOf(132 to 200, 52 to 104)) {
            for (pose in poses) {
                val sheet = Bitmap.createBitmap(width * 7, height * designs.size, Bitmap.Config.ARGB_8888)
                val sheetCanvas = Canvas(sheet)
                val designImages = List(7) { mutableSetOf<Int>() }
                for ((row, design) in designs.withIndex()) {
                    val silhouettes = mutableSetOf<Int>()
                    for (rank in 0..6) {
                        // Hold the pose, hair and accessories constant, so distinct pictures
                        // must come from the clothing and not from gloves, hats or a scarf.
                        val base = PersonFigure.spec(rank, Rules.UmbrellaLevel.NONE, 0.0).copy(
                            held = pose, neck = PersonNeck.NONE, mittens = false, shiver = false, sweat = false
                        )
                        val portrait = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        PersonComposer.draw(Canvas(portrait), app, DressUp(design).wear(base),
                            0f, 0f, width.toFloat(), height.toFloat())
                        val pixels = IntArray(width * height)
                        portrait.getPixels(pixels, 0, width, 0, 0, width, height)
                        assertTrue("Designs look identical: $design/$rank/$pose", designImages[rank].add(pixels.contentHashCode()))
                        // Limit the silhouette check to the torso, so shorts vs trousers or
                        // a different shoe cannot make two otherwise identical cuts pass.
                        val contour = (height * 44 / 100 until height * 74 / 100).map { y ->
                            (width / 8 until width * 7 / 8).count { x -> Color.alpha(pixels[y * width + x]) >= 128 }
                        }
                        assertTrue("Missing or repeated silhouette: $design/$rank/$pose/$width", silhouettes.add(contour.hashCode()))
                        sheetCanvas.drawBitmap(portrait, (width * rank).toFloat(), (height * row).toFloat(), null)
                        portrait.recycle()
                    }
                }
                if (evidence.isNotEmpty()) {
                    val file = java.io.File(evidence, "wardrobe-${width}x${height}-$pose.png")
                    file.outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                sheet.recycle()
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
            assertTrue(render(rain).sameAs(render(DressUp(top = top, hair = DressHair.GALE).wear(rain))))
        }
    }

    @Test fun unknownHairKeepsTheSavedOutfit() {
        val outfit = DressUp(DressTop.STRIPE, DressScarf.MILK)
        outfit.save(app)
        app.getSharedPreferences("person_dress_up", 0).edit().putString("hair", "unknown").apply()
        assertEquals(outfit, DressUp.load(app))
    }

    @Test fun bareHeadsAreDistinctAndFitTheWidget() {
        val base = PersonFigure.spec(1, Rules.UmbrellaLevel.NONE, 0.0)
        val margin = 16
        val w = 192
        val h = 384
        val portraits = mutableSetOf<Int>()
        val sheet = Bitmap.createBitmap(w * 4, h, Bitmap.Config.ARGB_8888)
        val sheetCanvas = Canvas(sheet)
        for ((index, hair) in DressHair.entries.withIndex()) {
            val image = Bitmap.createBitmap(w + 2 * margin, h + 2 * margin, Bitmap.Config.ARGB_8888)
            PersonComposer.draw(Canvas(image), app, DressUp(hair = hair).wear(base),
                margin.toFloat(), margin.toFloat(), w.toFloat(), h.toFloat())
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            assertTrue(portraits.add(pixels.contentHashCode()))
            for (i in pixels.indices) {
                if (Color.alpha(pixels[i]) == 0) continue
                check(i % image.width in margin until margin + w && i / image.width in margin until margin + h) {
                    "Clipped hairstyle: $hair"
                }
            }
            if (hair != DressHair.ORIGINAL) {
                val cell = Bitmap.createBitmap(image, margin, margin, w, h)
                sheetCanvas.drawBitmap(cell, ((index - 1) * w).toFloat(), 0f, null)
            }
        }
        ScreenshotSupport.captureGolden(sheet, "hair_bare_heads.png")
    }

    @Test fun shiveringMouthKeepsTheRainFringeIntact() {
        // A hatless portrait at native scale has six pixels of padding.
        fun portrait(rank: Int) = Bitmap.createBitmap(482, 1036, Bitmap.Config.ARGB_8888).also {
            val weather = PersonFigure.spec(rank, Rules.UmbrellaLevel.NONE, 0.0)
            PersonComposer.draw(Canvas(it), app, weather.copy(hair = DressHair.RAINDROP), 0f, 0f, 482f, 1036f)
        }
        val mild = portrait(1)
        val cold = portrait(6)
        fun fringe(image: Bitmap) = Bitmap.createBitmap(image, image.width / 2 - 60, 6 + 240, 120, 20)
        fun mouth(image: Bitmap) = Bitmap.createBitmap(image, image.width / 2 - 36, 6 + 260, 72, 16)
        assertTrue(fringe(mild).sameAs(fringe(cold)))
        assertFalse(mouth(mild).sameAs(mouth(cold)))
    }

    @Test fun aCapKnitHatOrHoodUsesTheWeatherPortrait() {
        val outfits = listOf(
            PersonFigure.spec(1, Rules.UmbrellaLevel.NONE, 7.0),
            PersonFigure.spec(6, Rules.UmbrellaLevel.NONE, 0.0, snow = true),
            PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, 0.0).copy(raincoat = true)
        )
        fun render(spec: PersonSpec) = Bitmap.createBitmap(192, 384, Bitmap.Config.ARGB_8888).also {
            PersonComposer.draw(Canvas(it), app, spec, 0f, 0f, 192f, 384f)
        }
        for (weather in outfits) {
            val expected = render(weather)
            for (hair in DressHair.entries) {
                val dressed = DressUp(hair = hair).wear(weather)
                assertEquals(hair, dressed.hair)
                assertTrue("$hair / ${weather.head}", expected.sameAs(render(dressed)))
            }
        }
    }

    @Test fun widgetUsesSavedHairOnAHatlessDay() {
        val now = System.currentTimeMillis()
        val today = java.time.Instant.ofEpochMilli(now).atZone(WidgetSnapshot.tokyo).toLocalDate()
        val body = ScreenshotSupport.weatherCacheJson(
            code = 0, prob = 0, prec = 0.0, base = 24.0, amp = 0.0, uvPeak = 1.0,
            dailyMax = List(3) { 24.0 }, dailyMin = List(3) { 24.0 }, dailyUv = List(3) { 1.0 }
        )
        ForecastStore.save(ForecastStore.preferences(app), Cities.list.first(), ForecastSource.PRIMARY,
            ScreenshotSupport.onDate(body, today), now, now)
        val manager = AppWidgetManager.getInstance(app)
        val widget = shadowOf(manager)
        val id = widget.createWidget(TenkiWidgetProvider::class.java, R.layout.widget_tenki)
        val base = WidgetSnapshot.load(app, now)!!.figure!!
        assertEquals(PersonHead.NONE, base.visibleHead)
        for (hair in DressHair.entries) {
            DressUp(hair = hair).save(app)
            TenkiWidgetProvider.requestUpdate(app)
            val view = widget.getViewFor(id).findViewById<ImageView>(R.id.widget_person)
            val actual = (view.drawable as BitmapDrawable).bitmap
            val expected = Bitmap.createBitmap(192, 384, Bitmap.Config.ARGB_8888)
            PersonComposer.draw(Canvas(expected), app, base.copy(hair = hair), 0f, 0f, 192f, 384f)
            assertTrue(hair.label, expected.sameAs(actual))
        }
    }

    @Test fun dressUpIsAccessibleBeforeTheFirstForecastArrives() {
        ScreenshotSupport.repinClock()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val controller = Robolectric.buildActivity(MainActivity::class.java).create()
        val activity = controller.get()
        val decor = activity.window.decorView
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        controller.start().resume().visible()
        ScreenshotSupport.findByText(decor, "髪型と服を選ぶ")!!.performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val controls = ScreenshotSupport.allViews(dialog.window!!.decorView)
        val hair = controls.filterIsInstance<Spinner>().single { it.prompt == "髪型（帽子なし）" }
        hair.setSelection(DressHair.RAINDROP.ordinal)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(DressHair.RAINDROP, controls.filterIsInstance<PersonView>().single().spec.visibleHair)
        assertEquals(DressHair.RAINDROP, DressUp.load(app).hair)

        ScreenshotSupport.awaitSettled(activity)
        dialog.dismiss()
        assertTrue(ScreenshotSupport.findByText(decor, "髪型と服を選ぶ")!!.isShown)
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
        val initial = widgetImage()
        val decor = activity.window.decorView
        ScreenshotSupport.findByContentDescription(decor, "設定")!!.performClick()
        ScreenshotSupport.findByText(decor, "髪型と服を選ぶ")!!.performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val dialogViews = ScreenshotSupport.allViews(dialog.window!!.decorView)
        val pickers = dialogViews.filterIsInstance<Spinner>()
        val preview = dialogViews.filterIsInstance<PersonView>().single()
        pickers[0].setSelection(DressTop.CABLE.ordinal)
        pickers[1].setSelection(DressScarf.BERRY.ordinal)
        pickers[2].setSelection(DressHair.GALE.ordinal)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(DressHair.GALE, preview.spec.visibleHair)
        assertEquals(PersonHeld.NONE, preview.spec.held)
        assertFalse(preview.spec.sunglasses)
        assertEquals(DressTop.CABLE, preview.spec.top)
        assertEquals(DressScarf.AUTO, preview.spec.scarf)
        assertFalse(preview.spec.neck == PersonNeck.MUFFLER)
        assertFalse(initial.sameAs(widgetImage()))
        val selected = DressUp.load(app)
        assertEquals(DressUp(DressTop.CABLE, DressScarf.BERRY, DressHair.GALE), selected)
        pickers[0].setSelection(DressTop.AUTO.ordinal)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(DressUp(scarf = DressScarf.BERRY, hair = DressHair.GALE), DressUp.load(app))
        dialog.dismiss()
        first.pause().stop().destroy()
        val again = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ScreenshotSupport.awaitSettled(again)
        val home = ScreenshotSupport.allViews(again.window.decorView).filterIsInstance<PersonView>().single()
        assertEquals(DressHair.GALE, home.spec.hair)
        assertEquals(DressScarf.AUTO, home.spec.scarf)
        assertFalse(home.contentDescription.contains(DressScarf.BERRY.label))
        TenkiWidgetProvider().onUpdate(app, manager, intArrayOf(id))
        assertFalse(initial.sameAs(widgetImage()))
    }
}
