package com.glueck.app.features.g5_experience_location.ui.common

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.appcompat.app.AppCompatDelegate
import java.util.Locale

/**
 * Reusable TTS wrapper with Android [AudioFocusRequest] (API 26+) and legacy fallback (API 24–25)
 * shared by S14 (C14) and S15 (C15).
 *
 * Automatically stops playback and abandons audio focus whenever focus is lost (e.g., incoming
 * C11 or system phone call), the user leaves the screen, or the active profile changes.
 */
class G5TtsSpeaker(
    context: Context,
    private val onUtteranceFinished: (utteranceId: String?) -> Unit = {},
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    var isAvailable: Boolean = false
        private set

    private val focusLock = Any()

    @Volatile
    private var activeFocusRequest: AudioFocusRequest? = null

    @Volatile
    private var engine: TextToSpeech? = null

    @Volatile
    private var currentUtteranceId: String? = null

    @Volatile
    private var initPendingSuccess: Boolean = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private fun notifyFinished(utteranceId: String?) {
        mainHandler.post { onUtteranceFinished(utteranceId) }
    }

    private fun configureEngineLocale(tts: TextToSpeech) {
        val targetLocale = preferredLocale()
        val res = tts.setLanguage(targetLocale)
        val supported = res != TextToSpeech.LANG_MISSING_DATA &&
            res != TextToSpeech.LANG_NOT_SUPPORTED
        if (!supported) {
            val fallbackRes = tts.setLanguage(Locale.getDefault())
            isAvailable = fallbackRes != TextToSpeech.LANG_MISSING_DATA &&
                fallbackRes != TextToSpeech.LANG_NOT_SUPPORTED
        } else {
            isAvailable = true
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                val stoppedId = currentUtteranceId
                stop()
                notifyFinished(stoppedId)
            }
        }
    }

    init {
        val tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val active = engine
                if (active != null) {
                    configureEngineLocale(active)
                } else {
                    initPendingSuccess = true
                }
            } else {
                isAvailable = false
            }
        }
        engine = tts
        if (initPendingSuccess) {
            initPendingSuccess = false
            configureEngineLocale(tts)
        }
        tts.setOnUtteranceProgressListener(
                object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == currentUtteranceId) {
                            currentUtteranceId = null
                            abandonFocus()
                        }
                        notifyFinished(utteranceId)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (utteranceId == currentUtteranceId) {
                            currentUtteranceId = null
                            abandonFocus()
                        }
                        notifyFinished(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        if (utteranceId == currentUtteranceId) {
                            currentUtteranceId = null
                            abandonFocus()
                        }
                        notifyFinished(utteranceId)
                    }
                },
            )
    }

    /** Returns true if speech playback started successfully. */
    fun speak(text: String, utteranceId: String, languageTag: String? = null): Boolean {
        val tts = engine ?: return false
        if (!isAvailable || text.isBlank()) return false
        if (!requestFocus()) return false

        if (!languageTag.isNullOrBlank()) {
            val locale = Locale.forLanguageTag(languageTag)
            val res = tts.setLanguage(locale)
            if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                tts.setLanguage(preferredLocale())
            }
        }
        currentUtteranceId = utteranceId
        val queued = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (queued != TextToSpeech.SUCCESS) {
            currentUtteranceId = null
            abandonFocus()
            return false
        }
        return true
    }

    fun stop() {
        currentUtteranceId = null
        engine?.stop()
        abandonFocus()
    }

    fun shutdown() {
        stop()
        engine?.shutdown()
        engine = null
        isAvailable = false
    }

    private fun preferredLocale(): Locale {
        val appLocale = AppCompatDelegate.getApplicationLocales().get(0) ?: Locale.getDefault()
        return if (appLocale.language.equals("en", ignoreCase = true)) {
            Locale.forLanguageTag("en-US")
        } else {
            Locale.forLanguageTag("vi-VN")
        }
    }

    private fun requestFocus(): Boolean = synchronized(focusLock) {
        val manager = audioManager ?: return true
        abandonFocusLocked(manager)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            activeFocusRequest = req
            manager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            manager.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    private fun abandonFocus() {
        val manager = audioManager ?: return
        synchronized(focusLock) {
            abandonFocusLocked(manager)
        }
    }

    private fun abandonFocusLocked(manager: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activeFocusRequest?.let { manager.abandonAudioFocusRequest(it) }
            activeFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            manager.abandonAudioFocus(focusChangeListener)
        }
    }
}
