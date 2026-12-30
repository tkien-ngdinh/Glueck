package com.glueck.app.features.g1_profile_comms.ui.call

import com.glueck.app.core.designsystem.GlueckWordmarkStyle
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import android.Manifest
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.core.view.WindowCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.CallEndReason
import com.glueck.app.core.contracts.CallMediaType
import com.glueck.app.core.contracts.CallStatus
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.LocalOpenSettings
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.data.CallVideo
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaCard
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.PillButton
import com.glueck.app.features.g1_profile_comms.ui.common.PillStyle
import com.glueck.app.features.g1_profile_comms.ui.common.accountName
import com.glueck.app.features.g1_profile_comms.ui.common.figmaText
import com.glueck.app.features.g1_profile_comms.ui.common.formatTime
import com.glueck.app.core.designsystem.Emerald700
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.Red750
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
    val session = (state as? UiState.Success)?.data as? CallContent.Session

    if (session != null) {
        CallSessionScreen(session, controls, video, message, onBack, viewModel)
    } else {
        ContactsScreen(message, onBack, viewModel)
    }
}

/** Who to call. The Figma frame only draws a running call, so this uses the G1 page style. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContactsScreen(message: Int?, onBack: () -> Unit, viewModel: CallViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val simulateLabel = stringResource(R.string.g1_s11_sim_incoming)
    FigmaPage {
        BackButton(onBack)
        Gap(14)
        Text(
            stringResource(GlueckScreen.S11TwoWayCall.titleRes),
            style = figmaText(32, FontWeight.Bold, -0.93f),
            // FAKE demo only, out of the layout: long-press the title to receive a call.
            modifier = Modifier
                .semantics { heading() }
                .then(
                    if (viewModel.canSimulate) {
                        Modifier.combinedClickable(
                            onClick = {},
                            onLongClickLabel = simulateLabel,
                            onLongClick = viewModel::simulateIncoming,
                        )
                    } else {
                        Modifier
                    },
                ),
        )
        Gap(5)
        BodyText(stringResource(R.string.g1_s11_pick), muted = true)
        Gap(17)
        Notice(message)
        G1StateHost(state, viewModel::retry, R.string.g1_s11_empty) { content ->
            if (content !is CallContent.Picker) return@G1StateHost
            // One child, so the host adds no spacing of its own between it and the gaps here.
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            content.contacts.forEach { contact ->
                FigmaCard {
                    Text(
                        accountName(contact.accountId, contact.displayName),
                        style = figmaText(15, FontWeight.SemiBold, -0.35f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Gap(12)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton(
                            stringResource(R.string.g1_s11_audio_call),
                            { viewModel.call(contact, CallMediaType.AUDIO) },
                            enabled = contact.allowsAudio,
                            style = PillStyle.Outline,
                            height = 48.dp,
                            textSize = 14,
                            modifier = Modifier.weight(1f),
                        )
                        PillButton(
                            stringResource(R.string.g1_s11_video_call),
                            { viewModel.call(contact, CallMediaType.VIDEO) },
                            enabled = contact.allowsVideo,
                            style = PillStyle.Inverse,
                            height = 48.dp,
                            textSize = 14,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            CallHistory(content, viewModel::callBack)
            }
        }
    }
}

/** Finished calls under the contacts, each with how it ended and a call-back button. */
@Composable
private fun CallHistory(content: CallContent.Picker, onCallBack: (CallHistoryItem) -> Unit) {
    Gap(5)
    Text(
        stringResource(R.string.g1_s11_history),
        style = figmaText(18, FontWeight.Bold, -0.45f),
        modifier = Modifier.semantics { heading() },
    )
    val note = when {
        content.historyLoading -> R.string.g1_s11_history_loading
        content.historyError != null -> content.historyError
        content.history.isEmpty() -> R.string.g1_s11_history_empty
        else -> null
    }
    if (note != null) BodyText(stringResource(note), muted = true)
    content.history.forEach { item ->
        FigmaCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(
                        accountName(item.peerAccountId, item.peerName),
                        style = figmaText(15, FontWeight.SemiBold, -0.35f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Gap(3)
                    BodyText(
                        stringResource(
                            R.string.g1_s11_history_info,
                            stringResource(if (item.incoming) R.string.g1_s11_history_in else R.string.g1_s11_history_out),
                            stringResource(
                                if (item.call.mediaType == CallMediaType.VIDEO) R.string.g1_s11_video else R.string.g1_s11_audio,
                            ),
                            formatTime(item.call.createdAtEpochMillis),
                        ),
                        muted = true,
                    )
                    val missed = item.incoming && item.call.endReason == CallEndReason.MISSED
                    Text(
                        when {
                            missed -> stringResource(R.string.g1_s11_history_missed)
                            item.call.durationMillis > 0 -> formatDuration(item.call.durationMillis)
                            else -> item.call.endReason?.let { stringResource(reasonRes(it)) }.orEmpty()
                        },
                        style = figmaText(13, FontWeight.Medium, -0.3f),
                        color = if (missed) GlueckTheme.colors.danger else GlueckTheme.colors.textSecondary,
                    )
                }
                PillButton(
                    stringResource(R.string.g1_s11_call_back),
                    { onCallBack(item) },
                    enabled = item.canCallBack,
                    style = PillStyle.Outline,
                    height = 48.dp,
                    textSize = 14,
                )
            }
        }
    }
}

/** S11 is dark in both themes. Controls are pinned; the orb or video takes the space left over. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallSessionScreen(
    content: CallContent.Session,
    controls: CallControls,
    video: CallVideo,
    message: Int?,
    onBack: () -> Unit,
    viewModel: CallViewModel,
) {
    val call = content.call
    val ended = call.status == CallStatus.ENDED
    val ringingIn = content.incoming && call.status == CallStatus.RINGING
    val isVideo = call.mediaType == CallMediaType.VIDEO
    var showDemo by remember { mutableStateOf(false) }
    val demoLabel = stringResource(R.string.g1f_s11_demo)
    if (call.isSimulated) {
        // Said once on arrival, so the frame's layout stays as drawn.
        val context = LocalContext.current
        val simulated = stringResource(R.string.g1_s11_simulated)
        LaunchedEffect(call.callId) { Toast.makeText(context, simulated, Toast.LENGTH_SHORT).show() }
    }
    // Not while it rings in: refusing the dialog then would reject the call before it was answered.
    if (viewModel.hasMedia && !ended && !ringingIn) MediaPermissions(call.callId, call.mediaType, viewModel)
    LightSystemBarIcons()

    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().background(Color(0xFF07090F)).callGlows()) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(top = max(52.dp, statusBar), bottom = max(26.dp, navigationBar + 6.dp)),
        ) {
        // 83dp under the cards on the 915dp frame; the gap gives way first on shorter screens.
        val controlsGap = (maxHeight - 754.dp).coerceIn(16.dp, 83.dp)
        Column(Modifier.fillMaxSize()) {
            CallHeader(onBack)
            Gap(30)
            Column(Modifier.padding(horizontal = 24.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    // FAKE demo only: long-press the status line to stand in for the other phone.
                    modifier = if (viewModel.canSimulate && !ended) {
                        Modifier
                            .testTag("s11_demo")
                            .combinedClickable(onClick = {}, onLongClickLabel = demoLabel, onLongClick = { showDemo = true })
                    } else {
                        Modifier
                    },
                ) {
                    Box(Modifier.size(8.dp).background(statusColor(call.status), CircleShape))
                    Spacer(Modifier.width(8.dp))
                    val connectedAt = call.connectedAtEpochMillis
                    val elapsed by produceState(0L, connectedAt, ended) {
                        while (!ended && connectedAt != null) {
                            value = System.currentTimeMillis() - connectedAt
                            delay(1_000)
                        }
                    }
                    val status = stringResource(statusRes(call.status, content.incoming))
                    Text(
                        text = if (connectedAt == null) {
                            status
                        } else {
                            "$status · ${formatDuration(if (ended) call.durationMillis else elapsed)}"
                        },
                        style = figmaText(13, FontWeight.Normal, -0.49f),
                        color = Color.White.copy(alpha = 0.5f),
                    )
                }
                Gap(13)
                Text(
                    accountName(content.peerAccountId, content.peerName),
                    style = figmaText(30, FontWeight.SemiBold, -0.76f),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Gap(1)
                Text(
                    stringResource(R.string.g1f_s11_title),
                    style = figmaText(30, FontWeight.SemiBold, -0.93f),
                    color = Color.White,
                    modifier = Modifier.semantics { heading() },
                )
            }

            Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                if (isVideo && video.room != null && !ended) {
                    CallVideoView(video, Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 16.dp))
                } else {
                    CallArtwork(call.status)
                }
                // Laid over the artwork, so a message never moves the cards or controls.
                Column(Modifier.align(Alignment.TopStart).fillMaxWidth().padding(horizontal = 24.dp)) {
                    Notice(message)
                    call.endReason?.let { CallNote(stringResource(reasonRes(it))) }
                    if (ended) CallNote(stringResource(R.string.g1_s11_not_care_proof))
                }
            }

            if (!ended && !ringingIn) {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CallCard(
                        tag = stringResource(R.string.g1f_s11_sound),
                        title = stringResource(R.string.g1_s11_speaker),
                        body = stringResource(if (controls.speakerOn) R.string.g1f_on else R.string.g1f_off),
                        icon = { Icon(Icons.AutoMirrored.Rounded.VolumeUp, null, tint = Color(0xFF8BE2E3), modifier = Modifier.size(20.dp)) },
                        iconBackground = Color(0xFF078A89).copy(alpha = 0.18f),
                        on = controls.speakerOn,
                        onClick = viewModel::toggleSpeaker,
                        modifier = Modifier.weight(1f),
                    )
                    CallCard(
                        tag = stringResource(R.string.g1_s11_video),
                        title = stringResource(
                            if (isVideo && controls.cameraOn) R.string.g1f_s11_camera_off else R.string.g1f_s11_camera_on,
                        ),
                        body = stringResource(
                            when {
                                !isVideo -> R.string.g1f_s11_audio_only
                                controls.cameraOn -> R.string.g1f_on
                                else -> R.string.g1f_off
                            },
                        ),
                        icon = {
                            Icon(
                                painterResource(R.drawable.ic_camera),
                                null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        iconBackground = Color(0xFFFDDCAB).copy(alpha = 0.16f),
                        on = isVideo && controls.cameraOn,
                        onClick = viewModel::toggleCamera,
                        enabled = isVideo,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.height(controlsGap))

            when {
                ended -> Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PillButton(
                        stringResource(R.string.g1_s11_contacts),
                        viewModel::backToContacts,
                        style = PillStyle.Outline,
                        height = 54.dp,
                        modifier = Modifier.weight(1f),
                    )
                    PillButton(
                        stringResource(R.string.g1_s11_call_back),
                        viewModel::callBack,
                        height = 54.dp,
                        // The screen is dark in both themes, where the light theme's navy would vanish.
                        containerColor = Color(0xFF006B6D),
                        modifier = Modifier.weight(1f),
                    )
                }

                else -> Row(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (ringingIn) {
                        AnswerButton(Icons.Rounded.CallEnd, stringResource(R.string.g1_s11_reject), Red750, viewModel::reject)
                        AnswerButton(Icons.Rounded.Call, stringResource(R.string.g1_s11_accept), Emerald700, viewModel::accept)
                    } else {
                        SideButton(
                            icon = if (controls.micOn) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                            label = stringResource(R.string.g1_s11_mic),
                            state = stringResource(if (controls.micOn) R.string.g1f_on else R.string.g1f_off),
                            onClick = viewModel::toggleMic,
                        )
                        StopButton(stringResource(R.string.g1_s11_end), viewModel::end)
                        SideButton(
                            icon = if (isVideo) Icons.Rounded.Cameraswitch else Icons.Rounded.VideocamOff,
                            label = stringResource(
                                if (controls.frontCamera) R.string.g1_s11_front_camera else R.string.g1_s11_back_camera,
                            ),
                            onClick = viewModel::switchCamera,
                            enabled = isVideo,
                        )
                    }
                }
            }
        }
        }
    }

    if (showDemo) DemoDialog(content, viewModel) { showDemo = false }
}

@Composable
private fun CallHeader(onBack: () -> Unit) {
    val openSettings = LocalOpenSettings.current
    val language = LocalConfiguration.current.locales[0].language.uppercase()
    val glass = Color.White.copy(alpha = 0.08f)
    val ring = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
    val close = stringResource(R.string.action_close)
    val settings = stringResource(R.string.shell_language_button_desc)
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 48.dp)) {
        Surface(onClick = onBack, shape = CircleShape, color = glass, border = ring, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_g1_close), close, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Surface(shape = CircleShape, color = glass, modifier = Modifier.align(Alignment.Center)) {
            Row(
                Modifier.heightIn(min = 40.dp).padding(start = 10.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(painterResource(R.drawable.ic_nav_tracking), null, tint = Color.White, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.app_name),
                    style = GlueckWordmarkStyle.copy(fontSize = 14.sp, lineHeight = 17.sp, letterSpacing = (-0.2).sp),
                    color = Color.White,
                )
                Spacer(Modifier.width(9.dp))
                Text(stringResource(R.string.g1f_s11_call), style = figmaText(14, FontWeight.SemiBold, -0.55f), color = Color.White)
            }
        }
        Surface(
            onClick = openSettings,
            shape = CircleShape,
            color = glass,
            border = ring,
            modifier = Modifier.align(Alignment.CenterEnd).size(48.dp).semantics { contentDescription = settings },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(language, style = figmaText(13, FontWeight.Bold, -0.8f), color = Color.White)
            }
        }
    }
}

@Composable
private fun CallNote(text: String) {
    Gap(6)
    Text(text, style = figmaText(12, FontWeight.Normal, -0.4f), color = Color.White.copy(alpha = 0.55f))
}

/**
 * The breathing orb and the wave line, shrunk on short screens. They move while the call is alive
 * and rest when it ends or when the system's animations are off.
 */
@Composable
private fun CallArtwork(status: CallStatus) {
    val motion = rememberCallMotion(status)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val orb = min(197.dp, max(0.dp, maxHeight - 100.dp))
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(orb), Alignment.Center) {
                Box(Modifier.fillMaxSize().orbHalo(motion.haloAlpha))
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = motion.ringDegrees() }.orbRing())
                Box(
                    Modifier
                        .size(orb * 0.873f)
                        .graphicsLayer {
                            scaleX = motion.orbScale()
                            scaleY = motion.orbScale()
                        }
                        .orbSphere(),
                )
            }
            Spacer(Modifier.height(7.5.dp))
            Box(Modifier.fillMaxWidth().height(80.dp).callWaves(motion))
            Gap(16)
        }
    }
}

@Composable
private fun CallCard(
    tag: String,
    title: String,
    body: String,
    icon: @Composable () -> Unit,
    iconBackground: Color,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val state = stringResource(if (on) R.string.g1f_on else R.string.g1f_off)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        color = Color.White.copy(alpha = 0.06f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
        modifier = modifier.heightIn(min = 118.dp).semantics { stateDescription = state },
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(iconBackground, RoundedCornerShape(12.dp)), Alignment.Center) { icon() }
                Spacer(Modifier.weight(1f))
                Text(tag, style = figmaText(14, FontWeight.SemiBold, -0.35f), color = Color.White)
            }
            Gap(11)
            Text(title, style = figmaText(14, FontWeight.SemiBold, -0.52f), color = Color.White, maxLines = 1)
            Gap(3)
            Text(body, style = figmaText(12, FontWeight.Normal, -0.52f), color = Color.White.copy(alpha = 0.55f), maxLines = 1)
        }
    }
}

@Composable
private fun SideButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    state: String = "",
    enabled: Boolean = true,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f)),
        modifier = Modifier.size(52.dp).semantics {
            contentDescription = label
            stateDescription = state
        },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CallRing() {
    Box(Modifier.size(74.dp).border(2.dp, Color(0xFF078A89).copy(alpha = 0.6f), CircleShape))
}

/** The frame's white stop button with its teal ring. */
@Composable
private fun StopButton(label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.White,
        modifier = Modifier.size(76.dp).semantics { contentDescription = label },
    ) {
        Box(contentAlignment = Alignment.Center) {
            CallRing()
            Box(Modifier.size(22.dp).background(Color(0xFF07090F), RoundedCornerShape(7.dp)))
        }
    }
}

/** Decline or accept: told apart by colour and by the word under it, not by the icon alone. */
@Composable
private fun AnswerButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = color,
            modifier = Modifier.size(76.dp).semantics { contentDescription = label },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
        }
        Gap(8)
        Text(
            label,
            style = figmaText(14, FontWeight.SemiBold, -0.35f),
            color = Color.White,
            // The button already says it.
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** FAKE mode only: stands in for the other phone without covering the frame's controls. */
@Composable
private fun DemoDialog(content: CallContent.Session, viewModel: CallViewModel, onDismiss: () -> Unit) {
    val actions = when (content.call.status) {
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.g1_demo_panel)) },
        text = {
            Column {
                actions.forEach { (label, action) ->
                    TextButton(onClick = {
                        action()
                        onDismiss()
                    }) { Text(stringResource(label)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

/** The call screen is dark, so the clock and battery icons must be light while it shows. */
@Composable
private fun LightSystemBarIcons() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val status = controller.isAppearanceLightStatusBars
        val navigation = controller.isAppearanceLightNavigationBars
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
        onDispose {
            controller.isAppearanceLightStatusBars = status
            controller.isAppearanceLightNavigationBars = navigation
        }
    }
}

private fun formatDuration(millis: Long): String {
    val seconds = (millis / 1_000).coerceAtLeast(0)
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

private fun statusColor(status: CallStatus) = when (status) {
    CallStatus.IN_CALL -> Color(0xFF17B26A)
    CallStatus.RECONNECTING -> Color(0xFFF79009)
    CallStatus.ENDED -> Color(0xFF9A9AA1)
    else -> Color(0xFF078A89)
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
