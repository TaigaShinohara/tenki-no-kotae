package com.taigashinohara.tenkinokotae

import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF

/** The skin of the painted-over face, matched to the portraits. */
private val faceSkin = 0xffc2e9fb.toInt()

/** The bare head of a weather hairstyle; the usual hair is part of the portrait. */
internal fun Figure.hair() {
    val head = bareHead ?: return
    val hair = spec.visibleHair
    sized {
        // The grown picture's own neck is too wide; rainNeck() replaces it.
        if (hair == DressHair.RAINDROP) canvas.clipOutRect(-34f, 304f, 34f, 330f)
        image(head, hair.left, hair.top, head.width.toFloat(), head.height.toFloat())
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

/** The rain bob is a small picture; grow it from the neck to match the other heads. */
private inline fun Figure.sized(block: () -> Unit) = saved {
    if (spec.visibleHair == DressHair.RAINDROP) canvas.scale(1.16f, 1.16f, 0f, 320f)
    block()
}

private fun Figure.drop(x: Float, y: Float, size: Float) = saved {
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

internal fun Figure.headwear() {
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

private fun Figure.hat() {
    when (spec.visibleHead) {
        PersonHead.CAP -> image(bitmap(R.drawable.head_cap_only), -151f, -47f, 302f, 182f, Rect(258, 0, 724, 343))
        PersonHead.KNITCAP -> image(bitmap(R.drawable.head_knitcap_only), -150f, -47f, 300f, 175f, Rect(148, 0, 615, 311))
        PersonHead.NONE -> Unit
    }
}

/** Paint over the portrait's dot eyes and mouth, then draw the state's face. */
internal fun Figure.expression() {
    // The raindrop bob has a smaller, lower face behind its fringe.
    if (spec.visibleHair == DressHair.RAINDROP) return sized { rainFace() }
    // The gale head sits a little further right than the original one.
    val dx = if (spec.visibleHair == DressHair.GALE) 1f else 0f
    for ((x, y) in listOf(-35f to 223f, 35f to 223f, 0f to 267f)) {
        // The down portrait's shivering mouth is wider than the dot mouth.
        val wide = if (cut == Cut.DOWN && x == 0f) 16f else 0f
        oval(RectF(dx + x - 22f - wide, y - 17f, dx + x + 22f + wide, y + 17f), faceSkin)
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
                dot(0f, 0f, 21f, 0xfffafbfc.toInt())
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

internal fun Figure.rainNeck() {
    rect(-20f, 299f, 20f, 338f, faceSkin)
    for (side in listOf(-1f, 1f)) stroke(path { moveTo(side * 21f, 301f); lineTo(side * 21f, 337f) }, ink, 8f)
}

/** Open an eye window in the fringe, so the eyes read above the frown. */
private fun Figure.rainFace() {
    fun fringe() = path {
        moveTo(-47f, 274f)
        cubicTo(-52f, 246f, -50f, 232f, -42f, 222f)
        quadTo(-30f, 238f, -16f, 224f)
        quadTo(0f, 246f, 12f, 222f)
        quadTo(30f, 236f, 44f, 218f)
        cubicTo(55f, 232f, 57f, 252f, 51f, 274f)
    }
    fill(fringe().apply { close() }, faceSkin)
    stroke(fringe(), ink, 7f)
    oval(RectF(-24f, 258f, 26f, 288f), faceSkin)
    dot(-22f, 249f, 9.5f)
    dot(28f, 249f, 9.5f)
    saved { canvas.translate(2f, 276f); frown() }
}

/** The へ mouth. */
private fun Figure.frown() = stroke(path { moveTo(-22f, 9f); quadTo(-8f, -9f, 2f, -7f); quadTo(14f, -5f, 22f, 8f) }, ink, 10f)
