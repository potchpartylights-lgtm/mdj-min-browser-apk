package com.mdj.minibrowser.performance

import com.mdj.minibrowser.domain.BrowserUrlUtils
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

interface PreRenderHandle {
    val url: String
    val isDesktopMode: Boolean
    val isReady: Boolean
    val hasError: Boolean
    val currentTitle: String?
    val progress: Float
    fun destroy()
}

fun interface PreRenderRenderer {
    fun startHiddenPreRender(
        url: String,
        isDesktopMode: Boolean,
        onReady: (String) -> Unit
    ): PreRenderHandle?
}

data class ConsumedPreRender(
    val handle: PreRenderHandle,
    val isReady: Boolean,
    val elapsedHeadStartMs: Long
)

data class PreRenderUiStatus(
    val activeUrl: String? = null,
    val isReady: Boolean = false,
    val isPendingDebounce: Boolean = false,
    val source: PredictionSource? = null
)

/**
 * Coordinates debounced background pre-rendering of predicted URLs (from bookmark hover/focus
 * or high-confidence address-bar typing), supports instant cancellation on move-away/retype,
 * respects "do not pre-render" and metered/slow connection policies, and hands off pre-rendered
 * renderers cleanly on user activation.
 */
class PreRenderManager(
    private val metricsTracker: PerformanceMetricsTracker,
    private val clock: Clock = SystemClock,
    private val debounceDelayMs: Long = DEFAULT_DEBOUNCE_DELAY_MS,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
) {
    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)
    private var renderer: PreRenderRenderer? = null

    private var debounceJob: Job? = null
    private var pendingUrl: String? = null
    private var pendingDesktopMode: Boolean = false

    private var activeSlot: ActivePreRenderSlot? = null

    private val _status = MutableStateFlow(PreRenderUiStatus())
    val status: StateFlow<PreRenderUiStatus> = _status.asStateFlow()

    private data class ActivePreRenderSlot(
        val url: String,
        val canonicalUrl: String,
        val isDesktopMode: Boolean,
        val source: PredictionSource,
        val startedAtMs: Long,
        val handle: PreRenderHandle
    )

    fun attachRenderer(renderer: PreRenderRenderer?) {
        this.renderer = renderer
    }

    fun schedulePreRender(
        url: String,
        isDesktopMode: Boolean,
        source: PredictionSource,
        preRenderEnabled: Boolean,
        networkCondition: NetworkCondition
    ): Boolean {
        if (!preRenderEnabled) {
            metricsTracker.recordPreRenderSkippedByPolicy("do_not_prerender_setting")
            cancelPending("setting_disabled")
            return false
        }
        if (!networkCondition.allowsSpeculativePreRender) {
            metricsTracker.recordPreRenderSkippedByPolicy(networkCondition.detail)
            cancelPending("network_${networkCondition.detail}")
            return false
        }
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) {
            return false
        }
        val cleanUrl = url.trim()
        val canonical = canonicalizeUrl(cleanUrl)

        // Avoid redundant work if identical target & mode is already pending or active
        if (pendingUrl != null &&
            canonicalizeUrl(pendingUrl!!) == canonical &&
            pendingDesktopMode == isDesktopMode &&
            debounceJob?.isActive == true
        ) {
            return true
        }
        val current = activeSlot
        if (current != null &&
            current.canonicalUrl == canonical &&
            current.isDesktopMode == isDesktopMode &&
            !current.handle.hasError
        ) {
            // Same URL is already warming or ready; just clear any differing debounce
            debounceJob?.cancel()
            debounceJob = null
            pendingUrl = null
            return true
        }

        // Replace previous pending/active speculative work
        cancelPending("superseded")

        pendingUrl = cleanUrl
        pendingDesktopMode = isDesktopMode
        _status.value = PreRenderUiStatus(
            activeUrl = cleanUrl,
            isReady = false,
            isPendingDebounce = true,
            source = source
        )

        debounceJob = scope.launch {
            if (debounceDelayMs > 0L) {
                delay(debounceDelayMs)
            }
            if (pendingUrl != cleanUrl) return@launch
            pendingUrl = null
            startNowLocked(cleanUrl, canonical, isDesktopMode, source)
        }
        return true
    }

    fun cancelPending(reason: String = "canceled") {
        debounceJob?.cancel()
        debounceJob = null
        pendingUrl = null

        val old = activeSlot
        if (old != null) {
            activeSlot = null
            old.handle.destroy()
            metricsTracker.recordPreRenderCanceled(old.url, reason)
        }
        _status.value = PreRenderUiStatus()
    }

    fun cancelIfMatches(url: String, reason: String = "hover_exit") {
        val canonical = canonicalizeUrl(url)
        val pendingMatches = pendingUrl != null && canonicalizeUrl(pendingUrl!!) == canonical
        val activeMatches = activeSlot?.canonicalUrl == canonical
        if (pendingMatches || activeMatches) {
            cancelPending(reason)
        }
    }

    fun consumeIfAvailable(url: String, isDesktopMode: Boolean): ConsumedPreRender? {
        debounceJob?.cancel()
        debounceJob = null
        pendingUrl = null

        val slot = activeSlot ?: return null
        val targetCanonical = canonicalizeUrl(url)
        if (slot.canonicalUrl != targetCanonical ||
            slot.isDesktopMode != isDesktopMode ||
            slot.handle.hasError
        ) {
            activeSlot = null
            slot.handle.destroy()
            metricsTracker.recordPreRenderCanceled(slot.url, "different_target_activated")
            _status.value = PreRenderUiStatus()
            return null
        }

        activeSlot = null
        _status.value = PreRenderUiStatus()
        val elapsed = (clock.nowMs() - slot.startedAtMs).coerceIn(40L, 4_000L)
        return ConsumedPreRender(
            handle = slot.handle,
            isReady = slot.handle.isReady,
            elapsedHeadStartMs = elapsed
        )
    }

    fun clearAll() {
        debounceJob?.cancel()
        debounceJob = null
        pendingUrl = null
        val old = activeSlot
        activeSlot = null
        old?.handle?.destroy()
        _status.value = PreRenderUiStatus()
    }

    private fun startNowLocked(
        cleanUrl: String,
        canonicalUrl: String,
        isDesktopMode: Boolean,
        source: PredictionSource
    ) {
        val activeRenderer = renderer ?: run {
            _status.value = PreRenderUiStatus()
            return
        }
        val handle = activeRenderer.startHiddenPreRender(
            url = cleanUrl,
            isDesktopMode = isDesktopMode,
            onReady = { finishedUrl ->
                val slot = activeSlot
                if (slot != null && canonicalizeUrl(finishedUrl) == slot.canonicalUrl) {
                    _status.value = PreRenderUiStatus(
                        activeUrl = slot.url,
                        isReady = true,
                        isPendingDebounce = false,
                        source = slot.source
                    )
                }
            }
        )
        if (handle == null) {
            _status.value = PreRenderUiStatus()
            return
        }
        activeSlot = ActivePreRenderSlot(
            url = cleanUrl,
            canonicalUrl = canonicalUrl,
            isDesktopMode = isDesktopMode,
            source = source,
            startedAtMs = clock.nowMs(),
            handle = handle
        )
        _status.value = PreRenderUiStatus(
            activeUrl = cleanUrl,
            isReady = handle.isReady,
            isPendingDebounce = false,
            source = source
        )
        metricsTracker.recordPreRenderStarted(cleanUrl, source.name)
    }

    companion object {
        const val DEFAULT_DEBOUNCE_DELAY_MS: Long = 200L

        fun canonicalizeUrl(raw: String): String {
            return raw.trim().trimEnd('/').lowercase(Locale.US)
        }
    }
}
