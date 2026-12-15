package com.mdj.minibrowser

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageInfo
import android.net.Uri
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.mdj.minibrowser.data.local.BrowserDatabase
import com.mdj.minibrowser.data.preferences.BrowserPreferences
import com.mdj.minibrowser.data.repository.BrowserRepository
import com.mdj.minibrowser.domain.LinkContextMenuTarget
import com.mdj.minibrowser.domain.WebPageError
import com.mdj.minibrowser.irritator.ExternalLaunchResult
import com.mdj.minibrowser.irritator.IrritatorClock
import com.mdj.minibrowser.irritator.IrritatorCodeResult
import com.mdj.minibrowser.irritator.IrritatorConfig
import com.mdj.minibrowser.irritator.IrritatorManager
import com.mdj.minibrowser.irritator.IrritatorRequestLauncher
import com.mdj.minibrowser.irritator.IrritatorSchedule
import com.mdj.minibrowser.irritator.IrritatorSessionPhase
import com.mdj.minibrowser.irritator.IrritatorStore
import com.mdj.minibrowser.ui.BrowserCommand
import com.mdj.minibrowser.ui.BrowserViewModel
import com.mdj.minibrowser.ui.DownloadRequest
import com.mdj.minibrowser.ui.screens.BrowserScreen
import com.mdj.minibrowser.ui.theme.MdjMiniBrowserTheme
import com.mdj.minibrowser.webview.BrowserWebViewPool
import com.mdj.minibrowser.webview.WebViewCallbacks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h915dp")
class IrritatorRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class FakeClock(var currentMillis: Long) : IrritatorClock {
        override fun nowMillis(): Long = currentMillis
    }

    private lateinit var context: Context
    private lateinit var database: BrowserDatabase
    private lateinit var repository: BrowserRepository

    private val utc = TimeZone.getTimeZone("UTC")

    private fun utcDate(year: Int, monthZeroBased: Int, day: Int, hour: Int = 10): Long {
        return GregorianCalendar(utc).apply {
            clear()
            set(year, monthZeroBased, day, hour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    private val mainTestDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainTestDispatcher)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, BrowserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = BrowserRepository(database, BrowserPreferences(context))
    }

    @After
    fun tearDown() {
        database.close()
        Dispatchers.resetMain()
    }

    @Test
    fun `calendar month schedule calculates 3-6-9-12-15-18 months independently with month-end clamping`() {
        val jan1 = utcDate(2026, Calendar.JANUARY, 1)
        assertEquals(utcDate(2026, Calendar.APRIL, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 1, utc))
        assertEquals(utcDate(2026, Calendar.JULY, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 2, utc))
        assertEquals(utcDate(2026, Calendar.OCTOBER, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 3, utc))
        assertEquals(utcDate(2027, Calendar.JANUARY, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 4, utc))
        assertEquals(utcDate(2027, Calendar.APRIL, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 5, utc))
        assertEquals(utcDate(2027, Calendar.JULY, 1, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(jan1, 6, utc))

        // Month-end clamping without drift: Nov 30, 2025 -> Feb 28, 2026 -> May 30, 2026
        val nov30 = utcDate(2025, Calendar.NOVEMBER, 30)
        assertEquals(utcDate(2026, Calendar.FEBRUARY, 28, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(nov30, 1, utc))
        assertEquals(utcDate(2026, Calendar.MAY, 30, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(nov30, 2, utc))
        assertEquals(utcDate(2026, Calendar.AUGUST, 30, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(nov30, 3, utc))
        assertEquals(utcDate(2026, Calendar.NOVEMBER, 30, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(nov30, 4, utc))
        assertEquals(utcDate(2027, Calendar.FEBRUARY, 28, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(nov30, 5, utc))
        assertEquals(utcDate(2027, Calendar.MAY, 30, 0), IrritatorSchedule.calculateStageEligibilityTimestamp(nov30, 6, utc))
    }

    @Test
    fun `no activation before 3 months and stages progress independently even when unresolved`() {
        val installTime = utcDate(2026, Calendar.JANUARY, 1)
        val clock = FakeClock(utcDate(2026, Calendar.MARCH, 31))
        val testDispatcher = StandardTestDispatcher()
        val scope = TestScope(testDispatcher)
        val store = IrritatorStore(context, clock, prefsName = "test_prefs_progression")
        store.clearAllForTesting()
        store.setInstallTimestampForTesting(installTime)

        val manager = IrritatorManager(store, clock, scope)
        manager.onAppLaunched()
        assertNull(manager.uiState.value.activeStage)
        assertFalse(manager.uiState.value.isOverlayVisible)
        assertEquals(IrritatorSessionPhase.INACTIVE, manager.uiState.value.sessionPhase)

        // Advance to April 1 -> Stage 1 becomes active
        clock.currentMillis = utcDate(2026, Calendar.APRIL, 1)
        manager.onAppLaunched()
        assertEquals(1, manager.uiState.value.activeStage)
        assertEquals(IrritatorSessionPhase.COUNTDOWN_TO_SHOW, manager.uiState.value.sessionPhase)

        // Leave Stage 1 unresolved and advance to July 1 -> Stage 2 replaces Stage 1
        clock.currentMillis = utcDate(2026, Calendar.JULY, 1)
        manager.onAppLaunched()
        assertEquals(2, manager.uiState.value.activeStage)

        // Wrong or Stage 1 code does NOT unlock Stage 2
        assertEquals(IrritatorCodeResult.Invalid, manager.submitCode("%%2000%%"))
        assertEquals(2, manager.uiState.value.activeStage)
        val errorText = manager.uiState.value.errorMessage.orEmpty()
        assertFalse(errorText.contains("2100"))
        assertFalse(errorText.contains("710222"))

        // Entering Stage 2 code completes Stage 2 without resurrecting unresolved Stage 1
        assertEquals(IrritatorCodeResult.StageUnlocked(2), manager.submitCode("%%2100%%"))
        assertNull(manager.uiState.value.activeStage)
        assertFalse(manager.uiState.value.isOverlayVisible)

        // Schedule remains unchanged: October 1 still activates Stage 3
        clock.currentMillis = utcDate(2026, Calendar.OCTOBER, 1)
        manager.onAppLaunched()
        assertEquals(3, manager.uiState.value.activeStage)

        // Check Stage 4 and Stage 5 codes work only on their own stages
        assertEquals(IrritatorCodeResult.Invalid, manager.submitCode("%%2300%%"))
        assertEquals(IrritatorCodeResult.StageUnlocked(3), manager.submitCode("%%2200%%"))

        clock.currentMillis = utcDate(2027, Calendar.JANUARY, 1)
        manager.onAppLaunched()
        assertEquals(4, manager.uiState.value.activeStage)
        assertEquals(IrritatorCodeResult.StageUnlocked(4), manager.submitCode("%%2300%%"))

        clock.currentMillis = utcDate(2027, Calendar.APRIL, 1)
        manager.onAppLaunched()
        assertEquals(5, manager.uiState.value.activeStage)
        assertEquals(IrritatorCodeResult.StageUnlocked(5), manager.submitCode("%%2400%%"))

        manager.cancelTimers()
    }

    @Test
    fun `stages 1 to 5 run 20s countdown then 20s full screen then temporary dismissal and repeat on reopen`() {
        val installTime = utcDate(2026, Calendar.JANUARY, 15)
        val clock = FakeClock(utcDate(2026, Calendar.APRIL, 15))
        val testDispatcher = StandardTestDispatcher()
        val scope = TestScope(testDispatcher)
        val store = IrritatorStore(context, clock, prefsName = "test_prefs_timers")
        store.clearAllForTesting()
        store.setInstallTimestampForTesting(installTime)

        val manager = IrritatorManager(store, clock, scope)
        manager.onAppLaunched()
        scope.runCurrent()

        // Immediately after launch: 20s countdown active, overlay not yet visible
        assertEquals(1, manager.uiState.value.activeStage)
        assertEquals(IrritatorSessionPhase.COUNTDOWN_TO_SHOW, manager.uiState.value.sessionPhase)
        assertEquals(20, manager.uiState.value.countdownRemainingSeconds)
        assertFalse(manager.uiState.value.isOverlayVisible)

        // Advance 19 seconds -> still counting down
        scope.advanceTimeBy(19_000L)
        scope.runCurrent()
        assertEquals(1, manager.uiState.value.countdownRemainingSeconds)
        assertFalse(manager.uiState.value.isOverlayVisible)

        // Advance 1 more second (20s total) -> full-screen IRRITATOR appears for 20s
        scope.advanceTimeBy(1_000L)
        scope.runCurrent()
        assertEquals(IrritatorSessionPhase.SHOWING_INTERRUPTION, manager.uiState.value.sessionPhase)
        assertTrue(manager.uiState.value.isOverlayVisible)
        assertEquals(20, manager.uiState.value.overlayRemainingSeconds)

        // Advance 19 seconds -> still visible
        scope.advanceTimeBy(19_000L)
        scope.runCurrent()
        assertTrue(manager.uiState.value.isOverlayVisible)
        assertEquals(1, manager.uiState.value.overlayRemainingSeconds)

        // Advance 1 more second -> temporarily dismissed, stage NOT completed
        scope.advanceTimeBy(1_000L)
        scope.runCurrent()
        assertEquals(IrritatorSessionPhase.TEMPORARILY_DISMISSED, manager.uiState.value.sessionPhase)
        assertFalse(manager.uiState.value.isOverlayVisible)
        assertFalse(store.ensureInitializedAndRead().completedStages.containsKey(1))

        // Reopening application repeats fresh 20s countdown -> 20s interruption
        manager.onAppLaunched()
        scope.runCurrent()
        assertEquals(IrritatorSessionPhase.COUNTDOWN_TO_SHOW, manager.uiState.value.sessionPhase)
        assertEquals(20, manager.uiState.value.countdownRemainingSeconds)
        assertFalse(manager.uiState.value.isOverlayVisible)

        scope.advanceTimeBy(20_000L)
        scope.runCurrent()
        assertEquals(IrritatorSessionPhase.SHOWING_INTERRUPTION, manager.uiState.value.sessionPhase)
        assertTrue(manager.uiState.value.isOverlayVisible)

        // Canceling external Email/WhatsApp during interruption keeps IRRITATOR visible
        manager.onExternalCodeRequestLaunched()
        scope.advanceTimeBy(25_000L)
        scope.runCurrent()
        assertTrue(manager.uiState.value.isOverlayVisible)
        assertEquals(IrritatorSessionPhase.SHOWING_INTERRUPTION, manager.uiState.value.sessionPhase)

        manager.onAppResumed()
        assertTrue(manager.uiState.value.isOverlayVisible)
        manager.cancelTimers()
    }

    @Test
    fun `stage 6 permanent lockout has no countdown or dismissal and persists across restarts and reboots`() {
        val installTime = utcDate(2026, Calendar.JANUARY, 1)
        val clock = FakeClock(utcDate(2027, Calendar.JULY, 1))
        val testDispatcher = StandardTestDispatcher()
        val scope = TestScope(testDispatcher)
        val prefsName = "test_prefs_stage6"
        val store = IrritatorStore(context, clock, prefsName = prefsName)
        store.clearAllForTesting()
        store.setInstallTimestampForTesting(installTime)

        val manager1 = IrritatorManager(store, clock, scope)
        manager1.onAppLaunched()
        scope.runCurrent()

        assertEquals(6, manager1.uiState.value.activeStage)
        assertEquals(IrritatorSessionPhase.PERMANENT_LOCKOUT, manager1.uiState.value.sessionPhase)
        assertTrue(manager1.uiState.value.isOverlayVisible)
        assertTrue(manager1.uiState.value.isPermanentLockout)

        // Even after 60 seconds, Stage 6 never auto-dismisses
        scope.advanceTimeBy(60_000L)
        scope.runCurrent()
        assertTrue(manager1.uiState.value.isOverlayVisible)
        assertTrue(manager1.uiState.value.isPermanentLockout)

        // Simulated process restart / phone reboot with fresh IrritatorStore & IrritatorManager
        val rebootedStore = IrritatorStore(context, clock, prefsName = prefsName)
        val manager2 = IrritatorManager(rebootedStore, clock, CoroutineScope(SupervisorJob() + testDispatcher))
        manager2.onAppLaunched()
        assertEquals(6, manager2.uiState.value.activeStage)
        assertTrue(manager2.uiState.value.isOverlayVisible)
        assertTrue(manager2.uiState.value.isPermanentLockout)

        // Stage 1..5 codes do NOT unlock Stage 6
        assertEquals(IrritatorCodeResult.Invalid, manager2.submitCode("%%2400%%"))
        assertTrue(manager2.uiState.value.isOverlayVisible)

        // Stage 6 code unlocks permanently and persists across another restart
        assertEquals(IrritatorCodeResult.StageUnlocked(6), manager2.submitCode("%%2500%%"))
        assertFalse(manager2.uiState.value.isOverlayVisible)
        assertNull(manager2.uiState.value.activeStage)

        val afterUnlockManager = IrritatorManager(
            IrritatorStore(context, clock, prefsName = prefsName),
            clock,
            CoroutineScope(SupervisorJob() + testDispatcher)
        )
        afterUnlockManager.onAppLaunched()
        assertNull(afterUnlockManager.uiState.value.activeStage)
        assertFalse(afterUnlockManager.uiState.value.isOverlayVisible)
    }

    @Test
    fun `master override disables all stages permanently and survives restarts and time progression`() {
        val installTime = utcDate(2026, Calendar.JANUARY, 1)
        val clock = FakeClock(utcDate(2026, Calendar.APRIL, 1))
        val testDispatcher = StandardTestDispatcher()
        val scope = TestScope(testDispatcher)
        val prefsName = "test_prefs_master"
        val store = IrritatorStore(context, clock, prefsName = prefsName)
        store.clearAllForTesting()
        store.setInstallTimestampForTesting(installTime)

        val manager = IrritatorManager(store, clock, scope)
        manager.onAppLaunched()
        assertEquals(1, manager.uiState.value.activeStage)

        // Enter Master Override during Stage 1
        assertEquals(IrritatorCodeResult.MasterOverrideActivated, manager.submitCode("%%710222%%"))
        assertTrue(manager.uiState.value.isPermanentlyDisabled)
        assertFalse(manager.uiState.value.isOverlayVisible)
        assertNull(manager.uiState.value.activeStage)

        // Advance past Stage 6 (24 months later) and simulate device reboot
        clock.currentMillis = utcDate(2028, Calendar.JANUARY, 1)
        val rebootedManager = IrritatorManager(
            IrritatorStore(context, clock, prefsName = prefsName),
            clock,
            CoroutineScope(SupervisorJob() + testDispatcher)
        )
        rebootedManager.onAppLaunched()
        assertTrue(rebootedManager.uiState.value.isPermanentlyDisabled)
        assertNull(rebootedManager.uiState.value.activeStage)
        assertFalse(rebootedManager.uiState.value.isOverlayVisible)
    }

    @Test
    fun `email and whatsapp request intents share identical message body and handle missing apps gracefully`() {
        val fixedTime = utcDate(2026, Calendar.JULY, 1, 14)
        val requestId = "IRR-S2-TEST1234"

        val (emailIntent, _, emailBody) = IrritatorRequestLauncher.createEmailRequestIntent(
            context = context,
            stage = 2,
            nowMillis = fixedTime,
            requestId = requestId
        )
        assertEquals(Intent.ACTION_SENDTO, emailIntent.action)
        assertEquals("mailto", emailIntent.data?.scheme)
        assertTrue(emailIntent.dataString.orEmpty().contains(Uri.encode("mdjdevelopingteam@gmail.com")))
        assertEquals(
            arrayOf("mdjdevelopingteam@gmail.com").toList(),
            emailIntent.getStringArrayExtra(Intent.EXTRA_EMAIL)?.toList()
        )
        assertEquals("IRRITATOR – CODE REQUEST – STAGE 2", emailIntent.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(emailBody, emailIntent.getStringExtra(Intent.EXTRA_TEXT))

        val (waIntent, _, waBody) = IrritatorRequestLauncher.createWhatsAppRequestIntent(
            context = context,
            stage = 2,
            nowMillis = fixedTime,
            requestId = requestId
        )
        assertEquals(Intent.ACTION_VIEW, waIntent.action)
        assertEquals("https", waIntent.data?.scheme)
        assertEquals("wa.me", waIntent.data?.host)
        assertEquals("/27825791103", waIntent.data?.path)
        assertEquals(emailBody, waBody)
        assertEquals(emailBody, waIntent.data?.getQueryParameter("text"))
        assertFalse(waBody.contains("mdjdevelopingteam@gmail.com"))
        assertFalse(waBody.contains("CODE REQUEST – STAGE"))

        // Missing email app returns Unavailable error gracefully
        val missingEmailRes = IrritatorRequestLauncher.launchEmailRequest(context, stage = 2)
        assertTrue(missingEmailRes is ExternalLaunchResult.Unavailable)

        // Missing WhatsApp app returns Unavailable error gracefully (never launches own browser)
        val missingWaRes = IrritatorRequestLauncher.launchWhatsAppRequest(context, stage = 2)
        assertTrue(missingWaRes is ExternalLaunchResult.Unavailable)

        // When WhatsApp package is registered on device, launchWhatsAppRequest targets com.whatsapp
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val waPkgInfo = PackageInfo().apply { packageName = "com.whatsapp" }
        shadowPm.installPackage(waPkgInfo)
        val waComponent = android.content.ComponentName("com.whatsapp", "com.whatsapp.Main")
        val waActivityInfo = ActivityInfo().apply {
            packageName = "com.whatsapp"
            name = "com.whatsapp.Main"
        }
        shadowPm.addOrUpdateActivity(waActivityInfo)
        val filter = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addDataScheme("https")
            addDataAuthority("wa.me", null)
        }
        shadowPm.addIntentFilterForActivity(waComponent, filter)

        val presentWaRes = IrritatorRequestLauncher.launchWhatsAppRequest(
            context = context,
            stage = 2,
            nowMillis = fixedTime,
            requestId = requestId
        )
        assertTrue(presentWaRes is ExternalLaunchResult.Launched)
        val launched = presentWaRes as ExternalLaunchResult.Launched
        assertEquals("com.whatsapp", launched.intent.`package`)
        assertEquals("27825791103", IrritatorConfig.whatsappDigitsNumber())
    }

    @Test
    fun `compose browser screen renders full screen irritator overlay with exact message, blocks back, and unlocks cleanly`() = runBlocking<Unit> {
        val installTime = utcDate(2026, Calendar.JANUARY, 1)
        val clock = FakeClock(utcDate(2027, Calendar.JULY, 1)) // Stage 6 permanent lockout
        val store = IrritatorStore(context, clock, prefsName = "test_prefs_compose_ui")
        store.clearAllForTesting()
        store.setInstallTimestampForTesting(installTime)

        val viewModel = BrowserViewModel(
            repository = repository,
            irritatorStore = store,
            irritatorClock = clock
        )
        withTimeout(5_000) {
            viewModel.uiState.first { it.isInitialized }
        }
        viewModel.onAppLaunchedForIrritator()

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
                    filePathCallback: android.webkit.ValueCallback<Array<Uri>>,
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

        lateinit var backDispatcher: OnBackPressedDispatcher
        composeTestRule.setContent {
            val lifecycleOwner = LocalLifecycleOwner.current
            backDispatcher = OnBackPressedDispatcher()
            val owner = object : OnBackPressedDispatcherOwner {
                override val lifecycle = lifecycleOwner.lifecycle
                override val onBackPressedDispatcher = backDispatcher
            }
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides owner) {
                MdjMiniBrowserTheme {
                    BrowserScreen(
                        viewModel = viewModel,
                        webViewPool = dummyPool,
                        snackbarHostState = SnackbarHostState(),
                        onOpenSystemDownloads = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // Full-screen IRRITATOR overlay is displayed with exact title, stage 6, custom message, and both buttons
        composeTestRule.onNodeWithTag("irritator_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithText("IRRITATOR").assertIsDisplayed()
        composeTestRule.onNodeWithText("STAGE 6 — SIX").assertIsDisplayed()
        composeTestRule.onNodeWithText(IrritatorConfig.CUSTOM_MESSAGE).assertIsDisplayed()
        composeTestRule.onNodeWithTag("irritator_request_email_button").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("irritator_request_whatsapp_button").performScrollTo().assertIsDisplayed()

        // System Back is blocked while IRRITATOR is active
        composeTestRule.runOnUiThread { backDispatcher.onBackPressed() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("irritator_overlay").assertIsDisplayed()

        // Wrong code shows error without dismissing
        composeTestRule.onNodeWithTag("irritator_code_input").performScrollTo().performTextInput("%%2000%%")
        composeTestRule.onNodeWithTag("irritator_submit_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("irritator_error_text").assertIsDisplayed()
        composeTestRule.onNodeWithTag("irritator_overlay").assertIsDisplayed()

        // Tapping Email & WhatsApp request buttons emits independent commands without unlocking
        val emailCmdFuture = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.RequestIrritatorCodeByEmail }
        }
        composeTestRule.onNodeWithTag("irritator_request_email_button").performScrollTo().performClick()
        val emailCmd = withTimeout(5_000) { emailCmdFuture.await() } as BrowserCommand.RequestIrritatorCodeByEmail
        assertEquals(6, emailCmd.stage)
        composeTestRule.onNodeWithTag("irritator_overlay").assertIsDisplayed()

        val waCmdFuture = async(start = CoroutineStart.UNDISPATCHED) {
            viewModel.commands.first { it is BrowserCommand.RequestIrritatorCodeByWhatsApp }
        }
        composeTestRule.onNodeWithTag("irritator_request_whatsapp_button").performScrollTo().performClick()
        val waCmd = withTimeout(5_000) { waCmdFuture.await() } as BrowserCommand.RequestIrritatorCodeByWhatsApp
        assertEquals(6, waCmd.stage)
        composeTestRule.onNodeWithTag("irritator_overlay").assertIsDisplayed()

        // Submitting Stage 6 code unlocks and restores normal MDJ Mini Browser homepage
        viewModel.submitIrritatorCode("%%2500%%")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("irritator_overlay").assertDoesNotExist()
        composeTestRule.onNodeWithText("MDJ Mini").assertIsDisplayed()
        assertNotNull(viewModel.uiState.value.activeTab)
    }
}
