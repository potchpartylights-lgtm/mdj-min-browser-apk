package com.mdj.minibrowser.webview

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.ImeScrollPolicy
import com.mdj.minibrowser.domain.LinkContextMenuTarget
import com.mdj.minibrowser.domain.MediaSeekPolicy
import com.mdj.minibrowser.domain.WebPageError
import com.mdj.minibrowser.download.BlobDownloadStagingStore
import com.mdj.minibrowser.download.MdjBlobDiag
import com.mdj.minibrowser.performance.LocalResourceCache
import com.mdj.minibrowser.performance.PerformanceMetricsTracker
import com.mdj.minibrowser.performance.PreRenderHandle
import com.mdj.minibrowser.performance.PreRenderManager
import com.mdj.minibrowser.ui.DownloadRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

data class FullscreenVideoSession(
    val tabId: String,
    val customView: View,
    val callback: WebChromeClient.CustomViewCallback
)

data class MediaSeekHudEvent(
    val tabId: String,
    val deltaSeconds: Int,
    val nonce: Long = System.nanoTime()
)

interface WebViewCallbacks {
    fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean)
    fun onProgressChanged(tabId: String, progress: Float)
    fun onTitleReceived(tabId: String, title: String)
    fun onPageFinished(
        tabId: String,
        url: String,
        title: String?,
        canGoBack: Boolean,
        canGoForward: Boolean
    )
    fun onNavigationHistoryChanged(
        tabId: String,
        url: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) = Unit
    fun onPageError(tabId: String, error: WebPageError)
    fun onDownloadRequested(request: DownloadRequest)
    fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        acceptTypes: Array<String>,
        allowMultiple: Boolean
    ): Boolean
    fun onLinkLongPressed(target: LinkContextMenuTarget)
    fun onBlockedScheme(message: String)
    fun onBlobDownloadError(
        fileName: String,
        mimeType: String,
        message: String,
        blobUrl: String = ""
    ) {
        onBlockedScheme(message)
    }
    fun onAdBlocked(tabId: String, blockedUrl: String)
    fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean)
    fun onLoginFormDetected(
        tabId: String,
        pageUrl: String,
        hasUsernameField: Boolean,
        hasPasswordField: Boolean
    )
    fun onCredentialsSubmitted(
        tabId: String,
        pageUrl: String,
        username: String,
        password: String
    )
    fun onPermissionRequest(tabId: String, request: PermissionRequest) {
        request.deny()
    }
    fun onPermissionRequestCanceled(request: PermissionRequest) = Unit
}

object BrowserUserAgentPolicy {
    private val CHROME_VERSION_REGEX = Regex("""Chrome/([0-9]+(?:\.[0-9]+)*)""")
    private const val FALLBACK_CHROME_VERSION = "131.0.0.0"
    private const val FALLBACK_MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$FALLBACK_CHROME_VERSION Mobile Safari/537.36"

    fun resolveMobileUserAgent(defaultWebViewUserAgent: String?): String {
        val raw = defaultWebViewUserAgent?.trim().orEmpty()
        if (raw.isEmpty()) return FALLBACK_MOBILE_UA
        val cleaned = raw
            .replace("; wv)", ")")
            .replace("; wv;", ";")
            .replace("Version/4.0 ", "")
            .replace(Regex("""\s{2,}"""), " ")
            .trim()
        return cleaned.ifEmpty { FALLBACK_MOBILE_UA }
    }

    fun extractChromiumVersion(defaultWebViewUserAgent: String?): String {
        val raw = defaultWebViewUserAgent.orEmpty()
        return CHROME_VERSION_REGEX.find(raw)?.groupValues?.getOrNull(1)
            ?.takeIf { it.isNotBlank() }
            ?: FALLBACK_CHROME_VERSION
    }

    fun resolveDesktopUserAgent(defaultWebViewUserAgent: String?): String {
        val chromeVersion = extractChromiumVersion(defaultWebViewUserAgent)
        return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chromeVersion Safari/537.36"
    }

    fun resolveUserAgent(defaultWebViewUserAgent: String?, isDesktopMode: Boolean): String {
        return if (isDesktopMode) {
            resolveDesktopUserAgent(defaultWebViewUserAgent)
        } else {
            resolveMobileUserAgent(defaultWebViewUserAgent)
        }
    }

    const val DESKTOP_VIEWPORT_JS: String = """
        (function() {
            try {
                var head = document.head || document.getElementsByTagName('head')[0] || document.documentElement;
                if (!head) return;
                var meta = document.querySelector('meta[name="viewport"]');
                if (meta) {
                    var content = meta.getAttribute('content') || '';
                    if (content.indexOf('width=1280') === -1) {
                        meta.setAttribute('data-mdj-orig-viewport', content);
                        meta.setAttribute('content', 'width=1280');
                        try { window.dispatchEvent(new Event('resize')); } catch (_) {}
                    }
                } else {
                    meta = document.createElement('meta');
                    meta.setAttribute('name', 'viewport');
                    meta.setAttribute('content', 'width=1280');
                    head.appendChild(meta);
                    try { window.dispatchEvent(new Event('resize')); } catch (_) {}
                }
            } catch (e) {}
        })();
    """
}

class BrowserWebViewPool(
    private val activityContext: Context,
    private val callbacks: WebViewCallbacks,
    private val resourceCache: LocalResourceCache? = null,
    private val metricsTracker: PerformanceMetricsTracker? = null,
    private val preRenderManager: PreRenderManager? = null
) {
    private val webViews = mutableMapOf<String, WebView>()
    private val loadedInitialTabs = mutableSetOf<String>()
    private val tabCurrentUrls = ConcurrentHashMap<String, String>()
    private val tabDesktopModes = ConcurrentHashMap<String, Boolean>()
    private val tabBridgeTokens = ConcurrentHashMap<String, String>()
    private val tabRelayKeys = ConcurrentHashMap<String, String>()
    private val tabDocumentStartScripts = ConcurrentHashMap<String, ScriptHandler>()
    private val tabTouchMovedOnPage = ConcurrentHashMap<String, AtomicBoolean>()
    private val preRenderHandles = ConcurrentHashMap<String, WebViewPreRenderHandle>()
    private val baseDefaultUserAgent: String by lazy {
        runCatching { WebSettings.getDefaultUserAgent(activityContext) }.getOrDefault("")
    }
    private var darkModeEnabled: Boolean = true

    private inner class WebViewPreRenderHandle(
        val slotId: String,
        val tabIdRef: AtomicReference<String>,
        override val url: String,
        override val isDesktopMode: Boolean,
        val webView: WebView,
        val bridgeToken: String,
        val relayKey: String,
        val touchMoved: AtomicBoolean,
        var docStartScript: ScriptHandler? = null,
        val onReadyCallback: (String) -> Unit
    ) : PreRenderHandle {
        @Volatile override var isReady: Boolean = false
        @Volatile override var hasError: Boolean = false
        @Volatile override var currentTitle: String? = null
        @Volatile override var progress: Float = 0f
        @Volatile var currentUrl: String = url
        @Volatile var promoted: Boolean = false

        override fun destroy() {
            if (promoted) return
            preRenderHandles.remove(slotId)
            tabCurrentUrls.remove(slotId)
            tabDesktopModes.remove(slotId)
            tabBridgeTokens.remove(slotId)
            tabRelayKeys.remove(slotId)
            tabTouchMovedOnPage.remove(slotId)
            tabDocumentStartScripts.remove(slotId)?.let { handler ->
                runCatching { handler.remove() }
            }
            docStartScript?.let { handler ->
                runCatching { handler.remove() }
            }
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.webChromeClient = null
            webView.destroy()
        }
    }

    init {
        preRenderManager?.attachRenderer { targetUrl, desktopMode, onReady ->
            startHiddenPreRender(targetUrl, desktopMode, onReady)
        }
    }

    private fun isPreRenderSlot(slotOrTabId: String): Boolean =
        slotOrTabId.startsWith(PRERENDER_SLOT_PREFIX)

    private val _fullscreenVideoSession = MutableStateFlow<FullscreenVideoSession?>(null)
    val fullscreenVideoSession: StateFlow<FullscreenVideoSession?> =
        _fullscreenVideoSession.asStateFlow()

    private val _mediaSeekHudEvent = MutableStateFlow<MediaSeekHudEvent?>(null)
    val mediaSeekHudEvent: StateFlow<MediaSeekHudEvent?> =
        _mediaSeekHudEvent.asStateFlow()

    fun clearMediaSeekHudEvent() {
        _mediaSeekHudEvent.value = null
    }

    @Volatile
    private var adBlockerEnabled: Boolean = true

    @Volatile
    private var adBlockerWhitelistedHosts: Set<String> = emptySet()

    @Volatile
    private var passwordManagerEnabled: Boolean = true

    @Volatile
    private var imeActive: Boolean = false

    @Volatile
    private var imeActiveTabId: String? = null

    @Volatile
    private var imeExtraBottomMarginDp: Int = ImeScrollPolicy.DEFAULT_BOTTOM_MARGIN_DP

    fun updateImeState(
        tabId: String?,
        imeVisible: Boolean,
        extraBottomMarginDp: Int = ImeScrollPolicy.DEFAULT_BOTTOM_MARGIN_DP
    ) {
        val prevTabId = imeActiveTabId
        imeActive = imeVisible && tabId != null
        imeActiveTabId = if (imeVisible) tabId else null
        imeExtraBottomMarginDp = extraBottomMarginDp.coerceAtLeast(16)
        if (prevTabId != null && prevTabId != tabId) {
            webViews[prevTabId]?.evaluateJavascript(
                ImeScrollPolicy.buildSetImeActiveJs(
                    active = false,
                    extraBottomMarginDp = imeExtraBottomMarginDp
                ),
                null
            )
        }
        if (tabId != null) {
            webViews[tabId]?.evaluateJavascript(
                ImeScrollPolicy.buildSetImeActiveJs(
                    active = imeActive,
                    extraBottomMarginDp = imeExtraBottomMarginDp
                ),
                null
            )
        } else {
            webViews.values.forEach { wv ->
                wv.evaluateJavascript(
                    ImeScrollPolicy.buildSetImeActiveJs(
                        active = false,
                        extraBottomMarginDp = imeExtraBottomMarginDp
                    ),
                    null
                )
            }
        }
    }

    fun ensureFocusedInputVisible(tabId: String) {
        if (!imeActive || imeActiveTabId != tabId) return
        val webView = webViews[tabId] ?: return
        webView.evaluateJavascript(
            ImeScrollPolicy.buildEnsureFocusedVisibleJs(imeExtraBottomMarginDp),
            null
        )
    }

    fun updateAdBlockerConfig(enabled: Boolean, whitelistedHosts: Set<String>) {
        adBlockerEnabled = enabled
        adBlockerWhitelistedHosts = whitelistedHosts.toSet()
    }

    fun updatePasswordManagerConfig(enabled: Boolean) {
        passwordManagerEnabled = enabled
        if (enabled) {
            Handler(Looper.getMainLooper()).post {
                webViews.forEach { (id, wv) ->
                    val currentUrl = wv.url ?: tabCurrentUrls[id]
                    if (BrowserUrlUtils.isAllowedWebUrl(currentUrl)) {
                        wv.evaluateJavascript(PasswordManagerEngine.PASSWORD_MANAGER_DETECTOR_JS, null)
                    }
                }
            }
        }
    }

    fun setDarkMode(isDark: Boolean) {
        darkModeEnabled = isDark
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            webViews.values.forEach { webView ->
                webView.settings.isAlgorithmicDarkeningAllowed = isDark
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun getOrCreateWebView(
        tabId: String,
        initialUrlToLoad: String? = null,
        isDesktopMode: Boolean = tabDesktopModes[tabId] ?: false
    ): WebView {
        val existing = webViews[tabId]
        if (existing != null) {
            if (tabDesktopModes[tabId] != isDesktopMode) {
                tabDesktopModes[tabId] = isDesktopMode
                applyViewModeSettings(existing, isDesktopMode)
            }
            return existing
        }

        if (!initialUrlToLoad.isNullOrBlank() && BrowserUrlUtils.isAllowedWebUrl(initialUrlToLoad)) {
            val consumed = preRenderManager?.consumeIfAvailable(initialUrlToLoad, isDesktopMode)
            if (consumed != null && consumed.handle is WebViewPreRenderHandle) {
                val promotedWebView = promotePreRenderHandle(tabId, consumed)
                if (promotedWebView != null) {
                    metricsTracker?.recordPreRenderUsed(
                        url = initialUrlToLoad,
                        timeSavedMs = consumed.elapsedHeadStartMs,
                        promotedWebView = true
                    )
                    return promotedWebView
                }
            }
        }

        val tabIdRef = AtomicReference(tabId)
        tabDesktopModes[tabId] = isDesktopMode
        val bridgeToken = tabBridgeTokens.getOrPut(tabId) {
            SecureBlobBridgeInterface.generateBridgeToken()
        }
        val relayKey = tabRelayKeys.getOrPut(tabId) {
            SecureBlobBridgeInterface.generateBridgeToken()
        }
        val touchMoved = tabTouchMovedOnPage.getOrPut(tabId) { AtomicBoolean(false) }
        val (webView, docScript) = buildConfiguredWebView(
            tabIdRef = tabIdRef,
            initialId = tabId,
            isDesktopMode = isDesktopMode,
            bridgeToken = bridgeToken,
            relayKey = relayKey,
            touchMoved = touchMoved
        )
        if (docScript != null) {
            tabDocumentStartScripts.put(tabId, docScript)?.remove()
        }

        webViews[tabId] = webView
        if (!initialUrlToLoad.isNullOrBlank() &&
            BrowserUrlUtils.isAllowedWebUrl(initialUrlToLoad) &&
            loadedInitialTabs.add(tabId)
        ) {
            tabCurrentUrls[tabId] = initialUrlToLoad
            webView.loadUrl(initialUrlToLoad)
        }
        return webView
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun startHiddenPreRender(
        url: String,
        isDesktopMode: Boolean,
        onReady: (String) -> Unit
    ): PreRenderHandle? {
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) return null
        val slotId = "$PRERENDER_SLOT_PREFIX${UUID.randomUUID()}"
        val tabIdRef = AtomicReference(slotId)
        val bridgeToken = SecureBlobBridgeInterface.generateBridgeToken()
        val relayKey = SecureBlobBridgeInterface.generateBridgeToken()
        val touchMoved = AtomicBoolean(false)
        tabDesktopModes[slotId] = isDesktopMode
        tabBridgeTokens[slotId] = bridgeToken
        tabRelayKeys[slotId] = relayKey
        tabTouchMovedOnPage[slotId] = touchMoved
        tabCurrentUrls[slotId] = url

        val (webView, docScript) = buildConfiguredWebView(
            tabIdRef = tabIdRef,
            initialId = slotId,
            isDesktopMode = isDesktopMode,
            bridgeToken = bridgeToken,
            relayKey = relayKey,
            touchMoved = touchMoved
        )
        if (docScript != null) {
            tabDocumentStartScripts[slotId] = docScript
        }
        val handle = WebViewPreRenderHandle(
            slotId = slotId,
            tabIdRef = tabIdRef,
            url = url,
            isDesktopMode = isDesktopMode,
            webView = webView,
            bridgeToken = bridgeToken,
            relayKey = relayKey,
            touchMoved = touchMoved,
            docStartScript = docScript,
            onReadyCallback = onReady
        )
        preRenderHandles[slotId] = handle
        webView.onResume()
        webView.loadUrl(url)
        return handle
    }

    private fun promotePreRenderHandle(
        tabId: String,
        consumed: com.mdj.minibrowser.performance.ConsumedPreRender
    ): WebView? {
        val handle = consumed.handle as? WebViewPreRenderHandle ?: return null
        handle.promoted = true
        preRenderHandles.remove(handle.slotId)
        tabCurrentUrls.remove(handle.slotId)
        tabDesktopModes.remove(handle.slotId)
        tabBridgeTokens.remove(handle.slotId)
        tabRelayKeys.remove(handle.slotId)
        tabTouchMovedOnPage.remove(handle.slotId)
        tabDocumentStartScripts.remove(handle.slotId)

        handle.tabIdRef.set(tabId)
        tabDesktopModes[tabId] = handle.isDesktopMode
        tabBridgeTokens[tabId] = handle.bridgeToken
        tabRelayKeys[tabId] = handle.relayKey
        tabTouchMovedOnPage[tabId] = handle.touchMoved
        handle.docStartScript?.let { tabDocumentStartScripts.put(tabId, it)?.remove() }
        val resolvedUrl = handle.currentUrl.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) } ?: handle.url
        tabCurrentUrls[tabId] = resolvedUrl
        loadedInitialTabs.add(tabId)
        webViews[tabId] = handle.webView
        handle.webView.onResume()
        handle.webView.resumeTimers()

        Handler(Looper.getMainLooper()).post {
            if (handle.isReady) {
                callbacks.onPageFinished(
                    tabId = tabId,
                    url = resolvedUrl,
                    title = handle.currentTitle ?: handle.webView.title,
                    canGoBack = handle.webView.canGoBack(),
                    canGoForward = handle.webView.canGoForward()
                )
            } else {
                callbacks.onPageStarted(
                    tabId = tabId,
                    url = resolvedUrl,
                    canGoBack = handle.webView.canGoBack(),
                    canGoForward = handle.webView.canGoForward()
                )
                callbacks.onProgressChanged(tabId, handle.progress.coerceAtLeast(0.15f))
            }
        }
        return handle.webView
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun buildConfiguredWebView(
        tabIdRef: AtomicReference<String>,
        initialId: String,
        isDesktopMode: Boolean,
        bridgeToken: String,
        relayKey: String,
        touchMoved: AtomicBoolean
    ): Pair<WebView, ScriptHandler?> {
        var registeredDocScript: ScriptHandler? = null
        val webView = WebView(activityContext).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            configureSecureSettings(this, isDesktopMode)
            webViewClient = createWebViewClient(tabIdRef)
            webChromeClient = createWebChromeClient(tabIdRef)
            val blobBridge = SecureBlobBridgeInterface(
                appContext = activityContext.applicationContext,
                tabId = initialId,
                bridgeToken = bridgeToken,
                currentPageUrlProvider = { tabCurrentUrls[tabIdRef.get()] },
                onDownloadReady = { req ->
                    if (!isPreRenderSlot(tabIdRef.get())) {
                        callbacks.onDownloadRequested(req)
                    }
                },
                onBlobErrorCallback = { name, mime, msg, url ->
                    if (!isPreRenderSlot(tabIdRef.get())) {
                        callbacks.onBlobDownloadError(
                            fileName = name,
                            mimeType = mime,
                            message = msg,
                            blobUrl = url
                        )
                    }
                }
            )
            addJavascriptInterface(blobBridge, "MdjBlobBridge")
            MdjBlobDiag.stage(4, "WEBVIEW_BRIDGE_ADDED", null, null, initialId, "interface=MdjBlobBridge")
            val hookJs = BlobBridgeScript.buildHookJs(relayKey)
            if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                val registered = runCatching {
                    val scriptHandler = WebViewCompat.addDocumentStartJavaScript(
                        this,
                        hookJs,
                        setOf("*")
                    )
                    registeredDocScript = scriptHandler
                    true
                }.getOrElse { err ->
                    MdjBlobDiag.warn(2, "DOC_START_REG_FAIL", null, null, initialId, "err=${err.message}")
                    false
                }
                if (registered) {
                    MdjBlobDiag.stage(2, "DOC_START_REGISTERED", null, null, initialId, "rules=*")
                }
            } else {
                MdjBlobDiag.warn(2, "DOC_START_UNSUPPORTED", null, null, initialId, "fallback=lifecycle_hooks")
            }
            val passwordBridge = object {
                @android.webkit.JavascriptInterface
                fun onLoginFormDetected(
                    pageUrl: String?,
                    hasUsernameField: Boolean,
                    hasPasswordField: Boolean
                ) {
                    val activeTabId = tabIdRef.get()
                    if (!passwordManagerEnabled || isPreRenderSlot(activeTabId)) return
                    Handler(Looper.getMainLooper()).post {
                        val safeUrl = pageUrl?.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
                            ?: tabCurrentUrls[activeTabId].orEmpty()
                        if (!BrowserUrlUtils.isAllowedWebUrl(safeUrl)) return@post
                        callbacks.onLoginFormDetected(
                            tabId = activeTabId,
                            pageUrl = safeUrl,
                            hasUsernameField = hasUsernameField,
                            hasPasswordField = hasPasswordField
                        )
                    }
                }

                @android.webkit.JavascriptInterface
                fun onCredentialsSubmitted(
                    pageUrl: String?,
                    username: String?,
                    password: String?
                ) {
                    val activeTabId = tabIdRef.get()
                    if (!passwordManagerEnabled || password.isNullOrEmpty() || isPreRenderSlot(activeTabId)) return
                    Handler(Looper.getMainLooper()).post {
                        val safeUrl = pageUrl?.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
                            ?: tabCurrentUrls[activeTabId].orEmpty()
                        if (!BrowserUrlUtils.isAllowedWebUrl(safeUrl)) return@post
                        callbacks.onCredentialsSubmitted(
                            tabId = activeTabId,
                            pageUrl = safeUrl,
                            username = username?.trim().orEmpty(),
                            password = password
                        )
                    }
                }
            }
            addJavascriptInterface(passwordBridge, "MdjPasswordBridge")
            setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                val activeTabId = tabIdRef.get()
                if (isPreRenderSlot(activeTabId)) return@setDownloadListener
                if (!BrowserDownloadHelper.isSupportedDownloadUrl(url)) {
                    callbacks.onBlockedScheme("Only HTTPS/HTTP, data, and blob downloads are supported")
                    return@setDownloadListener
                }
                val pageReferer = this@apply.url
                    ?.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
                    ?: tabCurrentUrls[activeTabId].orEmpty()
                if (url.trim().lowercase().startsWith("blob:")) {
                    val traceId = MdjBlobDiag.newTraceId()
                    val dispositionName = BrowserDownloadHelper.parseContentDispositionFileName(contentDisposition).orEmpty()
                    MdjBlobDiag.stage(
                        1,
                        "DOWNLOAD_LISTENER_BLOB",
                        traceId,
                        null,
                        activeTabId,
                        "blob=${MdjBlobDiag.describeUrl(url)} webViewUrl=${MdjBlobDiag.describeUrl(this@apply.url)} tabUrl=${MdjBlobDiag.describeUrl(tabCurrentUrls[activeTabId])} hasDisposition=${!contentDisposition.isNullOrBlank()} dispName=$dispositionName mime=$mimetype"
                    )
                    if (!BrowserUrlUtils.isAllowedWebUrl(pageReferer)) {
                        MdjBlobDiag.warn(1, "DOWNLOAD_LISTENER_ORIGIN_BLOCKED", traceId, null, activeTabId, "referer=${MdjBlobDiag.describeUrl(pageReferer)}")
                        callbacks.onBlockedScheme("Blocked blob download from untrusted origin")
                        return@setDownloadListener
                    }
                    val activeRelayKey = tabRelayKeys[activeTabId] ?: BlobBridgeScript.DEFAULT_RELAY_KEY
                    val script = BlobBridgeScript.buildChunkedTransferScript(
                        token = bridgeToken,
                        blobUrl = url,
                        dispositionName = dispositionName,
                        mimeType = mimetype.orEmpty(),
                        diagTraceId = traceId,
                        relayKey = activeRelayKey
                    )
                    evaluateJavascript(script) { evalResult ->
                        MdjBlobDiag.stage(4, "EVAL_CHUNK_SCRIPT_CB", traceId, null, activeTabId, "result=$evalResult")
                    }
                    return@setDownloadListener
                }
                val fileName = BrowserDownloadHelper.resolveDownloadFileName(
                    url = url,
                    contentDisposition = contentDisposition,
                    mimeType = mimetype
                )
                val resolvedMime = BrowserDownloadHelper.resolveEffectiveMimeType(fileName, mimetype)
                callbacks.onDownloadRequested(
                    DownloadRequest(
                        url = url,
                        userAgent = userAgent.orEmpty(),
                        contentDisposition = contentDisposition.orEmpty(),
                        mimeType = resolvedMime,
                        fileName = fileName,
                        refererUrl = pageReferer
                    )
                )
            }
            val touchSlop = ViewConfiguration.get(activityContext).scaledTouchSlop.coerceAtLeast(8)
            var downX = 0f
            var downY = 0f
            var trackingTouchGesture = false
            var gestureScrollReported = false
            var lastDragNotifyMs = 0L
            val doubleTapDetector = GestureDetector(
                activityContext,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onDoubleTap(e: MotionEvent): Boolean {
                        val activeTabId = tabIdRef.get()
                        if (!isPreRenderSlot(activeTabId)) {
                            handleViewportDoubleTap(activeTabId, e.x, width.toFloat())
                        }
                        return false
                    }
                }
            )
            setOnTouchListener { _, event ->
                doubleTapDetector.onTouchEvent(event)
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.x
                        downY = event.y
                        trackingTouchGesture = true
                        gestureScrollReported = false
                        lastDragNotifyMs = 0L
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (trackingTouchGesture && event.pointerCount == 1) {
                            val dx = kotlin.math.abs(event.x - downX)
                            val dy = kotlin.math.abs(event.y - downY)
                            if (dx > touchSlop || dy > touchSlop) {
                                touchMoved.set(true)
                                val nowMs = event.eventTime
                                if (!gestureScrollReported || nowMs - lastDragNotifyMs >= 400L) {
                                    gestureScrollReported = true
                                    lastDragNotifyMs = nowMs
                                    val activeTabId = tabIdRef.get()
                                    if (!isPreRenderSlot(activeTabId)) {
                                        callbacks.onWebScrollToolbarVisibility(activeTabId, true)
                                    }
                                }
                            }
                        }
                    }
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        trackingTouchGesture = false
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        trackingTouchGesture = false
                        gestureScrollReported = false
                        lastDragNotifyMs = 0L
                    }
                }
                false
            }
            setOnScrollChangeListener { _, scrollX, scrollY, oldScrollX, oldScrollY ->
                val deltaY = kotlin.math.abs(scrollY - oldScrollY)
                val deltaX = kotlin.math.abs(scrollX - oldScrollX)
                if (deltaY == 0 && deltaX == 0) return@setOnScrollChangeListener
                val activeTabId = tabIdRef.get()
                if (!isPreRenderSlot(activeTabId) &&
                    !imeActive &&
                    (touchMoved.get() || scrollY > 0 || scrollX > 0)
                ) {
                    callbacks.onWebScrollToolbarVisibility(activeTabId, true)
                }
            }
            addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                val newHeight = bottom - top
                val oldHeight = oldBottom - oldTop
                val activeTabId = tabIdRef.get()
                if (imeActive && imeActiveTabId == activeTabId && newHeight > 0 && newHeight != oldHeight) {
                    post { ensureFocusedInputVisible(activeTabId) }
                }
            }
            setOnLongClickListener { view ->
                val activeTabId = tabIdRef.get()
                if (isPreRenderSlot(activeTabId)) return@setOnLongClickListener false
                val wv = view as? WebView ?: return@setOnLongClickListener false
                val hit = wv.hitTestResult
                val extra = hit.extra?.trim().orEmpty()
                when (hit.type) {
                    WebView.HitTestResult.SRC_ANCHOR_TYPE -> {
                        if (extra.isNotEmpty()) {
                            callbacks.onLinkLongPressed(
                                LinkContextMenuTarget(url = extra, isImage = false)
                            )
                            true
                        } else {
                            false
                        }
                    }
                    WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> {
                        val handler = Handler(Looper.getMainLooper()) { msg ->
                            val anchorUrl = msg.data?.getString("url")?.trim()
                            val targetUrl = anchorUrl?.takeIf { it.isNotEmpty() } ?: extra
                            if (targetUrl.isNotEmpty()) {
                                callbacks.onLinkLongPressed(
                                    LinkContextMenuTarget(url = targetUrl, isImage = true)
                                )
                            }
                            true
                        }
                        wv.requestFocusNodeHref(Message.obtain(handler))
                        true
                    }
                    WebView.HitTestResult.IMAGE_TYPE -> {
                        if (extra.isNotEmpty()) {
                            callbacks.onLinkLongPressed(
                                LinkContextMenuTarget(url = extra, isImage = true)
                            )
                            true
                        } else {
                            false
                        }
                    }
                    WebView.HitTestResult.EMAIL_TYPE -> {
                        if (extra.isNotEmpty()) {
                            val mailUrl = if (extra.startsWith("mailto:", ignoreCase = true)) {
                                extra
                            } else {
                                "mailto:$extra"
                            }
                            callbacks.onLinkLongPressed(
                                LinkContextMenuTarget(url = mailUrl, isImage = false)
                            )
                            true
                        } else {
                            false
                        }
                    }
                    WebView.HitTestResult.PHONE_TYPE -> {
                        if (extra.isNotEmpty()) {
                            val telUrl = if (extra.startsWith("tel:", ignoreCase = true)) {
                                extra
                            } else {
                                "tel:$extra"
                            }
                            callbacks.onLinkLongPressed(
                                LinkContextMenuTarget(url = telUrl, isImage = false)
                            )
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
        }
        return webView to registeredDocScript
    }

    fun loadUrl(tabId: String, url: String, isDesktopMode: Boolean? = null) {
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) {
            callbacks.onBlockedScheme("Blocked unsupported URL scheme")
            return
        }
        if (_fullscreenVideoSession.value?.tabId == tabId) {
            exitFullscreenVideo()
        }
        val resolvedDesktop = isDesktopMode ?: tabDesktopModes[tabId] ?: false
        val consumed = preRenderManager?.consumeIfAvailable(url, resolvedDesktop)
        if (consumed != null && consumed.handle is WebViewPreRenderHandle) {
            if (webViews[tabId] == null) {
                val promoted = promotePreRenderHandle(tabId, consumed)
                if (promoted != null) {
                    metricsTracker?.recordPreRenderUsed(
                        url = url,
                        timeSavedMs = consumed.elapsedHeadStartMs,
                        promotedWebView = true
                    )
                    return
                }
            } else {
                // Keep existing tab's WebView so back/forward history remains intact; pre-render still warmed local cache
                consumed.handle.destroy()
                metricsTracker?.recordPreRenderUsed(
                    url = url,
                    timeSavedMs = consumed.elapsedHeadStartMs,
                    promotedWebView = false
                )
            }
        }
        loadedInitialTabs.add(tabId)
        tabCurrentUrls[tabId] = url
        tabTouchMovedOnPage[tabId]?.set(false)
        val webView = getOrCreateWebView(
            tabId = tabId,
            isDesktopMode = resolvedDesktop
        )
        webView.loadUrl(url)
    }

    fun triggerBlobDownload(
        tabId: String,
        blobUrl: String,
        fileNameHint: String = "",
        mimeTypeHint: String = ""
    ): Boolean {
        val cleanBlobUrl = blobUrl.trim()
        if (!cleanBlobUrl.startsWith("blob:", ignoreCase = true)) return false
        val webView = webViews[tabId] ?: return false
        val bridgeToken = tabBridgeTokens[tabId] ?: return false
        val pageReferer = webView.url
            ?.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
            ?: tabCurrentUrls[tabId].orEmpty()
        if (!BrowserUrlUtils.isAllowedWebUrl(pageReferer)) {
            callbacks.onBlockedScheme("Blocked blob download from untrusted origin")
            return false
        }
        val traceId = MdjBlobDiag.newTraceId()
        val relayKey = tabRelayKeys[tabId] ?: BlobBridgeScript.DEFAULT_RELAY_KEY
        MdjBlobDiag.stage(
            1,
            "CTX_MENU_BLOB_TRIGGER",
            traceId,
            null,
            tabId,
            "blob=${MdjBlobDiag.describeUrl(cleanBlobUrl)} page=${MdjBlobDiag.describeUrl(pageReferer)} hintName=$fileNameHint"
        )
        val script = BlobBridgeScript.buildChunkedTransferScript(
            token = bridgeToken,
            blobUrl = cleanBlobUrl,
            dispositionName = fileNameHint,
            mimeType = mimeTypeHint,
            diagTraceId = traceId,
            relayKey = relayKey
        )
        webView.evaluateJavascript(script) { evalResult ->
            MdjBlobDiag.stage(4, "CTX_MENU_EVAL_CB", traceId, null, tabId, "result=$evalResult")
        }
        return true
    }

    internal fun getTrackedPageUrl(tabId: String): String? = tabCurrentUrls[tabId]

    internal fun getBridgeTokenForTab(tabId: String): String? = tabBridgeTokens[tabId]

    internal fun getRelayKeyForTab(tabId: String): String? = tabRelayKeys[tabId]

    internal fun hasDocumentStartScriptRegistered(tabId: String): Boolean =
        tabDocumentStartScripts.containsKey(tabId)

    fun handleViewportDoubleTap(tabId: String, tapX: Float, viewWidth: Float): Int? {
        val deltaSeconds = MediaSeekPolicy.resolveSeekDeltaSeconds(tapX, viewWidth)
        if (deltaSeconds == 0) return null
        seekPlayingMedia(tabId, deltaSeconds)
        return deltaSeconds
    }

    fun seekPlayingMedia(
        tabId: String,
        deltaSeconds: Int,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        if (deltaSeconds == 0) {
            onResult?.invoke(false)
            return
        }
        val webView = webViews[tabId]
        if (webView == null) {
            onResult?.invoke(false)
            return
        }
        val script = MediaSeekPolicy.buildSeekPlayingMediaJs(deltaSeconds)
        webView.evaluateJavascript(script) { raw ->
            val seeked = raw?.trim()?.trim('"') == "seeked"
            if (seeked) {
                _mediaSeekHudEvent.value = MediaSeekHudEvent(
                    tabId = tabId,
                    deltaSeconds = deltaSeconds
                )
            }
            onResult?.invoke(seeked)
        }
    }

    fun exitFullscreenVideo() {
        val active = _fullscreenVideoSession.value ?: return
        _fullscreenVideoSession.value = null
        (active.customView.parent as? ViewGroup)?.removeView(active.customView)
        runCatching { active.callback.onCustomViewHidden() }
    }

    fun goBack(tabId: String) {
        if (_fullscreenVideoSession.value?.tabId == tabId) {
            exitFullscreenVideo()
            return
        }
        val webView = webViews[tabId] ?: return
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            val currentUrl = webView.url?.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
                ?: tabCurrentUrls[tabId]
            if (BrowserUrlUtils.isAllowedWebUrl(currentUrl)) {
                callbacks.onNavigationHistoryChanged(
                    tabId = tabId,
                    url = currentUrl!!,
                    canGoBack = false,
                    canGoForward = webView.canGoForward()
                )
            }
        }
    }

    fun goForward(tabId: String) {
        webViews[tabId]?.let { if (it.canGoForward()) it.goForward() }
    }

    fun reload(tabId: String) {
        if (_fullscreenVideoSession.value?.tabId == tabId) {
            exitFullscreenVideo()
        }
        webViews[tabId]?.reload()
    }

    fun stopLoading(tabId: String) {
        webViews[tabId]?.stopLoading()
    }

    fun pauseInactiveTabs(activeTabId: String, activeIsHome: Boolean) {
        val currentFullscreen = _fullscreenVideoSession.value
        if (currentFullscreen != null && (activeIsHome || currentFullscreen.tabId != activeTabId)) {
            exitFullscreenVideo()
        }
        webViews.forEach { (id, webView) ->
            if (id == activeTabId && !activeIsHome) {
                webView.onResume()
                webView.resumeTimers()
            } else {
                webView.onPause()
            }
        }
    }

    fun isTabDesktopMode(tabId: String): Boolean = tabDesktopModes[tabId] == true

    fun applyTabDesktopMode(
        tabId: String,
        isDesktopMode: Boolean,
        reloadIfActive: Boolean = true
    ) {
        tabDesktopModes[tabId] = isDesktopMode
        val webView = webViews[tabId] ?: return
        applyViewModeSettings(webView, isDesktopMode)
        if (reloadIfActive) {
            val activeUrl = webView.url ?: tabCurrentUrls[tabId]
            if (!activeUrl.isNullOrBlank() && BrowserUrlUtils.isAllowedWebUrl(activeUrl)) {
                if (_fullscreenVideoSession.value?.tabId == tabId) {
                    exitFullscreenVideo()
                }
                if (!webView.url.isNullOrBlank()) {
                    webView.reload()
                } else {
                    webView.loadUrl(activeUrl)
                }
            }
        }
    }

    fun destroyTab(tabId: String) {
        if (_fullscreenVideoSession.value?.tabId == tabId) {
            exitFullscreenVideo()
        }
        BlobDownloadStagingStore.getInstance(activityContext.applicationContext)
            .cancelPendingStagingForTab(tabId)
        tabDocumentStartScripts.remove(tabId)?.let { handler ->
            runCatching { handler.remove() }
        }
        loadedInitialTabs.remove(tabId)
        tabCurrentUrls.remove(tabId)
        tabDesktopModes.remove(tabId)
        tabBridgeTokens.remove(tabId)
        tabRelayKeys.remove(tabId)
        tabTouchMovedOnPage.remove(tabId)
        webViews.remove(tabId)?.let { webView ->
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.stopLoading()
            webView.webChromeClient = null
            webView.destroy()
        }
    }

    fun clearAllWebData() {
        exitFullscreenVideo()
        preRenderManager?.clearAll()
        resourceCache?.clearAll()
        webViews.values.forEach { webView ->
            webView.clearCache(true)
            webView.clearFormData()
            webView.clearHistory()
        }
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    fun destroyAll() {
        exitFullscreenVideo()
        preRenderManager?.clearAll()
        preRenderManager?.attachRenderer(null)
        val ids = webViews.keys.toList()
        ids.forEach { destroyTab(it) }
    }

    fun fillCredentials(
        tabId: String,
        expectedHost: String,
        expectedRegistrableDomain: String,
        savedIsHttps: Boolean,
        username: String,
        password: String,
        onResult: (String) -> Unit
    ) {
        val webView = webViews[tabId]
        if (webView == null) {
            onResult("no_form")
            return
        }
        val currentUrl = webView.url ?: tabCurrentUrls[tabId]
        if (!PasswordManagerEngine.doesCredentialMatchPage(
                savedHost = expectedHost,
                savedRegistrableDomain = expectedRegistrableDomain,
                savedIsHttps = savedIsHttps,
                targetPageUrl = currentUrl
            )
        ) {
            onResult("origin_mismatch")
            return
        }
        val script = PasswordManagerEngine.buildAutofillScript(username, password)
        webView.evaluateJavascript(script) { raw ->
            val cleaned = raw?.trim()?.trim('"') ?: "no_form"
            onResult(cleaned)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureSecureSettings(webView: WebView, isDesktopMode: Boolean) {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadsImagesAutomatically = true
            allowFileAccess = false
            allowContentAccess = true
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
            javaScriptCanOpenWindowsAutomatically = true
            setGeolocationEnabled(false)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                isAlgorithmicDarkeningAllowed = darkModeEnabled
            }
        }
        applyViewModeSettings(webView, isDesktopMode)
    }

    private fun applyViewModeSettings(webView: WebView, isDesktopMode: Boolean) {
        val rawDefaultUa = baseDefaultUserAgent.ifBlank { webView.settings.userAgentString.orEmpty() }
        webView.settings.apply {
            userAgentString = BrowserUserAgentPolicy.resolveUserAgent(rawDefaultUa, isDesktopMode)
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            setSupportZoom(true)
            layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
        }
        webView.setInitialScale(0)
    }

    private fun createWebViewClient(tabIdRef: AtomicReference<String>): WebViewClient {
        return object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): android.webkit.WebResourceResponse? {
                val url = request?.url?.toString() ?: return null
                val tabId = tabIdRef.get()
                val isPreRender = isPreRenderSlot(tabId)
                val isMainFrame = request.isForMainFrame
                if (isMainFrame) {
                    if (BrowserUrlUtils.isAllowedWebUrl(url)) {
                        tabCurrentUrls[tabId] = url
                    } else if (!isPreRender) {
                        MdjBlobDiag.warn(
                            1,
                            "INTERCEPT_MAIN_NONWEB",
                            null,
                            null,
                            tabId,
                            "url=${MdjBlobDiag.describeUrl(url)} preservedTabUrl=${MdjBlobDiag.describeUrl(tabCurrentUrls[tabId])}"
                        )
                    }
                }
                val pageUrl = tabCurrentUrls[tabId]
                if (AdBlockerEngine.shouldBlockRequest(
                        requestUrl = url,
                        pageUrl = pageUrl,
                        isMainFrame = isMainFrame,
                        enabled = adBlockerEnabled,
                        whitelistedHosts = adBlockerWhitelistedHosts
                    )
                ) {
                    if (!isPreRender) {
                        callbacks.onAdBlocked(tabId, url)
                    }
                    return AdBlockerEngine.emptyBlockedResponse()
                }
                val cachedResponse = resourceCache?.interceptRequest(
                    url = url,
                    method = request.method,
                    requestHeaders = request.requestHeaders ?: emptyMap(),
                    isMainFrame = isMainFrame
                )
                if (cachedResponse != null) {
                    return cachedResponse
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val url = uri.toString()
                val tabId = tabIdRef.get()
                val isPreRender = isPreRenderSlot(tabId)
                if (BrowserUrlUtils.isAllowedWebUrl(url)) {
                    val currentUrl = view?.url ?: tabCurrentUrls[tabId]
                    if (AdBlockerEngine.shouldBlockPopupNavigation(
                            targetUrl = url,
                            currentPageUrl = currentUrl,
                            enabled = adBlockerEnabled,
                            whitelistedHosts = adBlockerWhitelistedHosts
                        )
                    ) {
                        if (!isPreRender) {
                            callbacks.onAdBlocked(tabId, url)
                        }
                        return true
                    }
                    return false
                }
                if (isPreRender) {
                    return true
                }
                if (url.startsWith("intent://", ignoreCase = true)) {
                    val fallbackUrl = BrowserUrlUtils.extractIntentFallbackUrl(url)
                    try {
                        val parsed = Intent.parseUri(url, Intent.URI_INTENT_SCHEME).apply {
                            addCategory(Intent.CATEGORY_BROWSABLE)
                            component = null
                            selector = null
                        }
                        if (parsed.resolveActivity(activityContext.packageManager) != null) {
                            activityContext.startActivity(parsed)
                            return true
                        }
                    } catch (_: Exception) {
                        // Fall through to browser_fallback_url
                    }
                    if (fallbackUrl != null && BrowserUrlUtils.isAllowedWebUrl(fallbackUrl)) {
                        tabCurrentUrls[tabId] = fallbackUrl
                        view?.loadUrl(fallbackUrl)
                    } else if (fallbackUrl != null) {
                        view?.loadUrl(fallbackUrl)
                    } else {
                        callbacks.onBlockedScheme("No app found to handle this link")
                    }
                    return true
                }
                val pageUrlForBlob = view?.url
                    ?.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
                    ?: tabCurrentUrls[tabId]
                if (url.startsWith("blob:", ignoreCase = true) &&
                    BrowserUrlUtils.isAllowedWebUrl(pageUrlForBlob)
                ) {
                    MdjBlobDiag.stage(
                        1,
                        "SHOULD_OVERRIDE_BLOB_ALLOW",
                        null,
                        null,
                        tabId,
                        "blob=${MdjBlobDiag.describeUrl(url)} page=${MdjBlobDiag.describeUrl(pageUrlForBlob)}"
                    )
                    // Let WebView handle blob URLs from valid web pages so DownloadListener or viewer handles them
                    return false
                }
                if (BrowserUrlUtils.isExternalSafeScheme(url)) {
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, uri)
                        activityContext.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        callbacks.onBlockedScheme("No app found to handle this link")
                    }
                    return true
                }
                callbacks.onBlockedScheme("Blocked unsafe or unsupported link")
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val tabId = tabIdRef.get()
                if (isPreRenderSlot(tabId)) {
                    if (url != null && BrowserUrlUtils.isAllowedWebUrl(url)) {
                        tabCurrentUrls[tabId] = url
                        preRenderHandles[tabId]?.apply {
                            currentUrl = url
                            isReady = false
                        }
                    }
                    return
                }
                if (url != null) {
                    if (BrowserUrlUtils.isAllowedWebUrl(url)) {
                        tabCurrentUrls[tabId] = url
                        tabTouchMovedOnPage[tabId]?.set(false)
                        val relayKey = tabRelayKeys[tabId] ?: BlobBridgeScript.DEFAULT_RELAY_KEY
                        view?.evaluateJavascript(BlobBridgeScript.buildHookJs(relayKey), null)
                        callbacks.onPageStarted(
                            tabId = tabId,
                            url = url,
                            canGoBack = view?.canGoBack() ?: false,
                            canGoForward = view?.canGoForward() ?: false
                        )
                    } else {
                        MdjBlobDiag.warn(
                            1,
                            "PAGE_STARTED_NONWEB_IGNORED",
                            null,
                            null,
                            tabId,
                            "url=${MdjBlobDiag.describeUrl(url)} preservedTabUrl=${MdjBlobDiag.describeUrl(tabCurrentUrls[tabId])}"
                        )
                    }
                }
            }

            override fun onPageCommitVisible(view: WebView?, url: String?) {
                super.onPageCommitVisible(view, url)
                val tabId = tabIdRef.get()
                if (url != null && BrowserUrlUtils.isAllowedWebUrl(url)) {
                    val relayKey = tabRelayKeys[tabId] ?: BlobBridgeScript.DEFAULT_RELAY_KEY
                    if (!isPreRenderSlot(tabId)) {
                        MdjBlobDiag.stage(2, "INJECT_HOOK_COMMIT", null, null, tabId, "page=${MdjBlobDiag.describeUrl(url)}")
                    }
                    view?.evaluateJavascript(BlobBridgeScript.buildHookJs(relayKey), null)
                    if (tabDesktopModes[tabId] == true) {
                        view?.evaluateJavascript(BrowserUserAgentPolicy.DESKTOP_VIEWPORT_JS, null)
                    }
                    if (!isPreRenderSlot(tabId) && imeActive && imeActiveTabId == tabId) {
                        view?.evaluateJavascript(
                            ImeScrollPolicy.buildSetImeActiveJs(
                                active = true,
                                extraBottomMarginDp = imeExtraBottomMarginDp
                            ),
                            null
                        )
                    }
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val tabId = tabIdRef.get()
                if (isPreRenderSlot(tabId)) {
                    if (url != null && BrowserUrlUtils.isAllowedWebUrl(url)) {
                        tabCurrentUrls[tabId] = url
                        val relayKey = tabRelayKeys[tabId] ?: BlobBridgeScript.DEFAULT_RELAY_KEY
                        view?.evaluateJavascript(BlobBridgeScript.buildHookJs(relayKey), null)
                        if (tabDesktopModes[tabId] == true) {
                            view?.evaluateJavascript(BrowserUserAgentPolicy.DESKTOP_VIEWPORT_JS, null)
                        }
                        if (adBlockerEnabled &&
                            !AdBlockerEngine.isSiteWhitelisted(url, adBlockerWhitelistedHosts)
                        ) {
                            view?.evaluateJavascript(AdBlockerEngine.COSMETIC_FILTER_JS, null)
                        }
                        preRenderHandles[tabId]?.let { handle ->
                            handle.currentUrl = url
                            val pageTitle = view?.title?.trim()?.takeIf { it.isNotEmpty() && it != "about:blank" }
                            if (pageTitle != null) {
                                handle.currentTitle = pageTitle
                            }
                            handle.progress = 1f
                            handle.isReady = true
                            handle.onReadyCallback(url)
                        }
                    }
                    return
                }
                if (url != null) {
                    if (BrowserUrlUtils.isAllowedWebUrl(url)) {
                        tabCurrentUrls[tabId] = url
                        val relayKey = tabRelayKeys[tabId] ?: BlobBridgeScript.DEFAULT_RELAY_KEY
                        MdjBlobDiag.stage(2, "INJECT_HOOK_FINISHED", null, null, tabId, "page=${MdjBlobDiag.describeUrl(url)}")
                        view?.evaluateJavascript(BlobBridgeScript.buildHookJs(relayKey), null)
                        if (tabDesktopModes[tabId] == true) {
                            view?.evaluateJavascript(BrowserUserAgentPolicy.DESKTOP_VIEWPORT_JS, null)
                        }
                        if (passwordManagerEnabled) {
                            view?.evaluateJavascript(PasswordManagerEngine.PASSWORD_MANAGER_DETECTOR_JS, null)
                        }
                        if (imeActive && imeActiveTabId == tabId) {
                            view?.evaluateJavascript(
                                ImeScrollPolicy.buildSetImeActiveJs(
                                    active = true,
                                    extraBottomMarginDp = imeExtraBottomMarginDp
                                ),
                                null
                            )
                        }
                    } else {
                        MdjBlobDiag.warn(
                            1,
                            "PAGE_FINISHED_NONWEB_IGNORED",
                            null,
                            null,
                            tabId,
                            "url=${MdjBlobDiag.describeUrl(url)} preservedTabUrl=${MdjBlobDiag.describeUrl(tabCurrentUrls[tabId])}"
                        )
                    }
                    if (adBlockerEnabled &&
                        !AdBlockerEngine.isSiteWhitelisted(url, adBlockerWhitelistedHosts)
                    ) {
                        view?.evaluateJavascript(AdBlockerEngine.COSMETIC_FILTER_JS, null)
                    }
                    callbacks.onPageFinished(
                        tabId = tabId,
                        url = url,
                        title = view?.title,
                        canGoBack = view?.canGoBack() ?: false,
                        canGoForward = view?.canGoForward() ?: false
                    )
                }
            }

            override fun doUpdateVisitedHistory(
                view: WebView?,
                url: String?,
                isReload: Boolean
            ) {
                super.doUpdateVisitedHistory(view, url, isReload)
                val tabId = tabIdRef.get()
                if (isPreRenderSlot(tabId)) {
                    if (url != null && BrowserUrlUtils.isAllowedWebUrl(url)) {
                        tabCurrentUrls[tabId] = url
                    }
                    return
                }
                if (url != null && BrowserUrlUtils.isAllowedWebUrl(url)) {
                    tabCurrentUrls[tabId] = url
                    val relayKey = tabRelayKeys[tabId] ?: BlobBridgeScript.DEFAULT_RELAY_KEY
                    MdjBlobDiag.stage(2, "INJECT_HOOK_HISTORY", null, null, tabId, "isReload=$isReload page=${MdjBlobDiag.describeUrl(url)}")
                    view?.evaluateJavascript(BlobBridgeScript.buildHookJs(relayKey), null)
                    if (passwordManagerEnabled) {
                        view?.evaluateJavascript(PasswordManagerEngine.PASSWORD_MANAGER_DETECTOR_JS, null)
                    }
                    callbacks.onNavigationHistoryChanged(
                        tabId = tabId,
                        url = url,
                        canGoBack = view?.canGoBack() ?: false,
                        canGoForward = view?.canGoForward() ?: false
                    )
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request == null || !request.isForMainFrame || error == null) return
                val descriptionText = error.description?.toString().orEmpty()
                if (descriptionText.contains("ERR_ABORTED", ignoreCase = true)) {
                    return
                }
                val tabId = tabIdRef.get()
                if (isPreRenderSlot(tabId)) {
                    preRenderHandles[tabId]?.hasError = true
                    return
                }
                val failingUrl = request.url.toString()
                val title = when (error.errorCode) {
                    ERROR_HOST_LOOKUP -> "Site Cannot Be Reached"
                    ERROR_CONNECT, ERROR_TIMEOUT -> "Connection Timed Out"
                    ERROR_FAILED_SSL_HANDSHAKE -> "Secure Connection Failed"
                    else -> "Page Load Error"
                }
                val friendlyDesc = when {
                    descriptionText.contains("CLEARTEXT", ignoreCase = true) ->
                        "Unencrypted HTTP connections are blocked by security policy. Try HTTPS."
                    error.errorCode == ERROR_HOST_LOOKUP ->
                        "Check your internet connection or verify the web address."
                    descriptionText.isNotBlank() ->
                        "Unable to load page ($descriptionText)."
                    else -> "Unable to load this page right now."
                }
                val canAutoFallbackToHttp = failingUrl.startsWith("https://", ignoreCase = true) && (
                    error.errorCode == ERROR_CONNECT ||
                        error.errorCode == ERROR_TIMEOUT ||
                        error.errorCode == ERROR_FAILED_SSL_HANDSHAKE ||
                        descriptionText.contains("ERR_CONNECTION_REFUSED", ignoreCase = true) ||
                        descriptionText.contains("ERR_CONNECTION_RESET", ignoreCase = true) ||
                        descriptionText.contains("ERR_CONNECTION_CLOSED", ignoreCase = true) ||
                        descriptionText.contains("ERR_EMPTY_RESPONSE", ignoreCase = true) ||
                        descriptionText.contains("ERR_SSL_PROTOCOL_ERROR", ignoreCase = true) ||
                        descriptionText.contains("ERR_SSL_VERSION_OR_CIPHER_MISMATCH", ignoreCase = true)
                    )
                val nonWwwAlternate = if (error.errorCode == ERROR_HOST_LOOKUP) {
                    BrowserUrlUtils.toWithoutWwwUrl(failingUrl)
                } else {
                    null
                }
                callbacks.onPageError(
                    tabId = tabId,
                    error = WebPageError(
                        title = title,
                        description = friendlyDesc,
                        failingUrl = failingUrl,
                        isSslError = false,
                        canAutoFallbackToHttp = canAutoFallbackToHttp,
                        alternateUrl = nonWwwAlternate,
                        alternateActionLabel = if (nonWwwAlternate != null) "Try without www" else null
                    )
                )
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                val tabId = tabIdRef.get()
                if (isPreRenderSlot(tabId)) {
                    preRenderHandles.remove(tabId)?.hasError = true
                    if (view != null) {
                        (view.parent as? ViewGroup)?.removeView(view)
                        view.destroy()
                    }
                    return true
                }
                val failingUrl = view?.url ?: tabCurrentUrls[tabId].orEmpty()
                if (view != null) {
                    (view.parent as? ViewGroup)?.removeView(view)
                    webViews.remove(tabId)
                    view.destroy()
                }
                callbacks.onPageError(
                    tabId = tabId,
                    error = WebPageError(
                        title = "Page Stopped Responding",
                        description = "The web renderer ran out of memory or closed unexpectedly. Tap Retry to reload.",
                        failingUrl = failingUrl,
                        isSslError = false
                    )
                )
                return true
            }

            override fun onReceivedSslError(
                view: WebView?,
                handler: SslErrorHandler?,
                error: SslError?
            ) {
                // Security mandate: NEVER bypass SSL certificate errors
                handler?.cancel()
                val tabId = tabIdRef.get()
                if (isPreRenderSlot(tabId)) {
                    preRenderHandles[tabId]?.hasError = true
                    return
                }
                val failingUrl = error?.url ?: view?.url.orEmpty()
                callbacks.onPageError(
                    tabId = tabId,
                    error = WebPageError(
                        title = "SSL Certificate Blocked",
                        description = "This website's security certificate could not be verified. Connection was blocked to protect your data.",
                        failingUrl = failingUrl,
                        isSslError = true
                    )
                )
            }
        }
    }

    private fun createWebChromeClient(tabIdRef: AtomicReference<String>): WebChromeClient {
        return object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                val tabId = tabIdRef.get()
                val fraction = (newProgress / 100f).coerceIn(0f, 1f)
                if (isPreRenderSlot(tabId)) {
                    preRenderHandles[tabId]?.progress = fraction
                } else {
                    callbacks.onProgressChanged(tabId, fraction)
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                super.onReceivedTitle(view, title)
                val tabId = tabIdRef.get()
                if (!title.isNullOrBlank()) {
                    if (isPreRenderSlot(tabId)) {
                        preRenderHandles[tabId]?.currentTitle = title
                    } else {
                        callbacks.onTitleReceived(tabId, title)
                    }
                }
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (isPreRenderSlot(tabIdRef.get())) {
                    callback?.onCustomViewHidden()
                    return
                }
                val tabId = tabIdRef.get()
                if (view == null || callback == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                val previous = _fullscreenVideoSession.value
                if (previous != null) {
                    _fullscreenVideoSession.value = null
                    (previous.customView.parent as? ViewGroup)?.removeView(previous.customView)
                    runCatching { previous.callback.onCustomViewHidden() }
                }
                _fullscreenVideoSession.value = FullscreenVideoSession(
                    tabId = tabId,
                    customView = view,
                    callback = callback
                )
            }

            override fun onHideCustomView() {
                val tabId = tabIdRef.get()
                if (!isPreRenderSlot(tabId) && _fullscreenVideoSession.value?.tabId == tabId) {
                    exitFullscreenVideo()
                }
            }

            override fun getVideoLoadingProgressView(): View {
                return FrameLayout(activityContext).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    val progressBar = ProgressBar(activityContext)
                    val params = FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER
                    )
                    addView(progressBar, params)
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (isPreRenderSlot(tabIdRef.get())) {
                    filePathCallback?.onReceiveValue(null)
                    return false
                }
                if (filePathCallback == null) return false
                val acceptTypes = fileChooserParams?.acceptTypes
                    ?.filter { it.isNotBlank() }
                    ?.toTypedArray()
                    ?: arrayOf("*/*")
                val allowMultiple =
                    fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE
                return callbacks.onShowFileChooser(
                    filePathCallback = filePathCallback,
                    acceptTypes = acceptTypes,
                    allowMultiple = allowMultiple
                )
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val tabId = tabIdRef.get()
                if (isPreRenderSlot(tabId)) {
                    runCatching { request.deny() }
                    return
                }
                callbacks.onPermissionRequest(tabId, request)
            }

            override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                if (request != null && !isPreRenderSlot(tabIdRef.get())) {
                    callbacks.onPermissionRequestCanceled(request)
                }
            }
        }
    }

    companion object {
        private const val PRERENDER_SLOT_PREFIX = "__mdj_prerender_"
    }
}
