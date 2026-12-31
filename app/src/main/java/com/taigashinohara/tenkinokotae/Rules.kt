package com.taigashinohara.tenkinokotae

/**
 * 数値 → 行動への変換ルール（設計 v1.3 §3 が正本）。
 * すべて体感温度（apparent temperature）を物差しにする。純粋関数のみ（単体テスト対象）。
 */
object Rules {

    // ---------- 前日比 ----------

    /** level: -3 別世界級に寒い … 0 ほぼ同じ … +3 別世界級に暖かい */
    data class DiffResult(val phrase: String, val level: Int)

    /**
     * [feel] はその日の体感の平均。暑い日の上昇を「暖かい」、夏日の下降を「寒い」と
     * 言わないために使う。分からなければ null。
     */
    fun diffWord(diff: Double, base: String = "昨日", feel: Double? = null): DiffResult =
        diffHeadline(diff, base, feel).let { DiffResult(it.intro + it.big, it.level) }

    /**
     * 前日比の大見出し（v0.1.46、本人の指示「まずは昨日より暑いか
     * 寒いかを一番大きなテキスト表示」＋承認済みモック）：
     * [diffWord] の文を、導入（「昨日より」）と特大で出す程度語
     * （「ぐっと寒い」）に割った形。intro + big は常に
     * [diffWord] の phrase と一致する（テストで担保）。
     */
    data class DiffHeadline(val intro: String, val big: String, val level: Int)

    fun diffHeadline(diff: Double, base: String = "昨日", feel: Double? = null): DiffHeadline {
        val down = if (feel != null && feel >= COOL_FEEL) "涼しい" else "寒い"
        val up = if (feel != null && feel >= HOT_FEEL) "暑い" else "暖かい"
        return when {
            diff <= -10.0 -> DiffHeadline("${base}とは", "別世界なくらい$down", -3)
            diff <= -6.0 -> DiffHeadline("${base}より", "ぐっと$down", -2)
            diff <= -3.0 -> DiffHeadline("${base}より", "少し$down", -1)
            diff < 3.0 -> DiffHeadline("${base}と", "ほぼ同じ体感", 0)
            diff < 6.0 -> DiffHeadline("${base}より", "少し$up", 1)
            diff < 10.0 -> DiffHeadline("${base}より", "ぐっと$up", 2)
            else -> DiffHeadline("${base}とは", "別世界なくらい$up", 3)
        }
    }

    /** 下がっても「涼しい」と感じる体感（℃）。 */
    private const val COOL_FEEL = 20.0

    /** [feelWord] が「暑い」と言い始める体感（℃）。 */
    private const val HOT_FEEL = 28.0

    /**
     * 日中体感温度そのものの評価語（前日比が作れない日の大見出し用）。
     * [conclusionNoYesterday] の文と帯を共有する正本。
     */
    fun feelWord(avg: Double): String = when {
        avg >= 28.0 -> "かなり暑い"
        avg >= 23.0 -> "暖かい"
        avg >= 18.0 -> "過ごしやすい暖かさ"
        avg >= 13.0 -> "少し肌寒い"
        avg >= 8.0 -> "寒い"
        avg >= 3.0 -> "しっかり寒い"
        else -> "凍える寒さ"
    }

    /** その日に 9〜17時台のデータが1件でもあるか。 */
    fun hasDaytimeHours(day: DayForecast): Boolean = day.hours.any { it.hour in 9..17 }

    /**
     * 0〜23時がそろっていない「部分日」か。予備源（MET Norway）の
     * 「今日」は現在時刻以降しかないため、夕方取得では朝の時間が
     * 欠けた部分日になる。完全日のふりをしないための判定に使う。
     */
    fun isPartialDay(day: DayForecast): Boolean {
        if (day.hours.isEmpty()) return false
        val hs = day.hours.map { it.hour }
        return hs.size < 24 || hs.minOrNull()!! > 0 || hs.maxOrNull()!! < 23
    }

    /**
     * 評価に使う体感温度の平均。原則は「自分が名乗る時間帯に実在する
     * 時間だけを使う」：
     * - 9〜17時（日中）にデータがあれば、その実在分だけの平均。
     * - 9〜17時が1件も無い日（予備源を夕方に取得した「今日」など）は、
     *   日中の平均のふりをせず、その日に残っている時間（実在分全部）の
     *   平均へ明示的に切り替える。呼び出し側は [hasDaytimeHours] で
     *   どちらの評価か区別できる（結論の前日比は切り替え先を日中と
     *   して比べない — [matchedDaytimeAvgs] を使う）。
     * - データ自体が無い日は 0.0。
     */
    fun daytimeAvg(day: DayForecast): Double {
        val hs = day.hours.filter { it.hour in 9..17 }
        val src = if (hs.isEmpty()) day.hours else hs
        if (src.isEmpty()) return 0.0
        return src.map { it.apparent }.average()
    }

    /**
     * 前日比のための「同じ時間同士」の日中平均ペア（today, yesterday）。
     * 両日に共通して実在する 9〜17時の時間だけで平均するので、片方が
     * 部分日でも比べる時間帯がずれない。共通する日中の時間が1件も
     * 無い場合は比べようがないので null（呼び出し側は前日比を作らず、
     * 絶対評価に切り替える）。
     */
    fun matchedDaytimeAvgs(
        today: DayForecast, yesterday: DayForecast
    ): Pair<Double, Double>? {
        val tHours = today.hours.filter { it.hour in 9..17 }.map { it.hour }.toSet()
        val yHours = yesterday.hours.filter { it.hour in 9..17 }.map { it.hour }.toSet()
        val common = tHours intersect yHours
        if (common.isEmpty()) return null
        fun avg(day: DayForecast): Double =
            day.hours.filter { it.hour in common }.map { it.apparent }.average()
        return avg(today) to avg(yesterday)
    }

    /** 日中 9〜18時の最大風速（m/s）。 */
    fun daytimeMaxWind(day: DayForecast): Double =
        day.hours.filter { it.hour in 9..17 }.maxOfOrNull { it.wind } ?: 0.0

    /** 1日の体感温度の寒暖差。 */
    fun dayNightGap(day: DayForecast): Double {
        if (day.hours.isEmpty()) return 0.0
        val apps = day.hours.map { it.apparent }
        return (apps.maxOrNull() ?: 0.0) - (apps.minOrNull() ?: 0.0)
    }

    // ---------- 服装 ----------

    data class Clothing(val rank: Int, val title: String, val sub: String, val lead: String)

    private val clothingTable = listOf(
        Clothing(0, "半袖Tシャツ", "薄着でOK", "半袖でOK。"),
        Clothing(1, "半袖 ／ 薄い長袖シャツ", "どちらでも快適", "半袖か薄い長袖で。"),
        Clothing(2, "長袖シャツ ＋ 薄手カーディガン", "羽織りが1枚あると安心", "長袖＋羽織りで。"),
        Clothing(3, "トレーナー／薄手ニット ＋ ライトアウター", "朝晩は羽織って", "トレーナー＋ライトアウターで。"),
        Clothing(4, "ニット ＋ コート", "しっかり防寒を", "ニット＋コートで正解。"),
        Clothing(5, "厚手ニット ＋ 冬コート ＋ マフラー", "首元まで暖かく", "冬コート＋マフラーで。"),
        Clothing(6, "ダウン ＋ 手袋・マフラー", "一番暖かい装備で", "ダウンで完全防備を。")
    )

    fun baseRank(daytimeTemp: Double): Int = when {
        daytimeTemp >= 28.0 -> 0
        daytimeTemp >= 23.0 -> 1
        daytimeTemp >= 18.0 -> 2
        daytimeTemp >= 13.0 -> 3
        daytimeTemp >= 8.0 -> 4
        daytimeTemp >= 3.0 -> 5
        else -> 6
    }

    /**
     * feelOffset: 寒がり +1 / ふつう 0 / 暑がり -1（ランクが大きいほど厚着）。
     * 強風（日中最大風速10m/s以上）の日は1ランク厚く。
     */
    fun clothing(day: DayForecast, feelOffset: Int): Clothing {
        return clothing(daytimeAvg(day), daytimeMaxWind(day), feelOffset)
    }

    fun clothing(apparent: Double, maxWind: Double, feelOffset: Int): Clothing {
        var rank = baseRank(apparent) + feelOffset
        if (maxWind >= 10.0) rank += 1
        return clothingTable[rank.coerceIn(0, 6)]
    }

    // ---------- 傘 ----------

    enum class UmbrellaLevel { NEED, FOLDING, NONE }

    data class Umbrella(val level: UmbrellaLevel, val title: String, val note: String, val lightRain: Boolean = false)

    fun umbrella(day: DayForecast): Umbrella {
        // 窓（7〜18時）は実在する時間だけを使う。窓が1件も無い日
        // （予備源を夜に取得した「今日」など）では「雨の心配なし」と
        // 決めつけず、その日に残っている時間で判定し直す。
        var window = day.hours.filter { it.hour in 7..18 }
        if (window.isEmpty()) window = day.hours
        return umbrella(window)
    }

    private val lightRainCodes = setOf(0, 1, 2, 3, 45, 48, 51, 53, 61, 80)

    fun umbrella(window: List<HourEntry>, expectedHours: Int = window.size): Umbrella {
        // 「雨が降る時間」は降水量ベースで数える（確率だけで2時間以上と数えない）
        val rainy = window.filter { it.precip >= 0.1 }
        val probMax = window.maxOfOrNull { it.precipProb ?: 0 } ?: 0
        val precipMax = window.map { it.precip }.filter { it.isFinite() }.maxOrNull() ?: 0.0
        // 最小の雨量だけが複数の枠に出ても、低確率で合計1mm未満なら折りたたみで備える。
        // 欠測・強風・雪・雷雨などをこの例外で軽く扱わない。
        val lightRain = window.size == expectedHours && rainy.isNotEmpty() && precipMax <= 0.1 &&
            window.all { (it.precipProb ?: -1) in 0..29 && it.precip.isFinite() && it.precip >= 0.0 } &&
            window.sumOf { Math.round(it.precip * 1000) } < 1000L &&
            rainy.all { it.wind < PersonMood.WIND_MS && it.weatherCode in lightRainCodes }
        // 降水確率がない予備源では、従来どおり降水量だけで判定する。
        val hasProb = window.any { it.precipProb != null }
        val level = if (hasProb) {
            when {
                lightRain -> UmbrellaLevel.FOLDING
                probMax >= 50 || precipMax >= 1.0 || rainy.size >= 2 -> UmbrellaLevel.NEED
                probMax >= 30 || precipMax >= 0.1 || rainy.size == 1 -> UmbrellaLevel.FOLDING
                else -> UmbrellaLevel.NONE
            }
        } else {
            when {
                precipMax >= 1.0 -> UmbrellaLevel.NEED
                precipMax >= 0.1 -> UmbrellaLevel.FOLDING
                else -> UmbrellaLevel.NONE
            }
        }
        val noteHours = if (rainy.isNotEmpty()) rainy else window.filter { (it.precipProb ?: 0) >= 30 }
        val note = when {
            noteHours.isEmpty() -> "雨の心配なし"
            noteHours.all { it.hour in 15..18 } -> "夕方だけ降りそう"
            noteHours.all { it.hour in 5..10 } -> "朝だけ降りそう"
            noteHours.size == 1 -> "${noteHours.first().hour}時ごろに通り雨"
            else -> "${noteHours.first().hour}〜${noteHours.last().hour}時ごろ降りそう"
        }
        val title = when (level) {
            UmbrellaLevel.NEED -> "傘がいる"
            UmbrellaLevel.FOLDING -> "折りたたみでOK"
            UmbrellaLevel.NONE -> "傘はいらない"
        }
        return Umbrella(level, title, note, lightRain)
    }

    // ---------- 日焼け止め ----------

    data class Sunscreen(val title: String, val sub: String)

    fun sunscreen(uvMax: Double): Sunscreen = when {
        uvMax < 3.0 -> Sunscreen("日焼け止めは不要", "日差しは弱め")
        uvMax < 6.0 -> Sunscreen("日焼け止めは塗ると安心", "出かける前に薄く")
        uvMax < 8.0 -> Sunscreen("日焼け止め必須", "しっかり塗って")
        else -> Sunscreen("日焼け止め必須 ＋ 帽子か日傘も", "日差しが強い日")
    }

    // ---------- 気圧 ----------

    /**
     * level: 2 急降下 / 1 下がり気味 / 0 少し下がり気味 / -1 下がりなし。
     * sensitivity: 0 弱い（level2のみ）/ 1 ふつう（level1以上）/ 2 敏感（level0以上）。
     *
     * v0.1.43 で気圧はホームの4枚目の答えカードへ格上げされた
     * （本人の指示「気圧も天気や気温と同じくらいの重要度で」）。
     * [state] はカードの答えになる短い状態語で、毎日必ず値を持つ
     * （下がりのない日は、6時間最大上昇が 3.0hPa 以上なら
     * 「上がり気味」、それ以外は「安定」— 上昇側に既存の閾値は
     * なかったため、level 1 の低下閾値 3.0 と対称に置いた）。
     * [note] は体調のひとことで、従来 α枠の表示条件だった
     * [visible]（感度で決まる）を満たす日だけ値を持つ — 感度の
     * 効き方は「注意のひとことを出すかどうか」として残る。
     * [title] / [action] は詳細の「今日の答え」相当の全文で不変。
     *
     * v0.1.46 で [headline] を追加：ホームの大表示（前日比に次ぐ
     * 2番目の特大文字「気圧 低め」）向けの短い語。下降系と
     * 絶対的な低さは「低め」、上昇系は「高め」、安定は「安定」、
     * 測れていない日は「未測定」。詳細な状態は [state] が正本。
     */
    data class PressureAdvice(
        val level: Int,
        val visible: Boolean,
        val title: String,
        val action: String,
        val timingNote: String,
        val maxDrop6h: Double,
        val maxRise6h: Double,
        val minPressure: Double,
        /** 6時間幅のペアが実在し、低下量を実際に測れたか。false の時 maxDrop6h は「未測定」であって 0.0 の実測ではない。 */
        val dropMeasured: Boolean,
        /** カードの状態語。低い気圧では低さと傾向を分けて示し、実測できない傾向は未測定とする。 */
        val state: String,
        /** 体調のひとこと（カードの補足）。[visible] の日だけ値を持ち、それ以外は空。 */
        val note: String,
        /** ホームの大表示向けの短い語（v0.1.46）：「低め」「高め」「安定」「未測定」。 */
        val headline: String
    )

    fun pressure(day: DayForecast, sensitivity: Int): PressureAdvice {
        // 6時間低下は「リストの並び」ではなく実時刻で測る： 時刻 h と
        // h+6 の両方が実在するペアだけを使う（部分日では開始位置が
        // 0時とは限らず、インデックス＝時刻の前提は崩れる）。
        val byHour = day.hours.filter { it.pressure.isFinite() }.associate { it.hour to it.pressure }
        var maxDrop = 0.0
        var dropEndHour = -1
        var maxRise = 0.0
        var measured = false
        for ((h, p0) in byHour) {
            val p6 = byHour[h + 6] ?: continue
            measured = true
            val d = p0 - p6
            if (d > maxDrop) { maxDrop = d; dropEndHour = h + 6 }
            if (-d > maxRise) maxRise = -d
        }
        val minP = byHour.values.minOrNull() ?: Double.NaN
        val dropLevel = when {
            maxDrop >= 6.0 -> 2
            maxDrop >= 3.0 -> 1
            maxDrop >= 1.5 -> 0
            else -> -1
        }
        val lowLevel = when {
            minP < 1003.0 -> 2
            minP < 1007.0 -> 1
            else -> -1
        }
        val level = maxOf(dropLevel, lowLevel)
        val state = when {
            dropLevel == 2 -> "急降下"
            dropLevel == 1 -> "下がり気味"
            dropLevel == 0 -> "少し下がり気味"
            lowLevel >= 1 && !measured -> "低め・変化は未測定"
            lowLevel >= 1 && maxRise >= 3.0 -> "低めで上がり気味"
            lowLevel >= 1 -> "低めで横ばい"
            !measured -> "未測定"
            maxRise >= 3.0 -> "上がり気味"
            else -> "安定"
        }
        val visible = when (sensitivity) {
            0 -> level >= 2
            2 -> level >= 0
            else -> level >= 1
        }
        val action = when (level) {
            2 -> "予定は軽めに。早めの休憩を先に確保して"
            1 -> "水分をこまめに。予定は詰めすぎないで"
            0 -> "敏感な人は無理のない範囲で"
            else -> ""
        }
        val title = when (dropLevel) {
            2 -> "気圧が急降下。頭痛・だるさが出やすいかも"
            1 -> "気圧が下がり気味。頭が重くなりやすいかも"
            0 -> "気圧は少し下がり気味"
            else -> if (lowLevel >= 1) "気圧は${state}" else ""
        }
        val timing = if (dropLevel >= 0) {
            "${forecastHour(dropEndHour - 6).removeSuffix("時")}〜${forecastHour(dropEndHour)}に低下"
        } else ""
        val isVisible = visible && level >= 0
        val note = when {
            !isVisible -> ""
            level >= 2 -> "頭痛・だるさが出やすいかも"
            level == 1 -> "頭が重くなりやすいかも"
            else -> action // level 0: 「敏感な人は無理のない範囲で」
        }
        // 大表示の語（v0.1.46）：下降系（dropLevel >= 0）と絶対的な
        // 低さ（lowLevel >= 1）はどちらも「低め」。低くもなく下がりも
        // していない上昇は「高め」、どちらでもなければ「安定」、
        // 6時間ペアが測れていない日は「未測定」。
        val headline = when {
            dropLevel >= 0 -> "低め"
            lowLevel >= 1 -> "低め"
            state == "上がり気味" -> "高め"
            state == "安定" -> "安定"
            else -> "未測定"
        }
        return PressureAdvice(
            level, isVisible, title, action, timing,
            maxDrop, maxRise, minP, measured, state, note, headline
        )
    }

    // ---------- 帰りの1行 ----------

    fun eveningLine(day: DayForecast): String {
        val evening = day.hours.filter { it.hour in 17..22 }
        val rain = evening.any { it.precip >= 0.1 || (it.precipProb ?: 0) >= 50 }
        val eveAvg = if (evening.isEmpty()) daytimeAvg(day)
            else evening.map { it.apparent }.average()
        val cold = eveAvg <= daytimeAvg(day) - 5.0
        return when {
            rain && cold -> "帰り： 雨も冷えもあり。傘＋羽織りを"
            rain -> "帰り： 雨が降りそう。傘を忘れずに"
            cold -> "帰り： ぐっと冷える。羽織りを足して"
            else -> "帰りもそのままでOK"
        }
    }

    // ---------- 明日の1行 ----------

    fun tomorrowLine(today: DayForecast, tomorrow: DayForecast): String {
        // 今日が部分日でも、比べる時間帯がずれないよう共通の実在時間で比べる。
        val matched = matchedDaytimeAvgs(tomorrow, today)
        val diff = if (matched != null) {
            matched.first - matched.second
        } else {
            daytimeAvg(tomorrow) - daytimeAvg(today)
        }
        val word = diffWord(diff, "今日")
        val umb = when (umbrella(tomorrow).level) {
            UmbrellaLevel.NEED -> "傘がいる"
            UmbrellaLevel.FOLDING -> "折りたたみ傘を"
            UmbrellaLevel.NONE -> "傘はいらない"
        }
        return "明日： ${word.phrase}。$umb"
    }

    // ---------- 夜間モード（明日の主表示、v0.1.36） ----------

    /** 夜間モードへの切替時刻（時）。この時刻以降、ホームの主表示は明日になる。 */
    const val NIGHT_SWITCH_HOUR = 19

    /** ホームの主表示が指す日。 */
    enum class HomeDay { TODAY, TOMORROW }

    /** 時刻だけから決まる自動の主表示。 */
    fun autoHomeDay(hourOfDay: Int): HomeDay =
        if (hourOfDay >= NIGHT_SWITCH_HOUR) HomeDay.TOMORROW else HomeDay.TODAY

    /**
     * ホームの主表示の決定：夜間（[NIGHT_SWITCH_HOUR] 以降）で明日の
     * データが実在し、手動で今日に戻されていない時だけ TOMORROW。
     * 明日のデータが無い時に明日表示のふりはしない（呼び出し側は
     * 今日表示のまま＋理由の注記に落とす）。
     */
    fun resolveHomeDay(
        hourOfDay: Int, manualToday: Boolean, tomorrowAvailable: Boolean
    ): HomeDay =
        if (!manualToday && tomorrowAvailable &&
            autoHomeDay(hourOfDay) == HomeDay.TOMORROW
        ) HomeDay.TOMORROW else HomeDay.TODAY

    /** "2026-11-27" -> "11/27（金）"。パースできない文字列はそのまま返す。 */
    fun dateLabel(dateStr: String): String {
        val d = try {
            java.time.LocalDate.parse(dateStr)
        } catch (e: Exception) {
            return dateStr
        }
        val dow = when (d.dayOfWeek) {
            java.time.DayOfWeek.MONDAY -> "月"
            java.time.DayOfWeek.TUESDAY -> "火"
            java.time.DayOfWeek.WEDNESDAY -> "水"
            java.time.DayOfWeek.THURSDAY -> "木"
            java.time.DayOfWeek.FRIDAY -> "金"
            java.time.DayOfWeek.SATURDAY -> "土"
            java.time.DayOfWeek.SUNDAY -> "日"
        }
        return "${d.monthValue}/${d.dayOfMonth}（$dow）"
    }

    /**
     * 今夜の1行（夜間モードで、明日の主表示の脇に今日の要約として
     * 残す）。[eveningLine] と同じ材料（夕方以降の雨と冷え）を、
     * 「帰り」ではなく「今夜」の言葉で言う。
     */
    fun tonightLine(day: DayForecast): String {
        val night = day.hours.filter { it.hour in NIGHT_SWITCH_HOUR..23 }
        val src = if (night.isEmpty()) day.hours.filter { it.hour in 17..23 } else night
        val rain = src.any { it.precip >= 0.1 || (it.precipProb ?: 0) >= 50 }
        val cold = src.isNotEmpty() &&
            src.map { it.apparent }.average() <= daytimeAvg(day) - 5.0
        return when {
            rain && cold -> "今夜： 雨も冷えもあり。傘＋羽織りを"
            rain -> "今夜： 雨が降りそう。傘を忘れずに"
            cold -> "今夜： ぐっと冷える。羽織りを足して"
            else -> "今夜もそのままでOK"
        }
    }

    // ---------- 結論 ----------

    /**
     * [base] は比較相手の呼び名（"昨日" が既定、明日表示では "今日"）、
     * [dayWord] は表示する日そのものの呼び名（絶対評価へ落ちる時に使う）。
     */
    fun conclusion(
        today: DayForecast, yesterday: DayForecast, feelOffset: Int,
        base: String = "昨日", dayWord: String = "今日"
    ): String {
        // 前日比は「同じ時間同士」で比べる。共通の日中時間が無い日
        // （予備源を夕方以降に取得し、今日に日中データが無い場合）は、
        // 夜の平均と昨日の日中を引いて「昨日より寒い」を作らず、
        // 昨日の無い時と同じ絶対評価に切り替える。
        val matched = matchedDaytimeAvgs(today, yesterday)
            ?: return conclusionNoYesterday(today, feelOffset, dayWord)
        val diff = diffWord(matched.first - matched.second, base)
        val lead = clothing(today, feelOffset).lead
        return "${diff.phrase}。$lead"
    }

    /**
     * 昨日のデータが無い時（予備源のみで表示する時）の結論。
     * 前日比の代わりに、その日の日中体感温度そのものの評価（服装帯と連動）＋服装の一文。
     */
    fun conclusionNoYesterday(
        today: DayForecast, feelOffset: Int, dayWord: String = "今日"
    ): String {
        val avg = daytimeAvg(today)
        return "${dayWord}は${feelWord(avg)}。${clothing(today, feelOffset).lead}"
    }

    /** 朝晩の寒暖差が大きい日の追加の一言（なければ null）。 */
    fun gapNote(day: DayForecast): String? =
        if (dayNightGap(day) >= 7.0) "夜は冷える。羽織りを足して" else null
}

internal fun forecastHour(hour: Int): String = if (hour >= 24) "翌${hour % 24}時" else "${hour}時"
