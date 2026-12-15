package com.mdj.minibrowser.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.ui.components.MdjGlossyIcon
import kotlinx.coroutines.delay

@Composable
internal fun BoxScope.MediaSeekFeedbackOverlay(
    deltaSeconds: Int?,
    nonce: Long,
    onTimeout: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(nonce, deltaSeconds) {
        if (deltaSeconds != null && deltaSeconds != 0) {
            delay(750L)
            onTimeout()
        }
    }

    val isRewind = (deltaSeconds ?: 0) < 0
    val alignment = if (isRewind) Alignment.CenterStart else Alignment.CenterEnd

    AnimatedVisibility(
        visible = deltaSeconds != null && deltaSeconds != 0,
        enter = fadeIn() + scaleIn(initialScale = 0.85f),
        exit = fadeOut() + scaleOut(targetScale = 0.9f),
        modifier = modifier
            .align(alignment)
            .padding(horizontal = 28.dp)
    ) {
        val seconds = deltaSeconds ?: return@AnimatedVisibility
        val label = if (seconds < 0) "${seconds}s" else "+${seconds}s"
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.Black.copy(alpha = 0.72f),
            shadowElevation = 6.dp,
            modifier = Modifier.testTag("media_seek_feedback_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MdjGlossyIcon(
                    imageVector = if (seconds < 0) Icons.Rounded.Replay5 else Icons.Rounded.Forward5,
                    contentDescription = if (seconds < 0) "Rewind 5 seconds" else "Forward 5 seconds",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }
    }
}
