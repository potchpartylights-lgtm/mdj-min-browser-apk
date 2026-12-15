package com.mdj.minibrowser.performance

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Snapshot of predictive pre-rendering and local HTTP resource cache performance metrics.
 */
data class PerformanceMetricsSnapshot(
    val enabled: Boolean = true,
    val preRenderStarted: Long = 0L,
    val preRenderUsed: Long = 0L,
    val preRenderCanceled: Long = 0L,
    val preRenderSkippedByPolicy: Long = 0L,
    val cacheHitsFresh: Long = 0L,
    val cacheRevalidated304: Long = 0L,
    val cacheRevalidated200: Long = 0L,
    val cacheMisses: Long = 0L,
    val cacheBytesStored: Long = 0L,
    val cacheEntryCount: Int = 0,
    val bytesServedFromCache: Long = 0L,
    val estimatedTimeSavedMs: Long = 0L
) {
    val cacheTotalHits: Long
        get() = cacheHitsFresh + cacheRevalidated304

    val cacheTotalLookups: Long
        get() = cacheHitsFresh + cacheRevalidated304 + cacheRevalidated200 + cacheMisses

    val cacheHitRatePercent: Float
        get() = if (cacheTotalLookups <= 0L) {
            0f
        } else {
            ((cacheTotalHits.toDouble() / cacheTotalLookups.toDouble()) * 100.0)
                .toFloat()
                .coerceIn(0f, 100f)
        }

    val preRenderUsageRatePercent: Float
        get() = if (preRenderStarted <= 0L) {
            0f
        } else {
            ((preRenderUsed.toDouble() / preRenderStarted.toDouble()) * 100.0)
                .toFloat()
                .coerceIn(0f, 100f)
        }
}

/**
 * Lightweight, toggleable instrumentation tracker for prediction, pre-rendering, and local HTTP cache.
 */
class PerformanceMetricsTracker(
    initialEnabled: Boolean = true
) {
    private val enabledFlag = AtomicBoolean(initialEnabled)
    private val preRenderStarted = AtomicLong(0L)
    private val preRenderUsed = AtomicLong(0L)
    private val preRenderCanceled = AtomicLong(0L)
    private val preRenderSkippedByPolicy = AtomicLong(0L)
    private val cacheHitsFresh = AtomicLong(0L)
    private val cacheRevalidated304 = AtomicLong(0L)
    private val cacheRevalidated200 = AtomicLong(0L)
    private val cacheMisses = AtomicLong(0L)
    private val cacheBytesStored = AtomicLong(0L)
    private val cacheEntryCount = AtomicLong(0L)
    private val bytesServedFromCache = AtomicLong(0L)
    private val estimatedTimeSavedMs = AtomicLong(0L)

    private val _metrics = MutableStateFlow(
        PerformanceMetricsSnapshot(enabled = initialEnabled)
    )
    val metrics: StateFlow<PerformanceMetricsSnapshot> = _metrics.asStateFlow()

    val isEnabled: Boolean
        get() = enabledFlag.get()

    fun setEnabled(enabled: Boolean) {
        val changed = enabledFlag.getAndSet(enabled) != enabled
        if (changed) {
            publishSnapshot()
            logDebug("Instrumentation ${if (enabled) "enabled" else "disabled"}")
        }
    }

    fun recordPreRenderStarted(url: String, source: String) {
        if (!enabledFlag.get()) return
        preRenderStarted.incrementAndGet()
        publishSnapshot()
        logDebug("prerender_started source=$source url=$url")
    }

    fun recordPreRenderUsed(url: String, timeSavedMs: Long, promotedWebView: Boolean) {
        if (!enabledFlag.get()) return
        preRenderUsed.incrementAndGet()
        if (timeSavedMs > 0L) {
            estimatedTimeSavedMs.addAndGet(timeSavedMs)
        }
        publishSnapshot()
        logDebug("prerender_used promoted=$promotedWebView savedMs=$timeSavedMs url=$url")
    }

    fun recordPreRenderCanceled(url: String, reason: String) {
        if (!enabledFlag.get()) return
        preRenderCanceled.incrementAndGet()
        publishSnapshot()
        logDebug("prerender_canceled reason=$reason url=$url")
    }

    fun recordPreRenderSkippedByPolicy(reason: String) {
        if (!enabledFlag.get()) return
        preRenderSkippedByPolicy.incrementAndGet()
        publishSnapshot()
        logDebug("prerender_skipped reason=$reason")
    }

    fun recordCacheHitFresh(url: String, bytes: Long, estimatedSavedMs: Long = DEFAULT_FRESH_CACHE_SAVE_MS) {
        if (!enabledFlag.get()) return
        cacheHitsFresh.incrementAndGet()
        if (bytes > 0L) {
            bytesServedFromCache.addAndGet(bytes)
        }
        if (estimatedSavedMs > 0L) {
            estimatedTimeSavedMs.addAndGet(estimatedSavedMs)
        }
        publishSnapshot()
        logDebug("cache_hit_fresh bytes=$bytes savedMs=$estimatedSavedMs url=$url")
    }

    fun recordCacheRevalidated304(url: String, bytes: Long, estimatedSavedMs: Long = DEFAULT_304_SAVE_MS) {
        if (!enabledFlag.get()) return
        cacheRevalidated304.incrementAndGet()
        if (bytes > 0L) {
            bytesServedFromCache.addAndGet(bytes)
        }
        if (estimatedSavedMs > 0L) {
            estimatedTimeSavedMs.addAndGet(estimatedSavedMs)
        }
        publishSnapshot()
        logDebug("cache_hit_304 bytes=$bytes savedMs=$estimatedSavedMs url=$url")
    }

    fun recordCacheRevalidated200(url: String) {
        if (!enabledFlag.get()) return
        cacheRevalidated200.incrementAndGet()
        publishSnapshot()
        logDebug("cache_revalidated_200 url=$url")
    }

    fun recordCacheMiss(url: String) {
        if (!enabledFlag.get()) return
        cacheMisses.incrementAndGet()
        publishSnapshot()
        logDebug("cache_miss url=$url")
    }

    fun updateCacheStorageFootprint(totalBytes: Long, entryCount: Int) {
        cacheBytesStored.set(totalBytes.coerceAtLeast(0L))
        cacheEntryCount.set(entryCount.coerceAtLeast(0).toLong())
        publishSnapshot()
    }

    fun reset() {
        preRenderStarted.set(0L)
        preRenderUsed.set(0L)
        preRenderCanceled.set(0L)
        preRenderSkippedByPolicy.set(0L)
        cacheHitsFresh.set(0L)
        cacheRevalidated304.set(0L)
        cacheRevalidated200.set(0L)
        cacheMisses.set(0L)
        bytesServedFromCache.set(0L)
        estimatedTimeSavedMs.set(0L)
        publishSnapshot()
        logDebug("metrics_reset")
    }

    private fun publishSnapshot() {
        _metrics.value = PerformanceMetricsSnapshot(
            enabled = enabledFlag.get(),
            preRenderStarted = preRenderStarted.get(),
            preRenderUsed = preRenderUsed.get(),
            preRenderCanceled = preRenderCanceled.get(),
            preRenderSkippedByPolicy = preRenderSkippedByPolicy.get(),
            cacheHitsFresh = cacheHitsFresh.get(),
            cacheRevalidated304 = cacheRevalidated304.get(),
            cacheRevalidated200 = cacheRevalidated200.get(),
            cacheMisses = cacheMisses.get(),
            cacheBytesStored = cacheBytesStored.get(),
            cacheEntryCount = cacheEntryCount.get().toInt(),
            bytesServedFromCache = bytesServedFromCache.get(),
            estimatedTimeSavedMs = estimatedTimeSavedMs.get()
        )
    }

    private fun logDebug(message: String) {
        if (!enabledFlag.get()) return
        runCatching {
            Log.d(TAG, message)
        }
    }

    companion object {
        private const val TAG = "MdjPerf"
        const val DEFAULT_FRESH_CACHE_SAVE_MS = 140L
        const val DEFAULT_304_SAVE_MS = 75L
    }
}
