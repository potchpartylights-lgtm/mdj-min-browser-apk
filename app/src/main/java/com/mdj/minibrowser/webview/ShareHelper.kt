package com.mdj.minibrowser.webview

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import java.net.URI
import java.util.Locale

sealed interface IncomingLinkResult {
    data object None : IncomingLinkResult
    data class ValidUrl(val url: String) : IncomingLinkResult
    data object InvalidOrUnsupported : IncomingLinkResult
}

object BrowserShareHelper {

    private val urlInTextRegex = Regex(
        pattern = """https?://[^\s<>"'`]+""",
        option = RegexOption.IGNORE_CASE
    )
    private val domainOrIpHostRegex = Regex(
        pattern = """^(localhost|(\d{1,3}\.){3}\d{1,3}|([a-zA-Z0-9-]+\.)+[a-zA-Z]{2,}|\[[0-9a-fA-F:]+])$"""
    )

    fun shareLink(context: Context, url: String, title: String? = null): Boolean {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return false

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, cleanUrl)
            if (!title.isNullOrBlank()) {
                putExtra(Intent.EXTRA_SUBJECT, title.trim())
                putExtra(Intent.EXTRA_TITLE, title.trim())
            }
        }
        val chooser = Intent.createChooser(sendIntent, "Share link").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(chooser)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    fun copyLink(context: Context, url: String): Boolean {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return false
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText("Link", cleanUrl))
        return true
    }

    fun extractIncomingLink(intent: Intent?): IncomingLinkResult {
        if (intent == null) return IncomingLinkResult.None
        if ((intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) {
            return IncomingLinkResult.None
        }

        return when (intent.action) {
            Intent.ACTION_VIEW -> {
                val dataUrl = intent.data?.toString() ?: intent.dataString
                val validatedData = validateExactWebUrl(dataUrl)
                if (validatedData != null) {
                    IncomingLinkResult.ValidUrl(validatedData)
                } else {
                    val fallbackTextUrl = extractValidWebUrlFromText(
                        intent.getStringExtra(Intent.EXTRA_TEXT)
                    )
                    if (fallbackTextUrl != null) {
                        IncomingLinkResult.ValidUrl(fallbackTextUrl)
                    } else {
                        IncomingLinkResult.InvalidOrUnsupported
                    }
                }
            }

            Intent.ACTION_SEND -> {
                val extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                val clipText = readFirstClipText(intent)
                val subjectText = intent.getStringExtra(Intent.EXTRA_SUBJECT)
                val extracted = extractValidWebUrlFromText(extraText)
                    ?: extractValidWebUrlFromText(clipText)
                    ?: extractValidWebUrlFromText(subjectText)
                if (extracted != null) {
                    IncomingLinkResult.ValidUrl(extracted)
                } else {
                    IncomingLinkResult.InvalidOrUnsupported
                }
            }

            else -> IncomingLinkResult.None
        }
    }

    fun extractValidWebUrlFromText(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val trimmed = rawText.trim()
        validateExactWebUrl(trimmed)?.let { return it }

        val matches = urlInTextRegex.findAll(trimmed)
        for (match in matches) {
            val cleaned = trimTrailingUrlPunctuation(match.value)
            validateExactWebUrl(cleaned)?.let { return it }
        }
        return null
    }

    fun validateExactWebUrl(candidate: String?): String? {
        if (candidate.isNullOrBlank()) return null
        val trimmed = candidate.trim()
        if (trimmed.any { it.isWhitespace() }) return null
        val lower = trimmed.lowercase(Locale.US)
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return null

        return try {
            val normalizedScheme = if (lower.startsWith("https://")) {
                "https://" + trimmed.substring(8)
            } else {
                "http://" + trimmed.substring(7)
            }
            val parsedHost = try {
                val uri = URI(normalizedScheme)
                val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
                if (scheme != "http" && scheme != "https") return null
                uri.host
            } catch (_: Exception) {
                val androidUri = android.net.Uri.parse(normalizedScheme)
                val scheme = androidUri.scheme?.lowercase(Locale.US) ?: return null
                if (scheme != "http" && scheme != "https") return null
                androidUri.host
            }
            val host = parsedHost?.trim()?.trimEnd('.') ?: return null
            if (host.isEmpty() || !domainOrIpHostRegex.matches(host)) return null
            normalizedScheme
        } catch (_: Exception) {
            null
        }
    }

    private fun readFirstClipText(intent: Intent): String? {
        val clip = intent.clipData ?: return null
        if (clip.itemCount <= 0) return null
        for (i in 0 until clip.itemCount) {
            val item = clip.getItemAt(i) ?: continue
            val text = item.text?.toString() ?: item.uri?.toString()
            if (!text.isNullOrBlank()) return text
        }
        return null
    }

    private fun trimTrailingUrlPunctuation(raw: String): String {
        var result = raw
        val trailingChars = setOf('.', ',', ';', ':', '!', '?', '"', '\'', ']', '}')
        while (result.isNotEmpty()) {
            val last = result.last()
            if (last in trailingChars) {
                result = result.dropLast(1)
            } else if (last == ')') {
                val openCount = result.count { it == '(' }
                val closeCount = result.count { it == ')' }
                if (closeCount > openCount) {
                    result = result.dropLast(1)
                } else {
                    break
                }
            } else {
                break
            }
        }
        return result
    }
}
