package com.mdj.minibrowser.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mdj.minibrowser.domain.BrowsingViewMode
import com.mdj.minibrowser.domain.DownloadMode
import com.mdj.minibrowser.domain.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.browserDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mdj_browser_prefs"
)

data class DownloadPreferences(
    val mode: DownloadMode = DownloadMode.ASK_FILE_PICKER,
    val customFolderUri: String? = null,
    val customFolderLabel: String? = null
)

data class SecurityPreferencesData(
    val passwordSalt: String? = null,
    val passwordHash: String? = null,
    val biometricsEnabled: Boolean = false,
    val historyLockEnabled: Boolean = true
) {
    val hasPassword: Boolean
        get() = !passwordSalt.isNullOrBlank() && !passwordHash.isNullOrBlank()

    val isConfigured: Boolean
        get() = hasPassword || biometricsEnabled
}

data class AdBlockerPreferences(
    val enabled: Boolean = true,
    val whitelistedHosts: Set<String> = emptySet(),
    val totalBlockedCount: Long = 0L
)

data class PasswordManagerPreferences(
    val enabled: Boolean = true,
    val offerToSave: Boolean = true
)

data class MicrophonePreferences(
    val enabled: Boolean = true,
    val allowedOrigins: Set<String> = emptySet()
)

data class PerformancePreferences(
    val preRenderEnabled: Boolean = true,
    val cacheEnabled: Boolean = true,
    val instrumentationEnabled: Boolean = true
)

class BrowserPreferences(private val context: Context) {

    internal val appContext: Context = context.applicationContext

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val ACTIVE_TAB_ID = stringPreferencesKey("active_tab_id")
        val DOWNLOAD_MODE = stringPreferencesKey("download_mode")
        val CUSTOM_DOWNLOAD_URI = stringPreferencesKey("custom_download_uri")
        val CUSTOM_DOWNLOAD_LABEL = stringPreferencesKey("custom_download_label")
        val PASSWORD_SALT = stringPreferencesKey("security_password_salt")
        val PASSWORD_HASH = stringPreferencesKey("security_password_hash")
        val BIOMETRICS_ENABLED = booleanPreferencesKey("security_biometrics_enabled")
        val HISTORY_LOCK_ENABLED = booleanPreferencesKey("security_history_lock_enabled")
        val AD_BLOCKER_ENABLED = booleanPreferencesKey("ad_blocker_enabled")
        val AD_BLOCKER_WHITELIST = stringSetPreferencesKey("ad_blocker_whitelist")
        val AD_BLOCKER_TOTAL_BLOCKED = longPreferencesKey("ad_blocker_total_blocked")
        val SHORTCUTS_INITIALIZED = booleanPreferencesKey("quick_shortcuts_initialized")
        val PASSWORD_MANAGER_ENABLED = booleanPreferencesKey("password_manager_enabled")
        val PASSWORD_MANAGER_OFFER_SAVE = booleanPreferencesKey("password_manager_offer_save")
        val BROWSING_VIEW_MODE = stringPreferencesKey("browsing_view_mode")
        val MICROPHONE_ACCESS_ENABLED = booleanPreferencesKey("microphone_access_enabled")
        val MICROPHONE_ALLOWED_ORIGINS = stringSetPreferencesKey("microphone_allowed_origins")
        val PRERENDER_ENABLED = booleanPreferencesKey("performance_prerender_enabled")
        val LOCAL_CACHE_ENABLED = booleanPreferencesKey("performance_local_cache_enabled")
        val INSTRUMENTATION_ENABLED = booleanPreferencesKey("performance_instrumentation_enabled")
    }

    val browsingViewMode: Flow<BrowsingViewMode> = context.browserDataStore.data.map { prefs ->
        BrowsingViewMode.fromName(prefs[Keys.BROWSING_VIEW_MODE]) ?: BrowsingViewMode.AUTOMATIC
    }

    val themeMode: Flow<ThemeMode> = context.browserDataStore.data.map { prefs ->
        when (prefs[Keys.THEME_MODE]) {
            ThemeMode.LIGHT.name -> ThemeMode.LIGHT
            ThemeMode.SYSTEM.name -> ThemeMode.SYSTEM
            else -> ThemeMode.DARK
        }
    }

    val downloadPreferences: Flow<DownloadPreferences> = context.browserDataStore.data.map { prefs ->
        val mode = when (prefs[Keys.DOWNLOAD_MODE]) {
            DownloadMode.SYSTEM_DOWNLOADS.name -> DownloadMode.SYSTEM_DOWNLOADS
            DownloadMode.CUSTOM_FOLDER.name -> DownloadMode.CUSTOM_FOLDER
            else -> DownloadMode.ASK_FILE_PICKER
        }
        DownloadPreferences(
            mode = mode,
            customFolderUri = prefs[Keys.CUSTOM_DOWNLOAD_URI],
            customFolderLabel = prefs[Keys.CUSTOM_DOWNLOAD_LABEL]
        )
    }

    val securityPreferences: Flow<SecurityPreferencesData> = context.browserDataStore.data.map { prefs ->
        SecurityPreferencesData(
            passwordSalt = prefs[Keys.PASSWORD_SALT],
            passwordHash = prefs[Keys.PASSWORD_HASH],
            biometricsEnabled = prefs[Keys.BIOMETRICS_ENABLED] ?: false,
            historyLockEnabled = prefs[Keys.HISTORY_LOCK_ENABLED] ?: true
        )
    }

    val adBlockerPreferences: Flow<AdBlockerPreferences> = context.browserDataStore.data.map { prefs ->
        AdBlockerPreferences(
            enabled = prefs[Keys.AD_BLOCKER_ENABLED] ?: true,
            whitelistedHosts = prefs[Keys.AD_BLOCKER_WHITELIST] ?: emptySet(),
            totalBlockedCount = prefs[Keys.AD_BLOCKER_TOTAL_BLOCKED] ?: 0L
        )
    }

    val passwordManagerPreferences: Flow<PasswordManagerPreferences> =
        context.browserDataStore.data.map { prefs ->
            PasswordManagerPreferences(
                enabled = prefs[Keys.PASSWORD_MANAGER_ENABLED] ?: true,
                offerToSave = prefs[Keys.PASSWORD_MANAGER_OFFER_SAVE] ?: true
            )
        }

    val microphonePreferences: Flow<MicrophonePreferences> =
        context.browserDataStore.data.map { prefs ->
            MicrophonePreferences(
                enabled = prefs[Keys.MICROPHONE_ACCESS_ENABLED] ?: true,
                allowedOrigins = prefs[Keys.MICROPHONE_ALLOWED_ORIGINS] ?: emptySet()
            )
        }

    val performancePreferences: Flow<PerformancePreferences> =
        context.browserDataStore.data.map { prefs ->
            PerformancePreferences(
                preRenderEnabled = prefs[Keys.PRERENDER_ENABLED] ?: true,
                cacheEnabled = prefs[Keys.LOCAL_CACHE_ENABLED] ?: true,
                instrumentationEnabled = prefs[Keys.INSTRUMENTATION_ENABLED] ?: true
            )
        }

    suspend fun setBrowsingViewMode(mode: BrowsingViewMode) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.BROWSING_VIEW_MODE] = mode.name
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setDownloadMode(mode: DownloadMode) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.DOWNLOAD_MODE] = mode.name
        }
    }

    suspend fun setCustomDownloadFolder(uri: String?, label: String?) {
        context.browserDataStore.edit { prefs ->
            if (uri.isNullOrBlank()) {
                prefs.remove(Keys.CUSTOM_DOWNLOAD_URI)
                prefs.remove(Keys.CUSTOM_DOWNLOAD_LABEL)
            } else {
                prefs[Keys.CUSTOM_DOWNLOAD_URI] = uri
                prefs[Keys.CUSTOM_DOWNLOAD_LABEL] = label ?: "Custom Folder"
                prefs[Keys.DOWNLOAD_MODE] = DownloadMode.CUSTOM_FOLDER.name
            }
        }
    }

    suspend fun savePasswordHash(salt: String, hash: String) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.PASSWORD_SALT] = salt
            prefs[Keys.PASSWORD_HASH] = hash
        }
    }

    suspend fun clearPasswordHash() {
        context.browserDataStore.edit { prefs ->
            prefs.remove(Keys.PASSWORD_SALT)
            prefs.remove(Keys.PASSWORD_HASH)
        }
    }

    suspend fun setBiometricsEnabled(enabled: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.BIOMETRICS_ENABLED] = enabled
        }
    }

    suspend fun setHistoryLockEnabled(enabled: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.HISTORY_LOCK_ENABLED] = enabled
        }
    }

    suspend fun setAdBlockerEnabled(enabled: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.AD_BLOCKER_ENABLED] = enabled
        }
    }

    suspend fun setAdBlockerHostWhitelisted(host: String, whitelisted: Boolean) {
        val clean = host.trim().lowercase()
        if (clean.isEmpty()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.AD_BLOCKER_WHITELIST]?.toMutableSet() ?: mutableSetOf()
            if (whitelisted) {
                current.add(clean)
            } else {
                current.remove(clean)
            }
            prefs[Keys.AD_BLOCKER_WHITELIST] = current
        }
    }

    suspend fun clearAdBlockerWhitelist() {
        context.browserDataStore.edit { prefs ->
            prefs.remove(Keys.AD_BLOCKER_WHITELIST)
        }
    }

    suspend fun incrementAdBlockerTotalCount(delta: Long = 1L) {
        if (delta <= 0L) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.AD_BLOCKER_TOTAL_BLOCKED] ?: 0L
            prefs[Keys.AD_BLOCKER_TOTAL_BLOCKED] = current + delta
        }
    }

    suspend fun resetAdBlockerStats() {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.AD_BLOCKER_TOTAL_BLOCKED] = 0L
        }
    }

    suspend fun getActiveTabId(): String? {
        return context.browserDataStore.data.first()[Keys.ACTIVE_TAB_ID]
    }

    suspend fun setActiveTabId(tabId: String) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.ACTIVE_TAB_ID] = tabId
        }
    }

    suspend fun isShortcutsInitialized(): Boolean {
        return context.browserDataStore.data.first()[Keys.SHORTCUTS_INITIALIZED] ?: false
    }

    suspend fun setShortcutsInitialized(initialized: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.SHORTCUTS_INITIALIZED] = initialized
        }
    }

    suspend fun setPasswordManagerEnabled(enabled: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.PASSWORD_MANAGER_ENABLED] = enabled
        }
    }

    suspend fun setOfferSavePasswords(offerToSave: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.PASSWORD_MANAGER_OFFER_SAVE] = offerToSave
        }
    }

    suspend fun setMicrophoneAccessEnabled(enabled: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.MICROPHONE_ACCESS_ENABLED] = enabled
        }
    }

    suspend fun allowMicrophoneOrigin(origin: String) {
        val clean = origin.trim().lowercase()
        if (clean.isEmpty()) return
        context.browserDataStore.edit { prefs ->
            val current = prefs[Keys.MICROPHONE_ALLOWED_ORIGINS]?.toMutableSet() ?: mutableSetOf()
            current.add(clean)
            prefs[Keys.MICROPHONE_ALLOWED_ORIGINS] = current
        }
    }

    suspend fun clearAllowedMicrophoneOrigins() {
        context.browserDataStore.edit { prefs ->
            prefs.remove(Keys.MICROPHONE_ALLOWED_ORIGINS)
        }
    }

    suspend fun setPreRenderEnabled(enabled: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.PRERENDER_ENABLED] = enabled
        }
    }

    suspend fun setLocalCacheEnabled(enabled: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.LOCAL_CACHE_ENABLED] = enabled
        }
    }

    suspend fun setInstrumentationEnabled(enabled: Boolean) {
        context.browserDataStore.edit { prefs ->
            prefs[Keys.INSTRUMENTATION_ENABLED] = enabled
        }
    }
}
