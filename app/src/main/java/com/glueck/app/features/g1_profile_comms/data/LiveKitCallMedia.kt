package com.glueck.app.features.g1_profile_comms.data

import android.content.Context
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallSessionSummary
import com.glueck.app.core.contracts.CallStatus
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val lock = Mutex()
    private var joinedCallId: String? = null
    private var room: Room? = null
    private val jobs = mutableListOf<Job>()

    private val _video = MutableStateFlow(CallVideo())
    override val video: StateFlow<CallVideo> = _video

    override fun join(call: CallSessionSummary, micOn: Boolean, cameraOn: Boolean) {
        scope.launch { joinNow(call, micOn, cameraOn) }
    }

    private suspend fun joinNow(call: CallSessionSummary, micOn: Boolean, cameraOn: Boolean) {
        lock.withLock {
            if (joinedCallId == call.callId) return
            leaveLocked()
            joinedCallId = call.callId
            val newRoom = LiveKit.create(context)
            room = newRoom
            _video.value = CallVideo(room = newRoom)
            try {
                val token = remote.token(call.callId)
                watch(newRoom, call.callId)
                newRoom.connect(token.url, token.token)
                val video = call.mediaType == CallMediaType.VIDEO
                newRoom.localParticipant.setMicrophoneEnabled(micOn)
                if (video) newRoom.localParticipant.setCameraEnabled(cameraOn)
                publishLocal(newRoom)
                report(call.callId, MediaReport.CONNECTED)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // No token (revoked, ended) or no network: say so, then drop the room.
                val id = call.callId
                leaveLocked()
                report(id, MediaReport.FAILED)
            }
        }
    }

    override suspend fun leave() = lock.withLock { leaveLocked() }

    override fun setMic(on: Boolean) = launchOnRoom { it.localParticipant.setMicrophoneEnabled(on) }

    override fun setCamera(on: Boolean) = launchOnRoom {
        if (it.localParticipant.getTrackPublication(Track.Source.CAMERA) != null || on) {
            it.localParticipant.setCameraEnabled(on)
            publishLocal(it)
        }
    }

    override fun setSpeaker(on: Boolean) {
        val handler = room?.audioHandler as? AudioSwitchHandler ?: return
        val wanted = handler.availableAudioDevices.firstOrNull {
            if (on) it is com.twilio.audioswitch.AudioDevice.Speakerphone else it !is com.twilio.audioswitch.AudioDevice.Speakerphone
        }
        if (wanted != null) handler.selectDevice(wanted)
    }

    override fun switchCamera() {
        val track = room?.localParticipant?.getTrackPublication(Track.Source.CAMERA)?.track as? LocalVideoTrack
        track?.switchCamera()
    }

    private fun launchOnRoom(block: suspend (Room) -> Unit) {
        val current = room ?: return
        scope.launch { runCatching { block(current) } }
    }

    private fun publishLocal(room: Room) {
        val local = room.localParticipant.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
        _video.value = _video.value.copy(local = local)
    }

    /** Room events, plus the call document: ENDED (hang-up, revoked, timeout) closes the room here. */
    private fun watch(room: Room, callId: String) {
        jobs += scope.launch {
            room.events.events.collect { event ->
                when (event) {
                    is RoomEvent.TrackSubscribed ->
                        if (event.track is VideoTrack) _video.value = _video.value.copy(remote = event.track as VideoTrack)
                    is RoomEvent.TrackUnsubscribed ->
                        if (event.track is VideoTrack) _video.value = _video.value.copy(remote = null)
                    is RoomEvent.Reconnecting -> report(callId, MediaReport.RECONNECTING)
                    is RoomEvent.Reconnected -> report(callId, MediaReport.CONNECTED)
                    is RoomEvent.FailedToConnect -> report(callId, MediaReport.FAILED)
                    is RoomEvent.Disconnected -> if (joinedCallId == callId && event.error != null) {
                        report(callId, MediaReport.FAILED)
                    }
                    else -> Unit
                }
            }
        }
        jobs += scope.launch {
            remote.observe(callId)
                .catch { /* the call is gone for us; fall through and leave */ }
                .first { it.status == CallStatus.ENDED }
            if (joinedCallId == callId) leave()
        }
    }

    private suspend fun report(callId: String, state: MediaReport) {
        try {
            remote.reportMedia(callId, state)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The server keeps the last state; the next event reports again.
        }
    }

    private suspend fun leaveLocked() {
        val old = room
        val ownJob = kotlin.coroutines.coroutineContext[Job]
        jobs.filter { it !== ownJob }.forEach { it.cancel() }
        jobs.clear()
        room = null
        joinedCallId = null
        _video.value = CallVideo()
        if (old != null) withContext(NonCancellable) {
            runCatching { old.disconnect() }
            runCatching { old.release() }
        }
    }
}
