package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.media.MediaUtils
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

private const val TAG = "SkyroRepository"

class SkyroRepository(
    private val appContext: Context,
    private val db: FirebaseFirestore
) {
    constructor(context: Context) : this(
        context.applicationContext,
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val auth = Firebase.auth

    val databaseId: String
        get() = appContext.getString(R.string.firestore_database_id)

    private fun requireUserId(): String =
        auth.currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("User must be signed in with Google before accessing SKYRO cloud data.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)
    private fun chatsCol(uid: String) = userDoc(uid).collection("chats")
    private fun messagesCol(uid: String, chatId: String) = chatsCol(uid).document(chatId).collection("messages")
    private fun projectsCol(uid: String) = userDoc(uid).collection("projects")
    private fun backupsCol(uid: String) = userDoc(uid).collection("backups")

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    suspend fun ensureUserProfile(displayName: String, email: String?): Result<UserProfile> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
            path = ref.path
            val snapshot = ref.get().await()
            if (snapshot.exists()) {
                val existing = snapshot.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (existing != null) return Result.success(existing)
            }
            val safeName = displayName.trim().ifBlank { "SKYRO User" }.take(100)
            val safeEmail = email?.trim()?.take(160)?.takeIf { it.isNotBlank() }
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "displayName" to safeName,
                "email" to safeEmail,
                "preferredLanguage" to SkyroLanguage.EN_IN.code,
                "textModel" to TextModelOption.HYDROGEN.modelId,
                "imageModel" to ImageModelOption.NANO_BANANA.modelId,
                "autoSpeak" to false,
                "agentMode" to true,
                "autoBackup" to true,
                "trainingConsent" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(
                UserProfile(
                    id = uid,
                    userId = uid,
                    displayName = safeName,
                    email = safeEmail.orEmpty()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeProfile(): Flow<UserProfile?> = flow {
        val uid = requireUserId()
        val path = "users/$uid"
        emitAll(
            userDoc(uid).snapshots()
                .map { snapshot ->
                    snapshot.toObject(
                        UserProfile::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fe ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    suspend fun updatePreferences(
        preferredLanguage: String? = null,
        textModel: String? = null,
        imageModel: String? = null,
        autoSpeak: Boolean? = null,
        agentMode: Boolean? = null,
        autoBackup: Boolean? = null,
        trainingConsent: Boolean? = null,
        displayName: String? = null
    ): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val ref = userDoc(uid)
            path = ref.path
            val updates = mutableMapOf<String, Any?>(
                "preferredLanguage" to preferredLanguage?.takeIf { SkyroLanguage.entries.any { l -> l.code == it } },
                "textModel" to textModel?.takeIf { TextModelOption.entries.any { m -> m.modelId == it } },
                "imageModel" to imageModel?.takeIf { ImageModelOption.entries.any { m -> m.modelId == it } },
                "autoSpeak" to autoSpeak,
                "agentMode" to agentMode,
                "autoBackup" to autoBackup,
                "trainingConsent" to trainingConsent,
                "displayName" to displayName?.trim()?.take(100)?.takeIf { it.isNotEmpty() },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    fun observeChats(): Flow<List<ChatSession>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/chats"
        emitAll(
            chatsCol(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        ChatSession::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareByDescending<ChatSession> { it.pinned }
                            .thenByDescending { it.updatedAt?.toDate()?.time ?: 0L }
                    )
                }
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(chatId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        require(chatId.isNotBlank()) { "Chat ID cannot be blank" }
        val path = "users/$uid/chats/$chatId/messages"
        emitAll(
            messagesCol(uid, chatId)
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun newChatId(): String {
        val uid = requireUserId()
        return chatsCol(uid).document().id
    }

    fun newMessageId(chatId: String): String {
        val uid = requireUserId()
        return messagesCol(uid, chatId).document().id
    }

    suspend fun createChatAndAddMessage(
        chatId: String,
        title: String,
        messageId: String,
        role: MessageRole,
        text: String,
        toolUsed: String? = null,
        attachmentType: AttachmentType = AttachmentType.NONE,
        attachmentName: String? = null,
        localMediaPath: String? = null,
        status: MessageStatus = MessageStatus.COMPLETE
    ): Result<Unit> {
        var path = "users/unauthenticated/chats/$chatId"
        return try {
            val uid = requireUserId()
            val chatRef = chatsCol(uid).document(chatId)
            val msgRef = messagesCol(uid, chatId).document(messageId)
            path = chatRef.path
            val safeTitle = title.trim().ifBlank { "New chat" }.take(120)
            val safeText = text.take(20000)
            val chatPayload = mapOf(
                "title" to safeTitle,
                "preview" to safeText.replace("\n", " ").trim().take(240),
                "messageCount" to 1L,
                "pinned" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val msgPayload = mutableMapOf<String, Any?>(
                "role" to role.name,
                "text" to safeText,
                "toolUsed" to toolUsed?.take(60)?.takeIf { it.isNotBlank() },
                "attachmentType" to attachmentType.name,
                "attachmentName" to attachmentName?.take(200)?.takeIf { it.isNotBlank() },
                "localMediaPath" to localMediaPath?.take(500)?.takeIf { it.isNotBlank() },
                "status" to status.name,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val batch = db.batch()
            batch.set(chatRef, chatPayload)
            batch.set(msgRef, msgPayload)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createChat(title: String, preview: String = ""): Result<String> {
        var path = "users/unauthenticated/chats"
        return try {
            val uid = requireUserId()
            val ref = chatsCol(uid).document()
            path = ref.path
            val safeTitle = title.trim().ifBlank { "New chat" }.take(120)
            val safePreview = preview.trim().take(240)
            val payload = mapOf(
                "title" to safeTitle,
                "preview" to safePreview,
                "messageCount" to 0L,
                "pinned" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameChat(chatId: String, title: String): Result<Unit> {
        var path = "users/unauthenticated/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = chatsCol(uid).document(chatId)
            path = ref.path
            ref.update(
                mapOf(
                    "title" to title.trim().ifBlank { "New chat" }.take(120),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun togglePinChat(chatId: String, pinned: Boolean): Result<Unit> {
        var path = "users/unauthenticated/chats/$chatId"
        return try {
            val uid = requireUserId()
            val ref = chatsCol(uid).document(chatId)
            path = ref.path
            ref.update(
                mapOf(
                    "pinned" to pinned,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addMessage(
        chatId: String,
        role: MessageRole,
        text: String,
        toolUsed: String? = null,
        attachmentType: AttachmentType = AttachmentType.NONE,
        attachmentName: String? = null,
        localMediaPath: String? = null,
        status: MessageStatus = MessageStatus.COMPLETE,
        newChatTitle: String? = null,
        messageId: String? = null
    ): Result<String> {
        var path = "users/unauthenticated/chats/$chatId/messages"
        return try {
            val uid = requireUserId()
            val msgRef = if (!messageId.isNullOrBlank()) {
                messagesCol(uid, chatId).document(messageId)
            } else {
                messagesCol(uid, chatId).document()
            }
            path = msgRef.path
            val safeText = text.take(20000)
            val payload = mutableMapOf<String, Any?>(
                "role" to role.name,
                "text" to safeText,
                "toolUsed" to toolUsed?.take(60)?.takeIf { it.isNotBlank() },
                "attachmentType" to attachmentType.name,
                "attachmentName" to attachmentName?.take(200)?.takeIf { it.isNotBlank() },
                "localMediaPath" to localMediaPath?.take(500)?.takeIf { it.isNotBlank() },
                "status" to status.name,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val chatUpdates = mutableMapOf<String, Any?>(
                "preview" to safeText.replace("\n", " ").trim().take(240),
                "messageCount" to FieldValue.increment(1L),
                "title" to newChatTitle?.trim()?.take(120)?.takeIf { it.isNotEmpty() },
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            // Single atomic batch cuts write latency in half compared to two sequential awaits.
            val batch = db.batch()
            batch.set(msgRef, payload)
            batch.update(chatsCol(uid).document(chatId), chatUpdates)
            batch.commit().await()

            Result.success(msgRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChat(chatId: String): Result<Unit> {
        var path = "users/unauthenticated/chats/$chatId"
        return try {
            val uid = requireUserId()
            path = "users/$uid/chats/$chatId"
            val msgs = messagesCol(uid, chatId).get().await()
            val chunks = msgs.documents.chunked(400)
            for (chunk in chunks) {
                val batch = db.batch()
                for (doc in chunk) {
                    batch.delete(doc.reference)
                }
                batch.commit().await()
            }
            chatsCol(uid).document(chatId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeProjects(): Flow<List<SavedProject>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/projects"
        emitAll(
            projectsCol(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        SavedProject::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun saveProject(
        title: String,
        category: ProjectCategory,
        summary: String,
        sourceChatId: String? = null,
        localFilePath: String? = null
    ): Result<String> {
        var path = "users/unauthenticated/projects"
        return try {
            val uid = requireUserId()
            val ref = projectsCol(uid).document()
            path = ref.path
            val payload = mutableMapOf<String, Any?>(
                "title" to title.trim().ifBlank { "Untitled Project" }.take(120),
                "category" to category.name,
                "summary" to summary.trim().take(4000),
                "sourceChatId" to sourceChatId?.take(128)?.takeIf { it.isNotBlank() },
                "localFilePath" to localFilePath?.take(500)?.takeIf { it.isNotBlank() },
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var path = "users/unauthenticated/projects/$projectId"
        return try {
            val uid = requireUserId()
            val ref = projectsCol(uid).document(projectId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeBackups(): Flow<List<BackupRecord>> = flow {
        val uid = requireUserId()
        val path = "users/$uid/backups"
        emitAll(
            backupsCol(uid)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(
                        BackupRecord::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val fe = unwrapFirestoreError(error)
                    if (fe == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == uid) {
                        handleFirestoreError(fe ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun buildFullExport(): Result<ExportSummary> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val profileSnap = userDoc(uid).get().await()
            val chatsSnap = chatsCol(uid).get().await()
            val projectsSnap = projectsCol(uid).get().await()

            var totalMessages = 0
            val chatsArray = JSONArray()
            for (chatDoc in chatsSnap.documents) {
                val chatObj = JSONObject().apply {
                    put("id", chatDoc.id)
                    put("title", chatDoc.getString("title").orEmpty())
                    put("preview", chatDoc.getString("preview").orEmpty())
                    put("pinned", chatDoc.getBoolean("pinned") ?: false)
                    put("projectTag", chatDoc.getString("projectTag"))
                    put("createdAtMs", chatDoc.getTimestamp("createdAt")?.toDate()?.time ?: 0L)
                    put("updatedAtMs", chatDoc.getTimestamp("updatedAt")?.toDate()?.time ?: 0L)
                }
                val msgsSnap = messagesCol(uid, chatDoc.id)
                    .orderBy("createdAt", Query.Direction.ASCENDING)
                    .get()
                    .await()
                val msgsArray = JSONArray()
                for (msgDoc in msgsSnap.documents) {
                    totalMessages++
                    msgsArray.put(JSONObject().apply {
                        put("role", msgDoc.getString("role") ?: MessageRole.USER.name)
                        put("text", msgDoc.getString("text").orEmpty())
                        put("toolUsed", msgDoc.getString("toolUsed"))
                        put("attachmentType", msgDoc.getString("attachmentType") ?: AttachmentType.NONE.name)
                        put("attachmentName", msgDoc.getString("attachmentName"))
                        put("localMediaPath", msgDoc.getString("localMediaPath"))
                        put("status", msgDoc.getString("status") ?: MessageStatus.COMPLETE.name)
                    })
                }
                chatObj.put("messages", msgsArray)
                chatsArray.put(chatObj)
            }

            val projectsArray = JSONArray()
            for (projDoc in projectsSnap.documents) {
                projectsArray.put(JSONObject().apply {
                    put("title", projDoc.getString("title").orEmpty())
                    put("category", projDoc.getString("category") ?: ProjectCategory.CHAT.name)
                    put("summary", projDoc.getString("summary").orEmpty())
                    put("sourceChatId", projDoc.getString("sourceChatId"))
                    put("localFilePath", projDoc.getString("localFilePath"))
                })
            }

            val settingsObj = JSONObject().apply {
                put("displayName", profileSnap.getString("displayName") ?: "SKYRO User")
                put("preferredLanguage", profileSnap.getString("preferredLanguage") ?: SkyroLanguage.EN_IN.code)
                put("textModel", profileSnap.getString("textModel") ?: TextModelOption.HYDROGEN.modelId)
                put("imageModel", profileSnap.getString("imageModel") ?: ImageModelOption.NANO_BANANA.modelId)
                put("autoSpeak", profileSnap.getBoolean("autoSpeak") ?: false)
                put("agentMode", profileSnap.getBoolean("agentMode") ?: true)
                put("autoBackup", profileSnap.getBoolean("autoBackup") ?: true)
                put("trainingConsent", profileSnap.getBoolean("trainingConsent") ?: false)
            }

            val root = JSONObject().apply {
                put("format", "skyro-backup-v1")
                put("exportedAtMs", System.currentTimeMillis())
                put("databaseId", databaseId)
                put("userId", uid)
                put("settings", settingsObj)
                put("chats", chatsArray)
                put("projects", projectsArray)
            }

            val json = root.toString(2)
            val bytes = json.toByteArray(Charsets.UTF_8)
            val checksum = MediaUtils.sha256Hex(bytes)

            Result.success(
                ExportSummary(
                    json = json,
                    chatCount = chatsArray.length(),
                    messageCount = totalMessages,
                    projectCount = projectsArray.length(),
                    sizeBytes = bytes.size.toLong(),
                    checksum = checksum
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun createBackupSnapshot(
        label: String,
        backupType: BackupType,
        notes: String? = null
    ): Result<BackupRecord> {
        var path = "users/unauthenticated/backups"
        return try {
            val uid = requireUserId()
            val exportResult = buildFullExport().getOrElse { return Result.failure(it) }
            val localFile = saveLocalBackupFile(uid, exportResult.json, backupType == BackupType.AUTO)
            val ref = backupsCol(uid).document()
            path = ref.path
            val safeNotes = buildString {
                if (!notes.isNullOrBlank()) append(notes.trim()).append(" · ")
                append("Local snapshot: ${localFile.name}")
            }.take(2000)

            val payload = mutableMapOf<String, Any?>(
                "label" to label.trim().ifBlank { backupType.label }.take(120),
                "backupType" to backupType.name,
                "chatCount" to exportResult.chatCount.toLong(),
                "messageCount" to exportResult.messageCount.toLong(),
                "projectCount" to exportResult.projectCount.toLong(),
                "sizeBytes" to exportResult.sizeBytes,
                "checksum" to exportResult.checksum.take(128),
                "snapshotNotes" to safeNotes,
                "createdAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            ref.set(payload).await()

            Result.success(
                BackupRecord(
                    id = ref.id,
                    label = label,
                    backupType = backupType.name,
                    chatCount = exportResult.chatCount.toLong(),
                    messageCount = exportResult.messageCount.toLong(),
                    projectCount = exportResult.projectCount.toLong(),
                    sizeBytes = exportResult.sizeBytes,
                    checksum = exportResult.checksum,
                    snapshotNotes = safeNotes
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordExportEvent(summary: ExportSummary, label: String, type: BackupType): Result<Unit> {
        var path = "users/unauthenticated/backups"
        return try {
            val uid = requireUserId()
            val ref = backupsCol(uid).document()
            path = ref.path
            val payload = mapOf(
                "label" to label.take(120),
                "backupType" to type.name,
                "chatCount" to summary.chatCount.toLong(),
                "messageCount" to summary.messageCount.toLong(),
                "projectCount" to summary.projectCount.toLong(),
                "sizeBytes" to summary.sizeBytes,
                "checksum" to summary.checksum.take(128),
                "snapshotNotes" to "Portable JSON ${if (type == BackupType.RESTORE_JSON) "imported" else "exported"} by user.",
                "createdAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    private suspend fun saveLocalBackupFile(uid: String, json: String, isAuto: Boolean): File =
        withContext(Dispatchers.IO) {
            val dir = File(appContext.filesDir, "backups").apply { mkdirs() }
            val filename = if (isAuto) {
                "skyro_auto_backup_${uid.take(8)}.json"
            } else {
                "skyro_backup_${System.currentTimeMillis()}.json"
            }
            val file = File(dir, filename)
            file.writeText(json, Charsets.UTF_8)
            file
        }

    fun getLocalAutoBackupFile(): File? {
        val uid = auth.currentUser?.uid ?: return null
        val file = File(File(appContext.filesDir, "backups"), "skyro_auto_backup_${uid.take(8)}.json")
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    suspend fun restoreFromJson(json: String): Result<ExportSummary> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            path = "users/$uid"
            val root = JSONObject(json)
            if (root.optString("format") != "skyro-backup-v1") {
                return Result.failure(IllegalArgumentException("Unsupported backup format. Expected skyro-backup-v1."))
            }

            root.optJSONObject("settings")?.let { settings ->
                updatePreferences(
                    displayName = settings.optString("displayName").takeIf { it.isNotBlank() },
                    preferredLanguage = settings.optString("preferredLanguage").takeIf { it.isNotBlank() },
                    textModel = settings.optString("textModel").takeIf { it.isNotBlank() },
                    imageModel = settings.optString("imageModel").takeIf { it.isNotBlank() },
                    autoSpeak = settings.optBoolean("autoSpeak", false),
                    agentMode = settings.optBoolean("agentMode", true),
                    autoBackup = settings.optBoolean("autoBackup", true),
                    trainingConsent = settings.optBoolean("trainingConsent", false)
                )
            }

            var chatCount = 0
            var messageCount = 0
            val chatsArray = root.optJSONArray("chats") ?: JSONArray()
            for (i in 0 until chatsArray.length()) {
                val chatObj = chatsArray.getJSONObject(i)
                val chatId = createChat(
                    title = chatObj.optString("title", "Restored chat"),
                    preview = chatObj.optString("preview", "")
                ).getOrThrow()
                chatCount++
                if (chatObj.optBoolean("pinned", false)) {
                    togglePinChat(chatId, true)
                }
                val msgsArray = chatObj.optJSONArray("messages") ?: JSONArray()
                for (j in 0 until msgsArray.length()) {
                    val m = msgsArray.getJSONObject(j)
                    addMessage(
                        chatId = chatId,
                        role = MessageRole.fromRaw(m.optString("role")),
                        text = m.optString("text", ""),
                        toolUsed = m.optString("toolUsed").takeIf { it.isNotBlank() && it != "null" },
                        attachmentType = AttachmentType.fromRaw(m.optString("attachmentType")),
                        attachmentName = m.optString("attachmentName").takeIf { it.isNotBlank() && it != "null" },
                        localMediaPath = m.optString("localMediaPath").takeIf { it.isNotBlank() && it != "null" },
                        status = MessageStatus.fromRaw(m.optString("status"))
                    ).getOrThrow()
                    messageCount++
                }
            }

            var projectCount = 0
            val projectsArray = root.optJSONArray("projects") ?: JSONArray()
            for (i in 0 until projectsArray.length()) {
                val p = projectsArray.getJSONObject(i)
                saveProject(
                    title = p.optString("title", "Restored project"),
                    category = ProjectCategory.fromRaw(p.optString("category")),
                    summary = p.optString("summary", ""),
                    sourceChatId = p.optString("sourceChatId").takeIf { it.isNotBlank() && it != "null" },
                    localFilePath = p.optString("localFilePath").takeIf { it.isNotBlank() && it != "null" }
                ).getOrThrow()
                projectCount++
            }

            val bytes = json.toByteArray(Charsets.UTF_8)
            val summary = ExportSummary(
                json = json,
                chatCount = chatCount,
                messageCount = messageCount,
                projectCount = projectCount,
                sizeBytes = bytes.size.toLong(),
                checksum = MediaUtils.sha256Hex(bytes)
            )
            recordExportEvent(summary, "Restored Backup", BackupType.RESTORE_JSON)
            Result.success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Restore from JSON failed", e)
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserData(): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            path = "users/$uid"

            // Delete chats & messages
            val chatsSnap = chatsCol(uid).get().await()
            for (chatDoc in chatsSnap.documents) {
                deleteChat(chatDoc.id).getOrThrow()
            }

            // Delete projects
            val projSnap = projectsCol(uid).get().await()
            for (doc in projSnap.documents) {
                doc.reference.delete().await()
            }

            // Delete backups
            val backupSnap = backupsCol(uid).get().await()
            for (doc in backupSnap.documents) {
                doc.reference.delete().await()
            }

            // Delete local app-private media & backups
            withContext(Dispatchers.IO) {
                File(appContext.filesDir, "backups").deleteRecursively()
                File(appContext.filesDir, "media").deleteRecursively()
            }

            // Delete user profile document
            userDoc(uid).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
