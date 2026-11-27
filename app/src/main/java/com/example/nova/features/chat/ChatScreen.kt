package com.example.nova.features.chat

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nova.core.database.ChatMessageEntity
import com.example.nova.engines.audio.AudioOwner
import com.example.nova.engines.audio.AudioSessionState
import com.example.nova.features.home.NovaAskComposer
import com.example.nova.features.home.NovaAtmosphereBackground
import com.example.nova.features.home.NovaTopChromeBar
import com.example.nova.features.home.NovaViewModel
import com.example.ui.theme.NovaInkLight
import com.example.ui.theme.NovaInkMuted
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaOutlineDark
import com.example.ui.theme.NovaSurfaceCard
import com.example.ui.theme.NovaSurfaceElevated

@Composable
fun ChatScreen(
    viewModel: NovaViewModel,
    onBack: () -> Unit,
    onOpenMenu: () -> Unit = onBack,
    onNavigateToVoiceOrb: () -> Unit = {},
    onNavigateToVision: () -> Unit = {},
    onNavigateToScreenShare: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    NovaChatScreen(
        viewModel = viewModel,
        onOpenMenu = onOpenMenu,
        onNavigateToVoiceOrb = onNavigateToVoiceOrb,
        onNavigateToVision = onNavigateToVision,
        onNavigateToScreenShare = onNavigateToScreenShare,
        modifier = modifier
    )
}

@Composable
fun NovaChatScreen(
    viewModel: NovaViewModel,
    onOpenMenu: () -> Unit,
    onNavigateToVoiceOrb: () -> Unit,
    onNavigateToVision: () -> Unit,
    onNavigateToScreenShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val streamingReply by viewModel.streamingReply.collectAsStateWithLifecycle()
    val isThinking by viewModel.isThinking.collectAsStateWithLifecycle()
    val audioState by viewModel.audioState.collectAsStateWithLifecycle()
    val audioOwner by viewModel.audioOwner.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()

    var draft by remember { mutableStateOf("") }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }
    val listState = rememberLazyListState()

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedImageUri = uri
        }
    }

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

    val isMicListening = audioState == AudioSessionState.LISTENING_LIVE ||
        audioState == AudioSessionState.LISTENING_OFFLINE ||
        audioState == AudioSessionState.CONNECTING_LIVE ||
        audioOwner == AudioOwner.GEMINI_LIVE ||
        audioOwner == AudioOwner.VOSK_OFFLINE

    fun handleSend() {
        val currentImage = attachedImageUri
        val currentText = draft.trim()
        if (currentImage != null) {
            viewModel.sendImageMessage(currentImage, currentText)
            attachedImageUri = null
            draft = ""
        } else if (currentText.isNotBlank()) {
            viewModel.sendUserMessage(currentText)
            draft = ""
        }
    }

    fun handleMicToggle() {
        if (isMicListening || audioState == AudioSessionState.SPEAKING) {
            viewModel.stopAllSpeechAndListening()
            return
        }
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

    LaunchedEffect(messages.size, streamingReply) {
        val total = messages.size + if (streamingReply.isNotBlank()) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    NovaAtmosphereBackground(modifier = modifier) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = 18.dp, vertical = 14.dp)
            ) {
                // Top Chrome Bar: Menu | Emerald Pill | + New Chat
                NovaTopChromeBar(
                    isOnline = isOnline,
                    onMenuClick = onOpenMenu,
                    onCenterPillClick = onNavigateToVoiceOrb,
                    rightIcon = Icons.Rounded.Add,
                    rightContentDescription = "New chat session",
                    rightTestTag = "new_chat_session_button",
                    onRightClick = { viewModel.createNewSession() }
                )

                if (isThinking) {
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(
                        color = NovaNeonGreen,
                        trackColor = NovaOutlineDark,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    if (messages.isEmpty() && streamingReply.isBlank()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = NovaSurfaceCard.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, NovaOutlineDark),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Ask NOVA anything in English, Hindi, or Hinglish. Attach a photo for visual analysis or tap the mic for voice.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = NovaInkMuted,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    }

                    items(messages, key = { it.id }) { msg ->
                        ReferenceChatMessageItem(
                            message = msg,
                            isSpeaking = audioState == AudioSessionState.SPEAKING,
                            onCopy = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("NOVA Reply", msg.content))
                                viewModel.showSnackbar("Copied to clipboard")
                            },
                            onSaveMemory = {
                                viewModel.addMemory("Saved Reply", msg.content.take(240))
                            },
                            onSpeakOrStop = {
                                if (audioState == AudioSessionState.SPEAKING) {
                                    viewModel.stopSpeaking()
                                } else {
                                    viewModel.speakMessage(msg.content)
                                }
                            },
                            onRegenerate = {
                                viewModel.regenerateReply(msg.id)
                            }
                        )
                    }

                    if (streamingReply.isNotBlank()) {
                        item {
                            ReferenceChatMessageItem(
                                message = ChatMessageEntity(
                                    sessionId = 0L,
                                    role = "assistant",
                                    content = streamingReply
                                ),
                                isSpeaking = false,
                                onCopy = {},
                                onSaveMemory = {},
                                onSpeakOrStop = {},
                                onRegenerate = {}
                            )
                        }
                    }
                }

                NovaAskComposer(
                    value = draft,
                    onValueChange = { draft = it },
                    onSend = { handleSend() },
                    onAttachImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onWebOrOfflineToggle = { onNavigateToVoiceOrb() },
                    onVisionClick = onNavigateToVision,
                    onScreenShareClick = onNavigateToScreenShare,
                    onMicClick = { handleMicToggle() },
                    isMicActive = isMicListening,
                    attachedImageUri = attachedImageUri,
                    onClearAttachedImage = { attachedImageUri = null }
                )
            }
        }
    }
}

@Composable
private fun ReferenceChatMessageItem(
    message: ChatMessageEntity,
    isSpeaking: Boolean,
    onCopy: () -> Unit,
    onSaveMemory: () -> Unit,
    onSpeakOrStop: () -> Unit,
    onRegenerate: () -> Unit
) {
    val isUser = message.role == "user"
    if (isUser) {
        // Right-aligned dark charcoal card matching Screen 3
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = NovaSurfaceElevated.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, NovaOutlineDark),
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Text(
                    text = message.content,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    ),
                    color = NovaInkLight,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    } else {
        // Clean full-width editorial assistant text directly on obsidian canvas + action icons
        Column(modifier = Modifier.fillMaxWidth()) {
            if (!message.commandBadge.isNullOrBlank()) {
                Text(
                    text = message.commandBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = NovaNeonGreen
                )
                Spacer(modifier = Modifier.height(4.dp))
            }

            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.5.sp,
                    lineHeight = 23.sp
                ),
                color = NovaInkLight.copy(alpha = 0.92f)
            )

            if (message.id > 0L) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MessageActionIcon(
                        icon = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy response",
                        onClick = onCopy
                    )
                    MessageActionIcon(
                        icon = Icons.Outlined.BookmarkAdd,
                        contentDescription = "Save to NOVA memory",
                        onClick = onSaveMemory
                    )
                    MessageActionIcon(
                        icon = if (isSpeaking) Icons.Filled.Stop else Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = if (isSpeaking) "Stop speaking" else "Read response aloud",
                        onClick = onSpeakOrStop
                    )
                    MessageActionIcon(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "Regenerate response",
                        onClick = onRegenerate
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageActionIcon(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(36.dp)
            .minimumInteractiveComponentSize()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = NovaInkMuted,
            modifier = Modifier.size(17.dp)
        )
    }
}
