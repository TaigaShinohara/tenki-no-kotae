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

/**
 * 服装の答え。前日の同じ時間の服装（[previousRank]）と比べられる日は「昨日と同じ服で」のように、
 * 昨日の自分を物差しにする。体感の差と服の差が食い違う日は、比べずに今日の服を言う。
 */
fun clothingHeadline(rank: Int?, previousRank: Int?, diffLevel: Int?, base: String): String {
    if (rank == null) return "服装は予報不足"
    val today = clothingByRank[rank.coerceIn(0, 6)]
    // 日付をまたいだ帰り道では、一昨日の服は物差しにならない。
    if (previousRank == null || diffLevel == null || base !in setOf("昨日", "今日")) return today
    val change = rank - previousRank
    return when {
        change == 0 && diffLevel in -1..1 -> "${base}と同じ服で"
        change > 0 && diffLevel <= -2 -> if (rank >= 4) "しっかり厚着で" else today
        change > 0 && diffLevel == -1 -> "${base}より厚着で"
        change < 0 && diffLevel >= 2 -> if (rank <= 2) "ぐっと薄着で" else today
        change < 0 && diffLevel == 1 -> "${base}より薄着で"
        else -> today
    }
}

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
        clothing = clothingHeadline(clothing?.rank, previousClothing?.rank, diff?.level, base),
        snow = snow
    )
}
