package com.mdj.minibrowser.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.data.preferences.PasswordManagerPreferences
import com.mdj.minibrowser.domain.SavedCredentialSummary
import com.mdj.minibrowser.ui.AutofillSuggestionState
import com.mdj.minibrowser.ui.PasswordSavePromptState
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.MdjAmbientBackdrop
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors

@Composable
fun AutofillSuggestionBar(
    suggestion: AutofillSuggestionState,
    onFillSingleAccount: (SavedCredentialSummary) -> Unit,
    onOpenAccountPicker: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    val singleAccount = suggestion.accounts.singleOrNull()

    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("autofill_suggestion_bar"),
        shape = RoundedCornerShape(20.dp),
        strong = true,
        elevation = 12.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlossyFeatureBadge(
                icon = Icons.Rounded.Key,
                accentColor = glass.accent,
                contentDescription = "Saved login available",
                size = 36.dp,
                iconSize = 18.dp,
                shape = CircleShape
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (singleAccount != null) {
                        singleAccount.username.ifBlank { "Saved account" }
                    } else {
                        "${suggestion.accounts.size} saved accounts"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = glass.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (suggestion.hasPasswordField) {
                        "${suggestion.host} • Fills fields only"
                    } else {
                        "${suggestion.host} • Step 1 username"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (singleAccount != null) {
                Button(
                    onClick = { onFillSingleAccount(singleAccount) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("autofill_fill_single_button")
                ) {
                    Text("Fill", fontWeight = FontWeight.SemiBold)
                }
            } else {
                Button(
                    onClick = onOpenAccountPicker,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("autofill_choose_account_button")
                ) {
                    Text("Choose", fontWeight = FontWeight.SemiBold)
                }
            }

            GlassIconButton(
                onClick = onDismiss,
                testTag = "autofill_dismiss_button"
            ) {
                MdjGlossyIcon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dismiss autofill suggestion",
                    tint = glass.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun AutofillAccountPickerDialog(
    suggestion: AutofillSuggestionState,
    onSelectAccount: (SavedCredentialSummary) -> Unit,
    onManagePasswords: () -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.54f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .testTag("autofill_account_picker_dialog"),
                shape = RoundedCornerShape(26.dp),
                strong = true,
                elevation = 18.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        GlossyFeatureBadge(
                            icon = Icons.Rounded.Key,
                            accentColor = glass.accent,
                            contentDescription = null,
                            size = 36.dp,
                            iconSize = 18.dp,
                            shape = CircleShape
                        )
                        Column {
                            Text(
                                text = "Select Account to Fill",
                                style = MaterialTheme.typography.titleMedium,
                                color = glass.textPrimary
                            )
                            Text(
                                text = suggestion.host,
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    GlassIconButton(
                        onClick = onDismiss,
                        testTag = "account_picker_close"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close account picker",
                            tint = glass.textSecondary
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    suggestion.accounts.forEach { account ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onSelectAccount(account) }
                                .testTag("autofill_account_option_${account.id}"),
                            shape = RoundedCornerShape(16.dp),
                            color = glass.glassSurface.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, glass.glassBorder)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                GlossyFeatureBadge(
                                    icon = Icons.Rounded.Person,
                                    accentColor = glass.accent,
                                    contentDescription = null,
                                    size = 36.dp,
                                    iconSize = 18.dp,
                                    shape = CircleShape
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = account.username.ifBlank { "(No username)" },
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${account.host} • ••••••••",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = glass.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "Fill",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = glass.accent
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "MDJ only fills the username and password. Tap the site's Sign In button yourself when ready.",
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onManagePasswords,
                        modifier = Modifier.testTag("account_picker_manage_passwords")
                    ) {
                        Text("Manage Passwords", color = glass.accent)
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("account_picker_cancel")
                    ) {
                        Text("Cancel", color = glass.textSecondary)
                    }
                }
            }
        }
    }
}
}

@Composable
fun SavePasswordPromptCard(
    prompt: PasswordSavePromptState,
    onSave: (editedUsername: String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    var usernameText by remember(prompt) { mutableStateOf(prompt.username) }
    var showPassword by remember(prompt) { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.44f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onDismiss)
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding()
                .padding(18.dp),
            contentAlignment = Alignment.BottomCenter
        ) {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .pointerInput(Unit) { detectTapGestures { } }
                    .testTag("save_password_prompt_card"),
                shape = RoundedCornerShape(26.dp),
                strong = true,
                elevation = 18.dp
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        GlossyFeatureBadge(
                            icon = Icons.Rounded.Key,
                            accentColor = glass.secureBadge,
                            contentDescription = null,
                            size = 38.dp,
                            iconSize = 20.dp,
                            shape = CircleShape
                        )
                        Column {
                            Text(
                                text = if (prompt.isUpdate) {
                                    "Update password?"
                                } else {
                                    "Save password?"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = glass.textPrimary
                            )
                            Text(
                                text = prompt.host,
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    GlassIconButton(
                        onClick = onDismiss,
                        testTag = "save_password_close_button"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close save prompt",
                            tint = glass.textSecondary
                        )
                    }
                }

                OutlinedTextField(
                    value = usernameText,
                    onValueChange = { usernameText = it },
                    label = { Text("Username or Email") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("save_password_username_input")
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = glass.glassSurface.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, glass.glassBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Password",
                                style = MaterialTheme.typography.labelSmall,
                                color = glass.textSecondary
                            )
                            Text(
                                text = if (showPassword) {
                                    prompt.password
                                } else {
                                    "•".repeat(prompt.password.length.coerceIn(6, 16))
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = glass.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        GlassIconButton(
                            onClick = { showPassword = !showPassword },
                            testTag = "save_password_toggle_visibility"
                        ) {
                            MdjGlossyIcon(
                                imageVector = if (showPassword) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (showPassword) {
                                    "Hide password"
                                } else {
                                    "Show password"
                                },
                                tint = glass.textSecondary
                            )
                        }
                    }
                }

                Text(
                    text = "Encrypted on this device. Future visits let you select and fill fields without auto-logging in.",
                    style = MaterialTheme.typography.labelSmall,
                    color = glass.textSecondary
                )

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
                            .testTag("save_password_dismiss_button")
                    ) {
                        Text("Not Now", color = glass.textSecondary)
                    }
                    Button(
                        onClick = { onSave(usernameText) },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = glass.accent,
                            contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("save_password_confirm_button")
                    ) {
                        Text(
                            text = if (prompt.isUpdate) "Update" else "Save",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}
}

@Composable
fun PasswordManagerOverlay(
    credentials: List<SavedCredentialSummary>,
    preferences: PasswordManagerPreferences,
    revealedPasswords: Map<Long, String>,
    isSecurityConfigured: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleOfferSave: (Boolean) -> Unit,
    onRevealOrHidePassword: (Long) -> Unit,
    onCopyUsername: (String) -> Unit,
    onCopyPassword: (Long) -> Unit,
    onSaveCredential: (website: String, username: String, password: String, existingId: Long?) -> Unit,
    onDeleteCredential: (Long) -> Unit,
    onClearAllCredentials: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    var searchQuery by remember { mutableStateOf("") }
    var editingCredential by remember { mutableStateOf<SavedCredentialSummary?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var confirmDeleteTarget by remember { mutableStateOf<SavedCredentialSummary?>(null) }

    val filtered = remember(credentials, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            credentials
        } else {
            credentials.filter {
                it.host.lowercase().contains(q) ||
                    it.registrableDomain.lowercase().contains(q) ||
                    it.username.lowercase().contains(q)
            }
        }
    }

    if (showAddDialog || editingCredential != null) {
        val target = editingCredential
        val initialPassword = if (target != null) {
            revealedPasswords[target.id].orEmpty()
        } else {
            ""
        }
        EditCredentialDialog(
            existing = target,
            initialPassword = initialPassword,
            onSave = { site, user, pass ->
                onSaveCredential(site, user, pass, target?.id)
                showAddDialog = false
                editingCredential = null
            },
            onDismiss = {
                showAddDialog = false
                editingCredential = null
            }
        )
    }

    confirmDeleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDeleteTarget = null },
            title = { Text("Delete saved password?") },
            text = {
                Text("Remove saved login for ${target.username.ifBlank { "account" }} on ${target.host}?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteCredential(target.id)
                        confirmDeleteTarget = null
                    }
                ) {
                    Text("Delete", color = glass.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteTarget = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("Clear all saved passwords?") },
            text = {
                Text("Permanently removes all ${credentials.size} saved website logins from encrypted device storage.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAllCredentials()
                        confirmClearAll = false
                    }
                ) {
                    Text("Clear All", color = glass.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("Cancel")
                }
            }
        )
    }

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
                        icon = Icons.Rounded.Key,
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 40.dp,
                        iconSize = 21.dp,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Column {
                        Text(
                            text = "Saved Passwords",
                            style = MaterialTheme.typography.headlineSmall,
                            color = glass.textPrimary
                        )
                        Text(
                            text = "${credentials.size} saved • Encrypted locally",
                            style = MaterialTheme.typography.labelSmall,
                            color = glass.secureBadge
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = { showAddDialog = true },
                            testTag = "password_manager_add_button"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Add saved login",
                                tint = glass.accent
                            )
                        }
                    }
                    GlassSurface(shape = CircleShape, elevation = 4.dp) {
                        GlassIconButton(
                            onClick = onDismiss,
                            testTag = "dismiss_password_manager"
                        ) {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Close password manager",
                                tint = glass.textPrimary
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        strong = true
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Universal Password Autofill",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary
                                    )
                                    Text(
                                        text = "Detect login forms on any website and offer to fill",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary
                                    )
                                }
                                Switch(
                                    checked = preferences.enabled,
                                    onCheckedChange = onToggleEnabled,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = glass.accent
                                    ),
                                    modifier = Modifier.testTag("password_manager_enabled_switch")
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Offer to Save Passwords",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = glass.textPrimary
                                    )
                                    Text(
                                        text = "Prompt after submitting website login forms",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = glass.textSecondary
                                    )
                                }
                                Switch(
                                    checked = preferences.offerToSave,
                                    onCheckedChange = onToggleOfferSave,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = glass.accent
                                    ),
                                    modifier = Modifier.testTag("password_manager_offer_save_switch")
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onOpenSecuritySettings),
                                shape = RoundedCornerShape(12.dp),
                                color = glass.glassSurface.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, glass.glassBorder)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MdjGlossyIcon(
                                        imageVector = if (isSecurityConfigured) {
                                            Icons.Rounded.Lock
                                        } else {
                                            Icons.Rounded.Shield
                                        },
                                        contentDescription = null,
                                        tint = if (isSecurityConfigured) glass.secureBadge else glass.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (isSecurityConfigured) {
                                            "Vault Lock Active • Passwords require unlock to view or fill"
                                        } else {
                                            "Tip: Set a Password or Biometric Lock in Security Settings"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = glass.textSecondary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search website or username") },
                        leadingIcon = {
                            MdjGlossyIcon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                GlassIconButton(onClick = { searchQuery = "" }) {
                                    MdjGlossyIcon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search"
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("password_manager_search_input")
                    )
                }

                if (filtered.isEmpty()) {
                    item {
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
                                GlossyFeatureBadge(
                                    icon = Icons.Rounded.Key,
                                    accentColor = glass.accent,
                                    contentDescription = null,
                                    size = 56.dp,
                                    iconSize = 28.dp,
                                    shape = CircleShape
                                )
                                Text(
                                    text = if (credentials.isEmpty()) {
                                        "No saved passwords yet"
                                    } else {
                                        "No matching accounts"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = glass.textPrimary
                                )
                                Text(
                                    text = if (credentials.isEmpty()) {
                                        "Sign in on any website or tap + to save credentials. MDJ fills forms safely without ever pressing Login automatically."
                                    } else {
                                        "Try searching with a different domain or username."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        val revealed = revealedPasswords[item.id]
                        GlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("credential_card_${item.id}"),
                            shape = RoundedCornerShape(20.dp)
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
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.host,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = glass.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = item.username.ifBlank { "(No username)" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = glass.accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (item.isHttps) {
                                            glass.secureBadge.copy(alpha = 0.14f)
                                        } else {
                                            glass.warningBadge.copy(alpha = 0.14f)
                                        }
                                    ) {
                                        Text(
                                            text = if (item.isHttps) "HTTPS" else "HTTP",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (item.isHttps) glass.secureBadge else glass.warningBadge,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = glass.glassSurface.copy(alpha = 0.45f)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = revealed ?: "••••••••••••",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = glass.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("credential_password_text_${item.id}")
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            GlassIconButton(
                                                onClick = { onRevealOrHidePassword(item.id) },
                                                testTag = "credential_reveal_${item.id}"
                                            ) {
                                                MdjGlossyIcon(
                                                    imageVector = if (revealed != null) {
                                                        Icons.Rounded.VisibilityOff
                                                    } else {
                                                        Icons.Rounded.Visibility
                                                    },
                                                    contentDescription = if (revealed != null) {
                                                        "Hide password"
                                                    } else {
                                                        "Show password"
                                                    },
                                                    tint = glass.textSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            GlassIconButton(
                                                onClick = { onCopyPassword(item.id) },
                                                testTag = "credential_copy_pass_${item.id}"
                                            ) {
                                                MdjGlossyIcon(
                                                    imageVector = Icons.Rounded.ContentCopy,
                                                    contentDescription = "Copy password",
                                                    tint = glass.accent,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (item.username.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { onCopyUsername(item.username) },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("credential_copy_user_${item.id}")
                                        ) {
                                            Text("Copy User", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = { editingCredential = item },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("credential_edit_${item.id}")
                                    ) {
                                        MdjGlossyIcon(
                                            imageVector = Icons.Rounded.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Edit", style = MaterialTheme.typography.labelMedium)
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    GlassIconButton(
                                        onClick = { confirmDeleteTarget = item },
                                        testTag = "credential_delete_${item.id}"
                                    ) {
                                        MdjGlossyIcon(
                                            imageVector = Icons.Rounded.Delete,
                                            contentDescription = "Delete saved login",
                                            tint = glass.danger,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { confirmClearAll = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("password_manager_clear_all_button")
                        ) {
                            Text("Clear All Saved Passwords", color = glass.danger)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditCredentialDialog(
    existing: SavedCredentialSummary?,
    initialPassword: String,
    onSave: (website: String, username: String, password: String) -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var website by remember(existing) { mutableStateOf(existing?.originUrl ?: "") }
    var username by remember(existing) { mutableStateOf(existing?.username ?: "") }
    var password by remember(existing, initialPassword) { mutableStateOf(initialPassword) }
    var showPassword by remember { mutableStateOf(false) }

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
                .widthIn(max = 460.dp)
                .pointerInput(Unit) { detectTapGestures { } }
                .testTag("edit_credential_dialog"),
            shape = RoundedCornerShape(26.dp),
            strong = true,
            elevation = 18.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (existing != null) "Edit Saved Login" else "Add Saved Login",
                    style = MaterialTheme.typography.titleMedium,
                    color = glass.textPrimary
                )

                OutlinedTextField(
                    value = website,
                    onValueChange = { website = it },
                    label = { Text("Website or URL (e.g. example.com)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_credential_website_input")
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username or Email") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Email,
                        imeAction = ImeAction.Next
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_credential_username_input")
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(if (existing != null && initialPassword.isEmpty()) "New Password" else "Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        GlassIconButton(onClick = { showPassword = !showPassword }) {
                            MdjGlossyIcon(
                                imageVector = if (showPassword) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (website.isNotBlank() && password.isNotEmpty()) {
                                onSave(website, username, password)
                            }
                        }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("edit_credential_password_input")
                )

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
                            .testTag("edit_credential_cancel")
                    ) {
                        Text("Cancel", color = glass.textSecondary)
                    }
                    Button(
                        onClick = { onSave(website, username, password) },
                        enabled = website.isNotBlank() && password.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = glass.accent,
                            contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .testTag("edit_credential_save")
                    ) {
                        Text("Save", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
