package com.mdj.minibrowser.data.repository

import androidx.room.withTransaction
import com.mdj.minibrowser.data.local.BookmarkEntity
import com.mdj.minibrowser.data.local.BookmarkFolderEntity
import com.mdj.minibrowser.data.local.BrowserDatabase
import com.mdj.minibrowser.data.local.DownloadRecordEntity
import com.mdj.minibrowser.data.local.HistoryEntity
import com.mdj.minibrowser.data.local.QuickShortcutEntity
import com.mdj.minibrowser.data.local.SavedCredentialEntity
import com.mdj.minibrowser.data.local.TabSessionEntity
import com.mdj.minibrowser.data.preferences.AdBlockerPreferences
import com.mdj.minibrowser.data.preferences.BrowserPreferences
import com.mdj.minibrowser.data.preferences.DownloadPreferences
import com.mdj.minibrowser.data.preferences.MicrophonePreferences
import com.mdj.minibrowser.data.preferences.PasswordManagerPreferences
import com.mdj.minibrowser.data.preferences.PerformancePreferences
import com.mdj.minibrowser.data.preferences.SecurityPreferencesData
import com.mdj.minibrowser.domain.BrowserTabState
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.BrowsingViewMode
import com.mdj.minibrowser.domain.DownloadMode
import com.mdj.minibrowser.domain.SavedCredentialSummary
import com.mdj.minibrowser.domain.ShortcutActionType
import com.mdj.minibrowser.domain.ThemeMode
import com.mdj.minibrowser.domain.WebsiteShortcut
import com.mdj.minibrowser.security.CredentialVaultCrypto
import com.mdj.minibrowser.security.PasswordHasher
import com.mdj.minibrowser.webview.PasswordManagerEngine
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

class BrowserRepository(
    private val database: BrowserDatabase,
    private val preferences: BrowserPreferences
) {
    private val bookmarkDao = database.bookmarkDao()
    private val bookmarkFolderDao = database.bookmarkFolderDao()
    private val historyDao = database.historyDao()
    private val tabSessionDao = database.tabSessionDao()
    private val quickShortcutDao = database.quickShortcutDao()
    private val savedCredentialDao = database.savedCredentialDao()
    private val downloadRecordDao = database.downloadRecordDao()
    internal val appContext get() = preferences.appContext
    private val credentialCrypto = CredentialVaultCrypto(preferences.appContext)
    private val shortcutMutex = Mutex()
    private val credentialMutex = Mutex()

    val bookmarks: Flow<List<BookmarkEntity>> = bookmarkDao.observeAll()
    val bookmarkFolders: Flow<List<BookmarkFolderEntity>> = bookmarkFolderDao.observeAll()
    val history: Flow<List<HistoryEntity>> = historyDao.observeRecent()
    val downloadRecords: Flow<List<DownloadRecordEntity>> = downloadRecordDao.observeAll()
    val shortcuts: Flow<List<WebsiteShortcut>> = quickShortcutDao.observeAll().map { entities ->
        entities.map { entity ->
            WebsiteShortcut(
                id = entity.id,
                title = entity.title,
                url = entity.url,
                badgeText = entity.badgeText,
                accentHex = entity.accentHex,
                actionType = ShortcutActionType.fromName(entity.actionType),
                position = entity.position
            )
        }
    }
    val savedCredentials: Flow<List<SavedCredentialSummary>> =
        savedCredentialDao.observeAll().map { entities ->
            entities.map { it.toSummary() }
        }
    val browsingViewMode: Flow<BrowsingViewMode> = preferences.browsingViewMode
    val themeMode: Flow<ThemeMode> = preferences.themeMode
    val downloadPreferences: Flow<DownloadPreferences> = preferences.downloadPreferences
    val securityPreferences: Flow<SecurityPreferencesData> = preferences.securityPreferences
    val adBlockerPreferences: Flow<AdBlockerPreferences> = preferences.adBlockerPreferences
    val passwordManagerPreferences: Flow<PasswordManagerPreferences> =
        preferences.passwordManagerPreferences
    val microphonePreferences: Flow<MicrophonePreferences> =
        preferences.microphonePreferences
    val performancePreferences: Flow<PerformancePreferences> =
        preferences.performancePreferences

    suspend fun setBrowsingViewMode(mode: BrowsingViewMode) {
        preferences.setBrowsingViewMode(mode)
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        preferences.setThemeMode(mode)
    }

    suspend fun setDownloadMode(mode: DownloadMode) {
        preferences.setDownloadMode(mode)
    }

    suspend fun setCustomDownloadFolder(uri: String?, label: String?) {
        preferences.setCustomDownloadFolder(uri, label)
    }

    suspend fun savePassword(rawPassword: String) {
        val (salt, hash) = PasswordHasher.hashPassword(rawPassword)
        preferences.savePasswordHash(salt, hash)
    }

    suspend fun verifyPassword(rawPassword: String): Boolean {
        val sec = preferences.securityPreferences.first()
        return PasswordHasher.verifyPassword(rawPassword, sec.passwordSalt, sec.passwordHash)
    }

    suspend fun clearPassword() {
        preferences.clearPasswordHash()
    }

    suspend fun setBiometricsEnabled(enabled: Boolean) {
        preferences.setBiometricsEnabled(enabled)
    }

    suspend fun setHistoryLockEnabled(enabled: Boolean) {
        preferences.setHistoryLockEnabled(enabled)
    }

    suspend fun setAdBlockerEnabled(enabled: Boolean) {
        preferences.setAdBlockerEnabled(enabled)
    }

    suspend fun setMicrophoneAccessEnabled(enabled: Boolean) {
        preferences.setMicrophoneAccessEnabled(enabled)
    }

    suspend fun allowMicrophoneOrigin(origin: String) {
        preferences.allowMicrophoneOrigin(origin)
    }

    suspend fun clearAllowedMicrophoneOrigins() {
        preferences.clearAllowedMicrophoneOrigins()
    }

    suspend fun setPreRenderEnabled(enabled: Boolean) {
        preferences.setPreRenderEnabled(enabled)
    }

    suspend fun setLocalCacheEnabled(enabled: Boolean) {
        preferences.setLocalCacheEnabled(enabled)
    }

    suspend fun setInstrumentationEnabled(enabled: Boolean) {
        preferences.setInstrumentationEnabled(enabled)
    }

    suspend fun setAdBlockerHostWhitelisted(host: String, whitelisted: Boolean) {
        preferences.setAdBlockerHostWhitelisted(host, whitelisted)
    }

    suspend fun clearAdBlockerWhitelist() {
        preferences.clearAdBlockerWhitelist()
    }

    suspend fun incrementAdBlockerTotalCount(delta: Long = 1L) {
        preferences.incrementAdBlockerTotalCount(delta)
    }

    suspend fun resetAdBlockerStats() {
        preferences.resetAdBlockerStats()
    }

    suspend fun addBookmark(
        title: String,
        url: String,
        isProtected: Boolean = false,
        folderId: Long? = null
    ) {
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) return
        val cleanUrl = url.trim()
        val cleanTitle = title.trim().ifEmpty { BrowserUrlUtils.extractHost(cleanUrl) }
        val existing = bookmarkDao.findByUrl(cleanUrl)
        bookmarkDao.upsert(
            BookmarkEntity(
                id = existing?.id ?: 0,
                title = cleanTitle,
                url = cleanUrl,
                createdAt = existing?.createdAt ?: System.currentTimeMillis(),
                isProtected = existing?.isProtected ?: isProtected,
                folderId = folderId ?: existing?.folderId
            )
        )
    }

    suspend fun createBookmarkFolder(rawName: String): BookmarkFolderEntity? {
        val cleanName = rawName.trim()
        if (cleanName.isEmpty()) return null
        val existing = bookmarkFolderDao.findByName(cleanName)
        if (existing != null) return existing
        val insertedId = bookmarkFolderDao.insert(BookmarkFolderEntity(name = cleanName))
        return if (insertedId > 0L) {
            bookmarkFolderDao.findById(insertedId) ?: bookmarkFolderDao.findByName(cleanName)
        } else {
            bookmarkFolderDao.findByName(cleanName)
        }
    }

    suspend fun renameBookmarkFolder(id: Long, rawNewName: String): Boolean {
        val cleanName = rawNewName.trim()
        if (cleanName.isEmpty()) return false
        val conflict = bookmarkFolderDao.findByName(cleanName)
        if (conflict != null && conflict.id != id) return false
        bookmarkFolderDao.rename(id, cleanName)
        return true
    }

    suspend fun deleteBookmarkFolder(id: Long) {
        database.withTransaction {
            bookmarkDao.clearFolderAssignments(id)
            bookmarkFolderDao.deleteById(id)
        }
    }

    suspend fun moveBookmarkToFolder(bookmarkId: Long, folderId: Long?) {
        val resolvedFolderId = folderId?.let { targetId ->
            bookmarkFolderDao.findById(targetId)?.id
        }
        bookmarkDao.moveToFolder(bookmarkId, resolvedFolderId)
    }

    suspend fun setBookmarkProtected(id: Long, isProtected: Boolean) {
        bookmarkDao.setProtected(id, isProtected)
    }

    suspend fun removeBookmarkByUrl(url: String) {
        bookmarkDao.deleteByUrl(url.trim())
    }

    suspend fun removeBookmarkById(id: Long) {
        bookmarkDao.deleteById(id)
    }

    suspend fun recordHistory(title: String, url: String) {
        if (!BrowserUrlUtils.isRecordableHistoryUrl(url)) return
        val cleanUrl = url.trim()
        val cleanTitle = title.trim().ifEmpty { BrowserUrlUtils.extractHost(cleanUrl) }
        val latest = historyDao.getLatestEntry()
        if (latest != null && latest.url == cleanUrl &&
            (System.currentTimeMillis() - latest.visitedAt) < 10_000L
        ) {
            if (latest.title != cleanTitle && cleanTitle.isNotBlank()) {
                historyDao.insert(latest.copy(title = cleanTitle))
            }
            return
        }
        historyDao.insert(
            HistoryEntity(
                title = cleanTitle,
                url = cleanUrl
            )
        )
    }

    suspend fun deleteHistoryItem(id: Long) {
        historyDao.deleteById(id)
    }

    suspend fun clearHistory() {
        historyDao.clearAll()
    }

    suspend fun recordCompletedDownload(
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        folderLabel: String,
        folderPath: String,
        fileUriString: String,
        sourceUrl: String
    ): Long {
        return downloadRecordDao.insert(
            DownloadRecordEntity(
                fileName = fileName,
                mimeType = mimeType,
                sizeBytes = sizeBytes.coerceAtLeast(0L),
                folderLabel = folderLabel.ifBlank { "Downloads" },
                folderPath = folderPath,
                fileUriString = fileUriString,
                sourceUrl = sourceUrl,
                downloadedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteDownloadRecord(id: Long) {
        downloadRecordDao.deleteById(id)
    }

    suspend fun clearDownloadRecords() {
        downloadRecordDao.clearAll()
    }

    suspend fun loadSavedTabs(): Pair<List<TabSessionEntity>, String?> {
        val tabs = tabSessionDao.getAllSync()
        val activeId = preferences.getActiveTabId()
        return tabs to activeId
    }

    suspend fun saveTabSessions(tabs: List<BrowserTabState>, activeTabId: String) {
        val entities = tabs.mapIndexed { index, tab ->
            TabSessionEntity(
                id = tab.id,
                title = tab.title,
                url = tab.url,
                isHomePage = tab.isHomePage,
                position = index,
                browsingModeOverride = tab.browsingModeOverride?.name
            )
        }
        tabSessionDao.replaceAll(entities)
        preferences.setActiveTabId(activeTabId)
    }

    suspend fun ensureDefaultShortcutsSeeded() = shortcutMutex.withLock {
        val count = quickShortcutDao.count()
        val initialized = preferences.isShortcutsInitialized()
        if (!initialized && count == 0) {
            val defaults = BrowserUrlUtils.defaultShortcuts().mapIndexed { index, item ->
                QuickShortcutEntity(
                    id = item.id,
                    title = item.title,
                    url = item.url,
                    badgeText = item.badgeText,
                    accentHex = item.accentHex,
                    position = index,
                    actionType = item.actionType.name
                )
            }
            quickShortcutDao.insertAll(defaults)
            preferences.setShortcutsInitialized(true)
        } else if (!initialized && count > 0) {
            preferences.setShortcutsInitialized(true)
        }
    }

    suspend fun addShortcut(
        title: String,
        url: String,
        badgeText: String,
        accentHex: Long,
        actionType: ShortcutActionType
    ) = shortcutMutex.withLock {
        val existing = quickShortcutDao.getAllSync()
        val nextPos = (existing.maxOfOrNull { it.position } ?: -1) + 1
        val cleanTitle = title.trim().ifBlank {
            if (actionType == ShortcutActionType.OPEN_URL) BrowserUrlUtils.extractHost(url) else actionType.label
        }
        val cleanBadge = badgeText.trim().uppercase().take(3).ifBlank {
            deriveBadgeText(cleanTitle, actionType)
        }
        quickShortcutDao.upsert(
            QuickShortcutEntity(
                id = UUID.randomUUID().toString(),
                title = cleanTitle,
                url = url,
                badgeText = cleanBadge,
                accentHex = accentHex,
                position = nextPos,
                actionType = actionType.name
            )
        )
        preferences.setShortcutsInitialized(true)
    }

    suspend fun updateOrReplaceShortcut(
        id: String,
        title: String,
        url: String,
        badgeText: String,
        accentHex: Long,
        actionType: ShortcutActionType
    ) = shortcutMutex.withLock {
        val existing = quickShortcutDao.getAllSync()
        val current = existing.firstOrNull { it.id == id } ?: return@withLock
        val cleanTitle = title.trim().ifBlank {
            if (actionType == ShortcutActionType.OPEN_URL) BrowserUrlUtils.extractHost(url) else actionType.label
        }
        val cleanBadge = badgeText.trim().uppercase().take(3).ifBlank {
            deriveBadgeText(cleanTitle, actionType)
        }
        quickShortcutDao.upsert(
            current.copy(
                title = cleanTitle,
                url = url,
                badgeText = cleanBadge,
                accentHex = accentHex,
                actionType = actionType.name
            )
        )
        preferences.setShortcutsInitialized(true)
    }

    suspend fun removeShortcut(id: String) = shortcutMutex.withLock {
        quickShortcutDao.deleteById(id)
        val remaining = quickShortcutDao.getAllSync()
        if (remaining.isNotEmpty()) {
            quickShortcutDao.replaceAll(
                remaining.mapIndexed { idx, entity -> entity.copy(position = idx) }
            )
        }
        preferences.setShortcutsInitialized(true)
    }

    suspend fun moveShortcut(id: String, delta: Int) = shortcutMutex.withLock {
        val current = quickShortcutDao.getAllSync().toMutableList()
        val fromIdx = current.indexOfFirst { it.id == id }
        if (fromIdx == -1) return@withLock
        val toIdx = (fromIdx + delta).coerceIn(0, current.lastIndex)
        if (fromIdx == toIdx) return@withLock
        val item = current.removeAt(fromIdx)
        current.add(toIdx, item)
        quickShortcutDao.replaceAll(
            current.mapIndexed { idx, entity -> entity.copy(position = idx) }
        )
        preferences.setShortcutsInitialized(true)
    }

    suspend fun resetDefaultShortcuts() = shortcutMutex.withLock {
        val defaults = BrowserUrlUtils.defaultShortcuts().mapIndexed { index, item ->
            QuickShortcutEntity(
                id = item.id,
                title = item.title,
                url = item.url,
                badgeText = item.badgeText,
                accentHex = item.accentHex,
                position = index,
                actionType = item.actionType.name
            )
        }
        quickShortcutDao.replaceAll(defaults)
        preferences.setShortcutsInitialized(true)
    }

    private fun deriveBadgeText(title: String, actionType: ShortcutActionType): String {
        if (actionType != ShortcutActionType.OPEN_URL) {
            return actionType.defaultBadge
        }
        val words = title.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}".uppercase()
            words.size == 1 -> words[0].take(2).uppercase()
            else -> "W"
        }
    }

    // --- Universal Password Manager ---

    suspend fun setPasswordManagerEnabled(enabled: Boolean) {
        preferences.setPasswordManagerEnabled(enabled)
    }

    suspend fun setOfferSavePasswords(offerToSave: Boolean) {
        preferences.setOfferSavePasswords(offerToSave)
    }

    suspend fun findMatchingCredentials(pageUrl: String): List<SavedCredentialSummary> {
        val domainKey = PasswordManagerEngine.parseDomainKey(pageUrl) ?: return emptyList()
        val candidates = savedCredentialDao.findCandidatesForDomain(
            exactHost = domainKey.canonicalHost,
            registrableDomain = domainKey.registrableDomain
        )
        return candidates
            .filter { entity ->
                PasswordManagerEngine.doesCredentialMatchPage(
                    savedHost = entity.host,
                    savedRegistrableDomain = entity.registrableDomain,
                    savedIsHttps = entity.isHttps,
                    targetPageUrl = pageUrl
                )
            }
            .map { it.toSummary() }
    }

    suspend fun evaluateSubmittedCredential(
        pageUrl: String,
        username: String,
        rawPassword: String
    ): PasswordSaveEvaluation? {
        if (rawPassword.isEmpty()) return null
        val domainKey = PasswordManagerEngine.parseDomainKey(pageUrl) ?: return null
        val cleanUser = username.trim()
        val candidates = savedCredentialDao.findCandidatesForDomain(
            exactHost = domainKey.canonicalHost,
            registrableDomain = domainKey.registrableDomain
        ).filter { entity ->
            PasswordManagerEngine.doesCredentialMatchPage(
                savedHost = entity.host,
                savedRegistrableDomain = entity.registrableDomain,
                savedIsHttps = entity.isHttps,
                targetPageUrl = pageUrl
            )
        }

        val matchingUser = candidates.firstOrNull {
            it.username.equals(cleanUser, ignoreCase = false)
        } ?: candidates.firstOrNull {
            cleanUser.isNotEmpty() && it.username.equals(cleanUser, ignoreCase = true)
        }

        if (matchingUser != null) {
            val decrypted = credentialCrypto.decrypt(matchingUser.encryptedPassword, matchingUser.iv)
            return if (decrypted == rawPassword) {
                savedCredentialDao.touchLastUsed(matchingUser.id, System.currentTimeMillis())
                PasswordSaveEvaluation.AlreadyMatches(matchingUser.id)
            } else {
                PasswordSaveEvaluation.NeedsUpdate(
                    existingId = matchingUser.id,
                    host = matchingUser.host,
                    registrableDomain = matchingUser.registrableDomain,
                    originUrl = domainKey.originUrl,
                    username = matchingUser.username.ifBlank { cleanUser }
                )
            }
        }

        return PasswordSaveEvaluation.NeedsSave(
            host = domainKey.canonicalHost,
            registrableDomain = domainKey.registrableDomain,
            originUrl = domainKey.originUrl,
            username = cleanUser
        )
    }

    suspend fun saveOrUpdateCredential(
        pageUrlOrHost: String,
        username: String,
        rawPassword: String,
        existingId: Long? = null
    ): Long? = credentialMutex.withLock {
        if (rawPassword.isEmpty()) return@withLock null
        val domainKey = PasswordManagerEngine.parseDomainKey(pageUrlOrHost) ?: return@withLock null
        val cleanUser = username.trim()
        val encrypted = credentialCrypto.encrypt(rawPassword)
        val now = System.currentTimeMillis()

        val existing = when {
            existingId != null -> savedCredentialDao.findById(existingId)
            else -> savedCredentialDao.findByHostAndUsername(domainKey.canonicalHost, cleanUser)
        }

        return@withLock if (existing != null) {
            val updated = existing.copy(
                host = domainKey.canonicalHost,
                registrableDomain = domainKey.registrableDomain,
                originUrl = domainKey.originUrl,
                username = cleanUser,
                encryptedPassword = encrypted.ciphertextB64,
                iv = encrypted.ivB64,
                isHttps = domainKey.isHttps,
                updatedAt = now
            )
            savedCredentialDao.update(updated)
            updated.id
        } else {
            savedCredentialDao.insert(
                SavedCredentialEntity(
                    host = domainKey.canonicalHost,
                    registrableDomain = domainKey.registrableDomain,
                    originUrl = domainKey.originUrl,
                    username = cleanUser,
                    encryptedPassword = encrypted.ciphertextB64,
                    iv = encrypted.ivB64,
                    isHttps = domainKey.isHttps,
                    createdAt = now,
                    updatedAt = now,
                    lastUsedAt = now
                )
            )
        }
    }

    suspend fun decryptCredentialPassword(id: Long): String? {
        val entity = savedCredentialDao.findById(id) ?: return null
        return credentialCrypto.decrypt(entity.encryptedPassword, entity.iv)
    }

    suspend fun markCredentialUsed(id: Long) {
        savedCredentialDao.touchLastUsed(id, System.currentTimeMillis())
    }

    suspend fun deleteCredential(id: Long) = credentialMutex.withLock {
        savedCredentialDao.deleteById(id)
    }

    suspend fun clearAllCredentials() = credentialMutex.withLock {
        savedCredentialDao.clearAll()
    }

    private fun SavedCredentialEntity.toSummary(): SavedCredentialSummary = SavedCredentialSummary(
        id = id,
        host = host,
        registrableDomain = registrableDomain,
        originUrl = originUrl,
        username = username,
        isHttps = isHttps,
        createdAt = createdAt,
        updatedAt = updatedAt,
        lastUsedAt = lastUsedAt
    )
}

sealed interface PasswordSaveEvaluation {
    data class AlreadyMatches(val existingId: Long) : PasswordSaveEvaluation
    data class NeedsUpdate(
        val existingId: Long,
        val host: String,
        val registrableDomain: String,
        val originUrl: String,
        val username: String
    ) : PasswordSaveEvaluation

    data class NeedsSave(
        val host: String,
        val registrableDomain: String,
        val originUrl: String,
        val username: String
    ) : PasswordSaveEvaluation
}
