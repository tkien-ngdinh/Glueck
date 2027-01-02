package com.glueck.app.features.g3_tracking_chat.data

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class VoiceRecordingState(
    val isRecording: Boolean = false,
    val filePath: String? = null,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val playingId: String? = null,
)

/**
 * Manages C25 voice note recording (<=60s, AAC/M4A) and playback with Android AudioFocus.
 * Always stops recording/playback immediately via [stopAll] when a C11 call starts or screen exits,
 * and removes all temporary audio/media files via [clearTempFiles] on discard, completion, and logout.
 */
@Singleton
internal class ChatAudioController @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var recordStartedAtMs: Long = 0L
    private var currentPlaybackTemp: File? = null
    private val trackedTempFiles = Collections.synchronizedSet(mutableSetOf<String>())

    private val _state = MutableStateFlow(VoiceRecordingState())
    val state = _state.asStateFlow()

    @Synchronized
    fun startRecording(): Result<File> = runCatching {
        stopAll()
        val outFile = File(context.cacheDir, "chat_voice_${System.currentTimeMillis()}.m4a")
        trackedTempFiles.add(outFile.absolutePath)
        val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioSamplingRate(44100)
        r.setAudioEncodingBitRate(64000)
        r.setMaxDuration(CHAT_MAX_VOICE_DURATION_MS.toInt())
        r.setOutputFile(outFile.absolutePath)
        r.setOnInfoListener { _, what, _ ->
            if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) {
                stopRecording()
            }
        }
        r.prepare()
        r.start()
        recorder = r
        recordStartedAtMs = System.currentTimeMillis()
        _state.value = VoiceRecordingState(isRecording = true, filePath = outFile.absolutePath)
        outFile
    }.onFailure {
        stopAll()
    }

    @Synchronized
    fun stopRecording(): VoiceRecordingState {
        val activeRecorder = recorder ?: return _state.value
        val currentPath = _state.value.filePath
        val duration = (System.currentTimeMillis() - recordStartedAtMs).coerceIn(0L, CHAT_MAX_VOICE_DURATION_MS)
        runCatching { activeRecorder.stop() }
        runCatching { activeRecorder.release() }
        recorder = null
        val next = VoiceRecordingState(isRecording = false, filePath = currentPath, durationMs = duration)
        _state.value = next
        return next
    }

    @Synchronized
    fun discardRecording() {
        val path = _state.value.filePath
        stopAll()
        if (path != null) {
            runCatching { File(path).delete() }
            trackedTempFiles.remove(path)
        }
        _state.value = VoiceRecordingState()
    }

    fun playBytes(id: String, bytes: ByteArray): Result<Unit> = runCatching {
        stopPlayback()
        val temp = File(context.cacheDir, "chat_play_${id.hashCode()}_${System.currentTimeMillis()}.m4a")
        temp.writeBytes(bytes)
        trackedTempFiles.add(temp.absolutePath)
        currentPlaybackTemp = temp
        playFile(id, temp).getOrThrow()
    }.onFailure {
        stopPlayback()
    }

    @Synchronized
    fun playFile(id: String, file: File): Result<Unit> = runCatching {
        if (currentPlaybackTemp != file) stopPlayback()
        requestAudioFocus()
        val p = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build(),
            )
            setDataSource(file.absolutePath)
            setOnCompletionListener { stopPlayback() }
            prepare()
            start()
        }
        player = p
        _state.value = _state.value.copy(isPlaying = true, playingId = id)
    }.onFailure {
        stopPlayback()
    }

    @Synchronized
    fun stopPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        currentPlaybackTemp?.let { temp ->
            runCatching { temp.delete() }
            trackedTempFiles.remove(temp.absolutePath)
        }
        currentPlaybackTemp = null
        abandonAudioFocus()
        _state.value = _state.value.copy(isPlaying = false, playingId = null)
    }

    @Synchronized
    fun stopAll() {
        recorder?.let { active ->
            runCatching { active.stop() }
            runCatching { active.release() }
            recorder = null
        }
        stopPlayback()
        _state.value = _state.value.copy(isRecording = false)
    }

    @Synchronized
    fun clearTempFiles() {
        stopAll()
        val snapshot = synchronized(trackedTempFiles) { trackedTempFiles.toList().also { trackedTempFiles.clear() } }
        snapshot.forEach { path -> runCatching { File(path).delete() } }
        runCatching {
            context.cacheDir.listFiles { f ->
                f.name.startsWith("chat_voice_") || f.name.startsWith("chat_play_") || f.name.startsWith("chat_stage_") || f.name.startsWith("chat_video_")
            }?.forEach { it.delete() }
        }
        _state.value = VoiceRecordingState()
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setOnAudioFocusChangeListener { change ->
                    if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        stopPlayback()
                    }
                }
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            focusRequest = null
        }
    }
}
