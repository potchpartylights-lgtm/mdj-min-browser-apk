package com.mdj.minibrowser.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mdj.minibrowser.data.local.BookmarkEntity
import com.mdj.minibrowser.data.local.BookmarkFolderEntity
import com.mdj.minibrowser.data.local.DownloadRecordEntity
import com.mdj.minibrowser.data.local.HistoryEntity
import com.mdj.minibrowser.data.preferences.AdBlockerPreferences
import com.mdj.minibrowser.data.preferences.DownloadPreferences
import com.mdj.minibrowser.data.preferences.MicrophonePreferences
import com.mdj.minibrowser.data.preferences.PasswordManagerPreferences
import com.mdj.minibrowser.data.preferences.PerformancePreferences
import com.mdj.minibrowser.data.preferences.SecurityPreferencesData
import com.mdj.minibrowser.data.repository.BrowserRepository
import com.mdj.minibrowser.data.repository.PasswordSaveEvaluation
import com.mdj.minibrowser.domain.BiometricCapabilityStatus
import com.mdj.minibrowser.domain.BrowserOverlay
import com.mdj.minibrowser.domain.BrowserTabState
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.BrowsingViewMode
import com.mdj.minibrowser.domain.DefaultBrowserCapability
import com.mdj.minibrowser.domain.DefaultBrowserStatus
import com.mdj.minibrowser.domain.DownloadMode
import com.mdj.minibrowser.domain.DownloadTransferState
import com.mdj.minibrowser.domain.DownloadTransferStatus
import com.mdj.minibrowser.download.BlobDownloadStagingStore
import com.mdj.minibrowser.download.DownloadCoordinatorEvent
import com.mdj.minibrowser.download.MdjDownloadCoordinator
import com.mdj.minibrowser.irritator.IrritatorClock
import com.mdj.minibrowser.irritator.IrritatorCodeResult
import com.mdj.minibrowser.irritator.IrritatorManager
import com.mdj.minibrowser.irritator.IrritatorStore
import com.mdj.minibrowser.irritator.IrritatorUiState
import com.mdj.minibrowser.irritator.SystemIrritatorClock
import com.mdj.minibrowser.performance.BrowserPerformanceCoordinator
import com.mdj.minibrowser.performance.NavigationPredictor
import com.mdj.minibrowser.performance.NetworkCondition
import com.mdj.minibrowser.performance.PerformanceMetricsSnapshot
import com.mdj.minibrowser.performance.PreRenderDecision
import com.mdj.minibrowser.performance.PreRenderManager
import com.mdj.minibrowser.performance.PreRenderUiStatus
import com.mdj.minibrowser.domain.ExplorerEntry
import com.mdj.minibrowser.domain.ExplorerLocationShortcut
import com.mdj.minibrowser.domain.FileExplorerSection
import com.mdj.minibrowser.domain.FileExplorerSortOrder
import com.mdj.minibrowser.domain.FileExplorerUiState
import com.mdj.minibrowser.domain.InternalFilePreviewState
import com.mdj.minibrowser.domain.LinkContextMenuTarget
import com.mdj.minibrowser.domain.SavedCredentialSummary
import com.mdj.minibrowser.domain.ShortcutActionType
import com.mdj.minibrowser.domain.ThemeMode
import com.mdj.minibrowser.domain.WebPageError
import com.mdj.minibrowser.domain.WebsiteShortcut
import com.mdj.minibrowser.webview.AdBlockerEngine
import com.mdj.minibrowser.webview.BrowserDownloadHelper
import com.mdj.minibrowser.webview.BrowserShareHelper
import com.mdj.minibrowser.webview.GrantedStorageFolder
import com.mdj.minibrowser.webview.MdjFileExplorerHelper
import com.mdj.minibrowser.webview.PasswordManagerEngine
import com.mdj.minibrowser.webview.StoragePermissionsSnapshot
import com.mdj.minibrowser.webview.StorageVolumeKind
import com.mdj.minibrowser.widget.MdjBrowserWidgetProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class DownloadRequest(
    val url: String,
    val userAgent: String,
    val contentDisposition: String,
    val mimeType: String,
    val fileName: String,
    val refererUrl: String = "",
    val blobTransferId: String? = null,
    val diagTraceId: String? = null
)

sealed interface BrowserCommand {
    data class LoadUrl(
        val tabId: String,
        val url: String,
        val isDesktopMode: Boolean = false
    ) : BrowserCommand
    data class GoBack(val tabId: String) : BrowserCommand
    data class GoForward(val tabId: String) : BrowserCommand
    data class Reload(val tabId: String) : BrowserCommand
    data class ApplyTabDesktopMode(
        val tabId: String,
        val isDesktopMode: Boolean,
        val reload: Boolean = true
    ) : BrowserCommand
    data class StopLoading(val tabId: String) : BrowserCommand
    data class DestroyTab(val tabId: String) : BrowserCommand
    data object ClearWebData : BrowserCommand
    data class ShareUrl(val url: String, val title: String? = null) : BrowserCommand
    data class CopyUrl(val url: String) : BrowserCommand
    data class LaunchCreateDocumentDownload(val request: DownloadRequest) : BrowserCommand
    data class LaunchSystemDownload(val request: DownloadRequest) : BrowserCommand
    data class LaunchCustomTreeDownload(
        val request: DownloadRequest,
        val treeUri: String
    ) : BrowserCommand
    data class LaunchDirectDirectoryDownload(
        val request: DownloadRequest,
        val directoryPath: String
    ) : BrowserCommand
    data class FetchBlobDownload(
        val tabId: String,
        val blobUrl: String,
        val fileNameHint: String = "",
        val mimeTypeHint: String = ""
    ) : BrowserCommand
    data class CancelDownload(val id: String) : BrowserCommand
    data object LaunchFolderPicker : BrowserCommand
    data class LaunchVolumeFolderPicker(val targetKind: StorageVolumeKind?) : BrowserCommand
    data object RequestLegacyWriteStoragePermission : BrowserCommand
    data object RequestAllFilesAccessPermission : BrowserCommand
    data object EnsureInAppPickerPermissions : BrowserCommand
    data object OpenAppStorageSettings : BrowserCommand
    data class RevokeFolderPermission(val uriString: String) : BrowserCommand
    data object RefreshStoragePermissions : BrowserCommand
    data object OpenSystemDownloads : BrowserCommand
    data class OpenDownloadedUri(val uriString: String, val mimeType: String) : BrowserCommand
    data class ShareFile(
        val uriString: String,
        val mimeType: String,
        val fileName: String
    ) : BrowserCommand
    data class RequestBiometricAuth(
        val title: String,
        val subtitle: String,
        val negativeButtonText: String,
        val hasPasswordFallback: Boolean
    ) : BrowserCommand
    data class VerifyBiometricsToEnable(
        val title: String,
        val subtitle: String
    ) : BrowserCommand
    data class FillWebCredentials(
        val tabId: String,
        val expectedHost: String,
        val expectedRegistrableDomain: String,
        val savedIsHttps: Boolean,
        val username: String,
        val password: String
    ) : BrowserCommand
    data class CopySensitiveText(
        val label: String,
        val value: String
    ) : BrowserCommand
    data object RequestMicrophonePermission : BrowserCommand
    data object StartVoiceInput : BrowserCommand
    data class ResolvePendingWebMicPermission(
        val allow: Boolean,
        val rememberOrigin: Boolean = false
    ) : BrowserCommand
    data object RequestSetDefaultBrowser : BrowserCommand
    data class RequestIrritatorCodeByEmail(val stage: Int) : BrowserCommand
    data class RequestIrritatorCodeByWhatsApp(val stage: Int) : BrowserCommand
}

data class PasswordPromptState(
    val reason: String,
    val errorMessage: String? = null,
    val allowBiometrics: Boolean = false
)

data class AutofillSuggestionState(
    val tabId: String,
    val pageUrl: String,
    val host: String,
    val hasPasswordField: Boolean,
    val accounts: List<SavedCredentialSummary>
)

data class PasswordSavePromptState(
    val tabId: String,
    val pageUrl: String,
    val host: String,
    val originUrl: String,
    val username: String,
    val password: String,
    val isUpdate: Boolean,
    val existingCredentialId: Long? = null
)

data class SiteMicrophonePromptState(
    val tabId: String,
    val origin: String,
    val host: String
)

data class SecurityFeedbackState(
    val errorMessage: String? = null,
    val successMessage: String? = null
)

enum class InAppStoragePickerPurpose {
    PICK_DEFAULT_DOWNLOAD_FOLDER,
    SAVE_DOWNLOAD_FILE
}

data class InAppStoragePickerState(
    val purpose: InAppStoragePickerPurpose,
    val currentPath: String,
    val activeVolumeKind: StorageVolumeKind,
    val volumeRootPath: String,
    val subdirectories: List<String> = emptyList(),
    val downloadRequest: DownloadRequest? = null,
    val editedFileName: String = "",
    val errorMessage: String? = null
)

sealed interface PendingProtectedAction {
    data object UnlockVault : PendingProtectedAction
    data object OpenHistory : PendingProtectedAction
    data object ClearHistory : PendingProtectedAction
    data object OpenPasswordManager : PendingProtectedAction
    data class FillCredential(val tabId: String, val credentialId: Long) : PendingProtectedAction
    data class RevealCredential(val credentialId: Long) : PendingProtectedAction
    data class CopyCredentialPassword(val credentialId: Long) : PendingProtectedAction
    data class DeleteHistoryItem(val id: Long) : PendingProtectedAction
    data class OpenBookmark(val url: String) : PendingProtectedAction
    data class OpenInNewTab(val url: String) : PendingProtectedAction
    data class ShareBookmark(val url: String, val title: String) : PendingProtectedAction
    data class RemoveBookmark(val id: Long) : PendingProtectedAction
    data class UnprotectBookmark(val id: Long) : PendingProtectedAction
    data class MoveBookmarkToFolder(val id: Long, val folderId: Long?) : PendingProtectedAction
}

data class BrowserUiState(
    val tabs: List<BrowserTabState> = emptyList(),
    val activeTabId: String = "",
    val activeOverlay: BrowserOverlay = BrowserOverlay.NONE,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val browsingViewMode: BrowsingViewMode = BrowsingViewMode.AUTOMATIC,
    val autoPrefersDesktop: Boolean = false,
    val isCurrentUrlBookmarked: Boolean = false,
    val isInitialized: Boolean = false
) {
    val activeTab: BrowserTabState
        get() = tabs.firstOrNull { it.id == activeTabId }
            ?: tabs.firstOrNull()
            ?: BrowserTabState(id = activeTabId.ifEmpty { "default" })

    val canHandleSystemBack: Boolean
        get() {
            val tab = activeTab
            return when {
                tab.canGoBackInWebView -> true
                !tab.isHomePage && tabs.size > 1 -> true
                tab.isHomePage && !tab.canForwardToWebFromHome && tabs.size > 1 -> true
                else -> false
            }
        }

    val canToolbarGoBack: Boolean
        get() {
            val tab = activeTab
            return tab.canGoBackInWebView || (!tab.isHomePage && tabs.size > 1)
        }

    val isActiveTabDesktop: Boolean
        get() = isTabDesktop(activeTab)

    fun isTabDesktop(tab: BrowserTabState): Boolean {
        return tab.resolveDesktopMode(browsingViewMode, autoPrefersDesktop)
    }
}

class BrowserViewModel(
    private val repository: BrowserRepository,
    val downloadCoordinator: MdjDownloadCoordinator = MdjDownloadCoordinator.getInstance(repository.appContext),
    val performanceCoordinator: BrowserPerformanceCoordinator = BrowserPerformanceCoordinator(repository.appContext),
    irritatorStore: IrritatorStore = IrritatorStore(repository.appContext),
    irritatorClock: IrritatorClock = SystemIrritatorClock
) : ViewModel() {

    val irritatorManager: IrritatorManager = IrritatorManager(
        store = irritatorStore,
        clock = irritatorClock,
        scope = viewModelScope
    )
    val irritatorState: StateFlow<IrritatorUiState> = irritatorManager.uiState

    private val _tabs = MutableStateFlow<List<BrowserTabState>>(emptyList())
    private val _activeTabId = MutableStateFlow("")
    private val _activeOverlay = MutableStateFlow(BrowserOverlay.NONE)
    private val _isInitialized = MutableStateFlow(false)

    private val _pendingDownloadPrompt = MutableStateFlow<DownloadRequest?>(null)
    val pendingDownloadPrompt: StateFlow<DownloadRequest?> = _pendingDownloadPrompt.asStateFlow()

    private val _linkContextTarget = MutableStateFlow<LinkContextMenuTarget?>(null)
    val linkContextTarget: StateFlow<LinkContextMenuTarget?> = _linkContextTarget.asStateFlow()

    private val _commands = MutableSharedFlow<BrowserCommand>(extraBufferCapacity = 32)
    val commands: SharedFlow<BrowserCommand> = _commands.asSharedFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    val bookmarks: StateFlow<List<BookmarkEntity>> = repository.bookmarks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bookmarkFolders: StateFlow<List<BookmarkFolderEntity>> = repository.bookmarkFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntity>> = repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val downloadRecords: StateFlow<List<DownloadRecordEntity>> = repository.downloadRecords
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val shortcuts: StateFlow<List<WebsiteShortcut>> = repository.shortcuts
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _browsingViewMode = MutableStateFlow(BrowsingViewMode.AUTOMATIC)
    val browsingViewMode: StateFlow<BrowsingViewMode> = _browsingViewMode.asStateFlow()

    private val _autoPrefersDesktop = MutableStateFlow(false)
    val autoPrefersDesktop: StateFlow<Boolean> = _autoPrefersDesktop.asStateFlow()

    val themeMode: StateFlow<ThemeMode> = repository.themeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemeMode.DARK)

    val downloadPreferences: StateFlow<DownloadPreferences> = repository.downloadPreferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DownloadPreferences())

    val securityPreferences: StateFlow<SecurityPreferencesData> = repository.securityPreferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, SecurityPreferencesData())

    val adBlockerPreferences: StateFlow<AdBlockerPreferences> = repository.adBlockerPreferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, AdBlockerPreferences())

    val savedCredentials: StateFlow<List<SavedCredentialSummary>> = repository.savedCredentials
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val passwordManagerPreferences: StateFlow<PasswordManagerPreferences> =
        repository.passwordManagerPreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, PasswordManagerPreferences())

    private val _isVaultUnlocked = MutableStateFlow(false)
    val isVaultUnlocked: StateFlow<Boolean> = _isVaultUnlocked.asStateFlow()

    private val _biometricCapability = MutableStateFlow(BiometricCapabilityStatus.UNAVAILABLE)
    val biometricCapability: StateFlow<BiometricCapabilityStatus> = _biometricCapability.asStateFlow()

    private val _passwordPromptState = MutableStateFlow<PasswordPromptState?>(null)
    val passwordPromptState: StateFlow<PasswordPromptState?> = _passwordPromptState.asStateFlow()

    private val _securityFeedback = MutableStateFlow(SecurityFeedbackState())
    val securityFeedback: StateFlow<SecurityFeedbackState> = _securityFeedback.asStateFlow()

    private val _autofillSuggestion = MutableStateFlow<AutofillSuggestionState?>(null)
    val autofillSuggestion: StateFlow<AutofillSuggestionState?> = _autofillSuggestion.asStateFlow()

    private val _showAccountPickerDialog = MutableStateFlow(false)
    val showAccountPickerDialog: StateFlow<Boolean> = _showAccountPickerDialog.asStateFlow()

    private val _passwordSavePrompt = MutableStateFlow<PasswordSavePromptState?>(null)
    val passwordSavePrompt: StateFlow<PasswordSavePromptState?> = _passwordSavePrompt.asStateFlow()

    private val _revealedPasswords = MutableStateFlow<Map<Long, String>>(emptyMap())
    val revealedPasswords: StateFlow<Map<Long, String>> = _revealedPasswords.asStateFlow()

    private val _storageSnapshot = MutableStateFlow(StoragePermissionsSnapshot())
    val storageSnapshot: StateFlow<StoragePermissionsSnapshot> = _storageSnapshot.asStateFlow()

    private val _storagePermissionPermanentlyDenied = MutableStateFlow(false)
    val storagePermissionPermanentlyDenied: StateFlow<Boolean> =
        _storagePermissionPermanentlyDenied.asStateFlow()

    val microphonePreferences: StateFlow<MicrophonePreferences> =
        repository.microphonePreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, MicrophonePreferences())

    private val _isMicrophonePermissionGranted = MutableStateFlow(false)
    val isMicrophonePermissionGranted: StateFlow<Boolean> =
        _isMicrophonePermissionGranted.asStateFlow()

    private val _isMicrophonePermissionPermanentlyDenied = MutableStateFlow(false)
    val isMicrophonePermissionPermanentlyDenied: StateFlow<Boolean> =
        _isMicrophonePermissionPermanentlyDenied.asStateFlow()

    private val _pendingSiteMicPrompt = MutableStateFlow<SiteMicrophonePromptState?>(null)
    val pendingSiteMicPrompt: StateFlow<SiteMicrophonePromptState?> =
        _pendingSiteMicPrompt.asStateFlow()

    private val _defaultBrowserStatus = MutableStateFlow(DefaultBrowserStatus())
    val defaultBrowserStatus: StateFlow<DefaultBrowserStatus> =
        _defaultBrowserStatus.asStateFlow()

    val performancePreferences: StateFlow<PerformancePreferences> =
        repository.performancePreferences
            .stateIn(viewModelScope, SharingStarted.Eagerly, PerformancePreferences())

    val performanceMetrics: StateFlow<PerformanceMetricsSnapshot> =
        performanceCoordinator.metricsTracker.metrics

    val preRenderStatus: StateFlow<PreRenderUiStatus> =
        performanceCoordinator.preRenderManager.status

    val downloadTransfers: StateFlow<List<DownloadTransferState>> = downloadCoordinator.transfers

    private val _fileExplorerState = MutableStateFlow(FileExplorerUiState())
    val fileExplorerState: StateFlow<FileExplorerUiState> = _fileExplorerState.asStateFlow()

    private val _internalFilePreview = MutableStateFlow<InternalFilePreviewState?>(null)
    val internalFilePreview: StateFlow<InternalFilePreviewState?> = _internalFilePreview.asStateFlow()

    private val _inAppStoragePickerState = MutableStateFlow<InAppStoragePickerState?>(null)
    val inAppStoragePickerState: StateFlow<InAppStoragePickerState?> =
        _inAppStoragePickerState.asStateFlow()

    private val _isBottomToolbarExpanded = MutableStateFlow(false)
    val isBottomToolbarExpanded: StateFlow<Boolean> = _isBottomToolbarExpanded.asStateFlow()
    private var bottomToolbarAutoCollapseJob: Job? = null
    private var isBottomToolbarInUse: Boolean = false

    private val _homeSearchFocusNonce = MutableStateFlow(0)
    val homeSearchFocusNonce: StateFlow<Int> = _homeSearchFocusNonce.asStateFlow()

    private var pendingProtectedAction: PendingProtectedAction? = null
    private var pendingIncomingExternalUrl: String? = null
    private var pendingWidgetAction: String? = null
    private var lastCompletedSnackTarget: DownloadTransferState? = null
    private val dismissedAutofillTabHosts = mutableMapOf<String, String>()
    private val tabActivationHistory = mutableListOf<String>()
    var pendingCreateDocRequest: DownloadRequest? = null
    var pendingSystemDownloadRequest: DownloadRequest? = null
    var pendingDirectDownload: Pair<DownloadRequest, String>? = null
    var pendingSafTreeDownloadRequest: DownloadRequest? = null
    var pendingSafTargetDirectoryPath: String? = null

    private fun recordActiveTab(tabId: String) {
        tabActivationHistory.removeAll { it == tabId }
        tabActivationHistory.add(tabId)
        _activeTabId.value = tabId
    }

    private val baseUiState = combine(
        _tabs,
        _activeTabId,
        _activeOverlay,
        themeMode,
        bookmarks
    ) { tabs, activeId, overlay, theme, bookmarkList ->
        val currentTab = tabs.firstOrNull { it.id == activeId } ?: tabs.firstOrNull()
        val isBookmarked = currentTab != null &&
            !currentTab.isHomePage &&
            bookmarkList.any { it.url == currentTab.url }
        BrowserUiState(
            tabs = tabs,
            activeTabId = activeId,
            activeOverlay = overlay,
            themeMode = theme,
            isCurrentUrlBookmarked = isBookmarked,
            isInitialized = _isInitialized.value
        )
    }

    val uiState: StateFlow<BrowserUiState> = combine(
        baseUiState,
        browsingViewMode,
        _autoPrefersDesktop
    ) { base, viewMode, autoDesktop ->
        base.copy(
            browsingViewMode = viewMode,
            autoPrefersDesktop = autoDesktop
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, BrowserUiState())

    private val suspendedWebPages = mutableMapOf<String, Pair<String, String>>()
    private val userStoppedTabs = mutableSetOf<String>()
    private val schemelessHttpFallbacks = mutableMapOf<String, Pair<String, String>>()
    private var recentSubmittedCanonicalUrl: String? = null
    private var recentSubmittedAtMs: Long = 0L

    init {
        attachCoordinatorBindings()
        observePerformancePreferences()
        observeOverlayForToolbarTimer()
        restoreTabs()
    }

    private fun observePerformancePreferences() {
        viewModelScope.launch {
            repository.performancePreferences.collect { prefs ->
                performanceCoordinator.metricsTracker.setEnabled(prefs.instrumentationEnabled)
                performanceCoordinator.resourceCache.setEnabled(prefs.cacheEnabled)
                if (!prefs.preRenderEnabled) {
                    performanceCoordinator.preRenderManager.cancelPending("setting_disabled")
                }
            }
        }
    }

    override fun onCleared() {
        performanceCoordinator.preRenderManager.clearAll()
        super.onCleared()
    }

    private fun observeOverlayForToolbarTimer() {
        viewModelScope.launch {
            _activeOverlay.collect { overlay ->
                if (overlay != BrowserOverlay.NONE) {
                    bottomToolbarAutoCollapseJob?.cancel()
                    bottomToolbarAutoCollapseJob = null
                } else if (_isBottomToolbarExpanded.value) {
                    scheduleBottomToolbarAutoCollapse()
                }
            }
        }
    }

    private fun attachCoordinatorBindings() {
        downloadCoordinator.attachDownloadRecordSaver { completed ->
            val savedUri = completed.savedUriString ?: return@attachDownloadRecordSaver
            val cleanSourceUrl = if (completed.url.startsWith("data:", ignoreCase = true) ||
                completed.url.startsWith("blob:", ignoreCase = true)
            ) {
                ""
            } else {
                completed.url
            }
            repository.recordCompletedDownload(
                fileName = completed.fileName,
                mimeType = completed.mimeType,
                sizeBytes = completed.totalBytes,
                folderLabel = completed.destinationLabel.ifBlank { "Downloads" },
                folderPath = completed.folderPathOrUri,
                fileUriString = savedUri,
                sourceUrl = cleanSourceUrl
            )
            if (_activeOverlay.value == BrowserOverlay.DOWNLOADS) {
                refreshExplorerData()
            }
        }
        viewModelScope.launch {
            downloadCoordinator.events.collect { event ->
                when (event) {
                    is DownloadCoordinatorEvent.Message -> {
                        if (event.completedTarget != null) {
                            lastCompletedSnackTarget = event.completedTarget
                        }
                        _snackbarMessages.tryEmit(event.text)
                    }
                }
            }
        }
    }

    private fun restoreTabs() {
        viewModelScope.launch {
            repository.ensureDefaultShortcutsSeeded()
            // Wait for initial shortcuts snapshot emission so home grid is ready immediately
            // Load persisted browsing view mode once cleanly without stale DataStore replay races
            _browsingViewMode.value = repository.browsingViewMode.first()
            repository.shortcuts.first()
            val (savedTabs, savedActiveId) = repository.loadSavedTabs()
            if (savedTabs.isEmpty()) {
                val initialTab = createHomeTabState()
                _tabs.value = listOf(initialTab)
                tabActivationHistory.clear()
                recordActiveTab(initialTab.id)
            } else {
                val restored = savedTabs.map { entity ->
                    BrowserTabState(
                        id = entity.id,
                        title = entity.title,
                        url = entity.url,
                        isHomePage = entity.isHomePage,
                        isSecure = BrowserUrlUtils.isHttps(entity.url),
                        browsingModeOverride = BrowsingViewMode.fromName(entity.browsingModeOverride)
                    )
                }
                _tabs.value = restored
                val resolvedActiveId = restored.firstOrNull { it.id == savedActiveId }?.id
                    ?: restored.first().id
                tabActivationHistory.clear()
                tabActivationHistory.addAll(restored.map { it.id })
                recordActiveTab(resolvedActiveId)
            }
            _isInitialized.value = true
            val queuedIncoming = pendingIncomingExternalUrl
            val queuedWidget = pendingWidgetAction
            pendingIncomingExternalUrl = null
            pendingWidgetAction = null
            if (queuedIncoming != null) {
                applyIncomingExternalUrl(queuedIncoming)
            } else if (queuedWidget != null) {
                applyWidgetLaunchAction(queuedWidget)
            } else {
                persistTabs()
            }
        }
    }

    fun handleWidgetLaunchAction(widgetAction: String) {
        if (!_isInitialized.value) {
            pendingWidgetAction = widgetAction
            return
        }
        applyWidgetLaunchAction(widgetAction)
    }

    private fun applyWidgetLaunchAction(widgetAction: String) {
        when (widgetAction) {
            MdjBrowserWidgetProvider.ACTION_WIDGET_SEARCH -> {
                _showAccountPickerDialog.value = false
                _linkContextTarget.value = null
                _pendingDownloadPrompt.value = null
                val currentActive = uiState.value.activeTab
                if (!currentActive.isHomePage) {
                    createNewTab()
                } else {
                    _activeOverlay.value = BrowserOverlay.NONE
                    collapseBottomToolbar()
                }
                _homeSearchFocusNonce.update { it + 1 }
            }
            MdjBrowserWidgetProvider.ACTION_WIDGET_NEW_TAB -> {
                _showAccountPickerDialog.value = false
                _linkContextTarget.value = null
                _pendingDownloadPrompt.value = null
                createNewTab()
                _homeSearchFocusNonce.update { it + 1 }
            }
            MdjBrowserWidgetProvider.ACTION_WIDGET_BOOKMARKS -> {
                showOverlay(BrowserOverlay.BOOKMARKS)
            }
            MdjBrowserWidgetProvider.ACTION_WIDGET_DOWNLOADS -> {
                openDownloadsExplorer(FileExplorerSection.DOWNLOADS)
            }
        }
    }

    fun openIncomingExternalUrl(rawUrl: String) {
        val cleanUrl = BrowserShareHelper.validateExactWebUrl(rawUrl)
        if (cleanUrl == null) {
            notifyMessage("Ignored shared content without a valid HTTP/HTTPS link")
            return
        }
        if (!_isInitialized.value) {
            pendingIncomingExternalUrl = cleanUrl
            return
        }
        applyIncomingExternalUrl(cleanUrl)
    }

    private fun applyIncomingExternalUrl(cleanUrl: String) {
        _activeOverlay.value = BrowserOverlay.NONE
        _showAccountPickerDialog.value = false
        _linkContextTarget.value = null
        _pendingDownloadPrompt.value = null
        collapseBottomToolbar()

        val existingTab = _tabs.value.firstOrNull { tab ->
            !tab.isHomePage && areIncomingUrlsEquivalent(tab.url, cleanUrl)
        }
        if (existingTab != null) {
            suspendedWebPages.remove(existingTab.id)
            userStoppedTabs.remove(existingTab.id)
            recordActiveTab(existingTab.id)
            updateTab(existingTab.id) { tab ->
                tab.copy(
                    url = cleanUrl,
                    isLoading = true,
                    progress = 0.08f,
                    error = null,
                    isSecure = BrowserUrlUtils.isHttps(cleanUrl)
                )
            }
            val desktopMode = existingTab.resolveDesktopMode(
                browsingViewMode.value,
                _autoPrefersDesktop.value
            )
            _commands.tryEmit(BrowserCommand.LoadUrl(existingTab.id, cleanUrl, desktopMode))
            persistTabs()
            return
        }

        val currentActive = uiState.value.activeTab
        if (currentActive.isHomePage) {
            openUrlInActiveTab(cleanUrl)
        } else {
            openUrlInNewTab(cleanUrl)
        }
    }

    private fun areIncomingUrlsEquivalent(first: String, second: String): Boolean {
        if (first == second) return true
        return first.trimEnd('/') == second.trimEnd('/')
    }

    private fun createHomeTabState(): BrowserTabState = BrowserTabState(
        id = UUID.randomUUID().toString(),
        title = "MDJ Home",
        url = BrowserUrlUtils.HOME_URL,
        isHomePage = true
    )

    fun submitAddressInput(rawInput: String) {
        val resolved = BrowserUrlUtils.resolveInput(rawInput)
        if (resolved == BrowserUrlUtils.HOME_URL) {
            goHome()
        } else {
            val activeId = _activeTabId.value
            if (activeId.isNotBlank()) {
                if (BrowserUrlUtils.isSchemelessWebInput(rawInput)) {
                    val fallback = BrowserUrlUtils.toHttpFallbackUrl(resolved)
                    if (fallback != null) {
                        schemelessHttpFallbacks[activeId] = resolved to fallback
                    } else {
                        schemelessHttpFallbacks.remove(activeId)
                    }
                } else {
                    schemelessHttpFallbacks.remove(activeId)
                }
            }
            openUrlInActiveTab(resolved)
        }
    }

    fun openUrlInActiveTab(url: String) {
        val cleanUrl = if (BrowserUrlUtils.isAllowedWebUrl(url)) {
            url
        } else {
            BrowserUrlUtils.resolveInput(url)
        }
        val activeId = _activeTabId.value
        if (activeId.isBlank()) return
        recentSubmittedCanonicalUrl = PreRenderManager.canonicalizeUrl(cleanUrl)
        recentSubmittedAtMs = System.currentTimeMillis()
        suspendedWebPages.remove(activeId)
        userStoppedTabs.remove(activeId)
        updateTab(activeId) { tab ->
            tab.copy(
                url = cleanUrl,
                title = BrowserUrlUtils.extractHost(cleanUrl),
                isHomePage = false,
                canForwardToWebFromHome = false,
                isLoading = true,
                progress = 0.08f,
                error = null,
                isSecure = BrowserUrlUtils.isHttps(cleanUrl),
                blockedAdsCount = 0
            )
        }
        _activeOverlay.value = BrowserOverlay.NONE
        collapseBottomToolbar()
        val activeTab = _tabs.value.firstOrNull { it.id == activeId }
        val isDesktop = activeTab?.resolveDesktopMode(
            browsingViewMode.value,
            _autoPrefersDesktop.value
        ) ?: (browsingViewMode.value == BrowsingViewMode.DESKTOP ||
            (browsingViewMode.value == BrowsingViewMode.AUTOMATIC && _autoPrefersDesktop.value))
        _commands.tryEmit(BrowserCommand.LoadUrl(activeId, cleanUrl, isDesktop))
        persistTabs()
    }

    fun openUrlInNewTab(url: String) {
        val cleanUrl = if (BrowserUrlUtils.isAllowedWebUrl(url)) {
            url
        } else {
            BrowserUrlUtils.resolveInput(url)
        }
        recentSubmittedCanonicalUrl = PreRenderManager.canonicalizeUrl(cleanUrl)
        recentSubmittedAtMs = System.currentTimeMillis()
        val newTab = BrowserTabState(
            id = UUID.randomUUID().toString(),
            title = BrowserUrlUtils.extractHost(cleanUrl),
            url = cleanUrl,
            isHomePage = false,
            isLoading = true,
            progress = 0.08f,
            isSecure = BrowserUrlUtils.isHttps(cleanUrl)
        )
        _tabs.update { it + newTab }
        recordActiveTab(newTab.id)
        _activeOverlay.value = BrowserOverlay.NONE
        collapseBottomToolbar()
        val isDesktop = newTab.resolveDesktopMode(
            browsingViewMode.value,
            _autoPrefersDesktop.value
        )
        _commands.tryEmit(BrowserCommand.LoadUrl(newTab.id, cleanUrl, isDesktop))
        persistTabs()
    }

    fun createNewTab() {
        val newTab = createHomeTabState()
        _tabs.update { it + newTab }
        recordActiveTab(newTab.id)
        _activeOverlay.value = BrowserOverlay.NONE
        collapseBottomToolbar()
        persistTabs()
    }

    fun switchTab(tabId: String) {
        if (_tabs.value.any { it.id == tabId }) {
            recordActiveTab(tabId)
            _activeOverlay.value = BrowserOverlay.NONE
            collapseBottomToolbar()
            _showAccountPickerDialog.value = false
            if (_autofillSuggestion.value?.tabId != tabId) {
                _autofillSuggestion.value = null
            }
            persistTabs()
        }
    }

    fun closeTab(tabId: String) {
        val currentList = _tabs.value
        val index = currentList.indexOfFirst { it.id == tabId }
        if (index == -1) return

        if (_activeTabId.value == tabId) {
            performanceCoordinator.preRenderManager.cancelPending("tab_closed")
        }
        suspendedWebPages.remove(tabId)
        userStoppedTabs.remove(tabId)
        schemelessHttpFallbacks.remove(tabId)
        dismissedAutofillTabHosts.remove(tabId)
        if (_autofillSuggestion.value?.tabId == tabId) {
            _autofillSuggestion.value = null
            _showAccountPickerDialog.value = false
        }
        if (_passwordSavePrompt.value?.tabId == tabId) {
            _passwordSavePrompt.value = null
        }
        _commands.tryEmit(BrowserCommand.DestroyTab(tabId))
        tabActivationHistory.removeAll { it == tabId }

        val remaining = currentList.filterNot { it.id == tabId }
        if (remaining.isEmpty()) {
            val freshHome = createHomeTabState()
            _tabs.value = listOf(freshHome)
            tabActivationHistory.clear()
            recordActiveTab(freshHome.id)
            _activeOverlay.value = BrowserOverlay.NONE
            collapseBottomToolbar()
        } else {
            _tabs.value = remaining
            if (_activeTabId.value == tabId) {
                val previousActiveId = tabActivationHistory.lastOrNull { candidateId ->
                    remaining.any { it.id == candidateId }
                } ?: remaining[(index - 1).coerceAtLeast(0).coerceAtMost(remaining.lastIndex)].id
                recordActiveTab(previousActiveId)
                collapseBottomToolbar()
            }
        }
        persistTabs()
    }

    fun closeAllTabs() {
        performanceCoordinator.preRenderManager.cancelPending("all_tabs_closed")
        val oldIds = _tabs.value.map { it.id }
        oldIds.forEach {
            suspendedWebPages.remove(it)
            userStoppedTabs.remove(it)
            schemelessHttpFallbacks.remove(it)
            dismissedAutofillTabHosts.remove(it)
            _commands.tryEmit(BrowserCommand.DestroyTab(it))
        }
        _autofillSuggestion.value = null
        _showAccountPickerDialog.value = false
        _passwordSavePrompt.value = null
        val freshHome = createHomeTabState()
        _tabs.value = listOf(freshHome)
        tabActivationHistory.clear()
        recordActiveTab(freshHome.id)
        _activeOverlay.value = BrowserOverlay.NONE
        collapseBottomToolbar()
        persistTabs()
    }

    fun goHome() {
        val activeId = _activeTabId.value
        val tab = _tabs.value.firstOrNull { it.id == activeId } ?: return
        performanceCoordinator.preRenderManager.cancelPending("navigated_home")
        if (!tab.isHomePage && BrowserUrlUtils.isAllowedWebUrl(tab.url)) {
            suspendedWebPages[activeId] = tab.url to tab.title
        }
        if (_autofillSuggestion.value?.tabId == activeId) {
            _autofillSuggestion.value = null
            _showAccountPickerDialog.value = false
        }
        if (_passwordSavePrompt.value?.tabId == activeId) {
            _passwordSavePrompt.value = null
        }
        updateTab(activeId) {
            it.copy(
                isHomePage = true,
                url = BrowserUrlUtils.HOME_URL,
                title = "MDJ Home",
                isLoading = false,
                progress = 0f,
                error = null,
                canForwardToWebFromHome = suspendedWebPages.containsKey(activeId),
                isSecure = false
            )
        }
        _activeOverlay.value = BrowserOverlay.NONE
        collapseBottomToolbar()
        persistTabs()
    }

    fun goBack(): Boolean {
        if (_passwordPromptState.value != null) {
            dismissPasswordPrompt()
            return true
        }
        if (_showAccountPickerDialog.value) {
            _showAccountPickerDialog.value = false
            return true
        }
        if (_passwordSavePrompt.value != null) {
            _passwordSavePrompt.value = null
            return true
        }
        if (_linkContextTarget.value != null) {
            _linkContextTarget.value = null
            return true
        }
        if (_inAppStoragePickerState.value != null) {
            _inAppStoragePickerState.value = null
            return true
        }
        if (_pendingDownloadPrompt.value != null) {
            dismissDownloadPrompt()
            return true
        }
        if (_internalFilePreview.value != null) {
            _internalFilePreview.value = null
            return true
        }
        if (_activeOverlay.value == BrowserOverlay.DOWNLOADS &&
            _fileExplorerState.value.activeSection == FileExplorerSection.FOLDERS &&
            _fileExplorerState.value.canNavigateUp
        ) {
            navigateExplorerUp()
            return true
        }
        if (_activeOverlay.value != BrowserOverlay.NONE) {
            dismissOverlay()
            return true
        }
        val currentTabs = _tabs.value
        val tab = uiState.value.activeTab

        return when {
            tab.canGoBackInWebView -> {
                updateTab(tab.id) { it.copy(error = null) }
                _commands.tryEmit(BrowserCommand.GoBack(tab.id))
                true
            }
            !tab.isHomePage && currentTabs.size > 1 -> {
                closeTab(tab.id)
                true
            }
            tab.isHomePage && !tab.canForwardToWebFromHome && currentTabs.size > 1 -> {
                closeTab(tab.id)
                true
            }
            else -> false
        }
    }

    fun goForward() {
        val tab = uiState.value.activeTab
        if (tab.isHomePage && tab.canForwardToWebFromHome) {
            val saved = suspendedWebPages.remove(tab.id) ?: return
            updateTab(tab.id) {
                it.copy(
                    isHomePage = false,
                    url = saved.first,
                    title = saved.second,
                    canForwardToWebFromHome = false,
                    error = null,
                    isSecure = BrowserUrlUtils.isHttps(saved.first)
                )
            }
            collapseBottomToolbar()
            persistTabs()
        } else if (!tab.isHomePage && tab.canGoForwardInWebView) {
            updateTab(tab.id) { it.copy(error = null) }
            collapseBottomToolbar()
            _commands.tryEmit(BrowserCommand.GoForward(tab.id))
        }
    }

    fun reloadOrStop() {
        val tab = uiState.value.activeTab
        if (tab.isHomePage) return
        if (tab.isLoading) {
            userStoppedTabs.add(tab.id)
            updateTab(tab.id) {
                it.copy(isLoading = false, progress = 0f)
            }
            _commands.tryEmit(BrowserCommand.StopLoading(tab.id))
        } else {
            userStoppedTabs.remove(tab.id)
            updateTab(tab.id) {
                it.copy(isLoading = true, progress = 0.08f, error = null)
            }
            if (tab.error != null) {
                val isDesktop = tab.resolveDesktopMode(
                    browsingViewMode.value,
                    _autoPrefersDesktop.value
                )
                _commands.tryEmit(BrowserCommand.LoadUrl(tab.id, tab.error.failingUrl, isDesktop))
            } else {
                _commands.tryEmit(BrowserCommand.Reload(tab.id))
            }
        }
    }

    fun retryFailedPage() {
        val tab = uiState.value.activeTab
        val failingUrl = tab.error?.failingUrl ?: tab.url
        if (BrowserUrlUtils.isAllowedWebUrl(failingUrl)) {
            openUrlInActiveTab(failingUrl)
        }
    }

    fun tryAlternateErrorUrl() {
        val altUrl = uiState.value.activeTab.error?.alternateUrl ?: return
        if (BrowserUrlUtils.isAllowedWebUrl(altUrl)) {
            openUrlInActiveTab(altUrl)
        }
    }

    fun onWebPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) return
        if (recentSubmittedCanonicalUrl == PreRenderManager.canonicalizeUrl(url)) {
            recentSubmittedCanonicalUrl = null
        }
        userStoppedTabs.remove(tabId)
        if (tabId == _activeTabId.value) {
            collapseBottomToolbar()
        }
        val newHost = PasswordManagerEngine.parseDomainKey(url)?.canonicalHost
        if (_autofillSuggestion.value?.tabId == tabId) {
            _autofillSuggestion.value = null
            _showAccountPickerDialog.value = false
        }
        if (newHost != null && dismissedAutofillTabHosts[tabId] != newHost) {
            dismissedAutofillTabHosts.remove(tabId)
        }
        updateTab(tabId) { tab ->
            if (tab.isHomePage) return@updateTab tab
            tab.copy(
                url = url,
                isLoading = true,
                progress = 0.1f,
                error = null,
                canGoBackInWebView = canGoBack,
                canGoForwardInWebView = canGoForward,
                isSecure = BrowserUrlUtils.isHttps(url),
                blockedAdsCount = if (tab.url != url) 0 else tab.blockedAdsCount
            )
        }
    }

    fun onWebProgressChanged(tabId: String, progress: Float) {
        updateTab(tabId) { tab ->
            if (tab.isHomePage) return@updateTab tab
            val clamped = progress.coerceIn(0f, 1f)
            tab.copy(
                progress = clamped,
                isLoading = clamped < 1f
            )
        }
    }

    fun onWebTitleReceived(tabId: String, title: String) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty() || cleanTitle == "about:blank") return
        updateTab(tabId) { tab ->
            if (tab.isHomePage) return@updateTab tab
            tab.copy(title = cleanTitle)
        }
        persistTabs()
    }

    fun onWebPageFinished(
        tabId: String,
        url: String,
        title: String?,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) return
        val resolvedTitle = title?.trim()?.takeIf { it.isNotEmpty() && it != "about:blank" }
            ?: BrowserUrlUtils.extractHost(url)
        var shouldRecordHistory = false

        updateTab(tabId) { tab ->
            if (tab.isHomePage) return@updateTab tab
            shouldRecordHistory = tab.error == null
            tab.copy(
                url = url,
                title = resolvedTitle,
                isLoading = false,
                progress = 1f,
                canGoBackInWebView = canGoBack,
                canGoForwardInWebView = canGoForward,
                isSecure = BrowserUrlUtils.isHttps(url)
            )
        }

        if (shouldRecordHistory) {
            schemelessHttpFallbacks.remove(tabId)
            viewModelScope.launch {
                repository.recordHistory(resolvedTitle, url)
            }
        }
        persistTabs()
    }

    fun onWebNavigationHistoryChanged(
        tabId: String,
        url: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        if (!BrowserUrlUtils.isAllowedWebUrl(url)) return
        updateTab(tabId) { tab ->
            if (tab.isHomePage) return@updateTab tab
            tab.copy(
                url = url,
                canGoBackInWebView = canGoBack,
                canGoForwardInWebView = canGoForward,
                isSecure = BrowserUrlUtils.isHttps(url)
            )
        }
    }

    fun onWebPageError(tabId: String, error: WebPageError) {
        if (!error.isSslError && userStoppedTabs.remove(tabId)) {
            return
        }
        val pendingFallback = schemelessHttpFallbacks.remove(tabId)
        if (!error.isSslError && error.canAutoFallbackToHttp && pendingFallback != null) {
            val expectedHost = BrowserUrlUtils.extractHost(pendingFallback.first)
            val failingHost = BrowserUrlUtils.extractHost(error.failingUrl)
            if (expectedHost.equals(failingHost, ignoreCase = true)) {
                val httpUrl = pendingFallback.second
                updateTab(tabId) { tab ->
                    if (tab.isHomePage) return@updateTab tab
                    tab.copy(
                        url = httpUrl,
                        title = BrowserUrlUtils.extractHost(httpUrl),
                        isLoading = true,
                        progress = 0.08f,
                        error = null,
                        isSecure = false
                    )
                }
                val isDesktop = _tabs.value.firstOrNull { it.id == tabId }
                    ?.resolveDesktopMode(browsingViewMode.value, _autoPrefersDesktop.value)
                    ?: false
                _commands.tryEmit(BrowserCommand.LoadUrl(tabId, httpUrl, isDesktop))
                persistTabs()
                return
            }
        }
        val enrichedError = if (!error.isSslError &&
            error.alternateUrl == null &&
            error.failingUrl.startsWith("https://", ignoreCase = true)
        ) {
            val httpAlt = BrowserUrlUtils.toHttpFallbackUrl(error.failingUrl)
            error.copy(
                alternateUrl = httpAlt,
                alternateActionLabel = if (httpAlt != null) "Try HTTP" else null
            )
        } else {
            error
        }
        updateTab(tabId) { tab ->
            if (tab.isHomePage) return@updateTab tab
            tab.copy(
                isLoading = false,
                progress = 0f,
                error = enrichedError,
                isSecure = if (enrichedError.isSslError) false else tab.isSecure
            )
        }
    }

    // --- Sharing across all link types ---

    fun shareCurrentPage() {
        val tab = uiState.value.activeTab
        if (tab.isHomePage || tab.url == BrowserUrlUtils.HOME_URL) return
        _commands.tryEmit(BrowserCommand.ShareUrl(url = tab.url, title = tab.title))
    }

    fun shareUrl(url: String, title: String? = null) {
        if (url.isBlank() || url == BrowserUrlUtils.HOME_URL) return
        _commands.tryEmit(BrowserCommand.ShareUrl(url = url, title = title))
    }

    fun copyUrl(url: String) {
        if (url.isBlank()) return
        _commands.tryEmit(BrowserCommand.CopyUrl(url))
    }

    fun onLinkLongPressed(target: LinkContextMenuTarget) {
        _linkContextTarget.value = target
    }

    fun dismissLinkContextMenu() {
        _linkContextTarget.value = null
    }

    fun downloadLinkFromContextMenu(url: String) {
        _linkContextTarget.value = null
        val cleanUrl = url.trim()
        if (cleanUrl.startsWith("blob:", ignoreCase = true)) {
            val activeTab = uiState.value.activeTab
            if (activeTab.isHomePage || !BrowserUrlUtils.isAllowedWebUrl(activeTab.url)) {
                notifyMessage("Blob links can only be downloaded from the webpage that created them")
                return
            }
            _commands.tryEmit(
                BrowserCommand.FetchBlobDownload(
                    tabId = activeTab.id,
                    blobUrl = cleanUrl
                )
            )
            return
        }
        if (!BrowserDownloadHelper.isSupportedDownloadUrl(cleanUrl)) {
            notifyMessage("Only HTTP/HTTPS and data links can be downloaded")
            return
        }
        val guessed = BrowserDownloadHelper.resolveDownloadFileName(cleanUrl, null, null)
        val mime = BrowserDownloadHelper.resolveEffectiveMimeType(guessed, null)
        val currentPageUrl = uiState.value.activeTab.url
            .takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
            .orEmpty()
        onDownloadRequested(
            DownloadRequest(
                url = cleanUrl,
                userAgent = "",
                contentDisposition = "",
                mimeType = mime,
                fileName = guessed,
                refererUrl = currentPageUrl
            )
        )
    }

    // --- Download Picker, Destination Modes & Progress ---

    fun onDownloadRequested(request: DownloadRequest) {
        val prefs = downloadPreferences.value
        val trimmedUrl = request.url.trim()
        val isBlobUrl = trimmedUrl.startsWith("blob:", ignoreCase = true)
        val isBlob = isBlobUrl || !request.blobTransferId.isNullOrBlank()
        if (isBlobUrl &&
            !BlobDownloadStagingStore.getInstance(repository.appContext)
                .hasActiveOrReadySession(request.blobTransferId)
        ) {
            com.mdj.minibrowser.download.MdjBlobDiag.error(
                8,
                "VM_DOWNLOAD_REJECT_UNBRIDGED_BLOB",
                request.diagTraceId,
                request.blobTransferId,
                null,
                "file=${request.fileName} url=${com.mdj.minibrowser.download.MdjBlobDiag.describeUrl(trimmedUrl)}"
            )
            onBlobDownloadFailed(
                fileName = request.fileName,
                mimeType = request.mimeType,
                message = "Unable to fetch blob download from page.",
                blobUrl = trimmedUrl
            )
            return
        }
        if (isBlob) {
            com.mdj.minibrowser.download.MdjBlobDiag.stage(
                8,
                "VM_DOWNLOAD_REQUESTED",
                request.diagTraceId,
                request.blobTransferId,
                null,
                "mode=${prefs.mode} file=${request.fileName} mime=${request.mimeType} hasCustomFolder=${!prefs.customFolderUri.isNullOrBlank()}"
            )
        }
        when (prefs.mode) {
            DownloadMode.ASK_FILE_PICKER -> {
                _pendingDownloadPrompt.value = request
            }
            DownloadMode.CUSTOM_FOLDER -> {
                val uri = prefs.customFolderUri
                if (!uri.isNullOrBlank()) {
                    _commands.tryEmit(BrowserCommand.LaunchCustomTreeDownload(request, uri))
                } else {
                    _pendingDownloadPrompt.value = request
                }
            }
            DownloadMode.SYSTEM_DOWNLOADS -> {
                _commands.tryEmit(BrowserCommand.LaunchSystemDownload(request))
            }
        }
    }

    fun onBlobDownloadFailed(
        fileName: String,
        mimeType: String,
        message: String,
        blobUrl: String = ""
    ) {
        val cleanMessage = message.trim().ifBlank { "Unable to read blob download from page" }
        com.mdj.minibrowser.download.MdjBlobDiag.error(
            5,
            "VM_BLOB_FAILED",
            null,
            null,
            null,
            "file=$fileName mime=$mimeType msg=$cleanMessage url=${com.mdj.minibrowser.download.MdjBlobDiag.describeUrl(blobUrl)}"
        )
        downloadCoordinator.recordImmediateFailure(
            fileName = fileName,
            mimeType = mimeType,
            errorMessage = cleanMessage,
            sourceUrl = blobUrl
        )
    }

    fun dismissDownloadPrompt() {
        val pending = _pendingDownloadPrompt.value
        _pendingDownloadPrompt.value = null
        pending?.blobTransferId?.let { blobId ->
            com.mdj.minibrowser.download.MdjBlobDiag.warn(8, "VM_PROMPT_DISMISSED", pending.diagTraceId, blobId, null, "canceling_staging")
            BlobDownloadStagingStore.getInstance(repository.appContext).cancelTransfer(blobId)
        }
    }

    fun confirmDownloadWithFilePicker(editedFileName: String) {
        val current = _pendingDownloadPrompt.value ?: return
        _pendingDownloadPrompt.value = null
        val safeName = BrowserDownloadHelper.sanitizeFileName(editedFileName.ifBlank { current.fileName })
        val updated = current.copy(
            fileName = safeName,
            mimeType = BrowserDownloadHelper.resolveEffectiveMimeType(safeName, current.mimeType)
        )
        _commands.tryEmit(BrowserCommand.LaunchCreateDocumentDownload(updated))
    }

    fun openInAppSaveLocationPicker(editedFileName: String) {
        val current = _pendingDownloadPrompt.value ?: return
        _pendingDownloadPrompt.value = null
        val safeName = BrowserDownloadHelper.sanitizeFileName(editedFileName.ifBlank { current.fileName })
        val updated = current.copy(
            fileName = safeName,
            mimeType = BrowserDownloadHelper.resolveEffectiveMimeType(safeName, current.mimeType)
        )
        openInAppStoragePickerInternal(
            purpose = InAppStoragePickerPurpose.SAVE_DOWNLOAD_FILE,
            targetKind = null,
            downloadRequest = updated,
            editedFileName = safeName
        )
    }

    fun openInAppSaveLocationPickerForRequest(request: DownloadRequest) {
        val safeName = BrowserDownloadHelper.sanitizeFileName(request.fileName)
        openInAppStoragePickerInternal(
            purpose = InAppStoragePickerPurpose.SAVE_DOWNLOAD_FILE,
            targetKind = null,
            downloadRequest = request.copy(fileName = safeName),
            editedFileName = safeName
        )
    }

    fun confirmDownloadToSystemDownloads(editedFileName: String) {
        val current = _pendingDownloadPrompt.value ?: return
        _pendingDownloadPrompt.value = null
        val safeName = BrowserDownloadHelper.sanitizeFileName(editedFileName.ifBlank { current.fileName })
        val updated = current.copy(
            fileName = safeName,
            mimeType = BrowserDownloadHelper.resolveEffectiveMimeType(safeName, current.mimeType)
        )
        _commands.tryEmit(BrowserCommand.LaunchSystemDownload(updated))
    }

    fun confirmDownloadToCustomFolder(editedFileName: String) {
        val current = _pendingDownloadPrompt.value ?: return
        val folderUri = downloadPreferences.value.customFolderUri ?: return
        _pendingDownloadPrompt.value = null
        val safeName = BrowserDownloadHelper.sanitizeFileName(editedFileName.ifBlank { current.fileName })
        val updated = current.copy(
            fileName = safeName,
            mimeType = BrowserDownloadHelper.resolveEffectiveMimeType(safeName, current.mimeType)
        )
        _commands.tryEmit(BrowserCommand.LaunchCustomTreeDownload(updated, folderUri))
    }

    fun enqueueManagedSystemDownload(request: DownloadRequest): String {
        return downloadCoordinator.enqueueSystemDownloads(request)
    }

    fun enqueueManagedCustomTreeDownload(
        request: DownloadRequest,
        treeUriString: String,
        folderLabel: String
    ): String {
        return downloadCoordinator.enqueueCustomTree(request, treeUriString, folderLabel)
    }

    fun enqueueManagedDirectDirectoryDownload(
        request: DownloadRequest,
        directoryPath: String,
        folderLabel: String
    ): String {
        return downloadCoordinator.enqueueDirectDirectory(request, directoryPath, folderLabel)
    }

    fun enqueueManagedSafUriDownload(
        request: DownloadRequest,
        destinationUriString: String,
        folderLabel: String = "Selected Location"
    ): String {
        return downloadCoordinator.enqueueSafUri(request, destinationUriString, folderLabel)
    }

    fun openLastCompletedDownload() {
        lastCompletedSnackTarget?.let { openDownloadedTransfer(it) }
    }

    fun startDownloadTransfer(
        request: DownloadRequest,
        destinationLabel: String,
        folderPathOrUri: String = ""
    ): String {
        return downloadCoordinator.startManualTransfer(request, destinationLabel, folderPathOrUri)
    }

    fun updateDownloadProgress(id: String, downloadedBytes: Long, totalBytes: Long) {
        downloadCoordinator.updateTransferProgress(id, downloadedBytes, totalBytes)
    }

    fun completeDownloadTransfer(
        id: String,
        finalFileName: String,
        mimeType: String,
        totalBytes: Long,
        savedUriString: String?,
        folderLabel: String? = null,
        folderPathOrUri: String? = null
    ) {
        downloadCoordinator.completeTransfer(
            id = id,
            finalFileName = finalFileName,
            mimeType = mimeType,
            totalBytes = totalBytes,
            savedUriString = savedUriString,
            folderLabel = folderLabel,
            folderPathOrUri = folderPathOrUri,
            emitTerminalAlert = false
        )?.let { lastCompletedSnackTarget = it }
    }

    fun failDownloadTransfer(id: String, errorMessage: String) {
        downloadCoordinator.failTransfer(id, errorMessage, emitTerminalAlert = false)
    }

    fun pauseDownloadTransfer(id: String) {
        if (downloadCoordinator.pauseTransfer(id)) {
            _commands.tryEmit(BrowserCommand.CancelDownload(id))
        }
    }

    fun cancelDownloadTransfer(id: String) {
        if (downloadCoordinator.cancelTransfer(id)) {
            _commands.tryEmit(BrowserCommand.CancelDownload(id))
        }
    }

    fun resumeDownloadTransfer(id: String) {
        if (downloadCoordinator.resumeManagedTransfer(id)) {
            return
        }
        val transfer = downloadTransfers.value.firstOrNull { it.id == id } ?: return
        val existingRequest = downloadCoordinator.getRequest(id) ?: DownloadRequest(
            url = transfer.url,
            userAgent = "",
            contentDisposition = "",
            mimeType = transfer.mimeType,
            fileName = transfer.fileName
        )
        if (existingRequest.url.trim().startsWith("blob:", ignoreCase = true) &&
            !BlobDownloadStagingStore.getInstance(repository.appContext)
                .hasActiveOrReadySession(existingRequest.blobTransferId)
        ) {
            notifyMessage("Temporary blob download expired — click Download on the page again")
            return
        }
        val savedDest = transfer.folderPathOrUri.trim()
        dismissDownloadTransfer(id)
        when {
            savedDest == MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION -> {
                _commands.tryEmit(BrowserCommand.LaunchSystemDownload(existingRequest))
            }
            savedDest.startsWith("content://") -> {
                _commands.tryEmit(BrowserCommand.LaunchCustomTreeDownload(existingRequest, savedDest))
            }
            savedDest.isNotBlank() -> {
                _commands.tryEmit(BrowserCommand.LaunchDirectDirectoryDownload(existingRequest, savedDest))
            }
            else -> {
                onDownloadRequested(existingRequest)
            }
        }
    }

    fun startManualUrlDownload(rawUrl: String, customFileName: String = ""): Boolean {
        if (rawUrl.trim().startsWith("blob:", ignoreCase = true)) {
            notifyMessage("Blob links can only be downloaded directly from the webpage that created them")
            return false
        }
        val currentPageUrl = uiState.value.activeTab.url
            .takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
            .orEmpty()
        val request = BrowserDownloadHelper.buildManualDownloadRequest(
            rawUrl = rawUrl,
            customFileName = customFileName,
            refererUrl = currentPageUrl
        )
        if (request == null) {
            notifyMessage("Enter a valid HTTP, HTTPS, or Data download URL")
            return false
        }
        onDownloadRequested(request)
        return true
    }

    fun redownloadExplorerEntry(entry: ExplorerEntry) {
        val sourceUrl = entry.sourceUrl.trim()
        if (sourceUrl.startsWith("blob:", ignoreCase = true)) {
            notifyMessage("Blob links cannot be re-downloaded after leaving the page")
            return
        }
        if (!BrowserDownloadHelper.isSupportedDownloadUrl(sourceUrl)) {
            notifyMessage("Source URL is unavailable for this file")
            return
        }
        val effectiveMime = BrowserDownloadHelper.resolveEffectiveMimeType(entry.name, entry.mimeType)
        onDownloadRequested(
            DownloadRequest(
                url = sourceUrl,
                userAgent = "",
                contentDisposition = "",
                mimeType = effectiveMime,
                fileName = entry.name
            )
        )
    }

    fun retryDownloadTransfer(id: String) {
        if (downloadCoordinator.retryManagedTransfer(id)) {
            return
        }
        val transfer = downloadTransfers.value.firstOrNull { it.id == id }
        val existingRequest = downloadCoordinator.getRequest(id)
            ?: transfer?.let { state ->
                DownloadRequest(
                    url = state.url,
                    userAgent = "",
                    contentDisposition = "",
                    mimeType = state.mimeType,
                    fileName = state.fileName
                )
            }
            ?: return
        if (existingRequest.url.trim().startsWith("blob:", ignoreCase = true) &&
            !BlobDownloadStagingStore.getInstance(repository.appContext)
                .hasActiveOrReadySession(existingRequest.blobTransferId)
        ) {
            notifyMessage("Temporary blob download expired — click Download on the page again")
            return
        }
        dismissDownloadTransfer(id)
        onDownloadRequested(existingRequest)
    }

    fun saveTransferWithPicker(id: String) {
        val existingRequest = downloadCoordinator.getRequest(id)
            ?: downloadTransfers.value.firstOrNull { it.id == id }?.let { state ->
                DownloadRequest(
                    url = state.url,
                    userAgent = "",
                    contentDisposition = "",
                    mimeType = state.mimeType,
                    fileName = state.fileName
                )
            }
            ?: return
        if (existingRequest.url.trim().startsWith("blob:", ignoreCase = true) &&
            !BlobDownloadStagingStore.getInstance(repository.appContext)
                .hasActiveOrReadySession(existingRequest.blobTransferId)
        ) {
            notifyMessage("Temporary blob download expired — click Download on the page again")
            return
        }
        downloadCoordinator.dismissTransfer(id, cancelBlobStaging = false)
        _commands.tryEmit(BrowserCommand.LaunchCreateDocumentDownload(existingRequest))
    }

    fun openDownloadedTransfer(transfer: DownloadTransferState) {
        val uri = transfer.savedUriString
        if (!uri.isNullOrBlank()) {
            openFileInsideBrowser(
                fileName = transfer.fileName,
                uriString = uri,
                mimeType = transfer.mimeType,
                sizeBytes = transfer.totalBytes.coerceAtLeast(transfer.downloadedBytes),
                downloadedAt = System.currentTimeMillis(),
                folderLabel = transfer.destinationLabel,
                folderPathOrUri = transfer.folderPathOrUri
            )
        } else {
            openDownloadsExplorer(FileExplorerSection.DOWNLOADS)
        }
    }

    fun openSavedFileInApp(
        uriString: String,
        fileName: String,
        mimeType: String,
        sizeBytes: Long = 0L,
        folderLabel: String = "Downloads",
        folderPathOrUri: String = ""
    ) {
        openFileInsideBrowser(
            fileName = fileName,
            uriString = uriString,
            mimeType = mimeType,
            sizeBytes = sizeBytes,
            downloadedAt = System.currentTimeMillis(),
            folderLabel = folderLabel,
            folderPathOrUri = folderPathOrUri
        )
    }

    fun openSavedDownloadRecord(record: DownloadRecordEntity) {
        openFileInsideBrowser(
            fileName = record.fileName,
            uriString = record.fileUriString,
            mimeType = record.mimeType,
            sizeBytes = record.sizeBytes,
            downloadedAt = record.downloadedAt,
            folderLabel = record.folderLabel,
            folderPathOrUri = record.folderPath
        )
    }

    fun openExplorerEntry(entry: ExplorerEntry) {
        if (entry.isDirectory) {
            openExplorerFolder(entry)
        } else {
            openFileInsideBrowser(
                fileName = entry.name,
                uriString = entry.uriString,
                mimeType = entry.mimeType,
                sizeBytes = entry.sizeBytes,
                downloadedAt = entry.modifiedAt,
                folderLabel = entry.folderLabel.ifBlank { _fileExplorerState.value.currentLocationLabel },
                folderPathOrUri = entry.folderPathOrUri.ifBlank { _fileExplorerState.value.currentLocationPathOrUri }
            )
        }
    }

    private fun openFileInsideBrowser(
        fileName: String,
        uriString: String,
        mimeType: String,
        sizeBytes: Long,
        downloadedAt: Long,
        folderLabel: String,
        folderPathOrUri: String
    ) {
        val resolvedMime = BrowserDownloadHelper.resolveEffectiveMimeType(fileName, mimeType)
        val kind = MdjFileExplorerHelper.classifyViewerKind(fileName, resolvedMime)
        _internalFilePreview.value = InternalFilePreviewState(
            fileName = fileName,
            uriString = uriString,
            mimeType = resolvedMime,
            sizeBytes = sizeBytes.coerceAtLeast(0L),
            downloadedAt = downloadedAt,
            folderLabel = folderLabel.ifBlank { "Downloads" },
            folderPathOrUri = folderPathOrUri,
            viewerKind = kind,
            isLoading = true
        )
        viewModelScope.launch {
            val loaded = MdjFileExplorerHelper.loadInternalFilePreview(
                context = repository.appContext,
                fileName = fileName,
                uriString = uriString,
                mimeType = resolvedMime,
                sizeBytes = sizeBytes,
                downloadedAt = downloadedAt,
                folderLabel = folderLabel.ifBlank { "Downloads" },
                folderPathOrUri = folderPathOrUri
            )
            _internalFilePreview.value = loaded
        }
    }

    fun dismissInternalFilePreview() {
        _internalFilePreview.value = null
    }

    fun openCurrentPreviewExternally() {
        val preview = _internalFilePreview.value ?: return
        _commands.tryEmit(BrowserCommand.OpenDownloadedUri(preview.uriString, preview.mimeType))
    }

    fun openEntryExternally(entry: ExplorerEntry) {
        if (entry.isDirectory) return
        _commands.tryEmit(BrowserCommand.OpenDownloadedUri(entry.uriString, entry.mimeType))
    }

    fun shareCurrentPreviewFile() {
        val preview = _internalFilePreview.value ?: return
        _commands.tryEmit(
            BrowserCommand.ShareFile(
                uriString = preview.uriString,
                mimeType = preview.mimeType,
                fileName = preview.fileName
            )
        )
    }

    fun shareExplorerEntry(entry: ExplorerEntry) {
        if (entry.isDirectory) return
        _commands.tryEmit(
            BrowserCommand.ShareFile(
                uriString = entry.uriString,
                mimeType = entry.mimeType,
                fileName = entry.name
            )
        )
    }

    fun openDownloadsExplorer(
        initialSection: FileExplorerSection = FileExplorerSection.DOWNLOADS,
        targetFolderPathOrUri: String? = null,
        targetFolderLabel: String? = null
    ) {
        _linkContextTarget.value = null
        _pendingDownloadPrompt.value = null
        _showAccountPickerDialog.value = false

        val appCtx = repository.appContext
        val snapshot = BrowserDownloadHelper.buildStorageSnapshot(appCtx)
        _storageSnapshot.value = snapshot
        val shortcuts = MdjFileExplorerHelper.discoverExplorerRoots(appCtx, snapshot)

        val resolvedTarget = targetFolderPathOrUri?.trim()?.takeIf { it.isNotBlank() }
            ?: _fileExplorerState.value.currentLocationPathOrUri.takeIf { it.isNotBlank() }
            ?: MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION

        val matchingShortcut = shortcuts.firstOrNull {
            it.pathOrUri == resolvedTarget ||
                (resolvedTarget.startsWith(it.pathOrUri.trimEnd('/') + "/") && it.pathOrUri != MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION)
        }
        val resolvedRoot = matchingShortcut?.pathOrUri
            ?: if (resolvedTarget == MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION) {
                MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION
            } else {
                resolvedTarget
            }
        val resolvedLabel = targetFolderLabel?.takeIf { it.isNotBlank() }
            ?: matchingShortcut?.label
            ?: if (resolvedTarget == MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION) {
                "Device Downloads"
            } else {
                BrowserDownloadHelper.extractTreeFolderLabel(
                    if (resolvedTarget.startsWith("content://") || resolvedTarget.startsWith("file://")) {
                        android.net.Uri.parse(resolvedTarget)
                    } else {
                        android.net.Uri.fromFile(java.io.File(resolvedTarget))
                    }
                )
            }

        _fileExplorerState.update {
            it.copy(
                activeSection = initialSection,
                currentLocationLabel = resolvedLabel,
                currentLocationPathOrUri = resolvedTarget,
                rootLocationPathOrUri = resolvedRoot,
                canNavigateUp = resolvedTarget != resolvedRoot,
                navigationHistory = emptyList(),
                locationShortcuts = shortcuts,
                selectionMode = false,
                selectedEntryIds = emptySet(),
                isLoadingFolder = true,
                folderErrorMessage = null
            )
        }
        _activeOverlay.value = BrowserOverlay.DOWNLOADS
        refreshExplorerData()
    }

    fun openFolderInExplorer(folderPathOrUri: String?, folderLabel: String? = null) {
        val cleanPath = folderPathOrUri?.trim()?.takeIf { it.isNotBlank() }
        val resolvedTarget = when {
            cleanPath == null -> MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION
            cleanPath.startsWith("file://") ->
                android.net.Uri.parse(cleanPath).path ?: cleanPath.removePrefix("file://")
            else -> cleanPath
        }
        _internalFilePreview.value = null
        openDownloadsExplorer(
            initialSection = FileExplorerSection.FOLDERS,
            targetFolderPathOrUri = resolvedTarget,
            targetFolderLabel = folderLabel
        )
    }

    fun switchExplorerSection(section: FileExplorerSection) {
        _fileExplorerState.update {
            it.copy(
                activeSection = section,
                selectionMode = false,
                selectedEntryIds = emptySet()
            )
        }
        refreshExplorerData()
    }

    fun selectExplorerLocationShortcut(shortcut: ExplorerLocationShortcut) {
        _fileExplorerState.update {
            it.copy(
                activeSection = FileExplorerSection.FOLDERS,
                currentLocationLabel = shortcut.label,
                currentLocationPathOrUri = shortcut.pathOrUri,
                rootLocationPathOrUri = shortcut.pathOrUri,
                canNavigateUp = false,
                navigationHistory = emptyList(),
                selectionMode = false,
                selectedEntryIds = emptySet(),
                isLoadingFolder = true,
                folderErrorMessage = null
            )
        }
        refreshExplorerData()
    }

    fun openExplorerFolder(entry: ExplorerEntry) {
        if (!entry.isDirectory) return
        val nextPath = when {
            entry.uriString.startsWith("content://") -> entry.uriString
            !entry.filePath.isNullOrBlank() -> entry.filePath
            entry.uriString.startsWith("file://") ->
                android.net.Uri.parse(entry.uriString).path ?: entry.uriString.removePrefix("file://")
            else -> entry.uriString
        }
        val current = _fileExplorerState.value
        val newHistory = current.navigationHistory + (current.currentLocationPathOrUri to current.currentLocationLabel)
        _fileExplorerState.update {
            it.copy(
                activeSection = FileExplorerSection.FOLDERS,
                currentLocationLabel = entry.name,
                currentLocationPathOrUri = nextPath,
                canNavigateUp = true,
                navigationHistory = newHistory,
                selectionMode = false,
                selectedEntryIds = emptySet(),
                isLoadingFolder = true,
                folderErrorMessage = null
            )
        }
        refreshExplorerData()
    }

    fun navigateExplorerUp() {
        val current = _fileExplorerState.value
        val history = current.navigationHistory
        if (history.isNotEmpty()) {
            val (prevPath, prevLabel) = history.last()
            val trimmedHistory = history.dropLast(1)
            val canGoFurther = trimmedHistory.isNotEmpty() ||
                MdjFileExplorerHelper.resolveParentLocation(prevPath, current.rootLocationPathOrUri) != null
            _fileExplorerState.update {
                it.copy(
                    currentLocationPathOrUri = prevPath,
                    currentLocationLabel = prevLabel,
                    navigationHistory = trimmedHistory,
                    canNavigateUp = canGoFurther,
                    selectionMode = false,
                    selectedEntryIds = emptySet(),
                    isLoadingFolder = true,
                    folderErrorMessage = null
                )
            }
            refreshExplorerData()
            return
        }
        val parent = MdjFileExplorerHelper.resolveParentLocation(
            current.currentLocationPathOrUri,
            current.rootLocationPathOrUri
        ) ?: return
        val canGoFurther = MdjFileExplorerHelper.resolveParentLocation(
            parent.first,
            current.rootLocationPathOrUri
        ) != null
        _fileExplorerState.update {
            it.copy(
                currentLocationPathOrUri = parent.first,
                currentLocationLabel = parent.second,
                canNavigateUp = canGoFurther,
                selectionMode = false,
                selectedEntryIds = emptySet(),
                isLoadingFolder = true,
                folderErrorMessage = null
            )
        }
        refreshExplorerData()
    }

    fun refreshExplorerData() {
        val appCtx = repository.appContext
        val currentLoc = _fileExplorerState.value.currentLocationPathOrUri
            .ifBlank { MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION }
        viewModelScope.launch {
            val folderResult = MdjFileExplorerHelper.listDirectoryEntries(appCtx, currentLoc)
            val deviceDownloadsResult = if (currentLoc == MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION) {
                folderResult
            } else {
                MdjFileExplorerHelper.listDirectoryEntries(
                    appCtx,
                    MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION
                )
            }
            val snapshot = BrowserDownloadHelper.buildStorageSnapshot(appCtx)
            val shortcuts = MdjFileExplorerHelper.discoverExplorerRoots(appCtx, snapshot)
            _storageSnapshot.value = snapshot
            _fileExplorerState.update {
                it.copy(
                    locationShortcuts = shortcuts,
                    folderEntries = folderResult.entries,
                    deviceDownloadEntries = deviceDownloadsResult.entries.filter { entry -> !entry.isDirectory },
                    isLoadingFolder = false,
                    folderErrorMessage = folderResult.errorMessage
                )
            }
        }
    }

    fun updateExplorerSearchQuery(query: String) {
        _fileExplorerState.update { it.copy(searchQuery = query) }
    }

    fun setExplorerSortOrder(sortOrder: FileExplorerSortOrder) {
        _fileExplorerState.update { it.copy(sortOrder = sortOrder) }
    }

    fun toggleExplorerSelectionMode() {
        _fileExplorerState.update {
            val nextMode = !it.selectionMode
            it.copy(
                selectionMode = nextMode,
                selectedEntryIds = if (nextMode) it.selectedEntryIds else emptySet()
            )
        }
    }

    fun toggleExplorerEntrySelection(entryId: String) {
        _fileExplorerState.update { current ->
            val updated = if (current.selectedEntryIds.contains(entryId)) {
                current.selectedEntryIds - entryId
            } else {
                current.selectedEntryIds + entryId
            }
            current.copy(
                selectionMode = true,
                selectedEntryIds = updated
            )
        }
    }

    fun deleteExplorerEntries(entries: List<ExplorerEntry>, deletePhysicalFiles: Boolean = true) {
        if (entries.isEmpty()) return
        val appCtx = repository.appContext
        viewModelScope.launch {
            var deletedCount = 0
            entries.forEach { entry ->
                if (!entry.isDirectory) {
                    if (entry.recordId != null) {
                        repository.deleteDownloadRecord(entry.recordId)
                        deletedCount++
                    }
                    if (deletePhysicalFiles) {
                        if (MdjFileExplorerHelper.deleteEntryFromStorage(appCtx, entry)) {
                            if (entry.recordId == null) deletedCount++
                        }
                    }
                }
            }
            _fileExplorerState.update {
                it.copy(selectionMode = false, selectedEntryIds = emptySet())
            }
            refreshExplorerData()
            if (deletedCount > 0) {
                _snackbarMessages.tryEmit(
                    if (deletedCount == 1) "Removed file from explorer" else "Removed $deletedCount files"
                )
            }
        }
    }

    fun clearAllDownloadHistory() {
        viewModelScope.launch {
            repository.clearDownloadRecords()
            clearFinishedDownloads()
            _snackbarMessages.tryEmit("Download list cleared")
        }
    }

    fun openAndroidSystemDownloadsApp() {
        _commands.tryEmit(BrowserCommand.OpenSystemDownloads)
    }

    fun dismissDownloadTransfer(id: String) {
        downloadCoordinator.dismissTransfer(id)
    }

    fun clearFinishedDownloads() {
        downloadCoordinator.clearFinishedTransfers()
    }

    // --- Quick Shortcuts Management & Launch ---

    fun launchShortcut(shortcut: WebsiteShortcut) {
        _activeOverlay.value = BrowserOverlay.NONE
        collapseBottomToolbar()
        when (shortcut.actionType) {
            ShortcutActionType.OPEN_URL -> openUrlInActiveTab(shortcut.url)
            ShortcutActionType.OPEN_BOOKMARKS -> showOverlay(BrowserOverlay.BOOKMARKS)
            ShortcutActionType.OPEN_HISTORY -> requestOpenHistory()
            ShortcutActionType.OPEN_DOWNLOADS -> openDownloadsExplorer()
            ShortcutActionType.OPEN_SECURITY -> showOverlay(BrowserOverlay.SECURITY_SETTINGS)
            ShortcutActionType.OPEN_STORAGE -> showOverlay(BrowserOverlay.STORAGE_SETTINGS)
            ShortcutActionType.NEW_TAB -> createNewTab()
        }
    }

    fun addShortcut(
        title: String,
        rawUrl: String,
        badgeText: String,
        accentHex: Long,
        actionType: ShortcutActionType
    ) {
        val cleanUrl = if (actionType == ShortcutActionType.OPEN_URL) {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) {
                _snackbarMessages.tryEmit("Enter a website address for this shortcut")
                return
            }
            val resolved = BrowserUrlUtils.resolveInput(trimmed)
            if (!BrowserUrlUtils.isAllowedWebUrl(resolved)) {
                _snackbarMessages.tryEmit("Enter a valid HTTP/HTTPS website address")
                return
            }
            resolved
        } else {
            ""
        }
        viewModelScope.launch {
            repository.addShortcut(
                title = title,
                url = cleanUrl,
                badgeText = badgeText,
                accentHex = accentHex,
                actionType = actionType
            )
            _snackbarMessages.tryEmit("Shortcut added")
        }
    }

    fun updateOrReplaceShortcut(
        id: String,
        title: String,
        rawUrl: String,
        badgeText: String,
        accentHex: Long,
        actionType: ShortcutActionType
    ) {
        val cleanUrl = if (actionType == ShortcutActionType.OPEN_URL) {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) {
                _snackbarMessages.tryEmit("Enter a website address for this shortcut")
                return
            }
            val resolved = BrowserUrlUtils.resolveInput(trimmed)
            if (!BrowserUrlUtils.isAllowedWebUrl(resolved)) {
                _snackbarMessages.tryEmit("Enter a valid HTTP/HTTPS website address")
                return
            }
            resolved
        } else {
            ""
        }
        viewModelScope.launch {
            repository.updateOrReplaceShortcut(
                id = id,
                title = title,
                url = cleanUrl,
                badgeText = badgeText,
                accentHex = accentHex,
                actionType = actionType
            )
            _snackbarMessages.tryEmit("Shortcut updated")
        }
    }

    fun removeShortcut(id: String) {
        viewModelScope.launch {
            repository.removeShortcut(id)
            _snackbarMessages.tryEmit("Shortcut removed")
        }
    }

    fun moveShortcut(id: String, delta: Int) {
        viewModelScope.launch {
            repository.moveShortcut(id, delta)
        }
    }

    fun resetDefaultShortcuts() {
        viewModelScope.launch {
            repository.resetDefaultShortcuts()
            _snackbarMessages.tryEmit("Default shortcuts restored")
        }
    }

    fun requestFolderPicker(targetKind: StorageVolumeKind? = null) {
        if (targetKind == null) {
            _commands.tryEmit(BrowserCommand.LaunchFolderPicker)
        } else {
            _commands.tryEmit(BrowserCommand.LaunchVolumeFolderPicker(targetKind))
        }
    }

    fun openInAppFolderPicker(targetKind: StorageVolumeKind? = null) {
        openInAppStoragePickerInternal(
            purpose = InAppStoragePickerPurpose.PICK_DEFAULT_DOWNLOAD_FOLDER,
            targetKind = targetKind,
            downloadRequest = null,
            editedFileName = ""
        )
    }

    private fun openInAppStoragePickerInternal(
        purpose: InAppStoragePickerPurpose,
        targetKind: StorageVolumeKind?,
        downloadRequest: DownloadRequest?,
        editedFileName: String
    ) {
        val snapshot = _storageSnapshot.value
        val mountedVolumes = snapshot.volumes.filter { it.isMounted && !it.rootPath.isNullOrBlank() }
        val chosenVolume = if (targetKind != null) {
            mountedVolumes.firstOrNull { it.kind == targetKind } ?: mountedVolumes.firstOrNull()
        } else {
            mountedVolumes.firstOrNull { it.kind == StorageVolumeKind.INTERNAL } ?: mountedVolumes.firstOrNull()
        }
        val fallbackPath = chosenVolume?.rootPath
            ?: android.os.Environment.getExternalStorageDirectory()?.absolutePath
            ?: "/storage/emulated/0"
        val kind = chosenVolume?.kind ?: (targetKind ?: StorageVolumeKind.INTERNAL)
        val subs = BrowserDownloadHelper.listSubdirectories(fallbackPath).map { it.name }
        _inAppStoragePickerState.value = InAppStoragePickerState(
            purpose = purpose,
            currentPath = fallbackPath,
            activeVolumeKind = kind,
            volumeRootPath = fallbackPath,
            subdirectories = subs,
            downloadRequest = downloadRequest,
            editedFileName = editedFileName,
            errorMessage = null
        )
        if (!snapshot.hasAllFilesAccess && !snapshot.isAndroid11Plus && !snapshot.legacyWritePermissionGranted) {
            _commands.tryEmit(BrowserCommand.EnsureInAppPickerPermissions)
        }
    }

    fun dismissInAppStoragePicker() {
        _inAppStoragePickerState.value = null
    }

    fun selectInAppStorageVolume(volume: com.mdj.minibrowser.webview.StorageVolumeInfo) {
        val rootPath = volume.rootPath ?: return
        val current = _inAppStoragePickerState.value ?: return
        val subs = BrowserDownloadHelper.listSubdirectories(rootPath).map { it.name }
        _inAppStoragePickerState.value = current.copy(
            currentPath = rootPath,
            activeVolumeKind = volume.kind,
            volumeRootPath = rootPath,
            subdirectories = subs,
            errorMessage = null
        )
    }

    fun enterInAppStorageFolder(folderName: String) {
        val current = _inAppStoragePickerState.value ?: return
        val nextFile = java.io.File(current.currentPath, folderName)
        val nextPath = nextFile.absolutePath
        val subs = BrowserDownloadHelper.listSubdirectories(nextPath).map { it.name }
        _inAppStoragePickerState.value = current.copy(
            currentPath = nextPath,
            subdirectories = subs,
            errorMessage = null
        )
    }

    fun navigateInAppStorageUp() {
        val current = _inAppStoragePickerState.value ?: return
        if (current.currentPath.trimEnd('/') == current.volumeRootPath.trimEnd('/')) return
        val parent = java.io.File(current.currentPath).parentFile ?: return
        val parentPath = parent.absolutePath
        val subs = BrowserDownloadHelper.listSubdirectories(parentPath).map { it.name }
        _inAppStoragePickerState.value = current.copy(
            currentPath = parentPath,
            subdirectories = subs,
            errorMessage = null
        )
    }

    fun createInAppStorageSubfolder(rawName: String) {
        val current = _inAppStoragePickerState.value ?: return
        BrowserDownloadHelper.createSubdirectory(current.currentPath, rawName)
            .onSuccess { createdDir ->
                val subs = BrowserDownloadHelper.listSubdirectories(current.currentPath).map { it.name }
                _inAppStoragePickerState.value = current.copy(
                    subdirectories = subs,
                    errorMessage = null
                )
                _snackbarMessages.tryEmit("Created folder ${createdDir.name}")
            }
            .onFailure { err ->
                _inAppStoragePickerState.value = current.copy(
                    errorMessage = err.message ?: "Unable to create folder—grant storage access first"
                )
            }
    }

    fun updateInAppStorageFileName(fileName: String) {
        val current = _inAppStoragePickerState.value ?: return
        _inAppStoragePickerState.value = current.copy(editedFileName = fileName, errorMessage = null)
    }

    fun confirmInAppStorageSelection() {
        val current = _inAppStoragePickerState.value ?: return
        val dir = java.io.File(current.currentPath)
        val folderUri = android.net.Uri.fromFile(dir)
        when (current.purpose) {
            InAppStoragePickerPurpose.PICK_DEFAULT_DOWNLOAD_FOLDER -> {
                val label = BrowserDownloadHelper.extractTreeFolderLabel(folderUri)
                setCustomDownloadFolder(folderUri.toString(), label)
                _inAppStoragePickerState.value = null
            }
            InAppStoragePickerPurpose.SAVE_DOWNLOAD_FILE -> {
                val req = current.downloadRequest ?: return
                val safeName = BrowserDownloadHelper.sanitizeFileName(
                    current.editedFileName.ifBlank { req.fileName }
                )
                val updated = req.copy(
                    fileName = safeName,
                    mimeType = BrowserDownloadHelper.resolveEffectiveMimeType(safeName, req.mimeType)
                )
                _inAppStoragePickerState.value = null
                _commands.tryEmit(
                    BrowserCommand.LaunchDirectDirectoryDownload(
                        request = updated,
                        directoryPath = current.currentPath
                    )
                )
            }
        }
    }

    fun refreshStorageSnapshot(snapshot: StoragePermissionsSnapshot) {
        _storageSnapshot.value = snapshot
        if (snapshot.legacyWritePermissionGranted || snapshot.hasAllFilesAccess) {
            _storagePermissionPermanentlyDenied.value = false
        }
        val activePicker = _inAppStoragePickerState.value
        if (activePicker != null) {
            _inAppStoragePickerState.value = activePicker.copy(
                subdirectories = BrowserDownloadHelper.listSubdirectories(activePicker.currentPath).map { it.name }
            )
        }
    }

    fun requestLegacyStoragePermission() {
        _commands.tryEmit(BrowserCommand.RequestLegacyWriteStoragePermission)
    }

    fun requestAllFilesAccessPermission() {
        _commands.tryEmit(BrowserCommand.RequestAllFilesAccessPermission)
    }

    fun requestPrimaryStoragePermission() {
        if (_storageSnapshot.value.isAndroid11Plus) {
            requestAllFilesAccessPermission()
        } else {
            requestLegacyStoragePermission()
        }
    }

    fun onLegacyStoragePermissionResult(granted: Boolean, permanentlyDenied: Boolean) {
        _storagePermissionPermanentlyDenied.value = !granted && permanentlyDenied
        _commands.tryEmit(BrowserCommand.RefreshStoragePermissions)
        if (granted) {
            _snackbarMessages.tryEmit("Internal & external storage permission granted")
        } else if (permanentlyDenied) {
            _snackbarMessages.tryEmit("Enable Storage permission in App Settings or use Folder Picker")
        }
    }

    fun openAppStorageSettings() {
        _commands.tryEmit(BrowserCommand.OpenAppStorageSettings)
    }

    fun selectGrantedFolder(folder: GrantedStorageFolder) {
        if (!folder.isAccessible) {
            _snackbarMessages.tryEmit("Folder unavailable—check SD card or re-grant access")
            return
        }
        setCustomDownloadFolder(folder.uriString, folder.label)
    }

    fun revokeGrantedFolder(uriString: String) {
        _commands.tryEmit(BrowserCommand.RevokeFolderPermission(uriString))
        if (downloadPreferences.value.customFolderUri == uriString) {
            viewModelScope.launch {
                repository.setCustomDownloadFolder(null, null)
                repository.setDownloadMode(DownloadMode.ASK_FILE_PICKER)
            }
        }
        _snackbarMessages.tryEmit("Folder storage permission removed")
    }

    fun setDownloadMode(mode: DownloadMode) {
        viewModelScope.launch {
            repository.setDownloadMode(mode)
        }
    }

    fun setCustomDownloadFolder(uri: String?, label: String?) {
        viewModelScope.launch {
            repository.setCustomDownloadFolder(uri, label)
            if (!label.isNullOrBlank()) {
                _snackbarMessages.tryEmit("Download folder set to $label")
            }
        }
    }

    // --- Bookmarks & History ---

    fun toggleCurrentBookmark() {
        val tab = uiState.value.activeTab
        if (tab.isHomePage || !BrowserUrlUtils.isAllowedWebUrl(tab.url)) return
        val existing = bookmarks.value.firstOrNull { it.url == tab.url }
        if (existing != null) {
            requestRemoveBookmark(existing)
        } else {
            viewModelScope.launch {
                repository.addBookmark(tab.title, tab.url)
                _snackbarMessages.tryEmit("Saved to bookmarks")
            }
        }
    }

    fun addBookmark(title: String, url: String, folderId: Long? = null) {
        viewModelScope.launch {
            repository.addBookmark(title, url, folderId = folderId)
            _snackbarMessages.tryEmit("Saved to bookmarks")
        }
    }

    fun createBookmarkFolder(name: String, assignBookmarkId: Long? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) {
            _snackbarMessages.tryEmit("Enter a folder name")
            return
        }
        viewModelScope.launch {
            val alreadyExists = bookmarkFolders.value.any { it.name.equals(clean, ignoreCase = true) }
            val folder = repository.createBookmarkFolder(clean)
            if (folder != null) {
                if (assignBookmarkId != null) {
                    repository.moveBookmarkToFolder(assignBookmarkId, folder.id)
                    _snackbarMessages.tryEmit("Moved to \"${folder.name}\"")
                } else if (alreadyExists) {
                    _snackbarMessages.tryEmit("Folder \"${folder.name}\" already exists")
                } else {
                    _snackbarMessages.tryEmit("Folder \"${folder.name}\" created")
                }
            }
        }
    }

    fun renameBookmarkFolder(folderId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) {
            _snackbarMessages.tryEmit("Folder name cannot be empty")
            return
        }
        viewModelScope.launch {
            val renamed = repository.renameBookmarkFolder(folderId, clean)
            _snackbarMessages.tryEmit(
                if (renamed) "Folder renamed to \"$clean\"" else "Another folder already uses that name"
            )
        }
    }

    fun deleteBookmarkFolder(folderId: Long) {
        viewModelScope.launch {
            val name = bookmarkFolders.value.firstOrNull { it.id == folderId }?.name
            repository.deleteBookmarkFolder(folderId)
            _snackbarMessages.tryEmit(
                if (name != null) "Deleted \"$name\" (bookmarks kept in Unsorted)" else "Folder deleted"
            )
        }
    }

    fun moveBookmarkToFolder(bookmark: BookmarkEntity, folderId: Long?) {
        if (!isBookmarkLocked(bookmark)) {
            viewModelScope.launch {
                repository.moveBookmarkToFolder(bookmark.id, folderId)
                val targetName = bookmarkFolders.value.firstOrNull { it.id == folderId }?.name
                _snackbarMessages.tryEmit(
                    if (targetName != null) "Moved to \"$targetName\"" else "Moved to Unsorted"
                )
            }
        } else {
            beginProtectedAuth(
                reason = "Verify your identity to organize this protected bookmark",
                action = PendingProtectedAction.MoveBookmarkToFolder(bookmark.id, folderId)
            )
        }
    }

    fun removeBookmark(id: Long) {
        val existing = bookmarks.value.firstOrNull { it.id == id }
        if (existing != null) {
            requestRemoveBookmark(existing)
        } else {
            viewModelScope.launch {
                repository.removeBookmarkById(id)
                _snackbarMessages.tryEmit("Bookmark removed")
            }
        }
    }

    // --- Bookmark Protection, Password & Biometrics ---

    fun refreshBiometricCapability(status: BiometricCapabilityStatus) {
        _biometricCapability.value = status
    }

    fun isBookmarkLocked(bookmark: BookmarkEntity): Boolean {
        return bookmark.isProtected && securityPreferences.value.isConfigured && !_isVaultUnlocked.value
    }

    fun requestOpenBookmark(bookmark: BookmarkEntity) {
        if (!isBookmarkLocked(bookmark)) {
            openUrlInActiveTab(bookmark.url)
        } else {
            beginProtectedAuth(
                reason = "Verify your identity to open this protected bookmark",
                action = PendingProtectedAction.OpenBookmark(bookmark.url)
            )
        }
    }

    fun requestOpenBookmarkInNewTab(bookmark: BookmarkEntity) {
        if (!isBookmarkLocked(bookmark)) {
            openUrlInNewTab(bookmark.url)
        } else {
            beginProtectedAuth(
                reason = "Verify your identity to open this protected bookmark",
                action = PendingProtectedAction.OpenInNewTab(bookmark.url)
            )
        }
    }

    fun requestShareBookmark(bookmark: BookmarkEntity) {
        if (!isBookmarkLocked(bookmark)) {
            shareUrl(bookmark.url, bookmark.title)
        } else {
            beginProtectedAuth(
                reason = "Verify your identity to share this protected bookmark",
                action = PendingProtectedAction.ShareBookmark(bookmark.url, bookmark.title)
            )
        }
    }

    fun requestRemoveBookmark(bookmark: BookmarkEntity) {
        if (!isBookmarkLocked(bookmark)) {
            viewModelScope.launch {
                repository.removeBookmarkById(bookmark.id)
                _snackbarMessages.tryEmit("Bookmark removed")
            }
        } else {
            beginProtectedAuth(
                reason = "Verify your identity to remove this protected bookmark",
                action = PendingProtectedAction.RemoveBookmark(bookmark.id)
            )
        }
    }

    fun toggleBookmarkProtection(bookmark: BookmarkEntity) {
        val sec = securityPreferences.value
        if (!bookmark.isProtected) {
            if (!sec.isConfigured) {
                _securityFeedback.value = SecurityFeedbackState(
                    errorMessage = "Set up a password or biometrics before protecting bookmarks."
                )
                _activeOverlay.value = BrowserOverlay.SECURITY_SETTINGS
                _snackbarMessages.tryEmit("Set up a password or biometrics first")
                return
            }
            viewModelScope.launch {
                repository.setBookmarkProtected(bookmark.id, true)
                _snackbarMessages.tryEmit("Bookmark protected")
            }
        } else {
            if (!isBookmarkLocked(bookmark)) {
                viewModelScope.launch {
                    repository.setBookmarkProtected(bookmark.id, false)
                    _snackbarMessages.tryEmit("Bookmark protection removed")
                }
            } else {
                beginProtectedAuth(
                    reason = "Verify your identity to unprotect this bookmark",
                    action = PendingProtectedAction.UnprotectBookmark(bookmark.id)
                )
            }
        }
    }

    fun requestUnlockVault() {
        val sec = securityPreferences.value
        if (!sec.isConfigured) {
            _activeOverlay.value = BrowserOverlay.SECURITY_SETTINGS
            return
        }
        if (_isVaultUnlocked.value) return
        beginProtectedAuth(
            reason = "Unlock protected bookmarks",
            action = PendingProtectedAction.UnlockVault
        )
    }

    fun lockVault() {
        performanceCoordinator.preRenderManager.cancelPending("vault_locked")
        _isVaultUnlocked.value = false
        _passwordPromptState.value = null
        _revealedPasswords.value = emptyMap()
        pendingProtectedAction = null
        if (_activeOverlay.value == BrowserOverlay.PASSWORD_MANAGER &&
            securityPreferences.value.isConfigured
        ) {
            _activeOverlay.value = BrowserOverlay.NONE
        }
    }

    private fun beginProtectedAuth(reason: String, action: PendingProtectedAction) {
        val sec = securityPreferences.value
        pendingProtectedAction = action
        val canUseBiometrics = sec.biometricsEnabled &&
            _biometricCapability.value == BiometricCapabilityStatus.AVAILABLE

        if (canUseBiometrics) {
            _commands.tryEmit(
                BrowserCommand.RequestBiometricAuth(
                    title = "MDJ Security Lock",
                    subtitle = reason,
                    negativeButtonText = if (sec.hasPassword) "Use Password" else "Cancel",
                    hasPasswordFallback = sec.hasPassword
                )
            )
        } else if (sec.hasPassword) {
            _passwordPromptState.value = PasswordPromptState(
                reason = reason,
                errorMessage = null,
                allowBiometrics = false
            )
        } else {
            pendingProtectedAction = null
            _activeOverlay.value = BrowserOverlay.SECURITY_SETTINGS
            _snackbarMessages.tryEmit("Set up a password or biometrics first")
        }
    }

    fun triggerBiometricFromPasswordDialog() {
        val sec = securityPreferences.value
        val reason = _passwordPromptState.value?.reason ?: "Unlock protected bookmarks"
        if (sec.biometricsEnabled && _biometricCapability.value == BiometricCapabilityStatus.AVAILABLE) {
            _passwordPromptState.value = null
            _commands.tryEmit(
                BrowserCommand.RequestBiometricAuth(
                    title = "MDJ Security Lock",
                    subtitle = reason,
                    negativeButtonText = if (sec.hasPassword) "Use Password" else "Cancel",
                    hasPasswordFallback = sec.hasPassword
                )
            )
        }
    }

    fun onBiometricAuthSuccess() {
        _passwordPromptState.value = null
        _isVaultUnlocked.value = true
        executePendingProtectedAction()
    }

    fun onBiometricFallbackToPassword() {
        val sec = securityPreferences.value
        if (sec.hasPassword) {
            _passwordPromptState.value = PasswordPromptState(
                reason = "Enter your password to unlock",
                errorMessage = null,
                allowBiometrics = _biometricCapability.value == BiometricCapabilityStatus.AVAILABLE &&
                    sec.biometricsEnabled
            )
        } else {
            pendingProtectedAction = null
        }
    }

    fun onBiometricAuthError(message: String) {
        val sec = securityPreferences.value
        if (sec.hasPassword) {
            _passwordPromptState.value = PasswordPromptState(
                reason = "Enter your password to unlock",
                errorMessage = message,
                allowBiometrics = _biometricCapability.value == BiometricCapabilityStatus.AVAILABLE &&
                    sec.biometricsEnabled
            )
        } else {
            pendingProtectedAction = null
            _snackbarMessages.tryEmit(message)
        }
    }

    fun submitUnlockPassword(rawPassword: String) {
        val currentPrompt = _passwordPromptState.value ?: return
        viewModelScope.launch {
            if (repository.verifyPassword(rawPassword)) {
                _passwordPromptState.value = null
                _isVaultUnlocked.value = true
                executePendingProtectedAction()
            } else {
                _passwordPromptState.value = currentPrompt.copy(
                    errorMessage = "Incorrect password. Try again."
                )
            }
        }
    }

    fun dismissPasswordPrompt() {
        _passwordPromptState.value = null
        pendingProtectedAction = null
    }

    private fun executePendingProtectedAction() {
        val action = pendingProtectedAction ?: return
        pendingProtectedAction = null
        when (action) {
            PendingProtectedAction.UnlockVault -> {
                _snackbarMessages.tryEmit("Protected items unlocked")
            }
            PendingProtectedAction.OpenHistory -> {
                _activeOverlay.value = BrowserOverlay.HISTORY
            }
            PendingProtectedAction.ClearHistory -> {
                viewModelScope.launch {
                    repository.clearHistory()
                    _snackbarMessages.tryEmit("Browsing history cleared")
                }
            }
            is PendingProtectedAction.DeleteHistoryItem -> {
                viewModelScope.launch {
                    repository.deleteHistoryItem(action.id)
                }
            }
            is PendingProtectedAction.OpenBookmark -> {
                openUrlInActiveTab(action.url)
            }
            is PendingProtectedAction.OpenInNewTab -> {
                openUrlInNewTab(action.url)
            }
            is PendingProtectedAction.ShareBookmark -> {
                shareUrl(action.url, action.title)
            }
            is PendingProtectedAction.RemoveBookmark -> {
                viewModelScope.launch {
                    repository.removeBookmarkById(action.id)
                    _snackbarMessages.tryEmit("Bookmark removed")
                }
            }
            is PendingProtectedAction.UnprotectBookmark -> {
                viewModelScope.launch {
                    repository.setBookmarkProtected(action.id, false)
                    _snackbarMessages.tryEmit("Bookmark protection removed")
                }
            }
            is PendingProtectedAction.MoveBookmarkToFolder -> {
                viewModelScope.launch {
                    repository.moveBookmarkToFolder(action.id, action.folderId)
                    val targetName = bookmarkFolders.value.firstOrNull { it.id == action.folderId }?.name
                    _snackbarMessages.tryEmit(
                        if (targetName != null) "Moved to \"$targetName\"" else "Moved to Unsorted"
                    )
                }
            }
            PendingProtectedAction.OpenPasswordManager -> {
                _activeOverlay.value = BrowserOverlay.PASSWORD_MANAGER
            }
            is PendingProtectedAction.FillCredential -> {
                performFillCredential(action.tabId, action.credentialId)
            }
            is PendingProtectedAction.RevealCredential -> {
                performRevealCredential(action.credentialId)
            }
            is PendingProtectedAction.CopyCredentialPassword -> {
                performCopyCredentialPassword(action.credentialId)
            }
        }
    }

    fun saveOrUpdatePassword(
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ) {
        _securityFeedback.value = SecurityFeedbackState()
        val hasExisting = securityPreferences.value.hasPassword
        if (newPassword.length < 4) {
            _securityFeedback.value = SecurityFeedbackState(
                errorMessage = "Password must be at least 4 characters."
            )
            return
        }
        if (newPassword != confirmPassword) {
            _securityFeedback.value = SecurityFeedbackState(
                errorMessage = "New password and confirmation do not match."
            )
            return
        }
        viewModelScope.launch {
            if (hasExisting && !repository.verifyPassword(currentPassword)) {
                _securityFeedback.value = SecurityFeedbackState(
                    errorMessage = "Current password is incorrect."
                )
                return@launch
            }
            repository.savePassword(newPassword)
            _securityFeedback.value = SecurityFeedbackState(
                successMessage = if (hasExisting) "Password updated" else "Password saved"
            )
            _snackbarMessages.tryEmit(if (hasExisting) "Password updated" else "Password configured")
        }
    }

    fun removePassword(currentPassword: String) {
        _securityFeedback.value = SecurityFeedbackState()
        if (!securityPreferences.value.hasPassword) return
        viewModelScope.launch {
            if (!repository.verifyPassword(currentPassword)) {
                _securityFeedback.value = SecurityFeedbackState(
                    errorMessage = "Enter your current password to remove it."
                )
                return@launch
            }
            repository.clearPassword()
            _securityFeedback.value = SecurityFeedbackState(
                successMessage = "Password removed"
            )
            _snackbarMessages.tryEmit("Password removed")
        }
    }

    fun setBiometricsEnabled(enabled: Boolean) {
        _securityFeedback.value = SecurityFeedbackState()
        if (enabled) {
            when (_biometricCapability.value) {
                BiometricCapabilityStatus.AVAILABLE -> {
                    _commands.tryEmit(
                        BrowserCommand.VerifyBiometricsToEnable(
                            title = "Enable Biometric Lock",
                            subtitle = "Confirm your fingerprint or face to protect bookmarks"
                        )
                    )
                }
                BiometricCapabilityStatus.NONE_ENROLLED -> {
                    _securityFeedback.value = SecurityFeedbackState(
                        errorMessage = "No biometrics enrolled on this device. Add fingerprint or face unlock in Android Settings first."
                    )
                }
                BiometricCapabilityStatus.UNAVAILABLE -> {
                    _securityFeedback.value = SecurityFeedbackState(
                        errorMessage = "Biometric authentication is not available on this device."
                    )
                }
            }
        } else {
            viewModelScope.launch {
                repository.setBiometricsEnabled(false)
                _securityFeedback.value = SecurityFeedbackState(
                    successMessage = "Biometric unlock disabled"
                )
            }
        }
    }

    fun onBiometricsVerifiedToEnable() {
        viewModelScope.launch {
            repository.setBiometricsEnabled(true)
            _securityFeedback.value = SecurityFeedbackState(
                successMessage = "Biometric unlock enabled"
            )
            _snackbarMessages.tryEmit("Biometric unlock enabled")
        }
    }

    fun clearSecurityFeedback() {
        _securityFeedback.value = SecurityFeedbackState()
    }

    fun isHistoryLocked(): Boolean {
        val sec = securityPreferences.value
        return sec.isConfigured && sec.historyLockEnabled && !_isVaultUnlocked.value
    }

    fun requestOpenHistory() {
        if (!isHistoryLocked()) {
            _activeOverlay.value = BrowserOverlay.HISTORY
        } else {
            beginProtectedAuth(
                reason = "Verify your identity to view browsing history",
                action = PendingProtectedAction.OpenHistory
            )
        }
    }

    fun requestUnlockHistory() {
        if (!isHistoryLocked()) return
        beginProtectedAuth(
            reason = "Verify your identity to view browsing history",
            action = PendingProtectedAction.OpenHistory
        )
    }

    fun setHistoryLockEnabled(enabled: Boolean) {
        _securityFeedback.value = SecurityFeedbackState()
        viewModelScope.launch {
            repository.setHistoryLockEnabled(enabled)
            _securityFeedback.value = SecurityFeedbackState(
                successMessage = if (enabled) {
                    "Browsing history lock enabled"
                } else {
                    "Browsing history lock disabled"
                }
            )
        }
    }

    fun deleteHistoryItem(id: Long) {
        if (isHistoryLocked()) {
            beginProtectedAuth(
                reason = "Verify your identity to modify browsing history",
                action = PendingProtectedAction.DeleteHistoryItem(id)
            )
            return
        }
        viewModelScope.launch {
            repository.deleteHistoryItem(id)
        }
    }

    fun clearHistory() {
        if (isHistoryLocked()) {
            beginProtectedAuth(
                reason = "Verify your identity to clear browsing history",
                action = PendingProtectedAction.ClearHistory
            )
            return
        }
        viewModelScope.launch {
            repository.clearHistory()
            _snackbarMessages.tryEmit("Browsing history cleared")
        }
    }

    fun clearAllBrowsingData() {
        viewModelScope.launch {
            performanceCoordinator.preRenderManager.clearAll()
            performanceCoordinator.resourceCache.clearAll()
            repository.clearHistory()
            _commands.tryEmit(BrowserCommand.ClearWebData)
            _activeOverlay.value = BrowserOverlay.NONE
            _snackbarMessages.tryEmit("Local history, cache, and cookies cleared")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            repository.setThemeMode(mode)
        }
    }

    // --- Mobile & Desktop Browsing View Modes ---

    fun updateAutoViewportWide(isWideViewport: Boolean) {
        if (_autoPrefersDesktop.value == isWideViewport) return
        _autoPrefersDesktop.value = isWideViewport
        if (!_isInitialized.value) return

        val globalMode = browsingViewMode.value
        if (globalMode != BrowsingViewMode.AUTOMATIC) return

        val activeId = _activeTabId.value
        _tabs.value.forEach { tab ->
            if (tab.browsingModeOverride == null &&
                !tab.isHomePage &&
                BrowserUrlUtils.isAllowedWebUrl(tab.url)
            ) {
                val isActive = tab.id == activeId
                if (isActive) {
                    updateTab(tab.id) { current ->
                        current.copy(isLoading = true, progress = 0.08f, error = null)
                    }
                }
                _commands.tryEmit(
                    BrowserCommand.ApplyTabDesktopMode(
                        tabId = tab.id,
                        isDesktopMode = isWideViewport,
                        reload = isActive
                    )
                )
            }
        }
    }

    fun toggleCurrentTabDesktopMode() {
        val activeId = _activeTabId.value
        val activeTab = _tabs.value.firstOrNull { it.id == activeId }
            ?: _tabs.value.firstOrNull()
            ?: uiState.value.activeTab
        val globalMode = _browsingViewMode.value
        val autoDesktop = _autoPrefersDesktop.value
        val currentlyDesktop = activeTab.resolveDesktopMode(globalMode, autoDesktop)
        val nextDesktop = !currentlyDesktop
        val nextOverride = if (nextDesktop) BrowsingViewMode.DESKTOP else BrowsingViewMode.MOBILE
        val canReloadWebPage = !activeTab.isHomePage && BrowserUrlUtils.isAllowedWebUrl(activeTab.url)

        updateTab(activeTab.id) { current ->
            if (canReloadWebPage) {
                current.copy(
                    browsingModeOverride = nextOverride,
                    isLoading = true,
                    progress = 0.08f,
                    error = null
                )
            } else {
                current.copy(browsingModeOverride = nextOverride)
            }
        }
        _commands.tryEmit(
            BrowserCommand.ApplyTabDesktopMode(
                tabId = activeTab.id,
                isDesktopMode = nextDesktop,
                reload = canReloadWebPage
            )
        )
        persistTabs()
        _snackbarMessages.tryEmit(
            if (nextDesktop) "Switched tab to Desktop View" else "Switched tab to Mobile View"
        )
    }

    fun setBrowsingViewMode(mode: BrowsingViewMode) {
        val previousMode = _browsingViewMode.value
        val autoDesktop = _autoPrefersDesktop.value
        val activeId = _activeTabId.value
        val activeTab = _tabs.value.firstOrNull { it.id == activeId }
            ?: _tabs.value.firstOrNull()
            ?: uiState.value.activeTab
        val previousActiveDesktop = activeTab.resolveDesktopMode(previousMode, autoDesktop)
        val nextDefaultDesktop = when (mode) {
            BrowsingViewMode.DESKTOP -> true
            BrowsingViewMode.MOBILE -> false
            BrowsingViewMode.AUTOMATIC -> autoDesktop
        }
        val canReloadActive = !activeTab.isHomePage && BrowserUrlUtils.isAllowedWebUrl(activeTab.url)
        val shouldReloadActive = canReloadActive && previousActiveDesktop != nextDefaultDesktop

        _browsingViewMode.value = mode
        viewModelScope.launch {
            repository.setBrowsingViewMode(mode)
        }

        // Clear any manual override on the active tab so the selected setting takes effect cleanly
        // while allowing background tabs with their own overrides to preserve their state.
        updateTab(activeTab.id) { current ->
            if (shouldReloadActive) {
                current.copy(
                    browsingModeOverride = null,
                    isLoading = true,
                    progress = 0.08f,
                    error = null
                )
            } else {
                current.copy(browsingModeOverride = null)
            }
        }

        _commands.tryEmit(
            BrowserCommand.ApplyTabDesktopMode(
                tabId = activeTab.id,
                isDesktopMode = nextDefaultDesktop,
                reload = shouldReloadActive
            )
        )
        _tabs.value.forEach { tab ->
            if (tab.id != activeTab.id && tab.browsingModeOverride == null) {
                _commands.tryEmit(
                    BrowserCommand.ApplyTabDesktopMode(
                        tabId = tab.id,
                        isDesktopMode = nextDefaultDesktop,
                        reload = false
                    )
                )
            }
        }
        persistTabs()
        val label = when (mode) {
            BrowsingViewMode.AUTOMATIC -> "Automatic (${if (autoDesktop) "Desktop" else "Mobile"})"
            BrowsingViewMode.MOBILE -> "Mobile View"
            BrowsingViewMode.DESKTOP -> "Desktop View"
        }
        _snackbarMessages.tryEmit("Default browsing mode: $label")
    }

    // --- Built-in Ad Blocker ---

    fun onAdBlocked(tabId: String, @Suppress("UNUSED_PARAMETER") blockedUrl: String) {
        _tabs.update { list ->
            list.map { tab ->
                if (tab.id == tabId) {
                    tab.copy(blockedAdsCount = tab.blockedAdsCount + 1)
                } else {
                    tab
                }
            }
        }
        viewModelScope.launch {
            repository.incrementAdBlockerTotalCount(1L)
        }
    }

    fun setAdBlockerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setAdBlockerEnabled(enabled)
            _snackbarMessages.tryEmit(
                if (enabled) "Built-in Ad Blocker enabled" else "Built-in Ad Blocker paused"
            )
            val tab = uiState.value.activeTab
            if (!tab.isHomePage) {
                _commands.tryEmit(BrowserCommand.Reload(tab.id))
            }
        }
    }

    fun toggleCurrentSiteAdBlocker() {
        val tab = uiState.value.activeTab
        if (tab.isHomePage || !BrowserUrlUtils.isAllowedWebUrl(tab.url)) return
        val host = AdBlockerEngine.normalizeHost(BrowserUrlUtils.extractHost(tab.url))
        if (host.isEmpty()) return
        val currentlyWhitelisted = adBlockerPreferences.value.whitelistedHosts.contains(host)
        viewModelScope.launch {
            repository.setAdBlockerHostWhitelisted(host, !currentlyWhitelisted)
            _snackbarMessages.tryEmit(
                if (currentlyWhitelisted) {
                    "Ad Blocker resumed on $host"
                } else {
                    "Ad Blocker paused on $host"
                }
            )
            _commands.tryEmit(BrowserCommand.Reload(tab.id))
        }
    }

    fun resetAdBlockerStats() {
        _tabs.update { list -> list.map { it.copy(blockedAdsCount = 0) } }
        viewModelScope.launch {
            repository.resetAdBlockerStats()
            _snackbarMessages.tryEmit("Ad Blocker stats cleared")
        }
    }

    private fun canAutoCollapseBottomToolbar(): Boolean =
        _isBottomToolbarExpanded.value &&
            !isBottomToolbarInUse &&
            _activeOverlay.value == BrowserOverlay.NONE

    private fun scheduleBottomToolbarAutoCollapse() {
        bottomToolbarAutoCollapseJob?.cancel()
        bottomToolbarAutoCollapseJob = null
        if (!canAutoCollapseBottomToolbar()) return
        bottomToolbarAutoCollapseJob = viewModelScope.launch {
            delay(BOTTOM_TOOLBAR_AUTO_COLLAPSE_DELAY_MS)
            bottomToolbarAutoCollapseJob = null
            if (canAutoCollapseBottomToolbar()) {
                _isBottomToolbarExpanded.value = false
            }
        }
    }

    private fun collapseBottomToolbar() {
        bottomToolbarAutoCollapseJob?.cancel()
        bottomToolbarAutoCollapseJob = null
        isBottomToolbarInUse = false
        if (_isBottomToolbarExpanded.value) {
            _isBottomToolbarExpanded.value = false
        }
    }

    fun setBottomToolbarInUse(inUse: Boolean) {
        if (isBottomToolbarInUse == inUse) return
        isBottomToolbarInUse = inUse
        if (inUse) {
            bottomToolbarAutoCollapseJob?.cancel()
            bottomToolbarAutoCollapseJob = null
        } else if (_isBottomToolbarExpanded.value) {
            scheduleBottomToolbarAutoCollapse()
        }
    }

    fun setBottomToolbarExpanded(expanded: Boolean) {
        if (expanded) {
            if (!_isBottomToolbarExpanded.value) {
                _isBottomToolbarExpanded.value = true
            }
            scheduleBottomToolbarAutoCollapse()
        } else {
            collapseBottomToolbar()
        }
    }

    fun showOverlay(overlay: BrowserOverlay) {
        if (overlay == BrowserOverlay.PASSWORD_MANAGER) {
            requestOpenPasswordManager()
            return
        }
        if (overlay == BrowserOverlay.SECURITY_SETTINGS) {
            _securityFeedback.value = SecurityFeedbackState()
        } else if (overlay == BrowserOverlay.STORAGE_SETTINGS) {
            _commands.tryEmit(BrowserCommand.RefreshStoragePermissions)
        }
        if (overlay != BrowserOverlay.NONE) {
            bottomToolbarAutoCollapseJob?.cancel()
            bottomToolbarAutoCollapseJob = null
        }
        _activeOverlay.value = overlay
    }

    fun dismissOverlay() {
        if (_activeOverlay.value == BrowserOverlay.PASSWORD_MANAGER) {
            _revealedPasswords.value = emptyMap()
        }
        _activeOverlay.value = BrowserOverlay.NONE
        if (_isBottomToolbarExpanded.value) {
            scheduleBottomToolbarAutoCollapse()
        }
    }

    // --- Universal Website Password Manager ---

    fun requestOpenPasswordManager() {
        val sec = securityPreferences.value
        if (sec.isConfigured && !_isVaultUnlocked.value) {
            beginProtectedAuth(
                reason = "Verify your identity to view saved passwords",
                action = PendingProtectedAction.OpenPasswordManager
            )
            return
        }
        _revealedPasswords.value = emptyMap()
        bottomToolbarAutoCollapseJob?.cancel()
        bottomToolbarAutoCollapseJob = null
        _activeOverlay.value = BrowserOverlay.PASSWORD_MANAGER
    }

    fun setPasswordManagerEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setPasswordManagerEnabled(enabled)
            if (!enabled) {
                _autofillSuggestion.value = null
                _showAccountPickerDialog.value = false
                _passwordSavePrompt.value = null
            }
            _snackbarMessages.tryEmit(
                if (enabled) "Universal Password Manager enabled" else "Universal Password Manager paused"
            )
        }
    }

    fun setOfferSavePasswords(offer: Boolean) {
        viewModelScope.launch {
            repository.setOfferSavePasswords(offer)
            if (!offer) {
                _passwordSavePrompt.value = null
            }
        }
    }

    fun onLoginFormDetected(
        tabId: String,
        pageUrl: String,
        hasUsernameField: Boolean,
        hasPasswordField: Boolean
    ) {
        val prefs = passwordManagerPreferences.value
        if (!prefs.enabled) {
            if (_autofillSuggestion.value?.tabId == tabId) {
                _autofillSuggestion.value = null
                _showAccountPickerDialog.value = false
            }
            return
        }
        if (!hasPasswordField && !hasUsernameField) {
            if (_autofillSuggestion.value?.tabId == tabId) {
                _autofillSuggestion.value = null
                _showAccountPickerDialog.value = false
            }
            return
        }
        val domainKey = PasswordManagerEngine.parseDomainKey(pageUrl) ?: return
        if (dismissedAutofillTabHosts[tabId] == domainKey.canonicalHost) {
            return
        }
        viewModelScope.launch {
            val matches = repository.findMatchingCredentials(pageUrl)
            if (matches.isEmpty()) {
                if (_autofillSuggestion.value?.tabId == tabId) {
                    _autofillSuggestion.value = null
                    _showAccountPickerDialog.value = false
                }
            } else {
                _autofillSuggestion.value = AutofillSuggestionState(
                    tabId = tabId,
                    pageUrl = pageUrl,
                    host = domainKey.canonicalHost,
                    hasPasswordField = hasPasswordField,
                    accounts = matches
                )
            }
        }
    }

    fun onCredentialsSubmitted(
        tabId: String,
        pageUrl: String,
        username: String,
        password: String
    ) {
        val prefs = passwordManagerPreferences.value
        if (!prefs.enabled || !prefs.offerToSave || password.isEmpty()) return
        val domainKey = PasswordManagerEngine.parseDomainKey(pageUrl) ?: return

        viewModelScope.launch {
            when (val eval = repository.evaluateSubmittedCredential(pageUrl, username, password)) {
                is PasswordSaveEvaluation.AlreadyMatches -> {
                    _passwordSavePrompt.value = null
                }
                is PasswordSaveEvaluation.NeedsUpdate -> {
                    _passwordSavePrompt.value = PasswordSavePromptState(
                        tabId = tabId,
                        pageUrl = pageUrl,
                        host = eval.host,
                        originUrl = eval.originUrl,
                        username = eval.username,
                        password = password,
                        isUpdate = true,
                        existingCredentialId = eval.existingId
                    )
                }
                is PasswordSaveEvaluation.NeedsSave -> {
                    _passwordSavePrompt.value = PasswordSavePromptState(
                        tabId = tabId,
                        pageUrl = pageUrl,
                        host = eval.host,
                        originUrl = eval.originUrl,
                        username = eval.username,
                        password = password,
                        isUpdate = false,
                        existingCredentialId = null
                    )
                }
                null -> Unit
            }
        }
    }

    fun openAccountPicker() {
        if (_autofillSuggestion.value?.accounts?.isNotEmpty() == true) {
            _showAccountPickerDialog.value = true
        }
    }

    fun dismissAccountPicker() {
        _showAccountPickerDialog.value = false
    }

    fun dismissAutofillSuggestion() {
        val current = _autofillSuggestion.value
        if (current != null) {
            dismissedAutofillTabHosts[current.tabId] = current.host
        }
        _autofillSuggestion.value = null
        _showAccountPickerDialog.value = false
    }

    fun requestFillCredential(credential: SavedCredentialSummary) {
        val suggestion = _autofillSuggestion.value ?: return
        val targetTabId = suggestion.tabId
        _showAccountPickerDialog.value = false

        val sec = securityPreferences.value
        if (sec.isConfigured && !_isVaultUnlocked.value) {
            beginProtectedAuth(
                reason = "Verify your identity to fill password for ${credential.host}",
                action = PendingProtectedAction.FillCredential(targetTabId, credential.id)
            )
            return
        }
        performFillCredential(targetTabId, credential.id)
    }

    private fun performFillCredential(tabId: String, credentialId: Long) {
        viewModelScope.launch {
            val summary = savedCredentials.value.firstOrNull { it.id == credentialId }
                ?: return@launch
            val password = repository.decryptCredentialPassword(credentialId)
            if (password.isNullOrEmpty()) {
                _snackbarMessages.tryEmit("Unable to decrypt saved password")
                return@launch
            }
            repository.markCredentialUsed(credentialId)
            _commands.tryEmit(
                BrowserCommand.FillWebCredentials(
                    tabId = tabId,
                    expectedHost = summary.host,
                    expectedRegistrableDomain = summary.registrableDomain,
                    savedIsHttps = summary.isHttps,
                    username = summary.username,
                    password = password
                )
            )
        }
    }

    fun onCredentialsFillResult(result: String) {
        when (result) {
            "filled_both", "filled_password" -> {
                _autofillSuggestion.value = null
                _showAccountPickerDialog.value = false
                _snackbarMessages.tryEmit("Filled credentials — tap Sign In to continue")
            }
            "filled_username" -> {
                _snackbarMessages.tryEmit("Username filled — continue to password step to fill")
            }
            "origin_mismatch" -> {
                _autofillSuggestion.value = null
                _showAccountPickerDialog.value = false
                _snackbarMessages.tryEmit("Page changed — autofill canceled for your security")
            }
            else -> {
                _snackbarMessages.tryEmit("No active login fields found on this page")
            }
        }
    }

    fun confirmSavePasswordPrompt(editedUsername: String) {
        val prompt = _passwordSavePrompt.value ?: return
        _passwordSavePrompt.value = null
        viewModelScope.launch {
            val id = repository.saveOrUpdateCredential(
                pageUrlOrHost = prompt.pageUrl,
                username = editedUsername.trim(),
                rawPassword = prompt.password,
                existingId = prompt.existingCredentialId
            )
            if (id != null) {
                _snackbarMessages.tryEmit(
                    if (prompt.isUpdate) {
                        "Updated password for ${prompt.host}"
                    } else {
                        "Saved password for ${prompt.host}"
                    }
                )
            } else {
                _snackbarMessages.tryEmit("Could not save password for this website")
            }
        }
    }

    fun dismissSavePasswordPrompt() {
        _passwordSavePrompt.value = null
    }

    fun saveCredentialManually(
        websiteOrHost: String,
        username: String,
        rawPassword: String,
        existingId: Long? = null
    ) {
        if (websiteOrHost.isBlank() || rawPassword.isEmpty()) {
            _snackbarMessages.tryEmit("Website and password are required")
            return
        }
        viewModelScope.launch {
            val id = repository.saveOrUpdateCredential(
                pageUrlOrHost = websiteOrHost,
                username = username.trim(),
                rawPassword = rawPassword,
                existingId = existingId
            )
            if (id != null) {
                if (existingId != null && _revealedPasswords.value.containsKey(existingId)) {
                    _revealedPasswords.update { it + (existingId to rawPassword) }
                }
                _snackbarMessages.tryEmit(
                    if (existingId != null) "Credential updated" else "Credential saved"
                )
            } else {
                _snackbarMessages.tryEmit("Enter a valid website host or URL")
            }
        }
    }

    fun toggleRevealCredentialPassword(credentialId: Long) {
        if (_revealedPasswords.value.containsKey(credentialId)) {
            _revealedPasswords.update { it - credentialId }
            return
        }
        val sec = securityPreferences.value
        if (sec.isConfigured && !_isVaultUnlocked.value) {
            beginProtectedAuth(
                reason = "Verify your identity to reveal saved password",
                action = PendingProtectedAction.RevealCredential(credentialId)
            )
            return
        }
        performRevealCredential(credentialId)
    }

    private fun performRevealCredential(credentialId: Long) {
        viewModelScope.launch {
            val password = repository.decryptCredentialPassword(credentialId)
            if (password != null) {
                _revealedPasswords.update { it + (credentialId to password) }
            } else {
                _snackbarMessages.tryEmit("Unable to decrypt saved password")
            }
        }
    }

    fun copyCredentialUsername(username: String) {
        if (username.isBlank()) return
        _commands.tryEmit(BrowserCommand.CopySensitiveText("Username", username))
    }

    fun requestCopyCredentialPassword(credentialId: Long) {
        val sec = securityPreferences.value
        if (sec.isConfigured && !_isVaultUnlocked.value) {
            beginProtectedAuth(
                reason = "Verify your identity to copy saved password",
                action = PendingProtectedAction.CopyCredentialPassword(credentialId)
            )
            return
        }
        performCopyCredentialPassword(credentialId)
    }

    private fun performCopyCredentialPassword(credentialId: Long) {
        viewModelScope.launch {
            val password = repository.decryptCredentialPassword(credentialId)
            if (password != null) {
                _commands.tryEmit(BrowserCommand.CopySensitiveText("Password", password))
            } else {
                _snackbarMessages.tryEmit("Unable to decrypt saved password")
            }
        }
    }

    fun deleteCredential(credentialId: Long) {
        viewModelScope.launch {
            _revealedPasswords.update { it - credentialId }
            repository.deleteCredential(credentialId)
            _snackbarMessages.tryEmit("Saved password removed")
        }
    }

    fun clearAllCredentials() {
        viewModelScope.launch {
            _revealedPasswords.value = emptyMap()
            repository.clearAllCredentials()
            _snackbarMessages.tryEmit("All saved passwords cleared")
        }
    }

    fun notifyMessage(message: String) {
        _snackbarMessages.tryEmit(message)
    }

    // --- Microphone & Google Voice Input ---

    fun refreshMicrophonePermission(granted: Boolean) {
        _isMicrophonePermissionGranted.value = granted
        if (granted) {
            _isMicrophonePermissionPermanentlyDenied.value = false
        }
    }

    fun onMicrophonePermissionResult(granted: Boolean, permanentlyDenied: Boolean) {
        _isMicrophonePermissionGranted.value = granted
        _isMicrophonePermissionPermanentlyDenied.value = !granted && permanentlyDenied
        if (granted) {
            _snackbarMessages.tryEmit("Microphone access granted for voice input")
        } else if (permanentlyDenied) {
            _snackbarMessages.tryEmit("Enable Microphone permission in Android App Settings")
        } else {
            _snackbarMessages.tryEmit("Microphone permission is needed for Google voice input")
        }
    }

    fun setMicrophoneAccessEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setMicrophoneAccessEnabled(enabled)
        }
        if (enabled && !_isMicrophonePermissionGranted.value) {
            _commands.tryEmit(BrowserCommand.RequestMicrophonePermission)
        } else {
            _snackbarMessages.tryEmit(
                if (enabled) "Microphone access enabled" else "Microphone access disabled"
            )
        }
    }

    fun requestMicrophoneAccessGrant() {
        if (_isMicrophonePermissionPermanentlyDenied.value) {
            _commands.tryEmit(BrowserCommand.OpenAppStorageSettings)
        } else {
            _commands.tryEmit(BrowserCommand.RequestMicrophonePermission)
        }
    }

    fun clearAllowedMicrophoneOrigins() {
        viewModelScope.launch {
            repository.clearAllowedMicrophoneOrigins()
            _snackbarMessages.tryEmit("Saved website microphone permissions cleared")
        }
    }

    fun requestVoiceInput() {
        if (!microphonePreferences.value.enabled) {
            _snackbarMessages.tryEmit("Turn on Microphone & Voice Input in the menu to use voice search")
            return
        }
        _commands.tryEmit(BrowserCommand.StartVoiceInput)
    }

    fun onVoiceInputResult(spokenQuery: String) {
        val clean = spokenQuery.trim()
        if (clean.isEmpty()) return
        if (_activeOverlay.value != BrowserOverlay.NONE) {
            dismissOverlay()
        }
        submitAddressInput(clean)
    }

    fun showSiteMicrophonePrompt(tabId: String, origin: String, host: String) {
        _pendingSiteMicPrompt.value = SiteMicrophonePromptState(
            tabId = tabId,
            origin = origin,
            host = host.ifBlank { origin }
        )
    }

    fun respondSiteMicrophonePrompt(allow: Boolean, rememberOrigin: Boolean) {
        val prompt = _pendingSiteMicPrompt.value
        _pendingSiteMicPrompt.value = null
        if (allow && rememberOrigin && prompt != null) {
            viewModelScope.launch {
                repository.allowMicrophoneOrigin(prompt.origin)
            }
        }
        _commands.tryEmit(
            BrowserCommand.ResolvePendingWebMicPermission(
                allow = allow,
                rememberOrigin = rememberOrigin
            )
        )
    }

    fun dismissSiteMicrophonePrompt() {
        if (_pendingSiteMicPrompt.value != null) {
            respondSiteMicrophonePrompt(allow = false, rememberOrigin = false)
        }
    }

    // --- Default Browser Registration & Role Management ---

    fun refreshDefaultBrowserStatus(status: DefaultBrowserStatus) {
        _defaultBrowserStatus.value = status
    }

    fun requestSetDefaultBrowser() {
        val status = _defaultBrowserStatus.value
        if (!status.isBrowserEligible) {
            _snackbarMessages.tryEmit("MDJ Mini Browser is not registered to handle web links on this device")
            return
        }
        if (status.isDefaultBrowser) {
            _snackbarMessages.tryEmit("MDJ Mini Browser is already your default browser")
            return
        }
        if (status.capability == DefaultBrowserCapability.UNAVAILABLE) {
            _snackbarMessages.tryEmit("Default browser settings are unavailable on this device")
            return
        }
        _commands.tryEmit(BrowserCommand.RequestSetDefaultBrowser)
    }

    fun onDefaultBrowserRoleResult(wasCanceled: Boolean, status: DefaultBrowserStatus) {
        _defaultBrowserStatus.value = status
        when {
            status.isDefaultBrowser -> {
                _snackbarMessages.tryEmit("MDJ Mini Browser is now your default browser")
            }
            status.capability == DefaultBrowserCapability.ROLE_MANAGER -> {
                _snackbarMessages.tryEmit(
                    if (wasCanceled) {
                        "Default browser request canceled"
                    } else {
                        "MDJ Mini Browser was not set as default browser"
                    }
                )
            }
            else -> {
                _snackbarMessages.tryEmit("Select MDJ Mini Browser under Browser app in Default Apps to finish")
            }
        }
    }

    // --- Predictive Pre-Rendering, Local Cache & Instrumentation ---

    fun onBookmarkHoverOrFocusChanged(
        url: String,
        title: String,
        isLocked: Boolean,
        isActive: Boolean
    ) {
        if (!isActive) {
            val canonical = PreRenderManager.canonicalizeUrl(url)
            if (recentSubmittedCanonicalUrl == canonical &&
                (System.currentTimeMillis() - recentSubmittedAtMs) < 1_500L
            ) {
                return
            }
            performanceCoordinator.preRenderManager.cancelIfMatches(url, "bookmark_hover_exit")
            return
        }
        recentSubmittedCanonicalUrl = null
        val condition = performanceCoordinator.networkConditionProvider.currentCondition()
        val decision = NavigationPredictor.evaluateBookmarkHoverOrFocus(
            url = url,
            title = title,
            isLocked = isLocked,
            preRenderEnabled = performancePreferences.value.preRenderEnabled,
            networkCondition = condition
        )
        when (decision) {
            is PreRenderDecision.Allow -> {
                performanceCoordinator.preRenderManager.schedulePreRender(
                    url = decision.prediction.url,
                    isDesktopMode = uiState.value.isActiveTabDesktop,
                    source = decision.prediction.source,
                    preRenderEnabled = true,
                    networkCondition = condition
                )
            }
            is PreRenderDecision.Skip -> {
                if (decision.reason == "do_not_prerender_setting" ||
                    decision.reason == "metered_network" ||
                    decision.reason == "slow_network" ||
                    decision.reason == "offline"
                ) {
                    performanceCoordinator.metricsTracker.recordPreRenderSkippedByPolicy(decision.reason)
                }
                performanceCoordinator.preRenderManager.cancelIfMatches(url, decision.reason)
            }
        }
    }

    fun onAddressOrSearchInputChanged(rawQuery: String) {
        recentSubmittedCanonicalUrl = null
        if (rawQuery.isBlank()) {
            performanceCoordinator.preRenderManager.cancelPending("query_cleared")
            return
        }
        val sec = securityPreferences.value
        val unlocked = _isVaultUnlocked.value
        val currentBookmarks = bookmarks.value
        val currentHistory = history.value
        val preRenderEnabled = performancePreferences.value.preRenderEnabled
        val condition = performanceCoordinator.networkConditionProvider.currentCondition()

        val decision = NavigationPredictor.evaluateAddressInput(
            rawQuery = rawQuery,
            bookmarks = currentBookmarks,
            history = currentHistory,
            isSecurityConfigured = sec.isConfigured,
            isVaultUnlocked = unlocked,
            preRenderEnabled = preRenderEnabled,
            networkCondition = condition
        )
        when (decision) {
            is PreRenderDecision.Allow -> {
                performanceCoordinator.preRenderManager.schedulePreRender(
                    url = decision.prediction.url,
                    isDesktopMode = uiState.value.isActiveTabDesktop,
                    source = decision.prediction.source,
                    preRenderEnabled = true,
                    networkCondition = condition
                )
            }
            is PreRenderDecision.Skip -> {
                if (decision.reason == "do_not_prerender_setting" ||
                    decision.reason == "metered_network" ||
                    decision.reason == "slow_network" ||
                    decision.reason == "offline"
                ) {
                    val hasLikelyTarget = NavigationPredictor.predictBestCandidate(
                        rawQuery = rawQuery,
                        bookmarks = currentBookmarks,
                        history = currentHistory,
                        isSecurityConfigured = sec.isConfigured,
                        isVaultUnlocked = unlocked
                    ) != null
                    if (hasLikelyTarget) {
                        performanceCoordinator.metricsTracker.recordPreRenderSkippedByPolicy(decision.reason)
                    }
                }
                performanceCoordinator.preRenderManager.cancelPending("input_changed_no_match")
            }
        }
    }

    fun onInputFocusLost() {
        val activePreRender = performanceCoordinator.preRenderManager.status.value.activeUrl
        if (activePreRender != null &&
            recentSubmittedCanonicalUrl == PreRenderManager.canonicalizeUrl(activePreRender) &&
            (System.currentTimeMillis() - recentSubmittedAtMs) < 1_500L
        ) {
            return
        }
        performanceCoordinator.preRenderManager.cancelPending("input_focus_lost")
    }

    fun cancelSpeculativePreRender(reason: String = "canceled") {
        recentSubmittedCanonicalUrl = null
        performanceCoordinator.preRenderManager.cancelPending(reason)
    }

    fun currentNetworkCondition(): NetworkCondition =
        performanceCoordinator.networkConditionProvider.currentCondition()

    fun setPreRenderEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setPreRenderEnabled(enabled)
            if (!enabled) {
                performanceCoordinator.preRenderManager.cancelPending("setting_disabled")
            }
            _snackbarMessages.tryEmit(
                if (enabled) "Predictive pre-rendering enabled" else "Predictive pre-rendering turned off"
            )
        }
    }

    fun setLocalCacheEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setLocalCacheEnabled(enabled)
            performanceCoordinator.resourceCache.setEnabled(enabled)
            _snackbarMessages.tryEmit(
                if (enabled) "Local resource cache enabled" else "Local resource cache paused"
            )
        }
    }

    fun setInstrumentationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setInstrumentationEnabled(enabled)
            performanceCoordinator.metricsTracker.setEnabled(enabled)
            _snackbarMessages.tryEmit(
                if (enabled) "Performance metrics enabled" else "Performance metrics paused"
            )
        }
    }

    fun clearPerformanceCache() {
        performanceCoordinator.preRenderManager.clearAll()
        performanceCoordinator.resourceCache.clearAll()
        _snackbarMessages.tryEmit("Local resource cache cleared")
    }

    fun resetPerformanceMetrics() {
        performanceCoordinator.metricsTracker.reset()
        _snackbarMessages.tryEmit("Performance metrics reset")
    }

    // --- IRRITATOR System Coordination ---

    fun onAppLaunchedForIrritator() {
        irritatorManager.onAppLaunched()
    }

    fun onAppResumedForIrritator() {
        irritatorManager.onAppResumed()
    }

    fun submitIrritatorCode(rawCode: String) {
        when (val result = irritatorManager.submitCode(rawCode)) {
            IrritatorCodeResult.MasterOverrideActivated -> {
                _snackbarMessages.tryEmit("IRRITATOR permanently disabled")
            }
            is IrritatorCodeResult.StageUnlocked -> {
                _snackbarMessages.tryEmit("Stage ${result.stage} unlocked")
            }
            IrritatorCodeResult.Empty,
            IrritatorCodeResult.Invalid -> Unit
        }
    }

    fun requestIrritatorCodeByEmail(stage: Int) {
        irritatorManager.onExternalCodeRequestLaunched()
        _commands.tryEmit(BrowserCommand.RequestIrritatorCodeByEmail(stage))
    }

    fun requestIrritatorCodeByWhatsApp(stage: Int) {
        irritatorManager.onExternalCodeRequestLaunched()
        _commands.tryEmit(BrowserCommand.RequestIrritatorCodeByWhatsApp(stage))
    }

    fun reportIrritatorExternalLaunchError(message: String) {
        irritatorManager.reportExternalLaunchError(message)
    }

    fun clearIrritatorError() {
        irritatorManager.clearFeedbackMessages()
    }

    private inline fun updateTab(
        tabId: String,
        transform: (BrowserTabState) -> BrowserTabState
    ) {
        _tabs.update { list ->
            list.map { if (it.id == tabId) transform(it) else it }
        }
    }

    private fun persistTabs() {
        val snapshot = _tabs.value
        val activeId = _activeTabId.value
        if (snapshot.isEmpty() || activeId.isBlank()) return
        viewModelScope.launch {
            repository.saveTabSessions(snapshot, activeId)
        }
    }

    class Factory(
        private val repository: BrowserRepository,
        private val performanceCoordinator: BrowserPerformanceCoordinator? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return if (performanceCoordinator != null) {
                BrowserViewModel(
                    repository = repository,
                    performanceCoordinator = performanceCoordinator
                )
            } else {
                BrowserViewModel(repository = repository)
            } as T
        }
    }

    companion object {
        const val BOTTOM_TOOLBAR_AUTO_COLLAPSE_DELAY_MS: Long = 3_000L
    }
}
