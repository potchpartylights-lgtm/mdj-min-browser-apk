package com.mdj.minibrowser.performance

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.mdj.minibrowser.data.local.BookmarkEntity
import com.mdj.minibrowser.data.local.HistoryEntity
import com.mdj.minibrowser.domain.BrowserUrlUtils
import java.util.Locale

data class NetworkCondition(
    val isConnected: Boolean = true,
    val isMetered: Boolean = false,
    val isSlowOrConstrained: Boolean = false,
    val detail: String = "unmetered"
) {
    val allowsSpeculativePreRender: Boolean
        get() = isConnected && !isMetered && !isSlowOrConstrained
}

interface NetworkConditionProvider {
    fun currentCondition(): NetworkCondition
}

class AndroidNetworkConditionProvider(
    context: Context
) : NetworkConditionProvider {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    override fun currentCondition(): NetworkCondition {
        val cm = connectivityManager ?: return NetworkCondition(
            isConnected = true,
            isMetered = false,
            isSlowOrConstrained = false,
            detail = "unknown_allow"
        )
        val network = cm.activeNetwork ?: return NetworkCondition(
            isConnected = false,
            isMetered = false,
            isSlowOrConstrained = true,
            detail = "offline"
        )
        val caps = cm.getNetworkCapabilities(network) ?: return NetworkCondition(
            isConnected = false,
            isMetered = false,
            isSlowOrConstrained = true,
            detail = "no_capabilities"
        )
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) {
            return NetworkCondition(
                isConnected = false,
                isMetered = false,
                isSlowOrConstrained = true,
                detail = "no_internet"
            )
        }
        val isUnmeteredCap = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        val isTempUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_TEMPORARILY_NOT_METERED)
        val isMetered = cm.isActiveNetworkMetered || (!isUnmeteredCap && !isTempUnmetered)
        val downstreamKbps = caps.linkDownstreamBandwidthKbps
        val isLowBandwidth = downstreamKbps in 1 until MIN_FAST_DOWNSTREAM_KBPS
        val detail = when {
            isMetered -> "metered"
            isLowBandwidth -> "slow_${downstreamKbps}kbps"
            else -> "unmetered_fast"
        }
        return NetworkCondition(
            isConnected = true,
            isMetered = isMetered,
            isSlowOrConstrained = isLowBandwidth,
            detail = detail
        )
    }

    companion object {
        const val MIN_FAST_DOWNSTREAM_KBPS = 1_500
    }
}

enum class PredictionSource {
    BOOKMARK_HOVER_OR_FOCUS,
    ADDRESS_INPUT_BOOKMARK,
    ADDRESS_INPUT_HISTORY
}

data class NavigationPrediction(
    val url: String,
    val title: String,
    val confidence: Float,
    val source: PredictionSource,
    val reason: String
)

sealed interface PreRenderDecision {
    data class Allow(val prediction: NavigationPrediction) : PreRenderDecision
    data class Skip(val reason: String) : PreRenderDecision
}

/**
 * Predicts likely navigation targets from bookmarks (URL + title only), recent history,
 * and address-bar typing input, enforcing confidence thresholds and network/user opt-out policies.
 */
object NavigationPredictor {

    const val DEFAULT_CONFIDENCE_THRESHOLD: Float = 0.65f
    const val MIN_QUERY_LENGTH: Int = 2

    fun evaluateBookmarkHoverOrFocus(
        url: String,
        title: String,
        isLocked: Boolean,
        preRenderEnabled: Boolean,
        networkCondition: NetworkCondition
    ): PreRenderDecision {
        if (!preRenderEnabled) {
            return PreRenderDecision.Skip("do_not_prerender_setting")
        }
        if (isLocked) {
            return PreRenderDecision.Skip("locked_bookmark")
        }
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) {
            return PreRenderDecision.Skip("unsupported_url")
        }
        if (!networkCondition.isConnected) {
            return PreRenderDecision.Skip("offline")
        }
        if (networkCondition.isMetered) {
            return PreRenderDecision.Skip("metered_network")
        }
        if (networkCondition.isSlowOrConstrained) {
            return PreRenderDecision.Skip("slow_network")
        }
        val cleanUrl = url.trim()
        val cleanTitle = title.trim().ifBlank { BrowserUrlUtils.extractHost(cleanUrl) }
        return PreRenderDecision.Allow(
            NavigationPrediction(
                url = cleanUrl,
                title = cleanTitle,
                confidence = 0.92f,
                source = PredictionSource.BOOKMARK_HOVER_OR_FOCUS,
                reason = "bookmark_hover_focus"
            )
        )
    }

    fun evaluateAddressInput(
        rawQuery: String,
        bookmarks: List<BookmarkEntity>,
        history: List<HistoryEntity>,
        isSecurityConfigured: Boolean,
        isVaultUnlocked: Boolean,
        preRenderEnabled: Boolean,
        networkCondition: NetworkCondition,
        confidenceThreshold: Float = DEFAULT_CONFIDENCE_THRESHOLD,
        nowMs: Long = System.currentTimeMillis()
    ): PreRenderDecision {
        if (!preRenderEnabled) {
            return PreRenderDecision.Skip("do_not_prerender_setting")
        }
        if (!networkCondition.isConnected) {
            return PreRenderDecision.Skip("offline")
        }
        if (networkCondition.isMetered) {
            return PreRenderDecision.Skip("metered_network")
        }
        if (networkCondition.isSlowOrConstrained) {
            return PreRenderDecision.Skip("slow_network")
        }
        val prediction = predictBestCandidate(
            rawQuery = rawQuery,
            bookmarks = bookmarks,
            history = history,
            isSecurityConfigured = isSecurityConfigured,
            isVaultUnlocked = isVaultUnlocked,
            confidenceThreshold = confidenceThreshold,
            nowMs = nowMs
        ) ?: return PreRenderDecision.Skip("below_confidence_threshold")
        return PreRenderDecision.Allow(prediction)
    }

    fun predictBestCandidate(
        rawQuery: String,
        bookmarks: List<BookmarkEntity>,
        history: List<HistoryEntity>,
        isSecurityConfigured: Boolean,
        isVaultUnlocked: Boolean,
        confidenceThreshold: Float = DEFAULT_CONFIDENCE_THRESHOLD,
        nowMs: Long = System.currentTimeMillis()
    ): NavigationPrediction? {
        val cleanQuery = rawQuery.trim().lowercase(Locale.US)
        if (cleanQuery.length < MIN_QUERY_LENGTH) return null
        // Skip natural multi-word search phrases that don't resemble a URL/site name
        val strippedQuery = stripSchemeAndWww(cleanQuery)
        if (strippedQuery.length < MIN_QUERY_LENGTH) return null

        val visibleBookmarks = bookmarks.filter { bookmark ->
            BrowserUrlUtils.isAllowedWebUrl(bookmark.url) &&
                !(bookmark.isProtected && isSecurityConfigured && !isVaultUnlocked)
        }
        val recentHistory = if (isSecurityConfigured && !isVaultUnlocked) {
            // Respect history lock when vault is locked; only use unlocked bookmarks
            emptyList()
        } else {
            history.filter { BrowserUrlUtils.isAllowedWebUrl(it.url) }.take(80)
        }

        val hostVisitCounts = recentHistory
            .groupingBy { BrowserUrlUtils.extractHost(it.url).lowercase(Locale.US) }
            .eachCount()

        data class ScoredCandidate(
            val url: String,
            val title: String,
            val hostKey: String,
            val score: Float,
            val source: PredictionSource,
            val reason: String
        )

        val candidatesByUrl = linkedMapOf<String, ScoredCandidate>()

        for (bookmark in visibleBookmarks) {
            val scoreResult = scoreCandidate(
                query = cleanQuery,
                strippedQuery = strippedQuery,
                url = bookmark.url,
                title = bookmark.title,
                isBookmark = true,
                visitedAtMs = bookmark.createdAt,
                hostFrequency = hostVisitCounts[BrowserUrlUtils.extractHost(bookmark.url).lowercase(Locale.US)] ?: 0,
                nowMs = nowMs
            ) ?: continue
            val key = canonicalUrlKey(bookmark.url)
            val candidate = ScoredCandidate(
                url = bookmark.url.trim(),
                title = bookmark.title.trim().ifBlank { BrowserUrlUtils.extractHost(bookmark.url) },
                hostKey = BrowserUrlUtils.extractHost(bookmark.url).lowercase(Locale.US),
                score = scoreResult.first,
                source = PredictionSource.ADDRESS_INPUT_BOOKMARK,
                reason = scoreResult.second
            )
            val prev = candidatesByUrl[key]
            if (prev == null || candidate.score > prev.score) {
                candidatesByUrl[key] = candidate
            }
        }

        for (entry in recentHistory) {
            val scoreResult = scoreCandidate(
                query = cleanQuery,
                strippedQuery = strippedQuery,
                url = entry.url,
                title = entry.title,
                isBookmark = false,
                visitedAtMs = entry.visitedAt,
                hostFrequency = hostVisitCounts[BrowserUrlUtils.extractHost(entry.url).lowercase(Locale.US)] ?: 1,
                nowMs = nowMs
            ) ?: continue
            val key = canonicalUrlKey(entry.url)
            val existing = candidatesByUrl[key]
            if (existing != null) {
                // Boost bookmark if also recently visited
                val boosted = (existing.score + 0.05f).coerceAtMost(0.99f)
                candidatesByUrl[key] = existing.copy(
                    score = boosted,
                    reason = "${existing.reason}+history"
                )
            } else {
                candidatesByUrl[key] = ScoredCandidate(
                    url = entry.url.trim(),
                    title = entry.title.trim().ifBlank { BrowserUrlUtils.extractHost(entry.url) },
                    hostKey = BrowserUrlUtils.extractHost(entry.url).lowercase(Locale.US),
                    score = scoreResult.first,
                    source = PredictionSource.ADDRESS_INPUT_HISTORY,
                    reason = scoreResult.second
                )
            }
        }

        val ranked = candidatesByUrl.values.sortedByDescending { it.score }
        val top = ranked.firstOrNull() ?: return null

        // Ambiguity guard: if top-2 distinct hosts are virtually tied on a very short query, reduce confidence
        var finalScore = top.score
        val runnerUp = ranked.firstOrNull { it.hostKey != top.hostKey }
        if (runnerUp != null && cleanQuery.length <= 3 && (top.score - runnerUp.score) < 0.06f) {
            finalScore -= 0.14f
        }

        if (finalScore < confidenceThreshold) return null

        return NavigationPrediction(
            url = top.url,
            title = top.title,
            confidence = finalScore.coerceIn(0f, 1f),
            source = top.source,
            reason = top.reason
        )
    }

    private fun scoreCandidate(
        query: String,
        strippedQuery: String,
        url: String,
        title: String,
        isBookmark: Boolean,
        visitedAtMs: Long,
        hostFrequency: Int,
        nowMs: Long
    ): Pair<Float, String>? {
        val cleanUrlLower = url.trim().lowercase(Locale.US)
        val strippedUrl = stripSchemeAndWww(cleanUrlLower)
        val host = BrowserUrlUtils.extractHost(cleanUrlLower).lowercase(Locale.US)
        val titleLower = title.trim().lowercase(Locale.US)

        var baseScore = 0f
        var reason = ""

        when {
            cleanUrlLower == query || strippedUrl.trimEnd('/') == strippedQuery.trimEnd('/') ||
                host == strippedQuery -> {
                baseScore = 0.94f
                reason = "exact_match"
            }
            strippedUrl.startsWith(strippedQuery) || host.startsWith(strippedQuery) -> {
                val coverage = (strippedQuery.length.toFloat() / host.length.coerceAtLeast(1)).coerceIn(0f, 1f)
                baseScore = 0.66f + coverage * 0.24f
                reason = "host_or_url_prefix"
            }
            !strippedQuery.contains(" ") && titleLower.startsWith(strippedQuery) -> {
                val coverage = (strippedQuery.length.toFloat() / titleLower.length.coerceAtLeast(1)).coerceIn(0f, 1f)
                baseScore = 0.62f + coverage * 0.22f
                reason = "title_prefix"
            }
            !strippedQuery.contains(" ") && titleLower.split(' ', '-', '|', ':').any { word ->
                word.startsWith(strippedQuery)
            } -> {
                baseScore = 0.56f
                reason = "title_word_prefix"
            }
            !strippedQuery.contains(" ") && (strippedUrl.contains(strippedQuery) || titleLower.contains(strippedQuery)) -> {
                baseScore = 0.42f
                reason = "substring"
            }
            else -> return null
        }

        val bookmarkBonus = if (isBookmark) 0.10f else 0f
        val frequencyBonus = when {
            hostFrequency >= 5 -> 0.06f
            hostFrequency >= 2 -> 0.03f
            else -> 0f
        }
        val ageMs = (nowMs - visitedAtMs).coerceAtLeast(0L)
        val recencyBonus = when {
            ageMs <= 60 * 60 * 1000L -> 0.06f
            ageMs <= 24 * 60 * 60 * 1000L -> 0.04f
            ageMs <= 7 * 24 * 60 * 60 * 1000L -> 0.02f
            else -> 0f
        }
        val shortQueryPenalty = if (strippedQuery.length == 2 && baseScore < 0.85f) 0.08f else 0f

        val total = (baseScore + bookmarkBonus + frequencyBonus + recencyBonus - shortQueryPenalty)
            .coerceIn(0f, 0.99f)
        return total to reason
    }

    private fun stripSchemeAndWww(value: String): String {
        val noScheme = value
            .removePrefix("https://")
            .removePrefix("http://")
        return noScheme.removePrefix("www.")
    }

    private fun canonicalUrlKey(url: String): String {
        return url.trim().trimEnd('/').lowercase(Locale.US)
    }
}
