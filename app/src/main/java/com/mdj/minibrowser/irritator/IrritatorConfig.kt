package com.mdj.minibrowser.irritator

import android.content.Context
import android.net.Uri
import android.os.Build
import com.mdj.minibrowser.BuildConfig
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/**
 * Central configuration for the IRRITATOR system.
 * Access codes are stored exclusively as salted SHA-256 digests and verified in constant time.
 */
object IrritatorConfig {

    const val TITLE = "IRRITATOR"

    const val TOTAL_STAGES = 6
    const val MONTHS_PER_STAGE = 3

    const val LAUNCH_COUNTDOWN_SECONDS = 20
    const val INTERRUPTION_DISPLAY_SECONDS = 20

    const val DESTINATION_EMAIL = "mdjdevelopingteam@gmail.com"
    const val WHATSAPP_DESTINATION_NUMBER = "+27825791103"

    const val CUSTOM_MESSAGE =
        "I am in the mood to irritate you.\n" +
            "There is a way for you to stop me.\n" +
            "☕ Buy me a coffee!!! ☕"

    private data class CodeCredential(
        val saltHex: String,
        val expectedSha256Hex: String
    )

    private val stageCredentials: Map<Int, CodeCredential> = mapOf(
        1 to CodeCredential(
            saltHex = "56b75038b42bcc85dbf5291b71cb9536",
            expectedSha256Hex = "28c0ebfa71a71c231eb0cd3469196c98bba94cb432e18669544c7fddfecec1a0"
        ),
        2 to CodeCredential(
            saltHex = "19235fce292fa8d055211c24b2a6807f",
            expectedSha256Hex = "5b57ffa53c147754b44454aba6b46c4fd6058b2ca266c28bac9a781c99299e67"
        ),
        3 to CodeCredential(
            saltHex = "8151a54e4a17b8f5ae3c942995210120",
            expectedSha256Hex = "6c6b5fe1f58419a2a2fe91658b2c23dab75f43167dc5b22ab79e3d19f13b4195"
        ),
        4 to CodeCredential(
            saltHex = "ffbc771ba14a6b57b18d0f5dcdb4aeb3",
            expectedSha256Hex = "051744ccdaf174263a11a6446e99618290f4b7bcb50ea7c5509c3530f2deebfe"
        ),
        5 to CodeCredential(
            saltHex = "670d44c0911afa972bf61de00bae4a00",
            expectedSha256Hex = "fc3137b487b17aa9c94e34b6f3a77225778588007fe18a87d9c288333e8ecd79"
        ),
        6 to CodeCredential(
            saltHex = "7c41bdf35fc24db340cf762f709b7227",
            expectedSha256Hex = "62234ad2edfa4755402d7381eea3136805d91cc733db3035e5d8093033c5a0b0"
        )
    )

    private val masterOverrideCredential = CodeCredential(
        saltHex = "2870ac2df576cfc02b8faf875855acfe",
        expectedSha256Hex = "81770429e4efac268b0fea65b0234d7a0bf062c0f99b1e156945cacfb703a732"
    )

    fun isMasterOverrideCode(rawInput: String): Boolean {
        val candidate = rawInput.trim()
        if (candidate.isEmpty()) return false
        return verifySaltedDigest(candidate, masterOverrideCredential)
    }

    fun isStageCode(stage: Int, rawInput: String): Boolean {
        val candidate = rawInput.trim()
        if (candidate.isEmpty()) return false
        val credential = stageCredentials[stage] ?: return false
        return verifySaltedDigest(candidate, credential)
    }

    private fun verifySaltedDigest(candidate: String, credential: CodeCredential): Boolean {
        val payload = "${credential.saltHex}:$candidate".toByteArray(Charsets.UTF_8)
        val actualDigest = MessageDigest.getInstance("SHA-256").digest(payload)
        val expectedDigest = hexToBytes(credential.expectedSha256Hex)
        return MessageDigest.isEqual(actualDigest, expectedDigest)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length
        val out = ByteArray(len / 2)
        var i = 0
        while (i < len) {
            out[i / 2] = ((Character.digit(hex[i], 16) shl 4) + Character.digit(hex[i + 1], 16)).toByte()
            i += 2
        }
        return out
    }

    fun formatStageLabel(stage: Int): String {
        return when (stage) {
            1 -> "STAGE 1"
            2 -> "STAGE 2"
            3 -> "STAGE 3"
            4 -> "STAGE 4"
            5 -> "STAGE 5"
            6 -> "STAGE 6 — SIX"
            else -> "STAGE $stage"
        }
    }

    fun buildEmailSubject(stage: Int): String {
        return "IRRITATOR – CODE REQUEST – STAGE $stage"
    }

    fun buildRequestMessageBody(
        stage: Int,
        deviceModel: String,
        appVersion: String,
        requestDateTime: String,
        requestId: String
    ): String {
        return buildString {
            appendLine("IRRITATOR CODE REQUEST")
            appendLine()
            appendLine("Please provide the access code required to unlock the current IRRITATOR stage.")
            appendLine()
            appendLine("Application: IRRITATOR")
            appendLine("Current stage: $stage")
            appendLine("Device model: $deviceModel")
            appendLine("Application version: $appVersion")
            appendLine("Request date and time: $requestDateTime")
            appendLine("Request identification: $requestId")
            appendLine()
            append("Please provide the applicable access code.")
        }
    }

    fun buildRequestMessageBody(
        context: Context,
        stage: Int,
        nowMillis: Long = System.currentTimeMillis(),
        requestId: String = generateRequestId(stage)
    ): String {
        return buildRequestMessageBody(
            stage = stage,
            deviceModel = resolveDeviceModel(),
            appVersion = resolveAppVersion(context),
            requestDateTime = formatDateTime(nowMillis),
            requestId = requestId
        )
    }

    fun resolveDeviceModel(): String {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return when {
            manufacturer.isEmpty() && model.isEmpty() -> "Android Device"
            manufacturer.isEmpty() -> model
            model.isEmpty() -> manufacturer
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model"
        }
    }

    fun resolveAppVersion(context: Context): String {
        val pkgInfo = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionName = pkgInfo?.versionName?.takeIf { it.isNotBlank() }
            ?: BuildConfig.VERSION_NAME
        val versionCode = if (pkgInfo != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
        } else {
            BuildConfig.VERSION_CODE.toLong()
        }
        return "$versionName ($versionCode)"
    }

    fun formatDateTime(nowMillis: Long): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
        return formatter.format(Date(nowMillis))
    }

    fun generateRequestId(stage: Int): String {
        val suffix = UUID.randomUUID().toString().replace("-", "").take(8).uppercase(Locale.US)
        return "IRR-S$stage-$suffix"
    }

    fun whatsappDigitsNumber(): String {
        return WHATSAPP_DESTINATION_NUMBER.filter { it.isDigit() }
    }

    fun buildMailtoUri(subject: String, body: String): Uri {
        val uriString = "mailto:${Uri.encode(DESTINATION_EMAIL)}" +
            "?subject=${Uri.encode(subject)}" +
            "&body=${Uri.encode(body)}"
        return Uri.parse(uriString)
    }

    fun buildWhatsAppUri(body: String): Uri {
        val digits = whatsappDigitsNumber()
        return Uri.parse("https://wa.me/$digits?text=${Uri.encode(body)}")
    }
}
