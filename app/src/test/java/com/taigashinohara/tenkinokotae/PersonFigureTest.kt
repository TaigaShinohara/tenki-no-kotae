package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「今日の人」 (v0.1.14): the pure variation function — what the picture
 * must *say*: garment per rank, the umbrella in hand, the hat
 * threshold, and the cold / heat marks. The drawing itself is checked
 * in [PersonDrawingTest].
 */
class PersonFigureTest {

    private fun spec(
        rank: Int,
        level: Rules.UmbrellaLevel = Rules.UmbrellaLevel.NONE,
        uvMax: Double = 0.0
    ) = PersonFigure.spec(rank, level, uvMax)

    @Test fun garment_followsRank() {
        assertEquals(PersonGarment.TEE_SHORTS, spec(0).garment)
        assertEquals(PersonGarment.SHIRT, spec(1).garment)
        assertEquals(PersonGarment.CARDIGAN, spec(2).garment)
        assertEquals(PersonGarment.SWEATER_OUTER, spec(3).garment)
        assertEquals(PersonGarment.COAT, spec(4).garment)
        assertEquals(PersonGarment.COAT_SCARF, spec(5).garment)
        assertEquals(PersonGarment.DOWN_GLOVES, spec(6).garment)
    }

    @Test fun garment_rankIsClamped() {
        assertEquals(PersonGarment.TEE_SHORTS, spec(-2).garment)
        assertEquals(PersonGarment.DOWN_GLOVES, spec(9).garment)
    }

    @Test fun umbrella_followsLevel() {
        assertEquals(PersonHeld.OPEN, spec(3, Rules.UmbrellaLevel.NEED).held)
        assertEquals(PersonHeld.FOLDED, spec(3, Rules.UmbrellaLevel.FOLDING).held)
        assertEquals(PersonHeld.NONE, spec(3, Rules.UmbrellaLevel.NONE).held)
    }

    @Test fun hat_fromUvMustLevel() {
        // Rules.sunscreen: 必須 starts at UV 6. The hat follows it.
        assertFalse(spec(0, uvMax = 5.9).head == PersonHead.CAP)
        assertTrue(spec(0, uvMax = 6.0).head == PersonHead.CAP)
        assertTrue(spec(0, uvMax = 7.9).head == PersonHead.CAP)
        // From UV 8 the parasol replaces the hat.
        assertFalse(spec(0, uvMax = 8.0).head == PersonHead.CAP)
    }

    @Test fun shiver_onlyOnColdRanks() {
        assertFalse(spec(4).shiver)
        assertTrue(spec(5).shiver)
        assertTrue(spec(6).shiver)
    }

    @Test fun sweat_onlyOnHottestRank() {
        assertTrue(spec(0).sweat)
        assertFalse(spec(1).sweat)
        assertFalse(spec(6).sweat)
    }

    @Test fun coldestDay_allColdSignsTogether() {
        val s = spec(6, Rules.UmbrellaLevel.NEED, uvMax = 1.0)
        assertEquals(PersonGarment.DOWN_GLOVES, s.garment)
        assertEquals(PersonHeld.OPEN, s.held)
        assertTrue(s.shiver)
        assertFalse(s.sweat)
        assertFalse(s.head == PersonHead.CAP)
    }

    @Test fun hottestDay_allHeatSignsTogether() {
        val s = spec(0, Rules.UmbrellaLevel.NONE, uvMax = 9.0)
        assertEquals(PersonGarment.TEE_SHORTS, s.garment)
        assertTrue(s.sweat)
        assertEquals(PersonHeld.PARASOL, s.held)
        assertFalse(s.head == PersonHead.CAP)
        assertFalse(s.shiver)
    }

    // ---- v0.1.16: the spec now picks generated picture assets ----

    @Test fun art_followsGarment() {
        // One portrait per garment, in rank order — the compositor's
        // base layer. A mix-up here would dress the person in the
        // wrong rank's clothes while the text says another.
        assertEquals(PersonArt.RANK0, PersonFigure.art(PersonGarment.TEE_SHORTS))
        assertEquals(PersonArt.RANK1, PersonFigure.art(PersonGarment.SHIRT))
        assertEquals(PersonArt.RANK2, PersonFigure.art(PersonGarment.CARDIGAN))
        assertEquals(PersonArt.RANK3, PersonFigure.art(PersonGarment.SWEATER_OUTER))
        assertEquals(PersonArt.RANK4, PersonFigure.art(PersonGarment.COAT))
        assertEquals(PersonArt.RANK5, PersonFigure.art(PersonGarment.COAT_SCARF))
        assertEquals(PersonArt.RANK6, PersonFigure.art(PersonGarment.DOWN_GLOVES))
    }

    // ---- v0.1.18: the person's height is sized from the leftover ----

    // ---- v0.1.19: the layered outfit ----

    private fun spec19(
        rank: Int,
        level: Rules.UmbrellaLevel = Rules.UmbrellaLevel.NONE,
        uvMax: Double = 0.0,
        snow: Boolean = false
    ) = PersonFigure.spec(rank, level, uvMax, snow)

    // ---- the figure and the answer cards give the same answer ----

    private val uvSamples = listOf(0.0, 3.0, 5.9, 6.0, 7.9, 8.0, 11.0)

    @Test fun figureAgreesWithTheCards_onEveryCombination() {
        for (r in 0..6) for (level in Rules.UmbrellaLevel.entries) for (uv in uvSamples) {
            for (snow in listOf(false, true)) {
                val s = spec19(r, level, uvMax = uv, snow = snow)
                val case = "rank $r $level uv $uv snow $snow"
                // 服装: the rank's own clothes, rain or not.
                assertEquals(case, PersonFigure.garmentOf(r), s.garment)
                assertFalse(case, s.raincoat)
                // 雨傘: the umbrella card's answer is what is in hand.
                when (level) {
                    Rules.UmbrellaLevel.NEED -> assertEquals(case, PersonHeld.OPEN, s.held)
                    Rules.UmbrellaLevel.FOLDING -> assertEquals(case, PersonHeld.FOLDED, s.held)
                    Rules.UmbrellaLevel.NONE -> assertTrue(case,
                        s.held != PersonHeld.OPEN && s.held != PersonHeld.FOLDED)
                }
                // 日焼け止め「帽子か日傘」: never both, and one of them on a dry day.
                assertFalse(case, s.head == PersonHead.CAP && s.held == PersonHeld.PARASOL)
                val advised = "帽子か日傘" in Rules.sunscreen(uv).title
                assertEquals(case, advised && level == Rules.UmbrellaLevel.NONE,
                    s.held == PersonHeld.PARASOL)
                val expectedHead = when {
                    snow -> PersonHead.KNITCAP
                    level == Rules.UmbrellaLevel.NONE && uv >= 6.0 && uv < 8.0 -> PersonHead.CAP
                    else -> PersonHead.NONE
                }
                assertEquals(case, expectedHead, s.head)
            }
        }
    }

    @Test fun muffler_appearsExactlyWhenTheClothingAnswerSaysSo() {
        for (feel in -20..40) {
            val clothing = Rules.clothing(feel.toDouble(), 0.0, 0)
            val s = spec19(clothing.rank, Rules.UmbrellaLevel.NEED)
            for (scarf in DressScarf.entries) {
                val worn = DressUp(scarf = scarf).wear(s)
                val wraps = "マフラー" in clothing.title && scarf != DressScarf.NONE
                assertEquals("$feel $scarf", wraps, worn.neck == PersonNeck.MUFFLER)
                assertEquals("$feel $scarf", if (wraps) scarf else DressScarf.AUTO,
                    if (worn.scarf == DressScarf.NONE) DressScarf.AUTO else worn.scarf)
            }
        }
    }

    @Test fun knitcap_onSnowDaysBeatsTheCap() {
        val s = spec19(3, uvMax = 7.0, snow = true)
        assertEquals(PersonHead.KNITCAP, s.head)
        assertFalse(s.head == PersonHead.CAP)
        assertEquals(PersonHead.CAP, spec19(3, uvMax = 7.0, snow = false).head)
        assertEquals(PersonHead.NONE, spec19(3, uvMax = 2.0, snow = false).head)
    }

    @Test fun parasol_needsUv8AndNoRainUmbrella() {
        assertEquals(PersonHeld.PARASOL, spec19(2, uvMax = 8.0).held)
        assertEquals(PersonHeld.PARASOL, spec19(0, uvMax = 9.5).held)
        // The rain umbrella always wins over the parasol.
        assertEquals(
            PersonHeld.OPEN,
            spec19(2, Rules.UmbrellaLevel.NEED, uvMax = 9.0).held
        )
        assertEquals(
            PersonHeld.FOLDED,
            spec19(2, Rules.UmbrellaLevel.FOLDING, uvMax = 9.0).held
        )
        // Below UV 8 there is no parasol (the hand stays empty).
        assertEquals(PersonHeld.NONE, spec19(2, uvMax = 7.9).held)
    }

    @Test fun hottestDay_isEmptyHandedAndSlumped() {
        // 猛暑は持ち物ではなく「ぐったり」で伝える。
        val s = spec19(0, uvMax = 3.0)
        assertEquals(PersonHeld.NONE, s.held)
        assertEquals(PersonNeck.NONE, s.neck)
        assertEquals(PersonMood.HOT, PersonMood.of(false, null, Rules.UmbrellaLevel.NONE, null, 0))
    }

    @Test fun mufflerAndMittens_onTheColdRanks() {
        assertEquals(PersonNeck.MUFFLER, spec19(5).neck)
        assertEquals(PersonNeck.MUFFLER, spec19(6).neck)
        assertEquals(PersonNeck.NONE, spec19(4).neck)
        assertTrue(spec19(6).mittens)
        assertFalse(spec19(5).mittens)
    }

    // ---- v0.1.20: outfit-linked elements derive from the outfit ----

    @Test fun outfitLinked_followsTheOutfitAlone() {
        // Rank 0 carries its sweat and nothing else — in particular
        // no muffler, whatever the day around it is doing.
        val l0 = PersonFigure.outfitLinked(0)
        assertEquals(PersonNeck.NONE, l0.neck)
        assertFalse(l0.mittens)
        assertFalse(l0.shiver)
        assertTrue(l0.sweat)
        // The mid ranks carry nothing.
        for (r in 1..4) {
            val l = PersonFigure.outfitLinked(r)
            assertEquals("rank $r", PersonNeck.NONE, l.neck)
            assertFalse("rank $r", l.mittens)
            assertFalse("rank $r", l.shiver)
            assertFalse("rank $r", l.sweat)
        }
        // Rank 5: muffler + shiver, bare hands. Rank 6 adds mittens.
        val l5 = PersonFigure.outfitLinked(5)
        assertEquals(PersonNeck.MUFFLER, l5.neck)
        assertFalse(l5.mittens)
        assertTrue(l5.shiver)
        assertFalse(l5.sweat)
        val l6 = PersonFigure.outfitLinked(6)
        assertEquals(PersonNeck.MUFFLER, l6.neck)
        assertTrue(l6.mittens)
        assertTrue(l6.shiver)
        assertFalse(l6.sweat)
    }

    @Test fun spec_agreesWithOutfitLinked() {
        // The auto spec's linked fields are the outfit derivation
        // itself (no weather inputs in play), so the test screen
        // and Home can never drift apart on what an outfit carries.
        for (r in 0..6) {
            val s = spec19(r)
            val l = PersonFigure.outfitLinked(r)
            assertEquals("rank $r neck", l.neck, s.neck)
            assertEquals("rank $r mittens", l.mittens, s.mittens)
            assertEquals("rank $r shiver", l.shiver, s.shiver)
            assertEquals("rank $r sweat", l.sweat, s.sweat)
        }
    }

    @Test fun headroomIsSharedByHomeAndThePainter() {
        val neutral = spec19(3)
        val hat = neutral.copy(head = PersonHead.CAP)
        val open = neutral.copy(held = PersonHeld.OPEN)
        assertEquals(0f, PersonFigure.padTopRatio(neutral), 0f)
        assertTrue(PersonFigure.padTopRatio(open) > PersonFigure.padTopRatio(hat))
        assertTrue(PersonFigure.padTopRatio(hat) > 0f)
        assertEquals(PersonFigure.padTopRatio(open), PersonFigure.padTopRatio(open.copy(head = PersonHead.CAP)), 0f)
        assertEquals(0f, PersonFigure.padTopRatio(hat.copy(raincoat = true)), 0f)
    }
}
