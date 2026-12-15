package com.mdj.minibrowser

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.mdj.minibrowser.data.local.BrowserDatabase
import com.mdj.minibrowser.data.preferences.BrowserPreferences
import com.mdj.minibrowser.data.repository.BrowserRepository
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.DefaultBrowserHelper
import com.mdj.minibrowser.domain.LinkContextMenuTarget
import com.mdj.minibrowser.domain.WebPageError
import com.mdj.minibrowser.download.BlobDownloadStagingStore
import com.mdj.minibrowser.download.MdjBlobDiag
import com.mdj.minibrowser.irritator.ExternalLaunchResult
import com.mdj.minibrowser.irritator.IrritatorRequestLauncher
import com.mdj.minibrowser.irritator.IrritatorSessionPhase
import com.mdj.minibrowser.security.BiometricAuthHelper
import com.mdj.minibrowser.ui.BrowserCommand
import com.mdj.minibrowser.ui.BrowserViewModel
import com.mdj.minibrowser.ui.DownloadRequest
import com.mdj.minibrowser.ui.screens.BrowserScreen
import com.mdj.minibrowser.ui.theme.MdjMiniBrowserTheme
import com.mdj.minibrowser.webview.BrowserDownloadHelper
import com.mdj.minibrowser.webview.BrowserShareHelper
import com.mdj.minibrowser.webview.BrowserWebViewPool
import com.mdj.minibrowser.webview.IncomingLinkResult
import com.mdj.minibrowser.webview.MdjFileExplorerHelper
import com.mdj.minibrowser.webview.StorageVolumeKind
import com.mdj.minibrowser.webview.WebViewCallbacks
import com.mdj.minibrowser.widget.MdjBrowserWidgetProvider
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity(), WebViewCallbacks {

    private val viewModel: BrowserViewModel by viewModels {
        val db = BrowserDatabase.getInstance(applicationContext)
        val prefs = BrowserPreferences(applicationContext)
        BrowserViewModel.Factory(BrowserRepository(db, prefs))
    }

    private enum class PendingMicrophoneAction {
        NONE,
        VOICE_INPUT,
        WEB_PERMISSION_REQUEST
    }

    private lateinit var webViewPool: BrowserWebViewPool
    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var requestedNotificationsThisSession = false
    private var pendingMicrophoneAction = PendingMicrophoneAction.NONE
    private var pendingWebPermissionTabId: String? = null
    private var pendingWebPermissionRequest: PermissionRequest? = null
    private var leftAppToBackground: Boolean = false
    private var externalFlowInProgress: Boolean = false

    private lateinit var notificationPermissionLauncher: ActivityResultLauncher<String>
    private lateinit var microphonePermissionLauncher: ActivityResultLauncher<String>
    private lateinit var voiceInputLauncher: ActivityResultLauncher<Intent>
    private lateinit var defaultBrowserRoleLauncher: ActivityResultLauncher<Intent>
    private lateinit var storagePermissionLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var allFilesAccessLauncher: ActivityResultLauncher<Intent>
    private lateinit var createDocumentLauncher: ActivityResultLauncher<Intent>
    private lateinit var folderPickerLauncher: ActivityResultLauncher<Uri?>
    private lateinit var volumeFolderPickerLauncher: ActivityResultLauncher<Intent>
    private lateinit var singleFilePickerLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var multiFilePickerLauncher: ActivityResultLauncher<Array<String>>
    private lateinit var singleMediaPickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>
    private lateinit var multiMediaPickerLauncher: ActivityResultLauncher<PickVisualMediaRequest>
    private lateinit var fallbackGetContentLauncher: ActivityResultLauncher<Intent>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        viewModel.refreshBiometricCapability(BiometricAuthHelper.checkCapability(this))
        refreshStorageState()
        refreshMicrophonePermissionState()
        refreshDefaultBrowserState()
        if (savedInstanceState == null) {
            viewModel.onAppLaunchedForIrritator()
        }

        webViewPool = BrowserWebViewPool(
            activityContext = this,
            callbacks = this,
            resourceCache = viewModel.performanceCoordinator.resourceCache,
            metricsTracker = viewModel.performanceCoordinator.metricsTracker,
            preRenderManager = viewModel.performanceCoordinator.preRenderManager
        )

        notificationPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { /* Non-blocking: downloads still run cleanly if notifications are declined */ }

        microphonePermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { resultGranted ->
            val granted = resultGranted || hasRecordAudioPermission()
            val permanentlyDenied = !granted &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    this,
                    Manifest.permission.RECORD_AUDIO
                )
            viewModel.onMicrophonePermissionResult(granted, permanentlyDenied)
            val action = pendingMicrophoneAction
            pendingMicrophoneAction = PendingMicrophoneAction.NONE
            when (action) {
                PendingMicrophoneAction.VOICE_INPUT -> {
                    if (granted) {
                        launchGoogleVoiceInput()
                    }
                }
                PendingMicrophoneAction.WEB_PERMISSION_REQUEST -> {
                    val webRequest = pendingWebPermissionRequest
                    val webTabId = pendingWebPermissionTabId
                    if (granted && webRequest != null && webTabId != null) {
                        handleWebMicRequestWithOsPermissionGranted(webTabId, webRequest)
                    } else {
                        runCatching { webRequest?.deny() }
                        pendingWebPermissionRequest = null
                        pendingWebPermissionTabId = null
                    }
                }
                PendingMicrophoneAction.NONE -> Unit
            }
        }

        voiceInputLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                val spokenText = result.data
                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull()
                    ?.trim()
                if (!spokenText.isNullOrEmpty()) {
                    viewModel.onVoiceInputResult(spokenText)
                }
            }
        }

        defaultBrowserRoleLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val updatedStatus = DefaultBrowserHelper.checkStatus(this)
            viewModel.onDefaultBrowserRoleResult(
                wasCanceled = result.resultCode == Activity.RESULT_CANCELED,
                status = updatedStatus
            )
        }

        storagePermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { results ->
            val granted = results[Manifest.permission.WRITE_EXTERNAL_STORAGE] == true ||
                BrowserDownloadHelper.hasLegacyWriteStoragePermission(this)
            val systemRequest = viewModel.pendingSystemDownloadRequest
            viewModel.pendingSystemDownloadRequest = null
            val directPending = viewModel.pendingDirectDownload
            val permanentlyDenied = !granted &&
                Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q &&
                !ActivityCompat.shouldShowRequestPermissionRationale(
                    this,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            viewModel.onLegacyStoragePermissionResult(granted, permanentlyDenied)
            refreshStorageState()

            if (granted) {
                if (directPending != null) {
                    viewModel.pendingDirectDownload = null
                    executeDirectDirectoryDownload(directPending.first, directPending.second)
                }
                if (systemRequest != null) {
                    executeSystemDownload(systemRequest)
                }
            } else {
                if (directPending != null) {
                    viewModel.pendingDirectDownload = null
                    viewModel.notifyMessage("Storage permission needed—opening System File Picker instead")
                    launchCreateDocumentPicker(directPending.first)
                } else if (systemRequest != null) {
                    viewModel.notifyMessage(
                        "Storage permission needed for direct Downloads. Opening System File Picker."
                    )
                    launchCreateDocumentPicker(systemRequest)
                }
            }
        }

        allFilesAccessLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) {
            refreshStorageState()
            val directPending = viewModel.pendingDirectDownload
            if (BrowserDownloadHelper.hasAllFilesAccessPermission(this)) {
                viewModel.notifyMessage("All Files Access granted for Internal Storage & SD Card")
                if (directPending != null) {
                    viewModel.pendingDirectDownload = null
                    executeDirectDirectoryDownload(directPending.first, directPending.second)
                }
            } else if (directPending != null) {
                viewModel.pendingDirectDownload = null
                viewModel.notifyMessage("All Files Access not enabled—using System Save-As Picker")
                launchCreateDocumentPicker(directPending.first)
            } else {
                viewModel.notifyMessage("Turn on \"Allow access to manage all files\" for unrestricted storage access")
            }
        }

        createDocumentLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val request = viewModel.pendingCreateDocRequest
            viewModel.pendingCreateDocRequest = null
            val destUri = result.data?.data
            if (result.resultCode == Activity.RESULT_OK && destUri != null && request != null) {
                executeSafUriDownload(request, destUri)
            } else {
                request?.blobTransferId?.let { blobId ->
                    MdjBlobDiag.warn(8, "ACT_CREATE_DOC_CANCELED", request.diagTraceId, blobId, null, "resultCode=${result.resultCode}")
                    BlobDownloadStagingStore.getInstance(this).cancelTransfer(blobId)
                }
            }
        }

        folderPickerLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocumentTree()
        ) { treeUri ->
            handlePickedFolderTreeUri(treeUri, 0)
        }

        volumeFolderPickerLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val treeUri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
            val returnedFlags = result.data?.flags ?: 0
            handlePickedFolderTreeUri(treeUri, returnedFlags)
        }

        singleFilePickerLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            pendingFileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
            pendingFileCallback = null
        }

        multiFilePickerLauncher = registerForActivityResult(
            ActivityResultContracts.OpenMultipleDocuments()
        ) { uris ->
            pendingFileCallback?.onReceiveValue(
                if (uris.isNotEmpty()) uris.toTypedArray() else null
            )
            pendingFileCallback = null
        }

        singleMediaPickerLauncher = registerForActivityResult(
            ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            pendingFileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
            pendingFileCallback = null
        }

        multiMediaPickerLauncher = registerForActivityResult(
            ActivityResultContracts.PickMultipleVisualMedia()
        ) { uris ->
            pendingFileCallback?.onReceiveValue(
                if (uris.isNotEmpty()) uris.toTypedArray() else null
            )
            pendingFileCallback = null
        }

        fallbackGetContentLauncher = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val callback = pendingFileCallback
            pendingFileCallback = null
            if (callback == null) return@registerForActivityResult
            if (result.resultCode != Activity.RESULT_OK || result.data == null) {
                callback.onReceiveValue(null)
                return@registerForActivityResult
            }
            val data = result.data!!
            val collected = mutableListOf<Uri>()
            val clipData = data.clipData
            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    clipData.getItemAt(i)?.uri?.let { collected.add(it) }
                }
            }
            if (collected.isEmpty()) {
                data.data?.let { collected.add(it) }
            }
            callback.onReceiveValue(if (collected.isNotEmpty()) collected.toTypedArray() else null)
        }

        lifecycleScope.launch {
            viewModel.commands.collect { command ->
                when (command) {
                    is BrowserCommand.LoadUrl -> webViewPool.loadUrl(
                        tabId = command.tabId,
                        url = command.url,
                        isDesktopMode = command.isDesktopMode
                    )
                    is BrowserCommand.GoBack -> webViewPool.goBack(command.tabId)
                    is BrowserCommand.GoForward -> webViewPool.goForward(command.tabId)
                    is BrowserCommand.Reload -> webViewPool.reload(command.tabId)
                    is BrowserCommand.ApplyTabDesktopMode -> webViewPool.applyTabDesktopMode(
                        tabId = command.tabId,
                        isDesktopMode = command.isDesktopMode,
                        reloadIfActive = command.reload
                    )
                    is BrowserCommand.StopLoading -> webViewPool.stopLoading(command.tabId)
                    is BrowserCommand.DestroyTab -> webViewPool.destroyTab(command.tabId)
                    BrowserCommand.ClearWebData -> webViewPool.clearAllWebData()
                    is BrowserCommand.ShareUrl -> {
                        if (!BrowserShareHelper.shareLink(this@MainActivity, command.url, command.title)) {
                            viewModel.notifyMessage("No app available to share this link")
                        }
                    }
                    is BrowserCommand.CopyUrl -> {
                        if (BrowserShareHelper.copyLink(this@MainActivity, command.url)) {
                            viewModel.notifyMessage("Link copied to clipboard")
                        }
                    }
                    is BrowserCommand.LaunchCreateDocumentDownload -> {
                        launchCreateDocumentPicker(command.request)
                    }
                    is BrowserCommand.LaunchSystemDownload -> {
                        startSystemDownloadWithPermissionCheck(command.request)
                    }
                    is BrowserCommand.LaunchCustomTreeDownload -> {
                        executeCustomTreeDownload(command.request, Uri.parse(command.treeUri))
                    }
                    is BrowserCommand.LaunchDirectDirectoryDownload -> {
                        executeDirectDirectoryDownload(command.request, command.directoryPath)
                    }
                    is BrowserCommand.FetchBlobDownload -> {
                        if (!webViewPool.triggerBlobDownload(
                                tabId = command.tabId,
                                blobUrl = command.blobUrl,
                                fileNameHint = command.fileNameHint,
                                mimeTypeHint = command.mimeTypeHint
                            )
                        ) {
                            viewModel.notifyMessage("Unable to fetch blob download from page.")
                        }
                    }
                    is BrowserCommand.CancelDownload -> Unit
                    BrowserCommand.LaunchFolderPicker -> {
                        launchVolumeFolderPicker(null)
                    }
                    is BrowserCommand.LaunchVolumeFolderPicker -> {
                        launchVolumeFolderPicker(command.targetKind)
                    }
                    BrowserCommand.RequestLegacyWriteStoragePermission -> {
                        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                            storagePermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                    Manifest.permission.READ_EXTERNAL_STORAGE
                                )
                            )
                        } else {
                            requestAllFilesAccessSettings()
                        }
                    }
                    BrowserCommand.RequestAllFilesAccessPermission -> {
                        requestAllFilesAccessSettings()
                    }
                    BrowserCommand.EnsureInAppPickerPermissions -> {
                        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q &&
                            (!BrowserDownloadHelper.hasLegacyWriteStoragePermission(this@MainActivity) ||
                                !BrowserDownloadHelper.hasLegacyReadStoragePermission(this@MainActivity))
                        ) {
                            storagePermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                    Manifest.permission.READ_EXTERNAL_STORAGE
                                )
                            )
                        }
                    }
                    BrowserCommand.OpenAppStorageSettings -> {
                        openAppSettings()
                    }
                    is BrowserCommand.RevokeFolderPermission -> {
                        BrowserDownloadHelper.revokePersistedFolderPermission(
                            this@MainActivity,
                            command.uriString
                        )
                        refreshStorageState()
                    }
                    BrowserCommand.RefreshStoragePermissions -> {
                        refreshStorageState()
                    }
                    BrowserCommand.OpenSystemDownloads -> {
                        if (!BrowserDownloadHelper.openSystemDownloads(this@MainActivity)) {
                            viewModel.notifyMessage("Unable to open system Downloads app")
                        }
                    }
                    is BrowserCommand.OpenDownloadedUri -> {
                        if (!BrowserDownloadHelper.openDownloadedUri(
                                this@MainActivity,
                                Uri.parse(command.uriString),
                                command.mimeType
                            )
                        ) {
                            viewModel.notifyMessage("No app available to open this file")
                        }
                    }
                    is BrowserCommand.ShareFile -> {
                        if (!MdjFileExplorerHelper.shareFile(
                                this@MainActivity,
                                command.uriString,
                                command.mimeType,
                                command.fileName
                            )
                        ) {
                            viewModel.notifyMessage("No app available to share this file")
                        }
                    }
                    is BrowserCommand.RequestBiometricAuth -> {
                        BiometricAuthHelper.authenticate(
                            activity = this@MainActivity,
                            title = command.title,
                            subtitle = command.subtitle,
                            negativeButtonText = command.negativeButtonText,
                            onSuccess = { viewModel.onBiometricAuthSuccess() },
                            onNegativeOrFallback = { viewModel.onBiometricFallbackToPassword() },
                            onError = { message -> viewModel.onBiometricAuthError(message) }
                        )
                    }
                    is BrowserCommand.VerifyBiometricsToEnable -> {
                        BiometricAuthHelper.authenticate(
                            activity = this@MainActivity,
                            title = command.title,
                            subtitle = command.subtitle,
                            negativeButtonText = "Cancel",
                            onSuccess = { viewModel.onBiometricsVerifiedToEnable() },
                            onNegativeOrFallback = {},
                            onError = { message -> viewModel.notifyMessage(message) }
                        )
                    }
                    is BrowserCommand.FillWebCredentials -> {
                        webViewPool.fillCredentials(
                            tabId = command.tabId,
                            expectedHost = command.expectedHost,
                            expectedRegistrableDomain = command.expectedRegistrableDomain,
                            savedIsHttps = command.savedIsHttps,
                            username = command.username,
                            password = command.password
                        ) { result ->
                            viewModel.onCredentialsFillResult(result)
                        }
                    }
                    is BrowserCommand.CopySensitiveText -> {
                        val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        val clip = android.content.ClipData.newPlainText(command.label, command.value)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            clip.description.extras = android.os.PersistableBundle().apply {
                                putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true)
                            }
                        }
                        clipboard.setPrimaryClip(clip)
                        viewModel.notifyMessage("${command.label} copied to clipboard")
                    }
                    BrowserCommand.RequestMicrophonePermission -> {
                        if (hasRecordAudioPermission()) {
                            refreshMicrophonePermissionState()
                            viewModel.notifyMessage("Microphone access is already allowed")
                        } else {
                            pendingMicrophoneAction = PendingMicrophoneAction.NONE
                            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                    BrowserCommand.StartVoiceInput -> {
                        startGoogleVoiceInputWithPermissionCheck()
                    }
                    is BrowserCommand.ResolvePendingWebMicPermission -> {
                        val webRequest = pendingWebPermissionRequest
                        pendingWebPermissionRequest = null
                        pendingWebPermissionTabId = null
                        if (webRequest != null) {
                            if (command.allow && hasRecordAudioPermission()) {
                                runCatching {
                                    webRequest.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                                }
                            } else {
                                runCatching { webRequest.deny() }
                            }
                        }
                    }
                    BrowserCommand.RequestSetDefaultBrowser -> {
                        launchDefaultBrowserSelection()
                    }
                    is BrowserCommand.RequestIrritatorCodeByEmail -> {
                        externalFlowInProgress = true
                        when (val res = IrritatorRequestLauncher.launchEmailRequest(this@MainActivity, command.stage)) {
                            is ExternalLaunchResult.Launched -> Unit
                            is ExternalLaunchResult.Unavailable -> {
                                externalFlowInProgress = false
                                viewModel.reportIrritatorExternalLaunchError(res.errorMessage)
                            }
                        }
                    }
                    is BrowserCommand.RequestIrritatorCodeByWhatsApp -> {
                        externalFlowInProgress = true
                        when (val res = IrritatorRequestLauncher.launchWhatsAppRequest(this@MainActivity, command.stage)) {
                            is ExternalLaunchResult.Launched -> Unit
                            is ExternalLaunchResult.Unavailable -> {
                                externalFlowInProgress = false
                                viewModel.reportIrritatorExternalLaunchError(res.errorMessage)
                            }
                        }
                    }
                }
            }
        }

        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q &&
            (!BrowserDownloadHelper.hasLegacyWriteStoragePermission(this) ||
                !BrowserDownloadHelper.hasLegacyReadStoragePermission(this))
        ) {
            storagePermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                )
            )
        }

        setContent {
            val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
            val adBlockerPrefs by viewModel.adBlockerPreferences.collectAsStateWithLifecycle()
            val passwordManagerPrefs by viewModel.passwordManagerPreferences.collectAsStateWithLifecycle()
            val snackbarHostState = remember { SnackbarHostState() }

            LaunchedEffect(adBlockerPrefs.enabled, adBlockerPrefs.whitelistedHosts) {
                webViewPool.updateAdBlockerConfig(
                    enabled = adBlockerPrefs.enabled,
                    whitelistedHosts = adBlockerPrefs.whitelistedHosts
                )
            }

            LaunchedEffect(passwordManagerPrefs.enabled) {
                webViewPool.updatePasswordManagerConfig(passwordManagerPrefs.enabled)
            }

            LaunchedEffect(Unit) {
                viewModel.snackbarMessages.collect { message ->
                    val actionLabel = when {
                        message.startsWith("Downloading ") -> "View"
                        message.startsWith("Saved to file: ") -> "Open"
                        else -> null
                    }
                    val result = snackbarHostState.showSnackbar(
                        message = message,
                        actionLabel = actionLabel,
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        when (actionLabel) {
                            "View" -> viewModel.openDownloadsExplorer()
                            "Open" -> viewModel.openLastCompletedDownload()
                        }
                    }
                }
            }

            MdjMiniBrowserTheme(themeMode = themeMode) {
                BrowserScreen(
                    viewModel = viewModel,
                    webViewPool = webViewPool,
                    snackbarHostState = snackbarHostState,
                    onOpenSystemDownloads = {
                        viewModel.openDownloadsExplorer()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val widgetAction = intent.getStringExtra(MdjBrowserWidgetProvider.EXTRA_WIDGET_ACTION)
            ?: intent.action?.takeIf { it.startsWith("com.mdj.minibrowser.widget.") }
        if (widgetAction != null) {
            if (!intent.getBooleanExtra(EXTRA_WIDGET_ACTION_HANDLED, false)) {
                intent.putExtra(EXTRA_WIDGET_ACTION_HANDLED, true)
                viewModel.handleWidgetLaunchAction(widgetAction)
            }
            return
        }
        if (intent.getBooleanExtra(EXTRA_INCOMING_LINK_HANDLED, false)) return
        when (val result = BrowserShareHelper.extractIncomingLink(intent)) {
            is IncomingLinkResult.ValidUrl -> {
                intent.putExtra(EXTRA_INCOMING_LINK_HANDLED, true)
                viewModel.openIncomingExternalUrl(result.url)
            }
            IncomingLinkResult.InvalidOrUnsupported -> {
                intent.putExtra(EXTRA_INCOMING_LINK_HANDLED, true)
                viewModel.notifyMessage("No valid HTTP/HTTPS link found in shared content")
            }
            IncomingLinkResult.None -> Unit
        }
    }

    override fun onRestart() {
        super.onRestart()
        val phase = viewModel.irritatorState.value.sessionPhase
        val shouldStartFreshLaunch = leftAppToBackground &&
            !externalFlowInProgress &&
            phase == IrritatorSessionPhase.TEMPORARILY_DISMISSED
        leftAppToBackground = false
        externalFlowInProgress = false
        if (shouldStartFreshLaunch) {
            viewModel.onAppLaunchedForIrritator()
        }
    }

    override fun onResume() {
        super.onResume()
        externalFlowInProgress = false
        leftAppToBackground = false
        viewModel.onAppResumedForIrritator()
        viewModel.refreshBiometricCapability(BiometricAuthHelper.checkCapability(this))
        refreshStorageState()
        refreshMicrophonePermissionState()
        refreshDefaultBrowserState()
        val directPending = viewModel.pendingDirectDownload
        if (directPending != null) {
            val targetDir = java.io.File(directPending.second)
            if (BrowserDownloadHelper.hasAllFilesAccessPermission(this) ||
                BrowserDownloadHelper.canWriteToDirectory(this, targetDir)
            ) {
                viewModel.pendingDirectDownload = null
                executeDirectDirectoryDownload(directPending.first, directPending.second)
            }
        }
    }

    override fun onStop() {
        leftAppToBackground = !isChangingConfigurations
        viewModel.cancelSpeculativePreRender("activity_stopped")
        viewModel.lockVault()
        super.onStop()
    }

    override fun onDestroy() {
        webViewPool.destroyAll()
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        runCatching { pendingWebPermissionRequest?.deny() }
        pendingWebPermissionRequest = null
        pendingWebPermissionTabId = null
        super.onDestroy()
    }

    override fun onPageStarted(
        tabId: String,
        url: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        viewModel.onWebPageStarted(tabId, url, canGoBack, canGoForward)
    }

    override fun onProgressChanged(tabId: String, progress: Float) {
        viewModel.onWebProgressChanged(tabId, progress)
    }

    override fun onTitleReceived(tabId: String, title: String) {
        viewModel.onWebTitleReceived(tabId, title)
    }

    override fun onPageFinished(
        tabId: String,
        url: String,
        title: String?,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        viewModel.onWebPageFinished(tabId, url, title, canGoBack, canGoForward)
    }

    override fun onNavigationHistoryChanged(
        tabId: String,
        url: String,
        canGoBack: Boolean,
        canGoForward: Boolean
    ) {
        viewModel.onWebNavigationHistoryChanged(tabId, url, canGoBack, canGoForward)
    }

    override fun onPageError(tabId: String, error: WebPageError) {
        viewModel.onWebPageError(tabId, error)
    }

    override fun onDownloadRequested(request: DownloadRequest) {
        viewModel.onDownloadRequested(request)
    }

    override fun onShowFileChooser(
        filePathCallback: ValueCallback<Array<Uri>>,
        acceptTypes: Array<String>,
        allowMultiple: Boolean
    ): Boolean {
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = filePathCallback

        val mimeFilter = BrowserDownloadHelper.normalizeWebAcceptTypes(acceptTypes)
        val isImageOnly = mimeFilter.isNotEmpty() && mimeFilter.all { it.startsWith("image/") }
        val isVideoOnly = mimeFilter.isNotEmpty() && mimeFilter.all { it.startsWith("video/") }
        val isImageAndVideoOnly = mimeFilter.isNotEmpty() &&
            mimeFilter.all { it.startsWith("image/") || it.startsWith("video/") }

        return try {
            if (isImageAndVideoOnly) {
                val mediaType = when {
                    isImageOnly -> ActivityResultContracts.PickVisualMedia.ImageOnly
                    isVideoOnly -> ActivityResultContracts.PickVisualMedia.VideoOnly
                    else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
                }
                val request = PickVisualMediaRequest(mediaType)
                try {
                    if (allowMultiple) {
                        multiMediaPickerLauncher.launch(request)
                    } else {
                        singleMediaPickerLauncher.launch(request)
                    }
                } catch (_: Exception) {
                    launchOpenDocumentOrFallback(mimeFilter, allowMultiple)
                }
            } else {
                launchOpenDocumentOrFallback(mimeFilter, allowMultiple)
            }
            true
        } catch (_: Exception) {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            viewModel.notifyMessage("Unable to open file picker on this device")
            false
        }
    }

    private fun launchOpenDocumentOrFallback(mimeFilter: Array<String>, allowMultiple: Boolean) {
        try {
            if (allowMultiple) {
                multiFilePickerLauncher.launch(mimeFilter)
            } else {
                singleFilePickerLauncher.launch(mimeFilter)
            }
        } catch (_: Exception) {
            val getContentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (mimeFilter.size == 1) mimeFilter.first() else "*/*"
                if (mimeFilter.size > 1) {
                    putExtra(Intent.EXTRA_MIME_TYPES, mimeFilter)
                }
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
            }
            fallbackGetContentLauncher.launch(Intent.createChooser(getContentIntent, "Choose File"))
        }
    }

    override fun onLinkLongPressed(target: LinkContextMenuTarget) {
        viewModel.onLinkLongPressed(target)
    }

    override fun onBlockedScheme(message: String) {
        viewModel.notifyMessage(message)
    }

    override fun onBlobDownloadError(
        fileName: String,
        mimeType: String,
        message: String,
        blobUrl: String
    ) {
        MdjBlobDiag.error(
            5,
            "ACT_ON_BLOB_ERROR",
            null,
            null,
            null,
            "file=$fileName mime=$mimeType msg=$message url=${MdjBlobDiag.describeUrl(blobUrl)}"
        )
        viewModel.onBlobDownloadFailed(
            fileName = fileName,
            mimeType = mimeType,
            message = message,
            blobUrl = blobUrl
        )
    }

    override fun onAdBlocked(tabId: String, blockedUrl: String) {
        viewModel.onAdBlocked(tabId, blockedUrl)
    }

    override fun onWebScrollToolbarVisibility(tabId: String, visible: Boolean) {
        if (viewModel.uiState.value.activeTabId == tabId) {
            viewModel.setBottomToolbarExpanded(visible)
        }
    }

    override fun onLoginFormDetected(
        tabId: String,
        pageUrl: String,
        hasUsernameField: Boolean,
        hasPasswordField: Boolean
    ) {
        viewModel.onLoginFormDetected(tabId, pageUrl, hasUsernameField, hasPasswordField)
    }

    override fun onCredentialsSubmitted(
        tabId: String,
        pageUrl: String,
        username: String,
        password: String
    ) {
        viewModel.onCredentialsSubmitted(tabId, pageUrl, username, password)
    }

    override fun onPermissionRequest(tabId: String, request: PermissionRequest) {
        val wantsAudio = request.resources?.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) == true
        if (!wantsAudio) {
            runCatching { request.deny() }
            return
        }
        if (!viewModel.microphonePreferences.value.enabled) {
            runCatching { request.deny() }
            viewModel.notifyMessage("Microphone access is turned off in browser settings")
            return
        }
        if (pendingWebPermissionRequest != null && pendingWebPermissionRequest !== request) {
            runCatching { pendingWebPermissionRequest?.deny() }
        }
        pendingWebPermissionTabId = tabId
        pendingWebPermissionRequest = request

        if (!hasRecordAudioPermission()) {
            pendingMicrophoneAction = PendingMicrophoneAction.WEB_PERMISSION_REQUEST
            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            handleWebMicRequestWithOsPermissionGranted(tabId, request)
        }
    }

    override fun onPermissionRequestCanceled(request: PermissionRequest) {
        if (pendingWebPermissionRequest === request) {
            pendingWebPermissionRequest = null
            pendingWebPermissionTabId = null
            if (pendingMicrophoneAction == PendingMicrophoneAction.WEB_PERMISSION_REQUEST) {
                pendingMicrophoneAction = PendingMicrophoneAction.NONE
            }
            viewModel.dismissSiteMicrophonePrompt()
        }
    }

    private fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun refreshMicrophonePermissionState() {
        viewModel.refreshMicrophonePermission(hasRecordAudioPermission())
    }

    private fun handleWebMicRequestWithOsPermissionGranted(
        tabId: String,
        request: PermissionRequest
    ) {
        val origin = request.origin?.toString()?.trim()?.lowercase().orEmpty()
        val host = request.origin?.host?.takeIf { it.isNotBlank() }
            ?: BrowserUrlUtils.extractHost(origin).ifBlank { origin.ifBlank { "this website" } }
        if (origin.isNotEmpty() && viewModel.microphonePreferences.value.allowedOrigins.contains(origin)) {
            pendingWebPermissionRequest = null
            pendingWebPermissionTabId = null
            runCatching {
                request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
            }
        } else {
            viewModel.showSiteMicrophonePrompt(
                tabId = tabId,
                origin = origin.ifBlank { host },
                host = host
            )
        }
    }

    private fun startGoogleVoiceInputWithPermissionCheck() {
        if (!hasRecordAudioPermission()) {
            pendingMicrophoneAction = PendingMicrophoneAction.VOICE_INPUT
            microphonePermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        launchGoogleVoiceInput()
    }

    private fun launchGoogleVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to search Google")
        }
        try {
            voiceInputLauncher.launch(intent)
        } catch (_: ActivityNotFoundException) {
            viewModel.notifyMessage("Google voice input is not available on this device")
        } catch (_: SecurityException) {
            viewModel.notifyMessage("Microphone permission is required for Google voice input")
        }
    }

    private fun refreshStorageState() {
        viewModel.refreshStorageSnapshot(BrowserDownloadHelper.buildStorageSnapshot(this))
    }

    private fun refreshDefaultBrowserState() {
        viewModel.refreshDefaultBrowserStatus(DefaultBrowserHelper.checkStatus(this))
    }

    private fun launchDefaultBrowserSelection() {
        val status = DefaultBrowserHelper.checkStatus(this)
        viewModel.refreshDefaultBrowserStatus(status)
        if (!status.isBrowserEligible) {
            viewModel.notifyMessage("MDJ Mini Browser is not registered to handle web links on this device")
            return
        }
        if (status.isDefaultBrowser) {
            viewModel.notifyMessage("MDJ Mini Browser is already your default browser")
            return
        }
        val roleIntent = DefaultBrowserHelper.createRoleRequestIntent(this)
        if (roleIntent != null) {
            try {
                defaultBrowserRoleLauncher.launch(roleIntent)
                return
            } catch (_: ActivityNotFoundException) {
                // Fall back to system Default Apps settings
            } catch (_: SecurityException) {
                // Fall back to system Default Apps settings
            }
        }
        val fallbackIntent = DefaultBrowserHelper.createDefaultAppsSettingsIntent(this)
        if (fallbackIntent != null) {
            try {
                defaultBrowserRoleLauncher.launch(fallbackIntent)
            } catch (_: ActivityNotFoundException) {
                viewModel.notifyMessage("Open Android Settings > Apps > Default apps to select MDJ Mini Browser")
            }
        } else {
            viewModel.notifyMessage("Default browser settings are unavailable on this device")
        }
    }

    private fun handlePickedFolderTreeUri(treeUri: Uri?, returnedFlags: Int) {
        if (treeUri == null) {
            val canceledPending = viewModel.pendingSafTreeDownloadRequest
            viewModel.pendingSafTreeDownloadRequest = null
            viewModel.pendingSafTargetDirectoryPath = null
            if (canceledPending != null) {
                viewModel.notifyMessage("Opening System Save-As Picker instead")
                launchCreateDocumentPicker(canceledPending)
            }
            return
        }
        val rwMask = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val requestedFlags = (returnedFlags and rwMask).let {
            if (it != 0) it else rwMask
        }
        val granted = runCatching {
            contentResolver.takePersistableUriPermission(treeUri, requestedFlags)
            true
        }.getOrElse {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                true
            }.getOrDefault(false)
        }

        if (!granted || !BrowserDownloadHelper.hasPersistedWriteGrant(this, treeUri)) {
            val failedPending = viewModel.pendingSafTreeDownloadRequest
            viewModel.pendingSafTreeDownloadRequest = null
            viewModel.pendingSafTargetDirectoryPath = null
            refreshStorageState()
            viewModel.notifyMessage(
                "Could not obtain write access to that folder. Choose a subfolder like Documents or an SD card folder."
            )
            if (failedPending != null) {
                launchCreateDocumentPicker(failedPending)
            }
            return
        }

        val label = BrowserDownloadHelper.extractTreeFolderLabel(treeUri)
        viewModel.setCustomDownloadFolder(treeUri.toString(), label)
        refreshStorageState()

        val pendingTreeDownload = viewModel.pendingSafTreeDownloadRequest
        val pendingTargetDirPath = viewModel.pendingSafTargetDirectoryPath
        viewModel.pendingSafTreeDownloadRequest = null
        viewModel.pendingSafTargetDirectoryPath = null
        if (pendingTreeDownload != null) {
            if (!pendingTargetDirPath.isNullOrBlank() &&
                BrowserDownloadHelper.hasMatchingSafTreeGrant(this, pendingTargetDirPath)
            ) {
                val transferLabel = BrowserDownloadHelper.extractTreeFolderLabel(
                    Uri.fromFile(java.io.File(pendingTargetDirPath))
                )
                ensureNotificationPermissionRequested()
                viewModel.enqueueManagedDirectDirectoryDownload(
                    request = pendingTreeDownload,
                    directoryPath = pendingTargetDirPath,
                    folderLabel = transferLabel
                )
            } else {
                executeCustomTreeDownload(pendingTreeDownload, treeUri)
            }
        }
    }

    private fun launchVolumeFolderPicker(targetKind: StorageVolumeKind?) {
        try {
            val intent = BrowserDownloadHelper.createVolumeFolderPickerIntent(this, targetKind)
            volumeFolderPickerLauncher.launch(intent)
        } catch (_: Exception) {
            runCatching { folderPickerLauncher.launch(null) }.onFailure {
                viewModel.notifyMessage("System folder picker unavailable—using built-in storage browser")
                viewModel.openInAppFolderPicker(targetKind)
            }
        }
    }

    private fun launchCreateDocumentPicker(request: DownloadRequest) {
        viewModel.pendingCreateDocRequest = request
        val intent = BrowserDownloadHelper.createSaveAsDocumentIntent(request)
        try {
            createDocumentLauncher.launch(intent)
        } catch (_: Exception) {
            viewModel.pendingCreateDocRequest = null
            viewModel.notifyMessage("System file picker unavailable—choose folder below")
            viewModel.openInAppSaveLocationPickerForRequest(request)
        }
    }

    private fun startSystemDownloadWithPermissionCheck(request: DownloadRequest) {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            val granted = BrowserDownloadHelper.hasLegacyWriteStoragePermission(this)
            if (!granted) {
                viewModel.pendingSystemDownloadRequest = request
                storagePermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.WRITE_EXTERNAL_STORAGE,
                        Manifest.permission.READ_EXTERNAL_STORAGE
                    )
                )
                return
            }
        }
        executeSystemDownload(request)
    }

    private fun requestAllFilesAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                allFilesAccessLauncher.launch(BrowserDownloadHelper.createAllFilesAccessIntent(this))
                return
            } catch (_: Exception) {
                try {
                    allFilesAccessLauncher.launch(BrowserDownloadHelper.createAllFilesAccessFallbackIntent())
                    return
                } catch (_: Exception) {
                    openAppSettings()
                }
            }
        } else {
            storagePermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                )
            )
        }
    }

    private fun openAppSettings() {
        runCatching {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }.onFailure {
            viewModel.notifyMessage("Unable to open App Settings")
        }
    }

    private fun ensureNotificationPermissionRequested() {
        if (requestedNotificationsThisSession || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return
        }
        requestedNotificationsThisSession = true
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            runCatching {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun executeSystemDownload(request: DownloadRequest) {
        if (!request.blobTransferId.isNullOrBlank() || request.url.startsWith("blob:", ignoreCase = true)) {
            MdjBlobDiag.stage(8, "ACT_EXEC_SYSTEM", request.diagTraceId, request.blobTransferId, null, "file=${request.fileName}")
        }
        ensureNotificationPermissionRequested()
        viewModel.enqueueManagedSystemDownload(request)
    }

    private fun executeSafUriDownload(request: DownloadRequest, destinationUri: Uri) {
        if (!request.blobTransferId.isNullOrBlank() || request.url.startsWith("blob:", ignoreCase = true)) {
            MdjBlobDiag.stage(8, "ACT_EXEC_SAF", request.diagTraceId, request.blobTransferId, null, "file=${request.fileName} uriScheme=${destinationUri.scheme}")
        }
        ensureNotificationPermissionRequested()
        viewModel.enqueueManagedSafUriDownload(
            request = request,
            destinationUriString = destinationUri.toString(),
            folderLabel = "Selected Location"
        )
    }

    private fun executeCustomTreeDownload(request: DownloadRequest, treeUri: Uri) {
        if (BrowserDownloadHelper.isDirectFolderUri(treeUri)) {
            executeDirectDirectoryDownload(request, treeUri.path ?: "")
            return
        }

        if (!BrowserDownloadHelper.isTreeUriAccessible(this, treeUri)) {
            refreshStorageState()
            viewModel.notifyMessage("Storage folder or SD card unavailable—choose save location")
            viewModel.openInAppSaveLocationPickerForRequest(request)
            return
        }

        val folderLabel = BrowserDownloadHelper.extractTreeFolderLabel(treeUri)
        ensureNotificationPermissionRequested()
        viewModel.enqueueManagedCustomTreeDownload(
            request = request,
            treeUriString = treeUri.toString(),
            folderLabel = folderLabel
        )
    }

    private fun executeDirectDirectoryDownload(request: DownloadRequest, directoryPath: String) {
        val targetDir = java.io.File(directoryPath)
        val folderLabel = BrowserDownloadHelper.extractTreeFolderLabel(Uri.fromFile(targetDir))

        // 1. Direct filesystem writeability
        if (BrowserDownloadHelper.canWriteToDirectory(this, targetDir)) {
            ensureNotificationPermissionRequested()
            viewModel.enqueueManagedDirectDirectoryDownload(request, directoryPath, folderLabel)
            return
        }

        // 2. Public Downloads on Android 10+ works via MediaStore without extra permissions
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            BrowserDownloadHelper.isPublicDownloadsDirectory(targetDir)
        ) {
            executeSystemDownload(request)
            return
        }

        // 3. Granted SAF tree (e.g., SD card grant) covering this path
        if (BrowserDownloadHelper.hasMatchingSafTreeGrant(this, directoryPath)) {
            ensureNotificationPermissionRequested()
            viewModel.enqueueManagedDirectDirectoryDownload(request, directoryPath, folderLabel)
            return
        }

        // 4. Request storage access before enqueueing transfer
        val hasFullAccess = BrowserDownloadHelper.hasAllFilesAccessPermission(this)
        if (!hasFullAccess) {
            viewModel.pendingDirectDownload = request to directoryPath
            viewModel.notifyMessage("Grant storage permission for ${targetDir.name} — download will resume automatically")
            requestAllFilesAccessSettings()
        } else {
            val kind = BrowserDownloadHelper.classifyTreeUriKind(Uri.fromFile(targetDir))
            viewModel.pendingSafTreeDownloadRequest = request
            viewModel.pendingSafTargetDirectoryPath = directoryPath
            viewModel.notifyMessage("Select your ${if (kind == StorageVolumeKind.SD_CARD) "SD Card" else "storage"} folder to allow writing")
            launchVolumeFolderPicker(kind)
        }
    }

    companion object {
        private const val EXTRA_INCOMING_LINK_HANDLED = "com.mdj.minibrowser.EXTRA_INCOMING_LINK_HANDLED"
        private const val EXTRA_WIDGET_ACTION_HANDLED = "com.mdj.minibrowser.EXTRA_WIDGET_ACTION_HANDLED"
    }
}
