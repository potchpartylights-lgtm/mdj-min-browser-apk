package com.mdj.minibrowser.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.data.preferences.DownloadPreferences
import com.mdj.minibrowser.domain.DownloadMode
import com.mdj.minibrowser.ui.InAppStoragePickerPurpose
import com.mdj.minibrowser.ui.InAppStoragePickerState
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.MdjAmbientBackdrop
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors
import com.mdj.minibrowser.webview.GrantedStorageFolder
import com.mdj.minibrowser.webview.StoragePermissionsSnapshot
import com.mdj.minibrowser.webview.StorageVolumeInfo
import com.mdj.minibrowser.webview.StorageVolumeKind

@Composable
fun StoragePermissionsOverlay(
    storageSnapshot: StoragePermissionsSnapshot,
    downloadPreferences: DownloadPreferences,
    isLegacyPermissionPermanentlyDenied: Boolean,
    onRequestLegacyPermission: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onBrowseInAppFolder: (StorageVolumeKind?) -> Unit,
    onPickVolumeFolder: (StorageVolumeKind?) -> Unit,
    onSelectGrantedFolder: (GrantedStorageFolder) -> Unit,
    onRevokeGrantedFolder: (String) -> Unit,
    onSelectDownloadMode: (DownloadMode) -> Unit,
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlossyFeatureBadge(
                        icon = Icons.Rounded.Storage,
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 40.dp,
                        iconSize = 21.dp,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Text(
                        text = "Storage & SD Card",
                        style = MaterialTheme.typography.headlineSmall,
                        color = glass.textPrimary
                    )
                }
                GlassSurface(shape = CircleShape, elevation = 4.dp) {
                    GlassIconButton(
                        onClick = onDismiss,
                        testTag = "dismiss_storage_settings"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close storage settings",
                            tint = glass.textPrimary
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // System Storage Permission Status Card
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("storage_status_card"),
                    shape = RoundedCornerShape(22.dp),
                    strong = true
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val fullAccessGranted = storageSnapshot.hasAllFilesAccess ||
                            (!storageSnapshot.isAndroid11Plus && storageSnapshot.legacyWritePermissionGranted)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            GlossyFeatureBadge(
                                icon = if (fullAccessGranted) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.Warning
                                },
                                accentColor = if (fullAccessGranted) {
                                    glass.secureBadge
                                } else {
                                    glass.warningBadge
                                },
                                contentDescription = null,
                                size = 44.dp,
                                iconSize = 22.dp,
                                shape = CircleShape
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        storageSnapshot.hasAllFilesAccess ->
                                            "Unrestricted Storage Access Granted"
                                        storageSnapshot.isAndroid11Plus ->
                                            "Grant All Files Access (Internal & SD)"
                                        storageSnapshot.legacyWritePermissionGranted ->
                                            "Internal & External Storage Granted"
                                        else ->
                                            "Storage Permission Needed"
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = glass.textPrimary
                                )
                                Text(
                                    text = when {
                                        storageSnapshot.hasAllFilesAccess ->
                                            "Full read & write permission is active. You can browse and save downloads to any folder on Internal Storage, Downloads, or SD Card."
                                        storageSnapshot.isAndroid11Plus ->
                                            "Enable \"Allow access to manage all files\" below to save directly anywhere on Internal Storage and SD Card with zero folder restrictions."
                                        storageSnapshot.legacyWritePermissionGranted ->
                                            "Write permission is granted for Internal Storage and Downloads. Browse below to pick any folder on Internal or SD card."
                                        else ->
                                            "Grant Storage permission to save directly to Internal Storage and SD Card."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.textSecondary
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (storageSnapshot.isAndroid11Plus && !storageSnapshot.hasAllFilesAccess) {
                                Button(
                                    onClick = onRequestAllFilesAccess,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = glass.accent,
                                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("storage_grant_all_files_button")
                                ) {
                                    Text("Grant All Files Access", fontWeight = FontWeight.SemiBold)
                                }
                            } else if (!storageSnapshot.isAndroid11Plus &&
                                !storageSnapshot.legacyWritePermissionGranted
                            ) {
                                Button(
                                    onClick = onRequestLegacyPermission,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = glass.accent,
                                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("storage_grant_legacy_button")
                                ) {
                                    Text("Grant Permission", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            OutlinedButton(
                                onClick = onOpenAppSettings,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("storage_open_settings_button")
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (isLegacyPermissionPermanentlyDenied) {
                                        "Enable in App Settings"
                                    } else {
                                        "App Permissions"
                                    }
                                )
                            }
                        }

                        if (storageSnapshot.hasMountedSdCard &&
                            storageSnapshot.grantedFolders.none {
                                it.kind == StorageVolumeKind.SD_CARD && it.isAccessible
                            }
                        ) {
                            OutlinedButton(
                                onClick = { onPickVolumeFolder(StorageVolumeKind.SD_CARD) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("storage_grant_sdcard_button")
                            ) {
                                MdjGlossyIcon(
                                    imageVector = Icons.Rounded.SdCard,
                                    contentDescription = null,
                                    tint = glass.accent,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Grant SD Card Folder Access",
                                    color = glass.accent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // Active Download Destination Mode Card
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("storage_download_mode_card"),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Download Behavior",
                            style = MaterialTheme.typography.titleMedium,
                            color = glass.textPrimary
                        )
                        Text(
                            text = when (downloadPreferences.mode) {
                                DownloadMode.ASK_FILE_PICKER ->
                                    "Ask where to save every file (lets you pick any Internal Storage folder, SD Card folder, or Downloads)."
                                DownloadMode.SYSTEM_DOWNLOADS ->
                                    "Save directly into your device's public Downloads folder."
                                DownloadMode.CUSTOM_FOLDER ->
                                    "Save directly into ${downloadPreferences.customFolderLabel ?: "your selected folder"}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = glass.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StorageModeOptionChip(
                                label = "Ask Every Time",
                                selected = downloadPreferences.mode == DownloadMode.ASK_FILE_PICKER,
                                onClick = { onSelectDownloadMode(DownloadMode.ASK_FILE_PICKER) },
                                testTag = "storage_mode_ask",
                                modifier = Modifier.weight(1f)
                            )
                            StorageModeOptionChip(
                                label = "Downloads",
                                selected = downloadPreferences.mode == DownloadMode.SYSTEM_DOWNLOADS,
                                onClick = { onSelectDownloadMode(DownloadMode.SYSTEM_DOWNLOADS) },
                                testTag = "storage_mode_downloads",
                                modifier = Modifier.weight(1f)
                            )
                            StorageModeOptionChip(
                                label = "Custom Folder",
                                selected = downloadPreferences.mode == DownloadMode.CUSTOM_FOLDER,
                                onClick = {
                                    if (!downloadPreferences.customFolderUri.isNullOrBlank()) {
                                        onSelectDownloadMode(DownloadMode.CUSTOM_FOLDER)
                                    } else {
                                        onBrowseInAppFolder(null)
                                    }
                                },
                                testTag = "storage_mode_custom",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Detected Storage Volumes (Internal + SD Card)
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("storage_volumes_card"),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Detected Storage Devices",
                            style = MaterialTheme.typography.titleMedium,
                            color = glass.textPrimary
                        )

                        storageSnapshot.volumes.forEach { volume ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("storage_volume_${volume.kind.name.lowercase()}"),
                                shape = RoundedCornerShape(16.dp),
                                color = glass.glassSurface.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, glass.glassBorder)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        GlossyFeatureBadge(
                                            icon = if (volume.kind == StorageVolumeKind.SD_CARD) {
                                                Icons.Rounded.SdCard
                                            } else {
                                                Icons.Rounded.PhoneAndroid
                                            },
                                            accentColor = glass.accent,
                                            contentDescription = null,
                                            size = 40.dp,
                                            iconSize = 20.dp,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = volume.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = glass.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (volume.isMounted) {
                                                    if (volume.kind == StorageVolumeKind.SD_CARD) {
                                                        "Removable SD Card • Mounted"
                                                    } else {
                                                        "Internal Storage • Mounted"
                                                    }
                                                } else {
                                                    "Unavailable (${volume.state})"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (volume.isMounted) {
                                                    glass.secureBadge
                                                } else {
                                                    glass.textSecondary
                                                }
                                            )
                                        }
                                    }

                                    if (volume.isMounted) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Button(
                                                onClick = { onBrowseInAppFolder(volume.kind) },
                                                shape = RoundedCornerShape(12.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = glass.accent,
                                                    contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                                                ),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                                    .testTag(
                                                        if (volume.kind == StorageVolumeKind.SD_CARD) {
                                                            "storage_browse_sdcard"
                                                        } else {
                                                            "storage_browse_internal"
                                                        }
                                                    )
                                            ) {
                                                Text("Browse Folders", fontWeight = FontWeight.SemiBold)
                                            }
                                            OutlinedButton(
                                                onClick = { onPickVolumeFolder(volume.kind) },
                                                shape = RoundedCornerShape(12.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .minimumInteractiveComponentSize()
                                                    .testTag(
                                                        if (volume.kind == StorageVolumeKind.SD_CARD) {
                                                            "storage_pick_sdcard"
                                                        } else {
                                                            "storage_pick_internal"
                                                        }
                                                    )
                                            ) {
                                                Text("System Picker")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!storageSnapshot.hasMountedSdCard) {
                            Text(
                                text = "No removable SD card currently detected. Insert an SD card to browse or grant folder access directly.",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary,
                                modifier = Modifier.testTag("storage_no_sdcard_hint")
                            )
                        }

                        Button(
                            onClick = { onBrowseInAppFolder(null) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = glass.accent,
                                contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("storage_browse_any_folder")
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Browse & Pick Any Folder", fontWeight = FontWeight.SemiBold)
                        }

                        OutlinedButton(
                            onClick = { onPickVolumeFolder(null) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("storage_pick_any_folder")
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Choose via System Folder Picker")
                        }
                    }
                }

                // Persisted Folder Permissions Card
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("storage_granted_folders_card"),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Granted System Folders (${storageSnapshot.grantedFolders.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = glass.textPrimary
                        )

                        if (storageSnapshot.grantedFolders.isEmpty()) {
                            Text(
                                text = "No system SAF folder grants saved yet. Use \"Browse & Pick Any Folder\" above (with All Files Access) or \"System Picker\" to pick a destination.",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        } else {
                            storageSnapshot.grantedFolders.forEach { folder ->
                                val isActive = downloadPreferences.mode == DownloadMode.CUSTOM_FOLDER &&
                                    downloadPreferences.customFolderUri == folder.uriString
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isActive) {
                                        glass.accent.copy(alpha = 0.14f)
                                    } else {
                                        glass.glassSurface.copy(alpha = 0.45f)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isActive) glass.accent else glass.glassBorder
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        GlossyFeatureBadge(
                                            icon = if (folder.kind == StorageVolumeKind.SD_CARD) {
                                                Icons.Rounded.SdCard
                                            } else {
                                                Icons.Rounded.FolderOpen
                                            },
                                            accentColor = glass.accent,
                                            contentDescription = null,
                                            size = 34.dp,
                                            iconSize = 18.dp,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = folder.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = glass.textPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = when {
                                                    !folder.isAccessible -> "Unavailable (SD card removed or revoked)"
                                                    isActive -> "Active download destination"
                                                    else -> "Ready for downloads"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when {
                                                    !folder.isAccessible -> glass.danger
                                                    isActive -> glass.secureBadge
                                                    else -> glass.textSecondary
                                                }
                                            )
                                        }
                                        if (!isActive && folder.isAccessible) {
                                            TextButton(
                                                onClick = { onSelectGrantedFolder(folder) }
                                            ) {
                                                Text("Use", color = glass.accent)
                                            }
                                        }
                                        GlassIconButton(
                                            onClick = { onRevokeGrantedFolder(folder.uriString) }
                                        ) {
                                            MdjGlossyIcon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Revoke folder permission",
                                                tint = glass.danger,
                                                modifier = Modifier.size(19.dp)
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
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InAppStorageBrowserDialog(
    pickerState: InAppStoragePickerState,
    storageSnapshot: StoragePermissionsSnapshot,
    onSelectVolume: (StorageVolumeInfo) -> Unit,
    onEnterFolder: (String) -> Unit,
    onNavigateUp: () -> Unit,
    onCreateSubfolder: (String) -> Unit,
    onFileNameChange: (String) -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onOpenSystemFolderPicker: () -> Unit = {},
    onConfirmSelection: () -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var showNewFolderPrompt by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    if (showNewFolderPrompt) {
        AlertDialog(
            onDismissRequest = { showNewFolderPrompt = false },
            title = { Text("Create New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inapp_new_folder_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newFolderName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreateSubfolder(trimmed)
                        }
                        newFolderName = ""
                        showNewFolderPrompt = false
                    },
                    modifier = Modifier.testTag("inapp_new_folder_confirm")
                ) {
                    Text("Create", color = glass.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderPrompt = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.58f))
            .clickable(onClick = onDismiss)
            .navigationBarsPadding()
            .imePadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .clickable(enabled = false) {}
                .testTag("inapp_storage_picker_dialog"),
            shape = RoundedCornerShape(28.dp),
            strong = true,
            elevation = 20.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (pickerState.purpose == InAppStoragePickerPurpose.SAVE_DOWNLOAD_FILE) {
                            "Save to Internal / SD Card"
                        } else {
                            "Choose Download Folder"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.textPrimary
                    )
                    GlassIconButton(
                        onClick = onDismiss,
                        testTag = "inapp_picker_close"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close folder picker",
                            tint = glass.textSecondary
                        )
                    }
                }

                // Volume Switcher Chips (Internal + SD Card)
                val mountedVolumes = storageSnapshot.volumes.filter { it.isMounted && !it.rootPath.isNullOrBlank() }
                if (mountedVolumes.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        mountedVolumes.forEach { volume ->
                            val selected = pickerState.volumeRootPath == volume.rootPath
                            Surface(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectVolume(volume) }
                                    .testTag("inapp_volume_${volume.kind.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    glass.accent.copy(alpha = 0.2f)
                                } else {
                                    glass.glassSurface.copy(alpha = 0.45f)
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) glass.accent else glass.glassBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = if (volume.kind == StorageVolumeKind.SD_CARD) {
                                            Icons.Rounded.SdCard
                                        } else {
                                            Icons.Rounded.PhoneAndroid
                                        },
                                        contentDescription = null,
                                        tint = if (selected) glass.accent else glass.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = volume.label,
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

                // Permission Prompt if All Files Access not yet enabled
                if (!storageSnapshot.hasAllFilesAccess) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = glass.warningBadge.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, glass.warningBadge.copy(alpha = 0.6f))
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
                                text = "Grant All Files Access to browse & save in any folder.",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onRequestAllFilesAccess,
                                modifier = Modifier.testTag("inapp_picker_grant_access")
                            ) {
                                Text("Grant", color = glass.accent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                // File name field when saving a download directly
                if (pickerState.purpose == InAppStoragePickerPurpose.SAVE_DOWNLOAD_FILE) {
                    OutlinedTextField(
                        value = pickerState.editedFileName,
                        onValueChange = onFileNameChange,
                        label = { Text("File name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("inapp_picker_filename_input")
                    )
                }

                // Current path bar + Up + New Folder
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = glass.glassSurface.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, glass.glassBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val canGoUp = pickerState.currentPath.trimEnd('/') !=
                            pickerState.volumeRootPath.trimEnd('/')
                        GlassIconButton(
                            onClick = onNavigateUp,
                            enabled = canGoUp,
                            testTag = "inapp_picker_up"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Parent folder",
                                tint = if (canGoUp) glass.accent else glass.textSecondary.copy(alpha = 0.35f)
                            )
                        }
                        Text(
                            text = pickerState.currentPath,
                            style = MaterialTheme.typography.labelMedium,
                            color = glass.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        GlassIconButton(
                            onClick = { showNewFolderPrompt = true },
                            testTag = "inapp_picker_new_folder"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = "Create new folder",
                                tint = glass.accent
                            )
                        }
                    }
                }

                if (!pickerState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = pickerState.errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = glass.danger
                    )
                }

                // Directory list
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 240.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = glass.glassSurface.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, glass.glassBorder)
                ) {
                    if (pickerState.subdirectories.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (!storageSnapshot.hasAllFilesAccess) {
                                Text(
                                    text = "Storage permission is needed to browse folders and save files here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                                Button(
                                    onClick = onRequestAllFilesAccess,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = glass.accent,
                                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                                    ),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("inapp_picker_empty_grant_button")
                                ) {
                                    Text(
                                        text = "Grant Storage Access",
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                OutlinedButton(
                                    onClick = onOpenSystemFolderPicker,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("inapp_picker_system_saf_button")
                                ) {
                                    Text("Pick via System SAF")
                                }
                            } else {
                                Text(
                                    text = "No subfolders here (tap Confirm below to use this folder, or + to create one)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.textSecondary,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(pickerState.subdirectories) { folderName ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onEnterFolder(folderName) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.Folder,
                                        contentDescription = null,
                                        tint = glass.accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = folderName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("inapp_picker_cancel_button")
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = onConfirmSelection,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = glass.accent,
                            contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("inapp_picker_confirm_button")
                    ) {
                        Text(
                            text = if (pickerState.purpose == InAppStoragePickerPurpose.SAVE_DOWNLOAD_FILE) {
                                "Save Here"
                            } else {
                                "Use This Folder"
                            },
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageModeOptionChip(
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
