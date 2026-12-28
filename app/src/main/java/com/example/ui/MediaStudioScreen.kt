package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.ImageModelOption
import com.example.data.UserProfile
import com.example.media.MediaUtils
import com.example.ui.theme.StatusWarning
import java.io.File

@Composable
fun MediaStudioScreen(
    viewModel: MainViewModel,
    onOpenDrawer: () -> Unit,
    onNavigateBack: () -> Unit
) {
    BackHandler(onBack = onNavigateBack)

    val context = LocalContext.current
    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val profile = (profileState as? StreamState.Success)?.data ?: UserProfile()

    var selectedTab by remember { mutableIntStateOf(0) }
    var previewVideoPath by remember { mutableStateOf<Pair<String, String>?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.pickStudioSourceImage(uri) }

    val videoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) viewModel.loadStudioVideo(uri) }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.loadStudioPdf(uri) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onOpenDrawer) {
                Icon(Icons.Filled.Menu, contentDescription = "Open menu")
            }
            Text(
                text = "Media Studio",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        PrimaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Image") },
                icon = { Icon(Icons.Filled.Image, null, Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Video") },
                icon = { Icon(Icons.Filled.Videocam, null, Modifier.size(18.dp)) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("PDF") },
                icon = { Icon(Icons.Filled.Description, null, Modifier.size(18.dp)) }
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .align(Alignment.CenterHorizontally)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (selectedTab) {
                0 -> ImageLabContent(
                    state = studioState,
                    imageModelLabel = ImageModelOption.fromId(profile.imageModel).label,
                    onPromptChange = viewModel::updateStudioImagePrompt,
                    onPickSource = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onClearSource = viewModel::clearStudioSourceImage,
                    onGenerateOrEdit = viewModel::runStudioImageGenOrEdit,
                    onSave = viewModel::saveImageFileToGallery,
                    onShare = { path ->
                        if (!MediaUtils.shareFile(context, File(path), "image/png", "Share image")) {
                            viewModel.showMessage("Unable to share this image on this device.")
                        }
                    }
                )

                1 -> VideoLabContent(
                    state = studioState,
                    onPickVideo = {
                        videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
                    },
                    onRangeChange = viewModel::updateVideoTrimRange,
                    onAudioToggle = viewModel::setVideoIncludeAudio,
                    onTrim = viewModel::executeVideoTrim,
                    onQuestionChange = viewModel::updateVideoQuestion,
                    onAnalyze = viewModel::analyzeStudioVideo,
                    onPreview = { path, title -> previewVideoPath = path to title },
                    onSaveVideo = viewModel::saveVideoFileToGallery,
                    onShareVideo = { path ->
                        if (!MediaUtils.shareFile(context, File(path), "video/mp4", "Share video")) {
                            viewModel.showMessage("Unable to share this video on this device.")
                        }
                    }
                )

                else -> PdfLabContent(
                    state = studioState,
                    onPickPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                    onQuestionChange = viewModel::updatePdfQuestion,
                    onAskPdf = viewModel::askStudioPdf
                )
            }
        }
    }

    previewVideoPath?.let { (path, title) ->
        VideoPreviewDialog(path, title) { previewVideoPath = null }
    }
}

@Composable
private fun ImageLabContent(
    state: StudioUiState,
    imageModelLabel: String,
    onPromptChange: (String) -> Unit,
    onPickSource: () -> Unit,
    onClearSource: () -> Unit,
    onGenerateOrEdit: () -> Unit,
    onSave: (String) -> Unit,
    onShare: (String) -> Unit
) {
    Text(
        text = "Generate or edit images using $imageModelLabel. Requires Firebase Blaze billing.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (state.sourceImagePath != null && File(state.sourceImagePath).exists()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Source image (Edit mode)", style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = onClearSource) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear source image")
                    }
                }
                AsyncImage(
                    model = File(state.sourceImagePath),
                    contentDescription = "Source image to edit",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }
        }
    } else {
        OutlinedButton(
            onClick = onPickSource,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("studio_pick_image_button")
        ) {
            Icon(Icons.Filled.Image, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("Attach photo to edit (optional)")
        }
    }

    OutlinedTextField(
        value = state.imagePrompt,
        onValueChange = onPromptChange,
        label = {
            Text(
                if (state.sourceImagePath != null) "Describe the edit (Hindi, Hinglish, or English)"
                else "Describe the image to generate"
            )
        },
        minLines = 3,
        maxLines = 5,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_image_prompt_input")
    )

    Button(
        onClick = onGenerateOrEdit,
        enabled = state.imagePrompt.isNotBlank() && !state.isImageLoading,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("studio_generate_image_button")
    ) {
        if (state.isImageLoading) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(10.dp))
            Text("Generating (may take 30–60s)…")
        } else {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(if (state.sourceImagePath != null) "Edit Image" else "Generate Image")
        }
    }

    state.imageError?.let { err ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(12.dp)
            )
        }
    }

    if (state.generatedImagePath != null && File(state.generatedImagePath).exists()) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Result", style = MaterialTheme.typography.titleSmall)
                AsyncImage(
                    model = File(state.generatedImagePath),
                    contentDescription = "Generated studio image",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSave(state.generatedImagePath) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Save")
                    }
                    OutlinedButton(
                        onClick = { onShare(state.generatedImagePath) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Share, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Share")
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoLabContent(
    state: StudioUiState,
    onPickVideo: () -> Unit,
    onRangeChange: (Float, Float) -> Unit,
    onAudioToggle: (Boolean) -> Unit,
    onTrim: () -> Unit,
    onQuestionChange: (String) -> Unit,
    onAnalyze: () -> Unit,
    onPreview: (String, String) -> Unit,
    onSaveVideo: (String) -> Unit,
    onShareVideo: (String) -> Unit
) {
    // Honest capability disclosure banner
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = StatusWarning.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, StatusWarning.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(Icons.Filled.Info, null, tint = StatusWarning, modifier = Modifier.size(18.dp))
            Text(
                text = "Real on-device MP4 trimming, audio muting, and Gemini video analysis work now. Cloud text/image-to-video generation, burned-in captions, transitions, cropping, and music mixing require an external paid server/API (e.g., Vertex AI Veo + FFmpeg backend).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
    }

    OutlinedButton(
        onClick = onPickVideo,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_pick_video_button")
    ) {
        Icon(Icons.Filled.Videocam, null, Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(state.videoName ?: "Select video from device")
    }

    val meta = state.videoMetadata
    if (state.videoPath != null && meta != null) {
        val startMs = (meta.durationMs * state.trimStartFraction).toLong()
        val endMs = (meta.durationMs * state.trimEndFraction).toLong()

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${meta.width}×${meta.height} · ${MediaUtils.formatDuration(meta.durationMs)} · ${MediaUtils.formatBytes(meta.sizeBytes)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )

                Text(
                    text = "Trim range: ${MediaUtils.formatDuration(startMs)} → ${MediaUtils.formatDuration(endMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                RangeSlider(
                    value = state.trimStartFraction..state.trimEndFraction,
                    onValueChange = { range -> onRangeChange(range.start, range.endInclusive) }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (meta.hasAudio) "Keep original audio track" else "No audio track detected",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(
                        checked = state.includeAudio && meta.hasAudio,
                        enabled = meta.hasAudio,
                        onCheckedChange = onAudioToggle
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onPreview(state.videoPath, state.videoName ?: "Source video") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Preview")
                    }
                    Button(
                        onClick = onTrim,
                        enabled = !state.isVideoProcessing,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("studio_trim_video_button")
                    ) {
                        Icon(Icons.Filled.ContentCut, null, Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Trim MP4")
                    }
                }
            }
        }

        if (state.trimmedVideoPath != null && File(state.trimmedVideoPath).exists()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Processed MP4 ready", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${File(state.trimmedVideoPath).name} (${MediaUtils.formatBytes(File(state.trimmedVideoPath).length())})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onPreview(state.trimmedVideoPath, "Trimmed MP4") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Play") }
                        Button(
                            onClick = { onSaveVideo(state.trimmedVideoPath) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Save") }
                        OutlinedButton(
                            onClick = { onShareVideo(state.trimmedVideoPath) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Share") }
                    }
                }
            }
        }

        OutlinedTextField(
            value = state.videoQuestion,
            onValueChange = onQuestionChange,
            label = { Text("Ask Gemini about this video") },
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = onAnalyze,
            enabled = !state.isVideoProcessing,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isVideoProcessing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text("Processing…")
            } else {
                Text("Analyze Video with Gemini")
            }
        }
    }

    state.videoError?.let { err ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
        }
    }

    if (!state.videoAnalysis.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            FormattedAiText(
                text = state.videoAnalysis,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}

@Composable
private fun PdfLabContent(
    state: StudioUiState,
    onPickPdf: () -> Unit,
    onQuestionChange: (String) -> Unit,
    onAskPdf: () -> Unit
) {
    Text(
        text = "Upload a PDF (up to 18 MB) to summarize or ask questions in Hindi, Hinglish, or English.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    OutlinedButton(
        onClick = onPickPdf,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("studio_pick_pdf_button")
    ) {
        Icon(Icons.Filled.Description, null, Modifier.size(18.dp))
        Spacer(Modifier.size(8.dp))
        Text(state.pdfName ?: "Select PDF document")
    }

    if (state.pdfPath != null) {
        Text(
            text = buildString {
                append(MediaUtils.formatBytes(state.pdfSizeBytes))
                state.pdfPageCount?.let { append(" · $it pages") }
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )

        OutlinedTextField(
            value = state.pdfQuestion,
            onValueChange = onQuestionChange,
            label = { Text("Question (leave blank to summarize)") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = onAskPdf,
            enabled = !state.isPdfLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("studio_ask_pdf_button")
        ) {
            if (state.isPdfLoading) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text("Reading PDF…")
            } else {
                Text(if (state.pdfQuestion.isBlank()) "Summarize PDF" else "Ask Question")
            }
        }
    }

    state.pdfError?.let { err ->
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp))
        }
    }

    if (!state.pdfAnswer.isNullOrBlank()) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            FormattedAiText(
                text = state.pdfAnswer,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}
