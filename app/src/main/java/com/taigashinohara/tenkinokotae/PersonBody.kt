package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.graphics.Path

/** The inside edge of the resting sleeve is cut only when that arm changes pose. */
internal enum class Cut(val sleeve: Int, val seam: Float, val hem: Float, val flare: Float = 0f) {
    TEE(0xfffafbfc.toInt(), 88f, 638f),
    SHIRT(0xffa1ccee.toInt(), 92f, 636f),
    CARDIGAN(0xff2d6c74.toInt(), 94f, 642f),
    JACKET(0xffd5c7b5.toInt(), 94f, 640f),
    OVERCOAT(0xff232f69.toInt(), 100f, 638f),
    WOOL(0xff23377a.toInt(), 100f, 687f),
    DOWN(0xfff2c45a.toInt(), 113f, 685f),
    RAIN(0xff243b78.toInt(), 98f, 638f, 3f)
}

/** The clothed torso and legs, including the sleeves that rest at the sides. */
internal fun Figure.body() {
    val source = bitmap(if (rain) R.drawable.outfit_raincoat else PersonFigure.art(spec.garment).resource)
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
            fun edge() = path {
                moveTo(side * 79f, 430f)
                quadTo(side * 104f, 540f, side * 119f, 628f)
                quadTo(side * 124f, 662f, side * 134f, 688f)
            }
            clothFill(edge().apply { lineTo(side * 128f, 694f); lineTo(side * 101f, 674f); lineTo(side * 79f, 670f); close() })
            stroke(edge(), ink, 7f)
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
}

/** Parts of the garment drawn here take the chosen fabric, like the dyed picture. */
internal fun Figure.clothFill(shape: Path) {
    paint.shader = weave
    fill(shape, if (weave == null) cut.sleeve else -1)
    paint.shader = null
}

internal fun Figure.clothStroke(shape: Path, width: Float) {
    paint.shader = weave
    stroke(shape, if (weave == null) cut.sleeve else -1, width)
    paint.shader = null
}

private fun Figure.shortSleeve() {
    fun edge() = path {
        moveTo(66f, 357f)
        cubicTo(96f, 366f, 116f, 394f, 130f, 442f)
        quadTo(112f, 456f, 88f, 452f)
    }
    clothFill(edge().apply { quadTo(72f, 436f, 70f, 396f); close() })
    stroke(edge(), ink, 6f)
}

/** Everything outside the torso seam on one side (1 = the viewer's right). */
private fun Figure.innerArmCut(side: Float) = Path().apply {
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

private fun Figure.originalPortrait(img: Bitmap) = image(img, -img.width / 2f, 0f, img.width.toFloat(), 1024f)

internal fun Figure.portrait(img: Bitmap) {
    if (bareHead == null) originalPortrait(img) else saved {
        // Overlap the last two pixels of the hair sprite's neck with the body.
        val neckSeam = spec.visibleHair.top + bareHead.height - 2f
        canvas.clipRect(-img.width / 2f, neckSeam, img.width / 2f, 1024f)
        originalPortrait(img)
    }
}

private fun Figure.winterBody(source: Bitmap) {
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
    if (-1f !in aching) saved { canvas.scale(-1f, 1f); arm(raised = false); hand(128f + puff, 631f, gripping = false) }
    if (1f !in aching) {
        arm(raised = spec.held != PersonHeld.NONE)
        if (spec.held == PersonHeld.NONE) hand(128f + puff, 631f, gripping = false)
    }
    val down = cut == Cut.DOWN
    val half = if (down) 144f else 110f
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
    chill()
}

/** Small marks beside a winter coat on a cold day. */
private fun Figure.chill() {
    // The freezing state draws its own, larger tremble.
    if (spec.shiver && spec.mood != PersonMood.FREEZING) {
        mirrored { side ->
            stroke(path { moveTo(208f, 490f); lineTo(201f, 501f); lineTo(211f, 505f); lineTo(204f, 518f) },
                0xff62799d.toInt(), 4f)
        }
    }
}
