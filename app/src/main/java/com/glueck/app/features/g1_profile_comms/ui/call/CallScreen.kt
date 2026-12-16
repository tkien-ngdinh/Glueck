package com.glueck.app.features.g1_profile_comms.ui.call

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.glueck.app.features.g1_profile_comms.data.CallVideo
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.CardColumn
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.DemoPanel
import com.glueck.app.features.g1_profile_comms.ui.common.G1Screen
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.accountName
import kotlinx.coroutines.delay

@Composable
fun CallRoute(
    onBack: () -> Unit,
    viewModel: CallViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val controls by viewModel.controls.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val video by viewModel.video.collectAsStateWithLifecycle()

    G1Screen(titleRes = GlueckScreen.S11TwoWayCall.titleRes, onBack = onBack) {
        Notice(message)
        G1StateHost(state, viewModel::retry, R.string.g1_s11_empty) { content ->
            when (content) {
                is CallContent.Picker -> Picker(content, viewModel)
                is CallContent.Session -> Session(content, controls, video, viewModel)
            }
        }
    }
}

@Composable
private fun Picker(content: CallContent.Picker, viewModel: CallViewModel) {
    BodyText(stringResource(R.string.g1_s11_pick))
    content.contacts.forEach { contact ->
        CardColumn {
            Text(accountName(contact.accountId), style = MaterialTheme.typography.titleSmall)
            ActionRow {
                GlueckButton(
                    text = stringResource(R.string.g1_s11_audio_call),
                    onClick = { viewModel.call(contact, CallMediaType.AUDIO) },
                    enabled = contact.allowsAudio,
                    variant = GlueckButtonVariant.Secondary,
                )
                GlueckButton(
                    text = stringResource(R.string.g1_s11_video_call),
                    onClick = { viewModel.call(contact, CallMediaType.VIDEO) },
                    enabled = contact.allowsVideo,
                )
            }
        }
    }
    if (viewModel.canSimulate) {
        DemoPanel {
            GlueckButton(
                text = stringResource(R.string.g1_s11_sim_incoming),
                onClick = viewModel::simulateIncoming,
                variant = GlueckButtonVariant.Secondary,
            )
        }
    }
}

@Composable
private fun Session(
    content: CallContent.Session,
    controls: CallControls,
    video: CallVideo,
    viewModel: CallViewModel,
) {
    val call = content.call
    val ended = call.status == CallStatus.ENDED
    val ringingIn = content.incoming && call.status == CallStatus.RINGING
    // Not while it rings in: refusing the dialog then would reject the call before it was answered.
    if (viewModel.hasMedia && !ended && !ringingIn) MediaPermissions(call.callId, call.mediaType, viewModel)
    if (call.mediaType == CallMediaType.VIDEO && video.room != null && !ended) CallVideoView(video)

    CardColumn {
        Text(accountName(content.peerAccountId), style = MaterialTheme.typography.headlineSmall)
        ActionRow {
            GlueckStatusBadge(
                stringResource(
                    if (call.mediaType == CallMediaType.VIDEO) R.string.g1_s11_video else R.string.g1_s11_audio,
                ),
            )
            GlueckStatusBadge(
                text = stringResource(statusRes(call.status, content.incoming)),
                tone = when (call.status) {
                    CallStatus.IN_CALL -> GlueckBadgeTone.Success
                    CallStatus.RECONNECTING -> GlueckBadgeTone.Warning
                    CallStatus.ENDED -> GlueckBadgeTone.Neutral
                    else -> GlueckBadgeTone.Info
                },
            )
        }
        val connectedAt = call.connectedAtEpochMillis
        if (!ended && connectedAt != null) {
            val elapsed by produceState(0L, connectedAt) {
                while (true) {
                    value = System.currentTimeMillis() - connectedAt
                    delay(1_000)
                }
            }
            Text(formatDuration(elapsed), style = MaterialTheme.typography.displaySmall)
        }
        call.endReason?.let { BodyText(stringResource(reasonRes(it))) }
        if (ended && connectedAt != null) {
            BodyText(stringResource(R.string.g1_s11_duration, formatDuration(call.durationMillis)))
        }
        if (call.isSimulated) BodyText(stringResource(R.string.g1_s11_simulated), muted = true)
    }

    if (ended) {
        BodyText(stringResource(R.string.g1_s11_not_care_proof), muted = true)
        ActionRow {
            GlueckButton(text = stringResource(R.string.g1_s11_call_back), onClick = viewModel::callBack)
            GlueckButton(
                text = stringResource(R.string.g1_s11_contacts),
                onClick = viewModel::backToContacts,
                variant = GlueckButtonVariant.Secondary,
            )
        }
        return
    }

    if (!ringingIn) {
        ActionRow {
            ChoiceChip(stringResource(R.string.g1_s11_mic), controls.micOn, viewModel::toggleMic)
            ChoiceChip(stringResource(R.string.g1_s11_speaker), controls.speakerOn, viewModel::toggleSpeaker)
            if (call.mediaType == CallMediaType.VIDEO) {
                ChoiceChip(stringResource(R.string.g1_s11_camera), controls.cameraOn, viewModel::toggleCamera)
                ChoiceChip(
                    label = stringResource(
                        if (controls.frontCamera) R.string.g1_s11_front_camera else R.string.g1_s11_back_camera,
                    ),
                    selected = false,
                    onClick = viewModel::switchCamera,
                )
            }
        }
    }

    ActionRow {
        if (ringingIn) {
            GlueckButton(text = stringResource(R.string.g1_s11_accept), onClick = viewModel::accept)
        }
        GlueckButton(
            text = stringResource(if (ringingIn) R.string.g1_s11_reject else R.string.g1_s11_end),
            onClick = viewModel::end,
            variant = GlueckButtonVariant.Danger,
        )
    }

    if (viewModel.canSimulate) {
        val actions = when (call.status) {
            CallStatus.RINGING -> listOfNotNull(
                (R.string.g1_s11_sim_accept to viewModel::simulateRemoteAccept).takeUnless { content.incoming },
                R.string.g1_s11_sim_timeout to viewModel::simulateRingTimeout,
                R.string.g1_s11_sim_end to viewModel::simulateRemoteEnd,
            )
            CallStatus.CONNECTING, CallStatus.RECONNECTING -> listOf(
                R.string.g1_s11_sim_connected to viewModel::simulateConnected,
                R.string.g1_s11_sim_end to viewModel::simulateRemoteEnd,
            )
            CallStatus.IN_CALL -> listOf(
                R.string.g1_s11_sim_lost to viewModel::simulateConnectionLost,
                R.string.g1_s11_sim_end to viewModel::simulateRemoteEnd,
            )
            else -> emptyList()
        }
        DemoPanel {
            actions.forEach { (label, action) ->
                GlueckButton(
                    text = stringResource(label),
                    onClick = { action() },
                    variant = GlueckButtonVariant.Secondary,
                )
            }
        }
    }
}

private fun formatDuration(millis: Long): String {
    val seconds = (millis / 1_000).coerceAtLeast(0)
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

private fun statusRes(status: CallStatus, incoming: Boolean) = when (status) {
    CallStatus.CREATED -> R.string.g1_s11_status_created
    CallStatus.RINGING -> if (incoming) R.string.g1_s11_status_incoming else R.string.g1_s11_status_ringing
    CallStatus.CONNECTING -> R.string.g1_s11_status_connecting
    CallStatus.IN_CALL -> R.string.g1_s11_status_in_call
    CallStatus.RECONNECTING -> R.string.g1_s11_status_reconnecting
    CallStatus.ENDED -> R.string.g1_s11_status_ended
}

private fun reasonRes(reason: CallEndReason) = when (reason) {
    CallEndReason.COMPLETED -> R.string.g1_s11_reason_completed
    CallEndReason.CANCELLED -> R.string.g1_s11_reason_cancelled
    CallEndReason.REJECTED -> R.string.g1_s11_reason_rejected
    CallEndReason.BUSY -> R.string.g1_s11_reason_busy
    CallEndReason.MISSED -> R.string.g1_s11_reason_missed
    CallEndReason.PERMISSION_REVOKED -> R.string.g1_s11_reason_revoked
    CallEndReason.FAILED -> R.string.g1_s11_reason_failed
}

/** Asks once per call. Camera is optional: refused, the call carries audio only. */
@Composable
private fun MediaPermissions(callId: String, mediaType: CallMediaType, viewModel: CallViewModel) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        viewModel.onMediaPermissions(
            microphone = result[Manifest.permission.RECORD_AUDIO] == true,
            camera = result[Manifest.permission.CAMERA] == true,
        )
    }
    LaunchedEffect(callId) {
        val wanted = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (mediaType == CallMediaType.VIDEO) add(Manifest.permission.CAMERA)
        }.toTypedArray()
        launcher.launch(wanted)
    }
}
