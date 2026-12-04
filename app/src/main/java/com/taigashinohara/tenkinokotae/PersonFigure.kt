package com.taigashinohara.tenkinokotae

import android.content.Context
import android.graphics.Canvas
import android.view.View
import kotlin.math.roundToInt

/** Weather answers consumed by Home, the appearance preview and the widget. */
enum class PersonGarment {
    TEE_SHORTS, SHIRT, CARDIGAN, SWEATER_OUTER, COAT, COAT_SCARF, DOWN_GLOVES
}

enum class PersonUmbrella { NONE, FOLDED, OPEN }

enum class PersonHead { NONE, CAP, KNITCAP }

enum class PersonNeck { NONE, MUFFLER, TOWEL }

/**
 * 「今日の人」が先に浴びる天気（2026-12-04）：一番強い状態1つだけが顔・しぐさ・
 * 髪に出る。並びが優先順。服と傘は状態にかかわらず天気に従う。
 */
enum class PersonMood(val description: String) {
    PRESSURE("気圧がつらそうな様子"),
    WIND("強い風に踏ん張っている"),
    RAIN("雨で口をへの字にしている"),
    COLDER("寒くなって肩をすくめている"),
    WARMER("暑くなって汗をかき、きょとんとしている"),
    HOT("暑さでぐったりしている"),
    FREEZING("寒さで震えている"),
    NONE("");

    companion object {
        /** 風の状態にする最大風速（m/s）。服装を1段厚くする閾値と同じ。 */
        const val WIND_MS = 10.0

        /** [Rules.diffWord] の段がこれ以上離れたら「体感差が大きい」（±6℃から、「ぐっと」以上）。 */
        const val DIFF_LEVEL = 2

        /**
         * 一番強い状態を1つ選ぶ。入力が無い（予報が不足する）条件は発動しない。
         * [pressureNotice] はホームに体調のひとことが出る日（[Rules.PressureAdvice.visible]）。
         */
        fun of(
            pressureNotice: Boolean,
            maxWind: Double?,
            umbrella: Rules.UmbrellaLevel?,
            comparisonDiff: Double?,
            clothingRank: Int?
        ): PersonMood {
            val diffLevel = comparisonDiff?.let { Rules.diffWord(it).level } ?: 0
            val linked = clothingRank?.let(PersonFigure::outfitLinked)
            return when {
                pressureNotice -> PRESSURE
                maxWind != null && maxWind >= WIND_MS -> WIND
                umbrella == Rules.UmbrellaLevel.NEED -> RAIN
                diffLevel <= -DIFF_LEVEL -> COLDER
                diffLevel >= DIFF_LEVEL -> WARMER
                linked?.sweat == true -> HOT
                linked?.shiver == true -> FREEZING
                else -> NONE
            }
        }
    }
}

/** What the right hand holds (v0.1.19). The rain umbrella always wins. */
enum class PersonHeld { NONE, OPEN, FOLDED, PARASOL, UCHIWA }

enum class PersonArt(val resource: Int) {
    RANK0(R.drawable.person_rank0), RANK1(R.drawable.person_rank1),
    RANK2(R.drawable.person_rank2), RANK3(R.drawable.person_rank3),
    RANK4(R.drawable.person_rank4), RANK5(R.drawable.person_rank5),
    RANK6(R.drawable.person_rank6)
}

data class OutfitLinked(
    val neck: PersonNeck,
    val mittens: Boolean,
    val shiver: Boolean,
    val sweat: Boolean
)

data class PersonSpec(
    val garment: PersonGarment,
    /** The rain-umbrella summary kept from v0.1.16: OPEN / FOLDED when
     * the day says so, NONE otherwise (a parasol or fan is not an
     * umbrella answer). The full held state is [held]. */
    val umbrella: PersonUmbrella,
    /** Kept from v0.1.16: true exactly when [head] is CAP. */
    val hat: Boolean,
    val shiver: Boolean,
    val sweat: Boolean,
    // ---- v0.1.19 slots ----
    val raincoat: Boolean,
    val head: PersonHead,
    val neck: PersonNeck,
    val mask: Boolean,
    val sunglasses: Boolean,
    val mittens: Boolean,
    val held: PersonHeld,
    val top: DressTop = DressTop.AUTO,
    val scarf: DressScarf = DressScarf.AUTO,
    val mood: PersonMood = PersonMood.NONE
) {
    val wearsRaincoat: Boolean get() = raincoat

    val visibleHair: DressHair
        get() = when {
            wearsRaincoat -> DressHair.ORIGINAL
            // A strong wind takes the hat off, so the hair can stream.
            mood == PersonMood.WIND -> DressHair.GALE
            head != PersonHead.NONE -> DressHair.ORIGINAL
            mood == PersonMood.RAIN -> DressHair.RAINDROP
            mood == PersonMood.HOT -> DressHair.CUMULUS
            else -> DressHair.ORIGINAL
        }

    /** The raincoat's hood already covers the head. */
    val visibleHead: PersonHead
        get() = if (wearsRaincoat) PersonHead.NONE else head
}

object PersonFigure {

    /** UV level at which sunscreen becomes 必須 (Rules.sunscreen) — the hat day.
     * From [PARASOL_UV] up the parasol replaces the hat. */
    const val HAT_UV = 6.0

    /** UV level for sunglasses — and, with no rain umbrella, the parasol (no hat). */
    const val SUNGLASSES_UV = 8.0
    const val PARASOL_UV = 8.0

    /** Neck towel: the hottest rank on a day whose daytime (9–18時)
     * average feel is at least this hot. */
    const val TOWEL_FEEL = 33.0

    /** Mask: a cold rank (this or colder) on a dry day (daytime
     * average humidity below [MASK_HUMIDITY]). */
    const val MASK_RANK = 4
    const val MASK_HUMIDITY = 40.0

    /** WMO weather codes that mean snow (the same set SkyView's
     * weather table uses for its snow layer). */
    val SNOW_CODES = setOf(71, 73, 75, 77, 85, 86)

    fun garmentOf(rank: Int): PersonGarment = when (rank.coerceIn(0, 6)) {
        0 -> PersonGarment.TEE_SHORTS
        1 -> PersonGarment.SHIRT
        2 -> PersonGarment.CARDIGAN
        3 -> PersonGarment.SWEATER_OUTER
        4 -> PersonGarment.COAT
        5 -> PersonGarment.COAT_SCARF
        else -> PersonGarment.DOWN_GLOVES
    }

    /**
     * The elements an outfit carries with it (v0.1.20): the muffler
     * on the cold ranks, the mittens on the coldest, the shiver and
     * sweat signs. Derived from the outfit alone — never from the
     * day — so the test screen's manual outfit can re-derive them
     * from the outfit it picked instead of inheriting whatever
     * today's auto spec happened to wear. The neck towel is NOT
     * outfit-linked — it is a weather element (extreme heat), and
     * [spec] layers it over this result.
     */
    fun outfitLinked(rank: Int): OutfitLinked {
        val r = rank.coerceIn(0, 6)
        return OutfitLinked(
            neck = if (r >= 5) PersonNeck.MUFFLER else PersonNeck.NONE,
            mittens = r == 6,
            shiver = r >= 5,
            sweat = r == 0
        )
    }

    /**
     * rank: Rules clothing rank 0 (hottest) .. 6 (coldest), already
     * including the feel offset and the wind step. Out-of-range ranks
     * are clamped, never an error.
     *
     * The v0.1.19 inputs beyond the v0.1.14 three: [snow] (any hour of
     * the day carries a snow weather code), [daytimeFeelAvg] and
     * [daytimeHumidityAvg] (the 9–18時 averages, null when the day
     * has no such hours — a rule whose input is absent simply never
     * fires, it does not guess).
     */
    fun spec(
        rank: Int,
        umbrellaLevel: Rules.UmbrellaLevel,
        uvMax: Double,
        snow: Boolean = false,
        daytimeFeelAvg: Double? = null,
        daytimeHumidityAvg: Double? = null
    ): PersonSpec {
        val r = rank.coerceIn(0, 6)
        // Rain never changes the clothes: the rank's outfit plus the umbrella.
        // The cap is for strong sun without a rain umbrella, below the parasol.
        val head = when {
            snow -> PersonHead.KNITCAP
            umbrellaLevel == Rules.UmbrellaLevel.NONE &&
                uvMax >= HAT_UV && uvMax < PARASOL_UV -> PersonHead.CAP
            else -> PersonHead.NONE
        }
        val held = when (umbrellaLevel) {
            Rules.UmbrellaLevel.NEED -> PersonHeld.OPEN
            Rules.UmbrellaLevel.FOLDING -> PersonHeld.FOLDED
            Rules.UmbrellaLevel.NONE -> when {
                uvMax >= PARASOL_UV -> PersonHeld.PARASOL
                r == 0 -> PersonHeld.UCHIWA
                else -> PersonHeld.NONE
            }
        }
        // The outfit-linked elements come from the outfit alone
        // (v0.1.20: one derivation for the auto spec and the test
        // screen alike); the neck towel is a weather element and
        // layers over the linked neck on its extreme-heat days.
        val linked = outfitLinked(r)
        val neck =
            if (r == 0 && daytimeFeelAvg != null &&
                daytimeFeelAvg >= TOWEL_FEEL
            ) {
                PersonNeck.TOWEL
            } else {
                linked.neck
            }
        return PersonSpec(
            garment = garmentOf(r),
            umbrella = when (umbrellaLevel) {
                Rules.UmbrellaLevel.NEED -> PersonUmbrella.OPEN
                Rules.UmbrellaLevel.FOLDING -> PersonUmbrella.FOLDED
                Rules.UmbrellaLevel.NONE -> PersonUmbrella.NONE
            },
            hat = head == PersonHead.CAP,
            shiver = linked.shiver,
            sweat = linked.sweat,
            // Never automatic; the field only keeps the drawing code reachable.
            raincoat = false,
            head = head,
            neck = neck,
            mask = r >= MASK_RANK && daytimeHumidityAvg != null &&
                daytimeHumidityAvg < MASK_HUMIDITY,
            sunglasses = uvMax >= SUNGLASSES_UV,
            mittens = linked.mittens,
            held = held
        )
    }

    /** The base portrait for a garment (the generated rank image). */
    fun art(garment: PersonGarment): PersonArt = when (garment) {
        PersonGarment.TEE_SHORTS -> PersonArt.RANK0
        PersonGarment.SHIRT -> PersonArt.RANK1
        PersonGarment.CARDIGAN -> PersonArt.RANK2
        PersonGarment.SWEATER_OUTER -> PersonArt.RANK3
        PersonGarment.COAT -> PersonArt.RANK4
        PersonGarment.COAT_SCARF -> PersonArt.RANK5
        PersonGarment.DOWN_GLOVES -> PersonArt.RANK6
    }

    /** Headroom in the same portrait coordinates used to draw the figure. */
    fun padTopRatio(spec: PersonSpec) = PersonComposer.headroom(spec) / PersonComposer.HEIGHT

    // ---- Home size of the person (v0.1.18) ----

    /** Share of the column's leftover height the person takes. */
    const val HEIGHT_SHARE = 0.60f

    /** The person's height band (dp): the share result is clamped
     * into it, so short columns still get a present figure and tall
     * ones do not grow the person without bound. */
    const val HEIGHT_MIN_DP = 150
    const val HEIGHT_MAX_DP = 230

    /** Free space (dp) the fit cap always leaves in the column, so
     * the fixed parts' small measurement slack (font padding and
     * the like) is absorbed by the spacers, never by clipping the
     * last small line. */
    const val HEIGHT_RESERVE_DP = 12f

    /**
     * Height (dp) of 「今日の人」 on Home, sized from the room the
     * day's fixed parts leave in the column (v0.1.18; before, three
     * fixed steps 148/128/112 by screen height). [columnDp] is the
     * height the Home stack must fit; [fixedDp] is the summed height
     * of everything else that day — both in dp, computed by the
     * caller from the same constants the views are built with.
     *
     * The person takes [HEIGHT_SHARE] of what is left, clamped to
     * [HEIGHT_MIN_DP]..[HEIGHT_MAX_DP]; whatever remains after the
     * person is split evenly above and below it by the two weighted
     * spacers, so the figure floats at the center of the gap between
     * the conclusion and the chips instead of hugging the top. When
     * the leftover is too small for the minimum, the fit cap wins
     * over the minimum: the person shrinks to the leftover minus
     * [HEIGHT_RESERVE_DP], and the stack still fits. Only when
     * nothing is left at all is the minimum returned as-is; the
     * stack is over budget then no matter what the person does.
     *
     * The v0.1.19 overload also reserves the composition's top pad
     * ([padTopRatio]): the *block* (person + pad) is what the share
     * and the cap budget, so a parasol day shrinks the person a
     * little instead of pushing the stack over the column.
     */
    fun heightDp(columnDp: Float, fixedDp: Float): Int = heightDp(columnDp, fixedDp, 0f)

    fun heightDp(columnDp: Float, fixedDp: Float, padRatio: Float): Int {
        val remaining = columnDp - fixedDp
        if (remaining <= 0f) return HEIGHT_MIN_DP
        val block = 1f + padRatio
        val byShare = (remaining * HEIGHT_SHARE / block).roundToInt()
        val clamped = byShare.coerceIn(HEIGHT_MIN_DP, HEIGHT_MAX_DP)
        val cap = ((remaining - HEIGHT_RESERVE_DP) / block).roundToInt()
        return minOf(clamped, cap).coerceAtLeast(0)
    }
}

/**
 * The in-app 「今日の人」: a plain View hosting [PersonComposer].
 * The caller sizes it (the composition centers itself in whatever
 * rect it gets, pad included). Set a contentDescription at the call
 * site (the day's clothing answer), as with IconView.
 */
class PersonView(
    ctx: Context,
    spec: PersonSpec
) : View(ctx) {
    internal var spec = spec
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        PersonComposer.draw(
            canvas, context, spec, 0f, 0f, width.toFloat(), height.toFloat()
        )
    }
}
