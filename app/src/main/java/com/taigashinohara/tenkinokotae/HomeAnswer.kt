package com.taigashinohara.tenkinokotae

import java.time.LocalDate

/** ホームとウィジェットの大見出し（出かける前にすること1つ）と、その理由の1行。 */
data class HomeHeadline(val big: String, val sub: String)

/**
 * 大見出しは状態ではなく行動の言葉で、次の順に1つだけ選ぶ：雨傘 → 気圧の注意 → 強風 →
 * 折りたたみ傘 → 前日との大きな差 → 日傘 → 服装。
 * 見出しの理由になる前日比・風・気圧は、下の1行に文として残す。
 */
fun homeHeadline(
    pressure: Rules.PressureAdvice,
    windy: Boolean,
    umbrella: Rules.UmbrellaLevel?,
    diff: Rules.DiffHeadline?,
    /** 前日と比べられない日の体感の言葉。 */
    feel: String,
    dayWord: String,
    parasol: Boolean,
    /** 服装の答え（[clothingHeadline]）。 */
    clothing: String,
    snow: Boolean = false
): HomeHeadline {
    val diffText = diff?.let { it.intro + it.big } ?: "${dayWord}は$feel"
    val both = "$diffText・気圧 ${pressure.headline}"
    return when {
        umbrella == Rules.UmbrellaLevel.NEED -> HomeHeadline(if (snow) "傘を持って" else "雨傘を持って", both)
        pressure.note.isNotEmpty() -> HomeHeadline(if (pressure.level >= 2) "予定は軽めに" else "無理をしないで", both)
        windy -> HomeHeadline("風を防ぐ服で", "風が強い・$diffText")
        umbrella == Rules.UmbrellaLevel.FOLDING -> HomeHeadline("折りたたみ傘を", both)
        diff != null && kotlin.math.abs(diff.level) >= 2 -> HomeHeadline(clothing, both)
        parasol -> HomeHeadline("日傘を持って", both)
        else -> HomeHeadline(clothing, both)
    }
}

/** 服装の段だけから言える、短い答え。 */
private val clothingByRank = listOf(
    "半袖一枚で", "薄手のシャツで", "長袖に羽織りを", "軽い上着を着て",
    "コートを着て", "冬コートを着て", "ダウンを着て"
)

/** 初めて開く人も昨日の服を思い出さずに選べる。体感の前日差は補足に残す。 */
internal fun clothingHeadline(rank: Int?): String =
    rank?.let { clothingByRank.getOrNull(it) } ?: "服装は予報不足"

/** 比べる相手の呼び名。 */
internal fun comparisonBase(date: LocalDate, today: LocalDate): String = when {
    date == today.plusDays(1) -> "今日"
    date < today -> "一昨日"
    else -> "昨日"
}

/** ホームとウィジェットが同じ答えを言うための入口。 */
internal fun OutingAdvice.headline(
    pressure: Rules.PressureAdvice, person: PersonSpec?, base: String, dayWord: String
): HomeHeadline {
    val diff = diffHeadline(base)
    return homeHeadline(
        pressure, windy, umbrella?.level, diff, feelWord, dayWord,
        parasol = person?.held == PersonHeld.PARASOL,
        clothing = clothingHeadline(clothing?.rank),
        snow = snow
    )
}
