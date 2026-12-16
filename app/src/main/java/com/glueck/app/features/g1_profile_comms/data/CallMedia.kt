package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.CallSessionSummary
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What S11 draws for a video call. [room] initializes the renderers; tracks are null until published. */
data class CallVideo(
    val room: Room? = null,
    val local: VideoTrack? = null,
    val remote: VideoTrack? = null,
)

/**
 * The media half of a call: LiveKit audio and video for the call the server has accepted. It lives
 * beyond S11 so that leaving the screen does not hang up, and it leaves by itself when the call ends.
 */
interface CallMedia {
    val video: StateFlow<CallVideo>

    /**
     * Starts connecting to the call's room (on its own scope, so it outlives the caller) once per [CallSessionSummary.callId]; a repeat is ignored. Call it
     * when the status is CONNECTING, IN_CALL or RECONNECTING. Reports the media state to the server.
     */
    fun join(call: CallSessionSummary, micOn: Boolean, cameraOn: Boolean, speakerOn: Boolean)

    suspend fun leave()
    fun setMic(on: Boolean)
    fun setCamera(on: Boolean)
    fun setSpeaker(on: Boolean)
    fun switchCamera()
}

/** FAKE mode carries no media. */
object NoopCallMedia : CallMedia {
    override val video: StateFlow<CallVideo> = MutableStateFlow(CallVideo())
    override fun join(call: CallSessionSummary, micOn: Boolean, cameraOn: Boolean, speakerOn: Boolean) = Unit
    override suspend fun leave() = Unit
    override fun setMic(on: Boolean) = Unit
    override fun setCamera(on: Boolean) = Unit
    override fun setSpeaker(on: Boolean) = Unit
    override fun switchCamera() = Unit
}
