package com.mdj.minibrowser.domain

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings

enum class DefaultBrowserCapability {
    ROLE_MANAGER,
    SYSTEM_SETTINGS,
    UNAVAILABLE
}

data class DefaultBrowserStatus(
    val isDefaultBrowser: Boolean = false,
    val isBrowserEligible: Boolean = true,
    val capability: DefaultBrowserCapability = DefaultBrowserCapability.SYSTEM_SETTINGS,
    val currentDefaultAppLabel: String? = null
)

object DefaultBrowserHelper {

    private val probeHttpsIntent: Intent
        get() = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }

    private val probeHttpIntent: Intent
        get() = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }

    fun isBrowserRegistrationEligible(context: Context): Boolean {
        val pm = context.packageManager
        val pkg = context.packageName
        val httpsMatches = queryBrowserActivities(pm, probeHttpsIntent)
        val httpMatches = queryBrowserActivities(pm, probeHttpIntent)
        val handlesHttps = httpsMatches.any { it.activityInfo?.packageName == pkg }
        val handlesHttp = httpMatches.any { it.activityInfo?.packageName == pkg }
        return handlesHttps && handlesHttp
    }

    fun checkStatus(context: Context): DefaultBrowserStatus {
        val eligible = isBrowserRegistrationEligible(context)
        val defaultResolve = resolveDefaultBrowser(context.packageManager)
        val resolvedPkg = defaultResolve?.activityInfo?.packageName
        val isResolvedAsDefault = resolvedPkg == context.packageName

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)) {
                val isRoleHeld = roleManager.isRoleHeld(RoleManager.ROLE_BROWSER)
                val otherLabel = if (!isRoleHeld) {
                    extractNonChooserLabel(context.packageManager, defaultResolve, context.packageName)
                } else {
                    null
                }
                return DefaultBrowserStatus(
                    isDefaultBrowser = isRoleHeld,
                    isBrowserEligible = eligible,
                    capability = DefaultBrowserCapability.ROLE_MANAGER,
                    currentDefaultAppLabel = otherLabel
                )
            }
        }

        val hasSettingsTarget = createDefaultAppsSettingsIntent(context) != null
        return DefaultBrowserStatus(
            isDefaultBrowser = isResolvedAsDefault,
            isBrowserEligible = eligible,
            capability = if (hasSettingsTarget) {
                DefaultBrowserCapability.SYSTEM_SETTINGS
            } else {
                DefaultBrowserCapability.UNAVAILABLE
            },
            currentDefaultAppLabel = if (!isResolvedAsDefault) {
                extractNonChooserLabel(context.packageManager, defaultResolve, context.packageName)
            } else {
                null
            }
        )
    }

    fun createRoleRequestIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val roleManager = context.getSystemService(RoleManager::class.java) ?: return null
        if (!roleManager.isRoleAvailable(RoleManager.ROLE_BROWSER)) return null
        return roleManager.createRequestRoleIntent(RoleManager.ROLE_BROWSER)
    }

    fun createDefaultAppsSettingsIntent(context: Context): Intent? {
        val pm = context.packageManager
        val manageDefaultApps = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        if (manageDefaultApps.resolveActivity(pm) != null) {
            return manageDefaultApps
        }
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }
        if (appDetails.resolveActivity(pm) != null) {
            return appDetails
        }
        val systemSettings = Intent(Settings.ACTION_SETTINGS)
        return systemSettings.takeIf { it.resolveActivity(pm) != null }
    }

    @Suppress("DEPRECATION")
    private fun queryBrowserActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        val flags = PackageManager.MATCH_DEFAULT_ONLY or PackageManager.MATCH_ALL
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            pm.queryIntentActivities(intent, flags)
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveDefaultBrowser(pm: PackageManager): ResolveInfo? {
        val flags = PackageManager.MATCH_DEFAULT_ONLY
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(probeHttpsIntent, PackageManager.ResolveInfoFlags.of(flags.toLong()))
        } else {
            pm.resolveActivity(probeHttpsIntent, flags)
        }
    }

    private fun extractNonChooserLabel(
        pm: PackageManager,
        resolveInfo: ResolveInfo?,
        ownPackage: String
    ): String? {
        val info = resolveInfo?.activityInfo ?: return null
        val pkg = info.packageName ?: return null
        if (pkg == ownPackage || pkg == "android" || pkg == "com.android.internal.app") {
            return null
        }
        val label = runCatching { resolveInfo.loadLabel(pm).toString().trim() }.getOrNull()
        return label?.takeIf { it.isNotEmpty() && !it.equals("Android System", ignoreCase = true) }
    }
}
