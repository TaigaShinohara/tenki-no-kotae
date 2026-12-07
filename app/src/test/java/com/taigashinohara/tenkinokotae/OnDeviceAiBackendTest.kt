package com.taigashinohara.tenkinokotae

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The 端末AI state machine (v0.1.51), driven by a fake client:
 * status branching, the checkFailed probe, the single retry,
 * the fallbacks, the caches, and the settings-only download.
 * No Android, no ML Kit — the backend's seams (client, store,
 * delay) are all substituted.
 */
class OnDeviceAiBackendTest {

    private class MapStore : AiKeyValueStore {
        val map = mutableMapOf<String, String>()
        override fun get(key: String): String? = map[key]
        override fun put(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    private class FakeClient : OnDeviceTextClient {
        var checkCalls = 0
        var generateCalls = 0
        var downloadCalls = 0
        var onCheck: () -> OnDeviceStatus = { OnDeviceStatus.AVAILABLE }
        var onGenerate: (String) -> String = { "冷たい空気が気持ちいい一日です" }
        var onDownload: ((DownloadEvent) -> Unit) -> Unit = { emit ->
            emit(DownloadEvent.Started(1_000))
            emit(DownloadEvent.Progress(1_000, 1_000))
            emit(DownloadEvent.Completed)
        }

        override suspend fun checkStatus(): OnDeviceStatus {
            checkCalls++
            return onCheck()
        }

        override suspend fun download(onEvent: (DownloadEvent) -> Unit) {
            downloadCalls++
            onDownload(onEvent)
        }

        override suspend fun generate(prompt: String): String {
            generateCalls++
            return onGenerate(prompt)
        }
    }

    private val facts = DayFacts(
        dayWord = "今日", baseWord = "昨日", diffWord = "ぐっと寒い",
        weatherWord = "晴れ", feelMinC = 8, feelMaxC = 15,
        rain = "なし", pressureWord = "低め", uvWord = "ふつう"
    )

    private fun backend(
        client: FakeClient,
        store: MapStore = MapStore(),
        generateTimeoutMs: Long = 18_000
    ): OnDeviceAiBackend = OnDeviceAiBackend(
        client, store,
        statusTimeoutMs = 1_000,
        generateTimeoutMs = generateTimeoutMs,
        retryDelayMs = 1_000,
        delayFun = { /* recorded by tests that care; never actually waits */ }
    )

    @Test
    fun status_available_isCached() = runBlocking {
        val client = FakeClient()
        val be = backend(client)
        assertEquals(OnDeviceStatus.AVAILABLE, be.status().status)
        assertEquals(OnDeviceStatus.AVAILABLE, be.status().status)
        assertEquals("the settled status is checked once", 1, client.checkCalls)
    }

    @Test
    fun generate_available_generatesAndCaches() = runBlocking {
        val client = FakeClient()
        val be = backend(client)
        val first = be.generateComment(facts)
        assertTrue(first is OnDeviceAiBackend.CommentResult.Generated)
        assertEquals("冷たい空気が気持ちいい一日です", (first as OnDeviceAiBackend.CommentResult.Generated).text)
        val second = be.generateComment(facts)
        assertTrue(second is OnDeviceAiBackend.CommentResult.Generated)
        assertEquals("the same facts are generated once", 1, client.generateCalls)
    }

    @Test
    fun generate_needsDownload_neverGeneratesOrDownloads() = runBlocking {
        val client = FakeClient().apply { onCheck = { OnDeviceStatus.NEEDS_DOWNLOAD } }
        val be = backend(client)
        val result = be.generateComment(facts)
        assertTrue(result is OnDeviceAiBackend.CommentResult.Unavailable)
        assertEquals(0, client.generateCalls)
        assertEquals("the normal flow never downloads on its own", 0, client.downloadCalls)
    }

    @Test
    fun generate_unavailable_neverGenerates() = runBlocking {
        val client = FakeClient().apply { onCheck = { OnDeviceStatus.UNAVAILABLE } }
        val be = backend(client)
        assertTrue(be.generateComment(facts) is OnDeviceAiBackend.CommentResult.Unavailable)
        assertEquals(0, client.generateCalls)
    }

    @Test
    fun checkFailed_probeSuccess_promotesToAvailable() = runBlocking {
        val client = FakeClient().apply {
            onCheck = { throw AiException("GenAiException code=1: check failed") }
        }
        val store = MapStore()
        val be = backend(client, store)
        val result = be.generateComment(facts)
        assertTrue("the probe saves the day", result is OnDeviceAiBackend.CommentResult.Generated)
        assertEquals(1, client.generateCalls)
        assertEquals(
            "a successful probe settles the status as available",
            OnDeviceStatus.AVAILABLE, be.status().status
        )
        assertEquals(1, client.checkCalls)
    }

    @Test
    fun checkFailed_probeFailure_isUnavailable() = runBlocking {
        val client = FakeClient().apply {
            onCheck = { throw AiException("check failed") }
            onGenerate = { throw AiException("GenAiException code=2: not ready") }
        }
        val be = backend(client)
        val result = be.generateComment(facts)
        assertTrue(result is OnDeviceAiBackend.CommentResult.Unavailable)
        assertEquals("one probe + one retry", 2, client.generateCalls)
        assertNotNull(be.lastErrorDetail)
    }

    @Test
    fun generate_firstFailure_retriesOnceAndSucceeds() = runBlocking {
        val client = FakeClient()
        var calls = 0
        client.onGenerate = {
            calls++
            if (calls == 1) throw AiException("GenAiException code=3: AICore initializing")
            "冷たい空気が気持ちいい一日です"
        }
        val be = backend(client)
        val result = be.generateComment(facts)
        assertTrue(result is OnDeviceAiBackend.CommentResult.Generated)
        assertEquals(2, client.generateCalls)
    }

    @Test
    fun generate_alwaysFails_unavailableAndDetailRecorded() = runBlocking {
        val client = FakeClient().apply {
            onGenerate = { throw AiException("GenAiException code=601: inference failed") }
        }
        val be = backend(client)
        val result = be.generateComment(facts)
        assertTrue(result is OnDeviceAiBackend.CommentResult.Unavailable)
        assertEquals(2, client.generateCalls)
        val detail = be.lastErrorDetail
        assertNotNull(detail)
        assertTrue(detail!!.contains("601"))
        assertTrue("detail is capped", detail.length <= OnDeviceAiBackend.MAX_ERROR_DETAIL)
    }

    @Test
    fun generate_invalidSentence_retriedThenUnavailable() = runBlocking {
        val client = FakeClient().apply {
            onGenerate = { "頭痛がしやすいので薬を飲んでください" }
        }
        val be = backend(client)
        val result = be.generateComment(facts)
        assertTrue("a refused sentence is never shown", result is OnDeviceAiBackend.CommentResult.Unavailable)
        assertEquals(2, client.generateCalls)
    }

    @Test
    fun generate_timeout_isUnavailable() = runBlocking {
        val client = FakeClient()
        client.onGenerate = { "到達しない" }
        val slow = object : OnDeviceTextClient by client {
            override suspend fun generate(prompt: String): String {
                delay(60_000)
                return "遅すぎる文"
            }
        }
        val be = OnDeviceAiBackend(
            slow, MapStore(),
            statusTimeoutMs = 1_000, generateTimeoutMs = 50, delayFun = {}
        )
        val result = be.generateComment(facts)
        assertTrue(result is OnDeviceAiBackend.CommentResult.Unavailable)
    }

    @Test
    fun status_checkTimeout_isCheckFailed() = runBlocking {
        val slow = object : OnDeviceTextClient by FakeClient() {
            override suspend fun checkStatus(): OnDeviceStatus {
                delay(60_000)
                return OnDeviceStatus.AVAILABLE
            }
        }
        val be = OnDeviceAiBackend(
            slow, MapStore(),
            statusTimeoutMs = 50, generateTimeoutMs = 1_000, delayFun = {}
        )
        assertEquals(OnDeviceStatus.CHECK_FAILED, be.status().status)
    }

    @Test
    fun prepareModel_downloadsAndRechecks() = runBlocking {
        val client = FakeClient().apply { onCheck = { OnDeviceStatus.NEEDS_DOWNLOAD } }
        val be = backend(client)
        assertEquals(OnDeviceStatus.NEEDS_DOWNLOAD, be.status().status)
        client.onCheck = { OnDeviceStatus.AVAILABLE }
        val events = mutableListOf<DownloadEvent>()
        val ok = be.prepareModel { events.add(it) }
        assertTrue(ok)
        assertEquals(1, client.downloadCalls)
        assertTrue(events.last() is DownloadEvent.Completed)
        assertEquals(
            "the fresh status is cached after the download",
            OnDeviceStatus.AVAILABLE, be.status().status
        )
    }

    @Test
    fun prepareModel_failedDownload_returnsFalse() = runBlocking {
        val client = FakeClient().apply {
            onDownload = { emit -> emit(DownloadEvent.Failed("GenAiException code=5: no network")) }
        }
        val be = backend(client)
        assertFalse(be.prepareModel { })
        assertNotNull(be.lastErrorDetail)
    }

    // ---------- 詳しい解説 (v0.1.52): the same machine, wider facts ----------

    private val detailFacts = DayDetailFacts(
        base = facts,
        clothingWord = "長袖シャツ ＋ 薄手カーディガン（長袖＋羽織りで）",
        umbrellaWord = null,
        sunscreenWord = null,
        rainTimeline = "雨の時間帯はない（雨の予報はない）",
        feelTimeline = "朝は約9℃、昼は約14℃、夜は約10℃の体感",
        pressureDetail = "状態は「安定」。6時間で大きな変化はない",
        diffDetail = null
    )

    /** A valid explanation for [detailFacts]: long enough, no digits, no forbidden words. */
    private val validExplanation =
        "朝の空気はひんやりしていても、日が昇るにつれて体感は穏やかに持ち上がります。" +
            "昼間は日差しが届いて、朝の服装のままでも寒さは和らぎます。" +
            "夕方からは空気が少しずつゆるむので、帰り道は朝ほど身構えなくて大丈夫です。" +
            "気圧は落ち着いた動きで、体調への負担は小さめかもしれません。"

    @Test
    fun generateExplanation_available_generatesAndCaches() = runBlocking {
        val client = FakeClient().apply { onGenerate = { validExplanation } }
        val be = backend(client)
        val first = be.generateExplanation(detailFacts)
        assertTrue(first is OnDeviceAiBackend.CommentResult.Generated)
        assertEquals(validExplanation, (first as OnDeviceAiBackend.CommentResult.Generated).text)
        assertEquals(validExplanation, be.cachedExplanation(detailFacts))
        val second = be.generateExplanation(detailFacts)
        assertTrue(second is OnDeviceAiBackend.CommentResult.Generated)
        assertEquals("the same facts are explained once", 1, client.generateCalls)
    }

    @Test
    fun generateExplanation_needsDownload_neverGenerates() = runBlocking {
        val client = FakeClient().apply {
            onCheck = { OnDeviceStatus.NEEDS_DOWNLOAD }
            onGenerate = { validExplanation }
        }
        val be = backend(client)
        assertTrue(be.generateExplanation(detailFacts) is OnDeviceAiBackend.CommentResult.Unavailable)
        assertEquals(0, client.generateCalls)
        assertEquals(0, client.downloadCalls)
    }

    @Test
    fun generateExplanation_invalidText_retriedThenUnavailable() = runBlocking {
        val client = FakeClient().apply {
            onGenerate = { "頭痛がしやすいので薬を飲んでください。" + "あ".repeat(100) }
        }
        val be = backend(client)
        val result = be.generateExplanation(detailFacts)
        assertTrue("a refused explanation is never shown", result is OnDeviceAiBackend.CommentResult.Unavailable)
        assertEquals(2, client.generateCalls)
        assertEquals(null, be.cachedExplanation(detailFacts))
    }

    @Test
    fun generateExplanation_cacheHit_needsNoClient() = runBlocking {
        val store = MapStore()
        val writer = FakeClient().apply { onGenerate = { validExplanation } }
        backend(writer, store).generateExplanation(detailFacts)
        val deadClient = FakeClient().apply {
            onCheck = { throw AiException("must not be called") }
            onGenerate = { throw AiException("must not be called") }
        }
        val be = backend(deadClient, store)
        val result = be.generateExplanation(detailFacts)
        assertTrue(result is OnDeviceAiBackend.CommentResult.Generated)
        assertEquals(0, deadClient.checkCalls)
        assertEquals(0, deadClient.generateCalls)
    }

    @Test
    fun verifyGeneration_returnsSentence() = runBlocking {
        val client = FakeClient()
        val be = backend(client)
        assertEquals("冷たい空気が気持ちいい一日です", be.verifyGeneration())
    }

    @Test
    fun verifyGeneration_failure_throwsWithDetail() = runBlocking {
        val client = FakeClient().apply {
            onGenerate = { throw AiException("GenAiException code=9: busy") }
        }
        val be = backend(client)
        try {
            be.verifyGeneration()
            fail("expected AiException")
        } catch (e: AiException) {
            assertTrue(e.detail.contains("9"))
        }
    }
}
