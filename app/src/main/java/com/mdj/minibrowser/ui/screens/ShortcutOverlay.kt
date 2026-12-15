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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.domain.BrowserUrlUtils
import com.mdj.minibrowser.domain.ShortcutActionType
import com.mdj.minibrowser.domain.WebsiteShortcut
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyColorOrb
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.GlossyShortcutBadge
import com.mdj.minibrowser.ui.components.MdjAmbientBackdrop
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors

val SHORTCUT_ACCENT_PALETTE = listOf(
    0xFF38BDF8L,
    0xFF818CF8L,
    0xFF2DD4BFL,
    0xFFF43F5EL,
    0xFFFB923CL,
    0xFF94A3B8L
)

@Composable
fun ShortcutSettingsOverlay(
    shortcuts: List<WebsiteShortcut>,
    onAddShortcut: (title: String, url: String, badge: String, accentHex: Long, actionType: ShortcutActionType) -> Unit,
    onUpdateShortcut: (id: String, title: String, url: String, badge: String, accentHex: Long, actionType: ShortcutActionType) -> Unit,
    onRemoveShortcut: (String) -> Unit,
    onMoveShortcut: (String, Int) -> Unit,
    onResetDefaults: () -> Unit,
    onLaunchShortcut: (WebsiteShortcut) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    var showAddDialog by remember { mutableStateOf(false) }
    var editingShortcut by remember { mutableStateOf<WebsiteShortcut?>(null) }
    var showConfirmReset by remember { mutableStateOf(false) }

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
                        icon = Icons.Rounded.Apps,
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 40.dp,
                        iconSize = 21.dp
                    )
                    Text(
                        text = "Quick Shortcuts",
                        style = MaterialTheme.typography.headlineSmall,
                        color = glass.textPrimary
                    )
                }
                GlassSurface(shape = CircleShape, elevation = 4.dp) {
                    GlassIconButton(
                        onClick = onDismiss,
                        testTag = "dismiss_shortcut_settings"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close quick shortcuts settings",
                            tint = glass.textPrimary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .testTag("shortcuts_add_button")
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Shortcut", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { showConfirmReset = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("shortcuts_reset_button")
                ) {
                    MdjGlossyIcon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (shortcuts.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "No Quick Shortcuts",
                                style = MaterialTheme.typography.titleMedium,
                                color = glass.textPrimary
                            )
                            Text(
                                text = "Tap Add Shortcut above to pin websites or browser actions to your dashboard.",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 28.dp)
                ) {
                    itemsIndexed(shortcuts, key = { _, item -> item.id }) { index, shortcut ->
                        val accentColor = Color(shortcut.accentHex)
                        GlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable { onLaunchShortcut(shortcut) }
                                .testTag("shortcut_settings_item_${shortcut.id}"),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                GlossyShortcutBadge(
                                    badgeText = shortcut.badgeText,
                                    accentColor = accentColor,
                                    actionType = shortcut.actionType,
                                    size = 42.dp,
                                    cornerRadius = 13.dp,
                                    labelStyle = MaterialTheme.typography.labelLarge
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = shortcut.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (shortcut.actionType == ShortcutActionType.OPEN_URL) {
                                            BrowserUrlUtils.extractHost(shortcut.url)
                                        } else {
                                            "Action • ${shortcut.actionType.label}"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                GlassIconButton(
                                    onClick = { onMoveShortcut(shortcut.id, -1) },
                                    enabled = index > 0,
                                    testTag = "shortcut_move_up_${shortcut.id}"
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "Move ${shortcut.title} up",
                                        tint = if (index > 0) glass.textPrimary else glass.textSecondary.copy(alpha = 0.3f)
                                    )
                                }
                                GlassIconButton(
                                    onClick = { onMoveShortcut(shortcut.id, 1) },
                                    enabled = index < shortcuts.lastIndex,
                                    testTag = "shortcut_move_down_${shortcut.id}"
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Move ${shortcut.title} down",
                                        tint = if (index < shortcuts.lastIndex) glass.textPrimary else glass.textSecondary.copy(alpha = 0.3f)
                                    )
                                }
                                GlassIconButton(
                                    onClick = { editingShortcut = shortcut },
                                    testTag = "shortcut_edit_${shortcut.id}"
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit ${shortcut.title}",
                                        tint = glass.accent,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                GlassIconButton(
                                    onClick = { onRemoveShortcut(shortcut.id) },
                                    testTag = "shortcut_delete_${shortcut.id}"
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${shortcut.title}",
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

        if (showConfirmReset) {
            AlertDialog(
                onDismissRequest = { showConfirmReset = false },
                title = { Text("Restore default shortcuts?") },
                text = { Text("Replaces your current shortcut list with MDJ Mini Browser's default quick shortcuts.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showConfirmReset = false
                            onResetDefaults()
                        }
                    ) {
                        Text("Restore", color = glass.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showConfirmReset = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (showAddDialog) {
            ShortcutEditorDialog(
                initialShortcut = null,
                onSave = { title, url, badge, accentHex, actionType ->
                    showAddDialog = false
                    onAddShortcut(title, url, badge, accentHex, actionType)
                },
                onDismiss = { showAddDialog = false }
            )
        }

        editingShortcut?.let { current ->
            ShortcutEditorDialog(
                initialShortcut = current,
                onSave = { title, url, badge, accentHex, actionType ->
                    editingShortcut = null
                    onUpdateShortcut(current.id, title, url, badge, accentHex, actionType)
                },
                onDismiss = { editingShortcut = null }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShortcutEditorDialog(
    initialShortcut: WebsiteShortcut?,
    onSave: (title: String, url: String, badge: String, accentHex: Long, actionType: ShortcutActionType) -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var actionType by remember(initialShortcut) {
        mutableStateOf(initialShortcut?.actionType ?: ShortcutActionType.OPEN_URL)
    }
    var title by remember(initialShortcut) {
        mutableStateOf(initialShortcut?.title.orEmpty())
    }
    var url by remember(initialShortcut) {
        mutableStateOf(initialShortcut?.url.orEmpty())
    }
    var badge by remember(initialShortcut) {
        mutableStateOf(initialShortcut?.badgeText.orEmpty())
    }
    var accentHex by remember(initialShortcut) {
        mutableLongStateOf(initialShortcut?.accentHex ?: SHORTCUT_ACCENT_PALETTE.first())
    }
    var validationError by remember(initialShortcut) {
        mutableStateOf<String?>(null)
    }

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
                .widthIn(max = 480.dp)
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
                Text(
                    text = if (initialShortcut == null) "Add Quick Shortcut" else "Edit / Replace Shortcut",
                    style = MaterialTheme.typography.titleMedium,
                    color = glass.textPrimary
                )

                Text(
                    text = "Destination Type",
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.textSecondary
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ShortcutActionType.entries.forEach { option ->
                        val selected = option == actionType
                        Surface(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val previousDefault = actionType.label
                                    val previousBadge = actionType.defaultBadge
                                    actionType = option
                                    validationError = null
                                    if (option != ShortcutActionType.OPEN_URL &&
                                        (title.isBlank() || title == previousDefault)
                                    ) {
                                        title = option.label
                                    }
                                    if (badge.isBlank() || badge == previousBadge) {
                                        badge = option.defaultBadge
                                    }
                                }
                                .testTag("shortcut_action_${option.name.lowercase()}"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                glass.accent.copy(alpha = 0.22f)
                            } else {
                                glass.glassSurface.copy(alpha = 0.45f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (selected) glass.accent else glass.glassBorder
                            )
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) glass.accent else glass.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        validationError = null
                    },
                    label = { Text("Shortcut Name") },
                    placeholder = {
                        Text(
                            if (actionType == ShortcutActionType.OPEN_URL) {
                                "e.g. Wikipedia"
                            } else {
                                actionType.label
                            }
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_editor_title_input")
                )

                if (actionType == ShortcutActionType.OPEN_URL) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = {
                            url = it
                            validationError = null
                        },
                        label = { Text("Website URL") },
                        placeholder = { Text("https://example.com") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("shortcut_editor_url_input")
                    )
                }

                OutlinedTextField(
                    value = badge,
                    onValueChange = { badge = it.take(3) },
                    label = { Text("Icon Label (up to 3 chars)") },
                    placeholder = { Text(actionType.defaultBadge) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("shortcut_editor_badge_input")
                )

                Text(
                    text = "Accent Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = glass.textSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SHORTCUT_ACCENT_PALETTE.forEach { hex ->
                        val color = Color(hex)
                        val selected = hex == accentHex
                        GlossyColorOrb(
                            color = color,
                            selected = selected,
                            contentDescription = "Select accent color",
                            onClick = { accentHex = hex },
                            modifier = Modifier.testTag("shortcut_color_${hex.toString(16)}")
                        )
                    }
                }

                validationError?.let { errorText ->
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.danger
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("shortcut_editor_cancel_button")
                    ) {
                        Text("Cancel", color = glass.textSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (actionType == ShortcutActionType.OPEN_URL) {
                                val trimmedUrl = url.trim()
                                if (trimmedUrl.isBlank()) {
                                    validationError = "Please enter a website URL."
                                    return@Button
                                }
                                val resolved = BrowserUrlUtils.resolveInput(trimmedUrl)
                                if (!BrowserUrlUtils.isAllowedWebUrl(resolved)) {
                                    validationError = "Enter a valid HTTP/HTTPS web address."
                                    return@Button
                                }
                                onSave(title, resolved, badge, accentHex, actionType)
                            } else {
                                onSave(
                                    title.ifBlank { actionType.label },
                                    "",
                                    badge.ifBlank { actionType.defaultBadge },
                                    accentHex,
                                    actionType
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = glass.accent,
                            contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                        ),
                        modifier = Modifier.testTag("shortcut_editor_save_button")
                    ) {
                        Text(if (initialShortcut == null) "Add" else "Save")
                    }
                }
            }
        }
    }
}
