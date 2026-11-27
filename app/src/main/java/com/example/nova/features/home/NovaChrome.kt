package com.example.nova.features.home

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.theme.NovaComposerSurface
import com.example.ui.theme.NovaEmeraldCore
import com.example.ui.theme.NovaGlowBottom
import com.example.ui.theme.NovaGlowTop
import com.example.ui.theme.NovaInkLight
import com.example.ui.theme.NovaInkMuted
import com.example.ui.theme.NovaMatteBlack
import com.example.ui.theme.NovaNeonGreen
import com.example.ui.theme.NovaOutlineDark
import com.example.ui.theme.NovaOutlineGreenSubtle
import com.example.ui.theme.NovaSurfaceElevated
import com.example.ui.theme.NovaWarningAmber

/**
 * Shared atmospheric obsidian-black backdrop with soft top and bottom emerald glows.
 */
@Composable
fun NovaAtmosphereBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(NovaMatteBlack)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Top-left & top-center emerald atmospheric mist
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NovaGlowTop.copy(alpha = 0.58f),
                        NovaGlowTop.copy(alpha = 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.25f, size.height * 0.04f),
                    radius = size.maxDimension * 0.58f
                ),
                radius = size.maxDimension * 0.58f,
                center = Offset(size.width * 0.25f, size.height * 0.04f)
            )
            // Subtle bottom ambient emerald glow behind input dock / mic ring
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NovaGlowBottom.copy(alpha = 0.52f),
                        NovaGlowBottom.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.98f),
                    radius = size.maxDimension * 0.48f
                ),
                radius = size.maxDimension * 0.48f,
                center = Offset(size.width * 0.5f, size.height * 0.98f)
            )
        }
        content()
    }
}

/**
 * Consistent 3-element top chrome matching the reference design:
 * [Circular Menu] --- [Vibrant Emerald Pill] --- [Circular Action]
 */
@Composable
fun NovaTopChromeBar(
    isOnline: Boolean,
    onMenuClick: () -> Unit,
    onCenterPillClick: () -> Unit,
    rightIcon: ImageVector = Icons.AutoMirrored.Outlined.Chat,
    rightContentDescription: String = "Open chat",
    rightTestTag: String = "open_chat_button",
    onRightClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        NovaCircleChromeButton(
            icon = Icons.Rounded.Menu,
            contentDescription = "Open navigation menu",
            testTag = "menu_drawer_button",
            onClick = onMenuClick
        )

        val pillLabel = if (isOnline) "NOVA Live" else "NOVA Offline"
        val pillBrush = if (isOnline) {
            Brush.horizontalGradient(listOf(NovaNeonGreen, NovaEmeraldCore))
        } else {
            Brush.horizontalGradient(listOf(NovaWarningAmber, Color(0xFFD97706)))
        }

        Surface(
            shape = CircleShape,
            color = Color.Transparent,
            modifier = Modifier
                .height(38.dp)
                .clip(CircleShape)
                .background(pillBrush)
                .clickable(onClick = onCenterPillClick)
                .testTag("nova_top_status_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = pillLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = NovaMatteBlack
                )
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = NovaMatteBlack,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        NovaCircleChromeButton(
            icon = rightIcon,
            contentDescription = rightContentDescription,
            testTag = rightTestTag,
            onClick = onRightClick
        )
    }
}

@Composable
fun NovaCircleChromeButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sizeDp: Int = 42,
    tint: Color = NovaInkLight
) {
    Surface(
        shape = CircleShape,
        color = NovaSurfaceElevated.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, NovaOutlineDark),
        modifier = modifier
            .size(sizeDp.dp)
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Shared floating "Ask Anything" dark-emerald composer dock matching Screens 1 & 3.
 */
@Composable
fun NovaAskComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onAttachImage: () -> Unit,
    onWebOrOfflineToggle: () -> Unit,
    onVisionClick: () -> Unit,
    onScreenShareClick: () -> Unit,
    onMicClick: () -> Unit,
    isMicActive: Boolean = false,
    attachedImageUri: Uri? = null,
    onClearAttachedImage: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = NovaComposerSurface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, NovaOutlineGreenSubtle),
        modifier = modifier
            .fillMaxWidth()
            .testTag("nova_ask_composer")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            AnimatedVisibility(visible = attachedImageUri != null) {
                attachedImageUri?.let { uri ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NovaSurfaceElevated,
                        border = BorderStroke(1.dp, NovaOutlineGreenSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            AsyncImage(
                                model = uri,
                                contentDescription = "Attached image preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Text(
                                text = "Image attached",
                                style = MaterialTheme.typography.bodyMedium,
                                color = NovaInkLight,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = onClearAttachedImage,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("clear_attached_image_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Remove attached image",
                                    tint = NovaInkMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = "Ask Anything",
                        style = MaterialTheme.typography.bodyLarge,
                        color = NovaInkMuted
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = NovaInkLight),
                    cursorBrush = SolidColor(NovaNeonGreen),
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_input_field")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ComposerActionCircle(
                        icon = Icons.Outlined.AttachFile,
                        contentDescription = "Attach image",
                        testTag = "chat_attach_image_button",
                        onClick = onAttachImage
                    )
                    ComposerActionCircle(
                        icon = Icons.Outlined.Language,
                        contentDescription = "Check weather or web info",
                        testTag = "composer_web_button",
                        onClick = onWebOrOfflineToggle
                    )
                    ComposerActionCircle(
                        icon = Icons.Outlined.Lightbulb,
                        contentDescription = "Open Camera Vision",
                        testTag = "vision_button",
                        onClick = onVisionClick
                    )
                    ComposerActionCircle(
                        icon = Icons.Outlined.CropFree,
                        contentDescription = "Open Screen Share",
                        testTag = "screen_share_button",
                        onClick = onScreenShareClick
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ComposerActionCircle(
                        icon = if (isMicActive) Icons.Filled.Stop else Icons.Outlined.Mic,
                        contentDescription = if (isMicActive) "Stop voice" else "Open Voice Orb",
                        testTag = "live_mic_button",
                        active = isMicActive,
                        onClick = onMicClick
                    )

                    val canSend = value.isNotBlank() || attachedImageUri != null
                    Surface(
                        shape = CircleShape,
                        color = if (canSend) Color.White else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(38.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("chat_send_button")
                            .semantics { contentDescription = "Send message" }
                            .clickable(role = Role.Button, onClick = onSend)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = null,
                                tint = NovaMatteBlack,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ComposerActionCircle(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (active) NovaNeonGreen.copy(alpha = 0.2f) else NovaSurfaceElevated.copy(alpha = 0.9f),
        border = BorderStroke(1.dp, if (active) NovaNeonGreen else NovaOutlineDark),
        modifier = Modifier
            .size(36.dp)
            .minimumInteractiveComponentSize()
            .testTag(testTag)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) NovaNeonGreen else NovaInkMuted,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}
