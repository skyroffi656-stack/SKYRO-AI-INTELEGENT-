package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.NetworkMonitor
import com.example.data.AttachmentType
import com.example.data.MessageRole
import com.example.data.SkyroAiService
import com.example.data.SkyroLanguage
import com.example.data.TextModelOption
import com.example.data.formatAiErrorMessage
import com.example.media.MediaUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app identity and firebase config resources are present`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("SKYRO", context.getString(R.string.app_name))
        assertTrue(context.getString(R.string.firestore_database_id).isNotBlank())
        assertTrue(context.getString(R.string.recaptcha_site_key).isNotBlank())
    }

    @Test
    fun `smart model selector routes simple queries fast and keeps complex prompts on selected model`() {
        val service = SkyroAiService()
        assertEquals(
            TextModelOption.FLASH_LITE.modelId,
            service.selectChatModel(TextModelOption.HYDROGEN.modelId, "Hi SKYRO")
        )
        assertEquals(
            TextModelOption.FLASH_LITE.modelId,
            service.selectChatModel(TextModelOption.HYDROGEN.modelId, "kaise ho")
        )
        assertEquals(
            TextModelOption.HYDROGEN.modelId,
            service.selectChatModel(TextModelOption.HYDROGEN.modelId, "Explain Kotlin Coroutines in detail")
        )
        assertEquals(
            TextModelOption.HYDROGEN.modelId,
            service.selectChatModel(TextModelOption.HYDROGEN.modelId, "25 * 48")
        )
        assertEquals(
            TextModelOption.FLASH_LITE.modelId,
            service.selectChatModel(TextModelOption.FLASH_LITE.modelId, "Write a full SQL architecture")
        )
    }

    @Test
    fun `formatAiErrorMessage surfaces root cause clearly`() {
        val root = IOException("Connection reset")
        val wrapped = RuntimeException("Something unexpected happened.", root)
        val formatted = formatAiErrorMessage(wrapped)
        assertTrue(formatted.contains("Something unexpected happened."))
        assertTrue(formatted.contains("Connection reset"))
    }

    @Test
    fun `media utility formatting and hash helpers are accurate`() {
        assertEquals("512 B", MediaUtils.formatBytes(512L))
        assertEquals("2.0 KB", MediaUtils.formatBytes(2048L))
        assertEquals("1.50 MB", MediaUtils.formatBytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("1:05", MediaUtils.formatDuration(65_000L))
        assertEquals("0:00", MediaUtils.formatDuration(-5_000L))
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            MediaUtils.sha256Hex("hello".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun `media utilities handle missing files gracefully`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val missing = File(context.cacheDir, "does_not_exist.png")
        assertFalse(MediaUtils.shareFile(context, missing, "image/png", "Share"))
        val bitmap = kotlinx.coroutines.runBlocking { MediaUtils.loadScaledBitmap(missing.absolutePath) }
        assertNull(bitmap)
    }

    @Test
    fun `enum parsers safely fall back on unknown values`() {
        assertEquals(MessageRole.ASSISTANT, MessageRole.fromRaw("UNKNOWN"))
        assertEquals(AttachmentType.NONE, AttachmentType.fromRaw(null))
        assertEquals(TextModelOption.HYDROGEN, TextModelOption.fromId("unknown-model"))
        assertEquals(SkyroLanguage.EN_IN, SkyroLanguage.fromCode("xx-XX"))
    }

    @Test
    fun `network monitor does not throw on android context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Just verify no SecurityException/crash on ConnectivityManager lookup.
        NetworkMonitor.isOnline(context)
    }
}
