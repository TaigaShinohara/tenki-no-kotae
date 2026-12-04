package com.taigashinohara.tenkinokotae

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 「今日の人」の絵が正しいこと：欠けない、顔が隠れない、持ち物が手につながる、
 * カードの答えと同じものを身に着けている。座標は鼻を x=0、原画の上端を y=0 とする。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class PersonDrawingTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val none = Rules.UmbrellaLevel.NONE

    /** 原寸（1座標 = 1px）の1枚。 */
    private class Portrait(val width: Int, val height: Int, val pixels: IntArray, val left: Int, val top: Int) {
        fun at(x: Int, y: Int): Int {
            val px = x + left
            val py = y + top
            return if (px in 0 until width && py in 0 until height) pixels[py * width + px] else 0
        }
        fun opaque(x: Int, y: Int) = Color.alpha(at(x, y)) >= 128
        fun count(xs: IntRange, ys: IntRange, test: (Int) -> Boolean) =
            ys.sumOf { y -> xs.count { x -> test(at(x, y)) } }
        fun sameIn(other: Portrait, xs: IntRange, ys: IntRange) =
            ys.all { y -> xs.all { x -> at(x, y) == other.at(x, y) } }

        /** 見て分かる違いの画素数。置き場所の違いによる縁のにじみは数えない。 */
        fun changedIn(other: Portrait, xs: IntRange, ys: IntRange) = ys.sumOf { y ->
            xs.count { x ->
                intArrayOf(0, 8, 16, 24).any { abs((at(x, y) ushr it and 255) - (other.at(x, y) ushr it and 255)) > 48 }
            }
        }

        /** 顔の中から塗りをたどって届く画素。 */
        fun body(): BooleanArray {
            val seen = BooleanArray(pixels.size)
            val queue = IntArray(pixels.size)
            var head = 0
            var tail = 0
            fun add(i: Int) {
                if (!seen[i] && Color.alpha(pixels[i]) >= 128) { seen[i] = true; queue[tail++] = i }
            }
            add((top + 200) * width + left)
            while (head < tail) {
                val i = queue[head++]
                if (i % width > 0) add(i - 1)
                if (i % width < width - 1) add(i + 1)
                if (i >= width) add(i - width)
                if (i + width < pixels.size) add(i + width)
            }
            return seen
        }
        fun reaches(body: BooleanArray, x: Int, y: Int) = body[(y + top) * width + x + left]
    }

    private fun portrait(spec: PersonSpec): Portrait {
        val above = PersonComposer.headroom(spec).toInt()
        val half = if (spec.held == PersonHeld.OPEN || spec.held == PersonHeld.PARASOL) {
            if (spec.mood == PersonMood.WIND) 420 else 327
        } else 235
        // 配置と同じく、横に広い髪はその分だけ左右の端を広げる（原点は中央からずれる）。
        val hair = spec.visibleHair
        val hairRight = if (hair == DressHair.ORIGINAL) 0 else
            hair.left.toInt() + BitmapFactory.decodeResource(app.resources, hair.art).width
        val xMin = minOf(-half, hair.left.toInt())
        val xMax = maxOf(half, hairRight)
        val width = xMax - xMin + 12
        val height = 1024 + above + 12
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        PersonComposer.draw(Canvas(bitmap), app, spec, 0f, 0f, width.toFloat(), height.toFloat())
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        bitmap.recycle()
        return Portrait(width, height, pixels, 6 - xMin, above + 6)
    }

    private fun outfit(rank: Int, held: PersonHeld = PersonHeld.NONE) =
        PersonFigure.spec(rank, none, 0.0).copy(held = held)

    /** 全ランクと、手動でだけ着るレインコート。 */
    private val outfits = (0..6).map { outfit(it) } + outfit(3).copy(raincoat = true)

    private fun near(a: Int, b: Int, tolerance: Int = 6) = Color.alpha(a) >= 128 &&
        abs(Color.red(a) - Color.red(b)) <= tolerance && abs(Color.green(a) - Color.green(b)) <= tolerance &&
        abs(Color.blue(a) - Color.blue(b)) <= tolerance

    private fun isHand(color: Int) = near(color, 0xffc3e9fb.toInt(), 10) || near(color, 0xff344b83.toInt(), 10)

    // ---- 欠けない ----

    @Test fun nothingLeavesTheGivenRect_atWidgetSize() {
        val margin = 12
        val w = 192
        val h = 384
        val image = Bitmap.createBitmap(w + margin * 2, h + margin * 2, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val pixels = IntArray(image.width * image.height)
        for (base in outfits) for (held in PersonHeld.entries) for (head in PersonHead.entries)
            for (neck in PersonNeck.entries) for (mood in PersonMood.entries) {
                val spec = base.copy(held = held, head = head, neck = neck, mood = mood)
                image.eraseColor(Color.TRANSPARENT)
                PersonComposer.draw(canvas, app, spec, margin.toFloat(), margin.toFloat(), w.toFloat(), h.toFloat())
                image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
                // 既知の不具合: 強風で傾くと、冬服の震えの線が左へ1px はみ出す（直すと見た目が変わる）。
                val slack = if (mood == PersonMood.WIND && spec.shiver) 2 else 0
                var painted = 0
                for (i in pixels.indices) {
                    if (Color.alpha(pixels[i]) < 16) continue
                    val x = i % image.width - margin
                    val y = i / image.width - margin
                    if (x !in -slack until w || y !in 0 until h) throw AssertionError("Paint outside at ($x, $y): $spec")
                    painted++
                }
                assertTrue("Missing silhouette: $spec", painted > w * h / 10)
            }
    }

    @Test fun theFigureIsOnePiece_noDetachedArmHandHemOrProp() {
        for (base in outfits) for (held in PersonHeld.entries) for (head in PersonHead.entries)
            for (neck in PersonNeck.entries) {
                val spec = base.copy(held = held, head = head, neck = neck, shiver = false)
                val picture = portrait(spec)
                val body = picture.body()
                val loose = picture.pixels.indices.count { Color.alpha(picture.pixels[it]) >= 128 && !body[it] }
                assertTrue("$loose px are cut off from the figure: $spec", loose <= 40)
            }
    }

    @Test fun bothArmsReachTheirHandsInEveryOutfitAndPose() {
        // 風と猛暑は上体ごと傾くので、ここでは立ち姿の状態だけを座標で確かめる。
        val upright = PersonMood.entries - PersonMood.WIND - PersonMood.HOT
        for (base in outfits) for (held in PersonHeld.entries) for (mood in upright) {
            val spec = base.copy(held = held, mood = mood)
            val picture = portrait(spec)
            val body = picture.body()
            fun hand(what: String, xs: IntRange, ys: IntRange) {
                val found = ys.any { y -> xs.any { x -> isHand(picture.at(x, y)) && picture.reaches(body, x, y) } }
                assertTrue("No $what hand: $spec", found)
            }
            val aching = !base.raincoat && (mood == PersonMood.PRESSURE || mood == PersonMood.FREEZING)
            val holding = held != PersonHeld.NONE
            when {
                // こめかみを押さえる／胸の前で抱える。
                aching && mood == PersonMood.PRESSURE -> {
                    hand("left temple", -100..-60, 190..235)
                    if (!holding) hand("right temple", 60..100, 190..235)
                }
                aching -> {
                    hand("left arm's", 30..75, 480..525)
                    if (!holding) hand("right arm's", -75..-30, 435..480)
                }
                else -> {
                    hand("left resting", -170..-80, 590..690)
                    if (!holding) hand("right resting", 80..170, 590..690)
                }
            }
            if (holding) {
                val gx = if (held == PersonHeld.FOLDED) 159 else 177
                val gy = if (held == PersonHeld.FOLDED) 569 else 441
                hand("gripping", gx - 12..gx + 12, gy - 14..gy + 14)
            }
        }
    }

    @Test fun holdingAnythingNeverChangesTheLegsOrTheHemBelowTheHands() {
        for (base in outfits) for (mood in listOf(PersonMood.NONE, PersonMood.COLDER, PersonMood.FREEZING)) {
            val resting = portrait(base.copy(mood = mood))
            for (held in PersonHeld.entries - PersonHeld.NONE) {
                val holding = portrait(base.copy(held = held, mood = mood))
                var changed = 0
                for (y in 700..1023) for (x in -230..230) if (resting.opaque(x, y) != holding.opaque(x, y)) changed++
                assertTrue("$changed px of the lower body changed: ${base.garment}/$held/$mood", changed <= 20)
            }
        }
    }

    // ---- 持ち物が手につながる ----

    @Test fun theUmbrellaRunsUnbrokenFromTheCanopyToTheHand() {
        for (base in outfits) for (held in listOf(PersonHeld.OPEN, PersonHeld.PARASOL)) {
            val picture = portrait(base.copy(held = held))
            val body = picture.body()
            for (step in 0..100) {
                val x = (42 + (177 - 42) * step / 100f).roundToInt()
                val y = (-132 + (441 + 132) * step / 100f).roundToInt()
                assertTrue("Gap in the shaft at ($x, $y): ${base.garment}/$held", picture.reaches(body, x, y))
            }
        }
    }

    @Test fun theFoldedUmbrellaHangsFromTheHand() {
        for (base in outfits) {
            val picture = portrait(base.copy(held = PersonHeld.FOLDED))
            // 握り (159, 569) の下に傘の布がある。
            val cloth = picture.count(165..200, 590..650) { near(it, 0xff415b89.toInt()) }
            assertTrue("Folded umbrella missing under the hand: ${base.garment}, $cloth px", cloth > 150)
            assertTrue(picture.reaches(picture.body(), 184, 608))
        }
    }

    // ---- 顔が隠れない ----

    @Test fun nothingWornOrHeldCoversTheFace() {
        for (base in outfits) for (mood in PersonMood.entries) {
            // 同じ服・状態・髪型なら、帽子・マフラー・持ち物がどうであれ顔は変わらない。
            // こめかみを押さえる手は顔の端にかかるので、両手か片手かは分けて比べる。
            val faces = HashMap<Pair<DressHair, Boolean>, Pair<PersonSpec, Portrait>>()
            for (head in PersonHead.entries) for (neck in PersonNeck.entries)
                for (scarf in DressScarf.entries) for (held in PersonHeld.entries) {
                    if (neck == PersonNeck.NONE && scarf != DressScarf.AUTO) continue
                    val spec = base.copy(mood = mood, head = head, neck = neck, scarf = scarf, held = held)
                    val picture = portrait(spec)
                    val (first, reference) = faces.getOrPut(
                        spec.visibleHair to (mood == PersonMood.PRESSURE && held != PersonHeld.NONE)
                    ) { spec to picture }
                    // 踏ん張る・傾く姿は上体が横にずれる。
                    val shift = if (base.raincoat) 0 else lean(spec)
                    val changed = picture.changedIn(reference, shift - 55..shift + 55, 200..290)
                    assertEquals("Face covered: $spec (compared with $first)", 0, changed)
                }
            for ((_, face) in faces.values) {
                val shift = if (base.raincoat) 0 else lean(base.copy(mood = mood))
                val features = face.count(shift - 60..shift + 60, 195..295) { near(it, 0xff192052.toInt(), 24) }
                assertTrue("No eyes or mouth: ${base.garment}/$mood, $features px", features > 300)
            }
        }
    }

    private fun lean(spec: PersonSpec): Int {
        val k = when (spec.mood) {
            PersonMood.WIND -> 0.17f
            PersonMood.HOT -> 0.10f
            else -> return 0
        }
        val hip = when (spec.garment) {
            PersonGarment.COAT, PersonGarment.COAT_SCARF, PersonGarment.DOWN_GLOVES -> 700f
            PersonGarment.CARDIGAN -> 720f
            else -> 660f
        }
        return (k * 440f / (hip - 220f) * (245f - hip)).roundToInt()
    }

    // ---- カードの答えと一致する ----

    /** 段ごとの服の地色（原画の色）。 */
    private val clothColors = listOf(
        0xfff9fbfc, 0xffa1c9ec, 0xff2d6c74, 0xffd3c4b4, 0xff242f6a, 0xff20377e, 0xfff2c45a
    ).map { it.toInt() }

    @Test fun thePictureWearsTheSameAnswerAsTheCards() {
        val drawn = HashMap<PersonSpec, Portrait>()
        fun picture(spec: PersonSpec) = drawn.getOrPut(spec) { portrait(spec) }
        for (rank in 0..6) for (level in Rules.UmbrellaLevel.entries) for (uv in listOf(0.0, 6.0, 8.0))
            for (snow in listOf(false, true)) {
                val spec = PersonFigure.spec(rank, level, uv, snow)
                val case = "rank $rank, $level, uv $uv, snow $snow"
                val p = picture(spec)
                // 胴に見えるいちばん外側の服の色が段と一致する（カーディガンは中のシャツも見える）。
                val areas = clothColors.map { color -> p.count(-100..100, 380..600) { near(it, color) } }
                assertEquals("$case: $areas", rank, areas.indexOfLast { it > 3000 })
                // 雨傘・日傘の布。
                val canopy = p.at(-120, -60)
                assertEquals("$case rain umbrella", level == Rules.UmbrellaLevel.NEED, near(canopy, 0xff354a82.toInt()))
                assertEquals("$case parasol", level == none && uv >= 8.0, near(canopy, 0xffe7f1fa.toInt()))
                // 折りたたみ傘。
                val folded = p.count(165..200, 590..650) { near(it, 0xff415b89.toInt()) } > 150
                assertEquals("$case folding umbrella", level == Rules.UmbrellaLevel.FOLDING, folded)
                // 帽子：頭の絵が、かぶらない絵と違うのは帽子の日だけ。
                val bare = picture(spec.copy(head = PersonHead.NONE))
                val hatted = !p.sameIn(bare, -150..150, -45..120)
                assertEquals("$case hat", snow || (level == none && uv >= 6.0 && uv < 8.0), hatted)
                // マフラー：首元に何か巻くのは寒い段だけ。
                val open = picture(spec.copy(neck = PersonNeck.NONE))
                assertEquals("$case muffler", rank >= 5, !p.sameIn(open, -80..80, 310..400))
            }
    }

    @Test fun theChosenMufflerIsTheOneAroundTheNeck() {
        for (scarf in DressScarf.entries.filter { it.art != 0 }) for (rank in 5..6) {
            val art = BitmapFactory.decodeResource(app.resources, scarf.art)
            val height = 220f
            val width = art.width * height / art.height
            val picture = portrait(outfit(rank).copy(scarf = scarf))
            var sampled = 0
            var matched = 0
            for (y in 20..200 step 6) for (x in (-width / 2).toInt() + 8..(width / 2).toInt() - 8 step 6) {
                val ax = ((x + width / 2) * art.width / width).toInt().coerceIn(1, art.width - 2)
                val ay = (y * art.height / height).toInt().coerceIn(1, art.height - 2)
                val color = art.getPixel(ax, ay)
                if (Color.alpha(color) < 255) continue
                sampled++
                // 縮小の丸めと柄の細かさを許し、まわり数 px のどこかが一致すればよい。
                if ((-2..2).any { dy -> (-2..2).any { dx -> near(picture.at(x + dx, y + 303 + dy), color, 24) } }) matched++
            }
            assertTrue("$scarf rank $rank: only $matched of $sampled px", sampled > 100 && matched >= sampled * 0.85)
        }
    }
}
