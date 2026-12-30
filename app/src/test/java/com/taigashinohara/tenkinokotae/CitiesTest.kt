package com.taigashinohara.tenkinokotae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The area list is every prefectural capital, and the original eight stay put. */
class CitiesTest {
    @Test fun everyPrefectureHasOneCapitalAndTheOriginalEightKeepTheirPlaces() {
        assertEquals(47, Cities.list.size)
        assertEquals(47, Cities.list.map { it.prefecture }.distinct().size)
        assertEquals(
            listOf("大阪", "東京", "名古屋", "仙台", "札幌", "福岡", "広島", "那覇"),
            Cities.list.take(8).map { it.name }
        )
        assertEquals(34.6937, Cities.byName("大阪")!!.lat, 0.00001)
        assertEquals(135.5023, Cities.byName("大阪")!!.lon, 0.00001)
        assertEquals(35.6762, Cities.byName("東京")!!.lat, 0.00001)
        assertEquals(139.6503, Cities.byName("東京")!!.lon, 0.00001)
        assertEquals(43.0618, Cities.byName("札幌")!!.lat, 0.00001)
        assertEquals(141.3545, Cities.byName("札幌")!!.lon, 0.00001)
        assertEquals(26.2124, Cities.byName("那覇")!!.lat, 0.00001)
        assertEquals(127.6809, Cities.byName("那覇")!!.lon, 0.00001)
        assertNull(Cities.byName("存在しない街"))
    }

    @Test fun searchMatchesCityPrefectureOrRegionAndKeepsPrefectureOrder() {
        assertEquals("仙台", Cities.grouped("宮城").single().second.single().name)
        assertEquals("京都", Cities.grouped("京都").single().second.single().name)
        assertEquals("東京", Cities.grouped("東京").single().second.single().name)
        val kyushu = Cities.grouped("九州").single()
        assertEquals("九州・沖縄", kyushu.first)
        assertTrue(kyushu.second.any { it.name == "福岡" })
        assertTrue(kyushu.second.any { it.name == "那覇" })
        val tohoku = Cities.grouped().first { it.first == "東北" }.second.map { it.name }
        assertEquals(listOf("青森", "盛岡", "仙台", "秋田", "山形", "福島"), tohoku)
        assertTrue(Cities.grouped("存在しない").isEmpty())
    }

    @Test fun explicitPrefectureInAnAddressFindsItsActualForecastStation() {
        fun names(query: String) = Cities.grouped(query).flatMap { it.second }.map { it.name }
        assertEquals(listOf("横浜"), names("神奈川県川崎市"))
        assertEquals(listOf("札幌"), names("北海道旭川市"))
        assertEquals(listOf("京都"), names("京都府宇治市"))
        assertEquals(listOf("東京"), names("東京都府中市"))
        assertTrue(names("川崎市").isEmpty())
    }

    @Test fun townAndPrefectureReadingsIncludeKanaAndMunicipalSuffixes() {
        for (city in Cities.list) {
            assertTrue(Cities.grouped(city.prefecture).flatMap { it.second }.contains(city))
            assertTrue(Cities.grouped(city.name + "市").flatMap { it.second }.contains(city))
        }
        fun result(query: String) = Cities.grouped(query).single().second.single().name
        assertEquals("仙台", result(" みやぎけん "))
        assertEquals("札幌", result("ｻｯﾎﾟﾛ"))
        assertEquals("京都", result("きょうと"))
        assertEquals("横浜", result("ヨコハマシ"))
        assertEquals("さいたま", result("さいたま市"))
        assertEquals("名古屋", result("あいち"))
    }
}
