package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PersonWardrobeTest {
    @Test
    fun everySelectableCombinationChangesTheWidgetImageAndFits() {
        val margin = 12
        val w = 192
        val h = 384
        val image = Bitmap.createBitmap(w + margin * 2, h + margin * 2, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(image.width * image.height)
        val canvas = Canvas(image)
        val context = RuntimeEnvironment.getApplication()
        var count = 0
        for (outfit in 0..7) {
            val base = if (outfit == 7) PersonFigure.spec(3, Rules.UmbrellaLevel.NEED, 0.0).copy(raincoat = true)
                else PersonFigure.spec(outfit, Rules.UmbrellaLevel.NONE, 0.0)
            val heads = if (outfit == 7) listOf(PersonHead.NONE) else PersonHead.entries
            val seen = HashSet<Int>()
            for (head in heads) for (face in 0..3) for (held in PersonHeld.entries) {
                val neckImages = mutableListOf<IntArray>()
                for (neck in PersonNeck.entries) {
                    val spec = base.copy(head = head, mask = face and 1 != 0, sunglasses = face and 2 != 0,
                        neck = neck, held = held)
                    image.eraseColor(Color.TRANSPARENT)
                    PersonComposer.draw(canvas, context, spec, margin.toFloat(), margin.toFloat(), w.toFloat(), h.toFloat())
                    image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
                    assertTrue("An option made no visible change: $spec", seen.add(pixels.contentHashCode()))
                    var painted = 0
                    for (j in pixels.indices) {
                        if (Color.alpha(pixels[j]) < 16) continue
                        val x = j % image.width - margin
                        val y = j / image.width - margin
                        if (x !in 0 until w || y !in 0 until h) {
                            throw AssertionError("Paint outside widget at ($x, $y): $spec")
                        }
                        painted++
                    }
                    assertTrue("Missing silhouette: $spec", painted > w * h / 10)
                    neckImages.add(pixels.copyOf())
                    count++
                }
                // Only the neckline changes. Hats, face, hand and hem keep the same registration.
                for (other in neckImages.drop(1)) {
                    for (j in pixels.indices) {
                        if (neckImages[0][j] == other[j]) continue
                        val x = j % image.width - margin
                        val y = j / image.width - margin
                        if (x !in w / 3..w * 2 / 3 || y !in h / 4..h * 3 / 5) {
                            throw AssertionError("Neck selection moved another part at ($x, $y), outfit $outfit")
                        }
                    }
                }
            }
        }
        assertEquals(1320, count)
        image.recycle()
    }
}
