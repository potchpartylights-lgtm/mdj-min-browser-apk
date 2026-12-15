package com.mdj.minibrowser.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Html
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.data.local.DownloadRecordEntity
import com.mdj.minibrowser.data.preferences.DownloadPreferences
import com.mdj.minibrowser.domain.DownloadMode
import com.mdj.minibrowser.domain.DownloadTransferState
import com.mdj.minibrowser.domain.DownloadTransferStatus
import com.mdj.minibrowser.domain.ExplorerEntry
import com.mdj.minibrowser.domain.ExplorerLocationShortcut
import com.mdj.minibrowser.domain.FileExplorerSection
import com.mdj.minibrowser.domain.FileExplorerSortOrder
import com.mdj.minibrowser.domain.FileExplorerUiState
import com.mdj.minibrowser.domain.InternalFileViewerKind
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.MdjAmbientBackdrop
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors
import com.mdj.minibrowser.webview.MdjFileExplorerHelper

@Composable
fun FileExplorerOverlay(
    explorerState: FileExplorerUiState,
    downloadRecords: List<DownloadRecordEntity>,
    activeTransfers: List<DownloadTransferState>,
    downloadPreferences: DownloadPreferences = DownloadPreferences(),
    onSwitchSection: (FileExplorerSection) -> Unit,
    onSelectLocationShortcut: (ExplorerLocationShortcut) -> Unit,
    onNavigateUp: () -> Unit,
    onRefresh: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onCycleSortOrder: (FileExplorerSortOrder) -> Unit,
    onToggleSelectionMode: () -> Unit,
    onToggleEntrySelection: (String) -> Unit,
    onOpenEntry: (ExplorerEntry) -> Unit,
    onOpenEntryExternally: (ExplorerEntry) -> Unit,
    onOpenContainingFolder: (ExplorerEntry) -> Unit,
    onShareEntry: (ExplorerEntry) -> Unit,
    onDeleteEntries: (List<ExplorerEntry>) -> Unit,
    onRedownloadEntry: (ExplorerEntry) -> Unit = {},
    onCopySourceUrl: (String) -> Unit = {},
    onAddManualDownload: (url: String, customFileName: String) -> Boolean = { _, _ -> false },
    onOpenTransferInApp: (DownloadTransferState) -> Unit,
    onOpenTransferFolder: (DownloadTransferState) -> Unit,
    onPauseTransfer: (String) -> Unit = {},
    onResumeTransfer: (String) -> Unit = {},
    onCancelTransfer: (String) -> Unit = {},
    onSaveAsTransfer: (String) -> Unit = {},
    onRetryTransfer: (String) -> Unit,
    onDismissTransfer: (String) -> Unit,
    onClearFinishedTransfers: () -> Unit = {},
    onClearDownloadHistory: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onOpenSystemDownloadsFallback: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    var confirmClearDownloads by remember { mutableStateOf(false) }
    var showAddDownloadDialog by remember { mutableStateOf(false) }
    var pendingDeleteEntries by remember { mutableStateOf<List<ExplorerEntry>?>(null) }

    val inProgressCount = remember(activeTransfers) {
        activeTransfers.count { it.status.isInQueue }
    }
    val hasFinishedTransfers = remember(activeTransfers) {
        activeTransfers.any { !it.status.isInQueue }
    }

    val mergedDownloadEntries = remember(
        downloadRecords,
        explorerState.deviceDownloadEntries,
        explorerState.sortOrder,
        explorerState.searchQuery
    ) {
        val fromRecords = downloadRecords.map { rec ->
            ExplorerEntry(
                id = "rec_${rec.id}",
                name = rec.fileName,
                isDirectory = false,
                uriString = rec.fileUriString,
                filePath = if (rec.fileUriString.startsWith("file://")) {
                    android.net.Uri.parse(rec.fileUriString).path
                } else {
                    null
                },
                mimeType = rec.mimeType,
                sizeBytes = rec.sizeBytes,
                modifiedAt = rec.downloadedAt,
                folderLabel = rec.folderLabel,
                folderPathOrUri = rec.folderPath,
                sourceUrl = rec.sourceUrl,
                recordId = rec.id
            )
        }
        val knownUris = fromRecords.map { it.uriString }.toSet()
        val extraDeviceFiles = explorerState.deviceDownloadEntries.filter {
            it.uriString !in knownUris
        }
        MdjFileExplorerHelper.sortAndFilterEntries(
            entries = fromRecords + extraDeviceFiles,
            sortOrder = explorerState.sortOrder,
            query = explorerState.searchQuery
        )
    }

    val visibleFolderEntries = remember(
        explorerState.folderEntries,
        explorerState.sortOrder,
        explorerState.searchQuery
    ) {
        MdjFileExplorerHelper.sortAndFilterEntries(
            entries = explorerState.folderEntries,
            sortOrder = explorerState.sortOrder,
            query = explorerState.searchQuery
        )
    }

    val activeDisplayedEntries = if (explorerState.activeSection == FileExplorerSection.DOWNLOADS) {
        mergedDownloadEntries
    } else {
        visibleFolderEntries
    }
    val selectedEntries = remember(activeDisplayedEntries, explorerState.selectedEntryIds) {
        activeDisplayedEntries.filter { it.id in explorerState.selectedEntryIds }
    }

    if (confirmClearDownloads) {
        AlertDialog(
            onDismissRequest = { confirmClearDownloads = false },
            title = { Text("Clear download history list?") },
            text = {
                Text("Removes tracked entries from MDJ's Downloads list. Files already saved on your storage remain intact in Browse Folders.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearDownloads = false
                        onClearDownloadHistory()
                    }
                ) {
                    Text("Clear List", color = glass.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearDownloads = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    pendingDeleteEntries?.let { targets ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntries = null },
            title = {
                Text(
                    if (targets.size == 1) "Delete ${targets.first().name}?" else "Delete ${targets.size} files?"
                )
            },
            text = {
                Text("Deletes the selected item(s) from storage and MDJ's Downloads list.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteEntries = null
                        onDeleteEntries(targets)
                    }
                ) {
                    Text("Delete", color = glass.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteEntries = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("downloads_explorer_overlay")
    ) {
        MdjAmbientBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    GlossyFeatureBadge(
                        icon = if (explorerState.activeSection == FileExplorerSection.DOWNLOADS) {
                            Icons.Rounded.Download
                        } else {
                            Icons.Rounded.FolderOpen
                        },
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 40.dp,
                        iconSize = 21.dp,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Column {
                        Text(
                            text = if (explorerState.activeSection == FileExplorerSection.DOWNLOADS) {
                                "Download Manager"
                            } else {
                                "MDJ File Explorer"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = glass.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (explorerState.activeSection == FileExplorerSection.DOWNLOADS) {
                                val activePart = if (inProgressCount > 0) "$inProgressCount active • " else ""
                                "$activePart${mergedDownloadEntries.size} saved file(s)"
                            } else {
                                "${explorerState.currentLocationLabel} • ${visibleFolderEntries.size} item(s)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = { showAddDownloadDialog = true },
                            testTag = "explorer_add_download_button"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "New URL download",
                                tint = glass.accent
                            )
                        }
                    }
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = onToggleSelectionMode,
                            testTag = "explorer_select_mode_button"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Checklist,
                                contentDescription = "Toggle multi-select",
                                tint = if (explorerState.selectionMode) glass.accent else glass.textPrimary
                            )
                        }
                    }
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = onRefresh,
                            testTag = "explorer_refresh_button"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh files",
                                tint = glass.textPrimary
                            )
                        }
                    }
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = onDismiss,
                            testTag = "dismiss_downloads_explorer"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close download manager",
                                tint = glass.textPrimary
                            )
                        }
                    }
                }
            }

            // Section Toggle: Downloads vs Browse Folders
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExplorerSectionTab(
                    label = "Downloads",
                    icon = Icons.Rounded.Download,
                    selected = explorerState.activeSection == FileExplorerSection.DOWNLOADS,
                    onClick = { onSwitchSection(FileExplorerSection.DOWNLOADS) },
                    testTag = "explorer_tab_downloads",
                    modifier = Modifier.weight(1f)
                )
                ExplorerSectionTab(
                    label = "Browse Folders",
                    icon = Icons.Rounded.Folder,
                    selected = explorerState.activeSection == FileExplorerSection.FOLDERS,
                    onClick = { onSwitchSection(FileExplorerSection.FOLDERS) },
                    testTag = "explorer_tab_folders",
                    modifier = Modifier.weight(1f)
                )
            }

            // Search & Sort Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassSurface(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    elevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = glass.textSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (explorerState.searchQuery.isEmpty()) {
                                Text(
                                    text = "Search files or folders",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = glass.textSecondary
                                )
                            }
                            BasicTextField(
                                value = explorerState.searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = glass.textPrimary),
                                cursorBrush = SolidColor(glass.accent),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("explorer_search_input")
                            )
                        }
                        if (explorerState.searchQuery.isNotEmpty()) {
                            GlassIconButton(onClick = { onSearchQueryChange("") }) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear filter",
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                val nextSort = when (explorerState.sortOrder) {
                    FileExplorerSortOrder.DATE_DESC -> FileExplorerSortOrder.NAME_ASC
                    FileExplorerSortOrder.NAME_ASC -> FileExplorerSortOrder.SIZE_DESC
                    FileExplorerSortOrder.SIZE_DESC -> FileExplorerSortOrder.DATE_DESC
                }
                GlassSurface(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    elevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onCycleSortOrder(nextSort) }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("explorer_sort_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = "Sort order",
                            tint = glass.accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = explorerState.sortOrder.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.textPrimary
                        )
                    }
                }
            }

            // Download Manager Destination & Quick Action Strip
            if (explorerState.activeSection == FileExplorerSection.DOWNLOADS) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("download_manager_status_strip"),
                    shape = RoundedCornerShape(16.dp),
                    elevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(onClick = onOpenStorageSettings)
                                .padding(vertical = 2.dp)
                        ) {
                            val destinationText = when (downloadPreferences.mode) {
                                DownloadMode.ASK_FILE_PICKER -> "Ask where to save"
                                DownloadMode.SYSTEM_DOWNLOADS -> "Downloads folder"
                                DownloadMode.CUSTOM_FOLDER ->
                                    downloadPreferences.customFolderLabel?.takeIf { it.isNotBlank() }
                                        ?: "Custom folder"
                            }
                            Text(
                                text = "Save to: $destinationText",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = glass.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (activeTransfers.isNotEmpty()) {
                                    "$inProgressCount running • ${activeTransfers.size - inProgressCount} recent"
                                } else {
                                    "Tap to change download destination"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (hasFinishedTransfers) {
                                TextButton(
                                    onClick = onClearFinishedTransfers,
                                    modifier = Modifier.testTag("download_manager_clear_queue")
                                ) {
                                    Text("Clear Queue", color = glass.textSecondary)
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = glass.accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.5f)),
                                onClick = { showAddDownloadDialog = true },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        tint = glass.accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Add URL",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = glass.accent
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Folder Browser Navigation & Quick Volume Shortcuts
            if (explorerState.activeSection == FileExplorerSection.FOLDERS) {
                if (explorerState.locationShortcuts.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        explorerState.locationShortcuts.forEach { shortcut ->
                            val selected = explorerState.rootLocationPathOrUri == shortcut.pathOrUri ||
                                explorerState.currentLocationPathOrUri == shortcut.pathOrUri
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    glass.accent.copy(alpha = 0.2f)
                                } else {
                                    glass.glassSurface.copy(alpha = 0.45f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) glass.accent else glass.glassBorder
                                ),
                                onClick = { onSelectLocationShortcut(shortcut) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("explorer_shortcut_${shortcut.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = when {
                                            shortcut.isSdCard -> Icons.Rounded.SdCard
                                            shortcut.id == "device_downloads" -> Icons.Rounded.Download
                                            else -> Icons.Rounded.PhoneAndroid
                                        },
                                        contentDescription = null,
                                        tint = if (selected) glass.accent else glass.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = shortcut.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) glass.accent else glass.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                // Breadcrumb + Up Bar
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    elevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassIconButton(
                            onClick = onNavigateUp,
                            enabled = explorerState.canNavigateUp,
                            testTag = "explorer_up_button"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Up to parent folder",
                                tint = if (explorerState.canNavigateUp) {
                                    glass.accent
                                } else {
                                    glass.textSecondary.copy(alpha = 0.35f)
                                }
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = explorerState.currentLocationLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = glass.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("explorer_current_location_label")
                            )
                            val subtitlePath = if (explorerState.currentLocationPathOrUri == MdjFileExplorerHelper.MEDIASTORE_DOWNLOADS_LOCATION) {
                                "System & Browser Downloads"
                            } else {
                                explorerState.currentLocationPathOrUri
                            }
                            Text(
                                text = subtitlePath,
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Multi-select Bar
            if (explorerState.selectionMode) {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    strong = true
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${selectedEntries.size} selected",
                            style = MaterialTheme.typography.titleSmall,
                            color = glass.accent
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            val singleFile = selectedEntries.singleOrNull { !it.isDirectory }
                            if (singleFile != null) {
                                TextButton(onClick = { onOpenEntry(singleFile) }) {
                                    Text("Open", color = glass.accent)
                                }
                                TextButton(onClick = { onShareEntry(singleFile) }) {
                                    Text("Share", color = glass.textPrimary)
                                }
                            }
                            if (selectedEntries.any { !it.isDirectory }) {
                                TextButton(
                                    onClick = {
                                        pendingDeleteEntries = selectedEntries.filter { !it.isDirectory }
                                    },
                                    modifier = Modifier.testTag("explorer_delete_selected_button")
                                ) {
                                    Text("Delete", color = glass.danger)
                                }
                            }
                            TextButton(onClick = onToggleSelectionMode) {
                                Text("Done", color = glass.textSecondary)
                            }
                        }
                    }
                }
            }

            // Main Listing
            Box(modifier = Modifier.weight(1f)) {
                when {
                    explorerState.activeSection == FileExplorerSection.FOLDERS && explorerState.isLoadingFolder -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = glass.accent)
                        }
                    }
                    explorerState.activeSection == FileExplorerSection.FOLDERS &&
                        !explorerState.folderErrorMessage.isNullOrBlank() &&
                        visibleFolderEntries.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = explorerState.folderErrorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = glass.textSecondary
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onOpenStorageSettings,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = glass.accent,
                                    contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                                )
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.Storage,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Storage & SD Card Permissions")
                            }
                        }
                    }
                    activeDisplayedEntries.isEmpty() &&
                        (explorerState.activeSection != FileExplorerSection.DOWNLOADS || activeTransfers.isEmpty()) -> {
                        EmptyOverlayState(
                            icon = if (explorerState.activeSection == FileExplorerSection.DOWNLOADS) {
                                Icons.Rounded.Download
                            } else {
                                Icons.Rounded.FolderOpen
                            },
                            title = if (explorerState.searchQuery.isNotBlank()) {
                                "No Matching Files"
                            } else if (explorerState.activeSection == FileExplorerSection.DOWNLOADS) {
                                "No Downloads Yet"
                            } else {
                                "Empty Folder"
                            },
                            subtitle = if (explorerState.searchQuery.isNotBlank()) {
                                "Try clearing your search filter."
                            } else if (explorerState.activeSection == FileExplorerSection.DOWNLOADS) {
                                "Downloaded PDF, HTML, image, text, and document files appear here so you can open them inside MDJ."
                            } else {
                                "No visible subfolders or files in this folder."
                            }
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("explorer_entries_list"),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 12.dp)
                        ) {
                            if (explorerState.activeSection == FileExplorerSection.DOWNLOADS && activeTransfers.isNotEmpty()) {
                                items(activeTransfers, key = { "tx_${it.id}" }) { transfer ->
                                    TransferExplorerCard(
                                        transfer = transfer,
                                        onOpenInApp = { onOpenTransferInApp(transfer) },
                                        onOpenFolder = { onOpenTransferFolder(transfer) },
                                        onPause = { onPauseTransfer(transfer.id) },
                                        onResume = { onResumeTransfer(transfer.id) },
                                        onCancel = { onCancelTransfer(transfer.id) },
                                        onSaveAs = { onSaveAsTransfer(transfer.id) },
                                        onRetry = { onRetryTransfer(transfer.id) },
                                        onDismiss = { onDismissTransfer(transfer.id) }
                                    )
                                }
                            }

                            items(activeDisplayedEntries, key = { it.id }) { entry ->
                                val isSelected = entry.id in explorerState.selectedEntryIds
                                ExplorerEntryCard(
                                    entry = entry,
                                    selectionMode = explorerState.selectionMode,
                                    isSelected = isSelected,
                                    showFolderButton = explorerState.activeSection == FileExplorerSection.DOWNLOADS,
                                    onClick = {
                                        if (explorerState.selectionMode) {
                                            if (!entry.isDirectory) {
                                                onToggleEntrySelection(entry.id)
                                            }
                                        } else {
                                            onOpenEntry(entry)
                                        }
                                    },
                                    onLongClick = {
                                        if (!entry.isDirectory) {
                                            onToggleEntrySelection(entry.id)
                                        }
                                    },
                                    onOpenFolder = { onOpenContainingFolder(entry) },
                                    onOpenExternal = { onOpenEntryExternally(entry) },
                                    onShare = { onShareEntry(entry) },
                                    onRedownload = { onRedownloadEntry(entry) },
                                    onCopySourceUrl = { url -> onCopySourceUrl(url) },
                                    onDelete = { pendingDeleteEntries = listOf(entry) }
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Footer Controls
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onOpenStorageSettings,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("explorer_storage_settings_button")
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Storage & SD")
                }
                if (explorerState.activeSection == FileExplorerSection.DOWNLOADS && downloadRecords.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { confirmClearDownloads = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("explorer_clear_history_button")
                    ) {
                        Text("Clear List", color = glass.danger)
                    }
                } else {
                    OutlinedButton(
                        onClick = onOpenSystemDownloadsFallback,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("explorer_system_downloads_button")
                    ) {
                        Text("Android Queue")
                    }
                }
            }
        }

        if (showAddDownloadDialog) {
            AddUrlDownloadDialog(
                downloadPreferences = downloadPreferences,
                onStartDownload = { rawUrl, customName ->
                    val started = onAddManualDownload(rawUrl, customName)
                    if (started) {
                        showAddDownloadDialog = false
                    }
                    started
                },
                onDismiss = { showAddDownloadDialog = false }
            )
        }
    }
}

@Composable
private fun ExplorerSectionTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) glass.accent.copy(alpha = 0.22f) else glass.glassSurface.copy(alpha = 0.48f),
        border = BorderStroke(1.dp, if (selected) glass.accent else glass.glassBorder),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MdjGlossyIcon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) glass.accent else glass.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) glass.accent else glass.textPrimary
            )
        }
    }
}

@Composable
private fun TransferExplorerCard(
    transfer: DownloadTransferState,
    onOpenInApp: () -> Unit,
    onOpenFolder: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onSaveAs: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_card_${transfer.id}"),
        shape = RoundedCornerShape(18.dp),
        borderColor = when (transfer.status) {
            DownloadTransferStatus.FAILED -> glass.danger.copy(alpha = 0.65f)
            DownloadTransferStatus.CANCELED -> glass.textSecondary.copy(alpha = 0.45f)
            DownloadTransferStatus.PAUSED,
            DownloadTransferStatus.WAITING_FOR_CONNECTION,
            DownloadTransferStatus.RETRYING -> glass.warningBadge.copy(alpha = 0.65f)
            DownloadTransferStatus.COMPLETED -> glass.secureBadge.copy(alpha = 0.65f)
            DownloadTransferStatus.IN_PROGRESS -> glass.accent.copy(alpha = 0.65f)
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlossyFeatureBadge(
                    icon = when (transfer.status) {
                        DownloadTransferStatus.FAILED -> Icons.Rounded.ErrorOutline
                        DownloadTransferStatus.PAUSED -> Icons.Rounded.Pause
                        DownloadTransferStatus.WAITING_FOR_CONNECTION -> Icons.Rounded.WifiOff
                        DownloadTransferStatus.RETRYING -> Icons.Rounded.Refresh
                        DownloadTransferStatus.CANCELED -> Icons.Rounded.Close
                        else -> Icons.Rounded.Download
                    },
                    accentColor = when (transfer.status) {
                        DownloadTransferStatus.FAILED -> glass.danger
                        DownloadTransferStatus.CANCELED -> glass.textSecondary
                        DownloadTransferStatus.PAUSED,
                        DownloadTransferStatus.WAITING_FOR_CONNECTION,
                        DownloadTransferStatus.RETRYING -> glass.warningBadge
                        DownloadTransferStatus.COMPLETED -> glass.secureBadge
                        DownloadTransferStatus.IN_PROGRESS -> glass.accent
                    },
                    contentDescription = null,
                    size = 36.dp,
                    iconSize = 18.dp,
                    shape = CircleShape
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = transfer.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        color = glass.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when (transfer.status) {
                            DownloadTransferStatus.IN_PROGRESS -> {
                                val pct = transfer.progressFraction?.let { " • ${(it * 100).toInt()}%" }.orEmpty()
                                val sizePart = if (transfer.totalBytes > 0L) {
                                    "${MdjFileExplorerHelper.formatFileSize(transfer.downloadedBytes)} / ${
                                        MdjFileExplorerHelper.formatFileSize(transfer.totalBytes)
                                    }"
                                } else {
                                    MdjFileExplorerHelper.formatFileSize(transfer.downloadedBytes)
                                }
                                val speedPart = if (transfer.speedBytesPerSec > 0L) {
                                    " • ${MdjFileExplorerHelper.formatFileSize(transfer.speedBytesPerSec)}/s"
                                } else {
                                    ""
                                }
                                "Downloading to ${transfer.destinationLabel}$pct • $sizePart$speedPart"
                            }
                            DownloadTransferStatus.WAITING_FOR_CONNECTION -> {
                                val sizePart = if (transfer.downloadedBytes > 0L) {
                                    " • ${MdjFileExplorerHelper.formatFileSize(transfer.downloadedBytes)}"
                                } else {
                                    ""
                                }
                                "Waiting for connection • ${transfer.destinationLabel}$sizePart"
                            }
                            DownloadTransferStatus.RETRYING -> {
                                val attempt = transfer.retryAttempt.coerceAtLeast(1)
                                val pct = transfer.progressFraction?.let { " • ${(it * 100).toInt()}%" }.orEmpty()
                                "Retrying ($attempt/${transfer.maxRetryAttempts}) • ${transfer.destinationLabel}$pct"
                            }
                            DownloadTransferStatus.PAUSED ->
                                "Paused • ${transfer.destinationLabel} • ${MdjFileExplorerHelper.formatFileSize(transfer.downloadedBytes)}"
                            DownloadTransferStatus.CANCELED ->
                                "Canceled • ${transfer.destinationLabel}"
                            DownloadTransferStatus.COMPLETED ->
                                "Completed • ${transfer.destinationLabel} • ${MdjFileExplorerHelper.formatFileSize(transfer.totalBytes)}"
                            DownloadTransferStatus.FAILED ->
                                transfer.errorMessage?.let { "Failed • $it" } ?: "Failed"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = when (transfer.status) {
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
                GlassIconButton(onClick = onDismiss) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = glass.textSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            when (transfer.status) {
                DownloadTransferStatus.IN_PROGRESS,
                DownloadTransferStatus.WAITING_FOR_CONNECTION,
                DownloadTransferStatus.RETRYING -> {
                    val progressTint = if (transfer.status == DownloadTransferStatus.IN_PROGRESS) {
                        glass.accent
                    } else {
                        glass.warningBadge
                    }
                    val frac = transfer.progressFraction
                    if (frac != null && transfer.status == DownloadTransferStatus.IN_PROGRESS) {
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                            color = progressTint
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                            color = progressTint
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onPause,
                            modifier = Modifier.testTag("transfer_pause_${transfer.id}")
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = glass.textPrimary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pause", color = glass.textPrimary)
                        }
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("transfer_cancel_${transfer.id}")
                        ) {
                            Text("Cancel", color = glass.danger, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                DownloadTransferStatus.PAUSED -> {
                    val frac = transfer.progressFraction
                    if (frac != null) {
                        LinearProgressIndicator(
                            progress = { frac },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                            color = glass.warningBadge
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onCancel,
                            modifier = Modifier.testTag("transfer_cancel_${transfer.id}")
                        ) {
                            Text("Cancel", color = glass.danger)
                        }
                        TextButton(
                            onClick = onResume,
                            modifier = Modifier.testTag("transfer_resume_${transfer.id}")
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = glass.accent
                            )
                            Spacer(modifier = Modifier.width(4.dp))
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
                        TextButton(onClick = onOpenFolder) {
                            Text("Open Folder", color = glass.textPrimary)
                        }
                        TextButton(onClick = onOpenInApp) {
                            Text("Open in MDJ", color = glass.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                DownloadTransferStatus.CANCELED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onRetry,
                            modifier = Modifier.testTag("transfer_retry_${transfer.id}")
                        ) {
                            Text("Retry", color = glass.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                DownloadTransferStatus.FAILED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onSaveAs) {
                            Text("Save As", color = glass.textPrimary)
                        }
                        TextButton(
                            onClick = onRetry,
                            modifier = Modifier.testTag("transfer_retry_${transfer.id}")
                        ) {
                            Text("Retry", color = glass.accent, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddUrlDownloadDialog(
    downloadPreferences: DownloadPreferences,
    onStartDownload: (url: String, customFileName: String) -> Boolean,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var urlInput by remember { mutableStateOf("") }
    var fileNameInput by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding()
            .imePadding()
            .padding(20.dp)
            .testTag("add_download_url_dialog"),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(28.dp),
            strong = true,
            elevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlossyFeatureBadge(
                        icon = Icons.Rounded.Download,
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 36.dp,
                        iconSize = 18.dp,
                        shape = CircleShape
                    )
                    Text(
                        text = "New Download",
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.textPrimary
                    )
                }
                Text(
                    text = "Paste a direct file URL (HTTP, HTTPS, or Data URL) to download with MDJ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    label = { Text("Download URL") },
                    placeholder = { Text("https://example.com/file.pdf") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_download_url_input")
                )
                OutlinedTextField(
                    value = fileNameInput,
                    onValueChange = { fileNameInput = it },
                    label = { Text("File name (optional)") },
                    placeholder = { Text("Auto-detect from URL") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("add_download_filename_input")
                )
                val destSummary = when (downloadPreferences.mode) {
                    DownloadMode.ASK_FILE_PICKER -> "You will be asked where to save this file."
                    DownloadMode.SYSTEM_DOWNLOADS -> "Saves directly to Downloads."
                    DownloadMode.CUSTOM_FOLDER ->
                        "Saves to ${downloadPreferences.customFolderLabel ?: "Selected folder"}."
                }
                Text(
                    text = destSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.accent
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("add_download_cancel_button")
                    ) {
                        Text("Cancel", color = glass.textSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onStartDownload(urlInput, fileNameInput) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = glass.accent,
                            contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("add_download_start_button")
                    ) {
                        Text("Download", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ExplorerEntryCard(
    entry: ExplorerEntry,
    selectionMode: Boolean,
    isSelected: Boolean,
    showFolderButton: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onOpenFolder: () -> Unit,
    onOpenExternal: () -> Unit,
    onShare: () -> Unit,
    onRedownload: () -> Unit = {},
    onCopySourceUrl: (String) -> Unit = {},
    onDelete: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var menuExpanded by remember { mutableStateOf(false) }

    val viewerKind = remember(entry.name, entry.mimeType, entry.isDirectory) {
        if (entry.isDirectory) null else MdjFileExplorerHelper.classifyViewerKind(entry.name, entry.mimeType)
    }

    val (entryIcon, iconTint) = when {
        entry.isDirectory -> Icons.Rounded.Folder to glass.accent
        viewerKind == InternalFileViewerKind.PDF -> Icons.Rounded.PictureAsPdf to Color(0xFFEF4444)
        viewerKind == InternalFileViewerKind.HTML -> Icons.Rounded.Html to Color(0xFF38BDF8)
        viewerKind == InternalFileViewerKind.IMAGE -> Icons.Rounded.Image to Color(0xFF10B981)
        viewerKind == InternalFileViewerKind.TEXT -> Icons.Rounded.Description to Color(0xFFF59E0B)
        viewerKind == InternalFileViewerKind.MEDIA -> {
            if (entry.mimeType.startsWith("audio/")) {
                Icons.Rounded.AudioFile to Color(0xFFA855F7)
            } else {
                Icons.Rounded.VideoFile to Color(0xFFA855F7)
            }
        }
        entry.name.endsWith(".zip", ignoreCase = true) ||
            entry.name.endsWith(".rar", ignoreCase = true) ||
            entry.name.endsWith(".7z", ignoreCase = true) -> Icons.Rounded.Archive to glass.textSecondary
        else -> Icons.Rounded.InsertDriveFile to glass.textSecondary
    }

    val cardTag = if (entry.isDirectory) {
        "explorer_folder_${entry.name}"
    } else {
        "explorer_file_${entry.name}"
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag(cardTag),
        shape = RoundedCornerShape(18.dp),
        borderColor = if (isSelected) glass.accent else glass.glassBorder
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selectionMode && !entry.isDirectory) {
                MdjGlossyIcon(
                    imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (isSelected) "Selected" else "Not selected",
                    tint = if (isSelected) glass.accent else glass.textSecondary,
                    modifier = Modifier.size(22.dp)
                )
            } else {
                GlossyFeatureBadge(
                    icon = entryIcon,
                    accentColor = iconTint,
                    contentDescription = null,
                    size = 40.dp,
                    iconSize = 22.dp,
                    shape = RoundedCornerShape(12.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                    color = glass.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaLine = if (entry.isDirectory) {
                    val countPart = entry.childCount?.let { "$it item(s) • " }.orEmpty()
                    "${countPart}Folder • ${MdjFileExplorerHelper.formatDownloadDate(entry.modifiedAt)}"
                } else {
                    "${MdjFileExplorerHelper.formatFileSize(entry.sizeBytes)} • ${MdjFileExplorerHelper.formatDownloadDate(entry.modifiedAt)}"
                }
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!entry.isDirectory && showFolderButton && entry.folderLabel.isNotBlank()) {
                    Text(
                        text = entry.folderLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!entry.isDirectory && !selectionMode) {
                Box {
                    GlassIconButton(
                        onClick = { menuExpanded = true },
                        testTag = "explorer_more_${entry.name}"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "File options",
                            tint = glass.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open in MDJ Browser") },
                            leadingIcon = { MdjGlossyIcon(Icons.Rounded.Visibility, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onClick()
                            }
                        )
                        if (showFolderButton) {
                            DropdownMenuItem(
                                text = { Text("Open Folder") },
                                leadingIcon = { MdjGlossyIcon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenFolder()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Open with External App") },
                            leadingIcon = { MdjGlossyIcon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenExternal()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share File") },
                            leadingIcon = { MdjGlossyIcon(Icons.Rounded.Share, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                        if (entry.sourceUrl.isNotBlank()) {
                            DropdownMenuItem(
                                text = { Text("Download Again") },
                                leadingIcon = { MdjGlossyIcon(Icons.Rounded.Download, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onRedownload()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Copy Source URL") },
                                leadingIcon = { MdjGlossyIcon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onCopySourceUrl(entry.sourceUrl)
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Delete", color = glass.danger) },
                            leadingIcon = {
                                MdjGlossyIcon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = glass.danger
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}
