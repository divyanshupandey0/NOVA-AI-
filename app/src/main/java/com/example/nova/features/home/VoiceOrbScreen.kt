package com.example.nova.features.home

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PresentToAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionState
import com.example.ui.theme.NovaEmeraldCore
import com.example.ui.theme.NovaErrorCoral
import com.example.ui.theme.NovaInkLight
import com.example.ui.theme.NovaInkMuted
import com.example.ui.theme.NovaMatteBlack
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaOutlineDark
import com.example.ui.theme.NovaSurfaceElevated

/**
 * Center Reference Screen: Dedicated NOVA Voice & Liquid Emerald Orb Experience.
 * Features:
 * - Top chrome bar (Menu, Emerald Status Pill, Chat shortcut)
 * - Status label above the Orb ("Listening...", "Thinking...", "Speaking...", "Ready", "Offline")
 * - Large centered Liquid Emerald 3D Orb
 * - Multi-tone live transcript / assistant caption beneath the Orb
 * - Bottom control cluster with Screen Share button, concentric glowing Mic button, and Close (X) button.
 */
@Composable
fun VoiceOrbScreen(
    viewModel: NovaViewModel,
    autoStartListening: Boolean,
    onOpenMenu: () -> Unit,
    onNavigateToChat: () -> Unit,
    onNavigateToScreenShare: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val orbState by viewModel.orbState.collectAsStateWithLifecycle()
    val amplitude by viewModel.audioAmplitude.collectAsStateWithLifecycle()
    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
    val audioOwner by viewModel.audioOwner.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isScreenSharing by viewModel.isScreenSharing.collectAsStateWithLifecycle()
    val statusText by viewModel.assistantStatusText.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) {
            if (!isOnline || preferences.preferOfflineSpeech) {
                viewModel.toggleOfflineVoice()
            } else {
                viewModel.toggleLiveVoice()
            }
        }
    }

    fun toggleVoiceSession() {
        when (audioState) {
            AudioSessionState.SPEAKING,
            AudioSessionState.LISTENING_LIVE,
            AudioSessionState.LISTENING_OFFLINE,
            AudioSessionState.CONNECTING_LIVE -> viewModel.stopAllSpeechAndListening()
            else -> {
                viewModel.clearError()
                if (viewModel.permissionSnapshot.value.microphoneGranted) {
                    if (!isOnline || preferences.preferOfflineSpeech) {
                        viewModel.toggleOfflineVoice()
                    } else {
                        viewModel.toggleLiveVoice()
                    }
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    LaunchedEffect(autoStartListening) {
        if (autoStartListening && audioState == AudioSessionState.IDLE) {
            if (viewModel.permissionSnapshot.value.microphoneGranted) {
                if (!isOnline || preferences.preferOfflineSpeech) {
                    viewModel.toggleOfflineVoice()
                } else {
                    viewModel.toggleLiveVoice()
                }
            } else {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val isMicActive = audioState == AudioSessionState.LISTENING_LIVE ||
        audioState == AudioSessionState.LISTENING_OFFLINE ||
        audioState == AudioSessionState.CONNECTING_LIVE ||
        audioOwner == AudioOwner.GEMINI_LIVE ||
        audioOwner == AudioOwner.VOSK_OFFLINE

    val displayCaption = when {
        lastError != null -> lastError.orEmpty()
        partialTranscript.isNotBlank() && audioOwner == AudioOwner.VOSK_OFFLINE -> partialTranscript
        streamingReply.isNotBlank() -> streamingReply
        else -> messages.lastOrNull()?.content
            ?: "Tap the emerald microphone and speak naturally in English, Hindi, or Hinglish."
    }

    val styledCaption = remember(displayCaption, lastError) {
        if (lastError != null) {
            buildAnnotatedString {
                withStyle(SpanStyle(color = NovaErrorCoral)) { append(displayCaption) }
            }
        } else {
            // Alternating muted/bright word emphasis matching the reference transcript look
            val words = displayCaption.split(" ")
            buildAnnotatedString {
                words.forEachIndexed { idx, word ->
                    val bright = (idx / 2) % 2 == 1
                    withStyle(
                        SpanStyle(
                            color = if (bright) NovaInkLight else NovaInkMuted,
                            fontWeight = if (bright) FontWeight.Normal else FontWeight.Light
                        )
                    ) {
                        append(word)
                    }
                    if (idx < words.lastIndex) append(" ")
                }
            }
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "voice_mic_halo")
    val haloBreath by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.09f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "halo_breath"
    )

    NovaAtmosphereBackground(modifier = modifier) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                NovaTopChromeBar(
                    isOnline = isOnline,
                    onMenuClick = onOpenMenu,
                    onCenterPillClick = { toggleVoiceSession() },
                    rightIcon = Icons.AutoMirrored.Outlined.Chat,
                    rightContentDescription = "Open chat conversation",
                    rightTestTag = "voice_open_chat_button",
                    onRightClick = onNavigateToChat
                )

                Spacer(modifier = Modifier.weight(0.55f))

                // Status text directly above the Orb
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp
                    ),
                    color = if (orbState == NovaOrbState.ERROR) NovaErrorCoral else NovaInkMuted,
                    modifier = Modifier.testTag("voice_orb_status_text")
                )

                Spacer(modifier = Modifier.height(14.dp))

                // Liquid-Emerald 3D Marbled Glass Sphere Orb
                NovaOrb(
                    orbState = orbState,
                    amplitude = amplitude,
                    batterySaverMode = preferences.batterySaverMode,
                    onClick = { toggleVoiceSession() }
                )

                Spacer(modifier = Modifier.height(26.dp))

                // Centered multi-tone live transcript / caption
                Text(
                    text = styledCaption,
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = 21.sp,
                        lineHeight = 30.sp
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .testTag("voice_live_caption")
                )

                AnimatedVisibility(
                    visible = audioOwner == AudioOwner.VOSK_OFFLINE,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(top = 10.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = NovaSurfaceElevated,
                            border = BorderStroke(1.dp, NovaOutlineDark)
                        ) {
                            Text(
                                text = "Offline Vosk Commands",
                                style = MaterialTheme.typography.labelSmall,
                                color = NovaEmeraldCore,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                        if (partialTranscript.isBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Try: \"Flashlight on\" • \"Volume up\" • \"Open Camera\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = NovaInkMuted,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(0.65f))

                // Bottom Voice Control Row: [Screen/Device] --- [Concentric Emerald Mic] --- [Close X]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    NovaCircleChromeButton(
                        icon = Icons.Outlined.PresentToAll,
                        contentDescription = "Open screen share",
                        testTag = "voice_screen_share_button",
                        tint = if (isScreenSharing) NovaNeonGreen else NovaInkLight,
                        sizeDp = 48,
                        onClick = onNavigateToScreenShare
                    )

                    // Concentric Glowing Emerald Mic Button
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(116.dp)
                    ) {
                        val dynamicScale = if (isMicActive || orbState == NovaOrbState.SPEAKING) {
                            haloBreath + amplitude * 0.10f
                        } else {
                            1f
                        }
                        Box(
                            modifier = Modifier
                                .size(110.dp)
                                .scale(dynamicScale)
                                .clip(CircleShape)
                                .background(NovaNeonGreen.copy(alpha = 0.08f))
                        )
                        Box(
                            modifier = Modifier
                                .size(86.dp)
                                .scale(dynamicScale * 0.98f)
                                .clip(CircleShape)
                                .background(NovaNeonGreen.copy(alpha = 0.16f))
                        )
                        Surface(
                            shape = CircleShape,
                            color = NovaNeonGreen,
                            modifier = Modifier
                                .size(66.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("voice_center_mic_button")
                                .semantics {
                                    contentDescription = if (isMicActive) "Stop voice session" else "Start voice session"
                                }
                                .clickable(role = Role.Button, onClick = { toggleVoiceSession() })
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (isMicActive) Icons.Filled.Stop else Icons.Outlined.Mic,
                                    contentDescription = null,
                                    tint = NovaMatteBlack,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }

                    NovaCircleChromeButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close voice mode",
                        testTag = "voice_close_button",
                        sizeDp = 48,
                        onClick = {
                            viewModel.stopAllSpeechAndListening()
                            onBack()
                        }
                    )
                }
            }
        }
    }
}
