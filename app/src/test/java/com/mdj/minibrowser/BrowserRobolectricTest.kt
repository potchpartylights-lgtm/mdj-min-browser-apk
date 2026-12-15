package com.mdj.minibrowser

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.unit.dp
import android.content.res.Configuration
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mdj.minibrowser.data.local.BookmarkEntity
import com.mdj.minibrowser.data.local.BookmarkFolderEntity
import com.mdj.minibrowser.data.local.BrowserDatabase
import com.mdj.minibrowser.data.preferences.AdBlockerPreferences
import com.mdj.minibrowser.data.preferences.BrowserPreferences
import com.mdj.minibrowser.data.preferences.DownloadPreferences
import com.mdj.minibrowser.data.preferences.MicrophonePreferences
import com.mdj.minibrowser.data.preferences.PasswordManagerPreferences
import com.mdj.minibrowser.data.preferences.SecurityPreferencesData
import com.mdj.minibrowser.data.repository.BrowserRepository
import com.mdj.minibrowser.domain.BiometricCapabilityStatus
import com.mdj.minibrowser.domain.BrowserOverlay
import com.mdj.minibrowser.domain.BrowserTabState
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.BrowsingViewMode
import com.mdj.minibrowser.domain.DefaultBrowserCapability
import com.mdj.minibrowser.domain.DefaultBrowserHelper
import com.mdj.minibrowser.domain.DefaultBrowserStatus
import com.mdj.minibrowser.domain.DownloadMode
import com.mdj.minibrowser.domain.DownloadTransferStatus
import com.mdj.minibrowser.domain.ExplorerEntry
import com.mdj.minibrowser.domain.FileExplorerSection
import com.mdj.minibrowser.domain.FileExplorerSortOrder
import com.mdj.minibrowser.domain.FileExplorerUiState
import com.mdj.minibrowser.domain.InternalFileViewerKind
import com.mdj.minibrowser.domain.LinkContextMenuTarget
import com.mdj.minibrowser.domain.SavedCredentialSummary
import com.mdj.minibrowser.domain.ShortcutActionType
import com.mdj.minibrowser.domain.ThemeMode
import com.mdj.minibrowser.domain.WebsiteShortcut
import com.mdj.minibrowser.domain.WebPageError
import com.mdj.minibrowser.security.CredentialVaultCrypto
import com.mdj.minibrowser.security.PasswordHasher
import com.mdj.minibrowser.ui.BrowserCommand
import com.mdj.minibrowser.ui.BrowserViewModel
import com.mdj.minibrowser.ui.DownloadRequest
import com.mdj.minibrowser.ui.SecurityFeedbackState
import com.mdj.minibrowser.ui.screens.BookmarksOverlay
import com.mdj.minibrowser.ui.screens.BrowserHomeScreen
import com.mdj.minibrowser.ui.screens.BrowserMenuOverlay
import com.mdj.minibrowser.ui.screens.BrowserScreen
import com.mdj.minibrowser.ui.screens.FileExplorerOverlay
import com.mdj.minibrowser.ui.screens.MediaSeekFeedbackOverlay
import com.mdj.minibrowser.ui.screens.PasswordManagerOverlay
import com.mdj.minibrowser.ui.screens.SecuritySettingsOverlay
import com.mdj.minibrowser.ui.screens.ShortcutSettingsOverlay
import com.mdj.minibrowser.ui.screens.StoragePermissionsOverlay
import com.mdj.minibrowser.ui.theme.MdjMiniBrowserTheme
import com.mdj.minibrowser.webview.AdBlockerEngine
import com.mdj.minibrowser.webview.BrowserDownloadHelper
import com.mdj.minibrowser.webview.BrowserShareHelper
import com.mdj.minibrowser.webview.BrowserUserAgentPolicy
import com.mdj.minibrowser.webview.BrowserWebViewPool
import com.mdj.minibrowser.webview.GrantedStorageFolder
import com.mdj.minibrowser.webview.IncomingLinkResult
import com.mdj.minibrowser.webview.MdjFileExplorerHelper
import com.mdj.minibrowser.webview.PasswordManagerEngine
import com.mdj.minibrowser.webview.StoragePermissionsSnapshot
import com.mdj.minibrowser.webview.StorageVolumeInfo
import com.mdj.minibrowser.webview.StorageVolumeKind
import com.mdj.minibrowser.webview.WebViewCallbacks
import com.mdj.minibrowser.widget.MdjBrowserWidgetProvider
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.mdj.minibrowser.download.BlobDownloadStagingStore
import com.mdj.minibrowser.download.DownloadFailureClassification
import com.mdj.minibrowser.download.DownloadRecoveryPolicy
import com.mdj.minibrowser.download.MdjDownloadCoordinator
import com.mdj.minibrowser.webview.BlobBridgeScript
import com.mdj.minibrowser.webview.SecureBlobBridgeInterface
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import com.sun.net.httpserver.HttpServer
import android.os.Looper
import android.util.Base64
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.text.Charsets

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class BrowserRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var database: BrowserDatabase
    private lateinit var preferences: BrowserPreferences
    private lateinit var repository: BrowserRepository
    private val viewModelStores = mutableListOf<ViewModelStore>()

    private fun createViewModel(): BrowserViewModel {
        val store = ViewModelStore()
        viewModelStores += store
        val vm = BrowserViewModel(repository)
        store.put("browser_vm", vm)
        return vm
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        preferences = BrowserPreferences(context)
        runBlocking {
            preferences.setThemeMode(ThemeMode.DARK)
            preferences.setBrowsingViewMode(BrowsingViewMode.AUTOMATIC)
            preferences.setCustomDownloadFolder(null, null)
            preferences.setDownloadMode(DownloadMode.ASK_FILE_PICKER)
            preferences.clearPasswordHash()
            preferences.setBiometricsEnabled(false)
            preferences.setHistoryLockEnabled(true)
            preferences.setAdBlockerEnabled(true)
            preferences.clearAdBlockerWhitelist()
            preferences.resetAdBlockerStats()
            preferences.setShortcutsInitialized(false)
            preferences.setPasswordManagerEnabled(true)
            preferences.setOfferSavePasswords(true)
            database.quickShortcutDao().clearAll()
            database.savedCredentialDao().clearAll()
        }
        repository = BrowserRepository(database, preferences)
        MdjDownloadCoordinator.resetInstanceForTesting()
    }

    @After
    fun tearDown() {
        MdjDownloadCoordinator.resetInstanceForTesting()
        viewModelStores.forEach { it.clear() }
        viewModelStores.clear()
        runBlocking {
            // Allow any active Room transaction executor tasks to drain before closing DB
            kotlinx.coroutines.delay(50)
        }
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `verify app identity and package name`() {
        assertEquals("com.mdj.minibrowser", context.packageName)
        assertEquals("MDJ Mini Browser", context.getString(R.string.app_name))
        assertTrue(BuildConfig.VERSION_CODE >= 2)
        assertTrue(BuildConfig.VERSION_NAME.isNotBlank())
    }

    @Test
    fun `tabs, navigation, bookmarks, history, errors, and restart persistence work end to end`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        val initialState = withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }

        assertEquals(1, initialState.tabs.size)
        assertTrue(initialState.activeTab.isHomePage)

        viewModel.submitAddressInput("github.com")
        val afterNav = withTimeout(5_000) {
            viewModel.uiState.first { !it.activeTab.isHomePage }
        }
        val firstTab = afterNav.activeTab
        assertEquals("https://github.com", firstTab.url)

        viewModel.onWebPageFinished(
            tabId = firstTab.id,
            url = "https://github.com/",
            title = "GitHub",
            canGoBack = false,
            canGoForward = false
        )

        val historyList = withTimeout(5_000) {
            repository.history.first { it.isNotEmpty() }
        }
        assertEquals(1, historyList.size)
        assertEquals("GitHub", historyList.first().title)

        viewModel.toggleCurrentBookmark()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isCurrentUrlBookmarked }
        }
        assertEquals(1, repository.bookmarks.first().size)

        viewModel.createNewTab()
        val twoTabsState = withTimeout(5_000) {
            viewModel.uiState.first { it.tabs.size == 2 }
        }
        val secondTabId = twoTabsState.activeTabId
        viewModel.switchTab(firstTab.id)
        assertEquals(firstTab.id, viewModel.uiState.value.activeTabId)

        viewModel.goHome()
        assertTrue(viewModel.uiState.value.activeTab.isHomePage)
        assertTrue(viewModel.uiState.value.activeTab.canGoForward)

        viewModel.goForward()
        assertFalse(viewModel.uiState.value.activeTab.isHomePage)
        assertEquals(2, viewModel.uiState.value.tabs.size)

        viewModel.onWebPageError(
            firstTab.id,
            WebPageError(
                title = "SSL Certificate Blocked",
                description = "Blocked",
                failingUrl = "https://expired.badssl.com",
                isSslError = true
            )
        )
        assertNotNull(viewModel.uiState.value.activeTab.error)
        assertTrue(viewModel.uiState.value.activeTab.error!!.isSslError)

        viewModel.showOverlay(BrowserOverlay.BOOKMARKS)
        assertTrue(viewModel.goBack())
        assertEquals(BrowserOverlay.NONE, viewModel.uiState.value.activeOverlay)

        viewModel.closeTab(secondTabId)
        assertEquals(1, viewModel.uiState.value.tabs.size)

        viewModel.setThemeMode(ThemeMode.LIGHT)
        val persistedTheme = withTimeout(5_000) {
            repository.themeMode.first { it == ThemeMode.LIGHT }
        }
        assertEquals(ThemeMode.LIGHT, persistedTheme)

        withTimeout(5_000) {
            while (database.tabSessionDao().getAllSync().isEmpty()) {
                kotlinx.coroutines.delay(25)
            }
        }
        val restartedViewModel = createViewModel()
        val restartedState = withTimeout(5_000) {
            restartedViewModel.uiState.first { it.isInitialized }
        }
        assertEquals(1, restartedState.tabs.size)
        assertEquals("https://github.com/", restartedState.activeTab.url)
        assertEquals(BrowserUrlUtils.HOME_URL, BrowserUrlUtils.resolveInput(""))
    }

    @Test
    fun `share links and download file picker setup work across commands and preferences`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }

        // Default download mode prompts with file picker option
        assertEquals(DownloadMode.ASK_FILE_PICKER, viewModel.downloadPreferences.value.mode)

        val request = DownloadRequest(
            url = "https://example.com/report.pdf",
            userAgent = "TestAgent",
            contentDisposition = "attachment; filename=\"report.pdf\"",
            mimeType = "application/pdf",
            fileName = "report.pdf"
        )
        viewModel.onDownloadRequested(request)
        assertNotNull(viewModel.pendingDownloadPrompt.value)

        // Picking Save-As File Picker emits LaunchCreateDocumentDownload with edited filename
        val nextPickerCmd = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.LaunchCreateDocumentDownload }
        }
        viewModel.confirmDownloadWithFilePicker("custom_report.pdf")
        val cmd = withTimeout(5_000) { nextPickerCmd.await() } as BrowserCommand.LaunchCreateDocumentDownload
        assertEquals("custom_report.pdf", cmd.request.fileName)
        assertNull(viewModel.pendingDownloadPrompt.value)

        // Custom folder persistence
        viewModel.setCustomDownloadFolder("content://tree/primary%3ADocuments", "Documents")
        val updatedPrefs = withTimeout(5_000) {
            repository.downloadPreferences.first { it.mode == DownloadMode.CUSTOM_FOLDER }
        }
        assertEquals("Documents", updatedPrefs.customFolderLabel)

        // Share commands emit cleanly for web, mailto, and tel links
        val nextShareCmd = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.ShareUrl }
        }
        viewModel.shareUrl("mailto:hello@example.com", "Contact")
        val shareCmd = withTimeout(5_000) { nextShareCmd.await() } as BrowserCommand.ShareUrl
        assertEquals("mailto:hello@example.com", shareCmd.url)

        // Clipboard helper copies link
        assertTrue(BrowserShareHelper.copyLink(context, "https://example.com"))
    }

    @Test
    fun `compose browser screen renders homepage, tab switcher, menu download options, and dialogs`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }

        val dummyPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = dummyPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("MDJ Mini").assertIsDisplayed()
        composeTestRule.onNodeWithTag("shortcut_google").assertIsDisplayed()

        // Bottom toolbar starts collapsed by default until scrolled or expanded
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_menu_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").performClick()
        composeTestRule.waitForIdle()

        // Menu shows Share & Download Location controls
        composeTestRule.onNodeWithTag("nav_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("menu_share_page").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_mode_ask").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_mode_folder").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("menu_close").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        // Download prompt renders file picker CTA
        viewModel.onDownloadRequested(
            DownloadRequest(
                url = "https://example.com/file.zip",
                userAgent = "",
                contentDisposition = "",
                mimeType = "application/zip",
                fileName = "file.zip"
            )
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("download_choose_picker_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_cancel_button").performClick()
        composeTestRule.waitForIdle()

        // Long-press link menu renders Share Link to Apps
        viewModel.onLinkLongPressed(LinkContextMenuTarget("https://example.com/article"))
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("context_share_link_button").performScrollTo().assertIsDisplayed()
        viewModel.dismissLinkContextMenu()
        composeTestRule.waitForIdle()

        // Security Settings flow & protected bookmark masking
        composeTestRule.onNodeWithTag("nav_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("menu_security_settings").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("security_new_password_input").performScrollTo().performTextInput("9876")
        composeTestRule.onNodeWithTag("security_confirm_password_input").performScrollTo().performTextInput("9876")
        composeTestRule.onNodeWithTag("security_save_password_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        withTimeout(5_000) {
            viewModel.securityPreferences.first { it.hasPassword }
        }

        composeTestRule.onNodeWithTag("dismiss_security_settings").performClick()
        composeTestRule.waitForIdle()

        viewModel.addBookmark("Private Bank", "https://bank.example.com")
        val savedBookmark = withTimeout(5_000) {
            viewModel.bookmarks.first { it.isNotEmpty() }
        }.first()
        viewModel.toggleBookmarkProtection(savedBookmark)
        withTimeout(5_000) {
            viewModel.bookmarks.first { list -> list.any { it.isProtected } }
        }
        composeTestRule.waitForIdle()

        // Homepage masks protected bookmark behind locked indicator
        composeTestRule.onNodeWithTag("home_locked_bookmarks_card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_locked_bookmarks_card").performClick()
        composeTestRule.waitForIdle()

        // Bookmarks overlay masks protected bookmark title/URL and prompts password on tap
        composeTestRule.onNodeWithText("Protected Bookmark").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bookmark_item_${savedBookmark.id}").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("unlock_password_input").performTextInput("9876")
        composeTestRule.onNodeWithTag("unlock_password_submit").performClick()
        composeTestRule.waitForIdle()

        withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.url == "https://bank.example.com" }
            while (database.tabSessionDao().getAllSync().none { it.url == "https://bank.example.com" }) {
                kotlinx.coroutines.delay(25)
            }
        }
    }

    @Test
    fun `password hasher, biometric setup, and protected bookmark gating work reliably`() = runBlocking<Unit> {
        val (salt, hash) = PasswordHasher.hashPassword("secret123")
        assertTrue(PasswordHasher.verifyPassword("secret123", salt, hash))
        assertFalse(PasswordHasher.verifyPassword("wrong", salt, hash))

        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }

        // Protecting a bookmark before configuring security redirects to Security Settings
        viewModel.addBookmark("Private Vault", "https://vault.example.com")
        val bookmark = withTimeout(5_000) {
            viewModel.bookmarks.first { it.isNotEmpty() }
        }.first()
        viewModel.toggleBookmarkProtection(bookmark)
        assertEquals(BrowserOverlay.SECURITY_SETTINGS, viewModel.uiState.value.activeOverlay)

        // Password validation and setup
        viewModel.saveOrUpdatePassword("", "12", "12")
        assertNotNull(viewModel.securityFeedback.value.errorMessage)

        viewModel.saveOrUpdatePassword("", "1234", "1234")
        withTimeout(5_000) {
            viewModel.securityPreferences.first { it.hasPassword }
        }

        // Protect bookmark now succeeds
        viewModel.toggleBookmarkProtection(bookmark)
        val protectedBookmark = withTimeout(5_000) {
            viewModel.bookmarks.first { list -> list.first().isProtected }
        }.first()
        assertTrue(viewModel.isBookmarkLocked(protectedBookmark))

        // Wrong password keeps vault locked; right password unlocks & opens bookmark
        viewModel.requestOpenBookmark(protectedBookmark)
        assertNotNull(viewModel.passwordPromptState.value)

        viewModel.submitUnlockPassword("0000")
        val wrongPrompt = withTimeout(5_000) {
            viewModel.passwordPromptState.first { it?.errorMessage != null }
        }
        assertFalse(viewModel.isVaultUnlocked.value)
        assertNotNull(wrongPrompt?.errorMessage)

        viewModel.submitUnlockPassword("1234")
        withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.url == "https://vault.example.com" }
        }
        assertTrue(viewModel.isVaultUnlocked.value)

        // Lock vault and verify biometric prompt flow
        viewModel.lockVault()
        assertFalse(viewModel.isVaultUnlocked.value)
        assertTrue(viewModel.isBookmarkLocked(protectedBookmark))

        viewModel.refreshBiometricCapability(BiometricCapabilityStatus.AVAILABLE)
        val verifyBioCmd = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.VerifyBiometricsToEnable }
        }
        viewModel.setBiometricsEnabled(true)
        withTimeout(5_000) { verifyBioCmd.await() }
        viewModel.onBiometricsVerifiedToEnable()
        withTimeout(5_000) {
            viewModel.securityPreferences.first { it.biometricsEnabled }
        }

        val authBioCmd = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.RequestBiometricAuth }
        }
        viewModel.requestOpenBookmark(protectedBookmark)
        withTimeout(5_000) { authBioCmd.await() }

        // Fallback to password works cleanly
        viewModel.onBiometricFallbackToPassword()
        assertNotNull(viewModel.passwordPromptState.value)
        assertTrue(viewModel.passwordPromptState.value!!.allowBiometrics)

        // Biometric success unlocks vault
        viewModel.onBiometricAuthSuccess()
        assertTrue(viewModel.isVaultUnlocked.value)
        assertNull(viewModel.passwordPromptState.value)

        // Changing and removing password requires current password
        viewModel.saveOrUpdatePassword("wrong", "5678", "5678")
        val wrongUpdateFeedback = withTimeout(5_000) {
            viewModel.securityFeedback.first { it.errorMessage != null }
        }
        assertNotNull(wrongUpdateFeedback.errorMessage)
        viewModel.saveOrUpdatePassword("1234", "5678", "5678")
        withTimeout(5_000) {
            while (!repository.verifyPassword("5678")) {
                kotlinx.coroutines.delay(25)
            }
        }
        viewModel.removePassword("5678")
        withTimeout(5_000) {
            viewModel.securityPreferences.first { !it.hasPassword }
        }
    }

    @Test
    fun `browsing history is locked behind password or biometrics when security is configured`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }

        // Record a history entry first
        val tabId = viewModel.uiState.value.activeTabId
        viewModel.submitAddressInput("wikipedia.org")
        viewModel.onWebPageFinished(
            tabId = tabId,
            url = "https://en.m.wikipedia.org",
            title = "Wikipedia",
            canGoBack = false,
            canGoForward = false
        )
        withTimeout(5_000) {
            viewModel.history.first { it.isNotEmpty() }
        }

        // Before security is configured, history opens normally
        assertFalse(viewModel.isHistoryLocked())
        viewModel.requestOpenHistory()
        assertEquals(BrowserOverlay.HISTORY, viewModel.uiState.value.activeOverlay)
        viewModel.dismissOverlay()

        // Configure password -> history automatically becomes locked
        viewModel.saveOrUpdatePassword("", "4321", "4321")
        withTimeout(5_000) {
            viewModel.securityPreferences.first { it.hasPassword }
        }
        assertTrue(viewModel.isHistoryLocked())

        // Opening history while locked triggers password prompt instead of revealing HistoryOverlay
        viewModel.requestOpenHistory()
        assertEquals(BrowserOverlay.NONE, viewModel.uiState.value.activeOverlay)
        assertNotNull(viewModel.passwordPromptState.value)

        // Wrong password keeps history locked
        viewModel.submitUnlockPassword("0000")
        withTimeout(5_000) {
            viewModel.passwordPromptState.first { it?.errorMessage != null }
        }
        assertTrue(viewModel.isHistoryLocked())
        assertEquals(BrowserOverlay.NONE, viewModel.uiState.value.activeOverlay)

        // Correct password unlocks vault and opens HistoryOverlay
        viewModel.submitUnlockPassword("4321")
        withTimeout(5_000) {
            viewModel.uiState.first { it.activeOverlay == BrowserOverlay.HISTORY }
        }
        assertFalse(viewModel.isHistoryLocked())

        // Locking vault while HistoryOverlay is open immediately locks History
        viewModel.lockVault()
        assertTrue(viewModel.isHistoryLocked())

        // Enabling biometrics triggers biometric prompt when opening locked history
        viewModel.dismissOverlay()
        viewModel.refreshBiometricCapability(BiometricCapabilityStatus.AVAILABLE)
        val verifyBioCmd = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.VerifyBiometricsToEnable }
        }
        viewModel.setBiometricsEnabled(true)
        withTimeout(5_000) { verifyBioCmd.await() }
        viewModel.onBiometricsVerifiedToEnable()
        withTimeout(5_000) {
            viewModel.securityPreferences.first { it.biometricsEnabled }
        }

        val authBioCmd = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.RequestBiometricAuth }
        }
        viewModel.requestOpenHistory()
        withTimeout(5_000) { authBioCmd.await() }

        viewModel.onBiometricAuthSuccess()
        assertEquals(BrowserOverlay.HISTORY, viewModel.uiState.value.activeOverlay)
        assertFalse(viewModel.isHistoryLocked())

        // Toggling history lock off in settings leaves history unlocked even after lockVault()
        viewModel.setHistoryLockEnabled(false)
        withTimeout(5_000) {
            viewModel.securityPreferences.first { !it.historyLockEnabled }
        }
        viewModel.lockVault()
        assertFalse(viewModel.isHistoryLocked())
    }

    @Test
    fun `compose history overlay masks locked history and unlocks with password`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }

        repository.recordHistory("Secret Search", "https://example.com/private")
        withTimeout(5_000) {
            viewModel.history.first { it.isNotEmpty() }
        }

        viewModel.saveOrUpdatePassword("", "2468", "2468")
        withTimeout(5_000) {
            viewModel.securityPreferences.first { it.hasPassword }
        }

        val dummyPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = dummyPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Expand bottom toolbar handle first, then verify Menu displays Locked badge for History
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("menu_history").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Locked").assertIsDisplayed()

        // Tapping History in menu opens PasswordUnlockDialog
        composeTestRule.onNodeWithTag("menu_history").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("unlock_password_input").performTextInput("2468")
        composeTestRule.onNodeWithTag("unlock_password_submit").performClick()
        withTimeout(5_000) {
            viewModel.uiState.first { it.activeOverlay == BrowserOverlay.HISTORY }
        }
        composeTestRule.waitForIdle()

        // History items are now visible and Lock button appears
        composeTestRule.onNodeWithText("Secret Search").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_lock_button").assertIsDisplayed()

        // Tapping Lock re-locks HistoryOverlay in place
        composeTestRule.onNodeWithTag("history_lock_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("history_locked_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("history_unlock_button").assertIsDisplayed()
    }

    @Test
    fun `built in ad blocker blocks ads and trackers while respecting whitelist and toggle`() = runBlocking<Unit> {
        // Engine rule verification
        assertTrue(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://pagead2.googlesyndication.com/pagead/js/adsbygoogle.js",
                pageUrl = "https://news.example.com/article",
                isMainFrame = false,
                enabled = true,
                whitelistedHosts = emptySet()
            )
        )
        assertTrue(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://doubleclick.net/pixel.gif",
                pageUrl = "https://news.example.com",
                isMainFrame = false,
                enabled = true,
                whitelistedHosts = emptySet()
            )
        )
        assertTrue(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://ads.example.org/banner.js",
                pageUrl = "https://blog.example.org",
                isMainFrame = false,
                enabled = true,
                whitelistedHosts = emptySet()
            )
        )
        assertTrue(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://cdn.example.net/adsense/loader.js",
                pageUrl = "https://example.net",
                isMainFrame = false,
                enabled = true,
                whitelistedHosts = emptySet()
            )
        )
        assertTrue(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://popads.net/go/123",
                pageUrl = "https://example.net",
                isMainFrame = true,
                enabled = true,
                whitelistedHosts = emptySet()
            )
        )
        assertFalse(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://github.com/explore",
                pageUrl = "https://github.com",
                isMainFrame = true,
                enabled = true,
                whitelistedHosts = emptySet()
            )
        )
        assertFalse(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://en.m.wikipedia.org/static/images/logo.png",
                pageUrl = "https://en.m.wikipedia.org",
                isMainFrame = false,
                enabled = true,
                whitelistedHosts = emptySet()
            )
        )
        assertFalse(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://doubleclick.net/pixel.gif",
                pageUrl = "https://www.news.example.com/story",
                isMainFrame = false,
                enabled = true,
                whitelistedHosts = setOf("news.example.com")
            )
        )
        assertFalse(
            AdBlockerEngine.shouldBlockRequest(
                requestUrl = "https://doubleclick.net/pixel.gif",
                pageUrl = "https://news.example.com",
                isMainFrame = false,
                enabled = false,
                whitelistedHosts = emptySet()
            )
        )

        // ViewModel counters, per-site toggle, and stats reset
        val viewModel = createViewModel()
        val initState = withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
        val tabId = initState.activeTabId

        viewModel.submitAddressInput("example.com")
        viewModel.onAdBlocked(tabId, "https://doubleclick.net/ad.js")
        viewModel.onAdBlocked(tabId, "https://pagead2.googlesyndication.com/ad.js")

        withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.blockedAdsCount == 2 }
            viewModel.adBlockerPreferences.first { it.totalBlockedCount == 2L }
        }

        viewModel.toggleCurrentSiteAdBlocker()
        withTimeout(5_000) {
            viewModel.adBlockerPreferences.first { it.whitelistedHosts.contains("example.com") }
        }

        viewModel.setAdBlockerEnabled(false)
        withTimeout(5_000) {
            viewModel.adBlockerPreferences.first { !it.enabled }
        }

        viewModel.resetAdBlockerStats()
        withTimeout(5_000) {
            viewModel.adBlockerPreferences.first { it.totalBlockedCount == 0L }
            viewModel.uiState.first { it.activeTab.blockedAdsCount == 0 }
        }
        assertEquals(0, viewModel.uiState.value.activeTab.blockedAdsCount)
    }

    @Test
    fun `storage helper and storage overlay handle internal and sd card volumes cleanly`() = runBlocking<Unit> {
        val internalUri = android.net.Uri.parse(
            "content://com.android.externalstorage.documents/tree/primary%3ADownload"
        )
        val sdCardUri = android.net.Uri.parse(
            "content://com.android.externalstorage.documents/tree/1A2B-3C4D%3ABackups"
        )
        assertEquals(StorageVolumeKind.INTERNAL, BrowserDownloadHelper.classifyTreeUriKind(internalUri))
        assertEquals(StorageVolumeKind.SD_CARD, BrowserDownloadHelper.classifyTreeUriKind(sdCardUri))
        assertEquals("Internal • Download", BrowserDownloadHelper.extractTreeFolderLabel(internalUri))
        assertEquals("SD Card • Backups", BrowserDownloadHelper.extractTreeFolderLabel(sdCardUri))

        val pickerIntent = BrowserDownloadHelper.createVolumeFolderPickerIntent(context, StorageVolumeKind.SD_CARD)
        assertNotNull(pickerIntent)
        val snapshot = BrowserDownloadHelper.buildStorageSnapshot(context)
        assertTrue(snapshot.volumes.isNotEmpty())

        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val customSnapshot = StoragePermissionsSnapshot(
            isScopedStorageDevice = true,
            legacyWritePermissionGranted = true,
            volumes = listOf(
                StorageVolumeInfo(
                    id = "primary",
                    kind = StorageVolumeKind.INTERNAL,
                    label = "Internal Shared Storage",
                    state = "mounted",
                    isMounted = true,
                    uuid = null
                ),
                StorageVolumeInfo(
                    id = "1A2B-3C4D",
                    kind = StorageVolumeKind.SD_CARD,
                    label = "SanDisk SD Card",
                    state = "mounted",
                    isMounted = true,
                    uuid = "1A2B-3C4D"
                )
            ),
            grantedFolders = listOf(
                GrantedStorageFolder(
                    uriString = sdCardUri.toString(),
                    kind = StorageVolumeKind.SD_CARD,
                    label = "SD Card • Backups",
                    isAccessible = true
                )
            )
        )
        viewModel.refreshStorageSnapshot(customSnapshot)

        val dummyPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = dummyPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Bottom toolbar starts collapsed; expand to open Menu -> verify Ad Blocker controls and Storage & SD Card item
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_menu_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("menu_ad_blocker_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("menu_ad_blocker_stats", useUnmergedTree = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag("menu_storage_settings").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Internal + SD").assertIsDisplayed()

        // Navigate to Storage & SD Card overlay
        composeTestRule.onNodeWithTag("menu_storage_settings").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Internal Shared Storage").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("SanDisk SD Card").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("SD Card • Backups").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("storage_pick_internal").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("storage_pick_sdcard").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("storage_pick_any_folder").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("dismiss_storage_settings").performClick()
        composeTestRule.waitForIdle()

        // Collapsible bottom toolbar collapses to handle and expands on tap
        composeTestRule.onNodeWithTag("nav_menu_button").assertIsDisplayed()
        viewModel.setBottomToolbarExpanded(false)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("nav_menu_button").assertIsDisplayed()
    }

    @Test
    fun `downloads resolve RFC 5987 filenames, MIME types, data URIs, SAF intents, and transfer progress`() = runBlocking<Unit> {
        // RFC 5987 and standard Content-Disposition filename parsing
        assertEquals(
            "Quarterly Report 2026.pdf",
            BrowserDownloadHelper.parseContentDispositionFileName(
                "attachment; filename*=UTF-8''Quarterly%20Report%202026.pdf"
            )
        )
        assertEquals(
            "notes.txt",
            BrowserDownloadHelper.parseContentDispositionFileName("inline; filename=\"notes.txt\"")
        )
        assertEquals(
            "application/pdf",
            BrowserDownloadHelper.resolveEffectiveMimeType("report.pdf", "application/octet-stream")
        )
        assertTrue(BrowserDownloadHelper.isSupportedDownloadUrl("data:text/plain;base64,SGVsbG8="))
        assertEquals(
            "Hello",
            String(BrowserDownloadHelper.decodeDataUriBytes("data:text/plain;base64,SGVsbG8="))
        )
        val dataFileName = BrowserDownloadHelper.resolveDownloadFileName(
            url = "data:text/plain;charset=utf-8,Hello%20World",
            contentDisposition = null,
            mimeType = null
        )
        assertEquals("download.txt", dataFileName)

        // Internal folder picker points to primary:Documents (not blocked primary root)
        val internalIntent = BrowserDownloadHelper.createVolumeFolderPickerIntent(
            context,
            StorageVolumeKind.INTERNAL
        )
        val initialUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            internalIntent.getParcelableExtra(
                android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                android.net.Uri::class.java
            )
        } else {
            @Suppress("DEPRECATION")
            internalIntent.getParcelableExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI)
        }
        assertNotNull(initialUri)
        assertTrue(initialUri.toString().contains("primary%3ADocuments"))

        // Save-As intent resolves MIME from extension to prevent .bin suffix
        val saveAsIntent = BrowserDownloadHelper.createSaveAsDocumentIntent(
            DownloadRequest(
                url = "https://example.com/archive.zip",
                userAgent = "",
                contentDisposition = "",
                mimeType = "application/octet-stream",
                fileName = "archive.zip"
            )
        )
        assertEquals("application/zip", saveAsIntent.type)

        // DownloadTransferState progress, completion, failure & retry in ViewModel + Compose banner
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val req = DownloadRequest(
            url = "https://example.com/manual.pdf",
            userAgent = "",
            contentDisposition = "",
            mimeType = "application/pdf",
            fileName = "manual.pdf"
        )
        val transferId = viewModel.startDownloadTransfer(req, "Downloads")
        viewModel.updateDownloadProgress(transferId, 512L, 1024L)
        val inProgress = viewModel.downloadTransfers.value.first()
        assertEquals(DownloadTransferStatus.IN_PROGRESS, inProgress.status)
        assertEquals(0.5f, inProgress.progressFraction ?: 0f, 0.01f)

        viewModel.failDownloadTransfer(transferId, "Network timeout")
        assertEquals(DownloadTransferStatus.FAILED, viewModel.downloadTransfers.value.first().status)

        val dummyPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = dummyPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("download_progress_banner").assertIsDisplayed()
        composeTestRule.onNodeWithText("Network timeout").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_banner_save_as").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_banner_retry").assertIsDisplayed()

        // Tapping Retry re-triggers download flow and clears the failed banner
        composeTestRule.onNodeWithTag("download_banner_retry").performClick()
        composeTestRule.waitForIdle()
        assertNotNull(viewModel.pendingDownloadPrompt.value)
        assertTrue(viewModel.downloadTransfers.value.isEmpty())
    }

    @Test
    fun `quick shortcuts support add, edit, replace, rearrange, remove, actions, and restart persistence`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val initialShortcuts = withTimeout(5_000) {
            viewModel.shortcuts.first { it.isNotEmpty() }
        }
        assertEquals(8, initialShortcuts.size)

        // Add a custom website URL shortcut and an action shortcut
        viewModel.addShortcut(
            title = "OpenAI",
            rawUrl = "openai.com",
            badgeText = "OA",
            accentHex = 0xFF38BDF8L,
            actionType = ShortcutActionType.OPEN_URL
        )
        viewModel.addShortcut(
            title = "SD Card",
            rawUrl = "",
            badgeText = "SD",
            accentHex = 0xFF2DD4BFL,
            actionType = ShortcutActionType.OPEN_STORAGE
        )
        val afterAdd = withTimeout(5_000) {
            viewModel.shortcuts.first { it.size == 10 }
        }
        val customUrlShortcut = afterAdd.first { it.title == "OpenAI" }
        val storageShortcut = afterAdd.first { it.actionType == ShortcutActionType.OPEN_STORAGE }
        assertEquals("https://openai.com", customUrlShortcut.url)

        // Replace / edit an existing shortcut in place
        viewModel.updateOrReplaceShortcut(
            id = customUrlShortcut.id,
            title = "Kotlin Docs",
            rawUrl = "kotlinlang.org",
            badgeText = "KT",
            accentHex = 0xFF818CF8L,
            actionType = ShortcutActionType.OPEN_URL
        )
        val afterReplace = withTimeout(5_000) {
            viewModel.shortcuts.first { list -> list.any { it.title == "Kotlin Docs" } }
        }
        val replaced = afterReplace.first { it.id == customUrlShortcut.id }
        assertEquals("https://kotlinlang.org", replaced.url)
        assertEquals("KT", replaced.badgeText)

        // Rearrange shortcuts: move storageShortcut to position 0 (all the way up)
        for (step in 0 until 9) {
            viewModel.moveShortcut(storageShortcut.id, -1)
        }
        val afterMove = withTimeout(5_000) {
            viewModel.shortcuts.first { it.first().id == storageShortcut.id }
        }
        assertEquals(storageShortcut.id, afterMove.first().id)

        // Remove a default shortcut (e.g. reddit)
        viewModel.removeShortcut("reddit")
        val afterRemove = withTimeout(5_000) {
            viewModel.shortcuts.first { list -> list.none { it.id == "reddit" } }
        }
        assertEquals(9, afterRemove.size)

        // Launching action and URL shortcuts navigates to correct destination
        viewModel.launchShortcut(afterRemove.first { it.id == storageShortcut.id })
        assertEquals(BrowserOverlay.STORAGE_SETTINGS, viewModel.uiState.value.activeOverlay)

        viewModel.launchShortcut(afterRemove.first { it.id == replaced.id })
        withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.url == "https://kotlinlang.org" }
        }

        // Restart persistence: new ViewModel loads exact custom list and order
        val restartedViewModel = createViewModel()
        withTimeout(5_000) { restartedViewModel.uiState.first { it.isInitialized } }
        val restartedShortcuts = withTimeout(5_000) {
            restartedViewModel.shortcuts.first { it.size == 9 }
        }
        assertEquals(storageShortcut.id, restartedShortcuts.first().id)
        assertTrue(restartedShortcuts.any { it.title == "Kotlin Docs" && it.url == "https://kotlinlang.org" })
        assertFalse(restartedShortcuts.any { it.id == "reddit" })

        // Compose UI test: open Shortcut Settings from Menu, add a New Tab action shortcut, and launch it
        val dummyPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        restartedViewModel.goHome()
        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = restartedViewModel,
                    webViewPool = dummyPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Dashboard shows edited Kotlin Docs shortcut & Manage link
        composeTestRule.onNodeWithText("Kotlin Docs").assertIsDisplayed()
        composeTestRule.onNodeWithTag("home_shortcuts_manage").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("shortcuts_add_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("shortcut_action_new_tab").performClick()
        composeTestRule.onNodeWithTag("shortcut_editor_save_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        val withNewTabShortcut = withTimeout(5_000) {
            restartedViewModel.shortcuts.first { it.size == 10 }
        }
        val addedNewTab = withNewTabShortcut.first { it.actionType == ShortcutActionType.NEW_TAB }
        composeTestRule.onNodeWithTag("dismiss_shortcut_settings").performClick()
        composeTestRule.waitForIdle()

        // Tapping the newly added shortcut opens a new tab
        val initialTabCount = restartedViewModel.uiState.value.tabs.size
        composeTestRule.onNodeWithTag("shortcut_${addedNewTab.id}").performScrollTo().performClick()
        withTimeout(5_000) {
            restartedViewModel.uiState.first { it.tabs.size == initialTabCount + 1 }
        }
    }

    @Test
    fun `unrestricted storage permissions, blob downloads, MIME normalization, and in-app folder picker work end to end`() = runBlocking<Unit> {
        // 1. WebView upload MIME normalization and blob URL support
        val normalized = BrowserDownloadHelper.normalizeWebAcceptTypes(arrayOf(".pdf, .jpg", "video/mp4"))
        assertTrue(normalized.contains("application/pdf"))
        assertTrue(normalized.contains("image/jpeg"))
        assertTrue(normalized.contains("video/mp4"))
        assertEquals(listOf("*/*"), BrowserDownloadHelper.normalizeWebAcceptTypes(arrayOf()).toList())
        assertTrue(BrowserDownloadHelper.isSupportedDownloadUrl("blob:https://example.com/1234-5678"))

        // 2. All Files Access intent resolves to app-specific Android 11+ permission settings
        val allFilesIntent = BrowserDownloadHelper.createAllFilesAccessIntent(context)
        assertEquals(
            android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
            allFilesIntent.action
        )
        assertTrue(allFilesIntent.dataString?.contains(context.packageName) == true)

        // 3. Direct folder URI creation, subdirectory creation/listing, and direct file download
        val tempRoot = java.io.File(context.cacheDir, "test_storage_root_${System.currentTimeMillis()}")
        tempRoot.mkdirs()
        try {
            val createdSubdir = BrowserDownloadHelper.createSubdirectory(tempRoot.absolutePath, "SavedDocs").getOrThrow()
            assertTrue(createdSubdir.exists() && createdSubdir.isDirectory)
            val listed = BrowserDownloadHelper.listSubdirectories(tempRoot.absolutePath)
            assertEquals(listOf("SavedDocs"), listed.map { it.name })

            val directUriString = BrowserDownloadHelper.buildDirectFolderUriString(createdSubdir)
            val directUri = android.net.Uri.parse(directUriString)
            assertTrue(BrowserDownloadHelper.isDirectFolderUri(directUri))
            assertTrue(BrowserDownloadHelper.hasPersistedWriteGrant(context, directUri))
            assertTrue(BrowserDownloadHelper.isTreeUriAccessible(context, directUri))
            assertEquals(StorageVolumeKind.SD_CARD, BrowserDownloadHelper.classifyTreeUriKind(directUri))

            val dataDownload = DownloadRequest(
                url = "data:text/plain;base64,SGVsbG8gTURK",
                userAgent = "",
                contentDisposition = "",
                mimeType = "text/plain",
                fileName = "greeting.txt"
            )
            val transfer = BrowserDownloadHelper.downloadToCustomTree(
                context = context,
                request = dataDownload,
                treeUri = directUri
            ).getOrThrow()
            assertEquals("greeting.txt", transfer.fileName)
            assertEquals(9L, transfer.totalBytes)
            val writtenFile = java.io.File(createdSubdir, "greeting.txt")
            assertTrue(writtenFile.exists())
            assertEquals("Hello MDJ", writtenFile.readText())

            // 4. ViewModel in-app storage picker navigation, folder creation, confirmation, and permission command
            val viewModel = createViewModel()
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

            val allFilesCmd = async(start = CoroutineStart.UNDISPATCHED) {
                viewModel.commands.first { it is BrowserCommand.RequestAllFilesAccessPermission }
            }
            viewModel.requestAllFilesAccessPermission()
            withTimeout(5_000) { allFilesCmd.await() }

            val sdMockSnapshot = StoragePermissionsSnapshot(
                isScopedStorageDevice = true,
                legacyWritePermissionGranted = true,
                isAndroid11Plus = true,
                hasAllFilesAccess = false,
                volumes = listOf(
                    StorageVolumeInfo(
                        id = "primary",
                        kind = StorageVolumeKind.INTERNAL,
                        label = "Internal Shared Storage",
                        state = "mounted",
                        isMounted = true,
                        uuid = null,
                        rootPath = tempRoot.absolutePath
                    ),
                    StorageVolumeInfo(
                        id = "9999-8888",
                        kind = StorageVolumeKind.SD_CARD,
                        label = "External SD Card",
                        state = "mounted",
                        isMounted = true,
                        uuid = "9999-8888",
                        rootPath = createdSubdir.absolutePath
                    )
                ),
                grantedFolders = emptyList()
            )
            viewModel.refreshStorageSnapshot(sdMockSnapshot)

            // Open in-app picker for default download folder -> navigate into SavedDocs -> confirm
            viewModel.openInAppFolderPicker(StorageVolumeKind.INTERNAL)
            assertNotNull(viewModel.inAppStoragePickerState.value)
            viewModel.enterInAppStorageFolder("SavedDocs")
            assertEquals(createdSubdir.absolutePath, viewModel.inAppStoragePickerState.value?.currentPath)
            viewModel.navigateInAppStorageUp()
            assertEquals(tempRoot.absolutePath, viewModel.inAppStoragePickerState.value?.currentPath)
            viewModel.enterInAppStorageFolder("SavedDocs")
            viewModel.confirmInAppStorageSelection()
            assertNull(viewModel.inAppStoragePickerState.value)

            val savedPrefs = withTimeout(5_000) {
                repository.downloadPreferences.first {
                    it.mode == DownloadMode.CUSTOM_FOLDER && it.customFolderUri == directUriString
                }
            }
            assertEquals(directUriString, savedPrefs.customFolderUri)

            // Open in-app save-as picker for a specific download request -> verify LaunchDirectDirectoryDownload
            val saveReq = DownloadRequest(
                url = "https://example.com/manual.pdf",
                userAgent = "",
                contentDisposition = "",
                mimeType = "application/pdf",
                fileName = "manual.pdf"
            )
            viewModel.openInAppSaveLocationPickerForRequest(saveReq)
            viewModel.updateInAppStorageFileName("renamed_manual.pdf")
            val directCmdDeferred = async(start = CoroutineStart.UNDISPATCHED) {
                viewModel.commands.first { it is BrowserCommand.LaunchDirectDirectoryDownload }
            }
            viewModel.confirmInAppStorageSelection()
            val directCmd = withTimeout(5_000) {
                directCmdDeferred.await()
            } as BrowserCommand.LaunchDirectDirectoryDownload
            assertEquals("renamed_manual.pdf", directCmd.request.fileName)
            assertEquals(tempRoot.absolutePath, directCmd.directoryPath)

            // 5. Compose UI verification: All Files Access button, in-app picker dialog, and download prompt button
            val dummyPool = BrowserWebViewPool(
                activityContext = context,
                callbacks = object : WebViewCallbacks {
                    override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                    override fun onProgressChanged(tabId: String, progress: Float) {}
                    override fun onTitleReceived(tabId: String, title: String) {}
                    override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                    override fun onPageError(tabId: String, error: WebPageError) {}
                    override fun onDownloadRequested(request: DownloadRequest) {}
                    override fun onShowFileChooser(
                        filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                        acceptTypes: Array<String>,
                        allowMultiple: Boolean
                    ): Boolean = false
                    override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                    override fun onBlockedScheme(message: String) {}
                    override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                    override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                    override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                    override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
                }
            )

            composeTestRule.setContent {
                MdjMiniBrowserTheme {
                    BrowserScreen(
                        viewModel = viewModel,
                        webViewPool = dummyPool,
                        snackbarHostState = SnackbarHostState(),
                        onOpenSystemDownloads = {}
                    )
                }
            }
            composeTestRule.waitForIdle()

            // Storage overlay shows Grant All Files Access, Grant SD Card Access, & Browse Folders buttons
            viewModel.showOverlay(BrowserOverlay.STORAGE_SETTINGS)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("storage_grant_all_files_button").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("storage_grant_sdcard_button").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("storage_browse_internal").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("storage_browse_sdcard").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("storage_browse_any_folder").performScrollTo().performClick()
            composeTestRule.waitForIdle()

            // In-app storage picker dialog displays volume chips, grant banner, and confirm button
            composeTestRule.onNodeWithTag("inapp_storage_picker_dialog").assertIsDisplayed()
            composeTestRule.onNodeWithTag("inapp_volume_internal").assertIsDisplayed()
            composeTestRule.onNodeWithTag("inapp_volume_sd_card").assertIsDisplayed()
            composeTestRule.onNodeWithTag("inapp_picker_grant_access").assertIsDisplayed()
            composeTestRule.onNodeWithTag("inapp_picker_confirm_button").performClick()
            composeTestRule.waitForIdle()
            assertNull(viewModel.inAppStoragePickerState.value)

            viewModel.dismissOverlay()
            composeTestRule.waitForIdle()

            // Switch back to ASK_FILE_PICKER mode so DownloadPromptDialog appears
            viewModel.setDownloadMode(DownloadMode.ASK_FILE_PICKER)
            withTimeout(5_000) {
                viewModel.downloadPreferences.first { it.mode == DownloadMode.ASK_FILE_PICKER }
            }

            // Download prompt displays system storage grant CTA & in-app Internal/SD browser button
            viewModel.onDownloadRequested(saveReq)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("download_prompt_grant_storage").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("download_inapp_picker_button").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("download_cancel_button").performClick()
            composeTestRule.waitForIdle()

            // 6. Percent-encoded and URL-safe Base64 data URIs decode accurately
            assertEquals(
                "Hello",
                String(BrowserDownloadHelper.decodeDataUriBytes("data:text/plain;base64,SGVsbG8%3D"))
            )
            val urlSafeBytes = BrowserDownloadHelper.decodeDataUriBytes("data:application/octet-stream;base64,-_8=")
            assertEquals(2, urlSafeBytes.size)
            assertEquals(0xFB.toByte(), urlSafeBytes[0])
            assertEquals(0xFF.toByte(), urlSafeBytes[1])

            // 7. Directory writability & public Downloads classification checks
            assertTrue(BrowserDownloadHelper.isAppScopedDirectory(context, tempRoot))
            assertTrue(BrowserDownloadHelper.canWriteToDirectory(context, tempRoot))
            val publicDownloads = android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS
            )
            assertTrue(BrowserDownloadHelper.isPublicDownloadsDirectory(publicDownloads))

            // 8. Referer URL propagation on context menu download
            viewModel.submitAddressInput("https://portal.example.org/files")
            withTimeout(5_000) {
                viewModel.uiState.first { it.activeTab.url == "https://portal.example.org/files" }
            }
            viewModel.downloadLinkFromContextMenu("https://cdn.example.org/manual.pdf")
            assertEquals(
                "https://portal.example.org/files",
                viewModel.pendingDownloadPrompt.value?.refererUrl
            )
            viewModel.dismissDownloadPrompt()
            composeTestRule.waitForIdle()

            // 9. Empty subdirectory list without All Files Access shows Grant Storage Access button
            val emptySnapshot = sdMockSnapshot.copy(
                volumes = listOf(
                    StorageVolumeInfo(
                        id = "primary",
                        kind = StorageVolumeKind.INTERNAL,
                        label = "Internal Shared Storage",
                        state = "mounted",
                        isMounted = true,
                        uuid = null,
                        rootPath = createdSubdir.absolutePath
                    )
                )
            )
            viewModel.refreshStorageSnapshot(emptySnapshot)
            viewModel.openInAppFolderPicker(StorageVolumeKind.INTERNAL)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("inapp_picker_empty_grant_button").assertIsDisplayed()
            composeTestRule.onNodeWithTag("inapp_picker_system_saf_button").assertIsDisplayed()
            composeTestRule.onNodeWithTag("inapp_picker_cancel_button").performClick()
            composeTestRule.waitForIdle()
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun universalPasswordManager_cryptoMatchingSafetyAndMultiAccountAutofillWorkAcrossAnySite(): Unit = runBlocking {
        // 1. AES-GCM encryption roundtrip + random IVs + tamper rejection
        val crypto = CredentialVaultCrypto(context)
        val enc1 = crypto.encrypt("S3cur3!Pass\"123")
        val enc2 = crypto.encrypt("S3cur3!Pass\"123")
        assertFalse(enc1.ciphertextB64 == enc2.ciphertextB64)
        assertFalse(enc1.ivB64 == enc2.ivB64)
        assertEquals("S3cur3!Pass\"123", crypto.decrypt(enc1.ciphertextB64, enc1.ivB64))
        assertNull(crypto.decrypt("dGFtcGVyZWQ=", enc1.ivB64))

        // 2. Universal domain matching + public suffix + HTTPS downgrade guard
        val keyA = PasswordManagerEngine.parseDomainKey("https://login.acme-corp.co.uk/auth")
        assertNotNull(keyA)
        assertEquals("login.acme-corp.co.uk", keyA!!.canonicalHost)
        assertEquals("acme-corp.co.uk", keyA.registrableDomain)

        assertTrue(
            PasswordManagerEngine.doesCredentialMatchPage(
                savedHost = "login.acme-corp.co.uk",
                savedRegistrableDomain = "acme-corp.co.uk",
                savedIsHttps = true,
                targetPageUrl = "https://portal.acme-corp.co.uk/signin"
            )
        )
        // HTTPS saved credential must NOT autofill on plain HTTP downgrade
        assertFalse(
            PasswordManagerEngine.doesCredentialMatchPage(
                savedHost = "login.acme-corp.co.uk",
                savedRegistrableDomain = "acme-corp.co.uk",
                savedIsHttps = true,
                targetPageUrl = "http://login.acme-corp.co.uk/signin"
            )
        )
        // Multi-tenant public suffix isolation (evil.github.io must not match good.github.io)
        val ghKey = PasswordManagerEngine.parseDomainKey("https://good.github.io/login")!!
        assertEquals("good.github.io", ghKey.registrableDomain)
        assertFalse(
            PasswordManagerEngine.doesCredentialMatchPage(
                savedHost = ghKey.canonicalHost,
                savedRegistrableDomain = ghKey.registrableDomain,
                savedIsHttps = true,
                targetPageUrl = "https://evil.github.io/login"
            )
        )

        // 3. Universal JS invariants: zero hardcoded sites & autofill NEVER auto-submits
        val detectorJsLower = PasswordManagerEngine.PASSWORD_MANAGER_DETECTOR_JS.lowercase()
        assertFalse(detectorJsLower.contains("facebook"))
        assertFalse(detectorJsLower.contains("youtube"))
        assertFalse(detectorJsLower.contains("google.com"))

        val autofillJs = PasswordManagerEngine.buildAutofillScript(
            username = "alice\"@example.org",
            password = "p@ss\\word\n'123"
        )
        assertFalse(autofillJs.contains(".submit("))
        assertFalse(autofillJs.contains("requestSubmit("))
        assertTrue(autofillJs.contains("alice\\\"@example.org"))

        // 4. End-to-end ViewModel + Room + Compose UI flow on arbitrary custom websites
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val customPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = customPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Navigate to an arbitrary enterprise/custom website
        viewModel.submitAddressInput("https://portal.northstar-labs.example/login")
        val tabId = withTimeout(5_000) {
            viewModel.uiState.first { !it.activeTab.isHomePage && it.activeTab.url.contains("northstar-labs.example") }
                .activeTabId
        }
        composeTestRule.waitForIdle()

        // Account #1 submitted -> prompt appears -> save via UI
        viewModel.onCredentialsSubmitted(
            tabId = tabId,
            pageUrl = "https://portal.northstar-labs.example/login",
            username = "alice@northstar.io",
            password = "InitialPassword1!"
        )
        withTimeout(5_000) { viewModel.passwordSavePrompt.first { it != null } }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_password_prompt_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("save_password_confirm_button").performClick()
        composeTestRule.waitForIdle()

        val savedOne = withTimeout(5_000) {
            viewModel.savedCredentials.first { it.size == 1 }
        }
        assertEquals("alice@northstar.io", savedOne.first().username)
        // Verify password stored encrypted in Room (not plaintext)
        val rawRow = database.savedCredentialDao().getAllSync().first()
        assertFalse(rawRow.encryptedPassword == "InitialPassword1!")
        assertTrue(rawRow.iv.isNotBlank())

        // Identical resubmission should not re-prompt
        viewModel.onCredentialsSubmitted(
            tabId = tabId,
            pageUrl = "https://portal.northstar-labs.example/login",
            username = "alice@northstar.io",
            password = "InitialPassword1!"
        )
        kotlinx.coroutines.delay(100)
        assertNull(viewModel.passwordSavePrompt.value)

        // Password change for Alice triggers update prompt
        viewModel.onCredentialsSubmitted(
            tabId = tabId,
            pageUrl = "https://portal.northstar-labs.example/login",
            username = "alice@northstar.io",
            password = "UpdatedPassword2!"
        )
        val updatePrompt = withTimeout(5_000) { viewModel.passwordSavePrompt.first { it != null } }
        assertTrue(updatePrompt!!.isUpdate)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_password_confirm_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals("UpdatedPassword2!", repository.decryptCredentialPassword(savedOne.first().id))

        // Account #2 submitted on the same site
        viewModel.onCredentialsSubmitted(
            tabId = tabId,
            pageUrl = "https://portal.northstar-labs.example/login",
            username = "bob@northstar.io",
            password = "BobPassword3#"
        )
        withTimeout(5_000) { viewModel.passwordSavePrompt.first { it != null } }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("save_password_confirm_button").performClick()
        composeTestRule.waitForIdle()

        val twoSaved = withTimeout(5_000) {
            viewModel.savedCredentials.first { it.size == 2 }
        }
        val bobCred = twoSaved.first { it.username == "bob@northstar.io" }

        // Revisit another subdomain login form -> Multi-account Autofill bar appears -> Choose Bob -> emits FillWebCredentials only
        viewModel.onLoginFormDetected(
            tabId = tabId,
            pageUrl = "https://sso.northstar-labs.example/signin",
            hasUsernameField = true,
            hasPasswordField = true
        )
        withTimeout(5_000) { viewModel.autofillSuggestion.first { it?.accounts?.size == 2 } }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("autofill_suggestion_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("autofill_choose_account_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("autofill_account_picker_dialog").assertIsDisplayed()
        val fillCmdDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.FillWebCredentials }
        }
        composeTestRule.onNodeWithTag("autofill_account_option_${bobCred.id}").performClick()
        val fillCmd = withTimeout(5_000) {
            fillCmdDeferred.await()
        } as BrowserCommand.FillWebCredentials

        assertEquals("bob@northstar.io", fillCmd.username)
        assertEquals("BobPassword3#", fillCmd.password)
        assertEquals("portal.northstar-labs.example", fillCmd.expectedHost)

        // Open Password Manager overlay, search, reveal Bob's password, and delete Bob
        viewModel.requestOpenPasswordManager()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("password_manager_search_input").performTextInput("bob")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("credential_reveal_${bobCred.id}").performScrollTo().performClick()
        withTimeout(5_000) {
            viewModel.revealedPasswords.first { it[bobCred.id] == "BobPassword3#" }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("BobPassword3#").performScrollTo().assertIsDisplayed()

        viewModel.deleteCredential(bobCred.id)
        val remaining = withTimeout(5_000) {
            viewModel.savedCredentials.first { it.size == 1 }
        }
        assertEquals(1, remaining.size)
    }

    @Test
    fun androidLinkSharingAndReceiving_manifestIntentsExtractionAndTabDeduplication(): Unit = runBlocking {
        // 1. Verify AndroidManifest registers ACTION_SEND (text/plain) and ACTION_VIEW (http/https)
        val pm = context.packageManager
        val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            `package` = context.packageName
        }
        val sendHandlers = pm.queryIntentActivities(sendIntent, 0)
        assertTrue(sendHandlers.any { it.activityInfo.name == MainActivity::class.java.name })

        val viewHttpsIntent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://example.org/post")
        ).apply {
            addCategory(android.content.Intent.CATEGORY_BROWSABLE)
            `package` = context.packageName
        }
        val viewHttpsHandlers = pm.queryIntentActivities(viewHttpsIntent, 0)
        assertTrue(viewHttpsHandlers.any { it.activityInfo.name == MainActivity::class.java.name })

        val viewHttpIntent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("http://example.org/post")
        ).apply {
            addCategory(android.content.Intent.CATEGORY_BROWSABLE)
            `package` = context.packageName
        }
        val viewHttpHandlers = pm.queryIntentActivities(viewHttpIntent, 0)
        assertTrue(viewHttpHandlers.any { it.activityInfo.name == MainActivity::class.java.name })

        // 2. Extraction across Brave / Chrome / Samsung Internet / WhatsApp / Email formats
        val chromeShare = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, "https://brave.com/privacy-features/")
        }
        assertEquals(
            IncomingLinkResult.ValidUrl("https://brave.com/privacy-features/"),
            BrowserShareHelper.extractIncomingLink(chromeShare)
        )

        val whatsappShare = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                android.content.Intent.EXTRA_TEXT,
                "Hey check this out: (https://en.wikipedia.org/wiki/Kotlin_(programming_language)). Really useful!"
            )
        }
        assertEquals(
            IncomingLinkResult.ValidUrl("https://en.wikipedia.org/wiki/Kotlin_(programming_language)"),
            BrowserShareHelper.extractIncomingLink(whatsappShare)
        )

        val samsungShare = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, "Docs")
            putExtra(android.content.Intent.EXTRA_TEXT, "Android Docs https://developer.android.com/guide?hl=en, check it")
        }
        assertEquals(
            IncomingLinkResult.ValidUrl("https://developer.android.com/guide?hl=en"),
            BrowserShareHelper.extractIncomingLink(samsungShare)
        )

        val plainNote = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, "Just a random grocery reminder without any URL")
        }
        assertEquals(
            IncomingLinkResult.InvalidOrUnsupported,
            BrowserShareHelper.extractIncomingLink(plainNote)
        )

        val unsafeJs = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, "javascript:alert(document.cookie)")
        }
        assertEquals(
            IncomingLinkResult.InvalidOrUnsupported,
            BrowserShareHelper.extractIncomingLink(unsafeJs)
        )

        val openViewResult = BrowserShareHelper.extractIncomingLink(viewHttpsIntent)
        assertEquals(
            IncomingLinkResult.ValidUrl("https://example.org/post"),
            openViewResult
        )

        // 3. Cold-launch ViewModel integration + running tab deduplication
        val viewModel = createViewModel()
        // Simulate Activity onCreate passing incoming shared URL while restoreTabs() is still in flight or complete
        viewModel.openIncomingExternalUrl("https://brave.com/privacy-features/")
        val loadedFirst = withTimeout(5_000) {
            viewModel.uiState.first {
                it.isInitialized && it.activeTab.url == "https://brave.com/privacy-features/"
            }
        }
        // Reuses single initial Home tab cleanly
        assertEquals(1, loadedFirst.tabs.size)
        val firstTabId = loadedFirst.activeTabId

        // Incoming link #2 while already on an active webpage opens a new tab
        viewModel.openIncomingExternalUrl("https://developer.android.com/guide")
        val loadedSecond = withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.url == "https://developer.android.com/guide" }
        }
        assertEquals(2, loadedSecond.tabs.size)
        val secondTabId = loadedSecond.activeTabId
        assertFalse(firstTabId == secondTabId)

        // Sharing link #1 again focuses its existing tab instead of creating a duplicate tab
        viewModel.openIncomingExternalUrl("https://brave.com/privacy-features/")
        val refocusedFirst = withTimeout(5_000) {
            viewModel.uiState.first { it.activeTabId == firstTabId }
        }
        assertEquals(2, refocusedFirst.tabs.size)
        assertEquals("https://brave.com/privacy-features/", refocusedFirst.activeTab.url)

        // Invalid external text is safely ignored without disturbing open tabs
        viewModel.openIncomingExternalUrl("not a valid web url")
        assertEquals(2, viewModel.uiState.value.tabs.size)
        assertEquals(firstTabId, viewModel.uiState.value.activeTabId)
    }

    @Test
    fun builtInFileExplorer_internalViewer_singleHomeBar_andWwwFallbackWorkEndToEnd(): Unit = runBlocking {
        // 1. Verify internal file viewer classification across supported & external-fallback formats
        assertEquals(InternalFileViewerKind.PDF, MdjFileExplorerHelper.classifyViewerKind("manual.pdf", "application/octet-stream"))
        assertEquals(InternalFileViewerKind.HTML, MdjFileExplorerHelper.classifyViewerKind("page.html", "text/html"))
        assertEquals(InternalFileViewerKind.IMAGE, MdjFileExplorerHelper.classifyViewerKind("photo.png", "image/png"))
        assertEquals(InternalFileViewerKind.TEXT, MdjFileExplorerHelper.classifyViewerKind("readme.md", "text/markdown"))
        assertEquals(InternalFileViewerKind.TEXT, MdjFileExplorerHelper.classifyViewerKind("config.json", "application/json"))
        assertEquals(InternalFileViewerKind.MEDIA, MdjFileExplorerHelper.classifyViewerKind("clip.mp4", "video/mp4"))
        assertEquals(InternalFileViewerKind.UNSUPPORTED, MdjFileExplorerHelper.classifyViewerKind("archive.zip", "application/zip"))
        assertEquals(InternalFileViewerKind.UNSUPPORTED, MdjFileExplorerHelper.classifyViewerKind("app.apk", "application/vnd.android.package-archive"))

        // 2. Create real directory + subfolders + files and verify browsing, sorting, and internal previews
        val explorerRoot = java.io.File(context.cacheDir, "mdj_explorer_test_${System.currentTimeMillis()}")
        val nestedDir = java.io.File(explorerRoot, "Invoices")
        nestedDir.mkdirs()
        val notesFile = java.io.File(explorerRoot, "notes.txt").apply {
            writeText("MDJ internal viewer text line 1\nLine 2")
        }
        val htmlFile = java.io.File(explorerRoot, "report.html").apply {
            writeText("<html><body><h1>MDJ Report</h1></body></html>")
        }
        val zipFile = java.io.File(explorerRoot, "bundle.zip").apply {
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        }

        val listed = MdjFileExplorerHelper.listDirectoryEntries(
            context = context,
            locationPathOrUri = explorerRoot.absolutePath
        )
        assertNull(listed.errorMessage)
        assertTrue(listed.entries.any { it.isDirectory && it.name == "Invoices" })
        assertTrue(listed.entries.any { !it.isDirectory && it.name == "notes.txt" })

        val sortedByName = MdjFileExplorerHelper.sortAndFilterEntries(
            entries = listed.entries,
            sortOrder = FileExplorerSortOrder.NAME_ASC,
            query = ""
        )
        // Directories stay pinned before files
        assertTrue(sortedByName.first().isDirectory)
        assertEquals("Invoices", sortedByName.first().name)
        assertEquals(
            explorerRoot.absolutePath,
            MdjFileExplorerHelper.resolveParentLocation(nestedDir.absolutePath, explorerRoot.absolutePath)?.first
        )

        val txtPreview = MdjFileExplorerHelper.loadInternalFilePreview(
            context = context,
            fileName = notesFile.name,
            uriString = android.net.Uri.fromFile(notesFile).toString(),
            mimeType = "text/plain",
            sizeBytes = notesFile.length(),
            downloadedAt = notesFile.lastModified(),
            folderLabel = "Test Folder",
            folderPathOrUri = explorerRoot.absolutePath
        )
        assertEquals(InternalFileViewerKind.TEXT, txtPreview.viewerKind)
        assertTrue(txtPreview.textContent?.contains("MDJ internal viewer") == true)

        val htmlPreview = MdjFileExplorerHelper.loadInternalFilePreview(
            context = context,
            fileName = htmlFile.name,
            uriString = android.net.Uri.fromFile(htmlFile).toString(),
            mimeType = "text/html",
            sizeBytes = htmlFile.length(),
            downloadedAt = htmlFile.lastModified(),
            folderLabel = "Test Folder",
            folderPathOrUri = explorerRoot.absolutePath
        )
        assertEquals(InternalFileViewerKind.HTML, htmlPreview.viewerKind)
        assertTrue(htmlPreview.htmlContent?.contains("MDJ Report") == true)

        val zipPreview = MdjFileExplorerHelper.loadInternalFilePreview(
            context = context,
            fileName = zipFile.name,
            uriString = android.net.Uri.fromFile(zipFile).toString(),
            mimeType = "application/zip",
            sizeBytes = zipFile.length(),
            downloadedAt = zipFile.lastModified(),
            folderLabel = "Test Folder",
            folderPathOrUri = explorerRoot.absolutePath
        )
        assertEquals(InternalFileViewerKind.UNSUPPORTED, zipPreview.viewerKind)

        // 3. ViewModel + Compose UI E2E: single homepage bar, completed download -> Open Folder opens integrated Explorer, Open File opens internal viewer
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val customPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        var systemDownloadsFallbackTriggered = false
        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = customPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = { systemDownloadsFallbackTriggered = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Homepage has single search box (`home_search_input`) and NO duplicate top address bar (`address_bar_input`)
        composeTestRule.onNodeWithTag("home_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("address_bar_input").assertDoesNotExist()

        // Complete a download of notes.txt -> Room DownloadRecordEntity created + Banner shows Open Folder & Open File
        val downloadReq = DownloadRequest(
            url = "https://example.com/notes.txt",
            userAgent = "",
            contentDisposition = "",
            mimeType = "text/plain",
            fileName = "notes.txt"
        )
        val transferId = viewModel.startDownloadTransfer(
            request = downloadReq,
            destinationLabel = "Test Folder",
            folderPathOrUri = explorerRoot.absolutePath
        )
        viewModel.completeDownloadTransfer(
            id = transferId,
            finalFileName = "notes.txt",
            mimeType = "text/plain",
            totalBytes = notesFile.length(),
            savedUriString = android.net.Uri.fromFile(notesFile).toString(),
            folderLabel = "Test Folder",
            folderPathOrUri = explorerRoot.absolutePath
        )
        withTimeout(5_000) { viewModel.downloadRecords.first { it.isNotEmpty() } }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("download_banner_open_folder").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_banner_open").assertIsDisplayed()

        // Clicking "Open Folder" opens built-in MDJ File Explorer (Folders tab), NEVER external app fallback
        composeTestRule.onNodeWithTag("download_banner_open_folder").performClick()
        composeTestRule.waitForIdle()
        assertFalse(systemDownloadsFallbackTriggered)
        composeTestRule.onNodeWithTag("downloads_explorer_overlay").assertIsDisplayed()
        assertEquals(FileExplorerSection.FOLDERS, viewModel.fileExplorerState.value.activeSection)

        // Opening notes.txt opens built-in Internal File Viewer
        viewModel.openSavedFileInApp(
            uriString = android.net.Uri.fromFile(notesFile).toString(),
            fileName = notesFile.name,
            mimeType = "text/plain",
            sizeBytes = notesFile.length(),
            folderLabel = "Test Folder",
            folderPathOrUri = explorerRoot.absolutePath
        )
        withTimeout(5_000) {
            viewModel.internalFilePreview.first { it != null && !it.isLoading }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("internal_file_viewer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("viewer_text_container").assertIsDisplayed()
        viewModel.dismissInternalFilePreview()

        // Opening unsupported .zip shows external-app fallback card
        viewModel.openSavedFileInApp(
            uriString = android.net.Uri.fromFile(zipFile).toString(),
            fileName = zipFile.name,
            mimeType = "application/zip",
            sizeBytes = zipFile.length(),
            folderLabel = "Test Folder",
            folderPathOrUri = explorerRoot.absolutePath
        )
        withTimeout(5_000) {
            viewModel.internalFilePreview.first { it != null && !it.isLoading }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("viewer_unsupported_card").assertIsDisplayed()
        composeTestRule.onNodeWithTag("viewer_open_external_button").assertIsDisplayed()
        viewModel.dismissInternalFilePreview()
        viewModel.dismissOverlay()
        composeTestRule.waitForIdle()

        // 4. Schemeless www. input auto-falls back to http:// when HTTPS refuses connection, while top bar appears on webpages
        viewModel.submitAddressInput("www.legacy-portal.example")
        val wwwTab = withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.url == "https://www.legacy-portal.example" }.activeTab
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("address_bar_input").assertIsDisplayed()

        viewModel.onWebPageError(
            tabId = wwwTab.id,
            error = WebPageError(
                title = "Connection Timed Out",
                description = "ERR_CONNECTION_REFUSED",
                failingUrl = "https://www.legacy-portal.example",
                isSslError = false,
                canAutoFallbackToHttp = true
            )
        )
        val fallenBack = withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.url == "http://www.legacy-portal.example" }.activeTab
        }
        assertFalse(fallenBack.isSecure)
        assertNull(fallenBack.error)

        // Explicit https:// SSL cert error NEVER downgrades to HTTP
        viewModel.submitAddressInput("https://expired.badssl.com")
        val sslTab = withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.url == "https://expired.badssl.com" }.activeTab
        }
        viewModel.onWebPageError(
            tabId = sslTab.id,
            error = WebPageError(
                title = "SSL Certificate Blocked",
                description = "Blocked",
                failingUrl = "https://expired.badssl.com",
                isSslError = true
            )
        )
        assertEquals("https://expired.badssl.com", viewModel.uiState.value.activeTab.url)
        assertTrue(viewModel.uiState.value.activeTab.error?.isSslError == true)

        explorerRoot.deleteRecursively()
    }

    @Test
    fun fullscreenMovies_webViewCustomViewAndLocalMediaViewerWorkEndToEnd(): Unit = runBlocking {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val customPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = customPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // 1. Navigate to webpage and trigger HTML5 movie fullscreen via WebChromeClient.onShowCustomView
        viewModel.submitAddressInput("https://videos.example.com/watch")
        val videoTab = withTimeout(5_000) {
            viewModel.uiState.first { it.activeTab.url == "https://videos.example.com/watch" }.activeTab
        }
        composeTestRule.waitForIdle()

        val webView = customPool.getOrCreateWebView(videoTab.id)
        val fakeMovieView = android.widget.FrameLayout(context)
        var callbackHiddenCount = 0
        val callback = android.webkit.WebChromeClient.CustomViewCallback {
            callbackHiddenCount++
        }
        webView.webChromeClient?.onShowCustomView(fakeMovieView, callback)
        composeTestRule.waitForIdle()

        assertNotNull(customPool.fullscreenVideoSession.value)
        composeTestRule.onNodeWithTag("webview_fullscreen_video_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fullscreen_video_rotate_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fullscreen_video_exit_button").performClick()
        composeTestRule.waitForIdle()

        assertNull(customPool.fullscreenVideoSession.value)
        assertEquals(1, callbackHiddenCount)
        composeTestRule.onNodeWithTag("webview_fullscreen_video_container").assertDoesNotExist()

        // 2. Local downloaded MP4 movie viewer shows Full Screen toggle and switches smoothly
        val fakeMovieFile = java.io.File(context.cacheDir, "sample_movie_${System.currentTimeMillis()}.mp4").apply {
            writeBytes(byteArrayOf(0x00, 0x00, 0x00, 0x18))
        }
        viewModel.openSavedFileInApp(
            uriString = android.net.Uri.fromFile(fakeMovieFile).toString(),
            fileName = "movie.mp4",
            mimeType = "video/mp4",
            sizeBytes = fakeMovieFile.length(),
            folderLabel = "Downloads",
            folderPathOrUri = context.cacheDir.absolutePath
        )
        withTimeout(5_000) {
            viewModel.internalFilePreview.first { it != null && !it.isLoading }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("viewer_media_container").assertIsDisplayed()
        composeTestRule.onNodeWithTag("viewer_media_fullscreen_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("viewer_media_rotate_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("viewer_media_exit_fullscreen_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("viewer_media_fullscreen_button").assertIsDisplayed()

        viewModel.dismissInternalFilePreview()
        customPool.destroyAll()
        fakeMovieFile.delete()
    }

    @Test
    fun builtInDownloadManager_pauseResumeCancelSpeedAndManualUrlDownloadsWorkEndToEnd(): Unit = runBlocking {
        // 1. Manual URL download request builder validates URLs, upgrades schemeless domains, supports data URIs, rejects invalid text
        val schemelessReq = BrowserDownloadHelper.buildManualDownloadRequest(
            rawUrl = "example.org/files/report.pdf",
            customFileName = "Q4_Report.pdf",
            userAgent = "MDJ-Test",
            refererUrl = ""
        )
        assertNotNull(schemelessReq)
        assertEquals("https://example.org/files/report.pdf", schemelessReq?.url)
        assertEquals("Q4_Report.pdf", schemelessReq?.fileName)
        assertEquals("application/pdf", schemelessReq?.mimeType)

        val dataReq = BrowserDownloadHelper.buildManualDownloadRequest(
            rawUrl = "data:text/plain;base64,SGVsbG8=",
            customFileName = "hello.txt",
            userAgent = "MDJ-Test",
            refererUrl = ""
        )
        assertNotNull(dataReq)
        assertEquals("hello.txt", dataReq?.fileName)
        assertNull(
            BrowserDownloadHelper.buildManualDownloadRequest(
                rawUrl = "not a valid url with spaces",
                customFileName = "",
                userAgent = "",
                refererUrl = ""
            )
        )

        // 2. ViewModel lifecycle: IN_PROGRESS -> speed update -> PAUSED (emits CancelDownload) -> RESUME -> CANCELED
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
        viewModel.setDownloadMode(DownloadMode.SYSTEM_DOWNLOADS)
        withTimeout(5_000) { viewModel.downloadPreferences.first { it.mode == DownloadMode.SYSTEM_DOWNLOADS } }

        val emittedCommands = mutableListOf<BrowserCommand>()
        val collectJob = async(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.collect { emittedCommands.add(it) }
        }

        val req = DownloadRequest(
            url = "https://cdn.example.org/installer.apk",
            userAgent = "MDJ-Test",
            contentDisposition = "",
            mimeType = "application/vnd.android.package-archive",
            fileName = "installer.apk"
        )
        val transferId = viewModel.startDownloadTransfer(req, "Downloads")
        viewModel.updateDownloadProgress(transferId, 256_000L, 1_024_000L)
        assertEquals(DownloadTransferStatus.IN_PROGRESS, viewModel.downloadTransfers.value.first().status)

        val customPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = customPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Active banner displays Pause, Cancel, and Manager actions
        composeTestRule.onNodeWithTag("download_progress_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_banner_manager").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_banner_pause").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_banner_cancel").assertIsDisplayed()

        // Pause from banner -> PAUSED status + Resume button appears + CancelDownload command emitted
        composeTestRule.onNodeWithTag("download_banner_pause").performClick()
        composeTestRule.waitForIdle()
        assertEquals(DownloadTransferStatus.PAUSED, viewModel.downloadTransfers.value.first().status)
        assertTrue(emittedCommands.any { it is BrowserCommand.CancelDownload && it.id == transferId })
        composeTestRule.onNodeWithTag("download_banner_resume").assertIsDisplayed()

        // Open Download Manager via banner "Manager" button
        composeTestRule.onNodeWithTag("download_banner_manager").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("downloads_explorer_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("download_manager_status_strip").assertIsDisplayed()

        // Inside Download Manager, transfer card shows Resume and Cancel
        composeTestRule.onNodeWithTag("transfer_card_$transferId").assertIsDisplayed()
        composeTestRule.onNodeWithTag("transfer_resume_$transferId").assertIsDisplayed()
        composeTestRule.onNodeWithTag("transfer_cancel_$transferId").performClick()
        composeTestRule.waitForIdle()
        assertEquals(DownloadTransferStatus.CANCELED, viewModel.downloadTransfers.value.first().status)
        composeTestRule.onNodeWithTag("transfer_retry_$transferId").assertIsDisplayed()

        // Resume directly via ViewModel restores transfer queue cleanly (re-enqueues to Downloads destination)
        viewModel.pauseDownloadTransfer(viewModel.startDownloadTransfer(req, "Downloads"))
        val pausedId = viewModel.downloadTransfers.value.first { it.status == DownloadTransferStatus.PAUSED }.id
        emittedCommands.clear()
        viewModel.resumeDownloadTransfer(pausedId)
        assertTrue(emittedCommands.any { it is BrowserCommand.LaunchSystemDownload && it.request.url == req.url })

        // Redownload saved ExplorerEntry emits download flow
        emittedCommands.clear()
        viewModel.redownloadExplorerEntry(
            ExplorerEntry(
                id = "rec_99",
                name = "bundle.zip",
                isDirectory = false,
                uriString = "file:///tmp/bundle.zip",
                mimeType = "application/zip",
                sizeBytes = 4096L,
                modifiedAt = 1L,
                folderLabel = "Downloads",
                folderPathOrUri = "/tmp",
                sourceUrl = "https://cdn.example.org/bundle.zip"
            )
        )
        assertTrue(emittedCommands.any { it is BrowserCommand.LaunchSystemDownload && it.request.fileName == "bundle.zip" })

        // + Add URL dialog in Download Manager opens download prompt when DownloadMode is ASK_FILE_PICKER
        viewModel.setDownloadMode(DownloadMode.ASK_FILE_PICKER)
        withTimeout(5_000) { viewModel.downloadPreferences.first { it.mode == DownloadMode.ASK_FILE_PICKER } }
        composeTestRule.onNodeWithTag("explorer_add_download_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("add_download_url_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_download_url_input").performTextInput("https://example.org/archive.zip")
        composeTestRule.onNodeWithTag("add_download_filename_input").performTextInput("custom_archive.zip")
        composeTestRule.onNodeWithTag("add_download_start_button").performClick()
        composeTestRule.waitForIdle()
        assertNotNull(viewModel.pendingDownloadPrompt.value)
        assertEquals("custom_archive.zip", viewModel.pendingDownloadPrompt.value?.fileName)
        viewModel.dismissDownloadPrompt()

        collectJob.cancel()
        customPool.destroyAll()
    }

    @Test
    fun androidWidget_registeredInPickerRendersRemoteViewsAndRoutesDeepLinks(): Unit = runBlocking {
        // 1. Verify widget receiver and AppWidgetProviderInfo metadata are declared in AndroidManifest for the Android widget picker
        val component = android.content.ComponentName(context, MdjBrowserWidgetProvider::class.java)
        val widgetQueryIntent = android.content.Intent(android.appwidget.AppWidgetManager.ACTION_APPWIDGET_UPDATE)
        val widgetReceivers = context.packageManager.queryBroadcastReceivers(
            widgetQueryIntent,
            android.content.pm.PackageManager.GET_META_DATA
        )
        val mdjReceiver = widgetReceivers.firstOrNull {
            it.activityInfo?.packageName == context.packageName &&
                it.activityInfo?.name == component.className
        }
        assertNotNull("MDJ widget receiver must be registered for APPWIDGET_UPDATE in widget picker", mdjReceiver)
        assertTrue(mdjReceiver?.activityInfo?.exported == true)
        assertEquals(R.string.widget_name, mdjReceiver?.activityInfo?.labelRes)
        assertTrue(
            "Widget receiver must declare android.appwidget.provider metadata",
            mdjReceiver?.activityInfo?.metaData?.containsKey(
                android.appwidget.AppWidgetManager.META_DATA_APPWIDGET_PROVIDER
            ) == true
        )

        // 2. Verify RemoteViews layout inflates with expected controls and adapts quick-actions strip visibility on compact resize
        val defaultViews = MdjBrowserWidgetProvider.buildRemoteViews(context, options = null)
        val defaultInflated = defaultViews.apply(context, android.widget.FrameLayout(context))
        val quickRowDefault = defaultInflated.findViewById<android.view.View>(R.id.widget_quick_actions_row)
        assertNotNull(defaultInflated.findViewById<android.view.View>(R.id.widget_search_container))
        assertNotNull(defaultInflated.findViewById<android.view.View>(R.id.widget_action_new_tab))
        assertNotNull(defaultInflated.findViewById<android.view.View>(R.id.widget_action_bookmarks))
        assertNotNull(defaultInflated.findViewById<android.view.View>(R.id.widget_action_downloads))
        assertEquals(android.view.View.VISIBLE, quickRowDefault.visibility)

        val compactOptions = android.os.Bundle().apply {
            putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 56)
        }
        val compactViews = MdjBrowserWidgetProvider.buildRemoteViews(context, compactOptions)
        val compactInflated = compactViews.apply(context, android.widget.FrameLayout(context))
        assertEquals(
            android.view.View.GONE,
            compactInflated.findViewById<android.view.View>(R.id.widget_quick_actions_row).visibility
        )

        // 3. Verify widget launch intents & BrowserViewModel routing for Search, New Tab, Bookmarks, and Downloads
        val searchIntent = MdjBrowserWidgetProvider.createLaunchIntent(
            context,
            MdjBrowserWidgetProvider.ACTION_WIDGET_SEARCH
        )
        assertEquals(
            MdjBrowserWidgetProvider.ACTION_WIDGET_SEARCH,
            searchIntent.getStringExtra(MdjBrowserWidgetProvider.EXTRA_WIDGET_ACTION)
        )

        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        // From a loaded web page, widget Search opens a fresh Home tab and bumps homeSearchFocusNonce
        viewModel.submitAddressInput("https://example.com")
        withTimeout(5_000) { viewModel.uiState.first { !it.activeTab.isHomePage } }
        val initialNonce = viewModel.homeSearchFocusNonce.value
        viewModel.handleWidgetLaunchAction(MdjBrowserWidgetProvider.ACTION_WIDGET_SEARCH)
        assertTrue(viewModel.uiState.value.activeTab.isHomePage)
        assertEquals(initialNonce + 1, viewModel.homeSearchFocusNonce.value)

        // Bookmarks widget action opens Bookmarks overlay
        viewModel.handleWidgetLaunchAction(MdjBrowserWidgetProvider.ACTION_WIDGET_BOOKMARKS)
        assertEquals(BrowserOverlay.BOOKMARKS, viewModel.uiState.value.activeOverlay)

        // Downloads widget action opens built-in Download Manager
        viewModel.handleWidgetLaunchAction(MdjBrowserWidgetProvider.ACTION_WIDGET_DOWNLOADS)
        assertEquals(BrowserOverlay.DOWNLOADS, viewModel.uiState.value.activeOverlay)
        assertEquals(FileExplorerSection.DOWNLOADS, viewModel.fileExplorerState.value.activeSection)

        // New Tab widget action closes overlays and creates a new home tab
        val tabsBefore = viewModel.uiState.value.tabs.size
        viewModel.handleWidgetLaunchAction(MdjBrowserWidgetProvider.ACTION_WIDGET_NEW_TAB)
        assertEquals(BrowserOverlay.NONE, viewModel.uiState.value.activeOverlay)
        assertEquals(tabsBefore + 1, viewModel.uiState.value.tabs.size)
        assertTrue(viewModel.uiState.value.activeTab.isHomePage)
    }

    @Test
    fun downloadRecovery_scenario1_normalSuccessfulDownload(): Unit = runBlocking {
        val payload = ByteArray(128 * 1024) { idx -> ((idx * 31) and 0xFF).toByte() }
        val requestCount = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/archive.bin") { exchange ->
            requestCount.incrementAndGet()
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            exchange.responseHeaders.add("ETag", "\"v1-archive\"")
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { out ->
                out.write(payload)
            }
        }
        server.start()

        val targetDir = File(context.filesDir, "dl_test_s1_${System.nanoTime()}").apply { mkdirs() }
        try {
            val viewModel = createViewModel()
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
            val coordinator = MdjDownloadCoordinator.getInstance(context)
            coordinator.foregroundServiceEnabled = false
            coordinator.connectivityMonitor.setTestOnlineOverride(true)

            val url = "http://127.0.0.1:${server.address.port}/archive.bin"
            val req = DownloadRequest(
                url = url,
                userAgent = "MDJ-Test",
                contentDisposition = "",
                mimeType = "application/octet-stream",
                fileName = "archive.bin"
            )
            val id = viewModel.enqueueManagedDirectDirectoryDownload(req, targetDir.absolutePath, "TestDir")

            val completed = withTimeout(10_000) {
                viewModel.downloadTransfers
                    .first { list ->
                        list.firstOrNull { it.id == id }?.status == DownloadTransferStatus.COMPLETED
                    }
                    .first { it.id == id }
            }

            assertEquals(1, requestCount.get())
            assertEquals(payload.size.toLong(), completed.totalBytes)
            assertEquals(payload.size.toLong(), completed.downloadedBytes)
            assertEquals(0, completed.retryAttempt)

            val files = targetDir.listFiles()?.filter { it.isFile }.orEmpty()
            assertEquals(1, files.size)
            assertEquals("archive.bin", files.first().name)
            assertTrue(files.first().readBytes().contentEquals(payload))

            val records = withTimeout(5_000) {
                viewModel.downloadRecords.first { list -> list.any { it.fileName == "archive.bin" } }
            }
            assertTrue(records.any { it.sizeBytes == payload.size.toLong() && it.sourceUrl == url })
        } finally {
            server.stop(0)
            targetDir.deleteRecursively()
        }
    }

    @Test
    fun downloadRecovery_scenarios2And3_connectionLostAndRestoredResumesFromPartialBytes(): Unit = runBlocking {
        val payload = ByteArray(96 * 1024) { idx -> ((idx * 17 + 5) and 0xFF).toByte() }
        val firstChunkSize = 32 * 1024
        val receivedRangeHeader = java.util.concurrent.atomic.AtomicReference<String?>(null)
        val firstAttemptWritten = CountDownLatch(1)
        val attemptNum = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/resumable.zip") { exchange ->
            val currentAttempt = attemptNum.incrementAndGet()
            val range = exchange.requestHeaders.getFirst("Range")
            if (currentAttempt == 1) {
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.responseHeaders.add("ETag", "\"resumable-v1\"")
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { out ->
                    out.write(payload, 0, firstChunkSize)
                    out.flush()
                    firstAttemptWritten.countDown()
                    // Keep stream open briefly so connectivity drop disconnects cleanly
                    Thread.sleep(600)
                }
            } else {
                receivedRangeHeader.set(range)
                val start = range
                    ?.removePrefix("bytes=")
                    ?.substringBefore('-')
                    ?.toIntOrNull()
                    ?: 0
                val remaining = payload.size - start
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.responseHeaders.add("ETag", "\"resumable-v1\"")
                exchange.responseHeaders.add("Content-Range", "bytes $start-${payload.size - 1}/${payload.size}")
                exchange.sendResponseHeaders(206, remaining.toLong())
                exchange.responseBody.use { out ->
                    out.write(payload, start, remaining)
                }
            }
        }
        server.start()

        val targetDir = File(context.filesDir, "dl_test_s23_${System.nanoTime()}").apply { mkdirs() }
        try {
            val viewModel = createViewModel()
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
            val coordinator = MdjDownloadCoordinator.getInstance(context)
            coordinator.foregroundServiceEnabled = false
            coordinator.retryDelaysMs = longArrayOf(60L, 90L, 120L)
            coordinator.connectivityMonitor.setTestOnlineOverride(true)

            val observedStatuses = java.util.Collections.synchronizedList(mutableListOf<DownloadTransferStatus>())
            val statusWatcher = async(Dispatchers.Unconfined) {
                viewModel.downloadTransfers.collect { list ->
                    list.firstOrNull()?.let { observedStatuses.add(it.status) }
                }
            }

            val req = DownloadRequest(
                url = "http://127.0.0.1:${server.address.port}/resumable.zip",
                userAgent = "MDJ-Test",
                contentDisposition = "",
                mimeType = "application/zip",
                fileName = "resumable.zip"
            )
            val id = viewModel.enqueueManagedDirectDirectoryDownload(req, targetDir.absolutePath, "TestDir")

            assertTrue(firstAttemptWritten.await(5, TimeUnit.SECONDS))
            // Allow flush to disk before dropping connection
            kotlinx.coroutines.delay(80)
            coordinator.connectivityMonitor.setTestOnlineOverride(false)

            // Scenario 2: Lost connection suspends safely in WAITING_FOR_CONNECTION and preserves partial bytes
            val waitingState = withTimeout(5_000) {
                viewModel.downloadTransfers
                    .first { list ->
                        list.firstOrNull { it.id == id }?.status == DownloadTransferStatus.WAITING_FOR_CONNECTION
                    }
                    .first { it.id == id }
            }
            assertTrue(waitingState.downloadedBytes >= firstChunkSize.toLong())
            assertTrue(waitingState.downloadedBytes < payload.size.toLong())
            val partialFile = File(targetDir, "resumable.zip")
            assertTrue(partialFile.exists())
            val partialSizeBeforeResume = partialFile.length()
            assertTrue(partialSizeBeforeResume >= firstChunkSize.toLong())

            // Scenario 3: Connection restored before retry limit -> Retrying -> resumes via 206 -> Completed
            coordinator.connectivityMonitor.setTestOnlineOverride(true)
            val completedState = withTimeout(10_000) {
                viewModel.downloadTransfers
                    .first { list ->
                        list.firstOrNull { it.id == id }?.status == DownloadTransferStatus.COMPLETED
                    }
                    .first { it.id == id }
            }
            statusWatcher.cancel()

            assertTrue(
                "Expected WAITING_FOR_CONNECTION and RETRYING transitions: $observedStatuses",
                observedStatuses.contains(DownloadTransferStatus.WAITING_FOR_CONNECTION) &&
                    observedStatuses.contains(DownloadTransferStatus.RETRYING)
            )
            assertEquals("bytes=$partialSizeBeforeResume-", receivedRangeHeader.get())
            assertEquals(1, completedState.retryAttempt)
            assertEquals(payload.size.toLong(), completedState.downloadedBytes)
            assertEquals(payload.size.toLong(), completedState.totalBytes)

            val files = targetDir.listFiles()?.filter { it.isFile }.orEmpty()
            assertEquals("No duplicate files should exist after resume", 1, files.size)
            assertTrue("Assembled file must match exact server bytes", partialFile.readBytes().contentEquals(payload))
        } finally {
            server.stop(0)
            targetDir.deleteRecursively()
        }
    }

    @Test
    fun downloadRecovery_scenarios4And5_threeFailedRetriesAndManualRetryRecovery(): Unit = runBlocking {
        Shadows.shadowOf(context.applicationContext as android.app.Application)
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)

        val payload = ByteArray(48 * 1024) { idx -> ((idx * 13 + 3) and 0xFF).toByte() }
        val firstChunkSize = 16 * 1024
        val serverHealthy = AtomicBoolean(false)
        val totalRequests = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/flaky.dat") { exchange ->
            val count = totalRequests.incrementAndGet()
            val range = exchange.requestHeaders.getFirst("Range")
            if (!serverHealthy.get()) {
                if (count == 1) {
                    // Initial attempt delivers partial bytes then drops connection mid-stream (EOF before Content-Length)
                    exchange.responseHeaders.add("Accept-Ranges", "bytes")
                    exchange.responseHeaders.add("ETag", "\"flaky-v1\"")
                    exchange.sendResponseHeaders(200, payload.size.toLong())
                    exchange.responseBody.use { out ->
                        out.write(payload, 0, firstChunkSize)
                        out.flush()
                    }
                } else {
                    // 3 automatic retries hit temporary 503 outage
                    exchange.sendResponseHeaders(503, -1)
                    exchange.close()
                }
            } else {
                val start = range?.removePrefix("bytes=")?.substringBefore('-')?.toIntOrNull() ?: 0
                val remaining = payload.size - start
                exchange.responseHeaders.add("Accept-Ranges", "bytes")
                exchange.responseHeaders.add("ETag", "\"flaky-v1\"")
                exchange.responseHeaders.add("Content-Range", "bytes $start-${payload.size - 1}/${payload.size}")
                exchange.sendResponseHeaders(206, remaining.toLong())
                exchange.responseBody.use { out ->
                    out.write(payload, start, remaining)
                }
            }
        }
        server.start()

        val targetDir = File(context.filesDir, "dl_test_s45_${System.nanoTime()}").apply { mkdirs() }
        try {
            val viewModel = createViewModel()
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
            val coordinator = MdjDownloadCoordinator.getInstance(context)
            coordinator.foregroundServiceEnabled = false
            coordinator.retryDelaysMs = longArrayOf(25L, 35L, 45L)
            coordinator.connectivityMonitor.setTestOnlineOverride(true)

            val observedRetryAttempts = java.util.Collections.synchronizedList(mutableListOf<Int>())
            val watcher = async(Dispatchers.Unconfined) {
                viewModel.downloadTransfers.collect { list ->
                    list.firstOrNull()?.let {
                        if (it.status == DownloadTransferStatus.RETRYING) {
                            observedRetryAttempts.add(it.retryAttempt)
                        }
                    }
                }
            }

            val req = DownloadRequest(
                url = "http://127.0.0.1:${server.address.port}/flaky.dat",
                userAgent = "MDJ-Test",
                contentDisposition = "",
                mimeType = "application/octet-stream",
                fileName = "flaky.dat"
            )
            val id = viewModel.enqueueManagedDirectDirectoryDownload(req, targetDir.absolutePath, "TestDir")

            // Scenario 4: Initial attempt + 3 failed retries -> FAILED with exact message & preserved progress
            val failedState = withTimeout(10_000) {
                viewModel.downloadTransfers
                    .first { list ->
                        list.firstOrNull { it.id == id }?.status == DownloadTransferStatus.FAILED
                    }
                    .first { it.id == id }
            }
            watcher.cancel()

            assertEquals(4, totalRequests.get()) // 1 initial + 3 retries
            assertTrue(observedRetryAttempts.containsAll(listOf(1, 2, 3)))
            assertEquals(3, failedState.retryAttempt)
            assertEquals(
                DownloadRecoveryPolicy.FAILURE_AFTER_RETRIES_MESSAGE,
                failedState.errorMessage
            )
            assertEquals(firstChunkSize.toLong(), failedState.downloadedBytes)
            assertEquals(payload.size.toLong(), failedState.totalBytes)

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val postedNotifications = Shadows.shadowOf(nm).allNotifications
            assertTrue(
                "Expected failure notification after 3 automatic retry attempts",
                postedNotifications.any { notif ->
                    notif.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)
                        ?.toString()
                        ?.contains(DownloadRecoveryPolicy.FAILURE_AFTER_RETRIES_MESSAGE) == true
                }
            )

            // Verify Compose Download Manager UI displays exact failure message + Manual Retry button
            val customPool = BrowserWebViewPool(
                activityContext = context,
                callbacks = object : WebViewCallbacks {
                    override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                    override fun onProgressChanged(tabId: String, progress: Float) {}
                    override fun onTitleReceived(tabId: String, title: String) {}
                    override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                    override fun onPageError(tabId: String, error: WebPageError) {}
                    override fun onDownloadRequested(request: DownloadRequest) {}
                    override fun onShowFileChooser(
                        filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                        acceptTypes: Array<String>,
                        allowMultiple: Boolean
                    ): Boolean = false
                    override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                    override fun onBlockedScheme(message: String) {}
                    override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                    override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                    override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                    override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
                }
            )
            composeTestRule.setContent {
                MdjMiniBrowserTheme {
                    BrowserScreen(
                        viewModel = viewModel,
                        webViewPool = customPool,
                        snackbarHostState = SnackbarHostState(),
                        onOpenSystemDownloads = {}
                    )
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("download_progress_banner").assertIsDisplayed()
            composeTestRule.onNodeWithText("Download failed after 3 automatic retry attempts.", substring = true)
                .assertIsDisplayed()
            composeTestRule.onNodeWithTag("download_banner_retry").assertIsDisplayed()

            // Scenario 5: Manual retry after failure resumes partial file cleanly and finishes COMPLETED
            serverHealthy.set(true)
            composeTestRule.onNodeWithTag("download_banner_retry").performClick()

            val recoveredState = withTimeout(10_000) {
                viewModel.downloadTransfers
                    .first { list ->
                        list.firstOrNull { it.id == id }?.status == DownloadTransferStatus.COMPLETED
                    }
                    .first { it.id == id }
            }
            assertEquals(1, viewModel.downloadTransfers.value.count { it.id == id })
            assertEquals(payload.size.toLong(), recoveredState.downloadedBytes)
            assertEquals(0, recoveredState.retryAttempt)

            val files = targetDir.listFiles()?.filter { it.isFile }.orEmpty()
            assertEquals(1, files.size)
            assertTrue(files.first().readBytes().contentEquals(payload))
            customPool.destroyAll()
        } finally {
            server.stop(0)
            targetDir.deleteRecursively()
        }
    }

    @Test
    fun downloadRecovery_scenario6_nonResumableServerRestartsCleanlyWithoutCorruptionOrDuplicates(): Unit = runBlocking {
        val payload = ByteArray(40 * 1024) { idx -> ((idx * 7 + 11) and 0xFF).toByte() }
        val attemptNum = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/no_range.dat") { exchange ->
            val currentAttempt = attemptNum.incrementAndGet()
            exchange.responseHeaders.add("Accept-Ranges", "none")
            if (currentAttempt == 1) {
                // Drops halfway through first response
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { out ->
                    out.write(payload, 0, 12_000)
                    out.flush()
                }
            } else {
                // Ignores Range header completely and serves 200 OK full payload from byte 0
                exchange.sendResponseHeaders(200, payload.size.toLong())
                exchange.responseBody.use { out ->
                    out.write(payload)
                }
            }
        }
        server.start()

        val targetDir = File(context.filesDir, "dl_test_s6_${System.nanoTime()}").apply { mkdirs() }
        try {
            val viewModel = createViewModel()
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
            val coordinator = MdjDownloadCoordinator.getInstance(context)
            coordinator.foregroundServiceEnabled = false
            coordinator.retryDelaysMs = longArrayOf(25L, 50L, 75L)
            coordinator.connectivityMonitor.setTestOnlineOverride(true)

            val req = DownloadRequest(
                url = "http://127.0.0.1:${server.address.port}/no_range.dat",
                userAgent = "MDJ-Test",
                contentDisposition = "",
                mimeType = "application/octet-stream",
                fileName = "no_range.dat"
            )
            val id = viewModel.enqueueManagedDirectDirectoryDownload(req, targetDir.absolutePath, "TestDir")

            val completed = withTimeout(10_000) {
                viewModel.downloadTransfers
                    .first { list ->
                        list.firstOrNull { it.id == id }?.status == DownloadTransferStatus.COMPLETED
                    }
                    .first { it.id == id }
            }

            assertEquals(2, attemptNum.get())
            assertEquals(payload.size.toLong(), completed.totalBytes)
            assertFalse(completed.canResumePartial)

            val files = targetDir.listFiles()?.filter { it.isFile }.orEmpty()
            assertEquals("Must overwrite partial file without duplicate", 1, files.size)
            assertEquals("no_range.dat", files.first().name)
            assertEquals("Must truncate before full restart (no 12000 + 40960 corruption)", payload.size.toLong(), files.first().length())
            assertTrue(files.first().readBytes().contentEquals(payload))
        } finally {
            server.stop(0)
            targetDir.deleteRecursively()
        }
    }

    @Test
    fun downloadRecovery_scenario7_backgroundedAppCompletesAndPermanentErrorStopsImmediately(): Unit = runBlocking {
        val payload = ByteArray(64 * 1024) { idx -> ((idx * 19 + 1) and 0xFF).toByte() }
        val allowFinishStream = CountDownLatch(1)
        val firstChunkSent = CountDownLatch(1)
        val missingHits = AtomicInteger(0)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/background_video.mp4") { exchange ->
            exchange.responseHeaders.add("Accept-Ranges", "bytes")
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { out ->
                out.write(payload, 0, 16_384)
                out.flush()
                firstChunkSent.countDown()
                allowFinishStream.await(5, TimeUnit.SECONDS)
                out.write(payload, 16_384, payload.size - 16_384)
            }
        }
        server.createContext("/missing.pdf") { exchange ->
            missingHits.incrementAndGet()
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
        }
        server.start()

        val targetDir = File(context.filesDir, "dl_test_s7_${System.nanoTime()}").apply { mkdirs() }
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val activity = controller.get()
            val coordinator = MdjDownloadCoordinator.getInstance(context)
            coordinator.foregroundServiceEnabled = true
            coordinator.retryDelaysMs = longArrayOf(25L, 50L, 75L)
            coordinator.connectivityMonitor.setTestOnlineOverride(true)

            val dlId = coordinator.enqueueDirectDirectory(
                request = DownloadRequest(
                    url = "http://127.0.0.1:${server.address.port}/background_video.mp4",
                    userAgent = "MDJ-Test",
                    contentDisposition = "",
                    mimeType = "video/mp4",
                    fileName = "background_video.mp4"
                ),
                directoryPath = targetDir.absolutePath,
                folderLabel = "TestDir"
            )

            assertTrue(firstChunkSent.await(5, TimeUnit.SECONDS))
            val startedService = Shadows.shadowOf(activity).nextStartedService
            assertNotNull("Expected MdjDownloadService foreground sync intent", startedService)

            // Send app to background while download is in progress
            controller.pause().stop()

            // Allow download to finish while Activity is stopped in background
            allowFinishStream.countDown()
            val completedInBg = withTimeout(10_000) {
                coordinator.transfers
                    .first { list ->
                        list.firstOrNull { it.id == dlId }?.status == DownloadTransferStatus.COMPLETED
                    }
                    .first { it.id == dlId }
            }
            assertEquals(payload.size.toLong(), completedInBg.downloadedBytes)
            assertTrue(File(targetDir, "background_video.mp4").readBytes().contentEquals(payload))

            // Return app to foreground cleanly
            controller.start().resume()
            assertEquals(
                DownloadTransferStatus.COMPLETED,
                coordinator.transfers.value.first { it.id == dlId }.status
            )

            // Permanent HTTP 404 must fail immediately on attempt 1 without wasting 3 auto-retries
            val missingId = coordinator.enqueueDirectDirectory(
                request = DownloadRequest(
                    url = "http://127.0.0.1:${server.address.port}/missing.pdf",
                    userAgent = "MDJ-Test",
                    contentDisposition = "",
                    mimeType = "application/pdf",
                    fileName = "missing.pdf"
                ),
                directoryPath = targetDir.absolutePath,
                folderLabel = "TestDir"
            )
            val missingState = withTimeout(5_000) {
                coordinator.transfers
                    .first { list ->
                        list.firstOrNull { it.id == missingId }?.status == DownloadTransferStatus.FAILED
                    }
                    .first { it.id == missingId }
            }
            assertEquals(1, missingHits.get())
            assertEquals(0, missingState.retryAttempt)
        } finally {
            runCatching { controller.pause().stop().destroy() }
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            server.stop(0)
            targetDir.deleteRecursively()
        }
    }

    @Test
    fun `mobile and desktop user-agent derivation and WebView settings apply cleanly`() {
        val sampleDefaultUa =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP1A; wv) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Version/4.0 Chrome/133.0.6943.89 Mobile Safari/537.36"

        val mobileUa = BrowserUserAgentPolicy.resolveMobileUserAgent(sampleDefaultUa)
        assertFalse("Mobile UA must strip embedded '; wv' token", mobileUa.contains("; wv"))
        assertFalse("Mobile UA must strip 'Version/4.0'", mobileUa.contains("Version/4.0"))
        assertTrue("Mobile UA must keep Mobile token", mobileUa.contains("Mobile Safari/537.36"))
        assertTrue("Mobile UA must keep engine Chrome version", mobileUa.contains("Chrome/133.0.6943.89"))

        val desktopUa = BrowserUserAgentPolicy.resolveDesktopUserAgent(sampleDefaultUa)
        assertTrue("Desktop UA must identify X11 Linux x86_64 desktop", desktopUa.contains("X11; Linux x86_64"))
        assertFalse("Desktop UA must not contain Android", desktopUa.contains("Android"))
        assertFalse("Desktop UA must not contain Mobile", desktopUa.contains("Mobile"))
        assertTrue("Desktop UA must preserve real WebView Chrome version", desktopUa.contains("Chrome/133.0.6943.89"))

        val noOpCallbacks = object : WebViewCallbacks {
            override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
            override fun onProgressChanged(tabId: String, progress: Float) {}
            override fun onTitleReceived(tabId: String, title: String) {}
            override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
            override fun onPageError(tabId: String, error: WebPageError) {}
            override fun onDownloadRequested(request: DownloadRequest) {}
            override fun onShowFileChooser(
                filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                acceptTypes: Array<String>,
                allowMultiple: Boolean
            ): Boolean = false
            override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
            override fun onBlockedScheme(message: String) {}
            override fun onAdBlocked(tabId: String, blockedUrl: String) {}
            override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
            override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
            override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
        }

        val pool = BrowserWebViewPool(context, noOpCallbacks)
        val tabId = "tab-ua-test"
        val webView = pool.getOrCreateWebView(tabId, initialUrlToLoad = null, isDesktopMode = false)
        assertFalse(pool.isTabDesktopMode(tabId))
        assertTrue(webView.settings.javaScriptEnabled)
        assertTrue(webView.settings.domStorageEnabled)
        assertTrue(webView.settings.useWideViewPort)
        assertTrue(webView.settings.loadWithOverviewMode)
        assertTrue(webView.settings.builtInZoomControls)
        assertTrue(webView.settings.userAgentString.contains("Mobile"))

        pool.applyTabDesktopMode(tabId, isDesktopMode = true, reloadIfActive = false)
        assertTrue(pool.isTabDesktopMode(tabId))
        assertTrue(webView.settings.userAgentString.contains("X11; Linux x86_64"))
        assertFalse(webView.settings.userAgentString.contains("Mobile"))
        assertTrue(webView.settings.useWideViewPort)
        assertTrue(webView.settings.loadWithOverviewMode)
        assertTrue(webView.settings.javaScriptEnabled)
        pool.destroyAll()
    }

    @Test
    fun `quick toggle preserves URL, bookmarks, history, and per-tab modes across tabs`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val emittedCommands = mutableListOf<BrowserCommand>()
        val collectJob = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.collect { emittedCommands += it }
        }

        val targetUrl = "https://example.org/docs/guide?page=2"
        viewModel.openUrlInActiveTab(targetUrl)
        viewModel.onWebPageFinished("tab-1", targetUrl, "Guide", false, false) // ensures bookmark/history flow active
        val tab1Id = viewModel.uiState.value.activeTabId
        viewModel.onWebPageFinished(tab1Id, targetUrl, "Guide", false, false)
        viewModel.toggleCurrentBookmark()
        viewModel.openUrlInNewTab("https://news.ycombinator.com/")
        val tab2Id = viewModel.uiState.value.activeTabId
        assertEquals(2, viewModel.uiState.value.tabs.size)

        // Switch back to Tab 1 and toggle Desktop View via quick switch
        viewModel.switchTab(tab1Id)
        assertFalse(viewModel.uiState.value.isActiveTabDesktop)
        viewModel.toggleCurrentTabDesktopMode()

        assertTrue(viewModel.uiState.value.isActiveTabDesktop)
        assertEquals(targetUrl, viewModel.uiState.value.activeTab.url)
        assertEquals(2, viewModel.uiState.value.tabs.size)
        val savedBookmarks = withTimeout(5_000) { viewModel.bookmarks.first { it.isNotEmpty() } }
        assertEquals(1, savedBookmarks.size)
        val savedHistory = withTimeout(5_000) { viewModel.history.first { list -> list.any { it.url == targetUrl } } }
        assertTrue(savedHistory.any { it.url == targetUrl })

        kotlinx.coroutines.yield()
        val applyDesktopCmd = emittedCommands.filterIsInstance<BrowserCommand.ApplyTabDesktopMode>()
            .lastOrNull()
        assertNotNull(applyDesktopCmd)
        assertEquals(tab1Id, applyDesktopCmd!!.tabId)
        assertTrue(applyDesktopCmd.isDesktopMode)
        assertTrue(applyDesktopCmd.reload)

        // Tab 2 stays Mobile while Tab 1 keeps Desktop
        viewModel.switchTab(tab2Id)
        assertFalse("Tab 2 should remain Mobile", viewModel.uiState.value.isActiveTabDesktop)
        viewModel.switchTab(tab1Id)
        assertTrue("Tab 1 should retain Desktop override", viewModel.uiState.value.isActiveTabDesktop)

        collectJob.cancel()
    }

    @Test
    fun `automatic mode adapts on screen size changes and respects manual override`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val emittedCommands = mutableListOf<BrowserCommand>()
        val collectJob = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.collect { emittedCommands += it }
        }

        viewModel.updateAutoViewportWide(false)
        viewModel.openUrlInActiveTab("https://developer.mozilla.org/")
        val tabId = viewModel.uiState.value.activeTabId
        assertFalse("Compact viewport starts in Mobile mode under Automatic", viewModel.uiState.value.isActiveTabDesktop)

        // Unfold / landscape wide viewport -> switches automatically to Desktop and reloads
        viewModel.updateAutoViewportWide(true)
        assertTrue("Wide viewport resolves to Desktop under Automatic", viewModel.uiState.value.isActiveTabDesktop)
        kotlinx.coroutines.yield()
        val autoSwitchCmd = emittedCommands.filterIsInstance<BrowserCommand.ApplyTabDesktopMode>().last()
        assertEquals(tabId, autoSwitchCmd.tabId)
        assertTrue(autoSwitchCmd.isDesktopMode)
        assertTrue(autoSwitchCmd.reload)

        // User manually overrides wide tab to Mobile; resizing viewport must preserve manual override
        viewModel.toggleCurrentTabDesktopMode()
        assertFalse(viewModel.uiState.value.isActiveTabDesktop)
        viewModel.updateAutoViewportWide(false)
        viewModel.updateAutoViewportWide(true)
        assertFalse("Manual per-tab Mobile override must survive viewport resize", viewModel.uiState.value.isActiveTabDesktop)

        collectJob.cancel()
    }

    @Test
    fun `browsing mode setting applies to new tabs, persists across restart, and preserves tabs in migration 5 to 6`() = runBlocking<Unit> {
        // 1. Verify MIGRATION_5_6 upgrades v5 tab_sessions cleanly without losing rows
        val migDbName = "mig_5_6_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(migDbName)
        dbFile.parentFile?.mkdirs()
        val sqlite = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS bookmarks (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, " +
                "createdAt INTEGER NOT NULL, isProtected INTEGER NOT NULL DEFAULT 0)"
        )
        sqlite.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bookmarks_url ON bookmarks (url)")
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS history (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, " +
                "visitedAt INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS tab_sessions (" +
                "id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, " +
                "isHomePage INTEGER NOT NULL, position INTEGER NOT NULL, updatedAt INTEGER NOT NULL)"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS quick_shortcuts (" +
                "id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, " +
                "badgeText TEXT NOT NULL, accentHex INTEGER NOT NULL, position INTEGER NOT NULL, " +
                "actionType TEXT NOT NULL DEFAULT 'OPEN_URL')"
        )
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS saved_credentials (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, host TEXT NOT NULL, " +
                "registrableDomain TEXT NOT NULL, originUrl TEXT NOT NULL, username TEXT NOT NULL, " +
                "encryptedPassword TEXT NOT NULL, iv TEXT NOT NULL, isHttps INTEGER NOT NULL DEFAULT 1, " +
                "createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, lastUsedAt INTEGER NOT NULL)"
        )
        sqlite.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_saved_credentials_host_username ON saved_credentials (host, username)")
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS index_saved_credentials_registrableDomain ON saved_credentials (registrableDomain)")
        sqlite.execSQL(
            "CREATE TABLE IF NOT EXISTS downloads (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, fileName TEXT NOT NULL, mimeType TEXT NOT NULL, " +
                "sizeBytes INTEGER NOT NULL, folderLabel TEXT NOT NULL, folderPath TEXT NOT NULL DEFAULT '', " +
                "fileUriString TEXT NOT NULL, sourceUrl TEXT NOT NULL DEFAULT '', downloadedAt INTEGER NOT NULL)"
        )
        sqlite.execSQL("CREATE INDEX IF NOT EXISTS index_downloads_downloadedAt ON downloads (downloadedAt)")
        sqlite.execSQL(
            "INSERT INTO tab_sessions (id, title, url, isHomePage, position, updatedAt) " +
                "VALUES ('legacy-1', 'Wikipedia', 'https://en.wikipedia.org', 0, 0, 123456)"
        )
        sqlite.version = 5
        sqlite.close()

        val upgradedDb = Room.databaseBuilder(context, BrowserDatabase::class.java, migDbName)
            .allowMainThreadQueries()
            .addMigrations(
                BrowserDatabase.MIGRATION_5_6,
                BrowserDatabase.MIGRATION_6_7
            )
            .build()
        val upgradedRows = upgradedDb.tabSessionDao().getAllSync()
        assertEquals(1, upgradedRows.size)
        assertEquals("https://en.wikipedia.org", upgradedRows.first().url)
        assertNull(upgradedRows.first().browsingModeOverride)
        upgradedDb.close()
        dbFile.delete()

        // 2. Verify DataStore + Room persistence across ViewModel restart
        val vm1 = createViewModel()
        withTimeout(5_000) { vm1.uiState.first { it.isInitialized } }

        vm1.setBrowsingViewMode(BrowsingViewMode.DESKTOP)
        assertEquals(BrowsingViewMode.DESKTOP, vm1.uiState.value.browsingViewMode)

        // Newly opened tab inherits DESKTOP default
        vm1.openUrlInNewTab("https://github.com/trending")
        val desktopNewTabId = vm1.uiState.value.activeTabId
        assertTrue(vm1.uiState.value.isActiveTabDesktop)

        // Open another tab and override it manually to Mobile
        vm1.openUrlInNewTab("https://example.com/")
        val overriddenMobileTabId = vm1.uiState.value.activeTabId
        vm1.toggleCurrentTabDesktopMode()
        assertFalse(vm1.uiState.value.isActiveTabDesktop)

        // Confirm DataStore & Room persistence flushed before restarting ViewModel
        withTimeout(5_000) {
            repository.browsingViewMode.first { it == BrowsingViewMode.DESKTOP }
        }
        kotlinx.coroutines.delay(50)

        // Restart BrowserViewModel backed by the same repository
        val vm2 = createViewModel()
        withTimeout(5_000) { vm2.uiState.first { it.isInitialized } }

        assertEquals(BrowsingViewMode.DESKTOP, vm2.uiState.value.browsingViewMode)
        val restoredTabA = vm2.uiState.value.tabs.first { it.id == desktopNewTabId }
        val restoredTabB = vm2.uiState.value.tabs.first { it.id == overriddenMobileTabId }
        assertTrue("Restored tab following global DESKTOP must stay Desktop", vm2.uiState.value.isTabDesktop(restoredTabA))
        assertFalse("Restored tab with per-tab Mobile override must stay Mobile", vm2.uiState.value.isTabDesktop(restoredTabB))
    }

    @Test
    fun `compose UI quick switch, menu settings, and tab switcher badge work end to end`() {
        val viewModel = createViewModel()
        runBlocking {
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
        }
        val pool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        try {
            viewModel.openUrlInActiveTab("https://en.wikipedia.org/wiki/Android")
            val activeTabId = viewModel.uiState.value.activeTabId

            composeTestRule.setContent {
                MdjMiniBrowserTheme(themeMode = ThemeMode.DARK) {
                    BrowserScreen(
                        viewModel = viewModel,
                        webViewPool = pool,
                        snackbarHostState = remember { SnackbarHostState() },
                        onOpenSystemDownloads = {}
                    )
                }
            }
            composeTestRule.waitForIdle()

            // Initially Mobile on 412dp phone under Automatic
            composeTestRule.onNodeWithTag("address_view_mode_toggle").assertIsDisplayed()
            composeTestRule.onNodeWithText("Mobile • 0 blocked").assertIsDisplayed()

            // Quick switch toggles to Desktop View cleanly without closing tab or leaving URL
            composeTestRule.onNodeWithTag("address_view_mode_toggle").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("Desktop • 0 blocked").assertIsDisplayed()
            assertTrue(viewModel.uiState.value.isActiveTabDesktop)

            // Expand bottom toolbar first, then verify Tab Switcher displays PC badge on Desktop tab card
            composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertIsDisplayed()
            composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("nav_tabs_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("tab_desktop_badge_$activeTabId", useUnmergedTree = true)
                .assertIsDisplayed()
            composeTestRule.onNodeWithTag("dismiss_tab_switcher").performClick()
            composeTestRule.waitForIdle()

            // Open Browser Menu and select Desktop default setting
            composeTestRule.onNodeWithTag("nav_menu_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("menu_quick_desktop_toggle").assertIsDisplayed()
            composeTestRule.onNodeWithTag("browsing_mode_desktop").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            assertEquals(BrowsingViewMode.DESKTOP, viewModel.uiState.value.browsingViewMode)
        } finally {
            pool.destroyAll()
        }
    }

    @Test
    fun `blobDownload multi-chunk AI Studio ZIP export streams cleanly, preserves contents, and cleans staging`() = runBlocking<Unit> {
        // Build a genuine multi-entry ZIP > 512 KB so it spans >= 3 bridge chunks (256 KB each)
        val binaryBlob = ByteArray(560 * 1024).also { java.util.Random(42L).nextBytes(it) }
        val expectedFiles = linkedMapOf(
            "src/App.tsx" to "export default function App() { return <h1>MDJ AI Studio</h1>; }\n".toByteArray(Charsets.UTF_8),
            "package.json" to """{"name":"aistudio-export","version":"1.0.0"}""".toByteArray(Charsets.UTF_8),
            "assets/weights.bin" to binaryBlob
        )
        val zipBaos = ByteArrayOutputStream()
        ZipOutputStream(zipBaos).use { zos ->
            expectedFiles.forEach { (name, bytes) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        val zipBytes = zipBaos.toByteArray()
        assertTrue("ZIP payload should span multiple 256 KB chunks", zipBytes.size > BlobBridgeScript.CHUNK_SIZE_BYTES * 2)

        val targetDir = File(context.filesDir, "blob_zip_test_${System.nanoTime()}").apply { mkdirs() }
        val stageDir = File(context.cacheDir, "mdj_blob_stage")
        try {
            val viewModel = createViewModel()
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

            val coordinator = MdjDownloadCoordinator.getInstance(context)
            coordinator.foregroundServiceEnabled = false
            // Simulate offline/metered fluctuation: local blob transfer must NOT hang waiting on network
            coordinator.connectivityMonitor.setTestOnlineOverride(false)

            var savedRecordCapture: com.mdj.minibrowser.domain.DownloadTransferState? = null
            coordinator.attachDownloadRecordSaver { savedRecordCapture = it }

            val bridgeToken = SecureBlobBridgeInterface.generateBridgeToken()
            val readyRequests = mutableListOf<DownloadRequest>()
            val bridgeErrors = mutableListOf<String>()
            val bridge = SecureBlobBridgeInterface(
                appContext = context,
                tabId = "tab-aistudio",
                bridgeToken = bridgeToken,
                currentPageUrlProvider = { "https://aistudio.google.com/apps/drive/abc123" },
                onDownloadReady = { readyRequests += it },
                onBlobErrorCallback = { _, _, msg, _ -> bridgeErrors += msg }
            )

            val blobUrl = "blob:https://aistudio.google.com/4b18f6d2-1234-4a5b-8c9d-001122334455"
            val transferId = bridge.beginBlobTransfer(
                token = bridgeToken,
                blobUrl = blobUrl,
                fileName = "ai-studio-project.zip",
                mimeType = "application/zip",
                totalBytes = zipBytes.size.toDouble()
            )
            assertTrue("beginBlobTransfer should issue transfer ID", transferId.isNotBlank())
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue("No bridge errors expected", bridgeErrors.isEmpty())
            assertEquals(1, readyRequests.size)
            val readyReq = readyRequests.first()
            assertEquals("ai-studio-project.zip", readyReq.fileName)
            assertEquals("application/zip", readyReq.mimeType)
            assertEquals(transferId, readyReq.blobTransferId)
            assertEquals("https://aistudio.google.com/apps/drive/abc123", readyReq.refererUrl)

            val downloadId = viewModel.enqueueManagedDirectDirectoryDownload(
                request = readyReq,
                directoryPath = targetDir.absolutePath,
                folderLabel = "AIStudioExports"
            )

            // Pump chunks through @JavascriptInterface bridge
            var offset = 0
            var seq = 0
            while (offset < zipBytes.size) {
                val end = minOf(offset + BlobBridgeScript.CHUNK_SIZE_BYTES, zipBytes.size)
                val chunk = zipBytes.copyOfRange(offset, end)
                val encoded = Base64.encodeToString(chunk, Base64.NO_WRAP)
                assertTrue(
                    "Chunk seq=$seq should be accepted",
                    bridge.appendBlobChunk(bridgeToken, transferId, seq, encoded)
                )
                offset = end
                seq += 1
            }
            assertTrue("Should have sent at least 3 chunks", seq >= 3)
            assertTrue(
                "finishBlobTransfer should verify total bytes and finalize READY state",
                bridge.finishBlobTransfer(bridgeToken, transferId, zipBytes.size.toDouble())
            )

            val completed = withTimeout(10_000) {
                viewModel.downloadTransfers
                    .first { list ->
                        list.firstOrNull { it.id == downloadId }?.status == DownloadTransferStatus.COMPLETED
                    }
                    .first { it.id == downloadId }
            }

            assertEquals("ai-studio-project.zip", completed.fileName)
            assertEquals("application/zip", completed.mimeType)
            assertEquals(zipBytes.size.toLong(), completed.downloadedBytes)
            assertEquals(zipBytes.size.toLong(), completed.totalBytes)
            assertNotNull("Record saver should be invoked on completion", savedRecordCapture)
            assertFalse(
                "Staging session should be released on completion",
                BlobDownloadStagingStore.getInstance(context).hasActiveOrReadySession(transferId)
            )
            assertTrue(
                "No temporary .stage files should remain",
                stageDir.listFiles()?.none { it.name.endsWith(".stage") } ?: true
            )

            val outputFile = File(targetDir, "ai-studio-project.zip")
            assertTrue("Saved ZIP must exist", outputFile.exists())
            assertTrue("Saved ZIP bytes must match exact payload", outputFile.readBytes().contentEquals(zipBytes))

            // Verify saved ZIP opens & decompresses cleanly without corruption
            val extracted = linkedMapOf<String, ByteArray>()
            ZipInputStream(ByteArrayInputStream(outputFile.readBytes())).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    extracted[entry.name] = zis.readBytes()
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            assertEquals(expectedFiles.keys, extracted.keys)
            expectedFiles.forEach { (name, expectedBytes) ->
                assertTrue("ZIP entry $name must be intact", extracted[name]?.contentEquals(expectedBytes) == true)
            }
        } finally {
            targetDir.deleteRecursively()
        }
    }

    @Test
    fun `blobDownload handles JSON, PDF, fallback extension names, internal preview, and prompt cancel cleanup`() = runBlocking<Unit> {
        val targetDir = File(context.filesDir, "blob_formats_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            // 1. Verify filename & MIME resolution when page omits <a download> name for blob: URLs
            assertEquals(
                "download.zip",
                BrowserDownloadHelper.resolveDownloadFileName("blob:https://aistudio.google.com/111", null, "application/zip")
            )
            assertEquals(
                "download.json",
                BrowserDownloadHelper.resolveDownloadFileName("blob:https://aistudio.google.com/222", null, "application/json")
            )
            assertEquals(
                "download.pdf",
                BrowserDownloadHelper.resolveDownloadFileName("blob:https://aistudio.google.com/333", null, "application/pdf")
            )

            val viewModel = createViewModel()
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
            val coordinator = MdjDownloadCoordinator.getInstance(context)
            coordinator.foregroundServiceEnabled = false
            coordinator.connectivityMonitor.setTestOnlineOverride(true)

            val bridgeToken = SecureBlobBridgeInterface.generateBridgeToken()
            val readyRequests = mutableListOf<DownloadRequest>()
            val bridge = SecureBlobBridgeInterface(
                appContext = context,
                tabId = "tab-formats",
                bridgeToken = bridgeToken,
                currentPageUrlProvider = { "https://aistudio.google.com/prompts/new" },
                onDownloadReady = { readyRequests += it },
                onBlobErrorCallback = { _, _, _, _ -> }
            )

            // 2. JSON export -> downloads cleanly & opens via MdjFileExplorerHelper internal preview
            val jsonPayload = """{"project":"mdj-browser","status":"ok","items":[1,2,3]}""".toByteArray(Charsets.UTF_8)
            val jsonTransferId = bridge.beginBlobTransfer(
                token = bridgeToken,
                blobUrl = "blob:https://aistudio.google.com/json-1",
                fileName = "prompt_export.json",
                mimeType = "application/json",
                totalBytes = jsonPayload.size.toDouble()
            )
            assertTrue(jsonTransferId.isNotBlank())
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val jsonReq = readyRequests.last()
            val jsonDlId = viewModel.enqueueManagedDirectDirectoryDownload(jsonReq, targetDir.absolutePath, "Docs")
            assertTrue(
                bridge.appendBlobChunk(
                    bridgeToken,
                    jsonTransferId,
                    0,
                    Base64.encodeToString(jsonPayload, Base64.NO_WRAP)
                )
            )
            assertTrue(bridge.finishBlobTransfer(bridgeToken, jsonTransferId, jsonPayload.size.toDouble()))

            val completedJson = withTimeout(5_000) {
                viewModel.downloadTransfers
                    .first { list -> list.firstOrNull { it.id == jsonDlId }?.status == DownloadTransferStatus.COMPLETED }
                    .first { it.id == jsonDlId }
            }
            val jsonFile = File(targetDir, "prompt_export.json")
            assertTrue(jsonFile.readBytes().contentEquals(jsonPayload))
            val preview = MdjFileExplorerHelper.loadInternalFilePreview(
                context = context,
                fileName = completedJson.fileName,
                uriString = completedJson.savedUriString!!,
                mimeType = completedJson.mimeType,
                sizeBytes = completedJson.totalBytes,
                downloadedAt = completedJson.startedAtMillis,
                folderLabel = completedJson.destinationLabel,
                folderPathOrUri = completedJson.folderPathOrUri
            )
            assertEquals(InternalFileViewerKind.TEXT, preview.viewerKind)
            assertTrue(preview.textContent.orEmpty().contains("\"project\":\"mdj-browser\""))

            // 3. PDF export -> downloads cleanly & preserves PDF header/bytes
            val pdfPayload = "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF".toByteArray(Charsets.UTF_8)
            val pdfTransferId = bridge.beginBlobTransfer(
                token = bridgeToken,
                blobUrl = "blob:https://aistudio.google.com/pdf-1",
                fileName = "summary.pdf",
                mimeType = "application/pdf",
                totalBytes = pdfPayload.size.toDouble()
            )
            assertTrue(pdfTransferId.isNotBlank())
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val pdfReq = readyRequests.last()
            val pdfDlId = viewModel.enqueueManagedDirectDirectoryDownload(pdfReq, targetDir.absolutePath, "Docs")
            assertTrue(
                bridge.appendBlobChunk(
                    bridgeToken,
                    pdfTransferId,
                    0,
                    Base64.encodeToString(pdfPayload, Base64.NO_WRAP)
                )
            )
            assertTrue(bridge.finishBlobTransfer(bridgeToken, pdfTransferId, pdfPayload.size.toDouble()))

            withTimeout(5_000) {
                viewModel.downloadTransfers.first { list ->
                    list.firstOrNull { it.id == pdfDlId }?.status == DownloadTransferStatus.COMPLETED
                }
            }
            assertTrue(File(targetDir, "summary.pdf").readBytes().contentEquals(pdfPayload))

            // 4. Dismissing ASK_FILE_PICKER prompt cancels & deletes staged temporary blob file
            viewModel.setDownloadMode(DownloadMode.ASK_FILE_PICKER)
            withTimeout(5_000) { viewModel.downloadPreferences.first { it.mode == DownloadMode.ASK_FILE_PICKER } }

            val canceledTransferId = bridge.beginBlobTransfer(
                token = bridgeToken,
                blobUrl = "blob:https://aistudio.google.com/canceled-1",
                fileName = "aborted.zip",
                mimeType = "application/zip",
                totalBytes = 128.0
            )
            assertTrue(canceledTransferId.isNotBlank())
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val promptReq = readyRequests.last()
            viewModel.onDownloadRequested(promptReq)
            assertEquals(canceledTransferId, viewModel.pendingDownloadPrompt.value?.blobTransferId)
            assertTrue(BlobDownloadStagingStore.getInstance(context).hasActiveOrReadySession(canceledTransferId))

            viewModel.dismissDownloadPrompt()
            assertNull(viewModel.pendingDownloadPrompt.value)
            assertFalse(
                "Dismissing prompt must release staged blob session",
                BlobDownloadStagingStore.getInstance(context).hasActiveOrReadySession(canceledTransferId)
            )
        } finally {
            targetDir.deleteRecursively()
        }
    }

    @Test
    fun `blobDownload enforces bridge security checks, handles interruptions cleanly, and preserves HTTP downloads`() = runBlocking<Unit> {
        val targetDir = File(context.filesDir, "blob_sec_test_${System.nanoTime()}").apply { mkdirs() }
        val httpPayload = ByteArray(32 * 1024) { idx -> ((idx * 11 + 7) and 0xFF).toByte() }
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/ordinary.zip") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/zip")
            exchange.sendResponseHeaders(200, httpPayload.size.toLong())
            exchange.responseBody.use { it.write(httpPayload) }
        }
        server.start()

        try {
            val viewModel = createViewModel()
            withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
            val coordinator = MdjDownloadCoordinator.getInstance(context)
            coordinator.foregroundServiceEnabled = false
            coordinator.connectivityMonitor.setTestOnlineOverride(true)

            var currentPageUrl = "https://aistudio.google.com/"
            val bridgeToken = SecureBlobBridgeInterface.generateBridgeToken()
            val readyRequests = mutableListOf<DownloadRequest>()
            val reportedErrors = mutableListOf<String>()
            val bridge = SecureBlobBridgeInterface(
                appContext = context,
                tabId = "tab-sec",
                bridgeToken = bridgeToken,
                currentPageUrlProvider = { currentPageUrl },
                onDownloadReady = { readyRequests += it },
                onBlobErrorCallback = { name, mime, msg, url ->
                    reportedErrors += msg
                    viewModel.onBlobDownloadFailed(name, mime, msg, url)
                }
            )

            // 1. Bridge rejects wrong/missing token, untrusted origins, and non-blob/data schemes
            assertEquals(
                "",
                bridge.beginBlobTransfer("forged-token", "blob:https://aistudio.google.com/x", "a.zip", "application/zip", 10.0)
            )
            assertEquals(
                "",
                bridge.beginBlobTransfer(bridgeToken, "file:///etc/passwd", "passwd.txt", "text/plain", 10.0)
            )
            assertEquals(
                "",
                bridge.beginBlobTransfer(bridgeToken, "javascript:alert(1)", "x.txt", "text/plain", 10.0)
            )
            currentPageUrl = "about:blank"
            assertEquals(
                "",
                bridge.beginBlobTransfer(bridgeToken, "blob:https://aistudio.google.com/x", "a.zip", "application/zip", 10.0)
            )
            currentPageUrl = "https://aistudio.google.com/"
            assertTrue(readyRequests.isEmpty())

            // 2. Out-of-order chunk fails session and blocks forged append attempts
            val oooId = bridge.beginBlobTransfer(
                bridgeToken,
                "blob:https://aistudio.google.com/ooo",
                "bad.zip",
                "application/zip",
                20.0
            )
            assertTrue(oooId.isNotBlank())
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertFalse(bridge.appendBlobChunk("wrong-token", oooId, 0, "YWJj"))
            assertFalse("Out-of-order seq=1 before seq=0 must fail", bridge.appendBlobChunk(bridgeToken, oooId, 1, "YWJj"))
            assertFalse(BlobDownloadStagingStore.getInstance(context).hasActiveOrReadySession(oooId))

            // Clean up oooId's queued request without downloading it
            readyRequests.clear()

            // 3. Mid-transfer failBlobTransfer fails permanently (without 3 wasted network retries) & avoids corrupt files
            val interruptedId = bridge.beginBlobTransfer(
                bridgeToken,
                "blob:https://aistudio.google.com/interrupted",
                "broken-export.zip",
                "application/zip",
                1024.0
            )
            assertTrue(interruptedId.isNotBlank())
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val interruptedReq = readyRequests.last()
            val dlId = viewModel.enqueueManagedDirectDirectoryDownload(interruptedReq, targetDir.absolutePath, "Docs")

            assertTrue(bridge.appendBlobChunk(bridgeToken, interruptedId, 0, Base64.encodeToString(ByteArray(64), Base64.NO_WRAP)))
            bridge.failBlobTransfer(bridgeToken, interruptedId, "Unable to fetch blob download from page.")

            val failedTransfer = withTimeout(5_000) {
                viewModel.downloadTransfers
                    .first { list -> list.firstOrNull { it.id == dlId }?.status == DownloadTransferStatus.FAILED }
                    .first { it.id == dlId }
            }
            assertEquals(0, failedTransfer.retryAttempt)
            assertEquals("Unable to fetch blob download from page.", failedTransfer.errorMessage)
            assertFalse("Corrupted partial file must not remain", File(targetDir, "broken-export.zip").exists())
            assertTrue(
                DownloadRecoveryPolicy.classifyFailure(
                    com.mdj.minibrowser.download.BlobTransferException("Unable to fetch blob download from page."),
                    isNetworkOnline = true
                ) is DownloadFailureClassification.Permanent
            )

            // Retry on expired blob notifies helpful re-click message without crashing
            val snackMessages = mutableListOf<String>()
            val snackWatcher = async(start = CoroutineStart.UNDISPATCHED) {
                viewModel.snackbarMessages.collect { snackMessages += it }
            }
            viewModel.retryDownloadTransfer(dlId)
            withTimeout(2_000) {
                while (snackMessages.none { it.contains("Temporary blob download expired") }) {
                    kotlinx.coroutines.delay(15)
                }
            }
            snackWatcher.cancel()

            // 4. Pre-transfer onBlobError creates FAILED entry visible in Download Manager
            bridge.onBlobError(
                bridgeToken,
                "blob:https://aistudio.google.com/dead",
                "dead-export.zip",
                "application/zip",
                "Unable to fetch blob download from page."
            )
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertTrue(
                viewModel.downloadTransfers.value.any {
                    it.fileName == "dead-export.zip" &&
                        it.status == DownloadTransferStatus.FAILED &&
                        it.errorMessage == "Unable to fetch blob download from page."
                }
            )

            // 5. Verify generated JS hook & chunked transfer script structure and ordinary HTTP download parity
            val script = BlobBridgeScript.buildChunkedTransferScript(
                token = bridgeToken,
                blobUrl = "blob:https://aistudio.google.com/abc",
                dispositionName = "",
                mimeType = "application/zip"
            )
            assertTrue(script.contains("URL.createObjectURL"))
            assertTrue(script.contains("URL.revokeObjectURL"))
            assertTrue(script.contains("HTMLAnchorElement.prototype.click"))
            assertTrue(script.contains("__mdjFinishBlobCleanup"))
            assertTrue(script.contains("MdjBlobBridge.appendBlobChunk"))

            val httpReq = DownloadRequest(
                url = "http://127.0.0.1:${server.address.port}/ordinary.zip",
                userAgent = "MDJ-Test",
                contentDisposition = "",
                mimeType = "application/zip",
                fileName = "ordinary.zip"
            )
            val httpDlId = viewModel.enqueueManagedDirectDirectoryDownload(httpReq, targetDir.absolutePath, "Docs")
            val completedHttp = withTimeout(5_000) {
                viewModel.downloadTransfers
                    .first { list -> list.firstOrNull { it.id == httpDlId }?.status == DownloadTransferStatus.COMPLETED }
                    .first { it.id == httpDlId }
            }
            assertEquals(httpPayload.size.toLong(), completedHttp.totalBytes)
            assertTrue(File(targetDir, "ordinary.zip").readBytes().contentEquals(httpPayload))
        } finally {
            server.stop(0)
            targetDir.deleteRecursively()
        }
    }

    @Test
    fun `blobDownload v106 hook script supports document-start click listeners, universal revoke deferral, and cross-origin iframe MessageChannel relay`() {
        val relayKey = "relay-tab-secret-01"
        val bridgeToken = "bridge-tab-secret-99"
        val hookJs = BlobBridgeScript.buildHookJs(relayKey)

        // Hook must run safely at document-start before document.body exists
        assertTrue(hookJs.contains("window.addEventListener('click', onGlobalClickCapture, true)"))
        assertTrue(hookJs.contains("typeof document !== 'undefined'"))
        assertTrue(hookJs.contains("HTMLAnchorElement.prototype.click"))
        assertTrue(hookJs.contains("HTMLAnchorElement.prototype.dispatchEvent"))

        // Universal revoke deferral must cover Web Worker & pre-hook blob URLs
        assertTrue(hookJs.contains("pendingRevokes"))
        assertTrue(hookJs.contains("scheduleRevokeDeferral"))
        assertTrue(hookJs.contains("webkitURL"))

        // Frame traversal & cross-origin MessageChannel relay without exposing bridgeToken
        assertTrue(hookJs.contains("collectDescendantFrames"))
        assertTrue(hookJs.contains("MessageChannel"))
        assertTrue(hookJs.contains("MDJ_BLOB_QUERY"))
        assertTrue(hookJs.contains("MDJ_BLOB_CLEANUP"))
        assertTrue(hookJs.contains(relayKey))
        assertFalse("bridgeToken must never be exposed inside document-start HOOK_JS", hookJs.contains(bridgeToken))

        val transferScript = BlobBridgeScript.buildChunkedTransferScript(
            token = bridgeToken,
            blobUrl = "blob:https://aistudio.google.com/zip-export",
            dispositionName = "aistudio.zip",
            mimeType = "application/zip",
            diagTraceId = "trace-v106",
            relayKey = relayKey
        )
        assertTrue(transferScript.contains(bridgeToken))
        assertTrue(transferScript.contains(relayKey))
        assertTrue(transferScript.contains("pendingRevokes="))
    }

    @Test
    fun `blobDownload v106 WebViewManager preserves HTTP URL across blob and about blank navigations and cleans up on destroyTab`() {
        val startedUrls = mutableListOf<String>()
        val finishedUrls = mutableListOf<String>()
        val blockedMessages = mutableListOf<String>()
        val callbacks = object : WebViewCallbacks {
            override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {
                startedUrls += url
            }
            override fun onProgressChanged(tabId: String, progress: Float) = Unit
            override fun onTitleReceived(tabId: String, title: String) = Unit
            override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {
                finishedUrls += url
            }
            override fun onPageError(tabId: String, error: WebPageError) = Unit
            override fun onDownloadRequested(request: DownloadRequest) = Unit
            override fun onShowFileChooser(
                filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                acceptTypes: Array<String>,
                allowMultiple: Boolean
            ): Boolean = false
            override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
            override fun onBlockedScheme(message: String) {
                blockedMessages += message
            }
            override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
            override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
            override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
            override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
        }

        val pool = BrowserWebViewPool(context, callbacks)
        val tabId = "tab-v106-nav"
        val aiStudioUrl = "https://aistudio.google.com/apps/drive/123"
        val webView = pool.getOrCreateWebView(tabId = tabId, initialUrlToLoad = aiStudioUrl)
        try {
            assertEquals(aiStudioUrl, pool.getTrackedPageUrl(tabId))
            assertFalse(pool.getBridgeTokenForTab(tabId).isNullOrBlank())
            assertFalse(pool.getRelayKeyForTab(tabId).isNullOrBlank())

            val client = webView.webViewClient
            fun makeReq(url: String, mainFrame: Boolean = true): android.webkit.WebResourceRequest {
                return object : android.webkit.WebResourceRequest {
                    override fun getUrl(): android.net.Uri = android.net.Uri.parse(url)
                    override fun isForMainFrame(): Boolean = mainFrame
                    override fun isRedirect(): Boolean = false
                    override fun hasGesture(): Boolean = true
                    override fun getMethod(): String = "GET"
                    override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
                }
            }

            // 1. Main-frame blob: or about:blank intercepts must NOT overwrite tracked HTTPS origin
            client.shouldInterceptRequest(webView, makeReq("blob:https://aistudio.google.com/temp-zip"))
            assertEquals(aiStudioUrl, pool.getTrackedPageUrl(tabId))
            client.shouldInterceptRequest(webView, makeReq("about:blank"))
            assertEquals(aiStudioUrl, pool.getTrackedPageUrl(tabId))

            // 2. onPageStarted / onPageFinished for blob: or about:blank must NOT overwrite tracked HTTPS origin
            client.onPageStarted(webView, "blob:https://aistudio.google.com/temp-zip", null)
            assertEquals(aiStudioUrl, pool.getTrackedPageUrl(tabId))
            assertTrue("onPageStarted callback must not fire for blob: URL", startedUrls.none { it.startsWith("blob:") })

            client.onPageFinished(webView, "about:blank")
            assertEquals(aiStudioUrl, pool.getTrackedPageUrl(tabId))

            // 3. shouldOverrideUrlLoading allows blob: navigation when tracked HTTP/HTTPS origin is preserved
            assertFalse(
                "blob: URL from trusted AI Studio page must remain allowed",
                client.shouldOverrideUrlLoading(webView, makeReq("blob:https://aistudio.google.com/temp-zip"))
            )
            assertTrue(blockedMessages.isEmpty())

            // 4. Context-menu / explicit trigger evaluates chunked transfer script with preserved origin
            assertTrue(
                pool.triggerBlobDownload(
                    tabId = tabId,
                    blobUrl = "blob:https://aistudio.google.com/temp-zip",
                    fileNameHint = "project.zip",
                    mimeTypeHint = "application/zip"
                )
            )
            val evaluated = Shadows.shadowOf(webView).lastEvaluatedJavascript
            assertNotNull(evaluated)
            assertTrue(evaluated!!.contains("temp-zip"))
            assertTrue(evaluated.contains("aistudio.google.com"))
            assertTrue(evaluated.contains(pool.getRelayKeyForTab(tabId)!!))
        } finally {
            pool.destroyTab(tabId)
        }
        assertNull(pool.getTrackedPageUrl(tabId))
        assertNull(pool.getBridgeTokenForTab(tabId))
        assertNull(pool.getRelayKeyForTab(tabId))
        assertFalse(pool.hasDocumentStartScriptRegistered(tabId))
        assertFalse(pool.triggerBlobDownload(tabId, "blob:https://aistudio.google.com/after-destroy"))
    }

    @Test
    fun `blobDownload v106 guards context menu, manual URL, redownload, resume, save-with-picker, and unbridged requests`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }
        val coordinator = MdjDownloadCoordinator.getInstance(context)
        coordinator.foregroundServiceEnabled = false
        coordinator.connectivityMonitor.setTestOnlineOverride(true)

        val emittedCommands = mutableListOf<BrowserCommand>()
        val emittedSnacks = mutableListOf<String>()
        val cmdJob = async(start = CoroutineStart.UNDISPATCHED) { viewModel.commands.collect { emittedCommands += it } }
        val snackJob = async(start = CoroutineStart.UNDISPATCHED) { viewModel.snackbarMessages.collect { emittedSnacks += it } }
        try {
            val activeTabId = viewModel.uiState.value.activeTab.id

            // 1. Home page rejects context-menu blob: download cleanly
            viewModel.downloadLinkFromContextMenu("blob:https://aistudio.google.com/home-blocked")
            withTimeout(2_000) {
                while (emittedSnacks.none { it.contains("only be downloaded from the webpage") }) {
                    kotlinx.coroutines.delay(10)
                }
            }
            assertTrue(emittedCommands.none { it is BrowserCommand.FetchBlobDownload })

            // 2. Active web page routes context-menu blob: link through FetchBlobDownload (never raw onDownloadRequested)
            viewModel.openUrlInActiveTab("https://aistudio.google.com/app")
            viewModel.downloadLinkFromContextMenu("blob:https://aistudio.google.com/ctx-zip")
            withTimeout(2_000) {
                while (emittedCommands.none { it is BrowserCommand.FetchBlobDownload }) {
                    kotlinx.coroutines.delay(10)
                }
            }
            val fetchCmd = emittedCommands.filterIsInstance<BrowserCommand.FetchBlobDownload>().last()
            assertEquals(activeTabId, fetchCmd.tabId)
            assertEquals("blob:https://aistudio.google.com/ctx-zip", fetchCmd.blobUrl)
            assertNull(viewModel.pendingDownloadPrompt.value)

            // 3. Manual URL & explorer redownload reject blob: URLs cleanly
            emittedSnacks.clear()
            assertFalse(viewModel.startManualUrlDownload("blob:https://aistudio.google.com/manual"))
            viewModel.redownloadExplorerEntry(
                ExplorerEntry(
                    id = "exp-blob-1",
                    name = "old.zip",
                    uriString = "content://downloads/1",
                    filePath = null,
                    mimeType = "application/zip",
                    sizeBytes = 100L,
                    modifiedAt = System.currentTimeMillis(),
                    isDirectory = false,
                    folderLabel = "Downloads",
                    folderPathOrUri = MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION,
                    sourceUrl = "blob:https://aistudio.google.com/old"
                )
            )
            withTimeout(2_000) {
                while (emittedSnacks.size < 2) kotlinx.coroutines.delay(10)
            }
            assertTrue(emittedCommands.none {
                it is BrowserCommand.LaunchSystemDownload ||
                    it is BrowserCommand.LaunchCreateDocumentDownload ||
                    it is BrowserCommand.LaunchCustomTreeDownload
            })

            // 4. Unbridged raw blob: DownloadRequest fails cleanly without dispatching download commands or empty prompts
            viewModel.onDownloadRequested(
                DownloadRequest(
                    url = "blob:https://aistudio.google.com/unbridged",
                    userAgent = "",
                    contentDisposition = "",
                    mimeType = "application/zip",
                    fileName = "unbridged.zip",
                    blobTransferId = null
                )
            )
            assertNull(viewModel.pendingDownloadPrompt.value)
            val failedEntry = viewModel.downloadTransfers.value.first { it.fileName == "unbridged.zip" }
            assertEquals(DownloadTransferStatus.FAILED, failedEntry.status)

            // 5. Expired blob transfer cannot resume or save via SAF picker
            emittedCommands.clear()
            emittedSnacks.clear()
            assertFalse(coordinator.resumeManagedTransfer(failedEntry.id))
            viewModel.resumeDownloadTransfer(failedEntry.id)
            viewModel.saveTransferWithPicker(failedEntry.id)
            withTimeout(2_000) {
                while (emittedSnacks.count { it.contains("Temporary blob download expired") } < 2) {
                    kotlinx.coroutines.delay(10)
                }
            }
            assertTrue(emittedCommands.none {
                it is BrowserCommand.LaunchSystemDownload || it is BrowserCommand.LaunchCreateDocumentDownload
            })

            // 6. Live ready blob session passed to saveTransferWithPicker keeps staging alive for SAF picker
            val store = BlobDownloadStagingStore.getInstance(context)
            val liveId = store.beginTransfer(
                tabId = activeTabId,
                blobUrl = "blob:https://aistudio.google.com/live-picker",
                fileName = "live.json",
                mimeType = "application/json",
                totalBytes = 2L
            )!!
            assertTrue(store.appendChunk(liveId, activeTabId, 0, Base64.encodeToString("{}".toByteArray(), Base64.NO_WRAP)))
            assertTrue(store.finishTransfer(liveId, activeTabId, 2L))
            val liveTransferId = coordinator.startManualTransfer(
                request = DownloadRequest(
                    url = "blob:https://aistudio.google.com/live-picker",
                    userAgent = "",
                    contentDisposition = "",
                    mimeType = "application/json",
                    fileName = "live.json",
                    blobTransferId = liveId
                ),
                destinationLabel = "Downloads"
            )
            emittedCommands.clear()
            viewModel.saveTransferWithPicker(liveTransferId)
            withTimeout(2_000) {
                while (emittedCommands.none { it is BrowserCommand.LaunchCreateDocumentDownload }) {
                    kotlinx.coroutines.delay(10)
                }
            }
            assertTrue("saveTransferWithPicker must keep active staging alive for SAF picker", store.hasActiveOrReadySession(liveId))
            store.cancelTransfer(liveId)
        } finally {
            cmdJob.cancel()
            snackJob.cancel()
        }
    }

    @Test
    fun `blobDownload v106 staging store prunes expired sessions and frees concurrency slots`() {
        val store = BlobDownloadStagingStore.getInstance(context)
        val tabId = "tab-prune-test"
        val createdIds = (1..6).mapNotNull { idx ->
            store.beginTransfer(
                tabId = tabId,
                blobUrl = "blob:https://aistudio.google.com/prune-$idx",
                fileName = "file-$idx.zip",
                mimeType = "application/zip",
                totalBytes = 1024L
            )
        }
        assertEquals(6, createdIds.size)
        // 7th concurrent transfer on same tab is blocked while all 6 are active
        assertNull(
            store.beginTransfer(
                tabId = tabId,
                blobUrl = "blob:https://aistudio.google.com/prune-7",
                fileName = "file-7.zip",
                mimeType = "application/zip",
                totalBytes = 1024L
            )
        )

        // Advancing clock past idle limit prunes all 6 stale staging sessions & frees slots
        val prunedCount = store.pruneExpiredSessions(nowMillis = System.currentTimeMillis() + 500_000L)
        assertEquals(6, prunedCount)
        createdIds.forEach { assertFalse(store.hasActiveOrReadySession(it)) }

        val freshId = store.beginTransfer(
            tabId = tabId,
            blobUrl = "blob:https://aistudio.google.com/prune-fresh",
            fileName = "fresh.zip",
            mimeType = "application/zip",
            totalBytes = 128L
        )
        assertNotNull("Fresh transfer must succeed after pruning expired sessions", freshId)
        store.cancelTransfer(freshId)
    }

    @Test
    fun `bottom toolbar defaults to collapsed across navigation and tab transitions, opening only on scroll`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        // 1. Default state at startup is collapsed
        assertFalse("Bottom toolbar must start collapsed by default", viewModel.isBottomToolbarExpanded.value)

        // 2. Overlays never auto-expand a collapsed bottom toolbar
        viewModel.showOverlay(BrowserOverlay.MENU)
        assertFalse(viewModel.isBottomToolbarExpanded.value)
        viewModel.dismissOverlay()
        assertFalse(viewModel.isBottomToolbarExpanded.value)

        // 3. Even after scroll opens the toolbar, navigating/switching tabs/returning home re-collapses to default
        viewModel.setBottomToolbarExpanded(true)
        assertTrue(viewModel.isBottomToolbarExpanded.value)

        viewModel.openUrlInActiveTab("https://example.com/article")
        assertFalse("openUrlInActiveTab must start collapsed", viewModel.isBottomToolbarExpanded.value)

        viewModel.setBottomToolbarExpanded(true)
        viewModel.onWebPageStarted(
            tabId = viewModel.uiState.value.activeTabId,
            url = "https://example.com/next",
            canGoBack = true,
            canGoForward = false
        )
        assertFalse("onWebPageStarted must reset bottom toolbar to collapsed", viewModel.isBottomToolbarExpanded.value)

        viewModel.setBottomToolbarExpanded(true)
        viewModel.openUrlInNewTab("https://example.org/docs")
        val secondTabId = viewModel.uiState.value.activeTabId
        assertFalse("openUrlInNewTab must start collapsed", viewModel.isBottomToolbarExpanded.value)

        viewModel.setBottomToolbarExpanded(true)
        viewModel.createNewTab()
        assertFalse("createNewTab must start collapsed", viewModel.isBottomToolbarExpanded.value)

        viewModel.setBottomToolbarExpanded(true)
        viewModel.switchTab(secondTabId)
        assertFalse("switchTab must start collapsed", viewModel.isBottomToolbarExpanded.value)

        viewModel.setBottomToolbarExpanded(true)
        viewModel.goHome()
        assertFalse("goHome must start collapsed", viewModel.isBottomToolbarExpanded.value)

        viewModel.setBottomToolbarExpanded(true)
        viewModel.goForward()
        assertFalse("goForward from Home must start collapsed", viewModel.isBottomToolbarExpanded.value)

        viewModel.setBottomToolbarExpanded(true)
        viewModel.closeTab(secondTabId)
        assertFalse("closeTab must start collapsed", viewModel.isBottomToolbarExpanded.value)

        viewModel.setBottomToolbarExpanded(true)
        viewModel.closeAllTabs()
        assertFalse("closeAllTabs must start collapsed", viewModel.isBottomToolbarExpanded.value)
    }

    @Test
    fun `home screen renders bottom toolbar collapsed by default and opens it on user scroll`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val dummyPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = dummyPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Collapsed by default
        assertFalse(viewModel.isBottomToolbarExpanded.value)
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_menu_button").assertDoesNotExist()

        // Scroll Home feed -> opens bottom toolbar and keeps it open until 3 seconds elapse
        composeTestRule.onNodeWithTag("home_scroll_list").performTouchInput {
            swipeUp()
        }
        composeTestRule.waitForIdle()

        assertTrue("Home scroll must open the bottom toolbar", viewModel.isBottomToolbarExpanded.value)
        composeTestRule.onNodeWithTag("nav_menu_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertDoesNotExist()

        // Remains expanded just before 3 seconds
        testDispatcher.scheduler.advanceTimeBy(BrowserViewModel.BOTTOM_TOOLBAR_AUTO_COLLAPSE_DELAY_MS - 1L)
        testDispatcher.scheduler.runCurrent()
        composeTestRule.waitForIdle()
        assertTrue(viewModel.isBottomToolbarExpanded.value)
        composeTestRule.onNodeWithTag("nav_menu_button").assertIsDisplayed()

        // Collapses automatically once 3 seconds elapse
        testDispatcher.scheduler.advanceTimeBy(1L)
        testDispatcher.scheduler.runCurrent()
        composeTestRule.waitForIdle()
        assertFalse("Bottom toolbar must auto-collapse 3 seconds after expanding", viewModel.isBottomToolbarExpanded.value)
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertIsDisplayed()
        composeTestRule.onNodeWithTag("nav_menu_button").assertDoesNotExist()
    }

    @Test
    fun `bottom toolbar auto-collapses after 3 seconds and pauses while in use or overlay active`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        assertFalse(viewModel.isBottomToolbarExpanded.value)

        // Expand at t = 0
        viewModel.setBottomToolbarExpanded(true)
        assertTrue(viewModel.isBottomToolbarExpanded.value)

        // Continued scroll/expand activity resets the 3-second timer
        testDispatcher.scheduler.advanceTimeBy(2_000L)
        testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.isBottomToolbarExpanded.value)
        viewModel.setBottomToolbarExpanded(true)

        // While actively in use (`setBottomToolbarInUse(true)`), even > 3s does NOT collapse toolbar
        viewModel.setBottomToolbarInUse(true)
        testDispatcher.scheduler.advanceTimeBy(5_000L)
        testDispatcher.scheduler.runCurrent()
        assertTrue(
            "Bottom toolbar must remain open while user is actively using it",
            viewModel.isBottomToolbarExpanded.value
        )

        // Releasing toolbar restarts 3-second countdown
        viewModel.setBottomToolbarInUse(false)
        testDispatcher.scheduler.advanceTimeBy(BrowserViewModel.BOTTOM_TOOLBAR_AUTO_COLLAPSE_DELAY_MS - 1L)
        testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.isBottomToolbarExpanded.value)

        // Opening multi-stage Menu -> Security Settings -> Storage Settings pauses auto-collapse across every stage
        viewModel.showOverlay(BrowserOverlay.MENU)
        testDispatcher.scheduler.advanceTimeBy(5_000L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(BrowserOverlay.MENU, viewModel.uiState.value.activeOverlay)
        assertTrue(viewModel.isBottomToolbarExpanded.value)

        viewModel.showOverlay(BrowserOverlay.SECURITY_SETTINGS)
        testDispatcher.scheduler.advanceTimeBy(5_000L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(BrowserOverlay.SECURITY_SETTINGS, viewModel.uiState.value.activeOverlay)
        assertTrue(viewModel.isBottomToolbarExpanded.value)

        viewModel.showOverlay(BrowserOverlay.STORAGE_SETTINGS)
        testDispatcher.scheduler.advanceTimeBy(5_000L)
        testDispatcher.scheduler.runCurrent()
        assertEquals(BrowserOverlay.STORAGE_SETTINGS, viewModel.uiState.value.activeOverlay)
        assertTrue(
            "Settings menu stages must remain open until dismissed without toolbar timer expiring",
            viewModel.isBottomToolbarExpanded.value
        )

        // Dismissing settings menu resumes 3-second countdown and collapses after 3 seconds
        viewModel.dismissOverlay()
        assertEquals(BrowserOverlay.NONE, viewModel.uiState.value.activeOverlay)
        testDispatcher.scheduler.advanceTimeBy(BrowserViewModel.BOTTOM_TOOLBAR_AUTO_COLLAPSE_DELAY_MS - 1L)
        testDispatcher.scheduler.runCurrent()
        assertTrue(viewModel.isBottomToolbarExpanded.value)

        testDispatcher.scheduler.advanceTimeBy(1L)
        testDispatcher.scheduler.runCurrent()
        assertFalse(
            "Bottom toolbar must collapse 3 seconds after settings menu is closed",
            viewModel.isBottomToolbarExpanded.value
        )
    }

    @Test
    fun `bottom toolbar touch hold in UI pauses 3-second auto-collapse until pointer released`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val dummyPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onProgressChanged(tabId: String, progress: Float) {}
                override fun onTitleReceived(tabId: String, title: String) {}
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) {}
                override fun onPageError(tabId: String, error: WebPageError) {}
                override fun onDownloadRequested(request: DownloadRequest) {}
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) {}
                override fun onBlockedScheme(message: String) {}
                override fun onAdBlocked(tabId: String, blockedUrl: String) {}
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {}
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) {}
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) {}
            }
        )

        composeTestRule.setContent {
            MdjMiniBrowserTheme {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = dummyPool,
                    snackbarHostState = SnackbarHostState(),
                    onOpenSystemDownloads = {}
                )
            }
        }
        composeTestRule.waitForIdle()

        // Expand toolbar via scroll
        composeTestRule.onNodeWithTag("home_scroll_list").performTouchInput { swipeUp() }
        composeTestRule.waitForIdle()
        assertTrue(viewModel.isBottomToolbarExpanded.value)

        // Hold finger down on bottom_toolbar_dock left padding (outside Home button)
        composeTestRule.onNodeWithTag("bottom_toolbar_dock").performTouchInput {
            down(androidx.compose.ui.geometry.Offset(4f, centerY))
        }
        composeTestRule.waitForIdle()

        // Even after 4 seconds, holding the toolbar keeps it open
        testDispatcher.scheduler.advanceTimeBy(4_000L)
        testDispatcher.scheduler.runCurrent()
        composeTestRule.waitForIdle()
        assertTrue("Holding bottom toolbar must prevent auto-collapse", viewModel.isBottomToolbarExpanded.value)
        composeTestRule.onNodeWithTag("bottom_toolbar_dock").assertIsDisplayed()

        // Release finger -> stays open for 2,999ms then collapses at 3,000ms
        composeTestRule.onNodeWithTag("bottom_toolbar_dock").performTouchInput {
            up()
        }
        composeTestRule.waitForIdle()

        testDispatcher.scheduler.advanceTimeBy(BrowserViewModel.BOTTOM_TOOLBAR_AUTO_COLLAPSE_DELAY_MS - 1L)
        testDispatcher.scheduler.runCurrent()
        composeTestRule.waitForIdle()
        assertTrue(viewModel.isBottomToolbarExpanded.value)

        testDispatcher.scheduler.advanceTimeBy(1L)
        testDispatcher.scheduler.runCurrent()
        composeTestRule.waitForIdle()
        assertFalse(viewModel.isBottomToolbarExpanded.value)
        composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").assertIsDisplayed()
    }

    @Test
    fun `webView scroll detection ignores navigation resets and taps, opening toolbar on touch or scroll`() {
        val scrollEvents = mutableListOf<Pair<String, Boolean>>()
        val callbacks = object : WebViewCallbacks {
            override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
            override fun onProgressChanged(tabId: String, progress: Float) = Unit
            override fun onTitleReceived(tabId: String, title: String) = Unit
            override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
            override fun onPageError(tabId: String, error: WebPageError) = Unit
            override fun onDownloadRequested(request: DownloadRequest) = Unit
            override fun onShowFileChooser(
                filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                acceptTypes: Array<String>,
                allowMultiple: Boolean
            ): Boolean = false
            override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
            override fun onBlockedScheme(message: String) = Unit
            override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
            override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {
                scrollEvents += tabId to visible
            }
            override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
            override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
        }

        val pool = BrowserWebViewPool(context, callbacks)
        val tabId = "tab-scroll-detect"
        val webView = pool.getOrCreateWebView(tabId = tabId, initialUrlToLoad = "https://example.com")
        try {
            // Simulate scrolled state then a new navigation resetting scroll to (0, 0)
            webView.scrollTo(0, 120)
            scrollEvents.clear()
            webView.webViewClient.onPageStarted(webView, "https://example.com/page2", null)
            webView.scrollTo(0, 0)
            assertTrue(
                "Programmatic scroll reset to (0, 0) on navigation must not expand bottom toolbar",
                scrollEvents.isEmpty()
            )

            // Plain tap (touch move within slop) must NOT expand bottom toolbar
            val downTime = android.os.SystemClock.uptimeMillis()
            val tapDown = android.view.MotionEvent.obtain(downTime, downTime, android.view.MotionEvent.ACTION_DOWN, 100f, 300f, 0)
            val tapUp = android.view.MotionEvent.obtain(downTime, downTime + 40, android.view.MotionEvent.ACTION_UP, 102f, 302f, 0)
            webView.dispatchTouchEvent(tapDown)
            webView.dispatchTouchEvent(tapUp)
            tapDown.recycle()
            tapUp.recycle()
            assertTrue("Plain tap must not be misclassified as scroll", scrollEvents.isEmpty())

            // Single-finger scroll gesture beyond touchSlop immediately opens toolbar & refreshes on sustained drag
            val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop.coerceAtLeast(8)
            val dragDown = android.view.MotionEvent.obtain(downTime + 100, downTime + 100, android.view.MotionEvent.ACTION_DOWN, 100f, 400f, 0)
            val dragMove1 = android.view.MotionEvent.obtain(downTime + 100, downTime + 130, android.view.MotionEvent.ACTION_MOVE, 100f, 400f - (slop + 24f), 0)
            val dragMove2 = android.view.MotionEvent.obtain(downTime + 100, downTime + 560, android.view.MotionEvent.ACTION_MOVE, 100f, 400f - (slop + 48f), 0)
            val dragUp = android.view.MotionEvent.obtain(downTime + 100, downTime + 590, android.view.MotionEvent.ACTION_UP, 100f, 400f - (slop + 48f), 0)
            webView.dispatchTouchEvent(dragDown)
            webView.dispatchTouchEvent(dragMove1)
            webView.dispatchTouchEvent(dragMove2)
            webView.dispatchTouchEvent(dragUp)
            dragDown.recycle()
            dragMove1.recycle()
            dragMove2.recycle()
            dragUp.recycle()
            assertEquals(listOf(tabId to true, tabId to true), scrollEvents)

            // Actual WebView scrollY change also notifies visible=true and never collapses (visible=false)
            scrollEvents.clear()
            webView.scrollTo(0, 240)
            assertEquals(listOf(tabId to true), scrollEvents)
        } finally {
            pool.destroyAll()
        }
    }

    @Test
    fun `download notifications set 3-second timeout and auto-close from system notification bar after 3 seconds`() {
        val app = context.applicationContext as android.app.Application
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        nm.cancelAll()

        val completedTransfer = com.mdj.minibrowser.domain.DownloadTransferState(
            id = "dl-notif-complete",
            fileName = "export.zip",
            url = "https://example.com/export.zip",
            mimeType = "application/zip",
            destinationLabel = "Downloads",
            folderPathOrUri = "mediastore://downloads",
            downloadedBytes = 1024L,
            totalBytes = 1024L,
            speedBytesPerSec = 0L,
            startedAtMillis = 1000L,
            status = DownloadTransferStatus.COMPLETED
        )
        val failedTransfer = com.mdj.minibrowser.domain.DownloadTransferState(
            id = "dl-notif-failed",
            fileName = "broken.pdf",
            url = "https://example.com/broken.pdf",
            mimeType = "application/pdf",
            destinationLabel = "Downloads",
            folderPathOrUri = "mediastore://downloads",
            downloadedBytes = 0L,
            totalBytes = 1024L,
            speedBytesPerSec = 0L,
            startedAtMillis = 1000L,
            status = DownloadTransferStatus.FAILED,
            errorMessage = "Network error"
        )

        com.mdj.minibrowser.download.MdjDownloadService.postTerminalNotification(context, completedTransfer)
        com.mdj.minibrowser.download.MdjDownloadService.postTerminalNotification(context, failedTransfer)

        val shadowNm = Shadows.shadowOf(nm)
        assertEquals(2, shadowNm.allNotifications.size)
        assertTrue(
            "All terminal download notifications must configure 3-second OS timeout",
            shadowNm.allNotifications.all {
                it.timeoutAfter == com.mdj.minibrowser.download.MdjDownloadService.TERMINAL_NOTIFICATION_TIMEOUT_MS
            }
        )

        val mainLooper = Shadows.shadowOf(Looper.getMainLooper())
        mainLooper.idleFor(2_999L, TimeUnit.MILLISECONDS)
        assertEquals("Notifications should remain visible before 3 seconds", 2, shadowNm.allNotifications.size)

        mainLooper.idleFor(1L, TimeUnit.MILLISECONDS)
        assertEquals("All download notifications must auto-close after 3 seconds", 0, shadowNm.allNotifications.size)

        // Re-posting resets the 3-second auto-close timer cleanly
        com.mdj.minibrowser.download.MdjDownloadService.postTerminalNotification(context, completedTransfer)
        assertEquals(1, shadowNm.allNotifications.size)
        mainLooper.idleFor(2_000L, TimeUnit.MILLISECONDS)
        com.mdj.minibrowser.download.MdjDownloadService.postTerminalNotification(context, completedTransfer)
        mainLooper.idleFor(2_000L, TimeUnit.MILLISECONDS)
        assertEquals("Re-posted notification must still be visible 2s after refresh", 1, shadowNm.allNotifications.size)
        mainLooper.idleFor(1_000L, TimeUnit.MILLISECONDS)
        assertEquals("Refreshed notification must auto-close 3s after final post", 0, shadowNm.allNotifications.size)
    }

    @Test
    fun `MIGRATION_6_7 preserves existing bookmarks and enables folder creation, sorting, renaming, and safe deletion`() = runBlocking<Unit> {
        val dbName = "migration_6_7_test_${System.nanoTime()}.db"
        val dbFile = context.getDatabasePath(dbName)
        dbFile.parentFile?.mkdirs()
        try {
            val sqlite = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS bookmarks (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, " +
                    "createdAt INTEGER NOT NULL, isProtected INTEGER NOT NULL DEFAULT 0)"
            )
            sqlite.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bookmarks_url ON bookmarks (url)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS history (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, url TEXT NOT NULL, " +
                    "visitedAt INTEGER NOT NULL)"
            )
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS tab_sessions (" +
                    "id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, " +
                    "isHomePage INTEGER NOT NULL, position INTEGER NOT NULL, updatedAt INTEGER NOT NULL, " +
                    "browsingModeOverride TEXT DEFAULT NULL)"
            )
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS quick_shortcuts (" +
                    "id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL, url TEXT NOT NULL, " +
                    "badgeText TEXT NOT NULL, accentHex INTEGER NOT NULL, position INTEGER NOT NULL, " +
                    "actionType TEXT NOT NULL DEFAULT 'OPEN_URL')"
            )
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS saved_credentials (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, host TEXT NOT NULL, " +
                    "registrableDomain TEXT NOT NULL, originUrl TEXT NOT NULL, username TEXT NOT NULL, " +
                    "encryptedPassword TEXT NOT NULL, iv TEXT NOT NULL, isHttps INTEGER NOT NULL DEFAULT 1, " +
                    "createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, lastUsedAt INTEGER NOT NULL)"
            )
            sqlite.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_saved_credentials_host_username ON saved_credentials (host, username)")
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS index_saved_credentials_registrableDomain ON saved_credentials (registrableDomain)")
            sqlite.execSQL(
                "CREATE TABLE IF NOT EXISTS downloads (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, fileName TEXT NOT NULL, mimeType TEXT NOT NULL, " +
                    "sizeBytes INTEGER NOT NULL, folderLabel TEXT NOT NULL, folderPath TEXT NOT NULL DEFAULT '', " +
                    "fileUriString TEXT NOT NULL, sourceUrl TEXT NOT NULL DEFAULT '', downloadedAt INTEGER NOT NULL)"
            )
            sqlite.execSQL("CREATE INDEX IF NOT EXISTS index_downloads_downloadedAt ON downloads (downloadedAt)")
            sqlite.execSQL(
                "INSERT INTO bookmarks (id, title, url, createdAt, isProtected) " +
                    "VALUES (1, 'Legacy Site', 'https://legacy.example.com', 1000, 0)"
            )
            sqlite.version = 6
            sqlite.close()

            val migratedDb = Room.databaseBuilder(context, BrowserDatabase::class.java, dbName)
                .allowMainThreadQueries()
                .addMigrations(
                    BrowserDatabase.MIGRATION_1_2,
                    BrowserDatabase.MIGRATION_2_3,
                    BrowserDatabase.MIGRATION_3_4,
                    BrowserDatabase.MIGRATION_4_5,
                    BrowserDatabase.MIGRATION_5_6,
                    BrowserDatabase.MIGRATION_6_7
                )
                .build()
            try {
                val repo = BrowserRepository(migratedDb, preferences)
                val migratedBookmarks = repo.bookmarks.first()
                assertEquals(1, migratedBookmarks.size)
                assertEquals("Legacy Site", migratedBookmarks.first().title)
                assertNull(migratedBookmarks.first().folderId)

                val workFolder = repo.createBookmarkFolder("Work")
                assertNotNull(workFolder)
                repo.addBookmark("Docs", "https://docs.example.com")
                val docsBookmark = repo.bookmarks.first().first { it.url == "https://docs.example.com" }

                repo.moveBookmarkToFolder(docsBookmark.id, workFolder!!.id)
                val moved = repo.bookmarks.first().first { it.id == docsBookmark.id }
                assertEquals(workFolder.id, moved.folderId)

                assertTrue(repo.renameBookmarkFolder(workFolder.id, "Engineering"))
                assertEquals("Engineering", repo.bookmarkFolders.first().first().name)

                // Deleting a folder preserves its bookmarks by moving them back to Unsorted (folderId = null)
                repo.deleteBookmarkFolder(workFolder.id)
                assertTrue(repo.bookmarkFolders.first().isEmpty())
                val afterDelete = repo.bookmarks.first().first { it.id == docsBookmark.id }
                assertNull(afterDelete.folderId)
            } finally {
                migratedDb.close()
            }
        } finally {
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun `BookmarksOverlay creates folders, assigns bookmarks to folders, and filters by folder`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }
        viewModel.addBookmark("Kotlin Docs", "https://kotlinlang.org")
        viewModel.addBookmark("News Site", "https://news.example.com")
        val savedBookmarks = withTimeout(5_000) {
            viewModel.bookmarks.first { it.size == 2 }
        }
        val kotlinBookmark = savedBookmarks.first { it.url == "https://kotlinlang.org" }
        val newsBookmark = savedBookmarks.first { it.url == "https://news.example.com" }

        val webViewPool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onProgressChanged(tabId: String, progress: Float) = Unit
                override fun onTitleReceived(tabId: String, title: String) = Unit
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onPageError(tabId: String, error: WebPageError) = Unit
                override fun onDownloadRequested(request: DownloadRequest) = Unit
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
                override fun onBlockedScheme(message: String) = Unit
                override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
            }
        )

        try {
            viewModel.showOverlay(BrowserOverlay.BOOKMARKS)
            composeTestRule.setContent {
                MdjMiniBrowserTheme(themeMode = ThemeMode.DARK) {
                    val snackbarHostState = remember { SnackbarHostState() }
                    BrowserScreen(
                        viewModel = viewModel,
                        webViewPool = webViewPool,
                        snackbarHostState = snackbarHostState,
                        onOpenSystemDownloads = {}
                    )
                }
            }
            composeTestRule.waitForIdle()

            // Verify "All" filter chip is removed
            composeTestRule.onNodeWithTag("bookmark_folder_chip_all").assertDoesNotExist()

            // Create a folder from the Bookmarks overlay header
            composeTestRule.onNodeWithTag("create_bookmark_folder_button").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("bookmark_folder_name_input").performTextInput("Dev")
            composeTestRule.onNodeWithTag("confirm_create_bookmark_folder").performClick()
            composeTestRule.waitForIdle()

            val devFolder = withTimeout(5_000) {
                viewModel.bookmarkFolders.first { it.any { f -> f.name == "Dev" } }
            }.first { it.name == "Dev" }

            // Move Kotlin Docs bookmark into Dev folder
            composeTestRule.onNodeWithTag("bookmark_move_folder_${kotlinBookmark.id}").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("assign_folder_${devFolder.id}").performClick()
            composeTestRule.waitForIdle()

            withTimeout(5_000) {
                viewModel.bookmarks.first { list ->
                    list.firstOrNull { it.id == kotlinBookmark.id }?.folderId == devFolder.id
                }
            }

            // Root view shows Dev folder card above unsorted News Site bookmark, and hides foldered Kotlin Docs
            val folderCardNode = composeTestRule.onNodeWithTag("bookmark_folder_card_${devFolder.id}")
            val unsortedBookmarkNode = composeTestRule.onNodeWithTag("bookmark_item_${newsBookmark.id}")
            folderCardNode.assertIsDisplayed()
            unsortedBookmarkNode.assertIsDisplayed()
            composeTestRule.onNodeWithTag("bookmark_item_${kotlinBookmark.id}").assertDoesNotExist()

            val folderBounds = folderCardNode.fetchSemanticsNode().boundsInRoot
            val unsortedBounds = unsortedBookmarkNode.fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Unsorted bookmarks must appear underneath bookmark folders (folderBottom=${folderBounds.bottom}, unsortedTop=${unsortedBounds.top})",
                unsortedBounds.top >= folderBounds.bottom
            )

            // Open Dev folder: Kotlin Docs shown inside folder, News Site hidden
            folderCardNode.performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("opened_folder_title_${devFolder.id}").assertIsDisplayed()
            composeTestRule.onNodeWithTag("bookmark_item_${kotlinBookmark.id}").assertIsDisplayed()
            composeTestRule.onNodeWithTag("bookmark_item_${newsBookmark.id}").assertDoesNotExist()

            // Return to Bookmarks root: Dev folder and unsorted News Site shown again
            composeTestRule.onNodeWithTag("bookmark_folder_back").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("bookmark_folder_card_${devFolder.id}").assertIsDisplayed()
            composeTestRule.onNodeWithTag("bookmark_item_${newsBookmark.id}").assertIsDisplayed()
        } finally {
            webViewPool.destroyAll()
        }
    }

    @Test
    fun `double-tap seek policy and VideoView double-tap seek -5s left and +5s right only while playing`() {
        assertEquals(-5, com.mdj.minibrowser.domain.MediaSeekPolicy.resolveSeekDeltaSeconds(100f, 1000f))
        assertEquals(5, com.mdj.minibrowser.domain.MediaSeekPolicy.resolveSeekDeltaSeconds(800f, 1000f))
        assertEquals(0, com.mdj.minibrowser.domain.MediaSeekPolicy.resolveSeekDeltaSeconds(100f, 0f))
        assertEquals(0, com.mdj.minibrowser.domain.MediaSeekPolicy.computeTargetPositionMs(2_000, 60_000, -5_000))
        assertEquals(15_000, com.mdj.minibrowser.domain.MediaSeekPolicy.computeTargetPositionMs(20_000, 60_000, -5_000))
        assertEquals(25_000, com.mdj.minibrowser.domain.MediaSeekPolicy.computeTargetPositionMs(20_000, 60_000, 5_000))
        assertEquals(60_000, com.mdj.minibrowser.domain.MediaSeekPolicy.computeTargetPositionMs(58_000, 60_000, 5_000))

        var fakePlaying = false
        var fakePosition = 20_000
        var fakeDuration = 60_000
        val seekCalls = mutableListOf<Int>()
        val fakeVideoView = object : android.widget.VideoView(context) {
            override fun isPlaying(): Boolean = fakePlaying
            override fun getCurrentPosition(): Int = fakePosition
            override fun getDuration(): Int = fakeDuration
            override fun seekTo(msec: Int) {
                seekCalls += msec
                fakePosition = msec
            }
        }

        // Not playing -> double tap does nothing
        assertNull(
            com.mdj.minibrowser.ui.screens.seekVideoViewOnDoubleTap(fakeVideoView, tapX = 120f, viewWidth = 1000f)
        )
        assertTrue(seekCalls.isEmpty())

        // Playing -> double tap left seeks -5s, double tap right seeks +5s
        fakePlaying = true
        assertEquals(
            -5,
            com.mdj.minibrowser.ui.screens.seekVideoViewOnDoubleTap(fakeVideoView, tapX = 200f, viewWidth = 1000f)
        )
        assertEquals(15_000, fakePosition)

        assertEquals(
            5,
            com.mdj.minibrowser.ui.screens.seekVideoViewOnDoubleTap(fakeVideoView, tapX = 750f, viewWidth = 1000f)
        )
        assertEquals(20_000, fakePosition)
        assertEquals(listOf(15_000, 20_000), seekCalls)
    }

    @Test
    fun `WebView double-tap triggers -5s left and +5s right HTML5 media seek and displays HUD feedback`() {
        val noOpCallbacks = object : WebViewCallbacks {
            override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
            override fun onProgressChanged(tabId: String, progress: Float) = Unit
            override fun onTitleReceived(tabId: String, title: String) = Unit
            override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
            override fun onPageError(tabId: String, error: WebPageError) = Unit
            override fun onDownloadRequested(request: DownloadRequest) = Unit
            override fun onShowFileChooser(
                filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                acceptTypes: Array<String>,
                allowMultiple: Boolean
            ): Boolean = false
            override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
            override fun onBlockedScheme(message: String) = Unit
            override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
            override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
            override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
            override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
        }
        val pool = BrowserWebViewPool(context, noOpCallbacks)
        val tabId = "tab-video-seek"
        val webView = pool.getOrCreateWebView(tabId = tabId, initialUrlToLoad = "https://example.com/watch")
        try {
            webView.layout(0, 0, 1000, 600)
            assertEquals(-5, pool.handleViewportDoubleTap(tabId, tapX = 200f, viewWidth = 1000f))
            assertEquals(5, pool.handleViewportDoubleTap(tabId, tapX = 800f, viewWidth = 1000f))

            val seekLeftJs = com.mdj.minibrowser.domain.MediaSeekPolicy.buildSeekPlayingMediaJs(-5)
            val seekRightJs = com.mdj.minibrowser.domain.MediaSeekPolicy.buildSeekPlayingMediaJs(5)
            assertTrue(seekLeftJs.contains("var delta = -5;"))
            assertTrue(seekRightJs.contains("var delta = 5;"))
            assertTrue(seekLeftJs.contains("!el.paused && !el.ended"))

            // Dispatch actual double-tap MotionEvents on left half of WebView
            val t0 = android.os.SystemClock.uptimeMillis()
            val events = listOf(
                android.view.MotionEvent.obtain(t0, t0, android.view.MotionEvent.ACTION_DOWN, 180f, 300f, 0),
                android.view.MotionEvent.obtain(t0, t0 + 20, android.view.MotionEvent.ACTION_UP, 180f, 300f, 0),
                android.view.MotionEvent.obtain(t0 + 60, t0 + 60, android.view.MotionEvent.ACTION_DOWN, 180f, 300f, 0),
                android.view.MotionEvent.obtain(t0 + 60, t0 + 80, android.view.MotionEvent.ACTION_UP, 180f, 300f, 0)
            )
            events.forEach { ev ->
                webView.dispatchTouchEvent(ev)
                ev.recycle()
            }
            // Also verify MediaSeekFeedbackOverlay renders -5s and +5s labels cleanly
            val delta = androidx.compose.runtime.mutableStateOf<Int?>(-5)
            val nonce = androidx.compose.runtime.mutableLongStateOf(1L)
            composeTestRule.setContent {
                androidx.compose.foundation.layout.Box {
                    MediaSeekFeedbackOverlay(
                        deltaSeconds = delta.value,
                        nonce = nonce.longValue,
                        onTimeout = { delta.value = null }
                    )
                }
            }
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("media_seek_feedback_pill").assertIsDisplayed()
            composeTestRule.onNodeWithText("-5s").assertIsDisplayed()

            delta.value = 5
            nonce.longValue = 2L
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithText("+5s").assertIsDisplayed()
        } finally {
            pool.destroyAll()
        }
    }

    @Test
    fun `ImeScrollPolicy and WebView IME state track active keyboard and resize viewport above IME`() = runBlocking<Unit> {
        val activeJs = com.mdj.minibrowser.domain.ImeScrollPolicy.buildSetImeActiveJs(
            active = true,
            extraBottomMarginDp = 92
        )
        assertTrue(activeJs.contains("window.__mdjImeActive = true;"))
        assertTrue(activeJs.contains("window.__mdjImeBottomMarginDp = 92;"))
        assertTrue(activeJs.contains("doc.addEventListener('input', schedule, true);"))
        assertTrue(activeJs.contains("doc.addEventListener('focusin', schedule, true);"))
        assertTrue(activeJs.contains("window.__mdjEnsureFocusedVisible();"))

        val inactiveJs = com.mdj.minibrowser.domain.ImeScrollPolicy.buildSetImeActiveJs(active = false)
        assertTrue(inactiveJs.contains("window.__mdjImeActive = false;"))

        val ensureJs = com.mdj.minibrowser.domain.ImeScrollPolicy.buildEnsureFocusedVisibleJs(48)
        assertTrue(ensureJs.contains("window.__mdjImeBottomMarginDp = 48;"))
        assertTrue(ensureJs.contains("if (!window.__mdjImeActive) return 'inactive';"))

        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }
        viewModel.submitAddressInput("https://example.com/chat")
        val webTab = withTimeout(5_000) {
            viewModel.uiState.first { !it.activeTab.isHomePage }.activeTab
        }

        val noOpCallbacks = object : WebViewCallbacks {
            override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
            override fun onProgressChanged(tabId: String, progress: Float) = Unit
            override fun onTitleReceived(tabId: String, title: String) = Unit
            override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
            override fun onPageError(tabId: String, error: WebPageError) = Unit
            override fun onDownloadRequested(request: DownloadRequest) = Unit
            override fun onShowFileChooser(
                filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                acceptTypes: Array<String>,
                allowMultiple: Boolean
            ): Boolean = false
            override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
            override fun onBlockedScheme(message: String) = Unit
            override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
            override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
            override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
            override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
        }
        val pool = BrowserWebViewPool(context, noOpCallbacks)
        try {
            pool.getOrCreateWebView(tabId = webTab.id, initialUrlToLoad = webTab.url)
            var hostView: android.view.View? = null
            composeTestRule.setContent {
                hostView = androidx.compose.ui.platform.LocalView.current
                Box(
                    modifier = Modifier
                        .width(360.dp)
                        .height(720.dp)
                ) {
                    MdjMiniBrowserTheme(themeMode = ThemeMode.DARK) {
                        val snackbarHostState = remember { SnackbarHostState() }
                        BrowserScreen(
                            viewModel = viewModel,
                            webViewPool = pool,
                            snackbarHostState = snackbarHostState,
                            onOpenSystemDownloads = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()

            val fullHeightBounds = composeTestRule
                .onNodeWithTag("webview_tab_viewport")
                .fetchSemanticsNode()
                .boundsInRoot
            val fullHeightPx = fullHeightBounds.bottom - fullHeightBounds.top

            // Simulate active soft keyboard (IME inset of 300px)
            composeTestRule.runOnUiThread {
                val root = hostView?.rootView ?: return@runOnUiThread
                val imeInsets = androidx.core.view.WindowInsetsCompat.Builder()
                    .setInsets(
                        androidx.core.view.WindowInsetsCompat.Type.ime(),
                        androidx.core.graphics.Insets.of(0, 0, 0, 300)
                    )
                    .build()
                androidx.core.view.ViewCompat.dispatchApplyWindowInsets(root, imeInsets)
            }
            composeTestRule.waitForIdle()

            val imeActiveBounds = composeTestRule
                .onNodeWithTag("webview_tab_viewport")
                .fetchSemanticsNode()
                .boundsInRoot
            val imeActiveHeightPx = imeActiveBounds.bottom - imeActiveBounds.top
            assertTrue(
                "WebView viewport must shrink when keyboard is active (was=$fullHeightPx, now=$imeActiveHeightPx)",
                imeActiveHeightPx < fullHeightPx
            )

            // Verify pool IME state toggling does not throw and safely clears on inactive keyboard
            pool.updateImeState(tabId = webTab.id, imeVisible = true, extraBottomMarginDp = 40)
            pool.ensureFocusedInputVisible(webTab.id)
            pool.updateImeState(tabId = webTab.id, imeVisible = false)
        } finally {
            pool.destroyAll()
        }
    }

    @Test
    fun `BookmarksOverlay redesigned bookmark blocks display full-width readable names above action bar`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }
        viewModel.addBookmark(
            title = "Engineering Documentation & API Reference Portal",
            url = "https://developer.example.com/docs/guides/reference"
        )
        val savedBookmark = withTimeout(5_000) {
            viewModel.bookmarks.first { it.isNotEmpty() }.first()
        }
        viewModel.createBookmarkFolder("Docs", assignBookmarkId = savedBookmark.id)
        withTimeout(5_000) {
            viewModel.bookmarks.first { it.firstOrNull { b -> b.id == savedBookmark.id }?.folderId != null }
        }

        val docsFolder = withTimeout(5_000) {
            viewModel.bookmarkFolders.first { it.any { f -> f.name == "Docs" } }
        }.first { it.name == "Docs" }

        val pool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onProgressChanged(tabId: String, progress: Float) = Unit
                override fun onTitleReceived(tabId: String, title: String) = Unit
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onPageError(tabId: String, error: WebPageError) = Unit
                override fun onDownloadRequested(request: DownloadRequest) = Unit
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
                override fun onBlockedScheme(message: String) = Unit
                override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
            }
        )

        try {
            viewModel.showOverlay(BrowserOverlay.BOOKMARKS)
            var minTitleWidthPx = 0f
            composeTestRule.setContent {
                val density = androidx.compose.ui.platform.LocalDensity.current
                minTitleWidthPx = with(density) { androidx.compose.ui.unit.Dp(200f).toPx() }
                Box(
                    modifier = Modifier
                        .width(360.dp)
                        .height(720.dp)
                ) {
                    MdjMiniBrowserTheme(themeMode = ThemeMode.DARK) {
                        val snackbarHostState = remember { SnackbarHostState() }
                        BrowserScreen(
                            viewModel = viewModel,
                            webViewPool = pool,
                            snackbarHostState = snackbarHostState,
                            onOpenSystemDownloads = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()

            // Open the Docs folder card to inspect the redesigned bookmark card inside it
            composeTestRule.onNodeWithTag("bookmark_folder_card_${docsFolder.id}").performClick()
            composeTestRule.waitForIdle()

            val itemBounds = composeTestRule.onNodeWithTag("bookmark_item_${savedBookmark.id}").fetchSemanticsNode().boundsInRoot
            val titleNode = composeTestRule.onNodeWithTag("bookmark_title_${savedBookmark.id}", useUnmergedTree = true)
            val titleSem = titleNode.fetchSemanticsNode()
            val titleBounds = titleSem.boundsInRoot
            assertTrue(
                "Title bounds invalid: itemBounds=$itemBounds titleBounds=$titleBounds placed=${titleSem.layoutInfo.isPlaced}",
                titleSem.layoutInfo.isPlaced && (titleBounds.right - titleBounds.left) > 0f && (titleBounds.bottom - titleBounds.top) > 0f
            )
            titleNode.assertIsDisplayed()
            val titleWidthPx = titleBounds.right - titleBounds.left
            assertTrue(
                "Bookmark title must span wide without being crushed by action icons (widthPx=$titleWidthPx, min=$minTitleWidthPx, itemBounds=$itemBounds, titleBounds=$titleBounds)",
                titleWidthPx >= minTitleWidthPx
            )

            // All 5 actions sit on the footer strip below the title & folder badge
            val moveNode = composeTestRule.onNodeWithTag("bookmark_move_folder_${savedBookmark.id}")
            moveNode.assertIsDisplayed()
            val moveBounds = moveNode.fetchSemanticsNode().boundsInRoot
            assertTrue(
                "Action buttons must sit below the bookmark title block (titleBottom=${titleBounds.bottom}, moveTop=${moveBounds.top})",
                moveBounds.top >= titleBounds.bottom
            )
            composeTestRule.onNodeWithTag("bookmark_protect_${savedBookmark.id}").assertIsDisplayed()
            composeTestRule.onNodeWithTag("bookmark_share_${savedBookmark.id}").assertIsDisplayed()
            composeTestRule.onNodeWithTag("bookmark_new_tab_${savedBookmark.id}").assertIsDisplayed()
            composeTestRule.onNodeWithTag("bookmark_delete_${savedBookmark.id}").assertIsDisplayed()
        } finally {
            pool.destroyAll()
        }
    }

    @Test
    fun `microphoneAccessAndGoogleVoiceInput_permissionsHomeAddressMenuAndSitePromptWorkEndToEnd`() = runBlocking<Unit> {
        // 1. Verify RECORD_AUDIO and MODIFY_AUDIO_SETTINGS are declared in AndroidManifest
        @Suppress("DEPRECATION")
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS
        )
        val declaredPermissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(declaredPermissions.contains(android.Manifest.permission.RECORD_AUDIO))
        assertTrue(declaredPermissions.contains(android.Manifest.permission.MODIFY_AUDIO_SETTINGS))

        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }

        val emittedCommands = mutableListOf<BrowserCommand>()
        val emittedSnackbars = mutableListOf<String>()
        val cmdJob = async(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.collect { emittedCommands.add(it) }
        }
        val snackJob = async(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            viewModel.snackbarMessages.collect { emittedSnackbars.add(it) }
        }

        var receivedWebPermissionTabId: String? = null
        var canceledPermissionCount = 0
        val pool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onProgressChanged(tabId: String, progress: Float) = Unit
                override fun onTitleReceived(tabId: String, title: String) = Unit
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onPageError(tabId: String, error: WebPageError) = Unit
                override fun onDownloadRequested(request: DownloadRequest) = Unit
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
                override fun onBlockedScheme(message: String) = Unit
                override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
                override fun onPermissionRequest(tabId: String, request: android.webkit.PermissionRequest) {
                    receivedWebPermissionTabId = tabId
                    request.deny()
                }
                override fun onPermissionRequestCanceled(request: android.webkit.PermissionRequest) {
                    canceledPermissionCount++
                }
            }
        )

        try {
            composeTestRule.setContent {
                Box(
                    modifier = Modifier
                        .width(400.dp)
                        .height(780.dp)
                ) {
                    MdjMiniBrowserTheme(themeMode = ThemeMode.DARK) {
                        val snackbarHostState = remember { SnackbarHostState() }
                        BrowserScreen(
                            viewModel = viewModel,
                            webViewPool = pool,
                            snackbarHostState = snackbarHostState,
                            onOpenSystemDownloads = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()

            // 2. Home screen Google search bar shows Voice Search mic button -> clicking emits StartVoiceInput
            composeTestRule.onNodeWithTag("home_voice_search_button").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            assertTrue(emittedCommands.any { it is BrowserCommand.StartVoiceInput })

            // 3. Recognized voice result navigates active tab cleanly
            viewModel.onVoiceInputResult("jetpack compose voice search")
            val navigatedTab = withTimeout(5_000) {
                viewModel.uiState.first { !it.activeTab.isHomePage }.activeTab
            }
            assertTrue(navigatedTab.url.contains("jetpack"))
            assertTrue(navigatedTab.url.contains("voice"))
            composeTestRule.waitForIdle()

            // 4. WebChromeClient forwards onPermissionRequest & onPermissionRequestCanceled
            val webView = pool.getOrCreateWebView(navigatedTab.id, initialUrlToLoad = navigatedTab.url)
            var deniedByWebClient = false
            val fakeAudioRequest = object : android.webkit.PermissionRequest() {
                override fun getOrigin(): android.net.Uri = android.net.Uri.parse("https://www.google.com/")
                override fun getResources(): Array<String> = arrayOf(RESOURCE_AUDIO_CAPTURE)
                override fun grant(resources: Array<out String>?) = Unit
                override fun deny() {
                    deniedByWebClient = true
                }
            }
            webView.webChromeClient?.onPermissionRequest(fakeAudioRequest)
            webView.webChromeClient?.onPermissionRequestCanceled(fakeAudioRequest)
            assertEquals(navigatedTab.id, receivedWebPermissionTabId)
            assertTrue(deniedByWebClient)
            assertEquals(1, canceledPermissionCount)

            // 5. Focusing address bar and clearing URL exposes Google voice input button
            emittedCommands.clear()
            composeTestRule.onNodeWithTag("address_bar_input").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("address_clear_button").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("address_voice_search_button").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            assertTrue(emittedCommands.any { it is BrowserCommand.StartVoiceInput })

            // 6. SiteMicrophonePromptDialog: Block, Allow Once, and Always Allow (persisting origin)
            viewModel.showSiteMicrophonePrompt(
                tabId = navigatedTab.id,
                origin = "https://www.google.com",
                host = "www.google.com"
            )
            composeTestRule.waitForIdle()
            emittedCommands.clear()
            composeTestRule.onNodeWithTag("site_mic_block").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            assertNull(viewModel.pendingSiteMicPrompt.value)
            assertTrue(
                emittedCommands.any {
                    it is BrowserCommand.ResolvePendingWebMicPermission && !it.allow
                }
            )

            viewModel.showSiteMicrophonePrompt(
                tabId = navigatedTab.id,
                origin = "https://www.google.com",
                host = "www.google.com"
            )
            composeTestRule.waitForIdle()
            emittedCommands.clear()
            composeTestRule.onNodeWithTag("site_mic_allow_once").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            assertTrue(
                emittedCommands.any {
                    it is BrowserCommand.ResolvePendingWebMicPermission && it.allow && !it.rememberOrigin
                }
            )

            viewModel.showSiteMicrophonePrompt(
                tabId = navigatedTab.id,
                origin = "https://www.google.com",
                host = "www.google.com"
            )
            composeTestRule.waitForIdle()
            emittedCommands.clear()
            composeTestRule.onNodeWithTag("site_mic_allow_always").assertIsDisplayed().performClick()
            composeTestRule.waitForIdle()
            withTimeout(5_000) {
                viewModel.microphonePreferences.first { it.allowedOrigins.contains("https://www.google.com") }
            }
            assertTrue(
                emittedCommands.any {
                    it is BrowserCommand.ResolvePendingWebMicPermission && it.allow && it.rememberOrigin
                }
            )

            // 7. BrowserMenuOverlay Microphone & Voice Input card controls
            viewModel.refreshMicrophonePermission(false)
            viewModel.showOverlay(BrowserOverlay.MENU)
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("menu_microphone_switch").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("menu_microphone_status", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
            emittedCommands.clear()
            composeTestRule.onNodeWithTag("menu_microphone_grant_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            assertTrue(emittedCommands.any { it is BrowserCommand.RequestMicrophonePermission })

            // Permanent denial routes grant button to Android App Settings
            viewModel.onMicrophonePermissionResult(granted = false, permanentlyDenied = true)
            composeTestRule.waitForIdle()
            emittedCommands.clear()
            composeTestRule.onNodeWithTag("menu_microphone_grant_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            assertTrue(emittedCommands.any { it is BrowserCommand.OpenAppStorageSettings })

            // Grant permission & reset remembered site permissions
            viewModel.onMicrophonePermissionResult(granted = true, permanentlyDenied = false)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("menu_microphone_reset_sites").performScrollTo().performClick()
            withTimeout(5_000) {
                viewModel.microphonePreferences.first { it.allowedOrigins.isEmpty() }
            }

            // Menu Voice Search button starts voice input
            emittedCommands.clear()
            composeTestRule.onNodeWithTag("menu_voice_search_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            assertTrue(emittedCommands.any { it is BrowserCommand.StartVoiceInput })

            // Disabling microphone switch turns off voice input and shows snackbar if triggered
            composeTestRule.onNodeWithTag("menu_microphone_switch").performScrollTo().performClick()
            withTimeout(5_000) {
                viewModel.microphonePreferences.first { !it.enabled }
            }
            emittedCommands.clear()
            emittedSnackbars.clear()
            viewModel.requestVoiceInput()
            assertFalse(emittedCommands.any { it is BrowserCommand.StartVoiceInput })
            assertTrue(emittedSnackbars.any { it.contains("Microphone", ignoreCase = true) })
        } finally {
            cmdJob.cancel()
            snackJob.cancel()
            pool.destroyAll()
        }
    }

    @Test
    fun `defaultBrowserSupport_manifestRegistrationRoleManagerIncomingLinksAndMenuWorkEndToEnd`() = runBlocking<Unit> {
        val pm = context.packageManager

        // 1. Verify full Android browser registration in AndroidManifest.xml (HTTP, HTTPS, typed HTML, APP_BROWSER)
        val httpsViewIntent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://example.org/article")
        ).apply {
            addCategory(android.content.Intent.CATEGORY_DEFAULT)
            addCategory(android.content.Intent.CATEGORY_BROWSABLE)
        }
        val httpViewIntent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("http://example.org/article")
        ).apply {
            addCategory(android.content.Intent.CATEGORY_DEFAULT)
            addCategory(android.content.Intent.CATEGORY_BROWSABLE)
        }
        val typedHtmlViewIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(android.net.Uri.parse("https://example.org/report.html"), "text/html")
            addCategory(android.content.Intent.CATEGORY_DEFAULT)
            addCategory(android.content.Intent.CATEGORY_BROWSABLE)
        }
        val appBrowserIntent = android.content.Intent(android.content.Intent.ACTION_MAIN).apply {
            addCategory(android.content.Intent.CATEGORY_DEFAULT)
            addCategory(android.content.Intent.CATEGORY_APP_BROWSER)
        }

        assertTrue(pm.queryIntentActivities(httpsViewIntent, 0).any { it.activityInfo.packageName == context.packageName })
        assertTrue(pm.queryIntentActivities(httpViewIntent, 0).any { it.activityInfo.packageName == context.packageName })
        assertTrue(pm.queryIntentActivities(typedHtmlViewIntent, 0).any { it.activityInfo.packageName == context.packageName })
        assertTrue(pm.queryIntentActivities(appBrowserIntent, 0).any { it.activityInfo.packageName == context.packageName })
        assertTrue(DefaultBrowserHelper.isBrowserRegistrationEligible(context))

        // 2. Verify DefaultBrowserHelper RoleManager / Settings intent resolution & special query incoming URL extraction
        val status = DefaultBrowserHelper.checkStatus(context)
        assertTrue(status.isBrowserEligible)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(android.app.role.RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_BROWSER)) {
                assertEquals(DefaultBrowserCapability.ROLE_MANAGER, status.capability)
                assertNotNull(DefaultBrowserHelper.createRoleRequestIntent(context))
            }
        }
        val specialQueryIntent = android.content.Intent(
            android.content.Intent.ACTION_VIEW,
            android.net.Uri.parse("https://example.org/watch?v=123&tag=a|b")
        ).apply {
            addCategory(android.content.Intent.CATEGORY_DEFAULT)
            addCategory(android.content.Intent.CATEGORY_BROWSABLE)
        }
        assertEquals(
            IncomingLinkResult.ValidUrl("https://example.org/watch?v=123&tag=a|b"),
            BrowserShareHelper.extractIncomingLink(specialQueryIntent)
        )

        // 3. ViewModel default browser state transitions (request, canceled, approved, already default)
        val viewModel = createViewModel()
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }
        val emittedCommands = mutableListOf<BrowserCommand>()
        val emittedSnackbars = mutableListOf<String>()
        val cmdJob = async(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.collect { emittedCommands.add(it) }
        }
        val snackJob = async(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            viewModel.snackbarMessages.collect { emittedSnackbars.add(it) }
        }

        val pool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onProgressChanged(tabId: String, progress: Float) = Unit
                override fun onTitleReceived(tabId: String, title: String) = Unit
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onPageError(tabId: String, error: WebPageError) = Unit
                override fun onDownloadRequested(request: DownloadRequest) = Unit
                override fun onShowFileChooser(
                    filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>,
                    acceptTypes: Array<String>,
                    allowMultiple: Boolean
                ): Boolean = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
                override fun onBlockedScheme(message: String) = Unit
                override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
            }
        )

        try {
            viewModel.refreshDefaultBrowserStatus(
                DefaultBrowserStatus(
                    isDefaultBrowser = false,
                    isBrowserEligible = true,
                    capability = DefaultBrowserCapability.ROLE_MANAGER,
                    currentDefaultAppLabel = "Chrome"
                )
            )
            composeTestRule.setContent {
                Box(
                    modifier = Modifier
                        .width(400.dp)
                        .height(780.dp)
                ) {
                    MdjMiniBrowserTheme(themeMode = ThemeMode.DARK) {
                        val snackbarHostState = remember { SnackbarHostState() }
                        BrowserScreen(
                            viewModel = viewModel,
                            webViewPool = pool,
                            snackbarHostState = snackbarHostState,
                            onOpenSystemDownloads = {}
                        )
                    }
                }
            }
            composeTestRule.waitForIdle()

            // 4. Open Browser Menu -> verify "Set as Default Browser" card + status + click action
            viewModel.showOverlay(BrowserOverlay.MENU)
            composeTestRule.waitForIdle()

            composeTestRule.onNodeWithTag("menu_default_browser_card").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithText("Set as Default Browser", useUnmergedTree = true).assertIsDisplayed()
            composeTestRule.onNodeWithText("Not default • Currently Chrome", useUnmergedTree = true).assertIsDisplayed()

            emittedCommands.clear()
            composeTestRule.onNodeWithTag("menu_default_browser_action").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            assertTrue(emittedCommands.any { it is BrowserCommand.RequestSetDefaultBrowser })

            // Simulate user canceling RoleManager prompt -> status stays non-default & message informs user
            emittedSnackbars.clear()
            viewModel.onDefaultBrowserRoleResult(
                wasCanceled = true,
                status = DefaultBrowserStatus(
                    isDefaultBrowser = false,
                    isBrowserEligible = true,
                    capability = DefaultBrowserCapability.ROLE_MANAGER
                )
            )
            composeTestRule.waitForIdle()
            assertFalse(viewModel.defaultBrowserStatus.value.isDefaultBrowser)
            assertTrue(emittedSnackbars.any { it.contains("canceled", ignoreCase = true) })

            // Simulate user approving MDJ Mini Browser as default -> UI reflects Active state
            emittedSnackbars.clear()
            viewModel.onDefaultBrowserRoleResult(
                wasCanceled = false,
                status = DefaultBrowserStatus(
                    isDefaultBrowser = true,
                    isBrowserEligible = true,
                    capability = DefaultBrowserCapability.ROLE_MANAGER
                )
            )
            composeTestRule.waitForIdle()
            assertTrue(viewModel.defaultBrowserStatus.value.isDefaultBrowser)
            composeTestRule.onNodeWithText("Active • MDJ Mini Browser is your default browser", useUnmergedTree = true).assertIsDisplayed()
            composeTestRule.onNodeWithText("Default", useUnmergedTree = true).assertIsDisplayed()

            // Tapping again when already default does not re-emit RequestSetDefaultBrowser
            emittedCommands.clear()
            emittedSnackbars.clear()
            viewModel.requestSetDefaultBrowser()
            assertFalse(emittedCommands.any { it is BrowserCommand.RequestSetDefaultBrowser })
            assertTrue(emittedSnackbars.any { it.contains("already", ignoreCase = true) })

            // 5. Cold launch & warm launch incoming WhatsApp-style links without duplicate tabs
            viewModel.dismissOverlay()
            composeTestRule.waitForIdle()
            viewModel.openIncomingExternalUrl("https://example.org/watch?v=123&tag=a|b")
            val firstTabState = withTimeout(5_000) {
                viewModel.uiState.first { it.activeTab.url == "https://example.org/watch?v=123&tag=a|b" }
            }
            assertEquals(1, firstTabState.tabs.size)

            // Trailing slash variation focuses the existing tab cleanly
            viewModel.openIncomingExternalUrl("https://example.org/watch?v=123&tag=a|b/")
            val dedupedState = withTimeout(5_000) {
                viewModel.uiState.first { it.activeTab.url == "https://example.org/watch?v=123&tag=a|b/" }
            }
            assertEquals(1, dedupedState.tabs.size)

            // Different incoming link while already browsing opens a new tab cleanly
            viewModel.openIncomingExternalUrl("https://developer.android.com/reference")
            val secondTabState = withTimeout(5_000) {
                viewModel.uiState.first { it.activeTab.url == "https://developer.android.com/reference" }
            }
            assertEquals(2, secondTabState.tabs.size)
        } finally {
            cmdJob.cancel()
            snackJob.cancel()
            pool.destroyAll()
        }
    }

    @Test
    fun `back button navigates full history closes exhausted tab restores MRU tab without reload and exits on last tab`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val emittedCommands = mutableListOf<BrowserCommand>()
        val cmdJob = async(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.collect { emittedCommands.add(it) }
        }

        val pool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onProgressChanged(tabId: String, progress: Float) = Unit
                override fun onTitleReceived(tabId: String, title: String) = Unit
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onPageError(tabId: String, error: WebPageError) = Unit
                override fun onDownloadRequested(request: DownloadRequest) = Unit
                override fun onShowFileChooser(filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>, acceptTypes: Array<String>, allowMultiple: Boolean) = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
                override fun onBlockedScheme(message: String) = Unit
                override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
            }
        )

        try {
            // Tab A visits a1 -> a2 -> a3
            val tabAId = viewModel.uiState.value.activeTabId
            viewModel.openUrlInActiveTab("https://example.org/a1")
            viewModel.onWebPageFinished(tabAId, "https://example.org/a1", "A1", canGoBack = false, canGoForward = false)
            viewModel.onWebPageFinished(tabAId, "https://example.org/a2", "A2", canGoBack = true, canGoForward = false)
            viewModel.onWebPageFinished(tabAId, "https://example.org/a3", "A3", canGoBack = true, canGoForward = false)

            // Attach live WebView for Tab A and record scroll state
            val tabAWebView = pool.getOrCreateWebView(tabAId, initialUrlToLoad = "https://example.org/a3", isDesktopMode = false)
            tabAWebView.scrollY = 640

            // Open Tab B in between, then switch focus back to Tab A
            viewModel.openUrlInNewTab("https://example.net/b1")
            val tabBId = withTimeout(5_000) {
                viewModel.uiState.first { it.tabs.size == 2 }.activeTabId
            }
            viewModel.onWebPageFinished(tabBId, "https://example.net/b1", "B1", canGoBack = false, canGoForward = false)

            viewModel.switchTab(tabAId)
            assertEquals(tabAId, viewModel.uiState.value.activeTabId)

            // From Tab A, open Tab C (simulating long-press Open in new tab) and browse c1 -> c2 -> c3
            viewModel.openUrlInNewTab("https://example.com/c1")
            val tabCId = withTimeout(5_000) {
                viewModel.uiState.first { it.tabs.size == 3 }.activeTabId
            }
            viewModel.onWebPageFinished(tabCId, "https://example.com/c1", "C1", canGoBack = false, canGoForward = false)
            viewModel.onWebPageFinished(tabCId, "https://example.com/c2", "C2", canGoBack = true, canGoForward = false)
            viewModel.onWebPageFinished(tabCId, "https://example.com/c3", "C3", canGoBack = true, canGoForward = false)

            // 1. Normal webpage navigation priority on Tab C (c3 -> c2 -> c1)
            emittedCommands.clear()
            assertTrue(viewModel.goBack())
            assertTrue(emittedCommands.any { it == BrowserCommand.GoBack(tabCId) })
            assertEquals(3, viewModel.uiState.value.tabs.size)
            viewModel.onWebPageFinished(tabCId, "https://example.com/c2", "C2", canGoBack = true, canGoForward = true)

            emittedCommands.clear()
            assertTrue(viewModel.goBack())
            assertTrue(emittedCommands.any { it == BrowserCommand.GoBack(tabCId) })
            assertEquals(3, viewModel.uiState.value.tabs.size)
            viewModel.onWebPageFinished(tabCId, "https://example.com/c1", "C1", canGoBack = false, canGoForward = true)

            // 2. Tab C has reached its first webpage (no back history) -> Back closes Tab C and switches to previously active Tab A (NOT Tab B, NOT Home)
            emittedCommands.clear()
            assertTrue(viewModel.goBack())
            val afterClosingC = withTimeout(5_000) {
                viewModel.uiState.first { it.tabs.size == 2 }
            }
            assertEquals(tabAId, afterClosingC.activeTabId)
            assertFalse("Must not navigate to home page", afterClosingC.activeTab.isHomePage)
            assertTrue(emittedCommands.any { it == BrowserCommand.DestroyTab(tabCId) })
            assertFalse(
                "Previously active Tab A must not be reloaded",
                emittedCommands.any { (it is BrowserCommand.LoadUrl && it.tabId == tabAId) || (it is BrowserCommand.Reload && it.tabId == tabAId) }
            )

            // 3. Restored Tab A retains URL, history flags, WebView instance, and scroll position
            assertEquals("https://example.org/a3", afterClosingC.activeTab.url)
            assertTrue(afterClosingC.activeTab.canGoBackInWebView)
            val restoredWebView = pool.getOrCreateWebView(tabAId, initialUrlToLoad = afterClosingC.activeTab.url, isDesktopMode = false)
            assertTrue(restoredWebView === tabAWebView)
            assertEquals(640, restoredWebView.scrollY)

            // Navigate Tab A back through full history (a3 -> a2 -> a1)
            emittedCommands.clear()
            assertTrue(viewModel.goBack())
            assertTrue(emittedCommands.any { it == BrowserCommand.GoBack(tabAId) })
            viewModel.onWebPageFinished(tabAId, "https://example.org/a2", "A2", canGoBack = true, canGoForward = true)

            emittedCommands.clear()
            assertTrue(viewModel.goBack())
            assertTrue(emittedCommands.any { it == BrowserCommand.GoBack(tabAId) })
            viewModel.onWebPageFinished(tabAId, "https://example.org/a1", "A1", canGoBack = false, canGoForward = true)

            // Exhausting Tab A history closes Tab A and restores Tab B
            emittedCommands.clear()
            assertTrue(viewModel.goBack())
            val afterClosingA = withTimeout(5_000) {
                viewModel.uiState.first { it.tabs.size == 1 }
            }
            assertEquals(tabBId, afterClosingA.activeTabId)
            assertEquals("https://example.net/b1", afterClosingA.activeTab.url)
            assertFalse(afterClosingA.activeTab.isHomePage)
            assertTrue(emittedCommands.any { it == BrowserCommand.DestroyTab(tabAId) })

            // 4. Last remaining tab with no backward history -> returns false and never shows Home
            assertFalse(afterClosingA.canHandleSystemBack)
            assertFalse(afterClosingA.canToolbarGoBack)
            emittedCommands.clear()
            assertFalse(viewModel.goBack())
            assertEquals(1, viewModel.uiState.value.tabs.size)
            assertEquals(tabBId, viewModel.uiState.value.activeTabId)
            assertFalse(viewModel.uiState.value.activeTab.isHomePage)
            assertTrue(emittedCommands.none { it is BrowserCommand.DestroyTab })
        } finally {
            cmdJob.cancel()
            pool.destroyAll()
        }
    }

    @Test
    fun `system back dispatcher and toolbar back stay consistent with SPA history and single tab exit`() = runBlocking<Unit> {
        val viewModel = createViewModel()
        withTimeout(5_000) { viewModel.uiState.first { it.isInitialized } }

        val emittedCommands = mutableListOf<BrowserCommand>()
        val cmdJob = async(context = Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.collect { emittedCommands.add(it) }
        }
        val pool = BrowserWebViewPool(
            activityContext = context,
            callbacks = object : WebViewCallbacks {
                override fun onPageStarted(tabId: String, url: String, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onProgressChanged(tabId: String, progress: Float) = Unit
                override fun onTitleReceived(tabId: String, title: String) = Unit
                override fun onPageFinished(tabId: String, url: String, title: String?, canGoBack: Boolean, canGoForward: Boolean) = Unit
                override fun onPageError(tabId: String, error: WebPageError) = Unit
                override fun onDownloadRequested(request: DownloadRequest) = Unit
                override fun onShowFileChooser(filePathCallback: android.webkit.ValueCallback<Array<android.net.Uri>>, acceptTypes: Array<String>, allowMultiple: Boolean) = false
                override fun onLinkLongPressed(target: LinkContextMenuTarget) = Unit
                override fun onBlockedScheme(message: String) = Unit
                override fun onAdBlocked(tabId: String, blockedUrl: String) = Unit
                override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) = Unit
                override fun onLoginFormDetected(tabId: String, pageUrl: String, hasUsernameField: Boolean, hasPasswordField: Boolean) = Unit
                override fun onCredentialsSubmitted(tabId: String, pageUrl: String, username: String, password: String) = Unit
            }
        )

        val exitFallbackCount = AtomicInteger(0)
        val backDispatcher = OnBackPressedDispatcher {
            exitFallbackCount.incrementAndGet()
        }

        try {
            composeTestRule.setContent {
                val lifecycleOwner = LocalLifecycleOwner.current
                val backOwner = remember(lifecycleOwner, backDispatcher) {
                    object : OnBackPressedDispatcherOwner {
                        override val lifecycle = lifecycleOwner.lifecycle
                        override val onBackPressedDispatcher = backDispatcher
                    }
                }
                CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides backOwner) {
                    Box(
                        modifier = Modifier
                            .width(400.dp)
                            .height(780.dp)
                    ) {
                        MdjMiniBrowserTheme(themeMode = ThemeMode.DARK) {
                            val snackbarHostState = remember { SnackbarHostState() }
                            BrowserScreen(
                                viewModel = viewModel,
                                webViewPool = pool,
                                snackbarHostState = snackbarHostState,
                                onOpenSystemDownloads = {}
                            )
                        }
                    }
                }
            }
            composeTestRule.waitForIdle()

            // Initial single Home tab -> system BackHandler disabled (standard exit), toolbar Back disabled
            assertFalse(backDispatcher.hasEnabledCallbacks())
            composeTestRule.onNodeWithTag("bottom_toolbar_expand_handle").performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("nav_back_button").assertIsNotEnabled()

            // Load first webpage in Tab 1 -> single tab with no backward history still exits (NOT returning to Home)
            val tab1Id = viewModel.uiState.value.activeTabId
            viewModel.openUrlInActiveTab("https://example.org/home")
            viewModel.onWebPageFinished(tab1Id, "https://example.org/home", "Org", canGoBack = false, canGoForward = false)
            composeTestRule.waitForIdle()
            assertFalse(backDispatcher.hasEnabledCallbacks())

            // SPA navigation updates history -> both BackHandler and toolbar Back become enabled
            viewModel.onWebNavigationHistoryChanged(
                tabId = tab1Id,
                url = "https://example.org/home#section",
                canGoBack = true,
                canGoForward = false
            )
            composeTestRule.waitForIdle()
            assertTrue(backDispatcher.hasEnabledCallbacks())
            viewModel.setBottomToolbarExpanded(true)
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("nav_back_button").assertIsEnabled()

            // Open Tab 2 via new tab while Tab 1 retains SPA state -> press system Back via OnBackPressedDispatcher
            viewModel.openUrlInNewTab("https://example.com/article")
            val tab2Id = withTimeout(5_000) {
                viewModel.uiState.first { it.tabs.size == 2 }.activeTabId
            }
            viewModel.onWebPageFinished(tab2Id, "https://example.com/article", "Article", canGoBack = false, canGoForward = false)
            composeTestRule.waitForIdle()
            assertTrue(backDispatcher.hasEnabledCallbacks())

            // Overlay takes priority over closing Tab 2
            viewModel.showOverlay(BrowserOverlay.MENU)
            composeTestRule.waitForIdle()
            composeTestRule.runOnUiThread {
                backDispatcher.onBackPressed()
            }
            composeTestRule.waitForIdle()
            assertEquals(BrowserOverlay.NONE, viewModel.uiState.value.activeOverlay)
            assertEquals(2, viewModel.uiState.value.tabs.size)
            assertEquals(0, exitFallbackCount.get())

            // Pressing system Back again closes Tab 2 and restores Tab 1 without reloading
            emittedCommands.clear()
            composeTestRule.runOnUiThread {
                backDispatcher.onBackPressed()
            }
            composeTestRule.waitForIdle()
            assertEquals(1, viewModel.uiState.value.tabs.size)
            assertEquals(tab1Id, viewModel.uiState.value.activeTabId)
            assertEquals("https://example.org/home#section", viewModel.uiState.value.activeTab.url)
            assertTrue(emittedCommands.none { it is BrowserCommand.LoadUrl && it.tabId == tab1Id })
            assertEquals(0, exitFallbackCount.get())

            // Pressing system Back on Tab 1 navigates SPA history back
            emittedCommands.clear()
            composeTestRule.runOnUiThread {
                backDispatcher.onBackPressed()
            }
            composeTestRule.waitForIdle()
            assertTrue(emittedCommands.any { it == BrowserCommand.GoBack(tab1Id) })
            assertEquals(0, exitFallbackCount.get())

            // Once SPA history reaches start of Tab 1, BackHandler yields to system exit without showing Home
            viewModel.onWebNavigationHistoryChanged(
                tabId = tab1Id,
                url = "https://example.org/home",
                canGoBack = false,
                canGoForward = true
            )
            composeTestRule.waitForIdle()
            assertFalse(backDispatcher.hasEnabledCallbacks())
            composeTestRule.runOnUiThread {
                backDispatcher.onBackPressed()
            }
            composeTestRule.waitForIdle()
            assertEquals(1, exitFallbackCount.get())
            assertFalse(viewModel.uiState.value.activeTab.isHomePage)
        } finally {
            cmdJob.cancel()
            pool.destroyAll()
        }
    }

    @Test
    fun `glossy launcher and widget resources inflate cleanly in light and dark modes`() {
        // Verify adaptive launcher foreground, background, brand medallion, and mipmaps
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_mdj_wolf_glossy_1797236004789))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_background))
        assertNotNull(ContextCompat.getDrawable(context, R.drawable.ic_launcher_foreground))
        assertNotNull(ContextCompat.getDrawable(context, R.mipmap.ic_launcher))
        assertNotNull(ContextCompat.getDrawable(context, R.mipmap.ic_launcher_round))

        val lightConfig = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_NO
        }
        val darkConfig = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
        }
        val lightContext = context.createConfigurationContext(lightConfig)
        val darkContext = context.createConfigurationContext(darkConfig)

        val widgetDrawableIds = listOf(
            R.drawable.ic_widget_search,
            R.drawable.ic_widget_add,
            R.drawable.ic_widget_bookmarks,
            R.drawable.ic_widget_downloads,
            R.drawable.widget_mdj_background,
            R.drawable.widget_search_pill_bg,
            R.drawable.widget_action_chip_bg,
            R.drawable.widget_badge_bg
        )
        listOf(lightContext, darkContext).forEach { themedCtx ->
            widgetDrawableIds.forEach { resId ->
                val drawable = ContextCompat.getDrawable(themedCtx, resId)
                assertNotNull("Expected glossy widget drawable $resId to inflate", drawable)
            }
            val remoteViews = MdjBrowserWidgetProvider.buildRemoteViews(themedCtx, options = null)
            val inflated = remoteViews.apply(themedCtx, android.widget.FrameLayout(themedCtx))
            assertNotNull(inflated.findViewById<android.view.View>(R.id.widget_search_container))
            assertNotNull(inflated.findViewById<android.view.View>(R.id.widget_action_new_tab))
            assertNotNull(inflated.findViewById<android.view.View>(R.id.widget_action_bookmarks))
            assertNotNull(inflated.findViewById<android.view.View>(R.id.widget_action_downloads))
        }
    }

    @Test
    fun `glossy compose icons render across home menu and overlays in light and dark modes`() {
        val sampleShortcuts = listOf(
            WebsiteShortcut(
                id = "sc_1",
                title = "Bookmarks",
                url = "",
                badgeText = "BM",
                accentHex = 0xFF38BDF8L,
                actionType = ShortcutActionType.OPEN_BOOKMARKS,
                position = 0
            ),
            WebsiteShortcut(
                id = "sc_2",
                title = "MDJ",
                url = "https://example.org",
                badgeText = "MD",
                accentHex = 0xFF10B981L,
                actionType = ShortcutActionType.OPEN_URL,
                position = 1
            )
        )
        val sampleFolders = listOf(BookmarkFolderEntity(id = 1L, name = "Reading", createdAt = 1L))
        val sampleBookmarks = listOf(
            BookmarkEntity(
                id = 1L,
                title = "Example",
                url = "https://example.org",
                createdAt = 1L,
                folderId = 1L,
                isProtected = true
            ),
            BookmarkEntity(
                id = 2L,
                title = "Docs",
                url = "https://example.com/docs",
                createdAt = 2L,
                folderId = null,
                isProtected = false
            )
        )
        val sampleCredentials = listOf(
            SavedCredentialSummary(
                id = 1L,
                host = "example.org",
                registrableDomain = "example.org",
                originUrl = "https://example.org",
                username = "user@example.org",
                isHttps = true,
                createdAt = 1L,
                updatedAt = 1L,
                lastUsedAt = 1L
            )
        )
        val sampleEntries = listOf(
            ExplorerEntry(
                id = "doc_1",
                name = "report.pdf",
                isDirectory = false,
                uriString = "file:///tmp/report.pdf",
                mimeType = "application/pdf",
                sizeBytes = 2048L,
                modifiedAt = 1L,
                folderLabel = "Downloads",
                folderPathOrUri = "/tmp"
            )
        )

        var activeTheme by androidx.compose.runtime.mutableStateOf(ThemeMode.DARK)
        var screenSection by androidx.compose.runtime.mutableStateOf(0)

        composeTestRule.setContent {
            MdjMiniBrowserTheme(themeMode = activeTheme) {
                when (screenSection) {
                    0 -> BrowserHomeScreen(
                        bookmarks = sampleBookmarks,
                        shortcuts = sampleShortcuts,
                        isSecurityConfigured = false,
                        isVaultUnlocked = false,
                        themeMode = activeTheme,
                        onSearchOrUrlSubmit = {},
                        onOpenShortcut = {},
                        onAddShortcut = { _, _, _, _, _ -> },
                        onUpdateShortcut = { _, _, _, _, _, _ -> },
                        onRemoveShortcut = {},
                        onMoveShortcut = { _, _ -> },
                        onOpenShortcutSettings = {},
                        onOpenBookmark = {},
                        onShareBookmark = { _, _ -> },
                        onViewAllBookmarks = {},
                        onToggleTheme = {},
                        onVoiceSearchClick = {},
                        contentPadding = PaddingValues(0.dp)
                    )
                    1 -> BrowserMenuOverlay(
                        activeTab = BrowserTabState(id = "t1", url = "https://example.org", title = "Example", isHomePage = false),
                        isBookmarked = true,
                        bookmarkCount = 2,
                        historyCount = 4,
                        shortcutCount = 2,
                        savedPasswordCount = 1,
                        downloadCount = 1,
                        activeDownloadCount = 0,
                        themeMode = activeTheme,
                        downloadPreferences = DownloadPreferences(),
                        securityPreferences = SecurityPreferencesData(),
                        adBlockerPreferences = AdBlockerPreferences(enabled = true, totalBlockedCount = 12L),
                        microphonePreferences = MicrophonePreferences(enabled = true),
                        isMicrophonePermissionGranted = true,
                        defaultBrowserStatus = DefaultBrowserStatus(isBrowserEligible = true, isDefaultBrowser = false),
                        storageStatusBadge = "Granted",
                        isVaultUnlocked = true,
                        onDismiss = {},
                        onNewTab = {},
                        onToggleBookmark = {},
                        onShareCurrentPage = {},
                        onReload = {},
                        onOpenBookmarks = {},
                        onOpenHistory = {},
                        onOpenDownloads = {},
                        onOpenShortcutSettings = {},
                        onOpenSecuritySettings = {},
                        onOpenStorageSettings = {},
                        onToggleAdBlocker = {},
                        onToggleSiteAdBlocker = {},
                        onResetAdBlockerStats = {},
                        onSelectTheme = {},
                        onSelectDownloadMode = {},
                        onPickCustomDownloadFolder = {},
                        onClearBrowsingData = {}
                    )
                    2 -> BookmarksOverlay(
                        bookmarks = sampleBookmarks,
                        folders = sampleFolders,
                        isSecurityConfigured = false,
                        isVaultUnlocked = true,
                        onOpenBookmark = {},
                        onOpenInNewTab = {},
                        onShareBookmark = {},
                        onRemoveBookmark = {},
                        onToggleProtection = {},
                        onUnlockVault = {},
                        onLockVault = {},
                        onOpenSecuritySettings = {},
                        onDismiss = {}
                    )
                    3 -> ShortcutSettingsOverlay(
                        shortcuts = sampleShortcuts,
                        onAddShortcut = { _, _, _, _, _ -> },
                        onUpdateShortcut = { _, _, _, _, _, _ -> },
                        onRemoveShortcut = {},
                        onMoveShortcut = { _, _ -> },
                        onResetDefaults = {},
                        onLaunchShortcut = {},
                        onDismiss = {}
                    )
                    4 -> FileExplorerOverlay(
                        explorerState = FileExplorerUiState(
                            activeSection = FileExplorerSection.DOWNLOADS,
                            deviceDownloadEntries = sampleEntries
                        ),
                        downloadRecords = emptyList(),
                        activeTransfers = emptyList(),
                        onSwitchSection = {},
                        onSelectLocationShortcut = {},
                        onNavigateUp = {},
                        onRefresh = {},
                        onSearchQueryChange = {},
                        onCycleSortOrder = {},
                        onToggleSelectionMode = {},
                        onToggleEntrySelection = {},
                        onOpenEntry = {},
                        onOpenEntryExternally = {},
                        onOpenContainingFolder = {},
                        onShareEntry = {},
                        onDeleteEntries = {},
                        onOpenTransferInApp = {},
                        onOpenTransferFolder = {},
                        onRetryTransfer = {},
                        onDismissTransfer = {},
                        onClearDownloadHistory = {},
                        onOpenStorageSettings = {},
                        onOpenSystemDownloadsFallback = {},
                        onDismiss = {}
                    )
                    5 -> SecuritySettingsOverlay(
                        securityPreferences = SecurityPreferencesData(),
                        biometricCapability = BiometricCapabilityStatus.AVAILABLE,
                        isVaultUnlocked = true,
                        protectedBookmarkCount = 1,
                        savedPasswordCount = 1,
                        feedback = SecurityFeedbackState(),
                        onSaveOrUpdatePassword = { _, _, _ -> },
                        onRemovePassword = {},
                        onToggleBiometrics = {},
                        onToggleHistoryLock = {},
                        onLockVault = {},
                        onUnlockVault = {},
                        onDismiss = {}
                    )
                    6 -> StoragePermissionsOverlay(
                        storageSnapshot = StoragePermissionsSnapshot(
                            isAndroid11Plus = true,
                            hasAllFilesAccess = true,
                            volumes = listOf(
                                StorageVolumeInfo(
                                    id = "primary",
                                    kind = StorageVolumeKind.INTERNAL,
                                    label = "Internal Storage",
                                    state = android.os.Environment.MEDIA_MOUNTED,
                                    isMounted = true,
                                    uuid = "primary-uuid",
                                    rootPath = "/storage/emulated/0"
                                )
                            )
                        ),
                        downloadPreferences = DownloadPreferences(),
                        isLegacyPermissionPermanentlyDenied = false,
                        onRequestLegacyPermission = {},
                        onRequestAllFilesAccess = {},
                        onOpenAppSettings = {},
                        onBrowseInAppFolder = {},
                        onPickVolumeFolder = {},
                        onSelectGrantedFolder = {},
                        onRevokeGrantedFolder = {},
                        onSelectDownloadMode = {},
                        onDismiss = {}
                    )
                    7 -> PasswordManagerOverlay(
                        credentials = sampleCredentials,
                        preferences = PasswordManagerPreferences(),
                        revealedPasswords = emptyMap(),
                        isSecurityConfigured = false,
                        onToggleEnabled = {},
                        onToggleOfferSave = {},
                        onRevealOrHidePassword = {},
                        onCopyUsername = {},
                        onCopyPassword = {},
                        onSaveCredential = { _, _, _, _ -> },
                        onDeleteCredential = {},
                        onClearAllCredentials = {},
                        onOpenSecuritySettings = {},
                        onDismiss = {}
                    )
                }
            }
        }

        listOf(ThemeMode.DARK, ThemeMode.LIGHT).forEach { mode ->
            activeTheme = mode

            screenSection = 0
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithContentDescription("MDJ Mini Browser Logo").assertIsDisplayed()
            composeTestRule.onNodeWithTag("home_search_input").assertIsDisplayed()

            screenSection = 1
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("menu_bookmarks").performScrollTo().assertIsDisplayed()
            composeTestRule.onNodeWithTag("menu_default_browser_card").performScrollTo().assertIsDisplayed()

            screenSection = 2
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("create_bookmark_folder_button").assertIsDisplayed()

            screenSection = 3
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("shortcuts_add_button").assertIsDisplayed()

            screenSection = 4
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("downloads_explorer_overlay").assertIsDisplayed()
            composeTestRule.onNodeWithTag("explorer_file_report.pdf").assertIsDisplayed()

            screenSection = 5
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("security_open_password_manager").performScrollTo().assertIsDisplayed()

            screenSection = 6
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("storage_status_card").performScrollTo().assertIsDisplayed()

            screenSection = 7
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag("password_manager_add_button").assertIsDisplayed()
        }
    }
}


