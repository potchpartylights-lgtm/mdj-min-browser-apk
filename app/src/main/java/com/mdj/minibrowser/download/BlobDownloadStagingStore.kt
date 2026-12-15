package com.mdj.minibrowser.download

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class BlobTransferException(message: String, cause: Throwable? = null) : IOException(message, cause)

enum class BlobStagingPhase {
    STAGING,
    READY,
    FAILED,
    CANCELED
}

data class BlobStagingSnapshot(
    val phase: BlobStagingPhase,
    val receivedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val errorMessage: String? = null
)

class BlobDownloadStagingStore private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val stageRootDir: File = File(appContext.cacheDir, STAGE_DIR_NAME).apply {
        mkdirs()
    }.canonicalFile

    private class StagingSession(
        val transferId: String,
        val traceId: String,
        val tabId: String,
        val blobUrl: String,
        val fileName: String,
        val mimeType: String,
        val declaredTotalBytes: Long,
        val stagedFile: File,
        var outputStream: BufferedOutputStream?,
        var receivedBytes: Long = 0L,
        var expectedSeq: Int = 0,
        var lastActivityAtMillis: Long = System.currentTimeMillis(),
        val lock: Any = Any(),
        val stateFlow: MutableStateFlow<BlobStagingSnapshot>
    )

    private val sessions = ConcurrentHashMap<String, StagingSession>()

    init {
        sweepStaleStageFiles()
    }

    fun beginTransfer(
        tabId: String,
        blobUrl: String,
        fileName: String,
        mimeType: String,
        totalBytes: Long,
        traceId: String = ""
    ): String? {
        val diagTrace = traceId.ifBlank { MdjBlobDiag.newTraceId() }
        if (tabId.isBlank()) {
            MdjBlobDiag.warn(7, "STAGING_BEGIN_REJECT", diagTrace, null, tabId, "reason=blank_tabId")
            return null
        }
        val trimmedUrl = blobUrl.trim()
        val lowerUrl = trimmedUrl.lowercase()
        if (trimmedUrl.length > MAX_BLOB_URL_LENGTH ||
            (!lowerUrl.startsWith("blob:") && !lowerUrl.startsWith("data:"))
        ) {
            MdjBlobDiag.warn(7, "STAGING_BEGIN_REJECT", diagTrace, null, tabId, "reason=invalid_url url=${MdjBlobDiag.describeUrl(trimmedUrl)}")
            return null
        }
        if (totalBytes > MAX_BLOB_BYTES) {
            MdjBlobDiag.warn(7, "STAGING_BEGIN_REJECT", diagTrace, null, tabId, "reason=exceeds_max_bytes totalBytes=$totalBytes")
            return null
        }
        pruneExpiredSessions()
        val activeForTab = sessions.values.count { session ->
            session.tabId == tabId && session.stateFlow.value.phase == BlobStagingPhase.STAGING
        }
        if (activeForTab >= MAX_CONCURRENT_PER_TAB) {
            MdjBlobDiag.warn(7, "STAGING_BEGIN_REJECT", diagTrace, null, tabId, "reason=too_many_concurrent active=$activeForTab")
            return null
        }

        val transferId = UUID.randomUUID().toString()
        val stagedFile = resolveConfinedStageFile(transferId)
        if (stagedFile == null) {
            MdjBlobDiag.error(7, "STAGING_BEGIN_REJECT", diagTrace, transferId, tabId, "reason=resolve_stage_file_failed")
            return null
        }
        val stream = try {
            stageRootDir.mkdirs()
            BufferedOutputStream(FileOutputStream(stagedFile, false), IO_BUFFER_SIZE)
        } catch (e: Exception) {
            runCatching { stagedFile.delete() }
            MdjBlobDiag.error(7, "STAGING_BEGIN_FAIL", diagTrace, transferId, tabId, "reason=open_stage_stream_failed", e)
            return null
        }

        val normalizedTotal = if (totalBytes >= 0L) totalBytes else -1L
        val session = StagingSession(
            transferId = transferId,
            traceId = diagTrace,
            tabId = tabId,
            blobUrl = trimmedUrl,
            fileName = fileName,
            mimeType = mimeType,
            declaredTotalBytes = normalizedTotal,
            stagedFile = stagedFile,
            outputStream = stream,
            stateFlow = MutableStateFlow(
                BlobStagingSnapshot(
                    phase = BlobStagingPhase.STAGING,
                    receivedBytes = 0L,
                    totalBytes = normalizedTotal
                )
            )
        )
        sessions[transferId] = session
        MdjBlobDiag.stage(
            7,
            "STAGING_BEGIN_OK",
            diagTrace,
            transferId,
            tabId,
            "file=$fileName mime=$mimeType totalBytes=$normalizedTotal"
        )
        return transferId
    }

    fun appendChunk(
        transferId: String,
        tabId: String,
        seq: Int,
        base64Chunk: String
    ): Boolean {
        val session = sessions[transferId]
        if (session == null) {
            MdjBlobDiag.warn(7, "STAGING_CHUNK_REJECT", null, transferId, tabId, "reason=session_not_found seq=$seq")
            return false
        }
        if (session.tabId != tabId || seq < 0) {
            MdjBlobDiag.warn(7, "STAGING_CHUNK_REJECT", session.traceId, transferId, tabId, "reason=tab_or_seq_invalid seq=$seq")
            return false
        }
        if (base64Chunk.length > MAX_CHUNK_BASE64_LENGTH) {
            failTransfer(transferId, tabId, "Blob download chunk exceeded safety limit")
            return false
        }

        val decoded = try {
            if (base64Chunk.isEmpty()) ByteArray(0) else Base64.decode(base64Chunk, Base64.DEFAULT)
        } catch (iae: IllegalArgumentException) {
            MdjBlobDiag.error(7, "STAGING_CHUNK_DECODE_ERR", session.traceId, transferId, tabId, "seq=$seq", iae)
            failTransfer(transferId, tabId, "Corrupted blob chunk received from page")
            return false
        }

        if (decoded.size > MAX_CHUNK_DECODED_BYTES) {
            failTransfer(transferId, tabId, "Blob download chunk exceeded size limit")
            return false
        }

        synchronized(session.lock) {
            if (session.stateFlow.value.phase != BlobStagingPhase.STAGING) {
                MdjBlobDiag.warn(7, "STAGING_CHUNK_REJECT", session.traceId, transferId, tabId, "reason=phase_${session.stateFlow.value.phase} seq=$seq")
                return false
            }
            if (seq != session.expectedSeq) {
                MdjBlobDiag.warn(7, "STAGING_CHUNK_OOO", session.traceId, transferId, tabId, "seq=$seq expected=${session.expectedSeq}")
                closeAndDeleteLocked(
                    session,
                    BlobStagingPhase.FAILED,
                    "Blob download stream received out-of-order chunk"
                )
                return false
            }
            val nextBytes = session.receivedBytes + decoded.size.toLong()
            if (nextBytes > MAX_BLOB_BYTES) {
                closeAndDeleteLocked(
                    session,
                    BlobStagingPhase.FAILED,
                    "Blob download exceeds maximum supported file size"
                )
                return false
            }
            val out = session.outputStream ?: return false
            try {
                if (decoded.isNotEmpty()) {
                    out.write(decoded)
                }
                session.receivedBytes = nextBytes
                session.expectedSeq = seq + 1
                session.lastActivityAtMillis = System.currentTimeMillis()
                val reportedTotal = maxOf(session.declaredTotalBytes, nextBytes)
                session.stateFlow.value = BlobStagingSnapshot(
                    phase = BlobStagingPhase.STAGING,
                    receivedBytes = nextBytes,
                    totalBytes = if (session.declaredTotalBytes >= 0L) reportedTotal else -1L
                )
                if (seq == 0 || seq % 4 == 0 || (session.declaredTotalBytes > 0L && nextBytes >= session.declaredTotalBytes)) {
                    MdjBlobDiag.stage(
                        7,
                        "STAGING_CHUNK_SAVED",
                        session.traceId,
                        transferId,
                        tabId,
                        "seq=$seq chunkBytes=${decoded.size} received=$nextBytes/${session.declaredTotalBytes}"
                    )
                }
                return true
            } catch (io: IOException) {
                MdjBlobDiag.error(7, "STAGING_CHUNK_IO_ERR", session.traceId, transferId, tabId, "seq=$seq", io)
                closeAndDeleteLocked(
                    session,
                    BlobStagingPhase.FAILED,
                    io.message ?: "Failed writing temporary blob download"
                )
                return false
            }
        }
    }

    fun finishTransfer(
        transferId: String,
        tabId: String,
        expectedBytes: Long
    ): Boolean {
        val session = sessions[transferId]
        if (session == null) {
            MdjBlobDiag.warn(7, "STAGING_FINISH_REJECT", null, transferId, tabId, "reason=session_not_found")
            return false
        }
        if (session.tabId != tabId) {
            MdjBlobDiag.warn(7, "STAGING_FINISH_REJECT", session.traceId, transferId, tabId, "reason=tab_mismatch")
            return false
        }
        synchronized(session.lock) {
            if (session.stateFlow.value.phase != BlobStagingPhase.STAGING) {
                MdjBlobDiag.warn(7, "STAGING_FINISH_REJECT", session.traceId, transferId, tabId, "reason=phase_${session.stateFlow.value.phase}")
                return false
            }
            val out = session.outputStream
            session.outputStream = null
            try {
                out?.flush()
                out?.close()
            } catch (io: IOException) {
                MdjBlobDiag.error(7, "STAGING_FINISH_CLOSE_ERR", session.traceId, transferId, tabId, "", io)
                runCatching { session.stagedFile.delete() }
                session.stateFlow.value = BlobStagingSnapshot(
                    phase = BlobStagingPhase.FAILED,
                    receivedBytes = session.receivedBytes,
                    totalBytes = session.declaredTotalBytes,
                    errorMessage = io.message ?: "Failed finalizing staged blob download"
                )
                return false
            }

            val actualFileBytes = if (session.stagedFile.exists() && session.stagedFile.isFile) {
                session.stagedFile.length()
            } else {
                -1L
            }
            if ((expectedBytes >= 0L && session.receivedBytes != expectedBytes) ||
                actualFileBytes != session.receivedBytes
            ) {
                MdjBlobDiag.error(
                    7,
                    "STAGING_FINISH_MISMATCH",
                    session.traceId,
                    transferId,
                    tabId,
                    "received=${session.receivedBytes} expected=$expectedBytes diskBytes=$actualFileBytes"
                )
                runCatching { session.stagedFile.delete() }
                session.stateFlow.value = BlobStagingSnapshot(
                    phase = BlobStagingPhase.FAILED,
                    receivedBytes = session.receivedBytes,
                    totalBytes = expectedBytes,
                    errorMessage = "Blob download ended incomplete before finishing"
                )
                return false
            }

            session.lastActivityAtMillis = System.currentTimeMillis()
            session.stateFlow.value = BlobStagingSnapshot(
                phase = BlobStagingPhase.READY,
                receivedBytes = session.receivedBytes,
                totalBytes = session.receivedBytes
            )
            MdjBlobDiag.stage(
                7,
                "STAGING_READY",
                session.traceId,
                transferId,
                tabId,
                "chunks=${session.expectedSeq} bytes=${session.receivedBytes} diskBytes=$actualFileBytes"
            )
            return true
        }
    }

    fun failTransfer(
        transferId: String,
        tabId: String,
        errorMessage: String
    ) {
        val session = sessions[transferId] ?: return
        if (session.tabId != tabId) return
        val cleanMsg = errorMessage.trim().ifBlank { "Blob download failed before completion" }
        MdjBlobDiag.error(7, "STAGING_FAIL", session.traceId, transferId, tabId, "msg=$cleanMsg received=${session.receivedBytes}")
        synchronized(session.lock) {
            if (session.stateFlow.value.phase == BlobStagingPhase.READY ||
                session.stateFlow.value.phase == BlobStagingPhase.CANCELED
            ) {
                return
            }
            closeAndDeleteLocked(session, BlobStagingPhase.FAILED, cleanMsg)
        }
    }

    fun cancelTransfer(transferId: String?) {
        if (transferId.isNullOrBlank()) return
        val session = sessions.remove(transferId) ?: return
        MdjBlobDiag.warn(7, "STAGING_CANCEL", session.traceId, transferId, session.tabId, "received=${session.receivedBytes}")
        synchronized(session.lock) {
            closeAndDeleteLocked(session, BlobStagingPhase.CANCELED, "Download canceled")
        }
    }

    fun releaseTransfer(transferId: String?) {
        if (transferId.isNullOrBlank()) return
        val session = sessions.remove(transferId) ?: return
        MdjBlobDiag.stage(7, "STAGING_RELEASE", session.traceId, transferId, session.tabId, "phase=${session.stateFlow.value.phase}")
        synchronized(session.lock) {
            runCatching { session.outputStream?.close() }
            session.outputStream = null
            runCatching {
                if (session.stagedFile.exists()) {
                    session.stagedFile.delete()
                }
            }
        }
    }

    fun cancelTransfersForTab(tabId: String) {
        if (tabId.isBlank()) return
        val matchingIds = sessions.values
            .filter { it.tabId == tabId }
            .map { it.transferId }
        matchingIds.forEach { cancelTransfer(it) }
    }

    fun cancelPendingStagingForTab(tabId: String) {
        if (tabId.isBlank()) return
        val stagingIds = sessions.values
            .filter { it.tabId == tabId && it.stateFlow.value.phase == BlobStagingPhase.STAGING }
            .map { it.transferId }
        stagingIds.forEach { cancelTransfer(it) }
    }

    fun getSnapshot(transferId: String?): BlobStagingSnapshot? {
        if (transferId.isNullOrBlank()) return null
        return sessions[transferId]?.stateFlow?.value
    }

    fun hasActiveOrReadySession(transferId: String?): Boolean {
        if (transferId.isNullOrBlank()) return false
        val phase = sessions[transferId]?.stateFlow?.value?.phase ?: return false
        return phase == BlobStagingPhase.STAGING || phase == BlobStagingPhase.READY
    }

    suspend fun awaitAndCopyToOutput(
        transferId: String,
        outputOpener: (append: Boolean) -> OutputStream,
        onTotalKnown: (totalBytes: Long) -> Unit,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Long {
        val coroutineCtx = currentCoroutineContext()
        coroutineCtx.ensureActive()
        val session = sessions[transferId]
        if (session == null) {
            MdjBlobDiag.error(8, "STAGE_COPY_MISSING", null, transferId, null, "session_not_found")
            throw BlobTransferException("Temporary blob download expired — click Download on the page again")
        }
        MdjBlobDiag.stage(8, "STAGE_AWAIT_START", session.traceId, transferId, session.tabId, "phase=${session.stateFlow.value.phase}")

        var reportedTotal = false
        while (true) {
            coroutineCtx.ensureActive()
            val snap = session.stateFlow.value
            if (snap.totalBytes >= 0L && !reportedTotal) {
                reportedTotal = true
                onTotalKnown(snap.totalBytes)
            }
            when (snap.phase) {
                BlobStagingPhase.READY -> break
                BlobStagingPhase.FAILED -> {
                    MdjBlobDiag.error(8, "STAGE_AWAIT_FAILED", session.traceId, transferId, session.tabId, "err=${snap.errorMessage}")
                    throw BlobTransferException(
                        snap.errorMessage ?: "Unable to fetch blob download from page"
                    )
                }
                BlobStagingPhase.CANCELED -> {
                    MdjBlobDiag.warn(8, "STAGE_AWAIT_CANCELED", session.traceId, transferId, session.tabId, "")
                    throw CancellationException("Blob download canceled")
                }
                BlobStagingPhase.STAGING -> {
                    if (snap.totalBytes > 0L) {
                        val halfProgress = (snap.receivedBytes / 2L).coerceAtMost(snap.totalBytes)
                        onProgress(halfProgress, snap.totalBytes)
                    } else if (snap.receivedBytes > 0L) {
                        onProgress(snap.receivedBytes, -1L)
                    }
                    val idleElapsed = System.currentTimeMillis() - session.lastActivityAtMillis
                    if (idleElapsed > STAGE_IDLE_TIMEOUT_MS) {
                        failTransfer(
                            transferId,
                            session.tabId,
                            "Blob download timed out while reading data from page"
                        )
                        throw BlobTransferException("Blob download timed out while reading data from page")
                    }
                    withTimeoutOrNull(250L) {
                        session.stateFlow.first { it != snap }
                    }
                }
            }
        }

        coroutineCtx.ensureActive()
        val finalSnapshot = session.stateFlow.value
        val totalBytes = finalSnapshot.totalBytes.coerceAtLeast(0L)
        onTotalKnown(totalBytes)

        val staged = session.stagedFile
        if (!staged.exists() || !staged.isFile) {
            MdjBlobDiag.error(9, "STAGE_COPY_MISSING_FILE", session.traceId, transferId, session.tabId, "")
            throw BlobTransferException("Temporary blob file is missing")
        }

        MdjBlobDiag.stage(9, "STAGE_COPY_START", session.traceId, transferId, session.tabId, "totalBytes=$totalBytes")
        val buffer = ByteArray(IO_BUFFER_SIZE)
        var copied = 0L
        var lastReported = 0L
        val baseProgress = totalBytes / 2L

        try {
            outputOpener(false).use { out ->
                BufferedInputStream(FileInputStream(staged), IO_BUFFER_SIZE).use { input ->
                    while (true) {
                        coroutineCtx.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        copied += read
                        if (copied - lastReported >= 32 * 1024L || copied >= totalBytes) {
                            out.flush()
                            lastReported = copied
                            val mappedProgress = if (totalBytes > 0L) {
                                (baseProgress + (copied / 2L)).coerceAtMost(totalBytes)
                            } else {
                                copied
                            }
                            onProgress(mappedProgress, totalBytes)
                        }
                    }
                }
                out.flush()
            }
        } catch (t: Throwable) {
            MdjBlobDiag.error(9, "STAGE_COPY_ERROR", session.traceId, transferId, session.tabId, "copied=$copied/$totalBytes", t)
            throw t
        }

        if (copied != totalBytes) {
            MdjBlobDiag.error(9, "STAGE_COPY_INCOMPLETE", session.traceId, transferId, session.tabId, "copied=$copied expected=$totalBytes")
            throw BlobTransferException("Incomplete blob write ($copied of $totalBytes bytes)")
        }
        onProgress(totalBytes, totalBytes)
        MdjBlobDiag.stage(9, "STAGE_COPY_DONE", session.traceId, transferId, session.tabId, "copied=$copied")
        releaseTransfer(transferId)
        return copied
    }

    fun resetForTesting() {
        val keys = sessions.keys.toList()
        keys.forEach { cancelTransfer(it) }
        sessions.clear()
        runCatching {
            stageRootDir.listFiles()?.forEach { file ->
                if (file.isFile) file.delete()
            }
        }
    }

    private fun closeAndDeleteLocked(
        session: StagingSession,
        terminalPhase: BlobStagingPhase,
        errorMessage: String?
    ) {
        runCatching { session.outputStream?.close() }
        session.outputStream = null
        runCatching {
            if (session.stagedFile.exists()) {
                session.stagedFile.delete()
            }
        }
        session.stateFlow.value = BlobStagingSnapshot(
            phase = terminalPhase,
            receivedBytes = session.receivedBytes,
            totalBytes = session.declaredTotalBytes,
            errorMessage = errorMessage
        )
    }

    private fun resolveConfinedStageFile(transferId: String): File? {
        val safeId = transferId.replace(Regex("[^a-zA-Z0-9_-]"), "")
        if (safeId.isBlank()) return null
        return runCatching {
            val candidate = File(stageRootDir, "$safeId.stage").canonicalFile
            val rootPrefix = stageRootDir.path.trimEnd(File.separatorChar) + File.separator
            if (!candidate.path.startsWith(rootPrefix)) {
                null
            } else {
                candidate
            }
        }.getOrNull()
    }

    fun pruneExpiredSessions(nowMillis: Long = System.currentTimeMillis()): Int {
        var pruned = 0
        val entries = sessions.entries.toList()
        for ((transferId, session) in entries) {
            val age = nowMillis - session.lastActivityAtMillis
            val phase = session.stateFlow.value.phase
            when (phase) {
                BlobStagingPhase.STAGING -> {
                    if (age > STAGE_IDLE_TIMEOUT_MS * 2L) {
                        var evicted = false
                        synchronized(session.lock) {
                            if (session.stateFlow.value.phase == BlobStagingPhase.STAGING) {
                                closeAndDeleteLocked(
                                    session,
                                    BlobStagingPhase.FAILED,
                                    "Blob download staging timed out"
                                )
                                evicted = true
                            }
                        }
                        if (evicted) {
                            sessions.remove(transferId)
                            MdjBlobDiag.warn(7, "STAGING_PRUNE_IDLE", session.traceId, transferId, session.tabId, "ageMs=$age")
                            pruned++
                        }
                    }
                }
                BlobStagingPhase.READY -> {
                    if (age > STALE_FILE_MAX_AGE_MS) {
                        releaseTransfer(transferId)
                        pruned++
                    }
                }
                BlobStagingPhase.FAILED,
                BlobStagingPhase.CANCELED -> {
                    if (age > TERMINAL_SESSION_RETAIN_MS) {
                        if (sessions.remove(transferId, session)) {
                            runCatching {
                                if (session.stagedFile.exists()) {
                                    session.stagedFile.delete()
                                }
                            }
                            pruned++
                        }
                    }
                }
            }
        }
        sweepStaleStageFiles()
        return pruned
    }

    private fun sweepStaleStageFiles() {
        val cutoff = System.currentTimeMillis() - STALE_FILE_MAX_AGE_MS
        runCatching {
            stageRootDir.listFiles()?.forEach { file ->
                if (file.isFile && file.lastModified() < cutoff) {
                    file.delete()
                }
            }
        }
    }

    companion object {
        private const val STAGE_DIR_NAME = "mdj_blob_stage"
        private const val MAX_CONCURRENT_PER_TAB = 6
        private const val MAX_BLOB_URL_LENGTH = 4096
        private const val MAX_BLOB_BYTES = 512L * 1024L * 1024L
        private const val MAX_CHUNK_DECODED_BYTES = 2 * 1024 * 1024
        private const val MAX_CHUNK_BASE64_LENGTH = 3 * 1024 * 1024
        private const val IO_BUFFER_SIZE = 16 * 1024
        private const val STAGE_IDLE_TIMEOUT_MS = 60_000L
        private const val STALE_FILE_MAX_AGE_MS = 30L * 60L * 1000L
        private const val TERMINAL_SESSION_RETAIN_MS = 120_000L

        @Volatile
        private var INSTANCE: BlobDownloadStagingStore? = null

        fun getInstance(context: Context): BlobDownloadStagingStore {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: BlobDownloadStagingStore(context.applicationContext).also {
                    INSTANCE = it
                }
            }
        }
    }
}
