package com.example.nova.features.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionState
import com.example.ui.theme.NovaErrorCoral
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaWarningAmber

/**
 * Dynamic status readout displayed directly beneath the NOVA Orb.
 * Shows Ready, Listening..., Thinking..., Speaking..., Connecting..., Offline, or Error.
 */
@Composable
fun NovaStatusIndicator(
    statusText: String,
    orbState: NovaOrbState,
    audioState: AudioSessionState,
    audioOwner: AudioOwner,
    isMuted: Boolean,
    partialTranscript: String,
    modifier: Modifier = Modifier
) {
    val isActiveAnimatedState = audioState == AudioSessionState.CONNECTING_LIVE ||
        audioState == AudioSessionState.LISTENING_LIVE ||
        audioState == AudioSessionState.LISTENING_OFFLINE ||
        audioState == AudioSessionState.SPEAKING ||
        orbState == NovaOrbState.THINKING

    val infiniteTransition = rememberInfiniteTransition(label = "status_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val dotColor = when {
        orbState == NovaOrbState.ERROR -> NovaErrorCoral
        statusText == "Offline" -> NovaWarningAmber
        isActiveAnimatedState -> NovaNeonGreen
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    }

    Column(
        modifier = modifier.testTag("nova_status_indicator"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .alpha(if (isActiveAnimatedState) pulseAlpha else 1f)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            AnimatedContent(
                targetState = statusText,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                label = "status_label_transition"
            ) { label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = when {
                        orbState == NovaOrbState.ERROR -> NovaErrorCoral
                        label == "Offline" -> NovaWarningAmber
                        isActiveAnimatedState -> NovaNeonGreen
                        else -> MaterialTheme.colorScheme.onBackground
                    }
                )
            }
        }

        val subtitle = when {
            partialTranscript.isNotBlank() && audioOwner == AudioOwner.VOSK_OFFLINE ->
                "\"$partialTranscript\""
            audioOwner == AudioOwner.GEMINI_LIVE && audioState == AudioSessionState.LISTENING_LIVE ->
                "Gemini Live • Tap orb to pause"
            audioOwner == AudioOwner.VOSK_OFFLINE ->
                "Offline voice recognition active"
            isMuted ->
                "Assistant audio muted"
            else -> null
        }

        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
    }
}
