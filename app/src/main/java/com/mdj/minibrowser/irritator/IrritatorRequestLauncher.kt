package com.mdj.minibrowser.irritator

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

sealed interface ExternalLaunchResult {
    data class Launched(val intent: Intent, val requestId: String, val messageBody: String) : ExternalLaunchResult
    data class Unavailable(val errorMessage: String) : ExternalLaunchResult
}

/**
 * Prepares and launches independent Email (ACTION_SENDTO + mailto) and WhatsApp
 * code-request intents without sending automatically or altering IRRITATOR lock state.
 */
object IrritatorRequestLauncher {

    private val WHATSAPP_PACKAGES = listOf("com.whatsapp", "com.whatsapp.w4b")

    fun createEmailRequestIntent(
        context: Context,
        stage: Int,
        nowMillis: Long = System.currentTimeMillis(),
        requestId: String = IrritatorConfig.generateRequestId(stage)
    ): Triple<Intent, String, String> {
        val subject = IrritatorConfig.buildEmailSubject(stage)
        val body = IrritatorConfig.buildRequestMessageBody(
            context = context,
            stage = stage,
            nowMillis = nowMillis,
            requestId = requestId
        )
        val mailtoUri = IrritatorConfig.buildMailtoUri(subject = subject, body = body)
        val intent = Intent(Intent.ACTION_SENDTO, mailtoUri).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(IrritatorConfig.DESTINATION_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return Triple(intent, requestId, body)
    }

    fun launchEmailRequest(
        context: Context,
        stage: Int,
        nowMillis: Long = System.currentTimeMillis(),
        requestId: String = IrritatorConfig.generateRequestId(stage)
    ): ExternalLaunchResult {
        val (intent, resolvedId, body) = createEmailRequestIntent(context, stage, nowMillis, requestId)
        val pm = context.packageManager
        val resolved = intent.resolveActivity(pm)
        if (resolved == null) {
            return ExternalLaunchResult.Unavailable(
                "No compatible email app is installed on this device. Please install an email app or use WhatsApp."
            )
        }
        return try {
            context.startActivity(intent)
            ExternalLaunchResult.Launched(intent = intent, requestId = resolvedId, messageBody = body)
        } catch (_: ActivityNotFoundException) {
            ExternalLaunchResult.Unavailable(
                "No compatible email app is available to handle this request."
            )
        } catch (_: SecurityException) {
            ExternalLaunchResult.Unavailable(
                "Unable to open your email application on this device."
            )
        }
    }

    fun createWhatsAppRequestIntent(
        context: Context,
        stage: Int,
        nowMillis: Long = System.currentTimeMillis(),
        requestId: String = IrritatorConfig.generateRequestId(stage)
    ): Triple<Intent, String, String> {
        val body = IrritatorConfig.buildRequestMessageBody(
            context = context,
            stage = stage,
            nowMillis = nowMillis,
            requestId = requestId
        )
        val waUri = IrritatorConfig.buildWhatsAppUri(body)
        val intent = Intent(Intent.ACTION_VIEW, waUri)
        return Triple(intent, requestId, body)
    }

    fun launchWhatsAppRequest(
        context: Context,
        stage: Int,
        nowMillis: Long = System.currentTimeMillis(),
        requestId: String = IrritatorConfig.generateRequestId(stage)
    ): ExternalLaunchResult {
        val (baseIntent, resolvedId, body) = createWhatsAppRequestIntent(context, stage, nowMillis, requestId)
        val pm = context.packageManager

        val targetPackage = WHATSAPP_PACKAGES.firstOrNull { pkg ->
            isPackageInstalled(pm, pkg) &&
                Intent(baseIntent).setPackage(pkg).resolveActivity(pm) != null
        }

        if (targetPackage != null) {
            val targetedIntent = Intent(baseIntent).setPackage(targetPackage)
            return try {
                context.startActivity(targetedIntent)
                ExternalLaunchResult.Launched(
                    intent = targetedIntent,
                    requestId = resolvedId,
                    messageBody = body
                )
            } catch (_: ActivityNotFoundException) {
                ExternalLaunchResult.Unavailable(
                    "WhatsApp could not be opened on this device. Please use Email instead."
                )
            } catch (_: SecurityException) {
                ExternalLaunchResult.Unavailable(
                    "Unable to launch WhatsApp on this device."
                )
            }
        }

        // Also check if another non-browser handler explicitly supports whatsapp:// or wa.me
        val whatsappSchemeUri = Uri.parse(
            "whatsapp://send?phone=${IrritatorConfig.whatsappDigitsNumber()}&text=${Uri.encode(body)}"
        )
        val schemeIntent = Intent(Intent.ACTION_VIEW, whatsappSchemeUri)
        val resolvedScheme = schemeIntent.resolveActivity(pm)
        if (resolvedScheme != null && resolvedScheme.packageName != context.packageName) {
            return try {
                context.startActivity(schemeIntent)
                ExternalLaunchResult.Launched(
                    intent = schemeIntent,
                    requestId = resolvedId,
                    messageBody = body
                )
            } catch (_: ActivityNotFoundException) {
                ExternalLaunchResult.Unavailable(
                    "WhatsApp is not installed on this device. Please install WhatsApp or use Email to request your code."
                )
            }
        }

        return ExternalLaunchResult.Unavailable(
            "WhatsApp is not installed on this device. Please install WhatsApp or use Email to request your code."
        )
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
