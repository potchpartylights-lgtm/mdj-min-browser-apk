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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.data.preferences.SecurityPreferencesData
import com.mdj.minibrowser.domain.BiometricCapabilityStatus
import com.mdj.minibrowser.ui.PasswordPromptState
import com.mdj.minibrowser.ui.SecurityFeedbackState
import com.mdj.minibrowser.ui.components.GlassIconButton
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.components.MdjAmbientBackdrop
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors

@Composable
fun SecuritySettingsOverlay(
    securityPreferences: SecurityPreferencesData,
    biometricCapability: BiometricCapabilityStatus,
    isVaultUnlocked: Boolean,
    protectedBookmarkCount: Int,
    savedPasswordCount: Int = 0,
    feedback: SecurityFeedbackState,
    onSaveOrUpdatePassword: (current: String, newPass: String, confirm: String) -> Unit,
    onRemovePassword: (current: String) -> Unit,
    onToggleBiometrics: (Boolean) -> Unit,
    onToggleHistoryLock: (Boolean) -> Unit,
    onLockVault: () -> Unit,
    onUnlockVault: () -> Unit,
    onOpenPasswordManager: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalMdjGlassColors.current
    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPasswords by remember { mutableStateOf(false) }

    LaunchedEffect(feedback.successMessage) {
        if (!feedback.successMessage.isNullOrBlank()) {
            currentPassword = ""
            newPassword = ""
            confirmPassword = ""
        }
    }

    val visualTransformation = if (showPasswords) {
        VisualTransformation.None
    } else {
        PasswordVisualTransformation()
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
                        icon = Icons.Rounded.Security,
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 40.dp,
                        iconSize = 21.dp,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Text(
                        text = "Security & Lock",
                        style = MaterialTheme.typography.headlineSmall,
                        color = glass.textPrimary
                    )
                }
                GlassSurface(shape = CircleShape, elevation = 4.dp) {
                    GlassIconButton(
                        onClick = onDismiss,
                        testTag = "dismiss_security_settings"
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close security settings",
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
                // Status summary card
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    strong = true
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlossyFeatureBadge(
                            icon = if (securityPreferences.isConfigured) {
                                Icons.Rounded.Lock
                            } else {
                                Icons.Rounded.Shield
                            },
                            accentColor = if (securityPreferences.isConfigured) {
                                glass.secureBadge
                            } else {
                                glass.accent
                            },
                            contentDescription = null,
                            size = 44.dp,
                            iconSize = 22.dp,
                            shape = CircleShape
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (securityPreferences.isConfigured) {
                                    "Privacy Lock Active"
                                } else {
                                    "Privacy Lock Off"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = glass.textPrimary
                            )
                            Text(
                                text = "$protectedBookmarkCount protected bookmark(s) • History lock ${
                                    if (securityPreferences.isConfigured && securityPreferences.historyLockEnabled) {
                                        "on"
                                    } else {
                                        "off"
                                    }
                                }",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                        if (securityPreferences.isConfigured &&
                            (protectedBookmarkCount > 0 || securityPreferences.historyLockEnabled)
                        ) {
                            OutlinedButton(
                                onClick = if (isVaultUnlocked) onLockVault else onUnlockVault,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("security_vault_toggle")
                            ) {
                                Text(if (isVaultUnlocked) "Lock" else "Unlock")
                            }
                        }
                    }
                }

                // Saved Passwords Card
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenPasswordManager)
                        .testTag("security_open_password_manager"),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlossyFeatureBadge(
                            icon = Icons.Rounded.Key,
                            accentColor = glass.accent,
                            contentDescription = "Saved Passwords",
                            size = 42.dp,
                            iconSize = 21.dp,
                            shape = RoundedCornerShape(13.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Universal Password Manager",
                                style = MaterialTheme.typography.titleSmall,
                                color = glass.textPrimary
                            )
                            Text(
                                text = "$savedPasswordCount saved login(s) • Encrypted & auto-fill ready",
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = glass.accent
                        )
                    }
                }

                // Lock Browsing History Toggle Card
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlossyFeatureBadge(
                            icon = Icons.Rounded.History,
                            accentColor = glass.accent,
                            contentDescription = "Browsing history lock",
                            size = 42.dp,
                            iconSize = 21.dp,
                            shape = RoundedCornerShape(13.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Lock Browsing History",
                                style = MaterialTheme.typography.titleSmall,
                                color = glass.textPrimary
                            )
                            Text(
                                text = if (securityPreferences.isConfigured) {
                                    "Require password or biometrics to open browsing history"
                                } else {
                                    "Automatically locks history once password or biometrics is set"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                        Switch(
                            checked = securityPreferences.historyLockEnabled,
                            onCheckedChange = onToggleHistoryLock,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = glass.accent
                            ),
                            modifier = Modifier.testTag("security_history_lock_switch")
                        )
                    }
                }

                // Biometrics Toggle Card
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        GlossyFeatureBadge(
                            icon = Icons.Rounded.Fingerprint,
                            accentColor = glass.accent,
                            contentDescription = "Biometrics",
                            size = 42.dp,
                            iconSize = 21.dp,
                            shape = RoundedCornerShape(13.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Biometric Unlock",
                                style = MaterialTheme.typography.titleSmall,
                                color = glass.textPrimary
                            )
                            val capabilityText = when (biometricCapability) {
                                BiometricCapabilityStatus.AVAILABLE ->
                                    "Use fingerprint or face to unlock protected bookmarks"
                                BiometricCapabilityStatus.NONE_ENROLLED ->
                                    "No biometrics enrolled in Android Settings"
                                BiometricCapabilityStatus.UNAVAILABLE ->
                                    "Biometric hardware unavailable on this device"
                            }
                            Text(
                                text = capabilityText,
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.textSecondary
                            )
                        }
                        Switch(
                            checked = securityPreferences.biometricsEnabled,
                            onCheckedChange = onToggleBiometrics,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = glass.accent
                            ),
                            modifier = Modifier.testTag("security_biometrics_switch")
                        )
                    }
                }

                // Password Setup / Update / Remove Card
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp)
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
                            Text(
                                text = if (securityPreferences.hasPassword) {
                                    "Change or Remove Password"
                                } else {
                                    "Set Up Access Password"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = glass.textPrimary
                            )
                            GlassIconButton(
                                onClick = { showPasswords = !showPasswords },
                                testTag = "security_toggle_password_visibility"
                            ) {
                                MdjGlossyIcon(
                                    imageVector = if (showPasswords) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = if (showPasswords) {
                                        "Hide passwords"
                                    } else {
                                        "Show passwords"
                                    },
                                    tint = glass.textSecondary
                                )
                            }
                        }

                        if (!feedback.errorMessage.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("security_feedback_error"),
                                shape = RoundedCornerShape(12.dp),
                                color = glass.danger.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, glass.danger.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = feedback.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.danger,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        } else if (!feedback.successMessage.isNullOrBlank()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("security_feedback_success"),
                                shape = RoundedCornerShape(12.dp),
                                color = glass.secureBadge.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, glass.secureBadge.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = feedback.successMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = glass.secureBadge,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }

                        if (securityPreferences.hasPassword) {
                            OutlinedTextField(
                                value = currentPassword,
                                onValueChange = { currentPassword = it },
                                label = { Text("Current password") },
                                singleLine = true,
                                visualTransformation = visualTransformation,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = ImeAction.Next
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("security_current_password_input")
                            )
                        }

                        OutlinedTextField(
                            value = newPassword,
                            onValueChange = { newPassword = it },
                            label = {
                                Text(
                                    if (securityPreferences.hasPassword) {
                                        "New password (min 4 chars)"
                                    } else {
                                        "Password (min 4 chars)"
                                    }
                                )
                            },
                            singleLine = true,
                            visualTransformation = visualTransformation,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Next
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("security_new_password_input")
                        )

                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it },
                            label = { Text("Confirm password") },
                            singleLine = true,
                            visualTransformation = visualTransformation,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    onSaveOrUpdatePassword(
                                        currentPassword,
                                        newPassword,
                                        confirmPassword
                                    )
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("security_confirm_password_input")
                        )

                        Button(
                            onClick = {
                                onSaveOrUpdatePassword(
                                    currentPassword,
                                    newPassword,
                                    confirmPassword
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = glass.accent,
                                contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("security_save_password_button")
                        ) {
                            Text(
                                text = if (securityPreferences.hasPassword) {
                                    "Update Password"
                                } else {
                                    "Save Password"
                                },
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        if (securityPreferences.hasPassword) {
                            OutlinedButton(
                                onClick = { onRemovePassword(currentPassword) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("security_remove_password_button")
                            ) {
                                Text("Remove Password", color = glass.danger)
                            }
                        }
                    }
                }

                // Helpful usage note
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text(
                        text = "How privacy protection works: Once a password or biometrics is set up, browsing history is automatically locked and protected bookmarks can be locked via the lock icon in Bookmarks. Protected items stay hidden until unlocked and re-lock when leaving the app.",
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.textSecondary,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PasswordUnlockDialog(
    promptState: PasswordPromptState,
    onSubmitPassword: (String) -> Unit,
    onUseBiometrics: () -> Unit,
    onDismiss: () -> Unit
) {
    val glass = LocalMdjGlassColors.current
    var password by remember(promptState.reason) { mutableStateOf("") }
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
                .widthIn(max = 440.dp)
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
                        icon = Icons.Rounded.LockOpen,
                        accentColor = glass.accent,
                        contentDescription = null,
                        size = 36.dp,
                        iconSize = 18.dp,
                        shape = CircleShape
                    )
                    Text(
                        text = "Unlock Protected Bookmark",
                        style = MaterialTheme.typography.titleMedium,
                        color = glass.textPrimary
                    )
                }

                Text(
                    text = promptState.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Enter password") },
                    singleLine = true,
                    isError = !promptState.errorMessage.isNullOrBlank(),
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
                                contentDescription = if (showPassword) {
                                    "Hide password"
                                } else {
                                    "Show password"
                                },
                                tint = glass.textSecondary
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onSubmitPassword(password) }
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("unlock_password_input")
                )

                if (!promptState.errorMessage.isNullOrBlank()) {
                    Text(
                        text = promptState.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = glass.danger,
                        modifier = Modifier.testTag("unlock_password_error")
                    )
                }

                Button(
                    onClick = { onSubmitPassword(password) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("unlock_password_submit")
                ) {
                    Text("Unlock", fontWeight = FontWeight.SemiBold)
                }

                if (promptState.allowBiometrics) {
                    OutlinedButton(
                        onClick = onUseBiometrics,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("unlock_use_biometrics_button")
                    ) {
                        MdjGlossyIcon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Use Biometrics")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("unlock_password_cancel")
                    ) {
                        Text("Cancel", color = glass.textSecondary)
                    }
                }
            }
        }
    }
}
