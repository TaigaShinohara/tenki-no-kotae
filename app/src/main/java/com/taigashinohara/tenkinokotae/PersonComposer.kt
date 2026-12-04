package com.taigashinohara.tenkinokotae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF

/** All tailoring coordinates refer to the original, 1024px-tall portraits, centred on the nose. */
object PersonComposer {
    internal const val HEIGHT = 1024f
    private val bitmaps = HashMap<Int, Bitmap>()

    internal fun headroom(spec: PersonSpec): Float = when {
        spec.held == PersonHeld.OPEN || spec.held == PersonHeld.PARASOL -> 158f
        spec.visibleHead != PersonHead.NONE -> 55f
        else -> maxOf(0f, -spec.visibleHair.top)
    }

    fun draw(canvas: Canvas, ctx: Context, spec: PersonSpec, left: Float, top: Float, width: Float, height: Float) {
        if (width <= 0 || height <= 0) return
        val above = headroom(spec)
        val halfWidth = when (spec.held) {
            // Leaning into the wind carries the canopy further to the left.
            PersonHeld.OPEN, PersonHeld.PARASOL -> if (spec.mood == PersonMood.WIND) 420f else 327f
            PersonHeld.UCHIWA -> 316f
            else -> 235f
        }
        fun bitmap(id: Int) = synchronized(bitmaps) {
            bitmaps.getOrPut(id) { BitmapFactory.decodeResource(ctx.resources, id) }
        }
        val hair = spec.visibleHair
        val bareHead = if (hair == DressHair.ORIGINAL) null else bitmap(hair.art)
        val xMin = minOf(-halfWidth, hair.left)
        val xMax = maxOf(halfWidth, hair.left + (bareHead?.width ?: 0))
        val scale = minOf(width / (xMax - xMin + 12), height / (HEIGHT + above + 12))
        val save = canvas.save()
        canvas.translate(left + width / 2 - (xMin + xMax) * scale / 2, top + height / 2 + (above - HEIGHT) * scale / 2)
        canvas.scale(scale, scale)
        try {
            Figure(canvas, spec, bareHead, ::bitmap).draw()
        } finally {
            canvas.restoreToCount(save)
        }
    }
}

private val ink = 0xff192052.toInt()
private val skin = 0xffc3e9fb.toInt()
private val glove = 0xff344b83.toInt()

// Silhouette in person_rank5.png source pixels. The open neckline and the gap
// between the two tails exclude the original skin, coat collar and buttons.
private val woolOutline = Path().apply {
    moveTo(153f, 305f)
    quadTo(134f, 307f, 134f, 327f)
    quadTo(123f, 343f, 134f, 356f)
    cubicTo(125f, 379f, 113f, 433f, 117f, 462f)
    quadTo(117f, 470f, 140f, 471f)
    quadTo(155f, 474f, 167f, 471f)
    quadTo(168f, 420f, 180f, 381f)
    quadTo(201f, 385f, 222f, 381f)
    cubicTo(237f, 427f, 240f, 486f, 235f, 537f)
    quadTo(256f, 544f, 287f, 535f)
    cubicTo(294f, 486f, 292f, 422f, 268f, 361f)
    quadTo(284f, 342f, 271f, 326f)
    quadTo(271f, 309f, 251f, 305f)
    quadTo(243f, 305f, 232f, 314f)
    quadTo(203f, 335f, 173f, 315f)
    quadTo(163f, 307f, 153f, 305f)
    close()
}

/** The inside edge of the resting sleeve is cut only when that arm changes pose. */
private enum class Cut(val sleeve: Int, val seam: Float, val hem: Float, val flare: Float = 0f) {
    TEE(0xfffafbfc.toInt(), 88f, 638f),
    SHIRT(0xffa1ccee.toInt(), 92f, 636f),
    CARDIGAN(0xff789cb9.toInt(), 94f, 642f),
    JACKET(0xffd5c7b5.toInt(), 94f, 640f),
    OVERCOAT(0xff232f69.toInt(), 100f, 638f),
    WOOL(0xff23377a.toInt(), 100f, 687f),
    DOWN(0xff324487.toInt(), 113f, 685f),
    RAIN(0xff243b78.toInt(), 98f, 638f, 3f)
}

private class Figure(
    private val canvas: Canvas,
    private val spec: PersonSpec,
    private val bareHead: Bitmap?,
    private val bitmap: (Int) -> Bitmap
) {
    private val rain = spec.wearsRaincoat
    private val cut = if (rain) Cut.RAIN else when (spec.garment) {
        PersonGarment.TEE_SHORTS -> Cut.TEE
        PersonGarment.SHIRT -> Cut.SHIRT
        PersonGarment.CARDIGAN -> Cut.CARDIGAN
        PersonGarment.SWEATER_OUTER -> Cut.JACKET
        PersonGarment.COAT -> Cut.OVERCOAT
        PersonGarment.COAT_SCARF -> Cut.WOOL
        PersonGarment.DOWN_GLOVES -> Cut.DOWN
    }
    private val winter = cut == Cut.WOOL || cut == Cut.DOWN
    private val umbrella = spec.held == PersonHeld.OPEN || spec.held == PersonHeld.PARASOL
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val gx = if (umbrella) 177f else 159f
    private val gy = if (umbrella) 441f else 569f

    // The raincoat is a single hooded picture and is never worn automatically.
    private val posable = !rain
    // Viewer's sides whose arm leaves its rest (to the head, or across the chest);
    // a hand holding something stays where it is.
    private val aching: List<Float> = when {
        (spec.mood != PersonMood.PRESSURE && spec.mood != PersonMood.FREEZING) || !posable -> emptyList()
        spec.held == PersonHeld.NONE -> listOf(-1f, 1f)
        else -> listOf(-1f)
    }
    // The raincoat keeps its own picture; every other outfit can be dyed.
    private val design = spec.top.takeIf { it != DressTop.AUTO && !rain }
    private val weave = design?.let(DressFabric::shader)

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
            canvas.translate(0f, hip)
            canvas.skew(sag, 0f)
            canvas.translate(0f, -hip)
            canvas.clipRect(-420f, -200f, 420f, hip + 1f)
            figure()
        }
    }

    // Split below the hem, so that a long coat moves in one piece.
    private fun hip(): Float = when (cut) {
        Cut.OVERCOAT, Cut.WOOL, Cut.DOWN -> 700f
        else -> 660f
    }

    /** Feet planted wide, body leaning into a wind from the left. Skew keeps the soles flat. */
    private fun braced() {
        val hip = hip()
        val stride = minOf(0.21f * 340f / (1000f - hip), 0.34f)
        val lean = 0.17f * 440f / (hip - 220f)
        fun sheared(k: Float, region: Path) = saved {
            canvas.translate(0f, hip)
            canvas.skew(k, 0f)
            canvas.translate(0f, -hip)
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

    private fun figure() {
        if (umbrella) umbrella()
        if (bareHead != null) {
            val hair = spec.visibleHair
            sized {
                // The grown picture's own neck is too wide; rainNeck() replaces it.
                if (hair == DressHair.RAINDROP) canvas.clipOutRect(-34f, 304f, 34f, 330f)
                image(bareHead, hair.left, hair.top, bareHead.width.toFloat(), bareHead.height.toFloat())
            }
            if (spec.sweat && spec.mood != PersonMood.HOT) {
                // A short drop on the temple remains visible on all four silhouettes.
                fill(path {
                    moveTo(-68f, 155f)
                    cubicTo(-73f, 164f, -84f, 177f, -75f, 183f)
                    cubicTo(-59f, 191f, -67f, 167f, -68f, 155f)
                    close()
                }, 0xff7fc8de.toInt(), 2f)
            }
        }
        val source = bitmap(if (spec.raincoat) R.drawable.outfit_raincoat else PersonFigure.art(spec.garment).resource)
        val clothed = if (design != null && !winter) {
            val id = PersonFigure.art(spec.garment).resource
            DressFabric.dye(id, design, source, -source.width / 2f, 0f, 1f, 1f)
        } else source
        if (winter) {
            winterBody(source)
        } else if (spec.held == PersonHeld.NONE && aching.isEmpty()) {
            portrait(clothed)
        } else {
            val holding = spec.held != PersonHeld.NONE
            if (holding) arm(raised = true)
            // Behind the cut overcoat, close its side from under the arm down to the flared skirt.
            if (cut == Cut.OVERCOAT) for (side in if (holding) aching + 1f else aching) {
                fun edge() = path { moveTo(side * 79f, 430f); quadTo(side * 104f, 540f, side * 124f, 632f) }
                clothFill(edge().apply { lineTo(side * 127f, 634f); lineTo(side * 119f, 666f); lineTo(side * 101f, 678f); lineTo(side * 79f, 678f); close() })
                stroke(edge(), ink, 6f)
            }
            saved {
                if (holding) canvas.clipOutPath(innerArmCut(1f))
                for (side in aching) {
                    canvas.clipOutPath(innerArmCut(side))
                    // The resting fingertips reach a little inside the seam.
                    if (cut != Cut.OVERCOAT) {
                        canvas.clipOutRect(minOf(side * 85f, side * 150f), cut.hem, maxOf(side * 85f, side * 150f), 692f)
                    }
                }
                portrait(clothed)
            }
            // The cut also takes the short sleeve of the raised arm; put it back over the shirt.
            if (holding && cut == Cut.TEE) shortSleeve()
            // Restore the side seam that used to be the inside outline of the resting arm.
            for (side in if (holding) aching + 1f else aching) {
                if (side in aching) {
                    stroke(path { moveTo(side * (cut.seam - 8), 431f); quadTo(side * cut.seam, 530f, side * cut.seam, cut.hem - 5f) }, ink, 6f)
                    // The trouser edge the resting hand used to cover.
                    if (cut != Cut.TEE && cut != Cut.OVERCOAT) stroke(path { moveTo(side * 83f, 642f); lineTo(side * 85.5f, 702f) }, ink, 6f)
                } else if (cut != Cut.OVERCOAT) {
                    stroke(path { moveTo(cut.seam - 8, 431f); quadTo(cut.seam, 530f, cut.seam, cut.hem) }, ink, 6f)
                }
            }
        }
        if (spec.mood == PersonMood.COLDER && posable) shrug()
        // The grown rain-bob head meets the body with a plain neck.
        if (spec.visibleHair == DressHair.RAINDROP) rainNeck()
        neck()
        headwear()
        face()
        if (aching.isNotEmpty()) {
            if (spec.mood == PersonMood.FREEZING) hugSelf() else holdHead()
        }
        if (spec.mood == PersonMood.FREEZING) tremble()
        if (spec.held != PersonHeld.NONE) {
            when (spec.held) {
                PersonHeld.UCHIWA -> fan()
                PersonHeld.FOLDED -> folded()
                else -> Unit
            }
            hand(gx, gy, gripping = true)
        }
    }

    /** The rain bob is a small picture; grow it from the neck to match the other heads. */
    private inline fun sized(block: () -> Unit) = saved {
        if (spec.visibleHair == DressHair.RAINDROP) canvas.scale(1.16f, 1.16f, 0f, 320f)
        block()
    }

    private inline fun saved(block: () -> Unit) {
        val n = canvas.save()
        try { block() } finally { canvas.restoreToCount(n) }
    }

    private inline fun path(build: Path.() -> Unit) = Path().apply(build)

    private fun stroke(shape: Path, color: Int, width: Float) {
        paint.color = color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        canvas.drawPath(shape, paint)
    }

    private fun fill(shape: Path, color: Int, outline: Float = 0f) {
        paint.color = color
        paint.style = Paint.Style.FILL
        canvas.drawPath(shape, paint)
        if (outline > 0f) stroke(shape, ink, outline)
    }

    /** Parts of the garment drawn here take the chosen fabric, like the dyed picture. */
    private fun clothFill(shape: Path) {
        paint.shader = weave
        fill(shape, if (weave == null) cut.sleeve else -1)
        paint.shader = null
    }

    private fun clothStroke(shape: Path, width: Float) {
        paint.shader = weave
        stroke(shape, if (weave == null) cut.sleeve else -1, width)
        paint.shader = null
    }

    private fun shortSleeve() {
        fun edge() = path {
            moveTo(66f, 357f)
            cubicTo(96f, 366f, 116f, 394f, 130f, 442f)
            quadTo(112f, 456f, 88f, 452f)
        }
        clothFill(edge().apply { quadTo(72f, 436f, 70f, 396f); close() })
        stroke(edge(), ink, 6f)
    }

    private fun image(img: Bitmap, x: Float, y: Float, w: Float, h: Float, src: Rect? = null) {
        paint.style = Paint.Style.FILL
        paint.color = android.graphics.Color.WHITE
        canvas.drawBitmap(img, src, RectF(x, y, x + w, y + h), paint)
    }

    /** Everything outside the torso seam on one side (1 = the viewer's right). */
    private fun innerArmCut(side: Float) = Path().apply {
        if (cut == Cut.OVERCOAT) {
            // Only the arm and its hand: the pocket and the flared skirt stay as drawn.
            moveTo(side * 103f, 366f)
            lineTo(side * 80f, 395f)
            lineTo(side * 79f, 430f)
            lineTo(side * 90f, 520f)
            lineTo(side * 99f, 606f)
            lineTo(side * 101f, 674f)
            lineTo(side * 117f, 662f)
            lineTo(side * 125f, 630f)
            lineTo(side * 160f, 606f)
            lineTo(side * 260f, 606f)
            lineTo(side * 260f, 366f)
            close()
            return@apply
        }
        moveTo(side * 103f, 366f)
        quadTo(side * (cut.seam - 4), 395f, side * (cut.seam - 8), 430f)
        quadTo(side * cut.seam, 520f, side * cut.seam, cut.hem)
        lineTo(side * (cut.seam + cut.flare), 690f)
        lineTo(side * 260f, 690f)
        lineTo(side * 260f, 366f)
        close()
    }

    /** Hands pressed to the temples, elbows down and out. */
    private fun holdHead() {
        for (side in aching) saved {
            canvas.scale(side, 1f)
            fun outerEdge() = path {
                moveTo(66f, 357f)
                cubicTo(104f, 372f, 150f, 412f, 150f, 446f)
                cubicTo(150f, 474f, 112f, 476f, 94f, 452f)
                cubicTo(86f, 442f, 78f, 432f, 70f, 424f)
            }
            fun limb(shape: Path) = if (cut == Cut.TEE) fill(shape, skin) else clothFill(shape)
            limb(outerEdge().apply { close() })
            stroke(outerEdge(), ink, 6f)
            limb(path {
                moveTo(150f, 446f)
                cubicTo(150f, 390f, 130f, 300f, 108f, 232f)
                lineTo(70f, 246f)
                cubicTo(86f, 310f, 100f, 380f, 104f, 440f)
                quadTo(126f, 468f, 150f, 446f)
                close()
            })
            stroke(path { moveTo(150f, 448f); cubicTo(150f, 390f, 130f, 300f, 108f, 232f) }, ink, 6f)
            stroke(path { moveTo(70f, 246f); cubicTo(86f, 310f, 100f, 380f, 106f, 428f) }, ink, 6f)
            if (cut == Cut.TEE) {
                fun top() = path { moveTo(66f, 357f); cubicTo(90f, 366f, 112f, 384f, 128f, 405f) }
                clothFill(top().apply { lineTo(98f, 446f); lineTo(70f, 424f); close() })
                stroke(top().apply { lineTo(98f, 446f) }, ink, 6f)
            } else {
                stroke(path { moveTo(75f, 262f); lineTo(111f, 250f) }, ink, 4f)
            }
            saved {
                canvas.translate(80f, 210f)
                canvas.rotate(-22f)
                canvas.scale(1.4f, 1.4f)
                hand(0f, 0f, gripping = false)
            }
        }
    }

    /** Shoulders drawn up toward the ears, with the neck sunk between them. */
    private fun shrug() {
        for (side in listOf(-1f, 1f)) saved {
            canvas.scale(side, 1f)
            fun top() = path {
                moveTo(22f, 340f)
                cubicTo(46f, 336f, 52f, 306f, 82f, 304f)
                cubicTo(112f, 304f, 118f, 360f, 122f, 446f)
            }
            clothFill(top().apply { lineTo(96f, 446f); quadTo(92f, 384f, 22f, 352f); close() })
            stroke(top(), ink, 6f)
            // Motion ticks above the raised shoulder.
            stroke(path { moveTo(112f, 296f); lineTo(134f, 274f) }, ink, 7f)
            stroke(path { moveTo(126f, 322f); lineTo(154f, 312f) }, ink, 7f)
        }
    }

    /** Both arms wrapped across the chest against the cold. */
    private fun hugSelf() {
        for (side in aching) saved {
            canvas.scale(side, 1f)
            val y = if (side > 0) 486f else 530f
            val arm = path {
                moveTo(86f, 392f)
                cubicTo(122f, 440f, 140f, y + 12f, 100f, y + 16f)
                quadTo(40f, y + 12f, -44f, y - 24f)
            }
            stroke(arm, ink, 52f)
            if (cut == Cut.TEE) stroke(arm, skin, 40f) else clothStroke(arm, 40f)
            if (cut == Cut.TEE) {
                val short = path { moveTo(74f, 378f); quadTo(100f, 400f, 112f, 438f) }
                stroke(short, ink, 52f)
                clothStroke(short, 40f)
            }
            hand(-52f, y - 28f, gripping = false)
        }
    }

    private fun tremble() {
        for (side in listOf(-1f, 1f)) saved {
            canvas.scale(side, 1f)
            for ((x, y) in listOf(150f to 250f, 168f to 610f)) {
                stroke(path { moveTo(x, y); lineTo(x - 12, y + 20); lineTo(x + 8, y + 30); lineTo(x - 4, y + 52) },
                    0xff4a628c.toInt(), 9f)
            }
        }
    }

    private fun drop(x: Float, y: Float, size: Float) = saved {
        canvas.translate(x, y)
        canvas.scale(size, size)
        fill(path {
            moveTo(0f, -22f)
            cubicTo(-4f, -10f, -17f, 2f, -13f, 12f)
            cubicTo(-7f, 24f, 11f, 22f, 13f, 10f)
            cubicTo(15f, -1f, 3f, -12f, 0f, -22f)
            close()
        }, 0xff7fc8de.toInt(), 5f / size)
    }

    private fun originalPortrait(img: Bitmap) = image(img, -img.width / 2f, 0f, img.width.toFloat(), 1024f)

    private fun portrait(img: Bitmap) {
        if (bareHead == null) originalPortrait(img) else saved {
            // Overlap the last two pixels of the hair sprite's neck with the body.
            val neckSeam = spec.visibleHair.top + bareHead.height - 2f
            canvas.clipRect(-img.width / 2f, neckSeam, img.width / 2f, 1024f)
            originalPortrait(img)
        }
    }

    private fun winterBody(source: Bitmap) {
        // The trouser and boot silhouettes are retained; exclude the old gloves and baked-in chills.
        saved {
            canvas.clipPath(path {
                moveTo(-87f, 681f)
                lineTo(87f, 681f)
                lineTo(94f, 770f)
                lineTo(83f, 880f)
                lineTo(87f, 916f)
                lineTo(143f, 948f)
                lineTo(143f, 1024f)
                lineTo(-143f, 1024f)
                lineTo(-143f, 948f)
                lineTo(-87f, 916f)
                lineTo(-83f, 880f)
                lineTo(-94f, 770f)
                close()
            })
            portrait(source)
        }
        if (-1f !in aching) saved { canvas.scale(-1f, 1f); arm(raised = false); hand(128f, 631f, gripping = false) }
        if (1f !in aching) {
            arm(raised = spec.held != PersonHeld.NONE)
            if (spec.held == PersonHeld.NONE) hand(128f, 631f, gripping = false)
        }
        val down = cut == Cut.DOWN
        val half = if (down) 124f else 110f
        // The same head stays registered when the neckline or the arm pose changes.
        saved {
            canvas.clipRect(-205f, 0f, 205f, 326f)
            portrait(bitmap(R.drawable.person_rank1))
            // The rain bob draws its own face, so the shivering mouth stays off it.
            if (down && spec.visibleHair != DressHair.RAINDROP) {
                canvas.clipRect(-44f, 251f, 44f, 286f)
                originalPortrait(source)
            }
        }
        fill(path {
            moveTo(-22f, 312f)
            lineTo(-22f, 342f)
            quadTo(0f, 365f, 22f, 342f)
            lineTo(22f, 312f)
            close()
        }, skin)
        val id = if (down) R.drawable.down_front else R.drawable.coat_front
        val front = bitmap(id).let { plain ->
            if (design == null) plain else DressFabric.dye(
                id, design, plain, -half, 318f, half * 2 / plain.width, (cut.hem - 318f) / plain.height
            )
        }
        image(front, -half, 318f, half * 2, cut.hem - 318f)
        shiver()
    }

    private fun shiver() {
        // The freezing state draws its own, larger tremble.
        if (spec.shiver && spec.mood != PersonMood.FREEZING) {
            for (side in listOf(-1f, 1f)) saved {
                canvas.scale(side, 1f)
                stroke(path { moveTo(208f, 490f); lineTo(201f, 501f); lineTo(211f, 505f); lineTo(204f, 518f) },
                    0xff62799d.toInt(), 4f)
            }
        }
    }

    /** The sleeve and hand share one wrist. The short sleeve stops above the elbow. */
    private fun arm(raised: Boolean) {
        val broad = cut == Cut.DOWN
        val width = when (cut) {
            Cut.DOWN -> 57f
            Cut.WOOL, Cut.OVERCOAT, Cut.RAIN -> 43f
            else -> 38f
        }
        val sx = if (winter) 80f else 68f
        val sy = if (rain) 393f else 378f
        val wx = if (raised) gx - 10f else 128f
        val wy = if (raised) gy + 9f else 619f
        val elbowY = if (umbrella && raised) 508f else 544f
        val center = path {
            moveTo(sx, sy)
            cubicTo(sx + 19, sy + 6, 104f, elbowY - 54, 120f, elbowY - 10)
            quadTo(128f, elbowY + 14, wx, wy)
        }
        if (cut == Cut.TEE) {
            stroke(center, ink, 42f)
            stroke(center, skin, 31f)
            if (!raised) {
                val short = path { moveTo(sx, sy); quadTo(87f, 389f, 101f, 446f) }
                stroke(short, ink, 50f)
                clothStroke(short, 40f)
            }
        } else {
            stroke(center, ink, width + 10)
            clothStroke(center, width)
            if (raised) {
                // A seam perpendicular to the forearm separates the cuff from the fist.
                val dx = wx - 128f
                val dy = wy - (elbowY + 14f)
                val length = kotlin.math.hypot(dx, dy)
                val ux = dx / length
                val uy = dy / length
                val cx = wx - ux * 12
                val cy = wy - uy * 12
                val radius = width * 0.43f
                stroke(path {
                    moveTo(cx - uy * radius, cy + ux * radius)
                    lineTo(cx + uy * radius, cy - ux * radius)
                }, ink, 3.5f)
            }
        }
        if (broad) {
            stroke(path { moveTo(90f, 438f); quadTo(108f, 450f, 126f, 439f) }, ink, 4f)
        }
    }

    private fun hand(x: Float, y: Float, gripping: Boolean) = saved {
        canvas.translate(x, y)
        val mitten = spec.mittens && !rain
        val w = if (mitten) 19f else 15f
        val h = if (gripping) 20f else 26f
        fill(path {
            moveTo(-w, 2f)
            quadTo(-w - 3, -h + 2, -3f, -h)
            quadTo(w - 1, -h - 3, w, -6f)
            quadTo(w + 4, 8f, w - 4, h - 2)
            quadTo(-3f, h + 8, -w, 12f)
            close()
        }, if (mitten) glove else skin, 5f)
        stroke(path { moveTo(-w + 2, 0f); quadTo(-4f, -8f, 4f, -4f) }, ink, 3.5f)
        if (gripping && !mitten) stroke(path { moveTo(4f, 4f); quadTo(10f, 6f, 14f, 3f) }, ink, 2.5f)
    }

    private fun neck() {
        if (spec.neck == PersonNeck.NONE) return
        val towel = spec.neck == PersonNeck.TOWEL
        saved {
            canvas.translate(0f, if (rain) 351f else 322f)
            if (rain) canvas.scale(0.91f, 0.89f)
            if (spec.scarf.art != 0) {
                val knit = bitmap(spec.scarf.art)
                val height = 220f
                val width = knit.width * height / knit.height
                image(knit, -width / 2, -19f, width, height)
                return@saved
            }
            if (towel) {
                val fabric = 0xffe5eff5.toInt()
                val fold = 0xffa9bfce.toInt()
                // An open towel hangs from the shoulders; leave the collar visible between its ends.
                for (side in listOf(-1f, 1f)) saved {
                    canvas.scale(side, 1f)
                    val end = if (side < 0) 114f else 129f
                    fill(path {
                        moveTo(25f, 1f)
                        quadTo(45f, 0f, 58f, 22f)
                        quadTo(69f, 59f, 64f, end)
                        quadTo(49f, end + 5, 33f, end)
                        quadTo(37f, 69f, 34f, 43f)
                        quadTo(32f, 24f, 21f, 17f)
                        close()
                    }, fabric, 4.5f)
                    stroke(path { moveTo(39f, 29f); quadTo(49f, 54f, 47f, 80f) }, fold, 2.5f)
                    for (offset in listOf(5f, 11f)) {
                        stroke(path { moveTo(36f, end - offset); quadTo(49f, end + 2 - offset, 61f, end - offset) }, fold, 2.5f)
                    }
                }
                return@saved
            }
            // Register the knitted wrap to the same neckline as the towel.
            canvas.scale(0.97f, 0.97f)
            canvas.translate(-202.5f, -322f)
            canvas.clipPath(woolOutline)
            val coat = bitmap(R.drawable.person_rank5)
            image(coat, 0f, 0f, coat.width.toFloat(), coat.height.toFloat())
        }
    }

    private fun headwear() {
        if (spec.mood == PersonMood.WIND && spec.visibleHead != PersonHead.NONE) {
            // Blown off downwind, under the streaming hair.
            saved {
                canvas.translate(268f, 335f)
                canvas.rotate(32f)
                canvas.scale(0.75f, 0.75f)
                canvas.translate(0f, -42f)
                hat()
            }
            for (y in listOf(305f, 345f)) {
                stroke(path { moveTo(122f, y); quadTo(140f, y + 2f, 156f, y + 12f) }, ink, 6f)
            }
        } else hat()
    }

    private fun hat() {
        when (spec.visibleHead) {
            PersonHead.CAP -> image(bitmap(R.drawable.head_cap_only), -151f, -47f, 302f, 182f, Rect(258, 0, 724, 343))
            PersonHead.KNITCAP -> image(bitmap(R.drawable.head_knitcap_only), -150f, -47f, 300f, 175f, Rect(148, 0, 615, 311))
            PersonHead.NONE -> Unit
        }
    }

    private fun face() {
        val y = if (rain) 222f else 220f
        if (spec.mood != PersonMood.NONE) expression()
        if (spec.mask) image(bitmap(R.drawable.prop_mask), -78f, y + 14, 156f, 73f)
        if (spec.sunglasses) image(bitmap(R.drawable.prop_sunglasses), -83f, y - 31, 166f, 63f)
    }

    /** Paint over the portrait's dot eyes and mouth, then draw the state's face. */
    private fun expression() {
        // The raindrop bob has a smaller, lower face behind its fringe.
        if (spec.visibleHair == DressHair.RAINDROP) return sized { rainFace() }
        // The gale head sits a little further right than the original one.
        val dx = if (spec.visibleHair == DressHair.GALE) 1f else 0f
        for ((x, y) in listOf(-35f to 223f, 35f to 223f, 0f to 267f)) {
            paint.style = Paint.Style.FILL
            paint.color = 0xffc2e9fb.toInt()
            // The down portrait's shivering mouth is wider than the dot mouth.
            val wide = if (cut == Cut.DOWN && x == 0f) 16f else 0f
            canvas.drawOval(RectF(dx + x - 22f - wide, y - 17f, dx + x + 22f + wide, y + 17f), paint)
        }
        for (side in listOf(-1f, 1f)) saved {
            canvas.translate(dx + side * 35f, 223f)
            canvas.scale(side, 1f)
            when (spec.mood) {
                PersonMood.PRESSURE -> {
                    // Heavy lids over half a pupil, drooping toward the outside.
                    fill(path { moveTo(-13f, 0f); quadTo(-11f, 18f, 1f, 18f); quadTo(13f, 18f, 14f, 4f); close() }, ink)
                    stroke(path { moveTo(-23f, -3f); lineTo(23f, 5f) }, ink, 11f)
                }
                // Screwed shut against the wind: > <
                PersonMood.WIND -> stroke(path { moveTo(18f, -15f); lineTo(-14f, 1f); lineTo(18f, 14f) }, ink, 11f)
                // Only reached under a hat or hood, where the rain bob is hidden.
                PersonMood.RAIN -> dot(0f, 2f, 11f)
                // Shut tight, brows raised in the middle.
                PersonMood.COLDER -> {
                    stroke(path { moveTo(-14f, 4f); quadTo(0f, -8f, 16f, 6f) }, ink, 10f)
                    stroke(path { moveTo(-16f, -26f); lineTo(18f, -15f) }, ink, 8f)
                }
                // Blinking in surprise: wide round eyes.
                PersonMood.WARMER -> {
                    saved {
                        paint.style = Paint.Style.FILL
                        paint.color = 0xfffafbfc.toInt()
                        canvas.drawCircle(0f, 0f, 21f, paint)
                    }
                    stroke(path { addCircle(0f, 0f, 21f, Path.Direction.CW) }, ink, 7f)
                    dot(0f, 0f, 8f)
                }
                // Limp, sagging lids.
                PersonMood.HOT -> stroke(path { moveTo(-18f, -4f); quadTo(0f, 14f, 20f, 6f) }, ink, 11f)
                PersonMood.FREEZING -> {
                    stroke(path { moveTo(-18f, 2f); lineTo(18f, 2f) }, ink, 11f)
                    stroke(path { moveTo(-16f, -22f); lineTo(18f, -12f) }, ink, 8f)
                }
                PersonMood.NONE -> Unit
            }
        }
        saved {
            canvas.translate(dx, 267f)
            when (spec.mood) {
                PersonMood.PRESSURE ->
                    stroke(path { moveTo(-23f, 8f); quadTo(-11f, -9f, 0f, 1f); quadTo(11f, 11f, 23f, -4f) }, ink, 10f)
                PersonMood.WIND -> {
                    // Clenched teeth.
                    val mouth = path { addRoundRect(-24f, -11f, 24f, 15f, 9f, 9f, Path.Direction.CW) }
                    fill(mouth, 0xfffafbfc.toInt(), 8f)
                    stroke(path { moveTo(-21f, 2f); lineTo(21f, 2f) }, ink, 5f)
                }
                PersonMood.RAIN -> frown()
                PersonMood.COLDER -> stroke(path { moveTo(-13f, 6f); quadTo(0f, -6f, 13f, 6f) }, ink, 10f)
                PersonMood.WARMER -> fill(path { addOval(RectF(-10f, -6f, 10f, 18f), Path.Direction.CW) }, 0xff354a82.toInt(), 7f)
                PersonMood.HOT -> {
                    // Mouth hanging open, tongue out.
                    fill(path { moveTo(-24f, -6f); quadTo(0f, 2f, 24f, -6f); quadTo(18f, 22f, 0f, 22f); quadTo(-18f, 22f, -24f, -6f); close() }, 0xff354a82.toInt(), 7f)
                    fill(path { moveTo(-10f, 13f); lineTo(-10f, 27f); quadTo(0f, 40f, 10f, 27f); lineTo(10f, 13f); close() }, 0xffe99aa8.toInt(), 6f)
                }
                PersonMood.FREEZING -> {
                    // Chattering teeth.
                    val mouth = path { addRoundRect(-26f, -10f, 26f, 18f, 8f, 8f, Path.Direction.CW) }
                    fill(mouth, 0xfffafbfc.toInt(), 8f)
                    stroke(path {
                        moveTo(-24f, 4f); lineTo(-16f, -3f); lineTo(-8f, 10f); lineTo(0f, -3f)
                        lineTo(8f, 10f); lineTo(16f, -3f); lineTo(24f, 4f)
                    }, ink, 5f)
                }
                PersonMood.NONE -> Unit
            }
        }
        when (spec.mood) {
            PersonMood.WARMER -> drop(80f, 195f, 1.5f)
            PersonMood.HOT -> {
                drop(76f, 196f, 1.4f)
                drop(-80f, 235f, 1.1f)
                drop(120f, 300f, 1.0f)
            }
            else -> Unit
        }
    }

    private fun rainNeck() {
        paint.style = Paint.Style.FILL
        paint.color = 0xffc2e9fb.toInt()
        canvas.drawRect(-20f, 299f, 20f, 338f, paint)
        for (side in listOf(-1f, 1f)) stroke(path { moveTo(side * 21f, 301f); lineTo(side * 21f, 337f) }, ink, 8f)
    }

    /** Open an eye window in the fringe, so the eyes read above the frown. */
    private fun rainFace() {
        fun fringe() = path {
            moveTo(-47f, 274f)
            cubicTo(-52f, 246f, -50f, 232f, -42f, 222f)
            quadTo(-30f, 238f, -16f, 224f)
            quadTo(0f, 246f, 12f, 222f)
            quadTo(30f, 236f, 44f, 218f)
            cubicTo(55f, 232f, 57f, 252f, 51f, 274f)
        }
        fill(fringe().apply { close() }, 0xffc2e9fb.toInt())
        stroke(fringe(), ink, 7f)
        paint.style = Paint.Style.FILL
        paint.color = 0xffc2e9fb.toInt()
        canvas.drawOval(RectF(-24f, 258f, 26f, 288f), paint)
        dot(-22f, 249f, 9.5f)
        dot(28f, 249f, 9.5f)
        saved { canvas.translate(2f, 276f); frown() }
    }

    private fun dot(x: Float, y: Float, radius: Float) {
        paint.style = Paint.Style.FILL
        paint.color = ink
        canvas.drawCircle(x, y, radius, paint)
    }

    /** The へ mouth. */
    private fun frown() = stroke(path { moveTo(-22f, 9f); quadTo(-8f, -9f, 2f, -7f); quadTo(14f, -5f, 22f, 8f) }, ink, 10f)

    private fun umbrella() {
        val sun = spec.held == PersonHeld.PARASOL
        val pole = if (sun) 0xff647a9a.toInt() else ink
        stroke(path { moveTo(42f, -132f); lineTo(gx, gy); quadTo(gx + 9, gy + 45, gx - 9, gy + 42) }, pole, 7f)
        val canopy = path {
            moveTo(-231f, -16f)
            cubicTo(-194f, -105f, -66f, -154f, 40f, -149f)
            cubicTo(164f, -146f, 280f, -98f, 315f, -5f)
            quadTo(279f, -17f, 248f, -6f)
            quadTo(202f, -23f, 151f, -12f)
            quadTo(96f, -29f, 40f, -16f)
            quadTo(-16f, -29f, -67f, -16f)
            quadTo(-112f, -31f, -163f, -15f)
            quadTo(-196f, -28f, -231f, -16f)
            close()
        }
        fill(canopy, if (sun) 0xffe7f1fa.toInt() else 0xff354a82.toInt(), 7f)
        val rib = if (sun) 0xff859bb9.toInt() else 0xff263661.toInt()
        for (edge in listOf(-163f, -67f, 40f, 151f, 248f)) {
            stroke(path { moveTo(40f, -147f); quadTo((edge + 40f) / 2 + 14, -113f, edge, -17f) }, rib, 3f)
        }
    }

    private fun fan() = saved {
        canvas.translate(gx, gy)
        canvas.rotate(36f)
        stroke(path { moveTo(0f, 10f); lineTo(0f, -67f) }, ink, 9f)
        image(bitmap(R.drawable.prop_uchiwa), -64f, -160f, 128f, 165f)
    }

    private fun folded() = saved {
        canvas.translate(gx, gy)
        canvas.rotate(-18f)
        stroke(path { moveTo(-7f, -4f); cubicTo(-20f, -39f, 15f, -38f, 2f, 24f) }, ink, 6f)
        fill(path {
            moveTo(-13f, 20f)
            quadTo(-2f, 13f, 13f, 20f)
            lineTo(25f, 111f)
            lineTo(17f, 120f)
            lineTo(10f, 117f)
            lineTo(3f, 126f)
            lineTo(-6f, 120f)
            lineTo(-13f, 123f)
            lineTo(-24f, 113f)
            close()
        }, 0xff415b89.toInt(), 6f)
        stroke(path { moveTo(-4f, 25f); lineTo(-13f, 117f) }, 0xff849cb7.toInt(), 3.5f)
        stroke(path { moveTo(3f, 26f); lineTo(10f, 114f) }, ink, 3f)
        stroke(path { moveTo(-18f, 65f); lineTo(17f, 62f) }, ink, 9f)
    }
}
