package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.UnknownException
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "SkyroAiService"
private const val PRIMARY_TIMEOUT_MS = 18_000L
private const val FALLBACK_TIMEOUT_MS = 30_000L
private const val ROUTER_TIMEOUT_MS = 6_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)
private val NON_TRANSIENT_ERROR_PHRASES = listOf(
    "app check",
    "api key",
    "permission denied",
    "unauthenticated",
    "invalid argument",
)
private val TOOL_INTENT_KEYWORDS = listOf(
    "image", "photo", "pic", "picture", "tasveer", "logo", "poster", "wallpaper", "banner", "draw",
    "generate", "banao", "bana do", "edit", "badlo", "change", "remove", "background", "bg ",
    "bright", "cinematic", "color", "colour", "filter", "crop", "resize", "blur",
    "video", "clip", "reel", "short", "music", "gaana", "song", "audio", "caption", "subtitle",
    "transition", "pdf", "document", "file", "summarize"
)
private val IMAGE_EDIT_OR_GEN_KEYWORDS = listOf(
    "edit", "change", "badlo", "remove", "hatado", "hatao", "add", "lagao", "background", "bg ",
    "bright", "dark", "cinematic", "filter", "crop", "resize", "blur", "color", "colour",
    "generate", "create", "draw", "banao", "bana do", "convert", "transform", "retouch", "enhance",
    "waisa", "replace", "swap", "style"
)
private val COMPLEX_PROMPT_KEYWORDS = listOf(
    "explain", "detail", "detailed", "step by step", "step-by-step", "compare", "difference",
    "code", "kotlin", "python", "java", "javascript", "sql", "debug", "error", "bug", "fix",
    "write", "essay", "article", "plan", "roadmap", "architecture", "analyze", "analyse",
    "calculate", "solve", "proof", "algorithm", "why", "kaise kaam", "samjhao", "vistaar",
    "translate", "summarize", "summary", "pros and cons", "list of", "recipe"
)
private val CODE_OR_MATH_REGEX = Regex("[{}`=<>]|\\d+\\s*[+\\-*/^%]\\s*\\d+")

// Lean, high-signal system prompt: cuts prefill tokens while enforcing fast, direct, multilingual replies.
private const val SKYRO_SYSTEM_INSTRUCTION = """You are SKYRO, a multilingual Android AI assistant.
- Match the user's language naturally: Hindi (Devanagari), Hinglish, or English.
- Give short, direct answers by default; give detailed explanations only when asked.
- Handle typos, short phrasing, and follow-ups ("isko edit karo", "waisa hi banao") from context. Ask questions only if essential; never repeat filler.
- Be honest: on-device video trim/mute works in Media Studio; cloud video generation, captions, transitions, and music mixing need an external backend."""

fun formatAiErrorMessage(error: Throwable): String {
    val chain = generateSequence(error) { it.cause }.take(6).toList()
    val root = chain.lastOrNull() ?: error
    val topMsg = error.localizedMessage ?: error.javaClass.simpleName
    val rootMsg = root.localizedMessage ?: root.javaClass.simpleName
    return if (root !== error && rootMsg.isNotBlank() && rootMsg != topMsg) {
        "$topMsg ($rootMsg)"
    } else {
        topMsg
    }
}

class SkyroAiService {

    private val cacheLock = Any()
    private val textModelCache = mutableMapOf<String, GenerativeModel>()
    private val imageModelCache = mutableMapOf<String, GenerativeModel>()

    private fun supportedThinkingLevel(modelId: String): ThinkingLevel = when (modelId) {
        TextModelOption.FLASH_LITE.modelId -> ThinkingLevel.MINIMAL
        else -> ThinkingLevel.LOW // gemini-4-hydrogen and gemini-3.8-flash reject MINIMAL with HTTP 400
    }

    private fun getTextModel(modelId: String): GenerativeModel =
        synchronized(cacheLock) {
            textModelCache.getOrPut(modelId) {
                Firebase.ai.generativeModel(
                    modelName = modelId,
                    systemInstruction = content { text(SKYRO_SYSTEM_INSTRUCTION) },
                    generationConfig = generationConfig {
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = supportedThinkingLevel(modelId)
                        }
                    }
                )
            }
        }

    private fun getImageModel(modelId: String): GenerativeModel =
        synchronized(cacheLock) {
            imageModelCache.getOrPut(modelId) {
                Firebase.ai.generativeModel(
                    modelName = modelId,
                    generationConfig = generationConfig {
                        responseModalities = listOf(ResponseModality.IMAGE)
                    }
                )
            }
        }

    /** Constructs the model client locally in memory with zero network calls. */
    fun prewarmClient(modelId: String) {
        runCatching {
            getTextModel(modelId)
            getTextModel(TextModelOption.FLASH_LITE.modelId)
        }
    }

    private val fallbackTextModel by lazy {
        getTextModel(TextModelOption.FLASH_LITE.modelId)
    }

    private val routerSchema = Schema.obj(
        properties = mapOf(
            "tool" to Schema.enumeration(
                values = listOf(
                    "CHAT",
                    "GENERATE_IMAGE",
                    "EDIT_IMAGE",
                    "ANALYZE_IMAGE",
                    "ANALYZE_VIDEO",
                    "ANALYZE_DOCUMENT",
                    "UNSUPPORTED_VIDEO_OP"
                ),
                description = "Best tool to handle the user's request"
            ),
            "prompt" to Schema.string(
                description = "Clean, focused prompt for the selected tool"
            ),
            "reason" to Schema.string(
                description = "Short explanation"
            )
        )
    )

    private val routerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = TextModelOption.FLASH_LITE.modelId,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = routerSchema
                maxOutputTokens = 512
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    /**
     * Conservative fast-path: routes clearly simple conversational queries to Flash-Lite
     * for sub-second TTFT while keeping complex/reasoning/coding prompts on the user's selected model.
     */
    fun selectChatModel(preferredModelId: String, userText: String): String {
        if (preferredModelId == TextModelOption.FLASH_LITE.modelId) return preferredModelId
        val trimmed = userText.trim()
        val lower = trimmed.lowercase()
        val wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
        val isComplex = wordCount > 8 ||
            trimmed.length > 60 ||
            CODE_OR_MATH_REGEX.containsMatchIn(trimmed) ||
            COMPLEX_PROMPT_KEYWORDS.any { it in lower }
        return if (isComplex) preferredModelId else TextModelOption.FLASH_LITE.modelId
    }

    private fun isNonTransientAuthOrClientError(e: Throwable): Boolean {
        val fullMessage = generateSequence(e) { it.cause }
            .take(5)
            .joinToString(" | ") { it.message.orEmpty().lowercase() }
        return NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(fullMessage) ||
            NON_TRANSIENT_ERROR_PHRASES.any { phrase -> phrase in fullMessage }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (isNonTransientAuthOrClientError(e)) {
            return false
        }
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is UnknownException) {
            Log.w(TAG, "UnknownException cause: ${formatAiErrorMessage(e)}", e)
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primaryModelId: String,
        block: suspend (GenerativeModel, isFallback: Boolean) -> T
    ): T {
        val primary = getTextModel(primaryModelId)
        if (primaryModelId == TextModelOption.FLASH_LITE.modelId) {
            return withTimeout(FALLBACK_TIMEOUT_MS) { block(primary, true) }
        }
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, false) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($primaryModelId) timed out; falling back to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($primaryModelId) failed (${formatAiErrorMessage(e)}); falling back to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackTextModel, true) }
    }

    suspend fun routeUserRequest(
        userText: String,
        hasAttachedImage: Boolean,
        hasActiveImageInChat: Boolean,
        hasAttachedVideo: Boolean,
        hasAttachedPdf: Boolean
    ): AgentRouteDecision {
        // Deterministic zero-latency fast paths
        if (hasAttachedPdf) {
            return AgentRouteDecision(AgentTool.ANALYZE_DOCUMENT, userText, "Reading PDF")
        }
        if (hasAttachedVideo) {
            val lower = userText.lowercase()
            val wantsCloudVideoEdit = listOf(
                "caption", "subtitle", "music", "gaana", "song", "transition", "crop", "filter", "text overlay"
            ).any { it in lower }
            return if (wantsCloudVideoEdit) {
                AgentRouteDecision(AgentTool.UNSUPPORTED_VIDEO_OP, userText, "Checking video support")
            } else {
                AgentRouteDecision(AgentTool.ANALYZE_VIDEO, userText, "Analyzing video")
            }
        }

        val lower = userText.lowercase()

        // Obvious image Q&A with no edit/generation intent skips the router API call
        if (hasAttachedImage && IMAGE_EDIT_OR_GEN_KEYWORDS.none { it in lower }) {
            return AgentRouteDecision(AgentTool.ANALYZE_IMAGE, userText, "Analyzing image")
        }

        // Skip router network call for ordinary chat turns with no attachment or tool keyword
        val mightNeedTool = hasAttachedImage ||
            TOOL_INTENT_KEYWORDS.any { it in lower } ||
            (hasActiveImageInChat && (lower.contains("isko") || lower.contains("ise") || lower.contains("waisa") || lower.contains("same")))
        if (!mightNeedTool) {
            return AgentRouteDecision(AgentTool.CHAT, userText, "Answering directly")
        }

        val routingPrompt = buildString {
            append("Pick tool for SKYRO request. ")
            append("attachedImg=").append(hasAttachedImage)
            append(", activeImg=").append(hasActiveImageInChat)
            append(", attachedVid=").append(hasAttachedVideo)
            append(", attachedPdf=").append(hasAttachedPdf)
            appendLine(".")
            appendLine("Rules: GENERATE_IMAGE=create new image/logo/poster; EDIT_IMAGE=modify image (needs attachedImg or activeImg); ANALYZE_IMAGE=describe attachedImg; UNSUPPORTED_VIDEO_OP=generate video or add music/captions/transitions; else CHAT.")
            append("Msg: \"").append(userText).append("\"")
        }

        return withContext(Dispatchers.IO) {
            try {
                val jsonString = withTimeout(ROUTER_TIMEOUT_MS) {
                    val buffer = StringBuilder()
                    routerModel.generateContentStream(routingPrompt).collect { chunk ->
                        buffer.append(chunk.text.orEmpty())
                    }
                    buffer.toString()
                }
                val json = JSONObject(jsonString)
                val toolName = json.optString("tool", "CHAT")
                val tool = AgentTool.entries.firstOrNull { it.name == toolName } ?: AgentTool.CHAT
                AgentRouteDecision(
                    tool = tool,
                    prompt = json.optString("prompt", userText).ifBlank { userText },
                    reason = json.optString("reason", "Answering directly")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Agent routing failed (${formatAiErrorMessage(e)}), defaulting to CHAT", e)
                val fallbackTool = if (hasAttachedImage) AgentTool.ANALYZE_IMAGE else AgentTool.CHAT
                AgentRouteDecision(fallbackTool, userText, "Answering directly")
            }
        }
    }

    suspend fun streamChat(
        modelId: String,
        history: List<Content>,
        userContent: Content,
        onPartial: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        runWithFallback(modelId) { model, isFallback ->
            val accumulated = StringBuilder()
            try {
                val chat = model.startChat(history = history)
                chat.sendMessageStream(userContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onPartial(accumulated.toString())
                    }
                }
                accumulated.toString()
            } catch (e: UnknownException) {
                // Only fall back to unary once on Flash-Lite when nothing has streamed yet.
                // On primary model, rethrow so runWithFallback fails over directly to Flash-Lite streaming.
                if (isNonTransientAuthOrClientError(e) || !isFallback || accumulated.isNotEmpty()) {
                    throw e
                }
                Log.w(TAG, "Flash-Lite stream hit UnknownException (${formatAiErrorMessage(e)}); retrying unary", e)
                val response = model.startChat(history = history).sendMessage(userContent)
                val text = response.text.orEmpty()
                if (text.isNotEmpty()) onPartial(text)
                text
            }
        }
    }

    suspend fun streamMultimodal(
        modelId: String,
        promptContent: Content,
        onPartial: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        runWithFallback(modelId) { model, isFallback ->
            val accumulated = StringBuilder()
            try {
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onPartial(accumulated.toString())
                    }
                }
                accumulated.toString()
            } catch (e: UnknownException) {
                if (isNonTransientAuthOrClientError(e) || !isFallback || accumulated.isNotEmpty()) {
                    throw e
                }
                Log.w(TAG, "Flash-Lite multimodal stream hit UnknownException (${formatAiErrorMessage(e)}); retrying unary", e)
                val response = model.generateContent(promptContent)
                val text = response.text.orEmpty()
                if (text.isNotEmpty()) onPartial(text)
                text
            }
        }
    }

    suspend fun generateImage(
        imageModelId: String,
        prompt: String
    ): Bitmap = withContext(Dispatchers.IO) {
        val model = getImageModel(imageModelId)
        val response = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
            model.generateContent(prompt)
        }
        val imagePart = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<ImagePart>()
            ?.firstOrNull()
        imagePart?.image
            ?: throw IllegalStateException("No image was returned by $imageModelId.")
    }

    suspend fun editImage(
        imageModelId: String,
        sourceBitmap: Bitmap,
        instruction: String
    ): Bitmap = withContext(Dispatchers.IO) {
        val model = getImageModel(imageModelId)
        val response = withTimeout(IMAGE_GEN_TIMEOUT_MS) {
            model.generateContent(
                content {
                    image(sourceBitmap)
                    text(instruction)
                }
            )
        }
        val imagePart = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<ImagePart>()
            ?.firstOrNull()
        imagePart?.image
            ?: throw IllegalStateException("No edited image was returned by $imageModelId.")
    }

    suspend fun analyzeDocument(
        modelId: String,
        pdfBytes: ByteArray,
        question: String,
        onPartial: (String) -> Unit
    ): String {
        val promptContent = content {
            inlineData(pdfBytes, "application/pdf")
            text(question.ifBlank { "Summarize this PDF concisely with key takeaways." })
        }
        return streamMultimodal(modelId, promptContent, onPartial)
    }

    suspend fun analyzeVideoInline(
        modelId: String,
        videoBytes: ByteArray,
        mimeType: String,
        question: String,
        onPartial: (String) -> Unit
    ): String {
        val promptContent = content {
            inlineData(videoBytes, mimeType)
            text(question.ifBlank { "Briefly summarize what happens in this video and its key points." })
        }
        return streamMultimodal(modelId, promptContent, onPartial)
    }

    suspend fun analyzeVideoKeyframes(
        modelId: String,
        frames: List<Bitmap>,
        durationMs: Long,
        question: String,
        onPartial: (String) -> Unit
    ): String {
        val promptContent = content {
            text(
                "Note: Large video (>18 MB); analyzing ${frames.size} evenly spaced keyframes from a ${durationMs / 1000}s clip (no audio). Question: $question"
            )
            frames.forEach { frame -> image(frame) }
        }
        return streamMultimodal(modelId, promptContent, onPartial)
    }
}
