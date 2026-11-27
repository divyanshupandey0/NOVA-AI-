package com.example.nova.features.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PresentToAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionState
import com.example.ui.theme.NovaDarkGreenContainer
import com.example.ui.theme.NovaErrorCoral
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaOutlineDark
import com.example.ui.theme.NovaOutlineGreenSubtle
import com.example.ui.theme.NovaSurfaceElevated

/**
 * Compact floating bottom dock with 5 neon-green minimal controls:
 * 1. Microphone (tap = Live or Offline voice; long-press = Offline Vosk toggle)
 * 2. Vision (CameraX)
 * 3. Screen Share (MediaProjection)
 * 4. Chat (Dedicated conversation screen)
 * 5. Mute (Mute/unmute and immediately stop active speech)
 */
@Composable
fun NovaBottomControls(
    audioState: AudioSessionState,
    audioOwner: AudioOwner,
    isScreenSharing: Boolean,
    isMuted: Boolean,
    isOnline: Boolean,
    onMicClick: () -> Unit,
    onMicLongClick: () -> Unit,
    onVisionClick: () -> Unit,
    onScreenShareClick: () -> Unit,
    onChatClick: () -> Unit,
    onMuteClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isListening = audioState == AudioSessionState.LISTENING_LIVE ||
        audioState == AudioSessionState.LISTENING_OFFLINE ||
        audioState == AudioSessionState.CONNECTING_LIVE ||
        audioOwner == AudioOwner.GEMINI_LIVE ||
        audioOwner == AudioOwner.VOSK_OFFLINE

    val infiniteTransition = rememberInfiniteTransition(label = "mic_pulse")
    val micPulseScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mic_pulse_scale"
    )

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = NovaSurfaceElevated,
        border = BorderStroke(1.dp, NovaOutlineDark),
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("nova_bottom_controls")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockControlItem(
                icon = if (isListening) Icons.Filled.Stop else Icons.Outlined.Mic,
                label = when {
                    audioOwner == AudioOwner.VOSK_OFFLINE -> "Offline"
                    isListening -> "Stop"
                    !isOnline -> "Offline"
                    else -> "Mic"
                },
                active = isListening,
                scaleModifier = if (isListening) micPulseScale else 1f,
                contentDesc = if (isListening) "Stop listening" else "Start voice listening (long press for offline mode)",
                testTag = "live_mic_button",
                onClick = onMicClick,
                onLongClick = onMicLongClick
            )

            DockControlItem(
                icon = Icons.Outlined.CameraAlt,
                label = "Vision",
                active = false,
                contentDesc = "Open camera vision",
                testTag = "vision_button",
                onClick = onVisionClick
            )

            DockControlItem(
                icon = Icons.Outlined.PresentToAll,
                label = if (isScreenSharing) "Live" else "Screen",
                active = isScreenSharing,
                contentDesc = "Open screen share",
                testTag = "screen_share_button",
                onClick = onScreenShareClick
            )

            DockControlItem(
                icon = Icons.AutoMirrored.Outlined.Chat,
                label = "Chat",
                active = false,
                contentDesc = "Open chat conversation",
                testTag = "open_chat_button",
                onClick = onChatClick
            )

            DockControlItem(
                icon = if (isMuted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                label = if (isMuted) "Muted" else "Mute",
                active = isMuted,
                isWarningActive = isMuted,
                contentDesc = if (isMuted) "Unmute assistant audio" else "Mute assistant audio",
                testTag = "mute_button",
                onClick = onMuteClick
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DockControlItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    isWarningActive: Boolean = false,
    scaleModifier: Float = 1f
) {
    val activeAccent = if (isWarningActive) NovaErrorCoral else NovaNeonGreen
    val containerColor by animateColorAsState(
        targetValue = when {
            active && isWarningActive -> NovaErrorCoral.copy(alpha = 0.16f)
            active -> NovaDarkGreenContainer
            else -> MaterialTheme.colorScheme.surface
        },
        animationSpec = tween(200),
        label = "dock_item_bg"
    )
    val iconColor by animateColorAsState(
        targetValue = if (active) activeAccent else MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
        animationSpec = tween(200),
        label = "dock_item_fg"
    )
    val borderColor = if (active) activeAccent.copy(alpha = 0.6f) else NovaOutlineGreenSubtle

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .scale(scaleModifier)
                .size(48.dp)
                .minimumInteractiveComponentSize()
                .testTag(testTag)
                .semantics { contentDescription = contentDesc }
                .combinedClickable(
                    role = Role.Button,
                    onClick = onClick,
                    onLongClick = onLongClick
                )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) activeAccent else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
