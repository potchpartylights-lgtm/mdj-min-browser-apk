package com.mdj.minibrowser.performance

import android.content.Context
import android.webkit.CookieManager
import android.webkit.WebResourceResponse
import com.mdj.minibrowser.domain.BrowserUrlUtils
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream

data class HttpFetchRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val connectTimeoutMs: Int = 5_000,
    val readTimeoutMs: Int = 8_000
)

data class HttpFetchResponse(
    val statusCode: Int,
    val reasonPhrase: String = "OK",
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray = ByteArray(0),
    val setCookies: List<String> = emptyList()
)

fun interface HttpTransport {
    fun execute(request: HttpFetchRequest): HttpFetchResponse?
}

interface Clock {
    fun nowMs(): Long
}

object SystemClock : Clock {
    override fun nowMs(): Long = System.currentTimeMillis()
}

data class CacheControlDirectives(
    val noStore: Boolean = false,
    val noCache: Boolean = false,
    val mustRevalidate: Boolean = false,
    val isPrivate: Boolean = false,
    val maxAgeSeconds: Long? = null
)

data class CachedResourceRecord(
    val urlKey: String,
    val url: String,
    val mimeType: String,
    val encoding: String,
    val statusCode: Int,
    val reasonPhrase: String,
    val headers: Map<String, String>,
    val eTag: String?,
    val lastModified: String?,
    val cachedAtMs: Long,
    val expiresAtMs: Long,
    var lastAccessedAtMs: Long,
    val contentLength: Long,
    val fileId: String
)

/**
 * Bounded LRU disk + metadata cache for visited HTTP/HTTPS page resources (HTML, CSS, JS, images, fonts).
 * Serves fresh entries locally and performs conditional ETag / Last-Modified (304 Not Modified)
 * revalidation when stale. Never touches BookmarkEntity records.
 */
class LocalResourceCache(
    context: Context,
    private val metricsTracker: PerformanceMetricsTracker = PerformanceMetricsTracker(),
    private val maxSizeBytes: Long = DEFAULT_MAX_CACHE_BYTES,
    private val maxSingleEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,
    private val httpTransport: HttpTransport = DefaultHttpUrlConnectionTransport,
    private val clock: Clock = SystemClock,
    private val cookieBridge: CookieBridge = AndroidWebViewCookieBridge
) {
    interface CookieBridge {
        fun getCookie(url: String): String?
        fun setCookie(url: String, setCookieHeader: String)
    }

    private val cacheRoot = File(context.applicationContext.cacheDir, CACHE_DIR_NAME)
    private val lock = Any()
    private val enabled = AtomicBoolean(true)

    // True LRU map (accessOrder = true): iterating gives eldest entry first.
    private val lruIndex = LinkedHashMap<String, CachedResourceRecord>(64, 0.75f, true)
    private var totalCachedBytes: Long = 0L

    init {
        loadExistingIndex()
    }

    fun setEnabled(isEnabled: Boolean) {
        enabled.set(isEnabled)
    }

    fun isEnabled(): Boolean = enabled.get()

    fun getCurrentFootprintBytes(): Long = synchronized(lock) { totalCachedBytes }

    fun getEntryCount(): Int = synchronized(lock) { lruIndex.size }

    fun getRecordForUrl(url: String): CachedResourceRecord? = synchronized(lock) {
        lruIndex[canonicalCacheKey(url)]
    }

    /**
     * WebView `shouldInterceptRequest` integration for GET HTTP/HTTPS requests.
     * Returns `null` to let WebView handle redirects, unsupported/streaming requests, or failures natively.
     */
    fun interceptRequest(
        url: String,
        method: String?,
        requestHeaders: Map<String, String>,
        isMainFrame: Boolean
    ): WebResourceResponse? {
        if (!enabled.get()) return null
        if (!method.equals("GET", ignoreCase = true)) return null
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) return null

        val key = canonicalCacheKey(url)
        val hasCachedEntry = synchronized(lock) { lruIndex.containsKey(key) }
        if (!hasCachedEntry && !isEligibleForCachingRequest(url, requestHeaders, isMainFrame)) {
            return null
        }

        val now = clock.nowMs()
        val existing: CachedResourceRecord?
        val existingBody: ByteArray?
        synchronized(lock) {
            val found = lruIndex[key]
            if (found != null) {
                val readBytes = readBodyBytes(found.fileId)
                if (readBytes != null) {
                    found.lastAccessedAtMs = now
                    existing = found
                    existingBody = readBytes
                } else {
                    removeRecordLocked(key, found)
                    existing = null
                    existingBody = null
                }
            } else {
                existing = null
                existingBody = null
            }
        }

        // 1. Fresh cache hit -> serve directly without network
        if (existing != null && existingBody != null && now < existing.expiresAtMs) {
            metricsTracker.recordCacheHitFresh(url = url, bytes = existingBody.size.toLong())
            return toWebResourceResponse(existing, existingBody)
        }

        // 2. Stale cache hit -> conditional revalidation if validators exist, else conditional/normal GET
        if (existing != null && existingBody != null) {
            val outboundHeaders = buildOutboundHeaders(url, requestHeaders).toMutableMap()
            existing.eTag?.takeIf { it.isNotBlank() }?.let { outboundHeaders["If-None-Match"] = it }
            existing.lastModified?.takeIf { it.isNotBlank() }?.let { outboundHeaders["If-Modified-Since"] = it }

            val response = httpTransport.execute(
                HttpFetchRequest(
                    url = url,
                    headers = outboundHeaders
                )
            ) ?: return null

            forwardSetCookies(url, response.setCookies)

            if (response.statusCode == HttpURLConnection.HTTP_NOT_MODIFIED) {
                val mergedHeaders = existing.headers.toMutableMap().apply {
                    response.headers.forEach { (k, v) -> put(k, v) }
                }
                val newCacheControl = parseCacheControl(findHeaderIgnoreCase(mergedHeaders, "cache-control"))
                if (newCacheControl.noStore) {
                    synchronized(lock) {
                        lruIndex[key]?.let { removeRecordLocked(key, it) }
                        updateFootprintMetricLocked()
                    }
                    return toWebResourceResponse(existing, existingBody)
                }
                val updated = existing.copy(
                    headers = mergedHeaders,
                    eTag = findHeaderIgnoreCase(mergedHeaders, "etag") ?: existing.eTag,
                    lastModified = findHeaderIgnoreCase(mergedHeaders, "last-modified") ?: existing.lastModified,
                    cachedAtMs = now,
                    expiresAtMs = computeExpiresAtMs(
                        nowMs = now,
                        headers = mergedHeaders,
                        cacheControl = newCacheControl,
                        mimeType = existing.mimeType
                    ),
                    lastAccessedAtMs = now
                )
                synchronized(lock) {
                    lruIndex[key] = updated
                    writeMeta(updated)
                }
                metricsTracker.recordCacheRevalidated304(
                    url = url,
                    bytes = existingBody.size.toLong()
                )
                return toWebResourceResponse(updated, existingBody)
            }

            if (response.statusCode == HttpURLConnection.HTTP_OK) {
                metricsTracker.recordCacheRevalidated200(url)
                val stored = maybeStoreResponse(url, key, response, now)
                return toWebResourceResponse(
                    record = stored,
                    body = response.body,
                    fallbackHeaders = response.headers,
                    statusCode = response.statusCode,
                    reasonPhrase = response.reasonPhrase
                )
            }

            // Redirect or non-200 error -> fall back cleanly to Chromium WebView handling
            return null
        }

        // 3. Cache miss -> fetch, store if cacheable, and return response
        val outboundHeaders = buildOutboundHeaders(url, requestHeaders)
        val response = httpTransport.execute(
            HttpFetchRequest(
                url = url,
                headers = outboundHeaders
            )
        ) ?: return null

        forwardSetCookies(url, response.setCookies)

        if (response.statusCode != HttpURLConnection.HTTP_OK) {
            // Let WebView handle 3xx redirects, auth challenges, or HTTP error pages natively
            return null
        }

        metricsTracker.recordCacheMiss(url)
        val stored = maybeStoreResponse(url, key, response, now)
        return toWebResourceResponse(
            record = stored,
            body = response.body,
            fallbackHeaders = response.headers,
            statusCode = response.statusCode,
            reasonPhrase = response.reasonPhrase
        )
    }

    fun clearAll() {
        synchronized(lock) {
            lruIndex.clear()
            totalCachedBytes = 0L
            runCatching {
                if (cacheRoot.exists()) {
                    cacheRoot.listFiles()?.forEach { it.delete() }
                }
            }
            metricsTracker.updateCacheStorageFootprint(0L, 0)
        }
    }

    private fun maybeStoreResponse(
        url: String,
        key: String,
        response: HttpFetchResponse,
        nowMs: Long
    ): CachedResourceRecord? {
        val bodySize = response.body.size.toLong()
        if (bodySize <= 0L || bodySize > maxSingleEntryBytes) return null
        if (response.setCookies.isNotEmpty()) {
            // Do not cache responses that mutate session cookies
            return null
        }
        val vary = findHeaderIgnoreCase(response.headers, "vary").orEmpty()
        if (vary.contains("cookie", ignoreCase = true) || vary.contains("authorization", ignoreCase = true)) {
            return null
        }
        val cacheControl = parseCacheControl(findHeaderIgnoreCase(response.headers, "cache-control"))
        if (cacheControl.noStore) {
            return null
        }

        val (mimeType, encoding) = resolveMimeAndEncoding(
            contentType = findHeaderIgnoreCase(response.headers, "content-type"),
            url = url
        )
        val sanitizedHeaders = sanitizeResponseHeaders(response.headers)
        val expiresAtMs = computeExpiresAtMs(
            nowMs = nowMs,
            headers = sanitizedHeaders,
            cacheControl = cacheControl,
            mimeType = mimeType
        )
        val fileId = sha256Hex(key)
        val record = CachedResourceRecord(
            urlKey = key,
            url = url,
            mimeType = mimeType,
            encoding = encoding,
            statusCode = response.statusCode,
            reasonPhrase = response.reasonPhrase.ifBlank { "OK" },
            headers = sanitizedHeaders,
            eTag = findHeaderIgnoreCase(sanitizedHeaders, "etag"),
            lastModified = findHeaderIgnoreCase(sanitizedHeaders, "last-modified"),
            cachedAtMs = nowMs,
            expiresAtMs = expiresAtMs,
            lastAccessedAtMs = nowMs,
            contentLength = bodySize,
            fileId = fileId
        )

        synchronized(lock) {
            if (!cacheRoot.exists()) {
                cacheRoot.mkdirs()
            }
            val prev = lruIndex.remove(key)
            if (prev != null) {
                totalCachedBytes = (totalCachedBytes - prev.contentLength).coerceAtLeast(0L)
            }
            evictIfNeededLocked(requiredAdditionalBytes = bodySize)
            if (writeBodyAndMeta(record, response.body)) {
                lruIndex[key] = record
                totalCachedBytes += bodySize
                updateFootprintMetricLocked()
            }
        }
        return record
    }

    private fun evictIfNeededLocked(requiredAdditionalBytes: Long) {
        if (maxSizeBytes <= 0L) return
        val iterator = lruIndex.entries.iterator()
        while (totalCachedBytes + requiredAdditionalBytes > maxSizeBytes && iterator.hasNext()) {
            val eldest = iterator.next().value
            iterator.remove()
            deleteFilesForId(eldest.fileId)
            totalCachedBytes = (totalCachedBytes - eldest.contentLength).coerceAtLeast(0L)
        }
    }

    private fun removeRecordLocked(key: String, record: CachedResourceRecord) {
        lruIndex.remove(key)
        deleteFilesForId(record.fileId)
        totalCachedBytes = (totalCachedBytes - record.contentLength).coerceAtLeast(0L)
    }

    private fun updateFootprintMetricLocked() {
        metricsTracker.updateCacheStorageFootprint(
            totalBytes = totalCachedBytes,
            entryCount = lruIndex.size
        )
    }

    private fun loadExistingIndex() {
        synchronized(lock) {
            if (!cacheRoot.exists()) return
            val metas = cacheRoot.listFiles { file ->
                file.isFile && file.name.endsWith(META_EXT)
            } ?: return
            val loaded = mutableListOf<CachedResourceRecord>()
            for (metaFile in metas) {
                val record = runCatching { readMeta(metaFile) }.getOrNull()
                val bodyFile = record?.let { File(cacheRoot, "${it.fileId}$BODY_EXT") }
                if (record != null && bodyFile != null && bodyFile.isFile) {
                    loaded.add(record)
                } else {
                    runCatching { metaFile.delete() }
                    bodyFile?.let { runCatching { it.delete() } }
                }
            }
            // Insert oldest-accessed first into access-order LinkedHashMap so LRU order is preserved across restarts
            loaded.sortedBy { it.lastAccessedAtMs }.forEach { rec ->
                lruIndex[rec.urlKey] = rec
                totalCachedBytes += rec.contentLength
            }
            evictIfNeededLocked(requiredAdditionalBytes = 0L)
            updateFootprintMetricLocked()
        }
    }

    private fun readBodyBytes(fileId: String): ByteArray? {
        val bodyFile = File(cacheRoot, "$fileId$BODY_EXT")
        if (!bodyFile.isFile) return null
        return runCatching { bodyFile.readBytes() }.getOrNull()
    }

    private fun writeBodyAndMeta(record: CachedResourceRecord, body: ByteArray): Boolean {
        return runCatching {
            val bodyFile = File(cacheRoot, "${record.fileId}$BODY_EXT")
            bodyFile.writeBytes(body)
            writeMeta(record)
            true
        }.getOrDefault(false)
    }

    private fun writeMeta(record: CachedResourceRecord) {
        if (!cacheRoot.exists()) cacheRoot.mkdirs()
        val headersJson = JSONObject()
        record.headers.forEach { (k, v) -> headersJson.put(k, v) }
        val json = JSONObject().apply {
            put("urlKey", record.urlKey)
            put("url", record.url)
            put("mimeType", record.mimeType)
            put("encoding", record.encoding)
            put("statusCode", record.statusCode)
            put("reasonPhrase", record.reasonPhrase)
            put("headers", headersJson)
            put("eTag", record.eTag ?: "")
            put("lastModified", record.lastModified ?: "")
            put("cachedAtMs", record.cachedAtMs)
            put("expiresAtMs", record.expiresAtMs)
            put("lastAccessedAtMs", record.lastAccessedAtMs)
            put("contentLength", record.contentLength)
            put("fileId", record.fileId)
        }
        File(cacheRoot, "${record.fileId}$META_EXT").writeText(json.toString())
    }

    private fun readMeta(file: File): CachedResourceRecord? {
        val json = JSONObject(file.readText())
        val headersObj = json.optJSONObject("headers")
        val headers = linkedMapOf<String, String>()
        if (headersObj != null) {
            val keys = headersObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                headers[k] = headersObj.optString(k)
            }
        }
        return CachedResourceRecord(
            urlKey = json.getString("urlKey"),
            url = json.getString("url"),
            mimeType = json.optString("mimeType", "application/octet-stream"),
            encoding = json.optString("encoding", "UTF-8"),
            statusCode = json.optInt("statusCode", HttpURLConnection.HTTP_OK),
            reasonPhrase = json.optString("reasonPhrase", "OK"),
            headers = headers,
            eTag = json.optString("eTag").takeIf { it.isNotBlank() },
            lastModified = json.optString("lastModified").takeIf { it.isNotBlank() },
            cachedAtMs = json.optLong("cachedAtMs", 0L),
            expiresAtMs = json.optLong("expiresAtMs", 0L),
            lastAccessedAtMs = json.optLong("lastAccessedAtMs", 0L),
            contentLength = json.optLong("contentLength", 0L),
            fileId = json.getString("fileId")
        )
    }

    private fun deleteFilesForId(fileId: String) {
        runCatching { File(cacheRoot, "$fileId$BODY_EXT").delete() }
        runCatching { File(cacheRoot, "$fileId$META_EXT").delete() }
    }

    private fun toWebResourceResponse(
        record: CachedResourceRecord?,
        body: ByteArray,
        fallbackHeaders: Map<String, String> = emptyMap(),
        statusCode: Int = HttpURLConnection.HTTP_OK,
        reasonPhrase: String = "OK"
    ): WebResourceResponse {
        val headers = record?.headers ?: sanitizeResponseHeaders(fallbackHeaders)
        val mime = record?.mimeType ?: resolveMimeAndEncoding(
            findHeaderIgnoreCase(fallbackHeaders, "content-type"),
            ""
        ).first
        val encoding = record?.encoding ?: resolveMimeAndEncoding(
            findHeaderIgnoreCase(fallbackHeaders, "content-type"),
            ""
        ).second
        val resolvedStatus = (record?.statusCode ?: statusCode).coerceIn(200, 599)
        val resolvedReason = (record?.reasonPhrase ?: reasonPhrase).ifBlank { "OK" }
        return WebResourceResponse(
            mime,
            encoding,
            resolvedStatus,
            resolvedReason,
            headers,
            ByteArrayInputStream(body)
        )
    }

    private fun buildOutboundHeaders(url: String, requestHeaders: Map<String, String>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        requestHeaders.forEach { (k, v) ->
            if (!k.equals("Accept-Encoding", ignoreCase = true)) {
                out[k] = v
            }
        }
        out["Accept-Encoding"] = "gzip"
        if (!out.keys.any { it.equals("Cookie", ignoreCase = true) }) {
            cookieBridge.getCookie(url)?.takeIf { it.isNotBlank() }?.let { cookie ->
                out["Cookie"] = cookie
            }
        }
        return out
    }

    private fun forwardSetCookies(url: String, setCookies: List<String>) {
        if (setCookies.isEmpty()) return
        for (cookie in setCookies) {
            if (cookie.isNotBlank()) {
                cookieBridge.setCookie(url, cookie)
            }
        }
    }

    private fun isEligibleForCachingRequest(
        url: String,
        requestHeaders: Map<String, String>,
        isMainFrame: Boolean
    ): Boolean {
        if (findHeaderIgnoreCase(requestHeaders, "range") != null) return false
        if (findHeaderIgnoreCase(requestHeaders, "authorization") != null) return false
        if (findHeaderIgnoreCase(requestHeaders, "upgrade") != null) return false
        val accept = findHeaderIgnoreCase(requestHeaders, "accept").orEmpty().lowercase(Locale.US)
        if (accept.contains("text/event-stream")) return false
        val lowerPath = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        if (STREAMING_MEDIA_EXTENSIONS.any { lowerPath.endsWith(it) }) return false
        if (isMainFrame) return true
        val fetchDest = findHeaderIgnoreCase(requestHeaders, "sec-fetch-dest").orEmpty().lowercase(Locale.US)
        if (fetchDest in CACHEABLE_FETCH_DESTS) return true
        if (fetchDest == "empty") return false
        return CACHEABLE_STATIC_EXTENSIONS.any { lowerPath.endsWith(it) }
    }

    private fun sanitizeResponseHeaders(headers: Map<String, String>): Map<String, String> {
        val cleaned = linkedMapOf<String, String>()
        headers.forEach { (k, v) ->
            val lower = k.lowercase(Locale.US)
            if (lower !in STRIPPED_RESPONSE_HEADERS && v.isNotBlank()) {
                cleaned[k] = v
            }
        }
        return cleaned
    }

    companion object {
        private const val CACHE_DIR_NAME = "mdj_http_cache"
        private const val META_EXT = ".meta"
        private const val BODY_EXT = ".body"
        const val DEFAULT_MAX_CACHE_BYTES: Long = 32L * 1024L * 1024L // 32 MB
        const val DEFAULT_MAX_ENTRY_BYTES: Long = 4L * 1024L * 1024L // 4 MB
        const val DEFAULT_STATIC_HEURISTIC_TTL_MS: Long = 5L * 60L * 1000L // 5 min

        private val STRIPPED_RESPONSE_HEADERS = setOf(
            "content-encoding",
            "content-length",
            "transfer-encoding",
            "connection",
            "keep-alive",
            "set-cookie"
        )

        private val STREAMING_MEDIA_EXTENSIONS = setOf(
            ".mp4", ".m4v", ".m3u8", ".mpd", ".ts", ".webm", ".mkv", ".avi", ".mov", ".mp3", ".aac", ".ogg"
        )

        private val CACHEABLE_STATIC_EXTENSIONS = setOf(
            ".html", ".htm", ".css", ".js", ".mjs", ".png", ".jpg", ".jpeg", ".webp",
            ".gif", ".svg", ".ico", ".woff", ".woff2", ".ttf", ".otf"
        )

        private val CACHEABLE_FETCH_DESTS = setOf(
            "document", "style", "script", "image", "font", "manifest"
        )

        private val DATE_FORMATS = arrayOf(
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEEE, dd-MMM-yy HH:mm:ss zzz",
            "EEE MMM d HH:mm:ss yyyy"
        )

        fun canonicalCacheKey(rawUrl: String): String {
            return rawUrl.trim().substringBefore('#')
        }

        fun parseCacheControl(header: String?): CacheControlDirectives {
            if (header.isNullOrBlank()) return CacheControlDirectives()
            var noStore = false
            var noCache = false
            var mustRevalidate = false
            var isPrivate = false
            var maxAge: Long? = null
            header.split(',').forEach { token ->
                val part = token.trim().lowercase(Locale.US)
                when {
                    part == "no-store" -> noStore = true
                    part == "no-cache" -> noCache = true
                    part == "must-revalidate" -> mustRevalidate = true
                    part == "private" -> isPrivate = true
                    part.startsWith("max-age=") -> {
                        maxAge = part.substringAfter("max-age=").trim().trim('"').toLongOrNull()
                    }
                }
            }
            return CacheControlDirectives(
                noStore = noStore,
                noCache = noCache,
                mustRevalidate = mustRevalidate,
                isPrivate = isPrivate,
                maxAgeSeconds = maxAge
            )
        }

        fun computeExpiresAtMs(
            nowMs: Long,
            headers: Map<String, String>,
            cacheControl: CacheControlDirectives,
            mimeType: String
        ): Long {
            if (cacheControl.noStore || cacheControl.noCache) return 0L
            val maxAge = cacheControl.maxAgeSeconds
            if (maxAge != null) {
                return if (maxAge <= 0L) 0L else nowMs + maxAge * 1000L
            }
            val expiresHeader = findHeaderIgnoreCase(headers, "expires")
            if (!expiresHeader.isNullOrBlank()) {
                val parsed = parseHttpDateMs(expiresHeader)
                if (parsed != null) return parsed
            }
            val lowerMime = mimeType.lowercase(Locale.US)
            val isStaticAsset = lowerMime.startsWith("image/") ||
                lowerMime.startsWith("font/") ||
                lowerMime == "text/css" ||
                lowerMime.contains("javascript")
            // Static assets get short freshness window; HTML documents revalidate when validators exist
            return if (isStaticAsset) nowMs + DEFAULT_STATIC_HEURISTIC_TTL_MS else 0L
        }

        fun resolveMimeAndEncoding(contentType: String?, url: String): Pair<String, String> {
            val parts = contentType?.split(';')?.map { it.trim() }.orEmpty()
            val rawMime = parts.firstOrNull()?.takeIf { it.contains('/') }
            val mime = rawMime ?: inferMimeFromUrl(url)
            val charset = parts.drop(1)
                .firstOrNull { it.startsWith("charset=", ignoreCase = true) }
                ?.substringAfter('=')
                ?.trim()
                ?.trim('"')
                ?.takeIf { it.isNotBlank() }
                ?: "UTF-8"
            return mime to charset
        }

        private fun inferMimeFromUrl(url: String): String {
            val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
            return when {
                path.endsWith(".css") -> "text/css"
                path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
                path.endsWith(".png") -> "image/png"
                path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
                path.endsWith(".webp") -> "image/webp"
                path.endsWith(".gif") -> "image/gif"
                path.endsWith(".svg") -> "image/svg+xml"
                path.endsWith(".ico") -> "image/x-icon"
                path.endsWith(".woff2") -> "font/woff2"
                path.endsWith(".woff") -> "font/woff"
                path.endsWith(".html") || path.endsWith(".htm") -> "text/html"
                else -> "text/html"
            }
        }

        private fun parseHttpDateMs(raw: String): Long? {
            val clean = raw.trim()
            if (clean == "0" || clean == "-1") return 0L
            for (pattern in DATE_FORMATS) {
                val parsed = runCatching {
                    SimpleDateFormat(pattern, Locale.US).apply {
                        timeZone = TimeZone.getTimeZone("GMT")
                    }.parse(clean)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return null
        }

        private fun findHeaderIgnoreCase(headers: Map<String, String>, target: String): String? {
            headers.forEach { (k, v) ->
                if (k.equals(target, ignoreCase = true)) return v
            }
            return null
        }

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

object AndroidWebViewCookieBridge : LocalResourceCache.CookieBridge {
    override fun getCookie(url: String): String? {
        return runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()
    }

    override fun setCookie(url: String, setCookieHeader: String) {
        runCatching { CookieManager.getInstance().setCookie(url, setCookieHeader) }
    }
}

object DefaultHttpUrlConnectionTransport : HttpTransport {
    override fun execute(request: HttpFetchRequest): HttpFetchResponse? {
        var connection: HttpURLConnection? = null
        return try {
            val urlObj = URL(request.url)
            connection = (urlObj.openConnection() as? HttpURLConnection) ?: return null
            connection.instanceFollowRedirects = false
            connection.requestMethod = "GET"
            connection.connectTimeout = request.connectTimeoutMs
            connection.readTimeout = request.readTimeoutMs
            connection.useCaches = false
            request.headers.forEach { (k, v) ->
                connection.setRequestProperty(k, v)
            }

            val code = connection.responseCode
            val message = connection.responseMessage ?: "OK"
            val headers = linkedMapOf<String, String>()
            val cookies = mutableListOf<String>()
            connection.headerFields.forEach { (key, values) ->
                if (key != null && !values.isNullOrEmpty()) {
                    if (key.equals("Set-Cookie", ignoreCase = true)) {
                        cookies.addAll(values.filterNotNull())
                    } else {
                        headers[key] = values.joinToString(", ")
                    }
                }
            }

            val bodyBytes = if (code == HttpURLConnection.HTTP_NOT_MODIFIED || (code in 300..399)) {
                ByteArray(0)
            } else {
                val rawStream: InputStream? = if (code in 200..299) {
                    connection.inputStream
                } else {
                    connection.errorStream
                }
                if (rawStream == null) {
                    ByteArray(0)
                } else {
                    val encoding = connection.contentEncoding.orEmpty()
                    val decoded = if (encoding.equals("gzip", ignoreCase = true)) {
                        GZIPInputStream(rawStream)
                    } else {
                        rawStream
                    }
                    readBoundedBytes(decoded, LocalResourceCache.DEFAULT_MAX_ENTRY_BYTES.toInt())
                        ?: return null
                }
            }

            HttpFetchResponse(
                statusCode = code,
                reasonPhrase = message,
                headers = headers,
                body = bodyBytes,
                setCookies = cookies
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    return null
                }
                out.write(buf, 0, read)
            }
            out.toByteArray()
        }
    }
}
