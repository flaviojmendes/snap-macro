package com.snapmacro.util

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class VoiceRecognizerState(
    val isAvailable: Boolean = true,
    val isListening: Boolean = false,
    val confirmedText: String = "",
    val partialText: String = "",
    val activeLocaleTag: String = "pt-BR",
    val errorMessage: String? = null,
) {
    val combinedTranscript: String
        get() = listOf(confirmedText.trim(), partialText.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
}

class VoiceRecognizerController(
    context: Context,
    initialLocaleTag: String = resolveDefaultLocaleTag(),
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var hasRetriedEnglishFallback = false
    private var sessionBaseText = ""

    private val _state = MutableStateFlow(
        VoiceRecognizerState(
            isAvailable = SpeechRecognizer.isRecognitionAvailable(appContext),
            activeLocaleTag = initialLocaleTag,
        )
    )
    val state: StateFlow<VoiceRecognizerState> = _state.asStateFlow()

    fun setLocaleTag(localeTag: String) {
        val cleaned = localeTag.trim().ifBlank { resolveDefaultLocaleTag() }
        hasRetriedEnglishFallback = false
        _state.update { it.copy(activeLocaleTag = cleaned) }
    }

    fun startListening(localeTag: String = _state.value.activeLocaleTag) {
        runOnMain {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                _state.update {
                    it.copy(
                        isAvailable = false,
                        isListening = false,
                        errorMessage = "Speech recognition service is not available on this device.",
                    )
                }
                return@runOnMain
            }

            ensureRecognizer()
            hasRetriedEnglishFallback = false
            sessionBaseText = _state.value.combinedTranscript
            _state.update {
                it.copy(
                    isAvailable = true,
                    isListening = true,
                    activeLocaleTag = localeTag,
                    confirmedText = sessionBaseText,
                    partialText = "",
                    errorMessage = null,
                )
            }
            launchRecognizerIntent(localeTag)
        }
    }

    fun stopListening(): String {
        val snapshot = _state.value.combinedTranscript
        runOnMain {
            val committed = _state.value.combinedTranscript
            _state.update {
                it.copy(
                    isListening = false,
                    confirmedText = committed,
                    partialText = "",
                )
            }
            runCatching { recognizer?.stopListening() }
        }
        return snapshot
    }

    fun toggleListening() {
        if (_state.value.isListening) {
            stopListening()
        } else {
            startListening()
        }
    }

    fun updateTranscriptManually(text: String) {
        sessionBaseText = text
        _state.update {
            it.copy(
                confirmedText = text,
                partialText = "",
                errorMessage = null,
            )
        }
    }

    fun clearTranscript() {
        sessionBaseText = ""
        _state.update {
            it.copy(
                confirmedText = "",
                partialText = "",
                errorMessage = null,
            )
        }
    }

    fun destroy() {
        runOnMain {
            runCatching { recognizer?.destroy() }
            recognizer = null
            _state.update { it.copy(isListening = false) }
        }
    }

    private fun ensureRecognizer() {
        if (recognizer != null) return
        recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
            setRecognitionListener(createListener())
        }
    }

    private fun launchRecognizerIntent(localeTag: String) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching {
            recognizer?.startListening(intent)
        }.onFailure { ex ->
            _state.update {
                it.copy(
                    isListening = false,
                    errorMessage = ex.message ?: "Unable to start speech recognition.",
                )
            }
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.update { it.copy(isListening = true, errorMessage = null) }
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) = Unit

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _state.update { it.copy(isListening = false) }
        }

        override fun onError(error: Int) {
            if ((error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) &&
                !hasRetriedEnglishFallback &&
                !_state.value.activeLocaleTag.equals(FALLBACK_LOCALE, ignoreCase = true)
            ) {
                hasRetriedEnglishFallback = true
                _state.update { it.copy(activeLocaleTag = FALLBACK_LOCALE, errorMessage = null) }
                launchRecognizerIntent(FALLBACK_LOCALE)
                return
            }

            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network error"
                SpeechRecognizer.ERROR_NO_MATCH -> null
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> null
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer busy; try again"
                else -> "Speech recognition error ($error)"
            }
            _state.update { current ->
                val committed = current.combinedTranscript
                sessionBaseText = committed
                current.copy(
                    isListening = false,
                    confirmedText = committed,
                    partialText = "",
                    errorMessage = message,
                )
            }
        }

        override fun onResults(results: Bundle?) {
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val best = matches?.firstOrNull()?.trim().orEmpty()
            _state.update { current ->
                val merged = if (best.isNotEmpty()) {
                    listOf(sessionBaseText.trim(), best)
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                } else {
                    current.combinedTranscript
                }
                sessionBaseText = merged
                current.copy(
                    isListening = false,
                    confirmedText = merged,
                    partialText = "",
                    errorMessage = null,
                )
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull()?.trim().orEmpty()
            if (partial.isNotEmpty()) {
                _state.update { it.copy(partialText = partial) }
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        const val FALLBACK_LOCALE = "en-US"
        const val PT_BR_LOCALE = "pt-BR"

        fun resolveDefaultLocaleTag(): String {
            val deviceLocale = Locale.getDefault()
            return when {
                deviceLocale.language.equals("pt", ignoreCase = true) -> PT_BR_LOCALE
                deviceLocale.toLanguageTag().isNotBlank() -> deviceLocale.toLanguageTag()
                else -> PT_BR_LOCALE
            }
        }
    }
}
