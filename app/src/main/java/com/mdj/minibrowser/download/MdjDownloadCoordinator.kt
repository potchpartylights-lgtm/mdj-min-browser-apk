package com.mdj.minibrowser.download

import android.content.Context
import android.net.Uri
import android.os.Build
import com.mdj.minibrowser.data.local.BrowserDatabase
import com.mdj.minibrowser.data.local.DownloadRecordEntity
import com.mdj.minibrowser.domain.DownloadTransferState
import com.mdj.minibrowser.domain.DownloadTransferStatus
import com.mdj.minibrowser.ui.DownloadRequest
import com.mdj.minibrowser.webview.BrowserDownloadHelper
import com.mdj.minibrowser.webview.DownloadResumeOptions
import com.mdj.minibrowser.webview.DownloadTransferResult
import com.mdj.minibrowser.webview.MdjFileExplorerHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

sealed interface DownloadTargetSpec {
    data object SystemDownloads : DownloadTargetSpec
    data class CustomTree(val treeUriString: String, val folderLabel: String) : DownloadTargetSpec
    data class DirectDirectory(val directoryPath: String, val folderLabel: String) : DownloadTargetSpec
    data class SafUri(val destinationUriString: String, val folderLabel: String) : DownloadTargetSpec
}

sealed interface DownloadCoordinatorEvent {
    data class Message(
        val text: String,
        val completedTarget: DownloadTransferState? = null
    ) : DownloadCoordinatorEvent
}

class MdjDownloadCoordinator private constructor(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)

    val connectivityMonitor = NetworkConnectivityMonitor(appContext)

    private val _transfers = MutableStateFlow<List<DownloadTransferState>>(emptyList())
    val transfers: StateFlow<List<DownloadTransferState>> = _transfers.asStateFlow()

    private val _events = MutableSharedFlow<DownloadCoordinatorEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<DownloadCoordinatorEvent> = _events.asSharedFlow()

    private val jobs = ConcurrentHashMap<String, Job>()
    private val requests = ConcurrentHashMap<String, DownloadRequest>()
    private val targets = ConcurrentHashMap<String, DownloadTargetSpec>()
    private val speedSamples = ConcurrentHashMap<String, Pair<Long, Long>>()
    private val recordedCompletedIds: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())
    private val terminalStateLock = Any()

    @Volatile
    var retryDelaysMs: LongArray = DownloadRecoveryPolicy.DEFAULT_RETRY_DELAYS_MS

    @Volatile
    var foregroundServiceEnabled: Boolean = true

    @Volatile
    private var downloadRecordSaver: (suspend (DownloadTransferState) -> Unit)? = null

    fun attachDownloadRecordSaver(saver: (suspend (DownloadTransferState) -> Unit)?) {
        downloadRecordSaver = saver
    }

    fun getRequest(id: String): DownloadRequest? = requests[id]

    fun hasManagedTarget(id: String): Boolean = targets.containsKey(id)

    fun enqueueSystemDownloads(request: DownloadRequest): String {
        return enqueueManagedDownload(request, DownloadTargetSpec.SystemDownloads)
    }

    fun enqueueCustomTree(
        request: DownloadRequest,
        treeUriString: String,
        folderLabel: String
    ): String {
        return enqueueManagedDownload(
            request = request,
            targetSpec = DownloadTargetSpec.CustomTree(treeUriString, folderLabel)
        )
    }

    fun enqueueDirectDirectory(
        request: DownloadRequest,
        directoryPath: String,
        folderLabel: String
    ): String {
        return enqueueManagedDownload(
            request = request,
            targetSpec = DownloadTargetSpec.DirectDirectory(directoryPath, folderLabel)
        )
    }

    fun enqueueSafUri(
        request: DownloadRequest,
        destinationUriString: String,
        folderLabel: String = "Selected Location"
    ): String {
        return enqueueManagedDownload(
            request = request,
            targetSpec = DownloadTargetSpec.SafUri(destinationUriString, folderLabel)
        )
    }

    fun enqueueManagedDownload(
        request: DownloadRequest,
        targetSpec: DownloadTargetSpec
    ): String {
        val safeFileName = BrowserDownloadHelper.sanitizeFileName(request.fileName)
        val effectiveMime = BrowserDownloadHelper.resolveEffectiveMimeType(safeFileName, request.mimeType)
        val sanitizedRequest = request.copy(fileName = safeFileName, mimeType = effectiveMime)
        val (destinationLabel, folderPathOrUri) = resolveDestinationMeta(targetSpec)

        val existingActive = _transfers.value.firstOrNull { item ->
            val existingBlobId = requests[item.id]?.blobTransferId
            val sameBlob = if (sanitizedRequest.blobTransferId != null || existingBlobId != null) {
                existingBlobId == sanitizedRequest.blobTransferId
            } else {
                true
            }
            item.status.isRecoveringOrActive &&
                sameBlob &&
                item.url == sanitizedRequest.url &&
                item.folderPathOrUri == folderPathOrUri &&
                item.fileName == safeFileName &&
                (targetSpec !is DownloadTargetSpec.SafUri || item.stagedUriString == targetSpec.destinationUriString)
        }
        if (existingActive != null) {
            _events.tryEmit(
                DownloadCoordinatorEvent.Message("Already downloading ${existingActive.fileName}")
            )
            return existingActive.id
        }

        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        requests[id] = sanitizedRequest
        targets[id] = targetSpec
        speedSamples[id] = now to 0L

        val initialBlobTotal = sanitizedRequest.blobTransferId
            ?.let { BlobDownloadStagingStore.getInstance(appContext).getSnapshot(it)?.totalBytes }
            ?.takeIf { it >= 0L }
            ?: -1L
        val initialStagedUri = (targetSpec as? DownloadTargetSpec.SafUri)?.destinationUriString
        val entry = DownloadTransferState(
            id = id,
            fileName = safeFileName,
            url = sanitizedRequest.url,
            mimeType = effectiveMime,
            destinationLabel = destinationLabel,
            folderPathOrUri = folderPathOrUri,
            downloadedBytes = 0L,
            totalBytes = initialBlobTotal,
            speedBytesPerSec = 0L,
            startedAtMillis = now,
            status = DownloadTransferStatus.IN_PROGRESS,
            stagedUriString = initialStagedUri,
            retryAttempt = 0,
            maxRetryAttempts = DownloadRecoveryPolicy.MAX_AUTO_RETRY_ATTEMPTS
        )
        _transfers.update { list -> (listOf(entry) + list).take(25) }
        if (!sanitizedRequest.blobTransferId.isNullOrBlank() || sanitizedRequest.url.startsWith("blob:", ignoreCase = true)) {
            MdjBlobDiag.stage(
                8,
                "COORD_ENQUEUE",
                sanitizedRequest.diagTraceId,
                sanitizedRequest.blobTransferId,
                null,
                "dlId=$id target=${targetSpec::class.simpleName} file=$safeFileName mime=$effectiveMime initialTotal=$initialBlobTotal"
            )
        }
        syncForeground()
        _events.tryEmit(DownloadCoordinatorEvent.Message("Downloading $safeFileName"))
        launchDownloadJob(id)
        return id
    }

    // Legacy / test-compatible manual tracking API
    fun startManualTransfer(
        request: DownloadRequest,
        destinationLabel: String,
        folderPathOrUri: String = ""
    ): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val safeFileName = BrowserDownloadHelper.sanitizeFileName(request.fileName)
        requests[id] = request
        speedSamples[id] = now to 0L
        val entry = DownloadTransferState(
            id = id,
            fileName = safeFileName,
            url = request.url,
            mimeType = request.mimeType,
            destinationLabel = destinationLabel,
            folderPathOrUri = folderPathOrUri,
            downloadedBytes = 0L,
            totalBytes = -1L,
            speedBytesPerSec = 0L,
            startedAtMillis = now,
            status = DownloadTransferStatus.IN_PROGRESS
        )
        _transfers.update { list -> (listOf(entry) + list).take(25) }
        return id
    }

    fun updateTransferProgress(id: String, downloadedBytes: Long, totalBytes: Long) {
        val now = System.currentTimeMillis()
        val prevSample = speedSamples[id]
        val computedSpeed: Long? = if (prevSample != null) {
            val dtMs = now - prevSample.first
            val dBytes = (downloadedBytes - prevSample.second).coerceAtLeast(0L)
            if (dtMs >= 250L) {
                speedSamples[id] = now to downloadedBytes
                (dBytes * 1000L) / dtMs
            } else {
                null
            }
        } else {
            speedSamples[id] = now to downloadedBytes
            null
        }
        _transfers.update { list ->
            list.map { item ->
                if (item.id == id && item.status == DownloadTransferStatus.IN_PROGRESS) {
                    item.copy(
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSec = computedSpeed ?: item.speedBytesPerSec
                    )
                } else {
                    item
                }
            }
        }
    }

    fun completeTransfer(
        id: String,
        finalFileName: String,
        mimeType: String,
        totalBytes: Long,
        savedUriString: String?,
        folderLabel: String? = null,
        folderPathOrUri: String? = null,
        emitTerminalAlert: Boolean = true
    ): DownloadTransferState? {
        speedSamples.remove(id)
        var completedState: DownloadTransferState? = null
        synchronized(terminalStateLock) {
            val currentList = _transfers.value
            val updatedList = currentList.map { item ->
                if (item.id == id) {
                    val resolvedFolderLabel = folderLabel?.takeIf { it.isNotBlank() } ?: item.destinationLabel
                    val resolvedFolderPath = folderPathOrUri?.takeIf { it.isNotBlank() } ?: item.folderPathOrUri
                    val updated = item.copy(
                        fileName = finalFileName,
                        mimeType = mimeType,
                        destinationLabel = resolvedFolderLabel.ifBlank { item.destinationLabel },
                        folderPathOrUri = resolvedFolderPath,
                        downloadedBytes = totalBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSec = 0L,
                        status = DownloadTransferStatus.COMPLETED,
                        savedUriString = savedUriString,
                        stagedUriString = savedUriString ?: item.stagedUriString,
                        errorMessage = null
                    )
                    completedState = updated
                    updated
                } else {
                    item
                }
            }
            val finalItem = completedState
            if (finalItem != null && !savedUriString.isNullOrBlank() && recordedCompletedIds.add(id)) {
                scope.launch {
                    persistCompletedRecord(finalItem)
                }
            }
            if (finalItem != null && emitTerminalAlert) {
                MdjDownloadService.postTerminalNotification(appContext, finalItem)
                _events.tryEmit(
                    DownloadCoordinatorEvent.Message(
                        text = "Saved to file: ${finalItem.fileName}",
                        completedTarget = finalItem
                    )
                )
            }
            _transfers.value = updatedList
        }
        requests[id]?.blobTransferId?.let { blobId ->
            MdjBlobDiag.stage(9, "COORD_COMPLETE_RELEASE", requests[id]?.diagTraceId, blobId, null, "dlId=$id file=$finalFileName bytes=$totalBytes uriScheme=${savedUriString?.substringBefore(':')}")
            BlobDownloadStagingStore.getInstance(appContext).releaseTransfer(blobId)
        }
        syncForeground()
        return completedState
    }

    fun recordImmediateFailure(
        fileName: String,
        mimeType: String,
        errorMessage: String,
        sourceUrl: String = ""
    ): String {
        val id = UUID.randomUUID().toString()
        val safeName = BrowserDownloadHelper.sanitizeFileName(fileName.ifBlank { "download" })
        val effectiveMime = BrowserDownloadHelper.resolveEffectiveMimeType(safeName, mimeType)
        val cleanError = errorMessage.trim().ifBlank { "Download failed" }
        MdjBlobDiag.error(
            5,
            "COORD_IMMEDIATE_FAIL",
            null,
            null,
            null,
            "dlId=$id file=$safeName mime=$effectiveMime msg=$cleanError url=${MdjBlobDiag.describeUrl(sourceUrl)}"
        )
        val entry = DownloadTransferState(
            id = id,
            fileName = safeName,
            url = sourceUrl,
            mimeType = effectiveMime,
            destinationLabel = "Downloads",
            folderPathOrUri = MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION,
            downloadedBytes = 0L,
            totalBytes = -1L,
            speedBytesPerSec = 0L,
            startedAtMillis = System.currentTimeMillis(),
            status = DownloadTransferStatus.FAILED,
            errorMessage = cleanError
        )
        _transfers.update { list -> (listOf(entry) + list).take(25) }
        MdjDownloadService.postTerminalNotification(appContext, entry)
        _events.tryEmit(DownloadCoordinatorEvent.Message(cleanError))
        syncForeground()
        return id
    }

    fun failTransfer(id: String, errorMessage: String, emitTerminalAlert: Boolean = false) {
        speedSamples.remove(id)
        requests[id]?.let { req ->
            if (!req.blobTransferId.isNullOrBlank() || req.url.startsWith("blob:", ignoreCase = true)) {
                MdjBlobDiag.error(8, "COORD_FAIL_TRANSFER", req.diagTraceId, req.blobTransferId, null, "dlId=$id msg=$errorMessage")
            }
        }
        requests[id]?.blobTransferId?.let { blobId ->
            BlobDownloadStagingStore.getInstance(appContext).releaseTransfer(blobId)
        }
        synchronized(terminalStateLock) {
            var failedItem: DownloadTransferState? = null
            val updatedList = _transfers.value.map { item ->
                if (item.id == id &&
                    item.status != DownloadTransferStatus.PAUSED &&
                    item.status != DownloadTransferStatus.CANCELED
                ) {
                    val updated = item.copy(
                        speedBytesPerSec = 0L,
                        status = DownloadTransferStatus.FAILED,
                        errorMessage = errorMessage
                    )
                    failedItem = updated
                    updated
                } else {
                    item
                }
            }
            val terminalItem = failedItem
            if (emitTerminalAlert && terminalItem != null) {
                MdjDownloadService.postTerminalNotification(appContext, terminalItem)
                _events.tryEmit(DownloadCoordinatorEvent.Message(errorMessage))
            }
            _transfers.value = updatedList
        }
        syncForeground()
    }

    fun pauseTransfer(id: String): Boolean {
        val current = _transfers.value.firstOrNull { it.id == id } ?: return false
        if (!current.status.isRecoveringOrActive) return false
        speedSamples.remove(id)
        _transfers.update { list ->
            list.map { item ->
                if (item.id == id) {
                    item.copy(
                        speedBytesPerSec = 0L,
                        status = DownloadTransferStatus.PAUSED,
                        errorMessage = null
                    )
                } else {
                    item
                }
            }
        }
        jobs.remove(id)?.cancel()
        syncForeground()
        return true
    }

    fun cancelTransfer(id: String): Boolean {
        val current = _transfers.value.firstOrNull { it.id == id } ?: return false
        if (!current.status.isInQueue) return false
        speedSamples.remove(id)
        val stagedToClean = current.stagedUriString
        _transfers.update { list ->
            list.map { item ->
                if (item.id == id) {
                    item.copy(
                        speedBytesPerSec = 0L,
                        status = DownloadTransferStatus.CANCELED,
                        stagedUriString = null,
                        errorMessage = "Download canceled"
                    )
                } else {
                    item
                }
            }
        }
        jobs.remove(id)?.cancel()
        requests[id]?.blobTransferId?.let { blobId ->
            BlobDownloadStagingStore.getInstance(appContext).cancelTransfer(blobId)
        }
        if (!stagedToClean.isNullOrBlank()) {
            scope.launch {
                BrowserDownloadHelper.cleanupStagedTarget(appContext, stagedToClean)
            }
        }
        syncForeground()
        return true
    }

    fun resumeManagedTransfer(id: String): Boolean {
        val transfer = _transfers.value.firstOrNull { it.id == id } ?: return false
        if (transfer.status != DownloadTransferStatus.PAUSED) return false
        val targetSpec = resolveTargetForTransfer(transfer) ?: return false
        val req = requests[id] ?: DownloadRequest(
            url = transfer.url,
            userAgent = "",
            contentDisposition = "",
            mimeType = transfer.mimeType,
            fileName = transfer.fileName
        )
        if (transfer.url.startsWith("blob:", ignoreCase = true) &&
            !BlobDownloadStagingStore.getInstance(appContext).hasActiveOrReadySession(req.blobTransferId)
        ) {
            return false
        }
        requests[id] = req
        targets[id] = targetSpec
        val stagedOnDisk = BrowserDownloadHelper.measureStagedBytes(appContext, transfer.stagedUriString)
        speedSamples[id] = System.currentTimeMillis() to stagedOnDisk
        _transfers.update { list ->
            list.map { item ->
                if (item.id == id) {
                    item.copy(
                        status = DownloadTransferStatus.IN_PROGRESS,
                        retryAttempt = 0,
                        speedBytesPerSec = 0L,
                        downloadedBytes = maxOf(item.downloadedBytes, stagedOnDisk),
                        errorMessage = null
                    )
                } else {
                    item
                }
            }
        }
        syncForeground()
        launchDownloadJob(id)
        return true
    }

    fun retryManagedTransfer(id: String): Boolean {
        val transfer = _transfers.value.firstOrNull { it.id == id } ?: return false
        if (transfer.status != DownloadTransferStatus.FAILED &&
            transfer.status != DownloadTransferStatus.CANCELED
        ) {
            return false
        }
        val targetSpec = resolveTargetForTransfer(transfer) ?: return false
        val req = requests[id] ?: DownloadRequest(
            url = transfer.url,
            userAgent = "",
            contentDisposition = "",
            mimeType = transfer.mimeType,
            fileName = transfer.fileName
        )
        if (transfer.url.startsWith("blob:", ignoreCase = true) &&
            !BlobDownloadStagingStore.getInstance(appContext).hasActiveOrReadySession(req.blobTransferId)
        ) {
            return false
        }
        requests[id] = req
        targets[id] = targetSpec
        val preservedStaged = if (transfer.status == DownloadTransferStatus.FAILED) {
            transfer.stagedUriString
        } else {
            null
        }
        val stagedBytes = BrowserDownloadHelper.measureStagedBytes(appContext, preservedStaged)
        speedSamples[id] = System.currentTimeMillis() to stagedBytes
        _transfers.update { list ->
            list.map { item ->
                if (item.id == id) {
                    item.copy(
                        status = DownloadTransferStatus.IN_PROGRESS,
                        retryAttempt = 0,
                        speedBytesPerSec = 0L,
                        stagedUriString = preservedStaged,
                        downloadedBytes = stagedBytes,
                        errorMessage = null
                    )
                } else {
                    item
                }
            }
        }
        syncForeground()
        launchDownloadJob(id)
        return true
    }

    fun dismissTransfer(id: String, cancelBlobStaging: Boolean = true) {
        jobs.remove(id)?.cancel()
        val removedReq = requests.remove(id)
        if (cancelBlobStaging) {
            removedReq?.blobTransferId?.let { blobId ->
                BlobDownloadStagingStore.getInstance(appContext).cancelTransfer(blobId)
            }
        }
        targets.remove(id)
        speedSamples.remove(id)
        _transfers.update { list -> list.filterNot { it.id == id } }
        syncForeground()
    }

    fun clearFinishedTransfers() {
        val removedIds = _transfers.value
            .filter { !it.status.isInQueue }
            .map { it.id }
        removedIds.forEach { id ->
            jobs.remove(id)?.cancel()
            val removedReq = requests.remove(id)
            removedReq?.blobTransferId?.let { blobId ->
                BlobDownloadStagingStore.getInstance(appContext).cancelTransfer(blobId)
            }
            targets.remove(id)
            speedSamples.remove(id)
        }
        _transfers.update { list -> list.filter { it.status.isInQueue } }
        syncForeground()
    }

    fun resetForTesting() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        requests.clear()
        targets.clear()
        speedSamples.clear()
        recordedCompletedIds.clear()
        downloadRecordSaver = null
        retryDelaysMs = DownloadRecoveryPolicy.DEFAULT_RETRY_DELAYS_MS
        foregroundServiceEnabled = true
        connectivityMonitor.setTestOnlineOverride(null)
        _transfers.value = emptyList()
        BlobDownloadStagingStore.getInstance(appContext).resetForTesting()
    }

    private fun launchDownloadJob(id: String) {
        jobs.remove(id)?.cancel()
        val job = scope.launch {
            runManagedDownload(id)
        }
        jobs[id] = job
        job.invokeOnCompletion {
            jobs.remove(id, job)
        }
    }

    private suspend fun runManagedDownload(id: String) {
        val request = requests[id] ?: return
        val targetSpec = targets[id] ?: return

        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val snapshot = _transfers.value.firstOrNull { it.id == id } ?: return
                if (snapshot.status == DownloadTransferStatus.PAUSED ||
                    snapshot.status == DownloadTransferStatus.CANCELED ||
                    snapshot.status == DownloadTransferStatus.COMPLETED
                ) {
                    return
                }

                val isLocalDataOrBlob = !request.blobTransferId.isNullOrBlank() ||
                    request.url.trim().let {
                        it.startsWith("data:", ignoreCase = true) ||
                            it.startsWith("blob:", ignoreCase = true)
                    }
                if (!connectivityMonitor.isOnlineNow() && !isLocalDataOrBlob) {
                    val waitOutcome = awaitConnectivityBeforeAttempt(id)
                    if (!waitOutcome) return
                    continue
                }

                var failure: Throwable? = null
                val result: DownloadTransferResult? = try {
                    executeTargetOnce(id, request, targetSpec, snapshot).getOrThrow()
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    failure = t
                    if (isLocalDataOrBlob) {
                        MdjBlobDiag.error(
                            8,
                            "COORD_EXEC_FAILED",
                            request.diagTraceId,
                            request.blobTransferId,
                            null,
                            "dlId=$id target=${targetSpec::class.simpleName}",
                            t
                        )
                    }
                    null
                }

                if (result != null) {
                    val (destLabel, destPathOrUri) = resolveDestinationMeta(targetSpec)
                    completeTransfer(
                        id = id,
                        finalFileName = result.fileName,
                        mimeType = result.mimeType,
                        totalBytes = result.totalBytes,
                        savedUriString = result.uri?.toString() ?: snapshot.stagedUriString,
                        folderLabel = destLabel,
                        folderPathOrUri = destPathOrUri,
                        emitTerminalAlert = true
                    )
                    return
                }

                val latestState = _transfers.value.firstOrNull { it.id == id } ?: return
                if (latestState.status == DownloadTransferStatus.PAUSED ||
                    latestState.status == DownloadTransferStatus.CANCELED
                ) {
                    return
                }

                // Refresh actual partial bytes from disk/URI so UI and next Range offset stay exact
                val measuredBytes = BrowserDownloadHelper.measureStagedBytes(
                    appContext,
                    latestState.stagedUriString
                )
                if (measuredBytes > 0L) {
                    updateTransferState(id) {
                        it.copy(downloadedBytes = measuredBytes)
                    }
                }

                val isOnline = connectivityMonitor.isOnlineNow()
                val error = failure ?: IOException("Download failed")
                val classification = DownloadRecoveryPolicy.classifyFailure(error, isOnline)

                when (classification) {
                    is DownloadFailureClassification.Permanent -> {
                        if (measuredBytes <= 0L && !latestState.stagedUriString.isNullOrBlank() &&
                            targetSpec !is DownloadTargetSpec.SafUri
                        ) {
                            BrowserDownloadHelper.cleanupStagedTarget(
                                appContext,
                                latestState.stagedUriString
                            )
                            updateTransferState(id) { it.copy(stagedUriString = null) }
                        }
                        failTransfer(
                            id = id,
                            errorMessage = classification.reason,
                            emitTerminalAlert = true
                        )
                        return
                    }
                    is DownloadFailureClassification.Transient -> {
                        val nextAttempt = latestState.retryAttempt + 1
                        if (nextAttempt > latestState.maxRetryAttempts) {
                            failTransfer(
                                id = id,
                                errorMessage = DownloadRecoveryPolicy.FAILURE_AFTER_RETRIES_MESSAGE,
                                emitTerminalAlert = true
                            )
                            return
                        }

                        // Step 1: Wait until internet is restored (if currently offline)
                        if (!connectivityMonitor.isOnlineNow()) {
                            updateTransferState(id) {
                                it.copy(
                                    status = DownloadTransferStatus.WAITING_FOR_CONNECTION,
                                    speedBytesPerSec = 0L,
                                    errorMessage = "Waiting for connection"
                                )
                            }
                            syncForeground()
                            connectivityMonitor.awaitOnline()
                            currentCoroutineContext().ensureActive()
                            val postWaitState = _transfers.value.firstOrNull { it.id == id } ?: return
                            if (postWaitState.status == DownloadTransferStatus.PAUSED ||
                                postWaitState.status == DownloadTransferStatus.CANCELED
                            ) {
                                return
                            }
                        }

                        // Step 2: Backoff before retry attempt
                        updateTransferState(id) {
                            it.copy(
                                status = DownloadTransferStatus.RETRYING,
                                retryAttempt = nextAttempt,
                                speedBytesPerSec = 0L,
                                errorMessage = "Retrying ($nextAttempt/${it.maxRetryAttempts})"
                            )
                        }
                        syncForeground()

                        val delayMs = DownloadRecoveryPolicy.retryDelayMillisForAttempt(
                            attemptNumber = nextAttempt,
                            schedule = retryDelaysMs
                        )
                        delay(delayMs)
                        currentCoroutineContext().ensureActive()

                        // Step 3: Re-check connectivity right before opening HTTP socket
                        if (!connectivityMonitor.isOnlineNow()) {
                            updateTransferState(id) {
                                it.copy(
                                    status = DownloadTransferStatus.WAITING_FOR_CONNECTION,
                                    speedBytesPerSec = 0L,
                                    errorMessage = "Waiting for connection"
                                )
                            }
                            syncForeground()
                            connectivityMonitor.awaitOnline()
                            currentCoroutineContext().ensureActive()
                        }

                        val preResumeState = _transfers.value.firstOrNull { it.id == id } ?: return
                        if (preResumeState.status == DownloadTransferStatus.PAUSED ||
                            preResumeState.status == DownloadTransferStatus.CANCELED
                        ) {
                            return
                        }

                        val bytesBeforeResume = BrowserDownloadHelper.measureStagedBytes(
                            appContext,
                            preResumeState.stagedUriString
                        )
                        speedSamples[id] = System.currentTimeMillis() to bytesBeforeResume
                        updateTransferState(id) {
                            it.copy(
                                status = DownloadTransferStatus.IN_PROGRESS,
                                downloadedBytes = bytesBeforeResume,
                                speedBytesPerSec = 0L,
                                errorMessage = null
                            )
                        }
                        syncForeground()
                    }
                }
            }
        } catch (_: CancellationException) {
            // User paused or canceled cleanly; state already transitioned by caller.
            syncForeground()
        }
    }

    private suspend fun awaitConnectivityBeforeAttempt(id: String): Boolean {
        val current = _transfers.value.firstOrNull { it.id == id } ?: return false
        val nextAttempt = current.retryAttempt + 1
        if (nextAttempt > current.maxRetryAttempts) {
            failTransfer(
                id = id,
                errorMessage = DownloadRecoveryPolicy.FAILURE_AFTER_RETRIES_MESSAGE,
                emitTerminalAlert = true
            )
            return false
        }
        updateTransferState(id) {
            it.copy(
                status = DownloadTransferStatus.WAITING_FOR_CONNECTION,
                speedBytesPerSec = 0L,
                errorMessage = "Waiting for connection"
            )
        }
        syncForeground()
        connectivityMonitor.awaitOnline()
        currentCoroutineContext().ensureActive()
        val afterOnline = _transfers.value.firstOrNull { it.id == id } ?: return false
        if (afterOnline.status == DownloadTransferStatus.PAUSED ||
            afterOnline.status == DownloadTransferStatus.CANCELED
        ) {
            return false
        }
        updateTransferState(id) {
            it.copy(
                status = DownloadTransferStatus.RETRYING,
                retryAttempt = nextAttempt,
                speedBytesPerSec = 0L,
                errorMessage = "Retrying ($nextAttempt/${it.maxRetryAttempts})"
            )
        }
        syncForeground()
        delay(DownloadRecoveryPolicy.retryDelayMillisForAttempt(nextAttempt, retryDelaysMs))
        currentCoroutineContext().ensureActive()
        updateTransferState(id) {
            it.copy(
                status = DownloadTransferStatus.IN_PROGRESS,
                speedBytesPerSec = 0L,
                errorMessage = null
            )
        }
        syncForeground()
        return true
    }

    private suspend fun executeTargetOnce(
        id: String,
        request: DownloadRequest,
        targetSpec: DownloadTargetSpec,
        snapshot: DownloadTransferState
    ): Result<DownloadTransferResult> {
        val resumeOptions = DownloadResumeOptions(
            existingStagedUri = snapshot.stagedUriString?.takeIf { it.isNotBlank() }?.let(Uri::parse),
            resumeFromBytes = snapshot.downloadedBytes,
            expectedETagOrLastModified = snapshot.eTagOrLastModified,
            deletePartialOnFailure = false,
            onlineFlow = connectivityMonitor.isOnline,
            onTargetPrepared = { stagedUri, resolvedName, resolvedMime ->
                updateTransferState(id) {
                    it.copy(
                        stagedUriString = stagedUri,
                        fileName = resolvedName,
                        mimeType = resolvedMime
                    )
                }
            },
            onStreamMetadata = { totalBytes, canResumePartial, eTag, resumedOffset ->
                speedSamples[id] = System.currentTimeMillis() to resumedOffset
                updateTransferState(id) {
                    it.copy(
                        totalBytes = if (totalBytes > 0L) totalBytes else it.totalBytes,
                        canResumePartial = canResumePartial,
                        eTagOrLastModified = eTag ?: it.eTagOrLastModified,
                        downloadedBytes = resumedOffset
                    )
                }
            }
        )

        val progressCallback: (Long, Long) -> Unit = { downloaded, total ->
            updateTransferProgress(id, downloaded, total)
        }

        return when (targetSpec) {
            DownloadTargetSpec.SystemDownloads -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    BrowserDownloadHelper.downloadToMediaStoreDownloads(
                        context = appContext,
                        request = request,
                        onProgress = progressCallback,
                        resumeOptions = resumeOptions
                    )
                } else {
                    BrowserDownloadHelper.downloadToLegacyPublicDownloads(
                        context = appContext,
                        request = request,
                        onProgress = progressCallback,
                        resumeOptions = resumeOptions
                    )
                }
            }
            is DownloadTargetSpec.DirectDirectory -> {
                val targetDir = File(targetSpec.directoryPath)
                if (BrowserDownloadHelper.canWriteToDirectory(appContext, targetDir)) {
                    BrowserDownloadHelper.downloadToDirectDirectory(
                        context = appContext,
                        request = request,
                        directory = targetDir,
                        onProgress = progressCallback,
                        resumeOptions = resumeOptions
                    )
                } else {
                    BrowserDownloadHelper.downloadToMatchingSafDirectory(
                        context = appContext,
                        request = request,
                        directoryPath = targetSpec.directoryPath,
                        onProgress = progressCallback,
                        resumeOptions = resumeOptions
                    ) ?: Result.failure(
                        SecurityException("Storage access denied for ${targetDir.name}")
                    )
                }
            }
            is DownloadTargetSpec.CustomTree -> {
                BrowserDownloadHelper.downloadToCustomTree(
                    context = appContext,
                    request = request,
                    treeUri = Uri.parse(targetSpec.treeUriString),
                    onProgress = progressCallback,
                    resumeOptions = resumeOptions
                )
            }
            is DownloadTargetSpec.SafUri -> {
                BrowserDownloadHelper.downloadToSafUri(
                    context = appContext,
                    request = request,
                    destinationUri = Uri.parse(targetSpec.destinationUriString),
                    onProgress = progressCallback,
                    resumeOptions = resumeOptions
                )
            }
        }
    }

    private fun resolveTargetForTransfer(transfer: DownloadTransferState): DownloadTargetSpec? {
        targets[transfer.id]?.let { return it }
        val savedDest = transfer.folderPathOrUri.trim()
        return when {
            savedDest == MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION ->
                DownloadTargetSpec.SystemDownloads
            savedDest.startsWith("content://") ->
                DownloadTargetSpec.CustomTree(savedDest, transfer.destinationLabel.ifBlank { "Custom Folder" })
            savedDest.isNotBlank() ->
                DownloadTargetSpec.DirectDirectory(savedDest, transfer.destinationLabel.ifBlank { "Folder" })
            !transfer.stagedUriString.isNullOrBlank() && transfer.stagedUriString.startsWith("content://") ->
                DownloadTargetSpec.SafUri(transfer.stagedUriString, transfer.destinationLabel.ifBlank { "Selected Location" })
            !transfer.stagedUriString.isNullOrBlank() && transfer.stagedUriString.startsWith("file://") -> {
                val parent = File(Uri.parse(transfer.stagedUriString).path.orEmpty()).parentFile
                if (parent != null) {
                    DownloadTargetSpec.DirectDirectory(parent.absolutePath, transfer.destinationLabel.ifBlank { parent.name })
                } else {
                    null
                }
            }
            else -> null
        }
    }

    private fun resolveDestinationMeta(targetSpec: DownloadTargetSpec): Pair<String, String> {
        return when (targetSpec) {
            DownloadTargetSpec.SystemDownloads ->
                "Downloads" to MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION
            is DownloadTargetSpec.CustomTree ->
                targetSpec.folderLabel to targetSpec.treeUriString
            is DownloadTargetSpec.DirectDirectory ->
                targetSpec.folderLabel to targetSpec.directoryPath
            is DownloadTargetSpec.SafUri ->
                targetSpec.folderLabel to ""
        }
    }

    private fun updateTransferState(
        id: String,
        transform: (DownloadTransferState) -> DownloadTransferState
    ) {
        _transfers.update { list ->
            list.map { item -> if (item.id == id) transform(item) else item }
        }
    }

    private fun syncForeground() {
        if (foregroundServiceEnabled) {
            MdjDownloadService.syncForegroundService(appContext, _transfers.value)
        }
    }

    private suspend fun persistCompletedRecord(item: DownloadTransferState) {
        val saver = downloadRecordSaver
        if (saver != null) {
            runCatching { saver(item) }
            return
        }
        val uriString = item.savedUriString ?: return
        val cleanSourceUrl = if (item.url.startsWith("data:", ignoreCase = true) ||
            item.url.startsWith("blob:", ignoreCase = true)
        ) {
            ""
        } else {
            item.url
        }
        runCatching {
            BrowserDatabase.getInstance(appContext).downloadRecordDao().insert(
                DownloadRecordEntity(
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    sizeBytes = item.totalBytes.coerceAtLeast(0L),
                    folderLabel = item.destinationLabel.ifBlank { "Downloads" },
                    folderPath = item.folderPathOrUri,
                    fileUriString = uriString,
                    sourceUrl = cleanSourceUrl,
                    downloadedAt = System.currentTimeMillis()
                )
            )
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: MdjDownloadCoordinator? = null

        fun getInstance(context: Context): MdjDownloadCoordinator {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: MdjDownloadCoordinator(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }

        fun resetInstanceForTesting() {
            synchronized(this) {
                INSTANCE?.let { existing ->
                    existing.resetForTesting()
                    existing.connectivityMonitor.release()
                    existing.scope.cancel()
                }
                INSTANCE = null
            }
        }
    }
}
