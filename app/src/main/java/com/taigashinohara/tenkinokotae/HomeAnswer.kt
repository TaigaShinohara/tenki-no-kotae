package com.taigashinohara.tenkinokotae

/** ホームの大見出し（その日いちばん先に知らせたいこと）と、その下の1行。 */
data class HomeHeadline(val big: String, val sub: String)

/**
 * 大見出しは次の順で1つだけ選ぶ：気圧の注意 → 強風 → 雨傘 → 折りたたみ傘 →
 * 前日との大きな差 → 日傘 → 前日比（またはその日の体感）。
 * 見出しに使わなかった前日比と気圧は、下の1行に残す。
 */
fun homeHeadline(
    pressure: Rules.PressureAdvice,
    windy: Boolean,
    umbrella: Rules.UmbrellaLevel?,
    diff: Rules.DiffHeadline?,
    /** 前日と比べられない日の体感の言葉。 */
    feel: String,
    dayWord: String,
    parasol: Boolean
): HomeHeadline {
    val pressureText = "気圧 ${pressure.headline}"
    val diffText = diff?.let { it.intro + it.big } ?: "${dayWord}は$feel"
    val both = "$diffText・$pressureText"
    val calmHeadline = HomeHeadline(
        diff?.big ?: feel,
        "${diff?.intro ?: "${dayWord}は"}・$pressureText"
    )
    return when {
        pressure.note.isNotEmpty() -> HomeHeadline(pressureText, diffText)
        windy -> HomeHeadline("風が強い", both)
        umbrella == Rules.UmbrellaLevel.NEED -> HomeHeadline("雨傘を持って", both)
        umbrella == Rules.UmbrellaLevel.FOLDING -> HomeHeadline("折りたたみ傘を", both)
        diff != null && kotlin.math.abs(diff.level) >= 2 -> calmHeadline
        parasol -> HomeHeadline("日傘を持って", both)
        else -> calmHeadline
    }
}
