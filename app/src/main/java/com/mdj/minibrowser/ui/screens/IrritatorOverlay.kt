package com.mdj.minibrowser.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockClock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mdj.minibrowser.R
import com.mdj.minibrowser.irritator.IrritatorConfig
import com.mdj.minibrowser.irritator.IrritatorUiState
import com.mdj.minibrowser.ui.components.GlassSurface
import com.mdj.minibrowser.ui.components.GlossyFeatureBadge
import com.mdj.minibrowser.ui.theme.LocalMdjGlassColors

@Composable
fun IrritatorOverlay(
    state: IrritatorUiState,
    keepSystemBarsHiddenOnDispose: Boolean,
    onSubmitCode: (String) -> Unit,
    onRequestCodeByEmail: (Int) -> Unit,
    onRequestCodeByWhatsApp: (Int) -> Unit,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeStage = state.activeStage ?: return
    val glass = LocalMdjGlassColors.current
    var codeInput by rememberSaveable(activeStage) { mutableStateOf("") }

    // Block ordinary back navigation while IRRITATOR is visible
    BackHandler(enabled = true) {
        // Intentionally consumed so ordinary app controls cannot bypass IRRITATOR
    }

    ImmersiveIrritatorSystemUiEffect(
        enabled = true,
        keepSystemBarsHiddenOnDispose = keepSystemBarsHiddenOnDispose
    )

    LaunchedEffect(activeStage) {
        codeInput = ""
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.50f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent()
                    }
                }
            }
            .safeDrawingPadding()
            .imePadding()
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("irritator_overlay"),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .testTag("irritator_card"),
            shape = RoundedCornerShape(28.dp),
            strong = true,
            elevation = 18.dp,
            borderColor = if (state.isPermanentLockout) {
                glass.danger.copy(alpha = 0.72f)
            } else {
                glass.accent.copy(alpha = 0.55f)
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                GlossyFeatureBadge(
                    icon = if (state.isPermanentLockout) Icons.Rounded.Lock else Icons.Rounded.Coffee,
                    accentColor = if (state.isPermanentLockout) glass.danger else glass.warningBadge,
                    contentDescription = IrritatorConfig.TITLE,
                    size = 64.dp,
                    iconSize = 32.dp,
                    shape = CircleShape
                )

                Text(
                    text = IrritatorConfig.TITLE,
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                    color = glass.textPrimary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("irritator_title")
                )

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = (if (state.isPermanentLockout) glass.danger else glass.accent).copy(alpha = 0.16f),
                    modifier = Modifier.border(
                        width = 1.dp,
                        color = (if (state.isPermanentLockout) glass.danger else glass.accent).copy(alpha = 0.45f),
                        shape = RoundedCornerShape(999.dp)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (state.isPermanentLockout) {
                                Icons.Rounded.Lock
                            } else {
                                Icons.Rounded.LockClock
                            },
                            contentDescription = null,
                            tint = if (state.isPermanentLockout) glass.danger else glass.accent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = IrritatorConfig.formatStageLabel(activeStage),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = if (state.isPermanentLockout) glass.danger else glass.accent,
                            modifier = Modifier.testTag("irritator_stage_label")
                        )
                    }
                }

                if (state.isPermanentLockout) {
                    Text(
                        text = stringResource(R.string.irritator_stage_six_lockout_subtitle),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = glass.danger,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("irritator_lockout_badge")
                    )
                } else {
                    Text(
                        text = stringResource(
                            R.string.irritator_temporary_countdown_label,
                            state.overlayRemainingSeconds
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = glass.textSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("irritator_overlay_timer_label")
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = glass.canvasBackground.copy(alpha = 0.55f),
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = glass.glassBorder
                    )
                ) {
                    Text(
                        text = IrritatorConfig.CUSTOM_MESSAGE,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = glass.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp)
                            .testTag("irritator_custom_message")
                    )
                }

                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { updated ->
                        codeInput = updated
                        if (state.errorMessage != null) {
                            onClearError()
                        }
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.irritator_code_field_label)) },
                    placeholder = { Text(stringResource(R.string.irritator_code_field_placeholder)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = glass.accent
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { onSubmitCode(codeInput) }
                    ),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = glass.accent,
                        unfocusedBorderColor = glass.glassBorder,
                        focusedTextColor = glass.textPrimary,
                        unfocusedTextColor = glass.textPrimary,
                        cursorColor = glass.accent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("irritator_code_input")
                )

                val errorMsg = state.errorMessage
                if (!errorMsg.isNullOrBlank()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("irritator_error_banner"),
                        shape = RoundedCornerShape(14.dp),
                        color = glass.danger.copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(
                            width = 1.dp,
                            color = glass.danger.copy(alpha = 0.45f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = glass.danger,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = errorMsg,
                                style = MaterialTheme.typography.bodySmall,
                                color = glass.danger,
                                modifier = Modifier.testTag("irritator_error_text")
                            )
                        }
                    }
                }

                Button(
                    onClick = { onSubmitCode(codeInput) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = glass.accent,
                        contentColor = if (glass.isDark) Color(0xFF041E2E) else Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .height(50.dp)
                        .testTag("irritator_submit_button")
                ) {
                    Text(
                        text = stringResource(R.string.irritator_submit_code),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }

                Spacer(modifier = Modifier.height(2.dp))

                OutlinedButton(
                    onClick = { onRequestCodeByEmail(activeStage) },
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = glass.accent.copy(alpha = 0.55f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .height(50.dp)
                        .testTag("irritator_request_email_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Email,
                        contentDescription = null,
                        tint = glass.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.irritator_request_code_email),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = glass.textPrimary
                    )
                }

                OutlinedButton(
                    onClick = { onRequestCodeByWhatsApp(activeStage) },
                    shape = RoundedCornerShape(16.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        width = 1.dp,
                        color = glass.secureBadge.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .testTag("irritator_request_whatsapp_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Chat,
                        contentDescription = null,
                        tint = glass.secureBadge,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.irritator_request_code_whatsapp),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = glass.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun ImmersiveIrritatorSystemUiEffect(
    enabled: Boolean,
    keepSystemBarsHiddenOnDispose: Boolean
) {
    val context = LocalContext.current
    val view = LocalView.current

    DisposableEffect(enabled) {
        val activity = context.findHostActivity()
        val window = activity?.window

        if (enabled && window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }

        onDispose {
            if (enabled && window != null && !keepSystemBarsHiddenOnDispose) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }
}
