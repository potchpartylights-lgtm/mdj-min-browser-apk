package com.mdj.minibrowser.download

import android.net.Uri
import android.util.Log
import java.util.UUID

/**
 * Temporary non-sensitive diagnostic logger for tracing the 9-stage Blob download pipeline.
 * Never logs file contents, Base64 chunk payloads, cookies, credentials, or bridge tokens.
 */
object MdjBlobDiag {
    const val TAG = "MDJ_BLOB_DIAG"

    fun newTraceId(): String = "tr-${UUID.randomUUID().toString().take(8)}"

    fun describeUrl(rawUrl: String?): String {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return "<empty>"
        val lower = trimmed.lowercase()
        if (lower.startsWith("data:")) {
            val header = trimmed.substringBefore(',', "data:").take(64)
            return "$header,<len=${trimmed.length}>"
        }
        if (lower.startsWith("blob:")) {
            val inner = trimmed.removePrefix("blob:").removePrefix("BLOB:")
            val parsed = runCatching { Uri.parse(inner) }.getOrNull()
            val scheme = parsed?.scheme?.takeIf { it.isNotBlank() } ?: "?"
            val host = parsed?.host?.takeIf { it.isNotBlank() } ?: "?"
            return "blob:$scheme://$host/<len=${trimmed.length}>"
        }
        val parsed = runCatching { Uri.parse(trimmed) }.getOrNull()
        val scheme = parsed?.scheme?.takeIf { it.isNotBlank() } ?: "?"
        val host = parsed?.host?.takeIf { it.isNotBlank() } ?: ""
        return if (host.isNotEmpty()) "$scheme://$host" else "$scheme:<len=${trimmed.length}>"
    }

    fun sanitizeDetail(raw: String?): String {
        return raw
            ?.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ")
            ?.trim()
            .orEmpty()
            .take(300)
    }

    fun stage(
        stageNum: Int,
        stageName: String,
        traceId: String? = null,
        transferId: String? = null,
        tabId: String? = null,
        detail: String = ""
    ) {
        val tid = traceId?.takeIf { it.isNotBlank() } ?: "-"
        val xfer = transferId?.takeIf { it.isNotBlank() } ?: "-"
        val tab = tabId?.takeIf { it.isNotBlank() } ?: "-"
        val cleanDetail = sanitizeDetail(detail)
        Log.d(TAG, "[S$stageNum:$stageName] trace=$tid xfer=$xfer tab=$tab $cleanDetail")
    }

    fun warn(
        stageNum: Int,
        stageName: String,
        traceId: String? = null,
        transferId: String? = null,
        tabId: String? = null,
        detail: String = "",
        throwable: Throwable? = null
    ) {
        val tid = traceId?.takeIf { it.isNotBlank() } ?: "-"
        val xfer = transferId?.takeIf { it.isNotBlank() } ?: "-"
        val tab = tabId?.takeIf { it.isNotBlank() } ?: "-"
        val cleanDetail = sanitizeDetail(detail)
        val errInfo = throwable?.let { " err=${it.javaClass.simpleName}:${sanitizeDetail(it.message)}" }.orEmpty()
        Log.w(TAG, "[S$stageNum:$stageName] trace=$tid xfer=$xfer tab=$tab $cleanDetail$errInfo")
    }

    fun error(
        stageNum: Int,
        stageName: String,
        traceId: String? = null,
        transferId: String? = null,
        tabId: String? = null,
        detail: String = "",
        throwable: Throwable? = null
    ) {
        val tid = traceId?.takeIf { it.isNotBlank() } ?: "-"
        val xfer = transferId?.takeIf { it.isNotBlank() } ?: "-"
        val tab = tabId?.takeIf { it.isNotBlank() } ?: "-"
        val cleanDetail = sanitizeDetail(detail)
        val errInfo = throwable?.let { " err=${it.javaClass.simpleName}:${sanitizeDetail(it.message)}" }.orEmpty()
        Log.e(TAG, "[S$stageNum:$stageName] trace=$tid xfer=$xfer tab=$tab $cleanDetail$errInfo")
    }
}
