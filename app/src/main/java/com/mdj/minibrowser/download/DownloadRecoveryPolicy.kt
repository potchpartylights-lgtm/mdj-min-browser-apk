package com.mdj.minibrowser.download

import java.io.EOFException
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.MalformedURLException
import java.net.ProtocolException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

class DownloadHttpException(
    val statusCode: Int,
    message: String = "Server returned HTTP $statusCode"
) : IOException(message)

class NetworkLostException(
    message: String = "Internet connection lost"
) : IOException(message)

sealed interface DownloadFailureClassification {
    val reason: String

    data class Transient(
        override val reason: String,
        val causedByOffline: Boolean = false
    ) : DownloadFailureClassification

    data class Permanent(
        override val reason: String
    ) : DownloadFailureClassification
}

object DownloadRecoveryPolicy {
    const val MAX_AUTO_RETRY_ATTEMPTS = 3
    const val FAILURE_AFTER_RETRIES_MESSAGE = "Download failed after 3 automatic retry attempts."
    val DEFAULT_RETRY_DELAYS_MS = longArrayOf(2_000L, 4_000L, 8_000L)

    fun retryDelayMillisForAttempt(
        attemptNumber: Int,
        schedule: LongArray = DEFAULT_RETRY_DELAYS_MS
    ): Long {
        if (schedule.isEmpty()) return 2_000L
        val idx = (attemptNumber - 1).coerceIn(0, schedule.lastIndex)
        return schedule[idx]
    }

    fun classifyFailure(
        error: Throwable,
        isNetworkOnline: Boolean
    ): DownloadFailureClassification {
        if (error is NetworkLostException) {
            return DownloadFailureClassification.Transient(
                reason = error.message ?: "Internet connection lost",
                causedByOffline = true
            )
        }

        if (error is DownloadHttpException) {
            val code = error.statusCode
            return if (code == 408 || code == 425 || code == 429 || code in 500..599) {
                DownloadFailureClassification.Transient(
                    reason = "Temporary server error (HTTP $code)",
                    causedByOffline = !isNetworkOnline
                )
            } else {
                DownloadFailureClassification.Permanent(
                    reason = "Resource unavailable (HTTP $code)"
                )
            }
        }

        if (error is SecurityException ||
            error is IllegalArgumentException ||
            error is MalformedURLException ||
            error is FileNotFoundException ||
            error is BlobTransferException
        ) {
            return DownloadFailureClassification.Permanent(
                reason = error.message ?: "Download cannot proceed"
            )
        }

        val msg = error.message.orEmpty()
        if (msg.contains("Storage access denied", ignoreCase = true) ||
            msg.contains("Storage permission", ignoreCase = true) ||
            msg.contains("Unable to access folder", ignoreCase = true) ||
            msg.contains("Could not create file", ignoreCase = true) ||
            msg.contains("SD card permission is unavailable", ignoreCase = true) ||
            msg.contains("Unsupported download URL", ignoreCase = true) ||
            msg.contains("Blocked redirect", ignoreCase = true) ||
            msg.contains("Too many redirects", ignoreCase = true) ||
            msg.contains("Invalid data URL", ignoreCase = true) ||
            msg.contains("blob download", ignoreCase = true)
        ) {
            return DownloadFailureClassification.Permanent(msg.ifBlank { "Download error" })
        }

        if (!isNetworkOnline) {
            return DownloadFailureClassification.Transient(
                reason = "Internet connection lost",
                causedByOffline = true
            )
        }

        if (error is UnknownHostException ||
            error is ConnectException ||
            error is SocketTimeoutException ||
            error is SocketException ||
            error is InterruptedIOException ||
            error is EOFException ||
            error is SSLException ||
            error is ProtocolException ||
            error is IOException
        ) {
            return DownloadFailureClassification.Transient(
                reason = msg.ifBlank { "Network connection interrupted" },
                causedByOffline = false
            )
        }

        return DownloadFailureClassification.Permanent(
            reason = msg.ifBlank { "Download failed" }
        )
    }
}
