package com.taigashinohara.tenkinokotae

import android.view.View
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot tests for the 「今日の人」 figure itself, focused on the
 * umbrella area rebuilt in v0.1.32–v0.1.34 (rain umbrella, parasol,
 * raincoat asset, uchiwa). Each case renders a [PersonView] at a fixed size
 * with native graphics, checks the bitmap is not blank, and compares
 * against the golden in src/test/roborazzi.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PersonFigureScreenshotTest {

    private fun render(spec: PersonSpec, golden: String) {
        val view = PersonView(RuntimeEnvironment.getApplication(), spec)
        val w = 720
        val h = 1080
        view.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, w, h)
        val bitmap = ScreenshotSupport.drawToBitmap(view)
        ScreenshotSupport.assertNotBlank(bitmap, golden)
        bitmap.captureRoboImage(ScreenshotSupport.goldenFile(golden))
    }

    @Test
    fun parasol_rank2_cardigan() {
        // The combination that fell back to the broken prop until v0.1.33.
        val spec = PersonFigure.spec(2, Rules.UmbrellaLevel.NONE, uvMax = 9.0)
        assertEquals(PersonHeld.PARASOL, spec.held)
        render(spec, "figure_parasol_rank2.png")
    }

    @Test
    fun parasol_rank5_portrait() {
        val spec = PersonFigure.spec(5, Rules.UmbrellaLevel.NONE, uvMax = 9.0)
        assertEquals(PersonHeld.PARASOL, spec.held)
        assertEquals(PersonGarment.COAT_SCARF, spec.garment)
        render(spec, "figure_parasol_rank5.png")
    }

    @Test
    fun rainUmbrella_open_rank1() {
        val spec = PersonFigure.spec(1, Rules.UmbrellaLevel.NEED, uvMax = 1.0)
        assertEquals(PersonHeld.OPEN, spec.held)
        render(spec, "figure_rain_rank1.png")
    }

    @Test
    fun rainUmbrella_rank5WithCap() {
        // The cap must leave the pale fist and the umbrella shaft visible.
        // Not an automatic combination any more; the layering stays covered.
        val spec = PersonFigure.spec(5, Rules.UmbrellaLevel.NEED, uvMax = 6.0)
            .copy(head = PersonHead.CAP, hat = true)
        render(spec, "figure_rain_rank5_cap.png")
    }

    @Test
    fun rainUmbrella_rank6WithKnitCapAndMask() {
        val spec = PersonFigure.spec(
            6, Rules.UmbrellaLevel.NEED, uvMax = 1.0, snow = true, daytimeHumidityAvg = 35.0
        )
        assertEquals(PersonHead.KNITCAP, spec.visibleHead)
        render(spec, "figure_rain_rank6_knitcap.png")
    }

    @Test
    fun compactUmbrella_rank3() {
        val spec = PersonFigure.spec(3, Rules.UmbrellaLevel.FOLDING, uvMax = 1.0)
        assertEquals(PersonHeld.FOLDED, spec.held)
        render(spec, "figure_folding_rank3.png")
    }

    @Test
    fun rainUmbrella_open_rank3() {
        // A 傘がいる day keeps the rank's own clothes.
        val spec = PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, uvMax = 1.0)
        assertEquals(false, spec.raincoat)
        assertEquals(PersonHeld.OPEN, spec.held)
        render(spec, "figure_rain_rank3.png")
    }

    @Test
    fun raincoatAsset_rank3() {
        // Not worn automatically; the drawing code stays covered.
        render(PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, uvMax = 1.0).copy(raincoat = true),
            "figure_raincoat_rank3.png")
    }

    @Test
    fun uchiwa_rank0() {
        // The fan handle must meet the short-sleeved arm at its grip.
        val spec = PersonFigure.spec(0, Rules.UmbrellaLevel.NONE, uvMax = 3.0)
        assertEquals(PersonHeld.UCHIWA, spec.held)
        render(spec, "figure_uchiwa_rank0.png")
    }

    @Test
    fun coatWithoutScarf() {
        render(PersonFigure.spec(5, Rules.UmbrellaLevel.NONE, 1.0).copy(neck = PersonNeck.NONE),
            "figure_coat_without_scarf.png")
    }

    @Test
    fun downWithTowel() {
        render(PersonFigure.spec(6, Rules.UmbrellaLevel.NEED, 1.0, snow = true)
            .copy(neck = PersonNeck.TOWEL), "figure_down_towel.png")
    }

    @Test
    fun hoodWithScarf() {
        render(PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, 1.0).copy(raincoat = true, neck = PersonNeck.MUFFLER),
            "figure_hood_scarf.png")
    }
}
