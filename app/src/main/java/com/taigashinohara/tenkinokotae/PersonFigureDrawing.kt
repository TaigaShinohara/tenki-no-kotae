package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path

/** One drawing of the person: what today's [spec] means for every part. */
internal class Figure(
    canvas: Canvas,
    val spec: PersonSpec,
    val bareHead: Bitmap?,
    val bitmap: (Int) -> Bitmap
) : PersonPen(canvas) {
    val rain = spec.raincoat
    val cut = if (rain) Cut.RAIN else when (spec.garment) {
        PersonGarment.TEE_SHORTS -> Cut.TEE
        PersonGarment.SHIRT -> Cut.SHIRT
        PersonGarment.CARDIGAN -> Cut.CARDIGAN
        PersonGarment.SWEATER_OUTER -> Cut.JACKET
        PersonGarment.COAT -> Cut.OVERCOAT
        PersonGarment.COAT_SCARF -> Cut.WOOL
        PersonGarment.DOWN_GLOVES -> Cut.DOWN
    }
    val winter = cut == Cut.WOOL || cut == Cut.DOWN
    val umbrella = spec.held == PersonHeld.OPEN || spec.held == PersonHeld.PARASOL
    /** How far the down jacket's thick sleeves stand out from the other outfits' arms. */
    val puff = if (cut == Cut.DOWN) 24f else 0f
    val gx = if (umbrella) 177f else 159f
    val gy = if (umbrella) 441f else 569f

    // The raincoat is a single hooded picture and is never worn automatically.
    val posable = !rain
    // Viewer's sides whose arm leaves its rest (to the head, or across the chest);
    // a hand holding something stays where it is.
    val aching: List<Float> = when {
        (spec.mood != PersonMood.PRESSURE && spec.mood != PersonMood.FREEZING) || !posable -> emptyList()
        spec.held == PersonHeld.NONE -> listOf(-1f, 1f)
        else -> listOf(-1f)
    }
    // The raincoat keeps its own picture; every other outfit can be dyed.
    val design = spec.top.takeIf { it != DressTop.AUTO && !rain }
    val weave = design?.let(DressFabric::shader)

    fun draw() {
        when {
            spec.mood == PersonMood.WIND && posable -> braced()
            spec.mood == PersonMood.HOT && posable -> slumped()
            else -> figure()
        }
    }

    /** Heat: the upper body sags to one side while the feet stay put. */
    private fun slumped() {
        val hip = hip()
        val sag = 0.10f * 440f / (hip - 220f)
        saved {
            canvas.clipRect(-420f, hip, 420f, 1040f)
            figure()
        }
        saved {
            skewAbout(hip, sag)
            canvas.clipRect(-420f, -200f, 420f, hip + 1f)
            figure()
        }
    }

    // Split below the hem, so that a long coat moves in one piece.
    private fun hip(): Float = when (cut) {
        Cut.OVERCOAT, Cut.WOOL, Cut.DOWN -> 700f
        Cut.CARDIGAN -> 720f
        else -> 660f
    }

    /** Feet planted wide, body leaning into a wind from the left. Skew keeps the soles flat. */
    private fun braced() {
        val hip = hip()
        val stride = minOf(0.21f * 340f / (1000f - hip), 0.34f)
        val lean = 0.17f * 440f / (hip - 220f)
        fun sheared(k: Float, region: Path) = saved {
            skewAbout(hip, k)
            canvas.clipPath(region)
            figure()
        }
        // The crotch opens as the legs part.
        if (hip == 660f && cut != Cut.TEE) {
            fill(path { moveTo(-8f, hip - 4f); lineTo(8f, hip - 4f); lineTo(0f, 685f); close() }, 0xff202361.toInt())
        }
        sheared(-stride, path { addRect(-420f, hip, 0.5f, 1040f, Path.Direction.CW) })
        sheared(stride, path { addRect(-0.5f, hip, 420f, 1040f, Path.Direction.CW) })
        sheared(lean, path { addRect(-420f, -200f, 420f, hip + 1f, Path.Direction.CW) })
    }

    /** The standing figure, painted back to front. */
    private fun figure() {
        if (umbrella) umbrella()
        hair()
        body()
        if (spec.mood == PersonMood.COLDER && posable) shrug()
        // The grown rain-bob head meets the body with a plain neck.
        if (spec.visibleHair == DressHair.RAINDROP) rainNeck()
        muffler()
        headwear()
        if (spec.mood != PersonMood.NONE) expression()
        if (aching.isNotEmpty()) {
            if (spec.mood == PersonMood.FREEZING) hugSelf() else holdHead()
        }
        if (spec.mood == PersonMood.FREEZING) tremble()
        if (spec.held != PersonHeld.NONE) {
            if (spec.held == PersonHeld.FOLDED) folded()
            hand(gx, gy, gripping = true)
        }
    }
}
