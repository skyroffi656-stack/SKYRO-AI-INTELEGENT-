package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class MessageRole {
    USER, ASSISTANT, SYSTEM;
    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

enum class AttachmentType {
    NONE, IMAGE, VIDEO, PDF, EDITED_IMAGE, TRIMMED_VIDEO;
    companion object {
        fun fromRaw(raw: String?): AttachmentType =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class MessageStatus {
    COMPLETE, ERROR, NEEDS_EXTERNAL_SERVICE;
    companion object {
        fun fromRaw(raw: String?): MessageStatus =
            entries.firstOrNull { it.name == raw } ?: COMPLETE
    }
}

enum class ProjectCategory(val label: String) {
    CHAT("Chat"),
    IMAGE("Image"),
    VIDEO("Video"),
    DOCUMENT("Document"),
    PROMPT("Prompt");
    companion object {
        fun fromRaw(raw: String?): ProjectCategory =
            entries.firstOrNull { it.name == raw } ?: CHAT
    }
}

enum class BackupType(val label: String) {
    MANUAL("Manual Backup"),
    AUTO("Auto Backup"),
    EXPORT_JSON("JSON Export"),
    RESTORE_JSON("JSON Restore");
    companion object {
        fun fromRaw(raw: String?): BackupType =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

enum class SkyroLanguage(val code: String, val label: String, val shortLabel: String) {
    EN_IN("en-IN", "English / Hinglish (India)", "EN/HI"),
    HI_IN("hi-IN", "हिन्दी (Hindi)", "HI"),
    EN_US("en-US", "English (US)", "EN");
    companion object {
        fun fromCode(code: String?): SkyroLanguage =
            entries.firstOrNull { it.code == code } ?: EN_IN
    }
}

enum class TextModelOption(val modelId: String, val label: String, val tier: String) {
    HYDROGEN("gemini-4-hydrogen", "Gemini 4 Hydrogen", "Free tier · Recommended"),
    FLASH_LITE("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", "Free tier · Ultra fast"),
    FLASH_38("gemini-3.8-flash", "Gemini 3.8 Flash", "Free tier · Balanced");
    companion object {
        fun fromId(id: String?): TextModelOption =
            entries.firstOrNull { it.modelId == id } ?: HYDROGEN
    }
}

enum class ImageModelOption(val modelId: String, val label: String, val tier: String) {
    NANO_BANANA("gemini-nano-banana-2.1", "Nano Banana 2.1", "Blaze plan · Default"),
    PRO_IMAGE("gemini-3-pro-image", "Gemini 3 Pro Image", "Blaze plan · Studio"),
    FLASH_LITE_IMAGE("gemini-3.1-flash-lite-image", "Nano Banana 2 Lite", "Blaze plan · Fast");
    companion object {
        fun fromId(id: String?): ImageModelOption =
            entries.firstOrNull { it.modelId == id } ?: NANO_BANANA
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "SKYRO User",
    val email: String = "",
    val preferredLanguage: String = SkyroLanguage.EN_IN.code,
    val textModel: String = TextModelOption.HYDROGEN.modelId,
    val imageModel: String = ImageModelOption.NANO_BANANA.modelId,
    val autoSpeak: Boolean = false,
    val agentMode: Boolean = true,
    val autoBackup: Boolean = true,
    val trainingConsent: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatSession(
    @DocumentId val id: String = "",
    val title: String = "New chat",
    val preview: String = "",
    val messageCount: Long = 0L,
    val pinned: Boolean = false,
    val projectTag: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val role: String = MessageRole.USER.name,
    val text: String = "",
    val toolUsed: String? = null,
    val attachmentType: String = AttachmentType.NONE.name,
    val attachmentName: String? = null,
    val localMediaPath: String? = null,
    val status: String = MessageStatus.COMPLETE.name,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val messageRole: MessageRole get() = MessageRole.fromRaw(role)
    val mediaType: AttachmentType get() = AttachmentType.fromRaw(attachmentType)
    val messageStatus: MessageStatus get() = MessageStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class SavedProject(
    @DocumentId val id: String = "",
    val title: String = "",
    val category: String = ProjectCategory.CHAT.name,
    val summary: String = "",
    val sourceChatId: String? = null,
    val localFilePath: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val projectCategory: ProjectCategory get() = ProjectCategory.fromRaw(category)
}

@Keep
@IgnoreExtraProperties
data class BackupRecord(
    @DocumentId val id: String = "",
    val label: String = "",
    val backupType: String = BackupType.MANUAL.name,
    val chatCount: Long = 0L,
    val messageCount: Long = 0L,
    val projectCount: Long = 0L,
    val sizeBytes: Long = 0L,
    val checksum: String = "",
    val snapshotNotes: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val type: BackupType get() = BackupType.fromRaw(backupType)
}

data class PendingAttachment(
    val type: AttachmentType,
    val displayName: String,
    val localPath: String,
    val mimeType: String,
    val sizeBytes: Long,
    val pageCount: Int? = null,
    val durationMs: Long? = null
)

enum class AgentTool {
    CHAT,
    GENERATE_IMAGE,
    EDIT_IMAGE,
    ANALYZE_IMAGE,
    ANALYZE_VIDEO,
    ANALYZE_DOCUMENT,
    UNSUPPORTED_VIDEO_OP
}

data class AgentRouteDecision(
    val tool: AgentTool,
    val prompt: String,
    val reason: String
)

data class ExportSummary(
    val json: String,
    val chatCount: Int,
    val messageCount: Int,
    val projectCount: Int,
    val sizeBytes: Long,
    val checksum: String
)

data class VideoMetadataInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val hasAudio: Boolean
)
