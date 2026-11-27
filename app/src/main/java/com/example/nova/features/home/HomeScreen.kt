package com.example.nova.features.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.PresentToAll
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.NovaDarkGreenContainer
import com.example.ui.theme.NovaErrorCoral
import com.example.ui.theme.NovaInkLight
import com.example.ui.theme.NovaInkMuted
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaOutlineDark
import com.example.ui.theme.NovaOutlineGreenSubtle
import com.example.ui.theme.NovaSurfaceCard
import com.example.ui.theme.NovaSurfaceElevated

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    viewModel: NovaViewModel,
    onOpenMenu: () -> Unit,
    onNavigateToVoiceOrb: (autoStart: Boolean) -> Unit,
    onNavigateToChat: () -> Unit,
    onNavigateToVision: () -> Unit,
    onNavigateToScreenShare: () -> Unit,
    onNavigateToHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val isScreenSharing by viewModel.isScreenSharing.collectAsStateWithLifecycle()
    val lastError by viewModel.lastError.collectAsStateWithLifecycle()

    var draft by remember { mutableStateOf("") }
    var attachedImageUri by remember { mutableStateOf<Uri?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedImageUri = uri
        }
    }

    fun submitComposer() {
        val img = attachedImageUri
        val text = draft.trim()
        if (img != null) {
            viewModel.sendImageMessage(img, text)
            attachedImageUri = null
            draft = ""
            onNavigateToChat()
        } else if (text.isNotBlank()) {
            viewModel.sendUserMessage(text)
            draft = ""
            onNavigateToChat()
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
                // Top Chrome Header
                NovaTopChromeBar(
                    isOnline = isOnline,
                    onMenuClick = onOpenMenu,
                    onCenterPillClick = { onNavigateToVoiceOrb(true) },
                    rightIcon = Icons.AutoMirrored.Outlined.Chat,
                    rightContentDescription = "Open chat conversation",
                    rightTestTag = "open_chat_button",
                    onRightClick = onNavigateToChat
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Spacer(modifier = Modifier.height(6.dp))

                    // Greeting Section matching Left Reference Screen
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Hey there",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 21.sp
                                ),
                                color = NovaInkMuted
                            )
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(NovaDarkGreenContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(NovaNeonGreen)
                                )
                            }
                        }

                        Text(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = NovaInkMuted, fontWeight = FontWeight.Normal)) {
                                    append("Ready to Get ")
                                }
                                withStyle(SpanStyle(color = NovaInkLight, fontWeight = FontWeight.Bold)) {
                                    append("Things Done Today?")
                                }
                            },
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 24.sp,
                                lineHeight = 31.sp
                            )
                        )
                    }

                    // Staggered Capability Pill Chips
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        HomeCapabilityChip(
                            icon = Icons.Outlined.GraphicEq,
                            label = "Voice Orb",
                            testTag = "chip_voice_orb",
                            onClick = { onNavigateToVoiceOrb(true) }
                        )
                        HomeCapabilityChip(
                            icon = Icons.Outlined.ImageSearch,
                            label = "Analyze image",
                            testTag = "chip_analyze_image",
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                        HomeCapabilityChip(
                            icon = Icons.Outlined.EditNote,
                            label = "Make a plan",
                            testTag = "chip_make_plan",
                            onClick = {
                                viewModel.sendUserMessage("Help me make a step-by-step plan for today.")
                                onNavigateToChat()
                            }
                        )
                        HomeCapabilityChip(
                            icon = Icons.Outlined.AutoAwesome,
                            label = "Summarize",
                            testTag = "chip_summarize",
                            onClick = { draft = "Summarize: " }
                        )
                        HomeCapabilityChip(
                            icon = Icons.Outlined.Lightbulb,
                            label = "Brainstorm",
                            testTag = "chip_brainstorm",
                            onClick = {
                                viewModel.sendUserMessage("Let's brainstorm some creative ideas.")
                                onNavigateToChat()
                            }
                        )
                        HomeCapabilityChip(
                            icon = Icons.Outlined.CameraAlt,
                            label = "Camera Vision",
                            testTag = "chip_vision",
                            onClick = onNavigateToVision
                        )
                        HomeCapabilityChip(
                            icon = Icons.Outlined.PresentToAll,
                            label = if (isScreenSharing) "Screen Live" else "Screen Share",
                            testTag = "chip_screen_share",
                            onClick = onNavigateToScreenShare
                        )
                        HomeCapabilityChip(
                            icon = Icons.Outlined.NotificationsActive,
                            label = "Read alerts",
                            testTag = "chip_notifications",
                            onClick = {
                                viewModel.sendUserMessage("Read notifications")
                                onNavigateToChat()
                            }
                        )
                    }

                    AnimatedVisibility(visible = lastError != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = NovaErrorCoral.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, NovaErrorCoral.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = NovaErrorCoral,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = lastError.orEmpty(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = NovaInkLight,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.clearError() },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Dismiss",
                                        tint = NovaInkMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Recently Used Tools Card matching Left Reference Screen
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = NovaSurfaceCard.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, NovaOutlineDark),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recently_used_tools_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Recently Used Tools",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = NovaInkLight
                                )
                                Text(
                                    text = "See All",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = NovaInkMuted,
                                    modifier = Modifier
                                        .clickable(onClick = onNavigateToHistory)
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                        .testTag("see_all_tools_button")
                                )
                            }

                            RecentToolRow(
                                icon = Icons.Outlined.ImageSearch,
                                title = "Search by Camera Vision",
                                testTag = "recent_tool_vision",
                                onClick = onNavigateToVision
                            )
                            RecentToolRow(
                                icon = Icons.Outlined.PresentToAll,
                                title = if (isScreenSharing) "Screen Share Active" else "Analyze Screen Assistant",
                                testTag = "recent_tool_screen",
                                onClick = onNavigateToScreenShare
                            )
                            RecentToolRow(
                                icon = Icons.Outlined.Mic,
                                title = "Talk Live with NOVA Orb",
                                testTag = "recent_tool_voice",
                                onClick = { onNavigateToVoiceOrb(true) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Bottom "Ask Anything" Floating Composer
                NovaAskComposer(
                    value = draft,
                    onValueChange = { draft = it },
                    onSend = { submitComposer() },
                    onAttachImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onWebOrOfflineToggle = {
                        viewModel.sendUserMessage("What is the weather today?")
                        onNavigateToChat()
                    },
                    onVisionClick = onNavigateToVision,
                    onScreenShareClick = onNavigateToScreenShare,
                    onMicClick = { onNavigateToVoiceOrb(true) },
                    attachedImageUri = attachedImageUri,
                    onClearAttachedImage = { attachedImageUri = null }
                )
            }
        }
    }
}

@Composable
private fun HomeCapabilityChip(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = NovaSurfaceElevated.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, NovaOutlineDark),
        modifier = Modifier
            .height(42.dp)
            .testTag(testTag)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(NovaDarkGreenContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = NovaNeonGreen,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = NovaInkLight
            )
        }
    }
}

@Composable
private fun RecentToolRow(
    icon: ImageVector,
    title: String,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = NovaSurfaceElevated.copy(alpha = 0.82f),
        border = BorderStroke(1.dp, NovaOutlineDark),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(NovaDarkGreenContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = NovaNeonGreen,
                    modifier = Modifier.size(17.dp)
                )
            }

            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = NovaInkLight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(NovaDarkGreenContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.CallMade,
                    contentDescription = null,
                    tint = NovaNeonGreen,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
