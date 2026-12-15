package com.mdj.minibrowser.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.data.local.BookmarkEntity
import com.mdj.minibrowser.data.local.BookmarkFolderEntity
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors

@Composable
internal fun BookmarkFolderCard(
    folder: BookmarkFolderEntity,
    bookmarkCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    val countLabel = if (bookmarkCount == 1) "1 bookmark" else "$bookmarkCount bookmarks"
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("bookmark_folder_card_${folder.id}"),
        shape = RoundedCornerShape(18.dp),
        strong = true,
        elevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlossyFeatureBadge(
                icon = Icons.Rounded.Folder,
                accentColor = glass.accent,
                contentDescription = null,
                size = 44.dp,
                iconSize = 22.dp
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = glass.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bookmark_folder_name_${folder.id}")
                )
                Text(
                    text = countLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            MdjGlossyIcon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open ${folder.name} folder",
                tint = glass.textSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
internal fun OpenedBookmarkFolderBar(
    folder: BookmarkFolderEntity,
    onBack: () -> Unit,
    onRenameFolder: () -> Unit,
    onDeleteFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = glass.glassSurface.copy(alpha = 0.58f),
        border = BorderStroke(1.dp, glass.glassBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = onBack,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("bookmark_folder_back")
            ) {
                MdjGlossyIcon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to bookmarks",
                    tint = glass.accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Back", color = glass.accent)
            }
            MdjGlossyIcon(
                imageVector = Icons.Rounded.FolderOpen,
                contentDescription = null,
                tint = glass.accent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = folder.name,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("opened_folder_title_${folder.id}")
            )
            TextButton(
                onClick = onRenameFolder,
                modifier = Modifier.testTag("rename_bookmark_folder_${folder.id}")
            ) {
                MdjGlossyIcon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Rename folder",
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Rename")
            }
            TextButton(
                onClick = onDeleteFolder,
                modifier = Modifier.testTag("delete_bookmark_folder_${folder.id}")
            ) {
                MdjGlossyIcon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete folder",
                    tint = glass.danger,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Delete", color = glass.danger)
            }
        }
    }
}

@Composable
internal fun BookmarkFolderBadge(
    folderName: String,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = glass.accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, glass.accent.copy(alpha = 0.32f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            MdjGlossyIcon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = glass.accent,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = folderName,
                style = MaterialTheme.typography.labelSmall,
                color = glass.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun BookmarkFolderNameDialog(
    title: String,
    confirmLabel: String,
    initialValue: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    inputTestTag: String,
    confirmTestTag: String
) {
    val glass = LocalMdjGlassColors.current
    var name by remember(initialValue) { mutableStateOf(initialValue) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss)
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
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = glass.textPrimary
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Folder name") },
                    placeholder = { Text("e.g. Work, Reading, Video") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(inputTestTag)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = glass.textSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(name) },
                        enabled = name.trim().isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = glass.accent,
                            contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag(confirmTestTag)
                    ) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

@Composable
internal fun BookmarkFolderDeleteDialog(
    folder: BookmarkFolderEntity,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding()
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
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Delete \"${folder.name}\"?",
                    style = MaterialTheme.typography.titleLarge,
                    color = glass.textPrimary
                )
                Text(
                    text = "Bookmarks inside this folder will be kept and moved back to Unsorted.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = glass.textSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = glass.textSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(
                        onClick = onConfirm,
                        modifier = Modifier.testTag("confirm_delete_bookmark_folder")
                    ) {
                        Text("Delete", color = glass.danger)
                    }
                }
            }
        }
    }
}

@Composable
internal fun MoveBookmarkFolderDialog(
    bookmark: BookmarkEntity,
    folders: List<BookmarkFolderEntity>,
    onSelectFolder: (Long?) -> Unit,
    onCreateNewFolderAndMove: () -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding()
            .imePadding()
            .padding(20.dp)
            .testTag("move_bookmark_folder_dialog"),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 440.dp)
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(28.dp),
            strong = true,
            elevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Move to Folder",
                    style = MaterialTheme.typography.titleLarge,
                    color = glass.textPrimary
                )
                Text(
                    text = bookmark.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item(key = "assign_unsorted") {
                        FolderAssignOptionRow(
                            label = "Unsorted (No Folder)",
                            isSelected = bookmark.folderId == null,
                            isFolder = false,
                            onClick = { onSelectFolder(null) },
                            testTag = "assign_folder_none"
                        )
                    }
                    items(folders, key = { it.id }) { folder ->
                        FolderAssignOptionRow(
                            label = folder.name,
                            isSelected = bookmark.folderId == folder.id,
                            isFolder = true,
                            onClick = { onSelectFolder(folder.id) },
                            testTag = "assign_folder_${folder.id}"
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                TextButton(
                    onClick = onCreateNewFolderAndMove,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("assign_folder_create_new")
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.CreateNewFolder,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Create New Folder", color = glass.accent)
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
private fun FolderAssignOptionRow(
    label: String,
    isSelected: Boolean,
    isFolder: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val glass = LocalMdjGlassColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) {
            glass.accent.copy(alpha = 0.16f)
        } else {
            glass.glassSurface.copy(alpha = 0.45f)
        },
        border = BorderStroke(
            1.dp,
            if (isSelected) glass.accent else glass.glassBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MdjGlossyIcon(
                imageVector = if (isFolder) Icons.Rounded.FolderOpen else Icons.Rounded.BookmarkBorder,
                contentDescription = null,
                tint = if (isSelected) glass.accent else glass.textSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                ),
                color = if (isSelected) glass.accent else glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (isSelected) {
                MdjGlossyIcon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = glass.accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
