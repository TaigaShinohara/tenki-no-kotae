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
    private val app get() = RuntimeEnvironment.getApplication()

    @Test fun eachSlotCanFollowTheWeatherIndependently() {
        val winter = PersonFigure.spec(6, Rules.UmbrellaLevel.NONE, 0.0, snow = true)
        val rain = PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, 1.0)
        assertEquals(winter, DressUp().wear(winter))
        assertEquals(rain, DressUp().wear(rain))
        assertTrue(DressUp(scarf = DressScarf.MILK).wear(rain).wearsRaincoat)
        val custom = DressUp(top = DressTop.SAGE).wear(winter)
        assertTrue(custom.mittens && custom.shiver && custom.visibleHead == PersonHead.KNITCAP)
        assertEquals(PersonNeck.MUFFLER, custom.neck)
        assertEquals(PersonNeck.NONE, DressUp(scarf = DressScarf.NONE).wear(winter).neck)
        val wet = DressUp(DressTop.QUILT, DressScarf.BERRY).wear(rain)
        assertFalse(wet.wearsRaincoat)
        assertEquals(PersonHeld.OPEN, wet.held)
        app.getSharedPreferences("person_dress_up", 0).edit()
            .putString("top", "old_id").putString("scarf", DressScarf.SKY.name).apply()
        assertEquals(DressUp(DressTop.AUTO, DressScarf.SKY), DressUp.load(app))
    }

    @Test fun allSixteenCombinationsAreDistinctAtWidgetSizeWithEveryArmPose() {
        val pixels = IntArray(192 * 384)
        val bitmap = Bitmap.createBitmap(192, 384, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val base = PersonFigure.spec(1, Rules.UmbrellaLevel.NONE, 0.0)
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

    @Test fun settingsSelectionSurvivesRelaunchAndUpdatesTheWidget() {
        ScreenshotSupport.repinClock()
        android.provider.Settings.Global.putFloat(app.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        ScreenshotSupport.seedSunnyCache(app)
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
        ScreenshotSupport.findByText(decor, "服とマフラーを選ぶ")!!.performClick()
        val dialog = ShadowAlertDialog.getLatestAlertDialog()
        val dialogViews = ScreenshotSupport.allViews(dialog.window!!.decorView)
        val pickers = dialogViews.filterIsInstance<Spinner>()
        val preview = dialogViews.filterIsInstance<PersonView>().single()
        pickers[0].setSelection(DressTop.CABLE.ordinal)
        pickers[1].setSelection(DressScarf.BERRY.ordinal)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(DressTop.CABLE, preview.spec.top)
        assertEquals(DressScarf.BERRY, preview.spec.scarf)
        assertFalse(initial.sameAs(widgetImage()))
        val selected = DressUp.load(app)
        assertEquals(DressUp(DressTop.CABLE, DressScarf.BERRY), selected)
        pickers[0].setSelection(DressTop.AUTO.ordinal)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(DressUp(scarf = DressScarf.BERRY), DressUp.load(app))
        dialog.dismiss()
        first.pause().stop().destroy()
        val again = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        ScreenshotSupport.awaitSettled(again)
        val home = ScreenshotSupport.allViews(again.window.decorView).filterIsInstance<PersonView>().single()
        assertEquals(DressScarf.BERRY, home.spec.scarf)
        assertTrue(home.contentDescription.contains(DressScarf.BERRY.label))
        TenkiWidgetProvider().onUpdate(app, manager, intArrayOf(id))
        assertFalse(initial.sameAs(widgetImage()))
    }
}
