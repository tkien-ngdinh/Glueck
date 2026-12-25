package com.glueck.app.features.g1_profile_comms.data

import android.content.Context
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
import com.twilio.audioswitch.AudioDevice
import dagger.hilt.android.qualifiers.ApplicationContext
import io.livekit.android.LiveKit
import io.livekit.android.audio.AudioSwitchHandler
import io.livekit.android.events.RoomEvent
import io.livekit.android.room.Room
import io.livekit.android.room.track.LocalVideoTrack
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * LiveKit media for one call at a time (C11, #82).
 *
 * The token comes from the server per call and is requested again on every join, so a revoked
 * account cannot get a fresh one. The room is closed from the server on revocation; this class
 * also leaves as soon as the call document says ENDED.
 */
@Singleton
class LiveKitCallMedia @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val remote: CallRemote,
) : CallMedia {

    // Every field below is only touched on the main thread. There is no lock around network calls,
    // so hang-up and sign-out never wait for a connection that is still hanging.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var joinedCallId: String? = null
    private var room: Room? = null
    private val jobs = mutableListOf<Job>()
    private var micOn = true
    private var cameraOn = true
    private var speakerOn = true
    private var reconnecting = false

    private val _video = MutableStateFlow(CallVideo())
    override val video: StateFlow<CallVideo> = _video

    override fun join(call: CallSessionSummary, micOn: Boolean, cameraOn: Boolean, speakerOn: Boolean) {
        scope.launch {
            if (joinedCallId == call.callId) return@launch
            val previous = detach()
            joinedCallId = call.callId
            this@LiveKitCallMedia.micOn = micOn
            this@LiveKitCallMedia.cameraOn = cameraOn
            this@LiveKitCallMedia.speakerOn = speakerOn
            val newRoom = LiveKit.create(context)
            room = newRoom
            _video.value = CallVideo(room = newRoom)
            watch(newRoom, call.callId)
            jobs += scope.launch { connect(newRoom, call) }
            close(previous)
        }
    }

    private suspend fun connect(target: Room, call: CallSessionSummary) {
        try {
            val token = remote.token(call.callId)
            preferSpeaker(target, speakerOn)
            target.connect(token.url, token.token)
            target.localParticipant.setMicrophoneEnabled(micOn)
            if (call.mediaType == CallMediaType.VIDEO) target.localParticipant.setCameraEnabled(cameraOn)
            publishLocal(target)
            reportConnected(call.callId)
            // Each beat makes the server re-check C02, and keeps a sleeping Render server awake.
            mediaHeartbeat(token.expiresInMillis) {
                report(call.callId, if (reconnecting) MediaReport.RECONNECTING else MediaReport.CONNECTED)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // No token (revoked, ended) or no network.
            fail(call.callId)
        }
    }

    override suspend fun leave() = withContext(Dispatchers.Main.immediate) { close(detach()) }

    override fun setMic(on: Boolean) {
        micOn = on
        launchOnRoom { it.localParticipant.setMicrophoneEnabled(on) }
    }

    override fun setCamera(on: Boolean) {
        cameraOn = on
        launchOnRoom {
            it.localParticipant.setCameraEnabled(on)
            publishLocal(it)
        }
    }

    override fun setSpeaker(on: Boolean) {
        speakerOn = on
        val target = room ?: return
        preferSpeaker(target, on)
        val handler = target.audioHandler as? AudioSwitchHandler ?: return
        val wanted = handler.availableAudioDevices.firstOrNull {
            if (on) it is AudioDevice.Speakerphone else it !is AudioDevice.Speakerphone
        }
        if (wanted != null) handler.selectDevice(wanted)
    }

    /** Also decides the route when the audio switch starts later, which a device list cannot yet. */
    private fun preferSpeaker(target: Room, on: Boolean) {
        val handler = target.audioHandler as? AudioSwitchHandler ?: return
        val headsets = listOf(AudioDevice.BluetoothHeadset::class.java, AudioDevice.WiredHeadset::class.java)
        val builtIn = listOf(AudioDevice.Speakerphone::class.java, AudioDevice.Earpiece::class.java)
        handler.preferredDeviceList = headsets + if (on) builtIn else builtIn.reversed()
    }

    override fun switchCamera() {
        val track = room?.localParticipant?.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
        track?.switchCamera()
    }

    private fun launchOnRoom(block: suspend (Room) -> Unit) {
        val current = room ?: return
        // Not connected yet: connect() applies the latest switches itself.
        scope.launch { runCatching { block(current) } }
    }

    private fun publishLocal(target: Room) {
        if (target !== room) return
        val local = target.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
        _video.value = _video.value.copy(local = local)
    }

    /** Room events, plus the call document: ENDED (hang-up, revoked, timeout) closes the room here. */
    private fun watch(target: Room, callId: String) {
        jobs += scope.launch {
            target.events.events.collect { event ->
                when (event) {
                    is RoomEvent.TrackSubscribed ->
                        if (event.track is VideoTrack) _video.value = _video.value.copy(remote = event.track as VideoTrack)
                    is RoomEvent.TrackUnsubscribed ->
                        if (event.track is VideoTrack) _video.value = _video.value.copy(remote = null)
                    is RoomEvent.Reconnecting -> {
                        reconnecting = true
                        scope.launch { report(callId, MediaReport.RECONNECTING) }
                    }
                    is RoomEvent.Reconnected -> {
                        reconnecting = false
                        jobs += scope.launch { reportConnected(callId) }
                    }
                    // Our own disconnect cancels this collector first, so these are real losses.
                    is RoomEvent.FailedToConnect, is RoomEvent.Disconnected -> fail(callId)
                    else -> Unit
                }
            }
        }
        jobs += scope.launch {
            remote.observe(callId)
                .catch { /* the call is gone for us; nothing to leave on */ }
                .collect { if (it.status == CallStatus.ENDED && joinedCallId == callId) scope.launch { leave() } }
        }
    }

    /** Drops the room first, then tells the server: with no network the report cannot succeed. */
    private fun fail(callId: String) {
        if (joinedCallId != callId) return
        val old = detach()
        scope.launch {
            close(old)
            report(callId, MediaReport.FAILED)
        }
    }

    /** IN_CALL depends on this report, and no later room event would repeat a lost one. */
    private suspend fun reportConnected(callId: String) {
        var wait = 1_000L
        repeat(REPORT_ATTEMPTS) {
            if (joinedCallId != callId || report(callId, MediaReport.CONNECTED)) return
            delay(wait)
            wait *= 2
        }
    }

    private suspend fun report(callId: String, state: MediaReport): Boolean = try {
        remote.reportMedia(callId, state)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /** Forgets the current room at once; the caller closes it. */
    private fun detach(): Room? {
        val old = room
        room = null
        joinedCallId = null
        reconnecting = false
        _video.value = CallVideo()
        val running = jobs.toList()
        jobs.clear()
        running.forEach { it.cancel() }
        return old
    }

    private suspend fun close(old: Room?) {
        if (old == null) return
        withContext(NonCancellable) {
            runCatching { old.disconnect() }
            runCatching { old.release() }
        }
    }

    private companion object {
        const val REPORT_ATTEMPTS = 5
    }
}

internal const val HEARTBEAT_MILLIS = 20_000L
private const val EXPIRY_MARGIN_MILLIS = 1_000L

/**
 * Calls [beat] every [HEARTBEAT_MILLIS] until cancelled, and once right after the C02 policy of
 * the call runs out ([expiresInMillis] from now, null when it has no end).
 */
internal suspend fun mediaHeartbeat(expiresInMillis: Long?, beat: suspend () -> Unit) {
    var untilExpiry = expiresInMillis?.let { it.coerceAtLeast(0) + EXPIRY_MARGIN_MILLIS }
    while (true) {
        val wait = minOf(HEARTBEAT_MILLIS, untilExpiry ?: HEARTBEAT_MILLIS)
        delay(wait)
        beat()
        untilExpiry = untilExpiry?.minus(wait)?.takeIf { it > 0 }
    }
}
