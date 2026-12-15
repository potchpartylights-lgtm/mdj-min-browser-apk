package com.mdj.minibrowser

import android.content.Context
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mdj.minibrowser.data.local.BookmarkEntity
import com.mdj.minibrowser.data.local.BrowserDatabase
import com.mdj.minibrowser.data.local.HistoryEntity
import com.mdj.minibrowser.data.preferences.BrowserPreferences
import com.mdj.minibrowser.data.repository.BrowserRepository
import com.mdj.minibrowser.domain.LinkContextMenuTarget
import com.mdj.minibrowser.domain.WebPageError
import com.mdj.minibrowser.performance.BrowserPerformanceCoordinator
import com.mdj.minibrowser.performance.Clock
import com.mdj.minibrowser.performance.HttpFetchRequest
import com.mdj.minibrowser.performance.HttpFetchResponse
import com.mdj.minibrowser.performance.HttpTransport
import com.mdj.minibrowser.performance.LocalResourceCache
import com.mdj.minibrowser.performance.NavigationPredictor
import com.mdj.minibrowser.performance.NetworkCondition
import com.mdj.minibrowser.performance.NetworkConditionProvider
import com.mdj.minibrowser.performance.PerformanceMetricsTracker
import com.mdj.minibrowser.performance.PreRenderDecision
import com.mdj.minibrowser.performance.PreRenderHandle
import com.mdj.minibrowser.performance.PreRenderManager
import com.mdj.minibrowser.performance.PreRenderRenderer
import com.mdj.minibrowser.performance.PredictionSource
import com.mdj.minibrowser.ui.BrowserViewModel
import com.mdj.minibrowser.ui.DownloadRequest
import com.mdj.minibrowser.ui.screens.BrowserScreen
import com.mdj.minibrowser.ui.theme.MdjMiniBrowserTheme
import com.mdj.minibrowser.webview.BrowserWebViewPool
import com.mdj.minibrowser.webview.WebViewCallbacks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class PredictivePerformanceTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var database: BrowserDatabase
    private lateinit var preferences: BrowserPreferences
    private lateinit var repository: BrowserRepository
    private val viewModelStores = mutableListOf<ViewModelStore>()

    private class FakeClock(var now: Long = 1_750_000_000_000L) : Clock {
        override fun nowMs(): Long = now
    }

    private class FakeCookieBridge : LocalResourceCache.CookieBridge {
        val cookies = mutableMapOf<String, MutableList<String>>()
        override fun getCookie(url: String): String? = null
        override fun setCookie(url: String, setCookieHeader: String) {
            cookies.getOrPut(url) { mutableListOf() }.add(setCookieHeader)
        }
    }

    private class MutableNetworkProvider(
        var condition: NetworkCondition = NetworkCondition(
            isConnected = true,
            isMetered = false,
            isSlowOrConstrained = false,
            detail = "unmetered_fast"
        )
    ) : NetworkConditionProvider {
        override fun currentCondition(): NetworkCondition = condition
    }

    private class FakePreRenderHandle(
        override val url: String,
        override val isDesktopMode: Boolean
    ) : PreRenderHandle {
        override var isReady: Boolean = false
        override var hasError: Boolean = false
        override var currentTitle: String? = null
        override var progress: Float = 0f
        var destroyed: Boolean = false
        override fun destroy() {
            destroyed = true
        }
    }

    private fun createViewModel(coordinator: BrowserPerformanceCoordinator? = null): BrowserViewModel {
        val store = ViewModelStore()
        viewModelStores += store
        val vm = if (coordinator != null) {
            BrowserViewModel(repository = repository, performanceCoordinator = coordinator)
        } else {
            BrowserViewModel(repository = repository)
        }
        store.put("vm_${viewModelStores.size}", vm)
        return vm
    }

    private fun cleanCacheDir() {
        File(context.cacheDir, "mdj_http_cache").deleteRecursively()
    }

    private fun noOpCallbacks(
        onPageStartedHook: (tabId: String, url: String) -> Unit = { _, _ -> },
        onPageFinishedHook: (tabId: String, url: String, title: String?) -> Unit = { _, _, _ -> },
        onErrorHook: (tabId: String, error: WebPageError) -> Unit = { _, _ -> }
    ): WebViewCallbacks = object : WebViewCallbacks {
        override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
            onPageStartedHook(tabId, url)
        }
        override fun onProgressChanged(tabId: String, progress: Float) {}
        override fun onTitleReceived(tabId: String, title: String) {}
        override fun onPageFinished(
            tabId: String,
            url: String,
            title: String?,
            canGoBack: Boolean,
            canGoForward: Boolean
        ) {
            onPageFinishedHook(tabId, url, title)
        }
        override fun onPageError(tabId: String, error: WebPageError) {
            onErrorHook(tabId, error)
        }
        override fun onDownloadRequested(request: DownloadRequest) {}
        override fun onShowFileChooser(
            filePathCallback: ValueCallback<Array<Uri>>,
            acceptTypes: Array<String>,
            allowMultiple: Boolean
        ): Boolean = false
        override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
        override fun onBlockedScheme(message: String) {}
        override fun onAdBlocked(tabId: String, blockedUrl: String) {}
        override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
        override fun onLoginFormDetected(
            tabId: String,
            pageUrl: String,
            hasUsernameField: Boolean,
            hasPasswordField: Boolean
        ) {}
        override fun onCredentialsSubmitted(
            tabId: String,
            pageUrl: String,
            username: String,
            password: String
        ) {}
    }

    private fun makeWebRequest(
        url: String,
        isMainFrame: Boolean = true,
        method: String = "GET",
        headers: Map<String, String> = emptyMap()
    ): WebResourceRequest = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame(): Boolean = isMainFrame
        override fun isRedirect(): Boolean = false
        override fun hasGesture(): Boolean = false
        override fun getMethod(): String = method
        override fun getRequestHeaders(): MutableMap<String, String> = headers.toMutableMap()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        cleanCacheDir()
        database = Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        preferences = BrowserPreferences(context)
        runBlocking {
            preferences.setPreRenderEnabled(true)
            preferences.setLocalCacheEnabled(true)
            preferences.setInstrumentationEnabled(true)
            preferences.clearPasswordHash()
            preferences.setHistoryLockEnabled(true)
        }
        repository = BrowserRepository(database, preferences)
        com.mdj.minibrowser.download.MdjDownloadCoordinator.resetInstanceForTesting()
    }

    @After
    fun tearDown() {
        com.mdj.minibrowser.download.MdjDownloadCoordinator.resetInstanceForTesting()
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
        runBlocking { delay(40) }
        database.close()
        cleanCacheDir()
        Dispatchers.resetMain()
    }

    @Test
    fun `predictor enforces confidence threshold, ambiguity guard, vault lock, and network or opt-out policies`() {
        val now = 1_750_000_000_000L
        val bookmarks = listOf(
            BookmarkEntity(id = 1L, title = "GitHub", url = "https://github.com", createdAt = now - 60_000L),
            BookmarkEntity(id = 2L, title = "Private Vault", url = "https://secretbank.com", createdAt = now, isProtected = true)
        )
        val history = listOf(
            HistoryEntity(id = 10L, title = "Kotlin Docs", url = "https://kotlinlang.org/docs/home.html", visitedAt = now - 10_000L),
            HistoryEntity(id = 11L, title = "Kotlin Coroutines", url = "https://kotlinlang.org/docs/coroutines-overview.html", visitedAt = now - 20_000L)
        )

        // BookmarkEntity strictly holds URL + title + metadata — no cached HTML/body fields
        val bookmarkFieldNames = BookmarkEntity::class.java.declaredFields.map { it.name }.toSet()
        assertFalse(bookmarkFieldNames.any { it.contains("html", ignoreCase = true) || it.contains("body", ignoreCase = true) || it.contains("content", ignoreCase = true) })

        // High-confidence prefix matches bookmark cleanly
        val githubDecision = NavigationPredictor.evaluateAddressInput(
            rawQuery = "gith",
            bookmarks = bookmarks,
            history = history,
            isSecurityConfigured = true,
            isVaultUnlocked = false,
            preRenderEnabled = true,
            networkCondition = NetworkCondition(isConnected = true, isMetered = false, isSlowOrConstrained = false)
        )
        assertTrue(githubDecision is PreRenderDecision.Allow)
        val githubPred = (githubDecision as PreRenderDecision.Allow).prediction
        assertEquals("https://github.com", githubPred.url)
        assertEquals(PredictionSource.ADDRESS_INPUT_BOOKMARK, githubPred.source)
        assertTrue(githubPred.confidence >= NavigationPredictor.DEFAULT_CONFIDENCE_THRESHOLD)

        // Protected bookmark & history are masked when vault is locked, exposed when unlocked
        val lockedDecision = NavigationPredictor.evaluateAddressInput(
            rawQuery = "secretb",
            bookmarks = bookmarks,
            history = history,
            isSecurityConfigured = true,
            isVaultUnlocked = false,
            preRenderEnabled = true,
            networkCondition = NetworkCondition()
        )
        assertTrue(lockedDecision is PreRenderDecision.Skip)

        val lockedHistoryDecision = NavigationPredictor.evaluateAddressInput(
            rawQuery = "kotlinl",
            bookmarks = bookmarks,
            history = history,
            isSecurityConfigured = true,
            isVaultUnlocked = false,
            preRenderEnabled = true,
            networkCondition = NetworkCondition()
        )
        assertTrue(lockedHistoryDecision is PreRenderDecision.Skip)

        val unlockedHistoryDecision = NavigationPredictor.evaluateAddressInput(
            rawQuery = "kotlinl",
            bookmarks = bookmarks,
            history = history,
            isSecurityConfigured = true,
            isVaultUnlocked = true,
            preRenderEnabled = true,
            networkCondition = NetworkCondition()
        )
        assertTrue(unlockedHistoryDecision is PreRenderDecision.Allow)
        assertEquals("https://kotlinlang.org/docs/home.html", (unlockedHistoryDecision as PreRenderDecision.Allow).prediction.url)
        assertEquals(PredictionSource.ADDRESS_INPUT_HISTORY, unlockedHistoryDecision.prediction.source)

        // Ambiguous short prefix across competing bookmarks is penalized below threshold
        val ambiguousBookmarks = listOf(
            BookmarkEntity(id = 20L, title = "Alpha One", url = "https://al-one.example.com", createdAt = now),
            BookmarkEntity(id = 21L, title = "Alpha Two", url = "https://al-two.example.com", createdAt = now)
        )
        val ambiguousDecision = NavigationPredictor.evaluateAddressInput(
            rawQuery = "al",
            bookmarks = ambiguousBookmarks,
            history = emptyList(),
            isSecurityConfigured = false,
            isVaultUnlocked = true,
            preRenderEnabled = true,
            networkCondition = NetworkCondition()
        )
        assertTrue(ambiguousDecision is PreRenderDecision.Skip)

        // Single char & natural search query return skip
        assertNull(
            NavigationPredictor.predictBestCandidate(
                rawQuery = "g",
                bookmarks = bookmarks,
                history = history,
                isSecurityConfigured = false,
                isVaultUnlocked = true
            )
        )
        assertNull(
            NavigationPredictor.predictBestCandidate(
                rawQuery = "best espresso machines 2026",
                bookmarks = bookmarks,
                history = history,
                isSecurityConfigured = false,
                isVaultUnlocked = true
            )
        )

        // Policy enforcement on bookmark hover/focus and address input
        val optOut = NavigationPredictor.evaluateBookmarkHoverOrFocus(
            url = "https://github.com",
            title = "GitHub",
            isLocked = false,
            preRenderEnabled = false,
            networkCondition = NetworkCondition()
        )
        assertEquals(PreRenderDecision.Skip("do_not_prerender_setting"), optOut)

        val metered = NavigationPredictor.evaluateBookmarkHoverOrFocus(
            url = "https://github.com",
            title = "GitHub",
            isLocked = false,
            preRenderEnabled = true,
            networkCondition = NetworkCondition(isConnected = true, isMetered = true, isSlowOrConstrained = false)
        )
        assertEquals(PreRenderDecision.Skip("metered_network"), metered)

        val slow = NavigationPredictor.evaluateAddressInput(
            rawQuery = "github",
            bookmarks = bookmarks,
            history = history,
            isSecurityConfigured = false,
            isVaultUnlocked = true,
            preRenderEnabled = true,
            networkCondition = NetworkCondition(isConnected = true, isMetered = false, isSlowOrConstrained = true)
        )
        assertEquals(PreRenderDecision.Skip("slow_network"), slow)

        val offline = NavigationPredictor.evaluateBookmarkHoverOrFocus(
            url = "https://github.com",
            title = "GitHub",
            isLocked = false,
            preRenderEnabled = true,
            networkCondition = NetworkCondition(isConnected = false)
        )
        assertEquals(PreRenderDecision.Skip("offline"), offline)
    }

    @Test
    fun `local cache serves fresh entries, revalidates 304 and 200 when stale, bypasses cookies or no-store, and evicts LRU`() {
        val clock = FakeClock(1_750_000_000_000L)
        val metrics = PerformanceMetricsTracker(initialEnabled = true)
        val cookies = FakeCookieBridge()
        val transportCalls = mutableListOf<HttpFetchRequest>()
        var nextHandler: (HttpFetchRequest) -> HttpFetchResponse? = { null }

        val cache = LocalResourceCache(
            context = context,
            metricsTracker = metrics,
            maxSizeBytes = 120L,
            maxSingleEntryBytes = 80L,
            httpTransport = HttpTransport { req ->
                transportCalls.add(req)
                nextHandler(req)
            },
            clock = clock,
            cookieBridge = cookies
        )

        // 1. Fresh hit: first load misses & caches; repeat load inside max-age=60 skips transport
        val htmlUrl = "https://example.com/page.html"
        nextHandler = {
            HttpFetchResponse(
                statusCode = HttpURLConnection.HTTP_OK,
                headers = mapOf(
                    "Content-Type" to "text/html; charset=UTF-8",
                    "Cache-Control" to "max-age=60",
                    "ETag" to "\"v1\"",
                    "Last-Modified" to "Wed, 01 Jan 2025 00:00:00 GMT"
                ),
                body = "<html>v1</html>".toByteArray()
            )
        }
        val firstResp = cache.interceptRequest(htmlUrl, "GET", emptyMap(), isMainFrame = true)
        assertNotNull(firstResp)
        assertEquals("<html>v1</html>", firstResp!!.data.readBytes().decodeToString())
        assertEquals(1, transportCalls.size)
        assertEquals(1L, metrics.metrics.value.cacheMisses)

        clock.now += 10_000L // Still within 60s max-age
        val freshResp = cache.interceptRequest(htmlUrl, "GET", emptyMap(), isMainFrame = true)
        assertNotNull(freshResp)
        assertEquals("<html>v1</html>", freshResp!!.data.readBytes().decodeToString())
        assertEquals(1, transportCalls.size) // Transport NOT called!
        assertEquals(1L, metrics.metrics.value.cacheHitsFresh)
        assertTrue(metrics.metrics.value.estimatedTimeSavedMs > 0L)

        // 2. Stale -> 304 Not Modified reuses cached body & updates expiry
        clock.now += 70_000L // Past max-age=60
        nextHandler = { req ->
            assertEquals("\"v1\"", req.headers["If-None-Match"])
            assertEquals("Wed, 01 Jan 2025 00:00:00 GMT", req.headers["If-Modified-Since"])
            HttpFetchResponse(
                statusCode = HttpURLConnection.HTTP_NOT_MODIFIED,
                reasonPhrase = "Not Modified",
                headers = mapOf("Cache-Control" to "max-age=120", "ETag" to "\"v1\"")
            )
        }
        val revalidated304 = cache.interceptRequest(htmlUrl, "GET", emptyMap(), isMainFrame = true)
        assertNotNull(revalidated304)
        assertEquals("<html>v1</html>", revalidated304!!.data.readBytes().decodeToString())
        assertEquals(2, transportCalls.size)
        assertEquals(1L, metrics.metrics.value.cacheRevalidated304)

        // Still fresh after 304 extended max-age=120
        clock.now += 30_000L
        val freshAfter304 = cache.interceptRequest(htmlUrl, "GET", emptyMap(), isMainFrame = true)
        assertNotNull(freshAfter304)
        assertEquals(2, transportCalls.size)
        assertEquals(2L, metrics.metrics.value.cacheHitsFresh)

        // 3. Stale -> 200 OK replaces cached body
        clock.now += 200_000L
        nextHandler = {
            HttpFetchResponse(
                statusCode = HttpURLConnection.HTTP_OK,
                headers = mapOf(
                    "Content-Type" to "text/html; charset=UTF-8",
                    "Cache-Control" to "max-age=60",
                    "ETag" to "\"v2\""
                ),
                body = "<html>v2</html>".toByteArray()
            )
        }
        val revalidated200 = cache.interceptRequest(htmlUrl, "GET", emptyMap(), isMainFrame = true)
        assertNotNull(revalidated200)
        assertEquals("<html>v2</html>", revalidated200!!.data.readBytes().decodeToString())
        assertEquals(1L, metrics.metrics.value.cacheRevalidated200)
        assertEquals("\"v2\"", cache.getRecordForUrl(htmlUrl)?.eTag)

        // 4. Non-cacheable policies: no-store, Set-Cookie, 3xx redirect, Range
        val noStoreUrl = "https://example.com/secret.html"
        nextHandler = {
            HttpFetchResponse(
                statusCode = 200,
                headers = mapOf("Cache-Control" to "no-store", "Content-Type" to "text/html"),
                body = "private".toByteArray()
            )
        }
        assertNotNull(cache.interceptRequest(noStoreUrl, "GET", emptyMap(), isMainFrame = true))
        assertNull(cache.getRecordForUrl(noStoreUrl))

        val setCookieUrl = "https://example.com/login"
        nextHandler = {
            HttpFetchResponse(
                statusCode = 200,
                headers = mapOf("Content-Type" to "text/html"),
                body = "logged-in".toByteArray(),
                setCookies = listOf("sid=abc; HttpOnly")
            )
        }
        assertNotNull(cache.interceptRequest(setCookieUrl, "GET", emptyMap(), isMainFrame = true))
        assertNull(cache.getRecordForUrl(setCookieUrl))
        assertEquals(listOf("sid=abc; HttpOnly"), cookies.cookies[setCookieUrl])

        val redirectUrl = "https://example.com/redir"
        nextHandler = {
            HttpFetchResponse(
                statusCode = 302,
                reasonPhrase = "Found",
                headers = mapOf("Location" to "https://example.com/target")
            )
        }
        assertNull(cache.interceptRequest(redirectUrl, "GET", emptyMap(), isMainFrame = true))
        assertNull(cache.getRecordForUrl(redirectUrl))

        assertNull(
            cache.interceptRequest(
                "https://example.com/range.js",
                "GET",
                mapOf("Range" to "bytes=0-10"),
                isMainFrame = false
            )
        )

        // 5. True access-order LRU eviction & disk persistence
        cache.clearAll()
        assertEquals(0, cache.getEntryCount())
        assertEquals(0L, cache.getCurrentFootprintBytes())

        val cssA = "https://cdn.example.com/a.css"
        val cssB = "https://cdn.example.com/b.css"
        val cssC = "https://cdn.example.com/c.css"
        nextHandler = { req ->
            val payload = ByteArray(50) { req.url.last().code.toByte() }
            HttpFetchResponse(
                statusCode = 200,
                headers = mapOf("Content-Type" to "text/css", "Cache-Control" to "max-age=600"),
                body = payload
            )
        }
        cache.interceptRequest(cssA, "GET", emptyMap(), isMainFrame = false)
        clock.now += 10L
        cache.interceptRequest(cssB, "GET", emptyMap(), isMainFrame = false)
        clock.now += 10L
        // Touch A again -> A becomes MRU, B becomes eldest (LRU)
        cache.interceptRequest(cssA, "GET", emptyMap(), isMainFrame = false)
        clock.now += 10L
        // Insert C (50B): total 50 + 50 + 50 = 150 > 120 cap -> B must be evicted while A & C remain!
        cache.interceptRequest(cssC, "GET", emptyMap(), isMainFrame = false)

        assertNotNull(cache.getRecordForUrl(cssA))
        assertNull(cache.getRecordForUrl(cssB))
        assertNotNull(cache.getRecordForUrl(cssC))
        assertEquals(100L, cache.getCurrentFootprintBytes())

        // Reload index from disk in fresh instance
        val reloaded = LocalResourceCache(
            context = context,
            metricsTracker = PerformanceMetricsTracker(),
            maxSizeBytes = 120L,
            httpTransport = HttpTransport { null },
            cookieBridge = cookies
        )
        assertEquals(2, reloaded.getEntryCount())
        assertNotNull(reloaded.getRecordForUrl(cssA))
        assertNotNull(reloaded.getRecordForUrl(cssC))

        reloaded.clearAll()
        assertEquals(0, reloaded.getEntryCount())
        assertEquals(0L, reloaded.getCurrentFootprintBytes())
    }

    @Test
    fun `preRenderManager debounces accidental hover, cancels on move-away, and consumes ready handle cleanly`() = runBlocking<Unit> {
        val clock = FakeClock(1_000_000L)
        val metrics = PerformanceMetricsTracker(initialEnabled = true)
        val createdHandles = mutableListOf<FakePreRenderHandle>()
        var readyNotifier: ((String) -> Unit)? = null

        val manager = PreRenderManager(
            metricsTracker = metrics,
            clock = clock,
            debounceDelayMs = 150L,
            mainDispatcher = testDispatcher
        )
        manager.attachRenderer(
            PreRenderRenderer { url, desktop, onReady ->
                readyNotifier = onReady
                FakePreRenderHandle(url, desktop).also { createdHandles += it }
            }
        )

        // 1. Accidental hover (<150ms) canceled before debounce fires -> zero renderer work
        assertTrue(
            manager.schedulePreRender(
                url = "https://github.com",
                isDesktopMode = false,
                source = PredictionSource.BOOKMARK_HOVER_OR_FOCUS,
                preRenderEnabled = true,
                networkCondition = NetworkCondition()
            )
        )
        assertTrue(manager.status.value.isPendingDebounce)
        testDispatcher.scheduler.advanceTimeBy(50L)
        testDispatcher.scheduler.runCurrent()
        manager.cancelIfMatches("https://github.com", "bookmark_hover_exit")
        testDispatcher.scheduler.advanceTimeBy(200L)
        testDispatcher.scheduler.runCurrent()
        assertTrue(createdHandles.isEmpty())
        assertEquals(0L, metrics.metrics.value.preRenderStarted)
        assertFalse(manager.status.value.isPendingDebounce)

        // 2. Sustained hover starts pre-render after 150ms and transitions to ready
        assertTrue(
            manager.schedulePreRender(
                url = "https://github.com",
                isDesktopMode = false,
                source = PredictionSource.BOOKMARK_HOVER_OR_FOCUS,
                preRenderEnabled = true,
                networkCondition = NetworkCondition()
            )
        )
        testDispatcher.scheduler.advanceTimeBy(160L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, createdHandles.size)
        assertEquals(1L, metrics.metrics.value.preRenderStarted)
        val firstHandle = createdHandles.first()
        firstHandle.isReady = true
        readyNotifier?.invoke("https://github.com")
        assertTrue(manager.status.value.isReady)

        // 3. Typing/hovering another target cancels first handle cleanly and starts new handle
        clock.now += 350L
        assertTrue(
            manager.schedulePreRender(
                url = "https://developer.android.com",
                isDesktopMode = false,
                source = PredictionSource.ADDRESS_INPUT_BOOKMARK,
                preRenderEnabled = true,
                networkCondition = NetworkCondition()
            )
        )
        assertTrue(firstHandle.destroyed)
        assertEquals(1L, metrics.metrics.value.preRenderCanceled)
        testDispatcher.scheduler.advanceTimeBy(160L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(2, createdHandles.size)

        // 4. Consume matching handle succeeds and measures elapsed head start
        val secondHandle = createdHandles[1]
        secondHandle.isReady = true
        clock.now += 250L
        val consumed = manager.consumeIfAvailable("https://developer.android.com/", isDesktopMode = false)
        assertNotNull(consumed)
        assertSame(secondHandle, consumed!!.handle)
        assertTrue(consumed.isReady)
        assertEquals(250L, consumed.elapsedHeadStartMs)
        assertNull(manager.status.value.activeUrl)

        // 5. Policy checks (disabled setting & metered network)
        assertFalse(
            manager.schedulePreRender(
                url = "https://example.com",
                isDesktopMode = false,
                source = PredictionSource.BOOKMARK_HOVER_OR_FOCUS,
                preRenderEnabled = false,
                networkCondition = NetworkCondition()
            )
        )
        assertFalse(
            manager.schedulePreRender(
                url = "https://example.com",
                isDesktopMode = false,
                source = PredictionSource.BOOKMARK_HOVER_OR_FOCUS,
                preRenderEnabled = true,
                networkCondition = NetworkCondition(isConnected = true, isMetered = true)
            )
        )
        assertEquals(2L, metrics.metrics.value.preRenderSkippedByPolicy)
    }

    @Test
    fun `webViewPool isolates background prerender slots, serves local cache, promotes fresh tab, and preserves back history`() = runBlocking<Unit> {
        val startedEvents = mutableListOf<Pair<String, String>>()
        val finishedEvents = mutableListOf<Pair<String, String>>()
        val errorEvents = mutableListOf<Pair<String, WebPageError>>()
        val clock = FakeClock(1_750_000_000_000L)
        val tracker = PerformanceMetricsTracker(initialEnabled = true)
        val transportHits = AtomicInteger(0)

        val cache = LocalResourceCache(
            context = context,
            metricsTracker = tracker,
            httpTransport = HttpTransport { req ->
                transportHits.incrementAndGet()
                HttpFetchResponse(
                    statusCode = 200,
                    headers = mapOf(
                        "Content-Type" to "text/html; charset=UTF-8",
                        "Cache-Control" to "max-age=120"
                    ),
                    body = "<html><title>Cached Site</title><body>${req.url}</body></html>".toByteArray()
                )
            },
            clock = clock,
            cookieBridge = FakeCookieBridge()
        )
        val preRenderManager = PreRenderManager(
            metricsTracker = tracker,
            clock = clock,
            debounceDelayMs = 0L,
            mainDispatcher = testDispatcher
        )

        val pool = BrowserWebViewPool(
            activityContext = context,
            callbacks = noOpCallbacks(
                onPageStartedHook = { tabId, url -> startedEvents += tabId to url },
                onPageFinishedHook = { tabId, url, title -> finishedEvents += tabId to (title ?: url) },
                onErrorHook = { tabId, err -> errorEvents += tabId to err }
            ),
            resourceCache = cache,
            metricsTracker = tracker,
            preRenderManager = preRenderManager
        )

        // Start a speculative pre-render in hidden slot
        val targetUrl = "https://docs.example.com/"
        assertTrue(
            preRenderManager.schedulePreRender(
                url = targetUrl,
                isDesktopMode = false,
                source = PredictionSource.BOOKMARK_HOVER_OR_FOCUS,
                preRenderEnabled = true,
                networkCondition = NetworkCondition()
            )
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        val statusAfterStart = preRenderManager.status.value
        assertEquals(targetUrl, statusAfterStart.activeUrl)
        assertEquals(1L, tracker.metrics.value.preRenderStarted)

        // Pre-render WebView must NEVER pollute history/UI callbacks while running in hidden slot
        assertTrue(startedEvents.none { it.first.startsWith("__mdj_prerender_") })
        assertTrue(finishedEvents.none { it.first.startsWith("__mdj_prerender_") })

        // LocalResourceCache serves shouldInterceptRequest cleanly and caches response
        val preWebViewClient = pool.getOrCreateWebView("probe_tab").webViewClient
        val resp1 = preWebViewClient.shouldInterceptRequest(
            pool.getOrCreateWebView("probe_tab"),
            makeWebRequest(targetUrl, isMainFrame = true)
        )
        assertNotNull(resp1)
        assertEquals(1, transportHits.get())
        val resp2 = preWebViewClient.shouldInterceptRequest(
            pool.getOrCreateWebView("probe_tab"),
            makeWebRequest(targetUrl, isMainFrame = true)
        )
        assertNotNull(resp2)
        assertEquals(1, transportHits.get()) // Served fresh from cache
        assertEquals(1L, tracker.metrics.value.cacheHitsFresh)

        // Activating pre-rendered URL on a brand-new tab ("tab_home") promotes the hidden WebView
        pool.loadUrl(tabId = "tab_home", url = targetUrl, isDesktopMode = false)
        val promotedWebView = pool.getOrCreateWebView("tab_home")
        assertNotNull(promotedWebView)
        assertEquals(1L, tracker.metrics.value.preRenderUsed)

        // Starting another pre-render and activating on a tab that ALREADY has a WebView keeps existing WebView (preserving back history)
        val secondUrl = "https://news.example.com/"
        assertTrue(
            preRenderManager.schedulePreRender(
                url = secondUrl,
                isDesktopMode = false,
                source = PredictionSource.ADDRESS_INPUT_BOOKMARK,
                preRenderEnabled = true,
                networkCondition = NetworkCondition()
            )
        )
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        pool.loadUrl(tabId = "tab_home", url = secondUrl, isDesktopMode = false)
        assertSame(promotedWebView, pool.getOrCreateWebView("tab_home"))
        assertEquals(2L, tracker.metrics.value.preRenderUsed)

        pool.destroyAll()
    }

    @Test
    fun `viewModel integrates hover, typing, submit activation, settings opt-out, metered skip, and back-close priority`() = runBlocking<Unit> {
        val networkProvider = MutableNetworkProvider()
        val tracker = PerformanceMetricsTracker(initialEnabled = true)
        val clock = FakeClock(1_750_000_000_000L)
        val coordinator = BrowserPerformanceCoordinator(
            appContext = context,
            metricsTracker = tracker,
            resourceCache = LocalResourceCache(
                context = context,
                metricsTracker = tracker,
                httpTransport = HttpTransport { null },
                clock = clock,
                cookieBridge = FakeCookieBridge()
            ),
            networkConditionProvider = networkProvider,
            clock = clock,
            debounceDelayMs = 40L,
            mainDispatcher = testDispatcher
        )

        val spawnedHandles = mutableListOf<FakePreRenderHandle>()
        coordinator.preRenderManager.attachRenderer { url, desktop, onReady ->
            FakePreRenderHandle(url, desktop).also { handle ->
                handle.isReady = true
                spawnedHandles += handle
                onReady(url)
            }
        }

        val viewModel = createViewModel(coordinator)
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        // Save a bookmark
        viewModel.addBookmark("Kotlin", "https://kotlinlang.org")
        withTimeout(5_000) { viewModel.bookmarks.first { it.isNotEmpty() } }

        // 1. Typing matching prefix triggers debounced pre-render
        viewModel.onAddressOrSearchInputChanged("kotlinl")
        testDispatcher.scheduler.advanceTimeBy(60L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(1, spawnedHandles.size)
        assertEquals("https://kotlinlang.org", spawnedHandles.first().url)
        assertTrue(viewModel.preRenderStatus.value.isReady)

        // 2. Typing non-matching text cancels pending/active pre-render
        viewModel.onAddressOrSearchInputChanged("something completely unrelated query")
        assertTrue(spawnedHandles.first().destroyed)
        assertNull(viewModel.preRenderStatus.value.activeUrl)

        // 3. Hovering bookmark starts pre-render, focus loss right after submit does NOT kill submitted pre-render
        viewModel.onBookmarkHoverOrFocusChanged(
            url = "https://kotlinlang.org",
            title = "Kotlin",
            isLocked = false,
            isActive = true
        )
        testDispatcher.scheduler.advanceTimeBy(60L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(2, spawnedHandles.size)
        viewModel.submitAddressInput("https://kotlinlang.org")
        viewModel.onInputFocusLost()
        val consumed = coordinator.preRenderManager.consumeIfAvailable("https://kotlinlang.org", false)
        assertNotNull(consumed)

        // 4. Setting "do not pre-render" disables pre-rendering and clears active work
        viewModel.setPreRenderEnabled(false)
        withTimeout(2_000) {
            viewModel.performancePreferences.first { !it.preRenderEnabled }
        }
        val countBeforeDisabled = spawnedHandles.size
        viewModel.onBookmarkHoverOrFocusChanged("https://kotlinlang.org", "Kotlin", isLocked = false, isActive = true)
        testDispatcher.scheduler.advanceTimeBy(80L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(countBeforeDisabled, spawnedHandles.size)
        assertTrue(tracker.metrics.value.preRenderSkippedByPolicy >= 1L)

        // 5. Re-enabling works on fast network, but metered network skips pre-rendering
        viewModel.setPreRenderEnabled(true)
        withTimeout(2_000) { viewModel.performancePreferences.first { it.preRenderEnabled } }
        networkProvider.condition = NetworkCondition(isConnected = true, isMetered = true, detail = "metered")
        viewModel.onBookmarkHoverOrFocusChanged("https://kotlinlang.org", "Kotlin", isLocked = false, isActive = true)
        testDispatcher.scheduler.advanceTimeBy(80L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(countBeforeDisabled, spawnedHandles.size)

        // 6. Verify existing Back priority & close-tab-when-history-exhausted still holds
        networkProvider.condition = NetworkCondition()
        val tab1 = viewModel.uiState.value.activeTabId
        viewModel.openUrlInNewTab("https://example.org/second")
        withTimeout(2_000) { viewModel.uiState.first { it.tabs.size == 2 } }
        val tab2 = viewModel.uiState.value.activeTabId
        assertNotSame(tab1, tab2)
        // With history exhausted on tab2, goBack closes tab2 & restores tab1
        assertTrue(viewModel.goBack())
        assertEquals(1, viewModel.uiState.value.tabs.size)
        assertEquals(tab1, viewModel.uiState.value.activeTabId)
    }

    @Test
    fun `compose UI exposes speed and prerendering controls, metrics stats, and clear or reset actions`() = runBlocking<Unit> {
        val clock = FakeClock(1_750_000_000_000L)
        val tracker = PerformanceMetricsTracker(initialEnabled = true)
        val cache = LocalResourceCache(
            context = context,
            metricsTracker = tracker,
            httpTransport = HttpTransport {
                HttpFetchResponse(
                    statusCode = 200,
                    headers = mapOf("Content-Type" to "text/html", "Cache-Control" to "max-age=60"),
                    body = "<html>cached</html>".toByteArray()
                )
            },
            clock = clock,
            cookieBridge = FakeCookieBridge()
        )
        // Seed one cached page & one pre-render usage metric
        cache.interceptRequest("https://example.com/cached", "GET", emptyMap(), isMainFrame = true)
        cache.interceptRequest("https://example.com/cached", "GET", emptyMap(), isMainFrame = true)
        tracker.recordPreRenderStarted("https://example.com/cached", "BOOKMARK_HOVER_OR_FOCUS")
        tracker.recordPreRenderUsed("https://example.com/cached", timeSavedMs = 210L, promotedWebView = true)

        val coordinator = BrowserPerformanceCoordinator(
            appContext = context,
            metricsTracker = tracker,
            resourceCache = cache,
            networkConditionProvider = MutableNetworkProvider(),
            clock = clock,
            debounceDelayMs = 50L,
            mainDispatcher = testDispatcher
        )

        val viewModel = createViewModel(coordinator)
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
        viewModel.addBookmark("MDJ Test", "https://mdjtest.example.org")
        withTimeout(5_000) { viewModel.bookmarks.first { it.isNotEmpty() } }

        val dummyPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = noOpCallbacks(),
            resourceCache = coordinator.resourceCache,
            metricsTracker = coordinator.metricsTracker,
            preRenderManager = coordinator.preRenderManager
        )

        try {
            composeTestRule.setContent {
                MdjMiniBrowserTheme {
                    BrowserScreen(
                        viewModel = viewModel,
                        webViewPool = dummyPool,
                        snackbarHostState = SnackbarHostState(),
                        onOpenSystemDownloads = {}
                    )
                }
            }
            composeTestRule.waitForIdle()

            // Home search input matches saved bookmark and triggers predictive pre-render in BrowserWebViewPool
            composeTestRule.onNodeWithTag("home_search_input").performTextInput("mdjtest")
            composeTestRule.waitForIdle()
            testDispatcher.scheduler.advanceTimeBy(80L)
            testDispatcher.scheduler.runCurrent()
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals("https://mdjtest.example.org", viewModel.preRenderStatus.value.activeUrl)
            assertEquals(2L, tracker.metrics.value.preRenderStarted)
            composeTestRule.onNodeWithTag("home_search_clear").performClick()
            composeTestRule.waitForIdle()
            assertNull(viewModel.preRenderStatus.value.activeUrl)

            // Open Menu and inspect Speed & Pre-Rendering card
            composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("nav_menu_button").performClick()
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithText("Speed & Pre-Rendering", useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed()
            composeTestRule.onNodeWithTag("menu_prerender_switch").performScrollTo().assertIsOn()
            composeTestRule.onNodeWithTag("menu_local_cache_switch").performScrollTo().assertIsOn()
            composeTestRule.onNodeWithTag("menu_metrics_switch").performScrollTo().assertIsOn()
            composeTestRule.onNodeWithTag("menu_performance_stats", useUnmergedTree = true)
                .performScrollTo()
                .assertIsDisplayed()

            // Toggle Pre-render off -> persists via DataStore
            composeTestRule.onNodeWithTag("menu_prerender_switch").performClick()
            withTimeout(3_000) { viewModel.performancePreferences.first { !it.preRenderEnabled } }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("menu_prerender_switch").assertIsOff()

            // Clear Cache zeroes cache bytes stored
            composeTestRule.onNodeWithTag("menu_clear_cache_button").performScrollTo().performClick()
            withTimeout(3_000) {
                viewModel.performanceMetrics.first { it.cacheBytesStored == 0L && it.cacheEntryCount == 0 }
            }

            // Reset Stats zeroes metrics counters
            composeTestRule.onNodeWithTag("menu_reset_perf_stats_button").performScrollTo().performClick()
            withTimeout(3_000) {
                viewModel.performanceMetrics.first { it.preRenderStarted == 0L && it.preRenderUsed == 0L }
            }

            // Toggle Metrics switch off updates switch state cleanly
            composeTestRule.onNodeWithTag("menu_metrics_switch").performScrollTo().performClick()
            withTimeout(3_000) { viewModel.performancePreferences.first { !it.instrumentationEnabled } }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("menu_metrics_switch").assertIsOff()
        } finally {
            dummyPool.destroyAll()
        }
    }
}
