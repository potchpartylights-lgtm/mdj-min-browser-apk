package com.mdj.minibrowser.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mdj.minibrowser.domain.BrowserOverlay
import com.mdj.minibrowser.domain.BrowserTabState
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.DownloadTransferState
import com.mdj.minibrowser.domain.DownloadTransferStatus
import com.mdj.minibrowser.domain.FileExplorerSection
import com.mdj.minibrowser.domain.ThemeMode
import com.mdj.minibrowser.domain.WebPageError
import com.mdj.minibrowser.ui.BrowserViewModel
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.MdjAmbientBackdrop
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.components.TabCountBadge
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors
import com.mdj.minibrowser.webview.AdBlockerEngine
import com.mdj.minibrowser.webview.BrowserWebViewPool
import com.mdj.minibrowser.webview.FullscreenVideoSession

@Composable
fun BrowserScreen(
    viewModel: BrowserViewModel,
    webViewPool: BrowserWebViewPool,
    snackbarHostState: SnackbarHostState,
    onOpenSystemDownloads: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val bookmarks by viewModel.bookmarks.collectAsStateWithLifecycle()
    val bookmarkFolders by viewModel.bookmarkFolders.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val downloadPreferences by viewModel.downloadPreferences.collectAsStateWithLifecycle()
    val pendingDownloadPrompt by viewModel.pendingDownloadPrompt.collectAsStateWithLifecycle()
    val downloadTransfers by viewModel.downloadTransfers.collectAsStateWithLifecycle()
    val linkContextTarget by viewModel.linkContextTarget.collectAsStateWithLifecycle()
    val securityPreferences by viewModel.securityPreferences.collectAsStateWithLifecycle()
    val isVaultUnlocked by viewModel.isVaultUnlocked.collectAsStateWithLifecycle()
    val biometricCapability by viewModel.biometricCapability.collectAsStateWithLifecycle()
    val passwordPromptState by viewModel.passwordPromptState.collectAsStateWithLifecycle()
    val securityFeedback by viewModel.securityFeedback.collectAsStateWithLifecycle()
    val adBlockerPreferences by viewModel.adBlockerPreferences.collectAsStateWithLifecycle()
    val savedCredentials by viewModel.savedCredentials.collectAsStateWithLifecycle()
    val passwordManagerPreferences by viewModel.passwordManagerPreferences.collectAsStateWithLifecycle()
    val autofillSuggestion by viewModel.autofillSuggestion.collectAsStateWithLifecycle()
    val showAccountPickerDialog by viewModel.showAccountPickerDialog.collectAsStateWithLifecycle()
    val passwordSavePrompt by viewModel.passwordSavePrompt.collectAsStateWithLifecycle()
    val revealedPasswords by viewModel.revealedPasswords.collectAsStateWithLifecycle()
    val storageSnapshot by viewModel.storageSnapshot.collectAsStateWithLifecycle()
    val isLegacyStoragePermanentlyDenied by viewModel.storagePermissionPermanentlyDenied.collectAsStateWithLifecycle()
    val microphonePreferences by viewModel.microphonePreferences.collectAsStateWithLifecycle()
    val isMicrophonePermissionGranted by viewModel.isMicrophonePermissionGranted.collectAsStateWithLifecycle()
    val isMicrophonePermissionPermanentlyDenied by viewModel.isMicrophonePermissionPermanentlyDenied.collectAsStateWithLifecycle()
    val pendingSiteMicPrompt by viewModel.pendingSiteMicPrompt.collectAsStateWithLifecycle()
    val defaultBrowserStatus by viewModel.defaultBrowserStatus.collectAsStateWithLifecycle()
    val performancePreferences by viewModel.performancePreferences.collectAsStateWithLifecycle()
    val performanceMetrics by viewModel.performanceMetrics.collectAsStateWithLifecycle()
    val inAppStoragePickerState by viewModel.inAppStoragePickerState.collectAsStateWithLifecycle()
    val isBottomToolbarExpanded by viewModel.isBottomToolbarExpanded.collectAsStateWithLifecycle()
    val homeSearchFocusNonce by viewModel.homeSearchFocusNonce.collectAsStateWithLifecycle()
    val downloadRecords by viewModel.downloadRecords.collectAsStateWithLifecycle()
    val fileExplorerState by viewModel.fileExplorerState.collectAsStateWithLifecycle()
    val internalFilePreview by viewModel.internalFilePreview.collectAsStateWithLifecycle()
    val fullscreenVideo by webViewPool.fullscreenVideoSession.collectAsStateWithLifecycle()
    val irritatorState by viewModel.irritatorState.collectAsStateWithLifecycle()

    val activeTab = uiState.activeTab
    val isActiveTabDesktop = uiState.isActiveTabDesktop
    val glass = LocalMdjGlassColors.current
    val focusManager = LocalFocusManager.current

    var isAddressFocused by remember { mutableStateOf(false) }
    var addressText by remember { mutableStateOf("") }

    val imeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
    val isImeVisible = imeBottomPx > 0
    val activeAutofill = autofillSuggestion?.takeIf {
        it.tabId == activeTab.id &&
            !activeTab.isHomePage &&
            uiState.activeOverlay == BrowserOverlay.NONE &&
            passwordSavePrompt == null &&
            !isAddressFocused
    }

    LaunchedEffect(activeTab.id, activeTab.url, activeTab.isHomePage, isAddressFocused) {
        if (activeTab.isHomePage) {
            isAddressFocused = false
        }
        if (!isAddressFocused) {
            addressText = if (activeTab.isHomePage) "" else activeTab.url
        }
    }

    LaunchedEffect(glass.isDark) {
        webViewPool.setDarkMode(glass.isDark)
    }
    LaunchedEffect(activeTab.id, activeTab.isHomePage) {
        webViewPool.pauseInactiveTabs(activeTab.id, activeTab.isHomePage)
    }
    LaunchedEffect(
        activeTab.id,
        activeTab.isHomePage,
        uiState.activeOverlay,
        isImeVisible,
        imeBottomPx,
        activeAutofill != null,
        downloadTransfers.isNotEmpty()
    ) {
        val shouldTrackImeForWebView = !activeTab.isHomePage &&
            uiState.activeOverlay == BrowserOverlay.NONE &&
            isImeVisible
        if (shouldTrackImeForWebView) {
            val extraMarginDp = 20 +
                (if (activeAutofill != null) 72 else 0) +
                (if (downloadTransfers.isNotEmpty()) 84 else 0)
            webViewPool.updateImeState(
                tabId = activeTab.id,
                imeVisible = true,
                extraBottomMarginDp = extraMarginDp
            )
            kotlinx.coroutines.delay(90L)
            webViewPool.ensureFocusedInputVisible(activeTab.id)
            kotlinx.coroutines.delay(180L)
            webViewPool.ensureFocusedInputVisible(activeTab.id)
        } else {
            webViewPool.updateImeState(
                tabId = if (!activeTab.isHomePage) activeTab.id else null,
                imeVisible = false
            )
        }
    }

    BackHandler(
        enabled = fullscreenVideo != null ||
            internalFilePreview != null ||
            pendingSiteMicPrompt != null ||
            passwordPromptState != null ||
            showAccountPickerDialog ||
            passwordSavePrompt != null ||
            linkContextTarget != null ||
            inAppStoragePickerState != null ||
            pendingDownloadPrompt != null ||
            uiState.activeOverlay != BrowserOverlay.NONE ||
            isAddressFocused ||
            uiState.canHandleSystemBack
    ) {
        when {
            fullscreenVideo != null -> webViewPool.exitFullscreenVideo()
            internalFilePreview != null -> viewModel.dismissInternalFilePreview()
            pendingSiteMicPrompt != null -> viewModel.dismissSiteMicrophonePrompt()
            passwordPromptState != null -> viewModel.dismissPasswordPrompt()
            showAccountPickerDialog -> viewModel.dismissAccountPicker()
            passwordSavePrompt != null -> viewModel.dismissSavePasswordPrompt()
            linkContextTarget != null -> viewModel.dismissLinkContextMenu()
            inAppStoragePickerState != null -> viewModel.dismissInAppStoragePicker()
            pendingDownloadPrompt != null -> viewModel.dismissDownloadPrompt()
            uiState.activeOverlay == BrowserOverlay.DOWNLOADS &&
                fileExplorerState.activeSection == FileExplorerSection.FOLDERS &&
                fileExplorerState.canNavigateUp -> viewModel.navigateExplorerUp()
            uiState.activeOverlay != BrowserOverlay.NONE -> viewModel.dismissOverlay()
            isAddressFocused -> focusManager.clearFocus()
            else -> viewModel.goBack()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideViewport = maxWidth >= 600.dp
        LaunchedEffect(isWideViewport) {
            viewModel.updateAutoViewportWide(isWideViewport)
        }

        MdjAmbientBackdrop()

        Column(modifier = Modifier.fillMaxSize()) {
            // Show Top Floating Glass Address Bar only on active web pages (avoid duplicate search bar on homepage)
            if (!activeTab.isHomePage) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    FloatingAddressBar(
                        activeTab = activeTab,
                        addressText = addressText,
                        isFocused = isAddressFocused,
                        isBookmarked = uiState.isCurrentUrlBookmarked,
                        isDesktopView = isActiveTabDesktop,
                        adBlockerEnabled = adBlockerPreferences.enabled,
                        isSiteWhitelisted = AdBlockerEngine.isSiteWhitelisted(
                            activeTab.url,
                            adBlockerPreferences.whitelistedHosts
                        ),
                        onAddressChange = { nextAddress ->
                            addressText = nextAddress
                            viewModel.onAddressOrSearchInputChanged(nextAddress)
                        },
                        onFocusChange = { focused ->
                            isAddressFocused = focused
                            if (focused) {
                                addressText = activeTab.url
                            } else {
                                viewModel.onInputFocusLost()
                            }
                        },
                        onSubmit = {
                            val submitted = addressText
                            viewModel.submitAddressInput(submitted)
                            focusManager.clearFocus()
                        },
                        onToggleDesktopView = { viewModel.toggleCurrentTabDesktopMode() },
                        onSharePage = { viewModel.shareCurrentPage() },
                        onToggleBookmark = { viewModel.toggleCurrentBookmark() },
                        onReloadOrStop = { viewModel.reloadOrStop() },
                        onVoiceSearchClick = { viewModel.requestVoiceInput() },
                        modifier = Modifier.widthIn(max = 760.dp)
                    )
                }
            }

            // Main Browser Viewport
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (activeTab.isHomePage) {
                    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                    BrowserHomeScreen(
                        bookmarks = bookmarks,
                        shortcuts = shortcuts,
                        isSecurityConfigured = securityPreferences.isConfigured,
                        isVaultUnlocked = isVaultUnlocked,
                        themeMode = uiState.themeMode,
                        searchFocusNonce = homeSearchFocusNonce,
                        onSearchOrUrlSubmit = { query -> viewModel.submitAddressInput(query) },
                        onOpenShortcut = { shortcut -> viewModel.launchShortcut(shortcut) },
                        onAddShortcut = { title, url, badge, accentHex, actionType ->
                            viewModel.addShortcut(title, url, badge, accentHex, actionType)
                        },
                        onUpdateShortcut = { id, title, url, badge, accentHex, actionType ->
                            viewModel.updateOrReplaceShortcut(id, title, url, badge, accentHex, actionType)
                        },
                        onRemoveShortcut = { id -> viewModel.removeShortcut(id) },
                        onMoveShortcut = { id, delta -> viewModel.moveShortcut(id, delta) },
                        onOpenShortcutSettings = { viewModel.showOverlay(BrowserOverlay.SHORTCUT_SETTINGS) },
                        onOpenBookmark = { url -> viewModel.openUrlInActiveTab(url) },
                        onShareBookmark = { url, title -> viewModel.shareUrl(url, title) },
                        onViewAllBookmarks = { viewModel.showOverlay(BrowserOverlay.BOOKMARKS) },
                        onToggleTheme = {
                            val next = if (glass.isDark) ThemeMode.LIGHT else ThemeMode.DARK
                            viewModel.setThemeMode(next)
                        },
                        onVoiceSearchClick = { viewModel.requestVoiceInput() },
                        onSearchInputChange = { query ->
                            viewModel.onAddressOrSearchInputChanged(query)
                        },
                        onSearchFocusChange = { focused ->
                            if (!focused) {
                                viewModel.onInputFocusLost()
                            }
                        },
                        onBookmarkHoverOrFocusChange = { url, title, isLocked, active ->
                            viewModel.onBookmarkHoverOrFocusChanged(
                                url = url,
                                title = title,
                                isLocked = isLocked,
                                isActive = active
                            )
                        },
                        onBottomToolbarVisibilityChange = { visible ->
                            viewModel.setBottomToolbarExpanded(visible)
                        },
                        contentPadding = PaddingValues(
                            top = statusBarTop,
                            bottom = if (isImeVisible) 16.dp else 84.dp
                        )
                    )
                } else {
                    WebViewTabViewport(
                        tab = activeTab,
                        isDesktopMode = isActiveTabDesktop,
                        webViewPool = webViewPool,
                        onRetry = { viewModel.retryFailedPage() },
                        onTryAlternate = { viewModel.tryAlternateErrorUrl() },
                        onBackHome = { viewModel.goHome() }
                    )
                }
            }
        }

        // Bottom Floating Glass Navigation Dock (auto-collapsible on scroll)
        val canShowBottomChrome = !isImeVisible && !isAddressFocused && uiState.activeOverlay == BrowserOverlay.NONE
        AnimatedVisibility(
            visible = canShowBottomChrome && isBottomToolbarExpanded,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            DisposableEffect(Unit) {
                onDispose {
                    viewModel.setBottomToolbarInUse(false)
                }
            }
            FloatingBottomNavigationBar(
                activeTab = activeTab,
                tabCount = uiState.tabs.size,
                canGoBack = uiState.canToolbarGoBack,
                onBack = { viewModel.goBack() },
                onForward = { viewModel.goForward() },
                onHome = { viewModel.goHome() },
                onOpenTabSwitcher = { viewModel.showOverlay(BrowserOverlay.TAB_SWITCHER) },
                onOpenMenu = { viewModel.showOverlay(BrowserOverlay.MENU) },
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .testTag("bottom_toolbar_dock")
                    .pointerInput(viewModel) {
                        awaitPointerEventScope {
                            var isHovered = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val isPressed = event.changes.any { it.pressed }
                                when (event.type) {
                                    PointerEventType.Enter -> isHovered = true
                                    PointerEventType.Exit -> isHovered = false
                                    PointerEventType.Release -> if (!isPressed) isHovered = false
                                }
                                viewModel.setBottomToolbarInUse(isPressed || isHovered)
                            }
                        }
                    }
            )
        }

        // Compact Expand Handle shown while bottom toolbar is auto-collapsed
        AnimatedVisibility(
            visible = canShowBottomChrome && !isBottomToolbarExpanded,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
        ) {
            CollapsedBottomToolbarHandle(
                tabCount = uiState.tabs.size,
                onExpand = { viewModel.setBottomToolbarExpanded(true) }
            )
        }

        // Universal Autofill Suggestion Bar (never auto-logs in or clicks Sign In)
        AnimatedVisibility(
            visible = activeAutofill != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(
                    bottom = when {
                        isImeVisible -> 10.dp
                        isBottomToolbarExpanded -> 86.dp
                        else -> 60.dp
                    },
                    start = 16.dp,
                    end = 16.dp
                )
        ) {
            activeAutofill?.let { suggestion ->
                AutofillSuggestionBar(
                    suggestion = suggestion,
                    onFillSingleAccount = { account -> viewModel.requestFillCredential(account) },
                    onOpenAccountPicker = { viewModel.openAccountPicker() },
                    onDismiss = { viewModel.dismissAutofillSuggestion() },
                    modifier = Modifier.widthIn(max = 560.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = downloadTransfers.isNotEmpty() && uiState.activeOverlay == BrowserOverlay.NONE,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(
                    bottom = when {
                        isImeVisible -> 10.dp
                        isBottomToolbarExpanded -> 86.dp
                        else -> 60.dp
                    },
                    start = 16.dp,
                    end = 16.dp
                )
        ) {
            DownloadTransfersBanner(
                transfers = downloadTransfers,
                onOpenDownloadManager = {
                    viewModel.openDownloadsExplorer(FileExplorerSection.DOWNLOADS)
                },
                onOpenTransfer = { transfer -> viewModel.openDownloadedTransfer(transfer) },
                onOpenTransferFolder = { transfer ->
                    viewModel.openFolderInExplorer(transfer.folderPathOrUri, transfer.destinationLabel)
                },
                onPauseTransfer = { id -> viewModel.pauseDownloadTransfer(id) },
                onResumeTransfer = { id -> viewModel.resumeDownloadTransfer(id) },
                onCancelTransfer = { id -> viewModel.cancelDownloadTransfer(id) },
                onRetryTransfer = { id -> viewModel.retryDownloadTransfer(id) },
                onSaveAsTransfer = { id -> viewModel.saveTransferWithPicker(id) },
                onDismissTransfer = { id -> viewModel.dismissDownloadTransfer(id) },
                onClearFinished = { viewModel.clearFinishedDownloads() },
                modifier = Modifier.widthIn(max = 560.dp)
            )
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(
                    bottom = when {
                        isImeVisible -> 10.dp
                        isBottomToolbarExpanded -> 82.dp
                        else -> 56.dp
                    },
                    start = 16.dp,
                    end = 16.dp
                )
        )

        // Overlays
        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.TAB_SWITCHER,
            enter = fadeIn(spring()) + scaleIn(initialScale = 0.96f),
            exit = fadeOut(spring()) + scaleOut(targetScale = 0.96f)
        ) {
            TabSwitcherOverlay(
                tabs = uiState.tabs,
                activeTabId = uiState.activeTabId,
                browsingViewMode = uiState.browsingViewMode,
                autoPrefersDesktop = uiState.autoPrefersDesktop,
                onSelectTab = { viewModel.switchTab(it) },
                onShareTab = { url, title -> viewModel.shareUrl(url, title) },
                onCloseTab = { viewModel.closeTab(it) },
                onCreateNewTab = { viewModel.createNewTab() },
                onCloseAllTabs = { viewModel.closeAllTabs() },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.BOOKMARKS,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut()
        ) {
            BookmarksOverlay(
                bookmarks = bookmarks,
                folders = bookmarkFolders,
                isSecurityConfigured = securityPreferences.isConfigured,
                isVaultUnlocked = isVaultUnlocked,
                onOpenBookmark = { bookmark -> viewModel.requestOpenBookmark(bookmark) },
                onOpenInNewTab = { bookmark -> viewModel.requestOpenBookmarkInNewTab(bookmark) },
                onShareBookmark = { bookmark -> viewModel.requestShareBookmark(bookmark) },
                onRemoveBookmark = { bookmark -> viewModel.requestRemoveBookmark(bookmark) },
                onToggleProtection = { bookmark -> viewModel.toggleBookmarkProtection(bookmark) },
                onCreateFolder = { name, assignBookmarkId ->
                    viewModel.createBookmarkFolder(name, assignBookmarkId)
                },
                onRenameFolder = { folderId, newName ->
                    viewModel.renameBookmarkFolder(folderId, newName)
                },
                onDeleteFolder = { folderId ->
                    viewModel.deleteBookmarkFolder(folderId)
                },
                onMoveBookmarkToFolder = { bookmark, folderId ->
                    viewModel.moveBookmarkToFolder(bookmark, folderId)
                },
                onBookmarkHoverOrFocusChange = { url, title, isLocked, active ->
                    viewModel.onBookmarkHoverOrFocusChanged(
                        url = url,
                        title = title,
                        isLocked = isLocked,
                        isActive = active
                    )
                },
                onUnlockVault = { viewModel.requestUnlockVault() },
                onLockVault = { viewModel.lockVault() },
                onOpenSecuritySettings = { viewModel.showOverlay(BrowserOverlay.SECURITY_SETTINGS) },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.HISTORY,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut()
        ) {
            HistoryOverlay(
                history = history,
                isHistoryLocked = securityPreferences.isConfigured &&
                    securityPreferences.historyLockEnabled &&
                    !isVaultUnlocked,
                isHistoryLockConfigured = securityPreferences.isConfigured &&
                    securityPreferences.historyLockEnabled,
                onOpenUrl = { url -> viewModel.openUrlInActiveTab(url) },
                onShareHistory = { url, title -> viewModel.shareUrl(url, title) },
                onDeleteItem = { id -> viewModel.deleteHistoryItem(id) },
                onClearAll = { viewModel.clearHistory() },
                onUnlockHistory = { viewModel.requestUnlockHistory() },
                onLockVault = { viewModel.lockVault() },
                onOpenSecuritySettings = { viewModel.showOverlay(BrowserOverlay.SECURITY_SETTINGS) },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.MENU,
            enter = slideInVertically(initialOffsetY = { it / 3 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 3 }) + fadeOut()
        ) {
            val storageStatusBadge = when {
                !storageSnapshot.hasAllFilesAccess &&
                    (!storageSnapshot.isAndroid11Plus && !storageSnapshot.legacyWritePermissionGranted) ->
                    "Needed"
                storageSnapshot.hasMountedSdCard -> "Internal + SD"
                storageSnapshot.hasAllFilesAccess -> "Full Access"
                else -> "Grant Access"
            }
            BrowserMenuOverlay(
                activeTab = activeTab,
                isBookmarked = uiState.isCurrentUrlBookmarked,
                bookmarkCount = bookmarks.size,
                historyCount = history.size,
                shortcutCount = shortcuts.size,
                savedPasswordCount = savedCredentials.size,
                downloadCount = downloadRecords.size,
                activeDownloadCount = downloadTransfers.count { it.status.isInQueue },
                themeMode = uiState.themeMode,
                browsingViewMode = uiState.browsingViewMode,
                autoPrefersDesktop = uiState.autoPrefersDesktop,
                isActiveTabDesktop = isActiveTabDesktop,
                downloadPreferences = downloadPreferences,
                securityPreferences = securityPreferences,
                adBlockerPreferences = adBlockerPreferences,
                microphonePreferences = microphonePreferences,
                isMicrophonePermissionGranted = isMicrophonePermissionGranted,
                isMicrophonePermissionPermanentlyDenied = isMicrophonePermissionPermanentlyDenied,
                defaultBrowserStatus = defaultBrowserStatus,
                performancePreferences = performancePreferences,
                performanceMetrics = performanceMetrics,
                networkAllowsPreRender = viewModel.currentNetworkCondition().allowsSpeculativePreRender,
                storageStatusBadge = storageStatusBadge,
                isVaultUnlocked = isVaultUnlocked,
                onDismiss = { viewModel.dismissOverlay() },
                onNewTab = { viewModel.createNewTab() },
                onToggleBookmark = { viewModel.toggleCurrentBookmark() },
                onShareCurrentPage = { viewModel.shareCurrentPage() },
                onReload = { viewModel.reloadOrStop() },
                onToggleTabDesktopMode = { viewModel.toggleCurrentTabDesktopMode() },
                onSelectBrowsingViewMode = { mode -> viewModel.setBrowsingViewMode(mode) },
                onOpenBookmarks = { viewModel.showOverlay(BrowserOverlay.BOOKMARKS) },
                onOpenHistory = { viewModel.requestOpenHistory() },
                onOpenPasswordManager = { viewModel.requestOpenPasswordManager() },
                onOpenDownloads = { viewModel.openDownloadsExplorer() },
                onOpenShortcutSettings = { viewModel.showOverlay(BrowserOverlay.SHORTCUT_SETTINGS) },
                onOpenSecuritySettings = { viewModel.showOverlay(BrowserOverlay.SECURITY_SETTINGS) },
                onOpenStorageSettings = { viewModel.showOverlay(BrowserOverlay.STORAGE_SETTINGS) },
                onRequestSetDefaultBrowser = { viewModel.requestSetDefaultBrowser() },
                onToggleAdBlocker = { enabled -> viewModel.setAdBlockerEnabled(enabled) },
                onToggleSiteAdBlocker = { viewModel.toggleCurrentSiteAdBlocker() },
                onResetAdBlockerStats = { viewModel.resetAdBlockerStats() },
                onTogglePreRender = { enabled -> viewModel.setPreRenderEnabled(enabled) },
                onToggleLocalCache = { enabled -> viewModel.setLocalCacheEnabled(enabled) },
                onToggleInstrumentation = { enabled -> viewModel.setInstrumentationEnabled(enabled) },
                onClearPerformanceCache = { viewModel.clearPerformanceCache() },
                onResetPerformanceMetrics = { viewModel.resetPerformanceMetrics() },
                onToggleMicrophoneAccess = { enabled -> viewModel.setMicrophoneAccessEnabled(enabled) },
                onRequestMicrophoneGrant = { viewModel.requestMicrophoneAccessGrant() },
                onResetAllowedMicrophoneSites = { viewModel.clearAllowedMicrophoneOrigins() },
                onStartVoiceSearch = { viewModel.requestVoiceInput() },
                onSelectTheme = { mode -> viewModel.setThemeMode(mode) },
                onSelectDownloadMode = { mode -> viewModel.setDownloadMode(mode) },
                onPickCustomDownloadFolder = { viewModel.openInAppFolderPicker() },
                onClearBrowsingData = { viewModel.clearAllBrowsingData() }
            )
        }

        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.DOWNLOADS,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut()
        ) {
            FileExplorerOverlay(
                explorerState = fileExplorerState,
                downloadRecords = downloadRecords,
                activeTransfers = downloadTransfers,
                downloadPreferences = downloadPreferences,
                onSwitchSection = { section -> viewModel.switchExplorerSection(section) },
                onSelectLocationShortcut = { shortcut -> viewModel.selectExplorerLocationShortcut(shortcut) },
                onNavigateUp = { viewModel.navigateExplorerUp() },
                onRefresh = { viewModel.refreshExplorerData() },
                onSearchQueryChange = { query -> viewModel.updateExplorerSearchQuery(query) },
                onCycleSortOrder = { next -> viewModel.setExplorerSortOrder(next) },
                onToggleSelectionMode = { viewModel.toggleExplorerSelectionMode() },
                onToggleEntrySelection = { id -> viewModel.toggleExplorerEntrySelection(id) },
                onOpenEntry = { entry -> viewModel.openExplorerEntry(entry) },
                onOpenEntryExternally = { entry -> viewModel.openEntryExternally(entry) },
                onOpenContainingFolder = { entry ->
                    viewModel.openFolderInExplorer(entry.folderPathOrUri, entry.folderLabel)
                },
                onShareEntry = { entry -> viewModel.shareExplorerEntry(entry) },
                onDeleteEntries = { entries -> viewModel.deleteExplorerEntries(entries) },
                onRedownloadEntry = { entry -> viewModel.redownloadExplorerEntry(entry) },
                onCopySourceUrl = { url -> viewModel.copyUrl(url) },
                onAddManualDownload = { url, name -> viewModel.startManualUrlDownload(url, name) },
                onOpenTransferInApp = { transfer -> viewModel.openDownloadedTransfer(transfer) },
                onOpenTransferFolder = { transfer ->
                    viewModel.openFolderInExplorer(transfer.folderPathOrUri, transfer.destinationLabel)
                },
                onPauseTransfer = { id -> viewModel.pauseDownloadTransfer(id) },
                onResumeTransfer = { id -> viewModel.resumeDownloadTransfer(id) },
                onCancelTransfer = { id -> viewModel.cancelDownloadTransfer(id) },
                onSaveAsTransfer = { id -> viewModel.saveTransferWithPicker(id) },
                onRetryTransfer = { id -> viewModel.retryDownloadTransfer(id) },
                onDismissTransfer = { id -> viewModel.dismissDownloadTransfer(id) },
                onClearFinishedTransfers = { viewModel.clearFinishedDownloads() },
                onClearDownloadHistory = { viewModel.clearAllDownloadHistory() },
                onOpenStorageSettings = { viewModel.showOverlay(BrowserOverlay.STORAGE_SETTINGS) },
                onOpenSystemDownloadsFallback = { viewModel.openAndroidSystemDownloadsApp() },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.STORAGE_SETTINGS,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut()
        ) {
            StoragePermissionsOverlay(
                storageSnapshot = storageSnapshot,
                downloadPreferences = downloadPreferences,
                isLegacyPermissionPermanentlyDenied = isLegacyStoragePermanentlyDenied,
                onRequestLegacyPermission = { viewModel.requestLegacyStoragePermission() },
                onRequestAllFilesAccess = { viewModel.requestAllFilesAccessPermission() },
                onOpenAppSettings = { viewModel.openAppStorageSettings() },
                onBrowseInAppFolder = { kind -> viewModel.openInAppFolderPicker(kind) },
                onPickVolumeFolder = { kind -> viewModel.requestFolderPicker(kind) },
                onSelectGrantedFolder = { folder -> viewModel.selectGrantedFolder(folder) },
                onRevokeGrantedFolder = { uriString -> viewModel.revokeGrantedFolder(uriString) },
                onSelectDownloadMode = { mode -> viewModel.setDownloadMode(mode) },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.SHORTCUT_SETTINGS,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut()
        ) {
            ShortcutSettingsOverlay(
                shortcuts = shortcuts,
                onAddShortcut = { title, url, badge, accentHex, actionType ->
                    viewModel.addShortcut(title, url, badge, accentHex, actionType)
                },
                onUpdateShortcut = { id, title, url, badge, accentHex, actionType ->
                    viewModel.updateOrReplaceShortcut(id, title, url, badge, accentHex, actionType)
                },
                onRemoveShortcut = { id -> viewModel.removeShortcut(id) },
                onMoveShortcut = { id, delta -> viewModel.moveShortcut(id, delta) },
                onResetDefaults = { viewModel.resetDefaultShortcuts() },
                onLaunchShortcut = { shortcut -> viewModel.launchShortcut(shortcut) },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.SECURITY_SETTINGS,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut()
        ) {
            SecuritySettingsOverlay(
                securityPreferences = securityPreferences,
                biometricCapability = biometricCapability,
                isVaultUnlocked = isVaultUnlocked,
                protectedBookmarkCount = bookmarks.count { it.isProtected },
                savedPasswordCount = savedCredentials.size,
                feedback = securityFeedback,
                onSaveOrUpdatePassword = { current, newPass, confirm ->
                    viewModel.saveOrUpdatePassword(current, newPass, confirm)
                },
                onRemovePassword = { current ->
                    viewModel.removePassword(current)
                },
                onToggleBiometrics = { enabled ->
                    viewModel.setBiometricsEnabled(enabled)
                },
                onToggleHistoryLock = { enabled ->
                    viewModel.setHistoryLockEnabled(enabled)
                },
                onLockVault = { viewModel.lockVault() },
                onUnlockVault = { viewModel.requestUnlockVault() },
                onOpenPasswordManager = { viewModel.requestOpenPasswordManager() },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        AnimatedVisibility(
            visible = uiState.activeOverlay == BrowserOverlay.PASSWORD_MANAGER,
            enter = slideInVertically(initialOffsetY = { it / 6 }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it / 6 }) + fadeOut()
        ) {
            PasswordManagerOverlay(
                credentials = savedCredentials,
                preferences = passwordManagerPreferences,
                revealedPasswords = revealedPasswords,
                isSecurityConfigured = securityPreferences.isConfigured,
                onToggleEnabled = { enabled -> viewModel.setPasswordManagerEnabled(enabled) },
                onToggleOfferSave = { offer -> viewModel.setOfferSavePasswords(offer) },
                onRevealOrHidePassword = { id -> viewModel.toggleRevealCredentialPassword(id) },
                onCopyUsername = { user -> viewModel.copyCredentialUsername(user) },
                onCopyPassword = { id -> viewModel.requestCopyCredentialPassword(id) },
                onSaveCredential = { site, user, pass, existingId ->
                    viewModel.saveCredentialManually(site, user, pass, existingId)
                },
                onDeleteCredential = { id -> viewModel.deleteCredential(id) },
                onClearAllCredentials = { viewModel.clearAllCredentials() },
                onOpenSecuritySettings = { viewModel.showOverlay(BrowserOverlay.SECURITY_SETTINGS) },
                onDismiss = { viewModel.dismissOverlay() }
            )
        }

        // Multiple Saved Accounts Picker Dialog
        val pickerSuggestion = autofillSuggestion?.takeIf { showAccountPickerDialog }
        if (pickerSuggestion != null) {
            AutofillAccountPickerDialog(
                suggestion = pickerSuggestion,
                onSelectAccount = { account -> viewModel.requestFillCredential(account) },
                onManagePasswords = {
                    viewModel.dismissAccountPicker()
                    viewModel.requestOpenPasswordManager()
                },
                onDismiss = { viewModel.dismissAccountPicker() }
            )
        }

        // Offer Save / Update Website Credentials Prompt
        passwordSavePrompt?.let { savePrompt ->
            SavePasswordPromptCard(
                prompt = savePrompt,
                onSave = { editedUsername -> viewModel.confirmSavePasswordPrompt(editedUsername) },
                onDismiss = { viewModel.dismissSavePasswordPrompt() }
            )
        }

        // Website Microphone Permission Dialog
        pendingSiteMicPrompt?.let { siteMicPrompt ->
            SiteMicrophonePromptDialog(
                prompt = siteMicPrompt,
                onAllowOnce = {
                    viewModel.respondSiteMicrophonePrompt(allow = true, rememberOrigin = false)
                },
                onAlwaysAllow = {
                    viewModel.respondSiteMicrophonePrompt(allow = true, rememberOrigin = true)
                },
                onBlock = {
                    viewModel.respondSiteMicrophonePrompt(allow = false, rememberOrigin = false)
                }
            )
        }

        // Password Unlock Modal Overlay for Protected Bookmarks & Passwords
        passwordPromptState?.let { promptState ->
            PasswordUnlockDialog(
                promptState = promptState,
                onSubmitPassword = { password -> viewModel.submitUnlockPassword(password) },
                onUseBiometrics = { viewModel.triggerBiometricFromPasswordDialog() },
                onDismiss = { viewModel.dismissPasswordPrompt() }
            )
        }

        // Download Location Picker Dialog
        pendingDownloadPrompt?.let { downloadReq ->
            DownloadPromptDialog(
                request = downloadReq,
                downloadPreferences = downloadPreferences,
                storageSnapshot = storageSnapshot,
                onRequestStoragePermission = { viewModel.requestPrimaryStoragePermission() },
                onPickFileLocation = { fileName ->
                    viewModel.confirmDownloadWithFilePicker(fileName)
                },
                onBrowseInAppLocation = { fileName ->
                    viewModel.openInAppSaveLocationPicker(fileName)
                },
                onQuickSaveToDownloads = { fileName ->
                    viewModel.confirmDownloadToSystemDownloads(fileName)
                },
                onSaveToCustomFolder = { fileName ->
                    viewModel.confirmDownloadToCustomFolder(fileName)
                },
                onDismiss = { viewModel.dismissDownloadPrompt() }
            )
        }

        // In-App Internal & SD Card Folder Browser Dialog
        inAppStoragePickerState?.let { pickerState ->
            InAppStorageBrowserDialog(
                pickerState = pickerState,
                storageSnapshot = storageSnapshot,
                onSelectVolume = { volume -> viewModel.selectInAppStorageVolume(volume) },
                onEnterFolder = { folder -> viewModel.enterInAppStorageFolder(folder) },
                onNavigateUp = { viewModel.navigateInAppStorageUp() },
                onCreateSubfolder = { name -> viewModel.createInAppStorageSubfolder(name) },
                onFileNameChange = { name -> viewModel.updateInAppStorageFileName(name) },
                onRequestAllFilesAccess = { viewModel.requestPrimaryStoragePermission() },
                onOpenSystemFolderPicker = {
                    viewModel.dismissInAppStoragePicker()
                    viewModel.requestFolderPicker(pickerState.activeVolumeKind)
                },
                onConfirmSelection = { viewModel.confirmInAppStorageSelection() },
                onDismiss = { viewModel.dismissInAppStoragePicker() }
            )
        }

        // WebView Long-Press Link Context Dialog (share any link, image, email, phone)
        linkContextTarget?.let { target ->
            LinkContextMenuDialog(
                target = target,
                onShareLink = { url ->
                    viewModel.dismissLinkContextMenu()
                    viewModel.shareUrl(url)
                },
                onCopyLink = { url ->
                    viewModel.dismissLinkContextMenu()
                    viewModel.copyUrl(url)
                },
                onOpenInNewTab = { url ->
                    viewModel.dismissLinkContextMenu()
                    viewModel.openUrlInNewTab(url)
                },
                onBookmarkLink = { url ->
                    viewModel.dismissLinkContextMenu()
                    viewModel.addBookmark(BrowserUrlUtils.extractHost(url), url)
                },
                onDownloadLink = { url ->
                    viewModel.downloadLinkFromContextMenu(url)
                },
                onDismiss = { viewModel.dismissLinkContextMenu() }
            )
        }

        // Built-in MDJ File Viewer Dialog (PDF, HTML, Images, Text, Media, + External fallback)
        AnimatedVisibility(
            visible = internalFilePreview != null,
            enter = fadeIn(spring()) + scaleIn(initialScale = 0.97f),
            exit = fadeOut(spring()) + scaleOut(targetScale = 0.97f)
        ) {
            internalFilePreview?.let { preview ->
                InternalFileViewerDialog(
                    preview = preview,
                    onOpenExternally = { viewModel.openCurrentPreviewExternally() },
                    onShareFile = { viewModel.shareCurrentPreviewFile() },
                    onOpenContainingFolder = {
                        viewModel.dismissInternalFilePreview()
                        viewModel.openFolderInExplorer(preview.folderPathOrUri, preview.folderLabel)
                    },
                    onNotifyMessage = { msg -> viewModel.notifyMessage(msg) },
                    onDismiss = { viewModel.dismissInternalFilePreview() }
                )
            }
        }

        // Fullscreen HTML5 Movie / Video Overlay
        fullscreenVideo?.let { session ->
            FullscreenWebVideoOverlay(
                session = session,
                webViewPool = webViewPool,
                onExitFullscreen = { webViewPool.exitFullscreenVideo() }
            )
        }

        // IRRITATOR Full-Screen Immersive Interruption / Permanent Lockout Overlay
        if (irritatorState.isOverlayVisible && irritatorState.activeStage != null) {
            IrritatorOverlay(
                state = irritatorState,
                keepSystemBarsHiddenOnDispose = fullscreenVideo != null,
                onSubmitCode = { code -> viewModel.submitIrritatorCode(code) },
                onRequestCodeByEmail = { stage -> viewModel.requestIrritatorCodeByEmail(stage) },
                onRequestCodeByWhatsApp = { stage -> viewModel.requestIrritatorCodeByWhatsApp(stage) },
                onClearError = { viewModel.clearIrritatorError() }
            )
        }
    }
}

@Composable
private fun FloatingAddressBar(
    activeTab: BrowserTabState,
    addressText: String,
    isFocused: Boolean,
    isBookmarked: Boolean,
    isDesktopView: Boolean,
    adBlockerEnabled: Boolean,
    isSiteWhitelisted: Boolean,
    onAddressChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onToggleDesktopView: () -> Unit,
    onSharePage: () -> Unit,
    onToggleBookmark: () -> Unit,
    onReloadOrStop: () -> Unit,
    onVoiceSearchClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    val animatedProgress by animateFloatAsState(
        targetValue = if (activeTab.isLoading) activeTab.progress.coerceIn(0.05f, 1f) else 0f,
        label = "pageLoadProgress"
    )

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        strong = true,
        elevation = 10.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val (icon, tint, desc) = when {
                        activeTab.isHomePage -> Triple(
                            Icons.Rounded.Search,
                            glass.accent,
                            "Search or enter address"
                        )
                        activeTab.error?.isSslError == true -> Triple(
                            Icons.Rounded.GppBad,
                            glass.danger,
                            "SSL security warning"
                        )
                        activeTab.isSecure -> Triple(
                            Icons.Rounded.Lock,
                            glass.secureBadge,
                            "HTTPS secure connection"
                        )
                        else -> Triple(
                            Icons.Rounded.LockOpen,
                            glass.warningBadge,
                            "Unencrypted connection"
                        )
                    }
                    GlossyFeatureBadge(
                        icon = icon,
                        accentColor = tint,
                        contentDescription = desc,
                        size = 30.dp,
                        iconSize = 16.dp,
                        shape = CircleShape
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 10.dp)
                ) {
                    if (!isFocused && activeTab.isHomePage && addressText.isEmpty()) {
                        Text(
                            text = "Search Google or type URL",
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else if (!isFocused && !activeTab.isHomePage) {
                        Column {
                            Text(
                                text = BrowserUrlUtils.extractHost(activeTab.url),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = glass.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val viewLabel = if (isDesktopView) "Desktop" else "Mobile"
                            Text(
                                text = when {
                                    !adBlockerEnabled -> "$viewLabel • Ad Blocker Off"
                                    isSiteWhitelisted -> "$viewLabel • Ads Allowed"
                                    else -> "$viewLabel • ${activeTab.blockedAdsCount} blocked"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (adBlockerEnabled && !isSiteWhitelisted) {
                                    glass.secureBadge
                                } else {
                                    glass.textSecondary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("address_ad_blocker_status")
                            )
                        }
                    }

                    BasicTextField(
                        value = if (isFocused) addressText else "",
                        onValueChange = onAddressChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = glass.textPrimary
                        ),
                        cursorBrush = SolidColor(glass.accent),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { state -> onFocusChange(state.isFocused) }
                            .testTag("address_bar_input")
                    )
                }

                if (isFocused) {
                    if (addressText.isEmpty()) {
                        GlassIconButton(
                            onClick = onVoiceSearchClick,
                            testTag = "address_voice_search_button"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Google voice input",
                                tint = glass.accent,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    } else {
                        GlassIconButton(
                            onClick = { onAddressChange("") },
                            testTag = "address_clear_button"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear address",
                                tint = glass.textSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    GlassIconButton(
                        onClick = onSubmit,
                        testTag = "address_go_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Navigate",
                            tint = glass.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                } else if (!activeTab.isHomePage) {
                    GlassIconButton(
                        onClick = onToggleDesktopView,
                        testTag = "address_view_mode_toggle"
                    ) {
                        MdjGlossyIcon(
                            imageVector = if (isDesktopView) {
                                Icons.Rounded.DesktopWindows
                            } else {
                                Icons.Rounded.Smartphone
                            },
                            contentDescription = if (isDesktopView) {
                                "Desktop view active, switch to mobile view"
                            } else {
                                "Mobile view active, switch to desktop view"
                            },
                            tint = if (isDesktopView) glass.accent else glass.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    GlassIconButton(
                        onClick = onSharePage,
                        testTag = "address_share_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share link",
                            tint = glass.textSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    GlassIconButton(
                        onClick = onToggleBookmark,
                        testTag = "address_bookmark_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = if (isBookmarked) {
                                Icons.Rounded.Bookmark
                            } else {
                                Icons.Rounded.BookmarkBorder
                            },
                            contentDescription = if (isBookmarked) "Remove bookmark" else "Add bookmark",
                            tint = if (isBookmarked) glass.accent else glass.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    GlassIconButton(
                        onClick = onReloadOrStop,
                        testTag = "address_reload_stop_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = if (activeTab.isLoading) {
                                Icons.Rounded.Close
                            } else {
                                Icons.Rounded.Refresh
                            },
                            contentDescription = if (activeTab.isLoading) "Stop loading" else "Reload page",
                            tint = glass.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (activeTab.isLoading && animatedProgress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(Color.Transparent)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedProgress)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(glass.accent, glass.secondaryAccent)
                                )
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingBottomNavigationBar(
    activeTab: BrowserTabState,
    tabCount: Int,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        strong = true,
        elevation = 14.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(
                onClick = onBack,
                enabled = canGoBack,
                testTag = "nav_back_button"
            ) {
                MdjGlossyIcon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = if (canGoBack) {
                        glass.textPrimary
                    } else {
                        glass.textSecondary.copy(alpha = 0.35f)
                    }
                )
            }

            GlassIconButton(
                onClick = onForward,
                enabled = activeTab.canGoForward,
                testTag = "nav_forward_button"
            ) {
                MdjGlossyIcon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Forward",
                    tint = if (activeTab.canGoForward) {
                        glass.textPrimary
                    } else {
                        glass.textSecondary.copy(alpha = 0.35f)
                    }
                )
            }

            GlassIconButton(
                onClick = onHome,
                testTag = "nav_home_button"
            ) {
                MdjGlossyIcon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = "Homepage",
                    tint = if (activeTab.isHomePage) glass.accent else glass.textPrimary
                )
            }

            GlassIconButton(
                onClick = onOpenTabSwitcher,
                testTag = "nav_tabs_button"
            ) {
                TabCountBadge(count = tabCount)
            }

            GlassIconButton(
                onClick = onOpenMenu,
                testTag = "nav_menu_button"
            ) {
                MdjGlossyIcon(
                    imageVector = Icons.Rounded.MoreHoriz,
                    contentDescription = "Browser menu",
                    tint = glass.textPrimary
                )
            }
        }
    }
}

@Composable
private fun CollapsedBottomToolbarHandle(
    tabCount: Int,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    GlassSurface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(CircleShape)
            .clickable(onClick = onExpand)
            .testTag("bottom_toolbar_expand_handle"),
        shape = CircleShape,
        strong = true,
        elevation = 10.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MdjGlossyIcon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "Show navigation toolbar",
                tint = glass.accent,
                modifier = Modifier.size(20.dp)
            )
            Surface(
                shape = CircleShape,
                color = glass.accent.copy(alpha = 0.16f)
            ) {
                Text(
                    text = "$tabCount",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = glass.accent,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun WebViewTabViewport(
    tab: BrowserTabState,
    isDesktopMode: Boolean,
    webViewPool: BrowserWebViewPool,
    onRetry: () -> Unit,
    onTryAlternate: () -> Unit,
    onBackHome: () -> Unit
) {
    val seekHud by webViewPool.mediaSeekHudEvent.collectAsStateWithLifecycle()
    val activeSeekHud = seekHud?.takeIf { it.tabId == tab.id }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .testTag("webview_tab_viewport")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                FrameLayout(context).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { container ->
                val webView: WebView = webViewPool.getOrCreateWebView(
                    tabId = tab.id,
                    initialUrlToLoad = tab.url,
                    isDesktopMode = isDesktopMode
                )
                val currentChild = container.getChildAt(0)
                if (currentChild !== webView) {
                    container.removeAllViews()
                    (webView.parent as? ViewGroup)?.removeView(webView)
                    container.addView(
                        webView,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            }
        )

        MediaSeekFeedbackOverlay(
            deltaSeconds = activeSeekHud?.deltaSeconds,
            nonce = activeSeekHud?.nonce ?: 0L,
            onTimeout = { webViewPool.clearMediaSeekHudEvent() }
        )

        if (tab.error != null) {
            WebPageErrorOverlay(
                error = tab.error,
                onRetry = onRetry,
                onTryAlternate = onTryAlternate,
                onBackHome = onBackHome
            )
        }
    }
}

@Composable
private fun WebPageErrorOverlay(
    error: WebPageError,
    onRetry: () -> Unit,
    onTryAlternate: () -> Unit,
    onBackHome: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(glass.canvasBackground.copy(alpha = 0.94f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier.widthIn(max = 460.dp),
            shape = RoundedCornerShape(26.dp),
            strong = true
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlossyFeatureBadge(
                    icon = if (error.isSslError) {
                        Icons.Rounded.GppBad
                    } else {
                        Icons.Rounded.WifiOff
                    },
                    accentColor = glass.danger,
                    contentDescription = error.title,
                    size = 64.dp,
                    iconSize = 32.dp,
                    shape = CircleShape
                )
                Text(
                    text = error.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = glass.textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = error.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.textSecondary,
                    textAlign = TextAlign.Center
                )
                if (error.failingUrl.isNotBlank()) {
                    Text(
                        text = BrowserUrlUtils.extractHost(error.failingUrl),
                        style = MaterialTheme.typography.labelMedium,
                        color = glass.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onBackHome,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("error_home_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Home")
                    }
                    Button(
                        onClick = onRetry,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("error_retry_button"),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = glass.accent,
                            contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                        )
                    ) {
                        Text("Retry")
                    }
                }
                if (!error.alternateUrl.isNullOrBlank() && !error.alternateActionLabel.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onTryAlternate,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("error_try_alternate_button"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(error.alternateActionLabel, color = glass.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadTransfersBanner(
    transfers: List<DownloadTransferState>,
    onOpenDownloadManager: () -> Unit,
    onOpenTransfer: (DownloadTransferState) -> Unit,
    onOpenTransferFolder: (DownloadTransferState) -> Unit,
    onPauseTransfer: (String) -> Unit,
    onResumeTransfer: (String) -> Unit,
    onCancelTransfer: (String) -> Unit,
    onRetryTransfer: (String) -> Unit,
    onSaveAsTransfer: (String) -> Unit,
    onDismissTransfer: (String) -> Unit,
    onClearFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    val latest = transfers.firstOrNull() ?: return
    val hasFinished = transfers.any { !it.status.isInQueue }

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("download_progress_banner"),
        shape = RoundedCornerShape(22.dp),
        strong = true,
        elevation = 14.dp,
        borderColor = when (latest.status) {
            DownloadTransferStatus.FAILED -> glass.danger.copy(alpha = 0.7f)
            DownloadTransferStatus.CANCELED -> glass.textSecondary.copy(alpha = 0.45f)
            DownloadTransferStatus.PAUSED,
            DownloadTransferStatus.WAITING_FOR_CONNECTION,
            DownloadTransferStatus.RETRYING -> glass.warningBadge.copy(alpha = 0.7f)
            DownloadTransferStatus.COMPLETED -> glass.secureBadge.copy(alpha = 0.7f)
            DownloadTransferStatus.IN_PROGRESS -> glass.accent.copy(alpha = 0.65f)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val statusColor = when (latest.status) {
                    DownloadTransferStatus.FAILED -> glass.danger
                    DownloadTransferStatus.CANCELED -> glass.textSecondary
                    DownloadTransferStatus.PAUSED,
                    DownloadTransferStatus.WAITING_FOR_CONNECTION,
                    DownloadTransferStatus.RETRYING -> glass.warningBadge
                    DownloadTransferStatus.COMPLETED -> glass.secureBadge
                    DownloadTransferStatus.IN_PROGRESS -> glass.accent
                }
                GlossyFeatureBadge(
                    icon = when (latest.status) {
                        DownloadTransferStatus.FAILED,
                        DownloadTransferStatus.CANCELED -> Icons.Rounded.ErrorOutline
                        DownloadTransferStatus.WAITING_FOR_CONNECTION -> Icons.Rounded.WifiOff
                        DownloadTransferStatus.RETRYING -> Icons.Rounded.Refresh
                        else -> Icons.Rounded.Download
                    },
                    accentColor = statusColor,
                    contentDescription = null,
                    size = 36.dp,
                    iconSize = 18.dp,
                    shape = RoundedCornerShape(11.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (transfers.size > 1) {
                            "${latest.fileName} (+${transfers.size - 1} more)"
                        } else {
                            latest.fileName
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = glass.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (latest.status) {
                            DownloadTransferStatus.IN_PROGRESS -> {
                                val pct = latest.progressFraction?.let { " • ${(it * 100).toInt()}%" }.orEmpty()
                                val speed = if (latest.speedBytesPerSec > 0L) {
                                    " • ${formatByteCount(latest.speedBytesPerSec)}/s"
                                } else {
                                    ""
                                }
                                "Downloading to ${latest.destinationLabel}$pct (${formatByteCount(latest.downloadedBytes)})$speed"
                            }
                            DownloadTransferStatus.PAUSED -> {
                                val pct = latest.progressFraction?.let { " • ${(it * 100).toInt()}%" }.orEmpty()
                                "Paused • ${latest.destinationLabel}$pct (${formatByteCount(latest.downloadedBytes)})"
                            }
                            DownloadTransferStatus.WAITING_FOR_CONNECTION -> {
                                val pct = latest.progressFraction?.let { " • ${(it * 100).toInt()}%" }.orEmpty()
                                "Waiting for connection • ${latest.destinationLabel}$pct (${formatByteCount(latest.downloadedBytes)})"
                            }
                            DownloadTransferStatus.RETRYING -> {
                                val pct = latest.progressFraction?.let { " • ${(it * 100).toInt()}%" }.orEmpty()
                                "Retrying (${latest.retryAttempt}/${latest.maxRetryAttempts}) • ${latest.destinationLabel}$pct"
                            }
                            DownloadTransferStatus.CANCELED ->
                                latest.errorMessage ?: "Download canceled"
                            DownloadTransferStatus.COMPLETED ->
                                "Completed • ${latest.destinationLabel} • ${formatByteCount(latest.downloadedBytes)}"
                            DownloadTransferStatus.FAILED ->
                                latest.errorMessage ?: "Failed"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when (latest.status) {
                            DownloadTransferStatus.FAILED -> glass.danger
                            DownloadTransferStatus.PAUSED,
                            DownloadTransferStatus.WAITING_FOR_CONNECTION,
                            DownloadTransferStatus.RETRYING -> glass.warningBadge
                            else -> glass.textSecondary
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (transfers.size > 1 && hasFinished) {
                    TextButton(
                        onClick = onClearFinished,
                        modifier = Modifier.testTag("download_banner_clear_all")
                    ) {
                        Text("Clear", color = glass.textSecondary)
                    }
                }
                GlassIconButton(
                    onClick = { onDismissTransfer(latest.id) },
                    testTag = "download_banner_dismiss"
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss download status",
                        tint = glass.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            when (latest.status) {
                DownloadTransferStatus.IN_PROGRESS,
                DownloadTransferStatus.WAITING_FOR_CONNECTION,
                DownloadTransferStatus.RETRYING -> {
                    val progressColor = if (latest.status == DownloadTransferStatus.IN_PROGRESS) {
                        glass.accent
                    } else {
                        glass.warningBadge
                    }
                    val fraction = latest.progressFraction
                    if (fraction != null && latest.status == DownloadTransferStatus.IN_PROGRESS) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = progressColor,
                            trackColor = glass.glassBorder.copy(alpha = 0.4f)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = progressColor,
                            trackColor = glass.glassBorder.copy(alpha = 0.4f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onOpenDownloadManager,
                            modifier = Modifier.testTag("download_banner_manager")
                        ) {
                            Text("Manager", color = glass.textSecondary)
                        }
                        TextButton(
                            onClick = { onPauseTransfer(latest.id) },
                            modifier = Modifier.testTag("download_banner_pause")
                        ) {
                            Text("Pause", color = glass.textPrimary)
                        }
                        TextButton(
                            onClick = { onCancelTransfer(latest.id) },
                            modifier = Modifier.testTag("download_banner_cancel")
                        ) {
                            Text("Cancel", color = glass.danger)
                        }
                    }
                }
                DownloadTransferStatus.PAUSED -> {
                    val fraction = latest.progressFraction
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = glass.warningBadge,
                            trackColor = glass.glassBorder.copy(alpha = 0.4f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onOpenDownloadManager,
                            modifier = Modifier.testTag("download_banner_manager")
                        ) {
                            Text("Manager", color = glass.textSecondary)
                        }
                        TextButton(
                            onClick = { onCancelTransfer(latest.id) },
                            modifier = Modifier.testTag("download_banner_cancel")
                        ) {
                            Text("Cancel", color = glass.danger)
                        }
                        TextButton(
                            onClick = { onResumeTransfer(latest.id) },
                            modifier = Modifier.testTag("download_banner_resume")
                        ) {
                            Text("Resume", color = glass.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                DownloadTransferStatus.COMPLETED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onOpenTransferFolder(latest) },
                            modifier = Modifier.testTag("download_banner_open_folder")
                        ) {
                            Text("Open Folder", color = glass.textPrimary)
                        }
                        TextButton(
                            onClick = { onOpenTransfer(latest) },
                            modifier = Modifier.testTag("download_banner_open")
                        ) {
                            Text("Open File", color = glass.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                DownloadTransferStatus.CANCELED,
                DownloadTransferStatus.FAILED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { onSaveAsTransfer(latest.id) },
                            modifier = Modifier.testTag("download_banner_save_as")
                        ) {
                            Text("Save As", color = glass.textPrimary)
                        }
                        TextButton(
                            onClick = { onRetryTransfer(latest.id) },
                            modifier = Modifier.testTag("download_banner_retry")
                        ) {
                            Text("Retry", color = glass.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

private fun formatByteCount(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(java.util.Locale.US, "%.1f MB", mb)
}

@Composable
private fun FullscreenWebVideoOverlay(
    session: FullscreenVideoSession,
    webViewPool: BrowserWebViewPool,
    onExitFullscreen: () -> Unit
) {
    var forceLandscape by remember(session.customView) { mutableStateOf(false) }
    val seekHud by webViewPool.mediaSeekHudEvent.collectAsStateWithLifecycle()
    val activeSeekHud = seekHud?.takeIf { it.tabId == session.tabId }

    ImmersiveVideoSystemUiEffect(
        enabled = true,
        forceLandscape = forceLandscape
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("webview_fullscreen_video_container")
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                object : FrameLayout(ctx) {
                    private val doubleTapDetector = GestureDetector(
                        ctx,
                        object : GestureDetector.SimpleOnGestureListener() {
                            override fun onDoubleTap(e: MotionEvent): Boolean {
                                webViewPool.handleViewportDoubleTap(
                                    tabId = session.tabId,
                                    tapX = e.x,
                                    viewWidth = width.toFloat()
                                )
                                return false
                            }
                        }
                    )

                    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                        doubleTapDetector.onTouchEvent(ev)
                        return super.dispatchTouchEvent(ev)
                    }
                }.apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { container ->
                val customView = session.customView
                if (container.getChildAt(0) !== customView) {
                    container.removeAllViews()
                    (customView.parent as? ViewGroup)?.removeView(customView)
                    container.addView(
                        customView,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    )
                }
            }
        )

        MediaSeekFeedbackOverlay(
            deltaSeconds = activeSeekHud?.deltaSeconds,
            nonce = activeSeekHud?.nonce ?: 0L,
            onTimeout = { webViewPool.clearMediaSeekHudEvent() }
        )

        Surface(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .displayCutoutPadding()
                .padding(12.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color.Black.copy(alpha = 0.58f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                androidx.compose.material3.IconButton(
                    onClick = { forceLandscape = !forceLandscape },
                    modifier = Modifier.testTag("fullscreen_video_rotate_button")
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.ScreenRotation,
                        contentDescription = if (forceLandscape) "Restore rotation" else "Rotate to landscape",
                        tint = Color.White
                    )
                }
                androidx.compose.material3.IconButton(
                    onClick = onExitFullscreen,
                    modifier = Modifier.testTag("fullscreen_video_exit_button")
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.FullscreenExit,
                        contentDescription = "Exit full screen",
                        tint = Color.White
                    )
                }
            }
        }
    }
}

@Composable
internal fun ImmersiveVideoSystemUiEffect(
    enabled: Boolean,
    forceLandscape: Boolean
) {
    val context = LocalContext.current
    val view = LocalView.current

    DisposableEffect(enabled, forceLandscape) {
        val activity = context.findHostActivity()
        val window = activity?.window
        val previousOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

        if (enabled && window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity.requestedOrientation = if (forceLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_FULL_USER
            }
        }

        onDispose {
            if (enabled && window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                activity.requestedOrientation = previousOrientation
            }
        }
    }
}

internal tailrec fun Context.findHostActivity(): Activity? {
    return when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findHostActivity()
        else -> null
    }
}

