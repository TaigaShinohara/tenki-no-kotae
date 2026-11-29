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
            PersonHeld.OPEN, PersonHeld.PARASOL -> 327f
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
    OVERCOAT(0xff232f69.toInt(), 100f, 638f, 24f),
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

    fun draw() {
        if (umbrella) umbrella()
        if (bareHead != null) {
            val hair = spec.visibleHair
            image(bareHead, hair.left, hair.top, bareHead.width.toFloat(), bareHead.height.toFloat())
            if (spec.sweat) {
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
        if (spec.top != DressTop.AUTO) {
            dressBody(source)
        } else if (winter) {
            winterBody(source)
        } else if (spec.held == PersonHeld.NONE) {
            portrait(source)
        } else {
            arm(raised = true)
            saved {
                // Preserve the flared skirt of the overcoat below the fist.
                canvas.clipOutPath(Path().apply {
                    moveTo(103f, 366f)
                    quadTo(cut.seam - 4, 395f, cut.seam - 8, 430f)
                    quadTo(cut.seam, 520f, cut.seam, cut.hem)
                    lineTo(cut.seam + cut.flare, 690f)
                    lineTo(260f, 690f)
                    lineTo(260f, 366f)
                    close()
                })
                portrait(source)
            }
            // Restore the side seam that used to be the inside outline of the resting arm.
            stroke(path { moveTo(cut.seam - 8, 431f); quadTo(cut.seam, 530f, cut.seam, cut.hem) }, ink, 6f)
        }
        neck()
        headwear()
        face()
        if (spec.held != PersonHeld.NONE) {
            when (spec.held) {
                PersonHeld.UCHIWA -> fan()
                PersonHeld.FOLDED -> folded()
                else -> Unit
            }
            hand(gx, gy, gripping = true)
        }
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

    private fun image(img: Bitmap, x: Float, y: Float, w: Float, h: Float, src: Rect? = null) {
        paint.style = Paint.Style.FILL
        paint.color = android.graphics.Color.WHITE
        canvas.drawBitmap(img, src, RectF(x, y, x + w, y + h), paint)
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

    private fun dressBody(source: Bitmap) {
        val summer = cut == Cut.TEE
        val base = bitmap(if (summer) R.drawable.person_rank0 else R.drawable.person_rank1)
        // Keep the weather outfit's footwear below the hem of its original long coat.
        val shoeTop = when {
            spec.raincoat -> 845f
            cut == Cut.DOWN -> 893f
            cut == Cut.WOOL -> 875f
            cut == Cut.OVERCOAT -> 910f
            else -> 1024f
        }
        // The shorts and trousers share a waist. Crop the original resting hands out of the hips.
        fill(path {
            moveTo(-86f, 615f); lineTo(86f, 615f); lineTo(87f, 654f); lineTo(-88f, 654f); close()
        }, 0xff202361.toInt())
        saved {
            canvas.clipPath(path {
                moveTo(-90f, 642f); lineTo(88f, 642f); lineTo(87f, 684f)
                lineTo(145f, 912f); lineTo(145f, 1024f); lineTo(-145f, 1024f)
                lineTo(-145f, 912f); lineTo(-90f, 684f); close()
            })
            canvas.clipRect(-145f, 642f, 145f, shoeTop)
            portrait(base)
        }
        if (shoeTop < 1024f) saved {
            canvas.clipRect(-145f, shoeTop, 145f, 1024f)
            portrait(source)
        }
        saved {
            canvas.clipRect(-205f, 0f, 205f, 326f)
            portrait(base)
        }
        fill(path {
            moveTo(-24f, 318f); lineTo(-24f, 347f); quadTo(0f, 365f, 24f, 347f)
            lineTo(24f, 318f); close()
        }, skin)
        hand(-122f, 648f, gripping = false)
        if (spec.held == PersonHeld.NONE) hand(122f, 648f, gripping = false)
        // Each sleeve pose is cut from the same garment and ends at the held item's wrist.
        val top = spec.top
        val art = when {
            umbrella -> top.open
            spec.held != PersonHeld.NONE -> top.carry
            else -> top.rest
        }
        image(bitmap(art), -202f, 299f, 404f, 370f)
        shiver()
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
        saved { canvas.scale(-1f, 1f); arm(raised = false); hand(128f, 631f, gripping = false) }
        arm(raised = spec.held != PersonHeld.NONE)
        if (spec.held == PersonHeld.NONE) hand(128f, 631f, gripping = false)
        val down = cut == Cut.DOWN
        val half = if (down) 124f else 110f
        // The same head stays registered when the neckline or the arm pose changes.
        saved {
            canvas.clipRect(-205f, 0f, 205f, 326f)
            portrait(bitmap(R.drawable.person_rank1))
            if (down) {
                if (spec.visibleHair == DressHair.RAINDROP) {
                    // The lower drops reach the cheeks on either side of the shivering mouth.
                    canvas.clipPath(path { addRoundRect(-36f, 260f, 35f, 276f, 8f, 8f, Path.Direction.CW) })
                } else {
                    canvas.clipRect(-44f, 251f, 44f, 286f)
                }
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
        image(bitmap(if (down) R.drawable.down_front else R.drawable.coat_front),
            -half, 318f, half * 2, cut.hem - 318f)
        shiver()
    }

    private fun shiver() {
        if (spec.shiver) {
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
            else -> 35f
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
        fun band(shape: Path, color: Int, size: Float) {
            stroke(shape, ink, size + 10)
            stroke(shape, color, size)
        }
        if (cut == Cut.TEE) {
            band(center, skin, 27f)
            band(path { moveTo(sx, sy); quadTo(87f, 389f, 101f, 446f) }, cut.sleeve, 40f)
        } else {
            band(center, cut.sleeve, width)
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
        when (spec.visibleHead) {
            PersonHead.CAP -> image(bitmap(R.drawable.head_cap_only), -151f, -47f, 302f, 182f, Rect(258, 0, 724, 343))
            PersonHead.KNITCAP -> image(bitmap(R.drawable.head_knitcap_only), -150f, -47f, 300f, 175f, Rect(148, 0, 615, 311))
            PersonHead.NONE -> Unit
        }
    }

    private fun face() {
        val y = if (rain) 222f else 220f
        if (spec.mask) image(bitmap(R.drawable.prop_mask), -78f, y + 14, 156f, 73f)
        if (spec.sunglasses) image(bitmap(R.drawable.prop_sunglasses), -83f, y - 31, 166f, 63f)
    }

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
