package com.taigashinohara.tenkinokotae

import java.security.MessageDigest

/**
 * 病名と、薬・医療の指示に触れる語。端末AIの文はこれらを含むものを
 * 出さない（アプリの不文律： 確率表現のみ、病名・薬の指示なし —
 * 気圧の判定と同じ約束をAIの文にも課す）。ひとこと
 * （[HitokotoValidator]）と詳しい解説（ExplainValidator、
 * AiExplain.kt）で共有する。
 */
internal val AI_FORBIDDEN_WORDS = listOf(
    "薬", "服用", "病院", "受診", "診断", "治療",
    "頭痛", "片頭痛", "熱中症", "風邪", "インフルエンザ", "コロナ", "うつ病"
)

/**
 * アプリの答えと食い違う文か。「冬コートを着て」の下に「過ごしやすい一日」と
 * 出さないための検査で、迷う文は出さない側に倒す。[wholeDay] は1日を1文で
 * 言うひとこと用。時間帯ごとに書ける解説では、1日のどこにも当てはまらない語だけを断る。
 */
internal fun contradictsFeel(text: String, facts: DayFacts, wholeDay: Boolean): Boolean {
    val low = facts.feelMinC
    val high = facts.feelMaxC
    val comfortable = Regex("過ごしやす|すごしやす|心地[よ良い]|快適|気候に恵まれ").containsMatchIn(text)
    // 「暖かくして」は服装の話なので、暖かい日とは読まない。
    val warm = Regex("[暖温]か(?!く)|あたたか(?!く)|ぽかぽか|ポカポカ|陽気").containsMatchIn(text)
    val cold = Regex("寒|冷え|冷た").containsMatchIn(text)
    val dry = Regex("雨の心配(は|も)?(な|あり|い)|傘(は|も)?(不要|いら|要ら|必要な)").containsMatchIn(text)
    if (dry && facts.rain != "なし") return true
    if (low == null || high == null) return comfortable || warm || cold
    val comfortFits = if (wholeDay) low >= 13 && high < 28 else high >= 18 && low < 28
    return (comfortable && !comfortFits) || (warm && high < 18) || (cold && low >= 23)
}

/**
 * 「今日のひとこと」の材料・プロンプト・検証 (v0.1.51)。
 *
 * The one AI-written line on Home. Everything in this file is pure
 * (no Android, no ML Kit), so the prompt building and the output
 * validation are covered by plain JVM tests. The facts are the day's
 * measured values only — the same numbers the rule-based answers are
 * built from — and the validator refuses any sentence that invents
 * a number, names an illness / medicine, or runs long. A refused
 * sentence is never shown: the caller falls back to "no line at
 * all" (see OnDeviceAiBackend and docs/FEATURE_v0.1.51.md).
 */
data class DayFacts(
    /** 対象日: 今日 / 明日. */
    val dayWord: String,
    /** 比べる相手: 昨日 / 今日. */
    val baseWord: String,
    /** 前日比の言葉（ぐっと寒い 等）。比べられない日は当日の体感語。 */
    val diffWord: String,
    /** 天気の言葉（晴れ / 雨 等、weatherWordForCode の語）。 */
    val weatherWord: String,
    /** 外出時間帯の体感の範囲（℃、整数）。取れていない日は null。 */
    val feelMinC: Int?,
    val feelMaxC: Int?,
    /** 雨の有無と時間帯を言葉で（なし / 17〜20時ごろ雨 等）。 */
    val rain: String,
    /** 気圧の状態語（低め / 高め / 安定）。 */
    val pressureWord: String,
    /** 紫外線の程度を言葉で（弱い / ふつう / 強い / とても強い / 不明）。 */
    val uvWord: String,
    /** アプリが先に出した答え（大見出しと服装）。AIの文が食い違わないように渡す。 */
    val answer: String = ""
) {
    /**
     * The numbers a generated sentence may legitimately mention:
     * every digit that appears in the facts themselves (the feel
     * range, the rain timing), plus 1 — 一日・一番のような日常の
     * 言い回しを数値の捏造と誤判定しないための最小の例外
     * (docs/FEATURE_v0.1.51.md).
     */
    fun allowedNumbers(): Set<Int> {
        val out = mutableSetOf(1)
        fun scan(s: String) {
            Regex("\\d+").findAll(s).forEach { it.value.toIntOrNull()?.let(out::add) }
        }
        feelMinC?.let(out::add)
        feelMaxC?.let(out::add)
        scan(rain)
        return out
    }

    /** Cache key for a generated sentence: the facts, hashed. */
    fun cacheKey(): String {
        val raw = listOf(
            dayWord, baseWord, diffWord, weatherWord,
            feelMinC?.toString() ?: "-", feelMaxC?.toString() ?: "-",
            rain, pressureWord, uvWord, answer
        ).joinToString("|")
        return MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}

object HitokotoPrompt {

    /**
     * Plain text in, plain text out — no JSON. The output is a
     * single short sentence, so the guide's JSON discipline (schema
     * + tolerant parse) buys nothing here; the safety net is
     * [HitokotoValidator] instead (length / forbidden words /
     * number cross-check). Recorded in docs/FEATURE_v0.1.51.md.
     */
    fun build(f: DayFacts): String {
        val feel = if (f.feelMinC != null && f.feelMaxC != null) {
            if (f.feelMinC == f.feelMaxC) "${f.feelMinC}℃くらい"
            else "${f.feelMinC}℃から${f.feelMaxC}℃くらい"
        } else {
            "不明"
        }
        return """
            あなたは天気アプリの案内役です。下の「外出の情報」だけを使って、読み手への短いひとことを書いてください。

            条件:
            - 日本語で、40字以内の1文だけ。改行・引用符・前置きは付けない。
            - 情報にない数値・時刻・事実を作らない。
            - 病気の名前、体の不調、薬の話はしない。体調の良し悪しを断定しない。
            - 服装・傘・日焼け止めの結論はアプリが別に出すので繰り返さず、その日の空気感や過ごし方の雰囲気を伝える。
            - 「アプリの答え」と食い違うことを書かない。寒い日や暑い日を「過ごしやすい」「快適」と言わない。

            外出の情報:
            - アプリの答え: ${f.answer.ifEmpty { "不明" }}
            - 対象: ${f.dayWord}（比べる相手は${f.baseWord}）
            - ${f.baseWord}との体感の差: ${f.diffWord}
            - 天気: ${f.weatherWord}
            - 体感温度: $feel
            - 雨: ${f.rain}
            - 気圧: ${f.pressureWord}
            - 紫外線: ${f.uvWord}

            ひとこと:
        """.trimIndent()
    }
}

object HitokotoValidator {

    /** Hard cap for a shown sentence (the prompt asks for 40). */
    const val MAX_CHARS = 60

    /**
     * Cleans a raw model output into a showable sentence, or
     * returns null when it must not be shown: empty, over the cap,
     * a forbidden word, or a digit that appears in no fact (an
     * invented number). Only the first line is considered and
     * surrounding quotes are stripped — the model is told to emit
     * neither, but both are cheap to forgive.
     */
    fun clean(raw: String, facts: DayFacts): String? {
        var text = raw.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        text = text.trim('「', '」', '『', '』', '"', '“', '”', ' ', '　')
        if (text.isEmpty()) return null
        if (text.length > MAX_CHARS) return null
        if (AI_FORBIDDEN_WORDS.any { text.contains(it) }) return null
        if (contradictsFeel(text, facts, wholeDay = true)) return null
        if (Regex("必ず|絶対|大雨|豪雨|強い雨|雨.{0,6}強|土砂降り|ミリ|mm").containsMatchIn(text)) return null
        val allowed = facts.allowedNumbers()
        val invented = Regex("\\d+").findAll(text)
            .mapNotNull { it.value.toIntOrNull() }
            .any { it !in allowed }
        if (invented) return null
        return text
    }
}
