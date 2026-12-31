package com.glueck.app.features.g5_experience_location.ui.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class VoiceErrorReason {
    ENGINE_UNAVAILABLE,
    PERMISSION_DENIED,
    NO_MATCH,
    NETWORK_OR_AUDIO,
    BUSY,
}

sealed interface VoiceListenState {
    data object Idle : VoiceListenState
    data class Listening(val partialText: String = "") : VoiceListenState
    data class Error(val reason: VoiceErrorReason) : VoiceListenState
}

/**
 * State-machine wrapper around Android [SpeechRecognizer] for S14 (C14).
 *
 * Delivers recognized text strictly into [onTranscriptUpdate] so the user reviews and edits the
 * transcript before sending; never auto-sends or runs continuously in the background.
 */
class AssistantVoiceController(
    context: Context,
    private val onTranscriptUpdate: (String) -> Unit,
) {
    private val appContext = context.applicationContext
    private var recognizer: SpeechRecognizer? = null

    private val _state = MutableStateFlow<VoiceListenState>(VoiceListenState.Idle)
    val state: StateFlow<VoiceListenState> = _state.asStateFlow()

    val isRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    fun startListening(languageTag: String = "vi-VN") {
        val granted = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            _state.value = VoiceListenState.Error(VoiceErrorReason.PERMISSION_DENIED)
            return
        }
        if (!isRecognitionAvailable) {
            _state.value = VoiceListenState.Error(VoiceErrorReason.ENGINE_UNAVAILABLE)
            return
        }

        val sr = ensureRecognizer() ?: run {
            _state.value = VoiceListenState.Error(VoiceErrorReason.ENGINE_UNAVAILABLE)
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        _state.value = VoiceListenState.Listening()
        runCatching { sr.startListening(intent) }
            .onFailure { _state.value = VoiceListenState.Error(VoiceErrorReason.BUSY) }
    }

    fun stopListening() {
        runCatching { recognizer?.stopListening() }
        if (_state.value is VoiceListenState.Listening) {
            _state.value = VoiceListenState.Idle
        }
    }

    fun clearError() {
        if (_state.value is VoiceListenState.Error) {
            _state.value = VoiceListenState.Idle
        }
    }

    fun reportPermissionDenied() {
        _state.value = VoiceListenState.Error(VoiceErrorReason.PERMISSION_DENIED)
    }

    fun destroy() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        _state.value = VoiceListenState.Idle
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { return it }
        return runCatching {
            SpeechRecognizer.createSpeechRecognizer(appContext).also { sr ->
                sr.setRecognitionListener(listener)
                recognizer = sr
            }
        }.getOrNull()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.value = VoiceListenState.Listening()
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            val current = _state.value as? VoiceListenState.Listening
            if (current != null && current.partialText.isBlank()) {
                _state.value = VoiceListenState.Idle
            }
        }

        override fun onError(error: Int) {
            if (_state.value !is VoiceListenState.Listening) return
            val reason = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> VoiceErrorReason.PERMISSION_DENIED
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> VoiceErrorReason.NO_MATCH
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> VoiceErrorReason.BUSY
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_AUDIO,
                -> VoiceErrorReason.NETWORK_OR_AUDIO
                else -> VoiceErrorReason.ENGINE_UNAVAILABLE
            }
            _state.value = VoiceListenState.Error(reason)
        }

        override fun onResults(results: Bundle?) {
            val best = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (best.isNotEmpty()) {
                onTranscriptUpdate(best)
            }
            _state.value = VoiceListenState.Idle
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                _state.value = VoiceListenState.Listening(partialText = partial)
                onTranscriptUpdate(partial)
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
