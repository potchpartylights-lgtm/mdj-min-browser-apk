package com.mdj.minibrowser.performance

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Bundles the modular predictive performance components ([PerformanceMetricsTracker],
 * [LocalResourceCache], [NetworkConditionProvider], and [PreRenderManager]) so
 * [com.mdj.minibrowser.ui.BrowserViewModel] and [com.mdj.minibrowser.webview.BrowserWebViewPool]
 * share the exact same live state without static global singletons.
 */
class BrowserPerformanceCoordinator(
    appContext: Context,
    val metricsTracker: PerformanceMetricsTracker = PerformanceMetricsTracker(),
    val resourceCache: LocalResourceCache = LocalResourceCache(
        context = appContext.applicationContext,
        metricsTracker = metricsTracker
    ),
    val networkConditionProvider: NetworkConditionProvider =
        AndroidNetworkConditionProvider(appContext.applicationContext),
    clock: Clock = SystemClock,
    debounceDelayMs: Long = PreRenderManager.DEFAULT_DEBOUNCE_DELAY_MS,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
) {
    val preRenderManager: PreRenderManager = PreRenderManager(
        metricsTracker = metricsTracker,
        clock = clock,
        debounceDelayMs = debounceDelayMs,
        mainDispatcher = mainDispatcher
    )
}
