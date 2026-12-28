package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.core.rememberIsOnline
import com.example.data.AttachmentType
import com.example.data.ChatMessage
import com.example.data.MessageRole
import com.example.data.MessageStatus
import com.example.data.PendingAttachment
import com.example.data.SkyroLanguage
import com.example.data.TextModelOption
import com.example.data.UserProfile
import com.example.media.MediaUtils
import com.example.ui.theme.SkyroBlue
import com.example.ui.theme.SkyroPurple
import com.example.ui.theme.StatusWarning
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    viewModel: MainViewModel,
    onOpenDrawer: () -> Unit,
    onOpenStudio: () -> Unit
) {
    val context = LocalContext.current

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val composerText by viewModel.composerText.collectAsStateWithLifecycle()
    val pendingAttachment by viewModel.pendingAttachment.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val agentStep by viewModel.agentStep.collectAsStateWithLifecycle()
    val streamingText by viewModel.streamingText.collectAsStateWithLifecycle()

    val isListening by viewModel.voiceController.isListening.collectAsStateWithLifecycle()
    val speakingMessageId by viewModel.voiceController.speakingMessageId.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceController.voiceError.collectAsStateWithLifecycle()

    val profile = (profileState as? StreamState.Success)?.data ?: UserProfile()
    val messages = (messagesState as? StreamState.Success)?.data.orEmpty()
    val language = SkyroLanguage.fromCode(profile.preferredLanguage)
    val modelLabel = TextModelOption.fromId(profile.textModel).label
    val isOnline = rememberIsOnline()

    var showAttachSheet by remember { mutableStateOf(false) }
    var previewVideoPath by remember { mutableStateOf<Pair<String, String>?>(null) }

    val listState = rememberLazyListState()
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount <= 1 || lastVisible >= info.totalItemsCount - 3
        }
    }
    // Snap without restarting spring animations on every chunk; only follow when user is near the bottom.
    val streamScrollTick = streamingText.length / 48

    LaunchedEffect(messages.size, isGenerating) {
        val target = messages.size + (if (isGenerating) 1 else 0)
        if (target > 0) {
            listState.scrollToItem((target - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(streamScrollTick) {
        if (isGenerating && isNearBottom) {
            val target = messages.size + 1
            if (target > 0) {
                listState.scrollToItem((target - 1).coerceAtLeast(0))
            }
        }
    }

    LaunchedEffect(voiceError) {
        voiceError?.let {
            viewModel.showMessage(it)
            viewModel.voiceController.clearError()
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.attachMediaFromUri(uri, AttachmentType.IMAGE)
    }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.attachMediaFromUri(uri, AttachmentType.VIDEO)
    }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.attachMediaFromUri(uri, AttachmentType.PDF)
    }

    val startVoiceCapture: () -> Unit = {
        viewModel.voiceController.startListening(
            languageCode = language.code,
            onPartialResult = { partial -> viewModel.updateComposerText(partial) },
            onFinalResult = { finalText -> viewModel.updateComposerText(finalText) }
        )
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startVoiceCapture()
        else viewModel.showMessage("Microphone permission denied.")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Minimal ChatGPT-style Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier.testTag("chat_menu_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Menu,
                    contentDescription = "Open menu",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                SkyroLogoMark(size = 28.dp)
                Column {
                    Text(
                        text = "SKYRO",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (profile.agentMode) "$modelLabel · Agent" else modelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Language toggle pill (EN/HI vs HI)
            Surface(
                onClick = {
                    val next = when (language) {
                        SkyroLanguage.EN_IN -> SkyroLanguage.HI_IN
                        SkyroLanguage.HI_IN -> SkyroLanguage.EN_US
                        SkyroLanguage.EN_US -> SkyroLanguage.EN_IN
                    }
                    viewModel.updatePreferences(preferredLanguage = next.code)
                    viewModel.showMessage("Voice language: ${next.label}")
                },
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.testTag("language_cycle_button")
            ) {
                Text(
                    text = language.shortLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            IconButton(
                onClick = { viewModel.startNewChat() },
                modifier = Modifier.testTag("top_new_chat_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = "New chat",
                    tint = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (!isOnline) {
            Surface(
                color = StatusWarning.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("offline_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.WifiOff,
                        contentDescription = null,
                        tint = StatusWarning,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Offline — cached chats available. Reconnect to ask SKYRO.",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusWarning
                    )
                }
            }
        }

        // Conversation Body
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (messages.isEmpty() && !isGenerating) {
                ChatEmptyState(
                    onPickPrompt = { prompt -> viewModel.sendPrompt(prompt) },
                    onOpenStudio = onOpenStudio
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)
                        .align(Alignment.TopCenter),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(
                        items = messages,
                        key = { it.id },
                        contentType = { it.role }
                    ) { msg ->
                        ChatMessageItem(
                            message = msg,
                            isSpeaking = speakingMessageId == msg.id,
                            onToggleSpeak = {
                                if (speakingMessageId == msg.id) {
                                    viewModel.voiceController.stopSpeaking()
                                } else {
                                    viewModel.voiceController.speak(msg.text, language.code, msg.id)
                                }
                            },
                            onCopy = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                if (cm != null) {
                                    cm.setPrimaryClip(ClipData.newPlainText("SKYRO message", msg.text))
                                    viewModel.showMessage("Copied to clipboard.")
                                } else {
                                    viewModel.showMessage("Clipboard unavailable on this device.")
                                }
                            },
                            onSaveProject = { viewModel.saveMessageAsProject(msg) },
                            onSaveImage = { path -> viewModel.saveImageFileToGallery(path) },
                            onEditImage = { path -> viewModel.setEditImageAsAttachment(path) },
                            onShareFile = { path, mime ->
                                val shared = MediaUtils.shareFile(context, File(path), mime, "Share from SKYRO")
                                if (!shared) {
                                    viewModel.showMessage("Unable to share this file on this device.")
                                }
                            },
                            onPreviewVideo = { path, title -> previewVideoPath = path to title }
                        )
                    }

                    if (isGenerating) {
                        item(key = "streaming_assistant") {
                            StreamingAssistantBubble(
                                step = agentStep,
                                text = streamingText
                            )
                        }
                    }
                }
            }
        }

        // Bottom Composer Area
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(visible = pendingAttachment != null) {
                pendingAttachment?.let { att ->
                    PendingAttachmentChip(
                        attachment = att,
                        onRemove = { viewModel.clearAttachment() }
                    )
                }
            }

            AnimatedVisibility(visible = isListening) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Listening in ${language.label}…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.voiceController.stopListening() }) {
                            Text("Stop")
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    IconButton(
                        onClick = { showAttachSheet = true },
                        modifier = Modifier.testTag("attach_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Attach image, video, or PDF",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 12.dp, horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (composerText.isEmpty()) {
                            Text(
                                text = "Ask SKYRO in Hindi, Hinglish or English…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = composerText,
                            onValueChange = { viewModel.updateComposerText(it) },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onBackground
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 5,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(
                                onSend = {
                                    if (!isGenerating) viewModel.sendPrompt()
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_composer_input")
                        )
                    }

                    IconButton(
                        onClick = {
                            if (isListening) {
                                viewModel.voiceController.stopListening()
                            } else {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.RECORD_AUDIO
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) startVoiceCapture()
                                else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier.testTag("voice_input_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Mic,
                            contentDescription = "Voice input",
                            tint = if (isListening) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val canSend = composerText.isNotBlank() || pendingAttachment != null
                    IconButton(
                        onClick = {
                            if (isGenerating) viewModel.stopGeneration()
                            else if (canSend) viewModel.sendPrompt()
                        },
                        enabled = isGenerating || canSend,
                        modifier = Modifier.testTag("send_message_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isGenerating -> SolidColor(MaterialTheme.colorScheme.errorContainer)
                                        canSend -> Brush.linearGradient(listOf(SkyroBlue, SkyroPurple))
                                        else -> SolidColor(MaterialTheme.colorScheme.outlineVariant)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isGenerating) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                                contentDescription = if (isGenerating) "Stop" else "Send message",
                                tint = if (isGenerating) MaterialTheme.colorScheme.error
                                else if (canSend) Color.White
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Attach to SKYRO",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                AttachSheetRow(
                    icon = Icons.Filled.Image,
                    title = "Image (Analyze or Edit)",
                    subtitle = "Uses zero-permission Android Photo Picker",
                    onClick = {
                        showAttachSheet = false
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                )
                AttachSheetRow(
                    icon = Icons.Filled.Videocam,
                    title = "Video (Analyze content)",
                    subtitle = "Inline up to 18 MB; larger videos analyze keyframes",
                    onClick = {
                        showAttachSheet = false
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    }
                )
                AttachSheetRow(
                    icon = Icons.Filled.Description,
                    title = "PDF Document (Summarize & Q&A)",
                    subtitle = "Up to 18 MB inline PDF understanding",
                    onClick = {
                        showAttachSheet = false
                        pdfPicker.launch(arrayOf("application/pdf"))
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    previewVideoPath?.let { (path, title) ->
        VideoPreviewDialog(
            videoPath = path,
            title = title,
            onDismiss = { previewVideoPath = null }
        )
    }
}

@Composable
private fun AttachSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PendingAttachmentChip(
    attachment: PendingAttachment,
    onRemove: () -> Unit
) {
    val icon = when (attachment.type) {
        AttachmentType.VIDEO -> Icons.Filled.Videocam
        AttachmentType.PDF -> Icons.Filled.Description
        else -> Icons.Filled.Image
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (attachment.type == AttachmentType.IMAGE && File(attachment.localPath).exists()) {
                AsyncImage(
                    model = File(attachment.localPath),
                    contentDescription = attachment.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = attachment.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground
                )
                val metaText = buildString {
                    append(MediaUtils.formatBytes(attachment.sizeBytes))
                    attachment.pageCount?.let { append(" · $it pages") }
                    attachment.durationMs?.let { append(" · ${MediaUtils.formatDuration(it)}") }
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Remove attachment",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ChatEmptyState(
    onPickPrompt: (String) -> Unit,
    onOpenStudio: () -> Unit
) {
    val suggestions = listOf(
        "Aaj ka productive plan banao Hinglish mein",
        "Generate a minimal dark blue tech logo",
        "Explain Kotlin Coroutines in simple Hindi",
        "Draft a professional reply email in English"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SkyroLogoMark(size = 56.dp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "What can I help with?",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Type or speak in Hindi, Hinglish, or English.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(28.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 4.dp)
        ) {
            items(suggestions) { prompt ->
                Surface(
                    onClick = { onPickPrompt(prompt) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .widthIn(max = 200.dp)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        AssistChip(
            onClick = onOpenStudio,
            label = { Text("Open Media Studio (Image · Video Trim · PDF)") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            },
            colors = AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                leadingIconContentColor = MaterialTheme.colorScheme.secondary
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
            modifier = Modifier.testTag("empty_open_studio_chip")
        )
    }
}

@Composable
private fun ChatMessageItem(
    message: ChatMessage,
    isSpeaking: Boolean,
    onToggleSpeak: () -> Unit,
    onCopy: () -> Unit,
    onSaveProject: () -> Unit,
    onSaveImage: (String) -> Unit,
    onEditImage: (String) -> Unit,
    onShareFile: (String, String) -> Unit,
    onPreviewVideo: (String, String) -> Unit
) {
    val isUser = message.messageRole == MessageRole.USER

    if (isUser) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (!message.localMediaPath.isNullOrBlank() && File(message.localMediaPath).exists()) {
                if (message.mediaType == AttachmentType.IMAGE) {
                    AsyncImage(
                        model = File(message.localMediaPath),
                        contentDescription = message.attachmentName ?: "Attached image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .widthIn(max = 220.dp)
                            .height(160.dp)
                            .clip(RoundedCornerShape(14.dp))
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.clickable {
                            if (message.mediaType == AttachmentType.VIDEO) {
                                onPreviewVideo(message.localMediaPath, message.attachmentName ?: "Video")
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (message.mediaType == AttachmentType.VIDEO) Icons.Filled.Videocam else Icons.Filled.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = message.attachmentName ?: message.mediaType.name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.widthIn(max = 310.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp)
                )
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            SkyroLogoMark(size = 28.dp, modifier = Modifier.padding(top = 2.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!message.toolUsed.isNullOrBlank() && message.toolUsed != "CHAT") {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = when (message.messageStatus) {
                            MessageStatus.ERROR -> MaterialTheme.colorScheme.errorContainer
                            MessageStatus.NEEDS_EXTERNAL_SERVICE -> StatusWarning.copy(alpha = 0.16f)
                            else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                        }
                    ) {
                        Text(
                            text = message.toolUsed.replace("_", " "),
                            style = MaterialTheme.typography.labelSmall,
                            color = when (message.messageStatus) {
                                MessageStatus.ERROR -> MaterialTheme.colorScheme.error
                                MessageStatus.NEEDS_EXTERNAL_SERVICE -> StatusWarning
                                else -> MaterialTheme.colorScheme.secondary
                            },
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                if (!message.localMediaPath.isNullOrBlank() &&
                    File(message.localMediaPath).exists() &&
                    message.mediaType == AttachmentType.EDITED_IMAGE
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AsyncImage(
                            model = File(message.localMediaPath),
                            contentDescription = "AI generated image",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = { onSaveImage(message.localMediaPath) },
                                label = { Text("Save") },
                                leadingIcon = { Icon(Icons.Filled.Download, null, Modifier.size(16.dp)) }
                            )
                            AssistChip(
                                onClick = { onEditImage(message.localMediaPath) },
                                label = { Text("Edit again") },
                                leadingIcon = { Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)) }
                            )
                            AssistChip(
                                onClick = { onShareFile(message.localMediaPath, "image/png") },
                                label = { Text("Share") },
                                leadingIcon = { Icon(Icons.Filled.Share, null, Modifier.size(16.dp)) }
                            )
                        }
                    }
                } else if (!message.localMediaPath.isNullOrBlank() &&
                    File(message.localMediaPath).exists() &&
                    message.mediaType == AttachmentType.TRIMMED_VIDEO
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AssistChip(
                            onClick = { onPreviewVideo(message.localMediaPath, message.attachmentName ?: "Processed video") },
                            label = { Text("Play video") },
                            leadingIcon = { Icon(Icons.Filled.PlayArrow, null, Modifier.size(16.dp)) }
                        )
                        AssistChip(
                            onClick = { onShareFile(message.localMediaPath, "video/mp4") },
                            label = { Text("Share") },
                            leadingIcon = { Icon(Icons.Filled.Share, null, Modifier.size(16.dp)) }
                        )
                    }
                }

                FormattedAiText(text = message.text)

                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleSpeak) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp,
                            contentDescription = if (isSpeaking) "Stop speaking" else "Speak reply",
                            tint = if (isSpeaking) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onCopy) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy reply",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    IconButton(onClick = onSaveProject) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkAdd,
                            contentDescription = "Save to projects",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingAssistantBubble(
    step: String?,
    text: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        SkyroLogoMark(size = 28.dp, modifier = Modifier.padding(top = 2.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (text.isBlank()) {
                // Lightweight typing indicator only while waiting for the first streamed token.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 6.dp)
                ) {
                    TypingDots()
                    if (!step.isNullOrBlank()) {
                        Text(
                            text = step,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                FormattedAiText(text = text)
            }
        }
    }
}

@Composable
private fun TypingDots() {
    val transition = rememberInfiniteTransition(label = "typing_dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dot_phase"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val distance = kotlin.math.abs(phase - index - 0.5f).coerceIn(0f, 1.5f)
            val alpha = (1f - (distance * 0.55f)).coerceIn(0.28f, 1f)
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}
