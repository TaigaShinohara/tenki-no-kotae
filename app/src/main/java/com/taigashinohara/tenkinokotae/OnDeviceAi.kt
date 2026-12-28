package com.taigashinohara.tenkinokotae

import android.content.SharedPreferences
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 端末AI (Gemini Nano / ML Kit GenAI Prompt) の層 (v0.1.51)。
 *
 * Ported from the house guide （端末AI組み込みガイド） to Kotlin:
 * an abstract client, a state machine over it, and the rule that
 * every failure falls back — the AI writes only Home's
 * 「今日のひとこと」 line and the Detail screen's 「端末AIの解説」
 * (v0.1.52); the day's answers (前日比・気圧・服装・傘・
 * 日焼け止め） stay rule-based whatever happens here.
 *
 * - Status is one of four: AVAILABLE / NEEDS_DOWNLOAD /
 *   UNAVAILABLE / CHECK_FAILED. A failed status check does not end
 *   the story: generation is probed once directly, because devices
 *   exist whose check API fails while generation works.
 * - The model is never downloaded from the normal flow. Download
 *   happens only from the Settings screen's 「モデルを準備」.
 * - A first AICore failure is retried once after a short wait.
 * - Settled statuses and generated sentences are cached in prefs,
 *   so re-checks and re-generations are not repeated.
 */

/** The four states of the guide's state machine. */
enum class OnDeviceStatus { AVAILABLE, NEEDS_DOWNLOAD, UNAVAILABLE, CHECK_FAILED }

/** A generation / status failure whose [detail] is diagnostics-safe to keep. */
class AiException(val detail: String, cause: Throwable? = null) : Exception(detail, cause)

/** Download progress, surfaced only to the Settings screen. */
sealed interface DownloadEvent {
    data class Started(val totalBytes: Long) : DownloadEvent
    data class Progress(val downloadedBytes: Long, val totalBytes: Long) : DownloadEvent
    data object Completed : DownloadEvent
    data class Failed(val detail: String) : DownloadEvent
}

/**
 * The abstract client (the guide's OnDeviceTextClient). The ML Kit
 * implementation is [MlKitNanoClient]; tests drive a fake.
 */
interface OnDeviceTextClient {
    /** Raw status; implementations throw [AiException] on failure. */
    suspend fun checkStatus(): OnDeviceStatus

    /** Downloads the model, reporting through [onEvent]; the last event is Completed or Failed. */
    suspend fun download(onEvent: (DownloadEvent) -> Unit)

    /** Generates one completion for [prompt]; throws [AiException] on failure or empty output. */
    suspend fun generate(prompt: String): String
}

/** Minimal string store so the backend is testable without Android. */
interface AiKeyValueStore {
    fun get(key: String): String?
    fun put(key: String, value: String?)
}

class SharedPrefsAiStore(private val prefs: SharedPreferences) : AiKeyValueStore {
    override fun get(key: String): String? = prefs.getString(key, null)
    override fun put(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }
}

/**
 * Diagnostics detail for a failure: exception kind + code +
 * message, capped at [MAX_ERROR_DETAIL] chars. Kept in prefs and
 * readable on the Settings screen's 端末AI section; user-facing
 * copy elsewhere never carries a raw native message.
 */
internal fun aiErrorDetail(e: Throwable): String {
    val raw = when (e) {
        is AiException -> e.detail
        is GenAiException -> "GenAiException code=${e.errorCode}: ${e.message ?: "(no message)"}"
        else -> "${e.javaClass.simpleName}: ${e.message ?: "(no message)"}"
    }
    return raw.take(OnDeviceAiBackend.MAX_ERROR_DETAIL)
}

/** ML Kit GenAI Prompt (Gemini Nano via AICore), as implemented first in personal-color-check v1.9.0. */
class MlKitNanoClient : OnDeviceTextClient {

    private val model by lazy { Generation.getClient() }

    override suspend fun checkStatus(): OnDeviceStatus = try {
        when (model.checkStatus()) {
            FeatureStatus.AVAILABLE -> OnDeviceStatus.AVAILABLE
            FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> OnDeviceStatus.NEEDS_DOWNLOAD
            else -> OnDeviceStatus.UNAVAILABLE
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        throw AiException(aiErrorDetail(e), e)
    }

    override suspend fun download(onEvent: (DownloadEvent) -> Unit) {
        var totalBytes = -1L
        try {
            model.download().collect { status ->
                when (status) {
                    is DownloadStatus.DownloadStarted -> {
                        totalBytes = status.bytesToDownload
                        onEvent(DownloadEvent.Started(totalBytes))
                    }
                    is DownloadStatus.DownloadProgress ->
                        onEvent(DownloadEvent.Progress(status.totalBytesDownloaded, totalBytes))
                    is DownloadStatus.DownloadCompleted -> onEvent(DownloadEvent.Completed)
                    is DownloadStatus.DownloadFailed -> onEvent(DownloadEvent.Failed(aiErrorDetail(status.e)))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onEvent(DownloadEvent.Failed(aiErrorDetail(e)))
        }
    }

    override suspend fun generate(prompt: String): String {
        val response = try {
            model.generateContent(prompt)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw AiException(aiErrorDetail(e), e)
        }
        val text = response.candidates.firstOrNull()?.text?.trim().orEmpty()
        if (text.isEmpty()) throw AiException("生成結果が空でした")
        return text
    }
}

/**
 * The state machine (the guide's OnDeviceBackend, reduced to the
 * generations this app needs: the one-liner and the explanation,
 * both served by the one flow). All entry points are safe to
 * call from any state: the worst outcome is [CommentResult.Unavailable],
 * never an exception (except coroutine cancellation, which propagates).
 */
class OnDeviceAiBackend(
    private val client: OnDeviceTextClient,
    private val store: AiKeyValueStore,
    private val statusTimeoutMs: Long = 6_000,
    private val generateTimeoutMs: Long = 18_000,
    private val downloadTimeoutMs: Long = 600_000,
    private val retryDelayMs: Long = 1_000,
    private val delayFun: suspend (Long) -> Unit = { delay(it) }
) {

    data class Check(val status: OnDeviceStatus, val reason: String)

    sealed interface CommentResult {
        data class Generated(val text: String) : CommentResult
        data class Unavailable(val reason: String) : CommentResult
    }

    @Volatile
    private var memoryStatus: OnDeviceStatus? = null

    /** The most recent failure's diagnostics detail (Settings shows it), or null. */
    val lastErrorDetail: String? get() = store.get(KEY_LAST_ERROR)

    private fun recordError(detail: String) {
        store.put(KEY_LAST_ERROR, detail.take(MAX_ERROR_DETAIL))
    }

    private fun reasonFor(status: OnDeviceStatus): String = when (status) {
        OnDeviceStatus.AVAILABLE -> "端末AIが使えます"
        OnDeviceStatus.NEEDS_DOWNLOAD -> "モデルが未準備です"
        OnDeviceStatus.UNAVAILABLE -> "この端末では端末AIが使えません"
        OnDeviceStatus.CHECK_FAILED -> "状態を確認できませんでした"
    }

    private fun cacheStatus(status: OnDeviceStatus) {
        // Only settled states are cached, in memory and in the store
        // alike (the guide: 確定状態のみキャッシュ). CHECK_FAILED is
        // never held — the next call re-checks, and the probe may
        // still save the day.
        if (status != OnDeviceStatus.CHECK_FAILED) {
            memoryStatus = status
            store.put(KEY_STATE, status.name)
        }
    }

    private fun cachedStatus(): OnDeviceStatus? =
        memoryStatus ?: store.get(KEY_STATE)?.let { name ->
            runCatching { OnDeviceStatus.valueOf(name) }.getOrNull()
        }?.also { memoryStatus = it }

    /**
     * The current status, from cache when settled. [force] bypasses
     * the cache (after a download, or an explicit re-check).
     */
    suspend fun status(force: Boolean = false): Check {
        if (!force) cachedStatus()?.let { return Check(it, reasonFor(it)) }
        val result = try {
            withTimeoutOrNull(statusTimeoutMs) { client.checkStatus() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            recordError(aiErrorDetail(e))
            return Check(OnDeviceStatus.CHECK_FAILED, reasonFor(OnDeviceStatus.CHECK_FAILED))
        }
        if (result == null) {
            recordError("状態の確認が時間切れになりました")
            return Check(OnDeviceStatus.CHECK_FAILED, reasonFor(OnDeviceStatus.CHECK_FAILED))
        }
        cacheStatus(result)
        return Check(result, reasonFor(result))
    }

    /**
     * The settled status, if one is already known (memory or
     * prefs) — no client contact, no waiting. The Detail screen
     * uses it to decide whether an AI card is worth showing in its
     * 生成中 state at all: a device already settled as UNAVAILABLE
     * or NEEDS_DOWNLOAD never flashes a card that can only vanish.
     */
    fun knownStatus(): OnDeviceStatus? = cachedStatus()

    /** A generated sentence already cached for these facts, if any (no client contact). */
    fun cachedComment(facts: DayFacts): String? =
        store.get(KEY_COMMENT_PREFIX + facts.cacheKey())?.takeUnless { contradictsFeel(it, facts, wholeDay = true) }

    /** A generated explanation already cached for these facts, if any (no client contact). */
    fun cachedExplanation(facts: DayDetailFacts): String? =
        store.get(KEY_EXPLAIN_PREFIX + facts.cacheKey())?.takeUnless { contradictsFeel(it, facts.base, wholeDay = false) }

    /**
     * Home's one line. Generates at most once per facts (the result
     * is cached), never downloads, and falls back to
     * [CommentResult.Unavailable] on every failure — the caller then
     * simply shows no line.
     */
    suspend fun generateComment(facts: DayFacts): CommentResult {
        cachedComment(facts)?.let { return CommentResult.Generated(it) }
        return generateViaStatus(KEY_COMMENT_PREFIX + facts.cacheKey(), HitokotoPrompt.build(facts)) { raw ->
            HitokotoValidator.clean(raw, facts)
        }
    }

    /**
     * The Detail screen's 「端末AIの解説」 (v0.1.52): the same
     * contract as [generateComment], over the wider facts — at
     * most one generation per facts, cached under the facts' hash,
     * never a download, and every failure lands as Unavailable,
     * which the caller reads as "no card today".
     */
    suspend fun generateExplanation(facts: DayDetailFacts): CommentResult {
        cachedExplanation(facts)?.let { return CommentResult.Generated(it) }
        return generateViaStatus(KEY_EXPLAIN_PREFIX + facts.cacheKey(), ExplainPrompt.build(facts)) { raw ->
            ExplainValidator.clean(raw, facts)
        }
    }

    /**
     * The shared generation flow behind both AI surfaces: check
     * the status, generate under it (with the retry policy), and
     * cache the cleaned text under [cacheKey]. A CHECK_FAILED
     * status is probed with a direct generation — the guide's
     * rescue for devices whose check API fails while generation
     * works — and a successful probe settles the status as
     * AVAILABLE.
     */
    private suspend fun generateViaStatus(
        cacheKey: String,
        prompt: String,
        clean: (String) -> String?
    ): CommentResult {
        val check = status()
        return when (check.status) {
            OnDeviceStatus.AVAILABLE -> generateWithRetry(prompt, clean)?.let { text ->
                store.put(cacheKey, text)
                CommentResult.Generated(text)
            } ?: CommentResult.Unavailable("生成できませんでした")

            OnDeviceStatus.NEEDS_DOWNLOAD, OnDeviceStatus.UNAVAILABLE ->
                CommentResult.Unavailable(check.reason)

            OnDeviceStatus.CHECK_FAILED -> {
                val text = generateWithRetry(prompt, clean)
                if (text != null) {
                    cacheStatus(OnDeviceStatus.AVAILABLE)
                    store.put(cacheKey, text)
                    CommentResult.Generated(text)
                } else {
                    CommentResult.Unavailable(reasonFor(OnDeviceStatus.CHECK_FAILED))
                }
            }
        }
    }

    /**
     * Generates with the guide's retry policy: a failure (exception,
     * timeout, or a sentence the [clean] step refuses) is retried
     * once after [retryDelayMs] — AICore's first-call failures are
     * usually its one-time initialization. Returns the cleaned text
     * or null; every failure's detail is recorded.
     */
    private suspend fun generateWithRetry(
        prompt: String,
        clean: (String) -> String?
    ): String? {
        var attempt = 0
        while (true) {
            var timedOut = false
            val raw = try {
                val generated = withTimeoutOrNull(generateTimeoutMs) { client.generate(prompt) }
                if (generated == null) timedOut = true
                generated
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recordError(aiErrorDetail(e))
                null
            }
            if (raw == null) {
                if (timedOut) recordError("生成が時間切れになりました")
            } else {
                clean(raw)?.let { return it }
                recordError("生成文が検証で弾かれました: ${raw.take(80)}")
            }
            if (attempt >= 1) return null
            attempt++
            delayFun(retryDelayMs)
        }
    }

    /**
     * 「モデルを準備」 (Settings only): downloads the model,
     * forwarding events, then re-checks and caches the fresh
     * status. Returns true when the model ended up downloaded.
     */
    suspend fun prepareModel(onEvent: (DownloadEvent) -> Unit): Boolean {
        var completed = false
        val finished = withTimeoutOrNull(downloadTimeoutMs) {
            client.download { event ->
                if (event is DownloadEvent.Completed) completed = true
                if (event is DownloadEvent.Failed) recordError(event.detail)
                onEvent(event)
            }
            true
        }
        if (finished == null) {
            recordError("モデルのダウンロードが時間切れになりました")
            onEvent(DownloadEvent.Failed("時間切れになりました"))
            return false
        }
        if (completed) {
            memoryStatus = null
            store.put(KEY_STATE, null)
            status(force = true)
        }
        return completed
    }

    /**
     * 「生成を試す」 (Settings): one real generation on a fixed
     * sample prompt, probe-style (no status gate — the point is to
     * exercise generation itself). Returns the sentence, or throws
     * [AiException] carrying the recorded detail.
     */
    suspend fun verifyGeneration(): String {
        val sampleFacts = DayFacts(
            dayWord = "今日", baseWord = "昨日", diffWord = "ほぼ同じ",
            weatherWord = "晴れ", feelMinC = 18, feelMaxC = 24,
            rain = "なし", pressureWord = "安定", uvWord = "ふつう"
        )
        val text = generateWithRetry(HitokotoPrompt.build(sampleFacts)) { raw ->
            HitokotoValidator.clean(raw, sampleFacts)
        }
        if (text != null) {
            cacheStatus(OnDeviceStatus.AVAILABLE)
            return text
        }
        throw AiException(lastErrorDetail ?: "生成できませんでした")
    }

    companion object {
        const val MAX_ERROR_DETAIL = 300
        private const val KEY_STATE = "ai_state"
        private const val KEY_LAST_ERROR = "ai_last_error"
        private const val KEY_COMMENT_PREFIX = "ai_comment_"
        private const val KEY_EXPLAIN_PREFIX = "ai_explain_"
    }
}
