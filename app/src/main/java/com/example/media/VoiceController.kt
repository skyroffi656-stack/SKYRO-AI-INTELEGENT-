package com.example.media

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

class VoiceController(private val context: Context) {

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var ttsInitializing = false
    private var released = false
    private var pendingUtterance: Triple<String, String, String?>? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _voiceError = MutableStateFlow<String?>(null)
    val voiceError: StateFlow<String?> = _voiceError.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private fun ensureTtsInitialized() {
        if (released || ttsReady || ttsInitializing) return
        ttsInitializing = true
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsInitializing = false
            if (released) {
                pendingUtterance = null
                runCatching { tts?.shutdown() }
                tts = null
                return@TextToSpeech
            }
            ttsReady = (status == TextToSpeech.SUCCESS)
            if (ttsReady) {
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                        _speakingMessageId.value = null
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                        _speakingMessageId.value = null
                    }
                })
                pendingUtterance?.let { (text, lang, msgId) ->
                    pendingUtterance = null
                    speakInternal(text, lang, msgId)
                }
            } else {
                pendingUtterance = null
            }
        }
    }

    fun startListening(
        languageCode: String,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit
    ) {
        _voiceError.value = null
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            _voiceError.value = "Speech recognition service is not available on this device."
            return
        }
        stopListening()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
            speechRecognizer = it
        }
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _isListening.value = true
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _isListening.value = false
            }

            override fun onError(error: Int) {
                _isListening.value = false
                runCatching { speechRecognizer?.destroy() }
                speechRecognizer = null
                _voiceError.value = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Try again."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Network error during voice recognition."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "Microphone permission is required for voice input."
                    else -> "Voice input stopped (code $error)."
                }
            }

            override fun onResults(results: Bundle?) {
                _isListening.value = false
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (!text.isNullOrEmpty()) {
                    onFinalResult(text)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (!text.isNullOrEmpty()) {
                    onPartialResult(text)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching {
            recognizer.startListening(intent)
        }.onFailure { err ->
            stopListening()
            _voiceError.value = err.localizedMessage ?: "Could not start voice recognition."
        }
    }

    fun stopListening() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
        _isListening.value = false
    }

    fun speak(text: String, languageCode: String, messageId: String? = null) {
        if (text.isBlank()) return
        if (!ttsReady) {
            pendingUtterance = Triple(text, languageCode, messageId)
            ensureTtsInitialized()
            return
        }
        speakInternal(text, languageCode, messageId)
    }

    private fun speakInternal(text: String, languageCode: String, messageId: String? = null) {
        if (!ttsReady || text.isBlank()) return
        val locale = Locale.forLanguageTag(languageCode)
        val avail = tts?.setLanguage(locale)
        if (avail == TextToSpeech.LANG_MISSING_DATA || avail == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts?.setLanguage(Locale.forLanguageTag("en-IN"))
        }
        val cleanText = text
            .replace(Regex("```[\\s\\S]*?```"), " code block omitted. ")
            .replace(Regex("[#*_`>]"), "")
            .take(3500)
        _speakingMessageId.value = messageId
        _isSpeaking.value = true
        runCatching {
            tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }.onFailure {
            _isSpeaking.value = false
            _speakingMessageId.value = null
            _voiceError.value = "Could not play spoken reply."
        }
    }

    fun stopSpeaking() {
        pendingUtterance = null
        runCatching { tts?.stop() }
        _isSpeaking.value = false
        _speakingMessageId.value = null
    }

    fun clearError() {
        _voiceError.value = null
    }

    fun release() {
        released = true
        stopListening()
        stopSpeaking()
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }
}
