package com.mdj.minibrowser.domain

import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class BrowsingViewMode(val label: String) {
    AUTOMATIC("Auto"),
    MOBILE("Mobile"),
    DESKTOP("Desktop");

    companion object {
        fun fromName(raw: String?): BrowsingViewMode? {
            return entries.firstOrNull { it.name == raw }
        }
    }
}

enum class BrowserOverlay {
    NONE,
    TAB_SWITCHER,
    BOOKMARKS,
    HISTORY,
    DOWNLOADS,
    MENU,
    SECURITY_SETTINGS,
    STORAGE_SETTINGS,
    SHORTCUT_SETTINGS,
    PASSWORD_MANAGER
}

enum class InternalFileViewerKind(val label: String) {
    PDF("PDF Document"),
    HTML("HTML Document"),
    IMAGE("Image"),
    TEXT("Text / Document"),
    MEDIA("Audio / Video"),
    UNSUPPORTED("External App Required")
}

enum class FileExplorerSection {
    DOWNLOADS,
    FOLDERS
}

enum class FileExplorerSortOrder(val label: String) {
    DATE_DESC("Newest"),
    NAME_ASC("Name A–Z"),
    SIZE_DESC("Largest")
}

data class ExplorerLocationShortcut(
    val id: String,
    val label: String,
    val pathOrUri: String,
    val isSdCard: Boolean = false,
    val isSafTree: Boolean = false
)

data class ExplorerEntry(
    val id: String,
    val name: String,
    val isDirectory: Boolean,
    val uriString: String,
    val filePath: String? = null,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val folderLabel: String = "",
    val folderPathOrUri: String = "",
    val sourceUrl: String = "",
    val recordId: Long? = null,
    val childCount: Int? = null
)

data class InternalFilePreviewState(
    val fileName: String,
    val uriString: String,
    val mimeType: String,
    val sizeBytes: Long,
    val downloadedAt: Long,
    val folderLabel: String,
    val folderPathOrUri: String = "",
    val viewerKind: InternalFileViewerKind,
    val textContent: String? = null,
    val isTruncatedText: Boolean = false,
    val htmlContent: String? = null,
    val pdfPageCount: Int = 0,
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

data class FileExplorerUiState(
    val activeSection: FileExplorerSection = FileExplorerSection.DOWNLOADS,
    val currentLocationLabel: String = "Device Downloads",
    val currentLocationPathOrUri: String = "",
    val rootLocationPathOrUri: String = "",
    val canNavigateUp: Boolean = false,
    val navigationHistory: List<Pair<String, String>> = emptyList(),
    val locationShortcuts: List<ExplorerLocationShortcut> = emptyList(),
    val folderEntries: List<ExplorerEntry> = emptyList(),
    val deviceDownloadEntries: List<ExplorerEntry> = emptyList(),
    val sortOrder: FileExplorerSortOrder = FileExplorerSortOrder.DATE_DESC,
    val searchQuery: String = "",
    val selectionMode: Boolean = false,
    val selectedEntryIds: Set<String> = emptySet(),
    val isLoadingFolder: Boolean = false,
    val folderErrorMessage: String? = null
)

data class SavedCredentialSummary(
    val id: Long,
    val host: String,
    val registrableDomain: String,
    val originUrl: String,
    val username: String,
    val isHttps: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val lastUsedAt: Long
)

enum class BiometricCapabilityStatus {
    AVAILABLE,
    NONE_ENROLLED,
    UNAVAILABLE
}

enum class DownloadMode {
    ASK_FILE_PICKER,
    SYSTEM_DOWNLOADS,
    CUSTOM_FOLDER
}

data class LinkContextMenuTarget(
    val url: String,
    val title: String? = null,
    val isImage: Boolean = false
)

data class WebPageError(
    val title: String,
    val description: String,
    val failingUrl: String,
    val isSslError: Boolean = false,
    val canAutoFallbackToHttp: Boolean = false,
    val alternateUrl: String? = null,
    val alternateActionLabel: String? = null
)

enum class ShortcutActionType(val label: String, val defaultBadge: String) {
    OPEN_URL("Website URL", "WEB"),
    OPEN_BOOKMARKS("Bookmarks", "BM"),
    OPEN_HISTORY("History", "HIS"),
    OPEN_DOWNLOADS("Downloads", "DL"),
    OPEN_SECURITY("Security & Lock", "SEC"),
    OPEN_STORAGE("Storage & SD Card", "SD"),
    NEW_TAB("New Tab", "+");

    companion object {
        fun fromName(raw: String?): ShortcutActionType {
            return entries.firstOrNull { it.name == raw } ?: OPEN_URL
        }
    }
}

data class WebsiteShortcut(
    val id: String,
    val title: String,
    val url: String,
    val badgeText: String,
    val accentHex: Long,
    val actionType: ShortcutActionType = ShortcutActionType.OPEN_URL,
    val position: Int = 0
)

enum class DownloadTransferStatus {
    IN_PROGRESS,
    PAUSED,
    WAITING_FOR_CONNECTION,
    RETRYING,
    CANCELED,
    COMPLETED,
    FAILED;

    val isRecoveringOrActive: Boolean
        get() = this == IN_PROGRESS || this == WAITING_FOR_CONNECTION || this == RETRYING

    val isInQueue: Boolean
        get() = this == IN_PROGRESS ||
            this == PAUSED ||
            this == WAITING_FOR_CONNECTION ||
            this == RETRYING
}

data class DownloadTransferState(
    val id: String,
    val fileName: String,
    val url: String,
    val mimeType: String,
    val destinationLabel: String,
    val folderPathOrUri: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val speedBytesPerSec: Long = 0L,
    val startedAtMillis: Long = System.currentTimeMillis(),
    val status: DownloadTransferStatus = DownloadTransferStatus.IN_PROGRESS,
    val savedUriString: String? = null,
    val stagedUriString: String? = null,
    val eTagOrLastModified: String? = null,
    val canResumePartial: Boolean = false,
    val retryAttempt: Int = 0,
    val maxRetryAttempts: Int = 3,
    val errorMessage: String? = null
) {
    val progressFraction: Float?
        get() = if (totalBytes > 0L) {
            (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

data class BrowserTabState(
    val id: String,
    val title: String = "New Tab",
    val url: String = BrowserUrlUtils.HOME_URL,
    val isHomePage: Boolean = true,
    val canForwardToWebFromHome: Boolean = false,
    val canGoBackInWebView: Boolean = false,
    val canGoForwardInWebView: Boolean = false,
    val isLoading: Boolean = false,
    val progress: Float = 0f,
    val error: WebPageError? = null,
    val isSecure: Boolean = false,
    val blockedAdsCount: Int = 0,
    val browsingModeOverride: BrowsingViewMode? = null
) {
    val canGoBack: Boolean
        get() = if (isHomePage) false else canGoBackInWebView

    val canGoForward: Boolean
        get() = if (isHomePage) canForwardToWebFromHome else canGoForwardInWebView

    fun effectiveBrowsingMode(defaultMode: BrowsingViewMode): BrowsingViewMode {
        return browsingModeOverride ?: defaultMode
    }

    fun resolveDesktopMode(
        defaultMode: BrowsingViewMode,
        autoPrefersDesktop: Boolean
    ): Boolean {
        return when (effectiveBrowsingMode(defaultMode)) {
            BrowsingViewMode.DESKTOP -> true
            BrowsingViewMode.MOBILE -> false
            BrowsingViewMode.AUTOMATIC -> autoPrefersDesktop
        }
    }
}

object BrowserUrlUtils {
    const val HOME_URL = "about:mdj-home"
    private const val GOOGLE_SEARCH_PREFIX = "https://www.google.com/search?q="

    private val domainPattern = Regex(
        pattern = "^([a-zA-Z0-9-]+\\.)+[a-zA-Z]{2,}(:\\d{1,5})?([/?#].*)?$"
    )
    private val ipPattern = Regex(
        pattern = "^(\\d{1,3}\\.){3}\\d{1,3}(:\\d{1,5})?([/?#].*)?$"
    )
    private val localhostPattern = Regex(
        pattern = "^localhost(:\\d{1,5})?([/?#].*)?$",
        option = RegexOption.IGNORE_CASE
    )

    fun resolveInput(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.equals(HOME_URL, ignoreCase = true)) {
            return HOME_URL
        }
        val lower = trimmed.lowercase()
        if (lower.startsWith("https://")) {
            return "https://" + trimmed.substring(8)
        }
        if (lower.startsWith("http://")) {
            return "http://" + trimmed.substring(7)
        }
        if (!trimmed.contains(" ") && (
                domainPattern.matches(trimmed) ||
                    ipPattern.matches(trimmed) ||
                    localhostPattern.matches(trimmed)
                )
        ) {
            return "https://$trimmed"
        }
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        return "$GOOGLE_SEARCH_PREFIX$encoded"
    }

    fun isSchemelessWebInput(rawInput: String): Boolean {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty() || trimmed.equals(HOME_URL, ignoreCase = true)) return false
        val lower = trimmed.lowercase()
        if (lower.startsWith("http://") || lower.startsWith("https://")) return false
        return !trimmed.contains(" ") && (
            domainPattern.matches(trimmed) ||
                ipPattern.matches(trimmed) ||
                localhostPattern.matches(trimmed)
            )
    }

    fun toHttpFallbackUrl(url: String?): String? {
        val trimmed = url?.trim() ?: return null
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        return "http://" + trimmed.substring(8)
    }

    fun toWithoutWwwUrl(url: String?): String? {
        val trimmed = url?.trim() ?: return null
        if (!isAllowedWebUrl(trimmed)) return null
        return try {
            val uri = URI(trimmed)
            val host = uri.host ?: return null
            if (!host.startsWith("www.", ignoreCase = true)) return null
            val strippedHost = host.substring(4)
            if (strippedHost.isBlank()) return null
            val authority = buildString {
                if (!uri.userInfo.isNullOrBlank()) append(uri.userInfo).append('@')
                append(strippedHost)
                if (uri.port != -1) append(':').append(uri.port)
            }
            URI(
                uri.scheme,
                authority,
                uri.rawPath,
                uri.rawQuery,
                uri.rawFragment
            ).toString()
        } catch (_: Exception) {
            val schemeIdx = trimmed.indexOf("://")
            if (schemeIdx == -1) return null
            val prefix = trimmed.substring(0, schemeIdx + 3)
            val rest = trimmed.substring(schemeIdx + 3)
            if (rest.startsWith("www.", ignoreCase = true)) {
                prefix + rest.substring(4)
            } else {
                null
            }
        }
    }

    fun extractIntentFallbackUrl(intentUrl: String?): String? {
        val raw = intentUrl?.trim() ?: return null
        if (!raw.startsWith("intent://", ignoreCase = true)) return null
        val fragmentIdx = raw.indexOf("#Intent;")
        if (fragmentIdx == -1) return null
        val params = raw.substring(fragmentIdx + "#Intent;".length).split(';')
        val encodedFallback = params.firstOrNull {
            it.startsWith("S.browser_fallback_url=", ignoreCase = true)
        }?.substringAfter('=') ?: return null
        val decoded = try {
            java.net.URLDecoder.decode(encodedFallback, StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            encodedFallback
        }
        return decoded.takeIf { isAllowedWebUrl(it) }
    }

    fun isAllowedWebUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    fun isExternalSafeScheme(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        return lower.startsWith("mailto:") ||
            lower.startsWith("tel:") ||
            lower.startsWith("sms:")
    }

    fun isHttps(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return url.trim().lowercase().startsWith("https://")
    }

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank() || url == HOME_URL) return "MDJ Home"
        return try {
            val host = URI(url).host
            if (host.isNullOrBlank()) url else host.removePrefix("www.")
        } catch (_: Exception) {
            url
        }
    }

    fun isRecordableHistoryUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        if (lower == HOME_URL || lower == "about:blank") return false
        return lower.startsWith("https://") || lower.startsWith("http://")
    }

    fun defaultShortcuts(): List<WebsiteShortcut> = listOf(
        WebsiteShortcut(
            id = "google",
            title = "Google",
            url = "https://www.google.com",
            badgeText = "G",
            accentHex = 0xFF38BDF8
        ),
        WebsiteShortcut(
            id = "wikipedia",
            title = "Wikipedia",
            url = "https://en.m.wikipedia.org",
            badgeText = "W",
            accentHex = 0xFF94A3B8
        ),
        WebsiteShortcut(
            id = "github",
            title = "GitHub",
            url = "https://github.com",
            badgeText = "GH",
            accentHex = 0xFF818CF8
        ),
        WebsiteShortcut(
            id = "youtube",
            title = "YouTube",
            url = "https://m.youtube.com",
            badgeText = "YT",
            accentHex = 0xFFF43F5E
        ),
        WebsiteShortcut(
            id = "duckduckgo",
            title = "DuckDuckGo",
            url = "https://duckduckgo.com",
            badgeText = "D",
            accentHex = 0xFFFB923C
        ),
        WebsiteShortcut(
            id = "reddit",
            title = "Reddit",
            url = "https://www.reddit.com",
            badgeText = "R",
            accentHex = 0xFFF97316
        ),
        WebsiteShortcut(
            id = "bbc",
            title = "BBC News",
            url = "https://www.bbc.com/news",
            badgeText = "BBC",
            accentHex = 0xFFEF4444
        ),
        WebsiteShortcut(
            id = "mdn",
            title = "MDN Docs",
            url = "https://developer.mozilla.org",
            badgeText = "M",
            accentHex = 0xFF2DD4BF
        )
    )
}
