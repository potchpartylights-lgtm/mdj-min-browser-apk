package com.mdj.minibrowser.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkRemove
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.R
import com.mdj.minibrowser.data.local.BookmarkEntity
import com.mdj.minibrowser.data.local.BookmarkFolderEntity
import com.mdj.minibrowser.data.local.HistoryEntity
import com.mdj.minibrowser.data.preferences.AdBlockerPreferences
import com.mdj.minibrowser.data.preferences.DownloadPreferences
import com.mdj.minibrowser.data.preferences.MicrophonePreferences
import com.mdj.minibrowser.data.preferences.PerformancePreferences
import com.mdj.minibrowser.data.preferences.SecurityPreferencesData
import com.mdj.minibrowser.domain.BrowserTabState
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.BrowsingViewMode
import com.mdj.minibrowser.domain.DefaultBrowserCapability
import com.mdj.minibrowser.domain.DefaultBrowserStatus
import com.mdj.minibrowser.domain.DownloadMode
import com.mdj.minibrowser.domain.LinkContextMenuTarget
import com.mdj.minibrowser.domain.ThemeMode
import com.mdj.minibrowser.performance.PerformanceMetricsSnapshot
import com.mdj.minibrowser.ui.DownloadRequest
import com.mdj.minibrowser.ui.SiteMicrophonePromptState
import com.mdj.minibrowser.ui.components.DomainAvatarBadge
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyEmblemFrame
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.MdjAmbientBackdrop
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors
import com.mdj.minibrowser.webview.AdBlockerEngine
import com.mdj.minibrowser.webview.BrowserDownloadHelper
import com.mdj.minibrowser.webview.StoragePermissionsSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TabSwitcherOverlay(
    tabs: List<BrowserTabState>,
    activeTabId: String,
    browsingViewMode: BrowsingViewMode = BrowsingViewMode.AUTOMATIC,
    autoPrefersDesktop: Boolean = false,
    onSelectTab: (String) -> Unit,
    onShareTab: (String, String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCreateNewTab: () -> Unit,
    onCloseAllTabs: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    Box(modifier = modifier.fillMaxSize()) {
        MdjAmbientBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Open Tabs (${tabs.size})",
                    style = MaterialTheme.typography.headlineSmall,
                    color = glass.textPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = onCloseAllTabs,
                        modifier = Modifier.testTag("close_all_tabs_button")
                    ) {
                        Text("Close All", color = glass.danger)
                    }
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = onDismiss,
                            testTag = "dismiss_tab_switcher"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close tab switcher",
                                tint = glass.textPrimary
                            )
                        }
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 164.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(tabs, key = { it.id }) { tab ->
                    val isActive = tab.id == activeTabId
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(152.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .clickable { onSelectTab(tab.id) }
                            .testTag("tab_card_${tab.id}"),
                        shape = RoundedCornerShape(22.dp),
                        strong = isActive,
                        borderColor = if (isActive) glass.accent else null
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (tab.isHomePage) {
                                        GlossyFeatureBadge(
                                            icon = Icons.Rounded.Home,
                                            accentColor = glass.accent,
                                            contentDescription = "Home tab",
                                            size = 28.dp,
                                            iconSize = 16.dp,
                                            shape = CircleShape
                                        )
                                    } else {
                                        DomainAvatarBadge(
                                            title = tab.title,
                                            accentColor = if (isActive) glass.accent else glass.secondaryAccent,
                                            size = 28.dp
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isActive) "ACTIVE" else "TAB",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = if (isActive) glass.accent else glass.textSecondary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!tab.isHomePage && BrowserUrlUtils.isAllowedWebUrl(tab.url)) {
                                        GlassIconButton(
                                            onClick = { onShareTab(tab.url, tab.title) },
                                            testTag = "share_tab_${tab.id}"
                                        ) {
                                            MdjGlossyIcon(
                                                imageVector = Icons.Rounded.Share,
                                                contentDescription = "Share tab ${tab.title}",
                                                tint = glass.textSecondary,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                    GlassIconButton(
                                        onClick = { onCloseTab(tab.id) },
                                        testTag = "close_tab_${tab.id}"
                                    ) {
                                        MdjGlossyIcon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Close tab ${tab.title}",
                                            tint = glass.textSecondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = tab.title.ifBlank { "New Tab" },
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = glass.textPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (tab.isHomePage) "MDJ Homepage" else BrowserUrlUtils.extractHost(tab.url),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!tab.isHomePage &&
                                        tab.resolveDesktopMode(browsingViewMode, autoPrefersDesktop)
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = glass.accent.copy(alpha = 0.16f),
                                            modifier = Modifier.testTag("tab_desktop_badge_${tab.id}")
                                        ) {
                                            Text(
                                                text = "PC",
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.Bold
                                                ),
                                                color = glass.accent,
                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp, top = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Button(
                    onClick = onCreateNewTab,
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    ),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("new_tab_button")
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "New Tab",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

@Composable
fun BookmarksOverlay(
    bookmarks: List<BookmarkEntity>,
    folders: List<BookmarkFolderEntity> = emptyList(),
    isSecurityConfigured: Boolean,
    isVaultUnlocked: Boolean,
    onOpenBookmark: (BookmarkEntity) -> Unit,
    onOpenInNewTab: (BookmarkEntity) -> Unit,
    onShareBookmark: (BookmarkEntity) -> Unit,
    onRemoveBookmark: (BookmarkEntity) -> Unit,
    onToggleProtection: (BookmarkEntity) -> Unit,
    onCreateFolder: (String, Long?) -> Unit = { _, _ -> },
    onRenameFolder: (Long, String) -> Unit = { _, _ -> },
    onDeleteFolder: (Long) -> Unit = {},
    onMoveBookmarkToFolder: (BookmarkEntity, Long?) -> Unit = { _, _ -> },
    onBookmarkHoverOrFocusChange: (url: String, title: String, isLocked: Boolean, active: Boolean) -> Unit = { _, _, _, _ -> },
    onUnlockVault: () -> Unit,
    onLockVault: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    var filterQuery by remember { mutableStateOf("") }
    var openedFolderId by remember { mutableStateOf<Long?>(null) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var pendingAssignBookmarkAfterCreate by remember { mutableStateOf<BookmarkEntity?>(null) }
    var folderPendingRename by remember { mutableStateOf<BookmarkFolderEntity?>(null) }
    var folderPendingDelete by remember { mutableStateOf<BookmarkFolderEntity?>(null) }
    var bookmarkPendingMove by remember { mutableStateOf<BookmarkEntity?>(null) }

    LaunchedEffect(folders) {
        if (openedFolderId != null && folders.none { it.id == openedFolderId }) {
            openedFolderId = null
        }
    }

    BackHandler(enabled = openedFolderId != null) {
        openedFolderId = null
    }

    val openedFolder = remember(folders, openedFolderId) {
        openedFolderId?.let { id -> folders.firstOrNull { it.id == id } }
    }
    val folderNamesById = remember(folders) {
        folders.associate { it.id to it.name }
    }
    val countsByFolderId = remember(bookmarks) {
        bookmarks.mapNotNull { it.folderId }.groupingBy { it }.eachCount()
    }
    val hasProtectedBookmarks = remember(bookmarks) { bookmarks.any { it.isProtected } }

    val matchingFolders = remember(folders, filterQuery) {
        if (openedFolderId != null || filterQuery.isBlank()) {
            folders
        } else {
            folders.filter { it.name.contains(filterQuery, ignoreCase = true) }
        }
    }

    val displayedBookmarks = remember(
        bookmarks,
        filterQuery,
        openedFolderId,
        isSecurityConfigured,
        isVaultUnlocked,
        folderNamesById
    ) {
        val baseList = when {
            openedFolderId != null -> bookmarks.filter { it.folderId == openedFolderId }
            filterQuery.isBlank() -> bookmarks.filter { it.folderId == null }
            else -> bookmarks
        }
        if (filterQuery.isBlank()) {
            baseList
        } else {
            baseList.filter { item ->
                val isLocked = item.isProtected && isSecurityConfigured && !isVaultUnlocked
                if (isLocked) {
                    "protected bookmark locked".contains(filterQuery, ignoreCase = true)
                } else {
                    val folderName = item.folderId?.let { folderNamesById[it] }.orEmpty()
                    item.title.contains(filterQuery, ignoreCase = true) ||
                        item.url.contains(filterQuery, ignoreCase = true) ||
                        folderName.contains(filterQuery, ignoreCase = true)
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        OverlayShell(
            title = "Bookmarks",
            onDismiss = onDismiss,
            dismissTestTag = "dismiss_bookmarks",
            trailingAction = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (hasProtectedBookmarks && isSecurityConfigured) {
                        TextButton(
                            onClick = if (isVaultUnlocked) onLockVault else onUnlockVault,
                            modifier = Modifier.testTag("bookmarks_vault_toggle")
                        ) {
                            MdjGlossyIcon(
                                imageVector = if (isVaultUnlocked) {
                                    Icons.Rounded.Lock
                                } else {
                                    Icons.Rounded.LockOpen
                                },
                                contentDescription = null,
                                tint = glass.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isVaultUnlocked) "Lock" else "Unlock",
                                color = glass.accent
                            )
                        }
                    }
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = {
                                pendingAssignBookmarkAfterCreate = null
                                showCreateFolderDialog = true
                            },
                            testTag = "create_bookmark_folder_button"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = "New bookmark folder",
                                tint = glass.accent
                            )
                        }
                    }
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = onOpenSecuritySettings,
                            testTag = "bookmarks_security_settings"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = "Security settings",
                                tint = glass.accent
                            )
                        }
                    }
                }
            }
        ) {
            SearchFilterBar(
                query = filterQuery,
                onQueryChange = { filterQuery = it },
                placeholder = if (openedFolder != null) {
                    "Filter ${openedFolder.name}"
                } else {
                    "Filter bookmarks"
                },
                testTag = "bookmarks_filter_input"
            )
            if (openedFolder != null) {
                Spacer(modifier = Modifier.height(10.dp))
                OpenedBookmarkFolderBar(
                    folder = openedFolder,
                    onBack = { openedFolderId = null },
                    onRenameFolder = { folderPendingRename = openedFolder },
                    onDeleteFolder = { folderPendingDelete = openedFolder }
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            val showFoldersSection = openedFolder == null && matchingFolders.isNotEmpty()
            val showEmptyRoot = openedFolder == null &&
                matchingFolders.isEmpty() &&
                displayedBookmarks.isEmpty()
            val showEmptyOpenedFolder = openedFolder != null && displayedBookmarks.isEmpty()

            if (showEmptyRoot || showEmptyOpenedFolder) {
                val emptyTitle = when {
                    openedFolder != null && filterQuery.isBlank() -> "Folder is empty"
                    filterQuery.isNotBlank() -> "No matching bookmarks"
                    else -> "No bookmarks saved"
                }
                val emptySubtitle = when {
                    openedFolder != null && filterQuery.isBlank() ->
                        "Use the folder icon on any bookmark to move sites into this folder."
                    filterQuery.isNotBlank() -> "Try a different search keyword or folder."
                    else -> "Tap the star button in the address bar to save websites here."
                }
                EmptyOverlayState(
                    icon = Icons.Rounded.Bookmark,
                    title = emptyTitle,
                    subtitle = emptySubtitle
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    if (showFoldersSection) {
                        item(key = "folders_section_header") {
                            Text(
                                text = "Folders (${matchingFolders.size})",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = glass.textSecondary,
                                modifier = Modifier
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                                    .testTag("bookmarks_folders_section_header")
                            )
                        }
                        items(matchingFolders, key = { "folder_${it.id}" }) { folder ->
                            BookmarkFolderCard(
                                folder = folder,
                                bookmarkCount = countsByFolderId[folder.id] ?: 0,
                                onClick = { openedFolderId = folder.id }
                            )
                        }
                    }

                    if (displayedBookmarks.isNotEmpty()) {
                        if (openedFolder == null && showFoldersSection) {
                            item(key = "unsorted_section_header") {
                                Text(
                                    text = if (filterQuery.isBlank()) {
                                        "Unsorted Bookmarks (${displayedBookmarks.size})"
                                    } else {
                                        "Matching Bookmarks (${displayedBookmarks.size})"
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = glass.textSecondary,
                                    modifier = Modifier
                                        .padding(top = 8.dp, start = 4.dp, end = 4.dp, bottom = 2.dp)
                                        .testTag("bookmarks_unsorted_section_header")
                                )
                            }
                        }
                        items(displayedBookmarks, key = { "bookmark_${it.id}" }) { item ->
                            val isLocked = item.isProtected && isSecurityConfigured && !isVaultUnlocked
                            val assignedFolderName = item.folderId?.let { folderNamesById[it] }
                            BookmarkCardItem(
                                item = item,
                                isLocked = isLocked,
                                assignedFolderName = assignedFolderName,
                                onOpenBookmark = { onOpenBookmark(item) },
                                onHoverOrFocusChange = onBookmarkHoverOrFocusChange,
                                onMoveToFolder = { bookmarkPendingMove = item },
                                onToggleProtection = { onToggleProtection(item) },
                                onShareBookmark = { onShareBookmark(item) },
                                onOpenInNewTab = { onOpenInNewTab(item) },
                                onRemoveBookmark = { onRemoveBookmark(item) }
                            )
                        }
                    } else if (openedFolder == null && filterQuery.isBlank() && folders.isNotEmpty()) {
                        item(key = "no_unsorted_bookmarks_note") {
                            GlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                shape = RoundedCornerShape(18.dp),
                                elevation = 4.dp
                            ) {
                                Text(
                                    text = "All bookmarks are sorted into folders above.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = glass.textSecondary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                        .testTag("bookmarks_no_unsorted_note")
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showCreateFolderDialog) {
            BookmarkFolderNameDialog(
                title = if (pendingAssignBookmarkAfterCreate != null) {
                    "New Folder & Move Bookmark"
                } else {
                    "New Bookmark Folder"
                },
                confirmLabel = "Create",
                onConfirm = { folderName ->
                    val assignBookmark = pendingAssignBookmarkAfterCreate
                    showCreateFolderDialog = false
                    pendingAssignBookmarkAfterCreate = null
                    onCreateFolder(folderName, assignBookmark?.id)
                },
                onDismiss = {
                    showCreateFolderDialog = false
                    pendingAssignBookmarkAfterCreate = null
                },
                inputTestTag = "bookmark_folder_name_input",
                confirmTestTag = "confirm_create_bookmark_folder"
            )
        }

        folderPendingRename?.let { targetFolder ->
            BookmarkFolderNameDialog(
                title = "Rename Folder",
                confirmLabel = "Save",
                initialValue = targetFolder.name,
                onConfirm = { newName ->
                    folderPendingRename = null
                    onRenameFolder(targetFolder.id, newName)
                },
                onDismiss = { folderPendingRename = null },
                inputTestTag = "rename_bookmark_folder_input",
                confirmTestTag = "confirm_rename_bookmark_folder"
            )
        }

        folderPendingDelete?.let { targetFolder ->
            BookmarkFolderDeleteDialog(
                folder = targetFolder,
                onConfirm = {
                    folderPendingDelete = null
                    onDeleteFolder(targetFolder.id)
                },
                onDismiss = { folderPendingDelete = null }
            )
        }

        bookmarkPendingMove?.let { targetBookmark ->
            MoveBookmarkFolderDialog(
                bookmark = targetBookmark,
                folders = folders,
                onSelectFolder = { folderId ->
                    bookmarkPendingMove = null
                    onMoveBookmarkToFolder(targetBookmark, folderId)
                },
                onCreateNewFolderAndMove = {
                    bookmarkPendingMove = null
                    pendingAssignBookmarkAfterCreate = targetBookmark
                    showCreateFolderDialog = true
                },
                onDismiss = { bookmarkPendingMove = null }
            )
        }
    }
}

@Composable
private fun BookmarkCardItem(
    item: BookmarkEntity,
    isLocked: Boolean,
    assignedFolderName: String?,
    onOpenBookmark: () -> Unit,
    onHoverOrFocusChange: (url: String, title: String, isLocked: Boolean, active: Boolean) -> Unit,
    onMoveToFolder: () -> Unit,
    onToggleProtection: () -> Unit,
    onShareBookmark: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onRemoveBookmark: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    val displayTitle = when {
        isLocked -> "Protected Bookmark"
        item.title.isNotBlank() -> item.title
        else -> BrowserUrlUtils.extractHost(item.url).ifBlank { item.url }
    }
    val preRenderTrigger = rememberBookmarkPreRenderModifier(
        url = item.url,
        title = item.title,
        isLocked = isLocked,
        onTrigger = onHoverOrFocusChange
    )
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .then(preRenderTrigger)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenBookmark)
            .testTag("bookmark_item_${item.id}"),
        shape = RoundedCornerShape(20.dp),
        strong = true,
        elevation = 8.dp,
        borderColor = if (item.isProtected && !isLocked) {
            glass.accent.copy(alpha = 0.42f)
        } else {
            null
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = 14.dp,
                        end = if (isLocked) 8.dp else 14.dp,
                        top = 14.dp,
                        bottom = if (isLocked) 14.dp else 10.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isLocked) {
                    GlossyFeatureBadge(
                        icon = Icons.Rounded.Lock,
                        accentColor = glass.accent,
                        contentDescription = "Protected bookmark",
                        size = 44.dp,
                        iconSize = 22.dp,
                        shape = RoundedCornerShape(14.dp)
                    )
                } else {
                    DomainAvatarBadge(
                        title = displayTitle,
                        accentColor = glass.accent,
                        size = 44.dp
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = glass.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("bookmark_title_${item.id}")
                    )
                    Text(
                        text = if (isLocked) {
                            "Locked • Tap to unlock"
                        } else {
                            item.url
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isLocked) glass.accent else glass.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!isLocked && (assignedFolderName != null || item.isProtected)) {
                        Row(
                            modifier = Modifier.padding(top = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (assignedFolderName != null) {
                                BookmarkFolderBadge(
                                    folderName = assignedFolderName,
                                    modifier = Modifier.clickable(onClick = onMoveToFolder)
                                )
                            }
                            if (item.isProtected) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = glass.secureBadge.copy(alpha = 0.14f),
                                    border = BorderStroke(
                                        1.dp,
                                        glass.secureBadge.copy(alpha = 0.35f)
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(
                                            horizontal = 7.dp,
                                            vertical = 2.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        MdjGlossyIcon(
                                            imageVector = Icons.Rounded.Lock,
                                            contentDescription = null,
                                            tint = glass.secureBadge,
                                            modifier = Modifier.size(11.dp)
                                        )
                                        Text(
                                            text = "Protected",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = glass.secureBadge,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (isLocked) {
                    GlassIconButton(
                        onClick = onOpenBookmark,
                        testTag = "bookmark_unlock_${item.id}"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.LockOpen,
                            contentDescription = "Unlock protected bookmark",
                            tint = glass.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (!isLocked) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(1.dp)
                        .background(glass.glassBorder.copy(alpha = 0.45f))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    GlassIconButton(
                        onClick = onMoveToFolder,
                        testTag = "bookmark_move_folder_${item.id}"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = "Move bookmark to folder",
                            tint = if (assignedFolderName != null) {
                                glass.accent
                            } else {
                                glass.textSecondary
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    GlassIconButton(
                        onClick = onToggleProtection,
                        testTag = "bookmark_protect_${item.id}"
                    ) {
                        MdjGlossyIcon(
                            imageVector = if (item.isProtected) {
                                Icons.Rounded.Lock
                            } else {
                                Icons.Rounded.LockOpen
                            },
                            contentDescription = if (item.isProtected) {
                                "Remove bookmark protection"
                            } else {
                                "Protect bookmark"
                            },
                            tint = if (item.isProtected) {
                                glass.accent
                            } else {
                                glass.textSecondary
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    GlassIconButton(
                        onClick = onShareBookmark,
                        testTag = "bookmark_share_${item.id}"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share bookmark",
                            tint = glass.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    GlassIconButton(
                        onClick = onOpenInNewTab,
                        testTag = "bookmark_new_tab_${item.id}"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open in new tab",
                            tint = glass.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    GlassIconButton(
                        onClick = onRemoveBookmark,
                        testTag = "bookmark_delete_${item.id}"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Remove bookmark",
                            tint = glass.danger,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HistoryOverlay(
    history: List<HistoryEntity>,
    isHistoryLocked: Boolean,
    isHistoryLockConfigured: Boolean,
    onOpenUrl: (String) -> Unit,
    onShareHistory: (String, String) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit,
    onUnlockHistory: () -> Unit,
    onLockVault: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    var filterQuery by remember { mutableStateOf("") }
    var showConfirmClear by remember { mutableStateOf(false) }
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    val filtered = remember(history, filterQuery, isHistoryLocked) {
        if (isHistoryLocked) {
            emptyList()
        } else if (filterQuery.isBlank()) {
            history
        } else {
            history.filter {
                it.title.contains(filterQuery, ignoreCase = true) ||
                    it.url.contains(filterQuery, ignoreCase = true)
            }
        }
    }

    if (showConfirmClear && !isHistoryLocked) {
        AlertDialog(
            onDismissRequest = { showConfirmClear = false },
            title = { Text("Clear browsing history?") },
            text = { Text("This removes all locally stored history records from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmClear = false
                        onClearAll()
                    }
                ) {
                    Text("Clear", color = glass.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmClear = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    OverlayShell(
        title = "History",
        onDismiss = onDismiss,
        dismissTestTag = "dismiss_history",
        trailingAction = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!isHistoryLocked && isHistoryLockConfigured) {
                    TextButton(
                        onClick = onLockVault,
                        modifier = Modifier.testTag("history_lock_button")
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = glass.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Lock", color = glass.accent)
                    }
                }
                if (!isHistoryLocked && history.isNotEmpty()) {
                    TextButton(
                        onClick = { showConfirmClear = true },
                        modifier = Modifier.testTag("clear_history_button")
                    ) {
                        Text("Clear All", color = glass.danger)
                    }
                }
                GlassSurface(shape = CircleShape, elevation = 4.dp) {
                    GlassIconButton(
                        onClick = onOpenSecuritySettings,
                        testTag = "history_security_settings"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = "Security settings",
                            tint = glass.accent
                        )
                    }
                }
            }
        },
        modifier = modifier
    ) {
        if (isHistoryLocked) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .testTag("history_locked_card"),
                    shape = RoundedCornerShape(24.dp),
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
                            icon = Icons.Rounded.Lock,
                            accentColor = glass.accent,
                            contentDescription = "Browsing history locked",
                            size = 56.dp,
                            iconSize = 26.dp,
                            shape = CircleShape
                        )
                        Text(
                            text = "Browsing History is Locked",
                            style = MaterialTheme.typography.titleMedium,
                            color = glass.textPrimary
                        )
                        Text(
                            text = "Verify with biometrics or your password to view your browsing history.",
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary
                        )
                        Button(
                            onClick = onUnlockHistory,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = glass.accent,
                                contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("history_unlock_button")
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Unlock History", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            SearchFilterBar(
                query = filterQuery,
                onQueryChange = { filterQuery = it },
                placeholder = "Search history",
                testTag = "history_filter_input"
            )
            Spacer(modifier = Modifier.height(12.dp))
            if (filtered.isEmpty()) {
                EmptyOverlayState(
                    icon = Icons.Rounded.History,
                    title = if (history.isEmpty()) "No history yet" else "No matching entries",
                    subtitle = if (history.isEmpty()) {
                        "Pages you visit are stored locally on your device only."
                    } else {
                        "Try searching for a different domain or title."
                    }
                )
            } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(filtered, key = { it.id }) { entry ->
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onOpenUrl(entry.url) }
                            .testTag("history_item_${entry.id}"),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DomainAvatarBadge(
                                title = entry.title,
                                accentColor = glass.secondaryAccent,
                                size = 40.dp
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = glass.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${BrowserUrlUtils.extractHost(entry.url)} • ${
                                        formatter.format(Date(entry.visitedAt))
                                    }",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            GlassIconButton(
                                onClick = { onShareHistory(entry.url, entry.title) },
                                testTag = "history_share_${entry.id}"
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = "Share link",
                                    tint = glass.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            GlassIconButton(
                                onClick = { onDeleteItem(entry.id) },
                                testTag = "history_delete_${entry.id}"
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove history entry",
                                    tint = glass.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

@Composable
fun BrowserMenuOverlay(
    activeTab: BrowserTabState,
    isBookmarked: Boolean,
    bookmarkCount: Int,
    historyCount: Int,
    shortcutCount: Int,
    savedPasswordCount: Int = 0,
    downloadCount: Int = 0,
    activeDownloadCount: Int = 0,
    themeMode: ThemeMode,
    browsingViewMode: BrowsingViewMode = BrowsingViewMode.AUTOMATIC,
    autoPrefersDesktop: Boolean = false,
    isActiveTabDesktop: Boolean = false,
    downloadPreferences: DownloadPreferences,
    securityPreferences: SecurityPreferencesData,
    adBlockerPreferences: AdBlockerPreferences,
    microphonePreferences: MicrophonePreferences = MicrophonePreferences(),
    isMicrophonePermissionGranted: Boolean = false,
    isMicrophonePermissionPermanentlyDenied: Boolean = false,
    defaultBrowserStatus: DefaultBrowserStatus = DefaultBrowserStatus(),
    performancePreferences: PerformancePreferences = PerformancePreferences(),
    performanceMetrics: PerformanceMetricsSnapshot = PerformanceMetricsSnapshot(),
    networkAllowsPreRender: Boolean = true,
    storageStatusBadge: String,
    isVaultUnlocked: Boolean,
    onDismiss: () -> Unit,
    onNewTab: () -> Unit,
    onToggleBookmark: () -> Unit,
    onShareCurrentPage: () -> Unit,
    onReload: () -> Unit,
    onToggleTabDesktopMode: () -> Unit = {},
    onSelectBrowsingViewMode: (BrowsingViewMode) -> Unit = {},
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenPasswordManager: () -> Unit = {},
    onOpenDownloads: () -> Unit,
    onOpenShortcutSettings: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onOpenStorageSettings: () -> Unit,
    onRequestSetDefaultBrowser: () -> Unit = {},
    onToggleAdBlocker: (Boolean) -> Unit,
    onToggleSiteAdBlocker: () -> Unit,
    onResetAdBlockerStats: () -> Unit,
    onTogglePreRender: (Boolean) -> Unit = {},
    onToggleLocalCache: (Boolean) -> Unit = {},
    onToggleInstrumentation: (Boolean) -> Unit = {},
    onClearPerformanceCache: () -> Unit = {},
    onResetPerformanceMetrics: () -> Unit = {},
    onToggleMicrophoneAccess: (Boolean) -> Unit = {},
    onRequestMicrophoneGrant: () -> Unit = {},
    onResetAllowedMicrophoneSites: () -> Unit = {},
    onStartVoiceSearch: () -> Unit = {},
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectDownloadMode: (DownloadMode) -> Unit,
    onPickCustomDownloadFolder: () -> Unit,
    onClearBrowsingData: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    var confirmClearData by remember { mutableStateOf(false) }

    if (confirmClearData) {
        AlertDialog(
            onDismissRequest = { confirmClearData = false },
            title = { Text("Clear all browsing data?") },
            text = {
                Text("Clears local browsing history, WebView cache, cookies, and form data.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearData = false
                        onClearBrowsingData()
                    }
                ) {
                    Text("Clear Data", color = glass.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearData = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.48f))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .pointerInput(Unit) { detectTapGestures { } },
            shape = RoundedCornerShape(28.dp),
            strong = true,
            elevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with MDJ Logo & Version
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlossyEmblemFrame(
                            size = 42.dp,
                            accentColor = glass.accent
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_mdj_wolf_glossy_1797236004789),
                                contentDescription = "MDJ Mini Browser Logo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "MDJ Mini Browser",
                                style = MaterialTheme.typography.titleMedium,
                                color = glass.textPrimary
                            )
                            Text(
                                text = "Safe Browsing On • Local Only",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.secureBadge
                            )
                        }
                    }
                    GlassIconButton(onClick = onDismiss, testTag = "menu_close") {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close menu",
                            tint = glass.textSecondary
                        )
                    }
                }

                // Quick Actions Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MenuQuickTile(
                        icon = Icons.Rounded.Add,
                        label = "New Tab",
                        onClick = onNewTab,
                        testTag = "menu_new_tab",
                        modifier = Modifier.weight(1f)
                    )
                    MenuQuickTile(
                        icon = if (isBookmarked) Icons.Rounded.BookmarkRemove else Icons.Rounded.BookmarkAdd,
                        label = if (isBookmarked) "Saved" else "Bookmark",
                        enabled = !activeTab.isHomePage,
                        highlighted = isBookmarked,
                        onClick = {
                            onToggleBookmark()
                            onDismiss()
                        },
                        testTag = "menu_bookmark_toggle",
                        modifier = Modifier.weight(1f)
                    )
                    MenuQuickTile(
                        icon = Icons.Rounded.Share,
                        label = "Share",
                        enabled = !activeTab.isHomePage,
                        onClick = {
                            onShareCurrentPage()
                            onDismiss()
                        },
                        testTag = "menu_share_page",
                        modifier = Modifier.weight(1f)
                    )
                    MenuQuickTile(
                        icon = Icons.Rounded.Refresh,
                        label = "Reload",
                        enabled = !activeTab.isHomePage,
                        onClick = {
                            onReload()
                            onDismiss()
                        },
                        testTag = "menu_reload",
                        modifier = Modifier.weight(1f)
                    )
                }

                // Quick Mobile / Desktop View Switch for Current Tab
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onToggleTabDesktopMode)
                        .testTag("menu_quick_desktop_toggle"),
                    shape = RoundedCornerShape(18.dp),
                    color = if (isActiveTabDesktop) {
                        glass.accent.copy(alpha = 0.16f)
                    } else {
                        glass.glassSurface.copy(alpha = 0.5f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isActiveTabDesktop) glass.accent.copy(alpha = 0.65f) else glass.glassBorder
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            GlossyFeatureBadge(
                                icon = if (isActiveTabDesktop) {
                                    Icons.Rounded.DesktopWindows
                                } else {
                                    Icons.Rounded.Smartphone
                                },
                                accentColor = if (isActiveTabDesktop) glass.accent else glass.secondaryAccent,
                                contentDescription = if (isActiveTabDesktop) {
                                    "Desktop View active"
                                } else {
                                    "Mobile View active"
                                },
                                size = 36.dp,
                                iconSize = 18.dp,
                                shape = RoundedCornerShape(11.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (isActiveTabDesktop) "Desktop View" else "Mobile View",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = glass.textPrimary
                                )
                                val modeSourceLabel = when {
                                    activeTab.browsingModeOverride != null -> "Manual override for this tab"
                                    browsingViewMode == BrowsingViewMode.AUTOMATIC -> "Automatic (${if (autoPrefersDesktop) "Desktop" else "Mobile"} screen)"
                                    else -> "Following default setting"
                                }
                                Text(
                                    text = modeSourceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = glass.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Switch(
                            checked = isActiveTabDesktop,
                            onCheckedChange = { onToggleTabDesktopMode() },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = glass.accent
                            ),
                            modifier = Modifier.testTag("menu_quick_desktop_switch")
                        )
                    }
                }

                // Navigation List
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MenuListItem(
                        icon = Icons.Rounded.Bookmark,
                        title = "Bookmarks",
                        badge = bookmarkCount.toString(),
                        onClick = onOpenBookmarks,
                        testTag = "menu_bookmarks"
                    )
                    val historyLocked = securityPreferences.isConfigured &&
                        securityPreferences.historyLockEnabled &&
                        !isVaultUnlocked
                    MenuListItem(
                        icon = if (historyLocked) Icons.Rounded.Lock else Icons.Rounded.History,
                        title = "History",
                        badge = if (historyLocked) "Locked" else historyCount.toString(),
                        onClick = onOpenHistory,
                        testTag = "menu_history"
                    )
                    MenuListItem(
                        icon = Icons.Rounded.Download,
                        title = "Download Manager",
                        badge = when {
                            activeDownloadCount > 0 -> "$activeDownloadCount active"
                            downloadCount > 0 -> downloadCount.toString()
                            else -> null
                        },
                        onClick = onOpenDownloads,
                        testTag = "menu_downloads"
                    )
                    MenuListItem(
                        icon = Icons.Rounded.Apps,
                        title = "Quick Shortcuts",
                        badge = shortcutCount.toString(),
                        onClick = onOpenShortcutSettings,
                        testTag = "menu_shortcut_settings"
                    )
                    MenuListItem(
                        icon = Icons.Rounded.Key,
                        title = "Saved Passwords",
                        badge = if (securityPreferences.isConfigured && !isVaultUnlocked) {
                            "Protected"
                        } else {
                            savedPasswordCount.toString()
                        },
                        onClick = onOpenPasswordManager,
                        testTag = "menu_saved_passwords"
                    )
                    MenuListItem(
                        icon = Icons.Rounded.Security,
                        title = "Security & Lock Settings",
                        badge = if (securityPreferences.isConfigured) "Active" else "Off",
                        onClick = onOpenSecuritySettings,
                        testTag = "menu_security_settings"
                    )
                    MenuListItem(
                        icon = Icons.Rounded.Storage,
                        title = "Storage & SD Card",
                        badge = storageStatusBadge,
                        onClick = onOpenStorageSettings,
                        testTag = "menu_storage_settings"
                    )
                }

                // Default Browser Status & Selection Card
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onRequestSetDefaultBrowser)
                        .testTag("menu_default_browser_card"),
                    shape = RoundedCornerShape(18.dp),
                    color = if (defaultBrowserStatus.isDefaultBrowser) {
                        glass.secureBadge.copy(alpha = 0.14f)
                    } else {
                        glass.glassSurface.copy(alpha = 0.5f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (defaultBrowserStatus.isDefaultBrowser) {
                            glass.secureBadge.copy(alpha = 0.6f)
                        } else {
                            glass.glassBorder
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            GlossyFeatureBadge(
                                icon = if (defaultBrowserStatus.isDefaultBrowser) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.Public
                                },
                                accentColor = if (defaultBrowserStatus.isDefaultBrowser) {
                                    glass.secureBadge
                                } else {
                                    glass.accent
                                },
                                contentDescription = "Set as Default Browser",
                                size = 36.dp,
                                iconSize = 19.dp,
                                shape = CircleShape
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.padding(end = 8.dp)) {
                                Text(
                                    text = "Set as Default Browser",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = glass.textPrimary
                                )
                                Text(
                                    text = when {
                                        !defaultBrowserStatus.isBrowserEligible ->
                                            "Browser registration unavailable"
                                        defaultBrowserStatus.isDefaultBrowser ->
                                            "Active • MDJ Mini Browser is your default browser"
                                        defaultBrowserStatus.capability == DefaultBrowserCapability.ROLE_MANAGER ->
                                            defaultBrowserStatus.currentDefaultAppLabel?.let {
                                                "Not default • Currently $it"
                                            } ?: "Not default • Open web links in MDJ"
                                        defaultBrowserStatus.capability == DefaultBrowserCapability.SYSTEM_SETTINGS ->
                                            defaultBrowserStatus.currentDefaultAppLabel?.let {
                                                "Not default • Currently $it"
                                            } ?: "Not default • Choose MDJ in Default Apps"
                                        else -> "Default app settings unavailable"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (defaultBrowserStatus.isDefaultBrowser) {
                                        glass.secureBadge
                                    } else {
                                        glass.textSecondary
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("menu_default_browser_status")
                                )
                            }
                        }
                        if (defaultBrowserStatus.isDefaultBrowser) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = glass.secureBadge.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, glass.secureBadge.copy(alpha = 0.45f)),
                                modifier = Modifier.testTag("menu_default_browser_action")
                            ) {
                                Text(
                                    text = "Default",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = glass.secureBadge,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onRequestSetDefaultBrowser,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("menu_default_browser_action")
                            ) {
                                Text(
                                    text = if (defaultBrowserStatus.capability == DefaultBrowserCapability.ROLE_MANAGER) {
                                        "Set Default"
                                    } else {
                                        "Open Settings"
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                // Microphone & Google Voice Input Glass Section
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = glass.glassSurface.copy(alpha = 0.5f),
                    border = BorderStroke(
                        1.dp,
                        if (microphonePreferences.enabled && isMicrophonePermissionGranted) {
                            glass.accent.copy(alpha = 0.55f)
                        } else {
                            glass.glassBorder
                        }
                    )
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
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                GlossyFeatureBadge(
                                    icon = if (microphonePreferences.enabled) {
                                        Icons.Rounded.Mic
                                    } else {
                                        Icons.Rounded.MicOff
                                    },
                                    accentColor = when {
                                        microphonePreferences.enabled && isMicrophonePermissionGranted -> glass.secureBadge
                                        microphonePreferences.enabled -> glass.accent
                                        else -> glass.textSecondary
                                    },
                                    contentDescription = "Microphone & Voice Input",
                                    size = 36.dp,
                                    iconSize = 19.dp,
                                    shape = CircleShape
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Microphone & Voice Input",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary
                                    )
                                    Text(
                                        text = when {
                                            !microphonePreferences.enabled -> "Off • Websites & voice search disabled"
                                            isMicrophonePermissionGranted -> "Allowed for Google voice input & websites"
                                            isMicrophonePermissionPermanentlyDenied -> "Blocked in Android App Settings"
                                            else -> "Enabled • Tap Allow Mic to grant access"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (microphonePreferences.enabled && !isMicrophonePermissionGranted) {
                                            glass.warningBadge
                                        } else {
                                            glass.textSecondary
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("menu_microphone_status")
                                    )
                                }
                            }
                            Switch(
                                checked = microphonePreferences.enabled,
                                onCheckedChange = onToggleMicrophoneAccess,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = glass.accent
                                ),
                                modifier = Modifier.testTag("menu_microphone_switch")
                            )
                        }

                        if (microphonePreferences.enabled) {
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (!isMicrophonePermissionGranted) {
                                    OutlinedButton(
                                        onClick = onRequestMicrophoneGrant,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("menu_microphone_grant_button")
                                    ) {
                                        Text(
                                            text = if (isMicrophonePermissionPermanentlyDenied) {
                                                "Open Settings"
                                            } else {
                                                "Allow Mic"
                                            },
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = onStartVoiceSearch,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("menu_voice_search_button")
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Voice Search",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                                if (microphonePreferences.allowedOrigins.isNotEmpty()) {
                                    TextButton(
                                        onClick = onResetAllowedMicrophoneSites,
                                        modifier = Modifier.testTag("menu_microphone_reset_sites")
                                    ) {
                                        Text(
                                            text = "Reset Sites (${microphonePreferences.allowedOrigins.size})",
                                            color = glass.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Built-in Ad Blocker Glass Section
                val isSiteWhitelisted = !activeTab.isHomePage &&
                    BrowserUrlUtils.isAllowedWebUrl(activeTab.url) &&
                    AdBlockerEngine.isSiteWhitelisted(
                        activeTab.url,
                        adBlockerPreferences.whitelistedHosts
                    )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = glass.glassSurface.copy(alpha = 0.5f),
                    border = BorderStroke(
                        1.dp,
                        if (adBlockerPreferences.enabled && !isSiteWhitelisted) {
                            glass.accent.copy(alpha = 0.55f)
                        } else {
                            glass.glassBorder
                        }
                    )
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
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                GlossyFeatureBadge(
                                    icon = Icons.Rounded.VerifiedUser,
                                    accentColor = if (adBlockerPreferences.enabled) {
                                        glass.secureBadge
                                    } else {
                                        glass.textSecondary
                                    },
                                    contentDescription = "Built-in Ad Blocker",
                                    size = 36.dp,
                                    iconSize = 19.dp,
                                    shape = CircleShape
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Built-in Ad Blocker",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary
                                    )
                                    Text(
                                        text = when {
                                            !adBlockerPreferences.enabled -> "Paused globally"
                                            isSiteWhitelisted -> "Paused on ${BrowserUrlUtils.extractHost(activeTab.url)}"
                                            else -> "Blocking ads, trackers & popups"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = glass.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Switch(
                                checked = adBlockerPreferences.enabled,
                                onCheckedChange = onToggleAdBlocker,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = glass.accent
                                ),
                                modifier = Modifier.testTag("menu_ad_blocker_switch")
                            )
                        }

                        Text(
                            text = "Blocked on this tab: ${activeTab.blockedAdsCount} • Total blocked: ${adBlockerPreferences.totalBlockedCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.accent,
                            modifier = Modifier.testTag("menu_ad_blocker_stats")
                        )

                        if ((!activeTab.isHomePage && BrowserUrlUtils.isAllowedWebUrl(activeTab.url)) ||
                            adBlockerPreferences.totalBlockedCount > 0L ||
                            activeTab.blockedAdsCount > 0
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!activeTab.isHomePage && BrowserUrlUtils.isAllowedWebUrl(activeTab.url)) {
                                    OutlinedButton(
                                        onClick = onToggleSiteAdBlocker,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("menu_ad_blocker_site_toggle")
                                    ) {
                                        Text(
                                            text = if (isSiteWhitelisted) "Resume on Site" else "Pause on Site",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                                if (adBlockerPreferences.totalBlockedCount > 0L || activeTab.blockedAdsCount > 0) {
                                    TextButton(
                                        onClick = onResetAdBlockerStats,
                                        modifier = Modifier.testTag("menu_ad_blocker_reset_stats")
                                    ) {
                                        Text("Reset Stats", color = glass.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                }

                // Speed, Cache & Predictive Pre-Rendering Glass Section
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = glass.glassSurface.copy(alpha = 0.5f),
                    border = BorderStroke(
                        1.dp,
                        if (performancePreferences.preRenderEnabled || performancePreferences.cacheEnabled) {
                            glass.accent.copy(alpha = 0.55f)
                        } else {
                            glass.glassBorder
                        }
                    )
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
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                GlossyFeatureBadge(
                                    icon = Icons.Rounded.Bolt,
                                    accentColor = if (performancePreferences.preRenderEnabled && networkAllowsPreRender) {
                                        glass.accent
                                    } else {
                                        glass.textSecondary
                                    },
                                    contentDescription = "Predictive Pre-Rendering",
                                    size = 36.dp,
                                    iconSize = 19.dp,
                                    shape = CircleShape
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Speed & Pre-Rendering",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary
                                    )
                                    Text(
                                        text = when {
                                            !performancePreferences.preRenderEnabled ->
                                                "Pre-rendering turned off"
                                            !networkAllowsPreRender ->
                                                "Paused on metered or slow network"
                                            else ->
                                                "Pre-renders bookmarks & high-confidence URLs"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (performancePreferences.preRenderEnabled && !networkAllowsPreRender) {
                                            glass.warningBadge
                                        } else {
                                            glass.textSecondary
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Switch(
                                checked = performancePreferences.preRenderEnabled,
                                onCheckedChange = onTogglePreRender,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = glass.accent
                                ),
                                modifier = Modifier.testTag("menu_prerender_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Local Resource Cache",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = glass.textPrimary
                                )
                                Text(
                                    text = "LRU cache with ETag / 304 revalidation",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = glass.textSecondary
                                )
                            }
                            Switch(
                                checked = performancePreferences.cacheEnabled,
                                onCheckedChange = onToggleLocalCache,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = glass.accent
                                ),
                                modifier = Modifier.testTag("menu_local_cache_switch")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Performance Metrics",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = glass.textPrimary
                                )
                                Text(
                                    text = "Track pre-render usage, cache hit rate & time saved",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = glass.textSecondary
                                )
                            }
                            Switch(
                                checked = performancePreferences.instrumentationEnabled,
                                onCheckedChange = onToggleInstrumentation,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = glass.accent
                                ),
                                modifier = Modifier.testTag("menu_metrics_switch")
                            )
                        }

                        val footprintText = formatCacheBytes(performanceMetrics.cacheBytesStored)
                        val statsSummary = if (performancePreferences.instrumentationEnabled) {
                            val hitRateText = String.format(Locale.US, "%.0f", performanceMetrics.cacheHitRatePercent)
                            val savedText = if (performanceMetrics.estimatedTimeSavedMs >= 1000L) {
                                String.format(Locale.US, "%.1fs", performanceMetrics.estimatedTimeSavedMs / 1000.0)
                            } else {
                                "${performanceMetrics.estimatedTimeSavedMs}ms"
                            }
                            "Pre-renders used: ${performanceMetrics.preRenderUsed}/${performanceMetrics.preRenderStarted} • Cache hit: $hitRateText% (${performanceMetrics.cacheHitsFresh} fresh, ${performanceMetrics.cacheRevalidated304} 304) • Saved ~$savedText • Stored: $footprintText"
                        } else {
                            "Metrics paused • Stored in cache: $footprintText (${performanceMetrics.cacheEntryCount} items)"
                        }
                        Text(
                            text = statsSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.accent,
                            modifier = Modifier.testTag("menu_performance_stats")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onClearPerformanceCache,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("menu_clear_cache_button")
                            ) {
                                Text(
                                    text = "Clear Cache",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            if (performancePreferences.instrumentationEnabled &&
                                (performanceMetrics.preRenderStarted > 0L ||
                                    performanceMetrics.preRenderUsed > 0L ||
                                    performanceMetrics.cacheTotalLookups > 0L ||
                                    performanceMetrics.estimatedTimeSavedMs > 0L)
                            ) {
                                TextButton(
                                    onClick = onResetPerformanceMetrics,
                                    modifier = Modifier.testTag("menu_reset_perf_stats_button")
                                ) {
                                    Text("Reset Stats", color = glass.textSecondary)
                                }
                            }
                        }
                    }
                }

                // Download Destination Setup
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Download Location",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.textSecondary
                        )
                        Text(
                            text = if (downloadPreferences.mode == DownloadMode.CUSTOM_FOLDER &&
                                !downloadPreferences.customFolderLabel.isNullOrBlank()
                            ) {
                                "${downloadPreferences.customFolderLabel} • Manage"
                            } else {
                                "Manage Storage"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = glass.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenStorageSettings)
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("menu_manage_storage_link")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DownloadModePill(
                            label = "Ask (Picker)",
                            selected = downloadPreferences.mode == DownloadMode.ASK_FILE_PICKER,
                            onClick = { onSelectDownloadMode(DownloadMode.ASK_FILE_PICKER) },
                            testTag = "download_mode_ask",
                            modifier = Modifier.weight(1f)
                        )
                        DownloadModePill(
                            label = "Downloads",
                            selected = downloadPreferences.mode == DownloadMode.SYSTEM_DOWNLOADS,
                            onClick = { onSelectDownloadMode(DownloadMode.SYSTEM_DOWNLOADS) },
                            testTag = "download_mode_downloads",
                            modifier = Modifier.weight(1f)
                        )
                        DownloadModePill(
                            label = "Pick Folder",
                            selected = downloadPreferences.mode == DownloadMode.CUSTOM_FOLDER,
                            onClick = onPickCustomDownloadFolder,
                            testTag = "download_mode_folder",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Browsing Mode Setting (Automatic / Mobile / Desktop)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Default Browsing Mode",
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.textSecondary
                        )
                        if (browsingViewMode == BrowsingViewMode.AUTOMATIC) {
                            Text(
                                text = if (autoPrefersDesktop) "Auto: Desktop" else "Auto: Mobile",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = glass.accent
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BrowsingViewMode.entries.forEach { mode ->
                            val selected = mode == browsingViewMode
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectBrowsingViewMode(mode) }
                                    .testTag("browsing_mode_${mode.name.lowercase()}"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    glass.accent.copy(alpha = 0.20f)
                                } else {
                                    glass.glassSurface.copy(alpha = 0.45f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) glass.accent else glass.glassBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = when (mode) {
                                            BrowsingViewMode.AUTOMATIC -> "Automatic"
                                            BrowsingViewMode.MOBILE -> "Mobile"
                                            BrowsingViewMode.DESKTOP -> "Desktop"
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) glass.accent else glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // Theme Switcher
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.labelMedium,
                        color = glass.textSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = mode == themeMode
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectTheme(mode) }
                                    .testTag("theme_option_${mode.name.lowercase()}"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) {
                                    glass.accent.copy(alpha = 0.20f)
                                } else {
                                    glass.glassSurface.copy(alpha = 0.45f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) glass.accent else glass.glassBorder
                                )
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = when (mode) {
                                            ThemeMode.DARK -> "Dark"
                                            ThemeMode.LIGHT -> "Light"
                                            ThemeMode.SYSTEM -> "System"
                                        },
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) glass.accent else glass.textPrimary
                                    )
                                }
                            }
                        }
                    }
                }

                // Security / Clear Data Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { confirmClearData = true }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("menu_clear_data"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlossyFeatureBadge(
                        icon = Icons.Rounded.Shield,
                        accentColor = glass.danger,
                        contentDescription = null,
                        size = 32.dp,
                        iconSize = 17.dp,
                        shape = RoundedCornerShape(10.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Clear Cache, Cookies & History",
                        style = MaterialTheme.typography.titleSmall,
                        color = glass.danger
                    )
                }
            }
        }
    }
}

@Composable
fun DownloadPromptDialog(
    request: DownloadRequest,
    downloadPreferences: DownloadPreferences,
    storageSnapshot: StoragePermissionsSnapshot = StoragePermissionsSnapshot(),
    onRequestStoragePermission: () -> Unit = {},
    onPickFileLocation: (String) -> Unit,
    onBrowseInAppLocation: (String) -> Unit,
    onQuickSaveToDownloads: (String) -> Unit,
    onSaveToCustomFolder: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var editedName by remember(request) { mutableStateOf(request.fileName) }
    val hasDirectStorageAccess = storageSnapshot.hasAllFilesAccess ||
        (!storageSnapshot.isAndroid11Plus && storageSnapshot.legacyWritePermissionGranted)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.54f))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding()
            .imePadding()
            .padding(20.dp),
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
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlossyFeatureBadge(
                        icon = Icons.Rounded.FolderOpen,
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 36.dp,
                        iconSize = 18.dp,
                        shape = CircleShape
                    )
                    Text(
                        text = "Save Download",
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.textPrimary
                    )
                }
                Text(
                    text = "From ${BrowserUrlUtils.extractHost(request.url)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    label = { Text("File name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("download_filename_input")
                )
                if (!hasDirectStorageAccess) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = glass.warningBadge.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, glass.warningBadge.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = glass.warningBadge,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Grant system storage access to save directly to Internal or SD card folders.",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRequestStoragePermission,
                                modifier = Modifier.testTag("download_prompt_grant_storage")
                            ) {
                                Text("Allow", color = glass.accent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                Button(
                    onClick = { onBrowseInAppLocation(editedName) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("download_inapp_picker_button"),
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
                    Text("Browse Internal Storage / SD Card", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { onPickFileLocation(editedName) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("download_choose_picker_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Choose Where to Save (File Picker)")
                }
                if (!downloadPreferences.customFolderUri.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onSaveToCustomFolder(editedName) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("download_custom_folder_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(
                            text = "Save to ${downloadPreferences.customFolderLabel ?: "Custom Folder"}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = { onQuickSaveToDownloads(editedName) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("download_system_downloads_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Quick Save to Downloads")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("download_cancel_button")
                    ) {
                        Text("Cancel", color = glass.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun LinkContextMenuDialog(
    target: LinkContextMenuTarget,
    onShareLink: (String) -> Unit,
    onCopyLink: (String) -> Unit,
    onOpenInNewTab: (String) -> Unit,
    onBookmarkLink: (String) -> Unit,
    onDownloadLink: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    val isWebUrl = BrowserUrlUtils.isAllowedWebUrl(target.url)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.54f))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding()
            .padding(20.dp),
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
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (target.isImage) "Image / Link Options" else "Link Options",
                    style = MaterialTheme.typography.titleMedium,
                    color = glass.textPrimary
                )
                Text(
                    text = target.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.accent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = { onShareLink(target.url) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("context_share_link_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    )
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Share Link to Apps")
                }
                OutlinedButton(
                    onClick = { onCopyLink(target.url) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("context_copy_link_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Copy Link")
                }
                if (isWebUrl) {
                    OutlinedButton(
                        onClick = { onOpenInNewTab(target.url) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("context_new_tab_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open in New Tab")
                    }
                    OutlinedButton(
                        onClick = { onBookmarkLink(target.url) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("context_bookmark_link_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.BookmarkAdd,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save to Bookmarks")
                    }
                }
                if (BrowserDownloadHelper.isSupportedDownloadUrl(target.url)) {
                    OutlinedButton(
                        onClick = { onDownloadLink(target.url) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("context_download_link_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Download (Choose Location)")
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = glass.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) glass.accent.copy(alpha = 0.20f) else glass.glassSurface.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, if (selected) glass.accent else glass.glassBorder)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) glass.accent else glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MenuQuickTile(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false
) {
    val glass = LocalMdjGlassColors.current
    val tint = when {
        !enabled -> glass.textSecondary.copy(alpha = 0.4f)
        highlighted -> glass.accent
        else -> glass.textPrimary
    }
    Surface(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) glass.accent.copy(alpha = 0.16f) else glass.glassSurface.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, if (highlighted) glass.accent else glass.glassBorder)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (enabled) {
                GlossyFeatureBadge(
                    icon = icon,
                    accentColor = glass.accent,
                    contentDescription = label,
                    size = 34.dp,
                    iconSize = 18.dp,
                    shape = RoundedCornerShape(11.dp)
                )
            } else {
                Box(
                    modifier = Modifier.size(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    MdjGlossyIcon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = tint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MenuListItem(
    icon: ImageVector,
    title: String,
    badge: String?,
    onClick: () -> Unit,
    testTag: String
) {
    val glass = LocalMdjGlassColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlossyFeatureBadge(
                icon = icon,
                accentColor = glass.accent,
                contentDescription = null,
                size = 32.dp,
                iconSize = 17.dp,
                shape = RoundedCornerShape(10.dp)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = glass.textPrimary
            )
        }
        if (badge != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = glass.accent.copy(alpha = 0.14f)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun OverlayShell(
    title: String,
    onDismiss: () -> Unit,
    dismissTestTag: String,
    modifier: Modifier = Modifier,
    trailingAction: @Composable (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    Box(modifier = modifier.fillMaxSize()) {
        MdjAmbientBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = glass.textPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    trailingAction?.invoke()
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(onClick = onDismiss, testTag = dismissTestTag) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close $title",
                                tint = glass.textPrimary
                            )
                        }
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun SearchFilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    testTag: String
) {
    val glass = LocalMdjGlassColors.current
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        elevation = 4.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MdjGlossyIcon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = glass.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = glass.textSecondary
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = glass.textPrimary
                    ),
                    cursorBrush = SolidColor(glass.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(testTag)
                )
            }
            if (query.isNotEmpty()) {
                GlassIconButton(onClick = { onQueryChange("") }) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear filter",
                        tint = glass.textSecondary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun EmptyOverlayState(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    val glass = LocalMdjGlassColors.current
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlossyFeatureBadge(
                    icon = icon,
                    accentColor = glass.accent,
                    contentDescription = null,
                    size = 60.dp,
                    iconSize = 30.dp,
                    shape = CircleShape
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = glass.textPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary
                )
            }
        }
    }
}

@Composable
fun SiteMicrophonePromptDialog(
    prompt: SiteMicrophonePromptState,
    onAllowOnce: () -> Unit,
    onAlwaysAllow: () -> Unit,
    onBlock: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onBlock)
            .navigationBarsPadding()
            .imePadding()
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(28.dp),
            strong = true,
            elevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlossyFeatureBadge(
                        icon = Icons.Rounded.Mic,
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 44.dp,
                        iconSize = 22.dp,
                        shape = RoundedCornerShape(14.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Microphone Request",
                            style = MaterialTheme.typography.titleLarge,
                            color = glass.textPrimary
                        )
                        Text(
                            text = prompt.host,
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Text(
                    text = "${prompt.host} wants to use your microphone for voice input or audio.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.textSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onBlock,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("site_mic_block")
                    ) {
                        Text("Block", color = glass.danger)
                    }
                    OutlinedButton(
                        onClick = onAllowOnce,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("site_mic_allow_once")
                    ) {
                        Text("Allow")
                    }
                }

                Button(
                    onClick = onAlwaysAllow,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("site_mic_allow_always")
                ) {
                    Text("Always Allow for ${prompt.host}", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private fun formatCacheBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
