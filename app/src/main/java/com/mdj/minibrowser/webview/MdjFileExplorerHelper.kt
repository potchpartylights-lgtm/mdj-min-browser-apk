package com.mdj.minibrowser.webview

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.mdj.minibrowser.domain.ExplorerEntry
import com.mdj.minibrowser.domain.ExplorerLocationShortcut
import com.mdj.minibrowser.domain.FileExplorerSortOrder
import com.mdj.minibrowser.domain.InternalFilePreviewState
import com.mdj.minibrowser.domain.InternalFileViewerKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class FolderListingResult(
    val entries: List<ExplorerEntry>,
    val errorMessage: String? = null
)

object MdjFileExplorerHelper {

    const val MEDIASTORE_DOWNLOADS_LOCATION = "mdj://device-downloads"
    private const val SAF_DOC_SEPARATOR = "|mdj_doc|"
    private const val MAX_TEXT_PREVIEW_BYTES = 512 * 1024
    private const val MAX_HTML_PREVIEW_BYTES = 2 * 1024 * 1024

    private val htmlExtensions = setOf("html", "htm", "xhtml", "svg", "mht", "mhtml")
    private val imageExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp", "heic", "heif", "ico")
    private val textExtensions = setOf(
        "txt", "log", "md", "markdown", "json", "xml", "csv", "tsv",
        "yaml", "yml", "ini", "cfg", "conf", "properties", "env",
        "kt", "java", "py", "js", "ts", "jsx", "tsx", "css", "scss",
        "sh", "bash", "sql", "gradle", "kts", "toml", "rtf", "vtt", "srt"
    )
    private val mediaExtensions = setOf(
        "mp4", "webm", "3gp", "mkv", "mov", "mp3", "m4a", "aac", "wav", "ogg", "flac"
    )
    private val textMimeExact = setOf(
        "application/json",
        "application/xml",
        "application/javascript",
        "application/x-javascript",
        "application/ecmascript",
        "application/yaml",
        "application/x-yaml",
        "application/sql",
        "application/csv",
        "application/rtf"
    )

    fun classifyViewerKind(fileName: String, mimeType: String?): InternalFileViewerKind {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        val mime = mimeType
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.US)
            .orEmpty()

        return when {
            mime == "application/pdf" || ext == "pdf" ->
                InternalFileViewerKind.PDF
            mime == "text/html" || mime == "application/xhtml+xml" || mime == "image/svg+xml" || ext in htmlExtensions ->
                InternalFileViewerKind.HTML
            (mime.startsWith("image/") && mime != "image/svg+xml") || ext in imageExtensions ->
                InternalFileViewerKind.IMAGE
            mime.startsWith("text/") || mime in textMimeExact || ext in textExtensions ->
                InternalFileViewerKind.TEXT
            mime.startsWith("video/") || mime.startsWith("audio/") || ext in mediaExtensions ->
                InternalFileViewerKind.MEDIA
            else ->
                InternalFileViewerKind.UNSUPPORTED
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatDownloadDate(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return "Unknown date"
        val fmt = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
        return fmt.format(Date(timestampMillis))
    }

    fun encodeSafFolderLocation(treeUriString: String, documentId: String): String {
        return "$treeUriString$SAF_DOC_SEPARATOR$documentId"
    }

    fun isSafFolderLocation(location: String): Boolean {
        return location.startsWith("content://")
    }

    private fun decodeSafLocation(location: String): Pair<Uri, String?> {
        val idx = location.indexOf(SAF_DOC_SEPARATOR)
        return if (idx >= 0) {
            val treeStr = location.substring(0, idx)
            val docId = location.substring(idx + SAF_DOC_SEPARATOR.length)
            Uri.parse(treeStr) to docId
        } else {
            val treeUri = Uri.parse(location)
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            treeUri to rootDocId
        }
    }

    fun resolveParentLocation(
        currentLocation: String,
        rootLocation: String
    ): Pair<String, String>? {
        val cleanCurrent = currentLocation.trimEnd('/')
        val cleanRoot = rootLocation.trimEnd('/')
        if (cleanCurrent.isBlank() || cleanCurrent == cleanRoot || cleanCurrent == MEDIASTORE_DOWNLOADS_LOCATION) {
            return null
        }

        if (isSafFolderLocation(cleanCurrent)) {
            val (treeUri, docId) = decodeSafLocation(cleanCurrent)
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            if (docId.isNullOrBlank() || docId == rootDocId) {
                return null
            }
            val parentDocId = if (docId.contains('/')) {
                docId.substringBeforeLast('/')
            } else {
                rootDocId ?: return null
            }
            val parentLoc = encodeSafFolderLocation(treeUri.toString(), parentDocId)
            val parentLabel = BrowserDownloadHelper.extractTreeFolderLabel(treeUri)
            return parentLoc to parentLabel
        }

        val currentFile = File(cleanCurrent.removePrefix("file://"))
        val parent = currentFile.parentFile ?: return null
        val parentPath = parent.absolutePath.trimEnd('/')
        if (cleanRoot.isNotBlank() && parentPath.length < cleanRoot.removePrefix("file://").length) {
            return null
        }
        val label = BrowserDownloadHelper.extractTreeFolderLabel(Uri.fromFile(parent))
        return parent.absolutePath to label
    }

    fun discoverExplorerRoots(
        context: Context,
        snapshot: StoragePermissionsSnapshot
    ): List<ExplorerLocationShortcut> {
        val shortcuts = mutableListOf<ExplorerLocationShortcut>()
        val seenPaths = mutableSetOf<String>()

        shortcuts.add(
            ExplorerLocationShortcut(
                id = "device_downloads",
                label = "Device Downloads",
                pathOrUri = MEDIASTORE_DOWNLOADS_LOCATION,
                isSdCard = false,
                isSafTree = false
            )
        )
        seenPaths.add(MEDIASTORE_DOWNLOADS_LOCATION)

        runCatching { context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) }.getOrNull()
            ?.let { appDownloads ->
                val abs = appDownloads.absolutePath
                if (seenPaths.add(abs)) {
                    shortcuts.add(
                        ExplorerLocationShortcut(
                            id = "app_downloads",
                            label = "Browser Downloads Folder",
                            pathOrUri = abs,
                            isSdCard = false,
                            isSafTree = false
                        )
                    )
                }
            }

        snapshot.volumes.filter { it.isMounted && !it.rootPath.isNullOrBlank() }.forEach { vol ->
            val root = vol.rootPath!!.trimEnd('/')
            if (seenPaths.add(root)) {
                shortcuts.add(
                    ExplorerLocationShortcut(
                        id = "vol_${vol.id}",
                        label = if (vol.kind == StorageVolumeKind.SD_CARD) {
                            "SD Card"
                        } else {
                            "Internal Storage"
                        },
                        pathOrUri = root,
                        isSdCard = vol.kind == StorageVolumeKind.SD_CARD,
                        isSafTree = false
                    )
                )
            }
        }

        snapshot.grantedFolders.filter { it.isAccessible }.forEachIndexed { idx, folder ->
            val normalized = if (BrowserDownloadHelper.isDirectFolderUri(Uri.parse(folder.uriString))) {
                Uri.parse(folder.uriString).path.orEmpty()
            } else {
                folder.uriString
            }
            if (normalized.isNotBlank() && seenPaths.add(normalized)) {
                shortcuts.add(
                    ExplorerLocationShortcut(
                        id = "granted_$idx",
                        label = folder.label,
                        pathOrUri = normalized,
                        isSdCard = folder.kind == StorageVolumeKind.SD_CARD,
                        isSafTree = normalized.startsWith("content://")
                    )
                )
            }
        }

        return shortcuts
    }

    suspend fun listDirectoryEntries(
        context: Context,
        locationPathOrUri: String
    ): FolderListingResult = withContext(Dispatchers.IO) {
        if (locationPathOrUri.isBlank() || locationPathOrUri == MEDIASTORE_DOWNLOADS_LOCATION) {
            return@withContext listDeviceDownloadsFolder(context)
        }
        if (isSafFolderLocation(locationPathOrUri)) {
            return@withContext listSafFolder(context, locationPathOrUri)
        }
        val cleanPath = if (locationPathOrUri.startsWith("file://")) {
            Uri.parse(locationPathOrUri).path ?: locationPathOrUri.removePrefix("file://")
        } else {
            locationPathOrUri
        }
        listDirectFileFolder(context, File(cleanPath))
    }

    private fun listDeviceDownloadsFolder(context: Context): FolderListingResult {
        val entries = mutableListOf<ExplorerEntry>()
        val seenNamesAndSizes = HashSet<String>()

        @Suppress("DEPRECATION")
        val publicDownloads = runCatching {
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull()

        if (publicDownloads != null && publicDownloads.exists() && publicDownloads.isDirectory) {
            val directResult = listDirectFileFolder(context, publicDownloads)
            for (item in directResult.entries) {
                entries.add(item)
                seenNamesAndSizes.add("${item.isDirectory}:${item.name}:${item.sizeBytes}")
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaEntries = queryMediaStoreDownloads(context)
            for (item in mediaEntries) {
                val key = "false:${item.name}:${item.sizeBytes}"
                if (seenNamesAndSizes.add(key)) {
                    entries.add(item)
                }
            }
        }

        val appDownloads = runCatching {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        }.getOrNull()
        if (appDownloads != null && appDownloads.exists() && appDownloads.isDirectory) {
            val appResult = listDirectFileFolder(context, appDownloads)
            for (item in appResult.entries) {
                val key = "${item.isDirectory}:${item.name}:${item.sizeBytes}"
                if (seenNamesAndSizes.add(key)) {
                    entries.add(item)
                }
            }
        }

        return FolderListingResult(entries = entries)
    }

    private fun queryMediaStoreDownloads(context: Context): List<ExplorerEntry> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val result = mutableListOf<ExplorerEntry>()
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.MIME_TYPE,
            MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_MODIFIED,
            MediaStore.Downloads.RELATIVE_PATH
        )
        runCatching {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Downloads.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Downloads._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Downloads.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Downloads.SIZE)
                val dateIdx = cursor.getColumnIndex(MediaStore.Downloads.DATE_MODIFIED)
                val relIdx = cursor.getColumnIndex(MediaStore.Downloads.RELATIVE_PATH)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() } ?: continue
                    val declaredMime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val modifiedSec = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                    val relPath = (if (relIdx >= 0) cursor.getString(relIdx) else null)
                        ?.trim('/')
                        ?.ifBlank { "Downloads" }
                        ?: "Downloads"
                    val itemUri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                    val resolvedMime = BrowserDownloadHelper.resolveEffectiveMimeType(name, declaredMime)
                    result.add(
                        ExplorerEntry(
                            id = "ms_$id",
                            name = name,
                            isDirectory = false,
                            uriString = itemUri.toString(),
                            filePath = null,
                            mimeType = resolvedMime,
                            sizeBytes = size,
                            modifiedAt = if (modifiedSec > 0L) modifiedSec * 1000L else System.currentTimeMillis(),
                            folderLabel = relPath,
                            folderPathOrUri = MEDIASTORE_DOWNLOADS_LOCATION
                        )
                    )
                }
            }
        }
        return result
    }

    private fun listDirectFileFolder(context: Context, dir: File): FolderListingResult {
        if (!dir.exists() || !dir.isDirectory) {
            return FolderListingResult(
                entries = emptyList(),
                errorMessage = "Folder not found: ${dir.name}"
            )
        }
        val children = runCatching { dir.listFiles() }.getOrNull()
        if (children == null) {
            val needsPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                !BrowserDownloadHelper.hasAllFilesAccessPermission(context) &&
                !BrowserDownloadHelper.isAppScopedDirectory(context, dir)
            val msg = if (needsPermission) {
                "Grant All Files Access or choose this folder via Storage & SD Card to browse its contents."
            } else {
                "Unable to read folder ${dir.name}."
            }
            return FolderListingResult(entries = emptyList(), errorMessage = msg)
        }

        val folderLabel = BrowserDownloadHelper.extractTreeFolderLabel(Uri.fromFile(dir))
        val entries = children
            .filter { !it.name.startsWith(".") }
            .map { file ->
                val isDir = file.isDirectory
                val mime = if (isDir) {
                    DocumentsContract.Document.MIME_TYPE_DIR
                } else {
                    BrowserDownloadHelper.resolveEffectiveMimeType(file.name, null)
                }
                val childCount = if (isDir) {
                    runCatching {
                        file.listFiles()?.count { !it.name.startsWith(".") }
                    }.getOrNull()
                } else {
                    null
                }
                ExplorerEntry(
                    id = "file_${file.absolutePath}",
                    name = file.name,
                    isDirectory = isDir,
                    uriString = Uri.fromFile(file).toString(),
                    filePath = file.absolutePath,
                    mimeType = mime,
                    sizeBytes = if (isDir) 0L else file.length(),
                    modifiedAt = file.lastModified(),
                    folderLabel = folderLabel,
                    folderPathOrUri = dir.absolutePath,
                    childCount = childCount
                )
            }
        return FolderListingResult(entries = entries)
    }

    private fun listSafFolder(context: Context, location: String): FolderListingResult {
        val (treeUri, docId) = decodeSafLocation(location)
        if (docId.isNullOrBlank()) {
            return FolderListingResult(emptyList(), "Invalid folder link")
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        val folderLabel = BrowserDownloadHelper.extractTreeFolderLabel(treeUri)
        val entries = mutableListOf<ExplorerEntry>()
        val queryError = runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val dateIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (cursor.moveToNext()) {
                    val childDocId = if (idIdx >= 0) cursor.getString(idIdx) else continue
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() } ?: continue
                    if (name.startsWith(".")) continue
                    val rawMime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val isDir = rawMime == DocumentsContract.Document.MIME_TYPE_DIR
                    val size = if (!isDir && sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val modified = if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, childDocId)
                    val resolvedMime = if (isDir) {
                        DocumentsContract.Document.MIME_TYPE_DIR
                    } else {
                        BrowserDownloadHelper.resolveEffectiveMimeType(name, rawMime)
                    }
                    val folderNavTarget = if (isDir) {
                        encodeSafFolderLocation(treeUri.toString(), childDocId)
                    } else {
                        location
                    }
                    entries.add(
                        ExplorerEntry(
                            id = "saf_$childDocId",
                            name = name,
                            isDirectory = isDir,
                            uriString = if (isDir) folderNavTarget else childUri.toString(),
                            filePath = null,
                            mimeType = resolvedMime,
                            sizeBytes = size,
                            modifiedAt = modified,
                            folderLabel = folderLabel,
                            folderPathOrUri = location
                        )
                    )
                }
            }
            null
        }.getOrElse { err ->
            err.message ?: "Unable to access selected folder"
        }
        return FolderListingResult(entries = entries, errorMessage = queryError)
    }

    fun sortAndFilterEntries(
        entries: List<ExplorerEntry>,
        sortOrder: FileExplorerSortOrder,
        query: String
    ): List<ExplorerEntry> {
        val q = query.trim().lowercase(Locale.US)
        val filtered = if (q.isEmpty()) {
            entries
        } else {
            entries.filter {
                it.name.lowercase(Locale.US).contains(q) ||
                    it.folderLabel.lowercase(Locale.US).contains(q)
            }
        }
        val itemComparator = when (sortOrder) {
            FileExplorerSortOrder.DATE_DESC ->
                compareByDescending<ExplorerEntry> { it.modifiedAt }
                    .thenBy { it.name.lowercase(Locale.US) }
            FileExplorerSortOrder.NAME_ASC ->
                compareBy<ExplorerEntry> { it.name.lowercase(Locale.US) }
            FileExplorerSortOrder.SIZE_DESC ->
                compareByDescending<ExplorerEntry> { it.sizeBytes }
                    .thenBy { it.name.lowercase(Locale.US) }
        }
        return filtered.sortedWith(
            compareByDescending<ExplorerEntry> { it.isDirectory }.then(itemComparator)
        )
    }

    suspend fun loadInternalFilePreview(
        context: Context,
        fileName: String,
        uriString: String,
        mimeType: String,
        sizeBytes: Long,
        downloadedAt: Long,
        folderLabel: String,
        folderPathOrUri: String
    ): InternalFilePreviewState = withContext(Dispatchers.IO) {
        val effectiveMime = BrowserDownloadHelper.resolveEffectiveMimeType(fileName, mimeType)
        val kind = classifyViewerKind(fileName, effectiveMime)
        val base = InternalFilePreviewState(
            fileName = fileName,
            uriString = uriString,
            mimeType = effectiveMime,
            sizeBytes = sizeBytes,
            downloadedAt = downloadedAt,
            folderLabel = folderLabel,
            folderPathOrUri = folderPathOrUri,
            viewerKind = kind,
            isLoading = false
        )

        when (kind) {
            InternalFileViewerKind.UNSUPPORTED -> base
            InternalFileViewerKind.PDF -> {
                runCatching {
                    openParcelFileDescriptor(context, uriString)?.use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            val count = renderer.pageCount
                            if (count <= 0) {
                                base.copy(errorMessage = "PDF has no readable pages")
                            } else {
                                base.copy(pdfPageCount = count)
                            }
                        }
                    } ?: base.copy(errorMessage = "Unable to open PDF file from storage")
                }.getOrElse { err ->
                    base.copy(errorMessage = err.message ?: "Unable to render PDF inside browser")
                }
            }
            InternalFileViewerKind.HTML -> {
                runCatching {
                    val (content, _) = readBoundedUtf8(context, uriString, MAX_HTML_PREVIEW_BYTES)
                        ?: return@runCatching base.copy(errorMessage = "Unable to read HTML document")
                    base.copy(htmlContent = content, textContent = content)
                }.getOrElse { err ->
                    base.copy(errorMessage = err.message ?: "Unable to read HTML document")
                }
            }
            InternalFileViewerKind.TEXT -> {
                runCatching {
                    val (content, truncated) = readBoundedUtf8(context, uriString, MAX_TEXT_PREVIEW_BYTES)
                        ?: return@runCatching base.copy(errorMessage = "Unable to read text document")
                    base.copy(textContent = content, isTruncatedText = truncated)
                }.getOrElse { err ->
                    base.copy(errorMessage = err.message ?: "Unable to read text document")
                }
            }
            InternalFileViewerKind.IMAGE -> {
                runCatching {
                    openInputStream(context, uriString)?.use { stream ->
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeStream(stream, null, opts)
                        if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                            base.copy(errorMessage = "Image format is unreadable or corrupted")
                        } else {
                            base
                        }
                    } ?: base.copy(errorMessage = "Unable to open image from storage")
                }.getOrElse { err ->
                    base.copy(errorMessage = err.message ?: "Unable to open image")
                }
            }
            InternalFileViewerKind.MEDIA -> {
                val canOpen = runCatching {
                    openParcelFileDescriptor(context, uriString)?.use { true }
                        ?: openInputStream(context, uriString)?.use { true }
                        ?: false
                }.getOrDefault(false)
                if (canOpen) {
                    base
                } else {
                    base.copy(errorMessage = "Unable to access media file from storage")
                }
            }
        }
    }

    suspend fun renderPdfPageBitmap(
        context: Context,
        uriString: String,
        pageIndex: Int,
        targetWidthPx: Int = 1280
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            openParcelFileDescriptor(context, uriString)?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@use null
                    renderer.openPage(pageIndex).use { page ->
                        val width = targetWidthPx.coerceIn(480, 2048)
                        val ratio = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val height = (width * ratio).toInt().coerceIn(240, 3200)
                        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        Canvas(bitmap).drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }.getOrNull()
    }

    suspend fun decodeSampledImageBitmap(
        context: Context,
        uriString: String,
        maxDimensionPx: Int = 2048
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openInputStream(context, uriString)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return@withContext null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

            var sampleSize = 1
            while (
                (bounds.outWidth / sampleSize) > maxDimensionPx ||
                (bounds.outHeight / sampleSize) > maxDimensionPx
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            openInputStream(context, uriString)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.getOrNull()
    }

    fun resolvePlayableMediaUri(context: Context, uriString: String): Uri {
        val parsed = Uri.parse(uriString)
        return if (parsed.scheme.equals("file", ignoreCase = true) && !parsed.path.isNullOrBlank()) {
            runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(parsed.path!!)
                )
            }.getOrDefault(parsed)
        } else {
            parsed
        }
    }

    fun shareFile(context: Context, uriString: String, mimeType: String, fileName: String): Boolean {
        return runCatching {
            val uri = resolvePlayableMediaUri(context, uriString)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share $fileName").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun deleteEntryFromStorage(context: Context, entry: ExplorerEntry): Boolean {
        if (entry.isDirectory) return false
        val path = entry.filePath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (file.exists() && file.delete()) return true
        }
        val uri = runCatching { Uri.parse(entry.uriString) }.getOrNull() ?: return false
        if (uri.scheme.equals("file", ignoreCase = true) && !uri.path.isNullOrBlank()) {
            val file = File(uri.path!!)
            if (file.exists() && file.delete()) return true
        }
        if (uri.scheme.equals("content", ignoreCase = true)) {
            val deletedByDoc = runCatching {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            }.getOrDefault(false)
            if (deletedByDoc) return true
            val rows = runCatching {
                context.contentResolver.delete(uri, null, null)
            }.getOrDefault(0)
            if (rows > 0) return true
        }
        return false
    }

    private fun openParcelFileDescriptor(context: Context, uriString: String): ParcelFileDescriptor? {
        val uri = Uri.parse(uriString)
        if (uri.scheme.equals("file", ignoreCase = true) || uriString.startsWith("/")) {
            val path = uri.path ?: uriString
            val file = File(path)
            if (!file.exists()) return null
            return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        return context.contentResolver.openFileDescriptor(uri, "r")
    }

    private fun openInputStream(context: Context, uriString: String): InputStream? {
        val uri = Uri.parse(uriString)
        if (uri.scheme.equals("file", ignoreCase = true) || uriString.startsWith("/")) {
            val path = uri.path ?: uriString
            val file = File(path)
            if (!file.exists()) return null
            return file.inputStream()
        }
        return context.contentResolver.openInputStream(uri)
    }

    private fun readBoundedUtf8(
        context: Context,
        uriString: String,
        maxBytes: Int
    ): Pair<String, Boolean>? {
        val stream = openInputStream(context, uriString) ?: return null
        return stream.use { input ->
            val chunk = ByteArray(8192)
            val buffer = java.io.ByteArrayOutputStream()
            var total = 0
            var truncated = false
            while (true) {
                val remaining = maxBytes - total
                if (remaining <= 0) {
                    if (input.read() != -1) truncated = true
                    break
                }
                val toRead = minOf(chunk.size, remaining)
                val read = input.read(chunk, 0, toRead)
                if (read == -1) break
                buffer.write(chunk, 0, read)
                total += read
            }
            buffer.toString("UTF-8") to truncated
        }
    }
}
