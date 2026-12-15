package com.mdj.minibrowser.webview

import android.Manifest
import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebSettings
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.download.BlobDownloadStagingStore
import com.mdj.minibrowser.download.BlobTransferException
import com.mdj.minibrowser.download.DownloadHttpException
import com.mdj.minibrowser.download.MdjBlobDiag
import com.mdj.minibrowser.download.NetworkLostException
import com.mdj.minibrowser.ui.DownloadRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicReference

enum class StorageVolumeKind {
    INTERNAL,
    SD_CARD
}

data class StorageVolumeInfo(
    val id: String,
    val kind: StorageVolumeKind,
    val label: String,
    val state: String,
    val isMounted: Boolean,
    val uuid: String?,
    val rootPath: String? = null
)

data class GrantedStorageFolder(
    val uriString: String,
    val kind: StorageVolumeKind,
    val label: String,
    val isAccessible: Boolean
)

data class StoragePermissionsSnapshot(
    val isScopedStorageDevice: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
    val legacyWritePermissionGranted: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val grantedFolders: List<GrantedStorageFolder> = emptyList(),
    val isAndroid11Plus: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
    val hasAllFilesAccess: Boolean = false
) {
    val hasMountedSdCard: Boolean
        get() = volumes.any { it.kind == StorageVolumeKind.SD_CARD && it.isMounted }

    val hasInternalVolume: Boolean
        get() = volumes.any { it.kind == StorageVolumeKind.INTERNAL && it.isMounted }
}

data class DownloadTransferResult(
    val fileName: String,
    val uri: Uri?,
    val mimeType: String,
    val totalBytes: Long
)

data class DownloadResumeOptions(
    val existingStagedUri: Uri? = null,
    val resumeFromBytes: Long = 0L,
    val expectedETagOrLastModified: String? = null,
    val deletePartialOnFailure: Boolean = true,
    val onlineFlow: StateFlow<Boolean>? = null,
    val onTargetPrepared: (stagedUriString: String, resolvedFileName: String, resolvedMimeType: String) -> Unit = { _, _, _ -> },
    val onStreamMetadata: (totalBytes: Long, canResumePartial: Boolean, eTagOrLastModified: String?, resumedAtOffset: Long) -> Unit = { _, _, _, _ -> }
)

private class AppendNotSupportedException(message: String) : IOException(message)

object BrowserDownloadHelper {

    private const val EXTRA_SHOW_ADVANCED = "android.content.extra.SHOW_ADVANCED"
    private const val EXTRA_PROVIDER_SHOW_ADVANCED = "android.provider.extra.SHOW_ADVANCED"
    private const val EXTRA_FANCY = "android.content.extra.FANCY"
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val MAX_REDIRECTS = 5

    private val GENERIC_MIME_TYPES = setOf(
        "",
        "application/octet-stream",
        "application/force-download",
        "binary/octet-stream",
        "*/*"
    )

    fun isSupportedDownloadUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase()
        return BrowserUrlUtils.isAllowedWebUrl(url) ||
            lower.startsWith("data:") ||
            lower.startsWith("blob:")
    }

    fun buildManualDownloadRequest(
        rawUrl: String,
        customFileName: String = "",
        userAgent: String = "",
        refererUrl: String = ""
    ): DownloadRequest? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val normalizedUrl = when {
            isSupportedDownloadUrl(trimmed) -> trimmed
            BrowserUrlUtils.isSchemelessWebInput(trimmed) -> "https://$trimmed"
            else -> return null
        }
        val safeReferer = refererUrl.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }.orEmpty()
        val resolvedName = resolveDownloadFileName(
            url = normalizedUrl,
            contentDisposition = null,
            mimeType = null,
            explicitFileName = customFileName.trim().takeIf { it.isNotEmpty() }
        )
        val effectiveMime = resolveEffectiveMimeType(resolvedName, null)
        return DownloadRequest(
            url = normalizedUrl,
            userAgent = userAgent,
            contentDisposition = "",
            mimeType = effectiveMime,
            fileName = resolvedName,
            refererUrl = safeReferer
        )
    }

    private inline fun <T> runCancellableCatching(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    fun sanitizeFileName(rawName: String): String {
        val cleaned = rawName
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .replace(Regex("[/\\\\?%*:|\"<>]"), "_")
            .trim()
            .trim('.')
            .ifBlank { "download" }
        if (cleaned.length <= 180) return cleaned
        val dot = cleaned.lastIndexOf('.')
        return if (dot > 0 && cleaned.length - dot <= 16) {
            val ext = cleaned.substring(dot)
            cleaned.substring(0, (180 - ext.length).coerceAtLeast(1)) + ext
        } else {
            cleaned.take(180)
        }
    }

    fun parseContentDispositionFileName(header: String?): String? {
        if (header.isNullOrBlank()) return null

        // RFC 5987: filename*=UTF-8''encoded%20name.pdf
        val rfc5987Match = Regex(
            """filename\*\s*=\s*([^';\s]+)'[^']*'(?:"([^"]+)"|([^;\r\n]+))""",
            RegexOption.IGNORE_CASE
        ).find(header)
        if (rfc5987Match != null) {
            val charsetName = rfc5987Match.groupValues[1].ifBlank { "UTF-8" }
            val rawEncoded = (rfc5987Match.groupValues[2].ifBlank { rfc5987Match.groupValues[3] }).trim()
            if (rawEncoded.isNotBlank()) {
                val decoded = runCatching {
                    URLDecoder.decode(rawEncoded, charsetName)
                }.getOrElse {
                    runCatching {
                        URLDecoder.decode(rawEncoded, StandardCharsets.UTF_8.name())
                    }.getOrDefault(rawEncoded)
                }
                val clean = sanitizeFileName(decoded)
                if (clean.isNotBlank() && clean != "download") return clean
            }
        }

        // Standard: filename="example.pdf" or filename=example.pdf
        val quotedMatch = Regex(
            """filename\s*=\s*"([^"]+)"""",
            RegexOption.IGNORE_CASE
        ).find(header)
        if (quotedMatch != null) {
            val clean = sanitizeFileName(quotedMatch.groupValues[1])
            if (clean.isNotBlank() && clean != "download") return clean
        }

        val unquotedMatch = Regex(
            """filename\s*=\s*([^;\r\n]+)""",
            RegexOption.IGNORE_CASE
        ).find(header)
        if (unquotedMatch != null) {
            val clean = sanitizeFileName(unquotedMatch.groupValues[1].trim('"', '\''))
            if (clean.isNotBlank() && clean != "download") return clean
        }

        return null
    }

    private val EXTENSION_TO_MIME_FALLBACK = mapOf(
        "zip" to "application/zip",
        "json" to "application/json",
        "pdf" to "application/pdf",
        "csv" to "text/csv",
        "md" to "text/markdown",
        "txt" to "text/plain",
        "html" to "text/html",
        "htm" to "text/html",
        "xml" to "application/xml",
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "svg" to "image/svg+xml"
    )

    private val MIME_TO_EXTENSION_FALLBACK = mapOf(
        "application/zip" to "zip",
        "application/x-zip-compressed" to "zip",
        "application/json" to "json",
        "text/json" to "json",
        "application/pdf" to "pdf",
        "text/plain" to "txt",
        "text/csv" to "csv",
        "text/markdown" to "md",
        "text/html" to "html",
        "application/xml" to "xml",
        "text/xml" to "xml",
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/webp" to "webp",
        "image/svg+xml" to "svg"
    )

    private fun resolveExtensionForMimeType(mimeType: String?): String? {
        val clean = mimeType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        if (clean.isBlank() || clean in GENERIC_MIME_TYPES) return null
        return MIME_TO_EXTENSION_FALLBACK[clean]
            ?: MimeTypeMap.getSingleton().getExtensionFromMimeType(clean)?.takeIf { it.isNotBlank() }
    }

    fun resolveEffectiveMimeType(fileName: String, declaredMime: String?): String {
        val cleanedDeclared = declaredMime
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase()
            .orEmpty()
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val extMime = if (ext.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                ?: EXTENSION_TO_MIME_FALLBACK[ext]
        } else {
            null
        }
        return when {
            cleanedDeclared in GENERIC_MIME_TYPES && !extMime.isNullOrBlank() -> extMime
            cleanedDeclared.isNotBlank() && cleanedDeclared != "*/*" -> cleanedDeclared
            !extMime.isNullOrBlank() -> extMime
            else -> "application/octet-stream"
        }
    }

    fun resolveDownloadFileName(
        url: String,
        contentDisposition: String?,
        mimeType: String?,
        explicitFileName: String? = null
    ): String {
        val headerName = parseContentDispositionFileName(contentDisposition)
        val explicitClean = explicitFileName?.trim()?.takeIf { it.isNotBlank() }
        if (explicitClean != null && !isGenericPlaceholderName(explicitClean)) {
            return sanitizeFileName(explicitClean)
        }
        if (!headerName.isNullOrBlank()) {
            return sanitizeFileName(headerName)
        }
        val lowerUrl = url.trim().lowercase()
        if (lowerUrl.startsWith("data:")) {
            val dataMime = extractDataUriMimeType(url)
            val ext = resolveExtensionForMimeType(dataMime ?: mimeType)
            return if (!ext.isNullOrBlank()) "download.$ext" else "download.bin"
        }
        if (lowerUrl.startsWith("blob:")) {
            val ext = resolveExtensionForMimeType(mimeType)
            return if (!ext.isNullOrBlank()) "download.$ext" else "download.bin"
        }
        val guessed = runCatching {
            URLUtil.guessFileName(url, contentDisposition, mimeType)
        }.getOrDefault("download")
        return sanitizeFileName(guessed)
    }

    fun normalizeWebAcceptTypes(acceptTypes: Array<String>): Array<String> {
        val mimeMap = MimeTypeMap.getSingleton()
        val resolved = LinkedHashSet<String>()
        for (rawEntry in acceptTypes) {
            for (token in rawEntry.split(',')) {
                val cleaned = token.trim().lowercase()
                if (cleaned.isBlank()) continue
                if (cleaned == "*/*") {
                    return arrayOf("*/*")
                }
                if (cleaned.contains('/')) {
                    resolved.add(cleaned)
                } else {
                    val ext = cleaned.removePrefix(".")
                    if (ext.isNotBlank()) {
                        val mapped = mimeMap.getMimeTypeFromExtension(ext)
                        if (!mapped.isNullOrBlank()) {
                            resolved.add(mapped)
                        } else {
                            return arrayOf("*/*")
                        }
                    }
                }
            }
        }
        return if (resolved.isEmpty()) arrayOf("*/*") else resolved.toTypedArray()
    }

    private fun isGenericPlaceholderName(name: String): Boolean {
        val lower = name.lowercase()
        return lower == "download" ||
            lower == "downloadfile" ||
            lower == "downloadfile.bin" ||
            lower == "download.bin"
    }

    private fun extractDataUriMimeType(dataUrl: String): String? {
        val header = dataUrl.substringAfter("data:", "").substringBefore(',', "")
        val mime = header.substringBefore(';').trim().lowercase()
        return mime.takeIf { it.contains('/') }
    }

    fun hasLegacyWriteStoragePermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasLegacyReadStoragePermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun hasAllFilesAccessPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
        } else {
            hasLegacyWriteStoragePermission(context)
        }
    }

    fun isAppScopedDirectory(context: Context, directory: File): Boolean {
        val targetPath = runCatching { directory.canonicalPath }.getOrDefault(directory.absolutePath)
        val appRoots = buildList {
            context.filesDir?.let { add(it) }
            context.cacheDir?.let { add(it) }
            runCatching { context.getExternalFilesDirs(null) }.getOrNull()?.filterNotNull()?.forEach { add(it) }
        }
        return appRoots.any { root ->
            val rootPath = runCatching { root.canonicalPath }.getOrDefault(root.absolutePath)
            targetPath == rootPath || targetPath.startsWith("$rootPath/")
        }
    }

    @Suppress("DEPRECATION")
    fun isPublicDownloadsDirectory(directory: File): Boolean {
        val targetPath = directory.absolutePath.trimEnd('/')
        val publicDownloads = runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)?.absolutePath?.trimEnd('/')
        }.getOrNull() ?: return false
        return targetPath == publicDownloads
    }

    fun canWriteToDirectory(context: Context, directory: File): Boolean {
        if (!isAppScopedDirectory(context, directory)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !hasAllFilesAccessPermission(context)) {
                return false
            }
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q && !hasLegacyWriteStoragePermission(context)) {
                return false
            }
        }
        if (!directory.exists()) {
            val parent = directory.parentFile ?: return false
            if (!parent.exists() || !parent.canWrite()) return false
        }
        if (directory.exists() && (!directory.isDirectory || !directory.canWrite())) {
            return false
        }
        return runCatching {
            if (!directory.exists() && !directory.mkdirs()) return false
            val probe = File(directory, ".mdj_write_probe_${System.nanoTime()}")
            if (probe.createNewFile()) {
                probe.delete()
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    fun createAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }
    }

    fun createAllFilesAccessFallbackIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        } else {
            Intent(Settings.ACTION_SETTINGS)
        }
    }

    private fun resolveVolumeRootPath(context: Context, volume: StorageVolume): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val dir = runCatching { volume.directory?.absolutePath }.getOrNull()
            if (!dir.isNullOrBlank()) return dir
        }

        if (volume.isPrimary) {
            @Suppress("DEPRECATION")
            val primary = runCatching { Environment.getExternalStorageDirectory()?.absolutePath }.getOrNull()
            if (!primary.isNullOrBlank()) return primary
        }

        val uuid = runCatching { volume.uuid }.getOrNull()
        if (!uuid.isNullOrBlank()) {
            val appDirs = runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty()
            for (appDir in appDirs) {
                val path = appDir?.absolutePath ?: continue
                if (path.contains("/$uuid/") || path.contains("/$uuid")) {
                    val root = path.substringBefore("/Android/", "").ifBlank { "/storage/$uuid" }
                    if (File(root).exists()) return root
                }
            }
            val candidate = File("/storage/$uuid")
            if (candidate.exists()) return candidate.absolutePath
        }

        val reflected = runCatching {
            val method = volume.javaClass.getMethod("getPath")
            method.invoke(volume) as? String
        }.getOrNull()
        if (!reflected.isNullOrBlank()) return reflected

        return null
    }

    fun inspectStorageVolumes(context: Context): List<StorageVolumeInfo> {
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        val rawVolumes = runCatching { storageManager?.storageVolumes }.getOrNull().orEmpty()
        @Suppress("DEPRECATION")
        val defaultInternalPath = runCatching {
            Environment.getExternalStorageDirectory()?.absolutePath
        }.getOrNull()

        if (rawVolumes.isEmpty()) {
            val state = runCatching { Environment.getExternalStorageState() }
                .getOrDefault(Environment.MEDIA_UNKNOWN)
            return listOf(
                StorageVolumeInfo(
                    id = "primary",
                    kind = StorageVolumeKind.INTERNAL,
                    label = "Internal Shared Storage",
                    state = state,
                    isMounted = state == Environment.MEDIA_MOUNTED,
                    uuid = null,
                    rootPath = defaultInternalPath
                )
            )
        }

        val volumes = rawVolumes.mapIndexed { index, volume ->
            val kind = if (volume.isRemovable && !volume.isPrimary) {
                StorageVolumeKind.SD_CARD
            } else {
                StorageVolumeKind.INTERNAL
            }
            val desc = runCatching { volume.getDescription(context) }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: if (kind == StorageVolumeKind.SD_CARD) {
                    "SD Card"
                } else {
                    "Internal Shared Storage"
                }
            val volumeState = runCatching { volume.state }.getOrDefault(Environment.MEDIA_UNKNOWN)
            val uuid = runCatching { volume.uuid }.getOrNull()
            val rootPath = resolveVolumeRootPath(context, volume)
                ?: if (kind == StorageVolumeKind.INTERNAL) defaultInternalPath else null
            StorageVolumeInfo(
                id = uuid ?: if (volume.isPrimary) "primary" else "volume_$index",
                kind = kind,
                label = desc,
                state = volumeState,
                isMounted = volumeState == Environment.MEDIA_MOUNTED,
                uuid = uuid,
                rootPath = rootPath
            )
        }.toMutableList()

        // Also inspect app external dirs to ensure any mounted SD card not listed by StorageManager is surfaced
        val knownPaths = volumes.mapNotNull { it.rootPath }.toMutableSet()
        runCatching { context.getExternalFilesDirs(null) }.getOrNull().orEmpty()
            .filterNotNull()
            .forEachIndexed { idx, appDir ->
                val abs = appDir.absolutePath
                val rootCandidate = abs.substringBefore("/Android/", "")
                if (rootCandidate.isNotBlank() && rootCandidate !in knownPaths && File(rootCandidate).exists()) {
                    val isInternal = defaultInternalPath != null && rootCandidate == defaultInternalPath
                    val kind = if (isInternal) StorageVolumeKind.INTERNAL else StorageVolumeKind.SD_CARD
                    val segment = File(rootCandidate).name.ifBlank { "volume_$idx" }
                    knownPaths.add(rootCandidate)
                    volumes.add(
                        StorageVolumeInfo(
                            id = segment,
                            kind = kind,
                            label = if (isInternal) "Internal Shared Storage" else "SD Card ($segment)",
                            state = Environment.MEDIA_MOUNTED,
                            isMounted = true,
                            uuid = if (isInternal) null else segment,
                            rootPath = rootCandidate
                        )
                    )
                }
            }

        return volumes
    }

    fun isDirectFolderUri(uri: Uri): Boolean {
        return uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()
    }

    fun buildDirectFolderUriString(directory: File): String {
        return Uri.fromFile(directory).toString()
    }

    fun listSubdirectories(path: String): List<File> {
        val dir = File(path)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return runCatching {
            dir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                .orEmpty()
        }.getOrDefault(emptyList())
    }

    fun createSubdirectory(parentPath: String, folderName: String): Result<File> {
        return runCatching {
            val cleanName = sanitizeFileName(folderName)
            require(cleanName.isNotBlank()) { "Enter a valid folder name" }
            val parent = File(parentPath)
            if (!parent.exists() || !parent.isDirectory) {
                throw IOException("Parent folder does not exist")
            }
            val target = File(parent, cleanName)
            if (!target.exists() && !target.mkdirs()) {
                throw IOException("Storage permission needed to create folder here")
            }
            target
        }
    }

    fun hasMatchingSafTreeGrant(context: Context, directoryPath: String): Boolean {
        val cleanTarget = directoryPath.trimEnd('/')
        val volumes = inspectStorageVolumes(context)
        val matchedVol = volumes.firstOrNull { vol ->
            val root = vol.rootPath?.trimEnd('/') ?: return@firstOrNull false
            cleanTarget == root || cleanTarget.startsWith("$root/")
        } ?: return false
        val volPrefix = if (matchedVol.kind == StorageVolumeKind.INTERNAL) "primary" else matchedVol.uuid
        if (volPrefix.isNullOrBlank()) return false
        val rootPath = matchedVol.rootPath?.trimEnd('/') ?: return false
        val targetRelative = cleanTarget.removePrefix(rootPath).trim('/')
        return getPersistedFolderPermissions(context)
            .filter { it.isAccessible }
            .any { grant ->
                val treeUri = Uri.parse(grant.uriString)
                val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
                val grantPrefix = docId.substringBefore(':', "")
                val grantRel = docId.substringAfter(':', "").trim('/')
                grantPrefix.equals(volPrefix, ignoreCase = true) &&
                    (grantRel.isEmpty() || targetRelative == grantRel || targetRelative.startsWith("$grantRel/"))
            }
    }

    suspend fun downloadToMatchingSafDirectory(
        context: Context,
        request: DownloadRequest,
        directoryPath: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        resumeOptions: DownloadResumeOptions = DownloadResumeOptions()
    ): Result<DownloadTransferResult>? = withContext(Dispatchers.IO) {
        val cleanTarget = directoryPath.trimEnd('/')
        val volumes = inspectStorageVolumes(context)
        val matchedVol = volumes.firstOrNull { vol ->
            val root = vol.rootPath?.trimEnd('/') ?: return@firstOrNull false
            cleanTarget == root || cleanTarget.startsWith("$root/")
        } ?: return@withContext null

        val volPrefix = if (matchedVol.kind == StorageVolumeKind.INTERNAL) "primary" else matchedVol.uuid
        if (volPrefix.isNullOrBlank()) return@withContext null
        val rootPath = matchedVol.rootPath?.trimEnd('/') ?: return@withContext null
        val targetRelative = cleanTarget.removePrefix(rootPath).trim('/')

        val matchingGrant = getPersistedFolderPermissions(context)
            .filter { it.isAccessible }
            .firstOrNull { grant ->
                val treeUri = Uri.parse(grant.uriString)
                val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
                val grantPrefix = docId.substringBefore(':', "")
                val grantRel = docId.substringAfter(':', "").trim('/')
                grantPrefix.equals(volPrefix, ignoreCase = true) &&
                    (grantRel.isEmpty() || targetRelative == grantRel || targetRelative.startsWith("$grantRel/"))
            } ?: return@withContext null

        runCancellableCatching {
            val safeFileName = resolveDownloadFileName(
                url = request.url,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
                explicitFileName = request.fileName
            )
            val effectiveMime = resolveEffectiveMimeType(safeFileName, request.mimeType)
            val createdUri = resumeOptions.existingStagedUri ?: run {
                val treeUri = Uri.parse(matchingGrant.uriString)
                val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val grantRel = treeDocId.substringAfter(':', "").trim('/')
                val remainingSubpath = if (grantRel.isEmpty()) {
                    targetRelative
                } else {
                    targetRelative.removePrefix(grantRel).trim('/')
                }

                var currentParentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
                if (remainingSubpath.isNotBlank()) {
                    for (segment in remainingSubpath.split('/').filter { it.isNotBlank() }) {
                        currentParentUri = findOrCreateSafSubdir(context, treeUri, currentParentUri, segment)
                            ?: throw IOException("Could not open folder $segment on storage device")
                    }
                }

                createSafDocumentWithFallback(
                    context = context,
                    parentUri = currentParentUri,
                    effectiveMime = effectiveMime,
                    fileName = safeFileName
                ).also { newUri ->
                    resumeOptions.onTargetPrepared(newUri.toString(), safeFileName, effectiveMime)
                }
            }
            try {
                val transfer = downloadToSafUri(
                    context = context,
                    request = request.copy(fileName = safeFileName, mimeType = effectiveMime),
                    destinationUri = createdUri,
                    onProgress = onProgress,
                    resumeOptions = resumeOptions.copy(existingStagedUri = createdUri)
                ).getOrThrow()
                transfer.copy(uri = createdUri)
            } catch (t: Throwable) {
                if (resumeOptions.deletePartialOnFailure) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdUri) }
                }
                throw t
            }
        }
    }

    private fun findOrCreateSafSubdir(
        context: Context,
        treeUri: Uri,
        parentDocUri: Uri,
        folderName: String
    ): Uri? {
        val parentDocId = runCatching { DocumentsContract.getDocumentId(parentDocUri) }.getOrNull() ?: return null
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        runCatching {
            context.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                while (cursor.moveToNext()) {
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    if (name == folderName && mime == DocumentsContract.Document.MIME_TYPE_DIR && idIdx >= 0) {
                        val docId = cursor.getString(idIdx)
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    }
                }
            }
        }
        return runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                folderName
            )
        }.getOrNull()
    }

    private fun createSafDocumentWithFallback(
        context: Context,
        parentUri: Uri,
        effectiveMime: String,
        fileName: String
    ): Uri {
        return runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                effectiveMime,
                fileName
            )
        }.getOrNull() ?: runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                "application/octet-stream",
                fileName
            )
        }.getOrNull() ?: throw IOException("Could not create file in selected folder")
    }

    fun classifyTreeUriKind(treeUri: Uri): StorageVolumeKind {
        if (isDirectFolderUri(treeUri)) {
            val path = treeUri.path.orEmpty()
            @Suppress("DEPRECATION")
            val primaryPath = runCatching {
                Environment.getExternalStorageDirectory()?.absolutePath
            }.getOrNull().orEmpty()
            val isInternal = (primaryPath.isNotBlank() && path.startsWith(primaryPath)) ||
                path.startsWith("/storage/emulated/") ||
                path.startsWith("/sdcard")
            return if (isInternal) StorageVolumeKind.INTERNAL else StorageVolumeKind.SD_CARD
        }

        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: treeUri.toString()
        val volumePrefix = docId.substringBefore(':', docId).lowercase()
        return when {
            volumePrefix == "primary" || volumePrefix == "home" || volumePrefix.isBlank() ->
                StorageVolumeKind.INTERNAL
            else -> StorageVolumeKind.SD_CARD
        }
    }

    fun extractTreeFolderLabel(treeUri: Uri): String {
        if (isDirectFolderUri(treeUri)) {
            val path = treeUri.path.orEmpty().trimEnd('/')
            val kind = classifyTreeUriKind(treeUri)
            @Suppress("DEPRECATION")
            val primaryPath = runCatching {
                Environment.getExternalStorageDirectory()?.absolutePath?.trimEnd('/')
            }.getOrNull().orEmpty()
            return when (kind) {
                StorageVolumeKind.INTERNAL -> {
                    val rel = if (primaryPath.isNotBlank() && path.startsWith(primaryPath)) {
                        path.removePrefix(primaryPath).trim('/')
                    } else {
                        path.substringAfter("/storage/emulated/0", path).trim('/')
                    }
                    if (rel.isBlank()) "Internal Storage" else "Internal • $rel"
                }
                StorageVolumeKind.SD_CARD -> {
                    val afterStorage = path.substringAfter("/storage/", "")
                    val rel = afterStorage.substringAfter('/', "").trim('/')
                    if (rel.isBlank()) "SD Card Root" else "SD Card • $rel"
                }
            }
        }

        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (docId.isNullOrBlank()) return "Custom Folder"
        val kind = classifyTreeUriKind(treeUri)
        val cleanSubpath = docId.substringAfter(':', "").trim('/')
        return when (kind) {
            StorageVolumeKind.INTERNAL -> {
                if (cleanSubpath.isBlank()) "Internal Storage" else "Internal • $cleanSubpath"
            }
            StorageVolumeKind.SD_CARD -> {
                if (cleanSubpath.isBlank()) "SD Card Root" else "SD Card • $cleanSubpath"
            }
        }
    }

    fun hasPersistedWriteGrant(context: Context, treeUri: Uri): Boolean {
        if (isDirectFolderUri(treeUri)) {
            val dir = File(treeUri.path ?: return false)
            return dir.exists() && dir.isDirectory &&
                (hasAllFilesAccessPermission(context) || dir.canWrite())
        }
        return runCatching {
            context.contentResolver.persistedUriPermissions.any { perm ->
                perm.uri == treeUri && perm.isWritePermission
            }
        }.getOrDefault(false)
    }

    fun isTreeUriAccessible(context: Context, treeUri: Uri): Boolean {
        if (isDirectFolderUri(treeUri)) {
            val dir = File(treeUri.path ?: return false)
            return dir.exists() && dir.isDirectory &&
                (hasAllFilesAccessPermission(context) || dir.canWrite())
        }

        if (!hasPersistedWriteGrant(context, treeUri)) return false

        val kind = classifyTreeUriKind(treeUri)
        if (kind == StorageVolumeKind.SD_CARD) {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull().orEmpty()
            val prefix = docId.substringBefore(':', "")
            if (prefix.isNotBlank()) {
                val matchingSd = inspectStorageVolumes(context).firstOrNull {
                    it.kind == StorageVolumeKind.SD_CARD &&
                        !it.uuid.isNullOrBlank() &&
                        it.uuid.equals(prefix, ignoreCase = true)
                }
                if (matchingSd != null && !matchingSd.isMounted) {
                    return false
                }
            }
        }

        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            val cursor = context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )
            if (cursor != null) {
                cursor.use { it.moveToFirst() }
            } else {
                true
            }
        }.getOrDefault(true)
    }

    fun getPersistedFolderPermissions(context: Context): List<GrantedStorageFolder> {
        val perms = runCatching { context.contentResolver.persistedUriPermissions }
            .getOrDefault(emptyList())
        return perms
            .filter { it.isWritePermission }
            .map { perm ->
                val uri = perm.uri
                GrantedStorageFolder(
                    uriString = uri.toString(),
                    kind = classifyTreeUriKind(uri),
                    label = extractTreeFolderLabel(uri),
                    isAccessible = isTreeUriAccessible(context, uri)
                )
            }
    }

    fun buildStorageSnapshot(context: Context): StoragePermissionsSnapshot {
        return StoragePermissionsSnapshot(
            isScopedStorageDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
            legacyWritePermissionGranted = hasLegacyWriteStoragePermission(context),
            volumes = inspectStorageVolumes(context),
            grantedFolders = getPersistedFolderPermissions(context),
            isAndroid11Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
            hasAllFilesAccess = hasAllFilesAccessPermission(context)
        )
    }

    fun revokePersistedFolderPermission(context: Context, uriString: String): Boolean {
        val uri = Uri.parse(uriString)
        if (isDirectFolderUri(uri)) return true
        return runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.releasePersistableUriPermission(uri, flags)
            true
        }.getOrDefault(false)
    }

    fun createVolumeFolderPickerIntent(
        context: Context,
        targetKind: StorageVolumeKind?
    ): Intent {
        val grantFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

        if (targetKind == StorageVolumeKind.SD_CARD && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            val sdVolume = runCatching { storageManager?.storageVolumes }.getOrNull()
                ?.firstOrNull { vol ->
                    val isMounted = runCatching { vol.state == Environment.MEDIA_MOUNTED }.getOrDefault(false)
                    isMounted && vol.isRemovable && !vol.isPrimary
                }
            if (sdVolume != null) {
                val volumeIntent = runCatching { sdVolume.createOpenDocumentTreeIntent() }.getOrNull()
                if (volumeIntent != null) {
                    volumeIntent.putExtra(EXTRA_SHOW_ADVANCED, true)
                    volumeIntent.putExtra(EXTRA_PROVIDER_SHOW_ADVANCED, true)
                    volumeIntent.putExtra(EXTRA_FANCY, true)
                    volumeIntent.addFlags(grantFlags)
                    return volumeIntent
                }
            }
        }

        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            putExtra(EXTRA_SHOW_ADVANCED, true)
            putExtra(EXTRA_PROVIDER_SHOW_ADVANCED, true)
            putExtra(EXTRA_FANCY, true)
            addFlags(grantFlags)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && targetKind == StorageVolumeKind.INTERNAL) {
                val initialUri = DocumentsContract.buildDocumentUri(
                    EXTERNAL_STORAGE_AUTHORITY,
                    "primary:Documents"
                )
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && targetKind == StorageVolumeKind.SD_CARD) {
                val sdUuid = inspectStorageVolumes(context)
                    .firstOrNull { it.kind == StorageVolumeKind.SD_CARD && it.isMounted && !it.uuid.isNullOrBlank() }
                    ?.uuid
                if (!sdUuid.isNullOrBlank()) {
                    val initialUri = DocumentsContract.buildDocumentUri(
                        EXTERNAL_STORAGE_AUTHORITY,
                        "$sdUuid:"
                    )
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                }
            }
        }
    }

    fun createSaveAsDocumentIntent(request: DownloadRequest): Intent {
        val safeFileName = sanitizeFileName(request.fileName)
        val effectiveMime = resolveEffectiveMimeType(safeFileName, request.mimeType)
        return Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = effectiveMime
            putExtra(Intent.EXTRA_TITLE, safeFileName)
            putExtra(EXTRA_SHOW_ADVANCED, true)
            putExtra(EXTRA_PROVIDER_SHOW_ADVANCED, true)
            putExtra(EXTRA_FANCY, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
    }

    fun enqueueDownload(context: Context, request: DownloadRequest): Result<String> {
        return runCatching {
            require(BrowserUrlUtils.isAllowedWebUrl(request.url)) {
                "Only HTTP/HTTPS downloads are supported by DownloadManager"
            }
            val safeFileName = sanitizeFileName(request.fileName)
            val effectiveMime = resolveEffectiveMimeType(safeFileName, request.mimeType)

            val dmRequest = DownloadManager.Request(Uri.parse(request.url)).apply {
                setTitle(safeFileName)
                setDescription("Downloading via MDJ Mini Browser")
                setMimeType(effectiveMime)
                val cookies = runCatching { CookieManager.getInstance().getCookie(request.url) }.getOrNull()
                if (!cookies.isNullOrBlank()) {
                    addRequestHeader("Cookie", cookies)
                }
                if (BrowserUrlUtils.isAllowedWebUrl(request.refererUrl)) {
                    addRequestHeader("Referer", request.refererUrl)
                }
                val ua = resolveUserAgent(context, request.userAgent)
                addRequestHeader("User-Agent", ua)
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                )
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    safeFileName
                )
            }

            val downloadManager =
                context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            downloadManager.enqueue(dmRequest)
            safeFileName
        }
    }

    fun measureStagedBytes(context: Context, stagedUriString: String?): Long {
        if (stagedUriString.isNullOrBlank()) return 0L
        return runCatching {
            val uri = Uri.parse(stagedUriString)
            if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
                val file = File(uri.path!!)
                if (file.exists() && file.isFile) file.length() else 0L
            } else {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    pfd.statSize.coerceAtLeast(0L)
                } ?: 0L
            }
        }.getOrDefault(0L)
    }

    fun cleanupStagedTarget(context: Context, stagedUriString: String?) {
        if (stagedUriString.isNullOrBlank()) return
        runCatching {
            val uri = Uri.parse(stagedUriString)
            if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
                val file = File(uri.path!!)
                if (file.exists()) {
                    file.delete()
                }
            } else {
                val deleted = runCatching {
                    context.contentResolver.delete(uri, null, null) > 0
                }.getOrDefault(false)
                if (!deleted) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    suspend fun downloadToMediaStoreDownloads(
        context: Context,
        request: DownloadRequest,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        resumeOptions: DownloadResumeOptions = DownloadResumeOptions()
    ): Result<DownloadTransferResult> = withContext(Dispatchers.IO) {
        runCancellableCatching {
            require(isSupportedDownloadUrl(request.url)) {
                "Unsupported download URL scheme"
            }
            val safeFileName = resolveDownloadFileName(
                url = request.url,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
                explicitFileName = request.fileName
            )
            val effectiveMime = resolveEffectiveMimeType(safeFileName, request.mimeType)
            val resolver = context.contentResolver
            val itemUri = resumeOptions.existingStagedUri ?: run {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeFileName)
                    put(MediaStore.Downloads.MIME_TYPE, effectiveMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val created = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Could not create file in Downloads")
                resumeOptions.onTargetPrepared(created.toString(), safeFileName, effectiveMime)
                created
            }
            try {
                val transfer = downloadToSafUri(
                    context = context,
                    request = request.copy(fileName = safeFileName, mimeType = effectiveMime),
                    destinationUri = itemUri,
                    onProgress = onProgress,
                    resumeOptions = resumeOptions.copy(existingStagedUri = itemUri)
                ).getOrThrow()
                val doneValues = ContentValues().apply {
                    if (transfer.fileName.isNotBlank() && transfer.fileName != safeFileName) {
                        put(MediaStore.Downloads.DISPLAY_NAME, transfer.fileName)
                        put(MediaStore.Downloads.MIME_TYPE, transfer.mimeType)
                    }
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
                if (!request.blobTransferId.isNullOrBlank()) {
                    MdjBlobDiag.stage(9, "MEDIASTORE_DONE", request.diagTraceId, request.blobTransferId, null, "file=${transfer.fileName} bytes=${transfer.totalBytes}")
                }
                transfer.copy(uri = itemUri)
            } catch (t: Throwable) {
                if (!request.blobTransferId.isNullOrBlank() || request.url.startsWith("blob:", ignoreCase = true)) {
                    MdjBlobDiag.error(9, "MEDIASTORE_FAIL", request.diagTraceId, request.blobTransferId, null, "file=$safeFileName", t)
                }
                if (resumeOptions.deletePartialOnFailure) {
                    runCatching { resolver.delete(itemUri, null, null) }
                }
                throw t
            }
        }
    }

    suspend fun downloadToLegacyPublicDownloads(
        context: Context,
        request: DownloadRequest,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        resumeOptions: DownloadResumeOptions = DownloadResumeOptions()
    ): Result<DownloadTransferResult> = withContext(Dispatchers.IO) {
        runCancellableCatching {
            if (!hasLegacyWriteStoragePermission(context)) {
                throw SecurityException("Storage permission is required on this Android version")
            }
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            downloadToDirectDirectory(
                context = context,
                request = request,
                directory = downloadsDir,
                onProgress = onProgress,
                resumeOptions = resumeOptions
            ).getOrThrow()
        }
    }

    suspend fun downloadToDirectDirectory(
        context: Context,
        request: DownloadRequest,
        directory: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        resumeOptions: DownloadResumeOptions = DownloadResumeOptions()
    ): Result<DownloadTransferResult> = withContext(Dispatchers.IO) {
        runCancellableCatching {
            require(isSupportedDownloadUrl(request.url)) {
                "Unsupported download URL scheme"
            }
            if (!directory.exists() && !directory.mkdirs()) {
                throw IOException("Unable to access folder: ${directory.absolutePath}. Grant storage permission first.")
            }
            val safeFileName = resolveDownloadFileName(
                url = request.url,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
                explicitFileName = request.fileName
            )
            val effectiveMime = resolveEffectiveMimeType(safeFileName, request.mimeType)
            val reusedExistingFile = resumeOptions.existingStagedUri
                ?.takeIf { it.scheme.equals("file", ignoreCase = true) && !it.path.isNullOrBlank() }
                ?.let { File(it.path!!) }
            var targetFile = reusedExistingFile ?: uniqueDestinationFile(directory, safeFileName).also {
                resumeOptions.onTargetPrepared(Uri.fromFile(it).toString(), it.name, effectiveMime)
            }
            val actualOnDisk = if (targetFile.exists() && targetFile.isFile) targetFile.length() else 0L
            val resumeOffset = if (reusedExistingFile != null) {
                if (resumeOptions.resumeFromBytes > 0L) {
                    minOf(actualOnDisk, resumeOptions.resumeFromBytes)
                } else {
                    actualOnDisk
                }
            } else {
                0L
            }
            var finalMime = effectiveMime
            try {
                val streamResult = streamDownloadPayload(
                    context = context,
                    request = request.copy(fileName = safeFileName, mimeType = effectiveMime),
                    resumeOffset = resumeOffset,
                    expectedETag = resumeOptions.expectedETagOrLastModified,
                    onlineFlow = resumeOptions.onlineFlow,
                    outputOpener = { append ->
                        targetFile.parentFile?.mkdirs()
                        FileOutputStream(targetFile, append)
                    },
                    onStreamMetadata = resumeOptions.onStreamMetadata,
                    onProgress = onProgress
                )
                val bytesWritten = streamResult.bytesWritten
                if (streamResult.serverMime.isNotBlank()) {
                    finalMime = resolveEffectiveMimeType(
                        streamResult.serverFileName ?: safeFileName,
                        streamResult.serverMime
                    )
                }
                val serverName = streamResult.serverFileName
                if (reusedExistingFile == null &&
                    !serverName.isNullOrBlank() &&
                    isGenericPlaceholderName(safeFileName)
                ) {
                    val renamedTarget = uniqueDestinationFile(directory, sanitizeFileName(serverName))
                    if (targetFile.renameTo(renamedTarget)) {
                        targetFile = renamedTarget
                    }
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(targetFile.absolutePath),
                    arrayOf(finalMime),
                    null
                )
                DownloadTransferResult(
                    fileName = targetFile.name,
                    uri = Uri.fromFile(targetFile),
                    mimeType = finalMime,
                    totalBytes = bytesWritten
                )
            } catch (sec: SecurityException) {
                if (resumeOptions.deletePartialOnFailure) {
                    runCatching { if (targetFile.exists()) targetFile.delete() }
                }
                throw SecurityException(
                    "Storage access denied for ${directory.name}. Grant storage permission to save here.",
                    sec
                )
            } catch (t: Throwable) {
                if (resumeOptions.deletePartialOnFailure) {
                    runCatching { if (targetFile.exists()) targetFile.delete() }
                }
                throw t
            }
        }
    }

    private fun openDestinationOutputStream(
        context: Context,
        destinationUri: Uri,
        append: Boolean = false
    ): OutputStream {
        val resolver = context.contentResolver
        var lastError: Throwable? = null
        if (append) {
            for (mode in listOf("wa", "rw")) {
                try {
                    if (mode == "wa") {
                        val stream = resolver.openOutputStream(destinationUri, mode)
                        if (stream != null) return stream
                    } else {
                        val pfd = resolver.openFileDescriptor(destinationUri, "wa")
                        if (pfd != null) return ParcelFileDescriptor.AutoCloseOutputStream(pfd)
                    }
                } catch (t: Throwable) {
                    lastError = t
                }
            }
            throw AppendNotSupportedException(
                lastError?.message ?: "Destination provider does not support appending"
            )
        }

        val modes = listOf("wt", "rwt", "w", "rw")
        for (mode in modes) {
            try {
                val stream = resolver.openOutputStream(destinationUri, mode)
                if (stream != null) {
                    if (mode == "w" || mode == "rw") {
                        runCatching {
                            (stream as? FileOutputStream)?.channel?.truncate(0L)
                        }
                    }
                    return stream
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }
        try {
            val stream = resolver.openOutputStream(destinationUri)
            if (stream != null) return stream
        } catch (t: Throwable) {
            lastError = t
        }
        for (pfdMode in listOf("wt", "rwt", "w", "rw")) {
            try {
                val pfd = resolver.openFileDescriptor(destinationUri, pfdMode)
                if (pfd != null) {
                    val out = ParcelFileDescriptor.AutoCloseOutputStream(pfd)
                    if (pfdMode == "w" || pfdMode == "rw") {
                        runCatching { out.channel.truncate(0L) }
                    }
                    return out
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }
        throw IOException(
            lastError?.message ?: "Unable to open chosen file destination",
            lastError
        )
    }

    suspend fun downloadToSafUri(
        context: Context,
        request: DownloadRequest,
        destinationUri: Uri,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        resumeOptions: DownloadResumeOptions = DownloadResumeOptions()
    ): Result<DownloadTransferResult> = withContext(Dispatchers.IO) {
        runCancellableCatching {
            require(isSupportedDownloadUrl(request.url)) {
                "Unsupported download URL scheme"
            }
            val safeFileName = resolveDownloadFileName(
                url = request.url,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
                explicitFileName = request.fileName
            )
            val effectiveMime = resolveEffectiveMimeType(safeFileName, request.mimeType)
            if (resumeOptions.existingStagedUri == null) {
                resumeOptions.onTargetPrepared(destinationUri.toString(), safeFileName, effectiveMime)
            }
            val actualOnUri = measureStagedBytes(context, destinationUri.toString())
            val resumeOffset = if (resumeOptions.existingStagedUri != null) {
                if (resumeOptions.resumeFromBytes > 0L) {
                    minOf(actualOnUri, resumeOptions.resumeFromBytes)
                } else {
                    actualOnUri
                }
            } else {
                0L
            }
            val streamResult = streamDownloadPayload(
                context = context,
                request = request.copy(fileName = safeFileName, mimeType = effectiveMime),
                resumeOffset = resumeOffset,
                expectedETag = resumeOptions.expectedETagOrLastModified,
                onlineFlow = resumeOptions.onlineFlow,
                outputOpener = { append -> openDestinationOutputStream(context, destinationUri, append) },
                onStreamMetadata = resumeOptions.onStreamMetadata,
                onProgress = onProgress
            )
            val finalName = if (isGenericPlaceholderName(safeFileName) && !streamResult.serverFileName.isNullOrBlank()) {
                sanitizeFileName(streamResult.serverFileName)
            } else {
                safeFileName
            }
            val finalMime = streamResult.serverMime.ifBlank { effectiveMime }
            DownloadTransferResult(
                fileName = finalName,
                uri = destinationUri,
                mimeType = finalMime,
                totalBytes = streamResult.bytesWritten
            )
        }
    }

    suspend fun downloadToCustomTree(
        context: Context,
        request: DownloadRequest,
        treeUri: Uri,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
        resumeOptions: DownloadResumeOptions = DownloadResumeOptions()
    ): Result<DownloadTransferResult> = withContext(Dispatchers.IO) {
        if (isDirectFolderUri(treeUri)) {
            val targetDir = File(treeUri.path ?: "")
            return@withContext downloadToDirectDirectory(
                context = context,
                request = request,
                directory = targetDir,
                onProgress = onProgress,
                resumeOptions = resumeOptions
            )
        }

        runCancellableCatching {
            if (!isTreeUriAccessible(context, treeUri)) {
                throw IOException("Selected storage folder or SD card permission is unavailable")
            }
            val safeFileName = resolveDownloadFileName(
                url = request.url,
                contentDisposition = request.contentDisposition,
                mimeType = request.mimeType,
                explicitFileName = request.fileName
            )
            val effectiveMime = resolveEffectiveMimeType(safeFileName, request.mimeType)
            val createdUri = resumeOptions.existingStagedUri ?: run {
                val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
                createSafDocumentWithFallback(
                    context = context,
                    parentUri = parentUri,
                    effectiveMime = effectiveMime,
                    fileName = safeFileName
                ).also { newUri ->
                    resumeOptions.onTargetPrepared(newUri.toString(), safeFileName, effectiveMime)
                }
            }

            try {
                val result = downloadToSafUri(
                    context = context,
                    request = request.copy(fileName = safeFileName, mimeType = effectiveMime),
                    destinationUri = createdUri,
                    onProgress = onProgress,
                    resumeOptions = resumeOptions.copy(existingStagedUri = createdUri)
                ).getOrThrow()
                result.copy(uri = createdUri)
            } catch (t: Throwable) {
                if (resumeOptions.deletePartialOnFailure) {
                    runCatching { DocumentsContract.deleteDocument(context.contentResolver, createdUri) }
                }
                throw t
            }
        }
    }

    private data class StreamPayloadResult(
        val bytesWritten: Long,
        val serverMime: String,
        val serverFileName: String?
    )

    private suspend fun streamDownloadPayload(
        context: Context,
        request: DownloadRequest,
        resumeOffset: Long = 0L,
        expectedETag: String? = null,
        onlineFlow: StateFlow<Boolean>? = null,
        outputOpener: (append: Boolean) -> OutputStream,
        onStreamMetadata: (totalBytes: Long, canResumePartial: Boolean, eTagOrLastModified: String?, resumedAtOffset: Long) -> Unit = { _, _, _, _ -> },
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): StreamPayloadResult = coroutineScope {
        val coroutineCtx = currentCoroutineContext()
        coroutineCtx.ensureActive()

        val blobTransferId = request.blobTransferId
        if (!blobTransferId.isNullOrBlank()) {
            MdjBlobDiag.stage(
                8,
                "HELPER_STREAM_BLOB",
                request.diagTraceId,
                blobTransferId,
                null,
                "file=${request.fileName} mime=${request.mimeType}"
            )
            var knownTotal = -1L
            val bytesWritten = BlobDownloadStagingStore.getInstance(context).awaitAndCopyToOutput(
                transferId = blobTransferId,
                outputOpener = outputOpener,
                onTotalKnown = { total ->
                    knownTotal = total
                    onStreamMetadata(total, false, null, 0L)
                },
                onProgress = onProgress
            )
            val effectiveTotal = if (knownTotal >= 0L) knownTotal else bytesWritten
            val effectiveMime = resolveEffectiveMimeType(request.fileName, request.mimeType)
            return@coroutineScope StreamPayloadResult(effectiveTotal, effectiveMime, null)
        }

        val trimmedUrl = request.url.trim()
        if (trimmedUrl.lowercase().startsWith("blob:")) {
            MdjBlobDiag.error(
                8,
                "HELPER_BLOB_NO_TRANSFER_ID",
                request.diagTraceId,
                null,
                null,
                "file=${request.fileName} mime=${request.mimeType} url=${MdjBlobDiag.describeUrl(trimmedUrl)}"
            )
            throw BlobTransferException("Unable to fetch blob download from page.")
        }
        if (trimmedUrl.lowercase().startsWith("data:")) {
            val mime = extractDataUriMimeType(trimmedUrl) ?: request.mimeType.ifBlank { "application/octet-stream" }
            val bytes = decodeDataUriBytes(trimmedUrl)
            val total = bytes.size.toLong()
            onStreamMetadata(total, false, null, 0L)
            onProgress(0L, total)
            coroutineCtx.ensureActive()
            outputOpener(false).use { out ->
                out.write(bytes)
                out.flush()
            }
            onProgress(total, total)
            return@coroutineScope StreamPayloadResult(total, mime, null)
        }

        if (onlineFlow != null && !onlineFlow.value) {
            throw NetworkLostException("Internet connection lost")
        }

        val activeConnRef = AtomicReference<HttpURLConnection?>(null)
        val netWatchJob = if (onlineFlow != null) {
            launch(Dispatchers.IO) {
                onlineFlow.first { !it }
                runCatching { activeConnRef.get()?.disconnect() }
            }
        } else {
            null
        }
        val cancelHook = coroutineCtx[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                runCatching { activeConnRef.get()?.disconnect() }
            }
        }

        var attemptResumeOffset = resumeOffset.coerceAtLeast(0L)
        var currentUrl = trimmedUrl.replace(" ", "%20")
        var previousReferer = request.refererUrl.takeIf { BrowserUrlUtils.isAllowedWebUrl(it) }
        val cookieManager = runCatching { CookieManager.getInstance() }.getOrNull()
        val sessionCookies = LinkedHashMap<String, String>()

        try {
            var fullRestartRetries = 0
            while (true) {
                var hopUrl = currentUrl
                var hopReferer = previousReferer
                var redirects = 0
                var conn: HttpURLConnection

                while (true) {
                    coroutineCtx.ensureActive()
                    if (onlineFlow != null && !onlineFlow.value) {
                        throw NetworkLostException("Internet connection lost")
                    }
                    val nextConn = (URL(hopUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 25_000
                        readTimeout = 45_000
                        requestMethod = "GET"
                        setRequestProperty("Accept", "*/*")
                        setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                        if (!hopReferer.isNullOrBlank()) {
                            setRequestProperty("Referer", hopReferer)
                        }
                        if (attemptResumeOffset > 0L) {
                            setRequestProperty("Range", "bytes=$attemptResumeOffset-")
                            if (!expectedETag.isNullOrBlank()) {
                                setRequestProperty("If-Range", expectedETag)
                            }
                        }
                        val webCookies = runCatching { cookieManager?.getCookie(hopUrl) }.getOrNull()
                        val mergedCookieHeader = buildMergedCookieHeader(webCookies, sessionCookies)
                        if (mergedCookieHeader.isNotBlank()) {
                            setRequestProperty("Cookie", mergedCookieHeader)
                        }
                        setRequestProperty("User-Agent", resolveUserAgent(context, request.userAgent))
                    }
                    activeConnRef.set(nextConn)

                    val setCookies = nextConn.headerFields?.entries
                        ?.firstOrNull { it.key.equals("Set-Cookie", ignoreCase = true) }
                        ?.value
                        .orEmpty()
                    for (rawSetCookie in setCookies) {
                        runCatching { cookieManager?.setCookie(hopUrl, rawSetCookie) }
                        val cookiePair = rawSetCookie.substringBefore(';').trim()
                        val eqIdx = cookiePair.indexOf('=')
                        if (eqIdx > 0) {
                            sessionCookies[cookiePair.substring(0, eqIdx).trim()] =
                                cookiePair.substring(eqIdx + 1).trim()
                        }
                    }

                    val code = nextConn.responseCode
                    if (code in 300..399) {
                        val location = nextConn.getHeaderField("Location")?.trim()
                        nextConn.disconnect()
                        activeConnRef.compareAndSet(nextConn, null)
                        if (redirects >= MAX_REDIRECTS) {
                            throw IOException("Too many redirects while downloading")
                        }
                        if (location.isNullOrBlank()) {
                            throw IOException("Redirect without Location header")
                        }
                        val sanitizedLocation = location.replace(" ", "%20")
                        val nextUrl = URL(URL(hopUrl), sanitizedLocation).toString()
                        require(BrowserUrlUtils.isAllowedWebUrl(nextUrl)) {
                            "Blocked redirect to unsupported scheme"
                        }
                        hopReferer = hopUrl
                        hopUrl = nextUrl
                        redirects++
                    } else if (code == 416 && attemptResumeOffset > 0L && fullRestartRetries == 0) {
                        // Partial byte offset rejected (e.g., file changed on server): restart cleanly from byte 0
                        nextConn.disconnect()
                        activeConnRef.compareAndSet(nextConn, null)
                        attemptResumeOffset = 0L
                        fullRestartRetries++
                        redirects = 0
                        break
                    } else if (code in 200..299) {
                        conn = nextConn
                        currentUrl = hopUrl
                        previousReferer = hopReferer
                        break
                    } else {
                        nextConn.disconnect()
                        activeConnRef.compareAndSet(nextConn, null)
                        throw DownloadHttpException(code, "Server returned HTTP $code")
                    }
                    if (attemptResumeOffset == 0L && fullRestartRetries > 0 && redirects == 0) {
                        break
                    }
                }

                val active = activeConnRef.get() ?: continue
                val responseCode = active.responseCode
                val bodyLength = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    active.contentLengthLong
                } else {
                    active.contentLength.toLong()
                }
                val acceptRanges = active.getHeaderField("Accept-Ranges")?.trim().orEmpty()
                val contentRangeHeader = active.getHeaderField("Content-Range")?.trim().orEmpty()
                val eTagHeader = active.getHeaderField("ETag")?.trim()?.takeIf { it.isNotBlank() }
                    ?: active.getHeaderField("Last-Modified")?.trim()?.takeIf { it.isNotBlank() }
                val serverMime = active.contentType?.substringBefore(';')?.trim().orEmpty()
                val serverFileName = parseContentDispositionFileName(active.getHeaderField("Content-Disposition"))

                val isHonoredPartial206 = responseCode == HttpURLConnection.HTTP_PARTIAL && attemptResumeOffset > 0L
                val parsedRangeStart = if (isHonoredPartial206) parseContentRangeStart(contentRangeHeader) else null
                val parsedRangeTotal = if (isHonoredPartial206) parseContentRangeTotal(contentRangeHeader) else null

                if (isHonoredPartial206 && parsedRangeStart != null && parsedRangeStart != attemptResumeOffset && fullRestartRetries == 0) {
                    active.disconnect()
                    activeConnRef.compareAndSet(active, null)
                    attemptResumeOffset = 0L
                    fullRestartRetries++
                    continue
                }

                val effectiveStartOffset = if (isHonoredPartial206) attemptResumeOffset else 0L
                val totalBytes = when {
                    isHonoredPartial206 && parsedRangeTotal != null && parsedRangeTotal > 0L -> parsedRangeTotal
                    isHonoredPartial206 && bodyLength > 0L -> effectiveStartOffset + bodyLength
                    !isHonoredPartial206 -> bodyLength
                    else -> -1L
                }
                val canResumePartial = isHonoredPartial206 || acceptRanges.equals("bytes", ignoreCase = true)
                onStreamMetadata(totalBytes, canResumePartial, eTagHeader, effectiveStartOffset)

                val expectedRemaining = when {
                    bodyLength > 0L -> bodyLength
                    totalBytes > 0L && effectiveStartOffset >= 0L -> (totalBytes - effectiveStartOffset).coerceAtLeast(0L)
                    else -> -1L
                }

                return@coroutineScope try {
                    val output = outputOpener(effectiveStartOffset > 0L)
                    output.use { out ->
                        active.inputStream.use { input ->
                            val newlyWritten = copyWithProgress(
                                input = input,
                                output = out,
                                totalBytes = totalBytes,
                                baseOffset = effectiveStartOffset,
                                expectedRemaining = expectedRemaining,
                                checkActive = {
                                    coroutineCtx.ensureActive()
                                    if (onlineFlow != null && !onlineFlow.value) {
                                        throw NetworkLostException("Internet connection lost")
                                    }
                                },
                                onProgress = onProgress
                            )
                            StreamPayloadResult(
                                bytesWritten = effectiveStartOffset + newlyWritten,
                                serverMime = serverMime,
                                serverFileName = serverFileName
                            )
                        }
                    }
                } catch (_: AppendNotSupportedException) {
                    active.disconnect()
                    activeConnRef.compareAndSet(active, null)
                    if (attemptResumeOffset > 0L && fullRestartRetries == 0) {
                        attemptResumeOffset = 0L
                        fullRestartRetries++
                        continue
                    }
                    throw IOException("Unable to write downloaded file")
                }
            }
            @Suppress("UNREACHABLE_CODE")
            throw IOException("Download failed")
        } catch (io: IOException) {
            if (io !is NetworkLostException && onlineFlow != null && !onlineFlow.value) {
                throw NetworkLostException("Internet connection lost")
            }
            throw io
        } finally {
            netWatchJob?.cancel()
            cancelHook?.dispose()
            activeConnRef.getAndSet(null)?.disconnect()
        }
    }

    private fun parseContentRangeStart(header: String): Long? {
        if (header.isBlank()) return null
        val match = Regex("""bytes\s+(\d+)-\d+/(?:\d+|\*)""", RegexOption.IGNORE_CASE).find(header)
            ?: return null
        return match.groupValues[1].toLongOrNull()
    }

    private fun parseContentRangeTotal(header: String): Long? {
        if (header.isBlank()) return null
        val match = Regex("""bytes\s+\d+-\d+/(\d+)""", RegexOption.IGNORE_CASE).find(header)
            ?: return null
        return match.groupValues[1].toLongOrNull()
    }

    private fun buildMergedCookieHeader(
        webViewCookieHeader: String?,
        sessionCookies: Map<String, String>
    ): String {
        val merged = LinkedHashMap<String, String>()
        if (!webViewCookieHeader.isNullOrBlank()) {
            for (part in webViewCookieHeader.split(';')) {
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    merged[trimmed.substring(0, eq).trim()] = trimmed.substring(eq + 1).trim()
                }
            }
        }
        sessionCookies.forEach { (k, v) -> merged[k] = v }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    private fun copyWithProgress(
        input: InputStream,
        output: OutputStream,
        totalBytes: Long,
        baseOffset: Long = 0L,
        expectedRemaining: Long = -1L,
        checkActive: () -> Unit,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Long {
        val buffer = ByteArray(16 * 1024)
        var newlyRead = 0L
        var lastReported = 0L
        onProgress(baseOffset, totalBytes)
        try {
            while (true) {
                checkActive()
                val read = input.read(buffer)
                if (read == -1) break
                checkActive()
                output.write(buffer, 0, read)
                newlyRead += read
                if (newlyRead - lastReported >= 32 * 1024 ||
                    (totalBytes > 0L && baseOffset + newlyRead >= totalBytes)
                ) {
                    output.flush()
                    lastReported = newlyRead
                    onProgress(baseOffset + newlyRead, totalBytes)
                }
            }
            checkActive()
            output.flush()
            if (expectedRemaining > 0L && newlyRead < expectedRemaining) {
                throw IOException(
                    "Connection closed unexpectedly ($newlyRead of $expectedRemaining bytes received)"
                )
            }
            onProgress(baseOffset + newlyRead, totalBytes)
            return newlyRead
        } finally {
            runCatching { output.flush() }
        }
    }

    internal fun decodeDataUriBytes(dataUrl: String): ByteArray {
        val commaIndex = dataUrl.indexOf(',')
        if (commaIndex == -1) throw IOException("Invalid data URL")
        val metadata = dataUrl.substring(5, commaIndex)
        val payload = dataUrl.substring(commaIndex + 1)
        return if (metadata.contains(";base64", ignoreCase = true)) {
            val cleaned = if (payload.contains('%')) {
                runCatching { URLDecoder.decode(payload, StandardCharsets.UTF_8.name()) }.getOrDefault(payload)
            } else {
                payload
            }.replace("\\s".toRegex(), "")
            runCatching {
                Base64.decode(cleaned, Base64.DEFAULT)
            }.getOrElse {
                Base64.decode(cleaned, Base64.URL_SAFE)
            }
        } else {
            URLDecoder.decode(payload, StandardCharsets.UTF_8.name())
                .toByteArray(StandardCharsets.UTF_8)
        }
    }

    private fun uniqueDestinationFile(directory: File, desiredName: String): File {
        var candidate = File(directory, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var counter = 1
        while (candidate.exists() && counter < 1000) {
            candidate = File(directory, "${base}_$counter$ext")
            counter++
        }
        return candidate
    }

    private fun resolveUserAgent(context: Context, requestUserAgent: String): String {
        if (requestUserAgent.isNotBlank()) return requestUserAgent
        return runCatching { WebSettings.getDefaultUserAgent(context) }
            .getOrDefault("Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Mobile Safari/537.36")
    }

    fun openDownloadedUri(context: Context, uri: Uri, mimeType: String): Boolean {
        return try {
            val shareableUri = if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
                runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        File(uri.path!!)
                    )
                }.getOrDefault(uri)
            } else {
                uri
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(shareableUri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun openSystemDownloads(context: Context): Boolean {
        return try {
            val intent = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
