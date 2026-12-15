package com.mdj.minibrowser.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.view.GestureDetector
import android.view.MotionEvent
import android.webkit.WebSettings
import android.webkit.WebView
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mdj.minibrowser.domain.InternalFilePreviewState
import com.mdj.minibrowser.domain.InternalFileViewerKind
import com.mdj.minibrowser.domain.MediaSeekPolicy
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.MdjAmbientBackdrop
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors
import com.mdj.minibrowser.webview.MdjFileExplorerHelper

@Composable
fun InternalFileViewerDialog(
    preview: InternalFilePreviewState,
    onOpenExternally: () -> Unit,
    onShareFile: () -> Unit,
    onOpenContainingFolder: () -> Unit,
    onNotifyMessage: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    val context = LocalContext.current
    val isMediaPreview = preview.viewerKind == InternalFileViewerKind.MEDIA &&
        !preview.isLoading &&
        preview.errorMessage == null
    var isMediaFullscreen by remember(preview.uriString) { mutableStateOf(false) }
    var isMediaLandscape by remember(preview.uriString) { mutableStateOf(false) }

    if (isMediaFullscreen && isMediaPreview) {
        BackHandler {
            isMediaFullscreen = false
            isMediaLandscape = false
        }
        ImmersiveVideoSystemUiEffect(
            enabled = true,
            forceLandscape = isMediaLandscape
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(if (isMediaFullscreen && isMediaPreview) Modifier.background(Color.Black) else Modifier)
            .testTag("internal_file_viewer")
    ) {
        if (!(isMediaFullscreen && isMediaPreview)) {
            MdjAmbientBackdrop()
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isMediaFullscreen && isMediaPreview) {
                        Modifier
                    } else {
                        Modifier
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    }
                )
        ) {
            if (!(isMediaFullscreen && isMediaPreview)) {
                // Top Viewer Header Bar
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(22.dp),
                    strong = true,
                    elevation = 10.dp
                ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlassIconButton(
                        onClick = onDismiss,
                        testTag = "viewer_close_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close file viewer",
                            tint = glass.textPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = preview.fileName,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = glass.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${preview.viewerKind.label} • ${MdjFileExplorerHelper.formatFileSize(preview.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    GlassIconButton(
                        onClick = onOpenContainingFolder,
                        testTag = "viewer_open_folder_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Open containing folder",
                            tint = glass.accent
                        )
                    }
                    GlassIconButton(
                        onClick = onShareFile,
                        testTag = "viewer_share_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share file",
                            tint = glass.textPrimary
                        )
                    }
                    GlassIconButton(
                        onClick = onOpenExternally,
                        testTag = "viewer_top_external_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open with external app",
                            tint = glass.textPrimary
                        )
                    }
                }
            }
            }

            // Main Viewer Viewport
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (isMediaFullscreen && isMediaPreview) {
                            Modifier
                        } else {
                            Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        }
                    )
            ) {
                when {
                    preview.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = glass.accent)
                                Text(
                                    text = "Opening ${preview.fileName}…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = glass.textSecondary
                                )
                            }
                        }
                    }
                    preview.errorMessage != null || preview.viewerKind == InternalFileViewerKind.UNSUPPORTED -> {
                        UnsupportedOrErrorViewerCard(
                            preview = preview,
                            onOpenExternally = onOpenExternally,
                            onShareFile = onShareFile,
                            onOpenContainingFolder = onOpenContainingFolder
                        )
                    }
                    preview.viewerKind == InternalFileViewerKind.PDF -> {
                        PdfInternalViewer(
                            context = context,
                            preview = preview
                        )
                    }
                    preview.viewerKind == InternalFileViewerKind.HTML -> {
                        HtmlInternalViewer(
                            preview = preview,
                            onCopyText = {
                                copyTextToClipboard(context, preview.fileName, preview.textContent.orEmpty())
                                onNotifyMessage("HTML source copied to clipboard")
                            }
                        )
                    }
                    preview.viewerKind == InternalFileViewerKind.IMAGE -> {
                        ImageInternalViewer(
                            context = context,
                            preview = preview
                        )
                    }
                    preview.viewerKind == InternalFileViewerKind.TEXT -> {
                        TextInternalViewer(
                            preview = preview,
                            onCopyText = {
                                copyTextToClipboard(context, preview.fileName, preview.textContent.orEmpty())
                                onNotifyMessage("Copied document text to clipboard")
                            }
                        )
                    }
                    preview.viewerKind == InternalFileViewerKind.MEDIA -> {
                        MediaInternalViewer(
                            context = context,
                            preview = preview,
                            isFullscreen = isMediaFullscreen,
                            isLandscape = isMediaLandscape,
                            onToggleFullscreen = {
                                val next = !isMediaFullscreen
                                isMediaFullscreen = next
                                if (!next) isMediaLandscape = false
                            },
                            onToggleLandscape = { isMediaLandscape = !isMediaLandscape },
                            onOpenExternally = onOpenExternally
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfInternalViewer(
    context: Context,
    preview: InternalFilePreviewState
) {
    val glass = LocalMdjGlassColors.current
    var currentPage by remember(preview.uriString) { mutableIntStateOf(0) }
    var zoomScale by remember(preview.uriString) { mutableFloatStateOf(1f) }
    var pageBitmap by remember(preview.uriString, currentPage) { mutableStateOf<Bitmap?>(null) }
    var rendering by remember(preview.uriString, currentPage) { mutableStateOf(true) }

    LaunchedEffect(preview.uriString, currentPage, zoomScale) {
        rendering = true
        val targetWidth = (1080 * zoomScale.coerceIn(1f, 2f)).toInt()
        pageBitmap = MdjFileExplorerHelper.renderPdfPageBitmap(
            context = context,
            uriString = preview.uriString,
            pageIndex = currentPage,
            targetWidthPx = targetWidth
        )
        rendering = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("viewer_pdf_container")
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(22.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = pageBitmap
                when {
                    rendering && bmp == null -> {
                        CircularProgressIndicator(color = glass.accent)
                    }
                    bmp != null -> {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF page ${currentPage + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer(
                                    scaleX = zoomScale,
                                    scaleY = zoomScale
                                )
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                    else -> {
                        Text(
                            text = "Unable to render PDF page ${currentPage + 1}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.textSecondary
                        )
                    }
                }
            }
        }

        // Bottom PDF Page & Zoom Bar
        GlassSurface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            shape = RoundedCornerShape(24.dp),
            strong = true,
            elevation = 12.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                GlassIconButton(
                    onClick = { if (currentPage > 0) currentPage-- },
                    enabled = currentPage > 0,
                    testTag = "viewer_pdf_prev_button"
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Previous page",
                        tint = if (currentPage > 0) glass.textPrimary else glass.textSecondary.copy(alpha = 0.4f)
                    )
                }
                Text(
                    text = "Page ${currentPage + 1} / ${preview.pdfPageCount.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = glass.textPrimary,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                GlassIconButton(
                    onClick = {
                        if (currentPage < preview.pdfPageCount - 1) currentPage++
                    },
                    enabled = currentPage < preview.pdfPageCount - 1,
                    testTag = "viewer_pdf_next_button"
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = "Next page",
                        tint = if (currentPage < preview.pdfPageCount - 1) {
                            glass.textPrimary
                        } else {
                            glass.textSecondary.copy(alpha = 0.4f)
                        }
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                GlassIconButton(
                    onClick = { zoomScale = (zoomScale - 0.25f).coerceAtLeast(1f) }
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.ZoomOut,
                        contentDescription = "Zoom out",
                        tint = glass.textSecondary
                    )
                }
                GlassIconButton(
                    onClick = { zoomScale = (zoomScale + 0.25f).coerceAtMost(2.5f) }
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.ZoomIn,
                        contentDescription = "Zoom in",
                        tint = glass.accent
                    )
                }
            }
        }
    }
}

@Composable
private fun HtmlInternalViewer(
    preview: InternalFilePreviewState,
    onCopyText: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var showRawSource by remember(preview.uriString) { mutableStateOf(false) }
    val htmlText = preview.htmlContent.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("viewer_html_container"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (!showRawSource) glass.accent.copy(alpha = 0.2f) else glass.glassSurface.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, if (!showRawSource) glass.accent else glass.glassBorder),
                    onClick = { showRawSource = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "Rendered View",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (!showRawSource) glass.accent else glass.textPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (showRawSource) glass.accent.copy(alpha = 0.2f) else glass.glassSurface.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, if (showRawSource) glass.accent else glass.glassBorder),
                    onClick = { showRawSource = true },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("viewer_html_source_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = if (showRawSource) glass.accent else glass.textSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "HTML Source",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (showRawSource) glass.accent else glass.textPrimary
                        )
                    }
                }
            }
            TextButton(onClick = onCopyText) {
                MdjGlossyIcon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy")
            }
        }

        GlassSurface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = RoundedCornerShape(22.dp)
        ) {
            if (showRawSource) {
                SelectionContainer {
                    Text(
                        text = htmlText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = glass.textPrimary,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    )
                }
            } else {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(22.dp)),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.apply {
                                javaScriptEnabled = false
                                domStorageEnabled = false
                                allowFileAccess = false
                                allowContentAccess = false
                                @Suppress("DEPRECATION")
                                allowFileAccessFromFileURLs = false
                                @Suppress("DEPRECATION")
                                allowUniversalAccessFromFileURLs = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                builtInZoomControls = true
                                displayZoomControls = false
                                useWideViewPort = true
                                loadWithOverviewMode = true
                            }
                        }
                    },
                    update = { wv ->
                        val tagKey = "${preview.uriString}:${htmlText.hashCode()}"
                        if (wv.tag != tagKey) {
                            wv.tag = tagKey
                            wv.loadDataWithBaseURL(
                                "about:blank",
                                htmlText,
                                preview.mimeType.ifBlank { "text/html" },
                                "UTF-8",
                                null
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ImageInternalViewer(
    context: Context,
    preview: InternalFilePreviewState
) {
    val glass = LocalMdjGlassColors.current
    var bitmap by remember(preview.uriString) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(preview.uriString) { mutableStateOf(true) }
    var scale by remember(preview.uriString) { mutableFloatStateOf(1f) }
    var offset by remember(preview.uriString) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(preview.uriString) {
        loading = true
        bitmap = MdjFileExplorerHelper.decodeSampledImageBitmap(context, preview.uriString)
        loading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("viewer_image_container")
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(22.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val nextScale = (scale * zoom).coerceIn(1f, 4f)
                            scale = nextScale
                            offset = if (nextScale > 1f) {
                                offset + pan
                            } else {
                                Offset.Zero
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = bitmap
                when {
                    loading -> CircularProgressIndicator(color = glass.accent)
                    bmp != null -> {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = preview.fileName,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp)
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offset.x,
                                    translationY = offset.y
                                )
                        )
                    }
                    else -> {
                        Text(
                            text = "Unable to decode image file",
                            style = MaterialTheme.typography.bodyMedium,
                            color = glass.textSecondary
                        )
                    }
                }
            }
        }

        GlassSurface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
            shape = RoundedCornerShape(22.dp),
            strong = true
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassIconButton(onClick = {
                    scale = (scale - 0.5f).coerceAtLeast(1f)
                    if (scale == 1f) offset = Offset.Zero
                }) {
                    MdjGlossyIcon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out", tint = glass.textSecondary)
                }
                Text(
                    text = "${(scale * 100).toInt()}%",
                    style = MaterialTheme.typography.labelLarge,
                    color = glass.textPrimary
                )
                GlassIconButton(onClick = {
                    scale = (scale + 0.5f).coerceAtMost(4f)
                }) {
                    MdjGlossyIcon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in", tint = glass.accent)
                }
                if (scale != 1f) {
                    TextButton(onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    }) {
                        Text("Reset", color = glass.accent)
                    }
                }
            }
        }
    }
}

@Composable
private fun TextInternalViewer(
    preview: InternalFilePreviewState,
    onCopyText: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var wrapLines by remember { mutableStateOf(true) }
    val textBody = preview.textContent.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("viewer_text_container"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (wrapLines) glass.accent.copy(alpha = 0.2f) else glass.glassSurface.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, if (wrapLines) glass.accent else glass.glassBorder),
                    onClick = { wrapLines = !wrapLines },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = if (wrapLines) "Wrap: On" else "Wrap: Off",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (wrapLines) glass.accent else glass.textPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
                if (preview.isTruncatedText) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = glass.warningBadge.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "Preview truncated at 512 KB",
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.warningBadge,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            TextButton(onClick = onCopyText) {
                MdjGlossyIcon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Copy All")
            }
        }

        GlassSurface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = RoundedCornerShape(22.dp)
        ) {
            val scrollMod = if (wrapLines) {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp)
            } else {
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(14.dp)
            }
            SelectionContainer {
                Text(
                    text = textBody.ifEmpty { "(Empty file)" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = if (textBody.isEmpty()) glass.textSecondary else glass.textPrimary,
                    softWrap = wrapLines,
                    modifier = scrollMod
                )
            }
        }
    }
}

@Composable
private fun MediaInternalViewer(
    context: Context,
    preview: InternalFilePreviewState,
    isFullscreen: Boolean,
    isLandscape: Boolean,
    onToggleFullscreen: () -> Unit,
    onToggleLandscape: () -> Unit,
    onOpenExternally: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var playbackError by remember(preview.uriString) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("viewer_media_container"),
        verticalArrangement = if (isFullscreen) Arrangement.Top else Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (playbackError) {
            UnsupportedOrErrorViewerCard(
                preview = preview.copy(
                    errorMessage = "Device media player could not decode this format internally."
                ),
                onOpenExternally = onOpenExternally,
                onShareFile = {},
                onOpenContainingFolder = {}
            )
        } else {
            val isAudio = preview.mimeType.startsWith("audio/")
            var seekHudDelta by remember(preview.uriString) { mutableStateOf<Int?>(null) }
            var seekHudNonce by remember(preview.uriString) { mutableLongStateOf(0L) }
            val playerFrameModifier = if (isFullscreen) {
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color.Black)
            } else {
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.Black)
            }

            Box(
                modifier = playerFrameModifier,
                contentAlignment = Alignment.Center
            ) {
                if (isAudio) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        GlossyFeatureBadge(
                            icon = Icons.Rounded.AudioFile,
                            accentColor = glass.accent,
                            contentDescription = null,
                            size = 76.dp,
                            iconSize = 40.dp,
                            shape = CircleShape
                        )
                        Text(
                            text = preview.fileName,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        VideoView(ctx).apply {
                            val controller = MediaController(ctx)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setOnErrorListener { _, _, _ ->
                                playbackError = true
                                true
                            }
                            setOnPreparedListener { start() }
                            val gestureDetector = GestureDetector(
                                ctx,
                                object : GestureDetector.SimpleOnGestureListener() {
                                    override fun onDown(e: MotionEvent): Boolean = true

                                    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                                        if (controller.isShowing) {
                                            controller.hide()
                                        } else {
                                            controller.show()
                                        }
                                        return true
                                    }

                                    override fun onDoubleTap(e: MotionEvent): Boolean {
                                        val deltaSeconds = seekVideoViewOnDoubleTap(
                                            videoView = this@apply,
                                            tapX = e.x,
                                            viewWidth = width.toFloat()
                                        )
                                        if (deltaSeconds != null) {
                                            seekHudDelta = deltaSeconds
                                            seekHudNonce = System.nanoTime()
                                            return true
                                        }
                                        return false
                                    }
                                }
                            )
                            setOnTouchListener { _, event ->
                                gestureDetector.onTouchEvent(event)
                            }
                            setVideoURI(MdjFileExplorerHelper.resolvePlayableMediaUri(context, preview.uriString))
                        }
                    }
                )

                MediaSeekFeedbackOverlay(
                    deltaSeconds = seekHudDelta,
                    nonce = seekHudNonce,
                    onTimeout = { seekHudDelta = null }
                )

                if (!isAudio) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .then(if (isFullscreen) Modifier.displayCutoutPadding() else Modifier)
                            .padding(10.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = Color.Black.copy(alpha = 0.56f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isFullscreen) {
                                androidx.compose.material3.IconButton(
                                    onClick = onToggleLandscape,
                                    modifier = Modifier.testTag("viewer_media_rotate_button")
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.ScreenRotation,
                                        contentDescription = if (isLandscape) "Restore rotation" else "Rotate to landscape",
                                        tint = Color.White
                                    )
                                }
                            }
                            androidx.compose.material3.IconButton(
                                onClick = onToggleFullscreen,
                                modifier = Modifier.testTag(
                                    if (isFullscreen) {
                                        "viewer_media_exit_fullscreen_button"
                                    } else {
                                        "viewer_media_fullscreen_button"
                                    }
                                )
                            ) {
                                MdjGlossyIcon(
                                    imageVector = if (isFullscreen) {
                                        Icons.Rounded.FullscreenExit
                                    } else {
                                        Icons.Rounded.Fullscreen
                                    },
                                    contentDescription = if (isFullscreen) {
                                        "Exit full screen"
                                    } else {
                                        "Full screen"
                                    },
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }
            }

            if (!isFullscreen) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isAudio) {
                        Button(
                            onClick = onToggleFullscreen,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = glass.accent,
                                contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                            ),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Fullscreen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Full Screen")
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenExternally,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Open in External Player")
                    }
                }
            }
        }
    }
}

internal fun seekVideoViewOnDoubleTap(
    videoView: VideoView,
    tapX: Float,
    viewWidth: Float
): Int? {
    if (!videoView.isPlaying) return null
    val deltaSeconds = MediaSeekPolicy.resolveSeekDeltaSeconds(tapX, viewWidth)
    if (deltaSeconds == 0) return null
    val targetMs = MediaSeekPolicy.computeTargetPositionMs(
        currentPositionMs = videoView.currentPosition,
        durationMs = videoView.duration,
        deltaMs = deltaSeconds * 1_000
    )
    videoView.seekTo(targetMs)
    return deltaSeconds
}

@Composable
private fun UnsupportedOrErrorViewerCard(
    preview: InternalFilePreviewState,
    onOpenExternally: () -> Unit,
    onShareFile: () -> Unit,
    onOpenContainingFolder: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
            .testTag("viewer_unsupported_card"),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 480.dp),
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
                    icon = when (preview.viewerKind) {
                        InternalFileViewerKind.PDF -> Icons.Rounded.PictureAsPdf
                        InternalFileViewerKind.IMAGE -> Icons.Rounded.Image
                        InternalFileViewerKind.TEXT, InternalFileViewerKind.HTML -> Icons.Rounded.Description
                        else -> Icons.Rounded.InsertDriveFile
                    },
                    accentColor = glass.accent,
                    contentDescription = null,
                    size = 64.dp,
                    iconSize = 32.dp,
                    shape = CircleShape
                )
                Text(
                    text = preview.fileName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = glass.textPrimary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = preview.errorMessage
                        ?: "MDJ Mini Browser cannot display this file format (${preview.mimeType}) internally. Open it using a compatible Android app.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.textSecondary,
                    textAlign = TextAlign.Center
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = glass.glassSurface.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, glass.glassBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Type: ${preview.mimeType}",
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.textPrimary
                        )
                        Text(
                            text = "Size: ${MdjFileExplorerHelper.formatFileSize(preview.sizeBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.textSecondary
                        )
                        Text(
                            text = "Saved in: ${preview.folderLabel} • ${MdjFileExplorerHelper.formatDownloadDate(preview.downloadedAt)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.textSecondary
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onOpenExternally,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("viewer_open_external_button")
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open with External App", fontWeight = FontWeight.SemiBold)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onShareFile,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share")
                    }
                    OutlinedButton(
                        onClick = onOpenContainingFolder,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Open Folder")
                    }
                }
            }
        }
    }
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
