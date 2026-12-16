package com.glueck.app.features.g1_profile_comms.ui.call

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.glueck.app.R
import com.glueck.app.features.g1_profile_comms.data.CallVideo
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.VideoTrack

// Short enough that the call controls below stay on screen on a phone without scrolling.
private val VIDEO_HEIGHT = 320.dp

/** The other person full width, yourself in the corner. Only drawn while the room exists. */
@Composable
internal fun CallVideoView(video: CallVideo) {
    val room = video.room ?: return
    key(room) {
        Box(Modifier.fillMaxWidth().height(VIDEO_HEIGHT), contentAlignment = Alignment.Center) {
            TrackView(room, video.remote, Modifier.fillMaxSize())
            if (video.remote == null) {
                Box(
                    Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.g1_s11_waiting_video))
                }
            }
            TrackView(
                room,
                video.local,
                Modifier.align(Alignment.BottomEnd).padding(8.dp).size(width = 96.dp, height = 128.dp),
                mirror = true,
            )
        }
    }
}

@Composable
private fun TrackView(room: Room, track: VideoTrack?, modifier: Modifier, mirror: Boolean = false) {
    var renderer by remember { mutableStateOf<TextureViewRenderer?>(null) }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureViewRenderer(context).also {
                room.initVideoRenderer(it)
                it.setMirror(mirror)
                renderer = it
            }
        },
        onRelease = { it.release() },
    )
    DisposableEffect(track, renderer) {
        val view = renderer
        if (track != null && view != null) track.addRenderer(view)
        // The room may already be released when Compose disposes.
        onDispose { if (track != null && view != null) runCatching { track.removeRenderer(view) } }
    }
}
